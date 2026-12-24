#!/usr/bin/env python3
"""Render a staged glTF to a slot icon, offline.

A vehicle's inventory picture is the one asset a pack cannot do without and the one there is no
in-game way to author. This is a small orthographic rasteriser over the staged model itself: the same
triangles the game will draw, from a three-quarter view, textured from the model's own base colour
maps (each primitive its own material's, times its factor), lit softly from the upper left of the
icon, with a faint light outline so that a dark hull reads on a dark slot without its colour changing.
Drawing the staged file rather than the source is deliberate; an icon that comes out mirrored or
nose-down is the staging being wrong, and this is the cheapest place to find that out.

  python3 tools/model_icon.py m983 mim104
  python3 tools/model_icon.py --pack optional_packs/flans_ww2 flans_ww2:sherman
"""
import base64
import glob
import json
import os
import sys

import numpy as np
from PIL import Image, ImageFilter

import glb

PACK = "src/main/resources/combinedassault_packs/combinedassault"
NS = "combinedassault"
SIZE = 256
SUPERSAMPLE = 3
# Looking down and along, from the vehicle's port bow: the angle a slot icon reads best at.
YAW = 145.0
PITCH = 22.0
# View space: x right, y up, z towards the viewer. Upper left.
KEY = np.array([-0.48, 0.82, 0.31])
# Texture multiplier = SHADE_MID + SHADE_SPAN * normal.KEY: top 0.98, left side 0.81, right side 0.59.
SHADE_MID, SHADE_SPAN = 0.70, 0.32
# Screened on dark texels only: form on near-black paint, which a multiplier cannot show.
SHEEN = 0.34
# Screened along edges that stand in front of what is up-left of them.
RIM = 0.20
RIM_WIDTH = 3
RIM_STEP = 0.014
# Nearly clear panes over an empty hull would leave holes in the icon.
GLASS_MIN_ALPHA = 0.6
GLASS_TINT = 0.75
OUTLINE_RADIUS = 2
# Mid grey: shows on a dark slot, no pale edge on a grey one.
OUTLINE_COLOUR = (112, 116, 122)
OUTLINE_ALPHA = 0.65
COMPONENT = {5120: np.int8, 5121: np.uint8, 5122: np.int16, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
WIDTH = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}


def resource(location):
    return os.path.join(PACK, "assets", location.split(":")[0], location.split(":")[1])


def accessor(doc, blob, index):
    acc = doc["accessors"][index]
    bv = doc["bufferViews"][acc["bufferView"]]
    dtype = COMPONENT[acc["componentType"]]
    width = WIDTH[acc["type"]]
    start = bv.get("byteOffset", 0) + acc.get("byteOffset", 0)
    stride = bv.get("byteStride") or width * np.dtype(dtype).itemsize
    raw = np.frombuffer(blob, dtype=np.uint8, count=stride * acc["count"], offset=start)
    rows = raw.reshape(acc["count"], stride)[:, :width * np.dtype(dtype).itemsize]
    return np.ascontiguousarray(rows).view(dtype).reshape(acc["count"], width)


def quat_matrix(q):
    x, y, z, w = q
    return np.array([
        [1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
        [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
        [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


def local(node):
    if "matrix" in node:
        return np.array(node["matrix"], dtype=np.float64).reshape(4, 4).T
    m = np.eye(4)
    m[:3, :3] = quat_matrix(node.get("rotation", [0, 0, 0, 1])) @ np.diag(node.get("scale", [1, 1, 1]))
    m[:3, 3] = node.get("translation", [0, 0, 0])
    return m


def gather(doc, blob, mounts=None):
    """Every triangle in the scene, in model space, with its texture coordinates, corner normals and material
    index (-1: none), + [(material offset, doc)] grafted.
    mounts: node name -> [(doc, blob)] grafted under it (def part `mounts`)."""
    tris, uvs, norms, mats, grafted = [], [], [], [], []
    mounts = mounts or {}
    base = [len(doc.get("materials", []))]

    def visit(doc, blob, index, parent, offset):
        node = doc["nodes"][index]
        # = GemRender GltfImporter.HIDDEN_PREFIXES + extras.gemrenderHidden: subtree not drawn.
        if node.get("name", "").startswith(("hit_", "socket_")) or (node.get("extras") or {}).get("gemrenderHidden"):
            return
        here = parent @ local(node)
        if "mesh" in node:
            for prim in doc["meshes"][node["mesh"]]["primitives"]:
                pos = accessor(doc, blob, prim["attributes"]["POSITION"]).astype(np.float64)
                pos = pos @ here[:3, :3].T + here[:3, 3]
                uv = (accessor(doc, blob, prim["attributes"]["TEXCOORD_0"]).astype(np.float64)
                      if "TEXCOORD_0" in prim["attributes"] else np.zeros((len(pos), 2)))
                idx = accessor(doc, blob, prim["indices"]).astype(np.int64).reshape(-1, 3)
                if np.linalg.det(here[:3, :3]) < 0:
                    idx = idx[:, ::-1]
                if "NORMAL" in prim["attributes"]:
                    normal = accessor(doc, blob, prim["attributes"]["NORMAL"]).astype(np.float64)
                    corner = unit(normal @ np.linalg.pinv(here[:3, :3]))[idx]
                else:
                    face = unit(np.cross(pos[idx[:, 1]] - pos[idx[:, 0]], pos[idx[:, 2]] - pos[idx[:, 0]]))
                    corner = np.repeat(face[:, None], 3, axis=1)
                tris.append(pos[idx])
                uvs.append(uv[idx])
                norms.append(corner)
                material = prim.get("material", -1)
                mats.append(np.full(len(idx), material + offset if material >= 0 else -1))
        for child in node.get("children", []):
            visit(doc, blob, child, here, offset)
        for mount_doc, mount_blob in mounts.get(node.get("name"), []):
            mount_offset = base[0]
            base[0] += len(mount_doc.get("materials", []))
            grafted.append((mount_offset, mount_doc))
            for root in mount_doc["scenes"][mount_doc.get("scene", 0)]["nodes"]:
                visit(mount_doc, mount_blob, root, here, mount_offset)

    for root in doc["scenes"][doc.get("scene", 0)]["nodes"]:
        visit(doc, blob, root, np.eye(4), 0)
    return np.concatenate(tris), np.concatenate(uvs), np.concatenate(norms), np.concatenate(mats), grafted


def vehicle_def(rig):
    path = os.path.join(PACK, NS, NS, "vehicles", f"{rig}.json")
    return json.load(open(path)) if os.path.exists(path) else {}


def part_mounts(rig):
    """Def part mounts drawn on the icon: plain ones + each part's first weapon's. node -> [(doc, blob)]."""
    out = {}
    for part in vehicle_def(rig).get("parts", []):
        first = (part.get("weapons") or [None])[0]
        for mount in part.get("mounts", []):
            if mount.get("weapon", first) != first:
                continue
            gltf = resource(mount["model"])
            doc, blob = glb.read(gltf)
            out.setdefault(mount["node"], []).append((doc, blob))
    return out


def unit(v):
    length = np.linalg.norm(v, axis=-1, keepdims=True)
    return v / np.where(length == 0, 1, length)


class Sheet:
    """One material's base colour: texture (mip levels made on demand) x factor."""

    def __init__(self, material, doc=None, paint=None):
        pbr = material.get("pbrMetallicRoughness", {})
        self.factor = np.asarray(pbr.get("baseColorFactor", [1, 1, 1, 1]), dtype=np.float64)
        self.mode = material.get("alphaMode", "OPAQUE")
        self.cutoff = material.get("alphaCutoff", 0.5)
        self.double_sided = material.get("doubleSided", False)
        image = Image.new("RGBA", (1, 1), (255, 255, 255, 255))
        if "baseColorTexture" in pbr:
            source = doc["images"][doc["textures"][pbr["baseColorTexture"]["index"]]["source"]]
            location = resource(source["extras"]["resourceLocation"])
            image = Image.open(location).convert("RGBA")
            mask = location[:-4] + "_paint.png"
            if paint is not None and os.path.exists(mask):
                image = repaint(image, Image.open(mask).convert("RGBA"), paint)
        self.alpha = None if self.mode == "OPAQUE" else np.asarray(image.getchannel("A"))
        # Premultiplied unless opaque: cut-out texels must not darken their neighbours in a mip.
        self.base = image.convert("RGB") if self.mode == "OPAQUE" else image.convert("RGBa")
        self.levels = {}

    def level(self, n):
        if n not in self.levels:
            image = self.base.reduce(1 << n) if n else self.base
            if image.mode == "RGBa":
                image = image.convert("RGBA")
            self.levels[n] = np.asarray(image)[..., :3]
        return self.levels[n]

    def sample(self, u, v, lod):
        """(rgb, alpha) at the given texture coordinates; bilinear, repeating."""
        lod = min(lod, int(np.log2(min(self.base.size))))
        texels = self.level(lod)
        h, w = texels.shape[:2]
        x, y = u * w - 0.5, v * h - 0.5
        x0, y0 = np.floor(x).astype(int), np.floor(y).astype(int)
        fx, fy = (x - x0)[:, None], (y - y0)[:, None]
        x1, y1, x0, y0 = (x0 + 1) % w, (y0 + 1) % h, x0 % w, y0 % h
        rgb = ((texels[y0, x0] * (1 - fx) + texels[y0, x1] * fx) * (1 - fy)
               + (texels[y1, x0] * (1 - fx) + texels[y1, x1] * fx) * fy) / 255 * self.factor[:3]
        alpha = np.full(len(u), self.factor[3])
        if self.alpha is not None:
            ah, aw = self.alpha.shape
            alpha = alpha * self.alpha[(v % 1 * ah).astype(int) % ah, (u % 1 * aw).astype(int) % aw] / 255
        return rgb, alpha


def repaint(image, mask, paint):
    """GemRender's paint: masked texel = base x paint / mask colour."""
    base = np.asarray(image, dtype=np.float32).copy()
    ref = np.asarray(mask.resize(image.size), dtype=np.float32)
    painted = np.minimum(base[..., :3] * paint / np.maximum(ref[..., :3], 1), 255)
    base[..., :3] += (painted - base[..., :3]) * ref[..., 3:] / 255
    return Image.fromarray(np.round(base).astype(np.uint8), "RGBA")


def paint_colour(rig):
    """RGB of the def's default paint, or None. A pattern counts as its mean: it is not resolved at icon size."""
    name = vehicle_def(rig).get("display", {}).get("paint")
    if not name:
        return None
    namespace, path = name.split(":")
    paint = json.load(open(os.path.join(PACK, "assets", namespace, "paints", f"{path}.json")))
    if "color" in paint:
        return np.array([int(paint["color"][i:i + 2], 16) for i in (1, 3, 5)], dtype=np.float32)
    return np.asarray(Image.open(resource(paint["texture"])).convert("RGB"), dtype=np.float32).mean(axis=(0, 1))


def sheets(doc, paint=None):
    """Material index -> Sheet. -1: plain white."""
    out = {-1: Sheet({})}
    for index, material in enumerate(doc.get("materials", [])):
        out[index] = Sheet(material, doc, paint)
    return out


def shade(rgb, normal):
    """Lit colour of texels `rgb` with view-space unit normals."""
    facing = normal @ unit(KEY)
    lit = np.clip(rgb * (SHADE_MID + SHADE_SPAN * facing)[:, None], 0, 1)
    sheen = SHEEN * (1 - np.clip(rgb, 0, 1)) ** 8 * (np.clip(facing, 0, 1) ** 2)[:, None]
    return lit + sheen * (1 - lit)


def rim(colour, alpha, depth, span):
    """Screens light on pixels whose neighbour towards the upper left is empty or well behind."""
    far = np.where(alpha == 1, depth, np.inf)
    step = RIM_STEP * span
    k = RIM_WIDTH * SUPERSAMPLE

    def shifted(dy, dx):
        out = np.full_like(far, np.inf)
        h, w = far.shape
        out[max(dy, 0):h + min(dy, 0), max(dx, 0):w + min(dx, 0)] = far[max(-dy, 0):h + min(-dy, 0),
                                                                        max(-dx, 0):w + min(-dx, 0)]
        return out

    edge = np.zeros(far.shape, dtype=bool)
    with np.errstate(invalid="ignore"):
        for dy, dx in ((k, 0), (k, k), (0, k)):
            behind, ahead = shifted(dy, dx), shifted(-dy, -dx)
            # Against the slope carried on from the other side, so that a tilted plate is no edge; nothing
            # thinner than the rim (ahead empty) is lit all over.
            edge |= np.isfinite(far) & np.isfinite(ahead) & (behind - far > step) & (behind - 2 * far + ahead > step)
    # Squared: strong on near-black, faint on light paint.
    colour[edge] += RIM * (1 - colour[edge]) ** 2


def render(rig):
    model = vehicle_def(rig).get("model")
    if model:
        path = resource(model)
    else:
        (path,) = glob.glob(os.path.join(PACK, "assets", NS, "models", "*", rig, f"{rig}.glb"))
    doc, blob = glb.read(path)
    tris, uvs, normals, mats, grafted = gather(doc, blob, part_mounts(rig))
    paint = paint_colour(rig)
    maps = sheets(doc, paint)
    for offset, mount_doc in grafted:
        maps.update({offset + i: sheet for i, sheet in sheets(mount_doc, paint).items() if i >= 0})

    yaw, pitch = np.radians(YAW), np.radians(PITCH)
    right = np.array([np.cos(yaw), 0, -np.sin(yaw)])
    up = np.array([np.sin(pitch) * np.sin(yaw), np.cos(pitch), np.sin(pitch) * np.cos(yaw)])
    forward = np.cross(right, up)

    flat = tris.reshape(-1, 3)
    centre = (flat.min(0) + flat.max(0)) / 2
    view = (flat - centre) @ np.stack([right, up, forward], axis=1)
    view[:, :2] -= (view[:, :2].min(0) + view[:, :2].max(0)) / 2
    span = max(view[:, 0].max() - view[:, 0].min(), view[:, 1].max() - view[:, 1].min()) * 1.06
    px = SIZE * SUPERSAMPLE
    screen = np.empty_like(view)
    screen[:, 0] = (0.5 - view[:, 0] / span) * px
    screen[:, 1] = (0.5 - view[:, 1] / span) * px
    screen[:, 2] = view[:, 2]
    screen = screen.reshape(-1, 3, 3)

    normals = (normals.reshape(-1, 3) @ np.stack([-right, up, -forward], axis=1)).reshape(-1, 3, 3)

    colour = np.zeros((px, px, 3))
    alpha = np.zeros((px, px))
    depth = np.full((px, px), np.inf)
    glass = []
    for i in range(len(screen)):
        sheet = maps[mats[i]]
        if sheet.mode == "BLEND":
            glass.append(i)
            continue
        hit = raster(screen[i], uvs[i], normals[i], sheet, depth)
        if hit is None:
            continue
        ys, xs, z, rgb, texel_alpha, normal = hit
        if sheet.mode == "MASK":
            keep = texel_alpha >= sheet.cutoff
            ys, xs, z, rgb, normal = ys[keep], xs[keep], z[keep], rgb[keep], normal[keep]
        depth[ys, xs] = z
        colour[ys, xs] = shade(rgb, normal)
        alpha[ys, xs] = 1

    # Back to front over the opaque buffer (premultiplied).
    for i in sorted(glass, key=lambda i: -screen[i, :, 2].mean()):
        sheet = maps[mats[i]]
        hit = raster(screen[i], uvs[i], normals[i], sheet, depth)
        if hit is None:
            continue
        ys, xs, _, rgb, texel_alpha, normal = hit
        seen = texel_alpha > 0
        ys, xs, rgb, texel_alpha, normal = ys[seen], xs[seen], rgb[seen], texel_alpha[seen], normal[seen]
        a = np.maximum(texel_alpha, GLASS_MIN_ALPHA)[:, None]
        # Sky reflection: brighter where the pane faces up.
        sky = 0.10 * np.clip(normal[:, 1], 0, 1)[:, None] ** 2 * np.array([0.75, 0.85, 1.0])
        pane = shade(rgb * GLASS_TINT, normal) + sky
        colour[ys, xs] = pane * a + colour[ys, xs] * (1 - a)
        alpha[ys, xs] = a[:, 0] + alpha[ys, xs] * (1 - a[:, 0])

    rim(colour, alpha, depth, span)
    icon = finish(colour, alpha)
    out = os.path.join(PACK, "assets", NS, "textures", "slot", f"{rig}.png")
    icon.save(out)
    covered = float((alpha > 0).sum()) / (px * px)
    print(f"{rig}: {len(tris)} triangles -> {out} ({covered * 100:.1f}% of the icon covered)")


def finish(colour, alpha):
    """Premultiplied supersampled buffers -> SIZE RGBA icon over its outline."""
    def shrink(a):
        return a.reshape(SIZE, SUPERSAMPLE, SIZE, SUPERSAMPLE, -1).mean(axis=(1, 3))

    colour, alpha = shrink(np.clip(colour, 0, 1)), shrink(alpha)
    cover = Image.fromarray(np.round(alpha[..., 0] * 255).astype(np.uint8), "L")
    # Opened first: an outline round a whip antenna reads as a thick grey bar.
    solid = cover.filter(ImageFilter.MinFilter(3)).filter(ImageFilter.MaxFilter(3))
    spread = solid.filter(ImageFilter.MaxFilter(2 * OUTLINE_RADIUS + 1)).filter(ImageFilter.GaussianBlur(0.7))
    under = np.asarray(spread, dtype=np.float64)[..., None] / 255 * OUTLINE_ALPHA * (1 - alpha)
    total = alpha + under
    rgb = (colour + under * np.array(OUTLINE_COLOUR) / 255) / np.where(total == 0, 1, total)
    rgba = np.round(np.clip(np.concatenate([rgb, total], axis=2), 0, 1) * 255).astype(np.uint8)
    return Image.fromarray(rgba, "RGBA")


def raster(tri, uv, normals, sheet, depth):
    """Fragments of one triangle in front of `depth`: (ys, xs, z, rgb, alpha, view normal), or None."""
    lo = np.floor(tri[:, :2].min(0)).astype(int)
    hi = np.ceil(tri[:, :2].max(0)).astype(int)
    lo = np.maximum(lo, 0)
    hi = np.minimum(hi, depth.shape[0] - 1)
    if lo[0] > hi[0] or lo[1] > hi[1]:
        return None
    ys, xs = np.mgrid[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1]
    px = xs + 0.5
    py = ys + 0.5
    (x0, y0), (x1, y1), (x2, y2) = tri[0, :2], tri[1, :2], tri[2, :2]
    area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
    # Screen y runs down: a front face has negative area. Culled as in game, or inner linings fight the hull.
    if abs(area) < 1e-9 or (area > 0 and not sheet.double_sided):
        return None
    w0 = ((x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)) / area
    w1 = ((x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)) / area
    w2 = 1 - w0 - w1
    z = w0 * tri[0, 2] + w1 * tri[1, 2] + w2 * tri[2, 2]
    winner = (w0 >= 0) & (w1 >= 0) & (w2 >= 0) & (z < depth[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1])
    if not winner.any():
        return None
    weights = np.stack([w0[winner], w1[winner], w2[winner]], axis=1)
    u, v = (weights @ uv).T
    texels = abs((uv[1, 0] - uv[0, 0]) * (uv[2, 1] - uv[0, 1]) - (uv[2, 0] - uv[0, 0]) * (uv[1, 1] - uv[0, 1]))
    texels *= sheet.base.size[0] * sheet.base.size[1]
    lod = max(0, int(0.5 * np.log2(texels / abs(area)) + 0.5)) if texels > 0 else 0
    rgb, alpha = sheet.sample(u, v, lod)
    normal = unit(weights @ normals)
    if area > 0:
        normal[normal[:, 2] < 0] *= -1
    return ys[winner], xs[winner], z[winner], rgb, alpha, normal


if __name__ == "__main__":
    args = sys.argv[1:]
    if args[:1] == ["--pack"]:
        PACK = os.path.abspath(args[1])
        args = args[2:]
    os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
    for name in args or ["m983", "mim104"]:
        if ":" in name:
            NS, name = name.split(":", 1)
        render(name)

#!/usr/bin/env python3
"""Hidden-triangle cull + offline renderer for staged glTF models.

    python3 tools/mesh_cull.py cull <in.glb> <out.glb> [--views-box x0,y0,z0,x1,y1,z1 ...] [--report]
    python3 tools/mesh_cull.py diff <a.glb> <b.glb> <out_dir>      pixel diff of two models, 8 exterior angles

Visible = some sample point of the triangle sees a clear line to infinity (any of `DIRECTIONS` sphere directions) or to an
interior viewpoint (`--views-box`: boxes in model space, sampled on a grid: seats, standing room). Both faces count (material
double sided). Occluders = opaque triangles of the SAME movable group only (moving groups: any part frame / door / turret
subtree; static = everything else, which occludes only static): a part cannot be culled by a neighbour that moves away.
Triangle whose texels include alpha < 0.5 never occludes. Partly covered triangles stay whole (conservative). Grazing
angles `|cos| < MIN_COS` are not views.
Textures / UVs / vertex data untouched: kept triangles are copied bit-exact, unused vertices dropped.
"""
import argparse
import multiprocessing
import os
import sys

for _v in ("OPENBLAS_NUM_THREADS", "OMP_NUM_THREADS", "MKL_NUM_THREADS"):
    os.environ.setdefault(_v, "1")

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import convert_pack as cp  # noqa: E402

PACK = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src/main/resources/combinedassault_packs/combinedassault")
DIRECTIONS = 384
VIEW_PASSES = ((320, 1280), (320, 1536))
MIN_COS = 0.03
OFFSET = 2e-4
HIDDEN = ("hit_", "socket_", "collider_")
COMPONENT = {5120: np.int8, 5121: np.uint8, 5122: np.int16, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
WIDTH = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}


def fibonacci(n):
    k = np.arange(n) + 0.5
    phi = np.arccos(1 - 2 * k / n)
    theta = np.pi * (1 + 5 ** 0.5) * k
    return np.stack([np.cos(theta) * np.sin(phi), np.cos(phi), np.sin(theta) * np.sin(phi)], axis=1)


# ---------------------------------------------------------------- glTF access

def read_accessor(g, index):
    acc = g.doc["accessors"][index]
    view = g.doc["bufferViews"][acc["bufferView"]]
    dtype = COMPONENT[acc["componentType"]]
    width = WIDTH[acc["type"]]
    size = np.dtype(dtype).itemsize
    start = view.get("byteOffset", 0) + acc.get("byteOffset", 0)
    stride = view.get("byteStride") or width * size
    raw = np.frombuffer(bytes(g.buffers[view["buffer"]]), dtype=np.uint8, count=stride * acc["count"], offset=start)
    rows = raw.reshape(acc["count"], stride)[:, :width * size]
    return np.ascontiguousarray(rows).view(dtype).reshape(acc["count"], width)


def drawn(g, i):
    """Node i and every ancestor visible (not hit_ / socket_ / collider_ / gemrenderHidden)."""
    while True:
        n = g.nodes[i]
        if n.get("name", "").startswith(HIDDEN) or (n.get("extras") or {}).get("gemrenderHidden"):
            return False
        if i not in g.parent:
            return True
        i = g.parent[i]


def moving_root(g, i):
    """Nearest ancestor-or-self that moves relative to `body` (role part / door / turret...), else None (static)."""
    while True:
        role = (g.nodes[i].get("extras") or {}).get(cp.ROLE)
        if role in ("part", "pitch"):
            return i
        if i not in g.parent:
            return None
        i = g.parent[i]


class Soup:
    """Every drawn triangle of a glTF, world space. prim[i] = (node, primitive index, triangle index in primitive)."""

    def __init__(self, g):
        self.g = g
        pos, uv, mat, group, ref = [], [], [], [], []
        for i, n in enumerate(g.nodes):
            if "mesh" not in n or not drawn(g, i):
                continue
            world = g.world(i)
            root = moving_root(g, i)
            for p, prim in enumerate(g.doc["meshes"][n["mesh"]]["primitives"]):
                a = prim["attributes"]
                v = read_accessor(g, a["POSITION"]).astype(np.float64)
                v = v @ world[:3, :3].T + world[:3, 3]
                t = read_accessor(g, a["TEXCOORD_0"]).astype(np.float64) if "TEXCOORD_0" in a else np.zeros((len(v), 2))
                idx = read_accessor(g, prim["indices"]).astype(np.int64).reshape(-1, 3)
                pos.append(v[idx])
                uv.append(t[idx])
                mat.append(np.full(len(idx), prim.get("material", -1)))
                group.append(np.full(len(idx), -1 if root is None else root))
                ref.append(np.stack([np.full(len(idx), i), np.full(len(idx), p), np.arange(len(idx))], axis=1))
        self.pos = np.concatenate(pos)
        self.uv = np.concatenate(uv)
        self.mat = np.concatenate(mat)
        self.group = np.concatenate(group)
        self.ref = np.concatenate(ref)
        self.sheets = sheets(g)
        self.double = np.array([self.sheets[int(m)]["double"] for m in self.mat])
        self.opaque = self._opaque()

    def _opaque(self):
        """False where a triangle covers any texel with alpha < 0.5 (alpha-tested hole: light passes) or a blended material."""
        out = np.ones(len(self.pos), dtype=bool)
        for m, sheet in self.sheets.items():
            sel = np.nonzero(self.mat == m)[0]
            if not len(sel):
                continue
            if sheet["blend"]:
                out[sel] = False
            elif sheet["alpha"] is not None:
                alpha = sheet["alpha"]
                h, w = alpha.shape
                for k in sel:
                    if (self.texels(self.uv[k], alpha, w, h) < 0.5).any():
                        out[k] = False
        return out


    @staticmethod
    def texels(uv, alpha, w, h):
        """Alpha of every texel centre inside the uv triangle (centroid texel when none)."""
        p = uv * [w, h]
        lo = np.floor(p.min(0)).astype(int)
        hi = np.ceil(p.max(0)).astype(int)
        ys, xs = np.mgrid[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1]
        px, py = xs + 0.5, ys + 0.5
        (x0, y0), (x1, y1), (x2, y2) = p
        area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if abs(area) > 1e-12:
            w0 = ((x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)) / area
            w1 = ((x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)) / area
            inside = (w0 >= 0) & (w1 >= 0) & (w0 + w1 <= 1)
            if inside.any():
                return alpha[np.clip(ys[inside], 0, h - 1) % h, np.clip(xs[inside], 0, w - 1) % w]
        c = p.mean(0).astype(int)
        return np.array([alpha[c[1] % h, c[0] % w]])


def sheets(g):
    """Material index -> {rgb, alpha, blend}; texture resolved by image `extras.resourceLocation` under the default pack."""
    out = {-1: {"rgb": np.ones((1, 1, 3)), "alpha": None, "blend": False, "double": True}}
    for index, material in enumerate(g.doc.get("materials", [])):
        pbr = material.get("pbrMetallicRoughness", {})
        factor = np.asarray(pbr.get("baseColorFactor", [1, 1, 1, 1]), dtype=np.float64)
        rgb, alpha = np.ones((1, 1, 3)), None
        if "baseColorTexture" in pbr:
            image = g.doc["images"][g.doc["textures"][pbr["baseColorTexture"]["index"]]["source"]]
            ns, path = image["extras"]["resourceLocation"].split(":", 1)
            im = np.asarray(Image.open(os.path.join(PACK, "assets", ns, path)).convert("RGBA"), dtype=np.float64) / 255
            rgb, alpha = im[..., :3], im[..., 3]
        mode = material.get("alphaMode", "OPAQUE")
        out[index] = {"rgb": rgb * factor[:3], "alpha": alpha if mode == "MASK" else None,
                      "blend": mode == "BLEND" or (mode != "MASK" and factor[3] < 0.99),
                      "double": bool(material.get("doubleSided", False))}
    return out


# ---------------------------------------------------------------- visibility

def plane_data(tris):
    v0, v1, v2 = tris[:, 0], tris[:, 1], tris[:, 2]
    n = np.cross(v1 - v0, v2 - v0)
    m = [np.cross(n, b - a) for a, b in ((v0, v1), (v1, v2), (v2, v0))]
    c = [(np.einsum("ij,ij->i", mk, a)) for mk, a in zip(m, (v0, v1, v2))]
    return n, np.einsum("ij,ij->i", n, v0), m, c


def blocked(o, d, tmax, occ):
    """Per ray: any occluder hit with 0 < t < tmax (tmax = inf for rays to infinity). o, d (R, 3). occ = plane_data."""
    n, k, m, c = occ
    nd = d @ n.T
    with np.errstate(divide="ignore", invalid="ignore"):
        t = (k[None, :] - o @ n.T) / nd
    ok = (np.abs(nd) > 1e-12) & (t > 0) & (t < tmax[:, None])
    for mk, ck in zip(m, c):
        q = o @ mk.T + t * (d @ mk.T) - ck[None, :]
        ok &= q >= -1e-9
    return ok.any(axis=1)


def samples(tri, count):
    """Barycentric sample points, centroid first."""
    pts = [(1 / 3, 1 / 3, 1 / 3), (.8, .1, .1), (.1, .8, .1), (.1, .1, .8), (.45, .45, .1), (.1, .45, .45), (.45, .1, .45)]
    s = 4
    while len(pts) < count:
        for i in range(s + 1):
            for j in range(s + 1 - i):
                pts.append(((i + .5) / (s + 1.5), (j + .5) / (s + 1.5), 0))
        pts = pts[:count] if len(pts) >= count else pts
        s *= 2
    w = np.array(pts[:count])
    w[:, 2] = np.where(w[:, 2] == 0, 1 - w[:, 0] - w[:, 1], w[:, 2])
    return w @ tri


_STATE = {}


def _init(state):
    _STATE.update(state)


def _escapes(pts, nrm, side, dirs, data, chunk=768):
    """Any ray from a sample point leaving through `side` (+1 front, -1 back) of the triangle clear to infinity."""
    cos = dirs @ nrm
    use = dirs[side * cos >= MIN_COS]
    nd = len(use)
    if not nd:
        return False
    total = len(pts) * nd
    for start in range(0, total, chunk):
        k = np.arange(start, min(start + chunk, total))
        o = pts[k // nd] + side * nrm * OFFSET
        if not blocked(o, use[k % nd], np.full(len(k), np.inf), data).all():
            return True
    return False


def _visible_one(k):
    s = _STATE
    tris, normals, occ, eyes = s["tris"], s["normals"], s["occ"][s["group"][k]], s["eyes"]
    tri, nrm = tris[k], normals[k]
    area = np.linalg.norm(np.cross(tri[1] - tri[0], tri[2] - tri[0])) / 2
    pts = samples(tri, int(np.clip(np.ceil(area / 0.004), 7, 60)))
    keep = occ["mask"].copy()
    keep[k] = False
    data = plane_data(tris[occ["index"][keep[occ["index"]]]])
    sides = (1.0, -1.0) if s["double"][k] else (1.0,)
    if any(_escapes(pts, nrm, side, s["dirs"], data) for side in sides):
        return True
    for lo in range(0, len(pts) * len(eyes), 768):
        k2 = np.arange(lo, min(lo + 768, len(pts) * len(eyes)))
        o = pts[k2 // len(eyes)]
        d = eyes[k2 % len(eyes)] - o
        dist = np.linalg.norm(d, axis=1)
        d /= dist[:, None]
        facing = d @ nrm
        side = np.sign(facing)
        ok = np.abs(facing) >= MIN_COS
        if not s["double"][k]:
            ok &= facing > 0
        o = o + side[:, None] * nrm * OFFSET
        if (ok & ~blocked(o, d, dist - OFFSET, data)).any():
            return True
    return False


def basis(forward):
    """right, up with right x up = forward (toward the viewer)."""
    ref = np.array([0.0, 1.0, 0.0]) if abs(forward[1]) < 0.98 else np.array([1.0, 0.0, 0.0])
    right = np.cross(ref, forward)
    right /= np.linalg.norm(right)
    return right, np.cross(forward, right)


def _view_ids(forward):
    """Triangle ids with >= 1 pixel in an orthographic id render along `forward`; each group drawn alone (own occluders)."""
    s = _STATE
    soup, size, frame = s["soup"], s["size"], s["frame"]
    right, up = basis(forward)
    view = (soup.pos - frame[0]) @ np.stack([right, up, forward], axis=1)
    scr = view.copy()
    scr[..., 0] = (view[..., 0] / frame[1] + 0.5) * size
    scr[..., 1] = (0.5 - view[..., 1] / frame[1]) * size
    scr[..., 2] = -view[..., 2]
    n = np.cross(soup.pos[:, 1] - soup.pos[:, 0], soup.pos[:, 2] - soup.pos[:, 0])
    facing = n @ forward
    seen = np.zeros(len(soup.pos), dtype=bool)
    for gid in np.unique(soup.group):
        depth = np.full((size, size), np.inf)
        ident = np.full((size, size), -1, dtype=np.int64)
        for k in np.nonzero(soup.group == gid)[0]:
            sheet = soup.sheets[int(soup.mat[k])]
            if not soup.double[k] and facing[k] <= 0 or abs(facing[k]) < 1e-12:
                continue
            raster_ids(scr[k], soup.uv[k], sheet, depth, ident, k)
        seen[np.unique(ident[ident >= 0])] = True
    return seen


def raster_ids(tri, uv, sheet, depth, ident, k):
    size = depth.shape[0]
    lo = np.maximum(np.floor(tri[:, :2].min(0)).astype(int), 0)
    hi = np.minimum(np.ceil(tri[:, :2].max(0)).astype(int), size - 1)
    if lo[0] > hi[0] or lo[1] > hi[1]:
        return
    ys, xs = np.mgrid[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1]
    px, py = xs + 0.5, ys + 0.5
    (x0, y0), (x1, y1), (x2, y2) = tri[0, :2], tri[1, :2], tri[2, :2]
    area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
    if abs(area) < 1e-12:
        return
    w0 = ((x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)) / area
    w1 = ((x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)) / area
    w2 = 1 - w0 - w1
    inside = (w0 >= 0) & (w1 >= 0) & (w2 >= 0)
    z = w0 * tri[0, 2] + w1 * tri[1, 2] + w2 * tri[2, 2]
    window = depth[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1]
    win = inside & (z < window)
    if sheet["alpha"] is not None and win.any():
        a = sheet["alpha"]
        u = (w0 * uv[0, 0] + w1 * uv[1, 0] + w2 * uv[2, 0]) % 1.0
        v = (w0 * uv[0, 1] + w1 * uv[1, 1] + w2 * uv[2, 1]) % 1.0
        win &= a[np.clip((v * a.shape[0]).astype(int), 0, a.shape[0] - 1),
                 np.clip((u * a.shape[1]).astype(int), 0, a.shape[1] - 1)] >= 0.5
    if win.any():
        window[win] = z[win]
        ident[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1][win] = k


def view_pass(soup, views, size, seed, workers=None):
    """bool per triangle: seen in some pixel of `views` orthographic id renders (sphere directions turned by `seed`)."""
    _STATE.update({"soup": soup, "size": size, "frame": framing(soup)})
    q, _ = np.linalg.qr(np.random.default_rng(seed).normal(size=(3, 3)))
    with multiprocessing.get_context("fork").Pool(workers or min(24, os.cpu_count())) as pool:
        seen = pool.map(_view_ids, list(fibonacci(views) @ q.T), chunksize=1)
    return np.any(seen, axis=0)


def visibility(soup, eyes=(), workers=None):
    """bool per triangle: id renders first, rays for what they did not see."""
    tris = soup.pos
    n = np.cross(tris[:, 1] - tris[:, 0], tris[:, 2] - tris[:, 0])
    length = np.linalg.norm(n, axis=1)
    normals = n / np.maximum(length, 1e-30)[:, None]
    degenerate = length < 1e-12
    vis = np.zeros(len(tris), dtype=bool)
    for seed, (views, size) in enumerate(VIEW_PASSES):
        vis |= view_pass(soup, views, size, seed, workers)
        print(f"  id renders {seed}: {int(vis.sum())} / {len(vis)} seen", flush=True)
    occ = {}
    for gid in np.unique(soup.group):
        index = np.nonzero((soup.group == gid) & soup.opaque & ~degenerate)[0]
        mask = np.zeros(len(tris), dtype=bool)
        mask[index] = True
        occ[gid] = {"index": index, "mask": mask}
    state = {"tris": tris, "normals": normals, "occ": occ, "group": soup.group, "dirs": fibonacci(DIRECTIONS),
             "double": soup.double,
             "eyes": np.asarray(eyes, dtype=np.float64).reshape(-1, 3)}
    todo = [k for k in range(len(tris)) if not degenerate[k] and not vis[k]]
    _init(state)
    with multiprocessing.get_context("fork").Pool(workers or min(24, os.cpu_count())) as pool:
        result = pool.map(_visible_one, todo, chunksize=4)
    vis[todo] = result
    return vis


def eye_grid(box, step=0.25):
    lo, hi = np.asarray(box[:3], float), np.asarray(box[3:], float)
    axes = [np.arange(a + step / 2, b, step) if b - a > step else [(a + b) / 2] for a, b in zip(lo, hi)]
    return np.stack(np.meshgrid(*axes, indexing="ij"), axis=-1).reshape(-1, 3)


# ---------------------------------------------------------------- glTF rewrite

def apply(g, soup, vis):
    """Drop invisible triangles from every drawn primitive; vertex data of kept triangles copied as is."""
    import struct
    views = g.doc["bufferViews"]
    accs = g.doc["accessors"]
    buf = g.buffers[0]
    by_prim = {}
    for k, (node, p, t) in enumerate(soup.ref):
        by_prim.setdefault((int(node), int(p)), []).append((int(t), bool(vis[k])))
    removed = 0
    for (node, p), tris in by_prim.items():
        prim = g.doc["meshes"][g.nodes[node]["mesh"]]["primitives"][p]
        keep = np.array([v for _, v in sorted(tris)])
        if keep.all():
            continue
        removed += int((~keep).sum())
        idx = read_accessor(g, prim["indices"]).reshape(-1, 3)[keep]
        used = np.unique(idx)
        remap = np.full(used.max() + 1 if len(used) else 1, -1)
        remap[used] = np.arange(len(used))
        new = {}
        for name, a in prim["attributes"].items():
            data = read_accessor(g, a)[used]
            acc = accs[a]
            dtype = COMPONENT[acc["componentType"]]
            while len(buf) % 4:
                buf.append(0)
            views.append({"buffer": 0, "byteOffset": len(buf), "byteLength": data.nbytes, "target": 34962})
            buf += np.ascontiguousarray(data.astype(dtype)).tobytes()
            entry = {"bufferView": len(views) - 1, "componentType": acc["componentType"], "count": len(data), "type": acc["type"]}
            if name == "POSITION" and len(data):
                entry["min"] = [float(x) for x in data.min(0)]
                entry["max"] = [float(x) for x in data.max(0)]
            if acc.get("normalized"):
                entry["normalized"] = True
            accs.append(entry)
            new[name] = len(accs) - 1
        while len(buf) % 4:
            buf.append(0)
        flat = remap[idx].astype(np.uint32).reshape(-1)
        views.append({"buffer": 0, "byteOffset": len(buf), "byteLength": flat.nbytes, "target": 34963})
        buf += flat.tobytes()
        accs.append({"bufferView": len(views) - 1, "componentType": 5125, "count": len(flat), "type": "SCALAR"})
        prim["attributes"] = new
        prim["indices"] = len(accs) - 1
    g.compact()
    return removed


# ---------------------------------------------------------------- render

def cameras(n=8, pitch_deg=(20, 20, 20, 20, 20, 20, 20, 20)):
    """Exterior angles: 6 horizontal-ish + top + bottom-ish."""
    out = [(yaw, 20) for yaw in range(0, 360, 60)]
    out += [(30, 80), (210, -25)]
    return out[:n]


def render(soup, yaw, pitch, size=768, tris_keep=None, ids=False, frame=None):
    """Orthographic textured render (back faces culled unless the material is double sided; alpha test; headlight shade),
    camera elevation = pitch deg above the horizon, x right, y up (right handed). frame = (centre, span) from another soup => same framing.
    Returns rgb uint8 (and id buffer)."""
    yaw, pitch = np.radians(yaw), np.radians(-pitch)
    right = np.array([np.cos(yaw), 0, -np.sin(yaw)])
    up = np.array([np.sin(pitch) * np.sin(yaw), np.cos(pitch), np.sin(pitch) * np.cos(yaw)])
    forward = np.cross(right, up)
    tris = soup.pos
    flat = tris.reshape(-1, 3)
    centre = (flat.min(0) + flat.max(0)) / 2
    span = float(np.linalg.norm(flat.max(0) - flat.min(0))) * 1.02
    if frame is not None:
        centre, span = frame
    basis = np.stack([right, up, forward], axis=1)
    view = (tris - centre) @ basis
    scr = view.copy()
    scr[..., 0] = (view[..., 0] / span + 0.5) * size
    scr[..., 1] = (0.5 - view[..., 1] / span) * size
    scr[..., 2] = -view[..., 2]
    n = np.cross(tris[:, 1] - tris[:, 0], tris[:, 2] - tris[:, 0])
    n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-30)
    facing = n @ forward
    shade = 0.45 + 0.55 * np.abs(facing)
    colour = np.zeros((size, size, 3))
    depth = np.full((size, size), np.inf)
    ident = np.full((size, size), -1, dtype=np.int64)
    for k in range(len(tris)) if tris_keep is None else np.nonzero(tris_keep)[0]:
        sheet = soup.sheets[int(soup.mat[k])]
        if not sheet["double"] and facing[k] <= 0:
            continue
        raster(scr[k], soup.uv[k], shade[k], sheet, colour, depth, ident, k)
    img = (np.clip(colour, 0, 1) * 255).astype(np.uint8)
    return (img, ident) if ids else img


def ray_render(soup, eye, look, fov=90.0, size=256, up=(0.0, 1.0, 0.0), chunk=1024):
    """Perspective render by nearest ray hit (same culling / alpha rules as render()): rgb uint8 (size, size, 3).
    Interior views: eye inside the model."""
    eye = np.asarray(eye, float)
    f = np.asarray(look, float)
    f /= np.linalg.norm(f)
    r = np.cross(f, up)
    r /= np.linalg.norm(r)
    u = np.cross(r, f)
    half = np.tan(np.radians(fov) / 2)
    ax = (np.arange(size) + 0.5) / size * 2 - 1
    xs, ys = np.meshgrid(ax * half, -ax * half)
    dirs = (f[None, None] + xs[..., None] * r + ys[..., None] * u).reshape(-1, 3)
    dirs /= np.linalg.norm(dirs, axis=1, keepdims=True)
    tris = soup.pos
    n, k, m, c = plane_data(tris)
    norm = np.linalg.norm(n, axis=1)
    out = np.zeros((len(dirs), 3))
    for lo in range(0, len(dirs), chunk):
        d = dirs[lo:lo + chunk]
        o = np.broadcast_to(eye, d.shape)
        nd = d @ n.T
        with np.errstate(divide="ignore", invalid="ignore"):
            t = (k[None, :] - o @ n.T) / nd
        ok = (np.abs(nd) > 1e-12) & (t > 1e-6)
        ok &= soup.double[None, :] | (nd < 0)
        e = []
        for mk, ck in zip(m, c):
            q = o @ mk.T + t * (d @ mk.T) - ck[None, :]
            e.append(q)
            ok &= q >= -1e-9
        t = np.where(ok, t, np.inf)
        rows = np.arange(len(d))
        pending = rows[ok.any(axis=1)]
        while len(pending):
            j = np.argmin(t[pending], axis=1)
            w = np.stack([e[1][pending, j], e[2][pending, j], e[0][pending, j]], axis=1) / norm[j][:, None] ** 2
            uv = np.einsum("ri,rij->rj", w, soup.uv[j])
            rgb = np.zeros((len(pending), 3))
            keep = np.zeros(len(pending), dtype=bool)
            for mat in np.unique(soup.mat[j]):
                sel = soup.mat[j] == mat
                sheet = soup.sheets[int(mat)]
                img = sheet["rgb"]
                tx = np.clip(uv[sel, 0] % 1.0 * img.shape[1], 0, img.shape[1] - 1).astype(int)
                ty = np.clip(uv[sel, 1] % 1.0 * img.shape[0], 0, img.shape[0] - 1).astype(int)
                rgb[sel] = img[ty, tx]
                keep[sel] = True if sheet["alpha"] is None else sheet["alpha"][ty, tx] >= 0.5
            shade = 0.45 + 0.55 * np.abs(np.einsum("ri,ri->r", d[pending], n[j]) / norm[j])
            out[lo + pending[keep]] = rgb[keep] * shade[keep, None]
            t[pending[~keep], j[~keep]] = np.inf
            pending = pending[~keep]
            pending = pending[np.isfinite(t[pending]).any(axis=1)]
    return (np.clip(out, 0, 1) * 255).astype(np.uint8).reshape(size, size, 3)


def framing(soup):
    flat = soup.pos.reshape(-1, 3)
    return (flat.min(0) + flat.max(0)) / 2, float(np.linalg.norm(flat.max(0) - flat.min(0))) * 1.02


def raster(tri, uv, shade, sheet, colour, depth, ident, k):
    size = colour.shape[0]
    lo = np.maximum(np.floor(tri[:, :2].min(0)).astype(int), 0)
    hi = np.minimum(np.ceil(tri[:, :2].max(0)).astype(int), size - 1)
    if lo[0] > hi[0] or lo[1] > hi[1]:
        return
    ys, xs = np.mgrid[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1]
    px, py = xs + 0.5, ys + 0.5
    (x0, y0), (x1, y1), (x2, y2) = tri[0, :2], tri[1, :2], tri[2, :2]
    area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
    if abs(area) < 1e-9:
        return
    w0 = ((x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)) / area
    w1 = ((x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)) / area
    w2 = 1 - w0 - w1
    inside = (w0 >= 0) & (w1 >= 0) & (w2 >= 0)
    if not inside.any():
        return
    z = w0 * tri[0, 2] + w1 * tri[1, 2] + w2 * tri[2, 2]
    window = depth[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1]
    win = inside & (z < window)
    rgb = sheet["rgb"]
    u = w0 * uv[0, 0] + w1 * uv[1, 0] + w2 * uv[2, 0]
    v = w0 * uv[0, 1] + w1 * uv[1, 1] + w2 * uv[2, 1]
    tx = np.clip((u % 1.0 * rgb.shape[1]).astype(int), 0, rgb.shape[1] - 1)
    ty = np.clip((v % 1.0 * rgb.shape[0]).astype(int), 0, rgb.shape[0] - 1)
    if sheet["alpha"] is not None:
        win &= sheet["alpha"][ty, tx] >= 0.5
    if not win.any():
        return
    window[win] = z[win]
    colour[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1][win] = (rgb[ty, tx] * shade)[win]
    ident[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1][win] = k


# ---------------------------------------------------------------- CLI

def cull_glb(src, dst, boxes=(), report=True):
    g = cp.Gltf(src, lambda rl: sys.exit("external buffer"))
    soup = Soup(g)
    eyes = np.concatenate([eye_grid(b) for b in boxes]) if boxes else np.zeros((0, 3))
    vis = visibility(soup, eyes)
    before = len(vis)
    removed = apply(g, soup, vis)
    g.save(dst, None)
    if report:
        by_node = {}
        for (node, _, _), v in zip(soup.ref, vis):
            c = by_node.setdefault(g.nodes[int(node)].get("name", str(node)) if int(node) < len(g.nodes) else str(node), [0, 0])
            c[0] += 1
            c[1] += int(not v)
        for name, (total, gone) in sorted(by_node.items()):
            print(f"  {name}: {total} -> {total - gone}")
        print(f"{src}: {before} -> {before - removed} triangles ({removed} hidden, {100 * removed / before:.1f} %)")
    return before, before - removed


def diff(a, b, out_dir):
    os.makedirs(out_dir, exist_ok=True)
    sa, sb = Soup(cp.Gltf(a, lambda rl: sys.exit("ext"))), Soup(cp.Gltf(b, lambda rl: sys.exit("ext")))
    worst = 0
    for yaw, pitch in cameras():
        ia = render(sa, yaw, pitch, 768, frame=framing(sa))
        ib = render(sb, yaw, pitch, 768, frame=framing(sa))
        delta = np.abs(ia.astype(int) - ib.astype(int)).max(axis=2)
        bad = int((delta > 0).sum())
        worst = max(worst, bad)
        Image.fromarray(np.concatenate([ia, ib, np.repeat((np.minimum(delta * 8, 255)).astype(np.uint8)[..., None], 3, axis=2)], axis=1)).save(
            os.path.join(out_dir, f"diff_{yaw}_{pitch}.png"))
        print(f"yaw {yaw:4} pitch {pitch:4}: {bad} differing pixels")
    return worst


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("cull")
    c.add_argument("src")
    c.add_argument("dst")
    c.add_argument("--views-box", action="append", default=[], type=lambda s: [float(x) for x in s.split(",")])
    d = sub.add_parser("diff")
    d.add_argument("a")
    d.add_argument("b")
    d.add_argument("out")
    for sp in (c, d):
        sp.add_argument("--pack", help="pack root the textures resolve in (default: built-in pack)")
    args = ap.parse_args()
    if args.pack:
        PACK = os.path.abspath(args.pack)
    if args.cmd == "cull":
        cull_glb(args.src, args.dst, args.views_box)
    else:
        diff(args.a, args.b, args.out)

#!/usr/bin/env python3
"""Derive <tex>_damaged.png and <tex>_wrecked.png from each glTF display's base-colour texture.

    python3 tools/damage_textures.py [texture.png ...]      (from combinedassault/; default: every base colour below)

GemRenderModelLoader picks them up by name as variants 1 and 2; hand-painted files of the same name replace these.
Texture space: soot and scorch ignore UV islands (seams accepted). Alpha kept (MASK cut-outs).
<tex>_paint.png present => also <tex>_damaged_paint.png (coverage stripped by soot, scorch, scratches) and
<tex>_wrecked_paint.png (WRECK_PAINT of it left); <tex>_paint_solid.png copied beside each.

Model with a `turret` node => _wrecked by model position (rest pose): turret ring, hatches and engine burnt to ash and
rust, soot round them, scorched paint elsewhere. Shared texels take the hottest of their places.
"""
import glob
import json
import os
import shutil
import struct
import sys
import zlib
from concurrent.futures import ThreadPoolExecutor

import numpy as np
from PIL import Image

PACK = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/textures"
DIRS = ("aircraft", "ground", "emplacement")
SKIP = ("_orm", "_normal", "_ao", "_damaged", "_wrecked", "_paint", "_solid")
WRECK_PAINT = 0.1
# Texels painted past a UV island's edge.
PAD = 2.0


def noise(shape, cell, rng):
    """Value noise: a random grid of `cell` pixels upscaled bicubic, 0..1."""
    h, w = shape
    grid = rng.random((max(2, h // cell + 2), max(2, w // cell + 2)))
    img = Image.fromarray((grid * 255).astype(np.uint8)).resize((w + 2 * cell, h + 2 * cell), Image.BICUBIC)
    return np.asarray(img, float)[cell:cell + h, cell:cell + w] / 255


def fractal(shape, rng, base):
    out = np.zeros(shape)
    amp, total = 1.0, 0.0
    for octave in range(4):
        out += amp * noise(shape, max(2, base >> octave), rng)
        total += amp
        amp *= 0.5
    return out / total


def smooth(x, lo, hi):
    t = np.clip((x - lo) / (hi - lo), 0, 1)
    return t * t * (3 - 2 * t)


def scratches(shape, rng, count):
    """Thin light streaks (bare metal)."""
    h, w = shape
    mask = Image.new("L", (w, h), 0)
    from PIL import ImageDraw
    draw = ImageDraw.Draw(mask)
    for _ in range(count):
        x, y = rng.random() * w, rng.random() * h
        angle = rng.random() * np.pi
        length = (0.02 + rng.random() * 0.06) * w
        draw.line([(x, y), (x + np.cos(angle) * length, y + np.sin(angle) * length)],
                  fill=int(120 + rng.random() * 135), width=max(1, w // 512))
    return np.asarray(mask, float) / 255


def load(glb):
    data = open(glb, "rb").read()
    n = struct.unpack_from("<I", data, 12)[0]
    return json.loads(data[20:20 + n]), data[28 + n:]


def accessor(js, blob, i):
    a = js["accessors"][i]
    view = js["bufferViews"][a["bufferView"]]
    kind = {5126: np.float32, 5123: np.uint16, 5125: np.uint32, 5121: np.uint8}[a["componentType"]]
    k = {"SCALAR": 1, "VEC2": 2, "VEC3": 3}[a["type"]]
    at = view.get("byteOffset", 0) + a.get("byteOffset", 0)
    step = view.get("byteStride", 0) or k * np.dtype(kind).itemsize
    raw = np.frombuffer(blob, np.uint8)[at:]
    rows = np.lib.stride_tricks.as_strided(raw, (a["count"], k * np.dtype(kind).itemsize), (step, 1))
    return np.frombuffer(rows.tobytes(), kind).reshape(a["count"], k)


def poses(js):
    out = {}

    def walk(i, parent):
        node = js["nodes"][i]
        m = np.eye(4)
        if "matrix" in node:
            m = np.array(node["matrix"], float).reshape(4, 4).T
        else:
            x, y, z, w = node.get("rotation", [0, 0, 0, 1])
            m[:3, :3] = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                                  [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                                  [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])
            m[:3, :3] *= np.array(node.get("scale", [1, 1, 1]))
            m[:3, 3] = node.get("translation", [0, 0, 0])
        out[i] = parent @ m
        for c in node.get("children", []):
            walk(c, out[i])

    for root in js["scenes"][js.get("scene", 0)]["nodes"]:
        walk(root, np.eye(4))
    return out


def openings(js, blob, pose):
    """[(centre, half extents, falloff, strength)] of what burns; None without a turret."""
    found, ring = [], None
    for i, node in enumerate(js["nodes"]):
        name = node.get("name", "")
        if name == "turret":
            ring = pose[i][:3, 3]
            found.append((ring, np.array([0.65, 0.1, 0.65]), 0.95, 1.0))
        elif "mesh" in node and (name.startswith("hit_engine") or name.endswith("hatch") or name.endswith("hatch_lid")):
            p = np.concatenate([accessor(js, blob, prim["attributes"]["POSITION"])
                                for prim in js["meshes"][node["mesh"]]["primitives"]]).astype(float)
            p = p @ pose[i][:3, :3].T + pose[i][:3, 3]
            lo, hi = p.min(0), p.max(0)
            if name.startswith("hit_engine"):
                lo[1] = hi[1] - 0.1
                found.append(((lo + hi) / 2, (hi - lo) / 2 * [0.6, 1, 0.6], 0.5, 0.75))
            else:
                found.append(((lo + hi) / 2, (hi - lo) / 2, 0.3, 0.9))
    return found if ring is not None else None


def heat(p, burning):
    out = np.zeros(p.shape[:-1])
    for centre, half, falloff, strength in burning:
        d = np.linalg.norm(np.maximum(np.abs(p - centre) - half, 0), axis=-1)
        out = np.maximum(out, strength * np.exp(-(d / falloff) ** 2))
    return out


def places(texture, shape):
    """Per texel: model position of its hottest use, mask, openings; None => no turreted model wears it."""
    folder = "/models/".join(os.path.dirname(os.path.abspath(texture)).rsplit("/textures/", 1))
    for glb in sorted(glob.glob(folder + "/*.glb")):
        js, blob = load(glb)
        worn = {i for i, m in enumerate(js.get("materials", [])) if "baseColorTexture" in m.get("pbrMetallicRoughness", {})
                and os.path.basename(texture) == os.path.basename(js["images"][js["textures"][
                    m["pbrMetallicRoughness"]["baseColorTexture"]["index"]]["source"]].get("extras", {}).get(
                    "resourceLocation", js["images"][js["textures"][m["pbrMetallicRoughness"]["baseColorTexture"]["index"]][
                        "source"]].get("name", "") + ".png"))}
        pose = poses(js)
        burning = openings(js, blob, pose) if worn else None
        if burning is None:
            continue
        h, w = shape
        at = np.zeros((h, w, 3), np.float32)
        hot = np.full((h, w), -1.0, np.float32)
        for i, node in enumerate(js["nodes"]):
            if "mesh" not in node or i not in pose or node.get("extras", {}).get("gemrenderHidden"):
                continue
            for prim in js["meshes"][node["mesh"]]["primitives"]:
                if prim.get("material") not in worn:
                    continue
                p = accessor(js, blob, prim["attributes"]["POSITION"]) @ pose[i][:3, :3].T + pose[i][:3, 3]
                uv = accessor(js, blob, prim["attributes"]["TEXCOORD_0"]) * [w, h] - 0.5
                for tri in accessor(js, blob, prim["indices"]).reshape(-1, 3):
                    fill(at, hot, uv[tri], p[tri], burning)
        return at, hot >= 0, burning
    return None


def fill(at, hot, uv, p, burning):
    h, w = hot.shape
    x0, y0 = np.maximum(np.floor(uv.min(0)).astype(int) - 1, 0)
    x1, y1 = np.minimum(np.ceil(uv.max(0)).astype(int) + 2, [w, h])
    a, b = uv[1] - uv[0], uv[2] - uv[0]
    det = a[0] * b[1] - a[1] * b[0]
    if x1 <= x0 or y1 <= y0 or abs(det) < 1e-9:
        return
    gx, gy = np.meshgrid(np.arange(x0, x1) - uv[0][0], np.arange(y0, y1) - uv[0][1])
    s, t = (gx * b[1] - gy * b[0]) / det, (gy * a[0] - gx * a[1]) / det
    inside = (s >= 0) & (t >= 0) & (s + t <= 1)
    ps, pt, pu = (PAD * np.linalg.norm(e) / abs(det) for e in (b, a, b - a))
    near = (s >= -ps) & (t >= -pt) & (s + t <= 1 + pu)
    s, t = np.clip(s, 0, 1)[..., None], np.clip(t, 0, 1)[..., None]
    over = np.maximum(s + t, 1)
    s, t = s / over, t / over
    q = p[0] + s * (p[1] - p[0]) + t * (p[2] - p[0])
    k = heat(q, burning)
    old = hot[y0:y1, x0:x1]
    take = inside & (k > old) | near & (old < 0)
    old[take] = k[take]
    at[y0:y1, x0:x1][take] = q[take]


def lattice(p, size, rng):
    """Value noise over model space, cells of `size` blocks, 0..1: no seams between UV islands."""
    grid = rng.random((32, 32, 32))
    with ThreadPoolExecutor(8) as pool:
        return np.concatenate(list(pool.map(lambda part: sample(grid, part / size + 100), np.array_split(p, 64))))


def sample(grid, q):
    i = np.floor(q).astype(int)
    f = q - i
    f = f * f * (3 - 2 * f)
    out = np.zeros(q.shape[:-1])
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                weight = np.abs(1 - dx - f[..., 0]) * np.abs(1 - dy - f[..., 1]) * np.abs(1 - dz - f[..., 2])
                out += weight * grid[(i[..., 0] + dx) % 32, (i[..., 1] + dy) % 32, (i[..., 2] + dz) % 32]
    return out


def burn(rgb, place, inside, rng):
    """(wrecked rgb, share of paint left)"""
    at, seen, burning = place
    grey = rgb.mean(axis=2, keepdims=True)
    coarse, fine, k = (np.full(seen.shape + (1,), v) for v in (0.5, 0.5, 0.0))
    q = at[seen].astype(float)
    coarse[seen, 0] = lattice(q, 0.55, rng) * 0.6 + lattice(q, 0.21, rng) * 0.4
    fine[seen, 0] = lattice(q, 0.11, rng) * 0.55 + lattice(q, 0.045, rng) * 0.45
    k[seen, 0] = np.maximum(heat(q, burning), 0.33 if inside else 0) + (coarse[seen, 0] - 0.5) * 0.45
    bare = smooth(k, 0.42, 0.72)
    detail = np.clip(grey / max(0.05, float(np.median(grey[seen]))), 0.35, 1.5)
    metal = np.array([0.29, 0.185, 0.125]) * (0.75 + 0.5 * fine)
    ash = np.array([0.40, 0.385, 0.36]) * (0.8 + 0.4 * fine)
    burnt = metal + (ash - metal) * smooth(coarse * 0.6 + fine * 0.4 + 0.15 * smooth(k, 0.8, 1.1), 0.5, 0.66)
    left = (rgb * 0.6 + grey * 0.4) * (0.5 + 0.25 * fine)
    out = left + (burnt * detail - left) * bare
    soot = smooth(k, 0.08, 0.38) * (1 - 0.8 * smooth(k, 0.5, 0.85))
    soot = np.clip(soot * (0.75 + 0.5 * coarse) + 0.35 * smooth(fine, 0.62, 0.8), 0, 0.93)
    out = out * (1 - soot) + np.array([0.035, 0.032, 0.03]) * soot
    return out, ((1 - bare) * (1 - soot))[..., 0]


def derive(path):
    src = Image.open(path)
    alpha = src.getchannel("A") if src.mode == "RGBA" else None
    rgb = np.asarray(src.convert("RGB"), float) / 255
    shape = rgb.shape[:2]
    # _neutral (repaint sheet): same damage pattern as the sheet it stands in for; no burn places, like the plain factory wreck
    rng = np.random.default_rng(zlib.crc32(os.path.basename(path).replace("_neutral", "").encode()))
    base = max(8, shape[1] // 16)
    grey = rgb.mean(axis=2, keepdims=True)

    soot = smooth(fractal(shape, rng, base), 0.55, 0.8)[..., None]
    scorch = smooth(fractal(shape, rng, base * 2), 0.62, 0.72)[..., None]
    streak = scratches(shape, rng, 60 * max(1, shape[1] // 512))[..., None]
    damaged = rgb * (1 - 0.55 * soot)
    damaged = damaged * (1 - 0.35 * scorch) + np.array([0.12, 0.07, 0.04]) * 0.35 * scorch
    damaged = damaged * (1 - streak) + (grey * 0.3 + 0.55) * streak

    char = fractal(shape, rng, base)[..., None]
    rust = np.array([0.30, 0.16, 0.08])
    wrecked = (grey * 0.35 + rgb * 0.05) * (0.45 + 0.35 * char)
    wrecked = wrecked * (1 - 0.4 * scorch) + rust * 0.4 * scorch
    wrecked *= 1 - 0.5 * soot

    kept = WRECK_PAINT
    place = places(path, shape)
    if place is not None:
        wrecked, kept = burn(rgb, place, path.endswith("_interior.png"), rng)
        kept = kept * 0.4

    stem = path[:-4]
    for suffix, data in (("_damaged", damaged), ("_wrecked", wrecked)):
        out = Image.fromarray((np.clip(data, 0, 1) * 255 + 0.5).astype(np.uint8), "RGB")
        if alpha is not None:
            out.putalpha(alpha)
        out.save(stem + suffix + ".png", optimize=True)
        print(stem + suffix + ".png")

    if os.path.exists(stem + "_paint.png"):
        paint = np.asarray(Image.open(stem + "_paint.png").convert("RGBA"), float) / 255
        coverage = paint[..., 3]
        stripped = coverage * (1 - 0.8 * soot[..., 0]) * (1 - scorch[..., 0]) * (1 - streak[..., 0])
        for suffix, left in (("_damaged_paint", stripped), ("_wrecked_paint", coverage * kept)):
            out = paint.copy()
            out[..., 3] = left
            Image.fromarray((out * 255 + 0.5).astype(np.uint8), "RGBA").save(stem + suffix + ".png", optimize=True)
            print(stem + suffix + ".png")
            if os.path.exists(stem + "_paint_solid.png"):
                shutil.copyfile(stem + "_paint_solid.png", stem + suffix + "_solid.png")


def main():
    os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
    files = sys.argv[1:] or [f for d in DIRS for f in sorted(glob.glob(f"{PACK}/{d}/**/*.png", recursive=True))
                             if not any(s in os.path.basename(f) for s in SKIP)]
    for f in files:
        derive(f)


if __name__ == "__main__":
    main()

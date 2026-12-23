"""Bob Semple outer model: hollow hull, hinged rear hatch + driver's shutter, Bren barrels, camouflage sheet.

    python3 tools/internal/semple/outer.py <work dir>      -> <work>/source.glb, sheets into the pack
"""
import math
import os
import subprocess
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(HERE)))
sys.path[:0] = [os.path.join(ROOT, "tools"), os.path.join(ROOT, "tools/internal"), os.path.join(ROOT, "tools/internal/mbt")]
import importlib.util  # noqa: E402

import recut  # noqa: E402
from interior_m1a2_paint import repack  # noqa: E402


def module(name, rel):
    spec = importlib.util.spec_from_file_location(name, os.path.join(ROOT, rel))
    out = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(out)
    return out


pack_glb = module("pack_glb", "tools/glb.py")
mbt = module("mbt_glb", "tools/internal/mbt/glb.py")

SOURCE = "0b216415"
PACK = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault"
MODEL = PACK + "/models/ground/bob_semple/bob_semple.glb"
LINK = PACK + "/models/effect/bob_semple_track_link.glb"
SHEET = PACK + "/textures/ground/bob_semple/bob_semple.png"
SHUTTER = ((0.83, 1.28), (2.31, 2.77), (1.505, 1.70))


def box(x0, x1, y0, y1, z0, z1):
    return [((1, 0, 0), -x0), ((-1, 0, 0), x1), ((0, 1, 0), -y0), ((0, -1, 0), y1), ((0, 0, 1), -z0), ((0, 0, -1), z1)]


def prism(cx, cz, r, y0, y1, n=20):
    return [((0, 1, 0), -y0), ((0, -1, 0), y1)] + [
        ((-math.cos(a), 0, -math.sin(a)), r + cx * math.cos(a) + cz * math.sin(a))
        for a in (2 * math.pi * k / n for k in range(n))]


# crew space: nothing of the old solid blocks stays inside
HOLLOW = [box(-1.262, 1.262, 1.402, 2.768, -2.054, 1.0), box(-0.79, 0.79, 1.03, 1.402, -2.054, 1.95),
          box(-1.262, 1.262, 1.402, 1.875, 1.0, 1.70), box(-1.262, -0.60, 1.875, 2.768, 1.0, 1.44) + [((-0.9814, 0, -0.1918), -0.4756)],
          box(0.60, 1.262, 1.875, 2.768, 1.0, 1.44) + [((0.912, 0, -0.409), -0.211)], box(-0.33, 0.33, 1.875, 2.768, 1.0, 1.72)]
DOOR = box(-0.420, 0.382, 1.410, 2.070, -2.13, -1.95)
RING = prism(0, -0.66, 0.60, 2.70, 2.87)
WINDOW = box(0.885, 1.225, 2.375, 2.715, 1.30, 1.75)
TURRET_IN = prism(0, -0.66, 0.60, 2.84, 3.392)


def carve(poly, planes):
    """Convex polygon (rows xyz + attributes) less a convex region -> pieces outside, None = untouched."""
    rest, out = poly, []
    for n, d in planes:
        s = rest[:, :3] @ np.array(n, float) + d
        kept, away = [], []
        for k in range(len(rest)):
            j = (k + 1) % len(rest)
            (kept if s[k] > 0 else away).append(rest[k])
            if (s[k] > 0) != (s[j] > 0):
                cut = rest[k] + (rest[j] - rest[k]) * (s[k] / (s[k] - s[j]))
                kept.append(cut)
                away.append(cut)
        if len(away) >= 3:
            out.append(np.array(away))
        if len(kept) < 3:
            return None
        rest = np.array(kept)
    return out if area(rest) > 1e-7 else None


def area(p):
    return np.linalg.norm(normal(p)) / 2


def normal(p):
    return sum(np.cross(p[k, :3] - p[0, :3], p[k + 1, :3] - p[0, :3]) for k in range(1, len(p) - 1))


def fan(p):
    return [p[[0, k, k + 1]] for k in range(1, len(p) - 1)]


class Soup:
    """node -> [(class, plate, polygon)] in the vehicle frame."""

    def __init__(self, data):
        tmp = os.path.join(sys.argv[1], "_head.glb")
        with open(tmp, "wb") as f:
            f.write(data)
        self.doc, self.blob = mbt.load(tmp)
        self.world = mbt.world(self.doc)
        self.index = {n["name"]: i for i, n in enumerate(self.doc["nodes"])}
        self.nodes = {}
        for i, node in enumerate(self.doc["nodes"]):
            if "mesh" not in node or node["name"].startswith(("collider", "hit_", "socket")):
                continue
            rows = []
            for prim in self.doc["meshes"][node["mesh"]]["primitives"]:
                name = self.doc["materials"][prim["material"]]["name"]
                kind, _, plate = name.partition("_armor:")
                a = prim["attributes"]
                p = mbt.acc(self.doc, self.blob, a["POSITION"]).astype(float) @ self.world[i][:3, :3].T + self.world[i][:3, 3]
                n = mbt.acc(self.doc, self.blob, a["NORMAL"]).astype(float) @ self.world[i][:3, :3].T
                v = np.hstack([p, n])
                rows += [(kind, plate or None, v[t]) for t in mbt.acc(self.doc, self.blob, prim["indices"]).reshape(-1, 3)]
            self.nodes[node["name"]] = rows

    def cut(self, node, region, pick=lambda kind, p: True):
        out, n = [], 0
        for kind, plate, p in self.nodes[node]:
            r = carve(p, region) if pick(kind, p) else None
            if r is None:
                out.append((kind, plate, p))
                continue
            n += 1
            out += [(kind, plate, t) for q in r for t in fan(q) if area(t) > 1e-7]
        self.nodes[node] = out
        return n

    def take(self, node, to, pick):
        a = self.nodes[node]
        self.nodes[to] = [r for r in a if pick(r)]
        self.nodes[node] = [r for r in a if not pick(r)]
        return len(self.nodes[to])


def barrel(at, d, length, start):
    """Bren barrel + cone flash hider along d."""
    d = np.array(d, float)
    e1 = np.cross(d, (0, 1, 0))
    e2 = np.cross(e1, d)
    out = []
    rings = [(start, 0.0135), (length - 0.10, 0.0125), (length - 0.10, 0.014), (length, 0.023), (length, 0.014), (length - 0.02, 0.0)]
    for (z0, r0), (z1, r1) in zip(rings, rings[1:]):
        for k in range(8):
            a, b = (2 * math.pi * j / 8 for j in (k, k + 1))
            u, v = (e1 * math.cos(t) + e2 * math.sin(t) for t in (a, b))
            q = np.array([[*(at + d * z0 + u * r0), *u], [*(at + d * z0 + v * r0), *v],
                          [*(at + d * z1 + v * r1), *v], [*(at + d * z1 + u * r1), *u]])
            if np.dot(normal(q), u + v) < 0 and r1 > 0.013:
                q = q[::-1]
            out += [("Recesses and gun metal", None, t) for t in fan(q) if area(t) > 1e-8]
    return out


# ------------------------------------------------------------------ sheet

W, H, PPM = 2048, 1024, 148.0
# chart: (axis, sign, left, top, u0, v1): u right, v up as seen from outside
SPAN_Z, SPAN_X = (-2.50, 2.44), (-1.70, 1.70)
CHARTS = {"+x": (4, 4), "-x": (4, 510), "+y": (742, 4), "+z": (742, 514), "-z": (1252, 514)}
TOP = 3.42
TILE = 120
TILES = {"steel": (1480, 8), "dark": (1608, 8), "polished": (1736, 8), "manganese": (1864, 8), "under": (1480, 136)}
CLASS = {"Dark worn track steel": "steel", "Recesses and gun metal": "dark", "Polished track contact edges": "polished",
         "Unpainted track manganese steel": "manganese"}


def flat(chart, p):
    """(u, v) metres in the chart, seen from outside."""
    x, y, z = p[..., 0], p[..., 1], p[..., 2]
    return {"+x": (-z + SPAN_Z[1], y), "-x": (z - SPAN_Z[0], y), "+z": (x - SPAN_X[0], y), "-z": (-x + SPAN_X[1], y),
            "+y": (-z + SPAN_Z[1], -x + SPAN_X[1])}[chart]


def pixel(chart, p):
    u, v = flat(chart, p)
    left, top = CHARTS[chart]
    return np.stack([left + u * PPM, top + (TOP - v) * PPM], -1)


def chart_of(n):
    n = n / np.linalg.norm(n)
    if n[1] < -0.85:
        return "under"
    if n[1] > 0.80:
        return "+y"
    return ("+x" if n[0] > 0 else "-x") if abs(n[0]) >= abs(n[2]) else ("+z" if n[2] > 0 else "-z")


def field(p, seed, waves, n=14):
    rng = np.random.default_rng(seed)
    out = np.zeros(p.shape[:-1])
    for _ in range(n):
        d = rng.normal(size=3)
        d *= 2 * math.pi / rng.uniform(*waves) / np.linalg.norm(d)
        out += np.sin(p @ d + rng.uniform(0, 6.283))
    return out / math.sqrt(n / 2)


GREEN, BROWN, DARKG = np.array((74, 84, 54.0)), np.array((124, 96, 64.0)), np.array((48, 57, 42.0))


def blur(a, r):
    for axis in (0, 1):
        pad = [(r + 1, r) if k == axis else (0, 0) for k in (0, 1)]
        c = np.cumsum(np.pad(a, pad, "edge"), axis)
        n = c.shape[axis]
        a = (np.take(c, range(2 * r + 1, n), axis) - np.take(c, range(0, n - 2 * r - 1), axis)) / (2 * r + 1)
    return a


def tile_noise(rng, cell):
    g = rng.random((TILE // cell, TILE // cell))
    big = np.asarray(Image.fromarray((np.tile(g, (3, 3)) * 255).astype(np.uint8)).resize((TILE * 3, TILE * 3), Image.BICUBIC), float) / 255
    return big[TILE:2 * TILE, TILE:2 * TILE]


def sheet(nodes):
    img = np.full((H, W, 3), GREEN * 0.8)
    for chart in CHARTS:
        depth = np.full((H, W), -1e9)
        point = np.zeros((H, W, 3))
        norm_ = np.zeros((H, W, 3))
        edge = np.zeros((H, W), bool)
        ax, sg = "xyz".index(chart[1]), 1 if chart[0] == "+" else -1
        for name, rows in nodes.items():
            for kind, _, p in rows:
                n = normal(p)
                if kind in CLASS or np.linalg.norm(n) < 1e-9 or chart_of(n) != chart:
                    continue
                q = pixel(chart, p[:, :3])
                x0, y0 = np.floor(q.min(0)).astype(int) - 1
                x1, y1 = np.ceil(q.max(0)).astype(int) + 2
                gx, gy = np.meshgrid(np.arange(x0, x1), np.arange(y0, y1))
                a, b, c = q
                den = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1])
                if abs(den) < 1e-9:
                    continue
                w0 = ((b[1] - c[1]) * (gx + .5 - c[0]) + (c[0] - b[0]) * (gy + .5 - c[1])) / den
                w1 = ((c[1] - a[1]) * (gx + .5 - c[0]) + (a[0] - c[0]) * (gy + .5 - c[1])) / den
                w2 = 1 - w0 - w1
                size = max(np.abs(q - np.roll(q, 1, 0)).max(), 1)
                slack = 0.8 / size
                m = (w0 >= -slack) & (w1 >= -slack) & (w2 >= -slack)
                if not m.any():
                    continue
                at = w0[m][:, None] * p[0, :3] + w1[m][:, None] * p[1, :3] + w2[m][:, None] * p[2, :3]
                yy, xx = gy[m], gx[m]
                ok = (yy >= 0) & (yy < H) & (xx >= 0) & (xx < W)
                yy, xx, at = yy[ok], xx[ok], at[ok]
                front = at[:, ax] * sg > depth[yy, xx]
                yy, xx, at = yy[front], xx[front], at[front]
                depth[yy, xx], point[yy, xx], norm_[yy, xx] = at[:, ax] * sg, at, n / np.linalg.norm(n)
                edge[yy, xx] = kind.startswith("Armor edges")
        has = depth > -1e8
        if not has.any():
            continue
        p = point
        big = field(p * (1, 0.8, 1), 11, (1.3, 2.6)) + 0.16 * field(p, 12, (0.25, 0.5))
        two = field(p * (1, 0.8, 1), 23, (1.4, 2.8)) + 0.16 * field(p, 24, (0.25, 0.5))
        base = np.where((big > 0.28)[..., None], BROWN, GREEN)
        base = np.where((two > 1.05)[..., None], DARKG, base)
        fine = field(p, 5, (0.03, 0.09), 24)
        broad = field(p, 6, (0.4, 1.1))
        k = 1 + 0.030 * fine + 0.045 * broad
        # cavities: depth against its neighbourhood
        d = np.where(has, depth, np.nan)
        fill = np.where(has, depth, depth[has].min())
        soft = blur(fill, 5)
        k *= 1 - np.clip((soft - fill) * 5.5, 0, 0.42)
        # ridges worn and dusty on top, dirty beneath
        ny = norm_[..., 1]
        side = chart != "+y"
        if side:
            k *= 1 + 0.10 * np.clip(ny, 0, 1) - 0.16 * np.clip(-ny, 0, 1)
        gx = np.abs(np.diff(d, axis=1, prepend=np.nan))
        gy = np.abs(np.diff(d, axis=0, prepend=np.nan))
        lip = (np.nan_to_num(gx) > 0.006) | (np.nan_to_num(gy) > 0.006)
        crest = np.abs(np.diff(ny, axis=0, prepend=0)) > 0.9 if side else np.zeros_like(lip)
        chip = field(p, 9, (0.05, 0.16), 20)
        k = np.where(lip, k * 0.80, k)
        out = base * k[..., None]
        worn = (crest | (lip & edge)) & (chip > 1.2)
        out[worn] = out[worn] * 0.45 + np.array((118, 112, 100.0)) * 0.55
        rust = np.clip(field(p * (6, 0.7, 6), 31, (0.5, 1.6)) - 1.35, 0, 1) * (0.9 if side else 0.3)
        out = out * (1 - 0.45 * rust[..., None]) + np.array((112, 66, 38.0)) * 0.45 * rust[..., None]
        # mud from the tracks
        mud = np.clip((1.55 - p[..., 1]) / 1.4 + 0.18 * broad, 0, 1) * 0.55 if side else np.clip(0.07 + 0.06 * broad, 0, 0.2)
        out = out * (1 - np.asarray(mud)[..., None]) + np.array((112, 100, 76.0)) * k[..., None] * np.asarray(mud)[..., None]
        img[has] = out[has]
    rng = np.random.default_rng(4)
    for name, (c, var) in {"steel": ((70, 66, 60), 20), "dark": ((38, 38, 37), 9), "polished": ((142, 138, 130), 26),
                           "manganese": ((88, 80, 70), 22), "under": ((62, 62, 46), 14)}.items():
        x, y = TILES[name]
        t = tile_noise(rng, 6) * 0.5 + tile_noise(rng, 20) * 0.5 - 0.5
        col = np.array(c, float) + t[..., None] * 2 * var
        warm = np.clip(tile_noise(rng, 12) - 0.62, 0, 1)[..., None] * (0 if name == "dark" else 1.6)
        col = col * (1 - warm) + np.array((104, 68, 44.0)) * warm
        img[y - 4:y + TILE + 4, x - 4:x + TILE + 4] = np.pad(col, ((4, 4), (4, 4), (0, 0)), "wrap")
    return Image.fromarray((np.round(img / 2) * 2).clip(0, 255).astype(np.uint8))


def texcoord(kind, p, k):
    n = normal(p)
    c = CLASS.get(kind) or chart_of(n)
    if c in CHARTS:
        return pixel(c, p[:, :3]) / (W, H)
    drop = int(np.argmax(np.abs(n)))
    q = np.delete(p[:, :3], drop, 1)
    q = q - q.min(0)
    s = min(PPM, (TILE - 2) / max(q.max(), 1e-6))
    room = TILE - 1 - q.max(0) * s
    x, y = TILES[c]
    return (np.array((x, y)) + 0.5 + q * s + room * ((k * 0.61803) % 1, (k * 0.7548) % 1)) / (W, H)


# ------------------------------------------------------------------ write

def write(s, path, linings):
    doc, blob = s.doc, bytearray(s.blob)
    classes = sorted({pl for rows in s.nodes.values() for _, pl, _ in rows if pl})
    names = ["paint"] + ["paint_armor:" + c for c in classes] + ["interior_decor"]
    rel = "combinedassault:textures/ground/bob_semple/"
    doc["images"] = [{"mimeType": "image/png", "name": n, "extras": {"resourceLocation": rel + n + ".png"}}
                     for n in ("bob_semple", "bob_semple_interior")]
    doc["samplers"] = [{"magFilter": 9728, "minFilter": 9984}, {"magFilter": 9728, "minFilter": 9984}]
    doc["textures"] = [{"sampler": 0, "source": 0}, {"sampler": 1, "source": 1}]
    doc["materials"] = [{"name": n, "doubleSided": n != "interior_decor", "alphaMode": "OPAQUE", "pbrMetallicRoughness":
                         {"baseColorTexture": {"index": int(n == "interior_decor")}, "metallicFactor": 0}} for n in names]

    def add(a, ctype, kind, target=None, bounds=False):
        while len(blob) % 4:
            blob.append(0)
        raw = a.tobytes()
        view = {"buffer": 0, "byteOffset": len(blob), "byteLength": len(raw)}
        doc["bufferViews"].append({**view, "target": target} if target else view)
        blob.extend(raw)
        acc = {"bufferView": len(doc["bufferViews"]) - 1, "componentType": ctype, "count": len(a), "type": kind}
        if bounds:
            acc["min"], acc["max"] = (np.atleast_1d(f(a, 0)).astype(float).tolist() for f in (np.min, np.max))
        doc["accessors"].append(acc)
        return len(doc["accessors"]) - 1

    s.world = mbt.world(doc)
    for name, rows in s.nodes.items():
        i = s.index[name]
        inv = np.linalg.inv(s.world[i])
        prims = []
        for pl in [None] + classes:
            part = [(k, p) for k, (kind, q, p) in enumerate(rows) if q == pl]
            if not part:
                continue
            v = np.concatenate([p for _, p in part])
            uv = np.concatenate([texcoord(rows[k][0], p, k) for k, p in part])
            n = v[:, 3:] @ inv[:3, :3].T
            n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)
            key = np.hstack([v[:, :3] @ inv[:3, :3].T + inv[:3, 3], n, uv]).astype("<f4")
            key, idx = np.unique(key, axis=0, return_inverse=True)
            prims.append({"attributes": {"POSITION": add(key[:, :3], 5126, "VEC3", 34962, True), "NORMAL": add(key[:, 3:6], 5126, "VEC3", 34962),
                                         "TEXCOORD_0": add(key[:, 6:], 5126, "VEC2", 34962)},
                          "indices": add(idx.reshape(-1).astype("<u4"), 5125, "SCALAR", 34963),
                          "material": names.index("paint" if pl is None else "paint_armor:" + pl)})
        doc["meshes"].append({"name": name, "primitives": prims})
        doc["nodes"][i]["mesh"] = len(doc["meshes"]) - 1
    for name, parent in linings.items():
        prim = doc["meshes"][-1]["primitives"][0]
        doc["meshes"].append({"name": name, "primitives": [{**prim, "attributes": dict(prim["attributes"]),
                                                            "material": names.index("interior_decor")}]})
        node(s, name, parent, mesh=len(doc["meshes"]) - 1)
    doc["animations"] = []
    for clip, (target, spec) in CLIPS.items():
        times, _, turns = recut.motion(spec, (0, 0, 0))
        t = add(np.array(times, "<f4"), 5126, "SCALAR", bounds=True)
        doc["animations"].append({"name": clip, "samplers": [{"input": t, "output": add(np.array(turns, "<f4"), 5126, "VEC4"),
                                                              "interpolation": "LINEAR"}],
                                  "channels": [{"sampler": 0, "target": {"node": s.index[target], "path": "rotation"}}]})
    used = sorted({n["mesh"] for n in doc["nodes"] if "mesh" in n})
    doc["meshes"] = [doc["meshes"][i] for i in used]
    for n in doc["nodes"]:
        if "mesh" in n:
            n["mesh"] = used.index(n["mesh"])
    pack_glb.write(path, doc, repack(doc, bytes(blob)))


def node(s, name, parent, at=(0, 0, 0), **kw):
    """New node; `at` in the parent's frame."""
    s.doc["nodes"].append({"name": name, **({"translation": list(map(float, at))} if any(at) else {}), **kw})
    s.index[name] = len(s.doc["nodes"]) - 1
    s.doc["nodes"][s.index[parent]].setdefault("children", []).append(s.index[name])


def role(kind, target=None):
    out = {"combinedassaultRole": kind}
    if target:
        out["combinedassaultInterface"] = target
    if kind != "part":
        out["gemrenderHidden"] = True
    return {"extras": out}


CLIPS = {"rear_hatch": ("rear_hatch_leaf", {"seconds": 1.4, "degrees": 112, "axis": [0, 1, 0]}),
         "driver_shutter": ("driver_shutter_leaf", {"seconds": 1.1, "degrees": 98, "axis": [1, 0, 0]})}
LININGS = {"interior": "bob_semple", "interior_turret": "turret", "rear_hatch_in": "rear_hatch_leaf",
           "driver_shutter_in": "driver_shutter_leaf", "bren_turret": "turret_pitch",
           **{f"bren_{g}": f"mg_{g}_pitch" for g in ("front_a", "front_b", "side_l", "side_r", "rear")}}
GUNS = {"front_a": (0, 0, 1), "front_b": (0, 0, 1), "side_l": (-1, 0, 0), "side_r": (1, 0, 0), "rear": (0, 0, -1)}
HINGE, SILL = (-0.46, 1.74, -2.135), (1.055, 2.325, 1.675)

# seat = rider's eye; view = camera
SEATS = {"seat": (0.72, 2.44, 0.62), "commander": (-0.05, 2.405, -0.36), "mg_front_a": (0, 2.355, 1.32),
         "mg_front_b": (-0.62, 2.405, 0.80), "mg_side_l": (-0.46, 2.405, -0.74), "mg_side_r": (0.44, 2.405, -0.10),
         "mg_rear": (0.45, 2.405, -1.32)}


def main():
    work = sys.argv[1]
    os.makedirs(work, exist_ok=True)
    git = lambda rel: subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{rel}"], check=True, capture_output=True).stdout
    s = Soup(git(MODEL))
    doc = s.doc

    (x, y, z) = SHUTTER
    # the shutter plate and its slot frame are whole islands
    def shutter(r):
        c = r[2][:, :3]
        lo, hi = c.min(0), c.max(0)
        return lo[0] > x[0] and hi[0] < x[1] and lo[1] > y[0] and hi[1] < y[1] and lo[2] > z[0] and hi[2] < z[1] + 0.03 and \
            hi[2] - 1.515 > (2.765 - hi[1]) * 0.30 - 0.004
    print("shutter faces", s.take("hull", "driver_shutter_leaf", shutter))
    print("hollowed", sum(s.cut("hull", r) for r in HOLLOW))
    print("rear door", s.cut("hull", DOOR), "ring", s.cut("hull", RING), s.cut("turret_shell", RING),
          "window", s.cut("hull", WINDOW), "turret", s.cut("turret_shell", TURRET_IN))
    s.nodes["rear_hatch_leaf"] = s.nodes.pop("rear_hatch")

    i = s.index.pop("rear_hatch")
    doc["nodes"][i]["name"] = "rear_hatch_leaf"
    doc["nodes"][i]["translation"] = list(HINGE)
    s.index["rear_hatch_leaf"] = i
    node(s, "rear_hatch", "bob_semple", HINGE, **role("part", "rear_hatch"))
    node(s, "driver_shutter", "bob_semple", SILL, **role("part", "driver_shutter"))
    node(s, "driver_shutter_leaf", "bob_semple", SILL)
    # was turned about (1, 1, 0): traverse and elevation swapped
    doc["nodes"][s.index["mg_rear"]]["rotation"] = [0, 1, 0, 0]
    # arcs are hull-frame, not mount-frame
    for name, centre in (("mg_side_l", 90), ("mg_side_r", -90), ("mg_rear", -180)):
        doc["nodes"][s.index[name]]["extras"]["combinedassault"].update(y_rot_min=centre - 35.0, y_rot_max=centre + 35.0)
    s.world = mbt.world(doc)

    for g, d in GUNS.items():
        at = s.world[s.index[f"mg_{g}"]][:3, 3]
        s.nodes[f"mg_{g}_barrel"] = barrel(at, d, 0.46, 0.05)
    for name, eye in SEATS.items():
        doc["nodes"][s.index["socket_seat_" + name]]["translation"] = list(eye)
        view = eye
        if name.startswith("mg_"):
            view = s.world[s.index[name]][:3, 3] + np.array(GUNS[name[3:]]) * 0.10 + (0, 0.115, 0)
        doc["nodes"][s.index["socket_view_" + name]]["translation"] = [float(v) for v in view]
    for name, turn in (("mg_side_l", (0, -0.70710678, 0, 0.70710678)), ("mg_side_r", (0, 0.70710678, 0, 0.70710678)), ("mg_rear", (0, 1, 0, 0))):
        doc["nodes"][s.index["socket_seat_" + name]]["rotation"] = list(turn)
    for name, at in (("seat", (0, 0.255, 0)), ("view", (0, 0.74, 0.80)), ("sight", (0, 0.74, 0.80))):
        doc["nodes"][s.index[f"socket_{name}_turret"]]["translation"] = list(at)
    node(s, "socket_sight_seat", "bob_semple", (1.055, 2.56, 1.70), **role("sight", "seat"))
    node(s, "socket_dismount_rear_hatch", "bob_semple", (0, 0, -3.0), **role("dismount", "rear_hatch"))
    node(s, "handle_rear_hatch", "rear_hatch_leaf", np.subtract((0.24, 1.765, -2.16), HINGE))
    node(s, "handle_rear_hatch_in", "bob_semple", (0.49, 1.80, -1.96))
    node(s, "enter_rear", "bob_semple", (0, 1.75, -1.98))
    node(s, "handle_shutter", "driver_shutter_leaf", np.subtract((1.055, 2.68, 1.60), SILL))
    node(s, "handle_shutter_in", "driver_shutter_leaf", np.subtract((1.055, 2.68, 1.49), SILL))
    for name, lo, hi in (("hit_engine", (-0.40, 0.66, 0.45), (0.40, 1.93, 2.05)), ("hit_fuel", (-1.25, 1.42, -1.95), (-0.86, 1.92, -1.05))):
        reshape(s, name, lo, hi)
    s.world = mbt.world(doc)

    img = sheet(s.nodes)
    img.save(os.path.join(ROOT, SHEET), optimize=True)
    write(s, os.path.join(work, "source.glb"), LININGS)
    link(git(LINK), os.path.join(ROOT, LINK), img)


def reshape(s, name, lo, hi):
    """Box node's vertices stretched to new bounds, in place."""
    for prim in s.doc["meshes"][s.doc["nodes"][s.index[name]]["mesh"]]["primitives"]:
        acc = s.doc["accessors"][prim["attributes"]["POSITION"]]
        p = mbt.acc(s.doc, s.blob, prim["attributes"]["POSITION"]).astype(float)
        a, b = np.array(acc["min"]), np.array(acc["max"])
        q = (np.array(lo) + (p - a) / (b - a) * (np.array(hi) - lo)).astype("<f4")
        at = s.doc["bufferViews"][acc["bufferView"]].get("byteOffset", 0) + acc.get("byteOffset", 0)
        blob = bytearray(s.blob)
        blob[at:at + q.nbytes] = q.tobytes()
        s.blob = bytes(blob)
        acc["min"], acc["max"] = q.min(0).tolist(), q.max(0).tolist()


def link(data, path, img):
    """Track link: its two flat colours -> its own polished + manganese sheet."""
    size = 128
    small = Image.new("RGB", (2 * size, size))
    for k, tile in enumerate(("polished", "manganese")):
        x, y = TILES[tile]
        small.paste(img.crop((x - 4, y - 4, x + TILE + 4, y + TILE + 4)), (k * size, 0))
    small.save(os.path.join(ROOT, SHEET.replace(".png", "_track.png")), optimize=True)
    tmp = os.path.join(sys.argv[1], "_link.glb")
    with open(tmp, "wb") as f:
        f.write(data)
    doc, blob = mbt.load(tmp)
    blob = bytearray(blob)
    for image in doc["images"]:
        image["name"] = "bob_semple_track"
        image["extras"]["resourceLocation"] = "combinedassault:textures/ground/bob_semple/bob_semple_track.png"
    for k, prim in enumerate(doc["meshes"][0]["primitives"]):
        p = mbt.acc(doc, blob, prim["attributes"]["POSITION"]).astype(float)
        acc = doc["accessors"][prim["attributes"]["TEXCOORD_0"]]
        q = p[:, [0, 2]] + p[:, [1, 1]] * (0, 0.7)
        q = (q - q.min(0)) * min(PPM, (TILE - 2) / np.ptp(q, 0).max())
        uv = ((np.array((k * size + 4, 4)) + 1 + q) / (2 * size, size)).astype("<f4")
        at = doc["bufferViews"][acc["bufferView"]].get("byteOffset", 0) + acc.get("byteOffset", 0)
        blob[at:at + uv.nbytes] = uv.tobytes()
        acc.pop("min", None), acc.pop("max", None)
    pack_glb.write(path, doc, bytes(blob))


if __name__ == "__main__":
    main()

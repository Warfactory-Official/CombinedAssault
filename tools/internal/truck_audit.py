"""Checks of a pickup's bodywork (exterior_hilux.py, exterior_lc79.py), run on the finished model and the build it came from.

    blender -b --factory-startup --python "$PWD/tools/internal/truck_audit.py" -- <work dir> <model.glb>

hole     rays from the riders' eyes that meet no face turned to them, doors shut, panes not counted
behind   rays from outside, doors shut and open, whose first face is seen from behind (the game does not draw it) with the sky after it
float    parts of the bodywork that touch nothing
fight    faces of two parts lying in one plane within 1.2 mm, turned the same way
swing    parts a door cuts through while it opens, beyond the gap it starts with
wheel    bodywork a wheel meets steered to its lock or pushed up in its arch
Not checked: whether a part looks like the photo, texel sizes, the interior's own overlaps (interior_*_audit.py).
"""
import json
import math
import os
import sys
from collections import Counter, defaultdict

import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402

GREAT = 60.0


def tree(tris):
    return BVHTree.FromPolygons([Vector(p) for t in tris for p in t], [(3 * i, 3 * i + 1, 3 * i + 2) for i in range(len(tris))], all_triangles=True)


def load(path):
    """Drawn faces of the model by node: (corners, material), their normals from the winding."""
    doc, blob = K.read_glb(path)
    w = K.world_matrices(doc)
    out = {}
    for n in doc["nodes"]:
        if "mesh" in n and not n["name"].startswith(("collider", "socket", "hit_")) and not (n.get("extras") or {}).get("gemrenderHidden"):
            out[n["name"]] = [(np.array(t[0], float), t[2]) for t in K.triangles(doc, blob, w, n["name"])]
    return doc, out


def turned(p, hinge, angle):
    c, s = math.cos(angle), math.sin(angle)
    q = p - hinge
    return np.stack([q[..., 0] * c + q[..., 2] * s, q[..., 1], -q[..., 0] * s + q[..., 2] * c], -1) + hinge


def first_front(T, N, o, d, steps=40):
    """Walk along a ray to the first face turned to it. Returns (index or None, faces passed from behind)."""
    passed = []
    for _ in range(steps):
        loc, _, i, _ = T.ray_cast(o, d, GREAT)
        if i is None:
            return None, passed
        if N[i].dot(d) < 0:
            return i, passed
        passed.append((i, loc))
        o = loc + d * 1e-4
    return None, passed


def normals(tris):
    out = []
    for t in tris:
        n = np.cross(t[1] - t[0], t[2] - t[0])
        out.append(Vector(n / max(np.linalg.norm(n), 1e-12)))
    return out


def where(points, size=0.15):
    c = defaultdict(list)
    for tag, p in points:
        c[(tag, *(round(q / size) for q in p))].append(p)
    return sorted(c.items(), key=lambda kv: -len(kv[1]))


def main(work, path):
    with open(os.path.join(work, "outer.json")) as f:
        info = json.load(f)
    doc, model = load(path)
    hinge = {k: np.array(v, float) for k, v in info["doors"].items()}
    owner_of = lambda n: next((d for d in hinge if n == d or n == d + "_in"), None)

    def scene(opened):
        tris, names = [], []
        for n, ts in model.items():
            d = owner_of(n)
            for t, mat in ts:
                if mat.startswith("glass") or n == "screen_dash":
                    continue
                if d and opened:
                    t = turned(t, hinge[d], math.radians(-66 if hinge[d][0] > 0 else 66))
                tris.append(t)
                names.append(n)
        return tris, names, tree(tris), normals(tris)

    rng = np.random.default_rng(3)
    shut = scene(False)
    tris, names, T, N = shut
    by = {n["name"]: n for n in doc["nodes"]}
    eyes = [np.array(n["translation"], float) for n in doc["nodes"] if n["name"].startswith("socket_seat_") and not n["name"].startswith(("socket_seat_bed", "socket_seat_turret"))]
    panes = tree([t for ts in model.values() for t, mat in ts if mat.startswith("glass")])
    holes, rays = [], 0
    room = np.concatenate([t for t, _ in model["interior"]])
    room = room.min(0) - 0.02, room.max(0) + 0.02

    def leaves(o, d):
        """Where a ray gets out of the cab's box."""
        return o + d * min((room[1 if d[k] > 0 else 0][k] - o[k]) / d[k] for k in range(3) if abs(d[k]) > 1e-9)
    for e in eyes:
        for dx, dy, dz in ((0, 0, 0), (0.12, -0.15, 0), (-0.12, 0.05, 0.1)):
            o = Vector(e + (dx, dy, dz))
            for d in rng.normal(size=(6000, 3)):
                d = Vector(d / np.linalg.norm(d))
                rays += 1
                i, passed = first_front(T, N, o, d)
                if i is None and panes.ray_cast(o, d, GREAT)[0] is None:
                    holes.append(("cab", leaves(o, d)))
    print("== hole: %d of %d rays from %d seats" % (len(holes), rays, len(eyes)))
    for k, q in where(holes)[:12]:
        print("  ", len(q), [round(c, 3) for c in q[0]])

    lo, hi = np.min([t.min(0) for t in tris], 0), np.max([t.max(0) for t in tris], 0)
    for label, (tr, nm, TT, NN) in (("shut", shut), ("open", scene(True))):
        seen, total = [], 0
        for _ in range(60000):
            a, h = rng.random() * 2 * math.pi, rng.random()
            eye = Vector((math.sin(a) * 7.0, 0.35 + 4.2 * h, math.cos(a) * 7.0))
            to = Vector(lo + rng.random(3) * (hi - lo))
            d = (to - eye).normalized()
            i, passed = first_front(TT, NN, eye, d)
            total += 1
            if passed and i is None:
                seen.append((nm[passed[0][0]], passed[0][1]))
        print("== behind, doors %s: %d of %d rays" % (label, len(seen), total))
        for k, q in where(seen)[:14]:
            print("  ", k[0], len(q), [round(c, 3) for c in q[0]])

    # parts of the build
    data = np.load(os.path.join(work, "mesh.npz"))
    with open(os.path.join(work, "parts.json")) as f:
        parts = json.load(f)
    comp, node_of = defaultdict(list), {}
    for k in [f[:-2] for f in data.files if f.endswith("|p")]:
        p, idx, c = data[k + "|p"], data[k + "|i"].reshape(-1, 3), data[k + "|c"]
        for t, q in zip(idx, c):
            comp[(k, int(q))].append(p[t])
    tag = lambda k: "%s/%s#%d" % (k[0], parts[str(k[1])]["asm"], k[1])
    trees = {k: tree(v) for k, v in comp.items()}
    boxes = {k: (np.min([t.min(0) for t in v], 0), np.max([t.max(0) for t in v], 0)) for k, v in comp.items()}
    other = [(t, n) for n, ts in model.items() for t, _ in ts if n not in {k[0].split("@")[0] for k in comp}]
    loose = []
    for k, v in comp.items():
        if k[0].startswith("wheel") and k[0] != next(iter(sorted(q[0] for q in comp if q[0].startswith("wheel")))):
            continue
        pts = [Vector(p) for t in v for p in t] + [Vector(t.mean(0)) for t in v]
        near = 9.0
        for j, (a, b) in boxes.items():
            if j == k or (boxes[k][0] > b + 0.02).any() or (boxes[k][1] < a - 0.02).any():
                continue
            if trees[j].overlap(trees[k]):
                near = 0.0
                break
            near = min([near] + [h[3] for h in (trees[j].find_nearest(p, 0.03) for p in pts) if h[0] is not None])
            back = [h[3] for h in (trees[k].find_nearest(Vector(p), 0.03) for t in comp[j] for p in t) if h[0] is not None]
            near = min([near] + back)
            if near < 0.004:
                break
        if near > 0.004:
            loose.append((round(near, 4), tag(k), [round(float(c), 3) for c in (boxes[k][0] + boxes[k][1]) / 2]))
    print("== float:", len(loose))
    for q in sorted(loose, key=lambda q: -q[0])[:24]:
        print("  ", *q)

    flat = []
    for k, v in comp.items():
        for t in v:
            n = np.cross(t[1] - t[0], t[2] - t[0])
            s = np.linalg.norm(n)
            if s > 2e-4:
                flat.append((k, t, n / s, s / 2))
    whole = tree([q[1] for q in flat])
    fights = Counter()
    spots = {}
    for a, (k, t, n, area) in enumerate(flat):
        for w in ((1 / 3, 1 / 3, 1 / 3), (0.6, 0.2, 0.2), (0.2, 0.6, 0.2), (0.2, 0.2, 0.6)):
            p = w[0] * t[0] + w[1] * t[1] + w[2] * t[2]
            for loc, m, b, dist in whole.find_nearest_range(Vector(p), 0.0012):
                if flat[b][0] != k and np.dot(flat[b][2], n) > 0.995:
                    key = tuple(sorted((tag(k), tag(flat[b][0]))))
                    fights[key] += area / 4
                    spots.setdefault(key, [round(float(c), 3) for c in p])
    print("== fight: %d pairs" % len(fights))
    for key, area in fights.most_common(24):
        print("   %.4f m2" % area, *key, spots[key])

    fixed = [(t, n) for n, ts in model.items() if not owner_of(n) and not n.startswith(("wheel", "steering", "pedal", "gear", "hand", "screen")) for t, _ in ts]
    F = tree([t for t, _ in fixed])
    for d in hinge:
        own = [t for n in (d, d + "_in") for t, _ in model.get(n, [])]
        start = {(i, j) for i, j in F.overlap(tree(own))}
        hit = Counter()
        at = {}
        for deg in range(4, 67, 6):
            a = math.radians(-deg if hinge[d][0] > 0 else deg)
            moved = [turned(t, hinge[d], a) for t in own]
            for i, j in F.overlap(tree(moved)):
                if (i, j) not in start:
                    hit[(fixed[i][1], deg)] += 1
                    at.setdefault((fixed[i][1], deg), [round(float(c), 3) for c in moved[j].mean(0)])
        print("== swing %s: shut %d pairs;" % (d, len(start)), [(k, v, at[k]) for k, v in sorted(hit.items(), key=lambda kv: kv[0][1])][:10])

    body = [(t, parts[str(k[1])]["asm"]) for k, v in comp.items() if not k[0].startswith(("wheel", "spare")) for t in v]
    S = tree([t for t, _ in body])
    for n, ts in model.items():
        if not n.startswith("wheel"):
            continue
        own = [t for t, _ in ts]
        c = (np.min([t.min(0) for t in own], 0) + np.max([t.max(0) for t in own], 0)) / 2
        out = []
        for lift in (0.0, 0.06, 0.12):
            for steer in ((-28, -14, 0, 14, 28) if c[2] > 0 else (0,)):
                moved = [turned(t, c, math.radians(steer)) + (0, lift, 0) for t in own]
                h = S.overlap(tree(moved))
                c_ = Counter(body[i][1] for i, _ in h if body[i][1] not in ("axles", "chassis"))
                if c_:
                    out.append((lift, steer, dict(c_)))
        print("== wheel", n, out)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    main(*args[:2])

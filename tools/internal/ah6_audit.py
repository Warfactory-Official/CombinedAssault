#!/usr/bin/env python3
"""Checks of the AH-6M built by model_ah6.py: what crosses the cabin's skin, loose pieces, coplanar faces.

    blender -b --factory-startup --python tools/internal/ah6_audit.py -- <work dir>

crossing   inside parts outside the skin, outside parts inside the lining (measured on sampled points of every triangle)
loose      pieces touching nothing else of their node (nearest other piece further than 4 mm)
zfight     near-parallel faces of different pieces less than 1.2 mm apart, facing the same way
open       surfaces met from behind, as through a crack or a missing face: the game does not draw those (rays from the seats, from
           within the cabin and from all round; hidden: cracks narrower than the rays' spacing, about 5 mm at three metres)
Not checked: moving parts other than at rest.
"""
import json
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))


def load(work):
    d = np.load(os.path.join(work, "mesh.npz"))
    with open(os.path.join(work, "parts.json")) as f:
        parts = {int(k): v for k, v in json.load(f).items()}
    return d, parts


def samples(t, step=0.03):
    """Points over a triangle, its corners among them."""
    n = max(1, int(np.ceil(max(np.linalg.norm(t[1] - t[0]), np.linalg.norm(t[2] - t[0]), np.linalg.norm(t[2] - t[1])) / step)))
    n = min(n, 24)
    return np.array([t[0] + (t[1] - t[0]) * i / n + (t[2] - t[0]) * j / n for i in range(n + 1) for j in range(n + 1 - i)])


def crossing(work):
    import ah6_shape as S
    d, parts = load(work)
    bad = {}
    depth = lambda p: -S.field(p) / max(np.linalg.norm([(S.field(p + e) - S.field(p - e)) / 0.004 for e in np.eye(3) * 0.002]), 1e-6)        # metres under the skin, roughly
    openings = (np.array([(p[2], p[1]) for p in S.front_door]), np.array([(p[2], p[1]) for p in S.rear_door]))
    import truck_kit as T
    for name in sorted(k[:-2] for k in d.files if k.endswith("|p")):
        inner = name.startswith(("interior", "stick", "collective", "pedal"))
        if name.startswith(("glass", "rotor", "tail", "gun_spin")):
            continue
        P, I, c = d[name + "|p"], d[name + "|i"].reshape(-1, 3), d[name + "|c"]
        for tri, q in zip(I, c):
            a = parts[int(q)]["asm"]
            if inner and a in ("feed_chute", "plank_pad"):
                continue
            if not inner and a.startswith(("skin", "pane", "door_edges", "nose_number")):
                continue
            for p in samples(P[tri]):
                if not -1.9 < p[2] < 2.13:
                    continue
                k = depth(p)
                if inner and k < 0.002 and not any(T.inside((p[2], p[1]), [tuple(v) for v in o]) for o in openings):
                    bad.setdefault((name, a, "outside"), []).append((k, *p))
                if not inner and k > 0.036 and p[2] > -0.62:
                    bad.setdefault((name, a, "inside"), []).append((k, *p))
    for (name, a, way), v in sorted(bad.items(), key=lambda kv: -len(kv[1])):
        v = np.array(v)
        w = v[np.argmax(abs(v[:, 0]))]
        print("  %-10s %-20s %-8s %4d points, worst %.3f at (%.2f %.2f %.2f)" % (name, a, way, len(v), w[0], *w[1:]))
    print("crossing:", len(bad), "assemblies")


def pieces(work):
    d, parts = load(work)
    from mathutils.kdtree import KDTree
    for name in sorted(k[:-2] for k in d.files if k.endswith("|p")):
        if name.startswith("glass") or (name.startswith("rotor_blade") and not name.endswith("_0")):
            continue
        P, N, I, c = d[name + "|p"], d[name + "|n"], d[name + "|i"].reshape(-1, 3), d[name + "|c"]
        # weld each assembly part into connected pieces by its own points
        cloud, owner = [], []
        for q in np.unique(c):
            pts = np.concatenate([samples(P[t], 0.02) for t in I[c == q]])
            cloud.append(pts)
            owner.append(np.full(len(pts), q))
        pts, own = np.concatenate(cloud), np.concatenate(owner)
        tree = KDTree(len(pts))
        for i, p in enumerate(pts):
            tree.insert(p, i)
        tree.balance()
        link = {int(q): set() for q in np.unique(c)}
        for q, a in zip(np.unique(c), cloud):
            for p in a:
                for _, i, _ in tree.find_range(p, 0.012):
                    if own[i] != q:
                        link[int(q)].add(int(own[i]))
                        link[int(own[i])].add(int(q))
        seen, groups = set(), []
        for q in link:
            if q in seen:
                continue
            todo, group = [q], []
            while todo:
                x = todo.pop()
                if x in seen:
                    continue
                seen.add(x)
                group.append(x)
                todo += link[x]
            groups.append(group)
        groups.sort(key=len, reverse=True)
        for g in groups[1:]:
            box = np.concatenate([pts[own == q] for q in g])
            print("  loose in %-10s %s: %d pieces, %s .. %s" % (name, sorted({parts[q]["asm"] for q in g}), len(g), np.round(box.min(0), 2).tolist(), np.round(box.max(0), 2).tolist()))
    print("loose: done")


def scene(work, skip=("glass",)):
    from mathutils.bvhtree import BVHTree
    d, parts = load(work)
    V, F, own, nrm = [], [], [], []
    for name in sorted(k[:-2] for k in d.files if k.endswith("|p")):
        if name.startswith(skip):
            continue
        P, N, b = d[name + "|p"], d[name + "|n"], len(V)
        V += [tuple(p) for p in P]
        for t, c in zip(d[name + "|i"].reshape(-1, 3), d[name + "|c"]):
            F.append(tuple(int(q) + b for q in t))
            own.append((name, parts[int(c)]["asm"], int(c)))
            nrm.append(np.cross(P[t[1]] - P[t[0]], P[t[2]] - P[t[0]]))
    return BVHTree.FromPolygons(V, F), own, nrm, V, F


def openings(work):
    """First surface met by each ray must face it."""
    from mathutils import Vector
    tree, own, nrm, _, _ = scene(work)
    eyes = [((x, 2.02, 0.94), None) for x in (-0.37, 0.37)] + [((x, y, z), None) for x in (-0.45, 0.0, 0.45) for y, z in ((1.75, 0.25), (1.50, 1.20), (1.95, 0.30), (1.10, 0.10))]
    for r, aim in ((3.2, (0, 1.5, 0.3)), (2.6, (0, 2.5, -0.4)), (3.0, (0, 1.6, -2.6)), (2.4, (0, 2.2, -5.1)), (2.2, (1.3, 0.8, 0.0)), (2.0, (0.0, 0.9, 1.4))):
        for a in range(0, 360, 45):
            for e in (-25, 15, 50):
                q, w = np.radians(a + 11), np.radians(e)
                eyes.append(((aim[0] + r * np.cos(w) * np.sin(q), aim[1] + r * np.sin(w), aim[2] + r * np.cos(w) * np.cos(q)), aim))
    rng, bad = np.random.default_rng(3), {}
    for eye, aim in eyes:
        n = 40000 if aim is None else 16000
        if aim is None:
            D = rng.normal(size=(n, 3))
        else:
            D = np.array(aim) + rng.uniform(-1.3, 1.3, (n, 3)) - eye
        D /= np.linalg.norm(D, axis=1, keepdims=True)
        mine, met = [], 1
        for v in D:
            hit = tree.ray_cast(Vector(eye), Vector(v))
            if hit[0] is None:
                continue
            met += 1
            if np.dot(nrm[hit[2]], v) > 0:
                mine.append((own[hit[2]][:2], (tuple(round(q, 2) for q in hit[0]), tuple(round(float(q), 2) for q in eye))))
        if len(mine) > met * 0.12:                             # this eye is inside something solid
            continue
        for k, v in mine:
            if not k[1].endswith(("_word", "_number")):        # markings float a little off the paint
                bad.setdefault(k, []).append(v)
    for k, v in sorted(bad.items(), key=lambda kv: -len(kv[1])):
        print("  open: %-14s %-18s %5d rays, e.g. %s from %s" % (*k, len(v), *v[len(v) // 2]))
    print("open:", len(bad), "assemblies")


def within(p, t):
    """Point clearly inside the triangle, not on its border."""
    a, b, c = t[1] - t[0], t[2] - t[0], np.array(p) - t[0]
    d = np.dot(a, a) * np.dot(b, b) - np.dot(a, b) ** 2
    if d < 1e-18:
        return False
    u, v = (np.dot(b, b) * np.dot(a, c) - np.dot(a, b) * np.dot(b, c)) / d, (np.dot(a, a) * np.dot(b, c) - np.dot(a, b) * np.dot(a, c)) / d
    return min(u, v, 1 - u - v) > 0.04


def zfight(work):
    tree, own, nrm, V, F = scene(work, ("glass", "rotor_blade_1", "rotor_blade_2", "rotor_blade_3", "rotor_blade_4", "rotor_blade_5"))
    from mathutils import Vector
    V = np.array(V)
    bad = {}
    for i, f in enumerate(F):
        n = nrm[i] / max(np.linalg.norm(nrm[i]), 1e-12)
        for p in samples(V[list(f)], 0.05):
            p = p * 0.9 + V[list(f)].mean(0) * 0.1
            for at, _, j, dist in tree.find_nearest_range(Vector(p), 0.0012):
                if own[j][2] != own[i][2] and np.dot(nrm[j], n) / max(np.linalg.norm(nrm[j]), 1e-12) > 0.98 and within(at, V[list(F[j])]):
                    bad.setdefault(tuple(sorted((own[i][:2], own[j][:2]))), []).append(p)
    for k, v in sorted(bad.items(), key=lambda kv: -len(kv[1])):
        print("  zfight: %s / %s: %d points, e.g. %s" % ("/".join(k[0]), "/".join(k[1]), len(v), np.round(v[len(v) // 2], 2).tolist()))
    print("zfight:", len(bad), "pairs")


if __name__ == "__main__":
    where = sys.argv[sys.argv.index("--") + 1]
    crossing(where)
    pieces(where)
    zfight(where)
    openings(where)

"""Checks of the M142 (model_m142.py, m142_paint.py), run on the finished model and the build it came from.

    blender -b --factory-startup --python "$PWD/tools/internal/m142_audit.py" -- <work dir> <model.glb>

hole     rays from the riders' eyes that meet no face turned to them, doors shut, panes not counted
behind   rays from outside, doors shut and open, whose first face is seen from behind (the game does not draw it) with the sky after it
leak     rays from outside that end on the cab's inner faces without passing a pane, doors shut
float    parts that touch nothing
fight    faces of two parts in one plane within 1.2 mm, turned the same way
swing    what doors, wheels, steering wheel, pedals, the launcher turning and the launcher lifting cut through, beyond what they touch at rest
rider    room round the seated players: cab roof, dash, steering wheel, bows
floor    ground line and the collision boxes
Not checked: likeness to the photographs, texel sizes, painted lettering.
"""
import json
import math
import os
import sys
from collections import Counter, defaultdict

import numpy as np
from mathutils import Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
from ch47_audit import spin  # noqa: E402
from truck_audit import first_front, load, normals, tree, where  # noqa: E402

GREAT = 60.0
ROOM = ("interior", "door_l_in", "door_r_in", "steering_wheel", "pedal", "handbrake")


def main(work, path):
    doc, model = load(path)
    worlds = K.world_matrices(doc)
    origin = lambda name: np.array(worlds[name][1], float)[:3, 3]
    data = np.load(os.path.join(work, "mesh.npz"))
    with open(os.path.join(work, "parts.json")) as f:
        parts = json.load(f)
    comp = defaultdict(list)
    for k in [f[:-2] for f in data.files if f.endswith("|p")]:
        p, idx, c = data[k + "|p"], data[k + "|i"].reshape(-1, 3), data[k + "|c"]
        for t, q in zip(idx, c):
            comp[(k, int(q))].append(p[t])
    tag = lambda k: "%s/%s#%d" % (k[0], parts[str(k[1])]["asm"], k[1])
    every = [(t, k) for k, v in comp.items() for t in v]
    built = tree([t for t, _ in every])
    named = lambda p: tag(every[built.find_nearest(Vector(p))[2]][1])
    door_of = lambda n: n[:6] if n.startswith("door_") else None
    turn = {"door_l": -64, "door_r": 64}

    def scene(is_open):
        tris, names = [], []
        for n, ts in model.items():
            for t, mat in ts:
                if mat.startswith("glass") or n.startswith("screen"):
                    continue
                d = door_of(n)
                tris.append(spin(t, origin(d), 1, turn[d]) if d and is_open else t)
                names.append(n)
        return tris, names, tree(tris), normals(tris)

    rng = np.random.default_rng(7)
    shut = scene(False)
    tris, names, T, N = shut
    panes = tree([t for ts in model.values() for t, mat in ts if mat.startswith("glass")])
    print("triangles drawn", sum(len(v) for v in model.values()))
    lo, hi = np.min([t.min(0) for t in tris], 0), np.max([t.max(0) for t in tris], 0)
    print("size", (hi - lo).round(2).tolist(), "from", lo.round(2).tolist())
    holes, rays = [], 0
    for s in ("socket_seat_driver", "socket_seat_launcher", "socket_seat_chief"):
        for off in ((0, 0, 0), (0, -0.30, 0.10), (0.15, 0.05, 0.15), (-0.15, -0.10, 0.25)):
            o = Vector(origin(s) + off)
            for d in rng.normal(size=(9000, 3)):
                d = Vector(d / np.linalg.norm(d))
                rays += 1
                i, passed = first_front(T, N, o, d)
                if i is None and panes.ray_cast(o, d, GREAT)[0] is None:
                    holes.append(("x", np.array(passed[0][1]) if passed else np.array(o + d * 0.9)))
    print("== hole, cab: %d of %d rays" % (len(holes), rays))
    for k, q in where(holes, 0.12)[:18]:
        print("  ", named(q[0]), len(q), [round(float(c), 3) for c in np.mean(q, 0)])
    for label, (tr, nm, TT, NN) in (("shut", shut), ("open", scene(True))):
        seen, leaks, total = [], [], 0
        for _ in range(90000):
            a, h = rng.random() * 2 * math.pi, rng.random()
            eye = Vector((math.sin(a) * 7.5, 0.1 + 4.6 * h * h, math.cos(a) * 9.0))
            to = Vector(lo + rng.random(3) * (hi - lo))
            d = (to - eye).normalized()
            i, passed = first_front(TT, NN, eye, d)
            total += 1
            if passed and i is None:
                seen.append((nm[passed[0][0]], passed[0][1], d))
            if i is not None and label == "shut" and nm[i].startswith(ROOM):
                o = passed[-1][1] + d * 1e-4 if passed else eye
                at = TT.ray_cast(o, d, GREAT)[0]
                if panes.ray_cast(eye, d, (at - eye).length + 0.2)[0] is None:
                    leaks.append(("leak", passed[0][1] if passed else at, d))
        for title, got in (("behind, " + label, seen), ("leak, " + label, leaks)):
            print("== %s: %d of %d rays" % (title, len(got), total))
            heads = {tuple(np.round(p, 4)): d for _, p, d in got}
            for k, q in where([(n, p) for n, p, _ in got], 0.2)[:14]:
                print("  ", named(q[0]) if label == "shut" else k[0], len(q), [round(c, 3) for c in q[0]], "going", [round(c, 2) for c in heads[tuple(np.round(q[0], 4))]])

    trees = {k: tree(v) for k, v in comp.items()}
    boxes = {k: (np.min([t.min(0) for t in v], 0), np.max([t.max(0) for t in v], 0)) for k, v in comp.items()}
    loose = []
    for k, v in comp.items():
        if k[0].startswith("wheel") and k[0] != "wheel_0_l":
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
            near = min([near] + [h[3] for h in (trees[k].find_nearest(Vector(p), 0.03) for t in comp[j] for p in t) if h[0] is not None])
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
    fights, spots = Counter(), {}
    for k, t, n, area in flat:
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

    def sweep(title, own_nodes, pose, steps, ignore=()):
        own = [t for n in own_nodes for t, m in model[n] if not m.startswith("glass")]
        rest = [(t, n) for n, ts in model.items() if n not in own_nodes and not n.startswith(ignore) for t, m in ts if not m.startswith("glass")]
        F = tree([t for t, _ in rest])
        start = {j for _, j in F.overlap(tree([pose(t, 0.0) for t in own]))}
        hit, at = Counter(), {}
        for f in steps:
            moved = [pose(t, f) for t in own]
            for i, j in F.overlap(tree(moved)):
                if j not in start:
                    hit[(rest[i][1], round(float(f), 2))] += 1
                    at.setdefault((rest[i][1], round(float(f), 2)), named(rest[i][0].mean(0)))
        print("== swing %s: %d faces touch at rest;" % (title, len(start)), [(k, v, at[k]) for k, v in sorted(hit.items(), key=lambda kv: kv[0][1])][:9])
    run = np.linspace(0.1, 1, 10)
    for d in ("door_l", "door_r"):
        sweep(d, [d, d + "_in"], lambda t, f: spin(t, origin(d), 1, turn[d] * f), run)
    for w in ("wheel_0_l", "wheel_0_r"):
        for deg in (30, -30):
            sweep("%s %+d" % (w, deg), [w], lambda t, f: spin(t, origin(w), 1, deg * f), (0.5, 1.0))
        sweep(w + " up 12 cm", [w], lambda t, f: t + (0, 0.12 * f, 0), (1.0,))
    for w in ("wheel_1_l", "wheel_2_l"):
        sweep(w + " up 12 cm", [w], lambda t, f: t + (0, 0.12 * f, 0), (1.0,))
    m = np.array(worlds["steering_wheel"][1], float)

    def steer(t, f):
        a = math.radians(170 * f)
        r = np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])
        q = (np.asarray(t) - m[:3, 3]) @ m[:3, :3]
        return q @ r.T @ m[:3, :3].T + m[:3, 3]
    sweep("steering_wheel", ["steering_wheel"], steer, run)
    for n, deg in (("pedal_throttle", 12), ("pedal_brake", -6), ("handbrake", -25)):
        sweep(n, [n], lambda t, f: spin(t, origin(n), 0, deg * f), (0.5, 1.0))
    lifted = ["launcher_pitch"] + [n for n in model if n.startswith("COVER")]
    jacks = [n for n in model if n.startswith("RAM")]
    for way in (1, -1):
        sweep("launcher turning %+d" % way, ["launcher"] + lifted + jacks, lambda t, f: spin(t, origin("launcher"), 1, way * 180 * f), np.linspace(0.05, 1, 20))
    sweep("launcher lifting", lifted, lambda t, f: spin(t, origin("launcher_pitch"), 0, -60 * f), np.linspace(0.05, 1, 12), ignore=("RAM",))

    # seated players as boxes: torso 0.50 x 0.26, head 0.50 cube, its top 0.255 over the eye
    solid = [(t, n) for n, ts in model.items() for t, mt in ts if not mt.startswith("glass")]
    S = tree([t for t, _ in solid])
    FACES = [(0, 2, 1), (0, 3, 2), (4, 5, 6), (4, 6, 7), (0, 1, 5), (0, 5, 4), (3, 7, 6), (3, 6, 2), (1, 2, 6), (1, 6, 5), (0, 4, 7), (0, 7, 3)]

    def boxed(a, b):
        c = np.array([(x, y, z) for z in (a[2], b[2]) for x, y in ((a[0], a[1]), (b[0], a[1]), (b[0], b[1]), (a[0], b[1]))], float)
        return [c[list(f)] for f in FACES]
    for s in sorted(n["name"] for n in doc["nodes"] if n["name"].startswith("socket_seat")):
        e = origin(s)
        d = (0.25, 0.12)
        out = {}
        for part, a, b in (("head", (-0.235, -0.215, -0.235), (0.235, 0.255, 0.235)), ("torso", (-d[0], -0.92, -d[1]), (d[0], -0.22, d[1]))):
            for i, _ in S.overlap(tree(boxed(e + a, e + b))):
                out[(part, named(solid[i][0].mean(0)).split("#")[0])] = out.get((part, named(solid[i][0].mean(0)).split("#")[0]), 0) + 1
        print("== rider", s[12:], "cushion under", round(float(S.ray_cast(Vector(e - (0, 0.5, 0)), Vector((0, -1, 0)), 3)[0][1] - e[1]), 3), dict(sorted(out.items(), key=lambda kv: -kv[1])[:7]))

    blob = K.read_glb(path)[1]
    for n in doc["nodes"]:
        for q in doc["meshes"][n["mesh"]]["primitives"] if "mesh" in n else ():
            q.setdefault("material", 0)
    for n in doc["nodes"]:
        if n["name"].startswith("collider_body") and "mesh" in n:
            b = np.concatenate([np.array(t[0], float) for t in K.triangles(doc, blob, worlds, n["name"])])
            print("== collider", n["extras"]["combinedassault"]["name"], b.min(0).round(3).tolist(), b.max(0).round(3).tolist())
    print("== lowest point", lo[1].round(3))


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    main(*args[:2])

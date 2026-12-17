"""Checks of the CH-47 (model_ch47.py, ch47_paint.py), run on the finished model and the build it came from.

    blender -b --factory-startup --python "$PWD/tools/internal/ch47_audit.py" -- <work dir> <model.glb>

hole     rays from the crew's and troops' eyes that meet no face turned to them, all shut, panes not counted
behind   rays from outside, shut and open, whose first face is seen from behind (the game does not draw it) with the sky after it
inside   rays from outside that end on the hold's or the cockpit's faces without passing a pane, shut
float    parts that touch nothing
fight    faces of two parts in one plane within 1.2 mm, turned the same way
swing    what the ramp, upper door, gun windows, seats and controls cut through while they move, beyond what they touch at rest
rotors   blades against the body over a turn, at rest, idling and in flight, coned as the script does it
hold     the cargo bay's box against everything drawn in the hold, seats folded; a Humvee and a Land Cruiser standing in it
floor    drawn floor and ramp against their colliders
Not checked: likeness to the photographs, texel sizes, painted lettering.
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
from truck_audit import first_front, load, normals, tree, where  # noqa: E402

GREAT = 80.0
ROOM = ("interior", "seats_l", "seats_r", "stick", "stick_2", "collective", "collective_2")
FOLD, HANG = 85.0, 80.0                     # seat pans and their legs, as in scripts/ch47.js


def spin(p, hinge, axis, deg):
    """Right-handed turn about an axis (0, 1, 2) through a point."""
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    q = np.array(p, float) - hinge
    i, j = [(1, 2), (2, 0), (0, 1)][axis]
    out = q.copy()
    out[..., i], out[..., j] = q[..., i] * c - q[..., j] * s, q[..., i] * s + q[..., j] * c
    return out + hinge


def main(work, path):
    doc, model = load(path)
    worlds = K.world_matrices(doc)
    index = {n["name"]: i for i, n in enumerate(doc["nodes"])}

    def origin(name):
        return np.array(worlds[name][1], float)[:3, 3]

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
    turning = [n for n in model if n.startswith("rotor")]
    opened = {"ramp": lambda t: spin(t, origin("ramp"), 0, -60.0), "cargo_doors": lambda t: spin(t, origin("cargo_doors"), 0, -37.0),
              "gun_window_l": lambda t: t + (0.062, 0.24, -0.88), "gun_window_r": lambda t: t + (-0.062, 0.24, -0.88)}

    def scene(is_open, skip=()):
        tris, names = [], []
        for n, ts in model.items():
            if n in turning or n in skip:
                continue
            for t, mat in ts:
                if mat.startswith("glass"):
                    continue
                tris.append(opened[n](t) if is_open and n in opened else t)
                names.append(n)
        return tris, names, tree(tris), normals(tris)

    rng = np.random.default_rng(5)
    shut = scene(False)
    tris, names, T, N = shut
    glass = [t for ts in model.values() for t, mat in ts if mat.startswith("glass")]
    panes = tree(glass)
    print("triangles drawn", sum(len(v) for v in model.values()))
    seats = [n["name"] for n in doc["nodes"] if n["name"].startswith("socket_view_") and "gun" not in n["name"]]
    lo, hi = np.min([t.min(0) for t in tris], 0), np.max([t.max(0) for t in tris], 0)
    for group in ("cockpit", "cabin"):
        holes, rays = [], 0
        for s in seats:
            if ("pilot" in s) != (group == "cockpit"):
                continue
            e = origin(s)
            for off in ((0, 0, 0), (0, -0.25, 0.10), (0, 0.10, -0.20)):
                o = Vector(e + off)
                for d in rng.normal(size=(5000, 3)):
                    d = Vector(d / np.linalg.norm(d))
                    rays += 1
                    i, passed = first_front(T, N, o, d)
                    if i is None and panes.ray_cast(o, d, GREAT)[0] is None:
                        # place it on the first face passed, or on a shell round the cabin
                        holes.append((names[passed[0][0]] if passed else "nothing", np.array(passed[0][1]) if passed else np.array(o + d * 1.5)))
        print("== hole, %s: %d of %d rays" % (group, len(holes), rays))
        for k, q in where(holes)[:16]:
            print("  ", named(q[0]), len(q), [round(float(c), 2) for c in np.mean(q, 0)])

    for label, (tr, nm, TT, NN) in (("shut", shut), ("open", scene(True))):
        seen, leaks, total = [], [], 0
        for _ in range(90000):
            a, h = rng.random() * 2 * math.pi, rng.random()
            eye = Vector((math.sin(a) * 13.0, 0.1 + 7.5 * h * h, -6.0 + math.cos(a) * 15.0))
            to = Vector(lo + rng.random(3) * (hi - lo))
            d = (to - eye).normalized()
            i, passed = first_front(TT, NN, eye, d)
            total += 1
            if passed and i is None:
                seen.append((nm[passed[0][0]], passed[0][1], d))
            if i is not None and label == "shut" and nm[i] in ROOM:
                o = passed[-1][1] + d * 1e-4 if passed else eye
                at = TT.ray_cast(o, d, GREAT)[0]
                if panes.ray_cast(eye, d, (at - eye).length + 0.2)[0] is None:
                    leaks.append(((nm[passed[0][0]] if passed else "straight in"), passed[0][1] if passed else at, d))
        for title, got in (("behind, " + label, seen), ("inside, " + label, leaks)):
            print("== %s: %d of %d rays" % (title, len(got), total))
            heads = {tuple(np.round(p, 4)): d for _, p, d in got}
            for k, q in where([(n, p) for n, p, _ in got], 0.3)[:14]:
                print("  ", named(q[0]) if label == "shut" else k[0], len(q), [round(c, 3) for c in q[0]], "going", [round(c, 2) for c in heads[tuple(np.round(q[0], 4))]])

    # parts of the build
    trees = {k: tree(v) for k, v in comp.items()}
    boxes = {k: (np.min([t.min(0) for t in v], 0), np.max([t.max(0) for t in v], 0)) for k, v in comp.items()}
    loose = []
    for k, v in comp.items():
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
    for q in sorted(loose, key=lambda q: -q[0])[:30]:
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

    # moving parts
    def sweep(title, own_nodes, pose, steps, ignore=()):
        own = [t for n in own_nodes for t, _ in model[n]]
        rest = [(t, n) for n, ts in model.items() if n not in own_nodes and n not in turning and n not in ignore for t, _ in ts]
        F = tree([t for t, _ in rest])
        start = {j for _, j in F.overlap(tree([pose(t, 0.0) for t in own]))}
        hit, at = Counter(), {}
        for f in steps:
            moved = [pose(t, f) for t in own]
            for i, j in F.overlap(tree(moved)):
                if j not in start:
                    hit[(rest[i][1], round(f, 2))] += 1
                    at.setdefault((rest[i][1], round(f, 2)), [round(float(c), 2) for c in np.mean(rest[i][0], 0)])
        print("== swing %s: %d faces touch at rest;" % (title, len(start)), [(k, v, at[k]) for k, v in sorted(hit.items(), key=lambda kv: kv[0][1])][:8])

    run = np.linspace(0.1, 1, 10)
    sweep("ramp", ["ramp"], lambda t, f: spin(t, origin("ramp"), 0, -60.0 * f), run, ("cargo_doors",))
    sweep("cargo_doors", ["cargo_doors"], lambda t, f: spin(t, origin("cargo_doors"), 0, -37.0 * f), run, ("ramp",))

    def window(s):
        def pose(t, f):
            return t + (s * 0.062 * min(1, f * 8), 0.24 * min(1, max(0, (f - 0.12) / 0.22)), -0.88 * max(0, (f - 0.30) / 0.70))
        return pose
    sweep("gun_window_l", ["gun_window_l"], window(1), np.linspace(0.05, 1, 20))
    sweep("gun_window_r", ["gun_window_r"], window(-1), np.linspace(0.05, 1, 20))
    for s, side in ((-1, "l"), (1, "r")):
        pan, leg = origin("seats_" + side), origin("seats_%s_legs" % side)
        own = {id(t): False for t, _ in model["seats_" + side]}
        own.update({id(t): True for t, _ in model["seats_%s_legs" % side]})
        sweep("seats_" + side, ["seats_" + side, "seats_%s_legs" % side], lambda t, f: spin(spin(t, leg, 2, -s * HANG * f) if own[id(t)] else t, pan, 2, s * FOLD * f), run)
    for n in ("stick", "stick_2"):
        for ax, deg, what in ((0, 9, "fore"), (0, -9, "aft"), (2, 8, "left"), (2, -8, "right")):
            sweep(n + " " + what, [n], lambda t, f: spin(t, origin(n), ax, deg * f), (0.5, 1.0))
    for n in ("collective", "collective_2"):
        sweep(n, [n], lambda t, f: spin(t, origin(n), 0, -22 * f), (0.25, 0.5, 0.75, 1.0))
    for n in ("pedal_l", "pedal_r"):
        for deg in (11, -11):
            sweep("%s %+d" % (n, deg), [n], lambda t, f: spin(t, origin(n), 0, deg * f), (0.5, 1.0))

    # rotors: least height of the blades over the body, and between the two discs
    body = tree([t for n, ts in model.items() if not n.startswith("rotor") for t, _ in ts])
    for power, label in ((0, "at rest"), (30, "idling"), (100, "in flight")):
        cone = 2.2 - power * 0.05                              # as in scripts/ch47.js
        least = {}
        for rotor, way in (("rotor", 1), ("rotor_aft", -1)):
            hub = origin(rotor)
            for k in range(3):
                name = "%s_blade_%d" % (rotor, k)
                o = origin(name)
                a0 = math.atan2(o[0] - hub[0], o[2] - hub[2])
                pts = np.unique(np.round(np.concatenate([t for t, _ in model[name]]), 4), axis=0)
                flat0 = spin(pts, hub, 1, -math.degrees(a0))                      # blade along +z, its pin 0.30 m out
                drop = spin(flat0, hub + (0, 0, 0.30), 0, cone)
                for deg in range(0, 360, 3):
                    q = drop
                    if rotor == "rotor":                                          # rides up over the engines
                        lift = 1 - min(max((abs(deg - 180) - 16) / 34, 0), 1)
                        q = spin(flat0, hub + (0, 0, 0.30), 0, min(cone, cone + (-0.6 - cone) * lift))
                    q = spin(q, hub, 1, deg)
                    for p in q[:: max(1, len(q) // 60)]:
                        hit = body.ray_cast(Vector(p + (0, 0.5, 0)), Vector((0, -1, 0)), GREAT)
                        if hit[0] is not None and np.hypot(p[0] - hub[0], p[2] - hub[2]) > 1.2:
                            gap = float(p[1] - hit[0][1])
                            if gap < least.get(rotor, (9,))[0]:
                                least[rotor] = (round(gap, 3), deg, [round(float(c), 2) for c in p])
                if k == 0:
                    least[rotor + " tip y"] = round(float(drop[np.argmax(drop[:, 2])][1]), 3)
        print("== rotors %s: least gap over the body" % label, least)

    # the hold
    bay = doc["nodes"][index["socket_cargo_bay"]]
    c, s = np.array(bay["translation"], float), np.array(bay["scale"], float)
    a, b = c - s / 2, c + s / 2
    poke = Counter()
    deep = {}
    for n, ts in model.items():
        if n in turning or n in ("ramp", "cargo_doors"):
            continue
        for t, _ in ts:
            if n.startswith("seats_"):
                side = -1 if n[6] == "l" else 1
                if n.endswith("legs"):
                    t = spin(t, origin(n), 2, -side * HANG)
                t = spin(t, origin(n[:7]), 2, side * FOLD)
            for p in (*t, t.mean(0)):
                d = min((p - a).min(), (b - p).min())
                if d > 0.0:
                    poke[n] += 1
                    if d > deep.get(n, (0,))[0]:
                        deep[n] = (round(float(d), 3), [round(float(q), 2) for q in p])
    print("== hold: box", a.round(3).tolist(), b.round(3).tolist(), "points of", dict(poke), "deepest", deep)

    # vehicles driven in: what of the hold they touch, standing 1 cm over the floor
    room, owner = [], []
    for (node, part), v in comp.items():
        base = node.split("@")[0]
        if base in turning or base in ("ramp", "cargo_doors"):
            continue
        for t in v:
            if base.startswith("seats_"):
                side = -1 if base[6] == "l" else 1
                if base.endswith("legs"):
                    t = spin(t, origin(base), 2, -side * HANG)
                t = spin(t, origin(base[:7]), 2, side * FOLD)
            room.append(t)
            owner.append("%s/%s" % (base, parts[str(part)]["asm"]))
    R = tree(room)
    pack = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/ground")
    for name in ("humvee", "toyota_land_cruiser_79"):
        _, guest = load(os.path.join(pack, name, name + ".glb"))
        ts = [t for k, v in guest.items() for t, _ in v if "antenna" not in k]
        low, high = np.min([t.min(0) for t in ts], 0), np.max([t.max(0) for t in ts], 0)
        ts = [t + (0, 0.99 - low[1], -6.5 - (low[2] + high[2]) / 2) for t in ts]
        touch, at = Counter(), {}
        for i, j in R.overlap(tree(ts)):
            touch[owner[i]] += 1
            at.setdefault(owner[i], [round(float(c), 2) for c in ts[j].mean(0)])
        print("== guest %s: size" % name, (high - low).round(2).tolist(), [(k, v, at[k]) for k, v in touch.most_common(10)])

    # drawn floor and ramp over their colliders
    w = {n["name"]: n for n in doc["nodes"]}
    blob = K.read_glb(path)[1]
    for n in doc["nodes"]:                                     # boxes without a material, for the reader below
        for q in doc["meshes"][n["mesh"]]["primitives"] if "mesh" in n else ():
            q.setdefault("material", 0)
    boxes_c = {}
    for n in doc["nodes"]:
        if n["name"].startswith("collider") and "mesh" in n:
            boxes_c[n["name"]] = np.concatenate([np.array(t[0], float) for t in K.triangles(doc, blob, worlds, n["name"])])
    for z in (-1.2, -3.0, -6.0, -9.0, -11.0):
        hit = T.ray_cast(Vector((0.35, 2.0, z)), Vector((0, -1, 0)), 4)
        print("== floor z %.1f drawn %.3f collider %.3f" % (z, hit[0][1], boxes_c["collider_body_0"][:, 1].max()))
    r = boxes_c["collider_ramp_7"]
    drawn = np.concatenate([t for t, _ in model["ramp"]])
    print("== ramp collider", r.min(0).round(3).tolist(), r.max(0).round(3).tolist(), "drawn", drawn.min(0).round(3).tolist(), drawn.max(0).round(3).tolist())
    low = spin(drawn, origin("ramp"), 0, -60.0)
    print("== ramp open: lowest", round(float(low[:, 1].min()), 3), "end z", round(float(low[:, 2].min()), 3))


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    main(*args[:2])

"""Check the built M1A2 interior for defects (run in Blender, after interior_m1a2.py).

    blender -b --factory-startup --python "$PWD/tools/internal/interior_m1a2_audit.py" -- <work dir>

Floating: a part nothing connects to the armour. Dangling: a rod end in mid air. Overlap: two assemblies cutting
into each other. Crew: geometry inside a rider's body boxes (rigs.txt in the work dir, from the game's seat rig).
Sweep: turret-borne parts meeting hull-borne parts as the turret turns; breech meeting turret parts as it pitches.
Screen view: anything standing between a sight screen and the eye that reads it.
"""
import json
import math
import os
import sys

import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as M  # noqa: E402

FRAMES = {"interior_hull": "hull", "body_back": "hull", "interior_turret": "turret", "turret_back": "turret",
          "interior_screens": "turret", "interior_breech": "breech", "hatch_back": "loader_lid",
          "commander_hatch_lid_in": "commander_lid", "driver_hatch_lid_in": "driver_lid"}
# armour each frame hangs from
ARMOUR = {"hull": ("body",), "turret": ("turret",), "breech": ("cannon", "barrel"), "loader_lid": ("hatch",),
          "commander_lid": ("commander_hatch_lid",), "driver_lid": ("driver_hatch_lid",)}
TOUCH = 0.006
# assemblies meant to run into each other
# surfaces whose far side no one sees: sinking into one this far is how a foot or a mount is fixed
HIDDEN_BEHIND = {"shell_floor": 0.06, "shell_walls": 0.06, "shell_front": 0.06, "shell_rear": 0.06}
# parts whose job is to pass through: the gun through the mantlet, the cupola ring lining its hole, lid furniture
THROUGH = {("breech", "armour"), ("cupola", "armour"), ("cupola", "shell_liner")}
BEDDED = {("blast_door", "door_rails"), ("danger_sign", "door_rails"), ("batteries", "plinths"), ("hull_ammo", "plinths"),
          ("conduits", "gps"), ("basket_posts", "citv"), ("basket_posts", "knee_guards")}
# rods whose free end is the point: grips and knobs
FREE_ENDS = {"steering"}
PIVOT = np.array((0.0, 1.7941, 1.5554))
# gun pitch (degrees, as pitched() takes them), height under which turret-borne parts can meet hull-borne ones, and
# whether the hull's own walls and floors count in that sweep
PITCH = (-13, 5)
TURRET_LOW = 1.49
SWEEP_SHELLS = False
# (x, z) of the axis the turret turns about
TURRET_AXIS = (0.0, 0.0)


def load(work):
    data = np.load(os.path.join(work, "mesh.npz"))
    with open(os.path.join(work, "parts.json")) as f:
        parts = {int(k): v for k, v in json.load(f).items()}
    tris, comp = [], []
    for key in data.files:
        if not key.endswith("|p"):
            continue
        name = key[:-2]
        p, i, c = data[key], data[name + "|i"].reshape(-1, 3), data[name + "|c"]
        tris += list(p[i])
        comp += list(c)
    return np.array(tris), np.array(comp), parts


def samples(t, spacing=0.02):
    a, b, c = t
    longest = max(np.linalg.norm(b - a), np.linalg.norm(c - b), np.linalg.norm(a - c))
    n = int(min(40, max(1, math.ceil(longest / spacing))))
    out = [a + (b - a) * (i / n) + (c - a) * (j / n) for i in range(n + 1) for j in range(n + 1 - i)]
    return out


def tree_of(tris):
    verts = [Vector(p) for t in tris for p in t]
    return BVHTree.FromPolygons(verts, [(3 * i, 3 * i + 1, 3 * i + 2) for i in range(len(tris))], all_triangles=True)


def floating(tris, comp, parts, armour):
    out = []
    for frame in ARMOUR:
        mine = [i for i in range(len(tris)) if FRAMES[parts[comp[i]]["node"]] == frame]
        if not mine:
            continue
        shell = armour[frame]
        every = [tris[i] for i in mine] + shell
        owner = [int(comp[i]) for i in mine] + [-1] * len(shell)
        tree = tree_of(every)
        links = {c: set() for c in set(owner)}
        for i in mine:
            c = int(comp[i])
            for p in samples(tris[i]):
                for _, _, k, _ in tree.find_nearest_range(Vector(p), TOUCH):
                    d = owner[k]
                    if d != c:
                        links[c].add(d)
                        links.setdefault(d, set()).add(c)
        reached, queue = {-1}, [-1]
        while queue:
            for d in links.get(queue.pop(), ()):
                if d not in reached:
                    reached.add(d)
                    queue.append(d)
        for c in sorted(set(owner) - reached):
            pts = np.concatenate([tris[i] for i in mine if comp[i] == c])
            out.append((frame, parts[c]["asm"], parts[c]["kind"], pts.min(0).round(3).tolist(), pts.max(0).round(3).tolist()))
    return out


def dangling(tris, comp, parts, armour):
    out = []
    trees = {}
    lo = {int(c): tris[comp == c].reshape(-1, 3).min(0) for c in np.unique(comp)}
    hi = {int(c): tris[comp == c].reshape(-1, 3).max(0) for c in np.unique(comp)}
    for c, info in parts.items():
        for x, y, z, r in info.get("ends", []):
            frame = FRAMES[info["node"]]
            if frame not in trees:
                mine = [i for i in range(len(tris)) if FRAMES[parts[comp[i]]["node"]] == frame]
                every = [tris[i] for i in mine] + armour[frame]
                trees[frame] = (tree_of(every), [int(comp[i]) for i in mine] + [-1] * len(armour[frame]))
            tree, owner = trees[frame]
            near = [owner[k] for _, _, k, _ in tree.find_nearest_range(Vector((x, y, z)), r + 0.008)]
            p = np.array((x, y, z))
            sunk = any(d != c and FRAMES[parts[d]["node"]] == frame and parts[d]["kind"] in ("box", "cyl")
                       and np.all(p >= lo[d] - 0.004) and np.all(p <= hi[d] + 0.004) for d in lo)
            if not sunk and info["asm"] not in FREE_ENDS and not any(d != c for d in near):
                out.append((info["asm"], [round(x, 3), round(y, 3), round(z, 3)]))
    return out


def overlaps(tris, comp, parts):
    """Pairs of assemblies whose surfaces cross (shell surfaces excluded: fittings are bedded into those)."""
    out = {}
    for frame in ARMOUR:
        groups = {}
        for i in range(len(tris)):
            info = parts[comp[i]]
            if FRAMES[info["node"]] == frame and not info["asm"].startswith("shell"):
                groups.setdefault(info["asm"], []).append(i)
        names = sorted(groups)
        trees = {n: tree_of([tris[i] for i in groups[n]]) for n in names}
        for a in range(len(names)):
            for b in range(a + 1, len(names)):
                hit = trees[names[a]].overlap(trees[names[b]])
                if hit and (names[a], names[b]) not in BEDDED:
                    pts = np.concatenate([tris[groups[names[a]][i]] for i, _ in hit])
                    out[(names[a], names[b])] = (len(hit), pts.mean(0).round(2).tolist())
    return out


def zfight(tris, comp, parts, armour):
    """Faces lying on one another and turned the same way: they flicker. {(assembly, other): samples}"""
    out = {}
    for frame in ARMOUR:
        mine = [i for i in range(len(tris)) if FRAMES[parts[comp[i]]["node"]] == frame]
        if not mine:
            continue
        every = [tris[i] for i in mine] + armour[frame]
        tree = tree_of(every)
        normals = []
        for t in every:
            n = np.cross(t[1] - t[0], t[2] - t[0])
            normals.append(n / (np.linalg.norm(n) + 1e-15))
        for k, i in enumerate(mine):
            t = tris[i]
            area = np.linalg.norm(np.cross(t[1] - t[0], t[2] - t[0])) / 2
            if area < 2e-4:
                continue
            c = t.mean(axis=0)
            for p in [c] + [c * 0.35 + v * 0.65 for v in t]:
                for co, _, j, d in tree.find_nearest_range(Vector(p), 0.0007):
                    if j == k or np.dot(normals[j], normals[k]) < 0.996:
                        continue
                    away = np.array(co) - p
                    # lying over it, not merely beside it
                    if np.linalg.norm(away - normals[j] * np.dot(away, normals[j])) > 5e-5:
                        continue
                    other = "armour" if j >= len(mine) else parts[comp[mine[j]]]["asm"]
                    if j < len(mine) and j < k:
                        continue
                    key = (parts[comp[i]]["asm"], other, parts[comp[i]]["node"])
                    out.setdefault(key, []).append(p.round(2).tolist())
    return {k: (len(v), v[len(v) // 2]) for k, v in out.items()}


def rigs(work):
    """{seat: [(slot, centre, 3x3 half axes as rows)]}"""
    out = {}
    path = os.path.join(work, "rigs.txt")
    if not os.path.exists(path):
        return out
    for line in open(path):
        w = line.split()
        v = np.array([float(x) for x in w[2:14]])
        out.setdefault(w[0], []).append((w[1], v[:3], v[3:].reshape(3, 3)))
    return out


def inside_box(p, centre, axes, shrink):
    q = p - centre
    for a in axes:
        h = np.linalg.norm(a)
        if abs(np.dot(q, a / h)) > h - shrink:
            return False
    return True


def crew(tris, comp, parts, bodies, shrink=0.025):
    out = {}
    for seat, boxes in bodies.items():
        for slot, centre, axes in boxes:
            reach = np.linalg.norm(np.linalg.norm(axes, axis=1))
            for i in range(len(tris)):
                t = tris[i]
                if np.any(t.min(0) > centre + reach) or np.any(t.max(0) < centre - reach):
                    continue
                if any(inside_box(p, centre, axes, shrink) for p in samples(t, 0.015)):
                    key = (seat, slot, parts[comp[i]]["asm"])
                    out[key] = out.get(key, 0) + 1
    return out


def turned(t, yaw):
    c, s = math.cos(yaw), math.sin(yaw)
    r = np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
    axis = np.array((TURRET_AXIS[0], 0.0, TURRET_AXIS[1]))
    return (t - axis) @ r.T + axis


def pitched(t, deg):
    """glTF sense about +x through the trunnion: positive = muzzle down."""
    a = math.radians(deg)
    r = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])
    return (t - PIVOT) @ r.T + PIVOT


def pierce(tris, comp, parts, armour, deep=0.008):
    """Fittings that go right through a wall, floor or plate: geometry on both sides of it by more than a bedding depth.
    [(assembly, surface, depth, point)]"""
    out = {}
    for frame in ARMOUR:
        mine = [i for i in range(len(tris)) if FRAMES[parts[comp[i]]["node"]] == frame]
        fittings = {}
        for i in mine:
            if not parts[comp[i]]["asm"].startswith("shell"):
                fittings.setdefault(int(comp[i]), []).append(i)
        shells = [(tris[i], parts[comp[i]]["asm"]) for i in mine if parts[comp[i]]["asm"].startswith("shell")]
        shells += [(t, "armour") for t in armour[frame]]
        if not fittings or not shells:
            continue
        tree = tree_of([t for t, _ in shells])
        for c, ids in fittings.items():
            hits = {k for _, k in tree_of([tris[i] for i in ids]).overlap(tree)}
            if not hits:
                continue
            pts = np.array([p for i in ids for p in samples(tris[i], 0.012)])
            for k in hits:
                s, surface = shells[k]
                n = np.cross(s[1] - s[0], s[2] - s[0])
                area = np.linalg.norm(n)
                if area < 4e-4:
                    continue
                n = n / area
                d = (pts - s[0]) @ n
                near = np.abs(d) < 0.12
                q = pts[near] - np.outer(d[near], n)
                inside = np.ones(len(q), bool)
                for a in range(3):
                    edge = s[(a + 1) % 3] - s[a]
                    # strictly within, so a part standing on an edge does not count
                    inside &= np.cross(edge, q - s[a]) @ n >= 0.002 * np.linalg.norm(edge)
                e = d[near][inside]
                if not len(e):
                    continue
                depth = float(min(max(e.max(), 0.0), max(-e.min(), 0.0)))
                key = (parts[c]["asm"], surface)
                if frame.endswith("_lid") or key in THROUGH:
                    continue
                if depth > HIDDEN_BEHIND.get(surface, deep) and depth > out.get(key, (0,))[0]:
                    out[key] = (depth, pts[near][inside][np.argmin(np.abs(e))].round(2).tolist())
    return [list(k) + [round(v[0], 3), v[1]] for k, v in sorted(out.items(), key=lambda kv: -kv[1][0])]


def screen_view(tris, comp, parts, doc, blob, worlds):
    """What stands between each sight screen and the eye that reads it. [(screen, assembly, blocked points of 48)]"""
    out = {}
    turret = [i for i in range(len(tris)) if FRAMES[parts[comp[i]]["node"]] != "hull"]
    tree = tree_of([tris[i] for i in turret])
    for name, eye in M.SCREEN_EYES.items():
        corners = np.concatenate([t[0] for t in M.triangles(doc, blob, worlds, name)])
        corners = np.unique(corners.round(5), axis=0)
        c = corners.mean(axis=0)
        u = corners[np.argmax(np.linalg.norm(corners - corners[0], axis=1))]
        others = [p for p in corners if not np.allclose(p, corners[0]) and not np.allclose(p, u)]
        for a in np.linspace(0.08, 0.92, 8):
            for b in np.linspace(0.08, 0.92, 6):
                p = (corners[0] * (1 - a) + others[0] * a) * (1 - b) + (others[1] * (1 - a) + u * a) * b
                d = p - eye
                length = float(np.linalg.norm(d))
                hit = tree.ray_cast(Vector(eye), Vector(d / length), length - 0.002)
                if hit[0] is not None:
                    key = (name, parts[comp[turret[hit[2]]]]["asm"])
                    out[key] = out.get(key, 0) + 1
    return [list(k) + [v] for k, v in sorted(out.items())]


def sweeps(tris, comp, parts):
    frame = np.array([FRAMES[parts[c]["node"]] for c in comp])
    name = [parts[c]["asm"] for c in comp]
    hull = [i for i in range(len(tris)) if frame[i] == "hull" and (SWEEP_SHELLS or not name[i].startswith("shell"))
            and name[i] != "shell_liner"]
    low = [i for i in range(len(tris)) if frame[i] == "turret" and tris[i][:, 1].min() < TURRET_LOW and name[i] != "shell_liner"]
    htree = tree_of([tris[i] for i in hull])
    yawed = {}
    for deg in range(0, 360, 5):
        for a, b in tree_of(turned(tris[low], math.radians(deg))).overlap(htree):
            yawed.setdefault((name[low[a]], name[hull[b]]), set()).add(deg)
    gun = [i for i in range(len(tris)) if frame[i] == "breech"]
    rest = [i for i in range(len(tris)) if frame[i] == "turret" and name[i] not in ("shell_liner", "mantlet")]
    rtree = tree_of([tris[i] for i in rest])
    pitch = {}
    for deg in range(PITCH[0], PITCH[1] + 1):
        for a, b in tree_of(pitched(tris[gun], deg)).overlap(rtree):
            pitch.setdefault((name[gun[a]], name[rest[b]]), set()).add(deg)
    return yawed, pitch


def main(work):
    tris, comp, parts = load(work)
    doc, blob = M.read_glb(os.path.join(work, "source.glb"))
    worlds = M.world_matrices(doc)
    armour = {f: [t[0] for n in names for t in M.triangles(doc, blob, worlds, n)] for f, names in ARMOUR.items()}
    report = {}
    report["floating"] = floating(tris, comp, parts, armour)
    report["dangling"] = dangling(tris, comp, parts, armour)
    report["overlap"] = sorted((list(k) + list(v) for k, v in overlaps(tris, comp, parts).items()))
    report["zfight"] = sorted((list(k) + list(v) for k, v in zfight(tris, comp, parts, armour).items()), key=lambda r: -r[3])
    report["pierce"] = pierce(tris, comp, parts, armour)
    report["screen_view"] = screen_view(tris, comp, parts, doc, blob, worlds)
    bodies = rigs(work)
    report["crew"] = sorted([list(k) + [v] for k, v in crew(tris, comp, parts, bodies).items()])
    worst = {}
    for deg in range(PITCH[0], PITCH[1] + 1, 3):
        moved = tris.copy()
        gun = np.array([FRAMES[parts[c]["node"]] == "breech" for c in comp])
        moved[gun] = pitched(tris[gun], deg)
        for k, v in crew(moved[gun], comp[gun], parts, bodies).items():
            worst[k] = max(worst.get(k, 0), v)
    report["crew_breech_sweep"] = sorted([list(k) + [v] for k, v in worst.items()])
    yawed, pitch = sweeps(tris, comp, parts)
    report["turret_sweep"] = sorted([list(k) + [len(v), min(v), max(v)] for k, v in yawed.items()])
    report["breech_sweep"] = sorted([list(k) + [min(v), max(v)] for k, v in pitch.items()])
    with open(os.path.join(work, "audit.json"), "w") as f:
        json.dump(report, f, indent=1)
    for key, rows in report.items():
        print("== %s: %d" % (key, len(rows)))
        for row in rows:
            print("  ", row)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--") + 1])

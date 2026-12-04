"""Check the built Kilo interior for defects (run in Blender, after interior_kilo.py and interior_kilo_paint.py).

    blender -b --factory-startup --python "$PWD/tools/internal/interior_kilo_audit.py" -- <work dir>

interior_m1a2_audit.py's floating / dangling / overlap / zfight / pierce checks, one frame per room with the room's own
shell as the thing fittings hang from; crew: geometry inside a seated rider's boxes (rigs.txt); holes: rays from every
crew eye and from points about each room must end on the front of an interior face; outer_inside: nothing of the outer
model seen before the room's lining from those points; outside: no interior vertex beyond
the outer hull, none above the surfaced waterline margin.
Not covered: how the game lights or draws the rooms; anything outside the rooms.
"""
import json
import math
import os
import sys

import numpy as np
from mathutils import Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_audit as A  # noqa: E402
import interior_kilo as M  # noqa: E402
import interior_m1a2 as K  # noqa: E402

ROOMS = {"interior_control": M.CONTROL, "interior_torpedo": M.TORPEDO, "interior_quarters": M.QUARTERS}
A.FRAMES.clear()
A.FRAMES.update({n: r.name for n, r in ROOMS.items()})
A.ARMOUR.clear()
A.ARMOUR.update({r.name: () for r in ROOMS.values()})
A.BEDDED.clear()
# valve stems screwed into the pipe they serve
A.BEDDED.update({("deckhead_pipes", "deckhead_valves"), ("tr_valves", "trim_pipes_tr")})
A.THROUGH = set()
# grips and spouts, whose end is the point
A.FREE_ENDS = {"helm_yoke", "plane_yoke", "attack_periscope", "search_periscope", "samovar", "faucet"}
# surfaces sunk into a shell this far are how a foot, pipe or mount is fixed; the far side is never seen
A.HIDDEN_BEHIND = {"shell_" + r.name: 0.012 for r in ROOMS.values()}
WATERLINE = 3.0
MARGIN = 0.35


def fibonacci(count):
    k = np.arange(count) + 0.5
    y = 1 - 2 * k / count
    r = np.sqrt(1 - y * y)
    a = k * 2.399963
    return np.stack([r * np.cos(a), y, r * np.sin(a)], 1)


def holes(tris, comp, parts):
    """{(room, viewpoint): rays that miss or meet the back of a face}"""
    dirs = fibonacci(6000)
    out = {}
    for node, room in ROOMS.items():
        mine = np.array([i for i in range(len(tris)) if parts[comp[i]]["node"] == node])
        tree = A.tree_of(tris[mine])
        normals = np.cross(tris[mine][:, 1] - tris[mine][:, 0], tris[mine][:, 2] - tris[mine][:, 0])
        normals /= np.linalg.norm(normals, axis=1, keepdims=True) + 1e-15
        eyes = {name: M.seat_pos(name)[0] for name in M.SEATS if M.SEATS[name][0] is room}
        for k, z in enumerate(np.linspace(room.z0 + 0.5, room.z1 - 0.9, 5)):
            for j, (x, h) in enumerate(((-0.35, 1.75), (0.3, 0.9), (-1.2, 2.0))):
                eyes["free%d_%d" % (k, j)] = np.array((x, room.floor + h, z))
        for name, eye in eyes.items():
            # an eye shut inside a fitting is no viewpoint
            near = tree.find_nearest(Vector(eye))
            if near[3] is not None and near[3] < 0.03:
                continue
            bad, where = 0, None
            for d in dirs:
                hit = tree.ray_cast(Vector(eye), Vector(d), 40.0)
                if hit[0] is None or np.dot(normals[hit[2]], d) > 1e-6:
                    bad += 1
                    where = None if hit[0] is None else (np.round(hit[0], 2).tolist(), parts[comp[mine[hit[2]]]]["asm"])
                    if where is None:
                        where = ("miss", np.round(d, 2).tolist())
            if bad:
                inside = sum(1 for d in dirs[::40] if (lambda h: h[0] is not None and np.dot(normals[h[2]], d) > 1e-6)(
                    tree.ray_cast(Vector(eye), Vector(d), 40.0)))
                if name.startswith("free") and inside > len(dirs[::40]) * 0.5:
                    continue
                out[(room.name, name)] = (bad, where)
    return out


def outside(tris, comp, parts, work):
    """Interior vertices beyond the outer pressure hull, or too near the surfaced waterline."""
    doc, blob = K.read_glb(os.path.join(work, "source.glb"))
    worlds = K.world_matrices(doc)
    hull = [t[0] for n in ("01_HULL_bow_mesh", "02_HULL_midbody_mesh", "03_HULL_stern_mesh")
            for t in K.triangles(doc, blob, worlds, n)]
    tree = A.tree_of(hull)
    points = np.unique(tris.reshape(-1, 3).round(3), axis=0)
    beyond, high = [], []
    for p in points:
        radial = np.array((p[0], p[1], 0.0))
        if np.linalg.norm(radial) < 0.5:
            continue
        radial /= np.linalg.norm(radial)
        if tree.ray_cast(Vector(p), Vector(radial), 30.0)[0] is None:
            beyond.append(p.tolist())
        if p[1] > WATERLINE - MARGIN:
            high.append(p.tolist())
    return beyond, high


def exterior_inside(tris, comp, parts, work):
    """{(room, outer node): rays} where a crew eye or a point of the room meets the outer model before the room's lining."""
    doc, blob = K.read_glb(os.path.join(work, "source.glb"))
    worlds = K.world_matrices(doc)
    names = [n["name"] for n in doc["nodes"] if "mesh" in n and n["name"][:1].isdigit()]
    outer, owner = [], []
    for name in names:
        got = [t[0] for t in K.triangles(doc, blob, worlds, name)]
        outer += got
        owner += [name] * len(got)
    outer_tree = A.tree_of(outer)
    dirs = fibonacci(3000)
    out = {}
    for node, room in ROOMS.items():
        tree = A.tree_of([tris[i] for i in range(len(tris)) if parts[comp[i]]["node"] == node])
        eyes = [M.seat_pos(name)[0] for name in M.SEATS if M.SEATS[name][0] is room]
        eyes += [np.array((x, room.floor + h, z)) for z in np.linspace(room.z0 + 0.5, room.z1 - 0.9, 5)
                 for x, h in ((-0.35, 1.75), (0.3, 0.9), (-1.2, 2.0))]
        for eye in eyes:
            for d in dirs:
                a = outer_tree.ray_cast(Vector(eye), Vector(d), 40.0)
                if a[0] is None:
                    continue
                b = tree.ray_cast(Vector(eye), Vector(d), 40.0)
                if b[0] is None or a[3] < b[3] - 0.001:
                    key = (room.name, owner[a[2]])
                    out[key] = out.get(key, 0) + 1
    return out


# what a rider is meant to touch: the chair under them, the rest under the feet, the grips in their hands
CONTACT = ("chair_", "bench_crew", "footrest_crew", "helm_yoke", "plane_yoke")


def main(work):
    tris, comp, parts = A.load(work)
    shells = {r.name: [tris[i] for i in range(len(tris))
                       if parts[comp[i]]["node"] == n and parts[comp[i]]["asm"] == "shell_" + r.name]
              for n, r in ROOMS.items()}
    report = {}
    report["floating"] = A.floating(tris, comp, parts, shells)
    report["dangling"] = A.dangling(tris, comp, parts, shells)
    report["overlap"] = sorted((list(k) + list(v) for k, v in A.overlaps(tris, comp, parts).items()))
    report["zfight"] = sorted((list(k) + list(v) for k, v in A.zfight(tris, comp, parts, {r: [] for r in shells}).items()),
                              key=lambda r: -r[3])
    report["pierce"] = A.pierce(tris, comp, parts, {r: [] for r in shells})
    bodies = A.rigs(work)
    report["crew"] = sorted([list(k) + [v] for k, v in A.crew(tris, comp, parts, bodies).items()
                             if not k[2].startswith(CONTACT)])
    report["holes"] = sorted([list(k) + list(v) for k, v in holes(tris, comp, parts).items()])
    report["outer_inside"] = sorted([list(k) + [v] for k, v in exterior_inside(tris, comp, parts, work).items()])
    beyond, high = outside(tris, comp, parts, work)
    report["beyond_hull"] = beyond[:20]
    report["near_waterline"] = high[:20]
    with open(os.path.join(work, "audit.json"), "w") as f:
        json.dump(report, f, indent=1, default=float)
    for key, rows in report.items():
        print("== %s: %d" % (key, len(rows)))
        for row in rows[:80]:
            print("  ", row)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--") + 1])

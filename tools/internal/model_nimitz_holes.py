"""Holes and z-fighting in the Nimitz, as the game draws it (back faces culled). Run in headless Blender.

    blender -b --factory-startup --python "$PWD/tools/internal/model_nimitz_holes.py" -- <pack assets dir>

backface: the first surface along a ray shows its back, so in game one looks through it. Rays from a shell of
viewpoints round the ship and from eye height in every walkable space.
sky: a ray from a room with no opening that leaves the ship.
zfight: two faces in one plane, facing the same way, covering the same spot with different texels.
Not covered: gaps narrower than the ray spacing, and faces that cross at a shallow angle.
"""
import math
import os
import sys

import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
import glb  # noqa: E402
from model_nimitz_view import accessor  # noqa: E402

# eye positions inside the ship: name -> (point, sealed: no ray from here may reach the sky)
INSIDE = {
    "hangar_1": ((0, 9.62, 40), False), "hangar_2": ((-9, 9.62, -30), False), "hangar_3": ((8, 9.62, -104), False),
    "hangar_high": ((-12, 14.0, 10), False), "fantail": ((4, 9.62, -150), False), "forecastle": ((0, 9.62, 100), False),
    "forecastle_bow": ((0, 9.62, 140), False),
    "mess": ((0, 6.02, 20), True), "mess_side": ((-9, 6.02, 33), True), "berthing": ((0, 6.02, -23), True),
    "berthing_aisle": ((-14.3, 6.02, -34), True), "cross": ((5, 6.02, 1), True),
    "cdc": ((-5.5, 17.72, -46), True), "cdc_aft": ((4, 17.72, -64), True), "ready": ((-8, 17.72, -20), True),
    "passage": ((-16.5, 17.72, -35), True), "passage_aft": ((-17.2, 17.72, -63), True),
    "vestibule": ((-24, 17.72, -50), True),
    "reactor_1": ((15.2, 6.02, -50), True), "reactor_1_low": ((12, 2.62, -44), True),
    "reactor_2": ((-15.2, 6.02, -69), False), "reactor_2_low": ((-10.8, 2.62, -65), False),
    "mmr_1": ((15.6, 6.02, -87), False), "mmr_1_low": ((0, 2.62, -85), False),
    "mmr_2": ((-15.6, 6.02, -108), False), "mmr_2_low": ((0, 2.62, -106), False),
    "eos": ((0.2, 6.02, -117.6), False),
    "sickbay": ((0.3, 6.02, 45), True), "store": ((0.2, 6.02, 63.7), True), "fitness": ((0.2, 6.02, 76), True),
    "arresting": ((0.3, 17.72, -106), True), "ready_2": ((-7.8, 17.72, -69), True),
    "ready_3": ((-5.6, 17.72, -2), True), "wardroom": ((3.3, 17.72, 13), True), "cabin": ((0.4, 17.72, 25.4), True),
    "catapult": ((-2.7, 17.72, 53), True), "passage_fwd": ((-16.5, 17.72, 61), True),
    "passage_far_aft": ((-16.5, 17.72, -126), True), "air_wing": ((0.2, 9.62, 28), False),
    "air_wing_aft": ((-3, 11.5, -120), False),
    "fdc": ((-28, 20.62, -47), False), "electronics": ((-28.5, 24.2, -58), False), "flag": ((-28, 27.7, -55), False),
    "bridge": ((-28, 31.2, -55), False), "prifly": ((-28, 34.7, -56), False),
}


def triangles(assets):
    doc, blob = glb.read(os.path.join(assets, "models/ships/nimitz/nimitz.glb"))
    tris, uvs, tags = [], [], []
    for n in doc["nodes"]:
        if "mesh" not in n or n["name"].startswith(("collider", "hit_", "socket_")):
            continue
        at = np.array(n.get("translation", (0, 0, 0)), float)
        for p in doc["meshes"][n["mesh"]]["primitives"]:
            pos = accessor(doc, blob, p["attributes"]["POSITION"]) + at
            uv = accessor(doc, blob, p["attributes"]["TEXCOORD_0"])
            ind = accessor(doc, blob, p["indices"]).reshape(-1, 3).astype(int)
            tris.append(pos[ind])
            uvs.append(uv[ind])
            tags += [(n["name"], doc["materials"][p["material"]]["name"])] * len(ind)
    return np.concatenate(tris), np.concatenate(uvs), tags


def sphere_directions(n):
    k = np.arange(n) + 0.5
    y = 1 - 2 * k / n
    r = np.sqrt(1 - y * y)
    a = k * math.pi * (3 - math.sqrt(5))
    return np.stack((r * np.cos(a), y, r * np.sin(a)), axis=1)


def rays(bvh, eye, directions):
    for d in directions:
        hit, normal, index, _ = bvh.ray_cast(Vector(eye), Vector(d), 2000.0)
        yield d, hit, normal, index


def report(title, found, limit=16):
    print("== %s: %d" % (title, sum(v[0] for v in found.values())))
    for key, (count, where) in sorted(found.items(), key=lambda kv: -kv[1][0])[:limit]:
        print("   %6d  %-60s e.g. %s" % (count, key, where))


def add(found, key, where):
    count, first = found.get(key, (0, where))
    found[key] = (count + 1, first)


def main():
    assets = os.path.abspath(sys.argv[sys.argv.index("--") + 1])
    tris, uvs, tags = triangles(assets)
    verts = [Vector(p) for p in tris.reshape(-1, 3)]
    bvh = BVHTree.FromPolygons(verts, [(3 * i, 3 * i + 1, 3 * i + 2) for i in range(len(tris))], epsilon=0.0)

    a, b, c = tris[:, 0], tris[:, 1], tris[:, 2]
    n = np.cross(b - a, c - a)
    area = np.linalg.norm(n, axis=1)
    n = n / np.maximum(area, 1e-12)[:, None]
    off = np.einsum("ij,ij->i", n, a)

    def twinned(index, hit):
        """A face turned the other way lies on the same spot (a sheet drawn from both sides)."""
        p = np.array(hit)
        near = np.nonzero((n @ n[index] < -0.98) & (np.abs(n @ p - off) < 0.006))[0]
        for j in near:
            m = np.array((b[j] - a[j], c[j] - a[j])).T
            s = np.linalg.lstsq(m, p - a[j], rcond=None)[0]
            if s[0] > -1e-3 and s[1] > -1e-3 and s.sum() < 1.002:
                return True
        return False

    back, sky = {}, {}
    inside_dirs = sphere_directions(6000)
    for name, (eye, sealed) in INSIDE.items():
        for d, hit, normal, index in rays(bvh, eye, inside_dirs):
            if hit is None:
                if sealed:
                    add(sky, name, tuple(round(float(v), 2) for v in d))
            elif normal.dot(Vector(d)) > 1e-4 and not twinned(index, hit):
                add(back, "%s: %s" % (name, tags[index][0]), tuple(round(v, 1) for v in hit))
    report("backface from inside", back, 30)
    report("sky from a sealed room", sky)

    outside = {}
    targets = [(0, 8, z) for z in (-150, -100, -50, 0, 50, 100, 150)] + [(-30, 35, -55), (-30, 50, -55)]
    rng = np.random.default_rng(5)
    seen = 0
    for view in sphere_directions(90):
        if view[1] < -0.65:
            continue
        for target in targets:
            eye = np.array(target) + view * 420.0
            aim = np.array(target) + rng.uniform(-28, 28, (260, 3)) * (1.0, 0.45, 1.0)
            for p in aim:
                direction = p - eye
                direction /= np.linalg.norm(direction)
                hit, normal, index, _ = bvh.ray_cast(Vector(eye), Vector(direction), 2000.0)
                if hit is None:
                    continue
                seen += 1
                if normal.dot(Vector(direction)) > 1e-4 and not twinned(index, hit):
                    where = tuple(round(v, 1) for v in hit)
                    add(outside, "%s %s" % (tags[index][0], (round(hit[0] / 6) * 6, round(hit[1] / 4) * 4,
                                                             round(hit[2] / 12) * 12)), where)
    report("backface from outside (of %d hits)" % seen, outside, 30)

    # z-fighting
    planes = {}
    for i in np.nonzero(area > 0.02)[0]:
        planes.setdefault((tuple(np.round(n[i], 2)), int(round(off[i] / 0.012))), []).append(i)
    fights = {}
    weights = np.array(((1 / 3, 1 / 3, 1 / 3), (0.6, 0.2, 0.2), (0.2, 0.6, 0.2), (0.2, 0.2, 0.6)))
    for (normal, _), members in planes.items():
        if len(members) < 2:
            continue
        members = np.array(members)
        drop = int(np.argmax(np.abs(normal)))
        keep = [k for k in range(3) if k != drop]
        flat = tris[members][:, :, keep]
        lo, hi = flat.min(axis=1), flat.max(axis=1)
        for k, i in enumerate(members):
            for w in weights:
                p = w @ flat[k]
                near = np.nonzero(np.all((lo <= p) & (hi >= p), axis=1))[0]
                for j in near:
                    if j == k:
                        continue
                    t = flat[j]
                    m = np.array((t[1] - t[0], t[2] - t[0])).T
                    det = np.linalg.det(m)
                    if abs(det) < 1e-9:
                        continue
                    s = np.linalg.solve(m, p - t[0])
                    if s[0] > 0.02 and s[1] > 0.02 and s.sum() < 0.98:
                        other = members[j]
                        if abs(off[i] - off[other]) > 0.008 or np.dot(n[i], n[other]) < 0.99:
                            continue
                        mine = w @ uvs[i]
                        theirs = np.array((1 - s.sum(), s[0], s[1])) @ uvs[other]
                        if tags[i][1] == tags[other][1] and np.allclose(mine % 1, theirs % 1, atol=0.004):
                            continue
                        pt = w @ tris[i]
                        add(fights, "%s | %s  %s | %s" % (tags[i][0], tags[other][0], tags[i][1], tags[other][1]),
                            tuple(round(float(v), 2) for v in pt))
                        break
    report("zfight samples", fights, 30)


if __name__ == "__main__":
    main()

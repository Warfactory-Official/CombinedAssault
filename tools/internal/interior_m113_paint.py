#!/usr/bin/env python3
"""Paint the M113 interior atlas from interior_m113.py's layout + AO bake, splice the meshes into the pack model, mend
the outer model, derive the damaged / wrecked tiles.

    python3 tools/internal/interior_m113_paint.py <work dir> [--font file.ttf]

Outer model: the lower rear plate, which stood 0.2 m up into the doorway with the ramp down, is cut back to the sill
(the ramp's own plate covers that band shut); the fenders and track guards, which ran on through the side plates into
the crew space, end inside them; a roof rib no longer crosses the cupola opening, nor the glacis' top edge the
driver's; faces lying on one another (alternate
road wheels, a cupola hatch hinge, the corners of the rear plate) are parted.
"""
import argparse
import math
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_merkava_paint as MP  # noqa: E402

P = MP.P
glb = P.glb
MODEL = os.path.join(P.PACK, "models/ground/m113/m113.glb")
ATLAS = os.path.join(P.PACK, "textures/ground/m113/m113_interior.png")
SILL = 0.965                   # as the lining in interior_m113.py: the doorway's floor edge
APART = 0.0025                 # how far coplanar faces are parted


class Mend:
    def __init__(self, doc, blob):
        self.doc, self.blob = doc, blob
        self.worlds = MP.worlds_of(doc)
        self.names = [m["name"] for m in doc["materials"]]

    def accessor(self, array, ctype, kind, target, bounds=False):
        while len(self.blob) % 4:
            self.blob.append(0)
        raw = array.tobytes()
        self.doc["bufferViews"].append({"buffer": 0, "byteOffset": len(self.blob), "byteLength": len(raw), "target": target})
        self.blob.extend(raw)
        acc = {"bufferView": len(self.doc["bufferViews"]) - 1, "componentType": ctype, "count": len(array), "type": kind}
        if bounds:
            acc["min"] = [float(v) for v in array.min(axis=0)]
            acc["max"] = [float(v) for v in array.max(axis=0)]
        self.doc["accessors"].append(acc)
        return len(self.doc["accessors"]) - 1

    def prims(self, node):
        i, m = self.worlds[node]
        return self.doc["meshes"][self.doc["nodes"][i]["mesh"]]["primitives"], m

    def world(self, prim, m):
        pos = MP.read(self.doc, self.blob, prim["attributes"]["POSITION"]).astype(float)
        return pos @ m[:3, :3].T + m[:3, 3]

    def move(self, node, pick, offset):
        """Every vertex of the node pick() takes (world points in, mask out) shifted by offset (world). -> count"""
        prims, m = self.prims(node)
        done, count = {}, 0
        for prim in prims:
            key = prim["attributes"]["POSITION"]
            if key not in done:
                pos = self.world(prim, m)
                mask = pick(pos)
                count += int(mask.sum())
                pos[mask] += offset
                local = ((pos - m[:3, 3]) @ np.linalg.inv(m[:3, :3]).T).astype("<f4")
                done[key] = self.accessor(local, 5126, "VEC3", 34962, True) if mask.any() else key
            prim["attributes"] = dict(prim["attributes"], POSITION=done[key])
        return count

    def reshape(self, node, change):
        """change(world points 3x3, uv 3x2, material) -> None to keep the triangle, else [(points, uv)] replacing it; the
        replacements go on the end of the node's vertex buffer. -> triangles changed"""
        prims, m = self.prims(node)
        add = MP.Outer(self.doc, self.blob)
        total = 0
        for prim in prims:
            pos = self.world(prim, m)
            uv = MP.read(self.doc, self.blob, prim["attributes"]["TEXCOORD_0"]).astype(float)
            idx = MP.read(self.doc, self.blob, prim["indices"]).reshape(-1, 3)
            material = self.names[prim["material"]]
            keep = []
            for t in idx:
                out = change(pos[t], uv[t], material)
                if out is None:
                    keep.append(t)
                    continue
                total += 1
                for p, q in out:
                    add.add(node, material, p, q)
            if len(keep) == len(idx):
                continue
            wide = self.doc["accessors"][prim["indices"]]["componentType"] == 5125
            left = np.array(keep, np.int64).reshape(-1)
            prim["indices"] = self.accessor(left.astype("<u4" if wide else "<u2"), 5125 if wide else 5123, "SCALAR", 34963)
        add.write(self.accessor)
        return total


def below(pts, uv, top):
    """The part of a triangle under height top, as triangles."""
    poly, out = list(zip(pts, uv)), []
    for k, (a, ua) in enumerate(poly):
        b, ub = poly[(k + 1) % 3]
        da, db = top - a[1], top - b[1]
        if da >= 0:
            out.append((a, ua))
        if (da >= 0) != (db >= 0):
            f = da / (da - db)
            out.append((a + (b - a) * f, ua + (ub - ua) * f))
    tris = []
    for k in range(1, len(out) - 1):
        tri = [out[0], out[k], out[k + 1]]
        if np.linalg.norm(np.cross(tri[1][0] - tri[0][0], tri[2][0] - tri[0][0])) > 1e-6:
            tris.append((np.array([t[0] for t in tri]), np.array([t[1] for t in tri])))
    return tris


def sill(pts, uv, mat):
    z, x, y = pts[:, 2], np.abs(pts[:, 0]), pts[:, 1]
    if not (z.min() > -2.385 and z.max() < -2.36 and x.max() < 0.945 and y.max() > SILL + 0.01):
        return None
    if y.min() > 1.17:      # the cap on top comes down with the plate
        return [(pts - (0, y.max() - SILL, 0), uv)]
    return below(pts, uv, SILL)


def carve(pts, uv, planes):
    """The triangle less the convex region where n.p + d > 0 for every plane -> triangles outside it, or None when it
    does not reach into it."""
    rest, outside = list(zip(pts, uv)), []
    for n, d in planes:
        side = [float(np.dot(n, p) + d) for p, _ in rest]
        away, kept = [], []
        for k, (a, ua) in enumerate(rest):
            b, ub = rest[(k + 1) % len(rest)]
            da, db = side[k], side[(k + 1) % len(rest)]
            (kept if da > 0 else away).append((a, ua))
            if (da > 0) != (db > 0):
                f = da / (da - db)
                cut = (a + (b - a) * f, ua + (ub - ua) * f)
                kept.append(cut)
                away.append(cut)
        if len(away) >= 3:
            outside.append(away)
        rest = kept
        if len(rest) < 3:
            return None
    if sum(np.linalg.norm(np.cross(rest[k][0] - rest[0][0], rest[k + 1][0] - rest[0][0])) for k in range(1, len(rest) - 1)) < 2e-6:
        return None
    tris = []
    for poly in outside:
        for k in range(1, len(poly) - 1):
            tri = [poly[0], poly[k], poly[k + 1]]
            if np.linalg.norm(np.cross(tri[1][0] - tri[0][0], tri[2][0] - tri[0][0])) > 2e-6:
                tris.append((np.array([t[0] for t in tri]), np.array([t[1] for t in tri])))
    return tris


def enclosed(pts, uv, mat):
    """Fenders and track guards run on through the side plates into the crew space: what of them lies inside the hull's
    walls (never seen from outside) is cut away."""
    if mat != "m113" or pts[:, 1].max() > 1.52 or pts[:, 1].max() < 1.07 or np.abs(pts[:, 0]).min() >= 1.2:
        return None
    return carve(pts, uv, (((-1, 0, 0), 1.2), ((1, 0, 0), 1.2), ((0, 1, 0), -1.065), ((0, 0, 1), 2.345),
                           ((0, -0.854, -1), 2.30 + 0.854)))


def cupola_rib(pts, uv, mat):
    """A roof joint's rib ran straight across the cupola opening: gone within the ring."""
    y, z = pts[:, 1], pts[:, 2]
    if not (y.min() > 2.07 and y.max() < 2.125 and z.min() > -0.27 and z.max() < -0.20):
        return None
    (cx, cz), r = (0.153, 0.153), 0.466
    z0, z1 = -0.263, -0.206
    h0, h1 = (math.sqrt(r * r - (q - cz) ** 2) for q in (z0, z1))
    slope = (h1 - h0) / (z1 - z0)
    return carve(pts, uv, (((0, 0, 1), -z0 + 0.002), ((0, 0, -1), z1 + 0.002),
                           ((1, 0, slope), -cx + h0 - slope * z0), ((-1, 0, slope), cx + h0 - slope * z0)))


def hatch_sliver(pts, uv, mat):
    """The top edge of the glacis plates stood inside the front of the driver's hatch ring: gone within it."""
    x, y, z = pts[:, 0], pts[:, 1], pts[:, 2]
    if not (mat in ("m113_armor:glacis", "m113_armor:roof") and np.ptp(x) > 2.0 and 2.08 < y.max() < 2.121 and z.max() > 1.37):
        return None
    ring = [(-0.73 + 0.352 * math.cos(2 * math.pi * k / 16), 1.04 + 0.352 * math.sin(2 * math.pi * k / 16)) for k in range(16)]
    planes = [((0, 1, 0), -2.075), ((0, -1, 0), 2.125)]
    for k, (x0, z0) in enumerate(ring):
        x1, z1 = ring[(k + 1) % 16]
        planes.append(((-(z1 - z0), 0, x1 - x0), (z1 - z0) * x0 - (x1 - x0) * z0))
    return carve(pts, uv, planes)


def mend(path):
    doc, blob = glb.read(path)
    m = Mend(doc, bytearray(blob))
    print("  doorway lip: %d triangles cut to the sill" % m.reshape("hull", sill))
    print("  fenders and guards inside the walls: %d triangles cut" % m.reshape("hull", enclosed))
    print("  rib across the cupola opening: %d triangles cut" % m.reshape("hull", cupola_rib))
    print("  glacis edge inside the driver's ring: %d triangles cut" % m.reshape("hull", hatch_sliver))
    for node in ("wheel_left_road1", "wheel_left_road3", "wheel_right_road1", "wheel_right_road3"):
        m.move(node, lambda p: np.ones(len(p), bool), (APART if "left" in node else -APART, 0.0, 0.0))

    def hinge(pts, uv, mat):
        x, y, z = pts[:, 0], pts[:, 1], pts[:, 2]
        if np.ptp(y) < 1e-4 and 2.279 < y[0] < 2.282 and x.min() > 0.06 and x.max() < 0.24 and z.min() < -0.40:
            return [(pts - (0, APART, 0), uv)]
        return None

    print("  cupola hatch: %d hinge faces sunk under the leaf" % m.reshape("cupola_hatch_lid", hinge))

    def light_bar(pts, uv, mat):
        x, y, z = pts[:, 0], pts[:, 1], pts[:, 2]
        if np.ptp(z) < 1e-4 and -2.436 < z[0] < -2.434 and y.min() > 2.03 and np.ptp(x) > 1.5:
            return [(pts - (0, 0, APART), uv)]
        return None

    print("  rear plate's top strip: %d faces parted from the sides" % m.reshape("hull", light_bar))
    glb.write(path, doc, P.repack(doc, bytes(m.blob)))
    print("wrote", path, os.path.getsize(path), "bytes")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    atlas = P.paint_atlas(args.work, args.font)
    atlas.save(ATLAS, optimize=True)
    print("wrote", ATLAS)
    P.splice(args.work, MODEL)
    mend(MODEL)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"),
                    os.path.relpath(ATLAS, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

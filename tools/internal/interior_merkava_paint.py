#!/usr/bin/env python3
"""Paint the Merkava interior atlas from interior_merkava.py's layout + AO bake, splice the meshes into the pack model,
close the outer model's gaps, derive the damaged / wrecked tiles.

    python3 tools/internal/interior_merkava_paint.py <work dir> [--font file.ttf]

Outer model (exterior paint, same UV sheet, so paint variants follow): plates round the rear door, which the door
leaves open below, above and beside (these are armour, hull_rear, like the door frame next to them); the missing back of
one-sided panels under the turret's rear basket and at the front skirt tips, and the armour backing that shows from
outside, which used to be interior white (both drawn only). Drawn-only plates standing inside the crew room (hidden
sides of the cheek blocks and the gun slot) are cut back to its front wall. The rear passengers' sockets follow their seats.
"""
import argparse
import json
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_paint as P  # noqa: E402

glb = P.glb
MODEL = os.path.join(P.PACK, "models/ground/merkava/merkava.glb")
ATLAS = os.path.join(P.PACK, "textures/ground/merkava/merkava_interior.png")
REAR_SOCKETS = ("socket_seat_rear_left", "socket_seat_rear_right", "socket_view_rear_left", "socket_view_rear_right")
REAR_X = 0.62                     # as in interior_merkava.py
# plain sheets of the hull texture (pixels of the 1024 sheet)
RECESS = (479, 246, 505, 278)     # shaded plate
SAND = (704, 904, 732, 930)


def worlds_of(doc):
    out = {}

    def walk(i, parent):
        node = doc["nodes"][i]
        t = np.eye(4)
        x, y, z, w = node.get("rotation", (0, 0, 0, 1))
        r = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                      [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                      [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])
        t[:3, :3] = r @ np.diag(node.get("scale", (1, 1, 1)))
        t[:3, 3] = node.get("translation", (0, 0, 0))
        m = parent @ t
        out[node["name"]] = (i, m)
        for c in node.get("children", []):
            walk(c, m)

    for root in doc["scenes"][doc.get("scene", 0)]["nodes"]:
        walk(root, np.eye(4))
    return out


def read(doc, blob, i):
    a = doc["accessors"][i]
    view = doc["bufferViews"][a["bufferView"]]
    dtype = {5126: "<f4", 5123: "<u2", 5125: "<u4", 5121: "u1"}[a["componentType"]]
    comps = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[a["type"]]
    off = view.get("byteOffset", 0) + a.get("byteOffset", 0)
    return np.frombuffer(bytes(blob), dtype=dtype, count=a["count"] * comps, offset=off).reshape(a["count"], comps).copy()


class Outer:
    """Triangles added to the outer meshes: world points, uvs, grouped by (node, material)."""

    def __init__(self, doc, blob):
        self.doc, self.blob = doc, blob
        self.worlds = worlds_of(doc)
        self.names = [m["name"] for m in doc["materials"]]
        self.new = {}
        self.cache = {}

    def triangles(self, node):
        """[(world points, uvs, material name)] of the source mesh."""
        if node not in self.cache:
            i, m = self.worlds[node]
            out = []
            for prim in self.doc["meshes"][self.doc["nodes"][i]["mesh"]]["primitives"]:
                pos = read(self.doc, self.blob, prim["attributes"]["POSITION"]).astype(float) @ m[:3, :3].T + m[:3, 3]
                uv = read(self.doc, self.blob, prim["attributes"]["TEXCOORD_0"]).astype(float)
                idx = read(self.doc, self.blob, prim["indices"]).ravel()
                mat = self.names[prim["material"]]
                out += [(pos[idx[k:k + 3]], uv[idx[k:k + 3]], mat) for k in range(0, len(idx), 3)]
            self.cache[node] = out
        return self.cache[node]

    def cut(self, node, pts, keep_from, add_accessor):
        """The source triangle pts is taken out; what of it lies ahead of keep_from (z) goes back in."""
        i, m = self.worlds[node]
        want = np.array(pts, float)
        for prim in self.doc["meshes"][self.doc["nodes"][i]["mesh"]]["primitives"]:
            pos = read(self.doc, self.blob, prim["attributes"]["POSITION"]).astype(float) @ m[:3, :3].T + m[:3, 3]
            uv = read(self.doc, self.blob, prim["attributes"]["TEXCOORD_0"]).astype(float)
            idx = read(self.doc, self.blob, prim["indices"]).reshape(-1, 3)
            same = np.array([np.abs(pos[t] - want).max() < 1e-4 for t in idx])
            if not same.any():
                continue
            for t in idx[same]:
                poly = list(zip(pos[t], uv[t]))
                kept = []
                for k, (a, ua) in enumerate(poly):
                    b, ub = poly[(k + 1) % 3]
                    da, db = a[2] - keep_from, b[2] - keep_from
                    if da >= 0:
                        kept.append((a, ua))
                    if (da >= 0) != (db >= 0):
                        f = da / (da - db)
                        kept.append((a + (b - a) * f, ua + (ub - ua) * f))
                for k in range(1, len(kept) - 1):
                    tri = [kept[0], kept[k], kept[k + 1]]
                    if np.linalg.norm(np.cross(tri[1][0] - tri[0][0], tri[2][0] - tri[0][0])) > 1e-6:
                        self.add(node, self.names[prim["material"]], [q[0] for q in tri], [q[1] for q in tri])
            left = idx[~same].ravel()
            wide = self.doc["accessors"][prim["indices"]]["componentType"] == 5125
            prim["indices"] = add_accessor(left.astype("<u4" if wide else "<u2"), 5125 if wide else 5123, "SCALAR", 34963)
            return True
        return False

    def add(self, node, material, pts, uvs):
        self.new.setdefault((node, material), []).append((np.array(pts, float), np.array(uvs, float)))

    def planar(self, node, material, quad, sheet):
        """A rectangle of plate mapped flat onto a plain patch of the hull sheet."""
        quad = np.array(quad, float)
        e1, e2 = quad[1] - quad[0], quad[3] - quad[0]
        w, h = np.linalg.norm(e2), np.linalg.norm(e1)
        x0, y0, x1, y1 = sheet
        k = min((x1 - x0) / max(w, h), (y1 - y0) / max(w, h))
        uv = np.array([(x0, y0 + h * k), (x0, y0), (x0 + w * k, y0), (x0 + w * k, y0 + h * k)]) / 1024
        for tri in ((0, 1, 2), (0, 2, 3)):
            self.add(node, material, quad[list(tri)], uv[list(tri)])

    def back_faces(self, node, pick):
        """The picked one-sided triangles get their missing other side, same paint. Drawn only: a second hit surface on
        the same plate would count its armour twice."""
        have = []
        for pts, uv, mat in self.triangles(node):
            have.append((frozenset(tuple(np.round(p, 3)) for p in pts), np.cross(pts[1] - pts[0], pts[2] - pts[0])))
        done = []
        for pts, uv, mat in self.triangles(node):
            n = np.cross(pts[1] - pts[0], pts[2] - pts[0])
            if np.linalg.norm(n) < 1e-6 or not mat.startswith("paint") or not pick(pts, n / np.linalg.norm(n)):
                continue
            key = frozenset(tuple(np.round(p, 3)) for p in pts)
            if key in done or any(k == key and np.dot(m, n) < 0 for k, m in have):
                continue
            done.append(key)
            self.add(node, "paint", pts[::-1], uv[::-1])
        return len(done)

    def backing(self, node, poly):
        """Armour backing seen from outside: painted like the face it backs."""
        poly = np.array(poly, float)
        n = sum(np.cross(poly[k], poly[(k + 1) % len(poly)]) for k in range(len(poly)))
        if np.linalg.norm(n) < 1e-7:
            return False
        n = n / np.linalg.norm(n)
        c = poly.mean(axis=0)
        best = None
        for pts, uv, mat in self.triangles(node):
            if not mat.startswith("paint"):
                continue
            m = np.cross(pts[1] - pts[0], pts[2] - pts[0])
            length = np.linalg.norm(m)
            if length < 1e-6 or np.dot(m / length, n) > -0.97:
                continue
            m = m / length
            gap = abs(np.dot(c - pts[0], m))
            if gap > 0.01:
                continue
            basis = np.column_stack([pts[1] - pts[0], pts[2] - pts[0], m])
            solve = np.linalg.inv(basis)
            s, t, _ = solve @ (c - pts[0])
            outside = max(0.0, -s, -t, s + t - 1)
            score = outside * 10 + gap
            if best is None or score < best[0]:
                best = (score, solve, pts, uv)
        for k in range(1, len(poly) - 1):
            tri = poly[[0, k, k + 1]]
            if best is None or best[0] > 1.5:
                x0, y0, x1, y1 = SAND
                uvs = np.array([((x0 + x1) / 2, (y0 + y1) / 2)] * 3) / 1024
            else:
                _, solve, pts, uv = best
                uvs = []
                for p in tri:
                    s, t, _ = solve @ (p - pts[0])
                    s, t = np.clip((s, t), 0, 1)
                    if s + t > 1:
                        s, t = s / (s + t), t / (s + t)
                    uvs.append(uv[0] + (uv[1] - uv[0]) * s + (uv[2] - uv[0]) * t)
            self.add(node, "paint", tri, uvs)
        return True

    def write(self, add_accessor):
        """The outer primitives of a node share one vertex buffer: the new vertices go on its end, once."""
        for node in sorted({n for n, _ in self.new}):
            i, m = self.worlds[node]
            inv = np.linalg.inv(m)
            mesh = self.doc["meshes"][self.doc["nodes"][i]["mesh"]]
            buffers = {}
            for material, tris in sorted((mat, t) for (n, mat), t in self.new.items() if n == node):
                index = self.names.index(material)
                prim = next((p for p in mesh["primitives"] if p.get("material") == index), None)
                if prim is None:
                    prim = {"material": index, "attributes": dict(mesh["primitives"][0]["attributes"])}
                    mesh["primitives"].append(prim)
                key = tuple(sorted(prim["attributes"].items()))
                if key not in buffers:
                    old = {k: read(self.doc, self.blob, v) for k, v in prim["attributes"].items()}
                    buffers[key] = {"old": key, "data": old, "new": []}
                buffers[key]["new"].append((prim, tris))
                print("  outer %-8s %-28s +%d tris" % (node, material, len(tris)))
            for key, entry in buffers.items():
                data = entry["data"]
                add = {"POSITION": [data["POSITION"]], "NORMAL": [data["NORMAL"]], "TEXCOORD_0": [data["TEXCOORD_0"]]}
                count = len(data["POSITION"])
                indices = []
                for prim, tris in entry["new"]:
                    world = np.concatenate([t[0] for t in tris])
                    nrm = np.repeat([np.cross(t[0][1] - t[0][0], t[0][2] - t[0][0]) for t in tris], 3, axis=0)
                    nrm = nrm / np.linalg.norm(nrm, axis=1, keepdims=True)
                    add["POSITION"].append(world @ inv[:3, :3].T + inv[:3, 3])
                    add["NORMAL"].append(nrm @ m[:3, :3])
                    add["TEXCOORD_0"].append(np.concatenate([t[1] for t in tris]))
                    old = read(self.doc, self.blob, prim["indices"]).ravel() if "indices" in prim else np.zeros(0)
                    indices.append((prim, np.concatenate([old, np.arange(count, count + len(world))]).astype(np.int64)))
                    count += len(world)
                joined = {k: np.concatenate(v).astype("<f4") for k, v in add.items()}
                new = {"POSITION": add_accessor(joined["POSITION"], 5126, "VEC3", 34962, True),
                       "NORMAL": add_accessor(joined["NORMAL"], 5126, "VEC3", 34962),
                       "TEXCOORD_0": add_accessor(joined["TEXCOORD_0"], 5126, "VEC2", 34962)}
                for prim in mesh["primitives"]:
                    if tuple(sorted(prim["attributes"].items())) == key:
                        prim["attributes"] = dict(new)
                for prim, idx in indices:
                    wide = idx.max() > 65535 or ("indices" in prim and self.doc["accessors"][prim["indices"]]["componentType"] == 5125)
                    prim["indices"] = add_accessor(idx.astype("<u4" if wide else "<u2"), 5125 if wide else 5123, "SCALAR", 34963)


def basket_underside(pts, n):
    """Chamfers under the turret's rear basket, wound only to be seen from above, and its rear plate's inner side."""
    z, x, y = pts[:, 2], np.abs(pts[:, 0]), pts[:, 1]
    chamfer = z.max() <= -2.57 and z.min() < -2.9 and y.max() < 1.94 and x.min() > 0.6 and n[1] > 0.5
    rear = z.max() < -3.0 and y.min() < 1.9 and y.max() > 2.2 and x.min() > 0.6 and x.max() < 0.9 and n[2] < -0.9
    return chamfer or rear


def skirt_tip(pts, n):
    return pts[:, 2].min() > 3.9 and np.abs(pts[:, 0]).min() > 1.65 and abs(n[0]) > 0.9 and pts[:, 1].min() > 0.7


def finish(work, path):
    doc, blob = glb.read(path)
    blob = bytearray(blob)
    with open(os.path.join(work, "outer.json")) as f:
        outer = json.load(f)
    add = Outer(doc, blob)

    def accessor(array, ctype, kind, target, bounds=False):
        while len(blob) % 4:
            blob.append(0)
        raw = array.tobytes()
        doc["bufferViews"].append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(raw), "target": target})
        blob.extend(raw)
        acc = {"bufferView": len(doc["bufferViews"]) - 1, "componentType": ctype, "count": len(array), "type": kind}
        if bounds:
            acc["min"] = [float(v) for v in array.min(axis=0)]
            acc["max"] = [float(v) for v in array.max(axis=0)]
        doc["accessors"].append(acc)
        return len(doc["accessors"]) - 1

    # backs first: they are matched against the source triangles
    print("  partitions cut back: %d of %d" % (sum(add.cut(c["node"], c["p"], c["keep_from"], accessor) for c in outer["cut"]),
                                             len(outer["cut"])))
    add.cache.clear()
    for node in doc["nodes"]:
        if node.get("name") in REAR_SOCKETS:
            x, y, z = node["translation"]
            node["translation"] = [REAR_X if x > 0 else -REAR_X, y, z]
    for quad in outer["door"]:
        add.planar("body", "paint_armor:hull_rear", quad, RECESS)
    print("  one-sided panels given a back: basket %d, skirt %d" % (add.back_faces("turret", basket_underside),
                                                                    add.back_faces("body", skirt_tip)))
    print("  backing repainted:", sum(add.backing(o["node"], o["p"]) for o in outer["backing"]))
    add.write(accessor)
    glb.write(path, doc, P.repack(doc, bytes(blob)))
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
    finish(args.work, MODEL)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"),
                    os.path.relpath(ATLAS, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

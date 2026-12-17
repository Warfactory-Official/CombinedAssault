#!/usr/bin/env python3
"""Paint the T-90 interior atlas from interior_t90.py's layout + AO bake, splice the meshes into the pack model, mend the
outer model, derive the damaged / wrecked tiles.

    python3 tools/internal/interior_t90_paint.py <work dir> [--font file.ttf]

Outer model. What stood inside the crew space (the belly ribs' middle stretch, the plate over the turret ring, the hull
roof's and turret underside's reach into the ring) moves to undrawn nodes, hit_inner_plates / hit_inner_turret: it stays
the armour it was, it is only no longer seen. Drawn additions go into
body_mend / turret_mend, which shots pass through (extras skip), in exterior paint so variants follow: the slot under the
turret ring's collar, the missing back of one-sided panels, and the armour backing that shows from outside (it used to be
painted interior white).
"""
import argparse
import json
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_merkava_paint as MP  # noqa: E402

P = MP.P
glb = P.glb
MODEL = os.path.join(P.PACK, "models/ground/t90/t90.glb")
ATLAS = os.path.join(P.PACK, "textures/ground/t90/t90_interior.png")
# a plain olive patch of the hull sheet (pixels of 1024), for backs with no face of their own to copy
MP.SAND = (10, 16, 28, 58)


def fender_lip(pts, n):
    """The folded edges along both fenders, one-sided from below."""
    x, y = np.abs(pts[:, 0]), pts[:, 1]
    return x.min() > 1.585 and y.min() > 0.92 and y.max() < 1.09 and np.ptp(pts[:, 2]) > 1.0


def other_backs(pts, n):
    """Small one-sided panels seen from behind and below: sponson ends, a few hull side faces turned inward."""
    x, y, z = pts[:, 0], pts[:, 1], pts[:, 2]
    ax = np.abs(x)
    if np.ptp(z) < 1e-3 and abs(z[0] + 1.26) < 0.01 and ax.min() > 1.03 and y.min() > 0.99:
        return True
    if np.ptp(ax) < 0.015 and 1.06 < ax.mean() < 1.09 and np.ptp(z) > 0.5 and n[0] * np.sign(x.mean()) < -0.9 and y.min() > 0.6:
        return True
    return np.ptp(ax) < 1e-3 and 1.585 < ax.mean() < 1.595 and np.ptp(z) > 0.5 and y.min() > 1.0


def turret_belly(pts, n):
    """The turret's underside plates outside its ring, one-sided: gaps in the sides show their backs from above."""
    r, y = np.hypot(pts[:, 0], pts[:, 2] - 0.317), pts[:, 1]
    return y.min() > 1.405 and y.max() < 1.415 and n[1] < -0.9 and r.min() > 1.06 and np.abs(pts[:, 0]).min() > 0.9


class Doc:
    def __init__(self, path):
        self.doc, blob = glb.read(path)
        self.blob = bytearray(blob)
        self.names = [m["name"] for m in self.doc["materials"]]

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

    def primitive(self, material, tris, inverse, rotation):
        """tris: [(world points 3x3, uv 3x2)] -> a primitive in the frame of a node with that world matrix."""
        world = np.concatenate([t[0] for t in tris])
        nrm = np.repeat([np.cross(t[0][1] - t[0][0], t[0][2] - t[0][0]) for t in tris], 3, axis=0)
        nrm = nrm / np.linalg.norm(nrm, axis=1, keepdims=True)
        uv = np.concatenate([t[1] for t in tris])
        idx = np.arange(len(world))
        wide = len(world) > 65535
        return {"material": material,
                "attributes": {"POSITION": self.accessor((world @ inverse[:3, :3].T + inverse[:3, 3]).astype("<f4"), 5126, "VEC3", 34962, True),
                               "NORMAL": self.accessor((nrm @ rotation).astype("<f4"), 5126, "VEC3", 34962),
                               "TEXCOORD_0": self.accessor(uv.astype("<f4"), 5126, "VEC2", 34962)},
                "indices": self.accessor(idx.astype("<u4" if wide else "<u2"), 5125 if wide else 5123, "SCALAR", 34963)}

    def child(self, parent, name, groups, extras):
        """A new mesh node under parent (same frame), groups: {material name: [(points, uv)]}."""
        i, m = MP.worlds_of(self.doc)[parent]
        inv = np.linalg.inv(m)
        prims = [self.primitive(self.names.index(mat), tris, inv, m[:3, :3]) for mat, tris in sorted(groups.items())]
        self.doc["meshes"].append({"name": name, "primitives": prims})
        self.doc["nodes"].append({"name": name, "mesh": len(self.doc["meshes"]) - 1, "extras": extras})
        self.doc["nodes"][i].setdefault("children", []).append(len(self.doc["nodes"]) - 1)
        print("  %-20s under %-6s %s" % (name, parent, {k: len(v) for k, v in sorted(groups.items())}))

    def take(self, node, splits):
        """Removes the listed triangles from node; their kept parts go back in. -> {material: hidden triangles}"""
        i, m = MP.worlds_of(self.doc)[node]
        add = MP.Outer(self.doc, self.blob)
        hidden, found = {}, set()
        for prim in self.doc["meshes"][self.doc["nodes"][i]["mesh"]]["primitives"]:
            pos = MP.read(self.doc, self.blob, prim["attributes"]["POSITION"]).astype(float) @ m[:3, :3].T + m[:3, 3]
            uv = MP.read(self.doc, self.blob, prim["attributes"]["TEXCOORD_0"]).astype(float)
            idx = MP.read(self.doc, self.blob, prim["indices"]).reshape(-1, 3)
            material = self.names[prim["material"]]
            left = []
            for t in idx:
                hit = next((k for k, s in enumerate(splits) if np.abs(pos[t] - np.array(s["p"])).max() < 1e-4), None)
                if hit is None:
                    left.append(t)
                    continue
                found.add(hit)
                a = pos[t]
                basis = np.column_stack([a[1] - a[0], a[2] - a[0]])
                solve = np.linalg.pinv(basis)

                def fan(poly):
                    pts = np.array(poly, float)
                    st = (pts - a[0]) @ solve.T
                    uvs = uv[t][0] + st[:, :1] * (uv[t][1] - uv[t][0]) + st[:, 1:] * (uv[t][2] - uv[t][0])
                    out = []
                    for k in range(1, len(pts) - 1):
                        tri = pts[[0, k, k + 1]]
                        if np.linalg.norm(np.cross(tri[1] - tri[0], tri[2] - tri[0])) > 1e-7:
                            out.append((tri, uvs[[0, k, k + 1]]))
                    return out

                for poly in splits[hit]["keep"]:
                    for tri, st in fan(poly):
                        add.add(node, material, tri, st)
                for poly in splits[hit]["hide"]:
                    hidden.setdefault(material, []).extend(fan(poly))
            if len(left) == len(idx):
                continue
            wide = self.doc["accessors"][prim["indices"]]["componentType"] == 5125
            kept = np.array(left, np.int64).reshape(-1)
            prim["indices"] = self.accessor(kept.astype("<u4" if wide else "<u2"), 5125 if wide else 5123, "SCALAR", 34963)
        # a primitive left with nothing goes
        mesh = self.doc["meshes"][self.doc["nodes"][i]["mesh"]]
        add.write(self.accessor)
        mesh["primitives"] = [p for p in mesh["primitives"] if self.doc["accessors"][p["indices"]]["count"]]
        assert len(found) == len(splits), "split: %d of %d triangles found" % (len(found), len(splits))
        return hidden


def skirt_uvs(source, quad):
    """The collar face above a skirt quad, mirrored down across its lower edge."""
    a, b = np.array(quad[0]), np.array(quad[1])
    for pts, uv, mat in source.triangles("body"):
        if not mat.startswith("paint"):
            continue
        low = [k for k in range(3) if abs(pts[k][1] - 1.31) < 0.006]
        high = [k for k in range(3) if abs(pts[k][1] - 1.46) < 0.006]
        if len(low) == 2 and len(high) == 1:
            ends = {tuple(np.round(pts[k][[0, 2]], 2)) for k in low}
            if ends == {tuple(np.round(a[[0, 2]], 2)), tuple(np.round(b[[0, 2]], 2))}:
                basis = np.column_stack([pts[1] - pts[0], pts[2] - pts[0]])
                solve = np.linalg.pinv(basis)
                out = []
                for p in quad:
                    q = np.array(p, float)
                    q[1] = 1.31 + abs(q[1] - 1.31)
                    s, t = solve @ (q - pts[0])
                    out.append(uv[0] + (uv[1] - uv[0]) * s + (uv[2] - uv[0]) * t)
                return np.array(out)
    x0, y0, x1, y1 = MP.SAND
    return np.array([((x0 + x1) / 2, (y0 + y1) / 2)] * 4) / 1024


def finish(work, path):
    d = Doc(path)
    with open(os.path.join(work, "outer.json")) as f:
        outer = json.load(f)
    source = MP.Outer(d.doc, d.blob)
    backs = MP.Outer(d.doc, d.blob)
    # drawn additions, all matched against the source triangles
    print("  backing repainted:", sum(backs.backing(o["node"], o["p"]) for o in outer["backing"]))
    print("  one-sided panels given a back: fender lips %d, others %d, turret underside %d"
          % (backs.back_faces("body", fender_lip), backs.back_faces("body", other_backs), backs.back_faces("turret", turret_belly)))
    for quad in outer["skirt"]:
        uv = skirt_uvs(source, quad)
        for tri in ((0, 1, 2), (0, 2, 3)):
            backs.add("body", "paint", np.array(quad)[list(tri)], uv[list(tri)])
    for node, name in (("body", "hit_inner_plates"), ("turret", "hit_inner_turret")):
        splits = [x for x in outer["split"] if x["node"] == node]
        if splits:
            d.child(node, name, d.take(node, splits), {"gemrenderHidden": True})
    for node, name in (("body", "body_mend"), ("turret", "turret_mend")):
        groups = {}
        for (n, material), tris in backs.new.items():
            if n == node:
                groups.setdefault(material, []).extend(tris)
        if groups:
            d.child(node, name, groups, {"combinedassault": {"skip": True}})
    glb.write(path, d.doc, P.repack(d.doc, bytes(d.blob)))
    print("wrote", path, os.path.getsize(path), "bytes")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--font", default="arialbd.ttf")
    parser.add_argument("--out", help="write the model and textures under this directory instead of the pack")
    args = parser.parse_args()
    model, sheet = MODEL, ATLAS
    if args.out:
        model, sheet = (os.path.join(os.path.abspath(args.out), os.path.relpath(f, P.PACK)) for f in (MODEL, ATLAS))
        for f in (model, sheet):
            os.makedirs(os.path.dirname(f), exist_ok=True)
    atlas = P.paint_atlas(args.work, args.font)
    atlas.save(sheet, optimize=True)
    print("wrote", sheet)
    P.splice(args.work, model)
    finish(args.work, model)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"), os.path.abspath(sheet)],
                   cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

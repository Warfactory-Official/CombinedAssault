#!/usr/bin/env python3
"""Cab doors for a staged MTB truck glTF: door elements of `bodyModel` -> one `door_<l|r>` part frame each.

    python3 tools/truck_doors.py <model.glb> [--elements-from <glb>] [--angle 65] [--span 0.6] [--dry]

Door = MTB elements (`_MTB_ELEMENT`) whose bbox lies inside `DOORS[stem].box` (|x|, y, z; side l = +x) minus elements whose
bbox centre lies in an `exclude` box. Elements are whole solids => no cut, no cap. Frame at the front-edge hinge (x = middle
of the front edge, y = door middle, z = front), vertical axis; mesh = world positions - hinge. Clip `door_<s>` keyed on the
frame (rest = closed, key 0), side l swings -angle about +y. `socket_dismount_door_<s>` outside the door.
Elements missing from the mesh (surgery dropped `_MTB_ELEMENT`) => `--elements-from` a glb of the same cab, matched by
world position + uv + normal (run before that glb is cut).
Order of runs on a shared cab: tanker (ref kamaz4310) before kamaz4310.
"""
import argparse
import math
import os
import sys

import numpy as np

import convert_pack as cp

# stem -> box (z0, z1, y0, y1, |x|0, |x|1), exclude [(z0, z1, y0, y1, |x|0, |x|1)] on element bbox centre, seat per side
DOORS = {
    "kamaz4310": dict(box=(2.39, 3.48, 1.2, 2.83, 1.1, 1.6), exclude=[(2.5, 2.85, 1.3, 1.6, 1.28, 1.36)]),
    "kamaz_tanker": dict(box=(2.39, 3.48, 1.2, 2.83, 1.1, 1.6), exclude=[(2.5, 2.85, 1.3, 1.6, 1.28, 1.36)]),
    "ural_4320": dict(box=(0.9, 2.0, 1.2, 2.04, 0.8, 1.6), exclude=[]),
    "toyota_hilux": dict(box=(-0.45, 1.17, 0.4, 2.0, 1.05, 1.4), exclude=[(-9, -0.3, -9, 9, 0, 9)]),
}
SIDES = {"l": (1.0, "driver"), "r": (-1.0, "passenger")}
COMPONENT = {5121: "u1", 5123: "<u2", 5125: "<u4", 5126: "<f4"}
WIDTH = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}
KEY = 3


def read(g, index):
    a = g.doc["accessors"][index]
    v = g.doc["bufferViews"][a["bufferView"]]
    n = WIDTH[a["type"]]
    off = v.get("byteOffset", 0) + a.get("byteOffset", 0)
    dt = np.dtype(COMPONENT[a["componentType"]])
    out = np.frombuffer(bytes(g.buffers[0]), dtype=dt, count=a["count"] * n, offset=off)
    return out.reshape(a["count"], n) if n > 1 else out


def append(g, data, kind, target, bounds=False):
    buf = g.buffers[0]
    while len(buf) % 4:
        buf.append(0)
    data = np.ascontiguousarray(data)
    views = g.doc["bufferViews"]
    views.append({"buffer": 0, "byteOffset": len(buf), "byteLength": data.nbytes, "target": target})
    buf += data.tobytes()
    comp = {"f": 5126, "u": 5125 if data.dtype.itemsize == 4 else 5123}[data.dtype.kind]
    acc = {"bufferView": len(views) - 1, "componentType": comp, "count": len(data), "type": kind}
    if bounds:
        acc["min"] = [float(x) for x in np.atleast_2d(data).min(0)]
        acc["max"] = [float(x) for x in np.atleast_2d(data).max(0)]
    g.doc["accessors"].append(acc)
    return len(g.doc["accessors"]) - 1


def body_mesh(g):
    i = next(i for i, n in enumerate(g.nodes) if n.get("name") == "bodyModel" and "mesh" in n)
    prim = g.doc["meshes"][g.nodes[i]["mesh"]]["primitives"]
    if len(prim) != 1:
        sys.exit("bodyModel: one primitive expected")
    return i, prim[0]


def vertex_data(g, prim):
    attr = prim["attributes"]
    return {k: read(g, a).astype(np.float64 if k != "_MTB_ELEMENT" else np.int64) for k, a in attr.items()}, \
        read(g, prim["indices"]).astype(np.int64).reshape(-1, 3)


def world_data(g, node, data):
    w = g.world(node)
    pos = (w[:3, :3] @ data["POSITION"].T).T + w[:3, 3]
    nrm = (w[:3, :3] @ data["NORMAL"].T).T
    return pos, nrm


def keys(pos, uv, nrm):
    return [tuple(r) for r in np.round(np.hstack([pos, uv, nrm]), 3)]


def elements_from(g_ref, pos, uv, nrm):
    i, prim = body_mesh(g_ref)
    d, _ = vertex_data(g_ref, prim)
    rp, rn = world_data(g_ref, i, d)
    table = {}
    for k, e in zip(keys(rp, d["TEXCOORD_0"], rn), d["_MTB_ELEMENT"]):
        table.setdefault(k, int(e))
    return np.array([table.get(k, -1) for k in keys(pos, uv, nrm)])


def inside(c, box):
    z0, z1, y0, y1, x0, x1 = box
    return x0 <= c[0] <= x1 and y0 <= c[1] <= y1 and z0 <= c[2] <= z1


def select(pos, el, side, cfg):
    z0, z1, y0, y1, x0, x1 = cfg["box"]
    chosen = []
    for e in np.unique(el[el >= 0]):
        p = pos[el == e] * np.array([side, 1, 1])
        lo, hi = p.min(0), p.max(0)
        if lo[0] >= x0 - 1e-3 and hi[0] <= x1 + 1e-3 and lo[1] >= y0 - 1e-3 and hi[1] <= y1 + 1e-3 \
                and lo[2] >= z0 - 1e-3 and hi[2] <= z1 + 1e-3 and not any(inside((lo + hi) / 2, b) for b in cfg["exclude"]):
            chosen.append(int(e))
    return chosen


def clip(g, node, door_id, side, angle, span, keys_n=12):
    t = np.linspace(0.0, span, keys_n)
    s = np.linspace(0.0, 1.0, keys_n)
    ease = s * s * (3 - 2 * s)
    half = -side * np.radians(angle) * ease / 2
    quat = np.stack([np.zeros_like(half), np.sin(half), np.zeros_like(half), np.cos(half)], 1).astype(np.float32)
    time = append(g, t.astype(np.float32), "SCALAR", None, bounds=True)
    value = append(g, quat, "VEC4", None)
    for index in (time, value):
        g.doc["bufferViews"][g.doc["accessors"][index]["bufferView"]].pop("target")
    anim = {"name": door_id, "samplers": [{"input": time, "interpolation": "LINEAR", "output": value}],
            "channels": [{"sampler": 0, "target": {"node": node, "path": "rotation"}}]}
    g.doc.setdefault("animations", []).append(anim)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("glb")
    ap.add_argument("--elements-from")
    ap.add_argument("--angle", type=float, default=65)
    ap.add_argument("--span", type=float, default=0.6)
    ap.add_argument("--dry", action="store_true")
    args = ap.parse_args()
    stem = os.path.splitext(os.path.basename(args.glb))[0]
    cfg = DOORS[stem]
    g = cp.Gltf(args.glb, lambda rl: sys.exit("external buffer"))
    root = next((i for i, n in enumerate(g.nodes) if n.get("extras", {}).get(cp.ROLE) == "body"), None)
    if root is None:
        sys.exit("no body node")
    if any(g.by_name(f"door_{s}") is not None for s in SIDES):
        sys.exit("doors already present")
    node, prim = body_mesh(g)
    data, tris = vertex_data(g, prim)
    pos, nrm = world_data(g, node, data)
    if "_MTB_ELEMENT" in data:
        el = data["_MTB_ELEMENT"]
    elif args.elements_from:
        el = elements_from(cp.Gltf(args.elements_from, lambda rl: sys.exit("external buffer")), pos, data["TEXCOORD_0"], nrm)
        print(f"elements by key: {int((el < 0).sum())} of {len(el)} vertices unmatched")
    else:
        sys.exit("no _MTB_ELEMENT; pass --elements-from")

    door_tris = {}
    for s, (side, seat) in SIDES.items():
        chosen = select(pos, el, side, cfg)
        door_tris[s] = np.isin(el[tris[:, 0]], chosen) & (el[tris[:, 0]] == el[tris[:, 1]]) & (el[tris[:, 0]] == el[tris[:, 2]])
        print(f"door_{s}: {len(chosen)} elements {sorted(chosen)}, {int(door_tris[s].sum())} triangles")
    if args.dry:
        return

    used = np.zeros(len(tris), bool)
    new_meshes = {}
    for s, (side, seat) in SIDES.items():
        mask = door_tris[s]
        used |= mask
        verts = np.unique(tris[mask])
        remap = np.full(len(pos), -1)
        remap[verts] = np.arange(len(verts))
        p = pos[verts]
        front = p[:, 2] >= p[:, 2].max() - 0.015
        xs = np.abs(p[front, 0])
        pivot = np.array([side * (xs.min() + xs.max()) / 2, (p[:, 1].min() + p[:, 1].max()) / 2, p[:, 2].max()])
        attrs = {"POSITION": append(g, (p - pivot).astype(np.float32), "VEC3", 34962, bounds=True),
                 "NORMAL": append(g, nrm[verts].astype(np.float32), "VEC3", 34962),
                 "TEXCOORD_0": append(g, data["TEXCOORD_0"][verts].astype(np.float32), "VEC2", 34962)}
        if "_MTB_ELEMENT" in data:
            attrs["_MTB_ELEMENT"] = append(g, el[verts].astype(np.float32), "SCALAR", 34962)
        idx = append(g, remap[tris[mask]].reshape(-1).astype(np.uint32), "SCALAR", 34963)
        mesh = {"name": f"door_{s}", "primitives": [{"attributes": attrs, "indices": idx, "mode": 4,
                                                      **({"material": prim["material"]} if "material" in prim else {})}]}
        g.doc["meshes"].append(mesh)
        frame = {"name": f"door_{s}", "translation": [float(v) for v in pivot], "mesh": len(g.doc["meshes"]) - 1}
        cp.set_role(frame, "part", f"door_{s}")
        index = g.add_node(frame, root)
        clip(g, index, f"door_{s}", side, args.angle, args.span)
        centre_z = (p[:, 2].min() + p[:, 2].max()) / 2
        sock = {"name": f"socket_dismount_door_{s}", "translation": [float(pivot[0] + side * 0.9), 0.05, float(centre_z)],
                "extras": {cp.HIDDEN: True}}
        cp.set_role(sock, "dismount", f"door_{s}")
        g.add_node(sock, root)
        print(f"door_{s}: pivot {np.round(pivot, 3).tolist()} {len(verts)} vertices")

    keep = ~used
    verts = np.unique(tris[keep])
    remap = np.full(len(pos), -1)
    remap[verts] = np.arange(len(verts))
    attr = {}
    for k, a in prim["attributes"].items():
        src = data[k][verts]
        kind = g.doc["accessors"][a]["type"]
        attr[k] = append(g, src.astype(np.float32 if k != "_MTB_ELEMENT" else np.float32), kind, 34962, bounds=(k == "POSITION"))
    narrow = len(verts) < 65536
    prim["attributes"] = attr
    prim["indices"] = append(g, remap[tris[keep]].reshape(-1).astype(np.uint16 if narrow else np.uint32), "SCALAR", 34963)
    g.compact()
    tmp = args.glb + ".tmp.glb"
    g.save(tmp, None)
    os.replace(tmp, args.glb)
    print(f"{args.glb}: {len(g.nodes)} nodes; body keeps {int(keep.sum())} of {len(tris)} triangles")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Bed benches of ural_4320 / kamaz4310 / toyota_hilux: inward-facing seats (glTF sockets + def parts + lang), headroom, zones.

    python3 tools/truck_seats.py

Idempotent: sockets, parts, lang rebuilt from CFG; geometry edits guarded by glTF `asset.extras`.
Seat frame: eye = bench top + 1.0 (AHF sit rig: eye - 1.336 = soles, eye + 0.276 = crown), x = side * X.
Side +x (`l`) faces -x: node yaw -90 (M113 troop benches).
"""
import json
import math
import os
import struct
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import convert_pack  # noqa: E402

PACK = "src/main/resources/combinedassault_packs/combinedassault/"
MODELS = PACK + "assets/combinedassault/models/ground/"
VEHICLES = PACK + "combinedassault/combinedassault/vehicles/"
LANG = PACK + "assets/combinedassault/lang/en_us.json"
H = math.sqrt(0.5)

CFG = {
    "ural_4320": dict(old=["rear_left", "rear_right", "bed_left", "bed_right"], zone=True, x=0.97, y=2.55,
                      zs=[-0.42, -0.98, -1.54, -2.10, -2.66, -3.22],
                      zone_box=([-0.45, 1.268, -3.1], [0.45, 1.268, -0.7])),
    "kamaz4310": dict(old=["rear_left"], zone=False, x=1.04, y=2.93,
                      zs=[0.28, -0.32, -0.92, -1.52, -2.12, -2.72, -3.32]),
    "toyota_hilux": dict(old=["bed_left", "bed_right", "bed_front_left", "bed_front_right", "bed_rear_left",
                              "bed_rear_right"], zone=True, x=0.98, y=2.13,
                         zs=[-0.89, -1.45, -2.01, -2.57, -3.13],
                         zone_box=([-0.45, 0.796, -3.1], [0.45, 0.796, -1.1])),
}
# measured render geometry (world = body frame)
ROOF = {"ural_4320": dict(node="trailerBows", dy=0.30, ymin=2.45, own=True),
        "kamaz4310": dict(node="bodyModel", dy=0.35, ymin=2.84, zmax=1.03, xmax=1.4)}
BENCH = dict(x0=0.67, x1=1.112, y0=0.796, y1=1.132, z0=-3.49, z1=-0.60, uv=(0.7509, 0.0118))


def ids(cfg):
    n = len(cfg["zs"])
    return [f"bed_{s}{i + 1}" for s in "lr" for i in range(n)]


def positions(cfg):
    out = {}
    for s, sign in (("l", 1), ("r", -1)):
        for i, z in enumerate(cfg["zs"]):
            out[f"bed_{s}{i + 1}"] = ([sign * cfg["x"], cfg["y"], z], [0, -sign * H, 0, H])
    return out


def accessor(g, data, comp, typ, target, mm=False):
    buf = g.buffers[0]
    while len(buf) % 4:
        buf.append(0)
    off = len(buf)
    buf += data.tobytes()
    views, acc = g.doc["bufferViews"], g.doc["accessors"]
    views.append({"buffer": 0, "byteOffset": off, "byteLength": len(data.tobytes()), "target": target})
    a = {"bufferView": len(views) - 1, "componentType": comp, "count": len(data), "type": typ}
    if mm:
        a["min"], a["max"] = [float(v) for v in data.min(0)], [float(v) for v in data.max(0)]
    acc.append(a)
    return len(acc) - 1


def read_acc(g, i, n, dt):
    a = g.doc["accessors"][i]
    v = g.doc["bufferViews"][a["bufferView"]]
    return np.frombuffer(bytes(g.buffers[0]), dt, a["count"] * n, v.get("byteOffset", 0) + a.get("byteOffset", 0))


def raise_roof(g, name, cfg):
    """World-y shift of tarp / bow vertices so a seated crown clears the roof."""
    mark = g.doc["asset"].setdefault("extras", {})
    if "bedRoofRaise" in mark:
        return
    ni = g.by_name(cfg["node"])
    w = g.world(ni)
    prim = g.doc["meshes"][g.nodes[ni]["mesh"]]["primitives"][0]
    pa = prim["attributes"]["POSITION"]
    a = g.doc["accessors"][pa]
    v = g.doc["bufferViews"][a["bufferView"]]
    off = v.get("byteOffset", 0) + a.get("byteOffset", 0)
    P = np.frombuffer(bytes(g.buffers[0]), "<f4", a["count"] * 3, off).reshape(-1, 3).astype(np.float64)
    W = (np.c_[P, np.ones(len(P))] @ w.T)[:, :3]
    sel = W[:, 1] > cfg["ymin"]
    if "zmax" in cfg:
        sel &= (W[:, 2] < cfg["zmax"]) & (np.abs(W[:, 0]) < cfg["xmax"])
    if cfg.get("own"):
        used = np.unique(read_acc(g, prim["indices"], 1, "<u2" if g.doc["accessors"][prim["indices"]]["componentType"] == 5123 else "<u4"))
        mine = np.zeros(len(P), bool)
        mine[used] = True
        for other in g.doc["meshes"]:
            for p in other["primitives"]:
                if p is prim or p["attributes"].get("POSITION") != pa:
                    continue
                ia = g.doc["accessors"][p["indices"]]
                dt = "<u2" if ia["componentType"] == 5123 else "<u4"
                mine[np.unique(read_acc(g, p["indices"], 1, dt))] = False
        sel &= mine
    local = np.linalg.inv(w[:3, :3]) @ np.array([0, cfg["dy"], 0])
    P[sel] += local
    g.buffers[0][off:off + a["count"] * 12] = P.astype("<f4").tobytes()
    a["min"], a["max"] = [float(x) for x in P.min(0)], [float(x) for x in P.max(0)]
    mark["bedRoofRaise"] = cfg["dy"]
    print(name, "roof verts raised", int(sel.sum()), "by", cfg["dy"])


def add_benches(g):
    mark = g.doc["asset"].setdefault("extras", {})
    if "benchModel" in mark:
        return
    b = BENCH
    pos, nor, uv, idx = [], [], [], []

    def quad(p, n):
        base = len(pos)
        pos.extend(p)
        nor.extend([n] * 4)
        uv.extend([b["uv"]] * 4)
        idx.extend([base, base + 1, base + 2, base, base + 2, base + 3])

    for s in (1, -1):
        x0, x1 = sorted((s * b["x0"], s * b["x1"]))
        y0, y1, z0, z1 = b["y0"], b["y1"], b["z0"], b["z1"]
        quad([(x0, y1, z0), (x0, y1, z1), (x1, y1, z1), (x1, y1, z0)], (0, 1, 0))
        ix, nx = (x0, -1) if s > 0 else (x1, 1)
        quad([(ix, y0, z0), (ix, y0, z1), (ix, y1, z1), (ix, y1, z0)][::s], (nx, 0, 0))
        quad([(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)], (0, 0, 1))
        quad([(x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)], (0, 0, -1))
    P = np.array(pos, "<f4")
    ind = np.array(idx, "<u4")
    # winding: make each triangle agree with its normal
    N = np.array(nor)
    for t in range(0, len(ind), 3):
        a, bb, c = P[ind[t:t + 3]]
        if np.cross(bb - a, c - a) @ N[ind[t]] < 0:
            ind[t + 1], ind[t + 2] = ind[t + 2], ind[t + 1]
    pa = accessor(g, P, 5126, "VEC3", 34962, mm=True)
    na = accessor(g, np.array(nor, "<f4"), 5126, "VEC3", 34962)
    ua = accessor(g, np.array(uv, "<f4"), 5126, "VEC2", 34962)
    ia = accessor(g, ind, 5125, "SCALAR", 34963)
    g.doc["meshes"].append({"name": "benchModel", "primitives": [
        {"attributes": {"POSITION": pa, "NORMAL": na, "TEXCOORD_0": ua}, "indices": ia, "material": 0}]})
    g.add_node({"name": "benchModel", "mesh": len(g.doc["meshes"]) - 1,
                "extras": {"combinedassault": {"skip": True}}}, g.by_name("body"))
    mark["benchModel"] = True
    print("hilux benches added")


def sockets(g, cfg):
    drop = [i for i, n in enumerate(g.nodes) if n.get("name", "").startswith("socket_seat_")
            and n["name"][len("socket_seat_"):] in cfg["old"] + ids(cfg)]
    if drop:
        g.remove_nodes(drop)
    body = g.by_name("body")
    for sid, (t, r) in positions(cfg).items():
        g.add_node({"name": "socket_seat_" + sid, "translation": t, "rotation": r,
                    "extras": {"combinedassaultRole": "seat", "combinedassaultInterface": sid,
                               "gemrenderHidden": True}}, body)


def defs(vid, cfg):
    path = VEHICLES + vid + ".json"
    d = json.load(open(path))
    parts = [p for p in d["parts"] if p["id"] not in cfg["old"] + ids(cfg)]
    at = max(i for i, p in enumerate(parts) if p["id"] in ("driver", "passenger")) + 1
    new = []
    for sid in ids(cfg):
        p = {"crew_roles": ["commander"], "id": sid, "is_seat": True, "name": f"part.combinedassault.{vid}.{sid}",
             "pose": "sit", "type": "combinedassault:generic"}
        if cfg["zone"]:
            p["blocked_by_zone"] = "bed"
        new.append(p)
    d["parts"] = parts[:at] + new + parts[at:]
    if cfg["zone"]:
        zone = next(z for z in d["mount_zones"] if z["id"] == "bed")
        zone["min"], zone["max"] = cfg["zone_box"]
    open(path, "w").write(json.dumps(d, indent=4) + "\n")


def lang(cfgs):
    d = json.load(open(LANG))
    for v, c in cfgs.items():
        for o in c["old"] + ids(c):
            d.pop(f"part.combinedassault.{v}.{o}", None)
    for v, c in cfgs.items():
        for sid in ids(c):
            d[f"part.combinedassault.{v}.{sid}"] = f"bed {'left' if '_l' in sid else 'right'} {sid[5:]}"
    open(LANG, "w").write(json.dumps(d, indent=2, ensure_ascii=False) + "\n")


def main():
    for vid, cfg in CFG.items():
        path = MODELS + f"{vid}/{vid}.glb"
        g = convert_pack.Gltf(path, None)
        if vid in ROOF:
            raise_roof(g, vid, ROOF[vid])
        if vid == "toyota_hilux":
            add_benches(g)
        sockets(g, cfg)
        g.save(path, None)
        defs(vid, cfg)
    lang(CFG)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Wheel frames for a staged MTB truck glTF: loose `*WheelModel` pieces -> one `part` frame per tyre, spin about local X.

    python3 tools/truck_wheels.py <model.glb> [--ids wheel_{k}_{s}]

Tyre = piece with a round yz footprint (|dy - dz| < 15 %, dx < 0.6 dy, dy >= 0.8 of the largest). Hub = tyre bbox centre.
Pieces (hubs, nuts, axle stubs) join the nearest hub on their side when their centre is within 1.25 radii of it in yz.
Axle k = hubs sorted front (+Z) to rear, side `l` = +X. Wheel frame sits under `body`, identity rotation, at the hub;
child `collider_<id>` = non-solid box round the tyre (suspension probe). Empty source groups are removed.
"""
import argparse
import re
import sys

import numpy as np

import convert_pack as cp

GROUP = re.compile(r"^(left|right|back|front)?\w*WheelModel(\.\d+)?$")
AXLE_TOL = 0.3


def piece_box(g, i, world):
    node = g.nodes[i]
    lo, hi = np.full(3, np.inf), np.full(3, -np.inf)
    for p in g.doc["meshes"][node["mesh"]]["primitives"]:
        a = g.doc["accessors"][p["attributes"]["POSITION"]]
        for x in (a["min"][0], a["max"][0]):
            for y in (a["min"][1], a["max"][1]):
                for z in (a["min"][2], a["max"][2]):
                    q = (world @ np.array([x, y, z, 1.0]))[:3]
                    lo, hi = np.minimum(lo, q), np.maximum(hi, q)
    return lo, hi


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("glb")
    ap.add_argument("--ids", default="wheel_{k}_{s}")
    ap.add_argument("--dry", action="store_true")
    args = ap.parse_args()
    g = cp.Gltf(args.glb, lambda rl: sys.exit("external buffer"))
    body = next((i for i, n in enumerate(g.nodes) if n.get("extras", {}).get(cp.ROLE) == "body"), None)
    if body is None:
        sys.exit("no body node")
    if g.by_name(args.ids.format(k=0, s="l")) is not None:
        sys.exit("wheel frames already present")

    pieces = {}
    for i, n in enumerate(g.nodes):
        if "mesh" not in n or n.get("extras", {}).get(cp.ROLE) or "steering" in n.get("name", "").lower():
            continue
        chain, j = [n.get("name", "")], i
        while j in g.parent:
            j = g.parent[j]
            chain.append(g.nodes[j].get("name", ""))
        if any(GROUP.match(c) for c in chain):
            pieces[i] = piece_box(g, i, g.world(i))
    if not pieces:
        sys.exit("no wheel pieces")
    biggest = max(hi[1] - lo[1] for lo, hi in pieces.values())
    tyres = {}
    for i, (lo, hi) in pieces.items():
        dx, dy, dz = hi - lo
        if dy >= 0.8 * biggest and abs(dy - dz) < 0.15 * max(dy, dz) and dx < 0.6 * dy:
            tyres[i] = (lo + hi) / 2, (lo, hi)
    hubs = [(c, box) for c, box in tyres.values()]
    zs = sorted({round(c[2], 3) for c, _ in hubs}, reverse=True)
    axles = []
    for z in zs:
        if not axles or axles[-1][0] - z > AXLE_TOL:
            axles.append([z])
        else:
            axles[-1].append(z)
    axle_of = lambda z: next(k for k, a in enumerate(axles) if min(a) - AXLE_TOL <= z <= max(a) + AXLE_TOL)
    wheels = {}
    for c, box in hubs:
        wid = args.ids.format(k=axle_of(c[2]), s="l" if c[0] > 0 else "r")
        if wid in wheels:
            sys.exit(f"{wid}: two tyres")
        wheels[wid] = {"hub": c, "box": box, "pieces": []}
    for i, (lo, hi) in pieces.items():
        c = (lo + hi) / 2
        best = min(wheels.items(), key=lambda kv: np.hypot(*(c[1:] - kv[1]["hub"][1:])) + (0 if (c[0] > 0) == (kv[1]["hub"][0] > 0) else 9))
        radius = (best[1]["box"][1][1] - best[1]["box"][0][1]) / 2
        if (c[0] > 0) == (best[1]["hub"][0] > 0) and np.hypot(*(c[1:] - best[1]["hub"][1:])) <= 1.25 * radius:
            best[1]["pieces"].append(i)
    for wid, w in sorted(wheels.items()):
        r = (w["box"][1][1] - w["box"][0][1]) / 2
        print(f"{wid}: hub {np.round(w['hub'], 3).tolist()} r {r:.3f} width {w['box'][1][0] - w['box'][0][0]:.3f} "
              f"{len(w['pieces'])} pieces")
    stray = [g.nodes[i].get("name") for i in pieces if not any(i in w["pieces"] for w in wheels.values())]
    print(f"left on the body: {stray}")
    if args.dry:
        return

    for wid, w in sorted(wheels.items()):
        hub = np.eye(4)
        hub[:3, 3] = w["hub"]
        inverse = np.linalg.inv(hub)
        frame = {"name": wid, "translation": [float(v) for v in w["hub"]]}
        cp.set_role(frame, "part", wid, system="wheel")
        f = g.add_node(frame, body)
        for i in w["pieces"]:
            world = g.world(i)
            old = g.parent[i]
            g.nodes[old]["children"].remove(i)
            g.nodes[old]["children"] or g.nodes[old].pop("children")
            t, q, s = cp.matrix_trs(inverse @ world)
            n = g.nodes[i]
            n.pop("matrix", None)
            n.update(translation=t, rotation=q, scale=s)
            g.nodes[f].setdefault("children", []).append(i)
            g.parent[i] = f
        lo, hi = (w["box"][0] - w["hub"]).tolist(), (w["box"][1] - w["hub"]).tolist()
        points, faces = cp.box(lo, hi)
        positions, indices = cp.triangulate(points, faces)
        mesh = g.add_mesh(f"collider_{wid}", positions, indices, [2] * 6)
        probe = {"name": f"collider_{wid}", "mesh": mesh, "extras": {cp.HIDDEN: True}}
        cp.set_role(probe, "collider", None, solid=False, name=wid)
        g.add_node(probe, f)

    while True:
        empty = [i for i, n in enumerate(g.nodes) if "mesh" not in n and not n.get("children")
                 and not n.get("extras", {}).get(cp.ROLE) and GROUP.match(n.get("name", ""))]
        if not empty:
            break
        g.remove_nodes(empty)
    g.save(args.glb, None)
    print(f"{args.glb}: {len(wheels)} wheels, {len(g.nodes)} nodes")


if __name__ == "__main__":
    main()

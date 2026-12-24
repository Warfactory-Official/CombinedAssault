"""Climb zones (`ladder` collider) of a vehicle GLB, read off its modelled rungs.
python3 tools/ladder_zones.py <in.glb> <out.glb> <node> x,y0,y1,z[,width] ...   one ladder per argument: middle of the rungs, height range"""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import glb  # noqa: E402

BELOW, ABOVE, DEPTH = 0.55, 0.30, 0.22                          # reach under the first rung, over the last, half depth


def main(source, target, name, *ladders):
    doc, blob = glb.read(source)
    boxes = []
    for spec in ladders:
        v = [float(q) for q in spec.split(",")]
        x, y0, y1, z = v[:4]
        w = (v[4] if len(v) > 4 else .5) / 2
        boxes.append([round(float(q), 3) for q in (x - max(w, DEPTH), y0 - BELOW, z - max(DEPTH, w), x + max(w, DEPTH), y1 + ABOVE, z + max(DEPTH, w))])
    nodes = doc["nodes"]
    at = next((i for i, n in enumerate(nodes) if n["name"] == "collider_ladder"), None)
    if at is None:
        at = len(nodes)
        nodes.append({"name": "collider_ladder"})
        root = next(i for i, n in enumerate(nodes) if n["name"] == name)
        assert not any(k in nodes[root] for k in ("matrix", "translation", "rotation", "scale")), name + " is moved"
        nodes[root].setdefault("children", []).append(at)
    nodes[at]["extras"] = {"gemrenderHidden": True, "combinedassaultRole": "collider", "combinedassault": {"ladder": True, "boxes": boxes}}
    glb.write(target, doc, bytes(blob))
    print(os.path.basename(target), boxes)


if __name__ == "__main__":
    main(*sys.argv[1:])

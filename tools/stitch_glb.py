#!/usr/bin/env python3
"""Hairline cracks of a finished model closed: open edges of one node take in the corners of its other open edges beside them.

    python3 tools/stitch_glb.py <in.glb> [<out.glb>] [--reach metres] [--skip node ...]

Triangles without such a corner stay bit-exact. Joints between nodes stay open.
"""
import argparse
import os
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [HERE, os.path.join(HERE, "internal")]
import glb  # noqa: E402
from interior_m1a2_paint import repack  # noqa: E402

WIDTH = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}
TYPES = {5121: "u1", 5123: "<u2", 5125: "<u4", 5126: "<f4"}
WELD = 1e-4
CLEAR = 0.002


def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-12)


def fetch(doc, blob, i):
    a = doc["accessors"][i]
    view, kind, w = doc["bufferViews"][a["bufferView"]], np.dtype(TYPES[a["componentType"]]), WIDTH[a["type"]]
    assert "extensions" not in view and "sparse" not in a, "packed model"
    step, at = view.get("byteStride", kind.itemsize * w), view.get("byteOffset", 0) + a.get("byteOffset", 0)
    return np.ndarray((a["count"], w), kind, bytes(blob), at, (step, kind.itemsize)).copy()


def store(doc, blob, like, data, bounds=False):
    while len(blob) % 4:
        blob.append(0)
    view = {"buffer": 0, "byteOffset": len(blob), "byteLength": data.nbytes}
    target = doc["bufferViews"][doc["accessors"][like]["bufferView"]].get("target")
    doc["bufferViews"].append({**view, "target": target} if target else view)
    blob.extend(data.tobytes())
    new = {k: v for k, v in doc["accessors"][like].items() if k not in ("byteOffset", "min", "max")}
    new.update(bufferView=len(doc["bufferViews"]) - 1, count=len(data))
    if bounds:
        new.update(min=data.min(0).astype(float).tolist(), max=data.max(0).astype(float).tolist())
    doc["accessors"].append(new)
    return len(doc["accessors"]) - 1


def cuts(T, reach):
    """{triangle: {side: [(share of the side, corner)]}}"""
    keys, ix = np.unique(np.round(T / WELD).astype(np.int64).reshape(-1, 3), axis=0, return_inverse=True)
    ix = ix.reshape(-1, 3)
    N = unit(np.cross(T[:, 1] - T[:, 0], T[:, 2] - T[:, 0]))
    tri, side = np.repeat(np.arange(len(T)), 3), np.tile(np.arange(3), len(T))
    a, b = ix[tri, side], ix[tri, (side + 1) % 3]
    _, group, count = np.unique(np.sort(np.stack([a, b], 1), 1), axis=0, return_inverse=True, return_counts=True)
    free = (count[group.reshape(-1)] == 1) & (a != b)
    tri, side, a, b = tri[free], side[free], a[free], b[free]
    if not len(tri):
        return {}
    # a corner once per triangle that has an open edge at it
    ends, by, at = np.concatenate([a, b]), np.concatenate([tri, tri]), np.concatenate([T[tri, side], T[tri, (side + 1) % 3]])
    A, D = T[tri, side], T[tri, (side + 1) % 3] - T[tri, side]
    size = np.linalg.norm(D, axis=1)
    out = {}
    for i in np.flatnonzero(size > 2 * CLEAR):
        s = (at - A[i]) @ D[i] / size[i] ** 2
        hit = np.flatnonzero((s * size[i] > CLEAR) & (s * size[i] < size[i] - CLEAR))
        hit = hit[(np.linalg.norm(A[i] + s[hit, None] * D[i] - at[hit], axis=1) <= reach) & (N[by[hit]] @ N[tri[i]] >= 0.8)]
        hit = hit[~np.isin(ends[hit], ix[tri[i]])]
        seen = {int(ends[j]): (float(s[j]), at[j]) for j in hit}
        if seen:
            out.setdefault(int(tri[i]), {})[int(side[i])] = sorted(seen.values(), key=lambda q: q[0])
    return out


def split(rows, at):
    """rows: {attribute: 3 corners}. -> outline's values, triangles into it"""
    out, first = {k: [] for k in rows}, []
    for k in range(3):
        first.append(len(out["POSITION"]))
        for name, v in rows.items():
            out[name].append(v[k])
        for s, p in at.get(k, ()):
            for name, v in rows.items():
                mix = v[k] * (1 - s) + v[(k + 1) % 3] * s
                out[name].append(p if name == "POSITION" else unit(mix) if name == "NORMAL" else mix)
    n = len(out["POSITION"])
    if len(at) == 1:
        apex = first[(next(iter(at)) + 2) % 3]
        faces = [(apex, j, (j + 1) % n) for j in range(n) if apex not in (j, (j + 1) % n)]
    else:
        for name, v in rows.items():
            out[name].append(unit(v.sum(0)) if name == "NORMAL" else v.mean(0))
        faces = [(n, j, (j + 1) % n) for j in range(n)]
    return {k: np.array(v, "<f4") for k, v in out.items()}, faces


def corners(doc, blob, prim):
    values = {k: fetch(doc, blob, i) for k, i in prim["attributes"].items()}
    faces = fetch(doc, blob, prim["indices"]) if "indices" in prim else np.arange(len(values["POSITION"]))
    return values, faces.reshape(-1, 3).astype(np.int64)


def rewrite(doc, blob, prim, values, faces):
    empty = not len(faces)
    used, faces = np.unique(faces, return_inverse=True) if not empty else (np.zeros(1, int), faces)
    prim["attributes"] = {k: store(doc, blob, i, values[k][used], k == "POSITION") for k, i in prim["attributes"].items()}
    if empty:
        return
    if "indices" in prim:
        prim["indices"] = store(doc, blob, prim["indices"], faces.astype("<u4").reshape(-1, 1))
        doc["accessors"][prim["indices"]]["componentType"] = 5125
    else:
        doc["bufferViews"].append({"buffer": 0, "byteOffset": len(blob), "byteLength": 4 * faces.size, "target": 34963})
        blob.extend(faces.astype("<u4").tobytes())
        doc["accessors"].append({"bufferView": len(doc["bufferViews"]) - 1, "componentType": 5125, "count": int(faces.size), "type": "SCALAR"})
        prim["indices"] = len(doc["accessors"]) - 1


def stitch(doc, blob, reach=0.006, skip=()):
    blob, total, left = bytearray(blob), 0, set()
    names = {n["mesh"]: n.get("name", "") for n in doc["nodes"] if "mesh" in n}
    for m, mesh in enumerate(doc["meshes"]):
        if names.get(m) in skip:
            continue
        prims = [corners(doc, blob, p) for p in mesh["primitives"]]
        found = cuts(np.concatenate([v["POSITION"][f] for v, f in prims]).astype(float), reach)
        base = 0
        for prim, (values, faces) in zip(mesh["primitives"], prims):
            mine = {t - base: at for t, at in found.items() if base <= t < base + len(faces)}
            base += len(faces)
            if not mine:
                continue
            assert all(v.dtype == np.dtype("<f4") for v in values.values()), "only float attributes"
            more, new, top = {k: [v] for k, v in values.items()}, [np.delete(faces, sorted(mine), 0)], len(values["POSITION"])
            for t, at in mine.items():
                rows, f = split({k: v[faces[t]] for k, v in values.items()}, at)
                for k in more:
                    more[k].append(rows[k])
                new.append(np.array(f) + top)
                top += len(rows["POSITION"])
                total += sum(map(len, at.values()))
            left.update(prim["attributes"].values())
            rewrite(doc, blob, prim, {k: np.concatenate(v) for k, v in more.items()}, np.concatenate(new))
    for mesh in doc["meshes"]:                  # vertex tables shared with a rewritten part: else kept whole
        for prim in mesh["primitives"]:
            if left & set(prim["attributes"].values()):
                rewrite(doc, blob, prim, *corners(doc, blob, prim))
    return repack(doc, bytes(blob)), total


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("model")
    parser.add_argument("out", nargs="?")
    parser.add_argument("--reach", type=float, default=0.006)
    parser.add_argument("--skip", nargs="*", default=())
    args = parser.parse_args()
    doc, blob = glb.read(args.model)
    blob, count = stitch(doc, blob, args.reach, args.skip)
    glb.write(args.out or args.model, doc, blob)
    print(f"{os.path.basename(args.model)}: {count} corners taken in")


if __name__ == "__main__":
    main()

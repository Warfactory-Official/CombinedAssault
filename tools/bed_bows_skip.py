#!/usr/bin/env python3
"""Tarp bows -> `skip` node (drawn, no hit surface). Trailer main hull also clipped to the side-wall top, bow collider dropped.

    python3 tools/bed_bows_skip.py

Idempotent: `bows` node present => exit."""
import os
import struct
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import convert_pack  # noqa: E402

ROOT = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/ground/"
GLB = ROOT + "ural_4320/ural_4320.glb"
MESH = "trailerModel"
WALL_TOP = 1.69  # collider frame (vehicle y 1.11 + node offset 0.578)
BOWS = "trailerBows"
BOW_TOP = 2.3  # mesh y; components reaching it = bows

g = convert_pack.Gltf(GLB, None)
doc, buf = g.doc, g.buffers[0]
if g.by_name(BOWS) is not None:
    sys.exit("already applied")


def read(i):
    a = doc["accessors"][i]
    v = doc["bufferViews"][a["bufferView"]]
    o = v.get("byteOffset", 0) + a.get("byteOffset", 0)
    n = {"VEC3": 3, "SCALAR": 1}[a["type"]]
    dt = {5126: "<f4", 5123: "<u2", 5125: "<u4"}[a["componentType"]]
    return np.frombuffer(bytes(buf), dt, a["count"] * n, o).reshape(-1, n)


def add_indices(idx):
    while len(buf) % 4:
        buf.append(0)
    off = len(buf)
    buf.extend(np.asarray(idx, "<u2").tobytes())
    doc["bufferViews"].append({"buffer": 0, "byteOffset": off, "byteLength": len(idx) * 2, "target": 34963})
    doc["accessors"].append({"bufferView": len(doc["bufferViews"]) - 1, "componentType": 5123, "count": len(idx),
                             "type": "SCALAR"})
    return len(doc["accessors"]) - 1


# --- bows
tn = g.by_name(MESH)
mesh = doc["meshes"][g.nodes[tn]["mesh"]]
prim = mesh["primitives"][0]
P = read(prim["attributes"]["POSITION"])
tri = read(prim["indices"]).ravel().astype(np.int64).reshape(-1, 3)
key = {}
vid = np.array([key.setdefault(tuple(np.round(p, 4)), len(key)) for p in P])
par = list(range(len(key)))


def find(x):
    while par[x] != x:
        par[x] = par[par[x]]
        x = par[x]
    return x


for a, b, c in tri:
    par[find(vid[a])] = find(vid[b])
    par[find(vid[b])] = find(vid[c])
root = np.array([find(vid[t[0]]) for t in tri])
top = {r for r in set(root) if P[tri[root == r].ravel(), 1].max() > BOW_TOP}
bow = np.isin(root, list(top))
print("bow components", len(top), "tris", int(bow.sum()), "of", len(tri))
assert len(top) == 5
keep_acc = add_indices(tri[~bow].ravel())
bow_acc = add_indices(tri[bow].ravel())
prim["indices"] = keep_acc
doc["meshes"].append({"name": BOWS, "primitives": [dict(prim, indices=bow_acc)]})
node = {k: v for k, v in g.nodes[tn].items() if k in ("translation", "rotation", "scale")}
node.update(name=BOWS, mesh=len(doc["meshes"]) - 1, extras={"combinedassault": {"skip": True}})
g.add_node(node, g.parent.get(tn))

# --- hull
mains = [i for i, n in enumerate(g.nodes) if n.get("extras", {}).get("combinedassault", {}).get("main")
         and n["name"].startswith("collider_trailerModel")]
assert len(mains) == 1
hn = g.nodes[mains[0]]
faces = []
for q in doc["meshes"][hn["mesh"]]["primitives"]:
    pv = read(q["attributes"]["POSITION"])
    ix = read(q["indices"]).ravel()
    t0 = pv[ix[:3]]
    n = np.cross(t0[1] - t0[0], t0[2] - t0[0])
    n /= np.linalg.norm(n)
    pts = pv[sorted(set(ix.tolist()))].astype(np.float64)
    faces.append((n, pts))


def order(pts, n):
    c = pts.mean(0)
    u = np.cross(n, [0, 1, 0] if abs(n[1]) < 0.9 else [1, 0, 0])
    u /= np.linalg.norm(u)
    w = np.cross(n, u)
    ang = np.arctan2((pts - c) @ w, (pts - c) @ u)
    return pts[np.argsort(ang)]


def clip(poly):
    out = []
    for i, a in enumerate(poly):
        b = poly[(i + 1) % len(poly)]
        ia, ib = a[1] <= WALL_TOP, b[1] <= WALL_TOP
        if ia:
            out.append(a)
        if ia != ib:
            out.append(a + (b - a) * (WALL_TOP - a[1]) / (b[1] - a[1]))
    return out


polys, cap = [], []
for n, pts in faces:
    poly = order(pts, n)
    if np.cross(poly[1] - poly[0], poly[2] - poly[0]) @ n < 0:
        poly = poly[::-1]
    c = clip(list(poly))
    cap += [p for p in c if abs(p[1] - WALL_TOP) < 1e-6]
    if len(c) >= 3:
        polys.append(np.array(c))
cap = np.unique(np.round(np.array(cap), 5), axis=0)
up = np.array([0, 1, 0.0])
ring = order(cap, up)
if np.cross(ring[1] - ring[0], ring[2] - ring[0]) @ up < 0:
    ring = ring[::-1]
polys.append(ring)

pos, idx, counts = [], [], []
for poly in polys:
    base = len(pos) // 3
    pos += [float(x) for x in poly.ravel()]
    for k in range(1, len(poly) - 1):
        idx += [base, base + k, base + k + 1]
    counts.append(len(poly) - 2)
hn["mesh"] = g.add_mesh(hn["name"], pos, idx, counts)
# bow collider
drop = [i for i, n in enumerate(g.nodes) if n.get("name") == "collider_trailerModel_3"]
assert len(drop) == 1
g.remove_nodes(drop)
g.save(GLB, None)
print("hull faces", len(polys), "top", WALL_TOP)

"""Main rotor blades cut into hinged sections, so a vehicle script can bend them:
<rotor>_arm_k (blade along +z) > <rotor>_blade_k (root hinge) > <rotor>_blade_k_1 > ... > _n.

    python tools/rotor_blades.py model.glb [--out other.glb] [--cuts 4]

Bind pose = the shape it came with. A section only ever bends down: its hinge lies on the blade's top, where the cut
stays shut; hinge at mid thickness => gap on top, seen through (back faces are culled)."""
import argparse
import math
import os
import re
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import glb  # noqa: E402

DTYPE = {5121: np.uint8, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
WIDTH = {"SCALAR": 1, "VEC2": 2, "VEC3": 3}
ROOT = 0.055  # hinge of a blade drawn in one piece with its hub, share of the radius


class Model:

    def __init__(self, path):
        self.doc, blob = glb.read(path)
        self.blob = bytearray(blob)
        self.nodes = self.doc["nodes"]
        self.index = {o.get("name"): i for i, o in enumerate(self.nodes)}

    def values(self, i):
        a = self.doc["accessors"][i]
        view, width = self.doc["bufferViews"][a["bufferView"]], WIDTH[a["type"]]
        assert "byteStride" not in view and "sparse" not in a
        start = view.get("byteOffset", 0) + a.get("byteOffset", 0)
        return np.frombuffer(bytes(self.blob), DTYPE[a["componentType"]], a["count"] * width, start).reshape(-1, width)

    def add(self, values, kind, target):
        self.blob += b"\0" * (-len(self.blob) % 4)
        self.doc["bufferViews"].append({"buffer": 0, "byteOffset": len(self.blob), "byteLength": values.nbytes, "target": target})
        self.blob += values.tobytes()
        code = next(k for k, v in DTYPE.items() if v == values.dtype)
        a = {"bufferView": len(self.doc["bufferViews"]) - 1, "componentType": code, "count": len(values), "type": kind}
        if kind == "VEC3":
            a.update(min=values.min(0).tolist(), max=values.max(0).tolist())
        self.doc["accessors"].append(a)
        return len(self.doc["accessors"]) - 1

    def corners(self, node):
        """[(primitive, triangles x 3 x (position, normal, uv))]"""
        out = []
        for prim in self.doc["meshes"][self.nodes[node]["mesh"]]["primitives"]:
            at = prim["attributes"]
            assert set(at) == {"POSITION", "NORMAL", "TEXCOORD_0"}, sorted(at)
            rows = np.hstack([self.values(at[k]) for k in ("POSITION", "NORMAL", "TEXCOORD_0")]).astype(np.float64)
            out.append((prim, rows[self.values(prim["indices"]).ravel()].reshape(-1, 3, 8)))
        return out

    def mesh(self, node, parts):
        prims = []
        for prim, tri in parts:
            if not len(tri):
                continue
            rows, order = np.unique(tri.reshape(-1, 8).astype(np.float32), axis=0, return_inverse=True)
            wide = np.uint16 if len(rows) < 65535 else np.uint32
            new = {k: v for k, v in prim.items() if k not in ("attributes", "indices")}
            new["attributes"] = {"POSITION": self.add(rows[:, :3], "VEC3", 34962), "NORMAL": self.add(rows[:, 3:6], "VEC3", 34962), "TEXCOORD_0": self.add(rows[:, 6:], "VEC2", 34962)}
            new["indices"] = self.add(order.ravel().astype(wide).reshape(-1, 1), "SCALAR", 34963)
            prims.append(new)
        assert prims, self.nodes[node]["name"]
        old = self.nodes[node].get("mesh")
        if old is None:
            self.nodes[node]["mesh"] = len(self.doc["meshes"])
            self.doc["meshes"].append({"primitives": prims})
        else:
            assert sum(o.get("mesh") == old for o in self.nodes) == 1, self.nodes[node]["name"]
            self.doc["meshes"][old]["primitives"] = prims

    def child(self, parent, name, **keys):
        assert name not in self.index, name
        self.index[name] = len(self.nodes)
        self.nodes.append({"name": name, **keys})
        self.nodes[parent].setdefault("children", []).append(self.index[name])
        return self.index[name]

    def write(self, path):
        """Data no longer used dropped."""
        doc = self.doc
        used = [a for mesh in doc["meshes"] for p in mesh["primitives"] for a in (*p["attributes"].values(), p["indices"])]
        used += [s[k] for clip in doc.get("animations", []) for s in clip["samplers"] for k in ("input", "output")]
        used = sorted(set(used))
        remap = {old: new for new, old in enumerate(used)}
        doc["accessors"] = [doc["accessors"][i] for i in used]
        views = sorted({a["bufferView"] for a in doc["accessors"]} | {i["bufferView"] for i in doc.get("images", []) if "bufferView" in i})
        place, blob = {old: new for new, old in enumerate(views)}, bytearray()
        for old in views:
            view = doc["bufferViews"][old]
            start = view.get("byteOffset", 0)
            blob += b"\0" * (-len(blob) % 4)
            data = self.blob[start:start + view["byteLength"]]
            view["byteOffset"] = len(blob)
            blob += data
        doc["bufferViews"] = [doc["bufferViews"][i] for i in views]
        for a in doc["accessors"] + [i for i in doc.get("images", []) if "bufferView" in i]:
            a["bufferView"] = place[a["bufferView"]]
        for mesh in doc["meshes"]:
            for p in mesh["primitives"]:
                p["attributes"] = {k: remap[v] for k, v in p["attributes"].items()}
                p["indices"] = remap[p["indices"]]
        for clip in doc.get("animations", []):
            for s in clip["samplers"]:
                s["input"], s["output"] = remap[s["input"]], remap[s["output"]]
        glb.write(path, doc, bytes(blob))


def shells(tri):
    """Label per triangle: pieces joined by position."""
    _, at = np.unique(np.round(tri[:, :, :3].reshape(-1, 3), 4), axis=0, return_inverse=True)
    at = at.reshape(-1, 3)
    label = np.arange(at.max() + 1)
    while True:
        low = label[at].min(1)
        new = label.copy()
        np.minimum.at(new, at.ravel(), np.repeat(low, 3))
        if (new == label).all():
            return low
        label = new


def cut(tri, z):
    """(inboard, outboard) of the plane at z along the blade."""
    side = [[], []]
    for t in tri:
        d = t[:, 2] - z
        if (np.abs(d) < 1e-6).all():
            side[0].append(t)
            continue
        for s, keep in ((0, d <= 1e-6), (1, d >= -1e-6)):
            if keep.all():
                side[s].append(t)
                continue
            if not (d < -1e-6).any() or not (d > 1e-6).any():
                continue
            ring = []
            for i in range(3):
                j = (i + 1) % 3
                if keep[i]:
                    ring.append(t[i])
                if d[i] * d[j] < 0 and min(abs(d[i]), abs(d[j])) > 1e-6:
                    a, b = (i, j) if d[i] < 0 else (j, i)  # same way round from both sides => same point
                    p = t[a] + (t[b] - t[a]) * (-d[a] / (d[b] - d[a]))
                    p[3:6] /= np.linalg.norm(p[3:6])
                    p[2] = z
                    ring.append(p)
            for i in range(1, len(ring) - 1):
                side[s].append(np.array([ring[0], ring[i], ring[i + 1]]))
    return tuple(np.array(s).reshape(-1, 3, 8) for s in side)


def turned(tri, angle):
    """Heading `angle` brought to +z."""
    c, s = math.cos(angle), math.sin(angle)
    r = np.array([(c, 0, -s), (0, 1, 0), (s, 0, c)])
    out = tri.copy()
    out[..., :3], out[..., 3:6] = tri[..., :3] @ r.T, tri[..., 3:6] @ r.T
    return out


def sections(m, node, parts, cuts):
    """`node`: root hinge with +z along the blade; `parts` in its frame."""
    reach = max(t[..., 2].max() for _, t in parts)
    inner = max(min(t[..., 2].min() for _, t in parts), 0.0)
    at, base, name = np.zeros(3), node, m.nodes[node]["name"]
    for k in range(1, cuts + 1):
        z = inner + (reach - inner) * k / (cuts + 1)
        halves = [(prim, *cut(t, z)) for prim, t in parts]
        rim = np.concatenate([t[np.abs(t[..., 2] - z) < 1e-5] for _, _, t in halves])
        hinge = np.array([0.0, rim[:, 1].max(), z])
        m.mesh(node, [(prim, moved(t, at)) for prim, t, _ in halves])
        node = m.child(node, "%s_%d" % (name, k), translation=[float(v) for v in hinge - at])
        parts, at = [(prim, t) for prim, _, t in halves], hinge
    m.mesh(node, [(prim, moved(t, at)) for prim, t in parts])
    return base


def moved(tri, by):
    out = tri.copy()
    out[..., :3] -= by
    return out


def lift_off(m, rotor):
    """Blades drawn in the rotor's own mesh => arm and blade nodes."""
    parts, name = m.corners(rotor), m.nodes[rotor]["name"]
    whole = np.concatenate([t for _, t in parts])
    reach = np.hypot(whole[..., 0], whole[..., 2]).max()
    stay, blades = [], {}
    for prim, tri in parts:
        label = shells(tri)
        hub = np.ones(len(tri), bool)
        for k in np.unique(label):
            own = label == k
            t = tri[own]
            far = np.hypot(t[..., 0], t[..., 2])
            if far.max() < 0.55 * reach:
                continue
            hub &= ~own
            if far.max() > 0.9 * reach:
                p = t.reshape(-1, 8)[:, [0, 2]]
                p = p[np.hypot(*p.T) > 0.3 * reach]
                heading = np.arctan2(*p.mean(0))
                blades[float(heading)] = []
        stay.append((prim, tri[hub]))
        for k in np.unique(label[~hub]):
            t = tri[label == k]
            x, z = t.reshape(-1, 8)[:, [0, 2]].mean(0)
            near = min(blades, key=lambda a: -math.cos(a - math.atan2(x, z)))
            blades[near].append((prim, t))
    out = []
    for k, heading in enumerate(sorted(blades, key=lambda a: a % (2 * math.pi))):
        by = {}
        for prim, t in blades[heading]:
            by.setdefault(id(prim), (prim, []))[1].append(turned(t, heading))
        own = [(prim, np.concatenate(t)) for prim, t in by.values()]
        root = min(t[..., 2].min() for _, t in own)
        if root < ROOT * reach:
            root = ROOT * reach
            halves = [(prim, *cut(t, root)) for prim, t in own]
            stay += [(prim, turned(t, -heading)) for prim, t, _ in halves]
            own = [(prim, t) for prim, _, t in halves]
        rim = np.concatenate([t[t[..., 2] < root + 0.02] for _, t in own])
        hinge = np.array([0.0, rim[:, 1].max(), root])
        c, s = math.cos(heading), math.sin(heading)
        arm = m.child(rotor, "%s_arm_%d" % (name, k), translation=[float(s * root), float(hinge[1]), float(c * root)], rotation=[0.0, math.sin(heading / 2), 0.0, math.cos(heading / 2)])
        blade = m.child(arm, "%s_blade_%d" % (name, k))
        out.append((blade, [(prim, moved(t, hinge)) for prim, t in own]))
    joined = {}
    for prim, t in stay:
        joined.setdefault(id(prim), (prim, []))[1].append(t)
    m.mesh(rotor, [(prim, np.concatenate(t)) for prim, t in joined.values()])
    return out


def split(path, out=None, cuts=4):
    m = Model(path)
    rotors = [i for i, o in enumerate(m.nodes) if o.get("extras", {}).get("combinedassault", {}).get("system") == "rotor"]
    assert rotors, path + ": no rotor"
    for rotor in rotors:
        name = m.nodes[rotor]["name"]
        assert name + "_blade_0_1" not in m.index, path + ": already cut"
        own = [i for n, i in m.index.items() if re.fullmatch(re.escape(name) + r"_blade_\d+", n or "")]
        blades = [(i, m.corners(i)) for i in own] if own else lift_off(m, rotor)
        for node, parts in blades:
            sections(m, node, parts, cuts)
        print("  %s: %d blades in %d sections" % (name, len(blades), cuts + 1))
    assert len(m.nodes) <= 256, len(m.nodes)
    m.write(out or path)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("model")
    parser.add_argument("--out")
    parser.add_argument("--cuts", type=int, default=4)
    args = parser.parse_args()
    split(args.model, args.out, args.cuts)

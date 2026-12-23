#!/usr/bin/env python3
"""Screen slot quads (and panel boxes) of the default pack's crew stations -> glb + `screens` binding.

    python3 tools/internal/gauges/place.py [vehicle..]

Re-runnable: a slot already in the glb is rewritten in place. SLOTS: vehicle -> [(slot, node carrying it, centre, normal toward the
rider, width, height, layout, kind, max_fps)], metres, model frame at rest. First run keeps the glb under build/gauges/orig.
"""
import json
import os
import shutil
import struct
import sys

import numpy as np

_HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(_HERE, "..", ".."))
sys.path.insert(0, os.path.join(_HERE, "..", "mbt"))
import jsonedit  # noqa: E402
from glb import acc, load, world  # noqa: E402
from slots import BOXES, KEEP, MOVES, RESLOT, SLOTS, VIEWS  # noqa: E402

ROOT = os.path.join(_HERE, "..", "..", "..")
PACK = os.path.join(ROOT, "src/main/resources/combinedassault_packs/combinedassault")
LIFT = 0.002
OUT = os.environ.get("GAUGES_GLB")                       # glbs written here, pack untouched


def frame(n):
    n = np.asarray(n, float) / np.linalg.norm(n)
    r = np.cross([0, 1, 0], n) if abs(n[1]) < 0.999 else np.array([-1.0, 0, 0])
    r /= np.linalg.norm(r)
    return r, np.cross(n, r), n


class Glb:
    def __init__(self, path):
        self.path = path
        js, b = load(path)
        self.js, self.bin = js, bytearray(b[:js["buffers"][0]["byteLength"]])

    def node(self, name):
        return next((i for i, n in enumerate(self.js["nodes"]) if n.get("name") == name), None)

    def accessor(self, arr, typ, comp, target, bounds=False):
        while len(self.bin) % 4:
            self.bin.append(0)
        self.js["bufferViews"].append({"buffer": 0, "byteOffset": len(self.bin), "byteLength": arr.nbytes, "target": target})
        self.bin += arr.tobytes()
        a = {"bufferView": len(self.js["bufferViews"]) - 1, "componentType": comp, "count": len(arr), "type": typ}
        if bounds:
            a["min"], a["max"] = arr.min(0).tolist(), arr.max(0).tolist()
        self.js["accessors"].append(a)
        return len(self.js["accessors"]) - 1

    def rewrite(self, i, arr, bounds=False):
        a = self.js["accessors"][i]
        if a["count"] != len(arr):
            return False
        o = self.js["bufferViews"][a["bufferView"]].get("byteOffset", 0) + a.get("byteOffset", 0)
        self.bin[o:o + arr.nbytes] = arr.tobytes()
        if bounds:
            a["min"], a["max"] = arr.min(0).tolist(), arr.max(0).tolist()
        return True

    def mesh(self, name, parent, pos, nor, uv, tri, material):
        """World-space triangles as node `name` under `parent`."""
        i = self.node(name)
        inv = np.linalg.inv(world(self.js)[parent])
        pos = (inv[:3, :3] @ np.asarray(pos, float).T).T + inv[:3, 3]
        nor = (inv[:3, :3] @ np.asarray(nor, float).T).T
        nor /= np.linalg.norm(nor, axis=1)[:, None]
        pos, nor, uv, tri = pos.astype(np.float32), nor.astype(np.float32), np.asarray(uv, np.float32), np.asarray(tri, np.uint16).ravel()
        if i is not None:
            p = self.js["meshes"][self.js["nodes"][i]["mesh"]]["primitives"][0]
            holder = next((k for k, n in enumerate(self.js["nodes"]) if i in n.get("children", [])), None)
            if holder == parent and all((self.rewrite(p["attributes"]["POSITION"], pos, True), self.rewrite(p["attributes"]["NORMAL"], nor),
                                         self.rewrite(p["attributes"]["TEXCOORD_0"], uv), self.rewrite(p["indices"], tri))):
                for k in ("translation", "rotation", "scale", "matrix"):
                    self.js["nodes"][i].pop(k, None)
                p["material"] = material
                return
            if holder is not None:
                self.js["nodes"][holder]["children"].remove(i)
        prim = {"attributes": {"POSITION": self.accessor(pos, "VEC3", 5126, 34962, True), "NORMAL": self.accessor(nor, "VEC3", 5126, 34962),
                               "TEXCOORD_0": self.accessor(uv, "VEC2", 5126, 34962)}, "indices": self.accessor(tri, "SCALAR", 5123, 34963), "material": material}
        self.js["meshes"].append({"name": name, "primitives": [prim]})
        if i is None:
            self.js["nodes"].append({"name": name})
            i = len(self.js["nodes"]) - 1
        self.js["nodes"][i] = {"name": name, "mesh": len(self.js["meshes"]) - 1}
        self.js["nodes"][parent].setdefault("children", []).append(i)

    def move(self, node, low, high, by):
        i = self.node(node)
        w = world(self.js)[i]
        by = np.linalg.inv(w[:3, :3]) @ np.asarray(by, float)
        for p in self.js["meshes"][self.js["nodes"][i]["mesh"]]["primitives"]:
            at = p["attributes"]["POSITION"]
            v = acc(self.js, self.bin, at).astype(np.float32)
            tri = acc(self.js, self.bin, p["indices"]).astype(int).reshape(-1, 3)
            _, weld = np.unique(v.round(4), axis=0, return_inverse=True)
            tag = np.arange(weld.max() + 1)
            t = weld.ravel()[tri]
            while True:
                least = tag[t].min(1)
                new = tag.copy()
                np.minimum.at(new, t.ravel(), np.repeat(least, 3))
                if (new == tag).all():
                    break
                tag = new
            tag = tag[weld.ravel()]
            q = (w[:3, :3] @ v.T).T + w[:3, 3]
            out = np.unique(tag[((q < low) | (q > high)).any(1)])
            hit = ~np.isin(tag, out)
            v[hit] += by.astype(np.float32)
            assert self.rewrite(at, v, True)
            print(node, "moved", int(hit.sum()), "vertices")

    def slot_material(self, name):
        for i, m in enumerate(self.js["materials"]):
            if (m.get("extras") or {}).get("textureSlot") == name:
                return i
        self.js["materials"].append({"name": name, "doubleSided": True, "pbrMetallicRoughness": {
            "baseColorFactor": [0.8, 0.8, 0.8, 1], "metallicFactor": 0, "roughnessFactor": 0.5}, "extras": {"textureSlot": name}})
        return len(self.js["materials"]) - 1

    def quad(self, slot, parent, c, n, w, h):
        r, u, n = frame(n)
        c = np.asarray(c, float) + n * LIFT
        pos = [c - r * w / 2 - u * h / 2, c + r * w / 2 - u * h / 2, c + r * w / 2 + u * h / 2, c - r * w / 2 + u * h / 2]
        self.mesh("screen_" + slot, parent, pos, [n] * 4, [[0, 1], [1, 1], [1, 0], [0, 0]], [0, 1, 2, 0, 2, 3], self.slot_material("screen_" + slot))

    def save(self):
        while len(self.bin) % 4:
            self.bin.append(0)
        self.js["buffers"][0]["byteLength"] = len(self.bin)
        j = json.dumps(self.js, separators=(",", ":")).encode()
        j += b" " * (-len(j) % 4)
        data = struct.pack("<III", 0x46546C67, 2, 28 + len(j) + len(self.bin)) + struct.pack("<II", len(j), 0x4E4F534A) + j \
            + struct.pack("<II", len(self.bin), 0x004E4942) + bytes(self.bin)
        with open(self.path, "wb") as f:
            f.write(data)


def box_mesh(boxes):
    """[(corners bottom 4, corners top 4, (u, v) of a flat texel)] -> pos, nor, uv, tri; faces outward, own vertices."""
    pos, nor, uv, tri = [], [], [], []
    for low, high, t in boxes:
        v = np.array(list(low) + list(high), float)
        mid = v.mean(0)
        for f in ((0, 1, 2, 3), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)):
            q = v[list(f)]
            n = np.cross(q[1] - q[0], q[2] - q[0])
            n = n / np.linalg.norm(n)
            if n @ (q.mean(0) - mid) < 0:
                q, n = q[::-1], -n
            b = len(pos)
            pos += list(q)
            nor += [n] * 4
            uv += [t] * 4
            tri += [b, b + 1, b + 2, b, b + 2, b + 3]
    return pos, nor, uv, tri


def main(names):
    for v in names:
        path = os.path.join(PACK, "combinedassault/combinedassault/vehicles", v + ".json")
        with open(path, encoding="utf-8") as f:
            src = f.read()
        doc = json.loads(src)
        model = os.path.join(PACK, "assets/combinedassault", doc["model"].split(":")[1])
        keep = os.path.join(ROOT, "build/gauges/orig", v + ".glb")
        if not os.path.exists(keep):
            os.makedirs(os.path.dirname(keep), exist_ok=True)
            shutil.copy2(model, keep)
        g = Glb(model)
        if OUT:
            g.path = os.path.join(OUT, v + ".glb")
        if v in RESLOT:
            for m in g.js["materials"]:
                name = m.get("name", "").split(".")[0]
                if name.startswith("screen_"):
                    m.setdefault("extras", {})["textureSlot"] = name
        for name, node, material, boxes in BOXES.get(v, ()):
            parent = g.node(node)
            g.mesh(name, parent, *box_mesh(boxes), next(i for i, m in enumerate(g.js["materials"]) if m.get("name") == material))
        for move in MOVES.get(v, ()):
            g.move(*move)
        for seat, eye in VIEWS.get(v, ()):
            if g.node("socket_view_" + seat) is None:
                seat_node = g.node("socket_seat_" + seat)
                g.js["nodes"].append({"name": "socket_view_" + seat, "translation": list(eye), "extras": {
                    "combinedassaultRole": "view", "combinedassaultInterface": seat, "gemrenderHidden": True}})
                next(n for n in g.js["nodes"] if seat_node in n.get("children", []))["children"].append(len(g.js["nodes"]) - 1)
        screens = dict(doc.get("screens") or {})
        for slot, node, c, n, w, h, layout, kind, fps in SLOTS.get(v, ()):
            g.quad(slot, g.node(node), c, n, w, h)
            screens[slot] = {"layout": "combinedassault:" + layout, "kind": kind, "max_fps": fps}
        g.save()
        if OUT:
            print(v, "->", g.path)
            continue
        out = jsonedit.put(src, ["screens"], screens) if screens != doc.get("screens") else src
        assert {k: x for k, x in json.loads(out).items() if k != "screens"} == {k: x for k, x in doc.items() if k != "screens"}, v
        with open(path, "w", encoding="utf-8", newline="") as f:
            f.write(out)
        print(v, [s[0] for s in SLOTS.get(v, ())], os.path.getsize(model))


if __name__ == "__main__":
    main(sys.argv[1:] or [v for v in {**SLOTS, **BOXES, **dict.fromkeys(RESLOT)} if v not in KEEP])

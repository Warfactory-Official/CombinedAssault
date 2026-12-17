#!/usr/bin/env python3
"""Paints the MIM-104's sheet from model_mim104.py's work dir and writes its model: rig, sockets, colliders and all.

    python tools/internal/model_mim104_paint.py <work dir> [--out <dir>]

The paint field (woodland CARC, dust, tread plate) is the tractor's, model_hemtt_paint.py; the painter itself the
riverine's. Nothing is spliced: node names, roles and interfaces the vehicle json, the controller and the script rely
on are all written here.
"""
import argparse
import json
import math
import os
import subprocess
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [HERE, os.path.dirname(HERE)]
import glb  # noqa: E402
import model_hemtt_paint as H  # noqa: E402
import model_riverine_paint as R  # noqa: E402

MODEL = os.path.join(H.PACK, "models/ground/mim104/mim104.glb")
TEXTURES = os.path.join(H.PACK, "textures/ground/mim104")
SHEET = "mim104_patriot_basecolor_512.png"      # the pack's existing name, whatever the size
NAME = "MIM104_Patriot"
# no black under the stencils: (x, y, z, radius)
H.CLEAR = ((1.21, 1.66, -3.8, 0.42), (-1.21, 1.66, -3.8, 0.42), (0.0, 1.1, -9.0, 0.60), (1.21, 1.9, 0.4, 0.40), (-1.21, 1.9, 0.4, 0.40),
           (0.98, 2.9, -5.4, 0.45), (0.98, 3.9, -5.4, 0.45), (-0.98, 2.9, -5.4, 0.45), (-0.98, 3.9, -5.4, 0.45))

# a leg's part in vehicles/mim104.json by the outrigger it stands under; the pad's height at bind, its probe box
LEG_PARTS = {"FL": "landing_leg_l", "FR": "landing_leg_r", "RL": "landing_leg_rl", "RR": "landing_leg_rr"}
LEG_BIND = 1.0
ROUND = 3.5
WHEEL_PARTS = {"04_WHEEL_00_L": "wheel_0_l", "04_WHEEL_00_R": "wheel_0_r", "04_WHEEL_01_L": "wheel_1_l", "04_WHEEL_01_R": "wheel_1_r"}
PALLET = {"CHASSIS": "paint", "GENERATOR": "paint", "CABINETS": "paint", "TAIL": "paint", "PLATFORM": "paint", "CRADLE": "paint", "CANISTERS": "paint"}


def quat(r):
    """(x, y, z, w) of a rotation matrix, half turns included."""
    k = np.array([[r[0, 0] - r[1, 1] - r[2, 2], r[1, 0] + r[0, 1], r[2, 0] + r[0, 2], r[2, 1] - r[1, 2]],
                  [0, r[1, 1] - r[0, 0] - r[2, 2], r[2, 1] + r[1, 2], r[0, 2] - r[2, 0]],
                  [0, 0, r[2, 2] - r[0, 0] - r[1, 1], r[1, 0] - r[0, 1]], [0, 0, 0, r[0, 0] + r[1, 1] + r[2, 2]]])
    values, vectors = np.linalg.eigh((k + np.triu(k, 1).T) / 3, UPLO="U")
    q = vectors[:, int(np.argmax(values))]
    return [float(v) for v in (q if q[3] >= 0 else -q)]


class Doc:
    """A glTF document built up node by node; positions are given in the model frame and moved into the node's own."""

    def __init__(self):
        self.blob = bytearray()
        self.nodes, self.world, self.meshes, self.accessors, self.views, self.names = [], [], [], [], [], {}

    def node(self, name, parent=None, at=(0, 0, 0), turn=None, scale=None, **extras):
        """`at` in the model frame; `turn`: rotation matrix in the model frame."""
        here = np.eye(4)
        here[:3, 3] = at
        if turn is not None:
            here[:3, :3] = turn
        up = np.eye(4) if parent is None else self.world[self.names[parent]]
        local = np.linalg.inv(up) @ here
        entry = {"name": name}
        if np.abs(local[:3, 3]).max() > 1e-9:
            entry["translation"] = [round(float(v), 6) for v in local[:3, 3]]
        if np.abs(local[:3, :3] - np.eye(3)).max() > 1e-9:
            entry["rotation"] = [round(v, 8) for v in quat(local[:3, :3])]
        if scale is not None:
            entry["scale"] = list(scale)
        if extras:
            entry["extras"] = extras
        assert name not in self.names, name
        self.names[name] = len(self.nodes)
        self.nodes.append(entry)
        self.world.append(here)
        if parent is not None:
            self.nodes[self.names[parent]].setdefault("children", []).append(self.names[name])
        return name

    def add(self, array, ctype, kind, target, bounds=False):
        while len(self.blob) % 4:
            self.blob.append(0)
        raw = array.tobytes()
        self.views.append({"buffer": 0, "byteOffset": len(self.blob), "byteLength": len(raw), "target": target})
        self.blob.extend(raw)
        acc = {"bufferView": len(self.views) - 1, "componentType": ctype, "count": len(array), "type": kind}
        if bounds:
            acc["min"] = [float(v) for v in array.min(axis=0)]
            acc["max"] = [float(v) for v in array.max(axis=0)]
        self.accessors.append(acc)
        return len(self.accessors) - 1

    def mesh(self, name, pos, nrm, uv, idx, material):
        i = self.names[name]
        inv = np.linalg.inv(self.world[i])
        pos = (pos @ inv[:3, :3].T + inv[:3, 3]).astype("<f4")
        nrm = nrm @ self.world[i][:3, :3]
        nrm = (nrm / np.linalg.norm(nrm, axis=1, keepdims=True)).astype("<f4")
        wide = len(pos) > 65535
        self.meshes.append({"name": name, "primitives": [{
            "attributes": {"POSITION": self.add(pos, 5126, "VEC3", 34962, True), "NORMAL": self.add(nrm, 5126, "VEC3", 34962),
                           "TEXCOORD_0": self.add(uv.astype("<f4"), 5126, "VEC2", 34962)},
            "indices": self.add(idx.astype("<u4" if wide else "<u2").reshape(-1), 5125 if wide else 5123, "SCALAR", 34963),
            "material": material}]})
        self.nodes[i]["mesh"] = len(self.meshes) - 1

    def solid(self, name, parent, points, label, solid=True):
        """An undrawn collision solid from its corners in the model frame."""
        keys = {"gemrenderHidden": True, "combinedassaultRole": "collider", "combinedassault": {"name": label}}
        if solid:
            keys["genHulls"] = {"locked": True}
        else:
            keys["combinedassault"]["solid"] = False
        at = self.world[self.names[parent]]
        self.node(name, parent, at=at[:3, 3], turn=at[:3, :3], **keys)
        inv = np.linalg.inv(at)
        pos = H.hull(points).reshape(-1, 3)
        pos = (pos @ inv[:3, :3].T + inv[:3, 3]).astype("<f4")
        self.meshes.append({"name": name, "primitives": [{
            "attributes": {"POSITION": self.add(pos, 5126, "VEC3", 34962, True)},
            "indices": self.add(np.arange(len(pos)).astype("<u2"), 5123, "SCALAR", 34963)}]})
        self.nodes[-1]["mesh"] = len(self.meshes) - 1

    def socket(self, role, parent, at, target=None, index=None, length=None, turn=None, label=None, **keys):
        extras = {"combinedassaultRole": role, "gemrenderHidden": True}
        if target:
            extras["combinedassaultInterface"] = target
        if index is not None:
            keys["index"] = index
        if keys:
            extras["combinedassault"] = keys
        name = label or "socket_%s" % role + ("_" + target if target else "") + ("_%d" % index if index is not None else "")
        self.node(name, parent, at=at, turn=turn, scale=None if length is None else [1.0, 1.0, length], **extras)


def cube(centre, half):
    return [(centre[0] + i * half[0], centre[1] + j * half[1], centre[2] + k * half[2]) for i in (-1, 1) for j in (-1, 1) for k in (-1, 1)]


def part(target, **keys):
    out = {"combinedassaultRole": "part", "combinedassaultInterface": target}
    if keys:
        out["combinedassault"] = keys
    return out


def write(work, path):
    with open(os.path.join(work, "meta.json")) as f:
        m = json.load(f)
    data = np.load(os.path.join(work, "mesh.npz"))
    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    yaw, hinge = np.array(m["yaw"]), np.array(m["hinge"])
    root, turret, barrel = NAME + "_ROOT", "09_LAUNCHER_YAW", "10_LAUNCHER_ELEVATION"
    d = Doc()
    d.node(root, combinedassaultRole="body")
    for name in ("CHASSIS", "RAILS", "GENERATOR", "CABINETS", "TAIL"):
        d.node(name, root)
    for name, at in m["wheels"].items():
        target = WHEEL_PARTS[name]
        d.node(name, root, at=at, **part(target, system="wheel", side="left" if at[0] < 0 else "right"))
        d.node(name + "_mesh", name, at=at)
        d.solid("collider_" + target, name, cube(at, (0.4, 0.62, 0.62)), target, solid=False)

    d.node(turret, root, at=yaw, **part("launcher", system="turret", y_rot_min=-110, y_rot_max=110))
    d.node("PLATFORM", turret, at=yaw)
    d.node(barrel, turret, at=hinge, combinedassaultRole="pitch", combinedassaultInterface="launcher",
           combinedassault={"system": "barrel", "x_rot_min": -85, "x_rot_max": 0})
    d.node("CRADLE", barrel, at=hinge)
    d.node("CANISTERS", barrel, at=hinge)
    length, middle = m["muzzle"] - m["tail"], (m["muzzle"] + m["tail"]) / 2
    centres = {int(k): hinge + np.array((x, above, middle)) for k, (x, above) in m["tubes"].items()}
    for i, c in centres.items():
        d.node("COVER_%d" % i, barrel, at=c + np.array((0, 0, length / 2)))
    d.node("canisters", barrel, at=hinge, **part("canisters"))
    for i, c in centres.items():
        d.solid("collider_canisters_%d" % i, "canisters", cube(c + np.array((0, 0, length / 2 - 0.5)), (0.4, 0.4, 0.5)), "canister %d" % (i + 1), solid=False)
        # the rack draws a round as long as its station: any longer and the fins come through the tube's walls
        d.socket("station", "canisters", c + np.array((0, 0, ROUND / 2 + 0.25 - length / 2)), "canisters", i, length=ROUND)

    foot, head = (np.array(v) for v in m["ram"])
    for s, side in ((1, "L"), (-1, "R")):
        at = foot * (s, 1, 1)
        d.node("RAM_" + side, turret, at=at)
        d.node("RAM_%s_MID" % side, "RAM_" + side, at=at)
        d.node("RAM_%s_ROD" % side, "RAM_" + side, at=at)
    d.node("MAST", turret, at=m["mast"])
    d.node("MAST_2", "MAST", at=m["mast"])
    d.node("MAST_3", "MAST_2", at=m["mast"])

    for leg, spec in m["legs"].items():
        frame = np.array(spec["frame"])
        x, z = spec["root"]
        at = lambda out, up: np.array((x, up, z)) + frame @ np.array((0, 0, out))
        name = "OUT_%s_" % leg
        d.node(name + "MOUNT", root, at=at(0, 0), turn=frame)
        d.node(name + "ARM", name + "MOUNT", at=at(*m["top"]), turn=frame)
        d.node(name + "LINK", name + "MOUNT", at=at(*m["low"]), turn=frame)
        d.node(name + "POST", name + "ARM", at=at(*m["tip"]), turn=frame)
        d.node(name + "FOOT", name + "POST", at=at(m["tip"][0] + m["post"], 0.06), turn=frame)
        d.node(name + "PAD", name + "FOOT", at=at(m["tip"][0] + m["post"], 0.06), turn=frame)
        # the leg the trailer stands on: its frame travels down from here, the script brings the pad along
        target = LEG_PARTS[leg]
        pad = np.array(spec["foot"]) + (0, LEG_BIND, 0)
        d.node("LEG_" + leg, root, at=pad, **part(target))
        d.solid("collider_" + target, "LEG_" + leg, cube(pad + (0, 0.06, 0), (0.14, 0.06, 0.14)), target, solid=False)

    carriers = {"body": root, "yaw": turret, "pitch": barrel}
    for where, rows in m["solids"].items():
        for label, points in rows.items():
            d.solid("collider_%s_%s" % (where, label.replace(" ", "_")), carriers[where], points, label)

    back = np.array([[-1.0, 0, 0], [0, 1, 0], [0, 0, -1]])
    tilt = math.radians(3)
    back = back @ np.array([[1, 0, 0], [0, math.cos(tilt), -math.sin(tilt)], [0, math.sin(tilt), math.cos(tilt)]])
    for s, side in ((1, "l"), (-1, "r")):
        d.socket("light", root, (s * 1.015, 1.305, -9.08), turn=back, label="socket_light_brake_" + side, kind="brake")
        d.socket("light", root, (s * 0.800, 1.305, -9.08), turn=back, label="socket_light_reverse_" + side, kind="reverse")
    d.socket("bolt", barrel, hinge + (0, np.mean([v[1] for v in m["tubes"].values()]), m["muzzle"]), "launcher", 0, length=0.1)
    d.socket("view", turret, (0, 5.6, -10.8), "launcher")
    d.socket("seat", root, (0, 2.6, -5.0), "launcher")
    d.socket("towable", root, (0, 1.45, 0))
    d.socket("axle", root, (0, 0, -7.22))
    d.socket("camera", root, (0, 2.0, -4.0))
    d.socket("center_of_mass", root, (0, 1.9, -4.6))

    texture = {"baseColorTexture": {"index": 0}, "metallicFactor": 0, "roughnessFactor": 0.85}
    materials = [{"name": NAME + " | olive paint", "doubleSided": False, "pbrMetallicRoughness": texture},
                 {"name": NAME + " | paint_decor", "doubleSided": False, "pbrMetallicRoughness": json.loads(json.dumps(texture))}]
    for name in built:
        node = name + "_mesh" if name in m["wheels"] else name
        solid = name in PALLET or name in m["wheels"]       # the rest is drawn only: a shot goes by what stands still
        d.mesh(node, data[name + "|p"], data[name + "|n"], data[name + "|t"], data[name + "|i"], 0 if solid else 1)
    bare = [n["name"] for n in d.nodes if n["name"].startswith(("OUT_", "RAM", "MAST", "COVER")) and "mesh" not in n and not n["name"].endswith("MOUNT")]
    assert not bare, "nodes without a mesh: %s" % bare

    doc = {"asset": {"version": "2.0", "generator": "tools/internal/model_mim104_paint.py"}, "scene": 0,
           "scenes": [{"name": "Scene", "nodes": [0]}], "nodes": d.nodes, "meshes": d.meshes, "materials": materials,
           "textures": [{"sampler": 0, "source": 0}], "samplers": [{"magFilter": 9728, "minFilter": 9984}],
           "images": [{"mimeType": "image/png", "name": NAME + "_basecolor_512",
                       "extras": {"resourceLocation": "combinedassault:textures/ground/mim104/" + SHEET}}],
           "accessors": d.accessors, "bufferViews": d.views, "buffers": [{"byteLength": len(d.blob)}]}
    glb.write(path, doc, bytes(d.blob))
    print("wrote", path, os.path.getsize(path), "bytes,", len(d.nodes), "nodes")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    model, sheet = MODEL, os.path.join(TEXTURES, SHEET)
    if args.out:
        os.makedirs(args.out, exist_ok=True)
        model, sheet = os.path.join(args.out, "mim104.glb"), os.path.join(args.out, SHEET)
    R.field, R.FIELDS = H.field, ("carc", "camo", "tread")
    R.Canvas.d_seams = H.d_seams
    R.paint_atlas(args.work, args.font).save(sheet, optimize=True)
    print("wrote", sheet, os.path.getsize(sheet), "bytes")
    write(args.work, model)
    if not args.out:
        subprocess.run([sys.executable, os.path.join(H.ROOT, "tools", "damage_textures.py"),
                        os.path.relpath(sheet, H.ROOT).replace(os.sep, "/")], cwd=H.ROOT, check=True)


if __name__ == "__main__":
    main()

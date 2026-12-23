#!/usr/bin/env python3
"""Paint the MH-60L built by model_mh60l.py; write its GLB, sheet and paint mask.

    python3 tools/internal/mh60l_paint.py <work dir> [--out dir] [--font file.ttf]
"""
import argparse
import json
import math
import os
import subprocess
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ch47_paint as C  # noqa: E402
import interior_kamaz_paint as Z  # noqa: E402
import interior_m1a2_paint as P  # noqa: E402
import ka52_paint as A  # noqa: E402
import m1129_paint as M  # noqa: E402
import truck_paint as Q  # noqa: E402
import tunnelbore_paint as B  # noqa: E402
import ural_paint as U  # noqa: E402
import rotor_blades  # noqa: E402
from ka52_paint import HIDDEN, hull8  # noqa: E402
from truck_paint import S, shade  # noqa: E402

NAME = "mh60l"
SHEET = "combinedassault:textures/aircraft/mh60l/mh60l.png"
BASE = (62, 63, 64)
LIT = (92, 94, 95)


class Canvas(A.Canvas):

    def text(self, *a, **kw):
        """No lettering anywhere on this sheet."""

    def d_text(self, *a, **kw):
        pass

    def wear(self, per):
        area = self.W * self.H
        self.scuffs(int(4 + per * area), 0.14, 1.12, 0.88)
        self.chips(int(2 + per * 0.5 * area), 0.007, c=(124, 126, 128), k=0.4)

    def d_nose_cap(self):
        c = self.spec["c"]
        self.line([(-self.W / 2, -self.H / 2 + 0.030), (self.W / 2, -self.H / 2 + 0.030)], shade(c, 0.60), S * 2)
        for u, _ in self.around(0.085):
            self.circle(u, -self.H / 2 + 0.050, 0.0065, fill=shade(c, 0.66))
        self.wear(12)

    def d_probe(self):
        c = self.spec["c"]
        for q in (-0.42, -0.20, 0.02, 0.24, 0.40):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.58), S * 1.8)
        self.rect(0, -self.H / 2 + 0.36, self.W, 0.10, fill=(150, 152, 150))
        self.wear(26)

    def d_tail_blade(self):
        c = self.spec["c"]
        self.scuffs(16, 0.10, 1.25, 0.8)
        self.rect(0, self.H / 2 - 0.16, self.W, 0.10, fill=(196, 152, 40))
        self.rect(0, -self.H * 0.22, self.W, 0.02, fill=shade(c, 0.6))

    def d_frame(self):
        c = self.spec["c"]
        self.scuffs(int(8 * self.W * self.H + 4), 0.10, 1.2, 0.8)
        long = self.W >= self.H
        for t in np.arange(-max(self.W, self.H) / 2 + 0.04, max(self.W, self.H) / 2, 0.055):
            self.circle(*((t, 0) if long else (0, t)), 0.0040, fill=shade(c, 0.60))

    def d_uh_floor(self):
        c = self.spec["c"]
        for z in np.arange(-3.30, 0.70, 0.50):
            _, v = self.at([(0, float(z))])[0]
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.64), S * 1.4)
            for u, _ in self.around(0.09):
                self.circle(u, v + 0.016, 0.0045, fill=shade(c, 1.35))
        for x in (0.48, 0.98):
            u, _ = self.at([(x, 0)])[0]
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.66), S * 1.4)
        self.scuffs(int(self.W * self.H * 28), 0.26, 1.28, 0.78)
        self.chips(int(self.W * self.H * 10), 0.010, c=(150, 152, 152), k=0.4)

    def d_bezel(self, w, h):
        """Instrument plate round the live glass: screws and a dark lip, no soft keys."""
        self.rect(0, 0, w + 0.010, h + 0.010, fill=(8, 9, 10), outline=(80, 82, 84), width=S * 1.2)
        for u in (-1, 1):
            for v in (-1, 0, 1):
                self.d_screw(u * (w / 2 + 0.014), v * (h / 2 + 0.012))

    def d_uh_panel(self):
        """Half of the panel; its twin is a reflection."""
        c = self.spec["c"]
        for x in (0.104, 0.452, 0.808):
            self.line(self.at([(x, 1.19), (x, 1.64)]), shade(c, 0.55), S * 1.6)
        self.line(self.at([(0.0, 1.590), (0.90, 1.590)]), shade(c, 0.55), S * 1.4)
        self.screws([(x, 1.642) for x in np.arange(0.05, 0.88, 0.10)], 0.0045)
        for i in range(14):                                    # caution capsules along the top
            u, v = self.at([(0.145 + 0.050 * i, 1.615)])[0]
            self.rect(u, v, 0.040, 0.020, fill=((62, 46, 16), (18, 46, 24), (38, 39, 40), (64, 22, 18), (38, 39, 40))[i % 5], outline=(16, 16, 16))
        for i in range(8):
            self.switch(*self.at([(0.150 + 0.036 * i, 1.235)])[0], (i * 5) % 3 != 0, 0.8)
        for i in range(9):
            self.switch(*self.at([(0.480 + 0.040 * i, 1.272)])[0], (i * 3) % 4 != 0, 0.8)
        for y in (1.560, 1.500, 1.440, 1.380):
            u, v = self.at([(0.050, y)])[0]
            self.rect(u, v, 0.070, 0.044, fill=(30, 31, 32), outline=LIT)
            self.rect(u, v, 0.044, 0.018, fill=(14, 40, 26))
        for y in (1.300, 1.235):
            self.d_knob(*self.at([(0.050, y)])[0], 0.018)
        for y in (1.560, 1.500, 1.440, 1.380):
            self.d_knob(*self.at([(0.866, y)])[0], 0.014)

    def d_uh_radios(self):
        """Lower console seen from above, control boxes in two columns."""
        w, h = self.W, self.H
        for side in (-1, 1):
            v = -h / 2
            for k, f in enumerate((0.24, 0.18, 0.26, 0.32)):
                kk = (k + (side > 0)) % 4
                t = h * f
                u, y = side * w * 0.245, v + t / 2
                self.rect(u, y, w * 0.47, t - 0.006, fill=(34, 36, 38), outline=LIT)
                for e in (-1, 1):
                    self.d_screw(u + e * w * 0.215, y + t * 0.36)
                if kk == 0:
                    self.d_keys(u, y - 0.004, w * 0.36, t * 0.62, 3, 4)
                elif kk == 1:
                    self.rect(u, y + t * 0.16, w * 0.30, t * 0.24, fill=(16, 44, 28), outline=(76, 78, 78))
                    for e in (-0.12, 0.0, 0.12):
                        self.d_knob(u + e * w, y - t * 0.20, 0.010)
                elif kk == 2:
                    for i in range(5):
                        for j in range(2):
                            self.switch(u + w * (0.075 * i - 0.15), y + t * (0.22 - 0.40 * j), (i + j) % 3 != 0, 0.8)
                else:
                    self.d_knob(u - w * 0.10, y, 0.020)
                    for i in range(3):
                        self.rect(u + w * 0.11, y + t * (0.24 - 0.24 * i), w * 0.12, t * 0.16, fill=((70, 24, 20), (72, 56, 20), (20, 56, 28))[i], outline=(16, 16, 16))
                v += t

    def d_uh_overhead(self):
        w, h = self.W, self.H
        for i, u in enumerate((-0.34, 0.0, 0.34)):
            v = -h / 2 + 0.010
            for k, f in enumerate(((0.30, 0.36, 0.34), (0.42, 0.22, 0.36), (0.30, 0.36, 0.34))[i]):
                t = (h - 0.02) * f
                self.rect(w * u, v + t / 2, w * 0.31, t - 0.006, fill=(34, 36, 38), outline=LIT)
                if (i, k) == (1, 0):                              # quadrant slots of the power levers
                    for e in (-0.11, 0.11):
                        self.rect(w * e, v + t / 2, 0.012, t * 0.7, fill=(10, 10, 10))
                else:
                    for a in range(4):
                        for b in range(2):
                            self.switch(w * (u + 0.075 * a - 0.112), v + t * (0.30 + 0.38 * b), (a * 3 + b + k) % 4 != 0, 0.8)
                v += t

    def d_ics_plain(self):
        self.rect(0, 0, self.W * 0.88, self.H * 0.90, outline=LIT)
        for v in (0.28, 0.0):
            self.d_knob(0, self.H * v, 0.020)
        for u in (-0.24, 0.0, 0.24):
            self.switch(self.W * u, -self.H * 0.28, u != 0, 0.9)


# ------------------------------------------------------------------ the model

SOURCE = "6e6c6cf3"
PACKED = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/aircraft/mh60l/mh60l.glb"
KEPT = ("mh60l", "door_gun_", "socket_sight_door_gun", "socket_bolt_door_gun", "socket_camera", "socket_center_of_mass", "socket_pivot", "socket_hitch", "hit_", "rotor", "left_stabilator", "right_stabilator", "body")
CONTROLS = ("stick", "collective", "pedal")
DOORS = (("l", 1, "seat2"), ("r", -1, "sighting_system"))


def material(node, asm, p):
    if "@glass" in node or node in ("glass", "window"):
        return "glass_armor:windshield" if node == "glass" or node.startswith("cockpit") else "glass_armor:window"
    if asm == "seat_shell":
        return "paint_armor:crew_seat"
    return "interior_decor" if node.startswith(("interior", *CONTROLS)) else "paint"


def solids(m):
    mid = lambda z, w, a, b: (z, -w, w, a, b)
    q = [mid(3.60, 0.42, 0.82, 1.30), mid(3.05, 0.80, 0.78, 1.38), mid(2.32, 1.10, 0.62, 1.70), mid(1.30, 1.22, 0.60, 2.50), mid(-4.10, 1.22, 0.60, 2.55), mid(-5.40, 0.98, 0.70, 2.45), mid(-7.30, 0.62, 0.86, 2.20), mid(-9.90, 0.38, 1.08, 1.90), mid(-12.30, 0.17, 1.38, 1.66)]
    rows = [hull8(b, a) for a, b in zip(q, q[1:])]
    rows += [hull8(mid(-6.20, 0.30, 2.20, 2.40), mid(-3.60, 0.60, 2.40, 3.10)), hull8(mid(-3.60, 0.60, 2.40, 3.12), mid(-0.60, 0.62, 2.40, 3.18)), hull8(mid(-0.60, 0.62, 2.40, 3.18), mid(1.00, 0.28, 2.40, 2.62)),
             [(s * 0.09, y, z) for y, a, b in ((1.40, -12.42, -10.60), (3.92, -13.36, -12.66)) for s, z in ((-1, a), (1, a), (1, b), (-1, b))],
             hull8(mid(-13.30, 0.20, 3.62, 3.98), mid(-12.45, 0.18, 3.62, 3.98)), hull8((3.40, -0.24, 0.24, 0.90, 1.36), (3.96, -0.16, 0.16, 0.98, 1.28)), hull8(mid(-10.76, 0.09, 0.0, 1.10), mid(-10.34, 0.09, 0.0, 1.10)),
             hull8((0.56, -1.40, -1.26, 0.51, 0.65), (5.82, -1.40, -1.26, 0.51, 0.65)), hull8((-1.90, 2.00, 2.42, 1.13, 1.55), (-0.27, 2.00, 2.42, 1.13, 1.55))]
    side = [((-4.42, 0.60, 1.28, 2.55, 3.15), (-0.95, 0.60, 1.20, 2.50, 3.12)), ((-1.48, 1.10, 2.43, 2.19, 2.44), (-0.56, 1.10, 2.43, 2.19, 2.44)), ((-1.42, 2.15, 2.27, 1.62, 2.22), (-0.72, 2.15, 2.27, 1.62, 2.22)),
            ((-1.15, 1.31, 1.57, 0.0, 0.70), (-0.45, 1.31, 1.57, 0.0, 0.70)), ((-0.96, 1.18, 1.35, 0.35, 1.95), (-0.74, 1.18, 1.35, 0.35, 1.95)), ((-12.70, 0.30, 2.31, 1.52, 1.66), (-11.75, 0.30, 2.31, 1.52, 1.66))]
    for a, b in side:
        rows += [hull8(a, b), hull8((a[0], -a[2], -a[1], a[3], a[4]), (b[0], -b[2], -b[1], b[3], b[4]))]
    for i, c in enumerate(rows):
        n = "collider_vehicle_body_%d" % i
        Q.child(m, n, extras=B.ROLE("collider", **HIDDEN, combinedassault={"name": "body %d" % i}))
        C.solid(m, n, c)
    for n, parent, name, c in (("collider_sighting_system_0", "flir", "sight 0", C.block((-0.19, 0.44, 3.36), (0.19, 0.79, 3.74))),
                               ("collider_auto_cannon_barrel_0", "auto_cannon_barrel", "cannon 0", C.block((-2.33, 1.28, -1.95), (-2.08, 1.60, -0.50))),
                               ("collider_auto_cannon_barrel_1", "auto_cannon_barrel", "cannon 1", C.block((-2.25, 1.36, -0.50), (-2.16, 1.46, 0.56)))):
        Q.child(m, n, parent, extras=B.ROLE("collider", **HIDDEN, combinedassault={"name": name}))
        C.solid(m, n, c)


def assemble(work, info):
    raw = os.path.join(work, "source.glb")
    with open(raw, "wb") as f:
        f.write(subprocess.run(["git", "show", SOURCE + ":" + PACKED], cwd=P.ROOT, check=True, capture_output=True).stdout)
    m = Z.Model(raw)
    doc = m.doc
    old = doc["nodes"]
    root = doc["scenes"][doc.get("scene", 0)]["nodes"][0]
    keep = [root] + [i for i, o in enumerate(old) if i != root and o["name"].startswith(KEPT)]
    at_ = {i: k for k, i in enumerate(keep)}
    doc["nodes"] = [old[i] for i in keep]
    doc["scenes"][doc.get("scene", 0)]["nodes"] = [0]
    for o in doc["nodes"]:
        if "children" in o:
            o["children"] = [at_[c] for c in o["children"] if c in at_]
            if not o["children"]:
                o.pop("children")
        if "mesh" in o and not o["name"].startswith("hit_"):
            o.pop("mesh")
        if o["name"].endswith("_stabilator_mesh"):
            o.pop("matrix", None)
    doc["animations"] = []
    tex = {"baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 1.0}
    doc.update(images=[{"mimeType": "image/png", "name": NAME, "extras": {"resourceLocation": SHEET}}], samplers=[{"magFilter": 9728, "minFilter": 9728}], textures=[{"sampler": 0, "source": 0}])
    doc["materials"] = [{"name": k, "alphaMode": "MASK", "alphaCutoff": 0.5, "pbrMetallicRoughness": dict(tex)} for k in ("paint", "paint_armor:crew_seat", "interior_decor")]
    doc["materials"] += [{"name": "glass_armor:" + k, "alphaMode": "BLEND", "doubleSided": True, "pbrMetallicRoughness": dict(tex)} for k in ("windshield", "window")]
    for name in info["screens"]:
        doc["materials"].append({"name": "screen_" + name, "doubleSided": True, "alphaMode": "OPAQUE", "extras": {"textureSlot": "screen_" + name}, "pbrMetallicRoughness": {"baseColorFactor": [0.02, 0.02, 0.02, 1], "metallicFactor": 0, "roughnessFactor": 0.5}})
    m.index = {o["name"]: i for i, o in enumerate(doc["nodes"])}
    m.worlds, m.names = Z.worlds_of(doc), [q["name"] for q in doc["materials"]]
    role = B.ROLE

    def at(name, q, parent=None, base=(0, 0, 0), **extras):
        Q.child(m, name, parent, translation=[float(a - b) for a, b in zip(q, base)], **({"extras": extras} if extras else {}))

    for name in ("interior", "glass", "window"):
        Q.child(m, name)
    piv = info["pivots"]
    for name, q in piv.items():
        at(name, q)
    for part, s in (("left_stabilator", 1), ("right_stabilator", -1)):
        h = math.radians(15)
        C.clip(m, part, "rotation", [0.0, 0.5, 1.0], [[s * math.sin(h), 0, 0, math.cos(h)], [0, 0, 0, 1], [-s * math.sin(h), 0, 0, math.cos(h)]], "VEC4")

    # doors: cockpit hinged ahead, cabin and gunner's window on rails
    h, (out, back, ahead) = info["hinge"], info["slide"]
    ease = lambda t, a, b: (lambda k: k * k * (3 - 2 * k))(min(1.0, max(0.0, (t - a) / (b - a))))

    def handles(part, s, outer, inner, away):
        for tail, key, dx in (("", outer, 0.045), ("_in", inner, -away)):
            z, y = info["handles"][key]
            x = info["handle_x"][key]
            q, base = (s * (x + dx), y, z), m.worlds[part + "_lid"][1][:3, 3]
            at("handle_%s%s" % (part, tail), q, part + "_lid", base)

    for side, s, seat in DOORS:
        part = "cockpit_door_" + side
        q = (s * h[0], h[1], h[2])
        at(part, q, **role("part", part))
        at(part + "_lid", q, part, q)
        M.turn(m, part, part + "_lid", (1, s * -72, 0.0, 1.2, 1.2))
        handles(part, s, "cockpit", "cockpit", 0.080)
        at("enter_" + part, (s * 0.860, 1.500, 1.150))
        at("socket_dismount_" + part, (s * 1.950, 0.100, 0.900), **role("dismount", part, **HIDDEN))
        part = "cabin_door_" + side
        q = (s * 1.200, 1.500, -2.060)
        at(part, q, **role("part", part))
        at(part + "_lid", q, part, q)
        t = np.linspace(0, 1.5, 31)
        lid = part + "_lid"
        C.clip(m, lid, "translation", t.tolist(), [[s * out * ease(k, 0.0, 0.35), 0.0, -back * ease(k, 0.25, 1.5)] for k in t], "VEC3")
        doc["animations"][-1]["name"] = part
        handles(part, s, "cabin_out", "cabin", 0.085)
        at("enter_" + part, (s * 0.900, 1.700, -2.060))
        at("socket_dismount_" + part, (s * 2.000, 0.050, -2.100), **role("dismount", part, **HIDDEN))
        part = "gun_window_" + side
        q = (s * 1.150, 1.670, -0.280)
        at(part, q, **role("part", part))
        at(part + "_lid", q, part, q)
        t = np.linspace(0, 0.8, 17)
        C.clip(m, part + "_lid", "translation", t.tolist(), [[0.0, 0.0, ahead * ease(k, 0.0, 0.8)] for k in t], "VEC3")
        doc["animations"][-1]["name"] = part
    m.worlds = Z.worlds_of(doc)

    e, g = info["sight"], info["gun"]
    at("flir", e, **role("part", "sighting_system", combinedassault={"x_rot_min": -13, "x_rot_max": 45, "y_rot_min": -90, "y_rot_max": 90}))
    at("flir_up", e, "flir", e)
    at("socket_sight_sighting_system", (0.0, e[1], e[2] + 0.340), "flir", e, **role("sight", "sighting_system", **HIDDEN))
    at("socket_bolt_sighting_system_0", e, "flir_up", e, **role("bolt", "sighting_system", **HIDDEN, combinedassault={"index": 0}))
    x, y, z1 = info["pod"]
    f = info["flare_z"]
    for part, c, bolts in (("auto_cannon", g, [(g[0], g[1], info["muzzle"])]), ("rocket", (x, y, -1.080), [(x, y, z1 + 0.02)]), ("decoy_flare", (0.0, 1.520, sum(f) / 2), [(s * 0.880, 1.520, k) for k in f for s in (1, -1)])):
        at(part, c, **role("part", part, **({"combinedassault": {"system": "barrel"}} if part == "auto_cannon" else {})))
        at(part + "_barrel", c, part, c, **role("pitch", part, combinedassault={"system": "barrel"}))
        for i, q in enumerate(bolts):
            at("socket_bolt_%s_%d" % (part, i), q, **role("bolt", part, **HIDDEN, combinedassault={"index": i}))
    # tail rotor: canted mount, the pack's spinning node in it
    c = math.radians(info["cant"]) / 2
    Q.child(m, "tail_rotor_mount", translation=list(info["hub_t"]), rotation=[0.0, 0.0, math.sin(c), math.cos(c)])
    Q.child(m, "tail_rotor", "tail_rotor_mount", extras={"combinedassault": {"system": "tail_rotor"}})

    turn = lambda deg, axis: [math.sin(math.radians(deg) / 2) if k == axis else 0.0 for k in range(3)] + [math.cos(math.radians(deg) / 2)]

    def seat(part, q, yaw=0, view=None):
        Q.child(m, "socket_seat_" + part, translation=list(map(float, q)), extras=role("seat", part, **HIDDEN), **({"rotation": turn(yaw, 1)} if yaw else {}))
        at("socket_view_" + part, view or q, **role("view", part, **HIDDEN))
    x, y, z = info["eye"]
    for side, s, part in DOORS:
        seat(part, (s * x, y, z))
        limb = lambda kind, way: role(kind, part, **HIDDEN, combinedassault={kind: way})
        tail = "" if s < 0 else "_2"
        b = piv["stick" + tail]
        at("hand_stick" + tail, (b[0], b[1] + 0.550, b[2] - 0.055), "stick" + tail, b, **limb("hand", "right"))
        b = piv["collective" + tail]
        at("hand_collective" + tail, (b[0], b[1] + 0.260, b[2] + 0.410), "collective" + tail, b, **limb("hand", "left"))
        for name, o, way in (("pedal_l", 0.110, "left"), ("pedal_r", -0.110, "right")):
            b = piv[name]
            at("foot_%s%s" % (name, tail), (s * x + o, 0.880, 2.080), name, b, **limb("foot", way))
    for part, ((x, z), yaw) in info["seats"].items():
        gun = part.startswith("door_gun")
        seat(part, (x, info["cabin_eye"], z), yaw, (math.copysign(1.590, x), 1.921, -0.420) if gun else None)
    for name, q, r, extra in (("search", (0.0, 0.540, 2.050), turn(20, 0), {"kind": "search"}), ("nav_l", (2.480, 2.250, -1.020), turn(70, 1), {"kind": "nav", "color": "#ff1a1a"}),
                              ("nav_r", (-2.480, 2.250, -1.020), turn(-70, 1), {"kind": "nav", "color": "#1aff40"}), ("nav_tail", (0.0, 3.900, -13.460), [0.0, 1.0, 0.0, 0.0], {"kind": "nav"})):
        Q.child(m, "socket_light_" + name, translation=list(q), rotation=r, extras={"combinedassaultRole": "light", "combinedassault": extra, **HIDDEN})
    m.worlds = Z.worlds_of(doc)

    data = np.load(os.path.join(work, "mesh.npz"))
    with open(os.path.join(work, "parts.json")) as f:
        parts = json.load(f)
    parts = parts if isinstance(parts, dict) else dict(enumerate(parts))
    asm_of = {int(k): v["asm"] for k, v in parts.items()}
    size, tall = info["sheet"]
    alias = {"%s_%s" % (d, s): "%s_%s_lid" % (d, s) for d in ("cockpit_door", "cabin_door", "gun_window") for s in "lr"}
    alias.update(sight="flir", sight_up="flir_up")
    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    rows = {}
    for name in built:
        i = data[name + "|i"]
        n = data[name + "|n"][i]
        p, n, t = data[name + "|p"][i], n / np.linalg.norm(n, axis=1, keepdims=True), data[name + "|t"][i] * (1.0, size / tall)
        mats = np.array([material(name, asm_of[int(k)], p[3 * j:3 * j + 3].mean(0)) for j, k in enumerate(data[name + "|c"])])
        base = name.split("@")[0]
        for q in sorted(set(mats)):
            rows.setdefault(alias.get(base, base), {}).setdefault(q, []).append(tuple(v[np.repeat(mats == q, 3)] for v in (p, n, t)))
    for node, by in rows.items():
        m.write(node, {q: tuple(np.concatenate(v) for v in zip(*r)) for q, r in by.items()})
    for name, quads in info["screens"].items():
        Q.child(m, "screen_" + name)
        pos, nrm, uv = [], [], []
        for q in quads:
            u0, v0, u1, v1 = q["uv"]
            t = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
            for i in (0, 3, 2, 0, 2, 1):
                pos.append(q["at"][i]), nrm.append(q["n"]), uv.append(t[i])
        m.write("screen_" + name, {"screen_" + name: (np.array(pos), np.array(nrm), np.array(uv))})
    solids(m)
    Q.tidy(m)
    return m


def mask(work, sheet, path):
    """Camouflage goes where the painter laid hull paint: its grey is the metals' own hue, so colour cannot tell them apart."""
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    lum = np.asarray(sheet.convert("RGB"), np.float32).mean(axis=2)
    out = np.zeros((*lum.shape, 4), np.uint8)
    out[..., :3] = BASE
    for isl in layout["islands"]:
        if isl["paint"].get("body"):
            x, y, w, h = map(int, isl["rect"])
            q = lum[y:y + h, x:x + w]
            keep = np.clip((q - 8) / 14, 0, 1) * np.clip((118 - q) / 16, 0, 1)
            out[y:y + h, x:x + w, 3] = np.round(keep * 255)
    Image.fromarray(out, "RGBA").save(path, optimize=True)
    print("  paint mask %.3f of the sheet" % (out[..., 3].mean() / 255))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    with open(os.path.join(args.work, "outer.json")) as f:
        info = json.load(f)
    P.Canvas = U.Canvas = Canvas
    U.RUST, U.DUST = np.array((36, 37, 38), np.float32), np.array((104, 104, 100), np.float32)       # soot and oil, no rust
    texture = os.path.join(args.out or os.path.join(P.PACK, "textures/aircraft", NAME), NAME + ".png")
    path = os.path.join(args.out or os.path.join(P.PACK, "models/aircraft", NAME), NAME + ".glb")
    for q in (texture, path):
        os.makedirs(os.path.dirname(q), exist_ok=True)
    sheet = Image.fromarray(U.painted(args.work, args.font, info), "RGBA")
    sheet.save(texture, optimize=True)
    mask(args.work, sheet, texture[:-4] + "_paint.png")
    m = assemble(args.work, info)
    P.glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    rotor_blades.split(path)
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    if not args.out:
        subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"), os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

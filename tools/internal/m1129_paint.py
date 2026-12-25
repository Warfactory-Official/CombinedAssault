#!/usr/bin/env python3
"""Paint the M1129 built by model_m1129.py; write its GLB and sheets.

    python3 tools/internal/m1129_paint.py <work dir> [--out dir] [--font file.ttf]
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
import pedal_feet  # noqa: E402
import truck_paint as Q  # noqa: E402
import tunnelbore_paint as B  # noqa: E402
import ural_paint as U  # noqa: E402
from truck_paint import S, mix, shade  # noqa: E402

NAME = "m1129"
SHEET = "combinedassault:textures/ground/m1129/%s.png"
STEEL = (148, 146, 136)


class Canvas(B.Canvas):

    def weld(self, pts, k=0.74):
        """Bead: dark line, broken light beside it."""
        q = self.at(pts)
        c = self.spec["c"]
        self.line(q, shade(c, k), S * 2.6)
        for (u0, v0), (u1, v1) in zip(q, q[1:]):
            n = max(1, int(math.hypot(u1 - u0, v1 - v0) / 0.028))
            for i in range(n):
                t = (i + 0.5) / n
                self.circle(u0 + (u1 - u0) * t, v0 + (v1 - v0) * t, 0.0045, fill=shade(c, 1.12))

    def grit(self, u0, v0, u1, v1, k=0.86):
        """Anti-slip coat: a darker field with sand in it."""
        c = shade(self.spec["c"], k)
        a, b = self.at([(u0, v0), (u1, v1)])
        x0, x1, y0, y1 = min(a[0], b[0]), max(a[0], b[0]), min(a[1], b[1]), max(a[1], b[1])
        self.rect((x0 + x1) / 2, (y0 + y1) / 2, x1 - x0, y1 - y0, fill=c)
        for _ in range(int((x1 - x0) * (y1 - y0) * 1400)):
            u, v = x0 + self.rng.random() * (x1 - x0), y0 + self.rng.random() * (y1 - y0)
            self.circle(u, v, 0.0035, fill=shade(c, 0.78 if self.rng.random() < 0.6 else 1.24))

    def rubbed(self, n, r):
        """Paint thinned by boots and hands, bare specks in it."""
        self.scuffs(n, r * 2, 1.09, 0.90)
        self.chips(n * 0.3, 0.010, STEEL, 0.4)

    # shell

    def d_hull_side(self):
        for y in (1.300, 1.715):
            self.weld([(-3.05, y), (2.20, y)])
        self.weld([(0.33, 1.30), (0.33, 2.12)])
        self.chips(60, 0.014, k=0.5)

    def d_corner_weld(self):
        self.d_edgebolts(0.05, 0.30, 0.010)
        self.chips(14, 0.014, k=0.5)

    def d_roof_main(self):
        self.weld([(-1.17, 0.31), (1.17, 0.31)])
        self.weld([(-1.17, -0.84), (1.17, -0.84)])
        for s in (1, -1):
            a, b = sorted((s * 0.815, s * 1.075))
            for z0, z1 in ((-2.95, -2.02), (-1.96, -1.02)):
                self.grit(a, z0, b, z1)
            self.screws([(s * 1.165, z) for z in np.arange(-3.10, 0.30, 0.22)], 0.009)
        self.grit(-0.10, -0.76, 0.08, 0.02)
        self.rubbed(120, 0.05)

    def d_deck_front(self):
        self.weld([(-1.2, 1.15), (1.2, 1.15)])
        self.weld([(-1.2, 2.24), (1.2, 2.24)])
        self.weld([(-0.03, 0.46), (-0.03, 2.22)])
        self.grit(0.11, 0.50, 1.10, 1.06)
        self.screws([(s * 1.185, z) for s in (1, -1) for z in np.arange(0.52, 2.2, 0.21)], 0.009)
        self.rubbed(80, 0.05)

    def d_nose_low(self):
        self.weld([(-1.0, 0.646), (1.0, 0.646)])
        self.weld([(-1.0, 0.912), (1.0, 0.912)])
        self.chips(70, 0.020)
        self.scuffs(60, 0.12, 1.14, 0.78)

    def d_nose_bar(self):
        self.chips(60, 0.018)
        self.scuffs(40, 0.10, 1.2, 0.8)

    def d_tub_side(self):
        for z in (-2.35, -1.14, 0.12, 1.37):
            self.weld([(z, 0.52), (z, 1.26)])
        self.scuffs(70, 0.14, 1.10, 0.84)

    def d_rear_face(self):
        self.weld([(-1.27, 1.28), (-0.74, 1.28)])
        self.weld([(0.74, 1.28), (1.27, 1.28)])
        self.screws([(s * 0.735, y) for s in (1, -1) for y in np.arange(0.70, 1.62, 0.155)], 0.010)
        self.chips(50, 0.014, k=0.6)

    # fittings

    def d_tile(self, kind):
        c = self.spec["c"]
        self.d_edgebolts(0.042, 0.20 if kind < 2 else 0.24, 0.0125)
        if self.W > 0.55 and self.H > 0.3:                     # halves of the tile
            self.line([(0, -self.H * 0.40), (0, self.H * 0.40)], shade(c, 0.80), S * 1.4)
        w, h = self.W / 2, self.H / 2
        for _ in range(int(5 + 10 * self.W)):                  # knocks along the rim
            side = self.rng.random() < 0.7
            u, v = ((self.rng.random() * 2 - 1) * w, math.copysign(h - 0.005, self.rng.random() - 0.65)) if side else (math.copysign(w - 0.005, self.rng.random() - 0.5), (self.rng.random() * 2 - 1) * h)
            self.circle(u, v, 0.004 + 0.007 * self.rng.random(), fill=mix(c, STEEL, 0.55))
        self.chips(6, 0.012, k=0.5)
        self.scuffs(10, 0.10, 1.10, 0.88)

    def d_cover(self):
        self.d_edgebolts(0.034, 0.16, 0.010)
        self.chips(16, 0.012, k=0.6)
        self.scuffs(16, 0.08, 1.12, 0.86)

    def d_bolt_ring_n(self, n):
        for u, _ in self.around(self.W / n):
            self.bolt(u, -self.H * 0.06, 0.011)

    def d_hatch_top(self):
        c = self.spec["c"]
        for v in (-self.H * 0.10, self.H * 0.22):
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.76), S * 1.4)
        self.rubbed(26, 0.04)

    def d_lid_under(self):
        c = self.spec["c"]
        r = min(self.W, self.H) / 2
        self.circle(0, 0, r * 0.90, fill=(44, 46, 42))
        self.circle(0, 0, r * 0.80, fill=tuple(c), outline=shade(c, 0.7), width=S * 2)
        self.rect(0, 0, r * 0.95, r * 0.70, fill=(58, 60, 54), outline=shade(c, 0.6))
        for k in range(8):
            a = 2 * math.pi * k / 8
            self.bolt(r * 0.70 * math.cos(a), r * 0.70 * math.sin(a), 0.008)

    def d_leaf(self):
        self.d_edgebolts(0.022, 0.22, 0.008)
        self.chips(24, 0.012, k=0.6)
        self.rubbed(24, 0.05)

    def d_leaf_under(self):
        c = self.spec["c"]
        for q in (-0.33, 0.0, 0.33):
            self.rect(0, self.H * q, self.W * 0.80, self.H * 0.26, fill=shade(c, 0.94), outline=shade(c, 0.62))
        self.d_edgebolts(0.030, 0.24, 0.009)
        self.scuffs(24, 0.12, 1.06, 0.82)

    def d_pressed(self):
        c = shade(self.spec["c"], 0.86)
        self.rect(0, 0, self.W * 0.86, self.H * 0.86, fill=c)
        for _ in range(int(self.W * self.H * 1100)):
            u, v = (self.rng.random(2) - 0.5) * (self.W * 0.86, self.H * 0.86)
            self.circle(u, v, 0.0035, fill=shade(c, 0.78 if self.rng.random() < 0.6 else 1.24))
        self.rubbed(14, 0.05)

    def d_bin(self):
        c = self.spec["c"]
        w, h = self.W / 2, self.H / 2
        self.line([(-w * 0.94, h * 0.62), (w * 0.94, h * 0.62)], shade(c, 0.50), S * 3)
        self.line([(-w * 0.94, h * 0.62 - 0.009), (w * 0.94, h * 0.62 - 0.009)], shade(c, 1.2), S * 1.3)
        for q in (-0.45, 0.45):
            self.rect(w * q, -h * 0.20, w * 0.62, h * 1.10, fill=shade(c, 0.96), outline=shade(c, 0.70))
        self.screws([(s * w * 0.90, v * h) for s in (1, -1) for v in (-0.88, -0.2, 0.45, 0.88)], 0.009)
        self.chips(20, 0.013, k=0.6)

    def d_tail(self):
        """Stop, reversing lamp, blackout marker."""
        self.rect(0, 0, self.W, self.H, fill=(28, 28, 27))
        for u, w, a, b in ((-0.24, 0.42, (188, 32, 26), (112, 16, 14)), (0.17, 0.28, (222, 220, 210), (160, 160, 150)), (0.41, 0.11, (70, 34, 30), (46, 20, 18))):
            self.gradient(self.W * u, 0, self.W * w, self.H * 0.66, a, b, 10)
            for k in range(5):
                v = self.H * (-0.28 + 0.56 * k / 4)
                self.line([(self.W * (u - w / 2), v), (self.W * (u + w / 2), v)], shade(b, 0.85), S * 0.8)

    def d_ramp_out(self):
        c = self.spec["c"]
        for x in (-0.54, 0.42):
            self.weld([(x, 0.66), (x, 1.76)])
        self.screws([(x, y) for x in (-0.65, 0.65) for y in np.arange(0.68, 1.60, 0.155)], 0.010)
        u, v = self.at1(0, 0.72)
        self.d_treadstrip(u, v, 1.0, 0.10)
        self.chips(50, 0.015, k=0.7)
        self.scuffs(40, 0.12, 1.12, 0.82)

    def d_treadstrip(self, u, v, w, h):
        c = shade(self.spec["c"], 0.84)
        self.rect(u, v, w, h, fill=c)
        for _ in range(int(w * h * 1400)):
            a, b = (self.rng.random(2) - 0.5) * (w, h)
            self.circle(u + a, v + b, 0.0035, fill=shade(c, 0.76 if self.rng.random() < 0.6 else 1.25))

    def d_ramp_in(self):
        c = self.spec["c"]
        u, v = self.at1(0, 1.28)
        self.rect(u, v, 1.10, 1.20, fill=(96, 98, 92))
        for k in range(9):
            y = v - 0.54 + 0.135 * k
            self.rect(u, y, 1.06, 0.026, fill=(58, 60, 56))
            self.line([(u - 0.53, y + 0.015), (u + 0.53, y + 0.015)], (142, 142, 134), S * 1.4)
        self.chips(16, 0.012, k=0.6)
        self.scuffs(50, 0.12, 1.08, 0.86)

    def d_door_out(self):
        c = self.spec["c"]
        self.field(-0.375, 0.880, 0.215, 1.800, k=0.74)
        self.chips(18, 0.013, k=0.7)
        self.rubbed(16, 0.05)

    def d_jerry(self):
        c = self.spec["c"]
        if self.W > 0.25 and self.H > 0.3:
            for s in (1, -1):
                self.line([(-self.W * 0.34, -s * self.H * 0.36), (self.W * 0.34, s * self.H * 0.36)], shade(c, 0.66), S * 3.4)
                self.line([(-self.W * 0.34, -s * self.H * 0.36 + 0.010), (self.W * 0.34, s * self.H * 0.36 + 0.010)], shade(c, 1.22), S * 1.6)
        self.chips(10, 0.012, k=0.7)

    def d_cable_lay(self):
        c = self.spec["c"]
        for k in range(int(self.W / 0.016)):
            u = -self.W / 2 + 0.016 * k
            self.line([(u, -self.H / 2), (u + 0.030, self.H / 2)], shade(c, 0.50), S * 1.2)

    def d_rust_pipe(self):
        self.mottle(140, 0.022, 0.60, 1.40)

    def d_wheel_disc(self):
        c = self.spec["c"]
        for u, _ in self.around(self.W / 20):
            self.bolt(u, -self.H * 0.30, 0.008)
        self.line([(-self.W / 2, self.H * 0.10), (self.W / 2, self.H * 0.10)], shade(c, 0.60), S * 2)
        self.chips(30, 0.010, k=0.7)

    # inside

    def d_hazard(self):
        w = 0.040
        for k in range(-2, int((self.W + self.H) / w) + 2):
            if k % 2:
                u = -self.W / 2 + k * w
                self.poly([(u, -self.H / 2), (u + w, -self.H / 2), (u + w - self.H, self.H / 2), (u - self.H, self.H / 2)], (34, 34, 32))

    def d_liner(self):
        """Welded panels, spall-coat stipple, fixing studs."""
        c = self.spec["c"]
        for u in np.arange(-self.W / 2 + 0.36, self.W / 2 - 0.1, 0.72):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.78), S * 1.6)
            for v in np.arange(-self.H / 2 + 0.10, self.H / 2, 0.22):
                self.bolt(u + 0.030, v, 0.007)
        self.scuffs(int(10 + 24 * self.W * self.H), 0.10, 1.04, 0.86)

    def d_shelf(self):
        self.d_edgebolts(0.030, 0.24, 0.007)
        self.scuffs(50, 0.12, 1.08, 0.78)

    def d_bulkhead(self):
        self.field(-0.660, 0.620, -0.110, 1.120, k=0.74)
        self.screws([(x, y) for x in (-0.63, -0.14) for y in (0.65, 0.87, 1.09)], 0.009)
        self.scuffs(30, 0.10, 1.04, 0.86)

    def d_ceiling(self):
        c = self.spec["c"]
        for u in np.arange(-self.W / 2 + 0.3, self.W / 2, 0.6):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.84), S * 1.4)
        self.scuffs(20, 0.10, 1.04, 0.90)

    def d_display(self):
        """Dark screen in its bezel, soft keys down both sides."""
        w, h = self.W, self.H
        self.rect(0, 0, w * 0.70, h * 0.70, fill=(16, 24, 24), outline=(12, 12, 12), width=S * 2)
        self.poly([(-w * 0.33, h * 0.32), (-w * 0.12, h * 0.32), (-w * 0.26, -h * 0.32), (-w * 0.33, -h * 0.32)], (24, 35, 35))
        for s in (1, -1):
            for k in range(5):
                self.rect(s * w * 0.42, h * (0.26 - 0.13 * k), w * 0.060, h * 0.075, fill=(74, 76, 73), outline=(18, 18, 18))
        for k in range(6):
            self.rect(w * (-0.25 + 0.10 * k), -h * 0.43, w * 0.060, h * 0.060, fill=(74, 76, 73), outline=(18, 18, 18))

    def d_radio(self):
        c, w, h = self.spec["c"], self.W, self.H
        self.rect(0, 0, w * 0.94, h * 0.88, outline=shade(c, 0.6), width=S * 1.6)
        self.rect(-w * 0.16, h * 0.18, w * 0.34, h * 0.26, fill=(24, 34, 26), outline=(16, 16, 16))
        for k in range(3):
            self.d_knob(w * (0.12 + 0.13 * k), h * 0.18, min(w, h) * 0.10)
        self.d_keys(-w * 0.16, -h * 0.20, w * 0.34, h * 0.26, 2, 5)
        for u in (0.14, 0.32):
            self.circle(w * u, -h * 0.20, min(w, h) * 0.11, fill=(26, 26, 26), outline=(122, 122, 116), width=S * 2)
        self.screws([(a * w * 0.44, b * h * 0.38) for a in (1, -1) for b in (1, -1)], 0.007)

    def d_ammo_box(self):
        c = self.spec["c"]
        if min(self.W, self.H) > 0.12:
            self.rect(0, 0, self.W * 0.82, self.H * 0.70, outline=shade(c, 0.70), width=S * 1.8)
            self.chips(8, 0.008, k=0.7)

    def d_ring_bolts(self, n):
        for u, _ in self.around(self.W / n):
            self.bolt(u, 0, min(0.011, self.H * 0.18))

    def d_table(self):
        self.scuffs(120, 0.12, 1.20, 0.74)
        for u, _ in self.around(self.W / 16):
            self.bolt(u, -self.H * 0.36, 0.011)

    def d_cheek(self):
        self.d_edgebolts(0.022, 0.14, 0.008)
        self.chips(16, 0.010, k=0.7)

    def d_fins(self):
        c = self.spec["c"]
        for k in range(int(self.W / 0.020)):
            u = -self.W / 2 + 0.020 * (k + 0.5)
            self.line([(u, -self.H * 0.40), (u, self.H * 0.40)], shade(c, 0.58), S * 2)

    def d_tube_wear(self):
        self.scuffs(90, 0.08, 1.30, 0.80)

    def d_tube_cap(self):
        c = self.spec["c"]
        r = min(self.W, self.H) / 2
        self.circle(0, 0, r * 0.78, outline=shade(c, 0.62), width=S * 2)
        self.rect(0, 0, r * 1.1, r * 0.22, fill=shade(c, 0.74), outline=shade(c, 0.5))

    def d_tube_bands(self):
        for v in (-0.44, 0.44):
            self.rect(0, self.H * v, self.W, self.H * 0.09, fill=(160, 128, 88))
        for v in (-0.38, 0.38, 0.05):
            self.rect(0, self.H * v, self.W, 0.012, fill=(26, 25, 24))

    def d_mesh(self, *a):
        """Expanded metal."""
        c, p = self.spec["c"], 0.034
        self.rect(0, 0, self.W, self.H, fill=(38, 40, 38))
        for k in range(-int(self.H / p) - 2, int(self.W / p) + 3):
            for s in (1, -1):
                u = -self.W / 2 + k * p if s > 0 else self.W / 2 - k * p
                self.line([(u, -self.H / 2), (u + s * self.H, self.H / 2)], tuple(c), S * 2.4)
        self.rect(0, 0, self.W * 0.985, self.H * 0.985, outline=shade(c, 0.9), width=S * 3)

    def d_canvas(self):
        c = self.spec["c"]
        for _ in range(int(20 + 60 * self.W * self.H)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            a, w = (self.rng.random() - 0.5) * 0.9, 0.05 + 0.10 * self.rng.random()
            self.line([(u, v), (u + w * math.cos(a), v + w * math.sin(a))], shade(c, 0.80 if self.rng.random() < 0.6 else 1.14), S * 2)

    def d_aid_box(self):
        q = min(self.W, self.H)
        if q > 0.15:
            self.rect(0, 0, q * 0.62, q * 0.62, fill=(222, 220, 208))
            for w, h in ((0.50, 0.17), (0.17, 0.50)):
                self.rect(0, 0, q * w, q * h, fill=(176, 34, 30))


SOURCE = "2c2d6843"
KEEP = ("wheel_", "collider_wheel", "collider_vehicle_body", "hit_fuel", "socket_camera", "socket_center_of_mass", "socket_light", "socket_dismount_ramp")
INSIDE = ("interior", "steering_wheel", "pedal", "mortar")
PLATES = {"side": "side", "rear": "rear", "ramp": "ramp", "mortar_hatches": "hatch", "driver_hatch": "hatch", "cupola": "hatch"}
HIDDEN = {"gemrenderHidden": True}


def plate_of(node, asm, p, n):
    """Material of one outer triangle: its armour plate, or a fitting nobody can hit."""
    if node.startswith("wheel_"):
        return "paint"
    if node == "hull":
        if asm == "roof":
            return "paint_armor:front" if 0.33 < p[2] < 0.44 else "paint_armor:roof" if p[2] <= 0.33 else "paint_armor:deck"
        if asm == "nose":
            return "paint_armor:front" if p[2] > 3.39 else "paint_armor:lower_front"
        if asm == "tub":
            return "paint_armor:belly" if n[1] < -0.7 else "paint_armor:side"
        if asm in ("side", "rear"):
            return "paint_armor:" + asm
        return "paint_decor"
    return "paint_armor:" + PLATES[asm] if asm in PLATES else "paint_decor"


def turn(m, clip, node, stages, frames=25):
    """Channel of a clip about the node's x (or z) axis: stages [(axis, degrees, start s, end s)], the clip's length common to its channels."""
    axis, degrees, t0, t1, whole = stages
    t = np.linspace(0, whole, frames).astype("<f4")
    k = np.clip((t - t0) / (t1 - t0), 0, 1)
    a = np.radians(degrees) * (k * k * (3 - 2 * k)) / 2
    q = np.zeros((frames, 4), "<f4")
    q[:, axis], q[:, 3] = np.sin(a), np.cos(a)
    i, j = m.accessor(t.reshape(-1, 1), 5126, "SCALAR", None, True), m.accessor(q, 5126, "VEC4", None)
    for v in (i, j):
        m.doc["bufferViews"][m.doc["accessors"][v]["bufferView"]].pop("target", None)
    anims = m.doc["animations"]
    a = next((x for x in anims if x["name"] == clip), None)
    if a is None:
        a = {"name": clip, "samplers": [], "channels": []}
        anims.append(a)
    a["samplers"].append({"input": i, "interpolation": "LINEAR", "output": j})
    a["channels"].append({"sampler": len(a["samplers"]) - 1, "target": {"node": m.index[node], "path": "rotation"}})


def assemble(work, info, inner):
    raw = os.path.join(work, "source.glb")
    with open(raw, "wb") as f:
        f.write(subprocess.run(["git", "show", SOURCE + ":src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/ground/m1129/m1129.glb"], cwd=P.ROOT, check=True, capture_output=True).stdout)
    m = Z.Model(raw)
    doc = m.doc
    # its running gear, collision boxes and lamps stay
    old = doc["nodes"]
    keep = [0] + [i for i, o in enumerate(old) if i and o["name"].startswith(KEEP)]
    at_ = {i: k for k, i in enumerate(keep)}
    doc["nodes"] = [old[i] for i in keep]
    for o in doc["nodes"]:
        if "children" in o:
            o["children"] = [at_[c] for c in o["children"] if c in at_]
            if not o["children"]:
                o.pop("children")
        if o["name"].startswith("wheel_"):
            o.pop("mesh")
    doc["animations"] = []
    tex = {"baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 1.0}
    doc.update(images=[{"mimeType": "image/png", "name": q, "extras": {"resourceLocation": SHEET % q}} for q in (NAME, NAME + "_interior")], samplers=[{"magFilter": 9728, "minFilter": 9728}], textures=[{"sampler": 0, "source": k} for k in (0, 1)])
    names = ["paint", "paint_decor", "interior_decor"] + ["paint_armor:" + k for k in ("side", "rear", "ramp", "hatch", "front", "roof", "deck", "lower_front", "belly")]
    doc["materials"] = [{"name": k, "alphaMode": "MASK", "alphaCutoff": 0.5, "pbrMetallicRoughness": dict(tex)} for k in names]
    # mortar: a hit surface => no decor
    doc["materials"] += [{"name": "mortar", "alphaMode": "MASK", "alphaCutoff": 0.5, "pbrMetallicRoughness": dict(tex, baseColorTexture={"index": 1})}]
    doc["materials"][2]["pbrMetallicRoughness"] = dict(tex, baseColorTexture={"index": 1})
    doc["materials"].append({"name": "dash_decor", "doubleSided": True, "alphaMode": "OPAQUE", "extras": {"textureSlot": "screen_dash"}, "pbrMetallicRoughness": {"baseColorFactor": [0.02, 0.02, 0.02, 1], "metallicFactor": 0, "roughnessFactor": 0.5}})
    m.index = {o["name"]: i for i, o in enumerate(doc["nodes"])}
    m.worlds, m.names = Z.worlds_of(doc), [q["name"] for q in doc["materials"]]

    def at(name, q, parent=None, base=(0, 0, 0), **extras):
        Q.child(m, name, parent, translation=[float(a - b) for a, b in zip(q, base)], **({"extras": extras} if extras else {}))
    piv, role = inner["pivots"], B.ROLE
    for name in ("hull", "interior"):
        Q.child(m, name)
    a = math.radians(-inner["lean"]) / 2
    Q.child(m, "steering_column", translation=piv["steering_wheel"], rotation=[math.sin(a), 0.0, 0.0, math.cos(a)])
    Q.child(m, "steering_wheel", "steering_column")
    for name in ("pedal_throttle", "pedal_brake"):
        at(name, piv[name])
    # hatches, ramp
    dh, ch, rd = (0.460, 1.990, 1.155), (-0.544, 2.255, -0.780), (0.0, 0.590, -3.030)
    for part, q in (("driver_hatch", dh), ("cupola_hatch", ch), ("ramp", rd), ("hatches", (0.0, 2.200, -1.944))):
        at(part, q, **role("part", part))
    at("driver_hatch_lid", dh)
    at("cupola_hatch_lid", ch)
    at("ramp_door", rd)
    for e, s in (("l", 1), ("r", -1)):
        q, f = (s * 0.754, 2.212, -1.944), (s * 0.374, 2.226, -1.944)
        at("hatch_" + e, q)
        at("hatch_%s_fold" % e, f, "hatch_" + e, q)
        turn(m, "hatches", "hatch_" + e, (2, -s * 112, 0.0 if s > 0 else 0.25, 1.25 if s > 0 else 1.5, 1.5))
        turn(m, "hatches", "hatch_%s_fold" % e, (2, -s * 48, 0.4 if s > 0 else 0.65, 1.25 if s > 0 else 1.5, 1.5))
    turn(m, "driver_hatch", "driver_hatch_lid", (0, -112, 0.0, 0.9, 0.9))
    turn(m, "cupola_hatch", "cupola_hatch_lid", (0, -105, 0.0, 0.9, 0.9))
    turn(m, "ramp", "ramp_door", (0, -112, 0.0, 2.2, 2.2))
    # roof gun: turns about the cupola
    g = (-0.544, 2.160, -0.390)
    at("mg", g, **role("part", "mg", combinedassault={"system": "turret"}))
    at("mg_ring", g, "mg", g)
    at("mg_pitch", (g[0], g[1] + 0.430, g[2] + 0.478), "mg", g, **role("pitch", "mg", combinedassault={"x_rot_min": -50.0, "x_rot_max": 8.0}))
    for kind in ("seat", "view"):
        at("socket_%s_mg" % kind, (g[0], g[1] + 0.580, g[2] - 0.130), "mg", g, **role(kind, "mg", **HIDDEN))
    # mortar
    c = (0.0, 1.130, -1.922)
    at("mortar", c, **role("part", "mortar"))
    at("mortar_tube", c, "mortar", c, **role("pitch", "mortar", combinedassault={"x_rot_min": -85, "x_rot_max": -45}))
    Q.child(m, "socket_bolt_mortar_0", "mortar_tube", translation=[0.0, 0.0, -0.250], scale=[1.0, 1.0, 1.31], extras=role("bolt", "mortar", **HIDDEN, combinedassault={"index": 0}))
    eyes = {"mortar": (-0.470, 1.865, -2.560), "loader": (0.470, 1.865, -2.560), "commander": (-0.560, 1.865, -0.360), "driver": tuple(inner["eye"]), "driver_out": (0.460, 2.260, 1.440)}
    for part, q in eyes.items():
        for kind in ("seat", "view"):
            at("socket_%s_%s" % (kind, part), q, **role(kind, part, **HIDDEN))
    at("socket_sight_driver", (0.460, 1.935, 1.960), **role("sight", "driver", **HIDDEN))
    at("socket_sight_commander", (g[0], 2.440, g[2] + 0.560), **role("sight", "commander", **HIDDEN))
    at("socket_sight_mortar", (0.0, 2.950, -1.922), "mortar", c, **role("sight", "mortar", **HIDDEN))   # clears the open doors
    limb = lambda kind, side: role(kind, "driver", **HIDDEN, combinedassault={kind: side})
    w = np.array(piv["steering_wheel"])
    # the wheel's node stands upright in its column: x across, y along the shaft
    for e, side, s in (("l", "left", 1), ("r", "right", -1)):
        Q.child(m, "hand_wheel_" + e, "steering_wheel", translation=[s * 0.1304, 0.0, -0.0753], extras=limb("hand", side))
    pedal_feet.place(doc, NAME)
    m.index, m.worlds = {o["name"]: i for i, o in enumerate(doc["nodes"])}, Z.worlds_of(doc)
    # what a hand reaches for
    at("handle_driver_hatch", (0.460, 2.000, 1.700), "driver_hatch_lid", dh)
    at("handle_driver_hatch_in", (0.460, 1.840, 1.700), "driver_hatch_lid", dh)
    at("handle_cupola_hatch", (-0.544, 2.330, -0.200), "cupola_hatch_lid", ch)
    at("handle_cupola_hatch_in", (-0.544, 2.190, -0.200), "cupola_hatch_lid", ch)
    at("handle_ramp", (-0.300, 1.330, -3.200), "ramp_door", rd)
    at("handle_ramp_in", (0.690, 1.420, -2.900))
    at("handle_hatches", (0.900, 2.260, -3.000))
    at("handle_hatches_in", (0.780, 2.000, -2.900))
    at("enter_rear", (0.0, 1.300, -2.900))
    at("enter_driver", (0.460, 1.880, 1.500))
    at("enter_cupola", (-0.544, 2.150, -0.390))
    for e, s in (("l", 1), ("r", -1)):
        for kind, down in (("head", 3.0), ("high", 1.0)):
            Q.child(m, "socket_light_%s_%s" % (kind, e), **B.lamp(s * 0.826, 1.580, 3.270, kind, down=down))
        Q.child(m, "socket_light_brake_" + e, **B.lamp(s * 1.030, 1.335, -3.215, "brake", True))
        Q.child(m, "socket_light_reverse_" + e, **B.lamp(s * 0.909, 1.335, -3.215, "reverse", True))
    Q.child(m, "screen_dash")
    m.worlds = Z.worlds_of(doc)

    for folder, sheet in ((work, info["sheet"]), (os.path.join(work, "inner"), inner["sheet"])):
        write(m, folder, sheet)
    pos, nrm, uv = [], [], []
    for q in inner["screens"]["dash"]:
        u0, v0, u1, v1 = q["uv"]
        c, t = q["at"], [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
        for i in (0, 3, 2, 0, 2, 1):
            pos.append(c[i]), nrm.append(q["n"]), uv.append(t[i])
    m.write("screen_dash", {"dash_decor": (np.array(pos), np.array(nrm), np.array(uv))})
    for node, parent, name, c in (("collider_mortar", "mortar", "mortar 0", C.block((-0.230, 0.610, -2.180), (0.230, 1.150, -1.660))),
                                  ("collider_mortar_tube", "mortar_tube", "mortar_tube 0", C.block((-0.090, 1.040, -2.400), (0.090, 1.220, -0.870))),
                                  ("collider_mg", "mg", "mg 0", C.block((-0.600, 2.340, 0.040), (-0.488, 2.530, 0.130)))):
        Q.child(m, node, parent, extras=role("collider", **HIDDEN, combinedassault={"name": name}))
        C.solid(m, node, c)
    Q.tidy(m)
    return m


def write(m, folder, sheet):
    data = np.load(os.path.join(folder, "mesh.npz"))
    with open(os.path.join(folder, "parts.json")) as f:
        parts = json.load(f)
    parts = parts if isinstance(parts, dict) else dict(enumerate(parts))
    asm_of = {int(k): v["asm"] for k, v in parts.items()}
    size, tall = sheet
    alias = {"driver_hatch": "driver_hatch_lid", "cupola_hatch": "cupola_hatch_lid"}
    for name in sorted(k[:-2] for k in data.files if k.endswith("|p")):
        i = data[name + "|i"]
        n = data[name + "|n"][i]
        p, n, t = data[name + "|p"][i], n / np.linalg.norm(n, axis=1, keepdims=True), data[name + "|t"][i] * (1.0, size / tall)
        if name.startswith(INSIDE):
            rows = {"mortar" if name.startswith("mortar") else "interior_decor": (p, n, t)}
        else:
            mats = np.array([plate_of(name, asm_of[int(k)], p[3 * j:3 * j + 3].mean(0), n[3 * j:3 * j + 3].mean(0)) for j, k in enumerate(data[name + "|c"])])
            rows = {q: tuple(v[np.repeat(mats == q, 3)] for v in (p, n, t)) for q in sorted(set(mats))}
        m.write(alias.get(name, name), rows)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    with open(os.path.join(args.work, "outer.json")) as f:
        info = json.load(f)
    with open(os.path.join(args.work, "inner", "outer.json")) as f:
        inner = json.load(f)
    P.Canvas = U.Canvas = Canvas
    texture = os.path.join(args.out or os.path.join(P.PACK, "textures/ground", NAME), NAME + ".png")
    path = os.path.join(args.out or os.path.join(P.PACK, "models/ground", NAME), NAME + ".glb")
    Image.fromarray(U.painted(args.work, args.font, info), "RGBA").save(texture, optimize=True)
    Image.fromarray(U.painted(os.path.join(args.work, "inner"), args.font, inner), "RGBA").save(texture[:-4] + "_interior.png", optimize=True)
    m = assemble(args.work, info, inner)
    P.glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    if not args.out:
        sheet = os.path.relpath(texture, P.ROOT).replace(os.sep, "/")
        for tool in (["paint_layers.py", "mask", sheet, "#545B41"], ["damage_textures.py", sheet], ["damage_textures.py", sheet[:-4] + "_interior.png"]):
            subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", tool[0]), *tool[1:]], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

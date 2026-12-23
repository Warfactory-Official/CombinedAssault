#!/usr/bin/env python3
"""Paint the Ka-52 built by model_ka52.py; write its GLB and sheet.

    python3 tools/internal/ka52_paint.py <work dir> [--out dir] [--font file.ttf]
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
import m1129_paint as M  # noqa: E402
import truck_paint as Q  # noqa: E402
import tunnelbore_paint as B  # noqa: E402
import ural_paint as U  # noqa: E402
import rotor_blades  # noqa: E402
from truck_paint import S, mix, shade  # noqa: E402

GREY = (120, 123, 126)
NAME = "ka52"
SHEET = "combinedassault:textures/aircraft/ka52/ka52.png"
BARE = (142, 146, 150)


class Canvas(M.Canvas):

    def rivets(self, q, pitch=0.040, side=0.016, r=0.0036):
        c = self.spec["c"]
        for (u0, v0), (u1, v1) in zip(q, q[1:]):
            w = math.hypot(u1 - u0, v1 - v0)
            if w < 1e-6:
                continue
            nx, ny = -(v1 - v0) / w * side, (u1 - u0) / w * side
            for i in range(int(w / pitch)):
                t = (i + 0.5) * pitch / w
                for k in (1, -1):
                    u, v = u0 + (u1 - u0) * t + nx * k, v0 + (v1 - v0) * t + ny * k
                    self.circle(u, v - 0.001, r * 1.25, fill=shade(c, 0.74))
                    self.circle(u, v, r, fill=shade(c, 1.14))

    def joint(self, q, k=0.56, width=1.7):
        c = self.spec["c"]
        self.line([(u, v - 0.005) for u, v in q], shade(c, 1.13), S)
        self.line(q, shade(c, k), S * width)

    def d_joints(self, rows, doors):
        for r in rows:
            q = self.at(r)
            self.joint(q)
            self.rivets(q)
        for r in doors:
            q = self.at(r)
            c = self.spec["c"]
            self.poly(q, shade(c, 1.045))
            self.joint(q, 0.46, 2.2)
            mid = np.mean(q, axis=0)
            for u, v in self.along(q, 0.11):
                p = np.array((u, v)) + (mid - (u, v)) * 0.10
                self.circle(*p, 0.0085, fill=shade(c, 0.72))
                self.circle(*p, 0.0062, fill=mix(c, BARE, 0.6))
                self.line([(p[0] - 0.004, p[1]), (p[0] + 0.004, p[1])], shade(c, 0.5), S)
        self.wear(9)

    @staticmethod
    def along(q, pitch):
        out = []
        for (u0, v0), (u1, v1) in zip(q, q[1:]):
            n = max(1, round(math.hypot(u1 - u0, v1 - v0) / pitch))
            out += [(u0 + (u1 - u0) * (i + 0.5) / n, v0 + (v1 - v0) * (i + 0.5) / n) for i in range(n)]
        return out

    def wear(self, per):
        """Chips to bare metal, rubbed paint, thin run marks."""
        area = self.W * self.H
        self.scuffs(int(4 + per * area), 0.14, 1.09, 0.90)
        self.chips(int(2 + per * 0.8 * area), 0.009, c=BARE, k=0.5)

    def cross_joints(self, us=(), vs=(), rivets=True):
        for u in us:
            q = [(self.W * u, -self.H / 2), (self.W * u, self.H / 2)]
            self.joint(q)
            if rivets:
                self.rivets(q)
        for v in vs:
            q = [(-self.W / 2, self.H * v), (self.W / 2, self.H * v)]
            self.joint(q)
            if rivets:
                self.rivets(q)

    def d_radome(self):
        c = self.spec["c"]
        self.line([(-self.W / 2, -self.H / 2 + 0.030), (self.W / 2, -self.H / 2 + 0.030)], shade(c, 0.60), S * 2)
        for u, _ in self.around(0.085):
            self.circle(u, -self.H / 2 + 0.050, 0.0065, fill=shade(c, 0.66))
        self.scuffs(46, 0.12, 1.08, 0.90)

    def d_door_skin(self):
        self.wear(26)

    def d_bay_wall(self):
        c = self.spec["c"]
        for u in np.arange(-self.W / 2 + 0.14, self.W / 2, 0.17):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.62), S * 2)
            self.line([(u + 0.008, -self.H / 2), (u + 0.008, self.H / 2)], shade(c, 1.24), S)
        self.scuffs(24, 0.08, 1.15, 0.7)

    def d_hose(self):
        c = self.spec["c"]
        for u in np.arange(-self.W / 2, self.W / 2, 0.016):
            self.line([(u, -self.H / 2), (u + 0.010, self.H / 2)], shade(c, 0.70), S)
        for q in (-0.30, 0.18):
            self.rect(self.W * q, 0, 0.030, self.H, fill=(172, 160, 120))

    def d_chute(self):
        c = self.spec["c"]
        for v in np.arange(-self.H / 2, self.H / 2, 0.022):
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.55), S * 1.8)
            self.line([(-self.W / 2, v + 0.007), (self.W / 2, v + 0.007)], shade(c, 1.25), S)

    def d_sleeve(self):
        c = self.spec["c"]
        for q in (-0.40, -0.10, 0.20, 0.42):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.60), S * 2)
        self.chips(20, 0.007, c=BARE, k=0.6)

    def d_nacelle(self, *a):
        self.cross_joints(vs=(-0.42, -0.20, 0.10, 0.30))
        for u in (-0.36, -0.12, 0.13, 0.37):
            q = [(self.W * u, -self.H * 0.42), (self.W * u, self.H * 0.30)]
            self.joint(q)
        c = self.spec["c"]
        for u in (-0.24, 0.25):                                # latches of the cowls
            for v in (-0.36, -0.26, -0.05, 0.05):
                self.rect(self.W * u, self.H * v, 0.050, 0.022, fill=shade(c, 0.80), outline=shade(c, 0.5))
        self.wear(9)

    def d_separator(self):
        c = self.spec["c"]
        self.line([(-self.W / 2, self.H * 0.05), (self.W / 2, self.H * 0.05)], shade(c, 0.6), S * 2)
        for u, _ in self.around(0.10):
            self.circle(u, self.H * 0.05 + 0.018, 0.0055, fill=shade(c, 1.5))
        self.scuffs(20, 0.07, 1.4, 0.8)

    def d_scorched(self):
        """Heat colours towards the mouth, u along the pipe."""
        for k in range(24):
            t = k / 23
            c = mix(mix((108, 104, 100), (104, 86, 70), min(1, t * 2)), (50, 46, 52), max(0, t * 2 - 1))
            self.rect(-self.W / 2 + self.W * (k + 0.5) / 24, 0, self.W / 24 * 1.1, self.H, fill=c)
        self.mottle(120, 0.018, 0.82, 1.18)
        for q in (-0.2, 0.12):
            self.line([(self.W * q, -self.H / 2), (self.W * q, self.H / 2)], (62, 54, 48), S * 1.8)

    def d_fairing(self):
        self.cross_joints(vs=(-0.30, 0.0, 0.26), us=(-0.25, 0.0, 0.25))
        self.wear(10)

    def d_slats(self, n):
        c = self.spec["c"]
        w, h = self.W * 0.86, self.H * 0.86
        self.rect(0, 0, w, h, fill=(18, 19, 20), outline=shade(c, 1.25))
        for k in range(n):
            v = -h / 2 + h * (k + 0.5) / n
            self.rect(0, v, w * 0.96, h / n * 0.46, fill=shade(c, 1.12))

    def d_wing(self):
        """u round the section, v out along the span."""
        self.cross_joints(vs=(-0.30, 0.0, 0.28), us=(-0.40, -0.18, 0.18, 0.40))
        self.wear(9)

    def d_tip_pod(self):
        self.cross_joints(vs=(-0.30, 0.10, 0.34), us=(-0.25, 0.25))
        self.wear(20)

    def d_flare_cells(self, a, b):
        w, h = self.W * 0.90, self.H * 0.90
        self.rect(0, 0, w, h, fill=(44, 46, 48), outline=(120, 122, 122))
        r = min(w / a, h / b) * 0.40
        for i in range(a):
            for j in range(b):
                self.circle(-w / 2 + w * (i + 0.5) / a, -h / 2 + h * (j + 0.5) / b, r, fill=(150, 150, 142), outline=(20, 20, 20), width=S)

    def d_tube_bands(self):
        c = self.spec["c"]
        for q in (-0.44, -0.18, 0.12, 0.40):
            self.rect(0, self.H * q, self.W, 0.030, fill=shade(c, 0.76))
            self.line([(-self.W / 2, self.H * q + 0.017), (self.W / 2, self.H * q + 0.017)], shade(c, 1.2), S)
        self.scuffs(26, 0.10, 1.12, 0.84)
        self.chips(16, 0.008, c=BARE, k=0.5)

    def d_cap_rings(self):
        c = self.spec["c"]
        for q in (0.10, 0.26):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.62), S * 1.6)

    def d_fin(self):
        """u round the section from the trailing edge, v upwards."""
        self.cross_joints(vs=(-0.18, 0.08, 0.34))
        for u in (-0.38, 0.38):                                # hinge line of the rudder
            q = [(self.W * u * 0.80, -self.H * 0.22), (self.W * u, self.H * 0.46)]
            self.joint(q, 0.36, 3.0)
        self.wear(10)

    def d_stabiliser(self):
        self.cross_joints(vs=(-0.16, 0.22), us=(-0.36, 0.36))
        self.wear(12)

    def d_endplate(self):
        self.cross_joints(vs=(0.0,))
        self.d_edgebolts(0.05, 0.09, 0.005)
        self.wear(14)

    def d_ball(self):
        c = self.spec["c"]
        for u in (-0.25, 0.25):
            self.line([(self.W * u, -self.H / 2), (self.W * u, self.H / 2)], shade(c, 0.6), S * 1.6)
        for v in (-0.34, 0.34):
            for u, _ in self.around(0.055):
                self.circle(u, self.H * v, 0.0045, fill=shade(c, 1.5))

    def d_grooves3(self):
        for q in (-0.30, 0.0, 0.30):
            self.rect(0, self.H * q, self.W, self.H * 0.055, fill=(18, 18, 18))
        self.scuffs(20, 0.06, 1.35, 0.8)

    def d_ring_bolts(self, pitch):
        c = self.spec["c"]
        for u, _ in self.around(pitch):
            self.bolt(u, 0, min(0.010, self.H * 0.20))
        self.scuffs(8, 0.05, 1.15, 0.8)

    def d_rotor_blade2(self):
        c = tuple(self.spec["c"])
        for k in range(170):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.line([(u, v), (u + 0.008, v + 0.20 * self.rng.random())], shade(c, 0.84 + 0.36 * self.rng.random()), S * 1.2)
        u0 = -self.W / 2 + self.W * 0.465
        self.rect(u0, self.H * 0.12, self.W * 0.12, self.H * 0.74, fill=(74, 75, 77))
        self.rect(u0, self.H * 0.42, self.W * 0.12, self.H * 0.15, fill=(116, 117, 117))
        self.rect(0, -self.H / 2 + 0.17, self.W, 0.20, fill=(200, 200, 192))
        self.rect(0, self.H / 2 - 0.30, self.W, 0.13, fill=(196, 152, 40))
        for q in (-0.28, -0.05, 0.18, 0.36):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.6), S)

    # cockpit

    def d_cockpit_tread(self):
        c = self.spec["c"]
        for v in np.arange(-self.H / 2, self.H / 2, 0.030):
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.78), S * 1.6)
        self.scuffs(50, 0.12, 1.3, 0.8)

    def d_ka_panel(self):
        """Half of the panel; its twin is a reflection."""
        c = self.spec["c"]
        for x in (0.150, 0.455, 0.742):
            self.line(self.at([(x, 1.10), (x, 1.61)]), shade(c, 0.55), S * 1.6)
        self.line(self.at([(0.0, 1.488), (0.90, 1.488)]), shade(c, 0.55), S * 1.4)
        self.screws([(x, y) for x in np.arange(0.05, 0.86, 0.10) for y in (1.118, 1.598)], 0.0045)
        for x0, k in ((0.21, 8), (0.52, 6)):                    # switch rows under the screens
            for i in range(k):
                self.switch(*self.at([(x0 + 0.028 * i, 1.185 if x0 < 0.4 else 1.160)])[0], (i * 5) % 3 != 0, 0.8)
        for i in range(4):
            for j in range(2):
                u, v = self.at([(0.520 + 0.046 * i, 1.532 + 0.034 * j)])[0]
                self.rect(u, v, 0.038, 0.024, fill=((62, 46, 16), (18, 46, 24), (38, 39, 40), (64, 22, 18))[(i + j) % 4], outline=(16, 16, 16))
        for x, y in ((0.780, 1.535), (0.830, 1.535)):
            self.d_knob(*self.at([(x, y)])[0], 0.016)

    def d_mfd_keys(self, w, h):
        self.rect(0, 0, w + 0.006, h + 0.006, fill=(6, 7, 8), outline=(82, 84, 86), width=S * 1.2)
        nu, nv = max(2, round(w / 0.030)), max(2, round(h / 0.030))
        b = 0.0135
        for k in range(nu):
            for s in (1, -1):
                self.rect(-w / 2 + w * (k + 0.5) / nu, s * (h / 2 + b), 0.016, 0.012, fill=(92, 94, 95), outline=(14, 14, 14))
        if w > 0.1:
            for k in range(nv):
                for s in (1, -1):
                    self.rect(s * (w / 2 + b), -h / 2 + h * (k + 0.5) / nv, 0.012, 0.016, fill=(92, 94, 95), outline=(14, 14, 14))

    def block(self, v, h, c=(36, 38, 40)):
        self.rect(0, v, self.W * 0.92, h, fill=c, outline=(92, 94, 95))

    def d_console_front(self):
        for q in (-0.30, 0.02, 0.32):
            self.block(self.H * q, self.H * 0.28)
        for i in range(5):
            for j in range(2):
                self.switch(-self.W * 0.34 + self.W * 0.17 * i, self.H * (0.27 + 0.10 * j), (i + j) % 2 == 0, 0.8)
        for i in range(4):
            u = -self.W * 0.30 + self.W * 0.20 * i
            self.circle(u, self.H * 0.06, 0.012, fill=(196, 160, 44) if i % 2 else (180, 44, 34), outline=(16, 16, 16))
            self.switch(u, -self.H * 0.04, i != 1, 0.8)
        self.d_keys(-self.W * 0.14, -self.H * 0.30, self.W * 0.46, self.H * 0.20, 4, 4)
        self.d_knob(self.W * 0.28, -self.H * 0.30, 0.016)

    def d_console_rear(self):
        for q in (-0.32, 0.0, 0.32):
            self.block(self.H * q, self.H * 0.29)
        self.rect(-self.W * 0.10, self.H * 0.36, self.W * 0.50, self.H * 0.10, fill=(18, 40, 26), outline=(84, 86, 86))
        for i in range(3):
            self.d_knob(-self.W * 0.28 + self.W * 0.28 * i, self.H * 0.25, 0.013)
        self.d_keys(0, 0, self.W * 0.66, self.H * 0.20, 4, 5)
        for i in range(4):
            self.switch(-self.W * 0.30 + self.W * 0.20 * i, -self.H * 0.27, i % 3 != 0, 0.9)
            self.circle(-self.W * 0.30 + self.W * 0.20 * i, -self.H * 0.38, 0.008, fill=((80, 170, 80), (214, 160, 50), (190, 60, 40), (80, 170, 80))[i])

    def d_side_box(self):
        w, h = self.W, self.H
        for q in (-0.32, 0.0, 0.32):
            self.rect(0, h * q, w * 0.88, h * 0.29, fill=(37, 39, 41), outline=(90, 92, 93))
            for i in range(3):
                self.d_knob(-w * 0.26 + w * 0.26 * i, h * (q + 0.07), 0.013)
                self.switch(-w * 0.26 + w * 0.26 * i, h * (q - 0.07), (i + int(q * 9)) % 2 == 0, 0.8)


# ------------------------------------------------------------------ the model

SOURCE = "6e6c6cf3"
INSIDE = ("interior", "stick", "collective", "pedal")
GONE = ("collider", "hit_fuel_1", "screen_", "missile", "stick", "body", "socket_seat", "socket_view", "socket_sight", "socket_bolt", "socket_light", "decoy", "igla", "auto_cannon", "gun", "sight")
HIDDEN = {"gemrenderHidden": True}


def material(node, asm, p):
    if "glass" in node:
        return "glass_armor:canopy"
    if node.startswith(INSIDE):
        return "interior_decor"
    if node == "body" and asm == "cockpit_skin" and 1.2 < p[2] < 3.45 and p[1] < 1.62:
        return "paint_armor:crew_tub"
    return "paint"


def hull8(rear, front):
    """Convex block between two cross sections (z, x0, x1, y0, y1)."""
    return [(x, y, q[0]) for q in (rear, front) for x, y in ((q[1], q[3]), (q[2], q[3]), (q[2], q[4]), (q[1], q[4]))]


def solids(m):
    mid = lambda z, w, a, b: (z, -w, w, a, b)
    rows = [hull8(mid(3.45, 1.00, 0.60, 1.80), mid(4.40, 0.88, 0.65, 1.60)), hull8(mid(4.40, 0.88, 0.65, 1.60), mid(5.24, 0.42, 0.86, 1.32)),
            hull8(mid(1.20, 1.00, 0.60, 1.76), mid(3.45, 1.00, 0.60, 1.76)), hull8(mid(1.20, 0.88, 1.76, 2.66), mid(2.55, 0.84, 1.76, 2.48)), hull8(mid(2.55, 0.84, 1.76, 2.48), mid(3.45, 0.70, 1.76, 1.84)),
            hull8(mid(-1.90, 0.90, 0.75, 2.66), mid(1.20, 0.98, 0.60, 2.70)), hull8(mid(-4.40, 0.60, 1.16, 2.38), mid(-1.90, 0.90, 0.75, 2.66)), hull8(mid(-8.15, 0.10, 1.80, 2.02), mid(-4.40, 0.60, 1.16, 2.38)),
            [(s * x, y, z) for x, y, z in ((-0.06, 2.0, -8.33), (0.06, 2.0, -8.33), (0.04, 4.24, -8.46), (-0.04, 4.24, -8.46), (-0.06, 2.0, -6.40), (0.06, 2.0, -6.40), (0.04, 4.24, -7.92), (-0.04, 4.24, -7.92)) for s in (1,)],
            hull8(mid(-1.60, 0.42, 2.60, 2.80), mid(1.10, 0.36, 2.60, 2.80))]
    side = [((-2.00, 0.90, 1.60, 1.75, 2.45), (1.55, 0.95, 1.70, 1.62, 2.64)), ((-0.86, 0.95, 3.60, 1.66, 1.86), (0.70, 0.95, 3.60, 1.66, 1.86)), ((-1.05, 3.57, 3.87, 1.52, 1.90), (1.02, 3.57, 3.87, 1.52, 1.89)),
            ((-1.26, 2.00, 2.40, 0.80, 1.70), (1.40, 2.00, 2.40, 0.80, 1.70)), ((-0.72, 2.85, 3.15, 1.17, 1.70), (1.02, 2.85, 3.15, 1.17, 1.45)), ((-5.82, 0.40, 1.72, 1.94, 2.10), (-4.72, 0.40, 1.72, 1.94, 2.10)),
            ((-5.86, 1.68, 1.76, 1.50, 2.56), (-4.76, 1.68, 1.76, 1.50, 2.56)), ((-1.26, 1.00, 1.44, 0.0, 1.30), (-0.54, 1.00, 1.44, 0.0, 1.30))]
    for a, b in side:
        rows.append(hull8(a, b))
        rows.append(hull8((a[0], -a[2], -a[1], a[3], a[4]), (b[0], -b[2], -b[1], b[3], b[4])))
    rows.append(hull8((3.42, -0.20, 0.20, 0.0, 0.62), (3.95, -0.20, 0.20, 0.0, 0.62)))
    for i, c in enumerate(rows):
        n = "collider_vehicle_body_%d" % i
        Q.child(m, n, extras=B.ROLE("collider", **HIDDEN, combinedassault={"name": "body %d" % i}))
        C.solid(m, n, c)
    for n, parent, name, c in (("collider_sighting_system_0", "sight", "sight 0", C.block((-0.26, 0.21, 3.97), (0.26, 0.60, 4.43))),
                               ("collider_auto_cannon_barrel_0", "gun", "gun 0", C.block((-1.13, 0.84, -0.90), (-0.88, 1.09, 0.95))),
                               ("collider_auto_cannon_barrel_1", "gun", "gun 1", C.block((-1.09, 0.90, 0.95), (-0.99, 1.00, 2.82)))):
        Q.child(m, n, parent, extras=B.ROLE("collider", **HIDDEN, combinedassault={"name": name}))
        C.solid(m, n, c)
    Q.child(m, "hit_fuel_1", extras={**HIDDEN, "combinedassaultRole": "hit", "combinedassault": {"system": "fuel", "unit": "FWD"}})
    C.solid(m, "hit_fuel_1", C.block((-0.20, 0.80, 0.15), (0.75, 1.55, 1.10)))


def assemble(work, info):
    raw = os.path.join(work, "source.glb")
    with open(raw, "wb") as f:
        f.write(subprocess.run(["git", "show", SOURCE + ":src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/aircraft/ka52/ka52.glb"], cwd=P.ROOT, check=True, capture_output=True).stdout)
    m = Z.Model(raw)
    doc = m.doc
    old = doc["nodes"]
    keep = [0] + [i for i, o in enumerate(old) if i and not o["name"].startswith(GONE)]
    at_ = {i: k for k, i in enumerate(keep)}
    doc["nodes"] = [old[i] for i in keep]
    for o in doc["nodes"]:
        if "children" in o:
            o["children"] = [at_[c] for c in o["children"] if c in at_]
            if not o["children"]:
                o.pop("children")
        if o["name"].startswith("rotor"):
            o.pop("mesh")
    doc["animations"] = []
    tex = {"baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 1.0}
    doc.update(images=[{"mimeType": "image/png", "name": NAME, "extras": {"resourceLocation": SHEET}}], samplers=[{"magFilter": 9728, "minFilter": 9728}], textures=[{"sampler": 0, "source": 0}])
    doc["materials"] = [{"name": k, "alphaMode": "MASK", "alphaCutoff": 0.5, "pbrMetallicRoughness": dict(tex)} for k in ("paint", "paint_armor:crew_tub", "interior_decor")]
    doc["materials"].append({"name": "glass_armor:canopy", "alphaMode": "BLEND", "doubleSided": True, "pbrMetallicRoughness": dict(tex)})
    for name in info["screens"]:
        doc["materials"].append({"name": "screen_" + name, "doubleSided": True, "alphaMode": "OPAQUE", "extras": {"textureSlot": "screen_" + name}, "pbrMetallicRoughness": {"baseColorFactor": [0.02, 0.02, 0.02, 1], "metallicFactor": 0, "roughnessFactor": 0.5}})
    m.index = {o["name"]: i for i, o in enumerate(doc["nodes"])}
    m.worlds, m.names = Z.worlds_of(doc), [q["name"] for q in doc["materials"]]
    role = B.ROLE

    def at(name, q, parent=None, base=(0, 0, 0), **extras):
        Q.child(m, name, parent, translation=[float(a - b) for a, b in zip(q, base)], **({"extras": extras} if extras else {}))
    for name in ("body", "interior", "glass"):
        Q.child(m, name)
    piv = info["pivots"]
    for name, q in piv.items():
        at(name, q)
    # doors: the hinge follows the roof's fall
    h, tilt = info["hinge"], math.atan(-info["hinge_drop"]) / 2
    for part, s in (("pilot_door", 1), ("cpg_door", -1)):
        q = (s * h[0], h[1], h[2])
        at(part, q, **role("part", part))
        doc["nodes"][m.index[part]]["rotation"] = [math.sin(tilt), 0.0, 0.0, math.cos(tilt)]
        Q.child(m, part + "_lid", part)
        M.turn(m, part, part + "_lid", (2, s * 66, 0.0, 1.4, 1.4))
        for name, p in (("handle_%s" % part, (s * 1.030, 1.660, 2.020)), ("handle_%s_in" % part, (s * 0.900, 1.670, 2.020))):
            Q.child(m, name, part + "_lid")
            i = m.index[name]
            w = np.linalg.inv(m.worlds[name][1])
            doc["nodes"][i]["translation"] = [float(c) for c in (w @ np.array((*p, 1.0)))[:3]]
        at("enter_" + part, (s * 0.780, 1.700, 1.950))
        at("socket_dismount_" + part, (s * 1.900, 0.100, 1.950), **role("dismount", part, **HIDDEN))
    m.worlds = Z.worlds_of(doc)
    e, g = info["sight"], info["gun"]
    at("sight", e, **role("part", "sighting_system", combinedassault={"x_rot_min": -13, "x_rot_max": 45, "y_rot_min": -90, "y_rot_max": 90}))
    at("sight_up", e, "sight", e)
    at("socket_sight_sighting_system", (0.0, e[1] - 0.100, e[2] + 0.350), "sight", e, **role("sight", "sighting_system", **HIDDEN))
    at("socket_bolt_sighting_system_0", e, "sight_up", e, **role("bolt", "sighting_system", **HIDDEN, combinedassault={"index": 0}))
    at("auto_cannon", g, **role("part", "auto_cannon", combinedassault={"system": "barrel", "y_rot_min": -3, "y_rot_max": 6}))
    at("gun", g, **role("pitch", "auto_cannon", combinedassault={"system": "barrel", "x_rot_min": -30, "x_rot_max": 0}))
    at("socket_bolt_auto_cannon_0", (g[0], g[1], info["muzzle"]), "gun", g, **role("bolt", "auto_cannon", **HIDDEN, combinedassault={"index": 0}))
    for part, c, bolts in (("missile", (0.0, 1.095, 0.0), ((2.200, 1.095, 1.400), (-2.200, 1.095, 1.400))), ("igla", (0.0, 1.230, 0.0), ((3.000, 1.230, 1.020), (-3.000, 1.230, 1.020))),
                           ("decoy_flare", (0.0, 2.060, -4.020), ((0.560, 2.150, -4.020), (-0.560, 2.150, -4.020)))):
        at(part, c, **role("part", part))
        at(part + "_barrel", c, part, c, **role("pitch", part, combinedassault={"system": "barrel"}))
        for i, q in enumerate(bolts):
            at("socket_bolt_%s_%d" % (part, i), q, **role("bolt", part, **HIDDEN, combinedassault={"index": i}))
    for i in range(12):
        x, y = info["tubes"][i // 2]
        at("missile%d" % i, (x if i % 2 == 0 else -x, y, 1.360))
    x, y, z = info["eye"]
    for part, s in (("sighting_system", 1), ("seat2", -1)):
        for kind in ("seat", "view"):
            at("socket_%s_%s" % (kind, part), (s * x, y, z), **role(kind, part, **HIDDEN))
        limb = lambda kind, side: role(kind, part, **HIDDEN, combinedassault={kind: side})
        tail = "" if s > 0 else "_2"
        b = piv["stick" + tail]
        at("hand_stick" + tail, (b[0], b[1] + 0.540, b[2] - 0.050), "stick" + tail, b, **limb("hand", "right"))
        b = piv["collective" + tail]
        at("hand_collective" + tail, (b[0], b[1] + 0.250, b[2] + 0.385), "collective" + tail, b, **limb("hand", "left"))
        for name, o, side in (("pedal_l", 0.110, "left"), ("pedal_r", -0.110, "right")):
            b = piv[name]
            at("foot_%s%s" % (name, tail), (s * x + o, 0.880, 2.950), name, b, **limb("foot", side))
    turn = lambda deg, axis: [math.sin(math.radians(deg) / 2) if k == axis else 0.0 for k in range(3)] + [math.cos(math.radians(deg) / 2)]
    for name, q, r, extra in (("search", (0.0, 0.540, 2.950), turn(20, 0), {"kind": "search"}), ("nav_l", (3.890, 1.790, 0.420), turn(70, 1), {"kind": "nav", "color": "#ff1a1a"}),
                              ("nav_r", (-3.890, 1.790, 0.420), turn(-70, 1), {"kind": "nav", "color": "#1aff40"}), ("nav_tail", (0.0, 4.215, -8.500), [0.0, 1.0, 0.0, 0.0], {"kind": "nav"})):
        Q.child(m, "socket_light_" + name, translation=list(q), rotation=r, extras={"combinedassaultRole": "light", "combinedassault": extra, **HIDDEN})
    m.worlds = Z.worlds_of(doc)

    data = np.load(os.path.join(work, "mesh.npz"))
    with open(os.path.join(work, "parts.json")) as f:
        parts = json.load(f)
    parts = parts if isinstance(parts, dict) else dict(enumerate(parts))
    asm_of = {int(k): v["asm"] for k, v in parts.items()}
    size, tall = info["sheet"]
    alias = {"pilot_door": "pilot_door_lid", "cpg_door": "cpg_door_lid"}
    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    for name in built:
        if "@" in name:
            continue
        rows = {}
        for part in [name] + [b for b in built if b == name + "@glass"]:
            i = data[part + "|i"]
            n = data[part + "|n"][i]
            p, n, t = data[part + "|p"][i], n / np.linalg.norm(n, axis=1, keepdims=True), data[part + "|t"][i] * (1.0, size / tall)
            mats = np.array([material(part, asm_of[int(k)], p[3 * j:3 * j + 3].mean(0)) for j, k in enumerate(data[part + "|c"])])
            rows.update({q: tuple(v[np.repeat(mats == q, 3)] for v in (p, n, t)) for q in sorted(set(mats))})
        m.write(alias.get(name, name), rows)
    for name, quads in info["screens"].items():
        Q.child(m, "screen_" + name)
        pos, nrm, uv = [], [], []
        for q in quads:
            if "fan" in q:
                for i in range(len(q["fan"]) - 1):
                    tri = [(q["mid"], q["uvm"]), (q["fan"][i + 1], q["uvs"][i + 1]), (q["fan"][i], q["uvs"][i])]
                    for a, b in tri:
                        pos.append(a), nrm.append(q["n"]), uv.append(b)
                continue
            u0, v0, u1, v1 = q["uv"]
            c, t = q["at"], [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
            for i in (0, 3, 2, 0, 2, 1):
                pos.append(c[i]), nrm.append(q["n"]), uv.append(t[i])
        m.write("screen_" + name, {"screen_" + name: (np.array(pos), np.array(nrm), np.array(uv))})
    solids(m)
    Q.tidy(m)
    return m


def coverage(work, sheet):
    """Paint mask: the painted skin, wear and dirt left out."""
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    skin = np.zeros(sheet.shape[:2], bool)
    for isl in layout["islands"]:
        x, y, w, h = isl["rect"]
        w, h = (h, w) if isl["turned"] else (w, h)
        skin[y:y + h, x:x + w] = bool(isl["paint"].get("body"))
    rgb, grey = sheet[..., :3].astype(np.float64), np.array(GREY, float)
    off = np.linalg.norm(rgb / np.maximum(rgb.sum(2, keepdims=True), 1) - grey / grey.sum(), axis=2)
    ramp = lambda v, a, b: (lambda t: t * t * (3 - 2 * t))(np.clip((v - a) / (b - a), 0, 1))
    mask = np.zeros_like(sheet)
    mask[..., :3] = GREY
    mask[..., 3] = 255 * (skin & (sheet[..., 3] == 255)) * (1 - ramp(off, 0.018, 0.04)) * ramp(rgb.mean(2) / 255, 0.12, 0.22)
    print("  paint coverage %.3f" % (mask[..., 3].mean() / 255))
    return mask


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    with open(os.path.join(args.work, "outer.json")) as f:
        info = json.load(f)
    P.Canvas = U.Canvas = Canvas
    U.RUST, U.DUST = np.array((46, 48, 52), np.float32), np.array((112, 112, 108), np.float32)       # soot and oil, no rust
    texture = os.path.join(args.out or os.path.join(P.PACK, "textures/aircraft", NAME), NAME + ".png")
    path = os.path.join(args.out or os.path.join(P.PACK, "models/aircraft", NAME), NAME + ".glb")
    for q in (texture, path):
        os.makedirs(os.path.dirname(q), exist_ok=True)
    painted = U.painted(args.work, args.font, info)
    Image.fromarray(painted, "RGBA").save(texture, optimize=True)
    Image.fromarray(coverage(args.work, painted), "RGBA").save(texture[:-4] + "_paint.png", optimize=True)
    m = assemble(args.work, info)
    P.glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    rotor_blades.split(path)
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    if not args.out:
        sheet = os.path.relpath(texture, P.ROOT).replace(os.sep, "/")
        subprocess.run([sys.executable, os.path.join(P.ROOT, "tools/damage_textures.py"), sheet], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Paint the M142 built by model_m142.py and put it together on the old model's wheels, launcher frames, pod stations and seats.

    python3 tools/internal/m142_paint.py <work dir> [--out dir] [--font file.ttf]

Panels are drawn in the coordinates they were cut in (m142_shape.py); weathering and the rest of the drawing kit are ural_paint.py's.
"""
import argparse
import copy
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
import m142_dash  # noqa: E402
import m142_shape as U  # noqa: E402
import truck_paint as Q  # noqa: E402
import ural_paint as R  # noqa: E402
from truck_paint import S, mix, shade  # noqa: E402

NAME = "m142"
D = m142_dash.D
Z.D = D                                     # the dial faces at rest are drawn from this truck's tables
R.RUST = np.array((94, 76, 54), np.float32)      # armour paint wears to its primer, it does not rust through
STENCIL, PALE, DARK = (24, 26, 22), (214, 212, 198), (20, 21, 19)


class Canvas(R.Canvas):

    # ---------------------------------------------------------------- helpers

    def weld(self, pts, k=0.80):
        self.line(self.at(pts), shade(self.spec["c"], k), S * 1.6)
        self.line([(u, v - 0.004) for u, v in self.at(pts)], shade(self.spec["c"], 1.14), S)

    def mesh(self, u, v, w, h, pitch=0.013):
        """Expanded metal in an opening."""
        c = self.spec["c"]
        self.rect(u, v, w, h, fill=(18, 19, 17), outline=shade(c, 0.62), width=S * 1.6)
        n = int((w + h) / pitch)
        for k in range(n):
            t = -w / 2 - h + (k + 0.5) * pitch * 1.0
            for s in (1, -1):
                a, b = max(-w / 2, t), min(w / 2, t + h)
                if b > a:
                    self.line([(u + s * a, v - h / 2 + (a - t)), (u + s * b, v - h / 2 + (b - t))], shade(c, 0.92), S * 1.0)

    def rivet_row(self, a, b, pitch=0.045, r=0.0052):
        (u0, v0), (u1, v1) = a, b
        n = max(1, int(math.hypot(u1 - u0, v1 - v0) / pitch))
        c = self.spec["c"]
        for k in range(n + 1):
            u, v = u0 + (u1 - u0) * k / n, v0 + (v1 - v0) * k / n
            self.circle(u, v, r, fill=shade(c, 1.26), outline=shade(c, 0.50))

    def frame_rivets(self, inset=0.018, pitch=0.045):
        w, h = self.W / 2 - inset, self.H / 2 - inset
        for a, b in (((-w, -h), (w, -h)), ((w, -h), (w, h)), ((w, h), (-w, h)), ((-w, h), (-w, -h))):
            self.rivet_row(a, b, pitch)

    def hatch_door(self, u, v, w, h, lock=True):
        """Riveted access door: gap, pressed edge, lock."""
        c = self.spec["c"]
        self.rect(u, v, w, h, outline=shade(c, 0.34), width=S * 2.8)
        self.rect(u, v, w - 0.020, h - 0.020, outline=shade(c, 1.24), width=S * 1.4)
        self.rect(u, v, w - 0.070, h - 0.070, outline=shade(c, 0.78), width=S * 1.4)
        if lock:
            q = u - w / 2 + 0.034
            self.rect(q, v + 0.01, 0.030, 0.044, fill=shade(c, 0.78), outline=shade(c, 0.5), width=S * 1.2)
            self.circle(q, v - 0.050, 0.008, fill=(30, 31, 28), outline=shade(c, 1.3))

    # ---------------------------------------------------------------- cab

    def d_cab_front(self):
        for y, k in ((2.112, 0.10), (2.046, -0.08), (1.594, 0.06), (1.552, -0.14)):
            self.crease([(-1.10, y), (1.10, y)], k)
        for pts in ([(-1.00, 2.150), (1.00, 2.150)], [(-0.86, 2.655), (0.86, 2.655)]):
            self.weld(pts, 0.84)
        u, v = self.at([(-0.660, 1.840)])[0]
        self.text(u, v, 0.052, "1-42 FAR", STENCIL)
        u, v = self.at([(0.665, 1.880)])[0]
        self.text(u, v, 0.052, "A-21", STENCIL)
        self.scuffs(60, 0.07, 1.15, 0.84)

    def d_cab_side(self):
        self.crease([(1.78, 2.112), (3.46, 2.112)], 0.10)
        self.crease([(1.78, 2.046), (3.46, 2.046)], -0.08)
        self.weld([(2.395, 2.700), (2.395, 1.930), (2.570, 1.560)], 0.82)
        self.scuffs(30, 0.06, 1.14, 0.86)

    def d_cab_roof(self):
        c = self.spec["c"]
        for x in (-0.47, 0.10, 0.47):
            self.weld([(x, 1.80), (x, 2.98)], 0.84)
        for _ in range(int(2600 * self.W * self.H)):          # non-slip grit
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, 0.0018, fill=shade(c, 0.82 if self.rng.random() < 0.6 else 1.12))

    def d_cab_back(self):
        self.weld([(-1.02, 2.150), (1.02, 2.150)], 0.82)
        for x in (-0.55, 0.0, 0.55):
            self.weld([(x, 2.16), (x, 2.70)], 0.84)

    def d_cab_grille(self):
        """Two rows of mesh over the bend, four narrowing ones on the chin."""
        for s in (1, -1):
            for v, h, w in ((1.690, 0.058, 0.320), (1.612, 0.050, 0.320)):
                u, q = self.at([(s * 0.196, v)])[0]
                self.mesh(u, q, w, h)
            for v, w in ((1.520, 0.320), (1.470, 0.320), (1.412, 0.300), (1.360, 0.240)):
                u, q = self.at([(s * (0.036 + w / 2), v)])[0]
                self.mesh(u, q, w, 0.026)
        self.crease([(-0.43, 1.552), (0.43, 1.552)], -0.14)

    def d_round_plate(self):
        c = self.spec["c"]
        self.circle(0, 0, self.W * 0.46, outline=shade(c, 0.72), width=S * 1.4)
        self.circle(0, 0, self.W * 0.22, outline=shade(c, 0.80), width=S * 1.2)

    def d_flap(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.92, self.H * 0.88, outline=shade(c, 0.80), width=S * 1.2)
        for u in (-0.34, 0.34):
            self.circle(self.W * u, self.H * 0.34, 0.008, fill=shade(c, 0.6), outline=shade(c, 1.2))

    def d_marker_bar(self):
        self.scuffs(10, 0.05, 1.14, 0.85)

    def d_hatch_lid(self):
        for u, _ in self.around(0.16):
            self.line([(u, -self.H / 2), (u, self.H * 0.30)], shade(self.spec["c"], 0.80), S)

    def d_port_plug(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.96, self.H * 0.96, fill=shade(c, 0.70), outline=shade(c, 0.48), width=S * 2)
        self.rect(0, 0, self.W * 0.62, self.H * 0.78, fill=shade(c, 0.92), outline=shade(c, 1.2), width=S * 1.2)
        for u in (-0.24, 0.24):
            for v in (-0.30, 0.0, 0.30):
                self.circle(self.W * u, self.H * v, 0.009, fill=shade(c, 1.2), outline=shade(c, 0.5))

    def d_m142_door(self, m):
        c = self.spec["c"]
        o = [tuple(p) for p in m["outline"]]
        self.line(self.at(o + o[:1]), shade(c, 0.40), S * 2.6)
        q = Q.H_grown(o, -0.020)
        self.line(self.at(q + q[:1]), shade(c, 1.14), S * 1.2)
        self.crease([(2.44, 2.112), (3.34, 2.112)], 0.10)
        self.crease([(2.44, 2.046), (3.34, 2.046)], -0.08)
        u, v = self.at([(2.900, 1.600)])[0]                   # rub marks under the handle
        self.scuffs(36, 0.07, 1.16, 0.84)
        u, v = self.at([(2.880, 1.745)])[0]
        self.circle(u, v, 0.012, fill=(120, 122, 112), outline=DARK)
        self.line([(u - 0.006, v), (u + 0.006, v)], DARK, S * 1.2)

    def d_dish_oval(self):
        self.rect(0, 0, self.W * 0.95, self.H * 0.86, fill=shade(self.spec["c"], 0.66))

    # ---------------------------------------------------------------- bumper, lamps, chassis

    def d_led_round(self, r):
        c = self.spec["c"]
        self.circle(0, 0, r, fill=shade(c, 0.62))
        for j in range(-5, 6):
            for i in range(-5, 6):
                u, v = i * r * 0.175, j * r * 0.175
                if math.hypot(u, v) < r * 0.86:
                    self.circle(u, v, r * 0.066, fill=shade(c, 1.22))
        self.circle(0, 0, r * 0.96, outline=shade(c, 0.45), width=S * 1.6)

    def d_marker_red(self):
        self.rect(0, 0, self.W * 0.90, self.H * 0.80, fill=(206, 40, 30), outline=(70, 14, 12), width=S * 1.2)
        self.line([(-self.W * 0.34, self.H * 0.14), (self.W * 0.34, self.H * 0.14)], (240, 120, 100), S * 1.2)

    def d_m142_bumper(self):
        c = self.spec["c"]
        self.scuffs(90, 0.09, 1.9, 0.62)
        for s in (1, -1):
            for x, y in ((1.10, 1.145), (0.70, 1.145), (0.70, 0.895), (0.26, 1.160), (0.25, 0.940)):
                u, v = self.at([(s * x, y)])[0]
                self.circle(u, v, 0.010, fill=shade(c, 1.16), outline=shade(c, 0.5))
        u, v = self.at([(0.0, 1.010)])[0]
        self.text(u, v, 0.052, "HQ 0427", STENCIL)

    def d_skid_grille(self):
        for s in (1, -1):
            for v, w in ((0.848, 0.480), (0.800, 0.455), (0.752, 0.400), (0.704, 0.350)):
                u, q = self.at([(s * (0.026 + w / 2), v)])[0]
                self.mesh(u, q, w, 0.026)
        self.scuffs(40, 0.08, 1.8, 0.6)

    def d_step_box(self):
        c = self.spec["c"]
        if self.W > 0.2 and self.H > 0.15:
            for k in range(6):
                self.rect(self.W * (-0.30 + 0.12 * k), self.H * 0.10, 0.013, self.H * 0.46, fill=DARK, outline=shade(c, 1.2))
        self.scuffs(14, 0.05, 1.4, 0.75)

    def d_rear_plate(self):
        c = self.spec["c"]
        for u in (-0.40, -0.26, 0.26, 0.40):
            for v in (-0.085, 0.085):
                self.circle(u, v, 0.010, fill=shade(c, 1.2), outline=shade(c, 0.5))
        r = 0.030                                             # subdued star
        pts = [(0.0 + r * (1 if k % 2 == 0 else 0.40) * math.sin(math.pi * k / 5), 0.040 + r * (1 if k % 2 == 0 else 0.40) * math.cos(math.pi * k / 5)) for k in range(10)]
        self.poly(pts, STENCIL)
        self.text(0.335, -0.030, 0.026, "AIR", PALE)
        self.text(-0.335, -0.030, 0.026, "24V", PALE)

    def d_locker(self):
        c = self.spec["c"]
        if min(self.W, self.H) > 0.25:
            self.hatch_door(0, 0, self.W * 0.88, self.H * 0.84, False)
            for u in (-0.26, 0.26):
                self.rect(self.W * u, self.H * 0.34, 0.034, 0.050, fill=(96, 98, 88), outline=DARK)
        self.scuffs(20, 0.05, 1.5, 0.75)

    def d_bolt_plate(self):
        c = self.spec["c"]
        L, h = max(self.W, self.H), min(self.W, self.H)
        if h < 0.06:
            return
        n = int(L / 0.12)
        for k in range(n):
            t = (k + 0.5) / n - 0.5
            for q in ((-0.28, 0.28) if k % 2 else (0.0,)):
                u, v = (self.W * t, self.H * q) if self.W > self.H else (self.W * q, self.H * t)
                self.circle(u, v, 0.013, fill=shade(c, 1.28), outline=shade(c, 0.45))

    def d_cover_black(self):
        c = self.spec["c"]
        self.line([(-self.W / 2, -self.H * 0.30), (self.W / 2, -self.H * 0.30)], shade(c, 1.6), S * 1.6)
        for u in (-0.25, 0.25):
            self.rect(self.W * u, -self.H * 0.40, 0.030, 0.060, fill=(116, 118, 108), outline=DARK)
        self.scuffs(16, 0.06, 1.5, 0.8)

    def d_filter_can(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.30, self.H * 0.22, fill=PALE, outline=DARK)
        self.squiggle(0, 0, self.W * 0.24, self.H * 0.14, (60, 62, 60), 3)

    def d_heat_shield(self):
        for j in range(int(self.H / 0.034)):
            for i in range(int(self.W / 0.034)):
                u, v = -self.W / 2 + 0.034 * (i + 0.5), -self.H / 2 + 0.034 * (j + 0.5)
                self.circle(u, v, 0.0075, fill=(22, 22, 20))

    def d_cleaner(self):
        c = self.spec["c"]
        for q in (-0.36, 0.06, 0.30):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.74), S * 1.4)

    def d_stack(self):
        self.line([(-self.W / 2, self.H * 0.12), (self.W / 2, self.H * 0.12)], (150, 92, 50), S * 2.4)

    def d_mesh_dark(self):
        self.rect(0, 0, self.W, self.H, fill=(14, 14, 14))
        n = int((self.W + self.H) / 0.014)
        for k in range(n):
            t = -self.W / 2 - self.H + (k + 0.5) * 0.014
            for s in (1, -1):
                self.line([(s * t, -self.H / 2), (s * (t + self.H), self.H / 2)], (84, 86, 82), S * 1.0)

    def d_rivets(self):
        self.frame_rivets(0.016, 0.042)

    def d_locker_door(self):
        self.frame_rivets(0.014, 0.036)
        self.hatch_door(0, 0, self.W * 0.82, self.H * 0.86)
        self.scuffs(16, 0.05, 1.3, 0.8)

    def d_power_box(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.94, self.H * 0.92, outline=shade(c, 0.6), width=S * 1.4)
        for u, v, w, h, f in ((-0.28, 0.30, 0.048, 0.052, (64, 148, 104)), (0.04, 0.16, 0.082, 0.080, (222, 148, 40))):
            self.rect(self.W * u, self.H * v, w, h, fill=f, outline=(30, 30, 28))
            self.squiggle(self.W * u, self.H * v, w * 0.8, h * 0.7, (24, 26, 24), 3)
        self.text(-self.W * 0.10, -self.H * 0.36, 0.020, "NATO SLAVE 24V", PALE)

    def d_wheel_m142(self):
        c = self.spec["c"]
        for k in range(8):
            u = -self.W / 2 + self.W * (k + 0.5) / 8
            self.ellipse_fill(u, -self.H * 0.30, 0.026, 0.014, (18, 18, 17))
        self.mottle(150, 0.008, 0.82, 1.22)

    # ---------------------------------------------------------------- launcher

    def d_cage_side(self):
        """Outer armour of the launcher: three riveted doors, pressed stiffeners, stencils."""
        c = self.spec["c"]
        for z0, z1 in ((-0.694, -1.077), (-1.152, -1.934), (-2.026, -2.806)):
            (u0, v0), (u1, v1) = self.at([(z0, 1.678), (z1, 2.217)])
            self.hatch_door((u0 + u1) / 2, (v0 + v1) / 2, abs(u1 - u0), abs(v1 - v0))
        rows = [((-0.66, 2.335), (-3.82, 2.335)), ((-0.66, 2.272), (-2.86, 2.272)), ((-3.800, 2.30), (-3.800, 1.62)), ((-0.655, 2.30), (-0.655, 1.55)), ((-1.115, 2.25), (-1.115, 1.64)), ((-1.980, 2.25), (-1.980, 1.64)), ((-2.850, 2.25), (-2.850, 1.64))]
        for a, b in rows:
            p, q = self.at([a, b])
            self.rivet_row(p, q, 0.040)
        for y in (1.700, 1.860, 2.020, 2.180):
            self.crease([(-2.92, y), (-3.74, y)], 0.12)
            self.crease([(-2.92, y - 0.012), (-3.74, y - 0.012)], -0.12)
        self.weld([(-0.63, 1.600), (-3.84, 1.600)], 0.80)
        self.scuffs(90, 0.10, 1.2, 0.82)

    def d_cage_slant(self):
        for y in (1.650, 1.820, 1.990):
            self.crease([(0.06, y), (0.92, y)], 0.12)
            self.crease([(0.06, y - 0.012), (0.92, y - 0.012)], -0.12)
        for a, b in (((0.022, 1.53), (0.022, 2.33)), ((0.940, 1.53), (0.940, 2.13))):
            p, q = self.at([a, b])
            self.rivet_row(p, q, 0.040)
        self.scuffs(24, 0.07, 1.2, 0.82)

    def d_cage_top(self):
        for z in (-1.20, -2.30, -3.30):
            p, q = self.at([(0.74, z), (1.17, z)])
            self.rivet_row(p, q, 0.045)
        p, q = self.at([(1.175, -0.68), (1.175, -3.82)])
        self.rivet_row(p, q, 0.055)
        self.scuffs(50, 0.10, 1.22, 0.82)

    def d_cage_rear(self):
        c = self.spec["c"]
        for a, b in (((1.175, 1.66), (1.175, 2.20)), ((0.80, 1.655), (1.16, 1.655))):
            p, q = self.at([a, b])
            self.rivet_row(p, q, 0.040)
        u, v = self.at([(1.010, 2.060)])[0]
        self.rect(u, v, 0.070, 0.046, fill=shade(c, 0.74), outline=shade(c, 1.2))
        self.scuffs(16, 0.06, 1.2, 0.82)

    def d_cage_inner(self):
        for y in (1.66, 2.16):
            self.crease([(-0.10, y), (-3.80, y)], 0.10)

    def d_latch_box(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.70, self.H * 0.44, fill=DARK, outline=shade(c, 1.25), width=S * 1.4)
        self.circle(0, 0, 0.020, fill=(146, 148, 140), outline=(40, 40, 38))

    def d_boom(self):
        c = self.spec["c"]
        if max(self.W, self.H) > 1.0:
            along = self.W > self.H
            for q in (-0.28, 0.28):
                p = [(-self.W / 2, self.H * q), (self.W / 2, self.H * q)] if along else [(self.W * q, -self.H / 2), (self.W * q, self.H / 2)]
                self.line(p, shade(c, 0.66), S * 1.8)
            for _ in range(9):                                # bright where the carriage runs
                t, w = (self.rng.random() - 0.5) * 0.9, 0.10 + 0.22 * self.rng.random()
                L = max(self.W, self.H)
                p = [(L * t, 0.0), (L * t + w, 0.0)]
                self.line(p if along else [(b, a) for a, b in p], (146, 146, 136), S * 2.4)

    def d_rack(self):
        c = self.spec["c"]
        L, along = max(self.W, self.H), self.W > self.H
        for k in range(int(L / 0.050)):
            t = -L / 2 + 0.050 * (k + 0.5)
            self.circle(*((t, 0) if along else (0, t)), 0.0125, fill=DARK, outline=shade(c, 1.25))

    def d_yoke(self):
        self.scuffs(30, 0.08, 1.5, 0.7)

    def d_winch_lid(self):
        self.scuffs(24, 0.08, 1.25, 0.8)

    def d_drum(self):
        for k in range(int(self.H / 0.014)):
            v = -self.H / 2 + 0.014 * (k + 0.5)
            self.line([(-self.W / 2, v), (self.W / 2, v + 0.004)], (128, 126, 116) if k % 2 else (52, 52, 48), S * 1.6)

    def d_ring_gear(self):
        for u, _ in self.around(0.052):
            self.circle(u, -self.H * 0.34, 0.010, fill=shade(self.spec["c"], 1.3), outline=shade(self.spec["c"], 0.5))

    def d_pod_tube(self):
        c = self.spec["c"]
        for t in (-0.40, -0.18, 0.04, 0.26, 0.44):
            self.line([(-self.W / 2, self.H * t), (self.W / 2, self.H * t)], shade(c, 0.80), S * 2.0)
            self.line([(-self.W / 2, self.H * t + 0.012), (self.W / 2, self.H * t + 0.012)], shade(c, 1.12), S * 1.2)

    def d_pod_end(self):
        self.scuffs(16, 0.04, 1.25, 0.8)

    def d_pod_rail(self):
        along = self.W > self.H
        for t, s in ((-0.36, "DO NOT TOW"), (-0.10, "LIFT HERE"), (0.12, "CENTER OF BALANCE"), (0.36, "DO NOT DROP")):
            if along:
                self.text(self.W * t, 0, self.H * 0.50, s, PALE)

    def d_pod_plate(self):
        c = self.spec["c"]
        self.frame_rivets(0.020, 0.070)
        self.rect(0, 0, 0.150, 0.220, fill=shade(c, 0.70), outline=shade(c, 1.2), width=S * 1.4)
        self.rect(0, 0, 0.040, 0.200, fill=shade(c, 1.10), outline=shade(c, 0.6))
        for u in (-0.32, 0.32):
            self.squiggle(self.W * u, 0.10, 0.20, 0.12, PALE, 4)

    def d_tube_cover(self, k):
        c = self.spec["c"]
        r = self.W / 2
        self.circle(0, 0, r * 0.98, fill=shade(c, 0.94), outline=shade(c, 0.60), width=S * 1.6)
        self.circle(0, 0, r * 0.78, outline=shade(c, 1.14), width=S * 1.4)
        self.circle(0, 0, r * 0.74, outline=shade(c, 0.78), width=S * 1.2)
        if k == 4:
            self.text(0, 0.030, 0.016, "ROCKET POD 298MM", PALE)
            self.squiggle(0, -0.012, 0.150, 0.056, PALE, 5)
        if k == 1:
            self.rect(0, 0, 0.070, 0.052, fill=(226, 226, 220), outline=(90, 90, 84))
            self.squiggle(0, 0, 0.056, 0.036, (40, 40, 40), 4)

    # ---------------------------------------------------------------- inside

    def d_m142_front_inside(self):
        for y in (2.130, 2.030, 1.600):
            self.crease([(-1.05, y), (1.05, y)], 0.08)
        self.mottle(10, 0.006, 0.92, 1.08)

    def d_frame_bolts(self):
        c = self.spec["c"]
        w, h = self.W / 2 - 0.020, self.H / 2 - 0.018
        for k in range(5):
            for v in (-h, h):
                self.circle(-w + 2 * w * k / 4, v, 0.0085, fill=shade(c, 1.22), outline=shade(c, 0.5))
        for u in (-w, w):
            self.circle(u, 0, 0.0085, fill=shade(c, 1.22), outline=shade(c, 0.5))

    def d_m142_side_inside(self):
        self.crease([(1.84, 2.060), (3.40, 2.060)], -0.10)
        self.mottle(10, 0.006, 0.92, 1.08)

    def d_m142_back_inside(self):
        c = self.spec["c"]
        for x in (-0.60, -0.20, 0.20, 0.60):
            self.crease([(x, 2.14), (x, 2.64)], 0.10)
        self.mottle(10, 0.006, 0.92, 1.08)

    def d_m142_door_inside(self):
        self.crease([(2.44, 2.060), (3.34, 2.060)], -0.10)
        self.scuffs(20, 0.05, 1.2, 0.8)

    def d_hatch_pad(self):
        for u, _ in self.around(0.22):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(self.spec["c"], 0.62), S * 1.4)

    def d_m142_dash_face(self):
        c = self.spec["c"]
        for x in (-0.90, -0.30, 0.0, 0.90):
            for v in (0.014, 0.340):
                u, q = self.at([(x, v)])[0]
                self.circle(u, q, 0.0055, fill=(150, 150, 146), outline=(50, 50, 46))
        u, v = self.at([(0.780, 0.318)])[0]
        self.rect(u, v, 0.150, 0.030, fill=(226, 190, 60), outline=DARK)
        self.text(u, v, 0.014, "CAUTION TILT CAB", DARK)
        u, v = self.at([(0.560, 0.030)])[0]
        self.rect(u, v, 0.190, 0.034, fill=(30, 31, 30), outline=(150, 150, 140))
        self.text(u, v + 0.006, 0.012, "M142 LAUNCHER", PALE)
        self.squiggle(u, v - 0.009, 0.150, 0.008, PALE, 1)

    def d_louvre_row(self):
        n = int(self.W / 0.016)
        for k in range(n):
            self.rect(-self.W / 2 + self.W * (k + 0.5) / n, 0, self.W / n * 0.5, self.H * 0.7, fill=(8, 8, 8))

    def d_m142_panel(self):
        """Figure 2-1 of the manual: switches, lamp panel, gear selector, gauges, light switch, engine switch."""
        c = self.spec["c"]
        o = lambda dx, v: self.at([(-dx, 0.196 + v)])[0]
        for k in range(int(240 * self.W)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, 0.0020, fill=shade(c, 1.18 if k % 2 else 0.84))
        for dx, v, w, h, lamps in D.LAMPS:
            x, y = o(dx, v)
            self.rect(x, y, w + 0.008, h + 0.008, fill=(12, 12, 13), outline=shade(c, 1.6))
            for k, (label, colour, _) in enumerate(lamps):
                cw = w / len(lamps)
                q = x - w / 2 + cw * (k + 0.5)
                self.rect(q, y, cw - 0.004, h - 0.005, fill={"red": (62, 22, 18), "amber": (64, 46, 16), "green": (20, 48, 28), "blue": (20, 30, 58)}[colour])
        dx, v, w, h = m142_dash.SELECTOR
        x, y = o(dx, v)
        self.rect(x, y, w, h, fill=(26, 27, 28), outline=(70, 72, 70))
        gx, gy = o(*D.GEAR[:2])
        self.rect(gx, gy, D.GEAR[2] + 0.010, D.GEAR[3] + 0.008, fill=(6, 7, 6), outline=(96, 98, 92))
        for k, t in enumerate(("RR DIFF", "HEAT", "CTIS", "BEACON", "FAN", "ETHER", "HORN")):
            x, y = o(m142_dash.SWITCHES[k][0], 0.137)
            self.text(x, y, 0.0085, t, PALE)
        for (dx, v, r), t in ((m142_dash.KNOB, "DIM"), (m142_dash.KEY, "ENGINE"), (m142_dash.BUTTON, "START")):
            x, y = o(dx, v - r - 0.011)
            self.text(x, y, 0.0085, t, PALE)
        x, y = o(m142_dash.MINDER[0], m142_dash.MINDER[1] - m142_dash.MINDER[2] - 0.010)
        self.text(x, y, 0.0085, "AIR FILTER", PALE)

    def d_gauge(self, r, kind):
        super().d_gauge(r, kind)

    def d_key(self, s):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.92, self.H * 0.90, fill=shade(c, 1.15), outline=(10, 10, 10), width=S)
        self.text(0, 0, min(self.H * 0.50, self.W * 0.9 / max(1, len(s)) * 1.5), s, (226, 228, 220))

    def d_light_switch(self):
        if min(self.W, self.H) < 0.05:
            return
        self.rect(0, 0, self.W * 0.94, self.H * 0.95, outline=(100, 102, 94), width=S * 1.2)
        for v, t in ((0.040, "STOP LT"), (-0.006, "B.O. DRIVE"), (-0.044, "PANEL")):
            self.text(0, v, 0.0080, t, PALE)

    def d_minder(self):
        r = self.W / 2
        self.rect(0, 0, r * 1.10, r * 1.30, fill=(236, 236, 228), outline=DARK)
        for k in range(6):
            self.line([(-r * 0.30, r * (-0.5 + 0.2 * k)), (r * 0.10, r * (-0.5 + 0.2 * k))], DARK, S)
        self.rect(r * 0.28, -r * 0.30, r * 0.22, r * 0.60, fill=(40, 150, 70))
        self.rect(r * 0.28, r * 0.42, r * 0.22, r * 0.24, fill=(200, 40, 30))

    def d_m142_heater(self):
        for v, t in ((0.278, "FAN"), (0.213, "TEMP"), (0.148, "DEFROST")):
            u, q = self.at([(0.0, v)])[0]
            self.text(u, q, 0.011, t, PALE)
        for v in (0.250, 0.185, 0.120):
            u, q = self.at([(0.0, v)])[0]
            for k in range(7):
                a = math.radians(-120 + 40 * k)
                self.line([(u + 0.029 * math.sin(a), q + 0.029 * math.cos(a)), (u + 0.035 * math.sin(a), q + 0.035 * math.cos(a))], PALE, S)
        u, q = self.at([(0.0, 0.308)])[0]
        self.text(u, q, 0.012, "PARKING BRAKE  PULL", (232, 196, 60))

    def d_fcs_bezel(self):
        c = self.spec["c"]
        w, h = 0.210, 0.140
        self.rect(0, 0.026, w + 0.030, h + 0.030, fill=(26, 27, 26), outline=shade(c, 0.6), width=S * 1.6)
        self.rect(0, 0.026, w, h, fill=(5, 9, 9))
        for u in (-0.172, 0.172):
            for v in (-0.122, 0.122):
                self.circle(u, v, 0.0065, fill=(160, 162, 154), outline=DARK)
        self.text(0, -0.112, 0.012, "FIRE CONTROL", (232, 234, 222))
        self.text(-0.120, -0.092, 0.0080, "BRT", (232, 234, 222))
        self.text(0.120, -0.092, 0.0080, "PWR", (232, 234, 222))
        self.text(0, 0.121, 0.0085, "NO STEP   28 VDC", (232, 234, 222))

    def d_map_bezel(self):
        c = self.spec["c"]
        self.rect(0, 0.014, 0.204, 0.152, fill=(26, 27, 26), outline=shade(c, 0.6), width=S * 1.4)
        self.rect(0, 0.014, 0.180, 0.129, fill=(5, 8, 9))
        self.text(0, -0.094, 0.0085, "NAV DISPLAY", DARK)

    def d_guard(self):
        c = self.spec["c"]
        for q in (-0.2, 0.2):
            self.line([(-self.W * 0.4, self.H * q), (self.W * 0.4, self.H * q)], shade(c, 0.6), S * 1.4)

    def d_keyboard(self):
        for j, n in enumerate((14, 14, 13, 12, 8)):
            v = self.H * (0.36 - 0.18 * j)
            for k in range(n):
                w = self.W * 0.92 / n
                self.rect(-self.W * 0.46 + w * (k + 0.5), v, w * 0.80, self.H * 0.13, fill=(78, 80, 82), outline=(20, 20, 21))
        self.rect(0, -self.H * 0.36, self.W * 0.36, self.H * 0.12, fill=(84, 86, 88), outline=(20, 20, 21))

    def d_radio_face(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.94, self.H * 0.90, outline=shade(c, 0.6), width=S * 1.2)
        self.rect(-self.W * 0.18, self.H * 0.20, self.W * 0.40, self.H * 0.26, fill=(16, 26, 20), outline=DARK)
        self.text(-self.W * 0.18, self.H * 0.20, self.H * 0.15, "%05.2f" % (30 + 57 * self.rng.random()), (96, 190, 120))
        for k in range(4):
            self.rect(self.W * (0.12 + 0.09 * k), self.H * 0.20, self.W * 0.065, self.H * 0.16, fill=(40, 42, 40), outline=DARK)
        self.squiggle(0, -self.H * 0.40, self.W * 0.7, self.H * 0.06, PALE, 1)

    def d_power_panel(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.94, self.H * 0.90, outline=shade(c, 0.6), width=S * 1.2)
        self.text(0, self.H * 0.34, 0.015, "POWER DISTRIBUTION", PALE)
        for j in range(2):
            for k in range(6):
                u, v = self.W * (-0.36 + 0.144 * k), self.H * (0.06 - 0.30 * j)
                self.rect(u, v, 0.026, 0.034, fill=(30, 31, 30), outline=(120, 122, 112))
                self.line([(u, v), (u, v + 0.012)], (220, 220, 212), S * 1.8)

    def d_overhead_row(self):
        c = self.spec["c"]
        for x, t in ((-0.440, "VENT"), (-0.370, "DOME"), (-0.300, "SLIP"), (0.300, "WPR"), (0.370, "WASH"), (0.440, "SPOT")):
            self.text(-x, 0.026, 0.0095, t, PALE)
        self.rect(0, 0, 0.300, 0.060, fill=(34, 36, 32), outline=shade(c, 1.4))
        for k in range(8):
            self.circle(-0.126 + 0.036 * k, 0.008, 0.0075, fill=(30, 90, 50) if k % 3 else (120, 40, 30), outline=(150, 150, 140))
        self.squiggle(0, -0.018, 0.260, 0.010, PALE, 1)

    def d_bottle_label(self):
        self.rect(0, 0, self.W, self.H * 0.40, fill=(214, 224, 230))


# ------------------------------------------------------------------ the model

KEEP = ("m142", "launcher", "pod", "socket_", "wheel_", "collider_wheel", "collider_pod", "hit_wheel", "hit_fuel")
INSIDE = ("interior", "door_l_in", "door_r_in", "steering_wheel", "pedal", "handbrake")
EYES = {"driver": (0.560, 2.335, 2.620), "launcher": (-0.560, 2.335, 2.620), "chief": (0.0, 2.335, 2.495)}
SIGHT = (0.0, 4.050, 0.960)                 # launcher's camera: over the hoist yoke, level with the stowed launcher


def grip(side, who, at, action=None, foot=False):
    kind = "foot" if foot else "hand"
    return {"translation": list(map(float, at)), "extras": {"combinedassaultRole": kind, "gemrenderHidden": True, "combinedassault": {kind: side, **({"action": action} if action else {})}, "combinedassaultInterface": who}}


def reshape(m, node, scale):
    """Scale the points of a hidden shape about its node."""
    o = m.doc["nodes"][m.index[node]]
    for p in m.doc["meshes"][o["mesh"]]["primitives"]:
        a = m.doc["accessors"][p["attributes"]["POSITION"]]
        v = m.doc["bufferViews"][a["bufferView"]]
        assert a["componentType"] == 5126 and v.get("byteStride", 12) == 12
        pos = np.frombuffer(bytes(m.blob), "<f4", a["count"] * 3, v.get("byteOffset", 0) + a.get("byteOffset", 0)).reshape(-1, 3) * scale
        p["attributes"] = {"POSITION": m.accessor(pos.astype("<f4"), 5126, "VEC3", 34962, True)}


def solids(m):
    """Collision boxes: the cab in two storeys, chassis, side lockers, the launcher lying on its base; the six cells of the pod."""
    h = lambda y: U.half(y)
    prism = lambda y0, y1, zb, zf: [(x, y, z) for z0, z1 in (zb, zf) for x, y, z in ((-h(y0), y0, z0), (h(y0), y0, z0), (h(y1), y1, z1), (-h(y1), y1, z1))]
    boxes = {
        "chassis": C.block((-1.180, 0.750, -3.550), (1.180, 1.250, 2.950)), "cab": prism(1.300, 2.080, (2.300, 1.760), (3.560, 3.470)), "cab top": prism(2.080, 2.725, (1.760, 1.760), (3.465, 3.065)),
        "launcher": C.block((-1.200, 1.300, -3.900), (1.200, 2.370, 0.100)), "lockers": C.block((-1.200, 1.250, 0.460), (1.200, 2.100, 1.180)), "bumper": C.block((-1.220, 0.870, 2.950), (1.220, 1.230, 3.600)),
        "tail": C.block((-1.190, 0.880, -3.850), (1.190, 1.210, -3.550)), "spare wheel": C.block((-0.960, 1.300, 1.200), (0.960, 2.600, 1.680))}
    for k, (name, c) in enumerate(boxes.items()):
        Q.child(m, "collider_body_%d" % k, extras={"combinedassaultRole": "collider", "gemrenderHidden": True, "combinedassault": {"name": name, **({"main": True} if k == 0 else {})}})
    m.worlds = Z.worlds_of(m.doc)
    for k, c in enumerate(boxes.values()):
        C.solid(m, "collider_body_%d" % k, c)
    from m142_tables import POD_F, POD_Y, TUBES
    for k, (x, y) in enumerate(TUBES):
        C.solid(m, "collider_pod_%d" % (9 + k), C.block((x - 0.130, POD_Y + y - 0.130, POD_F - 0.980), (x + 0.130, POD_Y + y + 0.130, POD_F + 0.026)))
    C.solid(m, "hit_fuel", C.block((-1.180, 0.590, 0.560), (-0.520, 1.130, 1.500)))
    m.doc["nodes"][m.index["hit_fuel"]]["extras"]["combinedassault"]["side"] = "right"
    for i in range(3):
        for s, e in ((1, "l"), (-1, "r")):
            c = np.array((s * U.TRACK, U.WHEEL_R, U.AXLES[i]))
            col = next(o["name"] for o in m.doc["nodes"] if o["name"].startswith("collider_wheel_%d_%s" % (i, e)))
            C.solid(m, col, C.block(c - (0.195, U.WHEEL_R, U.WHEEL_R), c + (0.195, U.WHEEL_R, U.WHEEL_R)))
            reshape(m, "hit_wheel_%d_%s" % (i, e), np.array((0.80, 1.06, 1.06)))


def assemble(work, info, size):
    from m142_tables import POD_F, POD_R, POD_Y, RAM_FOOT, TUBES
    raw = os.path.join(work, "source.glb")
    with open(raw, "wb") as f:
        f.write(subprocess.run(["git", "show", "%s:src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/ground/m142/m142.glb" % info["source"]],
                               cwd=P.ROOT, check=True, capture_output=True).stdout)
    m = Z.Model(raw)
    doc = m.doc
    W_, H_ = info["sheet"]
    while True:                                               # of the old model only its frames stay
        gone = [o["name"] for o in doc["nodes"] if not o.get("children") and not o["name"].startswith(KEEP)]
        if not gone:
            break
        m.remove(gone)
        for o in doc["nodes"]:
            if not o.get("children"):
                o.pop("children", None)
        m.index = {o["name"]: i for i, o in enumerate(doc["nodes"])}
        m.worlds = Z.worlds_of(doc)
    for o in doc["nodes"]:
        if "mesh" in o and not o["name"].startswith(("collider", "hit_")):
            o.pop("mesh")
        if o["name"].startswith("collider_wheel"):
            o.pop("mesh")
    doc["animations"] = []
    rubber = next(q for q in doc["materials"] if q["name"] == "rubber")
    main = next(q for q in doc["materials"] if q["name"] == "paint")
    main.update(name=NAME, alphaMode="MASK", alphaCutoff=0.5)
    doc["materials"] = [main]
    for name, extra in (("interior_decor", {"alphaMode": "MASK", "alphaCutoff": 0.5}), ("glass_armor:windshield", {"alphaMode": "BLEND", "doubleSided": True}), ("glass_armor:window", {"alphaMode": "BLEND", "doubleSided": True})):
        doc["materials"].append({"name": name, "pbrMetallicRoughness": copy.deepcopy(main["pbrMetallicRoughness"]), **extra})
    doc["materials"].append(rubber)
    for o in doc["nodes"]:                                    # the tyres' hit shapes name their own material
        if "mesh" in o and o["name"].startswith("hit_wheel"):
            for p in doc["meshes"][o["mesh"]]["primitives"]:
                p["material"] = len(doc["materials"]) - 1
    for name in info["screens"]:
        doc["materials"].append({"name": name + "_decor", "doubleSided": True, "alphaMode": "OPAQUE", "extras": {"textureSlot": "screen_" + name},
                                 "pbrMetallicRoughness": {"baseColorFactor": [0.02, 0.02, 0.02, 1], "metallicFactor": 0, "roughnessFactor": 0.5}})
    m.names = [q["name"] for q in doc["materials"]]

    def at(name, q, **kw):
        o = doc["nodes"][m.index[name]]
        for k in ("matrix", "translation", "rotation", "scale") if kw.pop("plain", False) or "matrix" in o else ("translation",):
            o.pop(k, None)
        o.update(translation=[float(v) for v in q], **kw)
    ring, hinge = np.array(U.RING), np.array(U.HINGE)
    at("launcher", ring)
    at("launcher_pitch", hinge - ring)
    for k, (x, y) in enumerate(TUBES):
        at("socket_station_pod_%d" % k, np.array((x, POD_Y + y, (POD_F + POD_R) / 2)) - hinge, scale=[1.0, 1.0, 4.28])
    at("socket_bolt_launcher_0", np.array((0.0, POD_Y, POD_F)) - hinge, scale=[1.0, 1.0, 0.1])
    for i, z in enumerate(info["axles"]):
        for s, e in ((1, "l"), (-1, "r")):
            at("wheel_%d_%s" % (i, e), (s * U.TRACK, U.WHEEL_R, z))
    for who, q in EYES.items():
        at("socket_seat_" + who, q)
        at("socket_view_" + who, np.array(q) - (ring if who == "launcher" else 0))
    Q.child(m, "socket_sight_launcher", "launcher", translation=list(map(float, np.array(SIGHT) - ring)), extras={"combinedassaultRole": "sight", "gemrenderHidden": True, "combinedassaultInterface": "launcher"})
    for name, q in (("camera", (0, 2.2, 0)), ("exhaust_0", (0.700, 1.440, 1.200)), ("towable", (0, 1.020, 3.600)), ("hitch_pintle", (0, 1.000, -3.980)), ("center_of_mass", (0, 0.850, 0.120)),
                    ("light_head_l", (0.815, 1.045, 3.640)), ("light_head_r", (-0.815, 1.045, 3.640)), ("light_high_l", (0.815, 1.045, 3.640)), ("light_high_r", (-0.815, 1.045, 3.640)),
                    ("light_brake_l", (0.800, 1.115, -3.860)), ("light_brake_r", (-0.800, 1.115, -3.860)), ("light_reverse_l", (0.640, 1.115, -3.860)), ("light_reverse_r", (-0.640, 1.115, -3.860))):
        at("socket_" + name, q)
    for name in ("hull", "interior", "glass_windshield"):
        Q.child(m, name)
    for name, q in info["doors"].items():
        s = 1 if q[0] > 0 else -1
        Q.child(m, name, translation=q, extras={"combinedassaultRole": "part", "combinedassaultInterface": name})
        Q.child(m, name + "_in", name)
        Q.child(m, "socket_dismount_" + name, translation=[s * 1.950, 0.05, 2.900], extras={"gemrenderHidden": True, "combinedassaultRole": "dismount", "combinedassaultInterface": name})
        for end, g in info["handles"][name].items():
            Q.child(m, "handle_" + name + end, name, translation=[float(b - c) for b, c in zip(g, q)])
    a = math.radians(-38.75) / 2                              # the column leans: the wheel's own upright axis runs along it
    piv = info["pivots"]
    Q.child(m, "steering_column", translation=piv["steering_wheel"], rotation=[math.sin(a), 0.0, 0.0, math.cos(a)])
    Q.child(m, "steering_wheel", "steering_column")
    for name in ("pedal_throttle", "pedal_brake", "handbrake"):
        Q.child(m, name, translation=piv[name])
    # where the crew's hands and feet go
    rel = lambda n, q: np.array(q) - np.array(piv[n])
    for name, parent, spec in (("hand_wheel_r", "steering_wheel", grip("right", "driver", (-0.184, 0.0, 0.090))), ("hand_wheel_l", "steering_wheel", grip("left", "driver", (0.184, 0.0, 0.090))),
                               ("foot_throttle_r", "pedal_throttle", grip("right", "driver", rel("pedal_throttle", (0.405, 1.262, 3.120)), foot=True)),
                               ("foot_brake_r", "pedal_brake", grip("right", "driver", rel("pedal_brake", (0.580, 1.290, 3.045)), "brake", True)),
                               ("foot_floor_l", None, grip("left", "driver", (0.700, 1.155, 3.060), foot=True)),
                               ("hand_fire_r", None, grip("right", "launcher", (-0.770, 1.850, 3.030))), ("hand_fire_l", None, grip("left", "launcher", (-0.440, 1.715, 2.940))),
                               ("foot_fire_r", None, grip("right", "launcher", (-0.650, 1.155, 2.980), foot=True)), ("foot_fire_l", None, grip("left", "launcher", (-0.470, 1.155, 2.980), foot=True)),
                               ("foot_chief_r", None, grip("right", "chief", (-0.100, 1.155, 2.900), foot=True)), ("foot_chief_l", None, grip("left", "chief", (0.100, 1.155, 2.900), foot=True))):
        Q.child(m, name, parent, **spec)
    for s, e in ((1, "L"), (-1, "R")):                        # jacks and covers are moved by scripts/m142.js
        Q.child(m, "RAM_" + e, "launcher", translation=list(map(float, np.array((s * RAM_FOOT[0], RAM_FOOT[1], RAM_FOOT[2])) - ring)))
        Q.child(m, "RAM_%s_MID" % e, "RAM_" + e)
        Q.child(m, "RAM_%s_ROD" % e, "RAM_" + e)
    for k in range(6):
        Q.child(m, "COVER_%d" % k, "launcher_pitch")
    m.worlds = Z.worlds_of(doc)
    data = np.load(os.path.join(work, "mesh.npz"))
    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    for name in built:
        if "@" in name:
            continue
        rows = {}
        for part in [name] + [b for b in built if b == name + "@glass"]:
            idx = data[part + "|i"]
            mat = "glass_armor:windshield" if part == "glass_windshield" else "glass_armor:window" if "glass" in part else "interior_decor" if part.startswith(INSIDE) else NAME
            n = data[part + "|n"][idx]
            rows[mat] = (data[part + "|p"][idx], n / np.linalg.norm(n, axis=1, keepdims=True), data[part + "|t"][idx] * (1.0, size / H_))
        m.write(name, rows)
    for name, quads in info["screens"].items():
        Q.child(m, "screen_" + name)
        pos, nrm, uv = [], [], []
        for q in quads:
            u0, v0, u1, v1 = q["uv"]
            c, t = q["at"], [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
            for i in (0, 3, 2, 0, 2, 1):
                pos.append(c[i]), nrm.append(q["n"]), uv.append(t[i])
        m.write("screen_" + name, {name + "_decor": (np.array(pos), np.array(nrm), np.array(uv))})
    for name, (x, _, _) in info["doors"].items():
        Q.swing(m, name, -64 if x > 0 else 64)
    solids(m)
    doc["samplers"][doc["textures"][0]["sampler"]] = {"magFilter": 9728, "minFilter": 9728}
    Q.tidy(m)
    return m


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    with open(os.path.join(args.work, "outer.json")) as f:
        info = json.load(f)
    folder = args.out or os.path.join(P.PACK, "models/ground", NAME)
    texture = os.path.join(args.out or os.path.join(P.PACK, "textures/ground", NAME), NAME + ".png")
    os.makedirs(folder, exist_ok=True)
    P.Canvas = R.Canvas = Canvas
    sheet = R.painted(args.work, args.font, info)
    m = assemble(args.work, info, info["sheet"][0])
    path = os.path.join(folder, NAME + ".glb")
    P.glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    Image.fromarray(sheet, "RGBA").save(texture, optimize=True)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"), os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

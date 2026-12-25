#!/usr/bin/env python3
"""Paint the CH-47F built by model_ch47.py and put it together on the old model's nodes.

    python3 tools/internal/ch47_paint.py <work dir> [--out dir] [--font file.ttf]

Panels are drawn in the coordinates they were cut in (see ch47_shape.py); dust, soot, oil and wear follow each texel's place on
the aircraft. Glass uses a see-through patch of the same sheet: a material without a texture would push the sheet off the atlas.
"""
import argparse
import copy
import json
import math
import os
import subprocess
import sys
import zlib

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_kamaz_paint as Z  # noqa: E402
import interior_m1a2_paint as P  # noqa: E402
import truck_paint as Q  # noqa: E402
import rotor_blades  # noqa: E402
from truck_paint import S, mix, noise3, shade, step  # noqa: E402

NAME = "ch47"
PANE = (96, 116, 112, 74)                  # alpha below the cut-out threshold: only glass materials blend it
INK, PALE = (30, 30, 30), (206, 206, 198)
SOOT, OIL, DUST = np.array((30, 28, 25), np.float32), np.array((36, 33, 27), np.float32), np.array((140, 126, 100), np.float32)
AO_FLOOR = 0.40


class Canvas(Q.Canvas):

    # ---------------------------------------------------------------- helpers

    def plines(self, us=(), vs=(), rivets=0.035, k=0.60):
        """Panel joints at absolute coordinates with a row of rivets on either side."""
        c = tuple(self.spec["c"])
        lo_u, hi_u, lo_v, hi_v = self.cu - self.W / 2, self.cu + self.W / 2, self.cv - self.H / 2, self.cv + self.H / 2
        for horizontal, vals in ((False, us), (True, vs)):
            for q in vals:
                a, b = ((q, lo_v), (q, hi_v)) if not horizontal else ((lo_u, q), (hi_u, q))
                self.line(self.at([a, b]), shade(c, k), S * 1.0)
                if not rivets:
                    continue
                n = int((hi_v - lo_v if not horizontal else hi_u - lo_u) / rivets)
                for i in range(n):
                    t = (i + 0.5) * rivets
                    for o in (-0.018, 0.018):
                        p = (q + o, lo_v + t) if not horizontal else (lo_u + t, q + o)
                        u, v = self.at([p])[0]
                        self.circle(u, v, 0.0035, fill=shade(c, 0.80))

    def door(self, u0, u1, v0, v1, r=0.0, k=0.50):
        """Access panel: outline, corner fasteners."""
        c = tuple(self.spec["c"])
        p = self.at([(u0, v0), (u1, v0), (u1, v1), (u0, v1)])
        self.line(p + p[:1], shade(c, k), S * 1.0)
        m = 0.016
        for u, v in self.at([(u0 + m, v0 + m), (u1 - m, v0 + m), (u1 - m, v1 - m), (u0 + m, v1 - m)]):
            self.circle(u, v, 0.005, fill=shade(c, 0.70))

    def squiggle(self, u, v, w, h, c, rows=3):
        """Lettering too small to read."""
        for j in range(rows):
            y = v + h / 2 - h * (j + 0.5) / rows
            x = u - w / 2
            while x < u + w / 2 - 0.004:
                q = w * (0.10 + 0.22 * self.rng.random())
                self.line([(x, y), (min(x + q, u + w / 2), y)], c, S * 0.7)
                x += q + w * 0.06

    def stripes(self, u, v, w, h, c1=(214, 172, 44), c2=(26, 26, 26), pitch=0.030):
        self.rect(u, v, w, h, fill=c1)
        n = int((w + h) / pitch) + 2
        for k in range(-1, n, 2):
            a = u - w / 2 + k * pitch - h
            pts = [(a, v - h / 2), (a + pitch, v - h / 2), (a + pitch + h, v + h / 2), (a + h, v + h / 2)]
            pts = [(min(max(x, u - w / 2), u + w / 2), y) for x, y in pts]
            self.poly(pts, c2)

    def screw4(self, u, v, w, h, r=0.0032, c=(96, 98, 100)):
        for a in (-1, 1):
            for b in (-1, 1):
                self.circle(u + a * w / 2, v + b * h / 2, r, fill=c)

    def dial(self, u, v, r, ring=(70, 72, 74), hand=0.6, red=None, n=10):
        self.circle(u, v, r, fill=(12, 12, 13), outline=ring, width=S * 1.2)
        for k in range(n + 1):
            a = math.radians(225 - 270 * k / n)
            self.line([(u + r * 0.66 * math.cos(a), v + r * 0.66 * math.sin(a)), (u + r * 0.86 * math.cos(a), v + r * 0.86 * math.sin(a))], PALE, S * 0.8)
        if red is not None:
            self.arc(u, v, r * 0.90, red[0], red[1], (190, 40, 30), S * 1.4)
        a = math.radians(225 - 270 * hand)
        self.line([(u, v), (u + r * 0.70 * math.cos(a), v + r * 0.70 * math.sin(a))], (236, 236, 228), S * 1.2)

    def switch(self, u, v, up=True, s=1.0):
        self.circle(u, v, 0.0055 * s, fill=(96, 98, 100))
        self.line([(u, v), (u, v + (0.013 if up else -0.013) * s)], (206, 208, 208), S * 1.8)

    # ---------------------------------------------------------------- airframe

    def d_skin_front(self, m):
        c = tuple(self.spec["c"])
        self.plines(us=(0.90, 1.60, 2.62, 3.35, 3.95, 4.60), vs=(-0.655, -0.94, -2.10))
        o = m["door"]
        self.line(self.at(o + o[:1]), shade(c, 0.34), S * 2.2)
        s0, s1 = m["y"]
        if m["side"] < 0:                                   # crew door to starboard: its lower half, hinged at the floor
            lo, hi = max(p[0] for p in o), s0
            p = self.at([(lo + 0.02, -1.00), (hi, -1.00), (hi, -1.85), (lo + 0.02, -1.85)])
            self.line(p + p[:1], shade(c, 0.34), S * 2.0)
            u, v = self.at([((lo + hi) / 2 + 0.05, -1.425)])[0]
            self.rect(u, v, 0.10, 0.16, outline=shade(c, 0.5), width=S * 1.2)
            u, v = self.at([(lo + 0.09, -1.08)])[0]
            self.rect(u, v, 0.030, 0.10, fill=(40, 40, 40))
        else:
            self.door(2.75, 3.10, -1.78, -1.12)
            self.door(1.10, 1.45, -1.60, -1.15)
        u, v = self.at([(1.98, -2.02)])[0]
        self.rect(u, v, 0.14, 0.09, fill=(196, 152, 40))
        self.rect(u, v, 0.10, 0.05, outline=INK, width=S)

    def d_skin_rear(self, m):
        c = tuple(self.spec["c"])
        self.plines(us=(0.98, 1.62, 2.02, 2.95, 3.35, 4.30), vs=m["joins"][1:] + [-3.05 - 1.0 * k for k in range(8)], rivets=0.040, k=0.66)
        self.plines(vs=(-11.30, -11.95, -12.60, -13.25, -13.85), rivets=0.040, k=0.66)
        # walkway along the crown
        p = self.at([(0.335, -2.25), (0.86, -2.25), (0.86, -8.95), (0.335, -8.95)])
        self.poly(p, shade(c, 0.60))
        self.line(p + p[:1], shade(c, 0.42), S * 1.4)
        for _ in range(900):
            u, v = self.at([(0.335 + 0.525 * self.rng.random(), -2.25 - 6.7 * self.rng.random())])[0]
            self.circle(u, v, 0.006, fill=shade(c, 0.50 + 0.2 * self.rng.random()))
        for s, z in m["windows"]:
            u, v = self.at([(s, z)])[0]
            self.circle(u, v, m["r"] + 0.085, outline=shade(c, 0.66), width=S)
            for k in range(4):                               # corner marks of the escape window
                a, b = (1 if k & 1 else -1), (1 if k & 2 else -1)
                q = m["r"] + 0.155
                self.line([(u + a * q, v + b * (q - 0.09)), (u + a * q, v + b * q), (u + a * (q - 0.09), v + b * q)], (34, 34, 30), S * 1.6)
        for u0, u1, v0, v1 in ((2.05, 2.30, -4.55, -4.10), (1.66, 1.98, -6.50, -6.10), (2.62, 2.92, -6.40, -5.95), (2.08, 2.40, -8.55, -8.15), (1.66, 1.96, -10.15, -9.80), (2.50, 2.90, -10.50, -10.00),
                               (2.10, 2.55, -11.90, -11.45), (1.55, 1.90, -12.50, -12.05), (2.20, 2.50, -12.90, -12.65), (1.10, 1.50, -11.30, -10.80)):
            self.door(u0, u1, v0, v1)

    def d_skin_nose(self, m):
        c = tuple(self.spec["c"])
        self.plines(vs=(1.34,), us=(), rivets=0.035)
        # the pilot's jettison door, its handle; nose bay lids; seams down from the windscreen's posts
        p = m["panes"]
        a, b = p["slide_a"][0][0] - 0.055, p["slide_b"][1][0] + 0.055
        q = self.at([(a - 0.02, 1.48), (b, 1.48), (b, 2.98), (b - 0.06, 3.07), (a + 0.10, 3.11), (a, 2.60)])
        self.line(q + q[:1], shade(c, 0.36), S * 2.0)
        u, v = self.at([(b - 0.10, 2.335)])[0]
        self.rect(u, v, 0.085, 0.032, fill=(40, 40, 40))
        u, v = self.at([(a + 0.12, 2.33)])[0]
        self.rect(u, v, 0.13, 0.040, fill=(196, 152, 40))
        for k in range(3):
            self.line([(u - 0.04 + 0.035 * k, v - 0.018), (u - 0.02 + 0.035 * k, v + 0.018)], INK, S * 1.4)
        q = self.at([(0.0, 1.72), (0.34, 1.74), (0.40, 2.26), (0.0, 2.30)])
        self.line(q, shade(c, 0.45), S * 1.4)
        self.plines(us=(0.62,), vs=(), rivets=0.0, k=0.78)
        for u_, v_ in ((0.06, 2.22), (0.20, 2.22), (0.34, 2.20), (0.06, 1.78), (0.28, 1.80)):
            u, v = self.at([(u_, v_)])[0]
            self.circle(u, v, 0.010, fill=shade(c, 0.60))
        # dark anti-glare deck below the windscreen
        q = self.at([(0.0, 2.36), (0.55, 2.35), (0.90, 2.40), (1.06, 2.47), (0.0, 2.475)])
        self.poly(q, (40, 41, 40))

    def d_skin_roof(self, m):
        self.plines(us=(0.62,), vs=(-0.20, 0.10), rivets=0.035)
        for u_, v_ in ((0.86, -0.42), (0.98, -0.36)):
            u, v = self.at([(u_, v_)])[0]
            self.rect(u, v, 0.09, 0.07, outline=shade(self.spec["c"], 0.5), width=S)

    def d_skin_chin(self, m):
        self.plines(us=(0.45,), vs=(-0.25, 0.20, 0.60), rivets=0.045)

    def d_rivets_band(self, pitch):
        c = tuple(self.spec["c"])
        for u, _ in self.around(pitch):
            self.circle(u, 0, 0.005, fill=shade(c, 1.45))

    def d_rivets_line(self, pitch):
        c = tuple(self.spec["c"])
        along_u = self.W >= self.H
        for q in (np.arange(-(self.W if along_u else self.H) / 2 + pitch / 2, (self.W if along_u else self.H) / 2, pitch)):
            u, v = (q, 0) if along_u else (0, q)
            self.circle(u, v, 0.006, fill=shade(c, 0.70))
            self.circle(u - 0.001, v + 0.001, 0.0035, fill=shade(c, 1.20))

    def ringlines(self, vs, us, rivets=0.04):
        """Joints on a loft or lathe: v along, u round, in the island's own coordinates from its lower left."""
        x0, y0 = self.cu - self.W / 2, self.cv - self.H / 2
        self.plines(us=[x0 + self.W * q for q in us], vs=[y0 + self.H * q for q in vs], rivets=rivets, k=0.62)

    def d_pylon(self, m):
        self.ringlines((0.34, 0.70, 0.93), (0.08, 0.20, 0.33, 0.50, 0.67, 0.80, 0.92))

    def d_pylon_aft(self, m):
        self.ringlines((0.20, 0.36, 0.52, 0.68, 0.84), (0.06, 0.13, 0.21, 0.30, 0.40, 0.60, 0.70, 0.79, 0.87, 0.94))
        x0, y0 = self.cu - self.W / 2, self.cv - self.H / 2
        for a, b, w, h in ((0.17, 0.44, 0.42, 0.34), (0.83, 0.44, 0.42, 0.34), (0.26, 0.60, 0.30, 0.24), (0.74, 0.60, 0.30, 0.24), (0.35, 0.44, 0.26, 0.40), (0.65, 0.44, 0.26, 0.40)):
            self.door(x0 + a * self.W - w / 2, x0 + a * self.W + w / 2, y0 + b * self.H - h / 2, y0 + b * self.H + h / 2)

    def d_deck(self, m):
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W, self.H, fill=shade(c, 0.66))

    def d_hat_text(self, r):
        c = tuple(self.spec["c"])
        for k in range(6):
            u = -self.W / 2 + self.W * (k + 0.5) / 6
            self.text(u, -self.H * 0.34, 0.050, "NO STEP", (204, 204, 196))
        self.line([(-self.W / 2, -self.H * 0.12), (self.W / 2, -self.H * 0.12)], shade(c, 1.5), S)

    def d_lens(self, r):
        c = tuple(self.spec["c"])
        self.circle(0, 0, r, fill=shade(c, 0.5))
        self.circle(0, 0, r * 0.82, fill=c)
        self.circle(-r * 0.25, r * 0.25, r * 0.22, fill=(236, 240, 242))

    def d_tunnel(self, m):
        self.ringlines([k / 8 for k in range(1, 8)], (0.35,), rivets=0.06)

    def d_pod(self, m):
        c = tuple(self.spec["c"])
        x0, y0 = self.cu - self.W / 2, self.cv - self.H / 2
        self.ringlines((0.10, 0.215, 0.33, 0.45, 0.565, 0.68, 0.80, 0.90), (0.18, 0.70), rivets=0.045)
        for a, b, w, h in ((0.50, 0.16, 0.36, 0.60), (0.46, 0.27, 0.22, 0.30), (0.52, 0.50, 0.26, 0.26), (0.45, 0.74, 0.30, 0.50), (0.58, 0.62, 0.18, 0.20), (0.50, 0.86, 0.34, 0.60)):
            self.door(x0 + a * self.W - w / 2, x0 + a * self.W + w / 2, y0 + b * self.H - h / 2, y0 + b * self.H + h / 2)
        for b in (0.33, 0.565, 0.80):                        # black tread on the shoulder, where the crew climbs
            self.rect(x0 + 0.13 * self.W - self.cu, y0 + b * self.H - self.cv, 0.20, 0.42, fill=(44, 44, 42))

    def d_cap(self):
        c = tuple(self.spec["c"])
        self.circle(0, 0, self.W * 0.40, fill=shade(c, 1.25), outline=shade(c, 0.5))
        self.line([(-self.W * 0.28, 0), (self.W * 0.28, 0)], (196, 152, 40), S * 2)

    def d_screens(self, m):
        """Wire screens between ribs round the particle separator."""
        c = tuple(self.spec["c"])
        x0 = -self.W / 2
        v0, v1 = -self.H * 0.28, self.H * 0.30
        for k in range(12):
            u0, u1 = x0 + self.W * (k + 0.07) / 12, x0 + self.W * (k + 0.93) / 12
            self.poly([(u0, v0), (u1, v0), (u1, v1), (u0, v1)], (34, 34, 30))
            n = int((u1 - u0) / 0.020)
            for i in range(1, n):
                u = u0 + (u1 - u0) * i / n
                self.line([(u, v0), (u, v1)], shade(c, 0.86), S * 0.9)
            for j in range(1, int((v1 - v0) / 0.020)):
                v = v0 + 0.020 * j
                self.line([(u0, v), (u1, v)], shade(c, 0.86), S * 0.9)
        self.line([(x0, v0 - 0.03), (-x0, v0 - 0.03)], shade(c, 0.55), S * 1.4)

    def d_eaps_face(self, r):
        c = tuple(self.spec["c"])
        for u, w in self.around(self.W / 40):
            for j in range(9):
                v = -self.H * 0.42 + self.H * 0.86 * j / 9
                self.circle(u + (w / 2 if j % 2 else 0), v, 0.014, fill=(22, 22, 20))
        for q in (-0.44, 0.47):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 1.2), S * 2)

    def d_nacelle(self, m):
        self.ringlines((0.16, 0.42, 0.72, 0.94), (0.12, 0.38, 0.62, 0.88), rivets=0.035)
        x0, y0 = self.cu - self.W / 2, self.cv - self.H / 2
        for a in (0.25, 0.75):
            self.door(x0 + a * self.W - 0.16, x0 + a * self.W + 0.16, y0 + 0.50 * self.H, y0 + 0.66 * self.H)
            self.rect(x0 + a * self.W - self.cu, y0 + 0.30 * self.H - self.cv, 0.22, 0.13, fill=(28, 28, 26))
            for j in range(5):
                v = y0 + 0.30 * self.H - self.cv - 0.052 + 0.026 * j
                self.line([(x0 + a * self.W - self.cu - 0.10, v), (x0 + a * self.W - self.cu + 0.10, v)], shade(self.spec["c"], 0.8), S)

    def d_exhaust(self, m):
        c = tuple(self.spec["c"])
        for k in range(9):
            t = k / 8
            self.rect(0, -self.H / 2 + self.H * (k + 0.5) / 9, self.W, self.H / 8, fill=mix((92, 84, 76), (40, 36, 33), abs(t - 0.35) * 1.4))
        for u, w in self.around(self.W / 18):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.62), S * 0.9)
        for q in (-0.36, 0.06, 0.40):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], (132, 122, 110), S * 1.6)

    def d_turbine(self, r):
        for k in range(24):
            a = 2 * math.pi * k / 24
            self.line([(r * 0.35 * math.cos(a), r * 0.35 * math.sin(a)), (r * 0.96 * math.cos(a + 0.2), r * 0.96 * math.sin(a + 0.2))], (52, 46, 42), S * 2)

    def d_grooves(self):
        c = tuple(self.spec["c"])
        for q in (-0.30, -0.10, 0.10, 0.30):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], (14, 14, 14), S * 1.8)
        self.scuffs(40, 0.05, 1.25, 0.8)

    def d_wheel_hub(self, r):
        c = tuple(self.spec["c"])
        for k in range(8):
            u = -self.W / 2 + self.W * (k + 0.5) / 8
            self.ellipse_fill(u, self.H * 0.12, 0.034, 0.026, (40, 39, 36))
            self.circle(u + self.W / 16, -self.H * 0.18, 0.008, fill=(92, 91, 84))

    def d_strip_light(self):
        self.rect(0, 0, self.W * 0.9, self.H * 0.8, fill=(176, 188, 128), outline=(48, 48, 44), width=S * 1.4)

    def d_cells(self, a, b):
        for i in range(a):
            for j in range(b):
                u, v = -self.W / 2 + self.W * (i + 0.5) / a, -self.H / 2 + self.H * (j + 0.5) / b
                self.rect(u, v, self.W / a * 0.72, self.H / b * 0.72, fill=(84, 86, 84) if (i + j) % 3 else (18, 18, 18))

    def d_panel_edge(self):
        self.rect(0, 0, self.W * 0.965, self.H * 0.965, outline=shade(self.spec["c"], 0.62), width=S * 1.2)

    def d_ramp_skin(self, m):
        w = self.W / 2
        self.plines(us=(-w * 0.62, 0.0, w * 0.62), vs=[self.cv - self.H / 2 + self.H * q for q in (0.06, 0.36, 0.66, 0.94)], rivets=0.045)

    def d_ramp_floor(self):
        c = tuple(self.spec["c"])
        x0, y0 = self.cu - self.W / 2, self.cv - self.H / 2
        for q in (-0.92, -0.40, 0.40, 0.92):
            u, _ = self.at([(q, 0)])[0]
            self.rect(u, 0, 0.085, self.H, fill=shade(c, 1.5))
            for j in range(int(self.H / 0.07)):
                self.line([(u - 0.034, -self.H / 2 + 0.07 * j), (u + 0.034, -self.H / 2 + 0.07 * j)], shade(c, 0.8), S * 1.4)
        for j in range(1, 4):
            v = -self.H / 2 + self.H * j / 4
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.55), S * 1.4)
        self.stripes(0, -self.H / 2 + 0.05, self.W, 0.06, pitch=0.06)
        self.scuffs(110, 0.20, 1.35, 0.75)

    def d_tread_plate(self):
        c = tuple(self.spec["c"])
        for k, (u, w) in enumerate(self.around(0.050)):
            for j in range(max(1, int(self.H / 0.050))):
                v = -self.H / 2 + 0.050 * (j + 0.5)
                d = 0.013 if (k + j) % 2 else -0.013
                self.line([(u - 0.013, v - d), (u + 0.013, v + d)], shade(c, 1.32), S * 1.3)
        self.rect(0, 0, self.W * 0.97, self.H * 0.97, outline=shade(c, 1.5), width=S * 1.6)

    def d_hazard(self):
        along_u = self.W >= self.H
        n = int(max(self.W, self.H) / 0.07) + 1
        for k in range(n):
            q = -max(self.W, self.H) / 2 + 0.07 * k
            if along_u:
                self.rect(q + 0.0175, 0, 0.035, self.H, fill=(26, 26, 26) if k % 2 else (206, 166, 42))
            else:
                self.rect(0, q + 0.0175, self.W, 0.035, fill=(26, 26, 26) if k % 2 else (206, 166, 42))

    def d_door_ribs(self):
        c = tuple(self.spec["c"])
        for q in (-0.36, -0.12, 0.12, 0.36):
            self.line([(self.W * q, -self.H * 0.46), (self.W * q, self.H * 0.46)], shade(c, 0.72), S * 3)
            self.line([(self.W * q + 0.014, -self.H * 0.46), (self.W * q + 0.014, self.H * 0.46)], shade(c, 1.15), S * 1.4)
        for q in (-0.30, 0.10, 0.42):
            self.line([(-self.W * 0.48, self.H * q), (self.W * 0.48, self.H * q)], shade(c, 0.78), S * 2)

    def d_hub_bolts(self):
        for u, w in self.around(self.W / 12):
            self.circle(u, self.H * 0.12, 0.014, fill=(96, 97, 97), outline=(24, 24, 24))

    def d_bolt_face(self, r):
        c = tuple(self.spec["c"])
        self.circle(0, 0, r * 0.94, outline=shade(c, 1.5), width=S * 1.2)
        for k in range(16):
            a = 2 * math.pi * k / 16
            self.circle(r * 0.74 * math.cos(a), r * 0.74 * math.sin(a), r * 0.075, fill=(16, 16, 16))
        self.circle(0, 0, r * 0.30, fill=(104, 105, 105), outline=(22, 22, 22))

    def d_rotor_blade(self):
        """u round the section, v from root to tip: erosion strip, tip stripes, scuffed paint."""
        c = tuple(self.spec["c"])
        y0 = self.cv - self.H / 2
        for k in range(150):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.line([(u, v), (u + 0.02, v + 0.22 * self.rng.random())], shade(c, 0.82 + 0.45 * self.rng.random()), S * 1.2)
        u0 = -self.W / 2 + self.W * 0.465
        self.rect(u0, self.H * 0.14, self.W * 0.13, self.H * 0.70, fill=(58, 58, 59))     # titanium nose cap
        self.rect(u0, self.H * 0.40, self.W * 0.13, self.H * 0.19, fill=(104, 104, 103))
        self.rect(0, self.H / 2 - 0.26, self.W, 0.11, fill=(196, 152, 40))
        for q in (0.24, 0.50, 0.74):
            self.line([(-self.W / 2, y0 + self.H * q - self.cv), (self.W / 2, y0 + self.H * q - self.cv)], shade(c, 0.6), S)
        self.squiggle(-self.W * 0.25, -self.H * 0.18, 0.18, 0.05, (186, 150, 62), 2)

    # ---------------------------------------------------------------- hold

    def d_quilt(self, *a):
        """Sound-proofing blankets: stitched diamonds, seams at the stations, small stains."""
        if not a or not isinstance(a[0], dict):
            return super().d_quilt(*a) if a else None
        c = tuple(self.spec["c"])
        pitch = 0.105
        n = int((self.W + self.H) / pitch) + 2
        for q, t, w in ((0.006, shade(c, 1.10), 1.6), (0.0, shade(c, 0.74), 1.2)):
            for k in range(-n, n):
                for g in (1, -1):
                    u = k * pitch
                    self.line([(u - self.H * 0.5 * g + q, -self.H / 2), (u + self.H * 0.5 * g + q, self.H / 2)], t, S * w)
        for k in range(int(self.W * self.H * 14)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, 0.010 + 0.02 * self.rng.random(), fill=shade(c, 0.86 + 0.2 * self.rng.random()))
        for z in a[0]["stations"]:
            _, v = self.at([(0, z)])[0]
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.55), S * 2)
            for u, _ in self.around(0.11):
                self.circle(u, v + 0.018, 0.0065, fill=(168, 170, 166))

    def d_frame(self):
        c = tuple(self.spec["c"])
        along_u = self.W >= self.H
        for q in np.arange(-max(self.W, self.H) / 2 + 0.03, max(self.W, self.H) / 2, 0.06):
            u, v = (q, 0) if along_u else (0, q)
            self.circle(u, v, 0.0045, fill=shade(c, 0.74))

    def d_structure(self, m):
        """Bare skin with stringers and clips, seen between the ribs."""
        c = tuple(self.spec["c"])
        x0 = self.cu - self.W / 2
        for q in np.arange(x0 + 0.10, self.cu + self.W / 2, 0.215):
            u, _ = self.at([(q, 0)])[0]
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.62), S * 3.2)
            self.line([(u + 0.014, -self.H / 2), (u + 0.014, self.H / 2)], shade(c, 1.16), S * 1.6)
            for v in np.arange(-self.H / 2, self.H / 2, 0.075):
                self.circle(u - 0.020, v, 0.0045, fill=shade(c, 0.76))
        for z in m["stations"]:
            _, v = self.at([(0, z)])[0]
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.60), S * 4)
        for k in range(int(self.W * self.H * 2.6)):           # placards and patches of primer
            u, v = (self.rng.random(2) - 0.5) * (self.W * 0.9, self.H * 0.9)
            if self.rng.random() < 0.45:
                self.rect(u, v, 0.10, 0.045, fill=(206, 208, 202))
                self.squiggle(u, v, 0.084, 0.034, (30, 30, 30), 2)
            else:
                self.rect(u, v, 0.07 + 0.08 * self.rng.random(), 0.06, fill=(150, 148, 78) if self.rng.random() < 0.5 else shade(c, 0.85))

    def d_cabin_floor(self, m):
        c = tuple(self.spec["c"])
        for z in np.arange(-11.2, -0.6, 0.508):
            _, v = self.at([(0, float(z))])[0]
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.62), S * 1.4)
            for u, _ in self.around(0.10):
                self.circle(u, v + 0.018, 0.005, fill=shade(c, 1.5))
        for x in (0.20, 0.58, 0.75, 1.14):
            u, _ = self.at([(x, 0)])[0]
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.70), S * 1.2)
        self.scuffs(int(self.W * self.H * 26), 0.30, 1.30, 0.80)
        for k in range(60):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, 0.02 + 0.05 * self.rng.random(), fill=shade(c, 0.88 + 0.2 * self.rng.random()))

    def d_rollers(self):
        c = tuple(self.spec["c"])
        long_v = self.H > self.W
        n = int(max(self.W, self.H) / 0.10)
        for k in range(n):
            q = -max(self.W, self.H) / 2 + 0.10 * (k + 0.5)
            u, v, w, h = (0, q, self.W * 0.66, 0.056) if long_v else (q, 0, 0.056, self.H * 0.66)
            self.rect(u, v, w, h, fill=(54, 55, 55))
            self.rect(u, v, w * (0.9 if long_v else 0.5), h * (0.5 if long_v else 0.9), fill=(176, 178, 178))

    def d_tie_ring(self):
        self.circle(0, 0, self.W * 0.44, fill=(34, 35, 35), outline=(112, 114, 114))
        self.circle(0, -0.004, self.W * 0.28, outline=(196, 198, 198), width=S * 2.4)

    def d_hook_hatch(self):
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W * 0.96, self.H * 0.97, outline=(206, 166, 42), width=S * 2.2)
        self.rect(0, 0, self.W * 0.80, self.H * 0.88, outline=shade(c, 0.5), width=S * 1.6)
        for s in (-1, 1):
            self.rect(0, s * self.H * 0.38, 0.12, 0.04, fill=(26, 26, 26), outline=(150, 152, 152))
        self.scuffs(30, 0.15)

    def d_seat_back(self, pitch):
        c = tuple(self.spec["c"])
        z0 = self.cu - self.W / 2
        for k in range(int(self.W / pitch) + 1):
            u = -self.W / 2 + pitch * k
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.50), S * 2.4)
            self.line([(u + 0.014, -self.H / 2), (u + 0.014, self.H / 2)], shade(c, 1.16), S * 1.2)
            for q in (0.18, 0.80):
                self.circle(u + pitch * 0.12, -self.H / 2 + self.H * q, 0.008, fill=(196, 196, 188))
                self.circle(u + pitch * 0.88, -self.H / 2 + self.H * q, 0.008, fill=(196, 196, 188))
        for q in (-0.46, 0.44):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.62), S * 2)
        for k in range(int(self.W * 16)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.line([(u, v), (u + 0.03, v + 0.16 * self.rng.random())], shade(c, 0.80 + 0.34 * self.rng.random()), S * 2.4)

    def d_seat_pan(self, pitch):
        self.d_seat_back(pitch)

    def d_strap(self):
        c = tuple(self.spec["c"])
        self.line([(-self.W * 0.5, self.H * 0.3), (self.W * 0.5, self.H * 0.3)], shade(c, 0.72), S)
        self.line([(-self.W * 0.5, -self.H * 0.3), (self.W * 0.5, -self.H * 0.3)], shade(c, 0.72), S)

    def d_webbing(self):
        self.d_strap()

    def d_dome_light(self):
        self.rect(0, 0, self.W, self.H, fill=(70, 72, 72))
        self.rect(0, 0, self.W * 0.80, self.H * 0.84, fill=(242, 236, 210), outline=(120, 120, 112), width=S * 1.4)
        for q in (-0.24, 0.0, 0.24):
            self.line([(-self.W * 0.38, self.H * q), (self.W * 0.38, self.H * q)], (206, 200, 176), S * 1.2)

    def d_duct(self):
        c = tuple(self.spec["c"])
        n = int(max(self.W, self.H) / 0.12)
        for k in range(n):
            q = -max(self.W, self.H) / 2 + 0.12 * k
            self.line([(q, -self.H / 2), (q + 0.03, self.H / 2)] if self.W > self.H else [(-self.W / 2, q), (self.W / 2, q + 0.03)], shade(c, 0.74), S * 1.4)

    def d_loom(self):
        n = int(max(self.W, self.H) / 0.22)
        for k in range(n):
            q = -max(self.W, self.H) / 2 + 0.22 * (k + 0.5)
            self.rect(*((q, 0, 0.026, self.H) if self.W > self.H else (0, q, self.W, 0.026)), fill=(170, 172, 168) if k % 3 else (196, 152, 40))

    def d_extinguisher(self):
        self.rect(0, self.H * 0.06, self.W * 0.40, self.H * 0.42, fill=(228, 226, 218))
        self.squiggle(0, self.H * 0.06, self.W * 0.34, self.H * 0.34, (40, 40, 40), 6)

    def d_first_aid(self):
        self.rect(0, 0, self.W * 0.9, self.H * 0.88, outline=shade(self.spec["c"], 0.6), width=S * 1.4)
        self.rect(0, self.H * 0.14, 0.13, 0.13, fill=(228, 226, 218))
        self.rect(0, self.H * 0.14, 0.10, 0.034, fill=(186, 32, 30))
        self.rect(0, self.H * 0.14, 0.034, 0.10, fill=(186, 32, 30))
        self.text(0, -self.H * 0.28, 0.040, "FIRST AID", (226, 224, 214))

    def d_speaker(self, r):
        self.circle(0, 0, r, fill=(30, 31, 32), outline=(120, 122, 122), width=S * 1.6)
        for a in range(-4, 5):
            for b in range(-4, 5):
                if math.hypot(a, b) < 4.3:
                    self.circle(a * r * 0.18, b * r * 0.18, r * 0.055, fill=(96, 98, 98))

    def d_ics(self):
        self.screw4(0, 0, self.W * 0.80, self.H * 0.86)
        for q in (0.24, -0.06):
            self.circle(0, self.H * q, self.W * 0.17, fill=(16, 16, 17), outline=(150, 152, 152), width=S * 1.2)
            self.line([(0, self.H * q), (self.W * 0.10, self.H * q + self.W * 0.10)], PALE, S * 1.4)
        for k in range(4):
            self.switch(-self.W * 0.30 + self.W * 0.20 * k, -self.H * 0.32, k % 2 == 0)

    def d_breakers(self):
        """Circuit breaker panels on the wall behind the pilots."""
        c = tuple(self.spec["c"])
        for u0, u1, v0, v1 in ((0.50, 1.22, 2.30, 2.86), (0.50, 1.30, 1.62, 2.20)):
            p = self.at([(u0, v0), (u1, v0), (u1, v1), (u0, v1)])
            self.poly(p, (38, 39, 40))
            self.line(p + p[:1], (112, 114, 114), S * 1.4)
            for i in range(int((u1 - u0 - 0.06) / 0.046)):
                for j in range(int((v1 - v0 - 0.06) / 0.062)):
                    u, v = self.at([(u0 + 0.05 + 0.046 * i, v0 + 0.05 + 0.062 * j)])[0]
                    self.circle(u, v, 0.010, fill=(20, 20, 20), outline=(120, 122, 122))
                    self.circle(u, v, 0.0045, fill=(200, 200, 194))

    def d_rack(self, side):
        """Avionics boxes one above the other, each with handle screws, placard and connectors."""
        H_, W_ = self.H, self.W
        rows = ((0.02, 0.25, "FM 1"), (0.27, 0.235, "XPDR"), (0.515, 0.235, "AFCS 2" if side > 0 else "AFCS 1"), (0.76, 0.22, "EGI"))
        for k, (a, h, name) in enumerate(rows):
            v = -H_ / 2 + H_ * (a + h / 2)
            for j, (u, w) in enumerate(((-W_ * 0.245, W_ * 0.46), (W_ * 0.245, W_ * 0.46))):
                c = ((46, 48, 49), (62, 65, 66), (38, 40, 42))[(k + j) % 3]
                self.rect(u, v, w, H_ * h * 0.92, fill=c, outline=(18, 18, 18), width=S * 1.4)
                self.screw4(u, v, w * 0.90, H_ * h * 0.82)
                if (k + j) % 2:
                    for q in range(6):
                        self.line([(u - w * 0.36, v - 0.05 + 0.018 * q), (u + w * 0.36, v - 0.05 + 0.018 * q)], shade(c, 0.5), S * 1.4)
                    self.rect(u, v + H_ * h * 0.28, w * 0.42, 0.040, fill=(190, 190, 182))
                    self.text(u, v + H_ * h * 0.28, 0.028, name, (30, 30, 30))
                else:
                    for q in range(3):
                        self.circle(u - w * 0.26 + w * 0.26 * q, v - H_ * h * 0.20, 0.024, fill=(150, 152, 150), outline=(30, 30, 30))
                        self.circle(u - w * 0.26 + w * 0.26 * q, v - H_ * h * 0.20, 0.014, fill=(24, 24, 24))
                    self.rect(u, v + H_ * h * 0.18, w * 0.5, 0.06, fill=(20, 30, 22))
                    self.squiggle(u, v + H_ * h * 0.18, w * 0.42, 0.04, (90, 190, 110), 2)

    def d_pipe_bands(self):
        n = int(max(self.W, self.H) / 0.45)
        for k in range(n):
            q = -max(self.W, self.H) / 2 + 0.45 * (k + 0.5)
            for o, c in ((-0.022, (60, 96, 170)), (0.0, (206, 176, 60)), (0.022, (60, 96, 170))):
                self.rect(*((q + o, 0, 0.020, self.H) if self.W > self.H else (0, q + o, self.W, 0.020)), fill=c)

    def d_reservoir(self):
        self.rect(0, 0, self.W * 0.34, self.H * 0.30, fill=(228, 226, 216))
        self.squiggle(0, 0, self.W * 0.30, self.H * 0.24, (40, 40, 40), 5)
        for q in (-0.42, 0.42):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(self.spec["c"], 0.6), S * 1.6)

    def d_ramp_panel(self):
        self.screw4(0, 0, self.W * 0.82, self.H * 0.88)
        self.text(0, self.H * 0.36, 0.022, "RAMP", PALE)
        for q, s in ((0.18, "UP"), (0.02, "STOP"), (-0.14, "DN")):
            self.text(-self.W * 0.20, self.H * q, 0.017, s, PALE)
        self.line([(self.W * 0.16, -self.H * 0.18), (self.W * 0.16, self.H * 0.22)], (14, 14, 14), S * 5)
        for k in range(3):
            self.switch(-self.W * 0.26 + self.W * 0.26 * k, -self.H * 0.34)

    def d_cable_drum(self):
        for q in np.arange(-self.H / 2, self.H / 2, 0.012):
            self.line([(-self.W / 2, q), (self.W / 2, q + 0.006)], (92, 94, 95), S)

    def d_ammo_can(self):
        c = tuple(self.spec["c"])
        if self.W > 0.12 and self.H > 0.12:
            self.rect(0, 0, self.W * 0.88, self.H * 0.86, outline=shade(c, 0.66), width=S * 1.4)
            self.squiggle(0, self.H * 0.06, self.W * 0.6, self.H * 0.34, (206, 190, 90), 3)

    def d_bag(self):
        c = tuple(self.spec["c"])
        self.line([(-self.W / 2, self.H * 0.16), (self.W / 2, self.H * 0.16)], shade(c, 0.6), S * 2)
        for q in (-0.28, 0.28):
            self.rect(self.W * q, 0, 0.024, self.H, fill=shade(c, 0.72))

    # ---------------------------------------------------------------- cockpit

    def d_cockpit_wall(self, m):
        c = tuple(self.spec["c"])
        a, b = m["door"]
        p = self.at([(a, 1.42), (b, 1.42), (b, 2.98), (b - 0.06, 3.06), (a + 0.10, 3.08), (a, 2.60)])
        self.line(p + p[:1], shade(c, 0.40), S * 2.4)
        # yellow and black round the jettison handles, as on the real door
        u, v = self.at([(b - 0.09, 2.335)])[0]
        self.stripes(u, v, 0.16, 0.075)
        self.rect(u, v, 0.10, 0.026, fill=(170, 36, 28))
        for q in np.arange(1.25, 3.10, 0.06):
            for o in (a - 0.02, b + 0.02):
                u, v = self.at([(o, float(q))])[0]
                self.circle(u, v, 0.0045, fill=shade(c, 1.30))
        u, v = self.at([(0.16, 2.46)])[0]
        self.scuffs(40, 0.06, 1.2, 0.85)

    def d_cockpit_floor(self):
        c = tuple(self.spec["c"])
        for x in (0.50, 0.98):
            u, _ = self.at([(x, 0)])[0]
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.6), S * 1.4)
        for z in (-0.30, 0.05, 0.42):
            _, v = self.at([(0, z)])[0]
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.6), S * 1.4)
            for u, _ in self.around(0.09):
                self.circle(u, v + 0.016, 0.0045, fill=shade(c, 1.45))
        self.scuffs(70, 0.16, 1.4, 0.8)

    def d_panel(self, m):
        """Half of the instrument panel, u to port; the other half is its reflection, so nothing here is lettering."""
        c = tuple(self.spec["c"])
        for x0, x1 in ((0.0, 0.335), (0.335, 0.470), (0.470, 0.995), (0.995, 1.30)):
            self.line(self.at([(x1, 1.97), (x1, 2.47)]), shade(c, 0.5), S * 1.4)
            self.line(self.at([(x1 + 0.004, 1.97), (x1 + 0.004, 2.47)]), shade(c, 1.4), S * 0.8)
        for x, y in [(q, 1.985) for q in np.arange(0.04, 0.95, 0.09)] + [(q, 2.448) for q in np.arange(0.04, 1.28, 0.09)]:
            u, v = self.at([(float(x), y)])[0]
            self.circle(u, v, 0.0045, fill=(112, 114, 114))
        # caution lights, switches and a placard between the screens' groups; vent and lighting knobs outboard
        u, v = self.at([(0.402, 2.300)])[0]
        self.rect(u, v, 0.090, 0.150, fill=(26, 27, 28), outline=(84, 86, 86))
        for i in range(2):
            for j in range(5):
                self.rect(u - 0.020 + 0.040 * i, v - 0.056 + 0.028 * j, 0.034, 0.021, fill=((58, 42, 14), (16, 40, 20), (34, 35, 36), (34, 35, 36), (58, 20, 16))[(i + j) % 5])
        for k in range(3):
            u, v = self.at([(0.370 + 0.034 * k, 2.180)])[0]
            self.switch(u, v, k != 1)
        u, v = self.at([(0.402, 2.030)])[0]
        self.rect(u, v, 0.10, 0.044, fill=(192, 192, 184))
        self.squiggle(u, v, 0.084, 0.034, (40, 40, 40), 3)
        u, v = self.at([(1.135, 2.300)])[0]
        self.circle(u, v, 0.060, fill=(18, 18, 19), outline=(92, 94, 94), width=S * 1.6)
        for k in range(-3, 4):
            self.line([(u - 0.048, v + 0.015 * k), (u + 0.048, v + 0.015 * k)], (66, 68, 68), S * 1.4)
        for k in range(4):
            u, v = self.at([(1.050 + 0.052 * k, 2.180)])[0]
            self.circle(u, v, 0.013, fill=(20, 20, 21), outline=(130, 132, 132))
            self.line([(u, v), (u + 0.006, v + 0.010)], PALE, S)
        u, v = self.at([(0.73, 2.030)])[0]
        for k in range(-5, 6):
            self.switch(u + 0.042 * k, v, (k * 7) % 3 != 0, 0.9)
            self.line([(u + 0.042 * k - 0.010, v - 0.026), (u + 0.042 * k + 0.010, v - 0.026)], PALE, S * 0.8)

    def d_mfd_bezel(self, w, h):
        self.rect(0, 0, w + 0.008, h + 0.008, fill=(6, 7, 8), outline=(78, 80, 82), width=S * 1.2)
        for k in range(6):                                    # line keys down the sides, then across the top and foot
            v = -h * 0.42 + h * 0.84 * k / 5
            for s in (-1, 1):
                self.rect(s * (w / 2 + 0.016), v, 0.015, 0.017, fill=(66, 68, 70), outline=(16, 16, 16))
        for k in range(5):
            u = -w * 0.40 + w * 0.80 * k / 4
            for s in (-1, 1):
                self.rect(u, s * (h / 2 + 0.017), 0.018, 0.013, fill=(66, 68, 70), outline=(16, 16, 16))
        for a in (-1, 1):
            for b in (-1, 1):
                self.circle(a * (w / 2 + 0.018), b * (h / 2 + 0.020), 0.0075, fill=(24, 25, 26), outline=(120, 122, 124))

    def d_standby_bezel(self):
        self.rect(0, 0, 0.110, 0.110, fill=(6, 7, 8), outline=(84, 86, 88), width=S * 1.2)
        self.screw4(0, 0, self.W * 0.88, self.H * 0.88)

    def d_clock(self, r):
        self.circle(0, 0, r * 1.1, fill=(22, 22, 23))
        self.circle(0, 0, r, fill=(10, 10, 11), outline=(120, 122, 124), width=S * 1.4)
        for k in range(12):
            a = math.radians(30 * k)
            self.line([(r * 0.72 * math.cos(a), r * 0.72 * math.sin(a)), (r * 0.88 * math.cos(a), r * 0.88 * math.sin(a))], PALE, S)
        for a, q in ((62, 0.46), (200, 0.66)):
            self.line([(0, 0), (r * q * math.cos(math.radians(a)), r * q * math.sin(math.radians(a)))], PALE, S * 1.4)

    def d_trim_gauge(self, r):
        self.circle(0, 0, r * 1.1, fill=(22, 22, 23))
        self.dial(0, 0, r, hand=0.35, red=(-45, -10))

    def d_fire_pull(self):
        self.stripes(0, 0, self.W, self.H, pitch=0.010)
        self.rect(0, 0, self.W * 0.62, self.H * 0.62, fill=(176, 36, 28))

    def d_glareshield(self):
        c = tuple(self.spec["c"])
        self.line([(-self.W / 2, -self.H / 2 + 0.018), (self.W / 2, -self.H / 2 + 0.018)], shade(c, 1.45), S)
        self.scuffs(50, 0.06, 1.3, 0.8)

    def d_compass(self):
        self.rect(0, -0.002, self.W * 0.78, self.H * 0.50, fill=(12, 12, 12), outline=(96, 98, 98))
        for k in range(-3, 4):
            self.line([(k * self.W * 0.10, -0.012), (k * self.W * 0.10, 0.002 if k % 2 else 0.008)], PALE, S)
        self.line([(0, -self.H * 0.24), (0, self.H * 0.22)], (220, 120, 40), S)

    def d_master(self):
        self.rect(-self.W * 0.24, 0, self.W * 0.42, self.H * 0.66, fill=(70, 22, 18), outline=(120, 60, 50))
        self.rect(self.W * 0.24, 0, self.W * 0.42, self.H * 0.66, fill=(84, 62, 18), outline=(130, 104, 50))

    def d_cant(self):
        self.screw4(0, 0, self.W * 0.95, self.H * 0.95)

    def block(self, u, v, w, h, c=(30, 31, 32)):
        """Front of a control box, between its quarter-turn screws."""
        self.rect(u, v, w, h, fill=c, outline=(84, 86, 88), width=S * 1.0)
        self.screw4(u, v, w - 0.014, h - 0.012, 0.0036, (128, 130, 130))

    def d_radios(self):
        """Centre console from above, the far edge up: two columns of control boxes."""
        W_, H_ = self.W, self.H
        lw = W_ * 0.485
        green = (96, 214, 110)
        cols = ((-1, ((0.170, "COMM 1", "tune"), (0.170, "IFF", "keys"), (0.200, "HF", "two"), (0.210, "STEER", "big"), (0.250, "INTERCOM", "switches"))),
                (1, ((0.170, "COMM 2", "tune"), (0.240, "AFCS", "big"), (0.130, "TRIM", "switches"), (0.200, "NAV", "two"), (0.260, "EMERGENCY", "guard"))))
        for side, rows in cols:
            v = H_ / 2
            u = side * W_ * 0.25
            for f, name, kind in rows:
                h = H_ * f
                v -= h / 2
                self.block(u, v, lw, h - 0.004)
                self.text(u, v + h * 0.36, 0.017, name, PALE)
                if kind == "tune":
                    x = u + side * lw * 0.14
                    self.rect(x, v - h * 0.02, lw * 0.50, h * 0.36, fill=(8, 18, 11))
                    self.text(x, v - h * 0.02, 0.022, "243.00" if side < 0 else "118.35", green)
                    for q in range(4):
                        self.rect(x - lw * 0.18 + lw * 0.12 * q, v - h * 0.34, lw * 0.09, h * 0.12, fill=(62, 64, 66))
                elif kind == "keys":
                    for i in range(6):
                        for j in range(3):
                            self.rect(u - lw * 0.36 + lw * 0.145 * i, v - h * 0.34 + h * 0.20 * j, lw * 0.11, h * 0.13, fill=(66, 68, 70))
                elif kind == "big":
                    for q in range(9):
                        a = math.radians(210 - 30 * q)
                        self.line([(u + 0.032 * math.cos(a), v - h * 0.08 + 0.032 * math.sin(a)), (u + 0.039 * math.cos(a), v - h * 0.08 + 0.039 * math.sin(a))], PALE, S * 1.2)
                    for q in (-1, 1):
                        self.rect(u + q * lw * 0.36, v - h * 0.08, lw * 0.12, h * 0.16, fill=(74, 52, 16) if q > 0 else (16, 50, 22), outline=(96, 98, 98))
                elif kind == "two":
                    self.rect(u, v - h * 0.06, lw * 0.26, h * 0.22, fill=(8, 18, 11))
                    self.squiggle(u, v - h * 0.06, lw * 0.22, h * 0.14, green, 2)
                elif kind == "switches":
                    for q in range(5):
                        x = u - lw * 0.34 + lw * 0.17 * q
                        self.switch(x, v - h * 0.10, q % 2 == 0)
                        self.line([(x - 0.009, v - h * 0.10 - 0.020), (x + 0.009, v - h * 0.10 - 0.020)], PALE, S)
                else:
                    self.stripes(u, v - h * 0.08, lw * 0.78, h * 0.46, pitch=0.014)
                    self.rect(u, v - h * 0.08, lw * 0.66, h * 0.34, fill=(30, 31, 32))
                    for q in (-1, 1):
                        self.rect(u + q * lw * 0.16, v - h * 0.08, 0.018, h * 0.24, fill=(172, 38, 30))
                v -= h / 2

    def d_kick(self):
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W * 0.88, self.H * 0.80, outline=shade(c, 1.5), width=S * 1.2)
        self.scuffs(16, 0.06, 1.6, 0.8)

    def d_cdu(self):
        """Control display unit: screen well at the top, then rows of keys."""
        W_, H_ = self.W, self.H
        self.rect(0, 0.074, 0.142, 0.110, fill=(5, 6, 6), outline=(84, 86, 88), width=S * 1.2)
        for s in (-1, 1):
            for j in range(4):
                self.rect(s * 0.084, 0.044 + 0.020 * j, 0.014, 0.011, fill=(70, 72, 74), outline=(14, 14, 14))
        keys = ["ABCDEFG", "HIJKLMN", "OPQRSTU", "VWXYZ/-", "1234567"]
        for j, row in enumerate(keys):
            for i, ch in enumerate(row):
                u, v = -W_ * 0.39 + W_ * 0.13 * i, -0.004 - 0.0245 * j
                self.rect(u, v, W_ * 0.108, 0.0195, fill=(54, 56, 58), outline=(12, 12, 12))
                self.text(u, v, 0.0115, ch, PALE)
        for q in (-0.36, 0.36):
            self.circle(W_ * q, -H_ * 0.455, 0.0055, fill=(110, 112, 112))

    def d_pointer(self):
        self.rect(0, 0, self.W * 0.10, self.H, fill=PALE)

    def d_overhead(self):
        """Overhead panel, aft edge up, as read from the seats."""
        if self.W < 0.5:
            return super().d_overhead()
        W_, H_ = self.W, self.H
        cols = ((-W_ * 0.335, W_ * 0.30), (0.0, W_ * 0.345), (W_ * 0.335, W_ * 0.30))
        names = (("LIGHTING", "EMERG EXIT", "HEATING", "WIPERS"), ("HOIST", "FUEL CONT", "START", "ENG COND"), ("ANTI ICE", "WINDSHIELD", "CARGO HOOK", "HYD"))
        for (u, w), labels in zip(cols, names):
            v = H_ / 2 - 0.006
            for k, name in enumerate(labels):
                h = (H_ - 0.012) * (0.20, 0.27, 0.23, 0.30)[k]
                self.block(u, v - h / 2, w - 0.006, h - 0.005, (34, 35, 36))
                self.text(u, v - 0.017, 0.020, name, PALE)
                for q in range(4 if not (u == 0.0 and k in (1, 3)) else 0):
                    x = u - w * 0.36 + w * 0.24 * q
                    if (k + q) % 3:
                        self.switch(x, v - h * 0.62, (q + k) % 2 == 0)
                        self.line([(x - 0.013, v - h * 0.62 + 0.026), (x + 0.013, v - h * 0.62 + 0.026)], PALE, S * 0.8)
                    else:
                        self.circle(x, v - h * 0.62, 0.019, outline=PALE, width=S * 0.8)
                v -= h
        for x in (-0.055, 0.055):                            # striped guards of the fuel jettison switches, quadrant of the levers
            self.stripes(x, 0.100, 0.050, 0.075, pitch=0.010)
            self.rect(x, 0.100, 0.028, 0.052, fill=(40, 41, 42))
        for x in (-0.030, 0.030):
            self.rect(x, -0.225, 0.016, 0.120, fill=(10, 10, 10))
        for q, t in ((-0.170, "FLT"), (-0.225, "GND"), (-0.280, "STOP")):
            self.text(0.085, q, 0.013, t, PALE)

    def d_pocket(self):
        c = tuple(self.spec["c"])
        self.line([(-self.W * 0.46, self.H * 0.22), (self.W * 0.46, self.H * 0.22)], shade(c, 1.4), S * 1.6)
        self.rect(0, 0, self.W * 0.92, self.H * 0.90, outline=shade(c, 0.6), width=S * 1.2)
        self.rect(self.W * 0.08, self.H * 0.34, self.W * 0.5, self.H * 0.22, fill=(206, 202, 186))

    def d_cushion(self):
        self.scuffs(6, 0.05, 1.2, 0.85)

    def d_cushion_top(self):
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W * 0.86, self.H * 0.86, outline=shade(c, 0.62), width=S * 1.6)
        for q in (-0.20, 0.06, 0.28):
            self.line([(-self.W * 0.42, self.H * q), (self.W * 0.42, self.H * q)], shade(c, 0.70), S * 1.6)
            self.line([(-self.W * 0.42, self.H * q - 0.006), (self.W * 0.42, self.H * q - 0.006)], shade(c, 1.22), S)
        self.scuffs(12, 0.06, 1.25, 0.85)

    def d_cushion_back(self):
        self.d_cushion_top()

    def d_plate(self, *a):
        if a:
            return super().d_plate(*a)
        self.rect(0, 0, self.W * 0.86, self.H * 0.90, outline=shade(self.spec["c"], 0.62), width=S * 1.2)

    def d_grip(self):
        for v in np.arange(-self.H / 2, self.H / 2, 0.012):
            self.line([(-self.W / 2, v), (self.W / 2, v)], (18, 18, 19), S)

    def d_thrust_head(self):
        self.circle(-self.W * 0.22, 0, 0.011, fill=(170, 36, 28), outline=(16, 16, 16))
        self.circle(self.W * 0.20, self.H * 0.12, 0.013, fill=(20, 20, 21), outline=(140, 142, 142))
        self.switch(self.W * 0.02, -self.H * 0.16)

    def d_pedal(self):
        for q in (-0.30, -0.10, 0.10, 0.30):
            self.line([(-self.W * 0.44, self.H * q), (self.W * 0.44, self.H * q)], (120, 122, 122), S * 2)

    def d_checklist(self):
        self.rect(0, 0, self.W * 0.96, self.H * 0.96, fill=(224, 220, 200), outline=(140, 136, 120))
        self.rect(0, self.H * 0.40, self.W * 0.80, self.H * 0.09, fill=(40, 60, 110))
        self.squiggle(0, -self.H * 0.06, self.W * 0.76, self.H * 0.72, (70, 70, 70), 9)

    def d_map(self, *a):
        if a:
            return super().d_map(*a)
        self.rect(0, 0, self.W, self.H, fill=(204, 206, 178))
        for k in range(7):
            u, v = (self.rng.random(2) - 0.5) * (self.W * 0.8, self.H * 0.8)
            self.circle(u, v, 0.016 + 0.02 * self.rng.random(), fill=(176, 194, 150))
        for c, w in (((90, 130, 180), 1.6), ((176, 70, 50), 1.2), ((120, 110, 90), 1.0)):
            pts = [(-self.W / 2 + self.W * k / 6, (self.rng.random() - 0.5) * self.H * 0.8) for k in range(7)]
            self.line(pts, c, S * w)
        for q in (-0.25, 0.0, 0.25):
            self.line([(self.W * q, -self.H / 2), (self.W * q, self.H / 2)], (160, 160, 140), S * 0.7)

    def d_bottle(self):
        self.rect(0, self.H * 0.10, self.W, self.H * 0.30, fill=(60, 110, 176))
        self.line([(-self.W * 0.2, -self.H * 0.4), (-self.W * 0.2, self.H * 0.4)], (226, 240, 244), S * 1.6)


# ------------------------------------------------------------------ the sheet

def weather(p, n, d):
    """Amounts of dust, soot, oil at points p with normals n, scaled by d."""
    y, z, x = p[:, 1], p[:, 2], np.abs(p[:, 0])
    patch = 0.5 + 0.5 * noise3(p, 2.6, 31)
    run = 0.5 + 0.5 * noise3(p * (1, 0.22, 1), 9.0, 32)                              # streaks running down
    flow = 0.5 + 0.5 * noise3(p * (1, 1, 0.16), 8.0, 33)                             # and back along the hull
    low = 1 - step(y, 0.55, 1.55)
    dust = d * np.clip(0.34 * low * (0.4 + 0.8 * patch) + 0.10 * np.clip(n[:, 1], 0, 1) * patch + 0.06 * run, 0, 0.60)
    behind = step(-z, 11.9, 13.2)
    soot = np.exp(-((y - 4.02) / 0.55) ** 2) * behind * (0.45 + 0.55 * flow) * (x < 2.2) + 0.5 * np.exp(-((y - 3.45) / 0.40) ** 2) * behind * flow
    soot = d * np.clip(soot * 0.72, 0, 0.70) * (p[:, 2] > -14.6)
    leak = step(noise3(p * (1, 0.16, 1), 5.0, 41) + 0.35 * noise3(p, 17.0, 42), 0.46, 0.80)
    heads = np.exp(-((z + 0.9) / 1.3) ** 2) + np.exp(-((z + 11.0) / 1.8) ** 2)        # oil below the gearboxes and round the engines
    oil = d * leak * (0.18 * heads * (y > 2.2) + 0.30 * (n[:, 1] < -0.4) + 0.05)
    return dust, soot, np.clip(oil, 0, 0.5)


def painted(work, fontfile, info):
    """The whole sheet, RGBA."""
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    size, pad = layout["size"], layout["pad"]
    W_, H_ = info["sheet"]
    img = Image.new("RGB", (W_, H_), (40, 40, 40))
    hull, dirt, glass = np.zeros((H_, W_), bool), np.zeros((H_, W_), np.float32), np.zeros((H_, W_), bool)
    P.EDGES["flat2"] = (0.24, 0.10, 3.0)
    lint = []
    for isl in layout["islands"]:
        spec = isl["paint"]
        canvas = Canvas(isl, pad, fontfile, zlib.crc32(json.dumps([spec, isl["bounds"]], sort_keys=True).encode()))
        tile = canvas.render()
        lint += canvas.lint
        if spec["s"] != "flat" and not (spec.get("tube") or spec.get("noedge")):
            tile = P.edge_shade(tile, isl)
        if isl["turned"]:
            tile = tile.transpose(Image.ROTATE_270)
        x, y = isl["rect"][:2]
        img.paste(tile, (x, y))
        box = (slice(y, y + tile.height), slice(x, x + tile.width))
        hull[box], dirt[box], glass[box] = bool(spec.get("body")), spec.get("dirt", 0.0), spec["s"] == "flat"
    print("  lettering:", sorted(set(lint))[:10], len(set(lint)))
    rgb = np.asarray(img, np.float32).copy()
    pos, nrm, hit = Q.places(work, size)
    pos, nrm, hit = pos[:H_], nrm[:H_], hit[:H_]
    at = np.nonzero(hit & ~glass)
    p, n, col = pos[at].astype(np.float64), nrm[at], rgb[at]
    k = hull[at]
    # faded paint outside: cooler and lighter on top, worn round the edges of the panels
    fade = 0.050 * noise3(p, 1.1, 21) + 0.040 * noise3(p, 5.5, 22) + 0.025 * noise3(p, 22.0, 23)
    col = col * np.where(k, 1 + fade, 1 + 0.45 * fade)[:, None]
    col = col * np.where(k, np.interp(n[:, 1], (-1, -0.3, 0.0, 0.35, 1), (0.74, 0.86, 0.98, 1.06, 1.08)), 1.0)[:, None]
    dust, soot, oil = weather(p, n, dirt[at])
    for q, c in ((dust, DUST), (oil, OIL), (soot, SOOT)):
        col = col * (1 - q[:, None]) + c * q[:, None]
    chip = k & (noise3(p, 40.0, 51) + 0.25 * noise3(p, 9.0, 52) > 1.02)
    col[chip] = col[chip] * 0.45 + np.array((132, 134, 128)) * 0.55
    rgb[at] = col
    ao = np.asarray(Image.open(os.path.join(work, "ao.png")).convert("L"), np.float32)[:H_] / 255
    soft = ao.copy()
    for axis in (0, 1):
        soft = (np.roll(soft, 1, axis) + soft * 2 + np.roll(soft, -1, axis)) / 4
    rgb *= (AO_FLOOR + (1 - AO_FLOOR) * np.clip(soft * 1.06, 0, 1))[..., None]
    out = np.zeros((H_, W_, 4), np.uint8)
    out[..., :3] = np.clip(np.round(rgb / 2) * 2, 0, 254)
    out[..., 3] = 255
    out[glass] = PANE
    return out


# ------------------------------------------------------------------ the model

def quat_x(deg):
    a = math.radians(deg) / 2
    return [math.sin(a), 0.0, 0.0, math.cos(a)]


def clip(m, node, path, times, values, kind):
    t = m.accessor(np.array(times, "<f4").reshape(-1, 1), 5126, "SCALAR", None, True)
    v = m.accessor(np.array(values, "<f4"), 5126, kind, None)
    for i in (t, v):
        m.doc["bufferViews"][m.doc["accessors"][i]["bufferView"]].pop("target", None)
    m.doc["animations"] = [a for a in m.doc.get("animations", []) if a["name"] != node]
    m.doc["animations"].append({"name": node, "samplers": [{"input": t, "interpolation": "LINEAR", "output": v}], "channels": [{"sampler": 0, "target": {"node": m.index[node], "path": path}}]})


BOX_FACES = [(0, 2, 1), (0, 3, 2), (4, 5, 6), (4, 6, 7), (0, 1, 5), (0, 5, 4), (3, 7, 6), (3, 6, 2), (1, 2, 6), (1, 6, 5), (0, 4, 7), (0, 7, 3)]


def solid(m, node, corners):
    """Give a collision or hit node these eight corners: (x0 y0 z0), (x1 y0 z0), (x1 y1 z0), (x0 y1 z0), then the same at z1."""
    i, w = m.worlds[node]
    inv = np.linalg.inv(w)
    c = np.array(corners, float)
    pos = (c @ inv[:3, :3].T + inv[:3, 3]).astype("<f4")
    idx = np.array(BOX_FACES, "<u2").reshape(-1, 1)
    a = m.accessor(pos, 5126, "VEC3", 34962, True)
    b = m.accessor(idx, 5123, "SCALAR", 34963)
    m.doc["meshes"].append({"name": node, "primitives": [{"attributes": {"POSITION": a}, "indices": b}]})
    m.doc["nodes"][i]["mesh"] = len(m.doc["meshes"]) - 1


def block(lo, hi):
    return [(x, y, z) for z in (lo[2], hi[2]) for x, y in ((lo[0], lo[1]), (hi[0], lo[1]), (hi[0], hi[1]), (lo[0], hi[1]))]


def wedge(x, lo, hi):
    """Slab across the aircraft between two stations: lo, hi = (z, y below, y above)."""
    return [(a, y, q[0]) for q in (lo, hi) for a, y in ((-x, q[1]), (x, q[1]), (x, q[2]), (-x, q[2]))]


def assemble(work, info, size):
    raw = os.path.join(work, "source.glb")
    with open(raw, "wb") as f:
        f.write(subprocess.run(["git", "show", "%s:src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/aircraft/ch47/ch47.glb" % info["source"]],
                               cwd=P.ROOT, check=True, capture_output=True).stdout)
    m = Z.Model(raw)
    doc = m.doc
    W_, H_ = info["sheet"]
    for o in [o["name"] for o in doc["nodes"] if o["name"].startswith("screen_")]:
        m.remove([o])
    m.index = {o["name"]: i for i, o in enumerate(doc["nodes"])}
    m.worlds = Z.worlds_of(doc)
    for o in doc["nodes"]:
        if "mesh" in o and not o["name"].startswith(("collider", "hit_")):
            o.pop("mesh")
    # materials: everything on the one sheet, glass a copy of the paint but for the blending
    main = next(q for q in doc["materials"] if q["name"] == "paint")
    doc["materials"] = [main]
    for name, extra in (("interior_decor", {"alphaMode": "MASK", "alphaCutoff": 0.5}), ("glass_armor:windshield", {"alphaMode": "BLEND", "doubleSided": True}), ("glass_armor:window", {"alphaMode": "BLEND", "doubleSided": True})):
        doc["materials"].append({"name": name, "pbrMetallicRoughness": copy.deepcopy(main["pbrMetallicRoughness"]), **extra})
    for name in info["screens"]:
        doc["materials"].append({"name": "screen_" + name, "doubleSided": True, "alphaMode": "OPAQUE", "extras": {"textureSlot": "screen_" + name},
                                 "pbrMetallicRoughness": {"baseColorFactor": [0.02, 0.02, 0.02, 1], "metallicFactor": 0, "roughnessFactor": 0.5}})
    m.names = [q["name"] for q in doc["materials"]]
    hinge = info["hinges"]
    root = doc["nodes"][doc["scenes"][0]["nodes"][0]]["name"]
    parent = {"seats_l_legs": "seats_l", "seats_r_legs": "seats_r", "gun_window_l": root}
    hubs = {"rotor": (0.0, 4.657, -0.289), "rotor_aft": (0.0, 6.013, -12.235)}
    for hub, c in hubs.items():
        doc["nodes"][m.index[hub]]["translation"] = list(c)
        for k in range(3):                                    # flapping hinge of each blade, 0.30 m out along its arm
            a = 2 * math.pi * k / 3
            arm = "%s_arm_%d" % (hub, k)                      # turned to its blade, so that the blade itself rests unturned
            Q.child(m, arm, hub, translation=[0.30 * math.sin(a), 0.0, 0.30 * math.cos(a)], rotation=[0.0, math.sin(a / 2), 0.0, math.cos(a / 2)])
            Q.child(m, "%s_blade_%d" % (hub, k), arm)
    for name in ("stick", "stick_2", "cargo_doors"):
        doc["nodes"][m.index[name]]["translation"] = list(hinge[name])
        doc["nodes"][m.index[name]].pop("rotation", None)
    for name in ("interior", "glass_windshield", "glass_cockpit", "glass_cabin"):
        Q.child(m, name)
    for name in ("seats_l", "seats_r", "collective", "collective_2", "pedal_l", "pedal_r"):
        Q.child(m, name, translation=list(hinge[name]))
    for name in ("seats_l_legs", "seats_r_legs"):
        Q.child(m, name, parent[name], translation=[a - b for a, b in zip(hinge[name], hinge[parent[name]])])
    m.worlds = Z.worlds_of(doc)
    # drawn meshes
    data = np.load(os.path.join(work, "mesh.npz"))
    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    inside = ("interior", "seats", "stick", "collective", "pedal")
    for name in built:
        if "@" in name:
            continue
        rows = {}
        for part in [name] + [b for b in built if b == name + "@glass"]:
            idx = data[part + "|i"]
            mat = "glass_armor:windshield" if part == "glass_windshield" else "glass_armor:window" if "glass" in part else "interior_decor" if part.startswith(inside) else "paint"
            n = data[part + "|n"][idx]
            uv = data[part + "|t"][idx] * (1.0, size / H_)
            rows[mat] = (data[part + "|p"][idx], n / np.linalg.norm(n, axis=1, keepdims=True), uv)
        m.write(name, rows)
    for name, quads in info["screens"].items():
        Q.child(m, "screen_" + name)
        pos, nrm, uv = [], [], []
        for q in quads:
            u0, v0, u1, v1 = q["uv"]
            c, t = q["at"], [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
            for i in (0, 3, 2, 0, 2, 1):
                pos.append(c[i]), nrm.append(q["n"]), uv.append(t[i])
        m.write("screen_" + name, {"screen_" + name: (np.array(pos), np.array(nrm), np.array(uv))})
    # moving parts
    f = np.linspace(0, 1, 25)
    ease = f * f * (3 - 2 * f)
    clip(m, "cargo_doors", "rotation", f * 1.6, [quat_x(-37.0 * e) for e in ease], "VEC4")
    for s, name in ((1, "gun_window_l"), (-1, "gun_window_r")):       # out of the frame, up clear of the fuel pod, then back along the skin
        base = np.array(doc["nodes"][m.index[name]]["translation"])
        clip(m, name, "translation", f * 1.0, [base + (s * 0.062 * min(1.0, e * 8), 0.240 * min(1.0, max(0.0, (e - 0.12) / 0.22)), -0.880 * max(0.0, (e - 0.30) / 0.70)) for e in ease], "VEC3")
    ramp = doc["nodes"][m.index["ramp"]]["extras"]["combinedassault"]
    ramp["x_rot_min"] = -64.0
    sockets(m)
    solids(m)
    doc["samplers"][doc["textures"][0]["sampler"]] = {"magFilter": 9728, "minFilter": 9728}
    Q.tidy(m)
    return m


def sockets(m):
    at = lambda name, *p: m.doc["nodes"][m.index[name]].__setitem__("translation", list(p))
    for s, who in ((1, "pilot"), (-1, "copilot")):
        at("socket_seat_" + who, s * 0.740, 2.764, -0.120)
        at("socket_view_" + who, s * 0.740, 2.764, -0.120)
    at("socket_light", 0.0, 0.700, 0.380)
    at("socket_light_nav_l", 1.965, 1.655, -2.850)
    at("socket_light_nav_r", -1.965, 1.655, -2.850)
    at("socket_light_nav_tail", 0.0, 5.520, -14.390)
    at("decoy_flare", 0.0, 2.430, -10.740)
    at("socket_bolt_decoy_flare_0", 1.700, 0.0, 0.0)
    at("socket_bolt_decoy_flare_1", -1.700, 0.0, 0.0)
    at("socket_hitch_cargo_hook", 0.0, 0.600, -5.800)


def solids(m):
    """Collision boxes round the new shape; the hold stays hollow from the ramp to the pilots' bulkhead."""
    a = math.radians(33.0)
    lip = (-11.202 - 2.120 * math.cos(a), 0.978 + 2.120 * math.sin(a))
    d = (0.120 * math.sin(a), 0.120 * math.cos(a))
    boxes = {
        "collider_body_0": block((-1.50, 0.780, -11.20), (1.50, 0.980, -0.64)), "collider_body_1": block((1.45, 0.980, -11.20), (1.60, 3.500, -0.64)), "collider_body_2": block((-1.60, 0.980, -11.20), (-1.45, 3.500, -0.64)),
        "collider_body_3": block((-1.45, 3.600, -11.20), (1.45, 3.800, -0.64)), "collider_body_4": wedge(1.45, (-0.62, 0.820, 3.600), (1.52, 1.350, 2.150)), "collider_body_5": block((-0.60, 3.640, -1.95), (0.60, 4.450, 0.33)),
        "collider_body_6": block((-0.56, 3.500, -14.36), (0.56, 5.860, -9.20)), "collider_body_8": block((1.35, 0.0, -3.28), (1.89, 0.800, -2.62)), "collider_body_9": block((-1.89, 0.0, -3.28), (-1.35, 0.800, -2.62)),
        "collider_body_10": block((1.47, 0.0, -11.35), (1.76, 0.900, -10.69)), "collider_body_11": block((-1.76, 0.0, -11.35), (-1.47, 0.900, -10.69)),
        "collider_ramp_7": [(x, y, z) for (z, y) in ((lip[0] + 0.0, lip[1]), (-11.202, 0.978)) for x, y, z in ((-1.34, y - d[1], z - d[0]), (1.34, y - d[1], z - d[0]), (1.34, y, z), (-1.34, y, z))],
        "hit_engine_1": block((1.00, 3.66, -11.80), (1.80, 4.44, -9.15)), "hit_engine_2": block((-1.80, 3.66, -11.80), (-1.00, 4.44, -9.15)),
        "hit_fuel_1": block((1.50, 0.86, -10.40), (1.90, 1.92, -2.45)), "hit_fuel_2": block((-1.90, 0.86, -10.40), (-1.50, 1.92, -2.45)),
    }
    extra = {"tail roof": wedge(1.40, (-14.25, 2.960, 3.080), (-11.20, 3.540, 3.700)), "fuel pod l": block((1.60, 0.740, -11.30), (1.935, 2.050, -2.10)), "fuel pod r": block((-1.935, 0.740, -11.30), (-1.60, 2.050, -2.10)),
             "engine l": block((1.00, 3.600, -12.60), (1.865, 4.515, -9.05)), "engine r": block((-1.865, 3.600, -12.60), (-1.00, 4.515, -9.05))}
    for k, (name, c) in enumerate(extra.items()):
        node = "collider_body_%d" % (12 + k)
        Q.child(m, node, extras={"combinedassaultRole": "collider", "gemrenderHidden": True, "combinedassault": {"name": name}})
        boxes[node] = c
    for o in m.doc["nodes"]:                                   # their frames go to the origin: the corners say it all
        if o["name"] in boxes and o["name"] != "collider_ramp_7":
            o.pop("translation", None)
    m.worlds = Z.worlds_of(m.doc)
    for node, c in boxes.items():
        solid(m, node, c)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    with open(os.path.join(args.work, "outer.json")) as f:
        info = json.load(f)
    folder = args.out or os.path.join(P.PACK, "models/aircraft", NAME)
    texture = os.path.join(args.out or os.path.join(P.PACK, "textures/aircraft", NAME), NAME + ".png")
    os.makedirs(folder, exist_ok=True)
    P.Canvas = Canvas
    sheet = painted(args.work, args.font, info)
    m = assemble(args.work, info, info["sheet"][0])
    path = os.path.join(folder, NAME + ".glb")
    P.glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    rotor_blades.split(path)
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    Image.fromarray(sheet, "RGBA").save(texture, optimize=True)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"), os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Paint a pickup's bodywork (exterior_hilux.py, exterior_lc79.py) and put it round the finished cab.

    python3 tools/internal/truck_paint.py <work dir> --cab <model with the interior> [--out dir] [--font file.ttf]

The cab model comes from interior_hilux_paint.py / interior_lc79_paint.py; its exterior is dropped, its interior keeps its
texels on the new, larger sheet. Panels are drawn in the coordinates they were cut in. Camouflage, dust, mud and wear are laid
on afterwards by each texel's place in the world, so that they run on across seams and doors.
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
import interior_hilux_paint as H  # noqa: E402
import interior_kamaz_paint as Z  # noqa: E402
import interior_m1a2_paint as P  # noqa: E402

glb = P.glb
S = P.S
shade = P.shade
PANE = (111, 149, 149, 89)                 # see-through, on the truck's own sheet: the game paints no model with untextured meshes
AO_FLOOR = 0.42
DUST = np.array((150, 130, 102), np.float32)
MUD = np.array((92, 76, 58), np.float32)


def mix(a, b, t):
    return tuple(int(x + (y - x) * t) for x, y in zip(a, b))


class Canvas(H.Canvas):
    """Decals of the bodywork. Panels cut in body coordinates are drawn in them: see at()."""

    def at(self, pts):
        return [(u - self.cu, v - self.cv) for u, v in pts]

    def seam(self, pts, width=1.2, closed=False, depth=0.36):
        """Gap between two panels: a dark line with a lit edge under it."""
        c = self.spec["c"]
        pts = self.at(pts)
        pts = pts + pts[:1] if closed else pts
        self.line([(u + 0.006, v - 0.006) for u, v in pts], shade(c, 1.16), S * 0.9)
        self.line(pts, shade(c, depth), S * width)

    def crease(self, pts, k=0.12):
        """Pressed line: light above, shade below."""
        c = self.spec["c"]
        pts = self.at(pts)
        self.line([(u, v + 0.006) for u, v in pts], shade(c, 1 + k), S * 1.4)
        self.line([(u, v - 0.006) for u, v in pts], shade(c, 1 - k), S * 1.6)

    def fillpoly(self, pts, c):
        self.poly(self.at(pts), c)

    def dots(self, pts, r, c):
        for u, v in self.at(pts):
            self.circle(u, v, r, fill=tuple(c))

    def around(self, pitch, n=None):
        n = n or max(1, int(round(self.W / pitch)))
        return [(-self.W / 2 + self.W * (k + 0.5) / n, self.W / n) for k in range(n)]

    def gradient(self, u, v, w, h, top, bottom, steps=10):
        for k in range(steps):
            self.rect(u, v + h / 2 - h * (k + 0.5) / steps, w, h / steps * 1.15, fill=mix(top, bottom, k / max(1, steps - 1)))

    # ---- body panels

    def d_flare(self):
        c = self.spec["c"]
        self.line([(-self.W / 2, -self.H * 0.30), (self.W / 2, -self.H * 0.30)], shade(c, 1.12), S * 2)
        self.line([(-self.W / 2, self.H * 0.47), (self.W / 2, self.H * 0.47)], shade(c, 0.42), S * 1.4)
        for u, _ in self.around(0.36):
            self.circle(u, -self.H * 0.44, 0.006, fill=shade(c, 0.4))

    def d_hilux_front(self, m):
        c = self.spec["c"]
        # valance and the chin under it are bare plastic
        self.fillpoly([(0, 0.50), (1.10, 0.50), (1.40, 0.62), (0.95, 0.655), (0, 0.650)], (44, 45, 47))
        self.crease([(0, 0.655), (0.95, 0.660), (1.40, 0.640)], 0.2)
        self.seam(m["seam"])
        self.seam(m["lamp"], 1.4, True, 0.25)
        self.seam([(m["door"], 0.60), (m["door"], 1.70)], 1.6)
        self.line(self.at(m["arch"]), shade(c, 0.35), S * 2)
        self.crease([(0.0, 1.085), (0.50, 1.090), (0.80, 1.130), (1.05, 1.185)], 0.10)
        self.crease([(0.0, 0.955), (0.60, 0.955), (1.05, 0.965)], 0.10)
        self.crease([(s, 1.47 - 0.02 * k) for k, s in enumerate((1.75, 2.1, 2.5))], 0.08)
        # tow hook's lid, washer's lid, side repeater
        self.seam([(0.300, 0.680), (0.370, 0.680), (0.370, 0.735), (0.300, 0.735)], 1.0, True)
        self.seam([(0.725, 1.150), (0.800, 1.158), (0.800, 1.188), (0.725, 1.180)], 1.0, True)
        s = m["repeater"]
        self.rect(s - self.cu, 1.300 - self.cv, 0.075, 0.032, fill=(214, 126, 34), outline=(60, 44, 24))

    def d_captop(self):
        c = self.spec["c"]
        self.line([(-self.W / 2, 0), (self.W / 2, 0)], shade(c, 1.07), S * 4)

    def d_hilux_bonnet(self):
        c = self.spec["c"]
        self.crease([(0.600, 1.75), (0.575, 2.3), (0.530, 2.9), (0.515, 3.10)], 0.13)
        self.seam([(0.0, 1.698), (0.45, 1.688), (0.80, 1.666), (1.060, 1.655)], 1.2)
        self.seam([(1.061, 1.66), (1.045, 2.20), (1.015, 2.60), (0.985, 2.93)], 1.4)
        for u, v in ((0.40, 1.80), (0.43, 1.80)):
            self.rect(u - self.cu, v - self.cv, 0.016, 0.026, fill=(26, 26, 27))

    def d_scoop(self):
        self.crease([(0.28, 2.05), (0.30, 2.45)], 0.10)

    def d_cowl_vents(self):
        for u, w in self.around(0.030):
            self.line([(u, -self.H * 0.28), (u, self.H * 0.28)], (12, 12, 13), S * 1.2)

    def d_hilux_roof(self):
        for u in (0.18, 0.46):
            self.crease([(u, -1.22), (u, 0.40)], 0.10)
        self.seam([(0.765, -1.46), (0.765, 0.74)], 1.6, depth=0.30)
        self.circle(0.0 - self.cu, 0.640 - self.cv, 0.020, fill=(24, 24, 25))

    def d_cab_side(self):
        self.crease([(-1.40, 0.930), (-1.32, 0.930)])

    def d_cab_back(self):
        c = self.spec["c"]
        for k in range(5):
            v = 1.745 - 0.030 * k
            self.seam([(0.0, v), (0.82, v)], 1.0)
        self.seam([(0.0, 1.56), (0.95, 1.56)], 1.2)

    def d_sill(self):
        self.line([(-self.W / 2, self.H * 0.10), (self.W / 2, self.H * 0.10)], shade(self.spec["c"], 0.72), S * 2)

    def d_hilux_door(self, m):
        c = self.spec["c"]
        o, w = m["outline"], m["window"]
        self.line(self.at(o + o[:1]), shade(c, 0.40), S * 3)
        # black frame round the pane
        big = H_grown(w, 0.026)
        self.fillpoly(big, (28, 28, 29))
        z0, z1 = min(p[0] for p in o), max(p[0] for p in o)
        self.crease([(z0 + 0.02, 0.928), (z1 - 0.02, 0.928)], 0.14)
        self.crease([(z0 + 0.02, 1.630), (z1 - 0.06, 1.630)], 0.07)
        self.line(self.at([(z0, 1.722), (z1, 1.722)]), shade(c, 0.42), S * 1.6)
        hz, hy = (0.175, 1.505) if m["row"] == "front" else (-1.100, 1.530)
        x, y = self.at([(hz, hy)])[0]
        self.ellipse_fill(x, y, 0.075, 0.036, shade(c, 0.62))
        if m["row"] == "front":
            self.circle(x - 0.155, y, 0.010, fill=(150, 150, 150), outline=(40, 40, 40))
            # black corner the mirror stands on
            self.fillpoly([(1.185, 1.745), (1.440, 1.745), (1.290, 1.895), (1.170, 1.880)], (27, 27, 28))

    def ellipse_fill(self, u, v, ru, rv, c):
        x, y, a, b = self.X(u), self.Y(v), self.L(ru), self.L(rv)
        self.d.ellipse([x - a, y - b, x + a, y + b], fill=tuple(c))

    def d_door_inside(self):
        c = self.spec["c"]
        self.rect(0, -self.H * 0.2, self.W * 0.8, self.H * 0.4, outline=shade(c, 0.8), width=S * 1.4)

    def d_bed_side(self, m):
        c = self.spec["c"]
        self.seam(m["lamp"], 1.4, True, 0.25)
        self.line(self.at(m["arch"]), shade(c, 0.35), S * 2)
        self.crease([(0.02, 0.928), (0.12, 0.928)], 0.12)
        self.crease([(1.60, 0.955), (2.42, 1.005)], 0.12)
        self.crease([(0.02, 1.665), (2.40, 1.665)], 0.08)
        self.line(self.at([(0.0, 0.64), (0.0, 1.79)]), shade(c, 0.45), S * 2)

    def d_word(self, text, size):
        c = self.spec["c"]
        self.text(0.002, -0.002, size, text, shade(c, 0.45))
        self.text(0, 0, size, text, (212, 214, 217))

    def d_flap(self):
        self.rect(0, 0, self.W * 0.93, self.H * 0.93, outline=shade(self.spec["c"], 0.40), width=S * 1.4)
        self.circle(self.W * 0.36, 0, 0.008, fill=shade(self.spec["c"], 0.55))

    def d_hilux_gate(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.995, self.H * 0.99, outline=shade(c, 0.45), width=S * 1.6)
        self.crease([(-0.93, 1.005), (0.93, 1.005)], 0.12)
        self.crease([(-0.93, 1.690), (0.93, 1.690)], 0.12)
        self.rect(0 - self.cu, 1.735 - self.cv, 0.360, 0.040, fill=(30, 30, 31), outline=(16, 16, 17))
        self.rect(0 - self.cu, 1.735 - self.cv, 0.320, 0.022, fill=(156, 30, 26))
        self.text(-0.735 - self.cu, 1.640 - self.cv, 0.044, "TOYOTA", (206, 208, 211))
        self.text(0.700 - self.cu, 1.640 - self.cv, 0.056, "HILUX", (206, 208, 211))
        self.text(0.760 - self.cu, 1.080 - self.cv, 0.038, "3.0 D-4D", (196, 198, 201))
        self.circle(0.300 - self.cu, 1.500 - self.cv, 0.011, fill=(146, 148, 150), outline=(40, 40, 40))

    # ---- lamps

    def reflector(self, u, v, r):
        """Fluted bowl with its bulb's cap."""
        x, y = self.at([(u, v)])[0]
        self.circle(x, y, r, fill=(52, 55, 58))
        self.circle(x, y, r * 0.93, fill=(214, 220, 224))
        self.circle(x, y, r * 0.80, fill=(160, 167, 172))
        for k in range(-5, 6):
            w = r * 0.78 * math.sqrt(max(0.0, 1 - (k / 6) ** 2))
            self.line([(x + k * r * 0.13, y - w), (x + k * r * 0.13, y + w)], (222, 227, 231) if k % 2 else (128, 135, 141), S * 1.0)
        self.poly([(x - r * 0.74, y - r * 0.24), (x + r * 0.74, y - r * 0.24), (x + r * 0.50, y - r * 0.60), (x - r * 0.50, y - r * 0.60)], (104, 111, 117))
        self.circle(x, y, r * 0.30, fill=(84, 89, 94))
        self.circle(x, y, r * 0.22, fill=(250, 250, 244))
        self.line([(x - r * 0.56, y + r * 0.50), (x - r * 0.10, y + r * 0.76)], (255, 255, 255), S * 1.6)

    def d_hilux_lamp(self, m):
        """Clear lens over a chromed bowl: main and dipped beam, the side lamp and indicator out towards the tip."""
        o = m["outline"]
        sj, end = m["joint"], max(p[0] for p in o)
        self.gradient(0, 0, self.W, self.H, (206, 213, 218), (134, 141, 147), 24)
        # bezel the beams sit in
        self.fillpoly([(0.60, 1.20), (sj + 0.02, 1.20), (sj + 0.12, 1.34), (sj + 0.04, 1.47), (0.60, 1.47)], (92, 98, 103))
        self.fillpoly([(0.60, 1.405), (sj + 0.07, 1.425), (sj + 0.03, 1.47), (0.60, 1.47)], (150, 157, 162))
        self.reflector(0.742, 1.322, 0.098)
        self.reflector(0.940, 1.352, 0.072)
        for k in range(9):
            u = sj + 0.10 + (end - sj - 0.12) * k / 9
            self.line(self.at([(u, 1.26), (u + 0.02, 1.48)]), (232, 236, 239) if k % 2 else (160, 167, 172), S * 1.2)
        self.fillpoly([(sj + 0.13, 1.372), (sj + 0.25, 1.386), (sj + 0.24, 1.424), (sj + 0.13, 1.416)], (220, 148, 62))
        self.line(self.at(o + o[:1]), (30, 31, 33), S * 4)
        self.line(self.at([(u, v - 0.013) for u, v in o[2:8]]), (238, 242, 245), S * 1.2)

    def d_hilux_tail(self, m):
        y0, y1, s0, s1 = m["y0"], m["y1"], m["s0"], m["s1"]
        mid = y0 + (y1 - y0) * 0.50
        self.rect(0, 0, self.W, self.H, fill=(150, 24, 24))
        self.fillpoly([(s0, mid - 0.016), (s1, mid - 0.016), (s1, mid + 0.026), (s0, mid + 0.026)], (222, 214, 210))
        w = s1 - s0
        # stop lamp above, reversing lamp and indicator below
        for k, (u, v, r) in enumerate(((s0 + w * 0.56, mid + (y1 - mid) * 0.52, w * 0.26), (s0 + w * 0.70, y0 + (mid - y0) * 0.50, w * 0.16))):
            x, y = self.at([(u, v)])[0]
            for q, t in (((1.0, (96, 14, 14)), (0.84, (196, 40, 34)), (0.60, (150, 24, 22)), (0.40, (232, 88, 70))) if k == 0 else ((1.0, (150, 92, 40)), (0.80, (226, 150, 64)), (0.45, (244, 190, 110)))):
                self.circle(x, y, r * q, fill=t)
        self.fillpoly([(s0 + w * 0.10, y0 + 0.03), (s0 + w * 0.46, y0 + 0.03), (s0 + w * 0.46, mid - 0.04), (s0 + w * 0.06, mid - 0.04)], (206, 204, 200))
        for k in range(9):
            v = y0 + 0.02 + (y1 - y0 - 0.04) * k / 9
            self.line(self.at([(s0, v), (s1, v)]), (116, 18, 18) if k % 2 else (178, 44, 38), S * 0.6)
        self.rect(0, 0, self.W * 0.985, self.H * 0.99, outline=(40, 14, 14), width=S * 2.4)
        self.line([(self.W * 0.30, -self.H * 0.42), (self.W * 0.30, self.H * 0.42)], (240, 150, 140), S * 1.2)

    def d_roundlens(self, r):
        c = self.spec["c"]
        self.circle(0, 0, r * 1.02, fill=shade(c, 0.45))
        self.circle(0, 0, r * 0.94, fill=shade(c, 0.92))
        for k in range(-3, 4):
            self.line([(k * r * 0.25, -r * 0.8), (k * r * 0.25, r * 0.8)], shade(c, 0.74), S * 0.8)
        self.circle(0, 0, r * 0.34, fill=shade(c, 1.12), outline=shade(c, 0.62))
        self.line([(-r * 0.55, r * 0.35), (-r * 0.15, r * 0.68)], (255, 255, 255), S * 1.8)

    def d_optic(self):
        self.rect(0, 0, self.W * 0.80, self.H * 0.66, fill=(38, 52, 64), outline=(20, 22, 22), width=S * 1.6)
        self.line([(-self.W * 0.28, self.H * 0.18), (self.W * 0.05, -self.H * 0.20)], (150, 178, 190), S * 2)

    # ---- fittings

    def d_toyota_badge(self, r):
        dark, lit = (44, 46, 49), (232, 234, 236)
        self.circle(0, 0, r, fill=(150, 153, 157))
        self.circle(0, 0, r * 0.90, fill=dark)
        for w, t in ((3.4, (120, 123, 127)), (2.2, lit)):
            self.ellipse(0, 0, r * 0.82, r * 0.56, t, S * w)
            self.ellipse(0, 0, r * 0.30, r * 0.54, t, S * w)
            self.ellipse(0, r * 0.26, r * 0.60, r * 0.24, t, S * w)

    def d_plate(self, *a):
        if len(a) > 1:                                       # the cab's own plates
            return super().d_plate(*a)
        self.rect(0, 0, self.W * 0.97, self.H * 0.90, outline=(40, 40, 42), width=S * 1.6)
        self.rect(-self.W * 0.40, 0, self.W * 0.13, self.H * 0.78, fill=(40, 70, 132))
        self.text(self.W * 0.06, 0, self.H * 0.62, "71-2846", (32, 32, 34))

    def d_mesh_grille(self, pitch):
        c = self.spec["c"]
        n = int((self.W + self.H) / pitch) + 2
        for k in range(-n, n):
            for q in (1, -1):
                u = k * pitch
                self.line([(u - self.H * 0.5 * q, -self.H / 2), (u + self.H * 0.5 * q, self.H / 2)], shade(c, 2.4), S * 0.9)

    def d_louvre(self, n):
        for k in range(n):
            v = self.H / 2 - self.H * (k + 0.5) / n
            self.line([(-self.W / 2, v), (self.W / 2, v)], (10, 10, 11), S * 2.2)
            self.line([(-self.W / 2, v - 0.008), (self.W / 2, v - 0.008)], (64, 64, 66), S)

    def d_step_tread(self):
        c = self.spec["c"]
        for k in range(int(self.H / 0.012)):
            v = -self.H / 2 + 0.012 * k
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.70 if k % 2 else 1.15), S * 0.9)

    def d_mirror_face(self):
        self.rect(0, 0, self.W * 0.90, self.H * 0.86, fill=(140, 160, 176), outline=(28, 28, 30), width=S * 2)
        self.rect(0, -self.H * 0.20, self.W * 0.86, self.H * 0.40, fill=(112, 122, 108))

    def d_bed_rail(self):
        for u, _ in self.around(0.52):
            self.rect(u, 0, 0.060, self.H * 0.18, fill=(14, 14, 14))

    def scuffs(self, n, length, k0=1.35, k1=0.7):
        c = self.spec["c"]
        for _ in range(n):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            a = self.rng.random() * math.pi
            q = length * (0.3 + self.rng.random())
            self.line([(u, v), (u + math.cos(a) * q, v + math.sin(a) * q)], shade(c, k0 if self.rng.random() < 0.6 else k1), S * (0.6 + self.rng.random()))

    def d_bed_floor(self):
        c = self.spec["c"]
        n = max(2, int(self.W / 0.11))
        for k in range(n):
            u = -self.W / 2 + self.W * (k + 0.5) / n
            self.rect(u, 0, self.W / n * 0.46, self.H, fill=shade(c, 1.18))
            self.line([(u + self.W / n * 0.25, -self.H / 2), (u + self.W / n * 0.25, self.H / 2)], shade(c, 0.60), S * 1.4)
        light = sum(c) > 240
        self.scuffs(int(self.W * self.H * (40 if light else 70)), 0.18, *((1.10, 0.88) if light else (1.35, 0.7)))

    def d_bed_wall(self):
        c = self.spec["c"]
        for u, w in self.around(0.24):
            self.rect(u, -self.H * 0.04, w * 0.46, self.H * 0.80, fill=shade(c, 1.12), outline=shade(c, 0.68))
        self.scuffs(int(self.W * self.H * 60), 0.14)

    def d_gate_inside(self):
        c = self.spec["c"]
        for u in (-0.66, 0.0, 0.66):
            self.rect(u, -self.H * 0.02, 0.54, self.H * 0.74, outline=shade(c, 0.66), width=S * 1.6)
        self.scuffs(90, 0.14)

    def d_bumper_mid(self):
        self.rect(0, 0, self.W, self.H * 0.2, fill=(22, 22, 23))

    def d_mudflap(self):
        for k in range(3):
            self.line([(-self.W * 0.4, -self.H * (0.26 + 0.07 * k)), (self.W * 0.4, -self.H * (0.26 + 0.07 * k))], (52, 52, 52), S * 1.4)

    # ---- wheels

    def d_sidewall(self, R, bead):
        c = self.spec["c"]
        h = self.H
        for q, k in ((-0.46, 1.5), (-0.36, 0.7), (0.10, 1.25), (0.32, 0.72), (0.44, 1.35)):
            self.line([(-self.W / 2, h * q), (self.W / 2, h * q)], shade(c, k), S * 1.4)
        # raised lettering, too small to read from a step away
        for u, w in self.around(1.15):
            for j in range(9):
                self.rect(u - 0.14 + j * 0.034, -h * 0.12, 0.020, h * 0.16, fill=shade(c, 1.55))
        for u, w in self.around(0.085):
            self.line([(u, h * 0.30), (u + 0.012, h * 0.5)], shade(c, 0.55), S * 2)

    def d_tread(self, *a):
        if len(a) > 1:
            return super().d_tread(*a)
        c = self.spec["c"]
        self.rect(0, 0, self.W, self.H, fill=(13, 13, 12))
        lug = shade(c, 1.30)
        for k, (u, w) in enumerate(self.around(0.105)):
            s = 1 if k % 2 else -1
            for v, q, d in ((self.H * 0.11 * s, 0.17, 0.030), (-self.H * 0.14 * s, 0.17, -0.030)):
                self.poly([(u - w * 0.36, v - self.H * q / 2), (u + w * 0.30 + d * 0.4, v - self.H * q / 2), (u + w * 0.36, v + self.H * q / 2), (u - w * 0.30 + d * 0.4, v + self.H * q / 2)], lug)
            for e in (-1, 1):
                self.poly([(u - w * 0.38, e * self.H * 0.27), (u + w * 0.30, e * self.H * 0.27), (u + w * 0.36, e * self.H * 0.50), (u - w * 0.34, e * self.H * 0.50)], shade(c, 1.15))

    def d_brake_disc(self, r):
        c = self.spec["c"]
        self.circle(0, 0, r, fill=shade(c, 1.9), outline=shade(c, 0.6))
        self.circle(0, 0, r * 0.58, fill=shade(c, 0.7), outline=shade(c, 1.4))

    def d_hubface(self):
        c = self.spec["c"]
        for k in range(6):
            u = -self.W / 2 + self.W * (k + 0.5) / 6
            self.ellipse_fill(u, self.H * 0.02, 0.018, 0.014, (70, 70, 72))
            self.ellipse_fill(u, self.H * 0.02, 0.012, 0.009, (120, 121, 123))
        self.line([(-self.W / 2, -self.H * 0.24), (self.W / 2, -self.H * 0.24)], shade(c, 0.55), S * 1.4)

    def d_steel_wheel(self):
        c = self.spec["c"]
        for r, k in ((0.302, 0.60), (0.292, 1.25), (0.150, 0.62), (0.140, 1.22)):
            self.ellipse(0, 0, r, r, shade(c, k), S * 1.6)
        for k in range(6):
            a = 2 * math.pi * (k + 0.5) / 6
            u, v = 0.080 * math.sin(a), 0.080 * math.cos(a)
            self.circle(u, v, 0.016, fill=(48, 47, 46))
            self.circle(u, v, 0.010, fill=(150, 150, 148))
        for _ in range(40):
            u, v = (self.rng.random(2) - 0.5) * 0.62
            self.circle(u, v, 0.004, fill=(104, 70, 48))

    # ---- turret

    def d_cast(self):
        """Armour with a sprayed, slightly rough skin."""
        c = self.spec["c"]
        for _ in range(int(self.W * self.H * 420)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, 0.003, fill=shade(c, 1.10 if self.rng.random() < 0.5 else 0.86))

    def d_weld(self):
        c = self.spec["c"]
        for e in (-1, 1):
            for u, w in self.around(0.016):
                self.circle(u, e * self.H * 0.49, 0.006, fill=shade(c, 1.35 if int(u / 0.016) % 2 else 0.75))

    def bolts(self, pts, r=0.011):
        c = self.spec["c"]
        for u, v in pts:
            self.circle(u + 0.003, v - 0.003, r, fill=shade(c, 0.45))
            self.circle(u, v, r * 0.80, fill=shade(c, 1.10))

    def d_bolt_ring(self):
        self.bolts([(u, self.H * 0.26) for u, _ in self.around(0.20)], 0.014)

    def d_turret_top(self):
        c = self.spec["c"]
        r = 0.70
        for k in range(44):
            a = 2 * math.pi * k / 44
            self.circle(r * math.sin(a), r * math.cos(a) * 0.98, 0.010, fill=shade(c, 1.22 if k % 2 else 0.80))
        self.bolts([(0.60 * math.sin(a), 0.60 * math.cos(a)) for a in (0.9, 1.5, 2.2, 4.1, 4.8, 5.4)])
        self.seam([(-0.16 + self.cu, 0.22 + self.cv), (0.15 + self.cu, 0.22 + self.cv)], 1.4)
        self.d_cast()

    def d_hatch_lid(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.80, self.H * 0.78, outline=shade(c, 0.72), width=S * 1.6)
        self.bolts([(sx * self.W * 0.34, sy * self.H * 0.32) for sx in (-1, 0, 1) for sy in (-1, 1)])
        self.text(0, -self.H * 0.06, 0.052, "214", (214, 208, 190))

    def d_hatch_small(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.84, self.H * 0.90, outline=shade(c, 0.60), width=S * 1.6)
        self.bolts([(sx * self.W * 0.34, sy * self.H * 0.40) for sx in (-1, 1) for sy in (-1, 0, 1)], 0.008)

    def d_barrel(self):
        c = self.spec["c"]
        # v runs from the muzzle to the shield: burnt paint first
        for k in range(10):
            self.rect(0, -self.H / 2 + 0.030 * (k + 0.5), self.W, 0.032, fill=mix((44, 41, 38), c, (k / 9) ** 0.7))
        for v in (0.95, 1.12, 1.70, 1.80):
            self.line([(-self.W / 2, v - self.H / 2), (self.W / 2, v - self.H / 2)], shade(c, 0.55), S * 1.4)

    # ---- Land Cruiser 79

    def d_lc_flare(self):
        c = self.spec["c"]
        for q in (-0.36, 0.36):
            for u, _ in self.around(0.24):
                self.circle(u, self.H * q * 0.9, 0.007, fill=shade(c, 0.45))

    def d_lc_wing(self, m):
        c = self.spec["c"]
        self.line(self.at(m["arch"]), shade(c, 0.35), S * 2)
        self.seam([(m["door"], 0.42), (m["door"], 1.49)], 1.6)
        self.crease([(m["lamp"] + 0.03, 1.180), (m["door"], 1.180)], 0.13)
        self.crease([(0.0, 0.842), (1.18, 0.842)], 0.10)
        self.seam([(0.0, 0.984), (1.02, 0.984)], 1.2)
        self.line(self.at([(m["lamp"], 1.000), (m["lamp"], 1.284), (0.955, 1.290)]), shade(c, 0.30), S * 2)
        self.seam([(m["lamp"] + 0.02, 1.075), (m["arch"][2][0] - 0.02, 1.072)], 1.1)
        u, v = self.at([(m["repeater"], 1.105)])[0]
        self.rect(u, v, 0.070, 0.034, fill=(214, 126, 34), outline=(60, 44, 24))

    def d_lc_corner(self, m):
        """Corner lamp: clear side light inboard, amber indicator round the corner."""
        s0, s1, y0, y1 = m["s0"], m["s1"], m["y0"], m["y1"]
        cut = s0 + (s1 - s0) * 0.26
        self.gradient(0, 0, self.W, self.H, (232, 142, 54), (188, 92, 24), 14)
        self.fillpoly([(s0 - 0.01, y0 - 0.01), (cut, y0 - 0.01), (cut, y1 + 0.01), (s0 - 0.01, y1 + 0.01)], (196, 203, 207))
        for k in range(22):
            v = y0 + (y1 - y0) * k / 22
            self.line(self.at([(cut, v), (s1, v)]), (250, 178, 92) if k % 2 else (176, 84, 20), S * 0.8)
            self.line(self.at([(s0, v), (cut, v)]), (226, 231, 234) if k % 2 else (150, 157, 162), S * 0.8)
        self.line(self.at([(cut, y0), (cut, y1)]), (40, 38, 36), S * 2)
        for q, t in ((0.050, (164, 76, 18)), (0.038, (246, 176, 92)), (0.018, (255, 220, 160))):
            u, v = self.at([(s0 + (s1 - s0) * 0.52, (y0 + y1) / 2)])[0]
            self.circle(u, v, q, fill=t)
        self.rect(0, 0, self.W * 0.99, self.H * 0.985, outline=(34, 32, 30), width=S * 3)

    def d_lc_grille(self):
        for k in range(24):
            v = -self.H / 2 + self.H * k / 24
            self.line([(-self.W / 2, v), (self.W / 2, v)], (40, 40, 41) if k % 2 else (12, 12, 13), S)

    def d_sealed(self, r):
        """Round lens of a sealed-beam lamp, v from its middle outwards: flutes and the hot spot."""
        self.gradient(0, 0, self.W, self.H, (236, 240, 242), (142, 150, 155), 12)
        for u, w in self.around(self.W / 44):
            self.line([(u, -self.H / 2), (u, self.H / 2)], (120, 128, 133) if int(round(u / w)) % 2 else (226, 231, 234), S * 0.8)
        self.line([(-self.W / 2, self.H * 0.05), (self.W / 2, self.H * 0.05)], (108, 116, 121), S * 1.4)

    def d_lc_bumper(self):
        c = self.spec["c"]
        self.rect(0, self.H * 0.10, self.W, self.H * 0.10, fill=shade(c, 1.35))

    def d_lc_name(self):
        self.rect(0, 0, self.W * 0.98, self.H * 0.92, outline=(54, 54, 56), width=S * 1.4)
        self.text(0, 0, 0.056, "LAND CRUISER", (222, 224, 226))

    def d_lc_bonnet(self):
        self.seam([(1.016, 1.07), (1.012, 1.20), (0.991, 2.00), (0.975, 2.62), (0.968, 2.78)], 1.4)
        self.crease([(0.610, 1.20), (0.470, 1.80), (0.345, 2.45)], 0.12)
        for u in (0.18, 0.30, 0.42):
            self.rect(u - self.cu, 1.300 - self.cv, 0.075, 0.014, fill=(36, 34, 31))
        self.circle(0.0 - self.cu, 1.46 - self.cv, 0.010, fill=(40, 38, 36))

    def d_lc_cowl(self):
        for u, w in self.around(0.045):
            if abs(u) < self.W * 0.40:
                self.line([(u, -self.H * 0.10), (u, self.H * 0.24)], (44, 41, 36), S * 2)

    def d_lc_roof(self):
        for u in (0.0, 0.28, 0.56, 0.84):
            self.crease([(u, -0.28), (u, 0.36)], 0.10)

    def d_lc_rear(self):
        self.seam([(0.0, 1.560), (1.10, 1.560)], 1.0)
        for u in (0.28, 0.70):
            self.line(self.at([(u, 0.60), (u, 1.50)]), shade(self.spec["c"], 0.86), S * 3)

    def d_lc_door(self, m):
        c = self.spec["c"]
        o = m["outline"]
        self.line(self.at(o + o[:1]), shade(c, 0.40), S * 3)
        self.crease([(-0.25, 1.180), (1.16, 1.180)], 0.13)
        self.crease([(-0.25, 0.500), (1.16, 0.500)], 0.07)
        z, y = m["handle"]
        u, v = self.at([(z, y)])[0]
        self.rect(u, v - 0.002, 0.215, 0.058, fill=shade(c, 0.80), outline=shade(c, 0.55))
        self.circle(u + 0.010, v - 0.058, 0.011, fill=(150, 151, 152), outline=(40, 40, 40))

    def d_lc_bedside(self, m):
        c = self.spec["c"]
        self.line(self.at(m["arch"]), shade(c, 0.35), S * 2)
        for v in (1.140, 1.165):
            self.crease([(-3.54, v), (-0.46, v)], 0.11)
        self.crease([(-3.54, 0.712), (-2.50, 0.712)], 0.10)
        self.crease([(-1.30, 0.712), (-0.46, 0.712)], 0.10)
        self.line(self.at([(-0.462, 0.66), (-0.462, 1.40)]), shade(c, 0.45), S * 2)
        for z in (-0.52, -3.48):
            for y in (0.78, 1.06):
                self.circle(z - self.cu, y - self.cv, 0.008, fill=shade(c, 0.62))

    def d_lc_step(self):
        self.rect(0.02, 0.004, self.W * 0.58, self.H * 0.50, fill=(18, 17, 16), outline=shade(self.spec["c"], 0.6), width=S * 1.6)

    def d_lc_bedwall(self):
        c = self.spec["c"]
        for u, w in self.around(0.54):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.78), S * 2.4)
            self.line([(u + 0.010, -self.H / 2), (u + 0.010, self.H / 2)], shade(c, 1.10), S * 1.2)
        self.scuffs(int(self.W * self.H * 30), 0.10, 0.90, 0.80)

    def d_lc_gate(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.995, self.H * 0.985, outline=shade(c, 0.45), width=S * 1.6)
        for v in (0.985, 1.320):
            self.crease([(-1.10, v), (1.10, v)], 0.13)
        u = -0.70
        for ch in "TOYOTA":
            self.text(u - self.cu + 0.004, 1.152 - self.cv - 0.004, 0.170, ch, shade(c, 0.62))
            self.text(u - self.cu, 1.152 - self.cv, 0.170, ch, (236, 234, 226))
            u += 0.28

    def d_lc_sill(self):
        c = self.spec["c"]
        for u in (-0.62, 0.62):
            self.circle(u, 0, 0.012, fill=shade(c, 0.5))
        self.line([(-self.W / 2, self.H * 0.47), (self.W / 2, self.H * 0.47)], shade(c, 0.5), S * 2)

    def d_lc_tail(self, side):
        """Red tail and stop lamp, amber indicator outboard, clear reversing lamp inboard."""
        k = self.W / 3
        for u, (a, b) in ((0.0, ((176, 34, 28), (120, 18, 16))), (-side * k * 1.02, ((236, 150, 58), (186, 96, 26))), (side * k * 1.02, ((222, 220, 214), (160, 160, 156)))):
            self.gradient(u, 0, k * 0.94, self.H * 0.86, a, b, 10)
            for j in range(8):
                v = -self.H * 0.40 + self.H * 0.80 * j / 7
                self.line([(u - k * 0.44, v), (u + k * 0.44, v)], mix(a, (255, 255, 255), 0.22) if j % 2 else b, S * 0.7)
        self.rect(0, 0, self.W, self.H, outline=(24, 22, 22), width=S * 2.4)

    def d_lc_treadplate(self):
        c = self.spec["c"]
        for k, (u, w) in enumerate(self.around(0.050)):
            for j in range(max(1, int(self.H / 0.042))):
                v = -self.H / 2 + 0.042 * (j + 0.5)
                d = 0.013 if (k + j) % 2 else -0.013
                self.line([(u - 0.015, v - d + 0.003), (u + 0.015, v + d + 0.003)], shade(c, 1.22), S * 1.6)
                self.line([(u - 0.015, v - d - 0.004), (u + 0.015, v + d - 0.004)], shade(c, 0.72), S)

    def d_plank(self):
        c = self.spec["c"]
        long = self.W > self.H
        n = int((self.H if long else self.W) / 0.007)
        for k in range(n):
            q = ((k + self.rng.random()) / max(n, 1) - 0.5) * (self.H if long else self.W)
            t = shade(c, 0.78 + 0.40 * self.rng.random())
            self.line([(-self.W / 2, q), (self.W / 2, q)] if long else [(q, -self.H / 2), (q, self.H / 2)], t, S * 0.8)

    def d_coil(self):
        c = self.spec["c"]
        n = 6
        for k in range(n):
            v = -self.H / 2 + self.H * k / n
            self.line([(-self.W / 2, v), (self.W / 2, v + self.H / n)], (8, 8, 8), S * 4)
            self.line([(-self.W / 2, v + self.H * 0.07), (self.W / 2, v + self.H / n + self.H * 0.07)], shade(c, 1.9), S * 1.4)

    def d_lc_wheel(self):
        c = self.spec["c"]
        for r, k in ((0.214, 0.62), (0.204, 1.22), (0.120, 0.66), (0.112, 1.20)):
            self.ellipse(0, 0, r, r, shade(c, k), S * 1.5)
        for k in range(6):
            a = 2 * math.pi * (k + 0.5) / 6
            u, v = 0.062 * math.sin(a), 0.062 * math.cos(a)
            self.circle(u, v, 0.013, fill=(52, 51, 50))
            self.circle(u, v, 0.008, fill=(176, 176, 172))
        for _ in range(34):
            u, v = (self.rng.random(2) - 0.5) * 0.42
            self.circle(u, v, 0.004, fill=(112, 78, 54))


def H_grown(poly, d):
    """Closed polygon moved outward by d."""
    p = np.array(poly, float)
    turn = np.sign(np.sum(p[:, 0] * np.roll(p[:, 1], -1) - np.roll(p[:, 0], -1) * p[:, 1]))
    out = []
    for i in range(len(p)):
        a, b = p[i] - p[i - 1], p[(i + 1) % len(p)] - p[i]
        n = sum(np.array((q[1], -q[0])) * turn / max(np.linalg.norm(q), 1e-9) for q in (a, b))
        out.append(tuple(p[i] + n / max(np.dot(n, n) / 2, 0.35) * d))
    return out


# ------------------------------------------------------------------ the sheet

def noise3(p, scale, seed):
    """Smooth noise -1..1 of points (n, 3), `scale` cells a metre."""
    q = p * scale + seed * 17.31
    i = np.floor(q).astype(np.int64)
    f = q - i
    f = f * f * (3 - 2 * f)

    def h(dx, dy, dz):
        k = (i[:, 0] + dx) * 374761393 + (i[:, 1] + dy) * 668265263 + (i[:, 2] + dz) * 2147483647 + seed * 1274126177
        k = (k ^ (k >> 13)) * 1274126177
        return ((k ^ (k >> 16)) & 0xFFFF) / 32767.5 - 1.0
    out = 0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[:, 0] if dx else 1 - f[:, 0]) * (f[:, 1] if dy else 1 - f[:, 1]) * (f[:, 2] if dz else 1 - f[:, 2])
                out = out + w * h(dx, dy, dz)
    return out


def places(work, size, apart=()):
    """World position and normal under every texel of the bodywork, and whether one is there. apart: nodes no side of which counts as an underside."""
    data = np.load(os.path.join(work, "mesh.npz"))
    pos, nrm, hit = np.zeros((size, size, 3), np.float32), np.zeros((size, size, 3), np.float32), np.zeros((size, size), bool)
    for own in (True, False):                              # the patch's own faces first, then those that only share it
        for name in sorted(k[:-2] for k in data.files if k.endswith("|p")):
            p, n, t = data[name + "|p"], data[name + "|n"] * ((1, 1, 1) if name not in apart else np.where(data[name + "|n"][:, 1:2] < 0, -1, 1)), data[name + "|t"] * size
            idx = data[name + "|i"].reshape(-1, 3)
            skip = np.zeros(len(idx), bool)
            skip[data[name + "|u"].astype(int)] = True
            for tri in idx[~skip] if own else idx[skip]:
                q = t[tri]
                lo, hi = np.floor(q.min(0) - 0.5).astype(int), np.ceil(q.max(0) + 0.5).astype(int)
                lo, hi = np.maximum(lo, 0), np.minimum(hi, size)
                if (hi <= lo).any():
                    continue
                d = (q[1, 1] - q[2, 1]) * (q[0, 0] - q[2, 0]) + (q[2, 0] - q[1, 0]) * (q[0, 1] - q[2, 1])
                if abs(d) < 1e-9:
                    continue
                xs, ys = np.meshgrid(np.arange(lo[0], hi[0]) + 0.5, np.arange(lo[1], hi[1]) + 0.5)
                a = ((q[1, 1] - q[2, 1]) * (xs - q[2, 0]) + (q[2, 0] - q[1, 0]) * (ys - q[2, 1])) / d
                b = ((q[2, 1] - q[0, 1]) * (xs - q[2, 0]) + (q[0, 0] - q[2, 0]) * (ys - q[2, 1])) / d
                c = 1 - a - b
                e = 0.8 / math.sqrt(abs(d) + 1)
                ok = (a > -e) & (b > -e) & (c > -e) & ~hit[lo[1]:hi[1], lo[0]:hi[0]]
                if not ok.any():
                    continue
                w = np.stack([a, b, c], -1)[ok]
                yy, xx = np.nonzero(ok)
                pos[yy + lo[1], xx + lo[0]] = w @ p[tri]
                nrm[yy + lo[1], xx + lo[0]] = w @ n[tri]
                hit[yy + lo[1], xx + lo[0]] = True
    for _ in range(4):                                     # out into the margins
        for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0)):
            take = ~hit & np.roll(hit, (dy, dx), (0, 1))
            for m in (pos, nrm):
                m[take] = np.roll(m, (dy, dx), (0, 1))[take]
            hit |= take
    nrm /= np.maximum(np.linalg.norm(nrm, axis=2, keepdims=True), 1e-6)
    return pos, nrm, hit


def step(x, a, b):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def mirrored(n):
    """Chrome: what a facet facing n would show of sky, horizon and ground."""
    y = n[:, 1]
    return np.stack([np.interp(y, (-1, -0.45, -0.12, 0.02, 0.10, 0.34, 0.70, 1), c) for c in
                     ((104, 124, 108, 92, 176, 226, 206, 182), (97, 116, 103, 93, 180, 230, 212, 190), (86, 103, 96, 95, 184, 234, 220, 200))], -1).astype(np.float32)


def stripes(p):
    """Dark bands sprayed by hand over the sand colour: 0..1."""
    q = p[:, 2] * 2.15 + p[:, 1] * 0.95 + np.abs(p[:, 0]) * 0.55 + 1.15 * noise3(p, 1.3, 3) + 0.42 * noise3(p, 3.7, 5)
    return step(np.sin(q) + 0.12 * noise3(p, 14.0, 9), 0.50, 0.66)


def bodywork(work, fontfile, info):
    """Colours and paint mask (eight channels) of the whole sheet, the interior's part still empty."""
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    size, pad = layout["size"], layout["pad"]
    img = Image.new("RGB", (size, size), (40, 40, 40))
    chrome = np.zeros((size, size), bool)
    body, dirt, glass = np.zeros((size, size), bool), np.zeros((size, size), np.float32), np.zeros((size, size), bool)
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
        body[box], dirt[box], glass[box] = bool(spec.get("body")), spec.get("dirt", 0.0), spec["s"] == "flat"
        chrome[box] = bool(spec.get("chrome"))
    if lint:
        print("  lettering:", sorted(set(lint))[:8])
    rgb = np.asarray(img, np.float32).copy()
    pos, nrm, hit = places(work, size)
    at = np.nonzero(hit & ~glass)
    p, n, col = pos[at].astype(np.float64), nrm[at], rgb[at]
    c0 = np.array(info["body"], np.float32)
    # painted steel: what keeps the paint's own hue is paint, darker or lighter; black rubber and letters on it are not
    k = (col / c0).mean(1, keepdims=True)
    paint = body[at] & (np.abs(col / c0 - k).max(1) < 0.13 * np.maximum(k[:, 0], 0.4))
    if info.get("camo") == "stripes":
        s = stripes(p)[:, None]
        dark = np.array((52, 49, 43), np.float32)
        col = np.where(paint[:, None], k * (c0 * (1 - s) + dark * s), col)
    # light from the sky: faces turned up a little brighter, those turned down darker, so that pressed lines read
    col = col * np.interp(n[:, 1:2], (-1, -0.30, -0.04, 0.10, 0.45, 1), (0.70, 0.80, 0.94, 1.02, 1.10, 1.02))
    shiny = chrome[at]
    col[shiny] = mirrored(n[shiny])
    # faded, uneven paint
    col = col * (1 + 0.045 * noise3(p, 2.2, 21) + 0.035 * noise3(p, 9.0, 22))[:, None]
    d = dirt[at]
    y = p[:, 1]
    patch = 0.5 + 0.5 * noise3(p, 3.2, 31)
    fine = 0.5 + 0.5 * noise3(p * (1, 0.35, 1), 15.0, 32)
    low = 1 - step(y, 0.42, 1.28)
    lying = np.clip(n[:, 1], 0, 1) ** 2
    trail = sum(np.exp(-((p[:, 2] - z + 0.55) / 0.50) ** 2 - ((y - 0.72) / 0.36) ** 2) for z in info["axles"])
    dust = d * np.clip(0.46 * low * (0.45 + 0.75 * patch) + 0.20 * lying * (0.3 + patch) * (y > 0.7) + 0.34 * trail * (0.35 + fine) + 0.06 * fine, 0, 0.74)
    col = col * (1 - dust[:, None]) + DUST * dust[:, None]
    splash = d * step(noise3(p, 11.0, 41) + 0.55 * noise3(p, 27.0, 42) + 1.1 * trail + 0.55 * low, 1.05, 1.45) * 0.45 * (y < 1.25) * (n[:, 1] < 0.7)
    col = col * (1 - splash[:, None]) + MUD * splash[:, None]
    # chips along the lower panels and the nose
    metal = ~((p[:, 2] > 2.60) & (y < 1.18))                # bumpers are plastic
    chip = paint & metal & (noise3(p, 46.0, 51) + 0.30 * low + 0.20 * step(p[:, 2], 2.6, 3.1) > 1.10)
    col[chip] = col[chip] * 0.45 + np.array((84, 74, 68)) * 0.55
    rgb[at] = col
    ao = np.asarray(Image.open(os.path.join(work, "ao.png")).convert("L"), np.float32) / 255
    soft = ao.copy()
    for axis in (0, 1):
        soft = (np.roll(soft, 1, axis) + soft * 2 + np.roll(soft, -1, axis)) / 4
    rgb *= (AO_FLOOR + (1 - AO_FLOOR) * np.clip(soft * 1.06, 0, 1))[..., None]
    out = np.zeros((size, size, 8), np.uint8)
    out[..., :3] = np.round(np.clip(rgb, 0, 255) / 3) * 3
    out[..., 3] = 255
    out[glass] = (*PANE, 0, 0, 0, 0)
    if info.get("mask"):
        cover = np.zeros((size, size), np.float32)
        # dust and mud lie on top of the camouflage
        cover[at] = paint * np.clip(1 - 0.75 * dust - splash, 0, 1) * (~chip)
        out[..., 7] = np.round(cover * 255)
        out[..., 4:7] = info["body"]
    return out


# ------------------------------------------------------------------ the model

def swing(m, name, degrees, seconds=1.1, frames=21):
    """Clip of a door turning about its node's upright axis."""
    t = np.linspace(0, seconds, frames).astype("<f4")
    k = np.linspace(0, 1, frames)
    a = np.radians(degrees) * (k * k * (3 - 2 * k)) / 2
    q = np.column_stack([np.zeros(frames), np.sin(a), np.zeros(frames), np.cos(a)]).astype("<f4")
    times = m.accessor(t.reshape(-1, 1), 5126, "SCALAR", None, True)
    turns = m.accessor(q, 5126, "VEC4", None)
    for i in (times, turns):
        m.doc["bufferViews"][m.doc["accessors"][i]["bufferView"]].pop("target", None)
    m.doc.setdefault("animations", []).append({"name": name, "samplers": [{"input": times, "interpolation": "LINEAR", "output": turns}],
                                               "channels": [{"sampler": 0, "target": {"node": m.index[name], "path": "rotation"}}]})


def child(m, name, parent=None, **extra):
    """New node under the body (or `parent`), or the one of that name."""
    if name not in m.index:
        m.doc["nodes"].append({"name": name, **extra})
        m.index[name] = len(m.doc["nodes"]) - 1
        root = m.doc["nodes"][m.index[parent] if parent else m.doc["scenes"][m.doc.get("scene", 0)]["nodes"][0]]
        root.setdefault("children", []).append(m.index[name])
        m.worlds = Z.worlds_of(m.doc)
    else:
        m.doc["nodes"][m.index[name]].update(extra)
    return m.index[name]


def assemble(work, cab, info, sheet):
    """The cab's interior, its texels moved to the new sheet, in the new bodywork."""
    m = Z.Model(cab)
    old = np.asarray(Image.open(cab[:-4] + ".png").convert("RGBA"))
    mask = cab[:-4] + "_paint.png"
    mask = np.asarray(Image.open(mask).convert("RGBA")) if os.path.exists(mask) else np.zeros_like(old)
    r0, r1 = info["cab_rows"]
    size = len(sheet)
    sheet[0:r1 - r0, 0:len(old)] = np.concatenate([old, mask], axis=2)[r0:r1]
    move = lambda uv: (uv * len(old) - (0, r0)) / size
    data = np.load(os.path.join(work, "mesh.npz"))
    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    names = {o["name"] for o in m.doc["nodes"]}
    # interior: the same meshes, their texture coordinates moved
    for node in [o["name"] for o in m.doc["nodes"] if "mesh" in o]:
        if node.startswith(("collider", "socket", "hit_")):
            continue
        rows = m.corners(node)
        if "interior_decor" in rows:
            p, n, uv = rows["interior_decor"]
            rows["interior_decor"] = (p, n, move(uv))
            m.write(node, rows)
    # bodywork
    main = next(k for k in m.doc["materials"] if k["name"] in ("paint", info["vehicle"]) and any(
        pr.get("material") == m.doc["materials"].index(k) for o in m.doc["nodes"] if "mesh" in o for pr in m.doc["meshes"][o["mesh"]]["primitives"]))
    skin = main["name"]
    for kind in ("window", "windshield"):
        name = "glass_armor:" + kind
        if name not in m.names:
            m.doc["materials"].append({"name": name})
            m.names.append(name)
        glass = m.doc["materials"][m.names.index(name)]
        # alike but for the blending: another roughness would count as a second sheet
        glass.update(pbrMetallicRoughness=copy.deepcopy(main["pbrMetallicRoughness"]), alphaMode="BLEND", doubleSided=True)
        glass.pop("alphaCutoff", None)
    for o in m.doc["nodes"]:
        if "mesh" in o and o["name"] in info["drop"]:
            o.pop("mesh")
    for name in built:
        if "@" not in name and name not in names:
            child(m, name)
    for name, hinge in info["doors"].items():              # the hinge may lie elsewhere than the cab model had it
        inner = m.corners(name + "_in")
        m.doc["nodes"][m.index[name]]["translation"] = list(hinge)
        m.worlds = Z.worlds_of(m.doc)
        m.write(name + "_in", inner)
    for name in built:
        if "@" in name:
            continue
        rows = {}
        for part in [name] + [b for b in built if b == name + "@glass"]:
            idx = data[part + "|i"]
            mat = "glass_armor:windshield" if part == "glass_windshield" else ("glass_armor:window" if "glass" in part else skin)
            n = data[part + "|n"][idx]
            rows[mat] = (data[part + "|p"][idx], n / np.linalg.norm(n, axis=1, keepdims=True), data[part + "|t"][idx])
        m.write(name, rows)
    for name, (x, y, z) in info["doors"].items():
        s = 1 if x > 0 else -1
        child(m, "socket_dismount_" + name, translation=[s * 2.15, 0.05, z - 0.75],
              extras={"gemrenderHidden": True, "combinedassaultRole": "dismount", "combinedassaultInterface": name})
        m.doc["animations"] = [a for a in m.doc.get("animations", []) if a["name"] != name]
        swing(m, name, -s * 66)
        for end, at in info["handles"][name].items():
            child(m, "handle_" + name + end, name, translation=[float(a - b) for a, b in zip(at, (x, y, z))])
    for name, at in info.get("move", {}).items():
        m.doc["nodes"][m.index[name]]["translation"] = at
    m.doc["samplers"][m.doc["textures"][0]["sampler"]] = {"magFilter": 9728, "minFilter": 9728}
    tidy(m)
    return m


def tidy(m):
    """Materials and meshes nobody uses go."""
    used = sorted({o["mesh"] for o in m.doc["nodes"] if "mesh" in o})
    m.doc["meshes"] = [m.doc["meshes"][i] for i in used]
    for o in m.doc["nodes"]:
        if "mesh" in o:
            o["mesh"] = used.index(o["mesh"])
    mats = sorted({p["material"] for q in m.doc["meshes"] for p in q["primitives"] if "material" in p})
    m.doc["materials"] = [m.doc["materials"][i] for i in mats]
    for q in m.doc["meshes"]:
        for p in q["primitives"]:
            if "material" in p:
                p["material"] = mats.index(p["material"])


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--cab", required=True)
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    with open(os.path.join(args.work, "outer.json")) as f:
        info = json.load(f)
    name = info["vehicle"]
    folder = args.out or os.path.join(P.PACK, "models/ground", name)
    texture = os.path.join(args.out or os.path.join(P.PACK, "textures/ground", name), name + ".png")
    os.makedirs(folder, exist_ok=True)
    P.Canvas = Canvas
    sheet = bodywork(args.work, args.font, info)
    m = assemble(args.work, args.cab, info, sheet)
    path = os.path.join(folder, name + ".glb")
    glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    Image.fromarray(sheet[..., :4], "RGBA").save(texture, optimize=True)
    if info.get("mask"):
        Image.fromarray(sheet[..., 4:], "RGBA").save(texture[:-4] + "_paint.png", optimize=True)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"), os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

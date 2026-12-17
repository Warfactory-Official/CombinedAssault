#!/usr/bin/env python3
"""Paint the Ural-4320 built by model_ural.py and put it together on the old model's seats, wheels and doors.

    python3 tools/internal/ural_paint.py <work dir> [--out dir] [--font file.ttf]

Panels are drawn in the coordinates they were cut in (ural_shape.py); dust, mud, rust and wear follow each texel's place on the truck.
Glass uses a see-through patch of the same sheet: a material without a texture would push the sheet off the atlas.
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
import ch47_paint as C  # noqa: E402
import interior_kamaz_paint as Z  # noqa: E402
import interior_m1a2_paint as P  # noqa: E402
import truck_paint as Q  # noqa: E402
import ural_dash  # noqa: E402
from truck_paint import S, mix, noise3, shade, step  # noqa: E402

NAME = "ural_4320"
Z.D = ural_dash.D                           # the dial faces at rest are drawn from the Ural's own tables
PANE = (104, 122, 116, 74)
INK, PALE = (28, 28, 28), (208, 206, 194)
DUST, MUD, RUST = np.array((146, 130, 102), np.float32), np.array((88, 74, 56), np.float32), np.array((112, 68, 42), np.float32)
AO_FLOOR = 0.40


class Canvas(C.Canvas):

    # ---------------------------------------------------------------- outside

    def d_roof_edge(self):
        c = self.spec["c"]
        self.line([(-self.W / 2, -self.H * 0.36), (self.W / 2, -self.H * 0.36)], shade(c, 0.62), S * 1.6)

    def d_roof_top(self):
        for x in (0.0, 0.2, 0.4, 0.6):
            for s in (1, -1):
                self.crease([(s * x - 0.022, 1.05), (s * x - 0.022, 1.80)], 0.10)
                self.crease([(s * x + 0.022, 1.05), (s * x + 0.022, 1.80)], -0.08)

    def d_cab_back(self):
        c = self.spec["c"]
        self.crease([(0.0, 1.990), (1.09, 1.990)], 0.16)
        self.crease([(0.0, 1.955), (1.09, 1.955)], -0.10)
        for a, b in ((-0.02, 0.235), (0.285, 0.760)):         # pressed fields
            q = self.at(Q.H_grown([(a, 1.450), (b, 1.450), (b, 1.840), (a, 1.840)], 0.0))
            self.line(q + q[:1], shade(c, 0.66), S * 2.2)
            self.line([(u + 0.008, v - 0.008) for u, v in q + q[:1]], shade(c, 1.16), S * 1.3)
        for v in (1.14, 1.30):
            self.seam([(0.0, v), (1.09, v)], 0.9, depth=0.62)

    def d_hinge_post(self):
        self.crease([(1.90, 1.990), (1.97, 1.990)], 0.14)

    def d_door(self, m):
        c = self.spec["c"]
        o = m["outline"]
        self.line(self.at(list(map(tuple, o)) + [tuple(o[0])]), shade(c, 0.42), S * 2.6)
        self.crease([(1.080, 1.990), (1.900, 1.990)], 0.16)
        self.crease([(1.080, 1.955), (1.900, 1.955)], -0.11)
        # the stiffening press that steps up towards the handle
        z = [(1.885, 1.715), (1.560, 1.715), (1.535, 1.778), (1.235, 1.778)]
        self.crease(z, 0.20)
        self.crease([(a, b - 0.014) for a, b in z], -0.12)
        self.crease([(1.090, 1.215), (1.890, 1.215)], 0.07)
        for p in m["panes"]:
            q = Q.H_grown([tuple(x) for x in p], 0.026)
            self.line(self.at(q + q[:1]), shade(c, 0.62), S * 1.6)
        u, v = self.at([(1.205, 1.700)])[0]
        self.circle(u, v, 0.011, fill=(126, 126, 120), outline=(40, 40, 38))
        self.line([(u - 0.005, v), (u + 0.005, v)], (26, 26, 26), S * 1.2)

    def d_dish(self):
        self.circle(0, 0, self.W * 0.44, fill=shade(self.spec["c"], 0.66), outline=shade(self.spec["c"], 1.14))

    def d_mirror_glass(self):
        self.rect(0, 0, self.W * 0.88, self.H * 0.93, fill=(146, 164, 176), outline=(24, 24, 25), width=S * 2)
        self.rect(0, -self.H * 0.22, self.W * 0.84, self.H * 0.42, fill=(112, 120, 102))

    def d_bonnet(self):
        for s in (1, -1):
            pts = [(s * (0.180 + 0.055 * (3.55 - z) / 1.25 + 0.004), z) for z in (3.50, 3.2, 2.9, 2.6, 2.42)]
            self.crease(pts, 0.11)
        c = self.spec["c"]
        self.line(self.at([(0.0, 2.312), (1.1, 2.312)]), shade(c, 0.60), S * 1.4)

    def d_scuttle(self):
        self.line(self.at([(0.0, 2.292), (1.2, 2.292)]), shade(self.spec["c"], 0.60), S * 1.4)
        for u in (0.25, 0.70):
            x, y = self.at([(u, 2.275)])[0]
            self.circle(x, y, 0.006, fill=shade(self.spec["c"], 0.55))

    def d_cowl_grille(self):
        c = self.spec["c"]
        for k in range(14):
            u = -self.W / 2 + self.W * (k + 0.5) / 14
            self.rect(u, 0, self.W / 14 * 0.46, self.H * 0.66, fill=(18, 18, 17), outline=shade(c, 0.7))

    def d_hood_side(self):
        c = self.spec["c"]
        lo, hi = self.cu - self.W / 2, self.cu + self.W / 2
        self.crease([(lo + 0.030, 2.345), (lo + 0.030, 3.16)], 0.12)
        self.crease([(hi - 0.028, 2.345), (hi - 0.028, 3.16)], -0.10)
        self.line(self.at([(lo, 3.345), (hi, 3.345)]), shade(c, 0.50), S * 1.6)
        for z in (2.36, 3.10, 3.50):
            x, y = self.at([((lo + hi) / 2 + 0.05, z)])[0]
            self.circle(x, y, 0.007, fill=shade(c, 0.6))

    def d_rhombus(self):
        self.text(0, 0, 0.026, "У", (176, 178, 172))

    def d_grille(self):
        c = self.spec["c"]
        self.line(self.at([(0.0, 1.183), (0.46, 1.183)]), shade(c, 0.66), S * 1.2)
        for a, b in ((0.02, 0.075), (0.14, 0.30)):
            x, y = self.at([((a + b) / 2, 1.172)])[0]
            self.rect(x, y, b - a, 0.013, fill=(22, 22, 20))

    def d_shutters(self):
        for k in range(22):
            v = -self.H / 2 + self.H * (k + 0.5) / 22
            self.line([(-self.W / 2, v), (self.W / 2, v)], (52, 53, 50) if k % 2 else (12, 12, 12), S * 2.4)

    def d_wing_top(self):
        c = self.spec["c"]
        for q in (-0.10, 0.12):
            self.crease([(self.cu + self.W * q, self.cv - self.H * 0.44), (self.cu + self.W * q, self.cv + self.H * 0.05)], 0.08)

    def d_underwing(self):
        self.mottle(260, 0.016, 0.82, 1.14)

    def mottle(self, n, r, k0, k1):
        c = self.spec["c"]
        for _ in range(int(min(900, n * self.W * self.H * 3))):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, r * (0.3 + self.rng.random()), fill=shade(c, k0 if self.rng.random() < 0.6 else k1))

    def d_wheelhouse(self):
        self.mottle(300, 0.014, 0.84, 1.12)
        c = self.spec["c"]
        for u, _ in self.around(0.32):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.7), S * 1.6)

    def d_lampbox(self):
        c = self.spec["c"]
        q = self.at(Q.H_grown([(0.540, 1.160), (0.825, 1.160), (0.950, 1.310), (0.950, 1.470), (0.540, 1.470)], 0.0))
        self.line(q + q[:1], shade(c, 0.72), S * 1.8)
        for a, b in ((0.530, 1.135), (0.530, 1.490), (0.965, 1.490)):
            u, v = self.at([(a, b)])[0]
            self.circle(u, v, 0.008, fill=shade(c, 0.58), outline=shade(c, 1.2))

    def d_headlamp(self, r):
        """Fluted lens, v from its rim to the middle."""
        self.gradient(0, 0, self.W, self.H, (150, 160, 166), (238, 242, 243), 12)
        for u, w in self.around(self.W / 48):
            self.line([(u, -self.H / 2), (u, self.H / 2)], (120, 130, 136) if int(round(u / w)) % 2 else (226, 232, 235), S * 0.9)
        self.line([(-self.W / 2, 0), (self.W / 2, 0)], (128, 138, 144), S * 1.2)

    def d_pf_lens(self, r):
        self.circle(0, 0, r, fill=(120, 50, 22))
        self.poly([(-r, 0.0)] + [(r * math.cos(a), r * math.sin(a)) for a in np.linspace(math.pi, 0, 14)], (226, 96, 34))
        self.poly([(-r, 0.0)] + [(r * math.cos(a), -r * math.sin(a)) for a in np.linspace(math.pi, 0, 14)], (222, 214, 196))
        for k in range(-4, 5):
            self.line([(k * r * 0.21, -r * 0.8), (k * r * 0.21, r * 0.8)], (160, 80, 40), S * 0.7)
        self.line([(-r, 0), (r, 0)], (60, 40, 30), S * 1.6)

    def d_bumper(self):
        self.scuffs(90, 0.10, 2.2, 0.6)

    def d_plate_ru(self):
        self.rect(0, 0, self.W, self.H, fill=(24, 24, 24))
        self.rect(0, 0, self.W * 0.96, self.H * 0.88, outline=(224, 224, 218), width=S * 1.6)
        self.text(-self.W * 0.14, -self.H * 0.02, self.H * 0.56, "0245 ОК", (230, 230, 224))
        self.line([(self.W * 0.23, -self.H * 0.42), (self.W * 0.23, self.H * 0.42)], (224, 224, 218), S * 1.2)
        self.text(self.W * 0.355, self.H * 0.06, self.H * 0.46, "43", (230, 230, 224))

    def d_capribs(self):
        for u, _ in self.around(0.055):
            self.line([(u, -self.H * 0.30), (u, self.H * 0.16)], shade(self.spec["c"], 0.60), S * 1.6)

    def d_frame_rail(self):
        c = self.spec["c"]
        n = int(max(self.W, self.H) / 0.28)
        for k in range(n):
            t = (k + 0.5) / n - 0.5
            for q in (-0.28, 0.28):
                u, v = (self.W * t, self.H * q) if self.W > self.H else (self.W * q, self.H * t)
                self.circle(u, v, 0.012, fill=shade(c, 1.35), outline=shade(c, 0.5))
        self.mottle(60, 0.02, 0.85, 1.12)

    def d_engine(self):
        c = self.spec["c"]
        for k in range(8):
            u = -self.W / 2 + self.W * (k + 0.5) / 8
            self.rect(u, self.H * 0.10, self.W / 8 * 0.7, self.H * 0.5, fill=shade(c, 0.72), outline=shade(c, 1.3))
        self.line([(-self.W / 2, -self.H * 0.28), (self.W / 2, -self.H * 0.28)], (112, 72, 50), S * 6)

    def d_tank(self):
        self.mottle(40, 0.01, 0.86, 1.2)
        for q in (-0.44, 0.44):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(self.spec["c"], 1.35), S * 1.4)

    def d_fuelcap(self):
        for u, _ in self.around(0.022):
            self.line([(u, -self.H * 0.2), (u, self.H * 0.2)], shade(self.spec["c"], 0.6), S)

    def d_bottle_band(self):
        for q in (-0.30, 0.30):
            self.rect(0, self.H * q, self.W, 0.035, fill=(24, 24, 23))

    def d_step_panel(self):
        c = self.spec["c"]
        for y in (0.820, 0.895, 0.970, 1.035):                # toe holes, one over the other
            a, b = self.at([(1.215, y), (1.625, y)])
            self.line([(a[0], a[1] + 0.007), (b[0], b[1] + 0.007)], shade(c, 1.18), S * 2)
            self.line([a, b], (20, 20, 18), self.L(0.016))
        self.rect(0, 0, self.W * 0.97, self.H * 0.95, outline=shade(c, 0.66), width=S * 1.6)

    def d_tail_ru(self):
        """Cluster under the bed: indicator, tail and stop lamp, reversing lamp."""
        self.rect(0, 0, self.W, self.H, fill=(26, 26, 26))
        for u, w, a, b in ((-0.33, 0.28, (228, 128, 36), (166, 84, 20)), (0.02, 0.36, (190, 34, 26), (118, 16, 14)), (0.36, 0.24, (222, 220, 212), (160, 160, 154))):
            self.gradient(self.W * u, 0, self.W * w, self.H * 0.74, a, b, 10)
            for k in range(6):
                v = self.H * (-0.32 + 0.64 * k / 5)
                self.line([(self.W * (u - w / 2), v), (self.W * (u + w / 2), v)], shade(b, 0.85), S * 0.8)

    def d_lug(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.9, self.H * 0.9, outline=shade(c, 0.6), width=S * 1.4)

    def d_grooves(self):
        self.scuffs(60, 0.05, 1.3, 0.7)

    def d_wheel_ural(self):
        c = self.spec["c"]
        for k in range(10):
            u = -self.W / 2 + self.W * (k + 0.5) / 10
            self.ellipse_fill(u, -self.H * 0.02, 0.020, 0.016, (20, 20, 19))
        for k in range(20):
            u = -self.W / 2 + self.W * (k + 0.5) / 20
            self.circle(u, self.H * 0.38, 0.008, fill=shade(c, 1.4), outline=shade(c, 0.5))
        self.mottle(160, 0.008, 0.82, 1.25)

    def d_hub_ural(self):
        c = self.spec["c"]
        for k in range(6):
            u = -self.W / 2 + self.W * (k + 0.5) / 6
            self.line([(u, -self.H * 0.5), (u, -self.H * 0.10)], shade(c, 0.62), S * 2.2)
            self.circle(u + self.W / 12, self.H * 0.16, 0.007, fill=shade(c, 1.45), outline=shade(c, 0.5))

    def d_ribbed_box(self):
        c = self.spec["c"]
        for k in range(5):
            u = self.W * ((k + 0.5) / 5 - 0.5)
            self.line([(u, -self.H * 0.42), (u, self.H * 0.42)], shade(c, 1.35), S * 2.6)
            self.line([(u + 0.012, -self.H * 0.42), (u + 0.012, self.H * 0.42)], shade(c, 0.60), S * 2.0)

    def d_bed_floor_ural(self):
        """Steel floor: channels pressed along the middle, cross ribs over the wheels, scuffed down to grey."""
        c = self.spec["c"]
        for k in range(9):
            u = -0.60 + 0.15 * k
            q = self.at([(u - 0.052, -3.50), (u + 0.052, -3.50), (u + 0.052, 0.24), (u - 0.052, 0.24)])
            self.line([q[0], q[3]], shade(c, 1.24), S * 1.6)
            self.line([q[1], q[2]], shade(c, 0.62), S * 1.8)
        for s in (1, -1):
            for k in range(19):
                z = 0.12 - 0.195 * k
                a, b = self.at([(s * 0.74, z), (s * 1.24, z)])
                self.line([a, b], shade(c, 0.66), S * 2.0)
                self.line([(a[0], a[1] + 0.012), (b[0], b[1] + 0.012)], shade(c, 1.2), S * 1.2)
        self.scuffs(420, 0.26, 1.4, 0.72)
        for _ in range(70):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, 0.012 + 0.03 * self.rng.random(), fill=mix(c, (120, 112, 98), 0.35 + 0.3 * self.rng.random()))

    def d_bed_edge(self):
        self.scuffs(24, 0.06, 1.15, 0.84)

    def d_bed_board(self):
        c = self.spec["c"]
        self.line([(-self.W / 2, self.H * 0.49), (self.W / 2, self.H * 0.49)], shade(c, 1.2), S * 2)
        self.scuffs(int(24 * self.W * self.H) + 6, 0.07, 1.14, 0.86)

    def d_stake(self):
        c = self.spec["c"]
        if self.H > self.W:
            self.rect(0, 0, self.W * 0.40, self.H * 0.86, fill=shade(c, 0.74), outline=shade(c, 0.55))
            for q in (-0.36, 0.0, 0.36):
                self.circle(0, self.H * q, 0.009, fill=shade(c, 1.3), outline=shade(c, 0.45))

    def d_plank_paint(self):
        """Painted board, worn through along its grain."""
        c = self.spec["c"]
        long = self.W > self.H
        n = int((self.H if long else self.W) / 0.006)
        a, b = (self.W, self.H) if long else (self.H, self.W)
        for k in range(n):
            q = ((k + self.rng.random()) / max(n, 1) - 0.5) * b
            p = [(-a / 2, q), (a / 2, q)]
            self.line(p if long else [(y, x) for x, y in p], shade(c, 0.86 + 0.26 * self.rng.random()), S * 0.8)
        for _ in range(int(a * 7)):
            x, y, w = (self.rng.random() - 0.5) * a, (self.rng.random() - 0.5) * b, 0.03 + 0.10 * self.rng.random()
            p = [(x, y), (x + w, y)]
            self.line(p if long else [(v, u) for u, v in p], (136, 112, 80), S * (0.8 + 1.4 * self.rng.random()))

    # ---------------------------------------------------------------- cab

    def d_back_inside(self):
        c = self.spec["c"]
        self.seam([(0.0, 2.060), (1.09, 2.060)], 1.0, depth=0.7)

    def d_pleat_h(self, pitch):
        """Padded vinyl, stitched in level rolls."""
        c = self.spec["c"]
        n = max(1, int(round(self.H / pitch)))
        h = self.H / n
        for k in range(n):
            v = -self.H / 2 + h * (k + 0.5)
            for j in range(6):
                q = (j + 0.5) / 6 - 0.5
                self.rect(0, v + h * q, self.W, h / 6 * 1.1, fill=shade(c, 1.0 + 0.34 * (0.25 - (q - 0.12) ** 2 * 1.9)))
            self.line([(-self.W / 2, v - h / 2), (self.W / 2, v - h / 2)], shade(c, 0.48), S * 1.8)
            m = int(self.W / 0.014)
            for i in range(m):
                u = -self.W / 2 + self.W * (i + 0.5) / m
                self.line([(u - 0.003, v - h / 2 + 0.006), (u + 0.003, v - h / 2 + 0.006)], shade(c, 1.5), S * 0.7)

    def d_kick(self):
        self.mottle(30, 0.006, 0.9, 1.08)

    def d_headlining(self):
        c = self.spec["c"]
        for j in range(int(self.H / 0.022)):
            for i in range(int(self.W / 0.022)):
                self.circle(-self.W / 2 + 0.022 * (i + 0.5), -self.H / 2 + 0.022 * (j + 0.5), 0.0032, fill=shade(c, 0.72))

    def d_ribmat_fine(self):
        c = self.spec["c"]
        for k in range(int(self.W / 0.016)):
            u = -self.W / 2 + 0.016 * k
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.62 if k % 2 else 1.28), S * 1.2)
        for _ in range(int(26 * self.W * self.H)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, 0.012 + 0.03 * self.rng.random(), fill=mix(c, (116, 100, 78), 0.30))

    def d_recess(self):
        c = self.spec["c"]
        r = self.W / 2
        self.circle(0, 0, r * 0.90, fill=shade(c, 0.72), outline=shade(c, 1.35))
        self.circle(0, 0, r * 0.60, fill=shade(c, 0.86), outline=shade(c, 0.5))

    def d_dash_top(self):
        self.mottle(30, 0.006, 0.9, 1.1)

    def d_dash_face(self):
        c = self.spec["c"]
        self.line(self.at([(-0.87, 0.022), (0.87, 0.022)]), shade(c, 0.74), S * 1.2)
        for u in (-0.86, -0.05, 0.10, 0.86):
            for v in (0.012, 0.345):
                x, y = self.at([(u, v)])[0]
                self.circle(x, y, 0.005, fill=(150, 150, 146), outline=(50, 50, 46))
        u, v = self.at([(0.205, 0.016)])[0]                   # handbook's shift plate under the levers
        self.rect(u, v, 0.090, 0.022, fill=(26, 26, 26), outline=(170, 170, 160))

    def d_vent_round(self, r):
        self.circle(0, 0, r * 0.94, fill=(16, 16, 17), outline=(70, 71, 73), width=S * 1.4)
        for k in range(-3, 4):
            w = r * 0.86 * math.sqrt(max(0.0, 1 - (k / 4) ** 2))
            self.line([(-w, k * r * 0.23), (w, k * r * 0.23)], (64, 65, 67), S * 2.2)
        self.line([(0, -r * 0.8), (0, r * 0.8)], (84, 85, 88), S * 3.0)

    def d_tyre_table(self):
        """Plate on the dash: tyre pressure and speed by kind of road."""
        self.rect(0, 0, self.W, self.H, fill=(34, 44, 86))
        self.rect(0, 0, self.W * 0.98, self.H * 0.92, outline=(214, 216, 220), width=S)
        self.text(0, self.H * 0.34, 0.010, "ДАВЛЕНИЕ В ШИНАХ", (224, 226, 230))
        for j in range(3):
            v = self.H * (0.12 - 0.20 * j)
            self.line([(-self.W * 0.48, v + self.H * 0.09), (self.W * 0.48, v + self.H * 0.09)], (150, 156, 176), S * 0.6)
            self.squiggle(-self.W * 0.24, v, self.W * 0.42, self.H * 0.10, (210, 212, 220), 1)
            for i in range(3):
                self.squiggle(self.W * (0.10 + 0.15 * i), v, self.W * 0.10, self.H * 0.10, (210, 212, 220), 1)

    def d_ural_panel(self):
        """Pressed black panel: fields for the two groups of dials, the pod to the left, lamps, switch field."""
        c = self.spec["c"]
        D = ural_dash.D
        o = lambda dx, v: self.at([(-0.002 - dx, 0.196 + v)])[0]
        for k in range(int(260 * self.W)):                    # crackle finish
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, 0.0022, fill=shade(c, 1.22 if k % 2 else 0.80))
        lit, dark = shade(c, 1.75), shade(c, 0.45)
        for a, b, v0, v1 in ((0.392, 0.266, -0.072, 0.140), (0.262, 0.062, -0.072, 0.140), (0.052, -0.152, -0.072, 0.140), (-0.158, -0.252, -0.072, 0.140), (-0.266, -0.392, -0.140, 0.140)):
            (x0, y0), (x1, y1) = o(a, v0), o(b, v1)
            for e, t in ((0.0, dark), (0.0022, lit)):
                self.line([(x0 + e, y0 - e), (x1 + e, y0 - e), (x1 + e, y1 - e), (x0 + e, y1 - e), (x0 + e, y0 - e)], t, S * 1.2)
        for dx, v in ((0.348, 0.104), (0.292, 0.104)):        # orange warning tiles over the air gauge
            x, y = o(dx, v)
            self.rect(x, y, 0.030, 0.026, fill=(232, 98, 26), outline=(60, 30, 14))
            self.line([(x - 0.008, y), (x + 0.008, y)], (70, 30, 12), S * 1.4)
            for s in (-1, 1):
                self.line([(x + s * 0.008, y - 0.005), (x + s * 0.008, y + 0.005)], (70, 30, 12), S * 1.4)
        for dx, v, w, h, lamps in D.LAMPS:                    # lamp strips at rest
            x, y = o(dx, v)
            self.rect(x, y, w + 0.006, h + 0.006, fill=(14, 14, 15), outline=lit)
            for k, (label, colour, _) in enumerate(lamps):
                cw = w / len(lamps)
                q = x - w / 2 + cw * (k + 0.5)
                self.rect(q, y, cw - 0.004, h - 0.005, fill={"red": (62, 22, 18), "amber": (64, 46, 16), "green": (20, 48, 28), "blue": (20, 30, 58)}[colour])
        gx, gy = o(*D.GEAR[:2])
        self.rect(gx, gy, D.GEAR[2], D.GEAR[3], fill=(8, 8, 8), outline=(96, 96, 92))
        dx, v, r = ural_dash.SPEAKER
        x, y = o(dx, v)
        self.circle(x, y, r * 0.92, fill=shade(c, 0.8), outline=dark)
        self.circle(x, y, r * 0.62, fill=shade(c, 1.0), outline=lit)

    def d_gauge(self, r, kind):
        super().d_gauge(r, kind)
        if kind == "speed":                                   # distance drums
            self.rect(0, -r * 0.40, r * 0.72, r * 0.18, fill=(10, 10, 10), outline=(90, 90, 86))
            f = P.font(max(5, int(self.L(r * 0.15))), self.fontfile)
            self.d.text((self.X(0), self.Y(-r * 0.40)), "00524", font=f, fill=(206, 204, 192), anchor="mm")

    def d_rocker_u(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.94, self.H * 0.94, fill=shade(c, 1.2), outline=(12, 12, 13), width=S * 1.4)
        self.rect(0, self.H * 0.24, self.W * 0.78, self.H * 0.34, fill=shade(c, 0.85))
        for q in (-0.10, -0.18, -0.26):
            self.line([(-self.W * 0.30, self.H * q), (self.W * 0.30, self.H * q)], shade(c, 0.6), S * 1.2)
        self.circle(0, self.H * 0.24, 0.006, outline=(206, 206, 200), width=S * 1.2)
        self.line([(0, self.H * 0.18), (0, self.H * 0.34)], (206, 206, 200), S)

    def d_hazard_knob(self):
        pass

    def d_blank(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.80, self.H * 0.84, outline=shade(c, 1.5), width=S * 1.2)

    def d_lever_slot(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.36, self.H * 0.88, fill=(10, 10, 10), outline=shade(c, 1.4))

    def d_fuse_lid(self):
        c = self.spec["c"]
        self.rect(0, -self.H * 0.06, self.W * 0.66, self.H * 0.62, outline=shade(c, 1.35), width=S * 1.4)
        self.rect(0, -self.H * 0.06, self.W * 0.60, self.H * 0.58, outline=shade(c, 0.6), width=S * 1.2)

    def d_glove_lid(self):
        c = self.spec["c"]
        self.rect(0, -self.H * 0.06, self.W * 0.74, self.H * 0.64, outline=shade(c, 1.35), width=S * 1.4)
        self.rect(0, -self.H * 0.06, self.W * 0.72, self.H * 0.61, outline=shade(c, 0.6), width=S * 1.2)
        self.scuffs(14, 0.05, 1.5, 0.8)

    def d_heater_box(self):
        self.d_louvre(5)

    def d_horn_pad(self):
        c = self.spec["c"]
        for q in (0.16, -0.10):
            self.line([(-self.W * 0.42, self.H * q), (self.W * 0.42, self.H * q)], shade(c, 0.55), S * 1.6)
            self.line([(-self.W * 0.42, self.H * q - 0.004), (self.W * 0.42, self.H * q - 0.004)], shade(c, 1.4), S)

    def d_spoke_groove(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.20, self.H * 0.80, fill=shade(c, 0.7), outline=shade(c, 1.3))

    def d_pedal_ribs(self):
        n = max(3, int(self.H / 0.014))
        for k in range(n):
            v = -self.H / 2 + self.H * (k + 0.5) / n
            self.line([(-self.W * 0.42, v), (self.W * 0.42, v)], (96, 96, 94), S * 1.8)

    def d_seat_top(self):
        """Vinyl cushion with its cross seams."""
        c = self.spec["c"]
        for q in (-0.22, -0.02, 0.18):
            v = self.H * q
            self.line([(-self.W * 0.40, v), (self.W * 0.40, v)], shade(c, 0.50), S * 2.0)
            self.line([(-self.W * 0.40, v - 0.007), (self.W * 0.40, v - 0.007)], shade(c, 1.34), S * 1.1)
        for s in (-1, 1):
            self.line([(s * self.W * 0.40, -self.H * 0.40), (s * self.W * 0.40, self.H * 0.40)], shade(c, 0.56), S * 1.6)
        self.grain()

    def d_seat_back_u(self):
        c = self.spec["c"]
        for s in (-1, 1):
            self.line([(s * self.W * 0.36, -self.H * 0.36), (s * self.W * 0.33, self.H * 0.36)], shade(c, 0.52), S * 1.8)
            self.line([(s * self.W * 0.36 + 0.006, -self.H * 0.36), (s * self.W * 0.33 + 0.006, self.H * 0.36)], shade(c, 1.3), S)
        for q in (-0.16, 0.10):
            self.line([(-self.W * 0.35, self.H * q), (self.W * 0.35, self.H * q)], shade(c, 0.56), S * 1.6)
        self.grain()

    def grain(self):
        c = self.spec["c"]
        for _ in range(int(900 * self.W * self.H)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.line([(u, v), (u + 0.010 * self.rng.random(), v + 0.006 * (self.rng.random() - 0.5))], shade(c, 1.16 if self.rng.random() < 0.5 else 0.86), S * 0.7)

    def d_seat_side(self):
        c = self.spec["c"]
        if self.W > self.H:
            for k in range(4):
                self.rect(-self.W * 0.30, self.H * (-0.30 + 0.20 * k), 0.050, 0.010, fill=(12, 12, 12), outline=shade(c, 1.5))
            self.circle(self.W * 0.28, 0, 0.014, fill=(14, 14, 14), outline=shade(c, 1.6))

    def d_repeater(self):
        self.rect(0, 0, self.W * 0.92, self.H * 0.84, fill=(226, 126, 38), outline=(70, 40, 18), width=S * 1.4)
        self.line([(-self.W * 0.34, self.H * 0.16), (self.W * 0.34, self.H * 0.16)], (250, 186, 110), S * 1.4)

    def d_first_aid(self):
        s = min(self.W, self.H) * 0.40
        self.rect(0, 0, s * 2.1, s * 2.1, fill=(226, 224, 214))
        self.rect(0, 0, s * 1.6, s * 0.54, fill=(186, 30, 26))
        self.rect(0, 0, s * 0.54, s * 1.6, fill=(186, 30, 26))
        self.squiggle(self.W * 0.32, 0, self.W * 0.22, self.H * 0.40, (214, 210, 196), 3)

    def d_seat_box(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.94, self.H * 0.80, outline=shade(c, 0.65), width=S * 1.4)

    def d_buckle(self):
        self.circle(0, self.H * 0.16, 0.007, fill=(14, 14, 14), outline=(120, 121, 122))

    def d_visor(self):
        self.rect(0, 0, self.W * 0.93, self.H * 0.86, outline=shade(self.spec["c"], 0.68), width=S * 1.4)


# ------------------------------------------------------------------ the sheet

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
    if lint:
        print("  lettering:", ascii(sorted(set(lint))[:10]), len(set(lint)))
    rgb = np.asarray(img, np.float32).copy()
    pos, nrm, hit = Q.places(work, size)
    pos, nrm, hit = pos[:H_], nrm[:H_], hit[:H_]
    at = np.nonzero(hit & ~glass)
    p, n, col = pos[at].astype(np.float64), nrm[at], rgb[at]
    k, d = hull[at], dirt[at]
    y, z = p[:, 1], p[:, 2]
    # sun-faded khaki: lighter on top, cooler and uneven
    fade = 0.055 * noise3(p, 1.4, 21) + 0.045 * noise3(p, 6.0, 22) + 0.025 * noise3(p, 24.0, 23)
    col = col * np.where(k, 1 + fade, 1 + 0.45 * fade)[:, None]
    col = col * np.where(k, np.interp(n[:, 1], (-1, -0.3, 0.0, 0.35, 1), (0.70, 0.84, 0.98, 1.07, 1.10)), 1.0)[:, None]
    patch = 0.5 + 0.5 * noise3(p, 3.0, 31)
    run = 0.5 + 0.5 * noise3(p * (1, 0.25, 1), 11.0, 32)
    low = 1 - step(y, 0.60, 1.60)
    lying = np.clip(n[:, 1], 0, 1) ** 2
    spray = sum(np.exp(-((z - a + 0.60) / 0.55) ** 2 - ((y - 0.85) / 0.42) ** 2) for a in info["axles"])
    dust = d * np.clip(0.42 * low * (0.4 + 0.8 * patch) + 0.16 * lying * (0.25 + patch) + 0.26 * spray * (0.3 + run) + 0.07 * run, 0, 0.72)
    col = col * (1 - dust[:, None]) + DUST * dust[:, None]
    splash = d * step(noise3(p, 12.0, 41) + 0.55 * noise3(p, 29.0, 42) + 1.15 * spray + 0.65 * low, 1.00, 1.42) * 0.55 * (y < 1.50) * (n[:, 1] < 0.7)
    col = col * (1 - splash[:, None]) + MUD * splash[:, None]
    # chips to primer along edges and low panels, rust streaks under them
    chip = k & (noise3(p, 44.0, 51) + 0.30 * noise3(p, 10.0, 52) + 0.22 * low > 1.04)
    col[chip] = col[chip] * 0.45 + RUST * 0.55
    streak = k * step(noise3(p * (1, 0.14, 1), 9.0, 61) + 0.30 * noise3(p, 21.0, 62), 0.66, 0.96) * 0.22 * (np.abs(n[:, 1]) < 0.5)
    col = col * (1 - streak[:, None]) + RUST * streak[:, None]
    rgb[at] = col
    ao = np.asarray(Image.open(os.path.join(work, "ao.png")).convert("L"), np.float32)[:H_] / 255
    soft = ao.copy()
    for axis in (0, 1):
        soft = (np.roll(soft, 1, axis) + soft * 2 + np.roll(soft, -1, axis)) / 4
    rgb *= (AO_FLOOR + (1 - AO_FLOOR) * np.clip(soft * 1.06, 0, 1))[..., None]
    out = np.zeros((H_, W_, 4), np.uint8)
    out[..., :3] = np.round(np.clip(rgb, 0, 255) / 2) * 2
    out[..., 3] = 255
    out[glass] = PANE
    return out


# ------------------------------------------------------------------ the model

EYE_Y, EYE_Z = 2.325, 1.285
KEEP = ("body", "socket_", "wheel_", "collider_wheel", "door_", "fuel_cap")
INSIDE = ("interior", "door_l_in", "door_r_in", "steering_wheel", "pedal", "gear_lever", "handbrake")


def lamp(x, y, z, kind, back=False, down=3.0):
    a = math.radians(down) / 2
    return {"translation": [x, y, z], "rotation": [0.0, math.cos(a), -math.sin(a), 0.0] if back else [math.sin(a), 0.0, 0.0, math.cos(a)],
            "extras": {"combinedassaultRole": "light", "gemrenderHidden": True, "combinedassault": {"kind": kind}}}


def solids(m):
    """Collision boxes: the bed is a hollow tray with slatted sides, the rest follows the truck's main masses."""
    tray, side_x, f, r = 1.330, 1.330, 0.330, -3.600
    boxes = {
        "bed floor": C.block((-1.310, 0.900, r), (1.310, tray, f)),
        "bed side l": C.block((1.255, tray, r), (side_x, 2.215, f)), "bed side r": C.block((-side_x, tray, r), (-1.255, 2.215, f)),
        "bed front": C.block((-1.255, tray, 0.260), (1.255, 2.350, f)), "tailgate": C.block((-1.255, tray, r), (1.255, 1.702, -3.530)),
        "cab": C.block((-0.985, 1.085, 0.905), (0.985, 2.020, 1.960)), "cab top": C.block((-0.915, 2.020, 0.960), (0.915, 2.700, 1.920)),
        "bonnet": [(-0.925, 1.080, 1.960), (0.925, 1.080, 1.960), (0.925, 2.020, 1.960), (-0.925, 2.020, 1.960), (-0.505, 1.080, 3.670), (0.505, 1.080, 3.670), (0.505, 1.720, 3.670), (-0.505, 1.720, 3.670)],
        "wings": C.block((-1.170, 1.470, 2.150), (1.170, 1.540, 3.300)), "lamps": C.block((-0.985, 1.120, 3.300), (0.985, 1.540, 3.535)),
        "bumper": C.block((-1.065, 0.912, 3.690), (1.065, 1.128, 3.810)), "frame": C.block((-0.470, 0.800, f), (0.470, 1.085, 3.690)),
        "steps": C.block((-1.130, 0.745, 1.130), (1.130, 1.085, 1.700)), "tanks": C.block((-1.100, 0.765, 0.330), (1.100, 1.175, 0.885)),
        "spare wheel": C.block((-1.160, 1.175, 0.430), (0.800, 2.360, 0.870))}
    for k, (name, c) in enumerate(boxes.items()):
        node = "collider_body_%d" % k
        keys = {"name": name, **({"main": True} if name == "bed floor" else {})}
        Q.child(m, node, extras={"combinedassaultRole": "collider", "gemrenderHidden": True, "combinedassault": keys})
    m.worlds = Z.worlds_of(m.doc)
    for k, c in enumerate(boxes.values()):
        C.solid(m, "collider_body_%d" % k, c)


def assemble(work, info, size):
    raw = os.path.join(work, "source.glb")
    with open(raw, "wb") as f:
        f.write(subprocess.run(["git", "show", "%s:src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/ground/ural_4320/ural_4320.glb" % info["source"]],
                               cwd=P.ROOT, check=True, capture_output=True).stdout)
    m = Z.Model(raw)
    doc = m.doc
    W_, H_ = info["sheet"]
    # of the old model only its frames stay
    while True:
        gone = [o["name"] for o in doc["nodes"] if not o.get("children") and not (o["name"].startswith(KEEP) and not o["name"].endswith("WheelModel"))]
        if not gone:
            break
        m.remove(gone)
        for o in doc["nodes"]:
            if not o.get("children"):
                o.pop("children", None)
        m.index = {o["name"]: i for i, o in enumerate(doc["nodes"])}
        m.worlds = Z.worlds_of(doc)
    for o in doc["nodes"]:
        if "mesh" in o and not o["name"].startswith("collider"):
            o.pop("mesh")
    doc["animations"] = []
    main = next(q for q in doc["materials"] if q["name"] == NAME)
    main.update(alphaMode="MASK", alphaCutoff=0.5)
    doc["materials"] = [main]
    for name, extra in (("interior_decor", {"alphaMode": "MASK", "alphaCutoff": 0.5}), ("glass_armor:windshield", {"alphaMode": "BLEND", "doubleSided": True}), ("glass_armor:window", {"alphaMode": "BLEND", "doubleSided": True})):
        doc["materials"].append({"name": name, "pbrMetallicRoughness": copy.deepcopy(main["pbrMetallicRoughness"]), **extra})
    for name in info["screens"]:
        doc["materials"].append({"name": name + "_decor", "doubleSided": True, "alphaMode": "OPAQUE", "extras": {"textureSlot": "screen_" + name},
                                 "pbrMetallicRoughness": {"baseColorFactor": [0.02, 0.02, 0.02, 1], "metallicFactor": 0, "roughnessFactor": 0.5}})
    m.names = [q["name"] for q in doc["materials"]]
    at = lambda name, q: doc["nodes"][m.index[name]].__setitem__("translation", [float(v) for v in q])
    for i, z in enumerate(info["axles"]):
        for s, e in ((1, "l"), (-1, "r")):
            at("wheel_%d_%s" % (i, e), (s * 1.004, 0.605, z))
    for name, q in info["doors"].items():
        at(name, q)
        at("socket_dismount_" + name, ((1 if q[0] > 0 else -1) * 1.900, 0.05, 1.450))
    at("socket_seat_driver", (0.435, EYE_Y, EYE_Z))
    at("socket_seat_passenger", (-0.435, EYE_Y, EYE_Z))
    for o in doc["nodes"]:
        if o["name"].startswith("socket_seat_bed"):
            x, y, z = o["translation"]
            o["translation"] = [math.copysign(0.955, x), 2.620, z]
    at("fuel_cap", (1.090, 1.262, 0.690))
    a = math.radians(-38.75) / 2                              # the column leans: the wheel's own upright axis runs along it
    piv = info["pivots"]
    Q.child(m, "steering_column", translation=piv["steering_wheel"], rotation=[math.sin(a), 0.0, 0.0, math.cos(a)])
    Q.child(m, "steering_wheel", "steering_column")
    for name in ("pedal_throttle", "pedal_brake", "pedal_clutch", "gear_lever", "handbrake"):
        Q.child(m, name, translation=piv[name])
    for name in ("hull", "interior", "glass_windshield", "glass_rear"):
        Q.child(m, name)
    Q.child(m, "bows", extras={"combinedassault": {"skip": True}})
    for name in info["doors"]:
        Q.child(m, name + "_in", name)
        for end, q in info["handles"][name].items():
            Q.child(m, "handle_" + name + end, name, translation=[float(b - c) for b, c in zip(q, info["doors"][name])])
    for name, q in (("head_l", lamp(0.700, 1.312, 3.560, "head")), ("head_r", lamp(-0.700, 1.312, 3.560, "head")), ("high_l", lamp(0.700, 1.312, 3.560, "high", down=1.0)), ("high_r", lamp(-0.700, 1.312, 3.560, "high", down=1.0)),
                    ("brake_l", lamp(0.895, 1.115, -3.480, "brake", True)), ("brake_r", lamp(-0.895, 1.115, -3.480, "brake", True)), ("reverse_l", lamp(0.785, 1.115, -3.480, "reverse", True)), ("reverse_r", lamp(-0.785, 1.115, -3.480, "reverse", True))):
        Q.child(m, "socket_light_" + name, **q)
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
        Q.swing(m, name, -66 if x > 0 else 66)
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
    P.Canvas = Canvas
    sheet = painted(args.work, args.font, info)
    m = assemble(args.work, info, info["sheet"][0])
    path = os.path.join(folder, NAME + ".glb")
    P.glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    Image.fromarray(sheet, "RGBA").save(texture, optimize=True)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"), os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

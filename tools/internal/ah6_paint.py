#!/usr/bin/env python3
"""Paint the AH-6M built by model_ah6.py and put it together on the old model's nodes.

    python3 tools/internal/ah6_paint.py <work dir> [--out dir] [--font file.ttf]

Panels are drawn in the coordinates they were cut in (ah6_shape.py, ah6_outer.py); dust, soot, oil and wear follow each texel's
place on the aircraft. Skin panels are mirrored to starboard, so nothing on them is lettering: that sits on patches of its own.
Glass uses a see-through patch of the same sheet: a mesh off it would cost the vehicle its paint schemes.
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
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_kamaz_paint as Z  # noqa: E402
import interior_m1a2_paint as P  # noqa: E402
import truck_paint as Q  # noqa: E402
import rotor_blades  # noqa: E402
from truck_paint import S, mix, noise3, shade, step  # noqa: E402

NAME = "ah_6"
PANE = (104, 126, 130, 66)                 # alpha below the cut-out threshold: only glass materials blend it
INK, PALE, STENCIL = (28, 28, 28), (204, 205, 198), (130, 133, 128)
SOOT, OIL, DUST = np.array((24, 22, 20), np.float32), np.array((30, 28, 24), np.float32), np.array((138, 126, 104), np.float32)
AO_FLOOR = 0.44
HUBS = {"rotor": (0.0, 2.912, 0.0), "tail_rotor": (0.4, 1.752, -5.24)}
BLADES, R_HINGE = 6, 0.150


class Canvas(Q.Canvas):

    def __init__(self, *a):
        super().__init__(*a)
        self.keep = Image.new("L", self.img.size, 0)        # markings the paint schemes leave alone
        self.kd = ImageDraw.Draw(self.keep)

    # ---------------------------------------------------------------- helpers

    def rim(self):
        """Edge of the patch: loops of (middle of a short run, inward normal) every texel or so, in its own coordinates."""
        tris = {}
        for p in P.local_polys(self.isl):
            tris[tuple(sorted((round(x * 4), round(y * 4)) for x, y in p))] = p
        edges = {}
        for p in tris.values():
            k = [(round(x * 4), round(y * 4)) for x, y in p]
            c = p.mean(0)
            for i in range(len(p)):
                a, b = k[i - 1], k[i]
                if a != b:
                    edges.setdefault(frozenset((a, b)), []).append((a, b, p[i - 1], p[i], c))
        at = {}
        for v in edges.values():
            if len(v) == 1:
                a, b, p, q, c = v[0]
                at.setdefault(a, []).append((b, p, q, c)), at.setdefault(b, []).append((a, q, p, c))
        seen, loops = set(), []
        for first in at:
            if first in seen:
                continue
            here, loop = first, []
            while here is not None:
                seen.add(here)
                nxt = None
                for b, p, q, c in at[here]:
                    if b not in seen or (b == first and len(loop) > 1):
                        d = q - p
                        n = np.array((-d[1], d[0])) / max(np.hypot(*d), 1e-9)
                        n = n if np.dot(c - p, n) > 0 else -n
                        loop.append((p, q, n))
                        nxt = None if b == first else b
                        break
                here = nxt
            loops.append(loop)
        uv = lambda p: ((p[0] - self.pad) / self.s - self.W / 2, self.H / 2 - (p[1] - self.pad) / self.s)
        return [[(uv(p), uv(q), (n[0], -n[1])) for p, q, n in loop] for loop in loops if loop]

    def rivet(self, u, v, r=0.0046):
        c = tuple(self.spec["c"])
        self.circle(u + r * 0.4, v - r * 0.6, r, fill=shade(c, 0.66))
        self.circle(u, v, r * 0.72, fill=shade(c, 1.34))

    def edging(self, rows=(0.020,), pitch=0.044, skip=None, seam=True, k=0.50):
        """Seam round the patch and rivets inside it; skip(u, v) in the panel's coordinates."""
        c = tuple(self.spec["c"])
        for loop in self.rim():
            s = 0.0
            due = pitch / 2
            for p, q, n in loop:
                L = math.hypot(q[0] - p[0], q[1] - p[1])
                mid = ((p[0] + q[0]) / 2 + self.cu, (p[1] + q[1]) / 2 + self.cv)
                if skip and skip(*mid):
                    s += L
                    due = max(due, s + pitch / 2)
                    continue
                if seam:
                    self.line([p, q], shade(c, k), S * 2.0)
                    self.line([(p[0] + n[0] * 0.008, p[1] + n[1] * 0.008), (q[0] + n[0] * 0.008, q[1] + n[1] * 0.008)], shade(c, 1.16), S * 0.9)
                while due <= s + L and L > 0:
                    t = (due - s) / L
                    for o in rows:
                        self.rivet(p[0] + (q[0] - p[0]) * t + n[0] * o, p[1] + (q[1] - p[1]) * t + n[1] * o)
                    due += pitch
                s += L

    def plines(self, us=(), vs=(), rivets=0.042, k=0.52, span=None):
        """Panel joints at absolute coordinates with rivets on either side; span: their reach along the other axis."""
        c = tuple(self.spec["c"])
        lo_u, hi_u, lo_v, hi_v = self.cu - self.W / 2, self.cu + self.W / 2, self.cv - self.H / 2, self.cv + self.H / 2
        for flat, vals in ((False, us), (True, vs)):
            a0, a1 = span or ((lo_u, hi_u) if flat else (lo_v, hi_v))
            for q in vals:
                a, b = ((a0, q), (a1, q)) if flat else ((q, a0), (q, a1))
                self.line(self.at([(a[0] + (0 if flat else 0.007), a[1] - (0.007 if flat else 0)), (b[0] + (0 if flat else 0.007), b[1] - (0.007 if flat else 0))]), shade(c, 1.18), S * 0.9)
                self.line(self.at([a, b]), shade(c, k), S * 1.2)
                if rivets:
                    for i in range(int((a1 - a0) / rivets)):
                        t = a0 + (i + 0.5) * rivets
                        for o in (-0.020, 0.020):
                            self.rivet(*self.at([(t, q + o) if flat else (q + o, t)])[0])

    def ringlines(self, vs=(), us=(), rivets=0.042):
        """Joints on a loft or lathe: fractions along v, round u."""
        x0, y0 = self.cu - self.W / 2, self.cv - self.H / 2
        self.plines(us=[x0 + self.W * q for q in us], vs=[y0 + self.H * q for q in vs], rivets=rivets)

    def lid(self, pts, fasteners=True, k=0.46):
        """Access panel of any outline: gap, lit edge, a fastener at each corner."""
        c = tuple(self.spec["c"])
        p = self.at(pts)
        m = (sum(q[0] for q in p) / len(p), sum(q[1] for q in p) / len(p))
        self.line([(u + 0.005, v - 0.005) for u, v in p + p[:1]], shade(c, 1.20), S * 0.9)
        self.line(p + p[:1], shade(c, k), S * 1.2)
        if fasteners:
            for u, v in p:
                d = math.hypot(m[0] - u, m[1] - v)
                q = 0.024 / max(d, 1e-6)
                self.circle(u + (m[0] - u) * q, v + (m[1] - v) * q, 0.0055, fill=shade(c, 1.45), outline=shade(c, 0.5))

    def door(self, u0, u1, v0, v1, **kw):
        self.lid([(u0, v0), (u1, v0), (u1, v1), (u0, v1)], **kw)

    def latch(self, u, v, along=True):
        c = tuple(self.spec["c"])
        w, h = (0.040, 0.014) if along else (0.014, 0.040)
        self.rect(u, v, w, h, fill=shade(c, 0.62), outline=shade(c, 1.35), width=S * 0.8)

    def squiggle(self, u, v, w, h, c, rows=3):
        """Lettering too small to read."""
        for j in range(rows):
            y = v + h / 2 - h * (j + 0.5) / rows
            x = u - w / 2
            while x < u + w / 2 - 0.003:
                q = w * (0.10 + 0.22 * self.rng.random())
                self.line([(x, y), (min(x + q, u + w / 2), y)], c, S * 0.7)
                x += q + w * 0.06

    def screw4(self, u, v, w, h, r=0.0032, c=(96, 98, 100)):
        for a in (-1, 1):
            for b in (-1, 1):
                self.circle(u + a * w / 2, v + b * h / 2, r, fill=c)

    def stripes(self, u, v, w, h, c1=(204, 164, 44), c2=(26, 26, 26), pitch=0.012):
        self.rect(u, v, w, h, fill=c1)
        n = int((w + h) / pitch) + 2
        for k in range(-1, n, 2):
            a = u - w / 2 + k * pitch - h
            pts = [(a, v - h / 2), (a + pitch, v - h / 2), (a + pitch + h, v + h / 2), (a + h, v + h / 2)]
            self.poly([(min(max(x, u - w / 2), u + w / 2), y) for x, y in pts], c2)

    def speckle(self, n, r, k0, k1, box=None):
        c = tuple(self.spec["c"])
        u0, v0, w, h = box or (0.0, 0.0, self.W, self.H)
        for _ in range(int(n)):
            q = self.rng.random(3)
            self.circle(u0 + (q[0] - 0.5) * w, v0 + (q[1] - 0.5) * h, r, fill=shade(c, k0 + (k1 - k0) * q[2]))

    def tufts(self, n, length, k0, k1):
        """Short strokes every way: fleece, worn cloth."""
        c = tuple(self.spec["c"])
        for _ in range(int(n)):
            q = self.rng.random(4)
            u, v, a = (q[0] - 0.5) * self.W, (q[1] - 0.5) * self.H, q[2] * math.pi
            self.line([(u, v), (u + math.cos(a) * length, v + math.sin(a) * length)], shade(c, k0 + (k1 - k0) * q[3]), S * 1.2)

    # ---------------------------------------------------------------- airframe

    def d_word(self, text, size):
        """Low-visibility stencil; the schemes keep it, its middle bars cut as stencils are."""
        self.text(0, 0, size, text, STENCIL)
        hold, self.d = self.d, self.kd
        lint, self.lint = self.lint, []
        self.text(0, 0, size, text, (255,))
        self.d, self.lint = hold, lint

    def d_skin_front(self, m):
        self.edging((0.017,), 0.038, skip=lambda u, v: u < 0.006)
        self.plines(vs=(-0.36,), span=(0.0, 0.50), rivets=0.040)
        self.door(0.045, 0.205, -0.56, -0.41)

    def d_skin_low(self, m):
        self.edging((0.020,), 0.046, seam=False, skip=lambda u, v: False)
        self.plines(us=(-0.22, 0.36, 0.94), rivets=0.046)
        self.plines(vs=(-0.98,), rivets=0.050)
        for u0, u1, v0, v1 in ((-0.12, 0.10, -0.90, -0.72), (0.46, 0.74, -0.92, -0.70), (0.46, 0.60, -1.22, -1.08), (-0.50, -0.30, -1.20, -1.04)):
            self.door(u0, u1, v0, v1)
        for k in range(9):
            u, v = self.at([(-0.55 + 0.23 * k, -1.30)])[0]
            self.circle(u, v, 0.006, fill=(14, 14, 14))

    def d_skin_post(self, m):
        self.edging((0.018, 0.040), 0.040)

    def d_skin_roof(self, m):
        self.edging((0.020,), 0.042)
        self.plines(us=(-0.06,), rivets=0.042)
        self.door(0.06, 0.26, 0.66, 0.84)

    def d_skin_aft(self, m):
        c = tuple(self.spec["c"])
        self.edging((0.020,), 0.044)
        self.plines(us=(-0.76, -1.28), rivets=0.044)
        # clamshell doors of the engine bay: hinge above, latches along the keel
        self.lid([(-0.80, -0.16), (-1.82, -0.10), (-1.82, -0.36), (-1.28, -0.74), (-0.80, -0.96)], fasteners=False, k=0.36)
        for q in (-0.94, -1.20, -1.46, -1.70):
            u, v = self.at([(q, -0.13 + 0.03 * (q + 1.7))])[0]
            self.latch(u, v)
        for q, w in ((-1.00, -0.83), (-1.28, -0.70), (-1.56, -0.50)):
            u, v = self.at([(q, w)])[0]
            self.latch(u, v)
        # oil cooler's grille, tan slats in a rounded frame (photograph 37)
        u, v = self.at([(-1.02, 0.46)])[0]
        b = self.box(u, v, 0.270, 0.300)
        self.d.rounded_rectangle(b, radius=self.L(0.075), fill=shade(c, 1.10), outline=shade(c, 0.50), width=int(S * 1.2))
        b = self.box(u, v, 0.196, 0.226)
        self.d.rounded_rectangle(b, radius=self.L(0.055), fill=(26, 25, 24), outline=shade(c, 0.45), width=int(S * 1.2))
        for k in range(9):
            q = u - 0.080 + 0.020 * k
            h = 0.098 if 0 < k < 8 else 0.072
            self.line([(q - 0.010, v - h), (q + 0.010, v + h)], (150, 143, 126), S * 1.3)
        for k in range(16):
            a = 2 * math.pi * k / 16
            self.rivet(u + 0.118 * math.copysign(abs(math.cos(a)) ** 0.6, math.cos(a)), v + 0.133 * math.copysign(abs(math.sin(a)) ** 0.6, math.sin(a)))
        # filler cap, grounding points, vents
        u, v = self.at([(-0.64, 0.10)])[0]
        self.circle(u, v, 0.046, fill=shade(c, 1.12), outline=shade(c, 0.42), width=S * 1.2)
        self.line([(u - 0.024, v), (u + 0.024, v)], shade(c, 0.45), S * 1.6)
        self.door(-0.72, -0.56, 0.62, 0.80)
        self.door(-1.50, -1.34, 0.22, 0.40)
        for q in (0.0, 0.034, 0.068):
            u, v = self.at([(-0.655 + q * 0.6, -0.30 - q)])[0]
            self.rect(u, v, 0.074, 0.014, fill=(16, 16, 16), outline=shade(c, 1.3), width=S * 0.8)

    def d_boom(self, m):
        c = tuple(self.spec["c"])
        self.plines(vs=(-1.60, -2.36, -2.44, -3.12, -3.80, -4.62, -4.70), rivets=0.040)
        self.plines(us=(0.095, 0.515), span=(-4.95, -2.44), rivets=0.046)
        self.plines(us=(0.300,), span=(-2.40, -0.60), rivets=0.046)
        self.door(0.19, 0.37, -2.74, -2.56)
        self.door(0.40, 0.50, -4.05, -3.92)
        for z in (-1.02, -1.95):
            self.door(0.36, 0.50, z - 0.12, z + 0.12)

    def d_fin(self, m):
        self.ringlines((0.10, 0.34, 0.60, 0.94), (0.10, 0.37, 0.63, 0.90), 0.044)

    def d_fin_low(self):
        self.ringlines((0.30, 0.64, 0.95), (0.12, 0.36, 0.64, 0.88), 0.044)

    def d_stab(self):
        self.ringlines((0.16, 0.50, 0.84), (0.14, 0.36, 0.64, 0.86), 0.046)

    def d_end_plate(self):
        if min(self.W, self.H) < 0.10:
            return
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W * 0.93, self.H * 0.93, outline=shade(c, 0.72), width=S * 1.2)
        for k in range(3):                                   # static dischargers' feet
            self.line([(-0.03 + 0.03 * k, -0.02 + 0.02 * k), (0.01 + 0.03 * k, 0.005 + 0.02 * k)], shade(c, 0.5), S * 2)

    def d_cowling(self):
        c = tuple(self.spec["c"])
        self.ringlines((0.30, 0.62, 0.90), (0.15,), 0.042)
        x0, y0 = self.cu - self.W / 2, self.cv - self.H / 2
        for b in (0.10, 0.24, 0.38, 0.54, 0.70, 0.84):
            self.latch(*self.at([(x0 + self.W * 0.15, y0 + self.H * b)])[0], along=False)
        u, v = self.at([(x0 + self.W * 0.42, y0 + self.H * 0.76)])[0]
        for k in range(6):                                   # louvres aft of the number
            self.rect(u, v - 0.050 + 0.020 * k, 0.110, 0.010, fill=(18, 18, 18), outline=shade(c, 1.25), width=S * 0.7)

    def d_cowl_rear(self):
        c = tuple(self.spec["c"])
        self.circle(0, 0, min(self.W, self.H) * 0.30, fill=(20, 20, 20), outline=shade(c, 1.35), width=S * 1.6)
        for k in range(-4, 5):
            q = min(self.W, self.H) * 0.30
            w = math.sqrt(max(0.0, q * q - (k * q / 5) ** 2))
            self.line([(-w, k * q / 5), (w, k * q / 5)], shade(c, 0.85), S * 1.2)
        self.edging((0.018,), 0.040, seam=False)

    def d_cheek(self):
        self.ringlines((0.55,), (0.12,), 0.040)

    def d_blister(self):
        self.edging((0.018,), 0.042)
        self.ringlines((0.36, 0.70), (), 0.042)

    def d_plank_low(self):
        self.edging((0.022,), 0.050)
        for q in (-0.14, 0.14):
            self.line([(-self.W / 2, q), (self.W / 2, q)], shade(self.spec["c"], 0.70), S * 1.6)

    def d_plank_top(self, m):
        """Grey non-skid on black, in two fields, with the strap rings and the lid of the wheel bracket (photograph 8)."""
        c = tuple(self.spec["c"])
        grey = (74, 76, 76)
        for u0, u1, v0, v1 in ((0.790, 1.180, -0.360, 0.470), (1.225, 1.765, -0.345, 0.365)):
            p = self.at([(u0, v0), (u1, v0), (u1, v1), (u0, v1)])
            self.rect((p[0][0] + p[1][0]) / 2, (p[0][1] + p[2][1]) / 2, u1 - u0, v1 - v0, fill=grey, outline=shade(c, 0.6), width=S * 1.2)
            for _ in range(int((u1 - u0) * (v1 - v0) * 5200)):
                q = self.rng.random(3)
                self.circle(p[0][0] + (u1 - u0) * (0.02 + 0.96 * q[0]), p[0][1] + (v1 - v0) * (0.02 + 0.96 * q[1]), 0.004, fill=shade(grey, 0.70 + 0.62 * q[2]))
        self.edging((0.020,), 0.052, seam=False)
        for x, z in ((1.200, -0.250), (1.200, 0.250), (1.795, 0.0)):
            u, v = self.at([(x, z)])[0]
            self.circle(u, v, 0.020, fill=(22, 22, 22), outline=(120, 122, 122), width=S * 1.2)
        self.scuffs(46, 0.12, 1.5, 0.7)

    def d_leg(self):
        self.ringlines((0.10, 0.34), (0.06, 0.94), 0.044)
        self.scuffs(16, 0.06, 1.5, 0.75)

    def d_skid_tube(self):
        self.scuffs(40, 0.06, 1.7, 0.7)

    def d_door_seal(self):
        c = tuple(self.spec["c"])
        self.line([(-self.W / 2, self.H * 0.2), (self.W / 2, self.H * 0.2)], shade(c, 1.5), S * 0.9)
        for u, _ in self.around(0.060):
            self.circle(u, -self.H * 0.15, 0.0045, fill=shade(c, 1.8))

    # ---------------------------------------------------------------- fittings

    def d_vent_mesh(self, r):
        c = tuple(self.spec["c"])
        for k in range(-6, 7):
            w = math.sqrt(max(0.0, r * r - (k * r / 6.5) ** 2))
            self.line([(-w, k * r / 6.5), (w, k * r / 6.5)], (70, 71, 72), S * 0.9)
            self.line([(k * r / 6.5, -w), (k * r / 6.5, w)], (70, 71, 72), S * 0.9)

    def d_lens(self, r):
        """Landing light: v runs from the rim to the middle."""
        self.gradient(0, 0, self.W, self.H, (244, 246, 244), (150, 158, 162), 10)
        for u, w in self.around(self.W / 30):
            self.line([(u, -self.H / 2), (u, self.H * 0.2)], (122, 130, 134) if int(round(u / w)) % 2 else (226, 230, 232), S * 0.8)

    def d_lens_big(self, r):
        for q, t in ((1.0, (58, 62, 66)), (0.88, (12, 14, 18)), (0.72, (26, 38, 56)), (0.48, (40, 62, 92)), (0.24, (10, 14, 22))):
            self.circle(0, 0, r * q, fill=t)
        self.circle(-r * 0.34, r * 0.36, r * 0.17, fill=(176, 204, 226))
        self.circle(r * 0.30, -r * 0.30, r * 0.08, fill=(112, 96, 140))

    def d_lens_small(self, r):
        for q, t in ((1.0, (64, 66, 68)), (0.84, (14, 14, 16)), (0.62, (66, 34, 28)), (0.34, (24, 14, 14))):
            self.circle(0, 0, r * q, fill=t)
        self.circle(-r * 0.30, r * 0.34, r * 0.18, fill=(226, 190, 170))

    def d_ball_band(self):
        c = tuple(self.spec["c"])
        for q in (-0.28, 0.10):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.45), S * 1.4)
            self.line([(-self.W / 2, self.H * q - 0.006), (self.W / 2, self.H * q - 0.006)], shade(c, 1.45), S * 0.8)
        for u, _ in self.around(0.085):
            self.circle(u, self.H * 0.15, 0.005, fill=shade(c, 1.6))

    def d_louvre_ring(self):
        c = tuple(self.spec["c"])
        for u, _ in self.around(0.026):
            self.line([(u, -self.H * 0.06), (u, self.H * 0.18)], (16, 16, 16), S * 1.4)
        for q in (-0.24, 0.30):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 1.4), S)

    def d_beacon(self):
        c = tuple(self.spec["c"])
        for k, (u, _) in enumerate(self.around(self.W / 22)):
            self.line([(u, -self.H / 2), (u, self.H * 0.30)], shade(c, 1.30 if k % 2 else 0.66), S * 1.2)
        self.rect(0, self.H * 0.40, self.W, self.H * 0.2, fill=shade(c, 1.15))
        self.line([(-self.W / 2, -self.H * 0.34), (self.W / 2, -self.H * 0.34)], shade(c, 0.5), S * 1.4)

    def d_burnt(self):
        for k in range(10):
            self.rect(0, -self.H / 2 + self.H * (k + 0.5) / 10, self.W, self.H / 9, fill=mix((104, 82, 62), (44, 38, 36), k / 9))
        for u, _ in self.around(self.W / 7):
            self.line([(u, -self.H / 2), (u, self.H / 2)], (62, 50, 42), S)
        self.speckle(90, 0.006, 0.6, 1.5)

    def d_turbine(self):
        r = min(self.W, self.H) / 2
        for k in range(18):
            a = 2 * math.pi * k / 18
            self.line([(r * 0.35 * math.cos(a), r * 0.35 * math.sin(a)), (r * 0.94 * math.cos(a + 0.25), r * 0.94 * math.sin(a + 0.25))], (56, 48, 42), S * 2)

    def d_intake_mesh(self):
        for q in np.arange(-self.W / 2, self.W / 2, 0.022):
            self.line([(q, -self.H / 2), (q, self.H / 2)], (58, 59, 60), S * 0.9)
        for q in np.arange(-self.H / 2, self.H / 2, 0.022):
            self.line([(-self.W / 2, q), (self.W / 2, q)], (58, 59, 60), S * 0.9)

    def d_casting(self):
        c = tuple(self.spec["c"])
        self.speckle(self.W * self.H * 700, 0.005, 0.75, 1.3)
        for u, _ in self.around(max(self.W / 10, 0.04)):
            self.circle(u, self.H * 0.22, 0.008, fill=shade(c, 1.6), outline=shade(c, 0.45))
        for q in (-0.30, 0.36):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.55), S * 1.2)

    def d_rack(self):
        c = tuple(self.spec["c"])
        if min(self.W, self.H) < 0.05:
            return
        self.rect(0, 0, self.W * 0.90, self.H * 0.94, outline=shade(c, 0.60), width=S)
        for q in (-0.34, 0.0, 0.34):
            for s in (-1, 1):
                self.circle(s * self.W * 0.30, self.H * q, 0.007, fill=shade(c, 1.5), outline=shade(c, 0.5))

    def d_pod(self):
        """Olive rocket pod: bands, stencilled data block, lifting lugs; v from rear to front."""
        c = tuple(self.spec["c"])
        y0 = -self.H / 2
        for q in (0.030, 0.30, 0.655, 0.965):
            self.line([(-self.W / 2, y0 + self.H * q), (self.W / 2, y0 + self.H * q)], shade(c, 0.58), S * 1.6)
            self.line([(-self.W / 2, y0 + self.H * q - 0.010), (self.W / 2, y0 + self.H * q - 0.010)], shade(c, 1.24), S)
        self.rect(0, y0 + self.H * 0.925, self.W, 0.030, fill=(150, 118, 46))
        for u in (-self.W * 0.28, self.W * 0.20):
            self.squiggle(u, y0 + self.H * 0.50, 0.10, 0.16, (190, 178, 120), 5)
        self.scuffs(40, 0.10, 1.35, 0.75)

    def d_pod_rear(self, r):
        for k in range(7):
            a = math.radians(60 * k + 30)
            u, v = (0, 0) if k == 6 else (r * 0.62 * math.cos(a), r * 0.62 * math.sin(a))
            self.circle(u, v, r * 0.25, fill=(24, 23, 22), outline=(112, 110, 96), width=S)
            self.circle(u, v, r * 0.10, fill=(92, 84, 60))

    def d_tubes(self, r):
        c = tuple(self.spec["c"])
        self.circle(0, 0, r * 0.95, outline=shade(c, 0.6), width=S * 1.2)
        for k in range(7):
            a = math.radians(60 * k + 30)
            u, v = (0, 0) if k == 6 else (0.087 * math.cos(a), 0.087 * math.sin(a))
            self.circle(u, v, 0.038, fill=(150, 152, 146))
            self.circle(u, v, 0.034, fill=(18, 18, 17))

    def d_gun_body(self):
        c = tuple(self.spec["c"])
        for q in (-0.34, -0.10, 0.22, 0.40):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.5), S * 1.4)
            self.line([(-self.W / 2, self.H * q + 0.006), (self.W / 2, self.H * q + 0.006)], shade(c, 1.5), S * 0.8)
        for u, _ in self.around(self.W / 6):
            self.circle(u, self.H * 0.31, 0.007, fill=shade(c, 1.7), outline=(18, 18, 18))
            self.rect(u, self.H * 0.06, 0.034, 0.10, fill=(20, 20, 20), outline=shade(c, 1.3), width=S * 0.8)

    # ---------------------------------------------------------------- rotors

    def d_rotor_blade(self):
        """u round the section from the trailing edge over the top, v from root to tip."""
        c = tuple(self.spec["c"])
        y0 = -self.H / 2
        for _ in range(130):
            q = self.rng.random(4)
            u, v = (q[0] - 0.5) * self.W, (q[1] - 0.5) * self.H
            self.line([(u, v), (u + 0.006, v + 0.30 * q[2])], shade(c, 0.80 + 0.45 * q[3]), S * 1.2)
        self.rect(0, self.H * 0.12, self.W * 0.13, self.H * 0.76, fill=(62, 63, 65))                    # erosion strip, bright towards the tip
        self.rect(0, self.H * 0.40, self.W * 0.10, self.H * 0.19, fill=(104, 105, 106))
        for q in (0.085, 0.30, 0.655, 0.90):
            self.line([(-self.W / 2, y0 + self.H * q), (self.W / 2, y0 + self.H * q)], shade(c, 0.55), S)
        for k in range(5):                                   # doubler plates' bolts at the root
            for u in (-0.33, -0.17, 0.17, 0.33):
                self.circle(self.W * u, y0 + 0.07 + 0.065 * k, 0.011, fill=shade(c, 1.9))
        for s in (-0.27, 0.27):
            self.rect(self.W * s, y0 + self.H * 0.965, self.W * 0.40, 0.055, fill=(142, 116, 48))

    def d_tail_blade(self):
        c = tuple(self.spec["c"])
        self.rect(0, self.H * 0.10, self.W * 0.14, self.H * 0.78, fill=(104, 105, 106))
        self.scuffs(16, 0.05, 1.5, 0.7)
        for s in (-0.27, 0.27):
            self.rect(self.W * s, self.H * 0.42, self.W * 0.42, 0.030, fill=(142, 116, 48))

    def d_damper(self, ring):
        c = tuple(self.spec["c"])
        self.rect(0, self.H * 0.20, self.W, self.H * 0.07, fill=tuple(ring))
        self.rect(self.W * 0.10, -self.H * 0.08, self.W * 0.30, self.H * 0.22, fill=(46, 72, 112))
        self.squiggle(self.W * 0.10, -self.H * 0.08, self.W * 0.24, self.H * 0.16, (190, 200, 214), 2)
        for q in (-0.26, 0.11):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 1.6), S)

    def d_dome(self):
        c = tuple(self.spec["c"])
        for q, k in ((-0.42, 0.55), (-0.36, 1.35), (0.18, 0.72)):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, k), S * 1.2)
        for u, _ in self.around(0.072):
            self.circle(u, -self.H * 0.28, 0.006, fill=shade(c, 1.5))
        self.scuffs(40, 0.07, 1.45, 0.8)

    def d_hub_bolts(self):
        c = tuple(self.spec["c"])
        for u, _ in self.around(self.W / 12):
            self.circle(u, self.H * 0.06, 0.013, fill=(110, 111, 110), outline=(22, 22, 22))
        self.line([(-self.W / 2, -self.H * 0.26), (self.W / 2, -self.H * 0.26)], shade(c, 1.5), S)

    # ---------------------------------------------------------------- cabin

    def d_lining(self):
        c = tuple(self.spec["c"])
        self.edging((0.022,), 0.050, seam=True, k=0.62)
        for _ in range(int(self.W * self.H * 9)):            # clips, grommets, patches
            q = self.rng.random(3)
            u, v = (q[0] - 0.5) * self.W * 0.8, (q[1] - 0.5) * self.H * 0.8
            if q[2] < 0.4:
                self.rect(u, v, 0.050, 0.030, fill=shade(c, 1.22), outline=shade(c, 0.6), width=S * 0.8)
            else:
                self.circle(u, v, 0.008, fill=shade(c, 0.55))

    def d_frame_inside(self):
        self.edging((0.018,), 0.042, skip=lambda u, v: u < 0.006, seam=False)

    def d_bulkhead(self):
        c = tuple(self.spec["c"])
        for q in (1.02, 1.62, 1.98):
            _, v = self.at([(0, q)])[0]
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.55), S * 2)
            for u, _ in self.around(0.075):
                self.circle(u, v + 0.016, 0.0065, fill=(160, 162, 158))

    def d_cabin_floor(self):
        c = tuple(self.spec["c"])
        self.speckle(self.W * self.H * 1500, 0.004, 0.78, 1.28)
        for x, z0, z1 in ((0.155, -0.62, 0.60), (0.62, -0.62, 0.60)):
            self.line(self.at([(x, z0), (x, z1)]), shade(c, 0.55), S * 1.6)
        for z in (-0.10, 0.34):
            self.line(self.at([(0, z), (0.70, z)]), shade(c, 0.55), S * 1.6)
        for x, z in ((0.30, 0.20), (0.55, 0.20), (0.30, 0.50), (0.55, 0.50), (0.08, 0.10)):
            u, v = self.at([(x, z)])[0]
            self.circle(u, v, 0.022, fill=(26, 27, 27), outline=(140, 142, 140), width=S * 1.2)
            self.line([(u - 0.012, v), (u + 0.012, v)], (170, 172, 170), S * 1.4)
        self.scuffs(50, 0.14, 1.5, 0.75)

    def d_well_floor(self):
        c = tuple(self.spec["c"])
        self.speckle(self.W * self.H * 1200, 0.004, 0.78, 1.25)
        for z in (0.86, 1.14, 1.34):
            self.line(self.at([(0, z), (0.48, z)]), shade(c, 0.55), S * 1.4)
        self.scuffs(46, 0.10, 1.7, 0.75)

    def d_structure(self):
        c = tuple(self.spec["c"])
        for u, _ in self.around(0.10):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.66), S * 2)
            self.circle(u + 0.03, self.H * 0.30, 0.006, fill=shade(c, 1.6))

    def d_can_side(self):
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W * 0.90, self.H * 0.94, outline=shade(c, 0.66), width=S * 1.4)
        self.scuffs(24, 0.07, 1.45, 0.75)

    def d_can_front(self):
        self.d_can_side()

    def d_can_face(self):
        """Outer face of an ammunition can, as in photograph 30: yellow data plate, latches, worn edges."""
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W * 0.95, self.H * 0.97, outline=shade(c, 0.60), width=S * 1.4)
        for u in (-0.30, 0.30):
            self.rect(self.W * u, self.H * 0.44, 0.040, 0.050, fill=(92, 94, 92), outline=(24, 24, 24))
        self.rect(self.W * 0.22, self.H * 0.31, 0.120, 0.062, fill=(172, 148, 62), outline=(30, 28, 22))
        self.squiggle(self.W * 0.22, self.H * 0.31, 0.100, 0.046, INK, 3)
        self.text(-self.W * 0.10, -self.H * 0.16, 0.044, "CAL .50", (176, 164, 92))
        self.text(-self.W * 0.10, -self.H * 0.25, 0.030, "API LINKED", (176, 164, 92))
        self.scuffs(46, 0.06, 1.7, 0.7)

    def d_can_lid(self):
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W * 0.86, self.H * 0.86, outline=shade(c, 0.64), width=S * 1.4)
        self.screw4(0, 0, self.W * 0.92, self.H * 0.92, 0.007, shade(c, 1.6))

    def d_chute(self):
        """Flexible chute: overlapping steel links across it."""
        c = tuple(self.spec["c"])
        for q in np.arange(-self.H / 2, self.H / 2, 0.026):
            self.line([(-self.W / 2, q), (self.W / 2, q)], shade(c, 0.42), S * 1.6)
            self.line([(-self.W / 2, q + 0.008), (self.W / 2, q + 0.008)], shade(c, 1.45), S)

    def d_pad(self):
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W * 0.92, self.H * 0.90, outline=shade(c, 0.66), width=S * 1.2)

    def d_webbing(self):
        c = tuple(self.spec["c"])
        along = self.W >= self.H
        for q in (-0.30, 0.30):
            a, b = ((-self.W / 2, self.H * q), (self.W / 2, self.H * q)) if along else ((self.W * q, -self.H / 2), (self.W * q, self.H / 2))
            self.line([a, b], shade(c, 0.66), S * 0.9)

    def d_medic_bag(self):
        c = tuple(self.spec["c"])
        self.line([(-self.W / 2, self.H * 0.20), (self.W / 2, self.H * 0.20)], shade(c, 0.6), S * 1.6)
        if self.W > 0.20 and self.H > 0.14:
            self.rect(0, -self.H * 0.10, 0.086, 0.086, fill=(222, 220, 208))
            self.rect(0, -self.H * 0.10, 0.064, 0.022, fill=(176, 34, 30))
            self.rect(0, -self.H * 0.10, 0.022, 0.064, fill=(176, 34, 30))

    def d_soft_bag(self):
        c = tuple(self.spec["c"])
        self.tufts(self.W * self.H * 220, 0.05, 0.8, 1.2)
        self.line([(-self.W / 2, self.H * 0.24), (self.W / 2, self.H * 0.24)], shade(c, 0.5), S * 1.8)

    def d_bottle(self):
        self.rect(0, 0, self.W * 0.42, self.H * 0.50, fill=(222, 220, 210))
        self.squiggle(0, 0, self.W * 0.36, self.H * 0.40, (40, 40, 40), 5)
        self.rect(0, self.H * 0.16, self.W * 0.30, self.H * 0.08, fill=(40, 70, 130))

    # ---- seats

    def d_fleece(self):
        self.tufts(self.W * self.H * 5200, 0.012, 0.55, 1.60)

    def d_seat_back(self, m):
        """Black sling with two grey straps down it, cross stitching, worn where the back rests."""
        c = tuple(self.spec["c"])
        self.tufts(self.W * self.H * 700, 0.02, 0.8, 1.2)
        for u in (-0.112, 0.112):
            self.rect(u, 0, 0.062, self.H, fill=(98, 101, 99))
            for s in (-1, 1):
                self.line([(u + s * 0.026, -self.H / 2), (u + s * 0.026, self.H / 2)], (70, 72, 71), S * 0.9)
            for q in np.arange(-self.H / 2 + 0.05, self.H / 2, 0.105):
                self.rect(u, q, 0.050, 0.026, outline=(66, 68, 67), width=S * 0.9)
        for q in (-0.40, 0.40):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.5), S * 1.8)

    def d_sling_rear(self):
        c = tuple(self.spec["c"])
        for q in np.arange(-self.H / 2 + 0.04, self.H / 2, 0.070):
            self.line([(-0.15, q), (0.15, q + 0.030)], (104, 106, 100), S * 1.4)
            self.line([(0.15, q), (-0.15, q + 0.030)], (104, 106, 100), S * 1.4)
        for s in (-1, 1):
            self.line([(s * 0.155, -self.H / 2), (s * 0.155, self.H / 2)], shade(c, 0.55), S * 2)

    def d_head_rest(self):
        c = tuple(self.spec["c"])
        self.rect(0, 0, self.W * 0.86, self.H * 0.80, outline=shade(c, 0.60), width=S * 1.4)
        self.tufts(self.W * self.H * 900, 0.015, 0.8, 1.25)

    def d_buckle(self):
        for u, _ in self.around(self.W / 4):
            self.rect(u, 0, self.W / 14, self.H * 0.7, fill=(150, 34, 28))

    # ---------------------------------------------------------------- cockpit

    def d_cover_seams(self):
        """Canvas cover of the column: hem, snaps, oil stains and dust in its folds."""
        c = tuple(self.spec["c"])
        for _ in range(int(self.W * self.H * 60)):
            q = self.rng.random(4)
            u, v = (q[0] - 0.5) * self.W, (q[1] - 0.5) * self.H
            self.circle(u, v, 0.012 + 0.022 * q[2], fill=shade(c, 0.84 + 0.30 * q[3]))
        pitch = 0.075
        n = int((self.W + self.H) / pitch) + 2
        for k in range(-n, n):
            for g in (1, -1):
                u = k * pitch
                self.line([(u - self.H * 0.5 * g, -self.H / 2), (u + self.H * 0.5 * g, self.H / 2)], shade(c, 0.70), S)
        self.edging((0.020,), 0.10, seam=True, k=0.55)

    def button(self, u, v, w, h, c=(44, 46, 47), lit=None):
        self.rect(u, v, w, h, fill=(14, 14, 15))
        self.rect(u, v + h * 0.03, w * 0.82, h * 0.80, fill=c)
        self.squiggle(u, v, w * 0.56, h * 0.44, lit or (150, 152, 150), 2)

    def d_panel(self, m, *a):
        """Instrument column, seen from the seats: u to starboard, v up from its foot."""
        if a:
            return super().d_panel(m, *a)
        c = tuple(self.spec["c"])
        fr = lambda u, v, w, h: self.rect(u, v - self.cv, w, h, fill=(30, 31, 32), outline=(86, 88, 88), width=S * 0.9)
        # flanges with their fasteners down both sides
        for s in (-1, 1):
            self.line(self.at([(s * 0.187, 0.140), (s * 0.187, 0.735)]), shade(c, 0.5), S * 1.2)
            for q in np.arange(0.165, 0.735, 0.052):
                self.circle(s * 0.1945, q - self.cv, 0.0042, fill=(134, 136, 134))
        # weapons panel with its live window, switch blocks
        fr(-0.143, 0.322, 0.086, 0.068)
        self.text(-0.143, 0.350 - self.cv, 0.0115, "WPNS", PALE)
        for q in (-0.030, 0.030):
            self.circle(-0.143 + q * 1.22, 0.295 - self.cv, 0.003, fill=(130, 132, 130))
        fr(-0.142, 0.222, 0.084, 0.118)
        fr(0.128, 0.222, 0.098, 0.172)
        self.squiggle(0.128, 0.303 - self.cv, 0.060, 0.005, PALE, 1)
        for i in range(3):
            for j in range(2):
                self.button(0.098 + 0.030 * i, 0.252 - 0.024 * j - self.cv, 0.027, 0.021, (30, 46, 34) if (i, j) == (1, 0) else (44, 46, 47))
        for u, v in ((-0.165, 0.262), (-0.140, 0.262), (-0.118, 0.262), (-0.165, 0.222), (-0.140, 0.222), (-0.165, 0.182), (-0.140, 0.182), (0.100, 0.280), (0.128, 0.280), (0.157, 0.280), (0.105, 0.190), (0.130, 0.190), (0.155, 0.190),
                     (0.105, 0.140), (0.130, 0.140), (0.150, 0.140)):
            self.circle(u, v - self.cv, 0.0078, fill=(18, 18, 19), outline=(112, 114, 114), width=S * 0.8)
            self.squiggle(u, v + 0.0155 - self.cv, 0.018, 0.006, PALE, 1)
        self.rect(-0.118, 0.200 - self.cv, 0.026, 0.044, fill=(24, 25, 26), outline=(96, 98, 98), width=S * 0.8)
        # guarded switch, serial plate, test lamp
        self.rect(0.130, 0.190 - self.cv, 0.020, 0.030, outline=(176, 40, 32), width=S * 1.2)
        self.rect(-0.008, 0.672 - self.cv, 0.030, 0.012, fill=(34, 34, 32))
        self.squiggle(-0.008, 0.672 - self.cv, 0.024, 0.005, (214, 204, 150), 1)
        self.rect(-0.008, 0.657 - self.cv, 0.014, 0.013, fill=(20, 21, 22), outline=(92, 94, 94), width=S * 0.8)
        for u in (-0.055, -0.015, 0.025):                    # knobs at the foot: arcs of ticks
            for k in range(7):
                a = math.radians(210 - 40 * k)
                p = (u + 0.0115 * math.cos(a), 0.056 - self.cv + 0.0115 * math.sin(a))
                self.line([p, (u + 0.015 * math.cos(a), 0.056 - self.cv + 0.015 * math.sin(a))], PALE, S * 0.8)
        self.line(self.at([(-0.15, 0.028), (0.15, 0.028)]), shade(c, 0.5), S * 1.2)
        self.scuffs(26, 0.03, 1.5, 0.8)

    def d_mfd_bezel(self, w, h):
        self.rect(0, 0, w + 0.006, h + 0.006, fill=(5, 6, 7), outline=(88, 90, 92), width=S * 1.0)
        edge = (self.W - w) / 4
        for k in range(7):
            v = -h * 0.42 + h * 0.84 * k / 6
            for s in (-1, 1):
                self.rect(s * (w / 2 + edge), v, edge * 1.1, 0.0095, fill=(70, 72, 74), outline=(14, 14, 14), width=S * 0.8)
        self.screw4(0, 0, self.W - 0.010, self.H - 0.010, 0.0032, (136, 138, 138))
        self.rect(0, -(self.H + h) / 4, 0.030, 0.007, fill=(20, 20, 21), outline=(96, 98, 98), width=S * 0.8)

    def d_dial_bezel(self, r):
        self.circle(0, 0, r * 1.02, fill=(14, 14, 15), outline=(96, 98, 100), width=S * 1.2)
        self.circle(0, 0, r * 0.95, fill=(7, 7, 8))
        self.screw4(0, 0, self.W * 0.84, self.H * 0.84, 0.0038, (140, 142, 142))

    def d_readout_bezel(self):
        self.rect(0, 0, self.W * 0.78, self.H * 0.72, fill=(8, 6, 6), outline=(74, 76, 78), width=S * 0.9)
        for s in (-1, 1):
            self.circle(s * self.W * 0.45, 0, 0.0052, fill=(120, 122, 122), outline=(20, 20, 20))

    def d_chronometer(self):
        self.rect(0, 0, self.W * 0.95, self.H * 0.96, outline=(84, 86, 88), width=S * 0.9)
        self.squiggle(0, self.H * 0.425, 0.052, 0.005, PALE, 1)
        self.rect(0, self.H * 0.163, 0.061, 0.0405, fill=(6, 10, 16), outline=(70, 72, 74), width=S * 0.9)
        for u, c in ((-0.016, (72, 150, 196)), (0.014, (72, 150, 196))):
            self.circle(u, -self.H * 0.235, 0.0052, fill=c, outline=(16, 16, 16))
            self.squiggle(u, -self.H * 0.135, 0.020, 0.005, PALE, 1)
        self.squiggle(-0.004, -self.H * 0.385, 0.040, 0.006, (220, 220, 214), 1)

    def d_compass(self):
        self.rect(0, 0, self.W * 0.82, self.H * 0.60, fill=(10, 10, 11), outline=(96, 98, 98), width=S)
        for k in range(-3, 4):
            self.line([(k * self.W * 0.11, -0.010), (k * self.W * 0.11, 0.001 if k % 2 else 0.007)], PALE, S)
        self.line([(0, -self.H * 0.26), (0, self.H * 0.26)], (222, 120, 40), S)

    def d_console_top(self):
        self.screw4(0, 0, self.W * 0.95, self.H * 0.96, 0.004, (120, 122, 122))

    def d_cdu(self):
        """Control display unit (photograph 34): screen between rows of keys, key board below, u across, v towards the column."""
        W_, H_ = self.W, self.H
        dark = (16, 16, 17)
        self.rect(0, 0, W_ * 0.975, H_ * 0.985, outline=(80, 82, 84), width=S)
        self.rect(0, 0.094, 0.102, 0.074, fill=(5, 6, 6), outline=(96, 98, 100), width=S)
        for j in range(5):
            for s in (-1, 1):
                self.rect(s * 0.0595, 0.066 + 0.014 * j, 0.0105, 0.0088, fill=(82, 84, 86), outline=dark, width=S * 0.7)
        for v in (0.1415, 0.0465):
            for i in range(6):
                u = -0.050 + 0.020 * i
                self.rect(u, v, 0.0165, 0.0100, fill=(62, 64, 66), outline=dark, width=S * 0.7)
                self.squiggle(u, v, 0.010, 0.003, PALE, 1)
        rows = ("ABCDEFG", "HIJKLMN", "OPQRSTU", "VWXYZ/-", "1234567", "890.+*#")
        for j, row in enumerate(rows):
            for i, ch in enumerate(row):
                u, v = -0.0525 + 0.0175 * i, 0.022 - 0.0215 * j
                self.rect(u, v, 0.0145, 0.0165, fill=(58, 60, 62), outline=dark, width=S * 0.7)
                self.text(u, v, 0.0115, ch, PALE)
        for u, c in ((-0.050, (110, 112, 112)), (0.050, (110, 112, 112)), (-0.020, (40, 120, 60)), (0.020, (176, 130, 40))):
            self.circle(u, -H_ * 0.455, 0.0045, fill=c, outline=dark)

    def d_audio_panels(self):
        """Two intercom boxes behind the control units."""
        for s in (-1, 1):
            u = s * self.W * 0.255
            w = self.W * 0.47
            self.rect(u, 0, w, self.H * 0.95, fill=(30, 31, 32), outline=(86, 88, 90), width=S)
            self.screw4(u, 0, w * 0.90, self.H * 0.90, 0.0036, (130, 132, 132))
            for k in range(5):
                for e in (-1, 1):
                    self.squiggle(u - 0.036 + 0.018 * k, e * self.H * 0.205, 0.012, 0.004, PALE, 1)
            for e in (-1, 1):
                self.line([(u - w * 0.44, e * self.H * 0.145), (u + w * 0.44, e * self.H * 0.145)], (70, 72, 74), S * 0.8)
            for k in range(8):
                a = math.radians(200 - 32 * k)
                for c0, r in ((0.018, 0.019), (-0.026, 0.013)):
                    self.circle(u + c0 + r * math.cos(a), r * math.sin(a), 0.0016, fill=PALE)
            self.rect(u, self.H * 0.40, w * 0.46, 0.0135, fill=(12, 18, 13))
            self.squiggle(u, self.H * 0.40, w * 0.38, 0.008, (90, 200, 110), 1)

    def d_kick(self):
        self.rect(0, 0, self.W * 0.88, self.H * 0.84, outline=shade(self.spec["c"], 1.6), width=S)
        self.scuffs(14, 0.04, 1.7, 0.8)

    def d_rack_face(self):
        """Radios and breakers behind the seats, as in photograph 31."""
        H_, W_ = self.H, self.W
        rows = ((0.02, 0.24, "box"), (0.27, 0.20, "dials"), (0.48, 0.17, "label"), (0.66, 0.32, "breakers"))
        for a, h, kind in rows:
            v = -H_ / 2 + H_ * (a + h / 2)
            self.rect(0, v, W_ * 0.93, H_ * h * 0.94, fill=(32, 33, 34) if kind != "box" else (44, 46, 46), outline=(84, 86, 88), width=S)
            self.screw4(0, v, W_ * 0.86, H_ * h * 0.80, 0.0048, (136, 138, 138))
            if kind == "box":
                for q in range(5):
                    self.line([(-W_ * 0.34, v - 0.034 + 0.017 * q), (W_ * 0.34, v - 0.034 + 0.017 * q)], (20, 20, 20), S * 1.6)
            elif kind == "dials":
                for q in (-0.26, 0.0, 0.26):
                    self.circle(W_ * q, v, 0.021, fill=(14, 14, 15), outline=(120, 122, 122), width=S)
                    self.line([(W_ * q, v), (W_ * q + 0.009, v + 0.011)], PALE, S * 1.4)
            elif kind == "label":
                for q in (-0.27, 0.0, 0.27):
                    for e in (-0.2, 0.2):
                        self.rect(W_ * q, v + H_ * h * e, 0.060, 0.017, fill=(206, 206, 198))
                        self.squiggle(W_ * q, v + H_ * h * e, 0.050, 0.010, INK, 1)
            else:
                for i in range(6):
                    for j in range(4):
                        u, w = W_ * (-0.35 + 0.14 * i), v - H_ * h * 0.33 + H_ * h * 0.22 * j
                        self.circle(u, w, 0.0105, fill=(16, 16, 17), outline=(112, 114, 114), width=S * 0.8)
                        self.circle(u, w, 0.0045, fill=(214, 214, 206))

    def d_overhead(self):
        W_, H_ = self.W, self.H
        self.rect(0, 0, W_ * 0.96, H_ * 0.92, outline=(88, 90, 92), width=S)
        self.screw4(0, 0, W_ * 0.92, H_ * 0.82, 0.004, (136, 138, 138))
        for k in range(6):
            u = -0.120 + 0.048 * k
            self.circle(u, 0.030, 0.0085, fill=(16, 16, 17), outline=(112, 114, 114), width=S * 0.8)
            self.squiggle(u, 0.049, 0.030, 0.007, PALE, 1)
        for s in (-1, 1):                                    # under the two T handles
            self.stripes(s * 0.075, -0.028, 0.072, 0.040)
            self.rect(s * 0.075, -0.028, 0.044, 0.024, fill=(28, 29, 30))
        self.squiggle(0, -0.028, 0.050, 0.022, PALE, 2)

    def d_knurl(self):
        c = tuple(self.spec["c"])
        for u, _ in self.around(0.0052):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.62), S * 0.9)

    def d_pointer(self):
        self.rect(0, 0, self.W * 0.10, self.H, fill=PALE)

    def d_grip(self):
        self.speckle(self.W * self.H * 5000, 0.0025, 0.6, 1.7)
        self.squiggle(0, 0, 0.030, 0.022, (186, 186, 180), 2)

    def d_throttle_grip(self):
        c = tuple(self.spec["c"])
        for u, _ in self.around(0.0125):
            self.line([(u, -self.H * 0.40), (u, self.H * 0.40)], shade(c, 1.8), S * 1.0)

    def d_collective_head(self):
        for u, v, c in ((-0.010, 0.012, (176, 36, 30)), (0.011, 0.013, (190, 190, 184)), (-0.010, -0.012, (190, 190, 184)), (0.010, -0.010, (60, 62, 64))):
            self.circle(u, v, 0.0058, fill=(12, 12, 13))
            self.circle(u, v, 0.0042, fill=c)

    def d_pedal(self):
        c = tuple(self.spec["c"])
        for q in (-0.32, -0.11, 0.11, 0.32):
            self.line([(-self.W * 0.42, self.H * q), (self.W * 0.42, self.H * q)], shade(c, 0.45), S * 1.8)
            self.line([(-self.W * 0.42, self.H * q + 0.005), (self.W * 0.42, self.H * q + 0.005)], shade(c, 1.6), S)


# ------------------------------------------------------------------ the sheet

def weather(p, n, d):
    """Amounts of dust, soot, oil at points p with normals n, scaled by d."""
    x, y, z = np.abs(p[:, 0]), p[:, 1], p[:, 2]
    patch = 0.5 + 0.5 * noise3(p, 2.8, 31)
    run = 0.5 + 0.5 * noise3(p * (1, 0.22, 1), 10.0, 32)                             # streaks running down
    flow = 0.5 + 0.5 * noise3(p * (1, 1, 0.16), 9.0, 33)                             # and back along the hull
    low = 1 - step(y, 0.10, 0.95)
    up = np.clip(n[:, 1], 0, 1)
    dust = d * np.clip(0.07 * low * (0.4 + 0.8 * patch) + 0.08 * up * patch * (y < 1.1) + 0.05 * run * (y < 1.6) + 0.05 * up * patch, 0, 0.60)
    # the exhaust blows aft under the boom
    plume = np.exp(-((y - 1.45) / 0.36) ** 2) * step(-z, 1.72, 2.05) * (1 - step(-z, 2.9, 4.4)) * np.exp(-(x / 0.45) ** 2)
    rim = np.exp(-((y - 1.17) ** 2 + x ** 2) / 0.075) * step(-z, 1.50, 1.90)
    soot = d * np.clip((0.80 * plume * (0.45 + 0.55 * flow) + 0.75 * rim) * 0.9, 0, 0.80)
    leak = step(noise3(p * (1, 0.16, 1), 6.0, 41) + 0.35 * noise3(p, 17.0, 42), 0.42, 0.80)
    heads = np.exp(-((z + 0.5) / 0.8) ** 2) * (y > 1.7) + np.exp(-((z + 5.1) / 0.35) ** 2)          # below the gearboxes
    oil = d * np.clip(leak * (0.34 * heads + 0.26 * (n[:, 1] < -0.4) * (y > 0.4) * (y < 1.2) + 0.04), 0, 0.5)
    return dust, soot, oil


def painted(work, fontfile, info):
    """Colours and paint mask (eight channels) of the whole sheet."""
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    size, pad = layout["size"], layout["pad"]
    img, held = Image.new("RGB", (size, size), (40, 40, 40)), Image.new("L", (size, size), 0)
    body, dirt, glass = np.zeros((size, size), bool), np.zeros((size, size), np.float32), np.zeros((size, size), bool)
    P.EDGES["flat2"] = (0.24, 0.10, 3.0)
    lint = []
    for isl in layout["islands"]:
        spec = isl["paint"]
        canvas = Canvas(isl, pad, fontfile, zlib.crc32(json.dumps([spec, isl["bounds"]], sort_keys=True).encode()))
        tile = canvas.render()
        keep = canvas.keep.resize(tile.size, Image.BOX)
        lint += canvas.lint
        if spec["s"] != "flat" and not (spec.get("tube") or spec.get("noedge")):
            tile = P.edge_shade(tile, isl)
        if isl["turned"]:
            tile, keep = tile.transpose(Image.ROTATE_270), keep.transpose(Image.ROTATE_270)
        x, y = isl["rect"][:2]
        img.paste(tile, (x, y)), held.paste(keep, (x, y))
        box = (slice(y, y + tile.height), slice(x, x + tile.width))
        body[box], dirt[box], glass[box] = bool(spec.get("body")), spec.get("dirt", 0.0), spec["s"] == "flat"
    print("  lettering:", sorted(set(lint))[:12], len(set(lint)))
    rgb = np.asarray(img, np.float32).copy()
    held = np.asarray(held, np.float32) / 255
    pos, nrm, hit = Q.places(work, size)
    at = np.nonzero(hit & ~glass)
    p, n, col = pos[at].astype(np.float64), nrm[at], rgb[at]
    c0 = np.array(info["body"], np.float32)
    # what keeps the paint's own hue is paint, darker or lighter; stencils, rubber and bare metal are not
    k = (col / c0).mean(1, keepdims=True)
    paint = body[at] & (np.abs(col / c0 - k).max(1) < 0.13 * np.maximum(k[:, 0], 0.4))
    hull = body[at]
    fade = 0.055 * noise3(p, 1.6, 21) + 0.045 * noise3(p, 6.5, 22) + 0.025 * noise3(p, 24.0, 23)
    col = col * np.where(hull, 1 + fade, 1 + 0.5 * fade)[:, None]
    col = col * np.where(hull, np.interp(n[:, 1], (-1, -0.3, 0.0, 0.35, 1), (0.80, 0.90, 1.00, 1.12, 1.18)), 1.0)[:, None]
    dust, soot, oil = weather(p, n, dirt[at])
    for q, c in ((dust, DUST), (oil, OIL), (soot, SOOT)):
        col = col * (1 - q[:, None]) + c * q[:, None]
    chip = paint & (noise3(p, 44.0, 51) + 0.25 * noise3(p, 9.0, 52) > 1.04)
    col[chip] = col[chip] * 0.40 + np.array((138, 140, 134)) * 0.60
    rgb[at] = col
    ao = np.asarray(Image.open(os.path.join(work, "ao.png")).convert("L"), np.float32) / 255
    soft = ao.copy()
    for axis in (0, 1):
        soft = (np.roll(soft, 1, axis) + soft * 2 + np.roll(soft, -1, axis)) / 4
    rgb *= (AO_FLOOR + (1 - AO_FLOOR) * np.clip(soft * 1.06, 0, 1))[..., None]
    out = np.zeros((size, size, 8), np.uint8)
    out[..., :3] = np.clip(np.round(rgb / 2) * 2, 0, 254)
    out[..., 3] = 255
    out[glass] = (*PANE, 0, 0, 0, 0)
    cover = np.zeros((size, size), np.float32)
    cover[at] = paint * np.clip(1 - 0.75 * dust - 0.9 * soot - 0.5 * oil, 0, 1) * (~chip) * (1 - held[at])
    out[..., 7] = np.round(cover * 255)
    out[..., 4:7] = info["body"]
    out[glass, 4:] = 0
    return out


# ------------------------------------------------------------------ the model

BOX_FACES = [(0, 2, 1), (0, 3, 2), (4, 5, 6), (4, 6, 7), (0, 1, 5), (0, 5, 4), (3, 7, 6), (3, 6, 2), (1, 2, 6), (1, 6, 5), (0, 4, 7), (0, 7, 3)]


def solid(m, node, corners):
    """Give a collision or hit node these eight corners: (x0 y0 z0), (x1 y0 z0), (x1 y1 z0), (x0 y1 z0), then the same at z1."""
    i, w = m.worlds[node]
    inv = np.linalg.inv(w)
    c = np.array(corners, float)
    pos = (c @ inv[:3, :3].T + inv[:3, 3]).astype("<f4")
    a = m.accessor(pos, 5126, "VEC3", 34962, True)
    b = m.accessor(np.array(BOX_FACES, "<u2").reshape(-1, 1), 5123, "SCALAR", 34963)
    m.doc["meshes"].append({"name": node, "primitives": [{"attributes": {"POSITION": a}, "indices": b}]})
    m.doc["nodes"][i]["mesh"] = len(m.doc["meshes"]) - 1


def block(lo, hi):
    return wedge((lo[0], hi[0], lo[1], hi[1], lo[2]), (lo[0], hi[0], lo[1], hi[1], hi[2]))


def wedge(a, b):
    """Between two upright rectangles (x0, x1, y0, y1, z), the rear one first."""
    return [(x, y, q[4]) for q in (a, b) for x, y in ((q[0], q[2]), (q[1], q[2]), (q[1], q[3]), (q[0], q[3]))]


def slab(x, low, high):
    """Fin: thickness 2x between two levels (y, rear z, front z)."""
    return [(a, q[0], q[i]) for i in (1, 2) for a, q in ((-x, low), (x, low), (x, high), (-x, high))]


INSIDE = ("interior", "stick", "collective", "pedal")


def assemble(work, info):
    raw = os.path.join(work, "source.glb")
    with open(raw, "wb") as f:
        f.write(subprocess.run(["git", "show", "%s:src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/aircraft/ah_6/ah_6.glb" % info["source"]],
                               cwd=P.ROOT, check=True, capture_output=True).stdout)
    m = Z.Model(raw)
    doc = m.doc
    m.remove(["screen_gauges"])
    for o in doc["nodes"]:
        if "mesh" in o and not o["name"].startswith(("collider", "hit_")):
            o.pop("mesh")
    # materials: everything on the one sheet, the glass a copy of the paint but for the blending
    main = next(q for q in doc["materials"] if q["name"] == "paint")
    doc["materials"] = [main]
    for name, extra in (("interior_decor", {"alphaMode": "MASK", "alphaCutoff": 0.5}), ("glass_armor:windshield", {"alphaMode": "BLEND", "doubleSided": True})):
        doc["materials"].append({"name": name, "pbrMetallicRoughness": copy.deepcopy(main["pbrMetallicRoughness"]), **extra})
    for name in info["screens"]:
        doc["materials"].append({"name": "screen_" + name, "doubleSided": True, "alphaMode": "OPAQUE", "extras": {"textureSlot": "screen_" + name},
                                 "pbrMetallicRoughness": {"baseColorFactor": [0.02, 0.02, 0.02, 1], "metallicFactor": 0, "roughnessFactor": 0.5}})
    m.names = [q["name"] for q in doc["materials"]]
    moved = info["moved"]
    for hub, c in HUBS.items():
        doc["nodes"][m.index[hub]]["translation"] = list(c)
    for k in range(BLADES):                                    # flapping hinge of each blade, its arm turned so that the blade itself rests unturned
        a = 2 * math.pi * k / BLADES
        Q.child(m, "rotor_arm_%d" % k, "rotor", translation=[R_HINGE * math.sin(a), 0.0, R_HINGE * math.cos(a)], rotation=[0.0, math.sin(a / 2), 0.0, math.cos(a / 2)])
        Q.child(m, "rotor_blade_%d" % k, "rotor_arm_%d" % k)
    for name in ("interior", "glass_windshield"):
        Q.child(m, name)
    for name in ("stick", "stick_2", "collective", "collective_2", "pedal_l", "pedal_r", "gun_spin_l", "gun_spin_r"):
        Q.child(m, name, translation=list(moved[name]))
    for name, h in moved["hands"].items():
        part = "foot" if h["kind"] == "foot" else "hand"
        Q.child(m, name, h["parent"], translation=[a - b for a, b in zip(h["at"], moved[h["parent"]])],
                extras={"combinedassaultRole": part, "gemrenderHidden": True, "combinedassault": {part: h["which"]}, "combinedassaultInterface": h["seat"]})
    m.worlds = Z.worlds_of(doc)
    data = np.load(os.path.join(work, "mesh.npz"))
    for name in sorted(k[:-2] for k in data.files if k.endswith("|p")):
        idx = data[name + "|i"]
        mat = "glass_armor:windshield" if name.startswith("glass") else "interior_decor" if name.startswith(INSIDE) else "paint"
        n = data[name + "|n"][idx]
        m.write(name, {mat: (data[name + "|p"][idx], n / np.linalg.norm(n, axis=1, keepdims=True), data[name + "|t"][idx])})
    for name, quads in info["screens"].items():
        Q.child(m, "screen_" + name)
        pos, nrm, uv = [], [], []
        for q in quads:
            u0, v0, u1, v1 = q["uv"]
            c, t = q["at"], [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
            for i in (0, 3, 2, 0, 2, 1):
                pos.append(c[i]), nrm.append(q["n"]), uv.append(t[i])
        m.write("screen_" + name, {"screen_" + name: (np.array(pos), np.array(nrm), np.array(uv))})
    sockets(m)
    solids(m)
    doc["samplers"][doc["textures"][0]["sampler"]] = {"magFilter": 9728, "minFilter": 9728}
    Q.tidy(m)
    return m


def sockets(m):
    def at(name, *p, **kw):
        m.doc["nodes"][m.index[name]].update(translation=list(p), **kw)
    for s, who in ((-1, "sighting_system"), (1, "seat2")):
        for kind in ("seat", "view"):
            at("socket_%s_%s" % (kind, who), s * 0.370, 2.020, 0.940)
    q = math.sqrt(0.5)
    for s, who in ((1, "seat3"), (-1, "seat4")):              # on the planks, facing out
        for kind in ("seat", "view"):
            at("socket_%s_%s" % (kind, who), s * 1.000, 2.045, 0.100, rotation=[0.0, s * q, 0.0, q])
    at("socket_sight_sighting_system", 0.0, 0.600, 2.160)
    for i, s in ((0, 1), (1, -1)):
        at("socket_bolt_gun_%d" % i, s * 1.185, 0.650, -0.030, scale=[1.0, 1.0, 1.105])
        at("socket_bolt_rocket_%d" % i, s * 1.655, 0.630, -0.500)
    at("gun", 0.0, 0.650, 0.0)
    at("rocket", 0.0, 0.630, 0.0)
    at("socket_light_search", 0.0, 1.075, 2.120)
    at("socket_light_nav_l", 1.880, 0.930, 0.060)
    at("socket_light_nav_r", -1.880, 0.930, 0.060)
    at("socket_light_nav_tail", 0.0, 1.470, -5.205)


def solids(m):
    """Collision boxes round the new shape, engine bay and fuel cell."""
    shapes = {
        "cabin": block((-0.80, 0.600, -0.62), (0.80, 2.380, 1.45)),
        "nose": wedge((-0.70, 0.70, 0.700, 2.180, 1.45), (-0.24, 0.24, 1.020, 1.560, 2.11)),
        "engine bay": wedge((-0.20, 0.20, 0.990, 1.360, -1.93), (-0.74, 0.74, 0.620, 2.200, -0.62)),
        "cowling": block((-0.31, 2.240, -1.55), (0.31, 2.690, 0.24)),
        "boom": wedge((-0.10, 0.10, 1.700, 1.890, -4.95), (-0.28, 0.28, 1.480, 2.260, -1.40)),
        "fin": slab(0.045, (1.780, -5.150, -4.610), (2.955, -5.540, -5.205)),
        "lower fin": slab(0.040, (1.010, -5.125, -4.955), (1.780, -5.160, -4.690)),
        "tailplane": block((-0.88, 2.930, -5.60), (0.88, 3.010, -5.20)),
    }
    for s, side in ((1, "l"), (-1, "r")):
        flip = lambda lo, hi: block((min(s * lo[0], s * hi[0]), lo[1], lo[2]), (max(s * lo[0], s * hi[0]), hi[1], hi[2]))
        shapes["skid " + side] = flip((1.030, 0.0, -0.80), (1.130, 0.110, 1.90))
        shapes["plank " + side] = flip((0.720, 0.880, -0.41), (1.840, 0.952, 0.53))
        shapes["pod " + side] = flip((1.515, 0.490, -1.12), (1.795, 0.860, 0.70))
        shapes["gun " + side] = flip((1.070, 0.560, -0.50), (1.300, 0.860, 0.06))
    boxes = {}
    for k, (name, c) in enumerate(shapes.items()):
        node = "collider_vehicle_body_%d" % k
        Q.child(m, node, extras={"gemrenderHidden": True, "combinedassaultRole": "collider", "combinedassault": {"name": name}})
        boxes[node] = c
    boxes["hit_engine_1"] = block((-0.25, 1.020, -1.70), (0.25, 1.640, -0.72))
    boxes["hit_fuel_1"] = block((-0.44, 0.620, -0.50), (0.44, 0.920, 0.46))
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
    sheet = painted(args.work, args.font, info)
    m = assemble(args.work, info)
    path = os.path.join(folder, NAME + ".glb")
    P.glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    rotor_blades.split(path)
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    Image.fromarray(sheet[..., :4], "RGBA").save(texture, optimize=True)
    Image.fromarray(sheet[..., 4:], "RGBA").save(texture[:-4] + "_paint.png", optimize=True)
    if not args.out:
        subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"), os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

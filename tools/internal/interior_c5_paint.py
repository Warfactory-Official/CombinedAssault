#!/usr/bin/env python3
"""Paint the C-5 interior from interior_c5.py's layout + AO bake, put it on the aircraft's sheets beside the exterior
(intact, damaged, wrecked, with their paint masks) and splice the meshes into the pack model.

    python3 tools/internal/interior_c5_paint.py <work dir> [--font file.ttf] [--out dir]

--out writes the model and sheets into that directory instead of the pack.
The painter is interior_m1a2_paint.py's, with the aircraft's own markings added here.
"""
import argparse
import io
import json
import math
import os
import shutil
import subprocess
import sys
import tempfile

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_paint as P  # noqa: E402

S = P.S
shade = P.shade
MODEL = os.path.join(P.PACK, "models/aircraft/c5/c5.glb")
TEXTURES = os.path.join(P.PACK, "textures/aircraft/c5")
# the panes: the helicopters' flat glass as GemRender bakes it, 255 x (0.18, 0.26, 0.31) at 0.28 cover
GLASS_RGBA = (46, 66, 79, 71)
_base = P.base


def base(w, h, colour, style, rng):
    if style != "fleece":
        return _base(w, h, colour, style, rng)
    out = np.empty((h, w, 3), np.float32)
    out[:] = colour
    out += (P.noise(w, h, 3, rng) * 34 + P.noise(w, h, 11, rng) * 18)[..., None]
    out += (rng.random((h, w)).astype(np.float32) - 0.5)[..., None] * 16
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGB")


class Canvas(P.Canvas):
    def disc_(self, u, v, r, fill=None, outline=None, width=S):
        self.circle(u, v, r, fill=fill, outline=outline, width=width)

    def seam(self, a, b, c=None, dark=0.62, light=1.18, w=1.0):
        c = c or self.spec["c"]
        self.line([a, b], shade(c, dark), S * 1.4 * w)
        du, dv = (0.0, -0.012) if abs(b[1] - a[1]) < abs(b[0] - a[0]) else (0.012, 0.0)
        self.line([(a[0] + du, a[1] + dv), (b[0] + du, b[1] + dv)], shade(c, light), S)

    # ---- structure

    def d_seams(self, nu, nv):
        for k in range(nu + 1):
            u = -self.W / 2 + self.W * k / nu
            self.seam((u, -self.H / 2), (u, self.H / 2))
        for k in range(1, nv):
            v = -self.H / 2 + self.H * k / nv
            self.seam((-self.W / 2, v), (self.W / 2, v))

    def d_rivets(self, spacing):
        w, h = self.W - 0.12, self.H - 0.12
        if w <= 0.05 or h <= 0.05:
            return
        for k in range(int(w / spacing) + 1):
            u = -w / 2 + k * spacing
            for v in (-h / 2, h / 2):
                self.bolt(u, v, 0.012)
        for k in range(1, int(h / spacing)):
            v = -h / 2 + k * spacing
            for u in (-w / 2, w / 2):
                self.bolt(u, v, 0.012)

    def d_foot(self, height):
        c = self.spec["c"]
        self.rect(0, -self.H / 2 + height / 2, self.W, height, fill=shade(c, 0.74))
        self.line([(-self.W / 2, -self.H / 2 + height), (self.W / 2, -self.H / 2 + height)], shade(c, 1.25), S * 1.5)

    def d_lines(self, n, axis):
        c = self.spec["c"]
        for k in range(n):
            if axis == "u":
                v = -self.H / 2 + self.H * (k + 0.5) / n
                self.rect(0, v, self.W, 0.045, fill=shade(c, 0.76))
                self.line([(-self.W / 2, v + 0.028), (self.W / 2, v + 0.028)], shade(c, 1.28), S * 1.3)
            else:
                u = -self.W / 2 + self.W * (k + 0.5) / n
                self.rect(u, 0, 0.045, self.H, fill=shade(c, 0.76))
                self.line([(u + 0.028, -self.H / 2), (u + 0.028, self.H / 2)], shade(c, 1.28), S * 1.3)

    def d_quilt(self, pitch):
        c = self.spec["c"]
        span = self.W + self.H
        t = -span / 2
        while t <= span / 2:
            for sg in (1, -1):
                a = (t - self.H / 2 * sg, -self.H / 2)
                b = (t + self.H / 2 * sg, self.H / 2)
                self.line([a, b], shade(c, 0.78), S * 1.5)
                self.line([(a[0] + 0.022, a[1]), (b[0] + 0.022, b[1])], shade(c, 1.13), S * 1.5)
            t += pitch
        row = -self.H / 2
        k = 0
        while row <= self.H / 2:
            u = -self.W / 2 + (pitch / 2 if k % 2 else 0)
            while u <= self.W / 2:
                self.circle(u, row, 0.014, fill=shade(c, 0.66))
                u += pitch
            row += pitch / 2
            k += 1

    def d_blanket(self, n):
        c = self.spec["c"]
        for k in range(n + 1):
            u = -self.W / 2 + self.W * k / n
            self.rect(u, 0, 0.07, self.H, fill=shade(c, 0.86))
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.55), S * 1.6)
            v = -self.H / 2 + 0.12
            while v < self.H / 2:
                self.circle(u + 0.035, v, 0.016, fill=(96, 98, 92), outline=(60, 60, 56))
                v += 0.34
        for v in (-self.H / 2 + 0.03, self.H / 2 - 0.03):
            self.rect(0, v, self.W, 0.055, fill=shade(c, 0.8))

    def d_porthole(self, u, v, r):
        u = u * 1.0
        self.circle(u + 0.015, v - 0.02, r * 1.3, fill=shade(self.spec["c"], 0.62))
        self.circle(u, v, r * 1.25, fill=(168, 170, 164), outline=(70, 72, 68), width=S)
        self.circle(u, v, r * 0.9, fill=(120, 150, 168), outline=(52, 56, 58), width=S)
        self.circle(u, v - r * 0.18, r * 0.62, fill=(176, 206, 220))
        self.circle(u - r * 0.3, v + r * 0.3, r * 0.2, fill=(236, 246, 250))
        for a in range(8):
            q = a * math.pi / 4 + 0.39
            self.circle(u + math.cos(q) * r * 1.07, v + math.sin(q) * r * 1.07, r * 0.07, fill=(90, 92, 88))

    def d_junction(self, u, v, w, h):
        self.rect(u + 0.02, v - 0.025, w, h, fill=shade(self.spec["c"], 0.64))
        self.rect(u, v, w, h, fill=(112, 120, 122), outline=(46, 50, 52))
        self.d_panel(u, v, w * 0.8, h * 0.72)
        for k, x in enumerate((-0.28, -0.05, 0.2)):
            self.circle(u + w * x, v + h * 0.12, h * 0.09, fill=((200, 60, 44), (232, 188, 60), (88, 200, 104))[k], outline=(30, 30, 28))
        self.rect(u + w * 0.08, v - h * 0.18, w * 0.6, h * 0.12, fill=(214, 212, 196))
        for x in (-0.3, 0.12):
            self.line([(u + w * x, v - h / 2), (u + w * x - 0.03, v - h * 1.1), (u + w * x - 0.02, -self.H / 2)], (50, 50, 48), self.L(0.025))

    def d_niche(self, u, v, w, h):
        c = self.spec["c"]
        w, h = min(w, self.W * 0.45), min(h, self.H * 0.6)
        self.rect(u, v, w + 0.07, h + 0.07, fill=shade(c, 1.12), outline=shade(c, 0.6))
        self.rect(u, v, w, h, fill=(62, 68, 74), outline=(30, 34, 38))
        self.rect(u, v + h * 0.44, w, h * 0.12, fill=(40, 44, 50))
        n = max(3, int(w / 0.11))
        for k in range(n):
            x = u - w / 2 + w * (k + 0.5) / n
            top = v + h * (0.22 if k % 2 else 0.3)
            self.rect(x, v - h * 0.06, w / n * 0.36, h * 0.6, fill=(150, 152, 146), outline=(40, 42, 40))
            self.rect(x, top, w / n * 0.62, h * 0.1, fill=((184, 150, 70), (168, 56, 40), (190, 190, 180))[k % 3], outline=(40, 40, 36))
            self.line([(x, v - h * 0.36), (x + w / n * 0.2, v - h * 0.5)], (30, 30, 30), self.L(0.018))
        self.rect(u, v - h * 0.38, w * 0.94, h * 0.07, fill=(190, 170, 70))

    def d_hatch(self, u, v, w, h):
        c = self.spec["c"]
        w, h = min(w, self.W * 0.46), min(h, self.H * 0.72)
        self.rect(u, v, w, h, fill=shade(c, 1.05), outline=shade(c, 0.45), width=S * 2)
        self.rect(u, v, w * 0.86, h * 0.88, outline=shade(c, 0.72), width=S)
        for su in (-1, 1):
            for k in range(5):
                self.bolt(u + su * w * 0.46, v - h * 0.42 + h * 0.21 * k, 0.013)
        self.rect(u + w * 0.26, v, w * 0.16, h * 0.07, fill=(180, 52, 40), outline=(50, 20, 16))
        self.rect(u - w * 0.1, v + h * 0.2, w * 0.4, h * 0.13, fill=(210, 208, 190))
        for k in range(3):
            self.line([(u - w * 0.26, v + h * 0.235 - k * h * 0.034), (u + w * 0.06, v + h * 0.235 - k * h * 0.034)], (56, 54, 46), S)

    def d_placard(self, u, v, w, h):
        w, h = min(w, self.W * 0.7), min(h, self.H * 0.7)
        self.rect(u, v, w, h, fill=(212, 210, 192), outline=(48, 46, 38))
        self.rect(u, v + h * 0.3, w * 0.9, h * 0.22, fill=(186, 60, 44))
        for k in range(3):
            y = v + h * 0.04 - k * h * 0.17
            self.line([(u - w * 0.4, y), (u + w * (0.4 - 0.13 * (k % 2)), y)], (60, 58, 50), S * 1.2)

    def d_lattice(self, pitch):
        c = self.spec["c"]
        span = self.W + self.H
        t = -span / 2
        while t <= span / 2:
            for sg in (1, -1):
                a = (t - self.H / 2 * sg, -self.H / 2)
                b = (t + self.H / 2 * sg, self.H / 2)
                self.line([(a[0] + 0.03, a[1] - 0.03), (b[0] + 0.03, b[1] - 0.03)], shade(c, 0.62), self.L(0.075))
                self.line([a, b], shade(c, 1.07), self.L(0.065))
            t += pitch

    # ---- decks and ramps

    def d_cargodeck(self):
        c = self.spec["c"]
        v = -self.H / 2
        while v <= self.H / 2 + 1e-6:
            self.rect(0, v, self.W, 0.035, fill=shade(c, 0.66))
            self.line([(-self.W / 2, v + 0.026), (self.W / 2, v + 0.026)], shade(c, 1.3), S)
            v += self.H / 4
        for u in (-self.W * 0.5, -self.W * 0.17, self.W * 0.17, self.W * 0.5):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.74), S * 1.4)
        # slotted plates down the middle of each half
        v = -self.H / 2 + 0.065
        while v < self.H / 2 - 0.03:
            for u in (-0.13, 0.13):
                self.rect(u * self.W / 2.89, v, 0.17, 0.032, fill=shade(c, 0.56))
                self.line([(u * self.W / 2.89 - 0.085, v - 0.024), (u * self.W / 2.89 + 0.085, v - 0.024)], shade(c, 1.28), S)
            v += 0.13
        for u in (-1.24, -0.43, 0.43, 1.24):
            for k in range(4):
                x, y = u * self.W / 2.89, -self.H / 2 + self.H * (k + 0.5) / 4
                self.circle(x, y, 0.075, fill=shade(c, 0.58), outline=shade(c, 1.22), width=S)
                self.circle(x, y, 0.047, fill=shade(c, 1.12), outline=shade(c, 0.4), width=S)
                self.circle(x, y, 0.022, fill=shade(c, 0.36))
        self.d_scuff(int(self.W * self.H * 14))

    def d_cleats(self, pitch):
        c = self.spec["c"]
        v = -self.H / 2 + pitch / 2
        while v < self.H / 2:
            self.rect(0, v - 0.035, self.W, 0.05, fill=shade(c, 0.5))
            self.rect(0, v + 0.01, self.W, 0.055, fill=shade(c, 1.2))
            u = -self.W / 2 + 0.2
            while u < self.W / 2:
                self.circle(u, v + 0.01, 0.014, fill=shade(c, 0.6))
                u += 0.38
            v += pitch
        for u in np.arange(-self.W / 2 + 0.55, self.W / 2 - 0.3, 0.92):
            for v in np.arange(-self.H / 2 + pitch, self.H / 2, pitch * 3):
                self.circle(u, v + pitch * 0.5, 0.062, fill=shade(c, 0.55), outline=shade(c, 1.25), width=S)
                self.circle(u, v + pitch * 0.5, 0.026, fill=shade(c, 0.35))
        self.d_scuff(int(self.W * self.H * 10))

    def d_hazard(self, w):
        for su in (-1, 1):
            u = su * (self.W / 2 - w / 2)
            self.rect(u, 0, w, self.H, fill=(214, 176, 40))
            v = -self.H / 2 - w
            while v < self.H / 2 + w:
                p = [(u - w / 2, v), (u + w / 2, v + w), (u + w / 2, v + w * 1.8), (u - w / 2, v + w * 0.8)]
                p = [(a, min(max(b, -self.H / 2), self.H / 2)) for a, b in p]
                self.d.polygon([(self.X(a), self.Y(b)) for a, b in p], fill=(34, 32, 28))
                v += w * 1.7

    def d_diamond(self, pitch):
        c = self.spec["c"]
        for i in range(int(self.H / pitch) + 1):
            for j in range(int(self.W / pitch) + 1):
                u = -self.W / 2 + pitch * (j + 0.5 * (i % 2))
                v = -self.H / 2 + pitch * i
                d = pitch * 0.27
                e = d * (1 if (i + j) % 2 else -1)
                self.line([(u - d, v - e - 0.008), (u + d, v + e - 0.008)], shade(c, 0.62), S * 1.4)
                self.line([(u - d, v - e), (u + d, v + e)], shade(c, 1.4), S * 1.2)
        self.d_scuff(int(self.W * self.H * 18))

    def d_rollers(self):
        c = self.spec["c"]
        v = -self.H / 2 + 0.05
        while v < self.H / 2:
            self.rect(0, v, self.W * 0.82, 0.075, fill=(70, 72, 70))
            self.rect(0, v + 0.012, self.W * 0.72, 0.034, fill=(176, 178, 170))
            v += 0.17
        for u in (-self.W * 0.46, self.W * 0.46):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.6), S * 1.4)

    def d_hatchplate(self, u, v, w, h):
        w, h = min(w, self.W - 0.04), min(h, self.H - 0.04)
        self.d_stripes(u, v + h / 2 - 0.02, w, 0.04, (222, 182, 42), (32, 30, 26))
        self.d_stripes(u, v - h / 2 + 0.02, w, 0.04, (222, 182, 42), (32, 30, 26))
        self.rect(u, v, w * 0.82, h * 0.78, outline=(34, 36, 40), width=S * 2)
        self.circle(u, v, 0.055, outline=(184, 186, 180), width=self.L(0.016))
        self.rect(u, v - h * 0.26, w * 0.6, 0.075, fill=(212, 210, 192))
        self.text(u, v - h * 0.26, 0.05, "LADDER")

    # ---- flight deck

    def bezel(self, u, v, w, h, c=(30, 31, 34)):
        self.rect(u + 0.004, v - 0.005, w, h, fill=shade(self.spec["c"], 0.55))
        self.rect(u, v, w, h, fill=c, outline=(12, 12, 14))
        for su in (-1, 1):
            for sv in (-1, 1):
                self.circle(u + su * (w / 2 - 0.008), v + sv * (h / 2 - 0.008), 0.0035, fill=(150, 150, 144))

    def d_adi(self, u, v, r):
        self.bezel(u, v, r * 2.35, r * 2.35)
        x0, y0, x1, y1 = [int(t) for t in (self.X(u - r), self.Y(v + r), self.X(u + r), self.Y(v - r))]
        w, h = max(2, x1 - x0), max(2, y1 - y0)
        ball = Image.new("RGB", (w, h), (64, 128, 196))
        from PIL import ImageDraw
        d = ImageDraw.Draw(ball)
        d.rectangle([0, h * 0.52, w, h], fill=(128, 88, 50))
        d.line([(0, h * 0.52), (w, h * 0.52)], fill=(244, 244, 236), width=S)
        for k, half in ((0.27, 0.2), (0.39, 0.1), (0.65, 0.1), (0.77, 0.2)):
            d.line([(w * (0.5 - half), h * k), (w * (0.5 + half), h * k)], fill=(230, 230, 222), width=S)
        mask = Image.new("L", (w, h), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, w - 1, h - 1], fill=255)
        self.img.paste(ball, (x0, y0), mask)
        self.d.ellipse([x0, y0, x1, y1], outline=(170, 168, 158), width=S)
        for a, b in (((-0.7, 0), (-0.25, 0)), ((0.25, 0), (0.7, 0)), ((-0.25, 0), (0, -0.2)), ((0, -0.2), (0.25, 0))):
            self.line([(u + a[0] * r, v + a[1] * r), (u + b[0] * r, v + b[1] * r)], (250, 196, 40), S * 2)

    def d_hsi(self, u, v, r):
        self.bezel(u, v, r * 2.35, r * 2.35)
        self.circle(u, v, r, fill=(18, 19, 20), outline=(170, 168, 158), width=S)
        for k in range(24):
            a = math.radians(15 * k)
            q = 0.68 if k % 6 == 0 else 0.82
            self.line([(u + math.cos(a) * r * q, v + math.sin(a) * r * q), (u + math.cos(a) * r * 0.95, v + math.sin(a) * r * 0.95)],
                      (232, 232, 222), S)
        a = math.radians(62)
        self.line([(u - math.cos(a) * r * 0.66, v - math.sin(a) * r * 0.66), (u + math.cos(a) * r * 0.66, v + math.sin(a) * r * 0.66)],
                  (240, 190, 40), S * 1.8)
        self.line([(u - r * 0.2, v), (u + r * 0.2, v)], (240, 240, 232), S * 1.6)
        self.line([(u, v - r * 0.24), (u, v + r * 0.2)], (240, 240, 232), S * 1.6)

    def d_tapes(self, u, v, w, h):
        self.bezel(u, v, w, h)
        for k, x in enumerate((-0.23, 0.23)):
            self.rect(u + w * x, v - h * 0.03, w * 0.3, h * 0.76, fill=(206, 204, 190))
            for i in range(9):
                y = v - h * 0.39 + h * 0.09 * i
                self.line([(u + w * (x - 0.13), y), (u + w * (x + (0.02 if i % 2 else 0.12)), y)], (30, 30, 28), S)
            top = v - h * 0.41 + h * (0.34 + 0.16 * ((k + int(u * 37)) % 2))
            self.rect(u + w * (x + 0.08), top, w * 0.12, h * 0.07, fill=(214, 52, 38))
        self.rect(u, v + h * 0.43, w * 0.78, h * 0.07, fill=(150, 150, 140))
        self.line([(u - w * 0.42, v - h * 0.12), (u + w * 0.42, v - h * 0.12)], (240, 180, 40), S)

    def d_scope(self, u, v, w, h):
        self.bezel(u, v, w, h)
        r = min(w, h) * 0.4
        self.circle(u, v, r, fill=(12, 40, 22), outline=(86, 110, 88), width=S)
        for k in (0.35, 0.68):
            self.circle(u, v, r * k, outline=(44, 118, 62), width=S)
        for a in (0.9, 1.1, 2.6):
            self.line([(u, v), (u + math.cos(a) * r * 0.95, v + math.sin(a) * r * 0.95)], (100, 232, 124), S)
        for du, dv in ((0.3, 0.45), (-0.42, 0.2), (0.5, -0.25)):
            self.circle(u + du * r, v + dv * r, r * 0.07, fill=(150, 250, 160))

    def d_annun(self, u, v, w, h, rows, cols):
        self.rect(u, v, w, h, fill=(24, 24, 26), outline=(10, 10, 12))
        for i in range(rows):
            for j in range(cols):
                x = u - w / 2 + w * (j + 0.5) / cols
                y = v + h / 2 - h * (i + 0.5) / rows
                pick = int(self.rng.integers(0, 9))
                c = (238, 166, 40) if pick == 0 else (96, 210, 110) if pick == 1 else (206, 62, 44) if pick == 2 else (96, 90, 74)
                self.rect(x, y, w / cols * 0.76, h / rows * 0.6, fill=c)
                self.line([(x - w / cols * 0.24, y), (x + w / cols * 0.24, y)], shade(c, 0.45), S)

    def d_radios(self, u, v, w, h):
        w, h = min(w, self.W - 0.02), min(h, self.H - 0.02)
        nu, nv = max(1, int(round(w / 0.17))), max(1, int(round(h / 0.125)))
        for i in range(nv):
            for j in range(nu):
                cw, ch = w / nu, h / nv
                x = u - w / 2 + cw * (j + 0.5)
                y = v + h / 2 - ch * (i + 0.5)
                tone = (58, 62, 68) if self.rng.random() < 0.6 else (40, 42, 46)
                self.rect(x, y, cw * 0.94, ch * 0.92, fill=tone, outline=(16, 17, 19))
                self.line([(x - cw * 0.34, y + ch * 0.34), (x + cw * 0.2, y + ch * 0.34)], (182, 182, 172), S)
                kind = int(self.rng.integers(0, 5))
                if kind == 0:
                    for dx in (-0.22, 0.22):
                        self.d_knob(x + cw * dx, y - ch * 0.1, min(cw, ch) * 0.17)
                elif kind == 1:
                    for k in range(4):
                        self.d_switch(x - cw * 0.3 + cw * 0.2 * k, y - ch * 0.1, min(cw * 0.17, ch * 0.3))
                elif kind == 2:
                    self.rect(x - cw * 0.08, y + ch * 0.04, cw * 0.6, ch * 0.28, fill=(14, 30, 18))
                    for k in range(4):
                        self.rect(x - cw * 0.28 + cw * 0.13 * k, y + ch * 0.04, cw * 0.07, ch * 0.17, fill=(108, 232, 126))
                    self.d_knob(x + cw * 0.32, y - ch * 0.22, min(cw, ch) * 0.12)
                elif kind == 3:
                    self.d_keys(x, y - ch * 0.09, cw * 0.72, ch * 0.5, 2, 5)
                else:
                    for k in range(3):
                        self.circle(x - cw * 0.27 + cw * 0.27 * k, y - ch * 0.1, min(cw, ch) * 0.11,
                                    fill=((232, 160, 40), (190, 190, 178), (190, 190, 178))[k], outline=(14, 14, 14))
        self.rect(u, v, w, h, outline=(150, 152, 146), width=S)

    def d_breakers(self, u, v, w, h):
        w, h = min(w, self.W - 0.03), min(h, self.H - 0.03)
        self.rect(u, v, w, h, fill=(42, 46, 52), outline=(18, 20, 22))
        nu, nv = max(1, int(w / 0.052)), max(1, int(h / 0.07))
        for i in range(nv):
            y = v + h / 2 - h * (i + 0.5) / nv
            self.line([(u - w * 0.44, y + h / nv * 0.36), (u + w * 0.44, y + h / nv * 0.36)], (150, 150, 140), S * 0.8)
            for j in range(nu):
                x = u - w / 2 + w * (j + 0.5) / nu
                self.circle(x, y - h / nv * 0.05, 0.015, fill=(190, 188, 176) if self.rng.random() < 0.82 else (206, 70, 46), outline=(10, 10, 10))
                self.circle(x, y - h / nv * 0.05, 0.008, fill=(36, 36, 34))

    def d_grid_dials(self, u, v, w, h, rows, cols):
        self.rect(u, v, w, h, fill=(34, 38, 44), outline=(14, 16, 18))
        r = min(w / cols, h / rows) * 0.33
        for i in range(rows):
            for j in range(cols):
                x = u - w / 2 + w * (j + 0.5) / cols
                y = v + h / 2 - h * (i + 0.5) / rows
                self.d_dial(x, y + h / rows * 0.06, r, float(self.rng.random()))
                self.line([(x - r * 0.8, y - h / rows * 0.42), (x + r * 0.8, y - h / rows * 0.42)], (176, 176, 166), S)

    def d_schematic(self, u, v, w, h):
        self.rect(u, v, w, h, fill=(46, 52, 60), outline=(16, 18, 22))
        tanks = [(-0.36, 0.26), (-0.12, 0.3), (0.12, 0.3), (0.36, 0.26), (-0.24, -0.04), (0.24, -0.04)]
        for x, y in tanks:
            self.line([(u + x * w, v + y * h), (u + x * w, v - h * 0.22), (u, v - h * 0.22)], (224, 184, 60), S * 1.6)
        for x, y in tanks:
            self.rect(u + x * w, v + y * h, w * 0.17, h * 0.17, fill=(24, 28, 34), outline=(220, 220, 208))
            self.d_dial(u + x * w, v + y * h, min(w * 0.06, h * 0.06), float(self.rng.random()))
        for k in range(5):
            x = u - w * 0.4 + w * 0.2 * k
            self.d_knob(x, v - h * 0.22, h * 0.032)
            self.d_switch(x, v - h * 0.4, h * 0.07)

    def d_chart(self, u, v, w, h):
        w, h = min(w, self.W - 0.05), min(h, self.H - 0.04)
        self.rect(u, v, w, h, fill=(214, 206, 170), outline=(90, 82, 58))
        for _ in range(9):
            x = u + (self.rng.random() - 0.5) * w * 0.72
            y = v + (self.rng.random() - 0.5) * h * 0.68
            self.circle(x, y, 0.018 + self.rng.random() * 0.04,
                        fill=(150, 176, 130) if self.rng.random() < 0.6 else (140, 172, 190))
        for k in range(1, 5):
            self.line([(u - w / 2 + w * k / 5, v - h / 2), (u - w / 2 + w * k / 5, v + h / 2)], (150, 140, 108), S * 0.7)
        for k in range(1, 3):
            self.line([(u - w / 2, v - h / 2 + h * k / 3), (u + w / 2, v - h / 2 + h * k / 3)], (150, 140, 108), S * 0.7)
        self.line([(u - w * 0.38, v - h * 0.22), (u - w * 0.06, v + h * 0.12), (u + w * 0.36, v + h * 0.2)], (196, 54, 40), S * 1.3)

    def d_sheetpaper(self, u, v, w, h):
        w, h = min(w, self.W - 0.05), min(h, self.H - 0.04)
        self.rect(u + 0.012, v - 0.012, w, h, fill=shade(self.spec["c"], 0.7))
        self.rect(u, v, w, h, fill=(226, 224, 210), outline=(120, 116, 100))
        for k in range(7):
            y = v + h * 0.34 - h * 0.11 * k
            self.line([(u - w * 0.38, y), (u + w * (0.38 - 0.2 * (k % 3 == 2)), y)], (110, 108, 98), S * 0.8)
        self.rect(u, v + h * 0.47, w * 0.34, h * 0.07, fill=(60, 62, 66))

    def d_handles(self, n, length):
        for k in range(n):
            u = -self.W / 2 + self.W * (k + 0.5) / n
            self.d_panel(u, self.H * 0.16, self.W / n * 0.84, self.H * 0.42)
            self.rect(u, self.H * 0.24, min(length, self.W / n * 0.5), 0.03, fill=(64, 66, 66), outline=(26, 28, 28))
            self.d_panel(u, -self.H * 0.25, self.W / n * 0.84, self.H * 0.3)

    def d_door(self, u, v, w, h):
        c = self.spec["c"]
        h = min(h, self.H - 0.06)
        self.rect(u, v, w + 0.09, h + 0.07, fill=shade(c, 0.6))
        self.rect(u, v, w, h, fill=shade(c, 1.12), outline=shade(c, 0.45), width=S)
        self.d_panel(u, v - h * 0.24, w * 0.74, h * 0.36)
        self.rect(u, v + h * 0.24, w * 0.38, h * 0.18, fill=(30, 40, 48), outline=(150, 152, 146), width=S * 1.5)
        self.rect(u - w * 0.33, v - h * 0.01, w * 0.07, h * 0.09, fill=(188, 190, 184), outline=(40, 42, 42))

    def d_galley(self, u, v, w, h):
        c = self.spec["c"]
        self.rect(u, v + h * 0.3, w * 0.9, h * 0.3, fill=shade(c, 0.9), outline=shade(c, 0.45))
        self.rect(u - w * 0.2, v + h * 0.3, w * 0.34, h * 0.2, fill=(30, 34, 38), outline=(180, 182, 176), width=S)
        self.rect(u - w * 0.2, v + h * 0.4, w * 0.28, 0.022, fill=(190, 192, 186))
        self.rect(u + w * 0.2, v + h * 0.29, w * 0.3, h * 0.22, fill=(52, 54, 56), outline=(20, 20, 20))
        self.circle(u + w * 0.14, v + h * 0.35, 0.016, fill=(232, 70, 48))
        self.circle(u + w * 0.26, v + h * 0.35, 0.016, fill=(96, 220, 110))
        self.rect(u + w * 0.2, v + h * 0.24, w * 0.18, h * 0.07, fill=(24, 22, 20))
        for i in range(2):
            for j in range(3):
                x, y = u - w * 0.3 + w * 0.3 * j, v - h * 0.04 - h * 0.18 * i
                self.rect(x, y, w * 0.26, h * 0.15, fill=shade(c, 1.06), outline=shade(c, 0.45))
                self.rect(x, y + h * 0.04, w * 0.1, 0.022, fill=(50, 52, 52))
        self.rect(u, v - h * 0.39, w * 0.84, h * 0.12, fill=shade(c, 0.82), outline=shade(c, 0.45))
        self.d_vents(u, v - h * 0.39, w * 0.7, h * 0.08, 3)

    def d_pocket(self, u, v, w, h):
        c = self.spec["c"]
        self.rect(u, v, w, h, fill=(52, 62, 90), outline=(24, 28, 44), width=S)
        self.rect(u, v + h * 0.36, w, h * 0.26, fill=(62, 74, 104), outline=(24, 28, 44))
        self.circle(u, v + h * 0.26, 0.012, fill=(180, 180, 170))
        self.line([(u - w * 0.4, v + h * 0.62), (u + w * 0.4, v + h * 0.62)], shade(c, 0.6), S)

    def d_belts(self, dx):
        strap, edge = (104, 112, 88), (52, 58, 44)
        for s in (-1, 1):
            self.rect(s * dx, 0.03, 0.055, self.H * 0.9, fill=strap, outline=edge)
            self.rect(s * dx, -self.H * 0.1, 0.075, 0.055, fill=(170, 172, 166), outline=(50, 52, 50))
        self.rect(0, -self.H * 0.33, self.W * 0.84, 0.05, fill=strap, outline=edge)
        self.circle(0, -self.H * 0.33, 0.04, fill=(176, 178, 172), outline=(50, 52, 50), width=S)

    def d_emblem(self, u, v, r):
        self.circle(u, v, r * 1.14, fill=(206, 204, 196))
        self.circle(u, v, r, fill=(48, 96, 178))
        for k in (0.34, 0.7):
            x0, y0, x1, y1 = self.box(u, v, r * 2 * k, r * 1.84)
            self.d.ellipse([x0, y0, x1, y1], outline=(196, 216, 240), width=S)
        for k in (-0.42, 0.42):
            self.line([(u - r * 0.86, v + r * k), (u + r * 0.86, v + r * k)], (196, 216, 240), S)
        self.rect(u, v, r * 2.0, r * 0.72, fill=(48, 96, 178))
        self.text(u, v, r * 0.62, "C-5", (250, 250, 244))


P.base = base
P.Canvas = Canvas
P.EDGES["fleece"] = (0.22, 0.2, 4.0)
P.AO_FLOOR = 0.58


def sheets(interior, work, out_dir):
    """The aircraft's textures grown to the one sheet (see onto_sheet in interior_c5.py): the exterior's own pictures
    in their corner, the panes' clear block, the interior in the margin. The damage tiles' margins are derived as every
    sheet's are; their exteriors and the paint masks are the source's, the masks covering the exterior alone."""
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    size, source = layout["size"], layout["sheet"]["source"]
    corner, glass = layout["sheet"]["exterior"], layout["sheet"]["glass"]
    pack = os.path.relpath(P.PACK, P.ROOT).replace(os.sep, "/")

    def source_png(name):
        data = subprocess.run(["git", "-C", P.ROOT, "show", f"{source}:{pack}/textures/aircraft/c5/{name}"],
                              check=True, capture_output=True).stdout
        return Image.open(io.BytesIO(data)).convert("RGBA")

    sys.path.insert(0, os.path.join(P.ROOT, "tools"))
    import damage_textures
    with tempfile.TemporaryDirectory() as tmp:
        copy = os.path.join(tmp, "c5_interior.png")
        interior.save(copy)
        damage_textures.derive(copy)
        margins = {}
        for suffix in ("", "_damaged", "_wrecked"):
            with Image.open(copy[:-4] + suffix + ".png") as tile:
                margins[suffix] = tile.convert("RGBA")
    for suffix, sheet in margins.items():
        exterior = source_png("c5%s.png" % suffix)
        assert exterior.size == (corner, corner) and sheet.size == (size, size)
        sheet.paste(exterior, (0, 0))
        sheet.paste(GLASS_RGBA, (corner, 0, corner + glass, glass))
        sheet.save(os.path.join(out_dir, "c5%s.png" % suffix), optimize=True)
        mask = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        mask.paste(source_png("c5%s_paint.png" % suffix), (0, 0))
        mask.save(os.path.join(out_dir, "c5%s_paint.png" % suffix), optimize=True)
    print("wrote the sheets in", out_dir)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--font", default="arialbd.ttf")
    parser.add_argument("--out")
    args = parser.parse_args()
    model, textures = MODEL, TEXTURES
    if args.out:
        os.makedirs(args.out, exist_ok=True)
        model, textures = os.path.join(args.out, "c5.glb"), args.out
    sheets(P.paint_atlas(args.work, args.font), args.work, textures)
    P.splice(args.work, model)


if __name__ == "__main__":
    main()

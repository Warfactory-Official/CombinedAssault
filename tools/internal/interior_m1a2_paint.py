#!/usr/bin/env python3
"""Paint the M1A2 interior atlas from interior_m1a2.py's layout + AO bake, splice the meshes into the pack model,
derive the damaged / wrecked tiles.

    python3 tools/internal/interior_m1a2_paint.py <work dir> [--font file.ttf]

Style follows the hull paint: flat base, dark panel outlines with soft edge shade, painted bolts, stencils.
Stencils are fitted to the flat of their face or plate; <work>/lint.txt lists any too small to read or crossing
another fitting.
"""
import argparse
import json
import math
import os
import subprocess
import sys
import zlib

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PACK = os.path.join(ROOT, "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault")
MODEL = os.path.join(PACK, "models/ground/m1a2/m1a2.glb")
ATLAS = os.path.join(PACK, "textures/ground/m1a2/m1a2_interior.png")
sys.path.insert(0, os.path.join(ROOT, "tools"))
import glb  # noqa: E402

S = 3  # supersampling
AO_FLOOR = 0.40
INK = (30, 28, 24)
LIGHT = (228, 224, 210)
# outline strength, soft shade strength, soft width (atlas px)
EDGES = {"paint": (0.46, 0.17, 5.0), "metal": (0.38, 0.14, 4.0), "floor": (0.28, 0.12, 4.0), "vinyl": (0.25, 0.22, 4.0),
         "rubber": (0.10, -0.10, 2.5), "canvas": (0.30, 0.20, 5.0), "glass": (0.55, 0.10, 2.0)}

FONTS = {}


def font(size, path):
    key = (size, path)
    if key not in FONTS:
        for candidate in (path, "arialbd.ttf", "DejaVuSans-Bold.ttf"):
            try:
                FONTS[key] = ImageFont.truetype(candidate, size)
                break
            except OSError:
                continue
        else:
            FONTS[key] = ImageFont.load_default(size)
    return FONTS[key]


def shade(c, k):
    return tuple(int(max(0, min(255, v * k))) for v in c)


def noise(w, h, cell, rng):
    grid = rng.random((h // cell + 3, w // cell + 3))
    im = Image.fromarray((grid * 255).astype(np.uint8)).resize(((w // cell + 3) * cell, (h // cell + 3) * cell), Image.BILINEAR)
    return np.asarray(im, np.float32)[:h, :w] / 255 - 0.5


def base(w, h, colour, style, rng):
    """w, h in atlas pixels."""
    out = np.empty((h, w, 3), np.float32)
    out[:] = colour
    grain = rng.random((h, w)).astype(np.float32) - 0.5
    if style == "paint":
        out += (noise(w, h, 22, rng) * 7 + noise(w, h, 7, rng) * 2)[..., None]
    elif style == "metal":
        streak = np.repeat(rng.random((h, max(1, w // 9) + 1)), 9, axis=1)[:, :w] - 0.5
        out += (noise(w, h, 18, rng) * 8 + streak * 3)[..., None]
    elif style == "floor":
        out += (noise(w, h, 26, rng) * 12 + noise(w, h, 5, rng) * 6 + grain * 5)[..., None]
    elif style == "vinyl":
        out += (noise(w, h, 9, rng) * 8)[..., None]
    elif style == "canvas":
        yy, xx = np.mgrid[0:h, 0:w]
        weave = ((xx // 1 + yy // 1) % 2).astype(np.float32) - 0.5
        out += (noise(w, h, 14, rng) * 18 + weave * 4)[..., None]
    elif style == "glass":
        yy, xx = np.mgrid[0:h, 0:w]
        t = yy / max(1, h - 1)
        out *= (1.25 - 0.55 * t)[..., None]
        band = np.exp(-(((xx + yy * 1.4) / max(1, w + h * 1.4) - 0.34) / 0.07) ** 2)
        out += (band * 70)[..., None]
    elif style != "flat":
        out += (noise(w, h, 8, rng) * 5)[..., None]
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGB")


class Canvas:
    def __init__(self, isl, pad, fontfile, seed):
        self.isl = isl
        x, y, w, h = isl["rect"]
        self.w, self.h = w, h
        self.s = isl["scale"]
        self.pad = pad
        u0, v0, u1, v1 = isl["bounds"]
        self.cu, self.cv = (u0 + u1) / 2, (v0 + v1) / 2
        self.W, self.H = u1 - u0, v1 - v0
        self.rng = np.random.default_rng(seed)
        spec = isl["paint"]
        self.spec = spec
        self.fontfile = fontfile
        self.img = base(w, h, spec["c"], spec["s"], self.rng).resize((w * S, h * S), Image.NEAREST)
        self.d = ImageDraw.Draw(self.img)
        self.lint, self.plates, self.fixtures = [], [], []
        for d in spec["d"]:
            name, a = d[0], d[1:]
            if name == "rect" and not (len(a) > 5 and a[5].get("hollow")):
                self.plates.append((a[0], a[1], a[2], a[3]))
            elif name == "lamp":
                self.fixtures.append((name, a[0], a[1], a[2] * 1.4, a[2] * 1.4))
            elif name == "knob":
                self.fixtures.append((name, a[0], a[1], a[2], a[2]))
            elif name == "switch":
                self.fixtures.append((name, a[0], a[1], a[2] * 0.45, a[2] * 0.7))
            elif name == "dial":
                self.fixtures.append((name, a[0], a[1], a[2] * 1.15, a[2] * 1.15))
            elif name == "keys":
                self.fixtures.append(("key pad", a[0], a[1], a[2] / 2, a[3] / 2))

    def X(self, u):
        return (self.pad + (u + self.W / 2) * self.s) * S

    def Y(self, v):
        return (self.pad + (self.H / 2 - v) * self.s) * S

    def L(self, m):
        return m * self.s * S

    def box(self, u, v, w, h):
        return [self.X(u - w / 2), self.Y(v + h / 2), self.X(u + w / 2), self.Y(v - h / 2)]

    def circle(self, u, v, r, fill=None, outline=None, width=1):
        r = max(self.L(r), 0.7 * S)
        x, y = self.X(u), self.Y(v)
        self.d.ellipse([x - r, y - r, x + r, y + r], fill=fill, outline=outline, width=int(max(1, width)))

    def line(self, pts, fill, width):
        self.d.line([(self.X(u), self.Y(v)) for u, v in pts], fill=tuple(fill), width=int(max(1, width)))

    def rect(self, u, v, w, h, fill=None, outline=None, width=S):
        b = self.box(u, v, w, h)
        if b[2] - b[0] < 1 or b[3] - b[1] < 1:
            return
        r = min(self.L(0.006), (b[2] - b[0]) / 4, (b[3] - b[1]) / 4)
        self.d.rounded_rectangle(b, radius=r, fill=fill, outline=outline, width=int(width))

    # ---- decals

    def text(self, u, v, h, s, c=INK, kw=None):
        """Centred at (u, v), at most h tall, never past the flat of the face or the plate it sits on."""
        flat_w, flat_h = self.spec.get("flat") or (self.W, self.H)
        room_w = 2 * (flat_w / 2 - abs(u)) - 0.008
        room_h = 2 * (flat_h / 2 - abs(v)) - 0.003
        for pu, pv, pw, ph in self.plates:
            if abs(u - pu) < pw / 2 and abs(v - pv) < ph / 2:
                room_w = min(room_w, 2 * (pw / 2 - abs(u - pu)) - 0.006)
                room_h = min(room_h, ph * 0.86)
        h = min(h, room_h)
        if room_w <= 0.004 or h <= 0.004:
            self.lint.append("no room for %r" % s)
            return
        size = self.L(h) * 1.25
        width = font(100, self.fontfile).getlength(s) / 100 * size
        if width > self.L(room_w):
            size *= self.L(room_w) / width
        size = max(int(size), 4)
        f = font(size, self.fontfile)
        glyph = size / S * 0.72
        if glyph < 4.4:
            self.lint.append("%r only %.1f texels tall" % (s, glyph))
        half_w, half_h = f.getlength(s) / 2 / (self.s * S), size * 0.36 / (self.s * S)
        for name, ou, ov, rw, rh in self.fixtures:
            if abs(u - ou) < half_w + rw - 0.002 and abs(v - ov) < half_h + rh - 0.002:
                self.lint.append("%r crosses a %s" % (s, name))
        self.d.text((self.X(u), self.Y(v)), s, font=f, fill=tuple(c), anchor="mm")

    def d_text(self, u, v, h, s, c, kw=None):
        self.text(u, v, h, s, c)

    def d_rect(self, u, v, w, h, c, kw=None):
        kw = kw or {}
        if kw.get("hollow"):
            self.rect(u, v, w, h, outline=tuple(c), width=S)
            return
        self.rect(u, v, w, h, fill=tuple(c), outline=shade(c, 0.45) if kw.get("o") else None)
        if kw.get("o"):
            b = self.box(u, v, w, h)
            self.d.line([(b[0] + S, b[3]), (b[2] - S, b[3])], fill=shade(c, 1.35), width=S)

    def d_panel(self, u, v, w, h):
        c = self.spec["c"]
        b = self.box(u, v, w, h)
        if b[2] - b[0] < 4 * S or b[3] - b[1] < 4 * S:
            return
        r = min(self.L(0.012), (b[2] - b[0]) / 4, (b[3] - b[1]) / 4)
        self.d.rounded_rectangle([b[0] + S, b[1] + S, b[2] + S, b[3] + S], radius=r, outline=shade(c, 1.16), width=S)
        self.d.rounded_rectangle(b, radius=r, outline=shade(c, 0.60), width=S)

    def bolt(self, u, v, r):
        c = self.spec["c"]
        self.circle(u + r * 0.25, v - r * 0.35, r * 1.15, fill=shade(c, 0.58))
        self.circle(u, v, r, fill=shade(c, 0.93), outline=shade(c, 0.52), width=S * 0.8)
        self.circle(u - r * 0.28, v + r * 0.28, r * 0.36, fill=shade(c, 1.24))

    def d_bolts(self, pts, r):
        for u, v in pts:
            self.bolt(u, v, r)

    def d_corners(self, inset, r):
        if self.W < inset * 2.5 or self.H < inset * 2.5:
            return
        for su in (-1, 1):
            for sv in (-1, 1):
                self.bolt(su * (self.W / 2 - inset), sv * (self.H / 2 - inset), r)

    def d_edgebolts(self, inset, spacing, r):
        if self.W < inset * 2.5 or self.H < inset * 2.5:
            return
        w, h = self.W - 2 * inset, self.H - 2 * inset
        nu, nv = max(1, int(round(w / spacing))), max(1, int(round(h / spacing)))
        for k in range(nu + 1):
            u = -w / 2 + w * k / nu
            self.bolt(u, h / 2, r)
            self.bolt(u, -h / 2, r)
        for k in range(1, nv):
            v = -h / 2 + h * k / nv
            self.bolt(-w / 2, v, r)
            self.bolt(w / 2, v, r)

    def d_lamp(self, u, v, r, c):
        self.circle(u, v, r * 1.45, fill=(38, 38, 36))
        self.circle(u, v, r, fill=tuple(c))
        self.circle(u - r * 0.3, v + r * 0.3, r * 0.34, fill=(255, 255, 238))

    def d_knob(self, u, v, r):
        self.circle(u + r * 0.2, v - r * 0.28, r * 1.12, fill=shade(self.spec["c"], 0.55))
        self.circle(u, v, r, fill=(34, 33, 31), outline=(14, 14, 13), width=S)
        self.circle(u, v, r * 0.62, fill=(58, 57, 54))
        self.line([(u, v), (u + r * 0.55, v + r * 0.75)], LIGHT, S * 1.2)

    def d_switch(self, u, v, s):
        self.rect(u, v, s * 0.9, s * 1.25, fill=(112, 110, 100), outline=(48, 46, 40))
        self.line([(u, v - s * 0.15), (u, v + s * 0.62)], (212, 210, 198), self.L(s * 0.3))
        self.circle(u, v + s * 0.62, s * 0.2, fill=(236, 234, 222))

    def d_dial(self, u, v, r, needle):
        self.circle(u, v, r * 1.18, fill=(150, 146, 132), outline=(40, 38, 32), width=S)
        self.circle(u, v, r, fill=(20, 21, 20))
        for k in range(11):
            a = math.radians(225 - 27 * k)
            self.line([(u + math.cos(a) * r * 0.70, v + math.sin(a) * r * 0.70),
                       (u + math.cos(a) * r * 0.94, v + math.sin(a) * r * 0.94)], LIGHT, S)
        a = math.radians(225 - 270 * needle)
        self.line([(u, v), (u + math.cos(a) * r * 0.78, v + math.sin(a) * r * 0.78)], (240, 96, 48), S * 1.5)
        self.circle(u, v, r * 0.14, fill=(190, 186, 170))

    def d_keys(self, u, v, w, h, rows, cols):
        cw, ch = w / cols, h / rows
        for i in range(rows):
            for j in range(cols):
                x = u - w / 2 + cw * (j + 0.5)
                y = v + h / 2 - ch * (i + 0.5)
                self.rect(x + cw * 0.05, y - ch * 0.07, cw * 0.68, ch * 0.66, fill=(40, 40, 37))
                self.rect(x, y, cw * 0.68, ch * 0.66, fill=(172, 168, 152), outline=(58, 56, 48))
                self.line([(x - cw * 0.14, y), (x + cw * 0.14, y)], (52, 50, 44), S)

    def d_sticker(self, u, v, w, h, head, sub, c):
        c = tuple(c)
        light = sum(c) < 330
        ink = LIGHT if light else INK
        flat_w, flat_h = self.spec.get("flat") or (self.W, self.H)
        w, h = min(w, flat_w - 0.006), min(h, flat_h - 0.006)
        self.rect(u, v, w, h, fill=c, outline=(24, 22, 18))
        self.plates.append((u, v + h * 0.22, w, h * 0.5))
        self.plates.append((u, v - h * 0.22, w, h * 0.5))
        self.text(u, v + h * 0.22, h * 0.36, head, ink)
        self.line([(u - w * 0.42, v), (u + w * 0.42, v)], ink, S)
        self.text(u, v - h * 0.23, h * 0.30, sub, ink)

    def height_for(self, s, w, h):
        f = font(100, self.fontfile)
        return min(h, w / (f.getlength(s) / 100 * 1.28))

    def d_danger(self, u, v, w, h):
        self.rect(u, v, w, h, fill=(232, 230, 218), outline=(30, 28, 24))
        self.rect(u, v + h * 0.29, w * 0.94, h * 0.34, fill=(20, 18, 16))
        x0, y0, x1, y1 = self.box(u, v + h * 0.29, w * 0.82, h * 0.27)
        self.d.ellipse([x0, y0, x1, y1], fill=(190, 34, 26), outline=(240, 238, 228), width=S)
        self.text(u, v + h * 0.29, h * 0.23, "DANGER", (250, 248, 238))
        for k, s in enumerate(("BLAST DOOR", "KEEP CLEAR")):
            self.text(u, v - h * 0.09 - k * h * 0.23, h * 0.18, s, INK)

    def d_vents(self, u, v, w, h, n):
        c = self.spec["c"]
        for k in range(n):
            y = v + h / 2 - h * (k + 0.5) / n
            self.rect(u, y, w, h / n * 0.52, fill=shade(c, 0.34))
            self.line([(u - w / 2, y - h / n * 0.34), (u + w / 2, y - h / n * 0.34)], shade(c, 1.2), S)

    def d_slots(self, u, v, w, h, n):
        c = self.spec["c"]
        w, h = min(w, self.W * 0.84), min(h, self.H * 0.7)
        step = w / n
        for k in range(n):
            x = u - w / 2 + step * (k + 0.5)
            b = self.box(x, v, step * 0.46, h)
            r = (b[2] - b[0]) / 2
            self.d.rounded_rectangle([b[0] + S, b[1] + S * 2, b[2] + S, b[3] + S * 2], radius=r, fill=shade(c, 1.2))
            self.d.rounded_rectangle(b, radius=r, fill=shade(c, 0.24), outline=shade(c, 0.55), width=S)

    def d_mesh(self, u, v, w, h, pitch):
        c = self.spec["c"]
        self.rect(u, v, self.W, self.H, fill=shade(c, 0.27))
        span = self.W + self.H
        k = -span / 2
        while k <= span / 2:
            for sg in (1, -1):
                a = (k - self.H / 2 * sg, -self.H / 2)
                b = (k + self.H / 2 * sg, self.H / 2)
                self.line([(a[0], a[1] - 0.004), (b[0], b[1] - 0.004)], shade(c, 0.55), self.L(0.007))
                self.line([a, b], c, self.L(0.0065))
            k += pitch
        self.rect(u, v, self.W, self.H, outline=shade(c, 1.05), width=self.L(0.015))

    def d_stripes(self, u, v, w, h, c1, c2):
        b = [int(t) for t in self.box(u, v, w, h)]
        if b[2] - b[0] < 2 or b[3] - b[1] < 2:
            return
        tile = Image.new("RGB", (b[2] - b[0], b[3] - b[1]), tuple(c1))
        d = ImageDraw.Draw(tile)
        th = tile.size[1]
        step = max(int(th * 1.15), 4 * S)
        for x in range(-th, tile.size[0] + th, step):
            d.polygon([(x, th), (x + step // 2, th), (x + step // 2 + th, 0), (x + th, 0)], fill=tuple(c2))
        self.img.paste(tile, (b[0], b[1]))
        self.d.rectangle(b, outline=(30, 28, 24), width=S)

    def d_arrow(self, u, v, length, h, c):
        a = [(u - length / 2, v + h * 0.2), (u + length * 0.12, v + h * 0.2), (u + length * 0.12, v + h / 2),
             (u + length / 2, v), (u + length * 0.12, v - h / 2), (u + length * 0.12, v - h * 0.2), (u - length / 2, v - h * 0.2)]
        self.d.polygon([(self.X(x), self.Y(y)) for x, y in a], fill=tuple(c))

    def d_glass(self, u, v, w, h):
        b = [int(t) for t in self.box(u, v, w, h)]
        gw, gh = max(2, b[2] - b[0]), max(2, b[3] - b[1])
        glass = base(max(2, gw // S), max(2, gh // S), (52, 104, 122), "glass", self.rng).resize((gw, gh), Image.BILINEAR)
        self.img.paste(glass, (b[0], b[1]))
        self.d.rectangle(b, outline=(10, 14, 16), width=S)
        self.line([(u - w * 0.42, v + h * 0.3), (u + w * 0.1, v + h * 0.3)], (200, 232, 236), S)

    def d_glint(self):
        r = min(self.W, self.H) / 2
        self.circle(0, 0, r * 0.62, fill=shade(self.spec["c"], 0.6))
        self.circle(-r * 0.32, r * 0.34, r * 0.22, fill=(212, 236, 240))
        self.circle(r * 0.3, -r * 0.3, r * 0.1, fill=(120, 190, 196))

    def d_ribs(self, count, axis="v"):
        c = self.spec["c"]
        for k in range(1, count):
            if axis == "u":
                u = -self.W / 2 + self.W * k / count
                a, b, o = (u, -self.H * 0.44), (u, self.H * 0.44), (0.006, 0)
            else:
                v = -self.H / 2 + self.H * k / count
                a, b, o = (-self.W * 0.44, v), (self.W * 0.44, v), (0, -0.006)
            self.line([a, b], shade(c, 0.45), S * 2)
            self.line([(a[0] + o[0], a[1] + o[1]), (b[0] + o[0], b[1] + o[1])], shade(c, 1.55), S)

    def d_scuff(self, count):
        c = self.spec["c"]
        for _ in range(count):
            u = (self.rng.random() - 0.5) * self.W * 0.92
            v = (self.rng.random() - 0.5) * self.H * 0.92
            a = self.rng.random() * math.pi
            ln = 0.008 + self.rng.random() * 0.05
            k = 0.74 if self.rng.random() < 0.68 else 1.22
            self.line([(u, v), (u + math.cos(a) * ln, v + math.sin(a) * ln)], shade(c, k), S)

    def d_ring(self, u, v, r, width, c):
        self.circle(u, v, r, outline=tuple(c), width=self.L(width))
        self.circle(u, v, r + width * 0.55, outline=shade(self.spec["c"], 1.18), width=S)

    def d_radial(self, u, v, r, n):
        c = self.spec["c"]
        for k in range(n):
            a = 2 * math.pi * (k + 0.5) / n
            p = [(u, v), (u + math.cos(a) * r, v + math.sin(a) * r)]
            self.line(p, shade(c, 0.66), S)
            self.line([(x + 0.005, y - 0.005) for x, y in p], shade(c, 1.12), S)

    def d_tread(self, u, v, w, h):
        c = self.spec["c"]
        self.rect(u, v, w, h, fill=shade(c, 1.05), outline=shade(c, 0.6))
        pitch = 0.05
        for i in range(int(h / pitch)):
            for j in range(int(w / pitch)):
                x = u - w / 2 + pitch * (j + 0.5)
                y = v - h / 2 + pitch * (i + 0.5)
                s = 1 if (i + j) % 2 else -1
                d = (pitch * 0.28, pitch * 0.17 * s)
                self.line([(x - d[0], y - d[1] - 0.004), (x + d[0], y + d[1] - 0.004)], shade(c, 0.56), S * 1.6)
                self.line([(x - d[0], y - d[1]), (x + d[0], y + d[1])], shade(c, 1.45), S * 1.3)

    def d_teeth(self, pitch):
        c = self.spec["c"]
        n = int(self.W / pitch)
        for k in range(n):
            u = -self.W / 2 + pitch * (k + 0.5)
            self.rect(u, -self.H * 0.14, pitch * 0.62, self.H * 0.5, fill=shade(c, 1.8), outline=shade(c, 0.4))
        self.line([(-self.W / 2, self.H * 0.28), (self.W / 2, self.H * 0.28)], shade(c, 2.4), S * 2)

    def d_bands(self, pitch):
        c = self.spec["c"]
        tube = self.spec.get("tube")
        length = self.W if tube else self.H
        t = -length / 2 + pitch / 2
        while t < length / 2:
            for off, k in ((0, 0.52), (0.0045, 1.6 if sum(c) < 150 else 1.22)):
                p = [(t + off, -self.H / 2), (t + off, self.H / 2)] if tube else [(-self.W / 2, t - off), (self.W / 2, t - off)]
                self.line(p, shade(c, k), S * 1.2)
            t += pitch

    def d_cross(self, u, v, w, h):
        c = self.spec["c"]
        if self.spec["s"] == "canvas":
            self.rect(u, v, w, h * 0.34, fill=(176, 40, 32))
            self.rect(u, v, w * 0.34, h, fill=(176, 40, 32))
            return
        for sg in (1, -1):
            p = [(u - w / 2, v - h / 2 * sg), (u + w / 2, v + h / 2 * sg)]
            self.line([(x, y - 0.006) for x, y in p], shade(c, 0.55), self.L(0.012))
            self.line(p, shade(c, 1.22), self.L(0.009))

    def d_shell(self, u, v, r, kind, band):
        c = self.spec["c"]
        self.circle(u, v, r, fill=shade(c, 0.70))
        self.circle(u, v, r * 0.91, fill=shade(c, 1.10), outline=shade(c, 0.45), width=S)
        self.circle(u, v + r * 0.2, r * 0.27, fill=(186, 158, 96), outline=(70, 56, 30), width=S)
        self.circle(u, v + r * 0.2, r * 0.10, fill=(120, 160, 112))
        self.rect(u, v + r * 0.66, r * 0.62, r * 0.17, fill=tuple(band))
        self.text(u, v - r * 0.40, r * 0.36, kind, INK)

    def d_bore(self, r):
        for k, col in ((1.0, (74, 74, 70)), (0.82, (40, 40, 38)), (0.62, (22, 22, 21)), (0.36, (10, 10, 10))):
            self.circle(0, 0, r * k, fill=col)
        self.circle(0, 0, r * 0.9, outline=(126, 124, 112), width=S)

    def d_belt(self, u, v, w, h):
        w, h = min(w, self.W * 0.86), min(h, self.H * 0.78)
        n = max(3, int(w / 0.022))
        for k in range(n):
            x = u - w / 2 + w * (k + 0.5) / n
            self.rect(x, v - h * 0.1, w / n * 0.72, h * 0.72, fill=(190, 150, 72), outline=(70, 52, 24))
            self.rect(x, v + h * 0.38, w / n * 0.5, h * 0.24, fill=(172, 102, 60), outline=(70, 40, 24))
            self.line([(x - w / n * 0.16, v - h * 0.4), (x - w / n * 0.16, v + h * 0.2)], (240, 212, 138), S)
        self.rect(u, v - h * 0.2, w, h * 0.14, fill=(50, 50, 46))

    def render(self):
        for decal in self.spec["d"]:
            name, args = decal[0], decal[1:]
            getattr(self, "d_" + name)(*args)
        return self.img.resize((self.w, self.h), Image.LANCZOS)


def local_polys(isl):
    x, y, w, h = isl["rect"]
    out = []
    for poly in isl["polys"]:
        p = np.array(poly, float)
        if isl["turned"]:
            out.append(np.column_stack([p[:, 1] - y, h - (p[:, 0] - x)]))
        else:
            out.append(p - (x, y))
    return out


def inside_any(pts, polys):
    hit = np.zeros(len(pts), bool)
    for p in polys:
        e = np.roll(p, -1, axis=0) - p
        cross = e[None, :, 0] * (pts[:, None, 1] - p[None, :, 1]) - e[None, :, 1] * (pts[:, None, 0] - p[None, :, 0])
        long = np.hypot(e[:, 0], e[:, 1])[None, :]
        cross = cross / np.maximum(long, 1e-9)
        hit |= (cross >= -0.05).all(axis=1) | (cross <= 0.05).all(axis=1)
    return hit


def outline_segments(isl):
    """Edges with the island on one side only (internal joins and cylinder seams skipped)."""
    polys = local_polys(isl)
    spec = isl["paint"]
    if spec.get("tube"):
        return np.zeros((0, 4))
    segments, probes = [], []
    for p in polys:
        for i in range(len(p)):
            a, b = p[i], p[(i + 1) % len(p)]
            d = b - a
            long = np.hypot(*d)
            if long < 0.3:
                continue
            if spec.get("seam") and "axial" in spec:
                flat = abs(d[1]) < 0.05 if spec["axial"] else abs(d[0]) < 0.05
                if flat:
                    continue
            nrm = np.array([-d[1], d[0]]) / long
            segments.append((a[0], a[1], b[0], b[1]))
            for t in (0.2, 0.5, 0.8):
                m = a + d * t
                probes.append(m + nrm * 0.8)
                probes.append(m - nrm * 0.8)
    if not segments:
        return np.zeros((0, 4))
    flags = inside_any(np.array(probes), polys).reshape(len(segments), 3, 2)
    internal = flags.all(axis=2).sum(axis=1) >= 2
    return np.array(segments)[~internal]


def edge_shade(img, isl):
    seg = outline_segments(isl)
    if not len(seg):
        return img
    w, h = img.size
    arr = np.asarray(img, np.float32).copy()
    yy, xx = np.mgrid[0:h, 0:w]
    pts = np.stack([xx.ravel() + 0.5, yy.ravel() + 0.5], axis=1)
    best = np.full(len(pts), 1e9)
    for x0, y0, x1, y1 in seg:
        a = np.array((x0, y0))
        d = np.array((x1 - x0, y1 - y0))
        t = np.clip((pts - a) @ d / (d @ d), 0, 1)
        q = pts - a - t[:, None] * d
        best = np.minimum(best, np.hypot(q[:, 0], q[:, 1]))
    dist = best.reshape(h, w)
    square = np.array([min(abs(x1 - x0), abs(y1 - y0)) < 0.08 * max(abs(x1 - x0), abs(y1 - y0)) for x0, y0, x1, y1 in seg])
    hard = np.full(len(pts), 1e9)
    for x0, y0, x1, y1 in seg[square]:
        a = np.array((x0, y0))
        d = np.array((x1 - x0, y1 - y0))
        t = np.clip((pts - a) @ d / (d @ d), 0, 1)
        q = pts - a - t[:, None] * d
        hard = np.minimum(hard, np.hypot(q[:, 0], q[:, 1]))
    hard = hard.reshape(h, w)
    line, soft, width = EDGES.get(isl["paint"]["s"], EDGES["paint"])
    thin = min(w, h) - 2 * 3
    if thin < 14:
        k = max(0.25, thin / 14)
        line, soft, width = line * k, soft * k, max(1.5, width * k)
    factor = 1 - soft * np.clip(1 - dist / width, 0, 1) ** 1.4
    factor = np.where(hard < 1.1, factor * (1 - line), factor)
    arr *= factor[..., None]
    # outlines keep the warm cast of the hull's panel lines
    warm = np.clip(1 - hard / 2.0, 0, 1)[..., None] * line
    arr = arr * (1 - warm * 0.22) + np.array((78, 66, 46), np.float32) * warm * 0.22
    return Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8), "RGB")


def paint_atlas(work, fontfile):
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    size, pad = layout["size"], layout["pad"]
    atlas = Image.new("RGB", (size, size), (90, 88, 80))
    lint = []
    for k, isl in enumerate(layout["islands"]):
        seed = zlib.crc32(json.dumps([isl["paint"], isl["bounds"]], sort_keys=True).encode())
        canvas = Canvas(isl, pad, fontfile, seed)
        img = canvas.render()
        lint += ["%s: %s" % (isl["paint"]["d"][0][0] if isl["paint"]["d"] else "-", line) for line in canvas.lint]
        if isl["paint"]["s"] != "flat":
            if not (isl["paint"].get("tube") or isl["paint"].get("noedge")):
                img = edge_shade(img, isl)
            if isl["shared"]:
                img = img.point(lambda v: int(v * 0.9))
        if isl["turned"]:
            img = img.transpose(Image.ROTATE_270)
        atlas.paste(img, (isl["rect"][0], isl["rect"][1]))
    with open(os.path.join(work, "lint.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(sorted(set(lint))) + "\n")
    print("stencil warnings:", len(set(lint)))
    arr = np.asarray(atlas, np.float32)
    ao = np.asarray(Image.open(os.path.join(work, "ao.png")).convert("L"), np.float32) / 255
    # a light blur takes the sampling noise out of the bake
    soft = ao.copy()
    for _ in range(2):
        for axis in (0, 1):
            soft = (np.roll(soft, 1, axis) + soft * 2 + np.roll(soft, -1, axis)) / 4
    factor = AO_FLOOR + (1 - AO_FLOOR) * np.clip(soft * 1.08, 0, 1)
    out = np.clip(arr * factor[..., None], 0, 255)
    # steps of 3 levels: invisible, and the file shrinks
    return Image.fromarray((np.round(out / 3) * 3).clip(0, 255).astype(np.uint8), "RGB")


# ------------------------------------------------------------------ model

def repack(doc, blob):
    """Accessors and buffer views no mesh / animation uses dropped; one buffer."""
    used = set()
    for mesh in doc["meshes"]:
        for prim in mesh["primitives"]:
            used.update(prim["attributes"].values())
            if "indices" in prim:
                used.add(prim["indices"])
    for anim in doc.get("animations", []):
        for sampler in anim["samplers"]:
            used.update((sampler["input"], sampler["output"]))
    order = sorted(used)
    remap = {old: new for new, old in enumerate(order)}
    doc["accessors"] = [doc["accessors"][i] for i in order]
    views = sorted({a["bufferView"] for a in doc["accessors"]} | {i["bufferView"] for i in doc.get("images", []) if "bufferView" in i})
    vmap, out = {}, bytearray()
    for old in views:
        view = doc["bufferViews"][old]
        while len(out) % 4:
            out.append(0)
        start = view.get("byteOffset", 0)
        payload = blob[start:start + view["byteLength"]]
        view["byteOffset"] = len(out)
        out.extend(payload)
        vmap[old] = len(vmap)
    doc["bufferViews"] = [doc["bufferViews"][i] for i in views]
    for a in doc["accessors"]:
        a["bufferView"] = vmap[a["bufferView"]]
    for image in doc.get("images", []):
        if "bufferView" in image:
            image["bufferView"] = vmap[image["bufferView"]]
    for mesh in doc["meshes"]:
        for prim in mesh["primitives"]:
            prim["attributes"] = {k: remap[v] for k, v in prim["attributes"].items()}
            if "indices" in prim:
                prim["indices"] = remap[prim["indices"]]
    for anim in doc.get("animations", []):
        for sampler in anim["samplers"]:
            sampler["input"], sampler["output"] = remap[sampler["input"]], remap[sampler["output"]]
    return bytes(out)


def splice(work, out_path):
    doc, blob = glb.read(os.path.join(work, "source.glb"))
    blob = bytearray(blob)
    data = np.load(os.path.join(work, "mesh.npz"))
    worlds = {}

    def walk(i, parent):
        node = doc["nodes"][i]
        t = np.eye(4)
        x, y, z, w = node.get("rotation", (0, 0, 0, 1))
        r = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                      [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                      [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])
        t[:3, :3] = r @ np.diag(node.get("scale", (1, 1, 1)))
        t[:3, 3] = node.get("translation", (0, 0, 0))
        m = parent @ t
        worlds[node["name"]] = (i, m)
        for c in node.get("children", []):
            walk(c, m)

    for root in doc["scenes"][doc.get("scene", 0)]["nodes"]:
        walk(root, np.eye(4))
    material = next(k for k, m in enumerate(doc["materials"]) if m["name"] == "interior_decor")
    # sampled nearest, as the game draws it and as the rest of the tank is set
    texture = doc["materials"][material]["pbrMetallicRoughness"]["baseColorTexture"]["index"]
    doc["samplers"][doc["textures"][texture]["sampler"]] = {"magFilter": 9728, "minFilter": 9984}

    def add(array, ctype, kind, target, bounds=False):
        while len(blob) % 4:
            blob.append(0)
        raw = array.tobytes()
        doc["bufferViews"].append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(raw), "target": target})
        blob.extend(raw)
        acc = {"bufferView": len(doc["bufferViews"]) - 1, "componentType": ctype, "count": len(array), "type": kind}
        if bounds:
            acc["min"] = [float(v) for v in array.min(axis=0)]
            acc["max"] = [float(v) for v in array.max(axis=0)]
        doc["accessors"].append(acc)
        return len(doc["accessors"]) - 1

    names = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    for name in names:
        i, m = worlds[name]
        inv = np.linalg.inv(m)
        pos = (data[name + "|p"] @ inv[:3, :3].T + inv[:3, 3]).astype("<f4")
        nrm = data[name + "|n"] @ m[:3, :3]
        nrm = (nrm / np.linalg.norm(nrm, axis=1, keepdims=True)).astype("<f4")
        uv = data[name + "|t"].astype("<f4")
        idx = data[name + "|i"]
        wide = len(pos) > 65535
        prim = {"attributes": {"POSITION": add(pos, 5126, "VEC3", 34962, True), "NORMAL": add(nrm, 5126, "VEC3", 34962),
                               "TEXCOORD_0": add(uv, 5126, "VEC2", 34962)},
                "indices": add(idx.astype("<u4" if wide else "<u2").reshape(-1), 5125 if wide else 5123, "SCALAR", 34963),
                "material": material}
        doc["meshes"][doc["nodes"][i]["mesh"]]["primitives"] = [prim]
        print("  %-24s %6d tris %6d verts" % (name, len(idx) // 3, len(pos)))
    glb.write(out_path, doc, repack(doc, bytes(blob)))
    print("wrote", out_path, os.path.getsize(out_path), "bytes")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    atlas = paint_atlas(args.work, args.font)
    atlas.save(ATLAS, optimize=True)
    print("wrote", ATLAS)
    splice(args.work, MODEL)
    subprocess.run([sys.executable, os.path.join(ROOT, "tools", "damage_textures.py"), os.path.relpath(ATLAS, ROOT).replace(os.sep, "/")],
                   cwd=ROOT, check=True)


if __name__ == "__main__":
    main()

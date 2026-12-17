#!/usr/bin/env python3
"""Paint the Land Cruiser 79's cab from interior_lc79.py's layout + AO bake onto the truck's sheet, splice the meshes into the
pack model under its new name, mend the block model round them.

    python3 tools/internal/interior_lc79_paint.py <work dir> [--font file.ttf] [--out dir]

--out writes the model and sheets into that directory instead of the pack. The dials are painted here at rest; lc79_dash.py's
layout is drawn over them in the game.
The exterior's cells are packed anew at their own resolution in the sheet's top rows, each with a margin, the cab goes below
them; the paint mask moves with them and covers the cab's painted steel too.
Mended: belt strips that ran past the doors' edge (the pillar keeps its piece now), flat
windscreen glass in a pointed frame, glass that kept the truck from taking any camouflage, a paint
mask that covered lamps and tyres, 500 sliver panes, crumpled window frames, doubled faces (one block
in the sheet's bright green colour key), faces of different colours in one plane.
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
import interior_hilux_paint as H  # noqa: E402
import interior_kamaz_paint as Z  # noqa: E402
import interior_m1a2_paint as P  # noqa: E402
import lc79_dash as D  # noqa: E402

glb = P.glb
S = P.S
shade = P.shade
NAME = "toyota_land_cruiser_79"
FILES = ("models/ground/%s/%s.glb" % (NAME, NAME), "textures/ground/%s/%s.png" % (NAME, NAME))
OUTER = "toyota_1968_hilux"                # the source's name of the truck's material and root node
TOP = 224                  # as in interior_lc79.py; its last 16 rows hold the panes' patch
PANE = (111, 149, 149, 89)  # see-through, as the source's flat glass colour
MASKED = (197, 182, 146)   # the colour the base is painted in: BODY of interior_lc79.py
LIGHT = (222, 220, 208)
GOLD = (206, 170, 88)


class Canvas(H.Canvas):
    # ---- trim

    def d_treadplate(self):
        c = self.spec["c"]
        n = int(self.H / 0.030)
        for k in range(n):
            v = -self.H / 2 + self.H * (k + 0.5) / n
            self.line([(-self.W * 0.34, v - 0.005), (self.W * 0.34, v + 0.005)], shade(c, 1.2 if k % 2 else 0.74), S)

    def d_bezel(self, r):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.90, self.H * 0.90, outline=shade(c, 0.72), width=S * 1.2)
        self.circle(0, 0, r * 1.10, fill=shade(c, 0.62))

    def d_roundvent(self, r):
        """Round outlet: a hub, four spokes and a ring."""
        self.circle(0, 0, r, fill=(12, 12, 13), outline=(62, 62, 62), width=S * 1.2)
        for k in range(12):
            a = math.pi * k / 6
            self.line([(math.cos(a) * r * 0.28, math.sin(a) * r * 0.28), (math.cos(a + 0.35) * r * 0.90, math.sin(a + 0.35) * r * 0.90)], (54, 54, 55), S * 1.2)
        self.ellipse(0, 0, r * 0.62, r * 0.62, (70, 70, 70), S)
        self.circle(0, 0, r * 0.22, fill=(112, 110, 106), outline=(36, 36, 36), width=S)

    def d_lid(self):
        """Glove box: lid in its gap, a pressed line."""
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.975, self.H * 0.90, outline=shade(c, 0.52), width=S * 1.4)
        self.rect(0, -self.H * 0.02, self.W * 0.93, self.H * 0.70, outline=shade(c, 0.86), width=S)

    def d_cover(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.95, self.H * 0.90, outline=shade(c, 0.66), width=S * 1.2)
        for s in (-1, 1):
            self.circle(s * self.W * 0.42, -self.H * 0.34, 0.005, fill=shade(c, 0.45))

    def d_drawer(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.95, self.H * 0.80, outline=shade(c, 0.52), width=S * 1.2)
        self.line([(-self.W * 0.16, self.H * 0.18), (self.W * 0.16, self.H * 0.18)], shade(c, 0.50), S * 2)

    def d_lighter(self):
        self.circle(self.W * 0.20, 0, self.H * 0.34, fill=(150, 150, 150), outline=(70, 70, 70), width=S)
        self.circle(self.W * 0.20, 0, self.H * 0.22, fill=(24, 24, 24))
        self.rect(-self.W * 0.20, 0, self.W * 0.34, self.H * 0.50, fill=(24, 24, 24), outline=(64, 64, 64))

    def d_shelf(self, w, h):
        """Open tray: dark inside, lit along its floor."""
        c = self.spec["c"]
        self.rect(0, 0, w * 0.97, h * 0.88, fill=shade(c, 0.62), outline=shade(c, 0.45), width=S * 1.4)
        self.rect(0, -h * 0.32, w * 0.94, h * 0.20, fill=shade(c, 0.95))

    def d_slots_panel(self, w, h):
        """Moulded louvres over the footwell's outlet."""
        c = self.spec["c"]
        self.rect(0, 0, w * 0.95, h * 0.88, outline=shade(c, 0.70), width=S * 1.2)
        for k in range(5):
            v = h * 0.28 - h * 0.14 * k
            self.line([(-w * 0.36, v), (w * 0.36, v)], (46, 38, 34), S * 2.6)
            self.line([(-w * 0.36, v - 0.006), (w * 0.36, v - 0.006)], shade(c, 1.18), S * 0.9)

    def d_dot(self):
        self.circle(0, 0, self.W * 0.30, fill=(60, 60, 60))
        self.line([(0, 0), (0, self.H * 0.40)], LIGHT, S * 1.3)

    def d_pointer(self):
        self.circle(0, 0, self.W * 0.34, fill=(52, 52, 52))
        self.line([(0, 0), (self.W * 0.20, self.H * 0.34)], LIGHT, S * 1.6)

    def d_cassette(self, w, h):
        """Radio of the time: tuner glass over the tape slot, station keys under it."""
        self.rect(0, 0, w * 0.97, h * 0.90, outline=(70, 70, 70), width=S)
        lw, lh, _ = D.FIELDS["radio"]
        self.rect(-0.010, 0.018, lw + 0.008, lh + 0.008, fill=(18, 30, 20), outline=(88, 88, 88))
        self.rect(0, -0.008, w * 0.56, 0.0125, fill=(8, 8, 8), outline=(84, 84, 84))
        for k in range(6):
            u = -w * 0.26 + w * 0.104 * k
            self.rect(u, -0.0285, w * 0.088, 0.0155, fill=(58, 58, 59), outline=(18, 18, 18))
            self.text(u, -0.0285, 0.011, str(k + 1), LIGHT)
        for s, t in ((-1, "VOL"), (1, "TUNE")):
            self.text(s * w * 0.41, -0.029, 0.0095, t, LIGHT)
        self.text(w * 0.255, 0.018, 0.0095, "FM/AM", LIGHT)

    def d_rocker_row(self, w, h):
        names = ("HAZARD", "DEFOG", "", "4WD", "FOG")
        for k, t in enumerate(names):
            u = (k - 2) * w * 0.194
            self.rect(u, 0, w * 0.176, h * 0.80, fill=(44, 44, 45), outline=(16, 16, 16))
            if t == "HAZARD":
                r = h * 0.20
                self.line([(u - r, -r * 0.6), (u + r, -r * 0.6), (u, r), (u - r, -r * 0.6)], (216, 60, 44), S * 1.6)
            elif t:
                self.text(u, h * 0.10, 0.0125, t, LIGHT)
                self.rect(u, -h * 0.22, w * 0.070, h * 0.10, fill=(150, 98, 36))

    def d_heater(self, w, h):
        """Two sliders and the fan's knob: air outlet, then cold to hot."""
        self.rect(0, 0, w * 0.97, h * 0.90, outline=(66, 66, 66), width=S)
        u0, u1 = -w * 0.36, w * 0.16
        for v, warm in ((0.0145, False), (-0.0215, True)):
            self.rect((u0 + u1) / 2, v, u1 - u0, 0.008, fill=(10, 10, 10), outline=(78, 78, 78))
            if warm:
                for k in range(16):
                    a, b = u0 + (u1 - u0) * k / 16, u0 + (u1 - u0) * (k + 0.8) / 16
                    t = k / 15
                    self.line([(a, v - 0.0105), (b, v - 0.0105)], (int(60 + 160 * t), 80, int(200 - 160 * t)), S * 2)
        for k, t in enumerate(("FACE", "FOOT", "DEF")):
            self.text(u0 + (u1 - u0) * (0.12 + 0.38 * k), 0.0315, 0.0115, t, LIGHT)
        self.text(u0 - 0.026, -0.0215, 0.0115, "COLD", (120, 160, 226))
        self.text(u1 + 0.024, -0.0215, 0.0115, "HOT", (230, 96, 70))
        for k, t in enumerate(("0", "1", "2", "3", "4")):
            a = math.radians(-120 + 60 * k)
            self.text(w * 0.365 + math.sin(a) * 0.036, math.cos(a) * 0.036, 0.0110, t, LIGHT)

    def d_driver_switches(self, w, h):
        self.rect(0, 0, w * 0.97, h * 0.88, outline=(66, 66, 66), width=S)
        self.circle(-w * 0.34, 0, h * 0.27, fill=(52, 52, 53), outline=(18, 18, 18), width=S)
        self.line([(-w * 0.34, 0), (-w * 0.34, h * 0.24)], LIGHT, S * 1.4)
        for u, t in ((-0.02, "DIFF LOCK"), (0.30, "PWR HEAT")):
            self.rect(u * w, 0, w * 0.29, h * 0.62, fill=(44, 44, 45), outline=(16, 16, 16))
            self.text(u * w, h * 0.06, 0.0088, t, LIGHT)
            self.rect(u * w, -h * 0.17, w * 0.08, h * 0.08, fill=(150, 98, 36))

    def d_pbrake(self):
        self.ellipse(0, 0, self.W * 0.30, self.H * 0.30, shade(self.spec["c"], 0.55), S * 1.3)
        self.text(0, 0, self.H * 0.30, "P", (52, 42, 36))

    def d_lcword(self):
        c = self.spec["c"]
        self.line([(-self.W * 0.34, self.H * 0.36), (self.W * 0.34, self.H * 0.36)], shade(c, 0.80), S)
        self.text(0, self.H * 0.10, 0.0160, "LAND CRUISER", GOLD)
        self.line([(-self.W * 0.18, -self.H * 0.16), (self.W * 0.18, -self.H * 0.16)], shade(c, 0.72), S)

    def d_shift(self):
        """Gate of the five speed box on the knob."""
        w = self.W * 0.28
        for k in (-1, 0, 1):
            self.line([(k * w * 0.72, self.H * 0.20), (k * w * 0.72, -self.H * 0.20)], LIGHT, S * 1.2)
        self.line([(-w * 0.72, 0), (w * 0.72, 0)], LIGHT, S * 1.2)

    # ---- cloth and cards

    def d_cloth(self, w, d, panels):
        """Ribbed cloth: a band of narrow ribs before each sitter, plain cloth between, a cross seam."""
        c = self.spec["c"]
        for p in range(panels):
            mid = (p - (panels - 1) / 2) * w / panels
            half = w / panels * 0.41
            n = int(2 * half / 0.026)
            for k in range(n + 1):
                u = mid - half + 2 * half * k / n
                self.line([(u, -d * 0.48), (u, d * 0.48)], shade(c, 0.80 if k % 2 else 0.88), S * 1.6)
                self.line([(u + 0.007, -d * 0.48), (u + 0.007, d * 0.48)], shade(c, 1.10), S)
            for s in (-1, 1):
                self.line([(mid + s * half * 1.06, -d * 0.48), (mid + s * half * 1.06, d * 0.48)], shade(c, 0.58), S * 1.3)
        if panels > 1:
            self.line([(0, -d * 0.48), (0, d * 0.48)], shade(c, 0.44), S * 1.8)
        # worn and dusty where people sit
        for _ in range(int(26 * w)):
            u, v = (self.rng.random(2) - 0.5) * (w, d)
            self.line([(u, v), (u + 0.03 * (self.rng.random() - 0.5), v + 0.02)], shade(c, 0.86), S)

    def d_doorcard(self, w, h, side):
        """Moulded card: a panel for the handles, two ribs under it."""
        c = self.spec["c"]
        dark, lit = shade(c, 0.62), shade(c, 1.14)
        for _ in range(int(w * h * 2400)):
            u, v = (self.rng.random(2) - 0.5) * (w, h)
            self.line([(u, v), (u + 0.004, v + 0.002)], shade(c, 1.06 if self.rng.random() < 0.5 else 0.94), S * 0.8)
        self.rect(0, h * 0.17, w * 0.93, h * 0.50, outline=dark, width=S * 1.6)
        self.rect(0.002, h * 0.17 - 0.003, w * 0.93, h * 0.50, outline=lit, width=S * 0.7)
        for v in (-h * 0.16, -h * 0.25):
            self.line([(-w * 0.47, v), (w * 0.47, v)], dark, S * 1.8)
            self.line([(-w * 0.47, v - 0.006), (w * 0.47, v - 0.006)], lit, S * 0.9)
        # scuffed by boots near the sill
        for _ in range(18):
            u, v = (self.rng.random() - 0.5) * w * 0.9, -h * (0.30 + 0.17 * self.rng.random())
            self.line([(u, v), (u + 0.05 * (self.rng.random() - 0.3), v + 0.008)], shade(c, 0.80), S)

    def d_pocketface(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.95, self.H * 0.82, outline=shade(c, 0.66), width=S * 1.2)
        self.line([(-self.W * 0.47, self.H * 0.34), (self.W * 0.47, self.H * 0.34)], shade(c, 0.58), S * 1.4)

    def d_tape(self, c):
        self.rect(0, 0, self.W * 0.86, self.H * 0.74, fill=tuple(c), outline=(30, 30, 30))
        self.rect(0, 0, self.W * 0.40, self.H * 0.26, fill=(24, 24, 24))

    # ---- instruments

    def scale_marks(self, scale, cu, cv, r, ink, quiet, red, label, size):
        pos = lambda a, q: (cu + math.sin(math.radians(a)) * r * q, cv + math.cos(math.radians(a)) * r * q)
        band = scale[5] if len(scale) > 5 else None
        for a, major in D.ticks(scale):
            hot = band and scale[0][0] < scale[0][1] and a >= D.angle(scale, band[0]) - 0.1
            self.line([pos(a, 1.0), pos(a, 0.84 if major else 0.90)], red if hot else (ink if major else quiet), S * (1.2 if major else 0.7))
        f = P.font(max(6, int(self.L(size))), self.fontfile)
        for value, t in scale[4].items():
            u, v = pos(D.angle(scale, value), label)
            self.d.text((self.X(u), self.Y(v)), t, font=f, fill=ink, anchor="mm")

    def d_cluster(self, w, h):
        """The cluster at rest, off the shared table; the live layout covers it wherever the panel is near enough to read."""
        ink, quiet, red = (160, 160, 154), (104, 104, 98), (136, 42, 34)
        at = lambda x, y: (x * D.UNIT - w / 2, h / 2 - y * D.UNIT)
        for kind, scale in D.SCALE.items():
            (x, y), R = D.CENTRE[kind]
            u, v = at(x, y)
            r = R * D.UNIT
            big = kind in ("speed", "rpm")
            if big:
                self.circle(u, v, r + 0.003, fill=(17, 17, 18), outline=(40, 40, 41), width=S)
            self.scale_marks(scale, u, v, r, ink, quiet, red, 0.70 if big else 0.66, {"speed": 0.0098, "rpm": 0.0145}.get(kind, 0.0095))
            t, (dx, dy), size = D.UNITS[kind]
            f = P.font(max(6, int(self.L(0.0145 * size))), self.fontfile)
            self.d.text((self.X(u + dx * D.UNIT), self.Y(v - dy * D.UNIT)), t, font=f, fill=quiet, anchor="mm")
            a = math.radians(D.angle(scale, D.REST[kind]))
            self.line([(u, v), (u + math.sin(a) * r * 0.88, v + math.cos(a) * r * 0.88)], (146, 46, 34), S * 1.8)
            self.circle(u, v, (5.2 if big else 3.6) * D.UNIT, fill=(30, 30, 31))
        for k, (label, _, _) in enumerate(D.LAMPS):
            u, v = at(D.lamp_x(k), D.LAMP_Y)
            self.rect(u, v, D.LAMP[0] * D.UNIT, D.LAMP[1] * D.UNIT, fill=(23, 23, 24))

    def d_podface(self, r, kind):
        ink, quiet = (160, 160, 154), (104, 104, 98)
        self.circle(0, 0, r * 1.03, fill=(15, 15, 16), outline=(60, 60, 62), width=S)
        if kind == "alt":
            self.scale_marks(D.ALT, 0, 0, r * 0.90, ink, quiet, ink, 0.66, 0.0095)
            a = math.radians(D.angle(D.ALT, 64))
            self.line([(0, 0), (math.sin(a) * r * 0.78, math.cos(a) * r * 0.78)], ink, S * 1.6)
            self.circle(0, 0, r * 0.11, fill=(30, 30, 31))
            return
        for a in D.TILT:
            for sg in (-90, 90):
                t = math.radians(sg + a)
                self.line([(math.sin(t) * r * 0.90, math.cos(t) * r * 0.90), (math.sin(t) * r * 0.78, math.cos(t) * r * 0.78)], ink if a % 20 == 0 else quiet, S)
        for pts, dy in ((D.REAR, 7.5), (D.SIDE, -8.5)):
            self.poly([(x * D.UNIT, (dy - y) * D.UNIT) for x, y in pts], (150, 150, 144))


def sheet(work, fontfile):
    """The cab's part of the truck's sheet and of its paint mask, side by side as eight channels; the rows above TOP are the
    exterior's, see interior_hilux_paint.repack()."""
    P.Canvas = Canvas
    cab = np.asarray(P.paint_atlas(work, fontfile).convert("RGBA")).copy()
    mask = np.zeros_like(cab)
    with open(os.path.join(work, "layout.json")) as f:
        islands = json.load(f)["islands"]
    steel = 0
    for isl in islands:
        if isl["paint"].get("body"):
            x, y, w, h = isl["rect"]
            if isl["turned"]:
                w, h = h, w
            mask[y:y + h, x:x + w] = (*MASKED, 255)
            steel += 1
    print("  %d patches of painted steel in the cab take the paint variants" % steel)
    out = np.concatenate([cab, mask], axis=2)
    out[:TOP] = (0, 0, 0, 255, 0, 0, 0, 0)
    return out


# ------------------------------------------------------------------ model

def slid(pts, uv, limit, below):
    """A triangle with the corners past z = limit drawn back to it, its picture staying where it was."""
    pts, uv = np.asarray(pts, float), np.asarray(uv, float)
    new = pts.copy()
    new[:, 2] = np.minimum(pts[:, 2], limit) if below else np.maximum(pts[:, 2], limit)
    grad = np.linalg.pinv(pts[1:] - pts[0]) @ (uv[1:] - uv[0])
    return new, uv[0] + (new - pts[0]) @ grad


def belt_strips(m, rows, edge=-0.266):
    """The trim along the belt line ran on from each door over the pillar behind it, and left the pillar open when the door
    swung: the door's ends at its own edge, the pillar gets the rest."""
    extra = []
    for name in ("door_l", "door_r"):
        pos, nrm, uv = (a.copy() for a in rows[name])
        for k in range(0, len(pos), 3):
            if pos[k:k + 3, 2].min() < edge - 0.05:
                pos[k:k + 3], uv[k:k + 3] = slid(pos[k:k + 3], uv[k:k + 3], edge, False)
        rows[name] = (pos, nrm, uv)
        p, n, u = m.corners(name)[OUTER]
        for k in range(0, len(p), 3):
            if p[k:k + 3, 2].min() < edge - 0.05:
                q, v = slid(p[k:k + 3], u[k:k + 3], edge, True)
                if np.linalg.norm(np.cross(q[1] - q[0], q[2] - q[0])) > 1e-8:
                    extra.append((q, n[k:k + 3], v))
                if np.ptp(p[k:k + 3, 2]) < 1e-4:                 # the end's twin closes the front
                    extra.append((q[::-1] + (0, 0, edge - p[k, 2]), -n[k:k + 3], v[::-1]))
    rows["bodyModel"] = Z.join(rows["bodyModel"], *[tuple(e) for e in extra])
    print("  belt strips: %d faces moved from the doors to the pillars" % len(extra))


def unmask(rows, old):
    """The source's mask covers every grey of the sheet. Camouflage belongs on painted steel only: not on lamps and number
    plates (white), tyres, grille, mirrors, handles and chassis (dark), nor on the bumper, whose grey the bed's floor has too."""
    tone = old[..., :3].max(2)
    covered = old[..., 7] > 0
    bare = covered & ((tone >= 240) | (tone < 140))
    pos, _, uv = rows["bodyModel"]
    for p, q in zip(pos.reshape(-1, 3, 3), uv.reshape(-1, 3, 2) * len(old)):
        if p[:, 2].min() > 2.55 and p[:, 1].max() < 0.80:
            (x0, y0), (x1, y1) = np.floor(q.min(0)).astype(int), np.ceil(q.max(0)).astype(int)
            bare[y0:y1, x0:x1] |= covered[y0:y1, x0:x1] & (tone[y0:y1, x0:x1] < 160)
    old[bare, 7] = 0
    print("  paint mask: %d texels of %d bared" % (bare.sum(), covered.sum()))


def facing(tris, out):
    return [t if np.dot(np.cross(t[1] - t[0], t[2] - t[0]), out) > 0 else t[::-1] for t in (np.array(t, float) for t in tris)]


def panes(m, outer, uv):
    low, high = (np.array(r) for r in outer["windscreen"])
    tris = []
    for i in range(len(low) - 1):
        tris += [(low[i], low[i + 1], high[i + 1]), (low[i], high[i + 1], high[i])]
    out = {}
    for node, mat, shapes, way in (("glass_windshield", "glass_armor:windshield", tris, (0, 0.5, 1)),
                                   ("glass_rear", "glass_armor:window", [[(0, 1.640, -0.345), (s * 1.044, 1.640, -0.345), (s * 0.964, 2.026, -0.345)] for s in (1, -1)]
                                    + [[(0, 1.640, -0.345), (s * 0.964, 2.026, -0.345), (0, 2.052, -0.345)] for s in (1, -1)], (0, 0, -1)),
                                   ("door_l", "glass_armor:window", [[outer["doors"][0][i] for i in q] for q in ((0, 1, 2), (0, 2, 3))], (1, 0, 0)),
                                   ("door_r", "glass_armor:window", [[outer["doors"][1][i] for i in q] for q in ((0, 1, 2), (0, 2, 3))], (-1, 0, 0))):
        part = Z.flat(facing(shapes, np.array(way, float)), uv)
        before = len(m.corners(node)[mat][0]) // 3
        out[node] = {mat: part}
        print("  %s: %d slivers -> %d" % (node, before, len(shapes)))
    return out


def clean(work, path, new):
    load = lambda name: np.asarray(Image.open(os.path.join(work, name)).convert("RGBA"))
    old = np.concatenate([load("paint.png"), load("mask.png")], axis=2)
    with open(os.path.join(work, "outer.json")) as f:
        outer = json.load(f)
    m = Z.Model(path)
    sampler = m.doc["textures"][0]["sampler"]
    m.doc["samplers"][sampler] = {"magFilter": 9728, "minFilter": 9728}
    colour = lambda u: old[min(len(old) - 1, int(u[1] * len(old))), min(len(old) - 1, int(u[0] * len(old))), :3]

    rows, merged, gone = {}, {}, ["steeringWheelModel"]
    for node, drop in outer["drop"].items():
        if node != "steeringWheelModel" and not node.startswith("glass_"):
            parts = {k: v for k, v in m.corners(node, drop).items() if len(v[0])}
            if OUTER in parts:
                rows[node] = parts[OUTER]
            assert set(parts) <= {OUTER}, (node, list(parts))
    unmask(rows, old)
    belt_strips(m, rows)
    rows["bodyModel"] = Z.part_faces(rows["bodyModel"], colour)
    # one mesh a wheel
    for node in list(m.doc["nodes"]):
        kids = [m.doc["nodes"][c]["name"] for c in node.get("children", [])]
        kids = [k for k in kids if k in rows and "WheelModel" in k]
        if kids:
            rows[kids[0]] = Z.join(*[rows[k] for k in kids])
            merged[kids[0]] = "spare_wheel" if node["name"] == "leftFrontWheelModel" else node["name"] + "_mesh"
            for k in kids[1:]:
                del rows[k]
            gone += kids[1:]
    H.TOP = TOP - 16
    H.repack(rows, old, new, None)
    # the panes lie on the truck's sheet: the game paints no model with a mesh of another texture, or of none, so the source's
    # camouflage never showed
    new[TOP - 16:TOP, :16] = (*PANE, 0, 0, 0, 0)
    main = next(k for k in m.doc["materials"] if k["name"] == OUTER)
    for material in m.doc["materials"]:
        if material["name"].startswith("glass_"):
            # all of it alike: another roughness would count as a second sheet, and leave no room for paint and damage tiles
            material["pbrMetallicRoughness"] = copy.deepcopy(main["pbrMetallicRoughness"])
    glass = panes(m, outer, (8 / len(new), (TOP - 8) / len(new)))
    for node, part in rows.items():
        m.write(node, {OUTER: part, **glass.pop(node, {})})
    for node, part in glass.items():
        m.write(node, part)
    for node, name in merged.items():
        m.doc["nodes"][m.index[node]]["name"] = name
    m.remove(gone)

    # the game turns a bone outside its own rest rotation: the column keeps the tilt, the wheel in it has none
    at = m.index["steering_wheel"]
    turning = m.doc["nodes"][at]
    column = {"name": "steering_column", "children": [at], "translation": turning.pop("translation"), "rotation": turning.pop("rotation")}
    parent = next(n for n in m.doc["nodes"] if at in n.get("children", []))
    parent["children"][parent["children"].index(at)] = len(m.doc["nodes"])
    m.doc["nodes"].append(column)
    m.index = {n["name"]: i for i, n in enumerate(m.doc["nodes"])}
    H.live_panel(m, "body", outer["screen"])

    # the old name, wherever the file carries it
    for group in ("nodes", "materials", "meshes", "images", "textures"):
        for item in m.doc.get(group, []):
            if item.get("name") in (OUTER, "toyota_hilux"):
                item["name"] = NAME
    for item in m.doc.get("images", []):
        where = item.get("extras", {}).get("resourceLocation")
        if where:
            item["extras"]["resourceLocation"] = where.replace("toyota_hilux", NAME)
    print("  %d nodes, %d source triangles gone" % (len(m.doc["nodes"]), sum(len(v) for v in outer["drop"].values())))
    glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    print("wrote", path, os.path.getsize(path), "bytes")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--font", default="arialbd.ttf")
    parser.add_argument("--out")
    args = parser.parse_args()
    model, texture = (os.path.join(P.PACK, rel) for rel in FILES)
    if args.out:
        model, texture = (os.path.join(args.out, os.path.basename(p)) for p in FILES)
    for p in (model, texture):
        os.makedirs(os.path.dirname(p), exist_ok=True)
    pixels = sheet(args.work, args.font)
    P.splice(args.work, model)
    clean(args.work, model, pixels)
    Image.fromarray(pixels[..., :4], "RGBA").save(texture, optimize=True)
    Image.fromarray(pixels[..., 4:], "RGBA").save(texture[:-4] + "_paint.png", optimize=True)
    print("wrote", texture, "and its paint mask")
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"),
                    os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

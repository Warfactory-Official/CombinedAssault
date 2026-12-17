#!/usr/bin/env python3
"""Paint the Hilux cab from interior_hilux.py's layout + AO bake onto the truck's sheet, splice the meshes into the pack
model, clean up the block model round them.

    python3 tools/internal/interior_hilux_paint.py <work dir> [--font file.ttf] [--out dir]

The truck (pickup or BMP-1 turret) is the one the work dir was built for. --out writes the model and sheet into that
directory instead of the pack. The dials are painted here at rest; hilux_dash.py's layout is drawn over them in the game.
The sheet grows from 512 to 1024: the exterior's cells are packed anew at their own resolution in its top rows, each with a
margin, the cab goes below them. Cleanup: the old cab fittings and the faces no one can see are dropped, faces of different
colours in one plane are parted.
"""
import argparse
import json
import math
import os
import subprocess
import sys
import zlib

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import hilux_dash as D  # noqa: E402
import interior_kamaz_paint as Z  # noqa: E402
import interior_m1a2_paint as P  # noqa: E402

glb = P.glb
S = P.S
shade = P.shade
FILES = {"toyota_technical": ("models/ground/toyota_technical/toyota_technical.glb", "textures/ground/toyota_technical/toyota_technical.png"),
         "toyota_technical_bmp1": ("models/ground/toyota_technical_bmp1/toyota_technical_bmp1.glb",
                                   "textures/ground/toyota_technical_bmp1/toyota_technical_bmp1.png")}
TOP = 210                  # as in interior_hilux.py
MARGIN = 3                 # texels of a cell's own colour round it
LIGHT = (222, 222, 216)
# a drawing on the pickup's sheet that no face uses, its author's; kept (x0, y0, x1, y1 on the old sheet)
KEEP = {"toyota_technical": (177, 286, 292, 440)}


class Canvas(Z.Canvas):
    def poly(self, pts, fill):
        self.d.polygon([(self.X(u), self.Y(v)) for u, v in pts], fill=tuple(fill))

    def ellipse(self, u, v, ru, rv, c, width):
        x, y = self.X(u), self.Y(v)
        a, b = self.L(ru), self.L(rv)
        self.d.ellipse([x - a, y - b, x + a, y + b], outline=tuple(c), width=int(max(1, width)))

    # ---- soft trim

    def d_grain(self):
        """Moulded skin: finer and fainter than the KamAZ's cast panels."""
        c = self.spec["c"]
        for _ in range(int(self.W * self.H * 2600)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.line([(u, v), (u + 0.004, v + 0.002)], shade(c, 1.07 if self.rng.random() < 0.5 else 0.93), S * 0.8)

    def d_carpet(self):
        c = self.spec["c"]
        for _ in range(int(self.W * self.H * 2600)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.line([(u, v), (u + 0.006, v + 0.004)], shade(c, 1.22 if self.rng.random() < 0.5 else 0.80), S * 0.9)

    def d_seams(self, w, d, kind):
        """Stitched panels of the real covers: plain centre, a cross seam high on the back, piped sides."""
        c = self.spec["c"]
        dark, lit = shade(c, 0.58), shade(c, 1.16)

        def seam(*pts):
            self.line(pts, dark, S * 1.3)
            self.line([(u + 0.005, v - 0.005) for u, v in pts], lit, S * 0.7)
        if kind == "seat":
            self.rect(0, 0, w * 0.80, d * 0.84, fill=shade(c, 1.05))
            seam((-w * 0.40, -d * 0.42), (-w * 0.40, d * 0.42))
            seam((w * 0.40, -d * 0.42), (w * 0.40, d * 0.42))
            seam((-w * 0.40, d * 0.16), (w * 0.40, d * 0.16))
        elif kind == "back":
            self.rect(0, -d * 0.07, w * 0.80, d * 0.72, fill=shade(c, 1.05))
            seam((-w * 0.40, -d * 0.44), (-w * 0.40, d * 0.22), (-w * 0.48, d * 0.34))
            seam((w * 0.40, -d * 0.44), (w * 0.40, d * 0.22), (w * 0.48, d * 0.34))
            seam((-w * 0.40, d * 0.22), (w * 0.40, d * 0.22))
            seam((-w * 0.40, -d * 0.16), (w * 0.40, -d * 0.16))
        else:
            n = max(1, int(round(w / 0.30)))
            for k in range(1, n):
                u = -w / 2 + w * k / n
                seam((u, -d * 0.48), (u, d * 0.48))
            v = d * 0.20
            seam((-w * 0.48, v), (w * 0.48, v))
        # wear and dust where people slide in
        for _ in range(14):
            u, v = (self.rng.random(2) - 0.5) * (w, d)
            self.line([(u, v), (u + 0.03 * (self.rng.random() - 0.5), v + 0.02)], shade(c, 0.90), S)

    def d_pocket(self):
        c = self.spec["c"]
        self.rect(0, -self.H * 0.16, self.W * 0.72, self.H * 0.40, fill=shade(c, 0.90), outline=shade(c, 0.55), width=S * 1.2)
        self.line([(-self.W * 0.36, self.H * 0.04), (self.W * 0.36, self.H * 0.04)], shade(c, 0.45), S * 2)

    def d_insert(self, w, h):
        """Padded door insert with slanted stitching."""
        c = self.spec["c"]
        self.rect(0, 0, w - 0.016, h - 0.016, outline=shade(c, 0.60), width=S * 1.2)
        for k in range(4):
            u = -w * 0.34 + w * 0.15 * k
            self.line([(u - 0.02, h * 0.38), (u + 0.05, -h * 0.38)], shade(c, 0.66), S * 1.1)
            self.line([(u - 0.014, h * 0.38), (u + 0.056, -h * 0.38)], shade(c, 1.22), S * 0.7)

    # ---- plastics

    def d_vent(self, w, h, n):
        """Louvred air outlet with its thumb tab."""
        self.rect(0, 0, w, h, fill=(10, 10, 11), outline=(58, 60, 64))
        for k in range(n):
            v = h / 2 - h * (k + 0.5) / n
            self.rect(0, v, w * 0.92, h / n * 0.42, fill=(44, 45, 48))
            self.line([(-w * 0.45, v + h / n * 0.18), (w * 0.45, v + h / n * 0.18)], (84, 86, 90), S * 0.7)
        self.rect(0, 0, w * 0.16, h * 0.15, fill=(70, 72, 76), outline=(22, 22, 24))

    def d_grille(self, r):
        c = self.spec["c"]
        self.circle(0, 0, r, fill=shade(c, 0.82), outline=shade(c, 0.55), width=S)
        step = max(r * 0.16, 1.7 / self.s)
        k = int(r / step)
        for i in range(-k, k + 1):
            for j in range(-k, k + 1):
                if math.hypot(i, j) * step < r * 0.92:
                    self.circle(i * step, j * step, step * 0.26, fill=shade(c, 0.42))

    def d_headunit(self, w, h, sw, sh):
        """Touch screen unit: keys in two columns, the glass dark (the live screen lies over it)."""
        self.rect(0, 0, sw + 0.012, sh + 0.012, fill=(14, 14, 16), outline=(150, 153, 158))
        self.rect(0, 0, sw, sh, fill=(22, 28, 36))
        ku = (w + sw) / 4 + 0.003
        for s, names in ((-1, ("EJ", "<", ">", "v")), (1, ("MEDIA", "TEL", "SETUP", "MAP"))):
            for k, t in enumerate(names):
                v = h * 0.16 - k * h * 0.185
                self.rect(s * ku, v, (w - sw) / 2 - 0.014, h * 0.135, fill=(48, 50, 54), outline=(24, 24, 26))
                self.text(s * ku, v, h * 0.072, t, LIGHT)

    def d_climate(self, w, h):
        dark = (40, 42, 46)
        for s, sym in ((-1, "defog"), (1, "hazard")):
            self.rect(s * w * 0.18, h * 0.36, w * 0.17, h * 0.15, fill=dark, outline=(26, 26, 28))
            if sym == "hazard":
                u, v, r = s * w * 0.18, h * 0.355, h * 0.05
                self.line([(u - r, v - r * 0.7), (u + r, v - r * 0.7), (u, v + r), (u - r, v - r * 0.7)], (214, 60, 44), S * 1.3)
            else:
                for q in (-1, 0, 1):
                    self.line([(s * w * 0.18 + q * 0.008, h * 0.32), (s * w * 0.18 + q * 0.008, h * 0.40)], (220, 170, 70), S * 1.2)
        self.rect(0, -h * 0.13, w * 0.80, h * 0.56, fill=dark, outline=(24, 24, 26))
        lw, lh, _ = D.FIELDS["climate"]
        self.rect(0, -0.018, lw + 0.008, lh + 0.008, fill=(16, 18, 12), outline=(70, 72, 76))
        for s, t in ((-1, "FAN"), (1, "TEMP")):
            u = s * w * 0.335
            self.text(u, h * 0.095, h * 0.075, t, LIGHT)
            for q in (1, -1):
                v = -h * 0.12 + q * h * 0.085
                self.line([(u - 0.006, v - q * 0.003), (u, v + q * 0.004), (u + 0.006, v - q * 0.003)], LIGHT, S * 1.2)
        for k in range(5):
            u = -w * 0.24 + w * 0.12 * k
            for v in (h * 0.095, -h * 0.335):
                self.rect(u, v, w * 0.10, h * 0.105, fill=(58, 60, 64), outline=(26, 26, 28))
            self.line([(u - 0.008, -h * 0.335), (u + 0.008, -h * 0.335)], LIGHT, S)
        self.text(-w * 0.24, h * 0.095, h * 0.072, "A/C", LIGHT)
        self.text(w * 0.24, h * 0.095, h * 0.072, "AUTO", LIGHT)
        self.text(w * 0.12, h * 0.095, h * 0.072, "OFF", LIGHT)

    def d_swpanel(self, w, h):
        """Row of switches between a covered socket and the lighter."""
        self.rect(0, 0, w * 0.96, h * 0.86, outline=(62, 64, 68), width=S * 1.2)
        self.rect(-w * 0.38, h * 0.04, w * 0.15, h * 0.58, fill=(96, 99, 104), outline=(56, 58, 62))
        self.circle(-w * 0.38, h * 0.04, h * 0.20, fill=(70, 72, 76), outline=(40, 41, 44), width=S)
        for k, t in enumerate(("", "PWR", "DAC", "", "VSC")):
            u = -w * 0.22 + w * 0.10 * k
            self.rect(u, 0.0, w * 0.078, h * 0.66, fill=(36, 37, 40), outline=(20, 20, 22))
            if t:
                self.text(u, -h * 0.10, h * 0.17, t, LIGHT)
                self.rect(u, h * 0.18, w * 0.040, h * 0.07, fill=(150, 96, 34))
        self.circle(w * 0.37, h * 0.02, h * 0.30, fill=(176, 179, 184), outline=(60, 62, 66), width=S)
        self.circle(w * 0.37, h * 0.02, h * 0.20, fill=(18, 18, 20))

    def d_latch(self):
        self.circle(0, self.H * 0.12, min(self.W, self.H) * 0.20, fill=(150, 153, 158), outline=(40, 41, 44), width=S)
        self.line([(0, self.H * 0.02), (0, self.H * 0.22)], (30, 30, 32), S * 1.2)
        self.rect(0, -self.H * 0.30, self.W * 0.82, self.H * 0.20, fill=(28, 28, 30))

    def d_airbag(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.97, self.H * 0.90, outline=shade(c, 0.66), width=S * 1.2)
        self.text(0, 0, 0.018, "SRS AIRBAG", shade(c, 1.55))

    def d_wheelkeys(self):
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.66, self.H * 0.50, fill=shade(c, 0.94), outline=shade(c, 0.60), width=S)
        self.line([(0, -self.H * 0.24), (0, self.H * 0.24)], shade(c, 0.55), S)
        for q in (-1, 1):
            u = q * self.W * 0.17
            self.line([(u - 0.005, 0), (u + 0.005, 0)], (44, 45, 48), S * 1.4)
        self.line([(self.W * 0.17, -0.005), (self.W * 0.17, 0.005)], (44, 45, 48), S * 1.4)

    def d_emblem(self, r):
        """Three ellipses, and the word the airbag carries."""
        silver = (206, 208, 212)
        v = self.H * 0.16
        self.ellipse(0, v, r, r * 0.66, silver, S * 2.0)
        self.ellipse(0, v, r * 0.30, r * 0.62, silver, S * 1.7)
        self.ellipse(0, v + r * 0.26, r * 0.66, r * 0.26, silver, S * 1.7)
        self.text(0, -self.H * 0.26, 0.015, "SRS AIRBAG", shade(self.spec["c"], 1.5))

    def d_gate(self, w, h):
        """Staggered gate of the automatic, positions beside it."""
        self.rect(0, 0, w * 0.90, h * 0.92, fill=(30, 31, 34), outline=(120, 123, 128), width=S)
        u0 = w * 0.16
        path = [(u0, h * 0.34), (u0, h * 0.12), (u0 - 0.014, h * 0.12), (u0 - 0.014, -h * 0.10), (u0, -h * 0.10), (u0, -h * 0.34)]
        self.line(path, (8, 8, 9), self.L(0.015))
        for k, t in enumerate("PRND"):
            v = h * 0.34 - h * 0.225 * k
            self.text(-w * 0.22, v, 0.022, t, LIGHT)

    def d_range(self):
        for k, (u, v, t) in enumerate(((-0.4, 0.45, "H2"), (0.4, 0.45, "H4"), (0.4, -0.45, "L4"))):
            self.text(u * self.W * 0.36, v * self.H * 0.50, 0.010, t, LIGHT)

    def d_winsw(self, n):
        for k in range(n):
            u = (k - (n - 1) / 2) * self.W * (0.20 if n > 1 else 0)
            self.rect(u, 0, min(0.040, self.W * 0.16), self.H * 0.62, fill=(34, 35, 38), outline=(20, 20, 22))
            self.line([(u, -self.H * 0.14), (u, self.H * 0.14)], LIGHT, S)

    def d_vislabel(self):
        self.rect(0.10, 0.0, 0.20, 0.10, fill=(232, 226, 196), outline=(120, 116, 96))
        self.rect(0.10, 0.034, 0.19, 0.024, fill=(226, 170, 44))
        self.text(0.10, 0.034, 0.024, "SRS", (30, 28, 24))
        for k in range(3):
            self.line([(0.02, 0.006 - 0.016 * k), (0.18 - 0.03 * (k % 2), 0.006 - 0.016 * k)], (96, 92, 80), S)

    def d_overhead(self):
        for s in (-1, 1):
            self.rect(s * self.W * 0.24, self.H * 0.10, self.W * 0.36, self.H * 0.36, fill=(228, 224, 206), outline=(96, 96, 92))
            self.rect(s * self.W * 0.24, -self.H * 0.22, self.W * 0.20, self.H * 0.10, fill=(70, 72, 74), outline=(50, 50, 50))

    def d_mirror(self):
        w, h = self.W, self.H
        self.rect(0, 0, w * 0.95, h * 0.84, fill=(150, 176, 196), outline=(36, 38, 42))
        self.rect(0, -h * 0.20, w * 0.93, h * 0.40, fill=(112, 124, 110))
        self.line([(-w * 0.30, h * 0.34), (-w * 0.16, -h * 0.30)], (206, 222, 232), S * 2)

    def d_handset(self):
        w, h = self.W, self.H
        self.rect(0, h * 0.30, w * 0.70, h * 0.18, fill=(110, 130, 96), outline=(24, 24, 22))
        for k in range(5):
            self.line([(-w * 0.30, h * 0.12 - k * h * 0.035), (w * 0.30, h * 0.12 - k * h * 0.035)], (18, 18, 17), S)
        for i in range(3):
            for j in range(3):
                self.rect((j - 1) * w * 0.24, -h * 0.14 - i * h * 0.10, w * 0.17, h * 0.065, fill=(120, 122, 112), outline=(24, 24, 22))

    # ---- instruments

    def d_cluster(self, r, kind):
        """Dial face at rest, off the shared table; the live layout covers it wherever the panel is near enough to read."""
        ink, quiet = (156, 156, 150), (102, 102, 96)
        self.circle(0, 0, r * 1.06, fill=(112, 114, 118))
        self.circle(0, 0, r * 1.01, fill=(13, 13, 15))
        pos = lambda a, q: (math.sin(math.radians(a)) * r * q, math.cos(math.radians(a)) * r * q)
        for scale in D.SCALE:
            if D.face_of(scale) != kind:
                continue
            for lo, hi, c in D.SCALE[scale][5]:
                a0, a1 = sorted((D.angle(scale, lo), D.angle(scale, hi)))
                self.arc(0, 0, r * 0.95, a0, a1, shade(c, 0.42), self.L(r * 0.10))
            for a, major in D.ticks(scale):
                self.line([pos(a, 0.95), pos(a, 0.78 if major else 0.85)], ink if major else quiet, S * (1.1 if major else 0.6))
            for value, t in D.SCALE[scale][4].items():
                f = P.font(max(6, int(self.L(r * (0.17 if kind == "speed" else 0.24)))), self.fontfile)
                u, v = pos(D.angle(scale, value), 0.63 if kind == "speed" else 0.60)
                self.d.text((self.X(u), self.Y(v)), t, font=f, fill=ink, anchor="mm")
            a = D.SCALE[scale][0][0]
            self.line([pos(a + 180, 0.10), pos(a, 0.80)], (138, 48, 32), S * 1.6)
        self.circle(0, 0, r * 0.14, fill=(38, 38, 40))


def sheet(work, fontfile):
    """The cab's part of the truck's sheet; the rows above TOP are the exterior's, see repack()."""
    P.Canvas = Canvas
    P.EDGES["trim"] = (0.0, 0.10, 3.0)
    cab = np.asarray(P.paint_atlas(work, fontfile).convert("RGBA")).copy()
    cab[:TOP] = (0, 0, 0, 255)
    return cab


# ------------------------------------------------------------------ the exterior's cells

def spread(cell, used):
    """The cell with every texel no face covers given the colour of the nearest one that is."""
    cell, used = cell.copy(), used.copy()
    while not used.all():
        grown = used.copy()
        for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0)):
            ys, xs = np.nonzero(~grown)
            y, x = np.clip(ys + dy, 0, len(cell) - 1), np.clip(xs + dx, 0, cell.shape[1] - 1)
            ok = used[y, x]
            cell[ys[ok], xs[ok]] = cell[y[ok], x[ok]]
            grown[ys[ok], xs[ok]] = True
        if grown.sum() == used.sum():
            break
        used = grown
    return cell


def repack(rows, old, new, keep):
    """Every cell of the exterior moved, texel for texel, to a place of its own with a margin; cells of one plain colour
    lie together on a swatch of it. The game's atlas reads a shade to the side of where a face points, and the cells lay
    edge to edge. rows: {node: corner rows}, their uvs rewritten."""
    size, full = len(old), len(new)
    parent = {}

    def find(a):
        while parent.setdefault(a, a) != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a
    tris = []
    for node, (pos, nrm, uv) in rows.items():
        for k in range(0, len(uv), 3):
            q = uv[k:k + 3] * size
            keys = [tuple(np.round(p, 2)) for p in q]
            for other in keys[1:]:
                parent[find(other)] = find(keys[0])
            tris.append((node, k, q, keys[0]))
    cells = {}
    for t in tris:
        cells.setdefault(find(t[3]), []).append(t)
    bary = np.array([(a, b, 1 - a - b) for a in np.linspace(0, 1, 17) for b in np.linspace(0, 1, 17) if a + b <= 1.0001])
    pictures, tones = {}, {}
    for group in cells.values():
        pts = np.concatenate([t[2] for t in group])
        lo, hi = np.floor(pts.min(0) + 0.02).astype(int), np.ceil(pts.max(0) - 0.02).astype(int)
        hi = np.maximum(hi, lo + 1)
        used = np.zeros((hi[1] - lo[1], hi[0] - lo[0]), bool)
        for _, _, q, _ in group:
            steps = max(1, int(np.ceil(np.ptp(q, axis=0).max() / 8)))
            w = bary if steps == 1 else np.array([(a, b, 1 - a - b) for a in np.linspace(0, 1, 16 * steps + 1) for b in np.linspace(0, 1, 16 * steps + 1) if a + b <= 1.0001])
            at = np.clip(np.floor(w @ q - lo).astype(int), 0, (hi - lo) - 1)
            # a hair inside the cell: a corner right on a texel's edge does not claim the next texel
            inner = w @ (q + (q.mean(0) - q) * 0.02)
            at = np.clip(np.floor(inner - lo).astype(int), 0, (hi - lo) - 1)
            used[at[:, 1], at[:, 0]] = True
        part = old[lo[1]:hi[1], lo[0]:hi[0]]
        seen = part[used]
        if np.ptp(seen.astype(int), axis=0).max() <= 2 and seen[:, 3].min() > 128:
            tones.setdefault(tuple(np.median(seen, axis=0).astype(int).tolist()), []).append((group, lo, hi))
        else:
            key = (*lo.tolist(), *hi.tolist())
            if key in pictures:
                pictures[key][0].extend(group)
                pictures[key][2] |= used
            else:
                pictures[key] = [list(group), part, used]
    want = []
    for key, (group, part, used) in pictures.items():
        want.append((part.shape[0] + 2 * MARGIN, part.shape[1] + 2 * MARGIN, "cell", key))
    for tone, groups in tones.items():
        ext = np.array([hi - lo for _, lo, hi in groups])
        want.append((int(max(14, ext[:, 1].max())) + 2 * MARGIN + 2, int(max(24, ext[:, 0].max())) + 2 * MARGIN + 2, "tone", tone))
    if keep:
        want.append((keep[3] - keep[1], keep[2] - keep[0], "keep", keep))
    place, shelves = {}, []
    for h, w, what, key in sorted(want, key=lambda i: (-i[0], -i[1], str(i[3]))):
        for shelf in shelves:                              # [x, y, height]
            if shelf[0] + w <= full and h <= shelf[2]:
                break
        else:
            shelf = [0, sum(s[2] for s in shelves), h]
            shelves.append(shelf)
        place[what, key] = (shelf[0], shelf[1], w, h)
        shelf[0] += w
    rows_used = sum(s[2] for s in shelves)
    assert rows_used <= TOP, "the exterior needs %d rows" % rows_used
    for (what, key), (x, y, w, h) in place.items():
        if what == "cell":
            group, part, used = pictures[key]
            new[y:y + h, x:x + w] = np.pad(spread(part, used), ((MARGIN, MARGIN), (MARGIN, MARGIN), (0, 0)), mode="edge")
            for node, k, q, _ in group:
                rows[node][2][k:k + 3] = (q - key[:2] + (x + MARGIN, y + MARGIN)) / full
        elif what == "tone":
            new[y:y + h, x:x + w] = key
            for group, lo, hi in tones[key]:
                rng = np.random.default_rng(zlib.crc32(repr((key, lo.tolist())).encode()))
                off = (x + MARGIN, y + MARGIN) + rng.random(2) * np.maximum(np.array((w, h)) - 2 * MARGIN - (hi - lo), 0)
                for node, k, q, _ in group:
                    rows[node][2][k:k + 3] = (q - lo + off) / full
        else:
            new[y:y + h, x:x + w] = old[key[1]:key[3], key[0]:key[2]]
    print("  exterior: %d cells with a picture, %d plain colours, %d rows of the sheet" % (len(pictures), len(tones), rows_used))


# ------------------------------------------------------------------ model

def live_panel(m, root, pieces):
    """Dial faces and displays as one slot mesh: the game draws the `dash` screen on it."""
    m.doc["materials"].append({"name": "dash_decor", "doubleSided": False, "extras": {"textureSlot": "screen_dash"},
                               "pbrMetallicRoughness": {"baseColorFactor": [0.8, 0.8, 0.8, 1.0], "metallicFactor": 0, "roughnessFactor": 0.6}})
    m.names.append("dash_decor")
    m.doc["nodes"].append({"name": "screen_dash"})
    m.doc["nodes"][m.index[root]]["children"].append(len(m.doc["nodes"]) - 1)
    m.worlds = Z.worlds_of(m.doc)
    m.index = {n["name"]: i for i, n in enumerate(m.doc["nodes"])}
    tris, uvs = [], []
    for pts, uv in pieces:
        p, uv = np.array(pts), np.array(uv)
        for k in range(1, len(p) - 1):
            t = [0, k, k + 1]
            if np.cross(p[k] - p[0], p[k + 1] - p[0])[2] > 0:          # faces the crew, aft
                t = [0, k + 1, k]
            tris.append(p[t])
            uvs.append(uv[t])
    pos, nrm, _ = Z.flat(tris, (0, 0))
    m.write("screen_dash", {"dash_decor": (pos, nrm, np.concatenate(uvs))})


def clean(work, path, new):
    old = np.asarray(Image.open(os.path.join(work, "paint.png")).convert("RGBA"))
    with open(os.path.join(work, "outer.json")) as f:
        outer = json.load(f)
    m = Z.Model(path)
    root = outer["vehicle"]
    sampler = m.doc["textures"][0]["sampler"]
    m.doc["samplers"][sampler] = {"magFilter": 9728, "minFilter": 9728}
    colour = lambda u: old[min(len(old) - 1, int(u[1] * len(old))), min(len(old) - 1, int(u[0] * len(old))), :3]
    rows = {}
    for node, drop in outer["drop"].items():
        parts = m.corners(node, drop)
        assert list(parts) == ["paint"], (node, list(parts))
        pos, nrm, uv = parts["paint"]
        rows[node] = Z.part_faces((pos, nrm, uv), colour) if node.startswith("body") else (pos, nrm, uv.copy())
    repack(rows, old, new, KEEP.get(root))
    for node, part in rows.items():
        m.write(node, {"paint": part})

    # the game turns a bone outside its own rest rotation: the column keeps the tilt, the wheel in it has none
    at = m.index["steering_wheel"]
    turning = m.doc["nodes"][at]
    column = {"name": "steering_column", "children": [at], "translation": turning.pop("translation"), "rotation": turning.pop("rotation")}
    parent = next(n for n in m.doc["nodes"] if at in n.get("children", []))
    parent["children"][parent["children"].index(at)] = len(m.doc["nodes"])
    m.doc["nodes"].append(column)
    live_panel(m, root, outer["screen"])
    print("  %d nodes, %d source triangles gone" % (len(m.doc["nodes"]), sum(len(v) for v in outer["drop"].values())))
    glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    print("wrote", path, os.path.getsize(path), "bytes")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--font", default="arialbd.ttf")
    parser.add_argument("--out")
    args = parser.parse_args()
    with open(os.path.join(args.work, "outer.json")) as f:
        files = [os.path.join(P.PACK, rel) for rel in FILES[json.load(f)["vehicle"]]]
    model, texture = files
    if args.out:
        os.makedirs(args.out, exist_ok=True)
        model, texture = (os.path.join(args.out, os.path.basename(p)) for p in files)
    pixels = sheet(args.work, args.font)
    P.splice(args.work, model)
    clean(args.work, model, pixels)
    Image.fromarray(pixels, "RGBA").save(texture, optimize=True)
    print("wrote", texture)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"),
                    os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

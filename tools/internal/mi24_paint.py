#!/usr/bin/env python3
"""Paint the Mi-24 built by model_mi24.py; write its GLB, sheet and paint mask.

    python3 tools/internal/mi24_paint.py <work dir> [--out dir] [--font file.ttf]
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
import ka52_paint as A  # noqa: E402
import m1129_paint as M  # noqa: E402
import truck_paint as Q  # noqa: E402
import tunnelbore_paint as B  # noqa: E402
import ural_paint as U  # noqa: E402
import rotor_blades  # noqa: E402
from ka52_paint import BARE, hull8  # noqa: E402
from truck_paint import S, mix, noise3, shade  # noqa: E402

NAME = "mi24"
SHEET = "combinedassault:textures/aircraft/mi24/mi24.png"
BASE, HULL, BELLY = (190, 192, 188), (170, 176, 154), (152, 172, 192)


class Canvas(A.Canvas):

    # airframe

    def d_nose_cap(self):
        self.cross_joints(vs=(-0.36, 0.05))
        self.wear(14)

    def d_pod(self):
        self.cross_joints(vs=(-0.22, 0.26), us=(-0.25, 0.25))
        self.wear(18)

    def d_cowl(self):
        """u round the section from its top, v from the intake back."""
        self.cross_joints(vs=(-0.40, -0.12, 0.10, 0.34))
        for u in (-0.38, -0.12, 0.12, 0.38):
            q = [(self.W * u, -self.H * 0.40), (self.W * u, self.H * 0.34)]
            self.joint(q)
        c = self.spec["c"]
        for u in (-0.25, 0.25):
            for v in (-0.34, -0.18, -0.02, 0.18):
                self.rect(self.W * u, self.H * v, 0.050, 0.022, fill=shade(c, 0.80), outline=shade(c, 0.5))
        self.wear(9)

    def d_dome(self):
        c = self.spec["c"]
        self.line([(-self.W / 2, self.H * 0.08), (self.W / 2, self.H * 0.08)], shade(c, 0.6), S * 2)
        for u, _ in self.around(0.09):
            self.circle(u, self.H * 0.08 - 0.018, 0.0055, fill=shade(c, 0.66))
        self.scuffs(22, 0.08, 1.12, 0.86)

    def d_scorched_rim(self):
        c = self.spec["c"]
        self.mottle(140, 0.018, 0.80, 1.18)
        self.line([(-self.W / 2, self.H * 0.10), (self.W / 2, self.H * 0.10)], shade(c, 0.55), S * 1.8)
        for u, _ in self.around(0.10):
            self.circle(u, -self.H * 0.12, 0.0060, fill=shade(c, 0.6))

    def d_spine(self):
        self.cross_joints(vs=(-0.34, -0.14, 0.08, 0.30), us=(-0.25, 0.0, 0.25))
        self.wear(9)

    def d_jammer(self):
        c = self.spec["c"]
        for v in np.arange(-self.H * 0.06, self.H * 0.34, 0.020):
            for u, w in self.around(0.030):
                self.rect(u, v, w * 0.62, 0.012, fill=(96, 34, 30), outline=shade(c, 0.6))

    def d_tubes20(self, r):
        for n, q in ((5, 0.30), (15, 0.78)):
            for k in range(n):
                a = 2 * math.pi * k / n
                u, v = r * q * math.sin(a), r * q * math.cos(a)
                self.circle(u, v, r * 0.135, fill=(24, 25, 26), outline=(176, 180, 178), width=S * 1.2)

    def d_pod_bands(self):
        c = self.spec["c"]
        for q in (-0.40, -0.16, 0.20, 0.42):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.62), S * 1.8)
            for u, _ in self.around(0.07):
                self.circle(u, self.H * q + 0.014, 0.0045, fill=shade(c, 0.7))
        self.scuffs(30, 0.12, 1.12, 0.84)
        self.chips(18, 0.009, c=BARE, k=0.5)

    def d_well_wall(self):
        c = self.spec["c"]
        for u in np.arange(-self.W / 2 + 0.08, self.W / 2, 0.16):
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.62), S * 2)
            self.line([(u + 0.008, -self.H / 2), (u + 0.008, self.H / 2)], shade(c, 1.22), S)
        self.scuffs(16, 0.08, 1.12, 0.74)

    def strands(self, n):
        c = tuple(self.spec["c"])
        for _ in range(n):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.line([(u, v), (u + 0.006, v + 0.24 * self.rng.random())], shade(c, 0.86 + 0.30 * self.rng.random()), S * 1.2)

    def d_blade_main(self):
        """v from the root outward; pocket seams, erosion strip, yellow tip."""
        self.strands(190)
        c = self.spec["c"]
        for k in range(1, 18):
            v = -self.H / 2 + 0.90 + (self.H - 1.4) * k / 18
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.70), S)
        self.rect(self.W * (0.465 - 0.5), self.H * 0.08, self.W * 0.13, self.H * 0.82, fill=(104, 108, 106))
        self.rect(0, self.H / 2 - 0.24, self.W, 0.30, fill=(196, 160, 50))
        self.rect(0, -self.H / 2 + 0.20, self.W, 0.05, fill=(178, 44, 34))

    def d_blade_tail(self):
        self.strands(24)
        self.rect(self.W * (0.465 - 0.5), self.H * 0.05, self.W * 0.14, self.H * 0.80, fill=(166, 170, 170))
        self.rect(0, self.H / 2 - 0.08, self.W, 0.17, fill=(176, 40, 34))

    # troop cabin

    def ribbed(self, pitch, k=0.84):
        c = self.spec["c"]
        for u in np.arange(-self.W / 2 + pitch / 2, self.W / 2, pitch):
            self.rect(u, 0, 0.034, self.H, fill=shade(c, 0.95))
            self.line([(u - 0.017, -self.H / 2), (u - 0.017, self.H / 2)], shade(c, 1.14), S)
            self.line([(u + 0.017, -self.H / 2), (u + 0.017, self.H / 2)], shade(c, k * 0.84), S * 1.4)
            for v in np.arange(-self.H / 2 + 0.05, self.H / 2, 0.075):
                self.circle(u, v, 0.0042, fill=shade(c, 0.78))

    def d_cabin_wall(self):
        self.ribbed(0.300)
        self.scuffs(90, 0.12, 1.09, 0.90)
        self.chips(60, 0.010, c=BARE, k=0.5)

    def d_cabin_bulkhead(self):
        self.ribbed(0.240)
        c = self.spec["c"]
        for q in (-0.20, 0.16):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(c, 0.62), S * 2)
        self.scuffs(40, 0.12, 1.09, 0.88)

    def d_cabin_leaf(self):
        c = self.spec["c"]
        w, h = self.W, self.H
        self.rect(0, 0, w * 0.90, h * 0.86, outline=shade(c, 0.68), width=S * 1.8)
        for u in (-0.28, 0.0, 0.28):
            self.line([(w * u, -h * 0.42), (w * u, h * 0.42)], shade(c, 0.74), S * 1.6)
        self.scuffs(34, 0.10, 1.10, 0.88)
        self.chips(26, 0.010, c=BARE, k=0.5)

    def d_cabin_floor(self):
        """Half of the floor, its twin a reflection: tie-down rings, screws, boot wear."""
        c = self.spec["c"]
        for v in np.arange(-self.H / 2 + 0.30, self.H / 2, 0.62):
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.62), S * 1.6)
        for v in np.arange(-self.H / 2 + 0.16, self.H / 2, 0.62):
            u = self.W * 0.16
            self.circle(u, v, 0.034, fill=shade(c, 0.70), outline=shade(c, 0.5), width=S)
            self.circle(u, v, 0.020, fill=None, outline=(170, 174, 172), width=S * 2)
        for u in np.arange(-self.W / 2 + 0.04, self.W / 2, 0.09):
            for v in np.arange(-self.H / 2 + 0.03, self.H / 2, 0.31):
                self.circle(u, v, 0.0040, fill=shade(c, 0.68))
        self.scuffs(150, 0.14, 1.14, 0.84)
        self.chips(90, 0.014, c=(176, 180, 178), k=0.6)

    def d_duct_holes(self):
        c = self.spec["c"]
        n = max(1, int(max(self.W, self.H) / 0.13))
        for k in range(n):
            t = (k + 0.5) / n - 0.5
            u, v = (self.W * t, 0) if self.W > self.H else (0, self.H * t)
            self.circle(u, v, 0.028, fill=(40, 46, 50), outline=shade(c, 0.66), width=S * 1.2)

    def d_treadplate(self):
        c = self.spec["c"]
        for u in np.arange(-self.W / 2 + 0.02, self.W / 2, 0.036):
            self.line([(u - 0.007, -self.H * 0.34), (u + 0.007, self.H * 0.34)], shade(c, 1.35), S * 1.8)

    def d_bench_seat(self):
        self.d_folds(4)
        c = self.spec["c"]
        self.rect(0, 0, self.W * 0.92, self.H * 0.90, outline=shade(c, 0.74), width=S)

    def d_bench_back(self):
        self.d_bench_seat()

    # cockpits

    def plate(self, u, v, w, h):
        """Black control plate, four screws."""
        self.rect(u, v, w, h, fill=(34, 36, 38), outline=(92, 96, 96))
        if min(w, h) > 0.05:
            for a in (-1, 1):
                for b in (-1, 1):
                    self.circle(u + a * (w / 2 - 0.008), v + b * (h / 2 - 0.008), 0.0034, fill=(150, 154, 152))

    def toggles(self, u, v, w, n, lamps=False):
        for i in range(n):
            x = u - w / 2 + w * (i + 0.5) / n
            self.switch(x, v, (i * 7 + int(v * 90)) % 3 != 0, 0.85)
            if lamps:
                self.circle(x, v + 0.026, 0.0062, fill=((80, 170, 80), (214, 160, 50), (190, 60, 40))[(i * 5) % 3], outline=(14, 14, 14))

    def d_mi_panel(self):
        """Half of the pilot's panel; its twin is a reflection."""
        c = self.spec["c"]
        self.screws([(x, y) for x in np.arange(0.04, 0.50, 0.10) for y in (1.704, 2.190)], 0.0050)
        for y in (1.775, 1.985):
            self.line(self.at([(0.44, y - 0.03), (0.44, y + 0.10)]), shade(c, 0.6), S * 1.4)
        u, v = self.at([(0.450, 1.795)])[0]
        self.plate(u, v, 0.070, 0.130)
        for k in range(3):
            self.switch(u, v - 0.040 + 0.040 * k, k != 1, 0.9)
        for i in range(5):
            u, v = self.at([(0.070 + 0.075 * i, 1.715)])[0]
            self.rect(u, v, 0.044, 0.014, fill=((62, 46, 16), (18, 46, 24), (38, 39, 40), (64, 22, 18))[i % 4], outline=(16, 16, 16))

    def d_map_frame(self, w, h):
        self.rect(0, 0, w + 0.004, h + 0.004, fill=(6, 7, 8), outline=(100, 104, 104), width=S * 1.2)
        for a in (-1, 1):
            for b in (-1, 1):
                self.circle(a * (self.W / 2 - 0.009), b * (self.H / 2 - 0.009), 0.0045, fill=(150, 154, 152))

    def d_armament_panel(self):
        w, h = self.W, self.H
        self.toggles(0, h * 0.32, w * 0.84, 7, True)
        for i in range(3):
            self.d_knob(-w * 0.30 + w * 0.30 * i, h * 0.02, 0.018)
        for i in range(4):
            self.rect(-w * 0.33 + w * 0.22 * i, -h * 0.22, 0.030, 0.034, fill=((72, 150, 110), (196, 120, 130), (196, 120, 130), (178, 44, 34))[i], outline=(12, 12, 12))
        self.toggles(0, -h * 0.40, w * 0.84, 6)

    def d_mi_console_a(self):
        w, h = self.W, self.H
        self.plate(0, h * 0.30, w * 0.86, h * 0.30)
        self.toggles(0, h * 0.36, w * 0.74, max(3, int(w / 0.045)), True)
        self.toggles(0, h * 0.22, w * 0.74, max(3, int(w / 0.055)))
        self.plate(0, -h * 0.06, w * 0.86, h * 0.32)
        self.rect(0, h * 0.02, w * 0.40, h * 0.07, fill=(180, 176, 150), outline=(12, 12, 12))
        for q in (-0.27, 0.27):
            self.d_knob(w * q, -h * 0.10, min(0.024, w * 0.10))
        self.plate(0, -h * 0.36, w * 0.86, h * 0.20)
        self.d_keys(0, -h * 0.36, w * 0.66, h * 0.14, 2, 5)

    def d_mi_console_b(self):
        w, h = self.W, self.H
        self.plate(-w * 0.22, h * 0.24, w * 0.42, h * 0.42)
        self.plate(w * 0.22, h * 0.24, w * 0.42, h * 0.42)
        for q in (0.36, 0.24, 0.12):
            self.toggles(-w * 0.22, h * q, w * 0.34, 3)
        self.d_knob(w * 0.22, h * 0.32, min(0.026, w * 0.12))
        self.d_knob(w * 0.22, h * 0.15, min(0.020, w * 0.10))
        self.plate(0, -h * 0.23, w * 0.86, h * 0.42)
        for i in range(4):
            for j in range(2):
                self.circle(-w * 0.30 + w * 0.20 * i, -h * (0.14 + 0.09 * j), 0.0095, fill=(186, 214, 206) if j else (206, 200, 170), outline=(12, 12, 12), width=S * 1.4)
        self.rect(0, -h * 0.35, w * 0.62, h * 0.06, fill=(170, 40, 32), outline=(12, 12, 12))

    def d_mi_wall(self):
        w, h = self.W, self.H
        n = max(1, round(w / 0.14))
        for i in range(n):
            u = -w / 2 + w * (i + 0.5) / n
            self.plate(u, 0, w / n * 0.88, h * 0.82)
            self.toggles(u, h * 0.18, w / n * 0.72, 3, i % 2 == 0)
            if i % 2:
                self.toggles(u, -h * 0.18, w / n * 0.72, 3)
            else:
                self.d_knob(u, -h * 0.20, min(0.020, h * 0.14))


# ------------------------------------------------------------------ hull colours

def underside(p, n):
    """Share of the light blue at points of the skin, 0..1; alike to both sides."""
    q = np.column_stack([np.abs(p[:, 0]), p[:, 1], p[:, 2]])
    x, y, z = q.T
    ease = lambda v, w: np.clip(v / w + 0.5, 0, 1)
    line = np.interp(z, (-10.3, -7.0, -3.4, -1.8, 4.6, 6.0), (2.42, 2.10, 1.50, 1.06, 1.05, 1.16)) + 0.035 * noise3(q, 2.0, 74)
    return np.maximum(ease(line - y, 0.05), ease(-0.55 - n[:, 1], 0.10) * (x > 0.60) * (y < 2.6))[:, None]


def shut(work, info):
    """Folder with the mesh, its gear doors (built open) shut."""
    mesh = dict(np.load(os.path.join(work, "mesh.npz")))
    for e, s in (("l", 1), ("r", -1)):
        a = math.radians(-s * info["shape"]["door_open"])
        turn = np.array(((math.cos(a), math.sin(a), 0), (-math.sin(a), math.cos(a), 0), (0, 0, 1)))
        hinge, name = np.array(info["gear_door_hinge"]) * (s, 1, 1), "gear_door_" + e
        mesh[name + "|p"], mesh[name + "|n"] = (mesh[name + "|p"] - hinge) @ turn + hinge, mesh[name + "|n"] @ turn
    to = os.path.join(work, "shut")
    os.makedirs(to, exist_ok=True)
    np.savez(os.path.join(to, "mesh.npz"), **mesh)
    return to


def painted(work, font, info):
    """Sheet and paint mask."""
    out = U.painted(work, font, info)
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    hull = np.zeros(out.shape[:2], bool)
    for isl in layout["islands"]:
        x, y, w, h = isl["rect"]
        w, h = (h, w) if isl["turned"] else (w, h)
        hull[y:y + h, x:x + w] = bool(isl["paint"].get("body"))
    pos, nrm, hit = (q[:out.shape[0]] for q in Q.places(shut(work, info), layout["size"]))
    at = np.nonzero(hull & hit & (out[..., 3] == 255))
    under, rgb = underside(pos[at].astype(np.float64), nrm[at]), out[at][:, :3].astype(np.float64)
    col = np.array(HULL, float) + (np.array(BELLY, float) - HULL) * under
    new = np.clip(rgb * col / BASE, 0, 254)
    out[at[0], at[1], :3] = np.round(new / 2) * 2
    ch = lambda c: c / np.maximum(c.sum(1, keepdims=True), 1)
    off = np.linalg.norm(ch(new) - ch(col), axis=1)
    ramp = lambda v, a, b: (lambda t: t * t * (3 - 2 * t))(np.clip((v - a) / (b - a), 0, 1))
    mask = np.zeros_like(out)
    mask[at[0], at[1], :3] = HULL
    mask[at[0], at[1], 3] = 255 * (1 - under[:, 0]) * (1 - ramp(off, 0.018, 0.04)) * ramp(new.mean(1) / 255, 0.12, 0.22)
    return out, mask


# ------------------------------------------------------------------ the model

SOURCE = "6e6c6cf3"
INSIDE = ("interior", "stick", "collective", "pedal")
HIDDEN = {"gemrenderHidden": True}
CANOPY = ("glass", "gunner_canopy")


def material(node, asm, p):
    if "glass" in node:
        return "glass_armor:canopy" if node.startswith(CANOPY) and p[2] > 2.4 else "glass_armor:window"
    if node.startswith(INSIDE):
        return "interior_decor"
    if (asm == "cockpit_skin" and 2.46 < p[2] < 5.30 or node == "pilot_door") and p[1] < 1.93 and p[1] > 0.7:
        return "paint_armor:cockpit_side"
    return "paint"


def solids(m):
    mid = lambda z, w, a, b: (z, -w, w, a, b)
    rows = [hull8(mid(5.00, 0.66, 0.62, 1.98), mid(5.97, 0.28, 0.80, 1.20)), hull8(mid(4.05, 0.79, 0.60, 1.60), mid(5.00, 0.69, 0.62, 1.50)), hull8(mid(4.05, 0.58, 1.60, 2.40), mid(5.00, 0.42, 1.50, 2.02)),
            hull8(mid(2.45, 0.90, 0.75, 1.80), mid(4.05, 0.80, 0.60, 1.70)), hull8(mid(2.45, 0.70, 1.80, 2.90), mid(3.40, 0.62, 1.80, 2.80)), hull8(mid(3.40, 0.62, 1.70, 2.80), mid(4.05, 0.58, 1.60, 2.42)),
            hull8(mid(-1.00, 0.93, 0.77, 2.74), mid(2.45, 0.93, 0.77, 2.74)), hull8(mid(-1.40, 0.80, 2.70, 3.45), mid(2.36, 0.72, 2.70, 3.42)), hull8(mid(-0.90, 0.50, 3.40, 3.86), mid(1.70, 0.30, 3.40, 3.72)),
            hull8(mid(-3.60, 0.62, 1.24, 3.24), mid(-1.00, 0.92, 0.77, 3.40)), hull8(mid(-3.40, 0.22, 3.10, 3.36), mid(-0.90, 0.50, 3.30, 3.86)), hull8(mid(-7.00, 0.36, 1.90, 3.10), mid(-3.60, 0.66, 1.30, 3.20)), hull8(mid(-10.30, 0.13, 2.36, 2.96), mid(-7.00, 0.36, 1.90, 3.10)),
            *[[(x, y, z) for q in (0, 1) for x, y, z in ((-0.10, a[0], a[1 + q]), (0.10, a[0], a[1 + q]), (0.10, b[0], b[1 + q]), (-0.10, b[0], b[1 + q]))]
              for a, b in (((2.70, -10.60, -8.95), (3.60, -11.30, -9.92)), ((3.60, -11.30, -9.92), (4.78, -12.10, -11.20)))]]
    side = [((-2.10, 0.92, 3.23, 1.62, 2.10), (-0.46, 0.92, 3.23, 1.86, 2.52)), ((-1.76, 3.18, 3.30, 1.20, 1.84), (-0.66, 3.18, 3.30, 1.20, 2.02)), ((-2.08, 3.06, 3.43, 1.07, 1.23), (-0.12, 3.06, 3.43, 1.07, 1.23)),
            ((-2.02, 2.19, 2.71, 1.08, 1.60), (-0.20, 2.19, 2.71, 1.08, 1.60)), ((-2.02, 1.39, 1.91, 1.21, 1.73), (-0.20, 1.39, 1.91, 1.21, 1.73)), ((-9.62, 0.10, 1.62, 2.64, 2.75), (-8.70, 0.10, 1.62, 2.64, 2.76))]
    for a, b in side:
        rows.append(hull8(a, b))
        rows.append(hull8((a[0], -a[2], -a[1], a[3], a[4]), (b[0], -b[2], -b[1], b[3], b[4])))
    for i, c in enumerate(rows):
        n = "collider_vehicle_body_%d" % i
        Q.child(m, n, extras=B.ROLE("collider", **HIDDEN, combinedassault={"name": "body %d" % i}))
        C.solid(m, n, c)
    for n, parent, keys, c in (("collider_gun_0", "gun", {"name": "gun 0"}, C.block((-0.22, 0.42, 5.03), (0.22, 0.66, 5.56))), ("collider_gun_barrel_1", "gun_up", {"name": "gun_up 0"}, C.block((-0.07, 0.52, 5.56), (0.07, 0.60, 6.30))),
                               ("collider_landing_gear_0", "landing_gear", {"solid": False, "name": "landing_gear"}, C.block((-0.22, 0.0, 2.86), (0.22, 1.00, 3.70))),
                               ("collider_landing_gear_1", "landing_gear", {"solid": False, "name": "landing_gear"}, C.block((0.42, 0.0, -1.76), (1.65, 1.02, -1.04))), ("collider_landing_gear_2", "landing_gear", {"solid": False, "name": "landing_gear"}, C.block((-1.65, 0.0, -1.76), (-0.42, 1.02, -1.04)))):
        Q.child(m, n, parent, extras=B.ROLE("collider", **HIDDEN, combinedassault=keys))
        C.solid(m, n, c)
    for n, keys, a, b in (("hit_engine_1", {"system": "engine", "side": "left"}, (0.10, 2.80, 0.55), (0.68, 3.36, 2.20)), ("hit_engine_2", {"system": "engine", "side": "right"}, (-0.68, 2.80, 0.55), (-0.10, 3.36, 2.20)),
                          ("hit_fuel_1", {"system": "fuel", "unit": "AFT"}, (-0.72, 1.35, -2.10), (0.72, 2.55, -1.05)), ("hit_fuel_2", {"system": "fuel", "unit": "FWD"}, (-0.60, 0.785, 1.05), (0.60, 0.865, 2.25)),
                          ("hit_ammo_1", {"system": "ammo"}, (-0.25, 0.70, 5.12), (0.25, 1.05, 5.50))):
        Q.child(m, n, extras={**HIDDEN, "combinedassaultRole": "hit", "combinedassault": keys})
        C.solid(m, n, C.block(a, b))


def assemble(work, info, shape):
    raw = os.path.join(work, "source.glb")
    with open(raw, "wb") as f:
        f.write(subprocess.run(["git", "show", SOURCE + ":src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/aircraft/mi24/mi24.glb"], cwd=P.ROOT, check=True, capture_output=True).stdout)
    m = Z.Model(raw)
    doc = m.doc
    doc["nodes"] = [{k: v for k, v in doc["nodes"][0].items() if k in ("name", "extras")}]
    doc["animations"] = []
    tex = {"baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 1.0}
    doc.update(images=[{"mimeType": "image/png", "name": NAME, "extras": {"resourceLocation": SHEET}}], samplers=[{"magFilter": 9728, "minFilter": 9728}], textures=[{"sampler": 0, "source": 0}])
    doc["materials"] = [{"name": k, "alphaMode": "MASK", "alphaCutoff": 0.5, "pbrMetallicRoughness": dict(tex)} for k in ("paint", "paint_armor:cockpit_side", "interior_decor")]
    doc["materials"] += [{"name": k, "alphaMode": "BLEND", "doubleSided": True, "pbrMetallicRoughness": dict(tex)} for k in ("glass_armor:canopy", "glass_armor:window")]
    for name in info["screens"]:
        doc["materials"].append({"name": "screen_" + name, "doubleSided": True, "alphaMode": "OPAQUE", "extras": {"textureSlot": "screen_" + name}, "pbrMetallicRoughness": {"baseColorFactor": [0.02, 0.02, 0.02, 1], "metallicFactor": 0, "roughnessFactor": 0.5}})
    m.index = {o["name"]: i for i, o in enumerate(doc["nodes"])}
    m.worlds, m.names = Z.worlds_of(doc), [q["name"] for q in doc["materials"]]
    role = B.ROLE

    def at(name, q, parent=None, base=(0, 0, 0), **extras):
        Q.child(m, name, parent, translation=[float(a - b) for a, b in zip(q, base)], **({"extras": extras} if extras else {}))

    def under(name, parent, p):
        Q.child(m, name, parent)
        w = np.linalg.inv(m.worlds[name][1])
        doc["nodes"][m.index[name]]["translation"] = [float(c) for c in (w @ np.array((*p, 1.0)))[:3]]
    for name in ("body", "interior", "glass"):
        Q.child(m, name)
    piv = info["pivots"]
    for name, q in piv.items():
        at(name, q)
    at("rotor", shape["hub"], combinedassault={"system": "rotor"})
    at("tail_rotor", shape["tail_hub"], combinedassault={"system": "tail_rotor"})

    # doors
    flip = lambda q, s: (s * q[0], q[1], q[2])
    hand = info["handles"]
    q, tilt = info["canopy_hinge"], math.atan(-info["canopy_drop"]) / 2
    at("gunner_canopy", q, **role("part", "gunner_canopy"))
    doc["nodes"][m.index["gunner_canopy"]]["rotation"] = [math.sin(tilt), 0.0, 0.0, math.cos(tilt)]
    Q.child(m, "gunner_canopy_lid", "gunner_canopy")
    M.turn(m, "gunner_canopy", "gunner_canopy_lid", (2, 82, 0.0, 1.4, 1.4))
    at("pilot_door", info["door_hinge"], **role("part", "pilot_door"))
    Q.child(m, "pilot_door_lid", "pilot_door")
    M.turn(m, "pilot_door", "pilot_door_lid", (1, 78, 0.0, 1.2, 1.2))
    up, low = info["cabin_hinges"]
    for e, s in (("l", 1), ("r", -1)):
        part = "cabin_door_" + e
        at(part, flip(up, s), **role("part", part))
        Q.child(m, part + "_lid", part)
        M.turn(m, part, part + "_lid", (2, s * 104, 0.0, 1.3, 1.9))
        at("cabin_step_" + e, flip(low, s))
        M.turn(m, part, "cabin_step_" + e, (2, s * -142, 0.4, 1.9, 1.9))
        for tail in ("", "_in"):
            under("handle_" + part + tail, part + "_lid", flip(hand["cabin_door" + tail], s))
        at("enter_" + part, flip((0.800, 1.750, 1.000), s))
        at("socket_dismount_" + part, flip((2.050, 0.100, 1.000), s), **role("dismount", part, **HIDDEN))
    m.worlds = Z.worlds_of(doc)
    for part, enter, out in (("gunner_canopy", (0.560, 1.700, 4.500), (1.750, 0.100, 4.400)), ("pilot_door", (-0.700, 1.980, 3.080), (-1.850, 0.100, 2.900))):
        for tail in ("", "_in"):
            under("handle_" + part + tail, part + "_lid", hand[part + tail])
        at("enter_" + part, enter)
        at("socket_dismount_" + part, out, **role("dismount", part, **HIDDEN))

    # landing gear: legs first, the doors shut behind them
    at("landing_gear", (0, 0, 0), **role("part", "landing_gear"))
    sys_ = lambda **kw: {"combinedassault": kw}
    p, w = shape["nose"]
    at("gear_nose", p)
    for i, s in enumerate((1, -1)):
        at("gear_nose_wheel%d" % i, flip(w, s), "gear_nose", p, **sys_(system="wheel"))
    M.turn(m, "landing_gear", "gear_nose", (0, 52, 0.0, 1.1, 1.6))
    p, w = shape["main"]
    for e, s, side in (("l", 1, "left"), ("r", -1, "right")):
        g, f = "gear_" + e, "gear_%s_fold" % e
        at(g, flip(p, s))
        at(f, flip(p, s), g, flip(p, s))
        at(f + "_wheel0", flip(w, s), f, flip(p, s), **sys_(system="wheel", side=side))
        M.turn(m, "landing_gear", g, (1, s * 93, 0.0, 1.1, 1.6))
        M.turn(m, "landing_gear", f, (2, s * 60, 0.0, 0.8, 1.6))
        at("gear_door_" + e, flip(info["gear_door_hinge"], s))
        M.turn(m, "landing_gear", "gear_door_" + e, (2, s * -shape["door_open"], 0.8, 1.6, 1.6))

    # weapons
    g, e = shape["gun"], shape["sight"]
    at("gun", g, **role("part", "gun", combinedassault={"system": "barrel", "y_rot_min": -60, "y_rot_max": 60}))
    at("gun_up", g, "gun", g, **role("pitch", "gun", combinedassault={"x_rot_min": -10, "x_rot_max": 60}))
    at("socket_bolt_gun_0", (g[0], g[1], shape["muzzle"]), "gun_up", g, **role("bolt", "gun", **HIDDEN, combinedassault={"index": 0}))
    at("sighting_system", e, **role("part", "sighting_system", combinedassault={"x_rot_min": -13, "x_rot_max": 45, "y_rot_min": -90, "y_rot_max": 90}))
    at("socket_sight_sighting_system", e, **role("sight", "sighting_system", **HIDDEN))
    at("socket_bolt_sighting_system_0", e, **role("bolt", "sighting_system", **HIDDEN, combinedassault={"index": 0}))
    tubes, pods, z1, zp = shape["tubes"], shape["pods"], shape["tube_z"], shape["pod_z"]
    pair = lambda rows, z: [(s * x, y, z) for x, y in rows for s in (1, -1)]
    for part, bolts in (("missile", pair(tubes, z1 + 0.05)), ("rocket", pair(pods, zp + 0.05)), ("decoy_flare", [(0.600, 2.000, -4.960), (-0.600, 2.000, -4.960)])):
        c = (0.0, bolts[0][1], bolts[0][2])
        at(part, c, **role("part", part))
        at(part + "_barrel", c, part, c, **role("pitch", part, combinedassault={"system": "barrel"}))
        for i, q in enumerate(bolts):
            at("socket_bolt_%s_%d" % (part, i), q, **role("bolt", part, **HIDDEN, combinedassault={"index": i}))
    for i, q in enumerate(pair(tubes, z1)):
        at("missile%d" % i, q)

    # riders
    turn = lambda deg, axis: [math.sin(math.radians(deg) / 2) if k == axis else 0.0 for k in range(3)] + [math.cos(math.radians(deg) / 2)]
    seats = [("sighting_system", shape["pilot"], 0), ("seat2", shape["gunner"], 0)] + [("seat%d" % (3 + i), q, 90 if q[0] > 0 else -90) for i, q in enumerate(shape["troop"])]
    for part, q, yaw in seats:
        for kind in ("seat", "view"):
            Q.child(m, "socket_%s_%s" % (kind, part), translation=list(q), rotation=turn(yaw, 1), extras=role(kind, part, **HIDDEN))
    limb = lambda part, kind, side: role(kind, part, **HIDDEN, combinedassault={kind: side})
    x, y, z = shape["pilot"]
    b = piv["stick"]
    at("hand_stick", (b[0], b[1] + 0.640, b[2] - 0.075), "stick", b, **limb("sighting_system", "hand", "right"))
    b = piv["collective"]
    at("hand_collective", (b[0], b[1] + 0.215, b[2] + 0.400), "collective", b, **limb("sighting_system", "hand", "left"))
    for name, o, side in (("pedal_l", 0.115, "left"), ("pedal_r", -0.115, "right")):
        at("foot_" + name, (x + o, 1.270, 3.735), name, piv[name], **limb("sighting_system", "foot", side))
    for s, side in ((1, "left"), (-1, "right")):
        at("hand_gunner_" + side, (s * 0.150, 1.260, 4.960), **limb("seat2", "hand", side))
        at("foot_gunner_" + side, (s * 0.120, 0.790, 4.960), **limb("seat2", "foot", side))

    at("socket_camera", (0, 6.0, 0), combinedassaultRole="camera", **HIDDEN)
    at("socket_camera_zoomed", (0, 7.0, 0), combinedassaultRole="camera_zoomed", **HIDDEN)
    at("socket_center_of_mass", (0.0, 1.902, 0.591), combinedassaultRole="center_of_mass", **HIDDEN)
    at("socket_pivot", (0.0, 1.900, 0.0), combinedassaultRole="pivot", **HIDDEN)
    at("socket_hitch_cargo_hook", (0.0, 0.640, -0.380), **role("hitch", "cargo_hook", **HIDDEN))
    for name, q, r, extra in (("search", (0.260, 0.700, 3.860), turn(20, 0), {"kind": "search"}), ("nav_l", (3.330, 1.895, -0.980), turn(70, 1), {"kind": "nav", "color": "#ff1a1a"}),
                              ("nav_r", (-3.330, 1.895, -0.980), turn(-70, 1), {"kind": "nav", "color": "#1aff40"}), ("nav_tail", (0.0, 4.780, -12.170), [0.0, 1.0, 0.0, 0.0], {"kind": "nav"})):
        Q.child(m, "socket_light_" + name, translation=list(q), rotation=r, extras={"combinedassaultRole": "light", "combinedassault": extra, **HIDDEN})
    m.worlds = Z.worlds_of(doc)

    data = np.load(os.path.join(work, "mesh.npz"))
    with open(os.path.join(work, "parts.json")) as f:
        parts = json.load(f)
    parts = parts if isinstance(parts, dict) else dict(enumerate(parts))
    asm_of = {int(k): v["asm"] for k, v in parts.items()}
    size, tall = info["sheet"]
    alias = {k: k + "_lid" for k in ("gunner_canopy", "pilot_door", "cabin_door_l", "cabin_door_r")}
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
                    for a, b in ((q["mid"], q["uvm"]), (q["fan"][i + 1], q["uvs"][i + 1]), (q["fan"][i], q["uvs"][i])):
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


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    with open(os.path.join(args.work, "outer.json")) as f:
        info = json.load(f)
    P.Canvas = U.Canvas = Canvas
    U.RUST, U.DUST = np.array((62, 62, 58), np.float32), np.array((128, 124, 112), np.float32)
    texture = os.path.join(args.out or os.path.join(P.PACK, "textures/aircraft", NAME), NAME + ".png")
    path = os.path.join(args.out or os.path.join(P.PACK, "models/aircraft", NAME), NAME + ".glb")
    for q in (texture, path):
        os.makedirs(os.path.dirname(q), exist_ok=True)
    sheet, mask = painted(args.work, args.font, info)
    Image.fromarray(sheet, "RGBA").save(texture, optimize=True)
    Image.fromarray(mask, "RGBA").save(texture[:-4] + "_paint.png", optimize=True)
    m = assemble(args.work, info, info["shape"])
    P.glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    rotor_blades.split(path)
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    if not args.out:
        subprocess.run([sys.executable, os.path.join(P.ROOT, "tools/damage_textures.py"), os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

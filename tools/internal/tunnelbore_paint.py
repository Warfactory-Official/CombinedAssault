#!/usr/bin/env python3
"""Paint the Tunnel Bore built by model_tunnelbore.py; write its GLB, sheet, track link.

    python3 tools/internal/tunnelbore_paint.py <work dir> [--out dir] [--font file.ttf]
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
import truck_paint as Q  # noqa: E402
import ural_paint as U  # noqa: E402
from truck_paint import S, mix, shade  # noqa: E402

NAME = "tunnelbore"
SHEET = "combinedassault:textures/ground/tunnelbore/tunnelbore.png"
STEEL = (150, 147, 138)
INSIDE = ("interior", "door_l_in", "tiller", "pedal")
ROLE = lambda role, part=None, **kw: {"combinedassaultRole": role, **({"combinedassaultInterface": part} if part else {}), **kw}


class Canvas(U.Canvas):

    def at1(self, u, v):
        return self.at([(u, v)])[0]

    def field(self, u0, v0, u1, v1, c=None, k=0.62):
        """Pressed panel or door: dark joint, lit lower edge."""
        c = c or self.spec["c"]
        q = self.at([(u0, v0), (u1, v0), (u1, v1), (u0, v1)])
        self.line(q + q[:1], shade(c, k), S * 2.2)
        self.line([(q[0][0], q[0][1] - 0.007), (q[1][0], q[1][1] - 0.007)], shade(c, 1.22), S * 1.2)

    def screws(self, pts, r=0.010):
        for u, v in pts:
            self.bolt(*self.at1(u, v), r)

    def chips(self, n, r=0.02, c=STEEL, k=0.8):
        """Paint knocked off to the metal."""
        for _ in range(int(n)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            a, w = self.rng.random() * math.pi, r * (0.3 + self.rng.random())
            pts = [(u + math.cos(a + t) * w * (0.5 + 0.7 * self.rng.random()), v + math.sin(a + t) * w * (0.4 + 0.5 * self.rng.random())) for t in np.linspace(0, 2 * math.pi, 7)[:-1]]
            self.poly(pts, mix(self.spec["c"], c, k * (0.6 + 0.4 * self.rng.random())))

    # head

    def d_cut_face(self):
        c = self.spec["c"]
        o = self.at1(0, 0)
        for r in (0.40, 0.62, 0.86, 1.08):
            self.line([(o[0] + r * math.cos(a), o[1] + r * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 73)], shade(c, 0.74), S * 1.3)
        for k in range(6):
            a = (k + 0.5) * math.pi / 3
            for s in (1, -1):
                b = a + s * 0.27
                self.line([(o[0] + r * math.cos(b + s * 0.10 * (0.5 / r)), o[1] + r * math.sin(b + s * 0.10 * (0.5 / r))) for r in (0.40, 1.10)], shade(c, 0.68), S * 1.6)
        # scoured by the rock along the way it turns
        for _ in range(900):
            r, a = 1.12 * math.sqrt(self.rng.random()), 2 * math.pi * self.rng.random()
            w = (0.03 + 0.16 * self.rng.random()) / max(r, 0.2)
            pts = [(o[0] + r * math.cos(a + w * t), o[1] + r * math.sin(a + w * t)) for t in (0, 0.33, 0.66, 1)]
            self.line(pts, mix(c, STEEL if self.rng.random() < 0.65 else (96, 84, 68), 0.45 + 0.5 * self.rng.random()), S * (0.8 + 2.6 * self.rng.random()))
        self.chips(240, 0.030)

    def d_cut_rim(self):
        self.scuffs(90, 0.12, 1.35, 0.72)

    def d_hub_cone(self):
        c = self.spec["c"]
        for u, _ in self.around(0.38):
            self.line([(u, -self.H * 0.42), (u, self.H * 0.42)], shade(c, 0.66), S * 1.6)
        self.scuffs(30, 0.06, 1.4, 0.75)

    def d_shield_skin(self):
        c = self.spec["c"]
        for u, w in self.around(self.W / 8):
            self.line([(u, -self.H * 0.5), (u, self.H * 0.5)], shade(c, 0.60), S * 1.8)
            for q in (-0.22, 0.0, 0.22):
                for d in (-0.030, 0.030):
                    self.bolt(u + d, self.H * q, 0.010)
        self.chips(170, 0.022)
        self.scuffs(120, 0.16, 1.12, 0.80)

    def d_bulkhead(self):
        c = self.spec["c"]
        for r in (0.79, 1.06):
            for k in range(36):
                a = 2 * math.pi * (k + 0.5) / 36
                self.bolt(r * math.cos(a), r * math.sin(a), 0.012)
        self.line([(0.755 * math.cos(a), 0.755 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 61)], shade(c, 0.6), S * 2)

    def d_bearing(self):
        for u, _ in self.around(0.115):
            self.bolt(u, self.H * 0.20, 0.014)
            self.bolt(u, -self.H * 0.02, 0.012)
        self.mottle(60, 0.02, 0.82, 1.15)

    def d_motor_fins(self):
        c = self.spec["c"]
        for u, _ in self.around(0.026):
            self.line([(u, -self.H * 0.22), (u, self.H * 0.24)], shade(c, 0.55), S * 1.8)
            self.line([(u + 0.006, -self.H * 0.22), (u + 0.006, self.H * 0.24)], shade(c, 1.25), S)

    # frame

    def d_tub(self):
        self.scuffs(60, 0.12, 1.16, 0.80)
        self.d_edgebolts(0.045, 0.24, 0.013)

    def d_tread(self):
        c = self.spec["c"]
        p = 0.052
        for j in range(int(self.H / p) + 1):
            for i in range(int(self.W / p) + 1):
                u, v = -self.W / 2 + p * (i + 0.5 * (j % 2)), -self.H / 2 + p * j
                s = 1 if (i + j) % 2 else -1
                self.line([(u - 0.013, v - s * 0.013), (u + 0.013, v + s * 0.013)], shade(c, 1.32), S * 1.6)
                self.line([(u - 0.011, v - s * 0.013 - 0.005), (u + 0.015, v + s * 0.013 - 0.005)], shade(c, 0.66), S)
        for _ in range(int(16 * self.W * self.H)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.circle(u, v, 0.012 + 0.03 * self.rng.random(), fill=mix(c, (112, 96, 74), 0.35))

    def d_deck_edge(self):
        self.d_edgebolts(0.030, 0.30, 0.010)
        self.chips(10 + 12 * self.W, 0.014)

    def d_track_beam(self):
        self.d_edgebolts(0.035, 0.22, 0.011)
        self.chips(26, 0.022)
        self.scuffs(40, 0.10, 1.10, 0.74)

    def d_sprocket_face(self):
        c = self.spec["c"]
        for u, _ in self.around(self.W / 8):
            self.circle(u, -self.H * 0.06, 0.016, fill=shade(c, 0.34), outline=shade(c, 1.2))
            self.bolt(u + self.W / 16, self.H * 0.26, 0.009)
        self.chips(30, 0.014)

    def d_shoe(self):
        self.scuffs(16, 0.05, 1.35, 0.72)
        if self.W > 0.25:
            for s in (-1, 1):
                for q in (-0.030, 0.030):
                    self.bolt(s * 0.100, q, 0.010)

    # power pack

    def d_pack_side(self):
        c = self.spec["c"]
        for z0 in (-0.660, -1.310):
            self.field(z0 - 0.280, 0.520, z0 + 0.280, 1.190)
            u, v = self.at1(z0, 0.846)
            self.rect(u, v, 0.420, 0.440, fill=shade(c, 0.34))
            self.screws([(z0 + a, b) for a in (-0.250, 0.250) for b in (0.550, 1.160)], 0.009)
        self.chips(46, 0.018)
        self.scuffs(26, 0.10, 1.12, 0.82)

    def d_pack_top(self):
        self.field(-0.020, -1.600, 1.020, -0.380)
        self.screws([(a, b) for a in (0.02, 0.50, 0.98) for b in (-1.56, -0.42)], 0.010)
        self.chips(26, 0.018)

    def d_pack_rear(self):
        self.field(-0.760, 0.625, 0.760, 1.265)
        self.screws([(s * a, b) for s in (1, -1) for a, b in ((1.09, 0.72), (1.09, 1.18), (0.86, 1.18), (0.83, 0.90))], 0.012)
        self.chips(40, 0.018)

    def d_pack_front(self):
        self.field(-1.050, 0.540, -0.060, 1.200)
        self.field(0.060, 0.540, 1.050, 1.200)

    def d_radiator(self):
        c = self.spec["c"]
        self.circle(0, 0, 0.27, fill=shade(c, 0.5), outline=shade(c, 1.7), width=S * 2)
        for k in range(7):
            a = 2 * math.pi * k / 7
            self.poly([(0.06 * math.cos(a), 0.06 * math.sin(a)), (0.255 * math.cos(a + 0.10), 0.255 * math.sin(a + 0.10)), (0.255 * math.cos(a + 0.52), 0.255 * math.sin(a + 0.52))], shade(c, 1.45))
        self.circle(0, 0, 0.07, fill=shade(c, 1.9), outline=shade(c, 0.6))
        for k in range(int(self.W / 0.030)):
            u = -self.W / 2 + 0.030 * k
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.75), S)

    def d_hazard(self):
        if self.W < 0.5:
            return
        h, p = self.H / 2, 0.150
        for k in range(-int(self.W / p) - 2, int(self.W / p) + 3):
            u = k * p * 1.0
            self.poly([(u, -h), (u + p / 2, -h), (u + p / 2 + 2 * h, h), (u + 2 * h, h)], (36, 36, 35))
        self.chips(26, 0.014)

    def d_tail_bore(self):
        """Tail and stop lamp, reversing lamp."""
        self.rect(0, 0, self.W, self.H, fill=(26, 26, 26))
        for u, w, a, b in ((-0.18, 0.54, (194, 34, 26), (120, 16, 14)), (0.30, 0.32, (222, 220, 212), (164, 164, 156))):
            self.gradient(self.W * u, 0, self.W * w, self.H * 0.74, a, b, 10)
            for k in range(6):
                v = self.H * (-0.32 + 0.64 * k / 5)
                self.line([(self.W * (u - w / 2), v), (self.W * (u + w / 2), v)], shade(b, 0.85), S * 0.8)

    def d_scrubber(self):
        c = self.spec["c"]
        if self.H > 0.5:
            for q in (-0.30, 0.30):
                self.rect(0, self.H * q, self.W, 0.030, fill=shade(c, 0.55), outline=shade(c, 1.2))
        self.scuffs(260, 0.05, 1.28, 0.74)
        self.mottle(120, 0.006, 0.80, 1.22)

    def d_canister(self):
        for q in (-0.24, 0.20):
            self.rect(0, self.H * q, self.W, self.H * 0.045, fill=shade(self.spec["c"], 0.55))

    # muck

    def d_hopper_side(self):
        c = self.spec["c"]
        self.scuffs(90, 0.12, 1.14, 0.80)
        self.chips(120, 0.026)
        for _ in range(60):                                    # spill down from the rim
            u, h = (self.rng.random() - 0.5) * self.W, self.H * (0.15 + 0.55 * self.rng.random())
            self.line([(u, self.H / 2), (u + 0.01, self.H / 2 - h)], mix(c, (120, 104, 82), 0.45), S * (1 + 3 * self.rng.random()))

    def d_worn_steel(self):
        self.scuffs(200, 0.14, 1.35, 0.72)

    def d_muck(self):
        c = self.spec["c"]
        for _ in range(900):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            r, k = 0.010 + 0.034 * self.rng.random() ** 2, 0.66 + 0.66 * self.rng.random()
            t = 2 * math.pi * self.rng.random()
            pts = [(u + r * math.cos(t + a) * (0.7 + 0.5 * self.rng.random()), v + r * math.sin(t + a) * (0.7 + 0.5 * self.rng.random())) for a in np.linspace(0, 2 * math.pi, 7)[:-1]]
            self.poly([(a + 0.004, b - 0.006) for a, b in pts], shade(c, 0.42))
            self.poly(pts, shade(c, k))

    def d_belt(self):
        c = self.spec["c"]
        if min(self.W, self.H) < 0.2:
            return
        long = self.W > self.H
        L, w = (self.W, self.H) if long else (self.H, self.W)
        put = lambda a, b: (a, b) if long else (b, a)
        for k in range(int(L / 0.170)):                        # chevron cleats
            t = -L / 2 + 0.170 * (k + 0.5)
            for s in (1, -1):
                self.line([put(t + 0.055, 0), put(t - 0.055, s * w * 0.40)], shade(c, 1.75), S * 3.4)
                self.line([put(t + 0.043, 0), put(t - 0.067, s * w * 0.40)], shade(c, 0.5), S * 2)
        for _ in range(500):
            a, b = (self.rng.random() - 0.5) * L, np.clip(self.rng.normal(0, 0.20), -0.45, 0.45) * w
            self.circle(*put(a, b), 0.005 + 0.016 * self.rng.random() ** 2, fill=mix((112, 104, 92), (70, 62, 52), self.rng.random()))

    def d_channel(self):
        if max(self.W, self.H) > 1:
            self.d_edgebolts(0.030, 0.42, 0.010)
        self.chips(30 * max(self.W, self.H), 0.014)

    def d_lagging(self):
        for u, _ in self.around(0.05):
            self.line([(u, -self.H / 2), (u + 0.03, self.H / 2)], shade(self.spec["c"], 0.55), S * 2)

    # deck gear

    def d_tank_bore(self):
        c = self.spec["c"]
        self.d_edgebolts(0.045, 0.20, 0.010)
        if self.W > 0.7 and self.H > 0.67:
            self.rect(self.W * 0.34, 0, 0.034, 0.300, fill=(196, 190, 150), outline=(40, 40, 38))
            self.rect(self.W * 0.34, -0.050, 0.022, 0.180, fill=(176, 122, 40))
        self.chips(24, 0.016)

    def d_cabinet(self):
        c = self.spec["c"]
        if self.W > 0.7 and self.H > 0.5:
            for s in (1, -1):
                self.field(self.cu + s * 0.200 - 0.180, self.cv - 0.280, self.cu + s * 0.200 + 0.180, self.cv + 0.270)
                self.rect(s * 0.050, 0.0, 0.020, 0.090, fill=(34, 34, 34))
                for k in range(4):
                    self.rect(s * 0.200, -0.160 - 0.022 * k, 0.200, 0.010, fill=shade(c, 0.32))
        self.chips(20, 0.014)

    def d_reel_side(self):
        c = self.spec["c"]
        for u, _ in self.around(self.W / 6):
            self.rect(u, self.H * 0.04, self.W / 6 * 0.50, 0.085, fill=(30, 30, 29), outline=shade(c, 0.6))
        self.chips(24, 0.012)

    def d_cable_wound(self):
        c = self.spec["c"]
        for k in range(int(self.H / 0.036)):
            v = -self.H / 2 + 0.036 * (k + 0.5)
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 1.7), S * 1.8)
            self.line([(-self.W / 2, v + 0.018), (self.W / 2, v + 0.018)], shade(c, 0.4), S * 2.2)

    def d_gusset(self):
        self.chips(20, 0.016)

    # cab

    def pane_line(self, loop, d=0.030):
        q = self.at(Q.H_grown([tuple(p) for p in loop], d))
        self.line(q + q[:1], shade(self.spec["c"], 0.72), S * 1.4)

    def d_cab_front(self):
        self.field(0.120, 0.700, 1.090, 1.230)
        self.screws([(a, b) for a in (0.150, 1.060) for b in (0.730, 1.200)], 0.009)
        self.chips(20, 0.014)

    def d_cab_port(self):
        self.screws([(0.525, 0.70), (0.525, 1.24), (0.525, 2.24)], 0.009)
        self.chips(14, 0.012)

    def d_cab_star(self):
        self.field(0.560, 0.700, 1.780, 1.330)
        self.screws([(a, b) for a in (0.590, 1.750) for b in (0.730, 1.300)], 0.009)
        self.chips(20, 0.014)

    def d_cab_rear(self):
        self.field(0.140, 0.700, 1.080, 1.330)
        u, v = self.at1(0.610, 1.010)
        self.d_vents(u, v, 0.480, 0.300, 8)

    def d_cab_roof(self):
        c = self.spec["c"]
        for k in range(7):
            u = self.W * (-0.39 + 0.13 * k)
            self.line([(u, -self.H * 0.40), (u, self.H * 0.40)], shade(c, 0.70), S * 3)
            self.line([(u + 0.016, -self.H * 0.40), (u + 0.016, self.H * 0.40)], shade(c, 1.18), S * 2)
        self.chips(60, 0.024)

    def d_roof_edge_b(self):
        self.chips(30, 0.012)

    def d_door_bore(self):
        c = self.spec["c"]
        self.field(0.670, 0.800, 1.720, 1.150)
        self.screws([(a, b) for a in (0.700, 1.690) for b in (0.830, 1.120)], 0.008)
        self.chips(26, 0.014)

    def d_lining(self):
        self.mottle(20, 0.006, 0.92, 1.07)

    def d_door_lining(self):
        self.field(0.680, 0.800, 1.700, 1.140)

    def d_bellows(self):
        c = self.spec["c"]
        for k in range(6):
            v = -self.H / 2 + self.H * (k + 0.5) / 6
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.45), S * 2.6)
            self.line([(-self.W / 2, v + 0.010), (self.W / 2, v + 0.010)], shade(c, 1.7), S * 1.6)

    def d_arm_top(self):
        c = self.spec["c"]
        long = self.W > self.H
        for k, col in enumerate(((60, 170, 80), (60, 170, 80), (220, 160, 50), (190, 44, 34))):
            t = -0.130 + 0.045 * k
            self.circle(*((t, 0.0) if long else (0.0, t)), 0.012, fill=col, outline=(16, 16, 16))


def lamp(x, y, z, kind, back=False, down=3.0):
    return U.lamp(x, y, z, kind, back, down)


BOXES = {
    "frame": C.block((-0.860, -0.125, -1.640), (0.860, 0.360, 2.620)),
    "deck": C.block((-1.220, 0.300, -1.660), (1.220, 0.450, 2.300)),
    "power pack": C.block((-1.160, 0.450, -1.690), (1.160, 1.320, -0.320)),
    "hopper": C.block((-1.140, 1.320, -1.620), (-0.030, 1.920, -0.400)),
    "cab": C.block((0.020, 0.450, 0.420), (1.200, 2.450, 1.920)),
    "deck gear": C.block((-1.080, 0.450, -0.180), (0.020, 1.150, 1.680)),
    "reel": C.block((0.300, 0.450, -0.300), (0.980, 1.110, 0.380)),
    "conveyor": [(-0.910, 1.780, -0.560), (-0.330, 1.780, -0.560), (-0.330, 2.170, -0.560), (-0.910, 2.170, -0.560), (-0.910, 1.310, 2.640), (-0.330, 1.310, 2.640), (-0.330, 1.600, 2.640), (-0.910, 1.600, 2.640)],
    "drive": C.block((-0.750, 0.360, 2.080), (0.750, 1.480, 2.640)),
    "shield low": C.block((-0.700, -0.220, 2.620), (0.700, 0.250, 3.420)),
    "shield": C.block((-1.190, 0.250, 2.620), (1.190, 1.510, 3.420)),
    "shield top": C.block((-0.700, 1.510, 2.620), (0.700, 1.840, 3.420)),
    "head low": C.block((-0.650, -0.230, 3.420), (0.650, 0.300, 3.700)),
    "head": C.block((-1.100, 0.300, 3.420), (1.100, 1.410, 3.450)),
    "head top": C.block((-0.650, 1.410, 3.420), (0.650, 1.990, 3.450)),
}


def assemble(work, info):
    raw = os.path.join(work, "source.glb")
    with open(raw, "wb") as f:
        f.write(subprocess.run(["git", "show", "1774da41:src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/models/ground/tunnelbore/tunnelbore.glb"], cwd=P.ROOT, check=True, capture_output=True).stdout)
    m = Z.Model(raw)
    doc = m.doc
    dig = m.corners("collider_drill") if "NORMAL" in doc["meshes"][doc["nodes"][m.index["collider_drill"]]["mesh"]]["primitives"][0]["attributes"] else None
    assert dig is None
    root = doc["nodes"][0]
    keep = next(o for o in doc["nodes"] if o["name"] == "collider_drill")
    keep["extras"]["combinedassault"]["dig"]["speed"] = 12.0
    doc["nodes"] = [{**root, "children": [1]}, keep]
    doc["scenes"] = [{"nodes": [0]}]
    doc["scene"] = 0
    doc["animations"] = []
    doc["images"] = [{"mimeType": "image/png", "name": NAME, "extras": {"resourceLocation": SHEET}}]
    tex = {"baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 1.0}
    doc["materials"] = [{"name": NAME, "alphaMode": "MASK", "alphaCutoff": 0.5, "pbrMetallicRoughness": dict(tex)}, {"name": "interior_decor", "alphaMode": "MASK", "alphaCutoff": 0.5, "pbrMetallicRoughness": dict(tex)}] + [
        {"name": "glass_armor:" + k, "alphaMode": "BLEND", "doubleSided": True, "pbrMetallicRoughness": dict(tex)} for k in ("windshield", "window")]
    doc["materials"].append({"name": "dash_decor", "doubleSided": True, "alphaMode": "OPAQUE", "extras": {"textureSlot": "screen_dash"},
                             "pbrMetallicRoughness": {"baseColorFactor": [0.02, 0.02, 0.02, 1], "metallicFactor": 0, "roughnessFactor": 0.5}})
    # accessor()/write() count on these meshes only
    m.index = {o["name"]: i for i, o in enumerate(doc["nodes"])}
    m.worlds = Z.worlds_of(doc)
    m.names = [q["name"] for q in doc["materials"]]
    hidden = {"gemrenderHidden": True}

    def at(name, q, parent=None, base=(0, 0, 0), **extras):
        Q.child(m, name, parent, translation=[float(a - b) for a, b in zip(q, base)], **({"extras": extras} if extras else {}))
    eye = info["eye"]
    for name in ("hull", "interior", "glass_windshield", "glass_side", "glass_rear"):
        Q.child(m, name)
    at("drill_bit", (0.0, info["head"][1], 0.0))
    at("conveyor_head", info["belt"])
    for e, s in (("left", 1), ("right", -1)):
        part = "suspension_" + e
        Q.child(m, part, extras=ROLE("part", part, combinedassault={"system": "track", "side": e}))
        Q.child(m, "socket_track_%s_0" % part, part, extras=ROLE("track", part, **hidden, combinedassault={"index": 0}))
        Q.child(m, "wheel_" + e, extras={"combinedassault": {"system": "track", "side": e}})
    data = np.load(os.path.join(work, "mesh.npz"))
    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    for name in built:
        if name.startswith("wheel_"):
            p = data[name + "|p"]
            at(name, (p.min(0) + p.max(0)) / 2 * (0, 1, 1) + (math.copysign(1.034, p[0, 0]), 0, 0), "_".join(name.split("_")[:2]))
    for name, q in info["pivots"].items():
        at(name, q)
    d = info["doors"]["door_l"]
    at("door_l", d, **ROLE("part", "door_l"))
    Q.child(m, "door_l_in", "door_l")
    for end, q in info["handles"]["door_l"].items():
        at("handle_door_l" + end, q, "door_l", d)
    at("socket_dismount_door_l", (2.000, -0.250, 1.100), **ROLE("dismount", "door_l", **hidden))
    at("socket_seat_drill", eye, **ROLE("seat", "drill", **hidden))
    at("socket_view_drill", eye, **ROLE("view", "drill", **hidden))
    at("socket_camera", (0.0, 3.069, 0.0), **ROLE("camera", **hidden))
    at("socket_center_of_mass", (0.0, 0.548, 0.300), **ROLE("center_of_mass", **hidden))
    limb = lambda kind, side, action=None: ROLE(kind, "drill", **hidden, combinedassault={kind: side, **({"action": action} if action else {})})
    for e, side in (("l", "left"), ("r", "right")):
        q = info["pivots"]["tiller_" + e]
        at("hand_tiller_" + e, (q[0], q[1] + 0.150, q[2] - 0.020), "tiller_" + e, q, **limb("hand", side))
    f = info["floor"]
    for name, node, act in (("foot_throttle_r", "pedal_throttle", None), ("foot_brake_r", "pedal_brake", "brake")):
        q = info["pivots"][node]
        at(name, (q[0], f + 0.110, q[2] - 0.040), node, q, **limb("foot", "right", act))
    at("foot_floor_l", (eye[0] + 0.130, f + 0.020, 1.420), **limb("foot", "left"))
    for k, x in (("l", 0.970), ("r", 0.190)):
        at("socket_light_head_" + k, (0, 0, 0))
        Q.child(m, "socket_light_head_" + k, **lamp(x, 2.395, 2.000, "head", down=9.0))
        Q.child(m, "socket_light_high_" + k, **lamp(x, 2.395, 2.000, "high", down=5.0))
    for k, s in (("l", 1), ("r", -1)):
        Q.child(m, "socket_light_brake_" + k, **lamp(s * 0.960 + 0.04, 0.740, -1.735, "brake", True))
        Q.child(m, "socket_light_reverse_" + k, **lamp(s * 0.960 - 0.07, 0.740, -1.735, "reverse", True))
    Q.child(m, "screen_dash")
    m.worlds = Z.worlds_of(doc)

    size, tall = info["sheet"]
    rows_of = lambda part: (data[part + "|p"][data[part + "|i"]], (lambda n: n / np.linalg.norm(n, axis=1, keepdims=True))(data[part + "|n"][data[part + "|i"]]), data[part + "|t"][data[part + "|i"]] * (1.0, size / tall))
    for name in built:
        if "@" in name or name == "track_link":
            continue
        rows = {}
        for part in [name] + [b for b in built if b == name + "@glass"]:
            rows["glass_armor:windshield" if part == "glass_windshield" else "glass_armor:window" if "glass" in part else "interior_decor" if part.startswith(INSIDE) else NAME] = rows_of(part)
        m.write(name, rows)
    for name, quads in info["screens"].items():
        pos, nrm, uv = [], [], []
        for q in quads:
            u0, v0, u1, v1 = q["uv"]
            c, t = q["at"], [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
            for i in (0, 3, 2, 0, 2, 1):
                pos.append(c[i]), nrm.append(q["n"]), uv.append(t[i])
        m.write("screen_" + name, {name + "_decor": (np.array(pos), np.array(nrm), np.array(uv))})
    loop = np.array(info["track"])
    for e, s in (("left", 1), ("right", -1)):
        p = (loop * (s, 1, 1)).astype("<f4")
        k = len(p)
        idx = np.array([(0, i, i + 1) for i in range(1, k - 1)], "<u2").reshape(-1, 1)
        doc["meshes"].append({"name": "track_" + e, "primitives": [{"attributes": {"POSITION": m.accessor(p, 5126, "VEC3", 34962, True)}, "indices": m.accessor(idx, 5123, "SCALAR", 34963)}]})
        doc["nodes"][m.index["socket_track_suspension_%s_0" % e]]["mesh"] = len(doc["meshes"]) - 1
    for k, (name, c) in enumerate(BOXES.items()):
        node = "collider_body_%d" % k
        Q.child(m, node, extras=ROLE("collider", **hidden, combinedassault={"name": name, **({"main": True} if name == "frame" else {})}))
        C.solid(m, node, c)
    Q.swing(m, "door_l", -72)
    doc["samplers"] = [{"magFilter": 9728, "minFilter": 9728}]
    doc["textures"] = [{"sampler": 0, "source": 0}]
    Q.tidy(m)
    return m, rows_of("track_link")


def link(path, rows, work):
    """Own file on the vehicle's sheet."""
    m = Z.Model(os.path.join(work, "source.glb"))
    doc = m.doc
    doc.update(nodes=[{"name": "link"}], scenes=[{"nodes": [0]}], scene=0, animations=[], images=[{"mimeType": "image/png", "name": NAME, "extras": {"resourceLocation": SHEET}}],
               samplers=[{"magFilter": 9728, "minFilter": 9728}], textures=[{"sampler": 0, "source": 0}],
               materials=[{"name": NAME, "alphaMode": "MASK", "alphaCutoff": 0.5, "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 1.0}}])
    m.index, m.names, m.worlds = {"link": 0}, [NAME], Z.worlds_of(doc)
    m.write("link", {NAME: rows})
    Q.tidy(m)
    P.glb.write(path, doc, P.repack(doc, bytes(m.blob)))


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
    P.Canvas = U.Canvas = Canvas
    sheet = U.painted(args.work, args.font, info)
    m, rows = assemble(args.work, info)
    path = os.path.join(folder, NAME + ".glb")
    P.glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    link(os.path.join(args.out or os.path.join(P.PACK, "models/effect"), NAME + "_track_link.glb"), rows, args.work)
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), path, os.path.getsize(path)))
    Image.fromarray(sheet, "RGBA").save(texture, optimize=True)
    if not args.out:
        subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"), os.path.relpath(texture, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

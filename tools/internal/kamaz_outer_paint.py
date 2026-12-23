#!/usr/bin/env python3
"""Paint the bodies built by kamaz_outer.py and put them round the finished cab.

    python3 tools/internal/kamaz_outer_paint.py <work dir> [--out dir] [--font file.ttf]
"""
import argparse
import copy
import json
import os
import subprocess
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_kamaz_paint as Z  # noqa: E402
import interior_m1a2_paint as P  # noqa: E402
import truck_paint as Q  # noqa: E402
import ural_paint as U  # noqa: E402
from truck_paint import S, shade  # noqa: E402

SOURCE = "0b216415"        # its cab interior is kept
REL = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault/"


class Canvas(U.Canvas):

    def press(self, pts, r=1.0):
        """Closed pressed line, lit from above."""
        q = self.at(list(pts) + [pts[0]])
        self.line(q, shade(self.spec["c"], 0.60), S * 2.0 * r)
        self.line([(u + 0.006, v - 0.006) for u, v in q], shade(self.spec["c"], 1.20), S * 1.2 * r)

    def rivets(self, pts, r=0.008):
        for u, v in self.at(pts):
            self.circle(u, v, r, fill=shade(self.spec["c"], 0.60), outline=shade(self.spec["c"], 1.22))

    @staticmethod
    def frame(a, b, c, d):
        return [(a, b), (c, b), (c, d), (a, d)]

    def d_kamaz_front(self):
        c = self.spec["c"]
        self.press(self.frame(-0.950, 1.715, 0.950, 2.165))
        self.press(self.frame(-0.960, 1.290, 0.960, 1.690))
        for s in (1, -1):
            self.line(self.at([(s * 1.000, 1.262), (s * 1.000, 2.215)]), shade(c, 0.45), S * 2.4)
            for y in (1.345, 1.415, 1.485, 1.555, 1.625):
                self.line(self.at([(s * 1.030, y), (s * 1.330, y)]), shade(c, 0.58), S * 2.6)
                self.line(self.at([(s * 1.030, y - 0.012), (s * 1.330, y - 0.012)]), shade(c, 1.22), S * 1.6)
            self.rivets([(s * 0.905, 2.120), (s * 0.905, 1.755), (s * 0.925, 1.655), (s * 0.925, 1.315), (s * 1.060, 1.700), (s * 1.060, 2.150)])
        self.press(self.frame(-0.670, 1.312, 0.670, 1.594), 0.8)

    def d_vent_slots(self):
        c = self.spec["c"]
        for k in range(14):
            u = self.W * ((k + 0.5) / 14 - 0.5) * 0.94
            self.rect(u, 0, 0.0125, self.H * 0.72, fill=(20, 21, 19), outline=shade(c, 0.72))

    def d_kamaz_flank(self):
        c = self.spec["c"]
        for k in range(17):
            y = 1.640 + 0.070 * k
            if not 2.03 < y < 2.12:
                self.line(self.at([(2.060, y), (2.330, y)]), shade(c, 0.62), S * 2.4)
                self.line(self.at([(2.060, y - 0.011), (2.330, y - 0.011)]), shade(c, 1.18), S * 1.4)
        self.rivets([(2.365, y) for y in np.arange(1.65, 2.85, 0.15)], 0.006)

    def d_kamaz_door(self, m):
        c = self.spec["c"]
        pane = Q.H_grown([tuple(p) for p in m["pane"]], 0.032)
        self.press(pane, 0.8)
        self.crease([(2.41, 2.165), (3.46, 2.165)], 0.14)
        self.crease([(2.41, 2.140), (3.46, 2.140)], -0.10)
        self.crease([(2.41, 1.690), (3.46, 1.690)], 0.10)
        self.crease([(2.41, 1.672), (3.46, 1.672)], -0.08)
        self.rivets([(3.200, 1.300), (3.420, 1.300), (3.420, 1.940), (2.440, 1.640)], 0.007)

    def d_kamaz_back(self):
        for a, b in ((-1.06, -0.40), (-0.33, 0.33), (0.40, 1.06)):
            self.press(self.frame(a, 2.20, b, 2.80))
            self.press(self.frame(a, 1.62, b, 1.98))
        self.rivets([(x, y) for x in np.arange(-1.10, 1.11, 0.20) for y in (2.09, 2.85)], 0.007)

    def d_kamaz_roof(self):
        for x in (-0.86, -0.50, 0.62, 0.90):
            self.crease([(x, 1.98), (x, 3.12)], 0.10)
            self.crease([(x + 0.03, 1.98), (x + 0.03, 3.12)], -0.09)

    def d_hatch_ribs(self):
        self.crease([(-self.W * 0.45, 0), (self.W * 0.45, 0)], -0.12)

    def d_wing(self):
        self.crease([(-self.W * 0.5, -self.H * 0.30), (self.W * 0.5, -self.H * 0.30)], 0.14)

    def d_kamaz_bumper(self):
        c = self.spec["c"]
        self.press(self.frame(-0.30, 0.985, 0.30, 1.150))
        for s in (1, -1):
            self.press(self.frame(s * 0.400, 0.985, s * 0.700, 1.150))
            u, v = self.at([(s * 0.550, 1.068)])[0]
            self.rect(u, v, 0.215, 0.095, fill=(12, 12, 12), outline=shade(c, 1.5), width=S * 1.6)
        self.rivets([(x, y) for x in (-1.02, -0.35, 0.35, 1.02) for y in (0.972, 1.163)], 0.009)

    def d_planks(self, pitch):
        c = self.spec["c"]
        n = int(round(self.W / pitch))
        for k in range(n):
            u = -self.W / 2 + self.W * (k + 0.5) / n
            self.rect(u, 0, self.W / n, self.H, fill=shade(c, 0.93 + 0.13 * self.rng.random()))
            for _ in range(5):
                q = u + (self.rng.random() - 0.5) * self.W / n * 0.8
                self.line([(q, -self.H / 2), (q, self.H / 2)], shade(c, 0.88 + 0.08 * self.rng.random()), S * 0.8)
            self.line([(u + self.W / n / 2, -self.H / 2), (u + self.W / n / 2, self.H / 2)], shade(c, 0.48), S * 2.0)
            for q in np.linspace(-0.47, 0.47, 7):
                self.circle(u, self.H * q, 0.009, fill=shade(c, 0.62), outline=shade(c, 1.2))

    def cloth(self, count):
        """Folds: soft light and dark pairs hanging down."""
        c = self.spec["c"]
        for _ in range(count):
            u, v = (self.rng.random() - 0.5) * self.W, (self.rng.random() - 0.5) * self.H
            w, h = (self.rng.random() - 0.5) * 0.12, 0.10 + 0.25 * self.rng.random()
            self.line([(u, v), (u + w, v + h)], shade(c, 0.93), S * 3)
            self.line([(u + 0.014, v), (u + w + 0.014, v + h)], shade(c, 1.06), S * 3)

    def d_tilt_side(self):
        """v runs along the truck, u round the section."""
        c = self.spec["c"]
        for k in range(5):
            v = self.H * (k / 4 - 0.5) * 0.985
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.70), S * 2.2)
            self.line([(-self.W / 2, v + 0.022), (self.W / 2, v + 0.022)], shade(c, 1.12), S * 1.6)
        for s in (1, -1):
            u = s * (self.W / 2 - 0.075)
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.72), S * 1.8)
            for v in np.arange(-self.H / 2 + 0.15, self.H / 2, 0.30):
                self.circle(s * (self.W / 2 - 0.036), v, 0.014, fill=(30, 30, 26), outline=(150, 146, 120))
            u = s * (self.W / 2 - 1.10)
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.82), S * 1.6)

    def d_tilt_end(self):
        c = self.spec["c"]
        for s in (1, -1):
            self.line(self.at([(s * 1.090, 1.985), (s * 1.090, 3.40)]), shade(c, 0.72), S * 1.8)
            self.line(self.at([(s * 0.42, 2.0), (s * 0.42, 3.64)]), shade(c, 0.80), S * 1.6)
        self.cloth(14)

    def d_roll(self):
        for q in (-0.2, 0.15):
            self.line([(-self.W / 2, self.H * q), (self.W / 2, self.H * q)], shade(self.spec["c"], 0.7), S * 1.6)

    def d_tank_shell(self):
        c = self.spec["c"]
        for q in (-0.33, 0.0, 0.33):
            v = self.H * q
            self.line([(-self.W / 2, v), (self.W / 2, v)], shade(c, 0.74), S * 1.8)
            self.line([(-self.W / 2, v + 0.010), (self.W / 2, v + 0.010)], shade(c, 1.14), S * 1.4)

    def d_locker_doors(self, count):
        c, w = self.spec["c"], self.W / count
        for k in range(count):
            u = -self.W / 2 + w * (k + 0.5)
            q = [(u - w * 0.46, -self.H * 0.40), (u + w * 0.46, -self.H * 0.40), (u + w * 0.46, self.H * 0.40), (u - w * 0.46, self.H * 0.40)]
            self.line(q + q[:1], shade(c, 0.50), S * 2.4)
            self.line([(a + 0.006, b - 0.006) for a, b in q + q[:1]], shade(c, 1.18), S * 1.2)
            for s in (1, -1):
                self.rect(u + s * w * 0.30, self.H * 0.40, 0.080, 0.030, fill=shade(c, 0.72), outline=shade(c, 0.5))
            self.rect(u, -self.H * 0.27, 0.085, 0.040, fill=(44, 45, 42), outline=shade(c, 1.2))
            self.line([(u - 0.026, -self.H * 0.27), (u + 0.026, -self.H * 0.27)], (150, 150, 142), S * 2)
            for x in np.linspace(-0.43, 0.43, 7):
                for y in (-0.36, 0.35):
                    self.circle(u + w * x, self.H * y, 0.006, fill=shade(c, 0.60), outline=shade(c, 1.2))

    def d_housing(self):
        for u, _ in self.around(0.18):
            self.circle(u, -self.H * 0.38, 0.007, fill=shade(self.spec["c"], 0.6))
            self.circle(u, self.H * 0.38, 0.007, fill=shade(self.spec["c"], 0.6))

    def d_cabinet_side(self):
        for q in (-0.40, 0.40):
            for u, _ in self.around(0.11):
                self.circle(u, self.H * q, 0.0065, fill=shade(self.spec["c"], 0.60), outline=shade(self.spec["c"], 1.2))

    def d_cabinet_rear(self):
        c = self.spec["c"]
        for a, b in ((-0.47, -0.17), (-0.155, 0.155), (0.17, 0.47)):
            q = [(self.W * a, -self.H * 0.44), (self.W * b, -self.H * 0.44), (self.W * b, self.H * 0.42), (self.W * a, self.H * 0.42)]
            self.line(q + q[:1], shade(c, 0.50), S * 2.4)
            self.line([(x + 0.006, y - 0.006) for x, y in q + q[:1]], shade(c, 1.18), S * 1.2)
            for t in np.linspace(0.06, 0.94, 6):
                for y in (-0.41, 0.39):
                    self.circle(self.W * (a + (b - a) * t), self.H * y, 0.0065, fill=shade(c, 0.60), outline=shade(c, 1.2))
            u = self.W * (a + (b - a) * 0.86)
            self.rect(u, -self.H * 0.02, 0.045, 0.110, fill=(44, 45, 42), outline=shade(c, 1.2))


def show(rel):
    return subprocess.run(["git", "show", SOURCE + ":" + REL + rel], cwd=P.ROOT, check=True, capture_output=True).stdout


def assemble(work, info, sheet, model, texture):
    paths = [os.path.join(work, "cab" + e) for e in (".glb", ".png")]
    for path, rel in zip(paths, (model, texture)):
        with open(path, "wb") as f:
            f.write(show(rel))
    m = Z.Model(paths[0])
    old = np.asarray(Image.open(paths[1]).convert("RGBA"))
    (W_, H_), (r0, r1) = info["sheet"], info["cab_rows"]
    sheet[0:r1 - r0, 0:old.shape[1]] = old[r0:r1]
    doc = m.doc
    drawn = [o["name"] for o in doc["nodes"] if "mesh" in o and not o["name"].startswith(("collider", "socket"))]
    for node in drawn:
        rows = m.corners(node)
        if "interior_decor" in rows:
            p, n, uv = rows["interior_decor"]
            rows["interior_decor"] = (p, n, (uv * old.shape[0] - (0, r0)) / (W_, H_))
            m.write(node, rows)
    main = next(q for q in doc["materials"] if q["name"] == "kamaz4310")
    main.update(alphaMode="MASK", alphaCutoff=0.5)
    for q in doc["materials"]:
        if q["name"].startswith("glass_armor"):
            q.update(pbrMetallicRoughness=copy.deepcopy(main["pbrMetallicRoughness"]), alphaMode="BLEND", doubleSided=True)
            q.pop("alphaCutoff", None)
    data = np.load(os.path.join(work, "mesh.npz"))
    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    for name in built:
        if "@" in name:
            continue
        rows = {}
        for part in [name] + [b for b in built if b == name + "@glass"]:
            idx = data[part + "|i"]
            mat = "glass_armor:windshield" if part == "glass_windshield" else "glass_armor:window" if "glass" in part else "kamaz4310"
            n = data[part + "|n"][idx]
            rows[mat] = (data[part + "|p"][idx], n / np.linalg.norm(n, axis=1, keepdims=True), data[part + "|t"][idx] * (1.0, W_ / H_))
        m.write(name, rows)
    for name, at in info["doors"].items():
        for end, q in info["handles"][name].items():
            Q.child(m, "handle_" + name + end, name, translation=[float(b - c) for b, c in zip(q, at)])
    for s, e in ((1, "l"), (-1, "r")):
        for name, q in (("head", U.lamp(s * 0.800, 1.452, 3.760, "head")), ("high", U.lamp(s * 0.800, 1.452, 3.760, "high", down=1.0)),
                        ("brake", U.lamp(s * 0.930, 1.395, -3.940, "brake", True)), ("reverse", U.lamp(s * 0.780, 1.395, -3.940, "reverse", True))):
            Q.child(m, "socket_light_%s_%s" % (name, e), **q)
    doc["nodes"][m.index["fuel_cap"]]["translation"] = [1.220, 1.290, 0.580]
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
    model, texture = Z.FILES[info["vehicle"]]
    P.Canvas = U.Canvas = Canvas
    sheet = U.painted(args.work, args.font, info)
    m = assemble(args.work, info, sheet, model, texture)
    glb, png = (os.path.join(args.out, os.path.basename(p)) if args.out else os.path.join(P.PACK, p) for p in (model, texture))
    if args.out:
        os.makedirs(args.out, exist_ok=True)
    P.glb.write(glb, m.doc, P.repack(m.doc, bytes(m.blob)))
    print("  %d nodes, wrote %s, %d bytes" % (len(m.doc["nodes"]), glb, os.path.getsize(glb)))
    Image.fromarray(sheet, "RGBA").save(png, optimize=True)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"), os.path.relpath(png, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

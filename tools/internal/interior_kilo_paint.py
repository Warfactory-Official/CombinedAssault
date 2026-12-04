#!/usr/bin/env python3
"""Paint the Kilo interior atlas from interior_kilo.py's layout + AO bake, add the three rooms to the pack model with
their sheet, set the crew sockets inside them, derive the damaged / wrecked tiles.

    python3 tools/internal/interior_kilo_paint.py <work dir> [--font file.ttf]

Source = the model of commit SOURCE (the exterior alone), so a rerun does not stack on its own output; edits made to
kilo.glb after that commit are lost on a rerun.
Sockets: helm, planesman, sonar in the central post, torpedo in the torpedo room, crew at the mess table; bridge keeps
the sail-top station the helm had; the helm's sight is the lens on the large sensor mast.
"""
import argparse
import json
import math
import os
import subprocess
import sys

import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_paint as P  # noqa: E402

glb = P.glb
S = P.S
SOURCE = "aa747405"
REL = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault"
MODEL = os.path.join(P.PACK, "models/ships/kilo/kilo.glb")
ATLAS = os.path.join(P.PACK, "textures/ships/kilo/kilo_interior.png")
SHEET = "combinedassault:textures/ships/kilo/kilo_interior.png"
NODES = ("interior_control", "interior_torpedo", "interior_quarters")

BRIDGE_SEAT = (0.0, 10.6, 6.0)
BRIDGE_VIEW = (0.0, 10.8, 8.0)
HELM_SIGHT = (0.0, 15.75, 6.85)          # above the large sensor mast
PERISCOPE = (0.48, 16.8, 3.77)           # the planesman's, as tools/kilo_bridge.py sets it
DISMOUNT = {"sonar": (2.5, 4.5, 3.5), "torpedo": (0.0, 4.65, 17.6), "crew": (0.0, 4.65, -4.0), "bridge": (-2.5, 4.5, 8.0)}

INK = (30, 28, 24)
LIGHT = (228, 224, 210)
PHOSPHOR = (96, 230, 120)
DIM = (44, 118, 66)
AMBER = (240, 170, 44)
REDL = (232, 72, 52)
GLASS = (14, 32, 22)


class Sheet(P.Canvas):
    """The tank painter plus the submarine's instruments and fittings."""

    def px(self, u, v):
        return self.X(u), self.Y(v)

    def block(self, u, v, w, h, fill, edge=(24, 24, 20)):
        self.rect(u, v, w, h, fill=tuple(fill), outline=tuple(edge) if edge else None)

    def clip(self, u, v, w, h):
        return min(w, self.W - 0.008), min(h, self.H - 0.008)

    def d_screen(self, u, v, w, h, lines):
        w, h = self.clip(u, v, w, h)
        self.block(u, v, w + 0.022, h + 0.022, (46, 48, 44))
        self.block(u, v, w, h, GLASS)
        if lines == 0:  # a dead picture tube
            self.line([(u - w * 0.38, v + h * 0.3), (u - w * 0.05, v + h * 0.36)], (120, 160, 150), S * 2)
            return
        for k in range(lines):
            y = v + h * 0.4 - h * 0.8 * k / max(1, lines - 1)
            x = u - w * 0.42
            while x < u + w * 0.3:
                length = w * (0.05 + 0.12 * self.rng.random())
                colour = AMBER if self.rng.random() < 0.12 else (PHOSPHOR if self.rng.random() < 0.5 else DIM)
                self.line([(x, y), (min(x + length, u + w * 0.43), y)], colour, S * 1.4)
                x += length + w * 0.06

    def d_ppi(self, u, v, r):
        r = min(r, self.W / 2 - 0.012, self.H / 2 - 0.012)
        self.circle(u, v, r * 1.12, fill=(70, 72, 66), outline=(24, 24, 20), width=S)
        self.circle(u, v, r, fill=GLASS)
        for k in (0.33, 0.66, 0.97):
            self.circle(u, v, r * k, outline=DIM, width=S)
        for a in (0, math.pi / 2):
            self.line([(u - math.cos(a) * r, v - math.sin(a) * r), (u + math.cos(a) * r, v + math.sin(a) * r)], DIM, S)
        start = self.rng.random() * 6.28
        for k in range(9):
            a = start - k * 0.09
            shade = tuple(int(c * (1 - k / 10)) for c in PHOSPHOR)
            self.line([(u, v), (u + math.cos(a) * r * 0.97, v + math.sin(a) * r * 0.97)], shade, S * 1.2)
        for _ in range(5):
            a, d = self.rng.random() * 6.28, 0.2 + 0.7 * self.rng.random()
            self.circle(u + math.cos(a) * r * d, v + math.sin(a) * r * d, r * 0.045, fill=(190, 255, 190))

    def d_fall(self, u, v, w, h):
        w, h = self.clip(u, v, w, h)
        self.block(u, v, w + 0.022, h + 0.022, (46, 48, 44))
        box = [int(t) for t in self.box(u, v, w, h)]
        gw, gh = max(4, (box[2] - box[0]) // S), max(4, (box[3] - box[1]) // S)
        noise = self.rng.random((gh, gw)) ** 3 * 0.55
        for _ in range(3):
            x, drift = self.rng.random() * gw, (self.rng.random() - 0.5) * 0.5
            for y in range(gh):
                i = int(x + drift * y + self.rng.random())
                if 0 <= i < gw:
                    noise[y, i] = 0.75 + 0.25 * self.rng.random()
        rgb = np.array(GLASS, float)[None, None, :] + noise[..., None] * (np.array(PHOSPHOR, float) - GLASS)
        img = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8), "RGB")
        self.img.paste(img.resize((box[2] - box[0], box[3] - box[1]), Image.NEAREST), (box[0], box[1]))

    def d_mimic(self, u, v, w, h):
        """Boat outline with its six compartments and a lamp or two in each."""
        w, h = self.clip(u, v, w, h)
        self.block(u, v, w + 0.05, h + 0.04, (34, 40, 40))
        hull = [(-0.5, 0.0), (-0.44, -0.16), (0.34, -0.2), (0.44, -0.17), (0.5, -0.02), (0.44, 0.13), (0.34, 0.17),
                (0.13, 0.17), (0.12, 0.45), (-0.04, 0.45), (-0.06, 0.17), (-0.44, 0.12), (-0.5, 0.0)]
        pts = [(u + a * w, v + b * h) for a, b in hull]
        self.line(pts, (200, 204, 188), S * 1.5)
        edges = (-0.4, -0.27, -0.13, 0.02, 0.2, 0.33)
        for a in edges:
            self.line([(u + a * w, v - 0.17 * h), (u + a * w, v + 0.15 * h)], (150, 156, 142), S)
        centres = (0.395, 0.265, 0.11, -0.055, -0.2, -0.335)
        for k, a in enumerate(centres):
            self.circle(u + a * w - w * 0.017, v + h * 0.04, h * 0.032, fill=PHOSPHOR)
            self.circle(u + a * w + w * 0.017, v + h * 0.04, h * 0.032, fill=AMBER if k in (0, 3) else (60, 70, 60))
            self.text(u + a * w, v - h * 0.09, h * 0.14, str(k + 1), LIGHT)
        self.line([(u - 0.46 * w, v - h * 0.34), (u + 0.46 * w, v - h * 0.34)], (96, 128, 158), S * 2)
        for k in range(12):
            x = u - 0.44 * w + k * 0.08 * w
            self.circle(x, v - h * 0.34, h * 0.035, fill=PHOSPHOR if k % 5 else REDL)
        for k in range(5):
            self.block(u - 0.4 * w + k * 0.055 * w, v + h * 0.36, w * 0.035, h * 0.09,
                       (PHOSPHOR, PHOSPHOR, AMBER, PHOSPHOR, REDL)[k])

    def d_tubes(self, u, v, w, h):
        """The six tubes as they sit in the bow, each with its state lamp."""
        w, h = self.clip(u, v, w, h)
        self.block(u, v, w, h, (44, 50, 48))
        k = min(w / 1.15, h / 0.85)
        spots = ((1, -0.17, 0.2), (2, 0.17, 0.2), (3, -0.43, 0.2), (4, 0.43, 0.2), (5, -0.3, -0.2), (6, 0.3, -0.2))
        for number, a, b in spots:
            x, y, r = u + a * k, v + b * k, 0.13 * k
            self.circle(x, y, r, fill=(18, 22, 20), outline=(200, 200, 186), width=S)
            self.text(x, y, r * 1.45, str(number), LIGHT)
            self.circle(x, y - r * 1.5, r * 0.3, fill=REDL if number == 6 else (AMBER if number == 1 else PHOSPHOR))

    def d_manifold(self, columns, gauges, upper, lower):
        """The panel's pipe mimic: a main along each row of valve wheels, a riser through each column."""
        blue, red, pipe = (104, 150, 188), (190, 58, 44), (168, 170, 156)
        left, right = -self.W / 2 + 0.1, self.W / 2 - 0.1
        for u in columns:
            self.line([(u, gauges), (u, upper)], pipe, self.L(0.016))
            self.line([(u, upper), (u, lower)], pipe, self.L(0.016))
        for v, colour in ((upper, blue), (lower, red)):
            self.line([(left, v), (right, v)], colour, self.L(0.028))
            for u in (left, right):
                self.block(u, v, 0.035, 0.07, colour)
            for u in columns:
                self.circle(u, v, 0.062, fill=(52, 60, 56), outline=colour, width=S * 1.5)

    def d_chart(self, u, v, w, h):
        w, h = self.clip(u, v, w, h)
        self.block(u, v, w, h, (212, 204, 172))
        coast = [(-0.5, 0.5), (-0.5, 0.05), (-0.37, 0.1), (-0.31, 0.22), (-0.18, 0.2), (-0.12, 0.34), (0.02, 0.31),
                 (0.05, 0.43), (0.19, 0.41), (0.24, 0.5)]
        self.d.polygon([self.px(u + a * w, v + b * h) for a, b in coast], fill=(186, 168, 112), outline=(90, 76, 44))
        for off in (0.08, 0.19, 0.33):
            self.line([(u + max(-0.5, a + off * 0.35) * w, v + (b - off) * h) for a, b in coast[1:]], (120, 150, 160), S)
        for k in range(1, 6):
            self.line([(u - w / 2 + w * k / 6, v - h / 2), (u - w / 2 + w * k / 6, v + h / 2)], (150, 144, 120), S * 0.7)
            self.line([(u - w / 2, v - h / 2 + h * k / 6), (u + w / 2, v - h / 2 + h * k / 6)], (150, 144, 120), S * 0.7)
        course = [(0.38, -0.4), (0.16, -0.24), (0.1, -0.05), (-0.14, -0.02), (-0.22, 0.09)]
        self.line([(u + a * w, v + b * h) for a, b in course], (176, 46, 36), S * 1.6)
        for a, b in course:
            self.circle(u + a * w, v + b * h, 0.011, outline=(176, 46, 36), width=S)
        x, y, r = u + 0.3 * w, v + 0.12 * h, 0.09 * min(w, h)
        self.circle(x, y, r, outline=(70, 64, 50), width=S)
        self.d.polygon([self.px(x, y + r * 1.5), self.px(x - r * 0.28, y), self.px(x + r * 0.28, y)], fill=(70, 64, 50))
        self.text(u + 0.17 * w, v - 0.43 * h, h * 0.055, "БАРЕНЦЕВО МОРЕ", (70, 64, 50))

    def d_ticks(self, u, v, w, h):
        w, h = self.clip(u, v, w, h)
        for k in range(24):
            x = u - w / 2 + w * (k + 0.5) / 24
            self.line([(x, v + h / 2), (x, v + h / 2 - h * (0.75 if k % 5 == 0 else 0.4))], INK, S * 0.8)

    def d_plate(self, u, v, r):
        c = self.spec["c"]
        self.block(u, v, r * 2, r * 1.7, P.shade(c, 1.12), P.shade(c, 0.45))
        for s in (-1, 1):
            self.d_pin(u + s * r * 0.55, v, r * 0.17)

    def d_pin(self, u, v, r):
        self.circle(u, v, r, fill=(168, 138, 76), outline=(70, 56, 28), width=S)
        self.circle(u, v, r * 0.55, fill=(96, 78, 42))
        self.line([(u - r * 0.45, v), (u + r * 0.45, v)], (210, 184, 120), S)

    def d_hatches(self, u, v, w, h):
        """Lifting plates over the bilge: two files of square covers, each with a ring pull."""
        c = self.spec["c"]
        w, h = min(w, self.W - 0.1), min(h, self.H - 0.04)
        rows = max(1, int(round(h / 0.6)))
        for i in range(rows):
            for s in (-1, 1):
                x, y = u + s * w / 4, v - h / 2 + h * (i + 0.5) / rows
                self.block(x, y, w / 2 - 0.035, h / rows - 0.035, P.shade(c, 1.16 if (i + s) % 3 else 1.04), P.shade(c, 0.42))
                self.d_pin(x, y + h / rows * 0.2, 0.045)

    def d_wood(self, n):
        c = self.spec["c"]
        along_u = self.W >= self.H
        long, short = (self.W, self.H) if along_u else (self.H, self.W)
        for _ in range(n * 3):
            t = (self.rng.random() - 0.5) * short
            a = (self.rng.random() - 0.5) * long
            b = min(long / 2, a + long * (0.25 + 0.5 * self.rng.random()))
            k = 0.72 if self.rng.random() < 0.7 else 1.22
            self.line([(a, t), (b, t)] if along_u else [(t, a), (t, b)], P.shade(c, k), S)

    def d_blanket(self, u, v):
        c = self.spec["c"]
        along_u = self.W >= self.H
        long = self.W if along_u else self.H
        for t in (-0.28, -0.2, 0.3):
            if along_u:
                self.rect(t * long, 0, long * 0.045, self.H, fill=P.shade(c, 1.65))
            else:
                self.rect(0, t * long, self.W, long * 0.045, fill=P.shade(c, 1.65))

    def d_folds(self, n):
        c = self.spec["c"]
        for k in range(n):
            u = -self.W / 2 + self.W * (k + 0.5) / n
            self.rect(u, 0, self.W / n * 0.4, self.H, fill=P.shade(c, 0.72))
            self.rect(u + self.W / n * 0.34, 0, self.W / n * 0.14, self.H, fill=P.shade(c, 1.2))

    def d_burner(self, u, v, r):
        r = min(r, self.W / 2 - 0.02, self.H / 2 - abs(v) - 0.005)
        if r <= 0.01:
            return
        self.circle(u, v, r, fill=(40, 40, 38), outline=(16, 16, 15), width=S * 1.5)
        for k in (0.74, 0.48, 0.22):
            self.circle(u, v, r * k, outline=(112, 108, 98), width=S)

    def d_sink(self, u, v, w, h):
        w, h = self.clip(u, v, w, h)
        self.block(u, v, w, h, (96, 98, 96), (50, 52, 50))
        self.block(u, v, w - 0.05, h - 0.05, (128, 132, 130), (70, 72, 70))
        self.circle(u, v, 0.032, fill=(40, 42, 40), outline=(180, 182, 178), width=S)

    def d_notes(self, u, v, w, h):
        w, h = self.clip(u, v, w, h)
        sheets = ((-0.34, 0.1, 0.24, 0.72, (226, 222, 206)), (-0.06, 0.2, 0.24, 0.5, (214, 190, 120)),
                  (0.24, 0.05, 0.28, 0.8, (226, 222, 206)), (-0.06, -0.28, 0.2, 0.32, (150, 172, 190)))
        for k, (a, b, sw, sh, c) in enumerate(sheets):
            x, y = u + a * w, v + b * h
            self.block(x, y, sw * w, sh * h, c, (90, 80, 60))
            for j in range(int(sh * 12)):
                yy = y + sh * h * 0.36 - j * sh * h * 0.72 / max(1, int(sh * 12) - 1)
                self.line([(x - sw * w * 0.38, yy), (x + sw * w * (0.1 + 0.28 * self.rng.random()), yy)], (110, 100, 82), S * 0.8)
            self.circle(x, y + sh * h * 0.45, 0.011, fill=(176, 40, 32) if k % 2 == 0 else (50, 70, 130))
        x, y, r = u + 0.4 * w, v - 0.3 * h, 0.09 * h
        star = [(x + math.sin(k * math.pi / 5) * (r if k % 2 == 0 else r * 0.42),
                 y + math.cos(k * math.pi / 5) * (r if k % 2 == 0 else r * 0.42)) for k in range(10)]
        self.d.polygon([self.px(a, b) for a, b in star], fill=(184, 40, 30))

    def d_picture(self, u, v, w, h, kind):
        w, h = self.clip(u, v, w, h)
        self.block(u, v, w, h, (150, 176, 190), (60, 48, 30))
        self.d.polygon([self.px(u - w / 2, v - h * 0.08), self.px(u + w / 2, v - h * 0.08), self.px(u + w / 2, v - h / 2),
                        self.px(u - w / 2, v - h / 2)], fill=(52, 82, 104))
        hull = [(-0.34, -0.13), (-0.28, -0.22), (0.24, -0.22), (0.33, -0.13), (0.06, -0.12), (0.05, 0.04), (-0.08, 0.04),
                (-0.09, -0.12)]
        self.d.polygon([self.px(u + a * w, v + b * h) for a, b in hull], fill=(36, 40, 40))
        self.line([(u - 0.02 * w, v + 0.04 * h), (u - 0.02 * w, v + 0.22 * h)], (36, 40, 40), S * 1.5)
        for k in range(5):
            x, y = u - w * 0.4 + w * 0.19 * k, v - h * (0.31 + 0.07 * (k % 2))
            self.line([(x, y), (x + w * 0.1, y)], (150, 180, 196), S)
        self.circle(u + w * 0.3, v + h * 0.27, h * 0.09, fill=(236, 214, 150))

    def d_ball(self, u, v, r):
        self.circle(u, v, r * 1.35, fill=(44, 46, 42), outline=(20, 20, 18), width=S)
        self.circle(u, v, r, fill=(150, 40, 32))
        self.circle(u - r * 0.34, v + r * 0.36, r * 0.28, fill=(240, 180, 160))

    def d_pips(self, k):
        r = min(self.W, self.H) * 0.09
        self.line([(0, -self.H * 0.42), (0, self.H * 0.42)] if self.W > self.H else [(-self.W * 0.42, 0), (self.W * 0.42, 0)],
                  INK, S)
        long = max(self.W, self.H) / 4
        for side, count in ((-1, 1 + k % 3), (1, 1 + (k * 2) % 3)):
            for j in range(count):
                a = side * long + (j - (count - 1) / 2) * r * 2.4
                b = (j - (count - 1) / 2) * r * 2.4
                self.circle(a, b, r, fill=INK) if self.W > self.H else self.circle(b, a, r, fill=INK)


# ------------------------------------------------------------------ model

def socket(doc, name, role, iface, position, yaw=0.0, parent=None):
    """The socket node of this name moved to position (made if the model lacks it), turned yaw degrees about +y."""
    node = next((n for n in doc["nodes"] if n.get("name") == name), None)
    if node is None:
        extras = {"combinedassaultRole": role, "gemrenderHidden": True}
        if iface:
            extras["combinedassaultInterface"] = iface
        node = {"name": name, "extras": extras}
        doc["nodes"].append(node)
        doc["nodes"][parent]["children"].append(len(doc["nodes"]) - 1)
    node.pop("matrix", None)
    node.pop("rotation", None)
    node["translation"] = [round(float(v), 4) for v in position]
    if yaw:
        half = math.radians(yaw) / 2
        node["rotation"] = [0.0, round(math.sin(half), 6), 0.0, round(math.cos(half), 6)]


def base_model(work):
    """work/source.glb: the exterior of commit SOURCE, plus sheet, material, empty room nodes and the crew sockets."""
    path = os.path.join(work, "source.glb")
    data = subprocess.run(["git", "-C", P.ROOT, "show", "%s:%s/models/ships/kilo/kilo.glb" % (SOURCE, REL)], check=True,
                          capture_output=True).stdout
    with open(path, "wb") as f:
        f.write(data)
    doc, blob = glb.read(path)
    assert not any(m["name"] == "interior_decor" for m in doc["materials"]), "SOURCE already has an interior"
    doc["images"].append({"mimeType": "image/png", "name": "kilo_interior", "extras": {"resourceLocation": SHEET}})
    doc["samplers"].append({"magFilter": 9728, "minFilter": 9984})
    doc["textures"].append({"sampler": len(doc["samplers"]) - 1, "source": len(doc["images"]) - 1})
    doc["materials"].append({"name": "interior_decor", "pbrMetallicRoughness": {
        "baseColorTexture": {"index": len(doc["textures"]) - 1}, "metallicFactor": 0}})
    root = doc["scenes"][doc.get("scene", 0)]["nodes"][0]
    for name in NODES:
        doc["meshes"].append({"name": name, "primitives": []})
        doc["nodes"].append({"name": name, "mesh": len(doc["meshes"]) - 1})
        doc["nodes"][root]["children"].append(len(doc["nodes"]) - 1)
    with open(os.path.join(work, "seats.json")) as f:
        seats = json.load(f)
    for name, seat in seats.items():
        socket(doc, "socket_seat_" + name, "seat", name, seat["pos"], seat["yaw"], root)
    socket(doc, "socket_view_helm", "view", "helm", seats["helm"]["pos"], 0, root)
    # as a translation: tools/sightline.py does not read node matrices, and the origin is now inside a room
    socket(doc, "socket_sight_planesman", "sight", "planesman", PERISCOPE, 0, root)
    socket(doc, "socket_sight_helm", "sight", "helm", HELM_SIGHT, 0, root)
    socket(doc, "socket_seat_bridge", "seat", "bridge", BRIDGE_SEAT, 0, root)
    socket(doc, "socket_view_bridge", "view", "bridge", BRIDGE_VIEW, 0, root)
    for name, position in DISMOUNT.items():
        socket(doc, "socket_dismount_" + name, "dismount", name, position, 0, root)
    glb.write(path, doc, blob)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    base_model(args.work)
    P.Canvas = Sheet
    atlas = P.paint_atlas(args.work, args.font)
    os.makedirs(os.path.dirname(ATLAS), exist_ok=True)
    atlas.save(ATLAS, optimize=True)
    print("wrote", ATLAS, os.path.getsize(ATLAS), "bytes")
    P.splice(args.work, MODEL)
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", "damage_textures.py"),
                    os.path.relpath(ATLAS, P.ROOT).replace(os.sep, "/")], cwd=P.ROOT, check=True)


if __name__ == "__main__":
    main()

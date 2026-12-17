#!/usr/bin/env python3
"""Paint the KamAZ cab from interior_kamaz.py's layout + AO bake onto the free rows of the truck's sheet, splice the meshes
into the pack model, clean up the block model round them.

    python3 tools/internal/interior_kamaz_paint.py <work dir> [--font file.ttf] [--out dir]

The truck (KamAZ-4310 or tanker) is the one the work dir was built for. --out writes the model and sheet into that
directory instead of the pack. The dials are painted here at rest; kamaz_dash.py's layout is drawn over them in the game.
Cleanup: the old cab fittings go; faces no one can see (between touching blocks, inside closed ones) are dropped, judged
from outside, from the cab, with the doors shut and open; each wheel is one mesh; the panes are plain sheets instead of
fans of slivers. The painter is interior_m1a2_paint.py's, with the truck's own markings added here.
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
import interior_m1a2_paint as P  # noqa: E402
import kamaz_dash as D  # noqa: E402
from interior_merkava_paint import read, worlds_of  # noqa: E402

glb = P.glb

S = P.S
shade = P.shade
FILES = {"kamaz4310": ("models/ground/kamaz4310/kamaz4310.glb", "textures/ground/kamaz4310/kamaz4310.png"),
         "kamaz_tanker": ("models/ground/kamaz_tanker/kamaz_tanker.glb", "textures/ground/kamaz_tanker/kamaz4310_tanker.png")}
TOP = 276                  # as in interior_kamaz.py
WARM = (236, 232, 216)


class Canvas(P.Canvas):
    def arc(self, u, v, r, a0, a1, fill, width):
        """Degrees clockwise from the top."""
        x, y, q = self.X(u), self.Y(v), self.L(r)
        self.d.arc([x - q, y - q, x + q, y + q], a0 - 90, a1 - 90, fill=tuple(fill), width=int(max(1, width)))

    def seam(self, a, b, dark=0.60, light=1.16):
        c = self.spec["c"]
        self.line([a, b], shade(c, dark), S * 1.3)
        du, dv = (0.0, -0.006) if abs(b[1] - a[1]) < abs(b[0] - a[0]) else (0.006, 0.0)
        self.line([(a[0] + du, a[1] + dv), (b[0] + du, b[1] + dv)], shade(c, light), S * 0.8)

    # ---- trim

    def d_grain(self):
        c = self.spec["c"]
        for _ in range(int(self.W * self.H * 5200)):
            u, v = (self.rng.random(2) - 0.5) * (self.W, self.H)
            self.line([(u, v), (u + 0.004, v + 0.002)], shade(c, 1.12 if self.rng.random() < 0.5 else 0.86), S * 0.8)

    def d_ribmat(self, pitch):
        c = self.spec["c"]
        u = -self.W / 2 + pitch / 2
        while u < self.W / 2:
            self.line([(u, -self.H / 2), (u, self.H / 2)], shade(c, 0.62), self.L(pitch * 0.30))
            self.line([(u + pitch * 0.30, -self.H / 2), (u + pitch * 0.30, self.H / 2)], shade(c, 1.30), S)
            u += pitch

    def d_quilt(self, pitch):
        c = self.spec["c"]
        span = self.W + self.H
        k = -span
        while k <= span:
            for sg in (1, -1):
                a, b = (k - self.H / 2 * sg, -self.H / 2), (k + self.H / 2 * sg, self.H / 2)
                self.line([(a[0], a[1] - 0.004), (b[0], b[1] - 0.004)], shade(c, 1.22), S)
                self.line([a, b], shade(c, 0.60), S * 1.3)
            k += pitch

    def d_buttons(self, pitch):
        """Padded lining held by buttons: welts between the fields, a button at each crossing."""
        c = self.spec["c"]
        nu, nv = max(1, round(self.W / pitch)), max(1, round(self.H / pitch))
        us = [-self.W / 2 + self.W * k / nu for k in range(nu + 1)]
        vs = [-self.H / 2 + self.H * k / nv for k in range(nv + 1)]
        for u in us[1:-1]:
            self.seam((u, vs[0]), (u, vs[-1]), 0.80, 1.07)
        for v in vs[1:-1]:
            self.seam((us[0], v), (us[-1], v), 0.80, 1.07)
        edge = lambda q, m: max(-m + 0.022, min(m - 0.022, q))
        for u in us:
            for v in vs:
                a, b = edge(u, self.W / 2), edge(v, self.H / 2)
                self.circle(a + 0.001, b - 0.003, 0.0105, fill=shade(c, 0.62))
                self.circle(a, b, 0.0075, fill=shade(c, 0.42))
                self.circle(a - 0.002, b + 0.002, 0.0028, fill=shade(c, 0.95))

    def d_stitch(self, w, h):
        c = self.spec["c"]
        self.rect(0, 0, w, h, outline=shade(c, 0.55), width=S * 1.3)
        self.rect(0, 0, w - 0.018, h - 0.018, outline=shade(c, 1.35), width=S * 0.7)

    def d_pleats(self, count, w, h):
        c = self.spec["c"]
        self.rect(0, 0, w, h, fill=shade(c, 1.05))
        step = w / count
        for k in range(count):
            u = -w / 2 + step * (k + 0.5)
            self.rect(u - step * 0.12, 0, step * 0.34, h * 0.97, fill=shade(c, 1.16))
        for k in range(count + 1):
            u = -w / 2 + step * k
            self.line([(u, -h / 2), (u, h / 2)], shade(c, 0.60), S * 1.5)
        for v in (-h / 2, h / 2):
            self.line([(-w / 2, v), (w / 2, v)], shade(c, 0.55), S * 1.4)

    def d_ticking(self, pitch):
        k = -self.W / 2
        while k < self.W / 2:
            self.line([(k, -self.H / 2), (k, self.H / 2)], (92, 104, 122), self.L(pitch * 0.20))
            self.line([(k + pitch * 0.30, -self.H / 2), (k + pitch * 0.30, self.H / 2)], (134, 130, 116), S)
            k += pitch

    def d_folds(self, count):
        c = self.spec["c"]
        for k in range(count):
            u = (self.rng.random() - 0.5) * self.W * 0.8
            v = (self.rng.random() - 0.5) * self.H * 0.6
            ln = self.W * (0.10 + 0.16 * self.rng.random())
            pts = [(u - ln, v - 0.006), (u, v + 0.004), (u + ln, v - 0.008)]
            self.line(pts, shade(c, 0.80), S * 1.4)
            self.line([(x, y - 0.005) for x, y in pts], shade(c, 1.12), S)

    def d_spiral(self, r):
        for k in range(1, 5):
            self.circle(0, 0, r * k / 4.4, outline=shade(self.spec["c"], 0.66), width=S)

    def d_doorpress(self):
        """Pressings of the bare door below and beside its trim."""
        for u, v, w, h in ((0.0, -0.30, 0.40, 0.13),):
            self.d_panel(u, v, w, h)

    # ---- metalwork, switches

    def d_screw(self, u, v):
        self.circle(u, v, 0.0062, fill=(150, 150, 144), outline=(60, 60, 58), width=S * 0.7)
        self.line([(u - 0.004, v + 0.002), (u + 0.004, v - 0.002)], (70, 70, 68), S * 0.9)

    def d_louvers(self, r, n):
        self.circle(0, 0, r, fill=(16, 16, 17))
        for k in range(n):
            v = -r + 2 * r * (k + 0.5) / n
            half = math.sqrt(max(0.0, r * r - v * v)) * 0.94
            self.line([(-half, v), (half, v)], (64, 64, 66), self.L(r / n * 0.75))
        self.circle(0, 0, r, outline=(84, 84, 86), width=S)

    def d_lampbar(self, u, v, w, h, n, lit=()):
        self.rect(u, v, w, h, fill=(17, 17, 18), outline=(74, 74, 74))
        tone = {0: (44, 40, 36), 1: (132, 40, 30), 2: (44, 110, 56), 3: (160, 112, 34)}
        for k in range(n):
            x = u - w / 2 + w * (k + 0.5) / n
            c = tone[lit[k] if lit else 0]
            self.rect(x, v, w / n * 0.80, h * 0.72, fill=c, outline=shade(c, 0.5))

    def d_rocker(self, sym):
        self.rect(0, 0, self.W * 0.84, self.H * 0.86, fill=(44, 44, 46), outline=(12, 12, 12))
        self.rect(0, self.H * 0.20, self.W * 0.72, self.H * 0.36, fill=(58, 58, 60))
        c, v = WARM, self.H * 0.19
        if sym == 0:                                       # lights
            self.circle(-0.003, v, 0.0042, outline=c, width=S)
            for k in (-1, 0, 1):
                self.line([(0.003, v + k * 0.0035), (0.0085, v + k * 0.0045)], c, S * 0.8)
        elif sym == 1:                                     # fan
            for a in (0, 120, 240):
                q = math.radians(a)
                self.line([(0, v), (0.007 * math.sin(q), v + 0.007 * math.cos(q))], c, S * 1.6)
        elif sym == 2:                                     # wiper
            self.line([(-0.008, v - 0.004), (0.004, v + 0.005)], c, S * 1.1)
            self.arc(-0.001, v - 0.006, 0.010, -55, 55, c, S * 0.8)
        elif sym == 3:                                     # beacon
            self.rect(0, v, 0.012, 0.006, outline=c, width=S * 0.8)
        else:                                              # heater coil
            self.line([(-0.008, v), (-0.004, v + 0.004), (0, v - 0.004), (0.004, v + 0.004), (0.008, v)], c, S)
        self.circle(0, -self.H * 0.22, 0.0030, fill=(96, 40, 32))

    def d_fan(self, u, v, r):
        c = self.spec["c"]
        self.circle(u, v, r, fill=(24, 24, 23), outline=shade(c, 0.5), width=S * 1.4)
        for k in range(6):
            a = math.radians(60 * k)
            self.line([(u, v), (u + math.sin(a) * r * 0.84, v + math.cos(a) * r * 0.84)], (62, 62, 58), self.L(r * 0.22))
        for q in (0.40, 0.70, 0.95):
            self.circle(u, v, r * q, outline=shade(c, 1.25), width=S)
        self.circle(u, v, r * 0.22, fill=shade(c, 0.9))

    def d_plate(self, u, v, w, h, kind):
        """Gear pattern plate."""
        self.rect(u, v, w, h, fill=(188, 186, 174), outline=(60, 60, 58))
        ink = (28, 26, 24)
        xs = [u - w * 0.30, u - w * 0.10, u + w * 0.10]
        for k, x in enumerate(xs):
            self.line([(x, v - h * 0.22), (x, v + h * 0.22)], ink, S * 1.3)
        self.line([(xs[0], v), (xs[-1], v)], ink, S * 1.3)
        for x, (a, b) in zip(xs, (("R", "1"), ("2", "3"), ("4", "5"))):
            for t, y in ((a, v + h * 0.35), (b, v - h * 0.35)):
                f = P.font(max(5, int(self.L(h * 0.20))), self.fontfile)
                self.d.text((self.X(x), self.Y(y)), t, font=f, fill=ink, anchor="mm")
        for k, t in enumerate(("Н", "В")):
            f = P.font(max(5, int(self.L(h * 0.20))), self.fontfile)
            self.d.text((self.X(u + w * 0.34), self.Y(v + h * (0.18 - 0.36 * k))), t, font=f, fill=(150, 34, 26), anchor="mm")

    def d_shiftknob(self, r):
        self.circle(0, 0, r * 0.82, outline=(120, 120, 116), width=S)
        for x in (-0.4, 0, 0.4):
            self.line([(r * x, -r * 0.38), (r * x, r * 0.38)], WARM, S)
        self.line([(-r * 0.4, 0), (r * 0.4, 0)], WARM, S)

    def d_logo(self, r):
        c = self.spec["c"]
        self.circle(0, 0, r, fill=shade(c, 1.18), outline=shade(c, 0.45), width=S * 1.4)
        self.circle(0, 0, r * 0.86, outline=shade(c, 1.7), width=S)
        f = P.font(max(6, int(self.L(r * 0.46))), self.fontfile)
        self.d.text((self.X(0), self.Y(0)), "КАМАЗ", font=f, fill=(198, 198, 190), anchor="mm")

    def d_cross2(self, u, v, r):
        self.circle(u, v, r * 0.78, fill=(240, 236, 224))
        self.rect(u, v, r * 1.1, r * 0.36, fill=(176, 36, 30))
        self.rect(u, v, r * 0.36, r * 1.1, fill=(176, 36, 30))

    def d_mapsheet(self):
        w, h = self.W, self.H
        self.rect(0, 0, w * 0.96, h * 0.92, fill=(208, 206, 172))
        for _ in range(5):
            u, v = (self.rng.random(2) - 0.5) * (w * 0.7, h * 0.6)
            self.rect(u, v, w * (0.06 + 0.12 * self.rng.random()), h * (0.1 + 0.2 * self.rng.random()), fill=(160, 184, 138))
        for c, wd in (((170, 70, 50), 1.5), ((96, 130, 164), 1.2), ((120, 110, 90), 0.8), ((120, 110, 90), 0.8)):
            v = (self.rng.random() - 0.5) * h * 0.7
            pts = []
            for k in range(7):
                pts.append((-w * 0.47 + w * 0.94 * k / 6, max(-h * 0.42, min(h * 0.42, v))))
                v += (self.rng.random() - 0.5) * h * 0.35
            self.line(pts, c, S * wd)
        for k in (-1, 1):
            self.line([(w * 0.16 * k, -h * 0.46), (w * 0.16 * k, h * 0.46)], (170, 166, 138), S)

    # ---- instruments

    def d_gauge(self, r, kind):
        """Dial face at rest; the live layout covers it wherever the panel is near enough to read."""
        ink, quiet = (185, 180, 162), (124, 121, 108)
        self.circle(0, 0, r * 1.03, fill=(92, 92, 90))
        self.circle(0, 0, r * 0.98, fill=(14, 14, 15))
        pos = lambda a, q: (math.sin(math.radians(a)) * r * q, math.cos(math.radians(a)) * r * q)
        for lo, hi, c in D.SCALE[kind][7]:
            self.arc(0, 0, r * 0.945, D.angle(kind, lo), D.angle(kind, hi), c, self.L(r * 0.075))
        for a, major in D.ticks(kind):
            self.line([pos(a, 0.91), pos(a, 0.76 if major else 0.84)], ink if major else quiet, S * (1.2 if major else 0.7))
        big = r > 0.035
        for value, t in D.SCALE[kind][4].items():
            f = P.font(max(6, int(self.L(r * (0.23 if big else 0.32)))), self.fontfile)
            u, v = pos(D.angle(kind, value), 0.57 if big else 0.50)
            self.d.text((self.X(u), self.Y(v)), t, font=f, fill=ink, anchor="mm")
        a = D.angle(kind, max(0, D.SCALE[kind][1][0]))
        self.line([pos(a + 180, 0.18), pos(a, 0.78)], (176, 82, 42), S * 1.8)
        self.circle(0, 0, r * 0.12, fill=(44, 44, 44))


def sheet(work, fontfile):
    """The cab's part of the truck's sheet; the rows above TOP are the exterior's, see swatches()."""
    P.Canvas = Canvas
    P.EDGES["trim"] = (0.0, 0.10, 3.0)
    cab = np.asarray(P.paint_atlas(work, fontfile).convert("RGBA")).copy()
    cab[:TOP] = (0, 0, 0, 255)
    return cab


# ------------------------------------------------------------------ model

# eyes of the two cab seats, raised so the riders sit on the cushions instead of in them
# (the tanker carries a third rider, on the middle seat)
EYES = {"socket_seat_driver": [0.75, 2.60, 2.55], "socket_seat_passenger": [-0.75, 2.60, 2.55], "socket_seat_rear_left": [-0.085, 2.65, 2.55]}
PANE_DOOR = ((2.500, 2.252), (3.388, 2.252), (3.243, 2.752), (2.500, 2.754))        # (z, y)


class Model:
    def __init__(self, path):
        self.doc, blob = glb.read(path)
        self.blob = bytearray(blob)
        self.worlds = worlds_of(self.doc)
        self.names = [m["name"] for m in self.doc["materials"]]
        self.index = {n["name"]: i for i, n in enumerate(self.doc["nodes"])}

    def accessor(self, array, ctype, kind, target, bounds=False):
        while len(self.blob) % 4:
            self.blob.append(0)
        raw = array.tobytes()
        self.doc["bufferViews"].append({"buffer": 0, "byteOffset": len(self.blob), "byteLength": len(raw), "target": target})
        self.blob.extend(raw)
        acc = {"bufferView": len(self.doc["bufferViews"]) - 1, "componentType": ctype, "count": len(array), "type": kind}
        if bounds:
            acc["min"] = [float(v) for v in array.min(axis=0)]
            acc["max"] = [float(v) for v in array.max(axis=0)]
        self.doc["accessors"].append(acc)
        return len(self.doc["accessors"]) - 1

    def corners(self, node, drop=()):
        """{material: (points, normals, uvs)}, three rows a triangle, in the world frame, less the dropped triangles."""
        i, m = self.worlds[node]
        turn = np.linalg.inv(m[:3, :3]).T
        out, first, gone = {}, 0, set(drop)
        for prim in self.doc["meshes"][self.doc["nodes"][i]["mesh"]]["primitives"]:
            data = [read(self.doc, self.blob, prim["attributes"][k]).astype(float) for k in ("POSITION", "NORMAL", "TEXCOORD_0")]
            idx = read(self.doc, self.blob, prim["indices"]).reshape(-1, 3) if "indices" in prim else np.arange(len(data[0])).reshape(-1, 3)
            keep = idx[[first + k not in gone for k in range(len(idx))]].reshape(-1)
            first += len(idx)
            nrm = data[1][keep] @ turn.T
            rows = (data[0][keep] @ m[:3, :3].T + m[:3, 3], nrm / np.maximum(np.linalg.norm(nrm, axis=1, keepdims=True), 1e-9), data[2][keep])
            name = self.names[prim["material"]]
            out[name] = tuple(np.concatenate(p) for p in zip(out[name], rows)) if name in out else rows
        return out

    def write(self, node, parts):
        """The node's mesh made of these corners, equal ones merged."""
        i, m = self.worlds[node]
        inv = np.linalg.inv(m)
        prims = []
        for name, (pos, nrm, uv) in sorted(parts.items()):
            if not len(pos):
                continue
            rows = np.column_stack([pos @ inv[:3, :3].T + inv[:3, 3], nrm @ m[:3, :3], uv]).astype("<f4")
            rows, idx = np.unique(rows.round(6), axis=0, return_inverse=True)
            idx = idx.reshape(-1)
            wide = len(rows) > 65535
            prims.append({"attributes": {"POSITION": self.accessor(rows[:, :3].copy(), 5126, "VEC3", 34962, True),
                                         "NORMAL": self.accessor(rows[:, 3:6].copy(), 5126, "VEC3", 34962),
                                         "TEXCOORD_0": self.accessor(rows[:, 6:].copy(), 5126, "VEC2", 34962)},
                          "indices": self.accessor(idx.astype("<u4" if wide else "<u2"), 5125 if wide else 5123, "SCALAR", 34963),
                          "material": self.names.index(name)})
        mesh = self.doc["nodes"][i].get("mesh")
        if mesh is None:
            self.doc["meshes"].append({"name": node, "primitives": prims})
            self.doc["nodes"][i]["mesh"] = len(self.doc["meshes"]) - 1
        else:
            self.doc["meshes"][mesh]["primitives"] = prims

    def remove(self, names):
        """Childless nodes taken out; what points at nodes renumbered, meshes nobody draws dropped."""
        gone = {self.index[n] for n in names}
        assert not any(self.doc["nodes"][i].get("children") for i in gone)
        order = [i for i in range(len(self.doc["nodes"])) if i not in gone]
        new = {old: k for k, old in enumerate(order)}
        for node in self.doc["nodes"]:
            if "children" in node:
                node["children"] = [new[c] for c in node["children"] if c in new]
                if not node["children"]:
                    del node["children"]
        self.doc["nodes"] = [self.doc["nodes"][i] for i in order]
        for scene in self.doc["scenes"]:
            scene["nodes"] = [new[c] for c in scene["nodes"] if c in new]
        for anim in self.doc.get("animations", []):
            for ch in anim["channels"]:
                ch["target"]["node"] = new[ch["target"]["node"]]
        used = sorted({n["mesh"] for n in self.doc["nodes"] if "mesh" in n})
        for node in self.doc["nodes"]:
            if "mesh" in node:
                node["mesh"] = used.index(node["mesh"])
        self.doc["meshes"] = [self.doc["meshes"][i] for i in used]
        self.worlds = worlds_of(self.doc)
        self.index = {n["name"]: i for i, n in enumerate(self.doc["nodes"])}


def flat(tris, uv):
    """Corner rows of single-coloured triangles."""
    pts = np.array(tris, float).reshape(-1, 3)
    nrm = np.repeat([np.cross(t[1] - t[0], t[2] - t[0]) for t in pts.reshape(-1, 3, 3)], 3, axis=0)
    return pts, nrm / np.linalg.norm(nrm, axis=1, keepdims=True), np.tile(np.asarray(uv, float), (len(pts), 1))


def block(lo, hi):
    """The twelve triangles of an upright box."""
    (x0, y0, z0), (x1, y1, z1) = lo, hi
    c = np.array([(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)], float)
    quads = ((0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3))
    return [c[[q[0], q[a], q[a + 1]]] for q in quads for a in (1, 2)]


def mounts():
    """What held nothing: the cab's front bar gets its pads on the frame and its brackets to the cab, the radiator its
    arms to the frame rails."""
    out = []
    for s in (1, -1):
        for lo, hi in (((0.425, 1.105, 3.505), (0.505, 1.152, 3.605)), ((0.430, 1.168, 3.508), (0.500, 1.285, 3.552)),
                       ((0.350, 0.985, 3.235), (0.436, 1.075, 3.275))):
            out += block((min(s * lo[0], s * hi[0]), *lo[1:]), (max(s * lo[0], s * hi[0]), *hi[1:]))
    return out


def part_faces(rows, colour, apart=0.0026):
    """Faces of different colours lying in one plane, turned the same way, flicker: the smaller one comes forward."""
    pos, nrm, uv = (np.array(r) for r in rows)
    t = pos.reshape(-1, 3, 3)
    n = nrm.reshape(-1, 3, 3)[:, 0]
    size = np.linalg.norm(np.cross(t[:, 1] - t[:, 0], t[:, 2] - t[:, 0]), axis=1) / 2
    d = np.einsum("ij,ij->i", n, t[:, 0])
    tone = np.array([colour(u) for u in uv.reshape(-1, 3, 2).mean(1)], int)
    lo, hi = t.min(1), t.max(1)
    forward = set()
    for i in range(len(t)):
        if size[i] < 1e-5:
            continue
        near = (np.abs(d - d[i]) < 0.0021) & (n @ n[i] > 0.9995) & (size > 1e-5) & (np.abs(tone - tone[i]).max(1) >= 6)
        near &= np.all(lo <= hi[i] + 1e-4, axis=1) & np.all(hi >= lo[i] - 1e-4, axis=1)
        for j in np.nonzero(near)[0]:
            if j > i and overlap(t[i], t[j], n[i]) > 1e-5:
                forward.add(i if size[i] < size[j] else int(j))
    # a face moves as a whole: the other half of its square goes with it
    for k in list(forward):
        for j in range(len(t)):
            if abs(d[j] - d[k]) < 1e-5 and n[j] @ n[k] > 0.9999 and tone[j].tolist() == tone[k].tolist() \
                    and sum(np.abs(t[j] - v).max(1).min() < 1e-5 for v in t[k]) == 2:
                forward.add(j)
    for k in forward:
        pos[3 * k:3 * k + 3] += n[k] * apart
    print("  %d faces parted from others of another colour in the same plane" % len(forward))
    return pos, nrm, uv


def overlap(a, b, n):
    """Area two triangles of one plane share."""
    u = np.cross(n, (0.0, 1.0, 0.0) if abs(n[1]) < 0.9 else (1.0, 0.0, 0.0))
    u = u / np.linalg.norm(u)
    v = np.cross(n, u)
    flat2 = lambda t: [np.array((p @ u, p @ v)) for p in t]
    poly, cut = flat2(a), flat2(b)
    cross = lambda o, p, q: (p[0] - o[0]) * (q[1] - o[1]) - (p[1] - o[1]) * (q[0] - o[0])
    if cross(*cut) < 0:
        cut = cut[::-1]
    for i in range(3):
        o, p = cut[i], cut[(i + 1) % 3]
        out = []
        for k in range(len(poly)):
            q, r = poly[k], poly[(k + 1) % len(poly)]
            sq, sr = cross(o, p, q), cross(o, p, r)
            if sq >= 0:
                out.append(q)
            if (sq >= 0) != (sr >= 0):
                out.append(q + (r - q) * sq / (sq - sr))
        poly = out
        if len(poly) < 3:
            return 0.0
    return abs(sum(cross(poly[0], poly[k], poly[k + 1]) for k in range(1, len(poly) - 1))) / 2


def join(*rows):
    return tuple(np.concatenate(p) for p in zip(*rows))


def windshield(old):
    """Two curved panes in the place of a fan of 500 slivers: the old glass's surface, its outline tucked under the frame."""
    x, y, z = old[0].T
    a = np.abs(x)
    k = np.linalg.lstsq(np.column_stack([np.ones_like(x), a, a * a, y, a * y]), z, rcond=None)[0]
    surface = lambda u, v: float(np.dot(k, (1, abs(u), u * u, v, abs(u) * v)))
    print("  windshield fits the old glass within %.1f mm" % (1000 * np.abs(np.column_stack([np.ones_like(x), a, a * a, y, a * y]) @ k - z).max()))
    tris, share = [], np.linspace(-1, 1, 9)
    low, high = [], []
    for t in share:
        for row, half, v in ((low, 1.172, 2.216), (high, 1.118, 2.850 + 0.014 * (1 - abs(t)))):
            row.append(np.array((t * half, v, surface(t * half, v))))
    for i in range(len(share) - 1):
        tris += [(low[i], low[i + 1], high[i + 1]), (low[i], high[i + 1], high[i])]
    return flat(tris, old[2][0])


EDGE = 4          # texels of a swatch's own colour around what is mapped on it


def picture(cell, zoom):
    """A cell kept as a picture, enlarged. The game packs the sheet in 4 x 4 blocks, and a block with two colours and a
    cut-out in it comes out red and teal: what is cut out takes the colour beside it, and an opening that touches two
    colours (the edge of the tanker's walkway) is filled, which leaves a solid strip between frame and openings."""
    cell = cell.copy()
    was = cell.copy()
    solid = np.argwhere(was[..., 3] >= 128)
    for y, x in np.argwhere(was[..., 3] < 128):
        gap = np.abs(solid - (y, x)).max(1)
        beside = {tuple(int(c) for c in was[j, i, :3]) for j, i in solid[gap <= 1]}
        near = solid[np.argmin(((solid - (y, x)) ** 2).sum(1))]
        cell[y, x, :3] = max(beside, key=sum) if beside else was[near[0], near[1], :3]
        cell[y, x, 3] = 255 if len(beside) > 1 and zoom < 8 else 0
    return np.kron(cell, np.ones((zoom, zoom, 1), np.uint8))


def swatches(m, old, new):
    """The exterior's colours laid out anew. Every face had a cell of its own, down to one texel wide and right against
    the next, and the game's atlas reads a shade to the side: red corners on the mirrors, brown ones on the roof.
    Now each colour has one swatch with a margin, faces lying on it at one scale, so soot and rust run over them too."""
    size = len(old)
    faces, rows = [], {}
    bary = np.array([(a, b, 1 - a - b) for a in np.linspace(0.02, 0.96, 9) for b in np.linspace(0.02, 0.96, 9) if a + b <= 0.98])
    for node in [n["name"] for n in m.doc["nodes"] if "mesh" in n]:
        prims = m.doc["meshes"][m.doc["nodes"][m.index[node]]["mesh"]]["primitives"]
        if not any("material" in p and m.names[p["material"]] == "kamaz4310" for p in prims):
            continue
        rows[node] = m.corners(node)
        pos, nrm, uv = rows[node]["kamaz4310"]
        uv = uv.copy()
        rows[node]["kamaz4310"] = (pos, nrm, uv)
        for k in range(0, len(pos), 3):
            q = uv[k:k + 3] * size
            at = (bary @ q).astype(int)
            seen = old[at[:, 1], at[:, 0]].astype(int)
            n = np.cross(pos[k + 1] - pos[k], pos[k + 2] - pos[k])
            n = n / max(np.linalg.norm(n), 1e-12)
            if np.ptp(seen, axis=0).max() > 6 or seen[:, 3].min() < 128:         # lamps, ladders: the cell is kept as a picture
                lo, hi = np.floor(q.min(0) + 0.05).astype(int), np.ceil(q.max(0) - 0.05).astype(int)
                key = ("cell", *lo.tolist(), *hi.tolist())
                faces.append((key, node, k, q - lo, None))
            else:
                right = np.cross((0.0, 1.0, 0.0) if abs(n[1]) < 0.9 else (0.0, 0.0, 1.0), n)
                right /= np.linalg.norm(right)
                flat2 = pos[k:k + 3] @ np.column_stack([right, np.cross(n, right)])
                tone = tuple(np.median(seen[:, :3], axis=0).astype(int).tolist())
                plane = (node, *np.round(n * 20).astype(int).tolist(), int(round(float(n @ pos[k]) / 0.01)))
                faces.append((tone, node, k, flat2, plane))
    boxes = {}
    for tone, node, k, at, plane in faces:
        if plane is not None:
            lo, hi = boxes.get((tone, plane), (np.full(2, 1e9), np.full(2, -1e9)))
            boxes[tone, plane] = np.minimum(lo, at.min(0)), np.maximum(hi, at.max(0))
    cells = sorted({f[0] for f in faces if f[4] is None})
    zoom = {c: min(8, max(1, 144 // max(c[3] - c[1], c[4] - c[2]))) for c in cells}
    tones = sorted({f[0] for f in faces if f[4] is not None})
    for scale in range(64, 7, -2):                     # texels a metre, as fine as the rows allow
        want = []
        for tone in tones:
            ext = np.array([b[1] - b[0] for (t, _), b in boxes.items() if t == tone]) * scale
            ext = np.sort(ext, axis=1)                 # long side along the sheet
            want.append((int(max(16, ext[:, 0].max())) + 2 * EDGE + 2, int(max(24, ext[:, 1].max())) + 2 * EDGE + 2, tone))
        want += [((c[4] - c[2]) * zoom[c] + 2 * EDGE, (c[3] - c[1]) * zoom[c] + 2 * EDGE, c) for c in cells]
        place, x, y, tall = {}, 0, 0, 0
        for h, w, key in sorted(want, key=lambda i: (-i[0], -i[1], str(i[2]))):
            if x + w > size:
                x, y, tall = 0, y + tall, 0
            place[key] = (x, y, w, h)
            x, tall = x + w, max(tall, h)
        rows_used = y + tall
        if rows_used <= TOP - 4:
            break
    else:
        raise AssertionError("the exterior's swatches do not fit")
    for key, (x, y, w, h) in place.items():
        if key[0] == "cell":
            part = picture(old[key[2]:key[4], key[1]:key[3]], zoom[key])
            new[y:y + h, x:x + w] = np.pad(part, ((EDGE, EDGE), (EDGE, EDGE), (0, 0)), mode="edge")
        else:
            new[y:y + h, x:x + w] = (*key, 255)
    for tone, node, k, at, plane in faces:
        x, y, w, h = place[tone]
        if plane is None:
            q = np.array((x + EDGE, y + EDGE)) + at * zoom[tone]
        else:
            lo, hi = boxes[tone, plane]
            q, ext = (at - lo) * scale, (hi - lo) * scale
            if ext[1] > ext[0]:
                q, ext = q[:, ::-1], ext[::-1]
            rng = np.random.default_rng(zlib.crc32(repr((tone, plane)).encode()))
            q = q + (x + EDGE, y + EDGE) + rng.random(2) * np.maximum(np.array((w, h)) - 2 * EDGE - ext, 0)
        rows[node]["kamaz4310"][2][k:k + 3] = q / size
    for node, parts in rows.items():
        m.write(node, parts)
    print("  %d exterior colours and %d picture cells on swatches, %d texels a metre, rows to %d" % (len(tones), len(cells), scale, rows_used))


def clean(work, path, new):
    old_sheet = np.asarray(Image.open(os.path.join(work, "paint.png")).convert("RGBA"))
    pixels = old_sheet[..., :3]
    colour = lambda u: pixels[int(u[1] % 1 * len(pixels)), int(u[0] % 1 * len(pixels))]
    with open(os.path.join(work, "outer.json")) as f:
        outer = json.load(f)
    m = Model(path)
    before = sum(len(v) for v in outer["drop"].values())
    sampler = m.doc["textures"][0]["sampler"]
    m.doc["samplers"][sampler] = {"magFilter": 9728, "minFilter": 9728}

    body = m.corners("bodyModel", outer["drop"]["bodyModel"])
    # the floor the road sees, in the colour the old floor had underneath
    uv = underside(m)
    under = []
    for poly in outer["under"]:
        p = np.array(poly)
        under += [(p[0], p[k + 1], p[k]) for k in range(1, len(p) - 1)]
    body["kamaz4310"] = part_faces(join(body["kamaz4310"], flat(under + mounts(), uv)), colour)
    m.write("bodyModel", body)

    glass = m.corners("glass_windshield")["glass_armor:windshield"]
    m.write("glass_windshield", {"glass_armor:windshield": windshield(glass)})
    for name, s in (("door_l", 1), ("door_r", -1)):
        old = m.corners(name)["glass_armor:window"]
        pane = [np.array((s * (1.2060 - (y - 2.256) * 0.0822), y, z)) for z, y in PANE_DOOR]
        tris = [(pane[0], pane[1], pane[2]), (pane[0], pane[2], pane[3])]
        rows = m.corners(name, outer["drop"][name])
        rows["glass_armor:window"] = flat(tris if s < 0 else [t[::-1] for t in tris], old[2][0])
        m.write(name, rows)

    gone = ["steeringWheelModel"]
    for node in list(m.doc["nodes"]):
        kids = [m.doc["nodes"][c]["name"] for c in node.get("children", [])]
        kids = [k for k in kids if k in outer["drop"] and "WheelModel" in k and k != "steeringWheelModel"]
        if not kids:
            continue
        rows = {}
        for k in kids:
            for name, part in m.corners(k, outer["drop"][k]).items():
                rows[name] = join(rows[name], part) if name in rows else part
        m.write(kids[0], rows)
        m.doc["nodes"][m.index[kids[0]]]["name"] = node["name"] + "_mesh"
        gone += kids[1:]
    m.remove(gone)
    swatches(m, old_sheet, new)
    live_panel(m, outer["screen"])
    # the game turns a bone outside its own rest rotation: the column keeps the tilt, the wheel in it has none
    at = m.index["steering_wheel"]
    turning = m.doc["nodes"][at]
    column = {"name": "steering_column", "children": [at], "translation": turning.pop("translation"), "rotation": turning.pop("rotation")}
    parent = next(n for n in m.doc["nodes"] if at in n.get("children", []))
    parent["children"][parent["children"].index(at)] = len(m.doc["nodes"])
    m.doc["nodes"].append(column)
    for node in m.doc["nodes"]:
        if node["name"] in EYES:
            node["translation"] = list(EYES[node["name"]])
    print("  %d nodes merged or dropped, %d left; %d source triangles gone" % (len(gone), len(m.doc["nodes"]), before))
    glb.write(path, m.doc, P.repack(m.doc, bytes(m.blob)))
    print("wrote", path, os.path.getsize(path), "bytes")


def live_panel(m, pieces):
    """The dial faces and lamp blocks as one slot mesh: the game draws the `dash` screen on it (UVs across the panel)."""
    m.doc["materials"].append({"name": "dash_decor", "doubleSided": False, "extras": {"textureSlot": "screen_dash"},
                               "pbrMetallicRoughness": {"baseColorFactor": [0.8, 0.8, 0.8, 1.0], "metallicFactor": 0, "roughnessFactor": 0.6}})
    m.names.append("dash_decor")
    m.doc["nodes"].append({"name": "screen_dash"})
    m.doc["nodes"][m.index["body"]]["children"].append(len(m.doc["nodes"]) - 1)
    m.worlds = worlds_of(m.doc)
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
    pos, nrm, _ = flat(tris, (0, 0))
    m.write("screen_dash", {"dash_decor": (pos, nrm, np.concatenate(uvs))})


def underside(m):
    """Texture spot of the old deck's lower face."""
    pos, nrm, uv = m.corners("bodyModel")["kamaz4310"]
    for k in range(0, len(pos), 3):
        t = pos[k:k + 3]
        if np.ptp(t[:, 1]) < 1e-3 and abs(t[0, 1] - 1.657) < 2e-3 and np.ptp(t[:, 0]) > 1.0 and t[:, 2].min() > 2.15:
            return uv[k:k + 3].mean(0)
    raise AssertionError("old deck not found")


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

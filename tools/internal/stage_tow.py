#!/usr/bin/env python3
"""Model the BGM-71 TOW launcher kit (M220 tube, ITAS sight head) for the Humvee roof hardpoint, in Blender.

    blender -b --factory-startup --python tools/internal/stage_tow.py      (from combinedassault/)
    python3 tools/damage_textures.py <pack>/assets/combinedassault/textures/weapon/tow/tow.png

Geometry, UV atlas, pixel-art paint (flat colour, 1 px panel lines, rivets, stencils), `tow_paint.png` mask (olive
surfaces follow the carrying vehicle's finish), Cycles AO map; exported through the add-on (tools/blender). Clears the
open scene. Kit json (hand-written): hardware/tow.json. damage_textures.py after: damaged / wrecked skins + masks.

Kit frame = humvee `roof_mount_pitch` (trunnion at the origin), glTF axes: +x port, +y up, +z forward. Clearances
fitted to humvee_turret.glb: shield top y 0.155 at z 0.31, pintle head |x| <= 0.113 below y 0.04.
"""
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Vector

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path[:0] = [os.path.join(ROOT, "tools"), os.path.join(ROOT, "tools", "blender")]
import ca_validate  # noqa: E402
import combinedassault_tools as cat  # noqa: E402
import glb  # noqa: E402

PACK = os.path.join(ROOT, "src", "main", "resources", "combinedassault_packs", "combinedassault")
ASSETS = os.path.join(PACK, "assets", "combinedassault")
TEXTURES = os.path.join(ASSETS, "textures", "weapon", "tow")
MODEL = os.path.join(ASSETS, "models", "weapon", "tow", "tow.glb")
KIT = os.path.join(PACK, "combinedassault", "combinedassault", "hardware", "tow.json")

DENSITY = 116.0  # texels per block, the Humvee doors'
TUBE = (-0.17, 0.34)  # launch tube axis (x, y)
BREECH, MUZZLE = -0.66, 0.86  # tube ends (z)
EYE = (0.05, 0.37)  # eyepiece axis (x, y)

PAINT = {
    "olive": (92, 101, 58), "olive_dk": (74, 82, 48), "box": (84, 92, 53), "metal": (66, 69, 60),
    "steel": (92, 94, 88), "black": (36, 36, 36), "bore": (15, 15, 14), "cable": (28, 28, 28),
    "can": (112, 108, 70), "cap": (158, 142, 98), "yellow": (196, 160, 46),
    "glass": (20, 30, 42), "glass_green": (30, 86, 62), "glass_amber": (168, 76, 16),
}
GLASS = {"glass", "glass_green", "glass_amber"}
# Vehicle paint (spray can finishes) takes these. One hue, so their ratios to the mask colour stay neutral shades of
# any paint; gunmetal, rubber, glass, ammunition and markings keep their own.
PAINTED = {"olive", "olive_dk", "box"}
# Mask rgb = the colour a texel is measured against: the launch tube's, so the tube lands on the paint exactly as
# the Humvee's panels do (mask = its tan).
PAINT_REFERENCE = "olive"
STENCIL = (196, 192, 160)

FONT = {
    "0": "111 101 101 101 111", "1": "010 110 010 010 111", "2": "111 001 111 100 111",
    "7": "111 001 010 010 010", "A": "010 101 111 101 101", "B": "110 101 110 101 110",
    "G": "011 100 101 101 011", "I": "111 010 010 010 111", "M": "10001 11011 10101 10001 10001",
    "O": "111 101 101 101 111", "S": "011 100 010 001 110", "T": "111 010 010 010 010",
    "W": "10001 10001 10101 11011 10001", "-": "000 000 111 000 000", " ": "000 000 000 000 000",
}


def v(p):
    return Vector(p)


def blender(p):
    """glTF (x, y, z) -> Blender (x, -z, y)."""
    return (p[0], -p[2], p[1])


def axis_point(axis, a, b, t):
    """Cross-section (a, b) at t along `axis`; cyclic, so handedness holds."""
    return {"z": (a, b, t), "x": (t, a, b), "y": (b, t, a)}[axis]


class Chart:
    """One UV island: flat colour + decals; `local` maps a model point into the chart (m)."""

    def __init__(self, paint, size, local, outline):
        self.paint, self.size, self.local, self.outline = paint, size, local, outline
        self.faces = []  # (points, chart coords)
        self.decals = []
        self.at = (0, 0)

    def pixels(self):
        return max(1, round(self.size[0] * DENSITY)), max(1, round(self.size[1] * DENSITY))

    def px(self, uv):
        w, h = self.pixels()
        return uv[0] / self.size[0] * w, uv[1] / self.size[1] * h

    # decals take model points
    def rivet(self, p):
        self.decals.append(("rivet", self.local(p)))
        return self

    def rivets(self, *points):
        for p in points:
            self.rivet(p)
        return self

    def line(self, a, b, shade=0.62):
        self.decals.append(("line", self.local(a), self.local(b), shade))
        return self

    def loop(self, *points, shade=0.62):
        for i, p in enumerate(points):
            self.line(p, points[(i + 1) % len(points)], shade)
        return self

    def band(self, v0, v1, colour):
        """Stripe across a lathe side chart, v in chart metres."""
        self.decals.append(("band", v0, v1, colour))
        return self

    def text(self, anchor, string, colour=STENCIL, turn=False):
        """Centred on anchor; turn: advance along chart +v, glyph up = chart -u."""
        self.decals.append(("text", self.local(anchor), string, colour, turn))
        return self


class Node:
    def __init__(self, name):
        self.name = name
        self.charts = []

    # ------------------------------------------------------------ planar

    def face(self, paint, points, normal, outline=True):
        """Planar polygon as its own chart, upright as seen from outside; wound to face `normal`."""
        points = [v(p) for p in points]
        n = v(normal).normalized()
        newell = Vector((0, 0, 0))
        for i, p in enumerate(points):
            newell += p.cross(points[(i + 1) % len(points)])
        if newell.dot(n) < 0:
            points.reverse()
        up = v((0, 1, 0)) if abs(n.y) < 0.9 else v((0, 0, 1))
        up = (up - n * up.dot(n)).normalized()
        right = (-n).cross(up).normalized()
        u0 = min(p.dot(right) for p in points)
        w0 = min(p.dot(up) for p in points)
        size = (max(max(p.dot(right) for p in points) - u0, 1e-3),
                max(max(p.dot(up) for p in points) - w0, 1e-3))
        chart = Chart(paint, size, lambda q: (v(q).dot(right) - u0, v(q).dot(up) - w0), outline)
        chart.faces.append((points, [chart.local(p) for p in points]))
        self.charts.append(chart)
        return chart

    def prism(self, paint, axis, section, t0, t1, outline=True):
        """Polygon `section` extruded along `axis`. Returns {"s<i>": side of edge i, "t0", "t1": caps}."""
        area = sum(section[i][0] * section[(i + 1) % len(section)][1]
                   - section[(i + 1) % len(section)][0] * section[i][1] for i in range(len(section)))
        ring = list(section) if area > 0 else list(reversed(section))
        out = {}
        for i, a in enumerate(ring):
            b = ring[(i + 1) % len(ring)]
            normal = axis_point(axis, b[1] - a[1], a[0] - b[0], 0.0)
            quad = [axis_point(axis, a[0], a[1], t0), axis_point(axis, b[0], b[1], t0),
                    axis_point(axis, b[0], b[1], t1), axis_point(axis, a[0], a[1], t1)]
            out["s%d" % i] = self.face(paint, quad, normal, outline)
        for key, t, sign in (("t0", t0, -1), ("t1", t1, 1)):
            out[key] = self.face(paint, [axis_point(axis, a, b, t) for a, b in ring],
                                 axis_point(axis, 0, 0, sign), outline)
        return out

    def box(self, paint, x, y, z, outline=True):
        """Axis box; returns charts by outward direction "+x" .. "-z"."""
        (x0, x1), (y0, y1), (z0, z1) = x, y, z
        sides = {
            "+x": [(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)],
            "-x": [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)],
            "+y": [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
            "-y": [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)],
            "+z": [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)],
            "-z": [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)],
        }
        normals = {"+x": (1, 0, 0), "-x": (-1, 0, 0), "+y": (0, 1, 0), "-y": (0, -1, 0),
                   "+z": (0, 0, 1), "-z": (0, 0, -1)}
        return {k: self.face(paint, q, normals[k], outline) for k, q in sides.items()}

    # ------------------------------------------------------------ round

    def lathe(self, axis, centre, profile, paints, sides, phase=0.5, outline=True):
        """Revolve (t, r) polyline about `axis` through `centre`; solid right of travel in (t, r), normal (-dr, dt).
        paints: one per segment, or one for all. Returns a chart per segment."""
        if isinstance(paints, str):
            paints = [paints] * (len(profile) - 1)
        assert len(paints) == len(profile) - 1, (len(paints), len(profile) - 1)
        angle = [2 * math.pi * (k + phase) / sides for k in range(sides + 1)]
        ca, cb = centre

        def point(t, r, k):
            return v(axis_point(axis, ca + r * math.cos(angle[k]), cb + r * math.sin(angle[k]), t))

        out = []
        for (t0, r0), (t1, r1), paint in zip(profile, profile[1:], paints):
            dt, dr = t1 - t0, r1 - r0
            length = math.hypot(dt, dr)
            rmax = max(r0, r1)
            flat = abs(dt) < 1e-6
            if flat:
                def local(q, rmax=rmax):
                    a, b = {"z": (q[0], q[1]), "x": (q[1], q[2]), "y": (q[2], q[0])}[axis]
                    return a - ca + rmax, b - cb + rmax
                chart = Chart(paint, (2 * rmax, 2 * rmax), local, False)
                chart.radius = rmax
            else:
                around = 2 * math.pi * rmax

                def local(q, around=around, t0=t0, dt=dt, length=length):
                    t = {"z": q[2], "x": q[0], "y": q[1]}[axis]
                    a, b = {"z": (q[0], q[1]), "x": (q[1], q[2]), "y": (q[2], q[0])}[axis]
                    turn = (math.atan2(b - cb, a - ca) / (2 * math.pi) - phase / sides) % 1.0
                    return turn * around, (t - t0) / dt * length

                chart = Chart(paint, (around, length), local, outline)
                chart.lathe_side = True
            for k in range(sides):
                corners = [(t0, r0, k, 0), (t0, r0, k + 1, 0), (t1, r1, k + 1, 1), (t1, r1, k, 1)]
                if r0 < 1e-6:
                    corners.pop(1)
                elif r1 < 1e-6:
                    corners.pop(2)
                points = [point(t, r, j) for t, r, j, _ in corners]
                if flat:
                    uv = [chart.local(p) for p in points]
                else:
                    uv = [(j / sides * chart.size[0], end * length) for _, _, j, end in corners]
                mid = (angle[k] + angle[k + 1]) / 2
                normal = v(axis_point(axis, dt * math.cos(mid), dt * math.sin(mid), -dr))
                newell = Vector((0, 0, 0))
                for i, p in enumerate(points):
                    newell += p.cross(points[(i + 1) % len(points)])
                if newell.dot(normal) < 0:
                    points.reverse()
                    uv.reverse()
                chart.faces.append((points, uv))
            self.charts.append(chart)
            out.append(chart)
        return out

    def rod(self, paint, axis, centre, t0, t1, radius, sides=8, cap=None):
        """Closed cylinder; returns (cap t0, side, cap t1)."""
        return self.lathe(axis, centre, [(t0, 0), (t0, radius), (t1, radius), (t1, 0)],
                          [cap or paint, paint, cap or paint], sides, outline=False)

    def cable(self, paint, points, radius, sides=5):
        """Open-ended segments overlapping at the joints."""
        points = [v(p) for p in points]
        for i, (a, b) in enumerate(zip(points, points[1:])):
            axis = (b - a).normalized()
            a2 = a - axis * radius * (0.6 if i else 0)
            b2 = b + axis * radius * (0.6 if i < len(points) - 2 else 0)
            side = axis.orthogonal().normalized()
            other = axis.cross(side)
            ring = [side * math.cos(2 * math.pi * k / sides) * radius
                    + other * math.sin(2 * math.pi * k / sides) * radius for k in range(sides)]
            for k in range(sides):
                quad = [a2 + ring[k], a2 + ring[(k + 1) % sides], b2 + ring[(k + 1) % sides], b2 + ring[k]]
                self.face(paint, quad, ring[k] + ring[(k + 1) % sides], outline=False)


def chamfered(x0, x1, y0, y1, c):
    return [(x0 + c, y0), (x1 - c, y0), (x1, y0 + c), (x1, y1 - c), (x1 - c, y1), (x0 + c, y1), (x0, y1 - c),
            (x0, y0 + c)]


# ---------------------------------------------------------------- parts


def yoke(n):
    """Trunnion cradle over the pintle head; the pitch axis is x through the origin."""
    side = [(-0.045, -0.03), (-0.045, 0.03), (-0.016, 0.058), (0.062, 0.062), (0.062, -0.062), (-0.016, -0.058)]  # (y, z)
    for s in (1, -1):
        cheek = n.prism("metal", "x", side, *sorted((s * 0.117, s * 0.148)))  # bites the pin ends (0.119)
        cheek["t1" if s > 0 else "t0"].rivets((s * 0.148, 0.048, -0.045), (s * 0.148, 0.048, 0.045),
                                              (s * 0.148, -0.018, -0.044), (s * 0.148, -0.018, 0.044))
        n.lathe("x", (0, 0), [(s * 0.148, 0.034), (s * 0.162, 0.034), (s * 0.162, 0)] if s > 0 else
                [(s * 0.162, 0), (s * 0.162, 0.034), (s * 0.148, 0.034)], "steel", 8, outline=False)
        n.rod("black", "x", (0, 0), *sorted((s * 0.162, s * 0.172)), 0.012, 6)
    bridge = n.box("metal", (-0.172, 0.148), (0.062, 0.095), (-0.085, 0.085))
    for z in (-0.066, 0.066):
        bridge["+z" if z > 0 else "-z"].rivets((-0.13, 0.078, z), (0.11, 0.078, z))


def traversing_unit(n):
    n.lathe("y", (0.0, -0.03), [(0.095, 0), (0.095, 0.105), (0.116, 0.105), (0.116, 0)], "steel", 12)
    body = n.prism("metal", "z", chamfered(-0.172, 0.118, 0.115, 0.216, 0.026), -0.17, 0.135)
    body["t0"].loop((-0.13, 0.135, -0.17), (0.075, 0.135, -0.17), (0.075, 0.196, -0.17), (-0.13, 0.196, -0.17))
    body["t0"].rivets((-0.115, 0.148, -0.17), (-0.115, 0.183, -0.17), (0.06, 0.148, -0.17), (0.06, 0.183, -0.17))
    body["s2"].rivets((0.118, 0.152, -0.13), (0.118, 0.182, -0.13), (0.118, 0.152, 0.095), (0.118, 0.182, 0.095))
    body["s2"].line((0.118, 0.145, -0.05), (0.118, 0.19, -0.05))
    # elevation drum, starboard: housing, bolted flange, hub
    centre = (0.14, -0.02)
    n.lathe("x", centre, [(-0.236, 0), (-0.236, 0.016), (-0.228, 0.016), (-0.228, 0.052), (-0.214, 0.052),
                          (-0.214, 0.069), (-0.17, 0.069), (-0.17, 0)],
            ["black", "black", "steel", "steel", "metal", "metal", "metal"], 12, outline=False)
    for k in range(6):
        a = math.pi / 3 * k + math.pi / 6
        n.rod("black", "x", (centre[0] + 0.037 * math.cos(a), centre[1] + 0.037 * math.sin(a)),
              -0.235, -0.228, 0.0075, 6)
    # tube saddles and rail
    cx, cy = TUBE
    section = [(cx - 0.096, 0.213), (cx + 0.092, 0.213), (cx + 0.104, 0.292), (cx + 0.07, 0.262), (cx, 0.236),
               (cx - 0.07, 0.262), (cx - 0.104, 0.292)]
    for z0, z1 in ((-0.145, -0.088), (0.068, 0.125)):
        saddle = n.prism("metal", "z", section, z0, z1)
        for key, z in (("t0", z0), ("t1", z1)):
            saddle[key].rivets((cx - 0.07, 0.232, z), (cx + 0.066, 0.232, z))
        n.lathe("z", TUBE, [(z0 + 0.006, 0.096), (z0 + 0.006, 0.108), (z1 - 0.006, 0.108), (z1 - 0.006, 0.096)],
                "metal", 14, outline=False)
    n.box("metal", (-0.205, -0.135), (0.2, 0.232), (-0.215, 0.185))
    # sight mount
    n.box("metal", (-0.056, 0.092), (0.214, 0.252), (-0.15, 0.085))


def launch_tube(n):
    """M220 tube: open both ends, aft latch ring, stiffening bands, flared muzzle."""
    profile = [(-0.552, 0), (-0.552, 0.089), (BREECH, 0.089), (BREECH, 0.113), (-0.592, 0.113), (-0.592, 0.098),
               (-0.405, 0.098), (-0.405, 0.106), (-0.362, 0.106), (-0.362, 0.098),
               (0.292, 0.098), (0.292, 0.106), (0.336, 0.106), (0.336, 0.098),
               (0.545, 0.098), (0.545, 0.106), (0.615, 0.106), (0.615, 0.098),
               (0.79, 0.116), (0.79, 0.123), (MUZZLE, 0.123), (MUZZLE, 0.093), (0.7, 0.093), (0.7, 0)]
    paints = ["bore", "bore", "olive_dk", "olive_dk", "olive_dk", "olive",
              "olive_dk", "olive_dk", "olive_dk", "olive",
              "olive_dk", "olive_dk", "olive_dk", "olive",
              "olive_dk", "olive_dk", "olive_dk", "olive",
              "olive_dk", "olive_dk", "olive_dk", "bore", "bore"]
    segments = n.lathe("z", TUBE, profile, paints, 14)
    cx, cy = TUBE

    def starboard(z, up=0.0):
        return (cx - 0.098 * math.cos(up), cy + 0.098 * math.sin(up), z)

    long_run = segments[9]  # z -0.362 .. 0.292
    long_run.text(starboard(-0.253, 0.12), "BGM-71", turn=True)  # between the saddle straps
    long_run.text(starboard(-0.012, 0.12), "TOW", turn=True)
    long_run.line((cx, cy + 0.098, -0.35), (cx, cy + 0.098, 0.28), 0.8)
    segments[13].text(starboard(0.44, 0.12), "M220", turn=True)
    # aft latch and muzzle sling lug
    latch = n.box("metal", (cx - 0.025, cx + 0.025), (cy + 0.106, cy + 0.134), (-0.652, -0.6))
    latch["+y"].rivet((cx, cy + 0.134, -0.626))
    n.box("black", (cx - 0.014, cx + 0.014), (cy + 0.134, cy + 0.144), (-0.645, -0.628), outline=False)
    n.box("metal", (cx - 0.136, cx - 0.106), (cy - 0.016, cy + 0.016), (0.56, 0.598))


def sight(n):
    """ITAS target acquisition subsystem on the port side: day / thermal windows, rangefinder head, eyepiece."""
    body = n.prism("olive_dk", "z", chamfered(-0.058, 0.168, 0.25, 0.45, 0.03), -0.3, 0.11)
    port = body["s2"]
    port.loop((0.168, 0.29, -0.27), (0.168, 0.29, -0.12), (0.168, 0.41, -0.12), (0.168, 0.41, -0.27))
    port.rivets((0.168, 0.303, -0.255), (0.168, 0.397, -0.255), (0.168, 0.303, -0.135), (0.168, 0.397, -0.135))
    port.text((0.168, 0.35, 0.0), "ITAS")
    top = body["s4"]
    top.line((-0.02, 0.45, -0.2), (0.13, 0.45, -0.2))
    back = body["t0"]
    back.loop((-0.035, 0.272, -0.3), (0.145, 0.272, -0.3), (0.145, 0.31, -0.3), (-0.035, 0.31, -0.3))
    back.rivets((-0.015, 0.291, -0.3), (0.02, 0.291, -0.3), (0.055, 0.291, -0.3))
    back.rivets((-0.04, 0.425, -0.3), (0.145, 0.425, -0.3))
    # front plate, two windows in bezels
    plate = n.prism("olive", "z", chamfered(-0.063, 0.173, 0.256, 0.444, 0.026), 0.11, 0.128)["t1"]
    plate.rivets((-0.046, 0.28, 0.128), (0.156, 0.28, 0.128), (-0.046, 0.42, 0.128), (0.156, 0.42, 0.128))
    for x, radius, glass in ((0.0, 0.052, "glass"), (0.11, 0.052, "glass_green")):
        n.lathe("z", (x, 0.352), [(0.128, radius), (0.178, radius), (0.178, radius - 0.01),
                                  (0.158, radius - 0.01), (0.158, 0)],
                ["olive", "black", "bore", glass], 12, outline=False)
    # rangefinder / designator head
    head = n.prism("olive", "z", chamfered(-0.032, 0.138, 0.45, 0.548, 0.026), -0.175, 0.072)
    head["s2"].loop((0.138, 0.485, -0.14), (0.138, 0.485, 0.04), (0.138, 0.515, 0.04), (0.138, 0.515, -0.14))
    head["t0"].rivets((-0.005, 0.475, -0.175), (0.11, 0.475, -0.175), (-0.005, 0.522, -0.175),
                      (0.11, 0.522, -0.175))
    head["s4"].line((-0.006, 0.548, -0.05), (0.112, 0.548, -0.05))
    n.lathe("z", (0.036, 0.499), [(0.072, 0.042), (0.112, 0.042), (0.112, 0.034), (0.096, 0.034), (0.096, 0)],
            ["olive_dk", "black", "bore", "glass"], 12, outline=False)
    n.lathe("z", (0.108, 0.488), [(0.072, 0.019), (0.09, 0.019), (0.09, 0.013), (0.082, 0.013), (0.082, 0)],
            ["olive_dk", "black", "bore", "glass_amber"], 8, outline=False)
    # eyepiece: collar, tube, rubber cup with a recess for the lens
    n.lathe("z", EYE, [(-0.391, 0), (-0.391, 0.032), (-0.404, 0.036), (-0.404, 0.045), (-0.372, 0.041),
                       (-0.372, 0.029), (-0.322, 0.029), (-0.322, 0.041), (-0.3, 0.041)],
            ["bore", "bore", "black", "black", "black", "metal", "metal", "metal"], 12, outline=False)
    # focus / mode knobs
    n.rod("steel", "x", (0.4, -0.215), 0.168, 0.194, 0.022, 8)
    n.rod("black", "x", (0.4, -0.215), 0.194, 0.202, 0.011, 6)
    n.rod("steel", "x", (0.308, -0.06), 0.168, 0.184, 0.015, 8)
    n.rod("black", "y", (-0.1, 0.095), 0.548, 0.566, 0.018, 8)


def boxes(n):
    # battery box, port, front low
    box = n.box("box", (0.176, 0.308), (-0.036, 0.138), (-0.072, 0.19))
    port = box["+x"]
    port.loop((0.308, -0.02, -0.056), (0.308, -0.02, 0.174), (0.308, 0.12, 0.174), (0.308, 0.12, -0.056))
    port.rivets((0.308, -0.006, -0.04), (0.308, -0.006, 0.158), (0.308, 0.105, -0.04), (0.308, 0.105, 0.158))
    port.text((0.308, 0.065, 0.06), "BATT")
    port.line((0.308, 0.032, -0.01), (0.308, 0.032, 0.13), 1.35)
    front = box["+z"]
    front.rivets((0.192, -0.02, 0.19), (0.292, -0.02, 0.19), (0.192, 0.122, 0.19), (0.292, 0.122, 0.19))
    box["-z"].rivets((0.192, -0.02, -0.072), (0.292, -0.02, -0.072), (0.192, 0.122, -0.072), (0.292, 0.122, -0.072))
    lid = n.box("olive_dk", (0.172, 0.312), (0.138, 0.154), (-0.076, 0.194))
    lid["+y"].rivets((0.186, 0.154, -0.06), (0.298, 0.154, -0.06), (0.186, 0.154, 0.178), (0.298, 0.154, 0.178))
    for z in (-0.025, 0.14):
        n.box("steel", (0.31, 0.32), (0.108, 0.148), (z - 0.016, z + 0.016), outline=False)
    n.box("metal", (0.15, 0.178), (0.004, 0.052), (-0.045, 0.045))
    # interface box, starboard, rear low
    side = n.box("metal", (-0.288, -0.186), (-0.012, 0.064), (-0.205, -0.068))
    side["-x"].loop((-0.288, 0.0, -0.19), (-0.288, 0.0, -0.083), (-0.288, 0.052, -0.083), (-0.288, 0.052, -0.19))
    side["-x"].rivets((-0.288, 0.013, -0.176), (-0.288, 0.039, -0.097))
    n.rod("steel", "z", (-0.237, 0.026), -0.228, -0.205, 0.015, 8, cap="black")
    n.box("metal", (-0.188, -0.15), (0.008, 0.044), (-0.115, -0.078))
    # cables
    n.cable("cable", [(0.262, 0.15, -0.052), (0.255, 0.222, -0.15), (0.215, 0.3, -0.235), (0.162, 0.305, -0.248)],
            0.0105)
    n.cable("cable", [(-0.237, 0.026, -0.226), (-0.228, 0.04, -0.272), (-0.15, 0.092, -0.262),
                      (-0.11, 0.135, -0.168)], 0.009)


def grips(n):
    """Gunner's handles behind the traversing unit; trigger on the right one."""
    n.box("metal", (-0.026, 0.026), (0.092, 0.122), (-0.5, -0.165))
    n.rod("metal", "x", (0.108, -0.5), -0.165, 0.165, 0.016, 8)
    for s in (1, -1):
        x = s * 0.155
        n.lathe("y", (-0.5, x), [(0.0, 0), (0.0, 0.025), (0.012, 0.025), (0.012, 0.022), (0.092, 0.022),
                                 (0.092, 0.027), (0.128, 0.027), (0.128, 0)],
                ["steel", "steel", "black", "black", "metal", "metal", "metal"], 8, outline=False)
    n.box("black", (-0.162, -0.148), (0.05, 0.088), (-0.478, -0.458), outline=False)
    n.box("steel", (0.148, 0.162), (0.128, 0.14), (-0.507, -0.493), outline=False)


def missile(n):
    """Loaded container: frangible front cover and aft connector show past the tube ends (node `ammo_can`)."""
    profile = [(-0.682, 0), (-0.682, 0.046), (-0.666, 0.046), (-0.666, 0.086), (0.852, 0.086), (0.876, 0.086),
               (0.876, 0.068), (0.866, 0.068), (0.866, 0.022), (0.872, 0.022), (0.872, 0)]
    paints = ["steel", "steel", "can", "can", "yellow", "yellow", "yellow", "cap", "metal", "metal"]
    segments = n.lathe("z", TUBE, profile, paints, 14, outline=False)
    cx, cy = TUBE
    aft = segments[2]
    for k in range(4):
        a = math.pi / 2 * k + math.pi / 4
        aft.rivet((cx + 0.066 * math.cos(a), cy + 0.066 * math.sin(a), -0.666))
    segments[3].band(0.1, 0.13, PAINT["yellow"])
    segments[3].band(1.36, 1.39, (112, 78, 46))
    segments[3].text((cx - 0.086, cy, 0.1), "BGM-71", turn=True)
    cover = segments[7]
    for k in range(6):
        a = math.pi / 3 * k
        cover.line((cx + 0.024 * math.cos(a), cy + 0.024 * math.sin(a), 0.866),
                   (cx + 0.066 * math.cos(a), cy + 0.066 * math.sin(a), 0.866), 0.78)


def lens(n):
    """sight_lens: disc on the eyepiece, facing the eye."""
    ring = [(EYE[0] + 0.03 * math.cos(2 * math.pi * k / 16), EYE[1] + 0.03 * math.sin(2 * math.pi * k / 16),
             -0.3925) for k in range(16)]
    n.face("glass", ring, (0, 0, -1), outline=False).radius = 0.03


# ---------------------------------------------------------------- atlas


def pack(charts):
    """Shelf pack with 2 px gutters into the smallest power-of-two square."""
    order = sorted(charts, key=lambda c: (-c.pixels()[1], -c.pixels()[0]))
    for size in (256, 512, 1024):
        x = y = shelf = 0
        ok = True
        for chart in order:
            w, h = chart.pixels()
            if x + w + 2 > size:
                x, y, shelf = 0, y + shelf, 0
            if w + 2 > size or y + h + 2 > size:
                ok = False
                break
            chart.at = (x + 1, y + 1)
            x += w + 2
            shelf = max(shelf, h + 2)
        if ok:
            return size
    raise SystemExit("atlas overflow")


def shade(colour, f):
    return np.clip(np.asarray(colour, float) * f, 0, 255)


def paint_chart(chart, rng):
    """(RGB tile, vehicle paint coverage 0 / 1), row 0 = chart top."""
    w, h = chart.pixels()
    base = np.asarray(PAINT[chart.paint], float)
    tile = np.empty((h, w, 3))
    tile[:] = base
    tile += rng.integers(-1, 2, (h, w, 1))
    cover = np.full((h, w), chart.paint in PAINTED)  # panel lines and rivets are shades of it: painted too

    def put(x, y, colour, marking=False):
        """x right, y up (texels); marking: stays its own colour under vehicle paint."""
        xi, yi = int(math.floor(x)), int(math.floor(y))
        if 0 <= xi < w and 0 <= yi < h:
            tile[h - 1 - yi, xi] = colour
            if marking:
                cover[h - 1 - yi, xi] = False

    def stroke(a, b, colour):
        ax, ay = min(a[0], w - 0.5), min(a[1], h - 0.5)
        bx, by = min(b[0], w - 0.5), min(b[1], h - 0.5)
        steps = max(1, int(math.ceil(max(abs(bx - ax), abs(by - ay)) * 2)))
        for i in range(steps + 1):
            t = i / steps
            put(ax + (bx - ax) * t, ay + (by - ay) * t, colour)

    if chart.paint in GLASS:
        yy, xx = np.mgrid[0:h, 0:w]
        dx, dy = (xx + 0.5) / w * 2 - 1, (yy + 0.5) / h * 2 - 1
        r = np.hypot(dx, dy)
        f = 1.45 - 0.75 * r + 0.14 * np.sin(r * 11)
        tile = np.clip(base * f[..., None], 0, 255)
        glint = (np.abs(dx + dy + 0.55) < 0.17) & (r < 0.82)
        tile[glint] = shade(base, 2.3) + 28
        spot = np.hypot(dx - 0.32, dy - 0.34) < 0.13
        tile[spot] = (214, 226, 232)
        return tile, cover
    if hasattr(chart, "radius"):  # disc / annulus: rim shading only
        yy, xx = np.mgrid[0:h, 0:w]
        r = np.hypot((xx + 0.5) / w * 2 - 1, (yy + 0.5) / h * 2 - 1)
        if w >= 8 and chart.paint not in ("bore", "black"):
            tile[r > 1 - 2.2 / w] *= 0.8
    elif chart.outline and w >= 5 and h >= 5:
        if getattr(chart, "lathe_side", False):
            stroke((0, 0), (w, 0), shade(base, 0.7))
            stroke((0, h), (w, h), shade(base, 1.2))
        else:
            for points, uv in chart.faces:
                pts = [chart.px(p) for p in uv]
                for i, a in enumerate(pts):
                    b = pts[(i + 1) % len(pts)]
                    top = a[1] > h - 0.6 and b[1] > h - 0.6
                    stroke(a, b, shade(base, 1.24 if top else 0.72))
    for decal in chart.decals:
        kind = decal[0]
        if kind == "rivet":
            x, y = chart.px(decal[1])
            x, y = int(round(x)) - 1, int(round(y)) - 1
            for ix, iy in ((0, 0), (1, 0), (1, 1)):
                put(x + ix, y + iy, shade(base, 0.52))
            put(x, y + 1, shade(base, 1.38))
        elif kind == "line":
            a, b = chart.px(decal[1]), chart.px(decal[2])
            stroke(a, b, shade(base, decal[3]))
            if abs(a[1] - b[1]) < 0.5 and decal[3] < 1:  # lit lower lip under a groove
                stroke((a[0], a[1] - 1), (b[0], b[1] - 1), shade(base, 1.16))
        elif kind == "band":
            for y in range(int(round(decal[1] * DENSITY)), int(round(decal[2] * DENSITY))):
                for x in range(w):
                    put(x, y, decal[3], marking=True)
        elif kind == "text":
            _, anchor, string, colour, turn = decal
            ax, ay = chart.px(anchor)
            glyphs = [FONT[ch].split() for ch in string]
            start = -(sum(len(g[0]) + 1 for g in glyphs) - 1) / 2
            for glyph in glyphs:
                for row, bits in enumerate(glyph):
                    for col, bit in enumerate(bits):
                        if bit != "1":
                            continue
                        along, up = start + col, 2 - row
                        if turn:
                            put(round(ax) - up, ay + along, colour, marking=True)
                        else:
                            put(ax + along, round(ay) + up, colour, marking=True)
                start += len(glyph[0]) + 1
    return tile, cover


def atlas(charts, size):
    """(base colour, paint coverage), gutters repeating each chart's edge."""
    rng = np.random.default_rng(71)
    image = np.empty((size, size, 3))
    image[:] = PAINT["metal"]
    coverage = np.zeros((size, size), bool)
    for chart in charts:
        tile, cover = paint_chart(chart, rng)
        x, y = chart.at
        h, w = tile.shape[:2]
        image[y - 1:y + h + 1, x - 1:x + w + 1] = np.pad(tile, ((1, 1), (1, 1), (0, 0)), mode="edge")
        coverage[y - 1:y + h + 1, x - 1:x + w + 1] = np.pad(cover, 1, mode="edge")
    return image, coverage


def save_png(name, rgb, path, alpha=None):
    size = rgb.shape[0]
    image = bpy.data.images.new(name, size, size, alpha=True)
    rgba = np.ones((size, size, 4), np.float32)
    rgba[..., :3] = np.round(rgb[::-1]) / 255.0
    if alpha is not None:
        rgba[..., 3] = alpha[::-1]
    image.pixels.foreach_set(rgba.ravel())
    image.filepath_raw = path
    image.file_format = "PNG"
    image.save()
    bpy.data.images.remove(image)


# ---------------------------------------------------------------- scene


def clear():
    for obj in list(bpy.data.objects):
        bpy.data.objects.remove(obj, do_unlink=True)
    for blocks in (bpy.data.meshes, bpy.data.materials, bpy.data.images, bpy.data.actions):
        for block in list(blocks):
            if block.users == 0 or blocks is bpy.data.actions:
                blocks.remove(block)


def mesh_object(node, size, materials, parent=None):
    verts, faces, uvs, slots = [], [], [], []
    for chart in node.charts:
        x, y = chart.at
        h = chart.pixels()[1]
        for points, uv in chart.faces:
            faces.append(list(range(len(verts), len(verts) + len(points))))
            verts += [blender(p) for p in points]
            for p in uv:
                a, b = chart.px(p)
                uvs.append(((x + a) / size, 1 - (y + h - b) / size))
            slots.append(1 if chart.paint in GLASS else 0)
    mesh = bpy.data.meshes.new(node.name)
    mesh.from_pydata(verts, [], faces)
    layer = mesh.uv_layers.new(name="UVMap")
    for loop, uv in zip(layer.data, uvs):
        loop.uv = uv
    used = sorted(set(slots))
    for i in used:
        mesh.materials.append(materials[i])
    for polygon, slot in zip(mesh.polygons, slots):
        polygon.material_index = used.index(slot)
        polygon.use_smooth = False
    obj = bpy.data.objects.new(node.name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    obj.parent = parent
    return obj


def socket(name, field, at, parent, scale=None, **settings):
    obj = bpy.data.objects.new(name, None)
    bpy.context.scene.collection.objects.link(obj)
    obj.parent = parent
    obj.location = blender(at)
    obj.empty_display_size = 0.04
    if scale:
        obj.scale = (1.0, scale, 1.0)  # Blender Y = glTF Z
    obj.combinedassault.role = "SOCKET"
    obj.combinedassault.field = field
    for key, value in settings.items():
        setattr(obj.combinedassault, key, value)
    return obj


def reload_clip(can):
    """Spent container drawn out of the breech, fresh one run home. p 0 and 1 = loaded."""
    keys = [(1, 0.0, 0.0), (6, 0.0, 0.0), (16, -0.9, 0.0), (22, -1.56, 0.0), (28, -1.6, -0.06),
            (34, -1.6, -0.06), (40, -1.56, 0.0), (47, -0.8, 0.0), (54, -0.04, 0.0), (57, 0.0, 0.0), (61, 0.0, 0.0)]
    for frame, along, drop in keys:
        can.location = blender((0.0, drop, along))
        can.keyframe_insert("location", frame=frame)
    can.location = (0.0, 0.0, 0.0)
    can.animation_data.action.name = "reload"
    bpy.context.scene.frame_start, bpy.context.scene.frame_end = 1, 61
    bpy.context.scene.frame_set(1)


def bake_ao(objects, materials, size):
    """Cycles AO, each object alone (the container is baked outside its tube)."""
    scene = bpy.context.scene
    image = bpy.data.images.new("tow_ao_bake", size, size, alpha=True)
    image.generated_color = (1, 1, 1, 1)
    nodes = []
    for material in materials:
        node = material.node_tree.nodes.new("ShaderNodeTexImage")
        node.image = image
        material.node_tree.nodes.active = node
        nodes.append(node)
    previous = scene.render.engine
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 96
    if scene.world is None:
        scene.world = bpy.data.worlds.new("World")
    scene.world.light_settings.distance = 0.22
    for obj in objects:
        for other in scene.objects:
            other.hide_render = other is not obj
            other.select_set(False)
        obj.select_set(True)
        bpy.context.view_layer.objects.active = obj
        bpy.ops.object.bake(type="AO", margin=1, use_clear=False)
    for other in scene.objects:
        other.hide_render = False
    pixels = np.empty(size * size * 4, np.float32)
    image.pixels.foreach_get(pixels)
    ao = pixels.reshape(size, size, 4)[::-1, :, 0]
    for material, node in zip(materials, nodes):
        material.node_tree.nodes.remove(node)
    bpy.data.images.remove(image)
    scene.render.engine = previous
    return ao


def finish_glb(path):
    """One base texture; occlusion map on every material (the Humvee's way); the lens is a drawn socket."""
    doc, blob = glb.read(path)
    assert len(doc["images"]) == 1, doc["images"]
    doc["textures"] = doc["textures"][:1]
    for material in doc["materials"]:
        material["pbrMetallicRoughness"]["baseColorTexture"]["index"] = 0
    doc["images"].append({"mimeType": "image/png", "name": "tow_ao",
                          "extras": {"resourceLocation": "combinedassault:textures/weapon/tow/tow_ao.png"}})
    doc["textures"].append({"sampler": 0, "source": len(doc["images"]) - 1})
    for material in doc["materials"]:
        material["occlusionTexture"] = {"index": len(doc["textures"]) - 1}
    for node in doc["nodes"]:
        if node.get("extras", {}).get("combinedassaultRole") == "sight_lens":
            node["extras"].pop("gemrenderHidden", None)
    glb.write(path, doc, blob)


def main():
    if not hasattr(bpy.types.Object, "combinedassault"):
        cat.register()
    clear()
    scene = bpy.context.scene
    body, can, glass = Node("tow"), Node("ammo_can"), Node("sight_lens")
    for part in (yoke, traversing_unit, launch_tube, sight, boxes, grips):
        part(body)
    missile(can)
    lens(glass)
    charts = body.charts + can.charts + glass.charts
    size = pack(charts)

    os.makedirs(TEXTURES, exist_ok=True)
    base = os.path.join(TEXTURES, "tow.png")
    colour, coverage = atlas(charts, size)
    save_png("tow_base_out", colour, base)
    mask = np.empty((size, size, 3))
    mask[:] = PAINT[PAINT_REFERENCE]
    save_png("tow_mask_out", mask, os.path.join(TEXTURES, "tow_paint.png"), alpha=coverage.astype(np.float32))
    image = bpy.data.images.load(base)
    image.name = "tow"
    materials = []
    for name in ("tow", "tow_glass"):
        material = bpy.data.materials.new(name)
        cat.setup_texture(material, image, "OPAQUE")
        material.use_backface_culling = True
        materials.append(material)

    root = mesh_object(body, size, materials)
    container = mesh_object(can, size, materials, root)
    sight_lens = mesh_object(glass, size, materials, root)

    ao = bake_ao([root, container, sight_lens], materials, size)
    value = (0.42 + 0.58 * np.clip(ao, 0, 1)) * 255
    save_png("tow_ao_out", np.repeat(value[..., None], 3, axis=2), os.path.join(TEXTURES, "tow_ao.png"))

    sight_lens.combinedassault.role = "SOCKET"
    sight_lens.combinedassault.field = "sight_lens"
    socket("socket_bolt_0", "bolt", (TUBE[0], TUBE[1], BREECH), root, scale=MUZZLE - BREECH, index=0)
    socket("socket_sight", "sight", (EYE[0], EYE[1], -0.468), root)
    socket("socket_view", "view", (0.02, 0.665, -0.9), root)
    socket("hand_grip_r", "hand", (-0.155, 0.06, -0.5), root, hand_side="RIGHT")
    socket("hand_grip_l", "hand", (0.155, 0.06, -0.5), root, hand_side="LEFT")
    reload_clip(container)

    settings = scene.combinedassault_export
    settings.pack_root = PACK + os.sep
    settings.namespace = "combinedassault"
    settings.model_path = "weapon/tow/tow"
    settings.kit_path = ""
    os.makedirs(os.path.dirname(MODEL), exist_ok=True)
    result = bpy.ops.combinedassault.export()
    if "FINISHED" not in result:
        raise SystemExit("export refused: %s" % settings.note)
    finish_glb(MODEL)
    errors, warnings, _ = ca_validate.validate(MODEL, True)
    for line in warnings:
        print("warning:", line)
    if errors:
        raise SystemExit("\n".join(errors))
    triangles = sum(len(p.vertices) - 2 for o in (root, container, sight_lens) for p in o.data.polygons)
    print("wrote %s: %d triangles, %d charts, %dx%d atlas; %s" % (MODEL, triangles, len(charts), size, size,
                                                               settings.note))


if __name__ == "__main__":
    main()

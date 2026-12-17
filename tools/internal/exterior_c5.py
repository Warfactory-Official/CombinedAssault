#!/usr/bin/env python3
"""C-5 outer airframe: lofted wings with Fowler flaps, slats and ailerons, TF39 nacelles with bladed fans, and a new
exterior paint in the 1024 corner of the aircraft's 1360 sheet (the interior's margin is carried over untouched).

    python3 tools/internal/exterior_c5.py [--out dir] [--source commit]

Reads the model and textures of SOURCE (the interior build's output), so a rerun does not stack. Rerunning
interior_c5_paint.py drops all of this: run this again after it, with --source at a commit that holds the interior.
"""
import argparse
import io
import json
import math
import os
import re
import shutil
import subprocess
import sys
import tempfile

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import cockpit_c5  # noqa: E402
import damage_textures  # noqa: E402
import glb  # noqa: E402

SOURCE = "e64e9008"
ASSETS = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault"
SHEET, CORNER, PAD = 1360, 1024, 1
GREY = (166, 172, 179)
AXIS = np.eye(3)


def v(*a):
    return np.array(a, float)


def norm(a):
    return a / max(np.linalg.norm(a), 1e-12)


# ------------------------------------------------------------------ geometry
# a mesh is a list of (points 3x3, normals 3x3, kind); wound counter-clockwise seen from outside

def tri(out, p, n, kind):
    p, n = np.array(p, float), np.array(n, float)
    face = np.cross(p[1] - p[0], p[2] - p[0])
    if np.linalg.norm(face) < 1e-7:
        return
    if np.dot(face, n.sum(axis=0)) < 0:
        p, n = p[::-1], n[::-1]
    out.append((p, n, kind))


def strip(out, a, b, na, nb, kind):
    """Quads between two point rows of equal length."""
    for i in range(len(a) - 1):
        tri(out, (a[i], a[i + 1], b[i + 1]), (na[i], na[i + 1], nb[i + 1]), kind)
        tri(out, (a[i], b[i + 1], b[i]), (na[i], nb[i + 1], nb[i]), kind)


def flat(out, pts, outward, kind):
    """A planar fan facing `outward`."""
    n = norm(np.array(outward, float))
    for k in range(1, len(pts) - 1):
        tri(out, (pts[0], pts[k], pts[k + 1]), (n, n, n), kind)


def lathe(out, profile, kind, seg=24, centre=(0, 0), inward=False):
    """Surface of revolution about an axis along z through `centre`; profile = [(s aft of z 0, radius)]."""
    cx, cy = centre
    rings, normals = [], []
    for i, (s, r) in enumerate(profile):
        a, b = profile[max(i - 1, 0)], profile[min(i + 1, len(profile) - 1)]
        ds, dr = b[0] - a[0], b[1] - a[1]
        ring, nr = [], []
        for k in range(seg + 1):
            t = 2 * math.pi * k / seg
            d = v(math.sin(t), math.cos(t), 0)
            ring.append(v(cx, cy, -s) + d * r)
            n = norm(d * ds + v(0, 0, 1) * dr)
            nr.append(-n if inward else n)
        rings.append(ring)
        normals.append(nr)
    for i in range(len(rings) - 1):
        strip(out, rings[i], rings[i + 1], normals[i], normals[i + 1], kind)


# the wing: stations along x (one side, mirrored by the sign)
def lead(x):
    return -14.3 - 0.545 * (x - 4.6) if x <= 32.4 else -14.3 - 0.545 * 27.8 - 1.15 * (x - 32.4)


def trail(x):
    return float(np.interp(x, [3.5, 4.6, 13.0, 34.0], [-26.6, -26.6, -27.3, -34.0]))


def mid(x):
    return 8.0 - 0.102 * (x - 4.7)


def thick(x):
    return float(np.interp(x, [3.5, 4.7, 8, 16, 24, 32, 34], [1.45, 1.38, 1.15, 0.85, 0.62, 0.36, 0.12]))


def flap_line(x):
    """Chord fraction where the flaps and ailerons begin."""
    return 0.76


def slat_line(x):
    """Chord fraction where the fixed wing begins behind the slat."""
    return 0.95 / (lead(x) - trail(x))


def half(u, t):
    u = min(max(u, 0.0), 1.0)
    return max(5 * t * (0.2969 * math.sqrt(u) - 0.126 * u - 0.3516 * u ** 2 + 0.2843 * u ** 3 - 0.1036 * u ** 4), 0.006)


# the outline (z, y) where the fuselage's wing stubs end: the wing starts on it and blends into its own section
ROOT_X, BLEND_X = 4.6, 7.6
ROOT_UPPER = ((-14.175, 8.013), (-14.384, 8.373), (-14.391, 8.385), (-14.963, 8.611), (-14.986, 8.62), (-16.312, 8.682),
              (-16.365, 8.685), (-21.152, 8.56), (-21.342, 8.557), (-25.144, 8.21), (-25.309, 8.199), (-26.448, 8.034),
              (-26.472, 8.029), (-26.832, 7.925))
ROOT_LOWER = ((-14.175, 8.013), (-14.395, 7.649), (-14.402, 7.637), (-15.8, 7.367), (-15.847, 7.355), (-20.49, 7.362),
              (-20.678, 7.365), (-23.519, 7.434), (-23.692, 7.432), (-26.74, 7.647), (-26.783, 7.655), (-26.787, 7.651),
              (-26.832, 7.925))
ROOT_LE, ROOT_TE = ROOT_UPPER[0][0], ROOT_UPPER[-1][0]
ROOT_U = sorted({(z - ROOT_LE) / (ROOT_TE - ROOT_LE) for z, y in ROOT_UPPER + ROOT_LOWER})


def root_y(z, outline):
    return float(np.interp(-z, [-a for a, _ in outline], [b for _, b in outline]))


def point(side, x, u, top, shrink=1.0):
    z = lead(x) + (trail(x) - lead(x)) * u
    camber = 0.012 * (trail(x) - lead(x)) * -4 * u * (1 - u)
    y = mid(x) + camber + (half(u, thick(x)) if top else -half(u, thick(x))) * shrink
    own = min(max((x - ROOT_X) / (BLEND_X - ROOT_X), 0.0), 1.0)
    if own < 1:
        zr = ROOT_LE + (ROOT_TE - ROOT_LE) * u
        above, below = root_y(zr, ROOT_UPPER), root_y(zr, ROOT_LOWER)
        centre = (above + below) / 2
        yr = centre + ((above if top else below) - centre) * shrink - 0.102 * (x - ROOT_X)
        y = own * y + (1 - own) * yr
        z += (1 - own) * (zr - (lead(ROOT_X) + (trail(ROOT_X) - lead(ROOT_X)) * u))
    return v(side * x, y, z)


def span(side, x0, x1, u0, u1, kind, out, nose=False, tail=False, shrink=1.0, steps=10):
    """The airfoil between chord fractions u0(x)..u1(x) from x0 to x1: skin, the cut faces and end caps."""
    cuts = sorted({x0, x1} | {x for x in (4.6, 4.7, BLEND_X, 8, 13, 16, 24, 28, 32, 32.4, 33.3) if x0 < x < x1})
    rows = []
    for x in cuts:
        a, b = u0(x), u1(x)
        # denser toward the leading edge
        us = [a + (b - a) * ((k / steps) ** (1.8 if a < 0.02 else 1.0)) for k in range(steps + 1)]
        if x0 < BLEND_X:      # every corner of the stub's outline, or the joint leaves slivers
            us = sorted(set(us) | {r for r in ROOT_U if a < r < b})
        rows.append(([point(side, x, u, True, shrink) for u in us], [point(side, x, u, False, shrink) for u in us]))
    for (ta, ba), (tb, bb) in zip(rows, rows[1:]):
        for up, a, b in ((1, ta, tb), (-1, ba, bb)):
            def normals(row, other):
                res = []
                for i in range(len(row)):
                    du = row[min(i + 1, len(row) - 1)] - row[max(i - 1, 0)]
                    dx = other[i] - row[i]
                    n = norm(np.cross(du, dx))
                    res.append(n if n[1] * up >= 0 else -n)
                return res
            na = normals(a, b)
            nb = [-n if n[1] * up < 0 else n for n in normals(b, a)]
            strip(out, a, b, na, nb, kind)
        # cut faces; where the section runs out to its edge, the sliver between the two skins is closed with skin
        if tail or ta[-1][1] > ba[-1][1]:
            flat(out, [ta[-1], tb[-1], bb[-1], ba[-1]], (0, 0, -1), "cove" if tail else kind)
        if nose or ta[0][1] > ba[0][1]:
            flat(out, [ta[0], tb[0], bb[0], ba[0]], (0, 0, 1), "cove" if nose else kind)
    for (t, b), sign in ((rows[0], -1), (rows[-1], 1)):
        for i in range(len(t) - 1):
            flat(out, [t[i], t[i + 1], b[i + 1], b[i]], (side * sign, 0, 0), kind if x1 > 33 and sign > 0 else "cove")


FLAPS = {"flap_in": (5.0, 13.07), "flap_out": (13.08, 23.4)}
AILERON = (23.41, 31.6)
SLAT = (7.6, 31.9)


def fixed_wing(side):
    out = []
    begin = lambda x: slat_line(x)
    whole = lambda x: 1.0
    aft = lambda x: flap_line(x)
    none = lambda x: 0.0
    span(side, ROOT_X, 4.9, none, whole, "wing", out)
    span(side, 4.9, SLAT[0], none, aft, "wing", out, tail=True)
    span(side, SLAT[0], AILERON[1], begin, aft, "wing", out, nose=True, tail=True)
    span(side, AILERON[1], SLAT[1], begin, whole, "wing", out, nose=True)
    span(side, SLAT[1], 34.0, none, whole, "wing", out)
    return out


def canoe(out, side, x, u0, u1, r, shape="canoe", kind="canoe"):
    """A flap track fairing under the wing between two chord fractions."""
    a, b = point(side, x, u0, False), point(side, x, u1, False)
    length = np.linalg.norm(b - a)
    prof = {"canoe": [(0, 0.02), (0.12, 0.55), (0.3, 0.95), (0.5, 1.0), (0.75, 0.7), (1.0, 0.03)],
            "fore": [(0, 0.02), (0.12, 0.55), (0.3, 0.92), (0.55, 1.0), (0.85, 0.97), (1.0, 0.85)],
            "aft": [(0, 0.8), (0.2, 0.95), (0.45, 0.9), (0.7, 0.62), (1.0, 0.03)]}[shape]
    rings = []
    for f, k in prof:
        c = a + (b - a) * f + v(0, -r * k * 0.7, 0)
        rings.append([(c, v(math.sin(t) * 0.55, math.cos(t), 0) * r * k) for t in np.linspace(0, 2 * math.pi, 9)])
    for p, q in zip(rings, rings[1:]):
        strip(out, [c + d for c, d in p], [c + d for c, d in q], [norm(d + v(0, 1e-6, 0)) for c, d in p],
              [norm(d + v(0, 1e-6, 0)) for c, d in q], kind)
    # a half's blunt end, closed so the knuckle does not look into the shell
    end = {"fore": (rings[-1], (0, 0, -1)), "aft": (rings[0], (0, 0, 1))}.get(shape)
    if end:
        ring, way = end
        hub = sum(c for c, d in ring[:-1]) / (len(ring) - 1)
        for (c0, d0), (c1, d1) in zip(ring, ring[1:]):
            flat(out, [hub, c0 + d0, c1 + d1], way, kind)


ENGINES = ((12.0, 4.45, -13.2), (-12.0, 4.45, -13.2), (18.6, 3.72, -16.9), (-18.6, 3.72, -16.9))  # fan_0..fan_3
FAN_AFT = 1.05


def nacelle():
    """A TF39 pod about the z axis, inlet lip at z 0: short fat fan cowl, long slim core, cone."""
    out = []
    lathe(out, [(0.34, 1.37), (0.12, 1.41), (0.02, 1.48), (0.0, 1.55), (0.06, 1.62), (0.22, 1.67)], "lip")
    lathe(out, [(0.22, 1.67), (0.75, 1.74), (1.5, 1.76), (2.4, 1.72), (3.0, 1.63), (3.4, 1.52)], "cowl")
    lathe(out, [(0.34, 1.37), (0.7, 1.335), (1.5, 1.335)], "duct", inward=True)
    lathe(out, [(3.4, 1.52), (3.35, 1.45), (2.3, 1.42)], "duct", inward=True)
    lathe(out, [(1.5, 1.335), (1.56, 0.02)], "dark", inward=True)           # behind the blades
    lathe(out, [(2.3, 1.42), (2.35, 1.13)], "dark")                         # fan duct's far end
    lathe(out, [(2.35, 1.13), (3.4, 1.1), (4.4, 0.97), (5.6, 0.79), (6.5, 0.66)], "core")
    lathe(out, [(6.5, 0.66), (6.52, 0.58), (5.9, 0.56)], "nozzle", inward=True)
    lathe(out, [(5.9, 0.56), (5.91, 0.3)], "turbine")
    lathe(out, [(5.91, 0.34), (6.6, 0.24), (7.35, 0.02)], "nozzle")
    return out


def pylon(out, i):
    cx, cy, z0 = ENGINES[i]
    x = abs(cx)
    under = lambda z: point(1, x, min(max((z - lead(x)) / (trail(x) - lead(x)), 0.03), 0.7), False)[1]
    chord = trail(x) - lead(x)
    top_a, top_b = lead(x) - 0.3, lead(x) + chord * 0.55
    side = [(z0 - 1.0, cy + 1.62), (top_a, under(top_a) + 0.25), (top_b, under(top_b) + 0.1), (z0 - 5.0, cy + 0.72),
            (z0 - 3.2, cy + 1.0)]
    for s in (-1, 1):
        flat(out, [v(cx + s * 0.19, y, z) for z, y in side], (s, 0, 0), "pylon")
    for k in range(len(side)):
        (za, ya), (zb, yb) = side[k], side[(k + 1) % len(side)]
        mz, my = (za + zb) / 2, (ya + yb) / 2
        cz, cyy = np.mean([p[0] for p in side]), np.mean([p[1] for p in side])
        n = norm(v(0, zb - za, -(yb - ya)))
        if n[1] * (my - cyy) + n[2] * (mz - cz) < 0:
            n = -n
        flat(out, [v(cx - 0.19, ya, za), v(cx + 0.19, ya, za), v(cx + 0.19, yb, zb), v(cx - 0.19, yb, zb)], n, "pylon")


def fan():
    """Spinner and blades about the z axis, in the plane z 0 (negative z = aft)."""
    out = []
    lathe(out, [(-0.62, 0.01), (-0.48, 0.17), (-0.25, 0.31), (0.02, 0.42), (0.22, 0.42)], "spinner", seg=16)
    n = 22
    for k in range(n):
        base = 2 * math.pi * k / n
        rows = []
        for r, chord, twist in ((0.38, 0.17, 0.5), (0.7, 0.23, 0.75), (1.02, 0.27, 0.95), (1.31, 0.29, 1.08)):
            sweep = base + (r - 0.38) * 0.16
            radial = v(math.sin(sweep), math.cos(sweep), 0)
            round_ = v(math.cos(sweep), -math.sin(sweep), 0)
            d = round_ * math.sin(twist) + v(0, 0, 1) * math.cos(twist)
            c = radial * r
            rows.append((c - d * chord / 2, c + d * chord / 2, norm(np.cross(radial, d))))
        for (a0, a1, an), (b0, b1, bn) in zip(rows, rows[1:]):
            for s in (1, -1):
                strip(out, [a0, a1], [b0, b1], [an * s] * 2, [bn * s] * 2, "blade")
    return out


def moved(mesh, offset):
    return [(p + offset, n, k) for p, n, k in mesh]


# ------------------------------------------------------------------ landing gear

RADIUS = 0.508                  # the controller's wheel_rotation radius


def wheel(width):
    """A tyre with rounded shoulders and a dished hub either side, about the x axis."""
    w, raw = width / 2, []
    lathe(raw, [(-w - 0.015, 0.001), (-w - 0.015, 0.075), (-w + 0.07, 0.11), (-w + 0.07, 0.25), (-w + 0.02, 0.3)], "hub", seg=14)
    lathe(raw, [(-w + 0.02, 0.3), (-w, 0.37), (-w + 0.015, 0.45), (-w + 0.07, 0.496), (-0.06, RADIUS), (0.06, RADIUS),
                (w - 0.07, 0.496), (w - 0.015, 0.45), (w, 0.37), (w - 0.02, 0.3)], "tyre", seg=14)
    lathe(raw, [(w - 0.02, 0.3), (w - 0.07, 0.25), (w - 0.07, 0.11), (w + 0.015, 0.075), (w + 0.015, 0.001)], "hub", seg=14)
    out = []
    for p, n, k in raw:                             # the lathe turns about z: swap it onto x
        tri(out, p[:, ::-1], n[:, ::-1], k)
    return out


def rod(out, a, b, r, kind, seg=8):
    """A capped cylinder from a to b."""
    a, b = np.array(a, float), np.array(b, float)
    d = norm(b - a)
    e = norm(np.cross(d, v(0, 0, 1) if abs(d[2]) < 0.9 else v(1, 0, 0)))
    f = np.cross(d, e)
    ring = [e * math.cos(t) + f * math.sin(t) for t in np.linspace(0, 2 * math.pi, seg + 1)]
    strip(out, [a + q * r for q in ring], [b + q * r for q in ring], ring, ring, kind)
    flat(out, [a + q * r for q in ring[:-1]], -d, kind)
    flat(out, [b + q * r for q in ring[:-1]], d, kind)


def oleo(x, z, foot, top):
    """A main strut: the sprung cylinder, its bright piston, torque links and a side brace."""
    out = []
    rod(out, (x, foot, z), (x, 1.0, z), 0.13, "chrome", 12)
    rod(out, (x, 0.92, z), (x, top + 0.12, z), 0.21, "strut", 14)
    rod(out, (x, 0.9, z), (x, 1.02, z), 0.25, "strut", 14)
    for a, b in (((x, 1.05, z - 0.2), (x, 0.82, z - 0.42)), ((x, 0.82, z - 0.42), (x, foot + 0.08, z - 0.12))):
        rod(out, a, b, 0.05, "strut", 6)
    inward = -math.copysign(1.0, x)
    rod(out, (x, 1.1, z), (x + inward * 0.85, top, z), 0.07, "strut", 8)
    rod(out, (x + 0.2, 1.25, z), (x + 0.2, 1.75, z), 0.025, "hose", 6)
    return out


def nose_gear(z):
    out = []
    rod(out, (-1.0, RADIUS, z), (1.0, RADIUS, z), 0.085, "strut")
    rod(out, (0, RADIUS, z), (0, 1.0, z), 0.12, "chrome", 12)
    rod(out, (0, 0.9, z), (0, 1.85, z), 0.2, "strut", 14)
    rod(out, (0, RADIUS - 0.12, z), (0, RADIUS + 0.12, z), 0.17, "strut")
    for a, b in (((0, 1.0, z + 0.19), (0, 0.8, z + 0.4)), ((0, 0.8, z + 0.4), (0, 0.55, z + 0.12))):
        rod(out, a, b, 0.045, "strut", 6)
    rod(out, (0, 1.05, z), (0, 1.75, z - 0.75), 0.07, "strut", 8)
    rod(out, (-0.17, 1.2, z + 0.16), (-0.17, 1.2, z + 0.27), 0.09, "lamp", 10)
    rod(out, (0.17, 1.2, z + 0.16), (0.17, 1.2, z + 0.27), 0.09, "lamp", 10)
    return out


def gear_jobs(model):
    """(node, triangles in the node's frame, triangles in the paint's frame, share key) for every gear mesh."""
    worlds = model.worlds()
    doc = model.doc

    def points(name):
        i = model.index[name]
        out = []
        for p in doc["meshes"][doc["nodes"][i]["mesh"]]["primitives"]:
            pos = model.acc(p["attributes"]["POSITION"]).astype(float) @ worlds[i][:3, :3].T + worlds[i][:3, 3]
            idx = model.acc(p["indices"]).ravel().astype(int) if "indices" in p else np.arange(len(pos))
            out.append(pos[idx].reshape(-1, 3, 3))
        return np.concatenate(out)

    def islands(tris):
        """Bounding boxes of the pieces of a mesh that do not touch."""
        keys = [{tuple(np.round(q, 2)) for q in t} for t in tris]
        groups = []
        for i, k in enumerate(keys):
            hit = [g for g in groups if g[0] & k]
            merged = (set(k), [i])
            for g in hit:
                merged[0].update(g[0])
                merged[1].extend(g[1])
                groups.remove(g)
            groups.append(merged)
        return [(tris[g[1]].reshape(-1, 3).min(axis=0), tris[g[1]].reshape(-1, 3).max(axis=0)) for g in groups]

    def into(name, mesh):
        m = worlds[model.index[name]]
        r = m[:3, :3]
        return [((p - m[:3, 3]) @ r, n @ r, k) for p, n, k in mesh]

    jobs = []

    def fixed(name, mesh):
        jobs.append((name, into(name, mesh), mesh, None))

    def hang(name, at):
        """The leg's node moved to its top, so that the retraction's scale shortens it up into the bay."""
        nonlocal worlds
        node = doc["nodes"][model.index[name]]
        above = next(i for i, n in enumerate(doc["nodes"]) if model.index[name] in n.get("children", []))
        m = worlds[above]
        node["translation"] = [float(t) for t in m[:3, :3].T @ (at - m[:3, 3])]
        worlds = model.worlds()

    for name in [n["name"] for n in doc["nodes"] if "mesh" in n]:
        if name.endswith("_wheel0"):
            boxes = islands(points(name))
            for lo, hi in boxes:
                c, width = (lo + hi) / 2, hi[0] - lo[0]
                places = [c]
                if name.startswith("nose"):         # four across: each side carries a pair
                    side = math.copysign(1.0, c[0])
                    places, width = [v(side * 0.34, c[1], c[2]), v(side * 0.82, c[1], c[2])], 0.34
                shape = wheel(min(max(width, 0.3), 0.42))
                for at in places:
                    mesh = moved(shape, at)
                    jobs.append((name, into(name, mesh), shape, "wheel%.2f" % min(max(width, 0.3), 0.42)))
        elif name.startswith("strut_"):
            t = points(name).reshape(-1, 3)
            c = (t.min(axis=0) + t.max(axis=0)) / 2
            hang(name, v(c[0], t[:, 1].max() + 0.12, c[2]))
            fixed(name, oleo(c[0], c[2], t[:, 1].min(), t[:, 1].max()))
        elif name.startswith("bogie_"):
            t = points(name).reshape(-1, 3)
            lo, hi = t.min(axis=0), t.max(axis=0)
            c, mesh = (lo + hi) / 2, []
            if name.endswith("_2"):                 # the truck beam, front axle to rear
                rod(mesh, (c[0], c[1], lo[2] - 0.05), (c[0], c[1], hi[2] + 0.05), 0.14, "strut")
                rod(mesh, (c[0] - 0.22, c[1], c[2]), (c[0] + 0.22, c[1], c[2]), 0.19, "strut")
            else:
                rod(mesh, (lo[0], c[1], c[2]), (hi[0], c[1], c[2]), 0.09, "strut")
                rod(mesh, (c[0] - 0.14, c[1], c[2]), (c[0] + 0.14, c[1], c[2]), 0.15, "strut")
            fixed(name, mesh)
    t = points("gear_nose").reshape(-1, 3)
    z = (t[:, 2].min() + t[:, 2].max()) / 2
    hang("gear_nose", v(0, 1.85, z))
    fixed("gear_nose", nose_gear(z))
    return jobs


# up (and the main legs inboard) into the belly and sponsons, clear of the hold floor above
MAIN_RISE, MAIN_IN, NOSE_RISE = 1.15, 0.7, 1.3


def retract(model):
    """The source swung the bogies out through the fuselage sides: each leg now rises straight into the belly. The
    doors and fairings keep their clips."""
    doc = model.doc
    legs = [n["name"] for n in doc["nodes"] if re.fullmatch(r"(bogie_[lr]\d_\d(_slide)?|strut_\d|gear_nose|nose_wheels_[lr])",
                                                          n.get("name", ""))]
    tops = [n for n in legs if not re.fullmatch(r"bogie_[lr]\d_\d", n)]           # the rest hang from a _slide
    anim = next(a for a in doc["animations"] if a["name"] == "landing_gear")
    end = float(max(model.acc(sm["input"]).max() for sm in anim["samplers"]))
    worlds = model.worlds()
    parent = {c: i for i, n in enumerate(doc["nodes"]) for c in n.get("children", [])}
    gear_side = {n: 1.0 if re.match(r"bogie_l|strut_[01]", n) else -1.0 for n in tops}     # +x = port
    channels = []
    for name in tops:
        i = model.index[name]
        if name.startswith(("strut_", "gear_nose")):     # telescopes about its top: little rise, clear of the floor
            move = v(0 if name == "gear_nose" else -gear_side[name] * MAIN_IN, 0.15, 0)
            channels.append((name, "scale", [0, end], [[1, 1, 1], [0.4, 0.4, 0.4]]))
        elif "nose" in name:
            move = v(0, NOSE_RISE, 0)
        else:
            t = gear_side[name]
            move = v(-t * MAIN_IN, MAIN_RISE, 0)
        up = worlds[parent[i]][:3, :3].T @ move
        rest = np.array(doc["nodes"][i].get("translation", (0, 0, 0)), float)
        channels.append((name, "translation", [0, end], [rest, rest + up]))
    # tyres draw in about their axles once inside, so none shows through the belly's facets
    wheels = [n["name"] for n in doc["nodes"] if re.fullmatch(r"(bogie_[lr]\d_\d|nose_wheels_[lr])_wheel0", n.get("name", ""))]
    for name in wheels:
        channels.append((name, "scale", [0, 0.6 * end, end], [[1, 1, 1], [1, 1, 1], [0.5, 0.5, 0.5]]))
    # the legs travel first, behind open doors; the doors shut after them
    staged = []
    for name, path, times, values in channels:
        if len(times) == 2:
            staged.append((name, path, [0, 0.72 * end, end], [values[0], values[1], values[1]]))
        else:                                            # the tyres, drawing in as they go out of sight
            staged.append((name, path, [0, 0.5 * end, 0.72 * end, end], [values[0], values[0], values[2], values[2]]))
    doors = [n["name"] for n in doc["nodes"] if re.fullmatch(r"(fairing|nose_door)_[lr]", n.get("name", ""))]
    for name in doors:
        i = model.index[name]
        ch = next(c for c in anim["channels"] if c["target"]["node"] == i)
        keys = model.acc(anim["samplers"][ch["sampler"]]["output"]).astype(float).copy()
        staged.append((name, "rotation", [0, 0.72 * end, end], [keys[0], keys[0], keys[-1]]))
    model.clip("landing_gear", legs + wheels + doors, staged)


# ------------------------------------------------------------------ glTF

def trs(node):
    if "matrix" in node:
        return np.array(node["matrix"], float).reshape(4, 4).T
    x, y, z, w = node.get("rotation", (0, 0, 0, 1))
    m = np.eye(4)
    m[:3, :3] = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                          [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                          [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]) @ np.diag(node.get("scale", (1, 1, 1)))
    m[:3, 3] = node.get("translation", (0, 0, 0))
    return m


def quat(r):
    w = math.sqrt(max(0.0, 1 + r[0, 0] + r[1, 1] + r[2, 2])) / 2
    if w > 1e-4:
        return [float((r[2, 1] - r[1, 2]) / (4 * w)), float((r[0, 2] - r[2, 0]) / (4 * w)),
                float((r[1, 0] - r[0, 1]) / (4 * w)), float(w)]
    a = np.sqrt(np.maximum(0, (np.diag(r) + 1) / 2))
    k = int(np.argmax(a))
    return [float(a[j] if j == k else math.copysign(a[j], r[k, j])) for j in range(3)] + [0.0]


class Model:
    def __init__(self, doc, blob):
        self.doc, self.blob = doc, bytearray(blob)
        self.index = {n["name"]: i for i, n in enumerate(doc["nodes"])}

    def node(self, name):
        return self.doc["nodes"][self.index[name]]

    def worlds(self):
        out = {}

        def walk(i, parent):
            m = parent @ trs(self.doc["nodes"][i])
            out[i] = m
            for c in self.doc["nodes"][i].get("children", []):
                walk(c, m)

        for r in self.doc["scenes"][self.doc.get("scene", 0)]["nodes"]:
            walk(r, np.eye(4))
        return out

    def acc(self, i):
        a = self.doc["accessors"][i]
        view = self.doc["bufferViews"][a["bufferView"]]
        k = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[a["type"]]
        dt = np.dtype({5126: "<f4", 5123: "<u2", 5125: "<u4", 5121: "u1"}[a["componentType"]])
        at = view.get("byteOffset", 0) + a.get("byteOffset", 0)
        step = view.get("byteStride") or k * dt.itemsize
        raw = bytes(self.blob[at:at + step * (a["count"] - 1) + k * dt.itemsize])
        if step == k * dt.itemsize:
            return np.frombuffer(raw, dt).reshape(-1, k)
        return np.array([np.frombuffer(raw, dt, k, j * step) for j in range(a["count"])])

    def add(self, array, kind, target=None, bounds=False):
        while len(self.blob) % 4:
            self.blob.append(0)
        raw = np.asarray(array, "<f4").tobytes()
        view = {"buffer": 0, "byteOffset": len(self.blob), "byteLength": len(raw)}
        if target:
            view["target"] = target
        self.doc["bufferViews"].append(view)
        self.blob.extend(raw)
        acc = {"bufferView": len(self.doc["bufferViews"]) - 1, "componentType": 5126, "count": len(array), "type": kind}
        if bounds:
            flat_ = np.asarray(array, float).reshape(len(array), -1)
            acc["min"], acc["max"] = [float(a) for a in flat_.min(axis=0)], [float(a) for a in flat_.max(axis=0)]
        self.doc["accessors"].append(acc)
        return len(self.doc["accessors"]) - 1

    def counting(self, count):
        """Indices 0..count-1: the pack's tools expect indexed primitives."""
        while len(self.blob) % 4:
            self.blob.append(0)
        raw = np.arange(count, dtype="<u4").tobytes()
        self.doc["bufferViews"].append({"buffer": 0, "byteOffset": len(self.blob), "byteLength": len(raw), "target": 34963})
        self.blob.extend(raw)
        self.doc["accessors"].append({"bufferView": len(self.doc["bufferViews"]) - 1, "componentType": 5125,
                                      "count": count, "type": "SCALAR"})
        return len(self.doc["accessors"]) - 1

    def child(self, parent, name, **keys):
        if name in self.index:
            node = self.node(name)
        else:
            self.doc["nodes"].append({"name": name})
            self.index[name] = len(self.doc["nodes"]) - 1
            node = self.doc["nodes"][-1]
            self.node(parent).setdefault("children", []).append(self.index[name])
        for k in ("matrix", "rotation", "translation", "scale"):
            node.pop(k, None)
        node.update(keys)
        return node

    def clip(self, name, targets, channels):
        """`targets`' channels of the animation replaced: [(node, path, times, values)]."""
        anim = next((a for a in self.doc["animations"] if a["name"] == name), None)
        if anim is None:
            anim = {"name": name, "channels": [], "samplers": []}
            self.doc["animations"].append(anim)
        drop = {self.index[t] for t in targets}
        kept = [(c, anim["samplers"][c["sampler"]]) for c in anim["channels"] if c["target"]["node"] not in drop]
        anim["channels"], anim["samplers"] = [], []
        for c, s in kept:
            c["sampler"] = len(anim["samplers"])
            anim["channels"].append(c)
            anim["samplers"].append(s)
        for node, path, times, values in channels:
            anim["channels"].append({"sampler": len(anim["samplers"]), "target": {"node": self.index[node], "path": path}})
            anim["samplers"].append({"input": self.add(np.array(times).reshape(-1, 1), "SCALAR", bounds=True),
                                     "interpolation": "LINEAR",
                                     "output": self.add(np.array(values), "VEC4" if path == "rotation" else "VEC3")})


# ------------------------------------------------------------------ the moving surfaces

def te_up(model, clip, name, mesh_name):
    """Whether the source's clip at its last key lifts the surface's trailing edge."""
    worlds = model.worlds()
    i = model.index[mesh_name]
    prim = model.doc["meshes"][model.doc["nodes"][i]["mesh"]]["primitives"][0]
    pts = model.acc(prim["attributes"]["POSITION"]).astype(float)
    c = (worlds[i][:3, :3] @ pts.T).T.mean(axis=0) + worlds[i][:3, 3]
    anim = next(a for a in model.doc["animations"] if a["name"] == clip)
    ch = next(c_ for c_ in anim["channels"] if c_["target"]["node"] == model.index[name])
    q = model.acc(anim["samplers"][ch["sampler"]]["output"])[-1].astype(float)
    mount = worlds[model.index[name]]
    local = np.linalg.inv(mount) @ np.append(c, 1)
    turned = mount @ trs({"rotation": q.tolist()}) @ local
    return turned[1] > c[1]


def surface(model, wing, name, side, x0, x1, u_hinge, mesh):
    """`wing` > name_mount (x along the hinge, z aft, y up) > name > name_mesh, holding `mesh` (model frame)."""
    def on_hinge(x):
        u = u_hinge(x)
        return (point(side, x, u, True) + point(side, x, u, False)) / 2

    a, b = on_hinge(x0), on_hinge(x1)
    xa = norm(b - a)
    if xa[0] > 0:                                   # world -x on both wings, so that y comes out up
        a, b, xa = b, a, -xa
    za = v(0, 0, -1) - xa * np.dot(v(0, 0, -1), xa)
    za = norm(za)
    ya = np.cross(za, xa)
    assert ya[1] > 0.9
    r = np.column_stack([xa, ya, za])
    model.child(wing, name + "_mount", translation=[float(t) for t in a], rotation=quat(r))
    model.child(name + "_mount", name)
    node = model.child(name, name + "_mesh")
    local = [((p - a) @ r, n @ r, k) for p, n, k in mesh]
    return node, local, mesh, r


def rehinge(model, name, a, b):
    """The hinge of a source surface (`name`_mount) laid through a and b, the surface itself staying where it is."""
    worlds = model.worlds()
    mount, mesh = model.node(name + "_mount"), model.node(name + "_mesh")
    parent = next(i for i, n in enumerate(model.doc["nodes"]) if model.index[name + "_mount"] in n.get("children", []))
    assert np.allclose(worlds[parent], np.eye(4), atol=1e-5), name
    a, b = np.array(a, float), np.array(b, float)
    xa = norm(b - a)
    if xa @ worlds[model.index[name + "_mount"]][:3, 0] < 0:      # the clip's turns keep their sense
        a, b, xa = b, a, -xa
    up = np.array((0.0, 1.0, 0.0)) if abs(xa[1]) < 0.7 else np.array((0.0, 0.0, -1.0))
    za = norm(np.cross(xa, up))
    ya = np.cross(za, xa)
    new = np.eye(4)
    new[:3, :3], new[:3, 3] = np.column_stack([xa, ya, za]), a
    old = worlds[model.index[name + "_mesh"]]
    mount.pop("matrix", None)
    mount["translation"], mount["rotation"] = [float(t) for t in a], quat(new[:3, :3])
    local = np.linalg.inv(new) @ old
    mesh.pop("matrix", None)
    mesh["translation"], mesh["rotation"] = [float(t) for t in local[:3, 3]], quat(local[:3, :3])


SPOILER, SPOILER_UP = (6.0, 23.0), 52.0
FLAP_HALF, FLAP_FULL = (0.4, 0.03), (0.68, 0.08)      # aft and down, blocks
SHROUD = 0.86                       # the wing's upper skin runs on to here over the flaps' noses


def shroud(side, x0, x1, out):
    cuts = sorted({x0, x1} | {x for x in (BLEND_X, 13, 16) if x0 < x < x1})
    for a, b in zip(cuts, cuts[1:]):
        for u0, u1 in ((0.76, 0.81), (0.81, SHROUD)):
            top = [point(side, a, u0, True), point(side, b, u0, True), point(side, b, u1, True), point(side, a, u1, True)]
            flat(out, top, (0, 1, 0), "wing")
            flat(out, [p - v(0, 0.006, 0) for p in top], (0, -1, 0), "cove")


SPOILER_PANELS = ((6.0, 9.2), (9.35, 12.85), (13.2, 16.2), (16.35, 19.55), (19.7, 23.0))


def spoiler(model, wing, name, side):
    """Panels lying on the wing ahead of the flaps, one node at the hinge; the airbrake's clip raises them."""
    (x0, x1), u0, u1 = SPOILER, 0.63, 0.757
    mesh = []
    lift = v(0, 0.022, 0)
    for lo, hi in SPOILER_PANELS:
        cuts = sorted({lo, hi} | {x for x in (10, 13, 16) if lo < x < hi})
        for a, b in zip(cuts, cuts[1:]):
            quad = [point(side, a, u0, True), point(side, b, u0, True), point(side, b, u1, True), point(side, a, u1, True)]
            flat(mesh, [p + lift for p in quad], (0, 1, 0), "wing")
            flat(mesh, [p + lift * 0.3 for p in quad], (0, -1, 0), "wing")
    hinge = point(side, x0, u0, True) + lift
    axis = norm(point(side, x1, u0, True) + lift - hinge)
    trailing = point(side, x0, u1, True) + lift - hinge

    def turn(deg):
        h = math.radians(deg) / 2
        return [float(c) for c in axis * math.sin(h)] + [math.cos(h)]

    h = math.radians(SPOILER_UP)
    raised = trailing * math.cos(h) + np.cross(axis, trailing) * math.sin(h) + axis * (axis @ trailing) * (1 - math.cos(h))
    sign = 1 if raised[1] > trailing[1] else -1
    model.child(wing, name, translation=[float(t) for t in hinge])
    model.clip("airbrake", [name], [(name, "rotation", [0, 0.6], [turn(0), turn(sign * SPOILER_UP)])])
    return [(p - hinge, n, k) for p, n, k in mesh], mesh


def tail_caps():
    """The fin and tailplanes are open behind their control surfaces: a web on each hinge line stops daylight."""
    out = {}

    def web(name, rows, aft):
        mesh = []
        for (a0, a1), (b0, b1) in zip(rows, rows[1:]):
            flat(mesh, [a0, b0, b1, a1], aft, "tail")
            flat(mesh, [a0, b0, b1, a1], tuple(-c for c in aft), "tail")
        out[name] = mesh

    web("rudder_mount", [(v(-0.29, y, -59.89 - 0.37 * (y - 9.9)), v(0.29, y, -59.89 - 0.37 * (y - 9.9)))
                         for y in (9.9, 13.0, 17.0)], (0, 0, -1))
    for side in (1, -1):        # and along the sides, out to the rudder's nose
        rows = [(v(side * 0.285, y, -59.83 - 0.367 * (y - 9.9)), v(side * 0.285, y, -59.99 - 0.367 * (y - 9.9)))
                for y in (9.9, 13.0, 17.0)]
        for (a0, a1), (b0, b1) in zip(rows, rows[1:]):
            for way in (1, -1):
                flat(out["rudder_mount"], [a0, b0, b1, a1], (way, 0, 0), "tail")
    stations = ((0.8, 18.68, 0.17, -62.70), (3.0, 18.405, 0.16, -63.18), (5.0, 18.185, 0.13, -63.62),
                (7.0, 17.965, 0.10, -64.07), (9.0, 17.755, 0.075, -64.51), (10.4, 17.585, 0.062, -64.82))
    for side, name in ((1, "left_elevator_mount"), (-1, "right_elevator_mount")):
        web(name, [(v(side * x, y - h, z), v(side * x, y + h, z)) for x, y, h, z in stations], (0, 0, -1))
    return out


def restage(model, clip, windows):
    """Each node of `windows` keeps its motion, played inside its (from, to) share of the clip."""
    anim = next(a for a in model.doc["animations"] if a["name"] == clip)
    end = float(max(model.acc(sm["input"]).max() for sm in anim["samplers"]))
    channels = []
    names = {i: n for n, i in model.index.items()}
    for c in anim["channels"]:
        name = names[c["target"]["node"]]
        if name not in windows:
            continue
        sm = anim["samplers"][c["sampler"]]
        times = model.acc(sm["input"]).ravel().astype(float)
        values = model.acc(sm["output"]).astype(float)
        t0, t1 = windows[name]
        at = [t0 * end + t / times[-1] * (t1 - t0) * end for t in times]
        keys = list(values)
        if at[0] > 0:
            at, keys = [0.0] + at, [keys[0]] + keys
        if at[-1] < end - 1e-6:
            at, keys = at + [end], keys + [keys[-1]]
        channels.append((name, c["target"]["path"], at, keys))
    assert channels, clip
    model.clip(clip, list(windows), channels)


def fold_mesh_nodes(model):
    """A `name` whose only child is `name`_mesh takes the mesh itself: GemRender draws nothing past 256 nodes."""
    nodes = model.doc["nodes"]
    gone = set()
    for i, node in enumerate(nodes):
        kids = node.get("children", [])
        if len(kids) != 1 or "mesh" in node or nodes[kids[0]]["name"] != node["name"] + "_mesh":
            continue
        child = nodes[kids[0]]
        if child.get("children") or any(k in child for k in ("matrix", "scale")):
            continue
        t, q = child.get("translation", [0, 0, 0]), child.get("rotation", [0, 0, 0, 1])
        if not (np.allclose(t, 0, atol=1e-5) and np.allclose(np.abs(q), (0, 0, 0, 1), atol=1e-5)):
            # the child is off its parent (a moved hinge): carry the offset into the vertices
            m = trs(child)
            for prim in model.doc["meshes"][child["mesh"]]["primitives"]:
                attr = prim["attributes"]
                pos = model.acc(attr["POSITION"]).astype(float) @ m[:3, :3].T + m[:3, 3]
                nrm = model.acc(attr["NORMAL"]).astype(float) @ m[:3, :3].T
                attr["POSITION"], attr["NORMAL"] = model.add(pos, "VEC3", 34962, True), model.add(nrm, "VEC3", 34962)
        node["mesh"] = child["mesh"]
        del node["children"]
        gone.add(kids[0])
    keep = [i for i in range(len(nodes)) if i not in gone]
    new = {old: k for k, old in enumerate(keep)}
    model.doc["nodes"] = [nodes[i] for i in keep]
    for node in model.doc["nodes"]:
        if "children" in node:
            node["children"] = [new[c] for c in node["children"]]
    for scene in model.doc["scenes"]:
        scene["nodes"] = [new[c] for c in scene["nodes"]]
    for anim in model.doc.get("animations", []):
        for channel in anim["channels"]:
            channel["target"]["node"] = new[channel["target"]["node"]]
    model.index = {n["name"]: i for i, n in enumerate(model.doc["nodes"])}


def turn_x(deg):
    h = math.radians(deg) / 2
    return [math.sin(h), 0, 0, math.cos(h)]


# ------------------------------------------------------------------ unwrap

class MaxRects:
    def __init__(self, free):
        self.free = list(free)

    def insert(self, w, h):
        best = None
        for x, y, fw, fh in self.free:
            for rw, rh, turned in ((w, h, False), (h, w, True)):
                if rw <= fw and rh <= fh:
                    score = (min(fw - rw, fh - rh), max(fw - rw, fh - rh))
                    if best is None or score < best[0]:
                        best = (score, x, y, rw, rh, turned)
        if best is None:
            return None
        _, x, y, w, h, turned = best
        out = []
        for fx, fy, fw, fh in self.free:
            if x >= fx + fw or x + w <= fx or y >= fy + fh or y + h <= fy:
                out.append((fx, fy, fw, fh))
                continue
            if x > fx:
                out.append((fx, fy, x - fx, fh))
            if x + w < fx + fw:
                out.append((x + w, fy, fx + fw - x - w, fh))
            if y > fy:
                out.append((fx, fy, fw, y - fy))
            if y + h < fy + fh:
                out.append((fx, y + h, fw, fy + fh - y - h))
        out = sorted(set(out), key=lambda r: -(r[2] * r[3]))
        pruned = []
        for r in out:
            if not any(r[0] >= s[0] and r[1] >= s[1] and r[0] + r[2] <= s[0] + s[2] and r[1] + r[3] <= s[1] + s[3]
                       for s in pruned):
                pruned.append(r)
        self.free = pruned
        return x, y, turned


PLANES = {0: (2, 1), 1: (2, 0), 2: (0, 1)}
# kinds too small or plain to deserve their own texels at full scale
DENSITY = {"gear": 0.35, "tyre": 0.35, "cove": 0.25, "dark": 0.25, "duct": 0.5, "nozzle": 0.5, "blade": 0.6, "canoe": 0.7,
           "lip": 1.2, "turbine": 1.0, "spinner": 1.6}
DENSITY.update({"tail": 1.25, "tyre": 1.0, "hub": 1.4, "strut": 0.8, "chrome": 0.6, "hose": 0.4, "lamp": 1.5})


def flatten(p, part, ax):
    """A triangle's chart coordinates (metres): seen along `ax`, the wing's sweep and anhedral taken out."""
    q = p[:, PLANES[ax]].copy()
    if part == "wing":
        x = np.abs(p[:, 0])
        if ax == 1:
            q = np.column_stack([p[:, 2] - [lead(a) for a in x], p[:, 0]])
        elif ax == 2:
            q = np.column_stack([p[:, 0], p[:, 1] - [mid(a) for a in x]])
    return q


def charts(tris, part_of):
    """[(indices, plane axis, kind)]: triangles of one kind facing one way that touch, long ones cut up."""
    groups = {}
    for i, (p, n, kind) in enumerate(tris):
        face = np.cross(p[1] - p[0], p[2] - p[0])
        ax = int(np.argmax(np.abs(face) * (1.0001, 1.0002, 1.0)))
        c = p.mean(axis=0)
        band = int(c[2] // 17) if part_of[i] in ("body", "tail") else int(c[0] // 11) if part_of[i] == "wing" else 0
        groups.setdefault((kind, ax, face[ax] > 0, band, part_of[i]), []).append(i)
    out = []
    for (kind, ax, _, _, _), members in groups.items():
        parent = {i: i for i in members}

        def find(a):
            while parent[a] != a:
                parent[a] = parent[parent[a]]
                a = parent[a]
            return a

        seen = {}
        for i in members:
            for q in tris[i][0]:
                key = tuple(np.round(q, 2))
                if key in seen:
                    parent[find(i)] = find(seen[key])
                else:
                    seen[key] = i
        parts = {}
        for i in members:
            parts.setdefault(find(i), []).append(i)
        out += [(m, ax, kind) for m in parts.values()]
    return out


def unwrap(tris, part_of):
    """Sheet texel coordinates (3x2) of every triangle, packed into the corner."""
    groups = charts(tris, part_of)
    boxes, coords = [], {}
    for members, ax, kind in groups:
        for i in members:
            coords[i] = flatten(tris[i][0], part_of[i], ax)
        pts = np.concatenate([coords[i] for i in members])
        # turned to the angle that boxes it tightest: swept and tapered pieces pack far closer
        turns = [np.array(((math.cos(t), math.sin(t)), (-math.sin(t), math.cos(t)))) for t in
                 np.radians(np.arange(0, 90, 2))]
        turn = min(turns, key=lambda m: float(np.prod(np.ptp(pts @ m, axis=0) + 0.15)))
        for i in members:
            coords[i] = coords[i] @ turn
        pts = pts @ turn
        boxes.append((pts.min(axis=0), pts.max(axis=0)))

    def attempt(scale):
        packer = MaxRects([(0, 0, CORNER, CORNER)])
        sizes = []
        for k, ((lo, hi), (_, _, kind)) in enumerate(zip(boxes, groups)):
            s = scale * DENSITY.get(kind, 1.0)
            w, h = (int(math.ceil((hi - lo)[j] * s)) + 1 + 2 * PAD for j in (0, 1))
            sizes.append((k, w, h, s))
        sizes.sort(key=lambda t: (-max(t[1], t[2]), -t[1] * t[2]))
        placed = {}
        for k, w, h, s in sizes:
            spot = packer.insert(w, h)
            if spot is None:
                return None
            placed[k] = (spot, h, s)
        return placed

    scale = 30.0
    placed = attempt(scale)
    while placed is None:
        scale *= 0.97
        placed = attempt(scale)
    uv = [None] * len(tris)
    for k, (members, _, _) in enumerate(groups):
        (x, y, turned), h, s = placed[k]
        lo = boxes[k][0]
        for i in members:
            q = (coords[i] - lo) * s + PAD + 0.5
            if turned:
                q = np.column_stack([h - q[:, 1], q[:, 0]])
            uv[i] = q + (x, y)
    print("exterior: %d charts at %.1f texels per metre" % (len(groups), scale))
    return uv, [m for m, _, _ in groups]


# ------------------------------------------------------------------ paint

def font(size, bold=True):
    return ImageFont.truetype("arialbd.ttf" if bold else "arial.ttf", size)


def stamp(draw_fn, w, h):
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw_fn(ImageDraw.Draw(img))
    return np.asarray(img, float) / 255


def lettering(text, colour=(38, 42, 48)):
    f = font(64)
    x0, y0, x1, y1 = f.getbbox(text)
    return stamp(lambda d: d.text((-x0, -y0), text, font=f, fill=colour + (255,)), x1 - x0, y1 - y0)


def insignia():
    def draw(d):
        dark, pale = (40, 48, 78, 255), (190, 194, 198, 255)
        for s in (-1, 1):
            d.rectangle([150 + s * 70 - (60 if s < 0 else 0), 118, 150 + s * 70 + (60 if s > 0 else 0), 182], fill=dark)
            d.rectangle([150 + s * 75 - (48 if s < 0 else 0), 132, 150 + s * 75 + (48 if s > 0 else 0), 152], fill=pale)
        d.ellipse([72, 72, 228, 228], fill=dark)
        pts = []
        for k in range(10):
            r = 76 if k % 2 == 0 else 30
            a = math.pi * k / 5
            pts.append((150 + r * math.sin(a), 150 - r * math.cos(a)))
        d.polygon(pts, fill=pale)
    return stamp(draw, 300, 300)


def flag():
    def draw(d):
        for k in range(13):
            d.rectangle([0, k * 10, 250, k * 10 + 9], fill=(168, 48, 52, 255) if k % 2 == 0 else (224, 224, 220, 255))
        d.rectangle([0, 0, 108, 69], fill=(40, 48, 90, 255))
        for i in range(5):
            for j in range(4):
                d.ellipse([8 + i * 20, 8 + j * 16, 13 + i * 20, 13 + j * 16], fill=(230, 230, 230, 255))
    return stamp(draw, 250, 130)


def tail_stripe():
    def draw(d):
        d.rectangle([0, 0, 400, 80], fill=(58, 108, 168, 255))
        d.rectangle([0, 8, 400, 16], fill=(214, 186, 82, 255))
        d.rectangle([0, 64, 400, 72], fill=(214, 186, 82, 255))
        d.text((200, 40), "DOVER", font=font(40), fill=(232, 228, 214, 255), anchor="mm")
    return stamp(draw, 400, 80)


class Decals:
    """Pictures laid on the skin along an axis: (which faces, centre, width, height, picture)."""

    def __init__(self):
        usaf, amc, serial = lettering("U.S. AIR FORCE"), lettering("AMC"), lettering("70035")
        star, self.items = insignia(), []
        for s in (-1, 1):
            # on the sides: u runs toward the nose on the starboard side, away from it on the port side
            u = v(0, 0, -s)
            self.items += [
                ("body", v(s, 0, 0), v(0, 5.7, -5.6), u, v(0, 1, 0), 9.0, usaf),
                ("body", v(s, 0, 0), v(0, 4.6, -6.6), u, v(0, 1, 0), 1.8, serial),
                ("body", v(s, 0, 0), v(0, 5.3, -46.5), u, v(0, 1, 0), 4.0, star),
                ("fin", v(s, 0, 0), v(0, 16.1, -59.0), u, v(0, 1, 0), 2.3, flag()),
                ("fin", v(s, 0, 0), v(0, 14.7, -58.2), u, v(0, 1, 0), 2.6, amc),
                ("fin", v(s, 0, 0), v(0, 13.3, -57.2), u, v(0, 1, 0), 6.0, tail_stripe()),
                ("fin", v(s, 0, 0), v(0, 11.9, -56.4), u, v(0, 1, 0), 3.0, serial)]
        # wings: insignia on the port top and starboard underside, USAF on the other two
        for s, up, art, size in ((1, 1, star, 5.0), (-1, -1, star, 5.0), (-1, 1, lettering("USAF"), 7.0),
                                 (1, -1, lettering("USAF"), 7.0)):
            x = 27.0
            c = v(s * x, mid(x), lead(x) + (trail(x) - lead(x)) * 0.45)
            sweep = norm(v(s * 1.0, 0, -0.42))
            u = sweep * (-s * up)
            if u[0] * (-up) < 0:
                u = -u
            vert = norm(np.cross(v(0, up, 0), u))
            self.items.append(("wing", v(0, up, 0), c, u, vert, size, art))

    def add(self, part, axis, centre, u, vert, width, art):
        self.items.append((part, axis, centre, u, vert, width, art))

    def lay(self, part, pos, nrm, rgb, painted):
        for where, axis, centre, u, vert, width, art in self.items:
            if where != part:
                continue
            h, w = art.shape[:2]
            height = width * h / w
            d = pos - centre
            a = d @ u / width + 0.5
            b = 0.5 - d @ vert / height
            hit = (a >= 0) & (a < 1) & (b >= 0) & (b < 1) & (nrm @ axis > 0.45)
            if not hit.any():
                continue
            px = art[(b[hit] * h).astype(int), (a[hit] * w).astype(int)]
            alpha = px[:, 3:4]
            rgb[hit] = rgb[hit] * (1 - alpha) + px[:, :3] * 255 * alpha
            painted[np.flatnonzero(hit)[alpha[:, 0] > 0.3]] = False


def hashed(*ints):
    h = np.zeros(ints[0].shape, np.int64)
    for k, a in enumerate(ints):
        h = (h * 73856093 ^ (a.astype(np.int64) * (19349663 + k * 83492791))) & 0xFFFFFF
    return (h % 997) / 997.0


def noise(pos, cell, seed):
    q = pos / cell
    base = np.floor(q).astype(np.int64)
    f = q - base
    f = f * f * (3 - 2 * f)
    out = np.zeros(len(pos))
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[:, 0] if dx else 1 - f[:, 0]) * (f[:, 1] if dy else 1 - f[:, 1]) * (f[:, 2] if dz else 1 - f[:, 2])
                out += w * hashed(base[:, 0] + dx + 131, base[:, 1] + dy + 57, base[:, 2] + dz + 977, np.full(len(pos), seed))
    return out


def lines(value, step, width, offset=0.0):
    d = np.abs((value - offset) / step - np.round((value - offset) / step)) * step
    return d < width / 2


def seg(a, b, pa, pb):
    """Distance of points (a, b) from the segment pa-pb."""
    d = np.array(pb, float) - pa
    t = np.clip(((a - pa[0]) * d[0] + (b - pa[1]) * d[1]) / (d @ d), 0, 1)
    return np.hypot(a - pa[0] - t * d[0], b - pa[1] - t * d[1])


def box_edge(a, b, a0, a1, b0, b1, w):
    inside = (a > a0 - w) & (a < a1 + w) & (b > b0 - w) & (b < b1 + w)
    core = (a > a0 + w) & (a < a1 - w) & (b > b0 + w) & (b < b1 - w)
    return inside & ~core


# fin: rows (height, leading z, trailing z); plane: rows (span, leading z, trailing z)
TAIL = {}


def measure_tail(tris, part_of):
    pts = np.array([p for (p, n, k), part in zip(tris, part_of) if part == "tail"])

    def chord(axis, at, keep):
        hits = []
        for t in pts:
            for a, b in ((0, 1), (1, 2), (2, 0)):
                p, q = t[a], t[b]
                if (p[axis] - at) * (q[axis] - at) < 0:
                    hit = p + (q - p) * (at - p[axis]) / (q[axis] - p[axis])
                    if keep(hit):
                        hits.append(hit[2])
        return (at, max(hits), min(hits)) if hits else None

    TAIL["fin"] = np.array([r for r in (chord(1, h, lambda p: abs(p[0]) < 1.3 and p[2] < -40)
                                        for h in np.arange(9.5, 17.6, 0.5)) if r])
    TAIL["plane"] = np.array([r for r in (chord(0, x, lambda p: p[1] > 16.0)
                                          for x in np.arange(1.4, 11.0, 0.5)) if r])
    assert len(TAIL["fin"]) > 4 and len(TAIL["plane"]) > 4


def mirrors(tris, part_of, decals):
    """{triangle: (twin, corner order)}: port and starboard halves alike share one set of texels, save where
    something is drawn on one of them only."""
    def marked(i):
        p, n, k = tris[i]
        layer = "fin" if part_of[i] == "tail" else part_of[i]
        for where, axis, centre, u, vert, width, art in decals.items:
            if where != layer or (n @ axis).max() <= 0.45:
                continue
            height = width * art.shape[0] / art.shape[1]
            a, b = (p - centre) @ u / width + 0.5, 0.5 - (p - centre) @ vert / height
            if a.max() > 0 and a.min() < 1 and b.max() > 0 and b.min() < 1:
                return True
        # the crew door is to port only
        return bool(layer == "body" and p[:, 0].max() > 0 and p[:, 2].max() > -4.0 and p[:, 2].min() < -2.6
                    and p[:, 1].max() > 2.5 and p[:, 1].min() < 4.8)

    seen, alias = {}, {}
    for i, (p, n, k) in enumerate(tris):
        if part_of[i] in ("fan", "gear") or k in ("spinner", "turbine") or marked(i):
            continue
        key = lambda q: (part_of[i], k, tuple(sorted(tuple(c) for c in np.round(q, 2) + 0.0)))
        twin = seen.get(key(p * (-1, 1, 1)))
        if twin is None:
            seen.setdefault(key(p), i)
            continue
        order = [int(np.argmin(np.linalg.norm(tris[twin][0] - c * (-1, 1, 1), axis=1))) for c in p]
        if len(set(order)) == 3:
            alias[i] = (twin, order)
    return alias


def paint(kind, part, pos, nrm, decals, texel):
    """(rgb, takes paint schemes) for texels of one chart. pos / nrm in the model frame (engines: the pod's own)."""
    n = len(pos)
    x, y, z = pos[:, 0], pos[:, 1], pos[:, 2]
    rgb = np.tile(np.array(GREY, float), (n, 1))
    painted = np.ones(n, bool)
    w = max(texel * 1.05, 0.05)

    def set_(mask, colour, scheme=False):
        rgb[mask] = colour
        painted[mask] = scheme

    def shade(mask, factor):
        rgb[mask] *= factor

    if kind in ("tyre", "hub", "strut", "chrome", "hose", "lamp"):
        rgb[:] = {"tyre": (38, 39, 42), "hub": (178, 182, 186), "strut": (190, 194, 196), "chrome": (214, 218, 224),
                  "hose": (36, 36, 38), "lamp": (232, 232, 214)}[kind]
        painted[:] = False
        r, ang = np.hypot(y, z), np.arctan2(y, z)
        if kind == "tyre":                          # tread grooves, a sidewall ring
            shade((r > 0.49) & (lines(x, 0.085, max(texel * 0.9, 0.02))), 0.5)
            shade(np.abs(r - 0.4) < max(texel * 0.6, 0.014), 1.45)
        if kind == "hub":
            shade((r > 0.19) & (r < 0.25), 0.62)
            set_((np.abs(r - 0.155) < 0.028) & ((ang / (2 * math.pi) * 8) % 1 < 0.35), (78, 82, 90))
            shade(r < 0.07, 0.72)
            shade(((ang / (2 * math.pi)) % 1 < 0.06) & (r > 0.09), 0.6)     # shows the wheel turning
        if kind in ("strut", "chrome"):
            shade(noise(pos, 0.2, 14) > 0.66, 0.9)
        return rgb, painted

    if kind in ("tyre", "gear", "cove", "dark", "duct", "nozzle", "blade", "turbine", "spinner"):
        colour = {"tyre": (30, 31, 33), "gear": (112, 116, 120), "cove": (90, 96, 104), "dark": (16, 17, 20),
                  "duct": (96, 104, 112), "nozzle": (74, 68, 62), "blade": (150, 154, 160), "turbine": (52, 46, 42),
                  "spinner": (170, 174, 178)}[kind]
        rgb[:] = colour
        painted[:] = False
        r = np.hypot(x, y)
        ang = np.arctan2(x, y)
        if kind == "gear":
            shade(noise(pos, 0.3, 5) > 0.62, 0.8)
        if kind == "duct":
            rgb *= np.clip(1.15 + z * 0.3, 0.35, 1.0)[:, None]
        if kind == "blade":
            rgb *= (0.55 + 0.45 * np.clip((r - 0.35) / 0.95, 0, 1))[:, None]
            shade(r > 1.24, 1.12)
        if kind == "turbine":
            shade((ang / (2 * math.pi) * 36 % 1 < 0.45) & (r > 0.3), 1.9)
        if kind == "spinner":
            set_((((ang / (2 * math.pi) - r * 1.6) % 1) < 0.16) & (r > 0.06) & (r < 0.34), (238, 238, 232))
        return rgb, painted

    # panel to panel tone, weathering
    cell = (np.floor(x / 2.3), np.floor(y / 1.9), np.floor(z / 2.9))
    rgb *= (0.985 + 0.03 * hashed(*[c.astype(np.int64) + 500 for c in cell]))[:, None]
    rgb *= (0.985 + 0.03 * noise(pos * (1, 1, 0.35), 1.6, 3))[:, None]
    under = nrm[:, 1] < -0.35
    shade(under, 0.94)
    streak = noise(pos * (3.0, 3.0, 0.22), 1.0, 9)
    shade((streak > 0.74) & (np.abs(nrm[:, 1]) < 0.9), 0.965)

    if part == "body":
        seam = lines(z, 2.9, w, 0.4) | (lines(y, 1.9, w, 0.2) & (np.abs(nrm[:, 0]) > 0.5) & (z > -52))
        shade(seam, 0.86)
        side = np.abs(nrm[:, 0]) > 0.45
        # radome
        set_(z > 4.25, (146, 152, 160), True)
        shade(np.abs(z - 4.25) < w, 0.75)
        # crew door (port), troop doors aft, overwing and upper deck hatches
        for a0, a1, b0, b1, only in ((-3.9, -2.7, 2.6, 4.7, 1), (-44.0, -42.7, 3.2, 5.2, 0), (-17.0, -16.2, 7.4, 8.4, 0),
                                     (-32.0, -31.2, 7.3, 8.3, 0)):
            m = side & box_edge(z, y, a0, a1, b0, b1, w * 0.7) & (only == 0 or x > 0)
            set_(m, (74, 78, 86))
        for zz in (-7.5, -10.5, -36.5, -39.5):
            set_(side & (np.abs(z - zz) < 0.2) & (np.abs(y - 8.0) < 0.22), (40, 48, 58))
        # windscreen surround and wiper shadows
        near = (z > 1.4) & (z < 3.9) & (y > 7.45) & (y < 8.6)
        set_(near, (58, 62, 68))
        # air refuelling guide marks on the crown
        top = nrm[:, 1] > 0.6
        for off in (0.0, 0.55):
            d = np.minimum(seg(np.abs(x), z, (0.0, 0.9 - off), (1.15, -0.1 - off)),
                           seg(np.abs(x), z, (1.15, -0.1 - off), (1.7, -0.9 - off)))
            set_(top & (y > 7.5) & (d < 0.11), (228, 230, 228))
        set_(top & box_edge(x, z, -0.55, 0.55, -4.6, -3.0, w), (222, 190, 60))
        # main gear sponsons' doors
        for a0, a1 in ((-31.0, -27.0), (-26.6, -22.6)):
            shade(side & (np.abs(x) > 3.6) & box_edge(z, y, a0, a1, 1.0, 2.9, w * 0.6), 0.7)
    elif part in ("wing", "tail"):
        ax = np.abs(x)
        if part == "wing":
            chord = np.array([trail(a) - lead(a) for a in ax])
            u = (z - np.array([lead(a) for a in ax])) / chord
            flat_ = np.abs(nrm[:, 1]) > 0.4
            shade(flat_ & (lines(u, 0.19, w / np.abs(chord).mean(), 0.12) | lines(ax, 3.4, w, 1.2)), 0.85)
            set_((u < 0.085) & (np.abs(nrm[:, 0]) < 0.6), (112, 118, 127), True)          # leading edge, blunt nose included
            top = nrm[:, 1] > 0.4
            # walkway lines on the upper skin
            shade(top & (ax > 8) & (ax < 24) & ((np.abs(u - 0.2) < 0.004) | (np.abs(u - 0.55) < 0.004)), 0.8)
            shade(top & (ax > 24) & (np.abs(ax - 24.0) < w) & (u > 0.2) & (u < 0.55), 0.8)
            shade(under & (noise(pos * (1, 1, 0.3), 1.8, 21) > 0.7), 0.955)
        else:
            fin = (ax < 1.3) & (y < 17.6) & (y > 9.0)
            plane = (y > 16.0) & (ax > 1.3)
            for mask, at, table, across, step in ((fin, y, TAIL["fin"], np.abs(nrm[:, 0]) > 0.5, 2.6),
                                                  (plane, ax, TAIL["plane"], np.abs(nrm[:, 1]) > 0.5, 2.2)):
                if not mask.any():
                    continue
                lead_z = np.interp(at, table[:, 0], table[:, 1])
                chord = lead_z - np.interp(at, table[:, 0], table[:, 2])
                back = (lead_z - z) / np.maximum(chord, 0.5)          # 0 at the leading edge, 1 trailing
                set_(mask & (back < 0.1), (112, 118, 127), True)
                shade(mask & (np.abs(back - 0.1) * chord < w * 0.6), 0.78)
                shade(mask & across & ((np.abs(back - 0.45) * chord < w * 0.5) | (np.abs(back - 0.7) * chord < w * 0.6)), 0.84)
                shade(mask & across & (back > 0.1) & (back < 0.7) & lines(at, step, w * 0.8, 0.6), 0.91)
            shade(~fin & ~plane & lines(z, 2.9, w, 0.4), 0.9)          # the root fairings
            stub = (y < 9.2) & (ax > 3.4) & (ax < 4.7)                  # the wing's leading edge runs on over its stub
            set_(stub & (z > ROOT_LE - 0.9), (112, 118, 127), True)
    elif kind in ("cowl", "core", "lip", "pylon", "canoe"):
        ang = np.arctan2(x, y)
        s = -z
        if kind == "lip":
            rgb[:] = (192, 190, 182)
            painted[:] = False
            shade(noise(pos, 0.25, 4) > 0.6, 0.93)
        if kind == "cowl":
            shade(lines(s, 1.15, w, 0.55) | ((np.abs(np.abs(ang) - 1.55) < 0.03) & (s > 0.7)), 0.78)
            set_((np.abs(s - 2.35) < w) , (58, 62, 70))
            set_((np.abs(s - 0.34) < w * 0.4), (168, 60, 55))
        if kind == "core":
            rgb[:] = (122, 120, 118)
            painted[:] = False
            shade(lines(s, 0.9, w, 0.2), 0.82)
            rgb[s > 4.6] *= np.array((0.9, 0.84, 0.76))
            rgb *= np.clip(1.25 - (s - 3.0) * 0.1, 0.7, 1.0)[:, None]
        if kind == "pylon":
            shade(lines(z, 1.3, w) | lines(y, 0.8, w), 0.86)
        if kind == "canoe":
            shade(noise(pos, 0.6, 8) > 0.6, 0.94)

    lay = "fin" if part == "tail" else part
    decals.lay(lay, pos, nrm, rgb, painted)
    return rgb, painted


SS = 3


def raster(tris, uv, groups, part_of, local_of, decals):
    big = CORNER * SS
    rgb = np.zeros((big, big, 3))
    mask = np.zeros((big, big))
    filled = np.zeros((big, big), bool)
    uv = [None if q is None else q * SS for q in uv]
    for members in groups:
        texels, pos, nrm, keys, scale = {}, [], [], [], 0.05
        for i in members:
            q = uv[i]
            e1, e2 = q[1] - q[0], q[2] - q[0]
            area = e1[0] * e2[1] - e1[1] * e2[0]
            if abs(area) < 1e-6:
                continue
            lo = np.maximum(np.floor(q.min(axis=0) - 1).astype(int), 0)
            hi = np.minimum(np.ceil(q.max(axis=0) + 1).astype(int), big)
            gx, gy = np.meshgrid(np.arange(lo[0], hi[0]), np.arange(lo[1], hi[1]))
            gx, gy = gx.ravel(), gy.ravel()
            d = np.column_stack([gx + 0.5, gy + 0.5]) - q[0]
            b1 = (d[:, 0] * e2[1] - d[:, 1] * e2[0]) / area
            b2 = (e1[0] * d[:, 1] - e1[1] * d[:, 0]) / area
            b = np.column_stack([1 - b1 - b2, b1, b2])
            out = -b.min(axis=1)
            near = out < 1.6 * SS / max(np.sqrt(abs(area)), 1.0)
            world = tris[i][0]
            metres = np.linalg.norm(np.cross(world[1] - world[0], world[2] - world[0]))
            scale = math.sqrt(metres / abs(area)) if metres > 1e-9 else scale
            for k in np.flatnonzero(near):
                key = (int(gy[k]), int(gx[k]))
                c = np.clip(b[k], 0, 1)
                c /= c.sum()
                if key not in texels or out[k] < texels[key][0]:
                    texels[key] = (out[k], i, c)
        if not texels:
            continue
        keys = list(texels)
        pts = np.array([texels[k][2] @ local_of[texels[k][1]][0] for k in keys])
        ns = np.array([texels[k][2] @ local_of[texels[k][1]][1] for k in keys])
        ns /= np.maximum(np.linalg.norm(ns, axis=1, keepdims=True), 1e-9)
        first = texels[keys[0]][1]
        col, painted = paint(tris[first][2], part_of[first], pts, ns, decals, min(scale * SS, 0.2))
        ys, xs = np.array([k[0] for k in keys]), np.array([k[1] for k in keys])
        rgb[ys, xs] = col
        mask[ys, xs] = painted
        filled[ys, xs] = True
    block = lambda a: a.reshape((CORNER, SS, CORNER, SS) + a.shape[2:]).sum(axis=(1, 3))
    count = block(filled.astype(float))
    rgb = block(rgb * filled[..., None]) / np.maximum(count, 1)[..., None]
    mask = (block(mask * filled) / np.maximum(count, 1) > 0.5).astype(float)
    filled = count > 0
    for _ in range(3):                                                  # bleed into the gutters
        for axis in (0, 1):
            for step in (1, -1):
                take = ~filled & np.roll(filled, step, axis)
                rgb[take] = np.roll(rgb, step, axis)[take]
                mask[take] = np.roll(mask, step, axis)[take]
                filled |= take
    rgb[~filled] = GREY
    rgb = np.clip(np.round(rgb / 2) * 2, 0, 255)
    return rgb.astype(np.uint8), (mask * 255).astype(np.uint8)


# ------------------------------------------------------------------ main

def source(commit, rel):
    return subprocess.run(["git", "-C", ROOT, "show", f"{commit}:{ASSETS}/{rel}"], check=True, capture_output=True).stdout


def part_kind(name):
    """(paint part, kind) of a source node kept as it is."""
    if "wheel" in name and "nose_wheels_l" != name:
        return "gear", "tyre"
    if name.startswith(("bogie", "strut", "gear_nose", "nose_wheels")):
        return "gear", "gear"
    if name in ("airframe", "rudder_mesh", "left_elevator_mesh", "right_elevator_mesh"):
        return "tail", "tail"
    if name.startswith("fairing"):
        return "body", "body"
    return "body", "body"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out")
    ap.add_argument("--source", default=SOURCE)
    args = ap.parse_args()
    with tempfile.TemporaryDirectory() as tmp:
        path = os.path.join(tmp, "c5.glb")
        with open(path, "wb") as f:
            f.write(source(args.source, "models/aircraft/c5/c5.glb"))
        model = Model(*glb.read(path))
    doc = model.doc
    paint_id = next(i for i, m in enumerate(doc["materials"]) if m["name"] == "paint")

    # node matrices written as translation and rotation: the icon and camera tools read nothing else
    for node in doc["nodes"]:
        if "matrix" in node:
            m = trs(node)
            assert np.allclose(m[:3, :3] @ m[:3, :3].T, np.eye(3), atol=1e-4) and np.linalg.det(m[:3, :3]) > 0, node["name"]
            del node["matrix"]
            node["translation"], node["rotation"] = [float(t) for t in m[:3, 3]], quat(m[:3, :3])

    # which way the source's surfaces move, before anything is rebuilt
    lifts = {n: te_up(model, n, n, n + "_mesh") for n in ("left_aileron", "right_aileron")}

    # what gets built: (mesh node, triangles in its frame, triangles in the paint's frame, paint part)
    jobs = []
    pod = nacelle()
    blades = fan()
    for s, wing in ((1, "wing_left"), (-1, "wing_right")):
        structure = fixed_wing(s)
        shroud(s, 4.9, AILERON[0], structure)
        for x in (9.0, 15.2, 21.0):
            canoe(structure, s, x, 0.48, 0.845, 0.42, "fore")
        canoe(structure, s, 27.5, 0.55, 0.75, 0.26)
        jobs.append((wing, structure, structure, "wing"))
    for i, (cx, cy, z0) in enumerate(ENGINES):
        wing = "wing_left" if cx > 0 else "wing_right"
        here = moved(pod, v(cx, cy, z0))
        hang = []
        pylon(hang, i)
        jobs.append((wing, here, pod, "pod"))
        jobs.append((wing, hang, hang, "wing_pylon"))
        hinge = "fan_%d_hinge" % i
        r = trs(model.node(hinge))[:3, :3]
        at = v(cx, cy, z0 - FAN_AFT)
        model.node(hinge)["translation"] = [float(t) for t in at]
        jobs.append(("fan_%d" % i, [(p @ r, n @ r, k) for p, n, k in blades], blades, "fan"))

    for s, side, wing in ((1, "left", "wing_left"), (-1, "right", "wing_right")):
        for key, (x0, x1) in FLAPS.items():
            name = "%s_%s" % (side, key)
            mesh = []
            span(s, x0, x1, lambda x: flap_line(x) - 0.006, lambda x: 1.0, "wing", mesh, nose=True, shrink=0.9)
            for x, r in ((9.0, 0.34), (15.2, 0.34), (21.0, 0.34)):
                if x0 < x < x1:
                    canoe(mesh, s, x, 0.755, 1.04, r * 1.08, "aft")
            node, local, world, r = surface(model, wing, name, s, x0, x1, lambda x: flap_line(x), mesh)
            jobs.append((name + "_mesh", local, world, "wing"))
            slide = [[float(c) for c in np.array((0.0, -down, -aft)) @ r] for aft, down in ((0.0, 0.0), FLAP_HALF, FLAP_FULL)]
            model.clip("flaps", [name], [
                (name, "rotation", [0, 0.5714, 1], [turn_x(0), turn_x(17), turn_x(36)]),
                (name, "translation", [0, 0.5714, 1], slide)])
        name = side + "_slat"
        mesh = []
        span(s, SLAT[0], SLAT[1], lambda x: 0.0, lambda x: slat_line(x) * 1.02, "wing", mesh, tail=True, steps=6,
             shrink=0.98)
        node, local, world, _ = surface(model, wing, name, s, SLAT[0], SLAT[1], lambda x: slat_line(x), mesh)
        jobs.append((name + "_mesh", local, world, "wing"))
        model.clip("flaps", [name], [
            (name, "rotation", [0, 0.5714, 1], [turn_x(0), turn_x(-17), turn_x(-22)]),
            (name, "translation", [0, 0.5714, 1], [[0, 0, 0], [0, -0.2, -0.62], [0, -0.3, -0.75]])])
        name = side + "_aileron"
        mesh = []
        span(s, AILERON[0], AILERON[1], lambda x: flap_line(x) - 0.006, lambda x: 1.0, "wing", mesh, nose=True, shrink=0.96)
        node, local, world, _ = surface(model, wing, name, s, AILERON[0], AILERON[1], lambda x: flap_line(x), mesh)
        jobs.append((name + "_mesh", local, world, "wing"))
        last = -15 if lifts[name] else 15
        model.clip(name, [name], [(name, "rotation", [0, 0.5, 1], [turn_x(-last), turn_x(0), turn_x(last)])])

    rehinge(model, "rudder", (0, 9.9, -59.92), (0, 17.0, -62.55))
    for side, name in ((1, "left"), (-1, "right")):
        rehinge(model, name + "_elevator", (side * 0.8, 18.66, -62.72), (side * 10.4, 17.58, -64.85))

    restage(model, "nose_doors", {"visor": (0.0, 0.6), "nose_ramp": (0.45, 0.8), "nose_ramp_ext": (0.7, 1.0)})
    restage(model, "cargo_doors", {"clamshell_l": (0.0, 0.8), "clamshell_r": (0.0, 0.8), "ramp_ext": (0.6, 1.0)})

    for s, side, wing in ((1, "left", "wing_left"), (-1, "right", "wing_right")):
        local, world = spoiler(model, wing, side + "_spoiler", s)
        jobs.append((side + "_spoiler", local, world, "wing"))

    gear = gear_jobs(model)
    retract(model)
    for name, local, frame, key in gear:
        jobs.append((name, local, frame, "gear"))
    shares = {id(local): key for name, local, frame, key in gear if key}

    # every other painted mesh keeps its shape and is painted anew
    worlds = model.worlds()
    built = {j[0] for j in jobs}
    kept, fairing = [], {}
    for i, node in enumerate(doc["nodes"]):
        if "mesh" not in node or node["name"] in built:
            continue
        for prim in doc["meshes"][node["mesh"]]["primitives"]:
            if prim.get("material") != paint_id:
                continue
            attr = prim["attributes"]
            pos, nrm = model.acc(attr["POSITION"]).astype(float), model.acc(attr["NORMAL"]).astype(float)
            idx = model.acc(prim["indices"]).ravel().astype(int) if "indices" in prim else np.arange(len(pos))
            m = worlds[i]
            part, kind = part_kind(node["name"])
            local = [(pos[c], nrm[c], kind) for c in idx.reshape(-1, 3)]
            world = [(p @ m[:3, :3].T + m[:3, 3], n @ m[:3, :3].T, kind) for p, n, _ in local]
            if node["name"] == "body":      # two fixed copies of the nose wheels, which never retracted
                keep = [k for k, (p, _, _) in enumerate(world)
                        if not (p[:, 1].max() < 1.05 and p[:, 2].min() > -3.5 and p[:, 2].max() < -2.1)]
                assert len(world) - len(keep) in (0, 40), "unexpected low faces in the body"
                local, world = [local[k] for k in keep], [world[k] for k in keep]
            fixed = {"rudder_mesh": lambda c: c[1] > 17.05, "left_elevator_mesh": lambda c: abs(c[0]) < 0.75,
                     "right_elevator_mesh": lambda c: abs(c[0]) < 0.75}.get(node["name"])
            if fixed:       # the fin and tailplane fairing that rode along with the surface stays put
                stay = [fixed(p.mean(axis=0)) for p, _, _ in world]
                fairing.setdefault(node["name"][:-5] + "_mount", []).extend(t for t, k in zip(world, stay) if k)
                local = [t for t, k in zip(local, stay) if not k]
                world = [t for t, k in zip(world, stay) if not k]
            if node["name"] in ("rudder_mesh", "left_elevator_mesh", "right_elevator_mesh"):
                # open shells: swung, their noses show the inside of the far skin, which needs a face of its own
                back = lambda tris: [(p[::-1], -n[::-1], "cove") for p, n, _ in tris]
                local, world = local + back(local), world + back(world)
            kept.append((prim, local, world, part))

    for mount, mesh in tail_caps().items():
        mesh = mesh + fairing.get(mount, [])
        m = model.worlds()[model.index[mount]]
        local = [((p - m[:3, 3]) @ m[:3, :3], n @ m[:3, :3], k) for p, n, k in mesh]
        jobs.append((mount, local, mesh, "tail"))

    # one set of texels per shape: the four pods and fans share theirs
    tris, part_of, frame_of, slots = [], [], [], []
    seen = {}

    def texels(key, frame, part):
        if key is not None and key in seen:
            return seen[key]
        start = len(tris)
        for p, n, k in frame:
            tris.append((p, n, k))
            part_of.append(part)
            frame_of.append((p, n))
        span_ = range(start, len(tris))
        if key is not None:
            seen[key] = span_
        return span_

    for name, local, world, part in jobs:
        key = "pod" if part == "pod" else "fan" if part == "fan" else shares.get(id(local))
        slots.append(texels(key, world, {"wing_pylon": "pod"}.get(part, part)))
    kept_slots = []
    for prim, local, world, part in kept:
        kept_slots.append(texels(None, world, part))

    decals = Decals()
    measure_tail(tris, part_of)
    alias = mirrors(tris, part_of, decals)
    own = [i for i in range(len(tris)) if i not in alias]
    packed, groups = unwrap([tris[i] for i in own], [part_of[i] for i in own])
    uv = [None] * len(tris)
    for i, st in zip(own, packed):
        uv[i] = st
    groups = [[own[k] for k in members] for members in groups]
    for i, (twin, order) in alias.items():
        uv[i] = uv[twin][order]
    print("exterior: %d of %d triangles share their mirror image's texels" % (len(alias), len(tris)))
    rgb, mask = raster(tris, uv, groups, part_of, frame_of, decals)

    def buffers(local, span_):
        pos = np.array([p for p, n, k in local]).reshape(-1, 3)
        nrm = np.array([n for p, n, k in local]).reshape(-1, 3)
        nrm = nrm / np.maximum(np.linalg.norm(nrm, axis=1, keepdims=True), 1e-9)
        st = np.array([uv[i] for i in span_]).reshape(-1, 2) / SHEET
        return {"POSITION": model.add(pos, "VEC3", 34962, True), "NORMAL": model.add(nrm, "VEC3", 34962),
                "TEXCOORD_0": model.add(st, "VEC2", 34962)}

    merged = {}
    for (name, local, world, part), span_ in zip(jobs, slots):
        entry = merged.setdefault(name, ([], []))
        entry[0].extend(local)
        entry[1].extend(span_)
    for name, (local, span_) in merged.items():
        node = model.node(name)
        if "mesh" not in node:
            doc["meshes"].append({"name": name, "primitives": []})
            node["mesh"] = len(doc["meshes"]) - 1
        doc["meshes"][node["mesh"]]["primitives"] = [{"attributes": buffers(local, span_), "material": paint_id,
                                                      "indices": model.counting(len(local) * 3)}]
    for (prim, local, world, part), span_ in zip(kept, kept_slots):
        prim["attributes"] = buffers(local, span_)
        prim["indices"] = model.counting(len(local) * 3)

    out_model = os.path.join(args.out or os.path.join(ROOT, ASSETS, "models/aircraft/c5"), "c5.glb")
    textures = args.out or os.path.join(ROOT, ASSETS, "textures/aircraft/c5")
    os.makedirs(os.path.dirname(out_model), exist_ok=True)
    fold_mesh_nodes(model)
    cockpit_c5.apply(model)
    repack(model)
    glb.write(out_model, doc, bytes(model.blob))
    print("wrote", out_model, os.path.getsize(out_model), "bytes,", len(doc["nodes"]), "nodes")
    sheets(args.source, textures, rgb, mask)


def repack(model):
    """Unused accessors and views dropped."""
    doc = model.doc
    used = set()
    prims = [p for m in doc["meshes"] for p in m["primitives"]]
    for p in prims:
        used.update(p["attributes"].values())
        if "indices" in p:
            used.add(p["indices"])
    for a in doc.get("animations", []):
        for s in a["samplers"]:
            used.update((s["input"], s["output"]))
    order = sorted(used)
    remap = {old: new for new, old in enumerate(order)}
    accessors = [doc["accessors"][i] for i in order]
    views = sorted({a["bufferView"] for a in accessors} | {i["bufferView"] for i in doc.get("images", []) if "bufferView" in i})
    vmap, out, table = {}, bytearray(), []
    for old in views:
        view = dict(doc["bufferViews"][old])
        while len(out) % 4:
            out.append(0)
        start = view.get("byteOffset", 0)
        view["byteOffset"] = len(out)
        out.extend(model.blob[start:start + view["byteLength"]])
        vmap[old] = len(table)
        table.append(view)
    for a in accessors:
        a["bufferView"] = vmap[a["bufferView"]]
    for i in doc.get("images", []):
        if "bufferView" in i:
            i["bufferView"] = vmap[i["bufferView"]]
    for p in prims:
        p["attributes"] = {k: remap[x] for k, x in p["attributes"].items()}
        if "indices" in p:
            p["indices"] = remap[p["indices"]]
    for a in doc.get("animations", []):
        for s in a["samplers"]:
            s["input"], s["output"] = remap[s["input"]], remap[s["output"]]
    doc["accessors"], doc["bufferViews"] = accessors, table
    doc["buffers"][0]["byteLength"] = len(out)
    model.blob = out


def sheets(commit, out, rgb, mask):
    """The corner replaced on the sheet and its damage tiles; the margin (interior, panes) stays the source's."""
    exterior = Image.fromarray(rgb, "RGB").convert("RGBA")
    coat = Image.new("RGBA", (CORNER, CORNER), GREY + (0,))
    coat.putalpha(Image.fromarray(mask, "L"))
    with tempfile.TemporaryDirectory() as tmp:
        clean = os.path.join(tmp, "c5.png")
        exterior.save(clean)
        coat.save(os.path.join(tmp, "c5_paint.png"))
        damage_textures.derive(clean)
        for suffix in ("", "_damaged", "_wrecked"):
            sheet = Image.open(io.BytesIO(source(commit, "textures/aircraft/c5/c5%s.png" % suffix))).convert("RGBA")
            assert sheet.size == (SHEET, SHEET)
            with Image.open(os.path.join(tmp, "c5%s.png" % suffix)) as tile:
                sheet.paste(tile.convert("RGBA"), (0, 0))
            sheet.save(os.path.join(out, "c5%s.png" % suffix), optimize=True)
            full = Image.new("RGBA", (SHEET, SHEET), (0, 0, 0, 0))
            with Image.open(os.path.join(tmp, "c5%s_paint.png" % suffix)) as m:
                full.paste(m.convert("RGBA"), (0, 0))
            full.save(os.path.join(out, "c5%s_paint.png" % suffix), optimize=True)
    print("wrote the sheets in", out)


if __name__ == "__main__":
    main()

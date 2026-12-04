"""Riverine patrol boat (SURC): every drawn mesh rebuilt around the old rig, one atlas layout + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/model_riverine.py" -- <work dir>
    python tools/internal/model_riverine_paint.py <work dir>

Source = the model of commit SOURCE (its sockets, mount nodes, collider, hit boxes), so a rerun does not stack on its
own output. Frame: pack (x port, y up, z bow). Geometry kit, atlas packing and AO bake come from interior_m1a2.py.
Writes <work>/mesh.npz, layout.json, parts.json, ao.png.
"""
import json
import math
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
from interior_m1a2 import (R, T, arc, asm, basis, box, corners, cyl, disc, edgebolts, emit, face, frame_from,  # noqa: E402
                           island, knob, lamp, newell, norm, paint, rot, switch, dial, tube, v3)

ROOT = K.ROOT
PACK = K.PACK
SOURCE = "aa747405"
SIZE = 2048

# ------------------------------------------------------------------ paint

CAMO = (85, 95, 64)
OLIVE = (84, 92, 64)
DOLIVE = (60, 68, 50)
BILGE = (48, 55, 42)
DECKC = (100, 103, 88)
GUNMETAL = (62, 66, 60)
STEEL = (112, 115, 106)
RUBBER = (34, 36, 31)
VINYL = (48, 50, 43)
TANC = (142, 124, 88)
RED = (164, 44, 30)
LENS_G = (46, 150, 84)
LENS_W = (205, 210, 190)
SCREEN = (16, 30, 24)
INK = (28, 30, 24)
PALE = (196, 198, 170)
YELLOW = (214, 176, 44)


def camo(d=None, tint=1.0, s="camo", **kw):
    return paint(CAMO, s, d, unique=True, tint=tint, **kw)


def olive(d=None, **kw):
    return paint(OLIVE, "paint", d, **kw)


DOLIVEP = paint(DOLIVE, "paint")
METALP = paint(GUNMETAL, "metal")
STEELP = paint(STEEL, "metal")
RUBBERP = paint(RUBBER, "rubber")
VINYLP = paint(VINYL, "vinyl")
REDP = paint(RED, "paint")
BORE = paint((14, 15, 13), "flat")


def lens(c):
    return paint(c, "glass", noedge=True)


# ------------------------------------------------------------------ extra shapes

@K.primitive("prism")
def prism(node, poly, vec, spec, faces=None, skip=()):
    """Planar convex polygon swept along vec. faces: 'a' (the polygon), 'b' (its far side), 'sides', or a side index."""
    faces = faces or {}
    a = [v3(p) for p in poly]
    b = [p + v3(vec) for p in a]
    mid = (sum(a) + sum(b)) / (2 * len(a))
    if "a" not in skip:
        face(node, a, faces.get("a", spec), away=mid)
    if "b" not in skip:
        face(node, b, faces.get("b", spec), away=mid)
    for i in range(len(a)):
        j = (i + 1) % len(a)
        if i not in skip:
            face(node, [a[i], a[j], b[j], b[i]], faces.get(i, faces.get("sides", spec)), away=mid)


def plan(pts, y):
    return [(x, y, z) for x, z in pts]


@K.primitive("loft")
def loft(node, rings, spec, smooth=False, caps=(None, None), closed=True, centres=None, u0=0.0, uv_flip=False):
    """Quads between consecutive cross-section rings. u runs along, v around. caps: spec for the two end polygons."""
    rings = [[v3(p) for p in r] for r in rings]
    mids = [v3(c) for c in centres] if centres is not None else [sum(r) / len(r) for r in rings]
    n = len(rings[0])
    span = n if closed else n - 1
    along = [u0]
    for i in range(1, len(rings)):
        along.append(along[-1] + float(np.linalg.norm(mids[i] - mids[i - 1])))
    around = [0.0]
    for k in range(span):
        around.append(around[-1] + float(max(np.linalg.norm(r[(k + 1) % n] - r[k]) for r in rings)))
    isl = island(dict(spec, tube=True), (np.zeros(3), np.zeros(3)))
    for i in range(len(rings) - 1):
        for k in range(span):
            j = (k + 1) % n
            pts = [rings[i][k], rings[i][j], rings[i + 1][j], rings[i + 1][k]]
            uv = [(along[i], around[k]), (along[i], around[k + 1]), (along[i + 1], around[k + 1]), (along[i + 1], around[k])]
            nrm = None
            if smooth:
                nrm = [norm(rings[a][b] - mids[a]) for a, b in ((i, k), (i, j), (i + 1, j), (i + 1, k))]
            c = sum(pts) / 4
            out = c - (mids[i] + mids[i + 1]) / 2
            if np.linalg.norm(newell(pts)) < 1e-9:
                continue
            if np.dot(newell(pts), out) < 0:
                pts, uv = pts[::-1], uv[::-1]
                nrm = nrm[::-1] if nrm else None
            emit(node, pts, uv, isl, nrm)
    for end, other, cs in ((0, 1, caps[0]), (-1, -2, caps[1])):
        if cs is not None:
            face(node, rings[end], cs, toward=mids[end] * 2 - mids[other])


@K.primitive("strip")
def strip(node, rows, spec, toward):
    """One painted sheet: rows of points (same count), quads between neighbouring rows, front towards `toward`.
    The sheet is unrolled (u along the rows, v across them), so a curving one never folds over itself in the atlas."""
    rows = [[v3(p) for p in r] for r in rows]
    n = len(rows[0])
    u = [0.0]
    for k in range(1, n):
        u.append(u[-1] + float(np.mean([np.linalg.norm(r[k] - r[k - 1]) for r in rows])))
    v = [[0.0] * n]
    for i in range(1, len(rows)):
        v.append([v[-1][k] + float(np.linalg.norm(rows[i][k] - rows[i - 1][k])) for k in range(n)])
    v = [[v[i][k] - v[-1][k] / 2 for k in range(n)] for i in range(len(rows))]
    isl = island(spec, (np.zeros(3), np.zeros(3)))
    for i in range(len(rows) - 1):
        for k in range(n - 1):
            quad = [(i, k), (i, k + 1), (i + 1, k + 1), (i + 1, k)]
            for tri in ((quad[0], quad[1], quad[2]), (quad[0], quad[2], quad[3])):
                pts = [rows[a][b] for a, b in tri]
                if np.linalg.norm(newell(pts)) < 1e-9:
                    continue
                uv = [(u[b], v[a][b]) for a, b in tri]
                c = sum(pts) / 3
                t = v3(toward(c) if callable(toward) else toward)
                if np.dot(newell(pts), t) < 0:
                    pts, uv = pts[::-1], uv[::-1]
                emit(node, pts, uv, isl)


def ring_of(c, a, b, r, n, phase=0.0):
    c, a, b = v3(c), norm(a), norm(b)
    return [c + (a * math.cos(2 * math.pi * k / n + phase) + b * math.sin(2 * math.pi * k / n + phase)) * r for k in range(n)]


@K.primitive("torus")
def torus(node, c, normal, R_, r, spec, n=16, m=6):
    e1, e2 = frame_from(normal)
    a = norm(normal)
    rings, mids = [], []
    for k in range(n + 1):
        t = 2 * math.pi * (k % n) / n
        d = e1 * math.cos(t) + e2 * math.sin(t)
        mid = v3(c) + d * R_
        mids.append(mid)
        rings.append(ring_of(mid, d, a, r, m))
    loft.__wrapped__(node, rings, spec, smooth=True, centres=mids)


# ------------------------------------------------------------------ hull and deck

# z, keel y, lower chine (x, y), upper chine (x, y), sheer (x, y)
STATIONS = [(-3.68, .13, .44, .18, 1.01, .29, 1.18, .66), (-2.80, .05, .47, .13, 1.10, .27, 1.28, .635),
            (-1.25, .03, .48, .11, 1.13, .26, 1.31, .625), (0.70, .03, .48, .11, 1.13, .26, 1.31, .625),
            (2.30, .08, .47, .14, 1.09, .27, 1.27, .645), (3.28, .19, .43, .21, .99, .30, 1.15, .685),
            (3.80, .27, .33, .275, .77, .33, .89, .72), (4.08, .27, .18, .28, .41, .33, .48, .735),
            (4.23, .26, .02, .265, .035, .33, .045, .72)]

def deck_y(z):
    return float(np.interp(z, [-3.68, 2.6, 3.28, 3.8, 4.16], [0.655, 0.655, 0.664, 0.684, 0.70]))


def hull():
    asm("hull")
    for s in (1, -1):
        keel = [(0.0, k, z) for z, k, *_ in STATIONS]
        low = [(s * r[2], r[3], r[0]) for r in STATIONS]
        up = [(s * r[4], r[5], r[0]) for r in STATIONS]
        sheer = [(s * r[6], r[7], r[0]) for r in STATIONS]
        strip("HULL", [keel, low], paint(BILGE, "bilge"), (0, -1, 0))
        strip("HULL", [low, up], paint(BILGE, "bilge"), lambda c, s=s: (s * 0.5, -1, 0))
        strip("HULL", [up, sheer], camo(tint=0.82), lambda c, s=s: (s, -0.1, 0.15 if c[2] > 3 else 0))
        # spray rail bonded along the upper chine
        rail = []
        for x, y, z in up[:-1]:
            z -= 0.006 if z < -3.6 else 0.0
            rail.append([(x - s * 0.012, y + 0.028, z), (x + s * 0.032, y + 0.004, z), (x - s * 0.006, y - 0.016, z)])
        loft("HULL", rail, paint(DOLIVE, "paint"), caps=(DOLIVEP, DOLIVEP))
    z, k, a, b, c, d, e, f = STATIONS[0]
    face("HULL", [(0, k, z), (a, b, z), (c, d, z), (e, f, z), (-e, f, z), (-c, d, z), (-a, b, z)],
         camo([T(0, 0.17, 0.056, "DANGER  WATERJETS", PALE)], tint=0.74), toward=(0, 0.4, -9))
    z, k, a, b, c, d, e, f = STATIONS[-1]
    face("HULL", [(0, k, z), (a, b, z), (c, d, z), (e, f, z), (-e, f, z), (-c, d, z), (-a, b, z)], camo(tint=0.8),
         toward=(0, 0.4, 9))
    # stem bar and tow eye
    tube("HULL", [(0, 0.20, 3.30), (0, 0.268, 3.80), (0, 0.268, 4.08), (0, 0.285, 4.235), (0, 0.71, 4.245)], 0.024, METALP)
    box("HULL", (0, 0.47, 4.25), (0.09, 0.13, 0.03), METALP)
    torus("HULL", (0, 0.465, 4.298), (1, 0, 0), 0.042, 0.011, STEELP, n=10, m=4)


def deck_edge():
    """Port half of the deck outline (x, z), stern to bow: just inside the collar tube all the way."""
    half = ARC[-1] / 2
    marks = sorted(set([0.0, half] + [s_of(z) for z in (-3.25, -2.30, -1.67, -1.40, 0.12, 0.87, 1.60)]
                       + [a for a in ARC if a <= half and frame_at(a)[0][2] > 1.9]))
    out = []
    for a in marks:
        c, _, side, _ = frame_at(a)
        p = c - side * 0.07
        if a == 0.0:
            p = v3((p[0], p[1], -3.68))
        out.append((max(float(p[0]), 0.0), float(p[2])))
    return out


def deck():
    asm("deck")
    tread = paint(DECKC, "tread", unique=True, noedge=True)
    edge = deck_edge()
    rows = [[(x * k, deck_y(z), z) for k in (1, 0.5, 0, -0.5, -1)] for x, z in edge]
    cabin = [i for i, (x, z) in enumerate(edge) if -1.7 < z < 0.9]
    strip("DECK", rows[:cabin[0] + 1], tread, (0, 1, 0))
    strip("DECK", rows[cabin[0]:cabin[-1] + 1], dict(tread, tint=0.92), (0, 1, 0))
    strip("DECK", rows[cabin[-1]:], tread, (0, 1, 0))


@K.primitive("lid")
def lid(node, outline, y, h, d, aft):
    prism(node, plan(outline, y - 0.006), (0, h + 0.006, 0), camo(tint=0.9), skip=("b",))
    face(node, plan(outline, y + h), camo(d), toward=(outline[0][0], y + 9, outline[0][1]),
         frame=(v3((1, 0, 0)), v3((0, 0, -1))) if aft else None)


def hatch(node, outline, y, h, d=None, handle=None, aft=False):
    """aft: the lid's lettering reads to someone looking aft."""
    lid(node, outline, y, h, d or [edgebolts(0.035, 0.16)], aft)
    if handle:
        x, z, along = handle
        a = v3((0.07, 0, 0) if along == "x" else (0, 0, 0.07))
        top = y + h
        tube(node, [v3((x, top - 0.004, z)) - a, v3((x, top + 0.026, z)) - a * 0.8, v3((x, top + 0.026, z)) + a * 0.8,
                    v3((x, top - 0.004, z)) + a], 0.011, METALP)


def chamfered(x0, x1, z0, z1, c):
    return [(x0 + c, z0), (x1 - c, z0), (x1, z0 + c), (x1, z1 - c), (x1 - c, z1), (x0 + c, z1), (x0, z1 - c), (x0, z0 + c)]


def deck_fittings():
    node = "FITTINGS_DECK"
    asm("foredeck_hatch")
    hatch(node, chamfered(-0.31, 0.31, 1.18, 1.74, 0.11), 0.655, 0.022, [edgebolts(0.05, 0.17), T(0, 0.09, 0.046, "NO STOWAGE", PALE)],
          handle=(0, 1.55, "x"), aft=True)
    asm("anchor_locker")
    hatch(node, chamfered(-0.18, 0.18, 3.52, 3.84, 0.07), deck_y(3.68), 0.024, [corners(0.045, 0.012)], handle=(0, 3.60, "x"))
    asm("engine_hatches")
    for s in (1, -1):
        xs = sorted((s * 0.31, s * 0.93))
        hatch(node, chamfered(xs[0], xs[1], -3.0, -2.02, 0.07), 0.655, 0.024,
              [edgebolts(0.04, 0.16), ["vents", 0.0, -0.1, 0.36, 0.26, 8]], handle=(s * 0.62, -2.2, "x"))
        for z in (-2.82, -2.5):
            box(node, (s * 0.937, 0.674, z), (0.035, 0.022, 0.1), METALP)
    asm("stowage_locker")
    box(node, (-0.955, 0.80, 1.42), (0.19, 0.29, 0.74), camo(), faces={"+x": camo([corners(0.03, 0.01)]),
        "+z": camo(), "-z": camo()})
    box(node, (-0.955, 0.958, 1.42), (0.765, 0.03, 0.205), camo(tint=0.9), r=rot(-90), faces={
        "+y": camo([T(0, 0, 0.06, "GEAR", PALE), corners(0.035, 0.009)])})
    for z in (1.2, 1.64):
        box(node, (-0.855, 0.915, z), (0.014, 0.075, 0.05), METALP)
    asm("jerry_cans")
    for z in (1.17, 1.50):
        box(node, (1.0, 0.845, z), (0.13, 0.385, 0.28), paint(OLIVE, "paint", unique=False), faces={
            "-x": olive([R(0, -0.015, 0.17, 0.012, DOLIVE), T(0, 0.085, 0.036, "WATER", PALE)])}, ch=0.025)
        tube(node, [(1.0, 1.03, z - 0.08), (1.0, 1.075, z - 0.06), (1.0, 1.075, z + 0.06), (1.0, 1.03, z + 0.08)], 0.012, DOLIVEP)
    asm("can_straps")
    box(node, (0.930, 0.745, 1.335), (0.012, 0.045, 0.66), METALP)
    for z in (1.014, 1.656):
        box(node, (1.021, 0.745, z), (0.19, 0.036, 0.012), METALP)
    asm("ammo_cans")
    for s in (1, -1):
        for k, x in enumerate((0.68, 0.86)):
            box(node, (s * x, 0.76, -3.5), (0.15, 0.215, 0.27), olive(), faces={
                "+z": olive([T(0, 0.025, 0.032, "40MM", PALE), R(0, -0.055, 0.11, 0.012, YELLOW)])})
            box(node, (s * x, 0.874, -3.5), (0.155, 0.018, 0.275), DOLIVEP)
            tube(node, [(s * x - 0.035, 0.878, -3.5), (s * x - 0.025, 0.908, -3.5), (s * x + 0.025, 0.908, -3.5),
                        (s * x + 0.035, 0.878, -3.5)], 0.008, METALP)
    asm("pad_eyes")
    for x, z in ((0.0, 2.55), (0.55, 1.95), (-0.55, 1.95), (0.0, -1.99)):
        y = deck_y(z)
        box(node, (x, y + 0.006, z), (0.09, 0.014, 0.09), METALP)
        tube(node, [(x - 0.028, y + 0.008, z), (x - 0.018, y + 0.034, z), (x + 0.018, y + 0.034, z), (x + 0.028, y + 0.008, z)], 0.008, STEELP)


# ------------------------------------------------------------------ collar

COLLAR_R = 0.26
# tube centre line, port side stern to bow (x, y, z)
SPINE = [(1.34, .835, -3.63), (1.35, .835, -3.25), (1.40, .835, -2.30), (1.43, .84, -1.40), (1.43, .84, 0.20),
         (1.40, .845, 1.30), (1.34, .86, 2.30), (1.25, .875, 2.90), (1.15, .89, 3.30), (0.99, .91, 3.70),
         (0.76, .93, 3.99), (0.47, .94, 4.19), (0.18, .95, 4.275), (0.0, .95, 4.285)]


def catmull(p0, p1, p2, p3, t):
    return 0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t ** 3)


def spine_path():
    """Smoothed centre line all the way round: port stern, bow, starboard stern."""
    full = [v3(p) for p in SPINE] + [v3((-x, y, z)) for x, y, z in SPINE[-2::-1]]
    out = []
    for i in range(len(full) - 1):
        p0, p1, p2, p3 = full[max(i - 1, 0)], full[i], full[i + 1], full[min(i + 2, len(full) - 1)]
        n = 1 if max(p1[2], p2[2]) < 2.35 else 2
        for k in range(n):
            out.append(catmull(p0, p1, p2, p3, k / n))
    out.append(full[-1])
    return out


PATH = spine_path()
ARC = [0.0]
for _a, _b in zip(PATH, PATH[1:]):
    ARC.append(ARC[-1] + float(np.linalg.norm(_b - _a)))


def frame_at(s):
    """(centre, along, outboard, up) at arc length s."""
    s = min(max(s, 0.0), ARC[-1])
    i = min(int(np.searchsorted(ARC, s, side="right")) - 1, len(PATH) - 2)
    t = (s - ARC[i]) / (ARC[i + 1] - ARC[i])
    c = PATH[i] + (PATH[i + 1] - PATH[i]) * t

    def tangent(k):
        a, b = PATH[max(k - 1, 0)], PATH[min(k + 1, len(PATH) - 1)]
        return norm(b - a)

    d = norm(tangent(i) * (1 - t) + tangent(i + 1) * t)
    flat = norm((d[0], 0, d[2]))
    out = v3((flat[2], 0, -flat[0]))
    return c, d, out, norm(np.cross(d, out)) * (1 if np.cross(d, out)[1] > 0 else -1)


def on_collar(s, deg, r):
    c, d, out, up = frame_at(s)
    t = math.radians(deg)
    return c + (out * math.cos(t) + up * math.sin(t)) * r


def s_of(z, side=1):
    """Arc length where the centre line passes z on the port (1) or starboard (-1) side."""
    half = len(PATH) // 2
    idx = range(0, half + 1) if side > 0 else range(len(PATH) - 1, half - 1, -1)
    prev = None
    for i in idx:
        if prev is not None and (PATH[prev][2] - z) * (PATH[i][2] - z) <= 0 and PATH[prev][2] != PATH[i][2]:
            t = (z - PATH[prev][2]) / (PATH[i][2] - PATH[prev][2])
            return ARC[prev] + (ARC[i] - ARC[prev]) * t
        prev = i
    raise ValueError(z)


def collar_x(z):
    return float(np.interp(z, [p[2] for p in SPINE[:11]], [p[0] for p in SPINE[:11]]))


def collar_ring(s, r, n=14, c_override=None):
    c, d, out, up = frame_at(s)
    if c_override is not None:
        c = c + d * c_override
    return ring_of(c, out, up, r, n, phase=math.pi / n), c


def stations(s0, s1):
    return [s0] + [a for a in ARC if s0 + 0.02 < a < s1 - 0.02] + [s1]


def collar():
    asm("collar")
    total = ARC[-1]
    cuts = [0.0]
    for z in (-1.95, -0.25, 1.50, 2.95):
        cuts += [s_of(z, 1), s_of(z, -1)]
    cuts += [total / 2, total]
    cuts = sorted(cuts)
    for a, b in zip(cuts, cuts[1:]):
        rings, mids = zip(*[collar_ring(s, COLLAR_R) for s in stations(a, b)])
        loft("COLLAR_TUBE", rings, camo(), smooth=True, centres=mids, u0=a)
    # rounded stern ends
    for s, sign in ((0.0, -1), (total, 1)):
        rings, mids = [], []
        for off, r in ((0.0, COLLAR_R), (0.035, 0.232), (0.058, 0.165)):
            ring, c = collar_ring(s, r, c_override=sign * off)
            rings.append(ring)
            mids.append(c)
        loft("COLLAR_TUBE", rings, camo(tint=0.86), centres=mids, caps=(None, camo(tint=0.86)))
    # joint bands
    for z in (-1.95, -0.25, 1.50, 2.95):
        for side in (1, -1):
            band(s_of(z, side))
    band(total / 2)
    for s in (0.03, total - 0.03):
        band(s)


def band(s, w=0.062):
    rings, mids = [], []
    for ds, r in ((-w / 2, 0.252), (-w / 2, 0.271), (w / 2, 0.271), (w / 2, 0.252)):
        ring, c = collar_ring(s + ds, r)
        rings.append(ring)
        mids.append(frame_at(s)[0])
    loft("COLLAR_TUBE", rings, camo(tint=0.7), centres=mids)


def collar_fittings():
    node = "COLLAR_FITTINGS"
    total = ARC[-1]
    asm("rub_strake")
    cuts = [0.06] + [s_of(z, side) for z in (-1.95, -0.25, 1.50, 2.95) for side in (1, -1)] + [total / 2, total - 0.06]
    cuts.sort()
    for a, b in zip(cuts, cuts[1:]):
        rows, mids = [], []
        for s in stations(a + 0.02, b - 0.02):
            rows.append([on_collar(s, -33, 0.250), on_collar(s, -33, 0.276), on_collar(s, -8, 0.276), on_collar(s, -8, 0.250)])
            mids.append(sum(rows[-1]) / 4)
        length = b - a - 0.04
        k = max(1, int(length / 0.42))
        slots = [R(-length / 2 + length * (i + 0.5) / k, -0.055, min(0.24, length / k * 0.66), 0.034, (9, 10, 8)) for i in range(k)]
        loft(node, rows, paint(RUBBER, "strake", slots, unique=True, noedge=True), centres=mids,
             caps=(RUBBERP, RUBBERP))
    asm("grab_line")
    for side in (1, -1):
        zs = [-3.3, -2.45, -1.55, -0.65, 0.25, 1.12, 1.98, 2.72, 3.42]
        eyes = [s_of(z, side) for z in zs]
        path = []
        for i, s in enumerate(eyes):
            path.append(on_collar(s, 36, 0.281))
            if i + 1 < len(eyes):
                path.append(on_collar((s + eyes[i + 1]) / 2, 27, 0.270))
        tube(node, path, 0.012, paint((120, 108, 76), "canvas"))
        for s in eyes:
            tube(node, [on_collar(s, 47, 0.252), on_collar(s, 40, 0.292), on_collar(s, 32, 0.292), on_collar(s, 25, 0.252)], 0.011, METALP)
    asm("cleats")
    for z, side in [(z, side) for z in (-2.7, -0.7, 0.62, 2.72) for side in (1, -1)]:
        s = s_of(z, side)
        c, d, out, up = frame_at(s)
        top = c + up * COLLAR_R
        yaw = math.degrees(math.atan2(d[0], d[2]))
        box(node, top + up * 0.002, (0.085, 0.032, 0.17), METALP, r=rot(yaw))
        for k in (-0.04, 0.04):
            box(node, top + up * 0.038 + d * k, (0.03, 0.05, 0.03), METALP, r=rot(yaw))
        tube(node, [top + up * 0.068 - d * 0.115, top + up * 0.068 + d * 0.115], 0.014, STEELP)
    asm("bow_pad")
    c = frame_at(total / 2)[0]
    box(node, (0, c[1] + COLLAR_R + 0.004, c[2]), (0.2, 0.024, 0.15), METALP)
    torus(node, (0, c[1] + COLLAR_R + 0.04, c[2]), (1, 0, 0), 0.032, 0.01, STEELP, n=10, m=4)


# ------------------------------------------------------------------ gunwale panels and rails

def gunwales():
    node = "FITTINGS_DECK"
    asm("gunwale_panels")
    zs = [0.95, 1.50, 2.06, 2.62]

    def inner(z):
        return collar_x(z) - COLLAR_R

    for s in (1, -1):
        for z0, z1 in zip(zs, zs[1:]):
            poly = [(s * (inner(z0) - 0.028), z0), (s * (inner(z0) + 0.014), z0), (s * (inner(z1) + 0.014), z1),
                    (s * (inner(z1) - 0.028), z1)]
            prism(node, plan(poly, 0.65), (0, 0.71, 0), camo(), faces={
                3: camo([edgebolts(0.04, 0.17), R(0, 0.1, 0.34, 0.012, DOLIVE)])})
        for z in zs:
            zc = min(max(z, 0.99), 2.58)
            box(node, (s * (inner(zc) - 0.036), 1.018, zc), (0.036, 0.742, 0.074), camo(tint=0.86),
                r=rot(math.degrees(math.atan2(s * (inner(zc + 0.1) - inner(zc - 0.1)), 0.2))), faces={
                    ("-x" if s > 0 else "+x"): camo([["bolts", [[0, 0.28], [0, 0.06], [0, -0.16]], 0.011]], tint=0.86)})
        tube(node, [(s * (inner(z) - 0.008), 1.372, z) for z in zs], 0.019, METALP)
    asm("aft_rails")
    for s in (1, -1):
        pts = []
        for z in (-2.96, -2.40, -1.86):
            x = s * (collar_x(z) - 0.105)
            tube(node, [(x, 1.05, z), (x, 1.325, z)], 0.017, METALP)
            box(node, (x, 1.072, z), (0.07, 0.022, 0.07), METALP)
            pts.append((x, 1.325, z))
        x = lambda z: s * (collar_x(z) - 0.105)
        tube(node, [(x(-2.975), 1.325, -2.975)] + pts + [(x(-1.845), 1.325, -1.845)], 0.019, METALP)


# ------------------------------------------------------------------ stern

def stern():
    node = "FITTINGS_STERN_ARMOR"
    asm("transom_armour")
    inside = camo([edgebolts(0.05, 0.2), R(-0.56, 0, 0.012, 0.42, DOLIVE), R(0.56, 0, 0.012, 0.42, DOLIVE)])
    outside = camo([edgebolts(0.05, 0.2), T(0, 0.1, 0.11, "SURC 07", PALE), R(-0.34, -0.12, 0.34, 0.012, DOLIVE),
                    R(0.34, -0.12, 0.34, 0.012, DOLIVE)])
    box(node, (0, 0.905, -3.678), (2.16, 0.535, 0.046), camo(), faces={"+z": inside, "-z": outside})
    tube(node, [(-1.07, 1.178, -3.678), (1.07, 1.178, -3.678)], 0.019, METALP)
    for s in (1, -1):
        K.extrude(node, [(-3.69, 0.645), (-3.05, 0.645), (-3.05, 1.10), (-3.21, 1.305), (-3.69, 1.305)],
                  *sorted((s * 1.052, s * 1.096)), camo([edgebolts(0.04, 0.16)]))
        tube(node, [(s * 1.074, 1.315, -3.69), (s * 1.074, 1.315, -3.215), (s * 1.074, 1.112, -3.045)], 0.019, METALP)
        for z in (-3.52, -3.2):
            box(node, (s * 1.035, 0.9, z), (0.04, 0.5, 0.05), camo(tint=0.86))
    asm("smoke_launchers")
    for s in (1, -1):
        box(node, (s * 0.73, 1.045, -3.715), (0.43, 0.17, 0.034), METALP, faces={"-z": paint(GUNMETAL, "metal", [corners(0.025, 0.01)])})
        for row, y in enumerate((1.005, 1.085)):
            for k in (-1, 0, 1):
                base = v3((s * (0.73 + k * 0.13), y, -3.72))
                d = norm((s * (0.09 + 0.17 * k), 0.50 + 0.12 * row, -0.84))
                cyl(node, base, base + d * 0.17, 0.034, camo(tint=0.8), n=8, cap1=paint(STEEL, "metal"))
                disc(node, base + d * 0.1712, d, 0.021, BORE, n=8)
    asm("stern_light")
    box(node, (-0.9, 1.212, -3.678), (0.075, 0.05, 0.05), METALP)
    cyl(node, (-0.9, 1.235, -3.678), (-0.9, 1.29, -3.678), 0.026, lens(LENS_W), n=8)


# ------------------------------------------------------------------ waterjets

def jets():
    node = "PROPULSION"
    for s in (1, -1):
        asm("jet_%s" % ("port" if s > 0 else "stbd"))
        x, y = s * 0.55, 0.315
        prism(node, [(x + dx, y + dy, -3.672) for dx, dy in ((-0.2, -0.13), (-0.15, -0.175), (0.15, -0.175), (0.2, -0.13),
                                                             (0.2, 0.14), (0.15, 0.185), (-0.15, 0.185), (-0.2, 0.14))],
              (0, 0, -0.04), METALP, faces={"b": paint(GUNMETAL, "metal", [["bolts", [[-0.165, -0.11], [0.165, -0.11],
                                                             [-0.165, 0.12], [0.165, 0.12], [0, -0.15], [0, 0.16]], 0.012]])})
        cyl(node, (x, y, -3.70), (x, y, -3.85), 0.148, paint(STEEL, "metal"), n=12, cap1=METALP)
        cyl(node, (x, y, -3.845), (x, y, -3.875), 0.158, METALP, n=12)
        cyl(node, (x, y, -3.87), (x, y, -3.95), 0.13, paint(STEEL, "metal"), n=12, r1=0.108, cap1=METALP)
        disc(node, (x, y, -3.9512), (0, 0, -1), 0.082, BORE, n=12)
        # reverse bucket, stowed up on its two side arms
        rows = []
        for k in range(7):
            t = math.radians(12 + 156 * k / 6)
            c, sn = math.cos(t), math.sin(t)
            rows.append([(x + c * 0.146, y + sn * 0.146, -3.925), (x + c * 0.166, y + sn * 0.166, -3.925),
                         (x + c * 0.155, y + sn * 0.155, -3.995), (x + c * 0.135, y + sn * 0.135, -3.995)])
        loft(node, rows, camo(tint=0.7), centres=[sum(v3(p) for p in r) / 4 for r in rows], caps=(METALP, METALP))
        for e in (1, -1):
            tube(node, [(x + e * 0.151, y + 0.036, -3.96), (x + e * 0.170, y + 0.01, -3.89), (x + e * 0.146, y, -3.80)], 0.014, METALP)
            cyl(node, (x + e * 0.13, y, -3.80), (x + e * 0.17, y, -3.80), 0.024, STEELP, n=6)
        tube(node, [(x, 0.54, -3.67), (x, 0.52, -3.82), (x, y + 0.158, -3.955)], 0.016, STEELP)
        box(node, (x, 0.54, -3.69), (0.07, 0.06, 0.035), METALP)


# ------------------------------------------------------------------ cabin

WALL_TOP = 1.50


def cabin_walls():
    asm("cabin_walls")
    number = [T(0.0, 0.06, 0.14, "07", PALE)]
    for s in (1, -1):
        outer_face = camo([edgebolts(0.05, 0.22), T(-s * 0.46, 0.17, 0.045, "NO PUSH", PALE)])
        side = [(s * 0.92, -1.67), (s * 0.97, -1.67), (s * 0.97, 0.53), (s * 0.92, 0.515)]
        prism("CABIN_SIDE_ARMOR", plan(side, 0.65), (0, WALL_TOP - 0.65, 0), camo(), faces={
            1: outer_face, 3: olive([R(0.0, 0.36, 2.0, 0.014, DOLIVE)]), "b": camo(tint=0.9)})
        # stiffeners and the top rail
        for z in (-1.10, -0.40, 0.18):
            box("CABIN_SIDE_ARMOR", (s * 0.977, 1.055, z), (0.02, 0.80, 0.058), camo(tint=0.85))
        box("CABIN_SIDE_ARMOR", (s * 0.976, 1.478, -0.57), (0.028, 0.05, 2.2), camo(tint=0.78))
        box("CABIN_SIDE_ARMOR", (s * 0.976, 0.70, -0.57), (0.022, 0.044, 2.2), camo(tint=0.78))
        quarter = [(s * 0.92, 0.515), (s * 0.97, 0.53), (s * 0.742, 0.872), (s * 0.712, 0.818)]
        prism("CABIN_QUARTER_ARMOR", plan(quarter, 0.65), (0, WALL_TOP - 0.65, 0), camo(), faces={
            1: camo(number + [edgebolts(0.04, 0.2)]), 3: olive(), 0: camo(), 2: camo()})
        tube("CABIN_QUARTER_ARMOR", [(s * 0.97, 1.478, 0.53), (s * 0.742, 1.478, 0.872)], 0.017, METALP)
    front = [(-0.712, 0.818), (0.712, 0.818), (0.742, 0.872), (-0.742, 0.872)]
    prism("CABIN_FRONT_ARMOR", plan(front, 0.65), (0, WALL_TOP - 0.65, 0), camo(), faces={
        2: camo([edgebolts(0.05, 0.2)] + [R(u, -0.05, 0.46, 0.31, (30, 34, 24), hollow=True) for u in (-0.30, 0.30)]
                + [T(-0.30, 0.01, 0.042, "TOOLS", PALE), T(0.30, 0.01, 0.042, "ELEC LOCKER", PALE)]),
        0: olive([R(0, 0.2, 1.2, 0.014, DOLIVE)])})
    tube("CABIN_FRONT_ARMOR", [(-0.742, 1.478, 0.874), (0.742, 1.478, 0.874)], 0.017, METALP)
    for x in (0.42, 0.18, -0.18, -0.42):
        box("CABIN_FRONT_ARMOR", (x, 0.955, 0.882), (0.028, 0.055, 0.022), METALP)


def cowl():
    node = "HELM_CONSOLE"
    asm("cowl")
    top = camo(tint=0.9)
    y0, y1 = WALL_TOP, 1.578
    for s in (1, -1):
        a, b, e, f = (s * 0.922, y0, 0.115), (s * 0.55, y1, 0.115), (s * 0.922, y0, 0.516), (s * 0.713, y0, 0.82)
        i, j = (s * 0.55, y1, 0.45), (s * 0.42, y1, 0.66)
        face(node, [a, e, i, b], camo([corners(0.04, 0.01)], tint=0.9), toward=(s * 0.8, 9, 0.3))
        face(node, [e, f, j], top, toward=(0, 9, 0.6))
        face(node, [e, j, i], top, toward=(0, 9, 0.6))
        face(node, [a, b, (s * 0.55, 1.462, 0.115), (s * 0.922, 1.462, 0.115)], olive(), toward=(s * 0.7, 1.5, -9))
    face(node, [(0.55, y1, 0.115), (0.55, y1, 0.45), (0.42, y1, 0.66), (-0.42, y1, 0.66), (-0.55, y1, 0.45), (-0.55, y1, 0.115)],
         camo([edgebolts(0.05, 0.2)], tint=0.9), toward=(0, 9, 0.35))
    face(node, [(0.713, y0, 0.82), (-0.713, y0, 0.82), (-0.42, y1, 0.66), (0.42, y1, 0.66)], top, toward=(0, 9, 1.5))
    face(node, [(0.55, y1, 0.115), (-0.55, y1, 0.115), (-0.55, 1.462, 0.115), (0.55, 1.462, 0.115)], olive(), toward=(0, 1.5, -9))
    face(node, [(0.922, 1.462, 0.115), (0.922, 1.462, 0.516), (0.713, 1.462, 0.82), (-0.713, 1.462, 0.82), (-0.922, 1.462, 0.516),
                (-0.922, 1.462, 0.115)], paint(DOLIVE, "paint"), toward=(0, -9, 0.4))
    asm("compass")
    cyl(node, (0.12, 1.57, 0.40), (0.12, 1.625, 0.40), 0.062, METALP, n=10)
    cyl(node, (0.12, 1.625, 0.40), (0.12, 1.652, 0.40), 0.043, lens((92, 128, 118)), n=10, r1=0.024)
    asm("cowl_rail")
    pts = [(0.80, 1.655, 0.47), (0.58, 1.655, 0.725), (-0.58, 1.655, 0.725), (-0.80, 1.655, 0.47)]
    tube(node, [(0.80, 1.52, 0.47)] + pts + [(-0.80, 1.52, 0.47)], 0.017, METALP)
    for x in (0.2, -0.2):
        tube(node, [(x, 1.538, 0.725), (x, 1.655, 0.725)], 0.013, METALP)


# the instrument panel's face, leaning away from the crew
PANEL_PITCH = math.degrees(math.atan2(0.030, 0.30))


def panel_z(y):
    return 0.070 + (y - 1.20) * 0.10


def on_panel(x, y, proud):
    n = norm((0, 0.0995, -0.995))
    return v3((x, y, panel_z(y))) + n * proud


def screen(node, x, y, w, h, decals, name):
    tilt = rot(0, PANEL_PITCH, 0)
    box(node, on_panel(x, y, 0.014), (w + 0.045, h + 0.045, 0.034), paint(RUBBER, "rubber"), r=tilt, faces={
        "-z": paint((40, 42, 36), "paint", [["bolts", [[-w / 2 - 0.011, -h / 2 - 0.011], [w / 2 + 0.011, -h / 2 - 0.011],
                                                      [-w / 2 - 0.011, h / 2 + 0.011], [w / 2 + 0.011, h / 2 + 0.011]], 0.006]])})
    r_, u_ = v3((-1, 0, 0)), tilt @ v3((0, 1, 0))
    c = on_panel(x, y, 0.0322)
    face(node, [c - r_ * w / 2 - u_ * h / 2, c + r_ * w / 2 - u_ * h / 2, c + r_ * w / 2 + u_ * h / 2, c - r_ * w / 2 + u_ * h / 2],
         paint(SCREEN, "screen", decals, unique=True, noedge=True, density=1.6), toward=c + v3((0, 0.1, -1)))


def helm_console():
    node = "HELM_CONSOLE"
    asm("instrument_panel")
    lo, hi = 1.20, 1.50
    # the face looks aft: its u runs to starboard (u = -x)
    board = olive([R(0, 0.128, 1.82, 0.006, DOLIVE),
                   dial(-0.50, 0.055, 0.036, 0.7), dial(-0.60, 0.055, 0.036, 0.35), dial(-0.70, 0.055, 0.036, 0.55),
                   dial(-0.50, -0.045, 0.028, 0.2), dial(-0.60, -0.045, 0.028, 0.45), dial(-0.70, -0.045, 0.028, 0.8),
                   R(-0.835, 0.0, 0.12, 0.19, (34, 36, 31), o=True), knob(-0.835, 0.05, 0.016), knob(-0.835, -0.005, 0.016),
                   T(-0.835, -0.065, 0.032, "VHF", PALE),
                   R(0.835, 0.0, 0.12, 0.2, (34, 36, 31), o=True), switch(0.81, 0.055), switch(0.86, 0.055),
                   switch(0.81, 0.0), switch(0.86, 0.0), lamp(0.81, -0.06, (240, 170, 40)), lamp(0.86, -0.06, (90, 220, 110)),
                   lamp(-0.24, 0.065, (90, 220, 110)), lamp(-0.29, 0.065, (240, 170, 40)), lamp(-0.34, 0.065, (225, 70, 50)),
                   T(-0.60, -0.108, 0.03, "ENGINES", PALE)])
    board["density"] = 1.6
    pts = lambda x: [(x, lo, panel_z(lo)), (x, hi, panel_z(hi)), (x, hi, 0.19), (x, lo, 0.19)]
    prism(node, pts(0.922), (-1.844, 0, 0), olive(), faces={0: board, 3: DOLIVEP})
    asm("displays")
    screen(node, -0.25, 1.355, 0.27, 0.185, [["navmap"]], "nav")
    screen(node, -0.60, 1.355, 0.27, 0.185, [["radar"]], "radar")
    asm("steering")
    hub = v3((0.30, 1.375, -0.055))
    n = norm((0, 0.48, -0.877))
    e1, e2 = v3((1, 0, 0)), norm(np.cross(n, (1, 0, 0)))
    wheel = [hub + (e1 * math.cos(2 * math.pi * k / 14) + e2 * math.sin(2 * math.pi * k / 14)) * 0.17 for k in range(14)]
    tube(node, wheel, 0.016, RUBBERP, closed=True)
    for k in range(3):
        t = math.radians(90 + 120 * k)
        tube(node, [hub, hub + (e1 * math.cos(t) + e2 * math.sin(t)) * 0.166], 0.011, STEELP)
    cyl(node, hub - n * 0.02, hub + n * 0.022, 0.034, METALP, n=8)
    tube(node, [hub - n * 0.012, (0.30, 1.30, 0.095)], 0.022, METALP)
    cyl(node, (0.30, 1.30, 0.055), (0.30, 1.30, 0.092), 0.05, METALP, n=8)
    asm("throttle")
    box(node, (0.005, 1.262, 0.037), (0.125, 0.085, 0.09), METALP, faces={"+y": paint(GUNMETAL, "metal", [R(-0.03, 0, 0.012, 0.07, (10, 10, 9)), R(0.03, 0, 0.012, 0.07, (10, 10, 9))])})
    for dx, a in ((-0.03, 0.0), (0.03, 0.02)):
        top = v3((0.005 + dx, 1.405 + a * 0.5, -0.005 - a))
        tube(node, [(0.005 + dx, 1.295, 0.037), top], 0.011, STEELP)
        cyl(node, top - v3((0.021, 0, 0)), top + v3((0.021, 0, 0)), 0.022, REDP, n=8)
    asm("footrest")
    K.extrude(node, [(0.04, 0.65), (0.25, 0.65), (0.25, 0.745)], -0.84, 0.84, paint(GUNMETAL, "tread", unique=True, tint=0.74))
    asm("underdash")
    plate = olive([switch(-0.145, 0.0), switch(-0.09, 0.0), T(0.065, 0.0, 0.028, "BILGE PUMP", PALE)])
    plate["density"] = 1.6
    box(node, (-0.52, 1.14, 0.12), (0.42, 0.13, 0.1), DOLIVEP, faces={"-z": plate})
    for x in (-0.68, -0.36):
        tube(node, [(x, 1.19, 0.12), (x, 1.215, 0.12)], 0.012, METALP)


# ------------------------------------------------------------------ seats

# thigh underside of a seated rider whose seat socket stands at SEAT_EYE (from the game's rig)
SEAT_EYE = 2.00
CUSHION_TOP = SEAT_EYE - 1.35 + 0.275
SEATS = {"helm": (0.30, -0.60), "crew_1": (-0.42, -0.60), "crew_2": (0.0, -1.68)}


def pedestal_seat(x, z):
    node = "HELM_SEATS"
    top = CUSHION_TOP
    cyl(node, (x, 0.65, z - 0.02), (x, 0.68, z - 0.02), 0.13, METALP, n=10)
    cyl(node, (x, 0.675, z - 0.02), (x, 0.79, z - 0.02), 0.052, METALP, n=8)
    cyl(node, (x, 0.76, z - 0.02), (x, top - 0.085, z - 0.02), 0.036, STEELP, n=8)
    box(node, (x, top - 0.068, z), (0.40, 0.04, 0.38), METALP)
    box(node, (x, top - 0.024, z + 0.01), (0.40, 0.052, 0.40), VINYLP, ch=0.022,
        faces={"+y": paint(VINYL, "vinyl", [["ribs", 6]])})
    for s in (1, -1):
        tube(node, [(x + s * 0.165, top - 0.07, z - 0.17), (x + s * 0.165, top - 0.05, z - 0.222), (x + s * 0.165, top + 0.30, z - 0.222)], 0.017, METALP)
    box(node, (x, top + 0.345, z - 0.196), (0.40, 0.50, 0.062), VINYLP, ch=0.024,
        faces={"+z": paint(VINYL, "vinyl", [["ribs", 7]]), "-z": paint(OLIVE, "canvas", [corners(0.035, 0.009)])})


def seats():
    asm("helm_seat")
    pedestal_seat(*SEATS["helm"])
    asm("crew_seat")
    pedestal_seat(*SEATS["crew_1"])
    asm("bench")
    node = "HELM_SEATS"
    x, z = SEATS["crew_2"]
    top = CUSHION_TOP
    box(node, (0, (0.65 + top - 0.06) / 2, -1.74), (0.74, top - 0.71, 0.40), camo(), faces={
        "+z": camo([["vents", 0, -0.02, 0.46, 0.09, 9], corners(0.025, 0.009)]), "-z": camo([corners(0.03, 0.01)])})
    box(node, (0, top - 0.033, -1.665), (0.74, 0.066, 0.54), VINYLP, ch=0.022,
        faces={"+y": paint(VINYL, "vinyl", [["ribs", 7]])})
    for s in (1, -1):
        tube(node, [(s * 0.26, top - 0.04, -1.91), (s * 0.26, top + 0.02, -1.925), (s * 0.26, top + 0.28, -1.918)], 0.018, METALP)
    box(node, (0, top + 0.33, -1.887), (0.62, 0.34, 0.06), VINYLP, ch=0.024,
        faces={"+z": paint(VINYL, "vinyl", [["ribs", 6]]), "-z": paint(OLIVE, "canvas", [corners(0.035, 0.009)])})


# ------------------------------------------------------------------ cabin fittings

def cabin_fittings():
    node = "CABIN_FITTINGS"
    asm("extinguisher")
    cyl(node, (-0.862, 0.98, -1.40), (-0.862, 1.30, -1.40), 0.052, REDP, n=10, cap1=REDP)
    cyl(node, (-0.862, 1.30, -1.40), (-0.862, 1.345, -1.40), 0.017, METALP, n=6)
    box(node, (-0.862, 1.355, -1.375), (0.026, 0.022, 0.07), METALP)
    for y in (1.04, 1.22):
        box(node, (-0.888, y, -1.40), (0.07, 0.028, 0.125), METALP)
    asm("radio_rack")
    box(node, (0.835, 1.12, -1.34), (0.172, 0.30, 0.36), olive(), faces={
        "-x": olive([R(0, 0.07, 0.28, 0.07, (20, 30, 22), o=True), T(0, 0.07, 0.03, "AN/PRC-117", (120, 220, 120)),
                     knob(-0.1, -0.03, 0.02), knob(-0.045, -0.03, 0.02), ["keys", 0.075, -0.045, 0.12, 0.07, 3, 4],
                     T(0, -0.106, 0.024, "COMSEC", PALE)])})
    tube(node, [(0.76, 0.975, -1.21), (0.725, 0.925, -1.23), (0.735, 0.898, -1.34), (0.76, 0.972, -1.45)], 0.008, RUBBERP)
    box(node, (0.882, 0.955, -1.34), (0.08, 0.03, 0.36), METALP)
    asm("medic_bag")
    box(node, (-0.862, 1.10, -1.10), (0.12, 0.25, 0.27), paint(TANC, "canvas"), ch=0.03, faces={
        "+x": paint(TANC, "canvas", [R(0, 0, 0.1, 0.036, RED), R(0, 0, 0.036, 0.1, RED)])})
    box(node, (-0.897, 1.235, -1.10), (0.05, 0.03, 0.2), METALP)
    asm("rear_grips")
    for s in (1, -1):
        for y in (0.95, 1.40):
            tube(node, [(s * 0.945, y, -1.665), (s * 0.945, y, -1.722)], 0.014, METALP)
        tube(node, [(s * 0.945, 0.938, -1.722), (s * 0.945, 1.412, -1.722)], 0.018, METALP)
    asm("life_ring")
    torus(node, (-1.012, 1.075, -0.75), (1, 0, 0), 0.19, 0.043, paint((190, 108, 52), "ring", unique=True), n=16, m=6)
    for dy in (0.19, -0.19):
        box(node, (-1.012, 1.075 + dy, -0.75), (0.105, 0.035, 0.07), METALP)
    asm("nav_lights")
    for s, c in ((1, RED), (-1, LENS_G)):
        yaw = -math.degrees(math.atan2(0.557, 0.83)) * s
        at = v3((s * 0.846, WALL_TOP + 0.033, 0.676))
        box(node, at, (0.082, 0.07, 0.11), METALP, r=rot(yaw))
        out = rot(yaw) @ v3((s, 0, 0))
        box(node, at + out * 0.046, (0.018, 0.048, 0.078), lens(c), r=rot(yaw))


def frames_and_mast():
    node = "CABIN_FITTINGS"
    asm("windscreen_frame")
    for s in (1, -1):
        tube(node, [(s * 0.905, WALL_TOP - 0.02, 0.52), (s * 0.90, 2.395, 0.40)], 0.027, METALP)
        box(node, (s * 0.912, WALL_TOP + 0.008, 0.52), (0.085, 0.024, 0.1), METALP)
        tube(node, [(s * 0.904, 1.96, 0.459), (s * 0.938, WALL_TOP - 0.02, 0.0)], 0.018, METALP)
        box(node, (s * 0.938, WALL_TOP + 0.008, 0.0), (0.06, 0.022, 0.09), METALP)
    asm("searchlight")
    tube(node, [(0, canopy_y(0.40, 0.0) - 0.031, 0.40), (0, 2.408, 0.505), (0, 2.425, 0.525), (0, LAMP[1] - 0.075, LAMP[2] - 0.06)], 0.021, METALP)
    box(node, (0, LAMP[1] - 0.085, LAMP[2] - 0.075), (0.075, 0.045, 0.085), METALP)
    cyl(node, (0, LAMP[1], LAMP[2] - 0.115), (0, LAMP[1], LAMP[2] - 0.004), 0.07, camo(tint=0.75), n=12, r1=0.087, cap0=METALP, cap1=METALP)
    disc(node, (0, LAMP[1], LAMP[2] - 0.0025), (0, 0, 1), 0.066, lens(LENS_W), n=12)
    asm("arch")
    for s in (1, -1):
        K.extrude(node, [(-1.676, 1.49), (-1.12, 1.49), (-1.38, 2.44), (-1.665, 2.44)], *sorted((s * 0.874, s * 0.968)),
                  camo([R(0.03, 0.12, 0.2, 0.012, DOLIVE), R(0.0, -0.18, 0.3, 0.012, DOLIVE), edgebolts(0.035, 0.16)]))
        tube(node, [(s * 0.92, 1.66, -1.66), (s * 0.92, 1.66, -1.725), (s * 0.92, 2.28, -1.725), (s * 0.92, 2.28, -1.655)], 0.017, METALP)
        # forward leg of the arch
        tube(node, [(s * 0.92, WALL_TOP - 0.02, -0.80), (s * 0.915, 2.40, -1.40)], 0.024, METALP)
        box(node, (s * 0.925, WALL_TOP + 0.008, -0.80), (0.075, 0.022, 0.1), METALP)
    box(node, (0, 2.438, -1.52), (1.94, 0.085, 0.28), camo(tint=0.9), faces={
        "-z": camo([T(0, 0, 0.045, "US NAVY  07", PALE)], tint=0.9)})
    asm("radar_dome")
    cyl(node, (0, 2.475, -1.52), (0, 2.58, -1.52), 0.068, METALP, n=10)
    cyl(node, (0, 2.565, -1.52), (0, 2.585, -1.52), 0.12, METALP, n=12)
    cyl(node, (0, 2.58, -1.52), (0, 2.655, -1.52), 0.225, paint((118, 124, 98), "paint"), n=16, cap0=DOLIVEP)
    cyl(node, (0, 2.655, -1.52), (0, 2.715, -1.52), 0.225, paint((118, 124, 98), "paint"), n=16, r1=0.15, cap0=False)
    asm("antennas")
    for s in (1, -1):
        x = s * 0.74
        box(node, (x, 2.51, -1.54), (0.105, 0.062, 0.105), METALP)
        cyl(node, (x, 2.535, -1.54), (x, 2.66, -1.546), 0.031, camo(tint=0.8), n=8)
        cyl(node, (x, 2.655, -1.546), (x, 2.69, -1.548), 0.039, METALP, n=8)
        tube(node, [(x, 2.68, -1.547), (x, 3.45, -1.59), (x, 4.20, -1.68)], 0.0115, RUBBERP)
        cyl(node, (x, 4.19, -1.679), (x, 4.235, -1.684), 0.018, STEELP, n=6)
    asm("hailer")
    for x in (0.43, 0.60):
        box(node, (x, 2.385, -1.39), (0.05, 0.05, 0.05), METALP)
        cyl(node, (x, 2.352, -1.40), (x, 2.352, -1.27), 0.026, camo(tint=0.85), n=10, r1=0.064, cap1=METALP)
        disc(node, (x, 2.352, -1.2685), (0, 0, 1), 0.042, BORE, n=10)
    asm("mast_lights")
    for x, c in ((-0.44, LENS_W), (0.36, (225, 140, 40))):
        cyl(node, (x, 2.475, -1.56), (x, 2.51, -1.56), 0.036, METALP, n=8)
        cyl(node, (x, 2.505, -1.56), (x, 2.57, -1.56), 0.027, lens(c), n=8)


# ------------------------------------------------------------------ canopy

# the searchlight's lens: the model's light socket goes here
LAMP = (0.0, 2.60, 0.585)
CANOPY_X = 0.985
CANOPY_Z = [0.47, 0.40, -0.05, -0.50, -0.95, -1.40]


def canopy_y(z, x):
    """Underside of the fabric."""
    base = float(np.interp(z, [-1.40, -0.50, 0.40, 0.47], [2.452, 2.43, 2.41, 2.39]))
    crown = float(np.interp(z, [-1.40, -0.50, 0.40, 0.47], [0.035, 0.085, 0.07, 0.065]))
    return base + crown * (1 - (x / CANOPY_X) ** 2)


def canopy():
    asm("canopy")
    xs = [CANOPY_X, 0.74, 0.40, 0.0, -0.40, -0.74, -CANOPY_X]
    cloth = camo(s="canvas_camo", tint=1.12)
    t = 0.017
    under = [[(x, canopy_y(z, x), z) for x in xs] for z in CANOPY_Z]
    over = [[(x, y + t, z) for x, y, z in row] for row in under]
    strip("CANOPY_FABRIC", over, dict(cloth, noedge=True), (0, 1, 0))
    strip("CANOPY_FABRIC", under, dict(cloth, tint=0.7, noedge=True), (0, -1, 0))
    for row_u, row_o, d in ((under[0], over[0], (0, 0, 1)), (under[-1], over[-1], (0, 0, -1))):
        strip("CANOPY_FABRIC", [row_u, row_o], dict(cloth, tint=0.8), d)
    # valance down both sides, closed
    for k, s in ((0, 1), (-1, -1)):
        low = [(s * (CANOPY_X + 0.004), canopy_y(z, CANOPY_X) - 0.07, z) for z in CANOPY_Z]
        hem = [(s * (CANOPY_X - 0.014), canopy_y(z, CANOPY_X) - 0.07, z) for z in CANOPY_Z]
        top_o = [row[k] for row in over]
        top_i = [row[k] for row in under]
        strip("CANOPY_FABRIC", [top_o, low], dict(cloth, tint=0.84), (s, 0.1, 0))
        strip("CANOPY_FABRIC", [low, hem], dict(cloth, tint=0.7), (0, -1, 0))
        strip("CANOPY_FABRIC", [hem, top_i], dict(cloth, tint=0.62), (-s, 0, 0))
        for z, d in ((CANOPY_Z[0], 1), (CANOPY_Z[-1], -1)):
            i = 0 if d > 0 else -1
            face("CANOPY_FABRIC", [top_o[i], low[i], hem[i], top_i[i]], dict(cloth, tint=0.7), toward=(s, 2.3, z + d * 9))
    asm("canopy_frame")
    node = "CANOPY_FRAME"
    for s in (1, -1):
        tube(node, [(s * 0.90, canopy_y(z, 0.90) - 0.015, z) for z in CANOPY_Z[1:]], 0.021, METALP)
    for z in (0.40, -0.50, -1.40):
        tube(node, [(x, canopy_y(z, x) - 0.016, z) for x in (0.90, 0.60, 0.30, 0.0, -0.30, -0.60, -0.90)], 0.019, METALP)


# ------------------------------------------------------------------ gun mounts

PIVOT_Y = 1.52
# name: (pivot x, pivot z, facing) and the shield plates' reach either side in the gun's own frame
MOUNTS = {"BOW_PORT": (0.57, 3.23, 1, (-0.45, -0.185, 0.14, 0.43)),
          "BOW_STARBOARD": (-0.57, 3.23, 1, (-0.45, -0.185, 0.14, 0.43)),
          "STERN": (0.0, -3.10, -1, (-0.45, -0.135, 0.235, 0.52))}
# how far ahead of the pivot each shield stands: the M2's ammunition can swings forward as the gun elevates
SHIELD_Z = {"BOW_PORT": 0.262, "BOW_STARBOARD": 0.262, "STERN": 0.222}


def mount(name):
    px, pz, face_, (l0, l1, r0, r1) = MOUNTS[name]
    y = deck_y(pz)
    base, top = "MOUNT_%s_BASE" % name, "MOUNT_%s" % name

    def g(x, h, z):
        """Gun frame (x, height, z out along the bore) -> boat."""
        return v3((px + face_ * x, h, pz + face_ * z))

    asm("mount_base_" + name)
    cyl(base, (px, y - 0.006, pz), (px, y + 0.022, pz), 0.155, METALP, n=14,
        cap1=paint(GUNMETAL, "metal", [["bolts", [[0.12 * math.cos(k * math.pi / 3), 0.12 * math.sin(k * math.pi / 3)] for k in range(6)], 0.014]]))
    cyl(base, (px, y + 0.018, pz), (px, 0.815, pz), 0.072, camo(tint=0.85), n=10, cap1=METALP)
    for k in range(4):
        t = math.pi / 4 + k * math.pi / 2
        d = v3((math.cos(t), 0, math.sin(t)))
        prism(base, [v3((px, y + 0.018, pz)) + d * 0.065, v3((px, y + 0.018, pz)) + d * 0.135, v3((px, y + 0.10, pz)) + d * 0.065],
              np.cross(d, (0, 1, 0)) * 0.016, METALP)
    asm("pintle_" + name)
    cyl(top, (px, 0.80, pz), (px, 1.405, pz), 0.044, METALP, n=10)
    cyl(top, (px, 1.19, pz), (px, 1.275, pz), 0.062, camo(tint=0.8), n=10)
    cyl(top, (px, 1.395, pz), (px, 1.452, pz), 0.058, METALP, n=10)
    box(top, (px, 1.462, pz), (0.118, 0.032, 0.12), STEELP)
    cyl(top, g(-0.085, 1.447, 0), g(0.085, 1.447, 0), 0.017, STEELP, n=6)
    asm("shield_" + name)
    d = SHIELD_Z[name]
    tube(top, [g(0, 1.232, 0.04), g(0, 1.232, d + 0.004)], 0.023, METALP)
    tube(top, [g(l0 + 0.03, 1.232, d - 0.01), g(r1 - 0.03, 1.232, d - 0.01)], 0.019, METALP)
    for x in (l0 + 0.14, r1 - 0.14):
        tube(top, [g(x, 1.232, d - 0.01), g(0, 1.07, 0.025)], 0.014, METALP)
    front = camo([edgebolts(0.032, 0.14)])
    for x0, x1, s in ((r0, r1, 1), (l0, l1, -1)):
        outer, inner = (x1, x0) if s > 0 else (x0, x1)
        poly = [g(inner, 1.205, d), g(outer, 1.205, d), g(outer, 1.665, d), g(outer - s * 0.085, 1.755, d),
                g(inner, 1.755, d)]
        prism(top, poly, g(0, 0, 0.026) - g(0, 0, 0), camo(tint=0.9), faces={"a": front, "b": front})
    prism(top, [g(l1, 1.205, d), g(r0, 1.205, d), g(r0, 1.30, d), g(l1, 1.30, d)],
          g(0, 0, 0.026) - g(0, 0, 0), camo(tint=0.9))


# ------------------------------------------------------------------ main

NODES_STATIC = ["HULL", "DECK", "COLLAR_TUBE", "COLLAR_FITTINGS", "CABIN_FRONT_ARMOR", "CABIN_QUARTER_ARMOR",
                "CABIN_SIDE_ARMOR", "CABIN_FITTINGS", "CANOPY_FABRIC", "CANOPY_FRAME", "HELM_CONSOLE", "HELM_SEATS",
                "FITTINGS_DECK", "FITTINGS_STERN_ARMOR", "PROPULSION"] + ["MOUNT_%s_BASE" % n for n in MOUNTS]


def build():
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    K.FRAME_OF.update({n: 0 for n in NODES_STATIC})
    K.FRAME_OF.update({"MOUNT_%s" % n: i + 1 for i, n in enumerate(MOUNTS)})
    hull()
    collar()
    deck()
    collar_fittings()
    gunwales()
    deck_fittings()
    stern()
    jets()
    cabin_walls()
    cowl()
    helm_console()
    seats()
    cabin_fittings()
    canopy()
    frames_and_mast()
    for name in MOUNTS:
        mount(name)


def source_model(work):
    os.makedirs(work, exist_ok=True)
    path = os.path.join(work, "source.glb")
    data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/models/ships/riverine/riverine.glb"],
                          check=True, capture_output=True).stdout
    with open(path, "wb") as f:
        f.write(data)
    return path


def main(work):
    source_model(work)
    K.SIZE = SIZE
    build()
    full = K.extents()
    K.cull_buried()
    scale, placed, bounds, alias, polys_of = K.layout(full)
    NODES, ISLANDS = K.NODES, K.ISLANDS
    print("texels per metre %.0f, %d texture patches for %d faces" % (scale, len(placed), sum(map(len, NODES.values()))))
    arrays = {}
    shared = set(alias.values())
    islands = {i: {"rect": list(placed[i][:4]), "scale": placed[i][4], "turned": placed[i][5], "bounds": list(bounds[i]),
                   "paint": ISLANDS[i]["paint"], "shared": i in shared,
                   "polys": [[[round(a, 2) for a in K.to_pixels(i, q, placed, bounds)] for q in poly] for poly in polys_of[i]]}
               for i in placed}
    counts = {}
    for name, polys in NODES.items():
        pos, nrm, uv, idx, unbaked, comp = [], [], [], [], [], []
        for p in polys:
            r = alias.get(p["i"], p["i"])
            px = [K.to_pixels(r, K.remap(p["i"], q, alias, bounds), placed, bounds) for q in p["uv"]]
            st = [(a / K.SIZE, b / K.SIZE) for a, b in px]
            base = len(pos)
            pos += list(p["p"])
            nrm += list(p["n"])
            uv += list(st)
            for k in range(1, len(p["p"]) - 1):
                tri = (p["p"][0], p["p"][k], p["p"][k + 1])
                if np.linalg.norm(np.cross(tri[1] - tri[0], tri[2] - tri[0])) > 2e-8:
                    if not p["bake"] or r in shared:
                        unbaked.append(len(idx) // 3)
                    comp.append(p["c"])
                    idx += [base, base + k, base + k + 1]
        arrays[name + "|p"] = np.array(pos, np.float64)
        arrays[name + "|n"] = np.array(nrm, np.float64)
        arrays[name + "|t"] = np.array(uv, np.float64)
        arrays[name + "|i"] = np.array(idx, np.uint32)
        arrays[name + "|u"] = np.array(unbaked, np.uint32)
        arrays[name + "|c"] = np.array(comp, np.uint32)
        counts[name] = len(idx) // 3
    for name, count in sorted(counts.items()):
        print("   %-24s %5d" % (name, count))
    print("triangles total", sum(counts.values()))
    with open(os.path.join(work, "parts.json"), "w") as f:
        json.dump(K.PARTS, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": list(islands.values())}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays, distance=0.35)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "riverine"))

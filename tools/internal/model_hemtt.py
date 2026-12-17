"""Oshkosh M983 HEMTT tractor: every drawn mesh rebuilt around the old rig, one sheet + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/model_hemtt.py" -- <work dir>
    python tools/internal/model_hemtt_paint.py <work dir>

Source = the model of commit SOURCE (wheel nodes, sockets, colliders, hit boxes), so a rerun does not stack on its own
output. Frame: pack (x port, y up, z forward); the driver sits to port. Geometry kit, sheet packing and AO bake come
from interior_m1a2.py. Writes <work>/mesh.npz, layout.json, parts.json, meta.json, ao.png.

Proportions are the real truck's, scaled from photographs on the rig's wheel stations (1.54 m tandem, 1.30 m tyres).
The cab is two closed single-sided skins: the painted one is seen from outside only, the lining from inside only. So the
corner posts are as wide as the real ones outside and a few centimetres inside, where the driver has to see past them.
"""
import json
import math
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
from interior_m1a2 import (R, T, asm, box, corners, cyl, edgebolts, emit, face, island, knob, lamp, norm, paint, rot,  # noqa: E402
                           tube, v3)

ROOT = K.ROOT
PACK = K.PACK
SOURCE = "46e05ddf"
MODEL = "models/ground/m983/m983.glb"
SIZE = 2032                 # clean, damaged and wrecked stack two high in GemRender's 4096 atlas, each with 12 px of its own on top

# ------------------------------------------------------------------ colours

CARC = (88, 98, 66)         # green 383
CARCD = (66, 74, 51)
FRAME = (50, 53, 44)
BLACK = (30, 31, 29)
RUBBER = (33, 33, 31)
STEEL = (116, 118, 108)
ALU = (158, 160, 150)
RED = (170, 40, 28)
AMBER = (232, 140, 30)
YELLOW = (222, 184, 40)
BLUE = (38, 84, 178)
LENS = (214, 220, 208)
INK = (20, 22, 18)
PALE = (206, 208, 190)
INT = (100, 110, 78)        # cab paint seen from inside
QUILT = (43, 44, 42)
PANEL = (40, 41, 40)
VINYL = (50, 53, 46)


def camo(d=None, tint=1.0, **kw):
    """Outer sheet metal: three-colour woodland, the pattern running on from panel to panel."""
    return paint(CARC, "camo", d, unique=True, tint=tint, **kw)


def carc(d=None, c=CARC, tint=1.0, **kw):
    return paint(c, "carc", d, unique=True, tint=tint, **kw)


CAMOP = paint(CARC, "camo", unique=True)
CARCP = paint(CARC, "carc")
CARCDP = paint(CARCD, "carc")
FRAMEP = paint(FRAME, "carc", tint=0.9)
BLACKP = paint(BLACK, "paint")
METALP = paint((64, 68, 60), "metal")
STEELP = paint(STEEL, "metal")
ALUP = paint(ALU, "metal")
RUBBERP = paint(RUBBER, "rubber")
REDP = paint(RED, "paint")
AMBERP = paint(AMBER, "glass", noedge=True)
INTP = paint(INT, "paint")
QUILTP = paint(QUILT, "vinyl")
PANELP = paint(PANEL, "paint")
VINYLP = paint(VINYL, "vinyl")
DARKP = paint((14, 15, 13), "flat")


def lens(c=LENS):
    return paint(c, "glass", noedge=True)


# ------------------------------------------------------------------ shapes

@K.primitive("prism")
def prism(node, poly, vec, spec, faces=None, skip=()):
    """Planar convex polygon swept along vec; faces: 'a', 'b', 'sides' or a side index."""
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


def across(node, zy, x0, x1, spec, faces=None, skip=()):
    """A (z, y) profile swept from x0 to x1."""
    prism(node, [(x0, y, z) for z, y in zy], (x1 - x0, 0, 0), spec, faces=faces, skip=skip)


@K.primitive("lathe")
def lathe(node, centre, profile, spec, n=24, out=1.0):
    """Surface of revolution about +x * out: profile [(x offset, radius)], smooth round, sharp along the profile."""
    centre = v3(centre)
    isl = island(dict(spec, seam=True, tube=True), (np.zeros(3), np.zeros(3)))
    length = [0.0]
    for (x0, r0), (x1, r1) in zip(profile, profile[1:]):
        length.append(length[-1] + math.hypot(x1 - x0, r1 - r0))
    rm = max(r for _, r in profile)
    for i, ((x0, r0), (x1, r1)) in enumerate(zip(profile, profile[1:])):
        slope = norm((r0 - r1, x1 - x0, 0.0))       # (along x, radial)
        for k in range(n):
            t0, t1 = 2 * math.pi * k / n, 2 * math.pi * (k + 1) / n
            pts, nrm, uv = [], [], []
            for x, r, t, s in ((x0, r0, t0, length[i]), (x0, r0, t1, length[i]), (x1, r1, t1, length[i + 1]),
                               (x1, r1, t0, length[i + 1])):
                radial = v3((0, math.cos(t), math.sin(t)))
                pts.append(centre + v3((x * out, 0, 0)) + radial * r)
                nrm.append(v3((slope[0] * out, 0, 0)) + radial * slope[1])
                uv.append((t * rm, s))
            if np.dot(np.cross(pts[1] - pts[0], pts[2] - pts[0]) + np.cross(pts[2] - pts[0], pts[3] - pts[0]),
                      sum(nrm)) < 0:
                pts, nrm, uv = pts[::-1], nrm[::-1], uv[::-1]
            emit(node, pts, uv, isl, nrm)


def round_(*a, **kw):
    """A cylinder with exactly the facets asked for, where the kit would thin them out by radius."""
    keep, K.sides = K.sides, lambda r, n: n
    try:
        cyl(*a, **kw)
    finally:
        K.sides = keep


def quad(node, a, b, c, d, spec, toward=None, away=None):
    face(node, [a, b, c, d], spec, toward=toward, away=away)


def opening(q, c):
    """A four-cornered hole with its corners cut back by c: eight points, two to a corner."""
    q = [v3(p) for p in q]
    out = []
    for i, p in enumerate(q):
        out += [p + norm(q[i - 1] - p) * c, p + norm(q[(i + 1) % 4] - p) * c]
    return out


def surround(node, outer, hole, spec, toward):
    """The sheet between a quad and the eight-cornered hole in it, one patch of paint."""
    outer = [v3(p) for p in outer]
    isl = None
    for i in range(4):
        isl = face(node, [outer[i], hole[2 * i], hole[2 * i + 1]], spec, toward=toward, isl=isl)
        isl = face(node, [outer[i], hole[2 * i + 1], hole[(2 * i + 2) % 8], outer[(i + 1) % 4]], spec, toward=toward, isl=isl)


def gasket(node, hole, width, lift, spec=RUBBERP):
    """A flat rubber strip round a hole, `lift` proud of the sheet, its inner edge on the hole's.

    No edge of its own: seen from inside the cab, where the sheet is not drawn, one would hang in the glass as a stray line."""
    mid = sum(hole) / len(hole)
    lift = v3(lift)
    wide = []
    for i, p in enumerate(hole):
        a, b = hole[i - 1], hole[(i + 1) % 8]
        n = np.cross(hole[2] - hole[0], hole[4] - hole[0])
        n = n / np.linalg.norm(n)
        e0, e1 = norm(np.cross(p - a, n)), norm(np.cross(b - p, n))
        if np.dot(e0, p - mid) < 0:
            e0, e1 = -e0, -e1
        m = norm(e0 + e1)
        wide.append(p + m * width / max(np.dot(m, e0), 0.4))
    isl = None
    for i in range(8):
        j = (i + 1) % 8
        isl = face(node, [hole[i] + lift, wide[i] + lift, wide[j] + lift, hole[j] + lift], spec, toward=mid + lift * 900, isl=isl)


def reveal(node, hole, depth, spec, edges=range(8)):
    """The cut edge of a hole, `depth` deep."""
    mid = sum(hole) / len(hole)
    for i in edges:
        j = (i + 1) % 8
        face(node, [hole[i], hole[j], hole[j] + v3(depth), hole[i] + v3(depth)], spec, toward=mid + v3(depth) / 2)


# ------------------------------------------------------------------ cab

SHELL, LINING = "CAB_SHELL", "CAB_LINING"
HW = 1.22                                           # half width up to the sill
BELT, SHOULDER, ROOF = 1.90, 2.51, 2.64
HW_SHOULDER, HW_ROOF = 1.128, 1.02
BACK, RECESS, HW_RECESS = 2.70, 3.05, 0.42          # two lobes run back past the engine on either side
NOSE = (4.54, 1.56)                                 # (z, y) of the crease between the slab and the chin
SILL = 0.90                                         # underside
CHIN = (4.04, SILL)
UNDER = (3.50, 3.98)                                # the flat of it, between the wheel arch and the chin
HW_CHIN = 1.05
BROW_Z = 4.13
DOOR_BACK = 3.28
DOOR_LOW = ((DOOR_BACK, 1.293), (3.528, 0.955), (3.941, 0.955), (4.28, 1.3545))      # the door's lower corners
WS_BASE, WS_SLOPE = 4.42, 0.532                     # windscreen: z at the sill, how fast it leans back

# lining: its own closed skin a hand's breadth inside
IHW, IHW_SHOULDER, IHW_ROOF = 1.175, 1.085, 0.99
ISHOULDER, IROOF = 2.475, 2.595
FLOOR = 0.935
IBACK, RISER, SHELF = 2.75, 3.10, 1.56              # rear wall behind the seats, the step they stand against
ARCH = (3.35, 1.30)                                 # (z on the floor, y on the step): clears the front tyre at full lock
INOSE, ICHIN = (4.490, 1.568), (4.010, FLOOR)


def ws_z(y):
    return WS_BASE - (y - BELT) * WS_SLOPE


def iws_z(y):
    return ws_z(y) - 0.04


def side_x(y):
    """Outer side: upright to the sill, leaning in above it."""
    return HW if y <= BELT else HW + (HW_SHOULDER - HW) * (y - BELT) / (SHOULDER - BELT)


def iside_x(y):
    return IHW if y <= BELT else IHW + (IHW_SHOULDER - IHW) * (y - BELT) / (ISHOULDER - BELT)


def door_front(y):
    """Front edge of the door above the sill, along the corner post."""
    return ws_z(y) - 0.14


WS_OUT = norm((0.0, WS_SLOPE, 1.0))
WS_HOLE = {s: opening([(s * 0.024, 1.965, ws_z(1.965)), (s * 1.132, 1.965, ws_z(1.965)), (s * 1.052, 2.462, ws_z(2.462)),
                       (s * 0.024, 2.462, ws_z(2.462))], 0.055) for s in (1, -1)}


def cab_shell():
    far = lambda p, n: v3(p) + v3(n) * 9
    asm("cab_roof")
    quad(SHELL, (-HW_ROOF, ROOF, BACK), (HW_ROOF, ROOF, BACK), (HW_ROOF, ROOF, BROW_Z), (-HW_ROOF, ROOF, BROW_Z),
         camo([edgebolts(0.04, 0.2), ["seams", 2, 1]]), toward=(0, 9, 3))
    s1, r1 = (HW_SHOULDER, SHOULDER, ws_z(SHOULDER)), (HW_ROOF, ROOF, BROW_Z)
    for s in (1, -1):
        quad(SHELL, (s * HW_SHOULDER, SHOULDER, BACK), (s * HW_SHOULDER, SHOULDER, s1[2]), (s * HW_ROOF, ROOF, BROW_Z),
             (s * HW_ROOF, ROOF, BACK), camo(), toward=(s * 9, 9, 3.4))
    # brow: the dark strip that carries the marker lamps
    quad(SHELL, (-s1[0], s1[1], s1[2]), s1, r1, (-r1[0], r1[1], r1[2]), paint((36, 39, 32), "carc"), toward=(0, 2.6, 9))

    asm("cab_front")
    for s in (1, -1):
        surround(SHELL, [(0, BELT, ws_z(BELT)), (s * HW, BELT, ws_z(BELT)), (s * HW_SHOULDER, SHOULDER, ws_z(SHOULDER)),
                         (0, SHOULDER, ws_z(SHOULDER))], WS_HOLE[s], camo(), (0, 3, 9))
        gasket(SHELL, WS_HOLE[s], 0.022, WS_OUT * 0.004)
    quad(SHELL, (-HW, BELT, ws_z(BELT)), (HW, BELT, ws_z(BELT)), (HW, NOSE[1], NOSE[0]), (-HW, NOSE[1], NOSE[0]),
         camo([["bolts", [[k * 0.2, 0.125] for k in range(-5, 6)], 0.009], T(0.0, -0.02, 0.075, "OSHKOSH", (30, 34, 26)),
               T(0.47, 0.035, 0.042, "US ARMY", INK)], density=1.25), toward=(0, 2.2, 9))
    quad(SHELL, (-HW, NOSE[1], NOSE[0]), (HW, NOSE[1], NOSE[0]), (HW_CHIN, CHIN[1], CHIN[0]), (-HW_CHIN, CHIN[1], CHIN[0]),
         camo([["bolts", [[x, 0.34 - 0.1 * k] for x in (-0.58, 0.58) for k in range(7)], 0.008]]), toward=(0, 0, 9))

    for s, side in ((1, "p"), (-1, "s")):
        asm("cab_side_" + side)
        out = (s * 9, 1.8, 3.6)
        at = lambda z, y: (s * side_x(y), y, z)
        low = camo()
        # facet between chin and side
        face(SHELL, [at(NOSE[0], NOSE[1]), at(UNDER[1], SILL), (s * HW_CHIN, CHIN[1], CHIN[0])], CARCP, toward=(s * 9, 0, 9))
        # below the sill: five pieces round the six-sided door
        for pts in ([(BACK, BELT), (BACK, 1.50), (3.06, 1.50), (3.06, BELT)],
                    [(3.06, BELT), (3.06, 1.50), DOOR_LOW[0], (DOOR_BACK, BELT)],
                    [(3.06, 1.50), (UNDER[0], SILL), DOOR_LOW[1], DOOR_LOW[0]],
                    [(UNDER[0], SILL), (UNDER[1], SILL), DOOR_LOW[2], DOOR_LOW[1]],
                    [(UNDER[1], SILL), NOSE, DOOR_LOW[3], DOOR_LOW[2]],
                    [DOOR_LOW[3], NOSE, (ws_z(BELT), BELT), (4.28, BELT)]):
            face(SHELL, [at(z, y) for z, y in pts], low, toward=out)
        # above it: rear pillar, the strip over the door, the corner post
        for pts in ([(BACK, BELT), (3.06, BELT), (DOOR_BACK, BELT), (DOOR_BACK, 2.47), (DOOR_BACK, SHOULDER), (BACK, SHOULDER)],
                    [(DOOR_BACK, 2.47), (door_front(2.47), 2.47), (door_front(SHOULDER), SHOULDER), (DOOR_BACK, SHOULDER)],
                    [(door_front(BELT), BELT), (ws_z(BELT), BELT), (ws_z(SHOULDER), SHOULDER), (door_front(SHOULDER), SHOULDER),
                     (door_front(2.47), 2.47)]):
            face(SHELL, [at(z, y) for z, y in pts], low, toward=out)

    asm("cab_back")
    y0, y1 = 1.50, BELT
    for s in (1, -1):
        back = (0, 2, -9)
        x = s * HW_RECESS
        quad(SHELL, (x, y0, BACK), (s * HW, y0, BACK), (s * HW, y1, BACK), (x, y1, BACK), camo(), toward=back)
        hole = rear_hole(s)
        surround(SHELL, [(x, y1, BACK), (s * HW, y1, BACK), (s * HW_SHOULDER, SHOULDER, BACK), (x, SHOULDER, BACK)], hole, camo(), back)
        gasket(SHELL, hole, 0.022, (0, 0, -0.004))
        reveal(SHELL, hole, (0, 0, 0.05), RUBBERP)
        quad(SHELL, (x, SHOULDER, BACK), (s * HW_SHOULDER, SHOULDER, BACK), (s * HW_ROOF, ROOF, BACK), (x, ROOF, BACK), CAMOP, toward=back)
        # the recess the engine cover runs into
        quad(SHELL, (x, y0, BACK), (x, y0, RECESS), (x, ROOF, RECESS), (x, ROOF, BACK), CARCDP, toward=(0, 2, 2.9))
    quad(SHELL, (-HW_RECESS, y0, RECESS), (HW_RECESS, y0, RECESS), (HW_RECESS, ROOF, RECESS), (-HW_RECESS, ROOF, RECESS), CARCDP, toward=(0, 2, -9))
    asm("cab_under")
    dark = paint(FRAME, "carc", tint=0.75)
    z0, z1 = UNDER
    quad(SHELL, (-HW, SILL, z0), (HW, SILL, z0), (HW, SILL, z1), (-HW, SILL, z1), dark, toward=(0, -9, 3.7))
    quad(SHELL, (-HW, SILL, z1), (HW, SILL, z1), (HW_CHIN, SILL, CHIN[0]), (-HW_CHIN, SILL, CHIN[0]), dark, toward=(0, -9, 3.9))
    quad(SHELL, (-HW, SILL, z0), (HW, SILL, z0), (HW, 1.50, 3.06), (-HW, 1.50, 3.06), dark, toward=(0, 0, 1.5))
    quad(SHELL, (-HW, 1.50, 3.06), (HW, 1.50, 3.06), (HW, 1.50, BACK), (-HW, 1.50, BACK), dark, toward=(0, -9, 2.9))


def iws_hole(s):
    """The lining's windscreen opening: out to a thin post at the corner."""
    x = lambda y: iside_x(y) - 0.012
    return opening([(s * 0.008, 1.95, iws_z(1.95)), (s * x(1.95), 1.95, iws_z(1.95)), (s * x(2.457), 2.457, iws_z(2.457)),
                    (s * 0.008, 2.457, iws_z(2.457))], 0.02)


def door_hole(s, inset=0.0):
    """The lining's door window."""
    at = lambda z, y: (s * (iside_x(y) - inset), y, z)
    return opening([at(3.37, 1.95), at(iws_z(1.95) - 0.02, 1.95), at(iws_z(2.45) - 0.02, 2.45), at(3.37, 2.45)], 0.02)


def rear_hole(s):
    return opening([(s * 0.60, 1.95, BACK), (s * 1.06, 1.95, BACK), (s * 1.02, 2.43, BACK), (s * 0.60, 2.43, BACK)], 0.075)


def irear_hole(s):
    return opening([(s * 0.585, 1.94, IBACK), (s * 1.07, 1.94, IBACK), (s * 1.03, 2.435, IBACK), (s * 0.585, 2.435, IBACK)], 0.08)


def door_glass_hole(s, out=0.010):
    at = lambda z, y: (s * (side_x(y) + out), y, z)
    return opening([at(3.35, 1.965), at(door_front(1.965) - 0.055, 1.965), at(door_front(2.42) - 0.055, 2.42), at(3.35, 2.42)], 0.045)


def cab_lining():
    asm("lining_roof")
    z1 = 4.05
    quad(LINING, (-IHW_ROOF, IROOF, IBACK), (IHW_ROOF, IROOF, IBACK), (IHW_ROOF, IROOF, z1), (-IHW_ROOF, IROOF, z1),
         paint(QUILT, "vinyl", [["seams", 3, 2], edgebolts(0.05, 0.3, 0.012)], unique=True), toward=(0, 0, 3.4))
    for s in (1, -1):
        quad(LINING, (s * IHW_SHOULDER, ISHOULDER, IBACK), (s * IHW_SHOULDER, ISHOULDER, iws_z(ISHOULDER)), (s * IHW_ROOF, IROOF, z1),
             (s * IHW_ROOF, IROOF, IBACK), INTP, toward=(0, 2, 3.4))
    quad(LINING, (-IHW_SHOULDER, ISHOULDER, iws_z(ISHOULDER)), (IHW_SHOULDER, ISHOULDER, iws_z(ISHOULDER)), (IHW_ROOF, IROOF, z1),
         (-IHW_ROOF, IROOF, z1), INTP, toward=(0, 2, 3.4))
    asm("lining_front")
    seen = (0, 2.2, 3.3)
    for s in (1, -1):
        surround(LINING, [(0, BELT, iws_z(BELT)), (s * IHW, BELT, iws_z(BELT)), (s * IHW_SHOULDER, ISHOULDER, iws_z(ISHOULDER)),
                          (0, ISHOULDER, iws_z(ISHOULDER))], iws_hole(s), INTP, seen)
    low = paint(INT, "paint", [edgebolts(0.05, 0.2)], unique=True)
    quad(LINING, (-IHW, BELT, iws_z(BELT)), (IHW, BELT, iws_z(BELT)), (IHW, INOSE[1], INOSE[0]), (-IHW, INOSE[1], INOSE[0]), low, toward=seen)
    quad(LINING, (-IHW, INOSE[1], INOSE[0]), (IHW, INOSE[1], INOSE[0]), (IHW, FLOOR, ICHIN[0]), (-IHW, FLOOR, ICHIN[0]), low, toward=seen)
    asm("lining_floor")
    quad(LINING, (-IHW, FLOOR, ARCH[0]), (IHW, FLOOR, ARCH[0]), (IHW, FLOOR, ICHIN[0]), (-IHW, FLOOR, ICHIN[0]),
         paint((70, 77, 58), "tread", unique=True, tint=1.0), toward=(0, 9, 3.6))
    quad(LINING, (-IHW, FLOOR, ARCH[0]), (IHW, FLOOR, ARCH[0]), (IHW, ARCH[1], RISER), (-IHW, ARCH[1], RISER), QUILTP, toward=(0, 2, 9))
    quad(LINING, (-IHW, ARCH[1], RISER), (IHW, ARCH[1], RISER), (IHW, SHELF, RISER), (-IHW, SHELF, RISER), QUILTP, toward=(0, 1.3, 9))
    for s in (1, -1):
        asm("lining_side_%s" % ("p" if s > 0 else "s"))
        at = lambda z, y: (s * iside_x(y), y, z)
        mid = (0, 1.8, 3.5)
        face(LINING, [at(*p) for p in ((RISER, SHELF), (RISER, ARCH[1]), (ARCH[0], FLOOR), ICHIN, INOSE, (iws_z(BELT), BELT), (RISER, BELT))], low, toward=mid)
        face(LINING, [at(*p) for p in ((IBACK, SHELF), (RISER, SHELF), (RISER, BELT), (IBACK, BELT))], INTP, toward=mid)
        face(LINING, [at(*p) for p in ((IBACK, BELT), (RISER, BELT), (RISER, ISHOULDER), (IBACK, ISHOULDER))], INTP, toward=mid)
        surround(LINING, [at(RISER, BELT), at(iws_z(BELT), BELT), at(iws_z(ISHOULDER), ISHOULDER), at(RISER, ISHOULDER)], door_hole(s), INTP, mid)
        # rear lobe: shelf behind the seat, back wall round the rear window
        x = s * 0.46
        seen = (0, 2.0, 9)
        quad(LINING, (x, SHELF, IBACK), (s * IHW, SHELF, IBACK), (s * IHW, SHELF, RISER), (x, SHELF, RISER), QUILTP, toward=(0, 9, 3))
        quad(LINING, (x, SHELF, IBACK), (s * IHW, SHELF, IBACK), (s * IHW, BELT, IBACK), (x, BELT, IBACK), QUILTP, toward=seen)
        hole = irear_hole(s)
        surround(LINING, [(x, BELT, IBACK), (s * IHW, BELT, IBACK), (s * IHW_SHOULDER, ISHOULDER, IBACK), (x, ISHOULDER, IBACK)], hole, QUILTP, seen)
        quad(LINING, (x, ISHOULDER, IBACK), (s * IHW_SHOULDER, ISHOULDER, IBACK), (s * IHW_ROOF, IROOF, IBACK), (x, IROOF, IBACK), QUILTP, toward=seen)
        # the engine cover's bulge between the lobes
        quad(LINING, (x, SHELF, IBACK), (x, SHELF, RISER), (x, IROOF, RISER), (x, IROOF, IBACK), QUILTP, toward=(s * 9, 2, 2.9))
    asm("doghouse")
    quad(LINING, (-0.46, SHELF, RISER), (0.46, SHELF, RISER), (0.46, IROOF, RISER), (-0.46, IROOF, RISER),
         paint(QUILT, "vinyl", [["panel", 0, 0, 0.78, 0.92], ["bolts", [[x, y] for x in (-0.3, 0.3) for y in (0.36, 0.05, -0.3)], 0.014]], unique=True),
         toward=(0, 2, 9))


def windscreen():
    glass = paint((150, 180, 190), "flat")
    asm("windscreen")
    back = -WS_OUT * 0.012
    quad("GLASS_SCREEN", *[v3((x, y, ws_z(y))) + back for x, y in ((-1.195, 1.93), (1.195, 1.93), (1.108, 2.49), (-1.108, 2.49))],
         glass, toward=(0, 3, 9))
    for s in (1, -1):
        asm("wiper_%s" % ("p" if s > 0 else "s"))
        on = lambda x, y, d: v3((s * x, y, ws_z(y))) + WS_OUT * d
        cyl(SHELL, on(0.30, 1.935, -0.01), on(0.30, 1.935, 0.045), 0.022, METALP, n=8)
        tube(SHELL, [on(0.30, 1.935, 0.04), on(0.66, 2.005, 0.035)], 0.010, BLACKP)
        tube(SHELL, [on(0.36, 2.000, 0.016), on(0.98, 2.010, 0.016)], 0.012, BLACKP)
        asm("rear_window_%s" % ("p" if s > 0 else "s"))
        quad("GLASS_REAR", (s * 0.56, 1.91, BACK + 0.025), (s * 1.10, 1.91, BACK + 0.025), (s * 1.06, 2.47, BACK + 0.025),
             (s * 0.56, 2.47, BACK + 0.025), glass, toward=(0, 2.4, -9))


def doors():
    glass = paint((150, 180, 190), "flat")
    for s, side in ((1, "L"), (-1, "R")):
        node = "DOOR_" + side
        asm("door_" + side)
        proud = 0.010
        at = lambda z, y, out=proud: (s * (side_x(y) + out), y, z)
        g = 0.007                                       # the gap round it
        seen = (s * 9, 1.8, 3.7)
        low = [(DOOR_BACK + g, BELT), (DOOR_BACK + g, DOOR_LOW[0][1] + 0.003), (DOOR_LOW[1][0] + 0.003, DOOR_LOW[1][1] + g),
               (DOOR_LOW[2][0] - 0.003, DOOR_LOW[2][1] + g), (4.28 - g, DOOR_LOW[3][1] + 0.003), (4.28 - g, BELT)]
        # stencils: u runs aft on the port side, forward on the starboard one
        face(node, [at(*p) for p in low], camo([T(0.0, 0.20, 0.095, "NP05C8", INK), T(0.0, 0.06, 0.06, "A 14", PALE),
                                                R(s * 0.16, -0.33, 0.09, 0.11, (14, 15, 13)), R(s * 0.16, -0.365, 0.07, 0.02, CARCD)], density=1.25),
             toward=seen)
        top = [(DOOR_BACK + g, BELT), (door_front(BELT) - g, BELT), (door_front(2.47) - g, 2.47 - g), (DOOR_BACK + g, 2.47 - g)]
        hole = door_glass_hole(s, proud)
        surround(node, [at(*p) for p in top], hole, camo(), seen)
        gasket(node, hole, 0.018, (s * 0.004, 0, 0))
        # its edge, all the way round
        ring = low[:-1] + [(door_front(BELT) - g, BELT), (door_front(2.47) - g, 2.47 - g), (DOOR_BACK + g, 2.47 - g)]
        mid = (s * (HW - 0.02), 1.8, 3.8)
        for a, b in zip(ring, ring[1:] + ring[:1]):
            face(node, [at(*a), at(*b), at(*b, -0.03), at(*a, -0.03)], RUBBERP, away=mid)
        dark = paint((15, 16, 14), "flat")
        b = lambda z, y: at(z, y, -0.026)
        face(SHELL, [b(*q) for q in ((3.25, BELT), (3.25, 1.28), (3.515, 0.925), (3.955, 0.925), (4.31, 1.345), (4.31, BELT))], dark, toward=seen)
        behind = door_glass_hole(s, -0.026)
        surround(SHELL, [b(3.25, BELT), b(door_front(BELT) + 0.03, BELT), b(door_front(2.50) + 0.03, 2.50), b(3.25, 2.50)], behind, dark, seen)
        quad("GLASS_DOOR_" + side, at(3.31, 1.93, -0.008), at(ws_z(1.93) - 0.012, 1.93, -0.008), at(ws_z(2.46) - 0.012, 2.46, -0.008),
             at(3.31, 2.46, -0.008), glass, toward=seen)
        # the fixed quarter light's bar, handle, hinges
        bar = door_front(2.2) - 0.24
        quad(node, at(bar - 0.012, 1.945, 0.006), at(bar + 0.012, 1.945, 0.006), at(bar + 0.012, 2.44, 0.006), at(bar - 0.012, 2.44, 0.006), BLACKP, toward=seen)
        box(node, at(3.40, 1.83, 0.030), (0.030, 0.030, 0.15), BLACKP)
        box(node, at(3.335, 1.83, 0.022), (0.026, 0.055, 0.045), METALP)
        for y in (1.52, 1.78):
            box(node, at(4.275, y, 0.018), (0.030, 0.09, 0.045), CARCDP)

        asm("door_trim_" + side)
        # inside: a trim panel, the pull, the latch, the window winder
        i = lambda z, y, d=0.012: (s * (IHW - d), y, z)
        trim = [(3.36, 1.85), (3.36, 1.33), (3.58, 1.03), (3.91, 1.03), (4.20, 1.36), (4.20, 1.85)]
        face(LINING, [i(*p) for p in trim], paint(INT, "paint", [["panel", 0, 0.04, 0.58, 0.50], edgebolts(0.03, 0.16)], unique=True), toward=(0, 1.6, 3.7))
        for a, b in zip(trim, trim[1:] + trim[:1]):
            face(LINING, [i(*a), i(*b), i(*b, -0.004), i(*a, -0.004)], CARCDP, away=i(3.8, 1.5))
        box(LINING, i(3.62, 1.80, 0.030), (0.030, 0.035, 0.20), BLACKP)
        tube(LINING, [i(3.72, 1.55, 0.01), i(3.74, 1.56, 0.06), i(4.00, 1.60, 0.06), i(4.02, 1.61, 0.01)], 0.014, BLACKP)
        cyl(LINING, i(3.50, 1.58, 0.012), i(3.50, 1.58, 0.040), 0.026, BLACKP, n=10)
        tube(LINING, [i(3.50, 1.58, 0.036), i(3.56, 1.50, 0.044)], 0.010, METALP)
        cyl(LINING, i(3.56, 1.50, 0.036), i(3.56, 1.50, 0.080), 0.014, BLACKP, n=8)


def front_fascia():
    node = "FASCIA"
    # the slab leans: its outward normal, and a point on it
    n = norm((0.0, NOSE[0] - WS_BASE, BELT - NOSE[1]))
    n = norm((0.0, (NOSE[0] - WS_BASE), (BELT - NOSE[1])))
    up = norm((0.0, BELT - NOSE[1], WS_BASE - NOSE[0]))
    n = norm(np.cross((1.0, 0.0, 0.0), up))
    on = lambda x, y, d=0.0: v3((x, y, NOSE[0] + (y - NOSE[1]) * (WS_BASE - NOSE[0]) / (BELT - NOSE[1]))) + n * d
    turn = np.column_stack([(1, 0, 0), up, n])
    for s in (1, -1):
        asm("lamps_%s" % ("p" if s > 0 else "s"))
        # a dark tray with a raised rim
        c = on(s * 0.955, 1.690)
        box(node, c + n * 0.004, (0.40, 0.21, 0.016), paint((22, 23, 20), "paint"), r=turn)
        for dx, dy, w, h in ((0, 0.108, 0.44, 0.024), (0, -0.108, 0.44, 0.024), (0.208, 0, 0.0215, 0.20), (-0.208, 0, 0.0215, 0.20)):
            box(node, c + v3((dx, 0, 0)) + up * dy + n * (0.018 if dy else 0.016), (w, h, 0.044), CARCDP, r=turn, skip=("-z",))
        head = on(s * 1.045, 1.690)
        round_(node, head, head + n * 0.040, 0.090, ALUP, n=18, cap1=False)
        round_(node, head + n * 0.01, head + n * 0.046, 0.078, lens(), n=18, cap1=paint((224, 228, 220), "glass", [["ring", 0, 0, 0.056, 0.004, [186, 192, 186]], ["ring", 0, 0, 0.026, 0.004, [178, 184, 178]]], noedge=True))
        t = on(s * 0.865, 1.690)
        round_(node, t, t + n * 0.034, 0.060, METALP, n=14, cap1=False)
        round_(node, t + n * 0.01, t + n * 0.040, 0.049, AMBERP, n=14)
        asm("side_lamps_%s" % ("p" if s > 0 else "s"))
        round_(node, (s * (HW - 0.005), 1.64, 4.37), (s * (HW + 0.018), 1.64, 4.37), 0.040, AMBERP, n=12)
        box(node, (s * (HW + 0.008), 1.83, 4.345), (0.026, 0.045, 0.095), AMBERP)
    asm("markers")
    for x in (-0.92, -0.17, 0.0, 0.17, 0.92):
        c = v3((x, 2.582, 4.118))
        box(node, c, (0.115, 0.044, 0.030), METALP)
        box(node, c + v3((0, 0, 0.016)), (0.070, 0.030, 0.022), AMBERP)

    asm("grille")
    # the chin's own frame: e runs up it, m out of it
    e = norm((0.0, NOSE[1] - CHIN[1], NOSE[0] - CHIN[0]))
    m = norm(np.cross((1.0, 0.0, 0.0), e))
    if m[2] < 0:
        m = -m
    length = math.hypot(NOSE[1] - CHIN[1], NOSE[0] - CHIN[0])
    chin = lambda x, t, d=0.0: v3((x, CHIN[1], CHIN[0])) + e * t + m * d
    tilt = np.column_stack([(1, 0, 0), e, np.cross((1, 0, 0), e)])
    t0, t1, hw = 0.06, length - 0.035, 0.49
    mid = (t0 + t1) / 2
    box(node, chin(0, mid, 0.002), (2 * hw, t1 - t0, 0.012), paint((13, 14, 12), "paint"), r=tilt)
    for s in (1, -1):
        box(node, chin(s * (hw + 0.004), mid, 0.020), (0.034, t1 - t0 + 0.05, 0.052), CARCDP, r=tilt)
        box(node, chin(0, t1 if s > 0 else t0, 0.022), (2 * hw + 0.04, 0.030, 0.052), CARCDP, r=tilt)
    for k in range(13):
        t = t0 + (t1 - t0) * (k + 0.7) / 13.4
        box(node, chin(0, t, 0.026), (2 * hw - 0.03, 0.013, 0.020), CARCDP, r=tilt, skip=("-x", "+x", "-z"))
    for k in range(9):
        tube(node, [chin(-hw + 2 * hw * (k + 0.5) / 9, t0, 0.036), chin(-hw + 2 * hw * (k + 0.5) / 9, t1, 0.036)], 0.006, CARCDP, caps=False)
    asm("chin_fittings")
    # step slots to port, the lower window to starboard of them, grab bar to starboard
    for t in (0.36, 0.48):
        box(node, chin(0.78, t, 0.004), (0.26, 0.055, 0.014), paint((15, 16, 14), "paint"), r=tilt)
        box(node, chin(0.78, t - 0.034, 0.016), (0.28, 0.014, 0.036), METALP, r=tilt)
    box(node, chin(0.82, 0.16, 0.006), (0.30, 0.15, 0.016), RUBBERP, r=tilt, faces={"+z": paint((46, 56, 56), "glass", noedge=True)})
    tube(node, [chin(-0.62, 0.20, 0.0), chin(-0.62, 0.20, 0.045), chin(-0.98, 0.20, 0.045), chin(-0.98, 0.20, 0.0)], 0.012, METALP)
    asm("tow_eyes")
    for s in (1, -1):
        x = s * 0.43
        box(node, (x, 0.835, 4.04), (0.11, 0.15, 0.17), FRAMEP)
        tube(node, [(x, 0.860, 4.11), (x, 0.830, 4.19), (x, 0.750, 4.205), (x, 0.705, 4.14), (x, 0.750, 4.08), (x, 0.820, 4.07)], 0.020, STEELP, closed=True)
        cyl(node, (x - 0.075, 0.845, 4.105), (x + 0.075, 0.845, 4.105), 0.017, STEELP, n=8)


def mirrors_steps():
    for s, side in ((1, "L"), (-1, "R")):
        node = "MIRROR_" + side
        asm("mirror_" + side)
        z = 3.81
        # a tube loop standing out from the door, the long mirror and the round one inside it
        x0 = side_x(2.40) + 0.005
        loop = [(s * x0, 2.40, z + 0.03), (s * 1.54, 2.40, z), (s * 1.57, 2.37, z), (s * 1.57, 1.80, z), (s * 1.54, 1.77, z), (s * (HW + 0.012), 1.80, z + 0.04)]
        tube(node, loop, 0.0125, METALP)
        tube(node, [(s * 1.54, 2.38, z), (s * (HW + 0.012), 1.86, z + 0.04)], 0.010, METALP)
        glassy = paint((150, 166, 176), "glass", noedge=True)
        box(node, (s * 1.475, 2.20, z - 0.005), (0.155, 0.34, 0.045), BLACKP, faces={"-z": glassy})
        round_(node, (s * 1.475, 1.90, z + 0.018), (s * 1.475, 1.90, z - 0.022), 0.082, BLACKP, n=16, cap0=glassy)
        for y in (2.40, 1.985):
            box(node, (s * 1.475, y - (0.015 if y > 2 else 0.0), z), (0.03, 0.05, 0.03), METALP)
        # spotting mirror out on the roof corner's arm
        tube(node, [(s * 1.10, 2.545, 4.06), (s * 1.40, 2.66, 4.16)], 0.010, METALP)
        round_(node, (s * 1.43, 2.645, 4.165), (s * 1.45, 2.63, 4.12), 0.095, BLACKP, n=16, cap1=glassy)
        asm("steps_" + side)
        for zz in (3.52, 3.90):
            box(node, (s * 1.12, 0.625, zz), (0.045, 0.57, 0.035), FRAMEP)
        for y in (0.36, 0.63):
            box(node, (s * 1.12, y, 3.71), (0.12, 0.035, 0.38), METALP, faces={"+y": paint(FRAME, "tread", unique=True, tint=1.5)})
        asm("grab_" + side)
        tube(node, [(s * HW, 1.60, 3.14), (s * 1.275, 1.63, 3.14), (s * (side_x(2.34) + 0.055), 2.34, 3.14), (s * side_x(2.38), 2.38, 3.14)], 0.013, METALP)


# ------------------------------------------------------------------ behind the cab

ENGINE_HW, ENGINE_Z = 0.62, (1.48, 2.64)
DECK = 1.50


def engine_cover():
    node = "ENGINE"
    asm("engine_cover")
    z0, z1 = ENGINE_Z
    hw, top, shoulder, crown = ENGINE_HW, 2.40, 2.20, 0.46
    mid = (0, 1.9, 2.0)
    for s in (1, -1):
        # louvred side: the frame painted on the sheet, the slats real
        quad(node, (s * hw, DECK, z0), (s * hw, DECK, z1), (s * hw, shoulder, z1), (s * hw, shoulder, z0),
             camo([edgebolts(0.03, 0.16)]), away=mid)
        quad(node, (s * hw, shoulder, z0), (s * hw, shoulder, z1), (s * crown, top, z1), (s * crown, top, z0), camo(), away=mid)
        la, lb, count = 1.60, 2.42, 12
        box(node, (s * (hw + 0.003), 1.86, (la + lb) / 2), (0.010, 0.56, lb - la), paint((18, 19, 17), "paint"))
        for y in (1.575, 2.145):
            box(node, (s * (hw + 0.016), y, (la + lb) / 2), (0.036, 0.030, lb - la + 0.064), CARCP, skip=("-x" if s > 0 else "+x",))
        for z in (la - 0.015, lb + 0.015, (la + lb) / 2):
            box(node, (s * (hw + 0.015), 1.86, z), (0.033, 0.56, 0.030), CARCP, skip=("-x" if s > 0 else "+x",))
        for k in range(count):
            y = 1.60 + 0.52 * (k + 0.5) / count
            a, b = (s * (hw + 0.004), y + 0.018), (s * (hw + 0.034), y - 0.016)
            for za, zb in ((la, (la + lb) / 2 - 0.015), ((la + lb) / 2 + 0.015, lb)):
                quad(node, (a[0], a[1], za), (a[0], a[1], zb), (b[0], b[1], zb), (b[0], b[1], za), CARCP, toward=(s * 9, 9, 2))
                quad(node, (b[0], b[1], za), (b[0], b[1], zb), (b[0] - s * 0.004, b[1] - 0.006, zb),
                     (b[0] - s * 0.004, b[1] - 0.006, za), CARCDP, toward=(s * 9, -3, 2))
        for z in (z0 + 0.10, z1 - 0.12):
            box(node, (s * (hw + 0.012), 1.53, z), (0.024, 0.05, 0.07), BLACKP)
    quad(node, (-crown, top, z0), (crown, top, z0), (crown, top, z1), (-crown, top, z1), camo([edgebolts(0.04, 0.2)]), away=mid)
    for z, way in ((z0, -1), (z1, 1)):
        spec = camo([["slots", 0, 0.02, 0.86, 0.46, 9], edgebolts(0.035, 0.18)]) if way < 0 else CARCDP
        face(node, [(-hw, DECK, z), (hw, DECK, z), (hw, shoulder, z), (crown, top, z), (-crown, top, z), (-hw, shoulder, z)],
             spec, away=mid)
    # the neck that runs forward into the cab's recess
    box(node, (0, 1.93, 2.84), (0.76, 0.86, 0.42), CARCDP, skip=("-z", "+z"))
    box(node, (0, 1.44, 2.07), (1.10, 0.13, 1.14), FRAMEP, skip=("+y",))


def stack_cleaner():
    node = "EXHAUST"
    asm("exhaust")
    x, z = 0.985, 2.30
    hot = paint((70, 62, 52), "metal")
    round_(node, (x, 1.60, z), (x, 2.16, z), 0.125, hot, n=18, cap0=METALP, cap1=hot)
    # perforated heat shield on its outer half
    for k in range(5):
        t = math.radians(-70 + 35 * k)
        box(node, (x + 0.137 * math.cos(t), 1.88, z + 0.137 * math.sin(t)), (0.008, 0.46, 0.088), CARCP,
            r=rot(-math.degrees(t), 0, 0), faces={"+x": carc([["mesh", 0, 0, 0.07, 0.42, 0.016]])})
    round_(node, (x, 2.16, z), (x, 2.24, z), 0.125, hot, n=18, r1=0.060, caps=False)
    round_(node, (x, 2.24, z), (x, 2.66, z), 0.060, paint((58, 50, 42), "metal"), n=14, caps=False)
    round_(node, (x, 2.66, z), (x, 2.80, z - 0.075), 0.060, paint((46, 40, 34), "metal"), n=14, cap1=DARKP)
    for y in (1.68, 2.06):
        round_(node, (x, y, z), (x, y + 0.03, z), 0.131, STEELP, n=18, caps=False)
        box(node, (x - 0.19, y + 0.015, z), (0.22, 0.030, 0.05), METALP)
    cyl(node, (x, 1.49, z), (x, 1.60, z), 0.055, hot, n=12, caps=False)
    asm("air_cleaner")
    x, z = -0.955, 2.16
    round_(node, (x, 1.56, z), (x, 2.14, z), 0.185, camo(), n=24, cap0=CARCDP, cap1=CARCP)
    for y in (1.66, 1.98):
        round_(node, (x, y, z), (x, y + 0.022, z), 0.190, METALP, n=24, caps=False)
        for a in (40, 160, 280):
            t = math.radians(a)
            box(node, (x + 0.196 * math.cos(t), y + 0.011, z + 0.196 * math.sin(t)), (0.02, 0.06, 0.03), STEELP, r=rot(-a, 0, 0))
    cyl(node, (x, 2.14, z), (x, 2.26, z), 0.075, CARCDP, n=14, caps=False)
    round_(node, (x, 2.26, z), (x, 2.32, z), 0.155, CARCP, n=20, cap0=CARCDP, cap1=False)
    round_(node, (x, 2.32, z), (x, 2.375, z), 0.155, CARCP, n=20, r1=0.075, cap0=False)
    tube(node, [(x + 0.16, 1.66, z - 0.02), (x + 0.24, 1.66, z - 0.03), (-0.60, 1.70, z - 0.05)], 0.055, RUBBERP, n=8)
    box(node, (x, 1.53, z), (0.26, 0.07, 0.26), FRAMEP)


def deck_load():
    node = "TANKS"
    asm("deck")
    plate = paint(FRAME, "tread", unique=True, tint=1.35)
    for s in (1, -1):
        across(node, [(3.02, DECK), (3.02, DECK - 0.035), (0.50, DECK - 0.035), (0.50, DECK)], s * 0.63, s * 1.235, CARCDP,
               faces={3: plate})
        # lip along the outer edge, then the sheet that runs down behind the second wheel
        box(node, (s * 1.232, DECK - 0.045, 1.76), (0.012, 0.09, 2.52), CAMOP)
        across(node, [(0.50, DECK), (0.50, DECK - 0.035), (0.335, 1.20), (0.315, 1.215)], s * 0.63, s * 1.235, CARCDP)
        box(node, (s * 0.93, 0.985, 0.330), (0.56, 0.47, 0.022), paint((24, 24, 22), "rubber"))
        box(node, (s * 0.93, 1.205, 0.342), (0.58, 0.05, 0.034), METALP)
        for z in (2.45, 1.89, 0.80):
            box(node, (s * 0.545, 1.37, z), (0.19, 0.20, 0.07), FRAMEP)
    across(node, [(1.47, DECK), (1.47, DECK - 0.035), (0.50, DECK - 0.035), (0.50, DECK)], -0.63, 0.63, CARCDP, faces={3: plate})

    asm("hydraulic_tank")
    c = v3((0.89, 1.86, 1.14))
    box(node, c, (0.60, 0.72, 0.46), CAMOP, ch=0.03,
        faces={"+x": camo([["sticker", 0.0, 0.17, 0.17, 0.10, "CAUTION", "HYDRAULIC OIL", list(YELLOW)], edgebolts(0.03, 0.2)], density=1.2),
               "-z": camo([edgebolts(0.03, 0.18)])})
    cyl(node, c + v3((0.12, 0.35, 0)), c + v3((0.12, 0.40, 0)), 0.055, STEELP, n=14)
    cyl(node, c + v3((-0.14, 0.35, 0.06)), c + v3((-0.14, 0.46, 0.06)), 0.065, CARCP, n=14)
    tube(node, [c + v3((0.296, -0.22, 0.14)), c + v3((0.33, -0.22, 0.14)), c + v3((0.33, 0.16, 0.14)), c + v3((0.296, 0.16, 0.14))], 0.012, ALUP)
    asm("tool_locker")
    c = v3((-0.90, 1.735, 1.12))
    box(node, c, (0.62, 0.47, 0.70), CAMOP, ch=0.025,
        faces={"-x": camo([["panel", 0, 0, 0.60, 0.34]], density=1.2), "+y": camo([["panel", 0, 0, 0.5, 0.58]])})
    for dz in (-0.2, 0.2):
        box(node, c + v3((-0.318, 0.10, dz)), (0.020, 0.07, 0.035), STEELP)
    asm("jerry_cans")
    for dx in (-0.19, 0.0, 0.19):
        can = c + v3((dx, 0.235 + 0.175, -0.16))
        box(node, can, (0.155, 0.36, 0.30), paint((86, 92, 60), "paint", [["cross", 0, 0, 0.2, 0.24]]), ch=0.028)
        box(node, can + v3((0, 0.190, 0.04)), (0.028, 0.032, 0.16), CARCDP)
        cyl(node, can + v3((0, 0.17, -0.09)), can + v3((0, 0.212, -0.09)), 0.030, STEELP, n=10)
    tube(node, [c + v3((-0.295, 0.225, 0.0)), c + v3((-0.295, 0.38, 0.0)), c + v3((0.295, 0.38, 0.0)), c + v3((0.295, 0.225, 0.0))], 0.012, METALP)

    asm("winch")
    z = 1.02
    round_(node, (-0.28, 1.69, z), (0.36, 1.69, z), 0.155, paint((92, 92, 84), "metal", [["bands", 0.026]]), n=20, caps=False)
    for x in (-0.31, 0.39):
        round_(node, (x - 0.032, 1.69, z), (x + 0.032, 1.69, z), 0.188, METALP, n=22)
        box(node, (x, 1.545, z), (0.05, 0.12, 0.42), CARCDP)
    cyl(node, (-0.44, 1.69, z), (-0.33, 1.69, z), 0.090, CARCDP, n=14)
    box(node, (0.04, 1.51, 0.62), (0.62, 0.04, 0.10), METALP)
    for x in (-0.18, 0.26):
        cyl(node, (x, 1.52, 0.62), (x, 1.72, 0.62), 0.030, STEELP, n=10)

    asm("air_lines")
    post = v3((0.0, DECK - 0.01, 0.53))
    for s in (1, -1):
        tube(node, [post + v3((s * 0.33, 0, 0)), post + v3((s * 0.33, 0.61, 0))], 0.018, METALP)
    tube(node, [post + v3((-0.345, 0.61, 0)), post + v3((0.345, 0.61, 0))], 0.018, METALP)
    for s, colour in ((1, BLUE), (-1, RED)):
        a, b = post + v3((s * 0.22, 0.59, 0.0)), post + v3((s * 0.10, 0.14, -0.005))
        turns, pts = 9, [a]
        for k in range(turns * 6 + 1):
            t = k / (turns * 6)
            sag = v3((0, -0.10 * math.sin(math.pi * t), -0.10 * math.sin(math.pi * t)))
            w = 2 * math.pi * turns * t
            pts.append(a + (b - a) * (0.06 + 0.88 * t) + sag + v3((0.042 * math.cos(w), 0.0, 0.042 * math.sin(w))))
        tube(node, pts + [b], 0.011, paint(colour, "rubber"))
        box(node, b, (0.06, 0.05, 0.05), paint(colour, "paint"))
        tube(node, [b, b + v3((0, -0.145, 0.0))], 0.014, METALP)
    tube(node, [post + v3((0.0, 0.60, 0)), post + v3((0.02, 0.42, -0.07)), post + v3((-0.02, 0.22, -0.05)), post + v3((0.0, 0.0, 0.0))],
         0.016, BLACKP)

    asm("fuel_tank")
    x, y, r = 0.91, 0.955, 0.325
    a, b = -1.12, 0.125
    cap = camo([["ring", 0, 0, 0.25, 0.010, list(CARCD)]])
    round_(node, (x, y, a), (x, y, b), r, camo(density=1.1), n=26, cap0=cap, cap1=cap)
    for z in (-0.88, -0.20):
        round_(node, (x, y, z - 0.03), (x, y, z + 0.03), r + 0.008, METALP, n=26, caps=False)
        box(node, (0.55, 1.06, z), (0.22, 0.26, 0.08), FRAMEP)
    cyl(node, (x + 0.10, y + 0.29, 0.03), (x + 0.12, y + 0.36, 0.03), 0.050, STEELP, n=14)
    box(node, (0.95, 0.965, 0.205), (0.50, 0.50, 0.17), CAMOP, faces={"+x": camo([["panel", 0, 0, 0.12, 0.40]])})
    asm("stowage_bin")
    box(node, (0.93, 1.475, -0.35), (0.58, 0.31, 0.86), CAMOP, ch=0.022,
        faces={"+x": camo([["panel", 0, 0, 0.74, 0.22], edgebolts(0.02, 0.2)], density=1.2), "+y": camo([["panel", 0, 0, 0.5, 0.76]])})
    for dz in (-0.25, 0.25):
        box(node, (1.226, 1.555, -0.35 + dz), (0.022, 0.07, 0.035), STEELP)
        box(node, (0.68, 1.285, -0.35 + dz), (0.46, 0.09, 0.05), FRAMEP)
    asm("battery_box")
    box(node, (-0.93, 0.98, -0.06), (0.58, 0.46, 0.64), CAMOP, ch=0.022,
        faces={"-x": camo([["panel", 0, 0, 0.5, 0.36], T(0, 0.03, 0.05, "BATTERIES", INK), T(0, -0.05, 0.04, "24V", INK)], density=1.4),
               "+y": paint(FRAME, "tread", unique=True, tint=1.35)})
    box(node, (-0.55, 1.08, -0.06), (0.22, 0.22, 0.40), FRAMEP)
    asm("air_tanks")
    for dx, dy in ((0.0, 0.0), (0.135, 0.23), (0.27, 0.0)):
        cx, cy = -1.06 + dx, 0.89 + dy
        round_(node, (cx, cy, -1.10), (cx, cy, -0.48), 0.122, CARCP, n=18, cap0=CARCDP, cap1=CARCDP)
    for z in (-0.95, -0.63):
        box(node, (-0.74, 1.03, z), (0.66, 0.05, 0.04), FRAMEP)


def chassis():
    node = "CHASSIS"
    asm("frame")
    rail = paint(FRAME, "carc", [["bolts", [[z * 0.38, dy] for z in range(-10, 11) for dy in (0.08, -0.08)], 0.016]], unique=True, tint=0.9, density=0.5)
    plain = paint(FRAME, "carc", tint=0.9, density=0.4)
    for s in (1, -1):
        box(node, (s * 0.43, 1.09, -0.62), (0.028, 0.29, 7.32), plain, faces={"+x": rail, "-x": rail})
        for y in (1.237, 0.943):
            box(node, (s * 0.385, y, -0.62), (0.11, 0.022, 7.32), plain)
        box(node, (s * 0.43, 0.770, 3.39), (0.036, 0.22, 1.28), FRAMEP)
        for y in (0.882, 0.658):
            box(node, (s * 0.39, y, 3.39), (0.11, 0.022, 1.28), FRAMEP)
        box(node, (s * 0.43, 0.96, 2.90), (0.10, 0.50, 0.26), FRAMEP)
    box(node, (0, 0.770, 3.95), (0.85, 0.20, 0.08), FRAMEP)
    for z in (2.95, 1.90, 0.45, -0.90, -2.05, -3.34, -4.16):
        box(node, (0, 1.08, z), (0.85, 0.20, 0.08), FRAMEP)
    for n, z in enumerate((2.66, 1.12, -1.96, -3.50)):
        asm("axle_%d" % n)
        cyl(node, (-0.80, 0.65, z), (0.80, 0.65, z), 0.080, METALP, n=12)
        round_(node, (-0.16, 0.65, z), (0.16, 0.65, z), 0.205, METALP, n=20)
        cyl(node, (0, 0.65, z - 0.22), (0, 0.65, z + 0.22), 0.115, METALP, n=12)
        for s in (1, -1):
            # brake drum, chamber, shock absorber
            round_(node, (s * 0.74, 0.65, z), (s * 0.945, 0.65, z), 0.205, METALP, n=18)
            cyl(node, (s * 0.60, 0.80, z - 0.10), (s * 0.60, 0.80, z - 0.30), 0.075, BLACKP, n=12)
            box(node, (s * 0.62, 0.73, z - 0.10), (0.05, 0.16, 0.10), METALP)
            tube(node, [(s * 0.45, 1.10, z + 0.24), (s * 0.60, 0.68, z + 0.05)], 0.030, BLACKP)
            box(node, (s * 0.56, 0.755, z), (0.11, 0.12, 0.16), METALP)
        if z > 0:       # drag link and tie rod of the steered axles
            tube(node, [(-0.74, 0.52, z - 0.28), (0.74, 0.52, z - 0.28)], 0.024, METALP)
            for s in (1, -1):
                box(node, (s * 0.74, 0.55, z - 0.17), (0.05, 0.07, 0.27), METALP)
    for n, (a, b) in enumerate(((2.66, 1.12), (-1.96, -3.50))):
        asm("springs_%d" % n)
        mid = (a + b) / 2
        for s in (1, -1):
            for k, half in enumerate((0.78, 0.64, 0.50, 0.34)):
                box(node, (s * 0.56, 0.820 + 0.024 * k, mid), (0.085, 0.025, 2 * half), METALP)
            box(node, (s * 0.56, 0.96, mid), (0.12, 0.17, 0.20), FRAMEP)
            box(node, (s * 0.48, 1.00, mid), (0.14, 0.22, 0.28), FRAMEP)
    asm("driveline")
    for a, b in ((2.44, 1.34), (0.90, 0.06), (-0.50, -1.74), (-2.18, -3.28)):
        cyl(node, (0, 0.70, a), (0, 0.70, b), 0.050, METALP, n=10)
        for z in (a - 0.03, b + 0.03):
            cyl(node, (0, 0.70, z - 0.035), (0, 0.70, z + 0.035), 0.075, STEELP, n=10)
    box(node, (0, 0.84, -0.22), (0.80, 0.50, 0.56), METALP, ch=0.06)        # transfer case
    cyl(node, (0, 0.98, 1.45), (0, 0.98, 2.45), 0.25, METALP, n=16)         # gearbox
    box(node, (0, 1.16, 2.72), (0.80, 0.50, 0.72), METALP, ch=0.05)         # sump and block below the cover


def spare():
    node = "SPARE"
    asm("spare_carrier")
    for s in (1, -1):
        box(node, (s * 0.26, 2.422, 1.98), (0.07, 0.056, 0.96), FRAMEP)
    asm("spare")
    # the spare lies flat on the engine cover: the wheel template's tyre, about the vertical
    centre = v3((0.0, 2.660, 1.98))
    tpl = "SPARE_TPL"
    tyre(tpl, (0, 0, 0), 1)
    turn = np.array(((0, -1, 0), (1, 0, 0), (0, 0, 1)), float)        # its axle up
    for p in K.NODES.pop(tpl):
        K.NODES.setdefault(node, []).append(dict(p, p=[turn @ q + centre for q in p["p"]], n=[turn @ q for q in p["n"]]))
    tube(node, [centre + v3((0, 0.10, 0)), centre + v3((0, 0.262, 0))], 0.028, STEELP)
    box(node, centre + v3((0, 0.222, 0)), (0.76, 0.030, 0.07), METALP)


def tyre(node, centre, out):
    """A 16.00R20 block tread on its steel rim, the outer face toward +x * out."""
    side = paint(RUBBER, "rubber", density=1.0)
    lathe(node, centre, [(-0.175, 0.350), (-0.196, 0.372), (-0.214, 0.450), (-0.212, 0.530), (-0.190, 0.585), (-0.165, 0.606)], side, out=out)
    lathe(node, centre, [(-0.165, 0.606), (0.165, 0.606)], paint((20, 20, 19), "rubber"), out=out)
    lathe(node, centre, [(0.165, 0.606), (0.190, 0.585), (0.212, 0.530), (0.214, 0.450), (0.196, 0.372), (0.172, 0.350)], side, out=out)
    block = paint((39, 39, 37), "rubber")
    shoulder = paint((36, 36, 34), "rubber")
    count = 22
    for k in range(count):
        for half, lean in ((-1, 1), (1, -1)):
            t = 2 * math.pi * (k + (0.5 if half > 0 else 0.0)) / count
            radial = v3((0, math.cos(t), math.sin(t)))
            around = v3((0, -math.sin(t), math.cos(t)))
            axis = norm(v3((1, 0, 0)) + around * 0.22 * lean)
            r = np.column_stack([axis, radial, np.cross(axis, radial)])
            # two blocks a side: one reaching in over the middle, one at the edge, and the lug running down the shoulder
            box(node, v3(centre) + v3((half * 0.052, 0, 0)) + radial * 0.624 + around * 0.030, (0.094, 0.052, 0.098), block, r=r, skip=("-y",))
            box(node, v3(centre) + v3((half * 0.146, 0, 0)) + radial * 0.621, (0.088, 0.054, 0.112), block, r=r, skip=("-y",))
            lug = np.column_stack([v3((1, 0, 0)), radial, np.cross((1, 0, 0), radial)])
            box(node, v3(centre) + v3((half * 0.196, 0, 0)) + radial * 0.592, (0.034, 0.066, 0.080), shoulder, r=lug,
                skip=("-y", "-x" if half > 0 else "+x"))
    rim = paint(CARCD, "carc", density=1.0)
    lathe(node, centre, [(0.172, 0.352), (0.206, 0.340), (0.206, 0.322), (0.120, 0.300), (0.085, 0.215), (0.128, 0.172), (0.128, 0.0)], rim, out=out)
    lathe(node, centre, [(-0.10, 0.0), (-0.10, 0.30), (-0.140, 0.31), (-0.175, 0.352)], paint(FRAME, "carc"), out=out)
    hub = v3(centre)
    round_(node, hub + v3((0.085 * out, 0, 0)), hub + v3((0.185 * out, 0, 0)), 0.150, rim, n=20, cap0=False,
        cap1=paint(CARCD, "carc", [["bolts", [[0.118 * math.cos(math.pi * k / 4), 0.118 * math.sin(math.pi * k / 4)] for k in range(8)], 0.011]]))
    round_(node, hub + v3((0.180 * out, 0, 0)), hub + v3((0.232 * out, 0, 0)), 0.078, METALP, n=14)
    for k in range(10):
        t = 2 * math.pi * k / 10
        at = hub + v3((0, math.cos(t) * 0.222, math.sin(t) * 0.222))
        cyl(node, at + v3((0.080 * out, 0, 0)), at + v3((0.130 * out, 0, 0)), 0.020, STEELP, n=6)
    for k in range(5):
        t = 2 * math.pi * (k + 0.5) / 5
        at = hub + v3((0.107 * out, math.cos(t) * 0.265, math.sin(t) * 0.265))
        a = norm((0.92 * out, -math.cos(t) * 0.38, -math.sin(t) * 0.38))
        cyl(node, at - a * 0.004, at + a * 0.005, 0.030, DARKP, n=10)


WHEELS = {"WHEEL_%02d_%s" % (i, side): (x, 0.65, z) for i, z in enumerate((2.66, 1.12, -1.96, -3.50))
          for side, x in (("L", -1.04), ("R", 1.04))}


def wheels():
    """One wheel to each side, copied to the others on the same texture."""
    for out, side in ((1, "R"), (-1, "L")):
        tpl = "TPL_" + side
        asm("wheel_" + side)
        tyre(tpl, (0, 0, 0), out)
        polys = K.NODES.pop(tpl)
        for name, at in WHEELS.items():
            if name.endswith(side):
                K.NODES[name] = [dict(p, p=[q + v3(at) for q in p["p"]]) for p in polys]


def fenders():
    node = "FENDERS"
    for s in (1, -1):
        asm("fender_%s" % ("p" if s > 0 else "s"))
        top = paint(FRAME, "tread", unique=True, tint=1.35)
        x0, x1, y = s * 0.70, s * 1.24, 1.425
        across(node, [(-1.40, y), (-1.40, y - 0.03), (-4.02, y - 0.03), (-4.02, y)], x0, x1, CARCDP, faces={3: top})
        across(node, [(-1.40, y), (-1.40, y - 0.03), (-1.185, 1.13), (-1.165, 1.145)], x0, x1, CARCDP, faces={3: CAMOP})
        across(node, [(-4.02, y - 0.03), (-4.02, y), (-4.235, 1.205), (-4.255, 1.185)], x0, x1, CARCDP, faces={1: CAMOP})
        box(node, (s * 1.237, y - 0.032, -2.71), (0.012, 0.064, 2.62), CAMOP)
        for z in (-1.62, -2.73, -3.84):
            box(node, (s * 0.575, 1.315, z), (0.29, 0.17, 0.07), FRAMEP)
        box(node, (s * 0.99, 0.90, -4.250), (0.50, 0.56, 0.020), paint((24, 24, 22), "rubber"))
        box(node, (s * 0.99, 1.175, -4.246), (0.52, 0.06, 0.034), METALP)
        box(node, (s * 0.99, 0.665, -4.250), (0.515, 0.05, 0.030), paint((150, 152, 146), "metal"))


def fifth_wheel():
    node = "FIFTH"
    asm("fifth_wheel")
    y, zc = 1.45, -2.65                       # plate height and kingpin, from the rig
    greasy = paint((92, 90, 83), "metal", [["scuff", 60]], unique=True)
    R_ = 0.46
    stations = []
    # inner edge: round the jaw, then out along the throat; outer edge: the plate's round front, then its two horns
    for deg in (90, 70, 50, 30, 10, -5):
        t = math.radians(deg)
        inner = (0.062 * math.cos(t), 0.062 * math.sin(t)) if deg >= 10 else (0.062, -0.01)
        stations.append((inner, (R_ * math.cos(t), R_ * math.sin(t)), 0.0))
    stations += [((0.075, -0.16), (0.465, -0.16), 0.0), ((0.150, -0.30), (0.440, -0.30), 0.0),
                 ((0.205, -0.42), (0.400, -0.42), -0.035), ((0.250, -0.56), (0.350, -0.56), -0.105)]
    for s in (1, -1):
        at = lambda p, dy=0.0: (s * p[0], y + dy, zc + p[1])
        isl = None
        for (i0, o0, d0), (i1, o1, d1) in zip(stations, stations[1:]):
            isl = face(node, [at(i0, d0), at(o0, d0), at(o1, d1), at(i1, d1)], greasy, toward=(0, 9, zc), isl=isl)
            face(node, [at(i0, d0 - 0.045), at(o0, d0 - 0.045), at(o1, d1 - 0.045), at(i1, d1 - 0.045)], METALP, toward=(0, -9, zc))
            mid = ((i0[0] + o0[0] + i1[0] + o1[0]) / 4, (i0[1] + o0[1] + i1[1] + o1[1]) / 4)
            c = at(mid, (d0 + d1) / 2 - 0.02)
            for p0, p1 in ((i0, i1), (o0, o1)):
                if math.dist(p0, p1) > 1e-6:
                    face(node, [at(p0, d0), at(p1, d1), at(p1, d1 - 0.045), at(p0, d0 - 0.045)], METALP, away=c)
        i1, o1, d1 = stations[-1]
        face(node, [at(i1, d1), at(o1, d1), at(o1, d1 - 0.045), at(i1, d1 - 0.045)], METALP, toward=(0, y, -9))
        # stiffening ribs, trunnion and its bracket on the frame
        box(node, (s * 0.30, y - 0.085, zc - 0.02), (0.030, 0.085, 0.56), METALP)
        cyl(node, (s * 0.28, 1.335, zc), (s * 0.50, 1.335, zc), 0.045, STEELP, n=12)
        across(node, [(zc + 0.19, 1.245), (zc + 0.06, 1.385), (zc - 0.06, 1.385), (zc - 0.19, 1.245)], s * 0.36, s * 0.42, FRAMEP)
        box(node, (s * 0.40, 1.255, zc), (0.17, 0.022, 0.62), FRAMEP)
    cyl(node, (0, y - 0.055, zc), (0, y - 0.012, zc), 0.075, STEELP, n=16)
    box(node, (0, 1.255, zc), (0.72, 0.020, 0.22), FRAMEP)
    tube(node, [(0.29, 1.385, zc + 0.10), (0.36, 1.385, zc + 0.12), (0.60, 1.395, zc + 0.12), (0.64, 1.34, zc + 0.12)], 0.013, STEELP)
    asm("ramps")
    for s in (1, -1):
        across(node, [(-3.30, 1.365), (-3.30, 1.240), (-4.20, 1.240), (-4.20, 1.275)], s * 0.28, s * 0.50, FRAMEP,
               faces={3: paint((70, 72, 62), "metal", [["scuff", 24]], unique=True)})


def rear_end():
    node = "REAR"
    asm("rear_bumper")
    plate = carc([["stripes", -0.28, -0.065, 0.24, 0.055, list(YELLOW), list(INK)], ["stripes", 0.28, -0.065, 0.24, 0.055, list(YELLOW), list(INK)],
                  T(-0.30, 0.045, 0.062, "1-43ADA", PALE), T(0.30, 0.045, 0.062, "A 14", PALE)], c=FRAME, density=1.5)
    box(node, (0, 1.045, -4.265), (1.36, 0.28, 0.07), FRAMEP, faces={"-z": plate})
    for s in (1, -1):
        asm("tail_lamps_%s" % ("p" if s > 0 else "s"))
        box(node, (s * 0.95, 1.275, -4.295), (0.44, 0.145, 0.07), CARCDP)
        for x, c, r in ((1.085, RED, 0.052), (0.955, AMBER, 0.052), (0.825, LENS, 0.045)):
            round_(node, (s * x, 1.275, -4.325), (s * x, 1.275, -4.350), r, lens(c), n=14, cap0=False)
            round_(node, (s * x, 1.275, -4.325), (s * x, 1.275, -4.338), r + 0.011, METALP, n=14, caps=False)
        box(node, (s * 0.70, 1.240, -4.262), (0.12, 0.12, 0.06), FRAMEP)
        asm("rear_eyes_%s" % ("p" if s > 0 else "s"))
        x = s * 0.55
        box(node, (x, 0.985, -4.315), (0.10, 0.11, 0.05), METALP)
        tube(node, [(x, 1.000, -4.35), (x, 0.975, -4.43), (x, 0.90, -4.445), (x, 0.855, -4.39), (x, 0.895, -4.335), (x, 0.955, -4.335)],
             0.019, STEELP, closed=True)
        box(node, (s * 0.20, 1.205, -4.300), (0.07, 0.05, 0.05), paint(BLUE if s > 0 else RED, "paint"))
    asm("pintle")
    box(node, (0, 1.00, -4.315), (0.22, 0.20, 0.035), METALP,
        faces={"-z": paint((64, 68, 60), "metal", [["bolts", [[-0.08, 0.07], [0.08, 0.07], [-0.08, -0.07], [0.08, -0.07]], 0.012]])})
    tube(node, [(0, 0.955, -4.33), (0, 0.945, -4.41), (0, 0.985, -4.46), (0, 1.035, -4.445)], 0.026, STEELP)
    tube(node, [(0, 1.07, -4.33), (0, 1.075, -4.40), (0, 1.045, -4.445)], 0.022, STEELP)


# ------------------------------------------------------------------ interior

# the driver's instrument panel: lower and upper edge (z, y), the housing's span across, the live screen's
PANEL_LO, PANEL_HI = (4.10, 1.62), (4.25, 1.89)
HOUSING_X, PANEL_X = (0.255, 1.15), (0.275, 0.945)
CENTRE_LO, CENTRE_HI, CENTRE_X = (4.10, 1.56), (4.20, 1.84), (-0.27, 0.245)
SHELF_LO, SHELF_HI = (3.90, 1.45), (4.10, 1.56)
PASSENGER_LO, PASSENGER_HI, PASSENGER_X = (4.14, 1.62), (4.24, 1.86), (-1.165, -0.28)
WHEEL_AT = v3((0.60, 1.665, 3.83))
WHEEL_AXIS = norm((0.0, 0.80, -0.60))
WHEEL_R = 0.228
PEDALS = {"PEDAL_BRAKE": (0.47, FLOOR + 0.03, 3.965), "PEDAL_GAS": (0.32, FLOOR + 0.03, 3.965)}
PARK_AT = v3((1.045, 1.56, 4.16))            # the parking brake's knob swings out of the panel on a pivot hidden below it
EYE = {0: (0.60, 2.27, 3.39), 1: (-0.60, 2.27, 3.39), 2: (0.0, 2.27, 3.375)}
CUSHION = 1.245


def slope(lo, hi):
    """A panel running from lo (z, y) up to hi, facing the crew: up it, out of it, and the frame (athwart, up, out)."""
    up = norm((0.0, hi[1] - lo[1], hi[0] - lo[0]))
    out = norm((0.0, up[2], -up[1]))
    return up, out, np.column_stack([np.cross(up, out), up, out])


def dashboard():
    node = "DASH"
    asm("dash_top")
    # set back over the instruments, or its lip hides the warning lamps from the driver
    left, right = HOUSING_X[0] + 0.004, HOUSING_X[1] - 0.004
    for x0, x1, z in ((-IHW, left, 4.19), (left, right, 4.227), (right, IHW, 4.19)):
        quad(node, (x0, 1.902, z), (x1, 1.902, z), (x1, 1.902, 4.385), (x0, 1.902, 4.385),
             paint((36, 38, 34), "vinyl", unique=True), toward=(0, 9, 4.2))
        box(node, ((x0 + x1) / 2, 1.893, z + 0.005), (x1 - x0, 0.020, 0.030), INTP)

    asm("instrument_housing")
    x0, x1 = HOUSING_X
    lo, hi = PANEL_LO, PANEL_HI
    across(node, [lo, (4.13, 1.565), (4.34, 1.55), (4.44, 1.66), (4.38, 1.89), hi], x0, x1, INTP)
    up, out, turn = slope(lo, hi)
    mid = v3((0, (lo[1] + hi[1]) / 2, (lo[0] + hi[0]) / 2))
    wide, tall = PANEL_X[1] - PANEL_X[0], math.hypot(hi[0] - lo[0], hi[1] - lo[1])
    c = mid + v3(((PANEL_X[0] + PANEL_X[1]) / 2, 0, 0))
    box(node, c + out * 0.002, (wide + 0.012, tall - 0.012, 0.010), PANELP, r=turn)
    for dx in (-wide / 2 - 0.006, wide / 2 + 0.006):
        box(node, c + v3((dx, 0, 0)) + out * 0.010, (0.012, tall - 0.004, 0.030), BLACKP, r=turn)
    box(node, c + up * (tall / 2 + 0.002) + out * 0.010, (wide + 0.04, 0.012, 0.028), BLACKP, r=turn)        # hood
    asm("air_knobs")
    k = mid + v3((1.045, 0, 0)) - up * 0.085
    cyl(node, k - out * 0.01, k + out * 0.030, 0.010, STEELP, n=6)
    round_(node, k + out * 0.024, k + out * 0.044, 0.036, REDP, n=12,
        cap1=paint(RED, "paint", [T(0, 0.007, 0.0105, "TRLR", PALE), T(0, -0.008, 0.0105, "AIR", PALE)], unique=True, density=3.0))
    p = mid + v3((1.045, 0, 0)) + up * 0.012
    box(node, p + out * 0.002, (0.15, 0.030, 0.006), PANELP, r=turn,
        faces={"+z": paint(PANEL, "paint", [T(0, 0, 0.014, "PARKING BRAKE", PALE)], unique=True, density=3.0)})
    asm("PARK_LEVER")
    knob_at = mid + v3((1.045, 0, 0)) + up * 0.075
    cyl("PARK_LEVER", knob_at - out * 0.05, knob_at + out * 0.030, 0.010, STEELP, n=6)
    box("PARK_LEVER", knob_at + out * 0.035, (0.056, 0.056, 0.020), paint(YELLOW, "paint"), r=turn @ rot(0, 0, 45))

    asm("centre_console")
    x0, x1 = CENTRE_X
    lo, hi = CENTRE_LO, CENTRE_HI
    across(node, [lo, (4.16, 1.50), (4.40, 1.50), (4.44, 1.66), (4.38, 1.90), (4.24, 1.90), hi], x0, x1, INTP)
    across(node, [SHELF_LO, (3.915, 1.425), (4.28, 1.425), (4.28, 1.56), SHELF_HI], x0 + 0.003, x1 - 0.003, PANELP)
    for x in (x0 + 0.004, x1 - 0.004):
        box(node, (x, 1.475, 4.10), (0.014, 0.12, 0.34), INTP)
    asm("heater")
    grey = paint((44, 45, 42), "vinyl")
    across(node, [(3.972, FLOOR), (3.992, FLOOR), (4.33, 1.43), (4.13, 1.43)], -0.25, 0.22, grey,
           faces={3: paint((44, 45, 42), "vinyl", [["mesh", 0, 0.02, 0.30, 0.18, 0.022], edgebolts(0.03, 0.14)], unique=True)})
    asm("transfer_lever")
    up, out, turn = slope(SHELF_LO, SHELF_HI)
    base = v3((-0.060, (SHELF_LO[1] + SHELF_HI[1]) / 2, (SHELF_LO[0] + SHELF_HI[0]) / 2))
    box(node, base + out * 0.006, (0.09, 0.16, 0.014), BLACKP, r=turn)
    tube(node, [base, base + v3((0, 0.10, -0.045)), base + v3((0, 0.165, -0.085))], 0.011, STEELP)
    cyl(node, base + v3((0, 0.15, -0.075)), base + v3((0, 0.20, -0.107)), 0.026, BLACKP, n=12)

    asm("passenger_dash")
    x0, x1 = PASSENGER_X
    lo, hi = PASSENGER_LO, PASSENGER_HI
    up, out, turn = slope(lo, hi)
    across(node, [lo, (4.17, 1.57), (4.36, 1.56), (4.44, 1.66), (4.38, 1.895), (4.26, 1.895), hi], x0, x1, INTP,
           faces={6: paint(INT, "paint", [edgebolts(0.025, 0.16)], unique=True)})
    c = v3((0, (lo[1] + hi[1]) / 2, (lo[0] + hi[0]) / 2))
    box(node, c + v3((-0.56, 0, 0)) + out * 0.010, (0.385, 0.195, 0.028), BLACKP, r=turn)
    tube(node, [c + up * 0.03 + v3((x, 0, 0)) + out * d for x, d in ((-0.80, -0.004), (-0.82, 0.065), (-1.10, 0.065), (-1.12, -0.004))],
         0.013, BLACKP)


def column_pedals():
    node = "COLUMN"
    asm("column")
    foot = v3((0.60, FLOOR, 3.92))
    neck = WHEEL_AT - WHEEL_AXIS * 0.30
    tube(node, [WHEEL_AT - WHEEL_AXIS * 0.06, neck, foot], 0.030, BLACKP)
    cyl(node, WHEEL_AT - WHEEL_AXIS * 0.20, WHEEL_AT - WHEEL_AXIS * 0.065, 0.058, BLACKP, n=16)
    cyl(node, foot, foot + v3((0, 0.07, 0)), 0.062, RUBBERP, n=14, r1=0.040)
    stalk = WHEEL_AT - WHEEL_AXIS * 0.11
    tube(node, [stalk, stalk + v3((0.13, 0.005, 0.01)), stalk + v3((0.20, 0.018, -0.01))], 0.009, BLACKP)
    cyl(node, stalk + v3((0.18, 0.014, -0.005)), stalk + v3((0.245, 0.028, -0.025)), 0.017, BLACKP, n=10)
    box(node, (0.60, 1.58, 4.06), (0.11, 0.09, 0.20), METALP)
    asm("floor_window")
    # the low window in the chin, with its two guard bars
    e = norm((0.0, INOSE[1] - ICHIN[1], INOSE[0] - ICHIN[0]))
    m = norm(np.cross(e, (1.0, 0.0, 0.0)))
    if m[1] < 0:
        m = -m
    tilt = np.column_stack([np.cross(e, m), e, m])
    w = v3((0.87, ICHIN[1], ICHIN[0])) + e * 0.30
    box(node, w + m * 0.006, (0.34, 0.26, 0.018), RUBBERP, r=tilt, faces={"+z": paint((96, 110, 108), "glass", noedge=True)})
    for dx in (-0.055, 0.055):
        box(node, w + v3((dx, 0, 0)) + m * 0.028, (0.018, 0.32, 0.008), BLACKP, r=tilt)
        for k in (-0.15, 0.15):
            box(node, w + v3((dx, 0, 0)) + e * k + m * 0.014, (0.018, 0.018, 0.034), BLACKP, r=tilt)
    for name, (x, y, z) in PEDALS.items():
        asm(name)
        brake = "BRAKE" in name
        wide, tall = (0.105, 0.125) if brake else (0.062, 0.175)
        tube(name, [(x, y - 0.03, z + 0.02), (x, y + 0.04, z), (x, y + 0.095 + tall * 0.2, z - 0.016)], 0.013, STEELP)
        box(name, (x, y + 0.095 + tall * 0.2, z - 0.022), (wide, tall, 0.022), METALP, r=rot(0, 24, 0),
            faces={"-z": paint((32, 32, 30), "rubber", [["ribs", 6]], unique=True, density=1.6)})


def steering_wheel():
    asm("steering_wheel")
    node = "STEER_WHEEL"
    e1 = v3((1, 0, 0))
    e2 = norm(np.cross(WHEEL_AXIS, e1))
    rim = [WHEEL_AT + (e1 * math.cos(2 * math.pi * k / 28) + e2 * math.sin(2 * math.pi * k / 28)) * WHEEL_R for k in range(28)]
    tube(node, rim, 0.017, paint((28, 29, 28), "rubber"), n=8, closed=True)
    toward_crew = -1 if e2[2] > 0 else 1
    for deg in (90 * toward_crew, 90 * toward_crew + 120, 90 * toward_crew + 240):
        t = math.radians(deg)
        way = e1 * math.cos(t) + e2 * math.sin(t)
        tube(node, [WHEEL_AT - WHEEL_AXIS * 0.040 + way * 0.04, WHEEL_AT + way * (WHEEL_R * 0.6) - WHEEL_AXIS * 0.022,
                    WHEEL_AT + way * (WHEEL_R - 0.008)], 0.0135, BLACKP)
    round_(node, WHEEL_AT - WHEEL_AXIS * 0.070, WHEEL_AT - WHEEL_AXIS * 0.012, 0.062, BLACKP, n=20,
        cap1=paint((40, 41, 39), "paint", [["ring", 0, 0, 0.050, 0.005, [150, 152, 140]], T(0, 0, 0.0125, "OSHKOSH", PALE)],
                   unique=True, density=3.0))


def seats():
    node = "SEATS"
    belt = paint((22, 22, 21), "canvas")
    cloth = paint(VINYL, "vinyl")
    for x, w, name in ((0.60, 0.52, "driver"), (-0.60, 0.52, "passenger"), (0.0, 0.40, "middle")):
        asm("seat_" + name)
        z0, z1 = 3.19, 3.55 if name != "middle" else 3.50
        box(node, (x, (FLOOR + CUSHION - 0.09) / 2, 3.425), (w - 0.10, CUSHION - 0.09 - FLOOR, 0.15), METALP)
        box(node, (x, CUSHION - 0.05, (z0 + z1) / 2), (w, 0.10, z1 - z0), cloth, ch=0.028,
            faces={"+y": paint(VINYL, "vinyl", [["panel", 0, 0, w - 0.14, 0.24]], unique=True)})
        if name == "middle":
            box(node, (x, 1.56, RISER + 0.026), (w, 0.66, 0.06), cloth, ch=0.022,
                faces={"+z": paint(VINYL, "vinyl", [["panel", 0, 0, w - 0.14, 0.48]], unique=True)})
            continue
        lean = rot(0, -5, 0)
        box(node, (x, 1.565, 3.165), (w, 0.74, 0.10), cloth, r=lean, ch=0.030,
            faces={"+z": paint(VINYL, "vinyl", [["panel", 0, -0.02, w - 0.18, 0.54], ["panel", 0.205, 0, 0.06, 0.60],
                                                ["panel", -0.205, 0, 0.06, 0.60]], unique=True)})
        box(node, (x, 2.045, 3.115), (0.27, 0.19, 0.085), cloth, r=lean, ch=0.026)
        for dx in (-0.065, 0.065):
            tube(node, [(x + dx, 1.88, 3.145), (x + dx, 1.98, 3.125)], 0.009, STEELP)
        # shoulder belt from the pillar, its reel, the buckle
        s = 1 if x > 0 else -1
        tube(node, [(s * 1.12, 2.10, 2.99), (x + s * 0.20, 1.945, 3.12), (x + s * 0.17, 1.82, 3.215), (x - s * 0.18, 1.25, 3.245)], 0.0155, belt)
        box(node, (s * 1.125, 2.10, 2.985), (0.045, 0.09, 0.06), BLACKP)
        box(node, (x - s * (w / 2 + 0.012), 1.22, 3.33), (0.028, 0.15, 0.045), BLACKP, faces={"+y": REDP})
        for a in (-1, 1):       # seat slides
            box(node, (x + a * 0.17, FLOOR + 0.008, 3.49), (0.035, 0.016, 0.28), STEELP)


def cab_fittings():
    node = "CAB_FITTINGS"
    asm("roof_beams")
    for z in (3.16, 3.86):
        box(node, (0, IROOF - 0.018, z), (2 * IHW_ROOF, 0.036, 0.055), INTP)
    box(node, (0, IROOF - 0.018, 3.51), (0.055, 0.034, 0.66), INTP)
    asm("visors")
    for s in (1, -1):
        box(node, (s * 0.50, 2.545, 3.99), (0.78, 0.018, 0.17), paint((48, 50, 44), "vinyl"), r=rot(0, 10, 0))
        tube(node, [(s * 0.50 - 0.34, 2.565, 4.052), (s * 0.50 + 0.34, 2.565, 4.052)], 0.012, METALP)
        tube(node, [(s * 1.03, 2.525, 3.45), (s * 0.985, 2.475, 3.50), (s * 0.985, 2.475, 3.76), (s * 1.03, 2.525, 3.81)], 0.012, BLACKP)
    asm("dome_lamp")
    box(node, (0, IROOF - 0.044, 3.50), (0.15, 0.022, 0.10), METALP, faces={"-y": lens((230, 226, 196))})
    asm("fan")
    c = v3((0.0, 2.50, 3.94))
    tube(node, [(0.0, IROOF, 3.93), c], 0.010, METALP)
    cyl(node, c + v3((0, 0, -0.022)), c + v3((0, 0, 0.022)), 0.058, BLACKP, n=16, cap0=paint((34, 35, 33), "paint", [["radial", 0, 0, 0.05, 12]]))
    asm("extinguisher")
    x, z = -0.300, RISER + 0.060
    cyl(node, (x, 2.10, z), (x, 2.40, z), 0.044, REDP, n=14, cap1=paint((40, 40, 38), "metal"))
    cyl(node, (x, 2.40, z), (x, 2.45, z), 0.015, STEELP, n=8)
    tube(node, [(x, 2.445, z), (x, 2.43, z + 0.045), (x, 2.24, z + 0.052)], 0.008, BLACKP)
    for y in (2.16, 2.34):
        box(node, (x, y, z - 0.012), (0.094, 0.022, 0.098), METALP)
    asm("first_aid")
    box(node, (0.60, SHELF + 0.083, 2.90), (0.22, 0.17, 0.15), paint((74, 82, 58), "paint"), ch=0.022,
        faces={"+z": paint((74, 82, 58), "paint", [R(0, 0, 0.09, 0.09, (226, 226, 218)), R(0, 0, 0.022, 0.07, RED), R(0, 0, 0.07, 0.022, RED)],
                           unique=True, density=1.6)})
    asm("plates")
    box(node, (-(IHW - 0.016), 1.17, 3.74), (0.010, 0.115, 0.205), PANELP, faces={"+x": paint(PANEL, "paint",
        [T(0, 0.032, 0.020, "M983 HEMTT", PALE), T(0, 0.0, 0.013, "TRUCK TRACTOR 8X8", PALE), T(0, -0.030, 0.013, "GVW 70500 LB", PALE),
         corners(0.010, 0.004)], unique=True, density=2.4)})


# ------------------------------------------------------------------ collision

def solids():
    """Convex solids for the parts that changed shape: name -> corner points. The frame, fenders and wheels keep the rig's."""
    def swept(zy, x0, x1):
        return [(x, y, z) for x in (x0, x1) for z, y in zy]

    def block(x0, x1, y0, y1, z0, z1):
        return swept([(z0, y0), (z1, y0), (z1, y1), (z0, y1)], x0, x1)

    return {
        "cab lower": swept([(4.54, 1.56), (4.13, 1.02), (3.42, 1.02), (3.06, 1.50), (3.06, 1.90), (4.42, 1.90)], -1.22, 1.22),
        "cab upper": [(s * x, y, z) for s in (1, -1) for x, y, z in
                      ((1.22, 1.50, 2.70), (1.22, 1.50, 3.06), (1.22, 1.90, 2.70), (1.22, 1.90, 4.42), (1.128, 2.51, 2.70),
                       (1.128, 2.51, 4.095), (1.02, 2.64, 2.70), (1.02, 2.64, 4.13))],
        "engine cover": [(s * x, y, z) for s in (1, -1) for z in (1.48, 2.70) for x, y in ((0.65, 1.46), (0.65, 2.20), (0.46, 2.40))],
        "spare": block(-0.65, 0.65, 2.42, 2.88, 1.33, 2.63),
        "exhaust": block(0.84, 1.13, 1.47, 2.75, 2.16, 2.44),
        "air cleaner": block(-1.15, -0.76, 1.47, 2.37, 1.97, 2.35),
        "hydraulic tank": block(0.58, 1.20, 1.47, 2.21, 0.90, 1.38),
        "tool locker": block(-1.22, -0.58, 1.47, 2.10, 0.76, 1.48),
        "winch": block(-0.45, 0.45, 1.46, 1.90, 0.80, 1.24),
        "fuel tank": block(0.58, 1.24, 0.63, 1.63, -1.12, 0.30),
        "batteries": block(-1.22, -0.58, 0.75, 1.24, -1.11, 0.27),
        "mirror port": block(1.22, 1.58, 1.75, 2.42, 3.77, 3.87),
        "mirror starboard": block(-1.58, -1.22, 1.75, 2.42, 3.77, 3.87),
    }


FUEL = ((0.585, 0.63, -1.12), (1.235, 1.28, 0.29))          # the tank's hit box


# ------------------------------------------------------------------ main

MOVING = list(WHEELS) + ["STEER_WHEEL", "PEDAL_BRAKE", "PEDAL_GAS", "PARK_LEVER"]
NODES_STATIC = ["CHASSIS", "CAB_SHELL", "CAB_LINING", "GLASS_SCREEN", "GLASS_REAR", "GLASS_DOOR_L", "GLASS_DOOR_R",
                "DOOR_L", "DOOR_R", "FASCIA", "MIRROR_L", "MIRROR_R", "ENGINE", "EXHAUST", "TANKS", "SPARE",
                "FENDERS", "FIFTH", "REAR", "DASH", "COLUMN", "SEATS", "CAB_FITTINGS"]


def build():
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    K.FRAME_OF.update({n: 0 for n in NODES_STATIC})
    K.FRAME_OF.update({n: i + 1 for i, n in enumerate(MOVING)})
    cab_shell()
    cab_lining()
    windscreen()
    doors()
    front_fascia()
    mirrors_steps()
    engine_cover()
    stack_cleaner()
    deck_load()
    chassis()
    spare()
    fenders()
    fifth_wheel()
    rear_end()
    dashboard()
    column_pedals()
    steering_wheel()
    seats()
    cab_fittings()
    wheels()


def source_model(work):
    os.makedirs(work, exist_ok=True)
    path = os.path.join(work, "source.glb")
    data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{MODEL}"], check=True, capture_output=True).stdout
    with open(path, "wb") as f:
        f.write(data)
    return path


def export(work, meta):
    """Lay the built nodes out on the sheet and write what the painter (no bpy there) reads; bakes the AO."""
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
    print("triangles total", sum(counts.values()))
    with open(os.path.join(work, "parts.json"), "w") as f:
        json.dump(K.PARTS, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": list(islands.values())}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    with open(os.path.join(work, "meta.json"), "w") as f:
        json.dump(meta, f, default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays, distance=0.35)


def main(work):
    source_model(work)
    K.SIZE = SIZE
    build()
    export(work, {"wheels": list(WHEELS), "pedals": PEDALS, "park": list(PARK_AT), "wheel_at": list(WHEEL_AT),
                  "wheel_axis": list(WHEEL_AXIS), "eye": EYE, "dash": [PANEL_X, PANEL_LO, PANEL_HI],
                  "centre": [CENTRE_X, CENTRE_LO, CENTRE_HI], "shelf": [SHELF_LO, SHELF_HI],
                  "passenger": [PASSENGER_LO, PASSENGER_HI], "solids": solids(), "fuel": FUEL})


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "hemtt"))

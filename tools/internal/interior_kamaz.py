"""Cab of the KamAZ-4310 and the KamAZ tanker: a lined shell (floor, engine cover, walls, roof, sleeping berth behind the seats), dash, seats, controls
and door linings in place of the old blocks, one atlas layout + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/interior_kamaz.py" -- <work dir> [kamaz4310 | kamaz_tanker]
    python tools/internal/interior_kamaz_paint.py <work dir> [--out dir]

Source = the model of commit SOURCE (before the rebuild), so a rerun does not stack on its own output.
Frame: pack (x port, y up, z forward). Left-hand drive: the driver sits to port (+x).
Wheel, pedals, gear lever and parking valve are nodes of their own, turned by the vehicle's animation controller; the dials
and lamps are the slot mesh of the live panel (kamaz_dash.py).
The geometry kit, atlas packing and AO bake come from interior_m1a2.py. The interior shares the truck's one sheet: the
exterior fills its top rows, the cab is packed below them (a second sheet would drop the truck's damage tiles).
"""
import collections
import copy
import json
import math
import os
import subprocess
import sys
import tempfile

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
import kamaz_dash as D  # noqa: E402
from interior_m1a2 import (BLACKP, DSTEELP, STEELP, REDP, R, T, asm, bolts, box, corners, cyl, edgebolts, emit,  # noqa: E402
                           face, island, newell, norm, paint, panel, rot, tube, v3)

ROOT = K.ROOT
PACK = K.PACK
SOURCE = "46e05ddf"
# vehicle: model, sheet, riders in the load bed
VEHICLES = {"kamaz4310": ("models/ground/kamaz4310/kamaz4310.glb", "textures/ground/kamaz4310/kamaz4310.png", True),
            "kamaz_tanker": ("models/ground/kamaz_tanker/kamaz_tanker.glb", "textures/ground/kamaz_tanker/kamaz4310_tanker.png", False)}
VEHICLE = "kamaz4310"
TOP = 276                  # rows of the 1024 sheet the exterior keeps

# ------------------------------------------------------------------ colours (sRGB)

OLIVE = (92, 98, 76)       # painted steel of the cab
OLIVED = (74, 80, 62)
LINING = (164, 157, 138)   # roof and wall lining
LININGD = (138, 131, 113)
DASH = (39, 39, 41)
VINYL = (45, 44, 43)
SEAT = (110, 82, 60)
SEATD = (86, 63, 45)
MAT = (52, 52, 50)
COVER = (66, 65, 60)
GREY = (108, 110, 108)
CREAM = (206, 200, 180)
CANVAS = (136, 126, 92)
BLANKET = (92, 96, 78)
PAPER = (214, 206, 180)
INK = (30, 28, 24)
LIGHT = (226, 224, 210)
RED = (168, 40, 30)


def olive(d=None, **kw):
    return paint(OLIVE, "paint", d, **kw)


def lining(d=None, density=0.62, **kw):
    return paint(LINING, "canvas", d, density=density, **kw)


def dashp(d=None, **kw):
    return paint(DASH, "vinyl", d, **kw)


def vinyl(d=None, **kw):
    return paint(VINYL, "vinyl", d, **kw)


def seatp(d=None, **kw):
    return paint(SEAT, "vinyl", d, **kw)


TRIMP = paint(OLIVE, "trim")          # narrow painted strips: no outline, it would stair-step
OLIVEP, OLIVEDP, LININGP, LININGDP = olive(), paint(OLIVED, "paint"), lining(), paint(LININGD, "canvas", density=0.4)
DASHP, VINYLP, SEATP, SEATDP = dashp(), vinyl(), seatp(), paint(SEATD, "vinyl")
GREYP, CREAMP = paint(GREY, "metal"), paint(CREAM, "paint")
MATP, COVERP = paint(MAT, "rubber"), paint(COVER, "canvas")

# ------------------------------------------------------------------ measures (a few millimetres inside the old skin)

FLOOR_Y = 1.372            # footwells
DECK_Y, DECK_Z = 1.632, 2.825      # seat deck over the wheel arches, its front edge
WELL_Z = 3.005             # foot of the slope between the two
WALL_X = 1.181             # doors and side walls up to the sill
SILL_Y = 2.209
REAR_Z = 2.194
DOOR_Z = 2.396             # rear edge of the door opening
COVER_Y = 1.702            # engine cover
BERTH = (1.06, 2.216, 2.838, 1.832)        # half width, bottom (over the old partition's stump), top, z of its back
EYE = {"socket_seat_driver": (0.75, 2.60, 2.55), "socket_seat_passenger": (-0.75, 2.60, 2.55)}
DASH_BACK = 2.224


def side_x(y):
    """Inner face of the door / side wall at height y."""
    return WALL_X if y <= SILL_Y else WALL_X - (y - SILL_Y) * 0.0797


def door_front(y):
    """z of the door's front edge."""
    return 3.466 if y <= SILL_Y else 3.466 - (y - SILL_Y) * 0.3187


def front_z(x):
    return float(np.interp(abs(x), [0, 0.25, 0.665, 1.09, 1.179], [3.577, 3.571, 3.550, 3.522, 3.468]))


def glass_z(x, y):
    """Inner side of the windshield."""
    low = float(np.interp(abs(x), [0, 0.56, 1.10, 1.17], [3.584, 3.563, 3.523, 3.505]))
    return low - (y - 2.222) * 0.297


def header_z(x):
    return 3.339 - 0.0255 * abs(x)


ROOF_X = (0.0, 0.56, 1.03, 1.128)
ROOF = ((2.194, (2.872, 2.872, 2.872, 2.866)), (2.44, (2.953, 2.950, 2.942, 2.894)), (2.855, (2.948, 2.944, 2.936, 2.893)),
        (3.275, (2.926, 2.919, 2.905, 2.878)))


def roof_y(x, z):
    rows = [float(np.interp(abs(x), ROOF_X, ys)) for _, ys in ROOF]
    return float(np.interp(z, [z0 for z0, _ in ROOF], rows))


# what faces the road instead of the crew: (points, outward normal hint); painted as the truck's underside
UNDER = []

# ------------------------------------------------------------------ helpers


def quad(n, pts, spec, toward, isl=None):
    return face(n, [v3(p) for p in pts], spec, toward=toward, isl=isl)


def ground(n, pts, spec, toward=None, isl=None):
    """Floor plate, with a plain underside 8 mm under it for whoever looks up from the road."""
    pts = [v3(p) for p in pts]
    c = np.mean(pts, axis=0)
    toward = c + (0, 1, 0) if toward is None else v3(toward)
    nrm = norm(newell(pts))
    if np.dot(nrm, toward - c) < 0:
        nrm = -nrm
    UNDER.append([(p - nrm * 0.008).tolist() for p in pts])
    return quad(n, pts, spec, toward, isl)


@K.primitive("pad")
def pad(n, c, size, spec, r=None, top=None, back=None, crown=0.018, corner=0.045, soft=0.028):
    """Upholstered block: rounded corners, rolled edge, slightly crowned face (local +y)."""
    c, m = v3(c), np.eye(3) if r is None else np.asarray(r, float)
    w, h, d = size
    corner = min(corner, 0.45 * min(w, d))
    soft = min(soft, 0.45 * h)

    def ring(inset, y):
        rad = max(corner - inset, 0.006)
        out = []
        for sx, sz, a0 in ((1, 1, 0), (-1, 1, 90), (-1, -1, 180), (1, -1, 270)):
            cx, cz = sx * (w / 2 - inset - rad), sz * (d / 2 - inset - rad)
            for k in range(3):
                a = math.radians(a0 + 45 * k)
                out.append((cx + math.cos(a) * rad, y, cz + math.sin(a) * rad))
        return out

    levels = [(soft * 0.35, -h / 2), (0.0, -h / 2 + soft * 0.6), (0.0, h / 2 - soft), (soft * 0.35, h / 2 - soft * 0.3),
              (soft, h / 2)]
    rings = [ring(i, y) for i, y in levels]
    count = len(rings[0])
    isl = island(dict(spec, seam=True), (np.zeros(3), np.zeros(3)))
    along = [0.0]
    for k in range(count):
        p, q = v3(rings[2][k]), v3(rings[2][(k + 1) % count])
        along.append(along[-1] + float(np.linalg.norm(q - p)))
    rise = [0.0]
    for a, b in zip(levels, levels[1:]):
        rise.append(rise[-1] + math.hypot(b[0] - a[0], b[1] - a[1]))

    def normal(level, k):
        a = math.radians(90 * (k // 3) + 45 * (k % 3))
        up = (-0.55, 0.0, 0.0, 0.65, 2.2)[level]
        return m @ norm((math.cos(a), up, math.sin(a)))

    for j in range(len(levels) - 1):
        for k in range(count):
            q = (k + 1) % count
            pts = [c + m @ v3(p) for p in (rings[j][k], rings[j][q], rings[j + 1][q], rings[j + 1][k])]
            nrm = [normal(j, k), normal(j, q), normal(j + 1, q), normal(j + 1, k)]
            uv = [(along[k], rise[j]), (along[k + 1], rise[j]), (along[k + 1], rise[j + 1]), (along[k], rise[j + 1])]
            if np.dot(newell(pts), nrm[0] + nrm[2]) < 0:
                pts, nrm, uv = pts[::-1], nrm[::-1], uv[::-1]
            emit(n, pts, uv, isl, nrm)
    up, right = m @ v3((0, 0, 1)), m @ v3((-1, 0, 0))
    rim = [c + m @ v3(p) for p in rings[-1]]
    mid = c + m @ v3((0, h / 2 + crown, 0))
    flat = [w - 2 * soft, d - 2 * soft]
    cap = island(dict(top or spec, flat=flat), (right, up))
    axis = m @ v3((0, 1, 0))
    for k in range(count):
        q = (k + 1) % count
        pts = [rim[k], rim[q], mid]
        nrm = [norm(axis * 1.6 + normal(2, k) * 0.35), norm(axis * 1.6 + normal(2, q) * 0.35), axis]
        uv = [(float(np.dot(p, right)), float(np.dot(p, up))) for p in pts]
        if np.dot(newell(pts), axis) < 0:
            pts, nrm, uv = pts[::-1], nrm[::-1], uv[::-1]
        emit(n, pts, uv, cap, nrm)
    face(n, [c + m @ v3(p) for p in rings[0]], back or spec, toward=c - axis * 5)


@K.primitive("torus")
def torus(n, c, axis, radius, r, spec, around=22, sides=6, grip=0.0):
    """Ring of round section; grip: depth of the finger waves on it."""
    c, axis = v3(c), norm(axis)
    e1, e2 = K.frame_from(axis)
    isl = island(dict(spec, seam=True, tube=True), (np.zeros(3), np.zeros(3)))
    for i in range(around):
        a0, a1 = 2 * math.pi * i / around, 2 * math.pi * (i + 1) / around
        d0, d1 = e1 * math.cos(a0) + e2 * math.sin(a0), e1 * math.cos(a1) + e2 * math.sin(a1)
        for j in range(sides):
            b0, b1 = 2 * math.pi * j / sides, 2 * math.pi * (j + 1) / sides
            nrm = [d * math.cos(b) + axis * math.sin(b) for d, b in ((d0, b0), (d1, b0), (d1, b1), (d0, b1))]
            pts = [c + d * radius + q * r for d, q in zip((d0, d1, d1, d0), nrm)]
            uv = [(a * radius, b * r) for a, b in ((a0, b0), (a1, b0), (a1, b1), (a0, b1))]
            if np.dot(newell(pts), nrm[0] + nrm[2]) < 0:
                pts, nrm, uv = pts[::-1], nrm[::-1], uv[::-1]
            emit(n, pts, uv, isl, nrm)


def strip(n, pts, w, t, normal, spec):
    """Flat bar along a polyline: width w across `normal`, thickness t."""
    normal = norm(normal)
    for a, b in zip(pts, pts[1:]):
        a, b = v3(a), v3(b)
        d = norm(b - a)
        side = norm(np.cross(normal, d))
        box(n, (a + b) / 2, (w, t, float(np.linalg.norm(b - a)) + t * 0.6), spec, r=np.column_stack([side, np.cross(d, side), d]))


# ------------------------------------------------------------------ shell

def mat(w, h):
    """Ribbed rubber mat."""
    return paint(MAT, "rubber", [["ribmat", 0.030]], density=0.62)


def cover(d=None, density=0.7, **kw):
    """Quilted engine cover."""
    return paint(COVER, "canvas", d or [["quilt", 0.11]], density=density, **kw)


def shell_floor(n):
    asm("shell_floor")
    for s in (1, -1):
        a, b = s * 0.44, s * 1.179
        quadrants = [(a, FLOOR_Y, WELL_Z), (b, FLOOR_Y, WELL_Z), (b, FLOOR_Y, 3.466), (s * 1.09, FLOOR_Y, front_z(1.09)),
                     (s * 0.665, FLOOR_Y, front_z(0.665)), (a, FLOOR_Y, front_z(0.44))]
        ground(n, quadrants, mat(0.74, 0.5))
        ground(n, [(a, DECK_Y, DECK_Z), (b, DECK_Y, DECK_Z), (b, FLOOR_Y, WELL_Z), (a, FLOOR_Y, WELL_Z)], mat(0.74, 0.32),
               toward=(s * 0.8, 3.0, 4.0))
        ground(n, [(s * 0.40, DECK_Y, REAR_Z), (b, DECK_Y, REAR_Z), (b, DECK_Y, DECK_Z), (s * 0.40, DECK_Y, DECK_Z)],
               paint(MAT, "rubber", [["ribmat", 0.030]], density=0.5))
        # threshold under the door
        sill = paint(OLIVED, "paint", [bolts([(u, 0.0) for u in (-0.15, 0.0, 0.15)], 0.007)])
        quad(n, [(s * 1.178, FLOOR_Y, WELL_Z), (s * 1.178, FLOOR_Y, 3.466), (s * 1.178, 1.262, 3.466), (s * 1.178, 1.262, 3.07),
                 (s * 1.178, 1.30, WELL_Z)], sill, (s * 3, 1.3, 3.2))
        quad(n, [(s * 1.178, DECK_Y, REAR_Z), (s * 1.178, DECK_Y, DECK_Z), (s * 1.178, FLOOR_Y, WELL_Z),
                 (s * 1.178, 1.30, WELL_Z), (s * 1.178, 1.60, 2.60), (s * 1.178, 1.612, REAR_Z)], OLIVEDP, (s * 3, 1.5, 2.6))


def shell_cover(n):
    """Engine cover between the seats, its slope and the low hump running on to the front wall."""
    asm("shell_cover")
    top = [(0.40, REAR_Z), (0.40, 2.84), (0.335, 3.12)]
    hump = [(0.40, 3.315), (0.40, front_z(0.40)), (0.25, front_z(0.25))]
    hy = 1.452
    ground(n, [(s * x, COVER_Y, z) for s, pts in ((1, top), (-1, top[::-1])) for x, z in pts],
           cover([["quilt", 0.115]]))
    slope = [(0.335, COVER_Y, 3.12), (-0.335, COVER_Y, 3.12), (-0.40, hy, 3.315), (0.40, hy, 3.315)]
    ground(n, slope, cover([["quilt", 0.10], R(0, -0.02, 0.26, 0.17, (48, 47, 44), o=1),
                            ["bolts", [[0.11, 0.045], [-0.11, 0.045], [0.11, -0.085], [-0.11, -0.085]], 0.009],
                            ["slots", 0, -0.02, 0.17, 0.07, 6]], density=0.9), toward=(0, 3, 5))
    ground(n, [(s * x, hy, z) for s, pts in ((1, hump), (-1, hump[::-1])) for x, z in pts], mat(0.8, 0.26))
    for s in (1, -1):
        side = cover([["quilt", 0.12]])
        # (they run down behind the deck's edge, so no hairline opens along it)
        ground(n, [(s * 0.40, COVER_Y, REAR_Z), (s * 0.40, COVER_Y, 2.84), (s * 0.40, DECK_Y - 0.01, 2.84),
                   (s * 0.40, DECK_Y - 0.01, REAR_Z)], side, toward=(s * 3, 1.66, 2.5))
        ground(n, [(s * 0.40, COVER_Y, 2.84), (s * 0.335, COVER_Y, 3.12), (s * 0.40, hy, 3.315), (s * 0.44, FLOOR_Y, 3.30),
                   (s * 0.44, FLOOR_Y, WELL_Z), (s * 0.44, DECK_Y - 0.01, 2.82)], side, toward=(s * 3, 1.6, 3.1))
        ground(n, [(s * 0.40, hy, 3.315), (s * 0.40, hy, front_z(0.40)), (s * 0.44, FLOOR_Y, front_z(0.44)),
                   (s * 0.44, FLOOR_Y, 3.30)], MATP, toward=(s * 3, 1.5, 3.4))
        quad(n, [(s * 0.40, COVER_Y, 2.84), (s * 0.44, DECK_Y - 0.01, 2.82), (s * 0.40, DECK_Y - 0.01, 2.84)], COVERP, (s * 0.42, 1.7, 4))


def shell_walls(n):
    asm("shell_walls")
    # front wall under the dash
    xs = [-1.09, -0.665, -0.25, 0.25, 0.665, 1.09]
    for x0, x1 in zip(xs, xs[1:]):
        quad(n, [(x0, FLOOR_Y, front_z(x0)), (x1, FLOOR_Y, front_z(x1)), (x1, DASH_BACK, front_z(x1)), (x0, DASH_BACK, front_z(x0))],
             paint(VINYL, "vinyl", [["buttons", 0.2]], density=0.5), (0, 1.8, 2))
    for s in (1, -1):
        quad(n, [(s * 1.09, FLOOR_Y, front_z(1.09)), (s * 1.179, FLOOR_Y, 3.468), (s * 1.179, SILL_Y, 3.468), (s * 1.09, DASH_BACK, front_z(1.09))],
             OLIVEP, (0, 1.8, 2))
        # side wall behind the door, up to the roof lining
        upper = lining([["buttons", 0.15]])
        quad(n, [(s * WALL_X, DECK_Y, REAR_Z), (s * WALL_X, DECK_Y, DOOR_Z), (s * WALL_X, SILL_Y, DOOR_Z), (s * WALL_X, SILL_Y, REAR_Z)],
             vinyl([["buttons", 0.17]]), (0, 1.9, 2.3))
        ytop = 2.872
        quad(n, [(s * side_x(SILL_Y), SILL_Y, REAR_Z), (s * side_x(SILL_Y), SILL_Y, DOOR_Z), (s * side_x(ytop), ytop, DOOR_Z),
                 (s * side_x(ytop), ytop, REAR_Z)], upper, (0, 2.5, 2.3))
        # over the door, and the windshield pillar
        for (z0, y0), (z1, y1) in zip([(z, ys[3]) for z, ys in ROOF], [(z, ys[3]) for z, ys in ROOF][1:]):
            quad(n, [(s * 1.130, 2.820, z0), (s * 1.130, 2.820, z1), (s * ROOF_X[3], y1, z1), (s * ROOF_X[3], y0, z0)], OLIVEP, (0, 2.8, 2.8))
        a, b = (1.176, 2.212, 3.468), (1.106, 2.212, 3.514)
        c, d = (1.130, 2.820, 3.275), (1.084, 2.828, header_z(1.084) + 0.016)
        quad(n, [(s * x, y, z) for x, y, z in (a, b, d, c)], OLIVEP, (0, 2.5, 2.6))
        quad(n, [(s * 1.130, 2.820, 3.275), (s * 1.084, 2.828, header_z(1.084) + 0.016), (s * 1.084, 2.885, header_z(1.084)),
                 (s * ROOF_X[3], 2.878, 3.275)], OLIVEP, (0, 2.7, 2.6))


def shell_rear(n):
    """Rear wall with the sleeping berth set into it."""
    asm("shell_rear")
    bx, by, bt, bz = BERTH
    for s in (1, -1):
        quad(n, [(0, DECK_Y, REAR_Z), (s * WALL_X, DECK_Y, REAR_Z), (s * WALL_X, by, REAR_Z), (0, by, REAR_Z)],
             lining([["buttons", 0.2]]), (0, 1.9, 4))
        quad(n, [(s * bx, by, REAR_Z), (s * WALL_X, by, REAR_Z), (s * side_x(2.866), 2.866, REAR_Z), (s * bx, 2.866, REAR_Z)], LININGP, (0, 2.5, 4))
        quad(n, [(0, bt, REAR_Z), (s * bx, bt, REAR_Z), (s * bx, 2.872, REAR_Z), (0, 2.872, REAR_Z)], LININGP, (0, 2.8, 4))
        quad(n, [(s * bx, by, bz), (s * bx, by, REAR_Z), (s * bx, bt, REAR_Z), (s * bx, bt, bz)], lining([["buttons", 0.16]]), (0, 2.5, 2.0))
    quad(n, [(-bx, by, bz), (bx, by, bz), (bx, bt, bz), (-bx, bt, bz)], lining([["buttons", 0.2]]), (0, 2.5, 4))
    quad(n, [(-bx, bt, bz), (bx, bt, bz), (bx, bt, REAR_Z), (-bx, bt, REAR_Z)], LININGP, (0, 0, 2.0))
    quad(n, [(-bx, by, bz), (bx, by, bz), (bx, by, REAR_Z), (-bx, by, REAR_Z)], LININGDP, (0, 4, 2.0))


def shell_roof(n):
    asm("shell_roof")
    xs = [-x for x in ROOF_X[:0:-1]] + list(ROOF_X)
    rows = [(z, [ys[abs(i - 3)] for i in range(7)]) for z, ys in ROOF]
    for (z0, y0), (z1, y1) in zip(rows, rows[1:]):
        for i in range(6):
            pts = [(xs[i], y0[i], z0), (xs[i + 1], y0[i + 1], z0), (xs[i + 1], y1[i + 1], z1), (xs[i], y1[i], z1)]
            quad(n, pts, lining([["buttons", 0.21]]) if 0 < i < 5 else LININGP, ((xs[i] + xs[i + 1]) / 2, 0, 2.8))
    z0, y0 = rows[-1]
    hx = [-1.084, -1.03, -0.56, 0.0, 0.56, 1.03, 1.084]          # the roof's own bends, or the two part
    for a, b in zip(hx, hx[1:]):
        ya, yb = roof_y(a, z0), roof_y(b, z0)
        quad(n, [(a, ya, z0), (b, yb, z0), (b, 2.885, header_z(b)), (a, 2.885, header_z(a))], LININGP, (0, 0, 2.6))
        quad(n, [(a, 2.885, header_z(a)), (b, 2.885, header_z(b)), (b, 2.828, header_z(b)), (a, 2.828, header_z(a))], TRIMP, (0, 2.8, 0))
        quad(n, [(a, 2.828, header_z(a)), (b, 2.828, header_z(b)), (b, 2.828, glass_z(b, 2.828) - 0.016), (a, 2.828, glass_z(a, 2.828) - 0.016)], TRIMP, (0, 0, 3.3))
    for s in (1, -1):
        quad(n, [(s * 1.084, roof_y(1.084, z0), z0), (s * 1.128, 2.878, z0), (s * 1.084, 2.885, header_z(1.084))], LININGP, (0, 0, 2.6))


def seals(n):
    """Rubber round the door openings and along the windshield."""
    for s in (1, -1):
        asm("seal_port" if s > 0 else "seal_stbd")
        x = lambda y: s * (side_x(y) - 0.008)
        tube(n, [(x(1.64), 1.64, DOOR_Z + 0.004), (x(SILL_Y), SILL_Y, DOOR_Z + 0.004), (x(2.81), 2.812, DOOR_Z + 0.004),
                 (x(2.81), 2.812, door_front(2.812) - 0.004), (x(SILL_Y), SILL_Y, 3.462), (x(1.40), 1.38, 3.462)], 0.011, BLACKP)
    asm("seal_glass")
    tube(n, [(x, 2.230, glass_z(x, 2.230) - 0.011) for x in (-1.10, -0.56, 0.0, 0.56, 1.10)], 0.0125, BLACKP)


# ------------------------------------------------------------------ dash

PANEL_LO, PANEL_HI = (1.987, 3.326), (2.226, 3.386)      # (y, z) of the dash face's lower and upper edge
PANEL_N = norm((0.0, PANEL_HI[1] - PANEL_LO[1], -(PANEL_HI[0] - PANEL_LO[0])))
PANEL_UP = norm((0.0, PANEL_HI[0] - PANEL_LO[0], PANEL_HI[1] - PANEL_LO[1]))
PANEL_R = np.column_stack([(-1.0, 0.0, 0.0), PANEL_UP, PANEL_N])         # local x: to starboard (right as seen), y up, z to the crew
PANEL_H = math.hypot(PANEL_HI[0] - PANEL_LO[0], PANEL_HI[1] - PANEL_LO[1])


def on_dash(x, v, lift=0.0):
    """Point of the dash face: pack x, height v about its middle, lift toward the crew."""
    mid = v3((x, (PANEL_LO[0] + PANEL_HI[0]) / 2, (PANEL_LO[1] + PANEL_HI[1]) / 2))
    return mid + PANEL_UP * v + PANEL_N * lift


def dash_box(n, x, v, w, h, t, spec, front=None, **kw):
    """Block standing t proud of the dash face."""
    box(n, on_dash(x, v, t / 2 - 0.004), (w, h, t + 0.008), spec, r=PANEL_R, faces={"+z": front} if front else None, skip=("-z",), **kw)


# the live panel's pieces: [(corners, (u, v) of each)], u and v across the whole instrument panel
SCREEN = []


def live(pts):
    """A piece of the slot mesh: panel points (dx, v, lift) round a convex outline."""
    SCREEN.append(([on_dash(D.CX + dx, v, lift).tolist() for dx, v, lift in pts],
                   [(0.5 - dx / D.PW, 0.5 - v / D.PH) for dx, v, _ in pts]))


def gauge(n, dx, v, r, kind):
    """Instrument in the panel: thin bezel, painted face, the live one a hair over it."""
    x = D.CX + dx
    live([(dx + r * 1.03 * math.cos(a), v + r * 1.03 * math.sin(a), 0.0175) for a in (2 * math.pi * k / 20 for k in range(20))])
    rim = paint((24, 24, 25), "metal")
    cyl(n, on_dash(x, v, 0.0), on_dash(x, v, 0.016), r * 1.12, rim, n=14, cap0=False, r1=r * 1.06, front=tuple(PANEL_UP),
        cap1=paint((18, 18, 19), "flat2", [["gauge", r, kind]], density=4.6, unique=True, noedge=True))


def dash(n):
    asm("dash_body")
    back = [-1.158, -1.09, -0.56, 0.0, 0.56, 1.09, 1.158]
    (ly, lz), (hy, hz) = PANEL_LO, PANEL_HI
    edge = lambda x: min(glass_z(x, 2.226) - 0.004, front_z(x) + 0.004)
    for a, b in zip(back, back[1:]):
        mid = (a + b) / 2
        quad(n, [(a, hy, hz), (b, hy, hz), (b, DASH_BACK, edge(b)), (a, DASH_BACK, edge(a))],
             dashp([["grain"]]), (mid, 4, 3.4))
        quad(n, [(a, ly, lz), (b, ly, lz), (b, ly, front_z(b) - 0.001), (a, ly, front_z(a) - 0.001)], VINYLP, (mid, 0, 3.4))
        quad(n, [(a, ly, lz), (b, ly, lz), (b, hy, hz), (a, hy, hz)], DASHP, (mid, 2.2, 0))
    for s in (1, -1):
        quad(n, [(s * 1.158, ly, lz), (s * 1.158, hy, hz), (s * 1.158, DASH_BACK, edge(1.158)), (s * 1.158, ly, front_z(1.158))], DASHP, (s * 3, 2.1, 3.4))
    # rolled front edge over the instruments
    cyl(n, (-1.158, hy - 0.004, hz - 0.004), (1.158, hy - 0.004, hz - 0.004), 0.017, VINYLP, n=8, axial=True)
    for x in (0.92, 0.0, -0.92):
        asm("defroster")
        z = glass_z(x, 2.23) - 0.085
        cyl(n, (x, 2.224, z), (x, 2.237, z), 0.047, VINYLP, n=12, cap1=paint((30, 30, 31), "vinyl", [["louvers", 0.04, 5]], density=1.5))

    asm("instruments")
    pw, ph = D.PW, PANEL_H - 0.018
    assert abs(ph - D.PH) < 1e-4, ph
    frame = paint((30, 30, 32), "vinyl")
    cx = D.CX
    mark = [["screw", -0.385, 0.098], ["screw", 0.385, 0.098], ["screw", -0.385, -0.098], ["screw", 0.385, -0.098]]
    dash_box(n, cx, 0.0, pw, ph, 0.010, frame, paint((36, 36, 38), "vinyl", mark, density=2.8, unique=True))
    # raised lip round the instrument panel
    for (u0, v0), (u1, v1) in (((-0.5, 0.5), (0.5, 0.5)), ((0.5, 0.5), (0.5, -0.5)), ((0.5, -0.5), (-0.5, -0.5)), ((-0.5, -0.5), (-0.5, 0.5))):
        a, b = (on_dash(cx - u * pw, v * ph, 0.011) for u, v in ((u0, v0), (u1, v1)))
        tube(n, [a, b], 0.0085, VINYLP)
    for kind, (dx, v, r) in D.GAUGES.items():
        gauge(n, dx, v, r, kind)
    for dx, v, w, h, lamps in D.LAMPS + [(*D.GEAR, [""])]:
        dash_box(n, cx + dx, v, w + 0.008, h + 0.008, 0.0145, frame, paint((17, 17, 18), "flat2", [["lampbar", 0, 0, w, h, len(lamps)]], density=2.0, noedge=True))
        live([(dx + a * w / 2, v + b * h / 2, 0.016) for a, b in ((1, 1), (-1, 1), (-1, -1), (1, -1))])
    c0, c1 = on_dash(cx + 0.320, -0.030, 0.0), on_dash(cx + 0.320, -0.030, 0.020)
    cyl(n, c0, c1, 0.052, VINYLP, n=14, cap0=False, front=tuple(PANEL_UP), cap1=paint((30, 30, 31), "vinyl", [["louvers", 0.043, 6]], density=1.6))
    for x, v, spec in ((cx + 0.228, 0.048, GREYP), (cx - 0.205, 0.048, GREYP), (cx + 0.080, -0.078, BLACKP), (cx + 0.02, -0.085, BLACKP),
                       (cx - 0.055, -0.082, REDP)):
        cyl(n, on_dash(x, v, 0.004), on_dash(x, v, 0.026), 0.0105, spec, n=7, r1=0.0085)

    asm("dash_middle")
    mx = -0.025
    dash_box(n, mx, 0.0, 0.715, ph, 0.008, VINYLP, dashp([
        ["plate", 0.145, -0.052, 0.155, 0.085, "shift"],         ["screw", -0.345, 0.1], ["screw", 0.345, 0.1], ["screw", -0.345, -0.1], ["screw", 0.345, -0.1]], density=2.4, unique=True))
    for k, (u, v, sym) in enumerate(((-0.315, 0.045, 0), (-0.270, 0.045, 1), (-0.225, 0.045, 2), (-0.315, -0.018, 3), (-0.270, -0.018, 4))):
        dash_box(n, mx - u, v, 0.034, 0.048, 0.016, VINYLP, paint((26, 26, 27), "vinyl", [["rocker", sym]], density=2.6, unique=True))
    dash_box(n, mx + 0.135, 0.012, 0.066, 0.13, 0.018, VINYLP, paint((28, 28, 29), "vinyl", [["ribs", 12]], density=1.8))
    cyl(n, on_dash(mx + 0.262, -0.078, 0.0), on_dash(mx + 0.262, -0.078, 0.022), 0.013, GREYP, n=8)
    a, b = on_dash(mx - 0.060, 0.062, 0.0), on_dash(mx - 0.235, 0.062, 0.0)
    off = PANEL_N * 0.032
    tube(n, [a, a + off, b + off, b], 0.0095, BLACKP)

    asm("dash_locker")
    lx = -0.772
    dash_box(n, lx, 0.0, 0.755, ph, 0.008, VINYLP, dashp([R(0, 0, 0.70, 0.19, (54, 54, 56), hollow=1), ["screw", -0.36, 0.1], ["screw", 0.36, 0.1],
                                                         ["screw", -0.36, -0.1], ["screw", 0.36, -0.1]], density=1.3))
    dash_box(n, lx, 0.0, 0.675, 0.175, 0.015, VINYLP, dashp([["grain"], T(0.235, -0.062, 0.021, "КАМАЗ-4310", LIGHT)], density=1.5))
    a, b = on_dash(lx + 0.075, 0.048, 0.012), on_dash(lx - 0.075, 0.048, 0.012)
    tube(n, [a, a + PANEL_N * 0.022, b + PANEL_N * 0.022, b], 0.008, BLACKP)
    cyl(n, on_dash(lx, 0.012, 0.010), on_dash(lx, 0.012, 0.024), 0.010, GREYP, n=7)

    asm("under_dash")
    for x, w, marks in ((1.00, 0.20, [["knob", -0.06, 0.0, 0.012], ["switch", -0.015, 0.0, 0.02], ["knob", 0.062, 0.0, 0.013]]),
                        (0.50, 0.26, [["knob", -0.10, 0.0, 0.012], ["knob", -0.06, 0.0, 0.012], ["lampbar", 0.01, 0.0, 0.05, 0.02, 2, [3, 1]], ["switch", 0.085, 0.0, 0.02]]),
                        (-1.06, 0.14, [["knob", -0.032, 0.0, 0.015], ["knob", 0.032, 0.0, 0.012]])):
        box(n, (x, 1.964, 3.365), (w, 0.054, 0.062), VINYLP, faces={"-z": paint((34, 34, 35), "vinyl", marks, density=2.0, unique=True)})


def wheel(n):
    """Steering wheel about its own hub: the node turns with the front wheels."""
    asm("steering_wheel")
    c, a = v3(WHEEL_C), WHEEL_AXIS
    fwd, port = WHEEL_FWD, v3((1.0, 0.0, 0.0))
    black = paint((34, 34, 35), "rubber")
    torus(n, c, a, WHEEL_R, 0.0165, black, around=24, sides=6)
    # two broad spokes drooping toward the driver, as the truck's wheel has them
    for s in (1, -1):
        hub, rim = c - a * 0.030 + port * s * 0.030, c + port * s * (WHEEL_R * 0.955) - fwd * 0.055
        for lift, w, t in ((0.0, 0.058, 0.020),):
            d = norm(rim - hub)
            side = norm(np.cross(a, d))
            up = np.cross(d, side)
            mid = (hub + rim) / 2
            length = float(np.linalg.norm(rim - hub))
            box(n, mid, (w, t, length), black, r=np.column_stack([side, up, d]), faces={"+y": paint((40, 40, 41), "vinyl", [["grain"]])})
    cyl(n, c - a * 0.055, c - a * 0.006, 0.050, black, n=12, r1=0.056, front=tuple(fwd),
        cap1=paint((32, 32, 33), "vinyl", [["logo", 0.040]], density=3.0, unique=True))


WHEEL_C, WHEEL_R = (0.75, 2.032, 3.050), 0.258
WHEEL_TILT = 25.0          # of the rim's plane from level, its far side up
WHEEL_AXIS = norm((0.0, math.cos(math.radians(WHEEL_TILT)), -math.sin(math.radians(WHEEL_TILT))))
WHEEL_FWD = norm((0.0, math.sin(math.radians(WHEEL_TILT)), math.cos(math.radians(WHEEL_TILT))))


def controls(n):
    asm("column")
    c, a = v3(WHEEL_C), WHEEL_AXIS
    at = lambda t: c - a * t
    cyl(n, at(0.052), at(0.10), 0.030, BLACKP, n=9)
    cyl(n, at(0.095), at(0.20), 0.046, VINYLP, n=10, r1=0.042)
    cyl(n, at(0.19), at(0.44), 0.033, VINYLP, n=9)
    cyl(n, at(0.43), at(0.50), 0.044, DSTEELP, n=8)
    foot = at((c[1] - FLOOR_Y) / a[1])
    cyl(n, at(0.49), foot + a * 0.014, 0.024, DSTEELP, n=8)
    cyl(n, foot - (0, 0.003, 0), foot + (0, 0.048, 0), 0.066, BLACKP, n=10, r1=0.044)
    # stays up to the dash's underside
    cyl(n, at(0.315), at(0.365), 0.041, DSTEELP, n=9)
    for s in (1, -1):
        p = at(0.34) + v3((s * 0.038, 0, 0))
        tube(n, [p, p + v3((s * 0.030, 0.020, 0.030)), (c[0] + s * 0.085, PANEL_LO[0] + 0.004, 3.415)], 0.0115, DSTEELP)
    asm("stalks")
    for s, bend, tip in ((1, 0.11, 0.215), (-1, 0.10, 0.185)):
        b0 = at(0.145)
        side = v3((s, 0, 0))
        tube(n, [b0 + side * 0.034, b0 + side * bend + a * 0.012, b0 + side * tip + a * 0.045 - WHEEL_FWD * 0.02], 0.0075, GREYP)
        e = b0 + side * tip + a * 0.045 - WHEEL_FWD * 0.02
        cyl(n, e - side * 0.030 - a * 0.006, e + side * 0.022 + a * 0.006, 0.012, BLACKP, n=7)

    # clutch and brake hang from the bulkhead, the throttle stands on the floor
    tread = paint((58, 58, 56), "rubber", [["ribs", 5]], density=1.6)
    for node, name, x in ((n, "pedals", 0.925), ("pedal_brake", "pedal_brake", 0.615)):
        asm(name)
        tube(node, [(x, 1.990, 3.500), (x, 1.80, 3.485), (x, 1.590, 3.375)], 0.0125, DSTEELP)
        box(node, (x, 1.565, 3.357), (0.078, 0.098, 0.016), DSTEELP, r=rot(0, 38, 0), faces={"-z": tread})
    asm("pedals")
    box(n, (0.515, FLOOR_Y + 0.012, 3.272), (0.082, 0.030, 0.034), DSTEELP)
    asm("pedal_throttle")
    t = "pedal_throttle"
    box(t, (0.515, 1.478, 3.375), (0.070, 0.250, 0.014), DSTEELP, r=rot(0, 52, 0), faces={"-z": paint((58, 58, 56), "rubber", [["ribs", 11]], density=1.6)})
    tube(t, [(0.515, 1.535, 3.452), (0.515, 1.560, front_z(0.515) + 0.004)], 0.008, STEELP)

    bx, by, bz = PIVOTS["gear_lever"]
    asm("lever_flange")
    cyl(n, (bx, COVER_Y - 0.004, bz), (bx, COVER_Y + 0.016, bz), 0.070, DSTEELP, n=10)
    asm("gear_lever")
    g = "gear_lever"
    cyl(g, (bx, by, bz), (bx + 0.006, COVER_Y + 0.095, bz + 0.024), 0.056, BLACKP, n=10, cap0=False, r1=0.026)
    # short and well forward: the hand of the tanker's middle rider lies behind it, the driver's forearm over it
    path = [(bx + 0.005, COVER_Y + 0.08, bz + 0.020), (bx + 0.011, 1.840, bz + 0.038), (bx + 0.020, 1.898, bz + 0.048), (bx + 0.028, 1.938, bz + 0.050)]
    tube(g, path, 0.0125, STEELP)
    top = v3(path[-1])
    d = norm(top - v3(path[-2]))
    cyl(g, top - d * 0.010, top + d * 0.014, 0.015, BLACKP, n=9, r1=0.0245, cap1=False)
    cyl(g, top + d * 0.014, top + d * 0.034, 0.0245, BLACKP, n=9, cap0=False, r1=0.0235, cap1=False)
    cyl(g, top + d * 0.034, top + d * 0.046, 0.0235, BLACKP, n=9, cap0=False, r1=0.0155,
        cap1=paint((36, 36, 37), "vinyl", [["shiftknob", 0.015]], density=3.0, unique=True))
    box(g, top + d * 0.020 + v3((0.024, 0.0, 0.0)), (0.012, 0.016, 0.016), REDP)

    asm("parking_valve")
    hx, hy, hz = PIVOTS["handbrake"]
    box(n, (hx, COVER_Y + 0.030, hz), (0.085, 0.066, 0.105), DSTEELP, ch=0.0, faces={"+y": paint((70, 72, 70), "metal", [corners(0.014, 0.005)])})
    asm("handbrake")
    h = "handbrake"
    cyl(h, (hx - 0.022, hy, hz), (hx + 0.022, hy, hz), 0.014, DSTEELP, n=8)
    tube(h, [(hx, hy, hz), (hx, hy + 0.050, hz + 0.015), (hx, hy + 0.065, hz + 0.070)], 0.008, STEELP)
    cyl(h, (hx, hy + 0.062, hz + 0.057), (hx, hy + 0.074, hz + 0.100), 0.0145, REDP, n=8)


# moving controls: the point each turns about. The controller's angles: levers fore-aft about +x (top forward = +).
PIVOTS = {"pedal_brake": (0.615, 1.990, 3.500), "pedal_throttle": (0.515, FLOOR_Y + 0.012, 3.285), "gear_lever": (0.215, COVER_Y + 0.004, 3.040),
          "handbrake": (0.300, COVER_Y + 0.064, 2.665)}


def heater(n):
    asm("heater")
    body = paint((58, 60, 56), "paint")
    z1 = front_z(-0.62) + 0.006
    box(n, (-0.62, 1.760, (3.375 + z1) / 2), (0.56, 0.30, z1 - 3.375), body, ch=0.026,
        faces={"-z": paint((58, 60, 56), "paint", [["slots", -0.12, 0.03, 0.22, 0.12, 8], ["fan", 0.15, 0.03, 0.085], corners(0.025, 0.007),
                                                   T(0.15, -0.105, 0.022, "ОТОПИТЕЛЬ", LIGHT)], density=1.3)})
    for x, b in ((-0.42, -0.385), (-0.49, -0.455)):
        tube(n, [(x, 1.615, 3.46), (x, 1.53, 3.46), (b, 1.485, 3.47), (b, 1.449 if b > -0.42 else FLOOR_Y - 0.003, 3.47)], 0.019, BLACKP)
    asm("footrest")
    tube(n, [(-0.52, FLOOR_Y - 0.002, 3.315), (-0.52, 1.455, 3.300), (-1.00, 1.455, 3.300), (-1.00, FLOOR_Y - 0.002, 3.315)], 0.014, DSTEELP)
    asm("extinguisher")
    cyl(n, (-1.062, FLOOR_Y - 0.002, 3.428), (-1.062, 1.655, 3.428), 0.050, dict(REDP, d=[R(0, 0.02, 0.105, 0.060, CREAM), T(0, 0.02, 0.032, "ОУ-2", RED)]), n=10, front=(1, 0, -1))
    cyl(n, (-1.062, 1.65, 3.428), (-1.062, 1.700, 3.428), 0.021, DSTEELP, n=7)
    box(n, (-1.062, 1.712, 3.411), (0.022, 0.026, 0.094), BLACKP)
    for y in (1.45, 1.60):
        box(n, (-1.085, y, 3.482), (0.085, 0.020, 0.052), DSTEELP)


# ------------------------------------------------------------------ seats

def pleats(w, d, count, c=SEAT):
    return paint(c, "vinyl", [["pleats", count, w * 0.62, d * 0.80], R(0, 0, w * 0.64, d * 0.83, SEATD, hollow=1)], density=1.1)


def chair(n, name, x, w, base):
    asm(name)
    top = base + 0.095
    pad(n, (x, base + 0.045, 2.690), (w, 0.098, 0.520), SEATP, top=pleats(w - 0.056, 0.464, 7), corner=0.055, soft=0.036, crown=0.012)
    lean = rot(0, -7, 0)
    h = 0.665
    c = v3((x, top + h / 2 - 0.028, 2.352)) + lean @ v3((0, 0, 0))
    face_r = lean @ np.column_stack([(1.0, 0, 0), (0, 0, 1.0), (0, -1.0, 0)])       # pad's face toward the bow
    pad(n, c, (w * 0.96, 0.092, h), SEATP, r=face_r, top=pleats(w * 0.96 - 0.056, h - 0.056, 7), back=VINYLP, corner=0.075, soft=0.034, crown=0.014)
    for s in (1, -1):
        p = v3((x + s * w * 0.30, 0, 0))
        tube(n, [p + (0, base + 0.02, 2.47), p + (0, base + 0.02, 2.385), p + (0, top + 0.16, 2.333)], 0.012, DSTEELP)
        q = c + lean @ v3((0, h / 2 - 0.01, 0))
        tube(n, [(x + s * 0.062, q[1] + 0.006, q[2] - 0.004), (x + s * 0.062, q[1] + 0.062, q[2] - 0.034)], 0.008, STEELP)
    q = c + lean @ v3((0, h / 2, 0)) + v3((0, 0.102, -0.040))
    pad(n, q, (w * 0.56, 0.068, 0.130), SEATP, r=face_r, top=SEATP, corner=0.045, soft=0.026, crown=0.008)
    # adjuster at the side of the cushion
    s = 1 if x > 0 else -1
    tube(n, [(x + s * (w / 2 - 0.012), base + 0.018, 2.62), (x + s * (w / 2 + 0.028), base + 0.030, 2.64), (x + s * (w / 2 + 0.028), base + 0.052, 2.76)],
         0.008, DSTEELP)
    cyl(n, (x + s * (w / 2 + 0.028), base + 0.050, 2.752), (x + s * (w / 2 + 0.028), base + 0.058, 2.795), 0.012, BLACKP, n=7)


def seats(n):
    chair(n, "seat_driver", 0.765, 0.50, DECK_Y)
    chair(n, "seat_passenger", -0.765, 0.50, DECK_Y)
    asm("seat_middle")
    x, w = -0.085, 0.50
    pad(n, (x, COVER_Y + 0.035, 2.660), (w, 0.078, 0.46), SEATP, top=pleats(w - 0.05, 0.41, 7), corner=0.05, soft=0.028, crown=0.010)
    lean = rot(0, -7, 0)
    h = 0.56
    c = v3((x, COVER_Y + 0.060 + h / 2 - 0.018, 2.352))
    face_r = lean @ np.column_stack([(1.0, 0, 0), (0, 0, 1.0), (0, -1.0, 0)])
    pad(n, c, (w * 0.94, 0.080, h), SEATP, r=face_r, top=pleats(w * 0.94 - 0.05, h - 0.05, 7), back=VINYLP, corner=0.07, soft=0.03, crown=0.012)
    for s in (1, -1):
        p = v3((x + s * 0.14, 0, 0))
        tube(n, [p + (0, COVER_Y + 0.012, 2.46), p + (0, COVER_Y + 0.012, 2.378), p + (0, COVER_Y + 0.20, 2.340)], 0.011, DSTEELP)


# ------------------------------------------------------------------ berth, roof fittings

def berth(n):
    bx, by, bt, bz = BERTH
    asm("mattress")
    stripe = paint((170, 164, 146), "canvas", [["ticking", 0.042]], density=0.6)
    pad(n, (0.0, by + 0.036, (bz + REAR_Z) / 2 - 0.004), (2 * bx - 0.02, 0.076, REAR_Z - bz - 0.016), stripe, top=stripe, corner=0.04, soft=0.024, crown=0.008)
    asm("bedding")
    pad(n, (-0.80, by + 0.112, 2.005), (0.42, 0.092, 0.27), CREAMP, top=paint(CREAM, "canvas", [["folds", 5]]), corner=0.07, soft=0.04, crown=0.016)
    roll = paint(BLANKET, "canvas", [["bands", 0.16], ["folds", 4]])
    cyl(n, (0.36, by + 0.150, 1.985), (0.90, by + 0.150, 1.985), 0.083, roll, n=11, axial=True, cap0=paint(BLANKET, "canvas", [["spiral", 0.075]]),
        cap1=paint(BLANKET, "canvas", [["spiral", 0.075]]))
    asm("first_aid")
    box(n, (0.135, by + 0.142, 2.00), (0.27, 0.145, 0.15), paint(CREAM, "paint"), ch=0.0,
        faces={"+z": paint(CREAM, "paint", [["cross2", 0, 0.012, 0.075], T(0, -0.052, 0.020, "АПТЕЧКА", RED)], density=1.6),
               "+y": paint(CREAM, "paint", [R(0, 0, 0.09, 0.02, (120, 118, 110))])})
    asm("curtain")
    rail = [(-bx + 0.004, bt - 0.022, 2.172), (bx - 0.004, bt - 0.022, 2.172)]
    cyl(n, rail[0], rail[1], 0.008, STEELP, n=6)
    cloth = paint((112, 106, 78), "canvas", [["folds", 6]])
    for s in (1, -1):
        # gathered at both ends: a zigzag of folds
        xs = np.linspace(0.885, bx - 0.012, 8)
        pts = [(s * x, 2.172 + (0.014 if k % 2 else -0.014)) for k, x in enumerate(xs)]
        for (xa, za), (xb, zb) in zip(pts, pts[1:]):
            face(n, [v3((xa, by + 0.085, za)), v3((xb, by + 0.085, zb)), v3((xb, bt - 0.014, zb)), v3((xa, bt - 0.014, za))],
                 paint((112, 106, 78), "canvas"), toward=((xa + xb) / 2, 2.5, 5))
    asm("berth_lip")
    cyl(n, (-bx, by, REAR_Z + 0.004), (bx, by, REAR_Z + 0.004), 0.017, SEATDP, n=8, axial=True)


def roof_fittings(n):
    asm("roof_hatch")
    z0, z1, hx = 2.852, 3.165, 0.245
    y = lambda z: roof_y(0.1, z)
    for p, q in (((-hx, z0), (hx, z0)), ((hx, z0), (hx, z1)), ((hx, z1), (-hx, z1)), ((-hx, z1), (-hx, z0))):
        a, b = v3((p[0], y(p[1]) - 0.006, p[1])), v3((q[0], y(q[1]) - 0.006, q[1]))
        d = norm(b - a)
        side = norm(np.cross((0, 1, 0), d))
        box(n, (a + b) / 2, (0.040, 0.024, float(np.linalg.norm(b - a)) + (0.040 if p[1] == q[1] else -0.040)), OLIVEP,
            r=np.column_stack([side, np.cross(d, side), d]))
    quad(n, [(-hx, y(z0) - 0.004, z0), (hx, y(z0) - 0.004, z0), (hx, y(z1) - 0.004, z1), (-hx, y(z1) - 0.004, z1)],
         olive([panel(0, 0, 0.40, 0.22), bolts([(u, v) for u in (-0.2, 0.2) for v in (-0.12, 0.12)], 0.008)]), (0, 0, 3.0))
    ym = y(3.01) - 0.004
    tube(n, [(-0.075, ym + 0.004, 3.01), (-0.062, ym - 0.030, 3.01), (0.062, ym - 0.030, 3.01), (0.075, ym + 0.004, 3.01)], 0.009, BLACKP)
    asm("roof_lamps")
    for x in (0.50, -0.50):
        yl = roof_y(x, 2.62)
        cyl(n, (x, yl + 0.004, 2.62), (x, yl - 0.016, 2.62), 0.062, GREYP, n=12)
        cyl(n, (x, yl - 0.014, 2.62), (x, yl - 0.036, 2.62), 0.051, paint((236, 230, 200), "glass"), n=12, r1=0.034)
    asm("visors")
    for x in (0.60, -0.60):
        a, b = v3((0, 2.886, 3.290)), v3((0, 2.907, 3.135))
        d = norm(b - a)
        up = norm(np.cross((1, 0, 0), d))
        mid = (a + b) / 2 + (x, 0, 0)
        if up[1] < 0:
            up = -up
        box(n, mid, (0.46, 0.015, float(np.linalg.norm(b - a))), VINYLP, r=np.column_stack([np.cross(up, d), up, d]),
            faces={"-y": vinyl([R(0, 0, 0.43, 0.125, (60, 58, 56), hollow=1)])})
        for s in (1, -1):
            p = v3((x + s * 0.19, 2.889, 3.287))
            cyl(n, p - (0.02, 0, 0), p + (0.02, 0, 0), 0.011, GREYP, n=6)
            tube(n, [p, (p[0], roof_y(p[0], 3.27) + 0.002, 3.268)], 0.006, GREYP)
    asm("grab_handles")
    for s in (1, -1):
        # along the windshield pillar, for climbing in
        q = lambda t: np.array((s * (1.136 - 0.022 * t), 2.30 + 0.40 * t, 3.464 - 0.122 * t))
        off = v3((-s * 0.032, 0, -0.036))
        tube(n, [q(0.0) + v3((0, 0, 0.004)), q(0.07) + off, q(0.93) + off, q(1.0) + v3((0, 0, 0.004))], 0.0115, BLACKP)
    asm("coat_hooks")
    for x in (0.72, -0.72):
        tube(n, [(x, 2.855, REAR_Z - 0.002), (x, 2.848, REAR_Z + 0.030), (x, 2.866, REAR_Z + 0.036)], 0.006, STEELP)


def clutter(n):
    asm("map")
    a = math.radians(9)
    box(n, (-0.60, 2.2310, 3.462), (0.25, 0.010, 0.085), paint(PAPER, "paint"), r=rot(7, 1.0, 0), faces={"+y": paint(PAPER, "canvas", [["mapsheet"]], density=2.0, unique=True)})


# ------------------------------------------------------------------ doors

DOOR_FOOT = [(2.404, 1.586), (2.640, 1.546), (2.850, 1.441), (3.039, 1.252), (3.464, 1.252)]        # (z, y): the wheel arch's cut
WINDOW = ((2.505, 2.256), (3.383, 2.256), (3.240, 2.748), (2.505, 2.750))          # (z, y) of the glass


def door(n, s):
    name = "port" if s > 0 else "stbd"
    asm("shell_door_" + name)
    x = lambda y, d=0.0: s * (side_x(y) - d)
    inner = 1 if s > 0 else -1
    card = [(x(y), y, z) for z, y in DOOR_FOOT] + [(x(SILL_Y), SILL_Y, 3.464), (x(SILL_Y), SILL_Y, 2.404)]
    # the pressed steel inner panel; the trim sits on it
    quad(n, card, olive([["doorpress"], edgebolts(0.03, 0.17, 0.0065)], density=1.0), (0, 1.9, 3.0))
    # window frame: four sloping faces from the cab's side to the glass
    (z0, y0), (z1, _), (z2, y1), (z3, _) = WINDOW
    outer = [(2.404, SILL_Y), (3.464, SILL_Y), (door_front(2.818) - 0.002, 2.818), (2.404, 2.818)]
    glass = [(z0, y0 + 0.002), (z1 - 0.004, y0 + 0.002), (z2 - 0.004, y1 - 0.004), (z3, y1 - 0.004)]
    gx = lambda y: s * (1.2025 - (y - 2.256) * 0.082)
    rim = [(2.464, 2.2115), (door_front(2.2115) - 0.016, 2.2115), (door_front(2.798) - 0.018, 2.798), (2.464, 2.798)]
    for k in range(4):
        j = (k + 1) % 4
        at = lambda ring, f: [(f(ring[i][1]), ring[i][1], ring[i][0]) for i in (k, j)]
        if k:
            quad(n, at(outer, x) + at(rim, x)[::-1], OLIVEP, (0, 2.5, 2.9))
        quad(n, at(rim if k else outer, x) + at(glass, gx)[::-1], OLIVEP, (0, 2.5, 2.9))
    # (the sill has no flat: its two ends close against the rims beside it)
    for p, q in ((outer[0], rim[0]), (outer[1], rim[1])):
        g = glass[0] if p is outer[0] else glass[1]
        quad(n, [(x(p[1]), p[1], p[0]), (x(q[1]), q[1], q[0]), (gx(g[1]), g[1], g[0])], OLIVEP, (0, 2.5, 2.9))
    asm("window_" + name)
    loop = [(gx(y) - s * 0.006, y + dy, z + dz) for (z, y), dz, dy in zip(glass, (0.008, -0.010, -0.012, 0.008), (0.008, 0.008, -0.008, -0.008))]
    tube(n, loop, 0.0105, BLACKP, closed=True)
    post = [(gx(2.262) - s * 0.008, 2.262, 3.0565), (gx(2.742) - s * 0.008, 2.742, 3.0565)]
    strip(n, post, 0.052, 0.018, (s, 0, 0), VINYLP)
    cyl(n, v3(post[0]) * 0.5 + v3(post[1]) * 0.5 - (s * 0.004, 0, -0.012), v3(post[0]) * 0.5 + v3(post[1]) * 0.5 - (s * 0.034, 0, -0.012), 0.010, GREYP, n=6)

    asm("trim_" + name)
    X = s * WALL_X
    t = 0.014
    front = "-x" if s > 0 else "+x"
    w, h = 0.90, 0.36
    box(n, (X - s * (t / 2 - 0.002), 1.955, 2.935), (t + 0.004, h, w), VINYLP, faces={front: vinyl([["stitch", w - 0.05, h - 0.05], ["grain"]], density=1.0)})
    # armrest
    pad(n, (X - s * 0.036, 1.900, 2.770), (0.066, 0.052, 0.40), VINYLP, top=VINYLP, corner=0.022, soft=0.014, crown=0.004)
    asm("handles_" + name)
    # window winder
    c = v3((X - s * t, 2.035, 3.120))
    cyl(n, c, c - (s * 0.020, 0, 0), 0.026, GREYP, n=10)
    e = c + v3((-s * 0.026, -0.072, 0.062))
    tube(n, [c - (s * 0.014, 0, 0), c + v3((-s * 0.026, -0.008, 0.007)), e], 0.0075, STEELP)
    cyl(n, e, e - (s * 0.034, 0, 0), 0.0125, BLACKP, n=8)
    # latch lever in its cup
    c = v3((X - s * t, 2.050, 2.600))
    box(n, c - (s * 0.002, 0, 0), (0.012, 0.070, 0.130), DSTEELP, faces={front: paint((62, 64, 63), "metal", [R(0, 0, 0.10, 0.042, (34, 35, 35)), corners(0.012, 0.004)])})
    tube(n, [c + v3((-s * 0.004, 0, -0.030)), c + v3((-s * 0.024, 0, -0.018)), c + v3((-s * 0.024, -0.006, 0.050))], 0.0075, STEELP)
    # map pocket
    asm("pocket_" + name)
    zc, zw = 3.200, 0.29
    box(n, (X - s * 0.026, 1.492, zc), (0.060, 0.205, zw), VINYLP, faces={front: vinyl([["stitch", zw - 0.04, 0.165], ["grain"]]), "+y": paint((26, 26, 27), "vinyl")})
    if s < 0:
        box(n, (X + 0.028, 1.607, 3.20), (0.012, 0.06, 0.20), paint(PAPER, "paint"), r=rot(0, 0, 4), faces={front: paint((150, 70, 52), "paint", [T(0, 0.0, 0.022, "АТЛАС ДОРОГ", LIGHT)])})


def build():
    n = "interior"
    shell_floor(n)
    shell_cover(n)
    shell_walls(n)
    shell_rear(n)
    shell_roof(n)
    seals(n)
    dash(n)
    controls(n)
    heater(n)
    seats(n)
    berth(n)
    roof_fittings(n)
    clutter(n)
    wheel("steering_wheel")
    door("door_l_in", 1)
    door("door_r_in", -1)


# ------------------------------------------------------------------ source model

# new nodes -> the node each rides on
NEW = {"interior": "body", "steering_wheel": "body", "door_l_in": "door_l", "door_r_in": "door_r", **{name: "body" for name in PIVOTS}}
FRAMES = {"interior": 0}


def wheel_pose():
    """Node pose of the steering wheel: hub at the origin, local +y up the column, local +z to the far side of the rim."""
    m = np.column_stack([np.cross(WHEEL_AXIS, WHEEL_FWD), WHEEL_AXIS, WHEEL_FWD])
    w = math.sqrt(max(0.0, 1 + m[0, 0] + m[1, 1] + m[2, 2])) / 2
    q = [(m[2, 1] - m[1, 2]) / (4 * w), (m[0, 2] - m[2, 0]) / (4 * w), (m[1, 0] - m[0, 1]) / (4 * w), w]
    return [float(v) for v in WHEEL_C], [float(v) for v in q]


def source_files(work):
    """The source model with the interior's material (on the truck's own sheet) and the nodes the new meshes go in."""
    os.makedirs(work, exist_ok=True)
    out = {}
    for name, rel in zip(("source.glb", "paint.png"), VEHICLES[VEHICLE]):
        path = os.path.join(work, name)
        data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{rel}"], check=True, capture_output=True).stdout
        with open(path, "wb") as f:
            f.write(data)
        out[name] = path
    sys.path.insert(0, os.path.join(ROOT, "tools"))
    import glb
    doc, blob = glb.read(out["source.glb"])
    main = next(m for m in doc["materials"] if m["name"] == "kamaz4310")
    doc["materials"].append(dict(copy.deepcopy(main), name="interior_decor"))
    index = {node["name"]: i for i, node in enumerate(doc["nodes"])}
    holder = doc["meshes"][doc["nodes"][index["steeringWheelModel"]]["mesh"]]
    for name, parent in NEW.items():
        doc["meshes"].append(dict(copy.deepcopy(holder), name=name))
        node = {"name": name, "mesh": len(doc["meshes"]) - 1}
        if name == "steering_wheel":
            node["translation"], node["rotation"] = wheel_pose()
        elif name in PIVOTS:
            node["translation"] = [float(v) for v in PIVOTS[name]]
        doc["nodes"].append(node)
        doc["nodes"][index[parent]].setdefault("children", []).append(len(doc["nodes"]) - 1)
    glb.write(out["source.glb"], doc, blob)
    return out


# ------------------------------------------------------------------ the old blocks

def drawn(doc, blob):
    """{node: [(world points 3x3, uv 3x2, material name)]} of every drawn mesh, triangles in file order."""
    worlds = K.world_matrices(doc)
    out = {}
    for node in doc["nodes"]:
        name = node["name"]
        if "mesh" in node and name not in NEW and not name.startswith(("collider", "socket")):
            out[name] = K.triangles(doc, blob, worlds, name)
    return out


def blocks(tris):
    """The triangles of a mesh back in the blocks it was built from: runs that share at most eight corners."""
    out, run, seen = [], [], set()
    for k, (pts, _, _) in enumerate(tris):
        q = {tuple(np.round(p, 4)) for p in pts}
        if run and (len(seen | q) > 8 or not seen & q):
            out.append(run)
            run, seen = [], set()
        run.append(k)
        seen |= q
    return out + [run]


def old_cab(tris):
    """Triangles of the fittings the new cab replaces: seats, dash, floor, engine cover, lever, column, and the upper
    partition, behind which the berth lies."""
    gone = []
    for run in blocks(tris):
        pts = np.concatenate([tris[k][0] for k in run])
        (x0, y0, z0), (x1, y1, z1) = pts.min(0), pts.max(0)
        if x0 < -1.20 or x1 > 1.20 or z0 < 2.10 or z1 > 3.66 or y0 < 1.34:
            continue
        partition = z1 < 2.19 and y0 > 2.20
        fitting = z0 > 2.15 and y1 < 2.56 and not (y0 > 2.22 and z0 > 3.50)
        if partition or fitting:
            gone += run
    # the roof's rear corner blocks: their slanted undersides hung below the new lining
    foot = np.array([(1.021, 2.880, 2.172), (1.174, 2.880, 2.186), (1.167, 2.880, 2.438), (1.028, 2.957, 2.438)])
    for k, (pts, _, _) in enumerate(tris):
        if all(np.abs(foot - np.abs(p)).max(1).min() < 2e-3 for p in pts):
            gone.append(k)
    return gone


def surplus(tris):
    """Triangles of the tanker's cab that the 4310's does not have. The tanker's body holds the whole of that cab plus some 700
    faces more: a second, fixed pair of doors that stays in the doorways, and doubles of what is there already."""
    path = VEHICLES["kamaz4310"][0]
    data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{path}"], check=True, capture_output=True).stdout
    with tempfile.TemporaryDirectory() as folder:
        with open(os.path.join(folder, "other.glb"), "wb") as f:
            f.write(data)
        doc, blob = K.read_glb(os.path.join(folder, "other.glb"))
    key = lambda t: tuple(sorted(tuple(np.round(p, 3).tolist()) for p in t))
    cab = lambda t: t[:, 2].max() > 1.7 and t[:, 1].max() > 1.25
    left = collections.Counter(key(t) for t, _, _ in K.triangles(doc, blob, K.world_matrices(doc), "bodyModel"))
    out = []
    for k, (t, _, _) in enumerate(tris):
        if left[key(t)] > 0:
            left[key(t)] -= 1
        elif cab(t):
            out.append(k)
    missing = sum(n for t, n in left.items() if cab(np.array(t)))
    assert missing == 0, "%d faces of the 4310's cab are not in the tanker" % missing
    return out


def opened(doc, blob, name):
    """World matrix change of a door at the end of its clip."""
    index = {node["name"]: i for i, node in enumerate(doc["nodes"])}
    node = doc["nodes"][index[name]]
    pose = dict(node)
    for anim in doc["animations"]:
        for ch in anim["channels"]:
            if anim["name"] == name and ch["target"]["node"] == index[name]:
                pose[ch["target"]["path"]] = K.accessor(doc, blob, anim["samplers"][ch["sampler"]]["output"])[-1].tolist()

    def matrix(q):
        fake = {"nodes": [dict({k: v for k, v in q.items() if k in ("translation", "rotation", "scale")}, name="x")], "scenes": [{"nodes": [0]}]}
        return K.world_matrices(fake)["x"][1]

    return matrix(pose) @ np.linalg.inv(matrix(node))


DIRS = [norm((math.cos(k * 2.39996) * math.sqrt(1 - z * z), z, math.sin(k * 2.39996) * math.sqrt(1 - z * z)))
        for k, z in ((k, 1 - 2 * (k + 0.5) / 320) for k in range(320))]
VIEWS = [(x, y, z) for x in (-1.0, -0.55, 0.0, 0.55, 1.0) for y in (1.85, 2.25, 2.65) for z in (2.55, 2.85, 3.15)]
BED_VIEWS = [(x, y, z) for x in (-0.8, 0.0, 0.8) for y in (2.35, 2.95) for z in (-3.4, -2.2, -1.0, 0.3)]


def spots(t):
    """Points spread over a triangle, its corners nearly included."""
    n = int(min(7, max(2, math.ceil(max(np.linalg.norm(t - np.roll(t, 1, 0), axis=1)) / 0.12))))
    c = t.mean(0)
    return [c + (t[0] + (t[1] - t[0]) * a / n + (t[2] - t[0]) * b / n - c) * 0.97 for a in range(n + 1) for b in range(n + 1 - a)]


def lattice(parts, sheet):
    """{node: {triangle numbers}} cut out by the sheet's alpha (the tanker's ladder and walkway): they hide nothing."""
    import bpy
    image = bpy.data.images.load(sheet)
    w, h = image.size
    alpha = np.array(image.pixels[:], np.float32).reshape(h, w, 4)[::-1, :, 3]
    bpy.data.images.remove(image)
    bary = np.array([(a, b, 1 - a - b) for a in np.linspace(0.02, 0.96, 9) for b in np.linspace(0.02, 0.96, 9) if a + b <= 0.98])
    out = {}
    for node, tris in parts.items():
        for k, (_, uv, mat) in enumerate(tris):
            at = ((bary @ uv) % 1 * (w, h)).astype(int)
            if not mat.startswith("glass") and alpha[at[:, 1], at[:, 0]].min() < 0.5:
                out.setdefault(node, set()).add(k)
    return out


def unseen(doc, blob, parts, gone, open_work):
    """{node: [triangle numbers]} no one can see: not from outside (through the windows included), not from the cab or
    the bed, doors shut or open. Wheels turn and steer, so nothing but the wheel itself hides a wheel."""
    from mathutils import Vector
    from mathutils.bvhtree import BVHTree

    def tree_of(tris):
        verts = [Vector(p) for t in tris for p in t]
        return BVHTree.FromPolygons(verts, [(3 * i, 3 * i + 1, 3 * i + 2) for i in range(len(tris))], all_triangles=True)

    def fan(name):
        return [np.array((p["p"][0], p["p"][k], p["p"][k + 1])) for p in K.NODES[name] for k in range(1, len(p["p"]) - 1)]

    def moved(tris, m):
        return [t @ m[:3, :3].T + m[:3, 3] for t in tris]

    solid = {n: [t[0] for k, t in enumerate(tris)
                 if k not in gone.get(n, ()) and k not in open_work.get(n, ()) and not t[2].startswith("glass")] for n, tris in parts.items()}
    turns = {d: opened(doc, blob, d) for d in ("door_l", "door_r")}
    body = [n for n in parts if n in ("bodyModel",)]
    states = []
    for pose in (False, True):
        every = [t for n in body for t in solid[n]] + [t for n in NEW if not n.startswith("door") for t in fan(n)]
        for d in turns:
            m = turns[d] if pose else np.eye(4)
            every += moved(solid[d] + fan(d + "_in"), m)
        states.append((tree_of(every), {d: (turns[d] if pose else np.eye(4)) for d in turns}))
    wheels = {}
    for n in parts:
        if "WheelModel" in n and n != "steeringWheelModel":
            wheels.setdefault(wheel_of(doc, n), []).append(n)
    rays = [Vector(d) for d in DIRS]
    eyes = [np.array(v) for v in VIEWS + (BED_VIEWS if VEHICLES[VEHICLE][2] else [])]
    out, total = {}, 0

    def seen(tree, t, inside):
        n = np.cross(t[1] - t[0], t[2] - t[0])
        size = np.linalg.norm(n)
        if size < 1e-8:
            return False
        n = n / size
        sides = [(sg, [r for r in rays if sg * np.dot(n, r) > 0.03]) for sg in (1, -1)]
        for p in spots(t):
            for sg, half in sides:
                q = p + n * sg * 0.0012
                o = Vector(q)
                for r in half:
                    if tree.ray_cast(o, r)[0] is None:
                        return True
                for e in eyes if inside else ():
                    d = e - q
                    far = float(np.linalg.norm(d))
                    if sg * np.dot(d, n) > 0 and tree.ray_cast(o, Vector(d / far), far)[0] is None:
                        return True
        return False

    for node, tris in parts.items():
        group = next((w for w, names in wheels.items() if node in names), None)
        if node == "steeringWheelModel":
            out[node] = list(range(len(tris)))
            continue
        if group:
            trees = [(tree_of([t for m in wheels[group] for t in solid[m]]), {})]
        else:
            trees = states
        drop = []
        for k, (t, _, mat) in enumerate(tris):
            if mat.startswith("glass") or k in gone.get(node, ()):
                drop.append(k)
                continue
            for tree, pose in trees:
                m = pose.get(node, np.eye(4))
                if seen(tree, t @ m[:3, :3].T + m[:3, 3], not group):
                    break
            else:
                drop.append(k)
        out[node] = drop
        total += len(drop)
    print("source triangles", sum(map(len, parts.values())), "dropped", total + len(parts["steeringWheelModel"]),
          "of which the old cab", sum(map(len, gone.values())))
    return out


def wheel_of(doc, name):
    index = next(i for i, node in enumerate(doc["nodes"]) if node["name"] == name)
    return next(node["name"] for node in doc["nodes"] if index in node.get("children", []))


class Below(K.MaxRects):
    """The atlas packer, kept off the rows the exterior uses."""

    def __init__(self, free):
        super().__init__([(0, TOP, K.SIZE, K.SIZE - TOP)])


def main(work, vehicle="kamaz4310"):
    global VEHICLE
    VEHICLE = vehicle
    files = source_files(work)
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    K.FRAME_OF.update(FRAMES)
    K.MaxRects = Below
    UNDER.clear()
    SCREEN.clear()

    build()

    doc, blob = K.read_glb(files["source.glb"])
    parts = drawn(doc, blob)
    extra = set(surplus(parts["bodyModel"])) if VEHICLE != "kamaz4310" else set()
    kept = [k for k in range(len(parts["bodyModel"])) if k not in extra]
    old = [kept[k] for k in old_cab([parts["bodyModel"][k] for k in kept])]
    print("surplus cab faces", len(extra), "old fittings", len(old))
    gone = {"bodyModel": extra | set(old)}
    cut = lattice(parts, files["paint.png"])
    print("cut-out triangles", {n: len(v) for n, v in cut.items()})
    dropped = unseen(doc, blob, parts, gone, cut)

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
            base = len(pos)
            pos += list(p["p"])
            nrm += list(p["n"])
            uv += [(a / K.SIZE, b / K.SIZE) for a, b in px]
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
    print("triangles", counts, "total", sum(counts.values()))
    by = {}
    for name in NODES:
        for c in arrays[name + "|c"]:
            a = K.PARTS[int(c)]["asm"]
            by[a] = by.get(a, 0) + 1
    print("by assembly", dict(sorted(by.items(), key=lambda kv: -kv[1])))
    with open(os.path.join(work, "parts.json"), "w") as f:
        json.dump(K.PARTS, f)
    with open(os.path.join(work, "outer.json"), "w") as f:
        json.dump({"vehicle": VEHICLE, "under": UNDER, "drop": dropped, "screen": SCREEN}, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": list(islands.values())}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "kamaz_interior"), *args[1:2])

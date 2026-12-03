"""Merkava crew compartment: interior_hull / interior_turret / interior_breech / interior_screens, the hatch and rear door
insides rebuilt, a clean inner shell (turret room, hull ceiling) in place of the patched armour backing, of which only the
bits inside openings stay (body_back, turret_back), one atlas layout + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/interior_merkava.py" -- <work dir>
    python tools/internal/interior_merkava_paint.py <work dir>

Source = the model and textures of commit SOURCE (before the rebuild), so a rerun does not stack on its own output.
Frame: pack (x port, y up, z forward). The geometry kit, atlas packing and AO bake come from interior_m1a2.py.
Writes <work>/mesh.npz, layout.json, parts.json, outer.json (armour backing that shows outside), ao.png.
"""
import json
import math
import os
import subprocess
import sys

import bpy
import numpy as np
from mathutils import Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
from interior_m1a2 import (area_of, BLACKP, DIRS, DSTEEL, DSTEELP, REDP, RUBBER, SAMPLES, STEEL, STEELP, Layer, R, T, arc,  # noqa: E402
                           asm, basis, bolts, box, bvh, clip, corners, cyl, disc, edgebolts, emit, face, frame_from,
                           island, keep, keys, knob, lamp, newell, norm, normals_of, paint, panel, punch, rot, stencil,
                           sticker, switch, dial, triangles, tube, v3, world_matrices)

ROOT = K.ROOT
PACK = K.PACK
SOURCE = "4e109b37"

# ------------------------------------------------------------------ colours (sRGB)

WHITE = (204, 207, 193)
OFF = (180, 186, 168)
SAGE = (121, 131, 104)
DSAGE = (86, 94, 73)
FLOOR = (94, 96, 86)
CUSHION = (104, 78, 55)
CANVAS = (152, 134, 98)
AMMO = (96, 101, 68)
BREECH = (84, 90, 70)
GUARD = (122, 126, 110)
ALU = (160, 157, 145)
RED = (168, 40, 30)
YELLOW = (222, 180, 40)
INK = (30, 28, 24)
LIGHT = (228, 224, 210)
BLUEGREY = (78, 90, 102)
LCD = (22, 44, 26)
GREEN, AMBER, REDL = K.GREEN, K.AMBER, K.REDL


def white(d=None, **kw):
    return paint(WHITE, "paint", d, **kw)


def off(d=None, **kw):
    return paint(OFF, "paint", d, **kw)


def sage(d=None, **kw):
    return paint(SAGE, "paint", d, **kw)


def dsage(d=None, **kw):
    return paint(DSAGE, "paint", d, **kw)


def floorp(d=None, **kw):
    return paint(FLOOR, "floor", d, **kw)


def cushion(d=None):
    return paint(CUSHION, "canvas", d or [])


def seat_face(w, h):
    """Stitched cushion panel."""
    return cushion([R(0, 0, w - 0.07, h - 0.07, (72, 52, 36), o=0, hollow=1), R(0, 0, w - 0.09, 0.012, (78, 57, 40))])


def seat_rear(w, h):
    """Pressed back plate of a seat, seen from behind."""
    return dsage([panel(0, 0, w * 0.7, h * 0.72), corners(0.028, 0.007)])


WHITEP, OFFP, SAGEP, DSAGEP = white(), off(), sage(), dsage()
CUSHIONP = cushion()
CANVASP = paint(CANVAS, "canvas")

# ------------------------------------------------------------------ measures

PIVOT_XZ = (0.0, 0.2)      # turret ring axis
REAR_X = 0.62              # the rear passengers' seats and sockets, either side of the door
CMDR_EYE = (-0.447, 2.4, -0.791)
GNR_EYE = (0.5, 2.25, -0.25)
BULKHEAD = -1.29           # turret rear wall: the ready magazine lies behind it
ARMOUR = {}


def reach(o, d, which="turret", default=None):
    """Distance from o along d to the source armour."""
    h = ARMOUR[which].ray_cast(Vector(o), Vector(d))
    return default if h[0] is None else h[3]


# The turret room is one clean shell just inside the armour: a cross-section at each station along the tank (floor
# edge, side foot, side top, the lower and upper step of the cheek plates, roof edge), the same both sides.
FRONT = 1.27               # turret front wall; the gun mount's recess runs on to GUN_END
GUN_X, GUN_Y0, GUN_Y1, GUN_END = 0.405, 1.696, 2.0, 1.58
ZS = [BULKHEAD, -0.92, -0.60, -0.57, -0.15, 0.25, 0.50, 0.70, 0.85, 1.00, 1.14, FRONT]
XA = [(-1.29, 1.058), (-0.56, 1.222), (0.50, 1.215), (0.70, 1.11), (1.00, 0.95), (1.27, 0.805)]     # upper step
XB = [(-1.29, 1.31), (-0.56, 1.475), (0.70, 1.475), (0.85, 1.40), (1.00, 1.315), (1.27, 1.165)]      # lower step
XF = [(-1.29, 0.90), (-0.92, 0.97), (-0.555, 1.07), (0.25, 1.06), (0.50, 0.99), (0.70, 0.92), (0.85, 0.89),
      (1.00, 0.87), (1.27, 0.82)]                                                                    # floor edge
SECTIONS = []


def along(table, z):
    return float(np.interp(z, *zip(*table)))


def ceiling(z):
    """Turret ceiling: flat aft, a step down ahead of the commander's cupola, then following the front roof plate."""
    if z <= -0.60:
        return 2.668
    if z <= -0.57:
        return 2.668 - (z + 0.60) / 0.03 * 0.036
    if z <= 0.25:
        return 2.632
    return (2.619 - 0.26 * z) / 0.966 - 0.014


def floor_at(z):
    """Turret floor: level with the front plates, higher only if the plate under the rear asks for it."""
    r = reach((0.0, 1.95, max(z, -1.2849)), (0, -1, 0), "plates") if z < 0.36 else None
    return 1.712 if r is None or r > 0.35 else max(1.712, 1.95 - r + 0.007)


def sections():
    """[station][i] = (|x|, y) for floor edge, side foot, side top, lower step, upper step, roof edge."""
    if SECTIONS:
        return SECTIONS
    for z in ZS:
        zq = min(max(z, -1.2849), 1.2699)
        xs = min(0.9 + reach((0.9 * k, 1.97, zq), (k, 0, 0), "plates") for k in (1, -1)) - 0.012
        xa, xb = along(XA, z), along(XB, z)

        def up(x, y):
            return min(y + reach((k * x, y, zq), (0, 1, 0), "plates") for k in (1, -1))

        foot = max(1.99 - reach((k * (xs - 0.006), 1.99, zq), (0, -1, 0), "plates") for k in (1, -1))
        SECTIONS.append([(along(XF, z), floor_at(z)), (xs, foot + 0.012), (xs, up(xs - 0.006, 1.99) - 0.036),
                         (xb, up(xb + 0.022, 2.05) - 0.034), (xa, up(xa + 0.022, 2.05) - 0.016),
                         (min(0.84, xa - 0.022), ceiling(z))])
    return SECTIONS


def section(z):
    sec = sections()
    z = min(max(z, ZS[0]), ZS[-1])
    k = min(max(int(np.searchsorted(ZS, z)) - 1, 0), len(ZS) - 2)
    f = (z - ZS[k]) / (ZS[k + 1] - ZS[k])
    return [(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f) for a, b in zip(sec[k], sec[k + 1])]


def roof(x, z):
    """Turret ceiling or sloped cheek lining above (x, z)."""
    sec = section(z)
    x = abs(x)
    if x <= sec[5][0]:
        return sec[5][1]
    for (x0, y0), (x1, y1) in zip(sec[5:1:-1], sec[4:1:-1]):
        if x <= x1:
            return y0 + (y1 - y0) * (x - x0) / max(x1 - x0, 1e-6)
    return sec[2][1]


def side(y, z, s):
    """|x| of the turret's side lining at height y."""
    sec = section(z)
    if y <= sec[1][1]:
        (x0, y0), (x1, y1) = sec[0], sec[1]
        return x0 + (x1 - x0) * max(0.0, y - y0) / max(y1 - y0, 1e-6)
    if y <= sec[2][1]:
        return sec[2][0]
    for (x0, y0), (x1, y1) in zip(sec[2:5], sec[3:6]):
        if y <= y1:
            return x0 + (x1 - x0) * (y - y0) / max(y1 - y0, 1e-6)
    return sec[5][0]


def deck(x, z):
    """Top of the turret floor, or of the lower side lining, under (x, z)."""
    (x0, y0), (x1, y1) = section(z)[:2]
    x = abs(x)
    return y0 if x <= x0 else y0 + (y1 - y0) * min(1.0, (x - x0) / (x1 - x0))


def hull_ceiling_y(z):
    if z < -1.42:
        return min(1.668, 1.731 + 0.029 * z - 0.012)
    return float(np.interp(z, [-1.42, 1.95, 2.45, 3.0, 3.45], [1.668, 1.668, 1.64, 1.52, 1.418]))


def quad(n, a, b, c, d, spec, toward):
    face(n, [a, b, c, d], spec, toward=toward)


def wall_x(n, x, y0, y1, z0, z1, spec, s):
    """Wall in a plane of constant x, front turned toward the middle of the tank (s = side of the wall)."""
    face(n, [(x, y0, z0), (x, y1, z0), (x, y1, z1), (x, y0, z1)], spec, toward=(x - s * 5, (y0 + y1) / 2, (z0 + z1) / 2))


def wall_z(n, z, x0, x1, y0, y1, spec, s):
    """Wall in a plane of constant z, front turned toward +z (s=1) or -z."""
    face(n, [(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)], spec, toward=((x0 + x1) / 2, (y0 + y1) / 2, z + 5 * s))


def plate(n, y, x0, x1, z0, z1, spec, up=True):
    face(n, [(x0, y, z0), (x1, y, z0), (x1, y, z1), (x0, y, z1)], spec,
         toward=((x0 + x1) / 2, y + (5 if up else -5), (z0 + z1) / 2))


def bottle(n, x, y0, y1, z, r, label="HALON", front=(1, 0, 0), sub="CO2"):
    """Standing extinguisher bottle with valve, handle and two straps."""
    cyl(n, (x, y0, z), (x, y1, z), r, paint(RED, "paint", [
        R(0, 0.0, r * 1.9, (y1 - y0) * 0.36, LIGHT), T(0, (y1 - y0) * 0.07, min(0.027, r * 0.4), label, RED),
        T(0, -(y1 - y0) * 0.1, min(0.025, r * 0.37), sub, INK)], density=1.9), n=12, front=front)
    cyl(n, (x, y1, z), (x, y1 + 0.04, z), r * 0.38, DSTEELP, n=8)
    box(n, (x, y1 + 0.052, z), (0.035, 0.025, 0.07), BLACKP, ch=0.007)
    for f in (0.2, 0.72):
        y = y0 + (y1 - y0) * f
        cyl(n, (x, y, z), (x, y + 0.026, z), r * 1.075, DSTEELP, n=12, caps=False)


def radio(n, c, s, face_key, title, readout):
    """Radio set: sage case, knobbed and lettered front on side face_key."""
    w = s[2] if face_key[1] == "x" else s[0]
    h = s[1]
    front = dsage([R(-w * 0.2, h * 0.14, w * 0.40, h * 0.26, LCD, o=1), T(-w * 0.2, h * 0.14, h * 0.12, readout, GREEN),
                   knob(w * 0.12, h * 0.15, 0.02), knob(w * 0.34, h * 0.15, 0.016), keys(-w * 0.14, -h * 0.2, w * 0.52, h * 0.22, 2, 5),
                   switch(w * 0.24, -h * 0.2), lamp(w * 0.37, -h * 0.2, GREEN), T(0, h * 0.39, 0.019, title, LIGHT),
                   corners(0.016, 0.005)], density=1.6)
    box(n, c, s, dsage(), ch=0.014, faces={face_key: front})


def display(n, c, w, h, axis_yaw, title):
    """Flat crew display facing -z turned by axis_yaw degrees."""
    m = rot(axis_yaw, 0, 0)
    box(n, c, (w, h, 0.07), paint(DSTEEL, "metal"), r=m, ch=0.012, faces={
        "-z": paint(DSTEEL, "metal", [R(0.0, 0.008, w - 0.075, h - 0.075, (30, 62, 44), o=1),
                                      T(-w * 0.1, h * 0.16, 0.022, title, GREEN), R(-w * 0.1, 0.0, w * 0.34, 0.007, GREEN),
                                      R(w * 0.14, -h * 0.08, 0.007, h * 0.3, GREEN), ["ring", w * 0.14, -h * 0.08, h * 0.13, 0.005, list(GREEN)],
                                      keys(0, -h / 2 + 0.021, w - 0.08, 0.018, 1, 6), corners(0.012, 0.004)], density=2.2)})


# ------------------------------------------------------------------ hull

def hull_floor(n):
    asm("shell_floor")
    zs = [-2.06, -1.25, -0.45, 0.35, 1.25]
    for k, (z0, z1) in enumerate(zip(zs, zs[1:])):
        d = [edgebolts(0.035, 0.22), ["scuff", 16]]
        if k == 0:
            d += [["tread", 0.0, 0.05, 0.62, 0.62]]
        if k == 2:
            d += [["ring", 0.0, 0.0, 0.31, 0.014, list(DSTEEL)], bolts([(0.35 * math.cos(a), 0.35 * math.sin(a))
                  for a in np.linspace(0, 6.28, 9)[:-1]])]
        half = 0.84
        x1 = half if k else 0.84
        plate(n, 0.42, -half, x1, max(z0, -1.97) if k == 0 else z0, z1, floorp(d, density=0.75))
    stencil(n, (0.0, 0.42, -0.62), (0, 1, 0), 0.4, 0.1, "ESCAPE", FLOOR, LIGHT)
    plate(n, 0.42, -0.34, 0.35, -2.033, -1.97, floorp([R(0, 0, 0.6, 0.02, DSTEEL)]))
    # driver's tunnel floor and the toe board
    plate(n, 0.42, 0.05, 0.84, 1.25, 3.0, floorp([edgebolts(0.035, 0.2), ["tread", 0.0, -0.1, 0.5, 1.1]], density=0.8))
    quad(n, (0.05, 0.42, 3.0), (0.84, 0.42, 3.0), (0.84, 0.512, 3.3), (0.05, 0.512, 3.3),
         floorp([["tread", 0, 0, 0.6, 0.2]]), (0.4, 3, 3.1))
    quad(n, (0.05, 0.512, 3.3), (0.84, 0.512, 3.3), (1.02, 0.612, 3.45), (0.05, 0.612, 3.45), floorp(), (0.4, 3, 3.2))
    # chamfered edges to the walls
    chamfer = paint((84, 86, 76), "floor", [edgebolts(0.025, 0.2, 0.007)], density=0.7)
    for z0, z1 in ((-1.97, -0.45), (-0.45, 1.25)):
        quad(n, (-1.02, 0.55, z0), (-0.84, 0.42, z0), (-0.84, 0.42, z1), (-1.02, 0.55, z1), chamfer, (0, 2, (z0 + z1) / 2))
    for z0, z1 in ((-1.97, -0.45), (-0.45, 1.25), (1.25, 3.0)):
        quad(n, (0.84, 0.42, z0), (1.02, 0.55, z0), (1.02, 0.55, z1), (0.84, 0.42, z1), chamfer, (0, 2, (z0 + z1) / 2))
    face(n, [(0.84, 0.42, 3.0), (1.02, 0.55, 3.0), (0.84, 0.512, 3.3)], chamfer, toward=(0, 3, 3.1))
    face(n, [(1.02, 0.55, 3.0), (1.02, 0.612, 3.45), (0.84, 0.512, 3.3)], chamfer, toward=(0, 3, 3.1))


def hull_walls(n):
    asm("shell_walls")

    def panelled(w, h, extra=()):
        return white([panel(0, -h * 0.08, w - 0.12, h * 0.62), edgebolts(0.03, 0.17), R(0, h / 2 - 0.07, w, 0.02, SAGE)]
                     + list(extra), density=0.8)

    for s in (1, -1):
        # rear compartment
        wall_x(n, s * 1.02, 0.55, 1.68, -1.97, -1.15, panelled(0.82, 1.13), s)
        # under the turret: the upper wall steps back into the sponson so the turret seats swing past
        end = 1.64 if s < 0 else 1.25
        for z0, z1 in ((-1.15, -0.35), (-0.35, 0.45), (0.45, 1.25)):
            wall_x(n, s * 1.02, 0.55, 1.25, z0, z1, panelled(0.8, 0.7), s)
            wall_x(n, s * 1.45, 1.25, 1.68, z0, z1, white([edgebolts(0.03, 0.2), R(0, -0.15, 0.8, 0.02, DSAGE)], density=0.7), s)
        plate(n, 1.25, s * 1.02, s * 1.45, -1.15, end, white([edgebolts(0.03, 0.22), ["scuff", 12]], density=0.7))
        wall_z(n, -1.15, s * 1.02, s * 1.45, 1.25, 1.68, white([corners(0.03)], density=0.8), 1)
        wall_z(n, end, s * 1.02, s * 1.45, 1.25, 1.68, white([corners(0.03)], density=0.8), -1)
    wall_x(n, -1.02, 0.55, 1.25, 1.25, 1.64, panelled(0.39, 0.7), -1)
    wall_x(n, -1.45, 1.25, 1.68, 1.25, 1.64, white([edgebolts(0.03, 0.2)], density=0.7), -1)
    # driver's port wall, following the glacis
    for z0, z1, t0, t1 in ((1.25, 1.95, 1.68, 1.68), (1.95, 2.45, 1.68, 1.64), (2.45, 3.0, 1.64, 1.52)):
        face(n, [(1.02, 0.55, z0), (1.02, t0, z0), (1.02, t1, z1), (1.02, 0.55, z1)],
             panelled(z1 - z0, 1.05), toward=(0, 1, (z0 + z1) / 2))
    face(n, [(1.02, 0.55, 3.0), (1.02, 1.52, 3.0), (1.02, 1.416, 3.45), (1.02, 0.612, 3.45)], white([edgebolts()]), toward=(0, 1, 3.2))
    # the engine side of the driver's tunnel
    for z0, z1, t0, t1, lo0, lo1 in ((1.25, 1.64, 1.25, 1.25, 0.42, 0.42), (1.64, 2.45, 1.68, 1.64, 0.42, 0.42),
                                     (2.45, 3.0, 1.64, 1.52, 0.42, 0.42), (3.0, 3.45, 1.52, 1.416, 0.42, 0.612)):
        face(n, [(0.05, lo0, z0), (0.05, t0, z0), (0.05, t1, z1), (0.05, lo1, z1)] + ([(0.05, 0.512, 3.3)] if z1 > 3.1 else []),
             white([panel(0, 0, (z1 - z0) - 0.1, 0.7), edgebolts(0.03, 0.17)], density=0.8), toward=(3, 1, (z0 + z1) / 2))
    wall_x(n, 0.05, 1.05, 1.25, 1.25, 1.64, white([edgebolts()], density=0.7), 1)
    # nose
    wall_z(n, 3.45, 0.05, 1.02, 0.612, 1.416, white([panel(0, 0, 0.8, 0.6), edgebolts()]), -1)

    # engine bulkhead, stepped back above the shelf
    face(n, [(-0.84, 0.42, 1.25), (0.05, 0.42, 1.25), (0.05, 1.05, 1.25), (-1.02, 1.05, 1.25), (-1.02, 0.55, 1.25)],
         white([edgebolts(0.04, 0.16), panel(-0.26, -0.02, 0.4, 0.46), panel(0.26, -0.02, 0.4, 0.46)]), toward=(0, 1, -5))
    plate(n, 1.05, -1.02, 0.05, 1.25, 1.64, floorp([edgebolts(0.03, 0.18), ["scuff", 10]]))
    wall_z(n, 1.64, -1.02, 0.05, 1.05, 1.68, white([edgebolts(0.035, 0.17), R(0, -0.2, 1.0, 0.02, SAGE)]), -1)
    stencil(n, (-0.5, 1.50, 1.64), (0, 0, -1), 0.56, 0.075, "ENGINE BAY")

    # rear wall either side of the door, and the stepped door frame behind it
    for x0, x1 in ((-1.02, -0.34), (0.35, 1.02)):
        wall_z(n, -1.97, x0, x1, 0.55, 1.68, white([edgebolts(0.035, 0.16), panel(0, 0.1, 0.5, 0.6)]), 1)
    face(n, [(-1.02, 0.55, -1.97), (-0.84, 0.42, -1.97), (-0.34, 0.42, -1.97), (-0.34, 0.55, -1.97)], OFFP, toward=(0, 1, 5))
    face(n, [(0.35, 0.55, -1.97), (0.35, 0.42, -1.97), (0.84, 0.42, -1.97), (1.02, 0.55, -1.97)], OFFP, toward=(0, 1, 5))
    wall_z(n, -1.97, -0.34, 0.35, 1.63, 1.68, OFFP, 1)
    outer = [(-0.34, 0.42, -1.97), (0.35, 0.42, -1.97), (0.35, 1.63, -1.97), (-0.34, 1.63, -1.97)]
    inner = [(-0.295, 0.585, -2.02), (0.303, 0.585, -2.02), (0.303, 1.553, -2.02), (-0.295, 1.553, -2.02)]
    for i in range(4):
        j = (i + 1) % 4
        quad(n, outer[i], outer[j], inner[j], inner[i], sage([edgebolts(0.012, 0.16, 0.004)], density=1.2), (0.0, 1.05, -1.0))
    for i in range(4):
        a, b = inner[i], inner[(i + 1) % 4]
        quad(n, a, b, (b[0], b[1], -2.056), (a[0], a[1], -2.056), dsage(density=0.7), (0.0, 1.07, -2.04))
    stencil(n, (0.69, 1.50, -1.97), (0, 0, 1), 0.36, 0.062, "REAR HATCH")


def ready_rounds(n):
    """120 mm rounds standing along the engine bulkhead."""
    asm("ready_rounds")
    case = paint(AMMO, "paint", [R(0, 0.12, 0.4, 0.03, YELLOW), R(0, -0.18, 0.4, 0.012, LIGHT)], density=1.3)
    brass = paint((156, 128, 72), "metal")
    xs = [-0.86 + 0.155 * k for k in range(6)]
    for k, x in enumerate(xs):
        z = 1.163
        cyl(n, (x, 0.418, z), (x, 0.47, z), 0.071, brass, n=10)
        cyl(n, (x, 0.47, z), (x, 0.93, z), 0.062, case, n=10, caps=False)
        cyl(n, (x, 0.93, z), (x, 1.04, z), 0.062, paint(DSTEEL, "metal"), n=10, r1=0.036)
        cyl(n, (x, 1.04, z), (x, 1.17, z), 0.036, paint((60, 62, 58) if k < 3 else AMMO, "metal"), n=8, r1=0.008)
    for y in (0.56, 0.86):
        tube(n, [(-0.95, y, 1.25), (-0.95, y, 1.088), (xs[-1] + 0.09, y, 1.088), (xs[-1] + 0.09, y, 1.25)], 0.012, DSTEELP)
    stencil(n, (-0.5, 1.30, 1.64), (0, 0, -1), 0.56, 0.06, "READY RACK")


def hull_fittings(n):
    # starboard wall under the turret: batteries, filter unit, lines
    asm("batteries")
    for z in (-0.86, -0.38):
        box(n, (-0.945, 0.69, z), (0.15, 0.30, 0.40), sage(), ch=0.016, faces={
            "+x": sage([corners(0.022), T(0, 0.095, 0.036, "BATTERY 24V", LIGHT), ["vents", 0, -0.035, 0.3, 0.1, 5],
                        sticker(0.07, -0.108, 0.2, 0.068, "DANGER", "ACID", YELLOW)], density=1.8),
            "+y": sage([panel(0, 0, 0.09, 0.3), bolts([(0, -0.13), (0, 0.13)], 0.012)])})
        box(n, (-0.945, 0.52, z), (0.15, 0.045, 0.36), DSTEELP)
    for z, c in ((-0.94, RED), (-0.30, INK)):
        tube(n, [(-0.93, 0.84, z), (-0.94, 0.92, z), (-1.0, 0.97, z + 0.04), (-1.025, 0.98, z + 0.12)], 0.015, paint(c, "rubber"))
    asm("nbc")
    cyl(n, (-0.905, 0.645, 0.42), (-0.905, 0.645, 0.88), 0.11, sage(density=0.9), n=14, axial=True, front=(1, 0.4, 0),
        cap0=sage([["ring", 0, 0, 0.082, 0.012, list(DSTEEL)]]), cap1=sage([["ring", 0, 0, 0.082, 0.012, list(DSTEEL)]]))
    for z in (0.47, 0.80):
        cyl(n, (-0.905, 0.645, z), (-0.905, 0.645, z + 0.035), 0.119, DSTEELP, n=14, caps=False)
        box(n, (-0.985, 0.645, z + 0.018), (0.09, 0.05, 0.035), DSTEELP)
    tube(n, [(-0.905, 0.66, 0.87), (-0.91, 0.76, 0.96), (-0.96, 0.87, 1.02), (-1.025, 0.92, 1.06)], 0.042,
         paint((52, 66, 50), "rubber", [["bands", 0.025]]), n=9)
    box(n, (-0.975, 0.875, 0.62), (0.095, 0.24, 0.30), off(), ch=0.012, faces={
        "+x": off([T(0, 0.075, 0.033, "NBC SYSTEM"), dial(-0.07, -0.01, 0.036, 0.6), lamp(0.02, 0.0, GREEN), lamp(0.06, 0.0, GREEN),
                   lamp(0.1, 0.0, AMBER), switch(0.03, -0.065), switch(0.085, -0.065), corners(0.014, 0.004)], density=1.7)})
    asm("lines")
    for y, r, c in ((1.15, 0.012, STEEL), (1.184, 0.009, RUBBER), (1.214, 0.009, YELLOW)):
        tube(n, [(-1.025, y, -1.14), (-0.995, y, -1.10), (-0.995, y, 0.95), (-1.025, y, 0.99)], r, paint(c, "metal"))

    # port wall under the turret: extinguishers, hydraulics, power box
    asm("hull_halon")
    for z in (-0.10, 0.09):
        bottle(n, 0.935, 0.55, 0.92, z, 0.068, "HALON", (-1, 0, 0), "ENGINE")
        tube(n, [(0.935, 0.975, z), (0.955, 1.10, z + 0.02), (1.025, 1.155, z + 0.02)], 0.01, BLACKP)
    box(n, (0.985, 0.56, -0.005), (0.075, 0.04, 0.34), DSTEELP)
    asm("hydraulics")
    box(n, (0.955, 0.79, 0.66), (0.135, 0.33, 0.44), off(), ch=0.016, faces={
        "-x": off([T(0, 0.115, 0.038, "HYDRAULIC POWER"), dial(-0.11, 0.01, 0.045, 0.62), dial(0.01, 0.01, 0.045, 0.4),
                   R(0.13, 0.01, 0.07, 0.07, YELLOW, o=1), switch(0.13, 0.01, 0.03), sticker(0.0, -0.095, 0.3, 0.075, "CAUTION", "HIGH PRESSURE"),
                   corners(0.02)], density=1.5),
        "-z": off([knob(0, 0.06, 0.025), knob(0, -0.05, 0.02), corners(0.016)])})
    for z in (0.54, 0.62, 0.70):
        tube(n, [(0.95, 0.955, z), (0.96, 1.08, z), (0.99, 1.14, z), (1.025, 1.155, z)], 0.012, BLACKP)
    # ammunition locker under the turret, clear of the rear seats and the loader's legs
    asm("hull_ammo")
    box(n, (0.925, 0.835, -0.955), (0.19, 0.57, 0.33), paint(AMMO, "paint"), ch=0.014, faces={
        "-z": paint(AMMO, "paint", [T(0, 0.17, 0.034, "AMMO", LIGHT), T(0, 0.11, 0.026, "120MM", LIGHT),
                                    ["stripes", 0, -0.22, 0.16, 0.045, list(YELLOW), list(INK)], corners(0.016, 0.006)], density=1.3),
        "+y": paint(AMMO, "paint", [panel(0, 0, 0.12, 0.22)])})
    for z in (-1.03, -0.88):
        for row in range(4):
            y = 0.64 + 0.13 * row
            cyl(n, (0.832, y, z), (0.797, y, z), 0.043, paint((150, 132, 88), "metal"), n=10,
                cap1=paint((150, 132, 88), "metal", [["ring", 0, 0, 0.028, 0.006, list(DSTEEL)], ["ring", 0, 0, 0.008, 0.008, list(RED)]],
                           density=1.8))
    for y in (0.705, 0.965):
        tube(n, [(0.832, y, -1.10), (0.782, y, -1.10), (0.782, y, -0.81), (0.832, y, -0.81)], 0.009, DSTEELP)
    asm("port_lines")
    for y, r, c in ((1.155, 0.012, STEEL), (1.21, 0.009, RUBBER)):
        tube(n, [(1.025, y, -1.12), (0.995, y, -1.08), (0.995, y, 0.98), (1.025, y, 1.02)], r, paint(c, "metal"))

    # slip ring in the middle of the floor
    asm("slip_ring")
    cyl(n, (0, 0.418, 0.2), (0, 0.50, 0.2), 0.15, DSAGEP, n=18,
        cap1=dsage([bolts([(0.12 * math.cos(a), 0.12 * math.sin(a)) for a in np.linspace(0, 6.28, 9)[:-1]], 0.009)]))
    cyl(n, (0, 0.50, 0.2), (0, 0.62, 0.2), 0.085, paint(STEEL, "metal", [["bands", 0.03]]), n=14)
    cyl(n, (0, 0.62, 0.2), (0, 0.655, 0.2), 0.05, BLACKP, n=10)
    tube(n, [(-0.07, 0.56, 0.2), (-0.22, 0.52, 0.12), (-0.36, 0.44, 0.0), (-0.40, 0.419, -0.1)], 0.018, BLACKP)


def rear_compartment(n):
    asm("rear_stowage")
    box(n, (0.955, 1.33, -1.60), (0.11, 0.236, 0.48), CANVASP, ch=0.045, faces={
        "-x": paint(CANVAS, "canvas", [R(-0.14, 0, 0.026, 0.24, (112, 98, 70)), R(0.14, 0, 0.026, 0.24, (112, 98, 70)), T(0, 0, 0.036, "MEDICAL"),
                                       ["cross", 0.0, -0.06, 0.05, 0.05]])})
    for z in (-1.47, -1.72):
        box(n, (-0.955, 1.37, z), (0.11, 0.316, 0.21), sage(), ch=0.025, faces={
            "+x": sage([["cross", 0, -0.02, 0.09, 0.2], T(0, 0.11, 0.028, "WATER", LIGHT)])})
        box(n, (-0.955, 1.545, z), (0.045, 0.045, 0.07), DSTEELP)
    tube(n, [(-0.89, 1.38, -1.35), (-0.89, 1.38, -1.84), (-1.025, 1.38, -1.84)], 0.01, DSTEELP)
    tube(n, [(-0.89, 1.38, -1.35), (-1.025, 1.38, -1.35)], 0.01, DSTEELP)

    # the two troop seats stand well to the sides, clear of the rear door
    asm("rear_seats")
    for s in (1, -1):
        x = s * REAR_X
        box(n, (x, 0.462, -1.575), (0.40, 0.055, 0.45), CUSHIONP, ch=0.024, faces={"+y": seat_face(0.40, 0.45)})
        box(n, (x, 0.432, -1.575), (0.38, 0.026, 0.43), DSAGEP)
        box(n, (x, 0.775, -1.785), (0.40, 0.55, 0.095), CUSHIONP, ch=0.034, faces={
            "+z": cushion([R(-0.09, 0.04, 0.042, 0.44, (46, 44, 36)), R(0.09, 0.04, 0.042, 0.44, (46, 44, 36)),
                           R(0, -0.13, 0.24, 0.04, (46, 44, 36)), R(0, -0.13, 0.06, 0.055, DSTEEL, o=1)])})
        box(n, (x, 1.125, -1.825), (0.24, 0.13, 0.07), CUSHIONP, ch=0.028)
        for dx in (-0.08, 0.08):
            tube(n, [(x + dx, 1.03, -1.81), (x + dx, 1.09, -1.835)], 0.01, STEELP)
        for y in (0.58, 0.97):
            for off_ in (-0.09, 0.09):
                tube(n, [(x + off_, y, -1.82), (x + off_, y, -1.972)], 0.018, DSTEELP)
    asm("rear_wall")
    box(n, (-0.50, 1.33, -1.94), (0.22, 0.17, 0.065), paint(DSTEEL, "metal"), ch=0.012, faces={
        "+z": paint(DSTEEL, "metal", [knob(-0.055, 0.025, 0.022), knob(0.025, 0.025, 0.015), lamp(0.075, 0.025, GREEN),
                                      keys(0, -0.035, 0.17, 0.035, 1, 4), T(0, -0.067, 0.019, "INTERCOM", LIGHT), corners(0.012, 0.004)], density=1.9)})
    bottle(n, 0.915, 1.12, 1.42, -1.897, 0.058, "HALON", (0, 0, 1))
    box(n, (0.915, 1.27, -1.955), (0.09, 0.22, 0.035), DSTEELP)
    box(n, (0.48, 1.34, -1.945), (0.20, 0.15, 0.056), off(), ch=0.012, faces={
        "+z": off([["cross", 0, 0.012, 0.075, 0.075], T(0, -0.052, 0.022, "FIRST AID", RED), corners(0.012, 0.004)], density=1.6)})

    asm("rear_ceiling")
    for x in (0.20, -0.20):
        ends = [hull_ceiling_y(z) for z in (-1.88, -1.49)]
        tube(n, [(x, ends[0], -1.88), (x, 1.605, -1.85), (x, 1.605, -1.52), (x, ends[1], -1.49)], 0.014, BLACKP, n=7)
        for y, z in zip(ends, (-1.88, -1.49)):
            box(n, (x, y - 0.007, z), (0.045, 0.016, 0.045), STEELP)
    box(n, (0.0, hull_ceiling_y(-1.72) - 0.018, -1.72), (0.19, 0.04, 0.12), off([corners(0.012, 0.004)]), ch=0.01)
    cyl(n, (0.0, 1.631, -1.72), (0.0, 1.608, -1.72), 0.035, paint((196, 214, 196), "glass"), n=10, r1=0.024)
    for x in (0.96, -0.96):
        tube(n, [(x, hull_ceiling_y(z) - 0.012, z) for z in (-1.955, -1.72, -1.42, -1.20)], 0.014, WHITEP, n=6)


def driver(n):
    asm("driver_seat")
    box(n, (0.60, 0.438, 2.03), (0.42, 0.05, 0.40), CUSHIONP, ch=0.022, faces={"+y": seat_face(0.42, 0.40)})
    box(n, (0.60, 0.675, 1.785), (0.44, 0.50, 0.10), CUSHIONP, ch=0.036, r=rot(0, -6, 0), faces={
        "+z": seat_face(0.44, 0.50), "-z": seat_rear(0.44, 0.50)})
    box(n, (0.60, 1.045, 1.735), (0.25, 0.15, 0.075), CUSHIONP, ch=0.028)
    for s in (1, -1):
        tube(n, [(0.60 + s * 0.17, 0.416, 2.19), (0.60 + s * 0.17, 0.416, 1.76), (0.60 + s * 0.17, 0.62, 1.735),
                 (0.60 + s * 0.08, 0.99, 1.72)], 0.017, STEELP)
    tube(n, [(0.77, 0.44, 1.86), (0.875, 0.52, 1.84)], 0.012, STEELP)
    box(n, (0.882, 0.535, 1.837), (0.038, 0.038, 0.05), REDP, ch=0.012)

    asm("steering")
    tube(n, [(0.60, 0.462, 3.13), (0.60, 0.74, 2.90), (0.60, 0.935, 2.63)], 0.027, SAGEP, n=8)
    box(n, (0.60, 0.465, 3.13), (0.14, 0.07, 0.12), off([corners(0.015, 0.005)]), r=rot(0, -17, 0))
    box(n, (0.60, 0.945, 2.62), (0.17, 0.09, 0.10), off(), ch=0.016, faces={
        "-z": off([lamp(-0.05, 0.01, REDL, 0.012), T(0.025, 0.01, 0.027, "STEER"), corners(0.012, 0.004)], density=1.8)})
    for s in (1, -1):
        tube(n, [(0.60 + s * 0.08, 0.945, 2.62), (0.60 + s * 0.30, 0.945, 2.61)], 0.017, STEELP, n=8)
        tube(n, [(0.60 + s * 0.30, 0.945, 2.61), (0.60 + s * 0.355, 0.96, 2.585), (0.60 + s * 0.37, 1.06, 2.555)], 0.027,
             paint(RUBBER, "rubber", [["bands", 0.015]]), n=8)
        box(n, (0.60 + s * 0.37, 1.075, 2.552), (0.045, 0.035, 0.045), REDP if s < 0 else BLACKP, ch=0.012)

    asm("pedals")
    for x, w in ((0.44, 0.14), (0.77, 0.11)):
        box(n, (x, 0.545, 3.04), (w, 0.028, 0.16), STEELP, r=rot(0, -46, 0), ch=0.008,
            faces={"+y": paint(STEEL, "metal", [["ribs", 5]])})
        tube(n, [(x, 0.54, 3.055), (x, 0.47, 3.14)], 0.016, DSTEELP)

    asm("driver_panel")
    m = rot(0, -14, 0)
    box(n, (0.52, 1.175, 2.825), (0.58, 0.25, 0.10), off(), r=m, ch=0.016, faces={
        "-z": off([R(0, 0, 0.545, 0.215, BLUEGREY, o=1), dial(-0.2, 0.025, 0.056, 0.25), dial(-0.07, 0.025, 0.056, 0.7),
                   R(0.1, 0.035, 0.16, 0.095, LCD, o=1), T(0.1, 0.057, 0.025, "ENG OK", GREEN), T(0.1, 0.018, 0.025, "42 KPH", GREEN),
                   lamp(0.215, 0.07, GREEN), lamp(0.215, 0.035, AMBER), lamp(0.215, 0.0, REDL), switch(-0.215, -0.07),
                   switch(-0.16, -0.07), switch(-0.105, -0.07), switch(-0.05, -0.07), keys(0.09, -0.07, 0.17, 0.035, 1, 5),
                   knob(0.225, -0.07, 0.019), T(0.1, 0.097, 0.019, "DRIVER", LIGHT)], density=1.9),
        "+z": off([edgebolts()])})
    for x in (0.28, 0.76):
        tube(n, [(x, 1.18, 2.87), (x, 1.2, 3.1), (x, hull_ceiling_y(3.13) - 0.002, 3.13)], 0.018, SAGEP)

    asm("driver_wall")
    box(n, (0.985, 1.30, 2.90), (0.075, 0.27, 0.32), off(), ch=0.012, faces={
        "-x": off([T(0, 0.115, 0.03, "MASTER POWER"), R(-0.07, 0.035, 0.07, 0.07, YELLOW, o=1), switch(-0.07, 0.035, 0.034),
                   knob(0.055, 0.035, 0.028), keys(0, -0.055, 0.27, 0.05, 2, 6), lamp(-0.1, -0.11, GREEN), lamp(-0.05, -0.11, GREEN),
                   lamp(0.0, -0.11, REDL), corners(0.016, 0.005)], density=1.7)})
    bottle(n, 0.935, 0.55, 0.92, 1.42, 0.068, "HALON", (-1, 0, 0), "CREW")
    box(n, (0.99, 0.62, 1.42), (0.062, 0.12, 0.05), DSTEELP)
    for y, r, c in ((0.60, 0.012, STEEL), (0.65, 0.009, RUBBER), (0.70, 0.009, YELLOW)):
        tube(n, [(1.025, y, 1.54), (0.99, y, 1.60), (0.99, y, 2.72), (1.025, y, 2.80)], r, paint(c, "metal"))
    asm("tool_roll")
    box(n, (0.965, 1.28, 1.52), (0.11, 0.22, 0.34), CANVASP, ch=0.045, faces={
        "-x": paint(CANVAS, "canvas", [R(-0.09, 0, 0.026, 0.22, (112, 98, 70)), R(0.09, 0, 0.026, 0.22, (112, 98, 70)),
                                       T(0, -0.035, 0.03, "TOOLS")])})

    asm("firewall_side")
    box(n, (0.07, 0.62, 2.0), (0.045, 0.30, 0.62), sage(), ch=0.01, faces={
        "+x": sage([edgebolts(0.025, 0.12), T(0, 0.09, 0.04, "ENGINE ACCESS", LIGHT), panel(0, -0.015, 0.5, 0.09),
                    sticker(0, -0.095, 0.32, 0.07, "DANGER", "HOT SURFACE", RED)], density=1.3)})
    box(n, (0.09, 1.05, 2.86), (0.085, 0.24, 0.30), off(), ch=0.012, faces={
        "+x": off([T(0, 0.085, 0.032, "FUSES"), keys(0, -0.015, 0.23, 0.11, 3, 5), corners(0.015, 0.004)], density=1.6)})
    for y in (1.36, 1.41):
        tube(n, [(0.046, y, 1.66), (0.082, y, 1.72), (0.082, y, 2.52), (0.046, y, 2.60)], 0.012, BLACKP if y < 1.4 else STEELP)
    asm("driver_lamp")
    box(n, (0.27, 1.648, 1.72), (0.16, 0.045, 0.10), off([corners(0.012, 0.004)]), ch=0.01)
    cyl(n, (0.27, 1.626, 1.72), (0.27, 1.601, 1.72), 0.033, paint((196, 214, 196), "glass"), n=10, r1=0.023)


def hull_ceiling(n, rim):
    """Roof lining of the whole hull compartment, open round the turret ring and the driver's hatch."""
    asm("shell_roof")
    y = hull_ceiling_y
    polys = []

    def sheet(x0, x1, z0, z1):
        return [v3((x0, y(z0), z0)), v3((x1, y(z0), z0)), v3((x1, y(z1), z1)), v3((x0, y(z1), z1))]

    polys.append(sheet(-1.02, 1.02, -1.98, -1.42))
    polys.append(sheet(-1.02, 1.02, -1.42, -1.15))
    for z0, z1 in ((-1.15, -0.35), (-0.35, 0.45), (0.45, 1.25)):
        for x0, x1 in ((-1.46, -0.5), (-0.5, 0.5), (0.5, 1.46)):
            polys += punch(sheet(x0, x1, z0, z1), PIVOT_XZ, 0.975, 56)
    polys.append(sheet(-1.46, 0.05, 1.25, 1.64))
    polys.append(sheet(0.05, 1.04, 1.25, 1.70))
    polys.append(sheet(0.05, 1.04, 2.45, 3.0))
    polys.append(sheet(0.05, 1.04, 3.0, 3.46))
    # round the driver's hatch: from its outline out to a rectangle
    centre = np.array((0.80, 2.06))
    ring = sorted(rim, key=lambda p: math.atan2(p[2] - centre[1], p[0] - centre[0]))
    edge = [centre + (d := np.array((p[0], p[2])) - centre) * (1 + 0.006 / np.linalg.norm(d)) for p in ring]
    x0, x1, z0, z1 = 0.05, 1.06, 1.70, 2.45

    def onto(p):
        d = p - centre
        t = min(((x1 if d[0] > 0 else x0) - centre[0]) / d[0] if abs(d[0]) > 1e-9 else 1e9,
                ((z1 if d[1] > 0 else z0) - centre[1]) / d[1] if abs(d[1]) > 1e-9 else 1e9)
        return centre + d * t

    corners_ = [np.array(c) for c in ((x1, z1), (x0, z1), (x0, z0), (x1, z0))]
    turn = lambda p: math.atan2(p[1] - centre[1], p[0] - centre[0]) % (2 * math.pi)
    for i, a in enumerate(edge):
        b = edge[(i + 1) % len(edge)]
        pa, pb = onto(a), onto(b)
        span = (turn(pb) - turn(pa)) % (2 * math.pi)
        between = sorted((c for c in corners_ if 0 < (turn(c) - turn(pa)) % (2 * math.pi) < span),
                         key=lambda c: (turn(c) - turn(pa)) % (2 * math.pi))
        outline = [a, b, pb] + between[::-1] + [pa]
        for k in range(1, len(outline) - 1):
            polys.append([v3((p[0], y(p[1]), p[1])) for p in (outline[0], outline[k], outline[k + 1])])
    down = [p if newell(p)[1] < 0 else p[::-1] for p in polys if np.linalg.norm(newell(p)) > 1e-7]
    group(n, down, "roof")

    # the hatch well: a short collar just outside the lid's own rim, its foot a frame passing under the lid's lining
    asm("shell_well")
    isl = island(off(density=0.8, seam=True), (np.zeros(3), np.zeros(3)))
    low, run = 1.636, 0.0
    for i, a in enumerate(edge):
        b = edge[(i + 1) % len(edge)]
        step = float(np.linalg.norm(b - a))
        inner, wide = ([centre + (p - centre) * (1 + k / np.linalg.norm(p - centre)) for p in (a, b)] for k in (-0.024, 0.008))
        pts = [v3((a[0], low, a[1])), v3((b[0], low, b[1])), v3((b[0], y(b[1]) + 0.001, b[1])), v3((a[0], y(a[1]) + 0.001, a[1]))]
        uv = [(run, 0), (run + step, 0), (run + step, pts[2][1] - low), (run, pts[3][1] - low)]
        if np.dot(newell(pts), v3((centre[0], pts[0][1], centre[1])) - sum(pts) / 4) < 0:
            pts, uv = pts[::-1], uv[::-1]
        emit(n, pts, uv, isl)
        face(n, [(inner[0][0], low, inner[0][1]), (inner[1][0], low, inner[1][1]), (wide[1][0], low, wide[1][1]),
                 (wide[0][0], low, wide[0][1])], DSTEELP, toward=(centre[0], -5, centre[1]))
        face(n, [(wide[0][0], low, wide[0][1]), (wide[1][0], low, wide[1][1]), (wide[1][0], y(wide[1][1]) + 0.001, wide[1][1]),
                 (wide[0][0], y(wide[0][1]) + 0.001, wide[0][1])], DSAGEP, away=(centre[0], 1.66, centre[1]))
        run += step


def hull():
    n = "interior_hull"
    hull_floor(n)
    hull_walls(n)
    ready_rounds(n)
    hull_fittings(n)
    rear_compartment(n)
    driver(n)


# ------------------------------------------------------------------ turret

def turret_shell(n):
    """Walls, ceiling, floor and front wall of the turret room."""
    sec = sections()
    asm("shell_turret")
    walls = []

    def facing(p, toward):
        return p if np.dot(newell(p), v3(toward) - sum(p) / len(p)) > 0 else p[::-1]

    strips = {}
    for k, (z0, z1) in enumerate(zip(ZS, ZS[1:])):
        a, b = sec[k], sec[k + 1]
        middle = (0.0, 2.1, (z0 + z1) / 2)
        for s in (1, -1):
            for i in range(5):
                p = [v3((s * a[i][0], a[i][1], z0)), v3((s * a[i + 1][0], a[i + 1][1], z0)),
                     v3((s * b[i + 1][0], b[i + 1][1], z1)), v3((s * b[i][0], b[i][1], z1))]
                tris = [facing(t, middle) for t in ([p[0], p[1], p[2]], [p[0], p[2], p[3]]) if np.linalg.norm(newell(t)) > 1e-7]
                walls += tris
                strips.setdefault((s, i), []).append((norm(sum(newell(t) for t in tris)), tris))
        top = [v3((-a[5][0], a[5][1], z0)), v3((a[5][0], a[5][1], z0)), v3((b[5][0], b[5][1], z1)), v3((-b[5][0], b[5][1], z1))]
        # the loader's hatch stands open to its ring
        pieces_ = punch(top, (0.416, -0.081), 0.196, 12) if -0.6 < z0 < 0.2 else [top]
        walls += [facing(p, (p[0][0], 0.0, p[0][2])) for p in pieces_ if len(p) >= 3 and np.linalg.norm(newell(p)) > 1e-7]
    # front wall, round the recess the gun mount stands in
    c = sec[-1]
    for s in (1, -1):
        outline = [(GUN_X, c[0][1])] + list(c) + [(GUN_X, c[5][1])]
        hub = v3((s * 0.62, 2.03, FRONT))
        for p, q in zip(outline, outline[1:] + outline[:1]):
            tri = [hub, v3((s * p[0], p[1], FRONT)), v3((s * q[0], q[1], FRONT))]
            if np.linalg.norm(newell(tri)) > 1e-7:
                walls.append(facing(tri, (0, 2.0, -5)))
    top = c[5][1]
    walls.append(facing([v3((x, y, FRONT)) for x, y in ((-GUN_X, GUN_Y1), (GUN_X, GUN_Y1), (GUN_X, top), (-GUN_X, top))], (0, 2, -5)))
    group(n, walls, "turret")
    shade(n, "shell_turret", strips.values())

    asm("shell_recess")
    for s in (1, -1):
        face(n, [(s * GUN_X, GUN_Y0, FRONT), (s * GUN_X, GUN_Y1, FRONT), (s * GUN_X, GUN_Y1, GUN_END), (s * GUN_X, GUN_Y0, GUN_END)],
             white([edgebolts(0.025, 0.1)], density=0.7), toward=(0, 1.85, 1.4))
    for y, up in ((GUN_Y0, 5), (GUN_Y1, -5)):
        plate(n, y, -GUN_X, GUN_X, FRONT, GUN_END, dsage(density=0.7) if up > 0 else white(density=0.7), up=up > 0)
    wall_z(n, GUN_END, -GUN_X, GUN_X, GUN_Y0, GUN_Y1, paint(DSAGE, "paint", [panel(0, 0, 0.6, 0.22)], density=0.7), -1)

    # front floor plates either side of the gun slot
    asm("shell_deck")
    for s in (1, -1):
        zs = [0.36] + [z for z in ZS if z > 0.37]
        pts = [(s * 0.32, 1.712, 0.36)] + [(s * along(XF, z), 1.712, z) for z in zs] + [(s * 0.32, 1.712, FRONT)]
        isl = None
        for k in range(1, len(pts) - 2):
            tri = [pts[0], pts[k], pts[k + 1]]
            isl = face(n, tri, floorp([["scuff", 18]]), toward=(s * 0.6, 5, 0.7), isl=isl)
        isl = face(n, [pts[0], pts[-2], pts[-1]], None, toward=(s * 0.6, 5, 0.7), isl=isl)
        wall_x(n, s * 0.32, 1.672, 1.712, 0.36, FRONT, DSAGEP, s)
        wall_z(n, 0.36, s * 0.32, s * along(XF, 0.36), 1.672, 1.712, DSAGEP, -1)

    # floor from the ring opening out to the side lining, aft of the front plates
    cx, cz = PIVOT_XZ
    inner = 0.985
    angles = np.linspace(-math.pi / 2, math.asin((0.36 - cz) / inner), 19)
    zs = sorted({round(float(v), 4) for v in list(cz + inner * np.sin(angles)) + [BULKHEAD, -1.05] + [z for z in ZS if z < 0.36] + [0.36]})
    spec = floorp([["scuff", 60]], density=0.75, noedge=True)
    top = island(spec, basis((0, 1, 0)))
    rim = island(paint(DSTEEL, "metal", [["teeth", 0.035]], density=0.8, seam=True), (np.zeros(3), np.zeros(3)))

    def hole(z):
        return math.sqrt(max(0.0, inner ** 2 - (z - cz) ** 2))

    run = 0.0
    for z0, z1 in zip(zs, zs[1:]):
        y0, y1 = floor_at(z0), floor_at(z1)
        a0, a1 = along(XF, z0), along(XF, z1)
        h0, h1 = hole(z0), hole(z1)
        step = math.hypot(h1 - h0, z1 - z0)
        for s in (1, -1):
            p = [v3((s * h0, y0, z0)), v3((s * a0, y0, z0)), v3((s * a1, y1, z1)), v3((s * h1, y1, z1))]
            for tri in ([p[0], p[1], p[2]], [p[0], p[2], p[3]]):
                tri = tri if newell(tri)[1] > 0 else tri[::-1]
                if np.linalg.norm(newell(tri)) > 1e-7:
                    emit(n, tri, [(-q[0], q[2]) for q in tri], top, normals=[(0, 1, 0)] * 3)
            if h0 > 0 or h1 > 0:
                pts = [v3((s * h0, 1.665, z0)), v3((s * h1, 1.665, z1)), p[3], p[0]]
                uv = [(run, 0), (run + step, 0), (run + step, y1 - 1.665), (run, y0 - 1.665)]
                if np.dot(newell(pts), v3((cx, 1.68, cz)) - sum(pts) / 4) < 0:
                    pts, uv = pts[::-1], uv[::-1]
                emit(n, pts, uv, rim)
        run += step


def shade(node, name, strips, degrees=20.0):
    """Even shading for each plate strip [(quad normal, triangles)], front to back: a quad that is not quite flat shows
    no diagonal, and neighbours that turn less than degrees run into each other; between strips the edges stay sharp."""
    key = lambda pts: frozenset(tuple(np.round(q, 4)) for q in pts)
    wanted = {}
    for quads in strips:
        at = {}
        for n_, tris in quads:
            for q in {tuple(np.round(v, 4)) for t in tris for v in t}:
                at.setdefault(q, []).append(n_)
        for n_, tris in quads:
            for t in tris:
                wanted[key(t)] = {q: norm(sum(m for m in at[q] if np.dot(m, n_) > math.cos(math.radians(degrees))))
                                  for q in (tuple(np.round(v, 4)) for v in t)}
    for p in K.NODES[node]:
        if K.PARTS[p["c"]]["asm"] == name and key(p["p"]) in wanted:
            p["n"] = [wanted[key(p["p"])][tuple(np.round(q, 4))] for q in p["p"]]


def ring_skin(n, tris):
    """Plates under the turret that dip into the ring opening are looked up at from the hull: a lining over the part
    inside the ring."""
    asm("shell_skin")
    cx, cz = PIVOT_XZ
    spec = dsage([["scuff", 14]], density=0.7)
    for pts, _, _ in tris:
        normal = newell(list(pts))
        if np.linalg.norm(normal) < 1e-6 or normal[1] > -0.5 * np.linalg.norm(normal) or pts[:, 1].min() > 1.714:
            continue
        poly = keep(list(pts), lambda p: 1.714 - p[1])
        for k in range(28):
            a = 2 * math.pi * k / 28
            if len(poly) < 3:
                break
            poly = keep(poly, lambda p: 0.972 - (p[0] - cx) * math.cos(a) - (p[2] - cz) * math.sin(a))
        if len(poly) >= 3 and np.linalg.norm(newell(poly)) > 4e-4:
            u = norm(normal)
            face(n, [p + u * 0.0015 for p in poly], spec, toward=sum(poly) / len(poly) + u)


def ring_front(n):
    """Ahead of the front plates' rear edge the ring opening has its rim too, and the gun slot a floor beyond it: without
    them the space between turret floor and hull roof could be looked into from below."""
    asm("shell_deck")
    cx, cz = PIVOT_XZ
    r = 0.985
    split = math.asin(0.32 / r)
    angles = sorted(set([math.asin(math.sqrt(r * r - 0.16 ** 2) / r)] + [0.0, split, -split] + list(np.linspace(-1.405, 1.405, 17))))
    at = lambda a: (cx + r * math.sin(a), cz + r * math.cos(a))
    rim = island(paint(DSTEEL, "metal", [["teeth", 0.035]], density=0.8, seam=True), (np.zeros(3), np.zeros(3)))
    run = 0.0
    for a, b in zip(angles, angles[1:]):
        (x0, z0), (x1, z1) = at(a), at(b)
        if min(z0, z1) < 0.359:
            continue
        top = GUN_Y0 if abs(a + b) / 2 < split else 1.712
        pts = [v3((x0, 1.665, z0)), v3((x1, 1.665, z1)), v3((x1, top, z1)), v3((x0, top, z0))]
        step = math.hypot(x1 - x0, z1 - z0)
        uv = [(run, 0), (run + step, 0), (run + step, top - 1.665), (run, top - 1.665)]
        if np.dot(newell(pts), v3((cx, 1.68, cz)) - sum(pts) / 4) < 0:
            pts, uv = pts[::-1], uv[::-1]
        emit(n, pts, uv, rim)
        run += step
    inner = [at(a) for a in angles if abs(a) <= split + 1e-9]
    isl = None
    for (x0, z0), (x1, z1) in zip(inner, inner[1:]):
        isl = face(n, [(x0, GUN_Y0, z0), (x1, GUN_Y0, z1), (x1, GUN_Y0, FRONT), (x0, GUN_Y0, FRONT)],
                   dsage([["scuff", 8]], density=0.7), toward=(0, 5, 1.2), isl=isl)


def launcher_housings(n):
    """The smoke launchers' roots hang a few centimetres through the cheek plates: a housing under each cluster."""
    asm("shell_launcher")
    for s in (1, -1):
        at = ((0.86, 0.47), (1.13, 0.47), (1.06, 0.80), (0.945, 1.11), (0.86, 1.11))
        top = [v3((s * x, roof(x, z) + 0.002, z)) for x, z in at]
        # the plane nearest the lining that stays 55 mm under all of it
        A_ = np.array([(1.0, x, z) for x, z in at])
        fit = np.linalg.lstsq(A_, np.array([p[1] for p in top]) - 0.055, rcond=None)[0]
        fit[0] -= max(0.0, float((A_ @ fit - (np.array([p[1] for p in top]) - 0.045)).max()))
        low = [v3((s * x, float(fit @ (1.0, x, z)), z)) for x, z in at]
        mid = sum(top + low) / 10
        face(n, low, off([T(0, 0.0, 0.034, "SMOKE"), corners(0.03, 0.007)], density=0.9), away=mid)
        for i in range(5):
            j = (i + 1) % 5
            if (top[i][1] - low[i][1]) + (top[j][1] - low[j][1]) > 0.006:
                face(n, [top[i], top[j], low[j], low[i]], off(density=0.8), away=mid)


def sight_well(n):
    """The roof sight's base hangs through the roof plate: boxed in, in interior paint."""
    asm("shell_cover")
    box(n, (-0.52, 2.604, 0.118), (0.495, 0.05, 0.318), white(density=0.8), skip=("+y",), faces={
        "-y": white([corners(0.03, 0.007), panel(0, 0, 0.34, 0.2)])})


def hatch_collar(n):
    """The loader's hatch ring reaches below the roof plate: lined in interior paint, each corner cut off under the
    roof where it stands."""
    asm("shell_cover")
    x, z, r = 0.416, -0.081, 0.215
    at = [math.radians(15 + 30 * k) for k in range(12)]
    foot = [v3((x + r * math.sin(a), 2.557, z + r * math.cos(a))) for a in at]
    head = [v3((p[0], roof(p[0], p[2]) + 0.001, p[2])) for p in foot]
    isl = island(white(density=0.8, seam=True), (np.zeros(3), np.zeros(3)))
    step = 2 * r * math.sin(math.pi / 12)
    for k in range(12):
        j = (k + 1) % 12
        pts = [foot[k], foot[j], head[j], head[k]]
        uv = [(k * step, 0), ((k + 1) * step, 0), ((k + 1) * step, head[j][1] - 2.557), (k * step, head[k][1] - 2.557)]
        if np.dot(newell(pts), sum(pts) / 4 - v3((x, 2.6, z))) < 0:
            pts, uv = pts[::-1], uv[::-1]
        emit(n, pts, uv, isl)
    disc(n, (x, 2.557, z), (0, -1, 0), r, DSAGEP, n=12, r_in=0.19)


def turret_bulkhead(n):
    asm("shell_rear")
    sec = sections()[0]
    outline = [(x, y) for x, y in sec] + [(-x, y) for x, y in sec[::-1]]
    hub, isl = (0.0, 2.1, BULKHEAD), None
    for p, q in zip(outline, outline[1:] + outline[:1]):
        isl = face(n, [hub, (p[0], p[1], BULKHEAD), (q[0], q[1], BULKHEAD)],
                   white([edgebolts(0.04, 0.2), R(0, -0.4, 2.2, 0.02, SAGE)], density=0.8), toward=(0, 2.1, 5), isl=isl)

    asm("magazine")
    for s in (1, -1):
        x = s * 0.335
        box(n, (x, 2.12, BULKHEAD + 0.022), (0.56, 0.66, 0.05), sage(), ch=0.016, faces={
            "+z": sage([edgebolts(0.028, 0.1), T(0, 0.245, 0.052, "AMMO MAGAZINE", LIGHT), panel(0, 0.02, 0.44, 0.3),
                        sticker(0, 0.03, 0.34, 0.15, "DANGER", "KEEP CLEAR", RED),
                        ["stripes", 0, -0.27, 0.48, 0.05, list(YELLOW), list(INK)], T(0, -0.19, 0.036, "5 RDS", LIGHT)], density=1.25)})
        tube(n, [(x - 0.12, 2.00, BULKHEAD + 0.046), (x - 0.12, 2.00, BULKHEAD + 0.085), (x + 0.12, 2.00, BULKHEAD + 0.085),
                 (x + 0.12, 2.00, BULKHEAD + 0.046)], 0.012, STEELP)
        for y in (1.87, 2.37):
            cyl(n, (s * 0.60, y - 0.05, BULKHEAD + 0.052), (s * 0.60, y + 0.05, BULKHEAD + 0.052), 0.017, DSTEELP, n=8)
    box(n, (0.0, 2.55, BULKHEAD + 0.03), (0.42, 0.12, 0.065), paint(DSTEEL, "metal"), ch=0.012, faces={
        "+z": paint(DSTEEL, "metal", [R(-0.09, 0, 0.17, 0.06, LCD, o=1), T(-0.09, 0, 0.034, "RDY 10", GREEN), lamp(0.045, 0, GREEN, 0.012),
                                      lamp(0.09, 0, AMBER, 0.012), switch(0.15, 0, 0.032), corners(0.012, 0.004)], density=2.0)})
    asm("bulkhead_stowage")
    box(n, (1.00, 2.05, BULKHEAD + 0.075), (0.30, 0.22, 0.155), sage(), ch=0.014, faces={
        "+z": sage([T(0, 0.045, 0.036, "7.62 MM", YELLOW), T(0, -0.01, 0.026, "400 RDS", YELLOW), R(0, -0.065, 0.23, 0.012, YELLOW),
                    corners(0.016, 0.005)], density=1.6)})
    box(n, (1.00, 1.90, BULKHEAD + 0.07), (0.32, 0.075, 0.145), DSTEELP)
    radio(n, (-1.03, 2.06, BULKHEAD + 0.085), (0.38, 0.22, 0.175), "+z", "VHF SET 1", "47.250")
    box(n, (-1.03, 1.915, BULKHEAD + 0.075), (0.40, 0.07, 0.155), DSTEELP)


CUPOLA = (-0.441, -0.9375)   # centre of the commander's cupola; its outer windows face every 45 degrees round the front


def cupola(n):
    """Ceiling under the commander's cupola: hatch underside in a ring, a vision block below each outer window."""
    asm("shell_cupola")
    cx, cz = CUPOLA
    ya, yb = 2.629, ceiling(-0.9)

    def ngon(r):
        # ten sides with one square to the front, as the outer cupola's skirt has
        return [(cx + r * math.sin(math.radians(18 + 36 * k)), cz + r * math.cos(math.radians(18 + 36 * k))) for k in range(10)]

    def aft(pts, spec, toward):
        """Kept ahead of the turret's rear wall, past which the cupola overhangs."""
        pts = keep([v3(p) for p in pts], lambda p: p[2] - BULKHEAD - 0.002)
        if len(pts) >= 3 and np.linalg.norm(newell(pts)) > 1e-7:
            face(n, pts, spec, toward=toward)

    outer, inner = ngon(0.396), ngon(0.262)
    for k in range(10):
        j = (k + 1) % 10
        aft([(outer[k][0], ya, outer[k][1]), (outer[j][0], ya, outer[j][1]), (inner[j][0], ya, inner[j][1]), (inner[k][0], ya, inner[k][1])],
            paint(DSAGE, "paint", [bolts([(-0.07, 0), (0.07, 0)], 0.006)]), (cx, -5, cz))
        for ring_, out in ((outer, 1), (inner, -1)):
            mid = ((ring_[k][0] + ring_[j][0]) / 2, (ring_[k][1] + ring_[j][1]) / 2)
            aft([(ring_[k][0], ya, ring_[k][1]), (ring_[j][0], ya, ring_[j][1]), (ring_[j][0], yb, ring_[j][1]),
                 (ring_[k][0], yb, ring_[k][1])], DSAGEP, (mid[0] + out * (mid[0] - cx), 2.65, mid[1] + out * (mid[1] - cz)))
    face(n, [(x, 2.658, z) for x, z in inner],
         paint(WHITE, "paint", [["ring", 0, 0, 0.2, 0.015, list(DSTEEL)], ["ring", 0, 0, 0.11, 0.009, [150, 150, 136]],
                                bolts([(0.165 * math.cos(a), 0.165 * math.sin(a)) for a in np.linspace(0.4, 6.683, 9)[:-1]], 0.008)],
               density=1.2), toward=(cx, -5, cz))
    asm("hatch_handle")
    tube(n, [(cx - 0.085, 2.659, cz - 0.075), (cx - 0.075, 2.634, cz - 0.075), (cx + 0.075, 2.634, cz - 0.075),
             (cx + 0.085, 2.659, cz - 0.075)], 0.010, BLACKP, n=7)
    box(n, (cx, 2.648, cz + 0.08), (0.085, 0.022, 0.062), STEELP, ch=0.008, skip=("+y",))
    box(n, (cx, 2.637, cz + 0.10), (0.024, 0.016, 0.09), REDP, ch=0.006)
    asm("vision_blocks")
    for turn in (-90, -45, 0, 45, 90):
        d = v3((math.sin(math.radians(turn)), 0.0, math.cos(math.radians(turn))))
        c = v3((cx, ya - 0.0305, cz)) + d * 0.31
        m = rot(turn, 0, 0)
        box(n, c, (0.156, 0.061, 0.056), BLACKP, r=m, ch=0.012, skip=("+y",), faces={
            "-z": paint(RUBBER, "rubber", [["glass", 0, 0.0, 0.126, 0.036]], density=2.2)})
        box(n, c + (0, -0.036, 0) - d * 0.004, (0.14, 0.011, 0.044), DSTEELP, r=m, ch=0.004)


def commander(n):
    # the seat hangs under the turret outside the ring, and all of it stays under the floor: a taller back, or a second
    # pad above the floor, reads as a seat poking through it
    asm("cdr_seat")
    box(n, (-0.45, 1.302, -0.815), (0.37, 0.058, 0.33), CUSHIONP, ch=0.022, faces={"+y": seat_face(0.37, 0.33)})
    box(n, (-0.45, 1.268, -0.815), (0.35, 0.012, 0.31), DSAGEP)
    box(n, (-0.45, 1.455, -1.028), (0.35, 0.19, 0.083), CUSHIONP, ch=0.03, faces={
        "+z": seat_face(0.35, 0.19), "-z": seat_rear(0.35, 0.19)})
    for s in (1, -1):
        x = -0.45 + s * 0.15
        tube(n, [(x, 1.27, -0.68), (x, 1.27, -1.045), (x, 1.36, -1.072), (x, 1.50, -1.072)], 0.016, STEELP)
        # slung from inside the turret ring, passing through its opening to a lug bolted on the rim
        toward = math.atan2(-0.45, -1.0) - s * 0.36
        at = lambda r: (r * math.sin(toward), PIVOT_XZ[1] + r * math.cos(toward))
        (x0, z0), (x1, z1), (x2, z2), (x3, z3) = at(0.925), at(0.945), at(0.966), at(0.974)
        tube(n, [(-0.45 + s * 0.175, 1.285, -0.88), (x0, 1.55, z0), (x1, 1.691, z1), (x2, 1.691, z2)], 0.012, SAGEP)
        box(n, (x3, 1.691, z3), (0.075, 0.036, 0.022), DSTEELP, r=rot(math.degrees(toward), 0, 0), ch=0.006)
    asm("cdr_footrest")
    tube(n, [(-0.53, 1.27, -0.655), (-0.525, 1.20, -0.555), (-0.525, 1.045, -0.43), (-0.375, 1.045, -0.43), (-0.375, 1.20, -0.555),
             (-0.37, 1.27, -0.655)], 0.014, STEELP)
    box(n, (-0.45, 1.051, -0.425), (0.23, 0.022, 0.085), paint(DSTEEL, "metal", [["ribs", 4]]))

    cupola(n)

    asm("cdr_controls")
    w = side(1.82, -0.17, -1)
    box(n, (-0.84, 1.75, -0.17), (0.12, 0.07, 0.12), off(), faces={"+y": off([lamp(-0.03, 0.028, REDL), knob(0.025, -0.02, 0.016)], density=1.6)})
    tube(n, [(-0.83, 1.78, -0.18), (-0.815, 1.865, -0.19)], 0.024, BLACKP, n=8)
    box(n, (-0.813, 1.888, -0.192), (0.052, 0.05, 0.056), BLACKP, ch=0.012)
    box(n, (-0.795, 1.908, -0.21), (0.018, 0.018, 0.018), REDP)
    tube(n, [(-0.865, 1.762, -0.17), (-0.935, 1.80, -0.17), (-1.05, 1.81, -0.17), (-w + 0.019, 1.822, -0.17)], 0.019, SAGEP, n=8)

    asm("cdr_radios")
    for y, h, title, readout in ((1.935, 0.19, "VHF SET 2", "30.000"), (2.135, 0.17, "SATCOM", "LINK OK")):
        radio(n, (-1.23, y, -0.72), (0.23, h, 0.42), "+x", title, readout)
    base = max(deck(-1.335, z) for z in (-0.91, -0.53))
    box(n, (-1.23, (base + 1.84) / 2, -0.72), (0.21, 1.84 - base + 0.006, 0.38), DSAGEP)
    for z in (-0.91, -0.53):
        tube(n, [(-1.12, deck(-1.13, z) + 0.004, z), (-1.12, 2.24, z), (-side(2.24, z, -1) + 0.004, 2.24, z)], 0.012, SAGEP)

    asm("bms")
    display(n, (-1.12, 2.10, 0.10), 0.32, 0.23, -34, "BMS MAP")
    tube(n, [(-1.14, 2.20, 0.125), (-1.14, roof(-1.14, 0.14) - 0.006, 0.14)], 0.017, SAGEP)

    asm("cdr_panel")
    y = deck(-1.32, 0.35)
    box(n, (-1.18, y + 0.092, 0.30), (0.18, 0.188, 0.28), off(), ch=0.016, r=rot(20, 0, 0), faces={
        "+x": off([T(0, 0.062, 0.027, "CDR PANEL"), switch(-0.085, 0.02), switch(-0.03, 0.02), switch(0.025, 0.02), switch(0.08, 0.02),
                   lamp(-0.085, -0.025, GREEN), lamp(-0.03, -0.025, GREEN), lamp(0.025, -0.025, AMBER), lamp(0.08, -0.025, REDL),
                   keys(-0.035, -0.058, 0.13, 0.032, 1, 4), knob(0.075, -0.058, 0.02), corners(0.014, 0.005)], density=1.7),
        "-z": off([T(0, 0.0, 0.032, "SMOKE"), corners(0.014, 0.005)])})
    asm("cdr_stowage")
    y = deck(-1.255, -0.40)
    box(n, (-1.17, y + 0.076, -0.40), (0.17, 0.155, 0.19), CANVASP, ch=0.0, faces={
        "+x": paint(CANVAS, "canvas", [T(0, 0, 0.045, "MAPS")], density=1.8)})


def gunner(n):
    asm("gnr_seat")
    box(n, (0.50, 1.138, -0.29), (0.37, 0.064, 0.33), CUSHIONP, ch=0.024, faces={"+y": seat_face(0.37, 0.33)})
    box(n, (0.50, 1.099, -0.29), (0.35, 0.026, 0.31), DSAGEP)
    box(n, (0.50, 1.50, -0.450), (0.31, 0.56, 0.068), CUSHIONP, ch=0.03, faces={
        "+z": seat_face(0.31, 0.56), "-z": seat_rear(0.31, 0.56)})
    for s in (1, -1):
        x = 0.50 + s * 0.125
        tube(n, [(x, 1.092, -0.30), (x, 1.092, -0.446), (x, 1.24, -0.481), (x, 1.62, -0.481)], 0.014, STEELP)
    tube(n, [(0.66, 1.099, -0.20), (0.84, 1.12, -0.05), (0.84, 1.37, 0.20), (0.835, 1.62, 0.39), (0.82, 1.715, 0.40)], 0.02, SAGEP, n=8)
    tube(n, [(0.84, 1.15, -0.01), (0.80, 0.868, 0.21), (0.65, 0.868, 0.23)], 0.016, SAGEP, n=8)
    box(n, (0.50, 0.868, 0.24), (0.34, 0.024, 0.17), paint(DSTEEL, "metal", [["ribs", 5]]))

    asm("sight")
    box(n, (0.515, 2.385, 0.225), (0.30, 0.155, 0.25), off(), ch=0.022, faces={
        "-z": off([corners(0.016, 0.005), T(-0.075, 0.035, 0.026, "GPS"), knob(-0.095, -0.035, 0.018), switch(0.105, -0.02)], density=1.6),
        "+x": off([panel(0, 0, 0.18, 0.09), T(0, 0, 0.028, "SIGHT"), corners(0.018, 0.005)], density=1.4),
        "-y": off([corners(0.02, 0.005), ["vents", 0, 0, 0.2, 0.12, 5]])})
    cyl(n, (0.50, 2.355, 0.102), (0.50, 2.355, 0.07), 0.045, paint(DSTEEL, "metal", [["bands", 0.011]]), n=14,
        cap1=paint(DSTEEL, "metal", [["ring", 0, 0, 0.032, 0.006, list(RUBBER)]]))
    disc(n, (0.50, 2.355, 0.0685), (0, 0, -1), 0.025, paint((40, 90, 96), "glass", [["glint"]], density=2.0), n=14)
    pad = [(0.50 + 0.058 * math.cos(a), 2.355 + 0.054 * math.sin(a), 0.067) for a in np.linspace(math.radians(-55), math.radians(235), 9)]
    tube(n, pad, 0.017, BLACKP, n=8)
    box(n, (0.50, 2.437, 0.082), (0.13, 0.036, 0.052), BLACKP)
    for x in (0.42, 0.61):
        tube(n, [(x, 2.46, 0.24), (x, roof(x, 0.24) + 0.002, 0.24)], 0.02, SAGEP, n=8)

    asm("fcs")
    box(n, (1.11, 2.02, 0.08), (0.26, 0.26, 0.21), off(), ch=0.018, faces={
        "-z": off([R(0.0, 0.0, 0.23, 0.225, (170, 164, 146), o=1), R(0.045, 0.065, 0.11, 0.05, (42, 26, 8), o=1),
                   T(0.045, 0.065, 0.027, "R 1650", AMBER), lamp(-0.085, 0.075, GREEN, 0.01), lamp(-0.05, 0.075, GREEN, 0.01),
                   switch(-0.085, 0.02), switch(-0.04, 0.02), switch(0.005, 0.02), knob(0.06, 0.0, 0.02),
                   keys(-0.045, -0.062, 0.09, 0.058, 2, 3), sticker(0.058, -0.064, 0.1, 0.078, "LASER", "EYES"), corners(0.01, 0.005)], density=2.2),
        "+x": off([["vents", 0, 0, 0.13, 0.15, 6], corners(0.015, 0.005)])})
    for x in (1.02, 1.17):
        tube(n, [(x, 1.893, 0.11), (x, deck(x, 0.12) + 0.001, 0.12)], 0.019, SAGEP, n=8)

    asm("handles")
    box(n, (0.525, 1.757, 0.41), (0.17, 0.082, 0.10), off(), ch=0.016, faces={
        "-z": off([R(0, 0, 0.1, 0.028, DSTEEL, o=1), corners(0.012, 0.004)], density=1.8)})
    tube(n, [(0.525, 1.755, 0.37), (0.525, 1.735, 0.33), (0.525, 1.605, 0.30)], 0.025, SAGEP, n=8)
    tube(n, [(0.285, 1.60, 0.30), (0.765, 1.60, 0.30)], 0.019, DSTEELP, n=8)
    for s in (1, -1):
        x = 0.525 + s * 0.245
        tube(n, [(x, 1.585, 0.31), (x + s * 0.008, 1.655, 0.295), (x + s * 0.012, 1.71, 0.288)], 0.024,
             paint(RUBBER, "rubber", [["bands", 0.017]]), n=8)
        box(n, (x + s * 0.012, 1.734, 0.29), (0.062, 0.046, 0.06), BLACKP, r=rot(s * 12, 0, -s * 12), ch=0.018)
        box(n, (x - s * 0.002, 1.752, 0.255), (0.019, 0.017, 0.015), REDP, ch=0.004)


def paint_belt():
    """Linked rounds seen through the open top of an ammunition box."""
    return ["belt", 0, -0.045, 0.3, 0.13]


def turret_front(n):
    asm("gun_mount")
    for s in (1, -1):
        extrude_x = (s * 0.315, s * 0.375) if s > 0 else (s * 0.375, s * 0.315)
        K.extrude(n, [(0.93, 1.712), (1.30, 1.712), (1.36, 1.81), (1.30, 1.94), (1.12, 1.94)], extrude_x[0], extrude_x[1],
                  sage(), faces={"+x": sage([bolts([(-0.1, -0.06), (0.1, -0.06), (0.1, 0.07)], 0.012)]),
                                 "-x": sage([bolts([(-0.1, -0.06), (0.1, -0.06), (0.1, 0.07)], 0.012)])})
        cyl(n, (s * 0.255, 1.808, 1.296), (s * 0.40, 1.808, 1.296), 0.055, DSTEELP, n=12)
    asm("deck_boxes")
    box(n, (0.64, 1.749, 0.86), (0.37, 0.076, 0.38), off(), ch=0.018, faces={
        "+y": off([T(0, 0.095, 0.042, "TURRET POWER"), keys(-0.06, -0.025, 0.19, 0.1, 2, 4), R(0.115, -0.025, 0.075, 0.075, YELLOW, o=1),
                   switch(0.115, -0.025, 0.032), lamp(-0.12, -0.115, GREEN), lamp(-0.075, -0.115, GREEN), lamp(-0.03, -0.115, AMBER),
                   corners(0.018, 0.005)], density=1.5),
        "-z": off([corners(0.018, 0.005)])})
    box(n, (-0.66, 1.752, 0.78), (0.38, 0.082, 0.34), sage(), ch=0.018, faces={
        "+y": sage([T(0, 0.095, 0.042, "COAX 7.62", YELLOW), paint_belt(), corners(0.018, 0.005)], density=1.5),
        "-z": sage([corners(0.018, 0.005)])})
    asm("traverse")
    cyl(n, (-0.76, 1.712, 0.47), (-0.76, 1.79, 0.47), 0.072, DSAGEP, n=12)
    cyl(n, (-0.76, 1.79, 0.47), (-0.76, 1.855, 0.47), 0.048, STEELP, n=10)
    wheel = v3((-0.725, 1.875, 0.41))
    tube(n, arc(wheel, 0.08, 0, 360, 18, (1, 0, 0), (0, 1, 0))[:-1], 0.011, BLACKP, n=6, closed=True)
    for a in (30, 150, 270):
        tube(n, [wheel, wheel + (0.08 * math.cos(math.radians(a)), 0.08 * math.sin(math.radians(a)), 0)], 0.008, STEELP, n=5)
    tube(n, [wheel, (-0.75, 1.86, 0.46), (-0.76, 1.83, 0.47)], 0.021, SAGEP, n=7)
    cyl(n, wheel + (0.068, 0.042, 0.0), wheel + (0.068, 0.042, -0.055), 0.016, paint(RED, "rubber"), n=8)


def loader(n):
    asm("loader_cans")
    floor_ = {z: max(deck(1.3625, z - 0.1), deck(1.3625, z + 0.1)) for z in (-0.99, -0.775)}
    for x, z in ((1.275, -0.99), (1.275, -0.775)):
        base = floor_[z]
        box(n, (x, base + 0.098, z), (0.175, 0.19, 0.20), sage(), ch=0.012, faces={
            "+z": sage([T(0, 0.045, 0.028, "7.62MM", YELLOW), T(0, 0.0, 0.022, "200 RDS", YELLOW), R(0, -0.055, 0.12, 0.012, YELLOW)], density=1.5),
            "-x": sage([T(0, 0.02, 0.03, "A131", YELLOW), corners(0.016, 0.004)], density=1.3),
            "+y": sage([R(0, 0, 0.05, 0.13, DSTEEL, o=1)])})
    asm("loader_radio")
    y = max(deck(1.49, z) for z in (-0.64, -0.28))
    box(n, (1.40, (y + 1.85) / 2, -0.46), (0.18, 1.85 - y + 0.006, 0.36), DSAGEP)
    box(n, (1.40, 1.99, -0.46), (0.22, 0.28, 0.38), off(), ch=0.018, faces={
        "-x": off([T(0, 0.095, 0.03, "LOADER PANEL"), R(-0.08, 0.025, 0.11, 0.06, LCD, o=1), T(-0.08, 0.025, 0.028, "SAFE", GREEN),
                   knob(0.035, 0.025, 0.024), knob(0.115, 0.025, 0.018), switch(-0.11, -0.06), switch(-0.055, -0.06), switch(0.0, -0.06),
                   R(0.095, -0.06, 0.08, 0.08, YELLOW, o=1), lamp(0.095, -0.06, REDL, 0.022), corners(0.016, 0.005)], density=1.6)})
    asm("loader_ics")
    box(n, (1.39, 2.06, 0.02), (0.11, 0.15, 0.18), paint(DSTEEL, "metal"), ch=0.014, faces={
        "-x": paint(DSTEEL, "metal", [knob(0.04, 0.024, 0.022), switch(-0.05, 0.027), lamp(-0.05, -0.022, GREEN, 0.007),
                                      T(0, -0.052, 0.019, "LOADER ICS", LIGHT), corners(0.012, 0.004)], density=1.8)})
    tube(n, [(1.40, 1.99, 0.03), (1.42, deck(1.44, 0.03) - 0.003, 0.03)], 0.019, SAGEP)
    tube(n, [(1.345, 1.99, 0.07), (1.30, 1.92, 0.10), (1.33, 1.86, 0.06), (1.41, 1.90, 0.045)], 0.008, BLACKP)
    asm("loader_extinguisher")
    base = deck(1.367, -0.19)
    bottle(n, 1.31, base - 0.004, base + 0.30, -0.19, 0.057, "HALON", (-1, 0, 0))


def turret_roof(n):
    def handhold(x, z0, z1, drop=0.06):
        a, b = v3((x, roof(x, z0) - 0.004, z0)), v3((x, roof(x, z1) - 0.004, z1))
        d = norm(b - a)
        tube(n, [a, a + (0, -drop, 0) + d * 0.03, b + (0, -drop, 0) - d * 0.03, b], 0.014, BLACKP, n=7)
        for p in (a, b):
            box(n, p + (0, -0.012, 0), (0.05, 0.016, 0.05), STEELP, ch=0.004)

    asm("handholds")
    handhold(0.02, -0.62, -0.30, 0.055)
    handhold(0.02, -1.20, -0.90, 0.055)
    handhold(-0.95, -0.40, -0.12, 0.05)
    asm("conduits")
    for pts in ([(0.12, BULKHEAD), (0.12, -0.7), (0.12, -0.60), (0.12, -0.57), (0.12, -0.1), (0.12, 0.42), (0.13, 0.80)],
                [(-0.13, -0.46), (-0.12, -0.2), (-0.14, 0.15), (-0.18, 0.50)],
                [(0.80, BULKHEAD), (0.80, -0.75), (0.80, -0.60), (0.80, -0.57), (0.80, -0.30), (0.80, 0.14)]):
        path = [(x, min(roof(x, max(z, BULKHEAD + 0.03)), roof(x, z + 0.03)) - 0.016, z) for x, z in pts]
        tube(n, path, 0.017, WHITEP, n=6)
        for x, y, z in path[1:-1]:
            if z not in (-0.60, -0.57):
                box(n, (x, y + 0.012, z), (0.055, 0.016, 0.034), DSTEELP)
    asm("roof_lamps")
    for x, z in ((0.40, -0.98), (-0.255, -0.22), (0.68, -0.40)):
        y = min(roof(x + dx, z + dz) for dx in (-0.08, 0.08) for dz in (-0.05, 0.05)) - 0.019
        box(n, (x, y, z), (0.16, 0.038, 0.10), off([corners(0.012, 0.004)]), ch=0.01)
        cyl(n, (x - 0.035, y - 0.019, z), (x - 0.035, y - 0.04, z), 0.026, paint((196, 214, 196), "glass"), n=10, r1=0.018)
        cyl(n, (x + 0.038, y - 0.019, z), (x + 0.038, y - 0.037, z), 0.022, paint((200, 66, 44), "glass"), n=10, r1=0.016)
    asm("ventilator")
    x, z = -0.50, -0.24
    y = min(roof(x + dx, z + dz) for dx in (-0.15, 0.15) for dz in (-0.1, 0.1)) - 0.038
    box(n, (x, y, z), (0.30, 0.076, 0.20), off(), ch=0.014, faces={
        "-y": off([T(0, 0.055, 0.026, "VENTILATOR"), ["vents", 0, -0.025, 0.22, 0.1, 6], corners(0.015, 0.005)], density=1.3),
        "-z": off([lamp(-0.08, 0, GREEN), T(0.025, 0, 0.022, "NBC")], density=1.6)})


def turret():
    n = "interior_turret"
    turret_shell(n)
    ring_front(n)
    launcher_housings(n)
    sight_well(n)
    hatch_collar(n)
    turret_bulkhead(n)
    commander(n)
    gunner(n)
    turret_front(n)
    loader(n)
    turret_roof(n)


# ------------------------------------------------------------------ breech (pitches with the cannon)

def breech():
    n = "interior_breech"
    y = 1.808
    olive = paint(BREECH, "paint")
    asm("breech")
    cyl(n, (0, y, 1.05), (0, y, 1.566), 0.081, paint(BREECH, "paint", density=0.7), n=16)
    for s in (1, -1):
        cyl(n, (s * 0.08, y, 1.52), (s * 0.213, y, 1.52), 0.028, DSTEELP, n=8)
    cyl(n, (0, y, 0.62), (0, y, 1.06), 0.15, paint(BREECH, "paint", [["bands", 0.12]]), n=16,
        cap0=paint(BREECH, "paint", [bolts([(0.128 * math.cos(a), 0.128 * math.sin(a)) for a in np.linspace(0, 6.283, 11)[:-1]], 0.009)]))
    cyl(n, (0, y, 0.42), (0, y, 0.63), 0.118, DSTEELP, n=16)
    for s in (1, -1):
        cyl(n, (s * 0.175, y + 0.075, 0.28), (s * 0.175, y + 0.075, 0.86), 0.036, STEELP, n=10)
        cyl(n, (s * 0.175, y + 0.075, 0.50), (s * 0.175, y + 0.075, 0.56), 0.044, DSTEELP, n=10)
    box(n, (0, y - 0.006, 0.23), (0.33, 0.335, 0.40), olive, ch=0.028, faces={
        "+y": paint(BREECH, "paint", [T(0, 0.075, 0.046, "MG253 120MM", LIGHT), R(0, -0.04, 0.18, 0.06, ALU, o=1),
                                      T(0, -0.04, 0.023, "No 0417"), corners(0.04, 0.01)], density=1.6),
        "+x": paint(BREECH, "paint", [panel(0, 0, 0.31, 0.22), corners(0.04, 0.011), sticker(0, -0.01, 0.22, 0.12, "DANGER", "RECOIL", RED)], density=1.2),
        "-x": paint(BREECH, "paint", [panel(0, 0, 0.31, 0.22), corners(0.04, 0.011), T(0, -0.07, 0.033, "FIRE / SAFE", LIGHT)], density=1.2),
        "-z": paint(BREECH, "paint", [["ring", 0, 0.012, 0.112, 0.02, list(DSTEEL)], corners(0.035, 0.011)], density=1.4)})
    disc(n, (0, y + 0.014, 0.0285), (0, 0, -1), 0.094, paint((36, 36, 34), "metal", [["bore", 0.094]], density=1.6), n=20)
    cyl(n, (0, y + 0.014, 0.031), (0, y + 0.014, 0.004), 0.108, STEELP, n=20, caps=False)
    disc(n, (0, y + 0.014, 0.004), (0, 0, -1), 0.108, STEELP, n=20, r_in=0.094)
    box(n, (0, y - 0.125, 0.012), (0.23, 0.10, 0.038), STEELP, ch=0.008, faces={
        "-z": paint(STEEL, "metal", [R(0, 0.03, 0.15, 0.016, DSTEEL), bolts([(-0.08, -0.015), (0.08, -0.015)], 0.01)], density=1.4)})
    for s in (1, -1):
        box(n, (s * 0.13, y - 0.02, 0.014), (0.032, 0.27, 0.034), DSTEELP, ch=0.007)
    tube(n, [(-0.168, y + 0.0, 0.22), (-0.215, y + 0.04, 0.18), (-0.225, y + 0.105, 0.11)], 0.013, STEELP, n=8)
    cyl(n, (-0.225, y + 0.10, 0.115), (-0.231, y + 0.14, 0.075), 0.023, REDP, n=8, r1=0.017)
    # recoil guard: rails past the gunner and loader, a deflector tray behind the ring
    for s in (1, -1):
        tube(n, [(s * 0.16, y + 0.02, 0.36), (s * 0.19, y + 0.02, 0.32), (s * 0.19, y + 0.02, -0.12), (s * 0.19, y - 0.15, -0.22), (s * 0.19, y - 0.20, -0.22)],
             0.015, SAGEP, n=8)
        tube(n, [(s * 0.19, y - 0.20, -0.22), (s * 0.19, y - 0.20, 0.26), (s * 0.16, y - 0.16, 0.30)], 0.015, SAGEP, n=8)
    box(n, (0, y - 0.205, 0.04), (0.38, 0.022, 0.46), paint(DSTEEL, "metal"), faces={
        "+y": paint(DSTEEL, "metal", [["ribs", 4, "u"], ["scuff", 8]])})
    box(n, (0, y - 0.165, -0.20), (0.38, 0.075, 0.022), paint(GUARD, "paint"), faces={
        "-z": paint(GUARD, "paint", [["stripes", 0, 0, 0.36, 0.05, list(YELLOW), list(INK)]], density=3.0)})
    box(n, (0, y - 0.255, 0.05), (0.31, 0.085, 0.19), CANVASP, faces={
        "-z": paint(CANVAS, "canvas", [T(0, 0, 0.04, "AFT CAPS")], density=1.4),
        "+y": paint((70, 62, 46), "canvas")})
    asm("coax")
    box(n, (-0.275, 1.955, 0.84), (0.082, 0.098, 0.27), paint(DSTEEL, "metal"), ch=0.012, faces={
        "-x": paint(DSTEEL, "metal", [panel(0, 0, 0.22, 0.06), bolts([(-0.09, 0), (0.09, 0)], 0.007)]),
        "+y": paint(DSTEEL, "metal", [R(0, 0, 0.055, 0.12, STEEL, o=1)]),
        "-z": paint(DSTEEL, "metal", [knob(0, 0, 0.022)])})
    cyl(n, (-0.275, 1.965, 0.965), (-0.275, 1.965, 1.36), 0.019, DSTEELP, n=8)
    box(n, (-0.17, 1.92, 0.86), (0.16, 0.032, 0.09), STEELP, ch=0.007)


# ------------------------------------------------------------------ screens, hatches, rear door

SCREEN_EYES = {"screen_gunner_sight": np.array(GNR_EYE), "screen_commander_sight": np.array(CMDR_EYE)}
K.SCREEN_EYES = SCREEN_EYES


def screens(quads):
    n = "interior_screens"
    for name, (tl, tr, br, bl), case in quads:
        asm(name)
        tl, tr, br, bl = map(v3, (tl, tr, br, bl))
        u = norm(tr - tl)
        v = norm(tl - bl - u * np.dot(tl - bl, u))
        out = np.cross(u, v)
        w, h = float(np.linalg.norm(tr - tl)), float(np.linalg.norm(tl - bl))
        c = (tl + tr + br + bl) / 4
        # the casing goes behind the picture, on the side away from the man reading it
        if np.dot(out, SCREEN_EYES[name] - c) < 0:
            u, out = -u, -out
        m = np.column_stack([u, v, out])
        bez = paint(case, "metal")
        box(n, c - out * 0.032, (w + 0.050, h + 0.050, 0.052), bez, r=m,
            faces={"-z": paint(case, "metal", [corners(0.018, 0.006), ["vents", 0, 0, w * 0.7, h * 0.6, 5]])})
        for sg in (1, -1):
            row = [lamp(-0.07, 0, GREEN, 0.004)] if sg < 0 else []
            box(n, c + v * sg * (h / 2 + 0.017) + out * 0.001, (w + 0.062, 0.028, 0.028), bez, r=m, ch=0.007,
                faces={"+z": paint(case, "metal", [keys(0.008, 0, w * 0.8, 0.015, 1, 6)] + row, density=1.8)})
            box(n, c + u * sg * (w / 2 + 0.017) + out * 0.001, (0.028, h + 0.008, 0.028), bez, r=m, ch=0.007,
                faces={"+z": paint(case, "metal", [keys(0, 0, 0.015, h * 0.82, 4, 1)], density=1.8)})
        back = c - out * 0.055
        top = (back[0], roof(back[0], back[2] + 0.03) - 0.004, back[2] + 0.03)
        tube(n, [back, (back[0], back[1] + 0.07, back[2] + 0.03), top], 0.016, SAGEP, n=8)


def lids(doc, blob, worlds):
    asm("hatch_fittings")
    for name, centre, radius in (("commander_hatch_lid_in", (-0.447, -0.911), 0.215), ("loader_hatch_lid_in", (0.416, -0.081), 0.20),
                                 ("driver_hatch_lid_in", (0.803, 2.085), 0.22)):
        pts = {tuple(np.round(p, 4)): p for t in triangles(doc, blob, worlds, name) for p in t[0]}
        rim = [p for p in pts.values() if math.hypot(p[0] - centre[0], p[2] - centre[1]) > 0.08]
        if name.startswith("driver"):
            # just under the latch bar of the outer lid, which showed through
            rim = [p - (0, 0.006, 0) for p in rim]
        y = rim[0][1]
        d = [["ring", 0, 0, radius * 0.78, 0.015, list(DSTEEL)], ["ring", 0, 0, radius * 0.44, 0.009, [150, 150, 136]],
             bolts([(radius * 0.62 * math.cos(a), radius * 0.62 * math.sin(a)) for a in np.linspace(0.3, 6.583, 9)[:-1]], 0.008)]
        K.lid(name, rim, y, centre, y - 0.03, d)
        cx, cz = centre
        if not name.startswith("loader"):
            continue
        tube(name, [(cx - 0.085, y, cz - 0.09), (cx - 0.075, y - 0.025, cz - 0.09), (cx + 0.075, y - 0.025, cz - 0.09),
                    (cx + 0.085, y, cz - 0.09)], 0.010, BLACKP, n=7)
        box(name, (cx, y - 0.011, cz + 0.095), (0.085, 0.022, 0.062), STEELP, ch=0.008, skip=("+y",))
        box(name, (cx, y - 0.022, cz + 0.115), (0.024, 0.016, 0.09), REDP, ch=0.006)


def rear_door(doc, blob, worlds):
    asm("rear_door")
    z = -2.057
    for name, y0, y1 in (("rear_door_upper_in", 1.094, 1.69), ("rear_door_lower_in", 0.388, 1.094)):
        upper = "upper" in name
        mid = (y0 + y1) / 2
        # lettering and fittings sit where the frame shows them
        if upper:
            d = [panel(0, -0.04, 0.46, 0.32), edgebolts(0.025, 0.13), T(0, -0.0, 0.055, "EXIT"), ["vents", 0, -0.14, 0.2, 0.06, 4]]
        else:
            d = [panel(0, 0.09, 0.46, 0.4), edgebolts(0.025, 0.14), T(0, 0.25, 0.05, "CHECK CLEAR"),
                 ["stripes", 0, -0.08, 0.46, 0.045, list(YELLOW), list(INK)]]
        face(name, [(-0.312, y0, z), (0.318, y0, z), (0.318, y1, z), (-0.312, y1, z)], sage(d, density=1.3), toward=(0, mid, 5))
    n = "rear_door_upper_in"
    tube(n, [(-0.16, 1.46, z), (-0.16, 1.46, z + 0.03), (0.17, 1.46, z + 0.03), (0.17, 1.46, z)], 0.011, BLACKP, n=7)
    n = "rear_door_lower_in"
    box(n, (0.0, 0.90, z + 0.015), (0.24, 0.09, 0.03), DSTEELP, ch=0.008, skip=("-z",))
    tube(n, [(-0.02, 0.90, z + 0.03), (0.15, 0.86, z + 0.045), (0.19, 0.74, z + 0.045)], 0.013, REDP, n=7)
    for x in (-0.22, 0.228):
        box(n, (x, 0.80, z + 0.012), (0.035, 0.30, 0.024), STEELP, ch=0.008, skip=("-z",))


# ------------------------------------------------------------------ source model, liners

def source_files(work):
    out = {}
    os.makedirs(work, exist_ok=True)
    for name, rel in (("source.glb", "models/ground/merkava/merkava.glb"),
                      ("paint.png", "textures/ground/merkava/merkava.png")):
        path = os.path.join(work, name)
        data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{rel}"], check=True, capture_output=True).stdout
        with open(path, "wb") as f:
            f.write(data)
        out[name] = path
    return out


CREW = {"body": ((-1.50, 0.34, -2.07), (1.50, 1.70, 3.47)), "turret": ((-1.76, 1.62, -1.34), (1.76, 2.72, 1.56))}
OUTER = []


def anchors(occluder):
    """Points spread through the crew space: a liner is only worth having where one of them can see it."""
    out = [GNR_EYE, CMDR_EYE, (0.62, 2.04, -0.62), (0.6, 1.4, 2.0), (0.35, 1.45, -1.55), (-0.35, 1.45, -1.55)]
    for x in (-1.1, -0.65, -0.2, 0.25, 0.7, 1.15):
        for y in (1.82, 2.1, 2.38):
            for z in (-1.15, -0.72, -0.28, 0.18, 0.62, 1.02):
                out.append((x, y, z))
    for x in (-0.85, -0.45, 0.0, 0.45, 0.85):
        for y in (0.72, 1.12, 1.5):
            for z in (-1.8, -1.2, -0.6, 0.05, 0.65, 1.1):
                out.append((x, y, z))
    for x in (0.3, 0.6, 0.85):
        for y in (0.7, 1.12, 1.42):
            for z in (1.45, 1.95, 2.45, 2.95, 3.2):
                out.append((x, y, z))
    def in_room(p):
        x, y, z = p
        if y > 1.68:
            return BULKHEAD + 0.03 < z < FRONT - 0.03 and y < roof(x, z) - 0.025 and abs(x) < side(y, z, 1) - 0.025
        if abs(x) > 1.0 and (z < -1.12 or z > 1.22):
            return False
        return y < hull_ceiling_y(z) - 0.025

    # only points the armour closes in, and the shells too
    return [Vector(p) for p in out if in_room(p) and sum(occluder.ray_cast(Vector(p), d)[0] is None for d in DIRS) <= 6]


def outside_room(poly):
    """poly less what lines a plate partition() cuts away -> [] or [poly]."""
    x = np.abs([p[0] for p in poly])
    if abs(normals_of(poly)[0]) > 0.99:
        for lo, hi, z in ((0.74, 0.86, FRONT), (0.19, 0.23, GUN_END)):
            if np.all((x > lo) & (x < hi)):
                poly = keep(poly, lambda p: p[2] - z)
    return [poly] if len(poly) >= 3 and np.linalg.norm(newell(poly)) > 1e-7 else []


def in_crew_room(shell, poly):
    """Some of poly lies inside the shells (or in an opening of them): what is wholly behind them lines nothing."""
    for p in list(poly) + [sum(poly) / len(poly)]:
        x, y, z = p
        if shell == "body":
            if z < -1.965 or y < hull_ceiling_y(z) - 0.004:
                return True
        elif y < 1.66:
            return True
        elif math.hypot(x - 0.416, z + 0.081) < 0.205 and y > 2.5:
            return True
        elif BULKHEAD + 0.004 < z < FRONT - 0.004:
            if y < roof(x, z) - 0.004 and abs(x) < side(y, z, 1) - 0.004 and y > deck(x, z) - 0.004:
                return True
        elif FRONT - 0.004 <= z < GUN_END and abs(x) < GUN_X - 0.004 and GUN_Y0 + 0.004 < y < GUN_Y1 - 0.004:
            return True
    return False


def liners(doc, blob, worlds, alpha):
    shell = {k: triangles(doc, blob, worlds, k) for k in ("body", "turret")}
    others = []
    for name in ("loader_hatch_lid", "commander_hatch_lid", "driver_hatch_lid", "cannon", "rear_door_upper", "rear_door_lower"):
        others += triangles(doc, blob, worlds, name)
    h, w = alpha.shape

    def opaque(uv, limit=0.04):
        pts = np.array(SAMPLES) @ uv
        a = alpha[(np.clip(pts[:, 1] % 1, 0, 0.9999) * h).astype(int), (np.clip(pts[:, 0] % 1, 0, 0.9999) * w).astype(int)]
        return float((a < 0.5).mean()) < limit

    armour = [t[0] for k in shell for t in shell[k] if opaque(t[1], 0.35)] + [t[0] for t in others]
    # the rear door surround the paint script adds
    armour += [np.array(t) for q in door_surround() for t in ((q[0], q[1], q[2]), (q[0], q[2], q[3]))]
    closed = bvh(armour)
    inside = anchors(closed)
    # walls, floors and bulkheads built here hide what is behind them
    walls = [np.array((p["p"][0], p["p"][k], p["p"][k + 1])) for node in ("interior_hull", "interior_turret") for p in K.NODES[node]
             if K.PARTS[p["c"]]["asm"].startswith("shell") for k in range(1, len(p["p"]) - 1)]
    # the hatches' and the door's linings are shut while a man sits inside
    walls += [np.array((p["p"][0], p["p"][k], p["p"][k + 1])) for node in K.NODES if node.endswith("_in") for p in K.NODES[node]
              for k in range(1, len(p["p"]) - 1)]
    occluder = bvh(armour + walls)

    def seen(p, normal):
        """From some crew point, the side of p facing along normal is in plain sight."""
        p, normal = Vector(p), Vector(normal)
        for a in inside:
            d = p - a
            length = d.length
            if length < 0.02 or d.dot(normal) >= -0.02 * length:
                continue
            if occluder.ray_cast(a, d / length, length - 0.003)[0] is None:
                return True
        return False

    def enclosed(p, share=0.2):
        o = Vector(p)
        return sum(closed.ray_cast(o, d)[0] is None for d in DIRS) <= len(DIRS) * share

    def showing(p, n):
        """The side of p facing along n can be seen from outside the tank."""
        o = Vector(p + n * 0.004)
        if sum(Vector(n).dot(d) > 0.1 and closed.ray_cast(o, d)[0] is None for d in DIRS) >= 2:
            return True
        e1, e2 = frame_from(n)
        grazing = (Vector(norm(e1 * math.cos(a) + e2 * math.sin(a) + n * up)) for up in (0.04, 0.13)
                   for a in np.linspace(0, 2 * math.pi, 33)[:-1])
        return sum(closed.ray_cast(o, d)[0] is None for d in grazing) >= 1

    def by_exposure(poly, n, depth=3):
        """poly cut into (pieces only seen from inside, pieces that show outside): a big face is not painted one way
        for the sake of one corner."""
        c = sum(poly) / len(poly)
        tris = [[poly[0], poly[k], poly[k + 1]] for k in range(1, len(poly) - 1)]
        flags = [showing(p, n) for p in [c] + [c * 0.12 + q * 0.88 for q in poly]
                 + [sum(t) / 3 for t in tris] + [(poly[k] + poly[(k + 1) % len(poly)]) / 2 * 0.9 + c * 0.1 for k in range(len(poly))]]
        if not any(flags):
            return [poly], []
        if all(flags):
            return [], [poly]
        if depth == 0 or area_of(poly) < 0.012:
            return [], [poly]
        inner, outer = [], []
        for a, b, d in tris:
            ab, bd, da = (a + b) / 2, (b + d) / 2, (d + a) / 2
            for t in ([a, ab, da], [ab, b, bd], [da, bd, d], [ab, bd, da]):
                x, y = by_exposure(t, n, depth - 1)
                inner += x
                outer += y
        # nothing to gain from cutting a face that comes out all one way
        if not outer:
            return [poly], []
        if not inner:
            return [], [poly]
        return inner, outer

    def hand_out(name, polys):
        for poly in polys:
            OUTER.append({"node": name, "p": [list(map(float, p)) for p in poly]})

    def within(pts, lo, hi):
        """Triangle clipped to the crew box -> triangles."""
        poly = [v3(p) for p in pts]
        for axis in range(3):
            for value, sign in ((lo[axis], 1), (hi[axis], -1)):
                poly = keep(poly, lambda p: sign * (p[axis] - value))
                if len(poly) < 3:
                    return []
        return [np.array((poly[0], poly[k], poly[k + 1])) for k in range(1, len(poly) - 1)]

    def inward_only(name, poly, facing):
        """The part of an up-facing panel a crewman can look down on: the rest of it could only be seen from outside."""
        if facing[1] > 0.5:
            if min(p[1] for p in poly) > 2.55:
                return []       # above every eye
            if name == "body" and min(p[1] for p in poly) > 1.62:
                # the hull roof under the turret shows through the turret ring, no further out
                for k in range(24):
                    c, d = math.cos(2 * math.pi * k / 24), math.sin(2 * math.pi * k / 24)
                    poly = keep(poly, lambda p: 1.56 - p[0] * c - (p[2] - PIVOT_XZ[1]) * d)
                    if len(poly) < 3:
                        return []
        return poly if np.linalg.norm(newell(poly)) > 2e-5 else []

    def double_sheet(name, pts, normal):
        """Another armour face in the same plane, turned the other way."""
        tree, normals = trees[name]
        for p in (np.array(b) @ pts for b in SAMPLES[::2]):
            for co, no, index, dist in tree.find_nearest_range(Vector(p), 0.0015):
                if np.dot(normals[index], normal) < -0.99:
                    return True
        return False

    trees = {}
    for key, tris in shell.items():
        normals = [norm(np.cross(t[0][1] - t[0][0], t[0][2] - t[0][0]) + 1e-12) for t in tris]
        trees[key] = (bvh([t[0] for t in tris]), normals)

    def small(t, area):
        """Triangle cut into four until no piece is bigger than area; pieces far from the turret ring are left out."""
        if np.linalg.norm(t[:, [0, 2]].mean(axis=0) - PIVOT_XZ) - max(np.linalg.norm(t - t.mean(axis=0), axis=1)) > 1.6:
            return [t]
        if np.linalg.norm(np.cross(t[1] - t[0], t[2] - t[0])) / 2 <= area:
            return [t]
        a, b, c = t
        ab, bc, ca = (a + b) / 2, (b + c) / 2, (c + a) / 2
        return [q for r in ((a, ab, ca), (ab, b, bc), (ca, bc, c), (ab, bc, ca)) for q in small(np.array(r), area)]

    def candidates(name, lo, hi):
        for pts, uv, mat in shell[name]:
            normal = np.cross(pts[1] - pts[0], pts[2] - pts[0])
            area = np.linalg.norm(normal) / 2
            if area < 2e-5 or not opaque(uv):
                continue
            normal /= 2 * area
            pieces_ = within(pts, lo, hi)
            if name == "body" and normal[1] > 0.7 and 1.6 < pts[:, 1].mean() < 1.75:
                pieces_ = [t for piece in pieces_ for t in small(piece, 0.03)]
            for piece in pieces_:
                if name == "turret" and piece.mean(axis=0)[1] > 2.70:
                    continue
                if np.linalg.norm(np.cross(piece[1] - piece[0], piece[2] - piece[0])) > 2e-5:
                    yield piece, normal

    def faces_alike(tree, normals, pts, facing, within_):
        """Every sample of pts has a surface of tree within reach that shows the same side."""
        for b in SAMPLES:
            p = Vector(np.array(b) @ np.array(pts))
            if not any(np.dot(normals[i], facing) > 0.9 for _, _, i, _ in tree.find_nearest_range(p, within_)):
                return False
        return True

    def key(p):
        return tuple(np.round(p, 3))

    OUTER.clear()
    arc_ = [(PIVOT_XZ[0] + 0.9865 * math.sin(a), PIVOT_XZ[1] + 0.9865 * math.cos(a)) for a in np.linspace(1.43, 2 * math.pi - 1.43, 29)]
    for (x0, z0), (x1, z1) in zip(arc_, arc_[1:]):
        OUTER.append({"node": "turret", "p": [[x0, 1.69, z0], [x0, 1.712, z0], [x1, 1.712, z1], [x1, 1.69, z1]]})
    for s_ in (1, -1):
        OUTER.append({"node": "turret", "p": [[s_ * x, y, GUN_END + 0.0015] for x, y in
                                              ((0.21, GUN_Y0), (GUN_X, GUN_Y0), (GUN_X, GUN_Y1), (0.21, GUN_Y1))][::s_]})
    for name, back in (("body", "body_back"), ("turret", "turret_back")):
        lo, hi = map(np.array, CREW[name])
        orig = [(pts, uv) for pts, uv, mat in triangles(doc, blob, worlds, back)
                if np.linalg.norm(np.cross(pts[1] - pts[0], pts[2] - pts[0])) > 2e-5]
        cover = bvh([p for p, _ in orig])
        onormals = [normals_of(list(p)) for p, _ in orig]
        patches, over = [], []
        for pts, normal in candidates(name, lo, hi):
            probes = [np.array(b) @ pts for b in SAMPLES]
            # a hole: no original backing on the inner side of this armour, and a crewman could see it
            strict = 0.03 if double_sheet(name, pts, normal) else 0.2
            if (not faces_alike(cover, onormals, pts, -normal, 0.004)
                    and sum(enclosed(p - normal * 0.012, strict) for p in probes) >= 0.6 * len(probes)
                    and any(seen(p, -normal) for p in probes)):
                poly = inward_only(name, [pts[0], pts[2], pts[1]], -normal)
                if poly:
                    inner, outer = by_exposure([v3(p) for p in poly], -normal)
                    patches += inner
                    hand_out(name, outer)
            # armour that itself looks into the crew space
            if (sum(enclosed(p + normal * 0.012, 0.03) for p in probes) >= 0.8 * len(probes)
                    and any(seen(p, normal) for p in probes)
                    and not faces_alike(cover, onormals, pts, normal, 0.0015)):
                poly = inward_only(name, list(pts), normal)
                if poly:
                    over += by_exposure([v3(p) for p in poly], normal)[0]
        if name == "turret":
            patches = [q for p in patches for q in outside_room(p)]
            over = [q for p in over for q in outside_room(p)]
        crew, rest = [], []
        for pts, uv in orig:
            n = normals_of(list(pts))
            probes = [np.array(b) @ pts for b in SAMPLES]
            if within(pts, lo, hi) and any(seen(p, n) for p in probes):
                inner, outer = by_exposure([v3(p) for p in pts], n)
                crew += [q for p in inner for q in outside_room(p)] if name == "turret" else inner
                hand_out(name, outer)
            else:
                rest.append((pts, uv))
        patches, over, crew = ([p for p in group_ if in_crew_room(name, p)] for group_ in (patches, over, crew))
        # lifted 1.5 mm: overlays, and backing under an armour face showing the same side. Corners shared by faces of one
        # side move together so no cracks open; the two sides of a double sheet move apart
        layer = Layer()
        base = [piece for poly in crew for piece in layer.add(poly)]
        base += [piece for poly in patches for piece in layer.add(poly)]
        cover_up = [piece for poly in over for piece in layer.add(poly)]
        tree, normals = trees[name]

        def hidden_by(poly, whole=False):
            """How far armour showing the same side lies in front of (or on) poly; None where nothing does, or with whole
            where any of it stays uncovered."""
            n, most = normals_of(poly), None
            for k in range(1, len(poly) - 1):
                tri = np.array((poly[0], poly[k], poly[k + 1]))
                for b in SAMPLES:
                    p = np.array(b) @ tri
                    met = False
                    for co, _, i, _ in tree.find_nearest_range(Vector(p), 0.004):
                        away = np.array(co) - p
                        ahead = float(np.dot(away, n))
                        if np.dot(normals[i], n) > 0.99 and ahead > -0.0008 and np.linalg.norm(away - n * ahead) < 3e-4:
                            most = ahead if most is None else max(most, ahead)
                            met = True
                    if whole and not met:
                        return None
            return most

        # lifted 1.5 mm: overlays, and backing under armour showing the same side. What shows outside has been taken out
        need = []
        for poly in base:
            ahead = hidden_by(poly)
            need.append(0.0 if ahead is None else max(ahead, 0.0) + 0.0015)
        need += [0.0015] * len(cover_up)
        corners_at = {}
        for poly, d in zip(base + cover_up, need):
            for p in poly:
                corners_at.setdefault(key(p), []).append((normals_of(poly), d))
        sides_at = {}
        for at, users in corners_at.items():
            sides_ = []
            for n, d in users:
                # a face joins a side only if it faces the same general way as all of it: two sheets back to back stay
                # apart even where a wall touches both
                fits = [g for g in sides_ if all(np.dot(n, m) > -0.2 for m, _ in g)]
                if fits:
                    max(fits, key=lambda g: max(float(np.dot(n, m)) for m, _ in g)).append((n, d))
                else:
                    sides_.append([(n, d)])
            sides_at[at] = sides_

        def lifted(p, n):
            sides_ = sides_at.get(key(p))
            if not sides_:
                return v3(p)
            own = [g for g in sides_ if any(np.dot(n, m) > 0.9999 for m, _ in g)]
            g = max(own or sides_, key=lambda g: max(float(np.dot(n, m)) for m, _ in g))
            d = max(d for _, d in g)
            if d == 0 or max(float(np.dot(n, m)) for m, _ in g) < -0.2:
                return v3(p)
            v = sum({tuple(np.round(m, 2)): m for m, _ in g}.values())
            if np.linalg.norm(v) < 0.3:
                v = n
            return v3(p) + v / np.linalg.norm(v) * d

        spare = [(piece, uv) for pts, uv in rest for piece in layer.add(pts) if hidden_by(piece, True) is None]
        marks = np.array(list({key(p): v3(p) for poly in base + cover_up + [q for q, _ in spare] for p in poly}.values()))

        def moved(poly):
            """poly lifted -> [polygon, slivers]. Where the lift would part it from a neighbour's corner lying on one of
            its edges, a sliver reaches out to where that corner went."""
            n = normals_of(poly)
            out, slivers = [lifted(p, n) for p in poly], []
            for i in range(len(poly)):
                a, b = v3(poly[i]), v3(poly[(i + 1) % len(poly)])
                la, lb = out[i], out[(i + 1) % len(poly)]
                e = b - a
                length = float(np.linalg.norm(e))
                if length < 1e-4:
                    continue
                t = (marks - a) @ e / length ** 2
                off_ = np.linalg.norm(marks - a - np.outer(t, e), axis=1)
                on = np.nonzero((off_ < 6e-4) & (t * length > 0.0015) & ((1 - t) * length > 0.0015))[0]
                chain = [q for j in on[np.argsort(t[on])] for q in [lifted(marks[j], n)]
                         if np.linalg.norm(q - (la + (lb - la) * t[j])) > 5e-5]
                for q, r in zip(chain, chain[1:] + [lb]):
                    tri = [la, q, r]
                    area = newell(tri)
                    if np.linalg.norm(area) < 2e-6:
                        continue
                    middle = sum(tri) / 3
                    eye = min(inside, key=lambda a: (Vector(middle) - a).length)
                    if np.dot(area, np.array(eye) - middle) < 0:
                        tri = tri[::-1]
                    slivers.append(tri)
            return [out] + slivers

        pieces = [moved(poly) for poly in base + cover_up]
        polys = [m[0] for m in pieces]
        flat = Layer()
        for poly in polys:
            flat.polys.append((poly, normals_of(poly), np.min(poly, axis=0), np.max(poly, axis=0)))
        polys += [part for m in pieces for sliver in m[1:] for part in flat.add(sliver)]
        if name == "turret":
            # no tooth of the armour's floor backing reaches into the ring opening
            trimmed = []
            for poly in polys:
                low = max(p[1] for p in poly) < 1.76 and normals_of(poly)[1] > 0.7 and max(p[2] for p in poly) < 0.36
                trimmed += punch(poly, PIVOT_XZ, 0.985, 56) if low else [poly]
            polys = [p for p in trimmed if len(p) >= 3 and np.linalg.norm(newell(p)) > 2e-6]
        asm("shell_liner")
        group(back, polys, name)
        # backing no crewman sees: only what shows outside is kept, as exterior paint
        for pts, uv in spare:
            n = normals_of(pts)
            poly = [v3(p) if hidden_by(pts) is None else v3(p) - n * 0.0015 for p in pts]
            if np.linalg.norm(newell(poly)) < 1e-7:
                continue
            hand_out(name, by_exposure([v3(p) for p in poly], n)[1])
        # and where the new shells can be seen from outside, through a gap in the armour, their backs get exterior paint
        for poly in K.NODES["interior_hull" if name == "body" else "interior_turret"]:
            if K.PARTS[poly["c"]]["asm"].startswith("shell") and np.linalg.norm(newell(poly["p"])) > 1e-6:
                n = -normals_of(list(poly["p"]))
                shown = [v3(p) for p in poly["p"]][::-1]
                if name == "turret":
                    parts_ = [keep(shown, lambda p: p[1] - 1.6705)]
                elif min(p[1] for p in shown) > 1.65:
                    # the hull ceiling's top inside the turret ring is never seen from outside, and its edge shows within
                    parts_ = punch(shown, PIVOT_XZ, 1.0, 56)
                else:
                    parts_ = [shown]
                for part in parts_:
                    if len(part) >= 3 and np.linalg.norm(newell(part)) > 1e-6:
                        hand_out(name, [[p + n * 0.0015 for p in q] for q in by_exposure(part, n)[1]])


def door_surround():
    """Outer plates closing the rear hull round the door (quads, front toward -z)."""
    z = -2.034
    out = []
    for x0, x1, y0, y1 in ((-0.357, 0.357, 0.369, 0.608), (-0.357, 0.357, 1.552, 1.695),
                           (-0.357, -0.296, 0.608, 1.552), (0.304, 0.357, 0.608, 1.552)):
        out.append([(x0, y0, z), (x0, y1, z), (x1, y1, z), (x1, y0, z)])
    return out


def group(node, polys, shell):
    """Touching liner polygons that bend less than 12 degrees share an island: one painted panel. Parts behind the
    bulkheads / hull walls are split off and get few texels."""
    planes = {"turret": [(0, 1, BULKHEAD), (0, 1, 1.30)], "body": [(1, 0, -1.02), (1, 0, 1.02), (0, 1, -1.97)]}
    for a, b, k in planes.get(shell, []):
        split = []
        for p in polys:
            parts = [clip(list(p), a, b, -k, True), clip(list(p), a, b, -k, False)]
            parts = [q for q in parts if len(q) >= 3 and np.linalg.norm(newell(q)) > 1e-6]
            split += parts if len(parts) == 2 else [p]
        polys = split
    # a sliver with no area has no facing to paint it by
    polys = [p for p in polys if np.linalg.norm(newell(p)) > 1e-7]

    def buried(p):
        c = sum(p) / len(p)
        if shell == "turret":
            return c[2] < BULKHEAD
        if shell == "body":
            return abs(c[0]) > 1.47 or c[2] < -1.98
        return False

    normals = [norm(newell(p)) for p in polys]
    flags = [buried(p) for p in polys]
    parent = list(range(len(polys)))

    def find(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    edges = {}
    for i, p in enumerate(polys):
        at = [tuple(np.round(q, 2)) for q in p]
        for k in range(len(at)):
            edge = frozenset((at[k], at[(k + 1) % len(at)]))
            for j in edges.setdefault(edge, []):
                a, b = find(i), find(j)
                if a != b and flags[i] == flags[j] and np.dot(normals[i], normals[j]) > 0.978:
                    parent[a] = b
            edges[edge].append(i)
    groups = {}
    for i in range(len(polys)):
        groups.setdefault(find(i), []).append(i)
    for indices in groups.values():
        members = [polys[i] for i in indices]
        hidden = flags[indices[0]]
        n = norm(sum(newell(p) for p in members))
        r, u = basis(n)
        pts = np.array([q for p in members for q in p])
        w, h = np.ptp(pts @ r), np.ptp(pts @ u)
        area = sum(np.linalg.norm(newell(p)) / 2 for p in members)
        d = []
        if area > 0.06 and min(w, h) > 0.16:
            d.append(edgebolts(0.035, 0.2, 0.007))
        if area > 0.2 and min(w, h) > 0.35:
            d.append(["scuff", int(area * 18)])
            d.append(panel(0, 0, w * 0.42, h * 0.42))
        density = 0.15 if hidden else (0.8 if area > 1.0 else 1.0)
        isl = island(paint(WHITE, "paint", d, density=density, unique=not hidden), (r, u))
        for p in members:
            emit(node, p, [(np.dot(q, r), np.dot(q, u)) for q in p], isl)


# ------------------------------------------------------------------ fit

def fit_inside():
    """Hull fitting vertices that would break through belly or roof are pressed back inside. (Turret fittings are placed
    against its lining; pressing them to the armour drew parts out onto plates that dip into the room.)"""
    moved = 0
    for poly in K.NODES["interior_hull"]:
        if K.PARTS[poly["c"]]["asm"].startswith("shell"):
            continue    # drawn to the armour already
        pts = []
        for p in poly["p"]:
            x, y, z = p
            low = reach((x, 0.9, z), (0, -1, 0), "body") if abs(x) < 1.07 else None
            if low is not None:
                y = max(y, 0.9 - low + 0.006)
            if y > 1.3 and z > -1.9:
                high = reach((x, 1.3, z), (0, 1, 0), "body")
                if high is not None and high < 0.5:
                    y = min(y, 1.3 + high - 0.004)
            q = v3((x, y, z))
            moved += int(np.linalg.norm(q - p) > 1e-6)
            pts.append(q)
        poly["p"] = pts
    print("pressed inside the armour:", moved, "vertices")


# ------------------------------------------------------------------ main

def partition(pts, mat, doc):
    """A drawn-only plate of the outer turret that stands inside the crew room (the hidden side of a cheek block or of
    the gun slot, seen from one side only) -> the z from which it is kept."""
    name = mat if isinstance(mat, str) else doc["materials"][mat]["name"]
    n = np.cross(pts[1] - pts[0], pts[2] - pts[0])
    if name != "paint" or abs(n[0]) < 0.99 * np.linalg.norm(n):
        return None
    x = np.abs(pts[:, 0])
    if np.all((x > 0.74) & (x < 0.86)) and pts[:, 2].min() < FRONT:
        return FRONT
    if np.all(np.abs(x - 0.21) < 0.01) and pts[:, 2].min() < GUN_END:
        return GUN_END
    return None


FRAMES = {"interior_hull": 0, "body_back": 0, "interior_turret": 1, "turret_back": 1, "interior_screens": 1}


def main(work):
    files = source_files(work)
    doc, blob = K.read_glb(files["source.glb"])
    worlds = world_matrices(doc)
    img = bpy.data.images.load(files["paint.png"], check_existing=False)
    iw, ih = img.size
    alpha = np.array(img.pixels[:], np.float32).reshape(ih, iw, 4)[::-1, :, 3]
    bpy.data.images.remove(img)
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    K.FRAME_OF.update(FRAMES)
    for key, names in (("turret", ("turret",)), ("body", ("body",))):
        ARMOUR[key] = bvh([t[0] for name in names for t in triangles(doc, blob, worlds, name)])
    plates = triangles(doc, blob, worlds, "turret")
    ARMOUR["plates"] = bvh([t[0] for t in plates if partition(t[0], t[2], doc) is None])
    SECTIONS.clear()

    hull()
    rim = {tuple(np.round(p, 4)): p for t in triangles(doc, blob, worlds, "driver_hatch_lid_in") for p in t[0]}
    hull_ceiling("interior_hull", [p for p in rim.values() if math.hypot(p[0] - 0.803, p[2] - 2.085) > 0.08])
    turret()
    ring_skin("interior_turret", plates)
    breech()
    quads = []
    for name, case in (("screen_gunner_sight", (62, 66, 58)), ("screen_commander_sight", BLUEGREY)):
        corner = {}
        for pts, uv, _ in triangles(doc, blob, worlds, name):
            for p, t in zip(pts, uv):
                corner[(round(t[0]), round(t[1]))] = p
        quads.append((name, (corner[(0, 0)], corner[(1, 0)], corner[(1, 1)], corner[(0, 1)]), case))
    screens(quads)
    fit_inside()
    for poly in K.NODES["interior_hull"]:
        if K.PARTS[poly["c"]]["asm"] == "shell_walls":
            # (their top edges a few millimetres through it, so no hairline opens along the joint)
            poly["p"] = [v3((p[0], hull_ceiling_y(p[2]) + 0.006 if p[1] > hull_ceiling_y(p[2]) - 0.004 else p[1], p[2]))
                         for p in poly["p"]]
    lids(doc, blob, worlds)
    rear_door(doc, blob, worlds)
    liners(doc, blob, worlds, alpha)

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
    print("triangles", counts, "total", sum(counts.values()))
    print("backing handed to the exterior paint:", len(OUTER), "faces")
    with open(os.path.join(work, "outer.json"), "w") as f:
        cut = [{"node": "turret", "p": t[0].tolist(), "keep_from": z} for t in plates
               for z in [partition(t[0], t[2], doc)] if z is not None]
        json.dump({"backing": OUTER, "door": door_surround(), "cut": cut}, f)
    with open(os.path.join(work, "parts.json"), "w") as f:
        json.dump(K.PARTS, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": list(islands.values())}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "merkava_interior"))

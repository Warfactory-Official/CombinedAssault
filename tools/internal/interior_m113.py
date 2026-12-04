"""M113 crew compartment: a clean inner shell (floor, hull sides, sponsons, roof, glacis, engine compartment, rear frame)
in place of the old benches-and-box interior, the crew fittings, linings for the hatches, ramp and rear door, one atlas
layout + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/interior_m113.py" -- <work dir>
    python tools/internal/interior_m113_paint.py <work dir>

Source = the model of commit SOURCE (before the rebuild), so a rerun does not stack on its own output.
Frame: pack (x port, y up, z forward). The model has the driver on the starboard (-x) side and the engine compartment to
port of him, mirrored from a real M113; the layout follows the model, whose hatches and sockets say so.
The geometry kit, atlas packing and AO bake come from interior_m1a2.py.
"""
import copy
import json
import math
import os
import subprocess
import sys

import bpy
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
from interior_m1a2 import (BLACKP, DSTEELP, STEELP, R, T, arc, asm, bolts, box, corners, cyl, dial, disc,  # noqa: E402
                           edgebolts, extrude, face, island, keys, knob, lamp, norm, paint, panel, punch, rot, switch,
                           triangles, tube, v3, world_matrices, basis)

ROOT = K.ROOT
PACK = K.PACK
SOURCE = "aa747405"

# ------------------------------------------------------------------ colours (sRGB)

MINT = (166, 184, 158)
MINTD = (138, 157, 132)
FLOOR = (132, 134, 126)
CUSHION = (106, 92, 62)
OLIVE = (98, 103, 66)
CANVAS = (150, 134, 98)
CARD = (152, 112, 74)
RED = (168, 40, 30)
GREY = (104, 108, 104)
DARK = (62, 66, 58)
INK = (30, 28, 24)
LIGHT = (226, 224, 208)
GLASS = (60, 108, 124)
YELLOW = (220, 180, 44)
AMBER, GREEN, REDL = K.AMBER, K.GREEN, K.REDL


def mint(d=None, **kw):
    return paint(MINT, "paint", d, **kw)


def mintd(d=None, **kw):
    return paint(MINTD, "paint", d, **kw)


def olive(d=None, **kw):
    return paint(OLIVE, "paint", d, **kw)


def canvas(d=None, **kw):
    return paint(CANVAS, "canvas", d, **kw)


def cushion(d=None, **kw):
    return paint(CUSHION, "canvas", d, **kw)


MINTP, MINTDP, OLIVEP, CANVASP, CUSHIONP = mint(), mintd(), olive(), canvas(), cushion()
REDP = paint(RED, "paint")
GREYP = paint(GREY, "metal")
DARKP = paint(DARK, "paint")
GLASSP = paint(GLASS, "glass")

# ------------------------------------------------------------------ measures (a centimetre or so inside the armour)

FLOOR_Y = 0.54
LOW_X = 0.92               # lower hull sides
LEDGE_Y = 1.19             # sponson floor
UP_X = 1.15                # upper hull sides
ROOF_Y = 2.08
REAR_Z = -2.335            # upper rear plate, beside the ramp
SILL_Z = -2.355            # lower rear plate
SILL_Y = 0.962
NOSE_Z = 2.30
# the belly's slopes rise through the floor's level at both ends: the floor follows them
KICK_REAR = ((-2.143, 0.54), (SILL_Z, 0.838))
KICK_NOSE = ((1.927, 0.54), (NOSE_Z, 0.795))
BULK_X, BULK_Z = -0.04, 0.28      # engine compartment: its side (toward the driver) and rear faces
BAY_X, BAY_Z = -0.668, 1.735       # the engine bay's corner under the driver's feet
RAMP_X, RAMP_TOP = 1.0, 2.035     # ramp opening
CARGO = (0.757, -1.637, -0.463, 2.1435)                 # half width, z0, z1, collar top
CUPOLA = ((0.153, 0.153), 0.458, 24, 2.2355, 0.265)     # centre xz, radius, sides, collar top, roof open aft of z
HATCH = ((-0.73, 1.04), 0.334, 16, 2.2552)              # driver's
TROOP_Z = (-0.35, -0.80, -1.25, -1.70)


def gz(y):
    """z of the glacis lining at height y."""
    return NOSE_Z - 0.854 * (y - 1.0)


def gy(z):
    return 1.0 + (NOSE_Z - z) / 0.854


GLACIS_N = norm((0.0, 0.854, 1.0))      # out of the glacis

# ------------------------------------------------------------------ helpers


def quad(n, pts, spec, toward, isl=None):
    return face(n, [v3(p) for p in pts], spec, toward=toward, isl=isl)


def plate(n, y, x0, x1, z0, z1, spec, up=True, isl=None):
    c = ((x0 + x1) / 2, y + (1 if up else -1), (z0 + z1) / 2)
    return quad(n, [(x0, y, z0), (x1, y, z0), (x1, y, z1), (x0, y, z1)], spec, c, isl)


def wall_x(n, x, zy, spec, face_to, isl=None):
    """Polygon of (z, y) points in the plane x, facing x = face_to."""
    cz, cy = np.mean(zy, axis=0)
    return quad(n, [(x, y, z) for z, y in zy], spec, (face_to, cy, cz), isl)


def wall_z(n, z, xy, spec, face_to, isl=None):
    cx, cy = np.mean(xy, axis=0)
    return quad(n, [(x, y, z) for x, y in xy], spec, (cx, cy, face_to), isl)


def on_glacis(n, x0, x1, y0, y1, spec, lift=0.0, inward=True, isl=None):
    pts = [(x0, y0, gz(y0) + lift), (x1, y0, gz(y0) + lift), (x1, y1, gz(y1) + lift), (x0, y1, gz(y1) + lift)]
    mid = np.mean(pts, axis=0)
    return quad(n, pts, spec, mid + GLACIS_N * (-1 if inward else 1), isl)


def sheet(w, h, c=MINT, extra=(), bolts_every=0.24, **kw):
    """Painted plate of the shell: a pressed panel with a bolted rim."""
    d = []
    if min(w, h) > 0.2:
        d = [panel(0, 0, w - 0.07, h - 0.07), edgebolts(0.022, bolts_every, 0.0065)]
    return paint(c, "paint", d + list(extra), **kw)


def deck(w, h):
    """Aluminium tread plate."""
    return paint(FLOOR, "floor", [["tread", 0, 0, w - 0.06, h - 0.06], corners(0.025, 0.008)], density=0.85)


# ------------------------------------------------------------------ shell

def floor(n):
    asm("shell_floor")
    for x0, x1 in ((-LOW_X, -0.31), (-0.31, 0.31), (0.31, LOW_X)):
        for z0, z1 in ((KICK_REAR[0][0], -1.55), (-1.55, -0.75), (-0.75, BULK_Z)):
            plate(n, FLOOR_Y, x0, x1, z0, z1, deck(x1 - x0, z1 - z0))
        (z0, y0), (z1, y1) = KICK_REAR
        quad(n, [(x0, y0, z0), (x1, y0, z0), (x1, y1, z1), (x0, y1, z1)], deck(x1 - x0, 0.36), ((x0 + x1) / 2, 2.0, -1.0))
    for x0, x1, z0, z1 in ((-LOW_X, -0.48, BULK_Z, 1.05), (-0.48, BULK_X, BULK_Z, 1.05), (-LOW_X, -0.48, 1.05, BAY_Z),
                           (-0.48, BULK_X, 1.05, BAY_Z), (-LOW_X, BAY_X, BAY_Z, KICK_NOSE[0][0])):
        plate(n, FLOOR_Y, x0, x1, z0, z1, deck(x1 - x0, z1 - z0))
    (z0, y0), (z1, y1) = KICK_NOSE
    quad(n, [(-LOW_X, y0, z0), (BAY_X, y0, z0), (BAY_X, y1, z1), (-LOW_X, y1, z1)], deck(0.26, 0.45), (-0.8, 2.0, 1.5))


def walls(n):
    asm("shell_walls")
    for s in (1, -1):
        zs = [REAR_Z, -1.55, -0.75, BULK_Z] + ([1.08] if s < 0 else [])
        for k, (z0, z1) in enumerate(zip(zs, zs[1:])):
            foot = [(KICK_REAR[1][0], KICK_REAR[1][1]), KICK_REAR[0]] if k == 0 else [(z0, FLOOR_Y)]
            wall_x(n, s * LOW_X, foot + [(z1, FLOOR_Y), (z1, LEDGE_Y), (foot[0][0], LEDGE_Y)], sheet(z1 - z0, 0.65), 0)
            plate(n, LEDGE_Y, min(s * LOW_X, s * UP_X), max(s * LOW_X, s * UP_X), z0, z1, sheet(0.23, z1 - z0, MINTD))
            wall_x(n, s * UP_X, [(z0, LEDGE_Y), (z1, LEDGE_Y), (z1, ROOF_Y), (z0, ROOF_Y)], sheet(z1 - z0, 0.89), 0)
        if s < 0:
            z0 = zs[-1]
            wall_x(n, -LOW_X, [(z0, FLOOR_Y), KICK_NOSE[0], KICK_NOSE[1], (NOSE_Z, 1.0), (gz(LEDGE_Y), LEDGE_Y), (z0, LEDGE_Y)],
                   sheet(NOSE_Z - z0, 0.65), 0)
            quad(n, [(-LOW_X, LEDGE_Y, z0), (-UP_X, LEDGE_Y, z0), (-UP_X, LEDGE_Y, gz(LEDGE_Y)),
                     (-LOW_X, LEDGE_Y, gz(LEDGE_Y))], sheet(0.23, 1.0, MINTD), (-1.0, 3.0, 1.5))
            wall_x(n, -UP_X, [(z0, LEDGE_Y), (gz(LEDGE_Y), LEDGE_Y), (gz(ROOF_Y), ROOF_Y), (z0, ROOF_Y)],
                   sheet(0.6, 0.89), 0)


def rear_frame(n):
    asm("shell_rear")
    for x0, x1 in ((-LOW_X, 0.0), (0.0, LOW_X)):
        foot = KICK_REAR[1][1]
        wall_z(n, SILL_Z, [(x0, foot), (x1, foot), (x1, SILL_Y), (x0, SILL_Y)], mintd([bolts([(u, 0.0) for u in (-0.4, -0.13, 0.13, 0.4)])]), 0)
    for s in (1, -1):
        wall_z(n, REAR_Z, [(s * RAMP_X, LEDGE_Y), (s * UP_X, LEDGE_Y), (s * UP_X, ROOF_Y), (s * RAMP_X, ROOF_Y)],
               sheet(0.15, 0.89, MINTD), 0)
        # the sponson's end below the ledge, and the reveal of the ramp opening
        wall_z(n, REAR_Z, [(s * LOW_X, LEDGE_Y - 0.12), (s * RAMP_X, LEDGE_Y - 0.12), (s * RAMP_X, LEDGE_Y),
                           (s * LOW_X, LEDGE_Y)], MINTDP, 0)
        wall_x(n, s * RAMP_X, [(REAR_Z, SILL_Y), (-2.40, SILL_Y), (-2.40, RAMP_TOP), (REAR_Z, RAMP_TOP)], MINTDP, 0)
        wall_x(n, s * LOW_X, [(REAR_Z, SILL_Y), (SILL_Z, SILL_Y), (SILL_Z, LEDGE_Y), (REAR_Z, LEDGE_Y)], MINTP, 0)
        plate(n, SILL_Y, min(s * LOW_X, s * RAMP_X), max(s * LOW_X, s * RAMP_X), -2.40, REAR_Z, MINTDP)
    wall_z(n, REAR_Z, [(-RAMP_X, RAMP_TOP), (RAMP_X, RAMP_TOP), (RAMP_X, ROOF_Y), (-RAMP_X, ROOF_Y)], mintd(), 0)
    # (dark: from outside it is the shadow in the hinge gap)
    wall_z(n, -2.399, [(-RAMP_X, SILL_Y - 0.012), (RAMP_X, SILL_Y - 0.012), (RAMP_X, SILL_Y + 0.016), (-RAMP_X, SILL_Y + 0.016)],
           paint((34, 36, 32), "rubber"), 0)
    plate(n, RAMP_TOP, -RAMP_X, RAMP_X, -2.40, REAR_Z, MINTDP, up=False)
    plate(n, SILL_Y, -LOW_X, LOW_X, -2.40, SILL_Z, paint(FLOOR, "floor"))


def front(n):
    asm("shell_front")
    on_glacis(n, -UP_X, BAY_X, LEDGE_Y, ROOF_Y, sheet(0.49, 1.17))
    on_glacis(n, -LOW_X, BAY_X, 1.0, LEDGE_Y, MINTP)
    on_glacis(n, BAY_X, BULK_X, gy(BAY_Z), ROOF_Y, sheet(0.62, 0.54))
    wall_z(n, NOSE_Z, [(-LOW_X, KICK_NOSE[1][1]), (BAY_X, KICK_NOSE[1][1]), (BAY_X, 1.0), (-LOW_X, 1.0)], mintd(), 0)
    wall_z(n, BAY_Z, [(BAY_X, FLOOR_Y), (BULK_X, FLOOR_Y), (BULK_X, gy(BAY_Z)), (BAY_X, gy(BAY_Z))], sheet(0.62, 1.12), 0)
    wall_x(n, BAY_X, [(BAY_Z, FLOOR_Y), KICK_NOSE[0], KICK_NOSE[1], (NOSE_Z, 1.0), (gz(LEDGE_Y), LEDGE_Y), (BAY_Z, gy(BAY_Z))],
           sheet(0.5, 0.8, MINTD), -2)
    # what shows above the engine bay when the glacis panel is off: the engine compartment, not the crew's side
    dark = paint(DARK, "paint", [["slots", 0, 0.05, 1.0, 0.14, 12], edgebolts(0.025, 0.2, 0.008)], density=0.6)
    on_glacis(n, -0.695, 0.695, 1.63, 2.0, dark, lift=0.0075, inward=False)
    for s in (1, -1):
        on_glacis(n, min(s * 0.652, s * 0.695), max(s * 0.652, s * 0.695), 1.2, 1.63, DARKP, lift=0.0075, inward=False)


def hole_pieces(poly, centre, r, sides):
    return punch(poly, centre, r, sides)


def roof(n):
    asm("shell_roof")
    cw, cz0, cz1, _ = CARGO
    front_z = gz(ROOF_Y)
    cells = []
    for z0, z1 in ((REAR_Z, cz0), (cz1, CUPOLA[4]), (CUPOLA[4], front_z)):
        for x0, x1 in ((-UP_X, -0.40), (-0.40, 0.40), (0.40, UP_X)):
            cells.append((x0, x1, z0, z1))
    cells += [(-UP_X, -cw, cz0, cz1), (cw, UP_X, cz0, cz1)]
    for x0, x1, z0, z1 in cells:
        poly = [v3((x0, ROOF_Y, z0)), v3((x1, ROOF_Y, z0)), v3((x1, ROOF_Y, z1)), v3((x0, ROOF_Y, z1))]
        pieces = [poly]
        if z0 >= cz1 - 1e-6 and z1 <= CUPOLA[4] + 1e-6:
            pieces = [q for p in pieces for q in punch(p, CUPOLA[0], CUPOLA[1], CUPOLA[2])]
        if z1 > CUPOLA[4] + 1e-6:
            pieces = [q for p in pieces for q in punch(p, HATCH[0], HATCH[1], HATCH[2])]
        spec = sheet(x1 - x0, z1 - z0)
        isl = island(spec, basis((0, -1, 0)))
        for p in pieces:
            if K.area_of(p) > 1e-5:
                face(n, p, None, toward=(float(np.mean([q[0] for q in p])), 0.0, float(np.mean([q[2] for q in p]))), isl=isl)


def ring_points(centre, r, sides, y, cut=None):
    """Corners of a hatch opening, as the roof was punched; cut: nothing forward of that z (a straight edge there)."""
    pts = [(centre[0] + r * math.cos(2 * math.pi * k / sides), centre[1] + r * math.sin(2 * math.pi * k / sides))
           for k in range(sides)]
    out = []
    for i, (x0, z0) in enumerate(pts):
        x1, z1 = pts[(i + 1) % sides]
        if cut is None or z0 <= cut:
            out.append((x0, y, z0))
        if cut is not None and (z0 <= cut) != (z1 <= cut):
            f = (cut - z0) / (z1 - z0)
            out.append((x0 + (x1 - x0) * f, y, cut))
    return out


def collar(n, pts, y0, y1, centre, spec):
    isl = None
    for i, a in enumerate(pts):
        b = pts[(i + 1) % len(pts)]
        mid = ((a[0] + b[0]) / 2, (y0 + y1) / 2, (a[2] + b[2]) / 2)
        toward = (mid[0] * 0.2 + centre[0] * 0.8, mid[1], mid[2] * 0.2 + centre[1] * 0.8)
        face(n, [v3((a[0], y0, a[2])), v3((b[0], y0, b[2])), v3((b[0], y1, b[2])), v3((a[0], y1, a[2]))], spec, toward=toward)


def roof_beams(n):
    """The roof plates' joints hang a centimetre under the lining: cross beams over them."""
    asm("shell_beams")
    for z, spans in ((-0.235, ((-UP_X, -0.15), (0.46, UP_X))), (0.59, ((-UP_X, BULK_X),))):
        for x0, x1 in spans:
            beam = mintd([bolts([(u, 0.0) for u in np.arange(-(x1 - x0) / 2 + 0.07, (x1 - x0) / 2 - 0.05, 0.2)], 0.007)])
            box(n, ((x0 + x1) / 2, 2.072, z), (x1 - x0, 0.024, 0.08), MINTDP, faces={"-y": beam}, skip=("+y",))
        if z > 0:
            box(n, ((0.62 + UP_X) / 2, 2.072, z), (UP_X - 0.62, 0.024, 0.08), MINTDP, skip=("+y",))


def openings(n):
    asm("shell_collar")
    cw, cz0, cz1, ctop = CARGO
    rect = [(-cw, ROOF_Y, cz0), (cw, ROOF_Y, cz0), (cw, ROOF_Y, cz1), (-cw, ROOF_Y, cz1)]
    collar(n, rect, ROOF_Y, ctop, (0.0, (cz0 + cz1) / 2), mintd())
    cup = ring_points(CUPOLA[0], CUPOLA[1], CUPOLA[2], ROOF_Y)
    collar(n, cup, ROOF_Y, CUPOLA[3], CUPOLA[0], mintd())
    drv = ring_points(HATCH[0], HATCH[1], HATCH[2], ROOF_Y)
    collar(n, drv, ROOF_Y, HATCH[3], HATCH[0], mintd())
    asm("seals")
    for ring in (rect, ring_points(CUPOLA[0], CUPOLA[1], CUPOLA[2], ROOF_Y, CUPOLA[4]), drv):
        tube(n, [(x, ROOF_Y - 0.004, z) for x, _, z in ring], 0.011, BLACKP, closed=True)


def bulkhead(n):
    asm("shell_bulkhead")
    spec = sheet(1.19, 1.54, bolts_every=0.3)
    isl = island(spec, basis((0, 0, -1)))
    wall_z(n, BULK_Z, [(BULK_X, FLOOR_Y), (LOW_X, FLOOR_Y), (LOW_X, LEDGE_Y), (BULK_X, LEDGE_Y)], None, 0, isl)
    wall_z(n, BULK_Z, [(BULK_X, LEDGE_Y), (UP_X, LEDGE_Y), (UP_X, ROOF_Y), (BULK_X, ROOF_Y)], None, 0, isl)
    wall_x(n, BULK_X, [(BULK_Z, FLOOR_Y), (BAY_Z, FLOOR_Y), (BAY_Z, gy(BAY_Z)), (gz(ROOF_Y), ROOF_Y), (BULK_Z, ROOF_Y)],
           sheet(1.45, 1.54, bolts_every=0.3), -2)


# ------------------------------------------------------------------ fittings

def jerry_can(n, c, s, spec, r=None):
    x, y, z = c
    box(n, c, s, spec, ch=0.022, faces={k: paint(spec["c"], "paint", [["cross", 0, -0.02, s[2] * 0.72, s[1] * 0.62]])
                                         for k in ("+x", "-x")})
    top = y + s[1] / 2
    tube(n, [(x, top - 0.004, z - s[2] * 0.22), (x, top + 0.028, z - s[2] * 0.18), (x, top + 0.028, z + s[2] * 0.12),
             (x, top - 0.004, z + s[2] * 0.16)], 0.008, spec)
    cyl(n, (x, top - 0.004, z + s[2] * 0.33), (x, top + 0.024, z + s[2] * 0.33), 0.022, DSTEELP, n=8)


def ammo_can(n, c, s, label, side="-x"):
    face_spec = olive([R(0, s[1] * 0.28, s[2] * 0.9, 0.008, DARK), T(0, -0.012, 0.024, label, LIGHT)])
    box(n, c, s, OLIVEP, faces={side: face_spec, "+y": olive([R(0, 0, s[0] * 0.3, s[2] * 0.5, DARK)])})
    x, y, z = c
    box(n, (x, y + s[1] / 2 + 0.006, z), (s[0] * 0.5, 0.014, 0.05), DSTEELP)


def helmet(n, c, r=0.095):
    x, y, z = c
    spec = olive()
    cyl(n, (x, y, z), (x, y + 0.045, z), r, spec, n=9, r1=r * 0.94, cap1=False)
    cyl(n, (x, y + 0.045, z), (x, y + 0.092, z), r * 0.94, spec, n=9, r1=r * 0.5)


def bottle(n, c, r, h, spec, label=None, front=(-1, 0, 0)):
    """Extinguisher standing at c (foot), with its valve and clamps."""
    x, y, z = c
    side = dict(spec, d=[["bands", 0.5]] if label is None else [T(0, 0.02, 0.026, label, LIGHT)])
    cyl(n, (x, y, z), (x, y + h, z), r, side, n=9, front=front)
    cyl(n, (x, y + h - 0.004, z), (x, y + h + 0.045, z), r * 0.34, DSTEELP, n=6)
    box(n, (x, y + h + 0.056, z), (r * 1.1, 0.024, r * 0.45), BLACKP)


def rifle(n, s, y, z0):
    """M16 racked along the hull side, muzzle forward."""
    x = s * 1.115
    black = paint((46, 48, 46), "metal")
    extrude(n, [(z0, y - 0.065), (z0 + 0.22, y - 0.02), (z0 + 0.22, y + 0.028), (z0, y + 0.018)], x - 0.016, x + 0.016, BLACKP)
    box(n, (x, y + 0.006, z0 + 0.34), (0.038, 0.062, 0.25), black)
    box(n, (x, y + 0.05, z0 + 0.35), (0.016, 0.022, 0.13), black)
    box(n, (x, y - 0.06, z0 + 0.385), (0.026, 0.078, 0.05), black, r=rot(0, -12, 0))
    cyl(n, (x, y + 0.006, z0 + 0.46), (x, y + 0.006, z0 + 0.70), 0.028, paint((40, 42, 40), "rubber", [["bands", 0.03]]), n=7)
    cyl(n, (x, y + 0.006, z0 + 0.69), (x, y + 0.006, z0 + 0.92), 0.010, black, n=5)
    box(n, (x, y + 0.036, z0 + 0.735), (0.012, 0.05, 0.022), black)
    for z in (z0 + 0.28, z0 + 0.585):
        box(n, (s * 1.133, y - 0.016, z), (0.036, 0.026, 0.03), MINTDP)


def benches(n):
    for s in (1, -1):
        name = "bench_port" if s > 0 else "bench_stbd"
        asm(name)
        end = 0.0 if s > 0 else -0.06
        zmid = (-2.14 + end) / 2
        length = end + 2.14
        front_face = mintd([panel(0, 0.0, length - 0.08, 0.15), bolts([(u, 0.085) for u in (-0.85, -0.42, 0.0, 0.42, 0.85)])])
        box(n, (s * 0.762, (FLOOR_Y + 0.724) / 2, zmid), (0.316, 0.724 - FLOOR_Y, length), MINTDP,
            faces={("-x" if s > 0 else "+x"): front_face})
        box(n, (s * 0.728, 0.730, (-2.20 + end) / 2), (0.40, 0.014, end + 2.21), MINTP)
        for z in TROOP_Z:
            top = cushion([R(0, 0, 0.29, 0.35, (78, 66, 44), o=0, hollow=1), R(0, 0, 0.27, 0.01, (84, 72, 48))])
            box(n, (s * 0.724, 0.766, z), (0.372, 0.06, 0.425), CUSHIONP, ch=0.022, faces={"+y": top})
        # stowage locker at the ramp end
        lid = mint([panel(0, 0, 0.25, 0.2), ["bolts", [[0.1, 0.0], [-0.1, 0.0]], 0.009]])
        box(n, (s * 0.762, 0.783, -2.067), (0.316, 0.092, 0.265), MINTDP, faces={"+y": lid})


def backrests(n):
    for s in (1, -1):
        asm("backrest_port" if s > 0 else "backrest_stbd")
        front_face = "-x" if s > 0 else "+x"
        for z in TROOP_Z:
            pad = cushion([R(0, 0, 0.27, 0.12, (78, 66, 44), o=0, hollow=1)])
            box(n, (s * 0.942, 1.44, z), (0.044, 0.185, 0.35), CUSHIONP, ch=0.018, faces={front_face: pad})
        end = -0.12
        tube(n, [(s * 0.972, 1.49, -1.93), (s * 0.972, 1.49, end)], 0.012, STEELP)
        for z in (-1.92, -1.475, -1.025, -0.575, -0.13):
            tube(n, [(s * 0.972, LEDGE_Y - 0.004, z), (s * 0.972, 1.49, z)], 0.010, MINTDP)


def sponsons(n):
    ledge = LEDGE_Y
    # port, rear to front: cans, belts of ammunition, bedrolls, rations, a helmet
    asm("stow_port")
    jerry_can(n, (1.065, ledge + 0.19, -2.235), (0.15, 0.38, 0.135), paint(RED, "paint"))
    jerry_can(n, (1.065, ledge + 0.19, -2.075), (0.15, 0.38, 0.135), OLIVEP)
    for k, z in enumerate((-1.83, -1.55)):
        ammo_can(n, (1.072, ledge + 0.095, z), (0.15, 0.19, 0.25), ".50 CAL" if k else "5.56 MM")
    ammo_can(n, (1.072, ledge + 0.265, -1.70), (0.145, 0.15, 0.27), "7.62 MM")
    roll = canvas([["bands", 0.17]])
    cyl(n, (1.068, ledge + 0.081, -1.37), (1.068, ledge + 0.081, -0.88), 0.081, roll, n=9, axial=True)
    cyl(n, (1.075, ledge + 0.223, -1.33), (1.075, ledge + 0.223, -0.95), 0.07, paint(OLIVE, "canvas", [["bands", 0.12]]), n=8,
        axial=True)
    card = paint(CARD, "canvas", [T(0, 0.025, 0.03, "RATIONS", INK), T(0, -0.025, 0.021, "12 MEALS", INK)])
    box(n, (1.072, ledge + 0.11, -0.64), (0.15, 0.22, 0.33), paint(CARD, "canvas"), faces={"-x": card})
    helmet(n, (1.056, ledge + 0.218, -0.64), 0.088)
    asm("first_aid")
    box(n, (1.105, 1.59, -0.20), (0.092, 0.18, 0.24), canvas(), faces={"-x": canvas([["cross", 0, 0.012, 0.1, 0.1],
                                                                                   R(0, -0.075, 0.2, 0.012, (98, 84, 56))])})
    asm("water_can")
    box(n, (1.072, ledge + 0.13, -0.28), (0.145, 0.26, 0.20), OLIVEP, ch=0.022,
        faces={"-x": olive([T(0, 0, 0.03, "WATER", LIGHT)])})
    cyl(n, (1.06, ledge + 0.255, -0.22), (1.06, ledge + 0.285, -0.22), 0.025, BLACKP, n=8)
    # starboard: radios forward beside the driver's end, packs, tools
    asm("radios")
    face_a = olive([dial(-0.12, 0.025, 0.032, 0.6), dial(-0.035, 0.025, 0.032, 0.2), knob(0.06, 0.03), knob(0.12, 0.03),
                    switch(-0.1, -0.055), switch(-0.04, -0.055), lamp(0.03, -0.055, GREEN),
                    R(0.11, -0.055, 0.075, 0.035, DARK)], flat=(0.36, 0.2))
    box(n, (-1.07, ledge + 0.11, -0.04), (0.155, 0.22, 0.40), OLIVEP, faces={"+x": face_a}, ch=0.016)
    face_b = olive([keys(-0.08, 0.0, 0.12, 0.08, 3, 4), knob(0.045, 0.0, 0.02), knob(0.11, 0.0, 0.02)])
    box(n, (-1.072, ledge + 0.282, -0.07), (0.15, 0.12, 0.31), OLIVEP, faces={"+x": face_b})
    tube(n, [(-0.995, ledge + 0.06, 0.12), (-0.99, ledge + 0.0, 0.17), (-1.0, ledge + 0.05, 0.21),
             (-1.035, ledge + 0.13, 0.20)], 0.009, BLACKP)
    box(n, (-1.05, ledge + 0.15, 0.205), (0.05, 0.14, 0.045), BLACKP)
    asm("stow_stbd")
    for z, h, w, spec in ((-0.52, 0.30, 0.30, CANVASP), (-0.86, 0.26, 0.32, paint(OLIVE, "canvas"))):
        pack = paint(spec["c"], "canvas", [R(-w * 0.22, 0, 0.028, h * 0.92, (88, 76, 52)),
                                           R(w * 0.22, 0, 0.028, h * 0.92, (88, 76, 52)), R(0, -h * 0.2, w * 0.7, 0.008, (92, 80, 56))])
        box(n, (-1.072, ledge + h / 2, z), (0.15, h, w), spec, ch=0.03, faces={"+x": pack})
        box(n, (-1.072, ledge + h + 0.012, z), (0.135, 0.03, w * 0.9), spec, ch=0.012)
    tool = olive([panel(0, 0, 0.4, 0.11), T(0, 0, 0.032, "TOOL KIT", LIGHT)])
    box(n, (-1.07, ledge + 0.085, -1.34), (0.155, 0.17, 0.48), OLIVEP, faces={"+x": tool})
    tube(n, [(-1.07, ledge + 0.168, -1.45), (-1.07, ledge + 0.2, -1.43), (-1.07, ledge + 0.2, -1.25),
             (-1.07, ledge + 0.168, -1.23)], 0.008, DSTEELP)
    cyl(n, (-1.072, ledge + 0.077, -1.98), (-1.072, ledge + 0.077, -1.63), 0.077, canvas([["bands", 0.14]]), n=9, axial=True)
    ammo_can(n, (-1.07, ledge + 0.095, -2.16), (0.15, 0.19, 0.26), "5.56 MM", side="+x")


def side_walls(n):
    for s in (1, -1):
        asm("rifles_port" if s > 0 else "rifles_stbd")
        rifle(n, s, 1.735, -2.02)
        rifle(n, s, 1.745, -0.90 if s > 0 else -1.02)
        asm("conduit_port" if s > 0 else "conduit_stbd")
        front_end = 0.27 if s > 0 else 0.45
        tube(n, [(s * 1.13, 2.03, -2.33), (s * 1.13, 2.03, front_end)], 0.017, BLACKP)
        if s < 0:
            box(n, (-1.118, 1.997, 0.475), (0.066, 0.092, 0.085), MINTDP)
        tube(n, [(s * 1.132, 1.975, -2.33), (s * 1.132, 1.975, front_end)], 0.011, MINTDP)
        for z in (-2.1, -1.45, -0.75, -0.05):
            box(n, (s * 1.134, 2.01, z), (0.034, 0.085, 0.03), MINTDP)
        asm("intercom_port" if s > 0 else "intercom_stbd")
        for z in (-1.88, -0.95) if s > 0 else (-1.62, 0.12):
            f = mintd([knob(-0.025, 0.012, 0.016), lamp(0.035, 0.012, AMBER, 0.008), R(0, -0.032, 0.08, 0.012, DARK)])
            box(n, (s * 1.115, 1.88, z), (0.072, 0.115, 0.13), MINTDP, faces={("-x" if s > 0 else "+x"): f})


def ceiling_fittings(n):
    asm("domes")
    for x, z in ((0.62, -2.10), (-0.62, -2.10), (0.93, 0.06)):
        cyl(n, (x, ROOF_Y + 0.004, z), (x, ROOF_Y - 0.032, z), 0.072, MINTDP, n=10, cap1=paint((70, 74, 68), "paint"))
        cyl(n, (x, ROOF_Y - 0.030, z), (x, ROOF_Y - 0.048, z), 0.046, paint((238, 232, 196), "glass"), n=9, r1=0.032)
    asm("straps")
    strap = paint((112, 84, 56), "canvas")
    for x, z in ((0.30, -2.05), (-0.30, -2.05), (-0.42, -0.38), (0.86, -1.80), (-0.86, -1.06)):
        if abs(x) > 0.8:
            continue
        tube(n, [(x, ROOF_Y + 0.004, z - 0.022), (x, 1.935, z - 0.032), (x, 1.89, z), (x, 1.935, z + 0.032),
                 (x, ROOF_Y + 0.004, z + 0.022)], 0.009, strap)
    asm("heater_duct")
    box(n, (0.0, ROOF_Y - 0.022, -2.24), (0.9, 0.044, 0.14), mintd([["slots", 0, 0, 0.7, 0.02, 14]]),
        faces={"-y": mintd([["slots", 0, 0, 0.76, 0.08, 16]])})


def commander(n):
    # one chair on a pedestal under the pad: carried off a post beside it, the pad and the back rest read as two loose parts
    # (a little to starboard and no wider than this: the port troops' shins and elbows come right up to it)
    x, z = 0.128, -0.36
    asm("cdr_seat")
    cyl(n, (x, FLOOR_Y - 0.004, z), (x, 0.566, z), 0.085, GREYP, n=10)
    cyl(n, (x, 0.562, z), (x, 0.715, z), 0.038, GREYP, n=8)
    box(n, (x, 0.722, z), (0.20, 0.022, 0.23), MINTDP)
    top = cushion([R(0, 0, 0.17, 0.19, (78, 66, 44), o=0, hollow=1)])
    box(n, (x, 0.763, z), (0.235, 0.062, 0.26), CUSHIONP, ch=0.024, faces={"+y": top})
    for s in (1, -1):
        sx = x + s * 0.072
        tube(n, [(sx, 0.722, z - 0.10), (sx, 0.735, z - 0.148), (sx, 1.27, z - 0.148)], 0.014, GREYP)
    back = cushion([R(0, 0, 0.17, 0.14, (78, 66, 44), o=0, hollow=1)])
    box(n, (x, 1.21, z - 0.12), (0.235, 0.21, 0.055), CUSHIONP, ch=0.022,
        faces={"+z": back, "-z": mintd([panel(0, 0, 0.17, 0.13), corners(0.028, 0.008)])})


def engine_face(n):
    """The engine compartment's rear face, toward the troops: access door, warning, extinguisher."""
    asm("engine_door")
    door = mint([panel(0, 0.30, 0.38, 0.40), panel(0, -0.24, 0.38, 0.52), edgebolts(0.025, 0.2, 0.008),
                 R(-0.17, 0.33, 0.022, 0.09, DARK), R(-0.17, -0.3, 0.022, 0.09, DARK)])
    box(n, (0.265, 1.175, BULK_Z - 0.006), (0.46, 1.10, 0.014), MINTDP, faces={"-z": door})
    for y in (0.95, 1.52):
        tube(n, [(0.43, y - 0.045, BULK_Z - 0.012), (0.43, y - 0.045, 0.245), (0.43, y + 0.045, 0.245),
                 (0.43, y + 0.045, BULK_Z - 0.012)], 0.009, DSTEELP)
        box(n, (0.075, y + 0.1, BULK_Z - 0.019), (0.09, 0.045, 0.014), DSTEELP)
    asm("danger_sign")
    sign = paint((228, 226, 214), "paint", [R(0, 0, 0.405, 0.215, RED, hollow=1), T(0, 0.062, 0.052, "DANGER", RED),
                                           T(0, 0.008, 0.029, "CARBON MONOXIDE GAS", RED),
                                           T(0, -0.040, 0.022, "OPEN HATCHES BEFORE", INK),
                                           T(0, -0.074, 0.022, "RUNNING ENGINE", INK)], density=1.6, unique=True)
    box(n, (0.735, 1.52, BULK_Z - 0.005), (0.425, 0.235, 0.012), MINTDP, faces={"-z": sign})
    asm("bulk_extinguisher")
    bottle(n, (0.84, 0.93, 0.208), 0.062, 0.34, REDP, "CO2", front=(0, 0, -1))
    for y in (1.0, 1.19):
        box(n, (0.84, y, 0.252), (0.145, 0.028, 0.06), DSTEELP)
    asm("bulk_vent")
    box(n, (0.80, 1.85, BULK_Z - 0.011), (0.46, 0.22, 0.024), MINTDP,
        faces={"-z": mintd([["slots", 0, 0, 0.38, 0.14, 11], corners(0.018, 0.007)])})
    asm("bulk_box")
    box(n, (0.585, 1.04, BULK_Z - 0.035), (0.17, 0.24, 0.072), MINTDP, ch=0.016,
        faces={"-z": mintd([panel(0, 0, 0.12, 0.19), lamp(0.03, 0.06, REDL), switch(-0.03, 0.06), knob(0, -0.04, 0.025)])})
    tube(n, [(0.585, 1.155, 0.245), (0.585, 1.33, 0.26), (0.66, 1.38, 0.262), (0.98, 1.38, 0.262), (1.09, 1.45, 0.262),
             (1.13, 1.7, 0.262), (1.13, 1.96, 0.262)], 0.013, BLACKP)


def rear_stowage(n):
    asm("rear_corner")
    for s, label in ((1, "RAMP"), (-1, "EXIT")):
        f = paint((226, 190, 52), "paint", [T(0, 0, 0.026, label, INK)])
        box(n, (s * 1.075, 1.93, REAR_Z + 0.006), (0.12, 0.05, 0.014), MINTDP, faces={"+z": f})
    asm("ramp_valve")
    box(n, (1.075, 1.75, REAR_Z + 0.032), (0.115, 0.20, 0.07), MINTDP, ch=0.018,
        faces={"+z": mintd([knob(0, 0.045, 0.018), T(0, -0.035, 0.02, "RAMP", INK)])})
    tube(n, [(1.075, 1.74, REAR_Z + 0.062), (1.075, 1.76, REAR_Z + 0.105), (0.99, 1.835, REAR_Z + 0.11)], 0.011, DSTEELP)
    cyl(n, (0.99, 1.835, REAR_Z + 0.11), (0.95, 1.87, REAR_Z + 0.112), 0.021, REDP, n=8)
    asm("rear_extinguisher")
    bottle(n, (-1.075, 1.46, REAR_Z + 0.07), 0.058, 0.34, REDP, None, front=(0, 0, 1))
    box(n, (-1.075, 1.55, REAR_Z + 0.02), (0.13, 0.026, 0.05), DSTEELP)


def driver(n):
    x = -0.65
    asm("drv_seat")
    cyl(n, (x, FLOOR_Y - 0.004, 0.76), (x, 0.575, 0.76), 0.13, GREYP, n=10)
    cyl(n, (x, 0.57, 0.76), (x, 0.727, 0.76), 0.048, GREYP, n=8)
    box(n, (x, 0.728, 0.78), (0.30, 0.024, 0.34), MINTDP)
    box(n, (x, 0.768, 0.795), (0.38, 0.062, 0.39), BLACKP, ch=0.022, faces={"+y": paint((40, 36, 30), "vinyl", [["ribs", 5, "u"]])})
    tube(n, [(x + 0.13, 0.73, 0.66), (x + 0.13, 0.75, 0.60), (x + 0.13, 1.30, 0.585)], 0.016, GREYP)
    tube(n, [(x - 0.13, 0.73, 0.66), (x - 0.13, 0.75, 0.60), (x - 0.13, 1.30, 0.585)], 0.016, GREYP)
    box(n, (x, 1.21, 0.622), (0.37, 0.46, 0.062), BLACKP, ch=0.025,
        faces={"+z": paint((40, 36, 30), "vinyl", [["ribs", 6]]),
               "-z": paint((196, 200, 188), "paint", [panel(0, 0, 0.27, 0.34), corners(0.035, 0.009)])})
    tube(n, [(x + 0.145, 0.73, 0.66), (x + 0.235, 0.71, 0.62), (x + 0.235, 0.90, 0.585)], 0.009, DSTEELP)
    cyl(n, (x + 0.235, 0.895, 0.586), (x + 0.235, 0.925, 0.579), 0.022, BLACKP, n=8)
    # laterals: two sticks from the floor linkage to black grips between the knees
    asm("steering")
    box(n, (x, 0.585, 1.60), (0.37, 0.09, 0.13), MINTDP, ch=0.022)
    for s in (1, -1):
        sx = x + s * 0.105
        foot, bend, top = (sx, 0.60, 1.595), (sx, 1.06, 1.46), (sx + s * 0.012, 1.40, 1.315)
        tube(n, [foot, bend], 0.017, paint((168, 170, 162), "metal"))
        mid = tuple(np.add(bend, np.subtract(top, bend) * 0.42))
        tube(n, [bend, mid], 0.015, paint((168, 170, 162), "metal"))
        cyl(n, mid, top, 0.029, BLACKP, n=8)
        cyl(n, top, tuple(np.add(top, np.subtract(top, mid) * 0.09)), 0.019, STEELP, n=6)
        tube(n, [(sx, 0.78, 1.545), (sx, 0.66, 1.65), (sx, 0.615, 1.65)], 0.009, DSTEELP)
    asm("pedals")
    holes = paint((158, 156, 146), "metal", [["bolts", [[u, v] for u in (-0.022, 0.022) for v in (-0.062, -0.021, 0.02, 0.061)], 0.011]])
    box(n, (-0.885, 0.70, 1.62), (0.07, 0.19, 0.022), DSTEELP, r=rot(0, 28, 0), faces={"-z": holes})
    tube(n, [(-0.885, 0.68, 1.635), (-0.885, 0.62, 1.70), (-0.885, FLOOR_Y - 0.004, 1.70)], 0.011, DSTEELP)
    box(n, (-0.43, 0.68, 1.62), (0.10, 0.085, 0.024), BLACKP, r=rot(0, 25, 0))
    tube(n, [(-0.43, 0.678, 1.624), (-0.43, 0.62, BAY_Z + 0.004)], 0.012, DSTEELP)
    # instrument panel on the hull side, turned to the seat
    asm("drv_panel")
    gauges = paint((184, 200, 176), "paint", [
        dial(-0.09, 0.06, 0.033, 0.15), dial(0.005, 0.06, 0.028, 0.55), dial(0.095, 0.062, 0.028, 0.35),
        dial(-0.075, -0.035, 0.050, 0.7), dial(0.075, -0.035, 0.050, 0.25), dial(0.0, -0.048, 0.022, 0.5),
        switch(-0.135, 0.025), lamp(0.0, 0.003, AMBER, 0.008), lamp(-0.13, -0.105, REDL, 0.008), switch(-0.045, -0.105),
        switch(0.015, -0.105), lamp(0.075, -0.105, GREEN, 0.008), switch(0.135, -0.095), corners(0.014, 0.0055)],
        density=1.6, unique=True)
    turn = rot(-31, 0, 0)
    box(n, (-0.99, 1.50, 1.545), (0.33, 0.27, 0.055), MINTDP, r=turn, ch=0.016, faces={"-z": gauges}, )
    tube(n, [(-1.02, 1.37, 1.57), (-1.07, 1.30, 1.60), (-UP_X, 1.28, 1.60)], 0.015, MINTDP)
    tube(n, [(-0.97, 1.62, 1.565), (-1.06, 1.68, 1.55), (-UP_X, 1.69, 1.54)], 0.012, MINTDP)
    asm("master_switch")
    plate_ = mintd([R(0, 0.055, 0.19, 0.062, RED), T(0, 0.055, 0.044, "MASTER", LIGHT), knob(-0.04, -0.035, 0.024),
                    switch(0.05, -0.035)], density=1.5)
    box(n, (-0.868, 1.00, 1.50), (0.108, 0.21, 0.23), MINTDP, ch=0.018, faces={"+x": plate_})
    tube(n, [(-0.87, 1.102, 1.50), (-0.91, 1.17, 1.52), (-0.975, 1.23, 1.54), (-1.005, 1.30, 1.55), (-1.005, 1.356, 1.55)],
         0.017, BLACKP)
    tube(n, [(-0.868, 0.90, 1.55), (-0.885, 0.87, 1.70), (-0.905, 0.865, 1.87), (-LOW_X, 0.865, 1.90)], 0.014, BLACKP)
    # warning lights under the front vision block
    asm("drv_lights")
    box(n, (x - 0.06, 1.752, 1.565), (0.30, 0.066, 0.052), mint(), ch=0.0,
        faces={"-z": mint([lamp(-0.105, 0.006, REDL, 0.011), lamp(-0.055, 0.006, REDL, 0.011), lamp(-0.005, 0.006, AMBER, 0.011),
                           knob(0.055, 0.004, 0.012), knob(0.108, 0.004, 0.015)], density=1.5)})
    for dx in (-0.13, 0.13):
        box(n, (x - 0.06 + dx, 1.756, 1.614), (0.024, 0.024, 0.05), MINTDP)
    periscopes(n)
    asm("range_selector")
    box(n, (BULK_X - 0.036, 0.97, 1.35), (0.08, 0.17, 0.15), MINTDP, ch=0.018,
        faces={"-x": mintd([R(0, 0, 0.022, 0.12, DARK), corners(0.018, 0.007)])})
    tube(n, [(BULK_X - 0.074, 0.99, 1.35), (-0.14, 1.05, 1.36), (-0.145, 1.19, 1.385)], 0.012, GREYP)
    cyl(n, (-0.145, 1.18, 1.383), (-0.146, 1.235, 1.393), 0.032, BLACKP, n=9, r1=0.022)
    asm("drv_extinguisher")
    bottle(n, (-1.083, 1.255, 0.425), 0.060, 0.35, paint((150, 152, 148), "metal"), None, front=(1, 0, 0))
    for y in (1.33, 1.52):
        box(n, (-1.108, y, 0.425), (0.092, 0.028, 0.135), DSTEELP)
    box(n, (-1.083, 1.222, 0.425), (0.135, 0.07, 0.135), MINTDP)
    asm("map_pouch")
    box(n, (-0.882, 1.02, 0.43), (0.075, 0.23, 0.26), CANVASP, ch=0.022,
        faces={"+x": canvas([R(0, 0.05, 0.25, 0.012, (98, 84, 56)), ["bolts", [[0.0, 0.01]], 0.011]])})
    box(n, (-0.888, 1.155, 0.42), (0.012, 0.075, 0.18), paint(LIGHT, "paint", [R(0, 0, 0.14, 0.006, (130, 140, 120))]),
        r=rot(0, 7, 0))


def periscopes(n):
    """Vision blocks behind the five windows round the driver's hatch (azimuths as outside, from +x toward the bow)."""
    asm("periscopes")
    (cx, cz) = HATCH[0]
    for az, r, y in ((-9, 0.405, 2.032), (40, 0.425, 2.022), (90, 0.414, 1.935), (140, 0.425, 2.022), (189, 0.40, 2.032)):
        a = math.radians(az)
        out = np.array((math.cos(a), 0.0, math.sin(a)))
        c = np.array((cx, y, cz)) + out * r
        turn = rot(math.degrees(math.atan2(out[0], out[2])), 0, 0)
        inner = mint([["glass", 0, 0.004, 0.14, 0.048]], density=1.4)
        box(n, c, (0.18, 0.082, 0.052), MINTDP, r=turn, faces={"-z": inner})
        side = np.array((math.cos(a + math.pi / 2), 0.0, math.sin(a + math.pi / 2)))
        for s in (1, -1):
            p = c + side * s * 0.098 - out * 0.008
            cyl(n, p - (0, 0.028, 0), p + (0, 0.012, 0), 0.010, DSTEELP, n=5)
        if az == 90:
            box(n, c + np.array((0, 0.046, -0.012)), (0.15, 0.02, 0.05), MINTP, r=turn)
        else:
            box(n, (c[0] - out[0] * 0.004, (c[1] + 0.04 + ROOF_Y + 0.004) / 2, c[2] - out[2] * 0.004),
                (0.15, ROOF_Y + 0.004 - c[1] - 0.036, 0.034), MINTDP, r=turn)


def engine_side(n):
    """The engine compartment as the driver sees it: cover plates and the engine bay's end."""
    asm("side_cover")
    cover = mint([panel(0, 0.2, 0.62, 0.34), panel(0, -0.22, 0.62, 0.34), edgebolts(0.03, 0.17, 0.008),
                  R(-0.27, 0.2, 0.022, 0.08, DARK), R(-0.27, -0.22, 0.022, 0.08, DARK)])
    box(n, (BULK_X - 0.006, 1.22, 0.72), (0.014, 0.84, 0.72), MINTDP, faces={"-x": cover})
    asm("fire_pull")
    warn = paint((226, 190, 52), "paint", [T(0, 0.016, 0.024, "FIRE EXT", INK), T(0, -0.016, 0.02, "PULL HANDLE", INK)],
                 density=1.5)
    box(n, (BULK_X - 0.006, 1.80, 0.92), (0.014, 0.078, 0.19), MINTDP, faces={"-x": warn})
    tube(n, [(BULK_X - 0.004, 1.715, 0.92), (-0.085, 1.715, 0.92)], 0.010, REDP)
    cyl(n, (-0.085, 1.715, 0.875), (-0.085, 1.715, 0.965), 0.012, REDP, n=6)
    asm("side_pipes")
    tube(n, [(BULK_X - 0.012, 1.88, 0.40), (-0.075, 1.87, 0.46), (-0.075, 1.87, 1.28), (-0.09, 1.75, 1.45),
             (-0.12, 1.55, 1.64), (-0.14, 1.42, BAY_Z + 0.004)], 0.019, BLACKP)
    tube(n, [(BULK_X - 0.013, 0.72, 0.31), (-0.065, 0.68, 0.45), (-0.065, 0.66, 1.10), (-0.12, 0.62, 1.55),
             (-0.14, 0.62, BAY_Z + 0.004)], 0.016, MINTDP)
    asm("air_cleaner")
    drum = mintd([["bands", 0.11]])
    cyl(n, (-0.43, 1.27, BAY_Z - 0.085), (-0.15, 1.27, BAY_Z - 0.085), 0.083, drum, n=10, axial=True)
    for dx in (-0.39, -0.19):
        box(n, (dx, 1.27, BAY_Z - 0.04), (0.028, 0.19, 0.085), DSTEELP)
    asm("bay_cover")
    box(n, (-0.35, 0.95, BAY_Z - 0.008), (0.50, 0.34, 0.018), MINTDP,
        faces={"-z": mint([panel(0, 0, 0.4, 0.24), corners(0.025, 0.01), T(0, 0.06, 0.03, "ENGINE ACCESS", INK)])})


# ------------------------------------------------------------------ hatches, ramp, door

def cargo_lid(node, s):
    """Lining of one leaf of the cargo hatch (s: +1 port)."""
    asm("cargo_lid_port" if s > 0 else "cargo_lid_stbd")
    cw, cz0, cz1, _ = CARGO
    x0, x1 = sorted((s * 0.012, s * 0.745))
    z0, z1 = cz0 + 0.012, cz1 - 0.012
    spec = mint([panel(0, 0.29, 0.58, 0.46), panel(0, -0.29, 0.58, 0.46), edgebolts(0.028, 0.19, 0.008)], density=0.9)
    plate(node, 2.1438, x0, x1, z0, z1, spec, up=False)
    for z in (-1.40, -0.70):
        box(node, (s * 0.38, 2.1355, z), (0.56, 0.016, 0.05), MINTDP)
    tube(node, [(s * 0.075, 2.145, -1.14), (s * 0.075, 2.115, -1.12), (s * 0.075, 2.115, -0.98), (s * 0.075, 2.145, -0.96)],
         0.010, BLACKP)
    box(node, (s * 0.07, 2.1315, -1.30), (0.06, 0.024, 0.09), DSTEELP)
    if s > 0:
        # the leaves meet over a seal, so no daylight shows between them
        plate(node, 2.1420, -0.022, 0.022, cz0 - 0.014, cz1 + 0.014, BLACKP, up=False)


def disc_lid(node, centre, y, r, sides, handle_z):
    face(node, [v3((centre[0] + r * math.cos(2 * math.pi * k / sides), y, centre[1] + r * math.sin(2 * math.pi * k / sides)))
                for k in range(sides)],
         mint([["ring", 0, 0, r * 0.78, 0.014, [112, 130, 108]],
               ["bolts", [[r * 0.89 * math.cos(a), r * 0.89 * math.sin(a)] for a in np.linspace(0, 6.283, 9)[:-1]], 0.009]]),
         toward=(centre[0], y - 3, centre[1]))
    cyl(node, (centre[0], y + 0.003, centre[1]), (centre[0], y - 0.014, centre[1]), r * 0.42, BLACKP, n=12,
        cap1=paint((40, 36, 30), "vinyl", [["radial", 0, 0, r * 0.4, 8]]))
    x, z = centre[0], handle_z
    tube(node, [(x - 0.09, y + 0.004, z), (x - 0.07, y - 0.034, z), (x + 0.07, y - 0.034, z), (x + 0.09, y + 0.004, z)],
         0.010, BLACKP)


def hatch_linings():
    cargo_lid("cargo_hatch_l_in", 1)
    cargo_lid("cargo_hatch_r_in", -1)
    asm("cupola_lid")
    disc_lid("cupola_hatch_lid_in", (0.153, 0.151), 2.2362, 0.454, 24, 0.44)
    asm("driver_lid")
    disc_lid("driver_hatch_lid_in", (-0.73, 1.04), 2.2556, 0.335, 16, 1.27)


def ramp_lining():
    n = "ramp_in"
    asm("shell_ramp")
    z = -2.372
    x0, x1, y0, y1 = -0.995, 0.995, 0.9655, 2.030
    hx0, hx1, hy0, hy1 = -0.717, 0.237, 1.141, 1.974
    for a, b, c, d, extra in ((x0, hx0, y0, y1, ()), (hx1, x1, y0, y1, ()), (hx0, hx1, y0, hy0, ()), (hx0, hx1, hy1, y1, ())):
        spec = sheet(b - a, d - c, extra=extra) if min(b - a, d - c) > 0.2 else mint([edgebolts(0.016, 0.16, 0.0055)])
        wall_z(n, z, [(a, c), (b, c), (b, d), (a, d)], spec, 0)
    for x in (hx0, hx1):
        wall_x(n, x, [(z, hy0), (-2.470, hy0), (-2.470, hy1), (z, hy1)], MINTDP, -0.24)
    for y, up in ((hy0, True), (hy1, False)):
        plate(n, y, hx0, hx1, -2.470, z, MINTDP, up=up)
    asm("ramp_ribs")
    grip = paint((92, 96, 90), "floor", [["tread", 0, 0, 0.62, 0.07]])
    for y in (1.28, 1.52, 1.76):
        box(n, (0.615, y, z + 0.008), (0.66, 0.085, 0.018), MINTDP, faces={"+z": grip})
        box(n, (-0.856, y, z + 0.008), (0.19, 0.085, 0.018), MINTDP, faces={"+z": paint((92, 96, 90), "floor", [["tread", 0, 0, 0.14, 0.07]])})
    box(n, (0.0, 1.055, z + 0.008), (1.9, 0.07, 0.018), MINTDP, faces={"+z": paint((92, 96, 90), "floor", [["tread", 0, 0, 1.84, 0.05]])})
    asm("ramp_handle")
    tube(n, [(0.80, 1.592, z - 0.004), (0.80, 1.605, z + 0.045), (0.80, 1.688, z + 0.045), (0.80, 1.70, z - 0.004)], 0.012, DSTEELP)
    for x, y in ((0.93, 1.93), (-0.93, 1.93), (0.93, 1.16), (-0.93, 1.16)):
        box(n, (x, y, z + 0.012), (0.085, 0.052, 0.026), DSTEELP)
        cyl(n, (x, y, z + 0.022), (x, y, z + 0.04), 0.017, REDP, n=7)


def door_lining():
    n = "rear_door_in"
    asm("shell_door")
    z = -2.4665
    x0, x1, y0, y1 = -0.710, 0.230, 1.150, 1.965
    wall_z(n, z, [(x0, y0), (x1, y0), (x1, y1), (x0, y1)],
           mint([panel(0, 0.19, 0.76, 0.30), panel(0, -0.19, 0.76, 0.30), edgebolts(0.026, 0.155, 0.0075),
                 T(-0.09, 0.19, 0.045, "WATCH YOUR HEAD", INK)], density=1.1), 0)
    asm("door_latch")
    box(n, (0.145, 1.50, z + 0.016), (0.10, 0.13, 0.034), MINTDP, ch=0.0, faces={"+z": mintd([corners(0.016, 0.007)])})
    tube(n, [(0.145, 1.50, z + 0.03), (0.145, 1.50, z + 0.07), (0.145, 1.40, z + 0.075)], 0.013, DSTEELP)
    cyl(n, (0.145, 1.41, z + 0.075), (0.145, 1.335, z + 0.077), 0.021, BLACKP, n=8)
    for y in (1.30, 1.73):
        tube(n, [(0.145, 1.50 + (0.06 if y > 1.5 else -0.06), z + 0.012), (0.19, y, z + 0.012), (0.228, y, z + 0.012)],
             0.009, STEELP)
    for y in (1.27, 1.86):
        box(n, (-0.665, y, z + 0.012), (0.095, 0.07, 0.026), DSTEELP)


def build():
    n = "interior"
    floor(n)
    walls(n)
    rear_frame(n)
    front(n)
    roof(n)
    roof_beams(n)
    openings(n)
    bulkhead(n)
    benches(n)
    backrests(n)
    sponsons(n)
    side_walls(n)
    ceiling_fittings(n)
    commander(n)
    engine_face(n)
    rear_stowage(n)
    driver(n)
    engine_side(n)
    hatch_linings()
    ramp_lining()
    door_lining()


# ------------------------------------------------------------------ source model

# new nodes for the linings -> the node each rides on
LININGS = {"cargo_hatch_l_in": "cargo_hatch_l", "cargo_hatch_r_in": "cargo_hatch_r", "cupola_hatch_lid_in": "cupola_hatch_lid",
           "driver_hatch_lid_in": "driver_hatch_lid", "ramp_in": "ramp_leaf", "rear_door_in": "rear_door_leaf"}
FRAMES = {"interior": 0}


def source_files(work):
    """The source model, given the interior's own material and the nodes the linings go in."""
    os.makedirs(work, exist_ok=True)
    out = {}
    for name, rel in (("source.glb", "models/ground/m113/m113.glb"), ("paint.png", "textures/ground/m113/m113.png")):
        path = os.path.join(work, name)
        data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{rel}"], check=True, capture_output=True).stdout
        with open(path, "wb") as f:
            f.write(data)
        out[name] = path
    sys.path.insert(0, os.path.join(ROOT, "tools"))
    import glb
    doc, blob = glb.read(out["source.glb"])
    if not any(m["name"] == "interior_decor" for m in doc["materials"]):
        doc["images"].append({"mimeType": "image/png", "name": "m113_interior",
                              "extras": {"resourceLocation": "combinedassault:textures/ground/m113/m113_interior.png"}})
        doc["textures"].append({"sampler": len(doc["samplers"]), "source": len(doc["images"]) - 1})
        doc["samplers"].append({"magFilter": 9728, "minFilter": 9984})
        # two-sided like every material of this model
        doc["materials"].append({"doubleSided": True, "name": "interior_decor", "alphaMode": "OPAQUE",
                                 "pbrMetallicRoughness": {"baseColorTexture": {"index": len(doc["textures"]) - 1},
                                                          "metallicFactor": 0}})
        index = {node["name"]: i for i, node in enumerate(doc["nodes"])}
        holder = doc["meshes"][doc["nodes"][index["interior"]]["mesh"]]
        for name, parent in LININGS.items():
            mesh = copy.deepcopy(holder)
            mesh["name"] = name
            doc["meshes"].append(mesh)
            doc["nodes"].append({"name": name, "mesh": len(doc["meshes"]) - 1})
            doc["nodes"][index[parent]].setdefault("children", []).append(len(doc["nodes"]) - 1)
        glb.write(out["source.glb"], doc, blob)
    return out


def main(work):
    files = source_files(work)
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    K.FRAME_OF.update(FRAMES)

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
    print("triangles", counts, "total", sum(counts.values()))
    with open(os.path.join(work, "parts.json"), "w") as f:
        json.dump(K.PARTS, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": list(islands.values())}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "m113_interior"))

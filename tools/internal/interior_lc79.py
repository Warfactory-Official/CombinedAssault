"""Cab of the Land Cruiser 79 single cab, after trucks built from 2002 to 2006 (the dash Toyota replaced in 2007): tan plastic,
flat instrument cluster, round vents, cassette radio, heater sliders, window winders, a five speed floor shift.

    blender -b --factory-startup --python "$PWD/tools/internal/interior_lc79.py" -- <work dir>
    python tools/internal/interior_lc79_paint.py <work dir> [--out dir]

Source = the model of commit SOURCE under its old name, toyota_hilux, so a rerun does not stack on its own output.
Frame: pack (x port, y up, z forward). Left-hand drive: the driver sits to port (+x). The truck is about 1.45 times life
size across, while heights follow the riders.
Wheel, pedals, gear lever and handbrake are nodes of their own, turned by the vehicle's animation controller; the door
linings and window frames ride on the doors; dials are the slot mesh of the live panel (lc79_dash.py).
The geometry kit, atlas packing and AO bake come from interior_m1a2.py, helpers from interior_kamaz.py and interior_hilux.py.
The cab shares the truck's one sheet: the exterior is packed in its top rows (a second sheet would drop the damage tiles).
Surfaces marked `body` are the truck's own painted steel: they take the paint variants (camouflage) as the outside does.
"""
import copy
import json
import math
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
import lc79_dash as D  # noqa: E402
from interior_hilux import frame_of, lean  # noqa: E402
from interior_kamaz import blocks, lattice, opened, pad, quad, spots, strip, torus, wheel_of  # noqa: E402
from interior_m1a2 import R, box, cyl, norm, paint, rot, tube, v3  # noqa: E402

asm = K.asm
ROOT = K.ROOT
PACK = K.PACK
SOURCE = "46e05ddf"
OLD = ("models/ground/toyota_hilux/toyota_hilux.glb", "textures/ground/toyota_hilux/toyota_hilux.png", "textures/ground/toyota_hilux/toyota_hilux_paint.png")
VEHICLE = "toyota_land_cruiser_79"
OUTER = "toyota_1968_hilux"                # material of the truck's drawn meshes in the source
TOP = 224                  # rows of the 1024 sheet the exterior gets

# ------------------------------------------------------------------ colours (sRGB), from photos of the old dash and its parts

BODY = (197, 182, 146)     # the truck's own paint: the beige most of them wore
TAN = (176, 146, 128)      # dash
TAND = (150, 124, 109)     # its lower half, column
PADC = (112, 100, 91)      # dash pad
CARD = (138, 118, 107)     # door cards, seat sides
CLOTH = (166, 162, 158)    # seat cloth
WHEELC = (134, 126, 115)   # steering wheel
HEAD = (206, 200, 186)     # headlining
BLACK = (32, 31, 31)
GLOSS = (20, 20, 21)
MAT = (98, 87, 78)         # rubber floor
STEEL = (122, 122, 120)
CHROME = (192, 193, 194)
RED = (172, 38, 30)
LIGHT = (222, 220, 208)
GOLD = (206, 170, 88)

# big plain trim has no outline: each facet would look like a tile
PLAIN = dict(noedge=True)
BODYP = paint(BODY, "paint", density=0.6, body=True, **PLAIN)
TANP, TANDP, PADP = paint(TAN, "vinyl"), paint(TAND, "vinyl"), paint(PADC, "vinyl")
TANF, TANDF = paint(TAN, "vinyl", [["grain"]], density=0.9, **PLAIN), paint(TAND, "vinyl", [["grain"]], density=0.8, **PLAIN)
PADF = paint(PADC, "vinyl", [["grain"]], density=0.8, **PLAIN)
CARDP, CLOTHP = paint(CARD, "vinyl"), paint(CLOTH, "canvas")
HEADP, BLACKP, DARKP = paint(HEAD, "canvas", density=0.45, **PLAIN), paint(BLACK, "rubber"), paint((44, 43, 42), "vinyl")
MATP, STEELP, CHROMEP = paint(MAT, "rubber", density=0.6, **PLAIN), paint(STEEL, "metal"), paint(CHROME, "metal")
WHEELP, REDP, BELTP = paint(WHEELC, "vinyl"), paint(RED, "paint"), paint((46, 45, 44), "canvas")
UNDERP = paint((46, 44, 42), "vinyl", **PLAIN)

# ------------------------------------------------------------------ measures (a few millimetres inside the old skin)

FLOOR_Y = 0.484
DOOR_X = 1.1125            # the doors' inner skin; the old one lies at 1.116
EDGE_X = 1.109             # edge of floor, roof and rear wall
REAR_Z, ARCH_Z, ARCH_X = -0.261, 1.163, 0.845          # rear wall; the wheel arches' rear faces, outboard of ARCH_X
SILL_Y, ROOF_Y, UNDER_Y = 1.486, 2.119, 1.200          # window sill, headlining, underside of the dash
SEAT_X = 0.589             # as the riders' sockets
EYE = (1.892, 0.155)       # (y, z) of the riders' eyes


def toe_z(y):
    """The bulkhead's lining."""
    return 1.179 + (y - 0.492) * 0.1945


# ------------------------------------------------------------------ shell

def shell(n):
    asm("shell_floor")
    ribs = paint(MAT, "rubber", [["ribmat", 0.036]], density=0.62, **PLAIN)
    for s in (1, -1):
        quad(n, [(0, FLOOR_Y, REAR_Z), (s * EDGE_X, FLOOR_Y, REAR_Z), (s * EDGE_X, FLOOR_Y, 0.480), (0, FLOOR_Y, 0.480)], MATP, (s * 0.5, 3, 0))
        quad(n, [(s * 0.200, FLOOR_Y, 0.480), (s * EDGE_X, FLOOR_Y, 0.480), (s * EDGE_X, FLOOR_Y, ARCH_Z), (s * 0.200, FLOOR_Y, ARCH_Z)], ribs, (s * 0.6, 3, 0))
        quad(n, [(s * 0.200, FLOOR_Y, ARCH_Z), (s * ARCH_X, FLOOR_Y, ARCH_Z), (s * ARCH_X, FLOOR_Y, toe_z(FLOOR_Y)), (s * 0.200, FLOOR_Y, toe_z(FLOOR_Y))], MATP, (s * 0.6, 3, 0))
        # bulkhead, and the wheel arches beside it
        quad(n, [(0, FLOOR_Y, toe_z(FLOOR_Y)), (s * ARCH_X, FLOOR_Y, toe_z(FLOOR_Y)), (s * ARCH_X, 0.800, toe_z(0.800)), (0, 0.800, toe_z(0.800))], MATP, (s * 0.4, 1, -2))
        quad(n, [(0, 0.800, toe_z(0.800)), (s * ARCH_X, 0.800, toe_z(0.800)), (s * ARCH_X, UNDER_Y, toe_z(UNDER_Y)), (0, UNDER_Y, toe_z(UNDER_Y))], UNDERP, (s * 0.4, 1, -2))
        quad(n, [(s * ARCH_X, FLOOR_Y, ARCH_Z), (s * EDGE_X, FLOOR_Y, ARCH_Z), (s * EDGE_X, UNDER_Y, ARCH_Z), (s * ARCH_X, UNDER_Y, ARCH_Z)], TANDF, (s, 1, -2))
        quad(n, [(s * ARCH_X, FLOOR_Y, ARCH_Z), (s * ARCH_X, FLOOR_Y, toe_z(FLOOR_Y)), (s * ARCH_X, UNDER_Y, toe_z(UNDER_Y)), (s * ARCH_X, UNDER_Y, ARCH_Z)], TANDF, (0, 1, 1.2))
    asm("tunnel")
    for s in (1, -1):
        quad(n, [(0, 0.585, 0.540), (s * 0.165, 0.585, 0.540), (s * 0.165, 0.585, toe_z(0.585)), (0, 0.585, toe_z(0.585))], MATP, (0, 3, 1))
        quad(n, [(s * 0.165, 0.585, 0.540), (s * 0.165, 0.585, toe_z(0.585)), (s * 0.200, FLOOR_Y, toe_z(FLOOR_Y)), (s * 0.200, FLOOR_Y, 0.480)], MATP, (s * 3, 1, 1))
        quad(n, [(0, 0.585, 0.540), (s * 0.165, 0.585, 0.540), (s * 0.200, FLOOR_Y, 0.480), (0, FLOOR_Y, 0.480)], MATP, (0, 1.5, -2))
    asm("step_plates")
    for s in (1, -1):
        box(n, (s * 1.074, FLOOR_Y + 0.004, 0.450), (0.066, 0.010, 1.380), STEELP, faces={"+y": paint(STEEL, "metal", [["treadplate"]], density=0.6)}, skip=("-y",))

    asm("shell_rear")
    for s in (1, -1):
        quad(n, [(0, FLOOR_Y, REAR_Z), (s * EDGE_X, FLOOR_Y, REAR_Z), (s * EDGE_X, 1.470, REAR_Z), (0, 1.470, REAR_Z)], paint(TAND, "canvas", density=0.4, **PLAIN), (0, 1.2, 3))
        quad(n, [(0, 1.470, REAR_Z), (s * EDGE_X, 1.470, REAR_Z), (s * EDGE_X, 1.6455, REAR_Z), (0, 1.6455, REAR_Z)], BODYP, (0, 1.2, 3))
    box(n, (0, 1.470, REAR_Z + 0.003), (2 * EDGE_X - 0.02, 0.020, 0.012), TANDP, skip=("-z",))
    asm("seal_rear")
    tube(n, [(s * x, y, -0.262) for s, x, y in ((1, 1.032, 1.649), (1, 0.953, 2.016), (0, 0, 2.042), (-1, 0.953, 2.016), (-1, 1.032, 1.649))], 0.012, BLACKP, closed=True)

    asm("shell_roof")
    zs = (REAR_Z + 0.001, 0.120, 0.505)
    for z0, z1 in zip(zs, zs[1:]):
        for s in (1, -1):
            quad(n, [(0, ROOF_Y, z0), (s * EDGE_X, ROOF_Y, z0), (s * EDGE_X, ROOF_Y, z1), (0, ROOF_Y, z1)], HEADP, (0, 0, 0))
    box(n, (0, ROOF_Y - 0.002, 0.508), (2 * 1.070, 0.014, 0.024), paint((170, 164, 152), "vinyl"))
    for x in (0.0, 0.72, -0.72):
        box(n, (x, ROOF_Y - 0.001, 0.124), (0.60, 0.008, 0.016), paint((178, 172, 160), "vinyl"))


# the windscreen: its frame comes to a point amidships at the foot and is straight at the head
def glass_foot(x):
    """(y, z) of the pane's lower edge."""
    t = abs(x) / 1.118
    return 1.598 - 0.013 * t, 1.113 - 0.147 * t


GLASS_HEAD = (2.135, 0.548)


def screen_seal(n):
    asm("seal_screen")
    ridge = lambda x: (x, 1.6195 - 0.0235 * abs(x), 1.083 - 0.1215 * abs(x))
    for s in (1, -1):
        tube(n, [(s * 1.080, 2.110, 0.540), (s * 1.080, 1.800, 0.776), (s * 1.080, 1.612, 0.918)], 0.009, BLACKP)
    tube(n, [ridge(1.070), ridge(0.55), ridge(0.0), ridge(-0.55), ridge(-1.070)], 0.011, BLACKP)


# ------------------------------------------------------------------ dash

# section of the dash: (y, z); flat across, the top reaches forward to the cowl
UP1, UP2, UP3 = (1.588, 0.834), (1.572, 0.808), (1.384, 0.824)
LO1, LO2, LO3 = (1.374, 0.840), (1.222, 0.870), (UNDER_Y, 0.894)
DASH_X = 1.104


def cowl_z(x):
    return 1.103 - 0.1295 * abs(x)


UPPER, LOWER = frame_of(UP3, UP2), frame_of(LO2, LO1)          # (frame, middle of the face); local v runs up the face


def on_dash(frame, x, v, lift=0.0):
    m, mid = frame
    return mid + (x, 0.0, 0.0) + m[:, 1] * v + m[:, 2] * lift


def dash_box(n, frame, x, v, w, h, t, spec, front=None, **kw):
    """Block standing t proud of a dash face."""
    box(n, on_dash(frame, x, v, t / 2 - 0.005), (w, h, t + 0.010), spec, r=frame[0], faces={"+z": front} if front else None, skip=("-z",), **kw)


# the live panel's pieces: [(corners, (u, v) of each)]
SCREEN = []


def drum(n, base, m, r, h, spec, cap, r1=None, sides=16):
    """Short round body standing on a panel; the kit's cylinders have too few sides to pass for a gauge."""
    r1 = r if r1 is None else r1
    ring = lambda q, t: [base + m[:, 0] * math.sin(2 * math.pi * k / sides) * q + m[:, 1] * math.cos(2 * math.pi * k / sides) * q + m[:, 2] * t for k in range(sides)]
    lo, hi = ring(r, 0.0), ring(r1, h)
    mid = base + m[:, 2] * h / 2
    for k in range(sides):
        j = (k + 1) % sides
        quad(n, [lo[k], lo[j], hi[j], hi[k]], spec, mid + ((lo[k] + lo[j]) / 2 - base) * 9)
    K.face(n, hi, cap, toward=base + m[:, 2] * 3, frame=(m[:, 0], m[:, 1]))


def vent(n, x, v=0.0, r=0.054, w=0.150, h=0.158):
    """Round outlet in a square bezel."""
    m = UPPER[0]
    dash_box(n, UPPER, x, v, w, h, 0.016, TANP, paint(TAN, "vinyl", [["bezel", r]], density=1.4))
    drum(n, on_dash(UPPER, x, v, 0.010), m, r, 0.011, BLACKP, paint(GLOSS, "vinyl", [["roundvent", r * 0.94]], density=2.2, **PLAIN), r1=r * 0.94)


def dash(n):
    asm("dash_body")
    xs = (-DASH_X, -0.55, 0.0, 0.55, DASH_X)
    for a, b in zip(xs, xs[1:]):
        mid = (a + b) / 2
        quad(n, [(a, 1.590, cowl_z(a)), (b, 1.590, cowl_z(b)), (b, *UP1), (a, *UP1)], PADF, (mid, 4, 1))
        for p, q, spec, see in ((UP1, UP2, PADF, (mid, 3, -1)), (UP2, UP3, TANF, (mid, 1.8, -1)), (UP3, LO1, UNDERP, (mid, 0.6, 0)),
                                (LO1, LO2, TANDF, (mid, 1.3, -1)), (LO2, LO3, TANDF, (mid, 0.9, -1))):
            quad(n, [(a, *p), (b, *p), (b, *q), (a, *q)], spec, see)
        quad(n, [(a, *LO3), (b, *LO3), (b, UNDER_Y, ARCH_Z), (a, UNDER_Y, ARCH_Z)], UNDERP, (mid, 0, 1))
    quad(n, [(-ARCH_X, UNDER_Y, ARCH_Z), (ARCH_X, UNDER_Y, ARCH_Z), (ARCH_X, UNDER_Y, toe_z(UNDER_Y)), (-ARCH_X, UNDER_Y, toe_z(UNDER_Y))], UNDERP, (0, 0, 1.2))
    for s in (1, -1):
        quad(n, [(s * DASH_X, *q) for q in ((1.590, cowl_z(DASH_X)), UP1, UP2, UP3, LO1, LO2, LO3, (UNDER_Y, ARCH_Z - 0.06))], TANDP, (s * 4, 1.4, 1.0))

    asm("vents")
    vent(n, 1.005)
    vent(n, -1.005)
    for x in (0.246, -0.266):
        vent(n, x, 0.0, 0.050, 0.130)

    asm("dash_stack")
    dash_box(n, UPPER, -0.010, 0.0, 0.372, 0.166, 0.012, DARKP)
    dash_box(n, UPPER, -0.010, 0.030, 0.312, 0.084, 0.022, DARKP, paint((26, 26, 27), "metal", [["cassette", 0.312, 0.084]], density=4.0, unique=True))
    w, h, _ = D.FIELDS["radio"]
    pts, uv = [], []
    for a, b in ((0, 0), (1, 0), (1, 1), (0, 1)):
        pts.append((on_dash(UPPER, 0.0, 0.048 + h * (0.5 - b), 0.0235) + UPPER[0][:, 0] * (w * (a - 0.5))).tolist())
        uv.append(D.uv_field("radio", a, b))
    SCREEN.append((pts, uv))
    for s in (1, -1):
        c = on_dash(UPPER, -0.010 + s * 0.128, 0.024, 0.022)
        cyl(n, c, c + UPPER[0][:, 2] * 0.018, 0.0150, BLACKP, n=10, cap0=False, cap1=paint((40, 40, 41), "vinyl", [["dot"]], density=2.4))
    dash_box(n, UPPER, -0.010, -0.048, 0.312, 0.050, 0.018, DARKP, paint((30, 30, 31), "vinyl", [["rocker_row", 0.312, 0.050]], density=3.8, unique=True))
    asm("dash_heater")
    dash_box(n, LOWER, -0.010, 0.020, 0.460, 0.094, 0.014, DARKP, paint((30, 30, 31), "vinyl", [["heater", 0.460, 0.094]], density=3.6, unique=True))
    for v, u in ((0.0145, -0.028), (-0.0215, 0.036)):
        box(n, on_dash(LOWER, -0.010 - u, 0.020 + v, 0.018), (0.016, 0.020, 0.018), paint((206, 204, 194), "vinyl"), r=LOWER[0])
    c = on_dash(LOWER, -0.010 - 0.168, 0.020, 0.012)
    cyl(n, c, c + LOWER[0][:, 2] * 0.022, 0.026, BLACKP, n=12, cap0=False, r1=0.021, front=tuple(LOWER[0][:, 1]), cap1=paint((40, 40, 41), "vinyl", [["pointer"]], density=2.4))
    asm("dash_ashtray")
    dash_box(n, LOWER, -0.075, -0.052, 0.190, 0.036, 0.012, TANP, paint(TAN, "vinyl", [["drawer"]], density=1.8))
    dash_box(n, LOWER, 0.110, -0.052, 0.100, 0.036, 0.008, DARKP, paint((34, 34, 34), "vinyl", [["lighter"]], density=2.4))

    asm("dash_glovebox")
    dash_box(n, LOWER, -0.690, -0.002, 0.560, 0.138, 0.012, TANP, paint(TAN, "vinyl", [["lid"]], density=1.0))
    dash_box(n, LOWER, -0.690, 0.024, 0.062, 0.034, 0.022, DARKP, paint((36, 36, 36), "vinyl", [["latch"]], density=2.4))
    asm("dash_tray")
    dash_box(n, UPPER, -0.634, -0.004, 0.560, 0.126, 0.006, TANDP, paint((62, 54, 49), "vinyl", [["shelf", 0.560, 0.126]], density=1.2))
    dash_box(n, UPPER, -0.634, -0.066, 0.580, 0.014, 0.062, TANP)
    asm("grab_bar")
    bar = lambda x, lift: on_dash(UPPER, x, 0.046, lift)
    tube(n, [bar(-0.372, 0.0), bar(-0.384, 0.044), bar(-0.884, 0.044), bar(-0.896, 0.0)], 0.0165, TANP)

    asm("dash_driver")
    dash_box(n, LOWER, 0.970, 0.045, 0.240, 0.056, 0.014, DARKP, paint((30, 30, 31), "vinyl", [["driver_switches", 0.240, 0.056]], density=4.0, unique=True))
    dash_box(n, LOWER, 0.970, -0.030, 0.240, 0.088, 0.012, TANP, paint(TAN, "vinyl", [["slots_panel", 0.240, 0.088]], density=1.6))
    dash_box(n, LOWER, 0.589, 0.0, 0.320, 0.146, 0.010, TANP, paint(TAN, "vinyl", [["cover"]], density=0.9))
    c = on_dash(LOWER, 0.800, -0.026, -0.004)
    cyl(n, c, c + LOWER[0][:, 2] * 0.034, 0.013, STEELP, n=8)
    cyl(n, c + LOWER[0][:, 2] * 0.030, c + LOWER[0][:, 2] * 0.052, 0.019, TANDP, n=10, r1=0.021)

    binnacle(n)
    pod(n)


DIAL = frame_of((1.460, 0.812), (1.640, 0.857))[0]             # plane of the instruments
DIAL_C = v3((SEAT_X, 1.553, 0.794))          # clear of the dash's own face


def on_dial(dx, v, lift=0.0):
    """Point of the cluster's plane, dx to port of the driver's middle."""
    return DIAL_C + (dx, 0.0, 0.0) + DIAL[:, 1] * v + DIAL[:, 2] * lift


def binnacle(n):
    """Angular hood over the flat cluster, its top corners cut off."""
    asm("binnacle")
    ring = [(-0.262, -0.098), (-0.262, 0.036), (-0.208, 0.104), (0.208, 0.104), (0.262, 0.036), (0.262, -0.098)]
    inner = [(-0.243, -0.0865), (-0.243, 0.031), (-0.197, 0.0885), (0.197, 0.0885), (0.243, 0.031), (0.243, -0.0865)]
    reach = lambda v: 0.012 + 0.050 * (v + 0.098) / 0.202
    lip = [on_dial(x, v, reach(v)) for x, v in ring]
    rim = [on_dial(x, v, reach(v)) for x, v in inner]
    deep = [on_dial(x, v) for x, v in inner]
    # the hood runs down onto the top of the dash, and into its face below that
    back = [v3((p[0], 1.586, cowl_z(p[0]) - (0.060 if v > 0.05 else 0.120))) if v > 0 else v3((p[0], p[1], 0.850)) for p, (_, v) in zip(lip, ring)]
    out = DIAL[:, 2]
    for k in range(len(ring)):
        j = (k + 1) % len(ring)
        mid = (lip[k] + lip[j]) / 2
        away = DIAL_C + (mid - DIAL_C) * 6
        top = k in (1, 2, 3)
        quad(n, [lip[k], lip[j], back[j], back[k]], PADP if top else TANP, away)
        quad(n, [lip[k], lip[j], rim[j], rim[k]], TANP, DIAL_C + out * 4)
        quad(n, [rim[k], rim[j], deep[j], deep[k]], paint(BLACK, "vinyl"), on_dial(0, 0, 0.03))
    asm("dials")
    w, h, _ = D.FIELDS["cluster"]
    isl = quad(n, deep, paint((15, 15, 16), "flat2", [["cluster", w, h]], density=3.4, unique=True, noedge=True), DIAL_C + out * 4)
    assert isl is not None
    cut = [(-w / 2, -h / 2), (-w / 2, 0.034), (-0.192, h / 2), (0.192, h / 2), (w / 2, 0.034), (w / 2, -h / 2)]
    SCREEN.append(([on_dial(x, v, 0.0015).tolist() for x, v in cut], [D.uv_field("cluster", 0.5 - x / w, 0.5 - v / h) for x, v in cut]))
    # trip knob
    cyl(n, on_dial(-0.150, -0.066, 0.0), on_dial(-0.150, -0.066, 0.020), 0.006, BLACKP, n=6)


def pod(n):
    """The twin gauge on the dash: inclinometer and altimeter."""
    asm("pod")
    m = rot(0, 10, 0)
    c = v3((-0.010, 1.6365, 0.926))
    box(n, c, (0.252, 0.116, 0.100), TANP, r=m, ch=0.022, skip=("-y",), faces={"-z": paint((30, 30, 31), "vinyl", density=1.2)})
    box(n, (-0.010, 1.590, 0.932), (0.290, 0.014, 0.132), PADP)
    for s, kind in ((1, "tilt"), (-1, "alt")):
        r = D.PODS[kind][0]
        at = lambda dx, v, lift: c + m @ v3((s * 0.0545 + dx, 0.004 + v, -0.050 - lift))
        frame = np.column_stack([-m[:, 0], m[:, 1], -m[:, 2]])
        drum(n, at(0, 0, -0.004), frame, r * 1.09, 0.011, BLACKP, paint((15, 15, 16), "flat2", [["podface", r, kind]], density=4.0, unique=True, noedge=True), r1=r * 1.05, sides=20)
        pts = [(r * 1.02 * math.cos(a), r * 1.02 * math.sin(a)) for a in (2 * math.pi * k / 24 for k in range(24))]
        SCREEN.append(([at(x, y, 0.0085).tolist() for x, y in pts], [D.uv_pod(kind, x, y) for x, y in pts]))


# ------------------------------------------------------------------ controls

WHEEL_C, WHEEL_R = (SEAT_X, 1.305, 0.625), 0.205
WHEEL_AXIS = norm((0.0, 0.5, -0.866))      # to the driver
WHEEL_FWD = norm((0.0, 0.866, 0.5))        # up the rim

# moving controls: the point each turns about. The controller's angles: about +x, top forward = +.
PIVOTS = {"pedal_brake": (0.500, 1.215, 1.150), "pedal_throttle": (0.378, 1.215, 1.170), "gear_lever": (0.100, 0.668, 0.845),
          "handbrake": (0.336, 1.600, 0.930)}


def wheel(n):
    """Thick wheel of the period: two arms, a broad foot, a six-sided pad with the name on it. The node turns about its hub."""
    asm("steering_wheel")
    c, a, fwd, port = v3(WHEEL_C), WHEEL_AXIS, WHEEL_FWD, v3((1.0, 0.0, 0.0))
    torus(n, c, a, WHEEL_R, 0.0165, WHEELP, around=28, sides=6)
    for (hu, hv), (ru, rv), w0 in (((0.060, 0.006), (0.198, 0.020), 0.052), ((-0.060, 0.006), (-0.198, 0.020), 0.052), ((0.0, -0.040), (0.0, -0.196), 0.066)):
        hub, rim = c + port * hu + fwd * hv + a * 0.010, c + port * ru + fwd * rv
        d = norm(rim - hub)
        side = norm(np.cross(a, d))
        box(n, (hub + rim) / 2, (w0, 0.020, float(np.linalg.norm(rim - hub))), WHEELP, r=np.column_stack([side, np.cross(d, side), d]))
    # pad: a shallow six-sided block, narrower at the foot
    face = [(-0.052, -0.062), (-0.092, 0.012), (-0.070, 0.050), (0.070, 0.050), (0.092, 0.012), (0.052, -0.062)]
    front = [c + port * x * 0.90 + fwd * v * 0.90 + a * 0.044 for x, v in face]
    rear = [c + port * x + fwd * v - a * 0.006 for x, v in face]
    mid = c + a * 0.02
    K.face(n, front, paint(WHEELC, "vinyl", [["lcword"]], density=3.4, unique=True), toward=c + a * 3, frame=(-port, fwd))
    for k in range(6):
        j = (k + 1) % 6
        quad(n, [front[k], front[j], rear[j], rear[k]], WHEELP, mid + ((front[k] + front[j] + rear[k] + rear[j]) / 4 - mid) * 9)
    K.face(n, rear, WHEELP, toward=c - a * 3)


def pedal(n, x, tread):
    """Hanging pedal: arm from under the dash, ribbed pad."""
    tube(n, [(x, 1.215, 1.150), (x, 0.960, 1.168), (x, 0.782, 1.078)], 0.011, DARKP)
    box(n, (x, 0.752, 1.052), (0.104, 0.084, 0.018), DARKP, r=rot(0, 34, 0), faces={"-z": tread})


def controls(n):
    asm("column")
    c, a, port = v3(WHEEL_C), WHEEL_AXIS, v3((1.0, 0, 0))
    at = lambda t: c - a * t
    m = np.column_stack([port, WHEEL_FWD, -a])
    box(n, at(0.155), (0.112, 0.100, 0.230), TANDP, r=m, ch=0.024)
    cyl(n, at(-0.002), at(0.048), 0.030, BLACKP, n=9)
    tube(n, [at(0.265), at(0.738)], 0.019, STEELP)
    box(n, at(0.725), (0.090, 0.090, 0.020), BLACKP, r=m)
    asm("stalks")
    for s, up in ((1, 0.012), (-1, 0.004)):
        b0 = at(0.090) + WHEEL_FWD * up
        tube(n, [b0 + port * s * 0.048, b0 + port * s * 0.120 + WHEEL_FWD * 0.012, b0 + port * s * 0.166 + WHEEL_FWD * 0.018], 0.0085, BLACKP)
        e = b0 + port * s * 0.166 + WHEEL_FWD * 0.018
        cyl(n, e - port * s * 0.040, e + port * s * 0.026, 0.0125, DARKP, n=7)
    asm("ignition")
    k = at(0.175) - port * 0.052 + WHEEL_FWD * 0.004
    cyl(n, k + port * 0.006, k - port * 0.018, 0.018, CHROMEP, n=10)
    box(n, k - port * 0.034, (0.034, 0.008, 0.026), DARKP, r=m)

    tread = paint((40, 40, 41), "rubber", [["ribs", 5]], density=1.8)
    asm("pedal_clutch")
    pedal(n, 0.710, tread)
    asm("pedal_brake")
    pedal("pedal_brake", 0.500, tread)
    asm("pedal_throttle")
    t = "pedal_throttle"
    tube(t, [(0.378, 1.215, 1.170), (0.378, 0.940, 1.190), (0.378, 0.780, 1.122)], 0.0095, DARKP)
    box(t, (0.378, 0.722, 1.098), (0.060, 0.158, 0.015), DARKP, r=rot(0, 24, 0), faces={"-z": paint((40, 40, 41), "rubber", [["ribs", 8]], density=1.8)})
    asm("footrest")
    box(n, (0.975, 0.606, 1.118), (0.120, 0.230, 0.022), DARKP, r=rot(0, 20, 0), faces={"-z": paint((44, 44, 44), "rubber", [["ribs", 7]], density=1.4)})

    asm("handbrake_seat")
    q = on_dash(LOWER, 0.336, -0.004, 0.0)
    cyl(n, q - LOWER[0][:, 2] * 0.004, q + LOWER[0][:, 2] * 0.012, 0.028, BLACKP, n=12, cap0=False, cap1=paint(GLOSS, "vinyl"))
    asm("handbrake")
    h = "handbrake"
    d = LOWER[0][:, 2]
    tube(h, [q - d * 0.110, q + d * 0.058], 0.0095, STEELP)
    cyl(h, q + d * 0.044, q + d * 0.078, 0.017, TANDP, n=10, r1=0.025, front=(0, 1, 0))
    cyl(h, q + d * 0.078, q + d * 0.104, 0.025, TANDP, n=10, r1=0.020, front=(0, 1, 0), cap0=False, cap1=paint(TAND, "vinyl", [["pbrake"]], density=3.0, unique=True))


def levers(n):
    """Gear lever and transfer lever on the tunnel."""
    asm("gear_boot")
    gx, gy, gz = PIVOTS["gear_lever"]
    for y0, y1, w, d in ((0.581, 0.612, 0.128, 0.172), (0.608, 0.642, 0.096, 0.132), (0.638, 0.672, 0.066, 0.094)):
        box(n, (gx - 0.008, (y0 + y1) / 2, gz), (w, y1 - y0, d), BLACKP, skip=("-y",))
    asm("gear_lever")
    g = "gear_lever"
    tube(g, [(gx, gy - 0.004, gz), (gx + 0.004, 0.860, gz - 0.044), (gx + 0.012, 1.085, gz - 0.150)], 0.0115, DARKP)
    e0, e1 = v3((gx + 0.011, 1.070, gz - 0.143)), v3((gx + 0.016, 1.152, gz - 0.181))
    cyl(g, e0, e0 + (e1 - e0) * 0.45, 0.018, BLACKP, n=10, r1=0.027, cap1=False)
    cyl(g, e0 + (e1 - e0) * 0.45, e1, 0.027, BLACKP, n=10, cap0=False, r1=0.021, front=(0, 0, 1), cap1=paint(BLACK, "vinyl", [["shift"]], density=5.0, unique=True))
    asm("transfer_boot")
    tx, tz = -0.060, 0.900
    for y0, y1, w, d in ((0.581, 0.606, 0.106, 0.128), (0.602, 0.632, 0.072, 0.090)):
        box(n, (tx, (y0 + y1) / 2, tz), (w, y1 - y0, d), BLACKP, skip=("-y",))
    asm("transfer_lever")
    tube(n, [(tx, 0.620, tz), (tx + 0.006, 0.780, tz - 0.026), (tx + 0.010, 0.925, tz - 0.092)], 0.0105, DARKP)
    e0, e1 = v3((tx + 0.010, 0.912, tz - 0.086)), v3((tx + 0.012, 0.978, tz - 0.118))
    cyl(n, e0, e1, 0.018, BLACKP, n=9, r1=0.024, front=(0, 0, 1), cap1=paint(BLACK, "vinyl", [["range"]], density=5.0, unique=True))


# ------------------------------------------------------------------ seats

def cloth(w, d, panels):
    """Ribbed cloth between vinyl edges."""
    return paint(CLOTH, "canvas", [["cloth", w, d, panels]], density=1.0)


def seat(n, name, x0, x1, heads, panels):
    """Seat from x0 to x1: driver's chair or the two man bench, on a steel box."""
    x, w = (x0 + x1) / 2, x1 - x0
    ez = EYE[1]
    asm(name + "_base")
    box(n, (x, 0.606, ez + 0.045), (w - 0.070, 0.246, 0.340), paint((58, 54, 51), "metal"), skip=("-y",))
    for q in (x0 + 0.075, x1 - 0.075):
        box(n, (q, FLOOR_Y + 0.016, ez + 0.045), (0.044, 0.036, 0.420), STEELP, skip=("-y",))
    asm(name)
    pad(n, (x, 0.795, ez + 0.060), (w, 0.160, 0.464), CARDP, r=rot(0, -3, 0), top=cloth(w - 0.07, 0.39, panels), corner=0.050, soft=0.034, crown=0.004)
    m = lean(7)
    c = v3((x, 1.245, ez - 0.238))
    pad(n, c, (w, 0.116, 0.730), CARDP, r=m, top=cloth(w - 0.07, 0.66, panels), back=paint(CARD, "vinyl", density=0.5), corner=0.060, soft=0.034, crown=0.006)
    for hx in heads:
        top = c + m @ v3((0, -0.004, 0.365)) + (hx - x, 0, 0)
        for s in (1, -1):
            tube(n, [top + m @ v3((s * 0.062, 0, -0.014)), top + m @ v3((s * 0.062, 0, 0.046))], 0.008, CHROMEP)
        pad(n, top + m @ v3((0, 0.004, 0.120)), (0.270, 0.086, 0.168), CARDP, r=m, top=CLOTHP, back=CARDP, corner=0.050, soft=0.030, crown=0.008)
    asm(name + "_fittings")
    # recliner lever on the door side, belt buckle on the inboard side
    s = 1 if x > 0 else -1
    edge = x1 if s > 0 else x0
    tube(n, [(edge - s * 0.060, 0.726, ez + 0.020), (edge + s * 0.010, 0.726, ez + 0.020), (edge + s * 0.014, 0.744, ez + 0.130)], 0.009, DARKP)
    inner = x0 if s > 0 else x1
    for k, bx in enumerate((inner + s * 0.012, *((-0.170, -0.230) if len(heads) and s < 0 else ()))):
        box(n, (bx, 0.890, ez - 0.130), (0.030, 0.108, 0.044), CARDP, r=rot(0, 14, 0), faces={"+y": REDP})


def belts(n):
    """Belts on the rear wall beside the seats, reels at the floor."""
    for s in (1, -1):
        asm("belt_port" if s > 0 else "belt_stbd")
        x, z = s * 1.016, REAR_Z
        strip(n, [(x, 1.560, z + 0.012), (x, 0.650, z + 0.012)], 0.050, 0.004, (0, 0, 1), BELTP)
        box(n, (x, 1.566, z + 0.014), (0.078, 0.052, 0.032), DARKP, skip=("-z",))
        box(n, (x, 0.600, z + 0.036), (0.110, 0.130, 0.076), DARKP, skip=("-z",))
        box(n, (x, 1.070, z + 0.018), (0.062, 0.044, 0.012), CHROMEP)


# ------------------------------------------------------------------ doors

FRAME_SLOPE = 0.6786                       # the windscreen pillar: z lost per metre of height
POST_Z = (-0.106, -0.0832)                 # leading edge of the door's rear post: z at the sill, change per metre


def frame_front(y, inset=0.0):
    return 0.8520 - (y - 1.488) * FRAME_SLOPE - inset


def post_z(y):
    return POST_Z[0] + (y - 1.488) * POST_Z[1]


def pane_x(y):
    """The panes of a door lean in with its post."""
    return 1.158 - (y - 1.488) * 0.034


def door(n, s):
    """Door lining on its node: painted inner skin, tan card, winder, pull, latch, and the window's frame and rubbers."""
    name = "port" if s > 0 else "stbd"
    X = s * DOOR_X
    asm("door_skin_" + name)
    quad(n, [(X, y, z) for z, y in ((-0.263, 0.431), (1.166, 0.431), (1.166, SILL_Y), (-0.263, SILL_Y))], BODYP, (0, 1.0, 0.4))
    # the door's top edge between its two skins, open in the source
    quad(n, [(X, SILL_Y + 0.0008, -0.263), (s * 1.2210, SILL_Y + 0.0008, -0.263), (s * 1.1890, SILL_Y + 0.0008, 1.166), (X, SILL_Y + 0.0008, 1.166)], BODYP, (s * 1.15, 4, 0.3))
    asm("door_frame_" + name)
    in_x, out_x = s * 1.1185, lambda y: s * (1.186 - (y - 1.488) * 0.066)
    top, low, foot = 2.1215, 2.0875, 1.4865
    wide = 0.0440                          # of the slanted bar, along z
    outer = [(post_z(top) - 0.004, top), (frame_front(top), top), (frame_front(foot), foot)]
    inner = [(post_z(low) - 0.004, low), (frame_front(low, wide), low), (frame_front(foot, wide), foot)]
    mid = (s * 1.15, 1.8, 0.2)
    for k in range(2):
        (za, ya), (zb, yb), (zc, yc), (zd, yd) = outer[k], outer[k + 1], inner[k + 1], inner[k]
        quad(n, [(in_x, ya, za), (in_x, yb, zb), (in_x, yc, zc), (in_x, yd, zd)], BODYP, (0, 1.8, 0.2))
        quad(n, [(out_x(ya), ya, za), (out_x(yb), yb, zb), (out_x(yc), yc, zc), (out_x(yd), yd, zd)], BODYP, (s * 4, 1.8, 0.2))
        quad(n, [(in_x, yd, zd), (in_x, yc, zc), (out_x(yc), yc, zc), (out_x(yd), yd, zd)], BODYP, mid)
        quad(n, [(in_x, ya, za), (in_x, yb, zb), (out_x(yb), yb, zb), (out_x(ya), ya, za)], BODYP, (s * 1.15, 5.0, 4.0))
    # quarter window's post, cut to the slanted bar
    z0, z1 = 0.531, 0.563
    tip = lambda z: 1.488 + (frame_front(1.488, wide) - z) / FRAME_SLOPE
    for x_of, see in ((lambda y: in_x, (0, 1.7, 0.5)), (out_x, (s * 4, 1.7, 0.5))):
        quad(n, [(x_of(foot), foot, z0), (x_of(foot), foot, z1), (x_of(tip(z1)), tip(z1), z1), (x_of(tip(z0)), tip(z0), z0)], BODYP, see)
    for z, see in ((z0, (s * 1.15, 1.7, -2)), (z1, (s * 1.15, 1.7, 3))):
        quad(n, [(in_x, foot, z), (out_x(foot), foot, z), (out_x(tip(z)), tip(z), z), (in_x, tip(z), z)], BODYP, see)
    asm("door_seal_" + name)
    g = lambda z, y: (s * pane_x(y), y, z)
    d = 0.006
    y0, y1 = 1.492, 2.0875 - 0.004
    tube(n, [g(post_z(y0) + d, y0), g(0.531 - d, y0), g(0.531 - d, 1.847), g(frame_front(y1, wide) - d * 1.4, y1), g(post_z(y1) + d, y1)], 0.0085, BLACKP, closed=True)
    tube(n, [g(0.563 + d, y0), g(frame_front(y0, wide) - d * 1.4, y0), g(0.563 + d, 1.836)], 0.0080, BLACKP, closed=True)
    # wiper along the sill
    box(n, (X - s * 0.002, SILL_Y - 0.004, 0.345), (0.018, 0.022, 0.900), BLACKP)

    asm("door_card_" + name)
    front = "-x" if s > 0 else "+x"
    z0, z1, yb, yt = -0.232, 0.742, 0.606, 1.402
    zc, yc = (z0 + z1) / 2, (yb + yt) / 2
    box(n, (X - s * 0.006, yc, zc), (0.016, yt - yb, z1 - z0), CARDP, skip=("+x" if s > 0 else "-x",),
        faces={front: paint(CARD, "vinyl", [["doorcard", z1 - z0, yt - yb, s]], density=0.95, unique=s > 0)})
    face = X - s * 0.014
    asm("door_handles_" + name)
    # winder nearest the dash, then the pull, the latch over it
    c = v3((face, 1.085, 0.500))
    cyl(n, c + (s * 0.004, 0, 0), c - (s * 0.018, 0, 0), 0.024, CARDP, n=10)
    e = c + v3((-s * 0.022, -0.092, -0.050))
    tube(n, [c - (s * 0.014, 0, 0), c + v3((-s * 0.024, -0.012, -0.006)), e], 0.0095, CARDP)
    cyl(n, e, e - (s * 0.036, 0, 0), 0.0145, CARDP, n=9)
    z = 0.280
    tube(n, [(face, 1.105, z), (face - s * 0.034, 1.088, z), (face - s * 0.034, 0.982, z), (face, 0.965, z)], 0.0150, CARDP)
    for y in (1.105, 0.965):
        box(n, (face - s * 0.002, y, z), (0.012, 0.046, 0.044), CARDP)
    box(n, (face - s * 0.001, 1.312, 0.215), (0.012, 0.062, 0.120), DARKP, faces={front: paint(GLOSS, "vinyl", [R(0, 0, 0.096, 0.040, (10, 10, 11), hollow=1)], density=1.5)})
    tube(n, [(face - s * 0.003, 1.312, 0.180), (face - s * 0.016, 1.312, 0.190), (face - s * 0.016, 1.312, 0.244)], 0.0085, CHROMEP)
    # lock button on the sill
    cyl(n, (s * 1.128, SILL_Y - 0.004, -0.060), (s * 1.128, SILL_Y + 0.034, -0.060), 0.0070, BLACKP, n=6)
    asm("door_pocket_" + name)
    box(n, (face - s * 0.020, 0.712, 0.360), (0.046, 0.140, 0.560), CARDP, faces={front: paint(CARD, "vinyl", [["pocketface"]], density=0.9), "+y": paint((40, 36, 33), "vinyl")})


# ------------------------------------------------------------------ roof

def roof_fittings(n):
    for s in (1, -1):
        asm("visor_port" if s > 0 else "visor_stbd")
        a, b = v3((s * 0.500, ROOF_Y - 0.024, 0.416)), v3((s * 0.500, ROOF_Y - 0.020, 0.498))
        d = norm(b - a)
        up = norm(np.cross(d, (1, 0, 0)))
        box(n, (a + b) / 2, (0.580, 0.018, float(np.linalg.norm(b - a))), paint((192, 186, 172), "vinyl"), r=np.column_stack([np.cross(up, d), up, d]),
            faces={"-y": paint((192, 186, 172), "vinyl", [R(0, 0, 0.55, 0.062, (164, 158, 146), hollow=1)], density=1.0)})
        for x in (0.240, 0.760):
            p = v3((s * x, ROOF_Y - 0.013, 0.492))
            cyl(n, p - (0.020, 0, 0), p + (0.020, 0, 0), 0.0115, paint((150, 145, 134), "vinyl"), n=6)
        # grip on the windscreen pillar
        asm("pillar_grip_port" if s > 0 else "pillar_grip_stbd")
        q = lambda t: v3((s * (1.108 - 0.014 * t), 1.640 + 0.330 * t, 0.862 - 0.264 * t))
        off = v3((-s * 0.046, 0, -0.016))
        tube(n, [q(0.0), q(0.10) + off, q(0.90) + off, q(1.0)], 0.0160, BLACKP)
        for t in (0.0, 1.0):
            d = norm(q(1.0) - q(0.0))
            face = norm(np.cross(np.cross(d, (-s, 0, -0.1)), d))
            box(n, q(t), (0.040, 0.022, 0.058), BLACKP, r=np.column_stack([np.cross(face, d), face, d]))
    asm("dome_lamp")
    box(n, (0, ROOF_Y - 0.010, -0.020), (0.160, 0.030, 0.100), paint((164, 158, 146), "vinyl"), skip=("+y",),
        faces={"-y": paint((232, 226, 202), "glass", [R(0, 0, 0.136, 0.078, (198, 192, 170), hollow=1)], density=1.6)})
    asm("mirror")
    tube(n, [(0, ROOF_Y - 0.004, 0.470), (0, 2.072, 0.462), (0, 2.040, 0.452)], 0.010, BLACKP)
    box(n, (0, ROOF_Y - 0.004, 0.470), (0.050, 0.014, 0.044), BLACKP)
    box(n, (0, 2.012, 0.442), (0.290, 0.080, 0.028), BLACKP, r=rot(8, 12, 0), faces={"-z": paint((136, 156, 172), "glass", [["mirror"]], density=1.8, unique=True)})


def clutter(n):
    """What the crew left: a road map on the dash, cassettes in the tray."""
    asm("map")
    box(n, (-0.660, 1.589 + 0.0070, 0.912), (0.240, 0.011, 0.120), paint((206, 200, 176), "paint"), r=rot(5, 0, 0), skip=("-y",),
        faces={"+y": paint((206, 200, 176), "flat2", [["mapsheet"]], density=1.8, unique=True, noedge=True)})
    asm("cassettes")
    base = on_dash(UPPER, 0, -0.059, 0.032)
    for k, (x, turn, c) in enumerate(((-0.500, 4, (196, 190, 172)), (-0.588, -5, (64, 84, 120)), (-0.580, 7, (150, 60, 50)))):
        box(n, (x, base[1] + 0.0075 + (0.013 if k == 2 else 0), base[2]), (0.074, 0.012, 0.046), paint((46, 45, 44), "vinyl"), r=rot(turn, 0, 0),
            faces={"+y": paint((60, 58, 56), "vinyl", [["tape", list(c)]], density=2.6)})


def build():
    n = "interior"
    shell(n)
    screen_seal(n)
    dash(n)
    controls(n)
    levers(n)
    seat(n, "seat_driver", 0.300, 0.878, (SEAT_X,), 1)
    seat(n, "seat_bench", -0.930, 0.206, (-SEAT_X,), 2)
    belts(n)
    roof_fittings(n)
    clutter(n)
    wheel("steering_wheel")
    door("door_l_in", 1)
    door("door_r_in", -1)


# ------------------------------------------------------------------ source model

# new nodes -> the node each rides on
NEW = {"interior": "body", "steering_wheel": "body", "door_l_in": "door_l", "door_r_in": "door_r", **{name: "body" for name in PIVOTS}}
DOORS = ("door_l", "door_r")


def wheel_pose():
    """Node pose of the steering wheel: hub at the origin, local +y up the column, local +z up the rim."""
    m = np.column_stack([np.cross(WHEEL_AXIS, WHEEL_FWD), WHEEL_AXIS, WHEEL_FWD])
    w = math.sqrt(max(0.0, 1 + m[0, 0] + m[1, 1] + m[2, 2])) / 2
    q = [(m[2, 1] - m[1, 2]) / (4 * w), (m[0, 2] - m[2, 0]) / (4 * w), (m[1, 0] - m[0, 1]) / (4 * w), w]
    return [float(v) for v in WHEEL_C], [float(v) for v in q]


def source_files(work):
    """The source model with the interior's material (on the truck's own sheet) and the nodes the new meshes go in."""
    os.makedirs(work, exist_ok=True)
    out = {}
    for name, rel in zip(("source.glb", "paint.png", "mask.png"), OLD):
        path = os.path.join(work, name)
        data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{rel}"], check=True, capture_output=True).stdout
        with open(path, "wb") as f:
            f.write(data)
        out[name] = path
    sys.path.insert(0, os.path.join(ROOT, "tools"))
    import glb
    doc, blob = glb.read(out["source.glb"])
    main = next(m for m in doc["materials"] if m["name"] == OUTER)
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
    return {node["name"]: K.triangles(doc, blob, worlds, node["name"]) for node in doc["nodes"]
            if "mesh" in node and node["name"] not in NEW and not node["name"].startswith(("collider", "socket", "hit_"))}


def old_cab(tris):
    """Triangles of the fittings the new cab replaces: seat, dash, radio, column, pedals, lever, mirror."""
    gone = []
    for run in blocks(tris):
        pts = np.concatenate([tris[k][0] for k in run])
        (x0, y0, z0), (x1, y1, z1) = pts.min(0), pts.max(0)
        inside = max(-x0, x1) < 1.1175 and y0 > 0.47 and y1 < 2.127 and z0 > -0.270 and z1 < 1.27
        cowl = y0 > 1.47 and z1 > 1.15
        if inside and not cowl:
            gone += run
    return gone


def doubles(tris):
    """Triangles that lie corner for corner on an earlier one. One block of the starboard rear corner was there twice, the
    second time in the bright green of the sheet's colour key."""
    first, again = set(), []
    for k, (p, _, mat) in enumerate(tris):
        key = tuple(sorted(tuple(np.round(v, 3) + 0.0) for v in p))
        if not mat.startswith("glass") and key in first:
            again.append(k)
        first.add(key)
    return again


def old_frame(tris):
    """Triangles of a door's old window frame, a chain of loose bars (crumpled at one corner of the starboard door), and of its
    old inner handle. The frame's rear post stays."""
    posts = {(1.488, -0.266), (1.488, -0.133), (1.488, -0.106), (2.125, -0.266), (2.125, -0.159)}
    gone = []
    for k, (p, _, mat) in enumerate(tris):
        if not mat.startswith("glass") and p[:, 1].min() > 1.46 and not all(any(abs(v[1] - y) < 2e-3 and abs(v[2] - z) < 2e-3 for y, z in posts) for v in p):
            gone.append(k)
        elif not mat.startswith("glass") and 1.300 < p[:, 1].min() and p[:, 1].max() < 1.357 and 0.02 < p[:, 2].min() and p[:, 2].max() < 0.245 and np.abs(p[:, 0]).max() < 1.138:
            gone.append(k)
    return gone


DIRS = [norm((math.cos(k * 2.39996) * math.sqrt(1 - z * z), z, math.sin(k * 2.39996) * math.sqrt(1 - z * z)))
        for k, z in ((k, 1 - 2 * (k + 0.5) / 700) for k in range(700))]
VIEWS = [(x, y, z) for x in (-0.9, -0.45, 0.0, 0.45, 0.9) for y in (1.25, 1.65, 1.95) for z in (-0.02, 0.25, 0.55)] + \
        [(x, y, z) for x in (-0.8, 0.0, 0.8) for y in (1.4, 2.0, 2.8) for z in (-3.2, -2.2, -1.0)]


def unseen(doc, blob, parts, gone, open_work):
    """{node: [triangle numbers]} no one can see: not from outside (through the windows included), not from the cab or the
    bed, doors shut or open. Wheels turn and steer, so nothing but the wheel itself hides a wheel. The sheet is drawn on both
    sides of a face."""
    from mathutils import Vector
    from mathutils.bvhtree import BVHTree

    def tree_of(tris):
        verts = [Vector(p) for t in tris for p in t]
        return BVHTree.FromPolygons(verts, [(3 * i, 3 * i + 1, 3 * i + 2) for i in range(len(tris))], all_triangles=True)

    def fan(name):
        return [np.array((p["p"][0], p["p"][k], p["p"][k + 1])) for p in K.NODES[name] for k in range(1, len(p["p"]) - 1)]

    moved = lambda tris, m: [t @ m[:3, :3].T + m[:3, 3] for t in tris]
    solid = {n: [t[0] for k, t in enumerate(tris) if k not in gone.get(n, ()) and k not in open_work.get(n, ()) and not t[2].startswith("glass")]
             for n, tris in parts.items()}
    turns = {d: opened(doc, blob, d) for d in DOORS}
    body = [n for n in parts if n in ("bodyModel", "benchModel", "leftFrontWheelModel.3")]
    states = []
    for pose in (False, True):
        every = [t for n in body for t in solid[n]] + [t for n in NEW if not n.startswith("door") for t in fan(n)]
        for d in DOORS:
            every += moved(solid[d] + fan(d + "_in"), turns[d] if pose else np.eye(4))
        states.append((tree_of(every), {d: (turns[d] if pose else np.eye(4)) for d in DOORS}))
    wheels = {}
    for n in parts:
        if "WheelModel" in n and n not in ("steeringWheelModel", "leftFrontWheelModel.3"):
            wheels.setdefault(wheel_of(doc, n), []).append(n)
    rays = [Vector(d) for d in DIRS]
    eyes = [np.array(v) for v in VIEWS]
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
                if any(tree.ray_cast(o, r)[0] is None for r in half):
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
            total += len(tris)
            continue
        trees = [(tree_of([t for m in wheels[group] for t in solid[m]]), {})] if group else states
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
        print("  %-24s %5d triangles, %5d unseen or replaced" % (node, len(tris), len(drop)))
    print("source triangles", sum(map(len, parts.values())), "dropped", total, "of which old fittings", sum(map(len, gone.values())))
    return out


class Below(K.MaxRects):
    """The atlas packer, kept off the rows the exterior uses."""

    def __init__(self, free):
        super().__init__([(0, TOP, K.SIZE, K.SIZE - TOP)])


def main(work):
    files = source_files(work)
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    K.FRAME_OF.update({"interior": 0})
    K.MaxRects = Below
    SCREEN.clear()

    build()

    doc, blob = K.read_glb(files["source.glb"])
    parts = drawn(doc, blob)
    gone = {"bodyModel": set(old_cab(parts["bodyModel"])) | set(doubles(parts["bodyModel"])), **{d: set(old_frame(parts[d])) for d in DOORS}}
    dropped = unseen(doc, blob, parts, gone, lattice(parts, files["paint.png"]))

    full = K.extents()
    # rubbers are left out of the cull: it probes a face at its corners, and theirs run the length of a window
    long = lambda p: "seal" in K.PARTS[p["c"]]["asm"]
    for node in list(K.NODES):
        kept = [p for p in K.NODES[node] if long(p)]
        K.NODES[node] = [p for p in K.NODES[node] if not long(p)]
        full[node + "|kept"] = kept
    K.cull_buried()
    for node in list(K.NODES):
        K.NODES[node] += full.pop(node + "|kept")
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
    # the shut pane outlines, for the paint script: windscreen strips, (z, y) of the door panes, the rear window
    xs = np.linspace(-1, 1, 9)
    screen = [[[float(t * 1.118), *glass_foot(t * 1.118)] for t in xs], [[float(t * 1.095), *GLASS_HEAD] for t in xs]]
    y1 = 2.0965
    side = [[s * pane_x(y), y, z] for s in (1, -1) for z, y in ((post_z(1.484) - 0.010, 1.484), (frame_front(1.484, 0.030), 1.484), (frame_front(y1, 0.030), y1), (post_z(y1) - 0.010, y1))]
    with open(os.path.join(work, "outer.json"), "w") as f:
        json.dump({"vehicle": VEHICLE, "drop": dropped, "screen": SCREEN, "windscreen": screen, "doors": [side[:4], side[4:]]}, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": list(islands.values())}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "lc79_interior"))

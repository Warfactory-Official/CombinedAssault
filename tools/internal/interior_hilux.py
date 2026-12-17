"""Cab of the two Hilux technicals (pickup and BMP-1 turret), after the 2012 Hilux double cab: a lined shell, dash, console,
seats, rear bench and door cards in place of the old blocks, one atlas layout + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/interior_hilux.py" -- <work dir> [toyota_technical | toyota_technical_bmp1]
    python tools/internal/interior_hilux_paint.py <work dir> [--out dir]

Source = the model of commit SOURCE (before the rebuild), so a rerun does not stack on its own output.
Frame: pack (x port, y up, z forward). Left-hand drive: the driver sits to port (+x). The truck is about 1.4 times life
size, so widths are the real cab's times 1.4 while heights follow the riders.
Wheel, pedals, selector and handbrake are nodes of their own, turned by the vehicle's animation controller; dials and
displays are the slot mesh of the live panel (hilux_dash.py).
The geometry kit, atlas packing and AO bake come from interior_m1a2.py, upholstery and strips from interior_kamaz.py.
The cab shares the truck's one sheet: the exterior is packed in its top rows (a second sheet would drop the damage tiles).
"""
import copy
import json
import math
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import hilux_dash as D  # noqa: E402
import interior_m1a2 as K  # noqa: E402
from interior_kamaz import lattice, pad, quad, spots, strip, torus  # noqa: E402
from interior_m1a2 import R, T, asm, box, cyl, norm, paint, rot, tube, v3  # noqa: E402

ROOT = K.ROOT
PACK = K.PACK
SOURCE = "46e05ddf"
VEHICLES = {"toyota_technical": ("models/ground/toyota_technical/toyota_technical.glb", "textures/ground/toyota_technical/toyota_technical.png"),
            "toyota_technical_bmp1": ("models/ground/toyota_technical_bmp1/toyota_technical_bmp1.glb",
                                      "textures/ground/toyota_technical_bmp1/toyota_technical_bmp1.png")}
VEHICLE = "toyota_technical"
TOP = 210                  # rows of the 1024 sheet the exterior gets

# ------------------------------------------------------------------ colours (sRGB), from Toyota's press photo of the 2012 cab

DASHU = (66, 68, 72)       # upper dash, door tops
DASHL = (112, 115, 120)     # lower dash, door cards, console
TRIM = (180, 182, 182)     # pillars
HEAD = (200, 199, 192)     # headlining
SEAT = (110, 114, 120)
SEATD = (80, 83, 89)
SILVER = (176, 179, 184)
BLACK = (30, 30, 32)
GLOSS = (22, 22, 24)
CARPET = (46, 46, 49)
MAT = (34, 34, 36)
CHROME = (196, 198, 202)
RED = (172, 34, 28)
LIGHT = (214, 214, 208)

DASHUP, DASHLP, TRIMP, SEATP = paint(DASHU, "vinyl"), paint(DASHL, "vinyl"), paint(TRIM, "vinyl", density=0.7), paint(SEAT, "vinyl")
# big plain trim has no outline: each facet would look like a tile
PLAIN = dict(noedge=True)
UPPERP, LOWERP = paint(DASHU, "vinyl", [["grain"]], density=0.8, **PLAIN), paint(DASHL, "vinyl", [["grain"]], density=0.8, **PLAIN)
PILLARP = paint(TRIM, "vinyl", density=0.6, **PLAIN)
HEADP, BLACKP, SILVERP, CHROMEP = paint(HEAD, "canvas", density=0.5, **PLAIN), paint(BLACK, "rubber"), paint(SILVER, "metal"), paint(CHROME, "metal")
CARPETP, REDP, DARKP = paint(CARPET, "canvas", [["carpet"]], density=0.66, **PLAIN), paint(RED, "paint"), paint((40, 41, 44), "vinyl")
STEELP = paint((120, 122, 124), "metal")
BELTP = paint((40, 40, 43), "canvas")

# ------------------------------------------------------------------ measures (a few millimetres inside the old skin)

FLOOR_Y = 0.600
BEND_Y, SILL_Y = 0.990, 1.704              # where the door's inner face folds, and the window sill
SIDE = ((0.598, 1.0945), (0.990, 1.1740), (1.704, 1.1090), (2.021, 0.9900), (2.298, 0.8720))       # (y, x) of the old inner face
REAR_Z, FRONT_Z = -1.300, 1.318
SEAT_X = 0.634             # as the riders' sockets
EYE_F, EYE_R = (1.967, 0.376), (1.967, -0.804)                                                    # (y, z) of the riders' eyes


def side_x(y, gap=0.006):
    return float(np.interp(y, [p[0] for p in SIDE], [p[1] for p in SIDE])) - gap


def roof_y(z):
    return float(np.interp(z, [-1.405, 0.79], [2.335, 2.298])) - 0.008


def wall(s, upper=True):
    """Local frame of a door's inner face: x to the right as a rider facing it sees, y up the face, z into the cab."""
    (y0, x0), (y1, x1) = (SIDE[1], SIDE[2]) if upper else (SIDE[0], SIDE[1])
    up = norm((s * (x1 - x0), y1 - y0, 0.0))
    right = v3((0.0, 0.0, s))
    return np.column_stack([right, up, np.cross(right, up)])


def on_wall(s, z, y, lift=0.0):
    return v3((s * side_x(y), y, z)) + wall(s, y >= BEND_Y)[:, 2] * lift


def wall_box(n, s, z, y, length, height, t, spec, front=None, **kw):
    """Block standing t proud of a door's inner face; length along the car."""
    box(n, on_wall(s, z, y, t / 2 - 0.004), (length, height, t + 0.008), spec, r=wall(s, y >= BEND_Y), faces={"+z": front} if front else None,
        skip=("-z",), **kw)


# ------------------------------------------------------------------ shell

def shell_floor(n):
    asm("shell_floor")
    for s in (1, -1):
        quad(n, [(s * 0.185, FLOOR_Y, REAR_Z), (s * 1.090, FLOOR_Y, REAR_Z), (s * 1.090, FLOOR_Y, 1.100), (s * 0.185, FLOOR_Y, 1.100)], CARPETP, (s * 0.6, 3, 0))
        # toe board, then the bulkhead up under the dash
        quad(n, [(s * 0.185, FLOOR_Y, 1.100), (s * 1.090, FLOOR_Y, 1.100), (s * 1.146, 0.860, FRONT_Z), (s * 0.185, 0.860, FRONT_Z)], CARPETP, (s * 0.6, 3, -1))
        quad(n, [(s * 0.185, 0.860, FRONT_Z), (s * 1.146, 0.860, FRONT_Z), (s * 1.140, 1.330, 1.340), (s * 0.185, 1.330, 1.340)], DARKP, (s * 0.6, 1.0, -2))
        # tunnel
        quad(n, [(s * 0.185, FLOOR_Y, REAR_Z), (s * 0.185, FLOOR_Y, FRONT_Z), (s * 0.140, 0.690, FRONT_Z), (s * 0.140, 0.690, REAR_Z)], CARPETP, (s * 3, 1.0, 0))
        quad(n, [(s * 0.185, FLOOR_Y, 1.100), (s * 0.185, 0.860, FRONT_Z), (s * 0.185, FLOOR_Y, FRONT_Z)], CARPETP, (0, 0.7, 1.2))
    quad(n, [(-0.140, 0.690, REAR_Z), (0.140, 0.690, REAR_Z), (0.140, 0.690, FRONT_Z), (-0.140, 0.690, FRONT_Z)], CARPETP, (0, 3, 0))
    quad(n, [(-0.185, 0.690, FRONT_Z), (0.185, 0.690, FRONT_Z), (0.185, 1.330, 1.340), (-0.185, 1.330, 1.340)], DARKP, (0, 1.0, -2))
    asm("mats")
    for s in (1, -1):
        for z, d in ((0.910, 0.34), (-0.250, 0.30)):
            box(n, (s * 0.640, FLOOR_Y + 0.006, z), (0.66, 0.020, d), paint(MAT, "rubber"), faces={"+y": paint(MAT, "rubber", [["ribmat", 0.030], R(0, 0, 0.60, d - 0.06, (24, 24, 26), hollow=1)], density=0.7)})


# the doors: z of the lining's two edges; the pillar between them and what is round them stay with the cab
DOOR_Z = {"front": (0.058, 1.335), "rear": (-1.312, -0.108)}
DOOR_FOOT = 0.702          # the sill's trim ends here
DOORS = {"door_fl": ("front", 1, (1.238, 1.200, 1.490)), "door_fr": ("front", -1, (-1.238, 1.200, 1.490)),
         "door_rl": ("rear", 1, (1.238, 1.200, -0.044)), "door_rr": ("rear", -1, (-1.238, 1.200, -0.044))}         # seat row, side, hinge


def slant(y):
    """z of the front edge of the front window at height y."""
    return float(np.interp(y, [SILL_Y, 2.021, 2.298], [1.224, 1.040, 0.416]))


def shell_walls(n):
    """What stays when the doors open: sill trims, the pillars and the sides of the rear wall."""
    asm("shell_walls")
    G = 0.0065
    c = (0, 2.0, 0.0)
    for s in (1, -1):
        xs = lambda y, d=0.0: s * (side_x(y) - d)
        p = lambda y, z, d=0.0: (xs(y, d), y, z)
        quad(n, [p(0.598, REAR_Z - 0.06), p(0.598, 1.360), p(DOOR_FOOT, 1.360), p(DOOR_FOOT, REAR_Z - 0.06)], LOWERP, (0, 0.8, 0))
        box(n, (s * 1.066, 0.606, 0.10), (0.060, 0.012, 2.60), DASHLP, faces={"+y": paint((58, 60, 64), "vinyl", [["ribs", 3]], density=0.5)}, skip=("-y",))
        for z0, z1 in ((REAR_Z - 0.06, DOOR_Z["rear"][0] + 0.004), (DOOR_Z["front"][1] - 0.004, 1.360)):
            quad(n, [p(DOOR_FOOT, z0), p(DOOR_FOOT, z1), p(BEND_Y, z1), p(BEND_Y, z0)], LOWERP, (0, 0.8, (z0 + z1) / 2))
            quad(n, [p(BEND_Y, z0), p(BEND_Y, z1), p(SILL_Y, z1), p(SILL_Y, z0)], LOWERP, (0, 1.3, (z0 + z1) / 2))
        # quarter pillar behind the rear door
        z = DOOR_Z["rear"][0] + 0.004
        quad(n, [p(SILL_Y, -1.482), p(SILL_Y, z), p(2.021, z), p(2.021, -1.467)], PILLARP, c)
        quad(n, [p(2.021, -1.467), p(2.021, z), p(2.298, z), p(2.298, -1.420)], PILLARP, c)
        # centre pillar, standing proud of the doors it closes against
        a, b = DOOR_Z["rear"][1] - 0.010, DOOR_Z["front"][0] + 0.010
        ys = (DOOR_FOOT - 0.06, BEND_Y, SILL_Y, 2.021, 2.298)
        for y0, y1 in zip(ys, ys[1:]):
            spec = LOWERP if y1 <= SILL_Y else PILLARP
            top = lambda y: b - 0.052 * (y - SILL_Y) / 0.594 if y > SILL_Y else b          # it narrows with the window's edge
            quad(n, [p(y0, a, 0.010), p(y0, top(y0), 0.010), p(y1, top(y1), 0.010), p(y1, a, 0.010)], spec, (0, (y0 + y1) / 2, 0))
            for z0, z1, see in ((a, a, -4.0), (top(y0), top(y1), 4.0)):
                quad(n, [p(y0, z0, 0.010), p(y1, z1, 0.010), p(y1, z1, -0.060), p(y0, z0, -0.060)], spec, (s * 1.1, (y0 + y1) / 2, see))
        # windscreen pillar, from the door's frame forward
        w = 0.060
        quad(n, [p(SILL_Y, slant(SILL_Y) + w), (s * 1.024, SILL_Y, 1.682), p(2.021, 1.224), p(2.021, slant(2.021) + w)], PILLARP, (0, 2.0, 1.2))
        quad(n, [p(2.021, slant(2.021) + w), p(2.021, 1.224), p(2.298, 0.788), p(2.298, slant(2.298) + w)], PILLARP, (0, 2.0, 0.8))


def door_lining(n, row, s):
    """A door's own lining: card, sill, window frame and the rubber round its pane."""
    asm("door_lining_" + n)
    G = 0.0065
    z0, z1 = DOOR_Z[row]
    p = lambda y, z: (s * side_x(y), y, z)
    mid = (z0 + z1) / 2
    foot = DOOR_FOOT + 0.006
    # the rear door is cut away for the wheel arch
    edge = [p(0.848, z0 + 0.070), p(0.752, z0 + 0.150), p(foot, z0 + 0.270)] if row == "rear" else [p(foot, z0)]
    quad(n, edge + [p(foot, z1), p(BEND_Y, z1), p(BEND_Y, z0)], LOWERP, (0, 0.8, mid))
    quad(n, [p(BEND_Y, z0), p(BEND_Y, z1), p(1.580, z1), p(1.580, z0)], LOWERP, (0, 1.3, mid))
    quad(n, [p(1.580, z0), p(1.580, z1), p(SILL_Y + G, z1), p(SILL_Y + G, z0)], UPPERP, (0, 1.6, mid))
    c = (0, 2.0, mid)
    if row == "rear":
        for a, b in ((z0, -1.129 + G), (-0.178 - G, z1)):
            quad(n, [p(SILL_Y, a), p(SILL_Y, b), p(2.021, b), p(2.021, a)], PILLARP, c)
            quad(n, [p(2.021, a), p(2.021, b), p(2.298, b - (0.016 if b > -0.2 and a < -0.15 and b == z1 else 0)), p(2.298, a)], PILLARP, c)
    else:
        quad(n, [p(SILL_Y, z0), p(SILL_Y, 0.123 + G), p(2.021, 0.059 + G), p(2.021, z0 - 0.028)], PILLARP, c)
        quad(n, [p(2.021, z0 - 0.028), p(2.021, 0.059 + G), p(2.298, 0.020 + G), p(2.298, z0 - 0.052)], PILLARP, c)
        w = 0.064
        for y0, y1 in ((SILL_Y, 2.021), (2.021, 2.298)):
            quad(n, [p(y0, slant(y0) - G), p(y0, slant(y0) + w), p(y1, slant(y1) + w), p(y1, slant(y1) - G)], PILLARP, c)


def shell_rear(n):
    """Wall behind the bench, the ledge over it and the trim of the rear window."""
    asm("shell_rear")
    for s in (1, -1):
        quad(n, [(0, FLOOR_Y, REAR_Z), (s * 1.094, FLOOR_Y, REAR_Z), (s * side_x(BEND_Y), BEND_Y, REAR_Z), (s * side_x(1.640), 1.640, REAR_Z), (0, 1.640, REAR_Z)],
             paint(DASHL, "canvas", density=0.4, **PLAIN), (0, 1.2, 3))
        quad(n, [(0, 1.640, REAR_Z), (s * side_x(1.640), 1.640, REAR_Z), (s * side_x(1.712), 1.712, -1.440), (0, 1.712, -1.440)], UPPERP, (0, 4, 0))


def shell_roof(n):
    asm("shell_roof")
    zs = (-1.400, -0.660, 0.080, 0.780)
    for z0, z1 in zip(zs, zs[1:]):
        for s in (1, -1):
            quad(n, [(0, roof_y(z0), z0), (s * 0.866, roof_y(z0), z0), (s * 0.866, roof_y(z1), z1), (0, roof_y(z1), z1)], HEADP, (0, 0, 0))
    for s in (1, -1):
        # down to the window frames
        quad(n, [(s * 0.866, roof_y(-1.400), -1.400), (s * 0.866, roof_y(0.780), 0.780), (s * 0.866, 2.288, 0.780), (s * 0.866, 2.288, -1.400)], HEADP, (0, 2.3, 0))


WINDOWS = {"rear": [(SILL_Y, -1.129), (SILL_Y, -0.178), (2.021, -0.178), (2.298, -0.194), (2.298, -1.129), (2.021, -1.129)],
           "front": [(SILL_Y, 0.123), (SILL_Y, 1.224), (2.021, 1.040), (2.298, 0.416), (2.298, 0.020), (2.021, 0.059)]}


def door_seal(n, row, s):
    """Rubber round a door's window and the reveal out to the pane."""
    asm("seal_" + n)
    reveal = paint(BLACK, "rubber", **PLAIN)
    loop = WINDOWS[row]
    mid = np.mean(loop, axis=0)
    inner = [np.array(p) + (mid - p) / np.linalg.norm(mid - p) * 0.0045 for p in np.array(loop)]
    tube(n, [(s * (side_x(y) + 0.006), y, z) for y, z in (np.array(p) + (mid - p) / np.linalg.norm(mid - p) * 0.001 for p in np.array(loop[::s]))], 0.0158, BLACKP, closed=True)
    for (y0, z0), (y1, z1) in zip(inner, inner[1:] + inner[:1]):
        quad(n, [(s * side_x(y0), y0, z0), (s * side_x(y1), y1, z1), (s * (side_x(y1) + 0.040), y1, z1), (s * (side_x(y0) + 0.040), y0, z0)],
             reveal, (s * 1.0, mid[0], mid[1]))


def seals(n):
    """The cowl under the windscreen and the rubbers of the fixed panes, so that no body colour shows on the inside."""
    reveal = paint(BLACK, "rubber", **PLAIN)
    asm("cowl")
    quad(n, [(-1.046, 1.702, 1.570), (1.046, 1.702, 1.570), (1.046, 1.7465, 1.582), (-1.046, 1.7465, 1.582)], reveal, (0, 2.0, 0))
    quad(n, [(-1.046, 1.7465, 1.582), (1.046, 1.7465, 1.582), (1.046, 1.7465, 1.612), (-1.046, 1.7465, 1.612)], reveal, (0, 4, 1.6))
    quad(n, [(-1.046, 1.7465, 1.612), (1.046, 1.7465, 1.612), (1.046, 1.735, 1.616), (-1.046, 1.735, 1.616)], reveal, (0, 1.8, 4))
    for s in (1, -1):
        quad(n, [(s * 1.046, 1.702, 1.570), (s * 1.046, 1.7465, 1.582), (s * 1.140, 1.722, 1.508), (s * 1.106, 1.702, 1.496)], reveal, (0, 2.0, 0))
        quad(n, [(s * 1.046, 1.7465, 1.582), (s * 1.046, 1.7465, 1.612), (s * 1.152, 1.718, 1.524), (s * 1.140, 1.722, 1.508)], reveal, (s * 1.0, 4, 1.5))
    asm("seal_screen")
    tube(n, [(1.031, 1.750, 1.616), (0.990, 2.016, 1.220), (0.872, 2.292, 0.790), (-0.872, 2.292, 0.790), (-0.990, 2.016, 1.220), (-1.031, 1.750, 1.616)], 0.0150, BLACKP)
    asm("seal_rear")
    tube(n, [(0, 1.716, -1.438), (1.092, 1.716, -1.474), (0.984, 2.021, -1.462), (0.862, 2.318, -1.412), (0, 2.326, -1.410),
             (-0.862, 2.318, -1.412), (-0.984, 2.021, -1.462), (-1.092, 1.716, -1.474)], 0.018, BLACKP, closed=True)


# ------------------------------------------------------------------ dash

# section of the dash: (y, z); the outer ends curve away from the crew
UP0, UP1, UP2, UP3, UP4 = (1.708, 1.578), (1.672, 1.330), (1.655, 1.185), (1.622, 1.118), (1.465, 1.076)
LO1, LO2, LO3, LO4 = (1.448, 1.092), (1.300, 1.104), (1.222, 1.138), (1.228, 1.336)
DASH_X = (0.0, 0.26, 0.55, 0.84, 1.092)


def sweep(x):
    return 0.055 * max(0.0, (abs(x) - 0.50) / 0.60) ** 2


def frame_of(lo, hi):
    """Local frame of a dash face between two section points: x to starboard (right as seen), y up the face, z to the crew."""
    up = norm((0.0, hi[0] - lo[0], hi[1] - lo[1]))
    right = v3((-1.0, 0.0, 0.0))
    return np.column_stack([right, up, np.cross(right, up)]), v3((0.0, (lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2))


UPPER, LOWER = frame_of(UP4, UP3), frame_of(LO2, LO1)


def on_dash(frame, x, v, lift=0.0):
    m, mid = frame
    return mid + (x, 0.0, sweep(x)) + m[:, 1] * v + m[:, 2] * lift


def dash_box(n, frame, x, v, w, h, t, spec, front=None, **kw):
    """Block standing t proud of a dash face."""
    box(n, on_dash(frame, x, v, t / 2 - 0.005), (w, h, t + 0.010), spec, r=frame[0], faces={"+z": front} if front else None, skip=("-z",), **kw)


# the live panel's pieces: [(corners, (u, v) of each)]
SCREEN = []


def live_field(frame, x, v, lift, name):
    """A flat display on a dash face."""
    w, h, _ = D.FIELDS[name]
    pts, uv = [], []
    for a, b in ((0, 0), (1, 0), (1, 1), (0, 1)):
        pts.append(on_dash(frame, x, v + h * (0.5 - b), lift) + frame[0][:, 0] * (w * (a - 0.5)))
        uv.append(D.uv_field(name, a, b))
    SCREEN.append(([p.tolist() for p in pts], uv))


def vent(n, frame, x, v, w, h):
    dash_box(n, frame, x, v, w, h, 0.016, DASHUP, paint(GLOSS, "vinyl", [["vent", w * 0.84, h * 0.86, 7]], density=1.9, unique=True))


def dash(n):
    asm("dash_body")
    xs = [-x for x in DASH_X[:0:-1]] + list(DASH_X)
    P = lambda x, p: (x, p[0], min(p[1] + sweep(x), p[1] + (0.0 if p is UP0 else 0.06)))
    for a, b in zip(xs, xs[1:]):
        mid = (a + b) / 2
        for p, q, spec, see in ((UP0, UP1, UPPERP, (mid, 4, 1.4)), (UP1, UP2, UPPERP, (mid, 4, 1.2)), (UP2, UP3, UPPERP, (mid, 2.4, 0.4)), (UP3, UP4, UPPERP, (mid, 1.8, 0)),
                                (UP4, LO1, paint(BLACK, "vinyl", **PLAIN), (mid, 0.6, 0)), (LO1, LO2, LOWERP, (mid, 1.3, 0)), (LO2, LO3, LOWERP, (mid, 1.0, 0)),
                                (LO3, LO4, paint((40, 41, 44), "vinyl", **PLAIN), (mid, 0, 1.2))):
            quad(n, [P(a, p), P(b, p), P(b, q), P(a, q)], spec, see)
    for s in (1, -1):
        e = s * DASH_X[-1]
        quad(n, [P(e, q) for q in (UP0, UP1, UP2, UP3, UP4, LO1, LO2, LO3, LO4)], DASHUP, (s * 4, 1.5, 1.3))
    # side vents
    for s in (1, -1):
        asm("vent_port" if s > 0 else "vent_stbd")
        vent(n, UPPER, s * 0.975, 0.006, 0.150, 0.120)

    asm("dash_stack")
    silver = paint(SILVER, "metal", density=1.2)
    dash_box(n, UPPER, 0.0, 0.004, 0.520, 0.158, 0.018, silver)
    for s in (1, -1):
        dash_box(n, UPPER, s * 0.205, 0.008, 0.084, 0.124, 0.026, paint((120, 123, 128), "metal"), paint(GLOSS, "vinyl", [["vent", 0.066, 0.104, 8]], density=2.2, unique=True))
    dash_box(n, UPPER, 0.0, 0.006, 0.296, 0.134, 0.026, paint((70, 72, 76), "metal"), paint((74, 76, 80), "metal", [["headunit", 0.296, 0.134, 0.164, 0.090]], density=4.0, unique=True))
    live_field(UPPER, 0.0, 0.006, 0.0275, "nav")
    for s in (1, -1):
        cyl(n, on_dash(UPPER, s * 0.116, 0.044, 0.022), on_dash(UPPER, s * 0.116, 0.044, 0.044), 0.0125, BLACKP, n=9, cap0=False)
    dash_box(n, UPPER, 0.0, -0.083, 0.560, 0.014, 0.026, CHROMEP)
    # hooded display on the top of the dash
    box(n, (0, 1.672, 1.150), (0.270, 0.052, 0.110), DASHUP, r=rot(0, 16, 0), faces={"-z": paint(GLOSS, "vinyl")})
    m = rot(0, 16, 0)
    front = v3((0, 1.672, 1.150)) + m @ v3((0, -0.001, -0.0565))
    w, h, _ = D.FIELDS["info"]
    SCREEN.append(([(front + m @ v3((sx * w / 2, sy * h / 2, 0))).tolist() for sx, sy in ((1, 1), (-1, 1), (-1, -1), (1, -1))],
                   [D.uv_field("info", a, b) for a, b in ((0, 0), (1, 0), (1, 1), (0, 1))]))

    asm("dash_climate")
    dash_box(n, LOWER, 0.0, 0.004, 0.372, 0.138, 0.040, DASHLP, paint(DASHL, "vinyl", [["climate", 0.372, 0.138]], density=3.8, unique=True))
    live_field(LOWER, 0.0, -0.014, 0.0415, "climate")
    for s in (1, -1):
        dash_box(n, LOWER, s * 0.232, 0.004, 0.078, 0.108, 0.010, DASHLP, paint((20, 20, 22), "vinyl", [R(0, 0, 0.064, 0.094, (12, 12, 14), hollow=1)], density=1.2))
    asm("dash_switches")
    sw = frame_of(LO3, LO2)
    dash_box(n, sw, 0.0, 0.000, 0.380, 0.074, 0.018, DASHLP, paint((84, 87, 92), "vinyl", [["swpanel", 0.380, 0.074]], density=4.0, unique=True))

    asm("dash_glovebox")
    dash_box(n, LOWER, -0.660, 0.0, 0.640, 0.142, 0.012, DASHLP, paint(DASHL, "vinyl", [R(0, 0, 0.610, 0.118, (74, 77, 82), hollow=1), ["grain"]], density=0.9))
    dash_box(n, LOWER, -0.640, 0.030, 0.120, 0.044, 0.022, paint((76, 79, 84), "vinyl"), paint((66, 69, 74), "vinyl", [["latch"]], density=2.2))
    dash_box(n, UPPER, -0.660, 0.020, 0.460, 0.092, 0.006, DASHUP, paint(DASHU, "vinyl", [["airbag"]], density=2.0))
    asm("dash_driver")
    dash_box(n, LOWER, 0.660, 0.0, 0.560, 0.142, 0.012, DASHLP, paint(DASHL, "vinyl", [["grain"], R(0.17, 0.014, 0.14, 0.060, (76, 79, 84), hollow=1), R(0.17, 0.014, 0.060, 0.016, (30, 30, 32)),
                                                                                     ["knob", -0.20, 0.016, 0.012], ["switch", -0.245, 0.016, 0.020]], density=1.4))

    binnacle(n)


DIAL = (frame_of((1.520, 1.064), (1.680, 1.106)))       # plane of the dials


def on_dial(dx, v, lift=0.0):
    """Point of the dial plane, dx to port of the driver's middle."""
    m, _ = DIAL
    return v3((SEAT_X + dx, 1.626, 1.090)) + m[:, 1] * v + m[:, 2] * lift


def dash_top(z):
    return float(np.interp(z, [UP2[1], UP1[1], UP0[1]], [UP2[0], UP1[0], UP0[0]]))


def binnacle(n):
    """Hood in three arches over the dials, dials in chromed tubs."""
    asm("binnacle")
    outline = [(-0.246, -0.076), (-0.246, 0.010), (-0.224, 0.056), (-0.168, 0.078), (-0.104, 0.081), (-0.070, 0.102), (0.0, 0.116)]
    ring = [(x, v) for x, v in outline] + [(-x, v) for x, v in outline[-2::-1]]
    inner = [(x * 0.945, v * (0.90 if v > 0 else 0.86)) for x, v in ring]
    back, lip, deep = [], [], []
    for (x, v), (xi, vi) in zip(ring, inner):
        p = on_dial(x, v)
        reach = 0.052 + 0.022 * max(0.0, v) / 0.116
        # its back runs down onto the top of the dash, or into its face where the dash is higher
        z = 1.225 + 0.85 * max(0.0, v)
        back.append(v3((p[0], dash_top(z) - 0.005, z)) if p[1] > UP2[0] else v3((p[0], p[1], 1.150)))
        lip.append(on_dial(x, v, reach))
        deep.append((on_dial(xi, vi, reach), on_dial(xi, vi)))
    mid = on_dial(0, 0.0)
    for k in range(len(ring) - 1):
        out = (lip[k] + lip[k + 1]) / 2 - mid
        away = mid + out * 6
        quad(n, [lip[k], lip[k + 1], back[k + 1], back[k]], DASHUP, away)
        quad(n, [lip[k], lip[k + 1], deep[k + 1][0], deep[k][0]], DASHUP, mid + DIAL[0][:, 2] * 4)
        quad(n, [deep[k][0], deep[k + 1][0], deep[k + 1][1], deep[k][1]], paint(BLACK, "vinyl"), on_dial(0, 0.0, 0.03))
    for a, b in zip(range(6), range(6)):
        k = a
        j = len(ring) - 1 - b
        quad(n, [deep[k][1], deep[k + 1][1], deep[j - 1][1], deep[j][1]], paint(GLOSS, "vinyl"), mid + DIAL[0][:, 2] * 4)
    # closed underneath
    quad(n, [lip[0], lip[-1], back[-1], back[0]], DASHUP, mid - DIAL[0][:, 1] * 4)
    quad(n, [lip[0], lip[-1], deep[-1][0], deep[0][0]], DASHUP, mid + DIAL[0][:, 2] * 4)
    quad(n, [deep[0][0], deep[-1][0], deep[-1][1], deep[0][1]], paint(BLACK, "vinyl"), on_dial(0, 0.0, 0.03))
    asm("dials")
    for kind, ((dx, v), r, _) in D.DIALS.items():
        chrome = paint((140, 143, 148), "metal")
        rise = 0.006 if kind == "speed" else 0.0           # the big one laps over its neighbours
        cyl(n, on_dial(dx, v, -0.002), on_dial(dx, v, 0.012 + rise), r * 1.10, chrome, n=20, cap0=False, r1=r * 1.07, front=tuple(DIAL[0][:, 1]),
            cap1=paint((16, 16, 18), "flat2", [["cluster", r, kind]], density=4.2, unique=True, noedge=True))
        pts = [(dx + r * 1.03 * math.cos(a), v + r * 1.03 * math.sin(a)) for a in (2 * math.pi * k / 24 for k in range(24))]
        SCREEN.append(([on_dial(x, y, 0.0135 + rise).tolist() for x, y in pts], [D.uv_dial(kind, x - dx, y - v) for x, y in pts]))


# ------------------------------------------------------------------ controls

WHEEL_C, WHEEL_R = (SEAT_X, 1.384, 0.925), 0.212
WHEEL_AXIS = norm((0.0, 0.285, -0.958))    # to the driver
WHEEL_FWD = norm((0.0, 0.958, 0.285))      # up the rim

# moving controls: the point each turns about. The controller's angles: about +x, top forward = +.
PIVOTS = {"pedal_brake": (0.634, 1.232, 1.240), "pedal_throttle": (0.474, 0.640, 1.095), "gear_lever": (-0.062, 0.985, 0.640), "handbrake": (0.088, 0.975, 0.430)}


def wheel(n):
    """Leather wheel with silver spokes, about its own hub: the node turns with the front wheels."""
    asm("steering_wheel")
    c, a, fwd, port = v3(WHEEL_C), WHEEL_AXIS, WHEEL_FWD, v3((1.0, 0.0, 0.0))
    leather = paint((44, 45, 48), "vinyl")
    torus(n, c, a, WHEEL_R, 0.0175, leather, around=26, sides=6)
    silver = paint(SILVER, "metal", [["wheelkeys"]], density=2.6)
    for s in (1, -1):
        for (hu, hv), (ru, rv), w0, t, spec in (((0.062, 0.012), (0.205, 0.034), 0.066, 0.018, silver), ((0.048, -0.060), (0.112, -0.176), 0.044, 0.016, leather)):
            hub, rim = c + port * s * hu + fwd * hv + a * 0.004, c + port * s * ru + fwd * rv
            d = norm(rim - hub)
            side = norm(np.cross(a, d))
            up = np.cross(d, side)
            box(n, (hub + rim) / 2, (w0, t, float(np.linalg.norm(rim - hub))), spec if spec is not silver else paint(SILVER, "metal"),
                r=np.column_stack([side, up, d]), faces={"+y": spec})
    pad(n, c + a * 0.012, (0.164, 0.044, 0.150), leather, r=np.column_stack([port, a, np.cross(port, a)]), top=paint((46, 47, 50), "vinyl", [["emblem", 0.036]], density=3.0, unique=True),
        corner=0.040, soft=0.018, crown=0.010)


def controls(n):
    asm("column")
    c, a, port = v3(WHEEL_C), WHEEL_AXIS, v3((1.0, 0, 0))
    at = lambda t: c - a * t
    m = np.column_stack([port, WHEEL_FWD, -a])
    box(n, at(0.118), (0.108, 0.104, 0.180), DASHUP, r=m, ch=0.024)
    cyl(n, at(-0.002), at(0.034), 0.030, BLACKP, n=9)
    asm("stalks")
    for s, up in ((1, 0.016), (-1, 0.010)):
        b0 = at(0.085) + WHEEL_FWD * up
        tube(n, [b0 + port * s * 0.045, b0 + port * s * 0.120 + WHEEL_FWD * 0.010, b0 + port * s * 0.172 + WHEEL_FWD * 0.016], 0.0085, BLACKP)
        e = b0 + port * s * 0.172 + WHEEL_FWD * 0.016
        cyl(n, e - port * s * 0.034, e + port * s * 0.026, 0.0125, BLACKP, n=7)
    cyl(n, at(0.140) - port * 0.050 - WHEEL_FWD * 0.012, at(0.140) - port * 0.074 - WHEEL_FWD * 0.012, 0.017, STEELP, n=8)

    tread = paint((40, 40, 42), "rubber", [["ribs", 5]], density=1.8)
    asm("pedal_brake")
    b = "pedal_brake"
    tube(b, [PIVOTS[b], (0.634, 1.000, 1.215), (0.634, 0.830, 1.130)], 0.013, DARKP)
    box(b, (0.634, 0.806, 1.116), (0.130, 0.070, 0.016), DARKP, r=rot(0, 34, 0), faces={"-z": tread})
    asm("pedal_throttle")
    t = "pedal_throttle"
    box(t, (0.474, 0.744, 1.155), (0.062, 0.236, 0.014), DARKP, r=rot(0, 28, 0), faces={"-z": paint((40, 40, 42), "rubber", [["ribs", 10]], density=1.8)})
    asm("footrest")
    box(n, (0.930, 0.742, 1.196), (0.110, 0.300, 0.026), DARKP, r=rot(0, 38, 0), faces={"-z": paint((44, 44, 46), "rubber", [["ribs", 9]], density=1.4)})
    box(n, (0.474, FLOOR_Y + 0.016, 1.112), (0.074, 0.040, 0.040), DARKP)


def console(n):
    """Centre console: gate, transfer lever, cup holder, armrest box."""
    asm("console")
    side = [(-0.020, 0.975), (0.400, 0.975), (0.560, 0.985), (0.840, 1.000), (1.110, 1.205)]       # (z, y) along the top
    top = paint(DASHL, "vinyl", [["grain"]], density=1.1)
    for (z0, y0), (z1, y1) in zip(side, side[1:]):
        quad(n, [(-0.172, y0, z0), (0.172, y0, z0), (0.172, y1, z1), (-0.172, y1, z1)], top, (0, 4, 0))
        for s in (1, -1):
            quad(n, [(s * 0.172, y0, z0), (s * 0.172, y1, z1), (s * 0.196, 0.604, z1), (s * 0.196, 0.604, z0)], DASHLP, (s * 4, 0.9, 0.4))
    for s in (1, -1):
        quad(n, [(s * 0.172, 1.205, 1.110), (s * 0.172, 1.236, 1.152), (s * 0.196, 0.604, 1.316), (s * 0.196, 0.604, 1.110)], DASHLP, (s * 4, 0.9, 1.2))
    quad(n, [(-0.172, 1.205, 1.110), (0.172, 1.205, 1.110), (0.172, 1.236, 1.152), (-0.172, 1.236, 1.152)], LOWERP, (0, 1.6, 0.6))
    quad(n, [(-0.172, 0.975, -0.020), (0.172, 0.975, -0.020), (0.196, 0.604, -0.020), (-0.196, 0.604, -0.020)], DASHLP, (0, 0.8, -3))
    asm("armrest")
    box(n, (0, 1.020, 0.168), (0.300, 0.094, 0.356), DASHLP, ch=0.0)
    pad(n, (0, 1.092, 0.172), (0.316, 0.062, 0.380), paint(DASHU, "vinyl"), top=paint(DASHU, "vinyl", [["stitch", 0.250, 0.310]], density=1.1), corner=0.050, soft=0.024, crown=0.008)
    box(n, (0, 1.050, 0.366), (0.070, 0.026, 0.020), DARKP)
    asm("rear_vent")
    box(n, (0, 0.830, -0.026), (0.150, 0.090, 0.020), DARKP, faces={"-z": paint(GLOSS, "vinyl", [["vent", 0.120, 0.066, 5]], density=1.8)})

    asm("gate")
    gx, gy, gz = PIVOTS["gear_lever"]
    plate = rot(0, -3, 0)
    box(n, (gx - 0.004, 0.992, gz), (0.128, 0.016, 0.196), SILVERP, r=plate, faces={"+y": paint(GLOSS, "vinyl", [["gate", 0.128, 0.196]], density=2.6, unique=True)})
    asm("gear_lever")
    g = "gear_lever"
    tube(g, [(gx, gy, gz), (gx, 1.060, gz + 0.004), (gx, 1.128, gz + 0.010)], 0.0095, CHROMEP)
    cyl(g, (gx, 1.098, gz + 0.007), (gx, 1.142, gz + 0.012), 0.017, CHROMEP, n=9, r1=0.023, cap1=False)
    cyl(g, (gx, 1.142, gz + 0.012), (gx, 1.216, gz + 0.020), 0.023, paint(BLACK, "vinyl"), n=10, cap0=False, r1=0.027, cap1=False)
    cyl(g, (gx, 1.216, gz + 0.020), (gx, 1.236, gz + 0.022), 0.027, paint(BLACK, "vinyl"), n=10, cap0=False, r1=0.015)
    box(g, (gx + 0.023, 1.196, gz + 0.016), (0.012, 0.024, 0.018), CHROMEP)
    asm("transfer_lever")
    tx, tz = -0.052, 0.845
    box(n, (tx, 1.008, tz), (0.118, 0.020, 0.128), DARKP, r=rot(0, -5, 0))
    cyl(n, (tx, 1.012, tz), (tx, 1.066, tz + 0.002), 0.046, BLACKP, n=10, cap0=False, r1=0.018)
    tube(n, [(tx, 1.050, tz), (tx, 1.130, tz + 0.004)], 0.009, STEELP)
    cyl(n, (tx, 1.124, tz + 0.004), (tx, 1.170, tz + 0.006), 0.021, BLACKP, n=9, r1=0.024, cap1=paint(BLACK, "vinyl", [["range"]], density=4.6, unique=True))
    asm("cup_holder")
    cx, cz = 0.092, 0.855
    cyl(n, (cx, 0.992, cz), (cx, 1.014, cz), 0.056, SILVERP, n=14, cap0=False, cap1=paint((16, 16, 18), "vinyl", [["ring", 0, 0, 0.040, 0.006, [40, 40, 44]]], density=1.6))
    asm("bottle")
    water = paint((128, 170, 190), "glass")
    cyl(n, (cx, 1.006, cz), (cx, 1.150, cz), 0.036, water, n=10, front=(-0.4, 0, -1), cap1=False)
    cyl(n, (cx, 1.150, cz), (cx, 1.180, cz), 0.036, water, n=10, cap0=False, r1=0.015, cap1=False)
    cyl(n, (cx, 1.178, cz), (cx, 1.200, cz), 0.0165, paint((40, 84, 160), "paint"), n=8)
    cyl(n, (cx, 1.062, cz), (cx, 1.112, cz), 0.0372, paint((226, 230, 232), "paint", [R(0, 0, 0.22, 0.018, (40, 84, 160))], density=1.6), n=10, cap0=False, cap1=False)

    asm("handbrake_boot")
    hx, hy, hz = PIVOTS["handbrake"]
    box(n, (hx, 0.984, hz + 0.060), (0.062, 0.026, 0.170), DARKP)
    asm("handbrake")
    h = "handbrake"
    tube(h, [(hx, hy, hz), (hx, 1.016, hz + 0.090), (hx, 1.044, hz + 0.170)], 0.011, STEELP)
    cyl(h, (hx, 1.034, hz + 0.142), (hx, 1.072, hz + 0.262), 0.017, BLACKP, n=8, r1=0.020)
    cyl(h, (hx, 1.071, hz + 0.258), (hx, 1.076, hz + 0.274), 0.009, CHROMEP, n=7)


# ------------------------------------------------------------------ seats

def cushion(w, d, seams):
    return paint(SEAT, "vinyl", [["seams", w, d, seams]], density=1.0)


def lean(deg):
    """Frame of a back rest leaning aft: local +y its face toward the bow, +z up it."""
    return rot(0, -deg, 0) @ np.column_stack([(-1.0, 0, 0), (0, 0, 1.0), (0, 1.0, 0)])


def front_seat(n, name, x):
    asm(name)
    ez = EYE_F[1]
    box(n, (x, 0.716, ez + 0.010), (0.500, 0.150, 0.340), DARKP)
    for s in (1, -1):
        box(n, (x + s * 0.205, 0.620, ez + 0.030), (0.050, 0.054, 0.480), STEELP)
    pad(n, (x, 0.836, ez + 0.022), (0.440, 0.130, 0.470), SEATP, top=cushion(0.39, 0.42, "seat"), corner=0.050, soft=0.036, crown=0.006)
    for s in (1, -1):
        pad(n, (x + s * 0.240, 0.842, ez + 0.018), (0.130, 0.150, 0.456), SEATP, corner=0.050, soft=0.046, crown=0.006)
    m = lean(9)
    c = v3((x, 1.270, ez - 0.226))
    back = paint(SEATD, "vinyl", [["pocket"]], density=0.8)
    pad(n, c, (0.440, 0.120, 0.740), SEATP, r=m, top=cushion(0.39, 0.69, "back"), back=back, corner=0.070, soft=0.036, crown=0.008)
    for s in (1, -1):
        pad(n, c + m @ v3((s * 0.226, 0.012, -0.024)), (0.132, 0.132, 0.640), SEATP, r=m, back=SEATP, corner=0.058, soft=0.046, crown=0.006)
    head = c + m @ v3((0, -0.006, 0.370))
    for s in (1, -1):
        tube(n, [head + m @ v3((s * 0.070, 0, -0.012)), head + m @ v3((s * 0.070, 0, 0.052))], 0.008, CHROMEP)
    pad(n, head + m @ v3((0, 0.006, 0.138)), (0.300, 0.112, 0.190), SEATP, r=m, top=SEATP, back=SEATP, corner=0.070, soft=0.040, crown=0.012)
    # recliner lever on the door side, belt buckle on the console side
    s = 1 if x > 0 else -1
    box(n, (x + s * 0.300, 0.800, ez - 0.080), (0.026, 0.060, 0.170), DARKP)
    box(n, (x - s * 0.316, 0.890, ez - 0.070), (0.034, 0.100, 0.046), DARKP, r=rot(0, -12, 0), faces={"+y": paint(RED, "paint")})


def rear_bench(n):
    asm("bench_base")
    ez = EYE_R[1]
    box(n, (0, 0.706, ez - 0.020), (1.960, 0.196, 0.420), paint(DASHL, "canvas", density=0.5))
    m = lean(10)
    for name, x, w in (("bench_port", 0.414, 1.204), ("bench_stbd", -0.606, 0.820)):
        asm(name)
        pad(n, (x, 0.842, ez + 0.050), (w, 0.136, 0.500), SEATP, top=cushion(w - 0.05, 0.45, "bench"), corner=0.050, soft=0.036, crown=0.006)
        c = v3((x, 1.262, ez - 0.222))
        pad(n, c, (w, 0.126, 0.730), SEATP, r=m, top=cushion(w - 0.05, 0.68, "benchback"), back=paint(SEATD, "vinyl", density=0.4), corner=0.060, soft=0.036, crown=0.008)
    for x in (SEAT_X, -SEAT_X):
        asm("head_port" if x > 0 else "head_stbd")
        top = v3((x, 1.262, ez - 0.222)) + m @ v3((0, -0.004, 0.365))
        for s in (1, -1):
            tube(n, [top + m @ v3((s * 0.065, 0, -0.012)), top + m @ v3((s * 0.065, 0, 0.034))], 0.008, CHROMEP)
        pad(n, top + m @ v3((0, 0.004, 0.096)), (0.300, 0.100, 0.142), SEATP, r=m, top=SEATP, back=SEATP, corner=0.055, soft=0.036, crown=0.010)
    asm("buckles")
    for x, z in ((0.230, ez - 0.100), (-0.200, ez - 0.100), (0.030, ez - 0.090)):
        box(n, (x, 0.926, z), (0.050, 0.036, 0.092), DARKP, r=rot(0, -14, 0), faces={"+z": REDP})


def belts(n):
    """Belts hanging from the pillars."""
    for s in (1, -1):
        for name, z, y0, y1 in (("belt_front", -0.060, 2.060, 1.000), ("belt_rear", -1.205, 2.020, 1.000)):
            asm(name + ("_port" if s > 0 else "_stbd"))
            p = lambda y, lift: v3((s * side_x(y), y, z)) + wall(s, True)[:, 2] * lift
            ys = [y0, SILL_Y, 1.35, y1]
            strip(n, [p(y, 0.014) for y in ys], 0.050, 0.004, wall(s, True)[:, 2], BELTP)
            box(n, p(y0 + 0.010, 0.014), (0.076, 0.060, 0.030), DARKP, r=wall(s, True))
            box(n, p(y1 + 0.010, 0.010), (0.090, 0.070, 0.026), DARKP, r=wall(s, True))


# ------------------------------------------------------------------ doors, roof

def door_card(n, s, front):
    asm(("door_front_" if front else "door_rear_") + ("port" if s > 0 else "stbd"))
    z0, z1 = (0.170, 1.050) if front else (-1.090, -0.230)
    zc, length = (z0 + z1) / 2, z1 - z0
    # padded insert, stitched
    wall_box(n, s, zc, 1.462, length * 0.94, 0.168, 0.012, paint(DASHU, "vinyl"), paint((70, 72, 76), "vinyl", [["insert", length * 0.94, 0.168]], density=1.2))
    # arm rest with a silver grip and the window switches
    az = zc - 0.02
    r = wall(s, True)
    alen = length * 0.78
    c = on_wall(s, az, 1.292, 0.034)
    pad(n, c, (alen, 0.076, 0.104), paint(DASHL, "vinyl"), r=np.column_stack([r[:, 0], r[:, 2], -r[:, 1]]), top=paint(DASHL, "vinyl"), corner=0.030, soft=0.022, crown=0.0)
    driver = front and s > 0
    k = 0.23 * alen
    grip = c + r[:, 0] * s * k + r[:, 1] * 0.054 + r[:, 2] * 0.008
    box(n, grip, (0.30 if front else 0.24, 0.010, 0.056), SILVERP, r=r, faces={"+y": paint(SILVER, "metal", [["winsw", 4 if driver else 1]], density=2.4, unique=driver)})
    # handle in its bowl
    hz = zc + 0.30 * length
    wall_box(n, s, hz, 1.470, 0.150, 0.080, 0.020, paint(GLOSS, "vinyl"), paint((20, 20, 22), "vinyl", [R(0, 0, 0.130, 0.060, (12, 12, 13), hollow=1)], density=1.4))
    h0, h1 = on_wall(s, hz - 0.044, 1.474, 0.020), on_wall(s, hz + 0.044, 1.474, 0.020)
    tube(n, [h0, h0 + r[:, 2] * 0.014, h1 + r[:, 2] * 0.014, h1], 0.0085, CHROMEP)
    # map pocket and speaker under the bend
    low = wall(s, False)
    wall_box(n, s, zc - 0.10 * length, 0.800, length * 0.60, 0.150, 0.034, DASHLP, paint((90, 93, 98), "vinyl", [["grain"], R(0, 0.050, length * 0.54, 0.020, (34, 34, 36))], density=0.8))
    sz = zc + 0.34 * length
    a = on_wall(s, sz, 0.850, -0.002)
    cyl(n, a, a + low[:, 2] * 0.018, 0.088, DASHLP, n=16, cap0=False, r1=0.084, cap1=paint((50, 52, 55), "vinyl", [["grille", 0.076]], density=1.6))


def quarter(n, s):
    """Black triangle at the foot of a front window, where the mirror is bolted on, with the tweeter."""
    if s:
        asm("quarter_port" if s > 0 else "quarter_stbd")
        x = lambda y: s * (side_x(y) + 0.020)
        tri = [(x(1.712), 1.712, 1.016), (x(1.712), 1.712, 1.206), (x(1.860), 1.860, 1.120)]
        quad(n, tri, BLACKP, (0, 1.75, 1.1))
        out = [(s * (abs(a) + 0.014), b, c) for a, b, c in tri]
        quad(n, out, BLACKP, (s * 4, 1.75, 1.1))
        for i, j in ((0, 2),):
            quad(n, [tri[i], tri[j], out[j], out[i]], BLACKP, (0, 2.6, 0.2))
        r = wall(s, True)[:, 2]
        p = v3((x(1.758), 1.758, 1.126))
        cyl(n, p - r * 0.004, p + r * 0.012, 0.032, paint((52, 54, 57), "vinyl"), n=12, cap0=False, cap1=paint((64, 66, 70), "metal", [["grille", 0.028]], density=2.4))


def roof_fittings(n):
    for s in (1, -1):
        asm("visor_port" if s > 0 else "visor_stbd")
        z0, z1 = 0.540, 0.738
        a, b = v3((s * 0.430, roof_y(z0) - 0.016, z0)), v3((s * 0.430, roof_y(z1) - 0.016, z1))
        d = norm(b - a)
        up = norm(np.cross(d, (1, 0, 0)))
        sticker = [["vislabel"]] if s < 0 else []
        box(n, (a + b) / 2, (0.560, 0.020, float(np.linalg.norm(b - a))), paint(HEAD, "vinyl"), r=np.column_stack([np.cross(up, d), up, d]),
            faces={"-y": paint((168, 168, 162), "vinyl", [R(0, 0, 0.53, 0.17, (140, 140, 134), hollow=1)] + sticker, density=1.4, unique=s < 0)})
        for x in (0.170, 0.690):
            p = v3((s * x, roof_y(0.742) - 0.012, 0.742))
            cyl(n, p - (0.022, 0, 0), p + (0.022, 0, 0), 0.0125, paint((140, 140, 134), "vinyl"), n=6)
    asm("overhead")
    z = 0.560
    box(n, (0, roof_y(z) - 0.014, z), (0.200, 0.040, 0.230), paint((150, 150, 146), "vinyl"), faces={"-y": paint((146, 146, 142), "vinyl", [["overhead"]], density=2.0, unique=True)})
    asm("dome_lamp")
    z = -0.420
    box(n, (0, roof_y(z) - 0.010, z), (0.150, 0.032, 0.110), paint((150, 150, 146), "vinyl"), faces={"-y": paint((232, 228, 208), "glass", [R(0, 0, 0.13, 0.09, (200, 196, 176), hollow=1)], density=1.6)})
    for s, z, name in ((-1, 0.200, "grab_front"), (1, -0.640, "grab_rear_port"), (-1, -0.640, "grab_rear_stbd")):
        asm(name)
        x = s * 0.862
        y = 2.302
        tube(n, [(x, y - 0.006, z - 0.110), (x - s * 0.036, y - 0.030, z - 0.084), (x - s * 0.036, y - 0.030, z + 0.084), (x, y - 0.006, z + 0.110)], 0.0125, paint((140, 141, 138), "vinyl"))
    for s in (1, -1):
        asm("pillar_grip_port" if s > 0 else "pillar_grip_stbd")
        # the foot of the pillar turns in toward the bonnet
        x = lambda y, z: s * (side_x(y) - max(0.0, z - 1.224) * 0.174 + 0.002)
        q = lambda t: v3((x(1.790 + 0.30 * t, 1.350 - 0.36 * t), 1.790 + 0.30 * t, 1.350 - 0.36 * t))
        off = v3((-s * 0.046, 0, -0.030))
        grip = paint((132, 134, 134), "vinyl")
        tube(n, [q(0.0), q(0.12) + off, q(0.88) + off, q(1.0)], 0.0190, grip)
        for t in (0.0, 1.0):
            d = norm(q(1.0) - q(0.0))
            face = norm(np.cross(np.cross(d, (-s * 0.93, -0.36, -0.10)), d))
            box(n, q(t), (0.044, 0.026, 0.070), grip, r=np.column_stack([np.cross(face, d), face, d]))
    asm("mirror")
    tube(n, [(0, roof_y(0.700) + 0.004, 0.700), (0, 2.240, 0.716), (0, 2.196, 0.706)], 0.011, BLACKP)
    m = rot(8, 10, 0)
    c = v3((0.004, 2.168, 0.692))
    box(n, c, (0.300, 0.086, 0.030), BLACKP, r=m, faces={"-z": paint((136, 156, 172), "glass", [["mirror"]], density=1.8, unique=True)})


def clutter(n):
    """What the crew left: a folded map, a radio."""
    asm("map")
    z = 1.395
    y = float(np.interp(z, [UP1[1], UP0[1]], [UP1[0], UP0[0]]))
    up = norm((0.0, UP0[1] - UP1[1], -(UP0[0] - UP1[0])))
    m = np.column_stack([norm(np.cross(up, (0, 0, 1))), up, norm(np.cross(np.cross(up, (0, 0, 1)), up))]) @ rot(14, 0, 0)
    box(n, v3((-0.560, y, z)) + up * 0.0085, (0.260, 0.012, 0.170), paint((206, 200, 176), "paint"), r=m, faces={"+y": paint((206, 200, 176), "flat2", [["mapsheet"]], density=1.8, unique=True, noedge=True)})
    asm("radio")
    r = rot(-22, 0, 0)
    c = v3((0.020, 0.933, -0.640))
    box(n, c, (0.074, 0.040, 0.180), paint((44, 46, 42), "vinyl"), r=r, faces={"+y": paint((44, 46, 42), "vinyl", [["handset"]], density=2.2, unique=True)})
    e = c + r @ v3((0.022, 0, 0.088))
    cyl(n, e, e + r @ v3((0, 0.004, 0.150)), 0.008, BLACKP, n=6, r1=0.005)


def build():
    n = "interior"
    shell_floor(n)
    shell_walls(n)
    shell_rear(n)
    shell_roof(n)
    seals(n)
    dash(n)
    controls(n)
    console(n)
    front_seat(n, "seat_driver", SEAT_X)
    front_seat(n, "seat_passenger", -SEAT_X)
    rear_bench(n)
    belts(n)
    for door, (row, s, _) in DOORS.items():
        door_lining(door + "_in", row, s)
        door_seal(door + "_in", row, s)
        door_card(door + "_in", s, row == "front")
        if row == "front":
            quarter(door + "_in", s)
    roof_fittings(n)
    clutter(n)
    wheel("steering_wheel")


# ------------------------------------------------------------------ source model

NEW = ("interior", "steering_wheel", *PIVOTS, *(d + "_in" for d in DOORS))
OUTER = "paint"            # material of the truck's drawn meshes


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
    for name, rel in zip(("source.glb", "paint.png"), VEHICLES[VEHICLE]):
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
    holder = doc["meshes"][doc["nodes"][index["body_cab"]]["mesh"]]
    for name, (_, _, hinge) in DOORS.items():
        index[name] = len(doc["nodes"])
        doc["nodes"].append({"name": name, "translation": list(hinge), "extras": {"combinedassaultRole": "part", "combinedassaultInterface": name}})
        doc["nodes"][index[VEHICLE]].setdefault("children", []).append(index[name])
    for name in NEW:
        doc["meshes"].append(dict(copy.deepcopy(holder), name=name))
        node = {"name": name, "mesh": len(doc["meshes"]) - 1}
        if name == "steering_wheel":
            node["translation"], node["rotation"] = wheel_pose()
        elif name in PIVOTS:
            node["translation"] = [float(v) for v in PIVOTS[name]]
        doc["nodes"].append(node)
        doc["nodes"][index[name[:-3] if name.startswith("door_") else VEHICLE]].setdefault("children", []).append(len(doc["nodes"]) - 1)
    glb.write(out["source.glb"], doc, blob)
    return out


# ------------------------------------------------------------------ the old blocks

def drawn(doc, blob):
    """{node: [(world points 3x3, uv 3x2, material name)]} of every drawn mesh, triangles in file order."""
    worlds = K.world_matrices(doc)
    return {node["name"]: K.triangles(doc, blob, worlds, node["name"]) for node in doc["nodes"]
            if "mesh" in node and node["name"] not in NEW and not node["name"].startswith(("collider", "socket", "hit_"))}


def old_cab(tris):
    """Triangles of the blocks the new cab replaces: loose lumps wholly inside the shell (seats, dash, console, wheel, mirror)
    and the stray end of a wheel arch behind the bench. The bulkhead stays: the engine bay needs its other face."""
    parent = {}

    def find(a):
        while parent.setdefault(a, a) != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a
    keys = [[tuple(np.round(p, 3)) for p in t[0]] for t in tris]
    for k in keys:
        for v in k[1:]:
            parent[find(v)] = find(k[0])
    lumps = {}
    for i, k in enumerate(keys):
        lumps.setdefault(find(k[0]), []).append(i)
    gone = []
    for run in lumps.values():
        pts = np.concatenate([tris[i][0] for i in run])
        (x0, y0, z0), (x1, y1, z1) = pts.min(0), pts.max(0)
        bulkhead = z0 > 1.30 and x1 - x0 > 2
        if max(-x0, x1) < 1.18 and y0 > 0.52 and y1 < 2.32 and z0 > -1.62 and z1 < 1.80 and not bulkhead:
            gone += run
    return gone


DIRS = [norm((math.cos(k * 2.39996) * math.sqrt(1 - z * z), z, math.sin(k * 2.39996) * math.sqrt(1 - z * z)))
        for k, z in ((k, 1 - 2 * (k + 0.5) / 1100) for k in range(1100))]
VIEWS = [(x, y, z) for x in (-0.95, -0.45, 0.0, 0.45, 0.95) for y in (1.30, 1.65, 2.00) for z in (-0.75, -0.25, 0.35, 0.80)] + \
        [(x, y, z) for x in (-0.8, 0.0, 0.8) for y in (1.3, 2.0, 2.9) for z in (-3.4, -2.6, -1.9)]


def unseen(doc, blob, parts, gone, open_work):
    """{node: [triangle numbers]} no one can see from the front of the face: not from outside (through the window openings
    included), not from the cab or the bed. A part that turns is hidden by nothing but itself, and hides nothing."""
    from mathutils import Vector
    from mathutils.bvhtree import BVHTree

    def tree_of(tris):
        verts = [Vector(p) for t in tris for p in t]
        return BVHTree.FromPolygons(verts, [(3 * i, 3 * i + 1, 3 * i + 2) for i in range(len(tris))], all_triangles=True)

    def fan(name):
        return [np.array((p["p"][0], p["p"][k], p["p"][k + 1])) for p in K.NODES[name] for k in range(1, len(p["p"]) - 1)]

    solid = {n: [t[0] for k, t in enumerate(tris) if k not in gone.get(n, ()) and k not in open_work.get(n, ())] for n, tris in parts.items()}
    fixed = [n for n in parts if n.startswith("body")]
    still = tree_of([t for n in fixed for t in solid[n]] + fan("interior"))
    rays = [Vector(d) for d in DIRS]
    eyes = [np.array(v) for v in VIEWS]
    out, total = {}, 0
    for node, tris in parts.items():
        tree = still if node in fixed else tree_of(solid[node])
        drop = []
        for k, (t, _, _) in enumerate(tris):
            if k in gone.get(node, ()):
                drop.append(k)
                continue
            n = np.cross(t[1] - t[0], t[2] - t[0])
            size = np.linalg.norm(n)
            see = False
            if size > 1e-8:
                n = n / size
                half = [r for r in rays if np.dot(n, r) > 0.03]
                for p in spots(t):
                    q = p + n * 0.0012
                    o = Vector(q)
                    if any(tree.ray_cast(o, r)[0] is None for r in half):
                        see = True
                        break
                    if node in fixed:
                        for e in eyes:
                            d = e - q
                            far = float(np.linalg.norm(d))
                            if np.dot(d, n) > 0 and tree.ray_cast(o, Vector(d / far), far)[0] is None:
                                see = True
                                break
                    if see:
                        break
            if not see:
                drop.append(k)
        out[node] = drop
        total += len(drop)
        print("  %-14s %5d triangles, %5d unseen or replaced" % (node, len(tris), len(drop)))
    print("source triangles", sum(map(len, parts.values())), "dropped", total, "of which the old cab", sum(map(len, gone.values())))
    return out


class Below(K.MaxRects):
    """The atlas packer, kept off the rows the exterior uses."""

    def __init__(self, free):
        super().__init__([(0, TOP, K.SIZE, K.SIZE - TOP)])


def main(work, vehicle="toyota_technical"):
    global VEHICLE
    VEHICLE = vehicle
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
    gone = {"body_cab": set(old_cab(parts["body_cab"]))}
    dropped = unseen(doc, blob, parts, gone, lattice(parts, files["paint.png"]))

    full = K.extents()
    # the rubbers are left out of the cull: it probes a face at its corners, and theirs run the length of a window
    rubber = {n: [p for p in polys if K.PARTS[p["c"]]["asm"].startswith("seal")] for n, polys in K.NODES.items()}
    ids = {id(p) for run in rubber.values() for p in run}
    for n in list(K.NODES):
        K.NODES[n] = [p for p in K.NODES[n] if id(p) not in ids]
    K.cull_buried()
    for n, run in rubber.items():
        K.NODES[n] += run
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
        json.dump({"vehicle": VEHICLE, "drop": dropped, "screen": SCREEN}, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": list(islands.values())}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "hilux_interior"), *args[1:2])

"""MIM-104 Patriot launching station (M901 on its M860A1 semi-trailer): the whole model, one sheet + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/model_mim104.py" -- <work dir>
    python tools/internal/model_mim104_paint.py <work dir>

Frame: pack (x port, y up, z forward), the kingpin over the origin, as the tow code wants it. Proportions are scaled from
photographs on the old rig's axles (1.34 m tandem, 1.24 m tyres), which stay where they were. Shapes and colours shared
with the tractor come from model_hemtt.py, the kit, sheet packing and AO bake from interior_m1a2.py.
Writes <work>/mesh.npz, layout.json, parts.json, meta.json, ao.png.

Rest pose: launcher level, antenna mast lying along it, outriggers swung out with their pads on the ground. The script
(scripts/mim104.js) folds the outriggers on tow, stands the mast up, follows the launcher with its rams and takes the
covers off spent tubes. Moving parts are written here where they stand at rest, each under its own node.
"""
import json
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
import model_hemtt as H  # noqa: E402
from interior_m1a2 import R, T, asm, box, corners, cyl, edgebolts, face, knob, lamp, norm, paint, tube, v3  # noqa: E402
from model_hemtt import (ALUP, AMBERP, BLACKP, CARC, CARCD, CARCDP, CARCP, DARKP, FRAME, FRAMEP, INK, METALP, PALE, PANEL,  # noqa: E402
                         PANELP, RED, RUBBER, RUBBERP, STEELP, YELLOW, across, camo, carc, lathe, prism, quad, round_)

SIZE = 2032                 # see model_hemtt.py: the three damage tiles have to fit a 4096 atlas two high

CAMOP = paint(CARC, "camo", unique=True)
HID = paint(CARC, "camo", unique=True, density=0.3)         # faces only a crouching player finds
CHROME = paint((176, 180, 178), "metal", density=0.8)
CABLE = paint((24, 24, 23), "rubber")
ROPE = paint((96, 92, 74), "paint")
COVER = (118, 112, 84)      # the canisters' glass-fibre front covers

# ------------------------------------------------------------------ where things are

HW = 1.22
DECK, DECK_REAR, DECK_FRONT = 2.02, -2.25, 0.95             # gooseneck
BED, BED_FRONT, BED_REAR = 1.60, -5.45, -7.78               # the turntable's bed
AXLES = (-6.55, -7.89)
WHEELS = {"04_WHEEL_%02d_%s" % (i, side): (x, 0.62, z) for i, z in enumerate(AXLES) for side, x in (("L", -1.05), ("R", 1.05))}
YAW = v3((0.0, 1.76, -6.85))
HINGE = v3((0.0, 2.20, -7.90))           # high and far back enough for the tubes' tails to clear the bed at 85 degrees
TUBES = {0: (-0.49, 0.57), 1: (0.49, 0.57), 2: (-0.49, 1.55), 3: (0.49, 1.55)}      # station -> (x, above the hinge)
TAIL, MUZZLE = -0.50, 5.50                                  # along the launcher from the hinge
BODY = 0.44                                                 # half a canister
RAM_X, RAM_FOOT, RAM_HEAD = 0.80, (1.98, -6.65), (-0.07, 2.60)      # foot (y, z) on the turntable; head (above, along) on the launcher
MAST = v3((1.19, 2.21, -6.25))
SECTIONS = (2.5, 2.2)                                       # how far the two upper mast sections run out

# outriggers: root on the trailer, the way they swing out (degrees forward of straight out)
LEGS = {"FL": (1.22, -2.62, 35.0), "FR": (-1.22, -2.62, 35.0), "RL": (1.22, -8.88, -45.0), "RR": (-1.22, -8.88, -45.0)}
ARM, SLOPE = 1.25, 10.6                                     # length, degrees below level at rest
TOP, LOW = (0.0, 1.42), (0.10, 1.04)                       # (out, up) of the two root pins; the lower one further out, or the arms cross over as they fold
TIP = (ARM * math.cos(math.radians(SLOPE)), TOP[1] - ARM * math.sin(math.radians(SLOPE)))
POST = 0.17                                                 # the leg stands this far outside the arm's pin


def out_of(leg):
    """Columns athwart, up, out of an outrigger's own frame."""
    x, _, turn = LEGS[leg]
    s = 1 if x > 0 else -1
    a = math.radians(turn)
    out = v3((s * math.cos(a), 0, math.sin(a)))
    return np.column_stack([np.cross((0, 1, 0), out), (0, 1, 0), out])


def foot(leg):
    x, z, _ = LEGS[leg]
    return v3((x, 0, z)) + out_of(leg) @ v3((0, 0, TIP[0] + POST))


def up_(x, above, along):
    """A point on the launcher at rest: across, above the hinge, along from it."""
    return v3((x, HINGE[1] + above, HINGE[2] + along))


def ram_rest():
    """Foot and head of the rams at rest, in the plane x = RAM_X."""
    return v3((RAM_X, RAM_FOOT[0], RAM_FOOT[1])), up_(RAM_X, *RAM_HEAD)


def slab(node, x0, x1, y0, y1, z0, z1, spec, **kw):
    box(node, ((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2), (abs(x1 - x0), abs(y1 - y0), abs(z1 - z0)), spec, **kw)


def rod(node, a, b, r, spec, n=8, **kw):
    round_(node, a, b, r, spec, n=n, **kw)


def hang(points, steps=3):
    """A cable's polyline rounded off: a curve through the points (Catmull-Rom)."""
    p = [v3(q) for q in points]
    p = [2 * p[0] - p[1]] + p + [2 * p[-1] - p[-2]]
    out = []
    for a, b, c, d in zip(p, p[1:], p[2:], p[3:]):
        for k in range(steps):
            t = k / steps
            out.append(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    return out + [p[-2]]


# ------------------------------------------------------------------ gooseneck

def gooseneck():
    node = "CHASSIS"
    asm("frame")
    side = [(DECK_FRONT, DECK - 0.03), (DECK_FRONT, 1.83), (0.55, 1.60), (DECK_REAR, 1.50), (DECK_REAR, DECK - 0.03)]
    top = paint(FRAME, "tread", unique=True, tint=1.45, density=0.8)
    slab(node, -HW, HW, DECK - 0.03, DECK, DECK_REAR, DECK_FRONT, CARCP, faces={"+y": top})
    for s in (1, -1):
        mark = [T(0.95, 0.10, 0.075, "1-43ADA", PALE), T(-0.48, 0.10, 0.045, "NO STEP", PALE)] if s > 0 else \
            [T(-0.95, 0.10, 0.075, "1-43ADA", PALE), T(0.48, 0.10, 0.045, "NO STEP", PALE)]
        a, b = s * (HW - 0.10), s * (HW - 0.02)
        across(node, side, min(a, b), max(a, b), CARCDP, faces={"b" if s > 0 else "a": camo(mark)})
        for z in (0.30, -0.45, -1.20, -1.95):
            box(node, (s * (HW - 0.012), 1.80, z), (0.020, 0.36, 0.030), CARCDP)
        box(node, (s * (HW - 0.006), 1.90, 0.62), (0.030, 0.075, 0.115), AMBERP)
    # nose plate with the glad-hands and the light cable's socket
    quad(node, (-HW + 0.06, 1.83, DECK_FRONT - 0.004), (HW - 0.06, 1.83, DECK_FRONT - 0.004), (HW - 0.06, DECK - 0.03, DECK_FRONT - 0.004),
         (-HW + 0.06, DECK - 0.03, DECK_FRONT - 0.004), camo([T(0.62, 0.0, 0.070, "A 14", PALE), edgebolts(0.02, 0.2, 0.008)]), toward=(0, 1.9, 9))
    quad(node, (-HW + 0.10, 1.83, DECK_FRONT - 0.004), (HW - 0.10, 1.83, DECK_FRONT - 0.004), (HW - 0.10, 1.60, 0.55), (-HW + 0.10, 1.60, 0.55),
         HID, toward=(0, 0, 5))
    quad(node, (-HW + 0.10, 1.60, 0.55), (HW - 0.10, 1.60, 0.55), (HW - 0.10, 1.50, DECK_REAR), (-HW + 0.10, 1.50, DECK_REAR), HID, toward=(0, -9, -0.5))
    quad(node, (-HW + 0.10, 1.50, DECK_REAR), (HW - 0.10, 1.50, DECK_REAR), (HW - 0.10, DECK - 0.03, DECK_REAR), (-HW + 0.10, DECK - 0.03, DECK_REAR),
         CARCDP, toward=(0, 1.8, -9))
    for x, colour in ((0.26, RED), (-0.26, (38, 84, 178))):
        box(node, (x, 1.885, DECK_FRONT + 0.020), (0.070, 0.050, 0.050), METALP)
        box(node, (x, 1.885, DECK_FRONT + 0.055), (0.050, 0.066, 0.030), paint(colour, "paint"))
    rod(node, (0, 1.89, DECK_FRONT - 0.01), (0, 1.89, DECK_FRONT + 0.055), 0.042, BLACKP, n=12)
    asm("coupler")
    slab(node, -0.62, 0.62, 1.455, 1.61, -0.95, 0.54, FRAMEP, faces={"-y": paint((92, 92, 84), "metal", density=0.5)})
    rod(node, (0, 1.46, 0), (0, 1.36, 0), 0.045, STEELP, n=14)
    rod(node, (0, 1.37, 0), (0, 1.335, 0), 0.062, STEELP, n=14)
    asm("drop")
    # the belly the front outriggers hang on, and the sloped webs either side of it
    across(node, [(DECK_REAR, DECK - 0.03), (DECK_REAR, 1.50), (-2.36, 1.00), (-3.02, 0.96), (-3.02, 1.46), (-2.62, DECK - 0.03)], -0.98, 0.98, CARCDP,
           faces={0: paint(CARC, "camo", [["seams", 3, 1], edgebolts(0.03, 0.16)], unique=True), 1: paint(CARC, "camo", [["seams", 3, 1], edgebolts(0.03, 0.16)], unique=True),
                  4: camo([["vents", 0, 0.0, 1.2, 0.22, 5]]), "a": CAMOP, "b": CAMOP, 5: paint(FRAME, "tread", unique=True, tint=1.45, density=0.7)})
    for s in (1, -1):
        slab(node, s * 0.97, s * 1.23, 0.72, 1.62, -2.315, -2.290, paint((24, 24, 22), "rubber", [["edgebolts", 0.03, 0.14, 0.008]], unique=True, density=0.7))
        slab(node, s * 0.96, s * 1.20, 1.575, 1.625, -2.330, -2.275, METALP)
        # battery box on the curb side, fire point on the other
        box(node, (s * 1.03, 1.80, -2.43), (0.12, 0.30, 0.22), CARCP, faces={"+x" if s > 0 else "-x": paint(CARC, "carc", [R(0, 0.02, 0.12, 0.10, YELLOW), T(0, 0.036, 0.030, "FIRE", INK), T(0, -0.006, 0.024, "POINT", INK), corners(0.02, 0.007)], unique=True)})


def rails():
    node = "RAILS"
    asm("rails")
    high = DECK + 1.04
    posts = [(1.17, 0.86), (1.17, -0.15), (1.17, -1.15), (1.17, -2.16)]
    line = [(x, z) for x, z in reversed(posts)] + [(0.0, 0.88)] + [(-x, z) for x, z in posts]
    for x, z in line:
        tube(node, [(x, DECK - 0.01, z), (x, high, z)], 0.019, CARCDP)
        box(node, (x, DECK + 0.02, z), (0.07, 0.045, 0.07), METALP)
    for y in (DECK + 0.52, high - 0.03):
        for (xa, za), (xb, zb) in zip(line, line[1:]):
            sag = 0.035
            a, b = v3((xa, y, za)), v3((xb, y, zb))
            tube(node, [a, a * 0.75 + b * 0.25 - v3((0, sag * 0.8, 0)), (a + b) / 2 - v3((0, sag, 0)), a * 0.25 + b * 0.75 - v3((0, sag * 0.8, 0)), b], 0.009, ROPE)


# ------------------------------------------------------------------ generator

GEN = (-1.02, 1.02, DECK + 0.10, 3.46, -1.42, 0.50)


def generator():
    node = "GENERATOR"
    x0, x1, y0, y1, z0, z1 = GEN
    asm("gen_skid")
    for s in (1, -1):
        slab(node, s * 0.72, s * 0.90, DECK - 0.005, y0, z0 + 0.04, z1 - 0.04, FRAMEP)
    for z in (-1.25, -0.46, 0.33):
        slab(node, -0.95, 0.95, DECK - 0.005, y0 - 0.02, z - 0.05, z + 0.05, FRAMEP)
    asm("gen_body")
    port = [edgebolts(0.035, 0.17, 0.008)]
    star = [edgebolts(0.035, 0.17, 0.008)]
    back = [edgebolts(0.035, 0.17, 0.008)]
    slab(node, x0, x1, y0, y1, z0, z1, CARCP, faces={
        "+x": camo(port, density=1.1), "-x": camo(star, density=1.1), "+y": camo([["seams", 2, 3], edgebolts(0.04, 0.2)], density=0.8),
        "+z": camo(back), "-z": camo(back), "-y": HID})
    # two doors a side, proud of the panel, with their hinges, latches and louvres
    for s in (1, -1):
        x = s * 1.02
        out = "+x" if s > 0 else "-x"
        for k, (za, zb) in enumerate(((-1.30, -0.52), (-0.44, 0.34))):
            zm, w = (za + zb) / 2, zb - za
            low = k == (0 if s > 0 else 1)
            d = [edgebolts(0.025, 0.15, 0.006), ["vents", 0, 0.32, w * 0.74, 0.22, 6]] if low else [edgebolts(0.025, 0.15, 0.006), ["panel", 0, 0.30, w * 0.7, 0.26], T(0, 0.33, 0.062, "15 KW", PALE), T(0, 0.25, 0.062, "400 HZ", PALE)]
            box(node, (x + s * 0.008, 2.72, zm), (0.020, 1.06, w), CARCDP, faces={out: camo(d)})
            for y in (2.36, 3.08):
                box(node, (x + s * 0.022, y, za + 0.03 if k == 0 else zb - 0.03), (0.016, 0.10, 0.040), METALP)
            for y in (2.55, 2.90):
                box(node, (x + s * 0.028, y, zb - 0.09 if k == 0 else za + 0.09), (0.026, 0.085, 0.045), BLACKP)
        box(node, (x + s * 0.010, 3.385, -0.46), (0.024, 0.11, 1.50), CARCDP, faces={out: paint(CARCD, "carc", [["vents", 0, 0, 1.40, 0.085, 2]], unique=True)})
    # air outlets fore and aft under hinged visors, control panel at the back
    for z, way in ((z0, -1), (z1, 1)):
        key = "+z" if way > 0 else "-z"
        box(node, (0, 3.20, z + way * 0.008), (1.66, 0.36, 0.022), BLACKP, faces={key: paint((34, 36, 31), "paint", [["vents", 0, 0, 1.58, 0.32, 9]], unique=True)})
        across(node, [(z + way * 0.002, 3.440), (z + way * 0.32, 3.370), (z + way * 0.32, 3.354), (z + way * 0.002, 3.424)], -0.88, 0.88, CARCDP, faces={0: CAMOP})
        for s in (1, -1):
            tube(node, [(s * 0.86, 3.10, z + way * 0.004), (s * 0.86, 3.352, z + way * 0.28)], 0.010, METALP)
    dials = [["panel", 0, 0, 1.06, 0.50], T(0, 0.205, 0.034, "GENERATOR SET CONTROL", PALE)]
    dials += [["dial", -0.42 + 0.17 * k, 0.085, 0.056, 0.15 + 0.2 * k] for k in range(4)] + [["switch", 0.30 + 0.075 * k, 0.09, 0.034] for k in range(3)]
    dials += [lamp(-0.44 + 0.11 * k, -0.05, c, 0.016) for k, c in enumerate(((196, 48, 32), (222, 150, 40), (96, 190, 90), (96, 190, 90)))]
    dials += [knob(0.14 + 0.13 * k, -0.06, 0.028) for k in range(3)] + [["sticker", -0.22, -0.17, 0.46, 0.085, "DANGER", "208 VOLTS", (186, 40, 30)], ["keys", 0.26, -0.17, 0.30, 0.08, 1, 5]]
    box(node, (0.10, 2.58, z0 - 0.012), (1.16, 0.58, 0.030), CARCDP, faces={"-z": paint(PANEL, "paint", dials, unique=True, density=2.0)})
    box(node, (-0.76, 2.60, z0 - 0.010), (0.36, 0.62, 0.026), CARCDP, faces={"-z": camo([corners(0.025, 0.008), ["panel", 0, 0, 0.26, 0.48]])})
    asm("gen_top")
    rod(node, (-0.62, y1 - 0.01, 0.10), (-0.62, y1 + 0.16, 0.10), 0.048, paint((74, 58, 46), "metal"), n=12)
    rod(node, (-0.62, y1 + 0.15, 0.09), (-0.62, y1 + 0.21, 0.02), 0.052, paint((60, 48, 40), "metal"), n=12)
    rod(node, (0.60, y1 - 0.01, -0.30), (0.60, y1 + 0.05, -0.30), 0.070, METALP, n=12)
    for s in (1, -1):
        for z in (-1.20, 0.28):
            tube(node, [(s * 0.90, y1 - 0.01, z - 0.05), (s * 0.90, y1 + 0.075, z - 0.03), (s * 0.90, y1 + 0.075, z + 0.03), (s * 0.90, y1 - 0.01, z + 0.05)], 0.014, METALP)
    # power lead down to the trailer
    tube(node, [(0.84, 2.40, z0 - 0.005), (0.86, 2.36, z0 - 0.10), (0.88, 2.16, z0 - 0.16), (0.88, DECK + 0.02, z0 - 0.30), (0.86, DECK + 0.02, -2.14)], 0.024, CABLE)


# ------------------------------------------------------------------ frame, electronics, bed

def control_panel(u, v):
    """The launcher control unit, centred on (u, v): a plate with its legends, switches and lamps."""
    d = [R(u, v, 0.42, 0.52, (52, 56, 46)), R(u, v, 0.40, 0.50, (150, 152, 136), hollow=True), T(u, v + 0.215, 0.026, "LAUNCH CONTROL UNIT", PALE)]
    for k in range(7):
        d.append(lamp(u - 0.165 + 0.055 * k, v + 0.165, (170, 44, 32) if k < 5 else (96, 180, 84), 0.011))
    d += [R(u - 0.045, v + 0.085, 0.10, 0.034, (186, 34, 26)), T(u - 0.045, v + 0.085, 0.018, "DANGER", PALE), R(u - 0.045, v + 0.040, 0.10, 0.050, (214, 212, 198))]
    for i in range(3):
        for j in range(3):
            d.append(lamp(u + 0.075 + 0.045 * j, v + 0.10 - 0.05 * i, (200, 70, 34) if i == 2 else (28, 28, 26), 0.012))
    for k in range(3):
        d.append(["switch", u - 0.155, v + 0.10 - 0.075 * k, 0.026])
    d += [knob(u - 0.14, v - 0.145, 0.026), knob(u - 0.05, v - 0.145, 0.026), knob(u - 0.14, v - 0.215, 0.018), knob(u - 0.05, v - 0.215, 0.018)]
    d += [R(u + 0.095, v - 0.085, 0.17, 0.040, (24, 25, 23)), T(u + 0.095, v - 0.085, 0.015, "CONNECT", PALE), ["keys", u + 0.095, v - 0.175, 0.17, 0.070, 2, 4]]
    return d


LEM = (0.30, 1.21, 1.28, 2.03, -4.55, -3.05)


def electronics():
    node = "CABINETS"
    x0, x1, y0, y1, z0, z1 = LEM
    mid = 0.46                              # a panel's width
    for s in (1, -1):
        asm("cabinet_" + ("p" if s > 0 else "s"))
        out = "+x" if s > 0 else "-x"
        # seen from outside, u runs aft to port and forward to starboard
        if s > 0:
            d = [["panel", -mid, 0, 0.42, 0.62], ["panel", 0, 0, 0.42, 0.62], T(-mid, 0.22, 0.038, "ACCESS PANEL", PALE), T(-mid, 0.17, 0.038, "SELECTABLE", PALE),
                 T(-mid, 0.12, 0.038, "POWER SUPPLIES", PALE), T(0, 0.23, 0.038, "ACCESS PANEL", PALE), T(0, 0.18, 0.034, "LOGIC AND ORDNANCE", PALE),
                 T(0, 0.135, 0.038, "POWER SUPPLY", PALE), T(0, 0.0, 0.105, "LS 4", PALE), T(0, -0.26, 0.030, "DRAIN PLUG", PALE)]
            d += [["switch", -mid - 0.15 + 0.06 * k, -0.05 - 0.085 * j, 0.026] for k in range(6) for j in range(2)]
            d += [R(-mid + 0.02, -0.215, 0.13, 0.040, (186, 34, 26)), T(-mid + 0.02, -0.215, 0.023, "DANGER", PALE), R(-mid + 0.02, -0.262, 0.13, 0.050, (214, 212, 198)), edgebolts(0.022, 0.125, 0.007)] + control_panel(mid, 0.0)
            spec = camo(d, density=2.2)
        else:
            spec = camo([["panel", -mid, 0, 0.42, 0.62], ["panel", 0, 0, 0.42, 0.62], ["panel", mid, 0, 0.42, 0.62], ["vents", mid, 0.02, 0.34, 0.46, 9],
                         T(-mid, 0.20, 0.038, "MISSILE SIMULATOR", PALE), T(0, 0.20, 0.038, "POWER DISTR", PALE), T(0, 0.05, 0.085, "LS 4", PALE), edgebolts(0.022, 0.125, 0.007)], density=1.3)
        slab(node, s * x0, s * x1, y0, y1, z0, z1, CARCDP, faces={out: spec, "+y": camo([["seams", 1, 3], edgebolts(0.03, 0.18)], density=0.8),
                                                                "+z": camo([edgebolts(0.03, 0.16)]), "-z": camo([edgebolts(0.03, 0.16), ["vents", 0.1 * s, 0.14, 0.5, 0.30, 6]])})
        slab(node, s * (x0 - 0.02), s * (x1 + 0.025), y1 - 0.008, y1 + 0.022, z0 - 0.02, z1 + 0.02, CARCDP, faces={"+y": camo([["seams", 1, 3], edgebolts(0.03, 0.18)], density=0.8)})
        for z in (-3.56, -4.04):
            box(node, (s * (x1 + 0.016), 1.62, z), (0.030, 0.11, 0.055), METALP)
        for z in (-3.20, -4.40):                       # lifting lugs
            tube(node, [(s * 1.16, y1 + 0.015, z - 0.04), (s * 1.16, y1 + 0.070, z), (s * 1.16, y1 + 0.015, z + 0.04)], 0.011, METALP)
        # cable glands on the after face and their runs to the turntable
        asm("leads_" + ("p" if s > 0 else "s"))
        for row in range(2):
            for k in range(5):
                y, x = 1.44 + 0.125 * k, s * (0.50 + 0.30 * row)
                rod(node, (x, y, z0 + 0.005), (x, y, z0 - 0.055), 0.028, METALP, n=8)
                rod(node, (x, y, z0 - 0.050), (x, y, z0 - 0.095), 0.024, paint((44, 150, 128) if (k + row) % 3 else (214, 186, 60), "paint"), n=8)
                end = v3((s * (0.14 + 0.07 * k + 0.02 * row), 1.635 + 0.045 * row, BED_FRONT - 0.13))
                tube(node, hang([(x, y, z0 - 0.085), (x, y - 0.015, z0 - 0.22), (x * 0.82, 1.50 + 0.035 * k, z0 - 0.42), (end[0] * 1.3, 1.60 + 0.02 * k, z0 - 0.68), end], 2), 0.019, CABLE)

        # lockers under the cabinets
        asm("locker_" + ("p" if s > 0 else "s"))
        if s > 0:
            spec = camo([["panel", -0.36, 0, 0.66, 0.42], ["panel", 0.36, 0, 0.66, 0.42], T(-0.36, 0.14, 0.055, "TOOLS", INK), corners(0.03, 0.009)])
        else:
            spec = camo([["panel", -0.36, 0, 0.66, 0.46], ["panel", 0.36, 0, 0.66, 0.46], T(0.36, 0.14, 0.060, "CABLES", INK), T(-0.36, 0.14, 0.060, "GROUND KIT", INK), corners(0.03, 0.009)])
        slab(node, s * 0.62, s * 1.18, 0.62, 1.20, -4.50, -3.06, CARCDP, faces={out: spec, "+z": CAMOP, "-z": CAMOP, "-y": HID})
        for z in (-3.42, -4.14):
            box(node, (s * 1.188, 0.96, z), (0.024, 0.050, 0.14), METALP)
        box(node, (s * 1.186, 0.70, -3.12), (0.020, 0.060, 0.090), AMBERP)

    asm("steps")                                        # crew step and hand rails, port side
    for y in (0.46, 0.60):
        tube(node, [(1.24, y, -4.98), (1.24, y, -3.08)], 0.016, CARCP)
    for z in (-3.10, -3.75, -4.40):
        tube(node, [(1.175, 0.75, z), (1.24, 0.60, z), (1.24, 0.455, z)], 0.016, CARCP)
    tube(node, [(1.24, 0.62, -4.96), (1.24, 0.455, -4.96)], 0.016, CARCP)
    slab(node, 0.96, 1.245, 0.610, 0.640, -5.00, -4.54, CARCDP, faces={"+y": paint(FRAME, "tread", unique=True, tint=1.45)})
    slab(node, 0.985, 1.06, 0.63, 1.24, -4.995, -4.94, CARCDP)


def chassis():
    node = "CHASSIS"
    asm("beams")
    for s in (1, -1):
        web = paint(FRAME, "carc", tint=0.95, density=0.45)
        slab(node, s * 0.38, s * 0.52, 1.06, 1.46, -8.92, -2.90, web)
        slab(node, s * 0.33, s * 0.57, 1.045, 1.065, -8.92, -2.95, web)
    for z in (-3.6, -4.9, -5.55, -8.62):
        slab(node, -0.383, 0.383, 1.12, 1.38, z - 0.05, z + 0.05, FRAMEP)
    # the mid deck the cabinets stand on
    slab(node, -1.21, 1.21, 1.235, 1.285, -5.46, -3.00, CARCDP, faces={"+y": paint(FRAME, "tread", unique=True, tint=1.45, density=0.6), "-y": HID})
    for z in (-3.30, -4.30, -5.20):
        for s in (1, -1):
            slab(node, s * 0.50, s * 1.16, 1.14, 1.24, z - 0.035, z + 0.035, FRAMEP)

    asm("hydraulics")                                   # reservoir, pump and winch ahead of the bed
    rod(node, (0.92, 1.45, -5.08), (-0.92, 1.45, -5.08), 0.135, CAMOP, n=18, cap0=carc([["ring", 0, 0, 0.09, 0.008, [40, 44, 34]]]), cap1=carc([["ring", 0, 0, 0.09, 0.008, [40, 44, 34]]]))
    for x in (0.60, -0.60):
        slab(node, x - 0.03, x + 0.03, 1.28, 1.40, -5.20, -4.96, METALP)
        rod(node, (x - 0.02, 1.45, -5.08), (x + 0.02, 1.45, -5.08), 0.141, METALP, n=18, caps=False)
    box(node, (0.0, 1.42, -4.80), (0.30, 0.26, 0.24), CARCDP)
    rod(node, (0.12, 1.545, -4.80), (0.12, 1.60, -4.80), 0.045, METALP, n=10)

    asm("bed")
    z0, z1 = BED_REAR, BED_FRONT
    slab(node, -HW, HW, 1.47, BED, z0, z1, CARCP, faces={
        "+y": paint(FRAME, "tread", unique=True, tint=1.5, density=0.85), "+x": camo([["seams", 4, 1], edgebolts(0.022, 0.14, 0.007)]),
        "-x": camo([["seams", 4, 1], edgebolts(0.022, 0.14, 0.007)]), "+z": CAMOP, "-z": CAMOP, "-y": HID})
    for s in (1, -1):
        for z in (-5.75, -6.50, -7.25):
            slab(node, s * 1.10, s * 1.236, 1.58, 1.615, z - 0.11, z + 0.11, CARCDP)
    # the low tail deck behind it, the drum across it
    slab(node, -1.02, 1.02, 1.355, 1.395, -8.96, BED_REAR, CARCDP, faces={"+y": paint(FRAME, "tread", unique=True, tint=1.45, density=0.8), "-y": HID})
    rod(node, (0.80, 1.50, -8.66), (-0.80, 1.50, -8.66), 0.098, CAMOP, n=18, cap0=carc([corners(0.05, 0.008)]), cap1=carc([corners(0.05, 0.008)]))
    for x in (0.55, -0.55):
        slab(node, x - 0.03, x + 0.03, 1.39, 1.46, -8.75, -8.57, METALP)

    # the leads go under cover to the turntable's slip rings
    slab(node, -0.56, 0.56, 1.595, 1.735, -5.98, -5.56, CARCDP, faces={"+y": camo([corners(0.04, 0.008), ["panel", 0, 0, 0.9, 0.28]]), "+z": CAMOP})

    asm("turntable")
    ring = paint((86, 88, 80), "metal", [["bands", 0.035]], unique=True)
    rod(node, (0, BED - 0.005, YAW[2]), (0, 1.665, YAW[2]), 0.90, CARCP, n=40, cap1=paint(CARC, "carc", unique=True, density=0.5), cap0=HID)
    rod(node, (0, 1.66, YAW[2]), (0, 1.755, YAW[2]), 0.80, ring, n=40, cap1=DARKP, cap0=DARKP)
    for k in range(20):
        t = 2 * math.pi * k / 20
        at = v3((0.855 * math.cos(t), 1.663, YAW[2] + 0.855 * math.sin(t)))
        cyl(node, at, at + v3((0, 0.016, 0)), 0.018, STEELP, n=6)

    asm("bogie")
    for z in AXLES:
        rod(node, (0.96, 0.62, z), (-0.96, 0.62, z), 0.075, FRAMEP, n=12)
        rod(node, (0.16, 0.62, z), (-0.16, 0.62, z), 0.11, FRAMEP, n=12)
        for s in (1, -1):
            rod(node, (s * 0.64, 0.62, z), (s * 0.955, 0.62, z), 0.195, METALP, n=20)
            rod(node, (s * 0.34, 0.80, z + 0.17), (s * 0.34, 0.80, z + 0.32), 0.075, FRAMEP, n=12)
            tube(node, [(s * 0.34, 0.80, z + 0.16), (s * 0.34, 0.70, z + 0.02)], 0.018, STEELP)
    for s in (1, -1):
        for k in range(6):                              # leaf pack, rocking on the trunnion between the axles
            half = 0.74 - 0.085 * k
            slab(node, s * 0.475, s * 0.565, 0.735 + 0.021 * k, 0.754 + 0.021 * k, -7.22 - half, -7.22 + half, paint((62, 60, 52), "metal"))
        slab(node, s * 0.455, s * 0.585, 0.715, 0.885, -7.30, -7.14, METALP)
        across(node, [(-7.46, 1.06), (-6.98, 1.06), (-7.12, 0.84), (-7.32, 0.84)], min(s * 0.47, s * 0.57), max(s * 0.47, s * 0.57), FRAMEP)
        for z, way in ((AXLES[0], 1), (AXLES[1], -1)):
            slab(node, s * 0.465, s * 0.575, 0.685, 0.742, z - 0.10, z + 0.10, METALP)
            tube(node, [(s * 0.43, 0.60, z), (s * 0.45, 1.05, -7.22 + way * 0.14)], 0.026, FRAMEP)
    for x, z in ((0.0, -5.55), (0.0, -8.62)):           # air tanks, strapped up under the cross members
        rod(node, (x, 0.98, z - 0.30), (x, 0.98, z + 0.30), 0.115, CARCDP, n=16)
        for dz in (-0.03, 0.03):
            slab(node, x - 0.02, x + 0.02, 1.06, 1.125, z + dz - 0.02, z + dz + 0.02, METALP)

    asm("fenders")
    for s in (1, -1):
        a, b = s * 0.68, s * 1.45
        lo, hi = min(a, b), max(a, b)
        top = paint(FRAME, "tread", unique=True, tint=1.35, density=0.8)
        across(node, [(-5.70, 1.425), (-5.70, 1.395), (-8.42, 1.395), (-8.42, 1.425)], lo, hi, CARCDP, faces={3: top, 1: HID})
        across(node, [(-5.70, 1.395), (-5.70, 1.425), (-5.345, 1.115), (-5.365, 1.095)], lo, hi, CARCDP, faces={1: CAMOP, 3: HID})
        across(node, [(-8.42, 1.425), (-8.42, 1.395), (-8.655, 1.115), (-8.675, 1.135)], lo, hi, CARCDP, faces={3: CAMOP, 1: HID})
        slab(node, s * 1.435, s * 1.452, 1.335, 1.425, -8.42, -5.70, CAMOP)
        for z in (-5.95, -7.22, -8.25):
            slab(node, s * 0.50, s * 1.40, 1.36, 1.40, z - 0.03, z + 0.03, FRAMEP)
        slab(node, s * 0.76, s * 1.40, 0.42, 1.13, -8.672, -8.650, paint((24, 24, 22), "rubber", [["edgebolts", 0.03, 0.16, 0.009], T(0, -0.16, 0.075, "M860A1", (120, 120, 108))], unique=True))


def tail():
    node = "TAIL"
    asm("light_bar")
    z = -8.96
    slab(node, -1.10, 1.10, 0.98, 1.22, z - 0.07, z, CARCDP, faces={"-z": camo([
        T(-0.36, 0.045, 0.070, "1-43ADA", PALE), T(0.38, 0.045, 0.070, "A 14", PALE), ["stripes", 0, -0.065, 0.92, 0.065, (222, 170, 44), (28, 28, 26)]], density=1.6)})
    for s in (1, -1):
        slab(node, s * 0.72, s * 1.10, 1.21, 1.40, z - 0.070, z - 0.012, CARCDP)
        for x, colour, r in ((1.028, (168, 26, 20), 0.052), (0.900, (228, 132, 30), 0.052), (0.782, (214, 220, 208), 0.044)):
            rod(node, (s * x, 1.305, z - 0.06), (s * x, 1.305, z - 0.085), r + 0.009, METALP, n=14, cap1=DARKP)
            rod(node, (s * x, 1.305, z - 0.08), (s * x, 1.305, z - 0.098), r, paint(colour, "glass", noedge=True), n=14)
        slab(node, s * 0.40, s * 0.50, 1.06, 1.42, z - 0.012, z + 0.06, FRAMEP)
        # towing eyes and their shackles
        tube(node, [(s * 0.62, 1.04, z - 0.065), (s * 0.62, 1.05, z - 0.16), (s * 0.62, 1.12, z - 0.16), (s * 0.62, 1.13, z - 0.065)], 0.022, STEELP)
    slab(node, -0.37, 0.37, 1.21, 1.39, z - 0.034, z - 0.012, CARCDP)
    box(node, (0.0, 1.315, z - 0.040), (0.34, 0.12, 0.020), METALP, faces={"-z": paint((188, 188, 176), "paint", [T(0, 0.018, 0.048, "US ARMY", INK), T(0, -0.032, 0.040, "650188", INK)], unique=True, density=2.0)})
    for x in (-0.26, 0.26):
        box(node, (x, 1.315, z - 0.045), (0.066, 0.066, 0.070), METALP)


def legs_roots():
    """The brackets the outriggers are pinned in, fixed to the trailer."""
    node = "CHASSIS"
    asm("outrigger_roots")
    for leg, (x, z, _) in LEGS.items():
        m = out_of(leg)
        at = lambda a, y, o: v3((x, y, z)) + m @ v3((a, 0, o))
        for a in (-0.105, 0.105):
            prism(node, [at(a, 0.93, -0.34), at(a, 0.93, -0.10), at(a, 1.04, -0.09), at(a, 1.40, 0.09), at(a, 1.52, 0.05), at(a, 1.52, -0.34)], m @ v3((0.028 if a > 0 else -0.028, 0, 0)), CARCP)
        box(node, at(0, 1.225, -0.33), (0.24, 0.60, 0.05), CARCDP, r=m)
        for o, y in (TOP, LOW):
            rod(node, at(-0.155, y, o), at(0.155, y, o), 0.046, STEELP, n=12)
    for s in (1, -1):                                   # carried on cross boxes from the frame
        slab(node, s * 0.50, s * 1.06, 0.99, 1.36, -8.90, -8.76, FRAMEP)


# ------------------------------------------------------------------ outriggers

def outriggers():
    for leg, (x, z, _) in LEGS.items():
        m = out_of(leg)
        at = lambda a, y, o: v3((x, y, z)) + m @ v3((a, 0, o))
        name = "OUT_%s_" % leg
        along = math.radians(SLOPE)
        # columns athwart, out of the arm's top, along it
        tilt = m @ np.array([[1, 0, 0], [0, math.cos(along), -math.sin(along)], [0, math.sin(along), math.cos(along)]])
        asm("arm_" + leg)
        mid = at(0, (TOP[1] + TIP[1]) / 2, TIP[0] / 2)
        box(name + "ARM", mid, (0.150, 0.140, ARM - 0.06), CARCP, r=tilt, faces={"+x": camo(), "-x": camo(), "+y": camo()})
        for o, y in (TOP, TIP):
            rod(name + "ARM", at(-0.105, y, o), at(0.105, y, o), 0.078, CARCDP, n=14)
        grip = [mid + tilt @ v3((0, 0.068, 0.10)), mid + tilt @ v3((0, 0.12, 0.14)), mid + tilt @ v3((0, 0.12, 0.34)), mid + tilt @ v3((0, 0.068, 0.38))]
        tube(name + "ARM", grip, 0.011, METALP)
        asm("link_" + leg)
        low = at(0, (LOW[1] + TIP[1] - TOP[1] + LOW[1]) / 2, (2 * LOW[0] + TIP[0]) / 2)
        for a in (-0.105, 0.105):
            box(name + "LINK", low + m @ v3((a, 0, 0)), (0.024, 0.070, ARM - 0.03), CARCDP, r=tilt)
        box(name + "LINK", low + tilt @ v3((0, 0.020, -0.34)), (0.190, 0.012, ARM - 0.85), CARCDP, r=tilt,
            faces={"+y": paint(FRAME, "tread", unique=True, tint=1.5), "-y": paint(CARCD, "carc")})
        for o in (0.0, TIP[0]):
            y = LOW[1] + (TIP[1] - TOP[1]) * (o / TIP[0])
            wide = 0.105 if o == 0 else 0.117
            rod(name + "LINK", at(-wide, y, LOW[0] + o), at(wide, y, LOW[0] + o), 0.050, CARCDP, n=12)
        asm("post_" + leg)
        o = TIP[0] + POST
        drop = TOP[1] - LOW[1]
        rod(name + "POST", at(0, TIP[1] + 0.09, o), at(0, 0.57, o), 0.064, CARCP, n=14)
        rod(name + "POST", at(0, 0.64, o), at(0, 0.555, o), 0.078, CARCDP, n=14)
        for a in (-0.118, 0.118):
            box(name + "POST", at(a, TIP[1], TIP[0] + POST / 2), (0.028, 0.15, POST + 0.13), CARCDP, r=m)
        box(name + "POST", at(0, TIP[1], o), (0.262, 0.10, 0.080), CARCDP, r=m)
        rod(name + "POST", at(0, TIP[1] - drop + 0.055, o), at(0, TIP[1] - drop - 0.055, o), 0.076, CARCDP, n=14)
        rod(name + "POST", at(-0.135, TIP[1] - drop, TIP[0] + LOW[0]), at(0.135, TIP[1] - drop, TIP[0] + LOW[0]), 0.036, STEELP, n=12)
        asm("foot_" + leg)
        rod(name + "FOOT", at(0, 0.97, o), at(0, 0.075, o), 0.046, CHROME, n=12)
        asm("pad_" + leg)
        rod(name + "PAD", at(0, 0.11, o), at(0, 0.030, o), 0.070, METALP, n=12)
        rod(name + "PAD", at(0, 0.034, o), at(0, 0.0, o), 0.270, CARCDP, n=24, cap0=paint(CARCD, "carc", [["radial", 0, 0, 0.25, 12], ["ring", 0, 0, 0.235, 0.010, [44, 50, 36]]], unique=True, density=0.8))


# ------------------------------------------------------------------ wheels

def dual(node, centre, out):
    """A pair of 11.00R20 highway tyres on one hub, the outer one toward +x * out."""
    wall = paint(RUBBER, "rubber")
    tread = paint((25, 25, 24), "rubber", [["teeth", 0.052]])
    for off in (-0.165, 0.165):
        c = v3(centre) + v3((off * out, 0, 0))
        lathe(node, c, [(-0.112, 0.285), (-0.136, 0.330), (-0.142, 0.430), (-0.134, 0.530), (-0.118, 0.588), (-0.104, 0.604)], wall, out=out, n=28)
        lathe(node, c, [(0.104, 0.604), (0.118, 0.588), (0.134, 0.530), (0.142, 0.430), (0.136, 0.330), (0.112, 0.285)], wall, out=out, n=28)
        groove = [(-0.104, 0.604), (-0.100, 0.618), (-0.064, 0.620), (-0.060, 0.606), (-0.050, 0.606), (-0.046, 0.620), (-0.006, 0.620), (-0.004, 0.606), (0.004, 0.606),
                  (0.006, 0.620), (0.046, 0.620), (0.050, 0.606), (0.060, 0.606), (0.064, 0.620), (0.100, 0.618), (0.104, 0.604)]
        lathe(node, c, groove, tread, out=out, n=28)
    rim = paint(CARC, "carc")
    c = v3(centre)
    lathe(node, c, [(0.270, 0.284), (0.282, 0.300), (0.302, 0.294), (0.302, 0.262), (0.240, 0.245), (0.120, 0.220), (0.105, 0.150), (0.105, 0.0)], rim, out=out, n=28)
    lathe(node, c, [(-0.10, 0.0), (-0.10, 0.22), (-0.24, 0.245), (-0.302, 0.262), (-0.302, 0.294), (-0.282, 0.300), (-0.270, 0.284)], paint(FRAME, "carc"), out=out, n=28)
    rod(node, c - v3((0.104 * out, 0, 0)), c + v3((0.108 * out, 0, 0)), 0.175, paint(FRAME, "carc"), n=16, caps=False)       # the hub the two share
    rod(node, c + v3((0.10 * out, 0, 0)), c + v3((0.235 * out, 0, 0)), 0.105, rim, n=18, cap1=paint(CARC, "carc", [["bolts", [[0.078 * math.cos(math.pi * k / 4), 0.078 * math.sin(math.pi * k / 4)] for k in range(8)], 0.010]]))
    rod(node, c + v3((0.23 * out, 0, 0)), c + v3((0.275 * out, 0, 0)), 0.056, METALP, n=14)
    for k in range(10):
        t = 2 * math.pi * k / 10
        at = c + v3((0, math.cos(t) * 0.155, math.sin(t) * 0.155))
        cyl(node, at + v3((0.095 * out, 0, 0)), at + v3((0.150 * out, 0, 0)), 0.017, STEELP, n=6)


def wheels():
    for out, side in ((1, "R"), (-1, "L")):             # the rig's "L" wheels stand at -x
        tpl = "TPL_" + side
        asm("wheel_" + side)
        dual(tpl, (0, 0, 0), out)
        polys = K.NODES.pop(tpl)
        for name, at in WHEELS.items():
            if name.endswith(side):
                K.NODES[name] = [dict(p, p=[q + v3(at) for q in p["p"]]) for p in polys]


# ------------------------------------------------------------------ turntable

def platform():
    node = "PLATFORM"
    asm("base_plate")
    plan = [(-0.98, -7.62), (0.98, -7.62), (0.98, -7.30), (0.98, -6.40), (0.70, -5.98), (-0.70, -5.98), (-0.98, -6.40), (-0.98, -7.30)]
    prism(node, [(x, YAW[1], z) for x, z in plan], (0, 0.115, 0), CARCP, faces={"b": paint(FRAME, "tread", unique=True, tint=1.45, density=0.85), "a": HID,
                                                                             **{k: CAMOP for k in range(8)}})
    for s in (1, -1):
        asm("cheek_" + ("p" if s > 0 else "s"))
        # two ears reach back to the hinge, the gap between them free for the umbilicals as the tails come down
        slab(node, s * 0.64, s * 0.94, YAW[1] + 0.002, YAW[1] + 0.113, -7.97, -7.60, CARCP, faces={"+y": paint(FRAME, "tread", tint=1.45)})
        across(node, [(-7.97, 1.868), (-7.10, 1.868), (-7.35, 2.02), (-7.80, 2.265), (-7.97, 2.265)], min(s * 0.70, s * 0.76), max(s * 0.70, s * 0.76), CARCDP, faces={"b" if s > 0 else "a": CAMOP})
        rod(node, (s * 0.40, HINGE[1], HINGE[2]), (s * 0.83, HINGE[1], HINGE[2]), 0.052, STEELP, n=14)
        rod(node, (s * 0.76, HINGE[1], HINGE[2]), (s * 0.80, HINGE[1], HINGE[2]), 0.080, CARCDP, n=14, cap1=carc([corners(0.03, 0.008)]))
        asm("ram_foot_" + ("p" if s > 0 else "s"))
        y, z = RAM_FOOT
        for x in (0.715, 0.885):
            slab(node, s * (x - 0.018), s * (x + 0.018), 1.87, y + 0.075, z - 0.11, z + 0.11, CARCDP)
        rod(node, (s * 0.69, y, z), (s * 0.91, y, z), 0.034, STEELP, n=10)
        asm("boxes_" + ("p" if s > 0 else "s"))
        out = "+x" if s > 0 else "-x"
        box(node, (s * 0.835, 1.98, -7.10), (0.29, 0.214, 0.42), CARCDP, faces={out: camo([["panel", 0, 0, 0.34, 0.16], corners(0.02, 0.006)]), "+y": CAMOP})
    asm("junction")                                     # the box the missile umbilicals leave from
    box(node, (0, 1.965, -7.43), (0.96, 0.19, 0.36), CARCDP, faces={"-z": camo([edgebolts(0.02, 0.10, 0.007)]), "+y": CAMOP})
    for x in (-0.36, -0.22, 0.22, 0.36):
        rod(node, (x, 1.965, -7.60), (x, 1.965, -7.65), 0.034, METALP, n=10)
    asm("drive")
    rod(node, (0.0, 1.87, -6.30), (0.0, 2.02, -6.30), 0.115, METALP, n=16)
    box(node, (0.0, 1.965, -6.62), (0.36, 0.19, 0.34), CARCDP, faces={"+y": CAMOP})
    for s in (1, -1):
        tube(node, [(s * 0.10, 1.94, -6.45), (s * 0.34, 1.91, -6.45), (s * 0.60, 1.92, -6.60), (s * 0.70, 1.95, RAM_FOOT[1])], 0.016, CABLE)
    asm("mast_foot")
    x, y, z = MAST
    slab(node, 0.90, 1.08, 1.79, 1.868, z - 0.09, z + 0.09, CARCDP)
    slab(node, 1.07, 1.105, 1.78, y + 0.07, z - 0.10, z + 0.10, CARCDP)
    slab(node, 1.275, 1.305, 2.03, y + 0.07, z - 0.08, z + 0.08, CARCDP)
    slab(node, 1.09, 1.30, 2.01, 2.04, z - 0.075, z + 0.075, CARCDP)
    rod(node, (1.06, y, z), (1.32, y, z), 0.026, STEELP, n=10)


def rams():
    foot_, head = ram_rest()
    along = norm(head - foot_)
    for s, side in ((1, "L"), (-1, "R")):
        f = foot_ * v3((s, 1, 1))
        at = lambda d: f + along * d
        full = float(np.linalg.norm(head - foot_))
        asm("ram_" + side)
        rod("RAM_" + side, at(0.02), at(1.10), 0.066, CARCP, n=16, cap1=DARKP)
        rod("RAM_" + side, at(1.06), at(1.115), 0.076, CARCDP, n=16, cap1=DARKP)
        rod("RAM_" + side, f - v3((0.062, 0, 0)), f + v3((0.062, 0, 0)), 0.074, CARCDP, n=14)
        box("RAM_" + side, at(0.30) + v3((s * 0.070, 0, 0)), (0.030, 0.060, 0.12), METALP)
        asm("ram_mid_" + side)
        rod("RAM_%s_MID" % side, at(0.12), at(1.165), 0.052, CHROME, n=14, cap1=DARKP)
        asm("ram_rod_" + side)
        rod("RAM_%s_ROD" % side, at(0.26), at(full - 0.03), 0.036, CHROME, n=12)
        rod("RAM_%s_ROD" % side, at(full) - v3((0.045, 0, 0)), at(full) + v3((0.045, 0, 0)), 0.050, METALP, n=12)


def mast():
    """Lying down along the launcher: the store tube above, the telescoping antenna mast under it."""
    x, y, z = MAST
    asm("mast")
    node = "MAST"
    rod(node, (x, y, z - 0.16), (x, y, z + 3.10), 0.058, CAMOP, n=14, cap1=DARKP)
    rod(node, (x, y + 0.205, z - 0.10), (x, y + 0.205, z + 2.95), 0.084, CAMOP, n=16, cap1=carc([corners(0.04, 0.007)]))
    for a in (0.28, 1.45, 2.60):
        slab(node, x - 0.045, x + 0.045, y - 0.072, y + 0.30, z + a - 0.035, z + a + 0.035, METALP)
    rod(node, (x - 0.074, y, z), (x + 0.074, y, z), 0.075, CARCDP, n=14)
    for k, r in ((0, 0.045), (1, 0.033)):
        asm("mast_%d" % (k + 2))
        node = "MAST_%d" % (k + 2)
        top = z + 3.14 + 0.05 * k
        rod(node, (x, y, top - SECTIONS[k] - 0.45), (x, y, top), r, CARCP, n=12)
        rod(node, (x, y, top - 0.05), (x, y, top + 0.012), r + 0.012, METALP, n=12)
    node = "MAST_3"
    top = z + 3.20
    rod(node, (x, y, top), (x, y, top + 0.18), 0.040, BLACKP, n=10)            # the aerial's base, a whip on it and two short arms
    tube(node, [(x, y, top + 0.16), (x, y, top + 0.19)], 0.016, BLACKP)
    for s in (1, -1):
        tube(node, [(x, y, top + 0.06), (x + s * 0.11, y, top + 0.11)], 0.010, BLACKP)


# ------------------------------------------------------------------ launcher

def cradle():
    node = "CRADLE"
    asm("beams")
    for s in (1, -1):
        a, b = up_(s * 0.57, -0.11, -0.10), up_(s * 0.67, 0.04, 4.15)
        slab(node, a[0], b[0], a[1], b[1], a[2], b[2], CARCP, faces={"+x": CAMOP, "-x": CAMOP, "-y": HID})
        rod(node, up_(s * 0.545, 0, 0), up_(s * 0.695, 0, 0), 0.095, CARCDP, n=16)
        slab(node, s * 1.00, s * 1.05, HINGE[1] - 0.02, HINGE[1] + 0.085, HINGE[2] + 0.30, HINGE[2] + 4.15, CARCP, faces={"+x" if s > 0 else "-x": CAMOP})
        for x in (0.735, 0.865):                        # lugs the rams push on
            p, q = RAM_HEAD
            across(node, [(HINGE[2] + q - 0.13, HINGE[1] + 0.045), (HINGE[2] + q + 0.13, HINGE[1] + 0.045), (HINGE[2] + q + 0.05, HINGE[1] + p - 0.055), (HINGE[2] + q - 0.05, HINGE[1] + p - 0.055)],
                   min(s * (x - 0.014), s * (x + 0.014)), max(s * (x - 0.014), s * (x + 0.014)), CARCDP)
        rod(node, up_(s * 0.715, *RAM_HEAD), up_(s * 0.885, *RAM_HEAD), 0.026, STEELP, n=10)
        slab(node, s * 0.66, s * 1.01, HINGE[1] + 0.035, HINGE[1] + 0.085, HINGE[2] + 2.40, HINGE[2] + 2.80, CARCDP)
        # the horns at the front that catch the canisters
        across(node, [(HINGE[2] + 4.14, HINGE[1] - 0.06), (HINGE[2] + 4.42, HINGE[1] - 0.06), (HINGE[2] + 4.55, HINGE[1] + 0.055), (HINGE[2] + 4.14, HINGE[1] + 0.055)], min(s * 0.585, s * 0.655), max(s * 0.585, s * 0.655), CARCDP)
    for k, a in enumerate((0.36, 0.95, 1.70, 2.45, 3.25, 4.05)):
        wide = 0.58 if k in (2, 3) else 1.01
        slab(node, -wide, wide, HINGE[1] - 0.055, HINGE[1] + 0.035, HINGE[2] + a - 0.045, HINGE[2] + a + 0.045, CARCDP)
    for a in (0.62, 3.80):                              # cross rails the canisters rest on
        slab(node, -1.05, 1.05, HINGE[1] + 0.030, HINGE[1] + 0.088, HINGE[2] + a - 0.06, HINGE[2] + a + 0.06, CARCP, faces={"-y": paint(CARCD, "carc")})
    for a0, a1 in ((0.42, 0.90), (1.00, 1.65), (1.76, 2.40), (2.50, 3.20), (3.30, 4.00)):
        slab(node, -0.57, 0.57, HINGE[1] + 0.005, HINGE[1] + 0.018, HINGE[2] + a0, HINGE[2] + a1, CARCDP, faces={"-y": paint(CARCD, "carc", [["mesh", 0, 0, 1.1, 0.6, 0.045]], density=0.8)})
    asm("umbilicals")
    for i, (x, above) in TUBES.items():
        s = 1 if x > 0 else -1
        a = up_(x - s * 0.22, above - 0.31, TAIL - 0.050)
        b = up_(s * (0.24 if i < 2 else 0.12), -0.02, -0.16)
        if i < 2:
            path = [a, a + v3((0, -0.02, -0.05)), a + v3((0, -0.13, -0.055)), (a + b) / 2 + v3((s * 0.06, -0.12, -0.06)), b + v3((0, -0.09, -0.10)), b]
        else:                                           # from the upper canisters down the gap between the lower two
            path = [a, a + v3((0, -0.02, -0.055)), a + v3((-s * 0.09, -0.16, -0.07)), up_(s * 0.10, above - 0.72, TAIL - 0.10), up_(s * 0.045, above - 1.08, TAIL - 0.095), up_(s * 0.05, 0.06, TAIL - 0.06), up_(s * 0.10, -0.09, -0.42), b]
        tube(node, hang(path), 0.028, CABLE, n=7)
        curve = hang(path)
        for k in (4, 10):                               # coloured tapes
            d = norm(curve[k + 1] - curve[k])
            m = (curve[k] + curve[k + 1]) / 2
            rod(node, m - d * 0.026, m + d * 0.026, 0.0325, paint((46, 138, 190) if k == 4 else (44, 160, 110), "paint"), n=8, caps=False)
    box(node, up_(0, -0.015, -0.13), (0.84, 0.11, 0.13), CARCDP)


def canister(i):
    """One sealed launch tube; the side away from its neighbour carries the lattice end frames."""
    x, above = TUBES[i]
    s = 1 if x > 0 else -1
    node = "CANISTERS"
    asm("canister_%d" % i)
    c = lambda dx, dy, a: up_(x + dx, above + dy, a)
    outer, inner = ("+x", "-x") if s > 0 else ("-x", "+x")
    length = MUZZLE - TAIL
    middle = (MUZZLE + TAIL) / 2
    # seen from its own side the nose is on the left to port (u runs aft), on the right to starboard
    u = lambda a: (middle - a) * s
    side = [["bolts", [[u(a), v] for a in (0.50, 4.54) for v in (-0.36, -0.24, -0.12, 0.0, 0.12, 0.24, 0.36)], 0.008],
            R(u(4.36), 0, 0.045, 0.88, YELLOW), T(u(3.02), 0.20, 0.060, "FORWARD", PALE), ["arrow", u(3.02), 0.08, 0.24 if s < 0 else -0.24, 0.085, PALE],
            T(u(2.46), 0.26, 0.044, "CENTER", PALE), T(u(2.46), 0.20, 0.044, "OF BALANCE", PALE), R(u(2.46), 0.06, 0.018, 0.16, PALE), R(u(2.46), -0.025, 0.070, 0.020, PALE),
            R(u(0.86), 0.18, 0.17, 0.20, (196, 194, 176)), R(u(0.86), 0.20, 0.13, 0.012, INK), R(u(0.86), 0.165, 0.13, 0.012, INK), R(u(0.86), 0.13, 0.13, 0.012, INK),
            R(u(1.34), 0.20, 0.13, 0.13, (34, 36, 30)), T(u(1.90), -0.16, 0.040, "GUIDED MISSILE", PALE), T(u(1.90), -0.21, 0.040, "INTCP-AERIAL", PALE), T(u(1.90), -0.26, 0.040, "MIM-104C", PALE),
            T(u(3.58), -0.22, 0.080, "C %d" % (i + 1), PALE)]
    top = i >= 2
    body = camo(side, density=1.15)
    hidden = dict(unique=True, density=0.22)
    quad(node, c(s * BODY, -BODY, TAIL), c(s * BODY, -BODY, MUZZLE), c(s * BODY, BODY, MUZZLE), c(s * BODY, BODY, TAIL), body, away=c(0, 0, middle))
    quad(node, c(-s * BODY, -BODY, TAIL), c(-s * BODY, -BODY, MUZZLE), c(-s * BODY, BODY, MUZZLE), c(-s * BODY, BODY, TAIL), paint(CARC, "camo", **hidden), away=c(0, 0, middle))
    quad(node, c(-BODY, BODY, TAIL), c(BODY, BODY, TAIL), c(BODY, BODY, MUZZLE), c(-BODY, BODY, MUZZLE), camo([["seams", 1, 4]]) if top else paint(CARC, "camo", **hidden), away=c(0, 0, middle))
    quad(node, c(-BODY, -BODY, TAIL), c(BODY, -BODY, TAIL), c(BODY, -BODY, MUZZLE), c(-BODY, -BODY, MUZZLE), paint(CARC, "camo", **hidden), away=c(0, 0, middle))
    # ring ribs: pressed flanges standing 35 mm off the skin, the heavy ones carrying the lifting eyes
    for a, wide in ((0.50, 0.055), (1.06, 0.026), (1.62, 0.026), (2.18, 0.026), (2.74, 0.026), (3.30, 0.026), (3.86, 0.026), (4.54, 0.055)):
        e = 0.036 if wide < 0.05 else 0.044
        spec = paint(CARCD, "carc")
        slab(node, *sorted((x + s * BODY, x + s * (BODY + e))), HINGE[1] + above - BODY - e, HINGE[1] + above + BODY + e, HINGE[2] + a - wide / 2, HINGE[2] + a + wide / 2, spec, faces={outer: CARCP}, skip=(inner,))
        slab(node, x - BODY, x + BODY, HINGE[1] + above + BODY, HINGE[1] + above + BODY + e, HINGE[2] + a - wide / 2, HINGE[2] + a + wide / 2, spec, faces={"+y": CARCP}, skip=("-y", outer))
        if top and wide > 0.05:
            for dx in (-0.30, 0.30):
                tube(node, [c(dx - 0.035, BODY + e - 0.005, a), c(dx, BODY + e + 0.055, a), c(dx + 0.035, BODY + e - 0.005, a)], 0.011, METALP)
    # lattice end frames and their skids, outboard
    xo = x + s * (BODY + 0.048)
    for a0, a1 in ((TAIL + 0.05, 0.40), (4.64, MUZZLE - 0.04)):
        for dy in (-0.42, 0.40):
            slab(node, xo - 0.030, xo + 0.030, HINGE[1] + above + dy - 0.040, HINGE[1] + above + dy + 0.040, HINGE[2] + a0, HINGE[2] + a1, CARCP)
        for a in (a0 + 0.042, a1 - 0.042):
            slab(node, xo - 0.026, xo + 0.026, HINGE[1] + above - 0.39, HINGE[1] + above + 0.37, HINGE[2] + a - 0.035, HINGE[2] + a + 0.035, CARCP)
        lo, hi = v3((xo, HINGE[1] + above - 0.37, HINGE[2] + a0 + 0.06)), v3((xo, HINGE[1] + above + 0.35, HINGE[2] + a1 - 0.06))
        if a0 > 2:
            lo, hi = v3((xo, lo[1], HINGE[2] + a1 - 0.06)), v3((xo, hi[1], HINGE[2] + a0 + 0.06))
        d = norm(hi - lo)
        box(node, (lo + hi) / 2, (0.040, float(np.linalg.norm(hi - lo)), 0.050), CARCDP, r=np.column_stack([(1, 0, 0), d, np.cross((1, 0, 0), d)]))
        slab(node, xo - 0.022, xo + 0.022, HINGE[1] + above - 0.03, HINGE[1] + above + 0.01, HINGE[2] + a0 + 0.05, HINGE[2] + a1 - 0.05, CARCDP)
        for dy in (-0.42, 0.40):
            for a in (a0 + 0.035, a1 - 0.035):
                rod(node, v3((xo + s * 0.024, HINGE[1] + above + dy, HINGE[2] + a)), v3((xo + s * 0.046, HINGE[1] + above + dy, HINGE[2] + a)), 0.034, CARCDP, n=10, cap1=DARKP)
    for a0, a1 in ((TAIL - 0.06, 0.55), (4.50, MUZZLE + 0.14)):      # skids, reaching past the ends
        slab(node, xo - 0.035, xo + 0.035, HINGE[1] + above - 0.487, HINGE[1] + above - 0.440, HINGE[2] + a0, HINGE[2] + a1, CARCDP, faces={outer: CARCP})
        slab(node, x - s * 0.36 - 0.035, x - s * 0.36 + 0.035, HINGE[1] + above - 0.487, HINGE[1] + above - 0.437, HINGE[2] + a0, HINGE[2] + a1, CARCDP)

    asm("canister_tail_%d" % i)
    edge = 0.455
    quad(node, c(-edge, -edge, TAIL - 0.002), c(edge, -edge, TAIL - 0.002), c(edge, edge, TAIL - 0.002), c(-edge, edge, TAIL - 0.002),
         camo([["panel", 0, 0.10, 0.74, 0.58], edgebolts(0.030, 0.075, 0.008), T(0, -0.155, 0.030, "PAC-2 GEM  MIM-104C", PALE), R(-0.05, -0.245, 0.13, 0.05, (196, 194, 176))], density=1.5), away=c(0, 0, middle))
    quad(node, c(-edge, -edge, TAIL - 0.002), c(edge, -edge, TAIL - 0.002), c(BODY, -BODY, TAIL + 0.04), c(-BODY, -BODY, TAIL + 0.04), CARCDP, away=c(0, 0, TAIL))
    quad(node, c(-edge, edge, TAIL - 0.002), c(edge, edge, TAIL - 0.002), c(BODY, BODY, TAIL + 0.04), c(-BODY, BODY, TAIL + 0.04), CARCDP, away=c(0, 0, TAIL))
    for q in (-1, 1):
        quad(node, c(q * edge, -edge, TAIL - 0.002), c(q * edge, edge, TAIL - 0.002), c(q * BODY, BODY, TAIL + 0.04), c(q * BODY, -BODY, TAIL + 0.04), CARCDP, away=c(0, 0, TAIL))
    for dx, r in ((-s * 0.22, 0.042), (s * 0.06, 0.052), (s * 0.21, 0.052)):
        rod(node, c(dx, -0.31, TAIL + 0.002), c(dx, -0.31, TAIL - (0.055 if dx == -s * 0.22 else 0.030)), r, METALP, n=14,
            cap1=DARKP if dx == -s * 0.22 else paint((58, 62, 50), "metal", [["ring", 0, 0, r * 0.62, 0.006, [30, 32, 27]]], density=1.5))

    asm("canister_tube_%d" % i)
    inside = paint((26, 27, 25), "paint", density=0.25)
    w, a0, a1 = 0.405, TAIL + 0.25, MUZZLE + 0.006
    for q in (-1, 1):
        quad(node, c(q * w, -w, a0), c(q * w, w, a0), c(q * w, w, a1), c(q * w, -w, a1), inside, toward=c(0, 0, middle))
        quad(node, c(-w, q * w, a0), c(w, q * w, a0), c(w, q * w, a1), c(-w, q * w, a1), inside, toward=c(0, 0, middle))
    quad(node, c(-w, -w, a0), c(w, -w, a0), c(w, w, a0), c(-w, w, a0), paint((34, 33, 30), "metal", [["ring", 0, 0, 0.22, 0.02, [20, 20, 19]]], unique=True), toward=c(0, 0, middle))
    lip = paint((58, 62, 48), "carc")                   # the mouth's rim
    for q in (-1, 1):
        quad(node, c(q * w, -edge, a1), c(q * edge, -edge, a1), c(q * edge, edge, a1), c(q * w, edge, a1), lip, toward=c(0, 0, 99))
        quad(node, c(-w, q * w, a1), c(w, q * w, a1), c(w, q * edge, a1), c(-w, q * edge, a1), lip, toward=c(0, 0, 99))
        quad(node, c(q * BODY, -BODY, a1 - 0.05), c(q * BODY, BODY, a1 - 0.05), c(q * edge, edge, a1), c(q * edge, -edge, a1), CARCDP, away=c(0, 0, a1 - 0.02))
        quad(node, c(-BODY, q * BODY, a1 - 0.05), c(BODY, q * BODY, a1 - 0.05), c(edge, q * edge, a1), c(-edge, q * edge, a1), CARCDP, away=c(0, 0, a1 - 0.02))

    asm("cover_%d" % i)
    cap = [["panel", 0, 0, 0.70, 0.70], ["ring", 0, 0, 0.20, 0.006, [92, 88, 66]], edgebolts(0.022, 0.085, 0.007), T(0, 0.275, 0.040, "FRONT", INK)]
    slab("COVER_%d" % i, x - 0.428, x + 0.428, HINGE[1] + above - 0.428, HINGE[1] + above + 0.428, HINGE[2] + a1 - 0.014, HINGE[2] + a1 + 0.016, paint(COVER, "paint"),
         faces={"+z": paint(COVER, "paint", cap, unique=True, density=1.2), "-z": paint((60, 58, 46), "paint", density=0.3)})


# ------------------------------------------------------------------ collision

def solids():
    """Convex solids by the node that carries them: name -> corner points at rest."""
    def swept(zy, x0, x1):
        return [(x, y, z) for x in (x0, x1) for z, y in zy]

    def block(x0, x1, y0, y1, z0, z1):
        return swept([(z0, y0), (z1, y0), (z1, y1), (z0, y1)], x0, x1)

    ring = [(math.cos(math.pi * k / 4 + 0.3927), math.sin(math.pi * k / 4 + 0.3927)) for k in range(8)]
    out = {
        "body": {
            "frame": block(-1.22, 1.22, 1.02, 1.60, -8.98, DECK_REAR),
            "gooseneck": swept([(DECK_REAR, 1.50), (0.55, 1.50), (DECK_FRONT, 1.83), (DECK_FRONT, DECK), (DECK_REAR, DECK)], -HW, HW),
            "generator": block(GEN[0], GEN[1], DECK, GEN[3], GEN[4], GEN[5]),
            "cabinet port": block(0.30, 1.235, 1.55, 2.05, -4.57, -3.03),
            "cabinet starboard": block(-1.235, -0.30, 1.55, 2.05, -4.57, -3.03),
            "locker port": block(0.62, 1.20, 0.60, 1.10, -4.52, -3.04),
            "locker starboard": block(-1.20, -0.62, 0.60, 1.10, -4.52, -3.04),
            "fender port": block(0.70, 1.45, 1.33, 1.43, -8.46, -5.66),
            "fender starboard": block(-1.45, -0.70, 1.33, 1.43, -8.46, -5.66),
            "bogie": block(-0.60, 0.60, 0.56, 1.06, -8.12, -6.32),
        },
        "yaw": {
            "turntable": [(0.95 * a, y, YAW[2] + 0.95 * b) for a, b in ring for y in (1.62, 1.88)],
            "platform": block(-0.95, 0.95, 1.76, 2.10, -7.95, -6.20),
        },
        "pitch": {"cradle": block(-1.05, 1.05, HINGE[1] - 0.10, HINGE[1] + 0.09, HINGE[2] + 0.10, HINGE[2] + 4.20)},
    }
    for i, (x, above) in TUBES.items():
        y = HINGE[1] + above
        out["pitch"]["canister %d" % (i + 1)] = block(x - 0.50, x + 0.50, y - 0.485, y + 0.485, HINGE[2] + TAIL, HINGE[2] + MUZZLE)
    return out


# ------------------------------------------------------------------ main

FIXED = ["CHASSIS", "RAILS", "GENERATOR", "CABINETS", "TAIL"]
MOVING = {"PLATFORM": "yaw", "CRADLE": "pitch", "CANISTERS": "pitch"}


def build():
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    gooseneck()
    rails()
    generator()
    electronics()
    chassis()
    tail()
    legs_roots()
    outriggers()
    platform()
    rams()
    mast()
    cradle()
    for i in TUBES:
        canister(i)
    wheels()
    # what moves together is shaded and culled together; everything else on its own
    frames = {n: "body" for n in FIXED}
    frames.update(MOVING)
    for n in K.NODES:
        K.FRAME_OF[n] = frames.get(n, n)


def main(work):
    os.makedirs(work, exist_ok=True)
    K.SIZE = SIZE
    build()
    foot_, head = ram_rest()
    H.export(work, {
        "wheels": WHEELS, "yaw": list(YAW), "hinge": list(HINGE), "tubes": TUBES, "tail": TAIL, "muzzle": MUZZLE, "mast": list(MAST),
        "ram": [list(foot_), list(head)], "legs": {k: {"root": [v[0], v[1]], "turn": v[2], "frame": out_of(k).tolist(), "foot": list(foot(k))} for k, v in LEGS.items()},
        "top": TOP, "low": LOW, "tip": TIP, "post": POST, "solids": solids()})


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(K.ROOT, "build", "mim104"))

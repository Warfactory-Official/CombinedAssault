"""T-90 crew compartment: interior_hull / interior_turret / interior_breech / interior_screens and the three hatch insides
rebuilt, a clean inner shell (hull room, turret ring, turret room) in body_back / turret_back in place of the old copies
of the armour, one atlas layout + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/interior_t90.py" -- <work dir>
    python tools/internal/interior_t90_paint.py <work dir>

Source = the model and textures of commit SOURCE (before the rebuild), so a rerun does not stack on its own output.
Frame: pack (x port, y up, z forward). The pack's layout is mirrored from a real T-90: gunner at -x, commander at +x.
The geometry kit, atlas packing and AO bake come from interior_m1a2.py.
Writes <work>/mesh.npz, layout.json, parts.json, outer.json (armour backing that shows outside), ao.png.
"""
import json
import math
import os
import subprocess
import sys

import numpy as np
from mathutils import Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
from interior_m1a2 import (area_of, BLACKP, DIRS, DSTEEL, DSTEELP, REDP, RUBBER, STEELP, R, T, arc,  # noqa: E402
                           asm, basis, bolts, box, bvh, clip, corners, cyl, disc, edgebolts, emit, face, frame_from,
                           island, keep, keys, knob, lamp, newell, norm, normals_of, paint, panel, punch, rot, stencil,
                           sticker, switch, dial, triangles, tube, v3, world_matrices)

ROOT = K.ROOT
PACK = K.PACK
SOURCE = "f341bea0"

# ------------------------------------------------------------------ colours (sRGB)

WHITE = (216, 218, 205)
EQUIP = (126, 138, 120)
DEQUIP = (88, 96, 84)
FLOOR = (86, 93, 92)
CUSHION = (70, 60, 48)
CANVAS = (146, 128, 92)
TRAY = (66, 78, 58)
CHARGE = (176, 146, 96)
CAP = (182, 92, 38)
BRASS = (170, 142, 78)
SHELL = (74, 86, 64)
FUEL = (118, 94, 66)
BREECH = (98, 106, 94)
OCHRE = (196, 164, 82)
CHAMBER = (140, 38, 26)
ALU = (160, 158, 148)
RED = (168, 40, 30)
YELLOW = (222, 180, 40)
ORANGE = (196, 96, 36)
INK = (30, 28, 24)
LIGHT = (228, 224, 210)
GLASS = (46, 72, 96)
BLUE = (54, 84, 120)
GREEN, AMBER, REDL = K.GREEN, K.AMBER, K.REDL


def white(d=None, **kw):
    return paint(WHITE, "paint", d, **kw)


def equip(d=None, **kw):
    return paint(EQUIP, "paint", d, **kw)


def dequip(d=None, **kw):
    return paint(DEQUIP, "paint", d, **kw)


def cushion(d=None, **kw):
    return paint(CUSHION, "vinyl", d, **kw)


def stitched(w, h):
    """A cushion's face: a welted edge and one seam across."""
    return cushion([R(0, 0, w - 0.075, h - 0.075, (104, 90, 70), o=0, hollow=1), R(0, 0, w - 0.095, 0.008, (48, 40, 30))], density=1.2)


WHITEP, EQP, DEQP = white(), equip(), dequip()
CUSHIONP = cushion()
CANVASP = paint(CANVAS, "canvas")
TRAYP = paint(TRAY, "paint")
CHARGEP = paint(CHARGE, "canvas")
CAPP = paint(CAP, "paint")
BRASSP = paint(BRASS, "metal")
SHELLP = paint(SHELL, "paint")
FUELP = paint(FUEL, "paint")
BREECHP = paint(BREECH, "metal")
ALUP = paint(ALU, "metal")
CABLE = paint(BLUE, "rubber")
GLASSP = paint(GLASS, "glass", [["glint"]], density=2.0)

# ------------------------------------------------------------------ measures

AXIS = (0.0, 0.317)             # turret ring axis (xz)
GNR_EYE = (-0.45, 1.78, 0.42)
CMDR_EYE = (0.45, 1.80, 0.05)
FLOOR_Y = 0.30                  # hull floor
CEIL = 1.252                    # hull ceiling lining, just under the roof plate (1.28)
RING_R = 1.008                  # lining of the hull's turret ring collar
RING_N = 32
FLOOR_R = 0.992                 # inner edge of the turret floor
DECK = 1.468                    # turret floor, over the collar's top
REAR = -1.23                    # engine bulkhead
NOSE = 2.56
CMDR_HATCH = (0.45, -0.105)
GNR_HATCH = (-0.082, -0.305)
HOLE_R = 0.164
SIDES = 11                      # of the turret hatches' openings
PIVOT = (0.0, 1.625, 1.303)
LID = {}                        # hatch name -> (top height(x, z), underside height(x, z))
ARMOUR = {}
SCREEN_EYES = {"screen_gunner_sight": np.array(GNR_EYE), "screen_commander_sight": np.array(CMDR_EYE)}
K.SCREEN_EYES = SCREEN_EYES


def reach(o, d, which="turret", default=None):
    """Distance from o along d to the source armour."""
    h = ARMOUR[which].ray_cast(Vector(o), Vector(d))
    return default if h[0] is None else h[3]


def around(az, r, y):
    """Point at azimuth az (degrees, 0 = ahead, 90 = port) and radius r about the turret axis."""
    a = math.radians(az)
    return v3((AXIS[0] + r * math.sin(a), y, AXIS[1] + r * math.cos(a)))


def quad(n, a, b, c, d, spec, toward):
    return face(n, [a, b, c, d], spec, toward=toward)


def minus_convex(poly, hole):
    """Convex polygon less a convex xz region -> list of convex pieces. hole: [(x, z)] in order."""
    c = np.mean(hole, axis=0)
    pieces, rest = [], list(poly)
    for k in range(len(hole)):
        (x0, z0), (x1, z1) = hole[k], hole[(k + 1) % len(hole)]
        a, b = (z1 - z0), -(x1 - x0)
        k0 = -(a * x0 + b * z0)
        if a * c[0] + b * c[1] + k0 > 0:
            a, b, k0 = -a, -b, -k0
        outside = clip(rest, a, b, k0, True)
        if len(outside) >= 3:
            pieces.append(outside)
        rest = clip(rest, a, b, k0, False)
        if len(rest) < 3:
            break
    return pieces


def plates(node, polys, spec, toward, isl=None):
    """Several convex pieces of one flat plate: one painted island."""
    polys = [[v3(p) for p in q] for q in polys]
    polys = [q for q in polys if len(q) >= 3 and np.linalg.norm(newell(q)) > 1e-6]
    if not polys:
        return
    n = norm(sum(newell(q) if np.dot(newell(q), v3(toward) - q[0]) > 0 else -newell(q) for q in polys))
    frame = basis(n)
    for q in polys:
        isl = face(node, q, spec, toward=toward, isl=isl, frame=frame)


def collar(node, corners_xz, low, high, centre, spec=None, outward=False):
    """A wall round a closed outline of xz points, from heights low to high, facing the middle: one painted strip with
    even shading."""
    spec = spec or paint(DSTEEL, "metal", noedge=True)
    count = len(corners_xz)
    isl, along, strip = None, 0.0, []
    for k in range(count):
        j = (k + 1) % count
        (x0, z0), (x1, z1) = corners_xz[k], corners_xz[j]
        pts = [v3((x0, low[k], z0)), v3((x1, low[j], z1)), v3((x1, high[j], z1)), v3((x0, high[k], z0))]
        step = math.hypot(x1 - x0, z1 - z0)
        uv = [(along, low[k]), (along + step, low[j]), (along + step, high[j]), (along, high[k])]
        along += step
        inward = v3((centre[0] - (x0 + x1) / 2, 0, centre[1] - (z0 + z1) / 2))
        if np.dot(newell(pts), -inward if outward else inward) < 0:
            pts, uv = pts[::-1], uv[::-1]
        if isl is None:
            isl = island(spec, (np.zeros(3), np.zeros(3)))
        emit(node, pts, uv, isl)
        strip.append((norm(newell(pts)), [pts]))
    shade(node, K.CURRENT["asm"], [strip], 40.0)


def flat_coords(pieces, normal):
    """World point -> decal coordinates on the one island plates() gives these pieces."""
    r, u = basis(normal)
    pts = np.array([q for piece in pieces for q in piece])
    cu, cv = ((pts @ a).min() / 2 + (pts @ a).max() / 2 for a in (r, u))
    return lambda x, y, z: (float(np.dot((x, y, z), r) - cu), float(np.dot((x, y, z), u) - cv))


def shade(node, name, strips, degrees=24.0):
    """Even shading for each plate strip [(quad normal, triangles)]: a quad that is not quite flat shows no diagonal, and
    neighbours that turn less than degrees run into each other; between strips the edges stay sharp."""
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


# ------------------------------------------------------------------ common fittings

def bottle(n, p0, p1, r, spec=REDP):
    """Fire extinguisher: cylinder with collar and valve head, strapped."""
    p0, p1 = v3(p0), v3(p1)
    a = norm(p1 - p0)
    cyl(n, p0, p1, r, spec, n=7, r1=r)
    cyl(n, p1, p1 + a * 0.025, r * 0.55, STEELP, n=7)
    cyl(n, p1 + a * 0.025, p1 + a * 0.06, r * 0.28, DSTEELP, n=6)
    for f in (0.25, 0.75):
        c = p0 + (p1 - p0) * f
        cyl(n, c - a * 0.012, c + a * 0.012, r + 0.006, DSTEELP, n=7, caps=False)


def pane(n, c, normal, w, h, spec=GLASSP):
    """Optic glass: a small face set proud of its housing."""
    c, a = v3(c), norm(normal)
    r, u = basis(a)
    face(n, [c - r * w / 2 - u * h / 2, c + r * w / 2 - u * h / 2, c + r * w / 2 + u * h / 2, c - r * w / 2 + u * h / 2],
         spec, toward=c + a)


def eyepiece(n, c, back, r=0.032):
    """Eyepiece at c looking toward `back` (the eye side), with its hooded brow pad."""
    c, a = v3(c), norm(back)
    cyl(n, c - a * 0.06, c, r, paint(DSTEEL, "metal", [["bands", 0.015]]), n=10,
        cap1=paint(DSTEEL, "metal", [["ring", 0, 0, r * 0.72, 0.005, list(RUBBER)]]))
    disc(n, c + a * 0.002, a, r * 0.55, GLASSP, n=10)
    e1, e2 = frame_from(a)
    up = norm(v3((0, 1, 0)) - a * a[1])
    side = np.cross(up, a)
    pad = [c + a * 0.012 + side * math.cos(t) * (r + 0.016) + up * math.sin(t) * (r + 0.012)
           for t in np.linspace(math.radians(-40), math.radians(220), 6)]
    tube(n, pad, 0.015, BLACKP, n=7)


def cable(n, pts, r=0.011, spec=CABLE):
    tube(n, pts, r, spec, n=5)


# ------------------------------------------------------------------ hull

def wall_x(z):
    return float(np.interp(z, [1.80, NOSE], [1.055, 0.975]))


def glacis_y(z):
    """Lining under the upper front plate."""
    return float(np.interp(z, [1.875, NOSE], [CEIL, 0.845]))


def hull_shell(n):
    mid = (0.0, 0.8, 0.5)
    floorp = paint(FLOOR, "floor", [edgebolts(0.04, 0.3, 0.008), ["scuff", 40]], density=0.8)
    asm("shell_floor")
    for z0, z1, y0, y1 in ((REAR, -0.15, FLOOR_Y, FLOOR_Y), (-0.15, 0.95, FLOOR_Y, FLOOR_Y), (0.95, 1.80, FLOOR_Y, FLOOR_Y),
                           (1.80, 2.10, FLOOR_Y, FLOOR_Y), (2.10, NOSE, FLOOR_Y, 0.62)):
        quad(n, (-wall_x(z0), y0, z0), (wall_x(z0), y0, z0), (wall_x(z1), y1, z1), (-wall_x(z1), y1, z1),
             paint(FLOOR, "floor", [edgebolts(0.04, 0.3, 0.008), ["scuff", 14], panel(0, 0, 0.9, max(z1 - z0 - 0.2, 0.1))],
                   density=0.8), mid)
    asm("shell_walls")
    wp = lambda w, h: white([edgebolts(0.035, 0.24, 0.007), ["scuff", int(w * h * 14)], panel(0, 0, w * 0.66, h * 0.6)],
                            density=0.8, unique=True)
    for s in (1, -1):
        for z0, z1 in ((REAR, -0.55), (-0.55, 0.15), (0.15, 0.95), (0.95, 1.80)):
            quad(n, (s * wall_x(z0), FLOOR_Y, z0), (s * wall_x(z1), FLOOR_Y, z1), (s * wall_x(z1), CEIL, z1),
                 (s * wall_x(z0), CEIL, z0), wp(z1 - z0, CEIL - FLOOR_Y), mid)
        front = [(1.80, FLOOR_Y), (2.10, FLOOR_Y), (NOSE, 0.62), (NOSE, 0.845), (1.875, CEIL), (1.80, CEIL)]
        face(n, [(s * wall_x(z), y, z) for z, y in front], white([edgebolts(0.035, 0.24, 0.007)]), toward=(0, 0.8, 2.0))
    quad(n, (-1.055, FLOOR_Y, REAR), (1.055, FLOOR_Y, REAR), (1.055, CEIL, REAR), (-1.055, CEIL, REAR),
         white([edgebolts(0.04, 0.22, 0.008), panel(-0.55, -0.05, 0.62, 0.62), panel(0.55, -0.05, 0.62, 0.62),
                T(-0.55, 0.32, 0.05, "ЛЮК  МТО"), ["scuff", 24]], density=1.0, unique=True), mid)
    asm("shell_nose")
    quad(n, (-wall_x(NOSE), 0.62, NOSE), (wall_x(NOSE), 0.62, NOSE), (wall_x(NOSE), 0.845, NOSE), (-wall_x(NOSE), 0.845, NOSE),
         white([edgebolts(0.03, 0.2, 0.007)]), mid)
    for z0, z1 in ((1.875, 2.20), (2.20, NOSE)):
        quad(n, (-wall_x(z0), glacis_y(z0), z0), (wall_x(z0), glacis_y(z0), z0), (wall_x(z1), glacis_y(z1), z1),
             (-wall_x(z1), glacis_y(z1), z1), white([edgebolts(0.035, 0.24, 0.007), ["scuff", 10]], density=0.9, unique=True),
             (0, 0.6, 1.9))


def hull_ceiling(n, rim):
    """Ceiling with the turret ring and the driver's hatch cut out; the ring's collar lining and the hatch well."""
    c = np.mean(rim, axis=0)
    order = sorted(rim, key=lambda p: math.atan2(p[2] - c[2], p[0] - c[0]))
    hole = [(c[0] + (p[0] - c[0]) * 0.975, c[2] + (p[2] - c[2]) * 0.975) for p in order]
    asm("shell_ceiling")
    below = (0.0, 0.4, 0.4)
    cp = white([edgebolts(0.04, 0.22, 0.007), ["scuff", 8]], density=0.8, unique=True)
    for z0, z1 in ((REAR, -0.55), (-0.55, 0.317), (0.317, 1.18), (1.18, 1.80), (1.80, 1.875)):
        for x0, x1 in ((-1.055, 0.0), (0.0, 1.055)):
            sheet = [v3((max(x0, -wall_x(z0)), CEIL, z0)), v3((min(x1, wall_x(z0)), CEIL, z0)),
                     v3((min(x1, wall_x(z1)), CEIL, z1)), v3((max(x0, -wall_x(z1)), CEIL, z1))]
            pieces = [q for p in punch(sheet, AXIS, RING_R, RING_N) for q in minus_convex(p, hole)]
            plates(n, pieces, cp, below)
    asm("shell_ring")
    corner = [(AXIS[0] + RING_R * math.cos(a), AXIS[1] + RING_R * math.sin(a)) for a in np.linspace(0, 2 * math.pi, RING_N + 1)[:-1]]
    around_ = 2 * math.pi * RING_R
    collar(n, corner, [CEIL] * RING_N, [DECK + 0.0015] * RING_N, AXIS,
           paint((138, 144, 136), "metal", [bolts([(u, 0.045) for u in np.arange(-around_ / 2 + 0.2, around_ / 2, 0.39)], 0.009),
                                            ["scuff", 30]], density=0.9, noedge=True))
    asm("shell_hatchwell")
    collar(n, hole, [1.2332] * len(hole), [1.2785] * len(hole), (c[0], c[2]))
    asm("shell_hatchlip")
    # (3 mm outside the well's face, or the pair would be dropped as buried)
    wider = [(x + (x - c[0]) / math.hypot(x - c[0], z - c[2]) * 0.003, z + (z - c[2]) / math.hypot(x - c[0], z - c[2]) * 0.003)
             for x, z in hole]
    collar(n, wider, [1.2332] * len(hole), [CEIL + 0.0005] * len(hole), (c[0], c[2]), paint(DSTEEL, "metal", noedge=True), outward=True)


def carousel(n):
    """The autoloader: twenty-two cassettes radially round the turret axis, each charge in its tray, on a hub."""
    asm("carousel")
    cx, cz = AXIS
    for k in range(22):
        a = math.radians(k * 360 / 22 + 8)
        d = v3((math.sin(a), 0, math.cos(a)))
        yaw = math.degrees(a)
        at = lambda r, y: v3((cx, y, cz)) + d * r
        box(n, at(0.585, 0.327), (0.074, 0.05, 0.56), TRAYP, r=rot(yaw), skip=("-y",))
        # charge: combustible case with its steel stub outward
        cyl(n, at(0.43, 0.381), at(0.80, 0.381), 0.044, CHARGEP, n=6, cap0=CAPP, cap1=False)
        cyl(n, at(0.80, 0.381), at(0.852, 0.381), 0.047, BRASSP, n=6, cap0=False,
            cap1=paint(BRASS, "metal", [["ring", 0, 0, 0.022, 0.005, list(DSTEEL)]]))
        # the projectile under it shows its nose at the hub end
        cyl(n, at(0.43, 0.352), at(0.315, 0.352), 0.034, SHELLP, n=5, r1=0.010, caps=False)
    ring = [v3((cx + 0.885 * math.sin(a), 0.336, cz + 0.885 * math.cos(a))) for a in np.linspace(0, 2 * math.pi, 19)[:-1]]
    tube(n, ring, 0.015, DSTEELP, n=4, closed=True)
    cyl(n, (cx, 0.30, cz), (cx, 0.425, cz), 0.30, paint(EQUIP, "metal", [["bands", 0.04]]), n=14, cap0=False,
        cap1=paint(EQUIP, "metal", [["ring", 0, 0, 0.21, 0.012, list(DSTEEL)], ["ring", 0, 0, 0.09, 0.008, list(DSTEEL)],
                                    bolts([(0.25 * math.cos(a), 0.25 * math.sin(a)) for a in np.linspace(0.2, 6.483, 11)[:-1]], 0.009)],
                   density=1.3))
    cyl(n, (cx, 0.425, cz), (cx, 0.442, cz), 0.07, DSTEELP, n=10, cap0=False)


def driver(n):
    x = -0.07
    asm("drv_seat")
    box(n, (x, 0.311, 1.71), (0.42, 0.022, 0.36), CUSHIONP, faces={"+y": stitched(0.42, 0.36)}, skip=("-y",))
    # the back lies low under the shoulders, over the carousel's front
    p0, p1 = v3((x, 0.352, 1.505)), v3((x, 0.505, 1.13))
    d = norm(p1 - p0)
    pitch = math.degrees(math.atan2(d[1], -d[2]))
    m = rot(0, pitch, 0)
    mid = (p0 + p1) / 2
    box(n, mid, (0.38, 0.042, float(np.linalg.norm(p1 - p0))), CUSHIONP, r=m, ch=0.014,
        faces={"+y": stitched(0.38, 0.39), "-y": dequip([panel(0, 0, 0.28, 0.28), corners(0.02, 0.006)])})
    for s in (1, -1):
        xs = x + s * 0.205
        tube(n, [(xs, 0.306, 1.86), (xs, 0.33, 1.56), (xs, 0.498, 1.14)], 0.014, STEELP)
        tube(n, [(xs, 0.49, 1.165), (x + s * 0.175, 0.49, 1.165)], 0.010, STEELP)
    asm("drv_tillers")
    for s, hx in ((1, 0.30), (-1, -0.43)):
        base = v3((x + s * 0.30, FLOOR_Y + 0.025, 2.02))
        box(n, base - (0, 0.005, 0), (0.09, 0.04, 0.13), DEQP, ch=0.012, skip=("-y",))
        tube(n, [base, (hx, 0.66, 1.93), (hx, 0.90, 1.76)], 0.017, DSTEELP, n=7)
        tube(n, [(hx, 0.885, 1.77), (hx, 0.99, 1.70)], 0.027, BLACKP, n=8)
        box(n, (hx, 1.003, 1.69), (0.03, 0.03, 0.03), REDP if s < 0 else STEELP, ch=0.006)
    asm("drv_pedals")
    box(n, (x, 0.309, 2.07), (0.47, 0.018, 0.14), paint((60, 62, 58), "metal", [["ribs", 9]]), skip=("-y",))
    for dx, w in ((0.20, 0.085), (0.0, 0.085), (-0.20, 0.065)):
        foot = v3((x + dx, 0.505, 2.50))
        box(n, foot, (w, 0.12, 0.022), paint(DSTEEL, "metal", [["ribs", 5]]), r=rot(0, 38, 0), ch=0.006)
        tube(n, [(x + dx, 0.33, 2.17), (x + dx, 0.37, 2.40), foot - (0, 0.02, -0.01)], 0.011, STEELP)
        box(n, (x + dx, 0.32, 2.165), (0.05, 0.036, 0.05), DEQP, skip=("-y",))
    asm("drv_gearbox")
    box(n, (-0.52, 0.352, 1.90), (0.12, 0.104, 0.18), DEQP, ch=0.014, skip=("-y",),
        faces={"+y": dequip([R(0, 0, 0.07, 0.13, (30, 32, 28), o=1), R(0, 0, 0.014, 0.11, (70, 74, 66))], density=1.6)})
    tube(n, [(-0.52, 0.40, 1.88), (-0.53, 0.56, 1.85), (-0.545, 0.66, 1.80)], 0.011, STEELP)
    box(n, (-0.546, 0.672, 1.795), (0.045, 0.045, 0.045), BLACKP, ch=0.012)

    asm("drv_panel")
    m = rot(28, 0, 0)
    c = v3((0.66, 0.78, 2.13))
    box(n, c, (0.44, 0.30, 0.12), EQP, r=m, ch=0.018, faces={
        "-z": equip([R(0, 0, 0.40, 0.265, (58, 62, 56), o=1), dial(-0.12, 0.062, 0.047, 0.7), dial(0.0, 0.062, 0.047, 0.25),
                     dial(0.12, 0.062, 0.047, 0.5), lamp(-0.15, -0.022, GREEN, 0.011), lamp(-0.11, -0.022, AMBER, 0.011),
                     lamp(-0.07, -0.022, REDL, 0.011), switch(0.0, -0.025), switch(0.045, -0.025), switch(0.09, -0.025),
                     switch(0.135, -0.025), keys(-0.08, -0.085, 0.18, 0.05, 2, 5), knob(0.065, -0.087, 0.022),
                     knob(0.13, -0.087, 0.022), corners(0.014, 0.006)], density=1.7),
        "+y": equip([["vents", 0, 0, 0.34, 0.07, 7]]), "-x": equip([panel(0, 0, 0.08, 0.2)])})
    for dx in (-0.14, 0.14):
        p = c + m @ v3((dx, -0.04, 0.05))
        tube(n, [p, (p[0] + 0.03, p[1] - 0.03, p[2] + 0.17), (p[0] + 0.03, p[1] - 0.05, NOSE - 0.002)], 0.014, DSTEELP)
    asm("drv_switches")
    box(n, (0.78, 1.075, 1.80), (0.26, 0.15, 0.13), DEQP, r=rot(55, 0, 0), ch=0.014, faces={
        "-z": dequip([T(0, 0.048, 0.022, "БОРТСЕТЬ", LIGHT), switch(-0.085, 0.0), switch(-0.03, 0.0), switch(0.025, 0.0),
                      switch(0.08, 0.0), lamp(-0.085, -0.045, GREEN), lamp(-0.03, -0.045, GREEN), lamp(0.025, -0.045, AMBER),
                      lamp(0.08, -0.045, REDL)], density=1.7)})
    tube(n, [(0.80, 1.13, 1.82), (0.80, CEIL - 0.004, 1.82)], 0.016, DSTEELP)
    cable(n, [(0.84, 1.03, 1.84), (0.97, 0.93, 1.96), (1.03, 0.72, 2.08), (0.84, 0.72, 2.19)])

    asm("drv_periscopes")
    # three prisms behind the outer glass at the front of the hatch, in a housing that stays under the glacis plate
    profile = [(1.875, 1.100), (1.986, 1.100), (1.986, 1.198), (1.886, 1.247), (1.875, 1.247)]
    K.extrude(n, profile, -0.206, 0.206, DEQP, faces={"-x": dequip([corners(0.014, 0.005)]), "+x": dequip([corners(0.014, 0.005)])})
    for px in (-0.132, 0.0, 0.132):
        box(n, (px, 1.168, 1.861), (0.115, 0.092, 0.03), BLACKP, ch=0.006, skip=("+z",))
        pane(n, (px, 1.168, 1.8445), (0, 0, -1), 0.090, 0.052)
    box(n, (0.0, 1.104, 1.862), (0.38, 0.016, 0.03), BLACKP)
    tube(n, [(-0.20, 1.12, 1.90), (-0.36, 1.13, 1.89), (-0.47, CEIL - 0.004, 1.85)], 0.010, BLACKP)
    asm("drv_light")
    box(n, (0.52, CEIL - 0.014, 1.74), (0.13, 0.03, 0.09), paint(DSTEEL, "metal"), ch=0.006, skip=("+y",),
        faces={"-y": paint((210, 200, 160), "glass", [["glint"]], density=1.6)})

    asm("fuel_front")
    # fuel tank and ammunition rack at the driver's right: charge stubs showing in their sockets
    stubs = [["ring", dx, dy, 0.052, 0.02, [150, 122, 66]] for dx in (-0.085, 0.085) for dy in (-0.16, -0.015, 0.13)]
    box(n, (-0.862, 0.63, 1.84), (0.36, 0.60, 0.62), FUELP, ch=0.03, faces={
        "-z": paint(FUEL, "paint", stubs + [T(0, 0.245, 0.04, "125 ММ", LIGHT), corners(0.025, 0.008)], density=1.4),
        "+x": paint(FUEL, "paint", [panel(0, 0.09, 0.44, 0.28), T(0, 0.09, 0.065, "ТОПЛИВО"), edgebolts(0.03, 0.16),
                                    ["vents", 0, -0.19, 0.28, 0.07, 6]], density=1.0)})
    for dz in (-0.2, 0.17):
        box(n, (-0.862, 0.318, 1.84 + dz), (0.30, 0.036, 0.07), DSTEELP, skip=("-y",))
        box(n, (-0.862, 0.93, 1.84 + dz), (0.39, 0.022, 0.045), DSTEELP)
    bottle(n, (-0.80, 0.992, 1.62), (-0.80, 0.992, 1.89), 0.056)
    cyl(n, (-0.95, 0.93, 1.72), (-0.95, 0.975, 1.72), 0.035, DSTEELP, n=8)
    cable(n, [(-0.95, 0.975, 1.72), (-0.99, 1.07, 1.60), (-1.035, 1.12, 1.40)], 0.016, FUELP)
    asm("batteries")
    for z in (1.58, 1.87):
        box(n, (0.90, 0.43, z), (0.28, 0.255, 0.25), dequip(), ch=0.018, skip=("-y",), faces={
            "-x": dequip([T(0, 0.04, 0.045, "6СТ-190", LIGHT), sticker(0, -0.055, 0.17, 0.07, "ОПАСНО", "КИСЛОТА"), corners(0.02, 0.006)], density=1.3),
            "+y": dequip([R(-0.07, 0, 0.05, 0.05, RED, o=1), R(0.07, 0, 0.05, 0.05, DSTEEL, o=1)], density=1.5)})
    cable(n, [(0.83, 0.555, 1.58), (0.84, 0.63, 1.69), (0.84, 0.63, 1.79), (0.83, 0.555, 1.87)], 0.018, REDP)
    cable(n, [(0.97, 0.555, 1.58), (1.0, 0.66, 1.48), (1.036, 0.655, 1.36)], 0.015, BLACKP)
    asm("tank_left")
    box(n, (0.74, 0.525, 2.14), (0.40, 0.19, 0.25), FUELP, ch=0.025, faces={
        "-z": paint(FUEL, "paint", [T(0, 0.02, 0.035, "МАСЛО 50 Л", LIGHT), corners(0.02, 0.006)], density=1.3)})
    for dx in (-0.12, 0.12):
        box(n, (0.74 + dx, 0.37, 2.09), (0.05, 0.13, 0.10), DSTEELP, skip=("-y",))


def charge_stack(n, name, spots):
    """Spare charge cases standing in a bracket, caps up."""
    asm(name)
    for x, z in spots:
        cyl(n, (x, FLOOR_Y, z), (x, 0.355, z), 0.062, DSTEELP, n=6, cap0=False)
        cyl(n, (x, 0.355, z), (x, 0.80, z), 0.057, CHARGEP, n=6, cap0=False, cap1=False)
        cyl(n, (x, 0.80, z), (x, 0.845, z), 0.058, CAPP, n=6, cap0=False,
            cap1=paint(CAP, "paint", [["ring", 0, 0, 0.03, 0.006, [90, 46, 20]]]))
    xs, zs = [p[0] for p in spots], [p[1] for p in spots]
    for y in (0.45, 0.72):
        tube(n, [(xs[0], y, zs[0] + 0.064), (xs[-1], y, zs[-1] + 0.064)], 0.010, DSTEELP)
        s = 1 if xs[0] > 0 else -1
        tube(n, [(xs[-1], y, zs[-1] + 0.064), (s * 1.052, y, zs[-1] + 0.064)], 0.009, DSTEELP)


def rear(n):
    """Fighting compartment: engine bulkhead fittings, spare charges in the rear corners, wall runs."""
    for s in (1, -1):
        charge_stack(n, "charges_l" if s > 0 else "charges_r", [(s * x, -1.135) for x in (0.575, 0.70, 0.825, 0.95)])
    asm("heater")
    box(n, (0.0, 0.62, -1.17), (0.40, 0.34, 0.12), EQP, ch=0.018, faces={
        "+z": equip([["vents", 0, -0.03, 0.30, 0.17, 8], T(0, 0.12, 0.035, "ПЖД-8"), corners(0.022, 0.006)], density=1.4)})
    for dx in (-0.12, 0.12):
        box(n, (dx, 0.375, -1.19), (0.06, 0.155, 0.08), DSTEELP, skip=("-y",))
    tube(n, [(0.17, 0.75, -1.17), (0.30, 0.88, -1.17), (0.30, 1.10, -1.19), (0.30, CEIL - 0.004, -1.19)], 0.028, EQP, n=8)
    asm("bulkhead_pipes")
    for y, r, spec in ((0.93, 0.017, FUELP), (1.00, 0.012, CABLE), (1.19, 0.015, DEQP)):
        tube(n, [(-1.053, y, -1.19), (-0.4, y, -1.19), (0.0, y, -1.19), (0.27 if y < 1.15 else 1.053, y, -1.19)], r, spec, n=7)
    for x in (-0.72, -0.18, 0.55):
        box(n, (x, 0.965 if x < 0.4 else 1.19, -1.212), (0.045, 0.12 if x < 0.4 else 0.05, 0.036), DSTEELP, skip=("-z",))
    asm("fire_rear")
    for x in (-0.33, -0.45):
        bottle(n, (x, 0.34, -1.16), (x, 0.74, -1.16), 0.056)
        box(n, (x, 0.32, -1.17), (0.12, 0.04, 0.11), DSTEELP, skip=("-y",))
        box(n, (x, 0.54, -1.218), (0.12, 0.03, 0.024), DSTEELP, skip=("-z",))
    asm("pdb")
    box(n, (0.78, 1.06, -1.165), (0.34, 0.20, 0.13), DEQP, ch=0.016, faces={
        "+z": dequip([T(0, 0.062, 0.028, "ЭЛ. ЩИТ", LIGHT), switch(-0.10, 0.0), switch(-0.035, 0.0), switch(0.03, 0.0),
                      knob(0.105, 0.0, 0.025), lamp(-0.10, -0.055, GREEN), lamp(-0.035, -0.055, GREEN), lamp(0.03, -0.055, REDL),
                      corners(0.016, 0.006)], density=1.5)})
    cable(n, [(0.70, 0.96, -1.16), (0.66, 0.90, -1.18), (0.44, 0.90, -1.20), (0.20, 0.84, -1.20), (0.14, 0.79, -1.17)], 0.015, BLACKP)

    asm("port_runs")
    for y, r, spec in ((0.60, 0.014, CABLE), (0.655, 0.014, BLACKP), (1.13, 0.018, EQP)):
        tube(n, [(1.036, y, -1.226), (1.036, y, 0.35), (1.036, y, 1.46)], r, spec, n=5)
    for z in (-0.85, -0.05, 0.75, 1.30):
        box(n, (1.044, 0.627, z), (0.022, 0.125, 0.035), DSTEELP, skip=("+x",))
        box(n, (1.044, 1.13, z), (0.022, 0.06, 0.035), DSTEELP, skip=("+x",))
    asm("port_boxes")
    box(n, (0.995, 0.90, -0.80), (0.12, 0.28, 0.34), EQP, ch=0.016, faces={
        "-x": equip([T(0, 0.085, 0.032, "А-4"), keys(0, -0.015, 0.22, 0.07, 2, 6), lamp(-0.1, -0.095, GREEN),
                     lamp(-0.06, -0.095, AMBER), knob(0.07, -0.092, 0.022), corners(0.018, 0.006)], density=1.4)})
    box(n, (1.027, 0.88, 0.80), (0.056, 0.22, 0.30), DEQP, ch=0.01, faces={
        "-x": dequip([T(0, 0.06, 0.03, "ЗИП", LIGHT), panel(0, -0.025, 0.24, 0.10), corners(0.016, 0.005)], density=1.4)})
    asm("starboard_runs")
    for y, r, spec in ((0.56, 0.016, FUELP), (1.12, 0.014, CABLE), (1.17, 0.013, BLACKP)):
        tube(n, [(-1.036, y, -1.226), (-1.036, y, 0.35), (-1.036, y, 1.46)], r, spec, n=5)
    for z in (-0.65, 0.15, 0.95, 1.38):
        box(n, (-1.044, 0.56, z), (0.022, 0.06, 0.035), DSTEELP, skip=("-x",))
        box(n, (-1.044, 1.145, z), (0.022, 0.095, 0.035), DSTEELP, skip=("-x",))
    asm("fuel_side")
    for y in (0.62, 0.90):
        box(n, (-1.032, y, -0.78), (0.05, 0.04, 0.40), DSTEELP, skip=("-x",))
    box(n, (-0.962, 0.77, -0.78), (0.095, 0.46, 0.48), FUELP, ch=0.025, faces={
        "+x": paint(FUEL, "paint", [panel(0, 0.0, 0.40, 0.36), T(0, 0.1, 0.045, "БАК 4", LIGHT), edgebolts(0.025, 0.13)], density=1.0)})
    asm("water")
    for z in (-0.52, -0.74):
        box(n, (0.965, 0.47, z), (0.10, 0.34, 0.17), paint((90, 100, 78), "paint"), ch=0.025, faces={
            "-x": paint((90, 100, 78), "paint", [T(0, 0.02, 0.036, "ВОДА", LIGHT), panel(0, -0.06, 0.12, 0.1)], density=1.4)})
        box(n, (0.965, 0.655, z - 0.04), (0.035, 0.034, 0.035), DSTEELP)
        box(n, (0.965, 0.315, z), (0.08, 0.03, 0.10), DSTEELP, skip=("-y",))
    asm("escape_hatch")
    disc(n, (0.52, FLOOR_Y + 0.004, 1.55), (0, 1, 0), 0.20,
         paint(FLOOR, "metal", [["ring", 0, 0, 0.16, 0.012, list(DSTEEL)], T(0, -0.05, 0.036, "ЗАП. ЛЮК", LIGHT),
                                R(0, 0.05, 0.13, 0.025, RED, o=1)], density=1.2), n=18)
    asm("dome_hull")
    for x, z in ((-0.72, -0.99), (0.80, -0.99)):
        cyl(n, (x, CEIL - 0.002, z), (x, CEIL - 0.022, z), 0.062, DSTEELP, n=10, cap0=False,
            cap1=paint((214, 204, 166), "glass", [["glint"]], density=1.6))


def hull(rim):
    n = "interior_hull"
    hull_shell("body_back")
    hull_ceiling("body_back", rim)
    carousel(n)
    driver(n)
    rear(n)


# ------------------------------------------------------------------ turret

AZ = [22.5 * k for k in range(1, 8)] + [168.0, 192.0] + [22.5 * k for k in range(9, 16)]   # front and rear are flat plates
LEVELS = (DECK, 1.64, 1.80)
WALL = []
ROOF = []                                      # triangles of the roof lining


def turret_radius(az, y):
    d = (math.sin(math.radians(az)), 0.0, math.cos(math.radians(az)))
    out = []
    for off in (-7, -3.5, 0, 3.5, 7):
        e = (math.sin(math.radians(az + off)), 0.0, math.cos(math.radians(az + off)))
        for dy in (-0.02, 0.02):
            r = reach((AXIS[0], y + dy, AXIS[1]), e)
            if r is not None:
                out.append(r * math.cos(math.radians(off)))
    return min(out) - 0.034


def armour_roof(x, z):
    """Lowest armour over the plan point and its surroundings."""
    out = []
    for dx, dz in ((0, 0), (0.05, 0), (-0.05, 0), (0, 0.05), (0, -0.05), (0.035, 0.035), (-0.035, -0.035),
                   (0.035, -0.035), (-0.035, 0.035)):
        h = reach((x + dx, 1.62, z + dz), (0, 1, 0))
        if h is not None:
            out.append(1.62 + h)
    return min(out) if out else None


def lining_y(x, z):
    h = armour_roof(x, z)
    y = 1.965 if h is None else min(h - 0.028, 1.972)
    for name, centre in (("commander", CMDR_HATCH), ("gunner", GNR_HATCH)):
        if math.hypot(x - centre[0], z - centre[1]) < 0.30:
            y = min(y, LID[name][1](x, z) - 0.009)
    return y


def wall_point(az, y, inset=0.0):
    """The lining wall at an azimuth and height, inset toward the axis."""
    k = int(np.searchsorted(AZ, az % 360, side="right") - 1)
    k0, k1 = k % len(AZ), (k + 1) % len(AZ)
    pts = []
    for level in range(3):
        a, b = WALL[level][k0], WALL[level][k1]
        d = np.array((math.sin(math.radians(az)), math.cos(math.radians(az))))
        e = np.array((b[0] - a[0], b[2] - a[2]))
        m = np.array([[d[0], -e[0]], [d[1], -e[1]]])
        s, t = np.linalg.solve(m, np.array((a[0] - AXIS[0], a[2] - AXIS[1])))
        p = a + (b - a) * t
        pts.append(v3((AXIS[0] + d[0] * s, p[1], AXIS[1] + d[1] * s)))
    i = 0 if y < pts[1][1] else 1
    f = (y - pts[i][1]) / max(pts[i + 1][1] - pts[i][1], 1e-6)
    p = pts[i] + (pts[i + 1] - pts[i]) * min(max(f, 0), 1)
    d = norm((p[0] - AXIS[0], 0, p[2] - AXIS[1]))
    return v3((p[0], y, p[2])) - d * inset


def wall_r(az, y):
    p = wall_point(az, y)
    return math.hypot(p[0] - AXIS[0], p[2] - AXIS[1])


def wall_box(az, y, width, height, depth, bed=0.004):
    """Centre and turn of a box against the wall at an azimuth, sunk at most bed into it anywhere."""
    mid = wall_r(az, y)
    half = math.degrees(math.atan2(width / 2, mid))
    face_r = min(wall_r(az + a, y + b) * math.cos(math.radians(a))
                 for a in (-half, -half / 2, 0, half / 2, half) for b in (-height / 2, 0, height / 2))
    r = face_r + bed - depth / 2
    return around(az, r, y), rot(az - 90, 0, 0)


def front_z(y):
    return float(np.interp(y, [WALL[k][0][1] for k in range(3)], [WALL[k][0][2] for k in range(3)]))


def roof(x, z):
    """Height of the roof lining."""
    for t in ROOF:
        a, b, c = t
        m = np.array([[b[0] - a[0], c[0] - a[0]], [b[2] - a[2], c[2] - a[2]]])
        if abs(np.linalg.det(m)) < 1e-12:
            continue
        u, w = np.linalg.solve(m, (x - a[0], z - a[2]))
        if u >= -1e-4 and w >= -1e-4 and u + w <= 1 + 1e-4:
            return float(a[1] + u * (b[1] - a[1]) + w * (c[1] - a[1]))
    return lining_y(x, z)


def turret_shell(n):
    WALL.clear()
    ROOF.clear()
    for y in LEVELS:
        ring = []
        for az in AZ:
            p = around(az, turret_radius(az, y), y)
            if y == LEVELS[2]:
                p[1] = min(p[1], lining_y(p[0], p[2]))
            ring.append(p)
        WALL.append(ring)
    count = len(AZ)
    centre = v3((AXIS[0], 1.65, AXIS[1]))
    asm("shell_turret_walls")
    strips = []
    for level in (0, 1):
        strip = []
        for k in range(count):
            j = (k + 1) % count
            a, b = WALL[level][k], WALL[level][j]
            c, d = WALL[level + 1][j], WALL[level + 1][k]
            if k == count - 1:          # the front plate, drawn below
                continue
            w, h = float(np.linalg.norm(b - a)), float(np.linalg.norm(d - a))
            deco = [edgebolts(0.028, 0.19, 0.006), ["scuff", 4]]
            if level == 0 and k % 3 == 0:
                deco.append(panel(0, 0, w * 0.55, h * 0.5))
            quad(n, a, b, c, d, white(deco, density=0.9, unique=True), centre)
            tris = [[a, b, c], [a, c, d]]
            nrm = norm(newell([a, b, c, d]))
            if np.dot(nrm, centre - a) < 0:
                nrm = -nrm
            strip.append((nrm, [[a, b, c, d]]))
        strips.append(strip)
    # front plate, one quad per level
    for level in (0, 1):
        a, b = WALL[level][count - 1], WALL[level][0]
        c, d = WALL[level + 1][0], WALL[level + 1][count - 1]
        quad(n, a, b, c, d, white([edgebolts(0.03, 0.16, 0.007)], density=0.9, unique=True), centre)
    shade(n, "shell_turret_walls", strips)

    asm("shell_turret_floor")
    angles = sorted({round(a, 3) for a in [360 * k / 24 for k in range(24)] + AZ})
    pieces = []
    for k, a0 in enumerate(angles):
        a1 = angles[(k + 1) % len(angles)] + (360 if k == len(angles) - 1 else 0)
        pieces.append([around(a0, FLOOR_R, DECK), wall_point(a0, DECK), wall_point(a1 % 360, DECK), around(a1, FLOOR_R, DECK)])
    # one sheet, one island: separate quads would each get their own dark rim and read as spokes
    at = flat_coords(pieces, (0, 1, 0))
    mid = at(AXIS[0], DECK, AXIS[1])
    deco = [["ring", mid[0], mid[1], 1.018, 0.014, [58, 62, 56]], ["ring", mid[0], mid[1], 1.062, 0.006, [96, 102, 94]],
            bolts([at(AXIS[0] + 1.043 * math.sin(a), DECK, AXIS[1] + 1.043 * math.cos(a)) for a in np.linspace(0, 2 * math.pi, 65)[:-1]], 0.008),
            bolts([at(AXIS[0] + 1.13 * math.sin(a), DECK, AXIS[1] + 1.13 * math.cos(a)) for a in np.linspace(0.13, 6.41, 25)[:-1]], 0.010),
            ["scuff", 90]]
    for az in (38, 84, 130, 236, 282, 326):
        u0, v0 = at(AXIS[0] + 1.12 * math.sin(math.radians(az)), DECK, AXIS[1] + 1.12 * math.cos(math.radians(az)))
        deco.append(R(u0, v0, 0.11, 0.075, (74, 80, 74), o=1))
    plates(n, pieces, paint((124, 132, 122), "floor", deco, density=0.85, noedge=True), (AXIS[0], 3.0, AXIS[1]))

    asm("shell_turret_roof")
    rings = [WALL[2]]
    for f in (0.74, 0.48, 0.23):
        ring = []
        for p in WALL[2]:
            x, z = AXIS[0] + (p[0] - AXIS[0]) * f, AXIS[1] + (p[2] - AXIS[1]) * f
            ring.append(v3((x, lining_y(x, z), z)))
        rings.append(ring)
    top = v3((AXIS[0], lining_y(*AXIS), AXIS[1]))
    fine = []
    for r0, r1 in zip(rings, rings[1:]):
        for k in range(count):
            j = (k + 1) % count
            fine += [(r0[k], r0[j], r1[j]), (r0[k], r1[j], r1[k])]
    for k in range(count):
        fine.append((rings[-1][k], rings[-1][(k + 1) % count], top))
    ROOF.extend(fine)
    # shading follows the uncut sheet, half way to level: cutting round the hatches leaves no star-shaped blotches
    key = lambda p: tuple(np.round(p, 4))
    at_vertex = {}
    for t in fine:
        m = newell(list(t))
        m = m if m[1] < 0 else -m
        for p in t:
            at_vertex[key(p)] = at_vertex.get(key(p), 0) + m
    pieces, smooth = [], []
    for t in fine:
        a, b, c = t
        solve = np.linalg.pinv(np.column_stack([b - a, c - a]))
        corner = [norm(at_vertex[key(p)]) for p in t]
        polys = [list(t)]
        for h in (CMDR_HATCH, GNR_HATCH):
            polys = [q for p in polys for q in punch(p, h, HOLE_R, SIDES)]
        for q in polys:
            if len(q) >= 3 and np.linalg.norm(newell(q)) > 2e-7:
                pieces.append(q)
                weights = [(1 - u - w, u, w) for u, w in (solve @ (v3(p) - a) for p in q)]
                smooth.append([norm(norm(sum(k * n_ for k, n_ in zip(ws, corner))) + (0, -1.2, 0)) for ws in weights])
    at = flat_coords(pieces, (0, -1, 0))
    deco = [["scuff", 34]]
    for x, z, w, d in ((0.0, -0.52, 0.52, 0.30), (-0.82, 0.02, 0.26, 0.40), (0.80, 0.52, 0.28, 0.36), (0.03, 0.12, 0.13, 0.60),
                       (-0.06, 0.62, 0.44, 0.17), (0.70, -0.62, 0.22, 0.18)):
        u0, v0 = at(x, 1.9, z)
        deco.append(R(u0, v0, w, d, (168, 172, 160), o=0, hollow=1))
        deco.append(bolts([(u0 + i * (w / 2 - 0.022), v0 + k * (d / 2 - 0.022)) for i in (-1, 1) for k in (-1, 1)], 0.008))
    deco.append(bolts([at(AXIS[0] + (p_[0] - AXIS[0]) * 0.93, 1.85, AXIS[1] + (p_[2] - AXIS[1]) * 0.93) for p_ in WALL[2]], 0.009))
    for h in (CMDR_HATCH, GNR_HATCH):
        u0, v0 = at(h[0], 1.9, h[1])
        deco.append(["ring", u0, v0, 0.188, 0.014, [120, 126, 114]])
    spec = white(deco, density=0.9, noedge=True)
    isl = None
    for q, normals in zip(pieces, smooth):
        isl = face(n, q, spec, toward=(AXIS[0], 1.3, AXIS[1]), isl=isl, frame=basis((0, -1, 0)))
        drawn = K.NODES[n][-1]
        lookup = {key(p): m for p, m in zip(q, normals)}
        drawn["n"] = [lookup[key(p)] for p in drawn["p"]]

    asm("shell_collars")
    for name, h in (("commander", CMDR_HATCH), ("gunner", GNR_HATCH)):
        corner = [(h[0] + HOLE_R * math.cos(a), h[1] + HOLE_R * math.sin(a)) for a in np.linspace(0, 2 * math.pi, SIDES + 1)[:-1]]
        # the foot of each side under the lowest the roof's cut edge comes along it
        low = []
        for k in range(SIDES):
            (x0, z0), (x1, z1) = corner[k], corner[(k + 1) % SIDES]
            low.append(min(roof(x0 + (x1 - x0) * f, z0 + (z1 - z0) * f) for f in np.linspace(0, 1, 9)))
        foot = [min(low[k], low[k - 1]) - 0.002 for k in range(SIDES)]
        collar(n, corner, foot, [LID[name][0](x, z) - 0.012 for x, z in corner], (h[0], h[1]))


@K.primitive("prism")
def prism(node, profile, z0, z1, spec, front=None):
    """Convex (x, y) profile run along z; front: the paint of the side between the profile's first two points."""
    a = [v3((x, y, z0)) for x, y in profile]
    b = [v3((x, y, z1)) for x, y in profile]
    mid = (sum(a) + sum(b)) / (2 * len(profile))
    face(node, a, spec, away=mid)
    face(node, b, spec, away=mid)
    for i in range(len(profile)):
        j = (i + 1) % len(profile)
        face(node, [a[i], a[j], b[j], b[i]], front if front and i == 0 else spec, away=mid)


def hang(n, x, z, y_top, r=0.02, spec=DEQP):
    """Stalk from a fitting up to the roof lining."""
    tube(n, [(x, y_top, z), (x, roof(x, z) - 0.003, z)], r, spec, n=7)


def lug(n, az, y=1.4525):
    """Bracket on the turret ring's rim, under the floor."""
    p = around(az, 0.978, y)
    box(n, p, (0.075, 0.03, 0.028), DSTEELP, r=rot(az, 0, 0), ch=0.006)
    return around(az, 0.972, y)


def seat(n, name, x, z, top, lugs):
    """Seat hung from the turret ring: pan, back, tube frame, slings and footrest."""
    asm(name)
    box(n, (x, top - 0.027, z), (0.34, 0.054, 0.31), CUSHIONP, ch=0.022, faces={"+y": stitched(0.34, 0.31)})
    box(n, (x, top - 0.062, z), (0.32, 0.016, 0.29), DEQP)
    zb = z - 0.215
    # backrest in two pads with side rolls
    for y0, h, w in ((top + 0.215, 0.23, 0.27), (top + 0.445, 0.19, 0.25)):
        box(n, (x, y0, zb), (w, h, 0.05), CUSHIONP, ch=0.022, faces={
            "+z": stitched(w, h), "-z": dequip([panel(0, 0, w * 0.7, h * 0.65), corners(0.02, 0.006)])})
    for s in (1, -1):
        box(n, (x + s * 0.138, top + 0.215, zb + 0.012), (0.03, 0.21, 0.062), CUSHIONP, ch=0.012)
    box(n, (x, top + 0.33, zb - 0.012), (0.20, 0.05, 0.02), DEQP)
    for s in (1, -1):
        xs = x + s * 0.13
        tube(n, [(xs, top - 0.07, z + 0.12), (xs, top - 0.07, zb - 0.03), (xs, top + 0.14, zb - 0.036), (xs, top + 0.44, zb - 0.036)], 0.013, STEELP)
    for az, side, zs in lugs:
        end = lug(n, az)
        xs = x + side * 0.168
        tube(n, [(xs, top - 0.062, zs), (end[0] * 0.985, top + 0.02, end[2]), end], 0.012, EQP)
    asm(name + "_foot")
    box(n, (x, 0.447, z + 0.49), (0.30, 0.012, 0.13), paint(DSTEEL, "metal", [["ribs", 7]]))
    tube(n, [(x, top - 0.062, z + 0.12), (x, top - 0.11, z + 0.16), (x, 0.49, z + 0.40), (x, 0.451, z + 0.45)], 0.013, STEELP)


def lift(n):
    """The autoloader's cassette lift and rammer behind the gun."""
    asm("az_lift")
    for s in (1, -1):
        end = lug(n, 180 - s * 17)
        tube(n, [(s * 0.165, 0.535, -0.53), (s * 0.165, 1.36, -0.53), (s * 0.20, 1.45, -0.57), end], 0.019, DSTEELP, n=7)
        tube(n, [(s * 0.115, 0.55, -0.53), (s * 0.115, 1.36, -0.53)], 0.008, ALUP, n=5)
    for y in (0.55, 0.96, 1.355):
        tube(n, [(-0.165, y, -0.53), (0.165, y, -0.53)], 0.012, STEELP)
    box(n, (0.0, 0.60, -0.525), (0.205, 0.075, 0.18), TRAYP, ch=0.012)
    cyl(n, (0.0, 0.68, -0.615), (0.0, 0.68, -0.455), 0.047, CHARGEP, n=9, cap1=CAPP, cap0=BRASSP)
    box(n, (0.0, 0.98, -0.55), (0.10, 0.13, 0.07), DEQP, ch=0.012, faces={
        "+z": dequip([T(0, 0.025, 0.028, "АЗ", LIGHT), lamp(0, -0.025, AMBER, 0.012)], density=1.8)})
    asm("rammer")
    box(n, (0.0, 1.615, -0.76), (0.27, 0.12, 0.23), EQP, ch=0.018, faces={
        "+z": equip([R(0, 0, 0.16, 0.07, (36, 38, 32), o=1), corners(0.016, 0.006)], density=1.5),
        "+y": equip([["vents", 0, 0, 0.2, 0.15, 6]])})
    for s in (1, -1):
        hang(n, s * 0.10, -0.77, 1.67, 0.017)
    tube(n, [(0.0, 1.56, -0.65), (0.0, 1.50, -0.60), (0.0, 1.41, -0.56), (0.0, 1.355, -0.535)], 0.026, paint(DSTEEL, "metal", [["bands", 0.02]]), n=8)


def gunner(n):
    seat(n, "gnr_seat", -0.45, 0.405, 0.70, [(271, -1, 0.43), (252, -1, 0.31)])

    asm("sight_day")
    box(n, (-0.545, 1.766, 0.912), (0.25, 0.136, 0.20), EQP, ch=0.018, faces={
        "-z": equip([knob(-0.085, 0.03, 0.019), knob(-0.085, -0.032, 0.019), corners(0.014, 0.005)], density=1.5),
        "+x": equip([T(0, 0.03, 0.027, "1Г46"), panel(0, -0.025, 0.17, 0.06)], density=1.5),
        "-y": equip([sticker(0, 0, 0.15, 0.09, "ЛАЗЕР", "ОПАСНО"), corners(0.014, 0.005)], density=1.5)})
    eyepiece(n, (-0.475, 1.755, 0.735), (0, 0, -1), 0.031)
    cyl(n, (-0.475, 1.755, 0.79), (-0.475, 1.755, 0.82), 0.04, DEQP, n=9)
    for dx in (-0.62, -0.49):
        hang(n, dx, 0.95, 1.82, 0.019)
    asm("sight_thermal")
    box(n, (-0.775, 1.708, 0.865), (0.155, 0.19, 0.19), DEQP, ch=0.018, faces={
        "-z": dequip([lamp(-0.045, -0.062, GREEN), knob(0.03, -0.062, 0.017), corners(0.012, 0.005)], density=1.6),
        "-x": dequip([T(0, 0.04, 0.028, "ЭССА", LIGHT), ["vents", 0, -0.035, 0.12, 0.06, 5]], density=1.4)})
    eyepiece(n, (-0.775, 1.74, 0.72), (0, 0, -1), 0.027)
    hang(n, -0.775, 0.885, 1.805, 0.019)
    box(n, (-0.668, 1.745, 0.89), (0.07, 0.07, 0.09), DEQP)
    cable(n, [(-0.80, 1.63, 0.93), (-0.85, 1.55, 0.97), tuple(wall_point(299, 1.52, 0.004))], 0.012, BLACKP)

    asm("gnr_handles")
    c = v3((-0.49, 1.17, 0.965))
    box(n, c, (0.24, 0.085, 0.10), DEQP, ch=0.016, faces={
        "-z": dequip([R(0, 0, 0.13, 0.04, (28, 30, 26), o=1), lamp(0, 0, REDL, 0.01)], density=1.8)})
    for s in (1, -1):
        x = c[0] + s * 0.15
        tube(n, [(c[0] + s * 0.10, 1.165, 0.96), (x, 1.155, 0.945)], 0.017, STEELP)
        tube(n, [(x, 1.085, 0.93), (x + s * 0.008, 1.17, 0.945), (x + s * 0.012, 1.215, 0.93)], 0.025, paint(RUBBER, "rubber", [["bands", 0.017]]), n=8)
        box(n, (x + s * 0.012, 1.226, 0.925), (0.044, 0.036, 0.05), BLACKP, ch=0.012)
        box(n, (x - s * 0.017, 1.18, 0.915), (0.016, 0.05, 0.018), paint(ORANGE, "paint"))
    end = lug(n, 331)
    tube(n, [(c[0], 1.195, 1.0), (c[0] - 0.01, 1.34, 1.11), end], 0.021, EQP, n=7)
    asm("gnr_wheels")
    for c, r, az in (((-0.655, 1.32, 0.935), 0.064, 313), ((-0.215, 1.28, 1.035), 0.056, 345)):
        c = v3(c)
        tube(n, arc(c, r, 0, 360, 10, (1, 0, 0), (0, 1, 0))[:-1], 0.010, BLACKP, closed=True)
        for a in (30, 150, 270):
            tube(n, [c, c + (r * math.cos(math.radians(a)), r * math.sin(math.radians(a)), 0)], 0.0075, STEELP)
        cyl(n, c + (0, 0, -0.016), c + (0, 0, 0.045), 0.027, DSTEELP, n=8)
        end = lug(n, az)
        tube(n, [c + (0, 0, 0.035), (c[0] * 0.98, 1.39, c[2] + 0.035), end], 0.019, EQP, n=7)
        cyl(n, c + (r * 0.72, r * 0.69, 0.0), c + (r * 0.72, r * 0.69, -0.045), 0.014, BLACKP, n=7)

    asm("gnr_panel")
    p, m = wall_box(275, 1.635, 0.38, 0.22, 0.10)
    box(n, p, (0.10, 0.22, 0.38), EQP, r=m, ch=0.016, faces={
        "-x": equip([T(0, 0.08, 0.028, "1А45Т"), R(-0.085, 0.025, 0.14, 0.048, (24, 40, 24), o=1), T(-0.085, 0.025, 0.024, "Д 1840", GREEN),
                     lamp(0.04, 0.025, GREEN), lamp(0.08, 0.025, AMBER), lamp(0.12, 0.025, REDL), switch(-0.13, -0.035),
                     switch(-0.078, -0.035), switch(-0.026, -0.035), switch(0.026, -0.035), knob(0.095, -0.035, 0.022),
                     keys(-0.05, -0.08, 0.2, 0.032, 1, 6), corners(0.014, 0.005)], density=1.6)})
    asm("azimuth")
    p = wall_point(292, 1.60, 0.088)
    d = norm((AXIS[0] - p[0], 0, AXIS[1] - p[2]))
    cyl(n, p - d * 0.056, p, 0.080, DEQP, n=14, cap1=paint((196, 190, 168), "metal", [dial(0, 0, 0.066, 0.62), ["ring", 0, 0, 0.074, 0.006, list(DSTEEL)]], density=1.8))
    box(n, p + (0, -0.095, 0) - d * 0.036, (0.06, 0.04, 0.05), DEQP, r=rot(math.degrees(math.atan2(d[0], d[2])), 0, 0))
    asm("gnr_junction")
    p, m = wall_box(240, 1.575, 0.22, 0.15, 0.075)
    box(n, p, (0.075, 0.15, 0.22), DEQP, r=m, ch=0.012, faces={
        "-x": dequip([T(0, 0.045, 0.026, "Р-174", LIGHT), knob(-0.05, -0.03, 0.019), knob(0.05, -0.03, 0.019), corners(0.012, 0.005)], density=1.6)})
    cable(n, [tuple(p + (0, -0.062, 0)), tuple(wall_point(247, 1.49, 0.016)), tuple(wall_point(262, 1.49, 0.016)),
              tuple(wall_box(275, 1.635, 0.38, 0.22, 0.10)[0] + (0, -0.095, 0))], 0.009, BLACKP)


def commander(n):
    seat(n, "cdr_seat", 0.45, 0.065, 0.72, [(97, 1, 0.12), (120, 1, -0.08)])

    asm("cdr_sight")
    # the day / night sight under its outer window, ahead of the commander
    box(n, (0.445, 1.79, 0.93), (0.22, 0.14, 0.20), EQP, ch=0.018, faces={
        "-z": equip([knob(0.075, -0.035, 0.017), lamp(-0.078, -0.042, GREEN), corners(0.012, 0.005)], density=1.6),
        "-x": equip([T(0, 0.028, 0.027, "ТКН-4С"), panel(0, -0.027, 0.15, 0.055)], density=1.5)})
    for dx in (-0.043, 0.043):
        eyepiece(n, (0.445 + dx, 1.795, 0.765), (0, 0, -1), 0.022)
        cyl(n, (0.445 + dx, 1.795, 0.81), (0.445 + dx, 1.795, 0.835), 0.03, DEQP, n=8)
    for s in (1, -1):
        x = 0.445 + s * 0.135
        tube(n, [(0.445 + s * 0.10, 1.76, 0.92), (x, 1.755, 0.90), (x, 1.70, 0.88), (x, 1.63, 0.86)], 0.016, BLACKP, n=7)
        box(n, (x - s * 0.012, 1.685, 0.855), (0.016, 0.022, 0.016), REDP)
    for dx in (-0.065, 0.065):
        hang(n, 0.445 + dx, 0.955, 1.845, 0.019)

    asm("cdr_vision")
    # prisms in the roof round the cupola
    for az, rr in ((90, 0.265), (135, 0.275), (232, 0.265)):
        a = math.radians(az)
        x, z = CMDR_HATCH[0] + rr * math.sin(a), CMDR_HATCH[1] + rr * math.cos(a)
        turn = rot(az, 0, 0)
        y = min(roof(*(v3((x, 0, z)) + turn @ v3((i * 0.052, 0, k * 0.037)))[[0, 2]]) for i in (-1, 0, 1) for k in (-1, 0, 1))
        box(n, (x, y - 0.027, z), (0.105, 0.054, 0.075), DEQP, r=turn, ch=0.01, skip=("+y",))
        hang(n, x, z, y - 0.002, 0.024)
        d = v3((-math.sin(a), 0, -math.cos(a)))
        pane(n, v3((x, y - 0.03, z)) + d * 0.039, d, 0.078, 0.026)

    asm("cdr_junction")
    # (over an outer box that reaches into the turret here)
    lean = [min(AXIS[0] + wall_r(az, y) * math.sin(math.radians(az)) for az in (83, 90, 97, 104, 111)) + 0.0035 for y in (1.598, 1.766)]
    deco = equip([T(0, 0.045, 0.03, "РК-1"), lamp(-0.08, -0.025, GREEN), lamp(-0.04, -0.025, AMBER), switch(0.02, -0.025),
                  knob(0.085, -0.025, 0.02), corners(0.016, 0.006)], density=1.5)
    prism(n, [(0.99, 1.766), (0.99, 1.598), (lean[0], 1.598), (lean[1], 1.766)], -0.115, 0.172, EQP, front=deco)
    asm("radio")
    for y, h, label, reading in ((1.665, 0.135, "Р-168", "46,250"), (1.53, 0.108, "БП", None)):
        p, m = wall_box(125, y, 0.34, h, 0.13)
        deco = [T(0, h / 2 - 0.022, 0.022, label, LIGHT), knob(0.085, -0.014, 0.019), knob(0.13, -0.014, 0.019), corners(0.012, 0.005)]
        if reading:
            deco += [R(-0.082, -0.016, 0.13, 0.044, (24, 40, 24), o=1), T(-0.082, -0.016, 0.024, reading, GREEN)]
        else:
            deco += [lamp(-0.12, -0.016, GREEN), switch(-0.07, -0.016), switch(-0.02, -0.016)]
        box(n, p, (0.13, h, 0.34), paint((82, 90, 70), "paint"), r=m, ch=0.014,
            faces={"-x": paint((72, 80, 62), "paint", deco, density=1.7)})
    cable(n, [tuple(wall_point(119, 1.53, 0.075)), tuple(wall_point(105, 1.51, 0.016)), tuple(wall_point(92, 1.51, 0.016)),
              tuple(wall_point(82, 1.55, 0.014)), tuple(wall_point(74, 1.58, 0.012))], 0.009, BLACKP)

    asm("rws_panel")
    p, m = wall_box(64, 1.605, 0.27, 0.20, 0.095)
    box(n, p, (0.095, 0.20, 0.27), DEQP, r=m, ch=0.014, faces={
        "-x": dequip([T(0, 0.075, 0.025, "ЗПУ  КОРД", LIGHT), lamp(-0.085, 0.025, GREEN), lamp(-0.045, 0.025, GREEN),
                      lamp(-0.005, 0.025, REDL), knob(0.07, 0.022, 0.023), switch(-0.08, -0.045), switch(-0.035, -0.045),
                      switch(0.01, -0.045), R(0.074, -0.049, 0.094, 0.042, YELLOW, o=1), T(0.074, -0.049, 0.03, "ОГОНЬ"),
                      corners(0.012, 0.005)], density=2.0)})
    asm("cdr_handhold")
    a, b = wall_point(143, 1.71, 0.05), wall_point(163, 1.71, 0.05)
    tube(n, [tuple(wall_point(143, 1.71, 0.008)), a, b, tuple(wall_point(163, 1.71, 0.008))], 0.011, paint(ORANGE, "paint"))

    asm("az_panel")
    box(n, (0.235, 1.585, 1.128), (0.17, 0.15, 0.09), EQP, ch=0.012, faces={
        "-z": equip([T(0, 0.048, 0.024, "АЗ  22"), R(0, 0.003, 0.11, 0.034, (40, 26, 8), o=1), T(0, 0.003, 0.022, "ОФ 08", AMBER),
                     lamp(-0.05, -0.048, GREEN), knob(0.0, -0.046, 0.016), lamp(0.05, -0.048, REDL)], density=1.8)})
    tube(n, [(0.235, 1.585, 1.17), (0.235, 1.585, front_z(1.585) - 0.002)], 0.021, DSTEELP, n=7)


def turret_common(n):
    asm("sight_mount")
    # the underside of the sight head on the roof, which hangs a little through: a plate round it, up into the lining
    zs = (0.76, 0.84, 0.93, 1.0, 1.08)
    spots = [(-0.25, -0.18, -0.09, 0.0, 0.09, 0.16, 0.22)] * len(zs)
    # (up past the lining everywhere across it, but still under the turret's dome)
    over = [min(max(roof(x, z) for x in xs) + 0.006, dome) for z, xs, dome in zip(zs, spots, (1.99, 1.975, 1.955, 1.94, 1.928))]
    foot = min(1.878, min(roof(x, z) for x in spots[0] for z in zs) - 0.014)
    K.extrude(n, [(zs[0], foot), (zs[-1], foot)] + [(z, y) for z, y in zip(zs, over)][::-1], -0.25, 0.22, EQP,
              faces={"side": equip([edgebolts(0.02, 0.13, 0.006)], density=1.0)})
    # the two rails on the turret's rear roof reach in just under the lining: boxed in
    for s_, name in ((1, "roof_rail_l"), (-1, "roof_rail_r")):
        asm(name)
        zs = (-0.93, -0.86, -0.79, -0.728)
        tops = [max(max(roof(s_ * x, z) for x in (0.25, 0.29, 0.33)) + 0.006, 1.834) for z in zs]
        K.extrude(n, [(zs[0], 1.820), (zs[-1], 1.820)] + [(z, y) for z, y in zip(zs, tops)][::-1],
                  min(s_ * 0.248, s_ * 0.334), max(s_ * 0.248, s_ * 0.334), DEQP)
    asm("mantlet_frame")
    for s in (1, -1):
        pts = [(s * 0.152, y, front_z(y) - 0.019) for y in (DECK + 0.016, 1.64, 1.772)]
        tube(n, pts, 0.022, DEQP, n=7)
        for y in (1.50, 1.74):
            box(n, (s * 0.19, y, front_z(y) - 0.018), (0.06, 0.04, 0.026), DSTEELP)
    tube(n, [(-0.152, 1.775, front_z(1.775) - 0.019), (0.152, 1.775, front_z(1.775) - 0.019)], 0.016, DEQP)

    asm("eject_port")
    seen_ = [float(wall_point(180, y, 0)[2]) for y in (1.545, 1.64, 1.735)]
    flat = max(seen_) - 0.004
    front = flat + 0.034
    deco = equip([panel(0, -0.012, 0.18, 0.11), T(0, 0.06, 0.028, "ВЫБРОС"), ["stripes", 0, -0.062, 0.2, 0.024, list(YELLOW), list(INK)],
                  corners(0.014, 0.006)], density=1.5)
    K.extrude(n, [(flat, 1.545), (front, 1.545), (front, 1.735), (flat, 1.735)], -0.125, 0.125, EQP)
    face(n, [(-0.125, 1.545, front + 0.0016), (0.125, 1.545, front + 0.0016), (0.125, 1.735, front + 0.0016),
             (-0.125, 1.735, front + 0.0016)], deco, toward=(0, 1.64, 3.0))
    asm("bags")
    p, m = wall_box(210, 1.575, 0.26, 0.15, 0.105, 0.019)
    box(n, p, (0.105, 0.15, 0.26), CANVASP, r=m, ch=0.035, faces={
        "-x": paint(CANVAS, "canvas", [R(-0.06, 0, 0.028, 0.14, (96, 80, 54)), R(0.06, 0, 0.028, 0.14, (96, 80, 54)),
                                       T(0, -0.02, 0.03, "ПМК-3")], density=1.3)})
    asm("firstaid")
    p, m = wall_box(147, 1.57, 0.19, 0.14, 0.09)
    box(n, p, (0.09, 0.14, 0.19), paint((208, 204, 192), "paint"), r=m, ch=0.014, faces={
        "-x": paint((208, 204, 192), "paint", [R(0, 0.012, 0.075, 0.025, RED), R(0, 0.012, 0.025, 0.075, RED),
                                               T(0, -0.047, 0.022, "АИ-2"), corners(0.01, 0.004)], density=1.6)})
    asm("fire_turret")
    a, b = wall_point(222, 1.725, 0.058), wall_point(238, 1.725, 0.058)
    bottle(n, tuple(a), tuple(a + (b - a) * 0.78), 0.044)
    for f in (0.195, 0.585):
        p = a + (b - a) * f
        d = norm((p[0] - AXIS[0], 0, p[2] - AXIS[1]))
        tube(n, [tuple(p + d * 0.045), tuple(p + d * 0.068)], 0.012, DSTEELP)

    asm("fan")
    x, z = -0.50, -0.56
    y = min(roof(x + 0.08 * math.cos(a), z + 0.08 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 13))
    cyl(n, (x, y - 0.04, z), (x, y + 0.003, z), 0.08, EQP, n=14, cap1=False,
        cap0=equip([["ring", 0, 0, 0.062, 0.012, list(DSTEEL)], ["vents", 0, 0, 0.08, 0.075, 6]], density=1.5))
    asm("domes")
    for x, z in ((0.0, -0.50), (-0.33, 0.93), (0.78, 0.55)):
        y = min(roof(x + dx, z + dz) for dx, dz in ((0, 0), (0.05, 0), (-0.05, 0), (0, 0.05), (0, -0.05)))
        cyl(n, (x, y + 0.003, z), (x, y - 0.019, z), 0.052, DSTEELP, n=10, cap0=False,
            cap1=paint((214, 204, 166), "glass", [["glint"]], density=1.6))
    asm("wall_cables")
    for az0, az1, y, spec in ((298, 328, 1.745, CABLE), (190, 204, 1.73, BLACKP), (33, 58, 1.73, CABLE), (125, 140, 1.50, CABLE)):
        pts = [tuple(wall_point(a, y, 0.015)) for a in np.linspace(az0, az1, 4)]
        cable(n, [tuple(wall_point(az0, y, 0.002))] + pts + [tuple(wall_point(az1, y, 0.002))], 0.010, spec)
    asm("clips")
    for az in (218, 30, 330):
        p, m = wall_box(az, 1.495, 0.12, 0.026, 0.022)
        box(n, p, (0.022, 0.026, 0.12), DSTEELP, r=m)
    for az in (27, 333):
        asm("front_boxes")
        p, m = wall_box(az, 1.545, 0.16, 0.12, 0.085)
        box(n, p, (0.085, 0.12, 0.16), DEQP, r=m, ch=0.012, faces={
            "-x": dequip([T(0, 0.025, 0.024, "БКП" if az < 90 else "ПН-4", LIGHT), lamp(-0.04, -0.025, GREEN), knob(0.035, -0.025, 0.016)], density=1.7)})
    asm("roof_runs")

    def along(pts, drop):
        return [(x, roof(x, z) - drop, z) for x, z in pts]

    for pts, spec, r in (([(0.116, -0.40), (0.116, -0.2), (0.116, 0.05), (0.116, 0.3), (0.116, 0.52), (0.116, 0.70)], CABLE, 0.011),
                         ([(0.146, -0.40), (0.146, -0.2), (0.146, 0.05), (0.146, 0.3), (0.146, 0.52), (0.146, 0.70)], BLACKP, 0.009),
                         ([(-0.30, -0.66), (-0.08, -0.69), (0.18, -0.69), (0.40, -0.64), (0.55, -0.56), (0.66, -0.46)], DEQP, 0.013),
                         ([(-0.60, -0.50), (-0.78, -0.40), (-0.93, -0.20), (-0.96, 0.06), (-0.92, 0.30)], CABLE, 0.010)):
        path = along(pts, r + 0.004)
        cable(n, [(path[0][0], path[0][1] + r + 0.006, path[0][2])] + path + [(path[-1][0], path[-1][1] + r + 0.006, path[-1][2])], r, spec)
    for x, z in ((0.131, -0.30), (0.131, 0.17), (0.131, 0.61), (0.18, -0.69), (-0.95, -0.07)):
        y = min(roof(x + dx, z) for dx in (-0.04, 0.0, 0.04))
        box(n, (x, y - 0.006, z), (0.085 if z > -0.6 and x > -0.9 else 0.035, 0.014, 0.03 if x > -0.9 else 0.08), DSTEELP, skip=("+y",))
    asm("roof_junction")
    for x, z, w in ((0.82, 0.30, 0.16), (-0.82, -0.02, 0.15)):
        y = min(roof(x + dx, z + dz) for dx in (-w / 2, 0.0, w / 2) for dz in (-0.07, 0.0, 0.07))
        box(n, (x, y - 0.018, z), (w, 0.04, 0.13), DEQP, ch=0.01, skip=("+y",), faces={
            "-y": dequip([lamp(-0.035, 0, GREEN, 0.01), lamp(0.0, 0, AMBER, 0.01), knob(0.04, 0, 0.016), corners(0.012, 0.005)], density=1.7)})
    asm("rear_ledge")
    z = float(wall_point(180, 1.50, 0)[2])
    box(n, (0.0, 1.495, z + 0.045), (0.30, 0.05, 0.085), DEQP, ch=0.012, faces={
        "+z": dequip([T(0, 0, 0.026, "ТУЧА 902Б", LIGHT)], density=1.8)})


def turret():
    n = "interior_turret"
    turret_shell("turret_back")
    gunner(n)
    commander(n)
    lift(n)
    turret_common(n)


# ------------------------------------------------------------------ breech (pitches with the cannon)

def breech():
    n = "interior_breech"
    x, y, z = PIVOT
    asm("barrel_root")
    cyl(n, (x, y, 1.332), (x, y, 1.09), 0.083, BREECHP, n=14)
    cyl(n, (x, y, 1.09), (x, y, 1.06), 0.10, DSTEELP, n=14)
    asm("trunnions")
    # arms out through the front plate to the mantlet's sides
    for s_ in (1, -1):
        tube(n, [(s_ * 0.092, y + 0.01, 1.05), (s_ * 0.110, y + 0.011, 1.24), (s_ * 0.152, y + 0.012, 1.441)], 0.023, DSTEELP, n=8)
    asm("cradle")
    box(n, (x, y, 0.985), (0.23, 0.215, 0.18), BREECHP, ch=0.025, faces={
        "+y": paint(BREECH, "metal", [edgebolts(0.025, 0.08, 0.007)], density=1.3)})
    for s in (1, -1):
        cyl(n, (s * 0.108, y, 1.04), (s * 0.136, y, 1.04), 0.043, STEELP, n=10, cap0=False)
    asm("recoil")
    for bx, by in ((0.062, 0.128), (-0.062, 0.128), (0.0, -0.130)):
        cyl(n, (bx, y + by, 1.19), (bx, y + by, 0.93), 0.029, paint(ALU, "metal", [["bands", 0.06]]), n=9)
        cyl(n, (bx, y + by, 0.93), (bx, y + by, 0.78), 0.017, STEELP, n=7)
    for by in (0.128, -0.130):
        box(n, (x, y + by * 0.9, 1.168), (0.17 if by > 0 else 0.07, 0.048, 0.035), DSTEELP)
    asm("breech_block")
    gold = lambda d, **kw: paint(OCHRE, "metal", d, **kw)
    box(n, (x, y, 0.80), (0.164, 0.245, 0.19), gold([]), ch=0.022, faces={
        "-z": gold([["ring", 0, 0, 0.072, 0.014, list(ALU)], R(0, -0.095, 0.11, 0.016, (150, 40, 28), o=1), corners(0.016, 0.006)], density=1.6),
        "+x": gold([panel(0, 0, 0.13, 0.17), corners(0.016, 0.006), ["bolts", [[-0.03, 0.04], [0.03, -0.04]], 0.012]], density=1.4),
        "+y": gold([panel(0, 0, 0.11, 0.13), bolts([(-0.035, 0), (0.035, 0)], 0.012)], density=1.4)})
    disc(n, (x, y, 0.703), (0, 0, -1), 0.058, paint(CHAMBER, "metal", [["ring", 0, 0, 0.042, 0.012, [66, 18, 12]]], density=1.8), n=16)
    box(n, (x, y + 0.113, 0.70), (0.15, 0.03, 0.02), STEELP)
    tube(n, [(0.09, y + 0.02, 0.77), (0.12, y + 0.02, 0.75), (0.12, y - 0.07, 0.72)], 0.011, REDP)
    asm("guard")
    # recoil guard: two cheek plates running back from the block, a bar across their ends, the stub catcher slung below
    sheet = paint(OCHRE, "paint", [panel(0, 0, 0.40, 0.055), edgebolts(0.02, 0.13, 0.006)], density=1.1)
    for s_ in (1, -1):
        K.extrude(n, [(0.14, y - 0.175), (0.55, y - 0.195), (0.72, y - 0.16), (0.72, y - 0.075), (0.60, y - 0.068), (0.14, y - 0.095)],
                  min(s_ * 0.079, s_ * 0.099), max(s_ * 0.079, s_ * 0.099), sheet)
        tube(n, [(s_ * 0.092, y - 0.095, 0.16), (s_ * 0.092, y - 0.07, 0.36), (s_ * 0.092, y - 0.068, 0.62)], 0.010, DSTEELP)
    tube(n, [(-0.095, y - 0.13, 0.125), (0.095, y - 0.13, 0.125)], 0.022, BLACKP, n=8)
    box(n, (0.0, y - 0.186, 0.36), (0.17, 0.016, 0.38), paint((92, 86, 66), "canvas", [panel(0, 0, 0.11, 0.28)]))
    asm("coax")
    box(n, (-0.19, y + 0.005, 1.06), (0.065, 0.085, 0.27), paint(DSTEEL, "metal"), ch=0.01, faces={
        "-x": paint(DSTEEL, "metal", [T(0, 0, 0.025, "ПКТМ", LIGHT)], density=1.8)})
    cyl(n, (-0.19, y + 0.005, 1.195), (-0.19, y + 0.005, 1.348), 0.017, DSTEELP, n=7)
    tube(n, [(-0.19, y + 0.015, 0.925), (-0.19, y + 0.015, 0.88), (-0.19, y - 0.02, 0.86)], 0.012, BLACKP)
    box(n, (-0.205, y - 0.087, 1.055), (0.105, 0.10, 0.20), paint((88, 96, 68), "paint"), ch=0.012, faces={
        "-x": paint((88, 96, 68), "paint", [T(0, 0.012, 0.03, "7,62", LIGHT), T(0, -0.026, 0.022, "250", YELLOW)], density=1.8)})
    box(n, (-0.135, y - 0.015, 1.06), (0.05, 0.035, 0.12), DSTEELP)


# ------------------------------------------------------------------ screens and hatches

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
        # the gunner's is a slim set: the breech passes close behind it
        thin = "gunner" in name
        box(n, c - out * (0.022 if thin else 0.032), (w + (0.034 if thin else 0.050), h + 0.050, 0.032 if thin else 0.052), bez, r=m,
            faces={"-z": paint(case, "metal", [corners(0.018, 0.006), ["vents", 0, 0, w * 0.7, h * 0.6, 5]])})
        for sg in (1, -1):
            row = [lamp(-0.07, 0, GREEN, 0.004)] if sg < 0 else []
            box(n, c + v * sg * (h / 2 + 0.017) + out * 0.001, (w + 0.062, 0.028, 0.028), bez, r=m, ch=0.007,
                faces={"+z": paint(case, "metal", [keys(0.008, 0, w * 0.8, 0.015, 1, 6)] + row, density=1.8)})
            side = 0.018 if thin else 0.028
            box(n, c + u * sg * (w / 2 + side / 2 + 0.003) + out * 0.001, (side, h + 0.008, 0.028), bez, r=m, ch=0.007,
                faces={"+z": paint(case, "metal", [keys(0, 0, side * 0.54, h * 0.82, 4, 1)], density=1.8)})
        back = c - out * (0.036 if thin else 0.055)
        if "gunner" in name:
            end = v3((-0.235, 1.766, front_z(1.766) - 0.004))
            tube(n, [back + (0, 0.03, 0), (back[0] - 0.01, 1.766, back[2] + 0.11), end], 0.015, EQP, n=8)
        else:
            end = wall_point(77, back[1], 0.008)
            tube(n, [back, (back[0] + 0.09, back[1], back[2] + 0.01), end], 0.017, EQP, n=8)


def lids(doc, blob, worlds, rim):
    asm("hatch_fittings")
    for name, hatch, centre in (("commander_hatch_lid_in", "commander", CMDR_HATCH), ("gunner_hatch_lid_in", "gunner", GNR_HATCH)):
        under = LID[hatch][1]
        pts = [v3((centre[0] + 0.168 * math.cos(a), 0, centre[1] + 0.168 * math.sin(a))) for a in np.linspace(0, 2 * math.pi, 17)[:-1]]
        pts = [v3((p[0], under(p[0], p[2]) + 0.001, p[2])) for p in pts]
        d = [["ring", 0, 0, 0.128, 0.013, list(DSTEEL)], ["ring", 0, 0, 0.07, 0.008, [150, 154, 144]],
             bolts([(0.102 * math.cos(a), 0.102 * math.sin(a)) for a in np.linspace(0.3, 6.583, 9)[:-1]], 0.007)]
        face(name, pts, white(d, density=1.2), toward=(centre[0], 1.0, centre[1]))
        cx, cz = centre
        y = lambda x, z: under(x, z) + 0.001
        # (kept flat under the lid: the heads of both turret men reach up here)
        tube(name, [(cx - 0.07, y(cx - 0.07, cz - 0.06), cz - 0.06), (cx - 0.062, y(cx, cz - 0.06) - 0.018, cz - 0.06),
                    (cx + 0.062, y(cx, cz - 0.06) - 0.018, cz - 0.06), (cx + 0.07, y(cx + 0.07, cz - 0.06), cz - 0.06)], 0.009, BLACKP)
        box(name, (cx, y(cx, cz + 0.085) - 0.009, cz + 0.085), (0.07, 0.018, 0.05), STEELP, ch=0.006, skip=("+y",))
        box(name, (cx, y(cx, cz + 0.10) - 0.017, cz + 0.10), (0.022, 0.012, 0.075), REDP)
    name = "driver_hatch_lid_in"
    c = np.mean(rim, axis=0)
    pts = sorted(rim, key=lambda p: math.atan2(p[2] - c[2], p[0] - c[0]))
    y = float(min(p[1] for p in pts)) + 0.0006
    pts = [v3((p[0], y, p[2])) for p in pts]
    face(name, pts, white([panel(0, 0, 0.52, 0.27), edgebolts(0.035, 0.13, 0.007)], density=1.2), toward=(c[0], 0.2, c[2]))
    stencil(name, (-0.07, y, 1.742), (0, -1, 0), 0.40, 0.062, "СТОПОРИ ЛЮК")
    tube(name, [(-0.17, y, 1.55), (-0.16, y - 0.025, 1.55), (0.02, y - 0.025, 1.55), (0.03, y, 1.55)], 0.010, BLACKP)
    box(name, (0.17, y - 0.011, 1.66), (0.07, 0.022, 0.06), STEELP, ch=0.007, skip=("+y",))
    box(name, (0.17, y - 0.022, 1.685), (0.024, 0.016, 0.085), REDP)


def lid_planes(doc, blob, worlds):
    """Top and underside of each turret hatch lid, as planes fitted to the outer lid."""
    for hatch in ("commander", "gunner"):
        pts = np.array([p for t in triangles(doc, blob, worlds, hatch + "_hatch_lid") for p in t[0]])
        centre = CMDR_HATCH if hatch == "commander" else GNR_HATCH
        top = [p for t in triangles(doc, blob, worlds, hatch + "_hatch_lid") for p in t[0]
               if normals_of(list(t[0]))[1] > 0.9 and math.hypot(p[0] - centre[0], p[2] - centre[1]) > 0.13]
        top = np.array(top)
        m = np.column_stack([top[:, 0], top[:, 2], np.ones(len(top))])
        a, b, c = np.linalg.lstsq(m, top[:, 1], rcond=None)[0]
        rim = {}
        for p in pts:
            if math.hypot(p[0] - centre[0], p[2] - centre[1]) > 0.13:
                key = (round(p[0], 2), round(p[2], 2))
                rim[key] = min(rim.get(key, 9.0), p[1] - (a * p[0] + b * p[2] + c))
        thick = float(np.median([v for v in rim.values() if v < -0.01]))
        print("lid", hatch, "plane", np.round((a, b, c), 3), "thickness", round(-thick, 3))
        LID[hatch] = (lambda x, z, a=a, b=b, c=c: a * x + b * z + c,
                      lambda x, z, a=a, b=b, c=c, t=thick: a * x + b * z + c + t)


# ------------------------------------------------------------------ what shows outside

def source_files(work):
    out = {}
    os.makedirs(work, exist_ok=True)
    for name, rel in (("source.glb", "models/ground/t90/t90.glb"), ("paint.png", "textures/ground/t90/t90.png")):
        path = os.path.join(work, name)
        data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{rel}"], check=True, capture_output=True).stdout
        with open(path, "wb") as f:
            f.write(data)
        out[name] = path
    return out


OUTER = []
SPLITS = []                    # outer triangles to cut up: [{p, keep: [polygons], hide: [polygons]}]
CUT_R = RING_R / math.cos(math.pi / 16) + 0.001
RIB_X = 1.062                 # belly ribs run through the hull: what lies inside this is no longer drawn
RING_TOP = 1.455


def hidden_parts(pts, node="body"):
    """Armour standing inside the crew space, in the source model: the belly ribs' middle stretch and the plate over the
    turret ring. -> (kept polygons, hidden polygons) or None for any other triangle. Hidden ones stay hit surfaces."""
    pts = [v3(p) for p in pts]
    y = [p[1] for p in pts]
    x = [p[0] for p in pts]
    ok = lambda q: len(q) >= 3 and np.linalg.norm(newell(q)) > 1e-7
    if node == "turret":
        # underside plates dipping into the ring's opening, over the hull crew's heads
        if min(y) > 1.40 and max(y) < 1.43 and abs(normals_of(pts)[1]) > 0.99:
            return cut_ring(pts, CUT_R)
        return None
    if min(y) > RING_TOP and max(y) < 1.47 and max(abs(v) for v in x) < 1.2:
        return [], [pts]
    if min(y) > 1.275 and max(y) < 1.285 and abs(normals_of(pts)[1]) > 0.99:
        return cut_ring(pts, CUT_R)
    if max(y) < 0.63 and max(x) > 1.15 and min(x) < -1.15 and max(y) > 0.3:
        left = keep(pts, lambda p: p[0] - RIB_X)
        right = keep(pts, lambda p: -RIB_X - p[0])
        mid = keep(keep(pts, lambda p: RIB_X - p[0]), lambda p: p[0] + RIB_X)
        return [q for q in (left, right) if ok(q)], [q for q in (mid,) if ok(q)]
    return None


def cut_ring(pts, radius):
    """A flat plate less the sixteen-sided prism round the turret axis -> (outside polygons, [inside polygon]) or None
    where it does not reach in."""
    ok = lambda q: len(q) >= 3 and np.linalg.norm(newell(q)) > 1e-7
    if min(math.hypot(p[0] - AXIS[0], p[2] - AXIS[1]) for p in pts) > radius + 0.3:
        return None
    inside = pts
    for k in range(16):
        x0, z0, x1, z1 = (AXIS[0] + radius * math.cos(2 * math.pi * k / 16), AXIS[1] + radius * math.sin(2 * math.pi * k / 16),
                          AXIS[0] + radius * math.cos(2 * math.pi * (k + 1) / 16), AXIS[1] + radius * math.sin(2 * math.pi * (k + 1) / 16))
        i, j = (z1 - z0), -(x1 - x0)
        inside = clip(inside, i, j, -(i * x0 + j * z0), False)
        if len(inside) < 3:
            return None
    if not ok(inside):
        return None
    return [q for q in punch(pts, AXIS, radius, 16) if ok(q)], [inside]


def exterior(doc, blob, worlds):
    """Of the old armour copies (body_back, turret_back) only what shows from outside is kept, as exterior paint; the new
    shells likewise get exterior paint on their backs wherever a gap in the armour lets them be seen."""
    solid = []
    SPLITS.clear()
    for name in ("body", "turret"):
        for pts, uv, mat in triangles(doc, blob, worlds, name):
            h = hidden_parts(pts, name)
            if h is None:
                solid.append(pts)
            else:
                solid += [np.array((q[0], q[k], q[k + 1])) for q in h[0] for k in range(1, len(q) - 1)]
                SPLITS.append({"node": name, "p": pts.tolist(), "keep": [[list(map(float, p)) for p in q] for q in h[0]],
                               "hide": [[list(map(float, p)) for p in q] for q in h[1]]})
    for name in ("cannon", "driver_hatch_lid", "commander_hatch_lid", "gunner_hatch_lid"):
        solid += [t[0] for t in triangles(doc, blob, worlds, name)]
    for q in ring_skirt():
        solid += [np.array((q[0], q[1], q[2])), np.array((q[0], q[2], q[3]))]
    closed = bvh(solid)

    def showing(p, n):
        """The side of p facing along n can be seen from outside the tank."""
        o = Vector(p + n * 0.004)
        if sum(Vector(n).dot(d) > 0.1 and closed.ray_cast(o, d)[0] is None for d in DIRS) >= 2:
            return True
        e1, e2 = frame_from(n)
        grazing = (Vector(norm(e1 * math.cos(a) + e2 * math.sin(a) + n * up)) for up in (0.04, 0.13)
                   for a in np.linspace(0, 2 * math.pi, 33)[:-1])
        return sum(closed.ray_cast(o, d)[0] is None for d in grazing) >= 1

    def shows(poly, n):
        c = sum(poly) / len(poly)
        probes = [c] + [c * 0.12 + q * 0.88 for q in poly] + [sum([poly[0], poly[k], poly[k + 1]]) / 3
                                                              for k in range(1, len(poly) - 1)]
        probes += [(poly[k] + poly[(k + 1) % len(poly)]) / 2 * 0.9 + c * 0.1 for k in range(len(poly))]
        if area_of(poly) > 0.05:
            probes += [(p + q) / 2 for p in probes[:len(poly) + 1] for q in probes[-len(poly):]]
        return any(showing(p, n) for p in probes)

    def hand_out(name, poly):
        OUTER.append({"node": name, "p": [list(map(float, p)) for p in poly]})

    OUTER.clear()
    for name, back, shell in (("body", "body_back", "interior_hull"), ("turret", "turret_back", "interior_turret")):
        before = len(OUTER)
        for pts, uv, mat in triangles(doc, blob, worlds, back):
            if np.linalg.norm(np.cross(pts[1] - pts[0], pts[2] - pts[0])) < 2e-5:
                continue
            h = hidden_parts(pts, name)
            for poly in ([[v3(p) for p in pts]] if h is None else h[0]):
                if shows(poly, normals_of(poly)):
                    hand_out(name, poly)
        old = len(OUTER) - before
        for poly in list(K.NODES[back]):
            if np.linalg.norm(newell(poly["p"])) < 1e-6:
                continue
            asm_ = K.PARTS[poly["c"]]["asm"]
            if asm_ in ("shell_ring", "shell_hatchwell", "shell_collars"):
                continue
            n = -normals_of(list(poly["p"]))
            shown = [v3(p) for p in poly["p"]][::-1]
            parts_ = [shown]
            if asm_ == "shell_ceiling":
                parts_ = punch(shown, AXIS, 1.1, 24)
            for part in parts_:
                if len(part) >= 3 and np.linalg.norm(newell(part)) > 1e-6 and shows(part, n):
                    hand_out(name, [p + n * 0.0015 for p in part])
        print("exterior %s: %d faces of old backing, %d of new shell backs" % (name, old, len(OUTER) - before - old))


def ring_skirt():
    """Quads closing the slot under the turret ring's collar, round its eight sides, front toward outside."""
    ring = [(0.0, -0.87), (0.81, -0.54), (1.14, 0.27), (0.81, 1.08), (0.0, 1.41), (-0.81, 1.08), (-1.14, 0.27), (-0.81, -0.54)]
    out = []
    for k, (x0, z0) in enumerate(ring):
        x1, z1 = ring[(k + 1) % len(ring)]
        q = [v3((x0, 1.274, z0)), v3((x1, 1.274, z1)), v3((x1, 1.319, z1)), v3((x0, 1.319, z0))]
        n = newell(q)
        if np.dot(n, v3(((x0 + x1) / 2, 0, (z0 + z1) / 2 - 0.27))) < 0:
            q = q[::-1]
        out.append(q)
    return out


# ------------------------------------------------------------------ main

FRAMES = {"interior_hull": 0, "body_back": 0, "interior_turret": 1, "turret_back": 1, "interior_screens": 1}


def build(work):
    files = source_files(work)
    doc, blob = K.read_glb(files["source.glb"])
    worlds = world_matrices(doc)
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    K.FRAME_OF.update(FRAMES)
    for key in ("turret", "body"):
        ARMOUR[key] = bvh([t[0] for t in triangles(doc, blob, worlds, key)])
    lid_planes(doc, blob, worlds)
    rim = {tuple(np.round(p, 4)): p for t in triangles(doc, blob, worlds, "driver_hatch_lid_in") for p in t[0]}
    rim = [p for p in rim.values() if math.hypot(p[0] + 0.029, p[2] - 1.666) > 0.08]

    hull(rim)
    turret()
    breech()
    quads = []
    for name, case in (("screen_gunner_sight", (60, 66, 56)), ("screen_commander_sight", (74, 80, 66))):
        corner = {}
        for pts, uv, _ in triangles(doc, blob, worlds, name):
            for p, t in zip(pts, uv):
                corner[(round(t[0]), round(t[1]))] = p
        quads.append((name, (corner[(0, 0)], corner[(1, 0)], corner[(1, 1)], corner[(0, 1)]), case))
    screens(quads)
    lids(doc, blob, worlds, rim)
    exterior(doc, blob, worlds)
    return doc, blob


def export(work):
    for q in K.ISLANDS:
        q["paint"]["d"] = [k for k in q["paint"]["d"] if k[0] not in ("text", "sticker")]
    full = K.extents()
    K.cull_buried()
    scale, placed, bounds, alias, polys_of = K.layout(full)
    print("texels per metre %.0f, %d texture patches for %d faces" % (scale, len(placed), sum(map(len, K.NODES.values()))))
    arrays = {}
    shared = set(alias.values())
    islands = {i: {"rect": list(placed[i][:4]), "scale": placed[i][4], "turned": placed[i][5], "bounds": list(bounds[i]),
                   "paint": K.ISLANDS[i]["paint"], "shared": i in shared,
                   "polys": [[[round(a, 2) for a in K.to_pixels(i, q, placed, bounds)] for q in poly] for poly in polys_of[i]]}
               for i in placed}
    counts = {}
    for name, polys in K.NODES.items():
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
    print("backing handed to the exterior paint:", len(OUTER), "faces")
    with open(os.path.join(work, "outer.json"), "w") as f:
        json.dump({"backing": OUTER, "split": SPLITS, "skirt": [[list(map(float, p)) for p in q] for q in ring_skirt()]}, f)
    with open(os.path.join(work, "parts.json"), "w") as f:
        json.dump(K.PARTS, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": list(islands.values())}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays)


def main(work):
    build(work)
    export(work)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "t90_interior"))

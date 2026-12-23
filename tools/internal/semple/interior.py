"""Bob Semple crew space.

    blender -b --factory-startup --python tools/internal/semple/interior.py -- <work dir>     after outer.py

Documented: 8 crew (6 gunners, driver, gears man), D8 engine inside, front gunner prone on a mattress on it, stop to change gear.
Everything else = estimate, no interior photograph.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import interior_m113 as M  # noqa: E402
from interior_m113 import K, plate, wall_x, wall_z, quad  # noqa: E402
from interior_m1a2 import (R, asm, bolts, box, corners, cyl, dial, disc, edgebolts, face, lamp, paint, panel,  # noqa: E402
                           ring_plate, rot, tube, v3)

CREAM = (178, 175, 156)
OXIDE = (124, 66, 50)
WOOD = (142, 110, 72)
WOODD = (112, 84, 54)
YELLOW = (190, 146, 50)
YELLOWD = (150, 114, 42)
STEEL = (106, 106, 102)
GUN = (46, 47, 48)
IRON = (74, 68, 62)
TICKING = (192, 182, 156)
LEATHER = (82, 54, 36)
OLIVE = (86, 90, 58)
INK = (30, 28, 24)
LIGHT = (226, 222, 204)
RED = (160, 40, 30)

CREAMP, OXIDEP, WOODP, WOODDP = (paint(c, "paint") for c in (CREAM, OXIDE, WOOD, WOODD))
YELP, YELDP = paint(YELLOW, "paint"), paint(YELLOWD, "paint")
STEELP, GUNP, IRONP = (paint(c, "metal") for c in (STEEL, GUN, IRON))
LEATHERP, OLIVEP, REDP = paint(LEATHER, "vinyl"), paint(OLIVE, "paint"), paint(RED, "paint")
RUBBERP = paint((30, 29, 27), "rubber")

FLOOR, LEDGE, ROOF, STEP = 1.045, 1.405, 2.76, 1.87
TUB, SIDE, REAR = 0.785, 1.255, -2.045
MAIN, LANE, FRONT, BAY = 1.0, 1.435, 1.69, 1.71
LANE_X, BAY_X = 0.68, 0.33
FLANK = {1: 0.885, -1: -0.775}
RING = (0.0, -0.66)
N = "interior"


def sheet(d=(), pitch=0.2):
    return paint(CREAM, "paint", [edgebolts(0.03, pitch, 0.008), *d], density=0.8)


def shell():
    asm("shell")
    n = N
    plate(n, FLOOR, -TUB, TUB, REAR, FRONT, paint((78, 74, 66), "metal"))
    for s in (1, -1):
        a, b = s * TUB, s * SIDE
        wall_x(n, a, [(REAR, FLOOR), (FRONT, FLOOR), (FRONT, LEDGE), (REAR, LEDGE)], sheet(), 0)
        plate(n, LEDGE, min(a, b), max(a, b), REAR, FRONT, sheet())
        for z0, z1 in ((REAR, -0.45), (-0.45, MAIN)):
            wall_x(n, b, [(z0, LEDGE), (z1, LEDGE), (z1, ROOF), (z0, ROOF)], sheet(), 0)
        wall_x(n, b, [(MAIN, LEDGE), (FRONT, LEDGE), (FRONT, STEP), (LANE, STEP), (MAIN, STEP)], sheet(), 0)
        wall_x(n, b, [(MAIN, STEP), (LANE, STEP), (LANE, ROOF), (MAIN, ROOF)], sheet(), 0)
        c = s * LANE_X
        # bay flank follows the skin's diagonal
        near, far = s * 0.69, FLANK[s]
        quad(n, [(near, STEP, MAIN), (far, STEP, LANE), (far, ROOF, LANE), (near, ROOF, MAIN)], sheet(), (s * 1.0, 2.3, 1.2))
        quad(n, [(near, ROOF, MAIN), (b, ROOF, MAIN), (b, ROOF, LANE), (far, ROOF, LANE)], sheet(), (s * 1.0, 1.5, 1.2))
        plate(n, STEP, min(c, b), max(c, b), LANE, FRONT, sheet(), up=False)
        e = s * BAY_X
        wall_x(n, e, [(MAIN, STEP), (BAY, STEP), (BAY, ROOF), (MAIN, ROOF)], sheet(), 0)
        plate(n, STEP, min(e, c), max(e, c), MAIN, FRONT, sheet(), up=False)
        wall_z(n, MAIN, [(e, STEP), (near, STEP), (near, ROOF), (e, ROOF)], sheet(), 0)
    plate(n, ROOF, -BAY_X, BAY_X, MAIN, BAY, sheet(), up=False)
    wall_z(n, BAY, [(-BAY_X, STEP), (BAY_X, STEP), (BAY_X, ROOF), (-BAY_X, ROOF)], sheet(), 0)
    plate(n, STEP, -BAY_X, BAY_X, FRONT, BAY, CREAMP)
    wall_z(n, FRONT, [(-SIDE, LEDGE), (SIDE, LEDGE), (SIDE, STEP), (-SIDE, STEP)], sheet(), 0)
    wall_z(n, FRONT, [(-TUB, FLOOR), (TUB, FLOOR), (TUB, LEDGE), (-TUB, LEDGE)], sheet(), 0)
    # lane fronts, port one round the shutter
    wall_z(n, LANE, [(-SIDE, STEP), (FLANK[-1], STEP), (FLANK[-1], ROOF), (-SIDE, ROOF)], sheet(), 0)
    holed(LANE, (FLANK[1], SIDE, STEP, ROOF), (0.885, 1.225, 2.375, 2.715), 0)
    (x0, x1, y0, y1) = (0.885, 1.225, 2.375, 2.715)
    z = lambda y: 1.627 - (y - 2.32) * 0.268
    for x, to in ((x0, 9), (x1, -9)):
        quad(n, [(x, y0, LANE), (x, y0, z(y0)), (x, y1, z(y1)), (x, y1, LANE)], IRONP, (to, 2.5, 1.5))
    for y, to in ((y0, 9), (y1, -9)):
        quad(n, [(x0, y, LANE), (x1, y, LANE), (x1, y, z(y)), (x0, y, z(y))], IRONP, (1, to, 1.5))
    # rear wall round the hatch
    door = (-0.420, 0.382, 1.410, 2.070)
    wall_z(n, REAR, [(-TUB, FLOOR), (TUB, FLOOR), (TUB, LEDGE), (-TUB, LEDGE)], sheet(), 0)
    holed(REAR, (-SIDE, SIDE, LEDGE, ROOF), door, 0)
    for x, to in ((door[0], 9), (door[1], -9)):
        wall_x(n, x, [(REAR, door[2]), (-2.070, door[2]), (-2.070, door[3]), (REAR, door[3])], IRONP, to)
    for y, up in ((door[2], True), (door[3], False)):
        plate(n, y, door[0], door[1], -2.070, REAR, IRONP, up=up)
    # roof round the turret ring
    outline = [v3(p) for p in ((-SIDE, ROOF, REAR), (SIDE, ROOF, REAR), (SIDE, ROOF, MAIN), (-SIDE, ROOF, MAIN))]
    ring_plate(n, RING, lambda a: 0.59, [(p[0], p[2]) for p in outline], ROOF,
               paint(CREAM, "paint", density=0.7), up=False)
    cyl(n, (0, ROOF - 0.004, RING[1]), (0, 2.80, RING[1]), 0.593, IRONP, n=24, caps=False, inward=True)


def holed(z, outer, hole, face_to):
    (x0, x1, y0, y1), (a0, a1, b0, b1) = outer, hole
    for p in ((x0, a0, y0, y1), (a1, x1, y0, y1), (a0, a1, y0, b0), (a0, a1, b1, y1)):
        if p[1] - p[0] > 1e-3 and p[3] - p[2] > 1e-3:
            wall_z(N, z, [(p[0], p[2]), (p[1], p[2]), (p[1], p[3]), (p[0], p[3])], sheet(), face_to)


def frame():
    """Angle-iron box framework the plates hang on."""
    asm("frame")
    for s in (1, -1):
        for z in (REAR + 0.03, -1.02, 0.18, 0.93):
            box(N, (s * (SIDE - 0.022), (LEDGE + ROOF) / 2, z), (0.044, ROOF - LEDGE, 0.05), OXIDEP)
        box(N, (s * (SIDE - 0.024), LEDGE + 0.024, -0.3), (0.046, 0.046, 3.4), OXIDEP)
        box(N, (s * (SIDE - 0.024), ROOF - 0.024, -0.55), (0.046, 0.046, 2.9), OXIDEP)
        box(N, (s * TUB, LEDGE + 0.004, -0.2), (0.05, 0.03, 3.6), OXIDEP)
        for z in (-1.30, -0.47, 0.50):
            asm("vision_shutters")
            box(N, (s * (SIDE - 0.010), 2.59, z), (0.020, 0.21, 0.24), STEELP,
                faces={"-x" if s > 0 else "+x": paint(STEEL, "metal", [corners(0.025, 0.008), R(0, 0, 0.12, 0.02, INK)])})
            tube(N, [(s * (SIDE - 0.02), 2.52, z - 0.05), (s * (SIDE - 0.05), 2.52, z - 0.05), (s * (SIDE - 0.05), 2.52, z + 0.05),
                     (s * (SIDE - 0.02), 2.52, z + 0.05)], 0.008, GUNP)
            asm("frame")
    for z in (-1.46, 0.12, 0.86):
        box(N, (0, ROOF - 0.022, z), (2 * SIDE - 0.09, 0.044, 0.05), OXIDEP)
    for x in (-0.445, 0.407):
        box(N, (x, 1.74, REAR + 0.02), (0.045, 0.75, 0.04), OXIDEP)
    asm("hatch_pull")
    box(N, (0.49, 1.80, REAR + 0.012), (0.06, 0.16, 0.024), IRONP)
    tube(N, [(0.49, 1.75, REAR + 0.02), (0.49, 1.75, REAR + 0.07), (0.49, 1.85, REAR + 0.07), (0.49, 1.85, REAR + 0.02)], 0.011, REDP)
    asm("rear_slot")
    box(N, (-0.2, 2.63, -2.015), (0.20, 0.26, 0.07), IRONP)
    asm("lamps")
    for x, z in ((0.72, -1.30), (-0.72, 0.52)):
        cyl(N, (x, ROOF, z), (x, ROOF - 0.03, z), 0.055, IRONP, n=10)
        cyl(N, (x, ROOF - 0.03, z), (x, ROOF - 0.075, z), 0.042, paint((236, 220, 170), "paint"), n=9, r1=0.026)


def planks():
    asm("planks")
    for k in range(8):
        x = -0.684 + k * 0.1955
        lane = abs(x) > 0.36
        box(N, (x, FLOOR + 0.011, (REAR + (1.55 if lane else 0.42)) / 2), (0.186, 0.022, (1.55 if lane else 0.42) - REAR - 0.02),
            WOODP if k % 2 else WOODDP, skip=("-y",))


def engine():
    """D13000: six upright cylinders under three heads, radiator forward, starting engine to port."""
    n = N
    asm("engine_block")
    box(n, (0, 1.16, 1.06), (0.46, 0.22, 1.12), YELDP, ch=0.03)
    box(n, (0, 1.44, 1.06), (0.32, 0.38, 1.08), YELP, faces={s: paint(YELLOW, "paint", [
        panel(-0.35, -0.04, 0.26, 0.20), panel(0, -0.04, 0.26, 0.20), panel(0.35, -0.04, 0.26, 0.20), edgebolts(0.025, 0.12, 0.009)])
        for s in ("+x", "-x")})
    for z in (0.70, 1.06, 1.42):
        box(n, (0, 1.685, z), (0.30, 0.11, 0.33), YELP, ch=0.024)
        box(n, (0, 1.765, z), (0.18, 0.055, 0.26), YELDP)
        for dz in (-0.12, 0.12):
            for x in (-0.12, 0.12):
                cyl(n, (x, 1.735, z + dz), (x, 1.76, z + dz), 0.013, STEELP, n=6)
    cyl(n, (0, 1.36, 0.46), (0, 1.36, 0.53), 0.30, YELDP, n=16, cap0=paint(YELLOWD, "paint", [
        ["ring", 0, 0, 0.22, 0.012, list(INK)], bolts([(0.26 * math.cos(a), 0.26 * math.sin(a)) for a in np.linspace(0, 6.283, 13)[:-1]], 0.011)]))
    asm("radiator")
    box(n, (0, 1.45, 1.645), (0.70, 0.80, 0.07), YELP, faces={"-z": paint(IRON, "metal", [["mesh", 0, 0, 0.58, 0.70, 0.022]])})
    cyl(n, (0, 1.42, 1.56), (0, 1.42, 1.60), 0.06, STEELP, n=8)
    for a in range(4):
        box(n, (0.13 * math.cos(a * math.pi / 2 + .4), 1.42 + 0.13 * math.sin(a * math.pi / 2 + .4), 1.585), (0.24, 0.075, 0.012), IRONP,
            r=rot(0, 0, math.degrees(a * math.pi / 2 + .4)))
    asm("manifolds")
    tube(n, [(-0.225, 1.60, 0.56), (-0.225, 1.60, 1.55)], 0.042, paint((96, 62, 44), "metal"))
    for z in (0.62, 0.78, 0.98, 1.14, 1.34, 1.50):
        tube(n, [(-0.15, 1.60, z), (-0.225, 1.60, z)], 0.028, paint((96, 62, 44), "metal"))
    tube(n, [(-0.225, 1.60, 1.45), (-0.30, 1.70, 1.52), (-0.30, 1.86, 1.56)], 0.04, paint((96, 62, 44), "metal"))
    asm("injection")
    box(n, (0.215, 1.42, 1.12), (0.10, 0.13, 0.52), STEELP)
    for k in range(6):
        z = 0.92 + k * 0.08
        cyl(n, (0.215, 1.485, z), (0.215, 1.53, z), 0.014, GUNP, n=6)
        tube(n, [(0.215, 1.53, z), (0.20, 1.63, z), (0.13, 1.71, 0.64 + k * 0.165)], 0.006, STEELP)
    asm("starting_engine")
    box(n, (0.24, 1.36, 0.68), (0.17, 0.20, 0.20), YELDP, ch=0.024)
    for z in (0.63, 0.73):
        cyl(n, (0.24, 1.46, z), (0.24, 1.60, z), 0.040, IRONP, n=8)
    cyl(n, (0.325, 1.36, 0.68), (0.352, 1.36, 0.68), 0.085, STEELP, n=12)
    asm("platform")
    for x in (-0.295, 0.295):
        for z in (0.50, 1.585):
            box(n, (x, (FLOOR + 1.875) / 2, z), (0.045, 1.875 - FLOOR, 0.045), OXIDEP)
        box(n, (x, 1.860, 0.76), (0.045, 0.045, 1.72), OXIDEP)
    for k in range(4):
        box(n, (-0.2475 + k * 0.165, 1.894, 0.76), (0.158, 0.024, 1.76), WOODP if k % 2 else WOODDP)
    asm("mattress")
    stripes = [R(u, 0, 0.010, 1.7, (88, 98, 122)) for u in np.arange(-0.25, 0.26, 0.0625)]
    across = [R(0, v, 0.6, 0.010, (88, 98, 122)) for v in (-0.03, 0.0, 0.03)]
    box(n, (0, 1.966, 0.76), (0.60, 0.115, 1.70), paint(TICKING, "canvas", across), ch=0.026,
        faces={"+y": paint(TICKING, "canvas", stripes)})
    box(n, (0, 2.025, 1.50), (0.46, 0.06, 0.18), paint(TICKING, "canvas", [R(u, 0, 0.010, 0.2, (88, 98, 122)) for u in np.arange(-0.2, 0.21, 0.05)]),
        ch=0.022)


def seat(name, x, z, yaw, back=True):
    asm(name)
    m = rot(yaw)
    at = lambda p: v3((x, 0, z)) + m @ v3(p)
    box(N, at((0, 1.385, 0.04)), (0.36, 0.06, 0.36), LEATHERP, r=m, ch=0.024)
    box(N, at((0, 1.347, 0.04)), (0.38, 0.018, 0.38), IRONP, r=m)
    cyl(N, at((0, FLOOR + 0.02, 0.04)), at((0, 1.340, 0.04)), 0.028, IRONP, n=8)
    cyl(N, at((0, FLOOR + 0.022, 0.04)), at((0, FLOOR + 0.036, 0.04)), 0.11, IRONP, n=10)
    if back:
        box(N, at((0, 1.62, -0.17)), (0.34, 0.20, 0.045), LEATHERP, r=m, ch=0.024)
        for s in (-1, 1):
            tube(N, [at((s * 0.13, 1.31, -0.12)), at((s * 0.13, 1.37, -0.19)), at((s * 0.13, 1.66, -0.198))], 0.011, IRONP)


def lever(foot, top, spec=IRONP, knob=RUBBERP):
    tube(N, [foot, top], 0.013, spec)
    d = np.subtract(top, foot) / np.linalg.norm(np.subtract(top, foot))
    cyl(N, tuple(top), tuple(np.add(top, d * 0.07)), 0.021, knob, n=8)


def driver():
    seat("driver_seat", 0.60, 0.62, 0)
    asm("steering_levers")
    for x in (0.50, 0.64):
        lever((x, FLOOR + 0.02, 1.16), (x, 1.80, 1.02))
        box(N, (x, FLOOR + 0.045, 1.16), (0.05, 0.05, 0.10), IRONP)
    for x in (0.46, 0.69):
        box(N, (x, 1.21, 1.28), (0.085, 0.10, 0.018), STEELP, r=rot(0, 30, 0),
            faces={"-z": paint(STEEL, "metal", [["tread", 0, 0, 0.07, 0.08]])})
        tube(N, [(x, 1.20, 1.29), (x, FLOOR + 0.02, 1.36)], 0.012, IRONP)
    asm("instruments")
    gauges = paint(YELLOW, "paint", [dial(-0.10, 0.03, 0.040, 0.6), dial(0.0, 0.03, 0.040, 0.3), dial(0.10, 0.03, 0.040, 0.75),
                                     corners(0.014, 0.006)], density=1.8, unique=True)
    box(N, (0.505, 2.06, MAIN - 0.022), (0.32, 0.15, 0.044), YELDP, faces={"-z": gauges})
    asm("throttle")
    box(N, (SIDE - 0.02, 1.98, 0.80), (0.03, 0.09, 0.18), IRONP)
    lever((SIDE - 0.04, 1.97, 0.78), (SIDE - 0.09, 2.10, 0.72), STEELP, REDP)
    # clutch rod back to the tractor's own station
    tube(N, [(0.42, 1.13, 1.16), (0.42, 1.13, 0.30), (0.26, 1.17, 0.24)], 0.012, STEELP)


def gears():
    seat("gears_seat", -0.05, -0.36, 0, back=False)
    asm("gearbox")
    box(N, (0, 1.14, 0.25), (0.52, 0.16, 0.30), YELDP, ch=0.025, faces={"+y": paint(YELLOWD, "paint", [
        R(-0.10, 0, 0.012, 0.16, INK), R(0.0, 0, 0.012, 0.16, INK), R(-0.05, 0, 0.10, 0.012, INK), corners(0.03, 0.011)])})
    lever((-0.10, 1.215, 0.24), (-0.15, 1.74, 0.10), STEELP)
    lever((0.02, 1.215, 0.24), (0.05, 1.68, 0.12), STEELP)
    lever((0.19, 1.215, 0.27), (0.24, 1.84, 0.13), IRONP, REDP)


def crate(c, s, yaw=0):
    lid = paint(WOOD, "paint", [R(0, 0, s[0], 0.006, WOODD), corners(0.02, 0.006)])
    front = paint(WOOD, "paint", [R(0, s[1] * 0.36, s[0], 0.006, WOODD)], density=1.3)
    box(N, c, s, WOODP, r=rot(yaw), faces={"+y": lid, "+z": front, "-z": front})


def magazines(x, z, count, s):
    """Bren magazines on end in a tray."""
    box(N, (x, LEDGE + 0.03, z), (0.16, 0.05, 0.05 * count + 0.05), OLIVEP)
    for k in range(count):
        at = z + (k - (count - 1) / 2) * 0.05
        box(N, (x, LEDGE + 0.13, at), (0.085, 0.17, 0.030), GUNP)
        box(N, (x + s * 0.012, LEDGE + 0.24, at), (0.080, 0.07, 0.030), GUNP, r=rot(0, 0, -s * 14))


def stowage():
    asm("turret_stand")
    crate((0, (FLOOR + 0.022 + 1.44) / 2, RING[1]), (0.46, 1.44 - FLOOR - 0.022, 0.40))
    asm("fuel_tank")
    front = paint(YELLOW, "paint", [edgebolts(0.02, 0.11, 0.007)])
    box(N, (-1.05, 1.665, -1.50), (0.36, 0.48, 0.88), YELP, ch=0.03, faces={"+x": front})
    cyl(N, (-1.05, 1.905, -1.25), (-1.05, 1.945, -1.25), 0.05, IRONP, n=10)
    for z in (-1.78, -1.22):
        box(N, (-1.05, 1.665, z), (0.374, 0.494, 0.03), IRONP)
    tube(N, [(-0.88, 1.46, -1.10), (-0.83, 1.43, -0.9), (-0.83, 1.43, 0.45), (-0.40, 1.30, 0.62), (-0.18, 1.40, 0.70)], 0.010, STEELP)
    asm("ammunition")
    crate((1.06, 1.51, -1.72), (0.34, 0.20, 0.44), 90)
    crate((1.06, 1.71, -1.72), (0.34, 0.19, 0.44), 90)
    crate((1.06, 1.51, -1.22), (0.34, 0.20, 0.36), 90)
    for s, z, c in ((1, -0.72, 7), (1, 0.40, 6), (-1, -0.28, 6), (-1, 0.55, 7)):
        magazines(s * 1.09, z, c, -s)
    asm("extinguisher")
    cyl(N, (-1.17, 1.44, 1.18), (-1.17, 1.78, 1.18), 0.055, paint((168, 124, 58), "metal", []), n=10)
    cyl(N, (-1.17, 1.78, 1.18), (-1.17, 1.83, 1.18), 0.022, IRONP, n=7)
    asm("haversacks")
    for z in (-1.70, 0.62):
        box(N, (1.16 if z > 0 else -1.18, 2.24, z), (0.10, 0.24, 0.27), paint((140, 128, 88), "canvas", [R(0, 0.03, 0.25, 0.010, (92, 82, 54))]), ch=0.024)
    asm("tools")
    tube(N, [(1.225, 2.05, -1.95), (1.225, 2.05, -1.15)], 0.017, WOODP)
    box(N, (1.215, 2.05, -1.17), (0.03, 0.16, 0.11), IRONP)


def mounts():
    """Ball-mount backing plates."""
    asm("ball_mounts")
    plateau = paint(IRON, "metal", [bolts([(0.135 * math.cos(a), 0.135 * math.sin(a)) for a in np.linspace(0, 6.283, 9)[:-1]], 0.011),
                                    ["ring", 0, 0, 0.09, 0.012, list(INK)]])
    for at, d in (((0, 2.41, BAY), (0, 0, -1)), ((-1.01, 2.32, LANE), (0, 0, -1)), ((-SIDE, 2.15, -0.74), (1, 0, 0)),
                  ((SIDE, 2.15, -0.10), (-1, 0, 0)), ((0.25, 2.32, REAR), (0, 0, 1))):
        a, d = v3(at), v3(d)
        cyl(N, a, a + d * 0.022, 0.165, IRONP, n=14, cap1=plateau)
        cyl(N, a + d * 0.022, a + d * 0.05, 0.085, GUNP, n=12, r1=0.055)


def bren(node, at, d, length):
    asm(node)
    at, d = v3(at), v3(d)
    m = np.column_stack([np.cross((0, 1, 0), d), (0, 1, 0), d])
    p = lambda x, y, z: at + m @ v3((x, y, z))
    wood = paint(LEATHER, "paint")
    cyl(node, p(0, 0, 0.0), p(0, 0, -length + 0.42), 0.016, GUNP, n=8)
    box(node, p(0, -0.012, -length + 0.32), (0.042, 0.062, 0.26), GUNP, r=m)
    box(node, p(0, 0.012, -length + 0.36), (0.034, 0.030, 0.10), STEELP, r=m)
    # top magazine, curved forward
    for k in range(4):
        box(node, p(0, 0.055 + k * 0.042, -length + 0.365 + 0.0045 * k * k), (0.028, 0.050, 0.078), GUNP, r=m @ rot(0, 4 + 7 * k, 0))
    box(node, p(0, -0.085, -length + 0.235), (0.030, 0.095, 0.042), wood, r=m @ rot(0, 14, 0))
    box(node, p(0, -0.055, -length + 0.285), (0.010, 0.030, 0.055), GUNP, r=m)
    box(node, p(0, -0.030, -length + 0.10), (0.036, 0.095, 0.20), wood, r=m, ch=0.0)
    box(node, p(0, -0.034, -length + 0.004), (0.038, 0.115, 0.014), IRONP, r=m)
    tube(node, [p(-0.02, 0, -length + 0.42), p(-0.055, 0, -length + 0.42)], 0.008, STEELP)


def turret():
    n = "interior_turret"
    asm("turret")
    c = v3((0, 0, RING[1]))
    cyl(n, c + (0, 2.866, 0), c + (0, 3.374, 0), 0.700, sheet(pitch=0.25), n=22, r1=0.626, caps=False, inward=True)
    disc(n, c + (0, 3.374, 0), (0, -1, 0), 0.63, paint(CREAM, "paint", [["ring", 0, 0, 0.56, 0.010, [140, 136, 118]]]), n=22)
    disc(n, c + (0, 2.867, 0), (0, 1, 0), 0.705, IRONP, n=22, r_in=0.592)
    for k in range(4):
        a = math.radians(45 + 90 * k)
        lo, hi = (c + (math.sin(a) * r, y, math.cos(a) * r) for r, y in ((0.672, 2.87), (0.603, 3.37)))
        tube(n, [lo, hi], 0.022, OXIDEP)
    a = [math.radians(t) for t in (125, 150, 180, 210, 235)]
    tube(n, [c + (math.sin(t) * 0.60, 2.95, math.cos(t) * 0.60) for t in a], 0.013, STEELP)
    cyl(n, (0, 3.22, 0.0), (0, 3.22, -0.028), 0.14, IRONP, n=14)


def leaves():
    n = "rear_hatch_in"
    asm("hatch_lining")
    z = -2.0715
    wall_z(n, z, [(-0.414, 1.416), (0.376, 1.416), (0.376, 2.064), (-0.414, 2.064)],
           paint(CREAM, "paint", [panel(0, 0, 0.58, 0.44), edgebolts(0.03, 0.14, 0.008)]), 0)
    for y in (1.52, 1.96):
        box(n, (-0.02, y, z + 0.010), (0.74, 0.045, 0.020), OXIDEP)
    box(n, (0.24, 1.74, z + 0.018), (0.05, 0.13, 0.036), IRONP)
    tube(n, [(0.24, 1.74, z + 0.03), (0.24, 1.74, z + 0.06), (0.24, 1.86, z + 0.065)], 0.012, STEELP)
    tube(n, [(-0.10, 1.74, z + 0.022), (0.36, 1.74, z + 0.022)], 0.011, STEELP)
    n = "driver_shutter_in"
    asm("shutter_lining")
    at = lambda x, y, lift: (x, y, 1.627 - (y - 2.32) * 0.268 - lift)
    x0, x1, y0, y1 = 0.892, 1.218, 2.382, 2.708
    for a, b, lo, hi in ((x0, x1, y0, 2.50), (x0, x1, 2.58, y1), (x0, 0.955, 2.50, 2.58), (1.155, x1, 2.50, 2.58)):
        quad(n, [at(a, lo, 0), at(b, lo, 0), at(b, hi, 0), at(a, hi, 0)], CREAMP, (1, 2.5, 0))
    tube(n, [at(1.00, 2.655, 0), at(1.00, 2.655, 0.045), at(1.11, 2.655, 0.045), at(1.11, 2.655, 0)], 0.010, GUNP)


def build():
    shell()
    frame()
    planks()
    engine()
    driver()
    gears()
    for name, x, z, yaw in (("seat_front_b", -0.60, 0.78, 0), ("seat_side_l", -0.46, -0.74, -90), ("seat_side_r", 0.44, -0.10, 90),
                            ("seat_rear", 0.45, -1.32, 180)):
        seat(name, x, z, yaw, back=False)
    stowage()
    mounts()
    turret()
    leaves()
    for name, at, d, length in (("front_a", (0, 2.41, 2.06), (0, 0, 1), 0.66), ("front_b", (-1.01, 2.32, 1.76), (0, 0, 1), 0.66),
                                ("side_l", (-1.41, 2.15, -0.74), (-1, 0, 0), 0.62), ("side_r", (1.41, 2.15, -0.10), (1, 0, 0), 0.62),
                                ("rear", (0.25, 2.32, -2.18), (0, 0, -1), 0.62), ("turret", (0, 3.22, 0.03), (0, 0, 1), 0.54)):
        bren("bren_" + name, at, d, length)


M.build = build
M.source_files = lambda work: {}
M.FRAMES = {"interior": 0}

if __name__ == "__main__":
    M.main(os.path.abspath(sys.argv[sys.argv.index("--") + 1]))

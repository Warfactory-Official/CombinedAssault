"""The Nimitz's propulsion plant: two reactor compartments and two main machinery rooms, abaft the second deck.

Real ones sit deep in the hull; here the lower flat is a block above the waterline, because the world's water would
fill anything below it. Two levels: the lower flat (y 1) and a grated gallery round it level with the second deck
(y 4.4). In from berthing at the forward end, or down either hatch from the hangar.
"""
import math

import numpy as np

import model_nimitz as N
from model_nimitz import (ENGINE, ENGINE_BULKHEADS, ENGINE_HATCHES, ENGINE_Z, HANGAR, HANGAR_X, M, Mat, SECOND, SLAB,
                          bar, box, cut, cyl, decal, face, floor, guard, rail, solid, sphere, stairs, tube, v3, wall)
from model_nimitz_interior import DARK, G, I, STEEL, WALL, big, console, lamp, pipes, sign

NODE = "interior_engineering"
PLATE = Mat("engdeck")
GRATE = Mat("grate")
LAG = I("lagging")
W = 18.0
LOW, UP, TOP = ENGINE, SECOND, HANGAR - SLAB
Z0, Z1 = ENGINE_Z
GALLERY_X = 13.0
LANDING = 1.2
LOWER_STAIRS = ((-48.0, -52.05), (-68.0, -72.05), (-86.0, -90.05), (-104.0, -108.05))     # foot z, head z


def walks():
    """z ranges of the walks across the plant at gallery level."""
    out = [(Z1 - 2.6, Z1)]
    out += [(z - 2.0, z + 2.0) for z in ENGINE_BULKHEADS]
    out.append((Z0, Z0 + 5.2))
    return sorted(out)


def shell():
    floor(NODE, PLATE, "engine_floor", -W, W, Z0, Z1, LOW, thick=0.5)
    for s in (1, -1):
        face(NODE, WALL, [(s * W, LOW, Z0), (s * W, LOW, Z1), (s * W, TOP, Z1), (s * W, TOP, Z0)], (-s, 0, 0))
        face(NODE, DARK, [(s * HANGAR_X, TOP, Z0), (s * W, TOP, Z0), (s * W, TOP, Z1), (s * HANGAR_X, TOP, Z1)], (0, -1, 0))
        M.collide("engine_ceiling", (s * HANGAR_X, TOP, Z0), (s * W, HANGAR, Z1), world=False)
    face(NODE, WALL, [(-W, LOW, Z0), (W, LOW, Z0), (W, TOP, Z0), (-W, TOP, Z0)], (0, 0, 1))
    M.collide("engine_end", (-W, LOW, Z0 - 0.4), (W, TOP, Z0), world=False)
    # below the second deck's after bulkhead
    face(NODE, WALL, [(-W, LOW, Z1), (W, LOW, Z1), (W, UP, Z1), (-W, UP, Z1)], (0, 0, -1))
    M.collide("engine_end", (-W, LOW, Z1), (W, UP - 0.5, Z1 + 0.3), world=False)
    # the gallery: along both sides, and across at each end and bulkhead
    flats = []
    for s in (1, -1):
        flats.append((min(s * GALLERY_X, s * W), max(s * GALLERY_X, s * W), Z0, Z1))
    flats += [(-GALLERY_X, GALLERY_X, a, b) for a, b in walks()]
    for x0, x1, z0, z1 in flats:
        floor(NODE, GRATE, "engine_gallery", x0, x1, z0, z1, UP, thick=0.18, under=GRATE, rim=I("yellow"))
    spans = walks()
    edge = GALLERY_X + 0.05                            # posts stand wholly on the grating
    for (_, a), (b, _) in zip(spans, spans[1:]):
        # the open well between two walks: railed all round, with a gap where a stair comes up
        for s in (1, -1):
            gaps = sorted((min(h - LANDING * way, h + 0.45 * way), max(h - LANDING * way, h + 0.45 * way))
                          for f, h in LOWER_STAIRS if a <= h <= b for way in (math.copysign(1, f - h),))
            z = a
            for g0, g1 in gaps + [(b, b)]:
                if g0 - z > 0.3:
                    guard(NODE, I("yellow"), "engine_rail", (s * edge, z), (s * edge, g0), UP)
                z = g1
        for z in (a - 0.05, b + 0.05):
            guard(NODE, I("yellow"), "engine_rail", (-edge, z), (edge, z), UP)
    for s in (1, -1):
        for foot, head in LOWER_STAIRS:
            x0, x1 = min(s * 11.6, s * 13.0), max(s * 11.6, s * 13.0)
            stairs(NODE, "engine_stair", x0, x1, foot, head, LOW, UP, STEEL)
            # a landing past the top step, so walking straight on does not walk off the end
            end = head - LANDING * math.copysign(1, foot - head)
            floor(NODE, GRATE, "engine_gallery", x0, x1, min(head, end), max(head, end), UP, thick=0.18, under=GRATE,
                  rim=I("yellow"))
            guard(NODE, I("yellow"), "engine_rail", (x0, end), (x1, end), UP)
            inner = head - 0.12 * math.copysign(1, foot - head)
            guard(NODE, I("yellow"), "engine_rail", (s * 11.55, min(inner, end)), (s * 11.55, max(inner, end)), UP)
    for x0, x1, foot, head in ENGINE_HATCHES:
        stairs(NODE, "engine_hatch_stair", x0 + 0.04, x1 - 0.04, foot, head, UP, HANGAR, STEEL)
    for z in ENGINE_BULKHEADS:
        holes = []
        for s in (1, -1):
            holes.append((min(s * 14.8, s * 16.4), max(s * 14.8, s * 16.4), UP - 0.02, UP + 2.2))
            holes.append((min(s * 13.4, s * 14.9), max(s * 13.4, s * 14.9), LOW, LOW + 2.2))
        wall(NODE, "engine_bulkhead", "z", z, -W, W, LOW, TOP, thick=0.3, holes=holes, mat=WALL, blocks=holes,
             jamb=I("yellow"))
        for x0, x1, y0, y1 in holes:
            for x in (x0 - 0.08, x1 + 0.08):
                box(NODE, Mat("haz"), (x - 0.07, y0, z - 0.19), (x + 0.07, y1, z + 0.19))
    # services along the shell and light
    for s in (1, -1):
        for y, r, m in ((6.9, 0.16, LAG), (7.3, 0.09, I("red")), (3.75, 0.1, I("blue")), (3.45, 0.07, I("yellow"))):
            pipes(NODE, (s * 17.65, y, Z0 + 0.1), (s * 17.65, y, Z1 - 0.1), r, m, 6)
    for z in np.arange(Z0 + 3.5, Z1 - 1.0, 5.0):
        for x in (-15.5, -8.0, 0.0, 8.0, 15.5):
            lamp(NODE, x, TOP - 0.01, z, 0.5, 1.2)
        for s in (1, -1):
            lamp(NODE, s * 14.4, UP - 0.2, z + 1.3, 0.4, 1.0)


def panel_wall(s, z0, z1, y):
    """Gauge boards, switchgear and fire stations on a side wall."""
    x = s * (W - 0.02)
    z = z0 + 2.2
    k = 0
    while z < z1 - 1.8:
        if k % 4 == 3:
            decal(NODE, I("firebox"), (x, y + 1.35, z), (-s, 0, 0), 1.0, 1.0)
        elif k % 4 == 1:
            decal(NODE, I("status"), (x, y + 1.5, z), (-s, 0, 0), 2.4, 1.3)
        else:
            box(NODE, I("steel"), (x - s * 0.14, y + 0.75, z - 1.1), (x, y + 2.15, z + 1.1))
            decal(NODE, I("gauges"), (x - s * 0.14, y + 1.45, z), (-s, 0, 0), 2.1, 1.25)
        z += 3.1
        k += 1


def cabinets(s, z0, z1):
    """Switchgear under the gallery."""
    z = z0 + 2.4
    while z < z1 - 3.0:
        big(NODE, Mat("steel"), "switchgear", (s * 16.9, LOW, z), (s * W, LOW + 2.1, z + 2.2),
            mats={("-x" if s > 0 else "+x"): I("rack")})
        decal(NODE, G("green"), (s * 16.9, LOW + 1.93, z + 1.1), (-s, 0, 0), 0.5, 0.07, lift=0.012)
        z += 3.4


def motor_pump(x, z, y=LOW, colour="olive"):
    big(NODE, Mat("steel"), "pump_bed", (x - 0.55, y, z - 1.0), (x + 0.55, y + 0.22, z + 1.0))
    cyl(NODE, I(colour), (x, y + 0.7, z - 0.9), (x, y + 0.7, z + 0.15), 0.44, n=10)
    cyl(NODE, I("black"), (x, y + 0.7, z + 0.15), (x, y + 0.7, z + 0.35), 0.18, n=8)
    cyl(NODE, LAG, (x, y + 0.62, z + 0.35), (x, y + 0.62, z + 0.95), 0.4, n=10)
    cyl(NODE, LAG, (x, y + 0.9, z + 0.65), (x, y + 1.85, z + 0.65), 0.17, n=8)
    M.collide("pump", (x - 0.5, y, z - 0.95), (x + 0.5, y + 1.2, z + 1.0), world=False)


def valve(x, y, z, axis=(0, 0, 1)):
    a = v3(axis) / np.linalg.norm(axis)
    e1 = np.cross(a, (0, 1, 0) if abs(a[1]) < 0.9 else (1, 0, 0))
    e1 /= np.linalg.norm(e1)
    e2 = np.cross(a, e1)
    c = v3((x, y, z))
    ring = [c + (e1 * math.cos(t) + e2 * math.sin(t)) * 0.27 for t in np.linspace(0, 2 * math.pi, 11)]
    tube(NODE, I("red"), ring, 0.04, n=4)
    for k in (0, 3, 6):
        bar(NODE, I("red"), c, ring[k], 0.04)
    bar(NODE, STEEL, c, c - a * 0.35, 0.07)


def reactor(z):
    """A reactor: the shield tank with the vessel head and drive mechanisms, four steam generators and their pumps."""
    c = v3((0, LOW, z))
    cyl(NODE, LAG, c, c + (0, 2.0, 0), 4.2, n=8, caps=(False, True))
    M.collide("reactor_shield", (-3.9, LOW, z - 3.9), (3.9, LOW + 2.0, z + 3.9), world=False)
    for k in range(8):
        a = math.radians(45 * k + 22.5)
        out = v3((math.cos(a), 0, math.sin(a)))
        decal(NODE, I("radiation" if k % 2 == 0 else "hazard"), c + out * 3.88 + (0, 1.2 if k % 2 == 0 else 0.4, 0), out,
              1.0 if k % 2 == 0 else 2.4, 1.0 if k % 2 == 0 else 0.3, lift=0.02)
    ring = [c + (3.85 * math.cos(t), 2.0, 3.85 * math.sin(t)) for t in np.linspace(0, 2 * math.pi, 9)]
    rail(NODE, I("yellow"), ring, height=0.9, every=3.0)
    cyl(NODE, I("steel"), c + (0, 2.0, 0), c + (0, 2.45, 0), 2.3, n=20)
    for k in range(20):
        a = 2 * math.pi * k / 20
        p = c + (2.14 * math.cos(a), 2.45, 2.14 * math.sin(a))
        cyl(NODE, I("black"), p, p + (0, 0.28, 0), 0.11, n=6)
    sphere(NODE, LAG, c + (0, 2.45, 0), 1.95, n=18, m=5, low=0)
    for ix in range(-2, 3):
        for iz in range(-2, 3):
            if abs(ix) + abs(iz) > 3:
                continue
            p = c + (ix * 0.5, 3.9, iz * 0.5)
            cyl(NODE, I("steel"), p, p + (0, 1.35, 0), 0.13, n=6)
            cyl(NODE, I("black"), p + (0, 1.35, 0), p + (0, 1.6, 0), 0.16, n=6)
    box(NODE, I("yellow"), c + (-1.45, 4.72, -1.45), c + (1.45, 4.84, 1.45))
    for sx in (-1, 1):
        for sz in (-1, 1):
            g = v3((sx * 7.6, LOW, z + sz * 4.6))
            cyl(NODE, LAG, g, g + (0, 4.7, 0), 1.35, n=16, caps=(False, False))
            sphere(NODE, LAG, g + (0, 4.7, 0), 1.35, n=16, m=4, low=0)
            for y in (0.4, 2.2, 4.0):
                cyl(NODE, I("steel"), g + (0, y, 0), g + (0, y + 0.18, 0), 1.43, n=16, caps=(True, True))
            M.collide("steam_generator", g - (1.25, 0, 1.25), g + (1.25, 5.8, 1.25), world=False)
            # primary loop: hot leg out to the generator, cold leg back through its pump
            mid = v3((sx * 4.6, LOW + 1.05, z + sz * 1.7))
            tube(NODE, I("yellow"), [c + (sx * 3.5, 1.05, sz * 1.0), mid, g + (-sx * 1.0, 1.05, -sz * 0.8)], 0.42, n=10)
            M.collide("primary_loop", (min(sx * 3.9, sx * 6.4), LOW, min(z + sz * 1.0, z + sz * 3.9)),
                      (max(sx * 3.9, sx * 6.4), LOW + 1.5, max(z + sz * 1.0, z + sz * 3.9)), world=False)
            pump = v3((sx * 9.3, LOW, z + sz * 2.0))
            cyl(NODE, I("steel"), pump, pump + (0, 1.15, 0), 0.72, n=12)
            cyl(NODE, I("olive"), pump + (0, 1.15, 0), pump + (0, 2.55, 0), 0.55, n=12)
            cyl(NODE, I("black"), pump + (0, 2.55, 0), pump + (0, 2.75, 0), 0.3, n=8)
            tube(NODE, I("yellow"), [pump + (0, 0.65, 0), g + (sx * 0.6, 0.65, -sz * 1.1)], 0.32, n=8)
            M.collide("coolant_pump", pump - (0.7, 0, 0.7), pump + (0.7, 2.7, 0.7), world=False)
            valve(sx * 10.1, LOW + 1.1, z + sz * 2.0, (sx, 0, 0))
    # pressurizer
    p = v3((0, LOW, z - 6.9))
    cyl(NODE, LAG, p, p + (0, 4.6, 0), 0.85, n=14, caps=(False, False))
    sphere(NODE, LAG, p + (0, 4.6, 0), 0.85, n=14, m=3, low=0)
    tube(NODE, I("yellow"), [p + (0, 0.9, 0.5), c + (0, 1.2, -3.6)], 0.25, n=8)
    M.collide("pressurizer", p - (0.8, 0, 0.8), p + (0.8, 5.4, 0.8), world=False)
    for s in (1, -1):
        cabinets(s, z - 9.6, z + 9.6)
        panel_wall(s, z - 8.0, z + 8.0, UP)
        console(NODE, s * 16.8, z, UP, s * 90, w=1.8, region="console2", screen="screen", seat=False)


def reactor_signs(fore, after):
    for z, way in ((fore - (0.02 if fore == Z1 else 0.17), -1), (after + 0.17, 1)):
        for x in (-8.0, 8.0):
            sign(NODE, "sign_reactor", (x, 6.95, z), (0, 0, way), 4.6)
            decal(NODE, I("radiation"), (x - 3.1, 6.95, z), (0, 0, way), 0.7, 0.7)


def turbine(x, z0, z1, radius, y):
    cyl(NODE, I("engine"), (x, y, z0), (x, y, z1), radius, n=18)
    for z in (z0, (z0 + z1) / 2, z1):
        cyl(NODE, I("steel"), (x, y, z - 0.12), (x, y, z + 0.12), radius + 0.13, n=18)
    cyl(NODE, I("black"), (x, y, z1), (x, y, z1 + 0.35), radius * 0.35, n=10)


def machinery(zf, za, shaft_x):
    """A main machinery room from bulkhead zf to bulkhead za: turbines, reduction gears, shafts, generators."""
    zm = (zf + za) / 2
    turbine_x = 6.4 if shaft_x < 5 else 5.6
    for s in (1, -1):
        x = s * turbine_x
        # high pressure turbine on its stool
        turbine(x, zm + 2.2, zm + 6.2, 0.95, LOW + 2.1)
        for z in (zm + 2.8, zm + 5.6):
            box(NODE, I("steel"), (x - 0.8, LOW, z - 0.3), (x + 0.8, LOW + 1.35, z + 0.3))
        M.collide("hp_turbine", (x - 1.05, LOW, zm + 2.1), (x + 1.05, LOW + 3.1, zm + 6.5), world=False)
        # low pressure turbine over its condenser
        box(NODE, I("olive"), (x - 1.75, LOW, zm - 4.4), (x + 1.75, LOW + 1.55, zm + 1.4))
        turbine(x, zm - 4.3, zm + 1.3, 1.6, LOW + 2.95)
        M.collide("lp_turbine", (x - 1.75, LOW, zm - 4.5), (x + 1.75, LOW + 4.4, zm + 1.5), world=False)
        tube(NODE, LAG, [(x, LOW + 3.0, zm + 4.2), (x, LOW + 5.2, zm + 3.4), (x, LOW + 5.2, zm - 0.2),
                         (x, LOW + 4.4, zm - 1.2)], 0.45, n=10)
        # reduction gear and the shaft running aft from it
        gx = s * shaft_x
        wide = 1.15 if shaft_x < 5 else 1.45
        gz0, gz1 = za + 1.6, za + 5.0
        low, high = sorted((gx, x))
        box(NODE, I("engine"), (low - 0.9, LOW, gz0), (high + 0.9, LOW + 1.55, gz1))
        box(NODE, I("engine"), (x - 0.5, LOW + 1.55, gz0 + 0.3), (x + 0.5, LOW + 2.5, gz1 - 0.05), skip=("-y",))
        cyl(NODE, I("engine"), (x, LOW + 2.9, gz0 + 0.3), (x, LOW + 2.9, gz1 - 0.05), 0.55, n=14)     # the pinion
        cyl(NODE, I("engine"), (gx, LOW + 1.55, gz0 + 0.1), (gx, LOW + 1.55, gz1 - 0.1), wide - 0.04, n=18)
        for z in (gz0 + 0.3, gz1 - 0.3):
            cyl(NODE, I("steel"), (gx, LOW + 1.55, z - 0.1), (gx, LOW + 1.55, z + 0.1), wide + 0.06, n=18)
        M.collide("reduction_gear", (low - 0.9, LOW, gz0), (high + 0.9, LOW + 1.6, gz1), world=False)
        M.collide("reduction_gear", (gx - wide, LOW, gz0), (gx + wide, LOW + 2.8, gz1), world=False)
        M.collide("pinion", (x - 0.55, LOW + 1.5, gz0 + 0.3), (x + 0.55, LOW + 3.45, gz1), world=False)
        cyl(NODE, I("black"), (x, LOW + 2.9, gz1 - 0.05), (x, LOW + 2.9, zm - 4.28), 0.26, n=8)
        cyl(NODE, I("steel"), (gx, LOW + 0.95, gz0), (gx, LOW + 0.95, Z0 + 0.02), 0.34, n=12, caps=(False, False))
        for z in np.arange(gz0 - 2.0, Z0 + 0.8, -4.6):
            box(NODE, I("yellow"), (gx - 0.55, LOW, z - 0.3), (gx + 0.55, LOW + 1.1, z + 0.3))
        M.collide("shaft", (gx - 0.45, LOW, Z0), (gx + 0.45, LOW + 1.35, gz0), world=False)
        # turbine generator under the gallery
        big(NODE, Mat("steel"), "generator_bed", (s * 15.3, LOW, zm - 4.2), (s * 17.7, LOW + 0.5, zm + 4.2))
        turbine(s * 16.5, zm + 0.2, zm + 3.8, 0.75, LOW + 1.4)
        box(NODE, I("olive"), (s * 15.5, LOW + 0.5, zm - 3.9), (s * 17.5, LOW + 2.5, zm - 0.4),
            mats={("-x" if s > 0 else "+x"): I("gauges")})
        M.collide("generator", (s * 15.4, LOW, zm - 4.0), (s * 17.7, LOW + 2.5, zm + 4.2), world=False)
        # pumps between the turbine and the lane
        for dz in (5.6, -0.6):
            motor_pump(s * 9.9 if shaft_x < 5 else s * 1.2, zm + dz - (0.0 if shaft_x < 5 else 0.6))
        # steam mains overhead with drops to the turbines
        for px in (3.6, 11.0):
            end = max(za + 0.2, Z0 + 5.15)                      # the after mains stop short of the operating station
            cyl(NODE, LAG, (s * px, TOP - 0.5, end), (s * px, TOP - 0.5, zf - 0.2), 0.4, n=12)
            for z in np.arange(end + 2.8, zf - 2.0, 5.5):
                cyl(NODE, I("steel"), (s * px, TOP - 0.5, z - 0.08), (s * px, TOP - 0.5, z + 0.08), 0.48, n=12)
                bar(NODE, I("steel"), (s * px, TOP - 0.12, z + 0.6), (s * px, TOP, z + 0.6), 0.14)
        tube(NODE, LAG, [(s * 3.6, TOP - 0.5, zm + 4.6), (x, TOP - 1.1, zm + 4.6), (x, LOW + 3.0, zm + 4.6)], 0.3, n=8)
        for z in (zm - 6.0, zm + 0.5, zm + 6.8):              # remote-operating handwheels on their stands
            bar(NODE, STEEL, (s * 13.6, UP, z), (s * 13.6, UP + 1.0, z), 0.12)
            valve(s * 13.6, UP + 1.0, z, (0, 1, 0))
            M.collide("valve_stand", (s * 13.35, UP, z - 0.25), (s * 13.85, UP + 1.05, z + 0.25), world=False)
        panel_wall(s, za + 1.0, zf - 1.0, UP)
        sign(NODE, "sign_mmr", (s * 8.0, 6.95, zf - 0.17), (0, 0, -1), 4.6)
    if shaft_x < 5:        # centre line: lubricating oil coolers
        for z in (zm + 3.5, zm - 2.5):
            cyl(NODE, I("white"), (0, LOW + 0.9, z - 1.6), (0, LOW + 0.9, z + 1.6), 0.7, n=14)
            for dz in (-1.1, 1.1):
                box(NODE, I("steel"), (-0.5, LOW, z + dz - 0.15), (0.5, LOW + 0.45, z + dz + 0.15))
            M.collide("cooler", (-0.7, LOW, z - 1.6), (0.7, LOW + 1.6, z + 1.6), world=False)


def operating_station():
    """The enclosed operating station at the after end: the plant is run from behind these windows."""
    x0, x1, z0, z1 = -6.6, 6.6, Z0 + 0.02, Z0 + 4.9
    y, top = UP, UP + 2.75
    panes = [(x0 + 0.35 + k * 1.57, x0 + 1.75 + k * 1.57, y + 1.0, y + 2.25) for k in range(8)]
    wall(NODE, "eos_wall", "z", z1, x0, x1, y, top, thick=0.14, holes=panes, mat=WALL, blocks=[], jamb=I("steel"))
    for s, x in ((-1, x0), (1, x1)):
        door = (z0 + 1.2, z0 + 2.7, y, y + 2.15)
        wall(NODE, "eos_wall", "x", x, z0, z1, y, top, thick=0.14, holes=[door], mat=WALL, jamb=I("steel"))
    solid(NODE, DARK, "eos_roof", (x0 - 0.07, top, z0), (x1 + 0.07, top + 0.12, z1 + 0.07), world=False)
    for x in (-4.9, -2.95, -1.0, 1.0, 2.95, 4.9):
        console(NODE, x, z1 - 0.45, y, 0, w=1.75, region="console2" if int(abs(x)) % 2 else "console",
                screen="mimic", seat=abs(x) > 0.5)
    decal(NODE, G("mimic"), (0, y + 1.55, z0 + 0.02), (0, 0, 1), 3.4, 1.7)
    for s in (1, -1):
        decal(NODE, I("gauges"), (s * 5.0, y + 1.5, z0 + 0.02), (0, 0, 1), 2.6, 1.4)
    for x in (-3.6, 0.0, 3.6):
        lamp(NODE, x, top - 0.01, (z0 + z1) / 2, 1.2, 0.35)
    box(NODE, I("black"), (-1.35, top + 0.12, z1 - 0.06), (1.35, top + 0.54, z1 + 0.07), skip=("-y",))
    sign(NODE, "sign_eos", (0, top + 0.33, z1 + 0.07), (0, 0, 1), 2.4)


def build():
    shell()
    zs = (Z1,) + ENGINE_BULKHEADS
    reactor((zs[0] + zs[1]) / 2 + 0.2)
    reactor((zs[1] + zs[2]) / 2)
    for fore, after in zip(zs[:2], zs[1:3]):
        reactor_signs(fore, after)
    # steam from the generators to the machinery rooms aft
    for s in (1, -1):
        cyl(NODE, LAG, (s * 7.6, TOP - 0.42, ENGINE_BULKHEADS[1]), (s * 7.6, TOP - 0.42, Z1 - 4.0), 0.36, n=12)
    machinery(ENGINE_BULKHEADS[1], ENGINE_BULKHEADS[2], 2.8)
    machinery(ENGINE_BULKHEADS[2], Z0, 9.4)
    operating_station()

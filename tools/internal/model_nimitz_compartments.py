"""The rest of the Nimitz's inside: the second deck forward (sick bay, ship's store, fitness room), the gallery deck
fore and aft (arresting gear, more ready rooms, wardroom, staterooms, catapult room), and fittings for the rooms that
stood half empty.
"""
import math

import numpy as np

import model_nimitz as N
from model_nimitz import (DECK, FLOORS, GALLERY, HANGAR, HANGAR_X, M, Mat, ROOF, SECOND, SLAB, UNDER, bar, box, cut,
                          cyl, decal, face, floor, solid, sphere, tube, v3, yaw)
from model_nimitz_interior import DARK, G, I, STEEL, TILE, WALL, big, bulkhead, chain, chair, console, crates, lamp, pipes, sign

SECOND_NODE = "interior_second_deck"
GALLERY_NODE = "interior_gallery"
ISLAND = "interior_island"


# ------------------------------------------------------------------ furniture

def table(node, x0, x1, z0, z1, y, top=None, height=0.76, name="table"):
    big(node, Mat("steel"), name, (x0, y + height - 0.07, z0), (x1, y + height, z1), mats={"+y": top or I("wood")},
        skip=())
    for x in (x0 + 0.12, x1 - 0.12):
        for z in (z0 + 0.12, z1 - 0.12):
            bar(node, STEEL, (x, y, z), (x, y + height - 0.07, z), 0.07)


def lockers(node, name, lo, hi, front):
    big(node, Mat("int", region="steel"), name, lo, hi, mats={front: I("lockers")})


def bed(node, x, z, y, head=1):
    """A sick bay berth, head toward x sign `head`."""
    big(node, Mat("steel"), "bed", (x - 1.05, y, z - 0.45), (x + 1.05, y + 0.52, z + 0.45))
    box(node, I("white"), (x - 1.0, y + 0.52, z - 0.42), (x + 1.0, y + 0.66, z + 0.42))
    box(node, I("blue"), (x - 1.0 if head > 0 else x - 0.35, y + 0.66, z - 0.43),
        (x + 0.35 if head > 0 else x + 1.0, y + 0.69, z + 0.43))
    box(node, I("mattress"), (x + head * 0.62 - 0.22, y + 0.66, z - 0.3), (x + head * 0.62 + 0.22, y + 0.76, z + 0.3))
    for dx in (-1.05, 1.05):
        bar(node, STEEL, (x + dx, y, z - 0.45), (x + dx, y + 0.95, z - 0.45), 0.05)
        bar(node, STEEL, (x + dx, y, z + 0.45), (x + dx, y + 0.95, z + 0.45), 0.05)
        bar(node, STEEL, (x + dx, y + 0.95, z - 0.45), (x + dx, y + 0.95, z + 0.45), 0.05)
    cyl(node, I("white"), (x + head * 1.25, y, z + 0.3), (x + head * 1.25, y + 1.7, z + 0.3), 0.025, n=4)
    box(node, I("blue"), (x + head * 1.18, y + 1.45, z + 0.24), (x + head * 1.32, y + 1.72, z + 0.36))


def shelves(node, x0, x1, z, y, seed):
    """A run of stocked shelving along x."""
    rng = np.random.default_rng(seed)
    for x in np.linspace(x0, x1, max(2, int((x1 - x0) / 1.6) + 1)):
        bar(node, STEEL, (x, y, z - 0.35), (x, y + 2.2, z - 0.35), 0.06)
        bar(node, STEEL, (x, y, z + 0.35), (x, y + 2.2, z + 0.35), 0.06)
    for level in (0.12, 0.72, 1.32, 1.92):
        box(node, I("steel"), (x0, y + level - 0.04, z - 0.36), (x1, y + level, z + 0.36))
        x = x0 + 0.08
        while level < 1.9 and x < x1 - 0.45:
            w = float(rng.uniform(0.25, 0.62))
            h = float(rng.uniform(0.2, 0.46))
            colour = ["canvas", "olive", "white", "wood", "blue", "red", "yellow"][int(rng.integers(0, 7))]
            box(node, I(colour), (x, y + level, z - 0.3), (min(x + w, x1 - 0.05), y + level + h, z + 0.3), skip=("-y",))
            x += w + float(rng.uniform(0.04, 0.2))
    M.collide("shelving", (x0, y, z - 0.37), (x1, y + 2.2, z + 0.37), world=False)


def gear_rack(node, x, z0, z1, y, side):
    """Float coats and helmets on hooks along a wall at x; `side` points into the room."""
    z = z0 + 0.2
    k = 0
    while z < z1 - 0.3:
        colour = ["yellow", "blue", "olive", "red", "white"][k % 5]
        box(node, I(colour), (x, y + 0.95, z), (x + side * 0.16, y + 1.74, z + 0.42))
        sphere(node, I(colour), (x + side * 0.15, y + 1.91, z + 0.21), 0.15, n=8, m=4)
        z += 0.62
        k += 1
    box(node, I("steel"), (x, y + 1.73, z0), (x + side * 0.28, y + 1.78, z1))


def vests_across(node, x0, x1, z, y, side):
    x = x0 + 0.1
    k = 0
    while x < x1 - 0.4:
        colour = ["yellow", "blue", "olive", "red", "white"][k % 5]
        box(node, I(colour), (x, y + 0.95, z), (x + 0.42, y + 1.74, z + side * 0.16))
        sphere(node, I(colour), (x + 0.21, y + 1.91, z + side * 0.15), 0.15, n=8, m=4)
        x += 0.62
        k += 1
    box(node, I("steel"), (x0, y + 1.73, z), (x1, y + 1.78, z + side * 0.28))


def seats_block(node, xs, zs, y, facing):
    """Rows of ready room chairs; one collider a block."""
    for z in zs:
        for x in xs:
            chair(node, x, z, y, facing, I("leather"))
        M.collide("ready_chairs", (min(xs) - 0.35, y, z - 0.3), (max(xs) + 0.35, y + 1.1, z + 0.36), world=False)


# ------------------------------------------------------------------ second deck, forward

def curtain(node, x, y, z):
    """A bed curtain across z on its rail, hung from the deckhead."""
    for way in (-1, 1):
        decal(node, I("curtain"), (x, y + 1.5, z), (0, 0, way), 2.4, 1.7, lift=0.004)
    bar(node, STEEL, (x - 1.22, y + 2.37, z), (x + 1.22, y + 2.37, z), 0.05, caps=True)
    for dx in (-1.18, 1.18):
        bar(node, STEEL, (x + dx, y + 2.37, z), (x + dx, HANGAR - SLAB, z), 0.05)


def sick_bay(y):
    node = SECOND_NODE
    for z in (43.4, 46.9, 50.4, 53.9):
        for x, head in ((16.9, 1), (-16.9, -1)):
            bed(node, x, z, y, head)
            if z + 1.65 < 55.0:                              # the last berth has the cabinets behind it
                curtain(node, x - head * 0.2, y, z + 1.65)
    for z in (44.0, 49.0):
        bed(node, 9.6, z, y, 1)
        box(node, I("black"), (11.4, y + 1.27, z - 0.3), (11.5, y + 1.75, z + 0.3))          # the monitor on its post
        decal(node, G("radar"), (11.4, y + 1.51, z), (-1, 0, 0), 0.5, 0.42, lift=0.012)
        bar(node, STEEL, (11.45, y, z), (11.45, y + 1.3, z), 0.08)
    # the operating table under its lamp
    big(node, Mat("steel"), "op_table", (-6.1, y + 0.78, 47.4), (-4.1, y + 0.9, 51.0), mats={"+y": I("blue")}, skip=())
    cyl(node, I("steel"), (-5.1, y, 49.2), (-5.1, y + 0.78, 49.2), 0.28, n=10)
    cyl(node, I("steel"), (-5.1, y + 2.55, 49.2), (-5.1, y + 3.3, 49.2), 0.06, n=6)
    cyl(node, I("white"), (-5.1, y + 2.42, 49.2), (-5.1, y + 2.58, 49.2), 0.62, n=16)
    box(node, G("lamp"), (-5.45, y + 2.4, 48.85), (-4.75, y + 2.42, 49.55), skip=("+y",))
    table(node, -8.4, -7.2, 47.6, 48.6, y, I("white"), 0.9)
    for x0 in (-16.8, 3.0):
        big(node, Mat("int", region="white"), "med_cabinets", (x0, y, 55.1), (x0 + 11.0, y + 2.0, 55.85))
        for k in range(6):
            x = x0 + 0.95 + k * 1.82
            if k % 3 == 1:                                    # the dressing cabinets are marked
                decal(node, I("redcross"), (x, y + 1.35, 55.1), (0, 0, -1), 0.75, 0.75, lift=0.012)
            else:
                decal(node, I("lockers"), (x, y + 1.0, 55.1), (0, 0, -1), 1.6, 1.8)
    console(node, 5.0, 41.4, y, 180, w=1.8, screen="screen")
    for z in (45.2, 48.8, 52.4):
        bed(node, 3.8, z, y, 1)
        curtain(node, 3.4, y, z + 1.75)
    # the passage walled off from the ward on one side and the surgery on the other
    for x in (2.0, -2.0):
        bulkhead(node, "ward_wall", "x", x, 40.34, 54.9, y, HANGAR - SLAB, doors=((43.6, 45.0), (51.2, 52.6)))
        way = -1 if x > 0 else 1
        for z in (42.0, 48.6):
            decal(node, I("redcross"), (x + way * 0.08, y + 1.75, z), (way, 0, 0), 0.45, 0.45, lift=0.012)
        big(node, Mat("int", region="steel"), "sick_bench", (x + way * 0.08, y, 46.6), (x + way * 0.5, y + 0.45, 49.8),
            mats={"+y": I("blue")})
    for x, z in ((2.75, 42.4), (-2.9, 53.4), (7.0, 52.6), (-8.0, 52.8)):
        big(node, Mat("int", region="white"), "med_cart", (x - 0.4, y, z - 0.3), (x + 0.4, y + 0.95, z + 0.3),
            mats={"-z": I("lockers")})
        box(node, I("blue"), (x - 0.3, y + 0.95, z - 0.2), (x + 0.05, y + 1.2, z + 0.2))
    # dental chair
    big(node, Mat("steel"), "dental_chair", (-11.2, y, 47.6), (-10.0, y + 0.55, 49.4), mats={"+y": I("blue")})
    box(node, I("blue"), (-11.2, y + 0.55, 49.1), (-10.0, y + 1.15, 49.4))
    cyl(node, I("steel"), (-9.7, y, 48.2), (-9.7, y + 1.9, 48.2), 0.06, n=6)
    box(node, G("lamp"), (-10.4, y + 1.86, 48.0), (-9.7, y + 1.92, 48.4))
    for x in (-10.8, -8.2):
        table(node, x - 0.7, x + 0.7, 41.0, 41.9, y)
        chair(node, x, 42.5, y, 180, I("blue"))
        box(node, I("black"), (x - 0.3, y + 0.76, 41.04), (x + 0.3, y + 1.28, 41.12), skip=("-y",))
        decal(node, G("screen"), (x, y + 1.05, 41.12), (0, 0, 1), 0.4, 0.4, lift=0.012)
    sign(node, "sign_sickbay", (0, y + 2.65, 40.28), (0, 0, 1), 2.4)
    sign(node, "sign_sickbay", (0, y + 2.65, 40.12), (0, 0, -1), 2.4)


def ship_store(y):
    node = SECOND_NODE
    for k, z in enumerate((59.2, 62.2, 65.2)):
        for x0, x1 in ((-17.4, -9.8), (-8.2, -2.0), (2.0, 8.2), (9.8, 17.4)):
            shelves(node, x0, x1, z, y, 100 + k * 7 + int(x0 + 20))
    for x0, x1 in ((-9.0, -2.0), (2.0, 9.0)):
        table(node, x0, x1, 68.1, 68.9, y, I("white"), 1.0, "store_counter")
    for x in (-5.5, 5.5):
        box(node, I("black"), (x - 0.25, y + 1.0, 68.3), (x + 0.25, y + 1.32, 68.65))
        decal(node, G("screen"), (x, y + 1.17, 68.65), (0, 0, 1), 0.4, 0.26)
    for x in (-14.5, 14.5):
        big(node, Mat("int", region="steel"), "vending", (x - 0.7, y, 68.8), (x + 0.7, y + 2.0, 69.85),
            mats={"-z": I("vending")})
    sign(node, "sign_store", (0, y + 2.65, 56.28), (0, 0, 1), 2.4)


def fitness(y):
    node = SECOND_NODE
    for x in (-15.0, -12.4, -9.8, -7.2):
        big(node, Mat("steel"), "treadmill", (x - 0.45, y, 80.4), (x + 0.45, y + 0.28, 82.6), mats={"+y": I("black")})
        for s in (-1, 1):
            bar(node, STEEL, (x + s * 0.42, y + 0.28, 82.4), (x + s * 0.42, y + 1.35, 82.7), 0.07)
        box(node, I("black"), (x - 0.45, y + 1.3, 82.62), (x + 0.45, y + 1.6, 82.74))
        decal(node, G("screen"), (x, y + 1.45, 82.62), (0, 0, -1), 0.5, 0.22)
    for x in (6.5, 10.0, 13.5):
        for z in (73.4, 77.6):
            big(node, Mat("steel"), "weight_bench", (x - 0.25, y, z - 0.9), (x + 0.25, y + 0.5, z + 0.9),
                mats={"+y": I("leather")})
            for s in (-1, 1):
                bar(node, STEEL, (x + s * 0.55, y, z + 0.75), (x + s * 0.55, y + 1.15, z + 0.75), 0.08)
            cyl(node, I("steel"), (x - 0.95, y + 1.15, z + 0.75), (x + 0.95, y + 1.15, z + 0.75), 0.035, n=6)
            for s in (-1, 1):
                cyl(node, I("black"), (x + s * 0.72, y + 1.15, z + 0.75), (x + s * 0.88, y + 1.15, z + 0.75), 0.27, n=12)
    big(node, Mat("steel"), "dumbbells", (16.3, y, 72.0), (17.3, y + 0.8, 82.0))
    for k in range(14):
        z = 72.4 + k * 0.68
        cyl(node, I("steel"), (16.5, y + 0.95, z), (17.1, y + 0.95, z), 0.04, n=6)
        for x in (16.52, 17.08):
            cyl(node, I("black"), (x - 0.07, y + 0.95, z), (x + 0.07, y + 0.95, z), 0.14, n=8)
    for x in (-15.0, -12.0):
        bar(node, STEEL, (x, y + 3.3, 73.6), (x, y + 2.1, 73.6), 0.03)
        cyl(node, I("red"), (x, y + 0.85, 73.6), (x, y + 2.1, 73.6), 0.27, n=12)
        M.collide("punch_bag", (x - 0.27, y + 0.85, 73.33), (x + 0.27, y + 2.1, 73.87), world=False)
    for z in (73.2, 75.6, 78.0, 80.4):
        for x in (-3.0, 3.0):
            big(node, Mat("steel"), "bike", (x - 0.2, y, z - 0.55), (x + 0.2, y + 0.22, z + 0.55))
            cyl(node, I("black"), (x - 0.07, y + 0.55, z + 0.3), (x + 0.07, y + 0.55, z + 0.3), 0.34, n=12)
            bar(node, STEEL, (x, y + 0.2, z - 0.3), (x, y + 0.95, z - 0.4), 0.08)
            box(node, I("leather"), (x - 0.16, y + 0.95, z - 0.62), (x + 0.16, y + 1.03, z - 0.22))
            bar(node, STEEL, (x, y + 0.5, z + 0.25), (x, y + 1.25, z + 0.55), 0.07)
            bar(node, STEEL, (x - 0.3, y + 1.25, z + 0.55), (x + 0.3, y + 1.25, z + 0.55), 0.06, caps=True)
            M.collide("bike_frame", (x - 0.25, y, z - 0.6), (x + 0.25, y + 1.2, z + 0.65), world=False)
    for x in (-11.0, -7.6, 15.0):
        z = 72.6
        for s in (-1, 1):
            bar(node, I("red"), (x + s * 0.7, y, z), (x + s * 0.7, y + 2.2, z), 0.1)
            cyl(node, I("black"), (x + s * 0.88, y + 1.45, z), (x + s * 1.02, y + 1.45, z), 0.3, n=12)
        bar(node, I("red"), (x - 0.7, y + 2.2, z), (x + 0.7, y + 2.2, z), 0.1)
        cyl(node, I("steel"), (x - 1.1, y + 1.45, z), (x + 1.1, y + 1.45, z), 0.035, n=6)
        M.collide("squat_rack", (x - 1.05, y, z - 0.3), (x + 1.05, y + 2.2, z + 0.3), world=False)
    for x0, x1, z0, z1 in ((-12.0, -6.0, 74.4, 79.0), (6.0, 9.0, 79.4, 83.0)):
        face(node, I("blue"), [(x0, y + 0.015, z0), (x1, y + 0.015, z0), (x1, y + 0.015, z1), (x0, y + 0.015, z1)], (0, 1, 0))
    lockers(node, "gym_lockers", (-17.9, y, 75.6), (-17.3, y + 1.9, 79.6), "+x")
    for x in (-8.0, 8.0):
        decal(node, I("tv"), (x, y + 2.2, 84.2), (0, 0, -1), 2.2, 1.25)
    sign(node, "sign_gym", (0, y + 2.65, 70.28), (0, 0, 1), 2.4)


def second_forward():
    node, y, ceil = SECOND_NODE, SECOND, HANGAR - SLAB
    for z in (56.2, 70.2):
        bulkhead(node, "second_bulkhead", "z", z, -18.2, 18.2, y, ceil, doors=((-0.9, 0.9),))
    sick_bay(y)
    ship_store(y)
    fitness(y)


# ------------------------------------------------------------------ gallery deck

def gallery_floor(areas):
    for x0, x1, z0, z1 in areas:
        face(GALLERY_NODE, TILE, [(x0, GALLERY, z0), (x1, GALLERY, z0), (x1, GALLERY, z1), (x0, GALLERY, z1)], (0, 1, 0))
        face(GALLERY_NODE, DARK, [(x0, UNDER - 0.02, z0), (x1, UNDER - 0.02, z0), (x1, UNDER - 0.02, z1),
                                  (x0, UNDER - 0.02, z1)], (0, -1, 0))


def passage(z0, z1):
    node, y, c = GALLERY_NODE, GALLERY, UNDER
    for z in np.arange(z0 + 2.5, z1 - 1.0, 5.0):
        lamp(node, -17.4, c - 0.03, z, 0.35, 1.2)
    for x, r, m in ((-18.2, 0.09, None), (-17.98, 0.06, I("red"))):
        pipes(node, (x, c - 0.22, z0), (x, c - 0.22, z1), r, m)
    for z in np.arange(z0 + 6.0, z1 - 3.0, 13.0):
        decal(node, I("firebox"), (-18.4, y + 1.35, z), (1, 0, 0), 0.8, 0.8)
        decal(node, I("signs_misc"), (-18.4, y + 1.7, z + 4.0), (1, 0, 0), 1.6, 0.55)


def room_lights(x0, x1, z0, z1, step=5.0, colour="lamp"):
    for z in np.arange(z0 + step / 2, z1 - 0.5, step):
        for x in np.arange(x0 + 3.0, x1 - 1.0, 6.5):
            lamp(GALLERY_NODE, x, UNDER - 0.03, z, 1.3, 0.32, colour)


def arresting_gear(y):
    """Under the four wires: each wire's engine, a ram as long as the room is wide, and its accumulators."""
    node = GALLERY_NODE
    for k, z in enumerate(N.WIRES, 1):
        cyl(node, I("steel"), (-10.6, y + 0.85, z), (2.0, y + 0.85, z), 0.62, n=16)
        cyl(node, I("white"), (2.0, y + 0.85, z), (8.6, y + 0.85, z), 0.3, n=12)
        for x in (-10.9, 9.0):
            box(node, I("yellow"), (x - 0.28, y + 0.1, z - 0.75), (x + 0.28, y + 1.6, z + 0.75))
            for dz in (-0.4, 0.4):
                cyl(node, I("black"), (x - 0.36, y + 0.85, z + dz), (x + 0.36, y + 0.85, z + dz), 0.37, n=12)
        for x in (-7.0, -2.5, 1.7, 6.0):
            box(node, I("olive"), (x - 0.2, y, z - 0.7), (x + 0.2, y + 0.45, z + 0.7))
        for dz in (-0.3, 0.3):
            tube(node, I("black"), [(-10.9, y + 1.25, z + dz), (-12.2, y + 1.5, z + dz), (-12.2, UNDER - 0.02, z + dz)],
                 0.07, n=5)
            tube(node, I("black"), [(9.0, y + 1.25, z + dz), (-10.9, y + 0.45, z + dz)], 0.05, n=4)
        M.collide("arresting_engine", (-11.3, y, z - 0.78), (9.4, y + 1.6, z + 0.78), world=False)
        for j in range(3):
            p = v3((10.8 + j * 0.95, y, z - 0.35 + (j % 2) * 0.7))
            cyl(node, I("white"), p, p + (0, 1.8, 0), 0.4, n=12)
            sphere(node, I("white"), p + (0, 1.8, 0), 0.4, n=12, m=3, low=0)
            tube(node, I("red"), [p + (0, 2.15, 0), (p[0], y + 2.2, z), (9.0, y + 1.5, z)], 0.06, n=5)
        M.collide("accumulators", (10.35, y, z - 0.75), (13.15, y + 2.2, z + 0.75), world=False)
        decal(node, I("sign_arrest"), (13.98, y + 1.6, z), (-1, 0, 0), 2.6, 0.5)
    for z in (-118.0, -106.0, -94.0):
        console(node, 12.6, z, y, 90, w=1.8, region="console", screen="screen", seat=False)
        big(node, Mat("steel"), "gear_bench", (-6.0, y, z - 2.1), (-2.0, y + 0.9, z - 1.3), mats={"+y": I("wood")})
        for k in range(4):
            cyl(node, I("black"), (-5.5 + k * 1.0, y + 0.9, z - 1.7), (-5.5 + k * 1.0, y + 1.15, z - 1.7), 0.28, n=10)
    pipes(node, (13.7, y + 2.15, -130.0), (13.7, y + 2.15, -82.2), 0.12, I("white"))
    pipes(node, (-13.6, y + 2.2, -130.0), (-13.6, y + 2.2, -82.2), 0.1, I("red"))
    room_lights(-13.9, 14.0, -130.0, -82.0, 6.0)


def ready_room_two(y):
    node = GALLERY_NODE
    seats_block(node, (-10.8, -9.9, -9.0, -6.6, -5.7, -4.8, -2.4, -1.5, -0.6, 1.8, 2.7, 3.6),
                (-77.6, -75.4, -73.2, -71.0), y, 180)
    decal(node, I("board"), (-7.45, y + 1.45, -81.9), (0, 0, 1), 4.0, 1.7)
    decal(node, I("tv"), (-3.2, y + 1.55, -81.9), (0, 0, 1), 2.4, 1.35)
    decal(node, I("status"), (2.6, y + 1.45, -81.9), (0, 0, 1), 3.6, 1.7)
    gear_rack(node, 8.02, -80.5, -69.0, y, -1)
    lockers(node, "ready_lockers", (-7.0, y, -66.85), (1.0, y + 1.9, -66.2), "-z")
    table(node, 2.6, 6.4, -68.0, -67.0, y)
    room_lights(-13.9, 8.0, -82.0, -66.0, 5.0)
    sign(node, "sign_ready", (-14.0, y + 2.12, -72.2), (-1, 0, 0), 1.7)


def ready_room_three(y):
    node = GALLERY_NODE
    seats_block(node, (-8.6, -7.7, -6.8, -4.4, -3.5, -2.6, -0.2, 0.7, 1.6, 4.0, 4.9, 5.8),
                (-13.6, -11.4, -9.2, -7.0, -4.8), y, 180)
    decal(node, I("board"), (-6.5, y + 1.45, -17.78), (0, 0, 1), 4.0, 1.7)
    decal(node, I("tv"), (-1.6, y + 1.55, -17.78), (0, 0, 1), 2.4, 1.35)
    decal(node, I("patch"), (7.4, y + 1.6, -17.78), (0, 0, 1), 1.2, 1.2)
    gear_rack(node, 12.02, -15.0, 1.0, y, -1)
    lockers(node, "ready_lockers", (-5.0, y, 3.2), (6.0, y + 1.9, 3.9), "-z")
    table(node, 7.4, 11.0, 2.4, 3.6, y)
    for x in (8.0, 9.0, 10.4):
        cyl(node, I("steel"), (x, y + 0.76, 3.1), (x, y + 1.14, 3.1), 0.15, n=8)
    room_lights(-13.9, 12.0, -18.0, 4.0)
    sign(node, "sign_ready", (-14.0, y + 2.12, -6.2), (-1, 0, 0), 1.7)


def wardroom(y):
    node = GALLERY_NODE
    for x in (-6.6, 0.0, 6.6):
        table(node, x - 0.75, x + 0.75, 7.6, 17.4, y, I("white"), 0.76, "mess_table")
        for z in np.arange(8.4, 17.0, 1.55):
            for s in (-1, 1):
                chair(node, x + s * 1.35, z, y, -s * 90, I("blue"))
                cyl(node, I("white"), (x + s * 0.4, y + 0.76, z), (x + s * 0.4, y + 0.79, z), 0.2, n=10)
            cyl(node, I("steel"), (x, y + 0.76, z + 0.7), (x, y + 0.98, z + 0.7), 0.07, n=6)
        for s in (-1, 1):
            M.collide("mess_chairs", (min(x + s * 1.05, x + s * 1.65), y, 8.0), (max(x + s * 1.05, x + s * 1.65), y + 1.0, 17.0),
                      world=False)
    big(node, Mat("steel"), "sideboard", (-9.0, y, 20.8), (9.0, y + 0.95, 21.85), mats={"+y": I("wood")})
    for x in np.arange(-8.0, 8.5, 2.3):
        cyl(node, I("steel"), (x, y + 0.95, 21.3), (x, y + 1.35, 21.3), 0.2, n=10)
    decal(node, I("patch"), (0, y + 1.85, 21.9), (0, 0, -1), 1.0, 1.0, lift=0.0)
    for z in (8.0, 13.0, 18.0):
        decal(node, I("chart"), (11.98, y + 1.55, z), (-1, 0, 0), 2.6, 1.6)
    room_lights(-13.9, 12.0, 4.0, 22.0, 4.5)
    sign(node, "sign_ward", (-14.0, y + 2.12, 10.2), (-1, 0, 0), 1.7)


def staterooms(y):
    """Three officers' cabins off their own corridor."""
    node = GALLERY_NODE
    bulkhead(node, "cabin_wall", "x", -10.0, 22.1, 39.9, y, UNDER, doors=((23.2, 24.6), (29.2, 30.6), (35.2, 36.6)))
    for z in (28.05, 34.0):
        bulkhead(node, "cabin_wall", "z", z, -10.0, 12.0, y, UNDER)
    for z0, z1 in ((22.1, 28.0), (28.1, 33.95), (34.1, 39.9)):
        for x, head in ((10.7, 1), (4.0, -1)):
            for level in (0.0, 1.35):
                box(node, I("steel"), (x - 1.05, y + 0.3 + level, z1 - 1.1), (x + 1.05, y + 0.44 + level, z1 - 0.15))
                box(node, I("mattress"), (x - 1.0, y + 0.44 + level, z1 - 1.05), (x + 1.0, y + 0.58 + level, z1 - 0.2),
                    mats={"+y": I("blanket")})
                box(node, I("white"), (x + head * 0.62 - 0.2, y + 0.58 + level, z1 - 0.9),
                    (x + head * 0.62 + 0.2, y + 0.66 + level, z1 - 0.35))
            for dx in (-1.05, 1.05):
                bar(node, STEEL, (x + dx, y, z1 - 1.1), (x + dx, y + 2.1, z1 - 1.1), 0.06)
            M.collide("cabin_bunk", (x - 1.1, y, z1 - 1.12), (x + 1.1, y + 2.1, z1 - 0.1), world=False)
        mid = (z0 + z1) / 2
        bulkhead(node, "cabin_wall", "x", 1.0, z0 + 0.05, z1 - 0.05, y, UNDER, doors=((z0 + 2.2, z0 + 3.6),))
        # sitting room: armchairs round a low table, a bookcase and the television on the partition
        table(node, -2.9, -1.7, mid + 0.5, mid + 1.7, y, height=0.45, name="coffee_table")
        for x, facing in ((-3.7, 90), (-0.9, -90)):
            chair(node, x, mid + 1.1, y, facing, I("blue"))
        shelves(node, -5.6, -2.0, z1 - 0.5, y, int(z0) + 11)
        shelves(node, -8.6, -6.4, z1 - 0.5, y, int(z0) + 23)
        decal(node, I("tv"), (0.9, y + 1.5, z0 + 4.7), (-1, 0, 0), 1.6, 0.95)
        decal(node, I("chart"), (-9.9, y + 1.55, mid + 1.9), (1, 0, 0), 1.8, 1.2)
        # bunk room: wardrobe, writing desk and wash stand
        lockers(node, "wardrobe", (1.12, y, z0 + 0.15), (2.0, y + 2.0, z0 + 1.9), "+x")
        table(node, 6.4, 8.2, z0 + 0.15, z0 + 0.85, y)
        chair(node, 7.3, z0 + 1.45, y, 180, I("leather"))
        big(node, Mat("steel"), "wash_stand", (6.8, y, z1 - 0.62), (8.0, y + 0.86, z1 - 0.12), mats={"+y": I("white")})
        decal(node, I("mirror"), (7.4, y + 1.5, z1 - 0.09), (0, 0, -1), 0.8, 0.9, lift=0.0)
        for x in (-2.4, -7.2):
            table(node, x - 0.8, x + 0.8, z0 + 0.15, z0 + 0.85, y)
            chair(node, x, z0 + 1.45, y, 180, I("leather"))
            box(node, I("black"), (x - 0.3, y + 0.8, z0 + 0.25), (x + 0.3, y + 1.2, z0 + 0.32))
            decal(node, G("screen"), (x, y + 1.0, z0 + 0.32), (0, 0, 1), 0.52, 0.32)
        lockers(node, "cabin_locker", (11.2, y, z0 + 0.15), (11.92, y + 1.9, z0 + 2.6), "-x")
        big(node, Mat("int", region="leather"), "cabin_sofa", (-5.6, y, z0 + 0.15), (-3.8, y + 0.45, z0 + 0.95))
        for x in (-5.0, 4.0):
            lamp(node, x, UNDER - 0.03, (z0 + z1) / 2, 1.2, 0.3)
    for z in (25.0, 31.0, 37.0):
        lamp(node, -12.0, UNDER - 0.03, z, 0.35, 1.2)
        lamp(node, -1.6, UNDER - 0.03, z, 1.2, 0.3)


def catapult_room(y):
    """Under the bow catapults: the twin launch cylinders in their trough, steam accumulators and the launch valves."""
    node = GALLERY_NODE
    for x, number in ((-8.4, 1), (3.0, 2)):
        for dx in (-0.45, 0.45):
            cyl(node, I("lagging"), (x + dx, y + 0.8, 44.2), (x + dx, y + 0.8, 64.0), 0.38, n=12)
            for z in np.arange(45.0, 64.0, 2.6):
                cyl(node, I("steel"), (x + dx, y + 0.8, z - 0.1), (x + dx, y + 0.8, z + 0.1), 0.45, n=12)
        for z in np.arange(45.8, 63.0, 4.2):
            box(node, I("steel"), (x - 0.95, y, z - 0.18), (x + 0.95, y + 0.45, z + 0.18))
        bar(node, I("black"), (x, y + 1.24, 44.2), (x, y + 1.24, 64.0), 0.16)
        box(node, I("olive"), (x - 1.05, y, 63.6), (x + 1.05, y + 1.7, 65.4))
        decal(node, I("gauges"), (x, y + 1.45, 63.6), (0, 0, -1), 1.0, 0.48)
        M.collide("catapult", (x - 1.05, y, 44.2), (x + 1.05, y + 1.35, 65.4), world=False)
        box(node, I("black"), (x - 1.25, y + 1.7, 65.3), (x + 1.25, y + 2.2, 65.4))       # its name board on the housing
        decal(node, I("sign_cat"), (x, y + 1.95, 65.3), (0, 0, -1), 2.4, 0.45, lift=0.012)
    for z in (47.0, 52.0, 57.0):
        p = v3((9.6, y, z))
        cyl(node, I("lagging"), p, p + (0, 1.0, 0), 1.2, n=16, caps=(False, False))        # domed below the deckhead
        sphere(node, I("lagging"), p + (0, 1.0, 0), 1.2, n=16, m=3, low=0)
        M.collide("accumulator", p - (1.15, 0, 1.15), p + (1.15, 2.4, 1.15), world=False)
        tube(node, I("lagging"), [p + (-0.9, 1.5, 0), (3.5, y + 2.15, z), (-8.4, y + 2.15, z)], 0.17, n=8)
    console(node, -1.6, 41.3, y, 0, w=1.9, region="console2", screen="screen", seat=False)
    console(node, -4.2, 41.3, y, 0, w=1.9, screen="screen", seat=False)
    room_lights(-13.9, 12.0, 40.0, 66.0, 5.0)
    decal(node, I("sign_cat"), (-14.0, y + 2.12, 50.2), (-1, 0, 0), 2.2, 0.42)


def gallery_more():
    node, y, c = GALLERY_NODE, GALLERY, UNDER
    gallery_floor([(-18.46, 14.06, -130.16, -82.0), (-18.46, 8.06, -82.0, -66.04), (-18.46, 12.06, -17.96, 66.16)])
    # aft: the passage carries on to the arresting gear
    bulkhead(node, "gallery_wall", "x", -18.5, -130.1, -66.1, y, c)
    bulkhead(node, "gallery_wall", "x", -13.9, -130.1, -66.1, y, c, doors=((-106.6, -105.0), (-94.6, -93.0), (-75.8, -74.2)))
    bulkhead(node, "gallery_wall", "x", 14.1, -130.1, -82.0, y, c)
    bulkhead(node, "gallery_wall", "x", 8.1, -82.0, -66.1, y, c)
    bulkhead(node, "gallery_wall", "z", -130.1, -18.5, 14.1, y, c)
    bulkhead(node, "gallery_wall", "z", -82.0, -13.9, 14.1, y, c, doors=((-12.4, -10.9),))
    bulkhead(node, "gallery_wall", "z", -66.1, 8.1, 14.1, y, c)
    passage(-130.0, -66.2)
    arresting_gear(y)
    ready_room_two(y)
    # forward
    bulkhead(node, "gallery_wall", "x", -18.5, -17.9, 66.1, y, c)
    bulkhead(node, "gallery_wall", "x", -13.9, -17.9, 66.1, y, c,
             doors=((-3.0, -1.4), (6.2, 7.8), (22.8, 24.4), (41.4, 43.0)))
    bulkhead(node, "gallery_wall", "x", 12.1, -17.9, 66.1, y, c)
    bulkhead(node, "gallery_wall", "z", -17.9, 2.1, 12.1, y, c)
    for z in (4.0, 22.0, 40.0):
        bulkhead(node, "gallery_wall", "z", z, -13.9, 12.1, y, c)
    bulkhead(node, "gallery_wall", "z", 66.1, -18.5, 12.1, y, c)
    passage(-17.8, 66.0)
    ready_room_three(y)
    wardroom(y)
    staterooms(y)
    catapult_room(y)


# ------------------------------------------------------------------ rooms that stood half empty

def cross_passage_fill():
    node, y = SECOND_NODE, SECOND
    for s in (1, -1):
        big(node, Mat("int", region="steel"), "vending", (s * 6.6, y, -6.32), (s * 8.0, y + 2.0, -5.55),
            mats={"+z": I("vending")})
        big(node, Mat("int", region="steel"), "lockers", (s * 9.2, y, -6.32), (s * 13.2, y + 1.9, -5.75),
            mats={"+z": I("lockers")})
        table(node, s * 4.0 - 1.0, s * 4.0 + 1.0, -2.6, -1.4, y)
        for dx in (-1.35, 1.35):
            chair(node, s * 4.0 + dx, -2.0, y, 90 if dx < 0 else -90, I("blue"), back=True)
        for k in range(3):
            sphere(node, I("canvas"), (s * 17.2, y + 0.38, -4.6 + k * 0.8), 0.42, n=8, m=4)
        M.collide("mail_sacks", (s * 16.75, y, -5.0), (s * 17.65, y + 0.75, -2.6), world=False)
        decal(node, I("tv"), (s * 17.99 + s * 0.2, y + 2.1, 3.7), (-s, 0, 0), 2.0, 1.15)
        table(node, s * 8.4 - 1.35, s * 8.4 + 1.35, 4.6, 6.1, y, I("olive"), 0.76, "pingpong")
        box(node, I("white"), (s * 8.4 - 0.02, y + 0.76, 4.55), (s * 8.4 + 0.02, y + 0.92, 6.15))


def combat_fill():
    node, y = GALLERY_NODE, GALLERY
    for z, region in ((-62.0, "console2"), (-57.4, "console2"), (-43.0, "console")):
        for x in (-3.9, -0.6):
            console(node, x, z, y, 180, w=1.7, region=region, screen="radar" if z < -50 else "screen")
    gear_rack(node, -13.78, -65.0, -49.0, y, 1)


def ready_fill():
    node, y = GALLERY_NODE, GALLERY
    gear_rack(node, -13.8, -30.0, -20.0, y, 1)
    table(node, -0.2, 1.8, -23.8, -20.6, y)
    for z in (-23.0, -21.4):
        chair(node, -1.0, z, y, 90, I("leather"))


def plot_board(node, x, z, y):
    """A free-standing status board, marked on both faces."""
    for dx in (-0.95, 0.95):
        bar(node, STEEL, (x + dx, y, z), (x + dx, y + 2.05, z), 0.07)
        box(node, I("steel"), (x + dx - 0.07, y, z - 0.35), (x + dx + 0.07, y + 0.07, z + 0.35), skip=("-y",))
    box(node, I("black"), (x - 0.95, y + 0.75, z - 0.04), (x + 0.95, y + 2.0, z + 0.04))
    for way in (-1, 1):
        decal(node, I("status"), (x, y + 1.37, z + way * 0.04), (0, 0, way), 1.8, 1.15, lift=0.012)
    M.collide("plot_board", (x - 1.02, y, z - 0.35), (x + 1.02, y + 2.05, z + 0.35), world=False)


def island_fill():
    node = ISLAND
    f = FLOORS
    # flight deck control
    y = f[0]
    big(node, Mat("steel"), "spot_table", (-31.0, y, -43.6), (-28.6, y + 0.92, -41.4))
    face(node, I("ouija"), [(-30.9, y + 0.93, -42.9), (-30.9, y + 0.93, -42.1), (-28.7, y + 0.93, -42.1), (-28.7, y + 0.93, -42.9)],
         (0, 1, 0))
    lockers(node, "fdc_lockers", (-25.35, y, -66.8), (-24.66, y + 1.9, -58.2), "-x")
    vests_across(node, -32.4, -30.6, -67.74, y, 1)
    vests_across(node, -27.0, -25.5, -67.74, y, 1)
    table(node, -29.0, -26.4, -64.4, -62.4, y)
    for x in (-28.4, -27.0):
        chair(node, x, -61.7, y, 180, I("olive"))
    # electronics
    y = f[1]
    for x in (-30.2, -28.8, -27.4):
        big(node, Mat("steel"), "rack_cab", (x - 0.62, y, -41.4), (x + 0.62, y + 2.2, -40.5), mats={"-z": I("rack")})
    big(node, Mat("steel"), "workbench", (-29.0, y, -60.6), (-25.4, y + 0.9, -59.6), mats={"+y": I("wood")})
    for x in (-28.4, -27.0, -26.0):
        box(node, I("black"), (x - 0.3, y + 0.9, -60.4), (x + 0.3, y + 1.25, -60.0))
        decal(node, G("green"), (x - 0.18, y + 1.12, -60.0), (0, 0, 1), 0.08, 0.08)
    chair(node, -27.2, -58.9, y, 180, I("blue"))
    for x in (-31.0, -26.0):
        box(node, I("steel"), (x - 0.25, y + 3.05, -66.0), (x + 0.25, FLOORS[2] - SLAB, -42.0), skip=("+y",))
    # flag bridge: the staff's conference table
    y = f[2]
    table(node, -29.9, -26.7, -61.0, -55.0, y, I("wood"), 0.76, "conference")
    for z in (-60.2, -58.6, -57.0, -55.6):
        chair(node, -30.55, z, y, 90, I("leather"))
        chair(node, -26.05, z, y, -90, I("leather"))
    chair(node, -28.3, -61.7, y, 0, I("leather"))
    decal(node, I("tv"), (-28.4, y + 1.7, -66.9 + 0.01), (0, 0, 1), 0.1, 0.1) if False else None
    lockers(node, "flag_lockers", (-35.9, y, -55.0), (-35.2, y + 1.9, -48.0), "+x")
    for x in (-31.4, -27.0):
        console(node, x, -66.2, y, 180, w=1.8, region="console", screen="radar")
    plot_board(node, -32.6, -48.6, y)
    plot_board(node, -27.2, -45.2, y)
    # navigation bridge
    y = f[3]
    for z in (-52.6, -56.2):
        big(node, Mat("steel"), "nav_display", (-26.4, y, z - 0.55), (-24.9, y + 0.9, z + 0.55))
        face(node, G("mimic"), [(-26.3, y + 0.91, z - 0.45), (-25.0, y + 0.91, z - 0.45), (-25.0, y + 0.91, z + 0.45),
                                (-26.3, y + 0.91, z + 0.45)], (0, 1, 0),
             uvs=[N.region_uv(G("mimic"), a, b) for a, b in ((0, 1), (1, 1), (1, 0), (0, 0))])
    lockers(node, "bridge_lockers", (-33.4, y, -65.9), (-32.0, y + 1.9, -65.3), "+z")
    table(node, -25.9, -24.1, -65.0, -64.1, y, I("white"), 0.95, "coffee_mess")
    for x in (-25.5, -24.6):
        cyl(node, I("steel"), (x, y + 0.95, -64.55), (x, y + 1.35, -64.55), 0.16, n=8)
    console(node, -35.9, -55.0, y, -90, w=1.7, region="console2", screen="screen", seat=False)
    for x in (-30.2, -28.0):
        console(node, x, -57.8, y, 0, w=1.9, region="console2", screen="screen")
        console(node, x, -57.1, y, 180, w=1.9, region="console", screen="radar", seat=False)
    plot_board(node, -29.0, -62.4, y)
    # the chart display the quartermaster steers by, and the pelorus abaft the helm
    console(node, -33.4, -46.0, y, 0, w=1.9, region="console2", screen="screen")
    cyl(node, I("steel"), (-31.2, y, -43.4), (-31.2, y + 1.22, -43.4), 0.16, n=10)
    cyl(node, I("black"), (-31.2, y + 1.22, -43.4), (-31.2, y + 1.36, -43.4), 0.27, n=12)
    decal(node, G("radar"), (-31.2, y + 1.362, -43.4), (0, 1, 0), 0.34, 0.34, up=(0, 0, 1), lift=0.014)
    M.collide("pelorus", (-31.45, y, -43.65), (-30.95, y + 1.4, -43.15), world=False)
    chair(node, -24.3, -49.6, y, 90, I("leather"))
    chair(node, -24.3, -41.6, y, 45, I("leather"))
    # pri-fly
    y = f[4]
    console(node, -35.0, -63.3, y, 180, w=1.6, region="console", screen="screen")
    lockers(node, "prifly_lockers", (-28.0, y, -64.0), (-24.4 - 2.4, y + 1.9, -63.4), "+z")
    table(node, -34.6, -32.6, -49.0, -46.4, y)
    for z in (-55.4, -58.0):
        console(node, -29.6, z, y, 90, w=1.9, region="console2", screen="screen")
    plot_board(node, -29.4, -61.4, y)
    for z in (-48.4, -55.0):
        cyl(node, I("steel"), (-22.9, y, z), (-22.9, y + 1.25, z), 0.09, n=8)
        for dz in (-0.18, 0.18):
            cyl(node, I("black"), (-23.05, y + 1.34, z + dz), (-22.75, y + 1.34, z + dz), 0.1, n=8)
        M.collide("binoculars", (-23.1, y, z - 0.3), (-22.7, y + 1.45, z + 0.3), world=False)
    for x in (-35.2, -32.0):
        chair(node, x, -47.7, y, 90 if x < -34 else -90, I("blue"))


def forecastle_fill():
    node, y = "interior_forecastle", HANGAR
    # rows for ceremonies and briefings abaft the anchor gear
    for z in (72.6, 74.2, 75.8, 77.4):
        for s in (1, -1):
            xs = [s * (2.0 + 0.8 * k) for k in range(5)]
            for x in xs:
                chair(node, x, z, y, 180, I("blue"))
            M.collide("fore_chairs", (min(xs) - 0.35, y, z - 0.3), (max(xs) + 0.35, y + 1.1, z + 0.36), world=False)
    big(node, Mat("steel"), "lectern", (-4.05, y, 70.4), (-3.15, y + 1.15, 70.9), mats={"+y": I("wood")})
    for s in (1, -1):
        chain(node, v3((s * 4.4, y + 0.2, 86.0)), v3((s * 4.4, y + 0.2, 112.0)))
        for z in (86.0, 99.0, 112.0):
            box(node, I("red"), (s * 4.4 - 0.5, y, z - 0.35), (s * 4.4 + 0.5, y + 0.42, z + 0.35), skip=("-y",))
        M.collide("chain_run", (s * 4.4 - 0.5, y, 85.6), (s * 4.4 + 0.5, y + 0.42, 112.4), world=False)
        for z in (86.5, 89.0):
            crates(node, s * 12.6, z, y, [(0, 0, 0, 1.2), (s * 1.35, 0.2, 0, 1.1), (s * 0.5, 0.1, 1, 1.0)])
        for z in (102.0, 104.2):
            for level in (0.45, 1.3):
                cyl(node, I("white"), (s * 11.6, y + level, z - 0.75), (s * 11.6, y + level, z + 0.75), 0.4, n=10)
                cyl(node, I("black"), (s * 11.6, y + level, z - 0.08), (s * 11.6, y + level, z + 0.08), 0.41, n=10)
        big(node, Mat("steel"), "raft_rack", (s * 11.1, y, 101.2), (s * 12.1, y + 0.1, 105.0))
        M.collide("life_rafts", (s * 11.15, y, 101.2), (s * 12.05, y + 1.75, 105.0), world=False)
        console(node, s * 6.2, 121.0, y, 0, w=1.4, region="console", screen=None, seat=False)
    decal(node, I("patch"), (-3.6, y + 0.7, 70.9), (0, 0, 1), 0.55, 0.55, lift=0.01)
    for s in (1, -1):
        # paint and rope lockers, line racks and spare gear
        shelves(node, min(s * 7.6, s * 11.4), max(s * 7.6, s * 11.4), 94.6, y, 40 + s)
        shelves(node, min(s * 7.6, s * 11.4), max(s * 7.6, s * 11.4), 97.4, y, 50 + s)
        big(node, Mat("wall"), "chain_locker", (s * 0.9, y, 133.0), (s * 3.3, y + 1.7, 136.0))    # inboard of the cables
        decal(node, I("door"), (s * 2.1, y + 0.85, 133.0), (0, 0, -1), 0.9, 1.5)
        for k in range(6):
            x = s * (9.4 - 0.9 * (k % 3))
            z = 110.6 + 0.9 * (k // 3)
            cyl(node, I("olive"), (x, y, z), (x, y + 1.0, z), 0.38, n=10)
        M.collide("fore_drums", (min(s * 7.2, s * 9.8), y, 110.2), (max(s * 7.2, s * 9.8), y + 1.0, 111.9), world=False)
        for k in range(3):
            z = 128.6 + 1.9 * k
            x = s * 7.6
            cyl(node, I("steel"), (x - s * 0.1, y + 1.0, z - 0.66), (x - s * 0.1, y + 1.0, z + 0.66), 0.2, n=8)
            cyl(node, I("canvas"), (x - s * 0.1, y + 1.0, z - 0.45), (x - s * 0.1, y + 1.0, z + 0.45), 0.55, n=12)
            for dz in (-0.55, 0.55):
                box(node, I("yellow"), (x - 0.35, y, z + dz - 0.05), (x + 0.15, y + 1.1, z + dz + 0.05))
            M.collide("line_reel", (x - 0.65, y, z - 0.65), (x + 0.45, y + 1.55, z + 0.65), world=False)


def rhib(node, x, z, y):
    """A rigid inflatable boat on its cradle, bow forward."""
    side = [(-1.15, -3.3), (-1.2, 0.6), (-0.95, 2.2), (-0.45, 3.0), (0.0, 3.35), (0.45, 3.0), (0.95, 2.2), (1.2, 0.6),
            (1.15, -3.3)]
    tube(node, I("black"), [(x + a, y + 1.05, z + b) for a, b in side], 0.34, n=10)
    face(node, I("steel"), [(x + a * 0.9, y + 0.85, z + b) for a, b in side], (0, 1, 0))
    keel = [(x, y + 0.35, z - 3.2), (x, y + 0.35, z + 1.6), (x, y + 0.85, z + 3.1)]
    for s in (-1, 1):
        face(node, I("white"), [keel[0], keel[1], (x + s * 1.05, y + 0.85, z + 1.6), (x + s * 1.05, y + 0.85, z - 3.2)],
             (s, -1, 0))
        face(node, I("white"), [keel[1], keel[2], (x + s * 1.05, y + 0.85, z + 1.6)], (s, -1, 0.5))
    face(node, I("white"), [keel[0], (x - 1.05, y + 0.85, z - 3.2), (x + 1.05, y + 0.85, z - 3.2)], (0, 0, -1))
    box(node, I("black"), (x - 0.35, y + 0.85, z - 0.5), (x + 0.35, y + 1.75, z + 0.3))
    box(node, I("black"), (x - 0.28, y + 0.85, z - 3.75), (x + 0.28, y + 1.85, z - 3.2))
    box(node, I("leather"), (x - 0.3, y + 0.85, z - 1.7), (x + 0.3, y + 1.3, z - 0.9))
    for dz in (-2.2, 0.6, 2.0):
        for s in (-1, 1):
            bar(node, I("yellow"), (x + s * 1.1, y, z + dz), (x + s * 0.5, y + 0.55, z + dz), 0.14)
        box(node, I("yellow"), (x - 1.15, y, z + dz - 0.08), (x + 1.15, y + 0.12, z + dz + 0.08))
    M.collide("rhib", (x - 1.5, y, z - 3.75), (x + 1.5, y + 1.75, z + 3.4), world=False)


def fantail_fill():
    node, y = "interior_fantail", HANGAR
    rhib(node, 13.6, -149.4, y)
    for x in (-4.6, -1.9):
        big(node, Mat("int", region="olive"), "engine_can", (x - 0.85, y, -158.6), (x + 0.85, y + 1.35, -154.4))
        for z in (-157.9, -156.5, -155.1):
            box(node, I("black"), (x - 0.88, y + 0.2, z - 0.07), (x + 0.88, y + 1.38, z + 0.07))
    big(node, Mat("steel"), "weld_bench", (-9.6, y, -140.8), (-6.4, y + 0.9, -139.9), mats={"+y": I("black")})
    decal(node, I("gauges"), (-8.0, y + 1.7, -139.4), (0, 0, -1), 2.4, 1.1)
    for s in (1, -1):
        z = -161.2
        x = s * 15.6
        cyl(node, I("canvas"), (x, y + 0.95, z - 0.4), (x, y + 0.95, z + 0.4), 0.65, n=14)
        for dz in (-0.48, 0.48):
            cyl(node, I("red"), (x, y + 0.95, z + dz - 0.06), (x, y + 0.95, z + dz + 0.06), 0.82, n=14)
            bar(node, I("yellow"), (x, y, z + dz), (x, y + 0.95, z + dz), 0.16)
        M.collide("hose_reel", (x - 0.85, y, z - 0.55), (x + 0.85, y + 1.8, z + 0.55), world=False)


def build():
    second_forward()
    gallery_more()
    cross_passage_fill()
    combat_fill()
    ready_fill()
    island_fill()
    forecastle_fill()
    fantail_fill()

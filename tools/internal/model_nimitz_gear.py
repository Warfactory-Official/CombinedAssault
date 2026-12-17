"""Gear standing about the Nimitz's decks: tractors, the fire truck and crash crane, weapon and start carts, tool
chests. No aircraft are modelled; the hangar is left clear for the vehicles that are parked in it.
"""
import numpy as np

import model_nimitz as N
from model_nimitz import DECK, HANGAR, M, Mat, bar, box, cyl, decal, tube, v3, yaw
from model_nimitz_interior import I

HANGAR_NODE = "interior_gear"
DECK_NODE = "19_FITTINGS"


class Frame:
    def __init__(self, x, y, z, facing):
        self.base, self.turn = v3((x, y, z)), yaw(facing)

    def __call__(self, p):
        return self.base + self.turn @ v3(p)

    def way(self, p):
        return self.turn @ v3(p)

    def collide(self, name, lo, hi, world=False):
        a, b = self(lo), self(hi)
        M.collide(name, np.minimum(a, b), np.maximum(a, b), world=world)


# ------------------------------------------------------------------ gear

def gear(ext):
    """Colour lookup for gear that stands either on the open deck or inside."""
    if ext:
        table = {"yellow": "yellow", "black": "black", "red": "red", "white": "white", "olive": "green",
                 "steel": "darkgrey"}
        return lambda name: Mat("ext", "fittings", table[name])
    return I


def wheels(node, at, c, xs, zs, radius, width):
    for x in xs:
        for z in zs:
            cyl(node, c("black"), at((x - width / 2, radius, z)), at((x + width / 2, radius, z)), radius, n=12)


def part(node, at, mat, lo, hi):
    a, b = at(lo), at(hi)
    box(node, mat, np.minimum(a, b), np.maximum(a, b))


def tow_tractor(node, x, y, z, facing, ext=False):
    at, c = Frame(x, y, z, facing), gear(ext)
    part(node, at, c("yellow"), (-1.05, 0.35, -1.95), (1.05, 1.05, 1.95))
    part(node, at, c("yellow"), (-1.0, 1.05, -1.9), (-0.25, 1.5, -0.4))
    part(node, at, c("black"), (0.15, 1.05, -0.5), (0.75, 1.2, 0.1))
    part(node, at, c("black"), (0.15, 1.2, -0.62), (0.75, 1.75, -0.5))
    part(node, at, c("black"), (-1.1, 0.55, 1.95), (1.1, 0.75, 2.12))
    wheels(node, at, c, (-0.98, 0.98), (-1.25, 1.25), 0.46, 0.34)
    at.collide("tractor", (-1.15, 0.0, -2.0), (1.15, 1.5, 2.1), world=ext)


def fire_truck(node, x, y, z, facing, ext=False):
    at, c = Frame(x, y, z, facing), gear(ext)
    part(node, at, c("yellow"), (-1.1, 0.45, -2.1), (1.1, 1.35, 2.1))
    part(node, at, c("white"), (-1.05, 1.35, -2.05), (1.05, 2.15, 0.35))
    part(node, at, c("yellow"), (-1.0, 1.35, 0.75), (1.0, 1.65, 2.0))
    part(node, at, c("black"), (-0.9, 1.65, 0.72), (0.9, 2.25, 0.85))
    for s in (-1, 1):
        part(node, at, c("red"), (s * 1.06, 1.45, -1.8), (s * 1.12, 2.0, -0.4))
    cyl(node, c("red"), at((0, 2.15, -0.5)), at((0, 2.45, -0.5)), 0.22, n=10)
    cyl(node, c("steel"), at((0, 2.45, -0.6)), at((0, 2.62, 0.6)), 0.11, n=8, r1=0.07)
    wheels(node, at, c, (-1.02, 1.02), (-1.35, 1.35), 0.52, 0.36)
    at.collide("fire_truck", (-1.2, 0.0, -2.15), (1.2, 2.2, 2.15), world=ext)


def crash_crane(x, y, z, facing):
    """The deck's wrecker, for lifting a crashed aircraft clear."""
    node, at, c = DECK_NODE, Frame(x, y, z, facing), gear(True)
    part(node, at, c("yellow"), (-1.35, 0.8, -3.0), (1.35, 1.75, 3.0))
    part(node, at, c("yellow"), (-1.3, 1.75, -2.9), (1.3, 2.75, -0.7))
    part(node, at, c("black"), (0.35, 1.75, 1.7), (1.25, 2.9, 2.85))
    bar(node, c("yellow"), at((-0.4, 2.7, -1.8)), at((-0.4, 6.7, 2.6)), 0.55)
    bar(node, c("steel"), at((-0.4, 2.1, 0.4)), at((-0.4, 4.9, 0.65)), 0.24)
    bar(node, c("black"), at((-0.4, 6.7, 2.6)), at((-0.4, 4.3, 2.75)), 0.14)
    part(node, at, c("black"), (-0.58, 4.0, 2.6), (-0.22, 4.35, 2.9))
    for s in (-1, 1):
        part(node, at, c("steel"), (s * 1.35, 0.95, -2.4), (s * 1.42, 1.5, 2.4))
    wheels(node, at, c, (-1.45, 1.45), (-1.95, 1.95), 0.8, 0.55)
    at.collide("crash_crane", (-1.75, 0.0, -3.05), (1.75, 2.9, 3.05), world=True)


def bomb_cart(node, x, y, z, facing, ext=False):
    at, c = Frame(x, y, z, facing), gear(ext)
    part(node, at, c("yellow"), (-0.75, 0.42, -1.5), (0.75, 0.55, 1.5))
    wheels(node, at, c, (-0.78, 0.78), (-1.1, 1.1), 0.27, 0.16)
    bar(node, c("black"), at((0, 0.48, 1.5)), at((0, 0.55, 2.2)), 0.08)
    for dx in (-0.42, 0.0, 0.42):
        cyl(node, c("olive"), at((dx, 0.74, -0.8)), at((dx, 0.74, 0.65)), 0.19, n=10)
        cyl(node, c("olive"), at((dx, 0.74, 0.65)), at((dx, 0.74, 1.2)), 0.19, n=10, r1=0.03)
        cyl(node, c("yellow"), at((dx, 0.74, 0.42)), at((dx, 0.74, 0.52)), 0.197, n=10, caps=(False, False))
        cyl(node, c("olive"), at((dx, 0.74, -1.25)), at((dx, 0.74, -0.8)), 0.07, n=8, r1=0.19)
        part(node, at, c("steel"), (dx - 0.18, 0.73, -1.36), (dx + 0.18, 0.75, -1.1))
        part(node, at, c("steel"), (dx - 0.01, 0.55, -1.36), (dx + 0.01, 0.94, -1.1))
    at.collide("bomb_cart", (-0.9, 0.0, -1.5), (0.9, 0.95, 1.5), world=ext)


def start_cart(node, x, y, z, facing, ext=False):
    at, c = Frame(x, y, z, facing), gear(ext)
    part(node, at, c("yellow"), (-0.75, 0.35, -1.1), (0.75, 1.4, 1.1))
    part(node, at, c("black"), (-0.77, 0.6, -0.8), (0.77, 1.15, 0.8))
    cyl(node, c("steel"), at((0.35, 1.4, -0.6)), at((0.35, 1.85, -0.6)), 0.13, n=8)
    wheels(node, at, c, (-0.8, 0.8), (-0.7, 0.7), 0.3, 0.18)
    bar(node, c("black"), at((0, 0.45, 1.1)), at((0, 0.7, 1.75)), 0.08)
    tube(node, c("black"), [at((-0.78, 0.8, 0.4)), at((-1.15, 0.12, 0.7)), at((-1.1, 0.06, -0.9))], 0.07, n=5)
    at.collide("start_cart", (-0.9, 0.0, -1.15), (0.9, 1.4, 1.15), world=ext)


def tool_chest(x, z, facing):
    node, at = HANGAR_NODE, Frame(x, HANGAR, z, facing)
    part(node, at, I("red"), (-0.75, 0.15, -0.35), (0.75, 1.15, 0.35))
    for k in range(5):
        decal(node, I("steel"), at((0, 0.28 + k * 0.19, 0.35)), at.way((0, 0, 1)), 1.34, 0.035, lift=0.01)
    wheels(node, at, I, (-0.6, 0.6), (-0.22, 0.22), 0.09, 0.07)
    at.collide("tool_chest", (-0.78, 0.0, -0.38), (0.78, 1.15, 0.38))


def hangar_gear():
    for z in (-60.0, -24.0, 21.5, 46.8):
        for side in (1, -1):
            tool_chest(side * 15.85, z, -90 * side)
    tool_chest(15.85, -86.0, -90)
    for x, z in ((-9.6, -96.0), (-9.6, -103.0), (9.4, -111.0)):
        bomb_cart(HANGAR_NODE, x, HANGAR, z, 0)
    fire_truck(HANGAR_NODE, -9.8, HANGAR, -88.0, 0)
    start_cart(HANGAR_NODE, 8.6, HANGAR, 31.0, 0)
    start_cart(HANGAR_NODE, -9.0, HANGAR, -64.0, 0)
    tow_tractor(HANGAR_NODE, -9.2, HANGAR, 34.0, 0)


def deck_park():
    """Yellow gear standing clear of the landing area, the catapults and the elevators."""
    node = DECK_NODE
    for z in (-5.2, -0.6):
        tow_tractor(node, -31.7, DECK, z, 0, ext=True)
    fire_truck(node, -31.7, DECK, 5.8, 0, ext=True)
    for z in (49.0, 54.5):
        bomb_cart(node, -32.6, DECK, z, 0, ext=True)
    start_cart(node, -26.4, DECK, -80.6, 0, ext=True)
    tow_tractor(node, -25.6, DECK, -73.0, 0, ext=True)
    crash_crane(-23.2, DECK, -121.0, 0)
    tow_tractor(node, 11.6, DECK, -147.0, 0, ext=True)


def build():
    hangar_gear()
    deck_park()

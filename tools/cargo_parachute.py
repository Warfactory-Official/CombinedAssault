"""Cargo parachute pack: item glb + atlas, first-person hand clips.

mm, +Y up, ratchet face +Z (toward the player), origin = middle of the top handle.
usage: python3 tools/cargo_parachute.py [assets/combinedassault dir]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
from held_item import ASSETS, Part, breathe, hand, rot, write_clip, write_item

ROOT = Path(sys.argv[1]) if len(sys.argv) > 1 else ASSETS
OLIVE, FLAP, TAN, STEEL, DARK = (98, 108, 60), (84, 93, 53), (184, 162, 112), (146, 152, 158), (56, 58, 64)
TOP, BOTTOM, HALF, DEEP = -34, -300, 210, 120
PIVOT = np.array((0, -150.0, DEEP + 16))


def slab(part, y0, y1, w, d, cut, colour):
    """Box with its four upright edges cut."""
    ring = lambda y: [(-w, y, d - cut), (-w + cut, y, d), (w - cut, y, d), (w, y, d - cut), (w, y, -d + cut), (w - cut, y, -d),
                      (-w + cut, y, -d), (-w, y, -d + cut)]
    part.hull([ring(y0), ring(y1)], colour)


def parts():
    pack, ratchet = Part(), Part(PIVOT)
    slab(pack, BOTTOM, TOP - 44, HALF, DEEP, 28, OLIVE)
    slab(pack, TOP - 44, TOP, HALF - 14, DEEP, 28, FLAP)
    # webbing: two round the short way, one round the long way
    for x in (-110, 110):
        slab_x = (x - 19, x + 19)
        pack.box((slab_x[0], BOTTOM - 5, DEEP), (slab_x[1], TOP + 5, DEEP + 6), TAN)
        pack.box((slab_x[0], BOTTOM - 5, -DEEP - 6), (slab_x[1], TOP + 5, -DEEP), TAN)
        pack.box((slab_x[0], TOP, -DEEP), (slab_x[1], TOP + 5, DEEP), TAN)
        pack.box((slab_x[0], BOTTOM - 5, -DEEP), (slab_x[1], BOTTOM, DEEP), TAN)
    y0, y1 = PIVOT[1] - 19, PIVOT[1] + 19
    pack.box((-HALF - 6, y0, DEEP + 1), (HALF + 6, y1, DEEP + 9), TAN)
    pack.box((-HALF - 6, y0, -DEEP - 9), (HALF + 6, y1, -DEEP - 1), TAN)
    for x in (-HALF - 6, HALF):
        pack.box((x, y0, -DEEP - 1), (x + 6, y1, DEEP + 1), TAN)
    # handle
    pack.box((-62, -8, -13), (62, 8, 13), TAN)
    for x in (-62, 46):
        pack.box((x, TOP, -13), (x + 16, -8, 13), TAN)
    # ratchet: frame on the pack, lever about PIVOT
    for x in (-34, 26):
        pack.box((x, PIVOT[1] - 34, DEEP + 9), (x + 8, PIVOT[1] + 34, DEEP + 26), STEEL)
    for x in (-24, 16):
        ratchet.box((x, PIVOT[1] - 8, PIVOT[2] - 6), (x + 8, PIVOT[1] + 92, PIVOT[2] + 8), STEEL)
    ratchet.box((-28, PIVOT[1] + 92, PIVOT[2] - 8), (28, PIVOT[1] + 116, PIVOT[2] + 10), DARK)
    return {'pack': pack, 'ratchet': ratchet}


SCALE = 0.8
OPEN, PULL, CLOSE = 0.9, 0.6, 0.45
WHOLE = np.zeros(3), np.eye(3)
FOLDED, UPRIGHT, PULLED = ((PIVOT, rot(x=a)) for a in (0, 12, 82))
CARRY = np.array((0.24, -0.17, -0.55)), rot(x=6, y=28, z=-3)
HELD = np.array((0.05, -0.05, -0.47)), rot(x=8, y=4, z=0)
ON_HULL = np.array((0.02, 0.02, -0.57)), rot(x=2, y=2, z=0)
BELOW = np.array((0.30, -0.75, -0.40)), rot(x=30, y=30, z=-15)
GONE = np.array((0.05, -0.80, -0.55)), rot(x=25, y=4, z=0)
R_HANDLE = (20, -10, 14), hand((-0.6, -0.2, -0.75), (0.1, -0.95, 0.2))
L_REST = np.array((-0.34, -0.62, -0.20)), hand((0.2, 0.3, -1), (1, 0, 0), True)
L_SIDE = (-HALF - 18, -200, 90), hand((0.3, 0.25, -0.9), (0.95, 0, 0.3), True)


def on_lever(lever):
    """Right fist on the lever's bar."""
    m = lever[1]
    return PIVOT + m @ np.array((14, 104, 30)), hand((-0.35, 0.35, -0.85), (-0.2, -0.85, -0.4))


def write_clips():
    def write(name, seconds, pack, right=((0, R_HANDLE, True),), left=((0, L_REST, False),), ratchet=((0, FOLDED),), **more):
        write_clip(ROOT, f'cargo_parachute_{name}', seconds, pack, SCALE, right, left, {'pack': [(0, WHOLE)], 'ratchet': ratchet}, **more)

    write('idle', 4.0, [(0, CARRY)], sway=breathe)
    write('draw', 0.6, [(0, BELOW), (0.42, (CARRY[0] + (0, 0.02, 0), CARRY[1] @ rot(x=-6))), (0.6, CARRY)],
          cam=[(0, (0, 0, 0)), (0.3, (0.4, 0.8, 0)), (0.6, (0, 0, 0))])
    a, b = OPEN, OPEN + PULL
    down = a + PULL * 0.45
    tug = lambda t: ((0, -0.012 * p, 0.010 * p), (1.5 * p, 0, 0)) if (p := math.sin(math.pi * min(max((t - a) / PULL, 0), 1)) ** 2) else ((0, 0, 0), (0, 0, 0))
    write('fit', OPEN + PULL + CLOSE,
          [(0, CARRY), (0.24, HELD), (0.34, HELD), (0.56, ON_HULL), (b, ON_HULL), (b + 0.12, ON_HULL), (b + CLOSE, GONE)],
          right=[(0, R_HANDLE, True), (0.58, R_HANDLE, True), (a - 0.06, on_lever(UPRIGHT), True), (a, on_lever(UPRIGHT), True),
                 (down, on_lever(PULLED), True), (b, on_lever(UPRIGHT), True), (b + 0.2, R_HANDLE, True)],
          left=[(0, L_REST, False), (0.24, L_SIDE, True)],
          ratchet=[(0, FOLDED), (a - 0.06, FOLDED), (a, UPRIGHT), (down, PULLED), (b, UPRIGHT), (b + 0.15, FOLDED)],
          cam=[(0, (0, 0, 0)), (0.5, (0, 0, 0)), (0.6, (0, -0.8, 0)), (0.75, (0, 0, 0)), (a, (0, 0, 0)), (down, (0, 0.7, 0.3)), (b, (0, 0, 0))],
          sway=tug)


if __name__ == '__main__':
    write_item(ROOT, 'cargo_parachute', parts(), 128, {})
    write_clips()

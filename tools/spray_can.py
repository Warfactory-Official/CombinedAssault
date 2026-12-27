"""Spray can: item glb + atlas, first-person hand clips.

mm, +Y up, nozzle -Z, origin = middle of the can.
usage: python3 tools/spray_can.py [assets/combinedassault dir]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
from held_item import ASSETS, Part, breathe, hand, rot, write_clip, write_item

ROOT = Path(sys.argv[1]) if len(sys.argv) > 1 else ASSETS
RED, WHITE, DARK, STEEL, GREY = (178, 52, 46), (222, 220, 212), (54, 52, 60), (150, 156, 162), (108, 110, 118)
UP, R, SIDES = (0, 1, 0), 34, 8


def parts():
    can = Part(texel=5)
    for y0, y1, r, colour in ((-95, -88, R + 1.5, STEEL), (-88, -34, R, RED), (-34, 6, R, WHITE), (6, 52, R, RED), (52, 58, R + 1.5, STEEL)):
        can.prism([((0, y0, 0), UP, r), ((0, y1, 0), UP, r)], colour, SIDES)
    can.prism([((0, 58, 0), UP, R - 2), ((0, 74, 0), UP, 16)], DARK, SIDES)
    can.prism([((0, 74, 0), UP, 11), ((0, 80, 0), UP, 11)], STEEL, SIDES)
    can.box((-8, 80, -9), (8, 95, 9), WHITE)
    can.box((-3, 85, -12), (3, 90, -9), DARK)
    return {'can': can}


SCALE = 1.15
OPEN, SWEEP, CLOSE = 1.1, 1.6, 0.5
WHOLE = np.zeros(3), np.eye(3)
CARRY = np.array((0.20, -0.17, -0.50)), rot(x=6, y=14, z=-8)
RAISED = np.array((0.15, -0.09, -0.48)), rot(x=4, y=12, z=-14)
AIMED = np.array((0.13, -0.06, -0.56)), rot(x=-4, y=8, z=-4)
BELOW = np.array((0.28, -0.70, -0.32)), rot(x=35, y=20, z=-25)
GRIP = (26, -22, 34), hand((-0.45, 0.25, -0.85), (-0.85, 0.1, 0.45))
L_REST = np.array((-0.34, -0.62, -0.20)), hand((0.2, 0.3, -1), (1, 0, 0), True)


def write_clips():
    def write(name, seconds, can, **more):
        write_clip(ROOT, f'spray_can_{name}', seconds, can, SCALE, [(0, GRIP, True)], [(0, L_REST, False)], {'can': [(0, WHOLE)]}, **more)

    write('idle', 4.0, [(0, CARRY)], sway=breathe)
    write('draw', 0.4, [(0, BELOW), (0.28, (CARRY[0] + (0, 0.015, 0), CARRY[1])), (0.4, CARRY)])
    a, b = OPEN, OPEN + SWEEP

    def motion(t):
        shake = min(max((t - 0.12) / 0.1, 0), 1) * min(max((0.82 - t) / 0.1, 0), 1)
        s = math.sin(2 * math.pi * 5 * (t - 0.12)) * shake
        sweep = min(max((t - a + 0.15) / 0.15, 0), 1) * min(max((b + 0.15 - t) / 0.15, 0), 1)
        w = 2 * math.pi * (t - a) / SWEEP
        return (0.075 * math.sin(w) * sweep, 0.035 * s + 0.022 * math.sin(2 * w) * sweep, 0), (9 * s, -9 * math.sin(w) * sweep, 5 * s)

    write('spray', OPEN + SWEEP + CLOSE,
          [(0, CARRY), (0.14, RAISED), (0.80, RAISED), (a, AIMED), (b, AIMED), (b + CLOSE, CARRY)], sway=motion)


if __name__ == '__main__':
    write_item(ROOT, 'spray_can', parts(), 64, {})
    write_clips()

"""Fuel can: item glb + atlas, first-person hand clips.

mm, +Y up, spout -Z, origin = middle grip bar.
usage: python3 tools/fuel_can.py [assets/combinedassault dir]
"""
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
from held_item import ASSETS, Part, breathe, hand, rot, write_clip, write_item

ROOT = Path(sys.argv[1]) if len(sys.argv) > 1 else ASSETS
OLIVE, SEAM, STEEL, YELLOW, RUBBER = ((101, 109, 62), (84, 91, 54), (138, 146, 152), (222, 170, 46), (52, 54, 62))


def outline(grow, x):
    """Side silhouette, counter-clockwise from +X; front top corner cut for the neck."""
    z0, z1, y0, y1, g = -170, 170, -425, -42, grow
    pts = [(y0 - g, z1 - 30), (y0 - g, z0 + 30), (y0 + 30, z0 - g), (y1 - 74, z0 - g), (y1 + g, z0 + 62), (y1 + g, z1 - 34),
           (y1 - 34, z1 + g), (y0 + 30, z1 + g)]
    return [(x, y, z) for y, z in pts]


def pressing(rgb, level):
    """Stamped X in a raised frame, yellow."""
    h, w = level.shape
    top, bottom, left, right = 11, h - 6, 6, w - 6
    for y in range(top, bottom):
        t = (y - top) / (bottom - 1 - top)
        for x in (left + t * (right - 1 - left), right - 1 - t * (right - 1 - left)):
            x = round(x)
            rgb[y, x - 1:x + 2], level[y, x - 1:x + 2] = YELLOW, 4
            if y + 1 < bottom and tuple(rgb[y + 1, x]) != YELLOW:
                level[y + 1, x - 1:x + 2] = 2
    level[top - 1, left:right], level[bottom, left:right] = 2, 5
    level[top:bottom, left - 1], level[top:bottom, right] = 3, 5


NECK = np.array((0, 0.62, -0.78))
NECK /= np.linalg.norm(NECK)
MOUTH = np.array((0, -80.0, -146.0))
STOW = np.array((0, -165.0, 196.0))


def parts():
    body, cap, spout = Part((0, 0, 0)), Part(MOUTH + NECK * 30 + (0, 24, 18)), Part(MOUTH + NECK * 30)
    body.hull([outline(0, -76), outline(0, 76)], OLIVE, pressing)
    body.hull([outline(7, -5), outline(7, 5)], SEAM)
    for x in (-48, 0, 48):
        body.box((x - 9, -10, -62), (x + 9, 9, 96), OLIVE)
    for z in (-62, 80):
        body.box((-57, -44, z), (57, -10, z + 16), SEAM)
    body.prism([(MOUTH, NECK, 30), (MOUTH + NECK * 26, NECK, 30)], STEEL)
    c = MOUTH + NECK * 26
    cap.prism([(c, NECK, 35), (c + NECK * 17, NECK, 35)], YELLOW)
    lever = c + NECK * 20
    cap.prism([(lever + (0, 30, 24), (0, -0.78, -0.62), 9), (lever + (0, -26, -20), (0, -0.78, -0.62), 9)], RUBBER, 4)
    # rest = seated in the neck; stowed on the back edge by the clips and by STOWED
    s = MOUTH + NECK * 24
    bend = s + NECK * 110
    tip = np.array((0, 0.1, -1.0))
    spout.prism([(s, NECK, 33), (s + NECK * 20, NECK, 33)], YELLOW)
    spout.prism([(s + NECK * 20, NECK, 17), (bend, NECK + tip, 16), (bend + tip * 95, tip, 13)], STEEL)
    return {'body': body, 'cap': cap, 'spout': spout}


def stowed_spout():
    """Tube down the back edge, collar up."""
    return STOW, rot(x=-129)


SCALE = 0.8
OPEN, FLOW, CLOSE = 1.0, 0.8, 0.9
CARRY = np.array((0.22, -0.16, -0.58)), rot(x=3, y=40, z=-3)
READY = np.array((0.10, -0.10, -0.60)), rot(x=-6, y=56, z=-3)
TIPPED = np.array((0.16, 0.00, -0.68)), rot(x=-58, y=-42, z=4)
BELOW = np.array((0.30, -0.75, -0.35)), rot(x=35, y=30, z=-15)
RIGHT_GRIP = (-30, -14, 20), hand((-0.9, -0.45, -0.1), (0.4, -0.9, 0))
# left hand goals, can space
CAP_PIVOT = MOUTH + NECK * 30 + (0, 24, 18)
L_CAP = CAP_PIVOT + NECK * 34 + (-22, 0, 0), hand((0.75, -0.25, -0.6), (0.2, -0.9, 0.3), True)
L_STOW = STOW + (-6, -8, 26), hand((0.8, -0.1, -0.6), (0.4, 0, -0.9), True)
L_SPOUT = MOUTH + NECK * 78 + (-26, 0, 0), hand((0.75, -0.1, -0.65), (0.6, -0.5, 0.4), True)
L_BASE = np.array((10, -440, -20)), TIPPED[1].T @ hand((0.45, 0.65, -0.6), (0.7, 0.3, -0.5), True)
L_REST = np.array((-0.34, -0.62, -0.20)), hand((0.2, 0.3, -1), (1, 0, 0), True)
WHOLE = np.zeros(3), np.eye(3)
SEATED = MOUTH + NECK * 30, np.eye(3)
CAP_SHUT = CAP_PIVOT, np.eye(3)
CAP_OPEN = CAP_PIVOT, rot(x=118)


def write_clips():
    def write(name, seconds, can, left, cap=((0, CAP_SHUT),), spout=((0, stowed_spout()),), **more):
        write_clip(ROOT, f'fuel_can_{name}', seconds, can, SCALE, [(0, RIGHT_GRIP, True)], left,
                   {'body': [(0, WHOLE)], 'cap': cap, 'spout': spout}, **more)

    write('idle', 4.0, [(0, CARRY)], [(0, L_REST, False)], sway=breathe)
    over = CARRY[0] + (0, 0.02, 0), CARRY[1] @ rot(x=-7)
    write('draw', 0.6, [(0, BELOW), (0.4, over), (0.6, CARRY)], [(0, L_REST, False)],
               cam=[(0, (0, 0, 0)), (0.3, (0.4, 0.8, 0)), (0.6, (0, 0, 0))])
    lift = STOW + (-10, 60, 60), stowed_spout()[1]
    ahead = SEATED[0] + NECK * 70 + (-15, 0, 0), rot(x=-8)
    grab = lambda p: (p[0] + (L_SPOUT[0] - SEATED[0]), L_SPOUT[1])
    a, b = OPEN, OPEN + FLOW
    glug = lambda t: ((0, 0, 0), (0, 0, 0)) if not a < t < b else (
        (0, 0.005 * math.sin(4 * math.pi * (t - a) / FLOW), 0), (1.6 * math.sin(4 * math.pi * (t - a) / FLOW), 0, 0.9 * math.sin(2 * math.pi * (t - a) / FLOW)))
    write('pour', OPEN + FLOW + CLOSE,
               [(0, CARRY), (0.16, READY), (0.68, READY), (a, TIPPED), (b, TIPPED), (b + 0.28, READY), (b + 0.72, READY), (b + CLOSE, CARRY)],
               [(0, L_REST, False), (0.16, L_CAP, True), (0.27, (L_CAP[0] + (-10, 40, 40), L_CAP[1]), True), (0.38, L_STOW, True),
                (0.54, grab(ahead), True), (0.64, L_SPOUT, True), (0.70, L_SPOUT, True), (a - 0.04, L_BASE, True), (b, L_BASE, True),
                (b + 0.24, L_SPOUT, True), (b + 0.34, grab(ahead), True), (b + 0.50, L_STOW, True),
                (b + 0.62, (L_CAP[0] + (-10, 40, 40), L_CAP[1]), True), (b + 0.70, L_CAP, True), (b + CLOSE, L_REST, False)],
               cap=[(0, CAP_SHUT), (0.17, CAP_SHUT), (0.27, CAP_OPEN), (b + 0.61, CAP_OPEN), (b + 0.69, CAP_SHUT)],
               spout=[(0, stowed_spout()), (0.38, stowed_spout()), (0.43, lift), (0.54, ahead), (0.64, SEATED), (b + 0.24, SEATED),
                      (b + 0.34, ahead), (b + 0.45, lift), (b + 0.50, stowed_spout())],
               cam=[(0, (0, 0, 0)), (0.17, (0, 0.6, 0)), (0.3, (0, 0, 0)), (0.66, (0, 0.9, 0)), (a, (0, 1.6, 0.8)), (b, (0, 1.6, 0.8)),
                    (b + 0.3, (0, 0, 0)), (b + 0.69, (0, 0.6, 0)), (b + CLOSE, (0, 0, 0))],
               sway=glug)


if __name__ == '__main__':
    write_item(ROOT, 'fuel_can', parts(), 128, {'spout': stowed_spout()})
    write_clips()

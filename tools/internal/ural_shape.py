"""Surfaces of the Ural-4320's cab, bonnet and nose, read off a 1:76 five-view drawing over its wheelbase (3.525 + 1.400 m), at life size.

Frame: pack (x port, y up, z forward), metres, ground at y 0. Every map takes the coordinates its panels are cut and painted in:
    side(z, y)      cab flank and doors
    rear(u, y)      back wall, u metres from the middle round the corner to the doorway
    screen(u, v)    windscreen: u -1..1 across, v 0..1 up; two panes meeting at a shallow angle, bent back at their ends
    hood(s, z)      bonnet, its side panels and the scuttle: s metres from the middle round to the flank
    nose(x, y)      grille
    roof(x, z)
"""
import math

import numpy as np

from truck_kit import linear, ramp, smooth, v3

AXLES = (2.521, -1.004, -2.408)
TRACK, WHEEL_R = 1.004, 0.605
BELT = 1.995                                # edge under the windows
DOOR_F, DOOR_R = 1.905, 1.075               # the doorway
GUTTER = 2.560                              # under the roof's drip rail
ROOF_TOP = 2.712
BACK = 0.905                                # outer face of the back wall, below the belt
FLOOR = 1.120                               # cab floor, under its mat
BED_F, BED_R, BED_X, BED_Y = 0.300, -3.560, 1.300, 1.330       # load bed: ends, half width, floor

cab_half = smooth([(1.08, 0.985), (1.40, 1.000), (1.70, 0.998), (1.97, 0.976), (2.02, 0.962), (2.56, 0.905)])


def draw_in(z):
    """The cab narrows towards the windscreen."""
    return 0.055 * min(1.3, max(0.0, (z - 1.10) / 0.90))


def side(z, y, d=0.0):
    return v3((cab_half(y) - draw_in(z) - d, y, z))


def door_front(y):
    """Front edge of the door: upright to the belt, then along the pillar."""
    return DOOR_F - 0.060 * max(0.0, (y - 2.02) / 0.528)


# ------------------------------------------------------------------ back wall

zr = smooth([(1.08, BACK), (1.99, BACK), (2.10, 0.915), (2.56, 0.985)])
_rr = linear([(1.99, 0.130), (2.56, 0.080)])
U_FLAT, U_TURN, U_SIDE = 0.850, 0.200, 0.040


def rear(u, y, d=0.0):
    s, u = (1 if u >= 0 else -1), abs(u)
    w, r = cab_half(y), _rr(y)
    if u <= U_FLAT:
        p = (u / U_FLAT * (w - r), y, zr(y) + d)
    elif u <= U_FLAT + U_TURN:
        a = (u - U_FLAT) / U_TURN * math.pi / 2
        p = (w - r + (r - d) * math.sin(a), y, zr(y) + r - (r - d) * math.cos(a))
    else:
        z0 = zr(y) + r
        p = (w - d, y, z0 + (DOOR_R - z0) * (u - U_FLAT - U_TURN) / U_SIDE)
    return v3((s * p[0], p[1], p[2]))


# ------------------------------------------------------------------ windscreen

def setback(x):
    """How far the glass lies behind its middle."""
    x = abs(x)
    return 0.116 * x + 0.075 * max(0.0, (x - 0.70) / 0.175) ** 2


def screen(u, v, d=0.0):
    x = u * (0.875 - 0.065 * v)
    return v3((x, 2.065 + 0.478 * v - 0.25 * d, 2.100 - 0.118 * v - setback(x) - 0.97 * d))


def out_screen(p):
    return v3((p[0] * 0.5 * max(0.0, abs(p[0]) - 0.6), 0.25, 1.0))


# ------------------------------------------------------------------ bonnet

SHOULDER = 1.700                            # seam between bonnet and side panel
SKIRT = 1.532                               # foot of the side panel, on the wing
HOOD_F, HOOD_R = 3.555, 2.303
hood_half = smooth([(1.80, 0.950), (1.905, 0.944), (2.10, 0.915), (2.303, 0.876), (2.83, 0.757), (3.31, 0.602), (3.555, 0.505), (3.60, 0.490)])
hood_top = smooth([(1.85, 2.046), (2.10, 2.030), (2.303, 2.012), (2.50, 1.998), (2.83, 1.965), (3.10, 1.925), (3.31, 1.885), (3.45, 1.845), (3.555, 1.800), (3.60, 1.780)])
_P = 3.0
_a = np.linspace(0, math.pi / 2, 1500)
_hx, _hy = np.sin(_a) ** (2 / _P), np.cos(_a) ** (2 / _P)
_s = np.concatenate([[0], np.cumsum(np.hypot(np.diff(_hx * 0.80), np.diff(_hy * 0.30)))])
S_TOP = float(_s[-1])                       # s of the shoulder
S_FOOT = S_TOP + SHOULDER - SKIRT


def bulge(x, z):
    """Raised middle of the lid."""
    k = 0.180 + 0.055 * (3.55 - z) / 1.25
    return 0.012 * (1 - ramp(abs(x), k - 0.016, k + 0.020)) * (1 - ramp(z, 3.40, 3.54)) * ramp(z, 2.32, 2.44)


def hood(s, z, d=0.0):
    w, t = hood_half(z), hood_top(z)
    if s >= S_TOP:
        return v3((w - d, SHOULDER - (s - S_TOP), z))
    x, y = float(np.interp(s, _s, _hx)), float(np.interp(s, _s, _hy))
    k = (1 - d / 0.30) if d else 1.0
    return v3((w * x - d * x, SHOULDER + (t - SHOULDER) * y * k + bulge(w * x, z), z))


def s_x(x, z):
    """s of the bonnet's point x from the middle."""
    return float(np.interp(min(1.0, abs(x) / hood_half(z)), _hx, _s))


def out_hood(p):
    return v3((p[0] * 1.1, max(0.0, p[1] - 1.66) * 4, 0.0))


# ------------------------------------------------------------------ nose

NOSE_X = 0.505
NOSE_Y = (1.150, SHOULDER)
nose_z = smooth([(1.13, 3.638), (1.30, 3.675), (1.50, 3.695), (1.60, 3.690), (1.70, 3.665)])


def nose(x, y, d=0.0):
    return v3((x, y, nose_z(y) - 0.050 * min(1.0, abs(x) / NOSE_X) ** 4 - d))


# ------------------------------------------------------------------ roof

RIBS = (0.0, 0.200, 0.400, 0.600)


def roof(x, z):
    rib = 0.010 * sum(1 - ramp(abs(abs(x) - c), 0.014, 0.030) for c in RIBS) * ramp(z, 1.03, 1.07) * (1 - ramp(z, 1.78, 1.82))
    return v3((x, ROOF_TOP - 0.024 * (abs(x) / 0.80) ** 2 - 0.022 * ((z - 1.48) / 0.45) ** 2 + rib, z))


def plan(n=5):
    """Drip rail seen from above, port half from the front's middle to the back's: (x, z)."""
    front = [(x, 1.982 - setback(x) + 0.052) for x in (0.0, 0.20, 0.40, 0.58, 0.70, 0.78)]
    pts = front + [(cab_half(2.56) - draw_in(1.80) + 0.014, 1.790)]
    pts += [(cab_half(2.56) - draw_in(z) + 0.014, z) for z in (1.60, 1.35, 1.12)]
    c, r = cab_half(2.56) + 0.014, 0.095
    pts += [(c - r + r * math.cos(a), zr(2.56) - 0.014 + r - r * math.sin(a)) for a in np.linspace(0, math.pi / 2, n)]
    return pts + [(x, zr(2.56) - 0.014) for x in (0.50, 0.25, 0.0)]


# ------------------------------------------------------------------ wings

def wing_out(z):
    """Outer edge of the wing."""
    return float(np.interp(z, (2.972, 3.535), (1.175, 0.985)))


WING = [(3.535, 1.536), (3.30, 1.538), (2.97, 1.538), (2.64, 1.538), (2.38, 1.537), (2.26, 1.530), (2.175, 1.506), (2.110, 1.455), (2.050, 1.370), (1.985, 1.245),
                      (1.915, 1.105), (1.840, 0.970), (1.765, 0.840), (1.712, 0.765), (1.690, 0.725)]

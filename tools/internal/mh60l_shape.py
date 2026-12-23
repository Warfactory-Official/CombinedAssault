"""Fuselage of the MH-60L as a surface: tube(s, z, d), s metres round from the top at the cabin's girth, d metres in from the skin."""
import functools
import math

import numpy as np

import truck_kit as T
from ka52_shape import ring_point
from truck_kit import grown, norm, rounded, v3
from ural_outer import dense as _dense

BASE, CAP, TAIL = 2.32, 3.05, -12.30
FLOOR = 0.735
EYE, CABIN_EYE = (0.620, 2.050, 1.050), FLOOR + 1.345
#        z     top   low   half  widest upper lower exponent
STATIONS = [(CAP, 1.36, 0.80, 0.80, 1.06, 2.5, 2.8), (2.75, 1.49, 0.71, 0.97, 1.10, 2.6, 3.0), (2.50, 1.60, 0.65, 1.07, 1.16, 2.7, 3.4), (BASE, 1.68, 0.625, 1.12, 1.20, 2.8, 3.8),
            (2.10, 1.885, 0.61, 1.165, 1.24, 2.9, 4.2), (1.85, 2.115, 0.605, 1.20, 1.28, 3.1, 4.6), (1.60, 2.335, 0.60, 1.22, 1.32, 3.4, 5.0), (1.42, 2.470, 0.60, 1.235, 1.34, 3.7, 5.0),
            (1.25, 2.535, 0.60, 1.24, 1.35, 4.0, 5.0), (1.00, 2.560, 0.60, 1.24, 1.35, 4.0, 5.0), (-3.90, 2.560, 0.60, 1.24, 1.35, 4.0, 5.0), (-4.40, 2.540, 0.62, 1.20, 1.36, 3.7, 4.4),
            (-5.20, 2.460, 0.68, 1.04, 1.40, 3.3, 3.8), (-6.00, 2.340, 0.75, 0.84, 1.44, 3.0, 3.2), (-7.30, 2.190, 0.86, 0.63, 1.47, 2.7, 2.8), (-8.60, 2.040, 0.97, 0.50, 1.49, 2.5, 2.6),
            (-9.90, 1.890, 1.08, 0.39, 1.50, 2.4, 2.4), (-11.00, 1.770, 1.20, 0.30, 1.50, 2.3, 2.3), (TAIL, 1.640, 1.38, 0.17, 1.51, 2.2, 2.2)]
_col = lambda k, rows=STATIONS: T.smooth([(q[0], q[k]) for q in rows[::-1]])
_top_nose, _top_back = _col(1, [q for q in STATIONS if q[0] >= BASE]), _col(1, [q for q in STATIONS if q[0] <= BASE])
_rest = [_col(k) for k in range(2, 7)]


def sec(z):
    return (_top_nose(z) if z > BASE else _top_back(z), *(f(z) for f in _rest))


@functools.lru_cache(None)
def table(z):
    q = sec(z)
    a = np.unique(np.concatenate([np.linspace(0, math.pi, 181), np.linspace(0, 0.03, 20), math.pi / 2 + np.linspace(-0.03, 0.03, 20), math.pi - np.linspace(0, 0.03, 20)]))
    p = np.array([ring_point(t, q) for t in a])
    return np.concatenate([[0], np.cumsum(np.hypot(*np.diff(p, axis=0).T))]), p


G = float(table(0.0)[0][-1])


def girth(z):
    return float(table(round(z, 4))[0][-1])


def raw(s, z):
    along, p = table(round(z, 4))
    k, way = abs(s) / G * along[-1], math.copysign(1, s)
    if k > along[-1]:
        k, way = 2 * along[-1] - k, -way
    return v3((way * np.interp(k, along, p[:, 0]), np.interp(k, along, p[:, 1]), z))


def out(p):
    return v3((p[0], p[1] - sec(float(np.clip(p[2], TAIL, CAP)))[3], 0.0))


def tube(s, z, d=0.0):
    p = raw(s, z)
    if not d:
        return p
    h = 0.012
    n = norm(np.cross(raw(s + h, z) - raw(s - h, z), raw(s, z + h) - raw(s, z - h)))
    return p - (n if np.dot(n, out(p)) >= 0 else -n) * d


def flat(z, s):
    return z, s * girth(z) / G


def s_at(y, z):
    along, p = table(round(z, 4))
    return float(np.interp(-y, -p[:, 1], along) / along[-1] * G)


def s_x(x, z):
    along, p = table(round(z, 4))
    k = int(np.argmax(p[:, 0]))
    return float(np.interp(x, p[:k + 1, 0], along[:k + 1]) / along[-1] * G)


Y = lambda z, y: (z, s_at(y, z))
X = lambda z, x: (z, s_x(x, z))


def dense(loop, step=0.075, closed=True):
    return _dense(loop, step, closed)


def cut(pts, r, n=4):
    return dense(rounded(pts, r, n))


# ------------------------------------------------------------------ openings, (z, s)

CENTRE = dense(rounded([(1.470, 0.0), X(1.470, 0.270), X(2.260, 0.250), (2.260, 0.0)], [0, 0.05, 0.05, 0], 4), closed=False)[:-1]
CENTRE = [p for p in CENTRE if p[1] > 1e-6]
CENTRE = [(1.470, 0.0), *CENTRE, (2.260, 0.0)]                # half of the middle windscreen, from the plane of symmetry back to it


def whole(half):
    return half + [(z, -s) for z, s in half[-2:0:-1]]


def centre(d):
    q = grown(whole(CENTRE), d)[:len(CENTRE)]
    return [(q[0][0], 0.0), *q[1:-1], (q[-1][0], 0.0)]


SIDE = cut([X(2.255, 0.335), Y(2.190, 1.690), Y(1.455, 2.340), X(1.470, 0.355)], [0.05, 0.08, 0.07, 0.05])
CHIN = cut([Y(2.880, 1.150), Y(2.340, 1.240), Y(2.340, 0.880), Y(2.700, 0.860)], [0.05, 0.06, 0.08, 0.08])
BROW = cut([X(1.150, 0.360), X(1.120, 0.800), X(0.760, 0.800), X(0.760, 0.360)], 0.06)
DOOR = cut([Y(2.040, 0.860), Y(2.040, 1.600), Y(1.360, 2.245), Y(0.800, 2.245), Y(0.800, 0.860)], [0.14, 0.10, 0.10, 0.08, 0.10])
DOOR_PANE = cut([Y(1.940, 1.450), Y(1.940, 1.580), Y(1.315, 2.150), Y(0.895, 2.150), Y(0.895, 1.450)], [0.06, 0.08, 0.08, 0.07, 0.06])
FIXED = cut([Y(0.580, 1.240), Y(0.580, 2.100), Y(0.130, 2.100), Y(0.130, 1.240)], 0.07)
GUN = cut([Y(0.060, 1.240), Y(0.060, 2.100), Y(-0.620, 2.100), Y(-0.620, 1.240)], 0.07)
CABIN = cut([Y(-1.100, 0.820), Y(-1.100, 2.200), Y(-3.020, 2.200), Y(-3.020, 0.820)], 0.09)
CABIN_PANES = [cut([Y(z, 1.360), Y(z, 2.060), Y(z - 0.70, 2.060), Y(z - 0.70, 1.360)], 0.09) for z in (-1.260, -2.160)]
SLIDE, SLIDE_OUT, GUN_SLIDE = 1.900, 0.085, 0.660

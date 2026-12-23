"""Fuselage of the Mi-24 as a surface: tube(s, z, d), s metres round from the top at the cabin's girth, d metres in from the skin.

Cabin height > the real 1.20 m: the riders' figure is 1.62 m seated."""
import functools
import math

import numpy as np

import truck_kit as T
from truck_kit import norm, rounded, v3
from ural_outer import dense as _dense

BASE, TAIL = 5.55, -10.30
PILOT, GUNNER = (0.0, 2.500, 3.050), (0.0, 2.020, 4.420)
PILOT_FLOOR, GUNNER_FLOOR, CABIN_FLOOR = 1.155, 0.675, 0.870
CABIN = (-0.950, 2.300)
TROOP = [(s * 0.240, 2.215, z) for z in (0.700, 0.120, -0.460) for s in (1, -1)]
#        z     top   low   half   widest  upper lower exponent
STATIONS = [(BASE, 1.42, 0.740, 0.580, 1.08, 2.2, 2.6), (5.30, 1.74, 0.660, 0.650, 1.10, 2.1, 2.8), (5.05, 2.02, 0.610, 0.700, 1.12, 2.05, 3.0), (4.80, 2.24, 0.580, 0.735, 1.14, 2.0, 3.1),
            (4.50, 2.38, 0.570, 0.765, 1.16, 2.0, 3.2), (4.25, 2.415, 0.580, 0.785, 1.17, 2.0, 3.2), (4.05, 2.42, 0.600, 0.800, 1.18, 2.0, 3.2), (3.90, 2.46, 0.620, 0.812, 1.19, 2.0, 3.2),
            (3.70, 2.63, 0.650, 0.830, 1.21, 2.0, 3.3), (3.50, 2.78, 0.680, 0.850, 1.23, 2.0, 3.3), (3.25, 2.87, 0.710, 0.870, 1.26, 2.0, 3.4), (2.90, 2.92, 0.740, 0.890, 1.30, 2.1, 3.4),
            (2.60, 2.93, 0.760, 0.905, 1.36, 2.3, 3.6), (2.30, 2.88, 0.770, 0.920, 1.45, 3.0, 3.8), (1.95, 2.77, 0.770, 0.930, 1.58, 5.0, 4.2), (1.50, 2.74, 0.770, 0.930, 1.60, 5.5, 4.2),
            (-1.00, 2.74, 0.770, 0.930, 1.60, 5.5, 4.2), (-1.80, 2.80, 0.790, 0.910, 1.65, 4.5, 3.8), (-2.60, 3.02, 0.950, 0.830, 1.75, 3.6, 3.2), (-3.40, 3.20, 1.230, 0.700, 1.95, 3.0, 2.8),
            (-4.60, 3.17, 1.540, 0.530, 2.20, 2.6, 2.4), (-5.80, 3.14, 1.720, 0.440, 2.35, 2.4, 2.3), (-7.00, 3.10, 1.900, 0.360, 2.45, 2.3, 2.2), (-8.20, 3.06, 2.090, 0.270, 2.55, 2.2, 2.1),
            (-9.40, 3.00, 2.240, 0.190, 2.62, 2.1, 2.0), (TAIL, 2.95, 2.360, 0.130, 2.66, 2.0, 2.0)]
_cols = [T.smooth([(q[0], q[k]) for q in STATIONS[::-1]]) for k in range(1, 7)]


def sec(z):
    return tuple(f(z) for f in _cols)


def ring_point(a, q):
    """Point of a section at angle a from the top."""
    top, low, w, mid, nt, nb = q
    c, s = math.cos(a), math.sin(a)
    n = nt if c >= 0 else nb
    r = lambda t: math.copysign(abs(t) ** (2 / n), t)
    return w * r(s), mid + ((top - mid) if c >= 0 else (mid - low)) * r(c)


@functools.lru_cache(None)
def table(z):
    q = sec(z)
    near = np.concatenate([[0], np.geomspace(1e-6, 0.05, 30)])
    a = np.unique(np.concatenate([np.linspace(0, math.pi, 200), near, math.pi / 2 - near, math.pi / 2 + near, math.pi - near]))
    p = np.array([ring_point(t, q) for t in a])
    return np.concatenate([[0], np.cumsum(np.hypot(*np.diff(p, axis=0).T))]), p


G = float(table(1.0)[0][-1])


def girth(z):
    return float(table(round(z, 4))[0][-1])


def raw(s, z):
    along, p = table(round(z, 4))
    k = abs(s) / G * along[-1]
    side = math.copysign(1, s)
    if k > along[-1]:                                     # past the middle of the belly
        k, side = 2 * along[-1] - k, -side
    return v3((side * np.interp(k, along, p[:, 0]), np.interp(k, along, p[:, 1]), z))


def out(p):
    return v3((p[0], p[1] - sec(float(np.clip(p[2], TAIL, BASE)))[3], 0.0))


def tube(s, z, d=0.0):
    p = raw(s, z)
    if not d:
        return p
    h = 0.012
    n = norm(np.cross(raw(s + h, z) - raw(s - h, z), raw(s, z + h) - raw(s, z - h)))
    return p - (n if np.dot(n, out(p)) >= 0 else -n) * d


def flat(z, s):
    """Painter's plane of the skins: metres both ways."""
    return z, s * girth(z) / G


def s_at(y, z):
    along, p = table(round(z, 4))
    return float(np.interp(-y, -p[:, 1], along) / along[-1] * G)


def s_x(x, z):
    along, p = table(round(z, 4))
    k = int(np.argmax(p[:, 0]))
    return float(np.interp(x, p[:k + 1, 0], along[:k + 1]) / along[-1] * G)


def side_x(y, z, d=0.055):
    return float(tube(s_at(y, z), z, d)[0])


dense = lambda loop, closed=True: _dense(loop, 0.075, closed)
Y = lambda z, y: (z, s_at(y, z))
X = lambda z, x: (z, s_x(x, z))


def half_grown(loop, d):
    """An opening over the middle plane, given by its port half from s = 0 back to s = 0, moved outward by d."""
    return [(z, s) for s, z in T.half_grown([(s, z) for z, s in loop], d)]


# ------------------------------------------------------------------ openings, (z, s)

FRONT_G = dense([(5.500, 0.0)] + rounded([(5.500, 0.0), X(5.480, 0.330), X(5.180, 0.430), X(4.980, 0.240), (4.970, 0.0)], [0, 0.10, 0.12, 0.10, 0], 4)[1:-1] + [(4.970, 0.0)], False)
QUARTER_G = dense(rounded([Y(5.290, 1.440), Y(4.965, 1.440), Y(4.965, 1.930), Y(5.110, 1.660)], [0.03, 0.03, 0.04, 0.05], 3))


def shrunk(loop, k):
    """A loop scaled about its middle: `grown` turns the tip of a narrow pane inside out."""
    c = np.mean(np.array(loop), axis=0)
    return [tuple(c + (np.array(q) - c) * k) for q in loop]


HATCH_G = dense(rounded([X(4.890, 0.085), Y(4.895, 1.480), Y(4.120, 1.480), X(4.120, 0.085)], [0.05, 0.10, 0.10, 0.05], 4))
PANE_G = dense(rounded([X(4.830, 0.150), Y(4.835, 1.545), Y(4.180, 1.545), X(4.180, 0.150)], [0.05, 0.08, 0.08, 0.05], 4))
FRONT_P = dense([(3.925, 0.0)] + rounded([(3.925, 0.0), X(3.910, 0.330), X(3.690, 0.480), X(3.480, 0.320), (3.460, 0.0)], [0, 0.10, 0.12, 0.10, 0], 4)[1:-1] + [(3.460, 0.0)], False)
DOOR_P = dense(rounded([X(3.390, 0.200), Y(3.540, 2.220), Y(3.590, 1.660), Y(2.700, 1.660), Y(2.660, 2.300), X(2.730, 0.200)], [0.08, 0.10, 0.09, 0.09, 0.10, 0.08], 4))
PANE_P = dense(rounded([X(3.310, 0.280), Y(3.465, 2.200), Y(3.500, 1.930), Y(2.790, 1.930), Y(2.745, 2.330), X(2.810, 0.280)], [0.08, 0.10, 0.07, 0.07, 0.10, 0.08], 4))
window = lambda z: dense(rounded([Y(z + 0.130, 1.860), Y(z - 0.130, 1.860), Y(z - 0.130, 2.200), Y(z + 0.130, 2.200)], 0.045, 3))
WINDOWS, DOOR_WINDOWS = [window(z) for z in (1.980, 0.020)], [window(z) for z in (1.320, 0.680)]
DOOR_Z, DOOR_Y, SPLIT = (0.350, 1.650), (0.920, 2.420), 1.640
_r = 0.07
DOOR_C = dense(rounded([Y(DOOR_Z[1], DOOR_Y[0]), Y(DOOR_Z[0], DOOR_Y[0]), Y(DOOR_Z[0], DOOR_Y[1]), Y(DOOR_Z[1], DOOR_Y[1])], _r, 3))
_a, _b, _c, _d = DOOR_Z[0] + 0.008, DOOR_Z[1] - 0.008, DOOR_Y[0] + 0.008, DOOR_Y[1] - 0.008
UPPER = dense(rounded([Y(_b, SPLIT + 0.004), Y(_a, SPLIT + 0.004), Y(_a, _d), Y(_b, _d)], [0.01, 0.01, _r, _r], 3))
LOWER = dense(rounded([Y(_b, _c), Y(_a, _c), Y(_a, SPLIT - 0.004), Y(_b, SPLIT - 0.004)], [_r, _r, 0.01, 0.01], 3))
WELL_X = 0.330
WELL = dense([Y(-1.000, 1.250), Y(-1.800, 1.250)] + [(z, float(np.interp(-WELL_X, -table(z)[1][100:, 0], table(z)[0][100:]) / table(z)[0][-1] * G)) for z in (-1.800, -1.000)])

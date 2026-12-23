"""Fuselage of the Ka-52 as a surface: tube(s, z, d), s metres round from the top at the cockpit's girth, d metres in from the skin."""
import functools
import math

import numpy as np

import truck_kit as T
from truck_kit import norm, rounded, v3

BASE, RADOME, TAIL = 3.50, 4.40, -8.15
FLOOR = 0.750
EYE = (0.430, 2.090, 1.950)
#        z     top   low   half  widest  upper lower exponent
STATIONS = [(4.80, 1.50, 0.70, 0.76, 1.08, 2.5, 2.7), (RADOME, 1.63, 0.635, 0.90, 1.09, 2.5, 2.8), (3.90, 1.73, 0.600, 0.975, 1.11, 2.5, 3.0), (BASE, 1.80, 0.590, 1.01, 1.14, 2.6, 3.2),
            (3.20, 2.02, 0.590, 1.025, 1.17, 2.6, 3.3), (2.90, 2.26, 0.590, 1.030, 1.20, 2.6, 3.3), (2.60, 2.47, 0.590, 1.030, 1.23, 2.6, 3.4), (2.30, 2.58, 0.590, 1.030, 1.26, 2.6, 3.4),
            (1.90, 2.64, 0.590, 1.025, 1.28, 2.6, 3.4), (1.30, 2.68, 0.590, 1.015, 1.30, 2.6, 3.4), (0.80, 2.71, 0.590, 1.000, 1.32, 2.6, 3.4), (-0.80, 2.71, 0.610, 0.970, 1.38, 2.6, 3.2),
            (-1.60, 2.69, 0.680, 0.950, 1.45, 2.6, 3.0), (-2.20, 2.63, 0.790, 0.900, 1.52, 2.5, 2.8), (-3.40, 2.50, 0.990, 0.770, 1.62, 2.4, 2.6), (-4.60, 2.37, 1.180, 0.620, 1.70, 2.3, 2.4),
            (-5.80, 2.25, 1.370, 0.470, 1.77, 2.2, 2.3), (-7.00, 2.13, 1.580, 0.300, 1.84, 2.1, 2.2), (TAIL, 2.02, 1.790, 0.120, 1.90, 2.0, 2.0)]
_z = [q[0] for q in STATIONS]
_col = lambda k, rows=STATIONS: T.smooth([(q[0], q[k]) for q in rows[::-1]])
_top_nose, _top_back = _col(1, [q for q in STATIONS if q[0] >= BASE]), _col(1, [q for q in STATIONS if q[0] <= BASE])
_rest = [_col(k) for k in range(2, 7)]


def sec(z):
    return (_top_nose(z) if z > BASE else _top_back(z), *(f(z) for f in _rest))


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
    # denser where the curve runs fast
    a = np.concatenate([np.linspace(0, math.pi / 2, 90) ** 1.0, np.linspace(math.pi / 2, math.pi, 91)[1:]])
    a = np.unique(np.concatenate([a, np.linspace(0, 0.03, 20), math.pi / 2 + np.linspace(-0.03, 0.03, 20), math.pi - np.linspace(0, 0.03, 20)]))
    p = np.array([ring_point(t, q) for t in a])
    along = np.concatenate([[0], np.cumsum(np.hypot(*np.diff(p, axis=0).T))])
    return along, p


G = float(table(2.0)[0][-1])


def girth(z):
    return float(table(round(z, 4))[0][-1])


def raw(s, z):
    along, p = table(round(z, 4))
    k = abs(s) / G * along[-1]
    if k > along[-1]:                                     # past the middle of the belly
        return v3((-math.copysign(1, s) * np.interp(2 * along[-1] - k, along, p[:, 0]), np.interp(2 * along[-1] - k, along, p[:, 1]), z))
    return v3((math.copysign(1, s) * np.interp(k, along, p[:, 0]), np.interp(k, along, p[:, 1]), z))


def out(p):
    mid = sec(float(np.clip(p[2], TAIL, 4.8)))[3]
    return v3((p[0], p[1] - mid, 0.0))


def tube(s, z, d=0.0):
    p = raw(s, z)
    if not d:
        return p
    h = 0.012
    n = np.cross(raw(s + h, z) - raw(s - h, z), raw(s, z + h) - raw(s, z - h))
    n = norm(n)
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




def dense(loop, step=0.075):
    return [(a[0] + (b[0] - a[0]) * j / k, a[1] + (b[1] - a[1]) * j / k) for a, b in zip(loop, loop[1:] + loop[:1]) for k in [max(1, math.ceil(math.dist(a, b) / step))] for j in range(k)]


Y = lambda z, y: (z, s_at(y, z))
X = lambda z, x: (z, s_x(x, z))

# ------------------------------------------------------------------ openings of the canopy, (z, s)

SCREEN = dense(rounded([X(3.410, 0.045), X(3.370, 0.420), X(3.170, 0.760), X(2.660, 0.640), X(2.640, 0.045)], [0.02, 0.10, 0.10, 0.08, 0.03], 4))
QUARTER = dense(rounded([Y(3.080, 1.760), Y(2.480, 1.760), Y(2.590, 2.190)], [0.03, 0.05, 0.05], 3))
DOOR = dense(rounded([X(2.545, 0.105), Y(2.500, 2.280), Y(2.385, 1.560), Y(1.540, 1.560), Y(1.250, 1.930), Y(1.300, 2.420), X(1.360, 0.105)], [0.03, 0.10, 0.09, 0.09, 0.10, 0.10, 0.03], 4))
PANE = dense(rounded([X(2.440, 0.230), Y(2.405, 2.250), Y(2.315, 1.760), Y(1.600, 1.760), Y(1.370, 1.980), Y(1.420, 2.370), X(1.490, 0.230)], [0.05, 0.08, 0.08, 0.07, 0.08, 0.08, 0.05], 4))
HINGE = (0.105, float(raw(DOOR[0][1], 1.95)[1]), 1.950)

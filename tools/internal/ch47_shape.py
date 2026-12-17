"""Shape of the CH-47F: one surface for the fuselage, read off photographs over the rotor hubs (11.94 m apart, as in life).

Frame: pack (x port, y up, z forward), metres. The cross-section is a tenth larger than life so that a Humvee passes the hold.
Every station z has a half width, a crown, a belly and a waist; two superellipse quadrants join them. Outer skin, cabin lining,
window reveals and frames are all cut from it, by one of three maps:
    tube(s, z)   s metres round from the crown (port side), for cabin and tail
    nose(c, y)   c metres along the level curve at height y, from the middle of the nose back along the side
    top(x, z), under(x, z)   seen from above and from below, for the cockpit's roof and the chin
d moves a point inward along the surface's normal.
"""
import functools
import math

import numpy as np

from truck_kit import ramp, smooth, v3

HUB_F, HUB_A = (0.0, 4.657, -0.289), (0.0, 6.013, -12.235)
JOINT = -0.62                               # cockpit and cabin meet: the bulkhead behind the pilots
HINGE_Z, HINGE_Y = -11.202, 0.978           # the ramp's hinge, level with the floor
FLOOR = 0.980
TAIL = -14.25
NOSE = 1.60

half = smooth([(-14.25, 1.34), (-13.6, 1.445), (-12.6, 1.515), (-11.5, 1.525), (-0.6, 1.525), (0.0, 1.505), (0.40, 1.450), (0.80, 1.310), (1.10, 1.125), (1.34, 0.880), (1.50, 0.600), (1.57, 0.390), (1.60, 0.16)])
crown = smooth([(-14.25, 3.08), (-13.9, 3.27), (-13.2, 3.48), (-12.2, 3.63), (-11.0, 3.680), (-0.2, 3.680), (0.10, 3.640), (0.34, 3.520), (0.54, 3.310), (0.66, 3.140), (1.10, 2.450), (1.30, 2.270), (1.46, 2.085), (1.55, 1.940), (1.60, 1.800)])
belly = smooth([(-14.25, 0.80), (-0.7, 0.800), (0.0, 0.830), (0.50, 0.925), (0.90, 1.075), (1.20, 1.255), (1.42, 1.440), (1.54, 1.570), (1.60, 1.680)])
waist = smooth([(-14.25, 2.35), (-12.0, 2.25), (-1.0, 2.15), (0.30, 2.08), (0.90, 1.930), (1.30, 1.820), (1.60, 1.740)])
pow_t = smooth([(-14.25, 2.6), (-12.0, 3.0), (-0.6, 3.0), (0.6, 2.6), (1.60, 2.1)])
pow_b = smooth([(-14.25, 5.0), (-0.6, 5.0), (0.6, 2.9), (1.60, 2.1)])


@functools.lru_cache(maxsize=40000)
def sec(z):
    return half(z), crown(z), belly(z), waist(z), pow_t(z), pow_b(z)


def x_at(y, z):
    """Half width at height y of station z; 0 outside."""
    w, t, b, m, p, q = sec(round(z, 5))
    k = (y - m) / (t - m) if y >= m else (m - y) / (m - b)
    k = min(max(k, 0.0), 1.0)
    e = p if y >= m else q
    return w * (1 - k ** e) ** (1 / e)


def y_top(x, z):
    w, t, _, m, p, _ = sec(round(z, 5))
    k = min(abs(x) / w, 1.0)
    return m + (t - m) * (1 - k ** p) ** (1 / p)


def y_low(x, z):
    w, _, b, m, _, q = sec(round(z, 5))
    k = min(abs(x) / w, 1.0)
    return m - (m - b) * (1 - k ** q) ** (1 / q)


# ------------------------------------------------------------------ round the tube

_W, _T, _B, _M, _P, _Q = sec(-6.0)
_a = np.linspace(0, math.pi / 2, 1500)
_top = np.column_stack([np.sin(_a) ** (2 / _P), np.cos(_a) ** (2 / _P)])              # unit quadrants: (across, up)
_low = np.column_stack([np.cos(_a) ** (2 / _Q), np.sin(_a) ** (2 / _Q)])
_px = np.concatenate([_top[:, 0] * _W, _low[1:, 0] * _W])
_py = np.concatenate([_M + _top[:, 1] * (_T - _M), _M - _low[1:, 1] * (_M - _B)])
_s = np.concatenate([[0], np.cumsum(np.hypot(np.diff(_px), np.diff(_py)))])
S_WAIST, S_END = float(_s[len(_a) - 1]), float(_s[-1])                                 # widest point; middle of the belly
_par = np.concatenate([_a, math.pi / 2 + _a[1:]])
_lean = np.degrees(np.arctan2(-np.diff(_px[len(_a) - 1:]), -np.diff(_py[len(_a) - 1:])))        # 0 down the side, 90 along the belly
S_LOW = [float(np.interp(q, _lean, _s[len(_a) - 1:-1])) for q in (4, 16, 30, 45, 60, 74, 85)]    # corners that follow the turn under the floor


def tube_raw(s, z):
    w, t, b, m, p, q = sec(round(z, 5))
    a = float(np.interp(s, _s, _par))
    if a <= math.pi / 2:
        return np.array((w * max(math.sin(a), 0.0) ** (2 / p), m + (t - m) * max(math.cos(a), 0.0) ** (2 / p), z))
    a -= math.pi / 2
    return np.array((w * max(math.cos(a), 0.0) ** (2 / q), m - (m - b) * max(math.sin(a), 0.0) ** (2 / q), z))


def _inward(F, u, v, d, flip):
    h = 0.004
    n = np.cross(F(u + h, v) - F(u - h, v), F(u, v + h) - F(u, v - h))
    size = np.linalg.norm(n)
    return F(u, v) if size < 1e-12 else F(u, v) + n / size * d * flip


def tube(s, z, d=0.0):
    p = tube_raw(s, z)
    if d:
        c = np.array((0.0, sec(round(z, 5))[3], z))
        q = _inward(tube_raw, s, z, d, 1)
        p = q if np.dot(q - p, c - p) >= 0 else 2 * p - q
        if s <= 1e-6 or s >= S_END - 1e-6:
            p[0] = 0.0
    return p


def s_at(y, z):
    """s of the port side's point at height y."""
    w, t, b, m, p, q = sec(round(z, 5))
    if y >= m:
        k = min(max((y - m) / (t - m), 0.0), 1.0)
        a = math.acos(k ** (p / 2))
    else:
        k = min(max((m - y) / (m - b), 0.0), 1.0)
        a = math.pi / 2 + math.asin(k ** (q / 2))
    return float(np.interp(a, _par, _s))


# ------------------------------------------------------------------ round the nose

def z_front(y):
    """Where the level curve at height y starts, on the middle plane."""
    lo, hi = JOINT, NOSE
    inside = lambda z: sec(round(z, 5))[2] < y < sec(round(z, 5))[1]
    if inside(hi):
        return hi
    for _ in range(40):
        mid = (lo + hi) / 2
        lo, hi = (mid, hi) if inside(mid) else (lo, mid)
    return lo


@functools.lru_cache(maxsize=4000)
def level(y):
    """Level curve: arc length, x, z from the middle of the nose back to beyond the joint."""
    z0 = z_front(y)
    t = np.concatenate([np.linspace(0, 1, 260) ** 3 * 0.35, np.linspace(0.36, 1, 260)])
    z = z0 - t * (z0 - (JOINT - 0.35))
    x = np.array([x_at(y, float(q)) for q in z])
    x[0] = 0.0
    c = np.concatenate([[0], np.cumsum(np.hypot(np.diff(x), np.diff(z)))])
    return c, x, z


def nose_raw(c, y):
    cs, x, z = level(round(y, 4))
    return np.array((float(np.interp(c, cs, x)), y, float(np.interp(c, cs, z))))


def nose(c, y, d=0.0):
    p = nose_raw(c, y)
    if d:
        q = _inward(nose_raw, c, y, d, 1)
        p = q if np.dot(q - p, np.array((0.0, 2.1, -0.4)) - p) >= 0 else 2 * p - q
        if c <= 1e-6:
            p[0] = 0.0
    return p


def c_z(z, y):
    cs, _, zs = level(round(y, 4))
    return float(np.interp(-z, -zs, cs))


def c_x(x, y):
    cs, xs, _ = level(round(y, 4))
    k = int(np.argmax(xs))
    return float(np.interp(x, xs[:k + 1], cs[:k + 1]))


def top(x, z, d=0.0):
    h = 0.004
    p = np.array((x, y_top(x, z), z))
    if d:
        n = np.array((-(y_top(x + h, z) - y_top(x - h, z)) / (2 * h), 1.0, -(y_top(x, z + h) - y_top(x, z - h)) / (2 * h)))
        p = p - n / np.linalg.norm(n) * d
    return p


def under(x, z, d=0.0):
    h = 0.004
    p = np.array((x, y_low(x, z), z))
    if d:
        n = np.array(((y_low(x + h, z) - y_low(x - h, z)) / (2 * h), -1.0, (y_low(x, z + h) - y_low(x, z - h)) / (2 * h)))
        p = p - n / np.linalg.norm(n) * d
    return p


# ------------------------------------------------------------------ the tail's opening

rim_y = smooth([(-14.25, 2.860), (-14.0, 2.700), (-13.4, 2.300), (-12.0, 1.375), (-11.35, 0.905), (-11.20, 0.800)])      # lower edge of the skin, by station


def out_tube(p):
    return v3((p[0], (p[1] - 2.2) * 0.9, 0.0))


def out_nose(p):
    return v3((p[0] + 0.02, (p[1] - 2.1) * 0.35, max(0.02, p[2] + 0.5)))


def nose_taper(z, a, b):
    return ramp(z, a, b)

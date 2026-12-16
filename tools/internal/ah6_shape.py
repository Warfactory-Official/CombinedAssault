"""Shape of the AH-6M: the cabin's egg as one surface, read off a side photograph laid over the rig (rotor hub, tail rotor hub and
skids fall on the old model's), the width off head-on photographs.

Frame: pack (x port, y up, z forward), metres times 1.08. Every station z has a half width, a crown, a belly and a waist; two
superellipse quadrants join them. Skin, frames, panes, reveals and lining are all cut from it. Two charts flatten it:
    pole   (pitch, yaw) round an axis across the cabin, whose ends lie in the open front doors: windscreen frames and nose
    tube   (way round from the crown, station): roof, pillar, belly, tail
Boundaries are lists of points on the surface, sampled once and shared by the panels on either side of them.
"""
import functools
import math

import numpy as np

from truck_kit import grown, ramp, rounded, smooth, v3  # noqa: F401

HUB = (0.0, 2.912, 0.0)
TAIL_HUB = (0.400, 1.752, -5.240)
NOSE, AFT = 2.142, -1.930
SILL = 0.985

half = smooth([(-1.98, 0.165), (-1.85, 0.235), (-1.60, 0.365), (-1.30, 0.515), (-1.00, 0.640), (-0.60, 0.755), (-0.20, 0.805), (0.20, 0.820), (0.70, 0.820), (1.00, 0.800),
               (1.30, 0.745), (1.55, 0.665), (1.75, 0.565), (1.90, 0.460), (2.00, 0.362), (2.07, 0.268), (2.115, 0.170), (2.135, 0.090), (2.142, 0.020)])
crown = smooth([(-1.98, 1.300), (-1.80, 1.460), (-1.50, 1.730), (-1.20, 1.955), (-0.80, 2.170), (-0.40, 2.320), (0.00, 2.400), (0.35, 2.424), (0.70, 2.430), (0.95, 2.410), (1.20, 2.335),
                (1.45, 2.215), (1.65, 2.085), (1.82, 1.935), (1.95, 1.785), (2.04, 1.640), (2.10, 1.500), (2.13, 1.400), (2.142, 1.325)])
belly = smooth([(-1.98, 1.000), (-1.80, 0.955), (-1.50, 0.840), (-1.20, 0.755), (-0.85, 0.655), (-0.50, 0.575), (-0.20, 0.550), (0.50, 0.550), (0.90, 0.562), (1.20, 0.605), (1.45, 0.675),
                (1.65, 0.755), (1.82, 0.850), (1.95, 0.945), (2.04, 1.040), (2.10, 1.140), (2.13, 1.220), (2.142, 1.285)])
waist = smooth([(-1.98, 1.150), (-1.50, 1.250), (-1.00, 1.340), (-0.50, 1.390), (0.00, 1.410), (1.00, 1.400), (1.60, 1.370), (2.00, 1.325), (2.142, 1.305)])
pow_t = smooth([(-1.98, 2.1), (-1.20, 2.3), (-0.50, 2.6), (1.20, 2.6), (2.142, 2.2)])
pow_b = smooth([(-1.98, 2.1), (-0.50, 2.25), (1.20, 2.2), (2.142, 2.1)])


@functools.lru_cache(maxsize=60000)
def sec(z):
    return half(z), crown(z), belly(z), waist(z), pow_t(z), pow_b(z)


def field(p):
    """0 on the surface, negative inside."""
    w, t, b, m, e, q = sec(round(min(max(p[2], -1.98), NOSE), 5))
    k = (p[1] - m) / (t - m) if p[1] >= m else (m - p[1]) / (m - b)
    n = e if p[1] >= m else q
    over = max(0.0, p[2] - NOSE) * 30
    return (abs(p[0]) / w) ** n + k ** n - 1 + over


def x_at(y, z):
    """Half width at height y of station z; 0 outside."""
    w, t, b, m, e, q = sec(round(z, 5))
    k = (y - m) / (t - m) if y >= m else (m - y) / (m - b)
    n = e if y >= m else q
    return w * (1 - min(max(k, 0.0), 1.0) ** n) ** (1 / n)


def y_top(x, z):
    w, t, _, m, e, _ = sec(round(z, 5))
    return m + (t - m) * (1 - min(abs(x) / w, 1.0) ** e) ** (1 / e)


def y_low(x, z):
    w, _, b, m, _, q = sec(round(z, 5))
    return m - (m - b) * (1 - min(abs(x) / w, 1.0) ** q) ** (1 / q)


def side(z, y):
    """Point of the port side, as seen from the side."""
    return v3((x_at(y, z), y, z))


def front(x, y):
    """Point of the nose, as seen from ahead."""
    lo, hi = 0.6, NOSE
    for _ in range(44):
        mid = (lo + hi) / 2
        lo, hi = (mid, hi) if field((x, y, mid)) < 0 else (lo, mid)
    return v3((x, y, lo))


def normal(p):
    """Outward."""
    h = 0.002
    x = abs(p[0])
    at = lambda a, b, c: field((a, b, min(c, NOSE)))
    gx = (at(x + h, p[1], p[2]) - at(x - h, p[1], p[2])) if x > h else (at(x + h, p[1], p[2]) - at(x, p[1], p[2])) * 2 * x / h
    g = np.array([gx, at(x, p[1] + h, p[2]) - at(x, p[1] - h, p[2]), at(x, p[1], p[2] + h) - at(x, p[1], p[2] - h)])
    if p[0] < 0:
        g[0] = -g[0]
    g = g / max(np.linalg.norm(g), 1e-12)
    blunt = ramp(p[2], 1.93, 2.06)
    if blunt > 0:
        # the stations shrink to nothing at the tip: there the slope comes off the other chart
        a, b = pole_of((x, p[1], p[2]))
        q = np.cross(pole(a, b + 0.09) - pole(a, b - 0.09), pole(a + 0.09, b) - pole(a - 0.09, b))
        q = q / np.linalg.norm(q)
        q = q if q[2] > 0 else -q
        if x < 1e-6:
            q[0] = 0.0
        g = g * (1 - blunt) + q * (1 if p[0] >= 0 else -1, 1, 1) * blunt
        g = g / np.linalg.norm(g)
    return g


def inward(p, d):
    """The surface's point p moved d inside (outside when negative); points of the middle plane stay on it."""
    q = v3(p) - normal(p) * d
    if abs(p[0]) < 1e-7:
        q[0] = 0.0
    return q


def on(p):
    """Back onto the surface, along its normal."""
    p = v3(p)
    for _ in range(6):
        g = normal(p)
        h = 1e-3
        slope = (field(p + g * h) - field(p - g * h)) / (2 * h)
        p = p - g * field(p) / max(slope, 1e-6)
    return p


# ------------------------------------------------------------------ charts

C = np.array((0.0, 1.420, 0.620))


def pole_of(p):
    d = v3(p) - C
    return math.atan2(d[1], d[2]), math.atan2(d[0], math.hypot(d[1], d[2]))


def pole(a, b):
    d = np.array((math.sin(b), math.cos(b) * math.sin(a), math.cos(b) * math.cos(a)))
    lo, hi = 0.2, 2.2
    for _ in range(40):
        mid = (lo + hi) / 2
        lo, hi = (mid, hi) if field(C + d * mid) < 0 else (lo, mid)
    return C + d * lo


GIRTH = 2.75 / math.pi                      # half the way round at the widest station, for the chart's scale


def tube_of(p):
    """(way round from the crown, station) of a point on the port side."""
    w, t, b, m, e, q = sec(round(float(p[2]), 5))
    x = min(max(p[0], 0.0) / w, 1.0)
    if p[1] >= m:
        a = math.atan2(x ** (e / 2), max((p[1] - m) / (t - m), 0.0) ** (e / 2))
    else:
        a = math.pi / 2 + math.atan2(max((m - p[1]) / (m - b), 0.0) ** (q / 2), x ** (q / 2))
    return a * GIRTH, float(p[2])


def tube(s, z):
    w, t, b, m, e, q = sec(round(float(z), 5))
    a = s / GIRTH
    if a <= math.pi / 2:
        return v3((w * max(math.sin(a), 0.0) ** (2 / e), m + (t - m) * max(math.cos(a), 0.0) ** (2 / e), z))
    a -= math.pi / 2
    return v3((w * max(math.cos(a), 0.0) ** (2 / q), m - (m - b) * max(math.sin(a), 0.0) ** (2 / q), z))


# ------------------------------------------------------------------ lines on the surface

def spaced(pts, step):
    """Points along a polyline about a step apart, its ends kept."""
    p = np.array(pts, float)
    s = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    n = max(1, int(round(s[-1] / step)))
    t = np.linspace(0, s[-1], n + 1)
    return [tuple(float(np.interp(q, s, p[:, k])) for k in range(p.shape[1])) for q in t]


def curve(pts, step=0.075):
    """Smooth line through the points (Catmull-Rom), evenly sampled."""
    p = [np.array(q, float) for q in pts]
    p = [2 * p[0] - p[1]] + p + [2 * p[-1] - p[-2]]
    out = []
    for a, b, c, d in zip(p, p[1:], p[2:], p[3:]):
        for k in range(10):
            t = k / 10
            out.append(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    out.append(p[-2])
    return spaced(out, step)


def sides(pts):
    return [side(z, y) for z, y in pts]


def ring(z, y0, y1, n):
    """Along station z of the port side, from height y0 to y1 ("top", "low": crown and belly, on the middle plane)."""
    _, t, b, *_ = sec(round(z, 5))
    s = [0.0 if y == "top" else math.pi * GIRTH if y == "low" else tube_of(side(z, y))[0] for y in (y0, y1)]
    out = [tube(s[0] + (s[1] - s[0]) * k / n, z) for k in range(n + 1)]
    for y, i in ((y0, 0), (y1, -1)):
        out[i] = v3((0.0, t if y == "top" else b, z)) if isinstance(y, str) else side(z, y)
    return out


def ridge(z0, z1, step, top=True):
    """Along the middle plane between two stations, over the crown or under the belly."""
    n = max(1, int(round(abs(z1 - z0) / step)))
    return [v3((0.0, (crown if top else belly)(z), z)) for z in np.linspace(z0, z1, n + 1)]


def prow(n=26):
    """Along the middle plane from the roof round the nose to the belly, evenly in pitch."""
    a0, a1 = pole_of((0, crown(Z_ROOF), Z_ROOF))[0], pole_of((0, belly(Z_FRONT), Z_FRONT))[0]
    out = [pole(a, 0.0) for a in np.linspace(a0, a1, n + 1)]
    out[0], out[-1] = v3((0.0, crown(Z_ROOF), Z_ROOF)), v3((0.0, belly(Z_FRONT), Z_FRONT))
    for p in out:
        p[0] = 0.0
    return out


def way(a, b, f, step):
    """Points f(t) with t from a to b, about a step apart on the surface."""
    return [v3(q) for q in spaced([f(a + (b - a) * k / 60) for k in range(61)], step)]


# ------------------------------------------------------------------ the doors and where the panels meet

Z_ROOF, Z_FRONT, Z_REAR, Z_BACK = 0.345, 1.400, -0.500, -0.620
Y_POST = 2.000                              # the pillar's head

# front door: from the sill round the front and over the top to its rearmost point, then down the pillar
FD1 = curve([(1.400, SILL), (1.480, SILL), (1.556, 1.015), (1.612, 1.110), (1.655, 1.300), (1.638, 1.530), (1.560, 1.745), (1.425, 1.930), (1.245, 2.080), (1.030, 2.178), (0.800, 2.218), (0.580, 2.214), (0.425, 2.170), (0.345, 2.080)])
FD2 = [(0.345, 2.080), (0.352, Y_POST)]
FD3 = curve([(0.352, Y_POST), (0.385, 1.850), (0.470, 1.600), (0.590, 1.330), (0.720, 1.110), (0.790, 1.015), (0.870, SILL)])
FD4 = spaced([(0.870, SILL), (1.400, SILL)], 0.10)
# rear door
RD1 = curve([(0.500, SILL), (0.545, 1.005), (0.540, 1.060), (0.440, 1.290), (0.318, 1.580), (0.240, 1.830), (0.212, Y_POST)])
RD2 = curve([(0.212, Y_POST), (0.175, 2.075), (0.080, 2.118), (-0.060, 2.120), (-0.210, 2.090), (-0.350, 2.025), (-0.440, 1.945), (Z_REAR, 1.850)])
RD3 = curve([(Z_REAR, 1.850), (-0.560, 1.680), (-0.590, 1.450), (-0.600, 1.200), (-0.592, 1.060), (-0.560, 1.005), (-0.500, SILL)])
RD4 = spaced([(-0.500, SILL), (0.500, SILL)], 0.10)
POST = spaced([(0.870, SILL), (0.500, SILL)], 0.10)
BACK = [(-0.500, SILL), (Z_BACK, SILL)]

front_door = sides(FD1) + sides(FD2)[1:] + sides(FD3)[1:] + sides(FD4)[1:-1]
rear_door = sides(RD1) + sides(RD2)[1:] + sides(RD3)[1:] + sides(RD4)[1:-1]


# ------------------------------------------------------------------ panes: bounded by the door frame, a middle strip, a level bar, a hoop

STRIP, NOSE_X, BAR, HOOP = 0.015, 0.150, (1.664, 1.700), (0.985, 1.025)
# where the glass ends beside the door frame, from the side: bottom corner, up the front, back along the roof
EDGE = np.array(curve([(1.690, 1.035), (1.710, 1.140), (1.716, 1.305), (1.696, 1.540), (1.614, 1.758), (1.476, 1.948), (1.290, 2.106), (1.080, 2.214), (0.850, 2.264), (0.600, 2.268), (0.372, 2.262)], 0.02))
_PEAK = int(np.argmin(abs(EDGE[:, 0] - 1.318)))                      # from here on stations tell the points apart, before it heights


def edge_z(y):
    return float(np.interp(y, EDGE[:_PEAK + 1, 1], EDGE[:_PEAK + 1, 0]))


def edge_y(z):
    return float(np.interp(z, EDGE[_PEAK:, 0][::-1], EDGE[_PEAK:, 1][::-1]))


def half_at(x, lo, hi, width):
    """Where a rising width reaches x."""
    for _ in range(44):
        mid = (lo + hi) / 2
        lo, hi = (mid, hi) if width(mid) < x else (lo, mid)
    return lo


def level(x, y):
    """Point of the nose's port side at height y and half width x."""
    return front(x, y) if x < 0.30 else v3((x, y, -half_at(x, -NOSE, -0.9, lambda q: x_at(y, -q))))


def strip(z=None, t=None):
    """Edge of the middle strip: at a station, or t of the way from the hoop (0) down to the bar (1)."""
    if t is None:
        return tube(half_at(STRIP, 0.0, 0.5, lambda s: tube(s, z)[0]), z)
    a0, a1 = pole_of(strip(HOOP[1]))[0], pole_of(front(STRIP, BAR[1]))[0]
    a = a0 + (a1 - a0) * t
    return pole(a, half_at(STRIP, 0.0, 0.2, lambda b: pole(a, b)[0]))


def panes():
    """Port halves of the panes as closed loops of points on the surface."""
    out = {}
    # below the bar: down beside the door, round under the pedals, up beside the nose panel, back along the bar
    beside = sides(spaced([(edge_z(y), y) for y in np.linspace(BAR[0], 1.035, 30)], 0.085))
    chin = [on(q) for q in curve([side(1.690, 1.035), side(1.742, 0.975), side(1.795, 0.935), front(NOSE_X, 0.905)], 0.070)]
    up = way(0.905, BAR[0], lambda y: front(NOSE_X, y), 0.095)
    bar = way(NOSE_X, float(beside[0][0]), lambda x: level(x, BAR[0]), 0.085)
    out["low"] = beside + chin[1:-1] + up + bar[1:-1]
    # above it: up beside the door to the hoop, over to the middle, down the strip, along the bar
    k = float(EDGE[_PEAK][1])
    rise = [(edge_z(y), y) for y in np.linspace(BAR[1], k, 30)] + [(z, edge_y(z)) for z in np.linspace(1.318, HOOP[1], 12)[1:]]
    rise = sides(spaced(rise, 0.085))
    hoop = [p for p in ring(HOOP[1], float(rise[-1][1]), "top", 9)[1:-1] if p[0] > STRIP + 0.04]
    down = way(0.0, 1.0, lambda t: strip(t=t), 0.095)
    bar = way(STRIP, float(rise[0][0]), lambda x: level(x, BAR[1]), 0.085)
    out["high"] = rise + hoop + down + bar[1:-1]
    # roof, behind the hoop
    z0, z1 = 0.385, HOOP[0]
    edge = sides([(z, edge_y(z)) for z in np.linspace(z0, z1, 8)])
    fore = [p for p in ring(z1, float(edge[-1][1]), "top", 9)[1:-1] if p[0] > STRIP + 0.04]
    mid = [strip(z) for z in np.linspace(z1, z0, 7)]
    back = [p for p in ring(z0, "top", float(edge[0][1]), 9)[1:-1] if p[0] > STRIP + 0.04]
    out["roof"] = edge + fore + mid + back
    return out


# ------------------------------------------------------------------ the tail boom with its fairing

boom_top = smooth([(-4.95, 1.888), (-4.70, 1.902), (-2.65, 2.122), (-2.20, 2.172), (-1.46, 2.252), (-1.00, 2.288), (-0.55, 2.318), (-0.20, 2.345)])
boom_low = smooth([(-4.95, 1.700), (-4.70, 1.706), (-2.65, 1.775), (-2.48, 1.732), (-2.30, 1.640), (-2.12, 1.530), (-1.95, 1.410), (-1.70, 1.230), (-1.40, 1.150), (-0.20, 1.150)])
boom_half = smooth([(-4.95, 0.094), (-4.70, 0.098), (-2.65, 0.172), (-2.30, 0.196), (-1.95, 0.232), (-1.50, 0.318), (-1.00, 0.425), (-0.55, 0.520), (-0.20, 0.560)])
boom_round = smooth([(-4.95, 0.50), (-2.65, 0.50), (-2.10, 0.58), (-1.40, 0.66), (-0.20, 0.70)])           # how high the widest point sits


def boom(a, z):
    """Way round from the crown (0) to the keel (pi), port side."""
    t, b, w, k = boom_top(z), boom_low(z), boom_half(z), boom_round(z)
    m = b + (t - b) * k
    c = math.cos(a)
    return v3((w * math.sin(a), m + (t - m if c >= 0 else m - b) * c, z))

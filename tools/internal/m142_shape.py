"""Surfaces of the M142's armoured cab, read off a side drawing (295 px a metre over its axles: 3.37 + 1.385 m) and a front photograph.

Frame: pack (x port, y up, z forward), metres, ground at y 0. The cab is flat plates bent along two level lines: widest at CREASE,
drawn in above (windscreen, doors' upper halves) and below. Plates that meet share the points of YS.
    nose(x, y)      windscreen, front panel and chin
    flank(z, y)     side with the door
"""
import numpy as np


def v3(p):
    return np.array(p, float)

AXLES = (2.350, -1.020, -2.405)
TRACK, WHEEL_R = 1.020, 0.590
SILL, CHIN, CREASE, ROOF, BACK = 1.295, 1.560, 2.080, 2.725, 1.760
WALL = 0.055                                # thickness of the cab's plates with their lining
BEVEL = 0.014
FLOOR, TUB_X, TUB_R, TUB_F = 1.140, 0.845, 2.245, 3.350      # floor tray between the front wheels, its upper half
TRAY_X, TRAY_Y = 0.715, 1.190              # and the narrower part under that, between the tyres
HINGE = (0.0, 1.350, -3.700)                # launcher: elevating hinge, and the ring it turns on
RING = (0.0, 1.300, -2.310)


def bend(pts, r):
    """Straight between points, each inner corner eased over r to either side."""
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    m = [(b[1] - a[1]) / (b[0] - a[0]) for a, b in zip(pts, pts[1:])]

    def f(x):
        for k in range(1, len(xs) - 1):
            if abs(x - xs[k]) < r:
                return ys[k] + m[k - 1] * (x - xs[k]) + (m[k] - m[k - 1]) * (x - xs[k] + r) ** 2 / (4 * r)
        i = min(max(int(np.searchsorted(xs, x, "right")) - 1, 0), len(m) - 1)
        return ys[i] + m[i] * (x - xs[i])
    return f


half = bend([(1.100, 0.857), (CREASE, 1.163), (ROOF, 0.888)], 0.045)
front = bend([(1.200, 3.237), (CHIN, 3.590), (CREASE, 3.465), (2.800, 3.021)], 0.030)
YS = [SILL, 1.420, 1.530, CHIN, 1.590, 1.800, 2.035, 2.060, CREASE, 2.100, 2.125, 2.300, 2.500, ROOF - BEVEL]


def nose(x, y, d=0.0):
    return v3((x, y, front(y) - d * 1.10))


def flank(z, y, d=0.0):
    return v3((half(y) - d * 1.07, y, z))


def along(pts, ys=YS):
    """An open line [(a, y)] with a point at every level of ys it passes."""
    out = [tuple(pts[0])]
    for (a0, y0), (a1, y1) in zip(pts, pts[1:]):
        hit = [y for y in ys if min(y0, y1) + 1e-6 < y < max(y0, y1) - 1e-6]
        out += [(a0 + (a1 - a0) * (y - y0) / (y1 - y0), y) for y in sorted(hit, reverse=y1 < y0)] + [(a1, y1)]
    return out


# back edge of the flank from the roof down to the sill (z, y): the rear wall and the plates under it follow the same points
REAR = along([(BACK, ROOF - BEVEL), (BACK, 2.075), (2.040, 1.980), (2.245, 1.500)])
UNDER = [(2.245, 1.500), (2.700, 1.500)] + along([(2.700, 1.500), (2.840, SILL)])[1:] + [(front(SILL) - BEVEL, SILL)]
FRONT = [(front(y) - BEVEL, y) for y in YS]


def pillar(y):
    """Front edge of the doorway: upright to the belt, then along the windscreen."""
    return 3.340 - 0.627 * max(0.0, y - 2.142)

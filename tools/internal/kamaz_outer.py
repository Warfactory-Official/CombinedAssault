"""Outside of the KamAZ-4310 and the KamAZ tanker, round the cab of interior_kamaz.py.

    blender -b --factory-startup --python "$PWD/tools/internal/kamaz_outer.py" -- <work dir> [kamaz4310 | kamaz_tanker]
    python tools/internal/kamaz_outer_paint.py <work dir> [--out dir]

Hull envelope = old model's: colliders stay. Tank, lockers, pump cabinet after the ATsG-5-4320.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402
import ural_outer as O  # noqa: E402
from truck_kit import K, asm, band, box, cyl, disc, grown, loft, norm, pipe, rot, rounded, section, skin, smooth, v3  # noqa: E402
from ural_outer import (BLACKP, CHASSISP, DARKP, GLASSP, GREEN, PLAIN, RUBBERP, STEELP, dense, hull, part, turned)  # noqa: E402

VEHICLE = "kamaz4310"
W, H = 2048, 1360
CAB_ROWS = (276, 1024)
AXLES = (2.385, -0.998, -2.385)
TRACK = 1.040
R = O.WHEEL_R = 0.601
B = "bodyModel"
BLACK = (36, 37, 36)
CANVAS = (92, 94, 68)
WINGP = part(BLACK, [["wing"]], s="paint", density=0.9, dirt=0.8)
OUT = (1, 0, 0)

# ------------------------------------------------------------------ cab surfaces

SILL, TOP = 2.209, 2.872


def half(y):
    return 1.226 - (y - SILL) * 0.080 if y > SILL else 1.232 - 0.006 * max(0.0, (y - 2.05) / 0.159)


def side(z, y, d=0.0):
    return v3((half(y) - d, y, z))


def door_front(y):
    return 3.472 - max(0.0, y - SILL) * 0.3187


def screen(x, y, d=0.0):
    return v3((x, y, 3.607 - 0.063 * (abs(x) / 1.10) ** 2 - (y - 2.222) * 0.297 - d))


fz = smooth([(1.262, 3.655), (1.45, 3.712), (1.62, 3.742), (1.80, 3.748), (1.98, 3.735), (2.10, 3.708), (2.17, 3.665), (2.215, 3.612)])
S0, S1 = 1.02, 1.38


def front(s, y, d=0.0):
    q = abs(s)
    z0 = fz(y) - 0.055 * (min(q, S0) / S0) ** 2
    if q <= S0:
        return v3((s, y, z0 - d))
    a = min(1.0, (q - S0) / (S1 - S0)) * math.pi / 2
    x, z = S0 + (half(y) - S0) * math.sin(a), z0 - (z0 - 3.478) * (1 - math.cos(a))
    return v3((math.copysign(x - d * math.sin(a), s), y, z - d * math.cos(a)))


def s_x(x, y=2.215):
    q = abs(x)
    return x if q <= S0 else math.copysign(S0 + (S1 - S0) * math.asin(min(1.0, (q - S0) / (half(y) - S0))) * 2 / math.pi, x)


back = T.linear([(1.560, 1.942), (1.75, 1.885), (2.05, 1.832), (2.12, 1.785), (2.90, 1.785)])


def roof(x, z):
    return v3((x, 2.994 - 0.030 * x * x - 0.026 * ((z - 2.5) / 0.9) ** 2, z))


def front_out(p):
    return (p[0] * 0.8 * max(0.0, abs(p[0]) - 0.95) * 8, 0.1, 1)


DOOR = dense(rounded([(2.398, 1.590), (2.640, 1.549), (2.850, 1.444), (3.040, 1.252), (3.470, 1.252), (3.470, SILL), (door_front(2.822) - 0.002, 2.822), (2.398, 2.822)],
                     [0.006, 0.05, 0.05, 0.02, 0.012, 0.0, 0.006, 0.006], 2), 0.24)
PANE = dense(rounded([(2.497, 2.250), (3.392, 2.250), (3.246, 2.756), (2.497, 2.756)], [0.035, 0.025, 0.04, 0.035], 2), 0.30)
SCREEN = dense(rounded([(0.009, 2.224), (1.138, 2.224), (1.090, 2.856), (0.009, 2.856)], [0.004, 0.03, 0.04, 0.004], 2), 0.28)


def seal(n, F, loop, out, lip=0.012, deep=0.018, mirror=None):
    mid = sum(v3(F(*p)) for p in loop) / len(loop)
    big, small = grown(loop, lip), grown(loop, -0.002)
    band(n, [F(*p, -0.003) for p in big], [F(*p, -0.006) for p in small], RUBBERP, mirror=mirror, closed=True, out=out)
    band(n, [F(*p, -0.006) for p in small], [F(*p, deep) for p in small], RUBBERP, mirror=mirror, closed=True, out=lambda p: mid - p)


def cab(n):
    asm("cab_front")
    grille = rounded([(-0.640, 1.335), (0.640, 1.335), (0.640, 1.570), (-0.640, 1.570)], 0.025, 2)
    us = [q * s for q in (0.35, 0.70, 1.02, 1.11, 1.20, 1.29) for s in (1, -1)]
    skin(n, front, [(-S1, 1.262), (S1, 1.262), (S1, 2.215), (-S1, 2.215)], hull([["kamaz_front"]], unique=True, density=1.1), front_out, holes=[grille], us=us, vs=[1.45, 1.62, 1.80, 1.98, 2.10, 2.17])
    A = [front(*p) for p in dense(grille, 0.3)]
    m = sum(A) / len(A)
    band(n, A, [a - (0, 0, 0.075) for a in A], hull(density=0.7), closed=True, out=lambda p: m - p)
    skin(n, lambda x, y: front(x, y, 0.074), [(-0.66, 1.32), (0.66, 1.32), (0.66, 1.585), (-0.66, 1.585)], part((24, 25, 24), [["shutters"]], s="metal", density=0.8), (0, 0, 1))
    for y in (1.394, 1.4525, 1.511):
        rail = lambda e, h: [front(x, y + h, 0.012 + e) for x in (-0.638, -0.32, 0.0, 0.32, 0.638)]
        loft(n, [rail(0.030, -0.011), rail(0.0, -0.010), rail(0.0, 0.010), rail(0.030, 0.011)], hull(density=0.8), closed=False, smoothed=0.8, out=lambda p, y=y: (0, (p[1] - y) * 40, 0.5))
    for x in (-0.32, 0.0, 0.32):
        box(n, front(x, 1.4525, 0.030), (0.020, 0.234, 0.030), hull(density=0.8), skip=("-z", "+y", "-y"))
    xs = np.linspace(-S1, S1, 11)
    band(n, [front(s, 1.262) for s in xs], [front(s, 1.262) * (0.95, 1, 1) - (0, 0, 0.10) for s in xs], DARKP, out=(0, -1, 0))
    skin(n, lambda s, y: front(s, y, -0.004), rounded([(-0.76, 1.895), (-0.36, 1.895), (-0.36, 2.010), (-0.76, 2.010)], 0.012, 1), hull([["vent_slots"]], density=1.8, unique=True), (0, 0, 1))
    before = len(K.NODES[n])
    c = front(0.800, 1.452)
    turned(n, c, (0, 0, 1), [(0.124, -0.03), (0.124, 0.024), (0.112, 0.032), (0.101, 0.022)], hull(density=1.2), 20)
    turned(n, c, (0, 0, 1), [(0.102, 0.022), (0.070, 0.038), (0.0, 0.048)], part((206, 212, 214), [["headlamp", 0.102]], s="glass", density=2.0, dirt=0.2, **PLAIN), 20)
    c = v3((half(1.72) - 0.012, 1.720, 3.500))
    turned(n, c, (1, 0, 0), [(0.046, 0.0), (0.046, 0.016), (0.038, 0.020)], BLACKP, 12)
    turned(n, c, (1, 0, 0), [(0.038, 0.018), (0.034, 0.044), (0.0, 0.056)], part((222, 118, 36), s="glass", density=1.6, dirt=0.2), 12)
    T.twin(n, before)

    asm("windscreen")
    w = lambda y: 1.150 - (y - 2.215) * 0.0791
    both = [SCREEN, [(-x, y) for x, y in SCREEN[::-1]]]
    frame = [(-w(2.215), 2.215), (-0.55, 2.215), (0.0, 2.215), (0.55, 2.215), (w(2.215), 2.215), (w(TOP), TOP), (0.55, TOP), (0.0, TOP), (-0.55, TOP), (-w(TOP), TOP)]
    skin(n, screen, frame, hull(density=0.8), (0, 0.3, 1), holes=both, us=[-0.55, 0.55])
    for loop in both:
        seal(n, screen, loop, (0, 0.3, 1), lip=0.006, deep=0.012)
        skin("glass_windshield", lambda x, y: screen(x, y, 0.012), loop, GLASSP, (0, 0.3, 1), us=[-0.55, 0.55])
    xs = np.linspace(-w(2.215), w(2.215), 9)
    band(n, [screen(x, 2.2155) for x in xs], [front(s_x(x), 2.2145) for x in xs], RUBBERP, out=(0, 1, 0.3))
    ys = [2.200, 2.38, 2.55, 2.72, TOP]
    pillar = [[screen(w(max(y, 2.215)), y), v3(0.45 * screen(w(max(y, 2.215)), y) + 0.55 * side(door_front(y) + 0.004, y)) + norm((1, 0, 0.8)) * 0.014, side(door_front(y) + 0.004, y)] for y in ys]
    loft(n, pillar, hull(density=0.8), closed=False, mirror=n, smoothed=0.3, out=(1, 0, 0.8))
    before = len(K.NODES[n])
    for x0 in (0.16, -0.86):
        a, b = screen(x0, 2.196, -0.026), screen(x0 + 0.58, 2.210, -0.022)
        cyl(n, a - (0, 0.020, 0.010), a + (0, 0.004, 0.012), 0.014, BLACKP, n=8)
        pipe(n, [a, a * 0.5 + b * 0.5 + (0, 0.004, 0.012), b], 0.007, BLACKP, sides=4)

    asm("cab_sides")
    z0 = lambda y: back(y) + 0.045
    rear = [(z0(1.575), 1.575), (2.394, 1.592), (2.394, TOP), (z0(TOP), TOP), (z0(2.12), 2.12), (z0(2.05), 2.05), (z0(1.75), 1.75)]
    skin(n, side, rear, hull([["kamaz_flank"]], density=1.05), OUT, vs=[2.05, SILL], mirror=n)
    skin(n, side, [(2.394, 2.826), (door_front(2.826) + 0.004, 2.826), (door_front(TOP) + 0.004, TOP), (2.394, TOP)], hull(density=0.8), OUT, mirror=n)
    loop = dense([(z, y) for z, y in grown(DOOR, 0.004)], 0.4)
    band(n, [side(z, y) for z, y in loop], [side(z, y, 0.052) for z, y in loop], hull(density=0.5, dirt=0.4), mirror=n, closed=True, out=lambda p: (0, 2.05 - p[1], 2.95 - p[2]))

    asm("cab_back")
    ys = [1.560, 1.75, 2.05, 2.12, 2.50, TOP]
    skin(n, lambda x, y: v3((x, y, back(y))), [(-half(y) + 0.045, y) for y in ys] + [(half(y) - 0.045, y) for y in ys[::-1]], hull([["kamaz_back"]], density=0.8, unique=True), (0, -0.1, -1), vs=ys[1:-1])
    loft(n, [[side(z0(y), y), side(back(y) + 0.013, y, 0.013), v3((half(y) - 0.045, y, back(y)))] for y in ys], hull(density=0.7), closed=False, mirror=n, smoothed=0.3, out=(1, 0, -1))
    asm("cab_under")
    for pts in ([(1.350, 3.000), (1.350, 3.560)], [(1.605, 2.830), (1.350, 3.000)], [(1.605, 1.950), (1.605, 2.830)], [(1.560, 1.942), (1.605, 1.960)]):
        (ya, za), (yb, zb) = pts
        band(n, [(-1.215, ya, za), (1.215, ya, za)], [(-1.215, yb, zb), (1.215, yb, zb)], DARKP, out=(0, -1, 0))

    asm("roof")
    P = [(0, 3.414), (0.40, 3.406), (0.80, 3.381), (1.03, 3.357), (1.110, 3.338), (1.152, 3.292), (1.172, 3.220), (1.172, 2.70), (1.172, 2.20), (1.172, 1.850), (1.142, 1.800), (1.085, 1.785), (0.50, 1.785), (0, 1.785)]
    full = dense(P + [(-x, z) for x, z in P[-2:0:-1]], 0.25)
    rings = []
    for d, y in ((0.006, TOP - 0.012), (0.010, TOP + 0.012), (0.0, TOP + 0.030), (-0.030, 2.938), (-0.080, 2.963), (-0.140, None)):
        rings.append([v3(roof(*p)) if y is None else v3((p[0], y, p[1])) for p in grown(full, d)])
    centre = lambda p: (p[0], 0.4, (p[2] - 2.6) * 1.2)
    loft(n, rings, hull(density=0.8, **PLAIN), caps=(False, False), smoothed=0.35, out=centre)
    skin(n, lambda x, z: roof(x, z) + (0, 0.0025, 0), grown(full, -0.128), hull([["kamaz_roof"]], density=0.8, unique=True), (0, 1, 0), us=[-0.5, 0.5], vs=[2.2, 2.7, 3.1])
    lid = lambda e, y: section((0.10, roof(0.1, 2.62)[1] + y, 2.62), (1, 0, 0), (0, 0, -1), 0.62 - e, 0.52 - e, 0.05, 2)
    loft(n, [lid(0.0, -0.012), lid(0.0, 0.022), lid(0.05, 0.034)], hull([["hatch_ribs"]], density=0.9), caps=(False, True), smoothed=0.6)
    for x in (-0.24, 0.0, 0.24):
        c = roof(x, 3.225)
        turned(n, c - (0, 0.012, 0), (0, 1, 0), [(0.036, 0.0), (0.036, 0.024)], BLACKP, 10)
        turned(n, c - (0, 0.012, 0), (0, 1, 0), [(0.032, 0.022), (0.030, 0.050), (0.0, 0.066)], part((222, 122, 36), s="flat2", density=3.0, dirt=0.2, **PLAIN), 10)
    c = v3((-1.135, 3.010, 3.250))
    pipe(n, [(-1.120, 2.900, 3.260), (-1.135, 2.945, 3.250)], 0.013, BLACKP, sides=6)
    turned(n, c - (0, 0, 0.060), (0, 0, 1), [(0.0, 0.0), (0.044, 0.010), (0.070, 0.055), (0.074, 0.100), (0.066, 0.102)], BLACKP, 14)
    disc(n, c + (0, 0, 0.041), (0, 0, 1), 0.067, part((206, 212, 214), [["roundlens", 0.066]], s="glass", density=2.0, dirt=0.2, **PLAIN), 14)


def doors():
    hinges, handles = {}, {}
    for s, name in ((1, "door_l"), (-1, "door_r")):
        asm(name)
        F = lambda z, y, d=0.0: side(z, y, d) * (s, 1, 1)
        e = v3((s, 0, 0))
        skin(name, F, DOOR, hull([["kamaz_door", {"pane": PANE}]], density=1.1), e, holes=[PANE], vs=[2.05, SILL])
        band(name, [F(*p) for p in DOOR], [F(*p, 0.040) for p in DOOR], hull(density=0.5, dirt=0.4), closed=True, out=lambda p: (0, p[1] - 2.05, p[2] - 2.95))
        seal(name, F, PANE, e)
        skin(name + "@glass", lambda z, y: F(z, y, 0.014), PANE, GLASSP, e, us=(), vs=())
        post = [F(3.057, 2.255), F(3.057, 2.752)]
        box(name, (post[0] + post[1]) / 2, (0.016, 0.500, 0.016), BLACKP, r=rot(0, 0, s * 4.6))
        c = F(2.540, 2.010)
        box(name, c + e * 0.004, (0.012, 0.052, 0.150), hull(density=1.0))
        loft(name, [section(c + e * q, (0, 0, 1), (0, 1, 0), 0.130 - k, 0.026 - k * 0.3, 0.008, 1) for q, k in ((0.018, 0.0), (0.036, 0.006), (0.040, 0.020))], BLACKP, smoothed=0.6)
        for y in (1.62, 2.10):
            cyl(name, F(3.452, y - 0.045) + e * 0.006, F(3.452, y + 0.045) + e * 0.006, 0.013, hull(density=0.8), n=8)
        a, b = F(3.330, 2.030), F(3.330, 2.170)
        g = v3((s * 1.420, 2.440, 3.200))
        box(name, (a + b) / 2 + e * 0.006, (0.014, 0.190, 0.060), BLACKP)
        pipe(name, [a, g + (s * -0.060, -0.130, 0.0)], 0.012, BLACKP, sides=6)
        pipe(name, [b, g + (s * -0.050, -0.030, 0.0)], 0.012, BLACKP, sides=6)
        r = rot(s * -12.0, 0, 0)
        loft(name, [section(g + r[:, 2] * f, r[:, 0], (0, 1, 0), 0.160 - q, 0.300 - q, 0.040, 2) for f, q in ((-0.022, 0.0), (0.006, 0.0), (0.034, 0.030), (0.046, 0.090))],
             BLACKP, caps=(part((40, 41, 42), [["mirror_glass"]], s="flat2", density=1.5, dirt=0.1, **PLAIN), True), smoothed=0.4)
        hinges[name] = [s * 1.216, 2.034, 3.472]
        handles[name] = {"": list(map(float, c + e * 0.03)), "_in": [s * 1.150, 2.050, 2.620]}
    return hinges, handles


# ------------------------------------------------------------------ wings, bumper

def guard(n, path, x0, x1, thick=0.022, lip=0.050, mirror=B):
    """Rolled mudguard along [(z, y)], front to rear, lip on its outer edge."""
    up, lo = [], []
    for i, (z, y) in enumerate(path):
        a, b = path[max(i - 1, 0)], path[min(i + 1, len(path) - 1)]
        t = norm((0, b[1] - a[1], b[0] - a[0]))
        q = np.cross(t, (1, 0, 0))
        q = q if np.dot(q, (0, y - R, z - (path[0][0] + path[-1][0]) / 2)) > 0 else -q
        c = lambda x, d: v3((x, y, z)) - q * d
        up.append([c(x0, 0), c(x1 - 0.030, 0), c(x1 - 0.006, 0.008), c(x1, 0.028), c(x1 - 0.002, lip)])
        lo.append([c(x1 - 0.002, lip), c(x1 - 0.020, lip), c(x1 - 0.032, thick), c(x0, thick)])
    mid = v3((0, 0.75, (path[0][0] + path[-1][0]) / 2))
    away = lambda p: (0.4 if p[0] > x1 - 0.04 else 0.0, p[1] - mid[1], p[2] - mid[2])
    loft(n, up, WINGP, closed=False, mirror=mirror, smoothed=0.45, out=away)
    loft(n, lo, DARKP, closed=False, mirror=mirror, smoothed=0.45, out=lambda p: -v3(away(p)))
    for e, o in ((0, 1), (-1, -1)):
        T.fan(n, up[e] + lo[e][1:], BLACKP, (0, -1, o * 0.2), mirror=mirror)


def outside(n):
    asm("wings")
    guard(n, [(3.105, 0.840), (3.095, 1.080), (3.030, 1.235), (2.850, 1.412), (2.640, 1.516), (2.400, 1.556), (2.120, 1.548), (1.930, 1.470), (1.800, 1.300), (1.710, 1.080), (1.660, 0.800)], 0.700, 1.350)
    for z in AXLES[1:]:
        guard(n, [(z + 0.705 * math.sin(math.radians(a)), R + 0.705 * math.cos(math.radians(a))) for a in np.linspace(62, -62, 9)], 0.780, 1.300)
    before = len(K.NODES[n])
    # corner under the door with its steps
    low = lambda y, x, z0, z1: [(0.86, y, z0), (x, y, z0), (x, y, z1 - 0.04), (x - 0.05, y, z1), (0.86, y, z1)]
    loft(n, [low(1.262, 1.205, 3.090, 3.500), low(1.080, 1.200, 3.090, 3.480), low(0.860, 1.150, 3.100, 3.400)], WINGP, smoothed=0.6)
    box(n, (1.080, 0.852, 3.260), (0.260, 0.016, 0.320), part((58, 60, 56), [["tread_plate"]], s="metal", density=1.0, dirt=0.6))
    pipe(n, [(1.160, 0.850, 3.370), (1.215, 0.560, 3.370), (1.215, 0.560, 3.150), (1.160, 0.850, 3.150)], 0.012, BLACKP, sides=6)
    for z in (1.655, -3.030):
        box(n, (1.040, 0.660, z), (0.480, 0.400, 0.014), part((34, 34, 34), [["mudflap"]], s="rubber", density=0.7, dirt=0.8))
    for z in AXLES[1:]:
        pipe(n, [(0.480, 1.180, z), (0.800, R + 0.690, z), (1.250, R + 0.672, z)], 0.016, CHASSISP, sides=6)
    T.twin(n, before)

    asm("bumper")
    prof = rounded([(0.0, 0.930), (0.0, 1.205), (-0.150, 1.205), (-0.150, 0.930)], [0.022, 0.022, 0.006, 0.006], 2)
    metal = part(BLACK, s="paint", density=0.9, dirt=0.5, **PLAIN)
    loft(n, [[v3((x, y, 3.905 + z + dz)) for z, y in prof] for x, dz in ((-1.190, -0.030), (-1.080, 0.0), (1.080, 0.0), (1.190, -0.030))], metal, smoothed=0.7)
    skin(n, lambda x, y: v3((x, y, 3.907)), [(-1.070, 0.952), (1.070, 0.952), (1.070, 1.183), (-1.070, 1.183)], part(BLACK, [["kamaz_bumper"]], s="paint", density=1.1, dirt=0.5, unique=True, **PLAIN), (0, 0, 1))
    before = len(K.NODES[n])
    c = v3((0.870, 1.068, 3.905))
    turned(n, c, (0, 0, 1), [(0.062, 0.0), (0.062, 0.012), (0.052, 0.016)], BLACKP, 14)
    turned(n, c, (0, 0, 1), [(0.053, 0.013), (0.046, 0.030), (0.0, 0.038)], part((214, 98, 34), s="glass", density=1.6, dirt=0.2, **PLAIN), 14)
    pipe(n, [(0.640, 0.935, 3.800), (0.640, 0.800, 3.830), (0.820, 0.800, 3.830), (0.820, 0.935, 3.800)], 0.012, BLACKP, sides=6)
    pipe(n, [(0.440, 1.200, 3.700), (0.440, 1.262, 3.760), (0.440, 1.250, 3.840), (0.440, 1.205, 3.850)], 0.017, BLACKP, sides=6)
    T.twin(n, before)


# ------------------------------------------------------------------ chassis

def chassis(n):
    asm("frame")
    for s in (1, -1):
        box(n, (s * 0.440, 1.090, 0.000), (0.085, 0.250, 7.500), part((46, 47, 44), [["frame_rail"]], s="metal", density=0.45, dirt=0.8))
    for z in (3.700, 1.55, 0.70, -0.20, -1.692, -3.10, -3.70):
        box(n, (0, 1.090, z), (0.800, 0.170, 0.085), CHASSISP)
    asm("engine")
    box(n, (0, 1.150, 2.800), (0.620, 0.380, 1.200), part((54, 56, 52), [["engine"]], s="metal", density=0.45, dirt=0.5))
    box(n, (0, 0.850, 2.900), (0.420, 0.240, 0.760), DARKP, ch=0.05)
    box(n, (0, 1.150, 3.500), (0.880, 0.360, 0.100), DARKP)
    box(n, (0, 0.980, 1.850), (0.400, 0.330, 0.700), CHASSISP, ch=0.05)
    box(n, (0.02, 0.900, 0.900), (0.500, 0.380, 0.420), CHASSISP, ch=0.05)
    asm("axles")
    iron = part((58, 57, 52), s="metal", density=0.45, dirt=0.8)
    for i, z in enumerate(AXLES):
        cyl(n, (-0.820, R, z), (0.820, R, z), 0.070, iron, n=10)
        turned(n, (-0.055, R + 0.015, z), (1, 0, 0), [(0.075, -0.190), (0.180, -0.090), (0.200, 0.030), (0.140, 0.150), (0.075, 0.200)], iron, 14)
        cyl(n, (-0.055, R + 0.130, z), (-0.055, R + 0.150, z + (0.24 if i else -0.34)), 0.085, iron, n=10)
        for s in (1, -1):
            turned(n, (s * 0.660, R, z), (s, 0, 0), [(0.066, 0.0), (0.140, 0.040), (0.165, 0.110), (0.165, 0.170), (0.110, 0.180)], iron, 12)
    asm("springs")
    for s in (1, -1):
        O.leaves(n, s * 0.440, [(3.050, 0.945), (2.70, 0.815), (2.385, 0.775), (2.07, 0.815), (1.720, 0.945)], 0.078, 5)
        O.leaves(n, s * 0.580, [(-1.050, 0.815), (-1.38, 0.905), (-1.692, 0.945), (-2.00, 0.905), (-2.334, 0.815)], 0.092, 6)
        box(n, (s * 0.440, 0.725, 2.385), (0.130, 0.110, 0.180), CHASSISP)
        box(n, (s * 0.560, 0.820, -1.692), (0.140, 0.230, 0.200), CHASSISP)
        for z in AXLES[1:]:
            box(n, (s * 0.580, 0.728, z), (0.120, 0.140, 0.140), CHASSISP)
        cyl(n, (s * 0.570, 0.640, 2.460), (s * 0.540, 1.100, 2.640), 0.034, BLACKP, n=8)
    asm("shafts")
    for a, b in (((-0.05, 0.880, 0.70), (-0.055, 0.750, -0.780)), ((-0.05, 0.740, -1.200), (-0.055, 0.750, -2.170)), ((0.10, 0.840, 1.080), (-0.055, 0.755, 2.060))):
        cyl(n, a, b, 0.044, CHASSISP, n=8)
    asm("tanks")
    dark = part((40, 42, 38), [["tank"]], s="metal", density=0.9, dirt=0.6)
    loft(n, [section((0.930, 1.005, z), (1, 0, 0), (0, 1, 0), 0.560 - q, 0.420 - q, 0.070, 2) for z, q in ((0.193, 0.030), (0.202, 0.0), (0.954, 0.0), (0.963, 0.030))], dark, smoothed=0.5)
    for z in (0.340, 0.820):
        loft(n, [section((0.930, 1.005, z + o), (1, 0, 0), (0, 1, 0), 0.574, 0.434, 0.074, 2) for o in (-0.020, 0.020)], BLACKP, caps=(False, False), smoothed=0.5)
        box(n, (0.560, 0.930, z), (0.180, 0.240, 0.050), CHASSISP)
    pipe(n, [(1.120, 1.190, 0.580), (1.180, 1.250, 0.580)], 0.044, part((40, 42, 38), s="metal", density=0.8), sides=10)
    turned(n, (1.180, 1.250, 0.580), norm((0.7, 0.7, 0)), [(0.060, 0.0), (0.060, 0.030), (0.0, 0.042)], part((72, 73, 70), [["fuelcap"]], s="metal", density=1.6), 12)
    box(n, (-0.900, 1.020, 0.560), (0.560, 0.420, 0.760), part((40, 42, 38), [["ribbed_box"]], s="metal", density=0.9, dirt=0.5), ch=0.03)
    for z in (0.340, 0.780):
        box(n, (-0.560, 0.930, z), (0.180, 0.200, 0.050), CHASSISP)
    for s in (1, -1):
        for z, y in ((0.045, 1.110), (-0.175, 1.110), (-0.065, 0.915)):
            turned(n, (s * 0.620, y, z), (s, 0, 0), [(0.070, 0.0), (0.098, 0.030), (0.098, 0.480), (0.070, 0.520), (0.0, 0.530)], part((42, 43, 40), [["bottle_band"]], s="metal", density=0.7, dirt=0.6), 12)
        box(n, (s * 0.560, 1.020, -0.065), (0.180, 0.260, 0.050), CHASSISP)
    asm("exhaust")
    rust = part((84, 68, 56), s="metal", density=0.5, dirt=0.5)
    cyl(n, (-0.640, 0.760, 1.050), (-0.640, 0.760, 1.560), 0.100, rust, n=12)
    pipe(n, [(-0.400, 0.900, 2.300), (-0.560, 0.820, 1.800), (-0.640, 0.760, 1.560)], 0.038, rust, sides=6)
    pipe(n, [(-0.640, 0.760, 1.050), (-0.800, 0.740, 0.980), (-1.180, 0.730, 0.960)], 0.038, rust, sides=6)

    asm("behind_cab")
    c0, c1 = v3((TRACK, R, AXLES[0])), v3((-0.330, 1.960, 1.310))
    turn = rot(90, 0, 0)
    for f in list(K.NODES["wheel_0_l_mesh"]):
        K.NODES[n].append({**f, "p": [turn @ (p - c0) + c1 for p in f["p"]], "n": [turn @ q for q in f["n"]], "bake": False})
    for x in (-0.960, 0.300):
        pipe(n, [(x, 1.200, 1.310), (x, 2.300, 1.310), (x + (0.10 if x < 0 else -0.10), 2.600, 1.310)], 0.026, CHASSISP, sides=6)
        box(n, (x, 1.240, 1.310), (0.110, 0.070, 0.440), CHASSISP)
    pipe(n, [(-0.860, 2.600, 1.310), (0.200, 2.600, 1.310)], 0.026, CHASSISP, sides=6)
    for z in (1.210, 1.410):
        box(n, (-0.100, 1.300, z), (1.900, 0.060, 0.060), CHASSISP)
    turned(n, (0.720, 1.780, 1.110), (0, 0, 1), [(0.0, 0.0), (0.200, 0.010), (0.215, 0.040), (0.215, 0.400), (0.200, 0.430), (0.0, 0.440)], part((44, 46, 42), [["bands", 0.12]], s="metal", density=0.8, dirt=0.4), 16)
    box(n, (0.720, 1.450, 1.310), (0.300, 0.260, 0.300), CHASSISP)
    x, z = 0.720, 1.625
    pipe(n, [(x, 1.780, 1.520), (x, 1.800, z), (x, 1.920, z), (x, 2.960, z)], 0.070, hull(density=0.7), sides=12)
    turned(n, (x, 2.930, z), (0, 1, 0), [(0.074, 0.0), (0.120, 0.030), (0.134, 0.050), (0.134, 0.110), (0.110, 0.140), (0.0, 0.158)], hull([["capribs"]], density=1.0), 14)

    asm("rear_end")
    before = len(K.NODES[n])
    box(n, (0.930, 1.395, -3.880), (0.420, 0.130, 0.080), part((34, 34, 34), s="rubber", density=0.8), faces={"-z": part((150, 30, 24), [["tail_ru"]], s="flat2", density=2.4, unique=True, dirt=0.2, **PLAIN)})
    box(n, (0.620, 1.380, -3.820), (0.360, 0.050, 0.060), CHASSISP)
    T.twin(n, before)
    box(n, (0, 1.090, -3.760), (1.000, 0.240, 0.060), CHASSISP)
    cyl(n, (0, 1.080, -3.72), (0, 1.080, -3.84), 0.075, CHASSISP, n=12)
    pipe(n, [(0, 1.080, -3.820), (0, 1.080, -3.900), (0, 1.045, -3.955), (0, 0.985, -3.950), (0, 0.960, -3.905)], 0.026, BLACKP, sides=6)


# ------------------------------------------------------------------ loads

BED_X, BED_F, BED_R, BED_Y, RAIL = 1.300, 0.980, -3.900, 1.590, 2.070
POSTS = [0.940, -0.250, -1.460, -2.670, -3.860]
TILT = [(1.352, 1.985), (1.358, 2.50), (1.355, 3.080), (1.310, 3.290), (1.130, 3.480), (0.800, 3.605), (0.400, 3.668), (0.0, 3.688)]


def bed(n):
    asm("bed_floor")
    x, zm, ln = BED_X, (BED_F + BED_R) / 2, BED_F - BED_R
    skin(n, lambda a, z: v3((a, BED_Y, z)), [(-x, BED_R), (x, BED_R), (x, BED_F), (-x, BED_F)], part((96, 88, 68), [["planks", 0.186]], s="flat2", density=0.8, dirt=0.5, unique=True), (0, 1, 0), us=[0], vs=[-2.6, -1.4, -0.2])
    skin(n, lambda a, z: v3((a, BED_Y - 0.050, z)), [(-x, BED_R), (x, BED_R), (x, BED_F), (-x, BED_F)], DARKP, (0, -1, 0))
    rail = hull(density=0.7)
    for s in (1, -1):
        box(n, (s * (x + 0.015), BED_Y - 0.030, zm), (0.060, 0.085, ln + 0.04), rail)
        box(n, (s * 0.440, 1.320, zm), (0.090, 0.210, ln - 0.10), CHASSISP)
    for z in (BED_F, BED_R):
        box(n, (0, BED_Y - 0.030, z), (2 * x, 0.085, 0.060), rail)
    for z in np.linspace(BED_F - 0.25, BED_R + 0.25, 7):
        box(n, (0, 1.480, z), (2 * x - 0.10, 0.110, 0.070), CHASSISP)

    asm("bed_sides")
    h0, h1 = BED_Y + 0.004, RAIL

    def wall(F, u0, u1, out, mirror):
        prof = [(h0, 0.0)]
        for c in (0.105, 0.240, 0.375):
            prof += [(h0 + c - 0.046, 0.0), (h0 + c - 0.026, 0.022), (h0 + c + 0.026, 0.022), (h0 + c + 0.046, 0.0)]
        prof += [(h1, 0.0)]
        for o, d in ((1, 0.0), (-1, -0.026)):
            loft(n, [[F(u, y, p + d) for y, p in prof] for u in (u0, u1)], hull([["bed_board"]], density=0.9), closed=False, mirror=mirror, smoothed=0.7, out=tuple(o * q for q in out))
        band(n, [F(u0, h1, 0.0), F(u1, h1, 0.0)], [F(u0, h1, -0.026), F(u1, h1, -0.026)], hull(density=0.6), mirror=mirror, out=(0, 1, 0))
    for a, b in zip(POSTS, POSTS[1:]):
        wall(lambda z, y, p: v3((x + p, y, z)), a - 0.030, b + 0.030, OUT, n)
    wall(lambda a, y, p: v3((a, y, BED_F - 0.012 + p)), -x, x, (0, 0, 1), None)
    wall(lambda a, y, p: v3((a, y, BED_R + 0.012 - p)), -x, x, (0, 0, -1), None)
    before = len(K.NODES[n])
    for z in POSTS:
        box(n, (x + 0.012, (h0 - 0.05 + RAIL) / 2, z), (0.052, RAIL - h0 + 0.05, 0.076), hull([["stake"]], density=0.9))
        box(n, (x + 0.044, 1.700, z), (0.018, 0.060, 0.110), STEELP)
    for y in (1.690, 1.960):
        box(n, (0.880, y, BED_R - 0.020), (0.110, 0.045, 0.030), hull(density=0.8))
    asm("benches")
    wood = part((104, 92, 66), [["plank_paint"]], s="flat2", density=0.7, dirt=0.4)
    for a in (0.850, 1.000, 1.150):
        box(n, (a, 1.922, zm - 0.10), (0.125, 0.030, ln - 0.45), wood)
    for z in np.linspace(0.45, -3.55, 5):
        pipe(n, [(0.820, BED_Y, z), (0.820, 1.900, z), (1.270, 1.900, z)], 0.015, CHASSISP, sides=5)
    for y in (2.200, 2.360, 2.520):
        box(n, (x + 0.006, y, zm), (0.024, 0.095, ln - 0.06), wood)
    T.twin(n, before)

    asm("tilt")
    section_ = TILT + [(-a, b) for a, b in TILT[-2::-1]]
    zs = []
    for a, b in zip(POSTS, POSTS[1:]):
        zs += [(a, 0.0), ((a + b) / 2, 1.0)]
    zs = [(BED_F + 0.040, 0.0)] + zs[1:] + [(BED_R - 0.050, 0.0)]
    sag = lambda q, k, d: (q[0] * (1 - 0.010 * k) - math.copysign(d, q[0]) * (abs(q[0]) > 1e-6), q[1] - (0.022 * k + d) * (q[1] > 3.2))
    for d, o in ((0.0, 1), (0.012, -1)):
        loft(n, [[v3((*sag(q, k, d), z)) for q in section_] for z, k in zs], part(CANVAS, [["tilt_side"]] if o > 0 else [], s="flat2", density=0.9 if o > 0 else 0.5, dirt=0.5, unique=True), closed=False, smoothed=0.3,
             out=lambda p, o=o: (o * p[0] * 0.6, o * (p[1] - 2.9 if p[1] > 3.05 else 0.0), 0))
    cloth = part(CANVAS, [["tilt_end"]], s="flat2", density=0.8, dirt=0.4, unique=True)
    skin(n, lambda a, y: v3((a, y, BED_F + 0.040)), section_, cloth, (0, 0, 1), both=True)
    zb = BED_R - 0.050
    gap = [(1.030, 1.985), (1.030, 3.130), (0.930, 3.230), (-0.930, 3.230), (-1.030, 3.130), (-1.030, 1.985)]
    skin(n, lambda a, y: v3((a, y, zb)), section_ + gap[::-1], cloth, (0, 0, -1), both=True)
    pipe(n, [(-0.960, 3.265, zb - 0.045), (0.960, 3.265, zb - 0.045)], 0.062, part((86, 88, 64), [["roll"]], s="flat2", density=0.8, dirt=0.3), sides=10)
    for a in (-0.65, 0.0, 0.65):
        box(n, (a, 3.265, zb - 0.045), (0.030, 0.140, 0.136), BLACKP)
    for z in POSTS:
        ring = [(q[0] * 0.978, q[1] - 0.030 * (q[1] > 3.0), z) for q in section_[1:-1]]
        pipe(n, ring, 0.018, CHASSISP, sides=5)


def tanker(n):
    asm("tank")
    cy, a, b, zf, zr = 2.415, 1.035, 0.905, 0.960, -3.230

    def oval(k, z, m=28):
        p = 2 / 2.35
        return [v3((math.copysign(abs(math.sin(t)) ** p, math.sin(t)) * (a - k), cy + math.copysign(abs(math.cos(t)) ** p, math.cos(t)) * (b - k), z)) for t in (2 * math.pi * (j + 0.5) / m for j in range(m))]
    skinp = hull([["tank_shell"]], density=0.9, unique=True)
    loft(n, [oval(0.0, z) for z in (zf, -0.44, -1.84, zr)], skinp, caps=(False, False), smoothed=0.3)
    for z, s in ((zf, 1), (zr, -1)):
        rings = [oval(0.0, z), oval(0.030, z + s * 0.030), oval(0.30, z + s * 0.075), oval(0.62, z + s * 0.095)]
        loft(n, rings, hull(density=0.7, unique=True, **PLAIN), caps=(False, hull(density=0.7, **PLAIN)), smoothed=0.3, out=lambda p, s=s: (p[0] * 0.2, (p[1] - cy) * 0.2, s))
    for z in (0.900, -0.44, -1.84, -3.170):
        loft(n, [oval(-0.010, z + o) for o in (-0.030, 0.030)], hull(density=0.7), caps=(False, False), smoothed=0.3)
    for z in (0.60, -0.44, -1.84, -2.90):
        box(n, (0, 1.440, z), (1.500, 0.130, 0.120), CHASSISP)
        for s in (1, -1):
            box(n, (s * 0.700, 1.610, z), (0.340, 0.240, 0.100), CHASSISP, r=rot(0, 0, s * 32))
    for s in (1, -1):
        box(n, (s * 0.440, 1.300, -1.45), (0.090, 0.170, 4.900), CHASSISP)

    asm("lockers")
    before = len(K.NODES[n])
    box(n, (0.960, 1.800, -1.140), (0.330, 0.560, 4.060), hull(density=0.8), faces={"+x": hull([["locker_doors", 4]], density=1.0, unique=True)}, ch=0.024)
    pipe(n, [(0.500, 3.300, 0.850), (0.500, 3.460, 0.750), (0.500, 3.460, -0.620), (0.500, 3.300, -0.720)], 0.017, hull(density=0.7), sides=6)
    pipe(n, [(0.500, 3.300, -2.420), (0.500, 3.460, -2.520), (0.500, 3.460, -3.100), (0.500, 3.300, -3.180)], 0.017, hull(density=0.7), sides=6)
    pipe(n, [(0.500, 3.250, 0.060), (0.500, 3.460, 0.060)], 0.014, hull(density=0.7), sides=5)
    T.twin(n, before)
    for z, d in ((0.10, 1.40), (-2.84, 0.62)):
        box(n, (0, 3.336, z), (0.620, 0.024, d), part((66, 70, 56), [["tread_plate"]], s="metal", density=0.7, dirt=0.3))
    # pitched housing over the filler
    ring = lambda k, z: [v3((x * (1 - k * 0.25), 3.230 + (y - 3.230) * (1 - k * 0.45), z)) for x, y in ((-0.520, 3.230), (0.520, 3.230), (0.520, 3.440), (0.0, 3.610), (-0.520, 3.440))]
    loft(n, [ring(1, -0.700), ring(0, -0.860), ring(0, -2.200), ring(1, -2.360)], hull([["housing"]], density=0.9), smoothed=0.95)
    turned(n, (0, 3.580, -1.500), (0, 1, 0), [(0.170, 0.0), (0.170, 0.055), (0.150, 0.075), (0.0, 0.085)], hull([["capribs"]], density=1.2), 16)

    asm("pump_cabinet")
    z0, z1, y0, y1, hx = -3.300, -3.860, 1.500, 2.760, 1.100
    prof = rounded([(-hx, y0), (hx, y0), (hx, y1), (-hx, y1)], [0.02, 0.02, 0.14, 0.14], 3)
    loft(n, [[v3((x, y, z)) for x, y in prof] for z in (z0, z1)], hull([["cabinet_side"]], density=0.9, unique=True), caps=(hull(density=0.6), hull([["cabinet_rear"]], density=1.1, unique=True)), smoothed=0.5)
    for x in (-0.90, 0.90):
        disc(n, (x, 1.640, z1 - 0.004), (0, 0, -1), 0.040, part((176, 34, 28), [["roundlens", 0.040]], s="glass", density=1.8), 12)
    for x in (0.140, 0.500):
        pipe(n, [(x, 1.420, z1 - 0.060), (x, 2.780, z1 - 0.060), (x, 2.880, z1 + 0.020), (x, 2.860, z1 + 0.200), (x, 2.740, z1 + 0.220)], 0.016, BLACKP, sides=6)
    for y in np.arange(1.52, 2.76, 0.24):
        pipe(n, [(0.140, y, z1 - 0.060), (0.500, y, z1 - 0.060)], 0.012, BLACKP, sides=5)
    # delivery coupling at the hose node
    pipe(n, [(1.000, 1.510, -3.700), (1.000, 1.100, -3.700), (1.030, 1.010, -3.740), (1.110, 1.000, -3.800)], 0.045, part((70, 72, 68), s="metal", density=0.8, dirt=0.3), sides=10)
    turned(n, (1.110, 1.000, -3.800), norm((0.8, 0, -0.6)), [(0.048, 0.0), (0.070, 0.006), (0.070, 0.044), (0.056, 0.052), (0.0, 0.056)], part((122, 116, 88), [["fuelcap"]], s="metal", density=1.8, dirt=0.2), 14)
    red = part((158, 40, 30), s="paint", density=1.0, dirt=0.2)
    turned(n, (1.020, 1.560, 1.200), (0, 1, 0), [(0.0, 0.0), (0.070, 0.004), (0.075, 0.020), (0.075, 0.330), (0.050, 0.385), (0.022, 0.400), (0.022, 0.440), (0.0, 0.440)], red, 12)
    box(n, (0.930, 1.720, 1.200), (0.060, 0.300, 0.080), BLACKP)
    box(n, (0.900, 1.420, 1.260), (0.120, 0.300, 0.060), CHASSISP)


def build():
    cab(B)
    outside(B)
    hub = (TRACK, R, AXLES[0])
    O.wheel("wheel_0_l_mesh", hub)
    chassis(B)
    T.copies("wheel_0_l_mesh", {"wheel_%d_%s_mesh" % (i, "l" if s > 0 else "r"): (s * TRACK, R, z) for i, z in enumerate(AXLES) for s in (1, -1)}, hub)
    (bed if VEHICLE == "kamaz4310" else tanker)(B)
    return doors()


def main(work, vehicle="kamaz4310"):
    global VEHICLE
    VEHICLE = vehicle
    os.makedirs(work, exist_ok=True)
    T.SIZE = W
    T.reset()
    hinges, handles = build()
    rows = CAB_ROWS[1] - CAB_ROWS[0]
    T.finish(work, [(1024, 0, W - 1024, H), (0, rows, 1024, H - rows)], {"vehicle": vehicle, "sheet": [W, H], "cab_rows": CAB_ROWS, "axles": list(AXLES), "doors": hinges, "handles": handles}, samples=40, distance=0.6)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0], *args[1:2])

"""Bodywork of the Land Cruiser 79 single cab pickup as sold from 1999 to 2006: flat black grille with round lamps, amber corners,
slotted apron, steel bumper, trapezoid wheel arches, pickup body with rope hooks, TOYOTA tailgate, steel wheels, snorkel.

    blender -b --factory-startup --python "$PWD/tools/internal/exterior_lc79.py" -- <work dir>
    python tools/internal/truck_paint.py <work dir> --cab <model with the interior, from interior_lc79_paint.py> [--out dir]

Shapes were read off Toyota's press pictures of the HZJ79; the model is 1.19 times life size along, 1.16 in height and 1.43
across (the riders' seats set the width). Wheels, seats, bed floor, benches and doors stay where the old model had them.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402
import exterior_hilux as X  # noqa: E402
from exterior_hilux import (BLACKP, BODY, CHASSISP, CHROME, CHROMEP, GLOSSP, OUT, PLAIN, RUBBERP, STEELP, body, border, pane, part, wiper)  # noqa: E402
from interior_lc79 import BODY as BEIGE, frame_front, glass_foot, pane_x, post_z  # noqa: E402
from truck_kit import (K, asm, band, box, copies, crossings, crown, cyl, disc, drum, grown, half_grown, lathe, linear, loft, norm, pipe, rim, rot,  # noqa: E402
                       rounded, section, skin, smooth, split, v3)

VEHICLE = "toyota_land_cruiser_79"
GREY = (104, 105, 105)                     # arch flares, bars
WHEELC = (142, 143, 142)
WOOD = (134, 108, 78)
FLARE = part(GREY, s="rubber", density=0.9, dirt=1.1, **PLAIN)
DARK = part((24, 24, 25), s="rubber", density=0.6)

# ------------------------------------------------------------------ the body's surface

BELT, CREASE, SEAT_Y = 1.486, 1.180, 1.490
_low = smooth([(0.34, 1.160), (0.43, 1.182), (0.60, 1.212), (0.80, 1.232), (1.00, 1.242), (1.18, 1.243)])
_mid = smooth([(1.18, 1.243), (1.212, 1.235), (1.34, 1.232), (1.43, 1.229), (1.486, 1.221)])


def half(y):
    return _low(y) if y < CREASE else _mid(y)


def width(z, y):
    """Half width of the cab and wings; they draw in towards the nose, as the door tops do."""
    return half(y) - 0.0222 * max(0.0, z + 0.263)


def house(y):
    """Half width above the belt: the plane of the window frames."""
    return 1.186 - (y - 1.488) * 0.066


ZB, WREF, ZREF, PM, PN = 2.36, 1.186, 2.835, 6.0, 2.5
nose_z = smooth([(0.74, 2.770), (0.80, 2.800), (0.90, 2.828), (1.02, 2.835), (1.20, 2.818), (1.30, 2.796), (1.36, 2.770), (1.45, 2.72)])
_phi = np.linspace(0, math.pi / 2, 3000)
_cx, _cz = np.sin(_phi) ** (2 / PM), np.cos(_phi) ** (2 / PN)
_cs = np.concatenate([[0], np.cumsum(np.hypot(np.diff(_cx * WREF), np.diff(_cz * (ZREF - ZB))))])
S_SIDE = float(_cs[-1])


def front(s, y):
    """Surface of wings and nose: s metres from the middle of the nose, back along the side."""
    s = abs(s)
    if s >= S_SIDE:
        z = ZB - (s - S_SIDE)
        return width(z, y), y, z
    return width(ZB, y) * float(np.interp(s, _cs, _cx)), y, ZB + (nose_z(y) - ZB) * float(np.interp(s, _cs, _cz))


def s_at(z, y):
    return S_SIDE + ZB - z if z <= ZB else float(np.interp(-(z - ZB) / (nose_z(y) - ZB), -_cz, _cs))


def s_z(z):
    return s_at(z, 1.02)


def s_x(x):
    return float(np.interp(x / WREF, _cx, _cs))


def nose_out(p):
    return v3((max(p[0], 0) ** 5 * 0.6 + 0.01, 0.02, max(0.0, p[2] - 2.30) ** 2 * 2.2))


def off(s, y, d):
    p = v3(front(s, y))
    return p + norm(nose_out(p)) * d


# wheel arches: (z, y) of the opening from its front foot over the top to the rear foot
ARCH_F = rounded([(2.560, 0.800), (2.330, 1.010), (1.545, 1.010), (1.262, 0.450)], [0, 0.14, 0.16, 0], 4)
ARCH_R = rounded([(-1.345, 0.660), (-1.505, 0.985), (-2.265, 0.985), (-2.430, 0.660)], [0, 0.13, 0.13, 0], 4)


def offset_line(pts, d):
    """Open polyline moved outward (away from the wheel) by d, its feet kept at their height."""
    p = [np.array(q, float) for q in pts]
    out = []
    for i in range(len(p)):
        ds = [norm2(b - a) for a, b in ((p[i - 1], p[i]) if i else (p[0], p[1]), (p[i], p[i + 1]) if i + 1 < len(p) else (p[-2], p[-1]))]
        ns = [np.array((e[1], -e[0])) for e in ds]             # the line runs backwards: up and out is to its right
        m = ns[0] + ns[1]
        m = m / max(float(np.dot(m, m)) / 2, 0.4)
        out.append(p[i] + m * d)
    for k in (0, -1):
        e = norm2(p[1] - p[0]) if k == 0 else norm2(p[-2] - p[-1])
        if abs(e[1]) > 1e-6:
            out[k] = out[k] + e * (p[k][1] - out[k][1]) / e[1]
    return [tuple(q) for q in out]


def norm2(v):
    return np.array(v, float) / max(float(np.hypot(*v)), 1e-12)


def flare(n, line, at):
    """Moulded arch extension: swells out of the panel, then turns in round the opening. at(z, y): x of the panel."""
    rails = [(offset_line(line, 0.082), 0.000), (offset_line(line, 0.060), 0.034), (offset_line(line, 0.016), 0.046), (offset_line(line, 0.0), 0.036), (offset_line(line, 0.004), -0.060)]
    rings = [[v3((at(*r[i]) + h, r[i][1], r[i][0])) for r, h in rails] for i in range(len(line))]
    c = v3((1.0, 0.45, sum(p[0] for p in line) / len(line)))
    loft(n, rings, part(GREY, [["lc_flare"]], s="rubber", density=0.9, dirt=1.1, **PLAIN), closed=False, mirror=n, smoothed=0.55,
         out=lambda p: (1, 0, 0) if p[0] > at(p[2], p[1]) + 0.008 else tuple(c - p))


def liner(n, line, x0, x1):
    pts = offset_line(line, 0.012)
    band(n, [(x0, y, z) for z, y in pts], [(x1, y, z) for z, y in pts], DARK, mirror=n, out=lambda p: (0, 0.5 - p[1], (pts[0][0] + pts[-1][0]) / 2 - p[2]))
    skin(n, lambda z, y: (x1, y, z), pts, DARK, OUT, mirror=n)


# ------------------------------------------------------------------ nose

GRILLE = (0.985, 1.284)                                        # its lower and upper edge
S0, S1 = s_x(0.925), s_at(2.490, 1.14)                          # the corner lamp runs from s0 round to s1
SE = s_x(0.960)
shoulder = smooth([(0.70, 1.4905), (1.17, 1.488), (1.60, 1.452), (2.00, 1.408), (2.36, 1.352), (2.60, 1.312), (2.84, 1.302)])
hood_mid = smooth([(1.00, 1.590), (1.16, 1.583), (1.60, 1.554), (2.00, 1.512), (2.40, 1.448), (2.62, 1.396), (2.74, 1.348), (2.84, 1.308)])
hood_edge = smooth([(0.70, 1.545), (1.10, 1.534), (1.60, 1.500), (2.00, 1.458), (2.40, 1.396), (2.62, 1.350), (2.74, 1.322), (2.84, 1.300)])
hood_x = smooth([(0.70, 1.030), (1.10, 1.015), (2.00, 0.990), (2.80, 0.968)])
HZ = [1.065, 1.176, 1.40, 1.70, 2.00, 2.25, 2.45, 2.62, 2.69, 2.745, 2.786]          # stations of the seam between bonnet and wing
US = [0.0, 0.20, 0.40, 0.60, 0.78, 0.94, 1.02, 1.08, 1.14, 1.20, 1.28, 1.36, 1.46, 1.60, 1.80, 2.10, 2.40]


def hood(x, z):
    t = min(1.0, abs(x) / hood_x(z))
    a, b = hood_mid(z), hood_edge(z)
    k = 0.60 - 0.26 * (z - 1.16) / 1.5                           # the raised middle narrows towards the grille
    ridge = 0.020 * (1 - T.ramp(abs(x), k - 0.025, k + 0.030)) * (1 - T.ramp(z, 2.45, 2.72))
    return x, a - (a - b) * t ** 2.2 - 0.010 * (1 - T.ramp(z, 2.45, 2.72)) + ridge, z


def nose(n):
    asm("wings")
    s_door = s_z(1.176)
    y0, y1 = GRILLE
    arch = [(s_at(z, y), y) for z, y in offset_line(ARCH_F, 0.030)]
    low = [(0.0, 0.800), (0.40, 0.800), (0.80, 0.800), (s_x(0.96), 0.800)]
    top = [(s_at(z, shoulder(z)), shoulder(z)) for z in (1.176, 1.40, 1.70, 2.00, 2.25, 2.45, 2.62)] + [(SE, 1.303)]
    outline = [(0.0, y0)] + low + arch + [(s_door, 0.430)] + top + [(SE, y1 + 0.001), (S1, y1 - 0.010), (S1, y0 + 0.022), (S0, y0)]
    slots = [rounded([(a, 0.895), (b, 0.895), (b, 0.950), (a, 0.950)], 0.012) for a, b in ((0.030, 0.235), (0.285, 0.490))]
    vs = [0.60, 0.80, 0.90, 1.00, 1.10, CREASE, 1.212, 1.34, 1.43]
    a = [q for q in crossings(outline, CREASE) if q > S1 + 0.01]
    lines = [[(min(a) + 0.004, y), (s_door - 0.002, y)] for y in (CREASE, 1.212)]
    skin(n, front, outline, body([["lc_wing", {"door": s_door, "arch": arch, "lamp": S1, "badge": s_z(1.50), "repeater": s_z(1.42)}]], density=1.1), nose_out, holes=slots, lines=lines, us=US, vs=vs, mirror=n)
    for h in slots:
        rim(n, front, h, lambda q, y: off(q, y, -0.050), GLOSSP, nose_out, mirror=n, facing=-1, us=US, vs=vs)
        skin(n, lambda q, y: off(q, y, -0.046), grown(h, 0.004), DARK, nose_out, mirror=n, us=US)
    for s in (1, -1):
        before = len(K.NODES[n])
        skin(n, lambda z, y: (s * (width(z, y) + 0.003), y, z), [(1.330, 1.236), (1.640, 1.236), (1.640, 1.282), (1.330, 1.282)], body([["word", "LAND CRUISER", 0.036]], density=2.4, unique=True), (s, 0, 0), uv=lambda z, y: (-s * z, y))
        T.decal(n, before)
    # under the apron, back to the frame
    band(n, [front(s, 0.800) for s in (0.0, 0.40, 0.80, s_x(0.96), arch[0][0])], [(x, 0.780, 2.50) for x in (0.0, 0.40, 0.80, 0.94, 1.02)], part((34, 34, 34), s="metal", density=0.5), mirror=n, out=(0, -1, 0))

    asm("wing_tops")
    zz = [0.800, 0.95, *HZ[:8]]
    A = [v3(front(s_at(z, shoulder(z)), shoulder(z))) for z in zz]
    se = s_at(2.62, 1.312)
    A += [v3(front(se + (SE - se) * t, 1.312 - 0.009 * t)) for t in (0.35, 0.70, 1.0)]
    bz = zz + HZ[8:]
    B = [v3(hood(hood_x(z) + 0.006, z)) for z in bz]
    crown(n, A, B, body([["captop"]]), up=0.55, mirror=n)
    band(n, B, [p - (0.030, 0.014, 0) for p in B], GLOSSP, mirror=n, out=(-0.2, 1, 0))

    asm("corner_lamps")
    lens = lambda q, y: off(q, y, 0.003)
    lamp = [(S0, y0 + 0.004), (S1, y0 + 0.024), (S1, y1 - 0.012), (SE, y1 - 0.002), (S0, y1 - 0.002)]
    skin(n, lens, lamp, part((214, 120, 40), [["lc_corner", {"s0": S0, "s1": S1, "y0": y0, "y1": y1}]], s="flat2", density=2.3, dirt=0.4, unique=True, **PLAIN), nose_out, us=US, vs=[1.06, 1.14, 1.22], mirror=n)
    rim(n, lens, lamp, 0.052, GLOSSP, nose_out, mirror=n, us=US)

    skin(n, lambda q, y: off(q, y, -0.047), [(S0 - 0.03, y0 - 0.03), (S1 + 0.04, y0 - 0.01), (S1 + 0.04, y1 + 0.01), (S0 - 0.03, y1 + 0.015)], DARK, nose_out, us=US, mirror=n)

    asm("grille")
    g = [(0.0, y0), (S0 + 0.012, y0), (S0 + 0.012, y1), (0.0, y1)]
    skin(n, lambda q, y: off(q, y, -0.034), g, part((23, 23, 24), [["lc_grille"]], s="rubber", density=1.1, dirt=0.4), nose_out, us=US[:5], mirror=n)
    frame = part((46, 46, 47), s="rubber", density=1.2, dirt=0.5, **PLAIN)
    for a, b, o in ((y0, y0 + 0.026, 1), (y1 - 0.026, y1, -1)):
        q = [0.0, 0.2, 0.4, 0.6, 0.78, S0]
        band(n, [off(s, a, 0.006) for s in q], [off(s, b, 0.006) for s in q], frame, mirror=n, out=nose_out)
        e = b if o > 0 else a
        band(n, [off(s, e, 0.006) for s in q], [off(s, e, -0.036) for s in q], GLOSSP, mirror=n, out=(0, o, 0))
    band(n, [off(S0 - 0.020, y, 0.006) for y in (y0, 1.13, y1)], [off(S0, y, 0.006) for y in (y0, 1.13, y1)], frame, mirror=n, out=nose_out)
    for y in (1.052, 1.108, 1.164, 1.220):
        rings = [[off(q, y - 0.019, -0.004), off(q, y - 0.014, 0.004), off(q, y + 0.012, -0.004), off(q, y + 0.004, -0.032)] for q in (0.0, 0.18, 0.36, 0.520)]
        loft(n, rings, part((58, 58, 60), s="rubber", density=1.2, dirt=0.5, **PLAIN), caps=(False, True), mirror=n, smoothed=0.85)
    asm("headlamps")
    c = off(s_x(0.705), 1.134, -0.030)
    a = norm((0.05, 0.02, 1))
    before = len(K.NODES[n])
    lathe(n, c, a, [(0.118, 0.034), (0.128, 0.048), (0.150, 0.040), (0.158, 0.000)], CHROMEP, 20)
    lathe(n, c, a, [(0.0, 0.052), (0.060, 0.048), (0.100, 0.038), (0.118, 0.026)], part((196, 204, 208), [["sealed", 0.118]], s="glass", density=2.0, dirt=0.3, **PLAIN), 20)
    T.twin(n, before)
    asm("badge")
    c = off(0.0, 1.136, 0.004)
    a = norm((0, 0.02, 1))
    drum(n, c - a * 0.030, c + a * 0.010, 0.070, part(CHROME, s="metal", dirt=0.3), part(CHROME, [["toyota_badge", 0.070]], s="metal", density=3.6, unique=True, dirt=0.2), steps=18)

    asm("front_bumper")
    path = [(1.236, 2.640), (1.222, 2.765), (1.130, 2.872), (0.85, 2.922), (0.0, 2.945)]
    outward = [(1, 0), (0.94, 0.34), (0.42, 0.91), (0.11, 0.99), (0, 1)]
    prof = [(-0.070, 0.772), (0.000, 0.772), (0.014, 0.758), (0.014, 0.612), (0.000, 0.598), (-0.070, 0.598)]
    steel = part((30, 30, 31), [["lc_bumper"]], s="paint", density=0.9, dirt=0.9, **PLAIN)
    loft(n, [[v3((x + ox * u, v, z + oz * u)) for u, v in prof] for (x, z), (ox, oz) in zip(path, outward)], steel, closed=False, mirror=n, smoothed=0.6,
         out=lambda p: (max(0, p[0] - 1.0), (p[1] - 0.685) * 4, 0.35))
    band(n, [(x - 0.070 * ox, 0.772, z - 0.070 * oz) for (x, z), (ox, oz) in zip(path, outward)], [(x - 0.070 * ox, 0.598, z - 0.070 * oz) for (x, z), (ox, oz) in zip(path, outward)], steel, mirror=n, out=(-0.3, 0, -1))
    box(n, (0, 0.690, 2.960), (0.460, 0.130, 0.010), part((26, 26, 27), [["lc_name"]], s="flat2", density=2.2, unique=True, dirt=0.5))
    for s in (1, -1):
        box(n, (s * 0.46, 0.670, 2.760), (0.070, 0.100, 0.300), CHASSISP)
        pipe(n, [(s * 0.34, 0.596, 2.90), (s * 0.34, 0.545, 2.925), (s * 0.34, 0.545, 2.850), (s * 0.34, 0.590, 2.800)], 0.013, STEELP, sides=6)


def bonnet(n):
    asm("bonnet")
    q = [SE * k / 12 for k in range(12, -1, -1)]
    lip = [(front(s, 1.306)[0], front(s, 1.306)[2] + 0.004) for s in q]
    lip[0] = (hood_x(2.786), 2.786)
    rear = [(x, glass_foot(x)[1] + 0.062) for x in (0.0, 0.30, 0.60, 0.85)]
    side = [(hood_x(z), z) for z in HZ[:-1]]
    skin(n, hood, rear + side + lip, body([["lc_bonnet"]]), (0, 1, 0), us=[0.0, 0.20, 0.34, 0.42, 0.50, 0.58, 0.76], vs=[1.25, *HZ[2:-1]], mirror=n)
    E = [v3(hood(*p)) for p in side]
    band(n, E, [p - (0, 0.024, 0) for p in E], body(density=0.6), mirror=n, out=(1, 0, 0))
    A = [v3(hood(*p)) for p in lip]
    band(n, A, [off(s, GRILLE[1] - 0.002, 0.008) for s in q], body(density=0.8), mirror=n, out=(0, -0.2, 1))
    asm("cowl_outside")
    xs = (0.0, 0.30, 0.60, 0.85, hood_x(1.065) + 0.004)
    A = [v3(hood(x, glass_foot(x)[1] + 0.078)) - (0, 0.010, 0) for x in xs]
    B = [v3(screen(x / 1.104, 0.030)) + (0, 0.001, 0) for x in xs]
    # its ends run in under the pillar's foot
    A.append(v3((1.046, 1.526, 1.036)))
    B.append(v3((1.094, 1.587, 0.965)))
    band(n, A, B, body([["lc_cowl"]], density=1.1), mirror=n, out=(0, 1, 0.2))
    for s in (1, -1):
        x = s * 0.40
        box(n, (x, hood(x, 1.42)[1] + 0.008, 1.42), (0.040, 0.018, 0.030), BLACKP)
    for u0, u1, v in ((0.06, 0.78, 0.095), (-0.72, -0.02, 0.085)):
        wiper(n, screen, u0, u1, v)
    asm("flares")
    flare(n, ARCH_F, lambda z, y: front(s_at(z, y), y)[0])


# ------------------------------------------------------------------ cab

def screen(u, v):
    """Windscreen: bowed at the foot, straight at the head."""
    x = u * 1.104
    y0, z0 = glass_foot(x)
    return x * (1 - 0.012 * v), y0 + (2.135 - y0) * v, z0 + (0.548 - z0) * v


roof_mid = smooth([(-0.425, 2.196), (-0.385, 2.222), (-0.28, 2.243), (-0.05, 2.256), (0.20, 2.248), (0.42, 2.214), (0.54, 2.160)])


def roof(x, z):
    t = min(1.0, abs(x) / 1.02)
    ribs = 0.006 * sum(math.exp(-((abs(x) - c) / 0.030) ** 2) for c in (0.0, 0.28, 0.56, 0.84)) * T.ramp(z, -0.32, -0.22) * (1 - T.ramp(z, 0.25, 0.40))
    return x, roof_mid(z) - 0.026 * t ** 2.6 + ribs, z


REAR = -0.425                                                  # outer face of the cab's rear wall
WIN_REAR = rounded([(0.0, 1.649), (1.032, 1.649), (0.953, 2.016), (0.0, 2.042)], [0, 0.05, 0.06, 0])


def door_line():
    """(z, y) round the door, from its rear foot along the bottom, up the front and back along the belt."""
    return [(-0.266, 0.425), (1.169, 0.425), (1.169, BELT), (-0.266, BELT)]


def cab(n):
    asm("roof")
    zz = [0.540, 0.44, 0.30, 0.10, -0.10, -0.28, -0.36, -0.40, -0.425]
    skin(n, roof, [(0.0, 0.540), (0.55, 0.540), (1.020, 0.540), (1.020, -0.425), (0.0, -0.425)], body([["lc_roof"]], density=0.9), (0, 1, 0),
         us=[0.0, 0.14, 0.28, 0.42, 0.56, 0.70, 0.84], vs=[0.44, 0.30, 0.10, -0.10, -0.28, -0.36, -0.40], mirror=n)
    A = []
    for z in zz:
        back = 0.0 if z > -0.345 else 0.080 * (1 - math.sqrt(max(0.0, 1 - ((-0.345 - z) / 0.080) ** 2)))
        t = max(0.0, (z - 0.420) / 0.120)
        A.append(v3((house(2.140) - back - 0.040 * t, 2.140, z)))
    crown(n, A, [v3(roof(1.020, z)) for z in zz], body([["captop"]]), up=0.55, mirror=n)
    # brow over the windscreen, rain gutter over the door
    q = (0.0, 0.35, 0.70, 1.020)
    band(n, [roof(x, 0.540) for x in q], [screen(x / 1.092, 0.985) for x in q], body(density=0.8), mirror=n, out=(0, 0.4, 1))
    band(n, [v3((house(2.14) + 0.004, 2.128, z)) for z in (-0.33, 0.0, 0.40)], [v3((house(2.14) + 0.024, 2.142, z)) for z in (-0.33, 0.0, 0.40)], body(density=0.7), mirror=n, out=(1, 0, 0))
    band(n, [v3((house(2.14) + 0.024, 2.142, z)) for z in (-0.33, 0.0, 0.40)], [v3((house(2.14) - 0.004, 2.146, z)) for z in (-0.33, 0.0, 0.40)], body(density=0.7), mirror=n, out=(0, 1, 0))

    asm("pillars")
    ys = [1.4905, 1.55, 1.64, 1.76, 1.88, 2.00, 2.08, 2.140]
    at = lambda y: next(q for q in np.linspace(0, 1.02, 900) if screen(1.0, q)[1] >= y - 0.0004) if y > 1.585 else 0.0
    G = [v3(screen(0.985, at(y))) if y > 1.585 else v3((1.068, y, 0.978)) for y in ys]
    D = [v3((house(y), y, frame_front(y) + 0.007)) for y in ys]
    loft(n, [[g, (g * 0.35 + d * 0.65) + norm((1, 0.2, 0.7)) * 0.022, d] for g, d in zip(G, D)], body(), closed=False, mirror=n, smoothed=0.3, out=(1, 0.2, 0.6))
    # the same pillar from inside
    inner = part(BEIGE, s="flat2", density=0.5, body=True, dirt=0.0, **PLAIN)
    band(n, [v3((1.098, y, g[2] + 0.004)) for y, g in zip(ys, G)], [v3((1.1185, y, frame_front(y) + 0.004)) for y in ys], inner, mirror=n, out=(-1, 0, -0.3))
    band(n, [v3((1.1185, y, frame_front(y) + 0.006)) for y in ys], [v3((house(y), y, frame_front(y) + 0.006)) for y in ys], inner, mirror=n, out=(0, -0.3, -1))
    band(n, [(x, 2.119, 0.500) for x in (0.0, 1.109)], [(x, 2.134, 0.552) for x in (0.0, 1.109)], inner, mirror=n, out=(0, -1, -0.3))
    band(n, [(1.109, 2.119, z) for z in (-0.262, 0.10, 0.505)], [(house(2.12), 2.1275, z) for z in (-0.262, 0.10, 0.425)], inner, mirror=n, out=(0, -1, 0))

    asm("screen_frame")
    loop = [(1.0, t) for t in (0, 0.5, 1.0)] + [(u, 1.0) for u in (0.5, 0.0, -0.5)] + [(-1.0, t) for t in (1.0, 0.5, 0)] + [(u, 0.0) for u in (-0.75, -0.5, -0.25, 0.0, 0.25, 0.5, 0.75)]
    lift = norm((0, 0.6, 0.8)) * 0.004
    band(n, [v3(screen(*p)) + lift for p in loop], [v3(screen(u * 0.978, 0.024 + v * 0.950)) + lift for u, v in loop], part((22, 22, 23), s="rubber", density=0.7, dirt=0.3), closed=True, out=(0, 0.6, 0.8))
    border(n, screen, loop, (0.984, 0.012, 0.972), lift)
    pane("glass_windshield", screen, [(-0.995, 0.008), (0.995, 0.008), (0.995, 0.995), (-0.995, 0.995)], (0, 0.6, 0.8), [-0.75, -0.5, -0.25, 0.0, 0.25, 0.5, 0.75], [0.5])

    asm("cab_side")
    z0, z1 = -0.273, -0.345
    skin(n, lambda z, y: (width(z, y), y, z), [(z0, 0.350), (z1, 0.350), (z1, BELT), (z0, BELT)], body([["cab_side"]]), OUT, vs=[0.43, 0.60, 0.80, 1.00, CREASE, 1.212, 1.34, 1.43], mirror=n)
    skin(n, lambda z, y: (house(y), y, z), [(z0, 1.488), (z1, 1.488), (z1, 2.140), (z0, 2.140)], body(), OUT, vs=[1.80], mirror=n)
    band(n, [(half(BELT), BELT, z) for z in (z0, z1)], [(house(1.49), 1.489, z) for z in (z0, z1)], body(density=0.6), mirror=n, out=(0, 1, 0))
    turn = lambda f, y: [v3((f(y) - 0.080 * (1 - math.cos(t)), y, z1 - 0.080 * math.sin(t))) for t in (0, math.pi / 6, math.pi / 3, math.pi / 2)]
    away = lambda p: (p[0] - 1.05, 0, p[2] + 0.25)
    loft(n, [turn(half, y) for y in (0.350, 0.43, 0.60, 0.80, 1.00, CREASE, 1.212, 1.34, 1.43, BELT)], body(), closed=False, mirror=n, smoothed=0.3, out=away)
    loft(n, [turn(house, y) for y in (1.489, 1.80, 2.140)], body(), closed=False, mirror=n, smoothed=0.3, out=away)
    a, b = turn(half, BELT), turn(house, 1.489)
    band(n, a, b, body(density=0.6), mirror=n, out=(0, 1, 0))
    # black louvre behind the door
    F = lambda z, y: (width(z, y) + 0.004, y, z)
    skin(n, F, [(-0.284, 1.222), (-0.350, 1.222), (-0.350, 1.300), (-0.284, 1.300)], part((22, 22, 23), [["louvre", 3]], s="rubber", density=1.8, dirt=0.3), OUT, mirror=n)

    ring = [(x, y) for x, y in ((0.0, 0.350), (half(0.35) - 0.080, 0.350), (half(0.80) - 0.080, 0.80), (half(1.10) - 0.080, 1.10), (half(BELT) - 0.080, BELT), (house(1.49) - 0.080, 1.489), (house(2.14) - 0.080, 2.140), (1.020, 2.170), (0.55, 2.190), (0.0, 2.196))]
    wall = ring + WIN_REAR[::-1]
    skin(n, lambda x, y: (x, y, REAR), wall, body([["lc_rear"]], density=0.7), (0, 0, -1), mirror=n)
    asm("rear_window")
    band(n, [(x, y, REAR - 0.002) for x, y in WIN_REAR], [(x, y, -0.262) for x, y in WIN_REAR], RUBBERP, mirror=n, out=lambda p: v3((0.2, 1.85, -0.35)) - p)
    band(n, [(x, y, REAR - 0.004) for x, y in half_grown(WIN_REAR, 0.030)], [(x, y, REAR - 0.005) for x, y in WIN_REAR], RUBBERP, mirror=n, out=(0, 0, -1))
    pane("glass_rear", lambda x, y: (x, y, -0.345), half_grown(WIN_REAR, 0.004), (0, 0, -1), mirror="glass_rear")
    # inside: the wall round the window, the post behind the door
    hole = half_grown(WIN_REAR, 0.002)
    skin(n, lambda x, y: (x, y, -0.2612), [(0.0, 1.640), (1.109, 1.640), (1.109, 2.121), (0.0, 2.121)] + hole[::-1], inner, (0, 0, 1), mirror=n)

    asm("apertures")
    jamb = body(density=0.5)
    d = grown(door_line(), 0.007)
    d = [(z, min(y, 1.4885)) for z, y in d]
    depth = lambda z, y: (1.104, max(y, 0.4835) if y < 0.6 else y, max(-0.264, min(z, 1.165)))
    F = lambda z, y: (width(z, y), y, z)
    rim(n, F, [d[3], d[0], d[1], d[2]], depth, jamb, OUT, mirror=n, closed=False, facing=-1, vs=[0.43, 0.60, 0.80, 1.00, CREASE, 1.212, 1.34, 1.43])
    ys = [1.489, 1.80, 2.128]
    band(n, [(house(y), y, -0.272) for y in ys], [(1.109, y, -0.262) for y in ys], inner, mirror=n, out=(0, 0, 1))
    # the cowl's side over the door's front end
    zz = (0.800, 0.95, 1.065, 1.176)
    band(n, [(width(z, BELT), shoulder(z) - 0.001, z) for z in zz], [(1.100, shoulder(z) - 0.001, z) for z in zz], jamb, mirror=n, out=(0, -1, 0))
    band(n, [(1.104, y, 1.165) for y in (1.180, BELT)], [(1.00, y, 1.165) for y in (1.180, BELT)], DARK, mirror=n, out=(0, 0, -1))
    band(n, [(1.109, y, 1.163) for y in (1.20, 1.45)], [(0.845, y, 1.163) for y in (1.20, 1.45)], DARK, mirror=n, out=(0, 0, -1))

    asm("sills")
    prof = [(0.418, 0.000), (0.385, -0.004), (0.352, -0.030), (0.345, -0.110)]
    loft(n, [[v3((width(z, max(0.36, y)) + e, y, z)) for y, e in prof] for z in (-0.345, 0.40, 1.262)], body([["sill"]], density=0.8), closed=False, mirror=n, smoothed=0.3, out=(1, -0.2, 0))
    asm("side_steps")
    pipe(n, [(1.130, 0.330, -0.36), (1.215, 0.318, -0.30), (1.215, 0.318, 1.12), (1.130, 0.330, 1.18)], 0.030, part((158, 160, 162), [["step_tread"]], s="metal", density=0.9), sides=8)
    for z in (-0.20, 0.42, 1.02):
        for s in (1, -1):
            box(n, (s * 1.02, 0.335, z), (0.36, 0.036, 0.050), CHASSISP)


def snorkel(n):
    """Raised air intake up the starboard pillar, clear of the door's swing."""
    asm("snorkel")
    P = part((31, 31, 32), s="rubber", density=0.9, dirt=0.7)
    line = [(1.150, 1.290, 1.68), (1.232, 1.310, 1.62), (1.258, 1.370, 1.450), (1.258, 1.500, 1.285), (1.250, 1.590, 1.090), (1.240, 1.800, 0.775), (1.218, 2.060, 0.583), (1.205, 2.215, 0.492), (1.205, 2.300, 0.480)]
    pts = [v3((-x, y, z)) for x, y, z in line]
    size = [(0.13, 0.11), (0.13, 0.11), (0.10, 0.105), (0.085, 0.10), (0.080, 0.090), (0.076, 0.084), (0.074, 0.080), (0.078, 0.078), (0.080, 0.080)]
    rings = []
    for i, p in enumerate(pts):
        d = norm(pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)])
        ax = v3((-1, 0, 0)) if abs(d[0]) < 0.8 else v3((0, 0, 1))
        ax = norm(ax - d * np.dot(ax, d))
        rings.append(section(p, ax, np.cross(d, ax), *size[i], 0.028, 2))
    loft(n, rings, P, smoothed=0.5)
    top = pts[-1]
    lathe(n, top - (0, 0.010, 0), (0, 1, 0), [(0.0, 0.112), (0.050, 0.104), (0.078, 0.080), (0.078, 0.050), (0.058, 0.044), (0.058, 0.0)], part((36, 36, 37), [["louvre", 4]], s="rubber", density=1.1), 12)
    for i in (5, 6):
        p = pts[i]
        box(n, p + (0.040, 0, -0.020), (0.050, 0.030, 0.050), P)


# ------------------------------------------------------------------ doors

DOORS = {"door_l": (1, (1.2070, 1.19531, 1.1660)), "door_r": (-1, (-1.2070, 1.19531, 1.1660))}
HANDLE, PULL = (-0.090, 1.262), (0.215, 1.312)


def doors():
    name, other = "door_l", "door_r"
    asm("doors")
    F = lambda z, y: (width(z, y), y, z)
    outline = door_line()
    lines = [[(-0.265, y), (1.168, y)] for y in (CREASE, 1.212)]
    skin(name, F, outline, body([["lc_door", {"outline": outline, "handle": HANDLE}]], density=1.15), OUT, lines=lines, us=[0.10, 0.45, 0.80], vs=[0.60, 0.80, 1.00, 1.34, 1.43], mirror=other)
    rim(name, F, outline, lambda z, y: (1.1125, max(y, 0.431) if y < 0.6 else y, max(-0.2632, min(z, 1.1662))), body(density=0.5), OUT, mirror=other, vs=[0.60, 0.80, 1.00, CREASE, 1.34, 1.43])
    # the panes: main and quarter light in one, as their frame stands on the lining's node
    w = 0.020
    y0, y1 = 1.480, 2.094
    pane(name + "@glass", lambda z, y: (pane_x(y), y, z), [(post_z(y0) - 0.004, y0), (frame_front(y0, w), y0), (frame_front(y1, w), y1), (post_z(y1) - 0.004, y1)], OUT, mirror=other + "@glass")
    asm("door_posts")
    steel = body(density=0.8)
    ys = [BELT, 1.80, 2.1215]
    rear = -0.2655
    band(name, [(house(y), y, rear) for y in ys], [(house(y), y, post_z(y)) for y in ys], steel, mirror=other, out=OUT)
    band(name, [(1.1185, y, rear) for y in ys], [(1.1185, y, post_z(y)) for y in ys], steel, mirror=other, out=(-1, 0, 0))
    band(name, [(house(y), y, rear) for y in ys], [(1.1185, y, rear) for y in ys], steel, mirror=other, out=(0, 0, -1))
    band(name, [(house(y), y, post_z(y)) for y in ys], [(1.1185, y, post_z(y)) for y in ys], steel, mirror=other, out=(0, 0, 1))
    band(name, [(house(2.1215), 2.1215, z) for z in (rear, post_z(2.1215))], [(1.1185, 2.1215, z) for z in (rear, post_z(2.1215))], steel, mirror=other, out=(0, 1, 0))
    asm("door_fittings")
    z0, y = HANDLE
    rings = [section((width(z0, y) + d, y, z0 + q), (1, 0, 0), (0, 1, 0), 0.014, h, 0.005, 1) for q, d, h in ((-0.098, 0.004, 0.030), (-0.080, 0.024, 0.032), (0.0, 0.028, 0.032), (0.080, 0.024, 0.032), (0.098, 0.004, 0.030))]
    loft(name, rings, CHROMEP, mirror=other)
    for y in (0.62, 1.02):
        cyl(name, (1.198, y - 0.040, 1.176), (1.198, y + 0.040, 1.176), 0.013, body(), n=6)
        cyl(other, (-1.198, y - 0.040, 1.176), (-1.198, y + 0.040, 1.176), 0.013, body(), n=6)
    asm("mirrors")
    before = len(K.NODES[name])
    foot, knee, c = v3((1.196, 1.520, 0.770)), v3((1.330, 1.600, 0.800)), v3((1.392, 1.735, 0.800))
    box(name, foot + (0.004, 0, 0), (0.030, 0.085, 0.060), BLACKP)
    pipe(name, [foot, knee, c + (-0.030, -0.130, 0.012), c + (-0.030, 0.130, 0.012)], 0.0105, BLACKP, sides=6)
    ax, az = norm(v3((1, 0, 0.14))), norm(v3((-0.14, 0, 1)))
    rings = [section(c + az * d, ax, (0, 1, 0), w, h, r, 2) for d, w, h, r in ((-0.026, 0.180, 0.262, 0.030), (0.012, 0.186, 0.268, 0.034), (0.040, 0.150, 0.230, 0.040))]
    loft(name, rings, part((33, 33, 34), s="rubber", density=1.0, dirt=0.6), caps=(part((128, 146, 160), [["mirror_face"]], s="glass", density=1.5, dirt=0.3), part((33, 33, 34), s="rubber", dirt=0.6)))
    T.twin(name, before, other)


# ------------------------------------------------------------------ pickup body

BED0, BED1, FLOOR, RAIL, FOOT = -0.462, -3.610, 0.796, 1.400, 0.660
_bed = smooth([(0.66, 1.228), (0.80, 1.236), (1.00, 1.238), (1.14, 1.238), (1.165, 1.230), (1.340, 1.230), (1.40, 1.230)])


def bed(n):
    asm("bed_side")
    F = lambda z, y: (_bed(y), y, z)
    arch = offset_line(ARCH_R, 0.030)
    outline = [(BED0, RAIL), (BED0, FOOT)] + arch + [(BED1 + 0.070, FOOT), (BED1 + 0.070, RAIL)]
    skin(n, F, outline, body([["lc_bedside", {"arch": arch}]], density=1.05), OUT, lines=[[(BED0 - 0.001, y), (BED1 + 0.071, y)] for y in (1.14, 1.165)], vs=[0.80, 1.00, 1.34], us=[-1.0, -2.8], mirror=n)
    before = len(K.NODES[n])
    flap = rounded([(-0.905, 1.185), (-1.095, 1.185), (-1.095, 1.325), (-0.905, 1.325)], 0.025)
    skin(n, lambda z, y: (_bed(y) + 0.003, y, z), flap, body([["flap"]], density=1.6), OUT)
    T.decal(n, before)
    flare(n, ARCH_R, lambda z, y: _bed(y))
    # corner posts, with the rail's lip and its rope hooks
    post = [v3((_bed(1.0) + 0.006, 0, BED1 + 0.072)), v3((_bed(1.0) + 0.006, 0, BED1 - 0.004)), v3((1.130, 0, BED1 - 0.004))]
    for a, b, o in ((post[0], post[1], (1, 0, 0)), (post[1], post[2], (0, 0, -1))):
        band(n, [a + (0, y, 0) for y in (FOOT, RAIL)], [b + (0, y, 0) for y in (FOOT, RAIL)], body(), mirror=n, out=o)
    band(n, [post[0] + (0, y, 0) for y in (FOOT, RAIL)], [post[0] + (-0.012, y, 0) for y in (FOOT, RAIL)], body(density=0.6), mirror=n, out=(0, 0, 1))
    rail = body(density=0.8)
    prof = [(1.232, 1.338), (1.262, 1.344), (1.262, 1.398), (1.250, 1.408), (1.174, 1.408), (1.162, 1.396), (1.162, 1.330)]
    loft(n, [[v3((x, y, z)) for x, y in prof] for z in (BED0, -2.0, BED1 + 0.010)], rail, closed=False, mirror=n, smoothed=0.8, out=lambda p: (p[0] - 1.215, (p[1] - 1.34) * 0.8, 0))
    for z in (BED0, BED1 + 0.010):
        T.fan(n, [(x, y, z) for x, y in prof], rail, (0, 0, 1 if z == BED0 else -1), mirror=n)
    hook = part((150, 150, 146), s="metal", density=0.8)
    for z in (-0.72, -1.26, -1.80, -2.34, -2.88, -3.40):
        for s in (1, -1):
            box(n, (s * 1.256, 1.318, z), (0.012, 0.052, 0.034), body(), skip=("+y",))
            pipe(n, [(s * 1.255, 1.300, z - 0.014), (s * 1.280, 1.286, z - 0.026), (s * 1.280, 1.286, z + 0.026), (s * 1.255, 1.300, z + 0.014)], 0.006, hook, sides=5)
    # step box under the body's front end
    asm("tool_box")
    for s in (1, -1):
        box(n, (s * 1.100, 0.578, -0.775), (0.240, 0.170, 0.500), body(), faces={"+x" if s > 0 else "-x": body([["lc_step"]], density=1.5)})
    skirt = [(FOOT, BED0), (FOOT, -1.31), None, (FOOT, -2.47), (FOOT, BED1 + 0.07)]
    for run in (skirt[:2], skirt[3:]):
        band(n, [(_bed(y), y, z) for y, z in run], [(1.06, y + 0.06, z) for y, z in run], CHASSISP, mirror=n, out=(0, -1, 0))

    asm("bed_inside")
    inx, zf, zr = 1.168, BED0 - 0.024, BED1 + 0.056
    floor = part((112, 108, 98), [["bed_floor"]], s="paint", density=0.75, dirt=1.2, **PLAIN)
    wallp = body([["lc_bedwall"]], density=0.6, dirt=1.1)
    house_ = [(-1.318, FLOOR), (-1.470, 1.030), (-2.300, 1.030), (-2.452, FLOOR)]
    skin(n, lambda x, z: (x, FLOOR, z), [(0, zf), (inx, zf), (inx, -1.318), (0.790, -1.318), (0.790, -2.452), (inx, -2.452), (inx, zr), (0, zr)], floor, (0, 1, 0), mirror=n)
    skin(n, lambda z, y: (inx, y, z), [(zf, FLOOR)] + house_ + [(zr, FLOOR), (zr, 1.360), (zf, 1.360)], wallp, (-1, 0, 0), mirror=n)
    band(n, [(inx, y, z) for z, y in house_], [(0.790, y, z) for z, y in house_], floor, mirror=n, out=lambda p: (0, p[1] - 0.80, (p[2] + 1.886) * 0.5))
    skin(n, lambda z, y: (0.790, y, z), house_, part((112, 108, 98), s="paint", density=0.6, dirt=1.2), (-1, 0, 0), mirror=n)
    skin(n, lambda x, y: (x, y, zf), [(0, FLOOR), (inx, FLOOR), (inx, RAIL), (0, RAIL)], wallp, (0, 0, -1), mirror=n)
    skin(n, lambda x, y: (x, y, BED0 - 0.003), [(0, FOOT), (1.22, FOOT), (1.22, RAIL), (0, RAIL)], body(density=0.35), (0, 0, 1), mirror=n)
    band(n, [(x, RAIL, BED0) for x in (0.0, 0.6, 1.17)], [(x, RAIL, zf) for x in (0.0, 0.6, 1.17)], rail, mirror=n, out=(0, 1, 0))

    asm("tailgate")
    skin(n, lambda x, y: (x, y, BED1 + 0.024), [(1.100, 0.690), (1.170, 0.690), (1.170, 1.400), (1.100, 1.400)], DARK, (0, 0, -1), mirror=n)
    G = lambda x, y: (x, y, BED1 - 0.004 - 0.010 * T.ramp(y, 0.965, 1.005) * (1 - T.ramp(y, 1.300, 1.340)))
    gate = [(-1.120, 0.915), (1.120, 0.915), (1.120, 1.404), (-1.120, 1.404)]
    skin(n, G, gate, body([["lc_gate"]], density=1.2, unique=True), (0, 0, -1), vs=[0.965, 1.005, 1.300, 1.340], us=[-0.56, 0.0, 0.56], uv=lambda x, y: (-x, y))
    band(n, [(x, 1.404, BED1 - 0.004) for x in (-1.120, 1.120)], [(x, 1.404, zr) for x in (-1.120, 1.120)], rail, out=(0, 1, 0))
    skin(n, lambda x, y: (x, y, zr), [(-1.168, FLOOR), (1.168, FLOOR), (1.168, 1.404), (-1.168, 1.404)], wallp, (0, 0, 1))
    skin(n, lambda x, y: (x, y, BED1 + 0.004), [(-1.130, 0.690), (1.130, 0.690), (1.130, 0.912), (-1.130, 0.912)], body([["lc_sill"]], density=0.9, unique=True), (0, 0, -1), uv=lambda x, y: (-x, y))
    for s in (1, -1):
        for y in (1.30, 1.02):                                  # latches and hinges
            box(n, (s * 1.132, y, BED1 - 0.018), (0.070, 0.050, 0.024), hook)
        box(n, (s * 1.010, 0.826, BED1 - 0.014), (0.300, 0.118, 0.034), GLOSSP, faces={"-z": part((156, 30, 26), [["lc_tail", s]], s="flat2", density=2.4, unique=True, dirt=0.5, **PLAIN)})
    asm("rear_bumper")
    for s in (1, -1):
        box(n, (s * 0.760, 0.692, -3.680), (0.780, 0.075, 0.170), part((150, 151, 152), [["lc_treadplate"]], s="metal", density=1.5, dirt=0.9), ch=0.016)
        box(n, (s * 0.470, 0.680, -3.560), (0.070, 0.060, 0.240), CHASSISP)
    box(n, (0, 0.826, BED1 - 0.008), (0.420, 0.112, 0.012), part((222, 222, 214), [["plate", "rear"]], s="flat2", density=2.0, unique=True, dirt=0.8))
    box(n, (0, 0.640, -3.560), (0.120, 0.100, 0.160), CHASSISP)
    pipe(n, [(0.0, 0.600, -3.54), (0.0, 0.600, -3.70)], 0.026, CHASSISP, sides=6)
    cyl(n, (0.0, 0.600, -3.700), (0.0, 0.655, -3.700), 0.026, STEELP, n=8)

    asm("hoop")
    P = part(GREY, s="paint", density=0.9, dirt=0.6)
    half_ = [(1.165, 1.405, -0.520), (1.160, 1.80, -0.515), (1.128, 2.085, -0.510), (1.040, 2.185, -0.508), (0.90, 2.212, -0.508), (0.0, 2.224, -0.508)]
    pipe(n, half_ + [(-x, y, z) for x, y, z in half_[-2::-1]], 0.030, P, sides=8)
    pipe(n, [(-1.160, 1.600, -0.515), (1.160, 1.600, -0.515)], 0.017, P, sides=6, caps=False)
    for x in (0.21, 0.63):
        for s in (1, -1):
            pipe(n, [(s * x, 1.600, -0.513), (s * x, 2.215, -0.508)], 0.012, P, sides=5, caps=False)
    for s in (1, -1):
        pipe(n, [(s * 1.160, 1.850, -0.515), (s * 1.190, 1.408, -0.860)], 0.022, P, sides=6)
        box(n, (s * 1.190, 1.414, -0.860), (0.070, 0.014, 0.110), P)
        box(n, (s * 1.180, 1.414, -0.520), (0.090, 0.014, 0.110), P)


def benches(n):
    """Slatted seats down both sides of the bed."""
    asm("benches")
    wood = part(WOOD, [["plank"]], s="canvas", density=0.9, dirt=0.8)
    for s in (1, -1):
        for x in (0.735, 0.865, 0.995, 1.105):
            box(n, (s * x, 1.119, -2.045), (0.112 if x < 1.1 else 0.090, 0.026, 2.890), wood, skip=("-y",) if x > 0.74 else ())
        box(n, (s * 0.900, 1.099, -2.045), (0.400, 0.018, 2.860), part((60, 58, 54), s="metal", density=0.4), skip=("+y",))
        for z in (-0.68, -1.36, -2.40, -3.10, -3.42):
            pipe(n, [(s * 0.730, 1.094, z), (s * 0.760, FLOOR, z)], 0.016, STEELP, sides=5, caps=False)


# ------------------------------------------------------------------ underneath and wheels

def underneath(n):
    asm("floor_pan")
    P = part((38, 37, 35), s="metal", density=0.22, dirt=1.4, **PLAIN)
    skin(n, lambda x, z: (x, 0.440, z), [(0, -0.42), (1.10, -0.42), (1.10, 1.17), (0.82, 1.17), (0, 1.17)], P, (0, -1, 0), mirror=n)
    skin(n, lambda x, z: (x, 0.520, z), [(0, 1.16), (0.700, 1.16), (0.700, 2.62), (0, 2.62)], P, (0, -1, 0), mirror=n, both=True)
    skin(n, lambda x, z: (x, FLOOR - 0.022, z), [(0, BED0), (1.20, BED0), (1.20, -1.310), (0.790, -1.310), (0.790, -2.460), (1.20, -2.460), (1.20, BED1 + 0.02), (0, BED1 + 0.02)], P, (0, -1, 0), mirror=n)
    asm("chassis")
    rail = [(0.450, 0.655, 2.780), (0.450, 0.610, 2.45), (0.450, 0.585, 1.90), (0.470, 0.470, 1.25), (0.480, 0.385, 0.60), (0.480, 0.400, -0.40), (0.470, 0.600, -1.10), (0.470, 0.690, -1.80), (0.470, 0.690, -2.40), (0.470, 0.660, -3.56)]
    loft(n, [section(p, (1, 0, 0), (0, 1, 0), 0.075, 0.120, 0.010, 1) for p in rail], CHASSISP, mirror=n, smoothed=0.8)
    for z, y in ((2.55, 0.60), (1.00, 0.40), (-0.25, 0.39), (-1.45, 0.66), (-2.42, 0.69), (-3.48, 0.66)):
        box(n, (0, y, z), (0.900, 0.070, 0.080), CHASSISP)
    asm("axles")
    for z, x in ((1.886, 0.24), (-1.886, 0.0)):
        pipe(n, [(-0.95, 0.452, z), (0.95, 0.452, z)], 0.048, CHASSISP, sides=7)
        lathe(n, (x, 0.452, z), (0, 0, 1), [(0.028, 0.170), (0.100, 0.140), (0.150, 0.040), (0.150, -0.040), (0.110, -0.110), (0.020, -0.130)], CHASSISP, 10)
    for s in (1, -1):
        # coils and arms in front, leaves behind
        lathe(n, (s * 0.60, 0.500, 1.886), (0, 1, 0), [(0.070, 0.250), (0.070, 0.0)], part((36, 36, 36), [["coil"]], s="metal", density=0.9), 10)
        pipe(n, [(s * 0.60, 0.470, 1.95), (s * 0.52, 0.440, 1.05)], 0.030, CHASSISP, sides=6)
        pipe(n, [(s * 0.72, 0.440, 1.99), (s * 0.66, 0.860, 1.94)], 0.034, part((168, 142, 44), s="paint"), sides=6)
        for k, (w, dy) in enumerate(((0.66, 0.0), (0.44, -0.022))):
            pts = [(s * 0.600, 0.580 + dy - 0.085 * (1 - (q / 0.66) ** 2), -1.886 + q) for q in np.linspace(-w, w, 4)]
            loft(n, [section(p, (1, 0, 0), (0, 1, 0), 0.075, 0.018, 0.0, 1) for p in pts], STEELP if k == 0 else CHASSISP, smoothed=0.8)
        pipe(n, [(s * 0.76, 0.400, -2.00), (s * 0.68, 0.700, -1.74)], 0.028, part((168, 142, 44), s="paint"), sides=5)
    pipe(n, [(-0.86, 0.430, 2.06), (0.86, 0.430, 2.06)], 0.017, STEELP, sides=5)
    asm("driveline")
    box(n, (0, 0.470, 1.45), (0.300, 0.180, 0.800), CHASSISP, ch=0.04)
    box(n, (0.03, 0.400, 0.35), (0.320, 0.150, 0.420), CHASSISP, ch=0.04)
    pipe(n, [(0.0, 0.400, 0.15), (0.0, 0.452, -1.74)], 0.034, STEELP, sides=7)
    pipe(n, [(0.14, 0.400, 0.52), (0.24, 0.452, 1.72)], 0.026, STEELP, sides=6)
    box(n, (-0.760, 0.560, -0.98), (0.420, 0.200, 0.66), part((58, 56, 54), s="metal", density=0.5), ch=0.03)
    asm("exhaust")
    pipe(n, [(-0.30, 0.400, 1.10), (-0.32, 0.360, 0.50), (-0.32, 0.360, 0.10)], 0.030, STEELP, sides=6)
    loft(n, [section((-0.32, 0.358, z), (1, 0, 0), (0, 1, 0), w, h, 0.05, 2) for z, w, h in ((0.11, 0.10, 0.08), (0.05, 0.210, 0.130), (-0.60, 0.210, 0.130), (-0.66, 0.10, 0.08))], STEELP, smoothed=0.4)
    pipe(n, [(-0.32, 0.360, -0.65), (-0.34, 0.480, -1.20), (-0.34, 0.640, -1.70), (-0.34, 0.640, -2.10), (-0.66, 0.540, -2.70), (-0.98, 0.520, -3.10), (-1.10, 0.515, -3.22)], 0.028, STEELP, sides=6)
    asm("wheel_arches")
    liner(n, ARCH_F, 1.160, 0.700)
    liner(n, ARCH_R, 1.190, 0.800)
    asm("mudflaps")
    flap = part((28, 28, 28), [["mudflap"]], s="rubber", density=0.7)
    for z, a, b in ((1.268, 0.215, 0.560), (-2.462, 0.215, 0.800)):
        for s in (1, -1):
            box(n, (s * 1.075, (a + b) / 2, z), (0.270, b - a, 0.014), flap)


WHEEL_AT = {"wheel_0_l_mesh": (1.063, 0.452, 1.886), "wheel_0_r_mesh": (-1.063, 0.452, 1.886), "wheel_1_l_mesh": (1.063, 0.452, -1.886), "wheel_1_r_mesh": (-1.063, 0.452, -1.886)}


def wheel(n, c, rough=False):
    """Split-rim look steel wheel with round holes on a lugged tyre."""
    R, bead = 0.460, 0.268
    tread = part((36, 35, 34), [["tread", R]], s="flat2", density=1.0 if not rough else 0.4, dirt=1.4, **PLAIN)
    T.tyre(n, c, R, 0.142, bead, part((38, 37, 36), [["sidewall", R, bead]], s="flat2", density=1.5 if not rough else 0.5, dirt=1.0, **PLAIN), tread, steps=24 if not rough else 14)
    metal = part(WHEELC, s="metal", density=1.4, dirt=0.9, **PLAIN)
    dark = part((28, 28, 28), s="metal", density=0.6, dirt=0.6)
    if rough:
        disc(n, v3(c) + (0.112, 0, 0), (1, 0, 0), bead + 0.004, metal, 14)
        disc(n, v3(c) - (0.112, 0, 0), (-1, 0, 0), bead + 0.004, metal, 14)
        return
    lathe(n, c, (1, 0, 0), [(0.224, 0.018), (0.240, 0.100), (0.262, 0.122), (0.274, 0.118), (0.276, 0.100)], metal, 24)
    disc(n, v3(c) - (0.113, 0, 0), (-1, 0, 0), 0.272, part((36, 35, 34), [["brake_disc", 0.15]], s="metal", density=0.5, dirt=1.4), 14)
    x_of = linear([(0.0, 0.064), (0.074, 0.064), (0.094, 0.048), (0.150, 0.044), (0.186, 0.066), (0.224, 0.032)])
    holes = [[(0.166 * math.sin(a) + 0.021 * math.cos(q), 0.166 * math.cos(a) + 0.021 * math.sin(q)) for q in (2 * math.pi * k / 7 for k in range(7))] for a in (2 * math.pi * (k + 0.5) / 8 for k in range(8))]
    T.spoke_plate(n, v3(c), x_of, [0.094, 0.186], 0.224, holes, part(WHEELC, [["lc_wheel"]], s="metal", density=1.5, dirt=0.9, **PLAIN), dark, 20)
    disc(n, v3(c) + (0.022, 0, 0), (1, 0, 0), 0.227, dark, 16)
    lathe(n, c, (1, 0, 0), [(0.0, 0.124), (0.034, 0.122), (0.044, 0.112), (0.050, 0.060)], part((84, 84, 83), s="metal", density=1.6, dirt=0.8), 10)


def wheels():
    asm("wheel")
    n = "wheel_0_l_mesh"
    wheel(n, v3(WHEEL_AT[n]) - (0.006, 0, 0))
    copies(n, WHEEL_AT, WHEEL_AT[n])
    asm("spare_wheel")
    # lying under the bed: built upright, then turned
    before = len(K.NODES.get("spare_wheel", []))
    wheel("spare_wheel", (0, 0, 0), rough=True)
    r = np.array([(0, 1, 0), (-1, 0, 0), (0, 0, 1)], float)
    for p in K.NODES["spare_wheel"][before:]:
        p["p"] = [r @ q + (0, 0.600, -2.960) for q in p["p"]]
        p["n"] = [r @ q for q in p["n"]]


# ------------------------------------------------------------------ run

def build():
    nose("bodyModel")
    bonnet("bodyModel")
    cab("bodyModel")
    snorkel("bodyModel")
    doors()
    bed("bodyModel")
    benches("benchModel")
    underneath("bodyModel")
    wheels()


def main(work):
    os.makedirs(work, exist_ok=True)
    BODY["c"] = BEIGE
    T.reset()
    build()
    handles = {d: {"": [s * (width(*HANDLE) + 0.030), HANDLE[1], HANDLE[0]], "_in": [s * 1.085, PULL[1], PULL[0]]} for d, (s, _) in DOORS.items()}
    T.finish(work, [(1024, 0, T.SIZE - 1024, T.SIZE), (0, 800, 1024, T.SIZE - 800)],
             {"vehicle": VEHICLE, "cab_rows": [224, 1024], "body": BODY["c"], "camo": None, "mask": True, "axles": [1.886, -1.886],
              "drop": ["bodyModel", "benchModel", "spare_wheel", "glass_rear", "glass_windshield", "door_l", "door_r", *WHEEL_AT],
              "move": {"fuel_cap": [1.240, 1.255, -1.000]}, "doors": {k: v[1] for k, v in DOORS.items()}, "handles": handles})


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0])

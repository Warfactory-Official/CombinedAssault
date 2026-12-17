"""Bodywork of the two Hilux technicals after the 2012 double cab (the pickup with its bar, the BMP-1 turret truck).

    blender -b --factory-startup --python "$PWD/tools/internal/exterior_hilux.py" -- <work dir> [toyota_technical | toyota_technical_bmp1]
    python tools/internal/truck_paint.py <work dir> --cab <model with the interior, from interior_hilux_paint.py> [--out dir]

Outlines were read off Toyota's press pictures over a grid laid on the wheels; the model is 1.45 times life size along and 1.32
in height. Everything outside the cab's lining is new: panels, doors (door_fl .. door_rr, hinged), lamps, bed, chassis, wheels,
panes, and for the BMP truck the turret, its gun and its stand. Wheel, seat and mount positions are the old model's.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402
from interior_hilux import DOORS, side_x as lining_x, slant  # noqa: E402
from truck_kit import (K, arc, asm, band, box, copies, crossings, crown, cyl, disc, drum, grown, half_grown, lathe, linear, loft, norm, paint,  # noqa: E402
                       paired, pipe, ramp, rim, rot, rounded, section, skin, smooth, split, v3)

VEHICLE = "toyota_technical"
PLAIN = dict(noedge=True)

BLUE = (38, 62, 104)
TAN = (138, 116, 88)
BLACK = (34, 34, 35)
GLOSS = (20, 20, 22)
CHROME = (188, 191, 195)
STEEL = (112, 113, 113)
ALLOY = (166, 168, 171)
CHASSIS = (46, 45, 43)
LINER = (52, 52, 52)
TRIM = (180, 182, 182)

BODY = {"c": BLUE}         # the truck's colour, set by main()


def body(d=(), density=1.0, **kw):
    """Painted steel: takes the camouflage, the dust and the wear."""
    return paint(BODY["c"], "flat2", list(d), density=density, body=True, **{**PLAIN, "dirt": 1.0, **kw})


def part(c, d=(), s="vinyl", density=1.0, dirt=0.8, **kw):
    return paint(c, s, list(d), density=density, dirt=dirt, **kw)


BLACKP, GLOSSP, CHROMEP, STEELP = part(BLACK, s="rubber"), part(GLOSS, dirt=0.4), part(CHROME, s="metal", dirt=0.4, chrome=True), part(STEEL, s="metal")
CHASSISP, RUBBERP, LINERP = part(CHASSIS, s="metal", dirt=1.3, density=0.5), part((30, 30, 30), s="rubber"), part(LINER, s="rubber", density=0.6, dirt=1.1)

# ------------------------------------------------------------------ the body's surface

BELT, CREASE = 1.735, 0.905
# half width by height: bulge of the doors with a crease low down, the belt, the leaning glasshouse
_low = smooth([(0.50, 1.135), (0.60, 1.165), (0.70, 1.204), (0.82, 1.236), (0.905, 1.247)])
_mid = smooth([(0.905, 1.247), (0.955, 1.233), (1.10, 1.240), (1.32, 1.247), (1.52, 1.238), (1.63, 1.217), (1.70, 1.191), (1.735, 1.172)])
_top = smooth([(1.735, 1.168), (1.88, 1.112), (2.02, 1.052), (2.18, 0.984), (2.30, 0.930), (2.35, 0.902), (2.42, 0.850)])
OUT = (1, 0, 0)


def half(y):
    return _low(y) if y < CREASE else (_mid(y) if y < BELT else _top(y))


def side(z, y):
    return half(y), y, z


# nose: in plan every height is a rounded box, the same one scaled, so that fender, lamp, bumper and grille are one surface
ZB, WREF, ZREF, PM, PN = 2.00, 1.247, 3.475, 3.2, 3.0
nose_z = smooth([(0.50, 3.22), (0.56, 3.33), (0.63, 3.42), (0.74, 3.465), (0.88, 3.475), (1.02, 3.462), (1.12, 3.438), (1.20, 3.405), (1.32, 3.345), (1.42, 3.285), (1.50, 3.225), (1.60, 3.13)])
_phi = np.linspace(0, math.pi / 2, 2400)
_cx, _cz = np.sin(_phi) ** (2 / PM), np.cos(_phi) ** (2 / PN)
_cs = np.concatenate([[0], np.cumsum(np.hypot(np.diff(_cx * WREF), np.diff(_cz * (ZREF - ZB))))])
S_SIDE = float(_cs[-1])    # where the nose runs out into the straight side


def front(s, y):
    """Surface of the front end: s metres along it from the middle of the nose, back along the side."""
    s = abs(s)
    if s >= S_SIDE:
        return half(y), y, ZB - (s - S_SIDE)
    return half(y) * float(np.interp(s, _cs, _cx)), y, ZB + (nose_z(y) - ZB) * float(np.interp(s, _cs, _cz))


def s_z(z):
    """s of a point of the side at station z."""
    return S_SIDE + ZB - z if z <= ZB else float(np.interp(-(z - ZB) / (ZREF - ZB), -_cz, _cs))


def s_at(z, y):
    """s of a point at station z and height y: the nose draws back low down."""
    return S_SIDE + ZB - z if z <= ZB else float(np.interp(-(z - ZB) / (nose_z(y) - ZB), -_cz, _cs))


def s_x(x):
    return float(np.interp(x / WREF, _cx, _cs))


def nose_out(p):
    return v3((max(p[0], 0) ** 3 + 0.02, 0.05, max(0.0, p[2] - 1.9) ** 2 * 0.9))


def off(s, y, d):
    """Point d metres proud of the front end."""
    p = v3(front(s, y))
    return p + norm(nose_out(p)) * d


ARCH_F, ARCH_R = (2.238, 0.585), (-2.238, 0.610)               # centres of the wheel arches
RF, RR = (0.655, 0.782), (0.662, 0.812)                        # their lip and the flare's outer edge
TOP_F = 1.142                                                  # bottom of the grille


def arch(c, r, y0, n=13):
    """The arch as seen from the side, from its front foot over the top to its rear foot."""
    a = math.degrees(math.asin(max(-1, min(1, (y0 - c[1]) / r))))
    return [(z, y) for z, y in arc(c[0], c[1], r, a, 180 - a, n)]


def flare(n, c, r0, r1, foot, lip):
    """Wheel arch extension: swells from the body to a turned-in lip."""
    h = lambda r: lip * math.sqrt(max(0.0, 1 - max(0.0, (r - r0) / (r1 - r0)) ** 2.2))
    a0 = math.asin((foot - c[1]) / r0)
    a1 = math.pi - a0
    rm = (r0 + r1) / 2
    skin_x = lambda z, y: front(s_at(z, y), y)[0] if c[0] > 0 else bed(BED0 - z, y)[0]

    def F(u, r):
        t = u / rm
        z, y = c[0] + r * math.cos(t), c[1] + r * math.sin(t)
        return skin_x(z, y) + h(r), y, z
    us = [a0 * rm + (a1 - a0) * rm * k / 12 for k in range(13)]
    rs = [r0, r0 + (r1 - r0) * 0.35, r0 + (r1 - r0) * 0.75, r1]
    skin(n, F, [(us[0], r0), (us[-1], r0), (us[-1], r1), (us[0], r1)], body([["flare"]]), OUT, us=us, vs=rs, mirror=n)
    rim(n, F, [(u, r0) for u in us], 0.085, part(BLACK, s="rubber", density=0.7), OUT, mirror=n, closed=False, facing=-1)
    for u in (us[0], us[-1]):
        A = [v3(F(u, r)) for r in rs]
        band(n, A, [(skin_x(p[2], p[1]) - 0.004, p[1], p[2]) for p in A], body(density=0.6), mirror=n, out=(0, -1, 0))


def liner(n, c, r, foot, x0, x1):
    """Black tub of a wheel arch."""
    pts = arch(c, r, foot, 10)
    P = part((26, 26, 26), s="rubber", density=0.35)
    band(n, [(x0, y, z) for z, y in pts], [(x1, y, z) for z, y in pts], P, mirror=n, out=lambda p: (0, c[1] - p[1], c[0] - p[2]))
    skin(n, lambda z, y: (x1, y, z), pts, P, OUT, mirror=n)


def pane(node, F, outline, out, us=(), vs=(), mirror=None):
    """Glass, on a node of its own."""
    skin(node, F, outline, paint((111, 149, 149), "flat", density=0.1), out, us=us, vs=vs, mirror=mirror)


# ------------------------------------------------------------------ front end

TIP_Z, JOINT_Z = 2.600, 2.930              # rear tip of the lamp; where lamp, bonnet and fender meet
bonnet_mid = smooth([(1.55, 1.748), (1.80, 1.738), (2.20, 1.704), (2.60, 1.646), (2.90, 1.580), (3.10, 1.523), (3.26, 1.462)])
bonnet_edge = smooth([(1.50, 1.724), (1.70, 1.704), (2.00, 1.670), (2.40, 1.614), (2.70, 1.546), (2.93, 1.470), (3.26, 1.425)])
bonnet_x = smooth([(1.45, 1.066), (1.80, 1.062), (2.20, 1.046), (2.60, 1.016), (2.93, 0.985), (3.30, 0.975)])


def bonnet(x, z):
    t = min(1.0, abs(x) / bonnet_x(z))
    a, b = bonnet_mid(z), bonnet_edge(z)
    # raised middle, as pressed into the real one
    k = 0.10 * (3.2 - z) / 1.6
    ridge = 0.016 * (1 - ramp(abs(x), 0.50 + k, 0.62 + k)) * ramp(z, 1.60, 1.95) * (1 - ramp(z, 3.02, 3.22))
    return x, a - (a - b) * t ** 2.6 + ridge, z


def lamp_lines():
    """The headlamp in (s, y): its inner and top edge up to the joint, on to its tip, and its lower edge back."""
    sj = next(float(q) for q in np.linspace(0.6, 1.8, 900) if front(q, 1.456)[2] <= JOINT_Z)
    st = s_z(TIP_Z)
    top = [(s_x(0.640), 1.232), (s_x(0.615), 1.330), (s_x(0.622), 1.428), (s_x(0.80), 1.450), (sj, 1.456)]
    back = [(sj + (st - sj) * 0.5, 1.462), (st, 1.446)]
    low = [(st - 0.02, 1.405), (sj + (st - sj) * 0.35, 1.300), (sj - 0.02, 1.225), (s_x(0.80), 1.208)]
    return top, back, low, sj


US = [0.0, 0.15, 0.30, 0.45, 0.60, 0.72, 0.84, 0.96, 1.08, 1.20, 1.32, 1.45, 1.60, 1.80, 2.05, 2.35]


def nose(n):
    """Bumper, fenders, lamps and grille: one surface cut up."""
    top, back, low, sj = lamp_lines()
    lamp = top + back + low
    s_door = s_z(1.497)
    shoulder = lambda z: min(bonnet_edge(z) - 0.085, 1.612) if z < TIP_Z - 1e-6 else 1.446
    asm("front_end")
    wheel = [(s_at(z, y), y) for z, y in arch(ARCH_F, RF[0] + 0.030, 0.640)]
    mouth = rounded([(0.0, 0.745), (0.545, 0.752), (0.600, 0.800), (0.520, 0.915), (0.0, 0.925)], [0, 0.03, 0.03, 0.05, 0])
    vs = [0.60, 0.66, 0.74, 0.82, 0.905, 0.955, 1.02, 1.10, 1.20, 1.32, 1.45, 1.55]
    mouth = T.split(mouth, US, vs, closed=False)
    fog = rounded([(0.735, 0.765), (0.985, 0.775), (0.965, 0.892), (0.760, 0.880)], 0.028)
    edge = [(s_z(z), shoulder(z)) for z in (1.497, 1.70, 2.00, 2.30, TIP_Z)]
    # from the middle along the bottom, over the wheel, up the door's shut line, forward along the shoulder, under the lamp
    outline = [(0.0, TOP_F), (0.0, 0.925)] + mouth[::-1][1:-1] + [(0.0, 0.745), (0.0, 0.565), (0.45, 0.565), (0.85, 0.580), (s_at(2.945, 0.625), 0.625)] + wheel[1:-1] \
        + [(s_z(1.553), 0.640), (s_door, 0.690)] + edge + low + [(s_x(0.600), 1.180)]
    seam = [(wheel[3][0] - 0.02, 1.05), (s_z(2.80), 1.16), (low[1][0], low[1][1])]
    marks = {"seam": seam, "door": s_door, "lamp": lamp, "arch": wheel, "repeater": s_z(1.80)}
    lines = [[(s0, y), (min(q for q in crossings(outline, y) if q > 1.0) - 0.002, y)] for s0, y in ((0.64, CREASE), (0.002, 0.955))]
    skin(n, front, outline, body([["hilux_front", marks]], density=1.15), nose_out, holes=[fog], lines=lines, us=US, vs=vs, mirror=n)

    in_mouth = lambda p: v3((0.22, 0.84, 3.40)) - p
    band(n, [off(*p, 0.0) for p in mouth], [off(*p, -0.110) for p in mouth], GLOSSP, mirror=n, out=in_mouth)
    skin(n, lambda q, y: off(q, y, -0.105), half_grown(mouth, 0.010), part((18, 18, 19), [["mesh_grille", 0.030]], density=1.2), nose_out, us=US[:5], mirror=n)
    for y in (0.800, 0.862):
        rings = [[off(q, y - 0.013, -0.030), off(q, y - 0.013, -0.004), off(q, y + 0.013, -0.008), off(q, y + 0.013, -0.034)] for q in (0.0, 0.18, 0.36, 0.50, max(crossings(mouth, y)) + 0.003)]
        loft(n, rings, BLACKP, caps=(False, False), mirror=n, smoothed=0.8)
    rim(n, front, fog, lambda q, y: off(q, y, -0.058), GLOSSP, nose_out, mirror=n, facing=-1, us=US, vs=vs)
    skin(n, lambda q, y: off(q, y, -0.056), grown(fog, 0.004), part((24, 24, 25), [["louvre", 4]], density=0.9), nose_out, mirror=n)
    c = off(0.862, 0.834, -0.056)
    a = norm(nose_out(c))
    drum(n, c, c + a * 0.045, 0.052, CHROMEP, part((210, 214, 216), [["roundlens", 0.050]], s="glass", density=2.4, dirt=0.3), mirror=True)
    box(n, off(0.0, 1.010, 0.010), (0.460, 0.115, 0.014), part((222, 222, 214), [["plate", "front"]], s="flat2", density=2.0, unique=True, dirt=0.7), r=rot(0, 4, 0))

    asm("headlamps")
    lens = lambda q, y: off(q, y, 0.004)
    skin(n, lens, lamp, part((178, 184, 188), [["hilux_lamp", {"outline": lamp, "joint": sj}]], s="flat2", density=2.6, dirt=0.35, unique=True, **PLAIN), nose_out, us=US, vs=[1.26, 1.33, 1.40], mirror=n)
    rim(n, lens, lamp, 0.020, GLOSSP, nose_out, mirror=n, us=US)

    asm("fender_tops")
    zz = [1.497, 1.70, 2.00, 2.30, TIP_Z, 2.72, 2.84, JOINT_Z - 0.002]
    A = []
    for z in zz:
        t = (z - TIP_Z) / (JOINT_Z - TIP_Z)
        A.append(v3(front(s_z(z), shoulder(z))) if t <= 0 else v3(front(back[1][0] + (sj - back[1][0]) * t, float(np.interp(t, [0, 0.5, 1], [1.446, 1.462, 1.456])))))
    B = [v3(bonnet(bonnet_x(z) + 0.006, z)) for z in zz]
    crown(n, A, B, body([["captop"]]), up=0.62, mirror=n)
    band(n, B, [p - (0.030, 0.014, 0) for p in B], GLOSSP, mirror=n, out=(-0.2, 1, 0))

    asm("grille")
    # the panel grille and lamps are let into
    hole = [(0.0, 1.196), (0.440, 1.204), (0.520, 1.250), (0.546, 1.335), (0.540, 1.395), (0.0, 1.412)]
    frame = [(0.0, 1.130), (s_x(0.60), 1.165), (s_x(0.81), 1.195), (s_x(0.80), 1.225), (s_x(0.655), 1.245), (s_x(0.632), 1.330), (s_x(0.640), 1.420), (s_x(0.81), 1.440), (s_x(0.81), 1.458), (0.0, 1.466)]
    skin(n, lambda q, y: off(q, y, -0.008), frame + hole[::-1], body(density=0.8), nose_out, us=US[:6], mirror=n)
    grille(n)


def grille(n):
    """Chromed surround, four bars, the badge."""
    ring = rounded([(0.0, 1.150), (0.470, 1.166), (0.560, 1.222), (0.592, 1.330), (0.590, 1.430), (0.0, 1.452)], [0, 0.04, 0.06, 0.05, 0.035, 0])
    inner = half_grown(ring, -0.040)
    A, B = paired(ring, inner, US[1:4])
    spec = part(CHROME, s="metal", chrome=True, density=1.2, dirt=0.35, **PLAIN) if VEHICLE == "toyota_technical" else part((54, 54, 55), s="rubber", density=1.2, dirt=0.6, **PLAIN)
    mid = v3((0.20, 1.30, 3.34))
    band(n, [off(*p, 0.016) for p in A], [off(*p, 0.022) for p in B], spec, mirror=n, out=nose_out)
    band(n, [off(*p, -0.030) for p in A], [off(*p, 0.016) for p in A], spec, mirror=n, out=lambda p: p - mid)
    band(n, [off(*p, 0.022) for p in B], [off(*p, -0.055) for p in B], GLOSSP, mirror=n, out=lambda p: mid - p)
    skin(n, lambda q, y: off(q, y, -0.052), half_grown(inner, 0.006), part((17, 17, 18), [["mesh_grille", 0.026]], density=1.3), nose_out, us=US[:4], mirror=n)
    for y in (1.212, 1.266, 1.320, 1.374):
        end = max(crossings(inner, y))
        rings = [[off(q, y - 0.018, 0.004), off(q, y - 0.012, 0.016), off(q, y + 0.018, 0.002), off(q, y + 0.004, -0.018)] for q in (0.0, 0.14, 0.28, 0.42, end + 0.004)]
        loft(n, rings, spec, caps=(False, False), mirror=n, smoothed=0.9)
    c = off(0.0, 1.312, 0.020)
    a = norm((0, 0.30, 1))
    drum(n, c - a * 0.030, c + a * 0.006, 0.074, part(CHROME, s="metal", dirt=0.3, chrome=True), part(CHROME, [["toyota_badge", 0.074]], s="metal", density=4.0, unique=True, dirt=0.2), steps=20)


def hood(n):
    asm("bonnet")
    _, _, _, sj = lamp_lines()
    edge = linear([(0.0, 1.460), (0.30, 1.458), (s_x(0.62), 1.452), (s_x(0.80), 1.450), (sj, 1.456)])
    at = [sj * k / 13 for k in range(13, -1, -1)]
    lip = [(front(q, edge(q))[0], front(q, edge(q))[2] - 0.010) for q in at]
    outline = [(0.0, 1.700), (0.45, 1.690), (0.80, 1.668)] + [(bonnet_x(z), z) for z in (1.655, 1.90, 2.20, 2.50, 2.72, JOINT_Z)] + lip[1:]
    skin(n, bonnet, outline, body([["hilux_bonnet"]]), (0, 1, 0), us=[0.0, 0.22, 0.42, 0.56, 0.68, 0.84], vs=[1.80, 2.02, 2.25, 2.46, 2.70, 2.92, 3.08, 3.20], mirror=n)
    E = [v3(bonnet(bonnet_x(z), z)) for z in (1.655, 1.80, 1.90, 2.02, 2.20, 2.25, 2.46, 2.50, 2.70, 2.72, 2.92, JOINT_Z)]
    band(n, E, [p - (0, 0.024, 0) for p in E], body(density=0.6), mirror=n, out=(1, 0, 0))
    A = [v3(bonnet(*p)) for p in lip]
    band(n, A, [off(q, edge(q) - 0.003, -0.003) for q in at], body(density=0.8), mirror=n, out=(0, -0.2, 1))
    asm("bonnet_scoop")
    h = lambda x, z: 0.070 * ramp(z, 2.00, 2.42) * (1 - ramp(abs(x), 0.27, 0.36))
    F = lambda x, z: (x, bonnet(x, z)[1] + h(x, z) + 0.001, z)
    skin(n, F, [(0.0, 2.0), (0.36, 2.0), (0.36, 2.455), (0.0, 2.470)], body([["scoop"]]), (0, 1, 0), us=[0.0, 0.15, 0.27, 0.315], vs=[2.10, 2.22, 2.33, 2.42], mirror=n)
    xs = [0.0, 0.15, 0.27, 0.315, 0.352]
    zf = lambda x: 2.470 - 0.015 * x / 0.36
    lipped = [v3(F(x, zf(x))) - (0, 0.013, 0.004) for x in xs]
    band(n, [F(x, zf(x)) for x in xs], lipped, body(density=0.8), mirror=n, out=(0, 0, 1))
    band(n, lipped, [(x, bonnet(x, zf(x))[1] + 0.002, zf(x) - 0.030) for x in xs], part((16, 16, 17), [["mesh_grille", 0.03]]), mirror=n, out=(0, 0, 1))
    asm("cowl_outside")
    A = [bonnet(x, z) for x, z in ((0.0, 1.720), (0.45, 1.710), (0.80, 1.690), (1.074, 1.672))]
    B = [v3(screen(u, 0.022)) - (0, 0.002, 0) for u in (0.0, 0.43, 0.76, 1.0)]
    band(n, [v3(p) - (0, 0.012, 0) for p in A], B, part((32, 32, 33), [["cowl_vents"]], s="rubber", density=1.1), mirror=n, out=(0, 1, 0.2))
    for u0, u1, v in ((0.06, 0.80, 0.085), (-0.74, -0.04, 0.075)):
        wiper(n, screen, u0, u1, v)


def wiper(n, glass, u0, u1, v):
    """Arm and blade lying on the screen's foot."""
    a = norm((0, 0.82, 0.57))
    at = lambda u, w, d: v3(glass(u, w)) + a * d
    pipe(n, [at(u0, 0.0, -0.006), at(u0 + (u1 - u0) * 0.10, v * 0.5, 0.022), at(u0 + (u1 - u0) * 0.50, v, 0.022)], 0.0075, BLACKP, sides=4)
    p, q = at(u0 + 0.06, v * 0.95, 0.012), at(u1, v * 1.06, 0.012)
    d = norm(q - p)
    box(n, (p + q) / 2, (float(np.linalg.norm(q - p)), 0.014, 0.010), BLACKP, r=np.column_stack([d, norm(np.cross(a, d)), norm(np.cross(d, norm(np.cross(a, d))))]))


# ------------------------------------------------------------------ glasshouse

def screen(u, v):
    """Windscreen: u -1..1 across, v 0..1 up."""
    z = (1.640 + 0.040 * (1 - u * u)) * (1 - v) + (0.772 + 0.034 * (1 - u * u)) * v
    return u * (1.052 - 0.166 * v), 1.750 + 0.597 * v + 0.022 * math.sin(math.pi * v), z + 0.016 * math.sin(math.pi * v)


def border(n, glass, loop, shrink, lift):
    """Black edge of a windscreen as seen from the seats. shrink: across; foot and height of what stays clear."""
    k, v0, dv = shrink
    band(n, [v3(glass(u * 1.004, v * 1.02 - 0.01)) - lift * 2 for u, v in loop], [v3(glass(u * k, v0 + v * dv)) - lift * 2 for u, v in loop],
         part((20, 20, 21), s="rubber", density=0.4, dirt=0.0), closed=True, out=-lift)


# front edge of the front door above the belt
door_lead = linear([(1.700, 1.494), (1.760, 1.450), (1.900, 1.292), (2.050, 1.108), (2.200, 0.838), (2.300, 0.600), (2.350, 0.452)])
roof_mid = smooth([(-1.47, 2.335), (-1.42, 2.392), (-1.25, 2.425), (-0.80, 2.452), (-0.30, 2.458), (0.20, 2.438), (0.55, 2.398), (0.806, 2.350)])


def roof(x, z):
    t = min(1.0, abs(x) / 0.800)
    ribs = 0.007 * sum(math.exp(-((abs(x) - c) / 0.030) ** 2) for c in (0.18, 0.46)) * ramp(z, -1.30, -1.15) * (1 - ramp(z, 0.35, 0.55))
    return x, roof_mid(z) - 0.034 * t ** 2.4 - ribs, z


def cab(n):
    asm("roof")
    lead = [(x, 0.772 + 0.034 * (1 - (x / 0.886) ** 2)) for x in (0.0, 0.30, 0.55, 0.800)]
    skin(n, roof, lead + [(0.800, -1.470), (0.55, -1.470), (0.0, -1.470)], body([["hilux_roof"]], density=0.85), (0, 1, 0),
         us=[0.0, 0.18, 0.32, 0.46, 0.62], vs=[0.55, 0.30, -0.05, -0.45, -0.85, -1.20, -1.36, -1.43], mirror=n)
    A = []
    zs = [0.772, 0.600, 0.452, 0.20, -0.20, -0.70, -1.10, -1.30, -1.40, -1.470]
    for z in zs:
        if z > 0.46:
            t = (z - 0.452) / (0.772 - 0.452)
            A.append(v3((half(2.352), 2.352, 0.452)) * (1 - t) + v3(screen(1.0, 1.0)) * t)
        else:
            turn = 0.0 if z > -1.36 else 0.090 * (1 - math.sqrt(max(0.0, 1 - ((-1.36 - z) / 0.112) ** 2)))
            A.append(v3((half(2.352) - turn, 2.352 - (0 if z > -1.40 else 0.012), z)))
    crown(n, A, [v3(roof(0.800, z)) for z in zs], body([["captop"]]), up=0.55, mirror=n)

    asm("pillars")
    ys = [1.752, 1.83, 1.90, 1.98, 2.05, 2.13, 2.20, 2.25, 2.30, 2.350]
    W = [v3(screen(0.982, next((q for q in np.linspace(0, 1, 800) if screen(1.0, q)[1] >= y - 0.0005), 1.0))) for y in ys]
    D = [v3((half(y), y, door_lead(y) + 0.006)) for y in ys]
    swell = norm((1.0, 0.35, 0.55)) * 0.022
    foot = [v3((1.046, 1.693, 1.682)), v3((1.128, 1.684, 1.612)), v3((half(1.640), 1.640, 1.500))]
    loft(n, [foot] + [[a, (a + b) / 2 + swell * min(1, float(np.linalg.norm(a - b)) / 0.12), b] for a, b in zip(W, D)], body(), closed=False, mirror=n, smoothed=0.3, out=(1, 0.4, 0.6))

    # inside, from the cab's pillar trim to the glass
    ys = [1.706, 1.85, 2.021, 2.15, 2.298, 2.340]
    x_of, z_of = linear([(1.704, 1.022), (2.021, lining_x(2.021)), (2.298, lining_x(2.298))]), linear([(1.704, 1.680), (2.021, 1.222), (2.298, 0.786)])
    at = lambda y: min(1.0, max(0.0, next((q for q in np.linspace(0, 1, 800) if screen(1.0, q)[1] >= y), 1.0)))
    band(n, [(x_of(y), y, z_of(y)) for y in ys], [v3(screen(1.0, at(y))) for y in ys], part((66, 67, 69), density=0.4, dirt=0.0), mirror=n, out=(-1, 0, -0.5))
    asm("screen_frame")
    loop = [(1.0, t) for t in (0, 0.25, 0.5, 0.75, 1.0)] + [(u, 1.0) for u in (0.6, 0.2, -0.2, -0.6)] + [(-1.0, t) for t in (1.0, 0.75, 0.5, 0.25, 0)] + [(u, 0.0) for u in (-0.6, -0.2, 0.2, 0.6)]
    lift = norm((0, 0.82, 0.57)) * 0.004
    band(n, [v3(screen(*p)) + lift for p in loop], [v3(screen(u * 0.976, 0.026 + v * 0.944)) + lift for u, v in loop], part((22, 22, 23), s="rubber", density=0.7, dirt=0.3), closed=True, out=(0, 0.8, 0.6))
    border(n, screen, loop, (0.980, 0.014, 0.966), lift)
    q = (0.0, 0.30, 0.55, 0.800)
    band(n, [roof(x, 0.772 + 0.034 * (1 - (x / 0.886) ** 2)) for x in q], [v3(screen(x / 0.888, 0.985)) + lift * 0.4 for x in q], body(density=0.8), mirror=n, out=(0, 0.5, 1))
    pane("glass_windshield", screen, [(-0.99, 0.01), (0.99, 0.01), (0.99, 0.99), (-0.99, 0.99)], (0, 0.8, 0.6), [-0.66, -0.33, 0.0, 0.33, 0.66], [0.25, 0.5, 0.75])

    asm("cab_side")
    outline = [(-1.400, 0.560), (-1.400, 2.352), (-0.950, 2.352)] + [(z - 0.007, y + 0.003) for z, y in rear_door()[3:10]] + [(-1.185, 0.725), (-1.050, 0.698), (-1.050, 0.560)]
    skin(n, side, outline, body([["cab_side"]]), OUT, vs=[0.62, 0.70, 0.82, CREASE, 0.955, 1.10, 1.32, 1.52, 1.63, BELT, 1.88, 2.02, 2.18, 2.30], mirror=n)
    ys = [0.560, 0.62, 0.70, 0.82, CREASE, 0.955, 1.10, 1.32, 1.52, 1.63, BELT, 1.88, 2.02, 2.18, 2.30, 2.340]
    corner = [[v3((half(y) - 0.070 * (1 - math.cos(t)), y, -1.400 - 0.070 * math.sin(t))) for t in (0, math.pi / 6, math.pi / 3, math.pi / 2)] for y in ys]
    loft(n, corner, body(), closed=False, mirror=n, smoothed=0.3, out=lambda p: (p[0] - 0.9, 0, p[2] + 1.33))
    hole = rounded([(0.0, 1.800), (0.790, 1.800), (0.700, 2.262), (0.0, 2.280)], [0, 0.06, 0.07, 0])
    wall = [(0.0, 1.800), (0.0, 0.560)] + [(half(y) - 0.070, y) for y in ys] + [(0.0, 2.340), (0.0, 2.280)] + hole[::-1][1:-1]
    skin(n, lambda x, y: (x, y, -1.470), wall, body([["cab_back"]], density=0.7), (0, 0, -1), mirror=n)
    skin(n, lambda x, y: (x, y, -1.452), wall, part(TRIM, density=0.4, dirt=0.0, **PLAIN), (0, 0, 1), mirror=n)
    band(n, [(x, y, -1.474) for x, y in hole], [(x, y, -1.446) for x, y in hole], RUBBERP, mirror=n, out=lambda p: v3((0.2, 2.03, -1.45)) - p)
    band(n, [(x, y, -1.474) for x, y in half_grown(hole, 0.026)], [(x, y, -1.476) for x, y in hole], RUBBERP, mirror=n, out=(0, 0, -1))
    pane("glass_rear", lambda x, y: (x, y, -1.460), half_grown(hole, 0.012), (0, 0, -1), mirror="glass_rear")

    asm("sills")
    prof = [(0.700, 0.000), (0.640, -0.012), (0.590, -0.040), (0.565, -0.110)]
    loft(n, [[v3((half(0.70) + d - 0.004, y, z)) for y, d in prof] for z in (-1.400, -0.60, 0.20, 0.90, 1.552)], body([["sill"]], density=0.8), closed=False, mirror=n, smoothed=0.3, out=(1, -0.2, 0))
    asm("apertures")
    jamb = body(density=0.45)
    # from the skin in to the cab's lining, all round but where the two doors meet
    toe = linear([(0.60, 1.106), (0.86, 1.324), (1.33, 1.346)])                       # the cab's toe board and bulkhead
    inner = lambda z, y: (lining_x(min(y, 2.296)) - 0.002, min(y, 2.296), min(z, toe(y)) if y < 1.72 else z)
    for outline in (front_door(), rear_door()[1:] + rear_door()[:1]):
        rim(n, side, grown(outline, 0.007), inner, jamb, OUT, mirror=n, closed=False, facing=-1, vs=VS)
    ys = [1.712, 1.80, 1.90, 2.05, 2.20, 2.29]
    band(n, [(lining_x(y) + 0.003, y, slant(y) + 0.056) for y in ys], [(lining_x(y) + 0.001, y, door_lead(y) + 0.008) for y in ys], jamb, mirror=n, out=OUT)
    # the pillar the doors close on, set back behind their edges, and the sill under them
    ys = [0.660, CREASE, 1.30, 1.70, BELT, 2.02, 2.30, 2.352]
    band(n, [(half(y) - 0.052, y, -0.118) for y in ys], [(half(y) - 0.052, y, 0.072) for y in ys], body(density=0.5), mirror=n, out=OUT)
    band(n, [(half(0.70) - 0.004, 0.6940, z) for z in (-0.13, 0.09)], [(1.060, 0.6940, z) for z in (-0.13, 0.09)], jamb, mirror=n, out=(0, 1, 0))
    asm("side_steps")
    prof = rounded([(-0.030, 0.455), (0.135, 0.455), (0.150, 0.500), (0.140, 0.522), (-0.030, 0.522)], [0, 0.012, 0.02, 0.012, 0], 1)
    loft(n, [[v3((1.176 + u, v, z)) for u, v in prof] for z in (-1.400, 1.400)], part((158, 160, 162), [["step_tread"]], s="metal", density=0.9), mirror=n, smoothed=0.8)
    for z in (-1.10, 0.0, 1.10):
        for s in (1, -1):
            box(n, (s * 1.080, 0.505, z), (0.300, 0.050, 0.060), CHASSISP)


# ------------------------------------------------------------------ doors

def front_door():
    """(z, y) round the front door."""
    return [(-0.024, 0.705), (1.330, 0.700), (1.430, 0.760), (1.488, 0.880), (1.494, 1.10), (1.494, 1.690)] \
        + [(door_lead(y), y) for y in (1.760, 1.900, 2.050, 2.200, 2.300)] + [(0.452, 2.346), (-0.024, 2.346)]


def rear_door():
    return [(-0.040, 0.705), (-0.040, 2.346), (-0.950, 2.346), (-1.172, 2.318), (-1.255, 2.250), (-1.300, 2.050), (-1.325, 1.700), (-1.335, 1.300), (-1.320, 1.000), (-1.270, 0.830), (-1.180, 0.732), (-1.050, 0.705)]


WINDOW = {"front": [(0.118, 1.752), (1.196, 1.752), (1.196, 1.790), (1.028, 2.032), (0.790, 2.172), (0.440, 2.288), (0.052, 2.292), (0.074, 2.020)],
          "rear": [(-0.184, 1.752), (-0.184, 2.292), (-0.950, 2.290), (-1.070, 2.262), (-1.112, 2.190), (-1.120, 2.030), (-1.122, 1.780), (-1.100, 1.752)]}
VS = [0.82, CREASE, 0.955, 1.10, 1.32, 1.52, 1.63, BELT, 1.88, 2.02, 2.18]


HANDLE = {"front": (0.175, 1.505), "rear": (-1.100, 1.530)}        # (z, y) of the outer handles
PULL = {"front": (0.874, 1.474), "rear": (-0.402, 1.474)}          # and of those on the door cards


def handles():
    """Where a door is taken hold of: nodes the game offers Open / Close at."""
    out = {}
    for name, (row, s, _) in DOORS.items():
        (z, y), (zi, yi) = HANDLE[row], PULL[row]
        out[name] = {"": [s * (half(y) + 0.035), y, z], "_in": [s * (lining_x(yi) - 0.040), yi, zi]}
    return out


def doors():
    for name, (row, s, _) in DOORS.items():
        if s < 0:
            continue
        other = name[:-1] + "r"
        asm("door_" + row)
        outline = front_door() if row == "front" else rear_door()
        hole = rounded(WINDOW[row], 0.030, 2)
        lines = []
        for y in (CREASE, 0.955, BELT):
            a = crossings(outline, y)
            lines.append([(a[0] + 0.001, y), (a[-1] - 0.001, y)])
        skin(name, side, outline, body([["hilux_door", {"row": row, "outline": outline, "window": hole}]], density=1.15), OUT, holes=[hole], lines=lines,
             us=[0.45, 0.95] if row == "front" else [-0.45, -0.90], vs=VS, mirror=other)
        inner = lambda z, y: (lining_x(y) + 0.007, y, z)
        rim(name, side, outline, inner, body(density=0.5), OUT, mirror=other, vs=VS)
        rim(name, side, hole, 0.030, RUBBERP, OUT, mirror=other, facing=-1)
        bends = [[(a[0] + 0.001, y), (a[-1] - 0.001, y)] for y in (0.990, 1.580, 1.704) for a in (crossings(outline, y),)]
        loop = split(hole, [], VS)
        wide = [min(zip(hole, grown(hole, 0.016)), key=lambda q: math.hypot(q[0][0] - p[0], q[0][1] - p[1])) for p in loop]
        wide = [(p[0] + b[0] - a[0], p[1] + b[1] - a[1]) for p, (a, b) in zip(loop, wide)]
        mid = v3((1.0, sum(p[1] for p in hole) / len(hole), sum(p[0] for p in hole) / len(hole)))
        band(name, [(half(y) - 0.028, y, z) for z, y in loop], [(lining_x(y) + 0.003, y, z) for z, y in wide], RUBBERP, mirror=other, closed=True, out=lambda p: mid - p)
        skin(name, inner, outline, body([["door_inside"]], density=0.45), (-1, 0, 0), holes=[grown(hole, 0.012)], lines=bends, vs=[0.990, 1.580, 1.704, 2.021], mirror=other)
        pane(name + "@glass", lambda z, y: (half(y) - 0.022, y, z), grown(hole, 0.010), OUT, vs=[1.88, 2.02, 2.18], mirror=other + "@glass")
        asm("door_fittings_" + row)
        z0, y0 = HANDLE[row]
        rings = [section((half(y0) + d, y0, z0 + q), (1, 0, 0), (0, 1, 0), 0.016, w, 0.006, 1) for q, d, w in ((-0.125, 0.004, 0.022), (-0.100, 0.026, 0.030), (0.0, 0.032, 0.032), (0.100, 0.026, 0.030), (0.125, 0.004, 0.022))]
        loft(name, rings, part(BLACK, s="metal", dirt=0.4) if VEHICLE.endswith("bmp1") else CHROMEP, mirror=other)
        a, b = (0.02, 1.290) if row == "front" else (-1.150, -0.060)
        band(name, [(half(1.728) + 0.006, 1.728, z) for z in (a, b)], [(half(1.748) + 0.004, 1.750, z) for z in (a, b)], RUBBERP, mirror=other, out=OUT)
        if row == "front":
            mirrors(name, other)
            for node, s in ((name, 1), (other, -1)):
                before = len(K.NODES[node])
                skin(node, lambda z, y: (s * (half(y) + 0.003), y, z), [(1.166, 1.483), (1.364, 1.483), (1.364, 1.537), (1.166, 1.537)], body([["word", "HILUX", 0.052]], density=2.4, unique=True), (s, 0, 0), uv=lambda z, y: (-s * z, y))
                T.decal(node, before)


def mirrors(n, other):
    asm("mirrors")
    before = len(K.NODES[n])
    c = v3((1.395, 1.835, 1.255))
    ax, ay, az = v3((1, 0, 0.12)), v3((0, 1, 0)), norm(v3((-0.12, 0, 1)))
    rings = [section(c + az * d, ax, ay, w, h, r, 2) for d, w, h, r in ((-0.030, 0.300, 0.205, 0.05), (0.018, 0.312, 0.218, 0.06), (0.062, 0.268, 0.186, 0.06), (0.092, 0.170, 0.120, 0.05))]
    glass = part((128, 146, 160), [["mirror_face"]], s="glass", density=1.6, dirt=0.3)
    shell = body() if VEHICLE.endswith("bmp1") else part(CHROME, s="metal", chrome=True, dirt=0.4, **PLAIN)
    loft(n, rings, shell, caps=(glass, shell))
    foot = [section((x, y, z), (0, 0, 1), (0, 1, 0), w, h, 0.02, 1) for x, y, z, w, h in ((1.145, 1.782, 1.235, 0.110, 0.062), (1.205, 1.776, 1.240, 0.088, 0.048), (1.275, 1.796, 1.250, 0.070, 0.052))]
    loft(n, foot, BLACKP)
    T.twin(n, before, other)


# ------------------------------------------------------------------ bed

BED0, BED1, CORNER = -1.498, -3.940, 0.150
_bed = smooth([(0.905, 1.247), (0.955, 1.235), (1.30, 1.246), (1.60, 1.241), (1.72, 1.229), (1.790, 1.214)])
S_CORNER = BED0 - (BED1 + CORNER)


def bed_half(y):
    return _low(y) if y < CREASE else _bed(y)


def bed(s, y):
    """Side of the bed, s metres back from its front edge, round the corner and on across the tail."""
    w = bed_half(y)
    if s <= S_CORNER:
        return w, y, BED0 - s
    a = (s - S_CORNER) / CORNER
    if a < math.pi / 2:
        return w - CORNER * (1 - math.cos(a)), y, BED0 - S_CORNER - CORNER * math.sin(a)
    return w - CORNER - (s - S_CORNER - CORNER * math.pi / 2), y, BED1


def bed_out(p):
    return v3((1, 0, 0)) if p[2] > BED1 + CORNER + 0.002 else v3((max(0.0, p[0] - 1.06), 0, -0.10))


def tub(n):
    asm("bed_side")
    sz = lambda z: BED0 - z
    end = S_CORNER + CORNER * math.pi / 2 + 0.115
    wheel = [(sz(z), y) for z, y in arch(ARCH_R, RR[0] + 0.030, 0.640)]
    lamp = [(S_CORNER - 0.085, 1.165), (end, 1.150), (end, 1.668), (S_CORNER - 0.010, 1.655), (S_CORNER - 0.055, 1.600), (S_CORNER - 0.075, 1.400)]
    outline = [(0.0, 1.790), (0.0, 0.640)] + wheel[1:-1] + [(sz(-2.925), 0.690), (sz(-3.30), 0.790), (S_CORNER, 0.810), (end, 0.830)] + lamp[1:2] + lamp[:1] + lamp[:2:-1] + lamp[2:3] + [(end, 1.790)]
    us = [0.35, 0.80, 1.30, 1.75, S_CORNER, S_CORNER + 0.06, S_CORNER + 0.12, S_CORNER + 0.18, S_CORNER + 0.236]
    skin(n, bed, outline, body([["bed_side", {"lamp": lamp, "arch": wheel}]], density=1.1), bed_out, us=us, vs=[0.70, 0.82, CREASE, 0.955, 1.10, 1.30, 1.45, 1.60, 1.72], mirror=n)
    before = len(K.NODES[n])
    flap = rounded([(0.130, 1.405), (0.318, 1.405), (0.318, 1.590), (0.130, 1.590)], 0.035)
    skin(n, lambda q, y: v3(bed(q, y)) + (0.003, 0, 0), flap, body([["flap"]], density=1.6), OUT)
    T.decal(n, before)
    asm("tail_lamps")
    skin(n, bed, lamp, part((150, 26, 24), [["hilux_tail", {"y0": 1.150, "y1": 1.668, "s0": S_CORNER - 0.085, "s1": end}]], s="flat2", density=2.2, dirt=0.35, unique=True, **PLAIN), bed_out, us=us, vs=[1.30, 1.45, 1.60], mirror=n)
    asm("bed_rail")
    rail = part((36, 36, 37), [["bed_rail"]], s="rubber", density=0.8)
    rings = []
    for q in (0.0, 0.8, 1.6, S_CORNER, S_CORNER + CORNER * 0.52, S_CORNER + CORNER * 1.05, S_CORNER + CORNER * 1.57, end):
        a = v3(bed(q, 1.790))
        t = min(math.pi / 2, max(0.0, (q - S_CORNER) / CORNER))
        o = v3((math.cos(t), 0, -math.sin(t)))
        w = 0.112 - 0.042 * math.sin(t)
        rings.append([a + o * d + (0, y, 0) for d, y in ((0.008, -0.022), (0.008, 0.012), (-0.014, 0.020), (-w, 0.020), (-w - 0.006, -0.030))])
    loft(n, rings, rail, closed=False, mirror=n, smoothed=0.75, out=lambda p: (0.2 * (p[0] - 1.16), 1, 0))
    # under the bed's lower edge, in to the frame
    low = [(0.640, BED0), (0.640, -1.575), None, (0.690, -2.925), (0.790, -3.30), (0.810, -3.79), (0.830, -3.93)]
    for run in (low[:2], low[3:]):
        band(n, [(bed(BED0 - z, y)[0], y, z) for y, z in run], [(1.05, y + 0.02, z) for y, z in run], CHASSISP, mirror=n, out=(0, -1, 0))
    asm("bed_inside")
    x_in, y0, y1, zf, zr = 1.100, 0.752, 1.775, BED0 - 0.032, BED1 + 0.062
    house = [(-2.945, y0), (-2.900, 1.050), (-2.800, 1.270), (-2.700, 1.338), (-1.780, 1.338), (-1.660, 1.270), (-1.570, 1.050), (-1.533, y0)]
    skin(n, lambda x, z: (x, y0, z), [(0, zf), (0.790, zf), (0.790, house[0][0]), (x_in, house[0][0]), (x_in, zr - 0.020), (0, zr - 0.020)], part(LINER, [["bed_floor"]], s="rubber", density=0.75, dirt=1.2, **PLAIN), (0, 1, 0), mirror=n)
    skin(n, lambda z, y: (x_in, y, z), [(zf, y1), (zf, y0)] + house[::-1] + [(zr - 0.020, y0), (zr - 0.020, y1)], part(LINER, [["bed_wall"]], s="rubber", density=0.6, dirt=1.1, **PLAIN), (-1, 0, 0), mirror=n)
    band(n, [(x_in, y, z) for z, y in house], [(0.790, y, z) for z, y in house], LINERP, mirror=n, out=lambda p: (0, p[1] - 0.9, (p[2] + 2.24) * 0.4))
    skin(n, lambda z, y: (0.790, y, z), house, LINERP, (-1, 0, 0), mirror=n)
    skin(n, lambda x, y: (x, y, zf), [(0, y0), (x_in, y0), (x_in, 1.788), (0, 1.788)], LINERP, (0, 0, -1), mirror=n)
    skin(n, lambda x, y: (x, y, BED0), [(0, 0.640), (1.16, 0.640), (1.205, 1.788), (0, 1.788)], body(density=0.35), (0, 0, 1), mirror=n)
    band(n, [(x, 1.788, BED0) for x in (0.0, 0.6, 1.21)], [(x, 1.788, zf) for x in (0.0, 0.6, 1.21)], rail, mirror=n, out=(0, 1, 0))

    asm("tailgate")
    x1 = bed_half(1.3) - CORNER - 0.118
    F = lambda x, y: (x, y, BED1 - 0.006 - 0.012 * ramp(y, 0.95, 1.05) * (1 - ramp(y, 1.64, 1.74)))
    gate = rounded([(-x1, 0.905), (x1, 0.905), (x1, 1.782), (-x1, 1.782)], [0.02, 0.02, 0.03, 0.03])
    grip = rounded([(-0.105, 1.452), (0.105, 1.452), (0.105, 1.540), (-0.105, 1.540)], 0.02)
    skin(n, F, gate, body([["hilux_gate"]], density=1.25, unique=True), (0, 0, -1), holes=[grip], vs=[0.95, 1.05, 1.64, 1.74], us=[-0.5, 0.0, 0.5], uv=lambda x, y: (-x, y))
    rim(n, F, gate, 0.060, body(density=0.6), (0, 0, -1))
    rim(n, F, grip, 0.040, GLOSSP, (0, 0, -1), facing=-1)
    skin(n, lambda x, y: (x, y, BED1 + 0.026), grip, GLOSSP, (0, 0, -1))
    box(n, (0, 1.500, BED1 + 0.006), (0.180, 0.034, 0.054), part(CHROME, s="metal", dirt=0.3, chrome=True))
    skin(n, lambda x, y: (x, y, BED1 + 0.050), [(-x_in, y0), (x_in, y0), (x_in, 1.780), (-x_in, 1.780)], part(LINER, [["gate_inside"]], s="rubber", density=0.6, dirt=1.1, **PLAIN), (0, 0, 1))
    asm("rear_bumper")
    path = [(1.200, -3.620), (1.190, -3.860), (1.120, -3.985), (0.95, -4.020), (0.50, -4.030)]
    outward = [(1, 0), (0.97, -0.24), (0.55, -0.83), (0.12, -0.99), (0, -1)]
    prof = [(-0.080, 0.895), (0.010, 0.895), (0.032, 0.872), (0.034, 0.765), (0.015, 0.735), (-0.090, 0.735)]
    tone = CHROME if VEHICLE == "toyota_technical" else BLACK
    loft(n, [[v3((x + ox * u, v, z + oz * u)) for u, v in prof] for (x, z), (ox, oz) in zip(path, outward)], part(tone, s="metal", density=0.9, dirt=0.8, chrome=tone == CHROME, **PLAIN), closed=False, mirror=n, smoothed=0.6,
         out=lambda p: (p[0] - 0.9, (p[1] - 0.82) * 3, -0.35))
    skin(n, lambda x, y: (x, y, -4.052), [(0, 0.735), (0.50, 0.735), (0.50, 0.895), (0, 0.895)], part((30, 30, 31), [["bumper_mid"]], s="rubber"), (0, 0, -1), mirror=n)
    band(n, [(0.50, 0.735, -4.052), (0.50, 0.895, -4.052)], [(0.50, 0.735, -3.98), (0.50, 0.895, -3.98)], GLOSSP, mirror=n, out=(1, 0, 0))
    band(n, [(x, 0.895, -4.052) for x in (0, 0.5)], [(x, 0.895, -3.930) for x in (0, 0.5)], part((30, 30, 31), [["ribs", 4]], s="rubber"), mirror=n, out=(0, 1, 0))
    box(n, (0, 0.818, -4.060), (0.420, 0.105, 0.014), part((222, 222, 214), [["plate", "rear"]], s="flat2", density=2.0, unique=True, dirt=0.8))
    band(n, [(x, 0.7385, -4.045) for x in (0, 0.5, 0.95)], [(x, 0.7385, -3.900) for x in (0, 0.5, 0.95)], CHASSISP, mirror=n, out=(0, -1, 0))


# ------------------------------------------------------------------ underneath

def underneath(n):
    asm("floor_pan")
    P = part((38, 37, 35), s="metal", density=0.22, dirt=1.4, **PLAIN)
    skin(n, lambda x, z: (x, 0.585, z), [(0, -1.46), (1.130, -1.46), (1.130, 1.50), (0.715, 1.50), (0.715, 2.95), (0, 2.95)], P, (0, -1, 0), mirror=n)
    skin(n, lambda x, z: (x, 0.742, z), [(0, -1.50), (0.790, -1.50), (0.790, -2.950), (1.12, -2.950), (1.12, -3.88), (0, -3.88)], P, (0, -1, 0), mirror=n)
    skin(n, lambda x, z: (x, 0.604, z), [(0, 2.90), (0.96, 2.90), (0.84, 3.08), (0.50, 3.22), (0, 3.27)], part((34, 34, 35), [["louvre", 5]], s="rubber", density=0.5), (0, -1, 0), mirror=n)
    asm("chassis")
    rail = [(0.470, 0.585, 3.05), (0.470, 0.520, 2.60), (0.500, 0.515, 1.40), (0.500, 0.500, -1.30), (0.480, 0.600, -1.85), (0.480, 0.655, -2.70), (0.480, 0.660, -3.82)]
    loft(n, [section(p, (1, 0, 0), (0, 1, 0), 0.075, 0.115, 0.012, 1) for p in rail], CHASSISP, mirror=n, smoothed=0.8)
    for z, y in ((1.55, 0.50), (0.10, 0.49), (-1.45, 0.53), (-3.00, 0.65), (-3.70, 0.65)):
        box(n, (0, y, z), (0.930, 0.070, 0.090), CHASSISP)
    asm("axles")
    pipe(n, [(-0.98, 0.555, -2.238), (0.98, 0.555, -2.238)], 0.052, CHASSISP, sides=7)
    lathe(n, (0.10, 0.555, -2.238), (0, 0, 1), [(0.030, 0.185), (0.110, 0.150), (0.165, 0.040), (0.165, -0.040), (0.120, -0.110), (0.020, -0.130)], CHASSISP, 10)
    for s in (1, -1):
        for k, (w, dy) in enumerate(((0.72, 0.0), (0.46, -0.022))):
            pts = [(s * 0.640, 0.640 + dy - 0.080 * (1 - (q / 0.72) ** 2), -2.238 + q) for q in np.linspace(-w, w, 4)]
            loft(n, [section(p, (1, 0, 0), (0, 1, 0), 0.075, 0.018, 0.0, 1) for p in pts], STEELP if k == 0 else CHASSISP, smoothed=0.8)
        pipe(n, [(s * 0.80, 0.49, -2.36), (s * 0.70, 0.715, -2.10)], 0.028, part((150, 40, 34), s="paint"), sides=5)
        pipe(n, [(s * 0.40, 0.545, 2.238), (s * 0.98, 0.555, 2.238)], 0.034, CHASSISP, sides=5)
        pipe(n, [(s * 0.45, 0.470, 2.02), (s * 0.97, 0.400, 2.22), (s * 0.45, 0.470, 2.46)], 0.030, CHASSISP, sides=5)
        pipe(n, [(s * 0.72, 0.450, 2.30), (s * 0.66, 0.900, 2.32)], 0.045, part((176, 150, 40), s="paint"), sides=6)
    lathe(n, (0.12, 0.540, 2.238), (0, 0, 1), [(0.030, 0.150), (0.110, 0.120), (0.140, 0.0), (0.110, -0.130), (0.050, -0.200)], CHASSISP, 10)
    asm("driveline")
    box(n, (0, 0.520, 1.10), (0.340, 0.170, 0.90), CHASSISP, ch=0.04)
    box(n, (0.0, 0.500, 0.30), (0.300, 0.150, 0.500), CHASSISP, ch=0.04)
    pipe(n, [(0.05, 0.500, 0.05), (0.10, 0.545, -2.06)], 0.036, STEELP, sides=8)
    pipe(n, [(0.12, 0.500, 0.45), (0.12, 0.530, 2.08)], 0.028, STEELP, sides=6)
    box(n, (0.790, 0.500, -0.75), (0.360, 0.170, 0.95), part((58, 56, 54), s="metal", density=0.5), ch=0.03)
    asm("exhaust")
    pipe(n, [(-0.30, 0.480, 1.30), (-0.34, 0.450, 0.40), (-0.34, 0.450, -0.35)], 0.032, STEELP, sides=7)
    loft(n, [section((-0.36, 0.445, z), (1, 0, 0), (0, 1, 0), w, h, 0.05, 2) for z, w, h in ((-0.34, 0.10, 0.08), (-0.40, 0.230, 0.140), (-1.10, 0.230, 0.140), (-1.16, 0.10, 0.08))], STEELP, smoothed=0.4)
    pipe(n, [(-0.36, 0.450, -1.15), (-0.40, 0.500, -1.60), (-0.40, 0.672, -2.08), (-0.40, 0.672, -2.40), (-0.80, 0.560, -2.90), (-1.02, 0.540, -3.20), (-1.14, 0.535, -3.30)], 0.030, STEELP, sides=7)
    asm("wheel_arches")
    liner(n, ARCH_F, RF[0] + 0.034, 0.600, 1.205, 0.715)
    liner(n, ARCH_R, RR[0] + 0.034, 0.640, 1.205, 0.800)
    asm("mudflaps")
    flap = part((28, 28, 28), [["mudflap"]], s="rubber", density=0.7)
    for z, a, b in ((1.555, 0.300, 0.720), (-2.945, 0.270, 0.760)):
        for s in (1, -1):
            box(n, (s * 1.130, (a + b) / 2, z), (0.260, b - a, 0.014), flap)


# ------------------------------------------------------------------ wheels

WHEEL_AT = {"wheel_0_l": (1.189, 0.555, 2.238), "wheel_0_r": (-1.189, 0.555, 2.238), "wheel_1_l": (1.189, 0.555, -2.238), "wheel_1_r": (-1.189, 0.555, -2.238)}


def wheels():
    """One wheel, the others its copies. It sits a little inboard of the hub's old place: under the flare."""
    asm("wheel")
    n, hub, R = "wheel_0_l", WHEEL_AT["wheel_0_l"], 0.555
    c = v3((hub[0] - 0.052, hub[1], hub[2]))
    T.tyre(n, c, R, 0.165, 0.365, part((37, 36, 35), [["sidewall", R, 0.365]], s="flat2", density=1.5, dirt=1.0, **PLAIN), part((34, 33, 32), [["tread", R]], s="flat2", density=1.2, dirt=1.4, **PLAIN), steps=24)
    alloy = VEHICLE == "toyota_technical"
    metal = part(ALLOY if alloy else (120, 120, 118), s="metal", density=1.4, dirt=0.8, **PLAIN)
    dark = part((30, 30, 30), s="metal", density=0.6, dirt=0.6)
    lathe(n, c, (1, 0, 0), [(0.318, 0.060), (0.344, 0.124), (0.372, 0.142), (0.377, 0.126)], metal, 24)
    lathe(n, c, (1, 0, 0), [(0.318, -0.130), (0.318, 0.062)], dark, 18)
    disc(n, c - (0.060, 0, 0), (1, 0, 0), 0.318, part((44, 43, 42), [["brake_disc", 0.22]], s="metal", density=0.8), 18)
    disc(n, c - (0.130, 0, 0), (-1, 0, 0), 0.372, part((36, 35, 34), [["brake_disc", 0.16]], s="metal", density=0.5, dirt=1.4), 14)
    if alloy:
        ray = lambda t: v3((0, math.cos(t), math.sin(t)))
        for k in range(6):
            a = 2 * math.pi * k / 6
            for d in (-0.200, 0.200):
                t = ray(a + d * 0.8 + math.pi / 2)
                run = [(c + ray(a + d * 0.55) * 0.085 + (0.090, 0, 0), 0.021), (c + ray(a + d * 0.80) * 0.205 + (0.104, 0, 0), 0.019), (c + ray(a + d) * 0.326 + (0.086, 0, 0), 0.024)]
                loft(n, [[p - t * w - (0.046, 0, 0), p - t * w * 0.8, p + t * w * 0.8, p + t * w - (0.046, 0, 0)] for p, w in run], metal, closed=False, smoothed=0.8, out=(1, 0, 0))
        lathe(n, c, (1, 0, 0), [(0.0, 0.114), (0.046, 0.111), (0.056, 0.097), (0.098, 0.092), (0.106, 0.060)], part(ALLOY, [["hubface"]], s="metal", density=1.8, dirt=0.6, **PLAIN), 14)
    else:
        x_of = linear([(0.0, 0.085), (0.095, 0.085), (0.135, 0.066), (0.215, 0.060), (0.300, 0.096), (0.330, 0.098)])
        shape = rounded([(-0.044, -0.026), (0.044, -0.026), (0.052, 0.030), (-0.052, 0.030)], 0.02, 2)
        holes = [[((0.232 + v) * math.sin(a) + u * math.cos(a), (0.232 + v) * math.cos(a) - u * math.sin(a)) for u, v in shape] for a in (2 * math.pi * (k + 0.5) / 6 for k in range(6))]
        T.spoke_plate(n, c, x_of, [0.095, 0.135, 0.290], 0.330, holes, part((120, 120, 118), [["steel_wheel"]], s="metal", density=1.5, dirt=0.9, **PLAIN), dark, 24)
        lathe(n, c, (1, 0, 0), [(0.0, 0.128), (0.044, 0.126), (0.052, 0.112), (0.056, 0.084)], part((70, 70, 70), s="metal", density=1.6, dirt=0.8), 12)
    copies(n, WHEEL_AT, hub)


# ------------------------------------------------------------------ the pickup's bar

def sport_bar(n):
    asm("sport_bar")
    P = part((38, 38, 39), s="metal", density=0.9, dirt=0.7)
    hoop = [(1.060, 1.800, -1.700), (1.040, 2.050, -1.680), (0.975, 2.380, -1.655), (0.900, 2.500, -1.645), (0.780, 2.550, -1.640), (0.0, 2.555, -1.640)]
    full = hoop + [(-x, y, z) for x, y, z in hoop[-2::-1]]
    pipe(n, full, 0.036, P, sides=8)
    pipe(n, [(x, y, z - 0.125) for x, y, z in full], 0.028, P, sides=6)
    for s in (1, -1):
        for x, y, z in ((1.052, 1.95, -1.690), (1.000, 2.26, -1.668), (0.45, 2.553, -1.640)):
            pipe(n, [(s * x, y, z), (s * x, y, z - 0.125)], 0.018, P, sides=5, caps=False)
        pipe(n, [(s * 0.965, 2.400, -1.780), (s * 1.030, 2.060, -2.250), (s * 1.060, 1.830, -2.580)], 0.030, P, sides=6)
        box(n, (s * 1.060, 1.818, -1.760), (0.120, 0.016, 0.280), P)
        box(n, (s * 1.060, 1.818, -2.590), (0.120, 0.016, 0.140), P)
        # work lamps on the bar
        c = v3((s * 0.48, 2.650, -1.620))
        box(n, c - (0, 0.076, 0), (0.030, 0.060, 0.030), P)
        drum(n, c - (0, 0, 0.040), c + (0, 0, 0.036), 0.062, P, part((214, 216, 208), [["roundlens", 0.058]], s="glass", density=2.2, dirt=0.4))
        disc(n, c - (0, 0, 0.040), (0, 0, -1), 0.062, P, 12)


# ------------------------------------------------------------------ the BMP-1's turret and its stand

TURRET = v3((0.012, 2.583, -2.444))
GUN = v3((-0.238, 2.852, -1.327))


def stand(n):
    """Frame of welded box section that carries the turret over the bed."""
    asm("turret_stand")
    P = part((58, 60, 58), [["weld"]], s="metal", density=0.7, dirt=0.9)
    for s in (1, -1):
        for f, h in (((1.050, 1.822, -1.610), (0.905, 2.480, -1.720)), ((1.050, 1.822, -3.300), (0.905, 2.480, -3.170))):
            f, h = v3((s * f[0], *f[1:])), v3((s * h[0], *h[1:]))
            loft(n, [section(p, (1, 0, 0), (0, 0, 1), 0.085, 0.085, 0.010, 1) for p in (f, h)], P, smoothed=0.9)
            box(n, f - (0, 0.006, 0), (0.150, 0.016, 0.180), P)
            box(n, h - (0, 0.070, 0), (0.030, 0.150, 0.190), P)
        box(n, (s * 0.905, 2.505, -2.445), (0.085, 0.085, 1.560), P)
        pipe(n, [(s * 1.03, 1.90, -1.66), (s * 0.95, 2.40, -2.35)], 0.024, P, sides=6)
        pipe(n, [(s * 1.03, 1.90, -3.24), (s * 0.95, 2.40, -2.55)], 0.024, P, sides=6)
    for z in (-1.720, -3.170):
        box(n, (0, 2.505, z), (1.740, 0.085, 0.085), P)
    lathe(n, (TURRET[0], 2.585, TURRET[2]), (0, 1, 0), [(0.800, -0.001), (1.020, 0.0), (1.020, -0.050), (0.800, -0.051)], part((66, 66, 62), [["bolt_ring"]], s="metal", density=0.9), 28, smoothed=False)


def turret():
    """Low cone with the gunner's hatch, sight, infra-red lamp, periscopes and the missile's hatch over the gun."""
    n = "turret"
    asm("turret_shell")
    tp = lambda x, y, z: TURRET + (x, y, z)
    P = body([["cast"]], armour=True)
    h = 0.560
    ang = [2 * math.pi * k / 36 for k in range(36)]
    base = lambda a: 1.150 - 0.030 * (1 + math.cos(a)) / 2
    lid = lambda a: 0.830 - 0.100 * max(0.0, math.cos(a)) ** 3              # cut back over the gun
    ring = lambda y, t: [tp(math.sin(a) * (base(a) + (lid(a) - base(a)) * t), y, math.cos(a) * (base(a) + (lid(a) - base(a)) * t)) for a in ang]
    loft(n, [ring(y, t) for y, t in ((0.0, 0.0), (0.022, 0.03), (0.300, 0.50), (0.505, 0.90), (0.548, 0.985), (h, 1.06))], P, caps=(part((52, 48, 42), s="metal", density=0.3), False), smoothed=0.75)
    top = [(p[0] - TURRET[0], p[2] - TURRET[2]) for p in ring(h, 1.06)]
    lift = lambda x, z: h + 0.038 * (1 - min(1.0, (x * x + z * z) / 0.60))
    grid = [-0.5, -0.25, 0.0, 0.25, 0.5]
    skin(n, lambda x, z: tuple(tp(x, lift(x, z), z)), top, body([["turret_top"]], density=1.2, armour=True), (0, 1, 0), us=grid, vs=grid)
    asm("turret_hatch")
    hx, hz = 0.030, -0.300
    plate = rounded([(-0.340, -0.300), (0.340, -0.300), (0.400, 0.02), (0.300, 0.275), (-0.300, 0.275), (-0.400, 0.02)], 0.06, 2)
    loft(n, [[tp(hx + x * k, h + dy, hz + z * k) for x, z in plate] for dy, k in ((0.010, 1.00), (0.046, 1.00), (0.060, 0.97))], P, caps=(False, body([["hatch_lid"]], density=1.4, armour=True)), smoothed=0.6)
    for x in (-0.17, 0.17):
        cyl(n, tp(hx + x - 0.06, h + 0.052, hz + 0.300), tp(hx + x + 0.06, h + 0.052, hz + 0.300), 0.022, P, n=8)
        box(n, tp(hx + x, h + 0.044, hz + 0.270), (0.070, 0.016, 0.070), P)
    pipe(n, [tp(hx - 0.10, h + 0.055, hz - 0.15), tp(hx - 0.08, h + 0.100, hz - 0.15), tp(hx + 0.08, h + 0.100, hz - 0.15), tp(hx + 0.10, h + 0.055, hz - 0.15)], 0.011, STEELP, sides=6)
    asm("turret_optics")
    glass = part((52, 70, 84), [["optic"]], s="glass", density=2.4, dirt=0.2)
    # gunner's sight: armoured head with its window, beside the gun
    sx, sz = 0.330, 0.270
    y0 = lift(sx, sz)
    box(n, tp(sx, y0 + 0.055, sz), (0.215, 0.110, 0.230), P, ch=0.024)
    box(n, tp(sx, y0 + 0.165, sz - 0.015), (0.180, 0.130, 0.180), P, ch=0.026, faces={"+z": glass})
    box(n, tp(sx, y0 + 0.236, sz + 0.020), (0.205, 0.016, 0.260), P)
    for s in (1, -1):
        box(n, tp(sx + s * 0.098, y0 + 0.170, sz + 0.095), (0.012, 0.130, 0.080), P)
    # infra-red lamp to starboard
    lx, lz = -0.430, 0.130
    y1 = lift(lx, lz)
    cyl(n, tp(lx, y1 - 0.01, lz), tp(lx, y1 + 0.150, lz), 0.024, P, n=8)
    drum(n, tp(lx, y1 + 0.235, lz - 0.070), tp(lx, y1 + 0.235, lz + 0.075), 0.098, P, part((74, 34, 34), [["roundlens", 0.092]], s="glass", density=2.2, dirt=0.3))
    disc(n, tp(lx, y1 + 0.235, lz - 0.070), (0, 0, -1), 0.098, P, 14)
    for x, z, turn in ((0.500, -0.110, 62), (0.500, -0.390, 100), (-0.470, -0.120, -62), (-0.090, 0.075, -6), (0.120, 0.090, 14)):
        y, r = lift(x, z), rot(turn, 0, 0)
        box(n, tp(x, y + 0.036, z), (0.130, 0.080, 0.085), P, r=r, faces={"+z": glass})
        box(n, tp(x, y + 0.082, z), (0.145, 0.014, 0.105), P, r=r)
    asm("turret_fittings")
    box(n, tp(-0.005, h + 0.030, 0.420), (0.230, 0.050, 0.360), P, faces={"+y": body([["hatch_small"]], density=1.6, armour=True)})
    for a in (0.72, -0.72, 2.45, -2.45):
        p = tp(math.sin(a) * 0.985, 0.270, math.cos(a) * 0.985)
        o, t = v3((math.sin(a), 0, math.cos(a))), v3((math.cos(a), 0, -math.sin(a)))
        pipe(n, [p - t * 0.050 - o * 0.02, p - t * 0.045 + o * 0.050, p + t * 0.045 + o * 0.050, p + t * 0.050 - o * 0.02], 0.014, P, sides=6)
    for a0, a1 in ((2.60, 3.68), (1.25, 2.05), (-2.05, -1.25)):
        at = lambda a, r: tp(math.sin(a) * r, 0.340, math.cos(a) * r)
        pipe(n, [at(a, 1.085) for a in np.linspace(a0, a1, 7)], 0.013, STEELP, sides=6)
        for a in (a0 + 0.02, (a0 + a1) / 2, a1 - 0.02):
            pipe(n, [at(a, 1.085), at(a, 0.955)], 0.011, STEELP, sides=5, caps=False)
    n = "gun"
    asm("gun_mantlet")
    g = lambda x, y, z: GUN + (0.250 + x, 0.071 + y, z)
    sec = lambda z, w, t, b, r: section(g(0, (t + b) / 2, z), (1, 0, 0), (0, 1, 0), w, t - b, r, 3)
    loft(n, [sec(-0.260, 0.300, 0.170, -0.210, 0.05), sec(-0.060, 0.330, 0.185, -0.215, 0.07), sec(0.100, 0.300, 0.165, -0.185, 0.08), sec(0.200, 0.220, 0.120, -0.130, 0.07), sec(0.250, 0.170, 0.088, -0.088, 0.06)], P, smoothed=0.55)
    asm("gun_barrel")
    lathe(n, g(0, 0, 0), (0, 0, 1), [(0.047, 2.450), (0.056, 2.450), (0.058, 2.420), (0.058, 2.300), (0.054, 2.280), (0.056, 1.260), (0.074, 1.235), (0.074, 1.060), (0.060, 1.035), (0.064, 0.560), (0.082, 0.545), (0.084, 0.300), (0.096, 0.260), (0.096, 0.200)],
          body([["barrel"]], armour=True), 16)
    lathe(n, g(0, 0, 0), (0, 0, 1), [(0.043, 2.330), (0.047, 2.450)], part((18, 18, 18), s="metal", dirt=0), 12)
    disc(n, g(0, 0, 2.330), (0, 0, 1), 0.043, part((10, 10, 10), s="metal", dirt=0), 12)
    # coaxial gun; the missile's rail on its brackets
    pipe(n, [g(-0.105, 0.030, 0.10), g(-0.105, 0.030, 0.360)], 0.019, part((40, 40, 41), s="metal"), sides=8)
    box(n, g(0.0, 0.205, 0.620), (0.050, 0.034, 0.980), P)
    for z in (0.22, 0.60, 0.98):
        box(n, g(0.0, 0.142, z), (0.040, 0.100, 0.050), P)


# ------------------------------------------------------------------ run

def build():
    nose("body_front")
    hood("body_front")
    asm("flares")
    flare("body_front", ARCH_F, *RF, 0.640, 0.068)
    flare("body_rear", ARCH_R, *RR, 0.640, 0.070)
    cab("body_cab")
    doors()
    tub("body_rear")
    underneath("body_rear")
    wheels()
    if VEHICLE == "toyota_technical":
        sport_bar("body_rear")
    else:
        stand("body_rear")
        turret()


def main(work, vehicle="toyota_technical"):
    global VEHICLE
    VEHICLE = vehicle
    os.makedirs(work, exist_ok=True)
    BODY["c"] = BLUE if vehicle == "toyota_technical" else TAN
    T.reset()
    build()
    T.finish(work, [(1024, 0, T.SIZE - 1024, T.SIZE), (0, 832, 1024, T.SIZE - 832)],
             {"vehicle": vehicle, "cab_rows": [210, 1024], "body": BODY["c"], "camo": "stripes" if vehicle.endswith("bmp1") else None, "axles": [2.238, -2.238],
              "drop": ["body_cab", "body_front", "body_rear", "turret", "gun", *WHEEL_AT],
              "move": {"socket_exhaust_0": [-1.16, 0.535, -3.31], "fuel_cap": [1.235, 1.500, -1.720]}, "doors": {k: v[2] for k, v in DOORS.items()}, "handles": handles()})


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0], *args[1:2])

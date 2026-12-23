"""Outside of the Ka-52: fuselage, canopy, doors, cannon bay, nacelles, stub wings with their stores, tail, landing gear, coaxial rotors. Built by model_ka52.py."""
import math

import numpy as np

import ka52_shape as S
import truck_kit as T
from ka52_shape import BASE, G, RADOME, TAIL, X, Y, flat, raw, s_at, tube
from truck_kit import K, asm, band, box, cyl, disc, grown, lathe, loft, norm, paint, pipe, rim, rot, rounded, section, skin, v3
from ural_outer import dense, part, turned

GREY = (120, 123, 126)
PLAIN = dict(noedge=True)
B = "body"


def hull(d=(), density=1.0, **kw):
    return paint(GREY, "flat2", list(d), density=density, body=True, **{"dirt": 0.35, **kw})


GREYP, DARKP = hull(density=0.7), part((38, 39, 41), s="metal", density=0.5, dirt=0.3)
BLACKP, STEELP, ALUP = part((31, 32, 34), s="rubber", density=0.8, dirt=0.3), part((122, 123, 124), s="metal", density=0.8, dirt=0.3), part((168, 169, 168), s="metal", density=0.9, dirt=0.3)
HUBC = (74, 78, 58)
HUBP, SEALP = part(HUBC, s="metal", density=1.0, dirt=0.3), part((26, 26, 28), s="rubber", density=0.7, dirt=0.2)
GLASSP = paint((111, 149, 149), "flat", density=0.1)
RADOMEP = part((86, 112, 116), [["radome"]], s="flat2", density=0.7, dirt=0.4)
O = S.out
F = lambda z, s: tube(s, z)
FM = lambda z, s: T.flip_x(tube(s, z))
OM = lambda p: O(p)


def lines(*rows):
    """Panel joints given in (z, s), handed to the painter in its plane."""
    return [[list(map(float, flat(*p))) for p in dense(list(r), 0.25, closed=False)] for r in rows]


def level(y, z0, z1, n=9):
    return [Y(z, y) for z in np.linspace(z0, z1, n)]


def hoop(z, s0=0.0, s1=G):
    return [(z, s) for s in np.linspace(s0, s1, 9)]


def frame(z0, z1, y0, y1):
    q = [Y(z0, y0), Y(z1, y0), Y(z1, y1), Y(z0, y1)]
    return q + q[:1]


SS = [G * k / 14 for k in range(1, 14)]


def shell(n, F, z0, z1, rows, zs, density=1.0, holes=(), mirror=None, doors=()):
    """A length of the fuselage's port half."""
    outline = [(z0, 0.0), (z1, 0.0), (z1, G), (z0, G)]
    return skin(n, F, outline, hull([["joints", lines(*rows), lines(*doors)]], density=density), O, holes=holes, us=zs, vs=SS, mirror=mirror, uv=flat)


def fuselage(n):
    asm("nose")
    shell(n, F, BASE, RADOME, [hoop(4.36), hoop(3.56), level(1.10, 3.55, 4.36)], [3.8, 4.1], mirror=n, doors=[frame(3.70, 3.98, 1.20, 1.52)])
    rings, base = [], [raw(s, RADOME)[:2] for s in [0.0, *SS, G]]
    base += [(-x, y) for x, y in base[-2:0:-1]]
    for q in (0.0, 0.25, 0.45, 0.62, 0.76, 0.87, 0.95, 0.99):
        z = RADOME + 0.86 * q
        k = (1 - q ** 2.5) ** (1 / 2.3)
        taper = 1 - 0.10 * q
        c = 1.09 - 0.03 * q
        rings.append([v3((x * k * taper, c + (y - 1.09) * k * taper, z)) for x, y in base])
    # the second half turn mirrors the first
    loft(n, rings, RADOMEP, smoothed=0.3, caps=(False, True))
    asm("cockpit_skin")
    shell(n, F, 1.10, BASE, [hoop(1.14), hoop(2.56, s_at(1.50, 2.56)), level(1.50, 1.14, 3.46), level(0.86, 1.14, 3.46)], [1.5, 1.9, 2.3, 2.6, 2.9, 3.2], holes=[S.SCREEN, S.QUARTER, S.DOOR], mirror=n, doors=[frame(2.75, 3.05, 1.00, 1.36)])
    asm("mid")
    zs = [0.8, 0.4, 0.0, -0.4, -0.8, -1.2, -1.6]
    seams = [hoop(1.04), hoop(-0.72, s_at(1.60, -0.72)), hoop(-1.84), level(1.52, -1.8, 1.04), level(0.80, -1.8, 1.04)]
    shell(n, F, -1.90, 1.10, seams, zs, doors=[frame(-0.55, 0.30, 0.86, 1.44), frame(0.42, 0.96, 0.92, 1.44)])
    shell(n, FM, -1.90, 1.10, seams, zs, holes=[BAY], doors=[frame(0.55, 0.98, 1.02, 1.44)])
    asm("rear")
    shell(n, F, -4.40, -1.90, [hoop(-1.95), hoop(-3.10), hoop(-4.34), level(1.90, -4.3, -1.95), level(1.18, -3.8, -1.95)], [-2.4, -2.9, -3.4, -3.9], mirror=n, doors=[frame(-2.95, -2.25, 1.32, 1.80), frame(-4.10, -3.40, 1.40, 1.80)])
    asm("tail")
    shell(n, F, TAIL, -4.40, [hoop(-4.45), hoop(-6.30), hoop(-7.70), level(1.95, -7.7, -4.5)], [-5.2, -6.0, -6.8, -7.5], mirror=n, doors=[frame(-5.60, -5.00, 1.55, 1.90)])
    T.fan(n, [raw(s, TAIL) for s in [0.0, *SS, G]] + [T.flip_x(raw(s, TAIL)) for s in SS[::-1]], DARKP, (0, 0, -1))


# ------------------------------------------------------------------ canopy

def pane(n, glass, name, loop, mirror, frame_node=None, lift=0.010):
    """Glass a little inside the skin, black seal round it."""
    asm("pane_" + name)
    at = lambda q, d: [tube(s, z, d) for z, s in q]
    skin(glass, lambda z, s: tube(s, z, lift), grown(loop, 0.012), GLASSP, O, us=[1.6, 1.9, 2.2, 2.8, 3.0, 3.2], vs=SS[:8], mirror=mirror[1])
    band(n, at(loop, 0.0), at(grown(loop, -0.018), -0.004), SEALP, mirror[0], True, out=O)
    inner = grown(loop, -0.018)
    mid = sum(at(inner, 0)) / len(inner)
    band(n, at(inner, -0.004), at(inner, 0.062), SEALP, mirror[0], True, out=lambda p: mid - p)


def canopy(n):
    pane(n, "glass", "screen", S.SCREEN, (n, "glass"))
    pane(n, "glass", "quarter", S.QUARTER, (n, "glass"))
    asm("door_frame")
    at = lambda q, d: [tube(s, z, d) for z, s in q]
    mid = sum(at(S.DOOR, 0)) / len(S.DOOR)
    band(n, at(S.DOOR, 0.0), at(S.DOOR, 0.055), SEALP, n, True, out=lambda p: mid - p)
    lip = grown(S.DOOR, -0.030)
    band(n, at(S.DOOR, 0.034), at(lip, 0.034), SEALP, n, True, out=O)
    band(n, at(lip, 0.034), at(lip, 0.062), SEALP, n, True, out=lambda p: mid - p)
    asm("canopy_fittings")
    for s in (1, -1):                                       # wipers, parked upright by the middle post
        a, b = tube(s * S.s_x(0.10, 3.46), 3.46, -0.030), tube(s * S.s_x(0.14, 2.85), 2.85, -0.022)
        cyl(n, a + (0, -0.03, 0), a + (0, 0.02, 0), 0.026, BLACKP, n=10)
        pipe(n, [a, (a + b) / 2 - (0, -0.012, 0), b], 0.007, BLACKP, sides=5)
        pipe(n, [tube(s * S.s_x(0.16 - 0.02 * t, 3.25 - 0.53 * t), 3.25 - 0.53 * t, -0.002) for t in (0, 0.5, 1)], 0.008, BLACKP, sides=5)


def door(name, side):
    """Crew door: outer skin, edge, quilted lining, handle; hinged on the roof beside the middle beam."""
    asm(name)
    f = (lambda p: p) if side > 0 else T.flip_x
    q = grown(S.DOOR, -0.008)
    hole = S.PANE
    P = lambda d: (lambda z, s: f(tube(s, z, d)))
    skin(name, P(0.0), q, hull([["door_skin"]], density=1.1), O, holes=[hole], us=[1.6, 1.9, 2.2], vs=SS[:8], uv=flat)
    skin(name, P(0.032), q, part((44, 45, 47), [["quilt", 0.085]], s="canvas", density=1.0, dirt=0.1), lambda p: -O(p), holes=[hole], us=[1.6, 1.9, 2.2], vs=SS[:8], uv=flat)
    at = lambda q, d: [f(tube(s, z, d)) for z, s in q]
    mid = sum(at(q, 0)) / len(q)
    band(name, at(q, 0.0), at(q, 0.032), SEALP, None, True, out=lambda p: p - mid)
    inner = grown(hole, -0.018)
    band(name, at(hole, 0.0), at(inner, -0.004), SEALP, None, True, out=O)
    band(name, at(hole, 0.032), at(inner, 0.036), SEALP, None, True, out=lambda p: -O(p))
    band(name, at(inner, -0.004), at(inner, 0.036), SEALP, None, True, out=lambda p: mid - p)
    skin(name + "@glass", P(0.012), grown(hole, 0.010), GLASSP, O, us=[1.6, 1.9, 2.2], vs=SS[:8])
    H = lambda z, y, d: f(tube(s_at(y, z), z, d))
    pipe(name, [H(2.12, 1.660, 0.0), H(2.12, 1.660, -0.030), H(1.92, 1.660, -0.030), H(1.92, 1.660, 0.0)], 0.009, BLACKP, sides=6)
    pipe(name, [H(2.16, 1.670, 0.030), H(2.16, 1.670, 0.085), H(1.88, 1.670, 0.085), H(1.88, 1.670, 0.030)], 0.011, part((190, 44, 34), s="paint", density=1.4, dirt=0.1), sides=6)
    for z in (1.52, 2.36):
        c = f(tube(S.s_x(0.125, z), z, -0.012))
        box(name, c, (0.060, 0.026, 0.110), GREYP)


def door_gear(n):
    """Gas strut lugs and hinge halves on the frame."""
    asm("door_hinges")
    for z in (1.52, 2.36):
        for s in (1, -1):
            cyl(n, tube(s * S.s_x(0.082, z), z - 0.065, -0.014), tube(s * S.s_x(0.082, z), z + 0.065, -0.014), 0.014, BLACKP, n=8)


# ------------------------------------------------------------------ cannon bay

BAY = dense([Y(z, y) for z, y in ((-0.66, 1.400), (0.34, 1.400), (0.50, 1.240), (0.50, 0.900), (0.26, 0.760), (-0.46, 0.760), (-0.66, 0.960))], 0.15)


def cannon_bay(n):
    asm("bay")
    deep = lambda z, s: v3((-0.420, tube(s, z)[1], z))
    dark = part((44, 47, 44), [["bay_wall"]], s="metal", density=0.8, dirt=0.4)
    rim(n, FM, BAY, deep, dark, O, facing=-1)
    skin(n, deep, BAY, dark, (-1, 0, 0), uv=lambda z, s: (z, tube(s, z)[1]))
    A = [T.flip_x(tube(s, z, -0.006)) for z, s in BAY]
    band(n, A, [T.flip_x(tube(s, z, -0.006)) for z, s in grown(BAY, 0.028)], GREYP, None, True, out=O)
    band(n, [T.flip_x(tube(s, z)) for z, s in grown(BAY, 0.028)], [T.flip_x(tube(s, z, -0.006)) for z, s in grown(BAY, 0.028)], GREYP, None, True, out=lambda p: p - sum(A) / len(A))
    band(n, A, [T.flip_x(tube(s, z)) for z, s in BAY], GREYP, None, True, out=lambda p: sum(A) / len(A) - p)
    hose = part((98, 112, 86), [["hose"]], s="canvas", density=1.2, dirt=0.3)
    for y0, y1, z0, z1, x in ((1.34, 1.18, -0.55, 0.10, -0.62), (1.30, 1.12, -0.50, 0.18, -0.70), (1.36, 1.24, -0.40, 0.30, -0.56), (1.26, 1.05, -0.58, -0.02, -0.76)):
        pts = [v3((x - 0.05 * math.sin(math.pi * t), y0 + (y1 - y0) * t - 0.10 * math.sin(math.pi * t), z0 + (z1 - z0) * t)) for t in np.linspace(0, 1, 8)]
        pipe(n, pts, 0.017, hose, sides=7)
    for c, s in (((-0.50, 0.92, -0.42), (0.14, 0.22, 0.22)), ((-0.50, 1.28, 0.36), (0.14, 0.14, 0.16)), ((-0.49, 0.88, 0.22), (0.12, 0.14, 0.26))):
        box(n, c, s, part((58, 61, 56), [["corners", 0.018, 0.006]], s="metal", density=1.2, dirt=0.4))
    # feed chutes from the magazine to the receiver
    chute = part((96, 98, 96), [["chute"]], s="metal", density=1.6, dirt=0.3)
    for z in (-0.30, -0.12):
        rings = [section((x, y, z), (0, 0, 1), norm((dx, dy, 0)), 0.110, 0.050, 0.010, 1) for x, y, dx, dy in ((-0.43, 1.30, 0.2, 1), (-0.60, 1.32, 0.3, 1), (-0.76, 1.26, 0.9, 0.7), (-0.86, 1.14, 1, 0.2), (-0.90, 1.05, 1, 0.1))]
        loft(n, rings, chute, smoothed=0.5)


GUN = (-1.040, 0.950, -0.300)
MUZZLE = 2.820


def cannon(n="gun"):
    asm("cannon")
    x, y, z = GUN
    met, dark = part((62, 63, 64), [["corners", 0.020, 0.007]], s="metal", density=1.4, dirt=0.2), part((44, 45, 47), [["barrel"]], s="metal", density=1.3, dirt=0.2)
    loft(n, [section((x + 0.060, y, q), (1, 0, 0), (0, 1, 0), w, h, 0.030, 2) for q, w, h in ((-0.600, 0.14, 0.15), (-0.560, 0.18, 0.20), (0.080, 0.18, 0.20), (0.130, 0.15, 0.16))], met, smoothed=0.5)
    box(n, (x + 0.060, y + 0.115, -0.21), (0.130, 0.050, 0.46), met, ch=0.0)
    box(n, (x - 0.040, y - 0.010, -0.24), (0.030, 0.090, 0.30), part((78, 79, 80), [["slots", 0, 0, 0.22, 0.05, 4]], s="metal", density=1.6, dirt=0.2))
    loft(n, [section((x, y, q), (1, 0, 0), (0, 1, 0), w, w, 0.022, 2) for q, w in ((0.10, 0.130), (0.90, 0.120), (0.98, 0.080))], part((52, 53, 55), [["sleeve"]], s="metal", density=1.2, dirt=0.2), smoothed=0.5)
    turned(n, (x, y, 0), (0, 0, 1), [(0.044, 0.94), (0.040, 1.40), (0.034, 2.56), (0.046, 2.57), (0.046, 2.63), (0.036, 2.64), (0.036, 2.67), (0.050, 2.68), (0.050, 2.80), (0.044, MUZZLE), (0.018, MUZZLE), (0.016, 2.66)], dark, 14)
    disc(n, (x, y, 2.70), (0, 0, 1), 0.017, part((10, 10, 10), s="rubber", density=0.6), 10)
    for s in (1, -1):
        box(n, (x + s * 0.048, y, 2.74), (0.010, 0.030, 0.060), part((14, 14, 14), s="rubber", density=0.8))
    asm("cannon_mount")
    box(n, (x + 0.170, y - 0.02, -0.300), (0.100, 0.150, 0.180), DARKP)
    cyl(n, (x + 0.12, y - 0.16, -0.300), (x + 0.12, y + 0.16, -0.300), 0.045, STEELP, n=12)
    pipe(n, [(x + 0.22, y - 0.10, 0.02), (x + 0.06, y - 0.06, 0.06)], 0.022, STEELP, sides=8)


def barrel_rest(n):
    asm("barrel_rest")
    for q in (1.55,):
        a = T.flip_x(tube(s_at(0.95, q), q))
        box(n, (a[0] + 0.01, 0.875, q), (0.110, 0.035, 0.100), GREYP)


# ------------------------------------------------------------------ nacelles, mast fairing

NAC = (1.225, 2.130)


def nacelle(n):
    asm("nacelle")
    cx, cy = NAC
    rows = [(1.180, 0.345, 0.345, 0, 0), (1.170, 0.385, 0.390, 0, 0), (1.080, 0.440, 0.450, 0, 0), (0.850, 0.480, 0.500, 0, 0), (0.300, 0.500, 0.530, 0, 0), (-0.500, 0.500, 0.530, 0, 0), (-1.150, 0.480, 0.500, 0, 0), (-1.600, 0.410, 0.430, -0.03, 0.02), (-2.050, 0.270, 0.300, -0.13, 0.05), (-2.450, 0.120, 0.150, -0.29, 0.06), (-2.950, 0.040, 0.070, -0.64, 0.05)]
    rings = []
    for z, a, b, dx, dy in rows:
        rings.append([v3((cx + dx + a * math.copysign(abs(math.sin(t)) ** 0.84, math.sin(t)), cy + dy + b * math.copysign(abs(math.cos(t)) ** 0.84, math.cos(t)), z)) for t in np.linspace(0, 2 * math.pi, 25)[:-1]])
    loft(n, rings, hull([["nacelle"]], density=1.0), smoothed=0.4, caps=(False, True))
    asm("intake")
    c = v3((cx, cy, 0))
    loft(n, [rings[0], [c + (0.310 * math.sin(t), 0.310 * math.cos(t), 1.150) for t in np.linspace(0, 2 * math.pi, 25)[:-1]]], DARKP, smoothed=0.4, caps=(False, False), out=lambda p: (0, 0, 1))
    lathe(n, c, (0, 0, 1), [(0.310, 1.150), (0.300, 0.900)], DARKP, 24, flip=True)
    disc(n, c + (0, 0, 0.900), (0, 0, 1), 0.302, part((18, 18, 19), [["radial", 0, 0, 0.27, 18]], s="metal", density=0.8), 24)
    ball = [(0.262 * math.cos(t), 1.330 + 0.262 * math.sin(t)) for t in np.linspace(math.pi / 2, -1.25, 11)]
    lathe(n, c, (0, 0, 1), ball + [(0.080, 1.020), (0.080, 0.900)], part((34, 35, 37), [["separator"]], s="rubber", density=1.0, dirt=0.3), 24)
    pipe(n, [c + (0.18, 0.08, 1.20), c + (0.33, 0.11, 1.10), c + (0.52, 0.11, 0.96)], 0.036, BLACKP, sides=10)
    pipe(n, [c + (0, 0.255, 1.30), c + (0, 0.300, 1.30), c + (0, 0.300, 1.24), c + (0, 0.255, 1.24)], 0.010, BLACKP, sides=6)
    for t in (0.6, 2.2, 3.9, 5.5):
        a = v3((math.sin(t), math.cos(t), 0))
        box(n, c + a * 0.275 + (0, 0, 1.12), (0.030, 0.030, 0.10), BLACKP)
    asm("exhaust")
    path = [v3((1.300, 2.150, -1.20)), v3((1.420, 2.155, -1.52)), v3((1.580, 2.165, -1.76)), v3((1.800, 2.180, -1.94))]
    pipe(n, path, 0.235, part((104, 92, 82), [["scorched"]], s="metal", density=1.0, dirt=0.3), sides=20, caps=False)
    d, e = norm(path[-1] - path[-2]), path[-1]
    lathe(n, e, d, [(0.235, 0.0), (0.250, 0.004), (0.250, -0.022), (0.235, -0.030)], part((88, 78, 70), s="metal", density=1.0), 20, flip=False)
    lathe(n, e, d, [(0.236, 0.002), (0.222, -0.04), (0.205, -0.34)], part((30, 28, 27), s="metal", density=0.7), 20, flip=True)
    disc(n, e - d * 0.32, d, 0.215, part((16, 15, 15), s="rubber", density=0.5), 20)
    asm("cowl_fittings")
    for q in (0.45, -0.75):                                    # grab rails and cooling louvres
        a = v3((cx + 0.500, cy - 0.05, q))
        box(n, a + (0.002, 0, 0), (0.016, 0.200, 0.150), part((52, 55, 60), [["slats", 5]], s="metal", density=1.8, dirt=0.3))


def mast_fairing(n):
    asm("mast_fairing")
    ring = lambda z, w, h, y: section((0, y + h / 2, z), (1, 0, 0), (0, 1, 0), 2 * w, h, 0.13, 4)
    loft(n, [ring(1.50, 0.10, 0.27, 2.42), ring(1.15, 0.36, 0.36, 2.42), ring(0.70, 0.56, 0.42, 2.42), ring(-0.80, 0.60, 0.42, 2.42), ring(-1.50, 0.42, 0.36, 2.40), ring(-2.10, 0.12, 0.27, 2.36)], hull([["fairing"]], density=1.0), smoothed=0.4)
    asm("mast_base")
    turned(n, (0, 0, 0), (0, 1, 0), [(0.310, 2.800), (0.300, 2.870), (0.210, 2.900), (0.190, 3.020), (0.100, 3.022)], part(HUBC, [["ring_bolts", 0.10]], s="metal", density=1.2, dirt=0.3), 20)
    for t in range(3):
        a = 2 * math.pi * t / 3 + 0.4
        o = v3((math.sin(a), 0, math.cos(a)))
        cyl(n, o * 0.265 + (0, 2.84, 0), o * 0.265 + (0, 3.00, 0), 0.030, STEELP, n=10)
    asm("top_vents")
    for s in (1, -1):
        box(n, (s * 0.30, 2.842, -0.62), (0.240, 0.018, 0.380), part((50, 52, 56), [["slats", 9]], s="metal", density=1.6, dirt=0.3))


# ------------------------------------------------------------------ wings and stores

def foil(c, half, thick, lead=0.25, n=6):
    """Airfoil section as (chordwise, up), chord c from the trailing edge at 0."""
    up = [(t, thick * 2.97 * math.sqrt(max(0.0, 1 - t)) * t ** 0.9) for t in np.linspace(0, 1, 2 * n + 1)]
    pts = up + [(t, -y * 0.75) for t, y in up[-2:0:-1]]
    return [(t * c, y) for t, y in pts]


def wing(n):
    asm("wing")
    rings = []
    for x, z0, z1, y, th in ((0.88, -1.08, 0.90, 1.770, 0.110), (1.70, -0.94, 0.74, 1.765, 0.085), (2.70, -0.80, 0.60, 1.745, 0.066), (3.62, -0.68, 0.48, 1.725, 0.052)):
        rings.append([v3((x, y + b, z0 + a)) for a, b in foil(z1 - z0, 0, th)])
    loft(n, rings, hull([["wing"]], density=1.0), smoothed=0.4, caps=(False, False), mirror=n)

    def fittings(n):
        asm("wing_root")
        loft(n, [[v3((x, y + b * k, z)) for x, b in ((0.86, -0.20), (1.18, -0.12), (1.34, 0.0), (1.18, 0.10), (0.86, 0.16))] for z, y, k in ((1.25, 1.74, 0.10), (0.95, 1.75, 0.75), (0.30, 1.76, 1.0), (-0.70, 1.76, 1.0), (-1.30, 1.75, 0.6), (-1.60, 1.74, 0.1))], hull(density=0.8), smoothed=0.3)
        asm("tip_pod")
        P = lambda z, w, h, y: section((3.720, y, z), (1, 0, 0), (0, 1, 0), w, h, min(w, h) * 0.42, 3)
        loft(n, [P(1.020, 0.10, 0.14, 1.700), P(0.985, 0.19, 0.25, 1.700), P(0.880, 0.26, 0.34, 1.700), P(0.300, 0.28, 0.37, 1.705), P(-0.720, 0.28, 0.37, 1.705), P(-0.980, 0.22, 0.29, 1.715), P(-1.060, 0.12, 0.17, 1.720)], hull([["tip_pod"]], density=1.1), smoothed=0.4)
        for y in (1.640, 1.760):
            cyl(n, (3.720, y, 0.98), (3.720, y, 1.035), 0.034, BLACKP, n=12, cap1=part((60, 84, 92), [["glint"]], s="glass", density=2.4, dirt=0.1))
        for z in (-0.52, -0.22, 0.08):
            box(n, (3.862, 1.700, z), (0.016, 0.240, 0.230), part((62, 64, 66), [["flare_cells", 4, 4]], s="metal", density=2.0, dirt=0.3))
        cyl(n, (3.845, 1.790, 0.420), (3.880, 1.790, 0.420), 0.030, part((160, 40, 34), s="glass", density=2.0, dirt=0.1), n=12, r1=0.018)
        asm("pylons")
        for x in (2.200, 3.000):
            prof = [(0.62, 1.720), (0.40, 1.420), (-0.62, 1.420), (-0.74, 1.720)]
            for o in (1, -1):
                T.fan(n, [(x + o * 0.050, y, z) for z, y in prof], hull([["corners", 0.05, 0.010]], density=1.0), (o, 0, 0))
            band(n, [(x + 0.050, y, z) for z, y in prof], [(x - 0.050, y, z) for z, y in prof], GREYP, closed=True, out=lambda p: (0, p[1] - 1.6, p[2] + 0.1), smoothed=False)
        vikhr_rack(n)
        igla_rack(n)
    T.both(fittings, n)


TUBE_R, TUBE_X, TUBE_Y = 0.080, 0.105, (1.290, 1.095, 0.900)
TUBES = [(x, y) for y in TUBE_Y for x in (2.200 + TUBE_X, 2.200 - TUBE_X)]
TUBE_Z = (-1.260, 1.360)
IGLA = [(3.000 + s * 0.085, 1.230) for s in (1, -1)]


def vikhr_rack(n):
    asm("vikhr_rack")
    rail = part((92, 95, 97), [["corners", 0.025, 0.008]], s="metal", density=1.0, dirt=0.4)
    box(n, (2.200, 1.100, -0.10), (0.036, 0.62, 0.90), rail)
    for z in (-0.46, 0.26):
        for y in TUBE_Y:
            box(n, (2.200, y, z), (0.240, 0.034, 0.070), rail)
    asm("vikhr_tubes")
    shell_ = part((112, 116, 116), [["tube_bands"]], s="metal", density=0.9, dirt=0.5)
    first = None
    for x, y in TUBES:
        before = len(K.NODES[n])
        if first is None:
            z0, z1 = TUBE_Z
            turned(n, (x, y, 0), (0, 0, 1), [(0.052, z0), (0.076, z0 + 0.012), (TUBE_R, z0 + 0.03), (TUBE_R, z1 - 0.10), (TUBE_R + 0.007, z1 - 0.095), (TUBE_R + 0.007, z1 - 0.015), (TUBE_R, z1), (0.068, z1)], shell_, 18)
            lathe(n, (x, y, 0), (0, 0, 1), [(0.068, z1), (0.068, z1 - 0.50)], part((30, 31, 32), s="metal", density=0.7), 18, flip=True)
            disc(n, (x, y, z1 - 0.50), (0, 0, 1), 0.069, part((14, 14, 15), s="rubber", density=0.5), 18)
            disc(n, (x, y, z0), (0, 0, -1), 0.053, part((40, 41, 42), [["radial", 0, 0, 0.045, 8]], s="metal", density=1.6), 18)
            first = ((x, y), before, len(K.NODES[n]))
        else:
            move(n, first, (x, y))


def move(n, first, at):
    (x, y), a, b = first
    d = v3((at[0] - x, at[1] - y, 0))
    for p in list(K.NODES[n][a:b]):
        K.NODES[n].append({**p, "p": [q + d for q in p["p"]], "bake": False})


def missiles():
    """What the tube holds until it is fired: the closing cap with the round's nose behind it."""
    asm("vikhr")
    for i in range(6):
        for s in (1, -1):
            name = "missile%d" % (2 * i + (0 if s > 0 else 1))
            x, y = TUBES[i]
            c = v3((s * x, y, 0))
            if name == "missile0":
                z1 = TUBE_Z[1]
                turned(name, c, (0, 0, 1), [(0.0685, z1 - 0.20), (0.0685, z1 + 0.012), (0.060, z1 + 0.030), (0.036, z1 + 0.042), (0.0, z1 + 0.046)], part((178, 180, 176), [["cap_rings"]], s="metal", density=1.6, dirt=0.3), 18)
                at = c
            else:
                K.NODES[name] = [{**p, "p": [q - at + c for q in p["p"]], "bake": False} for p in K.NODES["missile0"]]


def igla_rack(n):
    asm("igla")
    box(n, (3.000, 1.370, 0.0), (0.110, 0.100, 0.86), part((96, 99, 100), [["corners", 0.022, 0.007]], s="metal", density=1.1, dirt=0.3))
    olive = part((86, 92, 66), [["tube_bands"]], s="metal", density=1.1, dirt=0.3)
    for x, y in IGLA:
        turned(n, (x, y, 0), (0, 0, 1), [(0.0, -0.722), (0.030, -0.72), (0.048, -0.70), (0.048, -0.60), (0.040, -0.58), (0.040, 0.86), (0.054, 0.88), (0.054, 1.00), (0.044, 1.02), (0.034, 1.02), (0.034, 0.98)], olive, 14)
        disc(n, (x, y, 0.985), (0, 0, 1), 0.040, part((22, 24, 24), [["glint"]], s="glass", density=2.0, dirt=0.1), 14)
        for z in (-0.30, 0.42):
            box(n, (x, 1.290, z), (0.070, 0.070, 0.060), STEELP)
        cyl(n, (x, y - 0.060, 0.62), (x, y - 0.060, 0.80), 0.024, part((120, 122, 118), s="metal", density=1.2), n=10)


# ------------------------------------------------------------------ tail

def slab(n, pts, x0, x1, spec, edge, chamfer=0.0):
    """Flat plate between two stations, outline in (z, y)."""
    mid = sum(v3((0, y, z)) for z, y in pts) / len(pts)
    small = grown(pts, -chamfer) if chamfer else pts
    for x, o in ((x1, 1), (x0, -1)):
        T.fan(n, [(x, y, z) for z, y in small], spec, (o, 0, 0))
    xm = (x0 + x1) / 2
    for x in (x1, x0):
        band(n, [(x, y, z) for z, y in small], [(xm, y, z) for z, y in pts], edge, closed=True, out=lambda p: (np.sign(x - xm) * 0.2, p[1] - mid[1], p[2] - mid[2]), smoothed=False)


def tail(n):
    asm("fin")
    rings = []
    for y, le, te, th in ((1.960, -5.90, -8.30, 0.050), (2.200, -6.42, -8.32, 0.062), (2.420, -6.95, -8.34, 0.064), (2.640, -7.24, -8.36, 0.060), (3.000, -7.40, -8.38, 0.054), (3.600, -7.63, -8.42, 0.044), (4.200, -7.86, -8.46, 0.034), (4.240, -7.93, -8.45, 0.018)):
        rings.append([v3((b, y, te + a)) for a, b in foil(le - te, 0, th)])
    loft(n, rings, hull([["fin"]], density=1.1), smoothed=0.4, caps=(False, True))
    box(n, (0, 3.32, -8.47), (0.020, 0.62, 0.16), GREYP)                                   # trim tab
    cyl(n, (0, 4.215, -8.44), (0, 4.215, -8.49), 0.024, part((214, 212, 200), s="glass", density=2.0, dirt=0.1), n=10)

    def stabiliser(n):
        asm("stabiliser")
        rings = [[v3((x, 2.020 + b, te + a)) for a, b in foil(le - te, 0, th)] for x, le, te, th in ((0.36, -4.66, -5.86, 0.066), (1.70, -4.86, -5.76, 0.046))]
        loft(n, rings, hull([["stabiliser"]], density=1.0), smoothed=0.4, caps=(False, False))
        slab(n, [(-4.62, 2.02), (-4.86, 2.60), (-5.72, 2.60), (-5.90, 2.02), (-5.78, 1.46), (-5.02, 1.46)], 1.690, 1.750, hull([["endplate"]], density=1.0), GREYP, 0.035)
        asm("tail_fittings")
        q = tube(s_at(1.80, -6.42), -6.42)
        cyl(n, q - (0.01, 0, 0), q + (0.055, 0, 0), 0.085, part((52, 54, 58), s="metal", density=1.0), n=18, r1=0.070, cap1=part((30, 31, 33), [["radial", 0, 0, 0.055, 6]], s="metal", density=2.0))
    T.both(stabiliser, n)
    asm("aerials")
    for z, y, h in ((-2.60, 2.585, 0.20), (-3.90, 2.440, 0.26)):
        slab(n, [(z, y), (z - 0.10, y + h), (z - 0.20, y + h), (z - 0.26, y)], -0.010, 0.010, GREYP, GREYP)
    for z in (-2.30, -3.50):
        y = S.sec(z)[1]
        slab(n, [(z, y + 0.02), (z - 0.06, y - 0.17), (z - 0.18, y - 0.17), (z - 0.24, y + 0.02)], -0.010, 0.010, GREYP, GREYP)
    turned(n, (0, S.sec(-3.10)[0] - 0.01, -3.10), (0, 1, 0), [(0.075, 0.0), (0.075, 0.040), (0.050, 0.065), (0.0, 0.072)], BLACKP, 16)
    asm("flares")
    for s in (1, -1):
        q = s_at(2.06, -4.02)
        c, m = tube(q, -4.02), norm(tube(q, -4.02, -0.05) - tube(q, -4.02, 0.05))
        z = norm(v3((0, 0, 1)) - m * m[2])
        R = np.column_stack([np.cross(m, z), m, z])
        if s < 0:
            c, R = T.flip_x(c), np.column_stack([T.flip_x(R[:, 0]) * -1, T.flip_x(R[:, 1]), T.flip_x(R[:, 2])])
        box(n, c + R[:, 1] * 0.010, (0.260, 0.050, 0.420), part((62, 64, 66), s="metal", density=1.0), r=R, faces={"+y": part((62, 64, 66), [["flare_cells", 7, 4]], s="metal", density=2.0, dirt=0.3)}, skip=("-y",))


# ------------------------------------------------------------------ landing gear

MAIN, NOSE = (1.310, 0.360, -0.900), (0.125, 0.235, 3.700)


def wheel(n, c, r, w):
    x, y, z = c
    bead = r * 0.56
    wall, tread = part((33, 33, 34), [["sidewall", r, bead]], s="rubber", density=1.2, dirt=0.6), part((36, 36, 36), [["grooves3"]], s="rubber", density=0.9, dirt=0.6)
    prof = [(bead, 0.38), (r * 0.80, 0.50), (r * 0.94, 0.42), (r, 0.22), (r, -0.22), (r * 0.94, -0.42), (r * 0.80, -0.50), (bead, -0.38)]
    lathe(n, c, (1, 0, 0), [(a, b * w) for a, b in prof[:3]], wall, 26)
    lathe(n, c, (1, 0, 0), [(a, b * w) for a, b in prof[2:6]], tread, 26)
    lathe(n, c, (1, 0, 0), [(a, b * w) for a, b in prof[5:]], wall, 26)
    rimp = part((150, 152, 150), [["wheel_disc"]], s="metal", density=1.3, dirt=0.5)
    for o in (1, -1):
        lathe(n, c, (o, 0, 0), [(0.0, 0.30 * w), (bead * 0.40, 0.30 * w), (bead * 0.55, 0.14 * w), (bead * 0.90, 0.20 * w), (bead, 0.38 * w)], rimp, 26)


def gear(n):
    def main(n):
        asm("main_gear")
        x, y, z = MAIN
        loft(n, [section((0.965, 1.150, q), (1, 0, 0), (0, 1, 0), w, h, min(w, h) * 0.45, 3) for q, w, h in ((-0.30, 0.10, 0.10), (-0.48, 0.30, 0.34), (-0.80, 0.42, 0.46), (-1.30, 0.42, 0.46), (-1.70, 0.28, 0.30), (-1.95, 0.08, 0.08))], hull(density=0.9), smoothed=0.3)
        leg = part((156, 158, 156), [["corners", 0.022, 0.008]], s="metal", density=1.2, dirt=0.4)
        loft(n, [section((1.080, q, -0.72), (1, 0, 0), (0, 0, 1), w, d, 0.030, 2) for q, w, d in ((1.30, 0.17, 0.22), (0.98, 0.15, 0.19), (0.80, 0.13, 0.15))], leg, smoothed=0.5)
        cyl(n, (1.080, 0.82, -0.72), (1.080, 0.50, -0.74), 0.040, part((206, 208, 208), s="metal", density=1.4, dirt=0.1), n=14)
        loft(n, [section(p, (1, 0, 0), norm(u), 0.090, h, 0.026, 2) for p, u, h in (((1.085, 0.70, -0.58), (0, -0.35, 1), 0.10), ((1.085, 0.52, -0.66), (0, -0.7, 0.9), 0.13), ((1.085, 0.38, -0.88), (0, -1, 0.6), 0.11))], leg, smoothed=0.4)
        cyl(n, (1.040, y, z), (x, y, z), 0.042, STEELP, n=12)
        pipe(n, [(1.080, 0.92, -0.80), (1.000, 0.88, -1.10), (0.930, 0.98, -1.35)], 0.024, STEELP, sides=8)
        pipe(n, [(1.150, 1.10, -0.62), (1.165, 0.80, -0.62), (1.150, 0.56, -0.68), (1.140, 0.42, -0.84)], 0.010, BLACKP, sides=5)
        wheel(n, MAIN, MAIN[1], 0.240)
    T.both(main, n)
    asm("nose_gear")
    leg = part((156, 158, 156), s="metal", density=1.2, dirt=0.4)
    y0 = S.sec(NOSE[2])[1]
    box(n, (0, y0 - 0.004, 3.66), (0.340, 0.012, 0.560), DARKP)
    cyl(n, (0, y0 + 0.02, 3.62), (0, 0.37, 3.66), 0.048, leg, n=14)
    cyl(n, (0, 0.38, 3.66), (0, 0.28, 3.67), 0.034, part((206, 208, 208), s="metal", density=1.4, dirt=0.1), n=12)
    box(n, (0, 0.265, 3.685), (0.070, 0.090, 0.110), leg)
    cyl(n, (-0.13, NOSE[1], NOSE[2]), (0.13, NOSE[1], NOSE[2]), 0.028, STEELP, n=10)
    pipe(n, [(0, 0.46, 3.60), (0, 0.43, 3.52), (0, 0.31, 3.63)], 0.016, STEELP, sides=6)
    pipe(n, [(0, 0.42, 3.62), (0, y0 + 0.02, 3.40)], 0.020, STEELP, sides=7)
    for s in (1, -1):
        slab(n, [(3.40, y0), (3.92, y0), (3.86, y0 - 0.20), (3.46, y0 - 0.20)], s * 0.190 - 0.007, s * 0.190 + 0.007, GREYP, GREYP)
    before = len(K.NODES[n])
    wheel(n, NOSE, NOSE[1], 0.130)
    T.twin(n, before)


# ------------------------------------------------------------------ sight ball

SIGHT = (0.0, 0.350, 4.640)


def sight():
    asm("sight_mount")
    y = S.sec(SIGHT[2])[1]
    c = v3((0, 0, SIGHT[2]))
    skinp = part((58, 62, 66), [["ring_bolts", 0.09]], s="metal", density=1.3, dirt=0.3)
    turned(B, c, (0, 1, 0), [(0.285, y - 0.030), (0.300, y - 0.020), (0.300, y + 0.10)], part((58, 62, 66), s="metal", density=1.0, dirt=0.3), 24)
    disc(B, c + (0, y - 0.030, 0), (0, -1, 0), 0.286, DARKP, 24)
    turned("sight", c, (0, 1, 0), [(0.0, y - 0.062), (0.235, y - 0.060), (0.255, y - 0.055), (0.255, y - 0.032)], skinp, 24)
    for s in (1, -1):
        slab("sight", [(SIGHT[2] - 0.13, y - 0.045), (SIGHT[2] + 0.13, y - 0.045), (SIGHT[2] + 0.075, 0.320), (SIGHT[2] - 0.075, 0.320)], s * 0.232 - 0.018, s * 0.232 + 0.018, part((58, 62, 66), [["corners", 0.030, 0.008]], s="metal", density=1.4, dirt=0.3), skinp)
        cyl("sight", (s * 0.246, SIGHT[1], SIGHT[2]), (s * 0.268, SIGHT[1], SIGHT[2]), 0.052, STEELP, n=14)
    asm("sight_ball")
    r, e = 0.205, v3(SIGHT)
    lathe("sight_up", e, (1, 0, 0), [(r * math.cos(t), r * math.sin(t)) for t in np.linspace(1.45, -1.45, 13)], part((50, 53, 57), [["ball"]], s="metal", density=1.2, dirt=0.2), 28)
    for x, y, q, c in ((-0.062, 0.030, 0.062, (44, 64, 84)), (0.070, 0.050, 0.048, (92, 60, 92)), (0.060, -0.062, 0.036, (108, 84, 40)), (-0.060, -0.080, 0.026, (40, 60, 56))):
        z = math.sqrt(r * r - x * x - y * y)
        turned("sight_up", e + (x, y, 0), (0, 0, 1), [(q + 0.012, z - 0.05), (q + 0.012, z + 0.010), (q, z + 0.012), (q, z + 0.002)], BLACKP, 18)
        disc("sight_up", e + (x, y, z + 0.004), (0, 0, 1), q, part(c, [["glint"]], s="glass", density=2.6, dirt=0.05), 18)


# ------------------------------------------------------------------ fittings

def fittings(n):
    def pair(n):
        asm("pitots")
        p = tube(s_at(1.42, 4.05), 4.05)
        pipe(n, [p - (0.02, 0, 0), p + (0.11, 0.01, 0.03), p + (0.14, 0.01, 0.10), p + (0.14, 0.01, 0.46)], 0.012, STEELP, sides=7)
        asm("steps")
        for z in (1.72, 2.12):
            a = tube(s_at(0.98, z), z)
            pipe(n, [tube(s_at(1.06, z), z), a + (0.10, 0.0, 0.0), a + (0.10, -0.42, 0.0)], 0.012, BLACKP, sides=6)
        lo = tube(s_at(0.98, 1.92), 1.92) + (0.10, -0.42, 0)
        cyl(n, lo - (0, 0, 0.20), lo + (0, 0, 0.20), 0.017, part((64, 66, 68), [["grooves"]], s="rubber", density=1.4), n=8)
        a, b = tube(s_at(1.50, 2.30), 2.30), tube(s_at(1.50, 1.72), 1.72)
        for q in (2.62, 1.18):
            u, w = tube(s_at(1.62, q), q), tube(s_at(1.40, q), q)
            pipe(n, [u, u + (0.045, 0, 0), w + (0.045, 0, 0), w], 0.010, BLACKP, sides=6)
        asm("sensors")
        c = tube(s_at(1.30, 3.62), 3.62)
        turned(n, c, (1, 0, 0), [(0.075, -0.02), (0.075, 0.025), (0.055, 0.045)], part((60, 64, 68), s="metal", density=1.2), 18)
        disc(n, c + (0.044, 0, 0), (1, 0, 0), 0.056, part((34, 50, 58), [["glint"]], s="glass", density=2.6, dirt=0.1), 18)
        c = tube(s_at(1.66, -2.05), -2.05)
        turned(n, c, (1, 0, 0), [(0.105, -0.03), (0.105, 0.020), (0.080, 0.035), (0.0, 0.040)], DARKP, 20)
        asm("scoop")
        q = s_at(2.36, -2.55)
        c = tube(q, -2.55)
        loft(n, [section(c + (0.0, 0.0, z), (1, 0.7, 0), (-0.7, 1, 0), w, h, 0.02, 2) for z, w, h in ((0.22, 0.16, 0.12), (0.0, 0.18, 0.13), (-0.32, 0.06, 0.03))], hull(density=0.9), smoothed=0.4, caps=(part((16, 16, 17), s="rubber", density=0.6), True))
    T.both(pair, n)
    asm("belly")
    for z, w, l in ((0.70, 0.52, 0.80), (-1.30, 0.44, 0.60), (2.10, 0.60, 1.10)):
        y = S.sec(z)[1]
        fall = math.degrees(math.atan((S.sec(z - 0.2)[1] - S.sec(z + 0.2)[1]) / 0.4))
        box(n, (0, y - 0.004, z), (w, 0.014, l), hull([["edgebolts", 0.03, 0.10, 0.006]], density=0.9), r=rot(0, fall, 0))
    turned(n, (0, 0, 2.95), (0, -1, 0), [(0.09, -S.sec(2.95)[1] - 0.02), (0.09, -S.sec(2.95)[1] + 0.03), (0.06, -S.sec(2.95)[1] + 0.05)], BLACKP, 16)
    disc(n, (0, S.sec(2.95)[1] - 0.045, 2.95), (0, -1, 0), 0.062, part((214, 216, 206), [["headlamp", 0.06]], s="glass", density=2.4, dirt=0.1, noedge=True), 16)


# ------------------------------------------------------------------ rotors

LOWER, UPPER, R_TIP, CHORD = 3.300, 4.720, 7.250, 0.530
PHASE = 0.35


def hub(n, y, turn, phase):
    asm("hub")
    h, up = v3((0, y, 0)), v3((0, 1, 0))
    turned(n, h, (0, 1, 0), [(0.080, -0.202), (0.150, -0.200), (0.225, -0.180), (0.225, -0.120), (0.190, -0.100), (0.190, 0.100), (0.225, 0.115), (0.225, 0.165), (0.120, 0.200), (0.120, 0.230)], part(HUBC, [["ring_bolts", 0.09]], s="metal", density=1.2, dirt=0.3), 20)
    red, white = part((158, 44, 36), s="paint", density=1.4, dirt=0.1), part((206, 206, 198), s="paint", density=1.0, dirt=0.2)
    before, a = len(K.NODES[n]), phase
    o, t = v3((math.sin(a), 0, math.cos(a))), v3((math.cos(a), 0, -math.sin(a))) * turn
    C = lambda r, e=0.0, u=0.0: h + o * r + t * e + up * u
    # arms, then the pitch housing
    for u in (0.085, -0.085):
        loft(n, [section(C(r, 0, u), t, up, w, 0.045, 0.014, 1) for r, w in ((0.14, 0.22), (0.34, 0.17), (0.52, 0.15))], HUBP, smoothed=0.5)
    cyl(n, C(0.46, 0, -0.140), C(0.46, 0, 0.140), 0.045, STEELP, n=12)
    loft(n, [section(C(r), t, up, w, e, min(w, e) * 0.44, 3) for r, w, e in ((0.40, 0.11, 0.10), (0.56, 0.15, 0.14), (0.86, 0.14, 0.13), (0.92, 0.19, 0.15), (1.10, 0.19, 0.13), (1.18, 0.15, 0.09))], HUBP, smoothed=0.5)
    cyl(n, C(0.66), C(0.70), 0.086, red, n=14)
    for e in (0.055, -0.055):                              # blade bolts
        cyl(n, C(1.04, e, -0.095), C(1.04, e, 0.095), 0.024, STEELP, n=10)
    # pitch horn and link
    loft(n, [section(C(0.60, e, 0.0), o, up, w, 0.055, 0.012, 1) for e, w in ((0.05, 0.12), (0.24, 0.06))], HUBP, smoothed=0.5)
    low = -0.42 if y > 4 else -0.36
    pipe(n, [C(0.60, 0.235, 0.02), h + o * 0.300 + t * 0.225 + up * low], 0.017, STEELP, sides=7)
    for q in (0.0, 0.92):
        p = C(0.60, 0.235, 0.0) * (1 - q) + (h + o * 0.300 + t * 0.225 + up * low) * q
        cyl(n, p - t * 0.026, p + t * 0.026, 0.026, HUBP, n=10)
    # damper to the neighbouring arm
    pipe(n, [C(0.50, -0.09, 0.05), C(0.30, -0.24, 0.05)], 0.030, part((52, 54, 50), s="metal", density=1.2), sides=9)
    if n == "rotor_lower":
        blade(n, h, o, t, white)
    else:                                                  # the lower rotor's blade, handed
        lo, hi = v3((0, LOWER, 0)), h
        src = [p for p in K.NODES["rotor_lower"] if K.PARTS[p["c"]]["asm"] == "blade" and p.get("first")]
        g = phase + PHASE
        q = np.array([(math.cos(g), 0, math.sin(g)), (0, 1, 0), (-math.sin(g), 0, math.cos(g))])
        for p in src:
            K.NODES[n].append({"p": [q @ T.flip_x(v - lo) + hi for v in p["p"][::-1]], "n": [q @ T.flip_x(v) for v in p["n"][::-1]], "uv": p["uv"][::-1], "i": p["i"], "bake": False, "c": p["c"]})
    first = K.NODES[n][before:]
    if n == "rotor_lower":
        for p in first:
            p["first"] = True
    for k in (1, 2):
        c, q = math.cos(2 * math.pi * k / 3), math.sin(2 * math.pi * k / 3)
        r = np.array([(c, 0, q), (0, 1, 0), (-q, 0, c)])
        for p in first:
            K.NODES[n].append({"p": [r @ v for v in p["p"]], "n": [r @ v for v in p["n"]], "uv": p["uv"], "i": p["i"], "bake": False, "c": p["c"]})
    # swashplate below the hub
    w = low
    turned(n, h, (0, 1, 0), [(0.110, w - 0.060), (0.330, w - 0.045), (0.340, w + 0.010), (0.110, w + 0.040)], part((90, 94, 76), [["ring_bolts", 0.12]], s="metal", density=1.1, dirt=0.3), 22)
    if n == "rotor_upper":
        asm("mast")
        turned(n, h, (0, 1, 0), [(0.095, -1.20), (0.095, -0.70), (0.120, -0.68), (0.120, -0.18)], part((110, 113, 104), s="metal", density=0.9, dirt=0.3), 16)
        turned(n, h, (0, 1, 0), [(0.080, -0.902), (0.150, -0.900), (0.165, -0.880), (0.165, -0.560), (0.150, -0.540), (0.080, -0.538)], part((184, 182, 164), [["ring_bolts", 0.10]], s="metal", density=1.1, dirt=0.3), 18)
        for k in range(3):
            a = phase + 2 * math.pi * k / 3 + 0.7
            o = v3((math.sin(a), 0, math.cos(a)))
            pipe(n, [h + o * 0.250 + up * -1.02, h + o * 0.250 + up * (w - 0.04)], 0.016, STEELP, sides=6)
            box(n, h + o * 0.200 + up * -0.72, (0.14, 0.05, 0.05), HUBP, r=rot(math.degrees(a) + 90, 0, 0))
        asm("mast_head")
        turned(n, h, (0, 1, 0), [(0.120, 0.225), (0.110, 0.330), (0.135, 0.335), (0.135, 0.400), (0.060, 0.430), (0.0, 0.432)], HUBP, 16)
        for k in range(3):
            a = phase + 2 * math.pi * k / 3 + math.pi / 3
            o = v3((math.sin(a), 0, math.cos(a)))
            pipe(n, [h + up * 0.37 + o * 0.12, h + up * 0.37 + o * 0.27, h + up * 0.16 + o * 0.27], 0.014, HUBP, sides=6)
    else:
        asm("mast")
        turned(n, h, (0, 1, 0), [(0.145, -0.42), (0.145, -0.19)], part((110, 113, 104), s="metal", density=0.9, dirt=0.3), 16)
        turned(n, h, (0, 1, 0), [(0.115, 0.20), (0.130, 0.30), (0.260, 0.330), (0.260, 0.375), (0.130, 0.395), (0.115, 0.42), (0.080, 0.422)], part((90, 94, 76), [["ring_bolts", 0.10]], s="metal", density=1.1, dirt=0.3), 20)


def blade(n, h, o, t, white):
    """Root cuff, full chord, swept tip."""
    asm("blade")
    up = v3((0, 1, 0))
    prof = [(-0.70, 0.0), (-0.45, 0.034), (-0.10, 0.062), (0.12, 0.062), (0.245, 0.038), (0.295, 0.0), (0.245, -0.030), (0.10, -0.044), (-0.20, -0.036), (-0.48, -0.016)]
    rows = ((1.08, 0.24, 1.6, 8, 0), (1.32, 0.30, 1.4, 8, 0), (1.62, 0.62, 1.1, 7.6, 0), (1.90, 1.0, 1.0, 7.2, 0), (3.40, 1.0, 0.92, 4.6, 0), (5.00, 1.0, 0.84, 1.8, 0), (6.55, 1.0, 0.76, -0.6, 0), (6.72, 1.0, 0.72, -0.9, -0.01), (R_TIP, 0.62, 0.40, -1.6, -0.20))
    rings = []
    for r, w, thick, twist, sweep in rows:
        tw = math.radians(twist)
        ct, st = t * math.cos(tw) + up * math.sin(tw), up * math.cos(tw) - t * math.sin(tw)
        p = h + o * r + t * sweep
        rings.append([p + ct * (c * CHORD * w) + st * (y * CHORD * thick) for c, y in prof])
    loft(n, rings, part((44, 45, 47), [["rotor_blade2"]], s="rubber", density=0.55, dirt=0.15, **PLAIN), smoothed=0.3)
    yaw = math.degrees(math.atan2(o[0], o[2]))
    box(n, h + o * 5.2 - t * (0.70 * CHORD + 0.028) - up * 0.01, (0.070, 0.006, 0.60), part((66, 67, 69), s="metal"), r=rot(yaw, 0, 0))


def build():
    fuselage(B)
    canopy(B)
    door("pilot_door", 1)
    for q in ("", "@glass"):
        T.twin("pilot_door" + q, 0, "cpg_door" + q)
    door_gear(B)
    cannon_bay(B)
    cannon()
    barrel_rest(B)
    T.both(nacelle, B)
    mast_fairing(B)
    wing(B)
    missiles()
    tail(B)
    gear(B)
    sight()
    fittings(B)
    hub("rotor_lower", LOWER, 1, PHASE)
    hub("rotor_upper", UPPER, -1, math.pi / 3 + PHASE)

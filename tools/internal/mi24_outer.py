"""Outside of the Mi-24VP: fuselage, canopies, doors, chin gun and sight, engine deck, stub wings with their stores, tail, landing gear, rotors. Built by model_mi24.py."""
import math

import numpy as np

import mi24_shape as S
import truck_kit as T
from ka52_outer import foil, move, slab, wheel
from mi24_shape import BASE, G, TAIL, X, Y, flat, half_grown, raw, s_at, tube
from truck_kit import K, asm, band, box, cyl, disc, grown, lathe, loft, norm, paint, pipe, rot, section, skin, v3
from ural_outer import part, turned

GREY = (190, 192, 188)
B = "body"


def hull(d=(), density=1.0, **kw):
    return paint(GREY, "flat2", list(d), density=density, body=True, **{"dirt": 0.35, **kw})


GREYP, DARKP = hull(density=0.7), part((38, 39, 41), s="metal", density=0.5, dirt=0.3)
BLACKP, STEELP = part((31, 32, 34), s="rubber", density=0.8, dirt=0.3), part((122, 123, 124), s="metal", density=0.8, dirt=0.3)
SEALP, FRAMEP = part((26, 26, 28), s="rubber", density=0.7, dirt=0.2), hull(density=0.8, dirt=0.2)
LEGP = part((150, 160, 168), [["corners", 0.022, 0.008]], s="metal", density=1.1, dirt=0.4)
CHROMEP = part((206, 208, 208), s="metal", density=1.2, dirt=0.1)
HUBP = part((92, 96, 92), s="metal", density=1.0, dirt=0.3)
GLASSP = paint((111, 149, 149), "flat", density=0.1)
OUT = S.out
F = lambda z, s: tube(s, z)
FM = lambda z, s: T.flip_x(tube(s, z))
SS = [G * k / 14 for k in range(1, 14)]


def lines(*rows):
    return [[list(map(float, flat(*p))) for p in S._dense(list(r), 0.25, False)] for r in rows]


def level(y, z0, z1, n=9):
    return [Y(z, y) for z in np.linspace(z0, z1, n)]


def hoop(z, y0=None, y1=None):
    a, b = 0.0 if y1 is None else s_at(y1, z), G if y0 is None else s_at(y0, z)
    return [(z, s) for s in np.linspace(a, b, 9)]


def frame(z0, z1, y0, y1):
    q = [Y(z0, y0), Y(z1, y0), Y(z1, y1), Y(z0, y1)]
    return q + q[:1]


def shell(n, F, z0, z1, rows, zs, holes=(), notch=(), mirror=None, doors=(), density=1.0):
    """A length of one half of the fuselage; notch: an opening over the middle plane, front end first."""
    outline = [(z0, 0.0)] + list(notch)[::-1] + [(z1, 0.0), (z1, G), (z0, G)]
    return skin(n, F, outline, hull([["joints", lines(*rows), lines(*doors)]], density=density), OUT, holes=holes, us=zs, vs=SS, mirror=mirror, uv=flat)


def fuselage(n):
    asm("nose")
    rings, base = [], [raw(s, BASE)[:2] for s in [0.0, *SS, G]]
    base += [(-x, y) for x, y in base[-2:0:-1]]
    for q in (0.0, 0.25, 0.45, 0.62, 0.76, 0.87, 0.95, 0.99):
        k = (1 - q ** 2.4) ** (1 / 2.4)
        c = 1.060 - 0.10 * q
        rings.append([v3((x * k, c + (y - 1.060) * k, BASE + 0.44 * q)) for x, y in base])
    loft(n, rings, hull([["nose_cap"]], density=1.0), smoothed=0.3, caps=(False, True))
    asm("cockpit_skin")
    zg, zp = [4.3, 4.6, 4.9, 5.2], [2.8, 3.1, 3.4, 3.7, 3.85, 3.96]
    seam_g, seam_p = [hoop(5.50, 0.60, 1.38), hoop(4.045), level(1.36, 4.05, 5.50), hoop(4.70, None, 1.36)], [hoop(2.50), hoop(3.62, None, 1.56), level(1.56, 2.50, 4.0), level(1.02, 2.50, 4.0)]
    hatches = [frame(4.86, 5.24, 0.92, 1.24)], [frame(3.70, 3.96, 1.10, 1.44), frame(2.62, 2.96, 1.12, 1.46)]
    shell(n, F, 4.020, BASE, seam_g, zg, [S.QUARTER_G, S.HATCH_G], S.FRONT_G, doors=hatches[0])
    shell(n, FM, 4.020, BASE, seam_g, zg, [S.QUARTER_G, S.PANE_G], S.FRONT_G, doors=hatches[0])
    shell(n, F, 2.450, 4.020, seam_p, zp, [S.PANE_P], S.FRONT_P, doors=hatches[1])
    shell(n, FM, 2.450, 4.020, seam_p, zp, [S.DOOR_P], S.FRONT_P, doors=hatches[1])
    asm("cabin_skin")
    shell(n, F, -0.920, 2.450, [hoop(2.30), hoop(1.80), hoop(0.20), hoop(-0.86), level(2.52, -0.9, 2.2), level(0.86, -0.9, 2.3), level(1.70, 1.72, 2.4)], [-0.5, 0.0, 0.5, 1.0, 1.5, 1.95], S.WINDOWS + [S.DOOR_C], mirror=n, doors=[frame(1.90, 2.22, 1.00, 1.44)])
    asm("mid_skin")
    shell(n, F, -3.600, -0.920, [hoop(-1.90), hoop(-2.70), hoop(-3.54), level(1.40, -3.5, -1.90), level(2.30, -3.5, -2.2)], [-1.4, -1.8, -2.2, -2.6, -3.0, -3.3], [S.WELL], mirror=n, doors=[frame(-2.62, -2.02, 1.52, 2.10), frame(-3.42, -2.84, 1.56, 2.16)])
    asm("boom")
    shell(n, F, -7.000, -3.600, [hoop(-3.66), hoop(-4.90), hoop(-6.10), hoop(-6.94), level(2.70, -6.9, -3.7)], [-4.1, -4.6, -5.2, -5.8, -6.4], mirror=n, doors=[frame(-4.70, -4.10, 1.90, 2.40)], density=0.9)
    shell(n, F, TAIL, -7.000, [hoop(-7.06), hoop(-8.30), hoop(-9.50), level(2.72, -9.5, -7.1)], [-7.6, -8.2, -8.8, -9.4, -9.9], mirror=n, density=0.9)
    T.fan(n, [raw(s, TAIL) for s in [0.0, *SS, G]] + [T.flip_x(raw(s, TAIL)) for s in SS[::-1]], DARKP, (0, 0, -1))


# ------------------------------------------------------------------ canopies

def at_(loop, d, f=lambda p: p):
    return [f(tube(s, z, d)) for z, s in loop]


def pane(n, name, loop, sides, glass="glass"):
    """Glass a little inside the skin, a painted frame round it, its seal within. sides: 1, -1 or 0 for both."""
    asm("pane_" + name)
    f, m = (T.flip_x if sides < 0 else lambda p: p), n if sides == 0 else None
    skin(glass, lambda z, s: f(tube(s, z, 0.010)), grown(loop, 0.012), GLASSP, OUT, us=[2.9, 3.2, 4.3, 4.6, 5.0], vs=SS[:9], mirror=glass if sides == 0 else None)
    inner = S.shrunk(loop, 0.86) if name == "quarter_g" else grown(loop, -0.016)
    mid = sum(at_(inner, 0, f)) / len(inner)
    band(n, at_(loop, -0.005, f), at_(inner, -0.004, f), SEALP, m, True, out=OUT)
    band(n, at_(inner, -0.004, f), at_(inner, 0.064, f), SEALP, m, True, out=lambda p: mid - p)
    band(n, at_(grown(loop, 0.034), 0.001, f), at_(loop, -0.005, f), FRAMEP, m, True, out=OUT)


def windscreen(n, name, loop):
    """The front pane, over the middle plane."""
    asm("pane_" + name)
    skin("glass", lambda z, s: tube(s, z, 0.010), half_grown(loop, 0.012), GLASSP, OUT, us=[3.7, 5.2], vs=SS[:5], mirror="glass")
    inner, outer = half_grown(loop, -0.016), half_grown(loop, 0.034)
    mid = v3((0, *(sum(at_(inner, 0)) / len(inner))[1:]))
    band(n, at_(loop, -0.008), at_(inner, -0.004), SEALP, n, out=OUT)
    band(n, at_(inner, -0.004), at_(inner, 0.064), SEALP, n, out=lambda p: mid - p)
    band(n, at_(outer, 0.001), at_(loop, -0.008), FRAMEP, n, out=OUT)


def reveal(n, name, loop, side, inward=-0.030):
    """Frame of a door opening: jamb, rebate, second jamb."""
    asm("frame_" + name)
    f, m = (T.flip_x if side < 0 else lambda p: p), n if side == 0 else None
    mid = sum(at_(loop, 0, f)) / len(loop)
    lip = grown(loop, inward)
    band(n, at_(loop, 0.0, f), at_(loop, 0.036, f), SEALP, m, True, out=lambda p: mid - p)
    band(n, at_(loop, 0.036, f), at_(lip, 0.036, f), SEALP, m, True, out=OUT)
    band(n, at_(lip, 0.036, f), at_(lip, 0.064, f), SEALP, m, True, out=lambda p: mid - p)


def leaf(name, side, loop, hole, lining, deco="door_skin", zs=(), glass=None):
    """A door: outer skin, edge, lining, its panes."""
    asm(name)
    f = T.flip_x if side < 0 else lambda p: p
    q, holes = grown(loop, -0.007), hole or []
    P = lambda d: (lambda z, s: f(tube(s, z, d)))
    skin(name, P(0.0), q, hull([[deco]], density=1.0), OUT, holes=holes, us=zs, vs=SS[:12], uv=flat)
    skin(name, P(0.034), q, lining, lambda p: -OUT(p), holes=holes, us=zs, vs=SS[:12], uv=flat)
    mid = sum(at_(q, 0, f)) / len(q)
    band(name, at_(q, 0.0, f), at_(q, 0.034, f), SEALP, None, True, out=lambda p: p - mid)
    for h in holes:
        inner = grown(h, -0.016)
        c = sum(at_(inner, 0, f)) / len(inner)
        band(name, at_(h, 0.0, f), at_(inner, -0.004, f), SEALP, None, True, out=OUT)
        band(name, at_(h, 0.034, f), at_(inner, 0.038, f), SEALP, None, True, out=lambda p: -OUT(p))
        band(name, at_(inner, -0.004, f), at_(inner, 0.038, f), SEALP, None, True, out=lambda p: c - p)
        skin(name + "@glass", P(0.012), grown(h, 0.010), GLASSP, OUT, us=zs, vs=SS[:9])


QUILT = part((44, 45, 47), [["quilt", 0.085]], s="canvas", density=0.9, dirt=0.1)
LININGP = part((138, 160, 170), [["cabin_leaf"]], s="paint", density=1.0, dirt=0.4)
HANDLES = {}


def handle(name, side, a, b, d, spec):
    f = T.flip_x if side < 0 else lambda p: p
    H = lambda q, d: f(tube(s_at(q[1], q[0]), q[0], d))
    k = math.copysign(0.032, d - 0.02)
    pipe(name, [H(a, d), H(a, d + k), H(b, d + k), H(b, d)], 0.009, spec, sides=6)
    return ((H(a, d + k) + H(b, d + k)) / 2).tolist()


RED = part((178, 44, 34), s="paint", density=1.4, dirt=0.1)


def doors(n):
    windscreen(n, "front_g", S.FRONT_G)
    pane(n, "quarter_g", S.QUARTER_G, 0)
    pane(n, "side_g", S.PANE_G, -1)
    windscreen(n, "front_p", S.FRONT_P)
    pane(n, "side_p", S.PANE_P, 1)
    for i, w in enumerate(S.WINDOWS):
        pane(n, "cabin_%d" % i, w, 0)
    reveal(n, "gunner", S.HATCH_G, 1)
    reveal(n, "pilot", S.DOOR_P, -1)
    reveal(n, "cabin", S.DOOR_C, 0, -0.026)
    leaf("gunner_canopy", 1, S.HATCH_G, [S.PANE_G], QUILT, zs=[4.3, 4.6])
    HANDLES["gunner_canopy"] = handle("gunner_canopy", 1, (4.58, 1.513), (4.42, 1.513), 0.0, BLACKP)
    HANDLES["gunner_canopy_in"] = handle("gunner_canopy", 1, (4.58, 1.515), (4.42, 1.515), 0.034, RED)
    leaf("pilot_door", -1, S.DOOR_P, [S.PANE_P], QUILT, zs=[2.9, 3.1, 3.3])
    HANDLES["pilot_door"] = handle("pilot_door", -1, (2.98, 1.800), (2.82, 1.800), 0.0, BLACKP)
    HANDLES["pilot_door_in"] = handle("pilot_door", -1, (3.02, 1.800), (2.80, 1.800), 0.034, RED)
    leaf("cabin_door_l", 1, S.UPPER, S.DOOR_WINDOWS, LININGP, zs=[0.68, 1.0, 1.32])
    HANDLES["cabin_door"] = handle("cabin_door_l", 1, (1.08, 1.740), (0.92, 1.740), 0.0, BLACKP)
    HANDLES["cabin_door_in"] = handle("cabin_door_l", 1, (1.10, 1.740), (0.90, 1.740), 0.034, RED)
    lap = [(0.375, S.SPLIT - 0.022), (1.625, S.SPLIT - 0.022), (1.625, S.SPLIT + 0.022), (0.375, S.SPLIT + 0.022)]
    skin("cabin_door_l", lambda z, y: tube(s_at(y, z), z, 0.037), lap, SEALP, OUT, us=[0.68, 1.0, 1.32], both=True)
    leaf("cabin_step_l", 1, S.LOWER, None, LININGP, zs=[0.68, 1.0, 1.32])
    for y, w in ((1.420, 0.90), (1.160, 0.96)):              # treads, flat once the leaf is down
        a = tube(s_at(y, 1.0), 1.0, 0.034)
        box("cabin_step_l", a - (0.030, 0, 0), (0.060, 0.030, w), part((96, 104, 106), [["treadplate"]], s="metal", density=1.4, dirt=0.5))
    for z in (0.52, 1.48):
        pipe("cabin_step_l", [tube(s_at(y, z), z, 0.050) for y in (0.98, 1.30, 1.58)], 0.012, STEELP, sides=6)
    for q in ("", "@glass"):
        T.twin("cabin_door_l" + q, 0, "cabin_door_r" + q)
    T.twin("cabin_step_l", 0, "cabin_step_r")

    def hinges(n):
        asm("hinges")
        for z in (0.55, 1.45):
            for y in (S.DOOR_Y[1] + 0.012, S.DOOR_Y[0] - 0.012):
                p = tube(s_at(y, z), z, -0.010)
                cyl(n, p - (0, 0, 0.07), p + (0, 0, 0.07), 0.014, BLACKP, n=8)
    T.both(hinges, n)
    for z in (4.22, 4.78):
        p = tube(S.s_x(0.070, z), z, -0.010)
        cyl(n, p - (0, 0, 0.06), p + (0, 0, 0.06), 0.015, BLACKP, n=8)
    for y in (1.80, 2.10):
        z = float(np.interp(y, (1.66, 2.22), (3.590, 3.540))) + 0.014
        p = T.flip_x(tube(s_at(y, z), z, -0.010))
        cyl(n, p - (0, 0.05, 0), p + (0, 0.05, 0), 0.015, BLACKP, n=8)
    asm("wipers")
    for z0, z1 in ((5.525, 5.13), (3.955, 3.66)):
        a, b = tube(S.s_x(0.10, z0), z0, -0.020), tube(S.s_x(0.13, z1), z1, -0.006)
        cyl(n, a - (0, 0.03, 0), a + (0, 0.015, 0), 0.022, BLACKP, n=10)
        pipe(n, [a, (a + b) / 2 + norm(OUT(a)) * 0.018, b], 0.006, BLACKP, sides=5)
        pipe(n, [tube(S.s_x(0.13, z), z, -0.002) for z in np.linspace(z0 - 0.10, z1 - 0.02, 4)], 0.007, BLACKP, sides=5)


# ------------------------------------------------------------------ chin

GUN, MUZZLE = (0.0, 0.560, 5.250), 6.300
SIGHT = (0.0, 0.800, 6.450)


def chin(n):
    asm("gun_mount")
    y = S.sec(GUN[2])[1]
    c = v3((0, 0, GUN[2]))
    turned(n, c, (0, 1, 0), [(0.245, y - 0.040), (0.262, y - 0.028), (0.262, y + 0.16)], part((88, 92, 94), [["ring_bolts", 0.08]], s="metal", density=1.0, dirt=0.3), 24)
    disc(n, c + (0, y - 0.040, 0), (0, -1, 0), 0.246, DARKP, 24)
    met, dark = part((66, 68, 70), [["corners", 0.020, 0.007]], s="metal", density=1.4, dirt=0.2), part((44, 45, 47), [["barrel"]], s="metal", density=1.3, dirt=0.2)
    asm("gun")
    turned("gun", c, (0, 1, 0), [(0.150, 0.420), (0.205, 0.440), (0.222, 0.500), (0.222, y - 0.042)], hull([["ring_bolts", 0.10]], density=1.1), 24)
    disc("gun", c + (0, 0.420, 0), (0, -1, 0), 0.151, met, 24)
    for s in (1, -1):
        slab("gun", [(5.12, 0.630), (5.52, 0.630), (5.56, 0.560), (5.50, 0.490), (5.12, 0.470)], s * 0.125 - 0.012, s * 0.125 + 0.012, met, met)
    x, y, z = GUN
    box("gun_up", (0, y, z + 0.17), (0.190, 0.130, 0.520), met, ch=0.03)
    box("gun_up", (0, y + 0.004, z + 0.50), (0.130, 0.084, 0.200), met)
    for s in (1, -1):
        turned("gun_up", (s * 0.034, y, 0), (0, 0, 1), [(0.027, z + 0.56), (0.025, 5.980), (0.019, 6.000), (0.019, 6.180), (0.030, 6.190), (0.030, 6.290), (0.026, MUZZLE), (0.013, MUZZLE), (0.012, MUZZLE - 0.10)], dark, 12)
        disc("gun_up", (s * 0.034, y, MUZZLE - 0.08), (0, 0, 1), 0.013, part((10, 10, 10), s="rubber", density=0.6), 10)
    box("gun_up", (0, y, 5.940), (0.120, 0.050, 0.034), met)
    asm("chin_pods")
    # command link pod to port, stabilised sight housing to starboard
    for s, w, z0, z1, h in ((1, 0.27, 4.30, 5.08, 0.30), (-1, 0.33, 4.16, 5.06, 0.36)):
        x = s * 0.400
        at = lambda q, a, b: section((x, S.sec(z0 + (z1 - z0) / 2)[1] + 0.075 - h / 2, q), (1, 0, 0), (0, 1, 0), a, b, min(a, b) * 0.36, 4)
        loft(n, [at(z0 - 0.28, w * 0.30, h * 0.40), at(z0, w * 0.86, h * 0.92), at(z0 + 0.2, w, h), at(z1 - 0.16, w, h), at(z1, w * 0.88, h * 0.86)], hull([["pod"]], density=1.0), smoothed=0.4)
        cy = S.sec(z0 + (z1 - z0) / 2)[1] + 0.075 - h / 2
        if s < 0:
            box(n, (x, cy, z1 + 0.004), (w * 0.62, h * 0.62, 0.020), part((40, 56, 66), [["glint"]], s="glass", density=2.2, dirt=0.05))
        else:
            turned(n, (x, cy, z1), (0, 0, 1), [(w * 0.40, -0.02), (w * 0.40, 0.03), (w * 0.33, 0.10), (w * 0.18, 0.15), (0.0, 0.165)], part((206, 206, 196), s="paint", density=1.2, dirt=0.2), 20)
    asm("search_light")
    y = S.sec(3.86)[1]
    turned(n, (0.26, 0, 3.86), (0, -1, 0), [(0.085, -y - 0.06), (0.085, -y + 0.03), (0.070, -y + 0.045)], part((88, 92, 94), s="metal", density=1.2), 18)
    disc(n, (0.26, y - 0.040, 3.86), (0, -1, 0), 0.071, part((214, 216, 206), [["headlamp", 0.07]], s="glass", density=2.4, dirt=0.1, noedge=True), 18)


# ------------------------------------------------------------------ engine deck

def deck(n):
    NX, NY = 0.370, 3.075

    def engine(n):
        asm("cowl")
        rows = [(2.360, NX, NY, 0.300, 0.300), (2.350, NX, NY, 0.335, 0.335), (2.260, NX, NY, 0.362, 0.365), (1.600, 0.385, 3.065, 0.395, 0.395), (0.900, 0.405, 3.060, 0.425, 0.420), (-0.500, 0.405, 3.045, 0.425, 0.420),
                (-1.400, 0.360, 3.010, 0.400, 0.380), (-2.300, 0.260, 2.990, 0.330, 0.330), (-3.100, 0.140, 2.980, 0.230, 0.255), (-3.500, 0.080, 2.980, 0.140, 0.200)]
        e = 0.80
        rings = [[v3((cx + a * math.copysign(abs(math.sin(t)) ** e, math.sin(t)), cy + b * math.copysign(abs(math.cos(t)) ** e, math.cos(t)), z)) for t in np.linspace(0, 2 * math.pi, 25)[:-1]] for z, cx, cy, a, b in rows]
        for q in (q for ring in rings for q in ring):          # nothing of it below the cabin's lining
            if abs(q[0]) < 0.88:
                q[1] = max(q[1], tube(S.s_x(abs(q[0]), q[2]), q[2], 0.030)[1])
        loft(n, rings, hull([["cowl"]], density=0.95), smoothed=0.4, caps=(False, True))
        asm("intake")
        c = v3((NX, NY, 0))
        loft(n, [rings[0], [c + (0.285 * math.sin(t), 0.285 * math.cos(t), 2.330) for t in np.linspace(0, 2 * math.pi, 25)[:-1]]], DARKP, smoothed=0.4, caps=(False, False), out=lambda p: (0, 0, 1))
        lathe(n, c, (0, 0, 1), [(0.285, 2.330), (0.280, 2.140)], DARKP, 24, flip=True)
        disc(n, c + (0, 0, 2.140), (0, 0, 1), 0.282, part((18, 18, 19), [["radial", 0, 0, 0.25, 18]], s="metal", density=0.8), 24)
        r = 0.255                                            # dust separator
        ball = [(r * math.cos(t), 2.470 + r * math.sin(t)) for t in np.linspace(math.pi / 2, -1.15, 11)]
        lathe(n, c, (0, 0, 1), ball + [(0.085, 2.180), (0.085, 2.140)], hull([["dome"]], density=1.0), 24)
        pipe(n, [c + (0.17, 0.10, 2.36), c + (0.30, 0.17, 2.27), c + (0.43, 0.20, 2.16)], 0.034, HUBP, sides=9)
        for t in (0.6, 2.2, 3.9, 5.5):
            a = v3((math.sin(t), math.cos(t), 0))
            box(n, c + a * 0.262 + (0, 0, 2.27), (0.030, 0.030, 0.10), BLACKP)
        asm("exhaust")
        e, d = v3((0.965, 3.052, 0.405)), norm(v3((1, -0.05, -0.16)))
        up = norm(v3((0, 1, 0)) - d * d[1])
        fw = np.cross(d, up)
        oval = lambda q, a, b: [e + d * q + fw * (a * math.sin(t)) + up * (b * math.cos(t)) for t in np.linspace(0, 2 * math.pi, 25)[:-1]]
        loft(n, [oval(-0.32, 0.285, 0.345), oval(-0.01, 0.275, 0.335), oval(0.020, 0.262, 0.322)], part((104, 92, 82), [["scorched_rim"]], s="metal", density=1.2, dirt=0.2), smoothed=0.4, caps=(False, False))
        loft(n, [oval(0.020, 0.262, 0.322), oval(0.010, 0.246, 0.306), oval(-0.105, 0.228, 0.286)], part((34, 31, 29), s="metal", density=0.8), smoothed=0.4, caps=(False, False), out=lambda p: e - p)
        T.fan(n, oval(-0.100, 0.230, 0.288), part((15, 14, 14), s="rubber", density=0.5), d)
        asm("cowl_fittings")
        for z in (1.36, -0.72):
            box(n, (0.808 if z > 0 else 0.818, 3.02, z), (0.020, 0.190, 0.220), part((78, 82, 82), [["slats", 6]], s="metal", density=1.6, dirt=0.3))
        pipe(n, [(0.70, 3.33, 1.10), (0.74, 3.37, 1.10), (0.74, 3.37, 0.70), (0.70, 3.33, 0.70)], 0.010, BLACKP, sides=6)
    T.both(engine, n)
    asm("spine")
    P = lambda z, w, y0, y1: section((0, (y0 + y1) / 2, z), (1, 0, 0), (0, 1, 0), 2 * w, y1 - y0, min(w, (y1 - y0) / 2) * 0.62, 4)
    loft(n, [P(1.780, 0.200, 3.240, 3.640), P(1.760, 0.240, 3.210, 3.690), P(1.400, 0.330, 3.060, 3.800), P(0.800, 0.500, 2.980, 3.870), P(-0.600, 0.520, 2.960, 3.870), P(-1.400, 0.460, 2.940, 3.780), P(-2.200, 0.350, 2.930, 3.600), P(-3.000, 0.230, 2.920, 3.390), P(-3.800, 0.110, 2.910, 3.215)],
         hull([["spine"]], density=0.95), smoothed=0.4, caps=(False, True))
    c = v3((0, 3.450, 1.780))                                # oil cooler's fan
    oval = lambda z, a, b: [c + (a * math.sin(t), b * math.cos(t), z) for t in np.linspace(0, 2 * math.pi, 21)[:-1]]
    T.fan(n, P(1.779, 0.200, 3.240, 3.640), GREYP, (0, 0, 1))
    loft(n, [oval(-0.06, 0.182, 0.182), oval(0.030, 0.176, 0.176), oval(0.036, 0.160, 0.160)], GREYP, smoothed=0.4, caps=(False, False))
    loft(n, [oval(0.036, 0.160, 0.160), oval(0.008, 0.160, 0.160)], DARKP, smoothed=0.4, caps=(False, False), out=lambda p: c - p)
    disc(n, c + (0, 0, 0.010), (0, 0, 1), 0.164, part((22, 23, 24), [["radial", 0, 0, 0.15, 14]], s="metal", density=1.4), 20)
    asm("mast_base")
    turned(n, (0, 0, 0), (0, 1, 0), [(0.330, 3.850), (0.320, 3.905), (0.215, 3.930), (0.190, 4.020), (0.100, 4.022)], part((92, 96, 92), [["ring_bolts", 0.10]], s="metal", density=1.2, dirt=0.3), 22)
    asm("jammer")                                            # infrared jammer behind the mast
    turned(n, (0, 0, -2.560), (0, 1, 0), [(0.120, 3.460), (0.120, 3.570), (0.150, 3.580), (0.150, 3.640), (0.128, 3.650), (0.128, 3.830), (0.150, 3.840), (0.150, 3.870), (0.0, 3.880)], part((104, 108, 104), [["jammer"]], s="metal", density=1.4, dirt=0.2), 18)
    asm("beacon")
    turned(n, (0, 0, -3.72), (0, 1, 0), [(0.052, 3.19), (0.052, 3.25), (0.040, 3.31), (0.0, 3.33)], part((176, 44, 34), s="glass", density=2.0, dirt=0.05), 12)


# ------------------------------------------------------------------ wings and stores

TILT = math.radians(16.0)
WING = [(0.800, -0.430, 1.720, 2.330, 0.105), (1.650, -0.500, 1.500, 2.160, 0.088), (2.450, -0.565, 1.290, 2.000, 0.070), (3.230, -0.630, 1.090, 1.840, 0.054)]
_wing = lambda k: (lambda x: float(np.interp(x, [q[0] for q in WING], [q[k] for q in WING])))
PODS, POD_Z, POD_R = [(2.450, 1.340), (1.650, 1.470)], (-2.020, -0.200), 0.262
TUBE_R, TUBES, TUBE_Z = 0.078, [(3.345, 1.150), (3.145, 1.150)], (-2.080, -0.140)


def wing(n):
    asm("wing")
    rings = []
    for x, le, c, y, th in WING:
        mid = le - c / 2
        rings.append([v3((x, y + (a - c / 2) * math.sin(TILT) + b * math.cos(TILT), mid + (a - c / 2) * math.cos(TILT) - b * math.sin(TILT))) for a, b in foil(c, 0, th)])
    loft(n, rings, hull([["wing"]], density=0.95), smoothed=0.4, caps=(False, True), mirror=n)

    def fittings(n):
        asm("wing_root")
        T.fan(n, [(0.945, 1.88 + 0.98 * (z + 2.18) / 1.95 + o, z) for z, o in ((-2.24, 0.02), (-0.30, 0.02), (-0.30, 0.18), (-1.10, 0.14), (-2.24, 0.08))], GREYP, (1, 0, 0))
        asm("wing_tip")
        slab(n, [(-0.700, 2.000), (-0.880, 2.050), (-1.700, 1.780), (-1.780, 1.660), (-1.620, 1.200), (-0.760, 1.200), (-0.640, 1.320)], 3.215, 3.275, hull([["endplate"]], density=1.0), GREYP, 0.03)
        box(n, (3.245, 1.205, -1.130), (0.330, 0.050, 0.900), part((104, 108, 108), [["corners", 0.022, 0.007]], s="metal", density=1.0, dirt=0.3))
        cyl(n, (3.270, 1.900, -0.98), (3.312, 1.895, -0.98), 0.030, part((160, 40, 34), s="glass", density=2.0, dirt=0.1), n=12, r1=0.018)
        asm("pylons")
        for x, py in PODS:
            top, bot = _wing(3)(x), py + POD_R + 0.02
            prof = [(-0.55, top + 0.02), (-0.62, bot), (-1.72, bot), (-1.86, top - 0.16)]
            for o in (1, -1):
                T.fan(n, [(x + o * 0.045, y, z) for z, y in prof], hull([["corners", 0.05, 0.010]], density=0.9), (o, 0, 0))
            band(n, [(x + 0.045, y, z) for z, y in prof], [(x - 0.045, y, z) for z, y in prof], GREYP, closed=True, out=lambda p: (0, p[1] - top + 0.1, p[2] + 1.2), smoothed=False)
            for z in (-0.86, -1.46):
                box(n, (x, bot - 0.02, z), (0.150, 0.050, 0.070), STEELP)
        rockets(n)
        launcher(n)
    T.both(fittings, n)


def rockets(n):
    """B-8V20 pods: twenty tubes behind a flat face, long tail cone."""
    asm("rocket_pod")
    (x, y), (z0, z1), r = PODS[0], POD_Z, POD_R
    before = len(K.NODES[n])
    turned(n, (x, y, 0), (0, 0, 1), [(0.100, z0), (0.170, z0 + 0.12), (r - 0.02, z0 + 0.42), (r, z0 + 0.52), (r, z1 - 0.10), (r - 0.018, z1 - 0.02), (r - 0.030, z1)], part((136, 142, 140), [["pod_bands"]], s="metal", density=0.9, dirt=0.4), 22)
    disc(n, (x, y, z1), (0, 0, 1), r - 0.030, part((96, 100, 100), [["tubes20", r - 0.030]], s="metal", density=1.8, dirt=0.2), 22)
    disc(n, (x, y, z0), (0, 0, -1), 0.101, part((30, 30, 31), s="metal", density=1.0), 18)
    move(n, ((x, y), before, len(K.NODES[n])), PODS[1])


def launcher(n):
    asm("shturm_tubes")
    first = None
    for x, y in TUBES:
        before = len(K.NODES[n])
        if first is None:
            z0, z1 = TUBE_Z
            turned(n, (x, y, 0), (0, 0, 1), [(0.050, z0), (0.074, z0 + 0.012), (TUBE_R, z0 + 0.03), (TUBE_R, z1 - 0.10), (TUBE_R + 0.008, z1 - 0.095), (TUBE_R + 0.008, z1 - 0.015), (TUBE_R, z1), (0.066, z1)], part((104, 112, 82), [["tube_bands"]], s="metal", density=0.9, dirt=0.4), 18)
            lathe(n, (x, y, 0), (0, 0, 1), [(0.066, z1), (0.066, z1 - 0.45)], part((30, 31, 32), s="metal", density=0.7), 18, flip=True)
            disc(n, (x, y, z1 - 0.45), (0, 0, 1), 0.067, part((14, 14, 15), s="rubber", density=0.5), 18)
            disc(n, (x, y, z0), (0, 0, -1), 0.051, part((40, 41, 42), [["radial", 0, 0, 0.045, 8]], s="metal", density=1.6), 18)
            first = ((x, y), before, len(K.NODES[n]))
        else:
            move(n, first, (x, y))
    for z in (-1.42, -0.82):
        box(n, (3.245, 1.170, z), (0.360, 0.040, 0.060), STEELP)


def rounds():
    """Closing caps of the loaded tubes."""
    asm("shturm")
    at = None
    for i, (x, y) in enumerate(TUBES):
        for j, s in enumerate((1, -1)):
            c, name = v3((s * x, y, 0)), "missile%d" % (2 * i + j)
            if at is None:
                z1 = TUBE_Z[1]
                turned(name, c, (0, 0, 1), [(0.0665, z1 - 0.20), (0.0665, z1 + 0.010), (0.056, z1 + 0.026), (0.0, z1 + 0.032)], part((178, 180, 176), [["cap_rings"]], s="metal", density=1.6, dirt=0.3), 18)
                at = c
            else:
                K.NODES[name] = [{**p, "p": [q - at + c for q in p["p"]], "bake": False} for p in K.NODES["missile0"]]


# ------------------------------------------------------------------ tail

def tail(n):
    asm("fin")
    rings = []
    for y, le, te, th in ((2.350, -8.70, -10.20, 0.075), (2.620, -8.90, -10.62, 0.105), (3.000, -9.20, -10.92, 0.112), (3.400, -9.52, -11.20, 0.104), (3.830, -10.02, -11.50, 0.094), (4.300, -10.58, -11.84, 0.082), (4.700, -11.06, -12.10, 0.070), (4.800, -11.24, -12.12, 0.040)):
        rings.append([v3((b, y, te + a)) for a, b in foil(le - te, 0, th)])
    loft(n, rings, hull([["fin"]], density=0.95), smoothed=0.4, caps=(False, True))
    cyl(n, (0, 4.780, -12.06), (0, 4.780, -12.15), 0.024, part((214, 212, 200), s="glass", density=2.0, dirt=0.1), n=10)
    asm("tail_gearbox")
    c = v3((0, TAIL_HUB[1], TAIL_HUB[2]))
    turned(n, c, (1, 0, 0), [(0.0, 0.018), (0.200, 0.02), (0.190, 0.14), (0.125, 0.24), (0.110, 0.40), (0.0, 0.402)], hull([["ring_bolts", 0.08]], density=1.0), 20)
    slab(n, [(-10.52, 3.88), (-10.62, 3.94), (-11.20, 4.40), (-11.14, 4.30)], -0.010, 0.010, GREYP, GREYP)

    def side(n):
        asm("stabiliser")
        rings = [[v3((x, 2.690 + b, te + a)) for a, b in foil(le - te, 0, th)] for x, le, te, th in ((0.10, -8.62, -9.62, 0.066), (1.620, -8.82, -9.44, 0.040))]
        loft(n, rings, hull([["stabiliser"]], density=0.95), smoothed=0.4, caps=(False, True))
        asm("tail_bumper")
        pipe(n, [(0.055, 2.30, -9.78), (0.0, 1.62, -10.02)], 0.026, LEGP, sides=8)
        asm("flares")
        q = s_at(2.02, -4.96)
        c, m = tube(q, -4.96), norm(tube(q, -4.96, -0.05) - tube(q, -4.96, 0.05))
        z = norm(v3((0, 0, 1)) - m * m[2])
        R = np.column_stack([np.cross(m, z), m, z])
        for k in (0.34, -0.02, -0.38):
            box(n, c + R[:, 1] * 0.030 + R[:, 2] * k, (0.240, 0.100, 0.320), part((84, 88, 88), s="metal", density=1.0), r=R, faces={"+y": part((84, 88, 88), [["flare_cells", 6, 8]], s="metal", density=1.8, dirt=0.3)}, skip=("-y",))
    T.both(side, n)
    pipe(n, [(0, 2.28, -9.50), (0, 1.62, -10.02)], 0.020, LEGP, sides=8)
    disc(n, (0, 1.605, -10.02), (0, -1, 0), 0.075, STEELP, 14)
    disc(n, (0, 1.607, -10.02), (0, 1, 0), 0.075, STEELP, 14)
    asm("aerials")
    for z, h in ((-4.60, 0.32), (-6.20, 0.26)):
        y = S.sec(z)[0] - 0.02
        slab(n, [(z, y), (z - 0.14, y + h), (z - 0.26, y + h), (z - 0.32, y)], -0.012, 0.012, GREYP, GREYP)
    for z in (-5.60, -7.60):
        y = S.sec(z)[1]
        slab(n, [(z, y + 0.05), (z - 0.06, y - 0.17), (z - 0.18, y - 0.17), (z - 0.24, y + 0.07)], -0.010, 0.010, GREYP, GREYP)
    p = v3((0.16, 3.14, -5.20))
    pipe(n, [p, p + (0.02, 0.62, -0.20)], 0.008, BLACKP, sides=5)
    a, b = v3((0.0, 3.17, -7.20)), v3((0.0, 3.98, -10.24))
    pipe(n, [(0.0, S.sec(-7.2)[0] - 0.02, -7.2), a + (0, 0.05, 0), b], 0.005, BLACKP, sides=4)


# ------------------------------------------------------------------ landing gear

MAIN, MAIN_PIVOT = (1.520, 0.360, -1.400), (0.420, 1.020, -1.400)
NOSE, NOSE_PIVOT = (0.140, 0.240, 3.100), (0.0, 1.000, 3.620)
DOOR_HINGE, DOOR_OPEN = tuple(tube(s_at(1.250, -1.400), -1.400)), 96.0


def gear(n):
    asm("wells")
    dark = part((52, 58, 60), [["well_wall"]], s="metal", density=0.7, dirt=0.5)

    def well(n):
        deep = lambda z, s: tube(s, z, 0.0) * (0.35, 0, 0) + (0.12, 1.02 + 0.45 * (tube(s, z)[1] - 1.02) + 0.10, z)
        T.rim(n, F, S.WELL, deep, dark, OUT, facing=-1)
        skin(n, deep, S.WELL, dark, (1, -0.6, 0), us=[-1.4], vs=SS)
    T.both(well, n)
    for z0, z1 in ((2.560, 3.660),):
        zs = np.linspace(z0, z1, 6)
        P = lambda e: [v3((e, S.sec(z)[1] - 0.004, z)) for z in zs]
        band(n, P(0.215), P(-0.215), dark, out=(0, -1, 0), smoothed=False)
        for s in (1, -1):
            band(n, P(s * 0.215), [q - (0, 0.150, 0) for q in P(s * 0.235)], GREYP, out=(s, 0, 0))
            band(n, P(s * 0.213), [q - (0, 0.150, 0) for q in P(s * 0.233)], dark, out=(-s, 0, 0))
    asm("main_gear")
    p, w = v3(MAIN_PIVOT), v3(MAIN)
    g, axle = "gear_l_fold", w - (0.150, 0, 0)
    d = norm(axle - p)
    knee = p + d * 0.62
    pipe(g, [p, knee], 0.062, LEGP, sides=12)
    pipe(g, [knee, axle], 0.040, CHROMEP, sides=12)
    cyl(g, knee - d * 0.05, knee + d * 0.02, 0.074, LEGP, n=14)
    box(g, axle, (0.100, 0.120, 0.120), LEGP)
    cyl(g, axle, w + (0.06, 0, 0), 0.040, STEELP, n=12)
    for z in (0.22, -0.22):
        pipe(g, [p + (0.02, 0.0, z), knee + (0, 0, z * 0.2)], 0.028, LEGP, sides=8)
    pipe(g, [p + (0.05, -0.02, 0.05), knee + (0, -0.075, 0.05), axle + (0, -0.02, 0.07)], 0.010, BLACKP, sides=5)
    wheel("gear_l_fold_wheel0", MAIN, MAIN[1], 0.260)
    T.twin(g, 0, "gear_r_fold")
    T.twin("gear_l_fold_wheel0", 0, "gear_r_fold_wheel0")
    asm("gear_door")
    P = lambda k: (lambda z, s: tube(s, z, k))
    q, name = grown(S.WELL, -0.008), "gear_door_l"
    skin(name, P(0.0), q, hull([["door_skin"]], density=1.0), OUT, us=[-1.4], vs=SS, uv=flat)
    skin(name, P(0.026), q, LININGP, lambda p: -OUT(p), us=[-1.4], vs=SS, uv=flat)
    mid = sum(at_(q, 0)) / len(q)
    band(name, at_(q, 0.0), at_(q, 0.026), GREYP, None, True, out=lambda p: p - mid)
    h, r = v3(DOOR_HINGE), rot(0, 0, DOOR_OPEN)
    for f in K.NODES[name]:                                   # it rests open; the clip shuts it
        f["p"], f["n"] = [r @ (v - h) + h for v in f["p"]], [r @ v for v in f["n"]]
    T.twin(name, 0, "gear_door_r")
    asm("nose_gear")
    g, p, w = "gear_nose", v3(NOSE_PIVOT), v3((0, NOSE[1], NOSE[2]))
    d = norm(w + (0, 0.16, 0.06) - p)
    pipe(g, [p, p + d * 0.42], 0.052, LEGP, sides=12)
    pipe(g, [p + d * 0.42, w + (0, 0.16, 0.06)], 0.036, CHROMEP, sides=12)
    pipe(g, [w + (0, 0.17, 0.08), w + (0, 0.10, 0.03), w], 0.034, LEGP, sides=8)
    pipe(g, [p + d * 0.36 + (0, 0, 0.05), p + d * 0.54 + (0, -0.02, 0.13), w + (0, 0.13, 0.06)], 0.014, STEELP, sides=6)
    cyl(g, w - (0.16, 0, 0), w + (0.16, 0, 0), 0.026, STEELP, n=10)
    wheel("gear_nose_wheel0", NOSE, NOSE[1], 0.150)
    T.twin("gear_nose_wheel0", 0, "gear_nose_wheel1")


# ------------------------------------------------------------------ fittings

def fittings(n):
    asm("air_data")                                          # boom beside the gunner's canopy, to starboard
    p = T.flip_x(tube(s_at(1.90, 4.02), 4.02))
    e = p + (-0.16, 0.10, 0.72)
    pipe(n, [p + (0.03, -0.02, -0.10), p + (-0.07, 0.03, 0.18), e], 0.026, GREYP, sides=10)
    pipe(n, [e, e + (-0.02, 0.015, 0.34)], 0.014, STEELP, sides=8)
    for a, b in (((0.0, 0.10, 0), (0, 0, 0)), ((0.09, 0.0, 0), (0, 0, 0))):
        slab(n, [(e[2] + 0.16, e[1] - a[1]), (e[2] + 0.20, e[1] - a[1]), (e[2] + 0.20, e[1] + a[1] + 0.01), (e[2] + 0.13, e[1] + a[1] + 0.01)], e[0] - 0.006 - a[0], e[0] + 0.006 + a[0], RED, RED)
    asm("belly")
    for z, w, l in ((1.70, 0.60, 0.90), (0.45, 0.60, 0.90), (-2.35, 0.50, 0.70)):
        y = S.sec(z)[1]
        fall = math.degrees(math.atan((S.sec(z - 0.2)[1] - S.sec(z + 0.2)[1]) / 0.4))
        box(n, (0, y - 0.004, z), (w, 0.014, l), hull([["edgebolts", 0.03, 0.10, 0.006]], density=0.8), r=rot(0, fall, 0))
    asm("cargo_hook")
    y = S.sec(-0.35)[1]
    box(n, (0, y - 0.03, -0.35), (0.16, 0.06, 0.20), DARKP)
    pipe(n, [(0, y - 0.05, -0.35), (0, y - 0.11, -0.35), (0, y - 0.14, -0.39), (0, y - 0.11, -0.43), (0, y - 0.08, -0.41)], 0.013, STEELP, sides=7)

    def pair(n):
        asm("steps")
        for z in (3.02, 4.50):
            a, b = tube(s_at(1.20, z), z), tube(s_at(0.98, z), z)
            pipe(n, [a - (0.01, 0, 0), a + (0.09, 0, 0), a + (0.09, -0.09, 0)], 0.011, BLACKP, sides=6)
            q = b + (0.07, -0.02, 0)
            pipe(n, [b - (0.01, 0, 0.09), q - (0, 0, 0.09), q + (0, 0, 0.09), b + (-0.01, 0, 0.09)], 0.012, BLACKP, sides=6)
        asm("sensors")
        c = tube(s_at(1.22, 3.88), 3.88)
        turned(n, c, (1, 0, 0), [(0.070, -0.03), (0.070, 0.030), (0.054, 0.050)], part((84, 88, 88), s="metal", density=1.2), 18)
        disc(n, c + (0.049, 0, 0), (1, 0, 0), 0.055, part((34, 50, 58), [["glint"]], s="glass", density=2.6, dirt=0.1), 18)
        c = tube(s_at(2.36, -3.72), -3.72)
        turned(n, c, (1, 0, 0), [(0.095, -0.05), (0.095, 0.020), (0.075, 0.035), (0.0, 0.040)], DARKP, 20)
        asm("mid_louvre")
        p = tube(s_at(2.42, -2.30), -2.30)
        box(n, p + (0.004, 0, 0), (0.024, 0.200, 0.300), part((78, 82, 82), [["slats", 6]], s="metal", density=1.6, dirt=0.3), r=rot(-6, 0, 12))
    T.both(pair, n)


# ------------------------------------------------------------------ rotors

HUB, R_TIP, CHORD = (0.0, 4.340, 0.0), 8.650, 0.580
TAIL_HUB, TAIL_TIP, TAIL_CHORD = (0.520, 4.420, -11.020), 1.950, 0.300
PHASE = 0.32
PROF = [(-0.70, 0.0), (-0.45, 0.034), (-0.10, 0.062), (0.12, 0.062), (0.245, 0.038), (0.295, 0.0), (0.245, -0.030), (0.10, -0.044), (-0.20, -0.036), (-0.48, -0.016)]


def copies(n, first, k, axis):
    for j in range(1, k):
        c, q = math.cos(2 * math.pi * j / k), math.sin(2 * math.pi * j / k)
        r = np.array([(c, 0, q), (0, 1, 0), (-q, 0, c)] if axis == 1 else [(1, 0, 0), (0, c, -q), (0, q, c)])
        o = v3(HUB if axis == 1 else TAIL_HUB)
        for p in first:
            K.NODES[n].append({"p": [r @ (v - o) + o for v in p["p"]], "n": [r @ v for v in p["n"]], "uv": p["uv"], "i": p["i"], "bake": False, "c": p["c"]})


def main_rotor(n="rotor"):
    asm("hub")
    h, up = v3(HUB), v3((0, 1, 0))
    turned(n, h, up, [(0.060, -0.332), (0.140, -0.330), (0.140, -0.170), (0.250, -0.150), (0.265, -0.095), (0.210, -0.075), (0.210, 0.085), (0.265, 0.100), (0.265, 0.145), (0.150, 0.170), (0.140, 0.230)], part((92, 96, 92), [["ring_bolts", 0.09]], s="metal", density=1.2, dirt=0.3), 22)
    turned(n, h, up, [(0.140, 0.225), (0.185, 0.240), (0.185, 0.390), (0.150, 0.420), (0.0, 0.424)], part((150, 156, 156), [["ring_bolts", 0.08]], s="metal", density=1.2, dirt=0.2), 20)
    turned(n, h, up, [(0.120, -0.380), (0.350, -0.365), (0.362, -0.310), (0.120, -0.280)], part((120, 122, 112), [["ring_bolts", 0.12]], s="metal", density=1.1, dirt=0.3), 24)
    before = len(K.NODES[n])
    o, t = v3((math.sin(PHASE), 0, math.cos(PHASE))), v3((math.cos(PHASE), 0, -math.sin(PHASE)))
    C = lambda r, e=0.0, u=0.0: h + o * r + t * e + up * u
    for u in (0.075, -0.075):
        loft(n, [section(C(r, 0, u), t, up, w, 0.050, 0.014, 1) for r, w in ((0.18, 0.24), (0.36, 0.19), (0.54, 0.16))], HUBP, smoothed=0.5)
    cyl(n, C(0.48, 0, -0.135), C(0.48, 0, 0.135), 0.050, STEELP, n=12)
    loft(n, [section(C(r), t, up, w, e, min(w, e) * 0.44, 3) for r, w, e in ((0.42, 0.11, 0.09), (0.58, 0.15, 0.13), (0.70, 0.20, 0.19), (1.00, 0.20, 0.19), (1.06, 0.15, 0.14), (1.12, 0.20, 0.14), (1.36, 0.20, 0.12), (1.44, 0.16, 0.08))], HUBP, smoothed=0.5)
    for r in (0.74, 0.96):
        loft(n, [section(C(r + q), t, up, 0.215, 0.205, 0.092, 3) for q in (-0.014, 0.014)], STEELP, smoothed=0.5)
    for e in (0.055, -0.055):
        cyl(n, C(1.28, e, -0.092), C(1.28, e, 0.092), 0.024, STEELP, n=10)
    loft(n, [section(C(0.66, e, 0.0), o, up, w, 0.055, 0.012, 1) for e, w in ((0.07, 0.13), (0.28, 0.06))], HUBP, smoothed=0.5)
    pipe(n, [C(0.66, 0.270, 0.02), h + o * 0.310 + t * 0.210 + up * -0.315], 0.018, STEELP, sides=7)
    pipe(n, [C(0.56, -0.12, 0.02), C(0.42, -0.22, 0.02), C(0.24, -0.27, 0.02)], 0.042, part((60, 64, 62), s="metal", density=1.2), sides=9)   # hydraulic damper
    pipe(n, [C(0.17, 0.0, 0.31), C(0.40, -0.02, 0.24), C(0.62, -0.05, 0.12)], 0.010, BLACKP, sides=5)
    asm("blade")
    rings = []
    for r, w, thick, twist in ((1.34, 0.28, 1.6, 8), (1.62, 0.34, 1.4, 8), (1.98, 0.74, 1.1, 7.6), (2.25, 1.0, 1.0, 7.2), (4.20, 1.0, 0.92, 4.6), (6.20, 1.0, 0.84, 1.8), (R_TIP - 0.12, 1.0, 0.76, -0.8), (R_TIP, 0.92, 0.50, -1.0)):
        a = math.radians(twist)
        ct, st = t * math.cos(a) + up * math.sin(a), up * math.cos(a) - t * math.sin(a)
        p = h + o * r
        rings.append([p + ct * (c * CHORD * w) + st * (y * CHORD * thick) for c, y in PROF])
    loft(n, rings, part((62, 68, 64), [["blade_main"]], s="rubber", density=0.55, dirt=0.15, noedge=True), smoothed=0.3)
    copies(n, K.NODES[n][before:], 5, 1)


def tail_rotor(n="tail_rotor"):
    asm("tail_hub")
    h, ax = v3(TAIL_HUB), v3((1, 0, 0))
    turned(n, h, ax, [(0.070, -0.12), (0.070, -0.02), (0.125, 0.0), (0.125, 0.09), (0.080, 0.11), (0.066, 0.22), (0.0, 0.23)], part((120, 126, 126), [["ring_bolts", 0.05]], s="metal", density=1.4, dirt=0.3), 18)
    before = len(K.NODES[n])
    o, t = v3((0, 1, 0)), v3((0, 0, 1))
    c = h + ax * 0.045
    loft(n, [section(c + o * r, t, ax, w, e, min(w, e) * 0.44, 3) for r, w, e in ((0.08, 0.13, 0.10), (0.24, 0.12, 0.10), (0.30, 0.16, 0.12), (0.46, 0.14, 0.10), (0.52, 0.11, 0.06))], HUBP, smoothed=0.5)
    pipe(n, [c + o * 0.36 + t * 0.10, c + o * 0.10 + t * 0.09 + ax * 0.15], 0.012, STEELP, sides=6)
    asm("tail_blade")
    rings = []
    for r, w, thick, twist in ((0.44, 0.34, 1.4, 10), (0.62, 0.80, 1.1, 9), (0.74, 1.0, 1.0, 8), (1.40, 1.0, 0.9, 5), (TAIL_TIP - 0.05, 1.0, 0.8, 2), (TAIL_TIP, 0.92, 0.5, 2)):
        a = math.radians(twist)
        ct, st = t * math.cos(a) + ax * math.sin(a), ax * math.cos(a) - t * math.sin(a)
        rings.append([c + o * r + ct * ((q + 0.2) * TAIL_CHORD * w) + st * (y * TAIL_CHORD * thick) for q, y in PROF])
    loft(n, rings, part((150, 172, 188), [["blade_tail"]], s="paint", density=1.0, dirt=0.15, noedge=True), smoothed=0.3)
    copies(n, K.NODES[n][before:], 3, 0)


def build():
    HANDLES.clear()
    fuselage(B)
    doors(B)
    chin(B)
    deck(B)
    wing(B)
    rounds()
    tail(B)
    gear(B)
    fittings(B)
    main_rotor()
    tail_rotor()

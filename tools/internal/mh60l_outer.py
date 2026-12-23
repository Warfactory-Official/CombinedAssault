"""Outside of the MH-60L: fuselage, glazing, doors, engine deck, stub wings with cannon and rocket pod, tail, landing gear, rotors. Built by model_mh60l.py."""
import math

import numpy as np

import mh60l_shape as S
import truck_kit as T
from ka52_outer import ALUP, BLACKP, DARKP, GLASSP, SEALP, STEELP, foil, slab, wheel
from mh60l_shape import CAP, G, TAIL, Y, flat, raw, s_at, tube
from truck_kit import K, asm, band, box, cyl, disc, grown, lathe, loft, norm, paint, pipe, rot, section, skin, v3
from ural_outer import dense, part, turned

GREY = (62, 63, 64)
B = "body"


def hull(d=(), density=1.0, **kw):
    return paint(GREY, "flat2", list(d), density=density, body=True, **{"dirt": 0.35, **kw})


GREYP = hull(density=0.7)
HUBC = (70, 71, 68)
HUBP = part(HUBC, s="metal", density=1.0, dirt=0.3)
O = S.out
F = lambda z, s: tube(s, z)
SS = [G * k / 14 for k in range(1, 14)]


def lines(*rows):
    return [[list(map(float, flat(*p))) for p in dense(list(r), 0.25, closed=False)] for r in rows]


def level(y, z0, z1, n=9):
    return [Y(z, y) for z in np.linspace(z0, z1, n)]


def hoop(z, s0=0.0, s1=G):
    return [(z, s) for s in np.linspace(s0, s1, 9)]


def frame(z0, z1, y0, y1):
    q = [Y(z0, y0), Y(z1, y0), Y(z1, y1), Y(z0, y1)]
    return q + q[:1]


def shell(n, z0, z1, rows, zs, holes=(), doors=(), notch=None, density=1.0):
    outline = [(z0, 0.0), *(notch or ()), (z1, 0.0), (z1, G), (z0, G)]
    skin(n, F, outline, hull([["joints", lines(*rows), lines(*doors)]], density=density), O, holes=holes, us=zs, vs=SS, mirror=n, uv=flat)


def fuselage(n):
    asm("nose")
    half = [tube(s, CAP)[:2] for s in (0.0, *SS, G)]
    base = [(x, y) for x, y in half] + [(-x, y) for x, y in half[-2:0:-1]]
    rings = []
    for q in (0.0, 0.22, 0.42, 0.60, 0.75, 0.87, 0.95, 0.99):
        k = (1 - q ** 2.4) ** (1 / 2.2)
        c = 1.06 - 0.03 * q
        rings.append([v3((x * k, c + (y - 1.06) * k, CAP + 0.57 * q)) for x, y in base])
    loft(n, rings, hull([["nose_cap"]]), smoothed=0.3, caps=(False, True))
    asm("cockpit_skin")
    shell(n, 0.68, CAP, [hoop(0.73), hoop(2.31, s_at(1.50, 2.31)), hoop(2.98), level(0.80, 0.74, 2.30)], [1.0, 1.25, 1.45, 1.7, 1.95, 2.2, 2.4, 2.6, 2.8], holes=[S.SIDE, S.CHIN, S.BROW, S.DOOR], notch=S.CENTRE, doors=[frame(2.45, 2.80, 1.30, 1.44)])
    asm("cabin_skin")
    shell(n, -3.90, 0.68, [hoop(-0.80), hoop(-3.10), hoop(-3.84), level(2.300, -3.8, 0.66), level(0.74, -3.8, 0.66), level(1.12, -0.80, 0.66)], [0.3, -0.2, -0.8, -1.6, -2.2, -2.8, -3.4], holes=[S.FIXED, S.GUN, S.CABIN], doors=[frame(-3.74, -3.26, 1.42, 1.84), frame(0.10, 0.52, 0.82, 1.06)])
    asm("rear")
    shell(n, -6.40, -3.90, [hoop(-4.70), hoop(-5.55), hoop(-6.34), level(1.90, -6.3, -3.95), level(1.10, -6.3, -3.95)], [-4.4, -4.8, -5.2, -5.6, -6.0], doors=[frame(-4.60, -4.02, 1.26, 1.74), frame(-5.46, -4.82, 1.30, 1.72)])
    asm("boom")
    shell(n, -9.30, -6.40, [hoop(-7.20), hoop(-8.30), hoop(-9.24), level(1.72, -9.2, -6.45), level(1.25, -9.2, -6.45)], [-7.0, -7.6, -8.2, -8.8], doors=[frame(-7.00, -6.60, 1.32, 1.62)])
    shell(n, TAIL, -9.30, [hoop(-10.35), hoop(-11.30), level(1.58, -12.2, -9.35)], [-9.9, -10.5, -11.1, -11.7], doors=[frame(-11.10, -10.60, 1.36, 1.54)])
    T.fan(n, [tube(s, TAIL) for s in (0.0, *SS, G)] + [T.flip_x(tube(s, TAIL)) for s in SS[::-1]], GREYP, (0, 0, -1))


# ------------------------------------------------------------------ glazing

def ring_bands(n, f, loop, mirror, inner=0.062):
    at = lambda q, d: [f(tube(s, z, d)) for z, s in q]
    small = grown(loop, -0.018)
    mid = sum(at(small, 0)) / len(small)
    band(n, at(loop, 0.0), at(small, -0.004), SEALP, mirror, True, out=O)
    band(n, at(small, -0.004), at(small, inner), SEALP, mirror, True, out=lambda p: mid - p)


SAME = lambda p: p


def pane(n, name, loop, glass="glass"):
    asm("pane_" + name)
    skin(glass, lambda z, s: tube(s, z, 0.010), grown(loop, 0.012), GLASSP, O, us=[0.95, 1.6, 1.85, 2.05, 2.5, 2.7], vs=SS[:9], mirror=glass)
    ring_bands(n, SAME, loop, n)


def glazing(n):
    for name, loop, glass in (("side", S.SIDE, "glass"), ("chin", S.CHIN, "glass"), ("brow", S.BROW, "glass"), ("fixed", S.FIXED, "window")):
        pane(n, name, loop, glass)
    asm("pane_centre")
    full = S.whole(S.CENTRE)
    skin("glass", lambda z, s: tube(s, z, 0.010), grown(full, 0.012), GLASSP, O, us=[1.65, 1.85, 2.05], vs=[-0.15, 0.0, 0.15])
    ring_bands(n, SAME, full, None)
    asm("wipers")
    for s in (1, -1):
        a, b = tube(s * S.s_x(0.42, 2.300), 2.300, -0.020), tube(s * S.s_x(0.62, 1.780), 1.780, -0.020)
        cyl(n, a - (0, 0.04, 0), a + (0, 0.02, 0), 0.024, BLACKP, n=10)
        pipe(n, [a, tube(s * S.s_x(0.52, 2.04), 2.04, -0.022), b], 0.007, BLACKP, sides=5)
        pipe(n, [tube(s * S.s_x(0.62 + 0.012 * t, 2.02 - 0.46 * t), 2.02 - 0.46 * t, -0.006) for t in (0, 0.5, 1)], 0.008, BLACKP, sides=5)


# ------------------------------------------------------------------ doors

def opening(n, loop, name):
    """Frame a flush door shuts into."""
    asm(name)
    at = lambda q, d: [tube(s, z, d) for z, s in q]
    mid = sum(at(loop, 0)) / len(loop)
    lip = grown(loop, -0.030)
    band(n, at(loop, 0.0), at(loop, 0.055), SEALP, n, True, out=lambda p: mid - p)
    band(n, at(loop, 0.042), at(lip, 0.042), SEALP, n, True, out=O)
    band(n, at(lip, 0.042), at(lip, 0.062), SEALP, n, True, out=lambda p: mid - p)


def leaf(name, loop, panes, us, inside):
    asm(name)
    q = grown(loop, -0.008)
    P = lambda d: (lambda z, s: tube(s, z, d))
    skin(name, P(0.0), q, hull([["door_skin"]], density=1.05), O, holes=panes, us=us, vs=SS[:12], uv=flat)
    skin(name, P(0.036), q, inside, lambda p: -O(p), holes=panes, us=us, vs=SS[:12], uv=flat)
    at = lambda q, d: [tube(s, z, d) for z, s in q]
    mid = sum(at(q, 0)) / len(q)
    band(name, at(q, 0.0), at(q, 0.036), SEALP, None, True, out=lambda p: p - mid)
    for hole in panes:
        inner = grown(hole, -0.018)
        c = sum(at(inner, 0)) / len(inner)
        band(name, at(hole, 0.0), at(inner, -0.004), SEALP, None, True, out=O)
        band(name, at(hole, 0.036), at(inner, 0.040), SEALP, None, True, out=lambda p: -O(p))
        band(name, at(inner, -0.004), at(inner, 0.040), SEALP, None, True, out=lambda p, c=c: c - p)
        skin(name + "@glass", P(0.014), grown(hole, 0.010), GLASSP, O, us=us, vs=SS[:9])


REDP = part((176, 42, 34), s="paint", density=1.4, dirt=0.1)


def lever(name, z, y, d0, d1, length, spec, drop=0.0):
    H = lambda q, h, d: tube(s_at(h, q), q, d)
    pipe(name, [H(z, y, d0), H(z, y, d1), H(z - length, y - drop, d1), H(z - length, y - drop, d0)], 0.010, spec, sides=6)


HANDLE = {"cockpit": (0.955, 1.220), "cabin": (-1.260, 1.180), "cabin_out": (-2.940, 1.450)}


def doors(n):
    opening(n, S.DOOR, "door_frame")
    opening(n, S.CABIN, "cabin_frame")
    quilt = part((58, 60, 61), [["quilt", 0.085]], s="canvas", density=0.9, dirt=0.15)
    leaf("cockpit_door_l", S.DOOR, [S.DOOR_PANE], [1.1, 1.4, 1.7], quilt)
    leaf("cabin_door_l", S.CABIN, S.CABIN_PANES, [-1.6, -2.06, -2.5], quilt)
    z, y = HANDLE["cockpit"]
    lever("cockpit_door_l", z + 0.08, y, 0.0, -0.028, 0.16, BLACKP)
    lever("cockpit_door_l", z + 0.08, y, 0.034, 0.080, 0.16, REDP)
    H = lambda q, h, d: tube(s_at(h, q), q, d)
    for y_ in (1.02, 1.50):                                   # hinge halves
        a = H(2.000, y_, -0.012)
        cyl("cockpit_door_l", a - (0, 0.05, 0), a + (0, 0.05, 0), 0.014, BLACKP, n=8)
    box("cockpit_door_l", H(1.42, 1.08, 0.070), (0.055, 0.210, 0.420), part((50, 52, 53), [["pocket"]], s="canvas", density=1.2, dirt=0.1))
    z, y = HANDLE["cabin"]
    lever("cabin_door_l", z, y, 0.034, 0.085, 0.18, REDP, 0.05)
    z, y = HANDLE["cabin_out"]
    lever("cabin_door_l", z, y + 0.12, 0.0, -0.030, 0.0, BLACKP, 0.24)
    for z_ in (-1.30, -2.82):                                  # roller arms up into the rail
        a = H(z_, 2.160, -0.010)
        box("cabin_door_l", a + (0.010, 0.055, 0), (0.030, 0.130, 0.090), STEELP)
    asm("door_rail")
    path = [tube(s_at(2.262, q), q, -0.018) for q in (-1.02, -2.0, -3.0, -3.9, -4.4, -4.98)]
    loft(n, [section(p, (1, 0, 0), (0, 1, 0), 0.044, 0.050, 0.010, 1) for p in path], part((46, 47, 48), s="metal", density=0.8, dirt=0.4), smoothed=0.5, mirror=n)
    asm("gun_window")
    w = "gun_window_l"
    loop = grown(S.GUN, 0.034)
    hole = grown(S.GUN, -0.026)
    fr = part((52, 53, 54), s="metal", density=0.9, dirt=0.2)
    P = lambda d: (lambda z, s: tube(s, z, d))
    at = lambda q, d: [tube(s, z, d) for z, s in q]
    mid = sum(at(loop, 0)) / len(loop)
    for d, way in ((0.068, 1), (0.088, -1)):
        skin(w, P(d), loop, fr, lambda p, way=way: O(p) * way, holes=[hole], vs=SS[:9])
    band(w, at(loop, 0.068), at(loop, 0.088), fr, None, True, out=lambda p: p - mid)
    band(w, at(hole, 0.068), at(hole, 0.088), fr, None, True, out=lambda p: mid - p)
    skin(w + "@glass", P(0.078), grown(hole, 0.008), GLASSP, O, vs=SS[:9])
    lever(w, -0.560, 1.900, 0.086, 0.120, 0.004, REDP, 0.24)
    asm("gun_frame")
    ring_bands(n, SAME, S.GUN, n, 0.064)
    for y in (1.195, 2.140):
        a, b = tube(s_at(y, -0.66), -0.66, 0.080), tube(s_at(y, 0.66), 0.72, 0.080)
        box("interior", (a + b) / 2, (0.046, 0.016, 1.38), part((60, 62, 63), s="metal", density=0.8, dirt=0.2))
        box("interior", (a + b) / 2 * (-1, 1, 1), (0.046, 0.016, 1.38), part((60, 62, 63), s="metal", density=0.8, dirt=0.2))
    for name in ("cockpit_door", "cabin_door", "gun_window"):
        for q in ("", "@glass"):
            T.twin(name + "_l" + q, 0, name + "_r" + q)


def gun_arms(n):
    """Arms the door guns stand on; the pivots are the pack's."""
    asm("gun_arms")
    dark = part((56, 57, 58), s="metal", density=1.0, dirt=0.3)
    for s, x in ((1, 1.577), (-1, 1.606)):
        X_ = lambda q: v3((s * q[0], q[1], q[2]))
        for z in (-0.120, -0.320):
            pipe(n, [X_((1.200, 1.170, z)), X_((x - 0.10, 1.250, -0.220 + (z + 0.22) * 0.5)), X_((x, 1.330, -0.220))], 0.019, dark, sides=8)
        box(n, X_((1.236, 1.170, -0.220)), (0.026, 0.110, 0.300), dark)
        turned(n, X_((x, 0, -0.220)), (0, 1, 0), [(0.0, 1.300), (0.034, 1.302), (0.034, 1.400), (0.052, 1.405), (0.052, 1.425), (0.0, 1.427)], dark, 14)


# ------------------------------------------------------------------ engine deck

NAC = (0.880, 2.820)


def deck(n):
    asm("doghouse")
    def ring(z, w, top):
        """Arch standing on the roof skin, open below: the cabin ceiling is under it."""
        foot = float(S.tube(S.s_x(w, z), z)[1]) - (0.045 if z > -3.30 else 0.090)
        r = max(0.004, min(0.24, 0.8 * (top - foot)))
        half = [(w, foot), (w, max(foot, (foot + top - r) / 2)), (w, max(foot, top - r))] + [(w - r + r * math.cos(k), top - r + r * math.sin(k)) for k in np.linspace(0, math.pi / 2, 6)[1:]]
        return [v3((x, y, z)) for x, y in half] + [v3((0, top, z))] + [v3((-x, y, z)) for x, y in half[::-1]]
    rows = ((1.06, 0.26, 2.560), (0.90, 0.36, 2.680), (0.55, 0.50, 2.880), (0.05, 0.60, 3.080), (-0.60, 0.645, 3.180), (-1.60, 0.650, 3.210), (-2.90, 0.640, 3.200), (-3.60, 0.62, 3.120), (-4.40, 0.60, 2.960), (-5.20, 0.54, 2.740), (-5.90, 0.44, 2.500), (-6.50, 0.30, 2.270))
    fine = lambda q: [tuple(a + (b - a) * k / 3 for a, b in zip(u, w)) for u, w in zip(q, q[1:]) for k in range(3)] + [q[-1]]
    loft(n, [ring(*q) for q in fine(rows[:6])], hull([["fairing"]]), smoothed=0.4, closed=False, out=lambda p: (p[0], p[1] - 2.3, 0))
    loft(n, [ring(*q) for q in fine(rows[5:])], hull([["fairing"]]), smoothed=0.4, closed=False, out=lambda p: (p[0], p[1] - 2.2, 0))
    T.fan(n, ring(*rows[0]), hull(), (0, 0.3, 1))
    T.fan(n, ring(*rows[-1]), hull(), (0, 0.3, -1))
    asm("deck_vents")
    slats = lambda k: part((40, 41, 42), [["slats", k]], s="metal", density=1.6, dirt=0.3)
    for s in (1, -1):
        box(n, (s * 0.35, 3.200, -3.05), (0.300, 0.030, 0.340), slats(8), r=rot(0, 3, 0))
        box(n, (s * 0.572, 2.840, 0.02), (0.020, 0.220, 0.400), slats(6), r=rot(s * -9, 0, s * 4))
    turned(n, (0.0, 0, -3.95), (0, 1, 0), [(0.090, 3.00), (0.090, 3.200), (0.110, 3.205), (0.110, 3.270), (0.075, 3.300), (0.0, 3.302)], part((70, 71, 72), [["ring_bolts", 0.07]], s="metal", density=1.2, dirt=0.3), 18)
    asm("mast_base")
    turned(n, (0, 0, -2.05), (0, 1, 0), [(0.330, 3.180), (0.320, 3.250), (0.230, 3.290), (0.200, 3.400), (0.150, 3.420), (0.0, 3.420)], part(HUBC, [["ring_bolts", 0.10]], s="metal", density=1.2, dirt=0.3), 22)
    for t in range(3):
        a = 2 * math.pi * t / 3 + 0.4
        o = v3((math.sin(a), 0, math.cos(a)))
        cyl(n, o * 0.28 + (0, 3.22, -2.05), o * 0.28 + (0, 3.42, -2.05), 0.032, STEELP, n=10)
    asm("deck_steps")
    for s in (1, -1):
        pipe(n, [(s * 0.72, 2.520, 0.42), (s * 0.72, 2.640, 0.36), (s * 0.72, 2.640, -0.30), (s * 0.72, 2.520, -0.36)], 0.012, BLACKP, sides=6)


def nacelle(n):
    asm("nacelle")
    cx, cy = NAC
    pw = lambda t, e: math.copysign(abs(t) ** e, t)
    ring = lambda z, a, b, e=0.86: [v3((cx + a * pw(math.sin(t), e), cy + b * pw(math.cos(t), e), z)) for t in np.linspace(0, 2 * math.pi, 27)[:-1]]
    loft(n, [ring(*q) for q in ((-0.936, 0.242, 0.242, 1.0), (-0.952, 0.262, 0.262, 0.95), (-1.060, 0.300, 0.300), (-1.300, 0.330, 0.335), (-2.200, 0.335, 0.345), (-3.050, 0.330, 0.340), (-3.420, 0.305, 0.310))], hull([["nacelle"]]), smoothed=0.4, caps=(False, True))
    asm("intake")
    c = v3((cx, cy, 0))
    loft(n, [ring(z, q, q, 1.0) for z, q in ((-0.936, 0.242), (-0.926, 0.230), (-0.965, 0.212), (-1.250, 0.205))], DARKP, caps=(False, False), smoothed=0.4, out=lambda p: (0, 0, 1) if p[2] > -0.940 else (cx - p[0], cy - p[1], 0))
    disc(n, c + (0, 0, -1.245), (0, 0, 1), 0.207, part((18, 18, 19), [["radial", 0, 0, 0.18, 18]], s="metal", density=0.8), 24)
    lathe(n, c, (0, 0, 1), [(0.0, -0.940), (0.045, -0.960), (0.085, -1.020), (0.105, -1.110), (0.105, -1.245)], part((74, 75, 76), s="metal", density=1.0, dirt=0.3), 20)
    for t in (0.5, 2.6, 4.7):
        a = v3((math.sin(t), math.cos(t), 0))
        box(n, c + a * 0.155 + (0, 0, -1.12), (0.018, 0.018, 0.12), BLACKP)
    asm("suppressor")
    rows = [section((cx + dx, cy + dy, z), norm((1, 0, 0.0)), (0, 1, 0), w, h, 0.11, 4) for z, dx, dy, w, h in ((-3.36, 0.0, 0.0, 0.58, 0.60), (-3.52, 0.02, 0.01, 0.64, 0.66), (-4.05, 0.07, 0.03, 0.60, 0.62), (-4.42, 0.12, 0.05, 0.50, 0.52))]
    loft(n, rows, hull([["nacelle"]], density=0.9), smoothed=0.4, caps=(True, False))
    end = v3((cx + 0.12, cy + 0.05, -4.42))
    hole = section(end, (1, 0, 0), (0, 1, 0), 0.44, 0.46, 0.09, 4)
    band(n, rows[-1], hole, part((74, 66, 60), s="metal", density=1.0), closed=True, out=(0, 0, -1))
    band(n, hole, [p + (0, 0, 0.24) for p in hole], part((32, 30, 29), s="metal", density=0.7), closed=True, out=lambda p: end - p)
    T.fan(n, [p + (0, 0, 0.24) for p in hole], part((16, 15, 15), s="rubber", density=0.5), (0, 0, -1))
    for y in (-0.10, 0.02, 0.14):
        box(n, end + (0, y, 0.05), (0.440, 0.014, 0.110), part((84, 74, 66), s="metal", density=1.0), r=rot(0, 12, 0))
    asm("cowl_louvres")
    box(n, (cx + 0.334, cy - 0.02, -2.72), (0.016, 0.200, 0.300), part((44, 45, 46), [["slats", 6]], s="metal", density=1.8, dirt=0.3))


# ------------------------------------------------------------------ stub wings

GUN = (-2.209, 1.408, -1.329)
POD, POD_Z = (2.209, 1.340), (-1.900, -0.260)
MUZZLE = 0.560


def wing(n):
    asm("wing")
    rows = ((1.00, -1.50, -0.52, 2.350, 0.120), (1.60, -1.46, -0.60, 2.310, 0.105), (2.10, -1.42, -0.66, 2.270, 0.095), (2.42, -1.40, -0.68, 2.245, 0.085))
    rings = [[v3((x, y + b, z0 + a)) for a, b in foil(z1 - z0, 0, th)] for x, z0, z1, y, th in rows]
    rings[0] = [v3((float(tube(s_at(p[1], p[2]), p[2])[0]) - 0.030, p[1], p[2])) for p in rings[0]]
    loft(n, rings, hull([["wing"]]), smoothed=0.4, caps=(True, True))
    asm("wing_struts")
    for z0, z1 in ((-0.86, -0.80), (-1.03, -1.22)):
        a, b = v3((1.215, 1.300, z0)), v3((2.060, 2.210, z1))
        ax = norm(b - a)
        side = norm(np.cross((0, 0, 1), ax))
        loft(n, [section(p, (0, 0, 1), side, 0.090, 0.044, 0.018, 2) for p in (a, b)], GREYP, smoothed=0.5)
        box(n, a + (0.010, 0, 0), (0.050, 0.130, 0.130), DARKP)
    asm("pylon")
    prof = [(-0.70, 2.220), (-0.78, 1.700), (-1.42, 1.700), (-1.40, 2.220)]
    for o in (1, -1):
        T.fan(n, [(2.209 + o * 0.050, y, z) for z, y in prof], hull([["corners", 0.05, 0.010]]), (o, 0, 0))
    band(n, [(2.259, y, z) for z, y in prof], [(2.159, y, z) for z, y in prof], GREYP, closed=True, out=lambda p: (0, p[1] - 1.95, p[2] + 1.08), smoothed=False)
    box(n, (2.209, 1.672, -1.10), (0.080, 0.060, 0.560), DARKP)


def rockets(n):
    asm("rocket_pod")
    x, y = POD
    z0, z1 = POD_Z
    c, r = v3((x, y, 0)), 0.205
    turned(n, c, (0, 0, 1), [(0.150, z0), (0.185, z0 + 0.03), (r, z0 + 0.10), (r, z1 - 0.02), (r - 0.012, z1)], hull([["tube_bands"]], density=1.0), 26)
    disc(n, c + (0, 0, z0), (0, 0, -1), 0.152, part((40, 41, 42), [["radial", 0, 0, 0.13, 12]], s="metal", density=1.4), 26)
    for z in (-0.92, -1.28):
        box(n, (x, 1.590, z), (0.060, 0.130, 0.070), STEELP)
    cells = [(0.0, 0.0)] + [(0.074 * math.sin(t), 0.074 * math.cos(t)) for t in np.arange(6) * math.pi / 3] + [(0.146 * math.sin(t), 0.146 * math.cos(t)) for t in (np.arange(12) + 0.5) * math.pi / 6]
    ring = [(0.193 * math.sin(t), 0.193 * math.cos(t)) for t in np.linspace(0, 2 * math.pi, 27)[:-1]]
    holes = [[(u + 0.031 * math.sin(t), v + 0.031 * math.cos(t)) for t in np.linspace(0, 2 * math.pi, 11)[:-1]] for u, v in cells]
    skin(n, lambda u, v: v3((x + u, y + v, z1)), ring, part((52, 53, 54), s="metal", density=1.4), (0, 0, 1), holes=holes)
    for i, (u, v) in enumerate(cells):
        p = c + (u, v, 0)
        lathe(n, p, (0, 0, 1), [(0.031, z1), (0.031, z1 - 0.10)], DARKP, 10, flip=True)
        turned(n, p, (0, 0, 1), [(0.0305, z1 - 0.10), (0.030, z1 - 0.05), (0.018, z1 - 0.012), (0.0, z1 - 0.002)], part((92, 94, 70), s="paint", density=1.0), 10)


def cannon():
    asm("cannon")
    n = "auto_cannon_barrel"
    x, y, z = GUN
    met, dark = part((56, 57, 58), [["corners", 0.020, 0.007]], s="metal", density=1.4, dirt=0.2), part((42, 43, 45), [["barrel"]], s="metal", density=1.3, dirt=0.2)
    S_ = lambda q, w, h, dy=0: section((x, y + dy, q), (1, 0, 0), (0, 1, 0), w, h, min(w, h) * 0.2, 2)
    loft(n, [S_(-1.960, 0.13, 0.15), S_(-1.900, 0.20, 0.23), S_(-1.200, 0.20, 0.23), S_(-1.140, 0.16, 0.18), S_(-0.900, 0.15, 0.16)], met, smoothed=0.5)
    box(n, (x, y + 0.155, -1.45), (0.120, 0.110, 0.420), met, ch=0.016)
    box(n, (x, y + 0.235, -1.30), (0.075, 0.070, 0.240), DARKP)
    box(n, (x - 0.110, y, -1.55), (0.030, 0.130, 0.420), part((68, 69, 70), [["slats", 5]], s="metal", density=1.6, dirt=0.2))
    cyl(n, (x + 0.118, y - 0.03, -1.86), (x + 0.118, y - 0.03, -1.30), 0.050, met, n=14)
    turned(n, (x, y, 0), (0, 0, 1), [(0.062, -0.92), (0.062, -0.50), (0.048, -0.47), (0.034, -0.46), (0.028, 0.34), (0.044, 0.35), (0.044, 0.52), (0.038, MUZZLE), (0.015, MUZZLE), (0.014, 0.42)], dark, 16)
    disc(n, (x, y, 0.44), (0, 0, 1), 0.016, part((10, 10, 10), s="rubber", density=0.6), 10)
    for s in (1, -1):
        box(n, (x + s * 0.040, y, 0.44), (0.012, 0.022, 0.080), part((12, 12, 12), s="rubber", density=0.8))
    asm("cannon_feed")
    chute = part((92, 94, 94), [["chute"]], s="metal", density=1.4, dirt=0.3)
    path = [v3(q) for q in ((x + 0.10, y + 0.12, -1.50), (x + 0.30, y + 0.02, -1.47), (x + 0.62, y + 0.06, -1.32), (x + 0.90, y + 0.12, -1.10), (-1.180, y + 0.13, -0.98))]
    rings = []
    for i, p in enumerate(path):
        t = norm(path[min(i + 1, 4)] - path[max(i - 1, 0)])
        up = norm(v3((0, 1, 0)) - t * t[1])
        rings.append(section(p, np.cross(up, t), up, 0.130, 0.056, 0.012, 1))
    loft(B, rings, chute, smoothed=0.4)


# ------------------------------------------------------------------ tail

HUB_T, CANT = (-0.420, 3.800, -12.900), 20.0


def tail(n):
    asm("fin")
    rings = []
    for y, le, te, th in ((1.380, -10.55, -12.42, 0.100), (1.700, -10.95, -12.52, 0.098), (2.000, -11.28, -12.66, 0.094), (2.800, -11.90, -13.02, 0.086), (3.500, -12.42, -13.33, 0.080), (3.820, -12.62, -13.42, 0.090), (3.960, -12.74, -13.36, 0.060)):
        rings.append([v3((b, y, te + a)) for a, b in foil(le - te, 0, th)])
    loft(n, rings, hull([["fin"]], density=1.1), smoothed=0.4, caps=(True, True))
    asm("tail_gearbox")
    c, ax = v3(HUB_T), v3((-math.cos(math.radians(CANT)), -math.sin(math.radians(CANT)), 0))
    loft(n, [section((0.0, 3.800, z), (1, 0, 0), (0, 1, 0), w, h, min(w, h) * 0.46, 4) for z, w, h in ((-12.34, 0.10, 0.12), (-12.46, 0.30, 0.32), (-12.75, 0.42, 0.42), (-13.05, 0.40, 0.40), (-13.30, 0.24, 0.24), (-13.42, 0.08, 0.08))], hull(density=0.9), smoothed=0.3)
    turned(n, c, ax, [(0.0, -0.302), (0.160, -0.300), (0.150, -0.200), (0.105, -0.170), (0.095, -0.090), (0.0, -0.088)], HUBP, 18)
    asm("tail_light")
    cyl(n, (0, 3.900, -13.38), (0, 3.900, -13.45), 0.026, part((214, 212, 200), s="glass", density=2.0, dirt=0.1), n=10)

    def stabiliser(n):
        rows = ((0.300, -12.700, -11.740, 0.075), (2.200, -12.690, -11.790, 0.052), (2.310, -12.660, -11.850, 0.030))
        loft(n, [[v3((x, 1.590 + b, z0 + a)) for a, b in foil(z1 - z0, 0, th)] for x, z0, z1, th in rows], hull([["stabiliser"]]), smoothed=0.4, caps=(True, True))
    asm("stabilator")
    stabiliser("left_stabilator_mesh")
    T.twin("left_stabilator_mesh", 0, "right_stabilator_mesh")
    cyl(n, (-0.31, 1.590, -11.970), (0.31, 1.590, -11.970), 0.055, STEELP, n=14)
    asm("aerials")
    for z, h in ((-7.10, 0.24), (-9.60, 0.20)):
        y = S.sec(z)[0] - 0.01
        slab(n, [(z, y), (z - 0.10, y + h), (z - 0.20, y + h), (z - 0.26, y - 0.02)], -0.010, 0.010, GREYP, GREYP)
    for z in (-3.70, -6.90):
        y = S.sec(z)[1]
        slab(n, [(z, y + 0.02), (z - 0.06, y - 0.17), (z - 0.18, y - 0.17), (z - 0.24, y + 0.03)], -0.010, 0.010, GREYP, GREYP)
    # wire aerial along the port side of the boom
    q = [tube(s_at(1.80, z), z, -0.10) for z in (-6.70, -8.60, -10.40)]
    pipe(n, q, 0.007, BLACKP, sides=5)
    for z, p in zip((-6.70, -8.60, -10.40), q):
        pipe(n, [tube(s_at(1.80, z), z, 0.01), p], 0.010, BLACKP, sides=5)
    asm("flares")
    for s in (1, -1):
        for z in FLARE_Z:
            p = tube(s_at(1.52, z), z, -0.020) * (s, 1, 1)
            fall = math.degrees(math.atan((S.sec(z + 0.2)[2] - S.sec(z - 0.2)[2]) / 0.4))
            box(n, p, (0.060, 0.230, 0.300), part((52, 53, 54), s="metal", density=1.0), r=rot(s * fall, 0, 0), faces={"+x" if s > 0 else "-x": part((52, 53, 54), [["flare_cells", 6, 5]], s="metal", density=2.0, dirt=0.3)})


FLARE_Z = (-5.96, -6.32)


# ------------------------------------------------------------------ landing gear

MAIN, REAR = (1.440, 0.350, -0.800), (0.0, 0.205, -10.550)


def gear(n):
    leg = part((74, 76, 77), [["corners", 0.022, 0.008]], s="metal", density=1.2, dirt=0.4)
    chrome = part((196, 198, 198), s="metal", density=1.4, dirt=0.1)

    def main(n):
        asm("main_gear")
        x, y, z = MAIN
        # sponson the drag beam turns in
        loft(n, [section((1.200, 0.800, q), (1, 0, 0), (0, 1, 0), w, h, min(w, h) * 0.4, 3) for q, w, h in ((0.66, 0.10, 0.10), (0.52, 0.30, 0.26), (0.20, 0.36, 0.32), (-0.02, 0.34, 0.30), (-0.14, 0.14, 0.14))], hull(density=0.9), smoothed=0.3)
        loft(n, [section(p, (1, 0, 0), (0, 1, 0.4), w, h, 0.040, 2) for p, w, h in (((1.250, 0.720, 0.02), 0.20, 0.20), ((1.265, 0.560, -0.38), 0.15, 0.17), ((1.270, 0.380, -0.76), 0.13, 0.15), ((1.270, 0.350, -0.88), 0.11, 0.12))], leg, smoothed=0.4)
        cyl(n, (1.230, y, z), (x, y, z), 0.044, STEELP, n=12)
        a, b = v3((1.290, 0.420, -0.800)), v3((1.270, 1.900, -0.855))
        m = a + (b - a) * 0.34
        cyl(n, a, m, 0.036, chrome, n=14)
        cyl(n, m, b, 0.056, leg, n=16)
        cyl(n, m - (0, 0.02, 0), m + (0, 0.05, 0), 0.070, STEELP, n=16)
        box(n, (1.235, 1.900, -0.855), (0.110, 0.140, 0.130), DARKP)
        pipe(n, [(1.330, 0.66, -0.05), (1.350, 0.50, -0.42), (1.340, 0.40, -0.72)], 0.011, BLACKP, sides=5)
        slab(n, [(0.40, 0.655), (0.40, 0.635), (-0.02, 0.635), (-0.02, 0.655)], 1.36, 1.46, part((40, 41, 42), s="rubber", density=1.2), DARKP)
        wheel(n, MAIN, MAIN[1], 0.245)
    T.both(main, n)
    asm("tail_gear")
    y, z = REAR[1], REAR[2]
    root = v3((0, S.sec(-9.62)[1] + 0.03, -9.62))
    for s in (1, -1):
        pipe(n, [root + (s * 0.12, 0, 0), (s * 0.085, y + 0.22, z + 0.10)], 0.028, leg, sides=9)
    cyl(n, (0, S.sec(-10.45)[1] + 0.05, -10.40), (0, y + 0.30, z + 0.06), 0.042, leg, n=14)
    cyl(n, (0, y + 0.32, z + 0.07), (0, y + 0.20, z + 0.05), 0.028, chrome, n=12)
    box(n, (0, y + 0.225, z + 0.06), (0.220, 0.050, 0.110), leg)
    for s in (1, -1):
        slab(n, [(z + 0.10, y + 0.22), (z + 0.045, y - 0.03), (z - 0.045, y - 0.03), (z - 0.01, y + 0.22)], s * 0.098 - 0.010, s * 0.098 + 0.010, leg, leg)
    cyl(n, (-0.115, y, z), (0.115, y, z), 0.022, STEELP, n=10)
    wheel(n, REAR, y, 0.150)


# ------------------------------------------------------------------ nose fit, probe, small fittings

SIGHT = (0.0, 0.590, 3.550)


def sight():
    asm("sight_mount")
    y = S.sec(SIGHT[2])[1]
    c = v3((0, 0, SIGHT[2]))
    dark = part((52, 54, 56), [["ring_bolts", 0.08]], s="metal", density=1.3, dirt=0.3)
    turned(B, c, (0, 1, 0), [(0.190, y - 0.030), (0.205, y - 0.020), (0.205, y + 0.17)], part((52, 54, 56), s="metal", density=1.0, dirt=0.3), 24)
    disc(B, c + (0, y - 0.030, 0), (0, -1, 0), 0.192, DARKP, 24)
    turned("sight", c, (0, 1, 0), [(0.0, y - 0.075), (0.150, y - 0.070), (0.170, y - 0.060), (0.170, y - 0.032)], dark, 24)
    for s in (1, -1):
        slab("sight", [(SIGHT[2] - 0.095, y - 0.060), (SIGHT[2] + 0.095, y - 0.060), (SIGHT[2] + 0.055, SIGHT[1] - 0.025), (SIGHT[2] - 0.055, SIGHT[1] - 0.025)], s * 0.186 - 0.014, s * 0.186 + 0.014, dark, dark)
        cyl("sight", (s * 0.194, SIGHT[1], SIGHT[2]), (s * 0.212, SIGHT[1], SIGHT[2]), 0.040, STEELP, n=14)
    asm("sight_ball")
    r, e = 0.165, v3(SIGHT)
    lathe("sight_up", e, (1, 0, 0), [(r * math.cos(t), r * math.sin(t)) for t in np.linspace(1.45, -1.45, 13)], part((46, 48, 50), [["ball"]], s="metal", density=1.2, dirt=0.2), 28)
    for x, y, q, col in ((-0.050, 0.020, 0.056, (92, 60, 92)), (0.062, 0.028, 0.036, (44, 64, 84)), (0.040, -0.066, 0.024, (108, 84, 40))):
        z = math.sqrt(r * r - x * x - y * y)
        turned("sight_up", e + (x, y, 0), (0, 0, 1), [(q + 0.010, z - 0.05), (q + 0.010, z + 0.008), (q, z + 0.010), (q, z + 0.002)], BLACKP, 18)
        disc("sight_up", e + (x, y, z + 0.004), (0, 0, 1), q, part(col, [["glint"]], s="glass", density=2.6, dirt=0.05), 18)


def nose_fit(n):
    asm("radar")
    c = v3((0.0, 1.130, 0.0))
    turned(n, c, (0, 0, 1), [(0.0, 2.98), (0.250, 3.00), (0.250, 3.62), (0.235, 3.76), (0.190, 3.88), (0.110, 3.96), (0.0, 3.99)], part((44, 45, 46), [["radome"]], s="flat2", density=1.0, dirt=0.3), 26)
    asm("nose_pods")
    for s in (1, -1):                                        # warning receivers either side
        turned(n, (s * 0.560, 1.260, 0), (0, 0, 1), [(0.0, 2.84), (0.045, 2.88), (0.072, 2.96), (0.080, 3.06), (0.080, 3.42), (0.060, 3.47), (0.0, 3.49)], part((50, 51, 52), s="metal", density=1.2, dirt=0.3), 16)
        p = tube(s_at(1.33, 2.55), 2.55) * (s, 1, 1)
        pipe(n, [p - (s * 0.02, 0, 0), p + (s * 0.10, 0.01, 0.02), p + (s * 0.13, 0.01, 0.10), p + (s * 0.13, 0.01, 0.40)], 0.012, STEELP, sides=7)
    asm("probe")
    x, y = -1.330, 0.582
    turned(n, (x, y, 0), (0, 0, 1), [(0.0, 0.52), (0.055, 0.56), (0.080, 0.70), (0.080, 2.60), (0.062, 2.66), (0.062, 5.25), (0.082, 5.28), (0.090, 5.40), (0.074, 5.62), (0.050, 5.76), (0.030, 5.82), (0.0, 5.83)], hull([["probe"]], density=0.9), 18)
    for z in (0.95, 2.05):
        q = T.flip_x(tube(s_at(0.80, z), z))
        box(n, ((x + q[0]) / 2 + 0.02, 0.700, z), (abs(x - q[0]) + 0.06, 0.140, 0.160), GREYP)


def fittings(n):
    def pair(n):
        asm("steps")
        for z, y in ((1.42, 0.660),):
            pipe(n, [tube(s_at(0.80, z + 0.18), z + 0.18), (1.300, 0.560, z + 0.18), (1.300, 0.560, z - 0.18), tube(s_at(0.80, z - 0.18), z - 0.18)], 0.014, BLACKP, sides=6)
        asm("grips")
        for z in (0.735,):
            u, w = tube(s_at(1.72, z), z), tube(s_at(1.42, z), z)
            pipe(n, [u, u + (0.045, 0, 0), w + (0.045, 0, 0), w], 0.011, BLACKP, sides=6)
    before = len(K.NODES[n])
    pair(n)
    for p in list(K.NODES[n][before:]):                       # no step where the probe is
        if K.PARTS[p["c"]]["asm"] == "grips":
            K.NODES[n].append({"p": [T.flip_x(q) for q in p["p"][::-1]], "n": [T.flip_x(q) for q in p["n"][::-1]], "uv": p["uv"][::-1], "i": p["i"], "bake": False, "c": p["c"]})
    asm("belly")
    for z, w, l in ((0.90, 0.70, 0.90), (-0.80, 0.60, 0.60), (-3.20, 0.70, 0.90)):
        box(n, (0, S.sec(z)[1] - 0.004, z), (w, 0.014, l), hull([["edgebolts", 0.03, 0.10, 0.006]], density=0.8))
    box(n, (0, 0.590, -2.050), (0.300, 0.050, 0.420), DARKP)   # cargo hook
    pipe(n, [(0, 0.580, -2.00), (0, 0.500, -2.02), (0, 0.470, -2.08), (0, 0.505, -2.13), (0, 0.540, -2.10)], 0.020, STEELP, sides=8)
    turned(n, (0, 0, 2.05), (0, -1, 0), [(0.10, -0.63), (0.10, -0.575), (0.07, -0.555)], BLACKP, 16)
    disc(n, (0, 0.560, 2.05), (0, -1, 0), 0.072, part((214, 216, 206), [["headlamp", 0.06]], s="glass", density=2.4, dirt=0.1, noedge=True), 16)
    for s, c in ((1, (170, 40, 34)), (-1, (40, 150, 70))):
        cyl(n, (s * 2.405, 2.250, -1.02), (s * 2.470, 2.250, -1.02), 0.030, part(c, s="glass", density=2.0, dirt=0.1), n=12, r1=0.018)
    asm("beacon")
    turned(n, (0, 0, -4.70), (0, 1, 0), [(0.060, 2.85), (0.060, 2.905), (0.048, 2.930), (0.044, 2.985), (0.0, 3.000)], part((164, 38, 32), s="glass", density=1.8, dirt=0.1), 14)


# ------------------------------------------------------------------ rotors

HUB, R_TIP, CHORD = (0.0, 3.775, -2.050), 8.150, 0.560


def spin(n, first, k, count, axis, centre):
    """Copies of a rotor's first arm round its axis, on the same patches."""
    a, c = norm(axis), v3(centre)
    for i in range(1, count):
        t = 2 * math.pi * i / count
        kx = np.array([(0, -a[2], a[1]), (a[2], 0, -a[0]), (-a[1], a[0], 0)])
        r = np.eye(3) + math.sin(t) * kx + (1 - math.cos(t)) * kx @ kx
        for p in first:
            K.NODES[n].append({"p": [r @ (v - c) + c for v in p["p"]], "n": [r @ v for v in p["n"]], "uv": p["uv"], "i": p["i"], "bake": False, "c": p["c"]})


def rotor(n="rotor"):
    asm("hub")
    h, up = v3(HUB), v3((0, 1, 0))
    turned(n, h, (0, 1, 0), [(0.0, -0.232), (0.130, -0.230), (0.250, -0.200), (0.265, -0.100), (0.265, 0.080), (0.200, 0.130), (0.170, 0.190), (0.0, 0.195)], part(HUBC, [["ring_bolts", 0.09]], s="metal", density=1.2, dirt=0.3), 24)
    before, g = len(K.NODES[n]), 0.35
    o, t = v3((math.sin(g), 0, math.cos(g))), v3((math.cos(g), 0, -math.sin(g)))
    C = lambda r, e=0.0, u=0.0: h + o * r + t * e + up * u
    loft(n, [section(C(r), t, up, w, e, min(w, e) * 0.3, 2) for r, w, e in ((0.22, 0.30, 0.20), (0.40, 0.24, 0.19), (0.46, 0.17, 0.15), (0.60, 0.17, 0.15), (0.66, 0.21, 0.17), (0.78, 0.21, 0.15), (0.90, 0.17, 0.10))], HUBP, smoothed=0.5)
    cyl(n, C(0.53, 0, -0.130), C(0.53, 0, 0.130), 0.050, STEELP, n=12)
    for e in (0.055, -0.055):
        cyl(n, C(0.84, e, -0.085), C(0.84, e, 0.085), 0.026, STEELP, n=10)
    loft(n, [section(C(0.56, e), o, up, w, 0.055, 0.012, 1) for e, w in ((0.05, 0.13), (0.27, 0.06))], HUBP, smoothed=0.5)
    pipe(n, [C(0.56, 0.255, 0.0), h + o * 0.300 + t * 0.245 - up * 0.330], 0.020, STEELP, sides=8)
    for p in (C(0.56, 0.255, 0.0), h + o * 0.300 + t * 0.245 - up * 0.320):
        cyl(n, p - t * 0.030, p + t * 0.030, 0.030, HUBP, n=10)
    pipe(n, [C(0.66, -0.09, 0.03), C(0.32, -0.26, 0.03)], 0.034, part((52, 53, 54), s="metal", density=1.2), sides=9)
    pipe(n, [C(0.14, 0.05, 0.19), C(0.34, 0.05, 0.215), C(0.58, 0.03, 0.17), C(0.80, 0.02, 0.10)], 0.011, part((60, 60, 58), [["hose"]], s="rubber", density=1.2), sides=6)
    # absorber arm above the hub
    loft(n, [section(C(r, 0, 0.250) + (t * 0.0), t, up, w, 0.036, 0.010, 1) for r, w in ((0.0, 0.20), (0.24, 0.13), (0.40, 0.11))], HUBP, smoothed=0.5)
    turned(n, C(0.420, 0, 0.250), (0, 1, 0), [(0.0, -0.070), (0.085, -0.066), (0.085, 0.066), (0.0, 0.070)], part((56, 57, 57), s="metal", density=1.2, dirt=0.3), 14)
    asm("blade")
    prof = [(-0.70, 0.0), (-0.45, 0.034), (-0.10, 0.062), (0.12, 0.062), (0.245, 0.038), (0.295, 0.0), (0.245, -0.030), (0.10, -0.044), (-0.20, -0.036), (-0.48, -0.016)]
    rows = ((0.86, 0.22, 1.4, 9, 0), (1.10, 0.28, 1.3, 9, 0), (1.45, 0.80, 1.0, 8.6, 0), (1.62, 1.0, 1.0, 8.4, 0), (3.40, 1.0, 0.92, 5.4, 0), (5.20, 1.0, 0.84, 2.2, 0), (7.00, 1.0, 0.76, -0.6, 0), (7.58, 1.0, 0.72, -1.2, 0), (R_TIP, 0.92, 0.55, -2.0, -0.20))
    rings = []
    for r, w, thick, twist, sweep in rows:
        tw = math.radians(twist)
        ct, st = t * math.cos(tw) + up * math.sin(tw), up * math.cos(tw) - t * math.sin(tw)
        p = C(r, sweep, 0.0)
        rings.append([p + ct * (c * CHORD * w) + st * (y * CHORD * thick) for c, y in prof])
    loft(n, rings, part((40, 41, 42), [["rotor_blade2"]], s="rubber", density=0.50, dirt=0.15, noedge=True), smoothed=0.3)
    spin(n, K.NODES[n][before:], 0, 4, up, h)
    asm("mast")
    turned(n, h, (0, 1, 0), [(0.110, -0.560), (0.110, -0.200)], part((108, 110, 108), s="metal", density=0.9, dirt=0.3), 18)
    turned(n, h, (0, 1, 0), [(0.110, -0.410), (0.330, -0.395), (0.345, -0.330), (0.110, -0.295)], part((88, 90, 86), [["ring_bolts", 0.12]], s="metal", density=1.1, dirt=0.3), 24)


def tail_rotor(n="tail_rotor"):
    asm("tail_hub")
    c, a = v3(HUB_T), v3((-math.cos(math.radians(CANT)), -math.sin(math.radians(CANT)), 0))
    turned(n, c, a, [(0.0, -0.112), (0.080, -0.110), (0.110, -0.090), (0.110, 0.030), (0.070, 0.050), (0.060, 0.110), (0.0, 0.115)], HUBP, 16)
    before = len(K.NODES[n])
    o = v3((0, 0, 1))
    t = np.cross(a, o)
    C = lambda r, e=0.0, u=0.0: c + o * r + t * e + a * u
    pipe(n, [C(0.20, 0.10, 0.02), C(0.12, 0.07, 0.085), C(0.03, 0.02, 0.095)], 0.012, STEELP, sides=6)
    asm("tail_blade")
    prof = [(-0.62, 0.0), (-0.40, 0.040), (-0.05, 0.070), (0.20, 0.060), (0.36, 0.0), (0.20, -0.050), (-0.05, -0.055), (-0.40, -0.025)]
    rings = []
    for r, w, th, tw in ((0.08, 0.40, 1.6, 12), (0.30, 0.45, 1.5, 12), (0.46, 1.0, 1.0, 11), (1.20, 1.0, 0.9, 5), (1.70, 1.0, 0.8, 1), (1.78, 0.92, 0.4, 0)):
        q = math.radians(tw)
        ct, st = t * math.cos(q) + a * math.sin(q), a * math.cos(q) - t * math.sin(q)
        rings.append([C(r) + ct * (k * 0.26 * w) + st * (y * 0.26 * th) for k, y in prof])
    loft(n, rings, part((40, 41, 42), [["tail_blade"]], s="rubber", density=0.9, dirt=0.15, noedge=True), smoothed=0.3)
    spin(n, K.NODES[n][before:], 0, 4, a, c)


def build():
    fuselage(B)
    glazing(B)
    doors(B)
    gun_arms(B)
    deck(B)
    T.both(nacelle, B)
    T.both(wing, B)
    rockets(B)
    cannon()
    tail(B)
    gear(B)
    sight()
    nose_fit(B)
    fittings(B)
    rotor()
    tail_rotor()

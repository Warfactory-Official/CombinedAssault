"""Outside of the M1129: hull shell, bolt-on armour, deck gear, hatches, ramp, wheels. Built by model_m1129.py."""
import math

import numpy as np

import truck_kit as T
from truck_kit import K, asm, band, box, cyl, disc, grown, lathe, linear, loft, norm, normal_at, paint, pipe, rim, rot, rounded, skin, v3
from ural_outer import BLACKP, CHASSISP, DARKP, PLAIN, RUBBERP, STEELP, dense, part, turned

GREEN = (84, 91, 65)
H = "hull"
AXLES, TRACK, WHEEL_R = (1.956, 0.785, -0.548, -1.741), 1.104, 0.535
SILL, WAIST, WIDE, LEAN = 0.50, 1.28, 1.31, 0.125
TUB = 0.76
NOSE_Z, NOSE_X = 3.40, 0.96
CREASES = (0.33, 0.44, 1.12, 1.18, 2.24)
TOP = linear([(-3.40, 2.16), (0.33, 2.16), (0.44, 2.01), (1.12, 1.99), (1.18, 1.95), (2.24, 1.76), (NOSE_Z, 1.42)])
FOLD = 0.374                                  # hinge between the two halves of a roof door
WELL = (0.742, -2.98, -0.91)                 # half width, rear, front
CUPOLA, CUPOLA_R = (-0.544, -0.39), 0.300
DRIVER, DRIVER_R = (0.460, 1.500), 0.265
RAMP_FOOT = 0.600


def opening(d=0.0):
    """Rear doorway, upper corners cut off; d metres smaller."""
    q = [(-0.700, RAMP_FOOT), (0.700, RAMP_FOOT), (0.700, 1.600), (0.440, 1.970), (-0.440, 1.970), (-0.700, 1.600)]
    return rounded(grown(q, -d), 0.040, 3)


def hull(d=(), density=1.0, **kw):
    return paint(GREEN, "flat2", list(d), density=density, body=True, **{"dirt": 1.0, **kw})


GREENP = hull(density=0.8)
OUT = (1, LEAN, 0)


def side(z, y, d=0.0):
    return v3((WIDE - LEAN * (y - WAIST), y, z)) + norm(OUT) * d


def edge(z):
    """Half width of the upper deck."""
    return side(z, TOP(z))[0] if z <= 2.24 else float(np.interp(z, (2.24, NOSE_Z), (side(0, 1.76)[0], NOSE_X)))


def top(x, z, d=0.0):
    s = (TOP(z + 0.004) - TOP(z - 0.004)) / 0.008
    return v3((x, TOP(z), z)) + norm((0, 1, -s)) * d


def back_z(y):
    return float(np.interp(y, (SILL, WAIST, 2.16), (-2.96, -3.08, -3.22)))


def rear(x, y, d=0.0):
    return v3((x, y, back_z(y))) + norm((0, -0.14, -1)) * d


def lower(x, s, d=0.0):
    """Nose under the bar, s metres down from it."""
    pts = [(0.0, 1.19, NOSE_Z), (0.646, 0.82, 2.87), (0.912, 0.67, 2.65), (1.257, SILL, 2.35)]
    q = [p[0] for p in pts]
    return v3((x, np.interp(s, q, [p[1] for p in pts]), np.interp(s, q, [p[2] for p in pts]))) + norm((0, -0.80, 0.60)) * d


def plate(n, F, outline, t, spec, out, side_spec=None, ch=0.010, mirror=None, us=(), vs=(), holes=()):
    """Raised plate on a surface F(u, v, d), its upper edge broken."""
    outline = T.split([tuple(p) for p in outline], us, vs)
    small = grown(outline, -ch)
    out = v3(out)
    A, B, C = [v3(F(*p, 0.0)) for p in outline], [v3(F(*p, t - ch)) for p in outline], [v3(F(*p, t)) for p in small]
    mid = sum(C) / len(C)
    e = side_spec or GREENP
    away = lambda p: (p - mid) - norm(out) * np.dot(p - mid, norm(out))
    band(n, A, B, e, mirror, True, out=away, smoothed=False)
    band(n, B, C, e, mirror, True, out=lambda p: norm(away(p)) + norm(out), smoothed=False)
    skin(n, lambda u, v: F(u, v, t), small, spec, out, us=us, vs=vs, mirror=mirror, holes=holes)


def rect(u0, v0, u1, v1, c=0.0):
    q = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
    return q if not c else [(u0 + c, v0), (u1 - c, v0), (u1, v0 + c), (u1, v1 - c), (u1 - c, v1), (u0 + c, v1), (u0, v1 - c), (u0, v0 + c)]


def ring(c, r, n=24):
    return [(c[0] + r * math.sin(2 * math.pi * k / n), c[1] + r * math.cos(2 * math.pi * k / n)) for k in range(n)]


def grab(n, F, a, b, h=0.055, r=0.009, mirror=None):
    pipe(n, [F(*a), F(*a, h), F(*b, h), F(*b)], r, GREENP, sides=6, mirror=mirror, caps=False)


# ------------------------------------------------------------------ shell

def shell(n):
    asm("side")
    wall = [(-3.08, WAIST), (2.22, WAIST), (2.24, 1.76), (1.18, 1.95), (1.12, 1.99), (0.44, 2.01), (0.33, 2.16), (-3.22, 2.16)]
    skin(n, side, wall, hull([["hull_side"]], density=0.8), OUT, us=[-2.4, -1.4, -0.4, 0.33, 0.44, 1.12, 1.18], vs=[1.70], mirror=n)
    a, b, c, d = v3((WIDE, WAIST, 2.22)), side(2.24, 1.76), v3((NOSE_X, 1.42, NOSE_Z)), v3((NOSE_X, 1.19, NOSE_Z))
    g, h = v3((1.05, 0.82, 2.87)), v3((1.05, 0.67, 2.65))
    T.fan(n, [a, b, c, d], hull([["corner_weld"]]), (1, 0.1, 0.4), mirror=n)
    T.fan(n, [a, d, g, h], hull([["corner_weld"]]), (1, -0.4, 0.3), mirror=n)
    T.fan(n, [a, h, v3((TUB, 0.67, 2.65)), v3((TUB, WAIST, 2.22))], part((62, 66, 48), s="metal", density=0.6, dirt=1.5), (0, -0.4, -1), mirror=n)
    T.fan(n, [h, v3((TUB, 0.67, 2.65)), v3((TUB, SILL, 2.35))], hull(density=0.6), (0.6, -1, 0), mirror=n)
    asm("roof")
    zs = [-3.22, 0.33]
    skin(n, top, [(-1.20, zs[0]), (1.20, zs[0]), (1.20, zs[1]), (-1.20, zs[1])], hull([["roof_main"]], density=0.95), (0, 1, 0),
         holes=[rect(-WELL[0], WELL[1], WELL[0], WELL[2]), ring(CUPOLA, CUPOLA_R)], us=[-1.0, 0.0, 1.0], vs=[-2.0, -0.8])
    q = [(edge(z), z) for z in (0.33, 0.44, 1.12, 1.18, 2.24, NOSE_Z)]
    skin(n, top, [(-x, z) for x, z in q[::-1]] + q, hull([["deck_front"]], density=0.95), (0, 1, 0.2), holes=[ring(DRIVER, DRIVER_R)], us=[-0.6, 0.0, 0.9], vs=CREASES)
    asm("nose")
    skin(n, lower, [(-0.96, 0), (0.96, 0), (1.05, 0.646), (1.05, 0.912), (TUB, 1.257), (-TUB, 1.257), (-1.05, 0.912), (-1.05, 0.646)], hull([["nose_low"]], density=0.8), (0, -0.7, 1), vs=[0.646, 0.912])
    prof = [(1.180, NOSE_Z - 0.04), (1.215, 3.500), (1.245, 3.525), (1.385, 3.525), (1.425, 3.490), (1.432, NOSE_Z - 0.03)]
    loft(n, [[v3((x * k, y, z)) for y, z in prof] for x, k in ((-1, 0.962), (1, 0.962))], hull([["nose_bar"]]), closed=True, smoothed=0.8)
    asm("tub")
    tub = [(-2.96, SILL), (2.35, SILL), (2.65, 0.67), (2.22, WAIST), (-3.08, WAIST)]
    skin(n, lambda z, y: v3((TUB, y, z)), tub, part((58, 62, 45), [["tub_side"]], s="metal", density=0.6, dirt=1.5), (1, 0, 0), mirror=n)
    skin(n, lambda x, z: v3((x, SILL, z)), [(-TUB, -2.96), (TUB, -2.96), (TUB, 2.35), (-TUB, 2.35)], part((58, 62, 45), s="metal", density=0.3, dirt=1.5), (0, -1, 0))
    skin(n, lambda x, z: v3((x, WAIST, z)), [(TUB, -3.08), (WIDE, -3.08), (WIDE, 2.22), (TUB, 2.22)], part((56, 60, 44), [["wheelhouse"]], s="metal", density=0.5, dirt=1.5), (0, -1, 0), mirror=n)
    asm("rear")
    hole = opening()
    skin(n, rear, [(-TUB, SILL), (TUB, SILL), (TUB, WAIST), (WIDE, WAIST), (1.20, 2.16), (-1.20, 2.16), (-WIDE, WAIST), (-TUB, WAIST)], hull([["rear_face"]], density=0.95), (0, 0.1, -1), holes=[hole], vs=[WAIST])
    rim(n, rear, hole, lambda x, y: rear(x, y, -0.072), hull(density=0.6), (0, 0, -1), vs=[WAIST], facing=-1)
    stop = opening(0.045)
    skin(n, lambda x, y: rear(x, y, -0.072), hole, RUBBERP, (0, 0, -1), holes=[stop], vs=[WAIST])


# ------------------------------------------------------------------ bolt-on armour

ROWS = ((1.310, 1.705), (1.725, 2.125))
JOINTS = (-3.02, -2.24, -1.46, -0.68, 0.10)


def armour(n):
    asm("armour")
    spec = lambda k: hull([["tile", k]], density=1.05)
    for j, (y0, y1) in enumerate(ROWS):
        for i, (a, b) in enumerate(zip(JOINTS, JOINTS[1:])):
            plate(n, side, rect(a + 0.010, y0, b - 0.010, y1, 0.018), 0.045, spec(j), OUT, mirror=n)
    plate(n, side, rect(0.110, 1.310, 1.060, 1.705, 0.018), 0.045, spec(0), OUT, mirror=n)
    plate(n, side, rect(1.080, 1.310, 2.170, 1.705, 0.018), 0.045, spec(0), OUT, mirror=n)
    plate(n, side, [(0.110, 1.725), (1.240, 1.725), (1.240, 1.905), (1.110, 1.958), (0.415, 1.980), (0.300, 2.125), (0.110, 2.125)], 0.045, spec(1), OUT, mirror=n)
    plate(n, side, [(1.260, 1.725), (2.160, 1.725), (2.160, 1.745), (1.260, 1.905)], 0.045, hull(density=0.8), OUT, mirror=n, ch=0.006)
    # glacis tiles, two by two
    for u0, u1 in ((0.012, 0.500), (0.515, 0.985)):
        x = lambda u, z: min(u, edge(z) - 0.045)
        plate(n, top, [(x(u0, 2.29), 2.29), (x(u1, 2.29), 2.29), (x(u1, 2.96), 2.96), (x(u0, 2.96), 2.96)], 0.035, hull([["tile", 2]]), (0, 1, 0.3), mirror=n)
    for s0, s1 in ((0.050, 0.600),):
        plate(n, lower, [(0.012, s0), (0.900, s0), (0.960, s1), (0.012, s1)], 0.035, hull([["tile", 2]], density=0.8), (0, -0.8, 0.6), mirror=n)


# ------------------------------------------------------------------ front

def lamps(n):
    """Port cluster; its twin is reflected."""
    asm("lamps")
    x, z = 0.760, 3.165
    c = top(x, z, 0.095)
    box(n, c, (0.300, 0.150, 0.110), hull([["corners", 0.020, 0.008]]), ch=0.022)
    turned(n, c + (0.066, 0, 0.050), (0, 0, 1), [(0.062, 0.0), (0.064, 0.030), (0.054, 0.036)], BLACKP, 18)
    disc(n, c + (0.066, 0, 0.080), (0, 0, 1), 0.056, part((206, 208, 200), [["headlamp", 0.056]], s="glass", density=2.4, dirt=0.1, noedge=True), 18)
    turned(n, c + (-0.072, 0.022, 0.050), (0, 0, 1), [(0.040, 0.0), (0.040, 0.022), (0.032, 0.026)], BLACKP, 14)
    disc(n, c + (-0.072, 0.022, 0.073), (0, 0, 1), 0.034, part((214, 124, 36), [["pf_lens", 0.034]], s="glass", density=2.2, dirt=0.1, noedge=True), 14)
    box(n, c + (-0.072, -0.044, 0.058), (0.076, 0.028, 0.012), part((26, 28, 27), s="glass", density=1.6))
    for y in (-0.062, 0.088):
        a = c + (0, y, 0)
        pipe(n, [a + (-0.165, 0, -0.05), a + (-0.165, 0, 0.120), a + (0.165, 0, 0.120), a + (0.165, 0, -0.05)], 0.010, GREENP, sides=6)
    for dx in (-0.165, 0.0, 0.165):
        pipe(n, [c + (dx, -0.095, 0.118), c + (dx, 0.090, 0.120)], 0.009, GREENP, sides=6)


def front(n):
    T.both(lamps, n)

    def hooks(n):
        asm("hooks")
        for x, s in ((0.520, 0.200), (0.720, 0.780)):
            p, q = lower(x, s, 0.030), normal_at(lower, x, s)
            box(n, p + (0, -0.02, 0.02), (0.070, 0.110, 0.100), hull(density=0.9), r=rot(0, 40, 0))
            pipe(n, [p + (0.052, 0.0, 0.050), p + (0.052, -0.035, 0.135), p + (0.028, -0.055, 0.165), p + (-0.028, -0.055, 0.165), p + (-0.052, -0.035, 0.135), p + (-0.052, 0.0, 0.050)], 0.015, STEELP, sides=7)
        # mirror
        asm("mirrors")
        a = side(2.10, 1.740, 0.0)
        pipe(n, [a, a + (0.120, 0.060, 0.050), a + (0.170, 0.260, 0.060)], 0.011, BLACKP, sides=6)
        box(n, a + (0.175, 0.350, 0.062), (0.150, 0.230, 0.040), part((40, 42, 38), s="rubber", density=1.0), faces={"-z": part((150, 160, 164), [["mirror_glass"]], s="glass", density=1.2, dirt=0.1)}, ch=0.022)
    T.both(hooks, n)
    asm("winch")
    box(n, (0, 1.315, 3.532), (0.400, 0.100, 0.030), part((44, 46, 40), s="metal", density=1.2), skip=("-z",))
    for y in (1.290, 1.340):
        cyl(n, (-0.150, y, 3.555), (0.150, y, 3.555), 0.018, STEELP, n=10)
    pipe(n, [(0, 1.315, 3.550), (0, 1.300, 3.590), (0.03, 1.240, 3.600), (0, 1.200, 3.590), (-0.03, 1.240, 3.585), (0, 1.285, 3.570)], 0.012, STEELP, sides=6)
    asm("tow_cable")
    path = [top(x, z, 0.055 + 0.012 * math.sin(6 * x)) for x, z in ((-0.90, 2.62), (-0.70, 3.02), (-0.40, 3.08), (0.0, 3.05), (0.40, 3.08), (0.62, 3.02), (0.70, 2.70), (0.55, 2.42))]
    fine = [path[0]] + [p for a, b, c, d in zip([path[0]] + path, path, path[1:], path[2:] + [path[-1]]) for p in
                        [0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3) for t in (0.33, 0.66, 1.0)]]
    pipe(n, fine, 0.014, part((82, 80, 74), [["cable_lay"]], s="metal", density=1.2, dirt=0.8), sides=6)
    for x, z in ((-0.52, 3.06), (0.20, 3.06), (0.70, 2.80)):
        box(n, top(x, z, 0.045), (0.050, 0.070, 0.060), GREENP)
    # engine cover to starboard: raised frame, slats between
    asm("engine_deck")
    spec = hull([["cover"]], density=1.0)
    plate(n, top, rect(-1.130, 0.500, -0.170, 1.100, 0.02), 0.040, spec, (0, 1, 0))
    plate(n, top, rect(-1.130, 1.210, -0.170, 2.190, 0.02), 0.030, spec, (0, 1, 0.2))
    for z0, z1, x0, x1 in ((1.300, 2.090, -1.060, -0.680), (1.300, 2.090, -0.630, -0.250), (0.580, 1.020, -1.060, -0.250)):
        F = lambda x, z, d=0.0: top(x, z, 0.030 + d) if z0 > 1.2 else top(x, z, 0.040 + d)
        skin(n, lambda x, z: F(x, z, 0.002), rect(x0, z0, x1, z1), part((20, 21, 20), s="metal", density=0.5), (0, 1, 0))
        k = int((z1 - z0) / 0.062)
        for i in range(k):
            z = z0 + (i + 0.5) * (z1 - z0) / k
            box(n, F((x0 + x1) / 2, z, 0.014), (x1 - x0, 0.007, 0.048), GREENP, r=rot(0, 38, 0), skip=("-x", "+x"))
        for a, b in (((x0, z0), (x1, z0)), ((x0, z1), (x1, z1))):
            p, q = F(*a, 0.014), F(*b, 0.014)
            box(n, (p + q) / 2, (x1 - x0 + 0.04, 0.034, 0.022), GREENP)
        for x in (x0, x1):
            p, q = F(x, z0, 0.014), F(x, z1, 0.014)
            box(n, (p + q) / 2, (0.022, 0.034, float(np.linalg.norm(q - p))), GREENP, r=rot(0, math.degrees(math.atan2(p[1] - q[1], q[2] - p[2])), 0))
    asm("exhaust")
    before = len(K.NODES[n])
    m = lambda z, y, d: T.flip_x(side(z, y, d))
    a, b = m(0.420, 1.850, 0.120), m(1.120, 1.850, 0.120)
    cyl(n, a, b, 0.075, part((92, 70, 52), [["rust_pipe"]], s="metal", density=1.0, dirt=0.6), n=16)
    pipe(n, [b, b + (0, 0, 0.060), b + (-0.030, 0.020, 0.120), b + (-0.085, 0.050, 0.160)], 0.040, part((74, 58, 46), s="metal", density=0.9), sides=10)
    for z in np.linspace(0.460, 1.080, 8):
        q = [m(z, 1.850, 0.120) + (math.cos(t) * -0.100, math.sin(t) * 0.105, 0) for t in np.linspace(-1.75, 1.75, 8)]
        pipe(n, q, 0.007, GREENP, sides=5)
    for t in (-0.9, 0.0, 0.9):
        pipe(n, [m(z, 1.850, 0.120) + (math.cos(t) * -0.107, math.sin(t) * 0.112, 0) for z in (0.440, 1.100)], 0.007, GREENP, sides=5)
    T.decal(n, before)


# ------------------------------------------------------------------ roof

def periscope(n, c, yaw, w=0.150, h=0.078, dp=0.095):
    m = rot(yaw, 0, 0)
    box(n, v3(c) + (0, h / 2, 0), (w, h, dp), GREENP, r=m, skip=("-y",))
    box(n, v3(c) + m @ v3((0, h * 0.54, dp / 2 + 0.003)), (w * 0.80, h * 0.58, 0.008), part((34, 48, 52), [["glint"]], s="glass", density=2.0, dirt=0.1), r=m, skip=("-z",))
    box(n, v3(c) + m @ v3((0, h + 0.006, 0.012)), (w + 0.016, 0.012, dp + 0.030), GREENP, r=m)


def lid(n, c, r, y, spec):
    """Round hatch, domed, closed; c its (x, z)."""
    p = v3((c[0], y, c[1]))
    lathe(n, p, (0, 1, 0), [(0.0, 0.052), (r * 0.55, 0.050), (r * 0.90, 0.040), (r, 0.026), (r, 0.0)], spec, 28)
    disc(n, p, (0, -1, 0), r, part((186, 188, 178), [["lid_under"]], s="flat2", density=1.0, dirt=0.1), 28)


def roof(n):
    asm("cupola")
    c = v3((CUPOLA[0], 2.16, CUPOLA[1]))
    turned(n, c, (0, 1, 0), [(0.400, 0.0), (0.396, 0.050), (0.345, 0.072), (0.318, 0.072)], hull([["bolt_ring_n", 20]]), 28)
    turned(n, c, (0, 1, 0), [(CUPOLA_R, 0.0), (0.318, 0.072)], GREENP, 28, inward=True)
    for a in (-78, -39, 0, 39, 78, 128, -128):
        d = rot(a, 0, 0) @ v3((0, 0, 1))
        periscope(n, c + d * 0.415 + (0, 0.004, 0), a)
    lid("cupola_hatch", CUPOLA, 0.316, 2.236, hull([["hatch_top"]], density=1.2))
    for s in (1, -1):
        box("cupola_hatch", c + (s * 0.085, 0.092, -0.330), (0.040, 0.034, 0.100), GREENP)
        box(n, c + (s * 0.085, 0.050, -0.420), (0.052, 0.100, 0.060), GREENP)
    cyl(n, c + (-0.130, 0.095, -0.390), c + (0.130, 0.095, -0.390), 0.014, STEELP, n=8)
    pipe("cupola_hatch", [c + (-0.07, 0.110, 0.130), c + (-0.07, 0.150, 0.130), c + (0.07, 0.150, 0.130), c + (0.07, 0.110, 0.130)], 0.009, GREENP, sides=6)

    asm("skate_rail")
    g = "mg_ring"
    lathe(g, c, (0, 1, 0), [(0.462, 0.196), (0.494, 0.196), (0.494, 0.166), (0.462, 0.166), (0.462, 0.196)], hull(density=0.9), 32)
    for a in range(20, 380, 40):
        d = rot(a, 0, 0) @ v3((0, 0, 1))
        pipe(n, [c + d * 0.505, c + d * 0.505 + (0, 0.110, 0), c + d * 0.480 + (0, 0.160, 0)], 0.012, GREENP, sides=6)
    p = c + (0, 0, 0.478)
    box(g, p + (0, 0.205, 0), (0.120, 0.044, 0.080), CHASSISP)
    turned(g, p + (0, 0.225, 0), (0, 1, 0), [(0.032, 0.0), (0.030, 0.070), (0.022, 0.080), (0.022, 0.125)], CHASSISP, 14)
    box(g, p + (0, 0.352, 0), (0.060, 0.016, 0.110), CHASSISP)
    for sx in (1, -1):
        box(g, p + (sx * 0.026, 0.378, 0.030), (0.008, 0.052, 0.040), CHASSISP)
    T.decal(g, 0)

    asm("driver_hatch")
    s = math.degrees(math.atan2(0.19, 1.06))
    m = rot(0, s, 0)
    at = lambda d, h: top(DRIVER[0], DRIVER[1]) + m @ v3((d[0], h, d[1]))
    axis = m[:, 1]
    turned(n, at((0, 0), -0.012), axis, [(0.335, 0.0), (0.332, 0.040), (0.300, 0.054), (0.275, 0.054)], hull([["bolt_ring_n", 16]]), 28)
    turned(n, at((0, 0), -0.030), axis, [(DRIVER_R - 0.004, 0.0), (0.275, 0.072)], GREENP, 28, inward=True)
    p = at((0, 0), 0.044)
    lathe("driver_hatch", p, axis, [(0.0, 0.040), (0.150, 0.038), (0.250, 0.030), (0.278, 0.018), (0.278, 0.0)], hull([["hatch_top"]], density=1.2), 28)
    disc("driver_hatch", p, -axis, 0.278, part((186, 188, 178), [["lid_under"]], s="flat2", density=1.0, dirt=0.1), 28)
    for a in (-42, 0, 42):
        d = rot(a, 0, 0) @ v3((0, 0, 1))
        periscope(n, at((d[0] * 0.390, d[2] * 0.390), -0.010), a, w=0.200, h=0.092)
    box(n, at((0.0, -0.345), 0.035), (0.200, 0.070, 0.060), GREENP, r=m)
    box("driver_hatch", at((0.0, -0.290), 0.076), (0.120, 0.026, 0.110), GREENP, r=m)

    asm("roof_box")
    F = lambda x, z, d=0.0: top(x, z, d)
    plate(n, F, rect(0.130, -0.690, 1.060, -0.040, 0.03), 0.075, hull([["cover"]]), (0, 1, 0))
    for x in (0.330, 0.860):
        grab(n, lambda x, z, d=0.0: top(x, z, 0.075 + d), (x - 0.070, -0.110), (x + 0.070, -0.110), 0.040)
    plate(n, F, rect(-1.080, 0.040, -0.080, 0.290, 0.02), 0.030, hull([["cover"]]), (0, 1, 0))

    asm("smoke_launchers")
    for sx in (1, -1):
        b = v3((sx * 1.020, 2.16, 0.200))
        box(n, b + (0, 0.050, 0), (0.200, 0.100, 0.100), GREENP, skip=("-y",))
        for i in range(4):
            a = v3((sx * (0.955 + 0.045 * i), 2.215 + 0.045 * (i % 2), 0.200))
            d = norm((sx * (0.15 + 0.22 * i), 0.62, 0.95))
            cyl(n, a, a + d * 0.200, 0.037, part((46, 48, 44), s="metal", density=1.0), n=12, cap1=part((24, 25, 24), s="rubber", density=1.0))
    asm("antennas")
    for x, z in ((1.080, -0.790), (-1.090, -0.800)):
        p = v3((x, 2.16, z))
        box(n, p + (0, 0.020, 0), (0.130, 0.040, 0.130), GREENP, skip=("-y",))
        turned(n, p + (0, 0.040, 0), (0, 1, 0), [(0.050, 0.0), (0.050, 0.050), (0.030, 0.070), (0.034, 0.090), (0.028, 0.110), (0.032, 0.130), (0.016, 0.190), (0.0, 0.195)], RUBBERP, 12)
        pipe(n, [p + (0, 0.20, 0), p + (0, 1.10, -0.02), p + (0, 1.95, -0.12)], 0.006, BLACKP, sides=5)

    asm("well_coaming")
    w, z0, z1 = WELL
    for x in (w + 0.030, -w - 0.030):
        box(n, (x, 2.172, (z0 + z1) / 2), (0.036, 0.024, z1 - z0 + 0.09), GREENP, skip=("-y",))
    for z in (z0 - 0.030, z1 + 0.030):
        box(n, (0, 2.172, z), (2 * w + 0.024, 0.024, 0.036), GREENP, skip=("-y",))
    seal = rect(-w, z0, w, z1)
    band(n, [v3((x, TOP(z) - 0.004, z)) for x, z in seal], [v3((x, 2.186, z)) for x, z in seal], RUBBERP, closed=True, out=lambda p: p - v3((0, p[1], (z0 + z1) / 2)))
    for sx, name in ((1, "hatch_l"), (-1, "hatch_r")):
        asm("mortar_hatches")
        for leaf, x0, x1 in ((name, FOLD + 0.002, w + 0.010), (name + "_fold", 0.004, FOLD - 0.002)):
            lo, hi = sorted((sx * x0, sx * x1))
            lay = lambda x, z, d=0.0: v3((x, 2.186 + d, z))
            foot = rect(lo, z0 - 0.010, hi, z1 + 0.010, 0.010)
            plate(leaf, lay, foot, 0.034, hull([["leaf"]], density=1.0), (0, 1, 0))
            skin(leaf, lay, foot, hull([["leaf_under"]], density=0.8, dirt=0.3), (0, -1, 0))
            up = lambda x, z, d=0.0: v3((x, 2.220 + d, z))
            for a, b in ((-2.930, -2.330), (-2.250, -1.640), (-1.560, -0.960)):
                plate(leaf, up, rect(lo + 0.055, a, hi - 0.055, b, 0.03), 0.012, hull([["pressed"]], density=1.0), (0, 1, 0), ch=0.010)
            for z in (-2.29, -1.60):
                turned(leaf, (lo + 0.10, 2.219, z), (0, 1, 0), [(0.026, 0.0), (0.026, 0.020), (0.016, 0.030), (0.0, 0.030)], RUBBERP, 10)
                turned(leaf, (hi - 0.10, 2.219, z), (0, 1, 0), [(0.026, 0.0), (0.026, 0.020), (0.016, 0.030), (0.0, 0.030)], RUBBERP, 10)
        for z in (-2.75, -1.945, -1.14):
            cyl(name, (sx * (w + 0.012), 2.212, z - 0.075), (sx * (w + 0.012), 2.212, z + 0.075), 0.022, STEELP, n=10)
            cyl(name, (sx * FOLD, 2.226, z - 0.060), (sx * FOLD, 2.226, z + 0.060), 0.014, STEELP, n=8)
            box(n, (sx * (w + 0.052), 2.178, z), (0.070, 0.036, 0.190), GREENP, skip=("-y",))
        if sx > 0:                                                 # strip over the joint
            box("hatch_l_fold", (0.0, 2.226, (z0 + z1) / 2), (0.050, 0.010, z1 - z0), GREENP)
        for z in (-2.63, -1.26):
            grab(name + "_fold", lambda x, z, d=0.0: v3((x, 2.230 + d, z)), (sx * 0.120, z - 0.07), (sx * 0.120, z + 0.07), 0.034)
    asm("tarp")
    canvas = part((104, 100, 74), [["canvas"]], s="vinyl", density=1.0, dirt=0.8)
    R = []
    for k, z in enumerate(np.linspace(-2.88, -1.32, 13)):
        q = 0.060 + 0.010 * math.sin(2.3 * k) - 0.012 * (k % 4 == 2)
        R.append([v3((-1.005 + math.cos(t) * q * 1.15, 2.226 + math.sin(t) * q * 0.95, z)) for t in np.linspace(0, 2 * math.pi, 11)[:-1]])
    loft(n, R, canvas, smoothed=0.2)
    for z in (-2.62, -2.10, -1.58):
        lathe(n, (-1.005, 2.226, z), (0, 0, 1), [(0.078, 0.018), (0.078, -0.018)], part((70, 72, 52), s="rubber", density=1.0), 12)
    # stowage rails
    asm("rails")
    for sx in (1, -1):
        x = sx * 1.110
        posts = (-3.08, -2.45, -1.80, -1.15)
        for y in (2.250, 2.340):
            pipe(n, [(x, y, posts[0]), (x, y, posts[-1])], 0.010, GREENP, sides=6)
        for z in posts:
            pipe(n, [(x, 2.15, z), (x, 2.340, z)], 0.011, GREENP, sides=6)


# ------------------------------------------------------------------ sides and rear

def tools(n):
    asm("side_gear")
    # shovel, axe, crowbar to port
    ash = part((142, 112, 72), [["grain"]], s="wood", density=1.0, dirt=0.6)
    F = lambda z, y: side(z, y, 0.075)
    pipe(n, [F(-0.55, 1.530), F(0.28, 1.545)], 0.017, ash, sides=8)
    blade = [(0.27, 1.470), (0.46, 1.460), (0.56, 1.545), (0.46, 1.630), (0.27, 1.620)]
    plate(n, lambda u, v, d=0.0: side(u, v, 0.062 + d), blade, 0.012, STEELP, OUT, ch=0.004, side_spec=STEELP)
    pipe(n, [F(-0.55, 1.420), F(0.26, 1.405)], 0.016, ash, sides=8)
    plate(n, lambda u, v, d=0.0: side(u, v, 0.055 + d), [(0.23, 1.375), (0.31, 1.375), (0.36, 1.325), (0.40, 1.420), (0.36, 1.470), (0.31, 1.435), (0.23, 1.435)], 0.036, STEELP, OUT, ch=0.010, side_spec=STEELP)
    for z in (-0.44, 0.12):
        box(n, side(z, 1.475, 0.075), (0.050, 0.200, 0.030), part((52, 54, 40), s="rubber", density=1.0), r=rot(0, 0, 7.1))
    pipe(n, [T.flip_x(F(-0.62, 1.500)), T.flip_x(F(0.62, 1.500))], 0.014, STEELP, sides=6)
    for z in (-0.5, 0.5):
        box(n, T.flip_x(side(z, 1.500, 0.070)), (0.045, 0.060, 0.036), GREENP, r=rot(0, 0, -7.1))


def flanks(n):
    before = len(K.NODES[n])
    tools(n)
    T.decal(n, before)

    def steps(n):
        asm("steps")
        for y, z in ((1.480, -0.98), (1.900, -0.98)):
            p = side(z, y, 0.040)
            pipe(n, [p + (0, 0, -0.130), p + (0.085, 0, -0.130), p + (0.085, 0, 0.130), p + (0, 0, 0.130)], 0.012, GREENP, sides=6)
        for z, y in ((-2.70, 2.095), (-1.80, 2.095), (0.85, 1.935)):    # lifting eyes
            p = side(z, y, 0.045)
            pipe(n, [p + (0, 0, -0.040), p + (0.045, 0.020, -0.030), p + (0.045, 0.020, 0.030), p + (0, 0, 0.040)], 0.013, GREENP, sides=6)
        asm("arms")
        for z in AXLES:
            loft(n, [[v3((x, 0.545 + b * h, z + a * w)) for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))] for x, w, h in ((TUB - 0.02, 0.150, 0.045), (0.955, 0.060, 0.040))], CHASSISP, caps=(False, True), smoothed=0.9)
            cyl(n, (TUB - 0.02, 0.600, z), (0.965, 0.545, z), 0.032, STEELP, n=10)
            cyl(n, (0.850, 0.560, z - 0.100), (0.800, 1.260, z - 0.120), 0.048, part((52, 54, 48), s="metal", density=0.8, dirt=1.2), n=12)
            cyl(n, (0.838, 0.730, z - 0.104), (0.850, 0.560, z - 0.100), 0.030, STEELP, n=10)
    T.both(steps, n)


def can(n, c, yaw=0.0):
    """Fuel can, 20 litres."""
    m = rot(yaw, 0, 0)
    p = part((88, 92, 64), [["jerry"]], s="flat2", density=1.2, dirt=0.8)
    box(n, c, (0.340, 0.420, 0.150), p, r=m, ch=0.030)
    for x in (-0.05, 0.0, 0.05):
        q = lambda a, b: v3(c) + m @ v3((a, b, x))
        pipe(n, [q(-0.110, 0.205), q(-0.090, 0.245), q(0.060, 0.245), q(0.080, 0.205)], 0.009, p, sides=5, caps=False)
    cyl(n, v3(c) + m @ v3((0.125, 0.195, 0)), v3(c) + m @ v3((0.140, 0.245, 0)), 0.028, BLACKP, n=10)


def stern(n):
    def half(n):
        asm("tail_lamps")
        c = v3((0.960, 1.335, -3.150))
        box(n, c, (0.300, 0.110, 0.110), part((46, 48, 42), s="metal", density=1.0), faces={"-z": part((60, 20, 18), [["tail"]], s="glass", density=2.2, dirt=0.1)})
        asm("rear_hooks")
        for x, y in ((0.735, 0.900),):
            p = rear(x, y)
            box(n, p + (0, 0, -0.040), (0.050, 0.130, 0.090), GREENP)
            pipe(n, [p + (0.040, 0, -0.050), p + (0.040, -0.030, -0.130), p + (0, -0.045, -0.155), p + (-0.040, -0.030, -0.130), p + (-0.040, 0, -0.050)], 0.014, STEELP, sides=6)
        box(n, (0.985, 1.140, -3.090), (0.440, 0.270, 0.016), RUBBERP)
    T.both(half, n)
    asm("rear_bins")
    plate(n, rear, rect(0.730, 1.478, 1.185, 2.138, 0.03), 0.200, hull([["bin"]], density=1.1), (0, 0.1, -1), ch=0.022)
    for x in (0.820, 1.095):
        box(n, rear(x, 2.043, 0.210), (0.040, 0.090, 0.022), STEELP)
    asm("ramp")
    r = "ramp_door"
    q = opening(0.006)
    plate(r, lambda x, y, d=0.0: rear(x, y, d - 0.060), q, 0.085, hull([["ramp_out"]], density=1.1), (0, 0.1, -1), vs=[WAIST], ch=0.012)
    skin(r, lambda x, y: rear(x, y, -0.060), q, part((176, 178, 168), [["ramp_in"]], s="flat2", density=0.9, dirt=0.3), (0, 0, 1), vs=[WAIST])
    plate(r, lambda x, y, d=0.0: rear(x, y, 0.025 + d), rounded([(-0.420, 0.830), (0.260, 0.830), (0.260, 1.850), (-0.420, 1.850)], 0.07, 3), 0.022, hull([["door_out"]], density=1.1), (0, 0.1, -1), vs=[WAIST])
    for y in (1.02, 1.66):
        p = rear(0.285, y, 0.045)
        cyl(r, p - (0, 0.070, 0), p + (0, 0.070, 0), 0.019, STEELP, n=8)
    p = rear(-0.330, 1.330, 0.055)
    cyl(r, p, p + (0, 0, -0.030), 0.030, STEELP, n=12)
    box(r, p + (0.055, -0.010, -0.035), (0.150, 0.026, 0.018), STEELP, r=rot(0, 0, -10))
    for x in (-0.480, 0.0, 0.480):
        cyl(n, (x - 0.085, RAMP_FOOT - 0.010, -3.030), (x + 0.085, RAMP_FOOT - 0.010, -3.030), 0.030, STEELP, n=10)
    asm("cans")
    for z in (-3.235, -3.395):
        can(n, (-0.965, 1.690, z))
    c = v3((-0.965, 1.690, -3.315))
    box(n, c - (0, 0.216, 0), (0.390, 0.014, 0.350), GREENP)
    for y in (-0.150, 0.080):
        pipe(n, [c + (-0.188, y, 0.190), c + (-0.188, y, -0.172), c + (0.188, y, -0.172), c + (0.188, y, 0.190)], 0.009, GREENP, sides=6)
    for x in (-0.110, 0.110):
        pipe(n, [c + (x, 0.215, 0.170), c + (x, 0.225, -0.160), c + (x, 0.100, -0.176), c + (x, -0.205, -0.176)], 0.010, part((112, 104, 78), s="rubber", density=1.0), sides=4)


# ------------------------------------------------------------------ wheels

def wheel(n, c):
    asm("wheels")
    c = v3(c)
    R, w, bead = WHEEL_R, 0.158, 0.226
    T.tyre(n, c, R - 0.020, w, bead, part((40, 39, 37), [["sidewall", R, bead]], s="flat2", density=1.25, dirt=1.0, **PLAIN), part((24, 24, 23), [["grooves"]], s="flat2", density=0.7, dirt=1.0, **PLAIN), steps=28)
    lug = part((44, 43, 40), [["lug"]], s="rubber", density=1.0, dirt=1.1)
    m = 20
    for k in range(m):
        for e in (1, -1):
            a = 2 * math.pi * (k + (0.5 if e < 0 else 0.0)) / m
            up = v3((0, math.cos(a), math.sin(a)))
            t = np.cross((1, 0, 0), up)
            q = c + up * (R - 0.026)
            foot = lambda d, h: [q + up * (d - sink * (d < 0)) + v3((e * x, 0, 0)) + t * (y * h + s) for x, y, s, sink in
                                 ((0.012, -1, -0.030, 0.0), (0.146 - 0.006 * (d > 0), -0.95, 0.016, 0.050), (0.146 - 0.006 * (d > 0), 0.95, 0.016, 0.050), (0.012, 1, -0.030, 0.0))]
            loft(n, [foot(-0.012, 0.050), foot(0.026, 0.043)], lug, caps=(False, True), smoothed=0.95)
    iron = hull([["wheel_disc"]], density=1.5, dirt=1.2, **PLAIN)
    lathe(n, c, (1, 0, 0), [(0.098, 0.060), (0.150, 0.052), (0.168, 0.030), (0.190, 0.040), (0.204, 0.104), (0.226, 0.132), (0.240, 0.112)], iron, 24)
    lathe(n, c, (1, 0, 0), [(0.0, 0.142), (0.048, 0.138), (0.066, 0.122), (0.072, 0.086), (0.100, 0.080), (0.100, 0.050)], hull([["hub_ural"]], density=2.0, dirt=0.9, **PLAIN), 18)
    for k in range(10):
        a = 2 * math.pi * k / 10
        q = c + (0.048, 0.132 * math.cos(a), 0.132 * math.sin(a))
        cyl(n, q, q + (0.026, 0, 0), 0.013, STEELP, n=6)
    disc(n, c - (0.125, 0, 0), (-1, 0, 0), 0.232, part((46, 46, 42), s="metal", density=0.6, dirt=1.2), 20)
    pipe(n, [c + (0.136, 0.018, 0), c + (0.150, 0.060, 0.010), c + (0.142, 0.150, 0.020), c + (0.128, 0.200, 0.026)], 0.008, BLACKP, sides=5)


def build():
    n = H
    shell(n)
    armour(n)
    front(n)
    roof(n)
    flanks(n)
    stern(n)
    hub = (TRACK, WHEEL_R, AXLES[0])
    wheel("wheel_0_l", hub)
    T.copies("wheel_0_l", {"wheel_%d_%s" % (i, "l" if s > 0 else "r"): (s * TRACK, WHEEL_R, z) for i, z in enumerate(AXLES) for s in (1, -1)}, hub)

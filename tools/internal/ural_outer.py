"""Outside of the Ural-4320: cab shell, glazing, doors, bonnet, grille, wings, lamps, bumper, chassis, axles, wheels, tanks, spare wheel,
load bed with its benches and bows. Built by model_ural.py; the shape is ural_shape.py's.
"""
import math

import numpy as np

import truck_kit as T
import ural_shape as U
from truck_kit import K, asm, band, box, cyl, disc, drum, grown, lathe, loft, norm, paint, pipe, rim, rot, rounded, section, skin, v3
from ural_shape import (AXLES, BACK, BED_F, BED_R, BED_X, BED_Y, BELT, DOOR_F, DOOR_R, GUTTER, HOOD_F, HOOD_R, NOSE_X, NOSE_Y, S_FOOT, S_TOP, SHOULDER, SKIRT,
                        TRACK, WHEEL_R, door_front, hood, nose, out_hood, out_screen, rear, roof, s_x, screen, side)

GREEN = (98, 103, 66)
BLACK, CHASSIS, STEEL, BOARD = (34, 35, 34), (46, 47, 44), (122, 122, 118), (92, 96, 64)
PLAIN = dict(noedge=True)
H = "hull"


def hull(d=(), density=1.0, **kw):
    """Painted sheet steel: panel lines, dust and wear are laid on by place."""
    return paint(GREEN, "flat2", list(d), density=density, body=True, **{**PLAIN, "dirt": 1.0, **kw})


def part(c, d=(), s="vinyl", density=1.0, dirt=0.7, **kw):
    return paint(c, s, list(d), density=density, dirt=dirt, **kw)


BLACKP, CHASSISP, STEELP = part(BLACK, s="rubber", density=0.8), part(CHASSIS, s="metal", density=0.5, dirt=1.0), part(STEEL, s="metal", density=0.8)
RUBBERP = part((30, 30, 30), s="rubber", density=0.7, dirt=0.4)
DARKP = part((30, 31, 28), s="metal", density=0.35, dirt=0.8)
GLASSP = paint((111, 149, 149), "flat", density=0.1)


def turned(n, c, axis, profile, spec, steps=20, inward=False):
    """Surface of revolution listed along its axis, facing outward."""
    lathe(n, c, axis, profile, spec, steps, flip=not inward)


def dense(poly, step=0.12, closed=True):
    """The outline with its long sides in short steps, so that everything cut along it bends alike."""
    out = []
    ends = list(zip(poly, poly[1:] + poly[:1])) if closed else list(zip(poly, poly[1:]))
    for a, b in ends:
        k = max(1, math.ceil(math.dist(a, b) / step))
        out += [(a[0] + (b[0] - a[0]) * j / k, a[1] + (b[1] - a[1]) * j / k) for j in range(k)]
    return out if closed else out + [tuple(poly[-1])]


OUT = lambda p: (1, 0, 0)
WALL = 0.045                                # the cab's lining lies this far inside its skin

# ------------------------------------------------------------------ openings

DOOR = dense(rounded([(DOOR_F - 0.005, 1.135), (DOOR_F - 0.005, 2.020), (door_front(2.546) - 0.005, 2.546), (DOOR_R + 0.005, 2.546), (DOOR_R + 0.005, 1.135)],
                     [0.02, 0.0, 0.045, 0.05, 0.09], 3), 0.16)              # (z, y)
PANE_MAIN = dense(rounded([(1.590, 2.060), (1.590, 2.478), (1.160, 2.478), (1.160, 2.060)], [0.012, 0.012, 0.06, 0.06], 3), 0.15)
PANE_VENT = dense(rounded([(1.862, 2.060), (1.822, 2.478), (1.616, 2.478), (1.616, 2.060)], [0.02, 0.045, 0.012, 0.012], 2), 0.15)
PANE_REAR = dense(rounded([(0.0, 2.112), (0.500, 2.112), (0.500, 2.455), (0.0, 2.455)], [0, 0.055, 0.055, 0], 3), 0.15)      # (u, y), port half
PANE_SMALL = dense(rounded([(0.580, 2.112), (0.775, 2.112), (0.775, 2.455), (0.580, 2.455)], 0.050, 3), 0.15)
PANE_FRONT = dense(rounded([(0.045, 0.055), (0.965, 0.055), (0.965, 0.940), (0.045, 0.940)], [0.06, 0.07, 0.07, 0.06], 3), 0.10)  # (u, v) of the windscreen


def half_hole(loop):
    """A window that crosses the middle, as a hole of the port half."""
    return [p for p in loop]


# ------------------------------------------------------------------ cab

def cab(n):
    asm("roof")
    P = U.plan()
    full = dense(P + [(-x, z) for x, z in P[-2:0:-1]], 0.14)           # the roof is domed: rim and skin share these points
    levels = [(0.0, GUTTER), (-0.002, GUTTER + 0.014), (-0.020, 2.612), (-0.050, 2.655), (-0.098, None)]
    rings = []
    for d, y in levels:
        q = grown(full, d)
        rings.append([v3(roof(*p)) if y is None else v3((p[0], y + 0.010 * (1 - (p[0] / 0.92) ** 2) * (y > 2.60), p[1])) for p in q])
    loft(n, rings, hull([["roof_edge"]], density=0.9), caps=(False, False), smoothed=0.35, out=lambda p: (p[0], 0.25, (p[2] - 1.45) * 1.2))
    top = grown(full, -0.098)
    skin(n, roof, top, hull([["roof_top"]], density=0.9), (0, 1, 0), us=[s * c + e for c in U.RIBS for s in ((1, -1) if c else (1,)) for e in (-0.030, -0.014, 0.014, 0.030)], vs=[1.05, 1.07, 1.45, 1.78, 1.82])
    inner = grown(full, -0.062)
    band(n, rings[0], [v3((x, GUTTER, z)) for x, z in inner], hull(density=0.6), closed=True, out=(0, -1, 0))
    asm("marker_lamps")
    for x in (-0.295, 0.0, 0.295):
        c = roof(x, 1.885)
        turned(n, c - (0, 0.012, 0), (0, 1, 0), [(0.040, 0.0), (0.040, 0.020), (0.030, 0.026)], BLACKP, 12)
        turned(n, c - (0, 0.012, 0), (0, 1, 0), [(0.031, 0.024), (0.031, 0.048), (0.022, 0.062), (0.0, 0.068)], part((214, 112, 34), s="glass", density=1.6, dirt=0.2), 12)

    asm("cab_back")
    us = [0.28, U.U_FLAT, U.U_FLAT + 0.067, U.U_FLAT + 0.133, U.U_FLAT + U.U_TURN]
    wall = [(0.0, 1.085), (U.U_FLAT + U.U_TURN + U.U_SIDE, 1.085), (U.U_FLAT + U.U_TURN + U.U_SIDE, GUTTER + 0.004), (0.0, GUTTER + 0.004)]
    hole = [(max(0.0, u), v) for u, v in PANE_REAR]
    # the middle window is cut out of both halves: its edge runs along the middle plane
    outline = [(0.0, 1.085), wall[1], wall[2], (0.0, GUTTER + 0.004), (0.0, 2.455)] + [p for p in hole[::-1] if p[0] > 1e-6] + [(0.0, 2.112)]
    skin(n, rear, outline, hull([["cab_back"]], density=0.95), lambda p: (p[0] * 0.9 * max(0.0, abs(p[0]) - 0.80) * 6, 0.1, -1 if p[2] < 1.02 else 0), holes=[PANE_SMALL], us=us,
         vs=[1.40, 1.70, 1.99, 2.10, 2.30], mirror=n)
    for loop, closed in ((PANE_SMALL, True), ([p for p in hole if p[0] > 1e-6], False)):
        if not closed:
            i = max(range(len(loop)), key=lambda k: -loop[k][1] - loop[k][0])
            loop = [(0.0, 2.112)] + sorted([p for p in loop], key=lambda p: math.atan2(p[1] - 2.28, p[0] - 0.02)) + [(0.0, 2.455)]
        mid = v3(rear(sum(p[0] for p in loop) / len(loop), 2.28))
        seal(n, lambda u, y, d=0.0: rear(u, y, d), loop, closed, (0, 0.1, -1), mid)
        pane = loop if closed else loop
        skin("glass_rear", lambda u, y: rear(u, y, 0.012), pane, GLASSP, (0, 0, -1), mirror="glass_rear")

    asm("windscreen_frame")
    frame = [(-1.0, 0.0)] + [(u, 0.0) for u in np.linspace(-0.8, 0.8, 9)] + [(1.0, 0.0), (1.0, 0.5), (1.0, 1.035)] + [(u, 1.035) for u in np.linspace(0.8, -0.8, 9)] + [(-1.0, 1.035), (-1.0, 0.5)]
    both = [PANE_FRONT, [(-u, v) for u, v in PANE_FRONT[::-1]]]
    skin(n, screen, frame, hull(density=0.9), out_screen, holes=both, us=[-0.9, -0.8, -0.5, 0, 0.5, 0.8, 0.9], vs=[0.5])
    for loop in both:
        mid = v3(screen(sum(p[0] for p in loop) / len(loop), 0.5))
        seal(n, screen, loop, True, out_screen, mid)
        skin("glass_windshield", lambda u, v: screen(u, v, 0.012), loop, GLASSP, out_screen, us=[-0.9, -0.8, -0.5, 0.5, 0.8, 0.9], vs=[0.5])
    # apron under the glass, down to the scuttle
    xs = np.linspace(0, 1, 11)
    A = [screen(u, 0.0) for u in xs]
    B = []
    for p in A:
        z = p[2] + 0.030
        B.append(hood(s_x(min(p[0], 0.995 * U.hood_half(z)), z), z) - (0, 0.004, 0))
    band(n, A, B, hull(density=0.8), mirror=n, out=(0, 0.3, 1))

    asm("pillars")
    vs = np.linspace(0, 1.035, 7)
    G = [screen(1.0, v) for v in vs]
    D = [side(door_front(g[1]) + 0.004, g[1]) for g in G]
    loft(n, [[g, g * 0.42 + d * 0.58 + norm((1, 0.1, 0.75)) * 0.013, d] for g, d in zip(G, D)], hull(density=0.8), closed=False, mirror=n, smoothed=0.3, out=(1, 0.1, 0.7))
    # hinge pillar and the cab's corner behind the wheel
    zf = 1.958
    strip = [(DOOR_F + 0.004, 1.085), (2.050, 1.085), (2.050, SKIRT + 0.010), (zf, SKIRT + 0.010), (zf, 2.066), (DOOR_F + 0.001, 2.066), (DOOR_F + 0.004, 2.02)]
    skin(n, side, strip, hull([["hinge_post"]]), OUT, vs=[1.40, 1.70, 1.97, 2.02], mirror=n)
    band(n, [side(zf, y) for y in (SKIRT, 1.70, 1.85, 1.97, 2.066)], [v3((min(side(zf, y)[0], U.hood_half(1.99)) - 0.02, y, 1.985)) for y in (SKIRT, 1.70, 1.85, 1.97, 2.066)], hull(density=0.6), mirror=n, out=(0.6, 0, 1))
    foot = hood(s_x(0.868, 1.953), 1.953)
    E = [screen(1.0, 0.0), foot] + [hood(q, 1.953) for q in np.linspace(s_x(0.868, 1.953), S_TOP, 5)[1:]] + [hood(S_FOOT, 1.953)]
    band(n, [side(zf, max(SKIRT, e[1])) for e in E], E, hull(density=0.7), mirror=n, out=(0.4, 0.2, 1))
    # doorway: step in the skin, sill
    asm("doorway")
    loop = dense([(DOOR_F + 0.004, 1.128), (DOOR_F + 0.004, 2.020), (door_front(2.556) + 0.004, 2.556), (DOOR_R - 0.002, 2.556), (DOOR_R - 0.002, 1.128)], 0.16)
    band(n, [side(z, y) for z, y in loop], [side(z, y, WALL + 0.020) for z, y in loop], hull(density=0.6, dirt=0.5), mirror=n, closed=True, out=lambda p: (0, 1.84 - p[1], 1.49 - p[2]))
    stop = grown(loop, -0.026)
    band(n, [side(z, y, WALL + 0.016) for z, y in loop], [side(z, y, WALL + 0.016) for z, y in stop], RUBBERP, mirror=n, closed=True, out=OUT)
    skin(n, side, [(0.930, 1.085), (DOOR_F + 0.006, 1.085), (DOOR_F + 0.006, 1.130), (0.930, 1.130)], hull(density=0.8), OUT, mirror=n)
    band(n, [side(z, 2.552) for z in (DOOR_R, 1.45, 1.85)], [side(z, GUTTER + 0.004) for z in (DOOR_R, 1.45, 1.85)], hull(density=0.5), mirror=n, out=OUT)
    asm("cab_floor_outside")
    skin(n, lambda x, z: v3((x, 1.086, z)), [(0, 0.915), (0.94, 0.935), (0.97, 1.00), (0.985, 1.10), (0.935, 2.050), (0, 2.050)], DARKP, (0, -1, 0), mirror=n)
    skin(n, lambda x, y: v3((x, y, 2.050)), [(0, 1.085), (0.935, 1.085), (0.948, 1.30), (0.948, 1.60), (0, 1.60)], hull(density=0.5), (0, 0, 1), mirror=n)

    asm("cab_fittings")
    before = len(K.NODES[n])
    q = side(0.990, 1.77)
    pipe(n, [q + (-0.01, 0.135, 0), q + (0.045, 0.115, 0), q + (0.045, -0.115, 0), q + (-0.01, -0.135, 0)], 0.011, BLACKP, sides=6)
    for y in (1.340, 1.830):                                  # door hinges
        c = side(DOOR_F + 0.006, y)
        cyl(n, c + (0.004, -0.045, 0), c + (0.004, 0.045, 0), 0.013, hull(density=0.8), n=8)
    T.twin(n, before)
    for x0, x1 in ((0.10, 0.50), (-0.66, -0.26)):             # wipers, parked low
        a, b = screen(x0 / 0.87, 0.020, -0.018), screen(x1 / 0.87, 0.085, -0.014)
        cyl(n, a - (0, 0.02, 0.0), a + (0, 0.005, 0.018), 0.014, BLACKP, n=8)
        pipe(n, [a + (0, 0, 0.012), a * 0.45 + b * 0.55 + (0, 0.020, 0.016), b + (0, 0.030, 0.004)], 0.006, BLACKP, sides=4)
        pipe(n, [screen(x0 / 0.87 + 0.10, 0.068, -0.006), b + (0, 0.02, 0), screen(x1 / 0.87 + 0.10, 0.130, -0.006)], 0.006, RUBBERP, sides=4)


def seal(n, F, loop, closed, out, mid):
    """Rubber round a pane: a flat lip on the skin and the turn down to the glass."""
    out_at = out(mid) if callable(out) else v3(out)
    big = grown(loop, 0.016) if closed else [(p[0], p[1] + (0.016 if p[1] > 2.28 else -0.016)) if p[0] < 1e-6 else q for p, q in zip(loop, grown(loop, 0.016))]
    small = grown(loop, -0.010) if closed else [(p[0], p[1] - (0.010 if p[1] > 2.28 else -0.010)) if p[0] < 1e-6 else q for p, q in zip(loop, grown(loop, -0.010))]
    mirror = None if F is screen else n
    band(n, [F(*p, -0.003) for p in big], [F(*p, -0.007) for p in small], RUBBERP, mirror=mirror, closed=closed, out=out_at)
    band(n, [F(*p, -0.007) for p in small], [F(*p, 0.016) for p in small], RUBBERP, mirror=mirror, closed=closed, out=lambda p: mid - p)


def doors():
    """Both doors, outer sheet, window frames and glass; their linings are ural_cab.py's."""
    hinges, handles = {}, {}
    for s, name in ((1, "door_l"), (-1, "door_r")):
        asm(name)
        F = lambda z, y, d=0.0: side(z, y, d) * (s, 1, 1)
        o = (s, 0, 0)
        skin(name, F, DOOR, hull([["door", {"outline": DOOR, "panes": [PANE_MAIN, PANE_VENT], "side": s}]]), o, holes=[PANE_MAIN, PANE_VENT], vs=[1.40, 1.70, 1.97, 2.02, 2.28], mirror=None)
        mid = v3(F(1.49, 1.84))
        band(name, [F(*p) for p in DOOR], [F(*p, WALL) for p in DOOR], hull(density=0.6, dirt=0.4), closed=True, out=lambda p: (0, p[1] - mid[1], p[2] - mid[2]))
        for loop in (PANE_MAIN, PANE_VENT):
            m = v3(F(sum(p[0] for p in loop) / len(loop), 2.27))
            big, small = grown(loop, 0.012), grown(loop, -0.008)
            band(name, [F(*p, -0.003) for p in big], [F(*p, -0.005) for p in small], RUBBERP, closed=True, out=o)
            band(name, [F(*p, -0.005) for p in small], [F(*p, WALL * 0.5) for p in small], RUBBERP, closed=True, out=lambda p: m - p)
            skin(name + "@glass", lambda z, y: F(z, y, 0.014), loop, GLASSP, o)
        # lever handle in its dish, the lock under it
        c = F(1.170, 1.779)
        drum(name, c - v3(o) * 0.004, c + v3(o) * 0.006, 0.052, hull(density=0.8), hull([["dish"]], density=1.6), steps=16)
        pipe(name, [c + v3(o) * 0.004, c + v3(o) * 0.030, c + v3(o) * 0.034 + (0, 0, -0.075)], 0.010, BLACKP, sides=6)
        box(name, c + v3(o) * 0.032 + (0, 0, -0.085), (0.012, 0.026, 0.060), BLACKP)
        # mirror on its stays
        e = v3(o)
        a0, a1 = F(1.868, 2.075), F(1.832, 2.470)
        g = v3((s * 1.270, 2.260, 1.745))
        pipe(name, [a0 - e * 0.006, a0 + e * 0.05, g + (s * -0.005, -0.150, 0.02), g + (0, -0.06, 0.02), g + (0, 0.16, 0.02), a1 + e * 0.04 + (0, 0.01, 0), a1 - e * 0.006], 0.0105, BLACKP, sides=6)
        r = rot(s * -14.0, 0, 0)
        loft(name, [section(g + (s * 0.075, 0.0, 0.004), r[:, 0], (0, 1, 0), 0.205 - q, 0.430 - q, 0.045, 2) if k == 1 else section(g + (s * 0.075, 0.0, 0.0) + r[:, 2] * f, r[:, 0], (0, 1, 0), 0.205 - q, 0.430 - q, 0.045, 2)
                    for k, (f, q) in enumerate(((-0.024, 0.0), (0.004, 0.0), (0.034, 0.030), (0.048, 0.090)))], BLACKP, caps=(part((40, 41, 42), [["mirror_glass"]], s="flat2", density=1.5, dirt=0.1, **PLAIN), True), smoothed=0.4)
        hinges[name] = [s * float(side(DOOR_F, 1.60)[0]), 1.600, DOOR_F]
        handles[name] = {"": list(map(float, c + e * 0.03)), "_in": [s * 0.885, 1.690, 1.500]}
    return hinges, handles


# ------------------------------------------------------------------ bonnet, nose, wings

HOOD_S = [0.0, 0.10, 0.17, 0.205, 0.24, 0.36, 0.48, 0.58, 0.66, 0.72, 0.78, 0.84, 0.90]
HOOD_S = [q for q in HOOD_S if q < S_TOP - 0.03]
HOOD_Z = [2.44, 2.60, 2.83, 3.05, 3.22, 3.34, 3.44, 3.50]


def bonnet(n):
    asm("bonnet")
    skin(n, hood, [(0.0, HOOD_R), (S_TOP - 0.003, HOOD_R), (S_TOP - 0.003, HOOD_F), (0.0, HOOD_F)], hull([["bonnet"]], density=1.05), out_hood, us=HOOD_S, vs=HOOD_Z, mirror=n)
    ss = [0.0, *HOOD_S[1:], S_TOP - 0.003]
    seam = part((34, 35, 28), s="rubber", density=0.4)
    band(n, [hood(q, HOOD_R + 0.030, 0.012) for q in ss + [S_FOOT]], [hood(q, HOOD_R - 0.030, 0.012) for q in ss + [S_FOOT]], seam, mirror=n, out=out_hood)
    zs = [HOOD_R, *HOOD_Z, HOOD_F]
    band(n, [hood(S_TOP - 0.030, z, 0.012) for z in zs], [hood(S_TOP + 0.030, z, 0.012) for z in zs], seam, mirror=n, out=out_hood)
    # its lip rolls down to the grille
    ss = [0.0, *HOOD_S[1:], S_TOP - 0.003]
    A = [hood(s, HOOD_F) for s in ss]
    B = [nose(a[0], SHOULDER) + (0, 0, 0.004) for a in A]
    rings = []
    for a, b in zip(A, B):
        c = v3((a[0], a[1] - 0.10 * (a[1] - b[1]), b[2] - 0.012))
        rings.append([(1 - t) ** 2 * a + 2 * t * (1 - t) * c + t * t * b for t in (0, 0.25, 0.5, 0.75, 1)] + [b - (0, 0.012, 0.010)])
    loft(n, rings, hull(density=1.0), closed=False, mirror=n, smoothed=0.25, out=lambda p: (0, 0.8, 1))
    asm("scuttle")
    xs = np.linspace(0, 0.86, 9)
    back = [(s_x(x, 2.1 - U.setback(x)), 2.100 - U.setback(x) + 0.010) for x in xs]
    skin(n, hood, [(0.0, HOOD_R - 0.005), (S_FOOT, HOOD_R - 0.005), (S_FOOT, 1.950), (S_TOP, 1.950)] + back[::-1], hull([["scuttle"]]), out_hood, us=HOOD_S + [S_TOP, S_TOP + 0.08], vs=[2.20, 2.10], mirror=n)
    box(n, hood(0.0, 2.205) + (0, 0.004, 0), (0.460, 0.018, 0.120), hull([["cowl_grille"]], density=1.2))

    asm("side_panels")
    skin(n, hood, [(S_TOP + 0.003, HOOD_R), (S_FOOT, HOOD_R), (S_FOOT, HOOD_F), (S_TOP + 0.003, HOOD_F)], hull([["hood_side"]], density=1.15), out_hood, vs=HOOD_Z, mirror=n)
    before = len(K.NODES[n])
    for z in (2.440, 2.540, 2.640, 2.740, 2.840, 2.940, 3.040):   # louvres: scoops open to the rear
        y, h = 1.622, 0.046
        a, b = z + 0.034, z - 0.034
        pts = lambda q, d: [v3((U.hood_half(q) + d, y + v, q)) for v in (-h, -h * 0.5, h * 0.5, h)]
        F0, R0 = pts(a, 0.001), pts(b, 0.001)
        R1 = [p + (0.026 * k, 0, 0) for p, k in zip(R0, (0.35, 1, 1, 0.35))]
        loft(n, [F0, R1], hull(density=1.0), closed=False, smoothed=0.4, out=(1, 0, 0.2))
        band(n, R1, R0, DARKP, out=(0, 0, -1))
        for i in (0, -1):
            T.fan(n, [F0[i], R1[i], R0[i]], hull(density=0.6), (0, -1 if i == 0 else 1, 0))
    c = v3((U.hood_half(3.40) + 0.002, 1.640, 3.400))             # the works' rhombus
    ax = norm((U.hood_half(3.44) - U.hood_half(3.36), 0, 0.08))
    loft(n, [[c + norm(np.cross((0, 1, 0), ax)) * o + ax * (a * k) + v3((0, b * k, 0)) for a, b in ((0.062, 0), (0, 0.036), (-0.062, 0), (0, -0.036))] for o, k in ((-0.002, 1.0), (0.008, 1.0), (0.010, 0.86))],
         part((40, 41, 40), s="metal", density=1.4), caps=(False, part((52, 53, 52), [["rhombus"]], s="metal", density=3.0, unique=True)), smoothed=0.9, out=lambda p: p - c)
    cyl(n, hood(S_TOP + 0.020, 3.300) + (0.002, -0.012, 0), hood(S_TOP + 0.020, 3.300) + (0.010, 0.070, 0), 0.011, BLACKP, n=8)
    T.twin(n, before)

    asm("grille")
    y0, y1 = NOSE_Y
    pitch, w = 0.107, 0.033
    slots = [rounded([(c - w, 1.205), (c + w, 1.205), (c + w, 1.660), (c - w, 1.660)], 0.026, 2) for c in (0.0535, 0.1605, 0.2675, 0.3745)]
    slots = [dense(q, 0.16) for q in slots]
    ny = [1.30, 1.42, 1.54, 1.64]
    skin(n, nose, [(0.0, y0), (NOSE_X - 0.030, y0), (NOSE_X - 0.030, y1), (0.0, y1)], hull([["grille"]], density=1.15), (0, 0, 1), holes=slots, us=[0.107, 0.214, 0.321, 0.428], vs=ny, mirror=n)
    for q in slots:
        A, B = [nose(*p) for p in q], [nose(*p, 0.070) for p in q]
        m = sum(A) / len(A)
        band(n, A, B, hull(density=0.7, dirt=0.6), mirror=n, closed=True, out=lambda p: m - p)
    skin(n, lambda x, y: nose(x, y, 0.072), [(0.0, 1.17), (0.44, 1.17), (0.44, 1.69), (0.0, 1.69)], part((26, 27, 26), [["shutters"]], s="metal", density=1.0), (0, 0, 1), vs=ny, mirror=n)
    for k in range(5):                                        # upright blades between the openings
        x = k * pitch
        ring = lambda y, q: [nose(x - 0.013, y) + (0, 0, -0.004), nose(x - 0.008, y) + (0, 0, 0.018 * q), nose(x + 0.008, y) + (0, 0, 0.018 * q), nose(x + 0.013, y) + (0, 0, -0.004)]
        before = len(K.NODES[n])
        loft(n, [ring(y, q) for y, q in ((1.190, 0.0), (1.215, 1), (1.30, 1), (1.42, 1), (1.54, 1), (1.645, 1), (1.672, 0.0))], hull(density=0.9), closed=False, smoothed=0.6, out=(0, 0, 1))
        if k:
            T.twin(n, before)
    # its edge turns back to the side panels
    ys = [y0, 1.30, 1.42, 1.54, 1.64, y1]
    A = [nose(NOSE_X - 0.030, y) for y in ys]
    C = [v3((U.hood_half(HOOD_F), y, HOOD_F)) for y in ys]
    loft(n, [[a, v3((C[0][0] - 0.004, a[1], a[2] - 0.020)), c] for a, c in zip(A, C)], hull(density=0.8), closed=False, mirror=n, smoothed=0.2, out=(1, 0, 1))
    skin(n, lambda z, y: v3((U.hood_half(z), y, z)), [(HOOD_F, y0), (HOOD_F, SKIRT + 0.002), (3.340, SKIRT + 0.002), (3.340, y0)], hull(density=0.8), OUT, mirror=n)
    band(n, [(x, y0, nose(x, y0)[2]) for x in (0.0, 0.25, 0.475)], [(x, y0 - 0.02, 3.36) for x in (0.0, 0.25, 0.475)], DARKP, mirror=n, out=(0, -1, 0))


def wings(n):
    asm("wings")
    P = U.WING
    up, lo = [], []
    for i, (z, y) in enumerate(P):
        a, b = P[max(i - 1, 0)], P[min(i + 1, len(P) - 1)]
        t = norm((0, b[1] - a[1], b[0] - a[0]))
        q = np.cross(t, (1, 0, 0))                            # outward normal of the path, up or forward
        q = q if q[1] + q[2] * 0.2 > 0 else -q
        xi = U.hood_half(z) - 0.008 if z > 2.06 else float(np.interp(z, (1.90, 2.06), (0.944, 0.915)))
        xo = U.wing_out(z)
        c = lambda x, d: v3((x, y, z)) - q * d
        up.append([c(xi, 0), c(xo - 0.034, 0), c(xo - 0.010, 0.006), c(xo, 0.026), c(xo - 0.002, 0.066)])
        lo.append([c(xo - 0.002, 0.066), c(xo - 0.022, 0.064), c(xo - 0.036, 0.030), c(xi, 0.026)])
    loft(n, up, hull([["wing_top"]], density=1.0), closed=False, mirror=n, smoothed=0.45, out=lambda p: (0.5 if p[0] > 0.97 else 0.0, 1, 0.25 if p[2] < 2.2 else 0))
    loft(n, lo, part((58, 60, 44), [["underwing"]], s="metal", density=0.6, dirt=1.4), closed=False, mirror=n, smoothed=0.45, out=lambda p: (0, -1, -0.6 if p[2] < 2.2 else 0))
    for e, o in ((0, (0, 0, 1)), (-1, (0, -1, 0))):
        T.fan(n, up[e][:] + lo[e][1:], hull(density=0.6), o, mirror=n)
    # wheel house: the engine bay's wall, the cab's front behind the tyre
    zs = [3.340, 3.05, 2.83, 2.55, 2.30, 2.050]
    inner = lambda z: min(U.hood_half(z) - 0.010, 0.470)
    band(n, [(U.hood_half(z) - 0.006, SKIRT - 0.006, z) for z in zs], [(inner(z), SKIRT - 0.006, z) for z in zs], part((56, 58, 44), [["underwing"]], s="metal", density=0.6, dirt=1.2), mirror=n, out=(0, -1, 0))
    band(n, [(inner(z), SKIRT - 0.006, z) for z in zs], [(inner(z), 0.880, z) for z in zs], part((56, 58, 44), [["wheelhouse"]], s="metal", density=0.6, dirt=1.5), mirror=n, out=OUT)

    asm("lamp_boxes")
    face = rounded([(NOSE_X + 0.006, 1.120), (0.835, 1.120), (0.985, 1.300), (0.985, 1.505), (NOSE_X + 0.006, 1.505)], [0.012, 0.03, 0.03, 0.012, 0.012], 2)
    zf, zb = 3.500, 3.345
    skin(n, lambda x, y: v3((x, y, zf)), face, hull([["lampbox"]], density=1.2), (0, 0, 1), mirror=n)
    back = [(x - 0.03 * (x > 0.6), y + 0.02 * (y < 1.2)) for x, y in face]
    band(n, [(x, y, zf) for x, y in face], [(x, y, zb) for x, y in back], hull(density=0.8), mirror=n, closed=True, out=lambda p: (p[0] - 0.74, p[1] - 1.31, 0))
    skin(n, lambda x, y: v3((x, y, zb)), back, DARKP, (0, 0, -1), mirror=n)
    before = len(K.NODES[n])
    c = v3((0.700, 1.312, zf))
    turned(n, c, (0, 0, 1), [(0.134, -0.004), (0.134, 0.016), (0.122, 0.026), (0.112, 0.018)], BLACKP, 24)
    turned(n, c, (0, 0, 1), [(0.113, 0.016), (0.085, 0.030), (0.045, 0.040), (0.0, 0.044)], part((206, 212, 214), [["headlamp", 0.113]], s="glass", density=2.2, dirt=0.3, **PLAIN), 24)
    c = v3((0.905, 1.405, zf))
    turned(n, c, (0, 0, 1), [(0.056, -0.004), (0.056, 0.018), (0.050, 0.022)], BLACKP, 16)
    disc(n, c + (0, 0, 0.024), (0, 0, 1), 0.051, part((214, 98, 34), [["pf_lens", 0.051]], s="glass", density=2.4, dirt=0.3, **PLAIN), 16)
    # repeater on the wing's flank
    box(n, (1.181, 1.505, 2.420), (0.016, 0.034, 0.070), part((220, 120, 36), [["repeater"]], s="glass", density=1.6, dirt=0.3))
    T.twin(n, before)

    asm("bumper")
    prof = rounded([(0.0, 0.912), (0.0, 1.128), (-0.110, 1.128), (-0.110, 0.912)], [0.014, 0.014, 0.006, 0.006], 2)
    st = [(-1.065, -0.062), (-0.965, 0.0), (-0.5, 0.0), (0.0, 0.0), (0.5, 0.0), (0.965, 0.0), (1.065, -0.062)]
    loft(n, [[v3((x, y, 3.807 + z + dz)) for z, y in prof] for x, dz in st], part(BLACK, [["bumper"]], s="paint", density=0.9, dirt=0.9, **PLAIN), smoothed=0.7)
    box(n, (0.0, 1.022, 3.811), (0.300, 0.100, 0.008), part((232, 232, 228), [["plate_ru"]], s="flat2", density=3.0, unique=True, dirt=0.6, **PLAIN), skip=("-z",))
    for s in (1, -1):
        box(n, (s * 0.655, 1.124, 3.600), (0.270, 0.012, 0.210), part((46, 47, 44), [["mesh_grille", 0.030]], s="metal", density=1.0))
        pipe(n, [(s * 0.41, 1.120, 3.700), (s * 0.41, 1.165, 3.700), (s * 0.41, 1.205, 3.730), (s * 0.41, 1.215, 3.780), (s * 0.41, 1.180, 3.815), (s * 0.41, 1.150, 3.800)], 0.017, BLACKP, sides=7)
        box(n, (s * 0.41, 1.126, 3.670), (0.090, 0.014, 0.170), BLACKP)
    for x in (-0.30, -0.12):                                  # step under the bumper
        pipe(n, [(x, 0.915, 3.740), (x, 0.760, 3.760)], 0.009, BLACKP, sides=5)
    pipe(n, [(-0.30, 0.760, 3.760), (-0.12, 0.760, 3.760)], 0.012, BLACKP, sides=5)

    asm("air_intake")
    x, z = -1.060, 2.100
    b = v3((-(U.hood_half(z) - 0.01), 1.830, z))
    pipe(n, [b, b + (-0.050, 0.0, 0), b + (-0.105, 0.025, 0), (x, 1.920, z), (x, 2.010, z)], 0.052, hull(density=0.9), sides=12)
    turned(n, (x, 2.000, z), (0, 1, 0), [(0.056, 0.0), (0.060, 0.030), (0.074, 0.090), (0.074, 0.180), (0.070, 0.190)], hull(density=0.9), 16)
    turned(n, (x, 2.000, z), (0, 1, 0), [(0.070, 0.186), (0.094, 0.190), (0.102, 0.205), (0.102, 0.262), (0.090, 0.288), (0.050, 0.302), (0.0, 0.306)], hull([["capribs"]], density=1.1), 16)
    disc(n, (x, 2.1905, z), (0, -1, 0), 0.094, DARKP, 16)
    turned(n, b + (0.004, 0, 0), (-1, 0, 0), [(0.078, 0.0), (0.078, 0.012), (0.055, 0.014)], hull(density=0.9), 14)
    asm("spotlight")
    c = v3((1.035, 1.985, 2.085))
    pipe(n, [(U.hood_half(2.085) - 0.01, 1.790, 2.085), (1.000, 1.800, 2.085), (1.035, 1.850, 2.085), (1.035, 1.915, 2.075)], 0.012, BLACKP, sides=6)
    turned(n, c - (0, 0, 0.075), (0, 0, 1), [(0.0, 0.0), (0.040, 0.008), (0.066, 0.040), (0.078, 0.085), (0.078, 0.104), (0.070, 0.106)], BLACKP, 18)
    disc(n, c + (0, 0, 0.029), (0, 0, 1), 0.071, part((206, 212, 214), [["roundlens", 0.070]], s="glass", density=2.2, dirt=0.3, **PLAIN), 18)


# ------------------------------------------------------------------ chassis

def leaves(n, x, pts, width, count, thick=0.014, down=-1):
    """Pack of spring leaves along an arc [(z, y)], each shorter than the last."""
    for k in range(count):
        q = 0.42 * k / count                                  # cut off at either end
        zs, ys = [a for a, _ in pts], [b for _, b in pts]
        inner = [(z, float(np.interp(-z, [-a for a in zs], ys))) for z in np.linspace(zs[0] + (zs[-1] - zs[0]) * q, zs[-1] + (zs[0] - zs[-1]) * q, 9 if k == 0 else 5)]
        y0 = down * thick * k * 1.15
        loft(n, [[v3((x + a * width / 2, y + y0 + b * thick / 2, z)) for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))] for z, y in inner], part((74, 62, 50), s="metal", density=0.5, dirt=1.0), smoothed=0.8)


def chassis(n):
    asm("frame")
    for s in (1, -1):
        box(n, (s * 0.420, 0.985, 0.150), (0.080, 0.235, 7.100), part(CHASSIS, [["frame_rail"]], s="metal", density=0.5, dirt=1.0))
    for z, h in ((3.560, 0.16), (2.10, 0.12), (0.62, 0.16), (-0.35, 0.16), (-1.706, 0.18), (-2.75, 0.16), (-3.37, 0.20)):
        box(n, (0, 0.985, z), (0.780, h, 0.085), CHASSISP)
    asm("engine")
    box(n, (0, 1.290, 2.760), (0.620, 0.560, 1.000), part((54, 56, 52), [["engine"]], s="metal", density=0.5, dirt=0.6))
    box(n, (0, 0.930, 2.800), (0.420, 0.240, 0.820), DARKP, ch=0.05)
    box(n, (0, 1.340, 3.440), (0.860, 0.560, 0.110), DARKP)
    box(n, (0, 0.900, 1.880), (0.400, 0.330, 0.700), CHASSISP, ch=0.05)
    box(n, (0.02, 0.860, 0.860), (0.500, 0.380, 0.420), CHASSISP, ch=0.05)
    asm("axles")
    iron = part((58, 57, 52), s="metal", density=0.5, dirt=1.2)
    for i, z in enumerate(AXLES):
        cyl(n, (-0.800, WHEEL_R, z), (0.800, WHEEL_R, z), 0.070, iron, n=12)
        turned(n, (-0.055, WHEEL_R + 0.015, z), (1, 0, 0), [(0.075, -0.190), (0.150, -0.130), (0.200, -0.040), (0.200, 0.060), (0.140, 0.150), (0.075, 0.200)], iron, 16)
        cyl(n, (-0.055, WHEEL_R + 0.130, z - 0.10), (-0.055, WHEEL_R + 0.150, z + 0.22 * (1 if i else -1.5)), 0.085, iron, n=12)
        for s in (1, -1):
            turned(n, (s * 0.655, WHEEL_R, z), (s, 0, 0), [(0.066, -0.004), (0.128, 0.020), (0.150, 0.080), (0.168, 0.115), (0.168, 0.160), (0.120, 0.165)], iron, 14)
    asm("springs")
    for s in (1, -1):
        leaves(n, s * 0.440, [(3.160, 0.950), (2.85, 0.835), (2.521, 0.790), (2.19, 0.835), (1.880, 0.960)], 0.078, 6)
        box(n, (s * 0.440, 0.735, 2.521), (0.130, 0.110, 0.180), CHASSISP)
        for z in (2.45, 2.59):
            pipe(n, [(s * 0.395, 0.660, z), (s * 0.395, 0.830, z), (s * 0.485, 0.830, z), (s * 0.485, 0.660, z)], 0.011, STEELP, sides=5)
        for z in (3.160, 1.880):
            cyl(n, (s * 0.385, 0.955, z), (s * 0.495, 0.955, z), 0.034, CHASSISP, n=10)
        cyl(n, (s * 0.560, 0.640, 2.600), (s * 0.530, 1.060, 2.760), 0.034, BLACKP, n=10)          # damper
        leaves(n, s * 0.560, [(-1.060, 0.815), (-1.40, 0.905), (-1.706, 0.945), (-2.02, 0.905), (-2.352, 0.815)], 0.092, 8)
        cyl(n, (s * 0.440, 0.720, -1.706), (s * 0.655, 0.720, -1.706), 0.085, CHASSISP, n=14)
        box(n, (s * 0.560, 0.810, -1.706), (0.130, 0.190, 0.200), CHASSISP)
        for z in (AXLES[1], AXLES[2]):
            box(n, (s * 0.560, 0.728, z + (-0.06 if z > -1.7 else 0.06)), (0.120, 0.140, 0.140), CHASSISP)
            pipe(n, [(s * 0.500, 0.560, z), (s * 0.470, 0.640, -1.706 + (0.10 if z > -1.7 else -0.10))], 0.028, CHASSISP, sides=8)
    asm("shafts")
    for a, b, r in (((-0.05, 0.860, 0.66), (-0.055, 0.750, -0.780), 0.044), ((-0.05, 0.740, -1.100), (-0.055, 0.750, -2.190), 0.044), ((0.10, 0.800, 1.060), (-0.055, 0.755, 2.200), 0.040)):
        cyl(n, a, b, r, CHASSISP, n=10)
    asm("tanks")
    before = len(K.NODES[n])
    # fuel tank to port, with its straps and filler
    loft(n, [section((0.810, 0.970, z), (1, 0, 0), (0, 1, 0), 0.560 - q, 0.410 - q, 0.075, 3) for z, q in ((0.113, 0.030), (0.122, 0.0), (0.874, 0.0), (0.883, 0.030))], part((38, 40, 36), [["tank"]], s="metal", density=0.9, dirt=0.9), smoothed=0.5)
    for z in (0.240, 0.760):
        loft(n, [section((0.810, 0.970, z + o), (1, 0, 0), (0, 1, 0), 0.574, 0.424, 0.080, 3) for o in (-0.022, 0.022)], BLACKP, caps=(False, False), smoothed=0.5)
        box(n, (0.500, 0.860, z), (0.120, 0.260, 0.050), CHASSISP)
    pipe(n, [(1.000, 1.150, 0.690), (1.035, 1.200, 0.690), (1.065, 1.235, 0.690)], 0.044, part((38, 40, 36), s="metal", density=0.8), sides=10)
    turned(n, (1.060, 1.228, 0.690), norm((0.62, 0.78, 0)), [(0.040, -0.002), (0.062, 0.010), (0.062, 0.034), (0.050, 0.042), (0.0, 0.046)], part((72, 73, 70), [["fuelcap"]], s="metal", density=1.8), 14)
    # extra tank and air bottles to starboard
    loft(n, [section((-0.830, 1.060, z), (1, 0, 0), (0, 1, 0), 0.420 - q, 0.260 - q, 0.060, 3) for z, q in ((-0.060, 0.03), (-0.052, 0), (0.372, 0), (0.380, 0.03))], part((38, 40, 36), [["tank"]], s="metal", density=0.8, dirt=0.9), smoothed=0.5)
    for z in (0.040, 0.280):
        box(n, (-0.560, 1.150, z), (0.240, 0.050, 0.050), CHASSISP)
    for y, z0, z1 in ((0.860, 0.46, 1.00), (0.860, 1.06, 1.60)):
        cyl(n, (-0.640, y, z0), (-0.640, y, z1), 0.095, part((40, 41, 38), [["bottle_band"]], s="metal", density=0.7, dirt=1.0), n=14)
    for z in (0.60, 1.20, 1.46):                              # their brackets on the frame
        box(n, (-0.520, 0.900, z), (0.130, 0.060, 0.040), CHASSISP)
        box(n, (0.540, 0.940, z + 0.06), (0.200, 0.040, 0.040), CHASSISP)
    for x in (0.530, 0.690):
        cyl(n, (x, 0.880, 1.10), (x, 0.880, 1.62), 0.075, part((40, 41, 38), [["bottle_band"]], s="metal", density=0.7, dirt=1.0), n=12)
    asm("exhaust")
    rust = part((92, 70, 54), s="metal", density=0.6, dirt=0.8)
    cyl(n, (-0.900, 0.800, 0.500), (-0.900, 0.800, 1.020), 0.085, rust, n=14)
    pipe(n, [(-0.480, 0.900, 2.300), (-0.560, 0.860, 1.750), (-0.780, 0.800, 1.200), (-0.900, 0.800, 1.020)], 0.036, rust, sides=8)
    pipe(n, [(-0.900, 0.800, 0.500), (-0.900, 0.790, 0.300), (-0.930, 0.780, 0.130), (-1.060, 0.770, 0.060), (-1.130, 0.768, 0.052)], 0.036, rust, sides=8)

    asm("steps")
    before = len(K.NODES[n])
    z0, z1 = 1.132, 1.700
    skin(n, lambda z, y: v3((1.130 - 0.10 * (y - 0.75), y, z)), [(z0, 0.750), (z1, 0.750), (z1, 1.078), (z0, 1.078)], hull([["step_panel"]], density=1.1, dirt=1.3), OUT, both=True)
    box(n, (1.015, 1.083, (z0 + z1) / 2), (0.180, 0.014, z1 - z0), part((62, 64, 50), [["tread_plate"]], s="metal", density=1.1, dirt=0.8))
    box(n, (1.065, 0.748, (z0 + z1) / 2), (0.200, 0.016, z1 - z0 + 0.06), part((62, 64, 50), [["tread_plate"]], s="metal", density=1.1, dirt=0.8))
    for z, o in ((z0, -1), (z1, 1)):
        T.fan(n, [(1.130, 0.750, z), (1.0972, 1.078, z), (0.930, 1.078, z), (0.965, 0.750, z)], hull(density=0.7), (0, 0, o))
        box(n, (0.720, 0.990, z - o * 0.05), (0.540, 0.060, 0.060), CHASSISP)
    T.twin(n, before)

    asm("rear_end")
    before = len(K.NODES[n])
    box(n, (0.930, 0.955, -3.140), (0.500, 0.620, 0.016), part((34, 34, 34), [["mudflap"]], s="rubber", density=0.8, dirt=1.4))
    pipe(n, [(0.450, 1.150, -3.130), (1.180, 1.260, -3.130)], 0.016, CHASSISP, sides=6)
    box(n, (0.900, 1.115, -3.430), (0.330, 0.115, 0.070), part((34, 34, 34), s="rubber", density=0.8), faces={"-z": part((150, 30, 24), [["tail_ru"]], s="flat2", density=2.6, unique=True, dirt=0.4, **PLAIN)})
    box(n, (0.900, 1.195, -3.420), (0.050, 0.070, 0.050), CHASSISP)
    box(n, (0.345, 0.960, -3.490), (0.260, 0.120, 0.120), part((32, 32, 32), s="rubber", density=0.7, dirt=0.9))
    T.twin(n, before)
    box(n, (0, 0.985, -3.415), (0.920, 0.240, 0.050), CHASSISP)
    cyl(n, (0, 0.880, -3.36), (0, 0.880, -3.49), 0.075, CHASSISP, n=14)
    pipe(n, [(0, 0.880, -3.480), (0, 0.880, -3.560), (0, 0.845, -3.625), (0, 0.790, -3.630), (0, 0.760, -3.585), (0, 0.775, -3.545)], 0.026, BLACKP, sides=8)
    box(n, (-0.480, 1.262, -3.5955), (0.300, 0.100, 0.010), part((232, 232, 228), [["plate_ru"]], s="flat2", density=3.0, unique=True, dirt=0.6, **PLAIN))


# ------------------------------------------------------------------ wheels

def wheel(n, c):
    """One wheel, its outer side to port: block-treaded 14.00-20 on a divided rim, the tyre inflation line across its face."""
    asm("wheels")
    c = v3(c)
    R, w, bead = WHEEL_R, 0.188, 0.286
    rubber = part((40, 39, 37), [["sidewall", R, bead]], s="flat2", density=1.25, dirt=1.0, **PLAIN)
    T.tyre(n, c, R - 0.022, w, bead, rubber, part((24, 24, 23), [["grooves"]], s="flat2", density=0.7, dirt=1.0, **PLAIN), steps=24)
    lug = part((44, 43, 40), [["lug"]], s="rubber", density=1.0, dirt=1.1)
    m = 22
    for k in range(m):
        for e in (1, -1):
            a = 2 * math.pi * (k + (0.5 if e < 0 else 0.0)) / m
            up = v3((0, math.cos(a), math.sin(a)))
            t = np.cross((1, 0, 0), up)
            q = c + up * (R - 0.029) + v3((e * 0.104, 0, 0))
            # shoulder block, leaning over the edge, and the next one towards the middle
            ring = lambda d, h: [q + up * d + v3((e * x, 0, 0)) + t * y for x, y in ((-0.052, -h), (0.078 - 0.006 * (d > 0), -h * 0.86), (0.078 - 0.006 * (d > 0), h * 0.86), (-0.052, h))]
            loft(n, [ring(-0.012, 0.056), ring(0.027, 0.048)], lug, smoothed=0.95)
        a = 2 * math.pi * (k + 0.25) / m
        up = v3((0, math.cos(a), math.sin(a)))
        box(n, c + up * (R - 0.012), (0.070, 0.030, 0.112), lug, r=np.column_stack([v3((1, 0, 0)), up, np.cross((1, 0, 0), up)]), skip=("-y",))
    iron = part((52, 54, 48), [["wheel_ural"]], s="metal", density=1.5, dirt=0.9, **PLAIN)
    lathe(n, c, (1, 0, 0), [(0.112, 0.085), (0.166, 0.078), (0.176, 0.040), (0.236, 0.020), (0.252, 0.060), (0.262, 0.128), (0.288, 0.158), (0.302, 0.132)], iron, 24)
    lathe(n, c, (1, 0, 0), [(0.0, 0.196), (0.050, 0.194), (0.066, 0.184), (0.082, 0.178), (0.090, 0.160), (0.094, 0.118), (0.118, 0.114), (0.118, 0.080)], part((60, 61, 54), [["hub_ural"]], s="metal", density=2.0, dirt=0.8, **PLAIN), 18)
    for k in range(10):
        a = 2 * math.pi * k / 10
        q = c + (0.078, 0.146 * math.cos(a), 0.146 * math.sin(a))
        cyl(n, q, q + (0.026, 0, 0), 0.014, STEELP, n=6)
    disc(n, c - (0.152, 0, 0), (-1, 0, 0), 0.290, part((46, 46, 42), s="metal", density=0.6, dirt=1.2), 20)
    pipe(n, [c + (0.188, 0.020, 0), c + (0.205, 0.060, 0.010), c + (0.180, 0.150, 0.020), c + (0.150, 0.225, 0.030), c + (0.140, 0.262, 0.034)], 0.009, BLACKP, sides=5)
    box(n, c + (0.192, 0.105, 0.014), (0.016, 0.200, 0.034), CHASSISP, r=rot(0, 8, 8))


def spare(n):
    """Behind the cab to starboard, on its frame; the same wheel turned to face the bed."""
    asm("spare")
    c0, c1 = v3((TRACK, WHEEL_R, AXLES[0])), v3((-0.520, 1.735, 0.650))
    turn = rot(90, 0, 0)                                      # its outer side looks back
    for f in list(K.NODES["wheel_0_l"]):
        K.NODES[n].append({**f, "p": [turn @ (p - c0) + c1 for p in f["p"]], "n": [turn @ q for q in f["n"]], "bake": False})
    for x in (-1.090, 0.050):
        pipe(n, [(x, 1.090, 0.650), (x, 1.70, 0.650), (x + (0.13 if x < 0 else -0.13), 2.20, 0.650)], 0.026, CHASSISP, sides=8)
        box(n, (x, 1.110, 0.650), (0.120, 0.060, 0.460), CHASSISP)
    pipe(n, [(-0.960, 2.200, 0.650), (-0.830, 2.375, 0.650), (-0.210, 2.375, 0.650), (-0.080, 2.200, 0.650)], 0.026, CHASSISP, sides=8)
    for z in (0.560, 0.740):
        box(n, (-0.520, 1.108, z), (1.250, 0.050, 0.060), CHASSISP)
    asm("battery_box")
    black = part((36, 38, 36), [["ribbed_box"]], s="metal", density=1.0, dirt=0.7)
    box(n, (0.480, 1.550, 0.640), (0.600, 0.560, 0.400), black, ch=0.03)
    box(n, (0.480, 1.850, 0.640), (0.640, 0.050, 0.440), part((40, 42, 39), s="metal", density=0.8), ch=0.0)
    for x in (0.32, 0.64):
        box(n, (x, 1.800, 0.420), (0.040, 0.090, 0.022), STEELP)
        cyl(n, (x, 1.870, 0.640), (x, 1.905, 0.640), 0.036, BLACKP, n=10)
    for z in (0.50, 0.78):
        box(n, (0.480, 1.185, z), (0.660, 0.170, 0.050), CHASSISP)


# ------------------------------------------------------------------ load bed

POSTS = [0.270, -0.680, -1.630, -2.580, -3.520]
RAIL = 1.702                                # top of the steel sides


def bed(n):
    asm("bed_floor")
    x, zf, zr_ = BED_X, BED_F, BED_R
    skin(n, lambda a, z: v3((a, BED_Y, z)), [(-x, zr_), (x, zr_), (x, zf), (-x, zf)], part((86, 88, 66), [["bed_floor_ural"]], s="metal", density=1.0, dirt=0.9, unique=True), (0, 1, 0), us=[-0.65, 0, 0.65], vs=[-2.6, -1.6, -0.6])
    skin(n, lambda a, z: v3((a, BED_Y - 0.050, z)), [(-x, zr_), (x, zr_), (x, zf), (-x, zf)], part((54, 56, 44), s="metal", density=0.35, dirt=1.2), (0, -1, 0))
    rail = hull([["bed_edge"]], density=0.8)
    for s in (1, -1):
        box(n, (s * (x + 0.020), BED_Y - 0.030, (zf + zr_) / 2), (0.070, 0.080, zf - zr_ + 0.04), rail)
        box(n, (s * 0.420, 1.195, (zf + zr_) / 2), (0.090, 0.170, zf - zr_ - 0.10), CHASSISP)
    for z in (zf, zr_):
        box(n, (0, BED_Y - 0.030, z), (2 * x, 0.080, 0.060), rail)
    for z in np.linspace(zf - 0.25, zr_ + 0.25, 6):
        box(n, (0, 1.246, z), (2 * x - 0.10, 0.064, 0.070), CHASSISP)

    asm("bed_sides")
    h0, h1 = BED_Y + 0.004, RAIL
    zz = (zf - 0.010, zr_ + 0.010)
    board = lambda dens=1.0: hull([["bed_board"]], density=dens)

    def wall(F, u0, u1, out, mirror):
        """Pressed steel board: three swages along it, seen from both sides, with its thickness."""
        prof = [(h0, 0.0)]
        for c in (0.075, 0.185, 0.295):
            prof += [(h0 + c - 0.040, 0.0), (h0 + c - 0.022, 0.022), (h0 + c + 0.022, 0.022), (h0 + c + 0.040, 0.0)]
        prof += [(h1, 0.0)]
        for o, d in ((1, 0.0), (-1, -0.026)):
            loft(n, [[F(u, y, p + d if o > 0 else p + d) for y, p in prof] for u in (u0, u1)], board(), closed=False, mirror=mirror, smoothed=0.7, out=tuple(o * q for q in out))
        band(n, [F(u0, h1, 0.0), F(u1, h1, 0.0)], [F(u0, h1, -0.026), F(u1, h1, -0.026)], hull(density=0.6), mirror=mirror, out=(0, 1, 0))
    for a, b in zip(POSTS, POSTS[1:]):
        wall(lambda z, y, p: v3((x + p, y, z)), a - 0.028, b + 0.028, (1, 0, 0), n)
    wall(lambda a, y, p: v3((a, y, zf - 0.012 + p)), -x, x, (0, 0, 1), None)
    wall(lambda a, y, p: v3((a, y, zr_ + 0.012 - p)), -x, x, (0, 0, -1), None)
    before = len(K.NODES[n])
    for z in POSTS:                                           # stakes, their pockets and latches
        box(n, (x + 0.014, (h0 - 0.05 + RAIL) / 2, z), (0.056, RAIL - h0 + 0.05, 0.072), hull([["stake"]], density=1.0))
        for y in (1.392, 1.652):
            box(n, (x + 0.048, y, z), (0.020, 0.050, 0.100), hull(density=0.8))
    for a, b in zip(POSTS, POSTS[1:]):                        # rope hooks under the edge
        for k in (0.3, 0.7):
            z = a + (b - a) * k
            pipe(n, [(x - 0.004, 1.482, z), (x + 0.044, 1.482, z), (x + 0.044, 1.447, z)], 0.007, BLACKP, sides=4)
    T.twin(n, before)
    for s in (1, -1):
        for y in (1.392, 1.652):                              # tailgate hinges and latches
            box(n, (s * 0.85, y, zr_ - 0.022), (0.110, 0.040, 0.030), hull(density=0.8))
        cyl(n, (s * 0.85 - 0.06, BED_Y - 0.030, zr_ - 0.040), (s * 0.85 + 0.06, BED_Y - 0.030, zr_ - 0.040), 0.018, STEELP, n=8)
    disc(n, (0.62, 1.516, zr_ - 0.0125), (0, 0, -1), 0.040, part((190, 34, 28), [["roundlens", 0.040]], s="glass", density=2.0), 12)
    disc(n, (-0.62, 1.516, zr_ - 0.0125), (0, 0, -1), 0.040, part((190, 34, 28), [["roundlens", 0.040]], s="glass", density=2.0), 12)

    asm("slats")
    wood = part(BOARD, [["plank_paint"]], s="flat2", density=0.8, dirt=0.8, **PLAIN)
    B = "bows"
    for y, hh in ((1.790, 0.095), (1.915, 0.095), (2.040, 0.095), (2.165, 0.105)):
        for s in (1, -1):
            box(B, (s * (x + 0.006), y, (zf + zr_) / 2), (0.024, hh, zf - zr_ - 0.03), wood)
        box(B, (0, y, zf - 0.016), (2 * x - 0.02, hh, 0.024), wood)
    box(B, (0, 2.300, zf - 0.016), (2 * x - 0.02, 0.110, 0.024), wood)
    for s in (1, -1):
        for z in POSTS:
            box(B, (s * (x + 0.034), 1.935, z), (0.030, 0.570, 0.060), hull(density=0.7))
            for y in (1.790, 1.915, 2.040, 2.165):
                cyl(B, (s * (x + 0.046), y, z), (s * (x + 0.056), y, z), 0.011, STEELP, n=6)
        box(B, (s * 0.70, 1.995, zf + 0.008), (0.060, 0.720, 0.026), hull(density=0.7))
    asm("benches")
    for s in (1, -1):
        for a in (0.815, 0.955, 1.095):
            box(B, (s * a, 1.588, -1.700), (0.115, 0.026, 3.260), wood)
        for z in (-0.20, -1.20, -2.20, -3.20):
            pipe(B, [(s * 0.775, BED_Y, z), (s * 0.775, 1.568, z), (s * 1.270, 1.568, z)], 0.014, CHASSISP, sides=5)
    asm("bows")
    metal = hull(density=0.7, dirt=0.5)
    r, top = 0.250, 2.945
    for z in POSTS:
        path = [(x + 0.006, 2.200, z), (x - 0.004, top - r, z)] + [(x - 0.004 - r + r * math.cos(a), top - r + r * math.sin(a), z) for a in (math.pi / 8, math.pi / 4, 3 * math.pi / 8)] + [(x - 0.004 - r, top, z), (0.0, top + 0.022, z)]
        path += [(-a, b, c) for a, b, c in path[-2::-1]]
        pipe(B, path, 0.017, metal, sides=7)
    for a, y in ((1.150, top - 0.055), (-1.150, top - 0.055), (0.0, top + 0.044)):
        pipe(B, [(a, y, POSTS[0]), (a, y, POSTS[-1])], 0.012, metal, sides=6)


def build():
    cab(H)
    bonnet(H)
    wings(H)
    chassis(H)
    hub = (TRACK, WHEEL_R, AXLES[0])
    wheel("wheel_0_l", hub)
    spare(H)
    T.copies("wheel_0_l", {"wheel_%d_%s" % (i, "l" if s > 0 else "r"): (s * TRACK, WHEEL_R, z) for i, z in enumerate(AXLES) for s in (1, -1)}, hub)
    bed(H)
    return doors()

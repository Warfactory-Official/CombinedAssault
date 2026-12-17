"""Outside of the M142 HIMARS after photographs and a scale side drawing: armoured cab, doors, bumper, chassis, wheels, lockers, spare
wheel, air cleaner, tanks. The launcher is m142_launcher.py's, the surfaces m142_shape.py's. Built by model_m142.py.
"""
import math

import numpy as np

import truck_kit as T
from m142_shape import (AXLES, BACK, BEVEL, CREASE, FLOOR, FRONT, REAR, ROOF, SILL, TRACK, TRAY_X, TRAY_Y, TUB_F, TUB_R, TUB_X, UNDER, WALL, WHEEL_R, YS, along, flank, front, half, nose,
                        pillar)
from truck_kit import K, asm, band, box, cyl, disc, grown, lathe, loft, norm, paint, pipe, rot, rounded, section, skin, v3

GREEN = (94, 103, 75)
BLACK, CHASSIS, STEEL = (34, 35, 34), (62, 68, 50), (122, 122, 118)
PLAIN = dict(noedge=True)
H = "hull"


def hull(d=(), density=1.0, **kw):
    """Painted armour and sheet: bends, seams, dust and wear are laid on by place."""
    return paint(GREEN, "flat2", list(d), density=density, body=True, **{**PLAIN, "dirt": 1.0, **kw})


def part(c, d=(), s="vinyl", density=1.0, dirt=0.7, **kw):
    return paint(c, s, list(d), density=density, dirt=dirt, **kw)


BLACKP, CHASSISP, STEELP = part(BLACK, s="rubber", density=0.8), part(CHASSIS, s="metal", density=0.5, dirt=1.0), part(STEEL, s="metal", density=0.8)
RUBBERP = part((30, 30, 30), s="rubber", density=0.7, dirt=0.4)
GLASSP = paint((111, 149, 149), "flat", density=0.1)
AMBERP = part((222, 122, 34), [["repeater"]], s="flat2", density=2.4, dirt=0.2, **PLAIN)
REDP = part((176, 32, 24), [["marker_red"]], s="flat2", density=2.6, dirt=0.2, **PLAIN)
TREADP = part((72, 80, 58), [["tread_plate"]], s="metal", density=1.0, dirt=0.9)


def turned(n, c, axis, profile, spec, steps=20, inward=False):
    """Surface of revolution listed along its axis, facing outward."""
    lathe(n, c, axis, profile, spec, steps, flip=not inward)


def dense(poly, step=0.12, closed=True):
    out = []
    for a, b in (list(zip(poly, poly[1:] + poly[:1])) if closed else list(zip(poly, poly[1:]))):
        k = max(1, math.ceil(math.dist(a, b) / step))
        out += [(a[0] + (b[0] - a[0]) * j / k, a[1] + (b[1] - a[1]) * j / k) for j in range(k)]
    return out if closed else out + [tuple(poly[-1])]


def boss(n, p, out, r=0.017, h=0.013, steps=7):
    """Domed head of an armour bolt."""
    a = norm(out)
    turned(n, v3(p) - a * 0.001, a, [(r, 0.0), (r * 0.94, h * 0.6), (r * 0.5, h), (0.0, h * 1.05)], hull(density=0.8, dirt=0.4), steps)


def out_nose(p):
    return (0, 0.25 if p[1] > CREASE else 0.12 if p[1] > 1.56 else -0.7, 1)


OUT = lambda p: (1, 0, 0)
FOLDS, CHINS = [y for y in YS if 2.03 < y < 2.13], [y for y in YS if 1.52 < y < 1.60]           # levels round the two bends: edges run along them


def back_edge(y):
    """z of the flank's rear edge at a level."""
    for (z0, y0), (z1, y1) in zip(REAR, REAR[1:]):
        if y1 - 1e-9 <= y <= y0 + 1e-9:
            return z0 + (z1 - z0) * (y0 - y) / max(y0 - y1, 1e-9)

# ------------------------------------------------------------------ openings

_door = rounded([(3.335, 1.368), (3.335, 2.142), (pillar(2.640) - 0.005, 2.640), (2.443, 2.640), (2.443, 1.948), (2.612, 1.588), (2.746, 1.588), (2.868, 1.368)],
                [0.03, 0.0, 0.05, 0.04, 0.05, 0.03, 0.03, 0.03], 3)
DOOR = dense(along(_door + _door[:1])[:-1], 0.20)                                              # (z, y)
PANE_SIDE = dense(rounded([(3.000, 2.250), (2.905, 2.540), (2.660, 2.540), (2.640, 2.250)], 0.022, 2), 0.14)
Q_DRIVER = [(0.105, 2.232), (0.800, 2.232), (0.775, 2.560), (0.105, 2.560)]                    # (x, y)
Q_MATE = [(-0.745, 2.245), (-0.175, 2.245), (-0.175, 2.540), (-0.722, 2.540)]
PANE_DRIVER, PANE_MATE = (dense(rounded(q, 0.020, 2), 0.14) for q in (Q_DRIVER, Q_MATE))
PANES = (PANE_DRIVER, PANE_MATE)


def seal(n, F, loop, out, mid, depth=0.016):
    """Edge of a thick pane: painted reveal, dark gasket."""
    small = grown(loop, -0.010)
    band(n, [F(*p, 0.004) for p in loop], [F(*p, 0.006) for p in small], RUBBERP, closed=True, out=v3(out))
    band(n, [F(*p, -0.0135) for p in loop], [F(*p, 0.004) for p in loop], hull(density=0.6), closed=True, out=lambda p: mid - p)
    band(n, [F(*p, 0.006) for p in small], [F(*p, depth) for p in small], RUBBERP, closed=True, out=lambda p: mid - p)


def framed(n, F, loop, grow, out, corners, per_side, normal):
    """Bolted window frame: a plate standing on the armour, with its ring of bolts."""
    big = grown(loop, grow)
    skin(n, lambda a, y: F(a, y, -0.0135), big, hull(density=0.9), out, holes=[loop])
    mid = sum(v3(F(*p)) for p in loop) / len(loop)
    band(n, [F(*p, -0.0135) for p in big], [F(*p, 0.0) for p in big], hull(density=0.6), closed=True, out=lambda p: p - mid)
    q = grown(corners, grow * 0.55)
    for (a, b), k in zip(zip(q, q[1:] + q[:1]), per_side):
        for j in range(k):
            t = j / k
            boss(n, F(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, -0.0135), normal, 0.0115, 0.008, 6)


def raised(n, F, loop, d, spec, out, **kw):
    """Plate standing d out of the surface F, with its edge."""
    G = lambda a, y: F(a, y, -d)
    skin(n, G, loop, spec, out, **kw)
    mid = sum(v3(F(*p)) for p in loop) / len(loop)
    band(n, [G(*p) for p in loop], [F(*p) for p in loop], hull(density=0.6), closed=True, out=lambda p: p - mid)


# ------------------------------------------------------------------ cab

def cab(n):
    asm("cab_front")
    outline = [(half(y) - BEVEL, y) for y in YS] + [(-half(y) + BEVEL, y) for y in YS[::-1]]
    skin(n, nose, outline, hull([["cab_front"]], unique=True, density=1.05), out_nose, holes=list(PANES), us=[-0.85, -0.45, 0.0, 0.45, 0.85], vs=YS, lines=[[(-half(y) + BEVEL, y), (half(y) - BEVEL, y)] for y in FOLDS + CHINS])
    glass = (0, 0.5, 0.86)
    for loop, c in ((PANE_DRIVER, Q_DRIVER), (PANE_MATE, Q_MATE)):
        mid = v3(nose(sum(p[0] for p in loop) / len(loop), 2.395))
        framed(n, nose, loop, 0.062, glass, c, (4, 2, 4, 2), norm(glass))
        seal(n, nose, loop, glass, mid)
        skin("glass_windshield", lambda x, y: nose(x, y, 0.014), loop, GLASSP, glass)
    asm("cab_sides")
    side = FRONT + [(BACK, ROOF - BEVEL)] + REAR[1:] + UNDER[1:-1]
    skin(n, flank, side, hull([["cab_side"]], density=1.05), OUT, holes=[grown(DOOR, 0.006)], us=[2.30, 2.75, 3.05], vs=YS, mirror=n, lines=[[(a, y), (front(y) - BEVEL, y)] for y in FOLDS for a in [back_edge(y)]])
    band(n, [nose(half(y) - BEVEL, y) for y in YS], [flank(front(y) - BEVEL, y) for y in YS], hull(density=0.6), mirror=n, out=(1, 0, 1))
    asm("roof")
    top = ROOF - BEVEL
    w = half(top)
    rx, rf, rb = w - BEVEL, front(top) - BEVEL, BACK + BEVEL
    skin(n, lambda x, z: v3((x, ROOF, z)), [(-rx, rb), (rx, rb), (rx, rf), (-rx, rf)], hull([["cab_roof"]], density=0.9), (0, 1, 0), us=[-0.45, 0, 0.45])
    xs = [-rx, -0.45, 0.0, 0.45, rx]
    band(n, [nose(x, top) for x in xs], [(x, ROOF, rf) for x in xs], hull(density=0.6), out=(0, 1, 0.6))
    band(n, [(x if abs(x) < rx else math.copysign(w, x), top, BACK) for x in xs], [(x, ROOF, rb) for x in xs], hull(density=0.6), out=(0, 1, -1))
    band(n, [(w, top, BACK), (w, top, rf)], [(rx, ROOF, rb), (rx, ROOF, rf)], hull(density=0.6), mirror=n, out=(1, 1, 0))
    T.fan(n, [nose(rx, top), (w, top, rf), (rx, ROOF, rf)], hull(density=0.6), (1, 1, 1), mirror=n)
    asm("cab_back")
    wall = [p for p in REAR if p[1] >= 2.0749]
    skin(n, lambda x, y: v3((x, y, BACK)), [(half(y), y) for _, y in wall] + [(-half(y), y) for _, y in wall[::-1]], hull([["cab_back"]], density=0.8), (0, 0, -1), us=[0.0], vs=YS)
    low = [p for p in REAR if p[1] <= 2.0751]
    loft(n, [[v3((a * half(y), y, z)) for a in (-1, -0.4, 0.4, 1)] for z, y in low], hull(density=0.7), closed=False, smoothed=0.5, out=(0, -0.6, -1))
    asm("cab_under")
    inner = TUB_X - 0.02
    for (z0, y0), (z1, y1) in zip(UNDER, UNDER[1:]):
        band(n, [(inner, y0, z0), (inner, y1, z1)], [flank(z0, y0), flank(z1, y1)], hull(density=0.5, dirt=0.6), mirror=n, out=(0, -1, -0.5 if y1 < y0 else 0))
    fz = front(SILL) - BEVEL
    band(n, [flank(fz, SILL), (inner, SILL, fz), (0, SILL, fz)], [nose(half(SILL) - BEVEL, SILL), nose(inner, SILL), nose(0, SILL)], hull(density=0.5), mirror=n, out=(0, -1, 0))
    dark = part((50, 55, 41), s="metal", density=0.35, dirt=0.9)
    mid = (TUB_R + TUB_F) / 2
    box(n, (0, (FLOOR - 0.030 + TRAY_Y) / 2, mid), (2 * TRAY_X, TRAY_Y + 0.030 - FLOOR, TUB_F - TUB_R), dark, skip=("+y",))
    box(n, (0, (TRAY_Y + 1.300) / 2, mid), (2 * TUB_X, 1.300 - TRAY_Y, TUB_F - TUB_R), dark, skip=("+y",))
    box(n, (0, 1.405, (TUB_R + 2.840) / 2), (2 * TUB_X, 0.210, 2.840 - TUB_R), dark, skip=("+y", "-y", "+z"))
    for s in (1, -1):                                         # skirts in front of the wheels, round the riders' feet
        box(n, (s * 0.878, 1.210, 3.170), (0.072, 0.180, 0.360), dark)
    asm("doorway")
    loop = grown(DOOR, 0.006)
    mid = v3(flank(2.90, 2.05))
    band(n, [flank(*p) for p in loop], [flank(*p, WALL) for p in loop], hull(density=0.6, dirt=0.5), mirror=n, closed=True, out=lambda p: (0, mid[1] - p[1], mid[2] - p[2]))
    stop = grown(loop, -0.026)
    band(n, [flank(*p, WALL - 0.004) for p in loop], [flank(*p, WALL - 0.004) for p in stop], RUBBERP, mirror=n, closed=True, out=OUT)
    fittings(n)


UP, DOWN = norm((0.92, 0.39, 0)), norm((0.955, -0.297, 0))          # normals of the flank over and under its bend
F_LOW, F_HIGH = norm((0, 0.24, 0.97)), norm((0, 0.50, 0.86))


def fittings(n):
    asm("cab_bolts")
    for x, y in ((0.970, 1.955), (0.335, 1.960), (-0.335, 1.960), (-0.970, 1.955), (-0.880, 1.680), (1.030, 2.180), (-1.030, 2.180), (0.895, 2.440), (-0.895, 2.440), (-0.035, 2.400)):
        boss(n, nose(x, y), F_HIGH if y > CREASE else F_LOW)
    before = len(K.NODES[n])
    for z, y in ((3.390, 1.960), (3.440, 1.480), (2.390, 1.880), (2.330, 1.600), (2.560, 1.540), (1.850, 2.180), (1.850, 2.620), (2.340, 2.620), (3.130, 2.600), (2.900, 1.328), (3.200, 1.328)):
        boss(n, flank(z, y), UP if y > CREASE else DOWN)
    T.twin(n, before)

    asm("cab_grille")
    q = along([(-0.430, 1.500), (-0.430, 1.752)]) + [(0.430, 1.752)] + along([(0.430, 1.752), (0.430, 1.500), (0.270, 1.312)])[1:] + along([(-0.270, 1.312), (-0.430, 1.500)])[:-1]
    raised(n, nose, q, 0.012, hull([["cab_grille"]], density=1.5, unique=True), out_nose, us=[0.0], vs=[y for y in YS if y < 1.75], lines=[[(-0.430, y), (0.430, y)] for y in CHINS])
    for x in (-0.400, 0.400):
        for y in (1.725, 1.600):
            boss(n, nose(x, y, -0.012), F_LOW, 0.010, 0.008, 6)
    asm("cab_plates")
    ring = [(0.665 + 0.122 * math.cos(a), 1.712 + 0.122 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 21)[:-1]]
    raised(n, nose, ring, 0.011, hull([["round_plate"]], density=1.3), F_LOW)
    for k in range(6):
        a = math.pi / 6 + math.pi * k / 3
        boss(n, nose(0.665 + 0.092 * math.cos(a), 1.712 + 0.092 * math.sin(a), -0.011), F_LOW, 0.0105, 0.008, 6)
    for s in (1, -1):                                         # flaps under the chin, cab latches with their eyes
        q = rounded([(s * 0.565, 1.325), (s * 0.865, 1.325), (s * 0.865, 1.538), (s * 0.565, 1.538)], 0.018, 2)
        raised(n, nose, q, 0.014, hull([["flap"]], density=0.9), norm((0, -0.70, 0.71)))
        e = v3((s * 0.505, 1.330, 3.395))
        cyl(n, e + (-0.050, 0, 0), e + (0.050, 0, 0), 0.040, hull(density=0.8), n=12)
        pipe(n, [e + (0, 0.02, 0.02), e + (0, 0.090, 0.095), e + (0, 0.045, 0.135), e + (0, -0.060, 0.080)], 0.013, hull(density=0.7), sides=6)

    asm("roof_fittings")
    bar = v3((0, ROOF + 0.004, front(ROOF) - 0.018))
    lean = rot(0, -18, 0)
    box(n, bar, (1.560, 0.072, 0.046), hull([["marker_bar"]], density=0.9), r=lean)
    for x in (-0.665, -0.170, 0.0, 0.170, 0.665):
        box(n, bar + (x, 0.006, 0.028), (0.118, 0.042, 0.018), BLACKP, r=lean)
        box(n, bar + (x, 0.009, 0.040), (0.102, 0.030, 0.014), AMBERP, r=lean)
    for s in (1, -1):                                         # lifting eyes
        e = v3((s * 0.845, ROOF + 0.022, 2.985))
        box(n, e, (0.030, 0.115, 0.105), hull(density=0.8))
        box(n, e + (s * 0.004, 0.018, 0), (0.030, 0.036, 0.040), part((24, 25, 22), s="metal", density=0.8))
        box(n, (s * 0.800, ROOF + 0.030, 1.860), (0.030, 0.080, 0.100), hull(density=0.8))
    c = v3((-0.020, ROOF + 0.125, 2.975))                      # searchlight between the windscreens, on its bracket
    box(n, (-0.020, ROOF + 0.035, 2.955), (0.070, 0.090, 0.060), hull(density=0.8))
    turned(n, c, (0, 0, 1), [(0.0, -0.082), (0.030, -0.080), (0.052, -0.055), (0.056, 0.040), (0.050, 0.050)], BLACKP, 16)
    disc(n, c + (0, 0, 0.046), (0, 0, 1), 0.051, part((206, 214, 216), [["roundlens", 0.051]], s="glass", density=1.6, dirt=0.2), 16)
    h = v3((-0.290, ROOF, 2.300))                             # hatch over the crew, shut, with its ring
    turned(n, h, (0, 1, 0), [(0.400, 0.0), (0.396, 0.026), (0.360, 0.030), (0.352, 0.006)], hull(density=0.9), 28)
    turned(n, h + (0, 0.026, 0), (0, 1, 0), [(0.386, 0.0), (0.386, 0.020), (0.366, 0.034), (0.0, 0.040)], part((46, 49, 42), [["hatch_lid"]], s="vinyl", density=1.0, dirt=0.8), 28)
    for x in (-0.16, 0.16):
        box(n, h + (x, 0.034, -0.405), (0.070, 0.040, 0.090), hull(density=0.8))
    pipe(n, [h + (-0.10, 0.055, 0.22), h + (-0.10, 0.092, 0.22), h + (0.10, 0.092, 0.22), h + (0.10, 0.055, 0.22)], 0.009, BLACKP, sides=6)
    for z in (2.130, 1.910):                                  # navigation receivers
        turned(n, (0.560, ROOF, z), (0, 1, 0), [(0.085, 0.0), (0.085, 0.030), (0.078, 0.055), (0.050, 0.072), (0.0, 0.078)], part((150, 146, 124), s="vinyl", density=1.0, dirt=0.8), 16)
    for s in (1, -1):                                         # aerials on the rear corners
        e = flank(1.800, 2.420) * (s, 1, 1)
        box(n, e + (s * 0.060, 0.0, 0.0), (0.150, 0.020, 0.074), hull(density=0.8))
        box(n, e + (s * 0.010, -0.050, 0.0), (0.030, 0.110, 0.072), hull(density=0.8))
        a = e + (s * 0.085, 0.010, 0)
        turned(n, a, (0, 1, 0), [(0.034, 0.0), (0.034, 0.045), (0.022, 0.055), (0.022, 0.120), (0.012, 0.130), (0.012, 0.230), (0.006, 0.240)], BLACKP, 10)
        pipe(n, [a + (0, 0.235, 0), a + (0, 0.90, -0.012), a + (0, 1.55, -0.050)], 0.0075, BLACKP, sides=4)

    asm("wipers")
    for x0, x1, y1 in ((0.620, 0.330, 2.515), (-0.300, -0.560, 2.505)):
        a, b = nose(x0, 2.668, -0.030), nose(x1, y1, -0.026)
        box(n, nose(x0, 2.672, -0.012), (0.070, 0.050, 0.034), BLACKP, r=rot(0, -30, 0))
        pipe(n, [a, a * 0.35 + b * 0.65 + (0, 0.012, 0.014), b], 0.0065, BLACKP, sides=5)
        pipe(n, [nose(x1 + 0.130, y1 + 0.030, -0.020), b, nose(x1 - 0.130, y1 - 0.030, -0.020)], 0.007, RUBBERP, sides=4)

    asm("grab_rails")
    before = len(K.NODES[n])
    off = lambda z, y, d: flank(z, y, -d)
    pipe(n, [off(2.336, 2.270, -0.004), off(2.336, 2.270, 0.050), off(2.336, 2.235, 0.060), off(2.336, 1.960, 0.050), off(2.400, 1.790, 0.055), off(2.425, 1.720, 0.050), off(2.425, 1.710, -0.004)], 0.0125, hull(density=0.8), sides=7)
    for z, y in ((2.336, 2.270), (2.425, 1.710)):
        boss(n, flank(z, y), UP if y > CREASE else DOWN, 0.030, 0.008, 12)
    raised(n, flank, rounded([(1.930, 2.290), (2.130, 2.290), (2.130, 2.530), (1.930, 2.530)], 0.012, 2), 0.004, hull([["port_plug"]], density=1.4), OUT)
    box(n, flank(3.440, 1.580) + (0.004, 0, 0), (0.012, 0.030, 0.100), AMBERP, r=rot(0, 0, -17))
    T.twin(n, before)


def doors():
    """Both doors: armour plate, window, hinges, recessed handle and the mirrors they carry; linings are m142_cab.py's."""
    hinges, handles = {}, {}
    for s, name in ((1, "door_l"), (-1, "door_r")):
        asm(name)
        F = lambda z, y, d=0.0: flank(z, y, d) * (s, 1, 1)
        o = (s, 0, 0)
        up, dn = UP * (s, 1, 1), DOWN * (s, 1, 1)
        skin(name, F, DOOR, hull([["m142_door", {"outline": DOOR}]], density=1.05), o, holes=[PANE_SIDE], us=[2.75, 3.05], vs=YS, lines=[[(2.443, y), (3.335, y)] for y in FOLDS])
        mid = v3(F(2.90, 2.05))
        band(name, [F(*p) for p in DOOR], [F(*p, WALL) for p in DOOR], hull(density=0.6, dirt=0.4), closed=True, out=lambda p: (0, p[1] - mid[1], p[2] - mid[2]))
        framed(name, F, PANE_SIDE, 0.050, o, [(3.000, 2.250), (2.905, 2.540), (2.660, 2.540), (2.640, 2.250)], (3, 3, 3, 3), up)
        seal(name, F, PANE_SIDE, o, v3(F(2.81, 2.395)))
        skin(name + "@glass", lambda z, y: F(z, y, 0.014), PANE_SIDE, GLASSP, o)
        for z, y in ((2.520, 2.590), (2.520, 2.180), (2.540, 1.940), (3.230, 2.030), (3.230, 1.440), (2.960, 1.440)):
            boss(name, F(z, y), up if y > CREASE else dn)
        for y in (1.655, 2.205):                              # hinges: a bracket on the cab's corner, its pin, a strap on the door
            p = F(3.345, y)
            box(H, p + (s * 0.020, 0, 0.030), (0.050, 0.075, 0.075), hull(density=0.9))
            cyl(H, p + (s * 0.034, -0.060, 0.004), p + (s * 0.034, 0.060, 0.004), 0.017, hull(density=0.8), n=10)
            box(name, F(3.268, y) + v3(o) * 0.012, (0.026, 0.062, 0.120), hull(density=0.9))
        c = F(2.720, 1.725)                                   # handle in its oval dish
        oval = [(2.720 + a, 1.725 + b) for a, b in rounded([(-0.120, -0.045), (0.120, -0.045), (0.120, 0.045), (-0.120, 0.045)], 0.044, 4)]
        skin(name, lambda z, y: F(z, y, -0.004), oval, hull([["dish_oval"]], density=1.6), o)
        band(name, [F(*p, -0.010) for p in oval], [F(*p, 0.0) for p in grown(oval, 0.008)], hull(density=0.8), closed=True, out=lambda p: p - c)
        band(name, [F(*p, -0.010) for p in oval], [F(*p, -0.004) for p in oval], hull(density=0.8), closed=True, out=lambda p: c - p)
        loft(name, [section(F(2.720 + z, 1.725, -0.004 - d), (1, 0, 0), (0, 1, 0), 0.012, w, 0.004, 1) for z, d, w in ((0.060, 0.004, 0.044), (0.030, 0.018, 0.040), (-0.050, 0.024, 0.034), (-0.080, 0.018, 0.028))], BLACKP, smoothed=0.5)
        e = v3(o)                                             # mirror on its loop
        a0, a1 = F(3.010, 2.590), F(2.990, 1.930)
        x = s * 1.262
        pipe(name, [a0 - e * 0.004, a0 + e * 0.070 + (0, 0.018, 0), (x - s * 0.05, 2.585, 3.000), (x, 2.505, 2.985), (x + s * 0.028, 2.10, 2.980), (x + s * 0.020, 2.020, 2.980), (x - s * 0.030, 1.955, 2.982), a1 + e * 0.04, a1 - e * 0.004], 0.0115, hull(density=0.8), sides=7)
        for q, v in ((a0, up), (a1, dn)):
            box(name, q + v * 0.008, (0.020, 0.070, 0.060), hull(density=0.8), r=rot(0, 0, s * (23 if q is a0 else -17)))
        r = rot(s * -10.0, 0, 0)
        g = v3((x - s * 0.052, 2.270, 2.965))
        glass = part((40, 41, 42), [["mirror_glass"]], s="flat2", density=1.5, dirt=0.1, **PLAIN)
        loft(name, [section(g + r[:, 2] * f, r[:, 0], (0, 1, 0), 0.170 - q, 0.420 - q, 0.030, 2) for f, q in ((-0.030, 0.0), (0.004, 0.0), (0.028, 0.030), (0.036, 0.080))], BLACKP, caps=(glass, True), smoothed=0.4)
        g2 = v3((x - s * 0.045, 2.540, 2.965))
        turned(name, g2 - r[:, 2] * 0.012, r[:, 2], [(0.052, 0.0), (0.055, 0.012), (0.040, 0.030), (0.0, 0.040)], BLACKP, 14)
        disc(name, g2 - r[:, 2] * 0.012, -r[:, 2], 0.051, part((128, 140, 146), [["roundlens", 0.051]], s="glass", density=1.2, dirt=0.1), 14)
        hinges[name] = [s * float(flank(3.345, 1.93)[0] + 0.020), 1.930, 3.349]
        handles[name] = {"": list(map(float, c + e * 0.03)), "_in": [s * 0.945, 1.760, 2.800]}
    return hinges, handles


# ------------------------------------------------------------------ bumper, steps, guards

def bumper(n):
    asm("bumper")
    zf, zb = 3.600, 3.360
    # front plate (x, y): higher behind the tow eyes, a notch in the middle for the couplings
    right = [(0.185, 1.075), (0.285, 1.232), (0.620, 1.232), (0.660, 1.172), (1.180, 1.172), (1.225, 1.130), (1.225, 1.000), (1.090, 0.872), (0.720, 0.862)]
    plate = right + [(0.0, 0.900)] + [(-x, y) for x, y in right[::-1]]
    sweep = lambda x: 0.085 * max(0.0, (abs(x) - 0.95) / 0.275) ** 1.5
    B = lambda x, y, d=0.0: v3((x, y, zf - sweep(x) - 0.30 * max(0.0, 0.985 - y) - d))
    back = lambda x, y: v3((x, y, zb - sweep(x) * 0.6))
    wells = [[(s * 0.310, 0.955), (s * 0.585, 0.955), (s * 0.585, 1.195), (s * 0.365, 1.195), (s * 0.310, 1.120)] for s in (1, -1)]
    cuts = [-1.1, -0.95, 0.95, 1.1]
    L = T.split(plate, cuts, [0.985])
    skin(n, B, plate, hull([["m142_bumper"]], density=1.1, unique=True), (0, 0, 1), holes=wells, us=cuts, vs=[0.985])
    skin(n, back, plate, hull(density=0.5), (0, 0, -1), us=cuts, vs=[0.985])
    c = v3((0, 1.03, zf))
    band(n, [B(*p) for p in L], [back(*p) for p in L], hull(density=0.6), closed=True, smoothed=False, out=lambda p: (p - c) * (0.35, 1, 0))
    for s, w in zip((1, -1), wells):                          # tow shackles in their wells
        m = v3((s * 0.445, 1.075, zf - 0.06))
        band(n, [B(*p) for p in w], [B(*p, 0.130) for p in w], hull(density=0.6), closed=True, out=lambda p: m - p)
        skin(n, lambda x, y: B(x, y, 0.130), w, part((54, 59, 43), s="metal", density=0.5), (0, 0, 1))
        e = v3((s * 0.445, 1.125, zf - 0.045))
        box(n, e - (0, 0, 0.040), (0.040, 0.070, 0.100), hull(density=0.8))
        cyl(n, e + (-0.062, 0, 0.022), e + (0.062, 0, 0.022), 0.017, hull(density=0.8), n=10)
        pipe(n, [e + (a, b, 0.022) for a, b in ((0.045, 0.0), (0.048, -0.030), (0.066, -0.080), (0.046, -0.130), (0.0, -0.150), (-0.046, -0.130), (-0.066, -0.080), (-0.048, -0.030), (-0.045, 0.0))], 0.016, hull(density=0.8), sides=7)
    asm("lamps")
    for s in (1, -1):
        for x, r, head in ((0.815, 0.092, True), (1.010, 0.076, False)):
            c = B(s * x, 1.045)
            a = norm((0.0 if head else s * 0.10, 0, 1))
            turned(n, c, a, [(r * 1.20, -0.010), (r * 1.18, 0.006), (r * 1.02, 0.008), (r * 0.99, -0.018)], BLACKP, 22)
            if head:
                turned(n, c, a, [(r, -0.016), (r * 0.96, 0.004), (r * 0.66, 0.018), (0.0, 0.026)], part((214, 220, 222), [["headlamp", r]], s="flat2", density=2.6, dirt=0.25, **PLAIN), 22)
            else:
                disc(n, c - a * 0.004, a, r, part((226, 124, 32), [["led_round", r]], s="flat2", density=2.6, dirt=0.25, **PLAIN), 20)
        c = v3((s * 1.218, 1.085, 3.465))                      # side marker on the bumper's end
        box(n, c, (0.026, 0.070, 0.110), BLACKP)
        turned(n, c + (s * 0.012, 0, 0), (s, 0, 0), [(0.030, 0.0), (0.028, 0.010), (0.0, 0.016)], AMBERP, 12)
    for x, col in ((-0.085, (170, 44, 34)), (0.010, (70, 74, 60)), (0.100, (40, 72, 128))):       # air couplings in the notch
        cyl(n, (x, 1.130, 3.350), (x, 1.130, 3.440), 0.026, part(col, s="metal", density=1.2), n=10)
    box(n, (0, 1.115, 3.330), (0.420, 0.100, 0.060), CHASSISP)
    asm("skid_plate")
    G = lambda x, y, d=0.0: v3((x, y, 3.545 - 0.62 * (0.880 - y) - d))
    q = [(-0.640, 0.632), (0.640, 0.632), (0.800, 0.880), (-0.800, 0.880)]
    skin(n, G, q, hull([["skid_grille"]], density=1.2, unique=True), (0, -0.4, 1))
    skin(n, lambda x, y: G(x, y, 0.012), q, hull(density=0.4), (0, 0.4, -1))
    c = v3((0, 0.75, 3.46))
    band(n, [G(*p) for p in q], [G(*p, 0.012) for p in q], hull(density=0.6), closed=True, out=lambda p: p - c)
    for s in (1, -1):
        box(n, (s * 0.400, 0.995, 3.290), (0.076, 0.160, 0.220), CHASSISP)
        box(n, (s * 0.400, 0.800, 3.400), (0.050, 0.240, 0.060), CHASSISP)

    asm("steps")
    before = len(K.NODES[n])
    box(n, (1.045, 1.180, 3.090), (0.270, 0.205, 0.280), hull([["step_box"]], density=1.1))
    box(n, (1.075, 1.062, 3.080), (0.300, 0.018, 0.390), TREADP)
    box(n, (1.075, 1.010, 3.080), (0.260, 0.090, 0.370), hull(density=0.8))
    box(n, (0.890, 1.050, 3.230), (0.320, 0.100, 0.260), CHASSISP)
    for z in (3.010, 3.200):                                  # hanging step
        pipe(n, [(1.110, 0.975, z), (1.110, 0.660, z)], 0.015, hull(density=0.7), sides=6)
        box(n, (1.110, 0.800, z), (0.034, 0.050, 0.034), STEELP)
    box(n, (1.110, 0.655, 3.105), (0.130, 0.028, 0.240), TREADP)
    asm("mudguard")
    G = [(2.930, 1.000), (2.712, 1.425), (2.600, 1.445), (1.870, 1.445), (1.812, 1.395)]
    x0, x1 = 0.862, 1.205
    for (z0, y0), (z1, y1) in zip(G, G[1:]):
        band(n, [(x0, y0, z0), (x0, y1, z1)], [(x1, y0, z0), (x1, y1, z1)], TREADP if abs(y0 - y1) < 0.03 else hull(density=0.8), out=(0, 1, 0.8 if y0 < y1 else -0.2))
        band(n, [(x0, y0 - 0.014, z0), (x0, y1 - 0.014, z1)], [(x1, y0 - 0.014, z0), (x1, y1 - 0.014, z1)], part((54, 57, 45), [["underwing"]], s="metal", density=0.5, dirt=1.4), out=(0, -1, -0.5))
    band(n, [(x0, y, z) for z, y in G], [(x0, y - 0.014, z) for z, y in G], hull(density=0.7), out=(-1, 0, 0))
    band(n, [(x1, y, z) for z, y in G], [(x1, y - 0.050, z) for z, y in G], hull(density=0.7), out=(1, 0, 0))
    band(n, [(x1, y - 0.050, z) for z, y in G], [(x1 - 0.010, y - 0.014, z) for z, y in G], hull(density=0.4), out=(-1, 0, 0))
    for z in (2.480, 1.990):
        pipe(n, [(0.840, 1.418, z), (1.190, 1.418, z)], 0.016, CHASSISP, sides=6)
    T.twin(n, before)


# ------------------------------------------------------------------ chassis

def chassis(n):
    from ural_outer import leaves
    asm("frame")
    rail = part(CHASSIS, [["frame_rail"]], s="metal", density=0.6, dirt=1.0)
    for s in (1, -1):
        box(n, (s * 0.420, 1.085, -1.000), (0.085, 0.260, 5.620), rail)
        box(n, (s * 0.420, 0.985, 2.560), (0.085, 0.200, 1.540), rail)
    for z, h in ((3.180, 0.16), (1.700, 0.18), (0.900, 0.16), (0.000, 0.16), (-1.020, 0.18), (-1.712, 0.20), (-2.405, 0.18), (-3.300, 0.16)):
        box(n, (0, 1.060 if z < 1.8 else 0.985, z), (0.780, h, 0.085), CHASSISP)
    asm("engine")
    box(n, (0, 0.830, 2.700), (0.560, 0.440, 0.860), part((76, 82, 61), [["engine"]], s="metal", density=0.5, dirt=0.8), ch=0.04)
    box(n, (0, 0.900, 3.210), (0.740, 0.420, 0.070), part((40, 42, 38), [["shutters"]], s="metal", density=0.6, dirt=0.8))
    box(n, (0, 0.880, 1.930), (0.420, 0.340, 0.700), CHASSISP, ch=0.05)
    box(n, (0.02, 0.880, 0.900), (0.480, 0.380, 0.460), CHASSISP, ch=0.05)
    asm("axles")
    iron = part((70, 75, 55), s="metal", density=0.5, dirt=1.2)
    for i, z in enumerate(AXLES):
        y = WHEEL_R
        cyl(n, (-0.780, y, z), (0.780, y, z), 0.080, iron, n=12)
        turned(n, (0.0, y + 0.02, z), (1, 0, 0), [(0.080, -0.260), (0.170, -0.160), (0.225, -0.040), (0.225, 0.060), (0.160, 0.170), (0.080, 0.260)], iron, 18)
        cyl(n, (0.0, y + 0.090, z - 0.08), (0.0, y + 0.120, z + (0.26 if i else -0.34)), 0.090, iron, n=12)
        for s in (1, -1):
            turned(n, (s * 0.640, y, z), (s, 0, 0), [(0.078, -0.004), (0.140, 0.020), (0.165, 0.080), (0.182, 0.110), (0.182, 0.170), (0.120, 0.176)], iron, 14)
            turned(n, (s * (0.620 if i else 0.520), y + 0.185, z - 0.14), (s, 0, 0), [(0.0, -0.060), (0.075, -0.055), (0.075, 0.045), (0.0, 0.050)], BLACKP, 12)       # brake chamber
            box(n, (s * (0.640 if i else 0.540), y + 0.110, z - 0.10), (0.060, 0.120, 0.090), CHASSISP)
    asm("springs")
    for s in (1, -1):
        leaves(n, s * 0.470, [(2.930, 0.890), (2.65, 0.800), (2.350, 0.765), (2.05, 0.800), (1.770, 0.900)], 0.085, 4, thick=0.018)
        box(n, (s * 0.470, 0.705, 2.350), (0.135, 0.120, 0.190), CHASSISP)
        for z in (2.930, 1.770):
            box(n, (s * 0.450, 0.930, z), (0.090, 0.110, 0.090), CHASSISP)
        cyl(n, (s * 0.590, 0.640, 2.470), (s * 0.470, 1.030, 2.620), 0.036, BLACKP, n=10)
        leaves(n, s * 0.570, [(-1.090, 0.790), (-1.42, 0.880), (-1.712, 0.915), (-2.00, 0.880), (-2.335, 0.790)], 0.095, 6, thick=0.018)
        cyl(n, (s * 0.440, 0.760, -1.712), (s * 0.650, 0.760, -1.712), 0.095, CHASSISP, n=14)
        box(n, (s * 0.560, 0.840, -1.712), (0.130, 0.160, 0.200), CHASSISP)
        for z in AXLES[1:]:
            q = 0.06 if z < -1.7 else -0.06
            box(n, (s * 0.570, 0.720, z + q), (0.120, 0.130, 0.140), CHASSISP)
            pipe(n, [(s * 0.480, 0.520, z), (s * 0.470, 0.700, -1.712 - q * 1.6)], 0.030, CHASSISP, sides=8)
            cyl(n, (s * 0.700, 0.640, z - q * 2.4), (s * 0.460, 1.090, z - q * 4.0), 0.034, BLACKP, n=10)
    asm("shafts")
    for a, b, r in (((0.0, 0.840, 0.680), (0.0, 0.700, -0.780), 0.050), ((0.0, 0.700, -1.280), (0.0, 0.700, -2.160), 0.046), ((0.0, 0.780, 1.120), (0.0, 0.690, 2.020), 0.044)):
        cyl(n, a, b, r, CHASSISP, n=10)

    asm("rear_end")
    box(n, (0, 1.085, -3.810), (1.060, 0.260, 0.040), hull(density=1.0), faces={"-z": hull([["rear_plate"]], density=1.3, unique=True)})
    for s in (1, -1):
        box(n, (s * 0.445, 1.090, -3.840), (0.060, 0.120, 0.060), hull(density=0.8))
        e = v3((s * 0.445, 1.085, -3.868))
        pipe(n, [e + (a, b, -0.010) for a, b in ((0.036, 0.02), (0.056, -0.05), (0.030, -0.105), (-0.030, -0.105), (-0.056, -0.05), (-0.036, 0.02))], 0.015, hull(density=0.8), sides=7)
        box(n, (s * 0.800, 1.115, -3.770), (0.580, 0.190, 0.050), hull(density=0.9))            # lamp cluster on its arm, marker box
        for x, r, red in ((0.640, 0.052, False), (0.800, 0.076, True), (1.000, 0.046, True)):
            c = v3((s * x, 1.115, -3.822))
            turned(n, c, (0, 0, -1), [(r * 1.22, -0.030), (r * 1.22, 0.010), (r * 1.04, 0.014), (r * 1.00, 0.002)], BLACKP, 18)
            disc(n, c - (0, 0, 0.005), (0, 0, -1), r, part((196, 34, 26) if red else (220, 222, 218), [["led_round" if red else "roundlens", r]], s="flat2", density=2.4, dirt=0.3, **PLAIN), 18)
        box(n, (s * 1.130, 1.115, -3.760), (0.120, 0.190, 0.140), hull(density=0.9))
        box(n, (s * 1.130, 1.160, -3.834), (0.070, 0.030, 0.010), REDP)
        box(n, (s * 1.193, 1.160, -3.760), (0.010, 0.030, 0.070), REDP)
        box(n, (s * 1.010, 0.880, -3.330), (0.380, 0.460, 0.400), hull([["locker"]], density=0.9))       # locker and mud flap behind the wheels
        box(n, (s * 0.640, 1.060, -3.330), (0.380, 0.070, 0.070), CHASSISP)
        box(n, (s * 0.700, 1.060, -3.660), (0.066, 0.066, 0.240), CHASSISP)
        box(n, (s * 0.560, 1.060, -3.560), (0.300, 0.074, 0.070), CHASSISP)
        box(n, (s * 1.010, 0.760, -3.124), (0.430, 0.560, 0.014), part((34, 34, 34), [["mudflap"]], s="rubber", density=0.8, dirt=1.4))
    for x in (-0.150, 0.0, 0.150):
        box(n, (x, 1.190, -3.834), (0.105, 0.028, 0.010), REDP)
    cyl(n, (0, 1.060, -3.800), (0, 1.060, -3.870), 0.080, CHASSISP, n=14)
    pipe(n, [(0, 1.060, -3.860), (0, 1.060, -3.935), (0, 1.020, -3.985), (0, 0.965, -3.980), (0, 0.945, -3.935), (0, 0.965, -3.905)], 0.028, BLACKP, sides=8)
    box(n, (0, 0.905, -3.780), (1.760, 0.060, 0.060), hull(density=0.8))
    for s in (1, -1):
        box(n, (s * 0.420, 0.948, -3.784), (0.060, 0.120, 0.040), CHASSISP)

    asm("deck")
    for s in (1, -1):                                         # bolted plates along the frame that carry the launcher
        box(n, (s * 0.478, 1.108, -1.760), (0.030, 0.214, 3.260), part(CHASSIS, [["bolt_plate"]], s="metal", density=0.9, dirt=1.0))
    for z in (-0.40, -1.30, -2.31, -3.05):
        box(n, (0, 1.183, z), (0.980, 0.080, 0.110), CHASSISP)


def underslung(n):
    """Lockers, tanks, bottles and filters between the cab and the rear wheels."""
    asm("air_tanks")
    box(n, (0.880, 1.010, 0.762), (0.620, 0.300, 0.730), part((34, 35, 33), [["cover_black"]], s="vinyl", density=1.0, dirt=0.7))
    for z in (0.505, 0.770, 1.015):
        turned(n, (0.600, 0.735, z), (1, 0, 0), [(0.0, 0.0), (0.112, 0.004), (0.118, 0.030), (0.118, 0.560), (0.104, 0.592), (0.060, 0.612), (0.0, 0.618)], part((78, 86, 62), s="metal", density=0.8, dirt=0.9), 16)
        box(n, (1.200, 0.640, z), (0.014, 0.060, 0.050), STEELP)
    box(n, (0.880, 0.600, 0.762), (0.660, 0.060, 0.730), hull(density=0.8))
    for z in (0.390, 1.134):
        box(n, (0.880, 0.740, z), (0.640, 0.300, 0.014), hull(density=0.8))
    for z in (0.480, 1.040):
        box(n, (0.540, 1.060, z), (0.200, 0.080, 0.060), CHASSISP)
    asm("filter")
    turned(n, (1.060, 0.690, 0.220), (0, 1, 0), [(0.0, 0.0), (0.052, 0.002), (0.052, 0.050), (0.088, 0.056), (0.088, 0.330), (0.096, 0.334), (0.096, 0.356), (0.088, 0.360), (0.080, 0.400), (0.030, 0.420), (0.0, 0.420)], part((72, 80, 58), [["filter_can"]], s="metal", density=1.0, dirt=0.8), 16)
    box(n, (0.740, 0.980, 0.220), (0.560, 0.050, 0.060), CHASSISP)
    asm("battery_locker")
    box(n, (0.860, 0.920, -0.165), (0.680, 0.420, 0.450), hull([["locker"]], density=1.0))
    asm("fuel_tank")
    loft(n, [section((-0.850, 0.860, z), (1, 0, 0), (0, 1, 0), 0.660 - q, 0.540 - q, 0.085, 3) for z, q in ((0.560, 0.040), (0.574, 0.0), (1.486, 0.0), (1.500, 0.040))], part((82, 90, 66), [["tank"]], s="metal", density=0.9, dirt=0.9), smoothed=0.5)
    for z in (0.760, 1.300):
        loft(n, [section((-0.850, 0.860, z + o), (1, 0, 0), (0, 1, 0), 0.674, 0.554, 0.090, 3) for o in (-0.024, 0.024)], CHASSISP, caps=(False, False), smoothed=0.5)
        box(n, (-0.500, 0.980, z), (0.120, 0.160, 0.060), CHASSISP)
    turned(n, (-1.060, 1.105, 1.180), norm((-0.5, 0.86, 0)), [(0.050, -0.030), (0.050, 0.020), (0.066, 0.024), (0.066, 0.052), (0.052, 0.060), (0.0, 0.064)], part((76, 82, 60), [["fuelcap"]], s="metal", density=1.6), 16)
    box(n, (-1.020, 0.577, 1.020), (0.320, 0.026, 0.700), TREADP)
    asm("tool_locker")
    box(n, (-0.860, 0.900, 0.020), (0.680, 0.480, 0.860), hull([["locker"]], density=1.0))
    for z in (0.200, -0.250):
        for s in (1, -1):
            box(n, (s * 0.500, 1.060, z), (0.100, 0.070, 0.060), CHASSISP)

    asm("exhaust")
    rust = part((80, 70, 56), s="metal", density=0.7, dirt=0.8)
    cyl(n, (0.980, 0.800, 1.405), (0.980, 1.330, 1.405), 0.130, rust, n=16)
    box(n, (1.112, 1.060, 1.405), (0.020, 0.500, 0.280), hull([["heat_shield"]], density=1.2))
    pipe(n, [(0.980, 0.810, 1.405), (0.980, 0.700, 1.420), (0.900, 0.640, 1.560), (0.600, 0.640, 1.740), (0.200, 0.780, 1.860)], 0.050, rust, sides=9)
    pipe(n, [(0.980, 1.320, 1.405), (0.980, 1.400, 1.330), (0.900, 1.420, 1.240), (0.700, 1.380, 1.240)], 0.050, rust, sides=9)
    box(n, (0.680, 1.180, 1.405), (0.440, 0.060, 0.080), CHASSISP)


def behind_cab(n):
    asm("air_cleaner")
    c = v3((0.830, 1.700, 1.415))
    turned(n, c, (1, 0, 0), [(0.0, -0.330), (0.160, -0.326), (0.172, -0.300), (0.172, 0.270), (0.180, 0.274), (0.180, 0.300), (0.172, 0.304), (0.166, 0.330), (0.0, 0.336)], part((82, 91, 66), [["cleaner"]], s="metal", density=1.0, dirt=0.8), 24)
    for k in range(3):
        a = math.pi / 2 + 2 * math.pi * k / 3
        box(n, c + (0.300, 0.180 * math.sin(a), 0.180 * math.cos(a)), (0.060, 0.030, 0.030), STEELP, r=rot(0, -math.degrees(a), 0))
    stack = part((36, 37, 36), [["stack"]], s="rubber", density=1.0, dirt=0.7)
    x, z = 0.800, 1.440
    turned(n, (x, 1.860, z), (0, 1, 0), [(0.165, 0.0), (0.160, 0.080), (0.118, 0.200), (0.118, 0.560), (0.124, 0.564), (0.124, 0.590), (0.118, 0.594), (0.118, 0.720)], stack, 20)
    # hooded intake looking back
    loft(n, [section((x, 2.540 + h, z - o), (1, 0, 0), (0, 0, 1), w, l, 0.05, 2) for h, o, w, l in ((0.0, 0.0, 0.250, 0.250), (0.060, 0.020, 0.300, 0.300), (0.190, 0.040, 0.310, 0.330), (0.235, 0.055, 0.260, 0.270))], stack, smoothed=0.4)
    box(n, (x, 2.665, z - 0.200), (0.250, 0.110, 0.016), part((30, 31, 30), [["mesh_dark"]], s="metal", density=1.6, dirt=0.4))
    pipe(n, [(0.510, 1.700, 1.420), (0.420, 1.700, 1.500), (0.360, 1.560, 1.680), (0.320, 1.000, 1.760)], 0.062, BLACKP, sides=10)
    asm("behind_cab_frame")
    for s in (1, -1):
        box(n, (s * 0.440, 1.255, 1.440), (0.090, 0.090, 0.560), CHASSISP)
    for z in (1.600, 1.250):
        box(n, (0, 1.330, z), (1.900, 0.070, 0.070), CHASSISP)
    for z in (1.270, 1.560):
        box(n, (0.830, 1.450, z), (0.300, 0.190, 0.030), CHASSISP)

    asm("spare")
    c0, c1 = v3((TRACK, WHEEL_R, AXLES[0])), v3((-0.330, 1.985, 1.440))
    turn = rot(90, 0, 0)                                      # its outer side looks back
    for f in list(K.NODES["wheel_0_l"]):
        K.NODES[n].append({**f, "p": [turn @ (p - c0) + c1 for p in f["p"]], "n": [turn @ q for q in f["n"]], "bake": False})
    frame = hull(density=0.7)
    for x in (-0.960, 0.300):
        pipe(n, [(x, 1.340, 1.440), (x, 2.300, 1.440), (x + (0.14 if x < 0 else -0.14), 2.600, 1.440)], 0.030, frame, sides=8)
        box(n, (x, 1.345, 1.425), (0.080, 0.050, 0.400), frame)
    pipe(n, [(-0.820, 2.600, 1.440), (0.160, 2.600, 1.440)], 0.030, frame, sides=8)
    for x in (-0.700, 0.040):
        box(n, (x, 1.385, 1.425), (0.160, 0.050, 0.400), frame)

    asm("lockers")
    door = hull([["locker_door"]], density=1.1)
    box(n, (0.860, 1.680, 0.822), (0.680, 0.636, 0.710), hull([["rivets"]], density=0.9), faces={"+x": door})
    box(n, (-0.860, 1.690, 0.660), (0.680, 0.656, 0.400), hull([["rivets"]], density=0.9), faces={"-x": door})
    box(n, (-0.840, 1.757, 1.040), (0.640, 0.786, 0.350), hull([["rivets"]], density=0.9), faces={"-x": door})
    for s, z0, z1 in ((1, 0.50, 1.14), (-1, 0.50, 1.18)):
        for z in (z0 + 0.08, z1 - 0.08):
            box(n, (s * 0.760, 1.290, z), (0.700, 0.150, 0.060), CHASSISP)
    for x, z in ((1.204, 0.545), (-1.204, 0.540), (-1.164, 0.935)):                             # latches
        box(n, (x, 1.690, z), (0.018, 0.060, 0.034), STEELP)
    asm("power_box")
    box(n, (-1.000, 1.250, 1.030), (0.300, 0.240, 0.340), hull(density=0.8), faces={"-x": hull([["power_box"]], density=1.6, unique=True)})
    cyl(n, (-1.148, 1.205, 1.130), (-1.196, 1.205, 1.130), 0.034, BLACKP, n=10)
    cyl(n, (-1.148, 1.310, 1.110), (-1.186, 1.310, 1.110), 0.024, part((60, 120, 72), s="metal", density=1.0), n=10)


# ------------------------------------------------------------------ wheels

def wheel(n, c):
    """One wheel, its outer side to port: 395/85 R20 with a chevron tread on a two-piece bolted rim, inflation line and planet hub."""
    asm("wheels")
    c = v3(c)
    R, w, bead = WHEEL_R, 0.190, 0.282
    rubber = part((42, 41, 39), [["sidewall", R, bead]], s="flat2", density=1.25, dirt=1.0, **PLAIN)
    T.tyre(n, c, R - 0.020, w, bead, rubber, part((24, 24, 23), [["grooves"]], s="flat2", density=0.7, dirt=1.0, **PLAIN), steps=24)
    lug = part((45, 44, 41), [["lug"]], s="rubber", density=1.0, dirt=1.1)
    m = 24
    for k in range(m):
        for e in (1, -1):
            a = 2 * math.pi * (k + (0.5 if e < 0 else 0.0)) / m
            up = v3((0, math.cos(a), math.sin(a)))
            t = np.cross((1, 0, 0), up)
            q = c + up * (R - 0.026)
            # raked shoulder block reaching over the edge, its inner end further round: a chevron
            ring = lambda d, h: [q + up * (d - (0.016 if d > 0 else 0.062) * max(0.0, x - 0.150) / 0.042) + v3((e * x, 0, 0)) + t * (y + (0.150 - x) * 0.36) for x, y in ((0.030, -h), (0.150, -h), (0.192, -h * 0.9), (0.192, h * 0.9), (0.150, h), (0.030, h))]
            loft(n, [ring(-0.012, 0.050), ring(0.026, 0.044)], lug, caps=(False, True), smoothed=0.95)
    lathe(n, c, (1, 0, 0), [(0.150, 0.060), (0.196, 0.052), (0.206, 0.030), (0.236, 0.030), (0.244, 0.072), (0.256, 0.120), (0.283, 0.160), (0.300, 0.140)], part((64, 70, 52), [["wheel_m142"]], s="metal", density=1.5, dirt=0.9, **PLAIN), 24)
    lathe(n, c, (1, 0, 0), [(0.0, 0.172), (0.052, 0.170), (0.064, 0.160), (0.066, 0.140), (0.112, 0.134), (0.126, 0.118), (0.128, 0.084), (0.156, 0.080), (0.156, 0.052)], part((68, 74, 55), [["hub_ural"]], s="metal", density=2.0, dirt=0.8, **PLAIN), 20)
    for k in range(10):
        a = 2 * math.pi * k / 10
        q = c + (0.054, 0.176 * math.cos(a), 0.176 * math.sin(a))
        cyl(n, q, q + (0.030, 0, 0), 0.0135, STEELP, n=6)
    for k in range(16):
        a = 2 * math.pi * (k + 0.5) / 16
        q = c + (0.028, 0.221 * math.cos(a), 0.221 * math.sin(a))
        cyl(n, q, q + (0.016, 0, 0), 0.0095, STEELP, n=5)
    disc(n, c - (0.150, 0, 0), (-1, 0, 0), 0.288, part((54, 58, 44), s="metal", density=0.6, dirt=1.2), 20)
    pipe(n, [c + (0.168, 0.020, 0), c + (0.190, 0.060, 0.012), c + (0.150, 0.150, 0.040), c + (0.095, 0.205, 0.056), c + (0.060, 0.232, 0.062)], 0.008, BLACKP, sides=5)
    box(n, c + (0.048, 0.224, -0.030), (0.040, 0.030, 0.070), CHASSISP, r=rot(0, 8, 0))


def build():
    import m142_launcher as L
    cab(H)
    doorsets = doors()
    bumper(H)
    chassis(H)
    underslung(H)
    hub = (TRACK, WHEEL_R, AXLES[0])
    wheel("wheel_0_l", hub)
    behind_cab(H)
    T.copies("wheel_0_l", {"wheel_%d_%s" % (i, "l" if s > 0 else "r"): (s * TRACK, WHEEL_R, z) for i, z in enumerate(AXLES) for s in (1, -1)}, hub)
    L.build()
    return doorsets

"""Cab of the M142 as Army and Marine photographs and the truck's manual (TM 9-2320-366-10-1) show it: green plate with a black lining
overhead, the instrument panel, steering wheel and pedals to port, the map display in the middle, the fire control unit to starboard,
three seats, radios on the shelf behind. Built by model_m142.py. Faces lie WALL inside the armour and are cut along its points.
"""
import math

import numpy as np

import m142_dash
import truck_kit as T
from m142_outer import DOOR, PANE_DRIVER, PANE_MATE, PANE_SIDE, dense, turned
from m142_shape import BACK, FLOOR, WALL, along, flank, front, half, nose
from truck_kit import K, asm, band, box, cyl, disc, drum, grown, lathe, loft, norm, paint, pipe, rot, rounded, section, skin, v3  # noqa: F401

D = m142_dash.D
N = "interior"
GREEN, VINYL, BLACK, GREY, CLOTH, MAT, STEEL, TAN, OLIVE = (88, 98, 71), (58, 65, 49), (33, 34, 35), (92, 94, 90), (54, 55, 53), (92, 93, 88), (150, 152, 152), (164, 146, 108), (98, 108, 78)
PLAIN = dict(noedge=True)
EYE_Y, EYE_Z, MID_Z = 2.335, 2.620, 2.495   # riders' eyes: the outer pair, the one between them further back
SEATS = {"driver": (0.560, EYE_Z), "launcher": (-0.560, EYE_Z), "chief": (0.0, MID_Z)}
CUSHION = 1.318


def p_(c, d=(), s="vinyl", density=1.0, **kw):
    return paint(c, s, list(d), density=density, dirt=0.0, **kw)


SHEET, BLACKP, GREYP, STEELP = p_(GREEN, s="flat2", density=0.7, **PLAIN), p_(BLACK, s="rubber", density=0.8), p_(GREY, s="metal", density=0.8), p_(STEEL, s="metal", density=1.0)
KNOBP, RUBBERP = p_((26, 26, 27), s="rubber", density=1.4), p_((32, 32, 32), s="rubber", density=0.6)
WIRE = p_((24, 24, 25), s="rubber", density=0.8)

# ------------------------------------------------------------------ shell

TOP, LEDGE, SILL_I, WALL_X, TRAY = 2.668, 1.545, 1.345, 0.815, 0.675
YI = [SILL_I, 1.420, 1.530, LEDGE, 1.560, 1.590, 1.800, 2.020, 2.035, 2.060, 2.080, 2.100, 2.110, 2.125, 2.300, 2.500, TOP]
REAR_I = along([(BACK + WALL, TOP), (BACK + WALL, 2.110), (2.078, 2.020), (2.280, LEDGE)], YI)                    # (z, y)
STEP = [(2.280, LEDGE), (2.735, LEDGE)] + along([(2.735, LEDGE), (2.875, SILL_I)], YI)[1:]


def xi(y):
    return float(flank(0, y, WALL)[0])


def zi(y):
    return float(nose(0, y, WALL)[2])


def shell():
    asm("cab_lining")
    mid = v3((0, 2.0, 2.7))
    inward = lambda p: mid - p
    I = lambda x, y, d=0.0: nose(x, y, WALL + d)
    ring = [(xi(y), y) for y in YI] + [(-xi(y), y) for y in YI[::-1]]
    skin(N, I, ring, p_(GREEN, [["m142_front_inside"]], s="flat2", density=0.95, **PLAIN), (0, -0.2, -1), holes=[PANE_DRIVER, PANE_MATE], us=[-0.45, 0.0, 0.45], vs=YI, lines=[[(-xi(y), y), (xi(y), y)] for y in YI if 2.03 < y < 2.12 or 1.52 < y < 1.60])
    for loop in (PANE_DRIVER, PANE_MATE):
        m = v3(nose(sum(p[0] for p in loop) / len(loop), 2.395, 0.03))
        band(N, [nose(*p, 0.010) for p in loop], [I(*p) for p in loop], RUBBERP, closed=True, out=lambda p: m - p)
        band(N, [nose(*p, 0.016) for p in loop], [nose(*p, 0.016) for p in grown(loop, -0.013)], RUBBERP, closed=True, out=(0, -0.4, -1))
        big = grown(loop, 0.045)
        G = lambda x, y: I(x, y, 0.012)
        skin(N, G, big, p_(GREEN, [["frame_bolts"]], s="flat2", density=1.0, **PLAIN), (0, -0.4, -1), holes=[loop])
        band(N, [G(*p) for p in big], [I(*p) for p in big], SHEET, closed=True, out=lambda p: p - m)
        band(N, [G(*p) for p in loop], [I(*p) for p in loop], RUBBERP, closed=True, out=lambda p: m - p)
    F = lambda z, y, d=0.0: flank(z, y, WALL + d)
    side = [(zi(y), y) for y in YI] + REAR_I + STEP[1:]
    skin(N, F, side, p_(GREEN, [["m142_side_inside"]], s="flat2", density=0.8, **PLAIN), (-1, 0, 0), holes=[grown(DOOR, 0.006)], us=[2.30, 2.75, 3.05], vs=YI, mirror=N)
    loop = grown(DOOR, 0.006)
    band(N, [F(*p, 0.002) for p in grown(loop, 0.018)], [F(*p, 0.002) for p in grown(loop, -0.026)], RUBBERP, mirror=N, closed=True, out=(-1, 0, 0))
    wall = [p for p in REAR_I if p[1] > 2.1099]
    skin(N, lambda x, y: v3((x, y, BACK + WALL)), [(xi(y), y) for _, y in wall] + [(-xi(y), y) for _, y in wall[::-1]], p_(GREEN, [["m142_back_inside"]], s="flat2", density=0.8, **PLAIN), (0, 0, 1), us=[0.0], vs=YI)
    low = [p for p in REAR_I if p[1] < 2.1101]
    loft(N, [[v3((a * xi(y), y, z)) for a in (-1, -0.5, 0, 0.5, 1)] for z, y in low], SHEET, closed=False, smoothed=0.5, out=(0, 0.6, 1))
    asm("headlining")
    cloth = p_(CLOTH, [["quilt"]], s="flat2", density=0.9, **PLAIN)
    r = xi(TOP)
    skin(N, lambda x, z: v3((x, TOP, z)), [(-r, BACK + WALL), (r, BACK + WALL), (r, zi(TOP)), (-r, zi(TOP))], cloth, (0, -1, 0), us=[-0.45, 0, 0.45])
    asm("cab_floor")
    mat = p_(MAT, [["ribmat_fine"]], s="rubber", density=1.0, **PLAIN)
    z0, z1, y1 = 2.280, 3.316, 1.215
    skin(N, lambda x, z: v3((x, FLOOR, z)), [(-TRAY, z0), (TRAY, z0), (TRAY, z1), (-TRAY, z1)], mat, (0, 1, 0), us=[0.0])
    for a, b, spec, o in (((TRAY, FLOOR), (TRAY, y1), SHEET, (-1, 0, 0)), ((TRAY, y1), (WALL_X, y1), mat, (0, 1, 0))):
        band(N, [(a[0], a[1], z0), (a[0], a[1], z1)], [(b[0], b[1], z0), (b[0], b[1], z1)], spec, mirror=N, out=o)
    up = [(z0, y1), (z1, y1), (z1, SILL_I)] + STEP[::-1]
    skin(N, lambda z, y: v3((WALL_X, y, z)), up, SHEET, (-1, 0, 0), vs=[SILL_I, 1.420, 1.530], mirror=N)
    steps = STEP + [(z1, SILL_I), (zi(SILL_I), SILL_I)]
    band(N, [(WALL_X, y, z) for z, y in steps], [F(z, y) for z, y in steps], p_(GREEN, [["kick"]], s="flat2", density=0.7, **PLAIN), mirror=N, smoothed=False, out=(0, 1, 0.3))
    band(N, [(-WALL_X, SILL_I, z1), (0, SILL_I, z1), (WALL_X, SILL_I, z1)], [(-WALL_X, SILL_I, zi(SILL_I)), (0, SILL_I, zi(SILL_I)), (WALL_X, SILL_I, zi(SILL_I))], mat, out=(0, 1, 0))
    for z, o in ((z0, 1), (z1, -1)):                          # ends of the tray
        top = LEDGE if o > 0 else SILL_I
        skin(N, lambda x, y: v3((x, y, z)), [(-TRAY, FLOOR), (TRAY, FLOOR), (TRAY, y1), (WALL_X, y1), (WALL_X, top), (-WALL_X, top), (-WALL_X, y1), (-TRAY, y1)], SHEET, (0, 0, o))
    asm("hatch_inside")
    h = v3((-0.290, TOP, 2.300))
    turned(N, h, (0, -1, 0), [(0.385, 0.0), (0.380, 0.022), (0.350, 0.024), (0.345, 0.004)], SHEET, 26)
    turned(N, h, (0, -1, 0), [(0.343, 0.003), (0.330, 0.012), (0.0, 0.016)], p_((50, 52, 48), [["hatch_pad"]], s="vinyl", density=1.0), 26)
    for s in (1, -1):
        pipe(N, [h + (s * 0.13, -0.012, 0.10), h + (s * 0.13, -0.046, 0.10), h + (s * 0.13, -0.046, -0.02), h + (s * 0.13, -0.012, -0.02)], 0.008, STEELP, sides=6)
    box(N, h + (0, -0.026, -0.335), (0.110, 0.036, 0.050), BLACKP)


def linings():
    """Inner faces of the doors, on nodes that swing with them."""
    for s, name in ((1, "door_l_in"), (-1, "door_r_in")):
        asm(name)
        F = lambda z, y, d=0.0: flank(z, y, WALL + d) * (s, 1, 1)
        o = v3((-s, 0, 0))
        skin(name, F, DOOR, p_(GREEN, [["m142_door_inside"]], s="flat2", density=0.9, **PLAIN), o, holes=[PANE_SIDE], us=[2.75, 3.05], vs=YI)
        m = v3(F(2.81, 2.395))
        band(name, [F(*p, 0.010 - WALL) for p in PANE_SIDE], [F(*p, 0.012) for p in PANE_SIDE], RUBBERP, closed=True, out=lambda p: m - p)
        band(name, [F(*p, 0.016 - WALL) for p in PANE_SIDE], [F(*p, 0.016 - WALL) for p in grown(PANE_SIDE, -0.012)], RUBBERP, closed=True, out=o)
        big = grown(PANE_SIDE, 0.045)
        skin(name, lambda z, y: F(z, y, 0.012), big, p_(GREEN, [["frame_bolts"]], s="flat2", density=1.0, **PLAIN), o, holes=[PANE_SIDE])
        band(name, [F(*p, 0.012) for p in big], [F(*p, 0.0) for p in big], SHEET, closed=True, out=lambda p: p - m)
        # padded panel, combat lock with its bars, pull handle, strap
        q = dense(rounded([(3.270, 1.440), (3.270, 2.030), (2.560, 2.030), (2.560, 1.930), (2.700, 1.640), (2.830, 1.640), (2.940, 1.440)], 0.030, 2), 0.2)
        skin(name, lambda z, y: F(z, y, 0.014), q, p_(CLOTH, [["quilt"]], s="flat2", density=1.0, **PLAIN), o, vs=YI)
        c = v3(F(2.95, 1.80))
        band(name, [F(*p, 0.014) for p in q], [F(*p, 0.0) for p in grown(q, 0.006)], BLACKP, closed=True, out=lambda p: (0, p[1] - c[1], p[2] - c[2]))
        a = F(2.780, 1.790, 0.016)
        box(name, a + o * 0.010, (0.022, 0.120, 0.150), p_(GREEN, [["blank"]], s="metal", density=1.4))
        cyl(name, a + o * 0.018, a + o * 0.046, 0.016, STEELP, n=10)
        pipe(name, [a + o * 0.040, a + o * 0.046 + (0, -0.030, 0.050), a + o * 0.046 + (0, -0.050, 0.130)], 0.009, p_((150, 40, 30), s="rubber", density=1.2), sides=7)
        for y0, y1, z in ((1.855, 2.215, 2.600), (1.730, 1.520, 2.790)):
            pipe(name, [F(2.780, y0, 0.026), F(z, y1, 0.022)], 0.008, STEELP, sides=6)
        pipe(name, [F(3.180, 1.880, 0.012), F(3.170, 1.878, 0.060), F(2.990, 1.878, 0.060), F(2.980, 1.880, 0.012)], 0.012, BLACKP, sides=7)


# ------------------------------------------------------------------ dash

DASH_T, DASH_B = (1.995, 3.128), (1.632, 3.064)               # (y, z) of the face's edges; it leans back towards the glass
_d = norm((0, DASH_T[0] - DASH_B[0], DASH_T[1] - DASH_B[1]))
_n = norm(np.cross((1, 0, 0), _d))
_n = _n if _n[2] < 0 else -_n
DASH_H = math.dist(DASH_T, DASH_B)
ON_FACE = np.column_stack([v3((1, 0, 0)), _d, -_n])           # axes of a box set on the dash, its -z side to the riders
PANEL_V, LIFT = 0.196, 0.022


def on_dash(x, v, lift=0.0):
    return v3((x, DASH_B[0], DASH_B[1])) + _d * v + _n * lift


def on_panel(dx, v, lift=0.0):
    return on_dash(D.CX + dx, PANEL_V + v, LIFT + lift)


def plate(x0, x1, v0, v1, lift, r, spec, rim_spec=None):
    """Raised plate on the dash face; drawn u to the right as the riders see it."""
    c = (x0 + x1) / 2
    F = lambda u, v: on_dash(c - u, v, lift)
    q = rounded([((x0 - x1) / 2, v0), ((x1 - x0) / 2, v0), ((x1 - x0) / 2, v1), ((x0 - x1) / 2, v1)], r, 3)
    skin(N, F, q, spec, _n)
    m = F(0, (v0 + v1) / 2)
    band(N, [F(*p) for p in q], [on_dash(c - a, b, 0.0) for a, b in grown(q, 0.006)], rim_spec or BLACKP, closed=True, out=lambda p: p - m)


def quad(at, n):
    return {"at": [list(map(float, p)) for p in at], "n": list(map(float, n)), "uv": [0, 0, 1, 1]}


def dash():
    asm("dash")
    xt, xb = 1.045, 0.935
    xs = np.linspace(-1, 1, 13)
    edge = [v3((a * xt, DASH_T[0], DASH_T[1])) for a in xs]
    base = [v3((a * (xi(2.02) - 0.004), 2.020, zi(2.020) - 0.002)) for a in xs]
    top = p_(GREEN, [["dash_top"]], s="flat2", density=0.9, **PLAIN)
    loft(N, [base, [a * 0.4 + b * 0.6 + v3((0, 0.004, 0)) for a, b in zip(base, edge)], [p + (0, 0.004, 0.014) for p in edge], [p + _n * 0.004 - _d * 0.018 for p in edge]], top, closed=False, smoothed=0.3, out=(0, 1, -0.3))
    h = DASH_H - 0.016
    skin(N, lambda u, v: on_dash(-u, v), [(-xb, 0.0), (xb, 0.0), (xt, h), (-xt, h)], p_(GREEN, [["m142_dash_face"]], s="flat2", density=1.1, **PLAIN), _n)
    band(N, [on_dash(x, 0.0) for x in (-xb, 0, xb)], [(x, 1.665, 3.470) for x in (-xb, 0, xb)], SHEET, out=(0, -1, 0))
    for s in (1, -1):                                         # ends beside the doors
        T.fan(N, [on_dash(s * xb, 0.0), on_dash(s * xt, h), (s * xt, 2.000, 3.135), (s * xt, 2.020, 3.420), (s * xb, 1.665, 3.470)], SHEET, (s, 0, 0))
    for x in (0.860, 0.250, -0.250, -0.860):                  # defroster slots along the glass
        box(N, (x, 2.022, 3.350), (0.260, 0.012, 0.045), p_(BLACK, [["louvre_row"]], s="rubber", density=1.6), skip=("-y",))

    asm("instrument_panel")
    w, hh = D.PW / 2, D.PH / 2
    plate(D.CX - w - 0.010, D.CX + w + 0.010, PANEL_V - hh - 0.010, PANEL_V + hh + 0.010, LIFT, 0.012, p_((40, 43, 38), [["m142_panel"]], s="flat2", density=2.1, unique=True, **PLAIN), SHEET)
    for kind, (dx, v, r) in D.GAUGES.items():
        turned(N, on_panel(dx, v), _n, [(r * 1.10, 0.0005), (r * 1.09, 0.010), (r * 1.02, 0.013), (r * 0.965, 0.002)], p_((46, 48, 48), s="metal", density=1.2), 22)
        disc(N, on_panel(dx, v, 0.0020), _n, r * 1.02, p_((20, 20, 20), [["gauge", r, kind]], s="flat2", density=2.1, unique=True, **PLAIN), 20)
    for dx, v in m142_dash.SWITCHES:
        box(N, on_panel(dx, v, 0.005), (0.026, 0.044, 0.012), p_((34, 35, 36), s="rubber", density=1.6), faces={"-z": p_((30, 31, 32), [["rocker_u"]], s="rubber", density=3.0)}, r=ON_FACE)
    for dx in (-w + 0.010, -w / 3, w / 3, w - 0.010):
        for v in (-hh + 0.008, hh - 0.008):
            cyl(N, on_panel(dx, v, -0.001), on_panel(dx, v, 0.003), 0.0055, STEELP, n=6)
    dx, v, bw, bh = m142_dash.SELECTOR                        # gear selector: window above, six keys under it
    for a, b, c, d in ((0, 0.089, bw, 0.008), (0, -0.089, bw, 0.008), (bw / 2 - 0.004, 0, 0.008, bh), (-bw / 2 + 0.004, 0, 0.008, bh)):
        box(N, on_panel(dx + a, v + b, 0.004), (c, d, 0.010), BLACKP, r=ON_FACE)
    for k, key in enumerate(("R", "MODE", "N", "UP", "D", "DN")):
        at = on_panel(dx + (0.022 if k % 2 == 0 else -0.022), v + 0.012 - 0.034 * (k // 2), 0.004)
        box(N, at, (0.034, 0.026, 0.008), KNOBP, faces={"-z": p_((36, 37, 38), [["key", key]], s="rubber", density=3.2, unique=True)}, r=ON_FACE)
    dx, v, bw, bh = m142_dash.LIGHTS                          # light switch, three levers
    box(N, on_panel(dx, v, 0.005), (bw, bh, 0.012), p_((36, 38, 34), [["light_switch"]], s="metal", density=2.2), r=ON_FACE, faces={"-z": p_((36, 38, 34), [["light_switch"]], s="metal", density=2.4, unique=True)})
    for a, b, turn in ((0.0, 0.022, 0), (0.020, -0.026, 40), (-0.020, -0.026, -40)):
        q = on_panel(dx + a, v + b, 0.011)
        cyl(N, q, q + _n * 0.010, 0.010, BLACKP, n=10)
        e = norm(_d * math.cos(math.radians(turn)) * (1 if turn == 0 else -1) + v3((1, 0, 0)) * math.sin(math.radians(turn)))
        pipe(N, [q + _n * 0.010 - e * 0.004, q + _n * 0.012 + e * 0.030], 0.0045, STEELP, sides=6)
    dx, v, r = m142_dash.MINDER                               # air cleaner gauge
    turned(N, on_panel(dx, v), _n, [(r * 1.08, 0.0), (r * 1.05, 0.012), (r * 0.92, 0.014), (r * 0.88, 0.006)], BLACKP, 18)
    disc(N, on_panel(dx, v, 0.006), _n, r * 0.90, p_((188, 190, 178), [["minder"]], s="flat2", density=2.4, unique=True, **PLAIN), 16)
    for (dx, v, r), c, hgt in ((m142_dash.KNOB, KNOBP, 0.020), (m142_dash.KEY, STEELP, 0.008), (m142_dash.BUTTON, p_((32, 33, 34), s="rubber", density=1.4), 0.010)):
        cyl(N, on_panel(dx, v), on_panel(dx, v, hgt), r, c, n=14)

    asm("middle_console")
    plate(0.028, 0.206, 0.030, 0.330, 0.008, 0.012, p_((40, 43, 38), [["m142_heater"]], s="flat2", density=1.6, unique=True, **PLAIN), SHEET)
    for v in (0.250, 0.185, 0.120):
        q = on_dash(0.117, v, 0.008)
        turned(N, q, _n, [(0.024, 0.0), (0.021, 0.016), (0.017, 0.020), (0.0, 0.020)], KNOBP, 14)
        box(N, q + _n * 0.021, (0.005, 0.028, 0.004), p_((220, 220, 214), s="flat2", density=1.0), r=ON_FACE)
    for x in (0.975, -0.205, -0.955):                         # round vents
        c = on_dash(x, 0.285, 0.0)
        drum(N, c, c + _n * 0.026, 0.044, BLACKP, p_(BLACK, [["vent_round", 0.043]], s="rubber", density=2.2), steps=16)
    asm("under_dash")
    box(N, (-0.560, 1.560, 3.330), (0.620, 0.200, 0.180), p_((58, 64, 48), [["heater_box"]], s="metal", density=0.9), ch=0.03)
    for x in (-0.36, -0.76):
        pipe(N, [(x, 1.480, 3.330), (x, 1.420, 3.265), (x + 0.02, 1.340, 3.203), (x + 0.02, 1.150, 3.200)], 0.022, RUBBERP, sides=7)
    pipe(N, [(0.160, 1.640, 3.360), (0.130, 1.460, 3.270), (0.110, 1.360, 3.196), (0.100, 1.145, 3.192)], 0.030, WIRE, sides=7)
    screens = {"dash": [quad([on_panel(a * w, b * hh, 0.0036) for a, b in ((1, 1), (-1, 1), (-1, -1), (1, -1))], _n)]}
    screens["fire_control"] = [fire_control()]
    screens["map"] = [map_unit()]
    return screens


def unit(c, tilt, w, h, deep, colour, gw, gh, gy, mark):
    """Hardened display on its stand: ribbed case, bezel, glass set back. Returns a function (a, b, lift) over its front."""
    r = rot(0, tilt, 0)                                       # local +z looks away from the rider
    body = p_(colour, s="metal", density=1.2)
    W = lambda a, b, q=0.0: c + r @ v3((a, b, -q))
    box(N, W(0, 0, -deep / 2), (w, h, deep), body, r=r, faces={"-z": p_(colour, [[mark]], s="metal", density=2.2, unique=True)}, ch=0.0)
    for k in range(7):                                        # cooling ribs round the case
        b = h * ((k + 0.5) / 7 - 0.5)
        for s in (1, -1):
            box(N, W(s * (w / 2 + 0.004), b, -deep * 0.52), (0.008, h / 7 * 0.55, deep * 0.80), body, r=r)
    F = lambda a, b, q=0.0: W(a, b + gy, q)
    for a, b, x, y in ((0, gh / 2 + 0.006, gw + 0.024, 0.012), (0, -gh / 2 - 0.006, gw + 0.024, 0.012), (gw / 2 + 0.006, 0, 0.012, gh), (-gw / 2 - 0.006, 0, 0.012, gh)):
        box(N, F(a, b, 0.004), (x, y, 0.010), BLACKP, r=r)
    n = -r[:, 2]
    return W, F, n, r


def fire_control():
    asm("fire_control")
    c = v3((-0.560, 1.868, 3.040))
    W, F, n, r = unit(c, 14.0, 0.370, 0.270, 0.110, OLIVE, 0.210, 0.140, 0.026, "fcs_bezel")
    for k in range(6):                                        # keys down both sides and under the glass
        for s in (1, -1):
            if k < 5:
                box(N, W(s * 0.148, 0.094 - 0.034 * k, 0.003), (0.026, 0.022, 0.008), KNOBP, r=r, faces={"-z": p_((38, 39, 40), [["key", "F%d" % (k + 1 + (5 if s < 0 else 0))]], s="rubber", density=3.2, unique=True)})
        box(N, W(0.088 - 0.035 * k, -0.084, 0.003), (0.026, 0.018, 0.008), KNOBP, r=r)
    for k, b in enumerate((0.098, 0.030)):                    # guarded arming and firing switches on its side
        q = W(0.196, b, -0.030)
        box(N, q, (0.024, 0.044, 0.040), p_((184, 34, 30), [["guard"]], s="rubber", density=1.8), r=r @ rot(0, 0, -14))
    cyl(N, W(0.120, -0.112, 0.0), W(0.120, -0.112, 0.016), 0.013, KNOBP, n=12)
    cyl(N, W(-0.120, -0.112, 0.0), W(-0.120, -0.112, 0.016), 0.013, KNOBP, n=12)
    for s in (1, -1):                                         # its stand, handles on both sides
        box(N, W(s * 0.120, -0.060, -0.145), (0.030, 0.300, 0.075), p_(OLIVE, [["blank"]], s="metal", density=1.0), r=r)
        pipe(N, [W(s * 0.196, 0.112, -0.060), W(s * 0.216, 0.108, -0.050), W(s * 0.216, -0.108, -0.050), W(s * 0.196, -0.112, -0.060)], 0.007, BLACKP, sides=6)
    # keyboard folded out under it
    k = c + (0, -0.172, -0.030)
    t = rot(0, 72.0, 0)
    box(N, k, (0.330, 0.130, 0.024), p_((52, 54, 56), s="metal", density=1.0), r=t, faces={"-z": p_((44, 46, 48), [["keyboard"]], s="rubber", density=2.6, unique=True)})
    for s in (1, -1):
        box(N, k + (s * 0.120, 0.010, 0.074), (0.024, 0.026, 0.060), BLACKP)
    for a, z in ((0.10, 0.0), (0.04, 0.02), (-0.06, 0.01)):   # leads from its back
        p = W(a, -0.100, -0.112)
        cyl(N, p, p + (0, -0.008, 0.030), 0.014, STEELP, n=8)
        pipe(N, [p + (0, -0.008, 0.028), p + (0.02, -0.050, 0.055 + z), p + (0.05, -0.120, 0.030), p + (0.09, -0.190, 0.030)], 0.009, WIRE, sides=6)
    return quad([F(a * 0.105, b * 0.070, 0.0015) for a, b in ((1, 1), (-1, 1), (-1, -1), (1, -1))], n)


def map_unit():
    asm("map_display")
    c = v3((-0.040, 1.890, 3.000))
    W, F, n, r = unit(c, 10.0, 0.270, 0.205, 0.062, TAN, 0.180, 0.129, 0.014, "map_bezel")
    for k in range(6):
        box(N, W(0.090 - 0.036 * k, -0.076, 0.003), (0.024, 0.016, 0.007), KNOBP, r=r)
    for s in (1, -1):
        for b in (0.085, -0.085):
            cyl(N, W(s * 0.122, b, -0.002), W(s * 0.122, b, 0.004), 0.006, STEELP, n=6)
    pipe(N, [W(0, -0.020, -0.060), W(0, -0.050, -0.110), v3((-0.040, 1.800, 3.095))], 0.022, p_(TAN, s="metal", density=0.9), sides=8)       # stalk to the dash
    box(N, W(0, -0.020, -0.066), (0.110, 0.080, 0.012), p_(TAN, s="metal", density=1.0), r=r)
    p = W(-0.090, -0.060, -0.062)
    pipe(N, [p, p + (0, -0.020, 0.040), p + (-0.020, -0.110, 0.070), p + (-0.040, -0.180, 0.090)], 0.008, WIRE, sides=6)
    return quad([F(a * 0.090, b * 0.0645, 0.0015) for a, b in ((1, 1), (-1, 1), (-1, -1), (1, -1))], n)


# ------------------------------------------------------------------ controls

WHEEL = v3((0.560, 1.858, 2.918))
AXIS = norm((0, 0.780, -0.626))             # up the column, towards the driver
WHEEL_RR = 0.206


def steering():
    asm("steering_column")
    e1, e2 = v3((1, 0, 0)), np.cross(AXIS, (1, 0, 0))
    cyl(N, WHEEL - AXIS * 0.560, WHEEL - AXIS * 0.150, 0.026, BLACKP, n=12)
    sec = lambda t, w, h, o=0.0: section(WHEEL - AXIS * t + e2 * o, e1, e2, w, h, 0.022, 2)
    loft(N, [sec(0.260, 0.080, 0.075), sec(0.225, 0.110, 0.100, 0.004), sec(0.090, 0.115, 0.100, 0.004), sec(0.050, 0.090, 0.085)], p_((40, 42, 38), s="vinyl"), smoothed=0.45)
    a = WHEEL - AXIS * 0.110 + e1 * 0.056                     # turn signal lever to port
    pipe(N, [a, a + e1 * 0.090 + AXIS * 0.010], 0.007, BLACKP, sides=6)
    loft(N, [section(a + e1 * q + AXIS * 0.011, e2, AXIS, w, w, w * 0.3, 2) for q, w in ((0.085, 0.014), (0.095, 0.024), (0.175, 0.026), (0.183, 0.016))], KNOBP, smoothed=0.4)
    asm("steering_wheel")
    n = "steering_wheel"
    ring = lambda q: WHEEL + (e1 * math.cos(q) + e2 * math.sin(q)) * WHEEL_RR
    m, k = 30, 8
    R = []
    for i in range(m):
        q = 2 * math.pi * i / m
        o = norm(ring(q) - WHEEL)
        R.append([ring(q) + (o * math.cos(b) + AXIS * math.sin(b)) * 0.0150 for b in (2 * math.pi * j / k for j in range(k))])
    loft(n, R + R[:1], p_((34, 35, 36), s="rubber", density=1.1), caps=(False, False), smoothed=0.2)
    turned(n, WHEEL, AXIS, [(0.050, -0.045), (0.064, -0.020), (0.066, 0.012), (0.056, 0.026)], p_((40, 41, 42), s="vinyl", density=1.2), 20)
    disc(n, WHEEL + AXIS * 0.026, AXIS, 0.056, p_((44, 45, 47), [["horn_pad"]], s="vinyl", density=1.8), 20)
    for deg in (0, 180, 90):                                  # three spokes, each pierced twice
        q = math.radians(deg)
        d, t = e1 * math.cos(q) + e2 * math.sin(q), -e1 * math.sin(q) + e2 * math.cos(q)
        pts = [(0.054, 0.000, 0.052), (0.120, -0.010, 0.044), (0.170, -0.006, 0.038), (0.200, 0.0, 0.036)]
        loft(n, [[WHEEL + d * a + AXIS * (b + u) + t * v for v, u in ((-w / 2, -0.006), (w / 2, -0.006), (w / 2, 0.006), (-w / 2, 0.006))] for a, b, w in pts], p_((40, 41, 43), [["spoke_groove"]], s="vinyl", density=1.5), caps=(False, False), smoothed=0.6)


def levers():
    """Nodes of their own, turned by the vehicle's animation controller. Returns their pivots."""
    asm("pedals")
    pads = p_((38, 38, 38), [["pedal_ribs"]], s="rubber", density=2.4)
    piv = {"steering_wheel": list(map(float, WHEEL))}
    n, x = "pedal_brake", 0.580
    top = v3((x, 1.610, 3.260))
    piv[n] = list(map(float, top))
    pipe(n, [top, (x, 1.480, 3.215), (x, 1.320, 3.108), (x, 1.305, 3.083)], 0.013, BLACKP, sides=6)
    box(n, (x, 1.300, 3.071), (0.110, 0.100, 0.018), BLACKP, faces={"-z": pads}, r=rot(0, 34, 0))
    n, x = "pedal_throttle", 0.405
    foot = v3((x, 1.165, 3.070))
    piv[n] = list(map(float, foot))
    r = rot(0, 36, 0)
    box(n, foot + r @ v3((0, 0.130, 0)), (0.080, 0.260, 0.016), BLACKP, faces={"-z": pads}, r=r)
    cyl(N, foot + (-0.050, 0, 0.006), foot + (0.050, 0, 0.006), 0.012, STEELP, n=8)
    asm("parking_brake")                                      # lever on the console by the driver's right hand
    n = "handbrake"
    foot = on_dash(0.160, 0.072, 0.010)
    piv[n] = list(map(float, foot))
    box(N, foot - _n * 0.004, (0.060, 0.060, 0.016), BLACKP, r=ON_FACE)
    pipe(n, [foot, foot + _n * 0.050 + _d * 0.012], 0.008, STEELP, sides=7)
    loft(n, [section(foot + _n * (0.050 + q) + _d * (0.012 + q * 0.25), (1, 0, 0), _d, w, w * 0.8, w * 0.3, 2) for q, w in ((0.0, 0.020), (0.008, 0.034), (0.030, 0.036), (0.038, 0.024))], p_((206, 172, 40), s="rubber", density=1.4), smoothed=0.4)
    return piv


# ------------------------------------------------------------------ seats, fittings

def seats():
    from ural_cab import backrest, cushion
    import ural_cab
    ural_cab.VINYL = VINYL
    for who, (x, z) in SEATS.items():
        asm(who + "_seat")
        z0, z1 = z - 0.168, z + 0.268
        cushion(x - 0.232, x + 0.232, z0, z1, CUSHION, 0.105, "seat_top")
        backrest(x - 0.222, x + 0.222, CUSHION - 0.010, 1.900, z0 + 0.006, 0.040, "seat_back_u")
        box(N, (x * 0.96, 1.176, z + 0.045), (0.240, 0.072, 0.340), p_((46, 50, 40), [["seat_side"]], s="metal", density=1.2), skip=("-y",))
        for s in (1, -1):                                     # shoulder straps over the back, lap belt ends on the cushion
            band(N, [(x + s * 0.075 - 0.020, 1.904, z0 - 0.040), (x + s * 0.078 - 0.020, 1.880, z0 - 0.005), (x + s * 0.090 - 0.020, 1.760, z0 + 0.024), (x + s * 0.105 - 0.020, 1.530, z0 + 0.038), (x + s * 0.130 - 0.020, 1.340, z0 + 0.038)],
                 [(x + s * 0.075 + 0.020, 1.904, z0 - 0.040), (x + s * 0.078 + 0.020, 1.880, z0 - 0.005), (x + s * 0.090 + 0.020, 1.760, z0 + 0.024), (x + s * 0.105 + 0.020, 1.530, z0 + 0.038), (x + s * 0.130 + 0.020, 1.340, z0 + 0.038)], p_((70, 76, 56), [["webbing"]], s="canvas", density=1.0), out=(0, 0, 1))
            box(N, (x + s * 0.205, CUSHION - 0.010, z0 + 0.110), (0.030, 0.014, 0.070), p_((46, 47, 48), [["buckle"]], s="metal", density=2.0), r=rot(0, 0, s * -20))


def radio(c, w, h, deep, colour=OLIVE, knobs=3):
    """Set in its mount: case, front with knobs, handles."""
    c = v3(c)
    box(N, c, (w, h, deep), p_(colour, s="metal", density=1.0), faces={"+z": p_(colour, [["radio_face"]], s="metal", density=2.4, unique=True)})
    for k in range(knobs):
        q = c + (w * ((k + 0.5) / knobs - 0.5) * 0.8, -h * 0.22, deep / 2)
        cyl(N, q, q + (0, 0, 0.018), 0.011, KNOBP, n=10)
    for s in (1, -1):
        q = c + (s * (w / 2 - 0.008), 0, deep / 2)
        pipe(N, [q + (0, h * 0.40, 0), q + (0, h * 0.36, 0.026), q + (0, -h * 0.36, 0.026), q + (0, -h * 0.40, 0)], 0.005, STEELP, sides=5)


def fittings():
    asm("radio_shelf")
    y = 2.128
    box(N, (0, y - 0.012, 1.955), (1.780, 0.020, 0.276), p_(GREEN, [["blank"]], s="metal", density=0.8))
    for x in (-0.800, -0.270, 0.270, 0.800):
        T.fan(N, [(x + 0.006, y - 0.022, 1.820), (x + 0.006, y - 0.022, 2.080), (x + 0.006, 2.030, 2.060), (x + 0.006, 2.105, 1.830)], SHEET, (1, 0, 0))
        T.fan(N, [(x - 0.006, y - 0.022, 1.820), (x - 0.006, y - 0.022, 2.080), (x - 0.006, 2.030, 2.060), (x - 0.006, 2.105, 1.830)], SHEET, (-1, 0, 0))
    asm("radios")
    for x, h in ((0.150, 0.0), (0.150, 0.152), (-0.180, 0.0)):
        radio((x, y + 0.074 + h, 1.950), 0.270, 0.140, 0.230)
    radio((-0.180, y + 0.205, 1.950), 0.270, 0.110, 0.230, GREY, 2)
    radio((-0.560, y + 0.104, 1.950), 0.380, 0.200, 0.230, TAN, 4)
    box(N, (0.560, y + 0.088, 1.950), (0.400, 0.180, 0.220), p_((66, 72, 54), s="metal", density=1.0), faces={"+z": p_((66, 72, 54), [["power_panel"]], s="metal", density=2.0, unique=True)})
    for x0, x1, dip in ((0.060, 0.480, 0.06), (-0.100, -0.420, 0.05), (0.240, -0.260, 0.09)):                        # leads looped between them
        pipe(N, [(x0, y + 0.050, 2.070), (x0 + 0.01, y + 0.030, 2.105), ((x0 + x1) / 2, y + 0.085 - dip, 2.120), (x1 - 0.01, y + 0.040, 2.105), (x1, y + 0.070, 2.070)], 0.0075, WIRE, sides=5)
    c = v3((0.300, y + 0.030, 2.110))                          # hand microphone on its coil
    box(N, c, (0.046, 0.030, 0.080), BLACKP, ch=0.0)
    for s in (1, -1):
        turned(N, c + (0, 0.0, s * 0.052), (0, -1, 0), [(0.0, -0.016), (0.026, -0.014), (0.028, 0.010), (0.022, 0.022), (0.0, 0.022)], BLACKP, 12)

    asm("overhead_panel")
    box(N, (0.0, 2.618, 3.020), (1.060, 0.086, 0.070), p_((50, 54, 44), s="metal", density=1.0), faces={"-z": p_((50, 54, 44), [["overhead_row"]], s="metal", density=2.2, unique=True)})
    for x in (-0.440, -0.370, -0.300, 0.300, 0.370, 0.440):
        q = v3((x, 2.610, 2.985))
        cyl(N, q, q + (0, 0, -0.008), 0.009, STEELP, n=8)
        pipe(N, [q + (0, 0, -0.006), q + (0, 0.010, -0.026)], 0.0035, STEELP, sides=5)
    asm("lights")
    for x in (0.500, -0.620):                                 # dome lamps
        c = v3((x, TOP, 2.130))
        turned(N, c, (0, -1, 0), [(0.066, 0.0), (0.064, 0.018), (0.050, 0.026)], BLACKP, 16)
        turned(N, c, (0, -1, 0), [(0.050, 0.024), (0.036, 0.036), (0.0, 0.040)], p_((226, 222, 200), s="flat2", density=1.2, **PLAIN), 16)
    asm("handles")
    for s in (1, -1):                                         # grab handle on the windscreen's corner post
        a, b = nose(s * 0.905, 2.200, WALL), nose(s * 0.860, 2.460, WALL)
        o = v3((-s * 0.10, -0.2, -1)) * 0.045
        pipe(N, [a, a + o, b + o, b], 0.011, BLACKP, sides=7)
    asm("loose")
    red = p_((168, 36, 30), [["extinguisher"]], s="paint", density=1.2)
    x, z = -0.745, 2.410
    cyl(N, (x, 1.225, z), (x, 1.540, z), 0.055, red, n=14)
    turned(N, (x, 1.540, z), (0, 1, 0), [(0.055, 0.0), (0.034, 0.020), (0.015, 0.026), (0.015, 0.050)], red, 14)
    box(N, (x, 1.606, z + 0.014), (0.018, 0.024, 0.090), BLACKP)
    box(N, (x, 1.400, z), (0.118, 0.020, 0.118), GREYP)
    box(N, (0.735, 1.310, 2.400), (0.130, 0.180, 0.200), p_((78, 88, 62), [["first_aid"]], s="metal", density=1.5))
    box(N, (-0.300, 1.680, 2.262), (0.260, 0.180, 0.090), p_((86, 92, 66), [["ammo_can"]], s="metal", density=1.4), r=rot(0, -23, 0))
    cyl(N, (0.285, 1.145, 2.960), (0.285, 1.375, 2.960), 0.034, p_((62, 96, 128), [["bottle_label"]], s="paint", density=1.4), n=12)
    cyl(N, (0.285, 1.375, 2.960), (0.285, 1.400, 2.960), 0.018, p_((40, 60, 120), s="paint", density=1.0), n=10)
    skin(N, lambda u, v: v3((0.800 - u, 2.0185 + 0.075 * v, 3.270 + v)), [(-0.105, -0.050), (0.105, -0.050), (0.105, 0.050), (-0.105, 0.050)], p_((214, 206, 180), [["map"]], s="flat2", density=1.8, unique=True, **PLAIN), (0, 1, 0))


def build():
    shell()
    linings()
    screens = dash()
    steering()
    pivots = levers()
    seats()
    fittings()
    return pivots, screens

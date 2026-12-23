"""Cab of the Ural-4320 as photographs of a 2007 truck and the maker's handbook show it: painted steel with black vinyl trim, the
instrument panel with its switches, steering wheel, pedals, levers, one driver's seat and a double seat beside it.
Built by model_ural.py. Faces are lined WALL inside the outer sheet and cut along the same points (ural_shape.py, ural_outer.py).
"""
import math

import numpy as np

import truck_kit as T
import ural_dash
import ural_shape as U
from truck_kit import K, asm, band, box, cyl, disc, drum, grown, lathe, loft, norm, paint, pipe, rot, rounded, section, skin, v3
from ural_outer import DOOR, DOOR_F, DOOR_R, OUT, PANE_FRONT, PANE_MAIN, PANE_REAR, PANE_SMALL, PANE_VENT, WALL, dense, turned  # noqa: F401
from ural_shape import FLOOR, GUTTER, cab_half, door_front, out_screen, rear, roof, screen, side

D = ural_dash.D
N = "interior"
GREEN, VINYL, BLACK, GREY, LINING, MAT, STEEL, RED = (92, 98, 62), (45, 46, 48), (33, 34, 35), (96, 98, 96), (150, 146, 128), (44, 44, 43), (150, 152, 152), (176, 40, 32)
PLAIN = dict(noedge=True)
DRIVER, MATE = 0.435, -0.435                # x of the riders: their arms stay inside the doors
CUSHION = 1.308


def p_(c, d=(), s="vinyl", density=1.0, **kw):
    return paint(c, s, list(d), density=density, dirt=0.0, **kw)


SHEET, BLACKP, GREYP, STEELP = p_(GREEN, s="flat2", density=0.7, **PLAIN), p_(BLACK, s="rubber", density=0.8), p_(GREY, s="metal", density=0.8), p_(STEEL, s="metal", density=1.0)
VINYLP, KNOBP, RUBBERP = p_(VINYL, s="vinyl"), p_((26, 26, 27), s="rubber", density=1.4), p_((32, 32, 32), s="rubber", density=0.6)

# ------------------------------------------------------------------ shell

_rim = dense(U.plan() + [(-x, z) for x, z in U.plan()[-2:0:-1]], 0.14)
_top = grown(_rim, -0.128)


def lining(x, z):
    return v3((x, U.ROOF_TOP - 0.052 - 0.024 * (abs(x) / 0.80) ** 2 - 0.022 * ((z - 1.48) / 0.45) ** 2, z))


def shell():
    asm("cab_lining")
    mid = v3((0, 1.9, 1.45))
    inward = lambda p: mid - p
    # back wall: vinyl below, painted above, the doorway's edge
    us = [0.28, U.U_FLAT, U.U_FLAT + 0.067, U.U_FLAT + 0.133, U.U_FLAT + U.U_TURN]
    end = U.U_FLAT + U.U_TURN + U.U_SIDE
    hole = [p for p in PANE_REAR if p[0] > 1e-6]
    outline = [(0.0, FLOOR), (end, FLOOR), (end, GUTTER), (0.0, GUTTER), (0.0, 2.455)] + sorted(hole, key=lambda p: -math.atan2(p[1] - 2.28, p[0] - 0.02)) + [(0.0, 2.112)]
    B = lambda u, y, d=0.0: rear(u, y, WALL + d)
    skin(N, B, outline, p_(GREEN, [["back_inside"]], s="flat2", density=0.95, **PLAIN), inward, holes=[PANE_SMALL], us=us, vs=[1.40, 1.70, 1.99, 2.10, 2.30], mirror=N)
    skin(N, lambda u, y: B(u, y, 0.014), [(0.0, 1.40), (U.U_FLAT - 0.02, 1.40), (U.U_FLAT - 0.02, 2.015), (0.0, 2.015)], p_(VINYL, [["pleat_h", 0.105]], s="flat2", density=1.0, **PLAIN), inward, us=[0.28], vs=[1.70, 1.99], mirror=N)
    band(N, [B(u, 2.015, 0.014) for u in (0.0, 0.28, U.U_FLAT - 0.02)], [B(u, 2.015) for u in (0.0, 0.28, U.U_FLAT - 0.02)], VINYLP, mirror=N, out=(0, 1, 0))
    for loop, closed in ((PANE_SMALL, True), ([(0.0, 2.112)] + sorted(hole, key=lambda p: math.atan2(p[1] - 2.28, p[0] - 0.02)) + [(0.0, 2.455)], False)):
        m = v3(rear(sum(p[0] for p in loop) / len(loop), 2.28))
        band(N, [rear(u, y, 0.010) for u, y in loop], [B(u, y) for u, y in loop], RUBBERP, mirror=N, closed=closed, out=lambda p: m - p)
        low = grown(loop, -0.014) if closed else [(0.0, 2.126)] + [p for p in grown(loop, -0.014)][1:-1] + [(0.0, 2.441)]
        band(N, [rear(u, y, 0.014) for u, y in loop], [rear(u, y, 0.014) for u, y in low], RUBBERP, mirror=N, closed=closed, out=(0, 0, 1))
    # windscreen: inner frame, reveals, middle post
    F = lambda u, v, d=0.0: screen(u, v, 0.034 + d)
    frame = [(-1.0, -0.02)] + [(u, -0.02) for u in np.linspace(-0.8, 0.8, 9)] + [(1.0, -0.02), (1.0, 0.5), (1.0, 1.02)] + [(u, 1.02) for u in np.linspace(0.8, -0.8, 9)] + [(-1.0, 1.02), (-1.0, 0.5)]
    both = [PANE_FRONT, [(-u, v) for u, v in PANE_FRONT[::-1]]]
    skin(N, F, frame, SHEET, lambda p: (0, -0.2, -1), holes=both, us=[-0.9, -0.8, -0.5, 0, 0.5, 0.8, 0.9], vs=[0.5])
    for loop in both:
        m = v3(screen(sum(p[0] for p in loop) / len(loop), 0.5))
        band(N, [screen(*p, 0.010) for p in loop], [F(*p) for p in loop], RUBBERP, closed=True, out=lambda p: m - p)
        flat = [(u * 0.85, v * 0.478) for u, v in loop]
        ring = lambda d: [(a / 0.85, b / 0.478) for a, b in grown(flat, d)]
        band(N, [screen(*p, 0.014) for p in loop], [screen(*p, 0.014) for p in ring(-0.014)], RUBBERP, closed=True, out=(0, -0.2, -1))
        band(N, [F(*p, 0.004) for p in loop], [F(*p, 0.004) for p in ring(0.016)], RUBBERP, closed=True, out=(0, -0.2, -1))
    # pillars between glass and doorway, kick panels before the doors
    vs = np.linspace(-0.02, 1.02, 7)
    G = [F(1.0, v) for v in vs]
    J = [side(door_front(g[1]) + 0.004, g[1], WALL + 0.020) for g in G]
    loft(N, [[g, g * 0.45 + j * 0.55 + v3((-0.012, 0, -0.004)), j] for g, j in zip(G, J)], SHEET, closed=False, mirror=N, smoothed=0.3, out=(-1, 0, -0.5))
    kick = [(DOOR_F + 0.004, FLOOR), (2.036, FLOOR), (2.036, 1.690), (1.960, 1.780), (1.928, 2.060), (DOOR_F - 0.004, 2.075), (DOOR_F + 0.004, 2.02)]
    skin(N, lambda z, y: side(z, y, WALL + 0.020), kick, p_(GREEN, [["kick"]], s="flat2", density=0.7, **PLAIN), (-1, 0, 0), vs=[1.40, 1.70, 1.97, 2.02], mirror=N)
    # rubber the doors close on, as the riders see it, and the strip over it
    loop = dense([(DOOR_F + 0.004, 1.128), (DOOR_F + 0.004, 2.020), (door_front(2.556) + 0.004, 2.556), (DOOR_R - 0.002, 2.556), (DOOR_R - 0.002, 1.128)], 0.16)
    band(N, [side(z, y, WALL + 0.022) for z, y in grown(loop, 0.012)], [side(z, y, WALL + 0.022) for z, y in grown(loop, -0.030)], RUBBERP, mirror=N, closed=True, out=(-1, 0, 0))
    band(N, [side(z, y, WALL + 0.022) for z, y in grown(loop, 0.012)], [side(z, y, WALL) for z, y in grown(loop, 0.016)], RUBBERP, mirror=N, closed=True, out=lambda p: (0, p[1] - 1.84, p[2] - 1.49))
    # inner side over the doorway up to the roof's lining
    asm("headlining")
    loop = [(x, z) for x, z in grown(_rim, -0.062)]
    lo, hi = [v3((x, GUTTER - 0.006, z)) for x, z in loop], [lining(x, z) for x, z in _top]
    cloth = p_(LINING, [["headlining"]], s="flat2", density=0.8, **PLAIN)
    loft(N, [lo, [v3((a[0] * 0.55 + b[0] * 0.45, b[1] - 0.030, a[2] * 0.55 + b[2] * 0.45)) for a, b in zip(lo, hi)], hi], cloth, caps=(False, False), smoothed=0.3, out=inward)
    skin(N, lining, _top, cloth, (0, -1, 0), us=[-0.6, -0.3, 0, 0.3, 0.6], vs=[1.2, 1.45, 1.7])
    band(N, [v3((x, GUTTER - 0.006, z)) for x, z in loop], [v3((x, GUTTER - 0.006, z)) for x, z in grown(loop, -0.022)], SHEET, closed=True, out=(0, -1, 0))
    asm("cab_floor")
    x = lambda z: float(side(z, FLOOR, WALL)[0]) - 0.002
    zz = (2.000, 1.80, 1.50, 1.20, 1.08)
    mat = p_(MAT, [["ribmat_fine"]], s="rubber", density=1.0, **PLAIN)
    skin(N, lambda a, z: v3((a, FLOOR + 0.004, z)), [(float(q[0]), float(q[2])) for q in (rear(u, FLOOR, WALL - 0.004) for u in (0.0, 0.40, U.U_FLAT, U.U_FLAT + 0.067, U.U_FLAT + 0.133, U.U_FLAT + U.U_TURN))] + [(x(z) + 0.004, z) for z in (1.08, 1.20, 1.50, 1.80)] + [(0, 1.800)], mat, (0, 1, 0), mirror=N, both=True)
    toe = [(1.800, FLOOR + 0.004), (1.900, FLOOR + 0.080), (2.030, FLOOR + 0.300)]
    loft(N, [[v3((a * x(z), y, z)) for a in (0.0, 0.5, 1.0)] for z, y in toe], mat, closed=False, mirror=N, smoothed=0.2, out=(0, 1, -1))
    loft(N, [[v3((a * x(z), y - 0.004, z)) for a in (0.0, 0.5, 1.0)] for z, y in toe], mat, closed=False, mirror=N, smoothed=0.2, out=(0, -1, 1))
    crown = [U.hood(q, 2.034, 0.020) for q in np.linspace(0, U.S_TOP, 9)]
    wall = [(0.0, FLOOR + 0.300), (x(2.0), FLOOR + 0.300), (0.900, 1.600)] + [(min(0.900, float(p[0])), float(p[1])) for p in crown[::-1]]
    skin(N, lambda a, y: v3((a, y, 2.034)), wall, p_((40, 42, 34), s="metal", density=0.35), (0, 0, -1), mirror=N, both=True)
    box(N, (0.905, FLOOR + 0.008, 1.490), (0.060, 0.016, 0.800), STEELP, skip=("-y",))
    box(N, (-0.905, FLOOR + 0.008, 1.490), (0.060, 0.016, 0.800), STEELP, skip=("-y",))


def linings():
    """Inner faces of the doors, on nodes that swing with them."""
    for s, name in ((1, "door_l_in"), (-1, "door_r_in")):
        asm(name)
        F = lambda z, y, d=0.0: side(z, y, WALL + d) * (s, 1, 1)
        o = v3((-s, 0, 0))
        skin(name, F, DOOR, SHEET, o, holes=[PANE_MAIN, PANE_VENT], vs=[1.40, 1.70, 1.97, 2.02, 2.28])
        for loop in (PANE_MAIN, PANE_VENT):
            m = v3(F(sum(p[0] for p in loop) / len(loop), 2.27))
            band(name, [F(*p, 0.013 - WALL) for p in loop], [F(*p) for p in loop], RUBBERP, closed=True, out=lambda p: m - p)
            band(name, [F(*p, 0.016 - WALL) for p in loop], [F(*p, 0.016 - WALL) for p in grown(loop, -0.013)], RUBBERP, closed=True, out=o)
            band(name, [F(*p, 0.003) for p in grown(loop, 0.014)], [F(*p, 0.003) for p in loop], RUBBERP, closed=True, out=o)
        # quilted vinyl in two fields, crank in its round recess, pull strap, catch
        for a, b in ((1.470, 1.955), (1.200, 1.455)):
            q = dense(rounded([(1.850, a), (1.850, b), (1.115, b), (1.115, a)], 0.030, 2), 0.2)
            skin(name, lambda z, y: F(z, y, 0.016), q, p_(VINYL, [["pleat_h", 0.085]], s="flat2", density=1.15, **PLAIN), o, us=[1.35, 1.60], vs=[1.28, 1.37, 1.55, 1.63, 1.72, 1.80, 1.88])
            band(name, [F(*p, 0.016) for p in q], [F(*p, 0.0) for p in grown(q, 0.006)], VINYLP, closed=True, out=lambda p: v3((0, p[1] - (a + b) / 2, p[2] - 1.48)))
        c = F(1.640, 1.800, 0.017)
        ring = [(1.640 + 0.082 * math.cos(a), 1.800 + 0.082 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 19)[:-1]]
        skin(name, lambda z, y: F(z, y, 0.022), ring, p_((38, 39, 41), [["recess"]], s="vinyl", density=1.6), o)
        band(name, [F(*p, 0.022) for p in ring], [F(*p, 0.010) for p in ring], VINYLP, closed=True, out=lambda p: p - c)
        cyl(name, c + o * 0.006, c + o * 0.034, 0.014, STEELP, n=8)
        pipe(name, [c + o * 0.030, c + o * 0.034 + (0, -0.045, 0.050)], 0.007, STEELP, sides=6)
        cyl(name, c + o * 0.034 + (0, -0.045, 0.050), c + o * 0.066 + (0, -0.045, 0.050), 0.011, KNOBP, n=8)
        c = F(1.500, 1.690, 0.016)
        box(name, c + o * 0.006, (0.012, 0.034, 0.090), STEELP)
        pipe(name, [c + o * 0.012 + (0, 0, 0.02), c + o * 0.026 + (0, 0, -0.01), c + o * 0.028 + (0, 0.004, -0.085)], 0.008, STEELP, sides=6)
        pipe(name, [F(1.330, 1.615, 0.016), F(1.320, 1.612, 0.052), F(1.160, 1.612, 0.052), F(1.150, 1.615, 0.016)], 0.013, BLACKP, sides=7)


# ------------------------------------------------------------------ dash

DASH_T = (1.985, 1.793)                     # (y, z) of its top edge; the face leans back towards the glass
DASH_B = (1.622, 1.729)
_d = norm((0, DASH_T[0] - DASH_B[0], DASH_T[1] - DASH_B[1]))
_n = norm(np.cross((1, 0, 0), _d))
_n = _n if _n[2] < 0 else -_n
DASH_H = math.dist(DASH_T, DASH_B)
DASH_X = 0.872


def on_dash(x, v, lift=0.0):
    """Point of the dash face: v metres above its lower edge."""
    return v3((x, DASH_B[0], DASH_B[1])) + _d * v + _n * lift


PANEL_V, LIFT = 0.196, 0.020                # middle of the instrument panel, its height over the dash


def on_panel(dx, v, lift=0.0):
    return on_dash(D.CX + dx, PANEL_V + v, LIFT + lift)


def plate(x0, x1, v0, v1, lift, r, spec, rim_spec=None):
    """Raised plate on the dash face; drawn u to the right as the driver sees it."""
    c = (x0 + x1) / 2
    F = lambda u, v: on_dash(c - u, v, lift)
    q = rounded([((x0 - x1) / 2, v0), ((x1 - x0) / 2, v0), ((x1 - x0) / 2, v1), ((x0 - x1) / 2, v1)], r, 3)
    skin(N, F, q, spec, _n)
    m = F(0, (v0 + v1) / 2)
    band(N, [F(*p) for p in q], [on_dash(c - a, b, 0.0) for a, b in grown(q, 0.008)], rim_spec or BLACKP, closed=True, out=lambda p: p - m)


def dash():
    asm("dash")
    xs = np.linspace(-DASH_X, DASH_X, 13)
    base = [screen(min(1, max(-1, x / 0.868)), -0.005, 0.036) for x in xs]
    edge = [v3((x, DASH_T[0], DASH_T[1])) for x in xs]
    edge2 = [p + _n * 0.004 - _d * 0.016 for p in edge]
    top = p_(GREEN, [["dash_top"]], s="flat2", density=1.0, **PLAIN)
    loft(N, [base, [a * 0.5 + b * 0.5 + v3((0, 0.006, 0)) for a, b in zip(base, edge)], [p + (0, 0.004, 0.012) for p in edge], edge2], top, closed=False, smoothed=0.3, out=(0, 1, -0.3))
    skin(N, lambda u, v: on_dash(-u, v), [(-DASH_X, 0.0), (DASH_X, 0.0), (DASH_X, DASH_H - 0.014), (-DASH_X, DASH_H - 0.014)], p_(GREEN, [["dash_face"]], s="flat2", density=1.1, **PLAIN), _n)
    band(N, [on_dash(x, 0.0) for x in (-DASH_X, 0, DASH_X)], [(x, 1.660, 2.030) for x in (-DASH_X, 0, DASH_X)], BLACKP, out=(0, -1, 0))
    # round vents on the top, each with its grid
    for x in (0.640, 0.130, -0.320, -0.700):
        c = v3((x, 2.020, 1.872 + 0.02 * (abs(x) < 0.5)))
        drum(N, c - (0, 0.012, 0), c + (0, 0.018, 0), 0.056, BLACKP, p_(BLACK, [["vent_round", 0.055]], s="rubber", density=2.2), steps=18)
    skin(N, lambda u, v: v3((0.365 - u, 2.006 + 0.010 * v, 1.840 + v)), [(-0.150, -0.030), (0.150, -0.030), (0.150, 0.028), (-0.150, 0.028)], p_((200, 200, 190), [["tyre_table"]], s="flat2", density=2.6, unique=True, **PLAIN), (0, 1, -0.2))

    asm("instrument_panel")
    w, h = D.PW / 2, D.PH / 2
    plate(D.CX - w - 0.008, D.CX + w + 0.004, PANEL_V - h - 0.008, PANEL_V + h + 0.008, LIFT, 0.026, p_((30, 31, 32), [["ural_panel"]], s="flat2", density=2.1, unique=True, **PLAIN))
    for kind, (dx, v, r) in D.GAUGES.items():                 # chromed-black rims, standing over the live face
        c = on_panel(dx, v)
        turned(N, c, _n, [(r * 1.10, 0.0005), (r * 1.09, 0.010), (r * 1.02, 0.013), (r * 0.965, 0.002)], p_((52, 54, 56), s="metal", density=1.2), 22)
    for kind, (dx, v, r) in D.GAUGES.items():                 # faces at rest, under the live panel
        disc(N, on_panel(dx, v, 0.0020), _n, r * 1.02, p_((20, 20, 20), [["gauge", r, kind]], s="flat2", density=2.1, unique=True, **PLAIN), 20)
    dx, v, r = ural_dash.SPEAKER
    turned(N, on_panel(dx, v), _n, [(r * 1.12, 0.0), (r * 1.10, 0.009), (r * 0.95, 0.010), (r * 0.90, 0.004)], BLACKP, 18)
    for dx, v in ural_dash.SWITCHES:
        box(N, on_panel(dx, v, 0.006), (0.040, 0.052, 0.014), p_((38, 39, 40), s="rubber", density=1.6), faces={"-z": p_((34, 35, 36), [["rocker_u"]], s="rubber", density=3.0)}, r=np.column_stack([v3((-1, 0, 0)) * -1, _d, -_n]))
    for sx in (-1, 1):
        for sv in (-1, 1):
            cyl(N, on_panel(sx * (w - 0.012), sv * (h - 0.012), -0.001), on_panel(sx * (w - 0.012), sv * (h - 0.012), 0.003), 0.006, STEELP, n=6)

    asm("under_panel")
    # knobs along the lower edge, left to right: dimmer, washer, starter key, wiper | battery switch, hand throttle, lamps, hazard
    row = [(0.785, 0.011, KNOBP), (0.720, 0.010, p_((190, 70, 66), s="rubber", density=1.4)), (0.655, 0.012, STEELP), (0.585, 0.010, KNOBP), (0.265, 0.013, KNOBP), (0.200, 0.011, KNOBP), (0.135, 0.014, KNOBP), (0.070, 0.019, p_(RED, [["hazard_knob"]], s="rubber", density=3.0))]
    for x, r, c in row:
        a = on_dash(x, 0.022)
        cyl(N, a, a + _n * 0.010, r * 0.72, STEELP, n=8)
        cyl(N, a + _n * 0.010, a + _n * 0.034, r, c, n=12)
    key = on_dash(0.655, 0.022) + _n * 0.034
    box(N, key + (0, -0.004, -0.012), (0.006, 0.026, 0.026), STEELP)
    pipe(N, [key + (0, -0.018, -0.018), key + (0.004, -0.060, -0.016), key + (-0.004, -0.110, -0.010)], 0.0022, STEELP, sides=4)

    asm("heater_levers")
    for x in (-0.006, -0.058):                                 # blanks above, two levers in their slots below
        plate(x - 0.022, x + 0.022, 0.215, 0.285, 0.006, 0.008, p_((36, 37, 38), [["blank"]], s="vinyl", density=1.6))
        plate(x - 0.015, x + 0.015, 0.040, 0.185, 0.005, 0.006, p_((36, 37, 38), [["lever_slot"]], s="vinyl", density=2.0))
        a = on_dash(x, 0.090 + (0.035 if x > -0.03 else 0.0), 0.005)
        pipe(N, [a, a + _n * 0.040], 0.006, STEELP, sides=5)
        box(N, a + _n * 0.048, (0.016, 0.018, 0.036), KNOBP)

    asm("glovebox")
    lid = lambda mark: p_(VINYL, [[mark]], s="vinyl", density=1.3)
    plate(-0.258, -0.098, 0.030, 0.330, 0.016, 0.022, lid("fuse_lid"))
    plate(-0.836, -0.292, 0.030, 0.318, 0.018, 0.026, lid("glove_lid"))
    for x in (-0.178, -0.562):                                # latches
        box(N, on_dash(x, 0.285, 0.024), (0.052, 0.034, 0.016), BLACKP, r=np.column_stack([v3((1, 0, 0)), _d, -_n]))
    for x in (-0.300, -0.828):                                # grab rail on its brackets
        box(N, on_dash(x, 0.338, 0.030), (0.030, 0.052, 0.062), BLACKP, r=np.column_stack([v3((1, 0, 0)), _d, -_n]))
    pipe(N, [on_dash(-0.300, 0.345, 0.056), on_dash(-0.828, 0.345, 0.056)], 0.014, BLACKP, sides=8)
    asm("heater")
    box(N, (-0.420, 1.500, 1.915), (0.560, 0.250, 0.200), p_((52, 54, 46), [["heater_box"]], s="metal", density=0.9), ch=0.03)
    for x in (-0.20, -0.64):
        pipe(N, [(x, 1.440, 1.960), (x, 1.300, 1.960), (x + 0.03, 1.230, 1.985)], 0.024, RUBBERP, sides=7)
    cyl(N, (0.868, 1.300, 1.830), (0.862, 1.440, 1.850), 0.030, GREYP, n=10)               # filter's gauge by the driver's left foot
    w, h = D.PW / 2, D.PH / 2
    quad = {"at": [list(map(float, on_panel(a * w, b * h, 0.0036))) for a, b in ((1, 1), (-1, 1), (-1, -1), (1, -1))], "n": list(map(float, _n)), "uv": [0, 0, 1, 1]}
    return {"dash": [quad]}


# ------------------------------------------------------------------ controls

WHEEL = v3((DRIVER, 1.850, 1.590))
AXIS = norm((0, 0.780, -0.626))             # up the column, towards the driver
WHEEL_RR = 0.216


def steering():
    asm("steering_column")
    foot = WHEEL - AXIS * 0.560
    cyl(N, foot, WHEEL - AXIS * 0.150, 0.026, BLACKP, n=12)
    e1 = v3((1, 0, 0))
    e2 = np.cross(AXIS, e1)
    sec = lambda t, w, h, o=0.0: section(WHEEL - AXIS * t + e2 * o, e1, e2, w, h, 0.022, 2)
    loft(N, [sec(0.260, 0.090, 0.080), sec(0.225, 0.150, 0.115, 0.006), sec(0.090, 0.165, 0.125, 0.006), sec(0.050, 0.110, 0.095)], p_((40, 41, 43), s="vinyl"), smoothed=0.45)
    c = WHEEL - AXIS * 0.150 - e1 * 0.083
    drum(N, c, c - e1 * 0.004, 0.040, BLACKP, p_((38, 39, 41), [["recess"]], s="vinyl", density=1.8), steps=14)
    stalk = p_(RED, s="rubber", density=1.4)                   # indicator switch, red as on the photographs
    a = WHEEL - AXIS * 0.110 + e1 * 0.080
    pipe(N, [a, a + e1 * 0.060 + AXIS * 0.006], 0.007, STEELP, sides=6)
    loft(N, [section(a + e1 * q + AXIS * 0.008, e2, AXIS, w, w * 0.8, w * 0.3, 2) for q, w in ((0.055, 0.016), (0.065, 0.026), (0.150, 0.028), (0.158, 0.018))], stalk, smoothed=0.4)
    asm("steering_wheel")
    n = "steering_wheel"
    grip = p_((34, 35, 36), s="rubber", density=1.1)
    ring = lambda q: WHEEL + (e1 * math.cos(q) + e2 * math.sin(q)) * WHEEL_RR
    m, k = 30, 8
    R = []
    for i in range(m):
        q = 2 * math.pi * i / m
        out = norm(ring(q) - WHEEL)
        R.append([ring(q) + (out * math.cos(b) + AXIS * math.sin(b)) * 0.0145 for b in (2 * math.pi * j / k for j in range(k))])
    loft(n, R + R[:1], grip, caps=(False, False), smoothed=0.2, out=None)
    hub = lambda t, s: [WHEEL + AXIS * t + e1 * a * s + e2 * b * s for a, b in rounded([(-0.072, -0.050), (0.072, -0.050), (0.082, 0.030), (0.040, 0.068), (-0.040, 0.068), (-0.082, 0.030)], 0.018, 2)]
    loft(n, [hub(-0.040, 0.80), hub(-0.020, 1.0), hub(0.014, 1.0), hub(0.030, 0.84)], p_((42, 43, 45), s="vinyl", density=1.2), caps=(True, p_((46, 47, 49), [["horn_pad"]], s="vinyl", density=1.8)), smoothed=0.5)
    for s in (1, -1):                                         # two flat spokes, dished towards the hub
        pts = [(0.060, -0.006, 0.066), (0.130, -0.012, 0.054), (0.190, -0.006, 0.044), (0.212, 0.0, 0.040)]
        loft(n, [[WHEEL + e1 * s * q + AXIS * (t + o) + e2 * v for v, o in ((-w / 2, -0.007), (w / 2, -0.007), (w / 2, 0.007), (-w / 2, 0.007))] for q, t, w in pts], p_((40, 41, 43), [["spoke_groove"]], s="vinyl", density=1.5), caps=(False, False), smoothed=0.6)


def levers():
    """Nodes of their own, turned by the vehicle's animation controller. Returns their pivots."""
    asm("pedals")
    pads = p_((38, 38, 38), [["pedal_ribs"]], s="rubber", density=2.4)
    piv = {}
    for n, x in (("pedal_brake", 0.455), ("pedal_clutch", 0.610)):
        top = v3((x, 1.600, 1.930))
        piv[n] = list(map(float, top))
        pipe(n, [top, (x, 1.470, 1.900), (x, 1.300, 1.800), (x, 1.285, 1.775)], 0.012, BLACKP, sides=6)
        box(n, (x, 1.290, 1.764), (0.086, 0.092, 0.018), BLACKP, faces={"-z": pads}, r=rot(0, 34, 0))
    n, x = "pedal_throttle", 0.285
    foot = v3((x, 1.160, 1.735))
    piv[n] = list(map(float, foot))
    r = rot(0, 38, 0)
    box(n, foot + r @ v3((0, 0.135, 0)), (0.066, 0.270, 0.016), BLACKP, faces={"-z": pads}, r=r)
    cyl(n, foot + (-0.040, 0, 0.004), foot + (0.040, 0, 0.004), 0.011, STEELP, n=8)
    asm("gear_lever")
    n = "gear_lever"
    foot = v3((0.030, 1.175, 1.600))
    piv[n] = list(map(float, foot))
    for q in (0.0, 0.028, 0.052):
        turned(N, foot + (0, -0.050 + q, 0), (0, 1, 0), [(0.088 - q * 1.0, 0.0), (0.080 - q * 1.0, 0.018), (0.062 - q * 0.9, 0.028)], RUBBERP, 16)
    pipe(n, [foot - (0, 0.03, 0), foot + (0.010, 0.090, -0.040), foot + (0.060, 0.300, -0.170), foot + (0.085, 0.440, -0.250)], 0.011, BLACKP, sides=7)
    k = foot + (0.088, 0.462, -0.263)
    turned(n, k - (0, 0.034, 0), (0, 1, 0), [(0.012, 0.0), (0.026, 0.018), (0.031, 0.036), (0.026, 0.056), (0.0, 0.066)], KNOBP, 14)
    asm("transfer_levers")
    for x, h in ((-0.100, 0.330), (-0.165, 0.300)):
        turned(N, (x, FLOOR + 0.004, 1.640), (0, 1, 0), [(0.034, 0.0), (0.028, 0.022), (0.012, 0.030)], RUBBERP, 12)
        pipe(N, [(x, FLOOR, 1.640), (x, FLOOR + 0.15, 1.605), (x - 0.008, FLOOR + h, 1.530)], 0.0095, BLACKP, sides=6)
        turned(N, (x - 0.008, FLOOR + h - 0.010, 1.530), (0, 1, 0), [(0.010, 0.0), (0.021, 0.012), (0.025, 0.026), (0.018, 0.040), (0.0, 0.046)], KNOBP, 12)
    asm("handbrake")
    n = "handbrake"
    foot = v3((0.800, 1.190, 1.230))
    piv[n] = list(map(float, foot))
    box(N, foot + (0.018, -0.030, 0.0), (0.016, 0.090, 0.110), GREYP)
    pipe(n, [foot, foot + (0, 0.045, 0.200), foot + (0, 0.070, 0.300)], 0.010, BLACKP, sides=6)
    pipe(n, [foot + (0, 0.070, 0.300), foot + (0, 0.098, 0.415)], 0.016, p_((36, 36, 37), s="rubber", density=1.2), sides=8)
    cyl(n, foot + (0, 0.098, 0.415), foot + (0, 0.102, 0.430), 0.008, STEELP, n=6)
    piv["steering_wheel"] = list(map(float, WHEEL))
    return piv


# ------------------------------------------------------------------ seats and fittings

def cushion(x0, x1, z0, z1, top, thick, mark):
    """Padded cushion with a rolled front."""
    c = (x0 + x1) / 2
    w = x1 - x0
    rows = [(z0, top - 0.030, 0.0), (z0 + 0.03, top - 0.006, 0.0), (z0 + 0.16, top - 0.014, 0.006), (z1 - 0.14, top + 0.004, 0.006), (z1 - 0.05, top - 0.004, 0.0), (z1 - 0.010, top - 0.034, 0.0), (z1, top - 0.070, 0.0), (z1 - 0.006, top - thick, 0.0)]
    F = []
    for z, y, dip in rows:
        F.append([v3((c + a * w / 2, y - e - dip * (1 - abs(a)), z)) for a, e in ((-1.0, thick * 0.55 if y > top - thick else 0.0), (-1.0, 0.022), (-0.94, 0.003), (-0.5, 0.0), (0.0, 0.0), (0.5, 0.0), (0.94, 0.003), (1.0, 0.022), (1.0, thick * 0.55 if y > top - thick else 0.0))])
    loft(N, F, p_(VINYL, [[mark]], s="vinyl", density=1.15), closed=False, smoothed=0.25, out=lambda p: ((p[0] - c) * 3, 1, (p[2] - (z0 + z1) / 2) * 0.8))
    box(N, (c, top - thick * 0.5 - 0.016, (z0 + z1) / 2 - 0.006), (w - 0.012, thick * 0.6, z1 - z0 - 0.030), BLACKP)


def backrest(x0, x1, y0, y1, z, lean, mark):
    c, w = (x0 + x1) / 2, x1 - x0
    rows = [(y0, 0.0), (y0 + 0.03, 0.030), (y0 + 0.22, 0.044), (y1 - 0.14, 0.036), (y1 - 0.03, 0.024), (y1, 0.0), (y1 - 0.010, -0.040)]
    at = lambda y: z - lean * (y - y0) / (y1 - y0)
    R = [[v3((c + a * w / 2 * (1 - 0.10 * max(0.0, (y - y1 + 0.12) / 0.12)), y, at(y) + b * k - (0.034 if k == 0 else 0))) for a, k in ((-1.0, 0.0), (-1.0, 0.4), (-0.93, 0.95), (0.0, 1.0), (0.93, 0.95), (1.0, 0.4), (1.0, 0.0))] for y, b in rows]
    loft(N, R, p_(VINYL, [[mark]], s="vinyl", density=1.1), closed=False, smoothed=0.25, out=lambda p: ((p[0] - c) * 2, (p[1] - (y0 + y1) / 2) * 0.8, 0.6))
    skin(N, lambda x, y: v3((x, y, at(y) - 0.036)), [(x0, y0), (x1, y0), (x1, y1 - 0.01), (x0, y1 - 0.01)], BLACKP, (0, 0, -1))


def seats():
    asm("driver_seat")
    z0, z1 = 1.112, 1.555
    cushion(0.192, 0.680, z0, z1, CUSHION, 0.110, "seat_top")
    backrest(0.200, 0.670, CUSHION - 0.010, 1.875, 1.118, 0.048, "seat_back_u")
    for x in (0.218, 0.654):                                  # pressed sides with the height slots, on gilt rails
        box(N, (x, 1.170, 1.320), (0.014, 0.070, 0.400), p_((36, 37, 38), [["seat_side"]], s="metal", density=1.4))
        box(N, (x, 1.207, 1.325), (0.024, 0.012, 0.440), p_((170, 150, 96), s="metal", density=1.0))
        box(N, (x, 1.133, 1.320), (0.040, 0.022, 0.460), BLACKP)
    c = v3((0.664, 1.172, 1.450))
    cyl(N, c, c + (0.030, 0, 0), 0.022, KNOBP, n=8)
    asm("mate_seats")
    cushion(-0.845, -0.372, z0, z1 - 0.01, CUSHION, 0.110, "seat_top")
    cushion(-0.362, 0.105, z0, z1 - 0.01, CUSHION, 0.110, "seat_top")
    backrest(-0.835, -0.377, CUSHION - 0.010, 1.875, 1.118, 0.048, "seat_back_u")
    backrest(-0.357, 0.100, CUSHION - 0.010, 1.875, 1.118, 0.048, "seat_back_u")
    box(N, (-0.370, 1.164, 1.320), (0.930, 0.082, 0.400), p_((40, 42, 36), [["seat_box"]], s="metal", density=0.8), skip=("-y",))
    asm("belts")
    for x, s in ((0.148, 1), (-0.160, -1)):                   # buckles on their stalks
        pipe(N, [(x, 1.150, 1.100), (x, 1.285, 1.180), (x + s * 0.006, 1.385, 1.250)], 0.007, BLACKP, sides=5)
        box(N, (x + s * 0.006, 1.407, 1.264), (0.016, 0.058, 0.034), p_((46, 47, 48), [["buckle"]], s="metal", density=2.0), r=rot(0, 30, 0))
    for x in (0.840, -0.866):                                 # reels and webbing on the back wall
        box(N, (x * 0.965, 1.230, 1.010), (0.060, 0.090, 0.050), BLACKP)
        band(N, [(x * 0.965 - 0.022, 1.270, 1.018), (x * 0.955 - 0.022, 2.130, 1.032)], [(x * 0.965 + 0.022, 1.270, 1.018), (x * 0.955 + 0.022, 2.130, 1.032)], p_((36, 37, 38), [["webbing"]], s="canvas", density=1.0), out=(0, 0, 1))


def fittings():
    asm("cab_fittings_inside")
    for x in (0.440, -0.440):                                 # sun visors, swung up
        a, b = (x - 0.190, x + 0.190)
        c = lining(x, 1.775)
        box(N, c - (0, 0.014, 0), (b - a, 0.016, 0.130), p_((62, 63, 64), [["visor"]], s="vinyl", density=1.1), r=rot(0, 5, 0))
        for q in (a + 0.03, b - 0.03):
            pipe(N, [(q, c[1] - 0.022, 1.825), (q, c[1] - 0.004, 1.850)], 0.007, STEELP, sides=5)
    c = lining(0.0, 1.300)
    box(N, c - (0, 0.012, 0), (0.190, 0.026, 0.090), GREYP, faces={"-y": p_((226, 222, 196), [["dome_light"]], s="glass", density=2.0)}, skip=("+y",))
    asm("loose")
    # on the dash: a folded map; behind the seats: first-aid box, a blanket roll; by the mate's door the extinguisher
    skin(N, lambda u, v: v3((-0.520 - u * 0.98 + v * 0.12, 2.004 + 0.10 * (v + 0.06), 1.866 + v + u * 0.10)), [(-0.130, -0.060), (0.130, -0.060), (0.130, 0.060), (-0.130, 0.060)], p_((214, 206, 180), [["map"]], s="flat2", density=1.8, unique=True, **PLAIN), (0, 1, 0), both=True)
    red = p_((168, 36, 30), [["extinguisher"]], s="paint", density=1.2)
    cyl(N, (-0.790, 1.135, 1.720), (-0.790, 1.410, 1.720), 0.046, red, n=14)
    turned(N, (-0.790, 1.410, 1.720), (0, 1, 0), [(0.046, 0.0), (0.030, 0.018), (0.014, 0.024), (0.014, 0.046)], red, 14)
    box(N, (-0.790, 1.470, 1.735), (0.018, 0.022, 0.085), BLACKP)
    box(N, (-0.790, 1.290, 1.720), (0.100, 0.018, 0.100), GREYP)
    box(N, (-0.100, 2.028, 0.998), (0.250, 0.104, 0.064), p_((78, 84, 60), [["first_aid"]], s="metal", density=1.6), skip=("-z",))


def build():
    shell()
    linings()
    screens = dash()
    steering()
    pivots = levers()
    seats()
    fittings()
    return pivots, screens

"""Hold of the CH-47F: quilted lining between the frames, bare structure with its plumbing in the tail, floor with rollers and
tie-down rings, red webbing seats along both walls, racks behind the cockpit. Built by model_ch47.py.

The seat pans are nodes of their own (seats_l, seats_r, with their legs on seats_*_legs): they fold up against the backs when a
vehicle stands in the hold, which is a tenth wider than life and takes a Humvee with a hand's breadth to spare.
"""
import math

import numpy as np

import ch47_shape as S
import truck_kit as T
from ch47_outer import (DOOR_Y, DOOR_Z, GLASSP, WALL, WINDOW_R, WINDOW_Y, WINDOW_Z, circle, gun_opening, hull, part, rim_line)  # noqa: F401
from ch47_shape import FLOOR, HINGE_Z, JOINT, TAIL, rim_y, s_at, tube
from truck_kit import K, asm, band, box, cyl, disc, drum, grown, linear, loft, norm, paint, pipe, rot, rounded, section, skin, split, v3  # noqa: F401

PLAIN = dict(noedge=True)
QUILT, STRUCT, RED, WEB = (128, 130, 120), (116, 121, 121), (146, 28, 34), (176, 178, 172)
BLACK, GREY, ALU, YELLOW = (32, 32, 33), (92, 95, 96), (172, 174, 176), (206, 166, 42)
N = "interior"


def p_(c, d=(), s="vinyl", density=1.0, **kw):
    return paint(c, s, list(d), density=density, dirt=0.0, **kw)


ALUP, BLACKP, GREYP, STRUCTP = p_(ALU, s="metal"), p_(BLACK, s="rubber"), p_(GREY, s="metal"), p_(STRUCT, s="metal", density=0.8)
REDP, WEBP, YELLOWP = p_(RED, s="canvas"), p_(WEB, s="canvas", density=0.8), p_(YELLOW, s="paint")

S_FLOOR = next(float(s) for s in np.linspace(3.2, 4.6, 1400) if tube(s, -6.0, WALL)[1] <= FLOOR - 0.012)          # where the lining meets the floor
LOWS = [q for q in S.S_LOW if q < S_FLOOR - 0.04]                                  # corners of the lining above it
LX = lambda y, z=-6.0: float(tube(s_at(y, z), z, WALL)[0])                         # the lining's half width at height y
RIBS = [-2.18, -3.72, -4.52, -5.78, -6.66, -7.94, -8.78, -10.02, -10.72]
LAP = 0.004


def facing_in(p):
    return v3((-p[0], (2.2 - p[1]) * 0.9, 0))


def lining():
    asm("cabin_lining")
    L = lambda s, z: tube(s, z, WALL)
    us = [0.45, 0.90, 1.20, 1.42, 1.60, 1.80, 2.05, S.S_WAIST, *LOWS]
    lines = lambda a, b: [[(u, a), (u, b)] for u in us]
    quilt = p_(QUILT, [["quilt", {"stations": [-2.15, -4.10, -6.20, -8.35, -10.40]}]], s="flat2", density=1.0, **PLAIN)
    front = [(0.0, JOINT), (S_FLOOR, JOINT), (S_FLOOR, -2.15), (0.0, -2.15)]
    skin(N, L, front, p_(QUILT, [["quilt", {"stations": [-2.15]}]], s="flat2", density=1.0, **PLAIN), facing_in, holes=[gun_opening(-0.006)], us=us, lines=lines(JOINT, -2.15), vs=[-1.0, -1.85], mirror=N)
    rest = [(0.0, -2.15), (S_FLOOR, -2.15), (S_FLOOR, HINGE_Z), (0.0, HINGE_Z)]
    inner = lambda z: circle(s_at(WINDOW_Y, z), z, WINDOW_R + 0.006)
    skin(N, L, rest, quilt, facing_in, holes=[inner(z) for z in WINDOW_Z], us=us, lines=lines(-2.15, HINGE_Z), vs=[-4.1, -6.2, -8.35, -10.4], mirror=N)
    asm("window_reveals")
    ring = p_((70, 72, 70), [["rivets_band", 0.05]], s="rubber", density=1.0, **PLAIN)
    for z in WINDOW_Z:
        mid = tube(s_at(WINDOW_Y, z), z, 0.04)
        A = [tube(s, q, 0.004) for s, q in circle(s_at(WINDOW_Y, z), z, WINDOW_R - 0.034)]
        B = [tube(s, q, WALL) for s, q in inner(z)]
        C = [tube(s, q, WALL + 0.014) for s, q in circle(s_at(WINDOW_Y, z), z, WINDOW_R + 0.030)]
        B2 = [tube(s, q, WALL + 0.014) for s, q in inner(z)]
        band(N, A, B2, ring, mirror=N, closed=True, out=lambda p: mid - p)
        band(N, B2, C, ring, mirror=N, closed=True, out=facing_in)
        band(N, C, [tube(s, q, WALL) for s, q in circle(s_at(WINDOW_Y, z), z, WINDOW_R + 0.034)], ring, mirror=N, closed=True, out=lambda p: p - mid)
    asm("gun_reveal")
    loop = gun_opening(0.0)
    mid = tube(s_at(2.3, -1.4), -1.425, 0.04)
    jamb = p_(STRUCT, [["rivets_band", 0.07]], s="metal", density=0.8, **PLAIN)
    band(N, [tube(s, z, 0.000) for s, z in loop], [tube(s, z, WALL + 0.016) for s, z in loop], jamb, mirror=N, closed=True, out=lambda p: mid - p)
    # stop the window panel closes against
    stop = p_((36, 36, 37), s="rubber", density=0.7)
    band(N, [tube(s, z, 0.034) for s, z in gun_opening(0.030)], [tube(s, z, 0.034) for s, z in gun_opening(-0.026)], stop, mirror=N, closed=True, out=(1, 0, 0))
    band(N, [tube(s, z, 0.046) for s, z in gun_opening(0.030)], [tube(s, z, 0.046) for s, z in gun_opening(-0.026)], stop, mirror=N, closed=True, out=(-1, 0, 0))
    band(N, [tube(s, z, 0.034) for s, z in gun_opening(-0.026)], [tube(s, z, 0.046) for s, z in gun_opening(-0.026)], stop, mirror=N, closed=True, out=lambda p: mid - p)
    band(N, [tube(s, z, WALL + 0.016) for s, z in loop], [tube(s, z, WALL + 0.016) for s, z in grown(loop, 0.035)], jamb, mirror=N, closed=True, out=facing_in)


def ribs():
    """Frames standing proud of the blankets."""
    asm("frames")
    ss = [0.0, 0.45, 0.90, 1.20, 1.42, 1.60, 1.80, 2.05, S.S_WAIST, *LOWS, S_FLOOR]
    P = p_(STRUCT, [["frame"]], s="metal", density=0.8, **PLAIN)
    for z in RIBS:
        rings = []
        for s in ss:
            a, b = tube(s, z, WALL - 0.004), tube(s, z, WALL + 0.026)
            rings.append([a + (0, 0, 0.034), b + (0, 0, 0.026), b - (0, 0, 0.026), a - (0, 0, 0.034)])
        loft(N, rings, P, closed=False, mirror=N, smoothed=0.75, out=facing_in)


# ------------------------------------------------------------------ floor

def floor():
    asm("floor")
    x = float(tube(S_FLOOR, -6.0, WALL)[0]) + 0.012
    F = lambda u, z: v3((u, FLOOR, z))
    spec = p_((57, 57, 56), [["cabin_floor", {}]], s="rubber", density=1.05, **PLAIN)
    skin(N, F, [(0, JOINT), (x, JOINT), (x, HINGE_Z), (0, HINGE_Z)], spec, (0, 1, 0), us=[], mirror=N)
    # coaming along the walls; roller tracks; the ramp's hinge
    for s in (1, -1):
        box(N, (s * (x - 0.035), FLOOR + 0.030, (JOINT + HINGE_Z) / 2), (0.080, 0.060, JOINT - HINGE_Z), p_(GREY, [["rivets_line", 0.16]], s="metal", density=0.6), skip=("-y",))
        for q in (0.40, 0.92):
            box(N, (s * q, FLOOR + 0.006, -6.55), (0.085, 0.012, 8.60), p_((120, 121, 121), [["rollers"]], s="metal", density=0.8), skip=("-y",))
        for z in (-2.6, -3.6, -4.6, -5.6, -6.6, -7.6, -8.6, -9.6, -10.6):
            cyl(N, (s * 0.665, FLOOR, z), (s * 0.665, FLOOR + 0.008, z), 0.058, p_((120, 121, 121), s="metal"), n=10, cap0=False, cap1=p_((72, 73, 73), [["tie_ring"]], s="metal", density=1.6))
    asm("floor_hatch")
    box(N, (0, FLOOR + 0.004, -5.80), (0.560, 0.008, 1.150), p_((64, 64, 63), [["hook_hatch"]], s="rubber", density=1.2), skip=("-y",))
    asm("ramp_hinge")
    cyl(N, (-1.34, FLOOR - 0.012, HINGE_Z), (1.34, FLOOR - 0.012, HINGE_Z), 0.026, p_(ALU, s="metal", density=0.7), n=8)


# ------------------------------------------------------------------ seats

SEATS = (-2.72, -10.28)                      # z of the benches' ends
BACK_X, PAN_Y, FRONT_X = 1.302, 1.455, 0.872


def seats():
    z0, z1 = SEATS
    mid, length = (z0 + z1) / 2, z0 - z1
    back = linear([(PAN_Y, BACK_X), (2.080, 1.372), (2.760, LX(2.76) - 0.030)])
    asm("seat_backs")
    Y = 2.080
    cloth = p_(RED, [["seat_back", 0.56]], s="canvas", density=1.0, **PLAIN)
    B = lambda z, y: v3((back(y), y, z))
    zs = [z0 - 1.26 * k for k in range(7)]
    panel = [(z0, PAN_Y - 0.01), (z1, PAN_Y - 0.01), (z1, Y), (z0, Y)]
    skin(N, B, panel, cloth, (-1, 0.1, 0), us=zs[1:-1], mirror=N)
    skin(N, lambda z, y: B(z, y) + (0.004, 0, 0), panel, p_(RED, s="canvas", density=0.3, **PLAIN), (1, 0, 0), mirror=N)
    # rail at the top, the straps the backs hang from
    top = B(0, 2.760)
    for s in (1, -1):
        pipe(N, [(s * top[0], 2.760, z0 + 0.06), (s * top[0], 2.760, z1 - 0.06)], 0.017, ALUP, sides=6)
        for z in np.arange(z0 - 0.30, z1, -1.26):
            pipe(N, [(s * top[0], 2.760, z), (s * (LX(2.80) + 0.01), 2.790, z)], 0.010, ALUP, sides=4, caps=False)
    strap = p_((158, 30, 36), [["strap"]], s="canvas", density=0.8, **PLAIN)
    for k, z in enumerate(np.arange(z0 - 0.07, z1 + 0.02, -0.28)):
        lean = 0.05 * (1 if k % 2 else -1)
        a0, a1 = v3((back(Y) - 0.001, Y - 0.03, z - 0.021)), v3((back(Y) - 0.001, Y - 0.03, z + 0.021))
        b0, b1 = v3((top[0] - 0.018, 2.772, z - 0.021 + lean)), v3((top[0] - 0.018, 2.772, z + 0.021 + lean))
        band(N, [a0, b0], [a1, b1], strap, mirror=N, out=(-1, 0, 0))
        band(N, [a0 + (0.003, 0, 0), b0 + (0.003, 0, 0)], [a1 + (0.003, 0, 0), b1 + (0.003, 0, 0)], strap, mirror=N, out=(1, 0, 0))
    # pans and legs, on their hinges
    asm("seat_pans")
    pan = p_(RED, [["seat_pan", 0.56]], s="canvas", density=1.1, **PLAIN)
    P = lambda z, x: v3((x, PAN_Y - 0.030 * math.sin(math.pi * (x - FRONT_X) / (BACK_X - FRONT_X)), z))
    area = [(z0, FRONT_X + 0.010), (z1, FRONT_X + 0.010), (z1, BACK_X - 0.004), (z0, BACK_X - 0.004)]
    skin("seats_l", P, area, pan, (0, 1, 0), vs=[0.98, 1.09, 1.20], mirror="seats_r")
    skin("seats_l", lambda z, x: P(z, x) - (0, 0.006, 0), area, p_(RED, [["seat_pan", 0.56]], s="canvas", density=0.6, **PLAIN), (0, -1, 0), vs=[0.98, 1.09, 1.20], mirror="seats_r")
    for name, s in (("seats_l", 1), ("seats_r", -1)):
        pipe(name, [(s * FRONT_X, PAN_Y, z0 + 0.01), (s * FRONT_X, PAN_Y, z1 - 0.01)], 0.0165, ALUP, sides=6)
        pipe(name, [(s * (BACK_X - 0.006), PAN_Y - 0.006, z0 + 0.01), (s * (BACK_X - 0.006), PAN_Y - 0.006, z1 - 0.01)], 0.013, ALUP, sides=5)
        for z in np.linspace(z0, z1, 7):
            pipe(name, [(s * FRONT_X, PAN_Y - 0.004, z), (s * BACK_X, PAN_Y - 0.010, z)], 0.012, ALUP, sides=4, caps=False)
        for k, z in enumerate(np.arange(z0 - 0.28, z1, -0.56)):                         # lap belts lying across the pans
            box(name, (s * 1.06, PAN_Y - 0.014, z + 0.10), (0.300, 0.008, 0.044), WEBP, skip=("-y",), r=rot(8 if k % 2 else -7, 0, 0))
            box(name, (s * 0.965, PAN_Y - 0.008, z + 0.10), (0.058, 0.016, 0.052), p_((58, 59, 60), s="metal"), skip=("-y",))
    asm("seat_legs")
    for name, s in (("seats_l_legs", 1), ("seats_r_legs", -1)):
        for z in np.linspace(z0 - 0.04, z1 + 0.04, 7):
            pipe(name, [(s * FRONT_X, PAN_Y, z), (s * (FRONT_X + 0.015), FLOOR + 0.012, z)], 0.0135, ALUP, sides=5)
            box(name, (s * (FRONT_X + 0.015), FLOOR + 0.008, z), (0.052, 0.016, 0.052), GREYP, skip=("-y",))
    return {"seats_l": [BACK_X, PAN_Y, mid], "seats_r": [-BACK_X, PAN_Y, mid], "seats_l_legs": [FRONT_X, PAN_Y, mid], "seats_r_legs": [-FRONT_X, PAN_Y, mid]}


# ------------------------------------------------------------------ overhead and walls

def overhead():
    asm("overhead")
    y = 3.680 - WALL
    for z in (-1.50, -2.95, -5.05, -7.20, -9.40):            # dome lights
        box(N, (0, y - 0.030, z), (0.200, 0.060, 0.330), GREYP, faces={"-y": p_((226, 222, 204), [["dome_light"]], s="glass", density=1.6)}, skip=("+y",))
    duct = p_((150, 152, 144), [["duct"]], s="canvas", density=0.8)
    for s in (1, -1):
        c = tube(1.34, -6.0, WALL + 0.075)
        pipe(N, [(s * c[0], c[1], -1.98), (s * c[0], c[1], -11.10)], 0.062, duct, sides=8)
        for z in (-3.4, -5.4, -7.5, -9.7):
            box(N, (s * (c[0] - 0.040), c[1] - 0.052, z), (0.090, 0.030, 0.150), BLACKP, r=rot(0, 0, s * 40), faces={"-y": p_((24, 24, 25), [["louvre", 4]], s="rubber", density=1.6)})
        # anchor cable for static lines, on its brackets
        pipe(N, [(s * 0.62, y - 0.095, -2.30), (s * 0.62, y - 0.095, -10.95)], 0.0085, p_((150, 152, 154), s="metal", density=0.6), sides=4)
        for z in (-2.30, -5.15, -8.05, -10.95):
            box(N, (s * 0.62, y - 0.062, z), (0.050, 0.090, 0.050), YELLOWP, skip=("+y",))
        # wiring run
        pipe(N, [(s * 0.30, y - 0.022, -0.95), (s * 0.30, y - 0.022, -10.9)], 0.018, p_((60, 60, 60), [["loom"]], s="rubber", density=0.7), sides=5)
    asm("walls")
    ext = p_((168, 34, 28), [["extinguisher"]], s="paint", density=1.4)
    for s, z in ((1, -2.42), (-1, -10.50)):
        x = LX(1.75, z) - 0.085
        cyl(N, (s * x, 1.50, z), (s * x, 1.92, z), 0.066, ext, n=10)
        cyl(N, (s * x, 1.92, z), (s * x, 2.00, z), 0.024, BLACKP, n=8)
        for y_ in (1.58, 1.84):
            box(N, (s * (x + 0.040), y_, z), (0.110, 0.028, 0.150), ALUP)
    for s, z in ((-1, -2.45), (1, -10.50)):
        box(N, (s * (LX(2.2, z) - 0.048), 2.20, z), (0.100, 0.250, 0.300), p_((110, 112, 84), s="canvas"), faces={"-x" if s > 0 else "+x": p_((110, 112, 84), [["first_aid"]], s="canvas", density=1.6, unique=True)})
    for s in (1, -1):                                         # loudspeakers, intercom boxes with their cords
        for z in (-4.12, -8.36):
            q = tube(1.50, z, WALL + 0.020)
            drum(N, (s * (q[0] + 0.015), q[1] + 0.012, z), (s * (q[0] - 0.020), q[1] - 0.018, z), 0.082, GREYP, p_((54, 55, 56), [["speaker", 0.075]], s="metal", density=1.8), steps=12)
        z = -2.02
        box(N, (s * (LX(2.45, z) - 0.030), 2.45, z), (0.060, 0.180, 0.130), BLACKP, faces={"-x" if s > 0 else "+x": p_((38, 38, 39), [["ics"]], s="metal", density=2.0)})


def bulkhead():
    """Wall behind the pilots with its doorway and the racks on both sides of the passage."""
    asm("bulkhead")
    z = JOINT
    W = lambda x, y: v3((x, y, z))
    door_w, door_h = 0.430, 2.860
    edge = [(0.0, 3.680 - WALL)] + [(float(tube(s, z, WALL - 0.01)[0]), float(tube(s, z, WALL - 0.01)[1])) for s in (0.45, 0.90, 1.20, 1.42, 1.60, 1.80, 2.05, S.S_WAIST, *LOWS, S_FLOOR)]
    wall = edge + [(door_w, FLOOR), (door_w, door_h - 0.10), (door_w - 0.10, door_h), (0.0, door_h)]
    skin(N, W, wall, p_(QUILT, [["quilt", {"stations": []}]], s="flat2", density=0.8, **PLAIN), (0, 0, -1), mirror=N)
    skin(N, lambda x, y: v3((x, y, z + 0.030)), wall, p_((70, 73, 74), [["breakers"]], s="metal", density=1.0, **PLAIN), (0, 0, 1), mirror=N)
    jamb = [(door_w, FLOOR), (door_w, door_h - 0.10), (door_w - 0.10, door_h), (0.0, door_h)]
    band(N, [(x, y, z) for x, y in jamb], [(x, y, z + 0.030) for x, y in jamb], p_(STRUCT, s="metal", density=0.8), mirror=N, out=lambda p: (-p[0] - 0.01, 2.0 - p[1], 0))
    band(N, [(x + (0.022 if y < door_h - 0.05 else 0.0), y + (0.022 if y >= door_h - 0.11 else 0.0), z - 0.004) for x, y in jamb], [(x, y, z - 0.004) for x, y in jamb], p_(YELLOW, [["hazard"]], s="paint", density=1.0), mirror=N, out=(0, 0, -1))
    asm("racks")
    for s in (1, -1):
        c, w = 0.905, 0.820
        box(N, (s * c, 1.830, z - 0.150), (w, 1.640, 0.290), p_((74, 77, 78), s="metal", density=0.7), faces={"-z": p_((52, 54, 55), [["rack", s]], s="metal", density=1.5, unique=True)}, skip=("+z", "-y"))
        for k, y in enumerate((1.18, 1.62, 2.06, 2.48)):     # handles of the boxes
            for x in (c - 0.28, c + 0.28):
                pipe(N, [(s * x, y - 0.05, z - 0.296), (s * x, y - 0.05, z - 0.326), (s * x, y + 0.05, z - 0.326), (s * x, y + 0.05, z - 0.296)], 0.007, ALUP, sides=4)
        box(N, (s * c, 2.680, z - 0.170), (w, 0.060, 0.330), p_((74, 77, 78), s="metal", density=0.7), skip=("+z",))
        pipe(N, [(s * (c - 0.22), 2.71, z - 0.10), (s * (c - 0.22), 3.05, z - 0.10), (s * 0.42, 3.42, z - 0.18), (s * 0.30, 3.572, z - 0.34)], 0.024, p_((60, 60, 60), [["loom"]], s="rubber", density=0.8), sides=6)
    asm("cockpit_step")
    box(N, (0, (FLOOR + 1.276) / 2, z + 0.10), (2 * door_w - 0.004, 1.276 - FLOOR, 0.200), p_(GREY, s="metal", density=0.8), faces={"-z": p_((70, 70, 69), [["tread_plate"]], s="rubber", density=1.2)}, skip=("-y", "+z"))


# ------------------------------------------------------------------ tail

def tail():
    """Behind the ramp's hinge the structure is bare: ribs, stringers, pipes, reservoirs."""
    asm("tail_lining")
    us = [0.45, 0.90, 1.20, 1.42, 1.60, 1.80, 2.05, S.S_WAIST, *LOWS]
    L = lambda s, z: tube(s, z, WALL if z > -13.9 else WALL * 0.9)
    low = []
    for s, z in rim_line(60):                                 # the edge turns sharply by the hinge
        if z <= HINGE_Z:
            low.append((min(s, S_FLOOR) - 0.004, z))
    out = [(0.0, HINGE_Z), (S_FLOOR, HINGE_Z)] + low + [(0.0, TAIL)]
    skin(N, L, out, p_(STRUCT, [["structure", {"stations": [-11.75, -12.35, -12.95, -13.55]}]], s="metal", density=1.1, **PLAIN), facing_in, us=us, lines=[[(u, HINGE_Z), (u, TAIL)] for u in us],
         vs=[-11.8, -12.4, -12.9, -13.4, -13.8, -14.1], mirror=N)
    asm("tail_ribs")
    rib = p_((132, 137, 136), [["frame"]], s="metal", density=0.8, **PLAIN)
    for z in (-11.75, -12.35, -12.95, -13.55):
        end = s_at(rim_y(z), z) - 0.17
        ss = [s for s in [0.0] + us if s < end - 0.1] + [end]
        rings = []
        for s in ss:
            a, b = tube(s, z, WALL - 0.004), tube(s, z, WALL + 0.062)
            rings.append([a + (0, 0, 0.022), b + (0, 0, 0.022), b - (0, 0, 0.022), a - (0, 0, 0.022)])
        loft(N, rings, rib, closed=False, mirror=N, smoothed=0.75, out=facing_in)
    asm("plumbing")
    steel, blue = p_((168, 170, 172), [["pipe_bands"]], s="metal", density=1.0), p_((52, 84, 140), s="paint")
    at = lambda s, z, d, side: tube(s, z, WALL + d) * (side, 1, 1)
    for side in (1, -1):
        for k, s in enumerate((2.02, 2.11, 2.20, 2.62, 2.74)):
            r = (0.015, 0.011, 0.011, 0.019, 0.011)[k]
            # the upper ones turn up over the door's path, the lower ones short of the opening's edge
            run = [at(s, z, 0.085 + r, side) for z in (-10.95, -11.75, -12.22)] + [at(s - (0.75 if k < 3 else 0.45), -12.60 if k < 3 else -12.75, 0.085 + r, side)]
            pipe(N, run, r, steel, sides=5)
            q = at(s, -12.10, 0.085 + r, side)
            box(N, q, (0.030 + 2 * r, 0.030 + 2 * r, 0.060), blue if k % 2 else p_(YELLOW, s="paint"))
        for s, z, r, h, c in ((2.42, -11.50, 0.072, 0.40, (150, 152, 154)), (1.78, -11.95, 0.060, 0.34, (166, 168, 160))):
            b = at(s, z, 0.075 + r, side)
            cyl(N, b - (0, h / 2, 0), b + (0, h / 2, 0), r, p_(c, [["reservoir"]], s="metal", density=1.2), n=10)
            for y in (-0.12, 0.12):
                box(N, b + (side * r * 0.8, y, 0), (r * 1.3, 0.022, 2 * r + 0.03), GREYP)
    # ramp control, its placard, and the aft extinguisher's neighbour: the hand pump
    asm("ramp_control")
    q = at(2.30, -11.02, 0.030, -1)
    box(N, q, (0.075, 0.230, 0.160), p_((44, 45, 46), s="metal"), faces={"+x": p_((44, 45, 46), [["ramp_panel"]], s="metal", density=2.2, unique=True)})
    pipe(N, [q + (0.040, 0.02, 0.03), q + (0.085, 0.035, 0.03), q + (0.085, 0.075, 0.03)], 0.009, p_((190, 40, 34), s="paint"), sides=5)
    q = at(2.90, -11.30, 0.060, 1)
    pipe(N, [q + (0, -0.14, 0), q + (0, 0.12, 0), q + (-0.05, 0.26, 0.10)], 0.022, p_(YELLOW, s="paint", density=0.8), sides=6)


def transom():
    """Panel between the tail's rounded end and the straight edge the upper door hangs from."""
    asm("transom")
    z = TAIL + 0.050
    ss = [s for s in np.linspace(0, rim_line(13)[-1][0], 18)]
    arch = [(float(p[0]), float(p[1])) for p in (tube(s, TAIL, WALL * 0.6) for s in ss) if p[1] > 2.850]
    line = [(0.0, 2.850)] + [(arch[-1][0], 2.850)] + arch[::-1]
    P = p_(STRUCT, [["rivets_line", 0.10]], s="metal", density=0.8)
    skin(N, lambda x, y: v3((x, y, z + 0.004)), line, P, (0, 0, 1), mirror=N)
    # ledge over the door's hinge
    w = arch[-1][0]
    band(N, [(x, 2.853, z + 0.004) for x in (0.0, w * 0.5, w)], [(x, 2.857, z + 0.175) for x in (0.0, w * 0.5, w)], P, mirror=N, out=(0, -1, 0))
    band(N, [(x, 2.866, z + 0.004) for x in (0.0, w * 0.5, w)], [(x, 2.870, z + 0.175) for x in (0.0, w * 0.5, w)], P, mirror=N, out=(0, 1, 0))
    skin("body", lambda x, y: v3((x, y, z - 0.004)), line, hull(density=0.8), (0, 0, -1), mirror="body")


def gun_mounts():
    """What the three guns stand on: arms under the crew windows' sills, a pedestal by the ramp. Their pivots are the pack's."""
    asm("gun_mounts")
    dark = p_((50, 51, 52), s="metal", density=0.9)
    for s in (1, -1):
        x, y, z = s * 1.247, 2.028, -1.474
        wall = s * (LX(1.74, -1.4) + 0.004)
        box(N, (wall - s * 0.010, 1.740, z), (0.030, 0.170, 0.260), p_((92, 97, 97), [["rivets_line", 0.06]], s="metal", density=1.0))
        pipe(N, [(wall, 1.700, z + 0.07), (x, 1.800, z)], 0.017, dark, sides=6)
        pipe(N, [(wall, 1.700, z - 0.07), (x, 1.800, z)], 0.017, dark, sides=6)
        cyl(N, (x, 1.765, z), (x, y - 0.100, z), 0.030, dark, n=10)
        box(N, (x, y - 0.090, z), (0.110, 0.030, 0.150), dark)
    x, y, z = -0.679, 1.697, -10.816
    cyl(N, (x, FLOOR, z), (x, FLOOR + 0.022, z), 0.170, p_((92, 97, 97), s="metal", density=0.9), n=14, cap1=p_((92, 97, 97), [["bolt_face", 0.15]], s="metal", density=1.2))
    cyl(N, (x, FLOOR + 0.02, z), (x, y - 0.170, z), 0.046, dark, n=10)
    for a in (0.5, 2.6, 4.7):
        pipe(N, [(x + 0.135 * math.cos(a), FLOOR + 0.02, z + 0.135 * math.sin(a)), (x, FLOOR + 0.30, z)], 0.014, dark, sides=5, caps=False)
    cyl(N, (x, y - 0.175, z), (x, y - 0.100, z), 0.030, p_(ALU, s="metal"), n=10)
    box(N, (x, y - 0.090, z), (0.110, 0.030, 0.150), dark)


def loose():
    """What lies about in a working hold."""
    asm("loose")
    # winch at the front end of the floor
    box(N, (0.0, FLOOR + 0.075, -1.02), (0.340, 0.130, 0.260), p_((70, 76, 60), s="metal"), ch=0.02, skip=("-y",))
    cyl(N, (-0.13, FLOOR + 0.165, -1.02), (0.13, FLOOR + 0.165, -1.02), 0.050, p_((150, 152, 154), [["cable_drum"]], s="metal", density=1.6), n=10)
    # strapped at the bulkhead and by the crew door
    for s, z, c in ((1, -2.22, (92, 90, 62)), (-1, -2.22, (84, 84, 60))):
        box(N, (s * 1.20, FLOOR + 0.19, z), (0.240, 0.260, 0.230), p_(c, [["ammo_can"]], s="metal", density=1.4), skip=("-y",))
    for z in (-10.55,):
        box(N, (1.235, FLOOR + 0.130, z), (0.220, 0.150, 0.360), p_((96, 94, 66), [["bag"]], s="canvas", density=1.0), ch=0.04, skip=("-y",))


def build():
    lining()
    ribs()
    floor()
    pivots = seats()
    overhead()
    bulkhead()
    tail()
    transom()
    gun_mounts()
    loose()
    return pivots

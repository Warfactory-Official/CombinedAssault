"""Inside of the M1129: driver's place beside the engine, commander under the cupola, mortar on its turntable, racks. Built by model_m1129.py."""
import math

import numpy as np

import truck_kit as T
import ural_cab as UC
import m1129_outer as O
from m1129_outer import CUPOLA, CUPOLA_R, DRIVER, DRIVER_R, NOSE_Z, TOP, WAIST, WELL, back_z, opening, rear, rect, ring, side, top
from truck_kit import K, asm, band, box, cyl, disc, lathe, loft, norm, pipe, rim, rot, section, skin, v3
from ural_outer import BLACKP, CHASSISP, DARKP, RUBBERP, STEELP, dense, part, turned

N = "interior"
FLOOR, WALL, SHELF = 0.520, 0.720, 1.292
FOOT = -2.945                                  # rear end of the floor, inside the leaning rear plate
ENGINE_Z, ENGINE_X = 0.380, -0.040                                # the engine room's rear and port walls
FRONT = 3.050
DRIVER_EYE = v3((0.460, 1.450, 1.150))
WHEEL, LEAN = v3((0.460, 1.270, 1.840)), 65.0
MORTAR = v3((0.0, 1.130, -1.922))
WHITE, GREY, TAN = (188, 190, 181), (112, 116, 112), (150, 132, 98)
SLOPE = [(2.300, FLOOR), (2.650, 0.730), (2.870, 0.880), (FRONT, 1.020)]


def in_(d=(), c=WHITE, density=0.8, s="flat2", **kw):
    return part(c, d, s=s, density=density, **{"dirt": 0.25, **kw})


WHITEP, GREYP, GREENP = in_(), in_(c=GREY, s="metal"), in_(c=(84, 91, 65), density=0.9)
TANP = in_(c=TAN, density=1.2)


def ceil(z):
    return TOP(z) - 0.045


def lap(z):
    """Wall heads: past the ceiling, no hairline between them."""
    return ceil(z) + 0.012


def shell():
    n = N
    asm("liner")
    floor = in_([["tread"]], c=(92, 95, 90), s="metal", density=0.75, dirt=0.6)
    skin(n, lambda x, z: v3((x, FLOOR, z)), [(-WALL, FOOT), (WALL, FOOT), (WALL, 2.300), (ENGINE_X, 2.300), (ENGINE_X, ENGINE_Z), (-WALL, ENGINE_Z)], floor, (0, 1, 0))
    ys = T.linear(SLOPE)
    skin(n, lambda x, z: v3((x, ys(z), z)), [(ENGINE_X, 2.300), (WALL, 2.300), (WALL, FRONT), (ENGINE_X, FRONT)], floor, (0, 1, -0.4), vs=[2.650, 2.870])
    up = [(FRONT, lap(FRONT)), (2.240, lap(2.240)), (2.150, lap(2.150))]
    wall = in_([["liner"]])
    skin(n, lambda z, y: v3((WALL, y, z)), [(FOOT, FLOOR)] + SLOPE + up + [(2.150, SHELF), (-3.000, SHELF)], wall, (-1, 0, 0))
    skin(n, lambda z, y: v3((-WALL, y, z)), [(FOOT, FLOOR), (ENGINE_Z, FLOOR), (ENGINE_Z, SHELF), (-3.000, SHELF)], wall, (1, 0, 0))
    wide = lambda y: side(0, y, -0.050)[0]
    roof = [(2.150, lap(2.150)), (1.180, lap(1.180)), (1.120, lap(1.120)), (0.440, lap(0.440)), (0.330, lap(0.330))]
    for s, z1 in ((1, 2.150), (-1, ENGINE_Z)):
        F = lambda z, y: side(z, y, -0.050) * (s, 1, 1)
        q = [(-3.000, SHELF), (z1, SHELF)] + (roof if s > 0 else [(ENGINE_Z, lap(ENGINE_Z)), (0.330, lap(0.330))]) + [(-3.000, lap(-3.0))]
        skin(n, F, q, in_([["liner"]]), (-s, 0, 0))
        a, b = sorted((s * WALL, s * wide(SHELF)))
        skin(n, lambda x, z: v3((x, SHELF, z)), rect(a, -3.000, b, z1), in_([["shelf"]], c=(150, 153, 146)), (0, 1, 0))
        skin(n, lambda x, y: v3((x, y, -3.000)), [(s * WALL, SHELF), (s * wide(SHELF), SHELF), (s * wide(lap(-3)), lap(-3)), (s * WALL, lap(-3))], WHITEP, (0, 0, 1))
    skin(n, lambda x, y: v3((x, y, 2.150)), [(WALL, SHELF), (wide(SHELF), SHELF), (wide(lap(2.15)), lap(2.15)), (WALL, lap(2.15))], WHITEP, (0, 0, -1))
    skin(n, lambda x, y: v3((x, y, FRONT)), rect(ENGINE_X, 1.020, WALL, lap(FRONT)), WHITEP, (0, 0, -1))
    # engine room
    e = wide(SHELF)
    skin(n, lambda x, y: v3((x, y, ENGINE_Z)), [(-WALL, FLOOR), (ENGINE_X, FLOOR), (ENGINE_X, lap(ENGINE_Z)), (-wide(lap(ENGINE_Z)), lap(ENGINE_Z)), (-e, SHELF), (-WALL, SHELF)], in_([["bulkhead"]]), (0, 0, -1))
    skin(n, lambda z, y: v3((ENGINE_X, y, z)), [(ENGINE_Z, FLOOR)] + SLOPE + up + roof[1:4] + [(ENGINE_Z, lap(ENGINE_Z))], in_([["liner"]]), (1, 0, 0))
    asm("ceiling")
    lid = in_([["ceiling"]], c=(176, 178, 170))
    F = lambda x, z: v3((x, ceil(z), z))
    wide = lambda y: side(0, y, -0.020)[0]                       # laps over the walls
    x = wide(ceil(0))
    w, z0, z1 = WELL
    skin(n, F, rect(-x, -3.000, x, 0.330), lid, (0, -1, 0), holes=[rect(-w, z0, w, z1), ring(CUPOLA, CUPOLA_R)])
    skin(n, F, [(ENGINE_X, 0.330), (x, 0.330), (wide(ceil(1.18)), 1.180), (wide(ceil(2.15)), 2.150), (WALL, 2.150), (WALL, FRONT), (ENGINE_X, FRONT)], lid, (0, -1, 0), holes=[ring(DRIVER, DRIVER_R)], vs=(0.440, 1.120, 1.180, 2.240))
    skin(n, F, [(-x, 0.330), (ENGINE_X, 0.330), (ENGINE_X, ENGINE_Z + 0.010), (-x, ENGINE_Z + 0.010)], lid, (0, -1, 0))
    for loop, y in ((rect(-w, z0, w, z1), 2.184), (ring(CUPOLA, CUPOLA_R), 2.162), (ring(DRIVER, DRIVER_R), None)):
        A = [F(*p) for p in loop]
        B = [v3((p[0], y if y else TOP(p[1]) + 0.002, p[1])) for p in loop]
        mid = sum(A) / len(A)
        band(n, A, B, WHITEP, closed=True, out=lambda p: mid - p)
    asm("rear_wall")
    q = [(-WALL, FLOOR), (WALL, FLOOR), (WALL, lap(-3)), (-WALL, lap(-3))]
    hole = opening(0.045)
    B = lambda x, y: v3((x, y, max(-2.985, back_z(y) + 0.018)))
    skin(n, B, q, WHITEP, (0, 0, 1), holes=[hole], vs=[0.670, WAIST])
    edge = T.split(hole, (), [WAIST])
    band(n, [B(*p) for p in edge], [rear(*p, -0.072) for p in edge], WHITEP, closed=True, out=lambda p: v3((0, 1.25, p[2])) - p)
    asm("ribs")
    for z in (-0.62, 0.10, 0.86):
        for s in (1, -1) if z < ENGINE_Z else (1,):
            a, b = side(z, SHELF, -0.075) * (s, 1, 1), side(z, ceil(z), -0.075) * (s, 1, 1)
            m = rot(0, 0, s * 7.1)
            box(n, (a + b) / 2, (0.050, b[1] - a[1], 0.060), WHITEP, r=m, skip=("+y", "-y"))
    for x in (0.86, -0.86):                                       # conduit
        pipe(n, [(x, 2.085, -2.90), (x, 2.085, 0.30)], 0.014, GREYP, sides=6)


# ------------------------------------------------------------------ driver

def slab(a, b, w, t, spec):
    """Padded board from a to b across the seat's width, its padding above."""
    a, b = v3(a), v3(b)
    d = norm(b - a)
    up = np.cross(d, (1, 0, 0))
    up = up if up[1] > 0 else -up
    R = [[a + d * q * np.linalg.norm(b - a) + v3((x * w / 2, 0, 0)) + up * h for x, h in ((-1, -t), (-1, 0.2 * k), (-0.86, k), (0.86, k), (1, 0.2 * k), (1, -t))]
         for q, k in ((0.0, 0.0), (0.05, 0.030), (0.5, 0.040), (0.95, 0.030), (1.0, 0.0))]
    loft(N, R, spec, smoothed=0.4)


def driver():
    n, cx = N, DRIVER_EYE[0]
    pad = part((52, 56, 46), [["pleats", 6, 0.36, 0.5]], s="vinyl", density=1.0, dirt=0.2)
    asm("driver_seat")
    slab((cx, 1.290, 1.130), (cx, 1.045, 1.800), 0.440, 0.050, pad)
    slab((cx, 1.030, 1.810), (cx, 1.060, 2.180), 0.430, 0.060, pad)
    slab((cx, 1.360, 0.950), (cx, 1.300, 1.110), 0.260, 0.040, pad)
    for x in (cx - 0.180, cx + 0.180):
        box(n, (x, 0.990, 1.640), (0.040, 0.050, 1.060), CHASSISP, r=rot(0, 18, 0))
        for z, y in ((1.260, 1.090), (2.000, 0.930)):
            box(n, (x, (FLOOR + y) / 2, z), (0.045, y - FLOOR, 0.050), CHASSISP, skip=("-y",))
    asm("driver_wheel")
    UC.WHEEL, UC.AXIS, UC.WHEEL_RR = WHEEL, v3((0, math.cos(math.radians(LEAN)), -math.sin(math.radians(LEAN)))), 0.150
    UC.steering()
    asm("driver_panel")
    black = (36, 38, 37)
    r = rot(180, 6, 0)
    c = v3((cx, 1.475, 2.160))
    face = r[:, 2]
    if face[2] > 0:
        raise ValueError("panel looks away")
    box(n, c, (0.560, 0.300, 0.110), part(black, [["corners", 0.020, 0.007]], s="metal", density=1.6, dirt=0.1), r=r, ch=0.024)
    q = c + face * 0.0575
    quad = [q + r[:, 0] * a * 0.200 + r[:, 1] * (b * 0.100 + 0.022) for a, b in ((-1, 1), (1, 1), (1, -1), (-1, -1))]
    keys = [K.switch(-0.225 + 0.050 * k, 0.0, 0.020) for k in range(6)] + [K.lamp(0.090 + 0.034 * k, 0.0, col, 0.009) for k, col in enumerate(((190, 60, 40), (214, 160, 50), (80, 170, 80), (80, 170, 80)))]
    box(n, c + face * 0.058 - r[:, 1] * 0.114, (0.500, 0.046, 0.010), part((50, 52, 50), keys, s="metal", density=2.4, dirt=0), r=r, skip=("-z",))
    for x in (-0.22, 0.22):
        pipe(n, [c + (x, 0.12, 0.02), (cx + x, ceil(2.17) + 0.002, 2.170)], 0.016, CHASSISP, sides=6)
    # selector and switches on the engine wall, circuit breakers over the shelf
    box(n, (ENGINE_X + 0.045, 1.300, 1.660), (0.090, 0.260, 0.420), GREENP, faces={"+x": part((48, 50, 48), [K.keys(-0.100, 0.060, 0.150, 0.090, 3, 4), K.knob(0.090, 0.060, 0.026), K.lamp(0.150, 0.060, (190, 50, 36), 0.010), K.switch(0.060, -0.060, 0.024), K.switch(0.120, -0.060, 0.024), K.dial(-0.110, -0.062, 0.036, 0.4)], s="metal", density=2.0, dirt=0)}, skip=("-x",))
    cyl(n, (ENGINE_X + 0.110, 1.120, 1.820), (ENGINE_X + 0.130, 1.300, 1.860), 0.011, STEELP, n=8)
    turned(n, (ENGINE_X + 0.129, 1.290, 1.858), (0.1, 1, 0.2), [(0.014, 0.0), (0.026, 0.014), (0.026, 0.040), (0.0, 0.056)], RUBBERP, 12)
    box(n, (ENGINE_X + 0.060, 1.080, 1.820), (0.120, 0.120, 0.240), CHASSISP, skip=("-x",))
    box(n, side(1.500, 1.560, -0.105), (0.100, 0.260, 0.460), GREENP, r=rot(0, 0, 7.1), faces={"-x": part((44, 46, 44), [K.keys(-0.060, 0.040, 0.260, 0.140, 4, 8), K.knob(0.150, 0.050, 0.020), K.lamp(0.150, -0.050, (80, 170, 80), 0.010)], s="metal", density=2.0, dirt=0)}, skip=("+x",))
    box(n, (0.950, SHELF + 0.140, 0.900), (0.340, 0.280, 0.420), in_([["corners", 0.030, 0.010]], c=(84, 91, 65), s="metal", density=0.9), ch=0.024, skip=("-y",))
    asm("pedals")
    piv = {"steering_wheel": WHEEL}
    for name, x in (("pedal_throttle", cx - 0.130), ("pedal_brake", cx + 0.070)):
        p = v3((x, 0.900, 2.760))
        a, b = p + (0, 0.010, 0.0), p + (0, 0.190, 0.060)
        d = norm(b - a)
        m = np.column_stack([(1, 0, 0), d, np.cross((1, 0, 0), d)])
        box(name, (a + b) / 2, (0.105, 0.190, 0.016), part((38, 38, 38), [["pedal_ribs"]], s="rubber", density=2.0, dirt=0.2), r=m)
        cyl(n, p - (0.065, 0.004, 0), p + (0.065, -0.004, 0), 0.014, CHASSISP, n=8)
        piv[name] = p
    return piv, {"dash": [{"uv": [0, 0, 1, 1], "at": [p.tolist() for p in quad], "n": face.tolist()}]}


# ------------------------------------------------------------------ commander

def commander():
    n, (cx, cz) = N, CUPOLA
    asm("commander_seat")
    UC.cushion(cx - 0.215, cx + 0.150, cz - 0.200, cz + 0.200, 0.850, 0.090, "seat_top")
    UC.backrest(cx - 0.195, cx + 0.150, 0.850, 1.380, cz - 0.215, 0.050, "seat_back_u")
    cyl(n, (cx - 0.03, FLOOR, cz), (cx - 0.03, 0.760, cz), 0.045, CHASSISP, n=12)
    box(n, (cx - 0.03, FLOOR + 0.012, cz), (0.260, 0.024, 0.260), CHASSISP, skip=("-y",))
    asm("commander_station")
    z = ENGINE_Z
    dark = (40, 42, 41)
    c = v3((-0.500, 1.500, z - 0.080))
    r = rot(180, 8, 0)
    box(n, c, (0.420, 0.320, 0.090), part(dark, [["display"]], s="metal", density=1.8, dirt=0), r=r, ch=0.022)
    box(n, (-0.500, 1.270, z - 0.170), (0.420, 0.030, 0.180), part(dark, s="metal", density=1.6, dirt=0), r=rot(0, 12, 0), faces={"+y": part((52, 54, 52), [K.keys(0.0, 0.0, 0.360, 0.130, 5, 14)], s="metal", density=2.2, dirt=0)})
    box(n, (-0.500, 1.210, z - 0.080), (0.300, 0.050, 0.160), CHASSISP)
    for k, (w, h) in enumerate(((0.330, 0.140), (0.330, 0.140), (0.330, 0.105))):    # radio stack
        y = SHELF + 0.080 + 0.155 * k
        box(n, (-0.990, y, 0.190), (0.330, h, 0.300), GREENP, faces={"-z": part((58, 63, 48), [["radio"]], s="metal", density=2.0, dirt=0)}, skip=("+z",))
    box(n, (-0.990, SHELF + 0.440, 0.190), (0.350, 0.020, 0.320), CHASSISP)
    pipe(n, [(-0.86, 1.36, 0.03), (-0.82, 1.22, -0.05), (-0.78, 1.10, -0.10), (-0.70, 1.20, -0.02), (-0.66, 1.42, 0.12)], 0.007, RUBBERP, sides=5)
    # belts for the roof gun
    for k in range(3):
        ammo(n, (-0.985, SHELF + 0.095, -0.200 - 0.200 * k), 90)
    ammo(n, (-0.985, SHELF + 0.285, -0.300), 84)


def ammo(n, c, yaw=0.0):
    m = rot(yaw, 0, 0)
    spec = part((78, 84, 54), [["ammo_box"]], s="metal", density=1.5, dirt=0.3)
    box(n, c, (0.150, 0.180, 0.280), spec, r=m)
    box(n, v3(c) + (0, 0.094, 0), (0.160, 0.016, 0.290), spec, r=m)
    pipe(n, [v3(c) + m @ v3((0, 0.100, z)) + (0, h, 0) for z, h in ((-0.050, 0.0), (-0.045, 0.024), (0.045, 0.024), (0.050, 0.0))], 0.006, STEELP, sides=5, caps=False)


# ------------------------------------------------------------------ mortar

def mortar():
    p = MORTAR
    n = "mortar"
    asm("turntable")
    turned(N, (p[0], FLOOR, p[2]), (0, 1, 0), [(0.480, 0.0), (0.480, 0.030), (0.450, 0.042), (0.0, 0.042)], in_([["ring_bolts", 24]], c=(96, 99, 92), s="metal", dirt=0.5), 32)
    base = in_([["table"]], c=(74, 80, 60), s="metal", density=1.0, dirt=0.4)
    turned(n, (p[0], FLOOR + 0.042, p[2]), (0, 1, 0), [(0.420, 0.0), (0.420, 0.036), (0.400, 0.046), (0.0, 0.046)], base, 32)
    y0 = FLOOR + 0.088
    for s in (1, -1):
        prof = [(-0.230, y0), (0.260, y0), (0.090, p[1] - 0.02), (0.060, p[1] + 0.070), (-0.060, p[1] + 0.070), (-0.090, p[1] - 0.02)]
        R = [[v3((s * x, y, p[2] + z)) for z, y in prof] for x in (0.190, 0.222)]
        loft(n, R, in_([["cheek"]], c=TAN, density=1.2), smoothed=0.95)
        cyl(n, (s * 0.170, p[1], p[2]), (s * 0.262, p[1], p[2]), 0.052, STEELP, n=16)
        box(n, (s * 0.206, y0 + 0.012, p[2] + 0.010), (0.130, 0.024, 0.480), TANP, skip=("-y",))
    # elevating and traversing wheels to port
    for (y, z), rr in (((0.900, 0.120), 0.085), ((0.740, -0.060), 0.070)):
        c = v3((0.300, y, p[2] + z))
        cyl(n, c - (0.080, 0, 0), c, 0.016, STEELP, n=8)
        ringed(n, c, (1, 0, 0), rr, 0.010, BLACKP)
        for a in (0, 120, 240):
            d = v3((0, math.cos(math.radians(a)), math.sin(math.radians(a))))
            cyl(n, c, c + d * rr, 0.006, BLACKP, n=5, caps=False)
        cyl(n, c + (0, rr, 0), c + (0.060, rr, 0), 0.012, RUBBERP, n=8)
    # laying computer on its arm
    pipe(n, [(-0.222, 0.960, p[2]), (-0.330, 1.080, p[2] - 0.040), (-0.330, 1.200, p[2] - 0.080)], 0.018, CHASSISP, sides=8)
    box(n, (-0.330, 1.300, p[2] - 0.090), (0.210, 0.190, 0.100), in_([["fins"]], c=TAN, s="metal", density=1.6, dirt=0.1), r=rot(180, 14, 0), faces={"+z": part((34, 36, 35), [["display"]], s="metal", density=2.2, dirt=0)}, ch=0.022)
    pipe(n, [(-0.330, 1.200, p[2] - 0.040), (-0.300, 1.020, p[2] + 0.080), (-0.240, 0.780, p[2] + 0.100), (-0.150, 0.640, p[2] + 0.060)], 0.009, RUBBERP, sides=5)

    asm("barrel")
    t = "mortar_tube"                                             # lies level, muzzle forward
    black = part((36, 37, 38), [["tube_wear"]], s="metal", density=1.1, dirt=0.2)
    lathe(t, p, (0, 0, 1), [(0.060, 1.060), (0.124, 1.055), (0.126, 1.030), (0.086, 0.880), (0.074, 0.860), (0.074, 0.420), (0.082, 0.410), (0.082, -0.300), (0.092, -0.310), (0.092, -0.430), (0.060, -0.470), (0.0, -0.480)], black, 24)
    turned(t, p + (0, 0, 0.700), (0, 0, 1), [(0.060, 0.0), (0.060, 0.200), (0.114, 0.358)], part((22, 22, 22), s="metal", density=0.6, dirt=0), 24, inward=True)
    disc(t, p + (0, 0, 0.705), (0, 0, 1), 0.060, part((10, 10, 10), s="metal", density=0.5, dirt=0), 20)
    turned(t, p + (0, 0, -0.500), (0, 0, 1), [(0.0, 0.0), (0.030, 0.0), (0.030, 0.030)], STEELP, 12)
    for z, w in ((-0.060, 0.120), (0.300, 0.080)):                 # clamps
        turned(t, p + (0, 0, z), (0, 0, 1), [(0.080, 0.0), (0.112, 0.004), (0.112, w - 0.004), (0.080, w)], in_([["ring_bolts", 8]], c=TAN, s="metal", density=1.4), 20)
    for s in (1, -1):                                              # recoil cylinders
        q = p + (s * 0.075, 0.118, 0)
        cyl(t, q + (0, 0, -0.160), q + (0, 0, 0.330), 0.040, TANP, n=14)
        cyl(t, q + (0, 0, 0.330), q + (0, 0, 0.400), 0.018, STEELP, n=10)
        for z in (-0.150, 0.290):
            turned(t, q + (0, 0, z), (0, 0, 1), [(0.040, 0.0), (0.047, 0.004), (0.047, 0.030), (0.040, 0.034)], TANP, 14)
        cyl(t, p + (s * 0.100, 0, 0), p + (s * 0.190, 0, 0), 0.044, TANP, n=14)


def ringed(n, c, axis, r, thick, spec, steps=20):
    a = norm(axis)
    e1 = v3((0, 1, 0))
    e2 = np.cross(a, e1)
    R = []
    for i in range(steps + 1):
        q = 2 * math.pi * i / steps
        d = e1 * math.cos(q) + e2 * math.sin(q)
        R.append([v3(c) + d * (r + thick * math.cos(b)) + a * thick * math.sin(b) for b in np.linspace(0, 2 * math.pi, 7)[:-1]])
    loft(n, R, spec, caps=(False, False), smoothed=0.2)


# ------------------------------------------------------------------ crew room

def shot_tube(n, a, b, r=0.066):
    """Fibre tube of a 120 mm round."""
    cap = in_([["tube_cap"]], c=(160, 128, 88), density=1.4)
    cyl(n, a, b, r, part((48, 46, 42), [["tube_bands"]], s="metal", density=0.9, dirt=0.2), n=12, cap0=cap, cap1=cap)


def racks():
    n = N
    asm("rack_port")
    steel = in_(c=(74, 78, 70), s="metal", density=0.8)
    z0, z1 = -1.780, -0.900
    for i in range(3):
        for j in range(5):
            x, y = 0.800 + 0.142 * i, SHELF + 0.088 + 0.146 * j
            if (i, j) in ((0, 3), (1, 4)):                         # two have gone
                continue
            shot_tube(n, (x, y, z0), (x, y, z1))
    for z in (z0 + 0.10, z1 - 0.10):
        for j in range(6):
            box(n, (0.940, SHELF + 0.016 + 0.146 * j, z), (0.450, 0.012, 0.050), steel)
        for x in (0.724, 0.870, 1.012, 1.150):
            box(n, (x, SHELF + 0.385, z), (0.012, 0.740, 0.046), steel)
    for i in range(6):                                             # stood on end along the wall
        z = -0.860 + 0.160 * i
        shot_tube(n, (0.630, FLOOR + 0.030, z), (0.630, FLOOR + 0.720, z))
    for y in (FLOOR + 0.018, FLOOR + 0.300, FLOOR + 0.600):
        box(n, (0.555, y, -0.460), (0.014, 0.036, 1.000), steel)
        box(n, (0.630, y, -0.950), (0.160, 0.036, 0.014), steel)
        box(n, (0.630, y, 0.030), (0.160, 0.036, 0.014), steel)
    asm("rack_starboard")
    for i in range(2):
        for j in range(4):
            shot_tube(n, (-0.810 - 0.150 * i, SHELF + 0.088 + 0.146 * j, -1.780), (-0.810 - 0.150 * i, SHELF + 0.088 + 0.146 * j, -0.900))
    for z in (-1.680, -1.000):
        for j in range(5):
            box(n, (-0.885, SHELF + 0.016 + 0.146 * j, z), (0.330, 0.012, 0.050), steel)
        for x in (-0.728, -0.885, -1.042):
            box(n, (x, SHELF + 0.310, z), (0.012, 0.600, 0.046), steel)

    asm("platforms")
    mesh = in_([["mesh"]], c=(104, 107, 100), s="metal", density=1.2, dirt=0.5)
    for s in (1, -1):
        box(n, (s * 0.600, FLOOR + 0.080, -1.900), (0.220, 0.030, 0.800), mesh, skip=("-y",))
        for z in (-2.27, -1.53):
            box(n, (s * 0.600, FLOOR + 0.034, z), (0.200, 0.066, 0.030), steel, skip=("-y", "+y"))
    asm("gun_seats")
    for s in (1, -1):
        UC.cushion(s * 0.470 - 0.190, s * 0.470 + 0.190, -2.820, -2.420, 0.845, 0.070, "seat_top")
        UC.backrest(s * 0.470 - 0.170, s * 0.470 + 0.170, 0.830, 1.200, -2.850, 0.030, "seat_back_u")
        box(n, (s * 0.690, 0.700, -2.620), (0.050, 0.120, 0.300), CHASSISP)
        pipe(n, [(s * 0.300, 0.740, -2.500), (s * 0.660, 0.560, -2.500)], 0.012, STEELP, sides=6)
    asm("crew_room")
    red = part((170, 36, 30), s="flat2", density=1.2, dirt=0.1)
    c = v3((-0.610, FLOOR, -0.900))
    cyl(n, c + (0, 0.05, 0), c + (0, 0.420, 0), 0.062, red, n=16)
    turned(n, c + (0, 0.420, 0), (0, 1, 0), [(0.062, 0.0), (0.040, 0.024), (0.017, 0.032), (0.017, 0.056)], red, 16)
    box(n, c + (0, 0.486, 0.014), (0.022, 0.024, 0.100), BLACKP)
    box(n, c + (-0.05, 0.240, 0), (0.100, 0.022, 0.130), STEELP)
    canvas = part((104, 100, 74), [["canvas"]], s="vinyl", density=1.1, dirt=0.4)
    for (x, y, z), (w, h, d), yaw in (((0.960, SHELF + 0.170, -2.380), (0.380, 0.340, 0.300), 8), ((-0.940, SHELF + 0.150, -2.420), (0.340, 0.300, 0.360), -12), ((0.960, SHELF + 0.130, 0.200), (0.300, 0.260, 0.420), 4)):
        m = rot(yaw, 0, 0)
        R = [section(v3((x, y, z)) + m @ v3((0, 0, q * d)), m[:, 0], m[:, 1], w * k, h * k, 0.060, 2) for q, k in ((-0.5, 0.78), (-0.42, 0.96), (0.0, 1.0), (0.42, 0.96), (0.5, 0.78))]
        loft(n, R, canvas, smoothed=0.3)
        for q in (-0.22, 0.22):
            box(n, v3((x, y, z)) + m @ v3((0, 0, q * d)), (w * 1.02, h * 1.02, 0.030), part((66, 66, 48), s="rubber", density=1.0), r=m)
    box(n, (0.990, SHELF + 0.110, -2.780), (0.260, 0.220, 0.200), part((92, 98, 70), [["aid_box"]], s="metal", density=1.6, dirt=0.1))
    box(n, (-1.000, SHELF + 0.200, -2.790), (0.260, 0.340, 0.170), GREENP, faces={"+z": part((58, 63, 48), [["radio"]], s="metal", density=1.8, dirt=0)}, r=rot(6, 0, 0))
    for x, z in ((0.50, 0.12), (-0.30, -0.78), (0.45, 0.62)):
        y = ceil(z)
        box(n, (x, y - 0.022, z), (0.280, 0.044, 0.110), GREYP, faces={"-y": part((222, 222, 206), s="flat2", density=1.6, dirt=0, noedge=True)})


def build():
    shell()
    pivots, screens = driver()
    commander()
    mortar()
    racks()
    return {k: v3(p).tolist() for k, p in pivots.items()}, screens

"""Inside of the M1129: driver's place beside the engine, commander under the cupola, mortar on its turntable, racks. Built by model_m1129.py on a sheet of its own."""
import math

import numpy as np

import interior_m1a2 as M
import m1129_fit as F_
import truck_kit as T
import ural_cab as UC
import m1129_outer as O
from m1129_outer import CUPOLA, CUPOLA_R, DRIVER, DRIVER_R, NOSE_Z, TOP, WAIST, WELL, back_z, opening, rear, rect, ring, side, top
from truck_kit import K, asm, band, box, cyl, disc, lathe, loft, norm, pipe, rim, rot, section, skin, v3
from ural_outer import BLACKP, CHASSISP, DARKP, RUBBERP, STEELP, dense, part, turned

N = "interior"
FLOOR, WALL, SHELF = 0.520, 0.720, 1.292
FOOT = -2.945                                  # rear end of the floor, inside the leaning rear plate
ENGINE_Z, ENGINE_X = 0.380, -0.250                                # the engine room's rear and port walls
FRONT = 3.050
DRIVER_EYE = v3((0.250, 1.450, 1.180))                     # inboard of his hatch: elbow clear of the side
WHEEL, LEAN = v3((0.250, 1.335, 1.845)), 42.0
PEDALS = {"pedal_throttle": (0.120, 0.900, 2.720), "pedal_brake": (0.320, 0.900, 2.720)}
BENCH = T.linear([(-3.000, WALL), (2.150, 0.663), (2.650, 0.663), (2.870, WALL), (FRONT, WALL)])      # port wall: room for the front wheels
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
    skin(n, lambda x, z: v3((x, FLOOR, z)), [(-WALL, FOOT), (WALL, FOOT), (BENCH(2.150), 2.150), (BENCH(2.300), 2.300), (ENGINE_X, 2.300), (ENGINE_X, ENGINE_Z), (-WALL, ENGINE_Z)], floor, (0, 1, 0))
    ys = T.linear(SLOPE)
    skin(n, lambda x, z: v3((x, ys(z), z)), [(ENGINE_X, 2.300), (BENCH(2.300), 2.300), (BENCH(2.650), 2.650), (WALL, 2.870), (WALL, FRONT), (ENGINE_X, FRONT)], floor, (0, 1, -0.4), vs=[2.650, 2.870])
    up = [(FRONT, lap(FRONT)), (2.240, lap(2.240)), (2.150, lap(2.150))]
    wall = in_([["liner"]])
    skin(n, lambda z, y: v3((BENCH(z), y, z)), [(FOOT, FLOOR)] + SLOPE + up + [(2.150, SHELF), (-3.000, SHELF)], wall, (-1, 0, 0), us=(2.150, 2.300, 2.650, 2.870))
    skin(n, lambda z, y: v3((-WALL, y, z)), [(FOOT, FLOOR), (ENGINE_Z, FLOOR), (ENGINE_Z, SHELF), (-3.000, SHELF)], wall, (1, 0, 0))
    wide = lambda y: side(0, y, -0.050)[0]
    roof = [(2.150, lap(2.150)), (1.180, lap(1.180)), (1.120, lap(1.120)), (0.440, lap(0.440)), (0.330, lap(0.330))]
    for s, z1 in ((1, 2.150), (-1, ENGINE_Z)):
        F = lambda z, y: side(z, y, -0.050) * (s, 1, 1)
        q = [(-3.000, SHELF), (z1, SHELF)] + (roof if s > 0 else [(ENGINE_Z, lap(ENGINE_Z)), (0.330, lap(0.330))]) + [(-3.000, lap(-3.0))]
        skin(n, F, q, in_([["liner"]]), (-s, 0, 0))
        a, b = sorted((s * WALL, s * wide(SHELF)))
        skin(n, lambda x, z: v3((x, SHELF, z)), rect(a, -3.000, b, z1) if s < 0 else [(WALL, -3.000), (b, -3.000), (b, z1), (BENCH(z1), z1)], in_([["shelf"]], c=(150, 153, 146)), (0, 1, 0))
        skin(n, lambda x, y: v3((x, y, -3.000)), [(s * WALL, SHELF), (s * wide(SHELF), SHELF), (s * wide(lap(-3)), lap(-3)), (s * WALL, lap(-3))], WHITEP, (0, 0, 1))
    skin(n, lambda x, y: v3((x, y, 2.150)), [(BENCH(2.150), SHELF), (wide(SHELF), SHELF), (wide(lap(2.15)), lap(2.15)), (BENCH(2.150), lap(2.15))], WHITEP, (0, 0, -1))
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
    skin(n, F, [(ENGINE_X, 0.330), (x, 0.330), (wide(ceil(1.18)), 1.180), (wide(ceil(2.15)), 2.150), (BENCH(2.150), 2.150), (BENCH(2.650), 2.650), (WALL, 2.870), (WALL, FRONT), (ENGINE_X, FRONT)], lid, (0, -1, 0), holes=[ring(DRIVER, DRIVER_R)], vs=(0.440, 1.120, 1.180, 2.240))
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
    # along the drawn driver's back and thighs
    slab((cx, 1.030, 1.170), (cx, 0.800, 1.790), 0.440, 0.050, pad)
    slab((cx, 0.785, 1.820), (cx, 0.880, 2.150), 0.420, 0.050, pad)
    box(n, (cx, 1.300, 0.885), (0.260, 0.190, 0.060), pad, r=rot(0, -10, 0), ch=0.024)
    for x in (cx - 0.050, cx + 0.050):
        pipe(n, [(x, 1.230, 0.880), (x, 1.090, 0.990), (x, 0.990, 1.180)], 0.010, STEELP, sides=6)
    for x in (cx - 0.190, cx + 0.190):
        pipe(n, [(x, 0.975, 1.160), (x, 0.735, 1.790), (x, 0.820, 2.140)], 0.018, CHASSISP, sides=7)
        for z, y in ((1.300, 0.920), (1.820, 0.735)):
            box(n, (x, (FLOOR + y) / 2, z), (0.036, y - FLOOR, 0.046), CHASSISP, skip=("-y",))
        box(n, (x, FLOOR + 0.014, 1.560), (0.060, 0.028, 0.720), STEELP, skip=("-y",))
    for z, y in ((1.300, 0.900), (1.820, 0.715)):
        cyl(n, (cx - 0.190, y, z), (cx + 0.190, y, z), 0.012, STEELP, n=7)
    pipe(n, [(cx + 0.200, 0.750, 1.700), (cx + 0.236, 0.750, 1.700), (cx + 0.240, 0.790, 1.790)], 0.008, STEELP, sides=6)
    cyl(n, (cx + 0.240, 0.785, 1.780), (cx + 0.241, 0.810, 1.850), 0.012, F_.REDP, n=7)
    for s in (1, -1):
        F_.belt(n, [(cx + s * 0.110, 1.125, 1.060), (cx + s * 0.105, 1.076, 1.170), (cx + s * 0.095, 0.974, 1.440), (cx + s * 0.085, 0.899, 1.640)])
        F_.belt(n, [(cx + s * 0.225, 0.800, 1.690), (cx + s * 0.180, 0.892, 1.680), (cx + s * 0.090, 0.898, 1.680)])
    asm("driver_wheel")
    axis = v3((0, math.cos(math.radians(LEAN)), -math.sin(math.radians(LEAN))))
    UC.WHEEL, UC.AXIS, UC.WHEEL_RR = WHEEL, axis, 0.150
    UC.steering()
    M.NODES[UC.N] = [p for p in M.NODES[UC.N] if M.PARTS[p["c"]]["asm"] != "steering_column"]
    asm("driver_column")
    F_.column(n, WHEEL, axis, (cx, 1.345, 2.330), (cx, 1.200, 2.930))
    asm("driver_panel")
    r = rot(180, 6, 0)
    c = v3((cx, 1.550, 2.160))
    if r[2, 2] > 0:
        raise ValueError("panel looks away")
    box(n, c, (0.560, 0.300, 0.110), part((36, 38, 37), [["corners", 0.020, 0.007]], s="metal", density=1.6, dirt=0.1), r=r, ch=0.024)
    q = c + r[:, 2] * 0.0575
    quad = [q + r[:, 0] * a * 0.200 + r[:, 1] * (b * 0.100 + 0.022) for a, b in ((-1, 1), (1, 1), (1, -1), (-1, -1))]
    F_.dash(n, c, r, 0.022)
    for x in (-0.22, 0.22):
        pipe(n, [c + (x, 0.12, 0.02), (cx + x, ceil(2.19) + 0.002, 2.190)], 0.014, CHASSISP, sides=6)
        pipe(n, [c + (x * 0.9, -0.12, 0.05), (cx + x * 0.9, 1.330, 2.520), (cx + x * 0.9, 1.240, FRONT)], 0.012, CHASSISP, sides=6)
    asm("driver_view")
    e = v3((0.640, 1.540, 1.960))                                  # night viewer, off
    m = rot(math.degrees(math.atan2(e[0] - cx, e[2] - DRIVER_EYE[2])), 4, 0)
    F_.display(n, e, m, 0.230, 0.180, 0.070)
    box(n, e + m @ v3((0.138, 0.0, 0.0)), (0.030, 0.050, 0.050), STEELP, r=m)
    pipe(n, [e + m @ v3((0.138, 0.0, 0.020)), e + m @ v3((0.140, 0.0, 0.080)), v3((0.800, 1.500, 2.146))], 0.013, STEELP, sides=6)
    box(n, (0.800, 1.500, 2.140), (0.070, 0.090, 0.020), STEELP)
    F_.cable(n, [e + m @ v3((-0.060, -0.060, 0.035)), e + (0.050, -0.150, 0.080), v3((0.740, 1.330, 2.130))], 0.009)
    for a in (-42, 0, 42):
        d = rot(a, 0, 0) @ v3((0, 0, 1))
        p = v3((DRIVER[0] + d[0] * 0.390, 0, DRIVER[1] + d[2] * 0.390))
        F_.scope(n, p[0], ceil(p[2]) - 0.076, p[2], a, 0.190)
    F_.engine_wall(n, ENGINE_X)
    F_.port_low(n, BENCH)
    F_.port_shelf(n, SHELF, lambda z, y: side(z, y, -0.050))
    F_.nose(n, cx, BENCH, FRONT)
    asm("roof_loom")
    F_.loom(n, (ENGINE_X + 0.018, 1.860, 0.460), (ENGINE_X + 0.018, 1.700, 2.140), (1, 0, 0), clips=5)
    F_.dome(n, 0.260, ceil(0.90), 0.900, 0.260)
    asm("pedals")
    piv = {"steering_wheel": WHEEL}
    for name, q in PEDALS.items():
        p = v3(q)
        a, b = p + (0, 0.010, 0.0), p + (0, 0.190, 0.060)
        d = norm(b - a)
        m = np.column_stack([(1, 0, 0), d, np.cross((1, 0, 0), d)])
        box(name, (a + b) / 2, (0.105, 0.190, 0.016), part((38, 38, 38), [["pedal_ribs"]], s="rubber", density=2.0, dirt=0.2), r=m)
        box(name, (a + b) / 2 + m @ v3((0, 0, 0.014)), (0.030, 0.170, 0.014), STEELP, r=m)
        cyl(n, p - (0.065, 0.004, 0), p + (0.065, -0.004, 0), 0.014, CHASSISP, n=8)
        for s in (1, -1):
            box(n, p + (s * 0.070, -0.060, 0.010), (0.010, 0.130, 0.040), CHASSISP)
        piv[name] = p
    return piv, {"dash": [{"uv": [0, 0, 1, 1], "at": [p.tolist() for p in quad], "n": r[:, 2].tolist()}]}


# ------------------------------------------------------------------ commander

def commander():
    n, (cx, cz) = N, CUPOLA
    asm("commander_seat")
    UC.cushion(cx - 0.215, cx + 0.150, cz - 0.200, cz + 0.200, 0.850, 0.090, "seat_top")
    UC.backrest(cx - 0.195, cx + 0.150, 0.850, 1.380, cz - 0.215, 0.050, "seat_back_u")
    F_.commander_seat(n, cx - 0.030, cz, FLOOR)
    F_.commander(n, ENGINE_Z, SHELF)
    asm("cupola_seal")
    lathe(n, (cx, 0, cz), (0, 1, 0), [(0.300, 2.180), (0.304, 2.243), (0.318, 2.243), (0.318, 2.226)], RUBBERP, 28)
    asm("gun_belts")
    for k in range(3):
        F_.tin(n, (-0.985, SHELF + 0.090, -0.200 - 0.200 * k), 90, (0.150, 0.180, 0.280), F_.ODP)
    F_.tin(n, (-0.985, SHELF + 0.271, -0.300), 84, (0.150, 0.180, 0.280), F_.ODP)
    pipe(n, [(-0.735, SHELF + 0.002, -0.500), (-0.735, SHELF + 0.110, -0.500), (-0.740, SHELF + 0.110, -0.100), (-0.740, SHELF + 0.002, -0.100)], 0.007, STEELP, sides=5)
    F_.dome(n, -0.420, ceil(0.20), 0.200, 0.260)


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
    F_.mount(n, p, y0)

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
    F_.barrel(t, p)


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

def racks():
    n = N
    asm("rack_port")
    F_.rack(n, 1, 0.808, 3, SHELF, 5, -1.780, -0.900, {(0, 3), (1, 4), (0, 4)})
    asm("rack_starboard")
    F_.rack(n, -1, 0.812, 2, SHELF, 4, -1.780, -0.900, {(0, 3)})
    asm("ready_rack")
    F_.ready(n, 0.612, FLOOR, -0.860, 0.160, 6, (1, 2, 4))
    asm("platforms")
    mesh = in_([["mesh"]], c=(104, 107, 100), s="metal", density=1.2, dirt=0.5)
    steel = in_(c=(74, 78, 70), s="metal", density=0.8)
    for s in (1, -1):
        box(n, (s * 0.600, FLOOR + 0.080, -1.900), (0.220, 0.030, 0.800), mesh, skip=("-y",))
        for z in (-2.27, -1.90, -1.53):
            box(n, (s * 0.600, FLOOR + 0.034, z), (0.200, 0.066, 0.030), steel, skip=("-y", "+y"))
        box(n, (s * 0.488, FLOOR + 0.050, -1.900), (0.010, 0.100, 0.810), F_.YELP, faces={"-x" if s > 0 else "+x": F_.paint((206, 170, 48), "plain", [["hazard"]])})
    asm("gun_seats")
    for s in (1, -1):
        UC.cushion(s * 0.470 - 0.190, s * 0.470 + 0.190, -2.820, -2.420, 0.845, 0.070, "seat_top")
        UC.backrest(s * 0.470 - 0.170, s * 0.470 + 0.170, 0.830, 1.200, -2.850, 0.030, "seat_back_u")
        F_.crew_seat(n, s, s * 0.470, -2.620, 0.845)
        F_.side_wall(n, s, BENCH if s > 0 else lambda z: WALL, SHELF, lambda z, y: side(z, y, -0.050), ceil(-2))
    asm("crew_room")
    F_.bottle(n, -0.640, -0.900, 0.560, 0.930, 0.056, -1, WALL)
    F_.kit_bag(n, (0.960, SHELF + 0.170, -2.440), (0.380, 0.340, 0.300), 8)
    F_.kit_bag(n, (-0.940, SHELF + 0.150, -2.250), (0.340, 0.300, 0.300), -12)
    F_.kit_bag(n, (0.960, SHELF + 0.130, -0.420), (0.300, 0.260, 0.420), 4)
    box(n, (0.990, SHELF + 0.110, -2.790), (0.260, 0.220, 0.200), part((92, 98, 70), [["aid_box"]], s="metal", density=1.6, dirt=0.1))
    for x in (0.930, 1.050):
        box(n, (x, SHELF + 0.180, -2.686), (0.030, 0.040, 0.010), STEELP)
    asm("water")
    for z in (0.080, 0.300):
        c = v3((0.980, SHELF + 0.200, z))
        box(n, c, (0.330, 0.400, 0.165), part((156, 134, 98), [["jerry"]], s="flat2", density=0.9, dirt=0.2), ch=0.030)
        pipe(n, [c + (-0.100, 0.196, 0), c + (-0.090, 0.236, 0), c + (0.060, 0.236, 0), c + (0.070, 0.196, 0)], 0.012, F_.CANVAS, sides=6)
        cyl(n, c + (0.120, 0.196, 0), c + (0.120, 0.232, 0), 0.030, BLACKP, n=8)
        box(n, c + (-0.172, -0.060, 0), (0.008, 0.030, 0.180), F_.WEB)
    F_.aft(n, BENCH, SHELF, lambda z, y: side(z, y, -0.050))
    asm("lamps")
    F_.dome(n, 0.450, ceil(0.0), -0.180)
    F_.dome(n, -0.300, ceil(-0.80), -0.780)


def build():
    shell()
    pivots, screens = driver()
    commander()
    mortar()
    racks()
    return {k: v3(p).tolist() for k, p in pivots.items()}, screens


def grid(lo, hi, step):
    return [(float(x), float(y), float(z)) for x in np.arange(lo[0], hi[0] + 1e-6, step) for y in np.arange(lo[1], hi[1] + 1e-6, step) for z in np.arange(lo[2], hi[2] + 1e-6, step)]


# where a head or a free camera can be
LOOKS = [("^interior$", grid((-0.10, 0.62, 1.00), (0.60, 1.70, 2.00), 0.18) + grid((0.00, 0.70, 2.25), (0.60, 1.30, 2.85), 0.20) + grid((-0.60, 0.60, -2.80), (0.60, 2.05, 0.25), 0.25) + grid((-0.10, 0.80, 0.50), (0.60, 1.90, 1.00), 0.25)
          + grid((0.80, 1.90, -2.60), (0.80, 2.05, 0.90), 0.35) + grid((-0.60, 0.90, -4.00), (0.60, 1.80, -3.40), 0.40) + grid((-0.60, 2.30, -2.70), (0.60, 2.90, -1.10), 0.40) + [(0.460, 2.260, 1.440), (-0.544, 2.700, -0.500)])]

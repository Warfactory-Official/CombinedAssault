"""Inside of the MH-60L: lining, cockpit with panel, consoles and controls, armoured crew seats, gunners' and troop seats, cabin fittings. Built by model_mh60l.py."""
import math

import numpy as np

import mh60l_shape as S
import truck_kit as T
from ka52_outer import BLACKP, DARKP, STEELP, part, turned
from mh60l_outer import SS
from mh60l_shape import FLOOR, Y, s_at, tube
from truck_kit import K, asm, band, box, cyl, disc, grown, loft, norm, pipe, rot, rounded, section, skin, v3

N = "interior"
D = 0.055
REAR, MID, WELL, FRONT = -3.350, 0.680, 2.450, 2.900
SEAT_X = S.EYE[0]
FOOT = FLOOR - 0.030                                       # cockpit footwell
QUILT, STRUCT, PANELC, CLOTH = (66, 68, 69), (82, 85, 86), (42, 43, 45), (96, 98, 96)
QUILTP, STRUCTP = part(QUILT, [["quilt", 0.105]], s="canvas", density=0.8, dirt=0.15), part(STRUCT, s="metal", density=0.9, dirt=0.2)
PLAINP, PANELP = part((50, 52, 53), s="canvas", density=0.8, dirt=0.1), part(PANELC, s="metal", density=1.2, dirt=0.1)
ALUP = part((150, 152, 152), s="metal", density=1.0, dirt=0.2)
P_LOW, P_TOP = (1.170, 1.930), (1.655, 2.030)
PN = norm(v3((0, P_TOP[1] - P_LOW[1], -(P_TOP[0] - P_LOW[0]))))
SCREENS = {}


def on_panel(x, y, lift=0.0):
    t = (y - P_LOW[0]) / (P_TOP[0] - P_LOW[0])
    return v3((x, y, P_LOW[1] + (P_TOP[1] - P_LOW[1]) * t)) + PN * lift


FRAME = np.column_stack([v3((-1, 0, 0)), norm(on_panel(0, 1.5) - on_panel(0, 1.2)), PN])


def live(name, c, w, h):
    r, u = FRAME[:, 0], FRAME[:, 1]
    SCREENS.setdefault(name, []).append({"at": [(c + r * a * w / 2 + u * b * h / 2).tolist() for a, b in ((-1, 1), (1, 1), (1, -1), (-1, -1))], "n": PN.tolist(), "uv": [0, 0, 1, 1]})


def side_x(y, z, d=D):
    return float(tube(s_at(y, z), z, d)[0])


IN = lambda p: -S.out(p)
L = lambda z, s: tube(s, z, D)
hole = lambda q, d=-0.018: grown(q, d)


def lining():
    foot = lambda a, b, n: [Y(z, FLOOR - 0.045) for z in np.linspace(a, b, n)]
    asm("cockpit_lining")
    notch = S.centre(-0.018)
    skin(N, L, [(MID, 0.0), *notch, (FRONT, 0.0), (FRONT, S.G), (WELL, S.G)] + foot(WELL, MID, 9), PLAINP, IN, holes=[hole(S.SIDE), hole(S.CHIN), hole(S.BROW), hole(S.DOOR, -0.030)],
         us=[1.0, 1.25, 1.45, 1.7, 1.95, 2.2, 2.4, 2.6], vs=SS, uv=S.flat, mirror=N)
    asm("cabin_lining")
    skin(N, L, [(REAR, 0.0), (MID, 0.0)] + foot(MID, REAR, 15), QUILTP, IN, holes=[hole(S.FIXED), hole(S.GUN), hole(S.CABIN, -0.030)], us=[0.3, -0.2, -0.8, -1.6, -2.2, -2.8], vs=SS, uv=S.flat, mirror=N)
    asm("bulkhead")
    for z, spec, o in ((REAR + 0.004, part(QUILT, [["quilt", 0.150]], s="canvas", density=0.8, dirt=0.15), 1), (FRONT - 0.012, PLAINP, -1)):
        low = s_at(FLOOR - 0.05, z) if z < 0 else S.G
        half = [tuple(tube(q, z, D - 0.012)[:2]) for q in np.linspace(low, 0.0, 26)]
        skin(N, lambda x, y: v3((x, y, z)), [(0.0, half[0][1])] + [(max(0.0, a), b) for a, b in half[(1 if z > 0 else 0):-1]] + [(0.0, half[-1][1])], spec, (0, 0, o), mirror=N)
    asm("frames")
    ribs = part(STRUCT, [["frame"]], s="metal", density=0.9, dirt=0.2)
    for z, s0, s1 in ((0.700, 0.0, None), (-0.860, 0.0, None), (-3.180, 0.0, None), (-1.95, 0.0, s_at(2.235, -1.95))):
        end = s1 or s_at(FLOOR, z)
        rings = []
        for s in np.linspace(s0, end, 22 if s1 is None else 9):
            a, b = tube(s, z, D - 0.004), tube(s, z, D + 0.030)
            rings.append([a + (0, 0, 0.040), b + (0, 0, 0.030), b - (0, 0, 0.030), a - (0, 0, 0.040)])
        loft(N, rings, ribs, closed=False, mirror=N, smoothed=0.6, out=lambda p: -S.out(p))


def floors():
    asm("cabin_floor")
    plan = lambda a, b, n: [(0.0, a)] + [(side_x(FLOOR, z, 0.030), z) for z in np.linspace(a, b, n)] + [(0.0, b)]
    at = lambda x, z: v3((x, FLOOR, z))
    skin(N, at, plan(REAR, MID, 5), part((70, 72, 73), [["uh_floor"]], s="metal", density=0.9, dirt=0.5), (0, 1, 0), mirror=N)
    asm("cockpit_floor")
    at = lambda x, z: v3((x, FOOT, z))
    band(N, [(-1.15, FLOOR, MID), (1.15, FLOOR, MID)], [(-1.15, FOOT, MID), (1.15, FOOT, MID)], STRUCTP, out=(0, 0, 1))
    skin(N, at, plan(MID, WELL + 0.03, 9), part((52, 54, 55), [["cockpit_tread"]], s="metal", density=0.8, dirt=0.4), (0, 1, 0), mirror=N)
    asm("floor_tracks")
    track = part((128, 130, 130), [["rivets_line", 0.05]], s="metal", density=1.0, dirt=0.3)
    for x in (0.250, 0.720):
        for s in (1, -1):
            box(N, (s * x, FLOOR + 0.003, -2.02), (0.036, 0.006, 2.36), track, skip=("-y",))
    for x in (0.94, 0.0):
        for z in (-1.30, -2.05, -2.80):
            for s in ((1, -1) if x else (1,)):
                cyl(N, (s * x, FLOOR, z), (s * x, FLOOR + 0.006, z), 0.050, STRUCTP, n=12, cap0=False, cap1=part((90, 92, 92), [["tie_ring"]], s="metal", density=1.6))


# ------------------------------------------------------------------ cockpit

def panel():
    asm("panel")
    half = [(0.0, P_LOW[0]), (0.330, P_LOW[0]), (0.400, 1.225), (0.860, 1.245), (0.925, 1.330), (0.925, 1.560), (0.860, P_TOP[0]), (0.0, P_TOP[0])]
    skin(N, on_panel, half, part(PANELC, [["uh_panel"]], s="metal", density=2.2, dirt=0, noedge=True), PN, mirror=N)
    back = lambda x, y: on_panel(x, y, -0.170)
    skin(N, back, half, DARKP, -PN, mirror=N)
    band(N, [on_panel(*p) for p in half[:-1]], [back(*p) for p in half[:-1]], PANELP, mirror=N, out=lambda p: (p[0] - 0.3, p[1] - 1.42, 0))
    for name, x in (("pilot_outer", -0.635), ("pilot_inner", -0.268), ("copilot_inner", 0.268), ("copilot_outer", 0.635)):
        w, h, y = 0.300, 0.224, 1.440
        box(N, on_panel(x, y, 0.011), (w + 0.052, h + 0.052, 0.022), BLACKP, r=FRAME, faces={"+z": part((30, 31, 33), [["bezel", w, h]], s="metal", density=3.0, dirt=0)}, skip=("-z",))
        live(name, on_panel(x, y, 0.0232), w, h)
    asm("glareshield")
    z1 = lambda x: 2.300 - 0.06 * (x / 0.95) ** 2
    top = lambda x, z: 1.700 - 0.030 * (abs(x) / 0.95) ** 4 - 0.030 * max(0.0, (z - 1.95)) / 0.35
    xs = [0.0, 0.2, 0.4, 0.6, 0.78, 0.90, 0.970]
    cloth = part((36, 37, 38), s="rubber", density=0.9, dirt=0.2, noedge=True)
    G_ = lambda x, t: v3((x, top(x, 1.95 + (z1(x) - 1.95) * t), 1.930 + (z1(x) - 1.930) * t))
    edge = lambda x: min(1.0, max(0.05, next((t for t in np.linspace(1.0, 0.0, 80) if x < side_x(G_(x, t)[1], float(G_(x, t)[2]), D - 0.012)), 0.05)))
    e = {x: edge(x) for x in xs}
    skin(N, G_, [(x, 0.0) for x in xs] + [(x, e[x]) for x in xs[::-1]], cloth, (0, 1, 0), us=xs[1:-1], vs=[0.33, 0.66], mirror=N)
    lip = [G_(x, 0.0) for x in xs]
    low = [p - (0, 0.052, -0.004) for p in lip]
    band(N, lip, low, cloth, mirror=N, out=(0, 0, -1))
    band(N, low, [v3((min(x, 0.925), P_TOP[0] - 0.004, P_TOP[1] - 0.004)) for x in xs], DARKP, mirror=N, out=(0, -1, 0))
    band(N, [lip[-1], G_(xs[-1], e[xs[-1]])], [low[-1], G_(xs[-1], e[xs[-1]]) - (0, 0.05, 0)], cloth, mirror=N, out=(1, 0, 0))
    asm("compass")
    c = v3((0.0, 2.205, 1.690))
    pipe(N, [c + (0, 0.03, 0.03), c + (0, 0.085, 0.03)], 0.008, BLACKP, sides=6)
    box(N, c, (0.070, 0.070, 0.064), BLACKP, faces={"-z": part((24, 24, 25), [["compass"]], s="metal", density=4.0, dirt=0)}, ch=0.0)


def consoles():
    asm("console")
    w = 0.205
    prof = [(0.930, 0.960), (1.500, 1.000), (1.945, 1.175)]
    for i, d in enumerate(("console_rear", "uh_radios")):
        a, c = (v3((0, y, z)) for z, y in prof[i:i + 2])
        L_ = float(np.linalg.norm(c - a))
        u = (c - a) / L_
        nrm = np.cross(u, v3((1, 0, 0)))
        skin(N, lambda x, t: v3((-x, 0, 0)) + a + u * t, [(-w, 0), (w, 0), (w, L_), (-w, L_)], part((42, 43, 45), [[d]], s="metal", density=2.6, dirt=0.1, noedge=True), nrm if nrm[1] > 0 else -nrm)
        for k in range(8):
            q = a + u * L_ * (0.12 + 0.11 * k) + (w * (0.62 if k % 2 else -0.62), 0, 0)
            o = nrm if nrm[1] > 0 else -nrm
            cyl(N, q, q + norm(o) * 0.018, 0.011, part((24, 25, 26), s="metal", density=2.0, dirt=0), n=8, cap0=False)
    for s in (1, -1):
        T.fan(N, [(s * w, y, z) for z, y in prof] + [(s * w, FOOT, 1.945), (s * w, FOOT, 0.930)], PANELP, (s, 0, 0))
    T.fan(N, [(w, FOOT, 0.930), (w, 0.960, 0.930), (-w, 0.960, 0.930), (-w, FOOT, 0.930)], PANELP, (0, 0, -1))


def overhead():
    asm("overhead_panel")
    y = 2.415
    box(N, (0, y, 1.060), (0.540, 0.110, 0.560), PANELP, faces={"-y": part(PANELC, [["uh_overhead"]], s="metal", density=2.6, dirt=0)}, skip=("+y",))
    for s in (1, -1):                                        # power levers and fire handles in their quadrant
        pipe(N, [(s * 0.060, y - 0.05, 1.18), (s * 0.060, y - 0.115, 1.200)], 0.008, STEELP, sides=6)
        box(N, (s * 0.060, y - 0.125, 1.200), (0.034, 0.030, 0.056), BLACKP)
        box(N, (s * 0.135, y - 0.085, 1.220), (0.050, 0.058, 0.026), part((178, 40, 32), s="paint", density=1.6, dirt=0.1))
        cyl(N, (s * 0.200, y - 0.055, 0.84), (s * 0.200, y - 0.110, 0.86), 0.022, BLACKP, n=10, r1=0.030, cap1=part((226, 222, 204), s="paint", density=1.4, dirt=0))


def bottles():
    asm("bottles")
    for s in (1, -1):
        b = v3((s * 0.270, 0.900, 0.700))
        cyl(N, b, b + (0, 0.330, 0), 0.052, part((178, 40, 32), [["bands", 0.12]], s="paint", density=1.4, dirt=0.1), n=14)
        cyl(N, b + (0, 0.330, 0), b + (0, 0.390, 0), 0.020, BLACKP, n=8)


def crew_seat(s, seat_x=SEAT_X):
    x, y0 = s * seat_x, S.EYE[1] - 0.930
    z0 = S.EYE[2] - 0.250
    steel = part((58, 60, 62), s="metal", density=1.0, dirt=0.2)
    back = norm(v3((0, 1, -0.10)))
    f = np.cross((1, 0, 0), back)
    R = np.column_stack([v3((1, 0, 0)), back, f])
    root = v3((x, y0, z0))
    asm("seat_frame")
    for e in (0.190, -0.190):
        pipe(N, [(x + e, FOOT + 0.01, z0 - 0.130), (x + e, 1.980, z0 - 0.215)], 0.022, steel, sides=8)
        pipe(N, [(x + e, FOOT + 0.02, z0 + 0.420), (x + e, y0 - 0.130, z0 + 0.140)], 0.018, steel, sides=7)
        box(N, (x + e, FOOT + 0.014, z0 + 0.13), (0.048, 0.028, 0.680), ALUP, skip=("-y",))
    asm("seat_shell")
    armour = part((74, 77, 76), [["corners", 0.022, 0.007]], s="metal", density=1.0, dirt=0.2)
    box(N, root + back * 0.440 - f * 0.080, (0.490, 0.900, 0.030), armour, r=R)
    box(N, (x, y0 - 0.105, z0 + 0.215), (0.490, 0.030, 0.470), armour)
    for e in (0.250, -0.250):
        pts = [(z0 + 0.42, y0 - 0.12), (z0 + 0.42, y0 + 0.02), (z0 + 0.16, y0 + 0.20), (z0 + 0.10, y0 + 0.62), (z0 - 0.155, y0 + 0.70), (z0 - 0.080, y0 - 0.12)]
        for o in (1, -1):
            T.fan(N, [(x + e + o * 0.009, y, z) for z, y in pts], armour, (o, 0, 0))
        band(N, [(x + e + 0.009, y, z) for z, y in pts], [(x + e - 0.009, y, z) for z, y in pts], steel, closed=True, out=lambda p: (0, p[1] - (y0 + 0.2), p[2] - (z0 + 0.1)), smoothed=False)
    asm("seat_cushions")
    cush = lambda d: part((62, 66, 60), [[d]], s="canvas", density=1.6, dirt=0.15)
    rows = [(0.010, -0.050), (0.025, 0.0), (0.20, -0.012), (0.390, 0.004), (0.435, -0.012), (0.455, -0.060), (0.445, -0.090)]
    loft(N, [[v3((x + a, y0 + h - e, z0 + z)) for a, e in ((-0.215, 0.090), (-0.215, 0.018), (-0.196, 0.0), (0.0, 0.006), (0.196, 0.0), (0.215, 0.018), (0.215, 0.090))] for z, h in rows], cush("cushion_top"), closed=False, smoothed=0.3, out=lambda p: ((p[0] - x) * 4, 1, (p[2] - z0 - 0.22) * 1.2))
    rows = [(0.02, -0.045), (0.04, 0.0), (0.30, 0.012), (0.52, -0.004), (0.72, 0.0), (0.745, -0.045)]
    loft(N, [[root + back * h + v3((a, 0, 0)) + f * (e + k) for a, k in ((-0.215, -0.070), (-0.215, -0.018), (-0.196, 0.0), (0.0, -0.008), (0.196, 0.0), (0.215, -0.018), (0.215, -0.070))] for h, e in rows], cush("cushion_back"), closed=False, smoothed=0.3, out=lambda p: ((p[0] - x) * 4, 0, 1))
    h = root + back * 0.900
    loft(N, [section(h + f * q, (1, 0, 0), back, w, t, 0.045, 3) for q, w, t in ((-0.070, 0.30, 0.20), (-0.010, 0.30, 0.20), (0.008, 0.25, 0.15))], cush("cushion"), smoothed=0.4)
    web = part((40, 42, 42), [["webbing"]], s="canvas", density=1.6, dirt=0.1)
    for e in (0.085, -0.085):
        q = [root + back * a + v3((e * k, 0, 0)) + f * b for a, k, b in ((0.760, 1.0, 0.012), (0.50, 0.95, 0.020), (0.22, 0.75, 0.026), (0.045, 0.45, 0.032))]
        band(N, [p - (0.023, 0, 0) for p in q], [p + (0.023, 0, 0) for p in q], web, out=f)
        z = [(e * 2.4, 0.018, 0.090), (e * 1.5, 0.014, 0.160), (e * 0.45, 0.012, 0.200)]
        band(N, [(x + a, y0 + b, z0 + c) for a, b, c in z], [(x + a, y0 + b, z0 + c + 0.046) for a, b, c in z], web, out=(0, 1, 0))
    c = v3((x, y0 + 0.012, z0 + 0.225))
    cyl(N, c, c + (0, 0.020, 0), 0.034, STEELP, n=12)


def controls(seat_x=SEAT_X):
    piv = {}
    asm("cyclics")
    gripp = part((34, 35, 37), [["grip"]], s="rubber", density=2.0, dirt=0)
    metal = part((58, 60, 62), s="metal", density=1.4, dirt=0.1)
    for s, name in ((-1, "stick"), (1, "stick_2")):
        b = v3((s * seat_x, FOOT + 0.030, 1.560))
        piv[name] = b.tolist()
        turned(N, b, (0, 1, 0), [(0.095, -0.030), (0.095, -0.005), (0.075, 0.010), (0.070, 0.030), (0.045, 0.050), (0.022, 0.080)], part((38, 39, 41), s="rubber", density=1.4, dirt=0.1), 18)
        pipe(name, [b + (0, 0.04, 0), b + (0, 0.300, 0.030), b + (0, 0.420, -0.010), b + (0, 0.490, -0.050)], 0.016, metal, sides=8)
        g = b + (0, 0.490, -0.050)
        loft(name, [section(g + (0, h, dz), (1, 0, 0), (0, 0, 1), w, e, 0.015, 2) for h, dz, w, e in ((-0.01, 0, 0.038, 0.044), (0.05, -0.003, 0.034, 0.044), (0.11, -0.006, 0.040, 0.048), (0.145, -0.004, 0.058, 0.052), (0.165, 0.0, 0.046, 0.038))], gripp, smoothed=0.5)
        for dx, c in ((-0.014, (176, 40, 32)), (0.014, (70, 72, 72))):
            cyl(name, g + (dx, 0.140, -0.028), g + (dx, 0.146, -0.040), 0.007, part(c, s="paint", density=2.0, dirt=0), n=8, cap0=False)
    asm("collectives")
    for x, name in ((-seat_x + 0.300, "collective"), (seat_x + 0.300, "collective_2")):
        b = v3((x, 0.900, 0.870))
        piv[name] = b.tolist()
        box(N, (x, (FOOT + 0.92) / 2, 0.870), (0.055, 0.92 - FOOT, 0.100), PANELP, skip=("-y",))
        e = b + (0, 0.220, 0.360)
        pipe(name, [b, b + (0, 0.050, 0.110), e], 0.018, metal, sides=8)
        d = norm(v3((0, 0.21, 0.27)))
        cyl(name, e - d * 0.01, e + d * 0.110, 0.025, gripp, n=12)
        box(name, e + d * 0.135, (0.070, 0.056, 0.052), part((36, 37, 39), s="metal", density=1.4, dirt=0), r=np.column_stack([v3((1, 0, 0)), norm(np.cross(d, (1, 0, 0))), d]), faces={"+z": part((36, 37, 39), [["thrust_head"]], s="metal", density=3.4, dirt=0)})
    asm("pedals")
    for name, o in (("pedal_l", 0.110), ("pedal_r", -0.110)):
        piv[name] = [0.0, 1.080, 2.130]
        for s in (1, -1):
            x = s * seat_x + o
            pipe(name, [(x, 1.080, 2.130), (x, 0.940, 2.140), (x, 0.880, 2.115)], 0.012, metal, sides=6)
            box(name, (x, 0.880, 2.102), (0.110, 0.150, 0.016), part((54, 56, 58), s="metal", density=1.2, dirt=0.1), r=rot(0, -24, 0), faces={"-z": part((54, 56, 58), [["pedal"]], s="metal", density=2.2, dirt=0.2)})
    for s in (1, -1):
        cyl(N, (s * seat_x - 0.18, 1.080, 2.130), (s * seat_x + 0.18, 1.080, 2.130), 0.014, STEELP, n=8)
    return piv


# ------------------------------------------------------------------ cabin

# seat: eye above its middle, way the sitter faces (degrees about y, 0 = ahead)
SEATS = {"door_gun_l": ((0.660, -0.280), 90), "door_gun_r": ((-0.660, -0.280), -90), "seat5": ((0.480, -1.260), 180), "seat6": ((-0.480, -1.260), 180), "seat7": ((0.480, -2.860), 0), "seat8": ((-0.480, -2.860), 0)}


def troop_seat():
    """At the origin, its sitter facing +z: cloth pan and back on a tube frame."""
    asm("troop_seat")
    y0 = FLOOR + 0.415
    cloth = lambda d: part(CLOTH, [[d]], s="canvas", density=1.4, dirt=0.2)
    pan = lambda x, z: v3((x, y0 - 0.022 * (1 - (x / 0.215) ** 2) * (1 - ((z - 0.01) / 0.24) ** 2), z))
    ring = rounded([(-0.215, -0.220), (0.215, -0.220), (0.215, 0.250), (-0.215, 0.250)], [0.03, 0.03, 0.10, 0.10], 3)
    for lift, o in ((0.0, 1), (-0.022, -1)):
        skin(N, lambda x, z: pan(x, z) + (0, lift, 0), ring, cloth("cushion_top"), (0, o, 0), us=[-0.1, 0.0, 0.1], vs=[-0.1, 0.0, 0.1])
    band(N, [pan(*p) for p in ring], [pan(*p) - (0, 0.022, 0) for p in ring], cloth("strap"), closed=True, out=lambda p: (p[0], 0, p[2]))
    back = lambda x, t: v3((x, y0 + 0.030 + t, -0.225 - 0.130 * t - 0.018 * (1 - (x / 0.21) ** 2)))
    shape = rounded([(-0.205, 0.0), (0.205, 0.0), (0.150, 0.560), (-0.150, 0.560)], [0.03, 0.03, 0.08, 0.08], 3)
    head = rounded([(-0.115, 0.590), (0.115, 0.590), (0.115, 0.800), (-0.115, 0.800)], 0.025, 2)
    for q, d in ((shape, "cushion_back"), (head, "cushion")):
        for lift, o in ((0.0, 1), (0.022, -1)):
            skin(N, lambda x, t: back(x, t) - (0, 0, lift), q, cloth(d), (0, 0, o), us=[-0.1, 0.0, 0.1], vs=[0.2, 0.4])
        band(N, [back(*p) for p in q], [back(*p) - (0, 0, 0.022) for p in q], cloth("strap"), closed=True, out=lambda p: (p[0], p[1] - y0 - 0.4, 0))
    tubep = part((92, 95, 96), s="metal", density=1.0, dirt=0.2)
    for s in (1, -1):
        pipe(N, [(s * 0.180, FLOOR + 0.02, -0.180), (s * 0.200, y0, -0.235), (s * 0.150, y0 + 0.640, -0.325), (s * 0.090, y0 + 0.830, -0.352)], 0.013, tubep, sides=7)
        pipe(N, [(s * 0.205, y0 - 0.026, -0.225), (s * 0.205, y0 - 0.030, 0.180), (s * 0.130, y0 - 0.034, 0.236)], 0.012, tubep, sides=7)
        pipe(N, [(s * 0.200, y0 - 0.03, 0.150), (s * 0.175, FLOOR + 0.02, -0.130)], 0.011, tubep, sides=6)
        pipe(N, [(s * 0.200, y0 - 0.03, -0.120), (s * 0.175, FLOOR + 0.02, 0.170)], 0.011, tubep, sides=6)
        box(N, (s * 0.177, FLOOR + 0.010, 0.0), (0.036, 0.020, 0.420), tubep, skip=("-y",))
    pipe(N, [(-0.130, y0 - 0.034, 0.236), (0.130, y0 - 0.034, 0.236)], 0.012, tubep, sides=7)
    web, buckle = part((34, 36, 36), [["webbing"]], s="canvas", density=1.6, dirt=0.1), part((168, 170, 168), s="metal", density=1.8, dirt=0.1)
    for s in (1, -1):
        q = [back(s * 0.075, 0.700) + (0, 0, 0.006), back(s * 0.075, 0.45) + (0, 0, 0.010), back(s * 0.060, 0.15) + (0, 0, 0.022), v3((s * 0.040, y0 + 0.010, -0.120)), v3((s * 0.030, y0 + 0.002, 0.020))]
        band(N, [p - (0.022, 0, 0) for p in q], [p + (0.022, 0, 0) for p in q], web, out=(0, 0.6, 1))
        band(N, [(s * 0.205, y0 + 0.004, -0.140), (s * 0.03, y0 + 0.000, -0.010)], [(s * 0.205, y0 + 0.004, -0.095), (s * 0.03, y0 + 0.000, 0.035)], web, out=(0, 1, 0))
        box(N, back(s * 0.072, 0.360) + (0, 0, 0.018), (0.052, 0.060, 0.014), buckle)
    cyl(N, (0, y0 - 0.004, 0.012), (0, y0 + 0.014, 0.012), 0.030, buckle, n=12)


def seats():
    before = len(K.NODES[N])
    troop_seat()
    built = K.NODES[N][before:]
    del K.NODES[N][before:]
    for k, ((x, z), yaw) in enumerate(SEATS.values()):
        r, d = rot(yaw, 0, 0), v3((x, 0, z))
        if (r @ v3((0, 0, 1)))[0] * math.sin(math.radians(yaw)) < -0.5:
            r = r.T
        for p in built:
            K.NODES[N].append({**p, "p": [r @ v3(q) + d for q in p["p"]], "n": [r @ v3(q) for q in p["n"]], "bake": p["bake"] and k == 2})


def cabin():
    asm("ammo")
    can = part((78, 82, 62), [["ammo_can"]], s="metal", density=1.3, dirt=0.3)
    box(N, (0.0, FLOOR + 0.180, -0.280), (0.360, 0.360, 0.560), can, ch=0.014, skip=("-y",))
    for s in (1, -1):                                        # feed chutes, hung up short of the guns
        chute = part((92, 94, 94), [["chute"]], s="metal", density=1.4, dirt=0.2)
        path = [v3((s * a, b, c)) for a, b, c in ((0.100, FLOOR + 0.350, -0.480), (0.180, FLOOR + 0.480, -0.590), (0.520, FLOOR + 0.480, -0.690), (0.900, FLOOR + 0.440, -0.700), (1.060, FLOOR + 0.440, -0.680))]
        rings = []
        for i, p in enumerate(path):
            t = norm(path[min(i + 1, 4)] - path[max(i - 1, 0)])
            side = norm(np.cross((0, 0, 1), t))
            rings.append(section(p, (0, 0, 1), side, 0.100, 0.040, 0.010, 1))
        loft(N, rings, chute, smoothed=0.4)
    asm("ceiling")
    y = 2.560 - D
    for z in (0.35, -1.45, -2.60):
        box(N, (0, y - 0.022, z), (0.160, 0.044, 0.300), STRUCTP, faces={"-y": part((226, 222, 204), [["dome_light"]], s="paint", density=1.6, dirt=0)}, skip=("+y",))
    for s in (1, -1):
        pipe(N, [(s * 0.46, y - 0.030, 0.60), (s * 0.46, y - 0.030, -3.32)], 0.026, part((120, 123, 122), [["pipe_bands"]], s="metal", density=1.0, dirt=0.2), sides=9)
        pipe(N, [(s * 0.70, y - 0.030, 0.50), (s * 0.70, y - 0.030, -3.32)], 0.014, part((48, 50, 50), [["loom"]], s="rubber", density=0.9, dirt=0.1), sides=7)
        for z in (-0.05, -1.05, -2.35):
            box(N, (s * 0.56, y - 0.018, z), (0.340, 0.036, 0.034), STRUCTP, skip=("+y",))
        pipe(N, [(s * 1.02, 2.330, -1.10), (s * 1.02, 2.290, -1.13), (s * 1.02, 2.290, -2.95), (s * 1.02, 2.330, -2.98)], 0.013, part((198, 160, 44), s="paint", density=1.0, dirt=0.2), sides=7)
    asm("aft_wall")
    z = REAR + 0.004
    for s in (1, -1):
        box(N, (s * 0.66, 1.900, z + 0.075), (0.440, 0.500, 0.150), STRUCTP, ch=0.012, faces={"+z": part((74, 77, 78), [["edgebolts", 0.025, 0.08, 0.006]], s="metal", density=1.3, dirt=0.2)}, skip=("-z",))
        box(N, (s * 0.86, 1.260, z + 0.060), (0.260, 0.340, 0.120), part((84, 88, 66), [["bag"]], s="canvas", density=1.1, dirt=0.2), ch=0.03, skip=("-z",))
    cyl(N, (0.0, 1.040, z + 0.085), (0.0, 1.440, z + 0.085), 0.066, part((178, 40, 32), [["bands", 0.15]], s="paint", density=1.3, dirt=0.1), n=14)
    cyl(N, (0.0, 1.440, z + 0.085), (0.0, 1.520, z + 0.085), 0.024, BLACKP, n=8)
    for y_ in (1.12, 1.36):
        box(N, (0, y_, z + 0.050), (0.160, 0.026, 0.100), ALUP, skip=("-z",))
    net = part((64, 68, 54), s="canvas", density=0.8, dirt=0.1)
    for k in range(6):
        x = -0.36 + 0.144 * k
        pipe(N, [(x, 1.640, z + 0.020), (x, 2.140, z + 0.020)], 0.006, net, sides=4)
        pipe(N, [(-0.38, 1.66 + 0.092 * k, z + 0.022), (0.38, 1.66 + 0.092 * k, z + 0.022)], 0.006, net, sides=4)
    asm("side_boxes")
    for s in (1, -1):
        q = side_x(1.92, -0.88) - 0.045
        box(N, (s * q, 1.900, -0.885), (0.070, 0.220, 0.130), BLACKP, faces={"-x" if s > 0 else "+x": part((38, 38, 39), [["ics_plain"]], s="metal", density=2.0, dirt=0)})
        q = side_x(1.40, -3.24) - 0.050
        box(N, (s * q, 1.440, -3.215), (0.080, 0.260, 0.170), part((168, 38, 32), s="canvas", density=1.2, dirt=0.1), ch=0.012)


def build():
    SCREENS.clear()
    lining()
    floors()
    panel()
    consoles()
    overhead()
    bottles()
    crew_seat(1)
    crew_seat(-1)
    seats()
    cabin()
    return controls(), dict(SCREENS)

"""Cockpit of the Ka-52: quilted shell, panel with its screens, consoles, ejection seats, controls. Built by model_ka52.py."""
import math

import numpy as np

import ka52_shape as S
import truck_kit as T
from ka52_outer import BLACKP, DARKP, SEALP, STEELP, part, turned
from ka52_shape import FLOOR, X, Y, s_at, tube
from truck_kit import K, asm, band, box, cyl, disc, grown, loft, norm, pipe, rot, section, skin, v3

N = "interior"
D = 0.055
REAR, FRONT = 1.200, 3.470
SEAT_X = S.EYE[0]
QUILT, PANELC, BLACK = (46, 47, 49), (43, 45, 47), (34, 35, 37)
QUILTP = part(QUILT, [["quilt", 0.085]], s="canvas", density=0.9, dirt=0.1)
PLAINP, PANELP = part(QUILT, s="canvas", density=0.8, dirt=0.1), part(PANELC, s="metal", density=1.3, dirt=0.1)
P_LOW, P_TOP = (1.100, 2.640), (1.610, 2.780)
PN = norm(v3((0, P_TOP[1] - P_LOW[1], -(P_TOP[0] - P_LOW[0]))))
SCREENS = {}


def on_panel(x, y, lift=0.0):
    t = (y - P_LOW[0]) / (P_TOP[0] - P_LOW[0])
    return v3((x, y, P_LOW[1] + (P_TOP[1] - P_LOW[1]) * t)) + PN * lift


P_UP = norm(on_panel(0, 1.5) - on_panel(0, 1.2))
FRAME = np.column_stack([v3((-1, 0, 0)), P_UP, PN])


def live(name, c, w, h, uv=(0, 0, 1, 1)):
    r, u = FRAME[:, 0], FRAME[:, 1]
    SCREENS.setdefault(name, []).append({"at": [(c + r * a * w / 2 + u * b * h / 2).tolist() for a, b in ((-1, 1), (1, 1), (1, -1), (-1, -1))], "n": PN.tolist(), "uv": list(uv)})


def dial(name, x, y, uv, r=0.052):
    """Round live glass: a fan over its share of the layout."""
    c = on_panel(x, y)
    turned(N, c, PN, [(r + 0.010, 0.0), (r + 0.010, 0.012), (r, 0.014), (r, 0.004)], BLACKP, 18)
    a, b = np.linspace(0, 2 * math.pi, 25), FRAME
    pts = [c + PN * 0.006 + b[:, 0] * r * math.sin(t) + b[:, 1] * r * math.cos(t) for t in a]
    u = [((uv[0] + uv[2]) / 2 + (uv[2] - uv[0]) / 2 * math.sin(t), (uv[1] + uv[3]) / 2 - (uv[3] - uv[1]) / 2 * math.cos(t)) for t in a]
    SCREENS.setdefault(name, []).append({"fan": [p.tolist() for p in pts], "mid": (c + PN * 0.006).tolist(), "n": PN.tolist(), "uvs": u, "uvm": ((uv[0] + uv[2]) / 2, (uv[1] + uv[3]) / 2)})


def side_x(y, z, d=D):
    return float(tube(s_at(y, z), z, d)[0])


def shell():
    asm("lining")
    F = lambda z, s: tube(s, z, D)
    IN = lambda p: -S.out(p)
    foot = [Y(z, FLOOR - 0.06) for z in np.linspace(REAR, FRONT, 9)]
    holes = [grown(S.SCREEN, -0.018), grown(S.QUARTER, -0.018), grown(S.DOOR, -0.030)]
    skin(N, F, foot + [(FRONT, 0.0), (REAR, 0.0)], QUILTP, IN, holes=holes, us=[1.5, 1.9, 2.3, 2.6, 2.9, 3.1], vs=[S.G * k / 14 for k in range(1, 12)], uv=S.flat, mirror=N)
    asm("bulkhead")
    for z, spec, o in ((REAR + 0.004, QUILTP, 1), (FRONT - 0.020, PLAINP, -1)):
        half = [tuple(tube(q, z, D - 0.012)[:2]) for q in np.linspace(s_at(FLOOR - 0.05, z), 0.0, 22)]
        skin(N, lambda x, y: v3((x, y, z)), [(0.0, half[0][1])] + half, spec, (0, 0, o), mirror=N)
    asm("floor")
    zs = np.linspace(REAR, FRONT, 7)
    skin(N, lambda x, z: v3((x, FLOOR, z)), [(0.0, REAR)] + [(side_x(FLOOR, z, 0.03), z) for z in zs] + [(0.0, FRONT)], part((52, 54, 55), [["cockpit_tread"]], s="metal", density=0.8, dirt=0.5), (0, 1, 0), mirror=N)
    asm("roof_beam")
    a = [v3((0, S.sec(z)[0] - D - 0.018, z)) for z in (1.24, 1.60, 2.10, 2.50)]
    loft(N, [section(p, (1, 0, 0), (0, 1, 0), 0.170, 0.050, 0.014, 2) for p in a], part((40, 41, 43), s="metal", density=1.0, dirt=0.1), smoothed=0.5)
    # middle post of the windscreen, inside
    pts = [v3((0, S.sec(z)[0] - D - 0.006, z)) for z in (2.62, 2.90, 3.20, 3.36)]
    loft(N, [section(p, (1, 0, 0), (0, 1, 0), 0.070, 0.030, 0.010, 1) for p in pts], BLACKP, smoothed=0.5)
    c = v3((0, S.sec(2.30)[0] - D - 0.070, 2.30))
    box(N, c, (0.200, 0.060, 0.300), PANELP, r=rot(0, 10, 0), faces={"-y": part(PANELC, [K.switch(-0.06 + 0.030 * k, 0.05, 0.016) for k in range(5)] + [K.switch(-0.06 + 0.030 * k, -0.02, 0.016) for k in range(5)] + [K.lamp(-0.05 + 0.05 * k, -0.09, q, 0.009) for k, q in enumerate(((190, 60, 40), (214, 160, 50), (80, 170, 80)))], s="metal", density=2.4, dirt=0)}, ch=0.0)
    for s in (1, -1):                                          # red jettison grips by the beam
        cyl(N, c + (s * 0.055, -0.035, 0.12), c + (s * 0.055, -0.085, 0.12), 0.013, part((186, 40, 32), s="paint", density=1.6, dirt=0.1), n=10)


def panel():
    asm("panel")
    out = lambda y: side_x(y, float(on_panel(0, y)[2]), D - 0.015)
    half = [(0.0, P_LOW[0]), (0.70, P_LOW[0]), (out(1.18), 1.180), (out(1.40), 1.400), (min(0.93, out(1.56)), 1.560), (0.86, P_TOP[0]), (0.0, P_TOP[0])]
    skin(N, on_panel, half, part(PANELC, [["ka_panel"]], s="metal", density=2.2, dirt=0, noedge=True), PN, mirror=N)
    for name, x, y, w, h in (("pilot_outer", 0.610, 1.320, 0.240, 0.171), ("pilot_inner", 0.300, 1.375, 0.240, 0.171), ("cpg_inner", -0.300, 1.375, 0.240, 0.171), ("cpg_outer", -0.610, 1.320, 0.240, 0.171), ("cpg_strip", -0.800, 1.320, 0.074, 0.165)):
        thin = w < 0.1
        box(N, on_panel(x, y, 0.011), (w + (0.022 if thin else 0.052), h + 0.052, 0.022), BLACKP, r=FRAME, faces={"+z": part((30, 31, 33), [["mfd_keys", w, h]], s="metal", density=3.2, dirt=0)}, skip=("-z",))
        live(name, on_panel(x, y, 0.0232), w, h)
    dial("standby_pilot", 0.360, 1.545, (0.043, 0.043, 0.468, 0.957))
    dial("standby_pilot", 0.230, 1.545, (0.532, 0.043, 0.957, 0.957))
    dial("standby_cpg", -0.230, 1.545, (0.043, 0.043, 0.468, 0.957))
    dial("standby_cpg", -0.360, 1.545, (0.532, 0.043, 0.957, 0.957))
    dial("standby_outer", 0.800, 1.385, (0.085, 0.022, 0.915, 0.489), 0.044)
    dial("standby_outer", 0.800, 1.270, (0.085, 0.511, 0.915, 0.978), 0.044)
    dial("rotor", 0.0, 1.290, (0.081, 0.043, 0.919, 0.957), 0.056)
    keys = [K.keys(0, 0.018, 0.170, 0.100, 4, 5)]
    box(N, on_panel(0.0, 1.450, 0.009), (0.210, 0.160, 0.018), BLACKP, r=FRAME, faces={"+z": part((36, 38, 40), keys + [K.lamp(-0.06 + 0.04 * k, -0.058, q, 0.008) for k, q in enumerate(((190, 60, 40), (214, 160, 50), (80, 170, 80), (80, 170, 80)))], s="metal", density=2.6, dirt=0)}, skip=("-z",))
    asm("glareshield")
    zs = [2.700, 2.900, 3.100, 3.300, FRONT - 0.015]
    top = lambda x, z: 1.655 + 0.060 * (z - 2.70) / 0.6 - 0.050 * (abs(x) / 0.95) ** 4
    edge = [(min(0.955, side_x(top(0.8, z), z, D - 0.01)), z) for z in zs]
    cloth = part((38, 39, 41), s="rubber", density=0.9, dirt=0.2, noedge=True)
    skin(N, lambda x, z: v3((x, top(x, z), z)), [(0.0, zs[0])] + edge + [(0.0, zs[-1])], cloth, (0, 1, 0), us=[0.25, 0.5, 0.75], vs=zs[1:-1], mirror=N)
    lip = [v3((x, top(x, zs[0]), zs[0])) for x in np.linspace(0, edge[0][0], 7)]
    low = [p - (0, 0.045, -0.004) for p in lip]
    band(N, lip, low, cloth, mirror=N, out=(0, 0, -1))
    band(N, low, [p + (0, 0.0, 0.10) for p in low], DARKP, mirror=N, out=(0, -1, 0))
    asm("head_up")                                            # sight frame before the pilot
    c = v3((SEAT_X, top(SEAT_X, 2.82), 2.820))
    box(N, c + (0, 0.022, 0), (0.150, 0.050, 0.150), BLACKP, skip=("-y",))
    for s in (1, -1):
        pipe(N, [c + (s * 0.070, 0.03, -0.04), c + (s * 0.074, 0.150, 0.02), c + (s * 0.050, 0.168, 0.026)], 0.006, BLACKP, sides=5)
    pipe(N, [c + (0.050, 0.168, 0.026), c + (-0.050, 0.168, 0.026)], 0.006, BLACKP, sides=5)


def consoles():
    asm("console")
    prof = [(1.700, 1.010), (2.250, 1.040), (2.660, 1.180)]
    w = 0.105
    P = [(v3((w, y, z)), v3((-w, y, z))) for z, y in prof]
    for i, d in enumerate(("console_rear", "console_front")):
        (a, b), (c, e) = P[i], P[i + 1]
        L = float(np.linalg.norm(c - a))
        u = (c - a) / L
        nrm = np.cross(u, v3((1, 0, 0)))
        nrm = nrm if nrm[1] > 0 else -nrm
        skin(N, lambda x, t: v3((-x, a[1], a[2])) + u * t, [(-w, 0), (w, 0), (w, L), (-w, L)], part((44, 46, 48), [[d]], s="metal", density=2.6, dirt=0.1, noedge=True), nrm)
    for s in (1, -1):
        T.fan(N, [(s * w, y, z) for z, y in prof] + [(s * w, FLOOR, 2.660), (s * w, FLOOR, 1.700)], PANELP, (s, 0, 0))
    T.fan(N, [(w, FLOOR, 1.700), (w, 1.010, 1.700), (-w, 1.010, 1.700), (-w, FLOOR, 1.700)], PANELP, (0, 0, -1))
    asm("side_consoles")
    for s in (1, -1):
        x1 = lambda z: side_x(1.02, z, D - 0.02)
        for z0, z1 in ((1.62, 2.52),):
            m = (z0 + z1) / 2
            x0 = 0.735
            wide = x1(m) - x0
            box(N, (s * (x0 + wide / 2), 0.885, m), (wide, 0.230, z1 - z0), PANELP, skip=("-y",), faces={"+y": part((44, 46, 48), [["side_box"]], s="metal", density=2.4, dirt=0.1)})
        cyl(N, (s * 0.90, 1.00, 2.42), (s * 0.90, 1.055, 2.44), 0.026, part((150, 150, 144), s="metal", density=1.8, dirt=0.1), n=12)
        # oxygen hose and torch on the wall
        q = v3((s * (side_x(1.35, 1.42) - 0.03), 1.50, 1.42))
        pipe(N, [q, q + (-s * 0.03, -0.16, 0.05), q + (-s * 0.10, -0.32, 0.10), q + (-s * 0.17, -0.38, 0.20)], 0.015, part((62, 64, 66), [["hose"]], s="rubber", density=1.4, dirt=0.1), sides=7)
    asm("bottle")
    cyl(N, (0.0, 0.83, 1.46), (0.0, 1.15, 1.42), 0.052, part((178, 40, 32), [["extinguisher"]], s="paint", density=1.4, dirt=0.1), n=14)
    cyl(N, (0.0, 1.15, 1.42), (0.0, 1.21, 1.413), 0.020, BLACKP, n=8)


def seat(s):
    asm("seat_" + ("port" if s > 0 else "stbd"))
    x, y0 = s * SEAT_X, 1.170
    steel, green = part((56, 58, 60), s="metal", density=1.0, dirt=0.2), (92, 104, 66)
    web = lambda c: part(c, [["webbing"]], s="canvas", density=1.6, dirt=0.1)
    back = norm(v3((0, 1, -0.13)))
    f = np.cross((1, 0, 0), back)                              # towards the panel
    R = np.column_stack([v3((1, 0, 0)), back, f])
    root = v3((x, y0, 1.700))
    for e in (0.215, -0.215):                                  # twin rails up the bulkhead
        a = v3((x + e, FLOOR, 1.640))
        pipe(N, [a, a + (0, 0.35, -0.03), a + (0, 1.38, -0.165)], 0.024, steel, sides=8)
    box(N, (x, y0 - 0.190, 1.905), (0.400, 0.190, 0.440), steel, faces={"+z": part((56, 58, 60), [["corners", 0.022, 0.007]], s="metal", density=1.6, dirt=0.2)}, ch=0.022)
    box(N, (x, FLOOR + 0.105, 1.880), (0.300, 0.210, 0.340), part((44, 46, 48), s="metal", density=0.9, dirt=0.3), skip=("-y",))
    cush = lambda d: part(green, [[d]], s="canvas", density=1.7, dirt=0.15)
    rows = [(1.710, -0.050), (1.725, 0.0), (1.90, -0.012), (2.080, 0.004), (2.135, -0.012), (2.160, -0.060), (2.150, -0.095)]
    loft(N, [[v3((x + a, y0 + h - e, z)) for a, e in ((-0.192, 0.090), (-0.192, 0.018), (-0.176, 0.0), (0.0, 0.006), (0.176, 0.0), (0.192, 0.018), (0.192, 0.090))] for z, h in rows], cush("cushion_top"), closed=False, smoothed=0.3, out=lambda p: ((p[0] - x) * 4, 1, (p[2] - 1.92) * 1.2))
    box(N, root + back * 0.480 - f * 0.105, (0.420, 0.980, 0.090), steel, r=R, ch=0.022)
    rows = [(0.02, -0.045), (0.04, 0.0), (0.30, 0.012), (0.52, -0.004), (0.70, 0.0), (0.725, -0.045)]
    loft(N, [[root + back * h + v3((a, 0, 0)) + f * (e + k) for a, k in ((-0.195, -0.055), (-0.195, -0.018), (-0.176, 0.0), (0.0, -0.008), (0.176, 0.0), (0.195, -0.018), (0.195, -0.055))] for h, e in rows], cush("cushion_back"), closed=False, smoothed=0.3, out=lambda p: ((p[0] - x) * 4, 0, 1))
    h = root + back * 0.880
    loft(N, [section(h + f * q, (1, 0, 0), back, w, t, 0.045, 3) for q, w, t in ((-0.055, 0.34, 0.26), (0.000, 0.34, 0.26), (0.018, 0.29, 0.21))], part((66, 58, 48), [["cushion"]], s="canvas", density=1.6, dirt=0.1), smoothed=0.4)
    for e in (0.200, -0.200):
        box(N, h + v3((e, -0.02, 0)) + f * 0.020, (0.030, 0.240, 0.150), steel, r=R)
    red, navy = part((190, 44, 34), s="paint", density=1.8, dirt=0.1), web((44, 50, 72))
    for e in (0.085, -0.085):                                  # shoulder and lap straps
        q = [root + back * a + v3((e * k, 0, 0)) + f * b for a, k, b in ((0.735, 1.0, 0.012), (0.50, 0.95, 0.020), (0.22, 0.75, 0.026), (0.045, 0.45, 0.032))]
        band(N, [p - (0.023, 0, 0) for p in q], [p + (0.023, 0, 0) for p in q], navy, out=f)
        box(N, q[1] + f * 0.008, (0.056, 0.044, 0.014), red, r=R)
        z = [(e * 2.2, 0.018, 1.790), (e * 1.5, 0.014, 1.860), (e * 0.45, 0.012, 1.900)]
        band(N, [(x + a, y0 + b, c) for a, b, c in z], [(x + a, y0 + b, c + 0.046) for a, b, c in z], navy, out=(0, 1, 0))
    c = v3((x, y0 + 0.012, 1.925))
    cyl(N, c, c + (0, 0.020, 0), 0.034, STEELP, n=12, cap1=part((180, 44, 36), [["radial", 0, 0, 0.026, 4]], s="metal", density=2.4, dirt=0))
    loop = [(x + a, y0 + b, 2.150 + d) for a, b, d in ((0.055, -0.040, 0.010), (0.055, 0.055, 0.030), (0.0, 0.078, 0.034), (-0.055, 0.055, 0.030), (-0.055, -0.040, 0.010))]
    pipe(N, loop, 0.011, red, sides=7)                         # ejection handle


def controls():
    piv = {}
    asm("sticks")
    gripp = part((36, 37, 39), [["grip"]], s="rubber", density=2.0, dirt=0)
    for s, name in ((1, "stick"), (-1, "stick_2")):
        b = v3((s * SEAT_X, FLOOR + 0.040, 2.420))
        piv[name] = b.tolist()
        turned(N, b, (0, 1, 0), [(0.105, -0.040), (0.105, -0.010), (0.085, 0.0), (0.080, 0.020), (0.090, 0.030), (0.066, 0.045), (0.074, 0.055), (0.050, 0.070), (0.056, 0.080), (0.020, 0.095)], part((38, 39, 41), s="rubber", density=1.4, dirt=0.1), 18)
        pipe(name, [b + (0, 0.06, 0), b + (0, 0.300, 0.030), b + (0, 0.420, -0.010), b + (0, 0.480, -0.045)], 0.015, part((60, 62, 64), s="metal", density=1.4, dirt=0.1), sides=8)
        g = b + (0, 0.480, -0.045)
        loft(name, [section(g + (0, h, dz), (1, 0, 0), (0, 0, 1), w, e, 0.015, 2) for h, dz, w, e in ((-0.01, 0, 0.038, 0.044), (0.05, -0.003, 0.034, 0.044), (0.11, -0.006, 0.040, 0.048), (0.145, -0.004, 0.058, 0.052), (0.165, 0.0, 0.046, 0.038))], gripp, smoothed=0.5)
        for dx, c in ((-0.014, (176, 40, 32)), (0.014, (70, 72, 72))):
            cyl(name, g + (dx, 0.140, -0.028), g + (dx, 0.146, -0.040), 0.007, part(c, s="paint", density=2.0, dirt=0), n=8, cap0=False)
    asm("collectives")
    for x, name in ((SEAT_X + 0.245, "collective"), (-SEAT_X + 0.245, "collective_2")):
        b = v3((x, 0.930, 1.780))
        piv[name] = b.tolist()
        box(N, (x, (FLOOR + 0.95) / 2, 1.780), (0.060, 0.95 - FLOOR, 0.110), PANELP, skip=("-y",))
        e = b + (0, 0.210, 0.340)
        pipe(name, [b, b + (0, 0.050, 0.110), e], 0.018, part((60, 62, 64), s="metal", density=1.3, dirt=0.1), sides=8)
        d = norm(v3((0, 0.21, 0.23)))
        cyl(name, e - d * 0.01, e + d * 0.110, 0.025, gripp, n=12)
        box(name, e + d * 0.135, (0.070, 0.056, 0.052), part((36, 37, 39), s="metal", density=1.4, dirt=0), r=np.column_stack([v3((1, 0, 0)), norm(np.cross(d, (1, 0, 0))), d]), faces={"+z": part((36, 37, 39), [["thrust_head"]], s="metal", density=3.4, dirt=0)})
    asm("pedals")
    for name, o in (("pedal_l", 0.110), ("pedal_r", -0.110)):
        c = v3((0.0, 1.080, 3.000))
        piv[name] = c.tolist()
        for s in (1, -1):
            x = s * SEAT_X + o
            pipe(name, [(x, 1.080, 3.000), (x, 0.940, 3.010), (x, 0.880, 2.985)], 0.012, part((70, 72, 74), s="metal", density=1.0, dirt=0.1), sides=6)
            box(name, (x, 0.880, 2.972), (0.110, 0.150, 0.016), part((54, 56, 58), s="metal", density=1.2, dirt=0.1), r=rot(0, -24, 0), faces={"-z": part((54, 56, 58), [["pedal"]], s="metal", density=2.2, dirt=0.2)})
    for s in (1, -1):
        cyl(N, (s * SEAT_X - 0.18, 1.080, 3.000), (s * SEAT_X + 0.18, 1.080, 3.000), 0.014, STEELP, n=8)
    return piv


def build():
    SCREENS.clear()
    shell()
    panel()
    consoles()
    seat(1)
    seat(-1)
    return controls(), dict(SCREENS)

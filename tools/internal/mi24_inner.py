"""Inside of the Mi-24: pilot's and gunner's cockpits, troop cabin, controls. Built by model_mi24.py."""
import math

import numpy as np

import ka52_inner as I5
import ka52_shape as S5
import mi24_shape as S
import truck_kit as T
from mi24_outer import BLACKP, CHROMEP, DARKP, SEALP, STEELP, at_
from mi24_shape import CABIN, CABIN_FLOOR, GUNNER, GUNNER_FLOOR, PILOT, PILOT_FLOOR, TROOP, X, Y, half_grown, s_at, side_x, tube
from truck_kit import K, asm, band, box, cyl, disc, grown, loft, norm, pipe, rot, section, skin, v3
from ural_outer import part, turned

N, D = "interior", 0.055
TEAL, CABINC, BLACK = (52, 134, 138), (138, 160, 170), (34, 35, 37)
QUILTP = part((46, 47, 49), [["quilt", 0.085]], s="canvas", density=0.8, dirt=0.1)
TEALP, CABINP = part(TEAL, s="metal", density=1.0, dirt=0.15), part(CABINC, s="paint", density=0.8, dirt=0.4)
BLACKM = part(BLACK, s="metal", density=1.1, dirt=0.1)
OLIVEP, REDP = part((74, 82, 62), [["webbing"]], s="canvas", density=1.2, dirt=0.3), part((178, 40, 32), s="paint", density=1.4, dirt=0.1)
IN = lambda p: -S.out(p)
F = lambda z, s: tube(s, z, D)
FM = lambda z, s: T.flip_x(tube(s, z, D))
SCREENS = {}


def lining(z0, z1, floor, spec, zs, port, starboard=None, notch=None):
    """Inner skin of a compartment, from the roof to below its floor. starboard None: a mirror of the port side."""
    foot = [Y(z, floor - 0.055) for z in np.linspace(z1, z0, 9)]
    top = [(z0, 0.0)] + (half_grown(notch, -0.017)[::-1] if notch else []) + [(z1, 0.0)]
    for f, holes, m in ((F, port, None if starboard is not None else N), (FM, starboard, None)):
        if holes is not None:
            skin(N, f, top + foot, spec, IN, holes=holes, us=zs, vs=[S.G * k / 14 for k in range(1, 12)], uv=S.flat, mirror=m)


def bulkhead(z, floor, spec, facing):
    half = [tuple(tube(q, z, D - 0.012)[:2]) for q in np.linspace(s_at(floor - 0.05, z), 0.0, 24)]
    skin(N, lambda x, y: v3((x, y, z)), [(0.0, half[0][1])] + half, spec, (0, 0, facing), mirror=N)


def floor(z0, z1, y, spec):
    zs = np.linspace(z0, z1, 7)
    skin(N, lambda x, z: v3((x, y, z)), [(0.0, z0)] + [(side_x(y, z, 0.030), z) for z in zs] + [(0.0, z1)], spec, (0, 1, 0), mirror=N)


def shells():
    asm("cockpit_lining")
    lining(2.462, 4.000, PILOT_FLOOR, QUILTP, [2.8, 3.1, 3.4, 3.7], [grown(S.PANE_P, -0.017)], [grown(S.DOOR_P, -0.030)], S.FRONT_P)
    quarter, side = S.shrunk(S.QUARTER_G, 0.85), grown(S.PANE_G, -0.017)
    lining(4.050, 5.530, GUNNER_FLOOR, QUILTP, [4.3, 4.6, 4.9, 5.2], [quarter, grown(S.HATCH_G, -0.030)], [quarter, side], S.FRONT_G)
    asm("cockpit_bulkheads")
    plain = part((46, 47, 49), s="canvas", density=0.7, dirt=0.1)
    bulkhead(2.466, PILOT_FLOOR, QUILTP, 1)
    bulkhead(3.985, PILOT_FLOOR, plain, -1)
    bulkhead(4.056, GUNNER_FLOOR, QUILTP, 1)
    bulkhead(5.520, GUNNER_FLOOR, plain, -1)
    asm("cockpit_floors")
    tread = part((52, 56, 58), [["cockpit_tread"]], s="metal", density=0.8, dirt=0.5)
    floor(2.462, 3.990, PILOT_FLOOR, tread)
    floor(4.050, 5.525, GUNNER_FLOOR, tread)


# ------------------------------------------------------------------ pilot

P_LOW, P_TOP = (1.690, 3.850), (2.205, 3.890)
PN = norm(v3((0, P_TOP[1] - P_LOW[1], -(P_TOP[0] - P_LOW[0]))))


def on_panel(x, y, lift=0.0):
    t = (y - P_LOW[0]) / (P_TOP[0] - P_LOW[0])
    return v3((x, y, P_LOW[1] + (P_TOP[1] - P_LOW[1]) * t)) + PN * lift


FRAME = np.column_stack([v3((-1, 0, 0)), norm(on_panel(0, 2) - on_panel(0, 1.7)), PN])
# old panel: centre x, y, radius, share of the layout
DIALS = [(0.063, 1.843, 0.0425, (0.344, 0.088, 0.510, 0.383)), (-0.033, 1.769, 0.032, (0.552, 0.389, 0.677, 0.611)), (0.236, 1.862, 0.040, (0.010, 0.032, 0.167, 0.308)), (0.148, 1.857, 0.032, (0.198, 0.078, 0.323, 0.299)),
         (-0.027, 1.851, 0.032, (0.542, 0.097, 0.667, 0.318)), (0.233, 1.764, 0.032, (0.031, 0.408, 0.156, 0.629)), (0.148, 1.758, 0.032, (0.198, 0.427, 0.323, 0.648)), (0.060, 1.734, 0.0325, (0.368, 0.509, 0.496, 0.736)),
         (0.233, 1.668, 0.032, (0.031, 0.748, 0.156, 0.969)), (0.140, 1.668, 0.0345, (0.208, 0.739, 0.344, 0.978)), (-0.011, 1.671, 0.032, (0.510, 0.738, 0.635, 0.960)), (-0.094, 1.681, 0.0385, (0.659, 0.679, 0.809, 0.944)),
         (-0.189, 1.687, 0.0345, (0.854, 0.673, 0.990, 0.912))]
SCALE, MIDDLE = 1.40, (0.020, 1.765, 1.925)
_px, _py = lambda x: (x - MIDDLE[0]) * SCALE, lambda y: MIDDLE[2] + (y - MIDDLE[1]) * SCALE


def dial(name, c, n, axes, r, uv):
    """Round live glass in a black bezel: a fan over its share of the layout."""
    turned(N, c, n, [(r + 0.008, 0.0), (r + 0.008, 0.012), (r, 0.014), (r, 0.004)], BLACKP, 18)
    a, m = np.linspace(0, 2 * math.pi, 25), c + n * 0.006
    pts = [m + axes[:, 0] * r * math.sin(t) + axes[:, 1] * r * math.cos(t) for t in a]
    u = [((uv[0] + uv[2]) / 2 + (uv[2] - uv[0]) / 2 * math.sin(t), (uv[1] + uv[3]) / 2 - (uv[3] - uv[1]) / 2 * math.cos(t)) for t in a]
    SCREENS.setdefault(name, []).append({"fan": [p.tolist() for p in pts], "mid": m.tolist(), "n": n.tolist(), "uvs": u, "uvm": ((uv[0] + uv[2]) / 2, (uv[1] + uv[3]) / 2)})


def live(name, c, axes, w, h):
    SCREENS.setdefault(name, []).append({"at": [(c + axes[:, 0] * a * w / 2 + axes[:, 1] * b * h / 2).tolist() for a, b in ((-1, 1), (1, 1), (1, -1), (-1, -1))], "n": axes[:, 2].tolist(), "uv": [0, 0, 1, 1]})


def switchbox(c, size, r, face, deco, spec=None):
    """Black control box in a teal console."""
    box(N, c, size, spec or BLACKM, r=r, faces={face: part((38, 40, 42), [deco], s="metal", density=2.4, dirt=0.05)})


def pilot():
    asm("pilot_panel")
    edge = lambda y: side_x(y, float(on_panel(0, y)[2]), D - 0.012)
    half = [(0.0, P_LOW[0]), (0.50, P_LOW[0])] + [(edge(y) - 0.004, y) for y in np.linspace(1.82, P_TOP[0], 7)] + [(0.0, P_TOP[0])]
    skin(N, on_panel, half, part(TEAL, [["mi_panel"]], s="metal", density=2.2, dirt=0.05, noedge=True), PN, mirror=N)
    for x, y, r, uv in DIALS:
        dial("gauges_pilot", on_panel(_px(x), _py(y)), PN, FRAME, r * SCALE, uv)
    mx, my, w, h = _px(-0.184), _py(1.847), 0.290, 0.214
    box(N, on_panel(mx, my, 0.020), (w + 0.026, h + 0.026, 0.040), TEALP, r=FRAME, faces={"+z": part((30, 31, 33), [["map_frame", w, h]], s="metal", density=2.4, dirt=0)}, skip=("-z",))
    live("map", on_panel(mx, my, 0.0412), FRAME, w, h)
    asm("pilot_coaming")
    zs = [3.700, 3.800, 3.900, 3.980]
    top = lambda x, z: 2.262 + 0.09 * (z - 3.70) / 0.28 - 0.085 * (abs(x) / 0.45) ** 2.2
    cloth = part((38, 39, 41), s="rubber", density=0.9, dirt=0.2, noedge=True)
    rim_ = []
    for z in zs:
        x = 0.45
        for _ in range(12):
            x = (x + min(0.50, side_x(top(x, z), z, D + 0.006))) / 2
        rim_.append((x, z))
    skin(N, lambda x, z: v3((x, top(x, z), z)), [(0.0, zs[0])] + rim_ + [(0.0, zs[-1])], cloth, (0, 1, 0), us=[0.12, 0.24, 0.36], vs=zs[1:-1], mirror=N)
    lip = [v3((x, top(x, zs[0]), zs[0])) for x in np.linspace(0, rim_[0][0], 9)]
    low = [p - (0, 0.035, -0.004) for p in lip]
    band(N, lip, low, cloth, mirror=N, out=(0, 0, -1))
    band(N, low, [p + (0, 0.0, 0.18) for p in low], DARKP, mirror=N, out=(0, -1, 0))
    asm("pilot_sight")
    c = v3((0.0, 2.262, 3.800))
    box(N, c + (0, 0.030, 0), (0.110, 0.070, 0.130), BLACKM)
    cyl(N, c + (0, 0.060, -0.02), c + (0, 0.095, -0.02), 0.030, BLACKP, n=14, cap1=part((60, 84, 92), [["glint"]], s="glass", density=2.4, dirt=0.05))
    # pedestal under the panel
    asm("pilot_pedestal")
    box(N, (0, 1.560, 3.885), (0.330, 0.250, 0.150), TEALP, r=rot(0, -10, 0), faces={"-z": part((38, 40, 42), [["armament_panel"]], s="metal", density=2.4, dirt=0.05)})
    box(N, (0, 1.290, 3.930), (0.260, 0.300, 0.080), TEALP, skip=("-y",))
    asm("pilot_consoles")
    for s, y in ((1, 1.690), (-1, 1.560)):
        x0 = 0.440
        prof = lambda z: side_x(y, z, D - 0.02)
        for z0, z1, deco in ((2.560, 3.080, "mi_console_a"), (3.090, 3.640, "mi_console_b")):
            m = (z0 + z1) / 2
            w = min(prof(z0), prof(z1)) - x0
            box(N, (s * (x0 + w / 2), y - 0.130, m), (w, 0.260, z1 - z0), TEALP, skip=("-y",), faces={"+y": part(TEAL, [[deco]], s="metal", density=2.4, dirt=0.05)})
        T.fan(N, [(s * x0, PILOT_FLOOR, 2.560), (s * x0, y - 0.24, 2.560), (s * x0, y - 0.24, 3.640), (s * x0, PILOT_FLOOR, 3.640)], TEALP, (-s, 0, 0))
        T.fan(N, [(s * x0, PILOT_FLOOR, 3.640), (s * x0, y - 0.24, 3.640), (s * prof(3.64), y - 0.24, 3.640), (s * side_x(PILOT_FLOOR, 3.64, 0.04), PILOT_FLOOR, 3.640)], TEALP, (0, 0, 1))
    # upright switch panel on the port wall, over the console
    c = v3((side_x(1.92, 3.61, 0.075) - 0.030, 1.810, 3.400))
    box(N, c, (0.030, 0.200, 0.420), TEALP, r=rot(0, 0, 8), faces={"-x": part(TEAL, [["mi_wall"]], s="metal", density=2.4, dirt=0.05)})
    asm("pilot_fan")
    fan((0.40, 2.330, 3.690))
    asm("pilot_hose")
    q = v3((side_x(1.95, 2.60) - 0.03, 1.95, 2.600))
    pipe(N, [q, q + (-0.03, -0.12, 0.03), q + (-0.10, -0.26, 0.06), q + (-0.20, -0.30, 0.10)], 0.015, part((62, 64, 66), [["hose"]], s="rubber", density=1.4, dirt=0.1), sides=7)


def fan(c):
    """Rubber-bladed cooling fan on a stalk."""
    c = v3(c)
    pipe(N, [c + (0, -0.10, 0.03), c + (0, -0.03, 0.03), c], 0.008, STEELP, sides=6)
    cyl(N, c - (0, 0, 0.02), c + (0, 0, 0.045), 0.024, BLACKM, n=12)
    for k in range(3):
        a = 2 * math.pi * k / 3 + 0.4
        o, t = v3((math.cos(a), math.sin(a), 0)), v3((-math.sin(a), math.cos(a), 0))
        for f in (1, -1):
            T.fan(N, [c + o * 0.018 - (0, 0, 0.022), c + o * 0.045 + t * 0.030 - (0, 0, 0.030), c + o * 0.082 + t * 0.020 - (0, 0, 0.028), c + o * 0.082 - t * 0.020 - (0, 0, 0.018), c + o * 0.045 - t * 0.026 - (0, 0, 0.014)], part((52, 40, 36), s="rubber", density=1.0, dirt=0), (0, 0, f))


def seat(eye, bake=True):
    """The Ka-52's seat without its ejection handle."""
    before = len(K.NODES.get(N, []))
    if bake:
        I5.seat(1)
        new = K.NODES[N][before:]
        last = new[-1]["c"]
        K.NODES[N][before:] = [p for p in new if p["c"] != last]
        d = v3(eye) - S5.EYE
        for p in K.NODES[N][before:]:
            p["p"] = [q + d for q in p["p"]]
        seat.first = (before, len(K.NODES[N]), v3(eye))
    else:
        a, b, e = seat.first
        for p in K.NODES[N][a:b]:
            K.NODES[N].append({**p, "p": [q + v3(eye) - e for q in p["p"]], "bake": False})


# ------------------------------------------------------------------ gunner

GP = norm(v3((0, 0.42, -1)))
G_AXES = np.column_stack([v3((-1, 0, 0)), norm(np.cross(GP, v3((-1, 0, 0)))), GP])


def gunner():
    asm("gunner_desk")
    c = v3((0.0, 1.400, 5.080))
    box(N, c - GP * 0.060, (0.460, 0.230, 0.120), TEALP, r=G_AXES, faces={"+z": part((36, 38, 40), [["map_frame", 0.400, 0.158]], s="metal", density=2.4, dirt=0.05)})
    live("operator", c + GP * 0.0012, G_AXES, 0.400, 0.158)
    box(N, (0, 1.060, 5.230), (0.340, 0.560, 0.180), BLACKM, skip=("-y",))
    for s in (1, -1):                                          # wing boxes round the desk
        w = side_x(1.36, 5.20, 0.075) - 0.245
        box(N, (s * (0.245 + w / 2), 1.290, 5.045), (w, 0.160, 0.240), TEALP, r=rot(0, -22, 0), faces={"-z": part(TEAL, [["mi_wall"]], s="metal", density=2.4, dirt=0.05)})
    asm("gunner_sight")                                       # sight head with its eyepiece, to starboard
    c = v3((-0.330, 1.440, 4.930))
    grey = part((150, 154, 152), [["corners", 0.020, 0.006]], s="metal", density=1.6, dirt=0.15)
    box(N, c + (0, 0.050, 0), (0.120, 0.150, 0.130), grey)
    box(N, c + (0, 0.165, 0.005), (0.080, 0.090, 0.100), grey)
    cyl(N, c + (0, 0.185, -0.02), c + (0, 0.225, -0.110), 0.026, grey, n=12)
    cyl(N, c + (0, 0.225, -0.110), c + (0, 0.238, -0.140), 0.036, BLACKP, n=14, r1=0.040, cap1=part((60, 84, 92), [["glint"]], s="glass", density=2.4, dirt=0.05))
    asm("gunner_handles")
    grip = part((84, 48, 38), [["grip"]], s="rubber", density=1.8, dirt=0.05)
    box(N, (0, 1.235, 4.985), (0.200, 0.070, 0.100), grey)
    for s in (1, -1):
        pipe(N, [(s * 0.09, 1.235, 4.985), (s * 0.150, 1.235, 4.975)], 0.013, STEELP, sides=7)
        loft(N, [section((s * 0.150, 1.235 + h, 4.975 - 0.10 * h), (1, 0, 0), (0, 0, 1), a, b, 0.013, 2) for h, a, b in ((-0.055, 0.034, 0.040), (0.0, 0.030, 0.038), (0.060, 0.036, 0.044), (0.085, 0.028, 0.034))], grip, smoothed=0.5)
    asm("gunner_consoles")
    for s, decos in ((1, ("mi_console_b", "mi_console_a")), (-1, ("side_box", "mi_console_a"))):
        x0, y = 0.330, 1.300
        for (z0, z1), deco in zip(((4.140, 4.480), (4.490, 4.880)), decos):
            m = (z0 + z1) / 2
            w = side_x(y, m, D - 0.02) - x0
            box(N, (s * (x0 + w / 2), y - 0.110, m), (w, 0.220, z1 - z0), BLACKM, skip=("-y",), faces={"+y": part((40, 42, 44), [[deco]], s="metal", density=2.4, dirt=0.05)})
        T.fan(N, [(s * x0, GUNNER_FLOOR, 4.140), (s * x0, y - 0.20, 4.140), (s * x0, y - 0.20, 4.880), (s * x0, GUNNER_FLOOR, 4.880)], BLACKM, (-s, 0, 0))
        T.fan(N, [(s * x0, GUNNER_FLOOR, 4.880), (s * x0, y - 0.20, 4.880), (s * side_x(y - 0.2, 4.88, 0.04), y - 0.20, 4.880), (s * side_x(GUNNER_FLOOR, 4.88, 0.04), GUNNER_FLOOR, 4.880)], BLACKM, (0, 0, 1))
        box(N, (s * 0.120, GUNNER_FLOOR + 0.045, 5.020), (0.120, 0.090, 0.180), BLACKM, r=rot(0, -18, 0), skip=("-y",))
    asm("gunner_duct")                                        # heating duct along the starboard sill
    pts = [T.flip_x(tube(s_at(1.462, z), z, 0.090)) for z in (4.10, 4.35, 4.60, 4.85, 5.10)]
    pipe(N, pts, 0.030, part((62, 128, 112), [["hose"]], s="canvas", density=1.2, dirt=0.2), sides=9)
    asm("gunner_fan")
    fan((0.270, 1.760, 5.150))


# ------------------------------------------------------------------ cabin

def cabin():
    asm("cabin_lining")
    z0, z1 = CABIN
    wall = part(CABINC, [["cabin_wall"]], s="paint", density=0.8, dirt=0.45, noedge=True)
    holes = [grown(w, -0.017) for w in S.WINDOWS] + [grown(S.DOOR_C, -0.026)]
    lining(z0, z1 - 0.012, CABIN_FLOOR, wall, [-0.5, 0.0, 0.5, 1.0, 1.5, 1.95], holes)
    asm("cabin_bulkheads")
    ribs = part(CABINC, [["cabin_bulkhead"]], s="paint", density=0.9, dirt=0.4)
    bulkhead(z1 - 0.016, CABIN_FLOOR, ribs, -1)
    bulkhead(z0 + 0.004, CABIN_FLOOR, ribs, 1)
    asm("cabin_floor")
    floor(z0, z1 - 0.012, CABIN_FLOOR, part((108, 126, 132), [["cabin_floor"]], s="metal", density=0.8, dirt=0.8))
    asm("cabin_roof")
    y = lambda z: S.sec(z)[0] - D
    for x in (0.0,):
        box(N, (x, y(0.4) - 0.024, 0.55), (0.260, 0.046, 2.60), CABINP, skip=("+y",), faces={"-y": part((112, 132, 142), [["duct_holes"]], s="paint", density=1.0, dirt=0.3)})
    for z in (1.60, 0.42, -0.72):
        turned(N, (0.36, 0, z), (0, -1, 0), [(0.062, -y(z) - 0.03), (0.062, -y(z) + 0.014), (0.050, -y(z) + 0.024)], BLACKM, 14)
        disc(N, (0.36, y(z) - 0.020, z), (0, -1, 0), 0.051, part((222, 222, 204), [["glint"]], s="glass", density=2.0, dirt=0.1), 14)

    def side(n):
        asm("cabin_rails")
        rail = [v3((side_x(2.52, z) - 0.060, 2.500, z)) for z in (-0.88, 0.30, 1.70, 2.22)]
        pipe(n, rail, 0.013, STEELP, sides=7)
        for z in (-0.82, 0.24, 1.76, 2.18):
            p = v3((side_x(2.52, z), 2.500, z))
            pipe(n, [p + (0.01, 0.01, 0), p - (0.062, 0, 0)], 0.009, STEELP, sides=6)
        asm("cabin_sills")
        band(n, at_(S.DOOR_C, 0.0665), at_(grown(S.DOOR_C, 0.030), 0.0625), part((112, 132, 142), s="paint", density=0.9, dirt=0.4), None, True, out=IN)
        for z in (1.980, 0.020):                              # gun rest under each fixed window
            p = v3((side_x(1.800, z), 1.800, z))
            box(n, p - (0.020, 0, 0), (0.050, 0.030, 0.180), BLACKM)
            cyl(n, p - (0.035, 0.010, 0), p + (-0.035, 0.050, 0), 0.013, STEELP, n=8)
        for z in (1.980, 0.020):                              # window frames
            w = S.window(z)
            band(n, at_(grown(w, -0.017), 0.0665), at_(grown(w, 0.018), 0.0665), BLACKP, None, True, out=IN)
    T.both(side, N)
    asm("cabin_kit")
    p = v3((0.640, 1.30, CABIN[0] + 0.075))
    cyl(N, p, p + (0, 0.34, 0), 0.058, part((178, 40, 32), [["extinguisher"]], s="paint", density=1.4, dirt=0.1), n=14)
    cyl(N, p + (0, 0.34, 0), p + (0, 0.40, 0), 0.020, BLACKP, n=8)
    box(N, (-0.560, 1.62, CABIN[0] + 0.060), (0.300, 0.220, 0.110), part((86, 98, 74), s="paint", density=1.0, dirt=0.3), faces={"+z": part((86, 98, 74), [["first_aid"]], s="paint", density=1.4, dirt=0.2)})
    for k, (x, c) in enumerate(((-0.20, (196, 160, 60)), (-0.12, (150, 156, 152)), (-0.05, (150, 156, 152)), (0.40, (176, 60, 40)))):
        pipe(N, [(x, CABIN_FLOOR + 0.01, CABIN[0] + 0.030), (x, 1.70 + 0.06 * k, CABIN[0] + 0.030), (x + 0.10, 1.95 + 0.05 * k, CABIN[0] + 0.030), (x + 0.10, 2.66, CABIN[0] + 0.030)], 0.012, part(c, s="paint", density=1.2, dirt=0.2), sides=6)
    # oxygen set on the forward wall
    for x in (0.30, 0.42):
        cyl(N, (x, 1.20, CABIN[1] - 0.10), (x, 1.66, CABIN[1] - 0.10), 0.050, part((76, 116, 150), [["tube_bands"]], s="paint", density=1.2, dirt=0.2), n=12)
    box(N, (-0.42, 1.56, CABIN[1] - 0.070), (0.340, 0.260, 0.100), BLACKM, faces={"-z": part((38, 40, 42), [["side_box"]], s="metal", density=2.0, dirt=0.1)})
    bench()


def bench():
    asm("bench")
    y0, z0, z1 = TROOP[0][1] - 0.920, -0.740, 0.980
    steel = part((92, 98, 98), s="metal", density=0.9, dirt=0.3)
    for z in (z0, (z0 + z1) / 2, z1):
        for s in (1, -1):
            pipe(N, [(s * 0.030, 2.120, z), (s * 0.034, y0 - 0.05, z), (s * 0.300, y0 - 0.055, z), (s * 0.390, y0 - 0.060, z)], 0.015, steel, sides=7)
            pipe(N, [(s * 0.370, y0 - 0.060, z), (s * 0.190, CABIN_FLOOR + 0.010, z)], 0.015, steel, sides=7)
            box(N, (s * 0.190, CABIN_FLOOR + 0.007, z), (0.090, 0.014, 0.090), steel, skip=("-y",))
    for s in (1, -1):
        pipe(N, [(s * 0.390, y0 - 0.060, z0 - 0.02), (s * 0.390, y0 - 0.060, z1 + 0.02)], 0.015, steel, sides=7)
        pipe(N, [(s * 0.030, 2.120, z0 - 0.02), (s * 0.030, 2.120, z1 + 0.02)], 0.015, steel, sides=7)

    def side(n):
        cloth = lambda d: part((92, 100, 74), [[d]], s="canvas", density=1.3, dirt=0.3)
        for z in (TROOP[0][2], TROOP[2][2], TROOP[4][2]):
            a, b = z - 0.255, z + 0.255
            rows = [(0.048, -0.010), (0.075, 0.0), (0.230, -0.012), (0.380, 0.0), (0.412, -0.030), (0.412, -0.070)]
            loft(n, [[v3((x, y0 + h, q)) for q in (a, a + 0.02, z, b - 0.02, b)] for x, h in rows], cloth("bench_seat"), closed=False, smoothed=0.3, out=(0.5, 1, 0))
            loft(n, [[v3((x, y0 + h, q)) for q in (a + 0.01, a + 0.03, z, b - 0.03, b - 0.01)] for x, h in ((0.040, 0.02), (0.066, 0.05), (0.058, 0.42), (0.064, 0.80), (0.036, 0.835))], cloth("bench_back"), closed=False, smoothed=0.3, out=(1, 0.2, 0))
            for e in (0.105, -0.105):
                q = [(0.074, 0.72, 0.9), (0.070, 0.42, 1.0), (0.090, 0.10, 1.3), (0.150, 0.012, 1.5)]
                band(n, [(x, y0 + h, z + e * k - 0.020) for x, h, k in q], [(x, y0 + h, z + e * k + 0.020) for x, h, k in q], OLIVEP, out=(1, 0.4, 0))
            box(n, (0.215, y0 + 0.004, z), (0.040, 0.016, 0.060), STEELP)
    T.both(side, N)
    for s in (1, -1):                                          # end panels
        z = z1 + 0.012 if s > 0 else z0 - 0.012
        T.fan(N, [(0.040, y0, z), (0.040, 2.110, z), (-0.040, 2.110, z), (-0.040, y0, z)], steel, (0, 0, s))


# ------------------------------------------------------------------ controls

def controls():
    piv = {}
    x, _, z = PILOT
    asm("stick")
    black, gripp = part((40, 42, 44), s="metal", density=1.2, dirt=0.1), part((36, 37, 39), [["grip"]], s="rubber", density=2.0, dirt=0)
    b = v3((x, PILOT_FLOOR + 0.030, z + 0.500))
    piv["stick"] = b.tolist()
    turned(N, b, (0, 1, 0), [(0.100, -0.030), (0.100, 0.0), (0.082, 0.012), (0.086, 0.024), (0.062, 0.040), (0.066, 0.052), (0.020, 0.075)], part((38, 39, 41), s="rubber", density=1.4, dirt=0.1), 18)
    g = b + (0, 0.590, -0.060)
    pipe("stick", [b + (0, 0.04, 0), b + (0, 0.200, 0.060), b + (0, 0.380, 0.060), b + (0, 0.500, -0.010), g], 0.018, black, sides=9)
    loft("stick", [section(g + (0, h, q), (1, 0, 0), (0, 0, 1), a, c, 0.016, 2) for h, q, a, c in ((-0.02, 0.002, 0.038, 0.044), (0.03, -0.004, 0.034, 0.046), (0.09, -0.010, 0.040, 0.050), (0.120, -0.010, 0.064, 0.056), (0.145, -0.006, 0.050, 0.040))], gripp, smoothed=0.5)
    for dx, c in ((-0.016, (176, 40, 32)), (0.016, (70, 72, 72))):
        cyl("stick", g + (dx, 0.112, -0.030), g + (dx, 0.117, -0.044), 0.008, part(c, s="paint", density=2.0, dirt=0), n=8, cap0=False)
    pipe("stick", [g + (0, 0.085, 0.022), g + (0, 0.055, 0.050), g + (0, 0.010, 0.050)], 0.006, STEELP, sides=5)      # brake lever
    asm("collective")
    b = v3((0.350, 1.400, z - 0.170))
    piv["collective"] = b.tolist()
    box(N, (b[0], (PILOT_FLOOR + b[1] + 0.02) / 2, b[2]), (0.060, b[1] + 0.02 - PILOT_FLOOR, 0.100), TEALP, skip=("-y",))
    e = b + (0, 0.170, 0.350)
    pipe("collective", [b, b + (0, 0.040, 0.110), e], 0.019, black, sides=8)
    d = norm(v3((0, 0.170, 0.300)))
    cyl("collective", e - d * 0.01, e + d * 0.115, 0.026, gripp, n=12)
    box("collective", e + d * 0.140, (0.064, 0.052, 0.050), BLACKM, r=np.column_stack([v3((1, 0, 0)), norm(np.cross(d, (1, 0, 0))), d]), faces={"+z": part((36, 37, 39), [["thrust_head"]], s="metal", density=3.0, dirt=0)})
    asm("pedals")
    for name, o in (("pedal_l", 0.115), ("pedal_r", -0.115)):
        c = v3((0.0, 1.480, 3.790))
        piv[name] = c.tolist()
        p = x + o
        pipe(name, [(p, 1.480, 3.790), (p, 1.340, 3.800), (p, 1.275, 3.770)], 0.012, part((150, 154, 152), s="metal", density=1.0, dirt=0.1), sides=6)
        box(name, (p, 1.270, 3.755), (0.110, 0.160, 0.016), part((150, 154, 152), s="metal", density=1.2, dirt=0.1), r=rot(0, -24, 0), faces={"-z": part((150, 154, 152), [["pedal"]], s="metal", density=2.2, dirt=0.2)})
    cyl(N, (-0.19, 1.480, 3.790), (0.19, 1.480, 3.790), 0.014, STEELP, n=8)
    return piv


def build():
    SCREENS.clear()
    shells()
    pilot()
    seat(PILOT)
    gunner()
    seat(GUNNER, False)
    cabin()
    return controls(), dict(SCREENS)

"""Cockpit of the CH-47F with the CAAS displays: five tall screens side by side, two control units on the canted console, radios
behind them, an overhead panel between the eyebrow windows. Built by model_ch47.py.

Live glass is the slot meshes screen_<id> (see ch47_displays.py); their corners go to the painter in outer.json. Cyclics, thrust
levers and pedals are nodes of their own, turned by the animation controller.
"""
import math

import numpy as np

import ch47_shape as S
import truck_kit as T
from ch47_cabin import ALUP, BLACKP, GREYP, p_  # noqa: F401
from ch47_outer import BROW, PANES, pane
from ch47_shape import JOINT, c_x, c_z, nose, top, under
from truck_kit import K, asm, band, box, cyl, disc, drum, grown, half_grown, linear, loft, norm, pipe, rot, rounded, section, skin, smooth, v3  # noqa: F401

PLAIN = dict(noedge=True)
N = "interior"
D = 0.055                                    # skin to lining
WALLC, PANELC, CONSOLE, CUSHION, WEB = (66, 69, 69), (40, 41, 42), (36, 37, 38), (56, 60, 52), (170, 172, 164)
WALLP, PANELP, DARKP = p_(WALLC, s="flat2", density=1.0, **PLAIN), p_(PANELC, s="metal", density=1.2), p_((28, 28, 29), s="rubber", density=0.5)
YELLOWP = p_((206, 166, 42), s="paint")
FY, FZ = 1.280, 0.420                        # the pilots' floor and where it ends over the chin windows
SEAT_X, EYE = 0.740, (2.764, -0.120)

P_LOW, P_TOP = (1.970, 0.500), (2.465, 0.560)                                       # the panel's lower and upper edge: (y, z)
PN = norm(v3((0, P_LOW[1] - P_TOP[1], -(P_TOP[0] - P_LOW[0])))) * 1.0              # its normal, towards the pilots
PN = PN if PN[2] < 0 else -PN
SCREENS = {}


def on_panel(x, y, lift=0.0):
    z = P_LOW[1] + (y - P_LOW[0]) * (P_TOP[1] - P_LOW[1]) / (P_TOP[0] - P_LOW[0])
    return v3((x, y, z)) + PN * lift


P_UP = norm(on_panel(0, 2.4) - on_panel(0, 2.0))
P_FRAME = np.column_stack([v3((-1, 0, 0)), P_UP, PN])                               # right as the pilots see it, up, towards them


def live(screen, c, frame, w, h, uv=(0, 0, 1, 1)):
    """Quad of live glass: w by h about c, seen from frame's third axis."""
    r, u = frame[:, 0], frame[:, 1]
    corners = [c - r * w / 2 + u * h / 2, c + r * w / 2 + u * h / 2, c + r * w / 2 - u * h / 2, c - r * w / 2 - u * h / 2]
    SCREENS.setdefault(screen, []).append({"at": [[float(q) for q in p] for p in corners], "n": [float(q) for q in frame[:, 2]], "uv": list(uv)})


def inward(p):
    return v3((-p[0], (2.1 - p[1]) * 0.5, -0.5 - p[2]))


# ------------------------------------------------------------------ shell

def shell():
    asm("cockpit_lining")
    y0, y1 = 1.125, 3.165
    L = lambda c, y: nose(c, y, D)
    right = [(c_z(JOINT + 0.002, y), y) for y in (y0, 1.30, 1.50, 1.75, 2.00, 2.25, 2.45, 2.70, 2.95, y1)]
    mid = pane("centre", 0.004)
    outline = [(0.0, y0)] + right + [(0.0, y1)] + mid[::-1]
    us = [0.0, 0.16, 0.32, 0.48, 0.64, 0.80, 0.96, 1.12, 1.28, 1.45, 1.65, 1.90, 2.20, 2.55]
    skin(N, L, outline, p_(WALLC, [["cockpit_wall", {"door": [c_z(0.315, 2.0), c_z(-0.425, 2.0)]}]], s="flat2", density=1.0, **PLAIN), inward,
         holes=[pane(k, 0.004) for k in ("front", "slide_a", "slide_b", "door", "chin")], us=us, vs=[1.30, 1.50, 1.75, 2.00, 2.25, 2.45, 2.70, 2.95], mirror=N)
    asm("cockpit_reveals")
    rub = p_((34, 34, 35), s="rubber", density=0.7)
    for name in PANES:
        closed = name != "centre"
        a = pane(name, -0.012) if name == "centre" else pane(name)
        # one past the other: the lining's edge has corners of its own, and light would come through between them
        A, B = [nose(c, y, 0.022) for c, y in a], [nose(c, y, D + 0.003) for c, y in pane(name, 0.010)]
        mid_ = sum(A) / len(A)
        band(N, A, B, rub, mirror=N, closed=closed, out=lambda p: mid_ - p)
    b = rounded(BROW, 0.05, 2)
    A, B = [top(x, z, 0.022) for x, z in b], [top(x, z, D + 0.003) for x, z in grown(b, 0.010)]
    mid_ = sum(A) / len(A)
    band(N, A, B, rub, mirror=N, closed=True, out=lambda p: mid_ - p)
    asm("cockpit_roof")
    # cove between the wall and the roof, whose edges lie apart
    run = [c_z(JOINT + 0.002, 3.14) * t ** 1.15 for t in np.linspace(0, 1, 20)]
    wall = [nose(c, 3.112, D + 0.007) for c in run]
    roof = [top(float(p[0]), float(p[2]), D + 0.010) for p in (nose(c, 3.160, D + 0.050) for c in run)]
    for q in (wall, roof):
        q[0][0] = 0.0
    band(N, wall, roof, p_(WALLC, s="flat2", density=0.8, **PLAIN), mirror=N, out=lambda p: v3((0, 2.2, -0.2)) - p)
    end = c_z(JOINT, 3.16)
    edge = [(float(p[0]), float(p[2])) for p in (nose(end * t ** 1.15, 3.160, D * 0.6) for t in np.linspace(0, 1, 20))]
    skin(N, lambda x, z: top(x, z, D), edge + [(0.0, JOINT)], p_((92, 95, 90), [["quilt", {"stations": []}]], s="flat2", density=0.9, **PLAIN), (0, -1, 0), holes=[grown(b, 0.004)],
         us=[0.0, 0.25, 0.50, 0.75, 0.95, 1.10], vs=[0.45, 0.30, 0.10, -0.15, -0.40], mirror=N)
    asm("cockpit_floor")
    side = lambda y, z: S.x_at(y, z) - D
    zs = (JOINT, -0.45, -0.30, -0.15, 0.0, 0.12, 0.24, 0.33, FZ)
    floor = [(0.0, JOINT)] + [(side(FY, z) + 0.012, z) for z in zs] + [(0.46, FZ), (0.46, 0.860), (0.0, 0.860)]
    skin(N, lambda x, z: v3((x, FY, z)), floor, p_((52, 53, 53), [["cockpit_floor"]], s="rubber", density=1.0, **PLAIN), (0, 1, 0), mirror=N)
    # what the chin windows look into: the floor's front, the chin's inside, the bay behind the panel
    zc = [0.0, 0.25, 0.50, 0.75, 0.95, 1.10, side(FY, FZ)]
    band(N, [(x, FY, FZ) for x in zc], [(x, S.y_low(x, FZ) + 0.04, FZ) for x in zc], DARKP, mirror=N, out=(0, 0, 1))
    skin(N, lambda x, z: under(x, z, 0.045), [(float(p[0]), float(p[2])) for p in (nose(c_z(FZ, 1.19) * t ** 1.15, 1.190, 0.030) for t in np.linspace(0, 1, 14))] + [(0.0, FZ)], p_((58, 61, 60), [["structure", {"stations": [0.55, 0.75, 0.95]}]], s="metal", density=0.8, **PLAIN),
         (0, 1, 0), us=[0, 0.3, 0.6, 0.9], vs=[0.85, 0.65], mirror=N)
    end = c_z(0.505, P_LOW[0])
    front = [nose(end * t, P_LOW[0], D) for t in np.linspace(0, 1, 14)]
    skin(N, lambda x, z: v3((x, P_LOW[0] + 0.004, z)), [(float(p[0]), float(p[2])) for p in front] + [(0.0, P_LOW[1])], DARKP, (0, -1, 0), mirror=N, both=True)
    for s in (1, -1):                                         # looms and blue hydraulic hoses seen through the chin
        for k in range(3):
            x = s * (0.50 + 0.07 * k)
            pipe(N, [(x, P_LOW[0] - 0.005, 0.80 - 0.03 * k), (x + s * 0.05, 1.78, 0.96 - 0.02 * k), (x + s * 0.16, 1.50, 0.94)], 0.011, p_((46, 84, 146), s="rubber", density=0.8), sides=5)


# ------------------------------------------------------------------ panel and glareshield

MFD_X, MFD_Y, MFD = (0.860, 0.600, 0.0), 2.213, (0.172, 0.222)


def panel():
    asm("instrument_panel")
    half = [(0.0, P_LOW[0]), (0.93, P_LOW[0]), (1.16, 2.055), (1.285, 2.200), (1.300, P_TOP[0]), (0.0, P_TOP[0])]
    skin(N, lambda x, y: on_panel(x, y), half, p_(PANELC, [["panel", {}]], s="metal", density=3.0, **PLAIN), (0, 0.1, -1), mirror=N)
    for x, name in ((MFD_X[0], "mfd_pilot_out"), (MFD_X[1], "mfd_pilot_in"), (0.0, "mfd_centre"), (-MFD_X[1], "mfd_copilot_in"), (-MFD_X[0], "mfd_copilot_out")):
        w, h = MFD
        box(N, on_panel(x, MFD_Y, 0.011), (w + 0.058, h + 0.062, 0.022), p_((30, 31, 32), s="metal", density=1.0), r=P_FRAME, faces={"+z": p_((30, 31, 32), [["mfd_bezel", w, h]], s="metal", density=3.6)}, skip=("-z",))
        live(name, on_panel(x, MFD_Y, 0.0232), P_FRAME, w, h)
    # standby instruments either side of the middle screen: live, parts of one layout
    for k, (x, y) in enumerate(((0.200, 2.285), (-0.200, 2.285))):
        box(N, on_panel(x, y, 0.009), (0.132, 0.132, 0.018), p_((30, 31, 32), s="metal", density=1.0), r=P_FRAME, faces={"+z": p_((30, 31, 32), [["standby_bezel"]], s="metal", density=3.0)}, skip=("-z",))
        live("avionics", on_panel(x, y, 0.0192), P_FRAME, 0.104, 0.104, (0.5 * k, 0.0, 0.5 * k + 0.5, 0.5))
    for x in (0.200, -0.200):
        c = on_panel(x, 2.090)
        cyl(N, c, c + PN * 0.014, 0.046, p_((30, 31, 32), s="metal"), n=16, cap0=False, cap1=p_((22, 22, 23), [["clock" if x > 0 else "trim_gauge", 0.041]], s="metal", density=3.4, unique=True))
    # fire handles over the middle screen
    for x in (0.062, -0.062):
        c = on_panel(x, 2.418)
        box(N, c + PN * 0.020, (0.070, 0.024, 0.030), p_((170, 36, 28), s="paint", density=1.6), r=P_FRAME, faces={"+z": p_((170, 36, 28), [["fire_pull"]], s="paint", density=4.0)})
    for x in (0.395, -0.395):
        c = on_panel(x, 2.120)
        cyl(N, c, c + PN * 0.016, 0.018, BLACKP, n=10, cap0=False)
    asm("glareshield")
    hump = lambda x: 0.050 * math.exp(-((abs(x) - 0.66) / 0.40) ** 4)
    z1 = lambda x: float(nose(c_x(min(abs(x), 1.365), 2.480), 2.480, D)[2])
    z0 = lambda x: 0.425 + 0.030 * (abs(x) / 1.3) ** 2
    G = lambda x, t: v3((x, 2.452 + hump(x) * (1 - 0.35 * t), z0(x) + (max(z1(x), z0(x) + 0.05) - z0(x)) * t))
    xs = [0.0, 0.20, 0.36, 0.52, 0.68, 0.84, 1.00, 1.16, 1.28, 1.345]
    cloth = p_((38, 38, 38), [["glareshield"]], s="rubber", density=1.0, **PLAIN)
    skin(N, G, [(x, 0.0) for x in xs] + [(x, 1.0) for x in xs[::-1]], cloth, (0, 1, 0), us=xs, vs=[0.5], mirror=N)
    lip = [G(x, 0.0) for x in xs]
    low = [p - (0, 0.034, -0.006) for p in lip]
    band(N, lip, low, cloth, mirror=N, out=(0, 0, -1))
    band(N, low, [on_panel(x, 2.460, 0.0) for x in xs], DARKP, mirror=N, out=(0, -1, 0))
    # papers left on the brow, lying on it
    for x0, x1, t0, t1, d, c_ in ((0.40, 0.66, 0.40, 0.92, "map", (206, 202, 184)), (-0.60, -0.40, 0.35, 0.95, "checklist", (214, 208, 186))):
        tilt = 0.03
        paper = [(x0, t0 + tilt), (x1, t0 - tilt), (x1 + 0.01, t1 - tilt), (x0 + 0.01, t1 + tilt)]
        L_ = abs(z1(0.5) - z0(0.5))
        skin(N, lambda x, t: G(x, t) + (0, 0.004, 0), paper, p_(c_, [[d]], s="vinyl", density=3.0, unique=True), (0, 1, 0), us=[x for x in (0.52, -0.52) if x0 < x < x1], vs=[0.5], uv=lambda x, t: (-x, t * L_))
    asm("compass")
    c = G(0, 0.42)
    box(N, c + (0, 0.045, 0), (0.075, 0.080, 0.070), BLACKP, ch=0.0, faces={"-z": p_((24, 24, 25), [["compass"]], s="metal", density=4.0, unique=True)}, skip=("-y",))
    for s in (1, -1):                                          # warning lights on the brow
        box(N, G(s * 0.42, 0.10) + (0, 0.020, 0), (0.090, 0.034, 0.030), BLACKP, faces={"-z": p_((60, 24, 20), [["master"]], s="glass", density=3.6)}, skip=("-y",))


# ------------------------------------------------------------------ consoles

C_W = 0.238
# big knobs of the console: across (-1 .. 1, starboard positive), along from its far edge, radius
RADIO_KNOBS = [(q * 0.5 + d, t, r) for q, d, t, r in ((-1, 0.36, 0.085, 0.011), (1, -0.36, 0.085, 0.011), (-1, 0.0, 0.645, 0.026), (1, 0.0, 0.290, 0.020), (-1, -0.30, 0.440, 0.011), (-1, 0.30, 0.440, 0.011), (1, -0.30, 0.600, 0.011), (1, 0.30, 0.600, 0.011))]
OVER_COLS, OVER_ROWS = ((-0.335, 0.30), (0.0, 0.345), (0.335, 0.30)), (0.20, 0.27, 0.23, 0.30)     # blocks of the overhead panel: centre and width, heights


def over_knobs(W, H):
    """Rotary switches of the overhead panel: (across, along) from its middle, as the painter rings them."""
    out = []
    for cu, w in OVER_COLS:
        v = H / 2 - 0.006
        for k, f in enumerate(OVER_ROWS):
            h = (H - 0.012) * f
            for q in range(4):
                if (k + q) % 3 == 0 and not (cu == 0.0 and k in (1, 3)):
                    out.append((cu * W - w * W * 0.36 + w * W * 0.24 * q, v - h * 0.62))
            v -= h
    return out


def console():
    asm("centre_console")
    prof = [(0.470, 1.962), (0.185, 1.752), (-0.350, 1.705), (-0.395, 1.660), (-0.395, FY)]        # (z, y) along its top
    a, b = v3((0, prof[0][1], prof[0][0])), v3((0, prof[1][1], prof[1][0]))
    up = norm(a - b)
    nn = norm(np.cross((-1, 0, 0), up))
    nn = nn if nn[1] > 0 else -nn
    frame = np.column_stack([v3((-1, 0, 0)), up, nn])
    P = lambda i: [v3((x, prof[i][1], prof[i][0])) for x in (C_W, -C_W)]
    dark = p_(CONSOLE, s="metal", density=1.0)
    band(N, P(1), P(0), p_(CONSOLE, [["cant"]], s="metal", density=2.0, **PLAIN), out=nn)
    band(N, P(2), P(1), p_(CONSOLE, [["radios"]], s="metal", density=4.6, unique=True, **PLAIN), out=(0, 1, 0))
    band(N, P(2), P(3), dark, out=(0, 1, -1))
    band(N, P(4), P(3), p_(CONSOLE, [["kick"]], s="metal", density=1.0), out=(0, 0, -1))
    for s in (1, -1):
        pts = [v3((s * C_W, y, z)) for z, y in prof] + [v3((s * C_W, FY, 0.470))]
        T.fan(N, pts, dark, (s, 0, 0))
    mid = (a + b) / 2
    for k, x in enumerate((0.116, -0.116)):
        c = v3((x, 0, 0)) + mid + up * 0.012
        box(N, c + nn * 0.010, (0.208, 0.300, 0.020), p_((30, 31, 32), s="metal", density=1.0), r=frame, faces={"+z": p_((30, 31, 32), [["cdu"]], s="metal", density=5.0)}, skip=("-z",))
        live("avionics", c + up * 0.074 + nn * 0.0212, frame, 0.132, 0.100, (0.5 * k, 0.5, 0.5 * k + 0.5, 1.0))
    asm("console_knobs")
    d = norm(v3((0, prof[1][1] - prof[2][1], prof[1][0] - prof[2][0])))
    o = v3((0, d[2], -d[1]))
    at = lambda x, t: v3((x, prof[1][1], prof[1][0])) * (1 - t) + v3((x, prof[2][1], prof[2][0])) * t + (0, 0, 0)
    knob = p_((46, 47, 48), [["pointer"]], s="metal", density=2.0)
    for side, t, r in RADIO_KNOBS:
        x = -side * C_W
        c = at(x, t)
        cyl(N, c, c + o * (0.022 if r < 0.03 else 0.034), r, knob, n=8 if r < 0.03 else 14, cap0=False, r1=r * 0.85)


def overhead():
    asm("overhead_panel")
    a, b = v3((0, 3.245, 0.300)), v3((0, 3.405, -0.330))
    d = norm(a - b)
    nn = norm(np.cross((1, 0, 0), d))
    nn = nn if nn[1] < 0 else -nn
    L, w = float(np.linalg.norm(a - b)), 0.340
    c = (a + b) / 2
    frame = np.column_stack([v3((-1, 0, 0)), -d, nn])          # right, aft (up for a reader looking up), down
    box(N, c - nn * 0.045, (2 * w, L, 0.090), p_(PANELC, s="metal", density=0.8), r=frame, faces={"+z": p_(PANELC, [["overhead"]], s="metal", density=4.0, unique=True)}, skip=("-z",))
    at = lambda x, v, h=0.0: c - v3((x, 0, 0)) - d * v + nn * h
    knob = p_((150, 150, 144), [["pointer"]], s="metal", density=2.0)
    for x, v in over_knobs(2 * w, L):
        cyl(N, at(x, v), at(x, v, 0.020), 0.015, knob, n=8, cap0=False, r1=0.012)
    for x in (-0.030, 0.030):                                  # engine condition levers
        pipe(N, [at(x, -0.225), at(x, -0.225, 0.045)], 0.006, ALUP, sides=5)
        box(N, at(x, -0.225, 0.058), (0.036, 0.060, 0.026), p_((160, 160, 154), s="metal", density=1.4), r=frame)
    for x, v in ((-0.055, 0.100), (0.055, 0.100), (0.295, -0.055), (0.165, -0.255)):     # guarded switches
        box(N, at(x, v, 0.012), (0.022, 0.044, 0.024), p_((172, 38, 30), s="paint", density=2.0), r=frame, skip=("-z",))
    asm("cockpit_fittings")
    # mirror and its arm; map lights; grab handles at the posts
    m = v3((-0.245, 3.030, 0.545))
    pipe(N, [m + (0, 0.135, -0.04), m + (0, 0.04, -0.01)], 0.007, ALUP, sides=5)
    box(N, m, (0.190, 0.080, 0.018), BLACKP, r=rot(0, 14, 0), faces={"-z": p_((132, 150, 162), [["mirror_face"]], s="glass", density=2.0)})
    for s in (1, -1):
        q = top(s * 0.50, -0.30, D) if s > 0 else top(0.50, -0.30, D) * (-1, 1, 1)
        cyl(N, q, q - (0, 0.075, -0.02), 0.022, BLACKP, n=8, r1=0.030, cap1=p_((226, 222, 204), s="glass", density=1.4))
        g = [nose(c_z(0.30, 2.62), 2.62, D) + (0, 0, 0), nose(c_z(0.30, 2.66), 2.66, D + 0.050), nose(c_z(0.285, 2.86), 2.86, D + 0.050), nose(c_z(0.28, 2.90), 2.90, D)]
        pipe(N, [p * (s, 1, 1) for p in g], 0.0105, YELLOWP, sides=5)
        # document pocket on the door's sill, fire extinguisher behind the seat
        q = nose(c_z(-0.02, 1.46), 1.46, D + 0.030) * (s, 1, 1)
        box(N, q, (0.050, 0.180, 0.300), p_((52, 54, 54), s="canvas"), faces={"-x" if s > 0 else "+x": p_((52, 54, 54), [["pocket"]], s="canvas", density=1.4)})


# ------------------------------------------------------------------ seats and controls

def seat(side):
    asm("pilot_seat_" + ("port" if side > 0 else "stbd"))
    x, y, z = side * SEAT_X, 1.780, -0.150
    shellp, cush = p_((70, 73, 70), s="metal", density=0.9), p_(CUSHION, [["cushion"]], s="canvas", density=1.2)
    # rails, sprung columns, bucket
    for dx in (-0.170, 0.170):
        box(N, (x + dx, FY + 0.018, z), (0.050, 0.036, 0.620), ALUP, skip=("-y",))
        pipe(N, [(x + dx, FY + 0.03, z - 0.16), (x + dx, 2.36, z - 0.335)], 0.022, p_((58, 60, 60), s="metal"), sides=6)
        pipe(N, [(x + dx, FY + 0.03, z + 0.22), (x + dx, y - 0.10, z + 0.10)], 0.016, p_((58, 60, 60), s="metal"), sides=5)
    box(N, (x, y - 0.085, z + 0.030), (0.500, 0.050, 0.470), shellp, ch=0.0)
    T_ = lambda q: rot(0, q, 0)
    box(N, (x, y - 0.015, z + 0.045), (0.445, 0.090, 0.440), cush, ch=0.024, faces={"+y": p_(CUSHION, [["cushion_top"]], s="canvas", density=1.6)}, skip=("-y",))
    back = norm(v3((0, 1, -0.16)))
    bz = norm(np.cross((1, 0, 0), back))
    R = np.column_stack([v3((1, 0, 0)), back, bz])
    c = v3((x, y, z - 0.215)) + back * 0.400
    box(N, c - bz * 0.030, (0.500, 0.800, 0.040), shellp, r=R)
    box(N, c + bz * 0.030, (0.435, 0.760, 0.075), cush, r=R, ch=0.024, faces={"+z": p_(CUSHION, [["cushion_back"]], s="canvas", density=1.6)}, skip=("-z",))
    h = v3((x, y, z - 0.215)) + back * 0.910
    box(N, h + bz * 0.020, (0.260, 0.160, 0.090), cush, r=R, ch=0.024)
    box(N, h - bz * 0.030 - back * 0.02, (0.200, 0.220, 0.026), shellp, r=R)
    for dx in (-0.262, 0.262):                                 # armoured wings
        pts = [(y + 0.02, z + 0.02), (y + 0.02, z - 0.28), (y + 0.64, z - 0.385), (y + 0.64, z - 0.22), (y + 0.30, z - 0.10)]
        for o in (1, -1):
            T.fan(N, [(x + dx + o * 0.010, a, b) for a, b in pts], p_((62, 66, 60), [["plate"]], s="metal", density=1.0), (o, 0, 0))
        band(N, [(x + dx + 0.010, a, b) for a, b in pts], [(x + dx - 0.010, a, b) for a, b in pts], shellp, closed=True, out=lambda p: (0, p[1] - (y + 0.3), p[2] - (z - 0.2)))
        box(N, (x + dx * 0.96, y + 0.205, z + 0.065), (0.052, 0.034, 0.230), cush)
    webbing = p_(WEB, [["webbing"]], s="canvas", density=1.6)
    for dx in (-0.095, 0.095):
        p0, p1 = v3((x + dx, y, z - 0.215)) + back * 0.745 + bz * 0.071, v3((x + dx * 0.55, y, z - 0.215)) + back * 0.170 + bz * 0.073
        band(N, [p0 - (0.021, 0, 0), p1 - (0.021, 0, 0)], [p0 + (0.021, 0, 0), p1 + (0.021, 0, 0)], webbing, out=bz)
        band(N, [(x + dx * 2.2, y + 0.0315, z - 0.10), (x + dx * 0.35, y + 0.0345, z + 0.015)], [(x + dx * 2.2, y + 0.0315, z - 0.057), (x + dx * 0.35, y + 0.0345, z + 0.058)], webbing, out=(0, 1, 0))
    cyl(N, (x, y + 0.030, z + 0.036), (x, y + 0.048, z + 0.036), 0.032, p_((160, 162, 160), s="metal", density=1.6), n=10, cap0=False)


def controls():
    pivots = {}
    asm("cyclics")
    for side, name in ((1, "stick"), (-1, "stick_2")):
        b = v3((side * SEAT_X, FY + 0.015, 0.335))
        pivots[name] = [float(q) for q in b]
        black = p_((40, 41, 42), s="metal", density=1.2)
        cyl(N, b - (0, 0.014, 0), b + (0, 0.022, 0), 0.075, BLACKP, n=12, cap0=False, r1=0.040)
        pipe(name, [b, b + (0, 0.300, 0.015), b + (0, 0.425, -0.015), b + (0, 0.500, -0.090), b + (0, 0.590, -0.130), b + (0, 0.660, -0.135)], 0.0165, black, sides=7)
        g = b + v3((0, 0.660, -0.135))
        loft(name, [section(g + (0, h, dz), (1, 0, 0), (0, 0, 1), w, e, 0.016, 2) for h, dz, w, e in ((-0.010, 0.0, 0.040, 0.044), (0.060, -0.004, 0.036, 0.046), (0.125, -0.008, 0.042, 0.050), (0.165, -0.006, 0.062, 0.054), (0.185, -0.002, 0.050, 0.040))],
             p_((34, 35, 36), [["grip"]], s="rubber", density=2.2), smoothed=0.5)
        for dx, c in ((-0.016, (176, 40, 32)), (0.016, (60, 62, 62))):
            cyl(name, g + (dx, 0.160, -0.030), g + (dx, 0.166, -0.042), 0.008, p_(c, s="paint", density=2.0), n=8, cap0=False)
    asm("thrust_levers")
    for side, name in ((1, "collective"), (-1, "collective_2")):
        x = side * SEAT_X + 0.325
        b = v3((x, 1.500, -0.330))
        pivots[name] = [float(q) for q in b]
        box(N, (x, (FY + 1.50) / 2, -0.330), (0.080, 1.50 - FY, 0.120), p_((52, 54, 55), s="metal"), skip=("-y",))
        e = b + v3((0, 0.300, 0.390))
        pipe(name, [b, b + v3((0, 0.060, 0.150)), e], 0.021, p_((150, 152, 152), s="metal", density=1.2), sides=8)
        d = norm(v3((0, 0.30, 0.30)))
        cyl(name, e - d * 0.010, e + d * 0.120, 0.029, p_((34, 35, 36), [["grip"]], s="rubber", density=2.0), n=10)
        q = e + d * 0.150
        box(name, q, (0.086, 0.070, 0.060), p_((34, 35, 36), s="metal"), r=np.column_stack([v3((1, 0, 0)), norm(np.cross(d, (1, 0, 0))), d]), faces={"+z": p_((34, 35, 36), [["thrust_head"]], s="metal", density=4.0)})
    asm("pedals")
    pivot = v3((0.0, 1.935, 0.760))
    for name, o in (("pedal_l", 0.115), ("pedal_r", -0.115)):
        pivots[name] = [float(q) for q in pivot]
        for side in (1, -1):
            x = side * SEAT_X + o
            pipe(name, [(x, 1.935, 0.760), (x, 1.700, 0.770), (x, 1.575, 0.735)], 0.013, p_((60, 62, 62), s="metal"), sides=5)
            box(name, (x, 1.560, 0.722), (0.130, 0.120, 0.018), p_((54, 55, 56), s="metal"), r=rot(0, -24, 0), faces={"-z": p_((54, 55, 56), [["pedal"]], s="metal", density=2.4)})
    for side in (1, -1):
        cyl(N, (side * SEAT_X - 0.190, 1.935, 0.760), (side * SEAT_X + 0.190, 1.935, 0.760), 0.017, p_((120, 122, 122), s="metal"), n=7)
    return pivots


def loose():
    asm("cockpit_loose")
    q = v3((0.205, 1.720, -0.365))
    cyl(N, q + (0, -0.02, 0), q + (0, 0.135, 0), 0.030, p_((120, 160, 176), [["bottle"]], s="glass", density=2.0), n=8, r1=0.026)
    cyl(N, q + (0, 0.135, 0), q + (0, 0.160, 0), 0.013, p_((40, 90, 160), s="vinyl"), n=8)


def build():
    SCREENS.clear()
    shell()
    panel()
    console()
    overhead()
    seat(1)
    seat(-1)
    pivots = controls()
    loose()
    return pivots, dict(SCREENS)

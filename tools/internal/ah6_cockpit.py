"""Inside of the AH-6M, after photographs of a 160th SOAR cockpit: the narrow instrument column between the pilots with its three
displays, the console with two control units behind it, cyclics, collectives and pedals, striped seats, ammunition cans with their
feed chutes in the rear doors. Built by model_ah6.py.

Live glass is the slot meshes screen_<id> (see ah6_displays.py); their corners go to the painter in outer.json. Cyclics, collectives
and pedals are nodes of their own, turned by the animation controller; the riders' hands and feet rest on them.
"""
import math

import numpy as np

import ah6_outer as O
import ah6_shape as S
import truck_kit as T
from truck_kit import K, asm, band, box, cyl, disc, loft, norm, paint, pipe, rot, rounded, section, skin, v3  # noqa: F401

PLAIN = dict(noedge=True)
N = "interior"
D = O.RIM
WALL, PANEL, CONSOLE, CUSHION, STRAP = (56, 58, 58), (38, 39, 40), (36, 37, 38), (40, 41, 42), (112, 114, 110)


def p_(c, d=(), s="vinyl", density=1.0, **kw):
    return paint(c, s, list(d), density=density, dirt=0.0, **kw)


BLACKP, GREYP, ALUP, STEELP = p_((32, 32, 33), s="rubber"), p_((88, 91, 92), s="metal"), p_((166, 168, 170), s="metal"), p_((120, 122, 122), s="metal")
REDP, YELLOWP = p_((168, 34, 28), s="paint"), p_((204, 164, 44), s="paint")
FLOOR, WELL, STEP = 0.945, 0.700, S.POST[3][0]                  # cabin floor, the pilots' floor, where one drops to the other
SEAT_X, EYE, SEAT_TOP = 0.370, (2.020, 0.940), 0.945
REST = (1.000, 2.045, 0.100)                                    # eye of the men on the planks
SCREENS, MOVED, HANDS = {}, {}, {}


def inward(p):
    return v3((-p[0], (1.5 - p[1]) * 0.6, 0.6 - p[2]))


# ------------------------------------------------------------------ shell

def shell():
    panels, panes = O.loops()
    s = S
    lining = p_(WALL, [["lining"]], s="flat2", density=1.0, **PLAIN)
    asm("lining")
    loop, chart, holes, uv, _ = panels["front"]
    O.patch(N, loop, chart, p_(WALL, [["frame_inside"]], s="flat2", density=1.45, **PLAIN), uv, holes, mirror=N, step=0.13, d=D, face=-1)
    for name in ("post", "roof"):
        loop, chart, holes, uv, _ = panels[name]
        O.patch(N, loop, chart, p_(WALL, [["quilt", 0.085]], s="canvas", density=0.8, **PLAIN) if name == "roof" else lining, uv, holes, mirror=N, step=0.16, d=D, face=-1)
    rear = s.ring(s.Z_REAR, "top", 1.850, 8)
    back = s.ring(s.Z_BACK, s.SILL, "top", 14)
    O.patch(N, rear + s.sides(s.RD3)[1:] + s.sides(s.BACK)[1:] + back[1:] + s.ridge(s.Z_BACK, s.Z_REAR, 0.13)[1:-1], "tube", lining, O.unrolled, mirror=N, step=0.16, d=D, face=-1)
    # the well's side, from the step forward
    fd4 = s.sides(s.FD4)
    post = s.sides(s.POST[:4])
    O.patch(N, s.ring(s.Z_FRONT, s.SILL, "low", 8) + s.ridge(s.Z_FRONT, STEP, 0.13, False)[1:] + s.ring(STEP, "low", s.SILL, 8)[1:] + post[::-1][1:] + fd4[1:-1], "tube", lining, O.unrolled, mirror=N, step=0.16, d=D, face=-1)
    asm("bulkhead")
    edge = [s.inward(p, D - 0.014) for p in back]
    out = [(0.0, FLOOR - 0.01), (float(edge[0][0]) - 0.022, FLOOR - 0.01)] + [(float(p[0]), float(p[1])) for p in edge]
    skin(N, lambda x, y: v3((x, y, s.Z_BACK + 0.018)), out, p_((64, 66, 62), [["quilt", 0.105], ["bulkhead"]], s="canvas", density=0.9, **PLAIN), (0, 0, 1), mirror=N)
    asm("cabin_floor")
    wide = lambda y, z: s.x_at(y, z) - D
    zs = [s.Z_BACK] + [q[0] for q in s.RD4] + [s.POST[4 - k][0] for k in range(1, 2)]
    zs = sorted(set(round(z, 4) for z in zs))
    floor = [(0.0, zs[0])] + [(wide(FLOOR, z) + 0.004, z) for z in zs] + [(0.0, zs[-1])]
    skin(N, lambda x, z: v3((x, FLOOR, z)), floor, p_((54, 55, 54), [["cabin_floor"]], s="rubber", density=1.0, **PLAIN), (0, 1, 0), mirror=N)
    sill = [s.inward(s.side(z, s.SILL), D) for z in zs]
    band(N, sill, [(wide(FLOOR, z), FLOOR, z) for z in zs], p_(WALL, s="metal", density=0.7), mirror=N, out=inward)
    low = [(0.0, WELL - 0.03), (wide(WELL - 0.03, STEP), WELL - 0.03), (wide(0.80, STEP), 0.80), (wide(FLOOR, STEP), FLOOR), (0.0, FLOOR)]
    skin(N, lambda x, y: v3((x, y, STEP)), low, p_((50, 52, 52), [["structure"]], s="metal", density=0.8, **PLAIN), (0, 0, 1), mirror=N)
    asm("well_floor")
    zs = [STEP, 0.75, 0.90, 1.05, 1.20, 1.32, 1.40]
    floor = [(0.0, zs[0])] + [(wide(WELL, z) + 0.006, z) for z in zs] + [(0.0, 1.432)]
    skin(N, lambda x, z: v3((x, WELL, z)), floor, p_((46, 47, 46), [["well_floor"]], s="rubber", density=0.9, **PLAIN), (0, 1, 0), mirror=N)


# ------------------------------------------------------------------ instrument column

P_LOW, P_TOP = (1.030, 1.345), (1.765, 1.440)                                      # lower and upper edge of its face: (y, z)
P_LEN = math.dist(P_LOW, P_TOP)
P_UP = norm(v3((0, P_TOP[0] - P_LOW[0], P_TOP[1] - P_LOW[1])))
PN = norm(np.cross(v3((-1, 0, 0)), P_UP))
PN = PN if PN[2] < 0 else -PN
P_FRAME = np.column_stack([v3((-1, 0, 0)), P_UP, PN])                               # right as the pilots see it, up, towards them
MFD = {"mfd_top": (-0.015, 0.562, 0.106, 0.152), "mfd_mid": (-0.015, 0.374, 0.106, 0.152), "mfd_low": (-0.015, 0.166, 0.128, 0.158)}      # (u, v, width, height)
DIALS = (("ias", -0.141, 0.585, 0.041), ("alt", 0.128, 0.590, 0.044), ("radalt", 0.128, 0.478, 0.044), ("vsi", 0.128, 0.366, 0.044))
SHEET = (400, 260)                                                                  # the standby instruments' layout, shared with ah6_displays.py
CELLS = {"ias": (0, 0, 100, 100), "alt": (100, 0, 200, 100), "radalt": (200, 0, 300, 100), "vsi": (300, 0, 400, 100), "annun": (0, 102, 400, 136), "left": (0, 140, 190, 180), "right": (200, 140, 400, 180),
         "clock": (0, 186, 110, 256), "arm": (120, 186, 240, 256)}


def half_width(v):
    """Of the column's face, v up it: waisted at the foot to leave room for the pilots' legs."""
    return float(np.interp(v, (0.0, 0.070, 0.150), (0.148, 0.164, 0.202)))


def at(u, v, lift=0.0):
    return v3((-u, P_LOW[0], P_LOW[1])) + P_UP * v + PN * lift


def live(screen, c, frame, w, h, cell=None, sheet=None):
    """Quad of live glass: w by h about c, seen from frame's third axis."""
    r, u = frame[:, 0], frame[:, 1]
    corners = [c - r * w / 2 + u * h / 2, c + r * w / 2 + u * h / 2, c + r * w / 2 - u * h / 2, c - r * w / 2 - u * h / 2]
    uv = (0, 0, 1, 1) if cell is None else (cell[0] / sheet[0], cell[1] / sheet[1], cell[2] / sheet[0], cell[3] / sheet[1])
    SCREENS.setdefault(screen, []).append({"at": [[float(q) for q in p] for p in corners], "n": [float(q) for q in frame[:, 2]], "uv": [float(q) for q in uv]})


def raised(u, v, w, h, lift, spec, face, frame=P_FRAME, place=at):
    box(N, place(u, v, lift / 2), (w, h, lift), spec, r=frame, faces={"+z": face}, skip=("-z",))


def column():
    asm("instrument_panel")
    case = p_((30, 31, 32), s="metal", density=1.0)
    vs = [0.0, 0.070, 0.150, P_LEN]
    out = [(half_width(v), v) for v in vs] + [(-half_width(v), v) for v in vs[::-1]]
    marks = {"mfd": [list(q) for q in MFD.values()], "dials": [list(q[1:]) for q in DIALS]}
    skin(N, lambda u, v: at(u, v), out, p_(PANEL, [["panel", marks]], s="metal", density=3.1, unique=True, **PLAIN), (0, 0.1, -1))
    for name, (u, v, w, h) in MFD.items():
        e = 0.040 if name == "mfd_low" else 0.026
        raised(u, v, w + e, h + 0.030, 0.015, case, p_((30, 31, 32), [["mfd_bezel", w, h]], s="metal", density=3.4, unique=True))
        live(name, at(u, v, 0.0162), P_FRAME, w, h)
    for name, u, v, r in DIALS:
        raised(u, v, r * 2 + 0.010, r * 2 + 0.010, 0.013, case, p_((30, 31, 32), [["dial_bezel", r]], s="metal", density=3.0))
        live("gauges", at(u, v, 0.0142), P_FRAME, r * 1.86, r * 1.86, CELLS[name], SHEET)
        knob(u - r * 0.86, v - r * 0.86, 0.0065, 0.016)
    raised(0.0, 0.709, 0.366, 0.036, 0.008, case, p_((24, 25, 26), s="metal", density=1.4))
    live("gauges", at(0.0, 0.709, 0.0092), P_FRAME, 0.356, 0.0300, CELLS["annun"], SHEET)
    for u, w, cell in ((-0.100, 0.150, "left"), (0.092, 0.166, "right")):
        raised(u, 0.667, w, 0.038, 0.012, case, p_((36, 37, 38), [["readout_bezel"]], s="metal", density=2.6))
        live("gauges", at(u, 0.667, 0.0132), P_FRAME, w * 0.72, w * 0.72 * (40 / 190 if cell == "left" else 0.2), CELLS[cell], SHEET)
    raised(-0.141, 0.430, 0.078, 0.098, 0.010, case, p_((34, 35, 36), [["chronometer"]], s="metal", density=3.4, unique=True))
    live("gauges", at(-0.141, 0.446, 0.0112), P_FRAME, 0.056, 0.0356, CELLS["clock"], SHEET)
    live("gauges", at(-0.143, 0.322, 0.0016), P_FRAME, 0.066, 0.0385, CELLS["arm"], SHEET)
    asm("panel_knobs")
    for v in (0.470, 0.282):                                   # pairs of knurled knobs between the displays
        for u in (-0.063, 0.033):
            knob(u, v, 0.0095, 0.024, p_((150, 152, 150), [["knurl"]], s="metal", density=2.0))
    for u in (-0.055, -0.015, 0.025):
        knob(u, 0.056, 0.0085, 0.018)
    for u, v, up in ((-0.165, 0.262, 1), (-0.140, 0.262, 1), (-0.118, 0.262, -1), (-0.165, 0.222, -1), (-0.140, 0.222, 1), (-0.165, 0.182, 1), (-0.140, 0.182, -1), (0.100, 0.280, 1), (0.128, 0.280, 1), (0.157, 0.280, -1), (0.105, 0.190, 1), (0.130, 0.190, -1), (0.155, 0.190, 1),
                     (0.105, 0.140, 1), (0.130, 0.140, 1), (0.150, 0.140, -1)):
        toggle(u, v, up)
    asm("column_cover")
    quilt = p_((58, 61, 54), [["quilt", 0.075], ["cover_seams"]], s="canvas", density=1.2, **PLAIN)
    prof = [(P_LOW[1], P_LOW[0]), (P_TOP[1], P_TOP[0]), (1.600, 1.762), (1.740, 1.690), (1.815, 1.560), (1.838, 1.330), (1.800, 1.080), (1.700, 0.900), (1.560, 0.790), (1.440, WELL), (P_LOW[1], WELL)]       # (z, y)
    wide = lambda y, z: half_width((y - P_LOW[0]) / (P_TOP[0] - P_LOW[0]) * P_LEN) * float(np.interp(z, (1.44, 1.84), (1.0, 0.86)))
    us, vs = [1.44, 1.56, 1.70], [1.10, 1.18, 1.45]
    first, last = prof[1], prof[-2]
    prof = [tuple(p) for p in T.split(prof, us, vs)]          # sides and wrap meet in the same points
    for s in (1, -1):
        skin(N, lambda z, y: v3((s * wide(y, z), y, z)), prof, quilt, (s, 0, 0), us=us, vs=vs, uv=lambda z, y: (-s * z, y))
    wrap = prof[prof.index(first):prof.index(last) + 1]
    A, B = [v3((wide(y, z), y, z)) for z, y in wrap], [v3((-wide(y, z), y, z)) for z, y in wrap]
    band(N, A, B, quilt, out=lambda p: (0, p[1] - 1.25, p[2] - 1.45))
    band(N, [v3((half_width(0), y, P_LOW[1])) for y in (WELL, P_LOW[0])], [v3((-half_width(0), y, P_LOW[1])) for y in (WELL, P_LOW[0])], p_(CONSOLE, s="metal", density=0.8), out=(0, 0, -1))
    asm("glare_hood")                                      # longer: caution row cut off from the pilots' eyes
    c = v3((0, P_TOP[0] + 0.008, P_TOP[1] + 0.010))
    box(N, c + (0, 0, 0.0225), (0.430, 0.012, 0.105), p_((30, 30, 31), s="rubber", density=1.0))
    for s in (1, -1):
        box(N, c + (s * 0.2095, -0.022, -0.0225), (0.006, 0.044, 0.015), p_((30, 30, 31), s="rubber"))
    asm("compass")
    q = c + (0.0, 0.034, 0.030)
    box(N, q, (0.062, 0.056, 0.052), BLACKP, faces={"-z": p_((24, 24, 25), [["compass"]], s="metal", density=4.0, unique=True)}, skip=("-y",))


def knob(u, v, r, h, spec=None, place=at, up=None):
    c = place(u, v)
    a = PN if up is None else up
    cyl(N, c, c + a * h, r, spec or p_((44, 45, 46), [["pointer"]], s="metal", density=2.0), n=9, cap0=False, r1=r * 0.88)


def toggle(u, v, way, place=at, n=None, t=None):
    """Bat-handled switch standing off the panel, tipped up or down."""
    c, n, t = place(u, v), PN if n is None else n, P_UP if t is None else t
    cyl(N, c, c + n * 0.006, 0.0062, ALUP, n=6, cap0=False)
    e = c + n * 0.026 + t * (way * 0.010)
    cyl(N, c + n * 0.005, e, 0.0024, ALUP, n=5, cap0=False, r1=0.0042)


# ------------------------------------------------------------------ console

C_TOP = [(1.345, 1.036), (0.975, 0.990), (0.715, 0.965)]                            # (z, y) along the console's top, forward to aft
CDU = (150, 106)


def console():
    asm("console")
    dark = p_(CONSOLE, s="metal", density=1.0)
    w0, w1 = 0.145, 0.106
    a, b, c = (v3((0, y, z)) for z, y in C_TOP)
    foot = [(0.680, 0.935), (0.680, WELL)]
    up = norm(a - b)
    nn = norm(np.cross(up, (1, 0, 0)))
    nn = nn if nn[1] > 0 else -nn
    frame = np.column_stack([v3((-1, 0, 0)), up, nn])
    P = lambda w, q: [q + (w, 0, 0), q - (w, 0, 0)]
    band(N, P(w0, b), P(w0, a), p_(CONSOLE, [["console_top"]], s="metal", density=1.6, **PLAIN), out=nn)
    band(N, P(w1, c), P(w1, b), p_(CONSOLE, [["audio_panels"]], s="metal", density=4.2, unique=True, **PLAIN), out=(0, 1, 0))
    d = [v3((0, y, z)) for z, y in foot]
    band(N, P(w1, c), P(w1, d[0]), dark, out=(0, 1, -1))
    band(N, P(w1, d[0]), P(w1, d[1]), p_(CONSOLE, [["kick"]], s="metal", density=1.0), out=(0, 0, -1))
    for s in (1, -1):
        T.fan(N, [q + (s * w1, 0, 0) for q in (b, c, d[0], d[1])] + [v3((s * w1, WELL, b[2]))], dark, (s, 0, 0))
        T.fan(N, [a + (s * w0, 0, 0), b + (s * w0, 0, 0), v3((s * w0, WELL, b[2])), v3((s * w0, WELL, a[2]))], p_((52, 55, 50), [["quilt", 0.075]], s="canvas", density=1.0), (s, 0, 0))
        T.fan(N, [b + (s * w1, 0, 0), b + (s * w0, 0, 0), v3((s * w0, WELL, b[2])), v3((s * w1, WELL, b[2]))], dark, (0, 0, -1))
    asm("control_units")
    mid = a * 0.5 + b * 0.5
    for k, x in enumerate((0.0715, -0.0715)):                   # k 0: the port unit
        q = mid + (x, 0, 0) + up * 0.008
        box(N, q + nn * 0.009, (0.137, 0.318, 0.018), p_((30, 31, 32), s="metal", density=1.0), r=frame, faces={"+z": p_((30, 31, 32), [["cdu"]], s="metal", density=4.6)}, skip=("-z",))
        live("cdu", q + up * 0.094 + nn * 0.0192, frame, 0.096, 0.068, (CDU[0] * k, 0, CDU[0] * (k + 1), CDU[1]), (CDU[0] * 2, CDU[1]))
    asm("console_knobs")
    d1 = norm(b - c)
    n1 = norm(np.cross(d1, (1, 0, 0)))
    n1 = n1 if n1[1] > 0 else -n1
    L = float(np.linalg.norm(b - c))
    on = lambda u, v, h=0.0: (b + c) / 2 + v3((-u, 0, 0)) + d1 * v + n1 * h
    for s in (-1, 1):
        for k in range(5):
            knob(s * 0.054 - 0.036 + 0.018 * k, L * 0.27, 0.0062, 0.016, place=on, up=n1)
        knob(s * 0.054 + 0.018, -L * 0.02, 0.014, 0.020, place=on, up=n1)
        knob(s * 0.054 - 0.026, -L * 0.02, 0.009, 0.018, place=on, up=n1)
        toggle(s * 0.054 - 0.024, -L * 0.30, 1, on, n1, d1)
        toggle(s * 0.054 + 0.006, -L * 0.30, -1, on, n1, d1)


# ------------------------------------------------------------------ seats

def seat(side):
    asm("seat_" + ("port" if side > 0 else "stbd"))
    x = side * SEAT_X
    frame, dark = p_((58, 60, 60), s="metal", density=0.8), p_((34, 35, 35), s="metal", density=0.7)
    z0, z1 = 0.710, 1.110
    # box under the pan, sides open at the bottom; pan; cushion
    s = side                                                    # narrower at the foot, where the belly curves in
    loft(N, [[v3((s * a, y, z)) for a, z in ((0.205, z0), (b, z0), (b, z1 - 0.080), (0.205, z1 - 0.080))] for y, b in ((WELL, 0.405), (0.745, 0.480), (0.790, 0.520), (0.836, 0.535))], dark, caps=(False, False), smoothed=0.95)
    box(N, (x - s * 0.006, 0.848, (z0 + z1) / 2), (0.352, 0.024, z1 - z0), frame)
    top = p_(CUSHION, [["fleece"]], s="canvas", density=1.4, **PLAIN)
    ring = lambda y, e: [v3((a, y, b)) for a, b in rounded([(x - 0.190 + e, z0 + 0.03 + e), (x + 0.190 - e, z0 + 0.03 + e), (x + 0.180 - e, z1 - 0.005 - e), (x - 0.180 + e, z1 - 0.005 - e)], 0.050, 2)]
    loft(N, [ring(0.858, 0.006), ring(0.876, 0.0), ring(0.918, 0.0), ring(SEAT_TOP - 0.004, 0.016), ring(SEAT_TOP + 0.002, 0.050)], top, caps=(False, True), smoothed=0.4)
    # back: sling over a tubular frame, two pale straps down it, head rest
    foot, head = v3((x, 0.926, 0.750)), v3((x, 1.712, 0.625))
    up = norm(head - foot)
    nn = norm(np.cross((1, 0, 0), up))
    nn = nn if nn[2] > 0 else -nn
    L = float(np.linalg.norm(head - foot))
    R = np.column_stack([v3((1, 0, 0)), up, nn])
    bulge = lambda u, v: 0.030 * (1 - (u / 0.195) ** 2) * math.sin(math.pi * min(max(v / L, 0), 1)) ** 0.6
    F = lambda u, v: foot + v3((u, 0, 0)) + up * v + nn * (0.030 - bulge(u, v) * 0.6 + 0.016 * math.sin(math.pi * v / L))
    o = rounded([(-0.195, 0.0), (0.195, 0.0), (0.195, L), (-0.195, L)], 0.050, 3)
    us, vs = [-0.10, 0.0, 0.10], [0.16, 0.32, 0.48, 0.64]
    o = [tuple(p) for p in T.split(o, us, vs)]                # front, edge and rear meet in the same points
    skin(N, F, o, p_(CUSHION, [["seat_back", {"L": L}]], s="canvas", density=1.7, **PLAIN), (0, 0, 1), us=us, vs=vs)
    G = lambda u, v: foot + v3((u, 0, 0)) + up * v - nn * 0.014
    skin(N, G, o, p_((46, 47, 47), [["sling_rear"]], s="canvas", density=0.9, **PLAIN), (0, 0, -1), us=[0.0], vs=[0.4])
    band(N, [F(*q) for q in o], [G(*q) for q in o], p_((36, 37, 37), s="canvas", density=0.8), closed=True, out=lambda p: p - (foot + head) / 2 - nn * np.dot(p - (foot + head) / 2, nn))
    for dx in (-0.185, 0.185):
        pipe(N, [(x + dx, 0.846, 0.720), G(dx, 0.10) - nn * 0.016, G(dx, L - 0.05) - nn * 0.016], 0.013, frame, sides=6)
    h = head + up * 0.110 - nn * 0.004
    box(N, h, (0.250, 0.165, 0.060), p_((34, 35, 35), [["head_rest"]], s="canvas", density=1.2), r=R, ch=0.024)
    for dx in (-0.070, 0.070):
        pipe(N, [head + (dx, -0.030, 0) - nn * 0.016, head + (dx, 0, 0) + up * 0.060 - nn * 0.016], 0.009, STEELP, sides=5)
    # harness: shoulder straps over the back, lap belts to a round buckle on the cushion
    web = p_((66, 68, 66), [["webbing"]], s="canvas", density=1.6)
    for dx in (-0.075, 0.075):
        rail = [F(dx * (1 - 0.35 * t), L * (1.0 - 0.80 * t)) + nn * 0.004 for t in (0, 0.25, 0.5, 0.75, 1.0)]
        band(N, [p - (0.020, 0, 0) for p in rail], [p + (0.020, 0, 0) for p in rail], web, out=nn)
        s = 1 if dx > 0 else -1
        lap = [v3((x + s * 0.186, 0.926, z0 + 0.090)), v3((x + s * 0.120, SEAT_TOP + 0.005, z0 + 0.130)), v3((x + s * 0.030, SEAT_TOP + 0.007, z0 + 0.170))]
        band(N, [p - (0, 0, 0.020) for p in lap], [p + (0, 0, 0.020) for p in lap], web, out=(0, 1, 0))
    cyl(N, (x, SEAT_TOP + 0.002, z0 + 0.172), (x, SEAT_TOP + 0.020, z0 + 0.172), 0.030, p_((70, 72, 72), [["buckle"]], s="metal", density=3.0), n=12, cap0=False)


# ------------------------------------------------------------------ structure behind the seats, overhead

def structure():
    asm("frame")
    tubep = p_((54, 56, 56), s="metal", density=0.8)
    z, y = 0.455, 1.600
    e = S.inward(S.side(z, y), D)
    pipe(N, [(-e[0], y, z), (e[0], y, z)], 0.019, p_((104, 108, 104), s="metal", density=0.9), sides=8)
    for s in (1, -1):
        for a, b in (((0.170, FLOOR, 0.380), (0.135, 2.340, 0.100)), ((0.170, FLOOR, -0.300), (0.135, 2.320, 0.020)), ((e[0] - 0.010, 1.600, 0.450), (0.150, 2.330, 0.110))):
            pipe(N, [v3(a) * (s, 1, 1), v3(b) * (s, 1, 1)], 0.023, tubep, sides=7)
    box(N, (0, 2.322, 0.065), (0.380, 0.060, 0.250), tubep)
    asm("avionics")
    box(N, (0, 1.190, 0.345), (0.290, 0.490, 0.190), p_((40, 41, 42), s="metal", density=0.9), faces={"+z": p_((40, 41, 42), [["rack_face"]], s="metal", density=1.8, unique=True), "+x": p_((44, 45, 46), [["louvre", 8]], s="metal", density=0.9), "-x": p_((44, 45, 46), [["louvre", 8]], s="metal", density=0.9)}, skip=("-y",))
    box(N, (0, 1.450, 0.340), (0.240, 0.030, 0.150), p_((60, 62, 60), s="canvas"))
    asm("overhead")
    c, r = v3((0, 2.296, 0.235)), rot(0, 38, 0)
    box(N, c, (0.330, 0.130, 0.090), p_((40, 41, 42), s="metal", density=0.9), r=r, faces={"+z": p_((38, 39, 40), [["overhead"]], s="metal", density=3.0, unique=True)})
    on = lambda u, v, h=0.0: c + r @ v3((-u, v, 0.045 + h))
    n, t = r @ v3((0, 0, 1)), r @ v3((0, 1, 0))
    for k in range(6):
        toggle(-0.120 + 0.048 * k, 0.030, 1 if k % 3 else -1, on, n, t)
    for u, p in ((-0.075, YELLOWP), (0.075, REDP)):            # fuel shut-off and rotor brake: T handles
        a = on(u, -0.028)
        pipe(N, [a, a + n * 0.055], 0.0055, STEELP, sides=5)
        pipe(N, [a + n * 0.057 - (0.030, 0, 0), a + n * 0.057 + (0.030, 0, 0)], 0.0095, p, sides=7)
    asm("looms")
    for s in (1, -1):
        run = [S.inward(S.tube(0.62 + 0.03 * k, z), D + 0.012) * (s, 1, 1) for k, z in enumerate((0.300, 0.050, -0.200, -0.450, -0.610))]
        pipe(N, run, 0.0095, BLACKP, sides=5)
        g = [S.inward(S.side(a, b), D + q) * (s, 1, 1) for a, b, q in ((0.318, 1.880, -0.014), (0.330, 1.860, 0.055), (0.386, 1.660, 0.055), (0.398, 1.640, -0.014))]
        pipe(N, g, 0.010, BLACKP, sides=6)
    asm("extinguisher")
    p = S.inward(S.side(0.590, 1.180), D + 0.052) * (-1, 1, 1)
    cyl(N, p - (0, 0.130, 0), p + (0, 0.105, 0), 0.043, p_((176, 34, 28), [["bottle"]], s="paint", density=1.8, unique=True), n=12)
    cyl(N, p + (0, 0.105, 0), p + (0, 0.135, 0), 0.020, BLACKP, n=8, r1=0.016, cap0=False)
    box(N, p + (0, 0.142, 0.020), (0.018, 0.014, 0.075), BLACKP)
    for q in (-0.070, 0.055):
        cyl(N, p + (0, q - 0.008, 0), p + (0, q + 0.008, 0), 0.046, STEELP, n=12)
        box(N, p + (-0.045, q, 0), (0.030, 0.011, 0.040), STEELP)


def cabin():
    """Ammunition cans filling the rear half of each rear door, chutes up their faces and down to the guns; kit on the bulkhead."""
    can, lid = (44, 46, 43), p_((50, 52, 48), s="metal", density=0.9)
    for s in (1, -1):
        asm("ammo_can")
        x0, x1, z0, z1, y1 = 0.150, 0.600, -0.600, -0.160, 1.660
        body = p_(can, [["can_side"]], s="metal", density=0.9)
        c = v3((s * (x0 + x1) / 2, (FLOOR + y1) / 2, (z0 + z1) / 2))
        box(N, c, (x1 - x0, y1 - FLOOR, z1 - z0), body, faces={"+x" if s > 0 else "-x": p_(can, [["can_face"]], s="metal", density=2.0, unique=s > 0), "+z": p_(can, [["can_front"]], s="metal", density=1.1)}, skip=("-y", "-z"))
        box(N, c + (0, (y1 - FLOOR) / 2 + 0.012, 0), (x1 - x0 + 0.016, 0.026, z1 - z0 + 0.016), lid, faces={"+y": p_((50, 52, 48), [["can_lid"]], s="metal", density=1.2)})
        q = v3((s * (x1 + 0.004), 1.330, -0.380))
        loop = [q + (s * a, b, d) for a, b, d in ((0.0, 0.010, -0.085), (0.030, 0.004, -0.075), (0.042, -0.014, 0.0), (0.030, 0.004, 0.075), (0.0, 0.010, 0.085))]
        pipe(N, loop, 0.0085, p_((150, 130, 78), s="metal", density=1.2), sides=6)
        for d in (-0.085, 0.085):
            box(N, q + (0, 0.010, d), (0.010, 0.040, 0.030), p_((140, 122, 74), s="metal"))
        asm("feed_chute")
        gx, gy = O.GUN
        path = [(0.520, 1.700, -0.230), (0.600, 1.716, -0.215), (0.668, 1.680, -0.205), (0.694, 1.600, -0.205), (0.700, 1.400, -0.205), (0.708, 1.180, -0.205), (0.742, 1.060, -0.215), (0.830, 1.000, -0.235), (0.940, 0.984, -0.250)]
        rings = []
        for i, p in enumerate(path):
            d = norm(v3(path[min(i + 1, len(path) - 1)]) - v3(path[max(i - 1, 0)]))
            side = norm(np.cross(d, (0, 0, 1)))
            rings.append(section(v3(p) * (s, 1, 1), side * (s, 1, 1), (0, 0, 1), 0.030, 0.100, 0.008, 1))
        loft(N, rings, p_((58, 59, 58), [["chute"]], s="metal", density=1.4, **PLAIN), smoothed=0.3)
        # through the plank to the gun's feeder
        box(N, (s * 0.955, O.PLANK_Y + 0.016, -0.250), (0.080, 0.034, 0.124), p_((50, 51, 50), s="metal"), skip=("-y",))
        loft(N, [section((s * a, b, -0.262), (1, 0, 0), (0, 0, 1), 0.030, 0.100, 0.008, 1) for a, b in ((0.955, O.PLANK_Y - 0.030), (0.980, 0.830), (1.030, 0.740), (gx - 0.110, gy + 0.060))], p_((58, 59, 58), [["chute"]], s="metal", density=1.4, **PLAIN), smoothed=0.3)
        asm("plank_pad")
        ring = lambda y, e: [v3((s * a, y, b)) for a, b in rounded([(0.850 + e, -0.120 + e), (1.150 - e, -0.120 + e), (1.150 - e, 0.320 - e), (0.850 + e, 0.320 - e)], 0.030, 2)]
        loft(N, [ring(O.PLANK_Y, 0.0), ring(O.PLANK_Y + 0.016, 0.0), ring(O.PLANK_Y + 0.022, 0.012)], p_((44, 46, 42), [["pad"]], s="canvas", density=1.0), caps=(False, True), smoothed=0.4)
        strap = [v3((s * a, b, 0.330)) for a, b in ((0.600, FLOOR + 0.004), (0.760, 0.996), (0.850, O.PLANK_Y + 0.030), (0.990, O.PLANK_Y + 0.026))]
        band(N, [p - (0, 0, 0.020) for p in strap], [p + (0, 0, 0.020) for p in strap], p_((104, 100, 78), [["webbing"]], s="canvas", density=1.4), out=(0, 1, 0), smoothed=True)
    asm("kit")
    z = S.Z_BACK + 0.060
    box(N, (0.0, 1.860, z), (0.300, 0.200, 0.110), p_((134, 118, 84), [["medic_bag"]], s="canvas", density=1.6, unique=True), ch=0.026, skip=("-z",))
    box(N, (0.0, 1.240, -0.380), (0.290, 0.560, 0.300), p_((52, 55, 48), [["soft_bag"]], s="canvas", density=0.8), ch=0.030, skip=("-y",))
    for x in (-0.085, 0.085):
        box(N, (x, 1.245, -0.228), (0.030, 0.540, 0.006), p_((104, 100, 78), [["webbing"]], s="canvas", density=1.2))


# ------------------------------------------------------------------ controls

def control(name, pivot):
    MOVED[name] = [float(q) for q in pivot]


def hand(node, name, seat_, which, p, kind="hand"):
    HANDS[name] = {"parent": node, "seat": seat_, "kind": kind, "which": which, "at": [float(q) for q in p]}


def controls():
    black, steel = p_((38, 39, 40), s="metal", density=1.2), p_((58, 60, 61), s="metal", density=1.0)
    for side, stick, coll, seat_ in ((-1, "stick", "collective", "sighting_system"), (1, "stick_2", "collective_2", "seat2")):
        x = side * SEAT_X
        asm("cyclic")
        b = v3((x, 0.800, 1.185))
        control(stick, b)
        turned = O.turned
        turned(N, b - (0, 0.020, 0), (0, 1, 0), [(0.0, -0.002), (0.052, 0.0), (0.050, 0.014), (0.036, 0.030), (0.030, 0.052), (0.012, 0.056)], BLACKP, 12)
        # the torque tube both sticks stand on, carried by the console
        pipe(N, [(side * 0.140, 0.790, 1.185), (side * 0.440, 0.790, 1.185)], 0.020, steel, sides=8)
        pipe(stick, [b, b + (0, 0.110, 0.022), b + (0, 0.250, 0.020), b + (0, 0.350, -0.022), b + (0, 0.422, -0.075), b + (0, 0.460, -0.088)], 0.0165, steel, sides=8)
        # grip after the photograph: waisted, its head swept forward with the buttons on the pilot's side
        g = b + v3((0, 0.450, -0.088))
        up, fw = norm((0, 1, -0.10)), norm((0, 0.10, 1))
        loft(stick, [section(g + up * h + fw * f, (1, 0, 0), fw, w, e, min(w, e) * 0.42, 2) for h, f, w, e in ((0.0, 0.0, 0.040, 0.042), (0.030, 0.002, 0.036, 0.044), (0.075, 0.000, 0.037, 0.048), (0.110, 0.006, 0.046, 0.058), (0.136, 0.014, 0.060, 0.072), (0.156, 0.018, 0.052, 0.060))],
             p_((34, 35, 36), [["grip"]], s="rubber", density=2.2), smoothed=0.5)
        box(stick, g + up * 0.128 + fw * 0.052, (0.026, 0.030, 0.030), p_((126, 78, 54), s="vinyl", density=1.6))
        for dx, h, c in ((-0.016, 0.142, (176, 36, 30)), (0.014, 0.146, (60, 62, 62)), (0.0, 0.118, (176, 36, 30))):
            q = g + up * h - fw * 0.016 + (dx, 0, 0)
            cyl(stick, q, q - fw * 0.014, 0.0068, p_(c, s="paint", density=2.0), n=7, cap0=False)
        hand(stick, "hand_" + stick, seat_, "right", g + up * 0.080 - fw * 0.030)
        asm("collective")
        cx = side * SEAT_X + 0.242
        cx = min(cx, 0.600)
        b = v3((cx, 0.862, 0.660))
        control(coll, b)
        box(N, (cx - 0.004, 0.846, 0.655), (0.026, 0.056, 0.080), black)
        if side < 0:                                           # its bracket off the console
            box(N, (-0.110, 0.846, 0.680), (0.030, 0.040, 0.050), black)
        e = b + v3((0, 0.150, 0.270))
        d = norm(e - b)
        pipe(coll, [b, e], 0.0125, steel, sides=8)
        cyl(coll, e - d * 0.012, e + d * 0.105, 0.0185, p_((34, 35, 36), [["throttle_grip"]], s="rubber", density=2.2), n=10)
        q = e + d * 0.132 + (0, 0.006, 0)
        box(coll, q, (0.044, 0.052, 0.060), p_((34, 35, 36), s="metal", density=1.4), r=np.column_stack([v3((1, 0, 0)), norm(np.cross(d, (1, 0, 0))), d]), faces={"+z": p_((34, 35, 36), [["collective_head"]], s="metal", density=4.0)}, ch=0.0)
        cyl(coll, q + (0, 0.024, -0.006), q + (0, 0.036, -0.010), 0.007, REDP, n=7, cap0=False)
        hand(coll, "hand_" + coll, seat_, "left", e + d * 0.110 + (0, 0.020, 0))
    asm("pedals")
    pivot = v3((0.0, 1.205, 1.535))                             # hung from a shaft between the column and the door frame
    for name, o, which in (("pedal_l", 0.100, "left"), ("pedal_r", -0.100, "right")):
        control(name, pivot)
        for side, seat_ in ((-1, "sighting_system"), (1, "seat2")):
            x = side * SEAT_X + o
            pipe(name, [(x, 1.205, 1.535), (x, 1.110, 1.540), (x, 1.045, 1.505)], 0.0105, steel, sides=6)
            box(name, (x, 1.025, 1.490), (0.092, 0.115, 0.014), p_((62, 63, 64), s="metal"), r=rot(0, 12, 0), faces={"-z": p_((62, 63, 64), [["pedal"]], s="metal", density=2.4)})
            hand(name, "foot_%s_%s" % (name, seat_), seat_, which, (x, 1.020, 1.470), "foot")
    for side in (1, -1):
        x = side * SEAT_X
        e = float(S.x_at(1.205, 1.535)) - D
        cyl(N, (side * 0.150, 1.205, 1.535), (side * (e - 0.004), 1.205, 1.535), 0.0145, p_((110, 112, 112), s="metal"), n=7)
        box(N, (side * (e - 0.006), 1.205, 1.535), (0.022, 0.060, 0.050), black)
        # push rods from the pedals down through the floor
        for o in (0.060, -0.060):
            pipe(N, [(x + o, 1.180, 1.548), (x + o * 0.6, 0.900, 1.500), (x * 0.72 + o * 0.4, WELL + 0.016, 1.320)], 0.0065, p_((120, 122, 122), s="metal"), sides=5)


def build():
    SCREENS.clear(), MOVED.clear(), HANDS.clear()
    shell()
    column()
    console()
    seat(1)
    seat(-1)
    structure()
    cabin()
    controls()
    return {**MOVED, "hands": dict(HANDS)}, dict(SCREENS)

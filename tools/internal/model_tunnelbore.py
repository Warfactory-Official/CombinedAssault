"""Tunnel Bore: full-face cutterhead on a round shield, cab to port, muck conveyor to starboard, power pack behind, crawler tracks.

    blender -b --factory-startup --python "$PWD/tools/internal/model_tunnelbore.py" -- <work dir>
    python3 tools/internal/tunnelbore_paint.py <work dir> [--out dir]

Free design. Bound by the dig zone (x +-1.31, y -.30..2.09, z ..4.73): 3x3 cells => all below y 2.48, eye above the shield's rim.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402
import ural_outer as O  # noqa: E402
import ural_cab as UC  # noqa: E402
from truck_kit import K, asm, band, box, cyl, disc, grown, lathe, loft, norm, paint, pipe, rim, rot, rounded, section, skin, v3  # noqa: E402
from ural_outer import BLACKP, CHASSISP, DARKP, GLASSP, PLAIN, RUBBERP, STEELP, dense, part, turned  # noqa: E402

W, HH = 2720, 1360
H, N = "hull", "interior"
ORANGE, CREAM, IRON, GREY = (170, 102, 48), (196, 190, 170), (104, 103, 98), (118, 121, 116)


def hull(d=(), c=ORANGE, density=1.0, **kw):
    return paint(c, "flat2", list(d), density=density, body=True, **{"dirt": 1.0, **kw})


def inner(d=(), c=GREY, density=0.9, **kw):
    return paint(c, "flat2", list(d), density=density, dirt=0.15, **kw)


IRONP = part(IRON, s="metal", density=0.9, dirt=0.7)
TOOTHP = part((132, 130, 122), s="metal", density=0.9, dirt=0.3)
CREAMP = hull(c=CREAM, density=0.8)

# ------------------------------------------------------------------ cutterhead

AX = v3((0, 0.88, 0))                       # the head's axis
FACE_R, HEAD_R = 1.12, 1.19


def dome(r):
    return 4.00 - 0.20 * (r / FACE_R) ** 2.4


def on_face(u, v):
    return v3((u, AX[1] + v, dome(math.hypot(u, v))))


def polar(a, r):
    return math.cos(a) * r, math.sin(a) * r


def frame(a):
    """Columns: outward along the face, round it, forward."""
    return rot(0, 0, math.degrees(a))


def head(n):
    asm("cutterhead")
    ring = [polar(2 * math.pi * k / 48, FACE_R) for k in range(48)]
    holes = []
    for k in range(6):
        a, q = k * math.pi / 3, []
        for r, w in ((0.50, -0.085), (1.05, -0.135), (1.05, 0.135), (0.50, 0.085)):
            x, y = polar(a, r)
            q.append((x - math.sin(a) * w, y + math.cos(a) * w))
        holes.append(dense(rounded(q, 0.04, 2), 0.20))
    grid = list(np.linspace(-0.96, 0.96, 9))
    skin(n, on_face, ring, part(CREAM, [["cut_face"]], s="flat2", density=1.2, dirt=0.5, body=True), (0, 0, 1), holes=holes, us=grid, vs=grid)
    for h in holes:
        rim(n, on_face, h, 0.17, part((86, 84, 78), s="metal", density=0.8), (0, 0, 1), facing=-1)
    disc(n, AX + (0, 0, 3.66), (0, 0, 1), 1.10, DARKP, 24)
    lathe(n, AX, (0, 0, 1), [(FACE_R, 3.80), (1.165, 3.775), (HEAD_R, 3.72), (HEAD_R, 3.45), (1.15, 3.42), (0.40, 3.42)], part(IRON, [["cut_rim"]], s="metal", density=0.8, dirt=0.9), 48)
    for k in range(18):
        a = 2 * math.pi * k / 18
        m = frame(a)
        box(n, AX + m[:, 0] * (HEAD_R + 0.004) + (0, 0, 3.585), (0.020, 0.170, 0.190), part((120, 118, 110), [["corners", 0.028, 0.010]], s="metal", density=0.8), r=m, skip=("-x",))

    asm("scrapers")
    for k in range(6):
        a = k * math.pi / 3
        m = frame(a)
        for s in (1, -1):
            for j in range(6):
                r = 0.555 + 0.090 * j
                w = np.interp(r, (0.50, 1.05), (0.085, 0.135)) + 0.022
                p = AX + m[:, 0] * r + m[:, 1] * s * w
                p[2] = dome(math.hypot(r, w))
                box(n, p + (0, 0, 0.022), (0.066, 0.052, 0.062), TOOTHP, r=m @ rot(0, s * 24, 0), skip=("-z",))
        # lip along the bucket's outer end
        p = AX + m[:, 0] * 1.073
        box(n, p + (0, 0, dome(1.073) + 0.010), (0.034, 0.250, 0.040), IRONP, r=m, skip=("-z",))

    asm("disc_cutters")
    for k in range(6):
        a = (k + 0.5) * math.pi / 3
        for j, r0 in enumerate((0.485, 0.735, 0.975)):
            r = r0 + 0.030 * (k % 3)
            cutter(n, a, r, dome(r), (0, 0, 1))
        cutter(n, k * math.pi / 3, 1.128, 3.772, (0.62, 0, 0.78))

    asm("hub")
    turned(n, AX, (0, 0, -1), [(0.0, -4.250), (0.055, -4.240), (0.110, -4.150), (0.225, -4.060), (0.330, -4.030), (0.365, -4.005), (0.365, -3.960)], part(IRON, [["hub_cone"]], s="metal", density=1.4, dirt=0.4), 24)
    for k in range(12):
        x, y = polar(2 * math.pi * (k + 0.5) / 12, 0.300)
        cyl(n, AX + (x, y, 4.030), AX + (x, y, 4.062), 0.019, STEELP, n=6)
    for k in range(6):
        a = 2 * math.pi * k / 6
        m = frame(a)
        for r, z in ((0.120, 4.140), (0.215, 4.070)):
            aa = a + (0.5 if r > 0.2 else 0.0)
            m = frame(aa)
            d = norm(m[:, 2] + m[:, 0] * 0.55)
            p = AX + m[:, 0] * r + (0, 0, z)
            cyl(n, p - d * 0.02, p + d * 0.055, 0.026, IRONP, n=8)
            cyl(n, p + d * 0.055, p + d * 0.100, 0.017, TOOTHP, n=8, r1=0.004)


def cutter(n, a, r, z, up):
    """Disc cutter in its saddle: rolls round the head, its axle lies along the radius (tilted at the gauge)."""
    m = frame(a)
    f = norm(m[:, 0] * up[0] + m[:, 2] * up[2])
    e = norm(np.cross(m[:, 1], f))
    q = np.column_stack([e, m[:, 1], f])
    c = AX + m[:, 0] * r + v3((0, 0, z))
    for s in (1, -1):
        box(n, c + e * s * 0.052 + f * 0.016, (0.036, 0.255, 0.056), part((92, 91, 86), [["corners", 0.020, 0.010]], s="metal", density=1.0), r=q, skip=("-z",))
        box(n, c + e * s * 0.056 + f * 0.050, (0.040, 0.082, 0.034), IRONP, r=q, skip=("-z",))
    box(n, c + f * 0.003, (0.070, 0.245, 0.010), DARKP, r=q, skip=("-z", "+x", "-x"))
    lathe(n, c + f * 0.018, e, [(0.045, 0.030), (0.092, 0.024), (0.122, 0.006), (0.122, -0.006), (0.092, -0.024), (0.045, -0.030)], part((146, 143, 134), s="metal", density=1.0, dirt=0.2), 16, up=f)


# ------------------------------------------------------------------ shield and drive

def shield(n):
    asm("shield")
    turned(n, AX, (0, 0, -1), [(1.060, -3.300), (1.060, -3.385), (1.180, -3.390), (HEAD_R, -3.375), (HEAD_R, -2.690), (1.170, -2.655), (1.110, -2.650)], hull([["shield_skin"]], c=CREAM, density=1.0), 48)
    disc(n, AX + (0, 0, 3.32), (0, 0, 1), 1.07, DARKP, 24)
    for z in (2.790, 3.270):
        turned(n, AX, (0, 0, -1), [(HEAD_R - 0.002, -z - 0.036), (1.206, -z - 0.028), (1.206, -z + 0.028), (HEAD_R - 0.002, -z + 0.036)], hull(density=0.7), 48)
    disc(n, AX + (0, 0, 2.650), (0, 0, -1), 1.115, hull([["bulkhead"]], density=0.9), 48, r_in=0.70)
    for k in range(12):
        a = 2 * math.pi * (k + 0.5) / 12
        m = frame(a)
        box(n, AX + m[:, 0] * 0.930 + (0, 0, 2.600), (0.330, 0.028, 0.100), hull(density=0.6), r=m, skip=("+z",))
    asm("drive")
    turned(n, AX + (0, 0, 2.655), (0, 0, -1), [(0.745, 0.0), (0.745, 0.150), (0.700, 0.185), (0.300, 0.185), (0.270, 0.260), (0.0, 0.270)], part(IRON, [["bearing"]], s="metal", density=1.0, dirt=0.8), 32)
    for k in range(6):
        x, y = polar((k + 0.5) * math.pi / 3, 0.500)
        c = AX + (x, y, 2.475)
        turned(n, c, (0, 0, -1), [(0.152, 0.0), (0.152, 0.045), (0.124, 0.050), (0.124, 0.330), (0.100, 0.362), (0.0, 0.368)], hull([["motor_fins"]], c=(64, 84, 92), density=1.2), 14)
        box(n, c + v3((x, y, 0)) * 0.26 + (0, 0, -0.19), (0.085, 0.085, 0.120), BLACKP)
    asm("gussets")
    for s in (1, -1):
        x = sorted((s * 1.010, s * 1.045))
        K.extrude(n, [(1.990, 0.440), (2.665, 0.440), (2.665, 1.300), (2.520, 1.300), (2.010, 0.640)], x[0], x[1], hull([["gusset"]], density=0.9))
        a, b = v3((s * 0.860, 0.520, 1.990)), v3((s * 0.860, 1.050, 2.640))
        d = norm(b - a)
        cyl(n, a, a + d * 0.50, 0.058, hull(c=(64, 84, 92), density=0.8), n=12)
        cyl(n, a + d * 0.49, b, 0.032, part((170, 170, 166), s="metal", density=0.9, dirt=0.1), n=10)
        for p in (a, b - d * 0.03):
            cyl(n, p - (0.050, 0, 0), p + (0.050, 0, 0), 0.052, CHASSISP, n=10)


# ------------------------------------------------------------------ frame, deck, tracks

DECK = 0.450
TX, LOW, TOP, TF, TB = 1.034, -0.331, 0.229, 2.080, -1.468     # track centre line, its loop
RR = (TOP - LOW) / 2                         # loop radius at either end


def outline():
    """Track loop, 14 cm steps, from the front end over the top."""
    c, zf, zb = (TOP + LOW) / 2, TF - RR, TB + RR
    p = [(c - RR * math.cos(a), zf + RR * math.sin(a)) for a in np.linspace(0, math.pi, 7)]
    p += [(TOP, z) for z in np.linspace(zf, zb, 22)[1:-1]]
    p += [(c + RR * math.cos(a), zb - RR * math.sin(a)) for a in np.linspace(0, math.pi, 7)]
    p += [(LOW, z) for z in np.linspace(zb, zf, 22)[1:-1]]
    return [(TX, float(y), float(z)) for y, z in p]


def chassis(n):
    asm("frame")
    box(n, (0, 0.120, 0.500), (1.560, 0.490, 4.240), part((52, 53, 50), [["tub"]], s="metal", density=0.7, dirt=1.3), ch=0.05)
    tread = hull([["tread"]], c=(92, 92, 86), density=1.0, dirt=0.9)
    box(n, (0, DECK - 0.045, 0.320), (2.440, 0.090, 3.960), hull([["deck_edge"]], density=0.8), faces={"+y": tread, "-y": DARKP})
    for s in (1, -1):
        box(n, (s * TX, -0.040, 0.310), (0.170, 0.150, 2.500), hull([["track_beam"]], density=0.8, dirt=1.4), ch=0.03)
        for z in (-0.90, 0.30, 1.55):
            box(n, (s * 0.850, -0.020, z), (0.220, 0.130, 0.180), CHASSISP)
        # tensioner to the idler, guard over the final drive
        cyl(n, (s * TX, -0.040, 1.52), (s * TX, -0.040, 1.72), 0.045, STEELP, n=10)
        turned(n, (s * 0.800, (TOP + LOW) / 2, TB + RR), (s, 0, 0), [(0.200, 0.0), (0.200, 0.060), (0.150, 0.100)], CHASSISP, 16)
    asm("steps")
    for z in (0.960, 1.420):
        box(n, (1.244, 0.160, z), (0.020, 0.560, 0.034), CHASSISP)
    for y in (-0.100, 0.150):
        box(n, (1.244, y, 1.190), (0.062, 0.022, 0.440), hull([["tread"]], c=(92, 92, 86), density=1.0))
    asm("handrail")
    rail = hull(c=(196, 160, 52), density=0.8)
    pipe(n, [(-1.180, DECK, 1.900), (-1.180, 1.000, 1.900), (-1.180, 1.060, 1.840), (-1.180, 1.060, -0.140), (-1.180, 1.000, -0.200), (-1.180, DECK, -0.200)], 0.017, rail, sides=6)
    pipe(n, [(-1.180, 0.760, 1.900), (-1.180, 0.760, -0.200)], 0.012, rail, sides=5)
    for z in (0.50, 1.20):
        pipe(n, [(-1.180, DECK, z), (-1.180, 1.060, z)], 0.014, rail, sides=5)


ROLLERS = [-0.780, -0.324, 0.132, 0.588, 1.044, 1.500]


def running_gear():
    asm("running_gear")
    y = (TOP + LOW) / 2
    iron = part((74, 72, 66), s="metal", density=1.0, dirt=1.1)
    n, c = "wheel_left_sprocket", v3((TX, y, TB + RR))
    lathe(n, c, (1, 0, 0), [(0.0, 0.150), (0.070, 0.145), (0.100, 0.120), (0.110, 0.060), (0.185, 0.045), (0.200, 0.030), (0.200, -0.030), (0.185, -0.045), (0.110, -0.060), (0.0, -0.070)], hull([["sprocket_face"]], density=1.2, dirt=1.2), 20)
    for k in range(12):
        a = 2 * math.pi * k / 12
        m = rot(0, math.degrees(a), 0)
        ring = lambda d, h: [c + m @ v3((e * 0.026, d, t)) for e, t in ((-1, -h), (1, -h), (1, h), (-1, h))]
        loft(n, [ring(0.190, 0.036), ring(0.246, 0.014)], TOOTHP, caps=(False, True), smoothed=0.95)
    n, c = "wheel_left_idler", v3((TX, y, TF - RR))
    lathe(n, c, (1, 0, 0), [(0.0, 0.140), (0.060, 0.136), (0.080, 0.080), (0.190, 0.066), (0.215, 0.090), (0.236, 0.086), (0.236, -0.086), (0.215, -0.090), (0.190, -0.066), (0.0, -0.070)], hull([["sprocket_face"]], density=1.2, dirt=1.2), 20)
    n, c = "wheel_left_road1", v3((TX, LOW + 0.150, ROLLERS[0]))
    lathe(n, c, (1, 0, 0), [(0.0, 0.130), (0.050, 0.126), (0.064, 0.104), (0.116, 0.100), (0.122, 0.084), (0.100, 0.070), (0.100, -0.070), (0.122, -0.084), (0.116, -0.100), (0.0, -0.104)], iron, 14)
    n, c = "wheel_left_roller1", v3((TX, TOP - 0.092, -0.300))
    lathe(n, c, (1, 0, 0), [(0.0, 0.110), (0.030, 0.108), (0.050, 0.090), (0.050, -0.090), (0.0, -0.092)], iron, 10)
    for name, hub, at in (("sprocket", (TX, y, TB + RR), {"sprocket": None}), ("idler", (TX, y, TF - RR), {"idler": None}),
                          ("road1", (TX, LOW + 0.150, ROLLERS[0]), {"road%d" % (i + 1): z for i, z in enumerate(ROLLERS)}), ("roller1", (TX, TOP - 0.092, -0.300), {"roller1": -0.300, "roller2": 0.950})):
        T.copies("wheel_left_" + name, {"wheel_%s_%s" % (e, k): (s * TX, hub[1], hub[2] if z is None else z) for k, z in at.items() for s, e in ((1, "left"), (-1, "right"))}, hub)


def link(n="track_link"):
    """One shoe about the origin, its ground side up (+y)."""
    asm("track_link")
    steel = part((84, 80, 72), [["shoe"]], s="metal", density=1.2, dirt=0.9)
    box(n, (0, 0.004, 0), (0.310, 0.022, 0.140), steel)
    ring = lambda y, h: [v3((x, y, z)) for x, z in ((-0.153, -h), (0.153, -h), (0.153, h), (-0.153, h))]
    loft(n, [ring(0.014, 0.020), ring(0.046, 0.009)], part((150, 146, 134), s="metal", density=1.2, dirt=0.2), caps=(False, True), smoothed=0.95)
    for x in (-0.060, 0.060):
        box(n, (x, -0.022, 0.0), (0.026, 0.034, 0.128), steel)
    cyl(n, (-0.080, -0.022, 0.060), (0.080, -0.022, 0.060), 0.013, STEELP, n=6)


# ------------------------------------------------------------------ power pack, hopper, conveyor, deck gear

PF, PB, PX, PY = -0.320, -1.660, 1.160, 1.320


def power_pack(n):
    asm("power_pack")
    c = 0.080
    for s in (1, -1):
        before = len(K.NODES.get(n, []))
        skin(n, lambda z, y: v3((PX, y, z)), [(PB, DECK), (PF, DECK), (PF, PY - c), (PB, PY - c)], hull([["pack_side"]], density=1.1), (1, 0, 0))
        band(n, [(PX, PY - c, z) for z in (PF, PB)], [(PX - c, PY, z) for z in (PF, PB)], hull(density=0.8), out=(1, 1, 0))
        for z0 in (-0.660, -1.310):
            for k in range(7):
                box(n, (PX + 0.010, 0.660 + 0.062 * k, z0), (0.030, 0.012, 0.400), hull(density=0.6), r=rot(0, 0, -32), skip=("-x",))
        box(n, (PX + 0.008, 0.880, -0.985), (0.018, 0.085, 0.030), BLACKP)
        if s < 0:
            K.NODES[n][before:] = [{**p, "p": [T.flip_x(q) for q in p["p"][::-1]], "n": [T.flip_x(q) for q in p["n"][::-1]], "uv": p["uv"][::-1]} for p in K.NODES[n][before:]]
    skin(n, lambda x, z: v3((x, PY, z)), [(-PX + c, PB), (PX - c, PB), (PX - c, PF), (-PX + c, PF)], hull([["pack_top"]], density=0.9), (0, 1, 0))
    shape = [(-PX, DECK), (PX, DECK), (PX, PY - c), (PX - c, PY), (-PX + c, PY), (-PX, PY - c)]
    grille = rounded([(-0.700, 0.660), (0.700, 0.660), (0.700, 1.230), (-0.700, 1.230)], 0.04, 2)
    skin(n, lambda x, y: v3((x, y, PB)), shape, hull([["pack_rear"]], density=1.1), (0, 0, -1), holes=[grille])
    rim(n, lambda x, y: v3((x, y, PB)), grille, 0.090, hull(density=0.6), (0, 0, -1), facing=-1)
    skin(n, lambda x, y: v3((x, y, PB + 0.088)), grille, part((34, 35, 34), [["radiator"]], s="metal", density=1.0, dirt=0.6, **PLAIN), (0, 0, -1))
    for k in range(8):
        box(n, (0, 0.700 + 0.070 * k, PB + 0.016), (1.400, 0.012, 0.050), hull(density=0.6), r=rot(0, 28, 0), skip=("+x", "-x"))
    skin(n, lambda x, y: v3((x, y, PF)), shape, hull([["pack_front"]], density=0.8), (0, 0, 1))
    asm("rear_end")
    box(n, (0, 0.555, PB - 0.012), (2.300, 0.130, 0.026), part((206, 168, 48), [["hazard"]], s="flat2", density=1.2, dirt=1.0), skip=("+z",))
    for s in (1, -1):
        box(n, (s * 0.960, 0.740, PB - 0.030), (0.230, 0.110, 0.060), BLACKP, faces={"-z": part((150, 30, 24), [["tail_bore"]], s="flat2", density=2.4, dirt=0.3, unique=True, **PLAIN)}, skip=("+z",))
        pipe(n, [(s * 0.500, 0.200, -1.610), (s * 0.500, 0.200, -1.690), (s * 0.500, 0.140, -1.735), (s * 0.500, 0.070, -1.690), (s * 0.500, 0.070, -1.610)], 0.022, CHASSISP, sides=7)
    asm("exhaust")
    rust = part((104, 78, 60), [["scrubber"]], s="metal", density=0.9, dirt=0.6)
    turned(n, (0.830, 1.490, -1.480), (0, 0, 1), [(0.0, 0.0), (0.120, 0.012), (0.140, 0.040), (0.140, 0.720), (0.120, 0.748), (0.0, 0.760)], rust, 16)
    for z in (-1.340, -0.860):
        box(n, (0.830, 1.350, z), (0.200, 0.070, 0.050), CHASSISP)
    pipe(n, [(0.830, 1.600, -1.400), (0.830, 1.900, -1.400), (0.830, 1.975, -1.430), (0.830, 2.010, -1.500)], 0.048, part((92, 74, 60), s="metal", density=0.8), sides=10)
    pipe(n, [(0.830, 1.300, -0.640), (0.830, 1.430, -0.640), (0.830, 1.490, -0.700), (0.830, 1.490, -0.730)], 0.045, rust, sides=10)
    asm("air_cleaner")
    c = (0.360, PY - 0.002, -0.780)
    turned(n, c, (0, 1, 0), [(0.135, 0.0), (0.135, 0.300), (0.120, 0.320), (0.070, 0.330), (0.070, 0.390), (0.150, 0.395), (0.150, 0.440), (0.110, 0.475), (0.0, 0.480)], part((58, 60, 58), [["canister"]], s="metal", density=1.1), 18)
    c = (0.330, PY - 0.002, -1.380)
    turned(n, c, (0, 1, 0), [(0.075, 0.0), (0.075, 0.030), (0.090, 0.034), (0.090, 0.070), (0.070, 0.082), (0.0, 0.086)], part((150, 40, 30), [["fuelcap"]], s="metal", density=1.6), 14)


def hopper(n):
    asm("hopper")
    lo = lambda y, d: [v3((x, y, z)) for x, z in ((-1.060 + d, -1.500 + d), (-0.140 - d, -1.500 + d), (-0.140 - d, -0.540 - d), (-1.060 + d, -0.540 - d))]
    hi = lambda y, d: [v3((x, y, z)) for x, z in ((-1.140 + d, -1.620 + d), (-0.030 - d, -1.620 + d), (-0.030 - d, -0.400 - d), (-1.140 + d, -0.400 - d))]
    y0, y1 = PY, 1.900
    loft(n, [lo(y0, 0), hi(y1, 0)], hull([["hopper_side"]], density=1.0), caps=(False, False), smoothed=0.9)
    mid = v3((-0.58, 1.75, -1.02))
    loft(n, [hi(y1, 0.022), lo(y0 + 0.05, 0.022)], part((120, 104, 82), [["worn_steel"]], s="metal", density=0.8, dirt=0.8), caps=(False, False), smoothed=0.9, out=lambda p: mid - p)
    band(n, hi(y1, -0.022), hi(y1, 0.030), hull(density=0.7), closed=True, out=(0, 1, 0), smoothed=False)
    band(n, hi(y1, -0.022), [p - (0, 0.055, 0) for p in hi(y1, -0.022)], hull(density=0.7), closed=True, out=lambda p: (p[0] - mid[0], 0, p[2] - mid[2]), smoothed=False)
    band(n, [p - (0, 0.055, 0) for p in hi(y1, -0.022)], [p - (0, 0.055, 0) for p in hi(y1, 0.004)], hull(density=0.5), closed=True, out=(0, -1, 0), smoothed=False)
    for t in (0.2, 0.5, 0.8):                                  # stiffeners
        for a, b, o in ((0, 1, (0, 0, -1)), (1, 2, (1, 0, 0)), (2, 3, (0, 0, 1)), (3, 0, (-1, 0, 0))):
            p0, p1 = lo(y0, 0)[a] * (1 - t) + lo(y0, 0)[b] * t, hi(y1 - 0.05, 0)[a] * (1 - t) + hi(y1 - 0.05, 0)[b] * t
            d = norm(lo(y0, 0)[b] - lo(y0, 0)[a]) * 0.018
            o = v3(o) * 0.034
            loft(n, [[p - d, p - d + o, p + d + o, p + d] for p in (p0, p1)], hull(density=0.6), smoothed=0.9, caps=(False, False))
    bump = lambda x, z: 1.640 + 0.16 * math.exp(-((x + 0.58) ** 2 + (z + 0.80) ** 2) / 0.10) + 0.022 * math.sin(23 * x + 9 * z) * math.cos(19 * z - 7 * x)
    skin(n, lambda x, z: v3((x, bump(x, z), z)), [(-1.080, -1.540), (-0.085, -1.540), (-0.085, -0.470), (-1.080, -0.470)], part((112, 104, 92), [["muck"]], s="flat2", density=1.0, dirt=0.2, **PLAIN), (0, 1, 0),
         us=np.linspace(-1.0, -0.17, 8), vs=np.linspace(-1.45, -0.56, 9), flatshade=True)


BELT_A, BELT_B, BX = v3((-0.620, 1.480, 2.700)), v3((-0.620, 2.050, -0.500)), 0.250


def conveyor(n):
    asm("conveyor")
    t = norm(BELT_B - BELT_A)
    m = np.column_stack([(-1, 0, 0), norm(np.cross(t, (-1, 0, 0))), t])
    if m[1, 1] < 0:
        m = np.column_stack([(1, 0, 0), norm(np.cross(t, (1, 0, 0))), t])
    up, L, c = m[:, 1], float(np.linalg.norm(BELT_B - BELT_A)), (BELT_A + BELT_B) / 2
    belt = part((44, 43, 41), [["belt"]], s="rubber", density=0.9, dirt=0.9)
    box(n, c, (2 * BX, 0.016, L), belt, r=m, skip=("+x", "-x"))
    box(n, c - up * 0.120, (2 * BX, 0.012, L), belt, r=m, skip=("+x", "-x"))
    for s in (1, -1):
        box(n, c + (s * (BX + 0.022), 0, 0) - up * 0.030, (0.030, 0.200, L), hull([["channel"]], density=0.9), r=m)
        # skirt boards lean out over the belt
        a, b = BELT_A + up * 0.068, BELT_B + up * 0.068
        p = lambda q, x, h: q + v3((s * x, 0, 0)) + up * h
        loft(n, [[p(q, BX + 0.010, 0), p(q, BX + 0.050, 0.095), p(q, BX + 0.066, 0.090), p(q, BX + 0.030, 0)] for q in (a - t * 0.10 + t * 0.12, b - t * 0.10)], hull(density=0.7), smoothed=0.9)
        cyl(n, BELT_B + (s * (BX + 0.030), -0.060, 0), BELT_B + (s * (BX + 0.075), -0.060, 0), 0.055, CHASSISP, n=12)
    for k in range(7):
        q = BELT_A + t * (0.30 + 0.42 * k) - up * 0.052
        cyl(n, q - (BX, 0, 0), q + (BX, 0, 0), 0.030, STEELP, n=8)
    h = "conveyor_head"
    cyl(h, BELT_B - (BX - 0.004, 0.060, 0), BELT_B + (BX - 0.004, -0.060, 0), 0.066, part((48, 47, 45), [["lagging"]], s="rubber", density=1.0), n=14)
    box(n, BELT_B - up * 0.165 - t * 0.16, (0.480, 0.030, 0.110), CHASSISP, r=m)
    asm("conveyor_legs")
    for z in (1.850, 0.840, -0.230):
        y = float(np.interp(-z, (-BELT_A[2], -BELT_B[2]), (BELT_A[1], BELT_B[1]))) - 0.130
        for s in (1, -1):
            box(n, (BELT_A[0] + s * 0.272, (DECK + y) / 2, z), (0.050, y - DECK, 0.050), CHASSISP, skip=("+y", "-y"))
            box(n, (BELT_A[0] + s * 0.272, DECK + 0.008, z), (0.120, 0.016, 0.120), CHASSISP)
        box(n, (BELT_A[0], y - 0.03, z), (0.560, 0.050, 0.045), CHASSISP)


def deck_gear(n):
    asm("hydraulics")
    box(n, (-0.620, 0.800, 1.350), (0.900, 0.700, 0.640), hull([["tank_bore"]], c=(64, 84, 92), density=1.0), ch=0.04, skip=("-y",))
    turned(n, (-0.860, 1.148, 1.500), (0, 1, 0), [(0.060, 0.0), (0.060, 0.030), (0.045, 0.045), (0.0, 0.048)], STEELP, 12)
    cyl(n, (-0.380, 1.140, 1.350), (-0.380, 1.280, 1.350), 0.070, part((190, 184, 168), [["canister"]], s="metal", density=1.0), n=14)
    box(n, (-0.620, 0.660, 0.560), (0.620, 0.420, 0.300), part((78, 80, 78), [["corners", 0.03, 0.012]], s="metal", density=0.9), ch=0.03, skip=("-y",))
    for k in range(5):
        x = -0.840 + 0.110 * k
        cyl(n, (x, 0.870, 0.500), (x, 0.940, 0.500), 0.030, STEELP, n=8)
        path = [(x, 0.900, 0.700), (x, 0.980, 0.780), (x, 1.200, 1.000), (x + 0.02, 1.250, 1.300), (x + 0.03, 1.230, 1.700), (x * 0.7 - 0.05, 1.120 - 0.05 * k, 2.080), (x * 0.6, 1.060 - 0.05 * k, 2.200)]
        pipe(n, [(x, 0.780, 0.700)] + path, 0.018, RUBBERP, sides=6)
    box(n, (-0.620, 0.800, 0.060), (0.860, 0.700, 0.420), hull([["cabinet"]], c=CREAM, density=1.1), ch=0.03, skip=("-y",))
    asm("cable_reel")
    c = v3((0.640, 0.815, 0.030))
    for s in (1, -1):
        turned(n, c + (s * 0.270, 0, 0), (s, 0, 0), [(0.292, -0.012), (0.300, 0.0), (0.292, 0.012), (0.110, 0.012), (0.090, 0.030), (0.0, 0.032)], hull([["reel_side"]], c=(196, 160, 52), density=1.0), 20)
        turned(n, c + (s * 0.258, 0, 0), (-s, 0, 0), [(0.292, 0.0), (0.0, 0.0)], CHASSISP, 20)
        loft(n, [[c + v3((s * x, y, z)) for x, z in ((0.310, -w), (0.350, -w), (0.350, w), (0.310, w))] for y, w in ((0.040, 0.050), (-0.365, 0.150))], CHASSISP, smoothed=0.9)
    cyl(n, c - (0.258, 0, 0), c + (0.258, 0, 0), 0.215, part((40, 39, 38), [["cable_wound"]], s="rubber", density=1.3, dirt=0.5), n=20, caps=False)
    pipe(n, [c + (0.05, -0.205, -0.06), c + (0.05, -0.215, -0.20), c + (0.05, -0.150, -0.330)], 0.020, RUBBERP, sides=6)


# ------------------------------------------------------------------ cab

X0, X1, ZR, Y0, Y1, YB, CR = 0.020, 1.200, 0.420, 0.620, 2.360, 1.250, 0.050
TH = 0.050
lean = lambda y: max(0.0, (y - YB) / (Y1 - YB))
zf = lambda y: 1.950 - 0.160 * lean(y)
xs = lambda y: X1 - 0.060 * lean(y)
front = lambda x, y, d=0.0: v3((x, y, zf(y) - d))
port = lambda z, y, d=0.0: v3((xs(y) - d, y, z))
star = lambda z, y, d=0.0: v3((X0 + d, y, z))
back = lambda x, y, d=0.0: v3((x, y, ZR + d))
at_front = lambda y, d: (zf(y) - d, y)

DOOR = dense(rounded([(0.590, 0.720), at_front(0.720, 0.150), at_front(YB, 0.150), at_front(2.280, 0.150), (0.590, 2.280)], [0.05, 0.05, 0.0, 0.06, 0.06], 3), 0.30)
PANES = {
    "front": dense(rounded([(X0 + 0.095, 1.345), (X1 - 0.100, 1.345), (xs(2.27) - 0.100, 2.270), (X0 + 0.095, 2.270)], 0.05, 3), 0.40),
    "door": dense(rounded([(0.690, 1.320), at_front(1.320, 0.250), at_front(2.190, 0.250), (0.690, 2.190)], 0.05, 3), 0.40),
    "star": dense(rounded([(ZR + 0.130, 1.420), at_front(1.420, 0.170), at_front(2.240, 0.170), (ZR + 0.130, 2.240)], 0.05, 3), 0.40),
    "back": dense(rounded([(X0 + 0.130, 1.420), (X1 - 0.150, 1.420), (X1 - 0.190, 2.240), (X0 + 0.130, 2.240)], 0.05, 3), 0.40),
}


def glazed(n, F, loop, o, glass, depth=TH):
    o = v3(o)
    mid = sum(v3(F(*p)) for p in loop) / len(loop)
    big, small = grown(loop, 0.016), grown(loop, -0.010)
    band(n, [F(*p) + o * 0.001 for p in big], [F(*p) + o * 0.007 for p in loop], RUBBERP, closed=True, out=o)
    band(n, [F(*p) + o * 0.007 for p in loop], [F(*p) + o * 0.003 for p in small], RUBBERP, closed=True, out=o)
    band(n, [F(*p) + o * 0.003 for p in small], [F(*p, depth + 0.002) for p in small], RUBBERP, closed=True, out=lambda p: mid - p)
    band(n, [F(*p, depth + 0.002) for p in small], [F(*p, depth + 0.002) for p in grown(loop, 0.014)], RUBBERP, closed=True, out=-o)
    skin(glass, lambda u, v: F(u, v, 0.018), loop, GLASSP, o)


def cab(n):
    asm("cab_shell")
    side = [(ZR + CR, Y0), (zf(Y0) - CR, Y0), (zf(YB) - CR, YB), (zf(Y1) - CR, Y1), (ZR + CR, Y1)]
    skin(n, front, [(X0 + CR, Y0), (X1 - CR, Y0), (X1 - CR, YB), (xs(Y1) - CR, Y1), (X0 + CR, Y1)], hull([["cab_front"]], density=1.1), (0, 0, 1), holes=[PANES["front"]], vs=[YB])
    skin(n, port, side, hull([["cab_port"]], density=1.1), (1, 0, 0), holes=[DOOR], vs=[YB])
    skin(n, star, side, hull([["cab_star"]], density=1.0), (-1, 0, 0), holes=[PANES["star"]])
    skin(n, back, [(X0 + CR, Y0), (X1 - CR, Y0), (X1 - CR, YB), (xs(Y1) - CR, Y1), (X0 + CR, Y1)], hull([["cab_rear"]], density=1.0), (0, 0, -1), holes=[PANES["back"]], vs=[YB])
    glazed(n, front, PANES["front"], (0, 0, 1), "glass_windshield")
    glazed(n, star, PANES["star"], (-1, 0, 0), "glass_side")
    glazed(n, back, PANES["back"], (0, 0, -1), "glass_rear")
    for sx, sz in ((1, 1), (0, 1), (1, 0), (0, 0)):            # rounded corner posts
        rows = []
        for y in (Y0, YB, Y1):
            cx, cz = (xs(y) - CR if sx else X0 + CR), (zf(y) - CR if sz else ZR + CR)
            a0 = {(1, 1): 0, (0, 1): 90, (0, 0): 180, (1, 0): 270}[sx, sz]
            rows.append([v3((cx + CR * math.cos(math.radians(a0 + 30 * k)), y, cz + CR * math.sin(math.radians(a0 + 30 * k)))) for k in range(4)])
        c = v3(((X1 - CR if sx else X0 + CR), 1.5, (zf(1.5) - CR if sz else ZR + CR)))
        loft(n, rows, hull(density=0.8), closed=False, smoothed=0.3, out=lambda p, c=c: (p[0] - c[0], 0, p[2] - c[2]))
    band(n, [port(*p) for p in DOOR], [port(*p, TH + 0.004) for p in DOOR], hull(density=0.6, dirt=0.4), closed=True, out=lambda p: (0, 1.50 - p[1], 1.15 - p[2]))
    stop = grown(DOOR, -0.022)
    band(n, [port(*p, TH) for p in DOOR], [port(*p, TH) for p in stop], RUBBERP, closed=True, out=(1, 0, 0))
    asm("cab_base")
    box(n, ((X0 + X1) / 2, 0.532, 1.185), (1.120, 0.180, 1.460), part((50, 51, 48), [["corners", 0.05, 0.014]], s="metal", density=0.8, dirt=1.2), skip=("-y", "+y"))
    skin(n, lambda x, z: v3((x, Y0, z)), [(X0, ZR), (X1, ZR), (X1, 1.950), (X0, 1.950)], DARKP, (0, -1, 0))
    asm("cab_roof")
    c = lambda y, z=1.130: ((X0 + 1.140) / 2, y, z)
    rings = [section(c(y, 1.130 + dz), (1, 0, 0), (0, 0, 1), 1.150 + g, 1.500 + g + 2 * dz, 0.09, 3) for y, g, dz in ((2.345, -0.02, 0.0), (2.360, 0.07, 0.03), (2.415, 0.07, 0.03), (2.462, -0.05, 0.02))]
    loft(n, rings, hull([["roof_edge_b"]], density=0.8), caps=(hull(density=0.5), hull([["cab_roof"]], density=1.0)), smoothed=0.5)
    asm("cab_lamps")
    for x in (0.190, 0.970):
        turned(n, (x, 2.395, 1.900), (0, 0, 1), [(0.0, -0.01), (0.060, 0.0), (0.072, 0.020), (0.072, 0.070), (0.062, 0.074)], BLACKP, 16)
        disc(n, (x, 2.395, 1.968), (0, 0, 1), 0.064, part((214, 214, 204), [["roundlens", 0.064]], s="glass", density=2.2, dirt=0.2, **PLAIN), 16)
    turned(n, (0.300, 2.458, 0.620), (0, 1, 0), [(0.062, 0.0), (0.062, 0.022), (0.048, 0.026)], BLACKP, 14)
    turned(n, (0.300, 2.458, 0.620), (0, 1, 0), [(0.047, 0.024), (0.047, 0.066), (0.034, 0.082), (0.0, 0.086)], part((222, 122, 34), s="glass", density=1.6, dirt=0.1), 14)
    asm("cab_fittings")
    a, b = front(0.330, 1.300) + (0, 0, 0.014), front(0.640, 1.840) + (0, 0, 0.022)     # wiper
    cyl(n, a - (0, 0, 0.02), a + (0, 0, 0.018), 0.018, BLACKP, n=8)
    pipe(n, [a + (0, 0, 0.012), b], 0.008, BLACKP, sides=5)
    pipe(n, [front(0.500, 1.640) + (0, 0, 0.013), front(0.780, 2.040) + (0, 0, 0.013)], 0.009, RUBBERP, sides=5)
    for z in (0.520,):
        pipe(n, [port(z, 1.150) - (0.005, 0, 0), port(z, 1.150) + (0.045, 0, 0), port(z, 1.900) + (0.045, 0, 0), port(z, 1.900) - (0.005, 0, 0)], 0.013, hull(c=(196, 160, 52), density=0.8), sides=6)


def door():
    name = "door_l"
    asm(name)
    o = v3((1, 0, 0))
    leaf = grown(DOOR, -0.006)
    skin(name, port, leaf, hull([["door_bore"]], density=1.2), o, holes=[PANES["door"]], vs=[YB])
    band(name, [port(*p) for p in leaf], [port(*p, TH - 0.004) for p in leaf], hull(density=0.6, dirt=0.4), closed=True, out=lambda p: (0, p[1] - 1.50, p[2] - 1.15))
    glazed(name, port, PANES["door"], o, name + "@glass", TH - 0.004)
    for y in (0.900, 1.180, 1.950):
        z = zf(y) - 0.150
        cyl(name, port(z, y - 0.045) + (0.010, 0, 0), port(z, y + 0.045) + (0.010, 0, 0), 0.016, BLACKP, n=8)
    c = port(0.690, 1.200)
    box(name, c + (0.004, 0, 0.02), (0.012, 0.075, 0.140), BLACKP)
    pipe(name, [c + (0.005, 0, 0.070), c + (0.040, 0, 0.060), c + (0.040, 0, -0.030), c + (0.005, 0, -0.040)], 0.010, STEELP, sides=6)
    name = "door_l_in"
    asm(name)
    skin(name, lambda z, y: port(z, y, TH), leaf, inner([["door_lining"]], density=1.0), (-1, 0, 0), holes=[PANES["door"]], vs=[YB])
    q = lambda z, y, d: port(z, y, TH + d)
    pipe(name, [q(0.800, 1.230, 0), q(0.800, 1.230, 0.045), q(1.250, 1.230, 0.045), q(1.250, 1.230, 0)], 0.012, BLACKP, sides=6)
    box(name, q(0.680, 1.180, 0.012), (0.024, 0.030, 0.090), STEELP)
    return {"door_l": [X1, 1.200, zf(Y0) - 0.150]}, {"door_l": {"": [X1 + 0.040, 1.200, 0.700], "_in": [X1 - 0.090, 1.200, 0.760]}}


# ------------------------------------------------------------------ inside the cab

EYE = (0.610, 2.100, 0.980)
FLOOR = EYE[1] - 1.336
CX = EYE[0]


def inside():
    n = N
    asm("cab_lining")
    z0, z1, x0 = ZR + TH, lambda y: zf(y) - TH, X0 + TH
    x1 = lambda y: xs(y) - TH
    top = 2.340
    fr = [(x0, FLOOR), (x1(FLOOR), FLOOR), (x1(YB), YB), (x1(top), top), (x0, top)]
    sd = [(z0, FLOOR), (z1(FLOOR), FLOOR), (z1(YB), YB), (z1(top), top), (z0, top)]
    skin(n, lambda x, y: front(x, y, TH), fr, inner([["lining"]]), (0, 0, -1), holes=[PANES["front"]], vs=[YB])
    skin(n, lambda x, y: back(x, y, TH), fr, inner([["lining"]]), (0, 0, 1), holes=[PANES["back"]], vs=[YB])
    skin(n, lambda z, y: star(z, y, TH), sd, inner([["lining"]]), (1, 0, 0), holes=[PANES["star"]])
    low = [(z, max(y, FLOOR)) for z, y in DOOR]
    skin(n, lambda z, y: port(z, y, TH + 0.006), sd, inner(), (-1, 0, 0), holes=[grown(DOOR, -0.022)], vs=[YB])
    skin(n, lambda x, z: v3((x, FLOOR, z)), [(x0, z0), (x1(FLOOR), z0), (x1(FLOOR), z1(FLOOR)), (x0, z1(FLOOR))], part((44, 44, 43), [["ribmat_fine"]], s="rubber", density=0.9, dirt=0.3), (0, 1, 0))
    skin(n, lambda x, z: v3((x, top - 0.004, z)), [(x0, z0), (x1(top), z0), (x1(top), z1(top)), (x0, z1(top))], inner([["headlining"]], c=(150, 148, 138), density=0.8), (0, -1, 0))
    box(n, (CX, top - 0.018, 1.250), (0.220, 0.028, 0.100), BLACKP, faces={"-y": part((232, 228, 206), [["dome_light"]], s="glass", density=2.0, dirt=0)}, skip=("+y",))

    asm("console")
    K.extrude(n, [(1.880, 0.980), (1.700, 1.040), (1.600, 1.200), (1.720, 1.380), (1.880, 1.350)], x0 + 0.02, 1.120, inner(c=(66, 69, 68), density=1.0))
    r = np.column_stack([(-1, 0, 0), (0, 0.832, 0.555), (0, 0.555, -0.832)])
    c = v3((0, 1.290, 1.660))
    black = (38, 39, 40)
    box(n, c + (CX, 0, 0) + r[:, 2] * 0.006, (0.272, 0.212, 0.016), part(black, s="metal", density=1.2, dirt=0), r=r, skip=("-z",))
    dials = [K.dial(-0.072, 0.036, 0.030, 0.55), K.dial(0.0, 0.036, 0.030, 0.35), K.dial(0.072, 0.036, 0.030, 0.7)] + [K.switch(-0.090 + 0.045 * k, -0.045, 0.024) for k in range(5)]
    lamps = [K.lamp(-0.080 + 0.040 * k, 0.066, col, 0.009) for k, col in enumerate((K.GREEN, K.GREEN, K.AMBER, (70, 24, 20), (70, 24, 20)))]
    keys = [K.knob(-0.070, 0.012, 0.020), K.knob(0.0, 0.012, 0.020), K.knob(0.070, 0.012, 0.020)] + [K.switch(-0.090 + 0.045 * k, -0.052, 0.024) for k in range(5)]
    box(n, c + (CX + 0.280, 0, 0) + r[:, 2] * 0.004, (0.250, 0.190, 0.012), part(black, dials, s="metal", density=2.2, dirt=0, unique=True), r=r, skip=("-z",))
    box(n, c + (CX - 0.280, 0, 0) + r[:, 2] * 0.004, (0.250, 0.190, 0.012), part(black, lamps + keys, s="metal", density=2.2, dirt=0, unique=True), r=r, skip=("-z",))
    s = v3((CX, 0, 0)) + c + r[:, 2] * 0.0165
    quad = [s + r[:, 0] * a * 0.120 + r[:, 1] * b * 0.093 for a, b in ((-1, 1), (1, 1), (1, -1), (-1, -1))]
    screens = {"dash": [{"uv": [0, 0, 1, 1], "at": [q.tolist() for q in quad], "n": r[:, 2].tolist()}]}

    asm("seat")
    top = EYE[1] - 1.017
    UC.cushion(CX - 0.235, CX + 0.235, 0.740, 1.190, top, 0.110, "seat_top")
    UC.backrest(CX - 0.225, CX + 0.225, top - 0.010, 1.690, 0.760, 0.060, "seat_back_u")
    K.box(n, (CX, 1.790, 0.690), (0.250, 0.130, 0.070), part((38, 38, 39), s="vinyl", density=1.0, dirt=0), ch=0.024)
    for x in (-0.070, 0.070):
        cyl(n, (CX + x, 1.660, 0.690), (CX + x, 1.740, 0.690), 0.009, STEELP, n=6)
    box(n, (CX, FLOOR + 0.095, 0.960), (0.300, 0.190, 0.300), part((36, 36, 37), [["bellows"]], s="rubber", density=1.2, dirt=0.2), skip=("-y", "+y"))
    box(n, (CX, FLOOR + 0.010, 0.960), (0.420, 0.020, 0.460), CHASSISP, skip=("-y",))
    box(n, (CX, top - 0.120, 0.965), (0.440, 0.030, 0.420), CHASSISP)
    pivots = {}
    asm("arm_consoles")
    for e, sx in (("l", 1), ("r", -1)):
        x = CX + sx * 0.345
        box(n, (x, 1.170, 1.030), (0.120, 0.090, 0.420), part((46, 47, 48), s="metal", density=1.2, dirt=0), faces={"+y": part((40, 41, 42), [["arm_top"]], s="metal", density=1.8, dirt=0)}, ch=0.024)
        box(n, (x - sx * 0.02, (FLOOR + 1.125) / 2, 0.930), (0.060, 1.125 - FLOOR, 0.140), CHASSISP, skip=("-y",))
        lever = "tiller_" + e
        p = v3((x, 1.215, 1.165))
        turned(n, p, (0, 1, 0), [(0.044, 0.0), (0.040, 0.012), (0.016, 0.040)], RUBBERP, 12)
        cyl(lever, p, p + (0, 0.090, 0.006), 0.010, STEELP, n=8)
        turned(lever, p + (0, 0.080, 0.006), (0, 1, 0), [(0.014, 0.0), (0.024, 0.012), (0.020, 0.050), (0.025, 0.095), (0.020, 0.122), (0.0, 0.128)], part((30, 30, 31), s="rubber", density=1.6, dirt=0), 12)
        cyl(lever, p + (0, 0.206, 0.006), p + (0, 0.216, 0.006), 0.008, part((190, 40, 30), s="flat2", density=1.5, dirt=0), n=6)
        pivots[lever] = p
    asm("pedals")
    for name, x in (("pedal_throttle", CX - 0.130), ("pedal_brake", CX + 0.130)):
        p = v3((x, FLOOR + 0.030, 1.560))
        a, b = p + (0, 0.010, 0.0), p + (0, 0.150, 0.120)
        d = norm(b - a)
        m = np.column_stack([(1, 0, 0), d, np.cross((1, 0, 0), d)])
        box(name, (a + b) / 2, (0.105, 0.200, 0.016), part((38, 38, 38), [["pedal_ribs"]], s="rubber", density=2.0, dirt=0.2), r=m)
        cyl(n, p - (0.065, 0.004, 0), p + (0.065, -0.004, 0), 0.014, CHASSISP, n=8)
        pivots[name] = p
    asm("cab_loose")
    red = part((170, 36, 30), s="flat2", density=1.2, dirt=0.1)
    c = v3((0.145, FLOOR, 0.560))
    cyl(n, c + (0, 0.05, 0), c + (0, 0.360, 0), 0.050, red, n=14)
    turned(n, c + (0, 0.360, 0), (0, 1, 0), [(0.050, 0.0), (0.032, 0.020), (0.015, 0.028), (0.015, 0.050)], red, 14)
    box(n, c + (0, 0.420, 0.012), (0.020, 0.022, 0.090), BLACKP)
    box(n, c + (0, 0.200, 0), (0.106, 0.020, 0.106), STEELP)
    box(n, (0.950, 1.330, 0.520), (0.200, 0.130, 0.095), part((40, 42, 42), [K.keys(0.035, 0.0, 0.080, 0.070, 3, 3), K.knob(-0.060, 0.015, 0.018)], s="metal", density=1.8, dirt=0), skip=("-z",))
    pipe(n, [(1.000, 1.280, 0.570), (1.030, 1.180, 0.600), (1.000, 1.060, 0.560), (0.960, 1.120, 0.520)], 0.007, RUBBERP, sides=5)
    q = lambda y: star(1.500, y, TH)
    pipe(n, [front(X0 + 0.085, 1.42, TH), front(X0 + 0.085, 1.42, TH + 0.045), front(X0 + 0.085, 1.80, TH + 0.045), front(X0 + 0.085, 1.80, TH)], 0.011, RUBBERP, sides=6)
    cyl(n, (0.170, 1.365, 1.800), (0.170, 1.470, 1.800), 0.034, part((58, 92, 74), [["canister"]], s="metal", density=1.6, dirt=0), n=12)
    cyl(n, (0.170, 1.470, 1.800), (0.170, 1.505, 1.800), 0.028, STEELP, n=12)
    return {k: p.tolist() for k, p in pivots.items()}, screens


def main(work):
    os.makedirs(work, exist_ok=True)
    T.SIZE = W
    T.reset()
    head("drill_bit")
    shield(H)
    chassis(H)
    running_gear()
    power_pack(H)
    hopper(H)
    conveyor(H)
    deck_gear(H)
    cab(H)
    doors, handles = door()
    pivots, screens = inside()
    link()
    T.finish(work, [(0, 0, W, HH)], {"vehicle": "tunnelbore", "sheet": [W, HH], "axles": [], "doors": doors, "handles": handles, "pivots": pivots, "screens": screens, "eye": EYE, "floor": FLOOR,
                                     "track": outline(), "head": AX.tolist(), "belt": (BELT_B - v3((0, 0.060, 0))).tolist()}, samples=40, distance=0.6)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--") + 1])

"""Launcher of the M142 after photographs (stowed, laid and reloading): base on its ring, armoured side boxes with their hoist booms, the
six-rocket pod and the tube covers. Nodes: launcher turns on RING, launcher_pitch lifts about HINGE, RAM_* are moved by scripts/m142.js,
COVER_<tube> go when their rocket does. Built by m142_outer.py. Coordinates are the truck's, launcher stowed.
"""
import math

import numpy as np

import truck_kit as T
from m142_outer import BLACKP, CHASSIS, CHASSISP, PLAIN, RUBBERP, STEELP, boss, hull, part, turned
from m142_shape import HINGE, RING
from m142_tables import POD_F, POD_R, POD_Y, RAM_FOOT, RAM_HEAD, TUBES
from truck_kit import K, asm, band, box, cyl, disc, loft, norm, pipe, rot, rounded, skin, v3

YAW, CAGE = "launcher", "launcher_pitch"
TUBE_R = 0.1490
TOP, BOTTOM, OUTER, INNER = 2.363, 1.498, 1.200, 0.600
BOX_F, BOX_R, BEND = 0.240, -3.860, -0.630                                                          # side boxes: ends, start of the slanted front
NOSE_X, NOTCH_Z, NOTCH_Y = 0.780, -0.160, 2.160
PODC = (83, 96, 68)


def side_box(n):
    """Armoured box beside the pod, built to port and reflected."""
    asm("launcher_boxes")
    before = len(K.NODES.get(n, []))
    skin(n, lambda z, y: v3((OUTER, y, z)), [(BEND, BOTTOM), (BEND, TOP), (BOX_R, TOP), (BOX_R, BOTTOM + 0.130), (BOX_R + 0.110, BOTTOM)], hull([["cage_side"]], density=1.15), (1, 0, 0), us=[-1.1, -2.0, -2.9])
    L = math.hypot(OUTER - NOSE_X, BOX_F - BEND)
    S = lambda s, y: v3((OUTER + (NOSE_X - OUTER) * s / L, y, BEND + (BOX_F - BEND) * s / L))
    sn = L * (NOTCH_Z - BEND) / (BOX_F - BEND)
    skin(n, S, [(0, BOTTOM), (L, BOTTOM), (L, NOTCH_Y), (sn, NOTCH_Y), (sn, TOP), (0, TOP)], hull([["cage_slant"]], density=1.1), (1, 0, 0.5))
    xn = float(S(sn, TOP)[0])
    plan = [(INNER, BOX_R), (OUTER, BOX_R), (OUTER, BEND), (xn, NOTCH_Z), (INNER, NOTCH_Z)]
    top = lambda y: lambda x, z: v3((x, y, z))
    skin(n, top(TOP), plan, hull([["cage_top"]], density=0.9), (0, 1, 0), vs=[-2.9, -2.0, -1.1])
    skin(n, top(NOTCH_Y), [(INNER, NOTCH_Z), (xn, NOTCH_Z), (NOSE_X, BOX_F), (INNER, BOX_F)], hull(density=0.8), (0, 1, 0))
    skin(n, top(BOTTOM), [(INNER, BOX_R + 0.110), (OUTER, BOX_R + 0.110), (OUTER, BEND), (NOSE_X, BOX_F), (INNER, BOX_F)], hull(density=0.6), (0, -1, 0))
    band(n, [(INNER, BOTTOM, BOX_R + 0.110), (INNER, BOTTOM + 0.130, BOX_R)], [(OUTER, BOTTOM, BOX_R + 0.110), (OUTER, BOTTOM + 0.130, BOX_R)], hull(density=0.7), out=(0, -1, -1))
    face = lambda z: lambda x, y: v3((x, y, z))
    skin(n, face(BOX_R), [(INNER, BOTTOM + 0.130), (OUTER, BOTTOM + 0.130), (OUTER, TOP), (INNER, TOP)], hull([["cage_rear"]], density=1.2), (0, 0, -1))
    skin(n, face(BOX_F), [(INNER, BOTTOM), (NOSE_X, BOTTOM), (NOSE_X, NOTCH_Y), (INNER, NOTCH_Y)], hull([["rivets"]], density=0.9), (0, 0, 1))
    skin(n, face(NOTCH_Z), [(INNER, NOTCH_Y), (xn, NOTCH_Y), (xn, TOP), (INNER, TOP)], hull(density=0.8), (0, 0, 1))
    skin(n, lambda z, y: v3((INNER, y, z)), [(BOX_F, BOTTOM), (BOX_F, NOTCH_Y), (NOTCH_Z, NOTCH_Y), (NOTCH_Z, TOP), (BOX_R, TOP), (BOX_R, BOTTOM + 0.130), (BOX_R + 0.110, BOTTOM)], hull([["cage_inner"]], density=0.6), (-1, 0, 0), vs=[1.9])
    # rear fittings: guide hood, latch housings, hook
    loft(n, [[v3((x, y, BOX_R - d)) for x, d in ((1.120, 0.0), (1.120, 0.060), (1.060, 0.110), (0.720, 0.110), (0.660, 0.060), (0.660, 0.0))] for y in (2.225, 2.290)], hull(density=0.9), smoothed=0.7)
    box(n, (0.690, 2.060, BOX_R - 0.030), (0.120, 0.200, 0.060), hull([["latch_box"]], density=1.4))
    box(n, (0.700, 1.720, BOX_R - 0.025), (0.140, 0.130, 0.050), hull(density=1.0))
    cyl(n, (0.640, 2.060, BOX_R - 0.066), (0.740, 2.060, BOX_R - 0.066), 0.018, STEELP, n=8)
    pipe(n, [(0.960, 1.900, BOX_R - 0.002), (0.960, 1.890, BOX_R - 0.030), (0.960, 1.780, BOX_R - 0.030), (0.960, 1.770, BOX_R - 0.002)], 0.010, BLACKP, sides=6)
    asm("hoist_booms")
    boom = part((84, 92, 68), [["boom"]], s="metal", density=0.9, dirt=0.8)
    box(n, (0.665, 2.300, -0.830), (0.088, 0.120, 3.500), boom)
    cyl(n, (0.700, 2.206, -0.160), (0.700, 2.206, 0.880), 0.030, STEELP, n=10)
    box(n, (0.665, 2.130, 0.450), (0.060, 0.070, 0.720), part((70, 77, 56), [["rack"]], s="metal", density=1.2, dirt=0.8))
    box(n, (0.665, 2.170, 0.780), (0.092, 0.112, 0.080), hull(density=0.8))
    T.twin(n, before)


def yoke(n):
    """Frame across the booms' ends that the pod hangs from when it is hoisted."""
    asm("hoist_yoke")
    z0, z1 = 0.870, 0.990
    out = [(-0.740, 2.180), (-0.740, 2.500), (-0.610, 2.640), (0.610, 2.640), (0.740, 2.500), (0.740, 2.180)]
    inn = [(-0.610, 2.180), (-0.610, 2.450), (-0.540, 2.530), (0.540, 2.530), (0.610, 2.450), (0.610, 2.180)]
    loft(n, [[v3((a[0], a[1], z1)), v3((a[0], a[1], z0)), v3((b[0], b[1], z0)), v3((b[0], b[1], z1))] for a, b in zip(out, inn)], hull([["yoke"]], density=1.0), smoothed=0.8)
    for s in (1, -1):
        turned(n, (s * 0.740, 2.300, 0.930), (s, 0, 0), [(0.044, -0.004), (0.044, 0.034), (0.034, 0.040), (0.0, 0.040)], STEELP, 14)
        box(n, (s * 0.665, 2.215, 0.930), (0.142, 0.076, 0.114), hull(density=0.8))


def carriage(n):
    """Winch carriage over the pod: beams, armoured lid, cross channel, cables."""
    asm("hoist_carriage")
    for s in (1, -1):
        box(n, (s * 0.470, 2.440, -1.700), (0.075, 0.130, 1.480), hull([["rivets"]], density=0.9))
        box(n, (s * 0.580, 2.392, -1.180), (0.180, 0.060, 0.110), CHASSISP)
        box(n, (s * 0.580, 2.392, -2.250), (0.180, 0.060, 0.110), CHASSISP)
    lid = [(-0.930, 2.430, 0.300), (-1.150, 2.640, 0.330), (-1.900, 2.655, 0.330), (-2.330, 2.480, 0.440)]
    ring = lambda z, y, w, t: [v3((-w, y - 0.055, z)), v3((-w + 0.045, y, z)), v3((w - 0.045, y, z)), v3((w, y - 0.055, z)), v3((w, y - 0.055 - t, z)), v3((-w, y - 0.055 - t, z))]
    loft(n, [ring(z, y, w, 0.020) for z, y, w in lid], hull([["winch_lid"]], density=1.0), smoothed=0.85)
    cyl(n, (-0.436, 2.480, -1.550), (0.436, 2.480, -1.550), 0.085, part((60, 62, 56), [["drum"]], s="metal", density=1.0, dirt=0.6), n=16)
    box(n, (0, 2.470, -1.180), (0.860, 0.070, 0.090), CHASSISP)
    box(n, (0, 2.470, -1.930), (0.860, 0.070, 0.090), CHASSISP)
    for y, h in ((2.395, 0.016), (2.525, 0.016)):             # channel behind it, as deep as it is open
        box(n, (0, y, -2.440), (1.220, h, 0.110), hull(density=0.9))
    box(n, (0, 2.460, -2.390), (1.196, 0.114, 0.014), hull(density=0.8))
    for s in (1, -1):
        box(n, (s * 0.601, 2.460, -2.440), (0.014, 0.114, 0.106), hull(density=0.8))
    wire = part((34, 34, 33), s="rubber", density=0.8, dirt=0.4)
    pipe(n, [(0.400, 2.500, -1.200), (0.360, 2.585, -1.420), (0.385, 2.560, -1.700), (0.400, 2.500, -1.950), (0.420, 2.440, -2.200)], 0.013, wire, sides=5)
    pipe(n, [(0.410, 2.480, -1.200), (0.400, 2.540, -1.500), (0.400, 2.490, -1.800), (0.440, 2.420, -2.100)], 0.009, part((110, 66, 40), s="rubber", density=0.8, dirt=0.4), sides=5)
    for z in (-2.385, -0.985):
        for s in (1, -1):
            turned(n, (s * 0.665, 2.362, z), (0, 1, 0), [(0.050, 0.0), (0.050, 0.026), (0.030, 0.032), (0.0, 0.032)], STEELP, 12)


def pod(n):
    """Six tubes held by frames, open at both ends; the covers are nodes of their own."""
    asm("pod")
    c = part(PODC, [["pod_tube"]], s="metal", density=0.8, dirt=0.5)
    inner = part((26, 27, 25), s="metal", density=0.35, dirt=0.3)
    for x, y in TUBES:
        a, b = (x, POD_Y + y, POD_R + 0.012), (x, POD_Y + y, POD_F - 0.012)
        cyl(n, a, b, TUBE_R, c, n=16, caps=False)
        cyl(n, a, b, TUBE_R - 0.007, inner, n=16, caps=False, inward=True)
    w, h = 0.525, 0.415
    frame = part(PODC, [["pod_end"]], s="metal", density=1.1, dirt=0.6)
    holes = [[(x + (TUBE_R - 0.004) * math.cos(t), y + (TUBE_R - 0.004) * math.sin(t)) for t in np.linspace(0, 2 * math.pi, 17)[:-1]] for x, y in TUBES]
    for z, o in ((POD_F, 1), (POD_R, -1)):                    # end plates with the six mouths
        skin(n, lambda x, y: v3((x, POD_Y + y, z)), [(-w, -h), (w, -h), (w, h), (-w, h)], frame, (0, 0, o), holes=holes, us=[-0.158, 0.158], vs=[0.0])
        for loop in holes:
            m = v3((sum(p[0] for p in loop) / 16, POD_Y + sum(p[1] for p in loop) / 16, z))
            band(n, [(x, POD_Y + y, z) for x, y in loop], [(x, POD_Y + y, z - o * 0.030) for x, y in loop], frame, closed=True, out=lambda p: m - p)
        for s in (1, -1):
            box(n, (s * (w + 0.010), POD_Y, z - o * 0.030), (0.020, 2 * h, 0.060), frame)
            box(n, (0, POD_Y + s * (h + 0.010), z - o * 0.030), (2 * w + 0.040, 0.020, 0.060), frame)
    rail = part(PODC, s="metal", density=0.7, dirt=0.6)
    lettered = part(PODC, [["pod_rail"]], s="metal", density=1.6, dirt=0.5)
    for s in (1, -1):
        for y in (-h, h):
            box(n, (s * (w - 0.004), POD_Y + y, (POD_F + POD_R) / 2), (0.048, 0.048, POD_F - POD_R - 0.060), rail, faces={"+y": lettered} if y > 0 else None)
    for z in (-0.760, -3.000):                                # hoops with lifting rings
        for s in (1, -1):
            box(n, (s * (w - 0.002), POD_Y, z), (0.030, 2 * h, 0.060), rail)
            turned(n, (s * 0.440, POD_Y + h + 0.018, z), (0, 1, 0), [(0.038, -0.010), (0.038, 0.006), (0.020, 0.008), (0.020, -0.010)], STEELP, 12)
        box(n, (0, POD_Y + h, z), (2 * w, 0.028, 0.060), rail)
        box(n, (0, POD_Y - h, z), (2 * w, 0.028, 0.060), rail)
    box(n, (0, POD_Y + h - 0.020, -1.880), (2 * w - 0.04, 0.020, 0.860), part(PODC, [["pod_plate"]], s="metal", density=1.2, dirt=0.5))
    for s in (1, -1):                                         # braces across the top
        for z0, z1 in ((0.240, -0.730), (-3.960, -3.030)):
            pipe(n, [(s * 0.480, POD_Y + h + 0.004, z0), (s * -0.480, POD_Y + h + 0.004, z1)], 0.011, rail, sides=4)
    asm("covers")
    rib = part((80, 92, 66), s="metal", density=1.0, dirt=0.4)
    for k, (x, y) in enumerate(TUBES):
        node = "COVER_%d" % k
        plain = part((80, 92, 66), [["tube_cover", 0]], s="flat2", density=1.2, dirt=0.4, **PLAIN)
        face = part((80, 92, 66), [["tube_cover", k if k in (1, 4) else 0]], s="flat2", density=1.7, dirt=0.4, **PLAIN)
        for z, o in ((POD_F, 1), (POD_R, -1)):
            p = v3((x, POD_Y + y, z))
            turned(node, p, (0, 0, o), [(TUBE_R + 0.004, 0.001), (TUBE_R + 0.003, 0.020), (TUBE_R - 0.016, 0.024), (TUBE_R - 0.026, 0.012)], rib, 16)
            disc(node, p + (0, 0, o * 0.014), (0, 0, o), TUBE_R - 0.023, face if o > 0 or k == 4 else plain, 16)
            for j in range(4):
                t = math.pi / 4 + math.pi * j / 2
                box(node, p + (math.cos(t) * (TUBE_R - 0.010), math.sin(t) * (TUBE_R - 0.010), o * 0.022), (0.030, 0.018, 0.010), rib, r=rot(0, 0, math.degrees(t) + 90))


def cradle(n):
    """Floor of the elevating part, between the boxes, with the hinge lugs and the rams' heads."""
    asm("cradle")
    under = hull([["rivets"]], density=0.7)
    box(n, (0, 1.478, -1.800), (2 * INNER + 0.010, 0.040, 3.860), under)
    for z in (0.060, -1.000, -2.150, -3.580):
        box(n, (0, 1.448, z), (1.500, 0.048, 0.120), hull(density=0.7))
    for s in (1, -1):
        box(n, (s * 0.450, 1.405, HINGE[2]), (0.070, 0.140, 0.190), hull(density=0.8))
        box(n, (s * RAM_HEAD[0], RAM_HEAD[1] + 0.030, RAM_HEAD[2]), (0.160, 0.070, 0.120), hull(density=0.8))
        cyl(n, (s * RAM_HEAD[0] - 0.085, RAM_HEAD[1], RAM_HEAD[2]), (s * RAM_HEAD[0] + 0.085, RAM_HEAD[1], RAM_HEAD[2]), 0.026, STEELP, n=10)
    # latch and cable tray under the pod's rear end
    box(n, (0, 1.560, -3.830), (0.900, 0.060, 0.090), hull(density=0.9))
    cyl(n, (-0.380, 1.600, -3.890), (0.300, 1.600, -3.890), 0.022, STEELP, n=8)
    for x in (-0.380, 0.0, 0.300):
        box(n, (x, 1.590, -3.870), (0.040, 0.070, 0.070), hull(density=0.8))
    for k in range(3):
        pipe(n, [(0.340 + 0.035 * k, 1.500, -3.700), (0.360 + 0.035 * k, 1.520, -3.880), (0.400 + 0.040 * k, 1.580, -3.900), (0.470 + 0.030 * k, 1.620, -3.860)], 0.013, part(((34, 34, 33), (120, 62, 40), (60, 62, 52))[k], s="rubber", density=0.8, dirt=0.4), sides=5)


def base(n):
    """Turning part: ring, beams, hinge brackets."""
    asm("launcher_base")
    cx, cy, cz = RING
    turned(n, (cx, 1.227, cz), (0, 1, 0), [(0.560, 0.0), (0.560, 0.030), (0.520, 0.034), (0.520, 0.070), (0.0, 0.074)], part((74, 80, 60), [["ring_gear"]], s="metal", density=0.9, dirt=0.8), 32)
    beam = part((78, 86, 62), [["bolt_plate"]], s="metal", density=0.9, dirt=0.8)
    for s in (1, -1):
        box(n, (s * 0.540, 1.352, -2.370), (0.110, 0.130, 2.880), beam)
        box(n, (s * 0.390, 1.375, HINGE[2]), (0.046, 0.180, 0.200), hull(density=0.9))
        cyl(n, (s * 0.360, HINGE[1], HINGE[2]), (s * 0.610, HINGE[1], HINGE[2]), 0.040, STEELP, n=14)
        box(n, (s * RAM_FOOT[0] + 0.070, RAM_FOOT[1] - 0.030, RAM_FOOT[2] - 0.02), (0.024, 0.120, 0.120), hull(density=0.8))
        box(n, (s * RAM_FOOT[0] - 0.070, RAM_FOOT[1] - 0.030, RAM_FOOT[2] - 0.02), (0.024, 0.120, 0.120), hull(density=0.8))
    for z, w in ((-0.910, 0.140), (-2.310, 0.300), (-2.900, 0.100), (-3.430, 0.100)):
        box(n, (0, 1.325, z), (1.000, 0.070, w), beam)
    box(n, (0, 1.352, -1.300), (0.300, 0.126, 0.420), part((58, 63, 48), [["ribbed_box"]], s="metal", density=0.9, dirt=0.6))
    box(n, (0, 1.325, -1.300), (1.000, 0.060, 0.100), beam)
    for x in (-0.06, 0.06):
        pipe(n, [(x, 1.340, -1.480), (x * 1.5, 1.371, -1.800), (x * 3.0, 1.371, -2.600), (x * 4.0, 1.371, -3.400)], 0.013, RUBBERP, sides=5)


def rams():
    """Two telescoping jacks, drawn lying flat: cylinder, middle stage, rod."""
    asm("rams")
    a = v3(RAM_HEAD) - v3(RAM_FOOT)
    d = norm(a)
    L = float(np.linalg.norm(a))
    for s, e in ((1, "L"), (-1, "R")):
        foot = v3((s * RAM_FOOT[0], RAM_FOOT[1], RAM_FOOT[2]))
        n = "RAM_" + e
        cyl(n, foot + d * 0.030, foot + d * (L - 0.190), 0.055, part((70, 77, 57), [["bottle_band"]], s="metal", density=0.9, dirt=0.6), n=14)
        cyl(n, foot + (-0.056, 0, 0), foot + (0.056, 0, 0), 0.042, part((70, 77, 57), s="metal", density=0.8), n=12)
        cyl(n + "_MID", foot + d * 0.080, foot + d * (L - 0.110), 0.042, part((150, 152, 150), s="metal", density=0.8, dirt=0.2), n=12)
        cyl(n + "_ROD", foot + d * 0.130, foot + d * (L - 0.010), 0.030, part((176, 178, 176), s="metal", density=0.8, dirt=0.1), n=12)
        cyl(n + "_ROD", foot + d * L + (-0.055, 0, 0), foot + d * L + (0.055, 0, 0), 0.040, part((70, 77, 57), s="metal", density=0.8), n=12)


def build():
    base(YAW)
    rams()
    cradle(CAGE)
    side_box(CAGE)
    yoke(CAGE)
    carriage(CAGE)
    pod(CAGE)

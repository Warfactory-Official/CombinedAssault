"""Outside of the CH-47F: skin, glazing, pylons, engines, fuel pods, landing gear, fittings, ramp, doors, rotor heads and blades.
Built by model_ch47.py; the shape is ch47_shape.py's.
"""
import math

import numpy as np

import ch47_shape as S
import truck_kit as T
from ch47_shape import FLOOR, HINGE_Y, HINGE_Z, HUB_A, HUB_F, JOINT, TAIL, nose, out_nose, out_tube, rim_y, s_at, top, tube, under
from truck_kit import (K, asm, band, box, crossings, cyl, disc, drum, grown, half_grown, lathe, linear, loft, norm, paint, pipe, ramp, rim, rot, rounded,  # noqa: F401
                       section, skin, smooth, v3)

OLIVE = (114, 109, 80)
BLACK, DARK, STEEL, ALU = (33, 33, 34), (46, 46, 45), (116, 117, 116), (164, 166, 167)
PLAIN = dict(noedge=True)
WALL = 0.085                               # from the skin to the cabin's lining


def hull(d=(), density=1.0, **kw):
    """Painted skin: panel lines, dust and wear are laid on by place."""
    return paint(OLIVE, "flat2", list(d), density=density, body=True, **{**PLAIN, "dirt": 1.0, **kw})


def part(c, d=(), s="vinyl", density=1.0, dirt=0.7, **kw):
    return paint(c, s, list(d), density=density, dirt=dirt, **kw)


BLACKP, DARKP, STEELP, ALUP = part(BLACK, s="rubber"), part(DARK, s="metal", density=0.6), part(STEEL, s="metal"), part(ALU, s="metal")
RUBBERP, SOOTP = part((28, 28, 28), s="rubber"), part((24, 23, 22), s="rubber", density=0.5)
GLASSP = paint((111, 149, 149), "flat", density=0.1)

# ------------------------------------------------------------------ openings, all on the port side; both sides have them

WINDOW_Z, WINDOW_Y, WINDOW_R = (-3.10, -5.15, -7.30, -9.40), 2.450, 0.262
DOOR_Z = (-1.000, -1.850)                   # gunner's window to port, upper half of the crew door to starboard
DOOR_Y = (1.860, 2.740)


def turned(n, c, axis, profile, spec, steps=24, inward=False):
    """Surface of revolution listed along its axis, facing outward."""
    lathe(n, c, axis, profile, spec, steps, flip=not inward)


def circle(u, v, r, n=20):
    return [(u + r * math.cos(2 * math.pi * k / n), v + r * math.sin(2 * math.pi * k / n)) for k in range(n)]


def window(z):
    return circle(s_at(WINDOW_Y, z), z, WINDOW_R)


def gun_opening(d=0.0):
    a, b = s_at(DOOR_Y[1], -1.4), s_at(DOOR_Y[0], -1.4)
    return grown(rounded([(a, DOOR_Z[0]), (b, DOOR_Z[0]), (b, DOOR_Z[1]), (a, DOOR_Z[1])], 0.07, 3), d)


c_z, c_x = S.c_z, S.c_x
Y0, Y1 = 1.160, 3.160                       # the part of the nose cut along level curves
# glazing of the nose in (c, y)
PANES = {
    "centre": [(0.0, 2.515), (0.272, 2.512), (0.262, 3.090), (0.0, 3.096)],
    "front": [(0.352, 2.510), (c_z(0.62, 2.50), 2.492), (c_z(0.455, 2.52), 2.515), (c_z(0.330, 3.04), 3.035), (c_z(0.46, 3.09), 3.085), (0.338, 3.088)],
    "slide_a": [(c_z(0.255, 2.46), 2.455), (c_z(-0.030, 2.45), 2.450), (c_z(-0.030, 3.00), 3.000), (c_z(0.155, 3.03), 3.030)],
    "slide_b": [(c_z(-0.085, 2.45), 2.450), (c_z(-0.370, 2.45), 2.450), (c_z(-0.370, 2.96), 2.955), (c_z(-0.085, 2.99), 2.995)],
    "door": [(c_z(0.245, 1.62), 1.620), (c_z(-0.300, 1.62), 1.620), (c_z(-0.300, 2.22), 2.220), (c_z(0.265, 2.24), 2.240)],
    "chin": [(c_z(0.410, 2.34), 2.335), (c_z(0.640, 2.30), 2.300), (c_z(1.050, 2.06), 2.060), (c_x(0.420, 1.64), 1.640), (c_x(0.480, 1.52), 1.520), (c_z(0.86, 1.27), 1.275), (c_z(0.56, 1.235), 1.235), (c_z(0.395, 1.40), 1.400)],
}
ROUND = {"centre": [0, 0.04, 0.04, 0], "front": [0.04, 0.03, 0.03, 0.04, 0.03, 0.04], "slide_a": 0.05, "slide_b": 0.05, "door": 0.06, "chin": [0.05, 0.08, 0.10, 0.06, 0.06, 0.10, 0.08, 0.08]}
BROW = [(0.700, 0.455), (0.900, 0.385), (1.060, 0.250), (1.085, 0.030), (0.745, 0.085)]      # eyebrow pane in (x, z)


def pane(name, d=0.0):
    """Outline of a pane, its long sides in short steps: the hull bulges between their ends, and skin, frames and glass must follow it alike."""
    q = rounded(PANES[name], ROUND[name], 2)
    p = []
    for a, b in zip(q, q[1:] + q[:1]):
        k = 1 if name == "centre" and max(a[0], b[0]) < 1e-9 else max(1, math.ceil(math.dist(a, b) / 0.13))
        p += [(a[0] + (b[0] - a[0]) * j / k, a[1] + (b[1] - a[1]) * j / k) for j in range(k)]
    return (half_grown(p, d) if name == "centre" else grown(p, d)) if d else p


# ------------------------------------------------------------------ fuselage

US = [0.0, 0.45, 0.90, 1.20, 1.42, 1.60, 1.80, 2.05, S.S_WAIST, *S.S_LOW, S.S_END]
VS_N = [1.30, 1.50, 1.75, 2.00, 2.25, 2.45, 2.70, 2.95]
US_N = [0.0, 0.16, 0.32, 0.48, 0.64, 0.80, 0.96, 1.12, 1.28, 1.45, 1.65, 1.90, 2.20, 2.55, 2.90]
JOINS = [-0.62, -2.15, -4.05, -6.10, -8.30, -10.30]       # stations where the real skin's big panels meet


def rim_line(n=13):
    """The skin's lower edge in the tail, from the ramp's hinge up to the tail's end: (s, z)."""
    return [(s_at(rim_y(z), z), z) for z in -11.22 + (TAIL + 11.22) * np.linspace(0, 1, n) ** 1.6]        # closer by the hinge, where it turns


def creases(a, b):
    """Lines along the tube, so that no facet cuts across its curve."""
    return [[(u, a), (u, b)] for u in US[1:-1]]


def rim_run():
    """The whole edge of the tail's opening: up the flank, then over the crown to the middle. Skin and lip share its points."""
    line = rim_line(26)
    return line + [(u, TAIL) for u in US[::-1] if 0.01 < u < line[-1][0] - 0.05] + [(0.0, TAIL)]


def level_line(y, n=22, back=JOINT):
    """(c, y) of a level curve, closer together round the nose."""
    end = c_z(back, y)
    return [end * t ** 1.15 for t in np.linspace(0, 1, n)]


def fuselage(n):
    asm("skin_cabin")
    F = lambda s, z: tube(s, z)
    for node_side in (1, -1):
        G = (lambda s, z: tube(s, z)) if node_side > 0 else (lambda s, z: tube(s, z) * (-1, 1, 1))
        O = out_tube if node_side > 0 else (lambda p: out_tube(p))
        mark = {"door": gun_opening(0.0), "side": node_side, "y": [s_at(1.02, -1.4), s_at(DOOR_Y[1] + 0.06, -1.4)]}
        skin(n, G, [(0.0, JOINT), (S.S_END, JOINT), (S.S_END, -2.15), (0.0, -2.15)], hull([["skin_front", mark]], density=1.05), O, holes=[gun_opening(0.012)], us=US, vs=[-1.0, -1.85], lines=creases(JOINT, -2.15))
    rest = [(0.0, -2.15), (S.S_END, -2.15), (S.S_END, -11.20)] + rim_run()
    skin(n, F, rest, hull([["skin_rear", {"windows": [(s_at(WINDOW_Y, z), z) for z in WINDOW_Z], "r": WINDOW_R, "joins": JOINS}]]), out_tube,
         holes=[window(z) for z in WINDOW_Z], us=US, lines=creases(-2.15, TAIL), vs=[-4.2, -6.2, -8.4, -10.4, -11.2, -11.8, -12.4, -12.9, -13.4, -13.8, -14.1], mirror=n)
    asm("skin_nose")
    right = [(c_z(JOINT - 0.004, y), y) for y in (Y0 - 0.006, 1.30, 1.50, 1.75, 2.00, 2.25, 2.45, 2.70, 2.95, Y1 + 0.006)]
    holes = [pane(k, 0.012) for k in ("front", "slide_a", "slide_b", "door", "chin")]
    mid = pane("centre", 0.012)
    outline = [(0.0, Y0 - 0.006)] + right + [(0.0, Y1 + 0.006)] + mid[::-1]
    skin(n, lambda c, y: nose(c, y), outline, hull([["skin_nose", {"panes": PANES}]], density=1.5), out_nose, holes=holes, us=US_N, vs=VS_N, mirror=n)
    asm("skin_roof")
    edge = [(float(p[0]), float(p[2])) for p in (nose(c, Y1) for c in level_line(Y1))]
    skin(n, lambda x, z: top(x, z), edge + [(0.0, JOINT)], hull([["skin_roof", {}]], density=1.2), (0, 1, 0), holes=[grown(rounded(BROW, 0.05, 2), 0.010)],
         us=[0.0, 0.25, 0.50, 0.75, 0.95, 1.10, 1.22], vs=[0.50, 0.38, 0.24, 0.08, -0.15, -0.40], mirror=n)
    asm("skin_chin")
    edge = [(float(p[0]), float(p[2])) for p in (nose(c, Y0) for c in level_line(Y0))]
    skin(n, lambda x, z: under(x, z), edge + [(0.0, JOINT)], hull([["skin_chin", {}]], density=0.8), (0, -1, 0), us=[0.0, 0.3, 0.6, 0.9, 1.1], vs=[0.85, 0.65, 0.40, 0.10, -0.25], mirror=n)


def glazing():
    """Panes on nodes of their own: windscreen, cockpit sides, cabin windows; black seals round each."""
    seal = part((26, 26, 27), s="rubber", density=0.8, dirt=0.2)
    for name in PANES:
        asm("pane_" + name)
        node = "glass_windshield" if name in ("centre", "front") else "glass_cockpit"
        loop = pane(name)
        closed = name != "centre"
        F = lambda c, y: nose(c, y, 0.020)
        skin(node, F, pane(name, 0.020), GLASSP, out_nose, us=US_N, vs=VS_N[::2], mirror=node)
        big = pane(name, 0.013)
        ring = lambda q, d: [nose(c, y, d) for c, y in q]
        band("body", ring(big, -0.004), ring(loop if name != "centre" else pane(name, -0.012), -0.004), seal, mirror="body", closed=closed, out=out_nose)
        mid = sum(ring(loop, 0)) / len(loop)
        band("body", ring(loop if name != "centre" else pane(name, -0.012), -0.004), ring(loop, 0.024), seal, mirror="body", closed=closed, out=lambda p: mid - p)
    asm("pane_brow")
    b = rounded(BROW, 0.05, 2)
    skin("glass_cockpit", lambda x, z: top(x, z, 0.020), grown(b, 0.012), GLASSP, (0, 1, 0), mirror="glass_cockpit")
    ring = lambda q, d: [top(x, z, d) for x, z in q]
    mid = sum(ring(b, 0)) / len(b)
    band("body", ring(grown(b, 0.012), -0.004), ring(b, -0.004), seal, mirror="body", closed=True, out=(0, 1, 0.2))
    band("body", ring(b, -0.004), ring(b, 0.024), seal, mirror="body", closed=True, out=lambda p: mid - p)
    asm("cabin_windows")
    for z in WINDOW_Z:
        loop = window(z)
        s0 = s_at(WINDOW_Y, z)
        inner = circle(s0, z, WINDOW_R - 0.034)
        # bulged acrylic pane in a riveted ring
        skin("glass_cabin", lambda s, q: tube(s, q, -0.026 * (1 - min(1.0, ((s - s0) ** 2 + (q - z) ** 2) / 0.058)) + 0.008), circle(s0, z, WINDOW_R - 0.026, 18), GLASSP, out_tube,
             us=[s0], vs=[z], mirror="glass_cabin")
        A, B, C = [[tube(s, q, d) for s, q in lp] for lp, d in ((grown(loop, 0.030), 0.0), (loop, -0.012), (inner, 0.004))]
        ringp = part(BLACK, [["rivets_band", 0.05]], s="rubber", density=1.2, dirt=0.4, **PLAIN)
        band("body", A, B, ringp, mirror="body", closed=True, out=out_tube)
        band("body", B, C, ringp, mirror="body", closed=True, out=out_tube)


# ------------------------------------------------------------------ pylons

def ring_plan(front, rear, w, tr, y, n_front=7):
    """Closed plan outline of a fairing: round nose, flat sides, blunt tail. y: height or a function of (x, z)."""
    reach = min(0.95, (front - rear) * 0.35)
    port = [(w * math.sin(a), front - reach * (1 - math.cos(a))) for a in (math.pi / 2 * k / n_front for k in range(n_front + 1))]
    z1 = front - reach
    port += [(w, z1 + (rear - z1) * 0.30), (w * 0.97, z1 + (rear - z1) * 0.55), (w + (tr - w) * 0.55, z1 + (rear - z1) * 0.82), (tr, rear + 0.04), (tr * 0.55, rear)]
    full = port + [(-x, z) for x, z in port[:0:-1]]
    return [v3((x, y(x, z) if callable(y) else y, z)) for x, z in full]


def forward_pylon(n):
    asm("forward_pylon")
    drop = lambda z: 0.28 * ramp(-z, 0.95, 1.95)
    H = lambda h: (lambda x, z: 3.60 + (h - 3.60) * (1 - drop(z) / 0.82))
    base = lambda x, z: S.y_top(x, z) - 0.05
    P = hull([["pylon", {}]], density=1.15)
    rings = [ring_plan(0.400, -2.02, 0.760, 0.40, base), ring_plan(0.345, -1.98, 0.610, 0.33, H(3.80)), ring_plan(0.325, -1.95, 0.560, 0.30, H(3.98)), ring_plan(0.320, -1.95, 0.555, 0.30, H(4.18)),
             ring_plan(0.340, -1.95, 0.590, 0.30, H(4.34)), ring_plan(0.345, -1.94, 0.600, 0.29, H(4.40))]
    loft(n, rings, P, caps=(False, hull([["deck", {}]])), smoothed=0.55)
    hat(n, HUB_F, 0.640, 4.395)
    # fairing at the drive tunnel, oil cooler's grilles, anti-collision light
    for s in (1, -1):
        box(n, (s * 0.556, 4.10, -0.98), (0.016, 0.200, 0.260), part((24, 24, 25), [["louvre", 5]], s="rubber", density=1.4), r=rot(0, 0, 0))
        drum(n, (s * 0.555, 4.02, -0.30), (s * 0.590, 4.02, -0.30), 0.038, BLACKP, part((60, 60, 60), [["lens", 0.034]], s="glass", density=2.0))
    cyl(n, (0, 4.14, -1.70), (0, 4.235, -1.70), 0.050, part((176, 40, 30), s="glass"), n=10)


def hat(n, hub, r, y):
    """Black rain shield under the rotor head, with its stencil, and the mast."""
    x, yh, z = hub
    cover = part((38, 38, 39), [["hat_text", r]], s="rubber", density=1.3, dirt=0.4, **PLAIN)
    turned(n, (x, y, z), (0, 1, 0), [(r - 0.015, -0.020), (r + 0.012, 0.010), (r + 0.004, 0.070), (r - 0.070, 0.108), (0.300, 0.118), (0.225, 0.130)], cover, 28)
    ring_ = lambda q: [(x + q * math.cos(2 * math.pi * k / 28), y - 0.018, z + q * math.sin(2 * math.pi * k / 28)) for k in range(28)]
    band(n, ring_(r - 0.014), ring_(0.24), cover, closed=True, out=(0, -1, 0))            # its underside
    turned(n, (x, y, z), (0, 1, 0), [(0.225, 0.120), (0.205, yh - y - 0.02)], part((44, 44, 45), s="metal", density=0.8), 14)


def aft_pylon(n):
    asm("aft_pylon")
    base = lambda x, z: S.y_top(x, max(z, -14.10)) - 0.06
    P = hull([["pylon_aft", {}]], density=1.1)
    lip = lambda h, lo: (lambda x, z: h - lo * ramp(-z, 12.9, 14.3))
    rings = [ring_plan(-8.900, -14.14, 1.060, 0.62, base), ring_plan(-9.080, -14.28, 0.780, 0.42, lip(3.82, 0.34)), ring_plan(-9.330, -14.36, 0.620, 0.27, lip(4.10, 0.28)), ring_plan(-9.650, -14.40, 0.560, 0.215, lip(4.50, 0.12)),
             ring_plan(-9.800, -14.40, 0.545, 0.200, 5.00), ring_plan(-9.960, -14.37, 0.530, 0.190, 5.36), ring_plan(-10.230, -14.33, 0.515, 0.180, 5.60), ring_plan(-10.680, -14.28, 0.495, 0.170, 5.765), ring_plan(-11.250, -14.24, 0.460, 0.155, 5.850)]
    loft(n, rings, P, caps=(False, hull([["deck", {}]])), smoothed=0.6)
    hat(n, HUB_A, 0.620, 5.800)
    # cooling air: grille in the leading edge, louvres in the trailing edge
    F = lambda a, y: v3((0.335 * math.sin(a * 2.2), y, float(np.interp(y, [3.90, 4.10, 4.50, 5.00], [-9.150, -9.318, -9.630, -9.890])) - 0.205 * (1 - math.cos(a * 2.2)) + 0.012))
    skin(n, F, [(-0.36, 4.06), (0.36, 4.06), (0.30, 4.92), (-0.30, 4.92)], part((24, 24, 25), [["louvre", 10]], s="rubber", density=1.2), (0, 0.3, 1), us=[-0.18, 0, 0.18], vs=[4.28, 4.5, 4.7])
    for y, h in ((4.62, 0.20), (4.36, 0.16)):
        box(n, (0, y, -14.404), (0.235, h, 0.014), part((26, 26, 27), [["louvre", 4]], s="rubber", density=1.4))
    drum(n, (0, 4.02, -14.33), (0, 4.02, -14.375), 0.070, BLACKP, part((16, 16, 16), s="rubber"))
    cyl(n, (0, 5.52, -14.30), (0, 5.52, -14.37), 0.036, part((214, 214, 206), s="glass"), n=8)
    for s in (1, -1):
        box(n, (s * 0.530, 5.06, -12.10), (0.050, 0.150, 0.130), hull(), faces={"+x" if s > 0 else "-x": part((40, 40, 41), [["lens", 0.05]], s="glass", density=1.6)})
    cyl(n, (0, 5.83, -13.60), (0, 5.91, -13.60), 0.046, part((176, 40, 30), s="glass"), n=10)


def spine(n):
    """Tunnel of the drive shaft along the crown."""
    asm("drive_tunnel")
    prof = [(0.300, 0.000), (0.285, 0.070), (0.235, 0.112), (0.0, 0.126)]
    zs = [-1.90, -3.60, -5.40, -7.20, -9.15]
    half_ = [[v3((x, (3.680 if y else S.y_top(x, z) - 0.02) + y, z)) for x, y in prof] for z in zs]
    loft(n, half_, hull([["tunnel", {}]], density=0.9), closed=False, mirror=n, smoothed=0.4, out=(0.6, 1, 0))


# ------------------------------------------------------------------ fuel pods

POD = (-1.95, -11.42)                        # starts behind the crew's window


def pods(n):
    asm("fuel_pods")
    z0, z1 = POD

    def f(z):
        a = min(1.0, (z0 - z) / 0.62)
        b = min(1.0, (z - z1) / 0.95)
        return math.sqrt(max(0.0, 1 - (1 - a) ** 2)) * max(0.0, 1 - (1 - b) ** 2.4) ** 0.6

    def ring(z):
        k = f(z)
        out = []
        for x, y in ((1.480, 2.070), (1.600, 2.040), (1.745, 1.965), (1.860, 1.820), (1.922, 1.610), (1.936, 1.380), (1.905, 1.150), (1.830, 0.945), (1.700, 0.800), (1.540, 0.735), (1.300, 0.735), (1.000, 0.775)):
            h = 1.380 + (y - 1.380) * (0.45 + 0.55 * k)
            base = (S.x_at(h, z) - 0.03, h) if x > 1.45 else (x, S.y_low(x, z) + 0.03)      # on the fuselage, where the pod ends
            t = ramp(-z, 10.8, 11.2)                          # clear of the tail's opening
            if t and base[1] < S.rim_y(min(z, -11.2)) + 0.04:
                r = S.rim_y(min(z, -11.2)) + 0.04
                base = (base[0] + (S.x_at(r, z) - 0.03 - base[0]) * t, base[1] + (r - base[1]) * t)
            if x <= 1.0:                                      # the inner edge stays tucked into the belly
                out.append(v3((*base, z)))
                continue
            out.append(v3((base[0] + (x - base[0]) * k, base[1] + ((y if x <= 1.45 else h) - base[1]) * k, z)))
        return out
    zs = [z0, z0 - 0.012, z0 - 0.05, z0 - 0.14, z0 - 0.28, z0 - 0.45, z0 - 0.64, -3.6, -5.8, -8.0, -10.0, z1 + 0.90, z1 + 0.55, z1 + 0.28, z1 + 0.10, z1 + 0.02, z1]
    loft(n, [ring(z) for z in zs], hull([["pod", {}]], density=1.05), closed=False, mirror=n, smoothed=0.5, out=lambda p: (p[0] - 1.15, p[1] - 1.42, 0.8 if p[2] > z0 - 0.55 else (-0.5 if p[2] < -10.8 else 0)))
    # steps and filler caps on the shoulder, the tanks' straps
    for s in (1, -1):
        for z in (-3.35, -5.70, -8.60):
            cyl(n, (s * 1.700, 1.975, z), (s * 1.724, 2.008, z), 0.075, BLACKP, n=12, cap1=part((52, 52, 52), [["cap"]], s="metal", density=1.6))
    for s, c in ((1, (190, 34, 28)), (-1, (36, 160, 70))):        # position lights
        box(n, (s * 1.938, 1.655, -2.85), (0.030, 0.050, 0.110), hull(), ch=0.0)
        cyl(n, (s * 1.950, 1.655, -2.875), (s * 1.950, 1.655, -2.825), 0.022, part(c, s="glass", density=1.6, dirt=0.1), n=8)
    # markings, the right way round on each side
    for s in (1, -1):
        before = len(K.NODES[n])
        G = lambda u, y: v3((s * (1.9425 - 0.18 * (y - 1.45) ** 2 - 0.012 * abs(y - 1.45)), y, -6.05 - s * u))
        skin(n, G, [(-1.30, 1.34), (1.30, 1.34), (1.30, 1.60), (-1.30, 1.60)], hull([["word", "UNITED STATES ARMY", 0.165]], density=1.7, unique=True), (s, 0, 0), vs=[1.47])
        T.decal(n, before)


# ------------------------------------------------------------------ engines

ENGINE = (1.395, 4.045)


def engines(n):
    asm("engines")
    x, y = ENGINE
    c = v3((x, y, 0))
    at = lambda z: c + (0, 0, z)
    before = len(K.NODES[n])
    back = (0, 0, -1)
    # particle separator: a drum of screens with a domed face
    eaps = hull([["screens", {}]], density=1.5)
    turned(n, at(-9.10), back, [(0.425, 0.030), (0.462, 0.085), (0.470, 0.130), (0.470, 0.780), (0.440, 0.850), (0.392, 0.905)], eaps, 24)
    turned(n, at(-9.10), back, [(0.0, -0.052), (0.150, -0.040), (0.300, -0.006), (0.425, 0.030)], part((70, 69, 56), [["eaps_face", 0.425]], s="metal", density=1.5, dirt=0.3, **PLAIN), 24)
    # nacelle, with its two bleed doors, down to the black exhaust
    turned(n, at(-9.10), back, [(0.392, 0.905), (0.402, 1.100), (0.402, 2.300), (0.376, 2.620)], hull([["nacelle", {}]], density=1.4), 24)
    turned(n, at(-9.10), back, [(0.376, 2.620), (0.404, 2.640), (0.404, 2.720), (0.372, 2.740)], part((86, 82, 74), s="metal", density=1.0), 24)
    turned(n, at(-9.10), back, [(0.372, 2.740), (0.340, 2.960), (0.332, 3.180), (0.372, 3.470), (0.384, 3.520), (0.372, 3.530)], part((66, 60, 54), [["exhaust", {}]], s="metal", density=1.3, dirt=0.2, **PLAIN), 24)
    turned(n, at(-9.10), back, [(0.318, 2.860), (0.322, 3.100), (0.366, 3.526)], part((22, 20, 19), s="rubber", density=0.5, dirt=0), 20, inward=True)
    disc(n, at(-9.10 - 2.90), back, 0.322, part((14, 13, 12), [["turbine", 0.30]], s="rubber", density=1.2, dirt=0), 20)
    turned(n, at(-9.10), back, [(0.150, 2.90), (0.118, 3.14), (0.0, 3.34)], part((58, 52, 47), s="metal", density=0.8, dirt=0.1), 12)
    # pylon to the fuselage and the cross shaft's fairing to the combining gearbox
    rings = []
    for k in (0.0, 0.35, 0.75, 1.0):
        p = v3((x - 0.05, y - 0.300, 0)) * (1 - k) + v3((1.060, 3.400, 0)) * k
        w = 0.34 + 0.30 * k
        front, rear = -9.72 + 0.10 * k, -11.35 - 0.25 * k
        pts = [(w * 0.16, front), (w * 0.42, front - 0.16), (w * 0.5, front - 0.5), (w * 0.5, rear + 0.55), (w * 0.2, rear), (-w * 0.2, rear), (-w * 0.5, rear + 0.55), (-w * 0.5, front - 0.5), (-w * 0.42, front - 0.16), (-w * 0.16, front)]
        rings.append([v3((p[0] + a * 0.86, p[1] + a * 0.50, z)) for a, z in pts])
    # down on the shoulder all round, and nowhere through the cabin's ceiling
    rings = [[v3((q[0], S.y_top(q[0], q[2]) - 0.05 if k == 3 else max(q[1], S.y_top(q[0], q[2]) - 0.05), q[2])) for q in r] for k, r in enumerate(rings)]
    loft(n, rings, hull(density=0.9), caps=(False, False), smoothed=0.5)
    loft(n, [section((q, y - 0.02 * k, -9.93), (0, 0, 1), (0, 1, 0), 0.40 + 0.16 * k, 0.36 + 0.12 * k, 0.12, 2) for k, q in ((0.0, x - 0.32), (0.5, 0.78), (1.0, 0.42))], hull(density=0.9), caps=(False, False), smoothed=0.5)
    # oil drain and the struts under the exhaust
    for z in (-11.55, -12.05):
        pipe(n, [(x, y - 0.33, z), (x - 0.16, S.y_top(x - 0.16, z) - 0.02, z + 0.10)], 0.018, DARKP, sides=5)
    T.twin(n, before)


# ------------------------------------------------------------------ landing gear

GEAR_F, GEAR_A = -2.950, -11.020
WHEEL_R = 0.330


def tyre(n, c, w):
    T.tyre(n, c, WHEEL_R, w, 0.175, part((36, 35, 34), [["sidewall", WHEEL_R, 0.175]], s="flat2", density=1.2, dirt=0.9, **PLAIN), part((34, 33, 32), [["grooves"]], s="flat2", density=0.8, dirt=1.0, **PLAIN), steps=16)
    rimp = part((146, 144, 128), [["wheel_hub", 0.17]], s="metal", density=1.6, dirt=0.8, **PLAIN)
    lathe(n, c, (1, 0, 0), [(0.0, 0.034), (0.066, 0.030), (0.080, -0.004), (0.160, w * 0.62), (0.178, w * 0.66), (0.181, w * 0.86)], rimp, 16)
    disc(n, v3(c) - (w * 0.83, 0, 0), (-1, 0, 0), 0.181, part((90, 89, 82), s="metal", density=0.7, dirt=1.0), 12)


def gear(n):
    asm("landing_gear")
    strut, bright = part((150, 148, 130), s="metal", density=0.8), part((190, 191, 192), s="metal", density=0.8, dirt=0.3)
    before = len(K.NODES[n])
    z = GEAR_F
    cyl(n, (1.620, 0.50, z), (1.620, 0.80, z), 0.052, bright, n=10)
    cyl(n, (1.620, 0.66, z), (1.620, 0.90, z), 0.080, strut, n=10)
    cyl(n, (1.440, WHEEL_R, z), (1.800, WHEEL_R, z), 0.040, strut, n=8)
    box(n, (1.620, 0.425, z), (0.130, 0.200, 0.130), strut, ch=0.03)
    pipe(n, [(1.620, 0.72, z - 0.09), (1.620, 0.60, z - 0.20), (1.620, 0.47, z - 0.08)], 0.016, strut, sides=5)
    pipe(n, [(1.560, 0.78, z + 0.45), (1.600, 0.58, z + 0.06)], 0.024, strut, sides=6)
    for x in (1.415, 1.825):
        tyre(n, v3((x, WHEEL_R, z)), 0.088)
    z = GEAR_A
    x = 1.690
    cyl(n, (1.520, WHEEL_R, z), (1.640, WHEEL_R, z), 0.040, strut, n=8)
    pipe(n, [(1.500, WHEEL_R, z), (1.500, 0.50, z + 0.10), (1.530, 0.80, z + 0.52)], 0.052, strut, sides=8)
    cyl(n, (1.470, 0.44, z - 0.03), (1.500, 0.98, z + 0.06), 0.036, bright, n=8)
    cyl(n, (1.480, 0.62, z), (1.500, 0.98, z + 0.06), 0.056, strut, n=8)
    tyre(n, v3((x, WHEEL_R, z)), 0.100)
    T.twin(n, before)


# ------------------------------------------------------------------ fittings

def fittings(n):
    asm("nose_fittings")
    before = len(K.NODES[n])
    # pitot heads either side of the nose
    c = nose(0.62, 2.13)
    o = norm(nose(0.62, 2.13) - nose(0.62, 2.13, 0.05))
    cyl(n, c - o * 0.02, c + o * 0.085, 0.034, hull(), n=10)
    pipe(n, [c + o * 0.080 + (0, 0, -0.06), c + o * 0.090 + (0, 0, 0.10), c + o * 0.090 + (0, 0.004, 0.46)], 0.020, hull(), sides=7)
    pipe(n, [c + o * 0.090 + (0, 0.004, 0.45), c + o * 0.090 + (0, 0.006, 0.60)], 0.010, part((60, 60, 62), s="metal"), sides=6)
    # missile warning sensor on the cheek, formation light strip, step under the crew's door
    c = nose(c_z(0.52, 2.40), 2.40)
    drum(n, c - (0.01, 0, 0), c + (0.05, 0.0, 0.03), 0.046, hull(), part((40, 40, 42), [["lens", 0.04]], s="glass", density=2.2))
    for z in (-2.45, -8.35, -10.55):
        p = tube(s_at(2.83, z), z)
        box(n, p + (0.004, 0, 0), (0.014, 0.050, 0.330), part((150, 160, 110), [["strip_light"]], s="glass", density=1.4), r=rot(0, 0, 14))
    T.twin(n, before)
    # windscreen wipers
    for s in (1, -1):
        g = lambda c_, y: nose(c_, y, -0.020) * (s, 1, 1)
        pipe(n, [g(0.53, 2.490), g(0.50, 2.54), g(0.392, 2.76)], 0.009, BLACKP, sides=4)        # parked along the pillar, out of the pilot's sight
        pipe(n, [g(0.386, 2.55), g(0.378, 2.78), g(0.372, 3.02)], 0.008, BLACKP, sides=4)
    # searchlight and wire cutter under the nose, cutter over the windscreen
    cyl(n, (0, 0.76, 0.28), (0, 0.90, 0.28), 0.060, BLACKP, n=10)
    drum(n, (0, 0.710, 0.205), (0, 0.690, 0.365), 0.082, BLACKP, part((206, 210, 206), [["lens", 0.075]], s="glass", density=2.0))
    disc(n, (0, 0.710, 0.205), (0, 0.124, -0.992), 0.082, BLACKP, 16)
    T.fan(n, [(0.012, S.y_low(0, 0.72) + 0.02, 0.72), (0.012, S.y_low(0, 0.72) - 0.24, 0.78), (0.012, S.y_low(0, 0.50) + 0.02, 0.50)], BLACKP, (1, 0, 0), mirror=n)
    cut = [(0, 3.17, 0.60), (0, 3.45, 0.78), (0, 3.47, 0.74), (0, 3.36, 0.50)]
    for s in (1, -1):
        T.fan(n, [v3(p) + (s * 0.010, 0, 0) for p in cut], BLACKP, (s, 0, 0))
    asm("antennas")
    for x, z, h in ((0.0, -2.75, 0.34), (0.0, -5.85, 0.30)):
        loft(n, [section((x, 3.80 + h * k, z - 0.10 * k), (1, 0, 0), (0, 0, 1), 0.030 * (1 - 0.5 * k), 0.24 - 0.10 * k, 0.012, 1) for k in (0, 1)], BLACKP, smoothed=0.7)
    for k, (x, z) in enumerate(((0.52, -2.45), (-0.60, -3.60), (0.62, -7.10))):
        y = S.y_top(x, z)
        cyl(n, (x, y - 0.02, z), (x, y + 0.055, z), 0.085 if k else 0.060, part((196, 194, 180), s="vinyl"), n=14, r1=0.070 if k else 0.045)
    cyl(n, (0, 3.80, -4.30), (0, 4.00, -4.30), 0.016, BLACKP, n=6)
    for a in (0.0, math.pi / 2):
        ring = [(0.085 * math.cos(q) * math.cos(a), 4.085 + 0.085 * math.sin(q), -4.30 + 0.085 * math.cos(q) * math.sin(a)) for q in np.linspace(0, 2 * math.pi, 11)]
        pipe(n, ring, 0.0075, BLACKP, sides=4)
    for z in (-3.9, -7.9):                                  # belly blades
        loft(n, [section((0.35, 0.81 - 0.19 * k, z - 0.07 * k), (1, 0, 0), (0, 0, 1), 0.024, 0.20 - 0.08 * k, 0.010, 1) for k in (0, 1)], BLACKP, smoothed=0.7)
    asm("hf_rail")
    run = [tube(s_at(3.06, z), z) + (0.145, 0.075, 0) for z in (-3.05, -4.4, -6.6, -8.75)]
    pipe(n, run, 0.013, BLACKP, sides=5)
    for z in (-3.15, -4.25, -5.35, -6.45, -7.55, -8.65):
        p = tube(s_at(2.96, z), z)
        q = tube(s_at(3.06, z), z) + (0.145, 0.075, 0)
        pipe(n, [p - (0.01, 0, 0), q], 0.009, BLACKP, sides=4)
    asm("hoist")
    p = tube(s_at(3.20, -1.10), -1.10) * (-1, 1, 1)         # rescue hoist's bracket over the crew door
    box(n, p + (-0.055, 0.030, 0), (0.150, 0.150, 0.300), hull(), ch=0.03, r=rot(0, 0, 38))
    for z in (-0.98, -1.90):
        q = tube(s_at(DOOR_Y[1] + 0.085, z), z) * (-1, 1, 1)
        box(n, q + (-0.008, 0, 0), (0.030, 0.050, 0.090), STEELP)
    asm("dispensers")
    before = len(K.NODES[n])
    for y, z, t in ((2.62, -10.62, 10), (2.23, -10.86, 4)):  # flares on the tail's flanks
        p = tube(s_at(y, z), z)
        box(n, p + (0.085, 0, 0), (0.170, 0.300, 0.250), BLACKP, r=rot(0, 0, t), faces={"+x": part((40, 40, 41), [["cells", 5, 6]], s="metal", density=1.8, dirt=0.3)})
    T.twin(n, before)
    asm("hooks")
    for z, r in ((-2.40, 0.085), (-5.80, 0.115), (-9.20, 0.085)):
        box(n, (0, 0.765, z), (0.260, 0.090, 0.300), DARKP, ch=0.02)
        pts = [(0, 0.74 - r * 1.1 + r * math.sin(a), z + r * math.cos(a)) for a in np.linspace(math.radians(100), math.radians(380), 9)]
        pipe(n, pts, 0.022, STEELP, sides=6)
    asm("static_ports")
    for s in (1, -1):                                        # tie-down rings and jacking pads along the belly
        for z in (-1.6, -4.6, -10.2):
            cyl(n, (s * 1.02, S.y_low(1.02, z) + 0.012, z), (s * 1.02, S.y_low(1.02, z) - 0.022, z), 0.045, DARKP, n=8)


# ------------------------------------------------------------------ tail opening, ramp and doors

def tail(n):
    asm("tail_rim")
    run = rim_run()
    P = hull(density=0.9)
    inner = part((118, 122, 122), s="metal", density=0.6, dirt=0.3, body=False)
    A = [tube(s, z) for s, z in run]
    M = [tube(s, z, 0.045) + norm((0, -0.6, -1.0)) * 0.022 for s, z in run]
    B = [tube(s, z, WALL + 0.020) for s, z in run]
    for q in (M, B):
        q[-1][0] = 0.0
    # sill under the ramp's hinge: closes the belly up to the floor
    z = -11.212
    low = [tube(s, z, 0.008) for s in np.linspace(s_at(HINGE_Y - 0.006, z), S.S_END, 16)]
    low[-1][0] = 0.0
    T.fan(n, low + [v3((0, HINGE_Y - 0.006, z))], hull(density=0.6), (0, 0, -1), mirror=n)
    loft(n, [[a, b] for a, b in zip(A, M)], P, closed=False, mirror=n, smoothed=0.4, out=(0, -0.75, -1))
    loft(n, [[a, b] for a, b in zip(M, B)], inner, closed=False, mirror=n, smoothed=0.4, out=(0, -0.75, -1))


RAMP_L = 2.120                              # from the hinge to the lip; closed it lies at RAMP_A
RAMP_A = math.radians(33.0)


def ramp_at(u, d, x):
    """Point of the closed ramp: u metres up it, d metres below its floor."""
    return v3((x, HINGE_Y + u * math.sin(RAMP_A) - d * math.cos(RAMP_A), HINGE_Z - u * math.cos(RAMP_A) - d * math.sin(RAMP_A)))


def ramp_width(u):
    """Half width of the ramp u metres up: a finger into the lining, so that no light comes past it."""
    p = ramp_at(u, 0.0, 0)
    return S.x_at(float(p[1]), float(p[2])) - WALL + 0.014


def ramp_part(n="ramp"):
    asm("ramp")
    us = [0.0, 0.35, 0.80, 1.25, 1.70, RAMP_L]
    thick = lambda u: 0.060 + 0.060 * min(1.0, u / 0.5) * (1 - 0.7 * u / RAMP_L)
    W = [ramp_width(u) for u in us]
    floor = part((66, 66, 65), [["ramp_floor"]], s="rubber", density=1.1, dirt=0.9, **PLAIN)
    F = lambda x, u: ramp_at(u, 0.0, x)
    side = [(w, u) for w, u in zip(W, us)]
    skin(n, F, [(-w, u) for w, u in side[::-1]] + side, floor, (0, 1, -0.6))
    G = lambda x, u: ramp_at(u, thick(u) * (1 - 0.35 * (x / 1.4) ** 2), x)
    skin(n, G, [(-w, u) for w, u in side[::-1]] + side, hull([["ramp_skin", {}]]), (0, -1, -0.6), us=[-0.7, 0, 0.7], vs=us[1:-1])
    for s in (1, -1):
        band(n, [F(s * w, u) for w, u in side], [G(s * w, u) for w, u in side], hull(density=0.7), out=(s, 0, 0))
    band(n, [F(x, RAMP_L) for x in (-W[-1], 0, W[-1])], [G(x, RAMP_L) for x in (-W[-1], 0, W[-1])], part(STEEL, [["hazard"]], s="metal", density=1.2), out=(0, 0.5, -1))
    # toe plates lying folded on the ramp, side guards, lift cylinders' lugs
    for x in (-0.86, 0.0, 0.86):
        c = ramp_at(1.60, -0.0105, x)
        box(n, c, (0.780, 0.022, 0.900), part((58, 58, 58), [["tread_plate"]], s="rubber", density=0.9, dirt=0.9), r=rot(0, 33.0, 0), skip=("-y",))
    for s in (1, -1):
        box(n, ramp_at(1.0, -0.030, s * 1.300), (0.050, 0.060, 1.700), part(ALU, s="metal", density=0.7), r=rot(0, 33.0, 0), skip=("-y",))
        cyl(n, ramp_at(1.15, -0.05, s * 1.20), ramp_at(1.15, -0.05, s * 1.32), 0.040, STEELP, n=8)


def upper_door(n="cargo_doors"):
    """The hatch over the ramp, hinged under the tail's end."""
    asm("upper_door")
    a = ramp_at(RAMP_L + 0.015, 0.0, 0)
    b = v3((0, 2.850, -14.130))
    d = norm(b - a)
    up = norm(np.cross((1, 0, 0), d))
    up = up if up[1] > 0 else -up
    L = float(np.linalg.norm(b - a))
    at = lambda x, u, h: a + d * u + up * h + v3((x, 0, 0))
    us = [0.0, L * 0.33, L * 0.66, L]
    W = [min(1.36, S.x_at(float(at(0, u, -0.05)[1]), max(TAIL, float(at(0, u, 0)[2]))) - 0.050) for u in us]
    side = [(w, u) for w, u in zip(W, us)]
    line = [(-w, u) for w, u in side[::-1]] + side
    skin(n, lambda x, u: at(x, u, -0.050 * (1 - 0.4 * (x / 1.4) ** 2)), line, hull([["ramp_skin", {}]]), -up, us=[-0.7, 0, 0.7], vs=us[1:-1])
    skin(n, lambda x, u: at(x, u, 0.0), line, part((112, 116, 116), [["door_ribs"]], s="metal", density=0.9, dirt=0.4), up)
    for s in (1, -1):
        band(n, [at(s * w, u, 0.0) for w, u in side], [at(s * w, u, -0.032) for w, u in side], hull(density=0.7), out=(s, 0, 0))
    for u, o in ((0.0, -d), (L, d)):
        w = W[0] if u == 0 else W[-1]
        band(n, [at(x, u, 0.0) for x in (-w, 0, w)], [at(x, u, -0.05 * (1 - 0.4 * (x / 1.4) ** 2)) for x in (-w, 0, w)], hull(density=0.7), out=o)
    for x in (-0.70, 0.0, 0.70):
        box(n, at(x, L / 2, 0.028), (0.050, 0.056, L * 0.92), part((128, 132, 132), s="metal", density=0.8), r=np.column_stack([v3((1, 0, 0)), up, np.cross((1, 0, 0), up)]), skip=("-y",))
    return b


def gun_windows():
    """Sliding panels that close the two gun openings, with their panes."""
    for s, name in ((1, "gun_window_l"), (-1, "gun_window_r")):
        asm(name)
        G = lambda a, z, d=0.0: tube(a, z, d) * (s, 1, 1)
        loop = gun_opening(0.009)
        a, b = s_at(DOOR_Y[1], -1.4), s_at(DOOR_Y[0], -1.4)
        hole = rounded([(a + 0.12, DOOR_Z[0] - 0.12), (b - 0.30, DOOR_Z[0] - 0.12), (b - 0.30, DOOR_Z[1] + 0.12), (a + 0.12, DOOR_Z[1] + 0.12)], 0.06, 2)
        sid = (s, 0, 0)
        skin(name, lambda u, z: G(u, z, 0.006), loop, hull([["panel_edge"]], density=1.2), sid, holes=[hole], us=[1.80, 2.05, 2.30], vs=[-1.425])
        skin(name, lambda u, z: G(u, z, 0.030), loop, part((112, 116, 116), s="metal", density=0.7, dirt=0.2), (-s, 0, 0), holes=[hole], us=[1.80, 2.05, 2.30])
        mid = G(sum(p[0] for p in loop) / len(loop), -1.425)
        band(name, [G(u, z, 0.006) for u, z in loop], [G(u, z, 0.030) for u, z in loop], hull(density=0.6), closed=True, out=lambda p: p - mid)
        band(name, [G(u, z, 0.006) for u, z in hole], [G(u, z, 0.030) for u, z in hole], RUBBERP, closed=True, out=lambda p: mid - p)
        skin(name + "@glass", lambda u, z: G(u, z, 0.018), grown(hole, 0.008), GLASSP, sid)
        box(name, G(s_at(2.10, -1.4), -1.425, 0.039), (0.020, 0.030, 0.160), STEELP)


# ------------------------------------------------------------------ rotors

R_TIP, CHORD, R_PIN, R_ROOT = 9.140, 0.810, 1.020, 2.750


def head(n, hub, turn):
    """Articulated head: hub with its three flapping hinges, the pitch housings out to the lag hinges, dampers, droop stops."""
    asm("rotor_head")
    h = v3(hub)
    black = part((44, 44, 45), s="metal", density=1.1, dirt=0.3)
    lathe(n, h, (0, 1, 0), [(0.0, 0.205), (0.105, 0.200), (0.150, 0.170), (0.205, 0.120), (0.215, -0.085), (0.170, -0.130), (0.170, -0.160)], part((40, 40, 41), [["hub_bolts"]], s="metal", density=1.3, dirt=0.3, **PLAIN), 18)
    lathe(n, h, (0, 1, 0), [(0.0, 0.262), (0.070, 0.258), (0.090, 0.205)], part((120, 122, 120), s="metal", density=1.2), 12)
    yellow = part((206, 160, 44), s="paint", density=1.6, dirt=0.2)
    for k in range(3):
        a = 2 * math.pi * k / 3
        o = v3((math.sin(a), 0, math.cos(a)))               # out along the blade
        t = v3((math.cos(a), 0, -math.sin(a))) * turn        # towards its leading edge
        up = v3((0, 1, 0))
        # flapping hinge: pin across the arm, with its big round covers
        c = h + o * 0.300
        cyl(n, c - t * 0.185, c + t * 0.185, 0.096, black, n=12, cap0=part((46, 46, 47), [["bolt_face", 0.09]], s="metal", density=2.2, dirt=0.2), cap1=part((46, 46, 47), [["bolt_face", 0.09]], s="metal", density=2.2, dirt=0.2))
        # pitch housing
        M = [h + o * r for r in (0.270, 0.420, 0.520, 0.800, 0.860)]
        loft(n, [section(p, t, up, w, hh, min(w, hh) * 0.46, 2) for p, (w, hh) in zip(M, ((0.24, 0.17), (0.22, 0.19), (0.205, 0.205), (0.195, 0.195), (0.230, 0.230)))], black, smoothed=0.5)
        cyl(n, h + o * 0.560, h + o * 0.585, 0.108, part((150, 40, 34), s="paint", density=1.4, dirt=0.1), n=12)
        # lag hinge: fork and upright pin
        p = h + o * R_PIN
        for s in (1, -1):
            loft(n, [section(h + o * r + up * (s * (0.075 + 0.035 * q)), t, up, w, 0.055, 0.018, 1) for q, (r, w) in enumerate(((0.840, 0.19), (0.930, 0.20), (1.060, 0.19)))], black, smoothed=0.6)
            cyl(n, p + up * (s * 0.090), p + up * (s * 0.185), 0.112, black, n=12, r1=0.100, cap1=part((46, 46, 47), [["bolt_face", 0.095]], s="metal", density=2.2, dirt=0.2))
            box(n, p + up * (s * 0.150) + o * 0.095, (0.034, 0.034, 0.034), yellow, r=rot(math.degrees(a), 0, 0))
        # lag damper from the housing to the blade's root
        q = h + o * 0.700 - t * 0.145 + up * 0.020
        e = h + o * 1.200 - t * 0.155 + up * 0.020
        pipe(n, [q, q + (e - q) * 0.62], 0.046, black, sides=8)
        pipe(n, [q + (e - q) * 0.60, e], 0.019, part((190, 191, 192), s="metal", density=1.0, dirt=0.1), sides=6)
        box(n, h + o * 0.690 - t * 0.110 + up * 0.020, (0.060, 0.060, 0.110), black, r=rot(math.degrees(a), 0, 0))
        # pitch link down to the swashplate
        g = h + o * 0.440 + t * 0.215
        box(n, (g + h + o * 0.440 + t * 0.10) / 2, (0.150, 0.055, 0.080), black, r=rot(math.degrees(a), 0, 0))
        pipe(n, [g + up * 0.02, h + o * 0.300 + t * 0.205 - up * 0.150], 0.018, STEELP, sides=6)
    lathe(n, h, (0, 1, 0), [(0.150, -0.105), (0.345, -0.115), (0.330, -0.155)], black, 18)


def blade(n, hub, k, turn):
    """One blade, drooping a hand's breadth: root socket, tapered spar, then full chord with its twist."""
    asm("rotor_blade")
    h = v3(hub)
    a = 2 * math.pi * k / 3
    o, t, up = v3((math.sin(a), 0, math.cos(a))), v3((math.cos(a), 0, -math.sin(a))) * turn, v3((0, 1, 0))
    # section: (chordwise from the pitch axis towards the leading edge, thickness), clockwise round from the trailing edge
    foil = [(-0.70, 0.0), (-0.45, 0.042), (-0.10, 0.076), (0.12, 0.074), (0.245, 0.044), (0.290, 0.0), (0.245, -0.036), (0.10, -0.052), (-0.20, -0.042), (-0.48, -0.018)]
    rings = []
    for r, w, thick, twist in ((0.955, 0.0, 1.0, 7), (1.120, 0.0, 1.05, 7), (1.45, 0.06, 1.0, 7), (2.05, 0.36, 1.0, 6.5), (R_ROOT, 1.0, 1.0, 6), (4.6, 1.0, 0.86, 3.2), (6.8, 1.0, 0.76, -0.4), (8.95, 1.0, 0.62, -4.0), (R_TIP, 1.0, 0.50, -4.3)):
        tw = math.radians(twist)
        ct, st = t * math.cos(tw) + up * math.sin(tw), up * math.cos(tw) - t * math.sin(tw)
        p = h + o * r - up * (0.0016 * max(0.0, r - 1.0) ** 2)
        ring = []
        for j, (c, y) in enumerate(foil):
            ang = math.pi * (1 - 2 * j / len(foil)) if j else math.pi
            round_ = (0.078 * math.cos(ang), 0.074 * math.sin(ang))
            flat = (c * CHORD, y * CHORD * thick)
            ring.append(p + ct * (round_[0] * (1 - w) + flat[0] * w) + st * (round_[1] * (1 - w) + flat[1] * w))
        rings.append(ring)
    loft(n, rings, part((36, 36, 38), [["rotor_blade"]], s="rubber", density=0.62, dirt=0.15, **PLAIN), smoothed=0.35)
    # weight fitting at the tip, trim tab
    box(n, h + o * 6.55 - t * (0.70 * CHORD + 0.030) - up * 0.052, (0.075, 0.006, 0.55), part((60, 60, 61), s="metal"), r=rot(math.degrees(a), 0, 0))


def copy(src, dst, place, turn, mirrored):
    """The faces of a node again elsewhere, on the same patches of the sheet."""
    for f in K.NODES[src]:
        k = -1 if mirrored else 1
        K.NODES.setdefault(dst, []).append({"p": [v3(place(p)) for p in f["p"][::k]], "n": [v3(turn(d)) for d in f["n"][::k]], "uv": f["uv"][::k], "i": f["i"], "bake": False, "c": f["c"]})


def build():
    fuselage("body")
    glazing()
    forward_pylon("body")
    aft_pylon("body")
    spine("body")
    pods("body")
    engines("body")
    gear("body")
    fittings("body")
    tail("body")
    ramp_part()
    hinge = upper_door()
    gun_windows()
    hub, shift = v3(HUB_F), v3(HUB_A) - v3(HUB_F)
    head("rotor", HUB_F, 1)
    blade("rotor_blade_0", HUB_F, 0, 1)
    for k in (1, 2):
        c, q = math.cos(2 * math.pi * k / 3), math.sin(2 * math.pi * k / 3)
        turn = np.array([(c, 0, q), (0, 1, 0), (-q, 0, c)])
        copy("rotor_blade_0", "rotor_blade_%d" % k, lambda p: turn @ (p - hub) + hub, lambda d: turn @ d, False)
    for a, b in (("rotor", "rotor_aft"), ("rotor_blade_0", "rotor_aft_blade_0"), ("rotor_blade_1", "rotor_aft_blade_2"), ("rotor_blade_2", "rotor_aft_blade_1")):
        copy(a, b, lambda p: T.flip_x(p) + shift, T.flip_x, True)
    return {"cargo_doors": [float(c) for c in hinge]}

"""Outside of the AH-6M, after photographs of 160th SOAR aircraft: skin, windscreen frames and panes, engine cowling, boom, tail,
skids, sensor ball, weapon planks with a three-barrelled .50 gun and a seven-tube rocket pod a side, six-bladed rotor, tail rotor.
Doors are off, as the gunships fly. Built by model_ah6.py; the cabin's surface is ah6_shape.py's.
"""
import functools
import math

import numpy as np

import ah6_shape as S
import truck_kit as T
from truck_kit import K, asm, band, box, cyl, disc, grown, lathe, loft, norm, paint, pipe, rot, rounded, section, skin, smooth, v3  # noqa: F401

BODY = (60, 62, 58)                         # faded black
BLACK, DARK, STEEL, ALU = (34, 34, 35), (46, 47, 46), (112, 113, 112), (160, 162, 163)
PLAIN = dict(noedge=True)
RIM = 0.034                                 # skin to lining
SERIAL, SHORT = "25386", "386"
STENCIL = (104, 107, 102)


def hull(d=(), density=1.0, **kw):
    """Painted skin: takes the camouflage; dust, soot and wear are laid on by place."""
    return paint(BODY, "flat2", list(d), density=density, body=True, **{**PLAIN, "dirt": 1.0, **kw})


def part(c, d=(), s="vinyl", density=1.0, dirt=0.6, **kw):
    return paint(c, s, list(d), density=density, dirt=dirt, **kw)


BLACKP, DARKP, STEELP, ALUP = part(BLACK, s="rubber"), part(DARK, s="metal", density=0.6), part(STEEL, s="metal"), part(ALU, s="metal")
RUBBERP, SOOTP = part((28, 28, 28), s="rubber"), part((22, 21, 20), s="rubber", density=0.5)
GLASSP = paint((111, 149, 149), "flat", density=0.1)
MOVED = {}                                  # pivots of parts that turn


def turned(n, c, axis, profile, spec, steps=20, inward=False):
    """Surface of revolution listed along its axis, facing outward."""
    lathe(n, c, axis, profile, spec, steps, flip=not inward)


def circle(u, v, r, n=20):
    return [(u + r * math.cos(2 * math.pi * k / n), v + r * math.sin(2 * math.pi * k / n)) for k in range(n)]


# ------------------------------------------------------------------ pieces of the cabin's surface

SCALE = 0.95
CHARTS = {"pole": (lambda p: tuple(q * SCALE for q in S.pole_of(p)), lambda u, v: S.pole(u / SCALE, v / SCALE)), "tube": (S.tube_of, S.tube)}


def patch(n, loop, chart, spec, uv, holes=(), step=0.13, d=0.0, face=1, mirror=None):
    """Piece of the surface inside a loop of points on it, d under it. Its border runs through exactly those points."""
    from mathutils import Vector
    from mathutils.geometry import delaunay_2d_cdt
    to, fro = CHARTS[chart]
    loops = [list(loop)] + [list(h) for h in holes]
    flat = [[to(p) for p in q] for q in loops]
    exact = [v3(p) for q in loops for p in q]
    pts, edges = [p for q in flat for p in q], []
    b = 0
    for q in flat:
        edges += [(b + i, b + (i + 1) % len(q)) for i in range(len(q))]
        b += len(q)
    segs = np.array([(*pts[i], *pts[j]) for i, j in edges])

    def far(p):
        a, q = segs[:, :2], segs[:, 2:] - segs[:, :2]
        t = np.clip(((p - a) * q).sum(1) / np.maximum((q * q).sum(1), 1e-12), 0, 1)
        return np.sqrt((((a + q * t[:, None]) - p) ** 2).sum(1)).min()
    lo, hi = np.min(flat[0], axis=0), np.max(flat[0], axis=0)
    for i in range(1, int((hi[0] - lo[0]) / step) + 1):
        for j in range(1, int((hi[1] - lo[1]) / step) + 1):
            q = (lo[0] + i * step, lo[1] + (j - 0.5 * (i % 2)) * step)
            if T.inside(q, flat[0]) and not any(T.inside(q, h) for h in flat[1:]) and far(np.array(q)) > step * 0.45:
                pts.append(q)
    V, _, faces, origin, *_ = delaunay_2d_cdt([Vector(p) for p in pts], edges, [], 0, 1e-7)
    at, nrm = [], []
    for i, q in enumerate(V):
        mine = [k for k in origin[i] if k < len(exact)]
        p = exact[mine[0]] if mine else fro(*q)
        at.append(p)
        nrm.append(S.normal(p))
    low = [S.inward(p, d) if d else p for p in at]
    isl = K.island(dict(spec), (np.zeros(3), np.zeros(3)))
    piece = K.new_part(n, "panel")
    for f in faces:
        c = np.mean([V[i] for i in f], axis=0)
        if not T.inside(c, flat[0]) or any(T.inside(c, h) for h in flat[1:]):
            continue
        P = [low[i] for i in f]
        q = K.newell(P)
        if np.linalg.norm(q) < 1e-8:
            continue
        N, U = [nrm[i] * face for i in f], [uv(at[i]) for i in f]
        if np.dot(q, sum(N)) < 0:
            P, N, U = P[::-1], N[::-1], U[::-1]
        T.emit(n, P, U, isl, N, True, piece)
        if mirror:
            T.emit(mirror, [T.flip_x(p) for p in P[::-1]], U[::-1], isl, [T.flip_x(q) for q in N[::-1]], False, piece)
    return isl


@functools.lru_cache(maxsize=4000)
def girth(z):
    s = np.linspace(0, math.pi * S.GIRTH, 80)
    p = np.array([S.tube(q, z) for q in s])
    a = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    return s, a - np.interp(math.pi / 2 * S.GIRTH, s, a)


def unrolled(p):
    """(station, metres up from the widest line): the tail and the roof laid flat."""
    s, z = S.tube_of(p)
    q, a = girth(round(z, 4))
    return z, -float(np.interp(s, q, a))


UV_POLE = lambda p: (CHARTS["pole"][0](p)[1], CHARTS["pole"][0](p)[0])              # yaw across, pitch up: the nose as seen from ahead
UV_SIDE = lambda p: (float(p[2]), float(p[1]))


def loops():
    """The skin's panels, port side: name -> (loop, chart, holes, uv, marks the painter needs)."""
    s = S
    panes = s.panes()
    fd1, fd2, fd3, fd4 = (s.sides(q) for q in (s.FD1, s.FD2, s.FD3, s.FD4))
    rd1, rd2, rd3, rd4 = (s.sides(q) for q in (s.RD1, s.RD2, s.RD3, s.RD4))
    post, back = s.sides(s.POST), s.sides(s.BACK)
    roof_ring = s.ring(s.Z_ROOF, 2.080, "top", 8)
    chin_ring = s.ring(s.Z_FRONT, "low", s.SILL, 8)
    rear_ring = s.ring(s.Z_REAR, 1.850, "top", 8)
    back_ring = s.ring(s.Z_BACK, "low", s.SILL, 8)
    out = {}
    out["front"] = (s.prow() + chin_ring[1:] + fd1[1:] + roof_ring[1:-1], "pole", list(panes.values()), UV_POLE, {})
    out["low"] = (chin_ring[::-1][:-1] + s.ridge(s.Z_FRONT, s.Z_BACK, 0.13, False) + back_ring[1:] + back[::-1][1:] + rd4[1:] + post[::-1][1:] + fd4[1:-1], "tube", [], unrolled, {})
    head = [s.side(0.212 + (0.352 - 0.212) * k / 2, s.Y_POST) for k in range(3)]
    out["post"] = (post + rd1[1:] + head[1:] + fd3[1:-1], "tube", [], UV_SIDE, {})
    out["roof"] = (s.ridge(s.Z_ROOF, s.Z_REAR, 0.13) + rear_ring[::-1][1:] + rd2[::-1][1:] + head[1:] + fd2[::-1][1:] + roof_ring[1:-1], "tube", [], unrolled, {})
    ring = s.ring(s.AFT, "top", "low", 12)
    out["aft"] = (s.ridge(s.Z_REAR, s.AFT, 0.14) + ring[1:] + s.ridge(s.AFT, s.Z_BACK, 0.14, False)[1:] + back_ring[1:] + back[::-1][1:] + rd3[::-1][1:] + rear_ring[1:-1], "tube", [], unrolled, {})
    return out, panes


def fuselage(n):
    panels, panes = loops()
    for name, (loop, chart, holes, uv, marks) in panels.items():
        asm("skin_" + name)
        patch(n, loop, chart, hull([["skin_" + name, marks]], density=1.15 if name != "low" else 0.9), uv, holes, mirror=n, step=0.11 if name == "front" else 0.13)
    asm("door_edges")
    # reveals: from the skin in to the lining, all the way round
    edge = part((40, 41, 40), [["door_seal"]], s="rubber", density=0.9, dirt=0.5, **PLAIN)
    for loop in (S.front_door, S.rear_door):
        A, B = list(loop), [S.inward(p, RIM) for p in loop]
        mid = sum(A) / len(A)
        band(n, A, B, edge, mirror=n, closed=True, out=lambda p: (mid - p) * (0, 1, 1))
    return panes


def glazing(panes):
    """Panes on a node of their own, just inside the skin; a black seal round each; the bent deflector ahead of each front door."""
    seal = part((26, 26, 27), s="rubber", density=0.8, dirt=0.2)
    for name, loop in panes.items():
        asm("pane_" + name)
        node = "glass_windshield"
        patch(node, loop, "pole", GLASSP, UV_POLE, step=0.12, d=0.006, mirror=node)
        A, B = list(loop), [S.inward(p, RIM) for p in loop]
        mid = sum(A) / len(A)
        band("body", A, B, seal, mirror="body", closed=True, out=lambda p: mid - p)
    asm("deflector")
    # clear strip along the front door's forward edge, sprung out into the wind
    run = [q for q in S.curve(S.FD1, 0.07) if q[1] > 1.04 and q[0] > 1.06]
    A = [S.inward(S.side(z, y), -0.012) for z, y in run]
    B = []
    for i, (z, y) in enumerate(run):                           # narrow at both ends, sprung out most in the middle
        k = math.sin(math.pi * (i + 0.6) / (len(run) + 0.2)) ** 0.6
        c = np.array((0.62, 1.42)) - (z, y)
        c = c / np.linalg.norm(c) * 0.105 * k
        q = S.side(z + c[0], y + c[1])
        B.append(S.inward(q, -0.012 - 0.036 * k))
    band("glass_windshield", A, B, GLASSP, mirror="glass_windshield", out=lambda p: (1, 0, 0.4))
    for a in A[2::4]:                                          # studs holding its edge off the frame
        o = S.normal(S.on(a))
        for s in (1, -1):
            f = v3((s, 1, 1))
            cyl("body", (a - o * 0.014) * f, (a + o * 0.005) * f, 0.0085, BLACKP, n=6)


def nose(n):
    asm("nose_vent")
    c = S.front(0.0, 1.560)
    o = S.normal(c)
    turned(n, c, o, [(0.082, -0.016), (0.080, 0.010), (0.070, 0.018), (0.060, 0.016), (0.055, 0.001)], part(BLACK, s="metal", density=1.2, dirt=0.4), 18)
    disc(n, c + o * 0.003, o, 0.058, part((18, 18, 18), [["vent_mesh", 0.056]], s="metal", density=1.8, dirt=0.2), 16, up=(0, 1, 0))
    asm("landing_light")
    c = S.front(0.0, 1.075)
    d = norm(v3((0, -0.10, 1)))
    turned(n, c, d, [(0.104, -0.006), (0.100, 0.018), (0.082, 0.036), (0.070, 0.036), (0.066, 0.020)], hull(density=1.2), 18)
    turned(n, c, d, [(0.0, -0.034), (0.096, -0.030), (0.104, -0.006)], part(DARK, s="metal", density=0.8, dirt=0.2), 18)       # its bucket, seen from the cockpit
    turned(n, c + d * 0.020, d, [(0.066, 0.0), (0.050, 0.022), (0.026, 0.033), (0.0, 0.036)], part((188, 194, 196), [["lens", 0.066]], s="glass", density=1.8, dirt=0.1, unique=True), 16)
    asm("nose_number")
    before = len(K.NODES[n])
    F = lambda x, y: S.inward(S.front(abs(x), y) * (1 if x >= 0 else -1, 1, 1), -0.0025)
    skin(n, F, [(-0.118, 1.265), (0.118, 1.265), (0.118, 1.365), (-0.118, 1.365)], hull([["word", SHORT, 0.085]], density=2.0), (0, 0, 1), us=[0.0], uv=lambda x, y: (-x, y))
    T.decal(n, before)
    asm("probe")
    p = S.front(0.300, 2.020) if S.x_at(2.02, 1.2) > 0.3 else S.side(1.3, 2.02)
    o = S.normal(p)
    cyl(n, p - o * 0.010, p + o * 0.016, 0.020, BLACKP, n=10)
    pipe(n, [p + o * 0.010, p + o * 0.030 + (0, 0.070, 0.035)], 0.0055, BLACKP, sides=5)


def pod_fairing(n):
    """Beak under the nose with the sensor ball, pitot tube, equipment blister, aerials."""
    asm("beak")
    plan = S.curve([(0.0, 1.862), (0.100, 1.852), (0.178, 1.835), (0.200, 1.930), (0.178, 2.070), (0.115, 2.170), (0.0, 2.215)], 0.065)
    plan[0], plan[-1] = (0.0, 1.862), (0.0, 2.215)
    top, low = [(x, 0.905 - 0.020 * max(0, z - 2.0) / 0.2, z) for x, z in plan], [(x * 0.94, 0.855, z - 0.015) for x, z in plan]
    skin(n, lambda x, z: v3((x, 0.905 - 0.020 * max(0.0, z - 2.0) / 0.2, z)), plan, hull(density=1.0), (0, 1, 0), mirror=n)
    band(n, top[1:], low[1:], hull(density=1.0), mirror=n, out=lambda p: (p[0], 0, p[2] - 1.9))
    skin(n, lambda x, z: v3((x * 0.94, 0.855, z - 0.015)), plan, hull(density=0.8), (0, -1, 0), mirror=n)
    asm("sensor_ball")
    c = v3((0, 0.590, 1.985))
    dark = part((42, 43, 43), [["ball_band"]], s="metal", density=1.2, dirt=0.4)
    turned(n, (0, 0, 1.985), (0, 1, 0), [(0.080, 0.690), (0.094, 0.725), (0.104, 0.750), (0.104, 0.800), (0.118, 0.812), (0.118, 0.856)], part((40, 41, 41), [["louvre_ring"]], s="metal", density=1.4, dirt=0.4), 18)
    prof = [(0.136 * math.sin(math.radians(a)), -0.136 * math.cos(math.radians(a))) for a in (0, 14, 32, 52, 72, 90, 108, 128, 146)]
    turned(n, c, (0, 1, 0), [(r, d) for r, d in prof], dark, 20)
    f = v3((0, 0, 1))
    for x, y, r, kind in ((-0.042, 0.018, 0.047, "lens_big"), (0.048, 0.040, 0.026, "lens_small"), (0.046, -0.028, 0.030, "lens_small")):
        depth = math.sqrt(max(0.0, 0.136 ** 2 - x * x - y * y)) - 0.016
        q = c + v3((x, y, depth))
        cyl(n, q - f * 0.02, q + f * 0.020, r * 1.14, BLACKP, n=14, cap0=False, cap1=part((20, 24, 28), [[kind, r]], s="metal", density=3.2, dirt=0.0, unique=True))
    for s in (1, -1):
        cyl(n, c + (s * 0.120, 0.01, 0), c + (s * 0.146, 0.01, 0), 0.050, BLACKP, n=12, cap0=False)
    asm("pitot")
    pipe(n, [(0.150, 0.885, 1.960), (0.290, 0.890, 2.020), (0.315, 0.890, 2.060), (0.318, 0.890, 2.290)], 0.0095, ALUP, sides=6)
    pipe(n, [(0.318, 0.890, 2.080), (0.318, 0.890, 2.180)], 0.014, BLACKP, sides=6)
    asm("belly_blister")
    sec = lambda z, w, y0, y1: [v3((a, b, z)) for a, b in ((0.0, y0), (w * 0.8, y0 + 0.004), (w, min(y0 + 0.030, S.y_low(w, z) - 0.004)), (w * 1.02, S.y_low(w, z) + 0.026))]
    loft(n, [sec(1.760, 0.05, 0.835, 0.84), sec(1.690, 0.10, 0.735, 0.82), sec(1.600, 0.17, 0.620, 0.80), sec(1.435, 0.185, 0.565, 0.70), sec(1.270, 0.19, 0.520, 0.70), sec(1.160, 0.182, 0.510, 0.66), sec(1.060, 0.17, 0.505, 0.62), sec(1.000, 0.15, 0.540, 0.60), sec(0.920, 0.12, 0.590, 0.60)],
         hull([["blister"]], density=0.9), closed=False, mirror=n, smoothed=0.75, out=lambda p: (p[0], p[1] - 0.75, (p[2] - 1.35) * 0.4))
    asm("aerials")
    for z, h, w in ((0.440, 0.150, 0.120), (-0.180, 0.110, 0.090)):
        plate(n, [(0, 0.560, z + w / 2), (0, 0.560, z - w / 2), (0, 0.560 - h, z - w * 0.62), (0, 0.560 - h, z - w * 0.10)], (0.009, 0, 0), BLACKP)
        box(n, (0, 0.552, z), (0.050, 0.012, w * 1.3), BLACKP, skip=("+y",))
    cyl(n, (0, 0.560, 0.080), (0, 0.480, 0.080), 0.036, part((46, 46, 46), s="metal"), n=12, cap0=False)
    turned(n, (0, 0.480, 0.080), (0, -1, 0), [(0.034, 0.0), (0.034, 0.030), (0.022, 0.046), (0.0, 0.050)], part((170, 60, 48), [["beacon"]], s="glass", density=1.6, dirt=0.1), 12)


def away(poly):
    """Function giving the outward direction of the polygon's side nearest to a point (x, z): edges of plates with notches."""
    p = np.array(poly, float)
    q = np.roll(p, -1, axis=0)
    d = q - p
    n = np.column_stack([d[:, 1], -d[:, 0]]) * np.sign(np.sum(p[:, 0] * q[:, 1] - q[:, 0] * p[:, 1]))

    def f(at):
        c = np.array((at[0], at[2]))
        t = np.clip(((c - p) * d).sum(1) / np.maximum((d * d).sum(1), 1e-12), 0, 1)
        k = int(np.argmin((((p + d * t[:, None]) - c) ** 2).sum(1)))
        return n[k][0], 0.0, n[k][1]
    return f


def plate(n, pts, half, spec, taper=1.0, mirror=None):
    """Flat plate with square edges: an outline moved by +half and -half."""
    h = v3(half)
    A, B = [v3(p) + h for p in pts], [v3(p) - h for p in pts]
    mid = sum(v3(p) for p in pts) / len(pts)
    T.fan(n, A, spec, h, mirror=mirror)
    T.fan(n, B, spec, -h, mirror=mirror)
    band(n, A, B, spec, mirror=mirror, closed=True, out=lambda p: (p - mid) - h * np.dot(p - mid, h) / np.dot(h, h), smoothed=False)


# ------------------------------------------------------------------ engine cowling ("doghouse")

dog_top = smooth([(-1.60, 2.566), (-0.15, 2.686), (0.06, 2.690), (0.16, 2.662), (0.235, 2.585), (0.285, 2.460), (0.310, 2.340)])
dog_half = smooth([(-1.60, 0.222), (-0.60, 0.272), (-0.10, 0.300), (0.12, 0.305), (0.310, 0.285)])
DOG_FRONT, DOG_REAR = -0.085, -1.555


def dog_low(z):
    x = dog_half(z) + 0.028
    w, t, b = boom_at(z)
    over = b + (t - b) * math.sqrt(max(0.0, 1 - (x / w) ** 2)) if x < w else 0.0
    return max(S.y_top(x, z), over) - (0.024 if z > -0.64 else 0.050)


def boom_at(z):
    """Half width of the boom's fairing, its top, its widest line."""
    z = min(z, -0.20)
    return S.boom_half(z), S.boom_top(z), S.boom_low(z) + (S.boom_top(z) - S.boom_low(z)) * S.boom_round(z)


def cowling(n):
    asm("cowling")
    side_ = lambda z: [(dog_half(z) + 0.028, dog_low(z)), (dog_half(z) + 0.006, dog_low(z) + 0.11)]

    def ring(z, lean=0.0):
        t, w = dog_top(z), dog_half(z)
        r = 0.085
        pts = side_(z) + [(w + 0.004, dog_low(z) + 0.135), (w, t - r - 0.020), (w, t - r)] + [(w - r + r * math.cos(math.radians(a)), t - r + r * math.sin(math.radians(a))) for a in (30, 60, 90)] + [(0.0, t + 0.006)]
        return [v3((x, y, z + lean * (2.60 - y))) for x, y in pts]
    zs = [DOG_FRONT, -0.30, -0.60, -0.90, -1.20, -1.40]
    rings = [ring(z) for z in zs] + [ring(DOG_REAR, 0.30)]
    loft(n, rings, hull([["cowling"]], density=1.2), closed=False, mirror=n, smoothed=0.6, out=lambda p: (p[0], (p[1] - 2.45) * 0.7, 0))
    # rear face, leaning in towards its foot, with the oil cooler's outlet
    last = rings[-1]
    T.fan(n, last + [T.flip_x(p) for p in last[::-1][1:]], hull([["cowl_rear"]], density=1.2), (0, 0.2, -1))
    asm("intake")
    first = rings[0]
    roof = [v3((x, S.y_top(abs(x), DOG_FRONT) - 0.016, DOG_FRONT)) for x in (-0.22, -0.11, 0.0, 0.11, 0.22)]
    T.fan(n, [p + (0, 0, 0.001) for p in first + [T.flip_x(p) for p in first[::-1][1:]] + roof], part((24, 24, 24), [["intake_mesh"]], s="metal", density=1.2, dirt=0.6), (0, 0, 1))
    # cheeks either side of the mast: outer wall, rolled lip, inner wall
    def cheek(z):
        t, w, lo = dog_top(z), dog_half(z), dog_low(z)
        t = max(t, lo + 0.02)
        e = min(0.085, (t - lo) * 0.45)
        out = side_(z)
        out[1] = (out[1][0], min(out[1][1], t - e))
        return [v3((x, y, z)) for x, y in out + [(w, t - e), (w - 0.010, t - e * 0.35), (w - 0.030, t), (w - 0.052, t - e * 0.30), (w - 0.058, t - e), (w - 0.050, S.y_top(w - 0.050, z) - 0.020)]]
    loft(n, [cheek(z) for z in (DOG_FRONT, 0.02, 0.10, 0.17, 0.23, 0.270, 0.298)], hull([["cheek"]], density=1.1), closed=False, mirror=n, smoothed=0.45,
         out=lambda p: ((1 if p[0] > dog_half(p[2]) - 0.030 else -1), 0.3 if p[1] > dog_top(p[2]) - 0.03 else 0, 0.1))
    T.fan(n, cheek(DOG_FRONT), hull(), (0, 0, -1), mirror=n)   # seen over the cowling's shoulder from behind
    asm("cowling_scoop")
    for z in (-0.780,):
        w = dog_half(z)
        pts = [(w - 0.004, 2.475, z + 0.13), (w + 0.070, 2.445, z - 0.03), (w + 0.070, 2.375, z - 0.03), (w + 0.004, 2.360, z + 0.11)]
        T.fan(n, pts, hull(), (1, 0.1, 0.4), mirror=n)
        T.fan(n, [pts[0], pts[1], (w - 0.006, 2.470, z - 0.03)], hull(), (0, 1, 0), mirror=n)
        T.fan(n, [pts[3], pts[2], (w - 0.002, 2.365, z - 0.03)], hull(), (0, -1, 0), mirror=n)
        T.fan(n, [pts[1], pts[2], (w - 0.002, 2.365, z - 0.031), (w - 0.006, 2.470, z - 0.031)], SOOTP, (0, 0, -1), mirror=n)
    asm("strobe")
    z = -1.455
    y = dog_top(z)
    cyl(n, (0, y - 0.004, z), (0, y + 0.022, z), 0.050, BLACKP, n=14, cap0=False)
    turned(n, (0, y + 0.020, z), (0, 1, 0), [(0.042, 0.0), (0.042, 0.030), (0.028, 0.050), (0.0, 0.056)], part((176, 62, 50), [["beacon"]], s="glass", density=1.6, dirt=0.1), 14)
    asm("cowling_number")
    before = len(K.NODES[n])
    for s in (1, -1):
        F = lambda u, v: v3((s * (dog_half(u) + 0.0070), v, u))
        skin(n, F, [(-0.800, 2.440), (-0.220, 2.440), (-0.220, 2.588), (-0.800, 2.588)], hull([["word", SERIAL, 0.130]], density=1.2), (s, 0, 0), us=[-0.5], uv=lambda u, v: (-s * u, v))
    T.decal(n, before)


# ------------------------------------------------------------------ boom and tail

def tail_boom(n):
    asm("boom")
    R_ = 0.195
    zs = [-2.05, -2.15, -2.25, -2.40, -2.55, -2.70, -2.95, -3.20, -3.45, -3.70, -3.95, -4.40, -4.95]
    us = [R_ * math.pi * k / 14 for k in range(15)]

    @functools.lru_cache(maxsize=None)
    def start(u):
        """Where this line leaves the cabin's skin, and a little before: no further, or it would show inside."""
        lo, hi = -1.98, -0.30
        for _ in range(40):
            mid = (lo + hi) / 2
            lo, hi = (lo, mid) if S.field(S.boom(u / R_, mid)) < -0.030 else (mid, hi)
        return lo
    ahead = 8                                                  # rows from there to the first whole ring

    def at(u, t):
        """Station of row t: the fairing's rows follow the line it starts on, so that no face is cut across."""
        if t >= ahead:
            return float(np.interp(t - ahead, range(len(zs)), zs))
        a = start(round(min(max(u, 0.0), R_ * math.pi), 6))
        return a + (zs[0] - a) * t / ahead
    F = lambda u, t: S.boom(u / R_, at(u, t))
    rows = list(range(1, ahead + len(zs) - 1))
    out = lambda p: (p[0] + 1e-3, p[1] - (S.boom_low(p[2]) + (S.boom_top(p[2]) - S.boom_low(p[2])) * S.boom_round(p[2])), 0)
    skin(n, F, [(0.0, 0.0), (R_ * math.pi, 0.0), (R_ * math.pi, ahead + len(zs) - 1.0), (0.0, ahead + len(zs) - 1.0)], hull([["boom", {"r": R_}]], density=1.1), out, us=us, vs=rows, mirror=n, uv=lambda u, t: (u, at(u, t)))
    asm("boom_word")
    before = len(K.NODES[n])
    for s in (1, -1):
        c = (-3.450, 1.935)
        tilt = (S.boom_top(-4.0) + S.boom_low(-4.0) - S.boom_top(-2.9) - S.boom_low(-2.9)) / 2 / 1.1       # the boom's axis falls aft
        def G(u, v):
            z = c[0] + u
            m = S.boom_low(z) + (S.boom_top(z) - S.boom_low(z)) * 0.5
            h = (S.boom_top(z) - S.boom_low(z)) / 2 + 0.004
            a = v / h
            return v3((s * (S.boom_half(z) + 0.004) * math.cos(a), m + h * math.sin(a), z))
        skin(n, G, [(-0.560, -0.075), (0.560, -0.075), (0.560, 0.075), (-0.560, 0.075)], hull([["word", "U.S. ARMY", 0.112]], density=1.3), (s, 0, 0), us=[-0.50, -0.25, 0.0, 0.25, 0.50], vs=[-0.035, 0.0, 0.035], uv=lambda u, v: (-s * u, v))
    T.decal(n, before)
    asm("boom_aerial")
    z = -2.230
    y = S.boom_top(z)
    box(n, (0, y + 0.006, z), (0.085, 0.026, 0.200), hull(), skip=("-y",))
    loft(n, [section((0, y + h, z - 0.02 * h), (1, 0, 0), (0, 0, 1), 0.016, w, 0.007, 1) for h, w in ((0.0, 0.060), (0.300, 0.040))], BLACKP)
    pipe(n, [(0, y + 0.300, z + 0.190), (0, y + 0.300, z - 0.200)], 0.0085, BLACKP, sides=6)
    for s in (1, -1):                                          # inlet-like aerials leaning out from the roof beside the cowling
        for z0, x0, h, w, lean in ((-0.060, 0.500, 0.300, 0.115, 0.10), (-0.420, 0.520, 0.430, 0.190, 0.14)):
            b = v3((s * x0, S.y_top(x0, z0) - 0.002, z0))
            up = norm(v3((s * 0.28, 1, -0.16)))
            t = norm(np.cross(up, (0, 0, 1)))
            pts = [b + (0, 0, w / 2), b - (0, 0, w / 2), b + up * h - (0, 0, w * 0.42), b + up * h + (0, 0, w * 0.30)]
            plate(n, pts, t * 0.008, hull(density=0.9))
            o = S.normal(b)                                    # its foot lies on the roof's slope
            k = norm(np.cross(o, (0, 0, 1)))
            m = norm(np.cross(k, o))
            loft(n, [section(b + o * q, k, m, g, w * h_, 0.034 * g / 0.075, 2) for q, g, h_ in ((-0.010, 0.075, 1.35), (0.010, 0.075, 1.35), (0.030, 0.044, 1.14))], hull(), caps=(False, True))
            if h > 0.4:
                e = b + up * (h * 0.94) - v3((0, 0, w * 0.40))
                pipe(n, [e, e + (s * 0.010, -0.030, -0.240), e + (s * 0.015, -0.075, -0.470)], 0.011, BLACKP, sides=6)


FOIL = [(0.0, 0.0), (0.06, 0.36), (0.18, 0.50), (0.42, 0.46), (0.72, 0.26), (1.0, 0.03)]             # along the chord from the nose, half thickness


def wing(n, stations, across, spec, caps=(True, True), smoothed=0.5):
    """Loft of airfoils: stations [(nose, tail, thickness)], `across` the thickness direction."""
    a = v3(across)
    rings = []
    for nose_, tail_, t in stations:
        p, q = v3(nose_), v3(tail_)
        one = [p + (q - p) * u + a * (w * t) for u, w in FOIL]
        two = [p + (q - p) * u - a * (w * t) for u, w in FOIL[1:][::-1]]
        rings.append(one + two)
    loft(n, rings, spec, smoothed=smoothed, caps=caps)


def empennage(n):
    asm("fins")
    wing(n, [((0, y, a), (0, y, b), t) for y, a, b, t in ((1.780, -4.610, -5.150, 0.086), (1.900, -4.655, -5.185, 0.086), (2.400, -4.925, -5.330, 0.070), (2.955, -5.205, -5.540, 0.056))], (1, 0, 0), hull([["fin", {"foot": 1.78}]], density=1.15), caps=(False, True))
    wing(n, [((0, y, a), (0, y, b), t) for y, a, b, t in ((1.805, -4.700, -5.160, 0.066), (1.720, -4.720, -5.170, 0.080), (1.350, -4.840, -5.140, 0.066), (1.010, -4.955, -5.125, 0.050))], (1, 0, 0), hull([["fin_low"]], density=1.1), caps=(False, True))
    asm("stabilizer")
    Y = 2.968
    wing(n, [((x, Y, a), (x, Y, b), t) for x, a, b, t in ((-0.865, -5.265, -5.600, 0.034), (-0.30, -5.200, -5.600, 0.046), (0.0, -5.170, -5.605, 0.050), (0.30, -5.200, -5.600, 0.046), (0.865, -5.265, -5.600, 0.034))], (0, 1, 0), hull([["stab"]], density=1.0), caps=(False, False))
    asm("end_plates")
    for s in (1, -1):
        pts = [(-5.655, 3.170), (-5.500, 3.170), (-5.262, 3.015), (-5.290, 2.760), (-5.480, 2.745), (-5.590, 2.950)]
        plate(n, [(s * (0.868 + 0.10 * (y - Y)), y, z) for z, y in pts], (0.010, -0.001 * s, 0), hull([["end_plate"]], density=1.1))
        box(n, (s * 0.882, 2.965, -5.420), (0.016, 0.022, 0.200), BLACKP)
    asm("fin_number")
    before = len(K.NODES[n])
    for s in (1, -1):
        def F(u, v):
            y = 2.080 + v
            a, b = np.interp(y, (1.90, 2.40), (-4.655, -4.925)), np.interp(y, (1.90, 2.40), (-5.185, -5.330))
            k = (a - (-4.985 + u)) / (a - b)
            t = np.interp(y, (1.90, 2.40), (0.086, 0.070))
            return v3((s * (float(np.interp(k, [q[0] for q in FOIL], [q[1] for q in FOIL])) * t + 0.003), y, -4.985 + u))
        skin(n, F, [(-0.120, -0.052), (0.120, -0.052), (0.120, 0.052), (-0.120, 0.052)], hull([["word", SHORT, 0.086]], density=1.6), (s, 0, 0), us=[-0.04, 0.04], uv=lambda u, v: (-s * u, v))
    T.decal(n, before)
    asm("tail_skid")
    pipe(n, [(0, 1.060, -5.060), (0, 0.900, -5.085), (0, 0.760, -5.120), (0, 0.690, -5.190), (0, 0.672, -5.275), (0, 0.700, -5.350)], 0.0165, BLACKP, sides=7)
    asm("tail_lights")
    box(n, (0, 1.385, -5.185), (0.050, 0.018, 0.130), hull())
    cyl(n, (0, 1.392, -5.205), (0, 1.420, -5.205), 0.030, BLACKP, n=12, cap0=False)
    turned(n, (0, 1.420, -5.205), (0, 1, 0), [(0.026, 0.0), (0.026, 0.052), (0.015, 0.072), (0.0, 0.076)], part((206, 208, 200), [["beacon"]], s="glass", density=1.6, dirt=0.1), 12)
    cyl(n, (0, 1.376, -5.215), (0, 1.350, -5.232), 0.018, part((210, 212, 206), s="glass", dirt=0.1), n=10)
    asm("gearbox")
    metal = part((58, 59, 60), [["casting"]], s="metal", density=1.2, dirt=0.8)
    y = 1.752
    turned(n, (0, 1.794, -4.955), norm((0, y - 1.794, -0.285)), [(0.084, -0.014), (0.101, -0.004), (0.101, 0.020), (0.062, 0.030), (0.060, 0.150), (0.082, 0.158), (0.082, 0.172), (0.056, 0.186), (0.052, 0.250)], metal, 14)
    turned(n, (0, y, -5.240), (1, 0, 0), [(0.0, -0.062), (0.052, -0.058), (0.068, -0.030), (0.070, 0.030), (0.084, 0.044), (0.084, 0.060), (0.052, 0.075), (0.046, 0.190), (0.058, 0.196), (0.058, 0.212), (0.034, 0.224), (0.030, 0.300)], metal, 14)
    for a in (40, 160, 280):
        q = math.radians(a)
        pipe(n, [(0.065, y + 0.072 * math.sin(q), -5.240 + 0.072 * math.cos(q)), (0.200, y + 0.050 * math.sin(q), -5.240 + 0.050 * math.cos(q))], 0.007, STEELP, sides=5)


def exhaust(n):
    asm("exhaust")
    c = v3((0, 1.172, S.AFT))
    hot = part((86, 76, 64), [["burnt"]], s="metal", density=1.2, dirt=0.9)
    # from the hull's rim in to the pipe, then the pipe itself
    ring = S.ring(S.AFT, "top", "low", 12)
    ring = ring + [T.flip_x(p) for p in ring[::-1][1:-1]]
    inner = []
    for p in ring:
        d = p - c
        d[2] = 0
        inner.append(c + norm(d) * 0.138 + (0, 0, 0.030))
    band(n, ring, inner, SOOTP, closed=True, out=(0, 0, -1))
    a = norm((0, -0.06, -1))
    turned(n, c, a, [(0.134, -0.060), (0.134, 0.085), (0.130, 0.100), (0.122, 0.100)], hot, 20)
    turned(n, c, a, [(0.108, -0.160), (0.116, 0.020), (0.122, 0.100)], SOOTP, 20, inward=True)
    disc(n, c - a * 0.150, a, 0.112, part((14, 13, 13), [["turbine"]], s="metal", density=1.2, dirt=0.3), 16)
    cyl(n, c - a * 0.150, c - a * 0.060, 0.042, part((60, 54, 48), s="metal", dirt=0.6), n=12, r1=0.010, cap0=False)


# ------------------------------------------------------------------ landing gear

SKID_X = 1.080


def gear(n):
    asm("skids")
    tube_ = hull([["skid_tube"]], density=0.55, tube=True, seam=True)
    path = [(SKID_X, 0.050, -0.800), (SKID_X, 0.050, 0.45), (SKID_X, 0.050, 1.700), (SKID_X, 0.066, 1.830), (SKID_X, 0.108, 1.960), (SKID_X, 0.190, 2.120)]
    pipe(n, path, 0.047, tube_, sides=9, mirror=n, caps=True)
    shoe = part((30, 30, 30), s="rubber", density=0.6, dirt=1.0)
    for z0, z1 in ((-0.785, -0.560), (-0.480, -0.160), (0.900, 1.180)):
        loft(n, [section((SKID_X, 0.034, z), (1, 0, 0), (0, 1, 0), 0.108, 0.066, 0.030, 2) for z in (z0, z1)], shoe, mirror=n)
    for z in (0.020, 0.560):                                   # lugs for the ground handling wheels
        box(n, (SKID_X, 0.108, z), (0.050, 0.050, 0.120), BLACKP, skip=("-y",))
        box(n, (-SKID_X, 0.108, z), (0.050, 0.050, 0.120), BLACKP, skip=("-y",))
    asm("legs")
    for top_, low_, c0, c1, t0, t1 in (((0.500, 0.665, 0.850), (SKID_X - 0.020, 0.080, 1.000), 0.245, 0.130, 0.105, 0.072), ((0.425, 0.765, -0.655), (SKID_X - 0.020, 0.080, -0.620), 0.400, 0.215, 0.110, 0.072)):
        a, b = v3(top_), v3(low_)
        d = norm(b - a)
        ax = norm((0, 0, 1) - d * d[2])
        ay = np.cross(d, ax)
        oval = lambda p, c, t: [p + ax * (c / 2 * math.cos(q)) + ay * (t / 2 * math.sin(q)) for q in np.linspace(0, 2 * math.pi, 15)[:-1]]
        L = float(np.linalg.norm(b - a))
        loft(n, [oval(a + (b - a) * f, c0 + (c1 - c0) * f, t0 + (t1 - t0) * f) for f in (0.0, 0.34, 0.68, 1.0)], hull([["leg"]], density=0.85), mirror=n, smoothed=0.4, caps=(True, True))
        # clamp round the skid, sleeve where the strut telescopes
        f = 0.60
        loft(n, [oval(a + (b - a) * q, c0 + (c1 - c0) * q + 0.018, t0 + (t1 - t0) * q + 0.018) for q in (f, f + 0.045 / L)], BLACKP, mirror=n, smoothed=0.4)
        loft(n, [section((SKID_X, 0.052, b[2] + o), (1, 0, 0), (0, 1, 0), 0.118, 0.112, 0.045, 2) for o in (-c1 * 0.62, c1 * 0.62)], hull(density=0.8), mirror=n)
    asm("step_light")
    for s in (1, -1):
        p = v3((s * 0.790, 0.360, 0.990))
        pipe(n, [p - (0, 0, 0.06), p + (s * 0.010, -0.005, 0.110), p + (s * 0.012, -0.018, 0.150)], 0.028, BLACKP, sides=9)
        cyl(n, p + (s * 0.012, -0.018, 0.140), p + (s * 0.012, -0.040, 0.168), 0.022, part((204, 208, 204), s="glass", density=1.4, dirt=0.1), n=10)


# ------------------------------------------------------------------ planks and weapons

PLANK_Y, GUN, POD = 0.952, (1.185, 0.650), (1.655, 0.630)


def plank(n):
    asm("plank")
    out = [(0.722, -0.410), (1.600, -0.410), (1.820, -0.330), (1.840, -0.230), (1.840, 0.330), (1.800, 0.420), (1.160, 0.420), (1.130, 0.500), (1.080, 0.530), (0.722, 0.530)]
    out = rounded(out, 0.040, 2)
    skin(n, lambda x, z: v3((x, PLANK_Y, z)), out, part((50, 51, 50), [["plank_top", {"outline": [list(p) for p in out]}]], s="vinyl", density=1.1, dirt=1.0, **PLAIN), (0, 1, 0), mirror=n)
    A, B = [v3((x, PLANK_Y, z)) for x, z in out], [v3((x, PLANK_Y - 0.048, z)) for x, z in out]
    band(n, A, B, hull(density=0.8), mirror=n, closed=True, out=away(out))
    skin(n, lambda x, z: v3((x, PLANK_Y - 0.048, z)), out, hull([["plank_low"]], density=0.8), (0, -1, 0), mirror=n)
    # carry-through beams from the cabin, struts down to the hull
    for z in (-0.260, 0.180):
        loft(n, [section((x, PLANK_Y - 0.078, z), (0, 0, 1), (0, 1, 0), 0.085, 0.060, 0.014, 1) for x in (S.x_at(PLANK_Y - 0.078, z) - 0.020, 1.560)], hull(density=0.8), mirror=n)
        e = S.ring(z, 0.700, "low", 6)[0]
        pipe(n, [e - S.normal(e) * 0.02, (1.330, PLANK_Y - 0.105, z)], 0.017, STEELP, sides=7, mirror=n)
        for s in (1, -1):
            box(n, e * (s, 1, 1) + S.normal(e) * (s * 0.010, 0.010, 0), (0.060, 0.060, 0.085), BLACKP)
            box(n, (s * 1.335, PLANK_Y - 0.112, z), (0.070, 0.040, 0.050), BLACKP)
    asm("tip_lights")
    for s, c in ((1, (196, 44, 36)), (-1, (44, 160, 74))):
        box(n, (s * 1.846, PLANK_Y - 0.022, 0.060), (0.020, 0.036, 0.070), BLACKP)
        cyl(n, (s * 1.852, PLANK_Y - 0.022, 0.060), (s * 1.872, PLANK_Y - 0.022, 0.060), 0.016, part(c, s="glass", density=1.6, dirt=0.0), n=8, cap0=False)


def pods(n):
    x, y = POD
    asm("rack")
    for s in (1, -1):
        loft(n, [section((s * x, PLANK_Y - 0.094, z), (1, 0, 0), (0, 1, 0), w, 0.092, 0.018, 1) for z, w in ((-0.560, 0.085), (-0.500, 0.118), (0.160, 0.118), (0.240, 0.080))], part((62, 64, 62), [["rack"]], s="metal", density=1.2, dirt=0.8))
        for z in (-0.390, 0.050):                              # sway braces
            for o in (1, -1):
                pipe(n, [(s * x, PLANK_Y - 0.115, z), (s * x + o * 0.098, PLANK_Y - 0.150, z), (s * x + o * 0.084, y + 0.096, z)], 0.012, BLACKP, sides=5)
    asm("rocket_pods")
    z0, z1, r = -1.110, 0.690, 0.138
    for s in (1, -1):
        c = v3((s * x, y, 0))
        turned(n, c, (0, 0, 1), [(0.112, z0 - 0.020), (r * 0.94, z0), (r, z0 + 0.040), (r, z1 - 0.018), (r * 0.965, z1)], part((74, 76, 62), [["pod"]], s="vinyl", density=0.62, dirt=0.9, **PLAIN), 22)
        disc(n, c + (0, 0, z1), (0, 0, 1), r * 0.966, part((104, 106, 98), [["tubes", r]], s="metal", density=2.6, dirt=0.4, unique=s > 0), 22)
        disc(n, c + (0, 0, z0 - 0.020), (0, 0, -1), 0.112, part((66, 66, 58), [["pod_rear", 0.112]], s="metal", density=1.6, dirt=0.8), 22)
        for k in range(7):                                     # warheads a little inside their tubes
            a = math.radians(60 * k + 30)
            q = c + (0 if k == 6 else 0.087 * math.cos(a), 0 if k == 6 else 0.087 * math.sin(a), z1)
            turned(n, q, (0, 0, 1), [(0.027, 0.001), (0.024, 0.010), (0.014, 0.026), (0.0, 0.034)], part((72, 78, 52), s="paint", density=1.2, dirt=0.2), 10)
    MOVED["rocket"] = [x, y]


def guns(n):
    """Three-barrelled .50 gun under each plank: receiver and mount on `n`, barrels on nodes that spin."""
    x, y = GUN
    black = part((46, 47, 48), s="metal", density=1.2, dirt=0.4)
    for s, node in ((1, "gun_spin_l"), (-1, "gun_spin_r")):
        asm("gun_mount")
        c = v3((s * x, y, 0))
        box(n, c + (0, 0.190, -0.170), (0.150, 0.060, 0.340), part((62, 64, 62), [["rack"]], s="metal", density=1.2, dirt=0.8))
        for z in (-0.290, -0.060):
            box(n, c + (0, 0.130, z), (0.034, 0.080, 0.060), black)
        asm("gun_body")
        turned(n, c, (0, 0, 1), [(0.0, -0.500), (0.046, -0.496), (0.052, -0.440), (0.080, -0.430), (0.092, -0.400), (0.092, -0.130), (0.104, -0.124), (0.104, -0.085), (0.078, -0.070), (0.070, 0.010), (0.050, 0.014)], part((50, 51, 52), [["gun_body"]], s="metal", density=1.5, dirt=0.5), 16)
        # motor on the outboard side, feeder inboard, spent case chute below
        cyl(n, c + (s * 0.105, 0.035, -0.440), c + (s * 0.105, 0.035, -0.190), 0.044, black, n=12)
        box(n, c + (-s * 0.095, 0.028, -0.270), (0.085, 0.125, 0.170), part((56, 57, 58), [["rack"]], s="metal", density=1.4, dirt=0.4), r=rot(0, 0, s * 14))
        loft(n, [section(c + (-s * a, -b, z), (1, 0, 0), (0, 0, 1), 0.060, 0.115, 0.012, 1) for a, b, z in ((0.030, 0.080, -0.270), (0.050, 0.160, -0.290), (0.030, 0.215, -0.330))], black)
        asm("gun_barrels")
        MOVED[node] = [float(q) for q in c]
        for k in range(3):
            a = math.radians(90 + 120 * k)
            q = c + (0.043 * math.cos(a), 0.043 * math.sin(a), 0)
            turned(node, q, (0, 0, 1), [(0.024, -0.040), (0.024, 0.160), (0.0185, 0.175), (0.0185, 0.985), (0.023, 0.990), (0.023, 1.075), (0.012, 1.075)], part((40, 41, 42), [["barrel"]], s="metal", density=1.0, dirt=0.2), 9)
            turned(node, q, (0, 0, 1), [(0.011, 1.030), (0.012, 1.075)], SOOTP, 9, inward=True)
            disc(node, q + (0, 0, 1.030), (0, 0, 1), 0.012, SOOTP, 9)
        for z, r, w in ((0.030, 0.074, 0.030), (0.470, 0.068, 0.034), (0.965, 0.070, 0.030)):
            turned(node, c, (0, 0, 1), [(0.0, z - w / 2), (r, z - w / 2 + 0.003), (r, z + w / 2 - 0.003), (0.0, z + w / 2)], black, 14)
        cyl(node, c + (0, 0, -0.02), c + (0, 0, 0.965), 0.013, black, n=6)


# ------------------------------------------------------------------ rotors

BLADES, R_TIP, CHORD = 6, 4.500, 0.200
R_HINGE, R_CUFF, R_ROOT = 0.150, 0.600, 0.900
FLAT = [(-0.70, 0.0), (-0.45, 0.042), (-0.10, 0.076), (0.12, 0.074), (0.245, 0.044), (0.290, 0.0), (0.245, -0.036), (0.10, -0.052), (-0.20, -0.042), (-0.48, -0.018)]      # (chordwise towards the leading edge, thickness)
LINKS = ((188, 40, 34), (52, 140, 66), (206, 168, 44), (60, 100, 176), (200, 200, 194), (48, 48, 49))


def mast(n):
    """What stands still under the rotor: static mast, lower swashplate with its three actuating rods."""
    asm("mast")
    h = v3(S.HUB)
    grey = part((66, 68, 68), [["casting"]], s="metal", density=1.0, dirt=1.0)
    turned(n, (0, 0, 0), (0, 1, 0), [(0.165, 2.392), (0.150, 2.440), (0.108, 2.490), (0.092, 2.620), (0.092, 2.667), (0.0, 2.668)], grey, 16)
    turned(n, (0, 0, 0), (0, 1, 0), [(0.092, 2.664), (0.186, 2.666), (0.192, 2.680), (0.186, 2.694), (0.0, 2.696)], part((78, 80, 80), s="metal", density=1.0, dirt=0.8), 18)
    for a in (20, 140, 260):
        q = math.radians(a)
        o = v3((math.sin(q), 0, math.cos(q)))
        pipe(n, [o * 0.215 + (0, 2.386, 0), o * 0.180 + (0, 2.668, 0)], 0.012, STEELP, sides=6)
        box(n, o * 0.178 + (0, 2.678, 0), (0.040, 0.044, 0.040), BLACKP, r=rot(a, 0, 0))
    del h


def head(n):
    asm("rotor_head")
    h = v3(S.HUB)
    black = part((44, 45, 46), s="metal", density=1.1, dirt=0.4)
    up = v3((0, 1, 0))
    # upper swashplate, rubber boot, hub, rain dome
    turned(n, h, up, [(0.080, -0.212), (0.190, -0.210), (0.198, -0.196), (0.190, -0.180), (0.084, -0.176)], part((84, 86, 86), s="metal", density=1.0, dirt=0.6), 18)
    turned(n, h, up, [(q, -0.176 + 0.011 * k) for k, q in enumerate((0.074, 0.088, 0.074, 0.088, 0.074, 0.088, 0.074, 0.086, 0.074))], RUBBERP, 14)
    turned(n, h, up, [(0.050, -0.092), (0.100, -0.090), (0.158, -0.076), (0.170, -0.050), (0.170, 0.028), (0.150, 0.044), (0.080, 0.050)], part((50, 51, 52), [["hub_bolts"]], s="metal", density=1.3, dirt=0.4), 18)
    turned(n, h, up, [(0.262, 0.050), (0.274, 0.056), (0.268, 0.072), (0.215, 0.112), (0.130, 0.142), (0.050, 0.152), (0.0, 0.153)], part((52, 53, 50), [["dome"]], s="metal", density=1.2, dirt=0.6, **PLAIN), 24)
    turned(n, h, up, [(0.262, 0.050), (0.080, 0.049)], DARKP, 24, inward=True)
    for k in range(BLADES):
        a = 2 * math.pi * k / BLADES
        o, t = v3((math.sin(a), 0, math.cos(a))), v3((math.cos(a), 0, -math.sin(a)))           # out along the blade; towards its leading edge
        # pitch housing with its horn, lag damper beside it, fork at the blade's root
        loft(n, [section(h + o * r, t, up, w, hh, min(w, hh) * 0.44, 2) for r, w, hh in ((0.120, 0.110, 0.105), (0.200, 0.120, 0.095), (0.260, 0.094, 0.094), (0.430, 0.088, 0.088), (0.500, 0.112, 0.092), (0.560, 0.118, 0.060))], black, smoothed=0.5)
        q = h + o * 0.350 - t * 0.092 + up * 0.004
        turned(n, q, o, [(0.0, -0.066), (0.038, -0.062), (0.046, -0.050), (0.046, 0.100), (0.036, 0.112), (0.0, 0.114)], part((40, 41, 42), [["damper", list(LINKS[k])]], s="metal", density=1.8, dirt=0.2), 10)
        pipe(n, [q + o * 0.112, h + o * 0.585 - t * 0.058], 0.013, ALUP, sides=6)
        box(n, h + o * 0.318 - t * 0.050, (0.050, 0.042, 0.070), black, r=rot(math.degrees(a), 0, 0))
        g = h + o * 0.240 + t * 0.150
        loft(n, [section(h + o * 0.245 + t * r, o, up, w, w * 0.7, 0.012, 1) for r, w in ((0.040, 0.070), (0.155, 0.038))], black)
        low = h + o * 0.165 + t * 0.110 - up * 0.196
        pipe(n, [g - up * 0.006, g + (low - g) * 0.30], 0.0085, ALUP, sides=6)
        pipe(n, [g + (low - g) * 0.28, g + (low - g) * 0.72], 0.0125, part(LINKS[k], s="paint", density=1.4, dirt=0.2), sides=6)
        pipe(n, [g + (low - g) * 0.70, low], 0.0085, ALUP, sides=6)
        for r in (0.520, 0.566):
            for e in (1, -1):
                cyl(n, h + o * r + t * (e * 0.030) - up * 0.036, h + o * r + t * (e * 0.030) + up * 0.038, 0.013, ALUP, n=6)


def blade(n, k):
    """One blade: doubler plates at the root, cambered section twisted eight degrees, swept and thinned towards the tip."""
    asm("rotor_blade")
    h = v3(S.HUB)
    a = 2 * math.pi * k / BLADES
    o, t, up = v3((math.sin(a), 0, math.cos(a))), v3((math.cos(a), 0, -math.sin(a))), v3((0, 1, 0))
    rings = []
    #        radius  square root..foil  thickness  twist  chord  swept back
    for r, w, thick, twist, chord, sweep in ((0.545, 0.0, 1.0, 8, 1.0, 0.0), (0.640, 0.10, 1.0, 8, 1.0, 0.0), (R_ROOT, 1.0, 1.0, 7.6, 1.0, 0.0), (2.00, 1.0, 0.92, 5.0, 1.0, 0.0), (3.20, 1.0, 0.80, 2.2, 1.0, 0.0),
                                             (4.16, 1.0, 0.66, 0.4, 1.0, 0.0), (4.36, 1.0, 0.54, 0.1, 0.86, 0.026), (R_TIP, 1.0, 0.34, 0.0, 0.56, 0.078)):
        q = math.radians(twist)
        ct, st = t * math.cos(q) + up * math.sin(q), up * math.cos(q) - t * math.sin(q)
        p = h + o * r - up * (0.0018 * max(0.0, r - 0.9) ** 2) - ct * sweep
        block = [(-0.054, 0.0), (-0.054, 0.014), (-0.020, 0.016), (0.020, 0.016), (0.054, 0.014), (0.054, 0.0), (0.054, -0.014), (0.020, -0.016), (-0.020, -0.016), (-0.054, -0.014)]
        rings.append([p + ct * (b[0] * (1 - w) + c * CHORD * chord * w) + st * (b[1] * (1 - w) + y * CHORD * thick * w) for b, (c, y) in zip(block, FLAT)])
    loft(n, rings, part((38, 39, 41), [["rotor_blade"]], s="rubber", density=0.55, dirt=0.15, **PLAIN), smoothed=0.35)
    # trim tab behind the trailing edge
    p = h + o * 3.20 - t * (0.70 * CHORD + 0.012) - up * 0.016
    box(n, p, (0.030, 0.003, 0.260), part((70, 71, 72), s="metal"), r=rot(math.degrees(a), 0, 0))


def tail_rotor(n):
    """Four blades in two pairs a hand apart on the shaft, scissored 55 and 125 degrees."""
    asm("tail_rotor")
    h = v3(S.TAIL_HUB)
    x = v3((1, 0, 0))
    metal, black = part((70, 72, 73), s="metal", density=1.0, dirt=0.4), part((44, 45, 46), s="metal", density=1.0, dirt=0.3)
    turned(n, h, x, [(0.030, -0.104), (0.034, -0.060), (0.046, -0.054), (0.046, 0.054), (0.030, 0.062), (0.026, 0.090), (0.0, 0.094)], metal, 12)
    turned(n, h, x, [(0.028, -0.131), (0.052, -0.130), (0.052, -0.112), (0.030, -0.106)], STEELP, 12)
    for deg, off in ((35.0, 0.030), (90.0 + 0.0, -0.030), (215.0, 0.030), (270.0, -0.030)):
        a = math.radians(deg)
        o = v3((0, math.cos(a), math.sin(a)))                   # out along the blade
        t = norm(np.cross(x, o))                                # across it, in the disc
        c = h + x * off
        loft(n, [section(c + o * r, t, x, w, d, min(w, d) * 0.3, 1) for r, w, d in ((0.030, 0.052, 0.040), (0.150, 0.050, 0.036), (0.200, 0.066, 0.028), (0.250, 0.070, 0.020))], black, smoothed=0.5)
        pipe(n, [h - x * 0.120 + o * 0.052 + t * 0.012, c + o * 0.145 + t * 0.052], 0.0065, STEELP, sides=5)
        cyl(n, c + o * 0.215 - x * 0.022, c + o * 0.215 + x * 0.022, 0.012, ALUP, n=7)
        rings = []
        for r, thick, tw, chord in ((0.215, 0.9, 10, 0.72), (0.300, 1.0, 9, 1.0), (0.520, 0.85, 5, 1.0), (0.735, 0.70, 2, 1.0), (0.770, 0.40, 2, 0.86)):
            q = math.radians(tw)
            ct, st = t * math.cos(q) + x * math.sin(q), x * math.cos(q) - t * math.sin(q)
            rings.append([c + o * r + ct * (u * 0.130 * chord) + st * (v * 0.130 * thick) for u, v in FLAT])
        loft(n, rings, part((40, 41, 43), [["tail_blade"]], s="rubber", density=0.9, dirt=0.2, **PLAIN), smoothed=0.35)


def copy(src, dst, angle):
    """The faces of a node again, turned about the rotor's mast, on the same patches of the sheet."""
    c, q = math.cos(angle), math.sin(angle)
    m, h = np.array([(c, 0, q), (0, 1, 0), (-q, 0, c)]), v3(S.HUB)
    for f in K.NODES[src]:
        K.NODES.setdefault(dst, []).append({"p": [m @ (p - h) + h for p in f["p"]], "n": [m @ d for d in f["n"]], "uv": f["uv"], "i": f["i"], "bake": False, "c": f["c"]})


def build():
    MOVED.clear()
    n = "body"
    glazing(fuselage(n))
    nose(n)
    pod_fairing(n)
    cowling(n)
    tail_boom(n)
    empennage(n)
    exhaust(n)
    gear(n)
    plank(n)
    pods(n)
    guns(n)
    mast(n)
    head("rotor")
    blade("rotor_blade_0", 0)
    for k in range(1, BLADES):
        copy("rotor_blade_0", "rotor_blade_%d" % k, 2 * math.pi * k / BLADES)
    tail_rotor("tail_rotor")
    return dict(MOVED)

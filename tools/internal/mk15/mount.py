"""Mk 15: M61A1 modelled anew, mount re-unwrapped onto one painted sheet.

    python3 tools/internal/mk15/finish.py source <work dir>
    blender -b --factory-startup --python tools/internal/mk15/mount.py -- <work dir>
    python3 tools/internal/mk15/finish.py pack <work dir>

Muzzle z, clamp radius = old mesh: hit hulls + bolt socket stay.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import interior_m113 as M  # noqa: E402
from interior_m113 import K  # noqa: E402
from interior_m1a2 import basis, bolts, edgebolts, emit, face, island, norm, paint, panel, v3  # noqa: E402

HAZE, DECK, CRADLE = (132, 142, 146), (108, 117, 121), (148, 156, 158)
RADOME, DRUM, GUN = (212, 212, 204), (140, 148, 150), (54, 55, 57)
SLEEVE, STEEL, HOLE = (62, 63, 64), (92, 93, 92), (18, 18, 18)
AXIS, SPIN, HEAD = 1.676, "part1_0_geometry", "part1_geometry"
MUZZLE, SPLIT = 2.793, (2.20, 2.745)


def ring(axis, a):
    c, s = math.cos(a), math.sin(a)
    return v3((s, c, 0)) if axis == 2 else (v3((s, 0, c)) if axis == 1 else v3((0, c, s)))


def lathe(node, at, axis, profile, n, spec, isl=None, inward=False):
    """profile [(along, r)], smooth. One island: u around, v along."""
    at, d = v3(at), np.eye(3)[axis]
    top = max(r for _, r in profile)
    fresh = isl is None
    if fresh:
        isl = island(dict(spec, seam=True), (np.zeros(3), np.zeros(3)))
    run = [0.0]
    for (a, r), (b, q) in zip(profile, profile[1:]):
        run.append(run[-1] + math.hypot(b - a, q - r))
    slope = [norm((b - a, r - q)) for (a, r), (b, q) in zip(profile, profile[1:])]
    at_ring = [norm(slope[max(i - 1, 0)] + slope[min(i, len(slope) - 1)]) for i in range(len(profile))]
    for i in range(len(profile) - 1):
        for k in range(n):
            t = [-math.pi + 2 * math.pi * (k + e) / n for e in (0, 1)]
            pts, nrm, uv = [], [], []
            for j, e in ((i, 0), (i, 1), (i + 1, 1), (i + 1, 0)):
                o = ring(axis, t[e])
                pts.append(at + d * profile[j][0] + o * profile[j][1])
                nrm.append((o * at_ring[j][0] + d * at_ring[j][1]) * (-1 if inward else 1))
                uv.append((t[e] * top, run[j]))
            if profile[i + 1][1] < 1e-6:
                pts, nrm, uv = pts[:3], nrm[:3], uv[:3]
            if np.dot(K.newell(pts), nrm[0] + nrm[1]) < 0:
                pts, nrm, uv = pts[::-1], nrm[::-1], uv[::-1]
            emit(node, pts, uv, isl, nrm, bake=fresh)
    return isl


def annulus(node, at, axis, r0, r1, n, spec, sign=1, isl=None):
    at, d = v3(at), np.eye(3)[axis] * sign
    fresh = isl is None
    if fresh:
        isl = island(spec, basis(d))
    right, up = basis(d)
    for k in range(n):
        a, b = (ring(axis, 2 * math.pi * e / n) for e in (k, k + 1))
        rel = [a * r0, a * r1, b * r1, b * r0] if r0 > 0 else [a * 0, a * r1, b * r1]
        if np.dot(K.newell(rel), d) < 0:
            rel = rel[::-1]
        emit(node, [at + p for p in rel], [(np.dot(p, right), np.dot(p, up)) for p in rel], isl, bake=fresh)
    return isl


def circle(n, r, size, start=0.0):
    return bolts([(math.sin(start + 2 * math.pi * k / n) * r, math.cos(start + 2 * math.pi * k / n) * r) for k in range(n)], size)


def gun():
    c = (0, AXIS, 0)
    metal = lambda col, d=(), k=2.6: paint(col, "metal", list(d), density=k)
    K.asm("barrels")
    tube, tip, face_, bore, floor = None, None, None, None, None
    for k in range(6):
        o = ring(2, math.radians(60 * k)) * 0.070 + v3(c)
        tube = lathe(SPIN, o, 2, [(0.80, 0.028), (1.60, 0.028), (1.72, 0.026), (2.74, 0.025)], 12, metal(GUN, k=1.7), tube)
        tip = lathe(SPIN, o, 2, [(2.744, 0.0235), (2.788, 0.0235), (MUZZLE, 0.0215)], 12, metal(STEEL, k=4), tip)
        face_ = annulus(SPIN, o + (0, 0, MUZZLE), 2, 0.0115, 0.0215, 12, metal(STEEL, k=6), 1, face_)
        bore = lathe(SPIN, o, 2, [(MUZZLE - 0.07, 0.0115), (MUZZLE, 0.0115)], 12, metal(HOLE), bore, inward=True)
        floor = annulus(SPIN, o + (0, 0, MUZZLE - 0.07), 2, 0, 0.0115, 12, metal((8, 8, 8)), 1, floor)
    clamp(c)
    K.asm("hub")
    annulus(SPIN, (0, AXIS, 1.436), 2, 0, 0.112, 24, metal(GUN, [["ring", 0, 0, 0.040, 0.006, [34, 34, 35]], circle(6, 0.098, 0.007, math.pi / 6)]))
    lathe(SPIN, c, 2, [(0.79, 0.108), (0.93, 0.108)], 24, metal(STEEL, [["bands", 0.05]]))
    annulus(SPIN, (0, AXIS, 0.93), 2, 0, 0.108, 24, metal(STEEL))
    K.asm("bearing")
    lathe(HEAD, c, 2, [(1.402, 0.170), (1.430, 0.170), (1.436, 0.164)], 32, metal(STEEL))
    annulus(HEAD, (0, AXIS, 1.436), 2, 0.126, 0.164, 32, metal(STEEL, [circle(12, 0.146, 0.008)]))
    lathe(HEAD, c, 2, [(1.436, 0.126), (1.456, 0.126)], 32, metal(GUN))
    annulus(HEAD, (0, AXIS, 1.456), 2, 0.114, 0.126, 32, metal(GUN))
    lathe(HEAD, c, 2, [(1.402, 0.114), (1.456, 0.114)], 32, metal(HOLE), inward=True)
    K.asm("receiver")
    lathe(HEAD, c, 2, [(-0.20, 0.127), (0.80, 0.127)], 24, metal(GUN, [["bands", 0.16], ["scuff", 18]], 1.4))
    for z0, z1, r in ((-0.258, -0.20, 0.112), (0.80, 0.885, 0.140), (0.26, 0.32, 0.136)):
        lathe(HEAD, c, 2, [(z0, r), (z1, r)], 24, metal(STEEL, [circle(1, 0, 0.001)]))
        for z, s in ((z0, -1), (z1, 1)):
            annulus(HEAD, (0, AXIS, z), 2, 0.108 if z == 0.885 else 0, r, 24, metal(STEEL, [circle(12, r * 0.88, 0.006)]), s)
    for s in (1, -1):
        K.tube(HEAD, [(s * 0.155, AXIS - 0.03, 0.02), (s * 0.155, AXIS - 0.03, 0.84)], 0.020, metal(STEEL))
        K.box(HEAD, (s * 0.140, AXIS - 0.03, 0.84), (0.07, 0.06, 0.06), metal(GUN))


def clamp(c):
    """Perforated muzzle restraint: 6 rows of 3 + 3 holes between the barrels."""
    K.asm("clamp")
    spec = paint(SLEEVE, "metal", [["scuff", 14]], density=2.4, seam=True)
    ro, ri, n = 0.1115, 0.1000, 24
    z0, z1 = SPLIT
    skin = island(spec, (np.zeros(3), np.zeros(3)))
    wall = island(paint(HOLE, "flat"), (np.zeros(3), np.zeros(3)))
    step, h, half = 2 * math.pi / n, 0.0190, 0.030
    rows = [z0 + 0.075 + 0.060 * k for k in range(3)] + [z0 + 0.315 + 0.060 * k for k in range(3)]

    def at(a, z, r):
        return v3(c) + ring(2, a) * r + v3((0, 0, z))

    def patch(poly, r=ro, isl=skin, out=1):
        """[(angle, z)] on the sleeve; an angle never crosses a facet line."""
        # chord, not arc: hole corners stay on the facet
        def on(a, z):
            f = math.floor(a / step + 1e-6)
            k = a / step - f
            return at(f * step, z, r) * (1 - k) + at((f + 1) * step, z, r) * k if 1e-6 < k else at(f * step, z, r)
        pts, nrm = [on(a, z) for a, z in poly], [ring(2, a) * out for a, _ in poly]
        uv = [(a * ro, z) for a, z in poly]
        if np.dot(K.newell(pts), sum(nrm)) < 0:
            pts, nrm, uv = pts[::-1], nrm[::-1], uv[::-1]
        emit(SPIN, pts, uv, isl, nrm)

    for s in range(6):
        mid = math.radians(30 + 60 * s)
        for k in (-2, 1):
            patch([(mid + k * step, z0), (mid + (k + 1) * step, z0), (mid + (k + 1) * step, z1), (mid + k * step, z1)])
        for sg in (1, -1):
            w = sg * step
            for a, b in ((z0, rows[0] - half), (rows[2] + half, rows[3] - half), (rows[5] + half, z1)):
                patch([(mid, a), (mid + w, a), (mid + w, b), (mid, b)])
            for z in rows:
                hole = [(mid + sg * math.sin(t) * h / ro, z + math.cos(t) * h) for t in np.linspace(0, math.pi, 5)]
                edge = [(mid, z + half), (mid + w, z + half), (mid + w, z), (mid + w, z - half), (mid, z - half)]
                for i in range(4):
                    patch([hole[i], edge[i], edge[i + 1], hole[i + 1]])
                    pts = [at(a, y, r) for (a, y), r in ((hole[i], ro - 0.001), (hole[i + 1], ro - 0.001), (hole[i + 1], ri), (hole[i], ri))]
                    if np.dot(K.newell(pts), at(mid, z, 0.106) - sum(pts) / 4) < 0:
                        pts = pts[::-1]
                    emit(SPIN, pts, [(0, 0), (0.01, 0), (0.01, 0.01), (0, 0.01)], wall)
    metal = lambda col, d=(): paint(col, "metal", list(d), density=3)
    lathe(SPIN, c, 2, [(z1, ro), (z1 + 0.010, 0.103)], n, metal(STEEL))
    annulus(SPIN, (0, AXIS, z1 + 0.010), 2, 0, 0.103, n, metal(SLEEVE, [circle(6, 0.084, 0.006, math.pi / 6), ["ring", 0, 0, 0.026, 0.006, [20, 20, 20]]]))
    annulus(SPIN, (0, AXIS, z0), 2, 0, ro, n, metal(SLEEVE), -1)


def radome():
    K.asm("radome")
    c, r = (0, 0, 0.005), 0.668
    seam = [["rect", u, 0, 0.012, 2.6, [150, 151, 146], {}] for u in (-math.pi / 2 * r, math.pi / 2 * r)]
    rivets = [bolts([(s * math.pi / 2 * r + e, -1.45 + 0.13 * k) for s in (1, -1) for e in (-0.045, 0.045) for k in range(11)], 0.010)]
    dome = [(4.15 + 0.652 * math.sin(t), r * math.cos(t)) for t in np.linspace(0, math.pi / 2, 9)]
    dome[-1] = (dome[-1][0], 0.0)
    lathe(HEAD, c, 1, [(2.25, r), (3.62, r)] + dome, 28, paint(RADOME, "paint", seam + rivets + [["drip", 26, [150, 140, 122]]], density=0.7, noedge=True))
    for y0, y1, k in ((2.308, 2.365, 40), (3.60, 3.65, 40)):
        lathe(HEAD, c, 1, [(y0, 0.692), (y1, 0.692)], 28,
              paint((186, 188, 182), "paint", [bolts([(-math.pi * 0.692 + (i + 0.5) * 2 * math.pi * 0.692 / k, 0) for i in range(k)], 0.010)]))
        for y, s in ((y0, -1), (y1, 1)):
            annulus(HEAD, (0, y, 0.005), 1, 0.66, 0.692, 28, paint((186, 188, 182), "paint", density=0.2), s)


def drum():
    K.asm("drum")
    c = (0, 0.975, 0)
    lathe(HEAD, c, 2, [(-0.89, 0.440), (1.07, 0.440)], 24, paint(DRUM, "paint", [["bands", 0.49], ["drip", 14, [96, 84, 70]], ["scuff", 40]], density=0.9))
    lathe(HEAD, c, 2, [(1.07, 0.440), (1.176, 0.352)], 24, paint(DRUM, "paint", density=0.9))
    lathe(HEAD, c, 2, [(-1.0, 0.352), (-0.89, 0.440)], 24, paint(DRUM, "paint", density=0.9))
    for z, s in ((1.176, 1), (-1.0, -1)):
        annulus(HEAD, (0, 0.975, z), 2, 0, 0.352, 24, paint(DRUM, "paint", [
            ["radial", 0, 0, 0.31, 6], ["ring", 0, 0, 0.30, 0.012, [92, 99, 101]], ["ring", 0, 0, 0.085, 0.016, [70, 75, 77]],
            circle(12, 0.325, 0.009)], density=1.2), s)
    K.asm("trunnions")
    for s in (1, -1):
        lathe(HEAD, (0, 2.078, 0.148), 0, sorted([(s * 0.62, 0.168), (s * 0.91, 0.168)]), 18, paint(CRADLE, "metal", [["bands", 0.08]]))


def components(tris):
    parent = list(range(len(tris)))

    def find(a):
        while parent[a] != a:
            a = parent[a]
        return a
    seen = {}
    for k, t in enumerate(np.round(tris, 3)):
        for p in map(tuple, t):
            parent[find(k)] = find(seen.setdefault(p, k))
    out = {}
    for k in range(len(tris)):
        out.setdefault(find(k), []).append(k)
    return [tris[v] for v in out.values()]


def flats(tris):
    n = np.cross(tris[:, 1] - tris[:, 0], tris[:, 2] - tris[:, 0])
    size = np.linalg.norm(n, axis=1)
    tris, n = tris[size > 1e-9], n[size > 1e-9] / size[size > 1e-9][:, None]
    parent = list(range(len(tris)))

    def find(a):
        while parent[a] != a:
            a = parent[a]
        return a
    edges = {}
    for k, t in enumerate(np.round(tris, 3)):
        for i in range(3):
            edges.setdefault(tuple(sorted((tuple(t[i]), tuple(t[(i + 1) % 3])))), []).append(k)
    for v in edges.values():
        for a in v[1:]:
            if n[a] @ n[v[0]] > 0.99:
                parent[find(a)] = find(v[0])
    out = {}
    for k in range(len(tris)):
        out.setdefault(find(k), []).append(k)
    return [(tris[v], norm(n[v].sum(0))) for v in out.values()]


RUST = [104, 78, 58]


def spec_for(node, n, lo, hi):
    size = hi - lo
    if node.startswith("base_bolt"):
        return paint(STEEL, "metal")
    if node == "body_geometry":
        if n[1] < -0.5:
            return paint(DECK, "paint", density=0.12)
        if n[1] > 0.5:
            return paint(DECK, "floor", [edgebolts(0.10, 0.36, 0.018), ["scuff", 90]], density=0.55)
        d = [panel(0, 0, 2.86, 0.26), edgebolts(0.05, 0.38, 0.014), ["drip", 22, RUST]]
        return paint(DECK, "paint", d)
    if node == "part0_geometry":
        if hi[1] < 0.23:
            if n[1] > 0.5:
                return paint(HAZE, "floor", [circle(20, 1.30, 0.016), ["ring", 0, 0, 1.18, 0.014, [96, 104, 108]], ["scuff", 60]], density=0.6)
            return paint(HAZE, "paint", [edgebolts(0.035, 0.18, 0.011), ["drip", 6, RUST]])
        if min(abs(lo[0]), abs(hi[0])) > 1.39 and size[1] > 0.3:
            return paint(HAZE, "paint", [panel(0, 0, size[2] - 0.12, size[1] - 0.12), edgebolts(0.030, 0.10, 0.011),
                                         ["drip", 5, RUST]], density=1.2)
        if size[2] > 0.9 and abs(n[0]) > 0.9:
            d = [edgebolts(0.05, 0.22, 0.012), ["drip", 12, RUST], ["scuff", 16]]
            return paint(HAZE, "paint", d, density=0.9)
        d = [["drip", 6, RUST]]
        broad = size[0] > 0.3 and lo[1] > 1
        if n[2] > 0.9 and broad:
            d += [panel(0, 0, 0.36, 0.78)]
        if n[2] < -0.9 and broad:
            d += [panel(0, 0, 0.36, 0.78), ["vents", 0, -0.12, 0.26, 0.24, 5]]
        return paint(HAZE, "paint", d)
    if lo[2] > 1.39 and hi[2] < 1.45:
        return paint(CRADLE, "paint", [["corners", 0.035, 0.010]], density=1.2)
    if abs(n[0]) > 0.99 and size[2] > 1.4 and size[1] > 0.9:
        return paint(CRADLE, "paint", [edgebolts(0.05, 0.16, 0.011), panel(-0.32, 0.02, 0.5, 0.5), panel(0.34, 0.02, 0.5, 0.5), ["drip", 10, RUST]])
    if n[1] > 0.9 and lo[1] > 2.3:
        return paint(CRADLE, "paint", [edgebolts(0.05, 0.16, 0.011), ["scuff", 20]], density=0.7)
    if size[2] > 1.4 or lo[2] < 0.7:
        return paint([int(v * 0.72) for v in CRADLE], "paint", density=0.5)
    return paint(CRADLE, "paint", density=0.9)


def mount(work):
    data = np.load(os.path.join(work, "mount.npz"))
    for node in data.files:
        for part in components(data[node]):
            lo, hi = part.reshape(-1, 3).min(0), part.reshape(-1, 3).max(0)
            K.asm(node)
            if node == HEAD:
                hexed = hi[0] - lo[0] < 0.26 and hi[1] - lo[1] < 0.23 and hi[1] > 1.78
                if hi[1] > 4 or lo[1] < 0.6 or hexed or min(abs(lo[0]), abs(hi[0])) > 0.6 and hi[2] - lo[2] < 0.5:
                    continue
            for tris, n in flats(part):
                p = tris.reshape(-1, 3)
                isl = island(spec_for(node, n, p.min(0), p.max(0)), basis(n))
                right, up = K.ISLANDS[isl]["frame"]
                for t in tris:
                    emit(node, list(t), [(np.dot(q, right), np.dot(q, up)) for q in t], isl)


if __name__ == "__main__":
    out = os.path.abspath(sys.argv[sys.argv.index("--") + 1])

    def build():
        gun()
        radome()
        drum()
        mount(out)

    M.build = build
    M.source_files = lambda work: {}
    M.FRAMES = {}
    M.main(out)

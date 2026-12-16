#!/usr/bin/env python3
"""Cab glass + door window frames for a staged MTB truck glTF (after truck_doors.py).

    python3 tools/truck_glass.py <model.glb> [--debug DIR] [--dry]

Rerunnable: existing glass nodes / extra door primitives are stripped first.
Window frame pieces (`DOOR_EXTRA`, whole `_MTB_ELEMENT`s) move body -> `door_<s>` mesh; hinge, clip unchanged => closed pose identical.

Pane fit, per `PANES` entry:
  1. plane from 3 world vectors; frame elements = those whose w-range meets the slab (minus `exclude`); silhouette of their
     triangles along the plane normal, rasterised at RES; hole = free component holding the seed (touching the ROI wall => abort)
  2. plane refit (2 passes) to the mid-depth of the frame at the hole boundary (w = a + b u + c v) => rake / V-shape / tumblehome follow
  3. polygon = convex hull of the hole boundary, simplified, outset EDGE_IN into the frame; every vertex depth clamped into the
     frame element covering it (inside the rebate, never in front / behind)
  4. door panes: edges farther than 5 mm from the door's own geometry get a trim box (door skin UV) => pane stays socketed when open
  5. report: max distance of edge samples (4 mm pitch) to the nearest original frame triangle (mm)
Door panes = extra primitives of the door mesh (+ trim); `glass_windshield` / `glass_rear` = body-root nodes.
Materials `glass_armor:window` / `glass_armor:windshield`: BLEND, no texture, double sided; plates declared in the defs.
Kamaz cab rear wall is solid (no opening) => no rear pane.
"""
import argparse
import os
import sys
from collections import deque

import numpy as np
from PIL import Image, ImageDraw

import convert_pack as cp
import truck_doors as td

RES = 0.002
EDGE_IN = 0.003
TRIM_W = 0.02
TRIM_T = 0.015
TINT = [0.16, 0.30, 0.30, 0.35]
MATERIALS = {"window": "glass_armor:window", "windshield": "glass_armor:windshield"}

CAB_FROM = {"kamaz_tanker": "kamaz4310"}
DOOR_EXTRA = {"toyota_hilux": {"l": [125], "r": [82]}}

V = lambda *a: np.array(a, float)


def pane(name, kind, side=1, include=(), **k):
    return dict(name=name, kind=kind, side=side, include=include, **k)


def door(side, x, roi, seeds, slab=0.07, exclude=(), dxdz=0.0):
    """x = |x| of the frame mid-depth at z = 0; dxdz = plan lean of the door skin."""
    s = side
    return pane("door", "door", s, o=V(s * x, 0, 0), u=V(s * dxdz, 0, 1), v=V(0, 1, 0), roi=roi, seeds=seeds, slab=slab,
                exclude=exclude, out=V(s, 0, 0))


KAMAZ = [
    door(1, 1.19, (2.3, 3.6, 2.1, 2.95), [(2.8, 2.5), (3.15, 2.5)], exclude=range(817, 823)),
    door(-1, 1.19, (2.3, 3.6, 2.1, 2.95), [(2.8, 2.5), (3.15, 2.5)], exclude=range(817, 823)),
    pane("windshield", "wind", 1, o=V(0, 2.223, 3.58), u=V(1.1, 0, -0.06), v=V(0, 0.629, -0.195), roi=(-0.03, 1.15, -0.03, 0.66),
         seeds=[(0.5, 0.3)], slab=0.08, exclude=range(734, 744), out=V(0, 0.3, 1)),
    pane("windshield", "wind", -1, o=V(0, 2.223, 3.58), u=V(-1.1, 0, -0.06), v=V(0, 0.629, -0.195), roi=(-0.03, 1.15, -0.03, 0.66),
         seeds=[(0.5, 0.3)], slab=0.08, exclude=range(734, 744), out=V(0, 0.3, 1)),
]
PANES = {
    "kamaz4310": KAMAZ,
    "kamaz_tanker": KAMAZ,
    "toyota_hilux": [
        door(1, 1.17, (-0.3, 1.0, 1.40, 2.2), [(0.2, 1.8), (0.66, 1.6)], exclude=(263, 254)),
        door(-1, 1.17, (-0.3, 1.0, 1.40, 2.2), [(0.2, 1.8), (0.66, 1.6)], exclude=(259, 253)),
        pane("rear", "rear", 1, o=V(0, 0, -0.35), u=V(1, 0, 0), v=V(0, 1, 0), roi=(-1.1, 1.1, 1.4, 2.2), seeds=[(0.0, 1.85)],
             slab=0.08, exclude=(), out=V(0, 0, -1)),
        pane("windshield", "wind", 1, o=V(0, 1.48, 0.955), u=V(1, 0, 0), v=V(0, 0.81, -0.58), roi=(-1.2, 1.2, -0.1, 0.95),
             seeds=[(0.0, 0.4)], slab=0.15, exclude=(345, 346), out=V(0, 0.58, 0.81)),
    ],
    "ural_4320": [
        door(1, 1.03, (0.9, 1.9, 1.95, 2.62), [(1.3, 2.3)], slab=0.1, dxdz=-0.094),
        door(-1, 1.03, (0.9, 1.9, 1.95, 2.62), [(1.3, 2.3)], slab=0.1, dxdz=-0.094),
        pane("rear", "rear", 1, o=V(0, 0, 0.895), u=V(1, 0, 0), v=V(0, 1, 0), roi=(-1.0, 1.0, 1.95, 2.66),
             seeds=[(-0.2, 2.2), (0.2, 2.2)], slab=0.08, exclude=(), out=V(0, 0, -1)),
        pane("windshield", "wind", 1, include=(0, 2, 4), o=V(0, 2.036, 1.981), u=V(0.85, 0, -0.206), v=V(0, 0.523, -0.138), roi=(-0.03, 0.95, -0.03, 0.57),
             seeds=[(0.4, 0.3)], slab=0.08, exclude=(), out=V(0, 0.3, 1)),
        pane("windshield", "wind", -1, include=(1, 3, 5), o=V(0, 2.036, 1.981), u=V(-0.85, 0, -0.206), v=V(0, 0.523, -0.138), roi=(-0.03, 0.95, -0.03, 0.57),
             seeds=[(0.4, 0.3)], slab=0.08, exclude=(), out=V(0, 0.3, 1)),
    ],
}


def frame(p):
    u = p["u"] / np.linalg.norm(p["u"])
    v = p["v"] - (p["v"] @ u) * u
    v /= np.linalg.norm(v)
    return p["o"], u, v, np.cross(u, v)


def solid_tris(g):
    tris, els, own = [], [], []
    for k, name in enumerate(("bodyModel", "door_l", "door_r")):
        i = g.by_name(name)
        node = g.nodes[i]
        prim = g.doc["meshes"][node["mesh"]]["primitives"][0]
        data, t = td.vertex_data(g, prim)
        pos, _ = td.world_data(g, i, data)
        tris.append(pos[t])
        els.append(data["_MTB_ELEMENT"][t[:, 0]].astype(int))
        own.append(np.full(len(t), k))
    return np.concatenate(tris), np.concatenate(els), np.concatenate(own)


def door_world(g, side):
    i = g.by_name(f"door_{side}")
    prim = g.doc["meshes"][g.nodes[i]["mesh"]]["primitives"][0]
    data, _ = td.vertex_data(g, prim)
    return np.sort(td.world_data(g, i, data)[0], axis=0)


def components(mask):
    H, W = mask.shape
    label = np.zeros((H, W), int)
    free = ~mask
    n = 0
    for y in range(H):
        for x in range(W):
            if free[y, x] and not label[y, x]:
                n += 1
                label[y, x] = n
                q = deque([(y, x)])
                while q:
                    cy, cx = q.popleft()
                    for ny, nx in ((cy + 1, cx), (cy - 1, cx), (cy, cx + 1), (cy, cx - 1)):
                        if 0 <= ny < H and 0 <= nx < W and free[ny, nx] and not label[ny, nx]:
                            label[ny, nx] = n
                            q.append((ny, nx))
    return label


def hull(pts):
    pts = sorted(set(map(tuple, pts)))

    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])

    lo, up = [], []
    for p in pts:
        while len(lo) >= 2 and cross(lo[-2], lo[-1], p) <= 0:
            lo.pop()
        lo.append(p)
    for p in reversed(pts):
        while len(up) >= 2 and cross(up[-2], up[-1], p) <= 0:
            up.pop()
        up.append(p)
    return np.array(lo[:-1] + up[:-1])


def simplify(poly, eps):
    poly = list(map(np.array, poly))
    while len(poly) > 3:
        best, at = None, None
        for i in range(len(poly)):
            a, b, c = poly[i - 1], poly[i], poly[(i + 1) % len(poly)]
            ac = c - a
            d = abs(ac[0] * (b[1] - a[1]) - ac[1] * (b[0] - a[0])) / max(np.linalg.norm(ac), 1e-9)
            if best is None or d < best:
                best, at = d, i
        if best > eps:
            break
        poly.pop(at)
    return np.array(poly)


def outset(poly, d):
    out = []
    n = len(poly)
    for i in range(n):
        a, b, c = poly[i - 1], poly[i], poly[(i + 1) % n]
        e0, e1 = (b - a) / np.linalg.norm(b - a), (c - b) / np.linalg.norm(c - b)
        n0, n1 = np.array([e0[1], -e0[0]]), np.array([e1[1], -e1[0]])
        out.append(b + (n0 + n1) * d / (1 + n0 @ n1))
    return np.array(out)


def inside_any(q, SOL):
    for nrm, off, lo, hi in SOL.values():
        if np.all(q >= lo - 1e-4) and np.all(q <= hi + 1e-4) and np.all(nrm @ q - off <= 1e-4):
            return True
    return False


def socket_one(base3, d, n_dir, SOL, reach=0.06, step=0.001):
    for dw in [0.0] + [k * s_ for k in range(1, 9) for s_ in (0.005, -0.005)]:
        b = base3 + n_dir * dw
        t = 0.0
        while t <= reach and not inside_any(b + d * t, SOL):
            t += step
        if t <= reach:
            return b + d * (t + 0.002)
    return base3


def outward(poly, i):
    n = len(poly)
    e0, e1 = poly[i] - poly[i - 1], poly[(i + 1) % n] - poly[i]
    d2 = np.array([e0[1], -e0[0]]) / max(np.linalg.norm(e0), 1e-12) + np.array([e1[1], -e1[0]]) / max(np.linalg.norm(e1), 1e-12)
    return d2 / max(np.linalg.norm(d2), 1e-12)


def socket(verts, poly, u, v, n_dir, SOL):
    """Each vertex moves outward in the pane plane until it is inside a frame solid (the glass meets the frame at its own depth);
    edges whose midpoint is not inside get midpoints inserted (3 passes)."""
    base, p2 = list(verts), list(poly)
    out = [socket_one(base[i], u * outward(poly, i)[0] + v * outward(poly, i)[1], n_dir, SOL) for i in range(len(base))]
    for _ in range(5):
        nb, n2, no = [], [], []
        P2 = np.array(p2)
        for i in range(len(base)):
            nb.append(base[i]); n2.append(p2[i]); no.append(out[i])
            j = (i + 1) % len(base)
            mid = (out[i] + out[j]) / 2
            if np.linalg.norm(out[i] - out[j]) > 0.004 and not inside_any(mid, SOL):
                b3, m2 = (base[i] + base[j]) / 2, (p2[i] + p2[j]) / 2
                d2 = (outward(P2, i) + outward(P2, j))
                d2 /= max(np.linalg.norm(d2), 1e-12)
                nb.append(b3); n2.append(m2); no.append(socket_one(b3, u * d2[0] + v * d2[1], n_dir, SOL))
        if len(nb) == len(base):
            break
        base, p2, out = nb, n2, no
    return np.array(out), np.array(p2)


def densify(poly, pitch):
    out = []
    for i in range(len(poly)):
        a, b = poly[i], poly[(i + 1) % len(poly)]
        k = max(1, int(np.ceil(np.linalg.norm(b - a) / pitch)))
        out += [a + (b - a) * t / k for t in range(k)]
    return np.array(out)


def fill_islands(region):
    """Region plus every pixel it encloses (posts / dividers inside the hole)."""
    H, W = region.shape
    outside = np.zeros_like(region)
    q = deque()
    for y in (0, H - 1):
        for x in range(W):
            if not region[y, x] and not outside[y, x]:
                outside[y, x] = True
                q.append((y, x))
    for x in (0, W - 1):
        for y in range(H):
            if not region[y, x] and not outside[y, x]:
                outside[y, x] = True
                q.append((y, x))
    while q:
        cy, cx = q.popleft()
        for ny, nx in ((cy + 1, cx), (cy - 1, cx), (cy, cx + 1), (cy, cx - 1)):
            if 0 <= ny < H and 0 <= nx < W and not region[ny, nx] and not outside[ny, nx]:
                outside[ny, nx] = True
                q.append((ny, nx))
    return ~outside


def contour(mask):
    """Longest outer boundary loop of `mask` as pixel-corner points (x, y)."""
    f = np.pad(mask, 1)
    nxt = {}
    for y, x in zip(*np.nonzero(mask)):
        if not f[y, x + 1]:
            nxt[(x, y)] = (x + 1, y)
        if not f[y + 2, x + 1]:
            nxt[(x + 1, y + 1)] = (x, y + 1)
        if not f[y + 1, x]:
            nxt[(x, y + 1)] = (x, y)
        if not f[y + 1, x + 2]:
            nxt[(x + 1, y)] = (x + 1, y + 1)
    best = []
    seen = set()
    for start in nxt:
        if start in seen:
            continue
        loop, c = [], start
        while c not in seen and c in nxt:
            seen.add(c)
            loop.append(c)
            c = nxt[c]
        if len(loop) > len(best):
            best = loop
    return np.array(best, float)


def rdp(pts, eps):
    if len(pts) < 3:
        return pts
    a, b = pts[0], pts[-1]
    ab = b - a
    L = np.linalg.norm(ab)
    d = np.abs(ab[0] * (pts[:, 1] - a[1]) - ab[1] * (pts[:, 0] - a[0])) / L if L > 0 else np.linalg.norm(pts - a, axis=1)
    i = int(d.argmax())
    if d[i] > eps:
        return np.vstack([rdp(pts[:i + 1], eps)[:-1], rdp(pts[i:], eps)])
    return np.vstack([a, b])


def simplify_loop(pts, eps):
    k = int(np.linalg.norm(pts - pts[0], axis=1).argmax())
    a = rdp(np.vstack([pts[:k + 1]]), eps)
    b = rdp(np.vstack([pts[k:], pts[:1]]), eps)
    return np.vstack([a[:-1], b[:-1]])


def triangulate(poly):
    """Ear clipping, CCW simple polygon -> index triples."""
    idx = list(range(len(poly)))
    out = []

    def cross(a, b, c):
        return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])

    guard = 0
    while len(idx) > 3 and guard < 10000:
        guard += 1
        for k in range(len(idx)):
            i0, i1, i2 = idx[k - 1], idx[k], idx[(k + 1) % len(idx)]
            a, b, c = poly[i0], poly[i1], poly[i2]
            if cross(a, b, c) <= 1e-12:
                continue
            if any(j not in (i0, i1, i2) and cross(a, b, poly[j]) >= 0 and cross(b, c, poly[j]) >= 0 and cross(c, a, poly[j]) >= 0
                   for j in idx):
                continue
            out.append((i0, i1, i2))
            idx.pop(k)
            break
        else:
            break
    out.append(tuple(idx[:3]))
    return np.array(out, np.uint32)


def to_plane(T, o, u, v, n):
    return (T - o) @ np.stack([u, v, n]).T


def pick_frames(P, E, roi, slab, exclude):
    u0, u1, v0, v1 = roi
    ids = []
    for e in np.unique(E):
        if e in exclude:
            continue
        q = P[E == e].reshape(-1, 3)
        if abs(q[:, 2].max() + q[:, 2].min()) / 2 > slab:
            continue
        if q[:, 0].max() < u0 or q[:, 0].min() > u1 or q[:, 1].max() < v0 or q[:, 1].min() > v1:
            continue
        ids.append(e)
    return ids


def silhouette(P, E, ids, roi):
    u0, u1, v0, v1 = roi
    W, H = int((u1 - u0) / RES), int((v1 - v0) / RES)
    img = Image.new("L", (W, H), 0)
    dr = ImageDraw.Draw(img)
    for tri in P[np.isin(E, ids)]:
        dr.polygon([((p[0] - u0) / RES, (v1 - p[1]) / RES) for p in tri], fill=255)
    m = np.array(img) > 0
    m[0, :] = m[-1, :] = True
    m[:, 0] = m[:, -1] = True
    return m


def cover(P, E, ids, pu, pv):
    """element id -> (wmin, wmax) of the triangles covering (pu, pv)."""
    sel = np.isin(E, ids)
    A, B, C = P[sel, 0], P[sel, 1], P[sel, 2]
    d = (B[:, 1] - C[:, 1]) * (A[:, 0] - C[:, 0]) + (C[:, 0] - B[:, 0]) * (A[:, 1] - C[:, 1])
    ok = np.abs(d) > 1e-12
    d = np.where(ok, d, 1.0)
    l1 = ((B[:, 1] - C[:, 1]) * (pu - C[:, 0]) + (C[:, 0] - B[:, 0]) * (pv - C[:, 1])) / d
    l2 = ((C[:, 1] - A[:, 1]) * (pu - C[:, 0]) + (A[:, 0] - C[:, 0]) * (pv - C[:, 1])) / d
    l3 = 1 - l1 - l2
    hit = ok & (l1 >= -1e-9) & (l2 >= -1e-9) & (l3 >= -1e-9)
    w = l1 * A[:, 2] + l2 * B[:, 2] + l3 * C[:, 2]
    out = {}
    for e, wv in zip(E[sel][hit], w[hit]):
        lo, hi = out.get(e, (wv, wv))
        out[e] = (min(lo, wv), max(hi, wv))
    return out


def nearest_interval(cov):
    best = None
    for lo, hi in cov.values():
        gap = 0.0 if lo <= 0 <= hi else min(abs(lo), abs(hi))
        if best is None or gap < best[0]:
            best = (gap, lo, hi)
    return best


def fit_pane(T, E, p, SOL, debug=None, tag=""):
    o, u, v, n = frame(p)
    roi = p["roi"]
    hole = None
    for it in range(5):
        P = to_plane(T, o, u, v, n)
        if it == 0:
            ids = sorted(set(pick_frames(P, E, roi, p["slab"], set(p["exclude"]))) | set(p["include"]))
        m = silhouette(P, E, ids, roi)
        label = components(m)
        u0, u1, v0, v1 = roi
        keep = set()
        for su, sv in p["seeds"]:
            k = label[int((v1 - sv) / RES), int((su - u0) / RES)]
            if not k:
                sys.exit(f"{p['name']} {p['side']}: seed {(su, sv)} is solid")
            keep.add(k)
        region = np.isin(label, list(keep))
        ys, xs = np.nonzero(region)
        if ys.min() <= 1 or xs.min() <= 1 or ys.max() >= region.shape[0] - 2 or xs.max() >= region.shape[1] - 2:
            if debug:
                dump(m, region, roi, None, debug, tag + "_leak")
            sys.exit(f"{p['name']} {p['side']}: hole leaks through the ROI wall")
        solid = np.zeros_like(region)
        solid[1:] |= m[:-1]
        solid[:-1] |= m[1:]
        solid[:, 1:] |= m[:, :-1]
        solid[:, :-1] |= m[:, 1:]
        edge = region & solid
        if it == 4:
            break
        ey, ex = np.nonzero(edge)
        pick = np.arange(0, len(ey), max(1, len(ey) // 400))
        samples = []
        for k in pick:
            qu, qv = u0 + (ex[k] + 0.5) * RES, v1 - (ey[k] + 0.5) * RES
            nb = [(dy, dx) for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)) if m[ey[k] + dy, ex[k] + dx]]
            dy, dx = nb[0]
            cov = cover(P, E, ids, qu + dx * 2 * RES, qv - dy * 2 * RES)
            if cov:
                lo, hi = nearest_interval(cov)[1:]
                samples.append((qu, qv, (lo + hi) / 2))
        S = np.array(samples)
        A = np.column_stack([np.ones(len(S)), S[:, 0], S[:, 1]])
        a, b, c = np.linalg.lstsq(A, S[:, 2], rcond=None)[0]
        for _ in range(2):
            r = np.abs(A @ [a, b, c] - S[:, 2])
            good = r <= max(2 * np.median(r), 0.002)
            a, b, c = np.linalg.lstsq(A[good], S[good, 2], rcond=None)[0]
        a, b, c = a * 0.7, b * 0.7, c * 0.7
        if debug:
            print(f'  {tag} it{it}: a {a:.4f} b {b:.4f} c {c:.4f} resid max {np.abs(A @ [a, b, c] - S[:, 2]).max():.4f} ids {len(ids)} samples {len(S)}')
        o = o + n * a
        nn = n - b * u - c * v
        nn /= np.linalg.norm(nn)
        u = u + b * n
        u /= np.linalg.norm(u)
        v = np.cross(nn, u)
        n = nn
    out = []
    polys = []
    for k in sorted(keep):
        filled = fill_islands(label == k)
        loop = simplify_loop(contour(filled), 0.002 / RES)
        poly = np.stack([u0 + loop[:, 0] * RES, v1 - loop[:, 1] * RES], 1)
        if (poly[:, 0] * np.roll(poly[:, 1], -1) - np.roll(poly[:, 0], -1) * poly[:, 1]).sum() < 0:
            poly = poly[::-1]
        poly = densify(outset(poly, EDGE_IN), 0.015)
        verts = []
        for qu, qv in poly:
            cov = cover(P, E, ids, qu, qv)
            w = 0.0
            if cov:
                lo, hi = nearest_interval(cov)[1:]
                lo, hi = (lo + 0.002, hi - 0.002) if hi - lo > 0.004 else ((lo + hi) / 2,) * 2
                w = min(max(0.0, lo), hi)
                w = min(max(w, -0.04), 0.04)
            verts.append(o + u * qu + v * qv + n * w)
        verts, poly = socket(np.array(verts), poly, u, v, n, SOL)
        out.append((verts, poly))
        polys.append(poly)
    if debug:
        dump(m, region, roi, polys, debug, tag)
    return out, n


def dump(m, region, roi, poly, path, tag):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    u0, u1, v0, v1 = roi
    fig, ax = plt.subplots(figsize=(10, 6))
    img = np.zeros(m.shape + (3,))
    img[m] = (0.2, 0.2, 0.2)
    img[~m] = (1, 1, 0.8)
    img[region] = (0.5, 0.8, 1)
    ax.imshow(img, extent=(u0, u1, v0, v1))
    for poly in poly or []:
        c = np.vstack([poly, poly[:1]])
        ax.plot(c[:, 0], c[:, 1], "r-")
    fig.savefig(os.path.join(path, tag + ".png"), dpi=70)
    plt.close(fig)


def point_tri_dist(pt, tris):
    """Distance from point to each triangle (N,3,3) (Ericson, closest point)."""
    a, b, c = tris[:, 0], tris[:, 1], tris[:, 2]
    ab, ac, ap = b - a, c - a, pt - a
    d1, d2 = (ab * ap).sum(1), (ac * ap).sum(1)
    bp = pt - b
    d3, d4 = (ab * bp).sum(1), (ac * bp).sum(1)
    cp_ = pt - c
    d5, d6 = (ab * cp_).sum(1), (ac * cp_).sum(1)
    vc, vb, va = d1 * d4 - d3 * d2, d5 * d2 - d1 * d6, d3 * d6 - d5 * d4
    out = np.empty(len(tris))
    for i in range(len(tris)):
        if d1[i] <= 0 and d2[i] <= 0:
            q = a[i]
        elif d3[i] >= 0 and d4[i] <= d3[i]:
            q = b[i]
        elif vc[i] <= 0 and d1[i] >= 0 and d3[i] <= 0:
            q = a[i] + ab[i] * d1[i] / (d1[i] - d3[i])
        elif d6[i] >= 0 and d5[i] <= d6[i]:
            q = c[i]
        elif vb[i] <= 0 and d2[i] >= 0 and d6[i] <= 0:
            q = a[i] + ac[i] * d2[i] / (d2[i] - d6[i])
        elif va[i] <= 0 and (d4[i] - d3[i]) >= 0 and (d5[i] - d6[i]) >= 0:
            q = b[i] + (c[i] - b[i]) * (d4[i] - d3[i]) / ((d4[i] - d3[i]) + (d5[i] - d6[i]))
        else:
            den = 1.0 / (va[i] + vb[i] + vc[i])
            q = a[i] + ab[i] * vb[i] * den + ac[i] * vc[i] * den
        out[i] = np.linalg.norm(pt - q)
    return out


def edge_samples(verts, pitch=0.004):
    pts = []
    for i in range(len(verts)):
        a, b = verts[i], verts[(i + 1) % len(verts)]
        k = max(1, int(np.linalg.norm(b - a) / pitch))
        pts += [a + (b - a) * t / k for t in range(k)]
    return np.array(pts)


def solids_of(T, E):
    """element -> (plane normals, offsets, bbox lo, hi); normals face outward (centroid inside, elements are convex)."""
    out = {}
    for e in np.unique(E):
        tr = T[E == e]
        nrm = np.cross(tr[:, 1] - tr[:, 0], tr[:, 2] - tr[:, 0])
        ln = np.linalg.norm(nrm, axis=1)
        ok = ln > 1e-12
        nrm, tr = nrm[ok] / ln[ok, None], tr[ok]
        off = (nrm * tr[:, 0]).sum(1)
        cen = tr.reshape(-1, 3).mean(0)
        flip = nrm @ cen - off > 0
        nrm[flip], off[flip] = -nrm[flip], -off[flip]
        flat = tr.reshape(-1, 3)
        out[e] = (nrm, off, flat.min(0), flat.max(0))
    return out


def gap_dist(verts, T, E, solids, pitch=0.004):
    """Per edge: max over samples of the distance to the nearest frame solid (0 inside), mm."""
    tmin, tmax = T.min(1), T.max(1)
    per = []
    for i in range(len(verts)):
        a, b = verts[i], verts[(i + 1) % len(verts)]
        k = max(1, int(np.linalg.norm(b - a) / pitch))
        worst = 0.0
        for t in range(k):
            q = a + (b - a) * t / k
            if any(np.all(q >= lo - 1e-4) and np.all(q <= hi + 1e-4) and np.all(nrm @ q - off <= 1e-4)
                   for nrm, off, lo, hi in solids.values()):
                continue
            near = np.all(tmax >= q - 0.05, 1) & np.all(tmin <= q + 0.05, 1)
            d = point_tri_dist(q, T[near]).min() if near.any() else 1.0
            worst = max(worst, d)
        per.append(worst * 1000)
    return per


def rdp_nd(pts, eps):
    if len(pts) < 3:
        return pts
    a, b = pts[0], pts[-1]
    ab = b - a
    L = np.linalg.norm(ab)
    d = np.linalg.norm(np.cross(pts - a, ab / L), axis=1) if L > 0 else np.linalg.norm(pts - a, axis=1)
    i = int(d.argmax())
    if d[i] > eps:
        return np.vstack([rdp_nd(pts[:i + 1], eps)[:-1], rdp_nd(pts[i:], eps)])
    return np.vstack([a, b])


def box(c, a, b, n, ha, hb, hn):
    """12 triangles, outward normals; c centre, unit axes a b n."""
    verts, norms = [], []
    for ax, bx, cx, ha_, hb_, hn_ in ((a, b, n, ha, hb, hn), (b, n, a, hb, hn, ha), (n, a, b, hn, ha, hb)):
        for sgn in (1, -1):
            nrm = ax * sgn
            f = c + nrm * ha_
            p = [f - bx * hb_ - cx * hn_, f + bx * hb_ - cx * hn_, f + bx * hb_ + cx * hn_, f - bx * hb_ + cx * hn_]
            if np.cross(bx, cx) @ nrm * 1 < 0:
                p = p[::-1]
            verts += p
            norms += [nrm] * 4
    idx = []
    for f in range(6):
        k = 4 * f
        idx += [[k, k + 1, k + 2], [k, k + 2, k + 3]]
    return np.array(verts), np.array(norms), np.array(idx)


def glass_prim(g, world, poly, out, offset, material):
    pos = (world - offset).astype(np.float32)
    tris = triangulate(poly)
    t0 = world[tris[0]]
    if np.cross(t0[1] - t0[0], t0[2] - t0[1]) @ out < 0:
        tris = tris[:, ::-1]
    n = len(pos)
    attrs = {"POSITION": td.append(g, pos, "VEC3", 34962, bounds=True),
             "NORMAL": td.append(g, np.tile(out.astype(np.float32), (n, 1)), "VEC3", 34962),
             "TEXCOORD_0": td.append(g, np.zeros((n, 2), np.float32), "VEC2", 34962)}
    return {"attributes": attrs, "indices": td.append(g, np.ascontiguousarray(tris).reshape(-1).astype(np.uint32), "SCALAR", 34963),
            "mode": 4, "material": material}


def trim_prim(g, boxes, uv, material):
    pos = np.concatenate([b[0] for b in boxes]).astype(np.float32)
    nrm = np.concatenate([b[1] for b in boxes]).astype(np.float32)
    idx = np.concatenate([b[2] + 24 * i for i, b in enumerate(boxes)]).astype(np.uint32)
    attrs = {"POSITION": td.append(g, pos, "VEC3", 34962, bounds=True), "NORMAL": td.append(g, nrm, "VEC3", 34962),
             "TEXCOORD_0": td.append(g, np.tile(np.asarray(uv, np.float32), (len(pos), 1)), "VEC2", 34962)}
    return {"attributes": attrs, "indices": td.append(g, idx.reshape(-1), "SCALAR", 34963), "mode": 4, "material": material}


def material_index(g, name):
    mats = g.doc["materials"]
    for i, m in enumerate(mats):
        if m["name"] == name:
            return i
    mats.append({"name": name, "pbrMetallicRoughness": {"baseColorFactor": TINT, "metallicFactor": 0.0, "roughnessFactor": 0.1},
                 "alphaMode": "BLEND", "doubleSided": True})
    return len(mats) - 1


def strip_glass(g):
    drop = {i for i, n in enumerate(g.nodes) if n["name"].startswith("glass_")}
    if drop:
        g.remove_nodes(drop)
    for side in "lr":
        d = g.by_name(f"door_{side}")
        del g.doc["meshes"][g.nodes[d]["mesh"]]["primitives"][1:]


def move_elements(g, side, ids):
    """Body triangles of elements `ids` -> door_<side> mesh (vertices relative to the frame)."""
    door = g.by_name(f"door_{side}")
    pivot = np.array(g.nodes[door]["translation"])
    dprim = g.doc["meshes"][g.nodes[door]["mesh"]]["primitives"][0]
    ddata, dtris = td.vertex_data(g, dprim)
    bi, bprim = td.body_mesh(g)
    bdata, btris = td.vertex_data(g, bprim)
    bpos, bnrm = td.world_data(g, bi, bdata)
    el = bdata["_MTB_ELEMENT"]
    move = np.isin(el[btris[:, 0]], ids) & (el[btris[:, 0]] == el[btris[:, 1]]) & (el[btris[:, 0]] == el[btris[:, 2]])
    if not move.any():
        return
    verts = np.unique(btris[move])
    remap = np.full(len(bpos), -1)
    remap[verts] = np.arange(len(verts)) + len(ddata["POSITION"])
    pos = np.vstack([ddata["POSITION"], bpos[verts] - pivot])
    nrm = np.vstack([ddata["NORMAL"], bnrm[verts]])
    uv = np.vstack([ddata["TEXCOORD_0"], bdata["TEXCOORD_0"][verts]])
    mel = np.concatenate([ddata["_MTB_ELEMENT"], el[verts]])
    idx = np.vstack([dtris, remap[btris[move]]])
    dprim["attributes"] = {"POSITION": td.append(g, pos.astype(np.float32), "VEC3", 34962, bounds=True),
                           "NORMAL": td.append(g, nrm.astype(np.float32), "VEC3", 34962),
                           "TEXCOORD_0": td.append(g, uv.astype(np.float32), "VEC2", 34962),
                           "_MTB_ELEMENT": td.append(g, mel.astype(np.float32), "SCALAR", 34962)}
    dprim["indices"] = td.append(g, idx.reshape(-1).astype(np.uint32), "SCALAR", 34963)

    keep = ~move
    kv = np.unique(btris[keep])
    kmap = np.full(len(bpos), -1)
    kmap[kv] = np.arange(len(kv))
    attr = {}
    for k, a in bprim["attributes"].items():
        kind = g.doc["accessors"][a]["type"]
        attr[k] = td.append(g, bdata[k][kv].astype(np.float32), kind, 34962, bounds=(k == "POSITION"))
    bprim["attributes"] = attr
    bprim["indices"] = td.append(g, kmap[btris[keep]].reshape(-1).astype(np.uint16 if len(kv) < 65536 else np.uint32), "SCALAR", 34963)
    print(f"door_{side}: +{len(ids)} elements, {int(move.sum())} triangles from the body")


def skin_uv(g, side):
    """Mean UV of the door's largest element (its skin)."""
    d = g.by_name(f"door_{side}")
    prim = g.doc["meshes"][g.nodes[d]["mesh"]]["primitives"][0]
    data, t = td.vertex_data(g, prim)
    el = data["_MTB_ELEMENT"]
    big = max(np.unique(el), key=lambda e: (el == e).sum())
    return data["TEXCOORD_0"][el == big].mean(0)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("glb")
    ap.add_argument("--debug")
    ap.add_argument("--dry", action="store_true")
    args = ap.parse_args()
    stem = os.path.splitext(os.path.basename(args.glb))[0]
    load = lambda path: cp.Gltf(path, lambda rl: sys.exit("external buffer"))
    cab = load(args.glb)
    if stem in CAB_FROM:
        cab = load(os.path.join(os.path.dirname(os.path.dirname(args.glb)), CAB_FROM[stem], CAB_FROM[stem] + ".glb"))
        for side in "lr":
            if not np.allclose(door_world(load(args.glb), side), door_world(cab, side), atol=1e-4):
                sys.exit(f"door_{side} differs from {CAB_FROM[stem]}")
    T, E, own = solid_tris(cab)
    SOL = solids_of(T, E)
    fits = []
    for k, p in enumerate(PANES[stem]):
        tag = f"{p['name']}_{p['side']}_{k}"
        parts, n = fit_pane(T, E, p, SOL, args.debug, tag)
        for j, (verts, poly) in enumerate(parts):
            report = gap_dist(verts, T, E, SOL)
            print(f"{stem} {tag}.{j}: {len(verts)} vertices, edge gap to frame max {max(report):.1f} mm, >5 mm on {sum(r > 5 for r in report)} of {len(report)} edges")
            if args.debug and max(report) > 5:
                for i, r in sorted(enumerate(report), key=lambda t: -t[1])[:3]:
                    if r > 5:
                        print(f"    edge {i} {np.round(verts[i], 3).tolist()} -> {np.round(verts[(i + 1) % len(verts)], 3).tolist()}: {r:.1f} mm")
            fits.append((p, verts, poly, report))
    if args.dry:
        return

    g = load(args.glb)
    strip_glass(g)
    root = next(i for i, n in enumerate(g.nodes) if n.get("extras", {}).get(cp.ROLE) == "body")
    for side, ids in DOOR_EXTRA.get(stem, {}).items():
        move_elements(g, side, ids)
    nodes = {}
    for p, verts, poly, report in fits:
        name = p["name"]
        material = material_index(g, MATERIALS["windshield" if name == "windshield" else "window"])
        if p["kind"] == "door":
            side = "l" if p["side"] > 0 else "r"
            d = g.by_name(f"door_{side}")
            pivot = np.array(g.nodes[d]["translation"])
            prims = g.doc["meshes"][g.nodes[d]["mesh"]]["primitives"]
            prims.append(glass_prim(g, verts, poly, p["out"], pivot, material))
            own_tris, own_el = own_door_tris(cab, cab.by_name(f"door_{side}"))
            own_report = gap_dist(verts, own_tris, own_el, solids_of(own_tris, own_el))
            boxes = []
            centre = verts.mean(0)
            bad = [r > 5.0 for r in own_report]
            n_bad = sum(bad)
            start = next((i for i in range(len(bad)) if not bad[i]), None)
            runs, cur = [], []
            if start is not None:
                for k in range(len(bad)):
                    i = (start + k) % len(bad)
                    if bad[i]:
                        cur.append(i)
                    elif cur:
                        runs.append(cur)
                        cur = []
                if cur:
                    runs.append(cur)
            elif n_bad:
                runs = [list(range(len(bad)))]
            for run in runs:
                chain = np.array([verts[i] for i in run] + [verts[(run[-1] + 1) % len(verts)]])
                for tol in (0.008, 0.015, 0.03):
                    simp = rdp_nd(chain, tol)
                    if len(simp) <= 9:
                        break
                chain = simp
                for a0, b0 in zip(chain[:-1], chain[1:]):
                    if np.linalg.norm(b0 - a0) < 1e-4:
                        continue
                    ea = (b0 - a0) / np.linalg.norm(b0 - a0)
                    nn = p["out"] / np.linalg.norm(p["out"])
                    nn = nn - (nn @ ea) * ea
                    nn /= np.linalg.norm(nn)
                    pb = np.cross(nn, ea)
                    if pb @ ((a0 + b0) / 2 - centre) < 0:
                        pb = -pb
                    boxes.append(box((a0 + b0) / 2 - pivot, ea, pb, nn, np.linalg.norm(b0 - a0) / 2 + TRIM_W, TRIM_W, TRIM_T))
            if boxes:
                uv = skin_uv(g, side)
                prims.append(trim_prim(g, boxes, uv, prims[0]["material"]))
                print(f"door_{side}: {len(boxes)} trim boxes over {n_bad} of {len(bad)} pane edges farther than 5 mm from the door's own geometry (max {max(own_report):.1f} mm before trim)")
        else:
            nodes.setdefault(name, []).append(glass_prim(g, verts, poly, p["out"], np.zeros(3), material))
    for name, prims in nodes.items():
        g.doc["meshes"].append({"name": f"glass_{name}", "primitives": prims})
        g.add_node({"name": f"glass_{name}", "mesh": len(g.doc["meshes"]) - 1}, root)
    g.compact()
    tmp = args.glb + ".tmp.glb"
    g.save(tmp, None)
    os.replace(tmp, args.glb)
    print(f"{args.glb}: {len(g.nodes)} nodes")


def own_door_tris(g, d):
    prim = g.doc["meshes"][g.nodes[d]["mesh"]]["primitives"][0]
    data, t = td.vertex_data(g, prim)
    pos, _ = td.world_data(g, d, data)
    return pos[t], data["_MTB_ELEMENT"][t[:, 0]].astype(int)


if __name__ == "__main__":
    main()

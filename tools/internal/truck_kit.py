"""Bodywork kit of the pickups (exterior_hilux.py, exterior_lc79.py): curved panels cut to outlines, rims, tubes, road wheels.

A panel is a piece of a surface F(u, v) -> (x, y, z): an outline with holes in the (u, v) plane, triangulated with the creases
kept as edges and shaded with the surface's own normals. Its (u, v), in metres, is also the painter's plane, so seams, badges
and lamps are drawn in the coordinates the panel was cut in.
Frame: pack (x port, y up, z forward). Panels are built on the port side; `mirror` lays the same patch of the sheet on the
starboard side. Geometry store, atlas packing and AO bake are interior_m1a2.py's. Runs in Blender.
"""
import json
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
from interior_m1a2 import box, cyl, norm, paint, rot, tube, v3  # noqa: E402,F401

asm = K.asm
SIZE = 1360                # the most a sheet may have beside its damage and paint tiles


# ------------------------------------------------------------------ curves

def linear(pts):
    """y(x) through points, straight between them."""
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    return lambda x: float(np.interp(x, xs, ys))


def smooth(pts):
    """y(x) through points, without kinks or overshoot."""
    x, y = np.array([p[0] for p in pts], float), np.array([p[1] for p in pts], float)
    h, d = np.diff(x), np.diff(y) / np.diff(x)
    m = np.zeros(len(x))
    m[0], m[-1] = d[0], d[-1]
    for i in range(1, len(x) - 1):
        if d[i - 1] * d[i] > 0:
            a, b = 2 * h[i] + h[i - 1], h[i] + 2 * h[i - 1]
            m[i] = (a + b) / (a / d[i - 1] + b / d[i])

    def f(q):
        q = min(max(q, x[0]), x[-1])
        i = min(int(np.searchsorted(x, q, "right")) - 1, len(x) - 2)
        t = (q - x[i]) / h[i]
        return float((2 * t ** 3 - 3 * t * t + 1) * y[i] + (t ** 3 - 2 * t * t + t) * h[i] * m[i] + (3 * t * t - 2 * t ** 3) * y[i + 1] + (t ** 3 - t * t) * h[i] * m[i + 1])
    return f


def ramp(x, a, b):
    """0 before a, 1 past b, eased between."""
    t = min(1.0, max(0.0, (x - a) / (b - a)))
    return t * t * (3 - 2 * t)


def arc(cx, cy, r, a0, a1, n, ry=None):
    """Points round a centre, degrees from +x towards +y."""
    ry = r if ry is None else ry
    return [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * k / n)), cy + ry * math.sin(math.radians(a0 + (a1 - a0) * k / n))) for k in range(n + 1)]


def rounded(pts, r, n=3):
    """Closed polygon with its corners rounded; r: one radius or one a corner."""
    out, k = [], len(pts)
    rs = [r] * k if np.isscalar(r) else r
    for i in range(k):
        p, a, b = (np.array(pts[j % k], float) for j in (i, i - 1, i + 1))
        if rs[i] <= 0:
            out.append(tuple(p))
            continue
        da, db = (a - p) / np.linalg.norm(a - p), (b - p) / np.linalg.norm(b - p)
        cut = min(rs[i], 0.45 * np.linalg.norm(a - p), 0.45 * np.linalg.norm(b - p))
        s, e = p + da * cut, p + db * cut
        out += [tuple((1 - t) ** 2 * s + 2 * t * (1 - t) * p + t * t * e) for t in (j / n for j in range(n + 1))]
    return out


def inside(p, poly):
    x, y, hit = p[0], p[1], False
    for (x0, y0), (x1, y1) in zip(poly, poly[1:] + poly[:1]):
        if (y0 > y) != (y1 > y) and x < (x1 - x0) * (y - y0) / (y1 - y0) + x0:
            hit = not hit
    return hit


def grown(poly, d):
    """Closed polygon moved outward by d (inward when negative)."""
    p = np.array(poly, float)
    turn = np.sign(np.sum(p[:, 0] * np.roll(p[:, 1], -1) - np.roll(p[:, 0], -1) * p[:, 1]))
    out = []
    for i in range(len(p)):
        a, b = p[i] - p[i - 1], p[(i + 1) % len(p)] - p[i]
        na, nb = (np.array((q[1], -q[0])) * turn / max(np.linalg.norm(q), 1e-9) for q in (a, b))
        m = na + nb
        m /= max(np.dot(m, m) / 2, 0.35)
        out.append(tuple(p[i] + m * d))
    return out


# ------------------------------------------------------------------ panels

def normal_at(F, u, v, h=0.0015):
    du = (v3(F(u + h, v)) - v3(F(u - h, v)))
    dv = (v3(F(u, v + h)) - v3(F(u, v - h)))
    n = np.cross(du, dv)
    size = np.linalg.norm(n)
    return n / size if size > 1e-14 else v3((0.0, 1.0, 0.0))


def split(poly, us, vs, closed=True):
    """The polyline with a point wherever it crosses a grid line."""
    out = []
    ends = list(zip(poly, poly[1:] + poly[:1])) if closed else list(zip(poly, poly[1:]))
    for (u0, v0), (u1, v1) in ends:
        ts = {0.0}
        for a, b, lines in ((u0, u1, us), (v0, v1, vs)):
            for g in lines:
                if min(a, b) + 1e-6 < g < max(a, b) - 1e-6:
                    ts.add((g - a) / (b - a))
        ts, last = sorted(ts), None
        for t in ts:
            if last is None or (t - last) * math.hypot(u1 - u0, v1 - v0) > 0.012 and (1 - t) * math.hypot(u1 - u0, v1 - v0) > 0.012:
                out.append((u0 + (u1 - u0) * t, v0 + (v1 - v0) * t))
                last = t
    if not closed:
        out.append(tuple(poly[-1]))
    return out


def mesh2d(outline, holes=(), lines=(), us=(), vs=(), keep=0.022):
    """Triangles [(a, b, c)] of the plane region, its edges and lines respected, the grid's crossings among its corners."""
    from mathutils import Vector
    from mathutils.geometry import delaunay_2d_cdt
    loops = [split([tuple(p) for p in outline], us, vs)] + [split([tuple(p) for p in h], us, vs) for h in holes]
    pts, edges = [], []
    for loop in loops:
        b = len(pts)
        pts += loop
        edges += [(b + i, b + (i + 1) % len(loop)) for i in range(len(loop))]
    for line in lines:
        line = split([tuple(p) for p in line], us, vs, closed=False)
        b = len(pts)
        pts += line
        edges += [(b + i, b + i + 1) for i in range(len(line) - 1)]
    segs = np.array([(*pts[a], *pts[b]) for a, b in edges])

    def far(p):
        a, d = segs[:, :2], segs[:, 2:] - segs[:, :2]
        t = np.clip(((p - a) * d).sum(1) / np.maximum((d * d).sum(1), 1e-12), 0, 1)
        return np.sqrt((((a + d * t[:, None]) - p) ** 2).sum(1)).min()
    for u in us:
        for v in vs:
            if inside((u, v), loops[0]) and not any(inside((u, v), h) for h in loops[1:]) and far(np.array((u, v))) > keep:
                pts.append((u, v))
    V, _, faces, *_ = delaunay_2d_cdt([Vector(p) for p in pts], edges, [], 0, 1e-5)
    out = []
    for f in faces:
        t = [tuple(V[i]) for i in f]
        c = (sum(p[0] for p in t) / 3, sum(p[1] for p in t) / 3)
        if inside(c, loops[0]) and not any(inside(c, h) for h in loops[1:]):
            area = abs((t[1][0] - t[0][0]) * (t[2][1] - t[0][1]) - (t[2][0] - t[0][0]) * (t[1][1] - t[0][1]))
            if area > 1e-7:
                out.append(t)
    return out


def flip_x(q):
    return v3((-q[0], q[1], q[2]))


def skin(n, F, outline, spec, out, holes=(), lines=(), us=(), vs=(), mirror=None, flatshade=False, uv=None, both=False):
    """Panel of F. out: vector (or function of the point) its front faces. mirror: node its starboard twin goes to."""
    isl = K.island(dict(spec), (np.zeros(3), np.zeros(3)))
    part = K.new_part(n, "panel")
    for t in mesh2d(outline, holes, lines, us, vs):
        c = (sum(p[0] for p in t) / 3, sum(p[1] for p in t) / 3)
        pts = [v3(F(*p)) for p in t]
        face = K.newell(pts)
        if np.linalg.norm(face) < 1e-9:
            continue
        ref = out(sum(pts) / 3) if callable(out) else v3(out)
        if flatshade:
            nrm = [norm(face)] * 3
        else:
            # taken a little inside the triangle, so that a crease stays sharp
            nrm = [normal_at(F, p[0] + (c[0] - p[0]) * 0.05, p[1] + (c[1] - p[1]) * 0.05) for p in t]
        nrm = [q if np.dot(q, ref) >= 0 else -q for q in nrm]
        tex = [uv(*p) if uv else p for p in t]
        if np.dot(face, ref) < 0:
            pts, nrm, tex = pts[::-1], nrm[::-1], tex[::-1]
        for node, flip in ((n, False), (mirror, True)) if mirror else ((n, False),):
            P, N, U = (pts, nrm, tex) if not flip else ([flip_x(p) for p in pts[::-1]], [flip_x(q) for q in nrm[::-1]], tex[::-1])
            emit(node, P, U, isl, N, not flip, part)
            if both:
                emit(node, P[::-1], U[::-1], isl, [-q for q in N[::-1]], False, part)
    return isl


def decal(n, before):
    """What was added since `before` is a sticker: it must not darken the panel under it."""
    for p in K.NODES[n][before:]:
        p["bake"] = False


def emit(node, pts, uv, isl, normals, bake, part):
    K.NODES.setdefault(node, []).append({"p": [v3(p) for p in pts], "n": [norm(q) for q in normals], "uv": [tuple(map(float, q)) for q in uv],
                                         "i": isl, "bake": bake, "c": part})


def band(n, A, B, spec, mirror=None, closed=False, out=None, smoothed=True, width=None):
    """Strip between two rails of as many points: panel edges, reveals, gaskets. out: vector or function it faces."""
    A, B = [v3(p) for p in A], [v3(p) for p in B]
    if closed:
        A, B = A + A[:1], B + B[:1]
    isl = K.island(dict(spec, seam=True), (np.zeros(3), np.zeros(3)))
    part = K.new_part(n, "strip")
    along = [0.0]
    for i in range(1, len(A)):
        along.append(along[-1] + float(np.linalg.norm((A[i] + B[i]) / 2 - (A[i - 1] + B[i - 1]) / 2)))
    w = width or float(np.mean([np.linalg.norm(a - b) for a, b in zip(A, B)]))
    face = []
    for i in range(len(A) - 1):
        q = K.newell([A[i], A[i + 1], B[i + 1], B[i]])
        q = q / max(np.linalg.norm(q), 1e-12)
        if out is not None:
            ref = out((A[i] + B[i + 1]) / 2) if callable(out) else v3(out)
            q = q if np.dot(q, ref) >= 0 else -q
        face.append(q)
    for i in range(len(A) - 1):
        if np.linalg.norm(K.newell([A[i], A[i + 1], B[i + 1], B[i]])) < 1e-10:
            continue

        def corner(k):
            a, b = face[(k - 1) % len(face)] if (closed or k) else face[0], face[k % len(face)] if (closed or k < len(face)) else face[-1]
            return norm(a + b) if smoothed and np.dot(a, b) > 0.64 else face[i]
        pts, nrm = [A[i], A[i + 1], B[i + 1], B[i]], [corner(i), corner(i + 1), corner(i + 1), corner(i)]
        tex = [(along[i], 0), (along[i + 1], 0), (along[i + 1], w), (along[i], w)]
        if np.dot(K.newell(pts), face[i]) < 0:
            pts, nrm, tex = pts[::-1], nrm[::-1], tex[::-1]
        for node, flip in ((n, False), (mirror, True)) if mirror else ((n, False),):
            if flip:
                emit(node, [flip_x(p) for p in pts[::-1]], tex[::-1], isl, [flip_x(q) for q in nrm[::-1]], False, part)
            else:
                emit(node, pts, tex, isl, nrm, True, part)
    return isl


def rim(n, F, loop, depth, spec, out, mirror=None, closed=True, us=(), vs=(), facing=1):
    """Edge of a panel turned in: depth metres against its normal, or onto another surface when depth is a function.
    facing 1: the edge is seen from outside the loop (a door's edge), -1: from within it (a reveal)."""
    loop = split([tuple(p) for p in loop], us, vs, closed)
    A = [v3(F(*p)) for p in loop]
    ref = [out(a) if callable(out) else v3(out) for a in A]
    if callable(depth):
        B = [v3(depth(*p)) for p in loop]
    else:
        B = []
        for p, a, r in zip(loop, A, ref):
            q = normal_at(F, *p)
            B.append(a - (q if np.dot(q, r) >= 0 else -q) * depth)
    mid = sum(A) / len(A)
    return band(n, A, B, spec, mirror, closed, out=lambda p: (p - mid) * facing)


def both(fn, n, *a, **kw):
    """A fitting built to port and, reflected, to starboard. Its starboard copy shares the patches."""
    before = len(K.NODES.get(n, []))
    fn(n, *a, **kw)
    twin(n, before)


def twin(n, before, node=None):
    """Reflect what was added to a node since `before`."""
    for p in list(K.NODES[n][before:]):
        K.NODES.setdefault(node or n, []).append({"p": [flip_x(q) for q in p["p"][::-1]], "n": [flip_x(q) for q in p["n"][::-1]], "uv": p["uv"][::-1],
                                                  "i": p["i"], "bake": False, "c": p["c"]})


def lathe(n, c, axis, profile, spec, steps=24, up=(0, 1, 0), smoothed=True, flip=False):
    """Surface of revolution: profile [(radius, distance along the axis)]; u runs round, v along the profile. Faces outward when
    the profile runs against the axis (from its + end over the rim to its - end); flip for the other way."""
    c, a = v3(c), norm(axis)
    up = (0, 0, 1) if abs(np.dot(up, a)) > 0.95 else up
    e1 = norm(v3(up) - a * np.dot(up, a))
    e2 = np.cross(a, e1)
    isl = K.island(dict(spec, seam=True), (np.zeros(3), np.zeros(3)))
    part = K.new_part(n, "lathe")
    along = [0.0]
    for (r0, d0), (r1, d1) in zip(profile, profile[1:]):
        along.append(along[-1] + math.hypot(r1 - r0, d1 - d0))
    big = max(r for r, _ in profile)
    way = -1.0 if flip else 1.0
    flat = [norm((-way * (d1 - d0), way * (r1 - r0), 0)) if math.hypot(r1 - r0, d1 - d0) > 1e-9 else v3((1, 0, 0)) for (r0, d0), (r1, d1) in zip(profile, profile[1:])]

    def nrm(j, k, ang):
        near = [flat[j]]
        o = j - 1 if k == 0 else j + 1
        if smoothed and 0 <= o < len(flat) and np.dot(flat[o], flat[j]) > 0.55:
            near.append(flat[o])
        q = norm(sum(near))
        return norm((e1 * math.cos(ang) + e2 * math.sin(ang)) * q[0] + a * q[1])
    for i in range(steps):
        a0, a1 = 2 * math.pi * i / steps, 2 * math.pi * (i + 1) / steps
        for j in range(len(profile) - 1):
            pts, N, U = [], [], []
            for ang, k in ((a0, 0), (a1, 0), (a1, 1), (a0, 1)):
                r, d = profile[j + k]
                pts.append(c + (e1 * math.cos(ang) + e2 * math.sin(ang)) * r + a * d)
                N.append(nrm(j, k, ang))
                U.append((ang * big, along[j + k]))
            q = K.newell(pts)
            if np.linalg.norm(q) < 1e-10:
                continue
            if np.dot(q, N[0] + N[2]) < 0:
                pts, N, U = pts[::-1], N[::-1], U[::-1]
            emit(n, pts, U, isl, N, True, part)
    return isl


def disc(n, c, axis, r, spec, steps=24, up=(0, 1, 0), r_in=0.0):
    """Flat round plate, u to the right and v up as seen from its front."""
    c, a = v3(c), norm(axis)
    up = (0, 0, 1) if abs(np.dot(up, a)) > 0.95 else up
    e1 = norm(v3(up) - a * np.dot(up, a))
    e2 = np.cross(e1, a)
    isl = K.island(dict(spec), (np.zeros(3), np.zeros(3)))
    part = K.new_part(n, "disc")
    at = lambda q, t: (math.sin(t) * q, math.cos(t) * q)
    for i in range(steps):
        t0, t1 = 2 * math.pi * i / steps, 2 * math.pi * (i + 1) / steps
        U = [at(r, t0), at(r, t1)] + ([at(r_in, t1), at(r_in, t0)] if r_in else [(0.0, 0.0)])
        pts = [c + e2 * u + e1 * v for u, v in U]
        if np.dot(K.newell(pts), a) < 0:
            pts, U = pts[::-1], U[::-1]
        emit(n, pts, U, isl, [a] * len(pts), True, part)
    return isl


def pipe(n, path, r, spec, sides=8, mirror=None, caps=True):
    """Round bar with as many sides as asked; the kit's tubes have four or five."""
    path = [v3(p) for p in path]
    t = [norm((path[min(i + 1, len(path) - 1)] - path[max(i - 1, 0)])) for i in range(len(path))]
    e1 = K.frame_from(t[0])[0]
    rings, along = [], [0.0]
    for i, p in enumerate(path):
        e1 = norm(e1 - t[i] * np.dot(e1, t[i]))
        e2 = np.cross(t[i], e1)
        # keep the bar's width through a bend
        k = 1.0
        if 0 < i < len(path) - 1:
            k = 1 / max(0.6, math.sqrt((1 + np.dot(norm(path[i] - path[i - 1]), norm(path[i + 1] - path[i]))) / 2))
        bend = norm(np.cross(path[i] - path[i - 1], path[i + 1] - path[i])) if k > 1.001 else None
        ring = []
        for j in range(sides):
            d = e1 * math.cos(2 * math.pi * j / sides) + e2 * math.sin(2 * math.pi * j / sides)
            q = d if bend is None else d * k + bend * np.dot(d, bend) * (1 - k)
            ring.append((p + q * r, d))
        rings.append(ring)
        if i:
            along.append(along[-1] + float(np.linalg.norm(p - path[i - 1])))
    isl = K.island(dict(spec, seam=True, tube=True), (np.zeros(3), np.zeros(3)))
    part = K.new_part(n, "tube")
    K.PARTS[part]["ends"] = [[*map(float, path[0]), r], [*map(float, path[-1]), r]]
    step = 2 * math.pi * r / sides
    faces = []
    for i in range(len(path) - 1):
        for j in range(sides):
            q = (j + 1) % sides
            pts = [rings[i][j][0], rings[i][q][0], rings[i + 1][q][0], rings[i + 1][j][0]]
            N = [rings[i][j][1], rings[i][q][1], rings[i + 1][q][1], rings[i + 1][j][1]]
            U = [(along[i], j * step), (along[i], (j + 1) * step), (along[i + 1], (j + 1) * step), (along[i + 1], j * step)]
            faces.append((pts, N, U))
    if caps:
        for ring, d in ((rings[0], -t[0]), (rings[-1], t[-1])):
            faces.append(([q for q, _ in ring], [d] * sides, [(0.0, 0.0)] * sides))
    for pts, N, U in faces:
        if np.dot(K.newell(pts), sum(N)) < 0:
            pts, N, U = pts[::-1], N[::-1], U[::-1]
        emit(n, pts, U, isl, N, True, part)
        if mirror:
            emit(mirror, [flip_x(p) for p in pts[::-1]], U[::-1], isl, [flip_x(q) for q in N[::-1]], False, part)
    return isl


# ------------------------------------------------------------------ road wheel

RUBBER = (40, 39, 38)


def tyre(n, c, r, half, bead, spec_wall, spec_tread, steps=24, lug=0.0):
    """Tyre about an axle along x, its outer side to port: two walls, two shoulders, tread."""
    s = half
    axis = (1, 0, 0)
    wall = [(bead, s * 0.82), (bead + (r - bead) * 0.42, s), (r * 0.950, s * 0.92), (r * 0.985, s * 0.80)]
    tread = [(r * 0.985, s * 0.80), (r, s * 0.58), (r, -s * 0.58), (r * 0.985, -s * 0.80)]
    lathe(n, c, axis, wall, spec_wall, steps)
    lathe(n, c, axis, tread, spec_tread, steps)
    lathe(n, c, axis, [(q, -d) for q, d in wall[::-1]], spec_wall, steps)


def spoke_plate(n, c, x_of, r0, r1, holes, spec, rim_spec, steps, depth=0.030):
    """Dished wheel centre with holes through it: x_of(r) is its face's distance along the axle."""
    F = lambda u, v: (c[0] + x_of(math.hypot(u, v)), c[1] + v, c[2] - u)
    ring = [(math.sin(2 * math.pi * k / steps) * r1, math.cos(2 * math.pi * k / steps) * r1) for k in range(steps)]
    mids = [[(math.sin(2 * math.pi * k / steps) * q, math.cos(2 * math.pi * k / steps) * q) for k in range(steps + 1)] for q in r0]
    skin(n, F, ring, spec, (1, 0, 0), holes=holes, lines=mids)
    for h in holes:
        rim(n, F, h, depth, rim_spec, (1, 0, 0), facing=-1)


# ------------------------------------------------------------------ run

class Free(K.MaxRects):
    """The atlas packer on the parts of the sheet the interior leaves."""
    RECTS = [(0, 0, SIZE, SIZE)]

    def __init__(self, free):
        super().__init__(list(self.RECTS))


def reset():
    K.SIZE = SIZE
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    K.MaxRects = Free


def stitch(reach=0.006):
    """Open edges of one node take in the corners of its other open edges that lie on or beside them: no cracks between panels cut apart."""
    from mathutils.kdtree import KDTree
    count = 0
    for polys in K.NODES.values():
        key = lambda p: tuple(np.round(p / 1e-4).astype(int))
        sides, face = {}, [K.newell(p["p"]) for p in polys]
        face = [f / max(np.linalg.norm(f), 1e-12) for f in face]
        for i, p in enumerate(polys):
            q = [key(v) for v in p["p"]]
            for k, a in enumerate(q):
                b = q[(k + 1) % len(q)]
                if a != b:
                    sides.setdefault((min(a, b), max(a, b)), []).append((i, k))
        free = [(e, s[0]) for e, s in sides.items() if len(s) == 1]
        corners = {}
        for e, (i, k) in free:
            for c, j in ((key(polys[i]["p"][k]), k), (key(polys[i]["p"][(k + 1) % len(polys[i]["p"])]), (k + 1) % len(polys[i]["p"]))):
                corners.setdefault(c, (polys[i]["p"][j], []))[1].append(face[i])
        names = list(corners)
        tree = KDTree(len(names))
        for j, c in enumerate(names):
            tree.insert(corners[c][0], j)
        tree.balance()
        cuts = {}
        for e, (i, k) in free:
            a, b = polys[i]["p"][k], polys[i]["p"][(k + 1) % len(polys[i]["p"])]
            d = b - a
            size = float(np.linalg.norm(d))
            own = {key(v) for v in polys[i]["p"]}
            for _, j, _ in tree.find_range((a + b) / 2, size / 2 + reach):
                c, (at, near) = names[j], corners[names[j]]
                s = float(np.dot(at - a, d)) / size ** 2
                if c in own or not 0.002 < s * size < size - 0.002 or np.linalg.norm(a + d * s - at) > reach or max(np.dot(f, face[i]) for f in near) < 0.8:
                    continue
                cuts.setdefault(i, {}).setdefault(k, []).append((s, at))
        for i, at in cuts.items():
            p, P, N, U = polys[i], [], [], []
            m = len(p["p"])
            for k in range(m):
                n0, n1, u0, u1 = p["n"][k], p["n"][(k + 1) % m], np.array(p["uv"][k]), np.array(p["uv"][(k + 1) % m])
                P, N, U = P + [p["p"][k]], N + [n0], U + [tuple(u0)]
                for s, v in sorted(at.get(k, []), key=lambda q: q[0]):
                    P, N, U = P + [v], N + [norm(n0 * (1 - s) + n1 * s)], U + [tuple(u0 * (1 - s) + u1 * s)]
                    count += 1
            c, n, u = sum(p["p"]) / m, norm(sum(p["n"])), tuple(np.mean(p["uv"], axis=0))
            new = [{**p, "p": [c, P[k], P[(k + 1) % len(P)]], "n": [n, N[k], N[(k + 1) % len(P)]], "uv": [u, U[k], U[(k + 1) % len(P)]]} for k in range(len(P))]
            polys[i] = new[0]
            polys += new[1:]
    print("stitched %d corners" % count)


def cull_unseen(points):
    """Faces no open point near the crew looks at. points: [(node regex, [eyes])]; a node hides only what moves with it."""
    import re
    dropped = 0
    for rx, eyes in points:
        eyes = [K.Vector(v3(e)) for e in eyes]
        for name in [q for q in K.NODES if re.search(rx, q)]:
            polys, tris = K.NODES[name], []
            for p in polys:
                tris += [(p["p"][0], p["p"][j], p["p"][j + 1]) for j in range(1, len(p["p"]) - 1)]
            tree, keep = K.bvh(tris), []
            last = 0
            for p in polys:
                pts = np.array(p["p"])
                n, c = norm(K.newell(p["p"])), pts.mean(0)
                grid = []                                            # a panel shows between the parts on it
                for j in range(1, len(pts) - 1):
                    k = min(12, int(max(np.linalg.norm(pts[j] - pts[0]), np.linalg.norm(pts[j + 1] - pts[0]), np.linalg.norm(pts[j + 1] - pts[j])) / 0.012))
                    grid += [pts[0] + (pts[j] - pts[0]) * ((a + 1 / 3) / k) + (pts[j + 1] - pts[0]) * ((b + 1 / 3) / k) for a in range(k) for b in range(k - a)]
                probes = [K.Vector(q + n * 0.0015) for q in [c] + [c * 0.08 + q * 0.92 for q in pts] + [(c + q) / 2 for q in pts] + grid]
                f, d0 = K.Vector(n), float(n @ c)
                order = [last] + [e for e in range(len(eyes)) if e != last]
                for e in order:
                    if eyes[e].dot(f) <= d0:
                        continue
                    if any(tree.ray_cast(q, (eyes[e] - q).normalized(), (eyes[e] - q).length)[0] is None for q in probes):
                        last = e
                        keep.append(p)
                        break
            dropped += len(polys) - len(keep)
            K.NODES[name] = keep
    print("unseen faces dropped:", dropped)


def finish(work, rects, extra, samples=48, distance=0.55, apart=()):
    """Pack, bake and write what the painter needs. apart: nodes shaded alone (their rest pose is not the usual one)."""
    stitch()
    Free.RECTS = rects
    full = K.extents()
    scale, placed, bounds, alias, polys_of = K.layout(full)
    NODES, ISLANDS = K.NODES, K.ISLANDS
    print("texels per metre %.0f, %d texture patches for %d faces" % (scale, len(placed), sum(map(len, NODES.values()))))
    shared = set(alias.values())
    islands = [{"id": i, "rect": list(placed[i][:4]), "scale": placed[i][4], "turned": placed[i][5], "bounds": list(bounds[i]), "paint": ISLANDS[i]["paint"],
                "shared": i in shared, "polys": [[[round(a, 2) for a in K.to_pixels(i, q, placed, bounds)] for q in poly] for poly in polys_of[i]]} for i in placed]
    arrays, counts, by = {}, {}, {}
    for name, polys in NODES.items():
        pos, nrm, uv, idx, unbaked, comp = [], [], [], [], [], []
        for p in polys:
            r = alias.get(p["i"], p["i"])
            px = [K.to_pixels(r, K.remap(p["i"], q, alias, bounds), placed, bounds) for q in p["uv"]]
            base = len(pos)
            pos += list(p["p"])
            nrm += list(p["n"])
            uv += [(a / K.SIZE, b / K.SIZE) for a, b in px]
            for k in range(1, len(p["p"]) - 1):
                tri = (p["p"][0], p["p"][k], p["p"][k + 1])
                if np.linalg.norm(np.cross(tri[1] - tri[0], tri[2] - tri[0])) > 2e-8:
                    if not p["bake"] or r in shared:
                        unbaked.append(len(idx) // 3)
                    comp.append(p["c"])
                    idx += [base, base + k, base + k + 1]
                    a = K.PARTS[p["c"]]["asm"]
                    by[a] = by.get(a, 0) + 1
        for tag, data, kind in (("p", pos, np.float64), ("n", nrm, np.float64), ("t", uv, np.float64), ("i", idx, np.uint32), ("u", unbaked, np.uint32), ("c", comp, np.uint32)):
            arrays[name + "|" + tag] = np.array(data, kind)
        counts[name] = len(idx) // 3
    print("triangles", counts, "total", sum(counts.values()))
    print("by assembly", dict(sorted(by.items(), key=lambda kv: -kv[1])))
    plain = lambda o: o.item() if hasattr(o, "item") else list(o)
    with open(os.path.join(work, "parts.json"), "w") as f:
        json.dump(K.PARTS, f, default=plain)
    with open(os.path.join(work, "outer.json"), "w") as f:
        json.dump({**extra, "apart": list(apart)}, f, default=plain)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": islands}, f, default=plain)
    for k, name in enumerate(apart, 1):
        arrays[name + "|p"] = arrays[name + "|p"] + (0.0, 100.0 * k, 0.0)
    K.bake(work, arrays, samples=samples, distance=distance)


# ------------------------------------------------------------------ lofts and sweeps

def loft(n, rings, spec, closed=True, caps=(True, True), smoothed=0.5, mirror=None, out=None):
    """Skin over sections of as many points each. smoothed: cosine over which two facets share a normal."""
    R = [[v3(p) for p in ring] for ring in rings]
    m, k = len(R), len(R[0])
    isl = K.island(dict(spec, seam=True), (np.zeros(3), np.zeros(3)))
    part = K.new_part(n, "loft")
    mid = [sum(r) / k for r in R]
    cols = k if closed else k - 1
    face = {}
    for i in range(m - 1):
        for j in range(cols):
            q = (j + 1) % k
            f = K.newell([R[i][j], R[i][q], R[i + 1][q], R[i + 1][j]])
            size = np.linalg.norm(f)
            if size < 1e-11:
                continue
            f = f / size
            c = (R[i][j] + R[i][q] + R[i + 1][q] + R[i + 1][j]) / 4
            ref = c - (mid[i] + mid[i + 1]) / 2 if out is None else (out(c) if callable(out) else v3(out))
            face[i, j] = f if np.dot(f, ref) >= 0 else -f
    u = [0.0]
    big = max(range(m), key=lambda i: sum(np.linalg.norm(R[i][j] - R[i][(j + 1) % k]) for j in range(cols)))
    for j in range(cols):
        u.append(u[-1] + float(np.linalg.norm(R[big][(j + 1) % k] - R[big][j])))
    w = [0.0]
    for i in range(m - 1):
        w.append(w[-1] + float(np.mean([np.linalg.norm(R[i + 1][j] - R[i][j]) for j in range(k)])))

    def nrm(i, j, f):
        near = []
        for a in (i - 1, i):
            for b in (j - 1, j):
                g = face.get((a, b % cols if closed else b))
                if g is not None and np.dot(g, f) > smoothed:
                    near.append(g)
        return norm(sum(near)) if near else f

    def add(pts, N, U, f):
        if np.dot(K.newell(pts), f) < 0:
            pts, N, U = pts[::-1], N[::-1], U[::-1]
        emit(n, pts, U, isl, N, True, part)
        if mirror:
            emit(mirror, [flip_x(p) for p in pts[::-1]], U[::-1], isl, [flip_x(q) for q in N[::-1]], False, part)
    for (i, j), f in face.items():
        q = (j + 1) % k
        add([R[i][j], R[i][q], R[i + 1][q], R[i + 1][j]], [nrm(i, j, f), nrm(i, j + 1, f), nrm(i + 1, j + 1, f), nrm(i + 1, j, f)],
            [(u[j], w[i]), (u[j + 1], w[i]), (u[j + 1], w[i + 1]), (u[j], w[i + 1])], f)
    for on, i, o in ((caps[0], 0, 1), (caps[1], m - 1, m - 2)):
        if not on or not closed:
            continue
        f = norm(mid[i] - mid[o])
        r, v = K.basis(f)
        c = K.island(dict(on if isinstance(on, dict) else spec), (np.zeros(3), np.zeros(3)))
        for t in range(1, k - 1):
            pts = [R[i][0], R[i][t], R[i][t + 1]]
            if np.linalg.norm(K.newell(pts)) < 1e-11:
                continue
            U = [(float(np.dot(p, r)), float(np.dot(p, v))) for p in pts]
            if np.dot(K.newell(pts), f) < 0:
                pts, U = pts[::-1], U[::-1]
            emit(n, pts, U, c, [f] * 3, True, part)
            if mirror:
                emit(mirror, [flip_x(p) for p in pts[::-1]], U[::-1], c, [flip_x(f)] * 3, False, part)
    return isl


def section(c, ax, ay, w, h, r, n=2):
    """Rounded rectangle about c in the plane of ax, ay."""
    ax, ay, c = v3(ax), v3(ay), v3(c)
    pts = rounded([(-w / 2, -h / 2), (w / 2, -h / 2), (w / 2, h / 2), (-w / 2, h / 2)], r, n)
    return [c + ax * a + ay * b for a, b in pts]


def drum(n, p0, p1, r, spec, cap, steps=16, mirror=False):
    """Short cylinder with a drawn face at p1."""
    p0, p1 = v3(p0), v3(p1)
    before = len(K.NODES.get(n, []))
    a = norm(p1 - p0)
    up = (0, 1, 0) if abs(a[1]) < 0.9 else (0, 0, 1)
    lathe(n, p0, a, [(r, float(np.linalg.norm(p1 - p0))), (r, 0.0)], spec, steps, up=up)
    disc(n, p1, a, r, cap, steps, up=up)
    if mirror:
        twin(n, before)


def crown(n, A, B, spec, up=0.5, steps=3, mirror=None):
    """Rounded shoulder from a side rail A (the surface runs up there) to a top rail B (it runs level there)."""
    rings = []
    for a, b in zip(A, B):
        h, w = b[1] - a[1], b - a
        c1, c2 = a + (0, h * up, 0), b - v3((w[0], 0, w[2])) * up
        rings.append([(1 - t) ** 3 * a + 3 * t * (1 - t) ** 2 * c1 + 3 * t * t * (1 - t) * c2 + t ** 3 * b for t in (k / steps for k in range(steps + 1))])
    loft(n, rings, spec, closed=False, mirror=mirror, smoothed=0.3, out=(0.6, 1, 0))


def fan(n, pts, spec, out, mirror=None):
    """Small closing piece, flat shaded."""
    pts = [v3(p) for p in pts]
    c = sum(pts) / len(pts)
    u = norm(pts[1] - pts[0])
    w = np.cross(norm(K.newell(pts)), u)
    isl = K.island(dict(spec), (np.zeros(3), np.zeros(3)))
    part = K.new_part(n, "panel")
    for i in range(len(pts)):
        t = [c, pts[i], pts[(i + 1) % len(pts)]]
        q = K.newell(t)
        if np.linalg.norm(q) < 1e-9:
            continue
        q = norm(q)
        U = [(float(np.dot(p - c, u)), float(np.dot(p - c, w))) for p in t]
        if np.dot(q, v3(out)) < 0:
            t, U, q = t[::-1], U[::-1], -q
        emit(n, t, U, isl, [q] * 3, True, part)
        if mirror:
            emit(mirror, [flip_x(p) for p in t[::-1]], U[::-1], isl, [flip_x(q)] * 3, False, part)


def crossings(loop, y):
    """Where a closed (u, v) loop crosses the level v = y."""
    out = []
    for (u0, v0), (u1, v1) in zip(loop, loop[1:] + loop[:1]):
        if (v0 > y) != (v1 > y):
            out.append(u0 + (u1 - u0) * (y - v0) / (v1 - v0))
    return sorted(out)


def paired(A, B, us):
    """Two lines of as many corners with the same extra points along them, where A crosses the grid."""
    a, b = [A[0]], [B[0]]
    for (p0, p1), (q0, q1) in zip(zip(A, A[1:]), zip(B, B[1:])):
        for t in sorted((u - p0[0]) / (p1[0] - p0[0]) for u in us if min(p0[0], p1[0]) + 1e-6 < u < max(p0[0], p1[0]) - 1e-6):
            a.append((p0[0] + (p1[0] - p0[0]) * t, p0[1] + (p1[1] - p0[1]) * t))
            b.append((q0[0] + (q1[0] - q0[0]) * t, q0[1] + (q1[1] - q0[1]) * t))
        a.append(p1)
        b.append(q1)
    return a, b


def half_grown(loop, d):
    """A loop that ends on the middle plane (u = 0) moved outward by d, its ends kept on the plane."""
    return [(0.0 if abs(p[0]) < 1e-6 else max(0.0, u), v) for p, (u, v) in zip(loop, grown(loop, d))]


def copies(n, at, hub):
    """Other road wheels as copies of the built one; those to starboard reflected."""
    done = list(K.NODES[n])
    for other, p1 in at.items():
        if other == n:
            continue
        port = p1[0] > 0
        d = v3(p1) - v3((hub[0] if port else -hub[0], hub[1], hub[2]))
        for p in done:
            if port:
                K.NODES.setdefault(other, []).append({**p, "p": [q + d for q in p["p"]], "bake": False})
            else:
                K.NODES.setdefault(other, []).append({"p": [flip_x(q) + d for q in p["p"][::-1]], "n": [flip_x(q) for q in p["n"][::-1]], "uv": p["uv"][::-1],
                                                      "i": p["i"], "bake": False, "c": p["c"]})

"""M1A2 crew compartment: interior_hull / interior_turret / interior_breech / interior_screens / hatch insides rebuilt,
liners behind the armour (body_back, turret_back, hatch_back) completed, one atlas layout + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/interior_m1a2.py" -- <work dir>
    python tools/internal/interior_m1a2_paint.py <work dir>

Source = the model and atlas of commit SOURCE (before the rebuild), so a rerun does not stack on its own output.
Frame: pack (x port, y up, z forward). Writes <work>/mesh.npz, layout.json, ao.png.
"""
import functools
import json
import math
import os
import subprocess
import sys

import bpy
import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PACK = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault"
SOURCE = "52f72709"
SIZE = 1024
PAD = 2

# ------------------------------------------------------------------ colours (sRGB)

WHITE = (208, 203, 187)
OFFWHITE = (192, 187, 170)
FLOOR = (96, 96, 87)
BASKET = (116, 115, 103)
VINYL = (40, 37, 34)
RUBBER = (28, 27, 25)
OLIVE = (102, 106, 72)
BREECH = (80, 88, 64)
STEEL = (104, 106, 103)
DSTEEL = (56, 58, 58)
ALU = (160, 157, 145)
GUARD = (118, 120, 114)
RED = (168, 40, 30)
YELLOW = (222, 180, 40)
BLUEGREY = (76, 88, 102)
CANVAS = (166, 146, 104)
CASE = (146, 138, 112)
INK = (30, 28, 24)
LIGHT = (228, 224, 210)


# ------------------------------------------------------------------ geometry store

def v3(p):
    return np.asarray(p, dtype=float)


def norm(a):
    a = v3(a)
    return a / np.linalg.norm(a)


ISLANDS = []
NODES = {}
# component id -> {asm, node, kind, ends}; interior_m1a2_audit.py reads these back
PARTS = {}
CURRENT = {"asm": "misc", "id": 0, "depth": 0, "loose": {}}


def asm(name):
    CURRENT["asm"] = name


def new_part(node, kind):
    k = len(PARTS) + 1
    PARTS[k] = {"asm": CURRENT["asm"], "node": node, "kind": kind}
    return k


def primitive(kind):
    def wrap(fn):
        @functools.wraps(fn)
        def inner(node, *a, **kw):
            if not CURRENT["depth"]:
                CURRENT["id"] = new_part(node, kind)
            CURRENT["depth"] += 1
            try:
                return fn(node, *a, **kw)
            finally:
                CURRENT["depth"] -= 1
        return inner
    return wrap


def part_of(node):
    if CURRENT["depth"]:
        return CURRENT["id"]
    key = (CURRENT["asm"], node)
    if key not in CURRENT["loose"]:
        CURRENT["loose"][key] = new_part(node, "surface")
    return CURRENT["loose"][key]


def paint(c, s="paint", d=None, density=1.0, **kw):
    out = {"c": list(c), "s": s, "d": list(d or []), "density": density}
    out.update(kw)
    return out


def basis(n):
    """(right, up) of a face seen from its front."""
    n = norm(n)
    up = v3((0, 1, 0)) if abs(n[1]) < 0.95 else v3((0, 0, 1 if n[1] > 0 else -1))
    up = norm(up - n * np.dot(up, n))
    return np.cross(up, n), up


def island(spec, frame=None):
    ISLANDS.append({"paint": dict(spec), "frame": frame})
    return len(ISLANDS) - 1


def newell(pts):
    n = np.zeros(3)
    for i in range(len(pts)):
        a, b = pts[i], pts[(i + 1) % len(pts)]
        n += np.cross(a, b)
    return n


def emit(node, pts, uv, isl, normals=None, bake=True):
    pts = [v3(p) for p in pts]
    n = norm(newell(pts))
    NODES.setdefault(node, []).append({"p": pts, "n": [norm(x) for x in normals] if normals else [n] * len(pts),
                                       "uv": [tuple(map(float, q)) for q in uv], "i": isl, "bake": bake,
                                       "c": part_of(node)})


@primitive("face")
def face(node, pts, spec, toward=None, away=None, isl=None, frame=None):
    """Convex polygon; winding fixed so the front turns toward / away from a point."""
    pts = [v3(p) for p in pts]
    n = newell(pts)
    if np.linalg.norm(n) < 1e-10:
        return isl
    c = sum(pts) / len(pts)
    ref = None
    if toward is not None:
        ref = v3(toward) - c
    elif away is not None:
        ref = c - v3(away)
    if ref is not None and np.dot(n, ref) < 0:
        pts = pts[::-1]
        n = -n
    if isl is None:
        isl = island(spec, frame or basis(n))
    elif ISLANDS[isl]["frame"] is None:
        ISLANDS[isl]["frame"] = frame or basis(n)
    r, u = ISLANDS[isl]["frame"]
    emit(node, pts, [(np.dot(p, r), np.dot(p, u)) for p in pts], isl)
    return isl


def rot(yaw=0.0, pitch=0.0, roll=0.0):
    """Columns = local axes. yaw about +y, pitch about +x, roll about +z (degrees)."""
    a, b, c = map(math.radians, (yaw, pitch, roll))
    ry = np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])
    rx = np.array([[1, 0, 0], [0, math.cos(b), -math.sin(b)], [0, math.sin(b), math.cos(b)]])
    rz = np.array([[math.cos(c), -math.sin(c), 0], [math.sin(c), math.cos(c), 0], [0, 0, 1]])
    return ry @ rx @ rz


@primitive("box")
def box(node, c, s, spec, faces=None, r=None, ch=0.0, skip=()):
    """Oriented box, optionally chamfered; faces = {'+x': spec, ...} overrides per local side."""
    c, h = v3(c), v3(s) / 2
    m = np.eye(3) if r is None else np.asarray(r, float)
    faces = faces or {}
    ch = min(ch, float(h.min()) * 0.8)
    # bevels only where they are big enough to read
    if ch < 0.022 or 2 * h.max() < 0.14:
        ch = 0.0

    def w(local):
        return c + m @ v3(local)

    names = {(0, 1): "+x", (0, -1): "-x", (1, 1): "+y", (1, -1): "-y", (2, 1): "+z", (2, -1): "-z"}
    isls = {}

    def isl_of(ax, sg):
        key = names[(ax, sg)]
        if key not in isls:
            normal = m[:, ax] * sg
            up = m[:, 2] * sg if ax == 1 else m[:, 1]
            right = np.cross(up, normal)
            flat = [2 * (float(np.abs(h * (m.T @ a)).sum()) - ch) for a in (right, up)]
            isls[key] = island(dict(faces.get(key, spec), ch=ch, flat=flat), (right, up))
        return isls[key]

    def corner(sx, sy, sz, axis):
        """Vertex of the corner (sx,sy,sz) lying on the face normal to axis."""
        q = [sx * (h[0] - ch), sy * (h[1] - ch), sz * (h[2] - ch)]
        q[axis] = (sx, sy, sz)[axis] * h[axis]
        return q

    for ax in range(3):
        u, v = [i for i in range(3) if i != ax]
        for sg in (1, -1):
            if names[(ax, sg)] in skip:
                continue
            quad = []
            for su, sv in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                s3 = [0, 0, 0]
                s3[ax], s3[u], s3[v] = sg, su, sv
                quad.append(w(corner(*s3, ax)))
            face(node, quad, None, away=c, isl=isl_of(ax, sg))
    if ch <= 0:
        return
    for ax in range(3):  # edges parallel to ax
        u, v = [i for i in range(3) if i != ax]
        for su in (1, -1):
            for sv in (1, -1):
                owner = (u, su) if (u == 1 or (v != 1 and u == 0)) else (v, sv)
                if names[owner] in skip:
                    continue
                s_lo, s_hi = [0, 0, 0], [0, 0, 0]
                for s3, sa in ((s_lo, -1), (s_hi, 1)):
                    s3[ax], s3[u], s3[v] = sa, su, sv
                quad = [w(corner(*s_lo, u)), w(corner(*s_hi, u)), w(corner(*s_hi, v)), w(corner(*s_lo, v))]
                face(node, quad, None, away=c, isl=isl_of(*owner))
    for sx in (1, -1):
        for sy in (1, -1):
            for sz in (1, -1):
                if names[(1, sy)] in skip:
                    continue
                tri = [w(corner(sx, sy, sz, k)) for k in range(3)]
                face(node, tri, None, away=c, isl=isl_of(1, sy))
                # corner facets take one flat texel from inside the face (the outline would smear across them)
                last = NODES[node][-1]
                r_, u_ = ISLANDS[isl_of(1, sy)]["frame"]
                mid = w(corner(sx, sy, sz, 1)) - m @ v3((sx * ch, 0, sz * ch))
                last["uv"] = [(float(np.dot(mid, r_)), float(np.dot(mid, u_)))] * len(last["p"])


def frame_from(a):
    a = norm(a)
    ref = v3((0, 1, 0)) if abs(a[1]) < 0.9 else v3((0, 0, 1))
    e1 = norm(ref - a * np.dot(ref, a))
    return e1, np.cross(a, e1)


def sides(r, n):
    """No more facets than the radius can show."""
    return max(5, min(n, int(6 + r * 32)))


@primitive("cyl")
def cyl(node, p0, p1, r, spec, n=10, cap0=None, cap1=None, r1=None, front=None, axial=False, caps=True,
        inward=False):
    """Cylinder / cone p0 -> p1. Side island: u around (axial=True: u along), centred on `front`.
    cap0 / cap1: specs of the end discs (default: side colour); caps=False: open."""
    p0, p1 = v3(p0), v3(p1)
    r1 = r if r1 is None else r1
    n = sides(max(r, r1), n)
    a = norm(p1 - p0)
    length = float(np.linalg.norm(p1 - p0))
    if front is None:
        e1, _ = frame_from(a)
    else:
        e1 = norm(v3(front) - a * np.dot(front, a))
    e2 = np.cross(e1, a) if axial else np.cross(a, e1)
    rm = (r + r1) / 2
    isl = island(dict(spec, seam=True, axial=axial), (np.zeros(3), np.zeros(3)))
    for k in range(n):
        t0 = -math.pi + 2 * math.pi * k / n
        t1 = t0 + 2 * math.pi / n
        d0 = e1 * math.cos(t0) + e2 * math.sin(t0)
        d1 = e1 * math.cos(t1) + e2 * math.sin(t1)
        pts = [p0 + d0 * r, p0 + d1 * r, p1 + d1 * r1, p1 + d0 * r1]
        nrm = [d0, d1, d1, d0]
        if axial:
            uv = [(0, t0 * rm), (0, t1 * rm), (length, t1 * rm), (length, t0 * rm)]
        else:
            uv = [(t0 * rm, 0), (t1 * rm, 0), (t1 * rm, length), (t0 * rm, length)]
        flip = np.dot(newell(pts), d0 + d1) < 0
        if inward:
            flip = not flip
            nrm = [-x for x in nrm]
        if flip:
            pts, nrm, uv = pts[::-1], nrm[::-1], uv[::-1]
        emit(node, pts, uv, isl, nrm)
    if not caps:
        return
    for end, rad, cs, sg in ((p0, r, cap0, -1), (p1, r1, cap1, 1)):
        if cs is False or rad < 1e-5:
            continue
        ring = [end + (e1 * math.cos(2 * math.pi * k / n - math.pi) + e2 * math.sin(2 * math.pi * k / n - math.pi)) * rad
                for k in range(n)]
        face(node, ring, cs or dict(spec, d=[]), toward=end + a * sg)


@primitive("tube")
def tube(node, path, r, spec, n=6, caps=True, closed=False):
    """Round bar along a polyline (parallel-transported rings)."""
    path = [v3(p) for p in path]
    n = 4 if r <= 0.0155 else (5 if r < 0.027 else min(n, 8))
    if not closed:
        PARTS[CURRENT["id"]]["ends"] = [[*map(float, path[0]), r], [*map(float, path[-1]), r]]
    if closed:
        path = path + [path[0]]
    tangents = []
    for i in range(len(path)):
        if closed and i in (0, len(path) - 1):
            t = norm(path[1] - path[0]) + norm(path[-1] - path[-2])
        else:
            t = (norm(path[i] - path[i - 1]) if i else 0) + (norm(path[i + 1] - path[i]) if i < len(path) - 1 else 0)
        tangents.append(norm(t))
    e1, _ = frame_from(tangents[0])
    rings, dirs, along = [], [], [0.0]
    for i, p in enumerate(path):
        t = tangents[i]
        e1 = norm(e1 - t * np.dot(e1, t))
        e2 = np.cross(t, e1)
        d = [e1 * math.cos(2 * math.pi * k / n) + e2 * math.sin(2 * math.pi * k / n) for k in range(n)]
        dirs.append(d)
        rings.append([p + x * r for x in d])
        if i:
            along.append(along[-1] + float(np.linalg.norm(p - path[i - 1])))
    isl = island(dict(spec, seam=True, tube=True), (np.zeros(3), np.zeros(3)))
    step = 2 * math.pi * r / n
    for i in range(len(path) - 1):
        for k in range(n):
            j = (k + 1) % n
            pts = [rings[i][k], rings[i][j], rings[i + 1][j], rings[i + 1][k]]
            nrm = [dirs[i][k], dirs[i][j], dirs[i + 1][j], dirs[i + 1][k]]
            uv = [(along[i], k * step), (along[i], (k + 1) * step), (along[i + 1], (k + 1) * step), (along[i + 1], k * step)]
            if np.dot(newell(pts), nrm[0] + nrm[1]) < 0:
                pts, nrm, uv = pts[::-1], nrm[::-1], uv[::-1]
            emit(node, pts, uv, isl, nrm)
    if caps and not closed:
        face(node, rings[0], dict(spec, d=[]), toward=path[0] - tangents[0])
        face(node, rings[-1], dict(spec, d=[]), toward=path[-1] + tangents[-1])


def arc(c, r, a0, a1, steps, u=(1, 0, 0), v=(0, 0, 1)):
    c, u, v = v3(c), v3(u), v3(v)
    out = []
    for k in range(steps + 1):
        t = math.radians(a0 + (a1 - a0) * k / steps)
        out.append(c + u * math.cos(t) * r + v * math.sin(t) * r)
    return out


@primitive("extrude")
def extrude(node, profile, x0, x1, spec, faces=None, axis=0):
    """Convex (z, y) profile extruded along x from x0 to x1."""
    faces = faces or {}
    a = [v3((x0, y, z)) for z, y in profile]
    b = [v3((x1, y, z)) for z, y in profile]
    mid = (sum(a) / len(a) + sum(b) / len(b)) / 2
    face(node, a, faces.get("-x", spec), away=mid)
    face(node, b, faces.get("+x", spec), away=mid)
    for i in range(len(profile)):
        j = (i + 1) % len(profile)
        face(node, [a[i], a[j], b[j], b[i]], faces.get("side", spec), away=mid)


@primitive("ring")
def ring_plate(node, centre, r_of, outline, y, spec, up=True, n=48):
    """Flat plate at height y between a hole (radius r_of(angle) about centre xz) and a convex xz outline."""
    cx, cz = centre
    poly = np.asarray(outline, float)
    isl = island(spec, basis((0, 1 if up else -1, 0)))

    def reach(t):
        d = np.array([math.cos(t), math.sin(t)])
        best = None
        for i in range(len(poly)):
            p, q = poly[i], poly[(i + 1) % len(poly)]
            e = q - p
            m = np.array([[d[0], -e[0]], [d[1], -e[1]]])
            if abs(np.linalg.det(m)) < 1e-12:
                continue
            s, k = np.linalg.solve(m, p - np.array([cx, cz]))
            if s > 0 and -1e-9 <= k <= 1 + 1e-9 and (best is None or s < best):
                best = s
        return best

    n = min(n, 32)
    angles = [2 * math.pi * k / n for k in range(n)]
    angles += [math.atan2(p[1] - cz, p[0] - cx) % (2 * math.pi) for p in poly]
    angles = sorted(angles)
    for i, t0 in enumerate(angles):
        t1 = angles[(i + 1) % len(angles)] + (2 * math.pi if i == len(angles) - 1 else 0)
        if t1 - t0 < 1e-6:
            continue
        quad = []
        for t, outer in ((t0, False), (t0, True), (t1, True), (t1, False)):
            rr = reach(t) if outer else min(r_of(t), reach(t))
            quad.append((cx + rr * math.cos(t), y, cz + rr * math.sin(t)))
        if np.linalg.norm(newell([v3(p) for p in quad])) < 1e-8:
            continue
        face(node, quad, None, toward=(cx, y + (5 if up else -5), cz), isl=isl)


@primitive("disc")
def disc(node, c, normal, r, spec, n=24, r_in=0.0):
    c, a = v3(c), norm(normal)
    n = max(6, min(n, int(8 + r * 22)))
    e1, e2 = frame_from(a)
    ring = [e1 * math.cos(2 * math.pi * k / n) + e2 * math.sin(2 * math.pi * k / n) for k in range(n)]
    if r_in <= 0:
        face(node, [c + d * r for d in ring], spec, toward=c + a)
        return
    isl = island(spec, basis(a))
    for k in range(n):
        j = (k + 1) % n
        face(node, [c + ring[k] * r_in, c + ring[k] * r, c + ring[j] * r, c + ring[j] * r_in], None, toward=c + a, isl=isl)


# ------------------------------------------------------------------ decal shorthands

def T(u, v, h, s, c=INK, **kw):
    return ["text", u, v, h, s, list(c), kw]


def R(u, v, w, h, c, **kw):
    return ["rect", u, v, w, h, list(c), kw]


def panel(u, v, w, h):
    return ["panel", u, v, w, h]


def bolts(pts, r=0.008):
    return ["bolts", [list(p) for p in pts], r]


def corners(inset=0.02, r=0.007):
    return ["corners", inset, r]


def edgebolts(inset=0.025, spacing=0.14, r=0.007):
    return ["edgebolts", inset, spacing, r]


def lamp(u, v, c, r=0.009):
    return ["lamp", u, v, r, list(c)]


def knob(u, v, r=0.016):
    return ["knob", u, v, r]


def switch(u, v, s=0.022):
    return ["switch", u, v, s]


def dial(u, v, r, needle=0.3):
    return ["dial", u, v, r, needle]


def keys(u, v, w, h, rows, cols):
    return ["keys", u, v, w, h, rows, cols]


def sticker(u, v, w, h, head="CAUTION", sub="LASER RADIATION", c=YELLOW):
    return ["sticker", u, v, w, h, head, sub, list(c)]


GREEN, AMBER, REDL = (90, 235, 110), (245, 170, 40), (240, 70, 50)


def white(d=None, **kw):
    return paint(WHITE, "paint", d, **kw)


def box_paint(d=None, **kw):
    return paint(OFFWHITE, "paint", d, **kw)


STEELP = paint(STEEL, "metal")
DSTEELP = paint(DSTEEL, "metal")
BLACKP = paint(RUBBER, "rubber")
VINYLP = paint(VINYL, "vinyl")
OLIVEP = paint(OLIVE, "paint")
REDP = paint(RED, "paint")
WHITEP = paint(WHITE, "paint")


def vinyl(ribs):
    return paint(VINYL, "vinyl", [["ribs", ribs]], density=1.0)


@primitive("stencil")
def stencil(node, c, normal, w, h, text, bg=WHITE, ink=INK):
    """Lettering on a large surface: its own small plate 1.5 mm proud, in the surface's colour."""
    n = norm(normal)
    r, u = basis(n)
    c = v3(c) + n * 0.0015
    quad = [c - r * w / 2 - u * h / 2, c + r * w / 2 - u * h / 2, c + r * w / 2 + u * h / 2, c - r * w / 2 + u * h / 2]
    face(node, quad, paint(bg, "paint", [T(0, 0, h * 0.68, text, ink)], noedge=True), toward=c + n)


# ------------------------------------------------------------------ hull

FLOOR_Z = [-1.95, -1.05, 0.0, 0.95, 1.5, 2.0, 2.6, 2.9, 3.22]
FLOOR_Y = [0.365, 0.365, 0.365, 0.365, 0.372, 0.432, 0.522, 0.622, 0.742]


def floor_y(z):
    return float(np.interp(z, FLOOR_Z, FLOOR_Y))


def wall_top(z):
    return float(np.interp(z, [-1.95, -1.25, 0.95, 1.1, 1.5, 2.0, 2.6, 3.0, 3.22],
                           [1.44, 1.41, 1.40, 1.385, 1.345, 1.29, 1.262, 1.225, 1.17]))


def hull():
    n = "interior_hull"
    asm("shell_floor")
    for k in range(len(FLOOR_Z) - 1):
        z0, z1 = FLOOR_Z[k], FLOOR_Z[k + 1]
        d = [edgebolts(0.03, 0.2), ["scuff", 14]]
        if k == 2:
            d += [["ring", 0.0, 0.02, 0.27, 0.012, list(DSTEEL)], bolts([(0.31 * math.cos(a), 0.02 + 0.31 * math.sin(a))
                  for a in np.linspace(0, 6.28, 9)[:-1]]), R(0, -0.13, 0.16, 0.035, DSTEEL)]
        if k == 6 or k == 5:
            d += [["tread", 0.0, 0.0, 0.8, (z1 - z0) * 0.7]]
        face(n, [(-1.02, floor_y(z0), z0), (1.02, floor_y(z0), z0), (1.02, floor_y(z1), z1), (-1.02, floor_y(z1), z1)],
             paint(FLOOR, "floor", d, density=0.75), toward=(0, 5, (z0 + z1) / 2))

    asm("shell_walls")
    zs = [-1.95, -1.25, -0.45, 0.35, 0.95, 1.5, 2.0, 2.6, 3.22]
    for s in (1, -1):
        for k in range(len(zs) - 1):
            z0, z1 = zs[k], zs[k + 1]
            mid = [z for z in (1.1, 3.0) if z0 < z < z1]
            tops = [z1] + mid[::-1] + [z0]
            bots = [z for z in FLOOR_Z if z0 < z < z1]
            pts = [(s * 1.02, floor_y(z), z) for z in [z0] + bots + [z1]]
            pts += [(s * 1.02, wall_top(z), z) for z in tops]
            w = z1 - z0
            d = [panel(0, -0.05, w - 0.1, 0.62), edgebolts(0.03, 0.16),
                 R(0, 0.30, w, 0.022, DSTEEL), R(0, 0.265, w, 0.014, RUBBER)]
            if k == 5:
                d += [R(0, 0.1, 0.2, 0.12, DSTEEL), lamp(0.07, 0.07, GREEN)]
            elif k == 2:
                d += [["vents", 0, -0.18, 0.3, 0.14, 6]]
            elif k == 4:
                d += [R(0, -0.1, 0.24, 0.2, OFFWHITE, o=1), corners(0.04)]
            face(n, pts, white(d, density=0.8), toward=(0, 0.8, (z0 + z1) / 2))
            zm = (z0 + z1) / 2
            label = {0: "NO STOWAGE", 2: "STA 140", 4: "FUEL L" if s > 0 else "FUEL R"}.get(k)
            if label:
                stencil(n, (s * 1.02, 1.0 if k != 4 else 1.04, zm), (-s, 0, 0), 0.40, 0.066, label)

    # engine firewall
    face(n, [(-1.02, 0.365, -1.95), (1.02, 0.365, -1.95), (1.02, 1.45, -1.95), (-1.02, 1.45, -1.95)],
         white([edgebolts(0.04, 0.17), panel(-0.5, 0, 0.35, 0.8), panel(0.5, 0, 0.35, 0.8)]), toward=(0, 0.9, 0))
    stencil(n, (0, 1.30, -1.95), (0, 0, 1), 0.34, 0.07, "FIREWALL")
    asm("access_panel")
    box(n, (-0.005, 0.83, -1.925), (0.39, 0.56, 0.05), box_paint(),
        faces={"+z": box_paint([edgebolts(0.025, 0.09), T(0, 0.17, 0.05, "ACCESS"), R(0, 0.04, 0.16, 0.04, DSTEEL),
                                sticker(0, -0.14, 0.28, 0.13, "DANGER", "HOT", RED)])}, ch=0.012)

    # turret race ring (static, hull)
    asm("shell_ring")
    outline = [(-1.02, -1.95), (1.02, -1.95), (1.02, 0.95), (-1.02, 0.95)]
    ring_plate(n, (0, -0.15), lambda t: 1.0, outline, 1.40, white([["scuff", 20]], density=0.6), up=True)
    ring_plate(n, (0, -0.15), lambda t: 1.0, outline, 1.34, white([["radial", 0.0, 0.0, 1.05, 24]], density=0.8), up=False)
    cyl(n, (0, 1.34, -0.15), (0, 1.47, -0.15), 1.0, paint(DSTEEL, "metal", [["teeth", 0.035]], density=0.6),
        n=48, caps=False, inward=True, axial=False)

    # hull ammunition box (port rear) and batteries (starboard rear)
    asm("hull_ammo")
    box(n, (0.80, 0.665, -1.73), (0.40, 0.53, 0.42), box_paint(), ch=0.015, faces={
        "+z": box_paint([panel(0, 0, 0.33, 0.47), corners(0.035), T(0, 0.17, 0.055, "HULL AMMO"),
                         T(0, 0.09, 0.034, "6 RDS 120MM"), R(0.0, -0.03, 0.2, 0.035, DSTEEL, o=1),
                         ["stripes", 0, -0.2, 0.32, 0.05, list(YELLOW), list(INK)]]),
        "-x": box_paint([edgebolts(0.03, 0.12), T(0, 0.1, 0.04, "BLAST DOOR")])})
    asm("batteries")
    box(n, (-0.80, 0.635, -1.73), (0.40, 0.47, 0.42), OLIVEP, ch=0.015, faces={
        "+z": paint(OLIVE, d=[corners(0.03), T(0, 0.15, 0.05, "BATTERIES 24V", LIGHT), ["vents", 0, -0.06, 0.3, 0.16, 6],
                              sticker(0.08, -0.19, 0.17, 0.07, "DANGER", "ACID", YELLOW)]),
        "+y": paint(OLIVE, d=[corners(0.03), panel(0, 0, 0.3, 0.3)])})
    asm("plinths")
    for x in (0.80, -0.80):
        box(n, (x, 0.385, -1.73), (0.34, 0.045, 0.36), DSTEELP)
    for x, col in ((-0.86, RED), (-0.72, INK)):
        tube(n, [(x, 0.86, -1.66), (x, 0.93, -1.66), (x + 0.1, 1.02, -1.78), (x + 0.16, 1.05, -1.93)], 0.016,
             paint(col, "rubber"))
    asm("halon")
    for x in (-0.46, -0.30):
        cyl(n, (x, 0.362, -1.874), (x, 0.96, -1.874), 0.07, paint(RED, "paint", [
            R(0, 0.02, 0.2, 0.16, LIGHT), T(0, 0.055, 0.03, "HALON", RED), ]),
            n=12, front=(0, 0, 1))
        cyl(n, (x, 0.96, -1.874), (x, 1.01, -1.874), 0.03, DSTEELP, n=8)
        box(n, (x, 1.025, -1.87), (0.07, 0.03, 0.05), BLACKP)
        for y in (0.52, 0.82):
            cyl(n, (x, y, -1.874), (x, y + 0.03, -1.874), 0.077, DSTEELP, n=12, caps=False)
        tube(n, [(x, 1.02, -1.874), (x, 1.12, -1.89), (x - 0.02, 1.2, -1.952)], 0.011, BLACKP)
    asm("water_cans")
    for x in (0.28, 0.44):
        box(n, (x, 0.563, -1.884), (0.14, 0.40, 0.134), OLIVEP, ch=0.025,
            faces={"+z": paint(OLIVE, d=[["cross", 0, -0.02, 0.1, 0.24], T(0, 0.13, 0.03, "H2O", LIGHT)])})
        box(n, (x, 0.783, -1.884), (0.05, 0.04, 0.05), DSTEELP)
    tube(n, [(0.22, 0.62, -1.817), (0.5, 0.62, -1.817)], 0.008, DSTEELP)

    driver(n)
    coaming(n)


def driver(n):
    # reclined seat: head rest, back rest, seat pan on a white pan frame
    def slab(a, b, width, thick, spec, top, lift=0.0):
        (za, ya), (zb, yb) = a, b
        d = v3((0, yb - ya, zb - za))
        length = np.linalg.norm(d)
        w = norm(d)
        up = norm(np.cross(w, (1, 0, 0)))
        if up[1] < 0:
            up = -up
        m = np.column_stack([np.cross(up, w), up, w])
        c = v3((0, (ya + yb) / 2, (za + zb) / 2)) + up * lift
        box(n, c, (width, thick, length), spec, faces={"+y": top}, r=m, ch=min(thick * 0.42, 0.03))
        return m, c

    asm("driver_seat")
    slab((1.07, 0.725), (1.19, 0.645), 0.435, 0.075, VINYLP, vinyl(5))
    slab((1.215, 0.625), (1.84, 0.398), 0.44, 0.075, VINYLP, vinyl(9))
    slab((1.86, 0.40), (2.06, 0.43), 0.44, 0.06, VINYLP, vinyl(7))
    for s in (1, -1):
        tube(n, [(s * 0.232, 0.74, 1.045), (s * 0.232, 0.60, 1.20), (s * 0.232, 0.375, 1.85), (s * 0.232, 0.418, 2.09)],
             0.021, WHITEP)
    tube(n, [(-0.232, 0.74, 1.045), (0.232, 0.74, 1.045)], 0.021, WHITEP)
    tube(n, [(-0.232, 0.418, 2.09), (0.232, 0.418, 2.09)], 0.021, WHITEP)
    box(n, (0, 0.392, 1.62), (0.22, 0.056, 0.34), STEELP)
    tube(n, [(0.232, 0.378, 1.85), (0.33, 0.56, 1.82)], 0.012, STEELP)
    box(n, (0.335, 0.575, 1.81), (0.04, 0.04, 0.05), REDP, ch=0.012)

    # steering T-bar: the column reaches back over the shins from the toe board
    asm("steering")
    tube(n, [(0, floor_y(2.94) - 0.004, 2.94), (0, 0.872, 2.84), (0, 0.868, 2.14)], 0.028, WHITEP, n=8)
    box(n, (0, floor_y(2.94) + 0.015, 2.94), (0.13, 0.05, 0.10), box_paint([corners(0.015, 0.005)]))
    box(n, (0, 0.862, 2.115), (0.15, 0.08, 0.09), box_paint(), faces={
        "-z": box_paint([lamp(-0.042, 0.0, REDL, 0.012), T(0.025, 0.0, 0.028, "T-156")], density=1.6),
        "+y": box_paint([R(0, 0, 0.07, 0.035, DSTEEL), corners(0.012, 0.004)])})
    for s in (1, -1):
        tube(n, [(s * 0.07, 0.868, 2.115), (s * 0.285, 0.87, 2.095)], 0.017, STEELP, n=8)
        tube(n, [(s * 0.285, 0.87, 2.095), (s * 0.34, 0.888, 2.065), (s * 0.395, 0.935, 2.005)], 0.029, paint(RUBBER, "rubber", [["bands", 0.014]]), n=8)
        box(n, (s * 0.29, 0.902, 2.088), (0.034, 0.034, 0.034), REDP if s < 0 else BLACKP, ch=0.01)

    asm("pedals")
    # pedals and footrest
    for x, w, h in ((0.17, 0.19, 0.13), (-0.19, 0.105, 0.18)):
        z = 2.89
        y = floor_y(z) + 0.075
        box(n, (x, y, z), (w, 0.03, h), STEELP, r=rot(0, -48, 0), ch=0.008,
            faces={"+y": paint(STEEL, "metal", [["ribs", 6]]), "-z": paint(STEEL, "metal")})
        tube(n, [(x, y - 0.01, z + 0.01), (x, floor_y(2.99) - 0.005, 2.99)], 0.016, DSTEELP)
    tube(n, [(-0.44, floor_y(2.78) - 0.004, 2.78), (-0.44, floor_y(2.78) + 0.05, 2.78), (0.44, floor_y(2.78) + 0.05, 2.78),
             (0.44, floor_y(2.78) - 0.004, 2.78)], 0.012, DSTEELP)

    # instrument panel (port) and master panel (starboard)
    asm("driver_panel")
    m = rot(26, -10, 0)
    box(n, (0.54, 0.865, 2.36), (0.36, 0.27, 0.085), box_paint(), r=m, ch=0.014, faces={
        "-z": box_paint([R(0, 0.0, 0.33, 0.24, BLUEGREY, o=1), dial(-0.095, 0.05, 0.047, 0.25),
                         dial(0.012, 0.05, 0.047, 0.7), dial(0.113, 0.062, 0.031, 0.5), dial(0.113, -0.008, 0.031, 0.4),
                         lamp(-0.13, -0.025, GREEN), lamp(-0.095, -0.025, GREEN), lamp(-0.06, -0.025, AMBER),
                         lamp(-0.025, -0.025, AMBER), lamp(0.01, -0.025, REDL), switch(-0.12, -0.072),
                         switch(-0.075, -0.072), switch(-0.03, -0.072), switch(0.015, -0.072), knob(0.075, -0.07),
                         knob(0.125, -0.07), T(0, -0.107, 0.019, "DRIVER", LIGHT)], density=1.9),
        "+z": box_paint([edgebolts()])})
    tube(n, [(0.56, 0.74, 2.39), (0.62, floor_y(2.45), 2.45)], 0.022, WHITEP)
    end = v3((0.54, 0.865, 2.36)) + m @ v3((0.172, 0.03, 0.02))
    tube(n, [end, (0.86, 0.96, 2.40), (1.028, 0.99, 2.44)], 0.014, BLACKP)
    asm("master_panel")
    m = rot(-26, -10, 0)
    box(n, (-0.54, 0.85, 2.35), (0.32, 0.29, 0.085), box_paint(), r=m, ch=0.014, faces={
        "-z": box_paint([R(0, 0.0, 0.29, 0.26, BLUEGREY, o=1), R(-0.045, 0.068, 0.15, 0.065, (22, 44, 26), o=1),
                         T(-0.045, 0.083, 0.024, "SYS OK", GREEN), T(-0.045, 0.054, 0.022, "GEAR D", GREEN),
                         keys(-0.045, -0.027, 0.15, 0.085, 3, 4), knob(0.092, 0.068, 0.026),
                         R(0.092, -0.01, 0.056, 0.056, YELLOW, o=1), switch(0.092, -0.01, 0.03),
                         lamp(0.075, -0.06, GREEN), lamp(0.11, -0.06, REDL), T(0, -0.11, 0.02, "MASTER POWER", LIGHT)],
                        density=1.9),
        "+z": box_paint([edgebolts()])})
    tube(n, [(-0.56, 0.72, 2.38), (-0.62, floor_y(2.45), 2.45)], 0.022, WHITEP)
    end = v3((-0.54, 0.85, 2.35)) + m @ v3((-0.153, 0.03, 0.02))
    tube(n, [end, (-0.86, 0.95, 2.39), (-1.028, 0.98, 2.43)], 0.014, BLACKP)

    asm("periscopes")
    # periscopes ahead of the hatch
    for x, yaw, w in ((0.0, 0, 0.19), (0.245, 24, 0.15), (-0.245, -24, 0.15)):
        z = 2.30 - abs(x) * 0.2
        m = rot(yaw, 0, 0)
        box(n, (x, 1.222, z), (w, 0.088, 0.10), box_paint([corners(0.012, 0.004)]), r=m, ch=0.012,
            faces={"-z": box_paint([R(0, 0.004, w - 0.025, 0.062, RUBBER), ["glass", 0, 0.004, w - 0.055, 0.04]], density=2.0)})
        c = v3((x, 1.17, z)) + m @ v3((0, 0, -0.055))
        box(n, c, (w - 0.01, 0.016, 0.035), BLACKP, r=m, ch=0.005)
    box(n, (0, 1.205, 2.35), (0.04, 0.07, 0.04), DSTEELP)
    box(n, (0, 1.145, 2.34), (0.11, 0.075, 0.08), box_paint(), ch=0.012,
        faces={"-z": box_paint([R(0, 0.012, 0.08, 0.026, YELLOW), T(0, 0.012, 0.022, "NV"), knob(0, -0.02, 0.01)], density=2.4)})

    asm("air_duct")
    # air duct (starboard) with flow arrow and corrugated hose
    cyl(n, (-0.80, 0.665, 1.30), (-0.80, 0.665, 2.04), 0.145, paint(OLIVE, "paint", density=0.9),
        n=16, axial=True, front=(0.8, 0.6, 0),
        cap0=paint(OLIVE, d=[["ring", 0, 0, 0.11, 0.012, list(DSTEEL)], bolts([(0.12 * math.cos(a), 0.12 * math.sin(a)) for a in np.linspace(0, 6.28, 7)[:-1]])]),
        cap1=paint(OLIVE, d=[["ring", 0, 0, 0.11, 0.012, list(DSTEEL)]]))
    flat = 0.145 * math.cos(math.pi / 10)
    stencil(n, (-0.80 + 0.145 * 0.86, 0.665 + 0.145 * 0.52, 1.66), (0.86, 0.52, 0), 0.26, 0.072, "FLOW  \u2192", OLIVE)
    for z in (1.40, 1.93):
        cyl(n, (-0.80, 0.665, z), (-0.80, 0.665, z + 0.035), 0.154, DSTEELP, n=16, caps=False)
        box(n, (-0.80, 0.445, z + 0.018), (0.2, 0.15, 0.03), DSTEELP)
    tube(n, [(-0.82, 0.66, 2.03), (-0.84, 0.66, 2.18), (-0.88, 0.62, 2.34), (-0.94, 0.55, 2.52), (-1.01, 0.52, 2.62)],
         0.052, paint((46, 62, 46), "rubber", [["bands", 0.026]]), n=10)

    asm("driver_extinguisher")
    # fire extinguisher (port)
    cyl(n, (0.94, floor_y(1.35) - 0.004, 1.35), (0.94, 0.88, 1.35), 0.072, paint(RED, "paint", [
        R(0, 0.02, 0.16, 0.13, LIGHT), T(0, 0.045, 0.036, "FIRE", RED), T(0, -0.005, 0.026, "CO2", INK)], density=1.3),
        n=12, front=(-1, 0, 0.3))
    cyl(n, (0.94, 0.88, 1.35), (0.94, 0.935, 1.35), 0.026, DSTEELP, n=8)
    box(n, (0.94, 0.948, 1.335), (0.045, 0.028, 0.09), BLACKP)
    box(n, (0.94, 0.944, 1.393), (0.02, 0.02, 0.035), REDP)
    for y in (0.52, 0.78):
        cyl(n, (0.94, y, 1.35), (0.94, y + 0.03, 1.35), 0.08, DSTEELP, n=12, caps=False)

    asm("console")
    # port console with levers
    box(n, (0.79, 0.60, 1.82), (0.27, 0.22, 0.50), box_paint(), ch=0.018, faces={
        "+y": box_paint([R(-0.05, 0.1, 0.035, 0.17, RUBBER), R(0.04, 0.1, 0.035, 0.17, RUBBER),
                         sticker(0, -0.1, 0.23, 0.15, "CAUTION", "BRAKE"), corners(0.022)], density=1.4),
        "-x": box_paint([T(0, 0.04, 0.04, "NIGHT PERISCOPE"), keys(0, -0.045, 0.28, 0.045, 1, 5), corners(0.022)], density=1.3),
        "-z": box_paint([knob(-0.06, 0, 0.024), knob(0.05, 0, 0.018), corners(0.02)])})
    box(n, (0.80, 0.43, 1.80), (0.2, 0.13, 0.36), DSTEELP, ch=0.008)
    for x, z, tip in ((0.75, 1.70, (0.71, 0.87, 1.63)), (0.84, 1.74, (0.86, 0.85, 1.66))):
        tube(n, [(x, 0.70, z), tip], 0.012, STEELP)
        cyl(n, tip, (tip[0], tip[1] + 0.055, tip[2] - 0.012), 0.024, REDP, n=8, r1=0.018)
    for y, r, c in ((0.50, 0.012, STEEL), (0.545, 0.009, RUBBER), (0.585, 0.009, YELLOW)):
        tube(n, [(1.026, y, 1.47), (0.99, y, 1.51), (0.99, y, 2.08), (0.99, y + 0.11, 2.35), (0.99, y + 0.21, 2.88),
                 (1.026, y + 0.23, 2.92)], r, paint(c, "metal"))
    asm("intercom")
    # intercom and stowage
    box(n, (0.975, 1.07, 1.98), (0.085, 0.15, 0.19), paint(DSTEEL, "metal"), ch=0.012, faces={
        "-x": paint(DSTEEL, "metal", [knob(-0.045, 0.025, 0.02), knob(0.035, 0.025, 0.014), lamp(0.0, -0.018, GREEN, 0.006),
                                      T(0, -0.046, 0.024, "VIC-3", LIGHT), corners(0.012, 0.004)], density=1.8)})
    asm("tool_roll")
    box(n, (-0.963, 1.07, 1.42), (0.11, 0.24, 0.36), paint(CANVAS, "canvas"), ch=0.045, faces={
        "+x": paint(CANVAS, "canvas", [R(-0.1, 0, 0.028, 0.24, (120, 104, 72)), R(0.1, 0, 0.028, 0.24, (120, 104, 72)),
                                       T(0, -0.04, 0.03, "TOOL ROLL"), R(0, 0.05, 0.36, 0.008, (120, 104, 72))])})
    asm("hydraulics")
    box(n, (-0.982, 1.07, 2.02), (0.075, 0.2, 0.26), box_paint(), ch=0.01, faces={
        "+x": box_paint([T(0, 0.06, 0.028, "HYDRAULICS"), dial(-0.055, -0.01, 0.036, 0.6), dial(0.055, -0.01, 0.036, 0.35),
                         switch(0, -0.07), corners(0.015, 0.004)], density=1.6)})
    asm("dome_light")
    # dome light
    box(n, (-0.70, 1.304, 1.52), (0.15, 0.055, 0.10), box_paint([corners(0.012, 0.004)]), ch=0.012)
    cyl(n, (-0.70, 1.278, 1.52), (-0.70, 1.253, 1.52), 0.033, paint((70, 130, 205), "glass"), n=10, r1=0.024)

    asm("driver_guard")
    # basket guard behind the driver: framed expanded-metal screens
    gz = 1.205
    for s in (1, -1):
        x0, x1 = s * 0.31, s * 0.97
        for a, b in (((x0, 0.45), (x1, 0.45)), ((x0, 1.27), (x1, 1.27)), ((x0, 0.45), (x0, 1.27)), ((x1, 0.45), (x1, 1.27)),
                     ((x0, 0.88), (x1, 0.88))):
            tube(n, [(a[0], a[1], gz), (b[0], b[1], gz)], 0.015, WHITEP)
        quad = [(x0, 0.45, gz), (x1, 0.45, gz), (x1, 1.27, gz), (x0, 1.27, gz)]
        spec = paint((150, 148, 136), "paint", [["mesh", 0, 0, 0.7, 0.84, 0.052]], density=1.0)
        face(n, quad, spec, toward=(x0, 0.8, 5))
        face(n, quad, spec, toward=(x0, 0.8, -5))
        tube(n, [(x0, 0.45, gz), (x0, floor_y(gz) - 0.004, gz)], 0.015, WHITEP)
        tube(n, [(x1, 0.88, gz), (s * 1.026, 0.88, gz)], 0.015, WHITEP)


# driver hatch opening in the hull roof (rim outline), closed down to the lid underside
HATCH_RIM = [(-0.694, 1.348, 1.202), (-0.464, 1.327, 1.638), (-0.437, 1.334, 1.579), (-0.392, 1.342, 1.517),
             (-0.298, 1.352, 1.43), (-0.234, 1.357, 1.391), (-0.14, 1.361, 1.354), (-0.048, 1.363, 1.336),
             (0.051, 1.363, 1.336), (0.127, 1.348, 1.354), (0.187, 1.36, 1.368), (0.271, 1.355, 1.41),
             (0.333, 1.349, 1.455), (0.42, 1.338, 1.549), (0.476, 1.326, 1.652), (0.476, 1.31, 1.785),
             (0.459, 1.306, 1.821), (0.387, 1.292, 1.931), (0.29, 1.279, 2.046), (0.265, 1.277, 2.075),
             (0.159, 1.271, 2.182), (0.071, 1.269, 2.209), (-0.046, 1.269, 2.209), (-0.121, 1.271, 2.182),
             (-0.197, 1.274, 2.121), (-0.229, 1.277, 2.074), (-0.244, 1.279, 2.046), (-0.464, 1.327, 1.638)]


def coaming(n):
    asm("shell_coaming")
    ring = [p for p in HATCH_RIM[1:-1]]
    ring.sort(key=lambda p: math.atan2(p[2] - 1.76, p[0]))
    spec = paint(OFFWHITE, "paint", density=0.8, seam=True)
    isl = island(spec, (np.zeros(3), np.zeros(3)))
    run = 0.0
    for i, a in enumerate(ring):
        b = ring[(i + 1) % len(ring)]
        a, b = v3(a), v3(b)
        step = float(np.linalg.norm((b - a)[[0, 2]]))
        top_a, top_b = max(a[1] - 0.003, 1.2685), max(b[1] - 0.003, 1.2685)
        low_a, low_b = min(1.268, a[1] - 0.015), min(1.268, b[1] - 0.015)
        pts = [v3((a[0], low_a, a[2])), v3((b[0], low_b, b[2])), v3((b[0], top_b, b[2])), v3((a[0], top_a, a[2]))]
        uv = [(run, 0), (run + step, 0), (run + step, top_b - low_b), (run, top_a - low_a)]
        c = sum(pts) / 4
        if np.dot(newell(pts), v3((0, c[1], 1.76)) - c) < 0:
            pts, uv = pts[::-1], uv[::-1]
        emit(n, pts, uv, isl)
        if c[2] < 1.72:
            emit(n, pts[::-1], uv[::-1], isl, bake=False)
        run += step
    tube(n, [(p[0] * 0.985, min(1.264, p[1] - 0.015), 1.76 + (p[2] - 1.76) * 0.985) for p in ring], 0.012, BLACKP, n=6,
         closed=True)


# ------------------------------------------------------------------ turret

CMDR = (-0.465, -0.72)
CUPOLA_HOLE = 0.39


# deck edge: (degrees, radius), eased from one to the next. The turret's own floor plate lies just under the deck with a
# round opening of 0.85, so the lip is a ring just outside it; only the gun has a slot, ahead
DECK = ((50, 0.87), (68, 1.2), (128, 1.2), (146, 0.87), (410, 0.87))


def deck_r(t):
    """Inner edge of the turret deck: a circle, notched round the loader, the commander and the gunner."""
    deg = (math.degrees(t) - DECK[0][0]) % 360 + DECK[0][0]
    for (a, ra), (b, rb) in zip(DECK, DECK[1:]):
        if deg <= b:
            f = max(0.0, deg - a) / (b - a)
            return ra + (rb - ra) * f * f * (3 - 2 * f)
    return DECK[-1][1]


def turret():
    n = "interior_turret"
    basket(n)

    asm("shell_deck")
    r_of = deck_r

    # the rear corners stop where the turret underside starts to climb above the deck
    rear = [(0.97, -1.45), (1.29, -1.35), (1.37, -1.2), (1.43, -0.95), (1.49, -0.6), (1.525, -0.3)]
    outline = [(-x, z) for x, z in reversed(rear)] + rear + [(1.525, 0.95), (-1.525, 0.95)]
    ring_plate(n, (0, 0), r_of, outline, 1.505, paint((178, 174, 160), "paint", [["scuff", 60], edgebolts(0.05, 0.3)], density=0.7), up=True, n=64)
    ring_plate(n, (0, 0), r_of, outline, 1.498, white([["radial", 0, 0, 1.1, 20]], density=0.55), up=False, n=64)
    isl = island(paint(DSTEEL, "metal", seam=True), (np.zeros(3), np.zeros(3)))
    run = 0.0
    for k in range(64):
        t0, t1 = 2 * math.pi * k / 64, 2 * math.pi * (k + 1) / 64
        a = v3((r_of(t0) * math.cos(t0), 0, r_of(t0) * math.sin(t0)))
        b = v3((r_of(t1) * math.cos(t1), 0, r_of(t1) * math.sin(t1)))
        step = float(np.linalg.norm(b - a))
        pts = [a + (0, 1.47, 0), b + (0, 1.47, 0), b + (0, 1.505, 0), a + (0, 1.505, 0)]
        uv = [(run, 0), (run + step, 0), (run + step, 0.035), (run, 0.035)]
        if np.dot(newell(pts), -(a + b)) < 0:
            pts, uv = pts[::-1], uv[::-1]
        emit(n, pts, uv, isl)
        run += step

    front_bulkhead(n)
    rear_bulkhead(n)
    cupola(n)
    commander(n)
    gunner(n)
    loader(n)
    roof(n)


def basket(n):
    asm("shell_basket")
    disc(n, (0, 0.408, 0), (0, 1, 0), 0.96, paint(BASKET, "floor", [
        ["radial", 0, 0, 0.96, 8], ["ring", 0, 0, 0.9, 0.012, list(DSTEEL)], ["ring", 0, 0, 0.42, 0.01, list(DSTEEL)],
        bolts([(0.87 * math.cos(a), 0.87 * math.sin(a)) for a in np.linspace(0, 6.283, 33)[:-1]]),
        ["tread", 0.55, 0.0, 0.3, 0.55], ["tread", -0.55, 0.35, 0.34, 0.3], ["scuff", 70]], density=0.85), n=32)
    stencil(n, (0.12, 0.408, -0.35), (0, 1, 0), 0.24, 0.06, "NO STEP", BASKET, YELLOW)
    disc(n, (0, 0.388, 0), (0, -1, 0), 0.96, paint(DSTEEL, "metal", density=0.3), n=32)
    cyl(n, (0, 0.388, 0), (0, 0.44, 0), 0.96, paint(WHITE, "paint", density=0.5), n=32, caps=False)
    asm("slip_ring")
    # slip ring column
    cyl(n, (0, 0.408, 0), (0, 0.47, 0), 0.13, DSTEELP, n=16, cap1=paint(DSTEEL, "metal", [bolts([(0.095 * math.cos(a), 0.095 * math.sin(a)) for a in np.linspace(0, 6.283, 9)[:-1]])]))
    cyl(n, (0, 0.47, 0), (0, 0.56, 0), 0.055, STEELP, n=10)
    asm("basket_posts")
    posts = [(0.683, 0.587), (-0.866, 0.246), (0.898, -0.061), (-0.899, 0.034)]
    for x, z in posts:
        tube(n, [(x, 0.404, z), (x, 1.459, z)], 0.022, WHITEP, n=8)
        cyl(n, (x, 0.408, z), (x, 0.435, z), 0.045, STEELP, n=8)
    asm("knee_guards")
    # perforated knee guards round the starboard side and the rear
    for a0, a1 in ((148, 176), (182, 210), (240, 266)):
        pts = arc((0, 0, 0), 0.935, a0, a1, 3)
        isl = island(paint(WHITE, "paint", [["slots", 0, 0, 0.4, 0.3, 5]]), (np.zeros(3), np.zeros(3)))
        run = 0.0
        isl2 = island(paint(OFFWHITE, "paint", [["slots", 0, 0, 0.4, 0.3, 5]]), (np.zeros(3), np.zeros(3)))
        for i in range(3):
            a, b = pts[i], pts[i + 1]
            step = float(np.linalg.norm(b - a))
            for which, y0, y1, out in ((isl, 0.405, 0.85, False), (isl2, 0.405, 0.85, True)):
                q = [a + (0, y0, 0), b + (0, y0, 0), b + (0, y1, 0), a + (0, y1, 0)]
                uv = [(run, y0), (run + step, y0), (run + step, y1), (run, y1)]
                if (np.dot(newell(q), a + b) < 0) == out:
                    q, uv = q[::-1], uv[::-1]
                if not out:
                    uv = [(-u, v) for u, v in uv]
                emit(n, q, uv, which)
            run += step
        tube(n, [p + (0, 0.85, 0) for p in pts], 0.016, WHITEP)
        tube(n, [p + (0, 0.42, 0) for p in pts], 0.014, WHITEP)


def front_bulkhead(n):
    z = 0.95
    toward = (0, 1.8, -5)

    asm("shell_front")
    def plate(pts, d, density=0.9):
        face(n, [(x, y, z) for x, y in pts], white(d, density=density), toward=toward)

    plate([(0.30, 1.505), (1.525, 1.505), (1.525, 1.62), (1.30, 2.03), (1.13, 2.158), (0.30, 2.168)],
          [panel(0.12, -0.08, 0.5, 0.34), bolts([(x, y) for x in (-0.54, -0.26, 0.02, 0.3) for y in (-0.29, 0.27)]),
           R(-0.3, -0.17, 0.2, 0.014, DSTEEL)])
    plate([(-0.385, 1.505), (-1.545, 1.505), (-1.545, 1.64), (-1.34, 2.03), (-1.17, 2.155), (-0.385, 2.168)],
          [panel(-0.1, -0.05, 0.5, 0.34), edgebolts(0.05, 0.22), R(0.2, -0.25, 0.35, 0.014, DSTEEL)])
    plate([(-0.385, 2.108), (0.30, 2.108), (0.30, 2.168), (-0.385, 2.168)], [])
    asm("mantlet")
    # gun aperture: dark recess behind the bulkhead
    dark = paint((44, 46, 42), "metal", density=0.45)
    zb = 1.13
    face(n, [(-0.385, 1.47, zb), (0.30, 1.47, zb), (0.30, 2.108, zb), (-0.385, 2.108, zb)], dark, toward=(0, 1.8, -5))
    for x, tx in ((-0.385, 5), (0.30, -5)):
        face(n, [(x, 1.47, z), (x, 1.47, zb), (x, 2.108, zb), (x, 2.108, z)], dark, toward=(tx, 1.8, 1.04))
    for y, ty in ((1.47, 5), (2.108, -5)):
        face(n, [(-0.385, y, z), (0.30, y, z), (0.30, y, zb), (-0.385, y, zb)], dark, toward=(0, ty, 1.04))
    tube(n, [(-0.385, 1.47, 0.945), (-0.385, 2.108, 0.945), (0.30, 2.108, 0.945), (0.30, 1.47, 0.945)], 0.012, STEELP)
    asm("gun_safety")
    # loader's main gun safety
    box(n, (0.50, 1.93, 0.90), (0.23, 0.18, 0.09), box_paint(), ch=0.014, faces={
        "-z": box_paint([T(0, 0.062, 0.026, "MAIN GUN"), T(-0.055, -0.058, 0.022, "SAFE"), T(0.055, -0.058, 0.022, "ARMED"),
                         R(0, -0.004, 0.17, 0.06, RUBBER), lamp(-0.07, -0.004, GREEN, 0.012), lamp(0.07, -0.004, REDL, 0.012),
                         corners(0.012, 0.004)], density=1.8)})
    box(n, (0.50, 1.93, 0.84), (0.028, 0.045, 0.05), REDP, r=rot(0, 0, 30), ch=0.008)
    asm("tnb")
    box(n, (0.84, 1.72, 0.90), (0.28, 0.22, 0.09), box_paint(), ch=0.014, faces={
        "-z": box_paint([T(0, 0.075, 0.025, "TNB"), keys(-0.05, -0.012, 0.13, 0.09, 2, 4), knob(0.085, 0.022),
                         switch(0.085, -0.04), lamp(0.045, -0.075, GREEN), lamp(0.1, -0.075, AMBER), corners(0.015, 0.004)], density=1.6)})
    asm("front_cables")
    tube(n, [(0.335, 1.575, 0.94), (1.06, 1.575, 0.94), (1.20, 1.60, 0.955)], 0.012, BLACKP)
    tube(n, [(0.31, 2.085, 0.94), (0.66, 2.085, 0.94), (0.84, 2.04, 0.94), (1.10, 2.04, 0.955)], 0.012, BLACKP)


def rear_bulkhead(n):
    z = -1.45
    toward = (0, 1.8, 5)

    def plate(pts, d, density=0.9):
        face(n, [(x, y, z) for x, y in pts], white(d, density=density), toward=toward)

    asm("shell_rear")
    plate([(0.62, 1.505), (1.525, 1.505), (1.525, 1.62), (1.34, 2.03), (1.18, 2.20), (1.0, 2.235), (0.62, 2.235)],
          [edgebolts(0.04, 0.2), panel(0.1, -0.12, 0.4, 0.26)])
    plate([(-0.62, 1.505), (-1.545, 1.505), (-1.545, 1.62), (-1.36, 2.03), (-1.19, 2.20), (-1.0, 2.235), (-0.62, 2.235)],
          [edgebolts(0.04, 0.2)])
    plate([(-0.62, 2.125), (0.62, 2.125), (0.62, 2.235), (-0.62, 2.235)],
          [T(0.33, 0.0, 0.03, "READY RACK"), T(-0.33, 0.0, 0.03, "SEMI-READY"), edgebolts(0.015, 0.3, 0.005)], 1.3)
    plate([(-0.62, 1.505), (0.62, 1.505), (0.62, 1.558), (-0.62, 1.558)], [["stripes", 0.33, 0, 0.56, 0.028, list(YELLOW), list(INK)]], 2.4)
    plate([(-0.045, 1.558), (0.045, 1.558), (0.045, 2.125), (-0.045, 2.125)], [bolts([(0, y) for y in (-0.25, -0.08, 0.09, 0.26)])])
    asm("blast_door")
    # closed door (starboard)
    box(n, (-0.333, 1.842, -1.438), (0.572, 0.562, 0.03), box_paint(), ch=0.01, skip=("-z",), faces={
        "+z": box_paint([panel(0, 0, 0.5, 0.49), corners(0.028), T(0, 0.17, 0.045, "BLAST DOOR"),
                         R(0.18, -0.04, 0.045, 0.17, DSTEEL, o=1),
                         R(0.18, -0.04, 0.016, 0.12, RUBBER), T(-0.1, -0.14, 0.03, "HEAT / SABOT")], density=1.25)})
    asm("door_rails")
    # rails
    for y in (1.552, 2.132):
        tube(n, [(-0.66, y, -1.452), (-0.64, y, -1.428), (0.94, y, -1.428), (0.96, y, -1.452)], 0.012, STEELP, n=6)
    asm("danger_sign")
    # open door slid into its pocket, danger plate beside the opening
    box(n, (0.645, 1.842, -1.43), (0.05, 0.56, 0.035), box_paint([bolts([(0, 0.2), (0, -0.2)])]), ch=0.008)
    box(n, (0.86, 1.89, -1.438), (0.30, 0.20, 0.016), paint(LIGHT, "paint"), skip=("-z",), faces={
        "+z": paint(LIGHT, "paint", [["danger", 0, 0, 0.28, 0.18]], density=2.0)})
    box(n, (0.69, 1.65, -1.425), (0.055, 0.055, 0.045), DSTEELP, ch=0.008)
    cyl(n, (0.69, 1.65, -1.41), (0.69, 1.65, -1.385), 0.017, REDP, n=8)

    asm("ammo_rack")
    # ready rack recess behind the open door
    zb = -1.80
    dark = paint((52, 54, 50), "metal", density=0.45)
    face(n, [(0.045, 1.558, zb), (0.62, 1.558, zb), (0.62, 2.125, zb), (0.045, 2.125, zb)], dark, toward=toward)
    for x, tx in ((0.045, 5), (0.62, -5)):
        face(n, [(x, 1.558, zb), (x, 1.558, z), (x, 2.125, z), (x, 2.125, zb)], dark, toward=(tx, 1.8, -1.6))
    for y, ty in ((1.558, 5), (2.125, -5)):
        face(n, [(0.045, y, zb), (0.62, y, zb), (0.62, y, z), (0.045, y, z)], dark, toward=(0.3, ty, -1.6))
    loads = ["M829A4", "M829A4", "M830A1", "M829A4", None, "M1147", "M830A1", "M829A4", "M1147"]
    k = 0
    for row, y in enumerate((1.653, 1.842, 2.031)):
        for col, x in enumerate((0.141, 0.3325, 0.524)):
            kind = loads[k]
            k += 1
            rack = paint((126, 128, 118), "metal", density=0.7)
            cyl(n, (x, y, -1.79), (x, y, -1.462), 0.091, rack, n=14, caps=False)
            disc(n, (x, y, -1.461), (0, 0, 1), 0.094, rack, n=14, r_in=0.079)
            if kind is None:
                cyl(n, (x, y, -1.79), (x, y, -1.462), 0.079, paint((34, 35, 32), "metal", density=0.35), n=14, caps=False, inward=True)
                disc(n, (x, y, -1.785), (0, 0, 1), 0.079, paint((24, 25, 23), "metal", density=0.3), n=14)
                continue
            top = {"M829A4": "SABOT", "M830A1": "HEAT", "M1147": "AMP"}[kind]
            band = {"M829A4": (225, 222, 205), "M830A1": (30, 28, 26), "M1147": YELLOW}[kind]
            cyl(n, (x, y, -1.56), (x, y, -1.455), 0.074, paint(CASE, "metal", density=0.6), n=14,
                cap1=paint(CASE, "metal", [["shell", 0, 0, 0.074, top, list(band)]], density=2.1), cap0=False)
            box(n, (x, y + 0.083, -1.449), (0.032, 0.016, 0.018), DSTEELP, ch=0.004)

    # canvas stowage bag and binocular shelf (commander)
    asm("brass_bag")
    box(n, (-0.86, 1.70, -1.391), (0.34, 0.27, 0.12), paint(CANVAS, "canvas"), ch=0.052, faces={
        "+z": paint(CANVAS, "canvas", [R(0, 0.07, 0.34, 0.012, (122, 105, 72)), R(-0.09, 0, 0.028, 0.27, (122, 105, 72)),
                                       R(0.09, 0, 0.028, 0.27, (122, 105, 72)), T(0, -0.055, 0.034, "BRASS BAG")])})
    asm("binoculars")
    box(n, (-0.89, 2.01, -1.41), (0.40, 0.065, 0.08), box_paint(), ch=0.008, faces={
        "+z": box_paint([T(0, 0, 0.026, "BINOCULARS"), corners(0.012, 0.004)], density=1.7)})
    box(n, (-0.84, 2.06, -1.42), (0.15, 0.055, 0.06), BLACKP, ch=0.018)


def cupola(n):
    cx, cz = CMDR
    c = v3((cx, 0, cz))
    asm("cupola")
    # collar under the roof
    disc(n, (cx, 2.206, cz), (0, -1, 0), 0.455, white([["radial", 0, 0, 0.46, 16],
         bolts([(0.425 * math.cos(a), 0.425 * math.sin(a)) for a in np.linspace(0, 6.283, 17)[:-1]], 0.006)], density=1.1), n=32, r_in=0.372)
    cyl(n, (cx, 2.206, cz), (cx, 2.237, cz), 0.455, WHITEP, n=32, caps=False)
    cyl(n, (cx, 2.206, cz), (cx, 2.272, cz), 0.372, paint(OFFWHITE, "paint", density=0.8), n=32, caps=False, inward=True)
    cyl(n, (cx, 2.272, cz), (cx, 2.395, cz), 0.43, paint(OFFWHITE, "paint", density=0.7), n=32, caps=False, inward=True)
    disc(n, (cx, 2.272, cz), (0, 1, 0), 0.43, paint(OFFWHITE, "paint", density=0.5), n=32, r_in=0.372)
    # eight vision blocks
    for k in range(8):
        a = math.radians(90 + 45 * k)
        out = v3((math.cos(a), 0, math.sin(a)))
        side = np.cross((0, 1, 0), -out)
        m = np.column_stack([side, (0, 1, 0), -out])
        p = c + out * 0.392 + (0, 2.327, 0)
        box(n, p, (0.248, 0.104, 0.052), BLACKP, r=m, ch=0.012, skip=("-z",), faces={
            "+z": paint(RUBBER, "rubber", [["glass", 0, 0, 0.19, 0.062], bolts([(-0.11, 0), (0.11, 0)], 0.005)], density=1.8)})
        box(n, c + out * 0.372 + (0, 2.272, 0), (0.18, 0.017, 0.028), paint(DSTEEL, "metal"), r=m, ch=0.005)
        b = a + math.radians(22.5)
        o2 = v3((math.cos(b), 0, math.sin(b)))
        m2 = np.column_stack([np.cross((0, 1, 0), -o2), (0, 1, 0), -o2])
        box(n, c + o2 * 0.385 + (0, 2.333, 0), (0.042, 0.125, 0.042), WHITEP, r=m2, ch=0.009)
    disc(n, (cx, 2.388, cz), (0, -1, 0), 0.43, white([["radial", 0, 0, 0.43, 8],
         bolts([(0.332 * math.cos(a), 0.332 * math.sin(a)) for a in np.linspace(0.39, 6.673, 9)[:-1]], 0.007)], density=1.0), n=32, r_in=0.302)
    cyl(n, (cx, 2.388, cz), (cx, 2.485, cz), 0.302, paint(OFFWHITE, "paint", density=0.8), n=32, caps=False, inward=True)
    tube(n, arc((cx, 2.386, cz), 0.303, 0, 360, 28)[:-1], 0.011, BLACKP, n=6, closed=True)
    tube(n, [(cx + 0.27, 2.215, cz + 0.255)] + arc((cx, 2.19, cz), 0.372, 50, 130, 8) + [(cx - 0.27, 2.215, cz + 0.255)], 0.009, BLACKP)


def seat(n, x, top, z, width, back_top):
    """Padded seat on a pedestal from the basket floor; back rest at the rear."""
    box(n, (x, top - 0.045, z), (width, 0.09, 0.37), VINYLP, faces={"+y": vinyl(7)}, ch=0.032)
    box(n, (x, top - 0.10, z), (width + 0.025, 0.022, 0.39), box_paint([corners(0.02, 0.005)]), ch=0.006)
    zb = z - 0.225
    box(n, (x, (top + back_top) / 2 + 0.03, zb - 0.025), (width - 0.04, back_top - top - 0.06, 0.075), VINYLP,
        faces={"+z": paint(VINYL, "vinyl", [["ribs", 7, "u"], R(0, 0, width - 0.09, back_top - top - 0.11, (62, 56, 50), o=0, hollow=1)])},
        r=rot(0, -5, 0), ch=0.03)
    for s in (1, -1):
        xr = x + s * (width / 2 - 0.024)
        tube(n, [(xr, top - 0.105, z + 0.16), (xr, top - 0.105, zb - 0.012), (xr, back_top - 0.07, zb - 0.03)], 0.016, WHITEP)
    cyl(n, (x, 0.408, z), (x, 0.53, z), 0.085, box_paint(), n=12, r1=0.062)
    cyl(n, (x, 0.53, z), (x, top - 0.11, z), 0.044, STEELP, n=10)
    box(n, (x, top - 0.135, z), (0.16, 0.05, 0.2), box_paint(), ch=0.012)
    tube(n, [(x + width / 2 - 0.04, top - 0.12, z + 0.1), (x + width / 2 + 0.035, top - 0.17, z + 0.17)], 0.009, STEELP)
    box(n, (x + width / 2 + 0.04, top - 0.175, z + 0.178), (0.03, 0.03, 0.045), REDP, ch=0.01)


def commander(n):
    asm("cdr_seat")
    seat(n, -0.475, 1.105, -0.69, 0.37, 1.43)
    tube(n, [(-0.475, 0.50, -0.69), (-0.62, 0.70, -0.47), (-0.33, 0.70, -0.47), (-0.475, 0.50, -0.69)], 0.016, STEELP)

    asm("radios")
    # radio stack on the starboard wall
    for y, h, name in ((1.625, 0.23, "SINCGARS"), (1.86, 0.20, "AM-7239")):
        x = -1.235 if y < 1.8 else -1.215
        box(n, (x, y, -1.03), (0.22, h, 0.40), paint((72, 76, 56), "paint"), ch=0.016, faces={
            "+x": paint((66, 70, 52), "paint", [R(-0.075, 0.035, 0.15, 0.062, (24, 40, 24), o=1),
                        T(-0.075, 0.035, 0.026, "FH 30.000" if y < 1.8 else "PWR ON", GREEN), knob(0.045, 0.036, 0.022),
                        knob(0.125, 0.036, 0.022), keys(-0.055, -0.042, 0.2, 0.05, 2, 6), switch(0.115, -0.042),
                        T(0, h / 2 - 0.022, 0.019, name, LIGHT), corners(0.016, 0.006)], density=1.6)})
    for z in (-1.215, -0.825):
        tube(n, [(-1.115, 1.503, z), (-1.115, 1.975, z), (-wall_x(1.975, -1) - 0.008, 1.975, z)], 0.012, WHITEP)
    tube(n, [(-1.115, 1.975, -1.215), (-1.115, 1.975, -0.825)], 0.012, WHITEP)

    asm("cdr_panel")
    box(n, (-1.255, 1.70, -0.50), (0.16, 0.30, 0.34), box_paint(), ch=0.016, faces={
        "+x": box_paint([T(0, 0.12, 0.025, "CDR PANEL"), switch(-0.11, 0.06), switch(-0.055, 0.06), switch(0.0, 0.06),
                         switch(0.055, 0.06), switch(0.11, 0.06), lamp(-0.11, 0.015, GREEN), lamp(-0.055, 0.015, GREEN),
                         lamp(0.0, 0.015, AMBER), lamp(0.055, 0.015, GREEN), lamp(0.11, 0.015, REDL),
                         keys(-0.055, -0.052, 0.15, 0.07, 2, 4), knob(0.085, -0.052, 0.027),
                         T(0, -0.118, 0.02, "CITV"), corners(0.014, 0.005)], density=1.6)})
    asm("cal50")
    box(n, (-1.12, 1.586, -0.175), (0.22, 0.165, 0.30), paint(OFFWHITE), ch=0.012, faces={
        "+x": box_paint([T(0, 0.0, 0.038, "CAL .50 AMMO"), corners(0.016, 0.005)], density=1.7),
        "+y": paint((54, 56, 52), "metal", [["belt", 0, 0, 0.24, 0.12]], density=1.3),
        "-z": box_paint([T(0, 0, 0.026, "100 RDS"), corners(0.016, 0.005)], density=1.4)})

    asm("overhead")
    # overhead switch panel
    box(n, (-0.99, 2.177, -0.26), (0.28, 0.082, 0.17), paint(DSTEEL, "metal"), r=rot(48, 0, 0), ch=0.013, faces={
        "-y": paint(DSTEEL, "metal", [R(-0.085, 0.015, 0.03, 0.045, AMBER, o=1), R(-0.04, 0.015, 0.03, 0.045, GREEN, o=1),
                    R(0.005, 0.015, 0.03, 0.045, LIGHT, o=1), R(0.05, 0.015, 0.03, 0.045, GREEN, o=1), knob(0.1, 0.012, 0.021),
                    switch(-0.08, -0.045), switch(-0.025, -0.045), switch(0.03, -0.045), switch(0.085, -0.045)], density=1.7),
        "+x": paint(DSTEEL, "metal", [T(0, 0, 0.02, "CWS", LIGHT)], density=1.5),
        "-z": paint(DSTEEL, "metal", [lamp(-0.09, 0, REDL, 0.012), lamp(-0.05, 0, GREEN, 0.012), T(0.045, 0, 0.026, "SMOKE", LIGHT)], density=1.6)})
    for dx in (-0.05, 0.05):
        tube(n, [(-0.99 + dx, 2.20, -0.26 - dx * 0.5), (-0.99 + dx, 2.245, -0.26 - dx * 0.5)], 0.011, STEELP)

    # CITV hand control where the right hand falls
    asm("citv")
    box(n, (-0.795, 1.405, -0.15), (0.11, 0.075, 0.11), box_paint(), r=rot(-20, 0, 0),
        faces={"+y": box_paint([lamp(-0.028, 0.026, REDL), knob(0.022, -0.016, 0.016)], density=1.5)})
    tube(n, [(-0.782, 1.437, -0.16), (-0.766, 1.527, -0.165)], 0.025, BLACKP, n=8)
    box(n, (-0.763, 1.547, -0.167), (0.054, 0.05, 0.056), BLACKP)
    box(n, (-0.744, 1.567, -0.185), (0.018, 0.018, 0.018), REDP)
    tube(n, [(-0.825, 1.405, -0.14), (-0.897, 1.405, 0.034)], 0.018, WHITEP, n=8)


def gunner(n):
    asm("gnr_seat")
    seat(n, -0.555, 0.99, 0.355, 0.36, 1.50)
    tube(n, [(-0.555, 0.50, 0.355), (-0.71, 0.66, 0.66), (-0.41, 0.66, 0.66), (-0.555, 0.50, 0.355)], 0.016, STEELP)

    asm("gps")
    # gunner's primary sight: head from the roof, eyepiece with brow pad
    box(n, (-0.775, 2.03, 0.853), (0.25, 0.245, 0.27), box_paint(), ch=0.022, faces={
        "-z": box_paint([corners(0.018, 0.005), T(0.02, 0.085, 0.024, "GPS"), knob(-0.075, -0.075, 0.018), switch(-0.075, 0.07)], density=1.5),
        "+x": box_paint([corners(0.02, 0.005), T(0, 0.045, 0.024, "SIGHT"), panel(0, -0.045, 0.2, 0.09)], density=1.4)})
    box(n, (-0.775, 2.157, 0.868), (0.17, 0.03, 0.15), STEELP)
    cyl(n, (-0.715, 1.985, 0.722), (-0.715, 1.985, 0.672), 0.047, paint(DSTEEL, "metal", [["bands", 0.016]]), n=14,
        cap1=paint(DSTEEL, "metal", [["ring", 0, 0, 0.034, 0.006, list(RUBBER)]]))
    disc(n, (-0.715, 1.985, 0.671), (0, 0, -1), 0.027, paint((40, 90, 96), "glass", [["glint"]], density=2.0), n=14)
    pad = [(-0.715 + 0.064 * math.cos(a), 1.985 + 0.06 * math.sin(a), 0.668) for a in np.linspace(math.radians(-55), math.radians(235), 9)]
    tube(n, pad, 0.0195, BLACKP, n=8)
    box(n, (-0.715, 2.068, 0.672), (0.14, 0.04, 0.05), BLACKP)
    asm("telescope")
    # auxiliary telescope beside the gun
    cyl(n, (-0.445, 2.035, 0.953), (-0.445, 2.035, 0.745), 0.031, WHITEP, n=10)
    box(n, (-0.445, 2.035, 0.785), (0.08, 0.078, 0.075), box_paint([corners(0.01, 0.004)]), ch=0.012)
    cyl(n, (-0.445, 2.035, 0.745), (-0.445, 2.035, 0.69), 0.025, BLACKP, n=10, r1=0.032)
    disc(n, (-0.445, 2.035, 0.689), (0, 0, -1), 0.021, paint((46, 70, 104), "glass", [["glint"]], density=2.0), n=10)

    # computer control panel below the sights
    asm("computer")
    box(n, (-0.79, 1.775, 0.862), (0.30, 0.245, 0.18), box_paint(), ch=0.016, faces={
        "-z": box_paint([R(0.0, 0.0, 0.265, 0.21, (170, 164, 146), o=1), R(0.055, 0.058, 0.12, 0.052, (42, 26, 8), o=1),
                         T(0.055, 0.058, 0.028, "R 1860", AMBER), lamp(-0.1, 0.07, GREEN, 0.011), lamp(-0.065, 0.07, GREEN, 0.011),
                         lamp(-0.03, 0.07, AMBER, 0.011), switch(-0.1, 0.02), switch(-0.055, 0.02), switch(-0.01, 0.02),
                         knob(0.045, -0.005, 0.021), knob(0.105, -0.005, 0.021), keys(-0.055, -0.06, 0.12, 0.062, 2, 4),
                         sticker(0.07, -0.06, 0.105, 0.085, "LASER", "EYES"), corners(0.01, 0.005)], density=1.8),
        "+x": box_paint([["vents", 0, 0, 0.13, 0.14, 6], corners(0.015, 0.005)])})
    asm("lrf")
    box(n, (-1.095, 1.673, 0.80), (0.19, 0.34, 0.30), box_paint(), ch=0.018, faces={
        "-z": box_paint([sticker(0, 0.068, 0.17, 0.12, "CAUTION", "LASER"), knob(-0.04, -0.045, 0.019),
                         knob(0.04, -0.045, 0.019), R(0, -0.12, 0.13, 0.035, LIGHT, o=1), T(0, -0.12, 0.024, "CODE B"),
                         corners(0.014, 0.005)], density=1.7),
        "+x": box_paint([edgebolts(0.02, 0.09, 0.005), T(0, 0.08, 0.024, "LRF"), panel(0, -0.05, 0.22, 0.14)], density=1.3)})
    cyl(n, (-1.062, 1.84, 0.80), (-1.062, roof_y(0.80) - 0.006, 0.80), 0.045, WHITEP, n=10, cap1=False)
    cyl(n, (-1.062, 1.93, 0.80), (-1.062, 2.0, 0.80), 0.048, REDP, n=10, caps=False)
    tube(n, [(-1.15, 1.80, 0.90), (-1.17, 1.9, 0.94), (-1.10, 2.10, 0.955)], 0.011, BLACKP)

    asm("handles")
    # power control handles on their column
    box(n, (-0.545, 1.505, 0.715), (0.15, 0.095, 0.13), box_paint(), ch=0.016, faces={
        "-z": box_paint([R(0, 0, 0.09, 0.03, DSTEEL, o=1), corners(0.012, 0.004)], density=1.8)})
    tube(n, [(-0.545, 1.50, 0.76), (-0.545, 1.49, 0.87), (-0.545, 1.53, 0.95)], 0.032, WHITEP, n=8)
    tube(n, [(-0.645, 1.515, 0.68), (-0.445, 1.515, 0.68)], 0.022, DSTEELP, n=8)
    for s in (1, -1):
        x = -0.545 + s * 0.108
        tube(n, [(x, 1.50, 0.675), (x + s * 0.008, 1.565, 0.655), (x + s * 0.012, 1.625, 0.648)], 0.025, paint(RUBBER, "rubber", [["bands", 0.017]]), n=8)
        box(n, (x + s * 0.004, 1.652, 0.653), (0.072, 0.052, 0.075), BLACKP, r=rot(s * 12, 0, -s * 12), ch=0.02)
        box(n, (x - s * 0.012, 1.668, 0.612), (0.02, 0.018, 0.015), REDP, ch=0.004)
        box(n, (x - s * 0.003, 1.575, 0.628), (0.017, 0.045, 0.018), REDP if s > 0 else STEELP, ch=0.005)

    asm("handwheels")
    # hand wheels: traverse (starboard) and elevation (by the breech)
    for c, r, tip in (((-0.82, 1.335, 0.79), 0.075, RED), ((-0.25, 1.33, 0.87), 0.058, RUBBER)):
        c = v3(c)
        tube(n, arc(c, r, 0, 360, 18, (1, 0, 0), (0, 1, 0))[:-1], 0.011, BLACKP, n=6, closed=True)
        for a in (30, 150, 270):
            tube(n, [c, c + (r * math.cos(math.radians(a)), r * math.sin(math.radians(a)), 0)], 0.008, STEELP, n=5)
        cyl(n, c + (0, 0, -0.015), c + (0, 0, 0.05), 0.028, DSTEELP, n=8)
        # the elevation wheel's column steps round the gun aperture
        x = min(c[0], -0.43)
        tube(n, [c + (0, 0, 0.04), (x, 1.41, 0.9), (x, 1.447, 0.925)], 0.021, WHITEP, n=7)
        cyl(n, c + (r * 0.87, r * 0.5, 0.0), c + (r * 0.87, r * 0.5, -0.055), 0.016, paint(tip, "rubber"), n=8)
    tube(n, [(-0.915, 1.54, 0.785), (-0.875, 1.59, 0.69), (-0.845, 1.615, 0.645)], 0.011, REDP)
    box(n, (-0.84, 1.62, 0.64), (0.032, 0.032, 0.044), REDP)
    box(n, (-0.915, 1.535, 0.835), (0.09, 0.065, 0.11), box_paint([corners(0.01, 0.004)]))
    # coax feed box on the bulkhead
    asm("coax_box")
    box(n, (-0.69, 1.57, 0.897), (0.19, 0.13, 0.10), OLIVEP, ch=0.012, faces={
        "-z": paint(OLIVE, "paint", [T(0, 0.025, 0.03, "7.62 MM", LIGHT), T(0, -0.025, 0.022, "COAX", YELLOW), corners(0.012, 0.004)], density=1.7),
        "+y": paint((54, 56, 52), "metal", [["belt", 0, 0, 0.19, 0.05]], density=1.3)})


def loader(n):
    asm("loader_seat")
    # folded seat on the port wall
    box(n, (1.297, 1.735, -0.30), (0.075, 0.34, 0.30), VINYLP, faces={"-x": vinyl(6)}, ch=0.03)
    box(n, (1.347, 1.70, -0.30), (0.025, 0.32, 0.33), box_paint(), ch=0.006)
    for z in (-0.17, -0.43):
        tube(n, [(1.342, 1.503, z), (1.342, 1.86, z), (wall_x(1.885, 1) + 0.008, 1.885, z)], 0.014, WHITEP)
    asm("loader_radios")
    # radios forward on the port wall
    for y, h, w, d, name in ((1.623, 0.24, 0.23, 0.40, "SINCGARS"), (1.862, 0.20, 0.17, 0.36, "FBCB2")):
        x = 1.205 if y < 1.8 else 1.175
        box(n, (x, y, 0.40), (w, h, d), paint((70, 74, 56), "paint"), ch=0.016, faces={
            "-x": paint((64, 68, 50), "paint", [R(0.07, 0.035, 0.15, 0.062, (24, 40, 24), o=1),
                        T(0.07, 0.035, 0.026, "SC  47.250" if y < 1.8 else "NET OK", GREEN), knob(-0.05, 0.036, 0.022),
                        knob(-0.125, 0.036, 0.018), keys(0.06, -0.045, 0.18, 0.05, 2, 6), switch(-0.105, -0.045),
                        lamp(-0.065, -0.045, GREEN), T(0, h / 2 - 0.022, 0.019, name, LIGHT), corners(0.016, 0.006)], density=1.6),
            "-z": paint((64, 68, 50), "paint", [["vents", 0, 0, w - 0.06, h - 0.08, 5], corners(0.016, 0.005)])})
    for z in (0.185, 0.615):
        tube(n, [(1.08, 1.503, z), (1.08, 1.97, z), (wall_x(1.97, 1) + 0.008, 1.97, z)], 0.012, WHITEP)
    tube(n, [(1.08, 1.97, 0.185), (1.08, 1.97, 0.615)], 0.012, WHITEP)
    tube(n, [(1.28, 1.56, 0.59), (1.28, 1.60, 0.80), (1.20, 1.75, 0.95)], 0.017, BLACKP)
    asm("loader_ics")
    # intercom control box with handset cord
    box(n, (1.255, 1.965, -0.56), (0.11, 0.14, 0.17), paint(DSTEEL, "metal"), ch=0.014, faces={
        "-x": paint(DSTEEL, "metal", [knob(0.035, 0.022, 0.022), switch(-0.045, 0.025), lamp(-0.045, -0.02, GREEN, 0.007),
                                      T(0, -0.048, 0.019, "LOADER ICS", LIGHT), corners(0.012, 0.004)], density=1.8)})
    asm("ammo_cans")
    # spare coax / loader ammunition cans on the deck
    for k, (x, z, y) in enumerate(((1.115, -1.28, 1.60), (1.29, -1.05, 1.60), (1.115, -1.05, 1.60), (1.115, -1.165, 1.787))):
        box(n, (x, y, z), (0.17, 0.19, 0.20), OLIVEP, ch=0.012, faces={
            "+z": paint(OLIVE, "paint", [T(0, 0.045, 0.028, "7.62MM", YELLOW), T(0, 0.0, 0.022, "200 RDS", YELLOW), R(0, -0.055, 0.12, 0.012, YELLOW)], density=1.5),
            "-x": paint(OLIVE, "paint", [T(0, 0.02, 0.03, "A131", YELLOW), corners(0.016, 0.004)], density=1.3),
            "+y": paint(OLIVE, "paint", [R(0, 0, 0.05, 0.13, DSTEEL, o=1)])})
    asm("loader_extinguisher")
    # fire extinguisher by the loader
    cyl(n, (1.372, 1.51, -0.82), (1.372, 1.84, -0.82), 0.062, paint(RED, "paint", [
        R(0, 0.0, 0.17, 0.13, LIGHT), T(0, 0.03, 0.028, "HALON", RED), T(0, -0.015, 0.02, "PORTABLE", INK)], density=1.4), n=12, front=(-1, 0, 0))
    cyl(n, (1.375, 1.84, -0.82), (1.375, 1.885, -0.82), 0.022, DSTEELP, n=8)
    box(n, (1.36, 1.90, -0.82), (0.07, 0.025, 0.035), BLACKP, ch=0.007)
    for y in (1.58, 1.76):
        cyl(n, (1.375, y, -0.82), (1.375, y + 0.025, -0.82), 0.069, DSTEELP, n=12, caps=False)
    # vision block spares, map case, MREs
    asm("prisms")
    box(n, (wall_x(1.80, 1) - 0.058, 1.752, -1.01), (0.12, 0.10, 0.22), box_paint(), ch=0.01, faces={
        "-x": box_paint([T(0, 0.0, 0.022, "SPARE PRISMS"), corners(0.012, 0.004)], density=1.7)})
    asm("first_aid")
    box(n, (1.02, 1.569, -0.02), (0.20, 0.13, 0.15), paint(CANVAS, "canvas"), ch=0.04, faces={
        "+y": paint(CANVAS, "canvas", [["cross", 0, 0, 0.056, 0.056]], density=1.4)})
    asm("canteens")
    for z, c in ((-0.625, OLIVE), (-0.74, OLIVE)):
        cyl(n, (-1.395, 1.505, z), (-1.395, 1.70, z), 0.052, paint(c, "canvas"), n=10)
        cyl(n, (-1.395, 1.70, z), (-1.395, 1.73, z), 0.022, BLACKP, n=8)


def roof(n):
    def handhold(a, b, drop=0.06):
        a, b = v3(a), v3(b)
        d = norm(b - a)
        tube(n, [a, a + (0, -drop, 0) + d * 0.03, b + (0, -drop, 0) - d * 0.03, b], 0.014, BLACKP, n=7)
        for p in (a, b):
            box(n, p + (0, -0.006, 0), (0.05, 0.014, 0.05), STEELP, ch=0.004)

    asm("handholds")
    handhold((0.97, 2.234, -0.30), (0.97, 2.234, -0.62), 0.065)
    handhold((-0.02, 2.222, -0.30), (-0.02, 2.222, -0.02), 0.045)
    handhold((0.20, 2.224, -1.30), (0.62, 2.224, -1.30), 0.05)
    asm("conduits")
    # conduits clipped to the roof
    for path in ([(-1.02, 2.21, -1.34), (0.0, 2.21, -1.34), (0.06, 2.21, -1.25), (0.07, 2.21, -0.30), (0.12, 2.18, 0.40), (0.14, 2.128, 0.93)],
                 [(1.08, 2.235, -1.40), (1.08, 2.17, -1.33), (1.07, 2.17, -0.10), (1.02, 2.158, 0.30), (0.90, 2.12, 0.93),
                  (0.89, 2.12, 0.955)],
                 [(-0.88, 2.236, -0.045), (-0.89, 2.19, 0.01), (-0.93, 2.147, 0.35), (-0.89, 2.126, 0.62), (-0.86, 2.146, 0.735)]):
        tube(n, path, 0.017, WHITEP, n=6)
    asm("roof_lamps")
    for x, z, y in ((0.30, -0.18, 2.218), (-0.12, -1.18, 2.213), (0.56, 0.38, 2.168)):
        box(n, (x, y, z), (0.16, 0.036, 0.10), box_paint([corners(0.012, 0.004)]), ch=0.01)
        cyl(n, (x - 0.035, y - 0.018, z), (x - 0.035, y - 0.04, z), 0.026, paint((200, 66, 44), "glass"), n=10, r1=0.018)
        cyl(n, (x + 0.038, y - 0.018, z), (x + 0.038, y - 0.036, z), 0.022, paint((214, 220, 190), "glass"), n=10, r1=0.016)
    asm("ventilator")
    box(n, (0.62, 2.145, 0.10), (0.30, 0.075, 0.20), box_paint(), ch=0.014, faces={
        "-y": box_paint([T(0, 0.055, 0.026, "VENTILATOR"), ["vents", 0, -0.025, 0.22, 0.1, 6], corners(0.015, 0.005)], density=1.3),
        "-z": box_paint([lamp(-0.08, 0, GREEN), T(0.025, 0, 0.022, "NBC")], density=1.6)})
    for z in (0.05, 0.15):
        cyl(n, (0.735, 2.178, z), (0.735, roof_y(z) + 0.001, z), 0.014, STEELP, n=6, caps=False)


# ------------------------------------------------------------------ breech (pitches with the cannon)

def breech():
    n = "interior_breech"
    y = 1.794
    olive = paint(BREECH, "paint")
    asm("breech")
    cyl(n, (0, y, 0.93), (0, y, 1.16), 0.112, paint(BREECH, "paint", density=0.7), n=16)
    cyl(n, (0, y, 0.66), (0, y, 0.95), 0.158, paint(BREECH, "paint", [["bands", 0.11]]), n=18,
        cap0=paint(BREECH, "paint", [bolts([(0.135 * math.cos(a), 0.135 * math.sin(a)) for a in np.linspace(0, 6.283, 11)[:-1]], 0.009)]))
    cyl(n, (0, y, 0.585), (0, y, 0.662), 0.128, DSTEELP, n=18)
    for s in (1, -1):
        cyl(n, (s * 0.19, y + 0.075, 0.40), (s * 0.19, y + 0.075, 0.93), 0.037, STEELP, n=10)
        cyl(n, (s * 0.19, y + 0.075, 0.57), (s * 0.19, y + 0.075, 0.62), 0.044, DSTEELP, n=10)
    # breech ring
    box(n, (0, y + 0.002, 0.43), (0.365, 0.35, 0.33), olive, ch=0.028, faces={
        "+y": paint(BREECH, "paint", [T(0, 0.045, 0.048, "M256 120MM", LIGHT), R(0, -0.045, 0.19, 0.06, ALU, o=1),
                                      T(0, -0.045, 0.022, "M256A1"), corners(0.04, 0.01)], density=1.6),
        "+x": paint(BREECH, "paint", [panel(0, 0, 0.25, 0.22), corners(0.04, 0.011), sticker(0, -0.01, 0.2, 0.125, "DANGER", "KEEP OUT", RED)], density=1.2),
        "-x": paint(BREECH, "paint", [panel(0, 0, 0.25, 0.22), corners(0.04, 0.011), T(0, -0.07, 0.03, "FIRE / SAFE", LIGHT)], density=1.2),
        "-z": paint(BREECH, "paint", [["ring", 0, 0.012, 0.115, 0.02, list(DSTEEL)], corners(0.035, 0.011)], density=1.4)})
    disc(n, (0, y + 0.014, 0.2635), (0, 0, -1), 0.096, paint((36, 36, 34), "metal", [["bore", 0.096]], density=1.6), n=20, r_in=0.0)
    cyl(n, (0, y + 0.014, 0.263), (0, y + 0.014, 0.236), 0.112, STEELP, n=20, caps=False)
    disc(n, (0, y + 0.014, 0.236), (0, 0, -1), 0.112, STEELP, n=20, r_in=0.096)
    # vertical sliding wedge, open (dropped)
    box(n, (0, y - 0.125, 0.243), (0.24, 0.105, 0.036), STEELP, ch=0.008, faces={
        "-z": paint(STEEL, "metal", [R(0, 0.03, 0.16, 0.016, DSTEEL), bolts([(-0.085, -0.015), (0.085, -0.015)], 0.01)], density=1.4)})
    for s in (1, -1):
        box(n, (s * 0.137, y - 0.02, 0.245), (0.034, 0.27, 0.03), DSTEELP, ch=0.007)
    tube(n, [(-0.18, y + 0.01, 0.45), (-0.228, y + 0.05, 0.42), (-0.252, y + 0.115, 0.34)], 0.013, STEELP, n=8)
    cyl(n, (-0.252, y + 0.11, 0.345), (-0.258, y + 0.15, 0.30), 0.024, REDP, n=8, r1=0.018)
    # recoil guard bedded on the breech ring: plate on the loader's side, open rail past the gunner and commander
    profile = [(0.30, 1.615), (0.30, 1.86), (0.02, 1.86), (-0.35, 1.685), (-0.35, 1.615)]
    slots = paint(GUARD, "paint", [["slots", 0.02, -0.02, 0.4, 0.12, 4], edgebolts(0.025, 0.2, 0.008)], density=1.1)
    extrude(n, profile, 0.178, 0.204, paint(GUARD, "paint", density=0.8), faces={"+x": slots, "-x": slots})
    tube(n, [(0.191, 1.872, 0.28), (0.191, 1.872, 0.02), (0.191, 1.697, -0.362), (0.191, 1.625, -0.362)], 0.016, WHITEP, n=8)
    tube(n, [(-0.185, 1.80, 0.28), (-0.185, 1.80, -0.05), (-0.185, 1.70, -0.178), (-0.185, 1.625, -0.178)], 0.015, WHITEP, n=8)
    tube(n, [(-0.192, 1.625, -0.178), (-0.192, 1.625, 0.28)], 0.015, WHITEP, n=8)
    box(n, (0, 1.625, 0.05), (0.37, 0.022, 0.44), paint(DSTEEL, "metal"), faces={
        "+y": paint(DSTEEL, "metal", [["ribs", 4, "u"], ["scuff", 8]])})
    box(n, (0.095, 1.63, -0.262), (0.19, 0.022, 0.19), paint(DSTEEL, "metal"))
    box(n, (0.10, 1.665, -0.355), (0.19, 0.07, 0.022), paint(GUARD), faces={
        "-z": paint(GUARD, "paint", [["stripes", 0, 0, 0.18, 0.05, list(YELLOW), list(INK)]], density=3.2)})
    box(n, (0, 1.575, -0.065), (0.35, 0.085, 0.17), paint(CANVAS, "canvas"), faces={
        "-z": paint(CANVAS, "canvas", [T(0, 0, 0.04, "AFT CAPS")], density=1.4),
        "+y": paint((70, 62, 46), "canvas")})
    # coaxial M240 on the starboard side of the mount
    box(n, (-0.33, 1.918, 0.945), (0.082, 0.098, 0.27), paint(DSTEEL, "metal"), ch=0.012, faces={
        "-x": paint(DSTEEL, "metal", [panel(0, 0, 0.22, 0.06), bolts([(-0.09, 0), (0.09, 0)], 0.007)]),
        "+y": paint(DSTEEL, "metal", [R(0, 0, 0.055, 0.12, STEEL, o=1)]),
        "-z": paint(DSTEEL, "metal", [knob(0, 0, 0.022)])})
    cyl(n, (-0.33, 1.928, 1.07), (-0.33, 1.928, 1.16), 0.021, DSTEELP, n=8)
    box(n, (-0.22, 1.885, 0.945), (0.14, 0.032, 0.09), STEELP, ch=0.007)


# ------------------------------------------------------------------ screens and hatches

SCREEN_EYES = {"screen_gunner_sight": np.array((-0.55, 1.98, 0.40)),
               "screen_commander_sight": np.array((-0.465, 2.12, -0.668))}


def screens(quads):
    n = "interior_screens"
    for name, (tl, tr, br, bl), case in quads:
        asm(name)
        tl, tr, br, bl = map(v3, (tl, tr, br, bl))
        u = norm(tr - tl)
        v = norm(tl - bl - u * np.dot(tl - bl, u))
        out = np.cross(u, v)
        w, h = float(np.linalg.norm(tr - tl)), float(np.linalg.norm(tl - bl))
        c = (tl + tr + br + bl) / 4
        # the casing goes behind the picture, on the side away from the man reading it
        if np.dot(out, SCREEN_EYES[name] - c) < 0:
            u, out = -u, -out
        m = np.column_stack([u, v, out])
        bez = paint(case, "metal")
        box(n, c - out * 0.034, (w + 0.062, h + 0.062, 0.056), bez, r=m,
            faces={"-z": paint(case, "metal", [corners(0.02, 0.006), ["vents", 0, 0, w * 0.7, h * 0.6, 5]])})
        for sg in (1, -1):
            row = [lamp(-0.1 + 0.028, 0, GREEN, 0.004)] if sg < 0 else []
            box(n, c + v * sg * (h / 2 + 0.020) + out * 0.001, (w + 0.074, 0.034, 0.030), bez, r=m, ch=0.007,
                faces={"+z": paint(case, "metal", [keys(0.008, 0, w * 0.82, 0.018, 1, 6)] + row, density=1.8)})
            box(n, c + u * sg * (w / 2 + 0.020) + out * 0.001, (0.034, h + 0.008, 0.030), bez, r=m, ch=0.007,
                faces={"+z": paint(case, "metal", [keys(0, 0, 0.018, h * 0.84, 4, 1)], density=1.8)})
        box(n, c + v * (h / 2 + 0.046) + out * 0.004, (w * 0.72, 0.026, 0.055), BLACKP, r=m, ch=0.008)
        back = c - out * 0.06
        if "gunner" in name:
            tube(n, [back, (-0.455, 1.80, 0.87), (-0.455, 1.80, 0.955)], 0.02, WHITEP)
        else:
            tube(n, [back, (-1.14, back[1] + 0.02, back[2] - 0.005), (-wall_x(back[1] + 0.02, -1) + 0.01, back[1] + 0.02, back[2])],
                 0.020, WHITEP)


def lid(node, ring_pts, y, centre, handle_y, d):
    pts = sorted(ring_pts, key=lambda p: math.atan2(p[2] - centre[1], p[0] - centre[0]))
    face(node, pts, paint(WHITE, "paint", d, density=1.2), toward=(centre[0], y - 5, centre[1]))


# ------------------------------------------------------------------ source model, liners

def source_files(work):
    out = {}
    os.makedirs(work, exist_ok=True)
    for name, rel in (("source.glb", "models/ground/m1a2/m1a2.glb"), ("source.png", "textures/ground/m1a2/m1a2_interior.png"),
                      ("paint.png", "textures/ground/m1a2/m1a2.png")):
        path = os.path.join(work, name)
        data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{rel}"], check=True, capture_output=True).stdout
        with open(path, "wb") as f:
            f.write(data)
        out[name] = path
    return out


def read_glb(path):
    sys.path.insert(0, os.path.join(ROOT, "tools"))
    import glb
    return glb.read(path)


def accessor(doc, blob, i):
    a = doc["accessors"][i]
    view = doc["bufferViews"][a["bufferView"]]
    dtype = {5126: "<f4", 5123: "<u2", 5125: "<u4", 5121: "u1"}[a["componentType"]]
    comps = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[a["type"]]
    off = view.get("byteOffset", 0) + a.get("byteOffset", 0)
    return np.frombuffer(blob, dtype=dtype, count=a["count"] * comps, offset=off).reshape(a["count"], comps).copy()


def world_matrices(doc):
    out = {}

    def walk(i, parent):
        node = doc["nodes"][i]
        t = np.eye(4)
        if "matrix" in node:
            t = np.array(node["matrix"], float).reshape(4, 4).T
        else:
            x, y, z, w = node.get("rotation", (0, 0, 0, 1))
            r = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                          [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                          [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])
            t[:3, :3] = r @ np.diag(node.get("scale", (1, 1, 1)))
            t[:3, 3] = node.get("translation", (0, 0, 0))
        m = parent @ t
        out[node["name"]] = (i, m)
        for c in node.get("children", []):
            walk(c, m)

    for root in doc["scenes"][doc.get("scene", 0)]["nodes"]:
        walk(root, np.eye(4))
    return out


def triangles(doc, blob, worlds, name):
    """[(world points 3x3, uv 3x2, material name)] of a node's mesh."""
    i, m = worlds[name]
    mesh = doc["meshes"][doc["nodes"][i]["mesh"]]
    out = []
    for prim in mesh["primitives"]:
        pos = accessor(doc, blob, prim["attributes"]["POSITION"]).astype(float)
        pos = pos @ m[:3, :3].T + m[:3, 3]
        uv = accessor(doc, blob, prim["attributes"]["TEXCOORD_0"]).astype(float) if "TEXCOORD_0" in prim["attributes"] else np.zeros((len(pos), 2))
        idx = accessor(doc, blob, prim["indices"]).ravel() if "indices" in prim else np.arange(len(pos))
        mat = doc["materials"][prim["material"]]["name"]
        for k in range(0, len(idx), 3):
            s = idx[k:k + 3]
            out.append((pos[s], uv[s], mat))
    return out


def barycentric(n=4):
    out = []
    for i in range(n):
        for j in range(n - i):
            a, b = (i + 0.33) / n, (j + 0.33) / n
            out.append((1 - a - b, a, b))
    return out


SAMPLES = barycentric(4)
DIRS = [Vector((math.cos(k * 2.39996) * math.sqrt(1 - z * z), math.sin(k * 2.39996) * math.sqrt(1 - z * z), z))
        for k, z in ((k, 1 - 2 * (k + 0.5) / 48) for k in range(48))]


def bvh(tris):
    verts = [Vector(p) for t in tris for p in t]
    return BVHTree.FromPolygons(verts, [[3 * i, 3 * i + 1, 3 * i + 2] for i in range(len(tris))], all_triangles=True)


def clip(poly, a, b, c, keep_positive):
    """Polygon against half plane a*x + b*z + c (>=0 kept when keep_positive); poly: [(x, y, z, ...)]."""
    sign = 1 if keep_positive else -1
    out = []
    for i in range(len(poly)):
        p, q = poly[i], poly[(i + 1) % len(poly)]
        dp = sign * (a * p[0] + b * p[2] + c)
        dq = sign * (a * q[0] + b * q[2] + c)
        if dp >= 0:
            out.append(p)
        if (dp >= 0) != (dq >= 0):
            t = dp / (dp - dq)
            out.append(p + (q - p) * t)
    return out


def punch(poly, centre, r, n=32):
    """Convex polygon minus the n-gon prism of radius r about centre (xz) -> list of convex pieces."""
    pts = [(centre[0] + r * math.cos(2 * math.pi * k / n), centre[1] + r * math.sin(2 * math.pi * k / n)) for k in range(n)]
    pieces, rest = [], poly
    for k in range(n):
        (x0, z0), (x1, z1) = pts[k], pts[(k + 1) % n]
        a, b = (z1 - z0), -(x1 - x0)  # outward
        c = -(a * x0 + b * z0)
        outside = clip(rest, a, b, c, True)
        if len(outside) >= 3:
            pieces.append(outside)
        rest = clip(rest, a, b, c, False)
        if len(rest) < 3:
            break
    return pieces


def in_roof_hole_band(pts):
    return all(2.15 < p[1] < 2.26 for p in pts)


CREW = {"body": ((-1.085, 0.25, -1.98), (1.085, 1.47, 3.64)), "turret": ((-1.70, 1.44, -1.47), (1.70, 2.56, 1.36))}


def anchors():
    """Points spread through the crew space: a liner is only worth having where one of them can see it."""
    # none above the roof plate: from up in a hatch well the outer roof would count as visible
    out = [(-0.55, 1.98, 0.40), (-0.465, 2.12, -0.668), (0.42, 2.03, -0.744), (0.0, 1.0, 1.31),
           (0.0, 1.2, 1.75), (0.0, 1.15, 3.05), (0.8, 1.0, 3.0), (-0.8, 1.0, 3.0)]
    for x in (-1.15, -0.7, -0.25, 0.25, 0.7, 1.15):
        for y in (1.58, 1.85, 2.08):
            for z in (-1.3, -0.75, -0.2, 0.35, 0.8):
                out.append((x, y, z))
    for x in (-0.9, -0.45, 0.0, 0.45, 0.9):
        for y in (0.7, 1.15):
            for z in (-1.75, -1.0, -0.2, 0.6, 1.4, 2.1, 2.75):
                out.append((x, y, z))
    return [Vector(p) for p in out]


def area_of(poly):
    return float(np.linalg.norm(newell(poly))) / 2 if len(poly) >= 3 else 0.0


def without(poly, other, n):
    """Convex polygon minus a coplanar convex polygon, both facing n -> convex pieces."""
    planes = []
    for i in range(len(other)):
        a, b = other[i], other[(i + 1) % len(other)]
        m = np.cross(b - a, n)
        length = np.linalg.norm(m)
        if length > 1e-7:
            planes.append((a, m / length))
    inner = poly
    for a, m in planes:
        inner = keep(inner, lambda p: -float(np.dot(m, p - a)))
        if len(inner) < 3:
            return [poly]
    if area_of(inner) < 1.5e-5:
        return [poly]
    pieces, rest = [], poly
    for a, m in planes:
        outside = keep(rest, lambda p: float(np.dot(m, p - a)))
        if area_of(outside) > 2e-5:
            pieces.append(outside)
        rest = keep(rest, lambda p: -float(np.dot(m, p - a)))
        if len(rest) < 3:
            break
    return pieces


class Layer:
    """Surfaces already laid down: what is added only keeps the part nothing in the same plane covers."""

    def __init__(self):
        self.polys = []

    def add(self, poly):
        poly = [v3(p) for p in poly]
        n = normals_of(poly)
        lo, hi = np.min(poly, axis=0) - 0.003, np.max(poly, axis=0) + 0.003
        pieces = [poly]
        for other, m, a, b in self.polys:
            if np.any(a > hi) or np.any(b < lo) or np.dot(n, m) < 0.996:
                continue
            behind = [np.dot(m, p - other[0]) for p in poly]
            if max(behind) > 0.0008 or min(behind) < -0.004:
                continue
            pieces = [q for piece in pieces for q in without(piece, other, m)]
            if not pieces:
                break
        for piece in pieces:
            self.polys.append((piece, normals_of(piece), np.min(piece, axis=0), np.max(piece, axis=0)))
        return pieces


def liners(doc, blob, worlds, alpha, old):
    shell = {k: triangles(doc, blob, worlds, k) for k in ("body", "turret")}
    others = triangles(doc, blob, worlds, "hatch") + triangles(doc, blob, worlds, "commander_hatch_lid") \
        + triangles(doc, blob, worlds, "driver_hatch_lid") + triangles(doc, blob, worlds, "cannon")
    h, w = alpha.shape

    def opaque(uv, limit=0.04):
        pts = np.array(SAMPLES) @ uv
        a = alpha[(np.clip(pts[:, 1] % 1, 0, 0.9999) * h).astype(int), (np.clip(pts[:, 0] % 1, 0, 0.9999) * w).astype(int)]
        return float((a < 0.5).mean()) < limit

    # rails and racks (cut-out paint) do not close anything off
    occluder = bvh([t[0] for k in shell for t in shell[k] if opaque(t[1], 0.35)] + [t[0] for t in others])
    inside = anchors()

    def seen(p, normal):
        """From some crew point, the side of p facing along normal is in plain sight."""
        p, normal = Vector(p), Vector(normal)
        for a in inside:
            d = p - a
            length = d.length
            if length < 0.02 or d.dot(normal) >= -0.02 * length:
                continue
            h = occluder.ray_cast(a, d / length, length - 0.006)
            if h[0] is None:
                return True
        return False

    def enclosed(p, share=0.2):
        escaped = 0
        o = Vector(p)
        for d in DIRS:
            if occluder.ray_cast(o, d)[0] is None:
                escaped += 1
        return escaped <= len(DIRS) * share

    def within(pts, lo, hi):
        """Triangle clipped to the crew box -> triangles."""
        poly = [v3(p) for p in pts]
        for axis in range(3):
            for value, sign in ((lo[axis], 1), (hi[axis], -1)):
                out = []
                for i in range(len(poly)):
                    a, b = poly[i], poly[(i + 1) % len(poly)]
                    da, db = sign * (a[axis] - value), sign * (b[axis] - value)
                    if da >= 0:
                        out.append(a)
                    if (da >= 0) != (db >= 0):
                        out.append(a + (b - a) * (da / (da - db)))
                poly = out
                if len(poly) < 3:
                    return []
        return [np.array((poly[0], poly[k], poly[k + 1])) for k in range(1, len(poly) - 1)]

    def inward_only(name, poly, facing):
        """The part of an up-facing panel a crewman can look down on: the rest of it could only be seen from outside."""
        if facing[1] > 0.5:
            if min(p[1] for p in poly) > 2.12:
                return []       # above every eye
            if name == "body" and min(p[1] for p in poly) > 1.32:
                # the hull roof under the turret shows through the turret ring, no further out
                for k in range(24):
                    c, d = math.cos(2 * math.pi * k / 24), math.sin(2 * math.pi * k / 24)
                    poly = keep(poly, lambda p: 1.2 - p[0] * c - p[2] * d)
                    if len(poly) < 3:
                        return []
        if name == "body" and min(p[1] for p in poly) > 1.34 and max(p[1] for p in poly) < 1.48:
            c = sum(poly) / len(poly)
            if math.hypot(c[0], c[2]) > 1.0 and abs(facing[1]) < 0.5 and facing[0] * c[0] + facing[2] * c[2] > 0:
                return []
        return poly if np.linalg.norm(newell(poly)) > 2e-5 else []

    def double_sheet(name, pts, normal):
        """Another armour face in the same plane, turned the other way."""
        tree, normals = trees[name]
        for p in (np.array(b) @ pts for b in SAMPLES[::2]):
            for co, no, index, dist in tree.find_nearest_range(Vector(p), 0.0015):
                if np.dot(normals[index], normal) < -0.99:
                    return True
        return False

    trees = {}
    for key, tris in shell.items():
        normals = [norm(np.cross(t[0][1] - t[0][0], t[0][2] - t[0][0]) + 1e-12) for t in tris]
        trees[key] = (bvh([t[0] for t in tris]), normals)

    def candidates(name, lo, hi):
        for pts, uv, mat in shell[name]:
            normal = np.cross(pts[1] - pts[0], pts[2] - pts[0])
            area = np.linalg.norm(normal) / 2
            if area < 2e-5 or not opaque(uv):
                continue
            normal /= 2 * area
            for piece in within(pts, lo, hi):
                c = piece.mean(axis=0)
                # above the roof plate only the two hatch wells belong to the inside
                if name == "turret" and c[1] > 2.243 and all(math.hypot(c[0] - x, c[2] - z) > 0.56
                                                             for x, z in (CMDR, (0.42, -0.74))):
                    continue
                if np.linalg.norm(np.cross(piece[1] - piece[0], piece[2] - piece[0])) > 2e-5:
                    yield piece, normal

    def faces_alike(tree, normals, pts, facing, reach):
        """Every sample of pts has a surface of tree within reach that shows the same side."""
        for b in SAMPLES:
            p = Vector(np.array(b) @ np.array(pts))
            if not any(np.dot(normals[i], facing) > 0.9 for _, _, i, _ in tree.find_nearest_range(p, reach)):
                return False
        return True

    def key(p):
        return tuple(np.round(p, 3))

    for name, back in (("body", "body_back"), ("turret", "turret_back")):
        lo, hi = map(np.array, CREW[name])
        orig = [(pts, uv) for pts, uv, mat in triangles(doc, blob, worlds, back)
                if np.linalg.norm(np.cross(pts[1] - pts[0], pts[2] - pts[0])) > 2e-5]
        cover = bvh([p for p, _ in orig])
        onormals = [normals_of(list(p)) for p, _ in orig]
        patches, over = [], []
        for pts, normal in candidates(name, lo, hi):
            probes = [np.array(b) @ pts for b in SAMPLES]
            # a hole: no original backing on the inner side of this armour, and a crewman could see it
            strict = 0.03 if double_sheet(name, pts, normal) else 0.2
            if (not faces_alike(cover, onormals, pts, -normal, 0.004)
                    and sum(enclosed(p - normal * 0.012, strict) for p in probes) >= 0.6 * len(probes)
                    and any(seen(p, -normal) for p in probes)):
                poly = inward_only(name, [pts[0], pts[2], pts[1]], -normal)
                if poly:
                    patches.append(poly)
            # armour that itself looks into the crew space (deck under the turret)
            if (sum(enclosed(p + normal * 0.012, 0.03) for p in probes) >= 0.8 * len(probes)
                    and any(seen(p, normal) for p in probes)
                    and not faces_alike(cover, onormals, pts, normal, 0.0015)):
                poly = inward_only(name, list(pts), normal)
                if poly:
                    over.append(poly)
        crew, rest = [], []
        for pts, uv in orig:
            n = normals_of(list(pts))
            probes = [np.array(b) @ pts for b in SAMPLES]
            if within(pts, lo, hi) and any(seen(p, n) for p in probes):
                crew.append(list(pts))
            else:
                rest.append((pts, uv))
        # lifted 1.5 mm: overlays, and backing under an armour face showing the same side. Corners shared by faces of one
        # side move together so no cracks open; the two sides of a double sheet move apart
        layer = Layer()
        base = [piece for poly in crew for piece in layer.add(poly)]
        base += [piece for poly in patches for piece in layer.add(poly)]
        cover_up = [piece for poly in over for piece in layer.add(poly)]
        tree, normals = trees[name]

        def hidden_by(poly, whole=False):
            """How far armour showing the same side lies in front of (or on) poly; None where nothing does, or with whole
            where any of it stays uncovered."""
            n, most = normals_of(poly), None
            for k in range(1, len(poly) - 1):
                tri = np.array((poly[0], poly[k], poly[k + 1]))
                for b in SAMPLES:
                    p = np.array(b) @ tri
                    met = False
                    for co, _, i, _ in tree.find_nearest_range(Vector(p), 0.004):
                        away = np.array(co) - p
                        ahead = float(np.dot(away, n))
                        if np.dot(normals[i], n) > 0.99 and ahead > -0.0008 and np.linalg.norm(away - n * ahead) < 3e-4:
                            most = ahead if most is None else max(most, ahead)
                            met = True
                    if whole and not met:
                        return None
            return most

        lift, shut, open_ = {}, [], []
        for poly in base:
            ahead = hidden_by(poly)
            if ahead is None:
                shut.append(poly)
                continue
            n = normals_of(poly)
            if enclosed(sum(poly) / len(poly) + n * (max(ahead, 0.0) + 0.004), 0.05):
                shut.append(poly)
                for p in poly:
                    lift.setdefault(key(p), []).append((n, max(ahead, 0.0) + 0.0015))
            else:
                open_.append([p - n * 0.0015 for p in poly])
        base = shut
        for poly in cover_up:
            for p in poly:
                lift.setdefault(key(p), []).append((normals_of(poly), 0.0015))

        def lifted(p, n):
            near = [(m, d) for m, d in lift.get(key(p), ()) if np.dot(m, n) > -0.5]
            if not near:
                return v3(p)
            v = sum({tuple(np.round(m, 2)): m for m, _ in near}.values())
            return v3(p) + v / max(np.linalg.norm(v), 1e-6) * max(d for _, d in near)

        spare = [(piece, uv) for pts, uv in rest for piece in layer.add(pts) if hidden_by(piece, True) is None]
        corners = np.array(list({key(p): v3(p) for poly in base + cover_up + [q for q, _ in spare] for p in poly}.values()))

        def moved(poly):
            """poly lifted -> [polygon, slivers]. Where the lift would part it from a neighbour's corner lying on one of
            its edges, a sliver reaches out to where that corner went."""
            n = normals_of(poly)
            out, slivers = [lifted(p, n) for p in poly], []
            for i in range(len(poly)):
                a, b = v3(poly[i]), v3(poly[(i + 1) % len(poly)])
                la, lb = out[i], out[(i + 1) % len(poly)]
                e = b - a
                length = float(np.linalg.norm(e))
                if length < 1e-4:
                    continue
                t = (corners - a) @ e / length ** 2
                off = np.linalg.norm(corners - a - np.outer(t, e), axis=1)
                on = np.nonzero((off < 6e-4) & (t * length > 0.0015) & ((1 - t) * length > 0.0015))[0]
                chain = [q for j in on[np.argsort(t[on])] for q in [lifted(corners[j], n)]
                         if np.linalg.norm(q - (la + (lb - la) * t[j])) > 5e-5]
                for q, r in zip(chain, chain[1:] + [lb]):
                    tri = [la, q, r]
                    area = newell(tri)
                    if np.linalg.norm(area) < 2e-6:
                        continue
                    middle = sum(tri) / 3
                    eye = min(inside, key=lambda a: (Vector(middle) - a).length)
                    if np.dot(area, np.array(eye) - middle) < 0:
                        tri = tri[::-1]
                    slivers.append(tri)
            return [out] + slivers

        pieces = [moved(poly) for poly in base + cover_up]
        polys = [m[0] for m in pieces]
        flat = Layer()
        for poly in polys:
            flat.polys.append((poly, normals_of(poly), np.min(poly, axis=0), np.max(poly, axis=0)))
        polys += [part for m in pieces for sliver in m[1:] for part in flat.add(sliver)]
        polys += open_
        if name == "turret":
            trimmed = []
            for poly in polys:
                if abs(normals_of(poly)[1]) <= 0.7 or not 1.495 < max(p[1] for p in poly) < 1.62:
                    trimmed.append(poly)
                    continue
                # only what lies under the deck plate is cut down; what reaches past its edge still closes the corner
                inside, parts = poly, []
                for f in (lambda p: 1.52 - p[0], lambda p: p[0] + 1.52, lambda p: 0.945 - p[2], lambda p: p[2] + 1.445):
                    outside = keep(inside, lambda p, f=f: -f(p))
                    if len(outside) >= 3:
                        parts.append(outside)
                    inside = keep(inside, f)
                    if len(inside) < 3:
                        break
                if len(inside) >= 3:
                    c = sum(inside) / len(inside)
                    if math.hypot(c[0], c[2]) > deck_r(math.atan2(c[2], c[0])) + 0.01:
                        inside = keep(inside, lambda p: 1.495 - p[1])
                    parts.append(inside)
                trimmed += [q for q in parts if len(q) >= 3 and np.linalg.norm(newell(q)) > 2e-5]
            polys = [piece for poly in trimmed
                     for piece in (punch(poly, CMDR, CUPOLA_HOLE) if in_roof_hole_band(poly) else [poly])]
        asm("shell_liner")
        group(back, polys, name)
        # backing no crewman sees: one flat swatch of its old tone
        for pts, uv in spare:
            n = normals_of(pts)
            poly = [v3(p) if hidden_by(pts) is None else v3(p) - n * 0.0015 for p in pts]
            for piece in (punch(poly, CMDR, CUPOLA_HOLE) if name == "turret" and in_roof_hole_band(poly) else [poly]):
                if np.linalg.norm(newell(piece)) > 1e-7:
                    swatch(back, piece, uv.mean(axis=0), old)


SWATCHES = {}


def swatch(node, pts, uv, old):
    h, w = old.shape[:2]
    c = old[int(min(max(uv[1] % 1, 0), 0.999) * h), int(min(max(uv[0] % 1, 0), 0.999) * w)]
    c = tuple(int(min(255, round(float(v) * 255 / 28) * 28)) for v in c[:3])
    if c not in SWATCHES:
        SWATCHES[c] = island(paint(c, "flat"), (np.zeros(3), np.zeros(3)))
    emit(node, pts, [(0.02, 0.02)] * len(pts), SWATCHES[c])


def group(node, polys, shell):
    """Touching liner polygons that bend less than 12 degrees share an island: one painted panel. Parts behind the
    bulkheads / hull walls are split off and get few texels."""
    planes = {"turret": [(0, 1, -1.455), (0, 1, 0.955)], "body": [(1, 0, -1.025), (1, 0, 1.025), (0, 1, -1.955)]}
    for a, b, k in planes.get(shell, []):
        split = []
        for p in polys:
            sides = [clip(list(p), a, b, -k, True), clip(list(p), a, b, -k, False)]
            sides = [q for q in sides if len(q) >= 3 and np.linalg.norm(newell(q)) > 1e-6]
            split += sides if len(sides) == 2 else [p]
        polys = split
    # a sliver with no area has no facing to paint it by
    polys = [p for p in polys if np.linalg.norm(newell(p)) > 1e-7]

    def buried(p):
        c = sum(p) / len(p)
        if shell == "turret":
            return not -1.455 < c[2] < 0.955
        if shell == "body":
            n = norm(newell(p))
            return abs(c[0]) > 1.025 or c[2] < -1.955 or not (n[1] < -0.5 and c[2] > 0.9)
        return False

    normals = [norm(newell(p)) for p in polys]
    flags = [buried(p) for p in polys]
    parent = list(range(len(polys)))

    def find(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    edges = {}
    for i, p in enumerate(polys):
        keys = [tuple(np.round(q, 2)) for q in p]
        for k in range(len(keys)):
            edge = frozenset((keys[k], keys[(k + 1) % len(keys)]))
            for j in edges.setdefault(edge, []):
                a, b = find(i), find(j)
                if a != b and flags[i] == flags[j] and np.dot(normals[i], normals[j]) > 0.978:
                    parent[a] = b
            edges[edge].append(i)
    groups = {}
    for i in range(len(polys)):
        groups.setdefault(find(i), []).append(i)
    for indices in groups.values():
        members = [polys[i] for i in indices]
        hidden = flags[indices[0]]
        n = norm(sum(newell(p) for p in members))
        r, u = basis(n)
        pts = np.array([q for p in members for q in p])
        w, h = np.ptp(pts @ r), np.ptp(pts @ u)
        area = sum(np.linalg.norm(newell(p)) / 2 for p in members)
        d = []
        if area > 0.06 and min(w, h) > 0.16:
            d.append(edgebolts(0.035, 0.2, 0.007))
        if area > 0.2 and min(w, h) > 0.35:
            d.append(["scuff", int(area * 18)])
            d.append(panel(0, 0, w * 0.42, h * 0.42))
        density = 0.15 if hidden else (0.8 if area > 1.0 else 1.0)
        isl = island(paint(WHITE, "paint", d, density=density, unique=not hidden), (r, u))
        for p in members:
            emit(node, p, [(np.dot(q, r), np.dot(q, u)) for q in p], isl)


def normals_of(p):
    return norm(newell(p))


def hatches(doc, blob, worlds):
    asm("hatch_fittings")
    # loader hatch: its own inner faces, plus hand grip and latch
    polys = [list(pts) for pts, uv, mat in triangles(doc, blob, worlds, "hatch_back")
             if np.linalg.norm(newell(list(pts))) > 1e-7]
    under = [list(pts) for pts, uv, mat in triangles(doc, blob, worlds, "hatch")
             if np.linalg.norm(newell(list(pts))) > 1e-7 and normals_of(list(pts))[1] < -0.9]
    group("hatch_back", polys + [[q + normals_of(p) * 0.0015 for q in p] for p in under], "hatch")
    tube("hatch_back", [(0.33, 2.207, -0.47), (0.34, 2.172, -0.47), (0.50, 2.172, -0.47), (0.51, 2.207, -0.47)], 0.012, BLACKP, n=7)
    box("hatch_back", (0.42, 2.192, -0.41), (0.07, 0.03, 0.045), STEELP)
    box("hatch_back", (0.42, 2.172, -0.40), (0.03, 0.02, 0.065), REDP)

    # commander and driver lids: original outline, padded and fitted
    for name, centre, extra in (("commander_hatch_lid_in", (-0.465, -0.718), "cmdr"), ("driver_hatch_lid_in", (0.0, 1.76), "drv")):
        tris = triangles(doc, blob, worlds, name)
        pts = {tuple(np.round(p, 4)): p for t in tris for p in t[0]}
        rim = [p for p in pts.values() if math.hypot(p[0] - centre[0], p[2] - centre[1]) > 0.1]
        y = rim[0][1]
        if extra == "drv":
            # under the lowest of the lid's own top, which dips at the front: otherwise a slit opens along that edge
            y = min(p[1] for p in rim) - 0.0055
            rim = [np.array((p[0], y, p[2])) for p in rim]
        rr = 0.30 if extra == "cmdr" else 0.43
        d = [["ring", 0, 0, rr * 0.82, 0.016, list(DSTEEL)], ["ring", 0, 0, rr * 0.5, 0.01, [150, 144, 128]],
             bolts([(rr * 0.66 * math.cos(a), rr * 0.66 * math.sin(a)) for a in np.linspace(0.3, 6.583, 11)[:-1]], 0.009)]
        if extra == "drv":
            stencil(name, (0.0, y, 1.56), (0, -1, 0), 0.34, 0.062, "LOCK HATCH")
        lid(name, rim, y, centre, y - 0.03, d)
        cx, cz = centre
        zz = cz - (0.1 if extra == "cmdr" else 0.13)
        tube(name, [(cx - 0.1, y, zz), (cx - 0.09, y - 0.028, zz), (cx + 0.09, y - 0.028, zz), (cx + 0.1, y, zz)], 0.011, BLACKP, n=7)
        box(name, (cx, y - 0.012, cz + (0.12 if extra == "cmdr" else 0.17)), (0.09, 0.024, 0.07), STEELP, ch=0.008, skip=("+y",))
        box(name, (cx, y - 0.024, cz + (0.14 if extra == "cmdr" else 0.2)), (0.026, 0.018, 0.1), REDP, ch=0.006)


# ------------------------------------------------------------------ fit

def fit_inside(doc, blob, worlds):
    """Fitting vertices that would break through belly, roofs, turret sides or deck are pressed back inside."""
    body = bvh([t[0] for t in triangles(doc, blob, worlds, "body")])
    turret = bvh([t[0] for t in triangles(doc, blob, worlds, "turret")])

    def hit(tree, o, d):
        h = tree.ray_cast(Vector(o), Vector(d))
        return None if h[0] is None else h[0]

    moved = 0
    for polys in (NODES["interior_hull"], NODES["interior_turret"]):
        hull_node = polys is NODES["interior_hull"]
        for poly in polys:
            if PARTS[poly["c"]]["asm"] == "shell_deck":
                continue    # flat by construction; pressing its corners bent the whole plate up through the stowage
            deck = not hull_node and all(1.45 < p[1] < 1.52 for p in poly["p"])
            pts = []
            for p in poly["p"]:
                x, y, z = p
                if hull_node:
                    low = hit(body, (x, 0.9, z), (0, -1, 0)) if abs(x) < 1.075 else None
                    if low is not None:
                        y = max(y, low[1] + 0.006)
                    if y > 1.05:
                        high = hit(body, (x, 1.0, z), (0, 1, 0))
                        if high is not None and 1.05 < high[1] < 1.6:
                            y = min(y, high[1] - 0.006)
                elif deck:
                    under = hit(turret, (x, 1.0, z), (0, 1, 0))
                    if under is not None and under[1] < 1.9:
                        y = max(y, under[1] + 0.004)
                elif -1.46 < z < 1.3:
                    cupola = math.hypot(x - CMDR[0], z - CMDR[1]) < 0.47
                    if y > 1.9 and not cupola:
                        high = hit(turret, (x, 1.75, z), (0, 1, 0))
                        if high is not None:
                            y = min(y, high[1] - 0.006)
                    if 1.52 < y < 2.15 and abs(x) > 1.0 and z < 0.96:
                        side = hit(turret, (0, y, z), (1 if x > 0 else -1, 0, 0))
                        if side is not None and abs(x) > abs(side[0]) - 0.006:
                            x = math.copysign(abs(side[0]) - 0.006, x)
                q = v3((x, y, z))
                moved += int(np.linalg.norm(q - p) > 1e-6)
                pts.append(q)
            poly["p"] = pts
    print("pressed inside the armour:", moved, "vertices")


# ------------------------------------------------------------------ armour poking into the crew space

def roof_y(z):
    """Turret roof plate."""
    return float(np.interp(z, [-0.075, 1.24], [2.235, 2.132]))


def wall_x(y, side):
    """|x| of the turret side plate."""
    xs = [1.53, 1.41, 1.29, 1.17] if side > 0 else [1.60, 1.475, 1.35, 1.225]
    return float(np.interp(y, [1.6, 1.8, 2.0, 2.2], xs))


def clusters(faces):
    """Faces sharing a corner -> one cluster of points."""
    parts = []
    for pts in faces:
        keys = {tuple(np.round(p, 3)) for p in pts}
        merged = [keys, list(pts)]
        for other in [o for o in parts if o[0] & keys]:
            merged[0] |= other[0]
            merged[1] += other[1]
            parts.remove(other)
        parts.append(merged)
    return [np.array(p[1]) for p in parts]


def keep(poly, f):
    """Convex polygon cut to where f(point) >= 0."""
    out = []
    for i in range(len(poly)):
        a, b = v3(poly[i]), v3(poly[(i + 1) % len(poly)])
        fa, fb = f(a), f(b)
        if fa >= 0:
            out.append(a)
        if (fa >= 0) != (fb >= 0):
            out.append(a + (b - a) * (fa / (fa - fb)))
    return out


def cover_intrusions(doc, blob, worlds):
    """Roof boxes, launcher brackets and hatch latches of the outer model reach a few centimetres inside and show
    there as sand-coloured shards: each such face gets a skin of interior paint."""
    asm("shell_cover")
    turret = [t[0] for t in triangles(doc, blob, worlds, "turret")]
    tree = bvh(turret)

    def clear_of_hatches(c):
        return math.hypot(c[0] - CMDR[0], c[2] - CMDR[1]) > 0.56 and math.hypot(c[0] - 0.42, c[2] + 0.74) > 0.50

    def cut(poly, tests):
        for f in tests:
            poly = keep(poly, f)
            if len(poly) < 3:
                return []
        return poly

    found = []
    for pts in turret:
        if not clear_of_hatches(pts.mean(axis=0)) or np.linalg.norm(newell(list(pts))) < 1e-7:
            continue
        facing = normals_of(list(pts))
        # only what sticks through the roof plate, not the plate's own chamfered edges
        if any(p[1] > roof_y(p[2]) + 0.004 for p in pts):
            part = cut(list(pts), (lambda p: roof_y(p[2]) - 0.001 - p[1], lambda p: p[1] - 2.05, lambda p: 1.14 - abs(p[0]),
                                   lambda p: p[2] + 1.452, lambda p: 0.9 - p[2]))
            if part and max(roof_y(p[2]) - p[1] for p in part) > 0.007:
                found.append((part, facing))
        for side in (1, -1):
            part = cut(list(pts), (lambda p: side * p[0] - 1.1, lambda p: wall_x(p[1], side) - 0.006 - side * p[0],
                                   lambda p: p[1] - 1.6, lambda p: 2.2 - p[1], lambda p: p[2] + 1.44, lambda p: 0.93 - p[2]))
            if part and max(wall_x(p[1], side) - side * p[0] for p in part) > 0.012:
                found.append((part, facing))
    laid, skins = Layer(), []
    for node in ("interior_turret", "turret_back"):
        for poly in NODES[node]:
            if PARTS[poly["c"]]["asm"] == "shell_liner" and np.linalg.norm(newell(poly["p"])) > 1e-7:
                laid.polys.append((poly["p"], normals_of(poly["p"]), np.min(poly["p"], axis=0), np.max(poly["p"], axis=0)))
    solid = bvh([t[0] for name in ("turret", "body", "hatch", "commander_hatch_lid", "driver_hatch_lid", "cannon", "barrel")
                 for t in triangles(doc, blob, worlds, name)])

    def shut_in(poly, facing):
        """No part of the face can be seen from out in the open: it gets paint only then, so the outside never changes."""
        mid = sum(poly) / len(poly)
        for p in [mid] + [mid * 0.1 + q * 0.9 for q in poly]:
            o = Vector(p + facing * 0.006)
            if sum(solid.ray_cast(o, d)[0] is None for d in DIRS) > 1:
                return False
        return True

    for part, facing in found:
        poly = [v3(p) + facing * 0.0015 for p in part]
        if shut_in(poly, facing):
            skins += laid.add(poly)
    group("interior_turret", skins, "cover")
    count = len(skins)
    # driver hatch: the rim, latch bar and lugs hang under the lid; a steel skin on just those parts, moving with it
    for pts, uv, mat in triangles(doc, blob, worlds, "driver_hatch_lid"):
        if pts[:, 1].min() >= 1.2715 or np.linalg.norm(newell(list(pts))) < 1e-7:
            continue
        low = keep(list(pts), lambda p: 1.2722 - p[1])
        if len(low) < 3 or np.linalg.norm(newell(low)) < 1e-6:
            continue
        n = normals_of(list(pts))
        inward = np.array((0.0, 1.76)) - np.array(low).mean(axis=0)[[0, 2]]
        # not the top, nor the rim's outer wall: those are seen from outside
        if n[1] > 0.5 or (n[1] > -0.5 and np.linalg.norm(inward) > 0.36 and np.dot(n[[0, 2]], inward) < 0):
            continue
        face("driver_hatch_lid_in", [p + n * 0.0015 for p in low], STEELP, toward=sum(low) / len(low) + n)
        count += 1
    print("skins over intruding armour:", count)


# ------------------------------------------------------------------ atlas

class MaxRects:
    def __init__(self, free):
        self.free = list(free)

    def insert(self, w, h):
        best = None
        for (x, y, fw, fh) in self.free:
            for rw, rh, turned in ((w, h, False), (h, w, True)):
                if rw <= fw and rh <= fh:
                    score = (min(fw - rw, fh - rh), max(fw - rw, fh - rh))
                    if best is None or score < best[0]:
                        best = (score, x, y, rw, rh, turned)
        if best is None:
            return None
        _, x, y, w, h, turned = best
        out = []
        for (fx, fy, fw, fh) in self.free:
            if x >= fx + fw or x + w <= fx or y >= fy + fh or y + h <= fy:
                out.append((fx, fy, fw, fh))
                continue
            if x > fx:
                out.append((fx, fy, x - fx, fh))
            if x + w < fx + fw:
                out.append((x + w, fy, fx + fw - x - w, fh))
            if y > fy:
                out.append((fx, fy, fw, y - fy))
            if y + h < fy + fh:
                out.append((fx, y + h, fw, fy + fh - y - h))
        out = sorted(set(out), key=lambda r: -(r[2] * r[3]))
        pruned = []
        for r in out:
            if not any(r[0] >= s[0] and r[1] >= s[1] and r[0] + r[2] <= s[0] + s[2] and r[1] + r[3] <= s[1] + s[3] for s in pruned):
                pruned.append(r)
        self.free = pruned
        return x, y, turned


LABELS = {"text", "danger", "shell", "sticker"}
FRAME_OF = {"interior_hull": 0, "body_back": 0, "interior_turret": 1, "turret_back": 1, "interior_screens": 1}


def spread(n):
    e1, e2 = frame_from(n)
    return [n] + [n * z + (e1 * math.cos(a) + e2 * math.sin(a)) * math.sqrt(1 - z * z)
                  for z in (0.75, 0.3) for a in np.linspace(0, 6.283, 9)[:-1]]


def cull_buried():
    """Faces lying against another surface, or shut inside a few millimetres, are never seen: not exported."""
    dropped = 0
    for frame in sorted({FRAME_OF.get(n, n) for n in NODES}, key=str):
        names = [n for n in NODES if FRAME_OF.get(n, n) == frame]
        polys = [p for n in names for p in NODES[n]]
        tris, owner = [], []
        for k, p in enumerate(polys):
            for j in range(1, len(p["p"]) - 1):
                tris.append((p["p"][0], p["p"][j], p["p"][j + 1]))
                owner.append(k)
        tree = bvh(tris)
        gone = set()
        for k, p in enumerate(polys):
            pts = np.array(p["p"])
            c = pts.mean(axis=0)
            n = norm(newell(p["p"]))
            probes = [c] + [c * 0.04 + v * 0.96 for v in pts]
            if len(pts) < 8:
                probes += [(pts[j] + pts[(j + 1) % len(pts)]) / 2 * 0.96 + c * 0.04 for j in range(len(pts))]
            for q in probes:
                touching = any(owner[i] != k and owner[i] not in gone and
                               np.dot(norm(newell(polys[owner[i]]["p"])), n) < -0.98
                               for _, _, i, _ in tree.find_nearest_range(Vector(q), 0.0012))
                if not touching and any(tree.ray_cast(Vector(q + n * 0.0004), Vector(d), 0.0035)[0] is None for d in spread(n)):
                    break
            else:
                gone.add(k)
        ids = {id(polys[k]) for k in gone}
        for name in names:
            NODES[name] = [p for p in NODES[name] if id(p) not in ids]
        dropped += len(gone)
    print("buried faces dropped:", dropped)


def exposure():
    """Island -> share of its sample points that see further than a few centimetres (hemmed-in faces get few texels)."""
    tris = []
    for polys in NODES.values():
        for p in polys:
            for k in range(1, len(p["p"]) - 1):
                tris.append((p["p"][0], p["p"][k], p["p"][k + 1]))
    tree = bvh(tris)
    seen = {}
    for polys in NODES.values():
        for p in polys:
            pts = np.array(p["p"])
            c = pts.mean(axis=0)
            n = norm(newell(p["p"]))
            rays = [Vector(d) for d in spread(n)]
            for q in [c] + [c * 0.3 + v * 0.7 for v in pts]:
                o = Vector(q + n * 0.003)
                open_ = sum(tree.ray_cast(o, d, 0.045)[0] is None for d in rays)
                seen.setdefault(p["i"], []).append(open_ >= 3)
    return {i: sum(v) / len(v) for i, v in seen.items()}


def extents():
    used = {}
    for polys in NODES.values():
        for p in polys:
            used.setdefault(p["i"], []).extend(p["uv"])
    return {i: (min(u for u, v in q), min(v for u, v in q), max(u for u, v in q), max(v for u, v in q)) for i, q in used.items()}


def share(bounds, polys_of):
    """Small identical fittings, rods and flat swatches draw one patch of texture between them:
    island -> representative. Rods and swatches get a patch of fixed size."""
    groups = {}
    for i, (u0, v0, u1, v1) in bounds.items():
        spec = ISLANDS[i]["paint"]
        if spec.get("unique"):
            continue
        text = json.dumps({k: v for k, v in spec.items() if k not in ("density", "unique")}, sort_keys=True, default=float)
        w, h = u1 - u0, v1 - v0
        twin = ("twin", text, round(w, 3), round(h, 3))
        if spec["s"] == "flat":
            groups.setdefault(("flat", text), []).append(i)
        elif spec.get("tube"):
            groups.setdefault(("tube", text, int(round(h * 200))), []).append(i)
        elif any(d[0] in LABELS for d in spec["d"]):
            groups.setdefault(twin, []).append(i)
        elif w * h <= 0.12:
            q = lambda x: int(round(math.log(max(x, 0.012) / 0.012) / math.log(1.45)))
            groups.setdefault(("face", text, q(w), q(h)), []).append(i)
    alias = {}
    for kind, members in ((k[0], v) for k, v in groups.items()):
        if kind in ("face", "twin"):
            if len(members) < 2:
                continue
            best = max(members, key=lambda i: (bounds[i][2] - bounds[i][0]) * (bounds[i][3] - bounds[i][1]))
        else:
            # a new square patch of its own
            h = max(bounds[i][3] - bounds[i][1] for i in members) if kind == "tube" else 0.04
            w = 0.16 if kind == "tube" else 0.04
            best = island(ISLANDS[members[0]]["paint"], (np.zeros(3), np.zeros(3)))
            bounds[best] = (0.0, 0.0, w, h)
            polys_of[best] = [[(0.0, 0.0), (w, 0.0), (w, h), (0.0, h)]]
        for i in members:
            alias[i] = best
    return alias


def remap(i, uv, alias, bounds):
    r = alias.get(i, i)
    if r == i:
        return uv
    u0, v0, u1, v1 = bounds[i]
    a0, b0, a1, b1 = bounds[r]
    if ISLANDS[i]["paint"]["s"] == "flat":
        return ((a0 + a1) / 2, (b0 + b1) / 2)
    return (a0 + (uv[0] - u0) * (a1 - a0) / max(u1 - u0, 1e-9), b0 + (uv[1] - v0) * (b1 - b0) / max(v1 - v0, 1e-9))


def layout(full):
    used, polys_of = {}, {}
    for polys in NODES.values():
        for p in polys:
            used.setdefault(p["i"], []).extend(p["uv"])
            polys_of.setdefault(p["i"], []).append(p["uv"])
    bounds = {i: full[i] for i in used}
    needed = {}
    for i, open_ in exposure().items():
        spec = ISLANDS[i]["paint"]
        heights = [d[3] for d in spec["d"] if d[0] == "text"] + [d[4] * 0.28 for d in spec["d"] if d[0] == "sticker"] \
            + [d[3] * 0.34 for d in spec["d"] if d[0] == "shell"]
        u0, v0, u1, v1 = bounds[i]
        # sharpening a big face for one small word is not worth the sheet
        limit = min(270.0, math.sqrt(11000.0 / max((u1 - u0) * (v1 - v0), 1e-3)))
        if open_ < 0.04:
            spec["density"] *= 0.25
        elif open_ < 0.3:
            spec["density"] *= 0.7
        if heights and open_ >= 0.04:
            needed[i] = min(6.0 / min(heights), limit)
        elif any(d[0] in LABELS for d in spec["d"]):
            needed[i] = min(190.0, limit)
    alias = share(bounds, polys_of)
    for i, r in alias.items():
        if i in needed:
            needed[r] = max(needed.get(r, 0), needed[i])
    reps = sorted({alias.get(i, i) for i in used})

    def attempt(scale):
        packer = MaxRects([(0, 0, SIZE, SIZE)])
        sizes = []
        for i in reps:
            u0, v0, u1, v1 = bounds[i]
            spec = ISLANDS[i]["paint"]
            s = max(scale * spec["density"], needed.get(i, 0.0))
            if spec["s"] == "flat":
                s = 200.0
            elif spec.get("tube"):
                s = min(s, scale)
            s = min(s, (SIZE - 2 * PAD - 1) / max(u1 - u0, v1 - v0, 1e-6))
            sizes.append((i, int(math.ceil(max(u1 - u0, 0.004) * s)) + 2 * PAD,
                          int(math.ceil(max(v1 - v0, 0.004) * s)) + 2 * PAD, s))
        sizes.sort(key=lambda t: (-max(t[1], t[2]), -t[1] * t[2]))
        placed = {}
        for i, w, h, s in sizes:
            spot = packer.insert(w, h)
            if spot is None:
                return None
            x, y, turned = spot
            placed[i] = (x, y, w, h, s, turned)
        return placed

    scale = 190.0
    placed = attempt(scale)
    while placed is None:
        scale *= 0.96
        assert scale > 20, "atlas too small for the labels"
        placed = attempt(scale)
    return scale, placed, bounds, alias, polys_of


def to_pixels(i, uv, placed, bounds):
    x, y, w, h, s, turned = placed[i]
    u0, v0, u1, v1 = bounds[i]
    lx, ly = PAD + (uv[0] - u0) * s, PAD + (v1 - uv[1]) * s
    if turned:  # quarter turn
        return (x + (h - ly), y + lx)
    return (x + lx, y + ly)


# ------------------------------------------------------------------ main

def main(work):
    files = source_files(work)
    doc, blob = read_glb(files["source.glb"])
    worlds = world_matrices(doc)
    bpy.context.preferences.view.show_splash = False
    img = bpy.data.images.load(files["paint.png"], check_existing=False)
    iw, ih = img.size
    alpha = np.array(img.pixels[:], np.float32).reshape(ih, iw, 4)[::-1, :, 3]
    bpy.data.images.remove(img)
    img = bpy.data.images.load(files["source.png"], check_existing=False)
    iw, ih = img.size
    old = np.array(img.pixels[:], np.float32).reshape(ih, iw, 4)[::-1]
    bpy.data.images.remove(img)
    ISLANDS.clear()
    NODES.clear()
    PARTS.clear()
    SWATCHES.clear()
    CURRENT.update(asm="misc", id=0, depth=0, loose={})

    hull()
    turret()
    breech()
    quads = []
    for name, case in (("screen_gunner_sight", (62, 66, 62)), ("screen_commander_sight", BLUEGREY)):
        tris = triangles(doc, blob, worlds, name)
        corner = {}
        for pts, uv, _ in tris:
            for p, t in zip(pts, uv):
                corner[(round(t[0]), round(t[1]))] = p
        # glTF uv: v = 0 at the top of the picture
        quads.append((name, (corner[(0, 0)], corner[(1, 0)], corner[(1, 1)], corner[(0, 1)]), case))
    screens(quads)
    fit_inside(doc, blob, worlds)
    liners(doc, blob, worlds, alpha, old)
    hatches(doc, blob, worlds)
    cover_intrusions(doc, blob, worlds)

    full = extents()
    cull_buried()
    scale, placed, bounds, alias, polys_of = layout(full)
    print("texels per metre %.0f, %d texture patches for %d faces" % (scale, len(placed), sum(map(len, NODES.values()))))

    arrays = {}
    shared = set(alias.values())
    islands = {i: {"rect": list(placed[i][:4]), "scale": placed[i][4], "turned": placed[i][5], "bounds": list(bounds[i]),
                   "paint": ISLANDS[i]["paint"], "shared": i in shared,
                   "polys": [[[round(a, 2) for a in to_pixels(i, q, placed, bounds)] for q in poly] for poly in polys_of[i]]}
               for i in placed}
    counts = {}
    for name, polys in NODES.items():
        pos, nrm, uv, idx, unbaked, comp = [], [], [], [], [], []
        for p in polys:
            r = alias.get(p["i"], p["i"])
            px = [to_pixels(r, remap(p["i"], q, alias, bounds), placed, bounds) for q in p["uv"]]
            st = [(a / SIZE, b / SIZE) for a, b in px]
            base = len(pos)
            pos += list(p["p"])
            nrm += list(p["n"])
            uv += list(st)
            for k in range(1, len(p["p"]) - 1):
                tri = (p["p"][0], p["p"][k], p["p"][k + 1])
                if np.linalg.norm(np.cross(tri[1] - tri[0], tri[2] - tri[0])) > 2e-8:
                    if not p["bake"] or r in shared:
                        unbaked.append(len(idx) // 3)
                    comp.append(p["c"])
                    idx += [base, base + k, base + k + 1]
        arrays[name + "|p"] = np.array(pos, np.float64)
        arrays[name + "|n"] = np.array(nrm, np.float64)
        arrays[name + "|t"] = np.array(uv, np.float64)
        arrays[name + "|i"] = np.array(idx, np.uint32)
        arrays[name + "|u"] = np.array(unbaked, np.uint32)
        arrays[name + "|c"] = np.array(comp, np.uint32)
        counts[name] = len(idx) // 3
    print("triangles", counts, "total", sum(counts.values()))
    with open(os.path.join(work, "parts.json"), "w") as f:
        json.dump(PARTS, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": SIZE, "pad": PAD, "islands": list(islands.values())}, f, default=lambda o: o.item() if hasattr(o, "item") else list(o))
    bake(work, arrays)


def bake(work, arrays, samples=48, distance=0.30):
    scene = bpy.data.scenes.new("_bake")
    previous = bpy.context.window.scene if bpy.context.window else None
    if bpy.context.window:
        bpy.context.window.scene = scene
    image = bpy.data.images.new("_ao", SIZE, SIZE, alpha=False, float_buffer=False)
    image.generated_color = (1, 1, 1, 1)
    material = bpy.data.materials.new("_ao")
    material.use_nodes = True
    node = material.node_tree.nodes.new("ShaderNodeTexImage")
    node.image = image
    material.node_tree.nodes.active = node
    objects = []
    for key in [k for k in arrays if k.endswith("|p")]:
        name = key[:-2]
        p, t, i = arrays[key], arrays[name + "|t"], arrays[name + "|i"].reshape(-1, 3)
        # shared patches have no one place to take occlusion from
        i = np.delete(i, arrays[name + "|u"].astype(int), axis=0)
        if not len(i):
            continue
        mesh = bpy.data.meshes.new("_ao_" + name)
        mesh.from_pydata([(x, -z, y) for x, y, z in p], [], i.tolist())
        layer = mesh.uv_layers.new(name="UVMap")
        for poly in mesh.polygons:
            for loop in poly.loop_indices:
                vi = mesh.loops[loop].vertex_index
                layer.data[loop].uv = (t[vi, 0], 1 - t[vi, 1])
        mesh.materials.append(material)
        obj = bpy.data.objects.new("_ao_" + name, mesh)
        scene.collection.objects.link(obj)
        objects.append(obj)
    scene.render.engine = "CYCLES"
    scene.cycles.samples = samples
    scene.cycles.device = "CPU"
    scene.render.bake.margin = PAD
    scene.world = bpy.data.worlds.new("_ao")
    scene.world.light_settings.distance = distance
    layer = scene.view_layers[0]
    with bpy.context.temp_override(scene=scene, view_layer=layer):
        for o in objects:
            o.select_set(True, view_layer=layer)
        layer.objects.active = objects[0]
        bpy.ops.object.bake(type="AO", use_clear=False, margin=PAD)
    image.filepath_raw = os.path.join(work, "ao.png")
    image.file_format = "PNG"
    image.save()
    for o in objects:
        mesh = o.data
        bpy.data.objects.remove(o)
        bpy.data.meshes.remove(mesh)
    bpy.data.materials.remove(material)
    bpy.data.images.remove(image)
    if previous:
        bpy.context.window.scene = previous
    bpy.data.scenes.remove(scene)
    print("baked", os.path.join(work, "ao.png"))


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "m1a2_interior"))

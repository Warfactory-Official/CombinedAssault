"""The walkable inside of the Nimitz: hangar bay, fantail, forecastle, second deck, gallery deck, island rooms.

Everything here is drawn only (interior_* nodes, *_decor materials); players walk on the collider boxes, which skip
the world's blocks (they sit inside the hull).
"""
import math

import numpy as np

import model_nimitz as N
from model_nimitz import (DECK, FLOORS, GALLERY, HANGAR, HANGAR_LADDER, HANGAR_X, HANGAR_Z, M, Mat, OPEN_TOP,
                          OVERHEAD, ROOF, SECOND, SLAB, UNDER, bar, box, cut, cyl, decal, face, floor, guard, half_at,
                          openings, rail, solid, sphere, stairs, tube, v3, wall, yaw)

WALL = Mat("wall")
FLOORM = Mat("floor")
TILE = Mat("tile")
DARK = Mat("dark")
STEEL = Mat("steel")


def I(region):
    return Mat("int", region=region)


def G(region):
    return Mat("glow", region=region)


# stairs between the hangar and the second deck: lane x, foot z, head z
DOWN_STAIRS = ((11.2, 12.6, 0.4, -3.65), (-12.6, -11.2, 0.4, -3.65))


def big(node, mat, name, lo, hi, **kw):
    """Furniture that stops a walker; it stands on something, so its underside is left out."""
    kw.setdefault("skip", ("-y",))
    solid(node, mat, name, lo, hi, world=False, **kw)


def lamp(node, x, y, z, lx=1.4, lz=0.4, colour="lamp"):
    box(node, G(colour), (x - lx / 2, y - 0.06, z - lz / 2), (x + lx / 2, y, z + lz / 2), skip=("+y",))


def sign(node, region, centre, normal, w=3.0):
    _, _, rw, rh = N.INT[region]
    decal(node, I(region), centre, normal, w, w * rh / rw)


def chair(node, x, z, floor_y, facing=0.0, mat=None, back=True):
    mat = mat or I("leather")
    m = yaw(facing)
    base = v3((x, floor_y, z))
    box(node, STEEL, base + (-0.2, 0.0, -0.2), base + (0.2, 0.05, 0.2), skip=("-y",), rot=m, about=base)
    bar(node, STEEL, base + (0, 0.05, 0), base + (0, 0.34, 0), 0.09)
    box(node, mat, base + (-0.27, 0.34, -0.27), base + (0.27, 0.43, 0.25), rot=m, about=base)
    if back:
        box(node, mat, base + (-0.26, 0.43, -0.34), base + (0.26, 1.12, -0.25), rot=m, about=base)
        for s in (-1, 1):
            box(node, STEEL, base + (s * 0.29, 0.6, -0.24), base + (s * 0.34, 0.65, 0.16), rot=m, about=base)


def console(node, x, z, floor_y, facing=0.0, w=1.5, region="console", screen="radar", seat=True):
    """Desk console; `facing` is the way the operator looks."""
    m = yaw(facing)
    base = v3((x, floor_y, z))
    box(node, I("steel"), base + (-w / 2, 0.0, -0.3), base + (w / 2, 0.72, 0.3), rot=m, about=base)
    top = [base + m @ v3(p) for p in ((-w / 2, 0.72, -0.3), (w / 2, 0.72, -0.3), (w / 2, 0.88, 0.02),
                                      (-w / 2, 0.88, 0.02))]
    face(node, I(region), top, (0, 1, 0))
    for s in (-1, 1):   # the cheeks under the sloped top
        face(node, I("steel"), [base + m @ v3((s * w / 2, y, z)) for y, z in ((0.72, -0.3), (0.72, 0.02), (0.88, 0.02))],
             m @ v3((s, 0, 0)))
    box(node, I("steel"), base + (-w / 2, 0.72, 0.02), base + (w / 2, 1.28, 0.3), rot=m, about=base)
    if screen:
        for k in ((-0.24, 0.24) if w > 1.2 else (0.0,)):
            c = base + m @ v3((k * w / 1.5, 1.07, 0.0))
            decal(node, G(screen), c, m @ v3((0, 0, -1)), 0.42, 0.34, lift=0.012)
    c = base + m @ v3((0, 0, -0.72))
    if seat:
        chair(node, c[0], c[2], floor_y, facing, back=True)
    r = np.abs(m @ v3((w / 2, 0, 0))) + np.abs(m @ v3((0, 0, 0.3)))
    M.collide("console", base - (r[0], 0, r[2]), base + (r[0], 1.2, r[2]), world=False)


def pipes(node, a, b, r=0.09, mat=None, n=5):
    cyl(node, mat or STEEL, a, b, r, n=n)


def bulkhead(node, name, axis, at, u0, u1, y0, y1, doors=(), height=2.15, mat=None, thick=0.16):
    """Wall painted both sides, with doorways given as (u from, u to)."""
    holes = [(a, b, y0, min(y0 + height, y1 - 0.05)) for a, b in doors]
    wall(node, name, axis, at, u0 - thick / 2, u1 + thick / 2, y0, y1, thick=thick, holes=holes, mat=mat or WALL,
         jamb=I("steel"))
    for a, b in doors:   # raised coaming and the door swung back against the wall
        for u in (a - 0.07, b + 0.07):
            for s in (-1, 1):
                p = (at + s * (thick / 2 + 0.01), y0, u - 0.06) if axis == "x" else (u - 0.06, y0, at + s * (thick / 2 + 0.01))
                q = (at + s * (thick / 2 + 0.04), y0 + height, u + 0.06) if axis == "x" else (u + 0.06, y0 + height, at + s * (thick / 2 + 0.04))
                box(node, I("steel"), p, q)
        leaf = (height - 0.1) * 0.5                       # as wide as the picture of it, hinged beside the frame
        u = b + 0.16 + leaf / 2
        c = (at + thick / 2, y0 + height / 2, u) if axis == "x" else (u, y0 + height / 2, at + thick / 2)
        if u + leaf / 2 + 0.06 < u1:
            decal(node, I("door"), c, (1, 0, 0) if axis == "x" else (0, 0, 1), leaf, height - 0.1, lift=0.015)


# ------------------------------------------------------------------ the overhead slab (hangar ceiling / gallery floor)

def overhead():
    node = "interior_hangar"
    hx0, hx1 = HANGAR_LADDER[0] - 0.05, HANGAR_LADDER[1] + 0.05
    hole = (hx0, hx1, -61.2, HANGAR_LADDER[3])
    # drawn from below over the hangar, fantail and forecastle
    for u0, v0, u1, v1 in cut((-HANGAR_X, HANGAR_Z[0]), (HANGAR_X, HANGAR_Z[1]), [hole]):
        face(node, DARK, [(u0, OVERHEAD, v0), (u1, OVERHEAD, v0), (u1, OVERHEAD, v1), (u0, OVERHEAD, v1)], (0, -1, 0))
    aft = [-163.8, -156.0, -148.0, HANGAR_Z[0]]
    for z0, z1 in zip(aft, aft[1:]):
        a, b = half_at(z0, 11.0) - 0.3, half_at(z1, 11.0) - 0.3
        face("interior_fantail", DARK, [(-a, OVERHEAD, z0), (a, OVERHEAD, z0), (b, OVERHEAD, z1), (-b, OVERHEAD, z1)],
             (0, -1, 0))
    zs = fore_zs()
    for z0, z1 in zip(zs, zs[1:]):
        a, b = fore_half(z0, OVERHEAD), fore_half(z1, OVERHEAD)
        face("interior_forecastle", DARK, [(-a, OVERHEAD, z0), (a, OVERHEAD, z0), (b, OVERHEAD, z1), (-b, OVERHEAD, z1)],
             (0, -1, 0))
    # the slab itself
    for u0, v0, u1, v1 in cut((-21.4, -163.5), (21.4, HANGAR_Z[1]), [hole]):
        M.collide("overhead", (u0, OVERHEAD, v0), (u1, GALLERY, v1), deck=True, world=False)
    for z0, z1 in zip(zs, zs[1:]):
        w = min(fore_half(z0, OVERHEAD), fore_half(z1, OVERHEAD)) + 0.5
        M.collide("overhead", (-w, OVERHEAD, z0), (w, GALLERY, z1), deck=True, world=False)
    for u, out in ((hx0, 1), (hx1, -1)):
        face(node, I("steel"), [(u, OVERHEAD, hole[2]), (u, OVERHEAD, hole[3]), (u, GALLERY, hole[3]), (u, GALLERY, hole[2])],
             (out, 0, 0))
    face(node, I("steel"), [(hx0, OVERHEAD, hole[2]), (hx1, OVERHEAD, hole[2]), (hx1, GALLERY, hole[2]), (hx0, GALLERY, hole[2])],
         (0, 0, 1))


# ------------------------------------------------------------------ hangar bay

def hangar():
    node = "interior_hangar"
    z0, z1 = HANGAR_Z
    holes = [(a, b, min(zf, zh), max(zf, zh)) for a, b, zf, zh in DOWN_STAIRS + N.ENGINE_HATCHES]
    holes = [(a, b, c, d - 0.45) for a, b, c, d in holes]
    floor(node, FLOORM, "hangar_floor", -HANGAR_X, HANGAR_X, z0 - 0.4, z1 + 0.4, HANGAR, holes=holes, under=DARK,
          edge=I("steel"))
    for (a, b, c, d) in holes:
        guard(node, STEEL, "hangar_rail", (a - 0.05, c), (a - 0.05, d), HANGAR)
        guard(node, STEEL, "hangar_rail", (b + 0.05, c), (b + 0.05, d), HANGAR)
        guard(node, STEEL, "hangar_rail", (a, d + 0.05), (b, d + 0.05), HANGAR)
    for s in (1, -1):
        x = s * HANGAR_X
        gaps = openings(s)
        holes_ = [(a, b, HANGAR, OPEN_TOP) for a, b in gaps]
        for a, c, b, d in cut((z0, HANGAR), (z1, OVERHEAD), holes_):
            face(node, WALL, [(x, c, a), (x, c, b), (x, d, b), (x, d, a)], (-s, 0, 0))
        for a, b in gaps:
            opening(node, s, a, b)
        wall_fittings(node, s, gaps)
    for z, sgn, door in ((z0, 1, (-2.6, 2.6, 4.2)), (z1, -1, (-2.2, 2.2, 3.4))):
        holes_ = [(door[0], door[1], HANGAR, HANGAR + door[2]), (11.5, 13.0, HANGAR, HANGAR + 2.2)]
        wall(node, "hangar_end", "z", z - sgn * 0.2, -HANGAR_X, HANGAR_X, HANGAR, OVERHEAD, thick=0.4, holes=holes_,
             mat=WALL, jamb=I("steel"), node2="interior_fantail" if sgn > 0 else "interior_forecastle")
        for x in (-8.7, 8.7):
            decal(node, I("door"), (x, HANGAR + 1.15, z), (0, 0, sgn), 1.0, 2.2)
        for x in (door[0] - 0.12, door[1] + 0.12):
            box(node, Mat("haz"), (x - 0.1, HANGAR, z - 0.02), (x + 0.1, HANGAR + door[2], z + sgn * 0.1))
        sign(node, "sign_nosmoke", (-8.0, HANGAR + 4.6, z), (0, 0, sgn), 3.6)
        for x in (-13.5, 7.5):
            decal(node, I("firebox"), (x, HANGAR + 1.4, z), (0, 0, sgn), 1.1, 1.1)
    # girders and lamps; the girders stop short of the ladder well
    for z in np.arange(z0 + 4.0, z1 - 1.0, 6.0):
        left = -15.05 if -62.5 < z < -57.0 else -HANGAR_X
        box(node, I("steel"), (left, OVERHEAD - 0.42, z - 0.16), (HANGAR_X, OVERHEAD, z + 0.16), skip=("+y", "+x"))
        for x in (-11.0, -3.8, 3.8, 11.0):
            lamp(node, x, OVERHEAD - 0.02, z + 3.0)
    for x in (-7.4, 0.0, 7.4):
        box(node, I("steel"), (x - 0.13, OVERHEAD - 0.26, z0), (x + 0.13, OVERHEAD, z1), skip=("+y", "-z", "+z"))
    for x in (-13.8, 13.8):
        pipes(node, (x, OVERHEAD - 0.62, z0 + 0.2), (x, OVERHEAD - 0.62, z1 - 0.2), 0.17, I("steel"), 6)
    for n_, z in enumerate((45.0, -35.0, -105.0), 1):
        for s in (1, -1):
            if not any(a - 2 < z < b + 2 for a, b in openings(s)):
                x = s * (HANGAR_X - 0.26)                          # on a board across the frames, between the pipe runs
                box(node, I("white"), (x, 13.38, z - 2.55), (x + s * 0.05, 14.36, z + 2.55))
                sign(node, "sign_bay%d" % n_, (x, 13.87, z), (-s, 0, 0), 5.0)
    bay_doors(node)
    stairs(node, "hangar_ladder", HANGAR_LADDER[0], HANGAR_LADDER[1], HANGAR_LADDER[2], HANGAR_LADDER[3], HANGAR,
           GALLERY, STEEL)
    for a, b, zf, zh in DOWN_STAIRS:
        stairs("interior_second_deck", "second_stair", a + 0.04, b - 0.04, zf, zh, SECOND, HANGAR, STEEL)
    hangar_stores(node)


def opening(node, s, a, b):
    """The reveal through the hull to an elevator, its doors slid back inside."""
    x = s * HANGAR_X
    ha, hb = half_at(a, 11.0), half_at(b, 11.0)
    zs = sorted({a, (a + b) / 2, b} | {z for z in N.hull_stations() if a < z < b})
    for z0, z1 in zip(zs, zs[1:]):
        w0, w1 = half_at(z0, 11.0), half_at(z1, 11.0)
        face(node, FLOORM, [(x, HANGAR, z0), (s * w0, HANGAR, z0), (s * w1, HANGAR, z1), (x, HANGAR, z1)], (0, 1, 0))
        face(node, DARK, [(x, OPEN_TOP, z0), (s * w0, OPEN_TOP, z0), (s * w1, OPEN_TOP, z1), (x, OPEN_TOP, z1)], (0, -1, 0))
    for z, w, out in ((a, ha, 1), (b, hb, -1)):
        face(node, WALL, [(x, HANGAR, z), (s * w, HANGAR, z), (s * w, OPEN_TOP, z), (x, OPEN_TOP, z)], (0, 0, out))
    wmin = min(ha, hb, half_at((a + b) / 2, 11.0))
    M.collide("reveal_floor", (x, HANGAR - SLAB, a), (s * wmin, HANGAR, b), deck=True, world=False)
    guard(node, STEEL, "reveal_rail", (s * (wmin - 0.15), a + 0.1), (s * (wmin - 0.15), b - 0.1), HANGAR)
    box(node, Mat("haz"), (x - s * 0.55, HANGAR + 0.005, a), (x, HANGAR + 0.02, b), skip=("-y",))
    box(node, Mat("haz"), (x - s * 0.06, OPEN_TOP - 0.28, a), (x + s * 0.02, OPEN_TOP, b))
    for z, dirn in ((a, -1), (b, 1)):
        for k in range(2):
            lo = (x - s * (0.18 + 0.17 * k), HANGAR + 0.05, z + dirn * (0.15 + 0.7 * k))
            hi = (x - s * (0.04 + 0.17 * k), OPEN_TOP - 0.3, z + dirn * (4.4 + 0.7 * k))
            if HANGAR_Z[0] + 0.5 < hi[2] < HANGAR_Z[1] - 0.5:
                big(node, Mat("steel"), "hangar_door", lo, hi)


def wall_fittings(node, s, gaps):
    x = s * HANGAR_X

    def clear(z, pad):
        return not any(a - pad < z < b + pad for a, b in gaps)

    for z in np.arange(HANGAR_Z[0] + 2.0, HANGAR_Z[1] - 1.0, 4.0):
        if clear(z, 5.4) and not (s < 0 and -67.0 < z < -56.0):
            box(node, I("steel"), (x - s * 0.22, HANGAR, z - 0.1), (x, OVERHEAD - 0.4, z + 0.1),
                skip=("-y", "+y", "+x" if s > 0 else "-x"))
    z = HANGAR_Z[0]
    for a, b in gaps + [(HANGAR_Z[1], HANGAR_Z[1])]:
        lo, hi = z + 0.3, a - 0.3
        if hi - lo > 3:
            for y, r in ((12.9, 0.12), (13.25, 0.08), (14.55, 0.16)):
                pipes(node, (x - s * 0.34, y, lo), (x - s * 0.34, y, hi), r)
            box(node, I("steel"), (x - s * 0.42, 14.9, lo), (x - s * 0.24, 15.15, hi))
        z = b
    for k, z in enumerate(np.arange(HANGAR_Z[0] + 8.0, HANGAR_Z[1] - 4.0, 13.0)):
        z = HANGAR_Z[0] + 4.0 + 4.0 * round((z - HANGAR_Z[0] - 4.0) / 4.0)       # midway between two frames
        if not clear(z, 6.0) or (s < 0 and -68.0 < z < -55.0):
            continue
        if k % 2:
            decal(node, I("door"), (x, HANGAR + 1.12, z), (-s, 0, 0), 1.05, 2.2)
            lamp(node, x - s * 0.125, 11.0, z, 0.25, 0.5)
        else:
            decal(node, I("firebox"), (x, HANGAR + 1.35, z), (-s, 0, 0), 1.2, 1.2)
            cyl(node, I("red"), (x - s * 0.16, HANGAR + 2.15, z - 0.14), (x - s * 0.16, HANGAR + 2.15, z + 0.14), 0.34, n=10)
            decal(node, I("signs_misc"), (x, HANGAR + 3.3, z), (-s, 0, 0), 2.2, 0.8)


def bay_doors(node):
    """Two fire divisions, their sliding doors stowed against the sides."""
    for z in N.BAY_DOORS:
        for s in (1, -1):
            big(node, Mat("wall"), "bay_door", (s * 11.2, HANGAR, z - 0.42), (s * HANGAR_X, OVERHEAD, z + 0.42))
            box(node, Mat("haz"), (s * 11.1, HANGAR, z - 0.44), (s * 11.35, OVERHEAD - 1.0, z + 0.44))
            for dz in (-0.43, 0.43):
                decal(node, I("door"), (s * 13.9, HANGAR + 1.15, z + dz), (0, 0, math.copysign(1, dz)), 1.1, 2.2)
                decal(node, I("firebox"), (s * 15.6, HANGAR + 1.35, z + dz), (0, 0, math.copysign(1, dz)), 1.0, 1.0)
        big(node, Mat("wall"), "bay_header", (-11.2, OVERHEAD - 0.95, z - 0.42), (11.2, OVERHEAD, z + 0.42))
        box(node, Mat("haz"), (-11.2, OVERHEAD - 1.05, z - 0.44), (11.2, OVERHEAD - 0.93, z + 0.44))
    # conflagration stations watching each bay
    for s, z in ((1, -66.0), (-1, 4.2), (1, 4.2)):
        big(node, Mat("wall"), "conflag", (s * 14.9, 12.3, z), (s * HANGAR_X, 14.9, z + 3.2))
        decal(node, I("white"), (s * 14.9, 12.43, z + 1.6), (-s, 0, 0), 3.2, 0.2)
        decal(node, G("amber"), (s * 14.9, 13.9, z + 1.6), (-s, 0, 0), 2.8, 1.1)
        for dz in (0.2, 1.15, 2.1, 3.0):
            box(node, I("black"), (s * 14.86, 13.3, z + dz - 0.04), (s * 14.9, 14.5, z + dz + 0.04))
        for dz in (0.3, 2.9):
            bar(node, STEEL, (s * HANGAR_X, 11.0, z + dz), (s * 15.0, 12.3, z + dz), 0.18)


def tractor(node, x, z, facing):
    m = yaw(facing)
    base = v3((x, HANGAR, z))
    box(node, I("tractor"), base + (-1.0, 0.35, -1.9), base + (1.0, 1.05, 1.9), rot=m, about=base,
        mats={"+y": I("yellow")})
    box(node, I("yellow"), base + (-0.95, 1.05, -1.85), base + (-0.2, 1.5, -0.4), rot=m, about=base)
    box(node, I("black"), base + (0.15, 1.05, -0.5), base + (0.75, 1.2, 0.1), rot=m, about=base)
    box(node, I("black"), base + (0.15, 1.2, -0.6), base + (0.75, 1.75, -0.48), rot=m, about=base)
    box(node, I("black"), base + (-1.05, 0.55, 1.9), base + (1.05, 0.75, 2.1), rot=m, about=base)
    for sx in (-1.0, 1.0):
        for sz in (-1.2, 1.2):
            a = base + m @ v3((sx * 0.82, 0.46, sz))
            b = base + m @ v3((sx * 1.18, 0.46, sz))
            cyl(node, I("black"), a, b, 0.46, n=10)
    r = np.abs(m @ v3((1.15, 0, 0))) + np.abs(m @ v3((0, 0, 2.0)))
    M.collide("tractor", base - (r[0], 0, r[2]), base + (r[0], 1.5, r[2]), world=False)


def engine_stand(node, x, y, z, along=(0, 0, 1)):
    a = v3(along) / np.linalg.norm(along)
    c = v3((x, y + 1.25, z))
    cyl(node, I("engine"), c - a * 1.6, c - a * 0.4, 0.62, n=12)
    cyl(node, I("steel"), c - a * 0.4, c + a * 0.9, 0.5, n=12)
    cyl(node, I("engine"), c + a * 0.9, c + a * 1.7, 0.5, n=12, r1=0.34)
    cyl(node, I("black"), c - a * 1.72, c - a * 1.6, 0.5, n=12)
    for t in (-1.1, 1.0):
        p = c + a * t
        for s in (-1, 1):
            side = np.cross(a, (0, 1, 0)) * s * 0.75
            bar(node, I("yellow"), p + side * 0.5 - (0, 0.35, 0), p + side - (0, 1.15, 0), 0.14)
            cyl(node, I("black"), p + side - (0, 1.1, 0) - side * 0.1, p + side - (0, 1.1, 0) + side * 0.1, 0.15, n=8)
    for s in (-1, 1):
        side = np.cross(a, (0, 1, 0)) * s * 0.75
        bar(node, I("yellow"), c - a * 1.3 + side - (0, 1.0, 0), c + a * 1.2 + side - (0, 1.0, 0), 0.16)
    r = np.abs(a) * 1.7 + np.abs(np.cross(a, (0, 1, 0))) * 0.85
    M.collide("engine_stand", (x - r[0], y, z - r[2]), (x + r[0], y + 1.9, z + r[2]), world=False)


def crates(node, x, z, floor_y, stack):
    for level in sorted({s[2] for s in stack}):
        here = [s for s in stack if s[2] == level]
        M.collide("crate", (x + min(d - w / 2 for d, _, _, w in here), floor_y + level,
                            z + min(d - w / 2 for _, d, _, w in here)),
                  (x + max(d + w / 2 for d, _, _, w in here), floor_y + level + 1.0,
                   z + max(d + w / 2 for _, d, _, w in here)), world=False)
    for dx, dz, level, size in stack:
        y = floor_y + level * 1.0
        box(node, I("canvas"), (x + dx - size / 2, y, z + dz - size / 2),
            (x + dx + size / 2, y + 1.0, z + dz + size / 2), mats={"+y": I("wood")}, skip=("-y",))
        for ex in (-1, 1):
            box(node, I("olive"), (x + dx + ex * size / 2 - 0.05, y, z + dz - size / 2 - 0.02),
                (x + dx + ex * size / 2 + 0.05, y + 1.012, z + dz + size / 2 + 0.02), skip=("-y",))


def tank_rack(node, x, z, floor_y):
    """Drop tanks cradled two high."""
    for level in (0, 1):
        for k in (-1.0, 0.1, 1.2):
            y = floor_y + 0.55 + level * 1.05
            cyl(node, I("white"), (x + k * 0.9, y, z - 1.9), (x + k * 0.9, y, z + 1.4), 0.38, n=10)
            cyl(node, I("white"), (x + k * 0.9, y, z + 1.4), (x + k * 0.9, y, z + 2.5), 0.38, n=10, r1=0.03)
            cyl(node, I("white"), (x + k * 0.9, y, z - 2.7), (x + k * 0.9, y, z - 1.9), 0.04, n=10, r1=0.38)
    for dz in (-1.4, 0.9):
        for dx in (-1.35, -0.45, 0.55, 1.55):
            box(node, I("yellow"), (x + dx - 0.05, floor_y, z + dz - 0.08), (x + dx + 0.05, floor_y + 2.2, z + dz + 0.08))
        for level in (0.1, 1.15):
            box(node, I("yellow"), (x - 1.4, floor_y + level, z + dz - 0.1), (x + 1.6, floor_y + level + 0.07, z + dz + 0.1))
    M.collide("tank_rack", (x - 1.45, floor_y, z - 2.7), (x + 1.65, floor_y + 2.2, z + 2.5), world=False)


def cart(node, x, z, floor_y, facing=0.0):
    m = yaw(facing)
    base = v3((x, floor_y, z))
    box(node, I("yellow"), base + (-0.65, 0.35, -1.0), base + (0.65, 1.25, 1.0), rot=m, about=base,
        mats={"+x": I("gauges")})
    for sx in (-0.68, 0.68):
        for sz in (-0.65, 0.65):
            cyl(node, I("black"), base + m @ v3((sx - 0.09, 0.28, sz)), base + m @ v3((sx + 0.09, 0.28, sz)), 0.28, n=8)
    bar(node, I("black"), base + m @ v3((0, 0.45, 1.0)), base + m @ v3((0, 0.7, 1.7)), 0.08)
    r = np.abs(m @ v3((0.78, 0, 0))) + np.abs(m @ v3((0, 0, 1.0)))
    M.collide("cart", base - (r[0], 0, r[2]), base + (r[0], 1.25, r[2]), world=False)


def hangar_stores(node):
    """Gear parked along the sides; the middle of the bays stays clear."""
    tractor(node, 14.4, 64.5, 0)
    tractor(node, -14.4, -101.0, 180)
    tractor(node, 14.4, -44.0, 12)
    tractor(node, -14.3, 42.0, 188)
    engine_stand(node, -14.8, HANGAR, -36.4)
    engine_stand(node, -14.8, HANGAR, -30.0)
    engine_stand(node, 14.8, HANGAR, 56.0)
    tank_rack(node, 14.4, -73.6, HANGAR)
    tank_rack(node, 14.4, -8.0, HANGAR)
    tank_rack(node, -14.6, -115.0, HANGAR)
    crates(node, -15.2, 67.6, HANGAR, [(0, 0, 0, 1.1)])
    crates(node, 15.0, -137.4, HANGAR, [(0, 0, 0, 1.4), (-1.6, 0, 0, 1.2)])
    crates(node, -15.1, -137.4, HANGAR, [(0, 0, 0, 1.2), (1.4, 0, 0, 1.2)])
    cart(node, -15.4, 17.0, HANGAR, 8)
    cart(node, 15.3, 3.4, HANGAR, -6)
    cart(node, -15.3, -9.0, HANGAR)
    for x, z in ((15.9, 28.0), (15.9, -48.2), (-15.9, 38.0), (-15.9, -124.5)):
        for k in range(5):
            cyl(node, I("olive" if k % 2 else "red"), (x, HANGAR, z + k * 0.34), (x, HANGAR + 1.35, z + k * 0.34), 0.15, n=8)
        M.collide("bottles", (x - 0.2, HANGAR, z - 0.2), (x + 0.2, HANGAR + 1.35, z + 1.55), world=False)


# ------------------------------------------------------------------ fantail

def fantail():
    node = "interior_fantail"
    z0, z1 = -163.8, HANGAR_Z[0] - 0.4
    zs = [z0, -156.0, -148.0, z1]
    for a, b in zip(zs, zs[1:]):
        wa, wb = half_at(a, 11.0) - 0.35, half_at(b, 11.0) - 0.35
        face(node, FLOORM, [(-wa, HANGAR, a), (wa, HANGAR, a), (wb, HANGAR, b), (-wb, HANGAR, b)], (0, 1, 0))
        w = min(wa, wb)
        M.collide("fantail_floor", (-w, HANGAR - SLAB, a), (w, HANGAR, b), deck=True, world=False)
        for s in (1, -1):
            face(node, WALL, [(s * wa, HANGAR, a), (s * wb, HANGAR, b), (s * wb, OVERHEAD, b), (s * wa, OVERHEAD, a)],
                 (-s, 0, 0))
            M.collide("fantail_side", (s * w, HANGAR - SLAB, a), (s * (w + 1.6), OVERHEAD, b), world=False)
            pipes(node, (s * (wa - 0.25), 14.4, a), (s * (wb - 0.25), 14.4, b), 0.13)
        # the aft bulkhead of the hangar is wider than the fantail's floor
    face(node, FLOORM, [(-16.5, HANGAR, z1), (16.5, HANGAR, z1), (16.5, HANGAR, z1 + 0.4), (-16.5, HANGAR, z1 + 0.4)], (0, 1, 0))
    for s in (1, -1):
        face(node, WALL, [(s * 16.5, HANGAR, z1), (s * (half_at(z1, 11.0) - 0.35), HANGAR, z1),
                          (s * (half_at(z1, 11.0) - 0.35), OVERHEAD, z1), (s * 16.5, OVERHEAD, z1)], (0, 0, -1))
    for z in (-159.0, -150.5, -142.5):
        box(node, I("steel"), (-18.7, OVERHEAD - 0.36, z - 0.14), (18.7, OVERHEAD, z + 0.14), skip=("+y",))
        for x in (-12.0, -4.0, 4.0, 12.0):
            lamp(node, x, OVERHEAD - 0.02, z + 3.0)
    # the jet shop: an engine on the run-up stand, nozzle to the stern opening
    engine_stand(node, 7.6, HANGAR, -155.0, along=(0, 0, -1))
    engine_stand(node, -7.6, HANGAR, -153.5, along=(0, 0, -1))
    for x in (7.6, -7.6):
        box(node, Mat("haz"), (x - 1.3, HANGAR + 0.005, -160.5), (x + 1.3, HANGAR + 0.02, -160.1), skip=("-y",))
    big(node, Mat("wall"), "booth", (-16.8, HANGAR, -147.6), (-13.0, HANGAR + 2.6, -145.0))
    decal(node, I("gauges"), (-13.0, HANGAR + 1.3, -146.3), (1, 0, 0), 2.2, 1.3)
    decal(node, G("green"), (-13.0, HANGAR + 2.25, -146.3), (1, 0, 0), 0.3, 0.2)
    crates(node, 15.2, -145.0, HANGAR, [(0, 0, 0, 1.3), (0, 1.5, 0, 1.1)])
    cart(node, 11.6, -142.6, HANGAR)
    for k in range(7):
        x = -16.4 + k * 0.82
        cyl(node, I("olive"), (x, HANGAR, -141.0), (x, HANGAR + 1.1, -141.0), 0.36, n=10)
    M.collide("drums", (-16.8, HANGAR, -141.4), (-11.1, HANGAR + 1.1, -140.6), world=False)
    reel = (half_at(-156.0, 11.0) + half_at(-148.0, 11.0)) / 2 - 0.35            # the side wall there
    for s in (1, -1):
        cyl(node, I("red"), (s * (reel - 0.5), HANGAR + 1.3, -152.0), (s * (reel + 0.05), HANGAR + 1.3, -152.0), 0.75, n=12)


# ------------------------------------------------------------------ forecastle

def fore_zs():
    return [HANGAR_Z[1] + 0.4, 80.0, 90.0, 100.0, 108.0, 116.0, 123.0, 130.0, 136.0, 142.0, 147.0, 151.0]


def fore_half(z, y):
    # never outside the skin where the overhang begins below the overhead
    top = min(N.hull_top(1, z), N.hull_top(-1, z))
    return max(min(half_at(z, y), half_at(z, top)) - 0.4, 0.35)


def wall_cabinet(node, s, z, picture):
    """A cabinet on the forecastle's curving side, deep enough that its back stays in the skin."""
    y = HANGAR + 1.45
    along = (fore_half(z + 0.6, y) - fore_half(z - 0.6, y)) / 1.2
    inward = v3((-s, 0, along)) / math.hypot(1, along)
    turn = np.column_stack((inward, (0, 1, 0), np.cross(inward, (0, 1, 0))))
    c = v3((s * fore_half(z, y), y, z))
    box(node, I("steel"), c + (-0.16, -0.55, -0.62), c + (0.17, 0.55, 0.62), rot=turn, about=c, mats={"+x": I(picture)})


def forecastle():
    node = "interior_forecastle"
    zs = fore_zs()
    face(node, FLOORM, [(-16.5, HANGAR, HANGAR_Z[1]), (16.5, HANGAR, HANGAR_Z[1]), (16.5, HANGAR, zs[0]), (-16.5, HANGAR, zs[0])], (0, 1, 0))
    for s in (1, -1):   # the forecastle is wider than the hangar's end bulkhead
        wide = fore_half(zs[0], HANGAR) + 0.45
        face(node, WALL, [(s * 16.5, HANGAR, zs[0]), (s * wide, HANGAR, zs[0]), (s * wide, OVERHEAD, zs[0]),
                          (s * 16.5, OVERHEAD, zs[0])], (0, 0, 1))
        face(node, FLOORM, [(s * 16.5, HANGAR, HANGAR_Z[1]), (s * wide, HANGAR, HANGAR_Z[1]), (s * wide, HANGAR, zs[0]),
                            (s * 16.5, HANGAR, zs[0])], (0, 1, 0))
    levels = (HANGAR, 12.0, OVERHEAD)
    for a, b in zip(zs, zs[1:]):
        wa, wb = fore_half(a, HANGAR), fore_half(b, HANGAR)
        face(node, FLOORM, [(-wa, HANGAR, a), (wa, HANGAR, a), (wb, HANGAR, b), (-wb, HANGAR, b)], (0, 1, 0))
        n = max(1, int(math.ceil((wa - wb) / 2.2)))
        for i in range(n):
            za, zb = a + (b - a) * i / n, a + (b - a) * (i + 1) / n
            w = fore_half((za + zb) / 2, HANGAR)
            M.collide("fore_floor", (-w, HANGAR - SLAB, za), (w, HANGAR, zb), deck=True, world=False)
            for s in (1, -1):
                M.collide("fore_side", (s * w, HANGAR - SLAB, za), (s * (w + 0.9), OVERHEAD, zb), world=False)
        for s in (1, -1):
            for y0, y1 in zip(levels, levels[1:]):
                face(node, WALL, [(s * fore_half(a, y0), y0, a), (s * fore_half(b, y0), y0, b),
                                  (s * fore_half(b, y1), y1, b), (s * fore_half(a, y1), y1, a)], (-s, 0.2, -0.4))
    end = zs[-1]
    face(node, WALL, [(-fore_half(end, HANGAR), HANGAR, end), (fore_half(end, HANGAR), HANGAR, end),
                      (fore_half(end, 12.0), 12.0, end), (-fore_half(end, 12.0), 12.0, end)], (0, 0, -1))
    face(node, WALL, [(-fore_half(end, 12.0), 12.0, end), (fore_half(end, 12.0), 12.0, end),
                      (fore_half(end, OVERHEAD), OVERHEAD, end), (-fore_half(end, OVERHEAD), OVERHEAD, end)], (0, 0, -1))
    M.collide("fore_end", (-3.0, HANGAR, end), (3.0, OVERHEAD, end + 0.6), world=False)
    for z in (76.0, 86.0, 96.0, 106.0, 116.0, 126.0, 136.0):
        w = fore_half(z, OVERHEAD) - 0.1
        box(node, I("steel"), (-w, OVERHEAD - 0.34, z - 0.14), (w, OVERHEAD, z + 0.14), skip=("+y",))
        for x in (-w * 0.5, w * 0.5):
            lamp(node, x, OVERHEAD - 0.02, z + 4.0)
    # anchor gear: wildcats, chain to the hawse pipes, stoppers and bitts
    for s in (1, -1):
        wx, wz = s * 3.3, 125.0
        cyl(node, I("steel"), (wx, HANGAR, wz), (wx, HANGAR + 0.35, wz), 1.5, n=16)
        cyl(node, I("black"), (wx, HANGAR + 0.35, wz), (wx, HANGAR + 0.95, wz), 0.95, n=16)
        cyl(node, I("steel"), (wx, HANGAR + 0.95, wz), (wx, HANGAR + 1.12, wz), 1.2, n=16)
        cyl(node, I("steel"), (wx, HANGAR + 1.12, wz), (wx, HANGAR + 1.75, wz), 0.45, n=12, r1=0.58)
        M.collide("windlass", (wx - 1.2, HANGAR, wz - 1.2), (wx + 1.2, HANGAR + 1.4, wz + 1.2), world=False)
        end = v3((s * (fore_half(144.0, HANGAR) - 0.55), HANGAR + 0.2, 144.0))
        chain(node, v3((wx + s * 0.2, HANGAR + 0.2, wz + 1.4)), end)
        cyl(node, I("black"), end - (0, 0.2, 0), end + (0, 0.25, 0), 0.65, n=12)
        mid = (v3((wx, HANGAR, wz + 1.4)) + end) / 2
        box(node, I("red"), mid - (0.55, 0.0, 0.4), mid + (0.55, 0.42, 0.4))
        chain(node, v3((wx - s * 0.5, HANGAR + 0.2, wz - 1.3)), v3((s * 2.0, HANGAR + 0.2, 116.0)))
        box(node, I("black"), (s * 2.0 - 0.7, HANGAR + 0.005, 114.8), (s * 2.0 + 0.7, HANGAR + 0.04, 116.2), skip=("-y",))
        for z in (84.0, 101.0, 112.0):
            x = s * (fore_half(z, HANGAR) - 1.2)
            box(node, I("black"), (x - 0.35, HANGAR, z - 0.8), (x + 0.35, HANGAR + 0.08, z + 0.8), skip=("-y",))
            for dz in (-0.45, 0.45):
                cyl(node, I("black"), (x, HANGAR, z + dz), (x, HANGAR + 0.6, z + dz), 0.2, n=8)
            M.collide("bitts", (x - 0.35, HANGAR, z - 0.8), (x + 0.35, HANGAR + 0.6, z + 0.8), world=False)
        z = 92.0
        x = s * (fore_half(z, HANGAR) - 1.5)
        cyl(node, I("steel"), (x, HANGAR, z), (x, HANGAR + 1.05, z), 0.5, n=12, r1=0.36)
        cyl(node, I("steel"), (x, HANGAR + 1.05, z), (x, HANGAR + 1.22, z), 0.55, n=12)
        M.collide("capstan", (x - 0.55, HANGAR, z - 0.55), (x + 0.55, HANGAR + 1.2, z + 0.55), world=False)
        crates(node, s * 13.4, 74.0, HANGAR, [(0, 0, 0, 1.3), (0, 1.5, 0, 1.3), (-s * 1.5, 0.4, 0, 1.0)])
    decal(node, I("signs_misc"), (0, 12.8, zs[0] - 0.0), (0, 0, 1), 4.4, 1.6)
    for s in (1, -1):
        # mooring winches and line reels
        for z in (79.0, 107.0):
            x = s * 8.6
            big(node, Mat("steel"), "winch", (x - 1.2, HANGAR, z - 0.8), (x - 0.75, HANGAR + 1.15, z + 0.8))
            big(node, Mat("steel"), "winch", (x + 0.75, HANGAR, z - 0.8), (x + 1.2, HANGAR + 1.15, z + 0.8))
            cyl(node, I("canvas"), (x - 0.75, HANGAR + 0.65, z), (x + 0.75, HANGAR + 0.65, z), 0.52, n=14)
            for dx in (-0.75, 0.75):
                cyl(node, I("black"), (x + dx - 0.05, HANGAR + 0.65, z), (x + dx + 0.05, HANGAR + 0.65, z), 0.68, n=14)
            M.collide("winch_drum", (x - 0.75, HANGAR, z - 0.68), (x + 0.75, HANGAR + 1.3, z + 0.68), world=False)
        # coiled hawsers
        for z in (88.0, 119.0):
            x = s * (fore_half(z, HANGAR) - 2.6)
            for k, r in enumerate((0.85, 0.72, 0.58)):
                ring = [v3((x + r * math.cos(a), HANGAR + 0.06, z + r * math.sin(a))) for a in
                        np.linspace(0, 2 * math.pi, 15)]
                tube(node, I("canvas"), ring, 0.09, n=4)
        for z in (73.0, 97.0, 121.0):                                # forward of these the sides flare too much
            wall_cabinet(node, s, z, "firebox" if int(z) % 2 else "lockers")
        for a, b in zip(zs[:-1], zs[1:]):
            pipes(node, (s * (fore_half(a, 13.4) - 0.3), 13.4, a), (s * (fore_half(b, 13.4) - 0.3), 13.4, b), 0.12)
            pipes(node, (s * (fore_half(a, 14.3) - 0.3), 14.3, a), (s * (fore_half(b, 14.3) - 0.3), 14.3, b), 0.08, I("red"))
        # stanchions carrying the flight deck
        for z in (82.0, 100.0, 118.0):
            x = s * 6.0
            cyl(node, I("steel"), (x, HANGAR, z), (x, OVERHEAD, z), 0.22, n=8, caps=(False, False))
            M.collide("stanchion", (x - 0.22, HANGAR, z - 0.22), (x + 0.22, OVERHEAD, z + 0.22), world=False)


def chain(node, a, b):
    d = b - a
    n = int(np.linalg.norm(d) / 0.42)
    d = d / np.linalg.norm(d)
    side = np.cross(d, (0, 1, 0))
    for i in range(n):
        p = a + d * 0.42 * (i + 0.5)
        flat = i % 2 == 0
        e = side * (0.2 if flat else 0.06)
        up = v3((0, 0.06 if flat else 0.2, 0))
        pts = [p - d * 0.27 - e - up, p + d * 0.27 - e - up, p + d * 0.27 + e - up, p - d * 0.27 + e - up]
        top = [q + up * 2 for q in pts]
        face(node, I("chain"), top, (0, 1, 0))
        for k in range(4):
            j = (k + 1) % 4
            face(node, I("chain"), [pts[k], pts[j], top[j], top[k]], (pts[k] + pts[j]) / 2 - p)


# ------------------------------------------------------------------ second deck

def second_deck():
    node = "interior_second_deck"
    top, ceil = SECOND, HANGAR - SLAB
    w = 18.2
    aft, fwd = N.SECOND_Z
    floor(node, TILE, "second_floor", -w, w, aft, fwd, top, thick=0.5)
    for u0, u1 in ((HANGAR_X, w), (-w, -HANGAR_X)):
        face(node, DARK, [(u0, ceil, aft), (u1, ceil, aft), (u1, ceil, fwd), (u0, ceil, fwd)], (0, -1, 0))
        M.collide("second_ceiling", (u0, ceil, aft), (u1, HANGAR, fwd), world=False)
    # forward of the hangar there is only the forecastle's floor overhead
    ahead = HANGAR_Z[1] + 0.4
    face(node, DARK, [(-HANGAR_X, ceil, ahead), (HANGAR_X, ceil, ahead), (HANGAR_X, ceil, fwd), (-HANGAR_X, ceil, fwd)],
         (0, -1, 0))
    for s in (1, -1):
        face(node, WALL, [(s * w, top, aft), (s * w, top, fwd), (s * w, ceil, fwd), (s * w, ceil, aft)], (-s, 0, 0))
        pipes(node, (s * 17.9, 7.35, aft), (s * 17.9, 7.35, fwd), 0.12)
        pipes(node, (s * 17.6, 7.5, aft), (s * 17.6, 7.5, fwd), 0.07, I("red"))
    face(node, WALL, [(-w, top, fwd), (w, top, fwd), (w, ceil, fwd), (-w, ceil, fwd)], (0, 0, -1))
    M.collide("second_end", (-w, top, fwd), (w, ceil, fwd + 0.4), world=False)
    bulkhead(node, "second_bulkhead", "z", aft - 0.1, -w, w, top, ceil, doors=((-0.9, 0.9),), thick=0.2)
    bulkhead(node, "second_bulkhead", "z", -6.4, -w, w, top, ceil, doors=((-15.4, -13.9), (-0.8, 0.8), (13.9, 15.4)))
    bulkhead(node, "second_bulkhead", "z", 8.0, -w, w, top, ceil, doors=((-9.6, -8.1), (-0.8, 0.8), (8.1, 9.6)))
    bulkhead(node, "second_bulkhead", "z", 40.2, -w, w, top, ceil, doors=((-0.9, 0.9),))
    for z in np.arange(-36.0, fwd - 1.0, 5.5):
        for x in (-12.0, -4.0, 4.0, 12.0):
            if not (-5.0 < z < 1.0 and abs(x) > 9):
                lamp(node, x + 0.4, ceil - 0.01, z, 1.2, 0.3)
    for x in (-7.8, 7.8):
        pipes(node, (x, ceil - 0.16, aft), (x, ceil - 0.16, fwd), 0.11, I("white"))
    cross_passage(node, top)
    mess(node, top)
    berthing(node, top)


def cross_passage(node, y):
    for s in (1, -1):
        big(node, Mat("steel"), "scuttlebutt", (s * 4.2 - 0.3, y, 7.35), (s * 4.2 + 0.3, y + 1.0, 7.9))
        decal(node, I("blue"), (s * 4.2, y + 0.85, 7.35), (0, 0, -1), 0.4, 0.15)
        decal(node, I("firebox"), (s * 6.4, y + 1.5, 7.9), (0, 0, -1), 0.9, 0.9)
        decal(node, I("signs_misc"), (s * 14.0, y + 2.65, -6.3), (0, 0, 1), 1.9, 0.55)
        for k in range(3):
            cyl(node, I("red"), (s * 18.07, y + 0.25, -3.0 + k * 0.45), (s * 18.07, y + 0.95, -3.0 + k * 0.45), 0.13, n=8)
        big(node, Mat("int", region="olive"), "bench", (s * 16.0, y, 1.5), (s * 17.9, y + 0.45, 6.0))
    sign(node, "sign_mess", (0, y + 2.65, 7.9), (0, 0, -1), 2.6)
    sign(node, "sign_berth", (0, y + 2.65, -6.3), (0, 0, 1), 2.6)
    decal(node, I("board"), (-4.5, y + 1.6, -6.3), (0, 0, 1), 2.4, 1.5)


def mess(node, y):
    """Enlisted mess: long tables and benches, and the serving line forward."""
    for z in (12.0, 16.4, 20.8, 25.2):
        for x in (-13.0, -4.8, 4.8, 13.0):
            big(node, Mat("int", region="steel"), "table", (x - 2.4, y + 0.72, z - 0.45), (x + 2.4, y + 0.8, z + 0.45),
                mats={"+y": I("table")}, skip=())
            for dx in (-1.9, 1.9):
                cyl(node, STEEL, (x + dx, y, z), (x + dx, y + 0.72, z), 0.08, n=6, caps=(False, False))
            for dz in (-0.92, 0.92):
                box(node, I("blue"), (x - 2.4, y + 0.38, z + dz - 0.17), (x + 2.4, y + 0.46, z + dz + 0.17))
                for dx in (-1.9, 1.9):
                    box(node, I("steel"), (x + dx - 0.04, y, z + dz - 0.04), (x + dx + 0.04, y + 0.38, z + dz + 0.04))
            for dx in (-1.5, 0.1, 1.4):
                cyl(node, I("red"), (x + dx, y + 0.8, z), (x + dx, y + 0.98, z + 0.0), 0.06, n=6)
    for x0, x1 in ((-17.6, -2.2), (2.2, 17.6)):
        big(node, Mat("steel"), "counter", (x0, y, 31.0), (x1, y + 0.95, 32.0), mats={"+y": I("white")})
        decal(node, I("galley"), ((x0 + x1) / 2, y + 0.5, 31.0), (0, 0, -1), x1 - x0 - 0.4, 0.8)
        bar(node, STEEL, (x0, y + 1.35, 31.05), (x1, y + 1.35, 31.05), 0.07, caps=True)
        for x in np.arange(x0 + 0.8, x1 - 0.4, 2.9):
            bar(node, STEEL, (x, y + 0.95, 31.05), (x, y + 1.35, 31.05), 0.05)
        # ovens, kettles and the extraction hood behind
        big(node, Mat("int", region="gauges"), "range", (x0, y, 38.6), (x1, y + 1.0, 40.1), mats={"+y": I("black")})
        box(node, I("white"), (x0, y + 2.2, 38.4), (x1, y + 2.75, 40.1))
        for x in np.arange(x0 + 1.4, x1 - 1.0, 3.2):
            cyl(node, I("white"), (x, y, 35.6), (x, y + 1.05, 35.6), 0.62, n=12)
            cyl(node, I("steel"), (x, y + 1.05, 35.6), (x, y + 1.15, 35.6), 0.66, n=12)
            M.collide("kettle", (x - 0.62, y, 35.0), (x + 0.62, y + 1.1, 36.2), world=False)
    for s in (1, -1):
        decal(node, I("menu"), (s * 6.0, y + 1.6, 40.09), (0, 0, -1), 3.2, 1.2)
        big(node, Mat("int", region="steel"), "vending", (s * 17.2, y, 9.0), (s * 18.15, y + 2.0, 10.4),
            mats={("-x" if s > 0 else "+x"): I("vending")})
        decal(node, I("tv"), (s * 18.2, y + 2.2, 24.0), (-s, 0, 0), 2.0, 1.15)
        decal(node, I("board"), (s * 18.2, y + 1.6, 17.0), (-s, 0, 0), 2.2, 1.4)
    decal(node, I("patch"), (-5.0, y + 1.8, 8.1), (0, 0, 1), 1.4, 1.4)


def rack(node, x, z, y, curtain_side):
    """A stack of three bunks, its length along z."""
    for dz in (-1.02, 1.02):
        for dx in (-0.47, 0.47):
            box(node, I("steel"), (x + dx - 0.03, y, z + dz - 0.03), (x + dx + 0.03, y + 2.5, z + dz + 0.03))
        box(node, I("steel"), (x - 0.48, y + 0.1, z + dz - 0.02), (x + 0.48, y + 2.45, z + dz + 0.02))
    for k in range(3):
        base = y + 0.22 + k * 0.78
        box(node, I("steel"), (x - 0.48, base, z - 1.0), (x + 0.48, base + 0.14, z + 1.0))
        box(node, I("mattress"), (x - 0.44, base + 0.14, z - 0.97), (x + 0.44, base + 0.28, z + 0.97),
            mats={"+y": I("blanket")})
        box(node, I("white"), (x - 0.3, base + 0.28, z + 0.55), (x + 0.3, base + 0.37, z + 0.9))
    cx = x + curtain_side * 0.5
    for way in (curtain_side, -curtain_side):     # cloth: seen from both sides
        decal(node, I("curtain"), (cx + curtain_side * 0.015, y + 1.22, z - 0.7), (way, 0, 0), 0.55, 1.95, lift=0.003)


def berthing(node, y):
    for z in (-36.9, -31.4, -25.9, -20.4):
        for x, s in ((-16.4, 1), (-12.1, -1), (-11.0, 1), (-6.6, -1), (-5.5, 1), (5.5, -1), (6.6, 1), (11.0, -1),
                     (12.1, 1), (16.4, -1)):
            rack(node, x, z, y, s)
            rack(node, x, z + 2.15, y, s)
        for x0, x1 in ((-16.9, -15.9), (-12.6, -10.5), (-7.1, -5.0), (5.0, 7.1), (10.5, 12.6), (15.9, 16.9)):
            M.collide("rack", (x0, y, z - 1.05), (x1, y + 2.5, z + 3.2), world=False)
    for x0, x1 in ((-17.8, -4.0), (4.0, 17.8)):
        big(node, Mat("int", region="steel"), "lockers", (x0, y, -39.95), (x1, y + 1.9, -39.35),
            mats={"+z": I("lockers")})
    # lounge between the racks and the cross passage
    for s in (1, -1):
        big(node, Mat("int", region="blue"), "sofa", (s * 8.5, y, -14.2), (s * 13.5, y + 0.45, -13.2))
        box(node, I("blue"), (s * 8.5, y + 0.45, -14.35), (s * 13.5, y + 1.05, -14.1))
        big(node, Mat("int", region="steel"), "lounge_table", (s * 9.4, y, -11.8), (s * 12.6, y + 0.5, -10.8),
            mats={"+y": I("wood")})
        decal(node, I("tv"), (s * 11.0, y + 1.75, -6.5), (0, 0, -1), 2.2, 1.25)
        big(node, Mat("int", region="steel"), "washers", (s * 17.0, y, -16.0), (s * 18.15, y + 1.3, -9.0),
            mats={("-x" if s > 0 else "+x"): I("gauges")})


# ------------------------------------------------------------------ gallery deck

def gallery():
    node = "interior_gallery"
    y, c = GALLERY, UNDER
    hole = (HANGAR_LADDER[0] - 0.05, HANGAR_LADDER[1] + 0.05, -61.2, HANGAR_LADDER[3])
    sx0, sx1, sz0, sz1 = N.FDC_STAIR
    hz0 = N.FDC_HOLE[2]
    areas = [(-18.46, 8.06, -66.06, -38.0), (-18.46, 8.06, -38.0, -36.0), (-18.46, 2.06, -36.0, -17.94)]
    for x0, x1, z0, z1 in areas:
        for u0, v0, u1, v1 in cut((x0, z0), (x1, z1), [hole]):
            face(node, TILE, [(u0, y, v0), (u1, y, v0), (u1, y, v1), (u0, y, v1)], (0, 1, 0))
        face(node, DARK, [(x0, c - 0.02, z0), (x1, c - 0.02, z0), (x1, c - 0.02, z1), (x0, c - 0.02, z1)], (0, -1, 0))
    face(node, TILE, [(-31.26, y, -54.46), (-18.44, y, -54.46), (-18.44, y, -46.74), (-31.26, y, -46.74)], (0, 1, 0))
    for u0, v0, u1, v1 in cut((-31.26, -54.46), (-18.44, -46.74), [(sx0, sx1, hz0, sz1)]):
        face(node, DARK, [(u0, c - 0.02, v0), (u1, c - 0.02, v0), (u1, c - 0.02, v1), (u0, c - 0.02, v1)], (0, -1, 0))
    M.collide("vestibule_floor", (-31.2, OVERHEAD, -54.4), (-21.4, GALLERY, -46.8), deck=True, world=False)
    for x in (hole[0] - 0.03, hole[1] + 0.03):
        guard(node, STEEL, "ladder_rail", (x, hole[2]), (x, hole[3] - 0.3), y)
    guard(node, STEEL, "ladder_rail", (hole[0], hole[2] - 0.03), (hole[1], hole[2] - 0.03), y)
    # bulkheads
    bulkhead(node, "gallery_wall", "z", -66.1, -18.4, 8.1, y, c, doors=((-17.5, -15.9),))
    bulkhead(node, "gallery_wall", "z", -17.9, -18.4, 2.1, y, c, doors=((-17.5, -15.9),))
    bulkhead(node, "gallery_wall", "x", 8.1, -66.1, -36.0, y, c)
    bulkhead(node, "gallery_wall", "x", 2.1, -36.0, -17.9, y, c)
    bulkhead(node, "gallery_wall", "x", -18.5, -66.1, -17.9, y, c, doors=((-52.4, -50.6),))
    bulkhead(node, "gallery_wall", "x", -13.9, -66.1, -38.0, y, c, doors=((-46.6, -45.1),))
    bulkhead(node, "gallery_wall", "x", -13.9, -36.0, -17.9, y, c, doors=((-34.8, -33.3),))
    bulkhead(node, "gallery_wall", "z", -38.0, -13.9, 8.1, y, c, doors=((-12.4, -10.9),))
    bulkhead(node, "gallery_wall", "z", -36.0, -13.9, 2.1, y, c, doors=((-1.6, -0.1),))
    for z in (-54.5, -46.7):
        bulkhead(node, "vestibule_wall", "z", z, -31.3, -18.5, y, c)
    bulkhead(node, "vestibule_wall", "x", -31.3, -54.5, -46.7, y, c)
    stairs(node, "fdc_stair", sx0 + 0.04, sx1 - 0.04, sz0, sz1, GALLERY, DECK, STEEL, handrail=False)
    for x in (sx0, sx1):
        bar(node, STEEL, (x, GALLERY + 1.0, sz0), (x, DECK + 1.0, sz1), 0.07, caps=True)
    sign(node, "sign_fdc", (-24.0, y + 1.9, -54.4), (0, 0, 1), 2.4)
    lamp(node, -24.0, c - 0.03, -50.6)
    lamp(node, -29.5, c - 0.03, -53.2, 0.8, 0.3)
    # passage
    for z in np.arange(-63.0, -20.0, 5.0):
        lamp(node, -17.4, c - 0.03, z, 0.35, 1.2)
    for x, r, m in ((-18.2, 0.09, None), (-17.98, 0.06, I("red"))):
        pipes(node, (x, c - 0.22, -66.0), (x, c - 0.22, -18.0), r, m)
    for z in (-56.0, -41.0, -23.0):
        decal(node, I("firebox"), (-18.4, y + 1.35, z), (1, 0, 0), 0.8, 0.8)
    for z in (-48.0, -26.0):
        decal(node, I("signs_misc"), (-14.0, y + 1.7, z), (-1, 0, 0), 1.6, 0.55)
    sign(node, "sign_cdc", (-14.0, y + 2.12, -43.6), (-1, 0, 0), 1.7)
    sign(node, "sign_ready", (-14.0, y + 2.12, -31.8), (-1, 0, 0), 1.7)
    combat_direction(node, y, c)
    ready_room(node, y, c)


def combat_direction(node, y, c_top):
    """CDC: blue-lit consoles facing the status boards aft, the plot table in the middle."""
    c = c_top
    for z in (-62.0, -57.4):
        for x in (-11.4, -7.8, 1.6, 5.2):
            console(node, x, z, y, 180, w=1.7, region="console2", screen="radar")
    for z in (-50.6, -42.4):
        for x in (-8.4, 2.8, 5.8):
            console(node, x, z, y, 180, w=1.7, region="console", screen="screen")
    big(node, Mat("steel"), "plot_table", (-4.6, y, -54.0), (-1.4, y + 0.9, -49.0))
    face(node, G("plot"), [(-4.5, y + 0.91, -53.9), (-1.5, y + 0.91, -53.9), (-1.5, y + 0.91, -49.1), (-4.5, y + 0.91, -49.1)],
         (0, 1, 0))
    for x0, x1, z0, z1 in ((-13.8, 8.0, -66.0, -38.1),):
        face(node, Mat("cdc"), [(x0, y + 0.012, z0), (x1, y + 0.012, z0), (x1, y + 0.012, z1), (x0, y + 0.012, z1)], (0, 1, 0))
        for a, c, b, d in cut((z0, y), (z1, c), [(-46.6, -45.1, y, y + 2.15)]):
            face(node, Mat("cdc"), [(x0 + 0.012, c, a), (x0 + 0.012, c, b), (x0 + 0.012, d, b), (x0 + 0.012, d, a)], (1, 0, 0))
        face(node, Mat("cdc"), [(x1 - 0.012, y, z0), (x1 - 0.012, y, z1), (x1 - 0.012, c_top, z1), (x1 - 0.012, c_top, z0)], (-1, 0, 0))
        face(node, Mat("cdc"), [(x0, y, z0 + 0.012), (x1, y, z0 + 0.012), (x1, c_top, z0 + 0.012), (x0, c_top, z0 + 0.012)], (0, 0, 1))
        for a, c, b, d in cut((x0, y), (x1, c_top), [(-12.4, -10.9, y, y + 2.15)]):
            face(node, Mat("cdc"), [(a, c, z1 - 0.012), (b, c, z1 - 0.012), (b, d, z1 - 0.012), (a, d, z1 - 0.012)], (0, 0, -1))
    for x in (-10.6, -3.0, 4.6):
        decal(node, G("blue"), (x, y + 1.55, -66.0), (0, 0, 1), 5.8, 1.5)
    for z in (-60.0, -48.0):
        decal(node, I("status"), (8.0, y + 1.45, z), (-1, 0, 0), 4.0, 1.7)
    for z in (-63.0, -55.0, -47.0, -40.5):
        for x in (-9.5, -1.0, 5.5):
            lamp(node, x, c_top - 0.03, z, 0.8, 0.25, "bluelamp")
    for x in (-13.0, 7.2):
        pipes(node, (x, c_top - 0.18, -66.0), (x, c_top - 0.18, -38.0), 0.1)


def ready_room(node, y, c):
    """Squadron ready room: high-backed chairs facing the board aft."""
    for z in (-31.4, -29.2, -27.0, -24.8):
        for x in (-10.8, -9.9, -9.0, -6.6, -5.7, -4.8, -2.4, -1.5):
            chair(node, x, z, y, 180, I("leather"))
            box(node, I("white"), (x - 0.18, y + 0.98, z + 0.34), (x + 0.18, y + 1.14, z + 0.37))
        for x0, x1 in ((-11.15, -8.65), (-6.95, -4.45), (-2.75, -1.15)):
            M.collide("ready_chairs", (x0, y, z - 0.3), (x1, y + 1.1, z + 0.36), world=False)
    decal(node, I("board"), (-8.8, y + 1.45, -35.9), (0, 0, 1), 4.0, 1.7)
    decal(node, I("tv"), (-4.4, y + 1.55, -35.9), (0, 0, 1), 2.4, 1.35)
    decal(node, I("patch"), (-13.0, y + 1.6, -35.9), (0, 0, 1), 1.1, 1.1)
    decal(node, I("status"), (2.0, y + 1.45, -27.0), (-1, 0, 0), 4.2, 1.7)
    big(node, Mat("steel"), "coffee", (-6.0, y, -19.0), (-1.0, y + 0.95, -18.05), mats={"+y": I("wood")})
    for x in (-5.2, -4.4, -2.0):
        cyl(node, I("steel"), (x, y + 0.95, -18.5), (x, y + 1.35, -18.5), 0.16, n=8)
    big(node, Mat("int", region="steel"), "ready_lockers", (-13.6, y, -19.2), (-8.0, y + 1.9, -18.05),
        mats={"-z": I("lockers")})
    big(node, Mat("int", region="steel"), "duty_desk", (-0.4, y, -34.4), (1.9, y + 1.0, -33.4), mats={"+y": I("wood")})
    for z in (-33.0, -28.0, -23.0):
        for x in (-10.0, -3.0):
            lamp(node, x, c - 0.03, z, 1.4, 0.35)


# ------------------------------------------------------------------ island rooms

def island_rooms():
    node = "interior_island"
    f = FLOORS
    for i in range(5):
        x0, x1, z0, z1 = N.LEVELS[i]
        ceil = (f + (ROOF,))[i + 1] - SLAB
        for z in (z0 + 4.0, (z0 + z1) / 2, z1 - 4.0):
            lamp(node, -28.4, ceil - 0.01, z, 1.3, 0.35, "red" if i == 1 else "lamp")
        pipes(node, (-32.3, ceil - 0.08, z0 + 0.4), (-32.3, ceil - 0.08, z1 - 0.4), 0.08)
    # flight deck control: the table with the model flight deck, boards of the deck edge
    y = f[0]
    x0, x1, z0, z1 = N.LEVELS[0]
    sx0, sx1, sz0, sz1 = N.FDC_HOLE
    for u0, v0, u1, v1 in cut((x0 + 0.26, z0 + 0.26), (x1 - 0.26, z1 - 0.26), [(sx0 - 0.04, sx1 + 0.04, sz0, sz1)]):
        face(node, TILE, [(u0, y + 0.02, v0), (u1, y + 0.02, v0), (u1, y + 0.02, v1), (u0, y + 0.02, v1)], (0, 1, 0))
    big(node, Mat("steel"), "ouija", (-28.6, y, -58.2), (-25.8, y + 0.95, -53.0))
    face(node, I("ouija"), [(-28.5, y + 0.96, -58.1), (-28.5, y + 0.96, -53.1), (-25.9, y + 0.96, -53.1), (-25.9, y + 0.96, -58.1)],
         (0, 1, 0), uvs=[N.region_uv(I("ouija"), s, t) for s, t in ((0, 1), (1, 1), (1, 0), (0, 0))])
    decal(node, I("status"), (-28.4, y + 1.85, -67.7), (0, 0, 1), 4.4, 1.8)
    decal(node, I("board"), (-28.0, y + 1.8, -40.26), (0, 0, -1), 3.6, 1.7)
    console(node, -33.6, -45.0, y, -90, w=1.8, screen="screen")
    console(node, -33.6, -48.0, y, -90, w=1.8, screen="radar")
    sign(node, "sign_fdc", (-31.0, y + 2.75, -40.26), (0, 0, -1), 2.2)
    chair(node, -25.2, -50.4, y, -90)
    # electronics spaces
    y = f[1]
    for z in (-66.0, -63.9):
        for x in (-30.6, -29.2, -27.8, -26.4):
            big(node, Mat("steel"), "rack_cab", (x - 0.62, y, z - 0.45), (x + 0.62, y + 2.2, z + 0.45),
                mats={"+z": I("rack"), "-z": I("rack")})
    for z in (-54.0, -50.4, -46.8):
        console(node, -26.2, z, y, 90, w=1.8, region="console2", screen="screen")
    big(node, Mat("steel"), "rack_cab", (-31.6, y, -55.0), (-30.4, y + 2.2, -45.0), mats={"+x": I("rack"), "-x": I("rack")})
    # flag bridge
    y = f[2]
    for x in (-34.0, -31.6, -29.2, -26.8):
        console(node, x, -40.6, y, 0, w=1.8, region="console2", screen="radar", seat=x != -26.8)
    for z in (-45.0, -49.0, -53.0):
        console(node, -24.9, z, y, 90, w=1.8, screen="screen", seat=False)
    chair(node, -26.0, -43.0, y, 0, I("leather"))
    big(node, Mat("steel"), "flag_chart", (-31.0, y, -52.0), (-28.0, y + 0.92, -47.6))
    face(node, I("chart"), [(-30.9, y + 0.93, -51.9), (-28.1, y + 0.93, -51.9), (-28.1, y + 0.93, -47.7), (-30.9, y + 0.93, -47.7)], (0, 1, 0))
    decal(node, I("status"), (-28.4, y + 2.15, -66.9), (0, 0, 1), 4.4, 1.8)
    navigation_bridge(node, f[3])
    pri_fly(node, f[4])


def ship_control_console(node, x, y, front):
    """The helm and lee helm in one: two touch displays, a small steering wheel under them, engine order levers."""
    black, grey = I("black"), I("steel")
    near, far = front - 0.62, front - 0.04
    box(node, grey, (x - 1.0, y, near + 0.1), (x + 1.0, y + 0.76, far))
    box(node, black, (x - 1.02, y, near + 0.08), (x + 1.02, y + 0.09, far - 0.012), skip=("-y",))
    lip, crest = (y + 0.76, near), (y + 1.06, near + 0.36)
    face(node, black, [(x - 1.05, lip[0], lip[1]), (x + 1.05, lip[0], lip[1]), (x + 1.05, crest[0], crest[1]),
                       (x - 1.05, crest[0], crest[1])], (0, 1, -1))
    face(node, grey, [(x - 1.05, crest[0], crest[1]), (x + 1.05, crest[0], crest[1]), (x + 1.05, crest[0], far),
                      (x - 1.05, crest[0], far)], (0, 1, 0))
    for s in (-1, 1):
        face(node, grey, [(x + s * 1.05, y + 0.76, near), (x + s * 1.05, y + 1.06, near + 0.36),
                          (x + s * 1.05, y + 1.06, far), (x + s * 1.05, y + 0.76, far)], (s, 0, 0))
    face(node, grey, [(x - 1.05, y + 0.76, near), (x + 1.05, y + 0.76, near), (x + 1.05, y + 0.76, far),
                      (x - 1.05, y + 0.76, far)], (0, -1, 0))
    face(node, grey, [(x - 1.05, y + 0.76, far), (x + 1.05, y + 0.76, far), (x + 1.05, y + 1.06, far),
                      (x - 1.05, y + 1.06, far)], (0, 0, 1))
    slope = v3((0, 0.36, -0.3)) / math.hypot(0.36, 0.3)
    for dx in (-0.36, 0.36):
        decal(node, G("helm"), (x + dx, y + 0.91, near + 0.18), slope, 0.62, 0.38, up=(0, 0.3, 0.36), lift=0.012)
    for dx in (-0.9, 0.9):
        for k, colour in enumerate(("green", "amber", "red")):
            decal(node, G(colour), (x + dx, y + 0.8 + k * 0.08, near + 0.048 + k * 0.096), slope, 0.07, 0.05, up=(0, 0.3, 0.36),
                  lift=0.016)
    # the wheel: a small black rim on three flat spokes, raked toward the helmsman
    hub = v3((x, y + 0.74, near - 0.13))
    up = v3((0, math.cos(math.radians(22)), math.sin(math.radians(22))))
    side = v3((1, 0, 0))
    ring = [hub + side * 0.19 * math.cos(t) + up * 0.19 * math.sin(t) for t in np.linspace(0, 2 * math.pi, 21)]
    tube(node, black, ring, 0.024, n=6)
    for t in (0.0, math.pi, 1.5 * math.pi):
        bar(node, grey, hub, hub + side * 0.19 * math.cos(t) + up * 0.19 * math.sin(t), 0.04)
    normal = np.cross(side, up)
    cyl(node, black, hub - normal * 0.015, hub + normal * 0.035, 0.055, n=12)
    bar(node, grey, hub, (x, y + 0.68, near + 0.12), 0.07)
    # engine order levers beside the wheel, and the rudder angle repeater over the displays
    for dx in (-0.74, -0.6):
        top = v3((x + dx, y + 1.07, near + 0.03))
        bar(node, I("white"), (x + dx, y + 0.83, near + 0.1), top, 0.03)
        cyl(node, black, top - (0.045, 0, 0), top + (0.045, 0, 0), 0.034, n=8)
    box(node, black, (x - 0.38, y + 1.06, far - 0.12), (x + 0.38, y + 1.22, far - 0.06))
    decal(node, G("green"), (x, y + 1.14, far - 0.12), (0, 0, -1), 0.5, 0.035, lift=0.008)
    M.collide("helm_console", (x - 1.05, y, near - 0.02), (x + 1.05, y + 1.1, far), world=False)


def navigation_bridge(node, y):
    front = N.LEVELS[3][3] - 0.38
    hx = N.SEATS["helm"][0][0]
    ship_control_console(node, hx, y, front)
    chair(node, N.SEATS["helm"][0][0], N.SEATS["helm"][0][2], y, 0, I("black"))
    for x in (-30.9, -30.2):                                      # radar repeaters on their pedestals
        cyl(node, I("steel"), (x, y, front - 0.35), (x, y + 0.84, front - 0.35), 0.17, n=10)
        box(node, I("steel"), (x - 0.27, y + 0.84, front - 0.62), (x + 0.27, y + 0.93, front - 0.08))
        decal(node, G("radar"), (x, y + 0.93, front - 0.39), (0, 1, 0), 0.42, 0.42, up=(0, 0, 1), lift=0.012)
        box(node, I("black"), (x - 0.24, y + 0.93, front - 0.14), (x + 0.24, y + 1.12, front - 0.09), skip=("-y",))
    console(node, -32.4, front - 0.3, y, 0, w=1.8, screen="radar", seat=False)
    console(node, -34.5, front - 0.3, y, 0, w=1.8, region="console2", screen="screen", seat=False)
    console(node, -25.4, front - 0.3, y, 0, w=1.4, screen="screen", seat=False)
    for z in (-45.0, -48.4):
        console(node, -35.9, z, y, -90, w=1.7, screen="radar", seat=False)
    # captain's chair at the port windows, raised
    seat, _, _ = N.SEATS["bridge_2"]
    chair(node, seat[0], seat[2], y, 0, I("leather"))
    box(node, I("steel"), (seat[0] - 0.35, y + 0.03, seat[2] + 0.35), (seat[0] + 0.35, y + 0.09, seat[2] + 0.62))
    big(node, Mat("steel"), "chart_table", (-31.8, y, -52.6), (-28.8, y + 0.92, -50.4))
    face(node, I("chart"), [(-31.7, y + 0.93, -52.5), (-28.9, y + 0.93, -52.5), (-28.9, y + 0.93, -50.5), (-31.7, y + 0.93, -50.5)], (0, 1, 0))
    for z in (-41.0, -44.6, -48.2):                               # repeaters slung from the deckhead
        box(node, I("steel"), (-30.65, y + 2.95, z - 0.23), (-29.75, N.FLOORS[4] - N.SLAB, z + 0.23),
            skip=("+y",), mats={"-y": I("gauges")})
    decal(node, I("status"), (-28.4, y + 1.7, -65.9), (0, 0, 1), 4.4, 1.7)
    # big-eyes binoculars at the starboard windows
    z = -42.4
    cyl(node, I("steel"), (-35.9, y, z), (-35.9, y + 1.25, z), 0.09, n=8)
    for dz in (-0.18, 0.18):
        cyl(node, I("black"), (-36.05, y + 1.34, z + dz), (-35.75, y + 1.34, z + dz), 0.1, n=8)


def pri_fly(node, y):
    """Primary flight control: the air boss and mini boss over the landing area."""
    inboard = N.LEVELS[4][1] - 0.4
    for z in (-43.4, -46.8, -50.2, -53.6):
        console(node, inboard - 0.3, z, y, 90, w=1.9, region="console2" if int(z) % 2 else "console", screen="screen",
                seat=False)
    for z in (-45.1, -51.9):
        chair(node, inboard - 1.15, z, y, 90, I("leather"))
    console(node, -28.6, -41.4, y, 0, w=2.0, screen="radar")
    console(node, -32.0, -41.4, y, 0, w=2.0, region="console2", screen="screen")
    big(node, Mat("steel"), "boss_board", (-30.8, y, -52.0), (-27.6, y + 0.9, -49.6))
    face(node, I("ouija"), [(-30.7, y + 0.91, -51.4), (-30.7, y + 0.91, -50.2), (-27.7, y + 0.91, -50.2), (-27.7, y + 0.91, -51.4)],
         (0, 1, 0))
    decal(node, I("status"), (-33.0, y + 1.7, -64.14), (0, 0, 1), 4.4, 1.7)
    decal(node, I("board"), (-36.1, y + 1.7, -45.0), (1, 0, 0), 3.4, 1.7)


def build():
    import model_nimitz_gear as gear
    import model_nimitz_compartments as compartments
    import model_nimitz_engineering as engineering
    overhead()
    hangar()
    fantail()
    forecastle()
    second_deck()
    gallery()
    island_rooms()
    engineering.build()
    compartments.build()
    gear.build()

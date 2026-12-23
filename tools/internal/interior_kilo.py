"""Kilo (Project 877) crew interior: the central post under the sail, the bow torpedo room and the crew quarters aft of
the post, each a closed room inside the pressure hull, its ceiling under the surfaced waterline (local y 3.0), so the sea
surface is never drawn inside.

    blender -b --factory-startup --python "$PWD/tools/internal/interior_kilo.py" -- <work dir>
    python tools/internal/interior_kilo_paint.py <work dir>

Frame: pack (x port, y up, z forward). The geometry kit, atlas packing and AO bake come from interior_m1a2.py, on a
2048 sheet (about five times a tank's inside). Writes <work>/mesh.npz, layout.json, parts.json, seats.json, rigs.txt,
ao.png.
"""
import json
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
from interior_m1a2 import (AMBER, GREEN, LIGHT, REDL, R, T, arc, asm, basis, bolts, box, corners, cyl, dial,  # noqa: E402
                           disc, edgebolts, emit, face, island, keys, knob, lamp, newell, norm, paint, panel, rot,
                           stencil, sticker, switch, tube, v3)

SIZE = 2048

# ------------------------------------------------------------------ colours (sRGB)

CREAM = (203, 198, 178)           # painted pressure hull
IVORY = (216, 212, 196)
WAIN = (122, 139, 123)            # lower walls
SEA = (150, 163, 148)             # console fronts
SEAD = (97, 110, 100)
DECK = (112, 64, 48)              # red-brown deck covering
DECKD = (88, 52, 41)
LINO = (120, 100, 72)
STEEL = (112, 114, 110)
DSTEEL = (58, 60, 60)
RUBBER = (30, 29, 27)
BRASS = (168, 138, 76)
BRONZE = (146, 106, 62)
RED = (166, 42, 32)
YELLOW = (222, 180, 40)
BLUE = (62, 78, 110)
UPHOL = (66, 76, 92)
WOOD = (126, 86, 54)
CANVAS = (150, 136, 98)
LINEN = (206, 204, 192)
TORP = (72, 98, 76)
OLIVE = (100, 104, 72)
SCREEN = (16, 34, 24)
PAPER = (214, 205, 170)
INK = (30, 28, 24)
GLOW = (246, 238, 205)
PIPE_AIR = (96, 128, 158)
PIPE_WATER = (96, 126, 90)


def cream(d=None, **kw):
    return paint(CREAM, "paint", d, **kw)


def sea(d=None, **kw):
    return paint(SEA, "paint", d, **kw)


def sead(d=None, **kw):
    return paint(SEAD, "paint", d, **kw)


def metal(d=None, **kw):
    return paint(DSTEEL, "metal", d, **kw)


def canvas(d=None, **kw):
    return paint(CANVAS, "canvas", d, **kw)


STEELP = paint(STEEL, "metal")
DSTEELP = paint(DSTEEL, "metal")
BLACKP = paint(RUBBER, "rubber")
REDP = paint(RED, "paint")
BRASSP = paint(BRASS, "metal")
CREAMP = paint(CREAM, "paint")
IVORYP = paint(IVORY, "paint")
SEAP = paint(SEA, "paint")
SEADP = paint(SEAD, "paint")
WOODP = paint(WOOD, "paint", [["wood", 6]])
UPHOLP = paint(UPHOL, "vinyl")


# ------------------------------------------------------------------ rooms

class Room:
    """A prismatic compartment: `side` is the port wall from deck edge to ceiling edge, (half width, height)."""

    def __init__(self, node, name, z0, z1, side, ribs):
        self.node, self.name, self.z0, self.z1, self.side, self.ribs = node, name, z0, z1, side, ribs
        self.floor = side[0][1]
        self.ceiling = side[-1][1]

    def half(self, y):
        """Wall half width at height y."""
        return float(np.interp(y, [p[1] for p in self.side], [p[0] for p in self.side]))

    def top(self, x):
        """Ceiling (or upper wall) height over |x|."""
        x = abs(x)
        if x <= self.side[-1][0]:
            return self.ceiling
        pts = self.side[::-1]
        for (xa, ya), (xb, yb) in zip(pts, pts[1:]):
            if xa <= x <= xb:
                return ya + (yb - ya) * (x - xa) / (xb - xa)
        return self.floor

    def outline(self):
        """(x, y) round the room: port deck edge, up the port wall, over, down the starboard wall."""
        return [(x, y) for x, y in self.side] + [(-x, y) for x, y in self.side[::-1]]

    def inner(self, depth):
        """The outline drawn `depth` into the room, both ends kept on the deck."""
        p = [np.array(q, float) for q in self.outline()]
        lines = []
        for a, b in zip(p, p[1:]):
            d = (b - a) / np.linalg.norm(b - a)
            n = np.array((-d[1], d[0]))
            lines.append((a + n * depth, d))
        out = []
        for i in range(len(p)):
            if i in (0, len(p) - 1):
                o, d = lines[0 if i == 0 else -1]
                out.append(o + d * ((self.floor - o[1]) / d[1]))
                continue
            (o0, d0), (o1, d1) = lines[i - 1], lines[i]
            k = np.linalg.solve(np.column_stack([d0, -d1]), o1 - o0)[0]
            out.append(o0 + d0 * k)
        return out


UPPER = ((2.45, -0.1), (2.85, 0.45), (2.95, 1.35), (2.62, 2.12), (1.8, 2.55))
CONTROL = Room("interior_control", "control", 1.6, 11.0, UPPER, (2.62, 3.95, 5.13, 6.3, 7.47, 8.65, 9.83))
QUARTERS = Room("interior_quarters", "quarters", -9.0, 0.6, UPPER, (-7.8, -6.6, -5.4, -4.2, -3.0, -1.8, -0.6))
TORPEDO = Room("interior_torpedo", "torpedo", 18.0, 28.3,
               ((2.35, -2.6), (2.8, -2.05), (2.95, -1.1), (2.6, -0.25), (1.75, 0.25)),
               (19.2, 20.4, 21.6, 22.8, 24.0, 25.2, 26.4))

# seat socket above the deck under it: the rider's thighs then rest 0.42 up, the feet on a rest 0.15 up
RISE = 1.49
# seat -> (room, x, z, facing in degrees from +z towards port, pose)
SEATS = {"helm": (CONTROL, 0.55, 9.2, 0, "drive"), "planesman": (CONTROL, -0.55, 9.2, 0, "sit"),
         "sonar": (CONTROL, 1.35, 6.7, 90, "sit"), "torpedo": (TORPEDO, 0.0, 20.4, 0, "sit"),
         "crew": (QUARTERS, -1.5, -3.6, 0, "sit")}


def seat_pos(name):
    room, x, z, yaw, _ = SEATS[name]
    return np.array((x, room.floor + RISE, z)), yaw


# ------------------------------------------------------------------ small builders

def quad(n, pts, spec, toward):
    face(n, pts, spec, toward=toward)


def frame_of(yaw):
    """Local frame of a station: x = the occupant's left, z = ahead of the occupant."""
    return rot(yaw, 0, 0)


def place(base, m, p):
    return v3(base) + m @ v3(p)


def lbox(n, base, m, c, s, spec, faces=None, ch=0.0, pitch=0.0, skip=()):
    """Box given in a station's local frame."""
    box(n, place(base, m, c), s, spec, faces=faces, r=m @ rot(0, pitch, 0), ch=ch, skip=skip)


@K.primitive("box")
def prism(n, base, m, profile, x0, x1, specs, ends):
    """Convex (z, y) profile in a station frame extruded across x0..x1; specs[i] paints edge i (None: left open).
    Lettering on a face that looks up reads from the occupant's side."""
    a = [place(base, m, (x0, y, z)) for z, y in profile]
    b = [place(base, m, (x1, y, z)) for z, y in profile]
    mid = (sum(a) + sum(b)) / (2 * len(a))
    face(n, a, ends, away=mid)
    face(n, b, ends, away=mid)
    for i, spec in enumerate(specs):
        if spec is None:
            continue
        j = (i + 1) % len(profile)
        pts = [a[i], a[j], b[j], b[i]]
        normal = norm(newell(pts))
        frame = (-m[:, 0], m[:, 2]) if abs(normal[1]) > 0.7 else None
        face(n, pts, spec, away=mid, frame=frame)


def pipe(n, pts, r, colour=CREAM, bands=None, style="paint"):
    tube(n, pts, r, paint(colour, style, [["bands", bands]] if bands else None))


def handwheel(n, c, axis, r, spec=REDP, stem=0.07):
    """Valve wheel facing along axis, its stem running back from it."""
    c, a = v3(c), norm(axis)
    e1, e2 = K.frame_from(a)
    ring = [c + (e1 * math.cos(t) + e2 * math.sin(t)) * r for t in np.linspace(0, 2 * math.pi, 11)[:-1]]
    tube(n, ring, max(0.011, r * 0.1), spec, closed=True)
    for t in (0.0, 2.094, 4.189):
        tube(n, [c, c + (e1 * math.cos(t) + e2 * math.sin(t)) * r], 0.009, spec, caps=False)
    cyl(n, c - a * stem, c + a * 0.015, 0.022, DSTEELP, n=6)


def gauge(n, c, axis, r, needle=0.4, depth=0.045):
    """Round instrument standing off a surface; c is on the surface."""
    c, a = v3(c), norm(axis)
    cyl(n, c + a * 0.001, c + a * depth, r, metal(), n=14, cap1=paint(BRASS, "metal", [dial(0, 0, r * 0.78, needle)], density=1.7))


def lamp_unit(n, c, along="z", length=0.56):
    """Ceiling lamp: c on the ceiling."""
    size = (0.2, 0.065, length) if along == "z" else (length, 0.065, 0.2)
    box(n, (c[0], c[1] - 0.03, c[2]), size, IVORYP, faces={"-y": paint(IVORY, "paint", [
        R(0, 0, size[0] - 0.045, size[2] - 0.045, GLOW, o=1)], density=0.8)}, ch=0.022)


def extinguisher(n, x, y, z, front, label="ОУ-5"):
    """Red bottle on a bracket; y = deck under it."""
    cyl(n, (x, y - 0.004, z), (x, y + 0.5, z), 0.085, paint(RED, "paint", [
        R(0, 0.02, 0.17, 0.15, LIGHT), T(0, 0.055, 0.042, label, RED), T(0, -0.005, 0.03, "CO2", INK)], density=1.4),
        n=12, front=front)
    cyl(n, (x, y + 0.5, z), (x, y + 0.57, z), 0.028, DSTEELP, n=8)
    box(n, (x, y + 0.585, z), (0.07, 0.035, 0.07), BLACKP)


def breather(n, c, normal, label="ИДА-59"):
    """Emergency breathing set: canvas bag hung flat on a wall; c on the wall."""
    a = norm(normal)
    r, u = basis(a)
    m = np.column_stack([r, u, a])
    box(n, v3(c) + a * 0.058, (0.25, 0.34, 0.12), canvas(), r=m, ch=0.045, faces={
        "+z": canvas([R(0, 0.075, 0.2, 0.012, (110, 98, 70)), T(0, -0.015, 0.05, label), R(0, -0.085, 0.14, 0.022, RED)],
                     density=2.3)})
    tube(n, [v3(c) + u * 0.27 + a * 0.004, v3(c) + u * 0.2 + a * 0.07, v3(c) + u * 0.15 + a * 0.06], 0.008, BLACKP)


def mask(n, c, normal):
    """Gas mask on a hook; c on the wall."""
    a = norm(normal)
    r, u = basis(a)
    c = v3(c)
    cyl(n, c - a * 0.003, c + a * 0.07, 0.085, paint((46, 44, 40), "rubber"), n=10, r1=0.055)
    for s in (-1, 1):
        disc(n, c + a * 0.072 + r * s * 0.025 + u * 0.012, a, 0.019, paint((120, 160, 165), "glass"), n=8)
    cyl(n, c + a * 0.05 - u * 0.05, c + a * 0.06 - u * 0.13, 0.032, paint(BRASS, "metal"), n=8)


def footrest(n, base, m, floor, width=0.6, z=0.4):
    lbox(n, base, m, (0, floor + 0.125, z), (width, 0.05, 0.3), metal([["tread", 0, 0, width - 0.06, 0.24]]), ch=0.0)
    for s in (-1, 1):
        lbox(n, base, m, (s * (width / 2 - 0.06), floor + 0.05, z), (0.05, 0.104, 0.22), DSTEELP)


def chair(n, x, z, floor, yaw, rest=True, back=True):
    """Swivel chair the height a rider sits at: cushion top 0.42 over the deck."""
    m = frame_of(yaw)
    base = (x, 0, z)
    disc(n, (x, floor + 0.014, z), (0, 1, 0), 0.23, metal(), n=12)
    cyl(n, (x, floor - 0.003, z), (x, floor + 0.014, z), 0.23, DSTEELP, n=12, caps=False)
    cyl(n, (x, floor + 0.01, z), (x, floor + 0.35, z), 0.055, STEELP, n=10)
    lbox(n, base, m, (0, floor + 0.35, -0.02), (0.44, 0.04, 0.38), metal(), ch=0.0)
    lbox(n, base, m, (0, floor + 0.395, -0.02), (0.46, 0.055, 0.4), UPHOLP, ch=0.024,
         faces={"+y": paint(UPHOL, "vinyl", [["ribs", 5, "u"]])})
    if back:
        lbox(n, base, m, (0, floor + 0.735, -0.222), (0.44, 0.55, 0.07), UPHOLP, ch=0.028, faces={
            "+z": paint(UPHOL, "vinyl", [["ribs", 6, "u"]]), "-z": paint(UPHOL, "vinyl", [panel(0, 0, 0.36, 0.47)])})
        lbox(n, base, m, (0, floor + 0.415, -0.22), (0.2, 0.11, 0.045), metal(), ch=0.0)
    if rest:
        footrest(n, base, m, floor)


def console(n, base, m, floor, width, upright, desk, pedestals, ends=None, back=None, top=1.55):
    """Desk with a raked instrument face behind it. base on the front edge of the desk (y ignored), m its station frame.
    pedestals: [(x centre, width)] legs; the knee holes between stay open."""
    base = (base[0], 0, base[2])
    ends = ends or sead([corners(0.02, 0.006)])
    prism(n, base, m, [(0.0, floor + 0.75), (0.4, floor + 0.75), (0.4, floor + 0.82), (0.025, floor + 0.8),
                       (0.0, floor + 0.785)], -width / 2, width / 2,
          [sead(), None, desk, sea(), sea()], sea())
    prism(n, base, m, [(0.4, floor + 0.75), (0.58, floor + 0.75), (0.58, floor + top), (0.49, floor + top),
                       (0.4, floor + 0.82)], -width / 2, width / 2,
          [sead(), back or sea([panel(0, 0, width - 0.1, top - 0.85)]), sea([corners(0.025, 0.006)]), upright, None], ends)
    for x, w in pedestals:
        lbox(n, base, m, (x, floor + 0.373, 0.33), (w, 0.756, 0.46), sead(), faces={
            "-z": sead([panel(0, 0, w - 0.04, 0.64), knob(0, 0.2, min(0.02, w * 0.2))])})


@K.primitive("box")
def wall_cabinet(n, room, side, front, z0, z1, top, front_spec, spec, fill=1.5, back=2.36):
    """Cabinet against the port (side +1) or starboard wall, its face at |x| = front, `top` above the deck. Up to `fill`
    it runs back to the hull frames, above that only to |x| = back, so the pipe runs pass behind it."""
    f = room.floor
    ys = [f - 0.003] + [y for _, y in room.side if f < y < f + fill] + [f + fill]
    hull = [(room.half(y) - 0.1, y) for y in ys]
    mid = (side * (front + 0.1), f + 0.6, (z0 + z1) / 2)

    def at(x, y, z):
        return (side * x, y, z)

    face(n, [at(front, ys[0], z0), at(front, f + top, z0), at(front, f + top, z1), at(front, ys[0], z1)], front_spec,
         toward=(0, f + top / 2, (z0 + z1) / 2))
    for z, out in ((z0, -1), (z1, 1)):
        face(n, [at(front, ys[0], z)] + [at(x, y, z) for x, y in hull] + [at(front, f + fill, z)], spec,
             toward=(mid[0], mid[1], z + out))
        face(n, [at(front, f + fill, z), at(back, f + fill, z), at(back, f + top, z), at(front, f + top, z)], spec,
             toward=(mid[0], mid[1], z + out))
    for (xa, ya), (xb, yb) in zip(hull, hull[1:]):
        face(n, [at(xa, ya, z0), at(xb, yb, z0), at(xb, yb, z1), at(xa, ya, z1)], spec, away=mid)
    ledge = hull[-1][0]
    face(n, [at(back, f + fill, z0), at(ledge, f + fill, z0), at(ledge, f + fill, z1), at(back, f + fill, z1)], spec,
         toward=(mid[0], f + fill + 1, mid[2]))
    face(n, [at(back, f + fill, z0), at(back, f + top, z0), at(back, f + top, z1), at(back, f + fill, z1)], spec,
         toward=(side * 9, f + top, mid[2]))
    face(n, [at(front, f + top, z0), at(back, f + top, z0), at(back, f + top, z1), at(front, f + top, z1)], spec,
         toward=(mid[0], f + top + 1, mid[2]))


# ------------------------------------------------------------------ shells

def shell(room, floor_paint, wall_paint, roof_paint, caps):
    """Deck, walls, deckhead and the two bulkheads, plus the hull frames. caps = (aft decals, forward decals)."""
    n = room.node
    asm("shell_" + room.name)
    zs = sorted({room.z0, room.z1, *room.ribs})
    cuts = [zs[0]]
    for a, b in zip(zs, zs[1:]):
        cuts.append(b)
    mid_y = (room.floor + room.ceiling) / 2
    x0 = room.side[0][0]
    for k, (a, b) in enumerate(zip(cuts, cuts[1:])):
        zm = (a + b) / 2
        quad(n, [(-x0, room.floor, a), (x0, room.floor, a), (x0, room.floor, b), (-x0, room.floor, b)],
             floor_paint(k, x0 * 2, b - a), (0, mid_y, zm))
        for j, ((xa, ya), (xb, yb)) in enumerate(zip(room.side, room.side[1:])):
            for s in (1, -1):
                quad(n, [(s * xa, ya, a), (s * xb, yb, a), (s * xb, yb, b), (s * xa, ya, b)],
                     wall_paint(j, s, k, b - a, math.hypot(xb - xa, yb - ya)), (0, mid_y, zm))
        xt = room.side[-1][0]
        quad(n, [(-xt, room.ceiling, a), (xt, room.ceiling, a), (xt, room.ceiling, b), (-xt, room.ceiling, b)],
             roof_paint(k, xt * 2, b - a), (0, mid_y, zm))
    for z, toward, decals in ((room.z0, 1, caps[0]), (room.z1, -1, caps[1])):
        face(n, [(x, y, z) for x, y in room.outline()], cream(decals, density=0.7), toward=(0, mid_y, z + toward * 3))
    asm("shell_frames_" + room.name)
    out, inn = room.outline(), room.inner(0.07)
    spec = paint(IVORY, "paint", [bolts([])], density=0.45)
    for z in room.ribs:
        K.CURRENT["id"] = K.new_part(n, "surface")
        K.CURRENT["depth"] += 1
        for i in range(len(out) - 1):
            p, q, r, s = out[i], out[i + 1], inn[i + 1], inn[i]
            centre = (0.0, mid_y)
            quad(n, [(s[0], s[1], z - 0.045), (r[0], r[1], z - 0.045), (r[0], r[1], z + 0.045), (s[0], s[1], z + 0.045)],
                 spec, (centre[0], centre[1], z))
            for side in (-1, 1):
                zz = z + side * 0.045
                quad(n, [(p[0], p[1], zz), (q[0], q[1], zz), (r[0], r[1], zz), (s[0], s[1], zz)], spec,
                     ((p[0] + q[0]) / 2, (p[1] + q[1]) / 2, zz + side))
        K.CURRENT["depth"] -= 1


def hull_walls(lower=WAIN, upper=CREAM, vents=()):
    def paint_for(j, s, k, length, height):
        d = [panel(0, 0, length - 0.1, height - 0.08)]
        if j == 0:
            return paint(lower, "paint", d + [["scuff", 8]], density=0.5)
        if j == 1:
            if (k, s) in vents:
                d.append(["vents", 0, -0.12, 0.42, 0.2, 6])
            return paint(upper, "paint", d + [R(0, -height / 2 + 0.035, length, 0.045, lower)], density=0.55)
        return paint(upper, "paint", d + [corners(0.07, 0.01)], density=0.5)
    return paint_for


def roof_paint(k, width, length):
    return paint(IVORY, "paint", [panel(-width / 4, 0, width / 2 - 0.1, length - 0.1),
                                  panel(width / 4, 0, width / 2 - 0.1, length - 0.1), corners(0.06, 0.009)], density=0.5)


def hatch(room, x, z, toward, label, wheel_side=1):
    """Watertight door in a bulkhead at z, seen from the side `toward` (+1 forward of it, -1 aft of it)."""
    n = room.node
    asm("door_%s_%s" % (room.name, "aft" if toward > 0 else "fwd"))
    y = room.floor + 1.02
    a = v3((0, 0, toward))
    c = v3((x, y, z))
    ring = [c + a * 0.035 + v3((math.cos(t) * 0.55, math.sin(t) * 0.62, 0)) for t in np.linspace(0, 2 * math.pi, 21)[:-1]]
    tube(n, ring, 0.045, paint(IVORY, "paint"), n=6, closed=True)
    leaf = [c + a * 0.05 + v3((math.cos(t) * 0.515, math.sin(t) * 0.585, 0)) for t in np.linspace(0, 2 * math.pi, 21)[:-1]]
    face(n, leaf, paint(SEA, "paint", [["ring", 0, 0, 0.43, 0.02, list(SEAD)], bolts(
        [(0.475 * math.cos(t), 0.545 * math.sin(t)) for t in np.linspace(0, 6.283, 19)[:-1]], 0.011),
        T(0, 0.3, 0.085, label), T(0, -0.31, 0.068, "ЗАДРАИВАТЬ", RED)], density=1.1), toward=c + a)
    for i in range(20):
        j = (i + 1) % 20
        quad(n, [leaf[i], leaf[j], leaf[j] - a * 0.05, leaf[i] - a * 0.05], sead(), c + (leaf[i] + leaf[j] - 2 * c) * 2)
    handwheel(n, c + a * 0.108, a, 0.17, metal(), stem=0.06)
    for t in (0.55, 2.59, 3.69, 5.73):
        p = c + a * 0.062 + v3((math.cos(t) * 0.425, math.sin(t) * 0.49, 0))
        box(n, p, (0.085, 0.036, 0.028), STEELP, r=rot(0, 0, math.degrees(t)))
    for dy in (0.27, -0.27):
        rim = -wheel_side * 0.55 * math.sqrt(1 - (dy / 0.62) ** 2)
        knuckle = c + a * 0.078 + v3((rim, dy, 0))
        cyl(n, knuckle - (0, 0.06, 0), knuckle + (0, 0.06, 0), 0.025, SEADP, n=8)
        box(n, c + a * 0.06 + v3((rim + wheel_side * 0.075, dy, 0)), (0.15, 0.056, 0.02), SEADP)


@K.primitive("box")
def gusset(n, a, b, c, across, spec, thick=0.016):
    """Triangular bracket plate a-b-c, thick along `across`."""
    half = norm(across) * thick / 2
    front = [v3(p) + half for p in (a, b, c)]
    back = [v3(p) - half for p in (a, b, c)]
    mid = sum(front + back) / 6
    face(n, front, spec, away=mid)
    face(n, back, spec, away=mid)
    for i in range(3):
        j = (i + 1) % 3
        face(n, [front[i], front[j], back[j], back[i]], spec, away=mid)


def wall_at(room, side, y):
    """(point on the wall at height y, inward normal, up along the wall) on side +1 port / -1 starboard."""
    for (xa, ya), (xb, yb) in zip(room.side, room.side[1:]):
        if ya <= y <= yb:
            up = norm((side * (xb - xa), yb - ya, 0))
            x = xa + (xb - xa) * (y - ya) / (yb - ya)
            normal = norm((-side * (yb - ya), (xb - xa), 0))
            return v3((side * x, y, 0)), normal, up
    raise ValueError(y)


def wall_runs(room, runs, clear=()):
    """Pipes and cables clipped along both walls, resting on the frames. runs: (height over the deck, radius, colour);
    clear: (side, z0, z1) stretches a run stops short of."""
    asm("wall_runs_" + room.name)
    n = room.node
    for s in (1, -1):
        spans = [(room.z0 - 0.004, room.z1 + 0.004)]
        for side, z0, z1 in clear:
            if side == s:
                spans = [(a, min(b, z0)) for a, b in spans if a < z0] + [(max(a, z1), b) for a, b in spans if b > z1]
        for h, r, colour in runs:
            p, normal, _ = wall_at(room, s, room.floor + h)
            q = p + normal * (0.07 + r + 0.001)
            for a, b in spans:
                rubber = colour == RUBBER
                pipe(n, [(q[0], q[1], a), (q[0], q[1], b)], r, colour, style="rubber" if rubber else "paint")
        lo, hi = min(h for h, _, _ in runs), max(h for h, _, _ in runs)
        for z in room.ribs:
            if any(side == s and z0 <= z <= z1 for side, z0, z1 in clear):
                continue
            p, normal, up = wall_at(room, s, room.floor + (lo + hi) / 2)
            c = p + normal * 0.078 + (0, 0, z)
            box(n, c, (0.014, hi - lo + 0.07, 0.036), DSTEELP, r=np.column_stack([normal, up, np.cross(normal, up)]))


def wall_item(room, side, z, h, kind, text="", runs=()):
    """Something bolted to the upper wall between two frames, h above the deck."""
    n = room.node
    p, a, up = wall_at(room, side, room.floor + h)
    c = v3((p[0], p[1], z))
    along = np.cross(up, a)
    m = np.column_stack([along, up, a])
    if kind == "junction":
        box(n, c + a * 0.048, (0.27, 0.19, 0.1), sead(), r=m, ch=0.02, faces={
            "+z": sead([corners(0.022, 0.007), T(0, 0.022, 0.045, text, LIGHT), lamp(-0.05, -0.048, GREEN, 0.008),
                        knob(0.05, -0.048, 0.016)], density=1.6)})
        above = h > runs[-1][0]
        height, radius = runs[-1] if above else runs[0]
        end = wall_at(room, side, room.floor + height)
        way = -1 if above else 1
        start = c + a * 0.05 + up * way * 0.0957
        straight = start + up * way * 0.035
        tee = v3((end[0][0], end[0][1], z)) + end[1] * (0.07 + radius * 1.5)
        # the conduit tees into the run, so it belongs to the pipework
        box_asm = K.CURRENT["asm"]
        asm("wall_runs_" + room.name)
        tube(n, [start, straight, (straight + tee) / 2 + a * 0.03, tee], 0.018, STEELP, n=6)
        asm(box_asm)
    elif kind == "gauges":
        box(n, c + a * 0.025, (0.4, 0.2, 0.054), cream(), r=m, ch=0.012, faces={"+z": cream([corners(0.015, 0.006)])})
        for k, d in enumerate((-0.095, 0.095)):
            gauge(n, c + a * 0.05 + along * d, a, 0.078, 0.25 + 0.4 * k, depth=0.04)
    elif kind == "phone":
        box(n, c + a * 0.045, (0.17, 0.27, 0.094), metal(), r=m, ch=0.02, faces={
            "+z": metal([keys(0, -0.055, 0.11, 0.08, 3, 3), T(0, 0.095, 0.044, "ТЛФ", LIGHT)], density=1.8)})
        grip = c + a * 0.125 + up * 0.035
        tube(n, [grip - along * 0.075, grip + along * 0.075], 0.017, BLACKP)
        for d in (-0.075, 0.075):
            cyl(n, grip + along * d - a * 0.035, grip + along * d + a * 0.012, 0.031, BLACKP, n=8)
    elif kind == "valve":
        cyl(n, c - a * 0.004, c + a * 0.012, 0.075, STEELP, n=10)
        cyl(n, c - a * 0.002, c + a * 0.075, 0.052, BRASSP, n=10)
        handwheel(n, c + a * 0.11, a, 0.09, REDP if text != "air" else paint(PIPE_AIR, "paint"), stem=0.036)
    elif kind == "placard":
        box(n, c + a * 0.008, (0.5, 0.15, 0.02), paint(LINEN, "paint"), r=m, faces={
            "+z": paint(LINEN, "paint", [R(0, 0, 0.47, 0.12, RED, hollow=1), T(0, 0, 0.062, text, RED)], density=1.5)})
    elif kind == "shelf":
        flat = norm((a[0], 0, 0))
        box(n, c + flat * 0.151, (0.6, 0.03, 0.278), WOODP, r=np.column_stack([along, v3((0, 1, 0)), np.cross(along, (0, 1, 0))]))
        for d in (-0.22, 0.22):
            high, low = wall_at(room, side, c[1] - 0.018), wall_at(room, side, c[1] - 0.16)
            gusset(n, v3((high[0][0], high[0][1], z)) + high[1] * 0.004 + along * d, c + along * d + flat * 0.25 - (0, 0.016, 0),
                   v3((low[0][0], low[0][1], z)) + low[1] * 0.004 + along * d, along, DSTEELP)
        for k, d in enumerate((-0.2, -0.14, -0.08, 0.03, 0.1, 0.2)):
            tall = 0.17 - 0.017 * (k % 3)
            box(n, c + along * d + flat * 0.19 + (0, 0.016 + tall / 2, 0), (0.13, tall, 0.045),
                paint((RED, BLUE, OLIVE, LINEN, BLUE, RED)[k], "paint", [R(0, 0.03, 0.1, 0.012, LINEN)]),
                r=np.column_stack([np.cross((0, 1, 0), along), v3((0, 1, 0)), along]))
    elif kind == "picture":
        box(n, c + a * 0.014, (0.36, 0.3, 0.032), WOODP, r=m, faces={"+z": paint(WOOD, "paint", [["picture", 0, 0, 0.29, 0.23, text]],
                                                                                    density=1.5)})


def bay(room, k):
    """Middle of the k-th stretch between frames."""
    zs = (room.z0,) + tuple(room.ribs) + (room.z1,)
    return (zs[k] + zs[k + 1]) / 2


def wall_fit(room, runs, items):
    for side, k, h, kind, text in items:
        asm("fit_%s_%d_%d" % (room.name, side + 1, k))
        wall_item(room, side, bay(room, k), h, kind, text, runs)


def chamfer_runs(room, side_a, side_b, runs):
    """Cable runs under the upper corner of the deckhead, strapped at every frame."""
    n = room.node
    for s in (1, -1):
        a, b = v3((s * side_a[0], side_a[1], 0)), v3((s * side_b[0], side_b[1], 0))
        d = b - a
        down = norm((-s * abs(d[1]), -abs(d[0]), 0))
        for t, r, colour in runs:
            p = a + d * t + down * (0.07 + r + 0.001)
            pipe(n, [(p[0], p[1], room.z0 - 0.004), (p[0], p[1], room.z1 + 0.004)], r, colour,
                 style="rubber" if colour == RUBBER else "paint")
        lo, hi = min(t for t, _, _ in runs), max(t for t, _, _ in runs)
        wide = (hi - lo) * np.linalg.norm(d) + 0.07
        along = norm(d)
        for z in room.ribs:
            c = a + d * (lo + hi) / 2 + down * 0.078 + (0, 0, z)
            box(n, c, (wide, 0.014, 0.036), DSTEELP, r=np.column_stack([along, down, np.cross(along, down)]))


# ------------------------------------------------------------------ central post

def control_floor(k, width, length):
    d = [edgebolts(0.05, 0.42, 0.012), panel(-width / 4, 0, width / 2 - 0.12, length - 0.1),
         panel(width / 4, 0, width / 2 - 0.12, length - 0.1), ["scuff", 40]]
    if k in (1, 4):
        d += [["plate", -0.2, 0.0, 0.42]]
    return paint(DECKD, "floor", d, density=0.55)


def central_post():
    room = CONTROL
    n, f = room.node, room.floor
    shell(room, control_floor, hull_walls(vents={(1, 1), (5, -1)}), roof_paint, (
        [panel(-1.7, 0.35, 0.9, 0.7), panel(1.75, 0.35, 0.8, 0.7), edgebolts(0.07, 0.4, 0.012)],
        [panel(0.2, -0.8, 2.4, 0.7), edgebolts(0.07, 0.4, 0.012)]))
    hatch(room, 0.0, room.z0, 1, "3 ОТСЕК")
    hatch(room, -1.85, room.z1, -1, "1 ОТСЕК", wheel_side=-1)
    asm("signs_control")
    stencil(n, (0.0, 2.26, room.z0), (0, 0, 1), 1.5, 0.15, "ЦЕНТРАЛЬНЫЙ ПОСТ", CREAM)

    ship_control(room)
    sonar_station(room)
    targeting_station(room)
    periscopes(room)
    ladder(room)
    chart_table(room)
    radio_rack(room)
    switchboards(room)
    air_manifold(room)
    overhead(room)
    asm("extinguisher_cp_a")
    extinguisher(n, 0.9, f, 1.78, (0, 0, 1))
    tube(n, [(0.9, f + 0.3, 1.73), (0.9, f + 0.3, 1.598)], 0.02, DSTEELP)
    asm("breathers_cp")
    breather(n, (-0.83, f + 1.72, room.z0), (0, 0, 1))
    breather(n, (0.83, f + 1.72, room.z0), (0, 0, 1))


def control_yoke(n, f, x):
    """Column and open handwheel standing on the ship control desk (front edge z 9.65) ahead of a seat at x."""
    def deck(z):
        return f + 0.8 + (z - 9.675) / 0.375 * 0.02

    prism(n, (x, 0, 9.65), frame_of(0), [(0.13, deck(9.78) + 0.001), (0.31, deck(9.96) + 0.001), (0.31, deck(9.96) + 0.024),
                                         (0.13, deck(9.78) + 0.024)], -0.1, 0.1,
          [sead(), sead(), sead([corners(0.015, 0.005)], density=1.6), sead()], sead())
    foot = deck(9.87) + 0.0245
    cyl(n, (x, foot, 9.87), (x, f + 0.975, 9.835), 0.03, DSTEELP, n=8)
    cyl(n, (x, foot, 9.87), (x, foot + 0.042, 9.866), 0.054, paint(RUBBER, "rubber", [["bands", 0.012]]), n=10, r1=0.036)
    box(n, (x, f + 0.995, 9.83), (0.11, 0.075, 0.075), sead(), faces={"-z": sead([lamp(0, 0, AMBER, 0.012)], density=1.8)})
    box(n, (x, f + 1.038, 9.83), (0.032, 0.012, 0.032), REDP)
    for s in (1, -1):
        tube(n, [(x + s * 0.045, f + 0.992, 9.83), (x + s * 0.13, f + 0.995, 9.826), (x + s * 0.172, f + 1.025, 9.821),
                 (x + s * 0.178, f + 1.07, 9.817)], 0.022, DSTEELP, n=6)
        tube(n, [(x + s * 0.177, f + 1.045, 9.819), (x + s * 0.17, f + 1.125, 9.813)], 0.028, BLACKP, n=8)


def ship_control(room):
    """The ship control desk the helmsman and the planesman share, facing the forward bulkhead."""
    n, f = room.node, room.floor
    m = frame_of(0)
    base = (0.0, 0, 9.65)
    asm("ship_desk")
    upright = sea([
        # u is to the crew's right (starboard): planesman right, helm left
        R(-0.55, 0.02, 0.92, 0.62, SEAD, o=1), R(0.55, 0.02, 0.92, 0.62, SEAD, o=1),
        dial(-0.78, 0.14, 0.105, 0.35), dial(-0.53, 0.14, 0.105, 0.62), dial(-0.30, 0.17, 0.07, 0.5),
        T(-0.78, -0.002, 0.042, "КУРС", LIGHT), T(-0.53, -0.002, 0.042, "ОБОРОТЫ", LIGHT),
        T(-0.30, 0.055, 0.046, "РУЛЬ", LIGHT),
        ["screen", -0.34, -0.1, 0.25, 0.13, 3], keys(-0.72, -0.13, 0.4, 0.09, 2, 6),
        lamp(-0.92, 0.27, GREEN), lamp(-0.87, 0.27, GREEN), lamp(-0.15, 0.27, AMBER),
        T(-0.55, 0.285, 0.045, "РУЛЕВОЙ", LIGHT),
        dial(0.29, 0.14, 0.105, 0.28), dial(0.62, 0.14, 0.105, 0.55), dial(0.86, 0.17, 0.065, 0.45),
        T(0.29, -0.002, 0.042, "ГЛУБИНА", LIGHT), T(0.62, -0.002, 0.042, "ДИФФЕРЕНТ", LIGHT),
        T(0.86, 0.055, 0.046, "КРЕН", LIGHT),
        ["screen", 0.33, -0.1, 0.25, 0.13, 4], keys(0.72, -0.13, 0.4, 0.09, 2, 6),
        lamp(0.15, 0.27, AMBER), lamp(0.9, 0.27, GREEN), lamp(0.95, 0.27, REDL),
        T(0.55, 0.285, 0.045, "РУЛИ ГЛУБИНЫ", LIGHT),
        dial(-1.13, 0.14, 0.075, 0.7), dial(1.13, 0.14, 0.075, 0.22), lamp(-1.13, -0.02, GREEN), lamp(1.13, -0.02, GREEN),
        switch(-1.13, -0.13, 0.05), switch(1.13, -0.13, 0.05), edgebolts(0.025, 0.2, 0.007)], density=1.5)
    desk = sead([keys(-0.86, 0.02, 0.26, 0.14, 3, 5), keys(-0.25, 0.02, 0.2, 0.14, 3, 4),
                 keys(0.25, 0.02, 0.2, 0.14, 3, 4), keys(0.86, 0.02, 0.26, 0.14, 3, 5),
                 switch(-1.15, 0.05, 0.045), switch(-1.07, 0.05, 0.045), switch(1.07, 0.05, 0.045), switch(1.15, 0.05, 0.045),
                 lamp(-1.11, -0.08, REDL, 0.012), lamp(1.11, -0.08, GREEN, 0.012),
                 knob(-0.06, 0.03, 0.028), knob(0.06, 0.03, 0.028)], density=1.4)
    console(n, base, m, f, 2.5, upright, desk, [(0.0, 0.18), (1.17, 0.16), (-1.17, 0.16)],
            back=sea([panel(-0.62, 0, 1.1, 0.62), panel(0.62, 0, 1.1, 0.62), ["vents", 0.62, -0.1, 0.6, 0.2, 5]]))
    asm("toe_board")
    box(n, (0, f + 0.09, 10.2405), (2.2, 0.184, 0.05), metal([["stripes", 0, 0.06, 2.1, 0.04, list(YELLOW), list(INK)]]))

    for name, seat in (("helm_yoke", "helm"), ("plane_yoke", "planesman")):
        asm(name)
        control_yoke(n, f, SEATS[seat][1])

    asm("mimic_board")
    z = room.z1
    box(n, (0.17, f + 1.93, z - 0.032), (2.16, 0.56, 0.07), metal(), faces={
        "-z": paint((52, 60, 58), "paint", [["mimic", 0, -0.03, 1.9, 0.36], T(0, 0.215, 0.07, "СОСТОЯНИЕ КОРАБЛЯ", LIGHT),
                                           corners(0.03, 0.009)], density=1.4)}, ch=0.02)
    asm("clocks")
    gauge(n, (1.55, f + 1.98, z), (0, 0, -1), 0.14, 0.78, depth=0.06)
    gauge(n, (-1.18, f + 1.93, z), (0, 0, -1), 0.1, 0.1, depth=0.05)
    asm("speaker")
    box(n, (1.88, f + 1.62, z - 0.05), (0.3, 0.22, 0.104), sead(), faces={
        "-z": sead([["vents", -0.04, 0, 0.17, 0.15, 6], lamp(0.11, 0.06, GREEN), knob(0.11, -0.04, 0.022)], density=1.4)}, ch=0.02)


def station_chair(n, name):
    pos, yaw = seat_pos(name)
    room = SEATS[name][0]
    asm("chair_" + name)
    chair(n, pos[0], pos[2], room.floor, yaw)


def sonar_station(room):
    """Hydroacoustics on the port wall; the operator faces it."""
    n, f = room.node, room.floor
    for name in ("helm", "planesman", "sonar"):
        station_chair(n, name)
    m = frame_of(90)
    asm("sonar_desk")
    base = (1.8, 0, 6.7)
    upright = sea([R(0, 0.0, 1.02, 0.66, SEAD, o=1), ["ppi", -0.25, 0.06, 0.19], ["fall", 0.24, 0.1, 0.4, 0.27],
                   T(0, 0.29, 0.046, "ГАК МГК-400 «РУБИКОН»", LIGHT), keys(0.24, -0.12, 0.4, 0.09, 2, 7),
                   knob(-0.45, -0.22, 0.025), knob(-0.31, -0.22, 0.025), switch(-0.14, -0.22, 0.04), switch(-0.06, -0.22, 0.04),
                   lamp(0.12, -0.24, GREEN), lamp(0.19, -0.24, GREEN), lamp(0.26, -0.24, AMBER), lamp(0.33, -0.24, REDL),
                   lamp(0.46, 0.27, GREEN)], density=1.7)
    desk = sead([keys(0.05, 0.03, 0.4, 0.15, 3, 8), ["ball", -0.33, 0.04, 0.05], knob(0.4, 0.06, 0.03), knob(0.4, -0.06, 0.03)],
                density=1.5)
    console(n, base, m, f, 1.08, upright, desk, [(0.49, 0.1), (-0.49, 0.1)])
    asm("sonar_headset")
    cup = place((1.8, 0, 6.7), m, (-0.38, f + 0.8345, 0.3))
    for dx in (-0.05, 0.05):
        cyl(n, cup + (0, -0.014, dx), cup + (0, 0.035, dx), 0.042, BLACKP, n=8)
    tube(n, [cup + (0, 0.02, -0.05), cup + (0, 0.085, -0.025), cup + (0, 0.085, 0.025), cup + (0, 0.02, 0.05)], 0.01, DSTEELP)

    asm("waterfall_unit")
    base = (1.8, 0, 7.9)
    upright = sea([R(0, 0.0, 1.0, 0.66, SEAD, o=1), ["fall", -0.2, 0.06, 0.46, 0.36], ["screen", 0.28, 0.13, 0.32, 0.2, 5],
                   dial(0.2, -0.1, 0.075, 0.6), dial(0.39, -0.1, 0.075, 0.2), T(-0.2, 0.28, 0.042, "ШУМОПЕЛЕНГ", LIGHT),
                   keys(-0.2, -0.2, 0.46, 0.07, 1, 8), T(0.28, 0.285, 0.05, "ДАЛЬНОСТЬ", LIGHT)], density=1.5)
    console(n, base, m, f, 1.02, upright, sead([keys(0, 0.02, 0.5, 0.14, 3, 9), knob(0.38, 0, 0.03)], density=1.3),
            [(0.46, 0.1), (-0.46, 0.1)])

    asm("sonar_rack")
    wall_cabinet(n, room, 1, 1.85, 5.17, 5.93, 1.8, sea([
        panel(0, 0.58, 0.66, 0.48), panel(0, -0.02, 0.66, 0.56), panel(0, -0.62, 0.66, 0.5),
        dial(-0.18, 0.63, 0.08, 0.3), dial(0.03, 0.63, 0.08, 0.66), lamp(0.2, 0.68, GREEN), lamp(0.2, 0.6, AMBER),
        T(0, 0.43, 0.058, "УСИЛИТЕЛИ"), ["vents", 0, -0.62, 0.5, 0.34, 8], keys(0, 0.1, 0.5, 0.11, 2, 8),
        knob(-0.2, -0.16, 0.035), knob(0, -0.16, 0.035), knob(0.2, -0.16, 0.035), corners(0.03, 0.008)], density=1.2),
        sea(density=0.6))


def targeting_station(room):
    """The combat information and targeting desks along the starboard wall, their chairs empty."""
    n, f = room.node, room.floor
    m = frame_of(-90)
    heads = (("БИУС МВУ-110", "ЦЕЛИ"), ("ТОРПЕДНАЯ СТРЕЛЬБА", "ТА"), ("РЛС «ЧИБИС»", "ОБЗОР"))
    for k, (z, (head, sub)) in enumerate(zip((4.4, 5.8, 7.2), heads)):
        asm("fire_desk_%d" % k)
        base = (-1.72, 0, z)
        if k == 0:
            screens = [["screen", -0.26, 0.07, 0.46, 0.34, 7], ["ppi", 0.29, 0.07, 0.17]]
        elif k == 1:
            screens = [["tubes", -0.27, 0.06, 0.5, 0.34], ["screen", 0.3, 0.07, 0.42, 0.3, 6]]
        else:
            screens = [["ppi", -0.28, 0.06, 0.19], dial(0.18, 0.13, 0.085, 0.4), dial(0.42, 0.13, 0.085, 0.8),
                       keys(0.3, -0.05, 0.44, 0.1, 2, 8)]
        upright = sea([R(0, 0.0, 1.2, 0.68, SEAD, o=1)] + screens + [
            T(0, 0.295, 0.048, head, LIGHT), T(-0.46, -0.215, 0.058, sub, LIGHT), keys(0.05, -0.22, 0.56, 0.075, 2, 12),
            lamp(0.44, -0.2, GREEN), lamp(0.5, -0.2, AMBER), lamp(0.55, -0.24, REDL), edgebolts(0.025, 0.2, 0.007)],
            density=1.35)
        desk = sead([keys(-0.18, 0.02, 0.5, 0.16, 3, 10), keys(0.32, 0.02, 0.24, 0.16, 4, 4), knob(-0.53, 0.02, 0.035),
                     R(0.55, 0.02, 0.07, 0.12, RED, o=1)], density=1.3)
        console(n, base, m, f, 1.32, upright, desk, [(0.6, 0.11), (-0.6, 0.11)])
    asm("fire_chairs")
    for z in (4.4, 7.2):
        chair(n, -1.27, z, f, -90, rest=False)
    asm("fire_binders")
    for k, (dz, c) in enumerate(((0.0, RED), (0.06, BLUE), (0.115, OLIVE), (0.17, BLUE))):
        box(n, (-2.255, f + 1.6765 - 0.007 * k, 5.45 + dz), (0.2, 0.25 - 0.014 * k, 0.048), paint(c, "paint", [R(0, 0.03, 0.14, 0.012, LINEN)]))


def periscopes(room):
    n, f = room.node, room.floor
    for name, x, z, r, label in (("attack_periscope", 0.48, 3.64, 0.12, "ПК-8,5"), ("search_periscope", -0.48, 2.88, 0.1, "ПЗНГ-8М")):
        asm(name)
        cyl(n, (x, f - 0.004, z), (x, room.ceiling + 0.004, z), r, paint(STEEL, "metal", density=0.8), n=14, caps=False)
        for y0, y1, rr in ((f - 0.004, f + 0.09, r + 0.085), (room.ceiling - 0.12, room.ceiling + 0.004, r + 0.09)):
            cyl(n, (x, y0, z), (x, y1, z), rr, sead(), n=14, cap0=metal([["ring", 0, 0, rr * 0.8, 0.012, list(STEEL)]]),
                cap1=metal([["ring", 0, 0, rr * 0.8, 0.012, list(STEEL)]]))
        for y in (f + 0.45, f + 1.95):
            cyl(n, (x, y, z), (x, y + 0.06, z), r + 0.025, BRASSP, n=14)
        y = f + 1.5
        box(n, (x, y, z), (r * 2 + 0.1, 0.3, r * 2 + 0.1), sead(), ch=0.04, faces={
            "-z": sead([T(0, 0.09, 0.04, label, LIGHT), knob(-0.06, -0.08, 0.02), knob(0.06, -0.08, 0.02)], density=1.8)})
        cyl(n, (x, y, z - r - 0.045), (x, y, z - r - 0.15), 0.052, metal(), n=10, r1=0.064, cap1=paint(RUBBER, "rubber", [["glint"]]))
        for s in (1, -1):
            hx = x + s * (r + 0.05)
            tube(n, [(hx - s * 0.01, y - 0.06, z), (hx + s * 0.09, y - 0.07, z - 0.02)], 0.022, STEELP)
            tube(n, [(hx + s * 0.085, y - 0.07, z - 0.02), (hx + s * 0.2, y - 0.075, z - 0.045)], 0.031, BLACKP, n=8)
    asm("sensor_mast")
    x, z = 0.0, 6.75
    cyl(n, (x, f - 0.004, z), (x, room.ceiling + 0.004, z), 0.085, paint(STEEL, "metal", [["bands", 0.5]]), n=12, caps=False)
    for y0, y1 in ((f - 0.004, f + 0.07), (room.ceiling - 0.1, room.ceiling + 0.004)):
        cyl(n, (x, y0, z), (x, y1, z), 0.16, sead(), n=12)
    cyl(n, (x + 0.12, f - 0.002, z), (x + 0.12, f + 1.1, z), 0.042, DSTEELP, n=8)
    cyl(n, (x + 0.12, f + 1.1, z), (x + 0.12, f + 1.85, z), 0.025, paint((190, 190, 184), "metal"), n=8)
    box(n, (x + 0.075, f + 1.86, z), (0.14, 0.07, 0.09), DSTEELP)
    pipe(n, [(x + 0.145, f + 0.25, z), (x + 0.2, f + 0.2, z), (x + 0.2, f - 0.004, z)], 0.016, RUBBER, style="rubber")
    asm("periscope_stand")
    disc(n, (0.0, f + 0.004, 3.3), (0, 1, 0), 0.27, metal([["ring", 0, 0, 0.215, 0.01, list(STEEL)], ["radial", 0, 0, 0.27, 12],
                                                           T(0, 0, 0.055, "НЕ ЗАНИМАТЬ", YELLOW)]), n=16)


def ladder(room):
    n, f = room.node, room.floor
    asm("ladder")
    x, z = 0.9, 4.9
    for s in (1, -1):
        tube(n, [(x + s * 0.17, f - 0.004, z), (x + s * 0.17, room.ceiling - 0.0425, z)], 0.025, paint(IVORY, "paint"), n=6)
    for k in range(1, 9):
        y = f + 0.285 * k
        tube(n, [(x - 0.172, y, z), (x + 0.172, y, z)], 0.015, STEELP)
    asm("tower_hatch")
    c = (x, room.ceiling, 4.64)
    cyl(n, (c[0], room.ceiling + 0.004, c[2]), (c[0], room.ceiling - 0.04, c[2]), 0.38, sead(), n=18,
        cap1=sead([["ring", 0, 0, 0.29, 0.016, list(INK)], bolts([(0.335 * math.cos(a), 0.335 * math.sin(a))
                                                                   for a in np.linspace(0, 6.283, 13)[:-1]], 0.011)]))
    handwheel(n, (c[0], room.ceiling - 0.075, c[2] - 0.06), (0, -1, 0), 0.13, REDP, stem=0.036)
    ring = [v3((c[0] + 0.42 * math.cos(t), room.ceiling - 0.012, c[2] + 0.42 * math.sin(t))) for t in np.linspace(0, 6.283, 19)[:-1]]
    tube(n, ring, 0.022, paint(YELLOW, "paint"), closed=True)
    asm("signs_control")
    stencil(n, (0.04, room.ceiling, 4.62), (0, -1, 0), 0.74, 0.12, "ВЫХОД В РУБКУ", IVORY, RED)


def chart_table(room):
    n, f = room.node, room.floor
    asm("chart_table")
    box(n, (1.72, f + 0.43, 2.45), (1.02, 0.866, 1.1), sea(), ch=0.02, faces={
        "-x": sea([panel(-0.26, 0.06, 0.46, 0.6), panel(0.26, 0.06, 0.46, 0.6), R(-0.26, 0.22, 0.16, 0.025, DSTEEL),
                   R(0.26, 0.22, 0.16, 0.025, DSTEEL), T(0, -0.34, 0.058, "КАРТЫ")], density=0.9),
        "+z": sea([panel(0, 0, 0.9, 0.7)], density=0.8)})
    box(n, (1.72, f + 0.887, 2.45), (1.12, 0.05, 1.18), WOODP, ch=0.0, faces={
        "+y": paint(WOOD, "paint", [["chart", 0, 0, 1.02, 1.08], corners(0.02, 0.007)], density=1.5)})
    asm("chart_tools")
    box(n, (1.52, f + 0.919, 2.28), (0.5, 0.012, 0.07), paint(IVORY, "paint", [["ticks", 0, 0, 0.47, 0.05]]), r=rot(32, 0, 0))
    tube(n, [(1.93, f + 0.9215, 2.78), (2.0, f + 0.935, 2.62), (2.09, f + 0.9215, 2.76)], 0.008, BRASSP)
    cyl(n, (2.1, f + 0.9135, 2.1), (2.1, f + 0.975, 2.1), 0.045, paint(RED, "paint"), n=8)
    asm("chart_lamp")
    tube(n, [(2.22, f + 0.9165, 2.98), (2.22, f + 1.38, 2.98), (1.98, f + 1.48, 2.8)], 0.013, DSTEELP)
    cyl(n, (1.99, f + 1.5, 2.81), (1.9, f + 1.4, 2.74), 0.035, sead(), n=10, r1=0.075, cap1=paint(GLOW, "flat"))


def radio_rack(room):
    n, f = room.node, room.floor
    asm("radio_rack")
    for x, w, head, extra in ((-1.34, 0.66, "РАДИОСВЯЗЬ", "radio"), (-2.02, 0.66, "РТР «БРИЗ»", "esm")):
        if extra == "radio":
            d = [dial(-0.16, 0.56, 0.1, 0.3), ["screen", 0.13, 0.57, 0.24, 0.15, 3], keys(0, 0.33, 0.52, 0.12, 2, 9),
                 knob(-0.18, 0.13, 0.04), knob(0, 0.13, 0.04), knob(0.18, 0.13, 0.04), panel(0, -0.2, 0.56, 0.36),
                 ["vents", 0, -0.2, 0.42, 0.22, 6], T(0, -0.02, 0.052, "КВ / УКВ"), lamp(-0.22, -0.53, GREEN),
                 lamp(-0.13, -0.53, GREEN), lamp(-0.04, -0.53, AMBER), switch(0.1, -0.53, 0.05), switch(0.2, -0.53, 0.05)]
        else:
            d = [["ppi", 0, 0.46, 0.18], keys(0, 0.17, 0.52, 0.11, 2, 9), ["fall", 0, -0.08, 0.48, 0.26],
                 knob(-0.18, -0.34, 0.035), knob(0.18, -0.34, 0.035), panel(0, -0.6, 0.56, 0.26),
                 ["vents", 0, -0.6, 0.42, 0.16, 4]]
        box(n, (x, f + 0.95, 1.9), (w, 1.908, 0.608), sea(), ch=0.025, faces={
            "+z": sea(d + [T(0, 0.82, 0.052, head), corners(0.03, 0.008)], density=1.2),
            "-x": sea([panel(0, 0, 0.46, 1.7)], density=0.7), "+x": sea([panel(0, 0, 0.46, 1.7)], density=0.7)})


def switchboards(room):
    n = room.node
    asm("switchboards")
    for k, z in enumerate((9.015, 9.785, 10.555)):
        d = [panel(0, 0.52, 0.62, 0.56), panel(0, -0.14, 0.62, 0.64), panel(0, -0.7, 0.62, 0.36),
             T(0, 0.76, 0.064, ("ЭЛ. ЩИТ 1", "ЭЛ. ЩИТ 2", "АККУМ.")[k])]
        d += [dial(-0.15, 0.56, 0.085, 0.3 + 0.2 * k), dial(0.15, 0.56, 0.085, 0.65 - 0.2 * k), lamp(-0.2, 0.36, GREEN),
              lamp(-0.07, 0.36, GREEN), lamp(0.07, 0.36, AMBER), lamp(0.2, 0.36, REDL)]
        for row in (0.07, -0.27):
            d += [switch(u, row, 0.085) for u in (-0.21, -0.07, 0.07, 0.21)]
        d += [["vents", 0, -0.7, 0.48, 0.24, 5], corners(0.028, 0.008)]
        wall_cabinet(n, room, 1, 2.07, z - 0.385, z + 0.385, 1.8, sea(d, density=1.15), sea(density=0.6))


# columns of the air panel: clear of the hull frames
AIR_COLUMNS = (8.3, 8.9, 9.5)


def air_manifold(room):
    """High pressure air panel on the starboard wall: a gauge over each pair of valves, the air line painted through the
    upper row of wheels and the main ballast blow through the lower."""
    n, f = room.node, room.floor
    front, z0, z1, top = 2.14, 8.0, 9.8, 1.69
    yc = (top - 0.003) / 2
    gauges, upper, lower = 1.34, 0.98, 0.58
    asm("air_manifold")
    # on a starboard face u runs aft
    columns = [-(z - (z0 + z1) / 2) for z in AIR_COLUMNS]
    wall_cabinet(n, room, -1, front, z0, z1, top, sead([
        panel(0, 0.84 - yc, 1.68, 1.24), ["manifold", columns, gauges - yc, upper - yc, lower - yc],
        T(0, 1.575 - yc, 0.072, "ВОЗДУХ ВЫСОКОГО ДАВЛЕНИЯ", LIGHT), ["vents", 0, 0.12 - yc, 1.3, 0.14, 4],
        corners(0.03, 0.009)], density=1.25), sead([corners(0.025, 0.007)], density=0.6))
    for k, z in enumerate(AIR_COLUMNS):
        gauge(n, (-front, f + gauges, z), (1, 0, 0), 0.085, 0.22 + 0.27 * k, depth=0.028)
        for h, spec, label in ((upper, paint(PIPE_AIR, "paint"), "ВВД-%d"), (lower, REDP, "ЦГБ-%d")):
            cyl(n, (-front + 0.001, f + h, z), (-front + 0.014, f + h, z), 0.045, STEELP, n=10)
            handwheel(n, (-front + 0.06, f + h, z), (1, 0, 0), 0.095, spec, stem=0.046)
            stencil(n, (-front, f + h - 0.17, z), (1, 0, 0), 0.2, 0.068, label % (k + 1), SEAD, LIGHT)
    # a riser from each column into one header that leaves through the forward bulkhead
    asm("manifold_pipes")
    y = f + 2.07
    for z in AIR_COLUMNS:
        pipe(n, [(-2.28, f + top + 0.0015, z), (-2.28, y - 0.028, z)], 0.032, PIPE_AIR)
        cyl(n, (-2.28, f + top + 0.001, z), (-2.28, f + top + 0.03, z), 0.052, STEELP, n=10)
    start = AIR_COLUMNS[0] - 0.1
    pipe(n, [(-2.28, y, start), (-2.28, y, room.z1 + 0.004)], 0.048, PIPE_AIR, bands=0.62)
    cyl(n, (-2.28, y, start - 0.035), (-2.28, y, start + 0.004), 0.066, STEELP, n=10)


def overhead(room):
    n = room.node
    top = room.ceiling
    asm("vent_duct")
    cyl(n, (-1.3, top - 0.23, room.z0 - 0.004), (-1.3, top - 0.23, room.z1 + 0.004), 0.15,
        paint(IVORY, "paint", [["bands", 0.78]], density=0.55), n=12, axial=True, front=(0, -1, 0))
    for z in (3.35, 5.7, 8.05, 10.4):
        box(n, (-1.3, top - 0.04, z), (0.1, 0.088, 0.07), DSTEELP)
        box(n, (-1.3, top - 0.395, z + 0.4), (0.2, 0.04, 0.3), sead(), faces={"-y": sead([["vents", 0, 0, 0.15, 0.24, 5]])})
    asm("deckhead_pipes")
    for x, r, col in ((1.22, 0.045, CREAM), (1.36, 0.032, PIPE_WATER), (1.47, 0.025, RED)):
        pipe(n, [(x, top - 0.12, room.z0 - 0.004), (x, top - 0.12, room.z1 + 0.004)], r, col)
    for z in room.ribs:
        box(n, (1.35, top - 0.0755, z), (0.36, 0.009, 0.05), DSTEELP)
    asm("deckhead_valves")
    for x, z in ((1.22, 6.9), (1.36, 3.2)):
        box(n, (x, top - 0.12, z), (0.1, 0.095, 0.12), BRASSP)
        handwheel(n, (x, top - 0.215, z), (0, -1, 0), 0.085, REDP, stem=0.05)
    asm("cable_trays")
    chamfer_runs(room, (2.62, 2.12), (1.8, 2.55), ((0.3, 0.022, RUBBER), (0.37, 0.019, (150, 146, 130)), (0.44, 0.022, RUBBER),
                                                  (0.62, 0.03, CREAM)))
    wall_runs(room, ((1.72, 0.032, CREAM), (1.81, 0.018, RUBBER), (1.88, 0.024, PIPE_WATER)))
    wall_fit(room, ((1.72, 0.032), (1.88, 0.024)), ((1, 0, 1.55, "junction", "ЩР-1"), (1, 1, 2.07, "valve", ""), (1, 2, 1.56, "gauges", ""),
                    (1, 4, 2.05, "placard", "АКУСТИК"), (1, 5, 2.06, "junction", "ЩР-4"),
                    (-1, 0, 2.06, "junction", "ЩР-2"), (-1, 1, 1.25, "phone", ""), (-1, 1, 0.76, "valve", "air"),
                    (-1, 2, 2.06, "gauges", ""), (-1, 3, 2.05, "placard", "СЕКРЕТНО"), (-1, 4, 2.06, "junction", "ЩР-5")))
    asm("lamps_control")
    for z in (2.2, 4.5, 7.0, 9.25):
        for x in (-0.45, 0.45):
            if x > 0 and z == 4.5:
                continue
            lamp_unit(n, (x, top, z))
    asm("alarm_lamp")
    cyl(n, (0.55, top + 0.004, 8.05), (0.55, top - 0.05, 8.05), 0.075, DSTEELP, n=10)
    cyl(n, (0.55, top - 0.05, 8.05), (0.55, top - 0.1, 8.05), 0.05, paint((200, 40, 30), "glass"), n=10, r1=0.032)


# ------------------------------------------------------------------ torpedo room

def torpedo_floor(k, width, length):
    return paint(DECK, "floor", [["hatches", 0, 0, 1.5, length - 0.12], edgebolts(0.05, 0.4, 0.012), ["scuff", 40]],
                 density=0.6)


def torpedo_body(n, x, y, z0, z1, r=0.262):
    """A 533 mm torpedo, tail at z0, nose at z1."""
    length = z1 - 0.75 - (z0 + 0.85)
    cyl(n, (x, y, z0 + 0.85), (x, y, z1 - 0.75), r, paint(TORP, "paint", [
        R(0, length / 2 - 0.22, 2 * math.pi * r, 0.1, YELLOW), R(0, -length / 2 + 0.3, 2 * math.pi * r, 0.045, DSTEEL),
        R(0, 0.35, 2 * math.pi * r, 0.012, DSTEEL), R(0, -0.9, 2 * math.pi * r, 0.012, DSTEEL),
        T(0, 0.9, 0.1, "53-65К", LIGHT)], density=0.8, seam=True), n=12, front=(0, 1, 0), caps=False)
    # one facet count along the whole body: sections thinner than this would be given fewer sides and leave slivers
    cyl(n, (x, y, z1 - 0.75), (x, y, z1 - 0.3), r, paint(TORP, "paint", density=0.7), n=12, r1=r * 0.84, caps=False, front=(0, 1, 0))
    cyl(n, (x, y, z1 - 0.3), (x, y, z1), r * 0.84, paint((146, 60, 44), "paint", density=0.7), n=12, r1=r * 0.25, front=(0, 1, 0))
    cyl(n, (x, y, z0 + 0.07), (x, y, z0 + 0.85), r * 0.2, paint(TORP, "paint", density=0.7), n=12, r1=r, front=(0, 1, 0))
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        box(n, (x + dx * r * 0.6, y + dy * r * 0.6, z0 + 0.5), (r * 0.72 if dx else 0.016, r * 0.72 if dy else 0.016, 0.3),
            paint(TORP, "paint"))
    prop = paint(BRONZE, "metal", [["radial", 0, 0, r * 0.6, 6]])
    for z, rr in ((z0 + 0.2, r * 0.66), (z0 + 0.09, r * 0.58)):
        cyl(n, (x, y, z), (x, y, z + 0.022), rr, prop, n=10)
    cyl(n, (x, y, z0), (x, y, z0 + 0.07), 0.012, BRASSP, n=6, r1=0.03)


def tube_breech(n, x, y, number, opened=0):
    """Inboard end of a torpedo tube standing out of the forward bulkhead; opened = -1 / 1 swings the door that way."""
    z = TORPEDO.z1
    asm("tube_%d" % number)
    cyl(n, (x, y, z + 0.004), (x, y, z - 0.62), 0.33, paint(IVORY, "paint", [["bands", 0.31]], density=0.8), n=16, caps=False)
    cyl(n, (x, y, z - 0.6), (x, y, z - 0.72), 0.375, metal([["bands", 0.06]]), n=16, caps=False)
    disc(n, (x, y, z - 0.72), (0, 0, -1), 0.375, metal(), n=16, r_in=0.266)
    disc(n, (x, y, z - 0.6), (0, 0, 1), 0.375, metal(), n=16, r_in=0.32)
    if not opened:
        cyl(n, (x, y, z - 0.72), (x, y, z - 0.775), 0.315, sea(), n=16, cap1=sea([
            ["ring", 0, 0, 0.255, 0.03, list(SEAD)], bolts([(0.286 * math.cos(a), 0.286 * math.sin(a))
                                                            for a in np.linspace(0, 6.283, 13)[:-1]], 0.013),
            T(0, 0.185, 0.085, str(number), RED), T(0, -0.19, 0.05, "ЗАКРЫТО")], density=1.3))
        cyl(n, (x, y, z - 0.775), (x, y, z - 0.835), 0.105, sead(), n=12, r1=0.07)
        handwheel(n, (x, y, z - 0.885), (0, 0, -1), 0.125, BRASSP, stem=0.052)
    else:
        cyl(n, (x, y, z - 0.72), (x, y, z - 0.04), 0.275, paint((104, 54, 40), "metal", [["bands", 0.17]], density=0.7), n=16,
            caps=False, inward=True)
        disc(n, (x, y, z - 0.04), (0, 0, -1), 0.28, paint((14, 13, 12), "flat"), n=16)
        hx = x + opened * 0.405
        cyl(n, (hx, y, z - 1.02), (hx + opened * 0.055, y, z - 1.02), 0.31, paint(IVORY, "paint"), n=16,
            cap0=paint((150, 140, 116), "metal", [["ring", 0, 0, 0.24, 0.025, list(BRASS)]]),
            cap1=paint(IVORY, "paint", [["ring", 0, 0, 0.24, 0.018, list(DSTEEL)], T(0, 0, 0.1, str(number), RED)]))
        tube(n, [(x + opened * 0.34, y, z - 0.66), (hx + opened * 0.03, y, z - 0.75)], 0.035, DSTEELP)
    for k in range(6):
        a = math.pi / 6 + k * math.pi / 3
        box(n, (x + math.cos(a) * 0.375, y + math.sin(a) * 0.375, z - 0.67), (0.075, 0.06, 0.12), DSTEELP, r=rot(0, 0, math.degrees(a)))
    asm("tube_plates")
    stencil(n, (x, y + 0.5 if y > -1.5 else y - 0.43, z), (0, 0, -1), 0.3, 0.1, "ТА-%d" % number, IVORY, RED)


TUBES = ((0.5, -0.9, 1, 1), (-0.5, -0.9, 2, 0), (1.4, -0.9, 3, 0), (-1.4, -0.9, 4, 0), (1.0, -2.1, 5, 0), (-1.0, -2.1, 6, -1))


def torpedo_room():
    room = TORPEDO
    n, f = room.node, room.floor
    shell(room, torpedo_floor, hull_walls(vents={(2, 1), (6, -1)}), roof_paint, (
        [panel(-1.7, 0.2, 0.8, 0.8), panel(1.7, 0.2, 0.8, 0.8), edgebolts(0.07, 0.4, 0.012)],
        [panel(0, 0.0, 3.8, 2.4), edgebolts(0.08, 0.3, 0.014), ["scuff", 40]]))
    hatch(room, 0.0, room.z0, 1, "2 ОТСЕК")
    asm("signs_torpedo")
    stencil(n, (0.0, f + 2.36, room.z0), (0, 0, 1), 1.5, 0.15, "1 ОТСЕК • ТОРПЕДНЫЙ", CREAM)
    stencil(n, (0.0, f + 2.05, room.z0), (0, 0, 1), 0.72, 0.1, "НЕ КУРИТЬ", CREAM, RED)
    for x, y, number, opened in TUBES:
        tube_breech(n, x, y, number, opened)

    asm("tube_manifold")
    z = room.z1
    box(n, (0.0, -1.5, z - 0.06), (0.62, 0.46, 0.124), sead(), ch=0.025, faces={
        "-z": sead([T(0, 0.17, 0.05, "КОЛЬЦЕВОЙ ЗАЗОР", LIGHT), lamp(-0.2, 0.07, GREEN), lamp(-0.12, 0.07, GREEN),
                    lamp(-0.04, 0.07, REDL), lamp(0.04, 0.07, GREEN), lamp(0.12, 0.07, AMBER), lamp(0.2, 0.07, GREEN),
                    keys(0, -0.06, 0.46, 0.09, 1, 6), corners(0.025, 0.008)], density=1.6)})
    for x, needle in ((-0.17, 0.3), (0.17, 0.62)):
        gauge(n, (x, -0.28, z), (0, 0, -1), 0.12, needle)
    cyl(n, (0.0, -2.1, z + 0.003), (0.0, -2.1, z - 0.085), 0.065, BRASSP, n=10)
    handwheel(n, (0.0, -2.1, z - 0.12), (0, 0, -1), 0.16, REDP, stem=0.036)
    asm("tube_pipes")
    for s in (1, -1):
        pipe(n, [(s * 0.1, -1.2655, z - 0.03), (s * 0.1, -0.52, z - 0.03), (s * 0.1, -0.47, z - 0.02),
                 (s * 0.1, -0.47, z + 0.004)], 0.026, PIPE_AIR)
        pipe(n, [(s * 0.95, 0.25 + 0.004, z - 0.09), (s * 0.95, -0.05, z - 0.09), (s * 0.95, -0.12, z - 0.07),
                 (s * 0.95, -0.14, z - 0.035), (s * 0.95, -0.14, z + 0.004)], 0.045, CREAM)
        pipe(n, [(s * 1.9, f - 0.004, z - 0.1), (s * 1.9, -1.55, z - 0.1), (s * 2.05, -0.75, z - 0.1), (s * 2.05, -0.34, z - 0.1),
                 (s * 2.05, -0.27, z - 0.07), (s * 2.05, -0.255, z - 0.035), (s * 2.05, -0.255, z + 0.004)], 0.05,
             PIPE_WATER if s > 0 else CREAM, bands=0.4)
        box(n, (s * 1.9, -1.8, z - 0.1), (0.12, 0.12, 0.12), BRASSP)
        handwheel(n, (s * 1.9, -1.8, z - 0.2), (0, 0, -1), 0.11, REDP, stem=0.042)

    racks(room)
    loading_tray(room)
    torpedo_overhead(room)
    station_chair(n, "torpedo")
    asm("loading_desk")
    base = (0.0, 0, 20.95)
    box(n, (0.0, f + 0.37, 21.14), (0.3, 0.748, 0.3), sead(), ch=0.02, faces={"-z": sead([panel(0, 0, 0.22, 0.6)])})
    prism(n, base, frame_of(0), [(0.02, f + 0.74), (0.42, f + 0.74), (0.42, f + 0.95), (0.02, f + 0.82)], -0.5, 0.5,
          [sead(), sea([panel(0, 0, 0.9, 0.16)]), sead([
              ["tubes", -0.24, 0.0, 0.4, 0.33], keys(0.2, -0.07, 0.34, 0.13, 3, 6), lamp(0.07, 0.1, GREEN, 0.014),
              lamp(0.14, 0.1, GREEN, 0.014), lamp(0.21, 0.1, REDL, 0.014), lamp(0.28, 0.1, AMBER, 0.014),
              switch(0.41, 0.09, 0.06), knob(0.42, -0.06, 0.035)], density=1.8),
           sea([T(0, 0, 0.048, "ПУЛЬТ ЗАРЯЖАНИЯ")], density=1.6)], sea())

    asm("firing_panel")
    box(n, (1.72, f + 0.76, 18.31), (0.86, 1.53, 0.624), sea(), ch=0.03, faces={
        "+z": sea([T(0, 0.66, 0.062, "ПУЛЬТ ТА «МУРЕНА»"), R(0, 0.34, 0.74, 0.42, SEAD, o=1), ["tubes", -0.19, 0.34, 0.33, 0.38],
                   dial(0.1, 0.42, 0.075, 0.3), dial(0.27, 0.42, 0.075, 0.7), keys(0.19, 0.24, 0.33, 0.08, 2, 6),
                   panel(0, -0.14, 0.74, 0.34), switch(-0.27, -0.1, 0.08), switch(-0.09, -0.1, 0.08), switch(0.09, -0.1, 0.08),
                   switch(0.27, -0.1, 0.08), sticker(0, -0.52, 0.5, 0.22, "ОСТОРОЖНО", "380 В"),
                   corners(0.03, 0.009)], density=1.2),
        "-x": sea([panel(0, 0, 0.48, 1.35), ["vents", 0, -0.35, 0.34, 0.3, 6]], density=0.7)})
    asm("torpedo_lockers")
    for k, x in enumerate((-1.42, -1.98)):
        box(n, (x, f + 0.82, 18.24), (0.52, 1.65, 0.484), sead(), ch=0.02, faces={
            "+z": sead([panel(0, 0, 0.42, 1.5), ["vents", 0, 0.58, 0.28, 0.16, 4], R(0.13, 0, 0.035, 0.12, DSTEEL, o=1),
                        T(0, 0.34, 0.07, ("ЗИП ТА", "ВСК")[k], LIGHT)], density=1.0)})
    asm("breathers_tr")
    for x in (-0.82, 0.82):
        breather(n, (x, f + 1.5, room.z0), (0, 0, 1))
    asm("extinguisher_tr")
    extinguisher(n, 0.86, f, 18.19, (0, 0, 1), "ОВП-10")
    tube(n, [(0.86, f + 0.3, 18.13), (0.86, f + 0.3, 17.998)], 0.02, DSTEELP)


def cradle(n, x, y, z):
    """Two wooden chocks lying against the lower facets of a torpedo whose axis passes (x, y)."""
    out = 0.262 * math.cos(math.radians(15)) + 0.0008 + 0.0375
    for s in (1, -1):
        box(n, (x + s * out * 0.7071, y - out * 0.7071, z), (0.09, 0.075, 0.08), WOODP, r=rot(0, 0, s * 45))


def racks(room):
    n, f = room.node, room.floor
    rows = (-2.02, -1.32)
    for s in (1, -1):
        for y in rows:
            asm("torpedo_%s_%d" % ("port" if s > 0 else "stbd", int(-y * 10)))
            torpedo_body(n, s * 2.18, y, 19.35, 26.35)
        asm("rack_%s" % ("port" if s > 0 else "stbd"))
        for z in (20.75, 23.15, 25.45):
            tube(n, [(s * 1.86, f - 0.004, z), (s * 1.86, -1.02, z)], 0.036, paint(IVORY, "paint"), n=6)
            tube(n, [(s * 1.88, -1.03, z), (s * (room.half(-0.96) + 0.0), -0.96, z)], 0.022, paint(IVORY, "paint"))
            for y in rows:
                bar = y - 0.262 - 0.0295
                x1 = room.half(bar - 0.028) + 0.007
                box(n, (s * (1.86 + x1) / 2, bar, z), (x1 - 1.86, 0.056, 0.09), IVORYP)
                cradle(n, s * 2.18, y, z)
                tube(n, [(s * 1.9, y + 0.2, z), (s * 2.02, y + 0.258, z), (s * 2.18, y + 0.279, z), (s * 2.34, y + 0.258, z),
                         (s * 2.46, y + 0.18, z), (s * (room.half(y + 0.1) + 0.004), y + 0.1, z)], 0.014, STEELP)
                tube(n, [(s * 1.9, y + 0.2, z), (s * 1.885, y + 0.19, z)], 0.014, STEELP)


def loading_tray(room):
    n, f = room.node, room.floor
    x, y = -1.0, -2.1
    asm("torpedo_tray_round")
    torpedo_body(n, x, y, 20.85, 27.4)
    asm("loading_tray")
    for s in (-1, 1):
        box(n, (x + s * 0.2, -2.405, 24.2), (0.07, 0.075, 6.5), paint(YELLOW, "paint", density=0.5))
    for z in (21.8, 23.4, 25.1, 26.55):
        box(n, (x, -2.389, z), (0.5, 0.048, 0.12), DSTEELP)
        cradle(n, x, y, z)
        for s in (-1, 1):
            box(n, (x + s * 0.2, (f - 2.44) / 2, z), (0.09, -2.44 - f + 0.012, 0.09), DSTEELP)
    box(n, (x, -2.405, 20.96), (0.4, 0.075, 0.07), paint(YELLOW, "paint", [["stripes", 0, 0, 0.38, 0.06, list(YELLOW), list(INK)]]))


def torpedo_overhead(room):
    n = room.node
    top = room.ceiling
    asm("hoist_rail")
    x = -1.0
    box(n, (x, top - 0.16, 23.4), (0.14, 0.09, 8.4), paint(YELLOW, "paint", density=0.45))
    for z in (19.5, 21.0, 23.4, 25.8, 27.3):
        box(n, (x, top - 0.056, z), (0.08, 0.12, 0.08), DSTEELP)
    asm("hoist")
    box(n, (x, top - 0.2865, 22.55), (0.24, 0.16, 0.34), metal([corners(0.03, 0.009)]), ch=0.025)
    for dz in (-0.11, 0.11):
        for s in (1, -1):
            box(n, (x + s * 0.087, top - 0.17, 22.55 + dz), (0.03, 0.075, 0.07), DSTEELP)
    tube(n, [(x, top - 0.35, 22.55), (x, -1.56, 22.55)], 0.012, STEELP)
    box(n, (x, -1.615, 22.55), (0.06, 0.12, 0.06), paint(RED, "paint"))
    for s in (-1, 1):
        tube(n, [(x, -1.66, 22.55), (x + s * 0.205, -1.9, 22.55), (x + s * 0.265, -1.99, 22.55), (x + s * 0.284, -2.1, 22.55),
                 (x + s * 0.265, -2.21, 22.55), (x + s * 0.215, -2.29, 22.55)], 0.012, paint((130, 112, 76), "canvas"))
    asm("trim_pipes_tr")
    for px, r, col in ((1.2, 0.05, CREAM), (1.35, 0.035, PIPE_WATER), (1.47, 0.028, RED), (0.35, 0.035, PIPE_AIR)):
        pipe(n, [(px, top - 0.12, room.z0 - 0.004), (px, top - 0.12, room.z1 + 0.004)], r, col, bands=1.1 if col != CREAM else None)
    for z in room.ribs:
        box(n, (1.34, top - 0.0765, z), (0.34, 0.011, 0.05), DSTEELP)
        box(n, (0.35, top - 0.078, z), (0.05, 0.014, 0.05), DSTEELP)
    asm("tr_valves")
    for px, z in ((1.2, 20.0), (0.35, 21.2), (1.35, 25.0)):
        box(n, (px, top - 0.12, z), (0.1, 0.095, 0.12), BRASSP)
        handwheel(n, (px, top - 0.215, z), (0, -1, 0), 0.09, REDP, stem=0.05)
    asm("tr_cables")
    chamfer_runs(room, (2.6, -0.25), (1.75, 0.25), ((0.3, 0.022, RUBBER), (0.38, 0.018, (150, 146, 130)), (0.46, 0.022, RUBBER),
                                                   (0.7, 0.03, CREAM)))
    wall_runs(room, ((1.9, 0.034, CREAM), (2.0, 0.019, RUBBER), (2.08, 0.024, RED)))
    wall_fit(room, ((1.9, 0.034), (2.08, 0.024)), ((1, 1, 1.68, "junction", "ЩТ-1"), (1, 2, 2.28, "valve", ""), (1, 3, 1.68, "gauges", ""),
                    (1, 5, 2.27, "placard", "НЕ КУРИТЬ"), (1, 7, 1.68, "phone", ""),
                    (-1, 1, 2.28, "valve", "air"), (-1, 2, 1.68, "junction", "ЩТ-2"), (-1, 4, 2.27, "placard", "ТОРПЕДЫ"),
                    (-1, 5, 1.68, "gauges", ""), (-1, 6, 2.28, "valve", "")))
    asm("lamps_torpedo")
    for z in (19.8, 23.4, 27.0):
        lamp_unit(n, (-0.32, top, z))
        lamp_unit(n, (0.78, top, z))


# ------------------------------------------------------------------ crew quarters

def quarters_floor(k, width, length):
    return paint(LINO, "floor", [panel(0, 0, width - 0.1, length - 0.08), edgebolts(0.05, 0.5, 0.01), ["scuff", 36]],
                 density=0.55)


def bunk_stack(n, s, z0, z1, curtain):
    """Three bunks against the wall on side s (+1 port)."""
    f = QUARTERS.floor
    x0, x1 = 1.6, 2.34
    for x in (x0 + 0.03, x1 - 0.03):
        for z in (z0 + 0.03, z1 - 0.03):
            tube(n, [(s * x, f - 0.004, z), (s * x, QUARTERS.top(x + 0.022) + 0.006, z)], 0.022, paint(IVORY, "paint"))
    zm = (z0 + z1) / 2
    for h in (0.3, 0.92, 1.54):
        box(n, (s * (x0 + x1) / 2, f + h, zm), (x1 - x0, 0.05, z1 - z0), paint(IVORY, "paint"))
        box(n, (s * (x0 + x1) / 2, f + h + 0.075, zm), (x1 - x0 - 0.08, 0.1, z1 - z0 - 0.12),
            paint(BLUE, "canvas", [["blanket", 0, 0]]), ch=0.04, faces={
                "+y": paint(BLUE, "canvas", [["blanket", 0, 0], R(0, 0, x1 - x0 - 0.16, 0.05, LINEN)])})
        box(n, (s * (x0 + x1) / 2, f + h + 0.155, z1 - 0.28), (x1 - x0 - 0.18, 0.075, 0.3), paint(LINEN, "canvas"), ch=0.03)
        tube(n, [(s * (x0 + 0.015), f + h + 0.19, z0 + 0.03), (s * (x0 + 0.015), f + h + 0.19, z0 + 0.62)], 0.012, STEELP)
        tube(n, [(s * (x0 + 0.015), f + h + 0.19, z0 + 0.62), (s * (x0 + 0.015), f + h + 0.02, z0 + 0.66)], 0.012, STEELP)
    if curtain:
        spec = paint((92, 76, 62), "canvas", [["folds", 7]])
        for h0, h1 in ((0.4, 0.89), (1.02, 1.51)):
            box(n, (s * (x0 - 0.005), f + (h0 + h1) / 2, z0 + 0.985), (0.007, h1 - h0, 0.53), spec)
            tube(n, [(s * (x0 + 0.012), f + h1, z0 + 0.05), (s * (x0 + 0.012), f + h1, z1 - 0.05)], 0.009, BRASSP)


def quarters():
    room = QUARTERS
    n, f = room.node, room.floor
    shell(room, quarters_floor, hull_walls(vents={(0, -1), (4, -1)}), roof_paint, (
        [panel(-1.6, 0.3, 0.8, 0.8), panel(1.6, 0.3, 0.8, 0.8), edgebolts(0.07, 0.4, 0.012)],
        [panel(-0.2, 0.9, 1.4, 0.35), edgebolts(0.07, 0.4, 0.012)]))
    hatch(room, 0.0, room.z0, 1, "4 ОТСЕК")
    hatch(room, -0.3, room.z1, -1, "2 ОТСЕК", wheel_side=-1)
    asm("signs_quarters")
    stencil(n, (0.0, 2.2, room.z0), (0, 0, 1), 1.5, 0.15, "3 ОТСЕК • ЖИЛОЙ", CREAM)
    box(n, (-0.5, 1.9, room.z1 - 0.012), (1.0, 0.24, 0.028), paint(RED, "canvas"), faces={
        "-z": paint(RED, "canvas", [R(0, 0, 0.95, 0.2, (222, 190, 90), hollow=1), T(0, 0, 0.095, "СЛАВА ПОДВОДНИКАМ", (240, 214, 120))],
                    density=1.4)})

    for k, (s, z0, z1, curtain) in enumerate(((1, -8.78, -6.82, True), (1, -6.5, -4.54, False), (1, -4.1, -2.14, True),
                                              (-1, -8.78, -6.82, False))):
        asm("bunks_%d" % k)
        bunk_stack(n, s, z0, z1, curtain)

    asm("lockers")
    for k, z in enumerate((-6.28, -5.72, -5.16, -4.6)):
        wall_cabinet(n, room, -1, 1.89, z - 0.28, z + 0.28, 1.78, sead([
            panel(0, 0.4, 0.44, 0.86), panel(0, -0.5, 0.44, 0.62), ["vents", 0, 0.68, 0.28, 0.12, 4],
            T(0, 0.4, 0.07, "РУНДУК %d" % (k + 1), LIGHT), R(0.16, 0.1, 0.03, 0.12, DSTEEL, o=1),
            R(0.16, -0.38, 0.03, 0.12, DSTEEL, o=1)], density=1.0), sead(density=0.6), fill=1.58)

    asm("bench_crew")
    pos, _ = seat_pos("crew")
    for z, zb in ((pos[2] - 0.02, -0.215), (-1.99, 0.215)):
        box(n, (-1.5, f + 0.395, z), (1.2, 0.055, 0.4), UPHOLP, ch=0.024, faces={"+y": paint(UPHOL, "vinyl", [["ribs", 9, "u"]])})
        box(n, (-1.5, f + 0.186, z), (1.14, 0.368, 0.3), WOODP, ch=0.0)
        box(n, (-1.5, f + 0.8, z + zb), (1.2, 0.44, 0.07), UPHOLP, ch=0.028)
        for x in (-2.02, -0.98):
            box(n, (x, f + 0.48, z + zb * 1.02), (0.05, 0.26, 0.04), DSTEELP)
    asm("footrest_crew")
    footrest(n, (pos[0], 0, pos[2]), frame_of(0), f)
    asm("mess_table")
    z = -2.8
    box(n, (-1.5, f + 0.77, z), (1.22, 0.055, 0.7), paint(IVORY, "paint"), ch=0.0, faces={
        "+y": paint((178, 168, 140), "paint", [panel(0, 0, 1.14, 0.62), ["scuff", 30]], density=1.1),
        "+z": WOODP, "-z": WOODP, "+x": WOODP, "-x": WOODP})
    cyl(n, (-1.5, f - 0.004, z + 0.12), (-1.5, f + 0.745, z + 0.12), 0.055, STEELP, n=8)
    disc(n, (-1.5, f + 0.014, z + 0.12), (0, 1, 0), 0.26, metal(), n=12)
    asm("mess_things")
    top = f + 0.7985
    for x, dz, c in ((-1.9, -0.17, IVORY), (-1.12, -0.12, IVORY), (-1.28, 0.2, (80, 100, 130))):
        cyl(n, (x, top, z + dz), (x, top + 0.095, z + dz), 0.042, paint(c, "paint"), n=10, cap1=paint((70, 44, 26), "flat"))
        tube(n, [(x + 0.04, top + 0.075, z + dz), (x + 0.075, top + 0.06, z + dz), (x + 0.04, top + 0.025, z + dz)], 0.007, paint(c, "paint"))
    cyl(n, (-1.5, top, z + 0.13), (-1.5, top + 0.018, z + 0.13), 0.15, paint(LINEN, "paint"), n=12)
    box(n, (-1.52, top + 0.048, z + 0.12), (0.15, 0.058, 0.085), paint((168, 116, 62), "canvas"), r=rot(18, 0, 0), ch=0.0)
    box(n, (-1.83, top + 0.0165, z + 0.16), (0.2, 0.03, 0.27), paint(RED, "paint"),
        r=rot(-14, 0, 0), faces={"+y": paint(RED, "paint", [T(0, 0.05, 0.036, "УСТАВ", LIGHT), R(0, -0.04, 0.14, 0.008, LIGHT)], density=1.7)})
    for k in range(5):
        box(n, (-1.14 + 0.012 * (k % 2), top + 0.0105, z + 0.09 + 0.052 * k), (0.085, 0.018, 0.043),
            paint(IVORY, "paint", [["pips", k]], density=1.4), r=rot(11 * (k % 3) - 9, 0, 0))

    galley(room)
    washroom(room)

    asm("tv_set")
    box(n, (0.95, f + 1.56, room.z0 + 0.19), (0.56, 0.44, 0.38), sead(), ch=0.035, faces={
        "+z": sead([["screen", -0.07, 0.0, 0.34, 0.31, 0], knob(0.2, 0.09, 0.03), knob(0.2, -0.02, 0.03),
                    ["vents", 0.2, -0.13, 0.08, 0.1, 4]], density=1.3)})
    box(n, (0.95, f + 1.325, room.z0 + 0.17), (0.66, 0.034, 0.34), WOODP)
    for x in (0.7, 1.2):
        gusset(n, (x, f + 1.309, room.z0 + 0.003), (x, f + 1.309, room.z0 + 0.3), (x, f + 1.12, room.z0 + 0.003), (1, 0, 0), DSTEELP)
    asm("noticeboard")
    box(n, (-1.45, f + 1.55, room.z0 + 0.02), (0.82, 0.54, 0.044), WOODP, faces={
        "+z": paint((150, 120, 82), "canvas", [["notes", 0, 0, 0.74, 0.46]], density=1.5)})
    asm("clock_quarters")
    gauge(n, (0.9, f + 1.95, room.z1), (0, 0, -1), 0.14, 0.34, depth=0.06)
    asm("breathers_qt")
    breather(n, (0.62, f + 1.35, room.z1), (0, 0, -1))
    breather(n, (0.92, f + 1.35, room.z1), (0, 0, -1))
    breather(n, (-0.84, f + 1.5, room.z0), (0, 0, 1))
    asm("masks_qt")
    for x in (0.55, 0.8):
        mask(n, (x, f + 1.92, room.z0), (0, 0, 1))
    asm("first_aid")
    box(n, (-1.35, f + 1.1, room.z0 + 0.065), (0.38, 0.28, 0.134), paint(LINEN, "paint"), ch=0.02, faces={
        "+z": paint(LINEN, "paint", [R(0, 0.025, 0.1, 0.034, RED), R(0, 0.025, 0.034, 0.1, RED), T(0, -0.09, 0.045, "АПТЕЧКА", RED)],
                    density=1.6)})
    asm("extinguisher_qt")
    extinguisher(n, -0.86, f, room.z0 + 0.19, (0, 0, 1))
    tube(n, [(-0.86, f + 0.3, room.z0 + 0.13), (-0.86, f + 0.3, room.z0 - 0.002)], 0.02, DSTEELP)

    top = room.ceiling
    asm("vent_duct_qt")
    cyl(n, (-1.3, top - 0.23, room.z0 - 0.004), (-1.3, top - 0.23, room.z1 + 0.004), 0.15,
        paint(IVORY, "paint", [["bands", 0.78]], density=0.55), n=12, axial=True, front=(0, -1, 0))
    for z in (-8.4, -6.0, -2.4, 0.0):
        box(n, (-1.3, top - 0.04, z), (0.1, 0.088, 0.07), DSTEELP)
        box(n, (-1.3, top - 0.395, z - 0.3), (0.2, 0.04, 0.3), sead(), faces={"-y": sead([["vents", 0, 0, 0.15, 0.24, 5]])})
    asm("deckhead_pipes_qt")
    for x, r, col in ((1.02, 0.045, CREAM), (1.14, 0.03, PIPE_WATER), (1.225, 0.022, RED)):
        pipe(n, [(x, top - 0.12, room.z0 - 0.004), (x, top - 0.12, room.z1 + 0.004)], r, col)
    for z in room.ribs:
        box(n, (1.12, top - 0.0765, z), (0.3, 0.011, 0.05), DSTEELP)
    asm("lamps_quarters")
    for z in (-7.2, -4.8, -2.4, -1.2):
        lamp_unit(n, (0.15, top, z))
    lamp_unit(n, (-0.5, top, -3.6))
    asm("cables_qt")
    chamfer_runs(room, (2.62, 2.12), (1.8, 2.55), ((0.38, 0.022, RUBBER), (0.46, 0.019, (150, 146, 130)), (0.62, 0.028, CREAM)))
    wall_runs(room, ((1.84, 0.028, CREAM), (1.93, 0.017, RUBBER)), clear=((1, -1.55, 0.7),))
    wall_fit(room, ((1.84, 0.028), (1.93, 0.017)), ((-1, 4, 1.45, "shelf", ""), (-1, 5, 1.62, "picture", "sea"), (-1, 5, 2.1, "junction", "ЩЖ-2"),
                    (-1, 2, 2.1, "placard", "ТИШИНА"), (1, 1, 2.1, "valve", ""), (1, 3, 2.1, "junction", "ЩЖ-1"),
                    (1, 5, 2.1, "valve", "air")))


def galley(room):
    n, f = room.node, room.floor
    asm("galley_counter")
    box(n, (-2.03, f + 0.43, -0.57), (0.66, 0.868, 1.9), paint(IVORY, "paint"), ch=0.015, faces={
        "+x": paint(IVORY, "paint", [panel(-0.62, -0.02, 0.56, 0.7), panel(0, -0.02, 0.56, 0.7), panel(0.62, -0.02, 0.56, 0.7),
                                     R(-0.62, 0.24, 0.18, 0.025, DSTEEL), R(0, 0.24, 0.18, 0.025, DSTEEL),
                                     R(0.62, 0.24, 0.18, 0.025, DSTEEL)], density=0.9),
        "+y": paint((164, 164, 156), "metal", [["burner", -0.0, 0.66, 0.15], ["burner", -0.0, 0.3, 0.15],
                                              ["sink", 0.0, -0.42, 0.44, 0.52], corners(0.02, 0.007)], density=1.2),
        "-z": paint(IVORY, "paint", [panel(0, 0, 0.56, 0.7)])})
    asm("samovar")
    y = f + 0.8655
    cyl(n, (-2.1, y, 0.22), (-2.1, y + 0.035, 0.22), 0.09, BRASSP, n=10)
    cyl(n, (-2.1, y + 0.035, 0.22), (-2.1, y + 0.3, 0.22), 0.115, paint((188, 188, 180), "metal", [["bands", 0.2]]), n=12, r1=0.1)
    cyl(n, (-2.1, y + 0.3, 0.22), (-2.1, y + 0.37, 0.22), 0.07, BRASSP, n=10, r1=0.025)
    tube(n, [(-2.0, y + 0.11, 0.22), (-1.92, y + 0.11, 0.22), (-1.92, y + 0.07, 0.22)], 0.012, BRASSP)
    asm("pot")
    cyl(n, (-2.02, y, -1.23), (-2.02, y + 0.16, -1.23), 0.13, paint((150, 152, 150), "metal"), n=12,
        cap1=paint((120, 122, 120), "metal", [["ring", 0, 0, 0.09, 0.012, list(DSTEEL)], knob(0, 0, 0.022)]))
    asm("faucet")
    tube(n, [(-2.31, f + 0.8665, -0.92), (-2.31, f + 1.1, -0.92), (-2.12, f + 1.11, -0.92), (-2.1, f + 1.04, -0.92)], 0.016, STEELP)
    asm("galley_cupboard")
    box(n, (-2.47, f + 1.56, -0.57), (0.52, 0.34, 1.75), paint(IVORY, "paint"), ch=0.02, faces={
        "+x": paint(IVORY, "paint", [panel(-0.57, 0, 0.5, 0.27), panel(0, 0, 0.5, 0.27), panel(0.57, 0, 0.5, 0.27),
                                     R(-0.57, -0.09, 0.14, 0.022, DSTEEL), R(0, -0.09, 0.14, 0.022, DSTEEL),
                                     R(0.57, -0.09, 0.14, 0.022, DSTEEL), T(0, 0.04, 0.07, "ПРОДУКТЫ")], density=1.2)})
    wall = room.half(f + 1.43)
    for z in (-1.3, -0.36, 0.16):
        box(n, (-(2.73 + wall) / 2, f + 1.43, z), (wall - 2.73 + 0.006, 0.03, 0.06), DSTEELP)
    asm("galley_jars")
    for k, z in enumerate((-1.22, -1.05, -0.86, -0.4, -0.22, -0.02, 0.17)):
        cyl(n, (-2.34, f + 1.7325, z), (-2.34, f + 1.7325 + 0.11 + 0.025 * (k % 3), z), 0.055,
            paint((IVORY, BLUE, OLIVE, RED, IVORY, BLUE, OLIVE)[k], "paint"), n=8, cap1=paint(BRASS, "metal"))
    asm("signs_quarters")
    stencil(n, (-1.55, f + 2.12, room.z1), (0, 0, -1), 0.62, 0.13, "КАМБУЗ", CREAM)


def washroom(room):
    """Shower and head behind a partition in the forward port corner."""
    n, f = room.node, room.floor
    asm("shell_washroom")
    x, z = 1.28, -1.55
    face(n, [(x, f, z), (x, f, room.z1), (x, room.ceiling, room.z1), (x, room.ceiling, z)],
         paint(IVORY, "paint", [panel(0, 0, 2.0, 2.45), edgebolts(0.05, 0.35, 0.01)], density=0.7), toward=(-5, 1, 0))
    outline = [(x, f)] + [(p[0], p[1]) for p in room.side] + [(x, room.ceiling)]
    face(n, [(px, py, z) for px, py in outline],
         paint(IVORY, "paint", [panel(0, 0, 1.2, 2.3), ["vents", 0, 0.75, 0.6, 0.3, 6]], density=0.7), toward=(1.9, 1, -9))
    asm("washroom_door")
    zc = -0.52
    box(n, (x - 0.024, f + 0.98, zc), (0.052, 1.8, 0.8), paint(IVORY, "paint"), faces={
        "-x": paint(SEA, "paint", [panel(0, 0.42, 0.62, 0.72), panel(0, -0.45, 0.62, 0.74), T(0, 0.55, 0.095, "ДУШ"),
                                   T(0, 0.37, 0.095, "ГАЛЬЮН"), ["vents", 0, -0.62, 0.4, 0.2, 5],
                                   corners(0.03, 0.009)], density=1.2)})
    tube(n, [(x - 0.05, f + 0.96, zc + 0.3), (x - 0.095, f + 0.96, zc + 0.3), (x - 0.095, f + 1.12, zc + 0.3),
             (x - 0.05, f + 1.12, zc + 0.3)], 0.016, BRASSP)


# ------------------------------------------------------------------ seated crew, as boxes (the game's seat rig)

RIG = {  # slot: (centre, half axes) of a "sit" rider, relative to the seat socket, facing +z
    "HEAD": ((0, 0.022, 0), ((0.254, 0, 0.015), (0, -0.254, 0), (0.015, 0, -0.254))),
    "TORSO": ((0, -0.74, 0), ((0.254, 0, 0), (0, -0.196, 0), (0, 0, -0.137))),
    "CHEST": ((0, -0.389, 0), ((0.254, 0, 0), (0, -0.196, 0), (0, 0, -0.137))),
    "LEFT_ARM": ((0.352, -0.378, 0.034), ((0.137, 0, 0), (0, -0.16, 0.112), (0, -0.079, -0.112))),
    "LEFT_FOREARM": ((0.352, -0.582, 0.3), ((0.137, 0, 0), (0, -0.067, 0.184), (0, -0.129, -0.047))),
    "RIGHT_ARM": ((-0.352, -0.378, 0.034), ((0.137, 0, 0), (0, -0.16, 0.112), (0, -0.079, -0.112))),
    "RIGHT_FOREARM": ((-0.352, -0.582, 0.3), ((0.137, 0, 0), (0, -0.067, 0.184), (0, -0.129, -0.047))),
    "LEFT_LEG": ((0.142, -0.931, 0.172), ((0.135, 0, -0.024), (0.034, -0.017, 0.192), (-0.002, -0.137, -0.012))),
    "LEFT_SHIN": ((0.177, -1.12, 0.375), ((0.135, 0, -0.024), (0.006, -0.193, 0.033), (-0.023, -0.024, -0.133))),
    "RIGHT_LEG": ((-0.142, -0.931, 0.172), ((0.135, 0, 0.024), (-0.034, -0.017, 0.192), (0.002, -0.137, -0.012))),
    "RIGHT_SHIN": ((-0.177, -1.12, 0.375), ((0.135, 0, 0.024), (-0.006, -0.193, 0.033), (0.023, -0.024, -0.133))),
}


def write_rigs(work):
    lines = []
    for name in SEATS:
        pos, yaw = seat_pos(name)
        m = frame_of(yaw)
        for slot, (centre, axes) in RIG.items():
            row = list(pos + m @ v3(centre))
            for a in axes:
                row += list(m @ v3(a))
            lines.append("%s %s %s" % (name, slot, " ".join("%.6f" % v for v in row)))
    with open(os.path.join(work, "rigs.txt"), "w") as f:
        f.write("\n".join(lines) + "\n")
    with open(os.path.join(work, "seats.json"), "w") as f:
        json.dump({name: {"pos": [round(float(v), 3) for v in seat_pos(name)[0]], "yaw": SEATS[name][3]} for name in SEATS}, f)


# ------------------------------------------------------------------ main

def export(work):
    full = K.extents()
    K.cull_buried()
    scale, placed, bounds, alias, polys_of = K.layout(full)
    print("texels per metre %.0f, %d texture patches for %d faces" % (scale, len(placed), sum(map(len, K.NODES.values()))))
    arrays = {}
    shared = set(alias.values())
    islands = {i: {"rect": list(placed[i][:4]), "scale": placed[i][4], "turned": placed[i][5], "bounds": list(bounds[i]),
                   "paint": K.ISLANDS[i]["paint"], "shared": i in shared,
                   "polys": [[[round(a, 2) for a in K.to_pixels(i, q, placed, bounds)] for q in poly] for poly in polys_of[i]]}
               for i in placed}
    counts = {}
    for name, polys in K.NODES.items():
        pos, nrm, uv, idx, unbaked, comp = [], [], [], [], [], []
        for p in polys:
            r = alias.get(p["i"], p["i"])
            px = [K.to_pixels(r, K.remap(p["i"], q, alias, bounds), placed, bounds) for q in p["uv"]]
            base = len(pos)
            pos += list(p["p"])
            nrm += list(p["n"])
            uv += [(a / SIZE, b / SIZE) for a, b in px]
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
        json.dump(K.PARTS, f)
    np.savez_compressed(os.path.join(work, "mesh.npz"), **arrays)
    with open(os.path.join(work, "layout.json"), "w") as f:
        json.dump({"size": SIZE, "pad": K.PAD, "islands": list(islands.values())}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays)


def build():
    K.SIZE = SIZE
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    central_post()
    torpedo_room()
    quarters()


def main(work):
    os.makedirs(work, exist_ok=True)
    build()
    write_rigs(work)
    export(work)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--") + 1])

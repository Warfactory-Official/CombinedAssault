"""C-5A interior: a framed cargo hold in place of the old flat walls, the nose, ramps and clamshell doors relined, and
the flight deck rebuilt with its crew area behind the pilots (where the troop seats now are); one atlas layout + AO bake.

    blender -b --factory-startup --python "$PWD/tools/internal/interior_c5.py" -- <work dir>
    python tools/internal/interior_c5_paint.py <work dir>

Source = the model of commit SOURCE (before the rebuild), so a rerun does not stack on its own output.
Frame: pack (x port, y up, z forward), metres. The geometry kit, atlas packing and AO bake come from interior_m1a2.py.
"""
import copy
import json
import math
import os
import subprocess
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2 as K  # noqa: E402
from interior_m1a2 import (R, asm, basis, box, corners, cyl, dial, edgebolts, emit, face, island, knob, newell,  # noqa: E402
                           norm, paint, panel, rot, tube, v3)

ROOT = K.ROOT
PACK = K.PACK
SOURCE = "f341bea0"
MODEL = "models/aircraft/c5/c5.glb"
SKIN = "textures/aircraft/c5/c5.png"

# ------------------------------------------------------------------ colours (sRGB)

FLOORC = (126, 128, 124)       # cargo deck
TRACK = (150, 152, 148)
BLUE = (152, 170, 180)         # lower hold wall
BLUED = (118, 136, 148)
QUILT = (190, 178, 148)        # insulation blankets
RIB = (178, 180, 172)
CEIL = (170, 172, 164)
STRUCT = (160, 164, 158)
DARK = (58, 62, 66)
BLACK = (30, 31, 33)
STEEL = (112, 114, 112)
ALU = (172, 172, 164)
YELLOW = (222, 182, 42)
RED = (172, 42, 30)
WHITE = (222, 222, 210)
LIGHT = (244, 244, 228)
INK = (28, 28, 26)
PANEL = (130, 166, 184)        # flight deck instrument panel blue
TRIM = (128, 144, 154)         # flight deck walls
LINER = (192, 198, 192)        # flight deck ceiling
DECKB = (52, 70, 96)           # flight deck floor
SEATB = (92, 112, 134)         # seat frames
FLEECE = (160, 158, 150)
NAVY = (48, 58, 86)


def P(c, s="paint", d=None, density=0.34, **kw):
    return paint(c, s, d, density=density, **kw)


RIBP = P(RIB, "metal", density=0.3, tile="rib")
TRACKP = P(TRACK, "metal", [["rollers"]], density=0.3, tile="track")
YELLOWP = P(YELLOW, "paint", density=0.25)
STEELP = P(STEEL, "metal", density=0.4)
DARKP = P(DARK, "paint", density=0.4)
BLACKP = P(BLACK, "rubber", density=0.5)
ALUP = P(ALU, "metal", density=0.4)
REDP = P(RED, "paint", density=0.6)
LAMPP = P(LIGHT, "flat")
CABLEP = P((52, 54, 56), "rubber", density=0.3)
DUCTP = P((166, 160, 140), "canvas", [["bands", 0.55]], density=0.3)


# ------------------------------------------------------------------ helpers

def mirror(p, s):
    return v3((p[0] * s, p[1], p[2]))


def lerp(a, b, t):
    return v3(a) + (v3(b) - v3(a)) * t


def poly(n, pts, spec, toward, isl=None):
    return face(n, [v3(p) for p in pts], spec, toward=toward, isl=isl)


def smooth(n, quads, spec_of, toward_of):
    """A curved strip: quads [(4 points)] shaded with vertex normals shared along it, so that the twist of a quad does
    not show as two triangles. spec_of(k) -> spec; toward_of(k) -> a point on the seen side."""
    store = {}
    prepared = []
    for k, q in enumerate(quads):
        pts = [v3(p) for p in q]
        pts = [p for i, p in enumerate(pts) if np.linalg.norm(p - pts[i - 1]) > 1e-5]
        if len(pts) < 3:
            continue
        nn = newell(pts)
        if np.linalg.norm(nn) < 1e-9:
            continue
        c = sum(pts) / len(pts)
        if np.dot(nn, v3(toward_of(k)) - c) < 0:
            pts, nn = pts[::-1], -nn
        nn = norm(nn)
        prepared.append((k, pts, nn))
        for p in pts:
            store.setdefault(tuple(p.round(4)), []).append(nn)
    for k, pts, nn in prepared:
        normals = []
        for p in pts:
            near = [m for m in store[tuple(p.round(4))] if np.dot(m, nn) > 0.9]
            normals.append(norm(sum(near)))
        frame = basis(nn)
        isl = island(spec_of(k), frame)
        emit(n, pts, [(np.dot(p, frame[0]), np.dot(p, frame[1])) for p in pts], isl, normals)


# ------------------------------------------------------------------ hold sections

ZF, ZR, ZA = -1.62, -34.97, -53.88       # front of the long hold, ramp hinge, aft bulkhead
BAYS = 16


def section(z):
    """The hold's half cross-section at z (port side): sill A, widest point B, wall top C, ceiling edge D, ceiling O.
    The widest points stand a centimetre inside the skin's own creases, so that the lining does not sparkle through."""
    if z >= ZR - 1e-6:
        t = (ZF - z) / (ZF - ZR)
        pts = (((2.89, 2.37), (2.89, 2.11)), ((3.55, 3.72), (3.55, 3.51)), ((2.72, 6.07), (2.72, 5.95)),
               ((2.26, 7.03), (2.26, 6.77)), ((0.0, 7.04), (0.0, 6.77)))
    else:
        t = (ZR - z) / (ZR - ZA)
        pts = (((2.89, 2.11), (2.22, 5.97)), ((3.55, 3.51), (2.43, 6.41)), ((2.72, 5.95), (2.43, 6.41)),
               ((2.26, 6.77), (2.03, 7.54)), ((0.0, 6.77), (0.0, 7.54)))
    inset = {"A": 0.006, "B": 0.014, "C": 0.008, "D": 0.0, "O": 0.0}
    return {k: v3((*(lerp((a[0], a[1], 0), (b[0], b[1], 0), t)[:2] - (inset[k], 0)), z)) for k, (a, b) in zip("ABCDO", pts)}


def floor_y(z, x=0.0):
    t = min(max((ZF - z) / (ZF - ZR), 0.0), 1.0)
    mid, edge = 2.39 + (2.11 - 2.39) * t, 2.37 + (2.11 - 2.37) * t
    return mid + (edge - mid) * min(abs(x) / 2.89, 1.0)


MAIN = [ZF + (ZR - ZF) * k / BAYS for k in range(BAYS + 1)]
AFT = [ZR, -38.0, -41.0, -44.0, -47.0, -50.4, ZA]


def wall_spec(kind, w, h):
    """Tile specs of one bay: every bay of a kind draws the same patch."""
    if kind == "lo_niche":
        d = [["seams", 3, 1], ["niche", -0.46, 0.05, 0.62, 0.72], ["niche", 0.46, 0.05, 0.62, 0.72], ["foot", 0.2]]
        return P(BLUE, "paint", d, tile=kind)
    if kind == "lo_door":
        d = [["seams", 4, 2], ["hatch", -0.4, 0.0, 0.72, 0.86], ["vents", 0.52, 0.28, 0.42, 0.26, 6],
             ["placard", 0.52, -0.1, 0.4, 0.22], ["foot", 0.2]]
        return P(BLUE, "paint", d, tile=kind)
    if kind == "lo_plain":
        d = [["seams", 4, 2], ["rivets", 0.19], ["placard", -0.5, 0.2, 0.34, 0.2], ["foot", 0.2]]
        return P(BLUE, "paint", d, tile=kind)
    if kind == "up_port":
        return P(QUILT, "canvas", [["quilt", 0.34], ["blanket", 2], ["porthole", 0.5, -0.45, 0.17]], tile=kind)
    if kind == "up_plain":
        return P(QUILT, "canvas", [["quilt", 0.34], ["blanket", 3]], tile=kind)
    if kind == "up_box":
        return P(QUILT, "canvas", [["quilt", 0.34], ["blanket", 2], ["junction", -0.42, -0.35, 0.5, 0.34]], tile=kind)
    if kind == "cove":
        return P(CEIL, "paint", [["lines", 4, "u"], ["rivets", 0.2]], tile=kind)
    if kind == "ceil":
        return P(CEIL, "paint", [["lines", 5, "v"], ["lines", 3, "u"]], tile=kind)
    raise KeyError(kind)


def floor_spec(w):
    d = [["cargodeck"]]
    return P(FLOORC, "floor", d, density=0.34, tile="floor")


def hold():
    n = "interior"
    stations = MAIN + AFT[1:]
    secs = [section(z) for z in stations]
    lows = ("lo_niche", "lo_plain", "lo_door", "lo_plain")
    ups = ("up_port", "up_plain", "up_box", "up_plain")
    aft_from = len(MAIN) - 1
    asm("shell_deck")
    for i in range(aft_from):
        z0, z1 = stations[i], stations[i + 1]
        for s in (1, -1):
            q = [(0, floor_y(z0), z0), (s * 2.884, floor_y(z0, 2.89), z0), (s * 2.884, floor_y(z1, 2.89), z1),
                 (0, floor_y(z1), z1)]
            poly(n, q, floor_spec(2.89), (s, 20, (z0 + z1) / 2))
    for s in (1, -1):
        asm("shell_walls")
        for a, b, kinds in (("A", "B", lows), ("B", "C", ups)):
            quads, names = [], []
            for i in range(len(stations) - 1):
                p0, p1 = secs[i], secs[i + 1]
                quads.append([mirror(p0[a], s), mirror(p0[b], s), mirror(p1[b], s), mirror(p1[a], s)])
                if i < aft_from:
                    names.append(kinds[(i + (0 if s > 0 else 2)) % 4])
                else:
                    names.append("lo_plain" if a == "A" else "up_plain")
            smooth(n, quads, lambda k, names=names: wall_spec(names[k], 2, 2), lambda k, s=s: (0, 4.6, stations[k] - 1))
        asm("shell_ceiling")
        for a, b, kind in (("C", "D", "cove"), ("D", "O", "ceil")):
            quads = [[mirror(secs[i][a], s), mirror(secs[i][b], s), mirror(secs[i + 1][b], s), mirror(secs[i + 1][a], s)]
                     for i in range(len(stations) - 1)]
            smooth(n, quads, lambda k, kind=kind: wall_spec(kind, 2, 2), lambda k: (0, 4.0, stations[k] - 1))
    aft_end(n)
    frames(n, stations)
    runners(n)
    cargo_fittings(n)


def aft_end(n):
    """The sill ledges beside the clamshell doors and the bulkhead that closes the tail."""
    asm("shell_sill")
    inner = lambda z: lerp((2.884, 2.11, ZR), (1.36, 5.52, ZA), (ZR - z) / (ZR - ZA))
    for s in (1, -1):
        quads = [[mirror(section(z0)["A"], s), mirror(inner(z0), s), mirror(inner(z1), s), mirror(section(z1)["A"], s)]
                 for z0, z1 in zip(AFT, AFT[1:])]
        smooth(n, quads, lambda k: P(STRUCT, "metal", [["rivets", 0.25]], tile="sill"), lambda k: (0, 9.0, AFT[k] - 1))
    asm("shell_bulkhead")
    end = section(ZA)
    pts = [(0, 5.33, ZA), (1.36, 5.52, ZA), tuple(end["A"]), tuple(end["B"]), tuple(end["D"]), (0, 7.54, ZA)]
    ring = pts + [(-x, y, z) for x, y, z in pts[-2:0:-1]]
    poly(n, ring, P(STRUCT, "paint", [panel(0, 0.1, 3.6, 1.5), edgebolts(0.1, 0.34, 0.02),
                                      ["hatch", 0.0, -0.05, 0.9, 1.3], ["placard", -1.2, 0.2, 0.7, 0.34],
                                      ["vents", 1.25, 0.25, 0.8, 0.45, 7]], density=0.4), (0, 6.4, 0))


def inward(pts):
    """Per point of a half section (A..O): unit normal into the hold, mitred."""
    flat = [np.array((p[0], p[1])) for p in pts]
    keep = [0]
    for i in range(1, len(flat)):
        if np.linalg.norm(flat[i] - flat[keep[-1]]) > 1e-3:
            keep.append(i)
    flat = [flat[i] for i in keep]
    normals = []
    for a, b in zip(flat, flat[1:]):
        d = (b - a) / np.linalg.norm(b - a)
        m = np.array((-d[1], d[0]))
        centre = np.array((0.0, 4.6))
        if np.dot(centre - (a + b) / 2, m) < 0:
            m = -m
        normals.append(m)
    out = []
    for i in range(len(flat)):
        if i == 0:
            out.append(normals[0])
        elif i == len(flat) - 1:
            out.append(np.array((0.0, -1.0)))
        else:
            m = normals[i - 1] + normals[i]
            m /= np.linalg.norm(m)
            out.append(m / max(np.dot(m, normals[i]), 0.5))
    return flat, out


def rib(n, z, outline, depth, width, spec=RIBP, ends=True):
    """A frame along a half section outline [(x, y)] (port side, floor to crown), mirrored; depth into the hold."""
    flat, out = inward([(*p, z) for p in outline])
    deep = [p + m * depth for p, m in zip(flat, out)]
    # the crown stays on the centre line
    deep[-1][0] = 0.0
    z0, z1 = z - width / 2, z + width / 2
    for s in (1, -1):
        for i in range(len(flat) - 1):
            a, b, c, d = flat[i], flat[i + 1], deep[i + 1], deep[i]
            mid = (a + b + c + d) / 4
            for zz, away in ((z1, 1.0), (z0, -1.0)):
                poly(n, [(s * a[0], a[1], zz), (s * b[0], b[1], zz), (s * c[0], c[1], zz), (s * d[0], d[1], zz)], spec,
                     (s * mid[0], mid[1], zz + away))
            toward = (a + b) / 2 - (c + d) / 2
            tm = (c + d) / 2 - toward * 3
            poly(n, [(s * d[0], d[1], z0), (s * c[0], c[1], z0), (s * c[0], c[1], z1), (s * d[0], d[1], z1)], spec,
                 (s * tm[0], tm[1], z))
        if ends:
            a, d = flat[0], deep[0]
            poly(n, [(s * a[0], a[1], z0), (s * d[0], d[1], z0), (s * d[0], d[1], z1), (s * a[0], a[1], z1)], spec,
                 (s * a[0], a[1] - 3, z))


def frames(n, stations):
    asm("frames")
    for i, z in enumerate(stations[:-1]):
        s = section(z)
        asm("frame_%02d" % i)
        pts = [tuple(s[k][:2]) for k in "ABCDO"]
        if z < ZR + 0.1:
            pts[0] = tuple(lerp(s["A"], s["B"], 0.2 if z > ZR - 0.1 else 0.09)[:2])
        rib(n, z, pts, 0.11 if z > ZR - 0.1 else 0.09, 0.12)


def runners(n):
    """Roller tracks and tie-down rails along the deck, the yellow handrail along both walls."""
    stations = MAIN
    for k, x in enumerate((0.72, 2.17)):
        for s in (1, -1):
            asm("track_%d_%s" % (k, "p" if s > 0 else "s"))
            for z0, z1 in zip(stations, stations[1:]):
                a, b = (s * x, floor_y(z0, x), z0), (s * x, floor_y(z1, x), z1)
                for dx0, dy0, dx1, dy1, up in ((-0.11, 0.0, -0.085, 0.035, (-1, 1)), (-0.085, 0.035, 0.085, 0.035, (0, 1)),
                                               (0.085, 0.035, 0.11, 0.0, (1, 1))):
                    q = [(a[0] + dx0, a[1] + dy0, a[2]), (a[0] + dx1, a[1] + dy1, a[2]), (b[0] + dx1, b[1] + dy1, b[2]),
                         (b[0] + dx0, b[1] + dy0, b[2])]
                    mid = np.mean(q, axis=0)
                    poly(n, q, TRACKP, (mid[0] + up[0], mid[1] + up[1], mid[2]))
            for z, away in ((stations[0], 1), (stations[-1], -1)):
                y = floor_y(z, x)
                poly(n, [(s * x - 0.11, y, z), (s * x - 0.085, y + 0.035, z), (s * x + 0.085, y + 0.035, z),
                         (s * x + 0.11, y, z)], STEELP, (s * x, y, z + away))
    for s in (1, -1):
        asm("rail_%s" % ("p" if s > 0 else "s"))
        lip = []
        for z in stations:
            sec = section(z)
            m = lerp(sec["A"], sec["B"], 0.34)
            lip.append((s * (m[0] - 0.19), m[1] + 0.09, z))
        ends = []
        for z in (stations[0], stations[-1]):
            sec = section(z)
            m = lerp(sec["A"], sec["B"], 0.34)
            ends.append((s * (m[0] - 0.005), m[1], z))
        tube(n, [ends[0]] + lip + [ends[1]], 0.032, YELLOWP, n=5)
        for z, p in list(zip(stations, lip))[1:-1]:
            sec = section(z)
            m = lerp(sec["A"], sec["B"], 0.34)
            tube(n, [p, (s * (m[0] - 0.02), m[1], z)], 0.022, STEELP, n=4)


def on_wall(z, a, b, t, s, off=0.0):
    """Point of wall strip a-b (section keys) at fraction t, pushed off into the hold; and the wall's inward normal."""
    sec = section(z)
    pa, pb = sec[a], sec[b]
    p = lerp(pa, pb, t)
    d = norm((pb[0] - pa[0], pb[1] - pa[1], 0))
    m = v3((-d[1], d[0], 0))
    if np.dot(v3((0, 4.6, z)) - p, m) < 0:
        m = -m
    p = p + m * off
    return mirror(p, s), mirror(m, s)


def lamp_box(n, z, s, length=0.9):
    p, m = on_wall(z, "C", "D", 0.35, s, 0.032)
    sec = section(z)
    d = norm(mirror(sec["D"] - sec["C"], s))
    r = np.column_stack([m, d, np.cross(m, d)])
    box(n, p, (0.09, 0.2, length), P((150, 152, 148), "metal", density=0.3),
        faces={"+x": LAMPP}, r=r)


def cargo_fittings(n):
    mids = [(a + b) / 2 for a, b in zip(MAIN, MAIN[1:])]
    # lights on the cove, every other bay
    for i, z in enumerate(mids):
        if i % 2 == 0:
            for s in (1, -1):
                asm("light_%02d_%s" % (i, "p" if s > 0 else "s"))
                lamp_box(n, z, s)
    asm("light_aft")
    for s in (1, -1):
        lamp_box(n, -39.5, s, 0.8)
    # cable runs under the cove and along the ceiling, and the air duct along the foot of the blankets
    for s in (1, -1):
        for key, a, b, t, off, r, spec in (("cable_a", "C", "D", 0.72, 0.075, 0.032, CABLEP),
                                           ("cable_b", "C", "D", 0.86, 0.082, 0.026, P((96, 98, 94), "rubber", density=0.3)),
                                           ("duct", "B", "C", 0.10, 0.17, 0.085, DUCTP)):
            asm("%s_%s" % (key, "p" if s > 0 else "s"))
            tube(n, [on_wall(z, a, b, t, s, off)[0] for z in MAIN], r, spec, n=6)
        asm("cable_c_%s" % ("p" if s > 0 else "s"))
        tube(n, [(s * 1.25, section(z)["O"][1] - 0.046, z) for z in MAIN], 0.04, CABLEP, n=5)
    # extinguishers and equipment cases on the lower walls
    for i, side in ((2, 1), (6, -1), (10, 1), (14, -1)):
        z = mids[i] + 0.35
        p, m = on_wall(z, "A", "B", 0.62, side, 0.115)
        up = mirror(norm((section(z)["B"] - section(z)["A"]) * (1, 1, 0)), side)
        asm("extinguisher_%d" % i)
        cyl(n, p - up * 0.26, p + up * 0.2, 0.095, REDP, n=9)
        cyl(n, p + up * 0.2, p + up * 0.28, 0.03, STEELP, n=6)
        tube(n, [p + up * 0.26, p + up * 0.3 + v3((0, 0, 0.07)), p + up * 0.12 + v3((0, 0, 0.092))], 0.012, BLACKP, n=4)
        r = rot(0, 0, math.degrees(math.atan2(m[1], m[0])))
        for t in (-0.16, 0.1):
            box(n, p - m * 0.07 + up * t, (0.092, 0.05, 0.22), DARKP, r=r)
    case = P((96, 104, 76), "paint", [panel(0, 0, 0.5, 0.3), corners(0.03, 0.012)], density=0.45, tile="case")
    for i, side in ((4, 1), (4, -1), (8, -1), (12, 1)):
        z = mids[i] - 0.3
        p, m = on_wall(z, "A", "B", 0.66, side, 0.105)
        asm("kit_%d_%s" % (i, "p" if side > 0 else "s"))
        box(n, p, (0.22, 0.4, 0.62), case, r=rot(0, 0, math.degrees(math.atan2(m[1], m[0]))), ch=0.025)
    # the ladder up to the flight deck, on the port wall by the nose
    asm("ladder")
    foot, head = v3((2.74, floor_y(-2.5, 2.74) - 0.01, -2.5)), v3((2.08, 7.0, -2.5))
    for dz in (-0.27, 0.27):
        tube(n, [foot + v3((0, 0, dz)), lerp(foot, head, 0.5) + v3((0.3, 0, dz)), head + v3((0, 0, dz))], 0.03, ALUP, n=6)
    for k in range(1, 15):
        t = k / 15
        p = lerp(foot, lerp(foot, head, 0.5) + v3((0.3, 0, 0)), t * 2) if t < 0.5 else \
            lerp(lerp(foot, head, 0.5) + v3((0.3, 0, 0)), head, t * 2 - 1)
        tube(n, [p + v3((0, 0, -0.27)), p + v3((0, 0, 0.27))], 0.018, ALUP, n=4, caps=False)
    asm("ladder_hatch")
    box(n, (1.9, 6.987, -2.5), (0.74, 0.06, 0.82), DARKP,
        faces={"-y": P((92, 96, 98), "paint", [panel(0, 0, 0.54, 0.62), corners(0.05, 0.016)], density=0.45)})


# ------------------------------------------------------------------ relining the old inner faces

SKINREM = {
    "body": [(723, 877), (881, 884), (900, 903), (908, 909), (931, 941), (944, 965)],
    "visor": [(26, 39), (172, 189)],
    "nose_ramp": [(5, 6), (16, 17), (22, 25), (27, 27)],
    "ramp": [(3, 3), (7, 8), (14, 14), (20, 23)],
    "clamshell_l": [(0, 0), (4, 5), (8, 9), (26, 29)],
    "clamshell_r": [(0, 0), (4, 5), (8, 9), (26, 29)],
}
# the folding toe planks are redrawn whole, in their own nodes: node -> its triangles
PLANKS = {"nose_ramp_ext": 12, "ramp_ext": 24}
CANOPY_PANES = range(966, 986)         # the body's window triangles


def indices(ranges):
    return [i for a, b in ranges for i in range(a, b + 1)]


SRC = {}


def old(node):
    return SRC[node]


def groups_of(tris, ids):
    """Coplanar, edge-joined sets of the given triangles."""
    info = []
    for i in ids:
        t = tris[i]
        nn = np.cross(t[1] - t[0], t[2] - t[0])
        if np.linalg.norm(nn) < 1e-7:
            continue
        info.append((i, t, nn / np.linalg.norm(nn)))
    parent = list(range(len(info)))

    def find(a):
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a

    for a in range(len(info)):
        for b in range(a + 1, len(info)):
            if np.dot(info[a][2], info[b][2]) < 0.985:
                continue
            shared = sum(any(np.linalg.norm(p - q) < 0.015 for q in info[b][1]) for p in info[a][1])
            if shared >= 2:
                parent[find(a)] = find(b)
    out = {}
    for a, row in enumerate(info):
        out.setdefault(find(a), []).append(row)
    return list(out.values())


def reline(node, source, ids, spec_of, skip=()):
    """The old faces again, each flat set of them one patch painted by spec_of(normal, centre, w, h) (None: left out)."""
    tris = old(source)
    for group in groups_of(tris, [i for i in ids if i not in skip]):
        pts = np.concatenate([t for _, t, _ in group])
        nn = norm(sum(np.cross(t[1] - t[0], t[2] - t[0]) for _, t, _ in group))
        c = (pts.min(0) + pts.max(0)) / 2
        r, u = basis(nn)
        w, h = np.ptp(pts @ r), np.ptp(pts @ u)
        spec = spec_of(nn, c, float(w), float(h))
        if spec is None:
            continue
        isl = island(spec, (r, u))
        for _, t, _ in group:
            face(node, list(t), None, toward=t.mean(0) + nn, isl=isl)


def hold_look(nn, c, w, h):
    """Paint of a relined face by where it looks."""
    if nn[1] > 0.7:
        return P(FLOORC, "floor", [["cargodeck"]], density=0.32)
    if nn[1] < -0.65:
        return P(CEIL, "paint", [["lines", 5, "v"], ["rivets", 0.3]], density=0.3)
    if abs(nn[2]) > 0.7:
        return P(STRUCT, "paint", [["rivets", 0.24]], density=0.4)
    if c[1] < 3.9:
        return P(BLUE, "paint", [["rivets", 0.24], ["seams", max(1, int(w / 0.9)), 1]], density=0.32)
    return P(QUILT, "canvas", [["quilt", 0.34], ["blanket", max(1, int(w / 0.9))]], density=0.3)


def ring_rib(node, source, ids, z, depth, width, spec=RIBP, pick=None):
    """A stiffening frame on relined faces: where the plane z cuts them, a bent bar standing off into the space."""
    tris = old(source)
    segs = []
    for k in ids:
        t = tris[k]
        nn = np.cross(t[1] - t[0], t[2] - t[0])
        nn = nn / max(np.linalg.norm(nn), 1e-9)
        if abs(nn[2]) > 0.8 or (pick and not pick(nn, t)):
            continue
        d = t[:, 2] - z
        cut = []
        for a, b in ((0, 1), (1, 2), (2, 0)):
            if (d[a] < 0) != (d[b] < 0):
                f = d[a] / (d[a] - d[b])
                cut.append(t[a] + f * (t[b] - t[a]))
        if len(cut) != 2 or np.linalg.norm(cut[0] - cut[1]) < 0.04:
            continue
        a, b = cut
        mid = (a + b) / 2
        if any(np.linalg.norm(mid - (c + e) / 2) < 0.05 for c, e, _ in segs):
            continue
        segs.append((a, b, norm((nn[0], nn[1], 0))))
    used = [False] * len(segs)
    for i in range(len(segs)):
        if used[i]:
            continue
        used[i] = True
        chain, normals = [segs[i][0], segs[i][1]], [segs[i][2]]
        grew = True
        while grew:
            grew = False
            for j, (c, e, mm) in enumerate(segs):
                if used[j]:
                    continue
                for last, p, q in ((True, c, e), (True, e, c), (False, c, e), (False, e, c)):
                    if np.linalg.norm(p - chain[-1 if last else 0]) < 0.03 and np.dot(mm, normals[-1 if last else 0]) > -0.2:
                        if last:
                            chain.append(q)
                            normals.append(mm)
                        else:
                            chain.insert(0, q)
                            normals.insert(0, mm)
                        used[j] = grew = True
                        break
                if grew:
                    break
        deep = []
        for k, p in enumerate(chain):
            before, after = normals[max(k - 1, 0)], normals[min(k, len(normals) - 1)]
            m = norm(before + after)
            deep.append(p + m * (depth / max(float(np.dot(m, before)), 0.6)))
        half = v3((0, 0, width / 2))
        for k in range(len(chain) - 1):
            a, b, c, e = chain[k], chain[k + 1], deep[k + 1], deep[k]
            mid = (a + b + c + e) / 4
            for o, away in ((half, 1.0), (-half, -1.0)):
                poly(node, [a + o, b + o, c + o, e + o], spec, mid + o + v3((0, 0, away)))
            poly(node, [e - half, c - half, c + half, e + half], spec, mid + normals[k] * 3)
        for k, other in ((0, 1), (-1, -2)):
            a, e = chain[k], deep[k]
            poly(node, [a - half, e - half, e + half, a + half], spec, a + norm(a - chain[other]) * 9)


# ------------------------------------------------------------------ the nose

def nose_hold():
    """Body faces ahead of the long hold, and the aft ledges' lips."""
    n = "interior"
    asm("shell_nose")
    ids = [735, 737, 738, 739, 754, 756, 757, 758, 790, 791, 796, 797, 849, 850, 855, 856, 900, 901, 902, 903,
           802, 803, 804, 805, 806, 861, 862, 863, 864, 865, 944, 945, 946, 947, 948, 949]
    reline(n, "body", ids, hold_look)
    asm("shell_hinge")
    reline(n, "body", [881, 882, 883, 884], lambda nn, c, w, h: P(STRUCT, "metal", [["rivets", 0.3]], density=0.35))
    asm("shell_rim")
    reline(n, "body", [724, 725, 743, 744], lambda nn, c, w, h: P(STRUCT, "metal", [["rivets", 0.18]], density=0.4))
    asm("nose_frames")
    walls = [737, 738, 739, 756, 757, 758, 790, 791, 796, 797, 849, 850, 855, 856, 944, 945, 946, 947, 948, 949]
    for z in (-0.35, 0.9):
        ring_rib(n, "body", walls, z, 0.09, 0.11)


def visor():
    n = "visor_in"
    asm("shell_visor")
    ids = indices(SKINREM["visor"])

    def look(nn, c, w, h):
        if nn[2] < -0.9 and c[2] > 5.2:
            return P(STRUCT, "paint", [panel(0, 0, w * 0.82, h * 0.78), ["lattice", 0.72], edgebolts(0.1, 0.3, 0.018)],
                     density=0.4)
        if nn[2] < -0.7:
            return P(STRUCT, "metal", [["rivets", 0.16]], density=0.4)
        if nn[1] > 0.75 and c[1] < 4.0:
            return P(BLUED, "paint", [["seams", 4, 3], ["rivets", 0.24]], density=0.32)
        if nn[1] > 0.6 and c[1] > 6:
            return P(CEIL, "paint", [["rivets", 0.3]], density=0.25)
        return P(BLUE, "paint", [["rivets", 0.2], ["seams", max(1, int(w / 0.8)), max(1, int(h / 0.9))]], density=0.34)

    reline(n, "visor", ids, look)
    walls = [26, 27, 174, 175, 176, 177]
    for z in (2.3, 3.75, 5.2):
        asm("visor_frame_%d" % int(z))
        ring_rib(n, "visor", walls, z, 0.1, 0.09, pick=lambda nn, t: abs(nn[2]) < 0.35)
    # the visor's front wall: a lock fitting and two struts
    asm("visor_lock")
    box(n, (0, 5.45, 6.04), (0.7, 0.34, 0.12), DARKP, faces={"-z": P(DARK, "paint", [corners(0.04, 0.014)], density=0.5)})
    cyl(n, (0, 5.45, 5.98), (0, 5.45, 5.9), 0.1, STEELP, n=10)
    for s in (1, -1):
        asm("visor_strut_%d" % s)
        tube(n, [(s * 1.5, 3.7, 6.07), (s * 1.5, 4.0, 5.9), (s * 0.33, 5.45, 5.99)], 0.05, ALUP, n=6)
    asm("visor_sign")
    K.stencil(n, (0, 4.35, 6.1), (0, 0, -1), 1.5, 0.2, "STAND CLEAR - VISOR", bg=STRUCT, ink=INK)


def deck_strips(n, source, top, edge_x, name, rails=True, tracks=(0.72, 2.17)):
    """Roller tracks and kerbs on a ramp deck, laid on its faces `top`."""
    tris = old(source)
    faces = []
    for i in top:
        t = tris[i]
        nn = norm(np.cross(t[1] - t[0], t[2] - t[0]))
        faces.append((t, nn))
    zs = np.concatenate([t[:, 2] for t, _ in faces])
    z0, z1 = zs.min() + 0.06, zs.max() - 0.06

    def height(x, z):
        for t, nn in faces:
            a, b, c = t[:, [0, 2]]
            m = np.array((b - a, c - a)).T
            if abs(np.linalg.det(m)) < 1e-9:
                continue
            u, v = np.linalg.solve(m, np.array((x, z)) - a)
            if u >= -1e-3 and v >= -1e-3 and u + v <= 1 + 1e-3:
                return t[0][1] + u * (t[1][1] - t[0][1]) + v * (t[2][1] - t[0][1]), nn
        return None

    def bar(xc, half, rise, spec, label):
        asm(label)
        zz = np.linspace(z0, z1, 3)
        for a, b in zip(zz, zz[1:]):
            ha, hb = height(xc, a), height(xc, b)
            if ha is None or hb is None:
                continue
            for dx0, dy0, dx1, dy1, out in ((-half, 0, -half * 0.75, rise, (-1, 1)), (-half * 0.75, rise, half * 0.75, rise, (0, 1)),
                                            (half * 0.75, rise, half, 0, (1, 1))):
                q = [(xc + dx0, ha[0] + dy0, a), (xc + dx1, ha[0] + dy1, a), (xc + dx1, hb[0] + dy1, b), (xc + dx0, hb[0] + dy0, b)]
                mid = np.mean(q, axis=0)
                poly(n, q, spec, (mid[0] + out[0], mid[1] + out[1] * 3, mid[2]))
        for z, away in ((z0, -1), (z1, 1)):
            h = height(xc, z)
            if h:
                poly(n, [(xc - half, h[0], z), (xc - half * 0.75, h[0] + rise, z), (xc + half * 0.75, h[0] + rise, z),
                         (xc + half, h[0], z)], STEELP, (xc, h[0], z + away))

    for s in (1, -1):
        for k, x in enumerate(tracks):
            bar(s * x, 0.11, 0.035, TRACKP, "%s_track_%d_%d" % (name, k, s))
        if rails:
            bar(s * edge_x, 0.075, 0.09, YELLOWP, "%s_kerb_%d" % (name, s))


def ramp_spec(nn, c, w, h):
    return P(FLOORC, "floor", [["cleats", 0.42], ["hazard", 0.16]], density=0.34)


def nose_ramp():
    n = "nose_ramp_in"
    asm("shell_nose_ramp")
    reline(n, "nose_ramp", [22, 23, 24, 25], ramp_spec)
    reline(n, "nose_ramp", [5, 6, 16, 17], lambda nn, c, w, h: P(STRUCT, "metal", [["stripes", 0, 0, w * 0.9, 0.18,
                                                                                   list(YELLOW), list(INK)]], density=0.4))
    reline(n, "nose_ramp", [27], lambda nn, c, w, h: P(STRUCT, "metal", [["rivets", 0.3]], density=0.35))
    deck_strips(n, "nose_ramp", [22, 23, 24, 25], 2.3, "nose_ramp", tracks=(0.72, 1.7))


PLANKP = lambda nn, c, w, h: P(STRUCT, "metal", [["rivets", 0.4]], density=0.3)


def hazard_lip(nn, c, w, h):
    return P(YELLOW, "paint", [["stripes", 0, 0, w, h, list(YELLOW), list(INK)]], density=0.4)


def nose_ramp_ext():
    n = "nose_ramp_ext"
    asm("shell_nose_ext")
    reline(n, n, [8, 9], ramp_spec)
    reline(n, n, [0, 1], hazard_lip)
    reline(n, n, [2, 3, 4, 5, 6, 7, 10, 11], PLANKP)
    deck_strips(n, n, [8, 9], 2.2, "nose_ext", tracks=(0.72, 1.7))


def ramp():
    n = "ramp_in"
    asm("shell_ramp")
    reline(n, "ramp", [20, 21, 22, 23], ramp_spec)
    reline(n, "ramp", [8, 14], lambda nn, c, w, h: P(STRUCT, "metal", [["rivets", 0.3]], density=0.35))
    reline(n, "ramp", [3, 7], lambda nn, c, w, h: P(STRUCT, "metal", density=0.35))
    deck_strips(n, "ramp", [20, 21, 22, 23], 2.55, "ramp")


def ramp_ext():
    n = "ramp_ext"
    asm("shell_ramp_ext")
    reline(n, n, [8, 9, 20, 21], ramp_spec)
    reline(n, n, [0, 1, 12, 13], hazard_lip)
    reline(n, n, [2, 3, 4, 5, 6, 7, 10, 11, 14, 15, 16, 17, 18, 19, 22, 23], PLANKP)
    for s in (1, -1):
        for x in (0.8, 2.05):
            asm("ext_kerb_%d_%d" % (s, int(x * 10)))
            a, b = v3((s * x, 2.19, -34.99)), v3((s * x, 5.26, -41.02))
            up = norm((0, 0.89, 0.46))
            tube(n, [a + up * 0.04, b + up * 0.04], 0.045, YELLOWP, n=5)


def clamshell(side):
    node, src = "clamshell_%s_in" % side, "clamshell_%s" % side
    asm("shell_clam_" + side)
    # stiffeners are painted: bars standing off these thin leaves showed as loose rods past their edges
    reline(node, src, indices(SKINREM[src]), lambda nn, c, w, h: P(BLUED, "paint", [
        ["lines", max(2, int(h / 1.2)), "u"], ["seams", max(1, int(w / 0.8)), 1], ["rivets", 0.28]], density=0.3))


# ------------------------------------------------------------------ flight deck and crew deck

ZU = -4.1                       # crew deck's rear bulkhead
DECK_Y = 7.05
# upper deck half section behind the flight deck (port), floor to crown
UPPER = ((2.25, DECK_Y), (2.08, 7.52), (1.46, 8.31), (0.74, 8.88), (0.0, 9.07))
ROWS = (ZU, -2.72, -1.34, 0.86)

TRIMP = P(TRIM, "paint", density=0.45)
SEATP = P(SEATB, "paint", density=0.6)
NAVYP = P(NAVY, "canvas", density=0.7)
FLEECEP = P(FLEECE, "fleece", density=0.7)
GREYP = P((120, 124, 122), "metal", density=0.6)
WHITEP = P(WHITE, "paint", density=0.8)
BLACKM = P((26, 27, 29), "paint", density=0.7)

# window openings: sill and header lines (port side, rear to nose)
def glazing(line, depth=0.04):
    """The window frame lines, set inward of the panes so that no frame stands proud of the skin."""
    out = []
    for p in line:
        d = norm((-p[0], 7.95 - p[1], 2.2 - p[2]))
        q = v3(p) + d * depth
        out.append((0.0 if p[0] == 0 else float(q[0]), float(q[1]), float(q[2])))
    return tuple(out)


SILL = glazing(((1.72, 7.70, 2.18), (1.62, 7.70, 2.59), (1.32, 7.71, 3.16), (1.12, 7.775, 3.34), (0.45, 7.782, 3.69),
                (0.0, 7.792, 3.79)))
HEAD = glazing(((1.22, 8.37, 1.90), (1.10, 8.37, 2.23), (1.02, 8.37, 2.42), (0.93, 8.37, 2.64), (0.34, 8.38, 3.09),
                (0.0, 8.41, 3.15)))
FLOORLINE = ((2.25, DECK_Y, 0.86), (1.86, 7.03, 3.64), (1.30, 7.02, 4.60), (0.73, 6.95, 5.32), (0.0, 7.06, 5.36))
KNEE = ((2.08, 7.52, 0.86), (1.82, 7.38, 2.96), (1.33, 7.40, 3.64), (0.60, 7.32, 4.57), (0.0, 7.40, 4.57))
REAR_ROOF = ((1.46, 8.31, 0.86), (0.74, 8.88, 0.86), (0.0, 9.07, 0.86))
MID_ROOF = ((1.12, 8.50, 1.80), (0.70, 8.68, 2.05), (0.0, 8.86, 2.07))
FRONT_ROOF = ((0.70, 8.49, 2.56), (0.0, 8.47, 2.97))

# seat eyes (the seat sockets) and cameras
SEATS = {"pilot": ((0.62, 8.16, 2.35), 0, "pilot"), "copilot": ((-0.62, 8.16, 2.35), 0, "pilot"),
         "troop_0": ((0.83, 8.34, -0.55), 90, "crew"), "troop_1": ((-0.83, 8.34, -0.55), -90, "crew"),
         "troop_2": ((0.72, 8.34, -2.65), 0, "crew"), "troop_3": ((-0.72, 8.34, -2.65), 0, "crew")}
VIEWS = {"pilot": (0.62, 8.12, 2.72), "copilot": (-0.62, 8.12, 2.72), "troop_0": (0.88, 8.34, -0.55),
         "troop_1": (-0.88, 8.34, -0.55), "troop_2": (0.72, 8.34, -2.60), "troop_3": (-0.72, 8.34, -2.60)}


def sheet_isl(spec, frame):
    return island(spec, (v3(frame[0]), v3(frame[1])))


def panelled(n, polys, spec, frame, inside=(0.0, 8.0, 0.5)):
    """Faces projected onto one patch, each turned to the deck's middle."""
    isl = sheet_isl(spec, frame)
    for pts in polys:
        pts = [v3(p) for p in pts]
        c = sum(pts) / len(pts)
        aim = v3((0.0, 7.9, min(max(c[2] - 0.6, -3.5), 2.6)))
        face(n, pts, None, toward=aim, isl=isl)


def upper_shell(n):
    asm("shell_upper_floor")
    floor = P(DECKB, "floor", [["diamond", 0.11]], density=0.4, tile="deckfloor")
    for s in (1, -1):
        for z0, z1 in zip(ROWS, ROWS[1:]):
            for x0, x1 in ((0.0, 1.1), (1.1, 2.25)):
                poly(n, [(s * x0, DECK_Y, z0), (s * x1, DECK_Y, z0), (s * x1, DECK_Y, z1), (s * x0, DECK_Y, z1)], floor,
                     (s * x0, 20, z0))
    asm("shell_upper_walls")
    kinds = (P(TRIM, "paint", [["seams", 2, 1], ["rivets", 0.2]], density=0.4, tile="uw_lo"),
             P(TRIM, "paint", [["seams", 2, 1], ["breakers", 0.0, 0.0, 0.7, 0.4]], density=0.45, tile="uw_mid"),
             P(LINER, "canvas", [["quilt", 0.3]], density=0.35, tile="uw_roof"),
             P(LINER, "paint", [["seams", 2, 1], ["lines", 2, "v"]], density=0.35, tile="uw_crown"))
    for s in (1, -1):
        for k, spec in enumerate(kinds):
            (x0, y0), (x1, y1) = UPPER[k], UPPER[k + 1]
            for z0, z1 in zip(ROWS, ROWS[1:]):
                poly(n, [(s * x0, y0, z0), (s * x1, y1, z0), (s * x1, y1, z1), (s * x0, y0, z1)], spec, (0, 7.8, (z0 + z1) / 2))
    asm("shell_upper_rear")
    ring = [(x, y, ZU) for x, y in UPPER] + [(-x, y, ZU) for x, y in UPPER[-2::-1]]
    poly(n, ring, P(TRIM, "paint", [panel(0, -0.15, 3.4, 1.5), edgebolts(0.12, 0.34, 0.016), ["door", 0.0, -0.2, 0.74, 1.6],
                                    ["breakers", -1.3, -0.3, 0.7, 0.55], ["placard", 1.3, -0.2, 0.6, 0.34]], density=0.5),
         (0, 8.0, 9))


def flight_shell(n):
    a, b, s_, h = FLOORLINE, KNEE, SILL, HEAD
    u0, i0, j0 = REAR_ROOF
    u1, i1, j1 = MID_ROOF
    i2, j2 = FRONT_ROOF
    asm("shell_deck_floor")
    ring = list(a) + [(-p[0], p[1], p[2]) for p in a[-2::-1]]
    floor = P(DECKB, "floor", [["diamond", 0.11]], density=0.42)
    isl = sheet_isl(floor, ((-1, 0, 0), (0, 0, 1)))
    hub = v3((0.0, 7.052, 2.6))
    for p, q in zip(ring, ring[1:] + ring[:1]):
        face(n, [hub, v3(p), v3(q)], None, toward=(0, 20, 2.6), isl=isl)
    for s in (1, -1):
        m = lambda pts: [mirror(p, s) for p in pts]
        side = "p" if s > 0 else "s"
        asm("shell_deck_side_" + side)
        wall = P(TRIM, "paint", [["rivets", 0.16], ["breakers", -0.35 * s, -0.12, 0.5, 0.24]], density=0.45)
        panelled(n, [m(q) for q in ((a[0], a[1], b[1], b[0]), (a[1], b[2], b[1]), (b[0], b[1], s_[1], s_[0]),
                                    (b[1], b[2], s_[2], s_[1]), (b[0], s_[0], h[0]), (b[0], h[0], u0))],
                 wall, ((0, 0, s), (0, 1, 0)))
        asm("shell_deck_nose_" + side)
        nose = P((92, 100, 106), "paint", [["rivets", 0.2]], density=0.28)
        panelled(n, [m(q) for q in ((a[1], a[2], b[2]), (a[2], b[3], b[2]), (a[2], a[3], b[3]), (a[3], b[4], b[3]),
                                    (a[3], a[4], b[4]), (b[2], s_[3], s_[2]), (b[2], b[3], s_[4], s_[3]),
                                    (b[3], b[4], s_[5], s_[4]))],
                 nose, ((-1, 0, 0), (0, 1, 0)))
        asm("shell_deck_roof_" + side)
        roof = P(LINER, "paint", [["rivets", 0.22]], density=0.4)
        panelled(n, [m(q) for q in ((u0, h[0], u1), (u0, u1, i1, i0), (i0, i1, j1, j0), (u1, h[0], h[1]), (u1, h[1], i1),
                                    (i1, h[1], h[2]), (i1, h[2], h[3], i2), (i2, h[3], h[4]), (i2, h[4], j2),
                                    (j2, h[4], h[5]), (i1, i2, j2, j1))],
                 roof, ((-1, 0, 0), (0, 0, -1)))
    # window frames: sill and header rails across the front, posts between the panes
    asm("window_frames")
    for line, r in ((SILL, 0.024), (HEAD, 0.024)):
        path = list(line) + [(-p[0], p[1], p[2]) for p in line[-2::-1]]
        tube(n, path, r, BLACKM, n=6)
    for s in (1, -1):
        for lo, hi, r in ((0, 0, 0.024), (1, 2, 0.02), (2, 3, 0.021), (4, 4, 0.021)):
            asm("post_%d_%s" % (lo, "p" if s > 0 else "s"))
            tube(n, [mirror(SILL[lo], s), mirror(HEAD[hi], s)], r, BLACKM, n=6)


def on_line(p, line):
    """The point of a frame polyline (port side) nearest to p (either side)."""
    side = -1.0 if p[0] < -1e-3 else 1.0
    q = v3((abs(p[0]), p[1], p[2]))
    best = None
    for a, b in zip(line, line[1:]):
        a, b = v3(a), v3(b)
        t = min(max(float(np.dot(q - a, b - a) / np.dot(b - a, b - a)), 0.0), 1.0)
        c = a + (b - a) * t
        if best is None or np.linalg.norm(q - c) < best[0]:
            best = (np.linalg.norm(q - c), c)
    return mirror(best[1], side)


def reveals(n):
    """From each pane's sill, head and aft edges to the frame lines inside: seen through the clear panes, the lining
    then reaches the skin and nothing is looked past."""
    tris = old("body")
    edges = {}
    for i in CANOPY_PANES:
        for a, b in ((0, 1), (1, 2), (2, 0)):
            key = tuple(sorted((tuple(tris[i][a].round(2)), tuple(tris[i][b].round(2)))))
            edges.setdefault(key, []).append((tris[i][a], tris[i][b]))
    dark = P((40, 42, 46), "paint", density=0.5, noedge=True)
    count = 0
    for uses in edges.values():
        if len(uses) != 1:
            continue
        a, b = uses[0]
        mid = (a + b) / 2
        if mid[1] < 7.95:
            line = SILL
        elif mid[1] > 8.3:
            line = HEAD
        elif mid[2] < 2.4 and abs(mid[0]) > 1.3:
            line = (SILL[0], HEAD[0])
        else:
            continue
        asm("shell_reveal_%d" % count)
        count += 1
        qa, qb = on_line(a, line), on_line(b, line)
        for tri in ((a, b, qb), (a, qb, qa)):
            if np.linalg.norm(np.cross(tri[1] - tri[0], tri[2] - tri[0])) > 2e-5:
                poly(n, list(tri), dark, (0.0, 7.95, 2.3))


def instruments(n):
    """Main panel in three plates, glareshield, fire handles."""
    top_y, low_y, top_z, low_z = 7.745, 7.365, 3.305, 3.345
    lean = lambda y: low_z + (top_z - low_z) * (y - low_y) / (top_y - low_y)
    centre = [["tapes", -0.2, -0.02, 0.085, 0.2], ["tapes", -0.095, -0.02, 0.085, 0.2], ["tapes", 0.01, -0.02, 0.085, 0.2],
              dial(-0.22, 0.135, 0.034, 0.2), dial(-0.13, 0.135, 0.034, 0.62), dial(-0.04, 0.135, 0.034, 0.44),
              dial(0.15, 0.095, 0.06, 0.75), dial(0.15, -0.06, 0.06, 0.3), ["scope", 0.3, 0.08, 0.14, 0.13],
              ["annun", 0.29, -0.08, 0.15, 0.07, 2, 3], ["annun", -0.07, -0.155, 0.4, 0.034, 1, 8],
              knob(0.26, -0.15, 0.016), knob(0.33, -0.15, 0.016)]
    asm("panel_centre")
    quad = lambda x0, x1, t0, t1, d: [(x0, low_y, low_z + d), (x1, low_y, low_z + d), (t1, top_y, top_z + d),
                                      (t0, top_y, top_z + d)]
    poly(n, quad(-0.40, 0.40, -0.40, 0.40, -0.012), P(PANEL, "paint", centre, density=2.2), (0, 8, 0))
    # edges of the proud centre plate
    for x, away in ((-0.40, -1), (0.40, 1)):
        poly(n, [(x, low_y, low_z - 0.012), (x, top_y, top_z - 0.012), (x, top_y, top_z + 0.002), (x, low_y, low_z + 0.002)],
             P(PANEL, "paint", density=0.5), (x + away, 7.55, 3.3))
    for s in (1, -1):
        asm("panel_%s" % ("pilot" if s > 0 else "copilot"))
        # u runs to starboard: the instrument cluster sits in front of each pilot
        k = -s
        cx = 0.07 * k
        d = [["adi", cx - 0.1 * k, 0.065, 0.074], ["hsi", cx - 0.1 * k, -0.095, 0.07], dial(cx + 0.065 * k, 0.085, 0.052, 0.35),
             dial(cx + 0.065 * k, -0.045, 0.05, 0.6), dial(cx - 0.265 * k, 0.085, 0.052, 0.8),
             ["tapes", cx - 0.265 * k, -0.075, 0.075, 0.15], dial(cx + 0.185 * k, 0.04, 0.038, 0.1),
             dial(cx + 0.185 * k, -0.062, 0.034, 0.55), ["annun", cx + 0.065 * k, -0.14, 0.13, 0.036, 1, 3],
             ["annun", cx - 0.1 * k, 0.16, 0.16, 0.026, 1, 4]]
        poly(n, [(s * 0.40, low_y, low_z), (s * 1.52, low_y, low_z), (s * 1.16, top_y, top_z), (s * 0.40, top_y, top_z)],
             P(PANEL, "paint", d + [corners(0.03, 0.008)], density=2.2), (s * 0.7, 8, 0))
    asm("shell_glare")
    shield = P((34, 35, 37), "vinyl", density=0.35)
    front = [(1.12, 7.773, 3.34), (0.45, 7.78, 3.69), (0.0, 7.79, 3.79)]
    pts = [(-1.17, 7.742, 3.305), (1.17, 7.742, 3.305)] + front + [(-p[0], p[1], p[2]) for p in front[-2::-1]]
    isl = sheet_isl(shield, ((-1, 0, 0), (0, 0, 1)))
    hub = v3((0.0, 7.766, 3.45))
    for p, q in zip(pts, pts[1:] + pts[:1]):
        face(n, [hub, v3(p), v3(q)], None, toward=(0, 20, 3.4), isl=isl)
    asm("glare_lip")
    box(n, (0, 7.748, 3.292), (2.34, 0.026, 0.042), BLACKM)
    asm("fire_handles")
    face_d = [["stripes", 0, 0, 0.74, 0.066, list(YELLOW), list(INK)]] + \
             [R(x, 0.0, 0.085, 0.052, RED) for x in (-0.24, -0.08, 0.08, 0.24)]
    box(n, (0, 7.797, 3.335), (0.78, 0.074, 0.075), BLACKM, faces={"-z": P(BLACK, "paint", face_d, density=1.7)})
    for x in (-0.24, -0.08, 0.08, 0.24):
        cyl(n, (x, 7.80, 3.30), (x, 7.80, 3.262), 0.011, STEELP, n=6)
        box(n, (x, 7.80, 3.252), (0.048, 0.044, 0.022), REDP)
    for s in (1, -1):
        asm("autopilot_%s" % ("p" if s > 0 else "s"))
        face_d = [knob(x, 0.0, 0.012) for x in (-0.13, -0.075, 0.075, 0.13)] + [["annun", 0.0, 0.0, 0.07, 0.03, 1, 2]]
        box(n, (s * 0.62, 7.787, 3.33), (0.34, 0.056, 0.072), BLACKM, faces={"-z": P(BLACK, "paint", face_d, density=1.7)})
    # rudder pedals under the panel
    for s in (1, -1):
        for dx in (-0.17, 0.17):
            asm("pedal_%d_%d" % (s, int(dx * 10)))
            x = s * 0.6 + dx
            box(n, (x, 7.225, 3.17), (0.15, 0.18, 0.035), DARKP, r=rot(0, 24, 0),
                faces={"-z": P((54, 56, 58), "floor", [["ribs", 5]], density=0.8, tile="pedal")})
            tube(n, [(x, 7.04, 3.23), (x, 7.21, 3.195)], 0.022, STEELP, n=5)


def pedestal(n):
    asm("pedestal")
    top = [["radios", 0.0, 0.0, 0.52, 1.24]]
    side = [["vents", 0.0, -0.06, 0.9, 0.12, 3], ["seams", 4, 1]]
    box(n, (0, 7.215, 2.11), (0.56, 0.36, 1.30), P((40, 42, 46), "paint", density=0.6), ch=0.0,
        faces={"+y": P((46, 50, 56), "paint", top, density=1.6, unique=True),
               "+x": P((40, 42, 46), "paint", side, density=0.5), "-x": P((40, 42, 46), "paint", side, density=0.5),
               "-z": P((40, 42, 46), "paint", [["vents", 0, 0, 0.44, 0.2, 5]], density=0.5)})
    asm("quadrant")
    box(n, (0, 7.19, 3.01), (0.56, 0.31, 0.50), P((34, 35, 38), "paint", density=0.5), ch=0.0)
    drum = P((30, 31, 34), "metal", [["bands", 0.19]], density=0.7)
    cyl(n, (-0.285, 7.36, 3.02), (0.285, 7.36, 3.02), 0.125, drum, n=14, axial=True,
        cap0=P(BLACK, "metal", [["radial", 0, 0, 0.1, 10]], density=0.8),
        cap1=P(BLACK, "metal", [["radial", 0, 0, 0.1, 10]], density=0.8))
    knobp = P((176, 178, 172), "paint", density=0.8)
    for i, x in enumerate((-0.135, -0.075, 0.045, 0.105)):
        asm("throttle_%d" % i)
        tip = (x, 7.605, 2.88 - 0.015 * (i % 2))
        tube(n, [(x, 7.45, 3.0), tip], 0.012, STEELP, n=4)
        cyl(n, (x - 0.024, tip[1], tip[2]), (x + 0.032, tip[1], tip[2]), 0.021, knobp, n=8)
    for s in (1, -1):
        asm("lever_%s" % ("p" if s > 0 else "s"))
        tube(n, [(s * 0.215, 7.45, 3.0), (s * 0.215, 7.545, 2.86)], 0.011, STEELP, n=4)
        box(n, (s * 0.215, 7.557, 2.85), (0.05, 0.036, 0.036), WHITEP if s > 0 else knobp)
    asm("pedestal_rail")
    tube(n, [(-0.255, 7.39, 1.56), (-0.255, 7.49, 1.43), (0.255, 7.49, 1.43), (0.255, 7.39, 1.56)], 0.016, ALUP, n=6)


def side_consoles(n):
    for s in (1, -1):
        side = "p" if s > 0 else "s"
        asm("console_" + side)
        top = [["radios", 0.0, 0.0, 0.30, 1.18]]
        box(n, (s * 1.66, 7.24, 2.05), (0.34, 0.42, 1.40), P(TRIM, "paint", density=0.45), ch=0.0,
            faces={"+y": P((52, 58, 66), "paint", top, density=1.25, tile="console_top"),
                   ("-x" if s > 0 else "+x"): P(TRIM, "paint", [["seams", 3, 1], ["vents", -0.4, -0.05, 0.4, 0.18, 4],
                                                                  ["placard", 0.35, 0.03, 0.3, 0.14]], density=0.55)})
        asm("mask_" + side)
        box(n, (s * 1.76, 7.50, 1.42), (0.13, 0.11, 0.18), P((84, 104, 60), "paint", [corners(0.02, 0.008)], density=0.7), ch=0.03)
        tube(n, [(s * 1.76, 7.53, 1.5), (s * 1.71, 7.62, 1.56), (s * 1.66, 7.56, 1.66), (s * 1.68, 7.45, 1.74)], 0.016, BLACKP)
    # nose wheel tiller beside the pilot
    asm("tiller")
    c = v3((1.63, 7.60, 2.66))
    tube(n, [c + v3((0.085 * math.cos(a), 0.0, 0.085 * math.sin(a))) for a in np.linspace(0, 6.283, 11)[:-1]], 0.014, WHITEP,
         n=5, closed=True)
    tube(n, [c + v3((-0.085, 0, 0)), c + v3((0.085, 0, 0))], 0.011, WHITEP, n=4)
    cyl(n, (1.63, 7.45, 2.66), (1.63, 7.605, 2.66), 0.022, STEELP, n=7)


def overhead(n):
    asm("overhead")
    r = rot(0, 24, 0)
    box(n, (0, 8.567, 2.55), (0.62, 0.13, 0.76), BLACKM, r=r, ch=0.0,
        faces={"-y": P((34, 36, 40), "paint", [["radios", 0, 0, 0.58, 0.72]], density=1.35, unique=True)})
    asm("dome_deck")
    box(n, (0, 8.93, 1.35), (0.34, 0.075, 0.2), GREYP, faces={"-y": LAMPP})
    for s in (1, -1):
        asm("eyebrow_%s" % ("p" if s > 0 else "s"))
        box(n, (s * 0.62, 8.715, 1.62), (0.34, 0.1, 0.34), BLACKM, r=rot(0, 16, -s * 28),
            faces={"-y": P((38, 40, 44), "paint", [["breakers", 0, 0, 0.28, 0.28]], density=0.8, tile="eyebrow")})


def yokes():
    column = P((28, 29, 31), "paint", density=0.8)
    for node, wheel, s in (("yoke", "yoke_wheel", 1), ("yoke_2", "yoke_wheel_2", -1)):
        x = s * 0.58
        asm("yoke_" + node)
        cyl(node, (x, 7.04, 2.95), (x, 7.13, 2.945), 0.085, BLACKP, n=10, r1=0.045)
        box(node, (x, 7.365, 2.89), (0.07, 0.56, 0.062), column, r=rot(0, -12.4, 0), ch=0.0,
            faces={"-z": P(BLACK, "paint", [R(0, 0.05, 0.036, 0.1, (176, 176, 168))], density=1.0, tile="column")})
        asm("wheel_" + node)
        emblem = P((74, 66, 86), "paint", [["emblem", 0, 0.012, 0.043]], density=3.6, tile="emblem")
        box(wheel, (x, 7.675, 2.805), (0.115, 0.135, 0.075), column, ch=0.026, faces={"-z": emblem})
        for t in (1, -1):
            tube(wheel, [(x + t * 0.04, 7.63, 2.80), (x + t * 0.13, 7.625, 2.795), (x + t * 0.19, 7.665, 2.785),
                         (x + t * 0.205, 7.75, 2.775), (x + t * 0.185, 7.865, 2.765)], 0.022, column, n=6)
            box(wheel, (x + t * 0.183, 7.878, 2.762), (0.042, 0.04, 0.05), column)
        box(wheel, (x + s * 0.183, 7.897, 2.747), (0.018, 0.018, 0.018), REDP)


def seat(n, name):
    (ex, ey, ez), yaw, style = SEATS[name]
    r = rot(yaw, 0, 0)
    w = lambda x, y, z: v3((ex, 0, ez)) + r @ v3((x, 0, z)) + v3((0, y, 0))
    pilot = style == "pilot"
    sit = ey - (1.045 if pilot else 1.075)
    cover = FLEECEP if pilot else NAVYP
    back_rear = P(SEATB, "paint", [["pocket", 0, -0.1, 0.34, 0.3], corners(0.025, 0.009)], density=0.75, tile="seat_back")
    belts = P(FLEECE if pilot else NAVY, "fleece" if pilot else "canvas", [["belts", 0.1]], density=0.75,
              tile="belts_" + style)
    asm("seat_" + name)
    cyl(n, w(0, 7.045, -0.02), w(0, 7.075, -0.02), 0.19, DARKP, n=12)
    if sit - 0.1 > 7.09:
        cyl(n, w(0, 7.07, -0.02), w(0, sit - 0.1, -0.02), 0.065, STEELP, n=8)
    box(n, w(0, sit - 0.085, 0.0), (0.48, 0.05, 0.46), SEATP, r=r)
    box(n, w(0, sit - 0.03, 0.015), (0.45, 0.062, 0.43), cover, r=r, ch=0.022)
    height = 0.80
    box(n, w(0, sit - 0.07 + height / 2, -0.225), (0.46, height, 0.085), SEATP, r=r, ch=0.025, faces={"+z": belts, "-z": back_rear})
    top = sit - 0.07 + height
    hy = ey - 0.11
    for dx in (-0.08, 0.08):
        tube(n, [w(dx, top - 0.03, -0.235), w(dx, hy - 0.05, -0.275)], 0.012, STEELP, n=4)
    box(n, w(0, hy, -0.275), (0.30, 0.19, 0.085), cover, r=r, ch=0.025)
    for dx in (-0.285, 0.285):
        arm = ey - 0.875
        box(n, w(dx, arm, -0.015), (0.056, 0.045, 0.34), NAVYP, r=r)
        tube(n, [w(dx * 0.82, sit - 0.085, -0.13), w(dx, sit - 0.085, -0.14), w(dx, arm - 0.01, -0.14)], 0.016, SEATP, n=5)


def engineer_side(n):
    """Starboard of the crew deck: the engineers' desk and their wall of instruments."""
    s = -1
    asm("fe_desk")
    box(n, (s * 1.79, 7.672, -0.57), (0.44, 0.036, 2.56), P((150, 156, 150), "paint", density=0.45), ch=0.0,
        faces={"+y": P((150, 156, 150), "paint", [["sheetpaper", 0.45, 0.02, 0.26, 0.34], ["sheetpaper", -0.62, 0.0, 0.3, 0.3],
                                                  ["rivets", 0.3]], density=0.55)})
    asm("fe_cabinet")
    box(n, (s * 1.835, 7.355, -0.57), (0.27, 0.61, 2.5), TRIMP, ch=0.0,
        faces={"+x": P(TRIM, "paint", [["seams", 5, 1], ["handles", 5, 0.12], ["vents", 0.9, -0.16, 0.34, 0.14, 4]], density=0.5)})
    bottom, upper = v3((s * 1.875, 7.735, 0)), v3((s * 1.395, 8.325, 0))
    d = norm(upper - bottom)
    m = v3((-d[1], d[0], 0))
    if m[0] * s > 0:
        m = -m
    r = np.column_stack([m, d, np.cross(m, d)])
    length = float(np.linalg.norm(upper - bottom))
    face_key = "+x"
    boards = (("fe_engines", 0.31, [["grid_dials", 0, 0.02, 0.8, 0.66, 4, 4], corners(0.02, 0.008)]),
              ("fe_fuel", -0.57, [["schematic", 0, 0.02, 0.8, 0.66], corners(0.02, 0.008)]),
              ("fe_power", -1.45, [["breakers", 0, -0.2, 0.78, 0.26], ["grid_dials", -0.2, 0.17, 0.36, 0.3, 2, 2],
                                   ["annun", 0.22, 0.2, 0.34, 0.2, 4, 4], corners(0.02, 0.008)]))
    for label, z, decals in boards:
        asm(label)
        centre = (bottom + upper) / 2 - m * 0.03 + v3((0, 0, z))
        box(n, centre, (0.07, length, 0.86), BLACKM, r=r, ch=0.0,
            faces={face_key: P((40, 44, 50), "paint", decals, density=1.35, unique=True)})


def navigator_side(n):
    s = 1
    asm("nav_desk")
    box(n, (s * 1.79, 7.672, -0.62), (0.44, 0.036, 2.40), P((150, 156, 150), "paint", density=0.45), ch=0.0,
        faces={"+y": P((150, 156, 150), "paint", [["chart", -0.15, 0.0, 0.72, 0.36], ["sheetpaper", 0.62, 0.0, 0.28, 0.32]],
                       density=0.6)})
    asm("nav_cabinet")
    box(n, (s * 1.835, 7.355, -0.62), (0.27, 0.61, 2.34), TRIMP, ch=0.0,
        faces={"-x": P(TRIM, "paint", [["seams", 4, 1], ["handles", 4, 0.12], ["placard", -0.8, -0.14, 0.4, 0.16]], density=0.5)})
    bottom, upper = v3((s * 1.875, 7.735, 0)), v3((s * 1.46, 8.245, 0))
    d = norm(upper - bottom)
    m = v3((-d[1], d[0], 0))
    if m[0] * s > 0:
        m = -m
    r = np.column_stack([m, d, np.cross(m, d)])
    length = float(np.linalg.norm(upper - bottom))
    for label, z, width, decals in (("nav_radios", 0.02, 0.9, [["radios", 0, 0, 0.82, 0.58]]),
                                    ("nav_scope", -0.9, 0.82, [["scope", -0.15, 0.04, 0.38, 0.36], ["grid_dials", 0.23, 0.04, 0.3, 0.46, 3, 2]]),
                                    ("nav_comms", -1.62, 0.5, [["breakers", 0, -0.12, 0.4, 0.28], ["annun", 0, 0.18, 0.4, 0.18, 3, 4]])):
        asm(label)
        centre = (bottom + upper) / 2 - m * 0.03 + v3((0, 0, z))
        box(n, centre, (0.07, length, width), BLACKM, r=r, ch=0.0,
            faces={"+x": P((40, 44, 50), "paint", decals, density=1.3, unique=True)})
    asm("desk_lamp")
    tube(n, [(1.72, 7.69, -1.45), (1.70, 7.86, -1.44), (1.62, 7.90, -1.36)], 0.011, DARKP, n=4)
    cyl(n, (1.62, 7.92, -1.36), (1.585, 7.85, -1.33), 0.03, DARKP, n=8, r1=0.048, cap1=LAMPP)


def crew_rear(n):
    asm("bunk")
    box(n, (-1.45, 7.27, -3.8), (1.2, 0.44, 0.6), TRIMP, ch=0.0,
        faces={"+z": P(TRIM, "paint", [["seams", 2, 1], ["handles", 2, 0.09]], density=0.5)})
    asm("mattress")
    box(n, (-1.45, 7.545, -3.79), (1.18, 0.11, 0.56), NAVYP, ch=0.035)
    box(n, (-1.8, 7.64, -3.8), (0.28, 0.085, 0.44), P((176, 170, 150), "canvas", density=0.6), ch=0.03)
    asm("bunk_rail")
    tube(n, [(-0.9, 7.58, -3.52), (-0.9, 7.80, -3.52), (-1.32, 7.80, -3.52), (-1.32, 7.58, -3.52)], 0.014, ALUP, n=5)
    asm("galley")
    front = P((158, 164, 160), "metal", [["galley", 0, 0, 0.76, 0.9]], density=0.65, unique=True)
    box(n, (1.2, 7.54, -3.82), (0.84, 0.99, 0.56), P((158, 164, 160), "metal", density=0.4), ch=0.0, faces={"+z": front})
    asm("jug")
    cyl(n, (1.0, 8.03, -3.74), (1.0, 8.25, -3.74), 0.085, P((120, 128, 100), "paint", [["bands", 0.1]], density=0.7), n=10)
    cyl(n, (1.0, 8.25, -3.74), (1.0, 8.28, -3.74), 0.05, BLACKP, n=8)
    asm("crew_sign")
    K.stencil(n, (0.0, 8.0, ZU), (0, 0, 1), 0.5, 0.085, "CREW REST", bg=(212, 210, 192), ink=INK)
    asm("hatch_floor")
    box(n, (1.9, 7.062, -2.5), (0.52, 0.028, 0.82), DARKP,
        faces={"+y": P((70, 74, 80), "floor", [["hatchplate", 0, 0, 0.44, 0.74]], density=2.2, unique=True)})
    asm("hatch_rail")
    for z in (-2.93, -2.07):
        tube(n, [(1.62, 7.05, z), (1.62, 7.72, z), (1.93, 7.72, z)], 0.017, YELLOWP, n=5)
    tube(n, [(1.62, 7.72, -2.93), (1.62, 7.72, -2.07)], 0.017, YELLOWP, n=5)
    asm("crew_extinguisher")
    cyl(n, (-1.93, 7.05, -2.35), (-1.93, 7.47, -2.35), 0.085, REDP, n=9)
    cyl(n, (-1.93, 7.47, -2.35), (-1.93, 7.53, -2.35), 0.025, STEELP, n=6)
    box(n, (-2.05, 7.32, -2.35), (0.1, 0.05, 0.1), DARKP)
    asm("ducts")
    for s in (1, -1):
        tube(n, [(s * 0.36, 8.935, ZU + 0.01), (s * 0.36, 8.935, 0.86)], 0.055, DUCTP, n=7)
    for z in (-0.55, -2.65):
        asm("dome_%d" % int(-z))
        box(n, (0, 9.032, z), (0.36, 0.07, 0.24), GREYP, faces={"-y": LAMPP})


def deck():
    n = "interior"
    upper_shell(n)
    flight_shell(n)
    reveals(n)
    instruments(n)
    pedestal(n)
    side_consoles(n)
    overhead(n)
    yokes()
    for name in SEATS:
        seat(n, name)
    engineer_side(n)
    navigator_side(n)
    crew_rear(n)


# ------------------------------------------------------------------ source model

# new nodes for the linings -> the node each rides on
LININGS = {"interior": "body", "visor_in": "visor", "nose_ramp_in": "nose_ramp", "ramp_in": "ramp",
           "clamshell_l_in": "clamshell_l", "clamshell_r_in": "clamshell_r"}
FRAMES = {"interior": 0, "yoke": 0, "yoke_wheel": 0, "yoke_2": 0, "yoke_wheel_2": 0, "visor_in": 1, "nose_ramp_in": 2,
          "nose_ramp_ext": 3, "ramp_in": 4, "ramp_ext": 5, "clamshell_l_in": 6, "clamshell_r_in": 7}


def source_files(work):
    """The source model, given the interior's own material and the nodes the linings go in."""
    os.makedirs(work, exist_ok=True)
    out = {}
    for name, rel in (("source.glb", MODEL), ("paint.png", SKIN)):
        path = os.path.join(work, name)
        data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{rel}"], check=True, capture_output=True).stdout
        with open(path, "wb") as f:
            f.write(data)
        out[name] = path
    sys.path.insert(0, os.path.join(ROOT, "tools"))
    import glb
    doc, blob = glb.read(out["source.glb"])
    if not any(m["name"] == "interior_decor" for m in doc["materials"]):
        # on the aircraft's own sheet (its margin): a second sheet does not fit GemRender's atlas
        paint = next(m for m in doc["materials"] if m["name"] == "paint")
        doc["materials"].append({"doubleSided": False, "name": "interior_decor", "alphaMode": "OPAQUE",
                                 "pbrMetallicRoughness": copy.deepcopy(paint["pbrMetallicRoughness"])})
        index = {node["name"]: i for i, node in enumerate(doc["nodes"])}
        holder = doc["meshes"][doc["nodes"][index["body"]]["mesh"]]
        for name, parent in LININGS.items():
            mesh = copy.deepcopy(holder)
            mesh["name"] = name
            doc["meshes"].append(mesh)
            doc["nodes"].append({"name": name, "mesh": len(doc["meshes"]) - 1})
            doc["nodes"][index[parent]].setdefault("children", []).append(len(doc["nodes"]) - 1)
        glb.write(out["source.glb"], doc, blob)
    doc, blob = glb.read(out["source.glb"])
    SRC.clear()
    worlds = K.world_matrices(doc)
    for name in list(SKINREM) + list(PLANKS):
        SRC[name] = [np.array(t[0]) for t in K.triangles(doc, blob, worlds, name)]
    assert all(len(SRC[name]) == count for name, count in PLANKS.items()), "toe planks changed in the source"
    blob = bytearray(blob)
    for name, ranges in SKINREM.items():
        drop(doc, blob, worlds[name][0], set(indices(ranges)))
    sockets(doc)
    glazing_clear(doc)
    onto_sheet(doc, blob)
    colliders(doc, blob, rear_toes(doc, blob))
    glb.write(out["source.glb"], doc, bytes(blob))
    return out


def drop(doc, blob, node, gone):
    """Triangles (numbered through the node's primitives in order) taken out of its mesh."""
    first = 0
    for prim in doc["meshes"][doc["nodes"][node]["mesh"]]["primitives"]:
        idx = K.accessor(doc, blob, prim["indices"]).reshape(-1, 3)
        keep = np.array([k for k in range(len(idx)) if first + k not in gone], int)
        first += len(idx)
        if len(keep) == len(idx):
            continue
        assert len(keep), "a primitive emptied: node %s" % doc["nodes"][node]["name"]
        kind = doc["accessors"][prim["indices"]]["componentType"]
        raw = idx[keep].reshape(-1).astype({5121: "u1", 5123: "<u2", 5125: "<u4"}[kind]).tobytes()
        while len(blob) % 4:
            blob.append(0)
        doc["bufferViews"].append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(raw), "target": 34963})
        blob.extend(raw)
        doc["accessors"].append({"bufferView": len(doc["bufferViews"]) - 1, "componentType": kind, "count": len(keep) * 3,
                                 "type": "SCALAR"})
        prim["indices"] = len(doc["accessors"]) - 1
    doc["buffers"][0]["byteLength"] = len(blob)


# ------------------------------------------------------------------ ramps, toe planks, their colliders, the panes

def add_accessor(doc, blob, array, ctype, kind, target=None, bounds=False):
    while len(blob) % 4:
        blob.append(0)
    raw = array.tobytes()
    view = {"buffer": 0, "byteOffset": len(blob), "byteLength": len(raw)}
    if target:
        view["target"] = target
    doc["bufferViews"].append(view)
    blob.extend(raw)
    acc = {"bufferView": len(doc["bufferViews"]) - 1, "componentType": ctype, "count": len(array), "type": kind}
    if bounds:
        rows = array.reshape(len(array), -1)
        acc["min"] = [float(v) for v in rows.min(axis=0)]
        acc["max"] = [float(v) for v in rows.max(axis=0)]
    doc["accessors"].append(acc)
    doc["buffers"][0]["byteLength"] = len(blob)
    return len(doc["accessors"]) - 1


def glazing_clear(doc):
    """The cockpit panes, tinted and see-through (a clear block of the sheet). One sided, so from inside the view is
    untinted, as it was."""
    paint = next(m for m in doc["materials"] if m["name"] == "paint")
    m = next(m for m in doc["materials"] if m["name"] == "paint_glass_armor:canopy")
    m.clear()
    m.update({"name": "glass_armor:canopy", "doubleSided": False, "alphaMode": "BLEND",
              "pbrMetallicRoughness": copy.deepcopy(paint["pbrMetallicRoughness"])})


# The aircraft's sheet. GemRender stitches a vehicle's materials into one atlas of three damage tiles by three bands,
# 4096 px at most, and drops it whole beyond that: no damage tiles, no paint schemes, item sprites on bare materials.
# So everything shares the exterior's own sheet, grown to the largest that fits (1360: tiles of 1364): the exterior's
# 1024 keeps its corner, the panes take a clear block beside it, the interior the rest of the L. All three materials
# must have the same factors, or GemRender gives each a tile of its own.
SHEET, EXTERIOR, GLASS = 1360, 1024, 16
INTERIOR_ROOM = [(EXTERIOR, GLASS, SHEET - EXTERIOR, SHEET - GLASS), (0, EXTERIOR, SHEET, SHEET - EXTERIOR)]


def onto_sheet(doc, blob):
    """The exterior's texture coordinates brought into its corner of the grown sheet, the panes' to the clear block."""
    names = [m["name"] for m in doc["materials"]]
    moved = {}
    for mesh in doc["meshes"]:
        for prim in mesh["primitives"]:
            if "TEXCOORD_0" not in prim["attributes"] or "material" not in prim:
                continue
            name, key = names[prim["material"]], prim["attributes"]["TEXCOORD_0"]
            if name not in ("paint", "glass_armor:canopy"):
                continue
            if (name, key) not in moved:
                uv = K.accessor(doc, blob, key).astype(float)
                if name == "paint":
                    assert uv.min() >= -1e-4 and uv.max() <= 1 + 1e-4
                    uv = uv * (EXTERIOR / SHEET)
                else:
                    uv = np.tile(((EXTERIOR + GLASS / 2) / SHEET, GLASS / 2 / SHEET), (len(uv), 1))
                moved[name, key] = add_accessor(doc, blob, uv.astype("<f4"), 5126, "VEC2", 34962)
            prim["attributes"] = dict(prim["attributes"], TEXCOORD_0=moved[name, key])


# the drawn decks at rest, as (z, y) of their top at the hinge end and the far end
DECK_NOSE = ((-1.62, 2.38), (2.52, 2.77))
DECK_REAR = ((-34.92, 2.11), (-39.42, 3.04))
DECK_HOLD = ((-35.0, 2.11), (-1.6, 2.38))
RAMP_PIVOT, RAMP_OPEN = (2.11, -34.9667), -29.0        # (y, z) of the rear ramp's hinge, its open angle
PLANK_TOP = ((2.19, -34.96), (5.28, -41.06))           # (y, z) of the folded rear planks' top: root, tip
NOSE_PLANK_TOP = ((2.21, -1.83), (5.65, 3.17))
# the nose toes' collider: the drawn planks' top, its root raised 6 cm so that, opened, it meets the ramp's end flush
# (the drawn ramp stands 5 cm proud there, and a vehicle caught on it slewed into the hold wall)
NOSE_TOE_TOP = ((2.2523, -1.8769), (5.65, 3.17))


def line_y(line, z):
    (z0, y0), (z1, y1) = line
    return y0 + (y1 - y0) * (z - z0) / (z1 - z0)


def turn(p, pivot, degrees):
    """(y, z) turned about +x at pivot."""
    a = math.radians(degrees)
    y, z = p[0] - pivot[0], p[1] - pivot[1]
    return (pivot[0] + y * math.cos(a) - z * math.sin(a), pivot[1] + y * math.sin(a) + z * math.cos(a))


def rear_toe_motion():
    """The hinge (y, z) and angle that take the folded rear planks to: root tucked under the lowered ramp's end, tips on
    the ground. In the source they opened some 0.7 m above that end."""
    end = turn((DECK_REAR[1][1], DECK_REAR[1][0]), RAMP_PIVOT, RAMP_OPEN)
    (ay, az), (by, bz) = PLANK_TOP
    root = (end[0] - 0.015, end[1] + 0.05)
    long = math.hypot(by - ay, bz - az)
    tip = (0.17, root[1] - math.sqrt(long ** 2 - (root[0] - 0.17) ** 2))
    theta = math.atan2(by - ay, bz - az) - math.atan2(tip[0] - root[0], tip[1] - root[1])
    theta = (theta + math.pi) % (2 * math.pi) - math.pi
    w = lambda p: complex(p[1], p[0])
    spin = complex(math.cos(theta), -math.sin(theta))
    centre = (w(root) - spin * w((ay, az))) / (1 - spin)
    return (centre.imag, centre.real), math.degrees(theta)


def rear_toes(doc, blob):
    """The rear toe planks rehinged. -> the new hinge point (model frame)"""
    (cy, cz), theta = rear_toe_motion()
    index = {node["name"]: i for i, node in enumerate(doc["nodes"])}
    hinge = doc["nodes"][index["ramp_ext_hinge"]]
    back = np.array(hinge["translation"], float) - (0.0, cy, cz)
    hinge["translation"] = [0.0, float(cy), float(cz)]
    # the source's own planks, written again about the new hinge: they rest where they did (the audit hangs off them)
    for prim in doc["meshes"][doc["nodes"][index["ramp_ext"]]["mesh"]]["primitives"]:
        pos = (K.accessor(doc, blob, prim["attributes"]["POSITION"]) + back).astype("<f4")
        prim["attributes"] = dict(prim["attributes"], POSITION=add_accessor(doc, blob, pos, 5126, "VEC3", 34962, True))
    clip = next(a for a in doc["animations"] if a["name"] == "cargo_doors")
    channel = next(c for c in clip["channels"] if c["target"]["node"] == index["ramp_ext"])
    assert channel["target"]["path"] == "rotation"
    half = math.radians(theta) / 2
    values = np.array([(0, 0, 0, 1), (math.sin(half), 0, 0, math.cos(half))], "<f4")
    sampler = clip["samplers"][channel["sampler"]]
    assert doc["accessors"][sampler["input"]]["count"] == 2
    sampler["output"] = add_accessor(doc, blob, values, 5126, "VEC4")
    print("rear toe planks: hinge y %.3f z %.3f, opening %.1f deg" % (cy, cz, theta))
    return (0.0, cy, cz)


def plank_box(top, x, thick):
    """8 corners of a slab under a plank's top line: bit 1 = +x, bit 2 = top face, bit 4 = far end."""
    (ay, az), (by, bz) = top
    d = norm((0.0, by - ay, bz - az))
    up = norm((0.0, abs(d[2]), -d[1] * np.sign(d[2])))
    out = []
    for k in range(8):
        p = v3((x if k & 1 else -x, by if k & 4 else ay, bz if k & 4 else az))
        out.append(p if k & 2 else p - up * thick)
    return out


def quat(r):
    """glTF quaternion of a rotation matrix."""
    x, y, z = (math.copysign(math.sqrt(max(0.0, 1 + a - b - c)) / 2, s) for a, b, c, s in (
        (r[0, 0], r[1, 1], r[2, 2], r[2, 1] - r[1, 2]), (r[1, 1], r[0, 0], r[2, 2], r[0, 2] - r[2, 0]),
        (r[2, 2], r[0, 0], r[1, 1], r[1, 0] - r[0, 1])))
    w = math.sqrt(max(0.0, 1 + r[0, 0] + r[1, 1] + r[2, 2])) / 2
    if w < 1e-4:                                              # a half turn: signs from the off-diagonal sums
        axis = np.sqrt(np.maximum(0.0, (np.diag(r) + 1) / 2))
        k = int(np.argmax(axis))
        axis = np.array([axis[j] if j == k else math.copysign(axis[j], r[k, j]) for j in range(3)])
        x, y, z = axis
    return [float(v) for v in (x, y, z, w)]


def aim(doc, name, top):
    """Turns frame node `name` so that a slab under the line `top` ((y, z) ends) is a box in it; what hangs from it
    stays where it was."""
    (y0, z0), (y1, z1) = sorted(top, key=lambda p: p[1])
    a = -math.atan2(y1 - y0, z1 - z0)
    turned = np.array(((1, 0, 0), (0, math.cos(a), -math.sin(a)), (0, math.sin(a), math.cos(a))))
    worlds = K.world_matrices(doc)
    i, h = worlds[name]
    node = doc["nodes"][i]
    x, y, z, w = node.get("rotation", (0, 0, 0, 1))
    own = np.array(((1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)),
                    (2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)),
                    (2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y))))
    parent = h[:3, :3] @ own.T
    new = h.copy()
    new[:3, :3] = turned
    node["rotation"] = quat(parent.T @ turned)
    for c in node.get("children", ()):
        child = doc["nodes"][c]
        rel = np.linalg.inv(new) @ worlds[child["name"]][1]
        child.pop("scale", None)
        child["translation"] = [float(v) for v in rel[:3, 3]]
        child["rotation"] = quat(rel[:3, :3])


def colliders(doc, blob, toe_hinge):
    """Walking and driving surfaces laid on the drawn decks, and one for the rear toe planks, which had none. Vehicles
    and walkers meet a collider as the box about it in its frame, so each deck is a box in a frame turned to it."""
    def reshape(name, change):
        i, m = K.world_matrices(doc)[name]
        done = {}
        for prim in doc["meshes"][doc["nodes"][i]["mesh"]]["primitives"]:
            key = prim["attributes"]["POSITION"]
            if key not in done:
                pos = K.accessor(doc, blob, key).astype(float) @ m[:3, :3].T + m[:3, 3]
                mid = (pos.min(axis=0) + pos.max(axis=0)) / 2
                pos = np.array([change(q, mid) for q in pos])
                local = ((pos - m[:3, 3]) @ np.linalg.inv(m[:3, :3]).T).astype("<f4")
                done[key] = add_accessor(doc, blob, local, 5126, "VEC3", 34962, True)
            prim["attributes"] = dict(prim["attributes"], POSITION=done[key])

    def lay(name, top, half, thick):
        """The old level box `name`, its corners taken to the slab under `top`, whose far end has the greater z."""
        corners_ = plank_box(top, half, thick)
        reshape(name, lambda q, mid: corners_[(q[0] > 0) * 1 | (q[1] > mid[1]) * 2 | (q[2] > mid[2]) * 4])

    index = {node["name"]: i for i, node in enumerate(doc["nodes"])}
    # the hold floor rises 0.27 m to the nose: four level boxes in the body, within 3.5 cm of it
    first = index["collider_vehicle_body_0"]
    above = next(i for i, n in enumerate(doc["nodes"]) if first in n.get("children", ()))
    edges = np.linspace(DECK_HOLD[0][0], DECK_HOLD[1][0], 5)
    floors = ["collider_vehicle_body_0"]
    for k in range(1, 4):
        node = copy.deepcopy(doc["nodes"][first])
        node["name"] = "collider_hold_floor_%d" % (k + 1)
        node["extras"]["combinedassault"]["name"] = "hold floor %d" % (k + 1)
        doc["meshes"].append(copy.deepcopy(doc["meshes"][node["mesh"]]))
        node["mesh"] = len(doc["meshes"]) - 1
        doc["nodes"].append(node)
        doc["nodes"][above]["children"].append(len(doc["nodes"]) - 1)
        floors.append(node["name"])
    for k, name in enumerate(floors):
        top = line_y(DECK_HOLD, (edges[k] + edges[k + 1]) / 2)
        reshape(name, lambda q, mid, k=k, top=top: v3((q[0], top if q[1] > mid[1] else q[1],
                                                       edges[k + 1] if q[2] > mid[2] else edges[k])))

    # the rear ramp turns about its own x by script, level at rest, while its deck lies tilted: a frame of its own
    # inside the ramp's carries the tilt
    rear = ((DECK_REAR[1][1], DECK_REAR[1][0]), (DECK_REAR[0][1], DECK_REAR[0][0]))     # (y, z), aft end first
    lay("collider_ramp_6", rear, 2.85, 0.13)
    index = {node["name"]: i for i, node in enumerate(doc["nodes"])}
    ramp_node = doc["nodes"][index["ramp"]]
    ramp_node["children"].remove(index["collider_ramp_6"])
    doc["nodes"].append({"name": "ramp_deck_hold", "children": [index["collider_ramp_6"]],
                         "extras": {"combinedassaultRole": "part", "combinedassaultInterface": "ramp_deck"}})
    ramp_node["children"].append(len(doc["nodes"]) - 1)
    aim(doc, "ramp_deck_hold", rear)

    # the nose ramp's old box ran on past the deck, over its down-turned lip
    nose = ((DECK_NOSE[0][1], DECK_NOSE[0][0]), (DECK_NOSE[1][1], DECK_NOSE[1][0]))
    lay("collider_nose_ramp", nose, 2.9, 0.25)
    aim(doc, "nose_ramp_hold", nose)

    slab = plank_box(NOSE_TOE_TOP, 2.3, 0.22)
    # its old corners, (y, z): top = the face turned up and aft
    was = {(1.44, -2.24): 2, (1.27, -2.05): 0, (5.67, 3.22): 6, (5.51, 3.4): 4}

    def nose_toe(q, mid):
        k = min(was, key=lambda c: (q[1] - c[0]) ** 2 + (q[2] - c[1]) ** 2)
        return slab[was[k] | (1 if q[0] > 0 else 0)]

    reshape("collider_nose_ramp_ext", nose_toe)
    aim(doc, "nose_ramp_ext_hold", NOSE_TOE_TOP)

    # the rear planks: a part of their own, whose frame follows the doors' clip, and the slab riding it
    corners_ = plank_box(PLANK_TOP, 2.18, 0.18)
    middle = sum(corners_) / 8
    tris = []
    for face_ in ((0, 4, 6, 2), (1, 3, 7, 5), (0, 1, 5, 4), (2, 6, 7, 3), (0, 2, 3, 1), (4, 5, 7, 6)):
        pts = [corners_[k] for k in face_]
        if np.dot(newell(pts), sum(pts) / 4 - middle) < 0:
            pts = pts[::-1]
        tris += [pts[0], pts[1], pts[2], pts[0], pts[2], pts[3]]
    pos = np.array(tris, "<f4")
    mesh = {"name": "collider_ramp_ext", "primitives": [{"attributes": {
        "POSITION": add_accessor(doc, blob, pos, 5126, "VEC3", 34962, True)}}]}
    doc["meshes"].append(mesh)
    index = {node["name"]: i for i, node in enumerate(doc["nodes"])}
    doc["nodes"].append({"name": "collider_ramp_ext", "mesh": len(doc["meshes"]) - 1,
                         "translation": [-float(v) for v in toe_hinge],
                         "extras": {"gemrenderHidden": True, "combinedassaultRole": "collider",
                                    "combinedassault": {"deck": True, "world": False, "name": "hold ramp extension"}}})
    doc["nodes"].append({"name": "ramp_ext_hold", "children": [len(doc["nodes"]) - 1],
                         "extras": {"combinedassaultRole": "part", "combinedassaultInterface": "ramp_ext",
                                    "combinedassault": {"follows_clips": True}}})
    doc["nodes"][index["ramp_ext"]].setdefault("children", []).append(len(doc["nodes"]) - 1)
    aim(doc, "ramp_ext_hold", PLANK_TOP)


def sockets(doc):
    """Seats and cameras moved to the new seats; a seat's facing is its socket's turn (the game's seat_rot)."""
    at = {"socket_seat_" + k: (v[0], v[1]) for k, v in SEATS.items()}
    at.update({"socket_view_" + k: (v, 0) for k, v in VIEWS.items()})
    for node in doc["nodes"]:
        if node["name"] in at:
            where, yaw = at.pop(node["name"])
            node.pop("matrix", None)
            node.pop("rotation", None)
            node["translation"] = [float(v) for v in where]
            if yaw:
                half = math.radians(yaw) / 2
                node["rotation"] = [0.0, math.sin(half), 0.0, math.cos(half)]
    assert not at, "sockets not found: %s" % sorted(at)


def build():
    hold()
    nose_hold()
    visor()
    nose_ramp()
    nose_ramp_ext()
    ramp()
    ramp_ext()
    clamshell("l")
    clamshell("r")
    deck()


def main(work):
    files = source_files(work)
    K.ISLANDS.clear()
    K.NODES.clear()
    K.PARTS.clear()
    K.SWATCHES.clear()
    K.CURRENT.update(asm="misc", id=0, depth=0, loose={})
    K.FRAME_OF.clear()
    K.FRAME_OF.update(FRAMES)

    build()

    # one patch of texture for all the faces of a tile
    shared_tiles = {}
    _share = K.share

    def share_all(bounds, polys_of):
        groups = {}
        for i in bounds:
            tile = K.ISLANDS[i]["paint"].get("tile")
            if tile:
                groups.setdefault(tile, []).append(i)
        alias = {}
        for tile, members in groups.items():
            areas = {i: (bounds[i][2] - bounds[i][0]) * (bounds[i][3] - bounds[i][1]) for i in members}
            typical = sorted(members, key=lambda i: areas[i])[int(len(members) * 0.7)]
            shared_tiles[typical] = tile
            for i in members:
                alias[i] = typical
        keep = {i: bounds.pop(i) for i in list(alias)}
        more = _share(bounds, polys_of)
        bounds.update(keep)
        alias.update(more)
        return alias

    K.share = share_all
    full = K.extents()
    K.cull_buried()
    # the interior's patches go in the sheet's margin about the exterior
    packer, K.SIZE = K.MaxRects, SHEET
    K.MaxRects = lambda free: packer(list(INTERIOR_ROOM))
    scale, placed, bounds, alias, polys_of = K.layout(full)
    K.share, K.MaxRects = _share, packer
    NODES, ISLANDS = K.NODES, K.ISLANDS
    print("texels per metre %.0f, %d texture patches for %d faces" % (scale, len(placed), sum(map(len, NODES.values()))))

    arrays = {}
    shared = set(alias.values())
    islands = {i: {"rect": list(placed[i][:4]), "scale": placed[i][4], "turned": placed[i][5], "bounds": list(bounds[i]),
                   "paint": ISLANDS[i]["paint"], "shared": i in shared and i not in shared_tiles,
                   "polys": [[[round(a, 2) for a in K.to_pixels(i, q, placed, bounds)] for q in poly_] for poly_ in polys_of[i]]}
               for i in placed}
    counts = {}
    for name, polys in NODES.items():
        pos, nrm, uv, idx, unbaked, comp = [], [], [], [], [], []
        for p in polys:
            r = alias.get(p["i"], p["i"])
            px = [K.to_pixels(r, K.remap(p["i"], q, alias, bounds), placed, bounds) for q in p["uv"]]
            st = [(a / K.SIZE, b / K.SIZE) for a, b in px]
            base = len(pos)
            pos += list(p["p"])
            nrm += list(p["n"])
            uv += list(st)
            for k in range(1, len(p["p"]) - 1):
                tri = (p["p"][0], p["p"][k], p["p"][k + 1])
                if np.linalg.norm(np.cross(tri[1] - tri[0], tri[2] - tri[0])) > 2e-8:
                    # (a tile's one patch serves many places, so it takes no baked shadow either)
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
        json.dump({"size": K.SIZE, "pad": K.PAD, "islands": list(islands.values()),
                   "sheet": {"source": SOURCE, "exterior": EXTERIOR, "glass": GLASS}}, f,
                  default=lambda o: o.item() if hasattr(o, "item") else list(o))
    K.bake(work, arrays, distance=0.45)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0] if args else os.path.join(ROOT, "build", "c5_interior"))

#!/usr/bin/env python3
"""Paint the riverine boat's atlas from model_riverine.py's layout + AO bake, rebuild the pack model around the old rig,
derive the damaged / wrecked textures.

    python3 tools/internal/model_riverine_paint.py <work dir> [--out <dir>] [--font file.ttf]

Camouflage and deck tread are fields in boat space, so blobs run unbroken across parts. --out writes riverine.glb and
riverine_atlas.png there instead of into the pack. <work>/lint.txt lists stencils too small to read.
"""
import argparse
import json
import math
import os
import subprocess
import sys
import zlib

import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_paint as P  # noqa: E402
import glb  # noqa: E402

ROOT = P.ROOT
PACK = P.PACK
MODEL = os.path.join(PACK, "models/ships/riverine/riverine.glb")
ATLAS = os.path.join(PACK, "textures/ships/riverine/riverine_atlas.png")
S = P.S
AO_FLOOR = 0.52

P.EDGES.update({"camo": (0.24, 0.12, 3.5), "canvas_camo": (0.12, 0.14, 4.0), "tread": (0.24, 0.14, 4.0),
                "bilge": (0.16, 0.10, 3.0), "strake": (0.10, 0.05, 2.0), "ring": (0.18, 0.08, 2.0)})

# the old atlas's woodland colours and their share
CAMO = np.array([(82, 94, 62), (68, 85, 54), (60, 69, 52), (135, 126, 92), (116, 111, 86)], np.float32)
CUTS = np.array([0.40, 0.62, 0.81, 0.91, 1.01])

PLATES = {"HULL": "hull_skin", "DECK": "deck", "COLLAR_TUBE": "collar", "COLLAR_FITTINGS": "fittings",
          "CABIN_FRONT_ARMOR": "cabin_front", "CABIN_QUARTER_ARMOR": "cabin_quarter", "CABIN_SIDE_ARMOR": "cabin_side",
          "CABIN_FITTINGS": "fittings", "CANOPY_FABRIC": "canopy", "CANOPY_FRAME": "fittings", "HELM_CONSOLE": "fittings",
          "HELM_SEATS": "fittings", "FITTINGS_DECK": "fittings", "FITTINGS_STERN_ARMOR": "fittings",
          "PROPULSION": "jet_housing", "MOUNT_BOW_PORT": "gun_tub", "MOUNT_BOW_PORT_BASE": "gun_tub",
          "MOUNT_BOW_STARBOARD": "gun_tub", "MOUNT_BOW_STARBOARD_BASE": "gun_tub", "MOUNT_STERN": "gun_tub",
          "MOUNT_STERN_BASE": "gun_tub"}
# group node -> the meshes it now holds; every other mesh node under it goes
GROUPS = {"CABIN": ["CABIN_FRONT_ARMOR", "CABIN_QUARTER_ARMOR", "CABIN_SIDE_ARMOR", "CABIN_FITTINGS"],
          "CANOPY": ["CANOPY_FABRIC", "CANOPY_FRAME"], "COLLAR": ["COLLAR_TUBE", "COLLAR_FITTINGS"],
          "FITTINGS": ["FITTINGS_DECK", "FITTINGS_STERN_ARMOR"], "HELM": ["HELM_CONSOLE", "HELM_SEATS"]}
# riders raised so that a seated one sits on a seat instead of through the deck (boat frame)
SOCKETS = {"socket_seat_helm": (0.30, 2.00, -0.455), "socket_view_helm": (0.30, 2.13, -0.455),
           # depressed over the transom the stern gun no longer points into its own armour, so those views count
           "socket_view_gun_stern": (0.0, 2.09, -2.43),
           "socket_seat_crew_1": (-0.42, 2.00, -0.60), "socket_seat_crew_2": (0.0, 2.00, -1.68),
           # the search light's lens, on the windscreen frame
           "socket_light_search": (0.0, 2.60, 0.585)}


# ------------------------------------------------------------------ fields in boat space

def hashed(ix, iy, iz, salt):
    h = (ix.astype(np.int64) * 73856093) ^ (iy.astype(np.int64) * 19349663) ^ (iz.astype(np.int64) * 83492791) ^ (salt * 2654435761)
    h = (h ^ (h >> 13)) * 1274126177
    h = h ^ (h >> 16)
    return (h & 0xFFFFFF).astype(np.float64) / float(0x1000000)


def vnoise(q, salt):
    base = np.floor(q).astype(np.int64)
    f = q - base
    f = f * f * (3 - 2 * f)
    out = np.zeros(len(q))
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[:, 0] if dx else 1 - f[:, 0]) * (f[:, 1] if dy else 1 - f[:, 1]) * (f[:, 2] if dz else 1 - f[:, 2])
                out += w * hashed(base[:, 0] + dx, base[:, 1] + dy, base[:, 2] + dz, salt)
    return out


def camo_field(p, cell=0.40):
    """Angular woodland blobs: warped cells, each one colour."""
    q = p * np.array((1.0, 1.75, 0.78)) / cell
    q = q + np.stack([vnoise(q * 1.9, 11 + k) - 0.5 for k in range(3)], axis=1) * 0.55
    base = np.floor(q).astype(np.int64)
    best = np.full(len(q), 1e9)
    pick = np.zeros(len(q))
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            for dz in (-1, 0, 1):
                c = base + np.array((dx, dy, dz))
                seed = c + np.stack([hashed(c[:, 0], c[:, 1], c[:, 2], k) for k in (1, 2, 3)], axis=1)
                d = ((q - seed) ** 2).sum(axis=1)
                near = d < best
                best = np.where(near, d, best)
                pick = np.where(near, hashed(c[:, 0], c[:, 1], c[:, 2], 7), pick)
    return CAMO[np.searchsorted(CUTS, pick)]


def field(style, p, spec):
    """(n, 3) colour at boat points p."""
    tint = spec.get("tint", 1.0)
    grime = (vnoise(p * 7.0, 31) - 0.5) * 8 + (vnoise(p * 29.0, 32) - 0.5) * 5
    if style == "camo":
        out = camo_field(p) + grime[:, None]
        # splash staining low on the topsides
        out = out * (1 - 0.18 * np.clip((0.52 - p[:, 1]) / 0.2, 0, 1) * (0.5 + vnoise(p * 5.0, 33)))[:, None]
    elif style == "canvas_camo":
        out = camo_field(p, 0.52) * np.array((0.98, 1.0, 0.96)) + (grime * 0.7)[:, None]
        seam = (np.abs(((p[:, 2] + 0.22) % 0.62) - 0.31) > 0.298) | (np.abs(np.abs(p[:, 0]) - 0.50) < 0.007)
        out = np.where(seam[:, None], out * 0.78, out)
    elif style == "bilge":
        wet = np.clip((0.37 - p[:, 1]) / 0.012, 0, 1)
        out = np.array((57, 65, 47.0)) * (1 - wet)[:, None] + np.array((39, 45, 39.0)) * wet[:, None]
        boot = (np.abs(p[:, 1] - 0.388) < 0.018)
        out = np.where(boot[:, None], np.array((22, 23, 20.0)), out) + (grime * 1.5)[:, None]
    elif style == "tread":
        pitch = 0.062
        u, v = p[:, 0] / pitch, p[:, 2] / pitch
        i, j = np.floor(u), np.floor(v)
        fu, fv = u - i - 0.5, v - j - 0.5
        sign = np.where((i + j) % 2 == 0, 1.0, -1.0)
        a, b = (fu + sign * fv) * 0.7071, (fv - sign * fu) * 0.7071
        bump = (a / 0.40) ** 2 + (b / 0.14) ** 2 < 1
        base = np.array((98, 101, 86.0))
        out = base + (grime * 1.2 + (vnoise(p * 1.6, 34) - 0.5) * 16)[:, None]
        out = out + np.where(bump, np.where(fv > 0.02, 22.0, np.where(fv < -0.1, -20.0, 10.0)), 0.0)[:, None]
    elif style == "strake":
        out = np.array((35, 37, 32.0)) + (grime * 1.2)[:, None]
    elif style == "ring":
        ang = np.degrees(np.arctan2(p[:, 1] - 1.075, p[:, 2] + 0.75)) % 90
        white = np.abs(ang - 45) < 11
        out = np.where(white[:, None], np.array((204, 200, 182.0)), np.array(spec["c"], float)) + grime[:, None]
    else:
        raise ValueError(style)
    return np.clip(out * tint, 0, 255)


FIELDS = ("camo", "canvas_camo", "bilge", "tread", "strake", "ring")


def triangles(data):
    """Every drawn triangle, in the order positions() numbers them: (n, 3, 3) boat points."""
    return np.concatenate([data[k][data[k[:-2] + "|i"].reshape(-1, 3)] for k in data.files if k.endswith("|p")])


def positions(data, size):
    """Boat position of every atlas pixel a triangle covers (nan elsewhere), and which triangle covers it (-1)."""
    out = np.full((size, size, 3), np.nan, np.float32)
    owner = np.full((size, size), -1, np.int32)
    number = -1
    for key in [k for k in data.files if k.endswith("|p")]:
        name = key[:-2]
        p, t, tri = data[key], data[name + "|t"] * size, data[name + "|i"].reshape(-1, 3)
        for a, b, c in tri:
            number += 1
            ta, tb, tc = t[a], t[b], t[c]
            det = (tb[1] - tc[1]) * (ta[0] - tc[0]) + (tc[0] - tb[0]) * (ta[1] - tc[1])
            if abs(det) < 1e-9:
                continue
            x0, y0 = np.floor(np.minimum(np.minimum(ta, tb), tc) - 1).astype(int)
            x1, y1 = np.ceil(np.maximum(np.maximum(ta, tb), tc) + 1).astype(int)
            x0, y0, x1, y1 = max(x0, 0), max(y0, 0), min(x1, size), min(y1, size)
            if x1 <= x0 or y1 <= y0:
                continue
            yy, xx = np.mgrid[y0:y1, x0:x1] + 0.5
            l1 = ((tb[1] - tc[1]) * (xx - tc[0]) + (tc[0] - tb[0]) * (yy - tc[1])) / det
            l2 = ((tc[1] - ta[1]) * (xx - tc[0]) + (ta[0] - tc[0]) * (yy - tc[1])) / det
            l3 = 1 - l1 - l2
            slack = -0.9 / math.sqrt(abs(det))
            hit = (l1 >= slack) & (l2 >= slack) & (l3 >= slack)
            q = l1[..., None] * p[a] + l2[..., None] * p[b] + l3[..., None] * p[c]
            region = out[y0:y1, x0:x1]
            region[hit] = q[hit]
            owner[y0:y1, x0:x1][hit] = number
    return out, owner


def spread_positions(block):
    """Pixels of an island's rectangle no triangle covered take a neighbour's position (the padding)."""
    for _ in range(8):
        holes = np.isnan(block[..., 0])
        if not holes.any():
            break
        for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0)):
            moved = np.roll(block, (dy, dx), axis=(0, 1))
            if dy == 1:
                moved[0] = np.nan
            elif dy == -1:
                moved[-1] = np.nan
            elif dx == 1:
                moved[:, 0] = np.nan
            else:
                moved[:, -1] = np.nan
            take = np.isnan(block[..., 0]) & ~np.isnan(moved[..., 0])
            block[take] = moved[take]
    return np.nan_to_num(block)


# ------------------------------------------------------------------ decals

class Canvas(P.Canvas):
    def __init__(self, *args):
        super().__init__(*args)
        # where lettering and bolt heads land, for lettering()
        self.words, self.studs = [], []

    def text(self, u, v, h, s, c=P.INK, kw=None):
        # lettering shrinks to stay clear of its face's edge and inside the panel drawn round it
        spec, plates = self.spec, self.plates
        flat_w, flat_h = spec.get("flat") or (self.W, self.H)
        if spec["s"] != "screen":
            self.spec = dict(spec, flat=(flat_w - 2 * EDGE, flat_h - 2 * EDGE))
            self.plates = plates + [(d[1], d[2], d[3] - 2 * FRAME, d[4] - FRAME) for d in spec["d"]
                                    if d[0] == "panel" or (d[0] == "rect" and len(d) > 6 and d[6].get("hollow"))]
        draw, landed = self.d, []

        class Spy:
            def text(_, xy, string, **options):
                landed.append(draw.textbbox(xy, string, font=options["font"], anchor=options.get("anchor")))
                draw.text(xy, string, **options)

        self.d = Spy()
        try:
            super().text(u, v, h, s, c, kw)
        finally:
            self.d, self.spec, self.plates = draw, spec, plates
        self.words += [(s, [q / S for q in box]) for box in landed]

    def bolt(self, u, v, r):
        self.studs.append((u, v, r))
        super().bolt(u, v, r)

    def underlay(self, rgb):
        self.img = Image.fromarray(rgb.astype(np.uint8), "RGB").resize((self.w * S, self.h * S), Image.NEAREST)
        self.d = ImageDraw.Draw(self.img)

    def d_navmap(self):
        W, H = self.W, self.H
        for k in range(-3, 4):
            self.line([(k * W / 7, -H / 2), (k * W / 7, H / 2)], (30, 56, 42), S)
        for k in range(-2, 3):
            self.line([(-W / 2, k * H / 5), (W / 2, k * H / 5)], (30, 56, 42), S)
        river = [(-0.5, -0.34), (-0.3, -0.12), (-0.16, -0.2), (0.0, 0.1), (0.14, 0.04), (0.24, 0.24), (0.5, 0.3)]
        self.line([(x * W, y * H) for x, y in river], (44, 92, 120), S * 7)
        self.line([(x * W, y * H) for x, y in river[:4]], (150, 214, 110), S * 2)
        self.circle(0.0, 0.1 * H, 0.009, fill=(240, 200, 70))
        self.rect(0, H * 0.39, W * 0.96, H * 0.15, fill=(12, 20, 16))
        self.text(0, H * 0.39, 0.026, "NAV  HDG 042  24KT", (150, 226, 130))

    def d_radar(self):
        W, H = self.W, self.H
        r = H * 0.43
        for k in (1.0, 0.66, 0.33):
            self.circle(0, -0.04 * H, r * k, outline=(52, 118, 70), width=S)
        self.line([(-r, -0.04 * H), (r, -0.04 * H)], (40, 90, 56), S)
        self.line([(0, -0.04 * H - r), (0, -0.04 * H + r)], (40, 90, 56), S)
        self.line([(0, -0.04 * H), (r * 0.78, -0.04 * H + r * 0.62)], (130, 240, 140), S * 2)
        for u, v in ((-0.4, 0.3), (0.5, -0.2), (-0.62, -0.45), (0.2, 0.55)):
            self.circle(u * r, -0.04 * H + v * r, 0.0055, fill=(170, 250, 160))
        self.text(-W * 0.34, H * 0.4, 0.024, "RDR", (150, 226, 130))
        self.text(W * 0.34, H * 0.4, 0.024, ".5NM", (150, 226, 130))


# ------------------------------------------------------------------ lettering

# clear surface lettering keeps: from its face's edge, from the outline of the panel it labels, from a bolt head
EDGE, FRAME, BOLT = 0.022, 0.014, 0.008


def ray_hits(origin, way, tris, reach, skip):
    a, e1, e2 = tris[:, 0], tris[:, 1] - tris[:, 0], tris[:, 2] - tris[:, 0]
    h = np.cross(way, e2)
    det = np.einsum("ij,ij->i", e1, h)
    ok = np.abs(det) > 1e-12
    inv = np.where(ok, 1 / np.where(ok, det, 1), 0)
    s = origin - a
    u = np.einsum("ij,ij->i", s, h) * inv
    q = np.cross(s, e1)
    v = np.einsum("j,ij->i", way, q) * inv
    t = np.einsum("ij,ij->i", e2, q) * inv
    ok &= (u >= 0) & (v >= 0) & (u + v <= 1) & (t > 0.0015) & (t < reach)
    ok[skip] = False
    return np.nonzero(ok)[0]


def lettering(isl, canvas, pad, where, owner, tris):
    """[(text, complaint)] for one painted island: words over their face's edge, over the panel drawn round them, on a
    bolt, or with a fitting standing in front of or hard beside them."""
    out = []
    x, y, w, h = isl["rect"]
    sc, spec = isl["scale"], isl["paint"]
    u0, v0, u1, v1 = isl["bounds"]
    W, H = u1 - u0, v1 - v0
    screen = spec["s"] == "screen"
    edge = 0.004 if screen else EDGE
    for word, (px0, py0, px1, py1) in canvas.words:
        lo_u, hi_u = (px0 - pad) / sc - W / 2, (px1 - pad) / sc - W / 2
        lo_v, hi_v = H / 2 - (py1 - pad) / sc, H / 2 - (py0 - pad) / sc
        flat = spec.get("flat")
        if flat:
            short = max(max(-lo_u, hi_u) - (flat[0] / 2 - edge), max(-lo_v, hi_v) - (flat[1] / 2 - edge))
            if short > 0.001:
                out.append((word, "within %.0f mm of its face's edge" % (1000 * (edge - short))))
        else:
            m = edge * sc
            ring = [(a, b) for a in np.linspace(px0 - m, px1 + m, 12) for b in (py0 - m, py1 + m)] \
                + [(a, b) for a in (px0 - m, px1 + m) for b in np.linspace(py0 - m, py1 + m, 6)]
            inside = P.inside_any(np.array(ring), P.local_polys(isl))
            if not inside.all():
                out.append((word, "runs to the edge of its face (%d of %d points off it)" % ((~inside).sum(), len(ring))))
        cu, cv = (lo_u + hi_u) / 2, (lo_v + hi_v) / 2
        for d in spec["d"]:
            if d[0] not in ("panel", "rect") or (d[0] == "rect" and d[4] < 0.03):
                continue
            ru, rv, rw, rh = d[1:5]
            if abs(cu - ru) < rw / 2 and abs(cv - rv) < rh / 2:
                short = max(max(ru - lo_u, hi_u - ru) - (rw / 2 - FRAME), max(rv - lo_v, hi_v - rv) - (rh / 2 - FRAME * 0.5))
                if short > 0.001:
                    out.append((word, "spills over the panel drawn round it (by %.0f mm)" % (1000 * short)))
        for bu, bv, br in canvas.studs:
            if np.hypot(bu - np.clip(bu, lo_u, hi_u), bv - np.clip(bv, lo_v, hi_v)) < br + BOLT:
                out.append((word, "runs into a bolt head"))
                break
        if screen:
            continue
        blockers = 0
        for du in np.linspace(lo_u, hi_u, 15):
            for dv in np.linspace(lo_v, hi_v, 4):
                lx, ly = pad + (du + W / 2) * sc, pad + (H / 2 - dv) * sc
                ax, ay = (x + (h - ly), y + lx) if isl["turned"] else (x + lx, y + ly)
                t = owner[int(ay), int(ax)]
                if t < 0:
                    continue
                a, b, c = tris[t]
                n = np.cross(b - a, c - a)
                n /= np.linalg.norm(n)
                here = where[int(ay), int(ax)].astype(float) + n * 0.0005
                side = np.cross(n, (0.0, 1.0, 0.0) if abs(n[1]) < 0.9 else (1.0, 0.0, 0.0))
                side /= np.linalg.norm(side)
                rise = np.cross(n, side)
                ways = [(n, 0.10)] + [(n * 0.64 + k * 0.77, 0.05) for k in (side, -side, rise, -rise)]
                blockers += any(len(ray_hits(here, way / np.linalg.norm(way), tris, reach, t)) for way, reach in ways)
        if blockers:
            out.append((word, "a fitting stands over it (%d of 60 points)" % blockers))
    return out


def paint_atlas(work, fontfile):
    with open(os.path.join(work, "layout.json")) as f:
        layout = json.load(f)
    data = np.load(os.path.join(work, "mesh.npz"))
    size, pad = layout["size"], layout["pad"]
    where, owner = positions(data, size)
    tris = triangles(data)
    atlas = Image.new("RGB", (size, size), (80, 90, 62))
    lint, spoiled = [], []
    for isl in layout["islands"]:
        spec = isl["paint"]
        seed = zlib.crc32(json.dumps([spec, isl["bounds"]], sort_keys=True).encode())
        canvas = Canvas(isl, pad, fontfile, seed)
        if spec["s"] in FIELDS:
            x, y, w, h = isl["rect"]
            if isl["turned"]:           # the rect keeps the panel's own width and height; on the sheet it lies on its side
                w, h = h, w
            block = spread_positions(where[y:y + h, x:x + w].copy())
            if isl["turned"]:
                block = np.rot90(block, 1)
            rgb = field(spec["s"], block.reshape(-1, 3).astype(float), spec).reshape(block.shape[0], block.shape[1], 3)
            canvas.underlay(rgb)
        img = canvas.render()
        if canvas.words:
            rect_x, rect_y, rect_w, rect_h = isl["rect"]
            span = (rect_h, rect_w) if isl["turned"] else (rect_w, rect_h)
            here = where[rect_y:rect_y + span[1], rect_x:rect_x + span[0]].reshape(-1, 3)
            at = np.nanmean(here, axis=0).round(2).tolist()
            spoiled += [(word, why, at) for word, why in lettering(isl, canvas, pad, where, owner, tris)]
        lint += ["%s: %s" % (spec["d"][0][0] if spec["d"] else "-", line) for line in canvas.lint]
        if spec["s"] != "flat":
            if not (spec.get("tube") or spec.get("noedge")):
                img = P.edge_shade(img, isl)
            if isl["shared"]:
                img = img.point(lambda v: int(v * 0.93))
        if isl["turned"]:
            img = img.transpose(Image.ROTATE_270)
        atlas.paste(img, (isl["rect"][0], isl["rect"][1]))
    with open(os.path.join(work, "lint.txt"), "w") as f:
        f.write("\n".join(sorted(set(lint))) + "\n")
    print("stencil warnings:", len(set(lint)))
    print("== lettering: %d problems" % len(spoiled))
    for word, why, at in sorted(spoiled, key=lambda r: r[0]):
        print("   %-18r at %s %s" % (word, at, why))
    arr = np.asarray(atlas, np.float32)
    ao = np.asarray(Image.open(os.path.join(work, "ao.png")).convert("L"), np.float32) / 255
    soft = ao.copy()
    for _ in range(3):
        for axis in (0, 1):
            soft = (np.roll(soft, 1, axis) + soft * 2 + np.roll(soft, -1, axis)) / 4
    factor = AO_FLOOR + (1 - AO_FLOOR) * np.clip(soft * 1.08, 0, 1)
    out = np.clip(arr * factor[..., None], 0, 255)
    return Image.fromarray((np.round(out / 3) * 3).clip(0, 255).astype(np.uint8), "RGB")


# ------------------------------------------------------------------ model

def local(node):
    t = np.eye(4)
    x, y, z, w = node.get("rotation", (0, 0, 0, 1))
    r = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                  [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                  [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])
    t[:3, :3] = r @ np.diag(node.get("scale", (1, 1, 1)))
    t[:3, 3] = node.get("translation", (0, 0, 0))
    return t


def world(doc):
    out = {}

    def walk(i, parent):
        m = parent @ local(doc["nodes"][i])
        out[i] = (m, parent)
        for c in doc["nodes"][i].get("children", []):
            walk(c, m)

    for root in doc["scenes"][doc.get("scene", 0)]["nodes"]:
        walk(root, np.eye(4))
    return out


def splice(work, out_path):
    doc, blob = glb.read(os.path.join(work, "source.glb"))
    blob = bytearray(blob)
    data = np.load(os.path.join(work, "mesh.npz"))
    names = {n["name"]: i for i, n in enumerate(doc["nodes"])}
    material = {m["name"].split("_armor:")[-1]: k for k, m in enumerate(doc["materials"]) if "_armor:" in m["name"]}
    texture = doc["materials"][0]["pbrMetallicRoughness"]["baseColorTexture"]["index"]
    doc["samplers"][doc["textures"][texture]["sampler"]] = {"magFilter": 9728, "minFilter": 9984}

    drop = set()
    for group, children in GROUPS.items():
        node = doc["nodes"][names[group]]
        stack = list(node.get("children", []))
        while stack:
            i = stack.pop()
            drop.add(i)
            stack += doc["nodes"][i].get("children", [])
        node["children"] = []
        for child in children:
            doc["nodes"].append({"name": child, "mesh": None})
            node["children"].append(len(doc["nodes"]) - 1)
            names[child] = len(doc["nodes"]) - 1
    worlds = world(doc)

    for socket, at in SOCKETS.items():
        i = names[socket]
        parent = worlds[i][1]
        doc["nodes"][i]["translation"] = [round(float(v), 6) for v in (np.linalg.inv(parent) @ np.append(at, 1))[:3]]

    def add(array, ctype, kind, target, bounds=False):
        while len(blob) % 4:
            blob.append(0)
        raw = array.tobytes()
        doc["bufferViews"].append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(raw), "target": target})
        blob.extend(raw)
        acc = {"bufferView": len(doc["bufferViews"]) - 1, "componentType": ctype, "count": len(array), "type": kind}
        if bounds:
            acc["min"] = [float(v) for v in array.min(axis=0)]
            acc["max"] = [float(v) for v in array.max(axis=0)]
        doc["accessors"].append(acc)
        return len(doc["accessors"]) - 1

    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    missing = set(PLATES) ^ set(built)
    assert not missing, "meshes and plates disagree: %s" % sorted(missing)
    for name in built:
        i = names[name]
        inv = np.linalg.inv(worlds[i][0])
        pos = (data[name + "|p"] @ inv[:3, :3].T + inv[:3, 3]).astype("<f4")
        nrm = data[name + "|n"] @ worlds[i][0][:3, :3]
        nrm = (nrm / np.linalg.norm(nrm, axis=1, keepdims=True)).astype("<f4")
        uv = data[name + "|t"].astype("<f4")
        idx = data[name + "|i"]
        wide = len(pos) > 65535
        prim = {"attributes": {"POSITION": add(pos, 5126, "VEC3", 34962, True), "NORMAL": add(nrm, 5126, "VEC3", 34962),
                               "TEXCOORD_0": add(uv, 5126, "VEC2", 34962)},
                "indices": add(idx.astype("<u4" if wide else "<u2").reshape(-1), 5125 if wide else 5123, "SCALAR", 34963),
                "material": material[PLATES[name]]}
        if doc["nodes"][i].get("mesh") is None:
            doc["meshes"].append({"name": name, "primitives": [prim]})
            doc["nodes"][i]["mesh"] = len(doc["meshes"]) - 1
        else:
            doc["meshes"][doc["nodes"][i]["mesh"]]["primitives"] = [prim]
        print("  %-26s %6d tris %6d verts  plate %s" % (name, len(idx) // 3, len(pos), PLATES[name]))

    # drop the replaced nodes and the meshes only they used
    keep = [i for i in range(len(doc["nodes"])) if i not in drop]
    remap = {old: new for new, old in enumerate(keep)}
    nodes = [doc["nodes"][i] for i in keep]
    for n in nodes:
        if "children" in n:
            n["children"] = [remap[c] for c in n["children"] if c in remap]
    doc["nodes"] = nodes
    for scene in doc["scenes"]:
        scene["nodes"] = [remap[i] for i in scene["nodes"]]
    used = sorted({n["mesh"] for n in nodes if "mesh" in n})
    mmap = {old: new for new, old in enumerate(used)}
    doc["meshes"] = [doc["meshes"][i] for i in used]
    for n in nodes:
        if "mesh" in n:
            n["mesh"] = mmap[n["mesh"]]
    glb.write(out_path, doc, P.repack(doc, bytes(blob)))
    print("wrote", out_path, os.path.getsize(out_path), "bytes")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    model, atlas_path = MODEL, ATLAS
    if args.out:
        os.makedirs(args.out, exist_ok=True)
        model, atlas_path = os.path.join(args.out, "riverine.glb"), os.path.join(args.out, "riverine_atlas.png")
    paint_atlas(args.work, args.font).save(atlas_path, optimize=True)
    print("wrote", atlas_path, os.path.getsize(atlas_path), "bytes")
    splice(args.work, model)
    if not args.out:
        subprocess.run([sys.executable, os.path.join(ROOT, "tools", "damage_textures.py"),
                        os.path.relpath(atlas_path, ROOT).replace(os.sep, "/")], cwd=ROOT, check=True)


if __name__ == "__main__":
    main()

"""USS Nimitz (CVN-68): the whole model, exterior and walkable interior, as plain geometry (more of the inside in
model_nimitz_interior / _compartments / _engineering / _gear).

    python tools/internal/model_nimitz_paint.py            (builds, paints and writes the pack model)
    python tools/internal/model_nimitz_paint.py --out DIR  (writes model and textures under DIR instead)

Frame: pack (x port, y up, z bow), blocks = metres, waterline y 0. Plan dimensions are read off the GlobalSecurity
top view (cv-68-line5.gif, 1 px = 1 ft) and side view (nimitz.gif); hangar 208.5 x 33 x 7.8 m. Spaces below the
waterline are not modelled: the world's water would fill them.

Colliders are axis boxes: a player walks against each piece's box, so slopes are stepped and curves are strips.
"""
import math

import numpy as np

# ------------------------------------------------------------------ levels

KEEL = -11.4
BOOT0, BOOT1 = -0.8, 0.7
SECOND = 4.4            # second deck floor
HANGAR = 8.0            # hangar (main) deck floor
OVERHEAD = 15.8         # hangar overhead
GALLERY = 16.1          # gallery deck floor
UNDER = 18.5            # flight deck underside
DECK = 19.0             # flight deck
SLAB = 0.3

HANGAR_Z = (-139.0, 69.5)
HANGAR_X = 16.5
BAY_DOORS = (-70.0, 0.0)

# flight deck outline (z, x): port edge and starboard edge, stern to bow
PORT = [(-163.5, 13.3), (-153.7, 14.8), (-151.3, 17.5), (-125.7, 16.8), (-123.8, 28.2), (-118.7, 33.9), (-89.7, 34.6),
        (-80.6, 33.8), (-10.5, 34.1), (1.7, 35.8), (32.2, 38.2), (44.3, 38.2), (45.2, 34.2), (52.3, 36.7), (60.8, 35.2),
        (68.1, 27.2), (76.6, 29.4), (79.1, 18.6), (90.1, 17.3), (123.6, 14.8), (154.1, 12.0), (160.8, 10.2),
        (166.3, 9.0)]
STBD = [(-163.5, -10.0), (-160.0, -16.9), (-153.7, -22.4), (-150.0, -23.9), (-135.4, -28.2), (-127.8, -30.0),
        (-115.6, -30.9), (-113.5, -36.1), (-108.0, -37.4), (-53.0, -37.0), (56.6, -35.8), (60.9, -34.6),
        (68.2, -28.8), (76.8, -23.0), (80.4, -20.6), (90.1, -17.5), (105.4, -16.0), (123.6, -14.2), (157.0, -11.4),
        (160.8, -9.0), (166.3, -6.4)]
STERN_Z, BOW_Z = -163.5, 166.3

# aircraft elevators (z aft, z fwd, x inboard, x outboard) and the hull opening beneath each
ELEVATORS = {"STARBOARD_FORWARD": (9.0, 36.6, -19.4, -40.0), "STARBOARD_MID": (-35.6, -8.2, -19.9, -40.0),
             "STARBOARD_AFT": (-111.8, -83.2, -20.4, -40.0), "PORT_AFT": (-118.2, -91.0, 19.2, 40.0)}
OPEN_TOP = 15.6


def openings(side):
    """z ranges of the hangar-side openings, side +1 port / -1 starboard."""
    out = []
    for z0, z1, xi, _ in ELEVATORS.values():
        if math.copysign(1, xi) == side:
            out.append((z0 + 2.0, z1 - 2.0))
    return sorted(out)


# landing area centre line, catapults (start, end) as (x, z), jet blast deflectors (x, z), arresting wires (z)
LANDING = ((-9.0, -158.9), (28.2, 69.7))
LANDING_HALF = 11.6
CATAPULTS = [((-16.9, 45.0), (-6.2, 158.5)), ((2.8, 37.5), (8.4, 158.5)), ((18.8, -39.5), (28.8, 75.0)),
             ((31.0, -57.5), (31.0, 40.5))]
JBDS = [(-17.5, 40.2, 10.5), (2.2, 32.6, 10.5), (18.1, -45.0, 10.5), (30.2, -63.4, 6.6)]
WIRES = (-124.0, -112.0, -100.0, -88.0)

# island: footprint per level as (x starboard, x port, z aft, z fwd), floors, roof
FLOORS = (19.0, 22.6, 26.1, 29.6, 33.1)
ROOF = 36.6
LEVELS = ((-36.4, -24.4, -68.0, -40.0), (-36.4, -24.4, -68.0, -40.0), (-36.4, -23.8, -67.2, -39.6),
          (-36.8, -22.8, -66.2, -38.8), (-36.4, -22.2, -64.4, -40.6))
LANE_A, LANE_B = (-35.7, -34.4), (-34.1, -32.8)
STAIR_Z = (-62.0, -57.9)
FDC_STAIR = (-30.2, -28.9, -52.2, -49.0)       # gallery deck up into flight deck control
FDC_HOLE = (-30.2, -28.9, -53.2, -49.0)        # its opening, long enough that a head clears on the way up
# where a short ladder climbs from the catwalk back to the flight deck: side (+1 port), z of its foot
CATWALK_LADDERS = ((1, -64.0), (1, -32.0), (1, 38.0), (1, 108.0), (-1, -5.0), (-1, 43.0), (-1, -124.0), (-1, 112.0))
HANGAR_LADDER = (-16.45, -15.15, -66.0, -57.6)  # hangar floor up to the gallery deck
SECOND_Z = (-40.2, 84.2)                       # the second deck rooms
GALLERY_Z = (-130.4, 66.4)                     # the gallery deck rooms
# the propulsion plant: lower flat a block above the waterline, bulkheads, hatches up to the hangar (x0, x1, foot, head)
ENGINE = 1.0
ENGINE_Z = (-120.0, -40.4)
ENGINE_BULKHEADS = (-60.0, -80.0, -100.0)
ENGINE_HATCHES = ((13.4, 14.8, -92.0, -96.05), (-14.8, -13.4, -74.0, -78.05))

# running gear
PROPS = {1: (11.0, -8.1, -145.5), 2: (4.6, -8.4, -150.5), 3: (-4.6, -8.4, -150.5), 4: (-11.0, -8.1, -145.5)}
PROP_R = 2.9
RUDDERS = {"P": (7.2, -157.0), "S": (-7.2, -157.0)}

# weapon emplacements: x, y, z, yaw
EMPLACEMENTS = {"port_bow": (22.3, 14.0, 121.0, 0), "starboard_bow": (-22.3, 14.0, 122.0, 0),
                "port_waist": (40.6, 14.0, 53.0, 90), "starboard_aft": (-34.8, 14.0, -128.0, -90),
                "port_stern": (24.6, 14.0, -150.0, 180), "starboard_stern": (-26.8, 14.0, -156.5, 180)}

# seats: seat/view position (the rider's eye), yaw, dismount position (feet)
SEATS = {"helm": ((-28.32, FLOORS[3] + 1.49, -41.4), 0, (-28.32, FLOORS[3] + 0.05, -44.2)),
         "bridge_2": ((-24.2, FLOORS[3] + 1.49, -45.6), 0, (-26.0, FLOORS[3] + 0.05, -46.6))}

# ------------------------------------------------------------------ atlas regions (x, y, w, h) on 1024 sheets

EXT = {"number": (0, 0, 256, 192), "number_small": (256, 0, 128, 96), "name": (0, 192, 512, 64),
       "glass": (384, 0, 64, 64), "door": (448, 0, 64, 128), "raft": (512, 0, 128, 64), "vent": (640, 0, 128, 128),
       "radome": (768, 0, 128, 128), "mesh": (0, 256, 256, 256), "array": (256, 256, 256, 256),
       "ribs": (512, 256, 256, 256), "lights": (768, 256, 128, 64), "flag": (896, 0, 128, 72),
       "hazard": (768, 320, 256, 32), "crate": (768, 352, 128, 128), "black": (896, 128, 32, 32),
       "yellow": (928, 128, 32, 32), "red": (960, 128, 32, 32), "white": (992, 128, 32, 32),
       "orange": (896, 160, 32, 32), "green": (928, 160, 32, 32), "grey": (960, 160, 32, 32),
       "darkgrey": (992, 160, 32, 32)}
INT = {"console": (0, 0, 256, 128), "console2": (256, 0, 256, 128), "scope": (512, 0, 128, 128),
       "chart": (640, 0, 192, 128), "board": (832, 0, 192, 128), "ouija": (0, 128, 384, 128),
       "status": (384, 128, 256, 128), "lockers": (640, 128, 192, 128), "door": (832, 128, 96, 192),
       "firebox": (928, 128, 96, 96), "blanket": (0, 256, 192, 96), "curtain": (192, 256, 96, 96),
       "table": (288, 256, 128, 128), "menu": (416, 256, 192, 96), "galley": (608, 256, 224, 128),
       "plot": (0, 384, 256, 192), "patch": (256, 384, 128, 128), "sign_bay1": (384, 384, 256, 48),
       "sign_bay2": (384, 432, 256, 48), "sign_bay3": (384, 480, 256, 48), "sign_nosmoke": (640, 384, 192, 48),
       "sign_cdc": (640, 432, 192, 48), "sign_ready": (640, 480, 192, 48), "sign_fdc": (832, 384, 192, 48),
       "sign_mess": (832, 432, 192, 48), "sign_berth": (832, 480, 192, 48), "wheel": (0, 576, 128, 128),
       "gauges": (128, 576, 192, 96), "rack": (320, 576, 128, 192), "vending": (448, 576, 96, 192),
       "tv": (544, 576, 192, 112), "hazard": (736, 576, 256, 32), "yellow": (736, 608, 32, 32),
       "red": (768, 608, 32, 32), "black": (800, 608, 32, 32), "white": (832, 608, 32, 32),
       "leather": (864, 608, 32, 32), "olive": (896, 608, 32, 32), "blue": (928, 608, 32, 32),
       "steel": (960, 608, 32, 32), "wood": (736, 640, 64, 64), "canvas": (800, 640, 64, 64),
       "mattress": (864, 640, 64, 64), "chain": (928, 640, 64, 64), "engine": (0, 768, 256, 128),
       "tractor": (256, 768, 192, 128), "signs_misc": (448, 768, 256, 96), "mirror": (128, 960, 64, 64),
       "lagging": (416, 896, 64, 64),
       "radiation": (416, 960, 64, 64), "sign_reactor": (480, 896, 256, 48), "sign_mmr": (480, 944, 256, 48),
       "sign_eos": (736, 896, 288, 48), "sign_cat": (736, 944, 288, 48), "sign_arrest": (704, 768, 256, 48),
       "sign_sickbay": (704, 816, 160, 40), "sign_store": (864, 816, 160, 40), "sign_gym": (704, 856, 160, 40),
       "sign_ward": (864, 856, 160, 40), "redcross": (960, 768, 48, 48)}
GLOW = {"lamp": (0, 0, 64, 64), "red": (64, 0, 64, 64), "green": (128, 0, 64, 64), "radar": (0, 64, 128, 128),
        "bluelamp": (256, 0, 64, 64), "helm": (320, 0, 256, 160), "mimic": (576, 0, 256, 128),
        "screen": (128, 64, 128, 128), "amber": (192, 0, 64, 64), "blue": (0, 192, 128, 64),
        "plot": (128, 192, 128, 64)}

# material key -> (texture, tile metres or None for an atlas sheet)
TEXTURES = {"hull": ("hull", 16.0), "red": ("red", 16.0), "boot": ("boot", 8.0), "nonskid": ("nonskid", 8.0),
            "metal": ("metal", 4.0), "deck": ("flightdeck", None), "ext": ("exterior", None),
            "wall": ("wall", 8.0), "floor": ("hangarfloor", 8.0), "tile": ("tile", 4.0), "dark": ("overhead", 8.0),
            "steel": ("metal", 4.0), "int": ("interior", None), "glow": ("glow", None),
            "engdeck": ("engdeck", 4.0), "grate": ("grate", 2.0), "haz": ("hazard", 0.8), "cdc": ("cdc", 2.0),
            "extglow": ("glow", None)}
INTERIOR_KEYS = {"wall", "floor", "tile", "dark", "steel", "int", "glow", "engdeck", "grate", "haz", "cdc"}


def material_name(key, plate):
    if key in INTERIOR_KEYS or plate is None:
        return "nimitz_%s_decor" % key
    return "nimitz_%s_armor:%s" % (key, plate)


# ------------------------------------------------------------------ store

def v3(p):
    return np.asarray(p, dtype=float)


def interp(table, z):
    xs, ys = zip(*table)
    return float(np.interp(z, xs, ys))


class Model:
    def __init__(self):
        self.nodes = {}        # name -> {"origin": xyz, "prims": {material name: [pos, nrm, uv]}}
        self.colliders = []    # (name, lo, hi, meta)
        self.hits = []         # (name, lo, hi, meta, parent node)
        self.sockets = []      # (name, translation, rotation, scale, extras)
        self.mounted = []      # (node, material, first vertex, end vertex, normal) of each decal

    def node(self, name, origin=(0, 0, 0)):
        if name not in self.nodes:
            self.nodes[name] = {"origin": tuple(map(float, origin)), "prims": {}}
        return self.nodes[name]

    def tri(self, node, mat, pts, uvs, nrms=None):
        p = [v3(q) for q in pts]
        n = np.cross(p[1] - p[0], p[2] - p[0])
        length = np.linalg.norm(n)
        if length < 1e-7:
            return
        n = n / length
        rec = self.node(node)["prims"].setdefault(mat, [[], [], []])
        rec[0].extend(p)
        rec[1].extend([n] * 3 if nrms is None else [v3(q) for q in nrms])
        rec[2].extend(uvs)

    def collide(self, name, lo, hi, deck=False, world=True, main=False):
        lo, hi = np.minimum(v3(lo), v3(hi)), np.maximum(v3(lo), v3(hi))
        if np.any(hi - lo < 0.02):
            return
        meta = {"name": name}
        if deck:
            meta["deck"] = True
        if not world:
            meta["world"] = False
        if main:
            meta["main"] = True
        self.colliders.append(("collider_%s_%d" % (name, len(self.colliders)), lo, hi, meta))


M = Model()


class Mat:
    """A texture on a node, bound to an armour plate (exterior) or drawn only (interior)."""

    def __init__(self, key, plate="fittings", region=None):
        self.key, self.plate, self.region = key, plate, region
        self.name = material_name(key, plate)
        self.tile = TEXTURES[key][1]

    def at(self, region):
        return Mat(self.key, self.plate, region)


def sheet_of(key):
    return {"ext": EXT, "int": INT, "glow": GLOW, "extglow": GLOW}.get(key)


def planar(p, n, tile):
    ax = int(np.argmax(np.abs(n)))
    if ax == 1:
        return (p[0] / tile, p[2] / tile)
    if ax == 0:
        return (-math.copysign(1, n[0]) * p[2] / tile, -p[1] / tile)
    return (math.copysign(1, n[2]) * p[0] / tile, -p[1] / tile)


def region_uv(mat, s, t):
    """Point (s right, t down) in 0..1 of the material's atlas region."""
    x, y, w, h = sheet_of(mat.key)[mat.region]
    inset = 0.75
    return ((x + inset + s * (w - 2 * inset)) / 1024.0, (y + inset + t * (h - 2 * inset)) / 1024.0)


# How an atlas region takes a shape that is not its own, so that nothing is drawn stretched:
#   flat    a plain finish: a window of it, at no more than DENSITY texels a metre
#   crop    a pattern: the largest window of the shape's proportions
#   fit     one picture: kept whole on a decal (which shrinks to it), cropped where it must cover a face
#   repeat  a picture that reads side by side: tiled along the long way
KINDS = {
    "flat": {"ext": "black yellow red white orange green grey darkgrey", "int": "yellow red black white leather olive blue steel",
             "glow": "lamp bluelamp red green amber"},
    "crop": {"ext": "radome raft glass", "int": "curtain blanket mattress canvas wood engine lagging chain mirror"},
    "repeat": {"ext": "hazard mesh array ribs", "int": "lockers rack galley gauges hazard table console console2",
               "glow": "plot blue"},
}
DENSITY = 24.0


def region_kind(mat):
    key = "glow" if mat.key == "extglow" else mat.key
    return next((kind for kind, sheets in KINDS.items() if mat.region in sheets.get(key, "").split()), "fit")


def window(mat, w, h):
    """The part (s0, s1, t0, t1) of the region that a w x h metre shape shows with square texels."""
    _, _, rw, rh = sheet_of(mat.key)[mat.region]
    k = min(rw / w, rh / h)
    if region_kind(mat) == "flat":
        k = min(k, DENSITY)
    sw, sh = w * k / rw, h * k / rh
    return 0.5 - sw / 2, 0.5 + sw / 2, 0.5 - sh / 2, 0.5 + sh / 2


def tiles(mat, w, h):
    """Pieces of a w x h rectangle, each ((u0, u1, v0, v1), window): u right and v up in 0..1 of the rectangle."""
    _, _, rw, rh = sheet_of(mat.key)[mat.region]
    stretch = (w * rh) / (h * rw)
    kind = region_kind(mat)
    if kind in ("fit", "repeat") and 0.8 <= stretch <= 1.25:
        return [((0, 1, 0, 1), (0, 1, 0, 1))]
    nx, ny = (max(1, round(stretch)), max(1, round(1 / stretch))) if kind == "repeat" else (1, 1)
    part = window(mat, w / nx, h / ny)
    return [((i / nx, (i + 1) / nx, j / ny, (j + 1) / ny), part) for i in range(nx) for j in range(ny)]


def window_uvs(mat, part):
    """Corners lower left, lower right, upper right, upper left."""
    s0, s1, t0, t1 = part
    return [region_uv(mat, s, t) for s, t in ((s0, t1), (s1, t1), (s1, t0), (s0, t0))]


def frame(n):
    """Right and up as seen by someone facing a surface of normal n."""
    up = v3((0, 1, 0)) if abs(n[1]) < 0.9 else v3((0, 0, 1))
    up = up - n * np.dot(up, n)
    up /= np.linalg.norm(up)
    return np.cross(up, n), up


def rectangle(pts, n):
    """(corner, across, up) of a rectangle given as four points, else None."""
    if len(pts) != 4:
        return None
    a, b = pts[1] - pts[0], pts[3] - pts[0]
    if np.linalg.norm(pts[2] - pts[0] - a - b) > 1e-4 or abs(a @ b) > 1e-4 * np.linalg.norm(a) * np.linalg.norm(b):
        return None
    right, up = frame(n)
    if abs(a @ right) / np.linalg.norm(a) < abs(b @ right) / np.linalg.norm(b):
        a, b = b, a
    a = a if a @ right >= 0 else -a
    b = b if b @ up >= 0 else -b
    return (pts[0] + pts[2]) / 2 - a / 2 - b / 2, a, b


DECK_UV = ((-42.0, -168.0), (84.0, 336.0))    # flight deck sheet: lower corner (x, z), span


def deck_uv(p):
    (x0, z0), (w, h) = DECK_UV
    # the sheet reads bow-up seen from above: +x (port) to its left
    return (1.0 - (p[0] - x0) / w, 1.0 - (p[2] - z0) / h)


def face(node, mat, pts, out=None, uvs=None, nrms=None):
    """Planar polygon; wound so that its front faces `out`. Atlas faces map their region over the polygon's frame."""
    pts = [v3(p) for p in pts]
    n = np.zeros(3)
    for i in range(len(pts)):
        n += np.cross(pts[i], pts[(i + 1) % len(pts)])
    if np.linalg.norm(n) < 1e-7:
        return
    n /= np.linalg.norm(n)
    if out is not None and np.dot(n, out) < 0:
        pts = pts[::-1]
        uvs = uvs[::-1] if uvs else None
        nrms = nrms[::-1] if nrms else None
        n = -n
    tiled = uvs is None and mat.key != "deck" and mat.tile
    if uvs is None and not tiled:
        if mat.key == "deck":
            uvs = [deck_uv(p) for p in pts]
        else:
            box_ = rectangle(pts, n)
            if box_ is not None:
                at, a, b = box_
                pieces = tiles(mat, np.linalg.norm(a), np.linalg.norm(b))
                if len(pieces) > 1:
                    for (u0, u1, v0, v1), part in pieces:
                        face(node, mat, [at + a * u + b * v for u, v in ((u0, v0), (u1, v0), (u1, v1), (u0, v1))], n,
                             uvs=window_uvs(mat, part))
                    return
                part = pieces[0][1]
                q = [((p - at) @ a / (a @ a), (p - at) @ b / (b @ b)) for p in pts]
            else:
                right, up = frame(n)
                flat = np.array([(p @ right, p @ up) for p in pts])
                lo, span = flat.min(axis=0), np.maximum(np.ptp(flat, axis=0), 1e-6)
                part = window(mat, *span)
                q = (flat - lo) / span
            s0, s1, t0, t1 = part
            uvs = [region_uv(mat, s0 + (s1 - s0) * u, t1 - (t1 - t0) * v) for u, v in q]
    for i in range(1, len(pts) - 1):
        order = [0, i, i + 1]
        t = np.cross(pts[i] - pts[0], pts[i + 1] - pts[0])
        want = v3(out) if out is not None and abs(np.dot(t, out)) > 1e-3 else n
        if np.dot(t, want) < 0:
            order = [0, i + 1, i]
        mine = None if tiled else [uvs[k] for k in order]
        length = np.linalg.norm(t)
        if tiled and length > 1e-9:       # laid on each triangle's own plane: a twisted or sloped face is not smeared
            tn = t / length * (1 if np.dot(t, want) >= 0 else -1)
            if np.max(np.abs(tn)) > 0.999:
                mine = [planar(pts[k], tn, mat.tile) for k in order]
            else:
                right, up = frame(tn)
                mine = [(pts[k] @ right / mat.tile, -(pts[k] @ up) / mat.tile) for k in order]
        if mine is None:
            continue
        M.tri(node, mat.name, [pts[k] for k in order], mine, None if nrms is None else [nrms[k] for k in order])


SIDES = {"-x": 0, "+x": 1, "-y": 2, "+y": 3, "-z": 4, "+z": 5}


def box(node, mat, lo, hi, skip=(), mats=None, rot=None, about=None):
    """Box between two corners; rot (3x3) turns it about `about` (default: its centre)."""
    lo, hi = np.minimum(v3(lo), v3(hi)), np.maximum(v3(lo), v3(hi))
    c = (lo + hi) / 2
    pivot = c if about is None else v3(about)
    mats = mats or {}
    for key, k in SIDES.items():
        if key in skip:
            continue
        ax, sg = k // 2, (1 if k % 2 else -1)
        u, v = [i for i in range(3) if i != ax]
        quad = []
        for su, sv in ((0, 0), (1, 0), (1, 1), (0, 1)):
            p = np.zeros(3)
            p[ax] = hi[ax] if sg > 0 else lo[ax]
            p[u] = hi[u] if su else lo[u]
            p[v] = hi[v] if sv else lo[v]
            quad.append(p)
        out = np.zeros(3)
        out[ax] = sg
        if rot is not None:
            quad = [pivot + rot @ (p - pivot) for p in quad]
            out = rot @ out
        face(node, mats.get(key, mat), quad, out)


def yaw(deg):
    a = math.radians(deg)
    return np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])


def pitch(deg):
    a = math.radians(deg)
    return np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])


def solid(node, mat, name, lo, hi, deck=False, world=True, skip=(), mats=None):
    """A drawn box that is also a collider."""
    box(node, mat, lo, hi, skip=skip, mats=mats)
    M.collide(name, lo, hi, deck=deck, world=world)


def basis(a):
    a = v3(a) / np.linalg.norm(a)
    ref = v3((0, 1, 0)) if abs(a[1]) < 0.9 else v3((1, 0, 0))
    e1 = ref - a * np.dot(ref, a)
    e1 /= np.linalg.norm(e1)
    return a, e1, np.cross(a, e1)


def facets(r, n):
    """No more sides than the radius can show."""
    return min(n, 4 if r < 0.05 else 6 if r < 0.14 else 8 if r < 0.34 else 12 if r < 0.9 else 16 if r < 2.5 else n)


def cyl(node, mat, p0, p1, r, n=8, r1=None, caps=(True, True)):
    p0, p1 = v3(p0), v3(p1)
    r1 = r if r1 is None else r1
    n = facets(max(r, r1), n)
    a, e1, e2 = basis(p1 - p0)
    ring = [e1 * math.cos(2 * math.pi * k / n) + e2 * math.sin(2 * math.pi * k / n) for k in range(n)]
    atlas = mat.tile is None and mat.key != "deck"
    along, part = 1, None
    if atlas:
        around, length = math.pi * (r + r1), np.linalg.norm(p1 - p0)
        if region_kind(mat) == "repeat":
            _, _, rw, rh = sheet_of(mat.key)[mat.region]
            along = max(1, min(24, round(length * rw / max(around * rh, 1e-6))))
        part = window(mat, max(around, 1e-3), max(length / along, 1e-3))
    for j in range(along):
        a0, a1 = p0 + (p1 - p0) * j / along, p0 + (p1 - p0) * (j + 1) / along
        w0, w1 = r + (r1 - r) * j / along, r + (r1 - r) * (j + 1) / along
        for k in range(n):
            d0, d1 = ring[k], ring[(k + 1) % n]
            quad = [a0 + d0 * w0, a0 + d1 * w0, a1 + d1 * w1, a1 + d0 * w1]
            uvs = None
            if atlas:
                s0, s1, t0, t1 = part
                uvs = [region_uv(mat, s0 + (s1 - s0) * s, t) for s, t in
                       ((k / n, t1), ((k + 1) / n, t1), ((k + 1) / n, t0), (k / n, t0))]
            face(node, mat, quad, d0 + d1, uvs=uvs, nrms=[d0, d1, d1, d0])
    if caps[0] and r > 1e-3:
        face(node, mat, [p0 + d * r for d in ring], -a)
    if caps[1] and r1 > 1e-3:
        face(node, mat, [p1 + d * r1 for d in ring], a)


def tube(node, mat, path, r, n=4):
    for a, b in zip(path, path[1:]):   # thick runs are capped, or the elbows show their insides
        cyl(node, mat, a, b, r, n=n, caps=(r >= 0.2, r >= 0.2))


def bar(node, mat, a, b, t=0.07, caps=None):
    """A square bar from a to b: eight triangles, twelve with its ends (default: when thick enough to look into)."""
    ends = t >= 0.14 if caps is None else caps
    cyl(node, mat, a, b, t * 0.71, n=4, caps=(ends, ends))


def sphere(node, mat, c, r, n=12, m=8, low=-90.0):
    c = v3(c)
    # a dome stands on a cylinder, so it takes the cylinder's sides or the two rims leave slivers
    n = facets(r, n) if low == 0 else min(n, max(6, int(7 + r * 5)))
    m = min(m, max(3, int(3 + r * 2.5)))
    rows = []
    for j in range(m + 1):
        el = math.radians(low + (90.0 - low) * j / m)
        rows.append([v3((math.cos(el) * math.cos(2 * math.pi * k / n), math.sin(el),
                         math.cos(el) * math.sin(2 * math.pi * k / n))) for k in range(n + 1)])
    if -90.0 < low < 0:       # a radome on a stalk: closed below, or one looks up into it
        face(node, mat, [c + q * r for q in rows[0][:n]], (0, -1, 0))
    for j in range(m):
        for k in range(n):
            d = [rows[j][k], rows[j][k + 1], rows[j + 1][k + 1], rows[j + 1][k]]
            quad = [c + q * r for q in d]
            if j == m - 1:
                quad, d = quad[:3], d[:3]
            uvs = None
            if mat.tile is None:
                s0, s1, t0, t1 = window(mat, 2 * math.pi * r, r * math.radians(90.0 - low))
                uv4 = [(k / n, 1 - j / m), ((k + 1) / n, 1 - j / m), ((k + 1) / n, 1 - (j + 1) / m),
                       (k / n, 1 - (j + 1) / m)]
                uvs = [region_uv(mat, s0 + (s1 - s0) * s, t0 + (t1 - t0) * t) for s, t in uv4[:len(quad)]]
            face(node, mat, quad, sum(d), uvs=uvs, nrms=d)


def decal(node, mat, centre, normal, w, h, up=(0, 1, 0), lift=0.03):
    n = v3(normal) / np.linalg.norm(normal)
    up = v3(up) - n * np.dot(up, n)
    up /= np.linalg.norm(up)
    right = np.cross(up, n)
    if region_kind(mat) == "fit":         # the picture keeps its proportions and the decal shrinks to them
        _, _, rw, rh = sheet_of(mat.key)[mat.region]
        stretch = (w * rh) / (h * rw)
        if stretch > 1.25:
            w /= stretch
        elif stretch < 0.8:
            h *= stretch
    at = v3(centre) + n * lift - right * w / 2 - up * h / 2
    first = len(M.node(node)["prims"].get(mat.name, [[]])[0])
    for (u0, u1, v0, v1), part in tiles(mat, w, h):
        pts = [at + right * w * u + up * h * v for u, v in ((u0, v0), (u1, v0), (u1, v1), (u0, v1))]
        face(node, mat, pts, n, uvs=window_uvs(mat, part))
    M.mounted.append((node, mat.name, first, len(M.node(node)["prims"].get(mat.name, [[]])[0]), n))


def mount_decals(reach=0.16, slack=0.035, lift=0.012):
    """Press onto the surface behind it every decal left standing off by about a wall's half thickness."""
    ours = {}
    for node, mat, a, b, _ in M.mounted:
        ours.setdefault((node, mat), set()).update(range(a // 3, b // 3))
    solid_ = []
    for node, rec in M.nodes.items():
        for mat, (pos, _, _) in rec["prims"].items():
            t = np.array(pos).reshape(-1, 3, 3)
            keep = np.ones(len(t), bool)
            keep[list(ours.get((node, mat), ()))] = False
            solid_.append(t[keep])
    t = np.concatenate(solid_)
    lo, hi = t.min(axis=1), t.max(axis=1)
    e1, e2 = t[:, 1] - t[:, 0], t[:, 2] - t[:, 0]
    facing = np.cross(e1, e2)
    facing /= np.maximum(np.linalg.norm(facing, axis=1), 1e-12)[:, None]
    for node, mat, a, b, n in M.mounted:
        if b <= a:
            continue
        pos = M.nodes[node]["prims"][mat][0]
        pts = np.array(pos[a:b])
        mid = (pts.min(axis=0) + pts.max(axis=0)) / 2
        right, up = frame(n)
        half_w, half_h = np.abs((pts - mid) @ right).max(), np.abs((pts - mid) @ up).max()
        gaps = []
        for sx, sy in ((0, 0), (1, 1), (1, -1), (-1, 1), (-1, -1)):
            o = mid + right * half_w * 0.7 * sx + up * half_h * 0.7 * sy + n * 0.001
            end = o - n * 0.2
            near = np.nonzero(np.all(lo <= np.maximum(o, end) + 0.002, axis=1)
                              & np.all(hi >= np.minimum(o, end) - 0.002, axis=1) & (facing @ n > 0.3))[0]
            if not len(near):
                continue
            h = np.cross(-n, e2[near])
            det = np.einsum("ij,ij->i", e1[near], h)
            ok = np.abs(det) > 1e-12
            near, h, det = near[ok], h[ok], det[ok]
            s = o - t[near, 0]
            u = np.einsum("ij,ij->i", s, h) / det
            q = np.cross(s, e1[near])
            v = q @ -n / det
            d = np.einsum("ij,ij->i", e2[near], q) / det
            hit = d[(u >= -1e-6) & (v >= -1e-6) & (u + v <= 1 + 1e-6) & (d > 0) & (d <= 0.2)]
            if len(hit):
                gaps.append(hit.min() - 0.001)
        if len(gaps) >= 3 and np.ptp(gaps) < 0.04:
            gap = float(np.median(gaps))
            if slack < gap <= reach:
                for i in range(a, b):
                    pos[i] = pos[i] - n * (gap - lift)


def rail(node, mat, pts, height=1.1, every=2.4, mid=True):
    closed = len(pts) > 2 and np.allclose(pts[0], pts[-1])
    for k, (a, b) in enumerate(zip(pts, pts[1:])):
        a, b = v3(a), v3(b)
        length = np.linalg.norm(b - a)
        if length < 0.2:
            continue
        steps = max(1, int(math.ceil(length / every)))
        for i in range(1 if k or closed else 0, steps + 1):
            p = a + (b - a) * i / steps
            bar(node, mat, p, p + (0, height, 0), 0.06)
        ends = (k == 0 and not closed, k == len(pts) - 2 and not closed)   # the run's own ends, seen into
        for level, thick in ((height, 0.07), (height * 0.55, 0.05))[:2 if mid else 1]:
            cyl(node, mat, a + (0, level, 0), b + (0, level, 0), thick * 0.71, n=4, caps=ends)


def cut(lo, hi, holes):
    """Rectangle (u0, v0)-(u1, v1) minus rectangles -> list of rectangles."""
    us = sorted({lo[0], hi[0]} | {min(max(h[i], lo[0]), hi[0]) for h in holes for i in (0, 1)})
    vs = sorted({lo[1], hi[1]} | {min(max(h[i], lo[1]), hi[1]) for h in holes for i in (2, 3)})
    cells = []
    for i in range(len(us) - 1):
        run = None
        for j in range(len(vs) - 1):
            cu, cv = (us[i] + us[i + 1]) / 2, (vs[j] + vs[j + 1]) / 2
            open_ = any(h[0] < cu < h[1] and h[2] < cv < h[3] for h in holes)
            if not open_:
                run = [run[0], vs[j + 1]] if run else [vs[j], vs[j + 1]]
            if open_ or j == len(vs) - 2:
                if run:
                    cells.append((us[i], run[0], us[i + 1], run[1]))
                run = None
    # join neighbours that share their v range
    cells.sort(key=lambda c: (c[1], c[3], c[0]))
    out = []
    for c in cells:
        if out and abs(out[-1][1] - c[1]) < 1e-6 and abs(out[-1][3] - c[3]) < 1e-6 and abs(out[-1][2] - c[0]) < 1e-6:
            out[-1] = (out[-1][0], out[-1][1], c[2], c[3])
        else:
            out.append(c)
    return out


def runs(z0, z1, fn, tol, step=0.4):
    """Merge [z0, z1] into stretches over which every value of fn(z) stays within `tol`; fn -> tuple, or None for a
    gap. Yields (za, zb, middle values): one collider each."""
    n = max(1, int(math.ceil((z1 - z0) / step)))
    start, lo, hi = None, None, None
    for i in range(n):
        a, b = z0 + (z1 - z0) * i / n, z0 + (z1 - z0) * (i + 1) / n
        v = fn((a + b) / 2)
        if v is not None and start is not None:
            nlo, nhi = np.minimum(lo, v), np.maximum(hi, v)
            if np.all(nhi - nlo <= tol):
                lo, hi = nlo, nhi
                continue
        if start is not None:
            yield start, a, (lo + hi) / 2
        start, lo, hi = (None, None, None) if v is None else (a, v3(v), v3(v))
    if start is not None:
        yield start, z1, (lo + hi) / 2


def floor(node, mat, name, x0, x1, z0, z1, top, thick=SLAB, holes=(), world=False, under=None, edge=None, rim=None):
    """Walkable slab with rectangular holes (x0, x1, z0, z1); `rim` closes its outer edges, where they show."""
    x0, x1, z0, z1 = min(x0, x1), max(x0, x1), min(z0, z1), max(z0, z1)
    if rim is not None:
        for a, b, out in (((x0, z0), (x1, z0), (0, 0, -1)), ((x1, z0), (x1, z1), (1, 0, 0)),
                          ((x1, z1), (x0, z1), (0, 0, 1)), ((x0, z1), (x0, z0), (-1, 0, 0))):
            face(node, rim, [(a[0], top - thick, a[1]), (b[0], top - thick, b[1]), (b[0], top, b[1]), (a[0], top, a[1])],
                 out)
    for u0, v0, u1, v1 in cut((x0, z0), (x1, z1), holes):
        M.collide(name, (u0, top - thick, v0), (u1, top, v1), deck=True, world=world)
        face(node, mat, [(u0, top, v0), (u1, top, v0), (u1, top, v1), (u0, top, v1)], (0, 1, 0))
        if under is not None:
            face(node, under, [(u0, top - thick, v0), (u1, top - thick, v0), (u1, top - thick, v1),
                               (u0, top - thick, v1)], (0, -1, 0))
    edge = edge or under or mat
    for hx0, hx1, hz0, hz1 in holes:
        for a, b, out in (((hx0, hz0), (hx1, hz0), (0, 0, 1)), ((hx1, hz0), (hx1, hz1), (-1, 0, 0)),
                          ((hx1, hz1), (hx0, hz1), (0, 0, -1)), ((hx0, hz1), (hx0, hz0), (1, 0, 0))):
            face(node, edge, [(a[0], top - thick, a[1]), (b[0], top - thick, b[1]), (b[0], top, b[1]),
                              (a[0], top, a[1])], out)


def wall(node, name, axis, at, u0, u1, y0, y1, thick=0.2, holes=(), mat=None, mat2=False, blocks=None, jamb=None,
         node2=None):
    """Upright wall in the plane axis = at, spanning u (the other plan axis) and y. holes (u0, u1, y0, y1) are drawn
    open; the collider is open only where `blocks` (default: the holes that reach the floor) says so. mat faces the
    positive side of the axis, mat2 the negative side."""
    mat2 = mat if mat2 is False else mat2
    jamb = jamb or mat or mat2
    h = thick / 2

    def point(side, u, y):
        return (at + side * h, y, u) if axis == "x" else (u, y, at + side * h)

    normal = v3((1, 0, 0) if axis == "x" else (0, 0, 1))
    for side, m_, nd in ((1, mat, node), (-1, mat2, node2 or node)):
        if m_ is None:
            continue
        for a, c, b, d in cut((u0, y0), (u1, y1), holes):
            face(nd, m_, [point(side, a, c), point(side, b, c), point(side, b, d), point(side, a, d)], normal * side)
    along = v3((0, 0, 1) if axis == "x" else (1, 0, 0))
    for a, b, c, d in holes:
        for p, q, out in ((a, a, along), (b, b, -along)):
            face(node, jamb, [point(1, p, c), point(-1, p, c), point(-1, p, d), point(1, p, d)], out)
        face(node, jamb, [point(1, a, d), point(-1, a, d), point(-1, b, d), point(1, b, d)], (0, -1, 0))
        if c > y0 + 1e-6:
            face(node, jamb, [point(1, a, c), point(-1, a, c), point(-1, b, c), point(1, b, c)], (0, 1, 0))
    passable = [h_ for h_ in holes if h_[2] <= y0 + 0.45] if blocks is None else blocks
    for a, c, b, d in cut((u0, y0), (u1, y1), passable):
        lo = (at - h, c, a) if axis == "x" else (a, c, at - h)
        hi = (at + h, d, b) if axis == "x" else (b, d, at + h)
        M.collide(name, lo, hi, world=False)


def stairs(node, name, x0, x1, z_foot, z_head, y0, y1, mat, side_mat=None, handrail=True):
    """Straight flight from (z_foot, y0) up to (z_head, y1): treads of at most 0.42 rise, one collider each."""
    side_mat = side_mat or mat
    n = int(math.ceil((y1 - y0) / 0.415 - 1e-6))
    rise, run = (y1 - y0) / n, (z_head - z_foot) / n
    for i in range(n):
        top = y0 + rise * (i + 1)
        a, b = z_foot + run * i, z_foot + run * (i + 1)
        solid(node, mat, name, (x0, top - rise, a), (x1, top, b), deck=True, world=False)
    for x in (x0, x1):
        bar(node, side_mat, (x, y0 + 0.05, z_foot), (x, y1 - 0.15, z_head), 0.12)
        if handrail:
            bar(node, side_mat, (x, y0 + 1.0, z_foot), (x, y1 + 1.0, z_head), 0.07, caps=True)
            for f in (0.0, 0.5, 1.0):
                z, y = z_foot + (z_head - z_foot) * f, y0 + (y1 - y0) * f
                bar(node, side_mat, (x, y, z), (x, y + 1.0, z), 0.06)


def guard(node, mat, name, a, b, y, height=1.05):
    """Railing with a thin collider, between plan points a and b."""
    rail(node, mat, [(a[0], y, a[1]), (b[0], y, b[1])], height=height, every=1.6)
    M.collide(name, (min(a[0], b[0]) - 0.04, y, min(a[1], b[1]) - 0.04),
              (max(a[0], b[0]) + 0.04, y + height, max(a[1], b[1]) + 0.04), world=False)


# ------------------------------------------------------------------ hull form

WL_HALF = [(-164, 15.8), (-155, 17.6), (-140, 19.2), (-120, 20.4), (40, 20.4), (70, 19.4), (90, 17.2), (100, 15.4)]
UP_HALF = [(-164, 18.7), (-150, 20.4), (-120, 21.5), (70, 21.5), (88, 20.4), (100, 19.0)]
BOTTOM = [(-164, -0.8), (-158, -3.2), (-150, -4.4), (-140, -7.4), (-128, -10.0), (-118, -11.4), (100, -11.4)]
FLAT = [(-164, 0.2), (-150, 0.3), (-130, 0.52), (-115, 0.78), (80, 0.78), (100, 0.7)]
STEM = [(-11.4, 148.0), (-9.0, 150.2), (-2.0, 151.4), (0.7, 151.9), (4.4, 154.6), (8.0, 157.8), (12.0, 161.0),
        (15.6, 163.8), (18.5, 165.6)]
FULL = [(-11.4, 1.7), (0.0, 1.8), (8.0, 2.3), (18.5, 2.9)]
BOW_FROM = 100.0
TOPS = 18.5


def section(z):
    """Half section aft of the bow: (x, y) from the centre of the bottom upward, nine points and the top."""
    wl, up, yb, k = interp(WL_HALF, z), interp(UP_HALF, z), interp(BOTTOM, z), interp(FLAT, z)
    y2 = min(yb + 2.4, BOOT0)
    y3 = max(min(-2.0, BOOT0), y2)
    mid = (wl + up) / 2 + 0.2
    return [(0.0, yb), (wl * k, yb), (wl * 0.965, y2), (wl, y3), (wl, BOOT0), (wl + 0.05, BOOT1), (mid, SECOND),
            (up, HANGAR), (up, 12.0), (up, OPEN_TOP), (up, TOPS)]


LEVEL_Y = [p[1] for p in section(BOW_FROM)]


def bow_point(k, z=None, t=None):
    """Level k of the bow at station t (0 at BOW_FROM, 1 at the stem)."""
    x0, y = section(BOW_FROM)[k]
    stem = interp(STEM, y)
    if t is None:
        t = min(max((z - BOW_FROM) / (stem - BOW_FROM), 0.0), 1.0)
    f = 1.0 - t ** interp(FULL, y)
    return (x0 * f, y, BOW_FROM + t * (stem - BOW_FROM))


def stem_at(y):
    return interp(STEM, y)


def stem_height(z):
    """Height of the stem where it reaches station z (above the waterline it rakes forward as it rises)."""
    ys, zs = zip(*[(y, zz) for y, zz in STEM if y >= -2.0])
    return float(np.interp(z, zs, ys))


def half_at(z, y):
    """Half beam of the hull skin at station z, height y (above the boot topping)."""
    if z <= BOW_FROM:
        pts = section(z)[4:]
    else:
        pts = [(bow_point(k, z=z)[0], LEVEL_Y[k]) for k in range(4, 11)]
    return float(np.interp(y, [p[1] for p in pts], [p[0] for p in pts]))


def edge(side, z):
    return interp(PORT, z) if side > 0 else interp(STBD, z)


def under_elevator(side, z0, z1):
    for e0, e1, xi, _ in ELEVATORS.values():
        if math.copysign(1, xi) == side and z0 >= e0 - 1e-6 and z1 <= e1 + 1e-6:
            return True
    return False


def hull_top(side, z):
    """Height at which the hull skin gives way to the overhang that carries the flight deck."""
    z_ = min(z, 163.4)
    reach = abs(edge(side, z)) - half_at(z_, OPEN_TOP)
    if reach <= 0:
        return OVERHEAD + 0.15
    return float(min(max(OPEN_TOP + 0.4 - 0.3 * reach, 11.6), 17.2))


def hull_stations():
    zs = {-164.0, -163.5, -161.0, -158.0, -155.0, -150.0, -145.0, -140.0, -134.0, -128.0, -124.0, -118.0,
          BOW_FROM, 95.0, 88.0, 80.0, 70.0, 117.0}
    zs |= {float(z) for z in range(-110, 70, 10)}
    for e0, e1, _, _ in ELEVATORS.values():
        zs |= {e0, e1, e0 + 2.0, e1 - 2.0}
    zs |= {z for z, _ in PORT + STBD if -164 <= z <= BOW_FROM}
    zs = sorted(z for z in zs if z <= BOW_FROM)
    return sorted(set(zs) | set(crossings(1, zs)) | set(crossings(-1, zs)))


def crossings(side, zs):
    """Stations where the flight deck edge crosses the hull skin, so that no panel is half ledge and half sponson."""
    out = []
    for z0, z1 in zip(zs, zs[1:]):
        r = [abs(edge(side, z)) - half_at(min(z, 163.4), OPEN_TOP) for z in (z0 + 1e-3, z1 - 1e-3)]
        if r[0] * r[1] < 0 and z1 - z0 > 0.01:
            out.append(z0 + (z1 - z0) * r[0] / (r[0] - r[1]))
    return out


def hull_mat(key, z):
    return Mat(key, "belt" if -124.0 <= z <= 117.0 else "hull_plating")


def hull_band(k):
    if k < 4:
        return "01_HULL_underwater", "red"
    if k == 4:
        return "02_HULL_bootstripe", "boot"
    return "03_HULL_topsides", "hull"


def hull():
    zs = hull_stations()
    for side in (1, -1):
        holes = openings(side)
        for z0, z1 in zip(zs, zs[1:]):
            zm = (z0 + z1) / 2
            a, b = section(z0), section(z1)
            elevator = under_elevator(side, z0, z1)
            ta = UNDER - 0.3 if elevator else hull_top(side, z0 + 1e-3)
            tb = UNDER - 0.3 if elevator else hull_top(side, z1 - 1e-3)
            hole = any(h0 <= zm <= h1 for h0, h1 in holes)
            for k in range(10):
                if hole and k in (7, 8):
                    continue
                pa = [(side * a[i][0], min(a[i][1], ta if i > 5 else 99), z0) for i in (k, k + 1)]
                pb = [(side * b[i][0], min(b[i][1], tb if i > 5 else 99), z1) for i in (k, k + 1)]
                if k == 9:
                    pa[1] = (side * a[10][0], ta, z0)
                    pb[1] = (side * b[10][0], tb, z1)
                node, key = hull_band(k)
                out = (side, -0.4 if k < 3 else 0, 0)
                if k == 0:
                    out = (0, -1, 0)
                face(node, hull_mat(key, zm), [pa[0], pb[0], pb[1], pa[1]], out)
            if elevator:
                face("03_HULL_topsides", hull_mat("hull", zm),
                     [(side * a[10][0], ta, z0), (side * b[10][0], tb, z1), (side * (b[10][0] - 2.4), tb, z1),
                      (side * (a[10][0] - 2.4), ta, z0)], (0, 1, 0))
    # bow: levels run from the section at BOW_FROM to the stem
    ts = [0.0, 0.14, 0.28, 0.42, 0.55, 0.67, 0.78, 0.87, 0.94, 1.0]
    for side in (1, -1):
        for t0, t1 in zip(ts, ts[1:]):
            for k in range(10):
                quad = [bow_point(k, t=t0), bow_point(k, t=t1), bow_point(k + 1, t=t1), bow_point(k + 1, t=t0)]
                if k == 9:
                    quad[2] = bow_point(10, t=t1)
                quad = [(side * x, y, z) for x, y, z in quad]
                node, key = hull_band(k)
                zm = sum(q[2] for q in quad) / 4
                out = (side, -0.3 if k < 3 else 0, 0.5)
                if k == 0:
                    out = (0, -1, 0)
                for tri_ in ((0, 1, 2), (0, 2, 3)):
                    face(node, hull_mat(key, zm), [quad[i] for i in tri_], out)
    # bilge keels
    for side in (1, -1):
        a, b = section(0.0)[1], section(0.0)[2]
        root = v3((side * (a[0] + (b[0] - a[0]) * 0.35), a[1] + (b[1] - a[1]) * 0.35, 0))
        tip = root + (side * 0.55, -0.45, 0)
        for s0, s1 in ((-70.0, -69.0), (-69.0, 54.0), (54.0, 55.0)):
            ends = [(s0, 0.0 if s0 == -70.0 else 1.0), (s1, 0.0 if s1 == 55.0 else 1.0)]
            pts = [root + (-side * 0.1, 0, ends[0][0]), root + (-side * 0.1, 0, ends[1][0]),
                   root + (tip - root) * ends[1][1] + (0, 0, ends[1][0]),
                   root + (tip - root) * ends[0][1] + (0, 0, ends[0][0])]
            for out in ((side, 1, 0), (-side, -1, 0)):
                face("01_HULL_underwater", Mat("red", "belt"), pts, out)
    transom()
    overhang()


def transom():
    z = -164.0
    s = section(z)
    for k in range(7):
        node, key = hull_band(k)
        a, b = s[k], s[k + 1]
        if b[1] - a[1] < 1e-6:
            continue
        face(node, Mat(key, "hull_plating"), [(-a[0], a[1], z), (a[0], a[1], z), (b[0], b[1], z), (-b[0], b[1], z)],
             (0, 0, -1))
    up = s[7][0]
    mouths = [(-13.5, -2.0, 9.3, 14.2), (2.0, 13.5, 9.3, 14.2)]
    wall("03_HULL_topsides", "transom", "z", z + 0.15, -up, up, HANGAR, OPEN_TOP, thick=0.3, holes=mouths,
         mat=None, mat2=Mat("hull", "hull_plating"), blocks=[])
    for u0, v0, u1, v1 in cut((-up, HANGAR), (up, OVERHEAD + 0.05), mouths):
        face("interior_fantail", Mat("wall"), [(u0, v0, z + 0.3), (u1, v0, z + 0.3), (u1, v1, z + 0.3), (u0, v1, z + 0.3)],
             (0, 0, 1))
    ledge = OVERHEAD + 0.15
    face("03_HULL_topsides", Mat("hull", "hull_plating"),
         [(-up, OPEN_TOP, z), (up, OPEN_TOP, z), (up, ledge, z), (-up, ledge, z)], (0, 0, -1))
    xs, xp = edge(-1, STERN_Z), edge(1, STERN_Z)
    face("03_HULL_topsides", Mat("hull", "hull_plating"),
         [(xs, ledge, z), (xp, ledge, z), (xp, UNDER, z), (xs, UNDER, z)], (0, 0, -1))
    face("03_HULL_topsides", Mat("hull", "hull_plating"),
         [(xs, UNDER, z), (xp, UNDER, z), (xp, UNDER, STERN_Z), (xs, UNDER, STERN_Z)], (0, 1, 0))
    for x, way in ((xs, -1), (xp, 1)):
        face("03_HULL_topsides", Mat("hull", "hull_plating"),
             [(way * up, ledge, z), (x, ledge, z), (x, ledge, STERN_Z), (way * up, ledge, STERN_Z)], (0, 1, 0))
        face("03_HULL_topsides", Mat("hull", "hull_plating"),    # the end of the strip carrying the deck's last half metre
             [(x, ledge, z), (x, UNDER, z), (x, UNDER, STERN_Z), (x, ledge, STERN_Z)], (way, 0, 0))
    face("03_HULL_topsides", Mat("hull", "hull_plating"),
         [(-s[6][0], SECOND, z), (s[6][0], SECOND, z), (up, HANGAR, z), (-up, HANGAR, z)], (0, 0, -1))
    for x0, x1, y0, y1 in mouths:
        rail("19_FITTINGS", Mat("metal"), [(x0, HANGAR, z + 0.3), (x1, HANGAR, z + 0.3)])
        M.collide("transom_rail", (x0, HANGAR, z), (x1, HANGAR + 1.1, z + 0.35), world=False)
    decal("14_MARKINGS", Mat("ext", None, "name"), (0, 6.2, z), (0, 0, -1), 15.0, 1.9)
    # stern gallery platforms
    for x in (-9.0, 9.0):
        box("19_FITTINGS", Mat("nonskid"), (x - 5.0, 15.4, z - 1.6), (x + 5.0, 15.65, z))
        rail("19_FITTINGS", Mat("metal"), [(x - 5, 15.65, z), (x - 5, 15.65, z - 1.55), (x + 5, 15.65, z - 1.55),
                                            (x + 5, 15.65, z)])


def overhang_stations():
    zs = set(hull_stations()) | {z for z, _ in PORT + STBD} | {float(z) for z in range(100, 160, 6)}
    zs |= {STERN_Z, BOW_Z, 160.0, 161.5, 163.0, 163.8, 164.7, 165.6}
    return sorted(z for z in zs if STERN_Z <= z <= BOW_Z)


def overhang():
    """Sponsons: from the hull skin out to the flight deck edge, and the edge itself."""
    base = overhang_stations()
    for side in (1, -1):
        zs = sorted(set(base) | set(crossings(side, base)))
        for z0, z1 in zip(zs, zs[1:]):
            if z1 - z0 < 1e-3:
                continue
            zm = (z0 + z1) / 2
            if under_elevator(side, z0, z1):
                continue
            rows = []
            for z, inward in ((z0, 1e-3), (z1, -1e-3)):
                top = hull_top(side, min(z + inward, 163.4))
                ex = edge(side, z)
                if z > stem_at(top):     # ahead of the stem at that height: the underside starts on the stem itself
                    top, h = min(stem_height(z), 17.4), 0.0
                    low = 17.4
                else:
                    h = half_at(z, top)
                    low = top if abs(ex) <= h else 17.4
                rows.append([(side * h, top, z), (ex, low, z), (ex, UNDER, z)])
            m = Mat("hull", "hull_plating")
            if zm > BOW_FROM:
                # the bow skin reaches the deck: cap whatever of it stands outboard of the edge
                wide = [half_at(z, UNDER) if z < stem_at(UNDER) else 0.0 for z in (z0, z1)]
                if wide[0] > abs(edge(side, z0)) or wide[1] > abs(edge(side, z1)):
                    for way in (1, -1):    # from below it shows through the slivers along the skin's top edge
                        y = UNDER - (0.0 if way > 0 else 0.004)
                        face("07_SPONSONS", m, [(side * wide[0], y, z0), (side * wide[1], y, z1),
                                                (edge(side, z1), y, z1), (edge(side, z0), y, z0)], (0, way, 0))
            face("07_SPONSONS", m, [rows[0][0], rows[1][0], rows[1][1], rows[0][1]], (side * 0.4, -1, 0))
            if abs(rows[0][1][0]) <= abs(rows[0][0][0]) or abs(rows[1][1][0]) <= abs(rows[1][0][0]):
                face("07_SPONSONS", m, [rows[0][0], rows[1][0], rows[1][1], rows[0][1]], (0, 1, 0))
            face("07_SPONSONS", m, [rows[0][1], rows[1][1], rows[1][2], rows[0][2]], (side, 0, 0))
        # bulkheads closing the sponsons where an elevator bay begins and ends
        for e0, e1, xi, _ in ELEVATORS.values():
            if math.copysign(1, xi) != side:
                continue
            for z, out in ((e0, 1), (e1, -1)):
                top = hull_top(side, z - out * 1e-3)
                h = half_at(z, top)
                ex = edge(side, z)
                if abs(ex) <= h:
                    continue
                face("07_SPONSONS", Mat("hull", "hull_plating"), [(side * h, top, z), (ex, 17.4, z), (ex, UNDER, z),
                                                                  (side * h, UNDER, z)], (0, 0, out))
    # ribs under the wide parts of the overhang
    for side in (1, -1):
        for z in np.arange(-78.0, 60.0, 7.5):
            if any(e0 - 1 < z < e1 + 1 and math.copysign(1, xi) == side for e0, e1, xi, _ in ELEVATORS.values()):
                continue
            ex, top = edge(side, z), hull_top(side, z)
            h = half_at(z, top)
            if abs(ex) - h > 5:
                bar("07_SPONSONS", Mat("metal"), (side * h, top - 2.2, z), (ex * 0.93, 17.0, z), 0.35)
    # the bow's closing edge under the deck
    face("07_SPONSONS", Mat("hull", "hull_plating"),
         [(edge(-1, BOW_Z), 17.4, BOW_Z), (edge(1, BOW_Z), 17.4, BOW_Z), (edge(1, BOW_Z), UNDER, BOW_Z),
          (edge(-1, BOW_Z), UNDER, BOW_Z)], (0, 0, 1))
    face("07_SPONSONS", Mat("hull", "hull_plating"),
         [(edge(-1, STERN_Z), 17.4, STERN_Z), (edge(1, STERN_Z), 17.4, STERN_Z), (edge(1, STERN_Z), UNDER, STERN_Z),
          (edge(-1, STERN_Z), UNDER, STERN_Z)], (0, 0, -1))


# ------------------------------------------------------------------ flight deck

def clip_elevator(name):
    """The elevator as rows (z, x inboard, x outboard), its outboard edge following the deck edge."""
    z0, z1, xi, _ = ELEVATORS[name]
    side = math.copysign(1, xi)
    zs = sorted({z0, z1, z1 - 7.0} | {z for z, _ in (PORT if side > 0 else STBD) if z0 < z < z1})
    rows = []
    for z in zs:
        xo = edge(side, z)
        # the forward outboard corner is chamfered
        if z > z1 - 7.0:
            xo -= side * (z - (z1 - 7.0)) * 0.45
        rows.append((z, xi, xo))
    return rows


def deck_holes():
    """Per side: z ranges where the main deck stops at an elevator's inboard edge."""
    out = {1: [], -1: []}
    for z0, z1, xi, _ in ELEVATORS.values():
        out[1 if xi > 0 else -1].append((z0, z1, xi))
    return out


def deck_zs(extra=()):
    zs = {STERN_Z, BOW_Z} | {z for z, _ in PORT + STBD} | set(extra)
    for z0, z1, _, _ in ELEVATORS.values():
        zs |= {z0, z1}
    return sorted(z for z in zs if STERN_Z <= z <= BOW_Z)


def deck_span(z, zm):
    """(x starboard, x port) of the main deck at z, for the strip around zm."""
    xs, xp = edge(-1, z), edge(1, z)
    for side, ranges in deck_holes().items():
        for z0, z1, xi in ranges:
            if z0 < zm < z1:
                if side > 0:
                    xp = min(xp, xi)
                else:
                    xs = max(xs, xi)
    return xs, xp


def flight_deck():
    node = "06_FLIGHT_DECK"
    top = Mat("deck", "flight_deck")
    under = Mat("hull", "flight_deck")
    hx0, hx1, hz0, hz1 = FDC_HOLE
    zs = deck_zs((hz0, hz1))
    for z0, z1 in zip(zs, zs[1:]):
        if z1 - z0 < 1e-3:
            continue
        zm = (z0 + z1) / 2
        (s0, p0), (s1, p1) = deck_span(z0, zm), deck_span(z1, zm)
        pieces = [((s0, p0), (s1, p1))]
        if hz0 < zm < hz1:
            pieces = [((s0, hx0), (s1, hx0)), ((hx1, p0), (hx1, p1))]
        for (a0, b0), (a1, b1) in pieces:
            quad = [(a0, DECK, z0), (b0, DECK, z0), (b1, DECK, z1), (a1, DECK, z1)]
            face(node, top, quad, (0, 1, 0))
            face(node, under, [(x, UNDER, z) for x, _, z in quad], (0, -1, 0))
    # walking surface: stretches short enough that their boxes follow a slanting edge
    cuts = sorted({STERN_Z, BOW_Z, hz0, hz1} | {e for el in ELEVATORS.values() for e in el[:2]})
    for z0, z1 in zip(cuts, cuts[1:]):
        zm = (z0 + z1) / 2
        for za, zb, (xs, xp) in runs(z0, z1, lambda z: deck_span(z, zm), 1.7):
            for a, b in ([(xs, hx0), (hx1, xp)] if hz0 < zm < hz1 else [(xs, xp)]):
                M.collide("flight_deck", (a, UNDER, za), (b, DECK, zb), deck=True)
    for side in (1, -1):   # edge face
        for z0, z1 in zip(zs, zs[1:]):
            zm = (z0 + z1) / 2
            if under_elevator(side, z0, z1):
                continue
            k = 1 if side > 0 else 0
            x0, x1 = deck_span(z0, zm)[k], deck_span(z1, zm)[k]
            face(node, under, [(x0, UNDER, z0), (x1, UNDER, z1), (x1, DECK, z1), (x0, DECK, z0)], (side, 0, 0))
    for z, out in ((STERN_Z, -1), (BOW_Z, 1)):
        xs, xp = edge(-1, z), edge(1, z)
        face(node, under, [(xs, UNDER, z), (xp, UNDER, z), (xp, DECK, z), (xs, DECK, z)], (0, 0, out))
    # the deck's cut ends where an elevator bay begins and ends
    for z0, z1, xi, _ in ELEVATORS.values():
        side = math.copysign(1, xi)
        for z, out in ((z0, 1), (z1, -1)):
            x = edge(side, z)
            face(node, under, [(xi, UNDER - 0.001, z), (x, UNDER - 0.001, z), (x, DECK, z), (xi, DECK, z)], (0, 0, out))
    for a, b, out in (((hx0, hz0), (hx0, hz1), (1, 0, 0)), ((hx1, hz0), (hx1, hz1), (-1, 0, 0)),
                      ((hx0, hz0), (hx1, hz0), (0, 0, 1)), ((hx0, hz1), (hx1, hz1), (0, 0, -1))):
        face(node, under, [(a[0], UNDER - 0.02, a[1]), (b[0], UNDER - 0.02, b[1]), (b[0], DECK, b[1]), (a[0], DECK, a[1])], out)
    guard("19_FITTINGS", Mat("metal"), "fdc_hole", (hx0 - 0.05, hz0), (hx0 - 0.05, hz1), DECK)
    guard("19_FITTINGS", Mat("metal"), "fdc_hole", (hx1 + 0.05, hz0), (hx1 + 0.05, hz1), DECK)
    guard("19_FITTINGS", Mat("metal"), "fdc_hole", (hx0, hz0 - 0.05), (hx1, hz0 - 0.05), DECK)
    elevators()
    deck_gear()


def elevators():
    top = Mat("deck", "elevator")
    side_m = Mat("hull", "elevator")
    for name in ELEVATORS:
        node = "10_ELEVATOR_" + name
        rows = clip_elevator(name)
        s = math.copysign(1, rows[0][1])
        for (z0, i0, o0), (z1, i1, o1) in zip(rows, rows[1:]):
            quad = [(i0, DECK, z0), (o0, DECK, z0), (o1, DECK, z1), (i1, DECK, z1)]
            face(node, top, quad, (0, 1, 0))
            face(node, side_m, [(x, UNDER - 0.3, z) for x, _, z in quad], (0, -1, 0))
            face(node, side_m, [(o0, UNDER - 0.3, z0), (o1, UNDER - 0.3, z1), (o1, DECK, z1), (o0, DECK, z0)],
                 (s, 0, 0))
            slant = abs(o1 - o0)
            n = max(1, int(math.ceil(slant / 1.6)))
            for k in range(n):
                f0, f1, fm = k / n, (k + 1) / n, (k + 0.5) / n
                xo = o0 + (o1 - o0) * fm
                M.collide("elevator", (min(i0, xo), UNDER, z0 + (z1 - z0) * f0),
                          (max(i0, xo), DECK, z0 + (z1 - z0) * f1), deck=True)
        for (z, xi, xo), out in ((rows[0], -1), (rows[-1], 1)):
            face(node, side_m, [(xi, UNDER - 0.3, z), (xo, UNDER - 0.3, z), (xo, DECK, z), (xi, DECK, z)], (0, 0, out))
        # safety stanchions along the outboard edge, and the guide tracks on the hull beside the opening
        for (z0, _, o0), (z1, _, o1) in zip(rows, rows[1:]):
            bar(node, Mat("metal", "elevator"), (o0 + s * 0.5, UNDER - 0.35, z0), (o1 + s * 0.5, UNDER - 0.35, z1), 0.1)
        z0, z1, xi, _ = ELEVATORS[name]
        for z in (z0 + 1.2, z1 - 1.2):
            h = half_at(z, 12.0)
            box("19_FITTINGS", Mat("metal"), (s * h, 5.2, z - 0.35), (s * (h + 0.45), UNDER - 0.3, z + 0.35))
            bar("19_FITTINGS", Mat("metal"), (s * (h + 0.3), 12.0, z), (s * (h + 5.0), UNDER - 0.4, z), 0.25)
        h = half_at(z0 + 2.0, 5.2)
        box("19_FITTINGS", Mat("nonskid"), (s * h, 5.0, z0 + 2.0), (s * (h + 1.0), 5.25, z1 - 2.0))


def deck_gear():
    metal = Mat("metal", "flight_deck")
    for i, (x, z, w) in enumerate(JBDS, 1):
        node = "11_JBD_flush_%d" % i
        m = Mat("ext", "flight_deck", "darkgrey")
        for k in range(4):
            a = x - w / 2 + w * k / 4
            box(node, m, (a + 0.05, DECK, z - 2.3), (a + w / 4 - 0.05, DECK + 0.06, z + 2.3), skip=("-y",))
            for dz in (-1.6, -0.5, 0.6, 1.7):
                box(node, m.at("grey"), (a + 0.25, DECK + 0.06, z + dz), (a + w / 4 - 0.25, DECK + 0.085, z + dz + 0.18),
                    skip=("-y",))
    # arresting wires and their sheave dampers
    (xa, za), (xb, zb) = LANDING
    axis = v3((xb - xa, 0, zb - za))
    axis /= np.linalg.norm(axis)
    across = v3((axis[2], 0, -axis[0]))
    for z in WIRES:
        f = (z - za) / (zb - za)
        c = v3((xa + (xb - xa) * f, DECK, z))
        ends = []
        for s in (-1, 1):
            p = c + across * s * (LANDING_HALF + 2.2)
            p[0] = min(max(p[0], edge(-1, p[2]) + 0.8), edge(1, p[2]) - 0.8)
            ends.append(p)
            box("19_FITTINGS", metal, p - (0.35, 0, 0.35), p + (0.35, 0.14, 0.35), skip=("-y",))
        path = [ends[0] + (0, 0.1, 0)] + [ends[0] + (ends[1] - ends[0]) * t + (0, 0.17, 0) for t in
                                          (0.12, 0.35, 0.65, 0.88)] + [ends[1] + (0, 0.1, 0)]
        tube("19_FITTINGS", Mat("ext", "flight_deck", "black"), path, 0.07, n=4)
        for t in (0.12, 0.3, 0.5, 0.7, 0.88):
            p = ends[0] + (ends[1] - ends[0]) * t
            cyl("19_FITTINGS", Mat("ext", "flight_deck", "black"), p, p + (0, 0.15, 0), 0.09, n=4)
    # catapult shuttles
    for (x0, z0), (x1, z1) in CATAPULTS:
        a, b = v3((x0, DECK, z0)), v3((x1, DECK, z1))
        d = (b - a) / np.linalg.norm(b - a)
        c = a + d * 4.0
        box("19_FITTINGS", metal, c - (0.2, 0, 0.45), c + (0.2, 0.17, 0.45), skip=("-y",))
    # landing aids: the optical landing system to port, the signal officer's platform aft
    z = -78.0
    x = edge(1, z)
    box("19_FITTINGS", Mat("nonskid"), (x, 17.3, z - 4.2), (x + 4.2, 17.55, z + 4.2))
    box("19_FITTINGS", Mat("hull"), (x + 1.8, 17.55, z - 0.3), (x + 2.6, 19.1, z + 0.3))
    box("19_FITTINGS", Mat("ext", "fittings", "darkgrey"), (x + 0.2, 19.1, z - 0.25), (x + 4.2, 20.5, z + 0.25))
    decal("19_FITTINGS", Mat("ext", "fittings", "lights"), (x + 2.2, 19.8, z - 0.25), (0, 0, -1), 1.1, 1.2, lift=0.012)
    for dx in (-1.7, -1.3, -0.9, 0.9, 1.3, 1.7):
        sphere("19_FITTINGS", Mat("extglow", "fittings", "green"), (x + 2.2 + dx, 19.8, z - 0.27), 0.14, n=5, m=3)
    sphere("19_FITTINGS", Mat("extglow", "fittings", "amber"), (x + 2.2, 19.82, z - 0.27), 0.17, n=6, m=4)
    z = -134.0
    x = edge(1, z)
    solid("19_FITTINGS", Mat("nonskid"), "lso", (x, 18.2, z - 3.0), (x + 3.4, 18.45, z + 3.0))
    box("19_FITTINGS", Mat("ext", "fittings", "glass"), (x + 0.5, 18.45, z + 2.5), (x + 3.0, 20.2, z + 2.62))
    box("19_FITTINGS", Mat("hull"), (x + 2.6, 18.45, z - 1.4), (x + 3.2, 19.4, z - 0.4))
    rail("19_FITTINGS", Mat("metal"), [(x + 3.4, 18.45, z - 3), (x + 3.4, 18.45, z + 3)])
    # folding aerials along the forward edges
    for side, zz in ((-1, 64.0), (-1, 70.0), (-1, 132.0), (-1, 141.0), (-1, 150.0), (1, 96.0), (1, 143.0),
                     (-1, -141.0), (1, -142.0)):
        x = edge(side, zz)
        box("19_FITTINGS", Mat("hull"), (x - side * 0.1, 17.6, zz - 0.3), (x + side * 0.8, 18.2, zz + 0.3))
        cyl("19_FITTINGS", Mat("ext", "fittings", "grey"), (x + side * 0.55, 18.2, zz),
            (x + side * 1.5, 26.5, zz), 0.1, n=4, r1=0.04)


def catwalks():
    """The walkway and safety net one step below the deck edge."""
    zs = deck_zs([float(z) for z in range(-160, 166, 8)])
    grate = Mat("nonskid")
    metal = Mat("metal")
    for side in (1, -1):
        for z0, z1 in zip(zs, zs[1:]):
            if z1 - z0 < 0.5 or under_elevator(side, z0, z1):
                continue
            x0, x1 = edge(side, z0), edge(side, z1)
            if abs(x1 - x0) > (z1 - z0) * 1.8:
                continue
            quad = [(x0, 17.2, z0), (x0 + side * 1.4, 17.2, z0), (x1 + side * 1.4, 17.2, z1), (x1, 17.2, z1)]
            face("08_CATWALKS", grate, quad, (0, 1, 0))
            for z, x, way in ((z0, x0, -1), (z1, x1, 1)):
                face("08_CATWALKS", metal, [(x, 17.0, z), (x + side * 1.4, 17.0, z), (x + side * 1.4, 17.2, z),
                                            (x, 17.2, z)], (0, 0, way))
            face("08_CATWALKS", metal, [(x, 17.0, z) for x, _, z in quad], (0, -1, 0))
            face("08_CATWALKS", metal, [(x0, 17.0, z0), (x1, 17.0, z1), (x1, 17.2, z1), (x0, 17.2, z0)], (-side, 0, 0))
            # the strip it hangs by, a finger inboard of the skin so that the two never share a plane
            (a0, a1), (b0, b1) = [(x0 - side * k, x1 - side * k) for k in (0.015, 0.05)]
            face("08_CATWALKS", metal, [(a0, 17.15, z0), (a1, 17.15, z1), (a1, 17.42, z1), (a0, 17.42, z0)], (side, 0, 0))
            face("08_CATWALKS", metal, [(b0, 17.15, z0), (b1, 17.15, z1), (b1, 17.42, z1), (b0, 17.42, z0)], (-side, 0, 0))
            for y, way in ((17.42, 1), (17.15, -1)):
                face("08_CATWALKS", metal, [(a0, y, z0), (a1, y, z1), (b1, y, z1), (b0, y, z0)], (0, way, 0))
            face("08_CATWALKS", metal, [(x0 + side * 1.4, 17.0, z0), (x1 + side * 1.4, 17.0, z1),
                                        (x1 + side * 1.4, 17.2, z1), (x0 + side * 1.4, 17.2, z0)], (side, 0, 0))
            rail("08_CATWALKS", metal, [(x0 + side * 1.38, 17.2, z0), (x1 + side * 1.38, 17.2, z1)], height=1.1,
                 every=2.7)
            # brackets and liferaft canisters hung under it
            if int(abs(z0)) % 3 == 0 and z1 - z0 > 3:
                zm, xm = (z0 + z1) / 2, (x0 + x1) / 2
                bar("08_CATWALKS", metal, (xm - side * 0.2, 16.2, zm), (xm + side * 1.2, 17.0, zm), 0.14)
                if abs(x1 - x0) < 0.5:
                    for dz in (-0.9, 0.9):
                        cyl("08_CATWALKS", Mat("ext", "fittings", "raft"), (xm + side * 1.85, 17.15, zm + dz - 0.75),
                            (xm + side * 1.85, 17.15, zm + dz + 0.75), 0.38, n=8)
                        for end in (-0.55, 0.55):          # its cradle off the walkway's edge
                            bar("08_CATWALKS", metal, (xm + side * 1.36, 17.08, zm + dz + end),
                                (xm + side * 1.85, 16.76, zm + dz + end), 0.1)


def catwalk_colliders():
    for side in (1, -1):
        cuts = sorted({STERN_Z, BOW_Z} | {e for el in ELEVATORS.values() if math.copysign(1, el[2]) == side
                                          for e in el[:2]})
        for z0, z1 in zip(cuts, cuts[1:]):
            if under_elevator(side, z0, z1):
                continue

            def at(z):
                steep = abs(edge(side, min(z + 0.6, BOW_Z)) - edge(side, max(z - 0.6, STERN_Z))) > 2.2
                return None if steep else (edge(side, z),)
            for za, zb, (x,) in runs(z0, z1, at, 1.1):
                M.collide("catwalk", (x - side * 0.3, 16.95, za), (x + side * 1.45, 17.2, zb))
                M.collide("catwalk_rail", (x + side * 1.4, 17.2, za), (x + side * 1.52, 18.3, zb))
    # ladders from the catwalks back up to the flight deck, just clear of the deck's own boxes
    decks = [(lo, hi) for name, lo, hi, _ in M.colliders if "flight_deck" in name or "elevator" in name]
    for side, z in CATWALK_LADDERS:
        reach = max(side * (hi[0] if side > 0 else lo[0]) for lo, hi in decks if hi[2] > z and lo[2] < z + 2.6)
        x = side * (reach + 0.02)
        stairs("08_CATWALKS", "catwalk_ladder", x, x + side * 0.85, z, z + 2.6, 17.2, DECK, Mat("metal"),
               handrail=False)


def platform(node, x, y, z, r, name):
    """Round gun platform with its support and a rail open toward the hull."""
    inward = -math.copysign(1, x)
    pts = [(x + r * math.cos(math.radians(a)), y, z + r * math.sin(math.radians(a))) for a in range(0, 360, 30)]
    face(node, Mat("nonskid"), pts, (0, 1, 0))
    face(node, Mat("hull"), [(px, y - 0.45, pz) for px, _, pz in pts], (0, -1, 0))
    for a, b in zip(pts, pts[1:] + pts[:1]):
        mid = (v3(a) + v3(b)) / 2 - (x, y, z)
        face(node, Mat("hull"), [(a[0], y - 0.45, a[2]), (b[0], y - 0.45, b[2]), b, a], mid)
        if mid[0] * inward < r * 0.5:
            rail(node, Mat("metal"), [a, b], height=0.9, every=2.4)
    root = math.copysign(half_at(min(z, 150.0), y - 0.45), x)       # on the skin there, not inside the ship
    foot = math.copysign(half_at(min(z, 150.0), y - 5.0), x)
    for dz in (-r * 0.6, r * 0.6):
        bar(node, Mat("metal"), (foot, y - 5.0, z + dz), (x, y - 0.45, z + dz), 0.45)
        box(node, Mat("hull"), (root, y - 0.75, z + dz - 0.35), (x, y - 0.45, z + dz + 0.35))
    box(node, Mat("hull"), (root, y - 0.45, z - 1.6), (x - math.copysign(r * 0.8, x), y, z + 1.6),
        mats={"+y": Mat("nonskid")})
    cyl(node, Mat("hull"), (x, y - 0.45, z), (x, y, z), r * 0.35, n=8, caps=(False, False))
    M.collide(name, (x - r * 0.8, y - 0.45, z - r * 0.8), (x + r * 0.8, y, z + r * 0.8), deck=True)
    M.collide(name, (min(root, x), y - 0.45, z - 1.6), (max(root, x), y, z + 1.6), deck=True)


def launcher(node, x, y, z, face_deg, kind):
    """Self-defence missile launchers on their own sponsons (drawn only)."""
    m = yaw(face_deg)
    base = v3((x, y, z))
    grey = Mat("ext", "fittings", "grey")
    cyl(node, grey, base, base + (0, 0.9, 0), 0.9, n=10)
    box(node, grey, base + (-0.45, 0.9, -0.6), base + (0.45, 1.7, 0.6), rot=m, about=base)
    if kind == "sparrow":
        body = (base + (-1.4, 1.6, -1.2), base + (1.4, 3.0, 1.4))
        cells = [(i, j) for i in range(4) for j in range(2)]
        cw, ch = 0.7, 0.7
    else:
        body = (base + (-1.0, 1.6, -1.2), base + (1.0, 3.4, 1.4))
        cells = [(i, j) for i in range(5) for j in range(4)]
        cw, ch = 0.4, 0.45
    turn = m @ pitch(-18)
    box(node, grey, body[0], body[1], rot=turn, about=base + (0, 2.2, 0))
    front = base + (0, 2.2, 0)
    for i, j in cells:
        c = v3((body[0][0] - x + cw * (i + 0.5), body[0][1] - y + ch * (j + 0.5) - 2.2, body[1][2] - z))
        p = front + turn @ c
        face(node, Mat("ext", "fittings", "black"),
             [p + turn @ v3((sx * cw * 0.38, sy * ch * 0.38, 0.02)) for sx, sy in ((-1, -1), (1, -1), (1, 1), (-1, 1))],
             turn @ v3((0, 0, 1)))


def emplacements():
    for key, (x, y, z, facing) in EMPLACEMENTS.items():
        platform("18_EMPTY_EMPLACEMENT_" + key.upper(), x, y, z, 4.4, "emplacement")
    for x, y, z, facing, kind in ((-23.4, 14.2, 101.0, -30, "sparrow"), (23.7, 14.2, -136.0, 140, "sparrow"),
                                  (23.8, 14.2, 100.0, 40, "ram"), (-28.6, 13.8, -143.0, -140, "ram")):
        platform("19_FITTINGS", x, y, z, 2.8, "launcher_sponson")
        launcher("19_FITTINGS", x, y, z, facing, kind)
        M.collide("launcher", (x - 1.2, y, z - 1.2), (x + 1.2, y + 3.0, z + 1.2))
    # anchors at the bow
    for side in (1, -1):
        z, y = 146.5, 9.6
        x = side * half_at(z, y)
        dark = Mat("ext", "fittings", "darkgrey")
        cyl("19_FITTINGS", dark, (x - side * 0.5, y + 0.6, z), (x + side * 0.35, y + 0.6, z), 0.85, n=8)
        bar("19_FITTINGS", dark, (x + side * 0.4, y + 0.6, z), (x + side * 0.55, y - 2.4, z + 0.3), 0.42)
        bar("19_FITTINGS", dark, (x + side * 0.55, y - 2.4, z - 1.4), (x + side * 0.55, y - 2.4, z + 2.0), 0.5)
        for dz in (-1.4, 2.0):
            bar("19_FITTINGS", dark, (x + side * 0.55, y - 2.4, z + dz), (x + side * 0.6, y - 1.2, z + dz), 0.36)
    # doors and scuttles along the hull
    for side in (1, -1):
        holes = openings(side)
        for z in np.arange(-132.0, 100.0, 9.0):
            if any(h0 - 3 < z < h1 + 3 for h0, h1 in holes):
                continue
            if not any(abs(z - rib) < 0.7 for rib in np.arange(-78.0, 60.0, 7.5)):
                skin_decal(side, z, 9.05, "door", 0.9, 2.0)
            if (int(z) % 2 == 0 and z + 4 < 66.0 and not any(h0 - 1.2 < z + 4 < h1 + 1.2 for h0, h1 in holes)
                    and hull_top(side, z + 4.0) >= 13.4):          # below where the skin gives way to the overhang
                skin_decal(side, z + 4.0, 12.6, "vent", 1.6, 1.2)
        for z in np.arange(-120.0, 112.0, 6.5):
            if any(h0 - 1 < z < h1 + 1 for h0, h1 in holes):
                continue
            if not any(math.copysign(1, xi) == side and e0 < z < e1 for e0, e1, xi, _ in ELEVATORS.values()):
                skin_decal(side, z, 5.8, "black", 0.5, 0.35)


def skin_decal(side, z, y, region, w, h):
    """A marking on the hull side, turned to the skin there."""
    dy = (half_at(z, y + 0.4) - half_at(z, y - 0.4)) / 0.8
    dz = (half_at(z + 0.6, y) - half_at(z - 0.6, y)) / 1.2
    decal("14_MARKINGS", Mat("ext", None, region), (side * half_at(z, y), y, z), (side, -dy, -dz), w, h, lift=0.035)


def running_gear():
    metal = Mat("metal", "running_gear")
    bronze = Mat("ext", "running_gear", "orange")
    for n, (x, y, z) in PROPS.items():
        node = "04_SHAFT_propeller_%d" % n
        M.node(node, (x, y, z))
        zr = z + 30.0 if abs(x) > 8 else z + 36.0
        yr = -9.4
        cyl(node, metal, (x, y, z - 0.4), (x * 0.72, yr, zr), 0.42, n=8)
        cyl(node, bronze, (x, y, z - 1.5), (x, y, z - 0.4), 0.15, n=10, r1=0.75)
        cyl(node, bronze, (x, y, z - 0.4), (x, y, z + 0.7), 0.75, n=10)
        for blade in range(5):
            a = 2 * math.pi * blade / 5
            radial = v3((math.cos(a), math.sin(a), 0))
            tang = v3((-math.sin(a), math.cos(a), 0))
            pts = []
            for r, w, skew in ((0.65, 0.55, 0.0), (1.4, 0.95, 0.1), (2.2, 0.95, 0.35), (PROP_R, 0.25, 0.75)):
                c = v3((x, y, z)) + radial * r + tang * skew * 0.5
                pts.append((c - tang * w * 0.62 + (0, 0, -w * 0.42), c + tang * w * 0.62 + (0, 0, w * 0.42)))
            for (a0, a1), (b0, b1) in zip(pts, pts[1:]):
                face(node, bronze, [a0, a1, b1, b0], (0, 0, -1))
                face(node, bronze, [a0 + (0, 0, 0.09), a1 + (0, 0, 0.09), b1 + (0, 0, 0.09), b0 + (0, 0, 0.09)], (0, 0, 1))
        # strut from the hull to the shaft ahead of the screw
        zs_ = z + 3.2
        f = (zs_ - z) / (zr - z)
        hub = v3((x + (x * 0.72 - x) * f, y + (yr - y) * f, zs_))
        top = interp(BOTTOM, zs_) + 0.6
        for dx in (-1.6, 1.6):
            bar("19_FITTINGS", metal, hub, (hub[0] + dx, top, zs_), 0.3)
    for key, (x, z) in RUDDERS.items():
        node = "05_RUDDER_" + key
        M.node(node, (x, -6.5, z))
        top = interp(BOTTOM, z) + 0.4
        outline = [(z + 2.6, -11.0), (z - 3.0, -10.6), (z - 3.4, -3.8), (z + 2.0, top)]
        for s in (-1, 1):
            face(node, Mat("red", "running_gear"), [(x + s * 0.28, y, zz) for zz, y in outline], (s, 0, 0))
        for (za, ya), (zb, yb) in zip(outline, outline[1:] + outline[:1]):
            mid = v3((0, (ya + yb) / 2 + 7.5, (za + zb) / 2 - z))
            face(node, Mat("red", "running_gear"), [(x - 0.28, ya, za), (x + 0.28, ya, za), (x + 0.28, yb, zb),
                                                    (x - 0.28, yb, zb)], mid)
        cyl(node, metal, (x, top - 0.2, z + 0.4), (x, top + 1.2, z + 0.4), 0.35, n=8)


# ------------------------------------------------------------------ hull colliders

def hull_colliders():
    """The physics hull (keel to just under the engine rooms) and the solid bulk around the walkable spaces."""
    M.collide("main_structure", (-20.2, KEEL, -120.0), (20.2, ENGINE - 0.5, 110.0), main=True)
    M.collide("hull", (-20.2, ENGINE - 0.5, ENGINE_Z[1]), (20.2, SECOND - 0.5, 110.0))
    for x, y0, z0, z1 in ((15.8, -3.0, -164.0, -152.0), (17.8, -6.4, -152.0, -140.0), (19.8, -9.8, -140.0, -120.0),
                          (13.0, KEEL, 110.0, 126.0), (8.0, KEEL, 126.0, 140.0), (3.8, KEEL, 140.0, 150.0),
                          (1.6, -0.8, 150.0, 155.0)):
        M.collide("hull", (-x, y0, z0), (x, SECOND - 0.5, z1))
    # between the second deck and the hangar floor, outside the second deck rooms
    top = HANGAR - SLAB
    for x, z0, z1 in ((19.0, -164.0, -150.0), (20.8, -150.0, ENGINE_Z[0]), (20.8, 84.4, 90.0),
                      (17.0, 90.0, 110.0), (12.5, 110.0, 130.0), (6.5, 130.0, 148.0), (2.5, 148.0, 156.0)):
        M.collide("hull", (-x, SECOND - 0.5, z0), (x, top, z1))
    for s in (1, -1):
        M.collide("hull", (s * 18.2, SECOND - 0.5, SECOND_Z[0]), (s * 21.2, top, 84.4))
        M.collide("hull", (s * 18.0, ENGINE - 0.5, ENGINE_Z[0]), (s * 21.0, HANGAR, ENGINE_Z[1]))
    # beside the hangar, outboard of its bulkheads
    for s in (1, -1):
        z = HANGAR_Z[0]
        for h0, h1 in openings(s) + [(HANGAR_Z[1], HANGAR_Z[1])]:
            if h0 - z > 0.1:
                M.collide("hull_side", (s * HANGAR_X, HANGAR, z), (s * 21.4, OVERHEAD, h0))
            if h1 > h0:
                M.collide("hull_side", (s * HANGAR_X, OPEN_TOP, h0), (s * 21.4, OVERHEAD, h1))
            z = h1
    # above the gallery deck level: the whole beam beyond the gallery rooms, only the sides abreast of them
    for z0, z1, inner in ((-163.5, GALLERY_Z[0], 0.0), (GALLERY_Z[0], -54.6, 18.65), (-54.6, -46.6, 31.45),
                          (-46.6, GALLERY_Z[1], 18.65), (GALLERY_Z[1], 163.0, 0.0)):
        for side in (1, -1):
            inner_ = 18.65 if side > 0 and inner > 20 else inner
            def at(z, side=side):
                return (side * min(half_at(min(z, 163.0), OPEN_TOP), abs(edge(side, z)) - 0.2),)
            for za, zb, (x,) in runs(z0, z1, at, 3.0, 2.0):
                if abs(x) - 1.6 > inner_ + 0.1:
                    M.collide("hull_upper", (side * inner_, GALLERY, za), (x - side * 1.6, UNDER, zb))


# ------------------------------------------------------------------ island

def level_walls(i):
    """Walls of island level i: windows per face as (u0, u1, y0, y1), doors likewise."""
    x0, x1, z0, z1 = LEVELS[i]
    f = FLOORS[i]
    c = (FLOORS + (ROOF,))[i + 1]
    plate = "bridge" if i >= 3 else "island"
    node = ("13_BRIDGE_level_%d" % (i - 1)) if i >= 2 else "12_ISLAND_base"
    out_m = Mat("hull", plate)
    in_m = Mat("wall")
    inner = "interior_island"

    def band(u0, u1, w, sill, head, margin=0.7):
        n = max(1, int((u1 - u0 - 2 * margin) / w))
        step = (u1 - u0 - 2 * margin) / n
        return [(u0 + margin + step * k + 0.09, u0 + margin + step * (k + 1) - 0.09, f + sill, f + head)
                for k in range(n)]

    win = {"inboard": [], "outboard": [], "fwd": [], "aft": []}
    doors = {"inboard": [], "outboard": [], "fwd": [], "aft": []}
    if i == 0:
        doors["inboard"] = [(-46.2, -44.6, f, f + 2.25)]
        win["inboard"] = [(-43.4, -42.4, f + 1.3, f + 2.1)]
    elif i == 1:
        win["inboard"] = band(-52.0, z1, 1.8, 1.4, 2.2)
    elif i == 2:
        win["inboard"] = band(-58.0, z1, 1.5, 1.15, 2.35)
        win["fwd"] = band(x0, x1, 1.5, 1.15, 2.35)
    elif i == 3:
        win["inboard"] = band(-60.0, z1, 1.45, 0.95, 2.65, 0.35)
        win["fwd"] = band(x0, x1, 1.45, 0.95, 2.65, 0.35)
        win["outboard"] = band(-50.0, z1, 1.45, 1.1, 2.5, 0.35)
    else:
        win["inboard"] = band(-56.0, z1, 1.6, 0.85, 2.75, 0.3)
        win["fwd"] = band(x0, x1, 1.6, 0.85, 2.75, 0.3)
        win["aft"] = band(x1 - 7.0, x1, 1.6, 0.85, 2.75, 0.3)
        doors["inboard"] = [(-60.2, -58.8, f, f + 2.25)]
    spec = (("inboard", "x", x1 - 0.12, z0, z1, 1), ("outboard", "x", x0 + 0.12, z0, z1, -1),
            ("fwd", "z", z1 - 0.12, x0, x1, 1), ("aft", "z", z0 + 0.12, x0, x1, -1))
    for key, axis, at, u0, u1, sign in spec:
        holes = win[key] + doors[key]
        # outer skin
        wall(node, "island_wall", axis, at, u0, u1, f - (SLAB if i else 0), c - (0.27 if i == 4 else 0), thick=0.24,
             holes=holes,
             mat=out_m if sign > 0 else None, mat2=out_m if sign < 0 else None, blocks=doors[key], jamb=out_m)
        # the lining, just inside it
        lining = at - sign * 0.122
        for a, cc, b, d in cut((u0 + 0.24, f), (u1 - 0.24, c - SLAB), holes):
            def pt(u, y):
                return (lining, y, u) if axis == "x" else (u, y, lining)
            n_ = v3((1, 0, 0) if axis == "x" else (0, 0, 1)) * -sign
            face(inner, in_m, [pt(a, cc), pt(b, cc), pt(b, d), pt(a, d)], n_)
        # window frames
        for a, b, cc, d in win[key]:
            for u0_, u1_ in ((a - 0.07, a + 0.012), (b - 0.012, b + 0.07)):
                lo = (at - 0.16, cc, u0_) if axis == "x" else (u0_, cc, at - 0.16)
                hi = (at + 0.16, d, u1_) if axis == "x" else (u1_, d, at + 0.16)
                box(node, Mat("ext", plate, "darkgrey"), lo, hi)
            lo = (at - 0.18, cc - 0.1, a + 0.012) if axis == "x" else (a + 0.012, cc - 0.1, at - 0.18)
            hi = (at + 0.18, cc + 0.012, b - 0.012) if axis == "x" else (b - 0.012, cc + 0.012, at + 0.18)
            box(node, Mat("ext", plate, "darkgrey"), lo, hi)
        for a, b, cc, d in doors[key]:
            hinge = (at, f, b) if axis == "x" else (b, f, at)
            lo = (at + sign * 0.16, f + 0.05, b) if axis == "x" else (b, f + 0.05, at + sign * 0.16)
            hi = (at + sign * 0.26, d - 0.05, b + 1.3) if axis == "x" else (b + 1.3, d - 0.05, at + sign * 0.26)
            box(node, Mat("ext", plate, "grey"), lo, hi)
    # outer ledges where a level overhangs the one below
    if i:
        px0, px1, pz0, pz1 = LEVELS[i - 1]
        for u0, v0, u1, v1 in cut((x0, z0), (x1, z1), [(px0, px1, pz0, pz1)]):
            face(node, out_m, [(u0, f - SLAB, v0), (u1, f - SLAB, v0), (u1, f - SLAB, v1), (u0, f - SLAB, v1)], (0, -1, 0))
        for u0, v0, u1, v1 in cut((px0, pz0), (px1, pz1), [(x0, x1, z0, z1)]):
            face(node, Mat("nonskid", plate), [(u0, f, v0), (u1, f, v0), (u1, f, v1), (u0, f, v1)], (0, 1, 0))
        # the ceiling of the room below, open over the stair
        for u0, v0, u1, v1 in cut((px0 + 0.24, pz0 + 0.24), (px1 - 0.24, pz1 - 0.24), [stair_hole(i)[0]]):
            face(inner, Mat("dark"), [(u0, f - SLAB, v0), (u1, f - SLAB, v0), (u1, f - SLAB, v1), (u0, f - SLAB, v1)],
                 (0, -1, 0))


def stair_hole(i):
    """(opening (x0, x1, z0, z1) in the floor of level i, z of its railed end, lane)."""
    lane = LANE_A if i % 2 else LANE_B
    run = (STAIR_Z[1] - STAIR_Z[0]) / 9
    if i % 2:   # flight up from below ran forward
        return (lane[0], lane[1], STAIR_Z[0] + run, STAIR_Z[1]), STAIR_Z[0] + run, lane
    return (lane[0], lane[1], STAIR_Z[0], STAIR_Z[1] - run), STAIR_Z[1] - run, lane


def island_floors():
    inner = "interior_island"
    for i in range(1, 5):
        x0, x1, z0, z1 = LEVELS[i]
        hole, closed, lane = stair_hole(i)
        floor(inner, Mat("tile"), "island_floor", x0 + 0.24, x1 - 0.24, z0 + 0.24, z1 - 0.24, FLOORS[i], holes=[hole],
              edge=Mat("dark"))
        for x in lane:
            guard(inner, Mat("steel"), "island_rail", (x, hole[2]), (x, hole[3]), FLOORS[i])
        guard(inner, Mat("steel"), "island_rail", (lane[0], closed), (lane[1], closed), FLOORS[i])
    for i in range(4):
        lane = LANE_A if i % 2 == 0 else LANE_B
        a, b = (STAIR_Z[0], STAIR_Z[1]) if i % 2 == 0 else (STAIR_Z[1], STAIR_Z[0])
        stairs(inner, "island_stair", lane[0] + 0.06, lane[1] - 0.06, a, b, FLOORS[i], FLOORS[i + 1], Mat("steel"))
    x0, x1, z0, z1 = LEVELS[4]
    face(inner, Mat("dark"), [(x0, ROOF - SLAB, z0), (x1, ROOF - SLAB, z0), (x1, ROOF - SLAB, z1), (x0, ROOF - SLAB, z1)],
         (0, -1, 0))
    solid("13_BRIDGE_level_3", Mat("nonskid", "bridge"), "island_roof", (x0, ROOF - 0.28, z0), (x1, ROOF, z1), deck=True,
          skip=("-y",))
    rail("13_BRIDGE_level_3", Mat("metal", "bridge"), [(x0 + 0.1, ROOF, z0 + 0.1), (x1 - 0.1, ROOF, z0 + 0.1),
                                                       (x1 - 0.1, ROOF, z1 - 0.1), (x0 + 0.1, ROOF, z1 - 0.1),
                                                       (x0 + 0.1, ROOF, z0 + 0.1)])
    # eaves over the bridge and pri-fly windows
    for i in (3, 4):
        x0, x1, z0, z1 = LEVELS[i]
        y = (FLOORS + (ROOF,))[i + 1] - 0.32
        node = "13_BRIDGE_level_%d" % (i - 1)
        box(node, Mat("hull", "bridge"), (x1 - 0.05, y, z0 + 8), (x1 + 0.55, y + 0.14, z1 + 0.55))
        box(node, Mat("hull", "bridge"), (x0, y, z1 - 0.05), (x1 + 0.55, y + 0.14, z1 + 0.55))


def balcony(y, z0, z1, x0, x1, name):
    solid("17_ISLAND_communications", Mat("nonskid"), name, (x0, y - 0.22, z0), (x1, y, z1), deck=True)
    outer = x1 if x1 > -30 else x0
    other = x0 if outer == x1 else x1
    pts = [(other, y, z0 + 0.05), (outer, y, z0 + 0.05), (outer, y, z1 - 0.05), (other, y, z1 - 0.05)]
    pts = [(p[0] - math.copysign(0.05, p[0] - (x0 + x1) / 2), p[1], p[2]) for p in pts]
    rail("17_ISLAND_communications", Mat("metal"), pts)
    for a, b in zip(pts, pts[1:]):
        M.collide(name + "_rail", (min(a[0], b[0]) - 0.04, y, min(a[2], b[2]) - 0.04),
                  (max(a[0], b[0]) + 0.04, y + 1.1, max(a[2], b[2]) + 0.04))
    for z in np.arange(z0 + 0.6, z1, 3.0):
        bar("17_ISLAND_communications", Mat("metal"), (other, y - 1.4, z), (outer, y - 0.22, z), 0.14)


def island_exterior():
    for i in range(5):
        level_walls(i)
    island_floors()
    # vulture's row outside pri-fly, and walkways round the other levels
    balcony(FLOORS[4], -66.5, -56.5, -22.2, -20.2, "vultures_row")
    balcony(FLOORS[2], -67.0, -59.0, -23.95, -22.4, "flag_walk")
    for y, z0, z1 in ((FLOORS[3], -66.0, -50.0), (FLOORS[2], -60.0, -44.0)):
        balcony(y, z0, z1, -38.6, -36.65 if y == FLOORS[3] else -36.45, "outboard_walk")
    # numbers, windows of the lower levels, vents
    for x, out in ((-24.4, 1), (-36.4, -1)):
        decal("14_MARKINGS", Mat("ext", None, "number"), (x + out * 0.01, 22.7, -62.0), (out, 0, 0), 4.8, 3.6,
              lift=0.05)                                       # clear of the walkway brackets above it
    decal("14_MARKINGS", Mat("ext", None, "flag"), (-23.8, 27.4, -64.0), (1, 0, 0), 2.6, 1.5, lift=0.04)
    for z in (-66.0, -55.0, -49.0):
        decal("14_MARKINGS", Mat("ext", None, "vent"), (-24.4, 20.9, z), (1, 0, 0), 1.5, 1.5, lift=0.05)
    for z in np.arange(-66.0, -40.0, 5.2):
        if not -65.8 < z < -58.2:                            # the number is painted there
            decal("14_MARKINGS", Mat("ext", None, "glass"), (-36.4, 24.3, z), (-1, 0, 0), 1.0, 0.7, lift=0.05)
    for y, z0 in ((20.4, -66.0), (23.8, -58.4), (27.6, -66.0)):               # the middle run stops short of the number
        cyl("17_ISLAND_communications", Mat("ext", "fittings", "grey"), (-36.56, y, z0), (-36.56, y, -43.0), 0.16, n=6)
    # liferaft canisters on the inboard face
    for z in np.arange(-56.0, -48.0, 1.7):
        cyl("17_ISLAND_communications", Mat("ext", "fittings", "raft"), (-24.07, 22.2, z), (-24.07, 22.2, z + 1.35), 0.34, n=8)
    mast()
    aft_mast()


def mast():
    node = "15_MAIN_MAST"
    grey = Mat("ext", "fittings", "grey")
    hull_m = Mat("hull")
    # signal bridge house and platforms on the island roof
    solid(node, hull_m, "mast_house", (-34.8, ROOF, -58.0), (-26.0, ROOF + 2.6, -46.5), skip=("-y",))
    solid(node, Mat("nonskid"), "mast_platform", (-35.6, ROOF + 2.6, -59.0), (-25.0, ROOF + 2.85, -45.6), deck=True)
    rail(node, Mat("metal"), [(-35.5, ROOF + 2.85, -58.9), (-25.1, ROOF + 2.85, -58.9), (-25.1, ROOF + 2.85, -45.7),
                              (-35.5, ROOF + 2.85, -45.7), (-35.5, ROOF + 2.85, -58.9)])
    base = ROOF + 2.85
    top = v3((-30.4, 58.5, -52.0))
    cyl(node, hull_m, (-30.4, base, -51.0), top, 0.75, n=10, r1=0.42)
    for x, z in ((-33.2, -55.6), (-27.6, -55.6)):
        cyl(node, hull_m, (x, base, z), (-30.4, 51.0, -51.8), 0.38, n=8, r1=0.28)
    M.collide("mast", (-31.2, base, -52.8), (-29.6, 59.0, -50.2))
    for y, w, d in ((44.0, 7.8, 2.8), (49.0, 6.2, 2.4), (54.2, 4.4, 1.8)):
        box(node, hull_m, (-30.4 - w / 2, y, -51.6 - d / 2), (-30.4 + w / 2, y + 0.22, -51.6 + d / 2))
        rail(node, Mat("metal"), [(-30.4 - w / 2, y + 0.22, -51.6 + d / 2), (-30.4 + w / 2, y + 0.22, -51.6 + d / 2)],
             height=0.8, every=1.6, mid=False)
        bar(node, Mat("metal"), (-30.4 - w / 2 - 2.0, y + 0.1, -51.6), (-30.4 + w / 2 + 2.0, y + 0.1, -51.6), 0.18)
        for dx in (-w / 2 - 1.8, -w / 2 - 0.7, w / 2 + 0.7, w / 2 + 1.8):
            cyl(node, grey, (-30.4 + dx, y + 0.2, -51.6), (-30.4 + dx, y + 1.6, -51.6), 0.07, n=4)
        for dx in (-w / 2 + 0.5, w / 2 - 0.5):
            box(node, grey, (-30.4 + dx - 0.3, y + 0.22, -51.4), (-30.4 + dx + 0.3, y + 0.9, -50.9))
    # TACAN dome, wind sensors and the whip at the truck
    cyl(node, grey, top, top + (0, 1.2, 0), 0.85, n=12)
    sphere(node, Mat("ext", "fittings", "radome"), top + (0, 1.2, 0), 0.85, n=12, m=4, low=0)
    cyl(node, grey, top + (0, 2.0, 0), top + (0, 6.6, 0), 0.09, n=4, r1=0.04)
    bar(node, grey, top + (-1.6, 2.6, 0), top + (1.6, 2.6, 0), 0.1)
    # radomes
    for c, r in (((-27.4, 41.2, -47.6), 1.5), ((-33.0, 41.0, -47.8), 1.25), ((-30.2, 46.0, -49.2), 0.95),
                 ((-34.4, 38.2, -43.6), 1.05), ((-24.8, 38.0, -62.4), 1.05)):
        cyl(node, grey, (c[0], min(base, c[1] - r) - (0 if c[1] > base + 1 else 1.0), c[2]), (c[0], c[1] - r * 0.6, c[2]),
            r * 0.45, n=8)
        sphere(node, Mat("ext", "fittings", "radome"), c, r, n=12, m=7, low=-55)
    # three-dimensional search antenna on its pedestal, aft on the roof
    node = "16_RADAR_1"
    c = v3((-30.4, 43.6, -61.8))
    solid("17_ISLAND_communications", hull_m, "radar_pedestal", (-32.2, ROOF, -63.6), (-28.6, 40.6, -60.0), skip=("-y",))
    cyl(node, grey, (-30.4, 40.6, -61.8), (-30.4, 41.6, -61.8), 0.9, n=10)
    turn = yaw(35) @ pitch(-14)
    box(node, Mat("ext", "fittings", "array"), c + (-2.5, -2.4, -0.22), c + (2.5, 2.4, 0.22), rot=turn, about=c)
    bar(node, grey, (-30.4, 41.4, -61.8), c + turn @ v3((0, -0.5, -0.5)), 0.5)
    # small fire-control and navigation antennas
    for x, y, z in ((-26.2, ROOF + 3.6, -57.0), (-34.2, ROOF + 3.6, -57.0), (-25.6, 37.2, -42.2)):
        cyl(node, grey, (x, y - 0.75, z), (x, y, z), 0.22, n=6, caps=(False, True))
        box(node, grey, (x - 1.15, y, z - 0.16), (x + 1.15, y + 0.34, z + 0.16))


def aft_mast():
    """The separate lattice tower abaft the island, carrying the long-range air search antenna."""
    node = "16_RADAR_2"
    grey = Mat("ext", "fittings", "grey")
    cx, cz = -31.0, -76.0
    legs = []
    for dx, dz in ((-2.1, -2.1), (2.1, -2.1), (2.1, 2.1), (-2.1, 2.1)):
        legs.append((v3((cx + dx, DECK, cz + dz)), v3((cx + dx * 0.45, 36.0, cz + dz * 0.45))))
        cyl(node, grey, legs[-1][0], legs[-1][1], 0.22, n=6)
        M.collide("aft_mast", (cx + dx - 0.25, DECK, cz + dz - 0.25), (cx + dx + 0.25, 23.0, cz + dz + 0.25))
    for k in range(5):
        f0, f1 = k / 5, (k + 1) / 5
        for i in range(4):
            a0, a1 = legs[i]
            b0, b1 = legs[(i + 1) % 4]
            bar(node, grey, a0 + (a1 - a0) * f1, b0 + (b1 - b0) * f1, 0.13)
            bar(node, grey, a0 + (a1 - a0) * f0, b0 + (b1 - b0) * f1, 0.1)
    box(node, Mat("nonskid"), (cx - 2.2, 36.0, cz - 2.2), (cx + 2.2, 36.25, cz + 2.2))
    rail(node, Mat("metal"), [(cx - 2.2, 36.25, cz - 2.2), (cx + 2.2, 36.25, cz - 2.2), (cx + 2.2, 36.25, cz + 2.2),
                              (cx - 2.2, 36.25, cz + 2.2), (cx - 2.2, 36.25, cz - 2.2)], height=0.9)
    cyl(node, grey, (cx, 36.25, cz), (cx, 38.4, cz), 0.55, n=10)
    c = v3((cx, 41.0, cz))
    turn = yaw(-30)
    # curved mesh reflector in five facets, with its feed boom
    pts = []
    for k in range(6):
        u = -4.0 + 8.0 * k / 5
        pts.append(v3((u, 0, 0.09 * u * u - 0.7)))
    for a, b in zip(pts, pts[1:]):
        quad = [c + turn @ (a + (0, -2.0, 0)), c + turn @ (b + (0, -2.0, 0)), c + turn @ (b + (0, 2.0, 0)),
                c + turn @ (a + (0, 2.0, 0))]
        for out in ((0, 0, 1), (0, 0, -1)):
            face(node, Mat("ext", "fittings", "mesh"), quad, turn @ v3(out))
    bar(node, grey, (cx, 38.4, cz), c + turn @ v3((0, -0.4, -0.8)), 0.4)
    bar(node, grey, c + turn @ v3((0, -2.2, -0.4)), c + turn @ v3((0, -1.2, 2.4)), 0.16)
    box(node, grey, c + (-0.35, -1.45, 2.0), c + (0.35, -0.9, 2.7), rot=turn, about=c)
    # boat and aircraft crane beside it
    node = "19_FITTINGS"
    cyl(node, Mat("ext", "fittings", "yellow"), (-34.4, DECK, -72.0), (-34.4, 22.6, -72.0), 0.55, n=8)
    bar(node, Mat("ext", "fittings", "yellow"), (-34.4, 22.4, -72.0), (-34.4, 25.4, -81.5), 0.42)
    M.collide("crane", (-35.0, DECK, -72.6), (-33.8, 22.8, -71.4))


# ------------------------------------------------------------------ data nodes

def hit_boxes():
    def hit(name, lo, hi, system, unit, health, rha=None, parent=None):
        meta = {"system": system, "unit": unit, "health": health}
        if rha is not None:
            meta["rha"] = rha
        M.hits.append((name, v3(lo), v3(hi), meta, parent))

    bays = [(-140, -120, 9.0, -6.4), (-118, -88, 12.5, -9.0), (-86, -50, 14.0, -9.0), (-48, -10, 14.0, -9.0),
            (-8, 32, 14.0, -9.0), (34, 74, 14.0, -9.0), (76, 112, 12.5, -9.0), (114, 138, 5.5, -9.0)]
    for i, (z0, z1, w, y0) in enumerate(bays, 1):
        for side, s in (("left", 1), ("right", -1)):
            lo, hi = (1.0, y0, z0), (w, -1.8, z1)
            if s < 0:
                lo, hi = (-w, y0, z0), (-1.0, -1.8, z1)
            hit("hit_comp_b%d_%s" % (i, side), lo, hi, "compartment", "b%d_%s" % (i, side), 700.0)
    for side, s in (("left", 1), ("right", -1)):
        for tag, z0, z1, w in (("mmr1", -118, -94, 12.0), ("mmr2", -92, -68, 13.0)):
            hit("hit_eng_%s_%s" % (tag, side), (min(1.5 * s, w * s), -9.0, z0), (max(1.5 * s, w * s), -2.0, z1),
                "engine", "%s_%s" % (tag, side), 800.0, 63.0)
        hit("hit_eng_reactor_%s" % side, (min(1.5 * s, 11 * s), -9.0, -62), (max(1.5 * s, 11 * s), -1.0, -14),
            "engine", "reactor_%s" % side, 1000.0, 100.0)
        hit("hit_fuel_jp5_%s" % side, (min(2 * s, 12 * s), -9.0, 36), (max(2 * s, 12 * s), -3.0, 72), "fuel",
            "jp5_%s" % side, 600.0)
    hit("hit_ammo_fwd", (-8, -9, 78), (8, -3, 108), "ammo", "fwd", 800.0, 100.0)
    hit("hit_ammo_aft", (-7, -6.4, -138), (7, -2.5, -121), "ammo", "aft", 800.0, 100.0)
    hit("hit_fuel_hangar", (-15, HANGAR + 0.2, -12), (15, 15.0, 60), "fuel", "hangar", 400.0)
    for n, unit in ((1, "left_outer"), (2, "left_inner"), (3, "right_inner"), (4, "right_outer")):
        x, y, z = PROPS[n]
        hit("hit_prop_%s" % unit, (x - PROP_R, y - PROP_R, z - 1.5), (x + PROP_R, y + PROP_R, z + 1.5), "propeller",
            unit, 500.0, parent="04_SHAFT_propeller_%d" % n)
    for key, unit in (("P", "left"), ("S", "right")):
        x, z = RUDDERS[key]
        hit("hit_rudder_%s" % unit, (x - 0.8, -10.9, z - 3.3), (x + 0.8, -3.8, z + 2.5), "rudder", unit, 500.0,
            parent="05_RUDDER_" + key)
    hit("hit_opt_bridge", (-35.8, FLOORS[3] + 0.3, -52.0), (-23.4, FLOORS[4] + 3.0, -41.0), "optics", "bridge", 300.0,
        parent="13_BRIDGE_level_2")
    hit("hit_opt_mast", (-35.0, ROOF + 3.0, -56.0), (-25.8, 61.0, -49.0), "optics", "mast", 300.0, parent="15_MAIN_MAST")


def sockets():
    def add(name, role, pos, interface=None, deg=0.0, scale=1.0, meta=None):
        a = math.radians(deg) / 2
        extras = {"combinedassaultRole": role, "gemrenderHidden": True}
        if interface:
            extras["combinedassaultInterface"] = interface
        if meta:
            extras["combinedassault"] = meta
        M.sockets.append((name, tuple(map(float, pos)), (0.0, math.sin(a), 0.0, math.cos(a)), scale, extras))

    for seat, (eye, deg, off) in SEATS.items():
        add("socket_seat_" + seat, "seat", eye, seat, deg)
        add("socket_view_" + seat, "view", eye, seat, deg)
        add("socket_dismount_" + seat, "dismount", off, seat)
    for key, (x, y, z, deg) in EMPLACEMENTS.items():
        add("socket_point_emplacement_" + key, "mount_point", (x, y, z), "emplacement_" + key, deg)
    add("socket_camera", "camera", (0.0, 40.0, 0.0))
    add("socket_camera_zoomed", "camera_zoomed", (0.0, 45.0, -20.0))
    add("socket_center_of_mass", "center_of_mass", (0.0, 2.2, 1.5))
    add("socket_pivot", "pivot", (0.0, 0.0, 0.0))
    for n, pos in PROPS.items():
        add("socket_propeller_%d" % (n - 1), "propeller", pos, scale=PROP_R, meta={"index": n - 1})


def build():
    import model_nimitz_interior as interior
    hull()
    flight_deck()
    catwalks()
    catwalk_colliders()
    emplacements()
    running_gear()
    hull_colliders()
    island_exterior()
    interior.build()
    hit_boxes()
    sockets()
    mount_decals()
    return M

#!/usr/bin/env python3
"""Check a pack glTF the way the game loads it (ModelRig, ConvexHull, GemRender materials). No Blender needed.

    python3 tools/blender/ca_validate.py <model.glb|.gltf> [...]      exit 1 on any error

Pack root = the folder above assets/<ns>/models/. Also imported by the Blender add-on (vocabularies, post-export check).
"""
import base64
import json
import math
import os
import re
import struct
import sys

try:
    from . import jsonedit
except ImportError:  # plain module: jsonedit lives in tools/
    sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    import jsonedit

# Must equal the game's vocabularies; test_combinedassault_tools.py parses the Java sources and compares.
# ComponentKind names but crew, generic.
SYSTEMS = ["hull", "engine", "track", "wheel", "turret", "barrel", "fuel", "ammo", "optics", "rotor",
           "tail_rotor", "wing", "propeller", "rudder", "compartment", "ballast", "sensor"]
# NodeRole SOCKET kind.
SOCKET_FIELDS = ["seat", "dismount", "view", "sight", "sight_lens", "bolt", "eject", "era", "slat", "mount_point", "hitch", "towable",
                 "axle", "exhaust", "vortex", "smoke", "afterburner", "camera", "camera_zoomed", "light", "cargo_bay", "cargo_fill",
                 "center_of_mass", "pivot", "track", "propeller", "station", "hand", "foot", "belt"]
# Socket fields with no interface (MountDefaults `none`).
UNTARGETED = {"towable", "axle", "camera", "camera_zoomed", "exhaust", "vortex", "smoke", "afterburner", "light",
              "cargo_bay", "cargo_fill", "center_of_mass", "pivot", "propeller"}
# Sockets whose mesh is drawn (PiP lens: texture without UV, shown).
DRAWN_SOCKETS = {"sight_lens"}
FRAME_ROLES = {"body", "part", "pitch"}
SHAPE_ROLES = {"collider", "hit", "hit_surface"}
ROLES = FRAME_ROLES | SHAPE_ROLES | set(SOCKET_FIELDS)
# ModelDataManager.KIT_ROLES.
KIT_ROLES = {"seat", "view", "bolt", "eject", "sight", "sight_lens", "hit", "hit_surface", "hand", "belt"}
HANDS = ("right", "left")
# KitBelts: 0 feed, 1 box mouth.
BELT_INDICES = [0, 1]
# HardwareKits.STATION_KEYS.
STATION_KEYS = {"pose", "dismount_offset", "protect_passenger", "passenger_can_use_item", "crew_roles", "rot_info",
                "bolts", "ejects", "ammo_capacity", "firing_mode", "operator_on_weapon_unit", "lock_sensor_type",
                "optical_sight_type", "with_stabilizer", "with_focus_locker", "with_thermal_imager", "with_night_vision",
                "with_ir", "loading", "zoom_min", "zoom_max", "crosshair_style", "handling", "optic", "rangefinder"}
KIT_INSTALL_TICKS = 100
# ModelRig.COLLIDER_KEYS.
COLLIDER_KEYS = {"main", "deck", "solid", "world", "name", "hit", "dig", "boxes", "ladder"}
# ModelDataManager.HIT_KEYS (untagged, frame, hit, hit_surface nodes); FRAME_KEYS on frames too.
HIT_KEYS = {"system", "side", "unit", "spin", "health", "rha", "swept", "skip", "index", "road_wheel"}
FRAME_KEYS = {"x_rot_min", "x_rot_max", "y_rot_min", "y_rot_max", "follows_clips"}
SPINS = ("cw", "ccw")
# VehicleLight.KEYS; Kind -> (color, range, intensity, inner, outer).
LIGHT_KEYS = {"kind", "color", "range", "intensity", "inner", "outer", "shadow", "cookie", "index"}
LIGHT_KINDS = {"head": (0xFFF1D8, 40.0, 300.0, 12.0, 32.0), "search": (0xEEF4FF, 96.0, 4000.0, 2.5, 6.0),
               "high": (0xFFF6E8, 90.0, 900.0, 6.0, 18.0), "nav": (0xFFFFFF, 24.0, 40.0, 40.0, 80.0),
               "taxi": (0xFFF6E8, 60.0, 1200.0, 10.0, 28.0), "brake": (0xFF1A10, 12.0, 60.0, 30.0, 70.0),
               "reverse": (0xFFFFFF, 14.0, 120.0, 25.0, 60.0)}
# SurfaceMaterial tokens (`_ . space` delimited); untagged = steel.
SURFACES = {"rubber": "rubber", "glass": "glass", "soft": "soft|fabric|cloth|canvas"}
# ModelDataManager.PLATE: `armor:<id>` last token (Blender `.001` ignored).
PLATE = re.compile(r"(?:^|[\s_.])armor:([A-Za-z0-9_]+)(?:\.\d+)?$")
PLATE_ID = re.compile(r"^[A-Za-z0-9_]*$")
# `armor_<mm>`: no longer read.
LEGACY_ARMOR = re.compile(r"(?i)armou?r[_ ]?(\d+(?:\.\d+)?)")
# GltfImporter.TEXTURE_SLOT.
TEXTURE_SLOT = "textureSlot"
ROLE = "combinedassaultRole"
INTERFACE = "combinedassaultInterface"
META = "combinedassault"
HIDDEN = "gemrenderHidden"
RESOURCE = "resourceLocation"
# GltfMaterial.CUTOUTS: other cutoffs snap to the nearest.
CUTOUTS = (0.0, 0.1, 0.5)
# Clip name == part id, or <part id>.<anything>: the game scrubs it by that part's progress.
CLIP_NAME = re.compile(r"^[a-z0-9_]+(\.[A-Za-z0-9_.]+)?$")
# ConvexHull.EPS / WELD, blocks.
EPS = 1.0e-4
MAPS = ("normalTexture", "occlusionTexture", "emissiveTexture")
VARIANTS = ("_damaged", "_wrecked", "_paint")
PNG = b"\x89PNG\r\n\x1a\n"
COMPONENTS = {5120: "b", 5121: "B", 5122: "h", 5123: "H", 5125: "I", 5126: "f"}
WIDTH = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}


GLB_MAGIC = 0x46546C67


def read_container(path):
    """(json, BIN chunk or None) of a .gltf or .glb."""
    with open(path, "rb") as source:
        data = source.read()
    if len(data) < 12 or struct.unpack_from("<I", data, 0)[0] != GLB_MAGIC:
        return json.loads(data.decode("utf-8")), None
    length, kind = struct.unpack_from("<II", data, 12)
    if kind != 0x4E4F534A:
        raise ValueError("GLB: first chunk is not JSON")
    document = json.loads(data[20:20 + length].decode("utf-8"))
    at = 20 + length
    if at + 8 <= len(data):
        size, kind = struct.unpack_from("<II", data, at)
        if kind == 0x004E4942:
            return document, data[at + 8:at + 8 + size]
    return document, None


def write_glb(path, document, binary):
    """GLB with `binary` as the BIN chunk; buffer 0 carries no uri / extras."""
    for key in ("uri", "extras"):
        document["buffers"][0].pop(key, None)
    document["buffers"][0]["byteLength"] = len(binary)
    text = json.dumps(document, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    text += b" " * (-len(text) % 4)
    binary = binary + b"\0" * (-len(binary) % 4)
    total = 12 + 8 + len(text) + 8 + len(binary)
    with open(path, "wb") as out:
        out.write(struct.pack("<III", GLB_MAGIC, 2, total) + struct.pack("<II", len(text), 0x4E4F534A) + text
                  + struct.pack("<II", len(binary), 0x004E4942) + binary)


def pack_of(gltf_path):
    """(pack root, namespace) from .../assets/<ns>/models/...; (None, None) outside a pack."""
    parts = os.path.abspath(gltf_path).split(os.sep)
    for i in range(len(parts) - 3, 0, -1):
        if parts[i] == "assets" and parts[i + 2] == "models":
            return os.sep.join(parts[:i]) or os.sep, parts[i + 1]
    return None, None


def resolve(pack_root, location):
    """`ns:path` -> file under <pack>/assets/ns/; None when unparseable or no pack."""
    if pack_root is None or ":" not in location:
        return None
    ns, rel = location.split(":", 1)
    return os.path.join(pack_root, "assets", ns, *rel.split("/"))


def quat_matrix(q):
    x, y, z, w = q
    return [[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
            [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
            [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]


def local_matrix(node):
    if "matrix" in node:
        m = node["matrix"]
        return [[m[c * 4 + r] for c in range(4)] for r in range(4)]
    r = quat_matrix(node.get("rotation", [0, 0, 0, 1]))
    s = node.get("scale", [1, 1, 1])
    t = node.get("translation", [0, 0, 0])
    return [[r[i][0] * s[0], r[i][1] * s[1], r[i][2] * s[2], t[i]] for i in range(3)] + [[0, 0, 0, 1]]


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]


def apply(m, p):
    return tuple(m[i][0] * p[0] + m[i][1] * p[1] + m[i][2] * p[2] + m[i][3] for i in range(3))


def is_identity(m):
    return all(abs(m[i][j] - (1.0 if i == j else 0.0)) < 1.0e-5 for i in range(4) for j in range(4))


class Model:
    """Parsed glTF with buffers loaded; problems while loading go to errors."""

    def __init__(self, path):
        self.path = path
        self.root, self.ns = pack_of(path)
        self.gltf, self.binary = read_container(path)
        self.errors, self.warnings, self.notes = [], [], []
        self.buffers = [self.load_buffer(i, b) for i, b in enumerate(self.gltf.get("buffers", []))]
        nodes = self.gltf.get("nodes", [])
        self.parent = {c: i for i, n in enumerate(nodes) for c in n.get("children", [])}
        self.world = [None] * len(nodes)

    def load_buffer(self, index, buffer):
        uri = buffer.get("uri")
        if uri is not None and uri.startswith("data:"):
            return base64.b64decode(uri.split(",", 1)[1])
        if uri is not None:
            self.errors.append("buffer %d has uri '%s': the game reads extras.%s only" % (index, uri, RESOURCE))
            path = os.path.join(os.path.dirname(self.path), uri)
        else:
            location = buffer.get("extras", {}).get(RESOURCE)
            if location is None and index == 0 and self.binary is not None:
                return self.binary
            if location is None:
                self.errors.append("buffer %d has neither uri nor extras.%s" % (index, RESOURCE))
                return None
            path = resolve(self.root, location)
            if path is None:
                self.warnings.append("buffer %d: not inside assets/<ns>/models/, %s unchecked" % (index, location))
                return None
        if not os.path.isfile(path):
            self.errors.append("buffer %d: file missing %s" % (index, path))
            return None
        with open(path, "rb") as source:
            data = source.read()
        if len(data) < buffer.get("byteLength", 0):
            self.errors.append("buffer %d: %s is %d bytes, byteLength %d"
                               % (index, os.path.basename(path), len(data), buffer["byteLength"]))
        return data

    def node_world(self, i):
        if self.world[i] is None:
            local = local_matrix(self.gltf["nodes"][i])
            self.world[i] = local if i not in self.parent else mul(self.node_world(self.parent[i]), local)
        return self.world[i]

    def accessor(self, index):
        """List of tuples, or None when the data is unavailable."""
        acc = self.gltf["accessors"][index]
        if "bufferView" not in acc or "sparse" in acc:
            return None
        view = self.gltf["bufferViews"][acc["bufferView"]]
        data = self.buffers[view["buffer"]]
        if data is None:
            return None
        fmt = COMPONENTS[acc["componentType"]]
        width = WIDTH[acc["type"]]
        size = struct.calcsize("<" + fmt)
        stride = view.get("byteStride") or size * width
        base = view.get("byteOffset", 0) + acc.get("byteOffset", 0)
        return [struct.unpack_from("<%d%s" % (width, fmt), data, base + i * stride) for i in range(acc["count"])]

    def triangles(self, mesh_index):
        """World-free triangles (vertex tuples) per primitive."""
        out = []
        for primitive in self.gltf["meshes"][mesh_index]["primitives"]:
            if primitive.get("mode", 4) != 4:
                continue
            points = self.accessor(primitive["attributes"]["POSITION"])
            if points is None:
                return None
            order = [i[0] for i in self.accessor(primitive["indices"])] if "indices" in primitive \
                else list(range(len(points)))
            out.append([points[order[k]] for k in range(len(order) - len(order) % 3)])
        return out


def roles(model, kit=False):
    nodes = model.gltf.get("nodes", [])
    body = [i for i, n in enumerate(nodes) if n.get("extras", {}).get(ROLE) == "body"]
    # No body: a part model (gun, turret on a part frame) or a plain display; its sockets take the part's interface.
    rig = bool(body)
    if not rig:
        model.notes.append("no body node: part or display model (vehicle models need one)")
    if len(body) > 1:
        model.errors.append("needs exactly one node with role body, has %d%s"
                            % (len(body), " (%s)" % ", ".join(nodes[i].get("name", "?") for i in body) if body else ""))
    elif rig and not is_identity(model.node_world(body[0])):
        model.errors.append("body node %s is not at the model origin, unrotated, unscaled" % nodes[body[0]].get("name"))
    under = set()

    def mark(i):
        under.add(i)
        for c in nodes[i].get("children", []):
            mark(c)
    for b in body:
        mark(b)
    seen, mains, belts = {}, [], []
    for i, node in enumerate(nodes):
        extras = node.get("extras", {})
        role = extras.get(ROLE, "")
        name = node.get("name", "node %d" % i)
        iface = extras.get(INTERFACE, "")
        meta = extras.get(META, {})
        if not role:
            continue
        if role not in ROLES:
            model.errors.append("%s: unknown role '%s'" % (name, role))
            continue
        if kit and role not in KIT_ROLES:
            model.errors.append("%s: role %s in a kit model; kits carry %s only" % (name, role, ", ".join(sorted(KIT_ROLES))))
        if rig and role != "body" and i not in under:
            model.errors.append("%s (%s) is not under the body node" % (name, role))
        if role in ("part", "pitch"):
            if not iface:
                model.errors.append("%s: %s frame names no part (%s)" % (name, role, INTERFACE))
            elif (role, iface) in seen:
                model.errors.append("%s %s on %s and %s" % (role, iface, seen[(role, iface)], name))
            seen[(role, iface)] = name
        if rig and role in SOCKET_FIELDS:
            if role in UNTARGETED and iface:
                model.errors.append("%s: socket %s takes no interface" % (name, role))
            if role not in UNTARGETED and not iface:
                model.errors.append("%s: socket %s names no interface" % (name, role))
        if role in SHAPE_ROLES | set(SOCKET_FIELDS) - DRAWN_SOCKETS and not extras.get(HIDDEN):
            model.warnings.append("%s (%s) is drawn: set %s" % (name, role, HIDDEN))
        if role == "collider":
            unknown = sorted(set(meta) - COLLIDER_KEYS)
            if unknown:
                model.errors.append("collider %s: unknown key(s) %s" % (name, ", ".join(unknown)))
            if meta.get("main"):
                mains.append(name)
                if not frame_is_body(model, i):
                    model.errors.append("main collider %s rides a part" % name)
            if meta.get("ladder") and set(meta) & {"main", "deck", "solid", "hit", "dig"}:
                model.errors.append("collider %s: ladder excludes main, deck, solid, hit and dig" % name)
            if "boxes" in meta:
                if set(meta) & {"main", "hit", "dig"}:
                    model.errors.append("collider %s: boxes excludes main, hit and dig" % name)
                if not meta["boxes"] or any(len(b) != 6 or any(b[k] >= b[k + 3] for k in range(3)) for b in meta["boxes"]):
                    model.errors.append("collider %s: boxes are [x0, y0, z0, x1, y1, z1]" % name)
            elif "mesh" not in node:
                model.errors.append("collider %s has no mesh" % name)
            else:
                for problem in hull_problems(model, i):
                    model.errors.append("collider %s: %s" % (name, problem))
        if role == "hit" and meta.get("system") not in SYSTEMS:
            model.errors.append("hit module %s: system '%s' not one of %s" % (name, meta.get("system"), SYSTEMS))
        if role == "light":
            for problem in light_problems(meta):
                model.errors.append("light %s: %s" % (name, problem))
        if role in ("hand", "foot"):
            for problem in limb_problems(meta, role):
                model.errors.append("%s %s: %s" % (role, name, problem))
        if role == "belt":
            belts.append(meta.get("index"))
    if belts and sorted(belts, key=str) != BELT_INDICES:
        model.errors.append("belt sockets index %s; need one each of 0 (feed) and 1 (box mouth)" % sorted(belts, key=str))
    if belts and not kit:
        model.warnings.append("belt sockets outside a kit model: drawn for a fitted kit with `belt` only")
    for i, node in enumerate(nodes):
        extras = node.get("extras", {})
        role = extras.get(ROLE, "")
        if role and role not in FRAME_ROLES | {"hit", "hit_surface"}:
            continue
        name = node.get("name", "node %d" % i)
        meta = extras.get(META, {})
        allowed = HIT_KEYS | (FRAME_KEYS if role in FRAME_ROLES else set())
        unknown = sorted(set(meta) - allowed)
        if unknown:
            model.errors.append("node %s: unknown key(s) %s" % (name, ", ".join(unknown)))
        system = meta.get("system")
        if system is not None and system != "none" and system not in SYSTEMS:
            model.errors.append("node %s: system '%s' not one of %s or none" % (name, system, SYSTEMS))
        if "rha" in meta and role != "hit":
            model.errors.append("node %s: rha is for hit modules only" % name)
        elif "rha" in meta and not (isinstance(meta["rha"], (int, float)) and meta["rha"] >= 0):
            model.errors.append("hit module %s: rha %r must be >= 0" % (name, meta["rha"]))
        if "spin" in meta and str(meta["spin"]).lower() not in SPINS:
            model.errors.append("node %s: spin '%s' not cw / ccw" % (name, meta["spin"]))
        if role == "pitch" and any(k.startswith("y_rot_") for k in meta):
            model.errors.append("pitch frame %s sets y_rot_*: yaw limits go on the part frame" % name)
    if len(mains) > 1:
        model.errors.append("more than one main collider: %s" % ", ".join(mains))


def light_problems(meta):
    """VehicleLight.read refusals."""
    problems = ["unknown key %s" % k for k in sorted(set(meta) - LIGHT_KEYS)]
    kind = str(meta.get("kind", "head")).lower()
    if kind not in LIGHT_KINDS:
        return problems + ["kind '%s' not one of %s" % (kind, sorted(LIGHT_KINDS))]
    if "color" in meta and not re.fullmatch(r"#[0-9a-fA-F]{6}", str(meta["color"])):
        problems.append("color %s; expected #rrggbb" % meta["color"])
    _, _, _, inner, outer = LIGHT_KINDS[kind]
    for key in ("range", "intensity", "inner", "outer"):
        if key in meta and not (isinstance(meta[key], (int, float)) and math.isfinite(meta[key]) and meta[key] > 0):
            problems.append("%s %s; expected > 0" % (key, meta[key]))
    outer = meta.get("outer", outer)
    inner = meta.get("inner", min(inner, outer))
    if isinstance(inner, (int, float)) and isinstance(outer, (int, float)) and (outer >= 89 or inner > outer):
        problems.append("need 0 < inner <= outer < 89, got %s, %s" % (inner, outer))
    return problems


# Built-in action of the other limb.
WRONG_ACTION = {"hand": "brake", "foot": "shift"}


def limb_problems(meta, limb):
    problems = [] if meta.get(limb) in HANDS else ["%s '%s' not right / left" % (limb, meta.get(limb))]
    action = meta.get("action")
    if "action" in meta and not (isinstance(action, str) and action):
        problems.append("action %r; expected a clip name or %s" % (action, "brake" if limb == "foot" else "shift"))
    elif action == WRONG_ACTION[limb]:
        problems.append("action '%s' is a %s action" % (action, "hand" if limb == "foot" else "foot"))
    return problems


def frame_is_body(model, i):
    nodes = model.gltf["nodes"]
    while i in model.parent:
        i = model.parent[i]
        role = nodes[i].get("extras", {}).get(ROLE)
        if role in ("part", "pitch"):
            return False
        if role == "body":
            return True
    return True


def newell(points, loop):
    n = [0.0, 0.0, 0.0]
    for k in range(len(loop)):
        a, b = points[loop[k]], points[loop[(k + 1) % len(loop)]]
        n[0] += (a[1] - b[1]) * (a[2] + b[2])
        n[1] += (a[2] - b[2]) * (a[0] + b[0])
        n[2] += (a[0] - b[0]) * (a[1] + b[1])
    return n


def collider_faces(model, node, matrix=None):
    """ModelRig.hull faces: welded points (matrix applied), one loop per primitive, else one per plane; loops
    ordered counter-clockwise seen from outside. (points, loops); None when the data is unavailable."""
    triangles = model.triangles(model.gltf["nodes"][node]["mesh"])
    if triangles is None:
        return None
    points, groups = [], []
    for primitive in triangles:
        welded = []
        for p in primitive:
            v = apply(matrix, p) if matrix else tuple(p)
            found = next((j for j, q in enumerate(points) if sum((a - b) ** 2 for a, b in zip(v, q)) < EPS * EPS),
                         None)
            if found is None:
                points.append(v)
                found = len(points) - 1
            welded.append(found)
        groups.append(welded)
    if len(groups) == 1:
        planes = []
        tris = groups[0]
        for k in range(0, len(tris), 3):
            n = cross(points, tris[k:k + 3])
            length = math.sqrt(sum(x * x for x in n))
            if length < 1.0e-6:
                continue
            n = [x / length for x in n]
            d = sum(n[j] * points[tris[k]][j] for j in range(3))
            same = next((q for q in planes if sum(q[0][j] * n[j] for j in range(3)) > 0.99985 and abs(q[1] - d) < EPS),
                        None)
            if same is None:
                planes.append((n, d, list(tris[k:k + 3])))
            else:
                same[2].extend(tris[k:k + 3])
        groups = [q[2] for q in planes]
    centre = [sum(p[j] for p in points) / max(1, len(points)) for j in range(3)]
    loops = []
    for group in groups:
        loop = list(dict.fromkeys(group))
        n = [0.0, 0.0, 0.0]
        for k in range(0, len(group) - 2, 3):
            n = [a + b for a, b in zip(n, cross(points, group[k:k + 3]))]
        mid = [sum(points[v][j] for v in loop) / len(loop) for j in range(3)]
        if sum(n[j] * (mid[j] - centre[j]) for j in range(3)) < 0:
            n = [-x for x in n]
        u = [points[loop[0]][j] - mid[j] for j in range(3)]
        w = [n[1] * u[2] - n[2] * u[1], n[2] * u[0] - n[0] * u[2], n[0] * u[1] - n[1] * u[0]]
        loop.sort(key=lambda v: math.atan2(sum((points[v][j] - mid[j]) * w[j] for j in range(3)),
                                           sum((points[v][j] - mid[j]) * u[j] for j in range(3))))
        loops.append(loop)
    return points, loops


def cross(points, tri):
    a, b, c = (points[v] for v in tri)
    u = [b[j] - a[j] for j in range(3)]
    w = [c[j] - a[j] for j in range(3)]
    return [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]


def hull_problems(model, i):
    """ConvexHull.of on the collider's world faces."""
    built = collider_faces(model, i, model.node_world(i))
    if built is None:
        return []
    points, loops = built
    if len(points) < 4:
        return ["needs at least 4 vertices, has %d" % len(points)]
    if len(loops) < 4:
        return ["needs at least 4 faces, has %d" % len(loops)]
    for loop in loops:
        n = newell(points, loop)
        length = math.sqrt(sum(x * x for x in n))
        if length < EPS:
            return ["a face is degenerate (zero area)"]
        n = [x / length for x in n]
        d = sum(n[j] * points[loop[0]][j] for j in range(3))
        if max(abs(sum(n[j] * points[v][j] for j in range(3)) - d) for v in loop) > EPS:
            return ["a face is not flat"]
        outside = max(sum(n[j] * p[j] for j in range(3)) - d for p in points)
        if outside > EPS:
            return ["not convex (a vertex sits %.4f outside a face): split it or rebuild as a convex hull" % outside]
    return []


def plate_problems(name):
    """Material name tokens the game skips: unbound plate faces."""
    if PLATE.search(name):
        return []
    if "armor:" in name:
        return ["material %s: armor:<id> not the last token or id not [A-Za-z0-9_]: unbound" % name]
    if LEGACY_ARMOR.search(name):
        return ["material %s: armor_<mm> no longer read: bind a plate (armor:<id>, armor.plates)" % name]
    return []


def materials(model):
    gltf = model.gltf
    for material in gltf.get("materials", []):
        model.warnings += plate_problems(material.get("name", ""))
    images = gltf.get("images", [])
    used, foreign = set(), set()
    for index, image in enumerate(images):
        name = image.get("name", "image %d" % index)
        location = image.get("extras", {}).get(RESOURCE)
        if location is None and "uri" in image:
            model.errors.append("image %s has uri '%s': GemRender draws it untextured (needs extras.%s)"
                                % (name, image["uri"], RESOURCE))
            continue
        if location is None:
            model.errors.append("image %s has no extras.%s: drawn untextured" % (name, RESOURCE))
            continue
        path = resolve(model.root, location)
        if path is None:
            continue
        ns = location.split(":", 1)[0]
        if not os.path.isdir(os.path.join(model.root, "assets", ns)):
            if ns not in foreign:
                foreign.add(ns)
                model.notes.append("images from namespace %s: another mod's, unchecked" % ns)
            continue
        if not location.split(":", 1)[1].startswith("textures/"):
            model.warnings.append("image %s: %s is outside textures/" % (name, location))
        if not os.path.isfile(path):
            model.errors.append("image %s: file missing %s" % (name, location))
            continue
        with open(path, "rb") as source:
            if source.read(8) != PNG:
                model.errors.append("image %s: %s is not a PNG" % (name, location))
                continue
        stem = path[:-4]
        found = [suffix for suffix in VARIANTS if os.path.isfile(stem + suffix + ".png")]
        model.notes.append("texture %s%s" % (location, " + " + ", ".join(found) if found else ""))
    textures = gltf.get("textures", [])
    for index, material in enumerate(gltf.get("materials", [])):
        name = material.get("name", "material %d" % index)
        pbr = material.get("pbrMetallicRoughness", {})
        refs = [("baseColorTexture", pbr.get("baseColorTexture")),
                ("metallicRoughnessTexture", pbr.get("metallicRoughnessTexture"))] + \
               [(key, material.get(key)) for key in MAPS]
        for key, ref in refs:
            if ref is None:
                continue
            if ref.get("texCoord", 0) != 0:
                model.errors.append("material %s: %s uses UV map %d; GemRender reads the first UV map only"
                                    % (name, key, ref["texCoord"]))
            if "KHR_texture_transform" in ref.get("extensions", {}):
                model.warnings.append("material %s: %s has a texture transform (Mapping node); the game ignores it"
                                      % (name, key))
            texture = textures[ref["index"]] if ref.get("index", -1) < len(textures) else None
            if texture is None or texture.get("source") is None:
                model.errors.append("material %s: %s points at no image" % (name, key))
            else:
                used.add(texture["source"])
        if pbr.get("baseColorTexture") is None and TEXTURE_SLOT not in material.get("extras", {}):
            model.warnings.append("material %s has no base colour texture: drawn in its flat colour" % name)
        mode = material.get("alphaMode", "OPAQUE")
        cutoff = material.get("alphaCutoff", 0.5)
        if mode == "MASK" and min(abs(cutoff - c) for c in CUTOUTS) > 0.05:
            model.warnings.append("material %s: alpha cutoff %.2f snaps to %.1f in game"
                                  % (name, cutoff, min(CUTOUTS, key=lambda c: abs(cutoff - c))))
        if mode == "BLEND":
            model.notes.append("material %s is see-through (BLEND): sorted, costlier than cut-out (MASK)" % name)
    for index, image in enumerate(images):
        if index not in used:
            model.warnings.append("image %s is not used by any material" % image.get("name", index))
    lenses = {n["mesh"] for n in gltf.get("nodes", [])
              if "mesh" in n and (n.get("extras") or {}).get(ROLE) in DRAWN_SOCKETS}
    for index, mesh in enumerate(gltf.get("meshes", [])):
        if index in lenses:
            continue
        for primitive in mesh.get("primitives", []):
            material = primitive.get("material")
            textured = material is not None and \
                gltf["materials"][material].get("pbrMetallicRoughness", {}).get("baseColorTexture") is not None
            if textured and "TEXCOORD_0" not in primitive.get("attributes", {}):
                model.errors.append("mesh %s: textured but has no UV map" % mesh.get("name", "?"))
            slot = material is not None and TEXTURE_SLOT in gltf["materials"][material].get("extras", {})
            if slot and "TEXCOORD_0" not in primitive.get("attributes", {}):
                model.errors.append("mesh %s: texture slot %s but no UV map (0..1 across the screen)"
                                    % (mesh.get("name", "?"), gltf["materials"][material]["extras"][TEXTURE_SLOT]))


def animations(model):
    names = [n.get("name") for n in model.gltf.get("nodes", [])]
    for clip in model.gltf.get("animations", []):
        name = clip.get("name", "")
        if not CLIP_NAME.match(name):
            model.warnings.append("clip '%s' is not <part id>[.<suffix>]: the game never plays it" % name)
        for channel in clip.get("channels", []):
            target = channel.get("target", {}).get("node")
            if target is None or target >= len(names):
                model.errors.append("clip '%s' targets a missing node" % name)


def validate(path, kit=False):
    """(errors, warnings, notes) for one glTF file; kit: a hardware kit model (KIT_ROLES only)."""
    try:
        model = Model(path)
    except (OSError, ValueError) as e:
        return ["cannot read: %s" % e], [], []
    if model.root is None:
        model.warnings.append("not inside <pack>/assets/<ns>/models/: file references unchecked")
    roles(model, kit)
    materials(model)
    animations(model)
    return model.errors, model.warnings, model.notes


def kit_of(json_path):
    """(pack root, kit id) of <pack>/combinedassault/<ns>/hardware/<path>.json; ValueError elsewhere."""
    parts = os.path.abspath(json_path).split(os.sep)
    for i in range(len(parts) - 4, 0, -1):
        if parts[i] == "combinedassault" and parts[i + 2] == "hardware" and json_path.endswith(".json"):
            return os.sep.join(parts[:i]) or os.sep, "%s:%s" % (parts[i + 1], "/".join(parts[i + 3:])[:-5])
    raise ValueError("not <pack>/combinedassault/<namespace>/hardware/<path>.json: " + json_path)


def kit_problems(kit):
    """HardwareKit.parse refusals."""
    problems = []
    if not isinstance(kit.get("model"), str) or ":" not in kit["model"]:
        problems.append("model %r: expected a glTF id ns:path" % kit.get("model"))
    for key in ("weapons", "fits"):
        value = kit.get(key)
        if not isinstance(value, list) or not value or not all(isinstance(v, str) and v for v in value):
            problems.append("%s: expected a non-empty list of strings" % key)
    ticks = kit.get("install_ticks", KIT_INSTALL_TICKS)
    if not isinstance(ticks, int) or isinstance(ticks, bool) or ticks < 0:
        problems.append("install_ticks %r: expected a whole number >= 0" % ticks)
    for key in ("item", "replaces"):
        if key in kit and (not isinstance(kit[key], str) or ":" not in kit[key]):
            problems.append("%s %r: expected an id ns:path" % (key, kit[key]))
    belt = kit.get("belt")
    if belt is not None and not (isinstance(belt, dict) and isinstance(belt.get("link"), str) and ":" in belt["link"]
                                 and isinstance(belt.get("pitch"), (int, float)) and belt["pitch"] > 0):
        problems.append("belt %r: expected {link: ns:path, pitch > 0}" % (belt,))
    station = kit.get("station", {})
    if not isinstance(station, dict):
        problems.append("station: expected an object")
    else:
        problems += ["station: %s is no station key" % k for k in sorted(set(station) - STATION_KEYS)]
    return problems


def kit_belt_problems(kit, path):
    """`belt` xor model belt sockets => no belt drawn."""
    nodes = Model(path).gltf.get("nodes", [])
    sockets = any(n.get("extras", {}).get(ROLE) == "belt" for n in nodes)
    if bool(kit.get("belt")) == sockets:
        return []
    return ["kit belt set, model has no belt sockets" if not sockets else "model belt sockets, kit belt unset"]


def edit_kit_text(text, values):
    """Kit json text with `values` (weapons, fits, install_ticks, item, replaces, station, belt) applied in place:
    unchanged keys keep their bytes; empty item / replaces / belt and absent default install_ticks / empty station stay
    absent."""
    current = json.loads(text)
    for key, value in values.items():
        if key in ("item", "replaces", "belt") and not value or key == "install_ticks" and value == KIT_INSTALL_TICKS \
                and key not in current or key == "station" and not value and key not in current:
            if key in current:
                text = jsonedit.remove(text, [key])
        elif current.get(key, None if key in current else object()) != value:
            text = jsonedit.put(text, [key], value)
    return text


def vehicle_defs(pack_root):
    """(vehicle id, def path, def) per <pack>/combinedassault/<ns>/vehicles/**.json."""
    base = os.path.join(pack_root, "combinedassault")
    out = []
    for ns in sorted(os.listdir(base)) if os.path.isdir(base) else []:
        folder = os.path.join(base, ns, "vehicles")
        for dirpath, _, files in os.walk(folder):
            for name in sorted(files):
                if name.endswith(".json"):
                    path = os.path.join(dirpath, name)
                    with open(path, encoding="utf-8") as source:
                        out.append(("%s:%s" % (ns, os.path.relpath(path, folder)[:-5].replace(os.sep, "/")), path,
                                    json.load(source)))
    return out


def hardpoints(pack_root, kit_id, fits):
    """Hardpoints accepting a kit class: dicts vehicle, part, node (override `node` for kit_id wins), def."""
    out = []
    for vehicle, _, definition in vehicle_defs(pack_root):
        for part in definition.get("parts", []):
            point = part.get("hardpoint")
            if point and set(point.get("accepts", [])) & set(fits):
                node = point.get("overrides", {}).get(kit_id, {}).get("node", point.get("node"))
                out.append({"vehicle": vehicle, "part": part.get("id"), "node": node, "def": definition})
    return out


def hardpoint_world(pack_root, definition, node):
    """glTF-frame rest world matrix of `node` in the vehicle model, else in a part mount grafted onto it; None when
    neither has it."""
    def find(location, name):
        path = resolve(pack_root, location)
        if path is None or not os.path.isfile(path):
            return None
        model = Model(path)
        index = next((i for i, n in enumerate(model.gltf.get("nodes", [])) if n.get("name") == name), None)
        return None if index is None else model.node_world(index)
    world = find(definition["model"], node)
    if world is not None:
        return world
    for part in definition.get("parts", []):
        for mount in part.get("mounts", []):
            inner = find(mount["model"], node)
            if inner is not None:
                attach = find(definition["model"], mount["node"])
                return mul(attach, inner) if attach is not None else None
    return None


def main(argv):
    failed = 0
    kit = "--kit" in argv
    for path in [a for a in argv if a != "--kit"]:
        errors, warnings, notes = validate(path, kit)
        print("%s: %d error(s), %d warning(s)" % (path, len(errors), len(warnings)))
        for kind, messages in (("ERROR", errors), ("warning", warnings), ("note", notes)):
            for message in messages:
                print("  %s %s" % (kind, message))
        failed += bool(errors)
    return 1 if failed else 0


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(2)
    sys.exit(main(sys.argv[1:]))

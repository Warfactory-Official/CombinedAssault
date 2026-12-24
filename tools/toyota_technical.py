#!/usr/bin/env python3
"""BVP `toyota_jihad_s5` / `toyota_jihad_bmp1` (raw geo + texture) -> default-pack `toyota_technical` / `toyota_technical_bmp1`.

    python3 tools/toyota_technical.py <bvp root> <pack out dir> [--no-hulls] [ids]
    (venv python for the hull step: ~/.cache/combinedassault-hulls/bin/python; needs numpy + Pillow + coacd)

Per vehicle, in order: geo -> solids (6 quads per shapebox, one wheel mesh) -> winding fixed per solid -> tripod removed (s5)
-> glTF (frames, sockets) -> colliders (tools/gen_hulls.py on the closed solids) -> hidden-triangle cull (tools/mesh_cull.py)
-> def / controller / recipe / lang fragments / slot icon.
Frames: geo (x, y, -z)/16, then shifted: wheelbase centre z = 0, tyre contact y = 0. Native BVP scale (no real_scale).
Source facts: seats / weapon station / pitch limits / exhaust = BVP server json (blocks, CA frame already).
Estimates, not sourced: mass, fuel, engine_power, forces, health, recipe, COM, mount zone, seat eyes (sit eye = cushion top + 0.99).
"""
import argparse
import json
import math
import os
import shutil
import subprocess
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
sys.path.insert(0, str(HERE))
import convert_pack as cp  # noqa: E402
import mesh_cull  # noqa: E402
from mqo import GltfWriter  # noqa: E402

NS = "combinedassault"
BUILTIN = ROOT / "src/main/resources/combinedassault_packs/combinedassault"
VENV_PYTHON = Path.home() / ".cache/combinedassault-hulls/bin/python"
GEO = "assets/berts_vehicle_pack/custom_geo/{}.geo.json"
TEXTURE = "assets/berts_vehicle_pack/textures/entity/{}.png"
SERVER = "data/berts_vehicle_pack/sbw/vehicles/{}.json"

HUB_Z = (0.51504 + 4.99199) / 2
SHIFT = np.array([0.0, -0.03013, -HUB_Z])
MASS = 2100
G = 9.81
SAG = 0.11
ZETA = 0.4
FUEL = 80
STAND_EYE = 1.62
SIT_EYE = 0.99

VARIANTS = {
    "toyota_technical": {
        "src": "toyota_jihad_s5", "title": "Toyota Technical", "tab": 213, "mass": MASS, "health": 100,
        # tripod: 3 legs in `hull` + whole station / pod bones
        "drop_hull": range(166, 172), "drop_bones": {"passengerWeaponStation", "passengerWeaponStationPitch"},
        "com": (0.0, 0.65, 0.2),
    },
    "toyota_technical_bmp1": {
        "src": "toyota_jihad_bmp1", "title": "Toyota Technical (BMP-1)", "tab": 214, "mass": 2800, "health": 120,
        "drop_hull": (), "drop_bones": set(),
        "com": (0.0, 0.8, 0.3),
    },
}
STATIC_BONES = {"hull"}
WHEEL_BONES = {"wheelL0": "l", "wheelL1": "l", "wheelR0": "r", "wheelR1": "r"}
TURRET_BONE, GUN_BONE = "passengerWeaponStationYaw", "passengerWeaponStationPitch"

# cull view boxes (native geo-CA frame, before SHIFT): cab seats, bed standing room, gunner in turret
EYE_BOXES = [(-1.0, 1.6, 1.35, 1.0, 2.3, 3.55), (-1.0, 1.4, -0.95, 1.0, 3.0, 1.1), (-0.4, 2.7, -0.75, 0.4, 3.4, 0.5)]


# ---------------------------------------------------------------- geometry

class Solid:
    def __init__(self, bone, index, pos, uv, stored):
        self.bone, self.index, self.pos, self.uv, self.stored = bone, index, pos, uv, stored


def ca(p):
    return np.asarray(p, dtype=float) * np.array([1.0, 1.0, -1.0]) / 16.0


def load_solids(path):
    """[Solid]: pos (n, 3, 3) / uv (n, 3, 2) in stored order, mirrored into CA; stored = per-triangle BVP normal (CA)."""
    geo = json.loads(Path(path).read_text())["minecraft:geometry"][0]
    out = []
    for bone in geo["bones"]:
        pm = bone.get("poly_mesh")
        if not pm or not pm.get("polys"):
            continue
        P = np.asarray(pm["positions"], float)
        N = np.asarray(pm["normals"], float)
        U = np.asarray(pm["uvs"], float)
        assert pm.get("normalized_uvs"), bone["name"]
        groups = {}
        wheel = bone["name"] in WHEEL_BONES
        for qi, poly in enumerate(pm["polys"]):
            corners, seen = [], set()
            for c in poly:
                if c[0] not in seen:
                    seen.add(c[0])
                    corners.append(c)
            for j in range(1, len(corners) - 1):
                tri = (corners[0], corners[j], corners[j + 1])
                uv = U[[c[2] for c in tri]].copy()
                uv[:, 1] = 1.0 - uv[:, 1]
                groups.setdefault(0 if wheel else qi // 6, []).append(
                    (ca(P[[c[0] for c in tri]]), uv, ca(N[tri[0][1]])))
        assert wheel or len(pm["polys"]) % 6 == 0, bone["name"]
        for k, tris in sorted(groups.items()):
            out.append(Solid(bone["name"], k, np.array([t[0] for t in tris]), np.array([t[1] for t in tris]),
                             np.array([t[2] for t in tris])))
    return out


def signed_volume(pos):
    c = pos.reshape(-1, 3).mean(axis=0)
    t = pos - c
    return float(np.einsum("ij,ij->", t[:, 0], np.cross(t[:, 1], t[:, 2])) / 6)


def flip(solid, mask=None):
    sel = slice(None) if mask is None else mask
    solid.pos[sel] = solid.pos[sel][:, [0, 2, 1]]
    solid.uv[sel] = solid.uv[sel][:, [0, 2, 1]]


def closed(pos):
    """Every undirected edge shared by exactly two triangles (positions rounded to 1e-6)."""
    key = lambda p: tuple(np.round(p, 6))
    count = {}
    for tri in pos:
        for a, b in ((0, 1), (1, 2), (2, 0)):
            e = frozenset((key(tri[a]), key(tri[b])))
            count[e] = count.get(e, 0) + 1
    return all(v % 2 == 0 for v in count.values())


def orient(solids):
    """Outward CCW per solid. Box: signed volume > 0. Wheel (every face stored twice, opposite windings): keep the
    outward set. Returns stats."""
    stats = {"solids": len(solids), "flipped_solids": 0, "open_solids": 0, "dup_tris_dropped": 0, "degenerate_tris_dropped": 0, "stored_normal_inward": 0,
             "tris": 0}
    for s in solids:
        if s.bone in WHEEL_BONES:
            centre = (s.pos.reshape(-1, 3).min(0) + s.pos.reshape(-1, 3).max(0)) / 2
            n = np.cross(s.pos[:, 1] - s.pos[:, 0], s.pos[:, 2] - s.pos[:, 0])
            outward = np.einsum("ij,ij->i", n, s.pos.mean(axis=1) - centre) > 0
            stats["dup_tris_dropped"] += int((~outward).sum())
            s.pos, s.uv, s.stored = s.pos[outward], s.uv[outward], s.stored[outward]
        else:
            if not closed(s.pos):
                stats["open_solids"] += 1
            if signed_volume(s.pos) < 0:
                flip(s)
                stats["flipped_solids"] += 1
        assert signed_volume(s.pos) > 0, (s.bone, s.index)
        n = np.cross(s.pos[:, 1] - s.pos[:, 0], s.pos[:, 2] - s.pos[:, 0])
        live = np.linalg.norm(n, axis=1) > 1e-9
        stats["degenerate_tris_dropped"] += int((~live).sum())
        s.pos, s.uv, s.stored, n = s.pos[live], s.uv[live], s.stored[live], n[live]
        stats["stored_normal_inward"] += int((np.einsum("ij,ij->i", n, s.stored) < 0).sum())
        stats["tris"] += len(s.pos)
    return stats


# ---------------------------------------------------------------- glTF

def box_nodes(w, parent, name, lo, hi, extras):
    pts = np.array([[x, y, z] for x in (lo[0], hi[0]) for y in (lo[1], hi[1]) for z in (lo[2], hi[2])], dtype=np.float32)
    idx = np.array([[0, 1, 3], [0, 3, 2], [4, 6, 7], [4, 7, 5], [0, 4, 5], [0, 5, 1], [2, 3, 7], [2, 7, 6], [0, 2, 6],
                    [0, 6, 4], [1, 5, 7], [1, 7, 3]], dtype=np.uint32).reshape(-1)
    accessors = w.doc["accessors"]
    accessors.append({"bufferView": w._view(pts.tobytes(), 34962), "componentType": 5126, "count": 8, "type": "VEC3",
                      "min": pts.min(0).tolist(), "max": pts.max(0).tolist()})
    accessors.append({"bufferView": w._view(idx.tobytes(), 34963), "componentType": 5125, "count": len(idx), "type": "SCALAR"})
    w.doc["meshes"].append({"name": name, "primitives": [{"attributes": {"POSITION": len(accessors) - 2},
                                                         "indices": len(accessors) - 1}]})
    i = w.node(name, parent=parent, mesh=len(w.doc["meshes"]) - 1)
    w.doc["nodes"][i]["extras"] = extras
    return i


def role(role_, iface=None, data=None, hidden=False):
    ex = {"combinedassaultRole": role_}
    if iface:
        ex["combinedassaultInterface"] = iface
    if data:
        ex["combinedassault"] = data
    if hidden:
        ex["gemrenderHidden"] = True
    return ex


def flat(solids):
    pos = np.concatenate([s.pos for s in solids])
    uv = np.concatenate([s.uv for s in solids])
    n = np.cross(pos[:, 1] - pos[:, 0], pos[:, 2] - pos[:, 0])
    n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-30)
    return pos, np.repeat(n[:, None, :], 3, axis=1), uv


def add_mesh(w, name, solids, origin, parent, extras=None):
    pos, nrm, uv = flat(solids)
    mesh = w.mesh(name, (pos - origin).reshape(-1, 3), nrm.reshape(-1, 3), uv.reshape(-1, 2))
    i = w.node(name, translation=origin if parent is None else origin - w.origin[parent], mesh=mesh,
               parent=None if parent is None else parent)
    if extras:
        w.doc["nodes"][i]["extras"] = extras
    w.origin[i] = origin
    return i


def build_glb(vid, spec, bvp_root, out_pack):
    """Draft glTF (no colliders, no cull). Returns (path, info dict)."""
    server = json.loads((Path(bvp_root) / SERVER.format(spec["src"])).read_text())
    solids = load_solids(Path(bvp_root) / GEO.format(spec["src"]))
    stats = orient(solids)
    keep = []
    removed = 0
    for s in solids:
        if s.bone in spec["drop_bones"] or (s.bone == "hull" and s.index in spec["drop_hull"]):
            removed += len(s.pos)
            continue
        keep.append(s)
    stats["tripod_tris_removed"] = removed
    for s in keep:
        s.pos = s.pos + SHIFT
    shift = SHIFT

    rl = f"{NS}:textures/ground/{vid}/{vid}.png"
    w = GltfWriter(None, rl, "CombinedAssault tools/toyota_technical.py")
    del w.doc["buffers"][0]["extras"]
    w.doc["materials"][0]["name"] = vid
    w.origin = {}
    root = w.node(vid)
    w.doc["nodes"][root]["extras"] = role("body")
    w.origin[root] = np.zeros(3)
    P = lambda p: np.asarray(p, float) + shift

    # static body split by centre z: rear (bed / tailgate), cab, front (hood / bumper / arches)
    hull = [s for s in keep if s.bone == "hull"]
    zc = lambda s: s.pos.reshape(-1, 3).mean(axis=0)[2] + HUB_Z
    for name, test in (("body_rear", lambda z: z < 1.30), ("body_cab", lambda z: 1.30 <= z < 4.27), ("body_front", lambda z: z >= 4.27)):
        add_mesh(w, name, [s for s in hull if test(zc(s))], np.zeros(3), root)

    info = {"stats": stats, "wheels": {}, "server": server}
    wheels = [s for s in keep if s.bone in WHEEL_BONES]
    hubs = {}
    for s in wheels:
        pts = s.pos.reshape(-1, 3)
        hubs[s.bone] = ((pts.min(0) + pts.max(0)) / 2, (pts.max(0) - pts.min(0)) / 2)
    axle_z = sorted({round(float(h[0][2]), 2) for h in hubs.values()}, reverse=True)
    for s in wheels:
        centre, half = hubs[s.bone]
        axle = axle_z.index(round(float(centre[2]), 2))
        wid = f"wheel_{axle}_{WHEEL_BONES[s.bone]}"
        frame = add_mesh(w, wid, [s], centre, root, role("part", wid, {"system": "wheel"}))
        radius = float(half[1])
        box_nodes(w, frame, f"collider_{wid}", -half, half, role("collider", None, {"solid": False, "name": wid}, True))
        info["wheels"][wid] = {"hub": centre, "radius": radius, "width": float(half[0] * 2)}

    seat_eye = {"driver": (0.6339, 1.997, 3.1299), "passenger": (-0.6339, 1.997, 3.1299),
                "rear_left": (0.6339, 1.997, 1.95), "rear_right": (-0.6339, 1.997, 1.95)}
    if spec["src"].endswith("bmp1"):
        ya = server["PassengerWeaponStationPos"]
        pitch_pivot = np.array(ya) + np.array(server["PassengerWeaponStationBarrelPos"])
        turret = [s for s in keep if s.bone == TURRET_BONE]
        gun = [s for s in keep if s.bone == GUN_BONE]
        t_origin = P(ya)
        t_frame = add_mesh(w, "turret", turret, t_origin, root, role("part", "turret", {"system": "barrel"}))
        g_origin = P(pitch_pivot)
        g_frame = add_mesh(w, "gun", gun, g_origin, t_frame, role("pitch", "turret"))
        mz = np.array(server["Attachments"]["passenger_station_muzzle"]["Position"])
        bolt_o = P(pitch_pivot + [mz[0], mz[1], 0.0])
        length = float(mz[2])
        i = w.node("socket_bolt_turret_0", translation=bolt_o - g_origin, parent=g_frame)
        w.doc["nodes"][i]["extras"] = role("bolt", "turret", {"index": 0}, True)
        w.doc["nodes"][i]["scale"] = [1.0, 1.0, length]
        cam = np.array([ya[0], 3.75, ya[2] - 0.5])
        seat = np.array([ya[0], 0.78 + STAND_EYE, ya[2]])
        for name, at in (("seat", seat), ("view", cam), ("sight", np.array(ya) + (0.328, 0.787, 0.414))):
            i = w.node(f"socket_{name}_turret", translation=P(at) - t_origin, parent=t_frame)
            w.doc["nodes"][i]["extras"] = role(name, "turret", None, True)
        info["turret"] = {"pivot": t_origin, "gun_pivot": g_origin, "muzzle": g_origin + (bolt_o - g_origin) + [0, 0, length]}

    for sid, eye in seat_eye.items():
        i = w.node(f"socket_seat_{sid}", translation=P(eye), parent=root)
        w.doc["nodes"][i]["extras"] = role("seat", sid, None, True)
    for name, at in (("camera", (0.0, 2.2, 2.5)), ("camera_zoomed", (0.0, 3.0, 2.5))):
        i = w.node(f"socket_{name}", translation=P(at), parent=root)
        w.doc["nodes"][i]["extras"] = role(name, None, None, True)
    i = w.node("socket_center_of_mass", translation=np.array(spec["com"]), parent=root)
    w.doc["nodes"][i]["extras"] = role("center_of_mass", None, None, True)
    ex = server["Attachments"].get("engine_exhaust") or None
    i = w.node("socket_exhaust_0", translation=P((-1.22818, 0.74327, 1.03009)), parent=root)
    w.doc["nodes"][i]["extras"] = role("exhaust", None, {"index": 0}, True)
    i = w.node("fuel_cap", translation=P((1.255, 1.56, 0.55)), parent=root)

    path = Path(out_pack) / "assets" / NS / "models/ground" / vid / f"{vid}.glb"
    path.parent.mkdir(parents=True, exist_ok=True)
    w.write(str(path), None)
    tex = Path(out_pack) / "assets" / NS / "textures/ground" / vid
    tex.mkdir(parents=True, exist_ok=True)
    shutil.copy(Path(bvp_root) / TEXTURE.format(spec["src"]), tex / f"{vid}.png")
    return path, info


def verify(path):
    """Drawn triangles of the glTF: signed volume per node (uncut: > 0 = CCW outward) and vertex normal . face normal > 0."""
    g = cp.Gltf(str(path), lambda rl: sys.exit("external buffer"))
    bad_normals, nodes = 0, {}
    for i, n in enumerate(g.nodes):
        if "mesh" not in n or not mesh_cull.drawn(g, i):
            continue
        world = g.world(i)
        for prim in g.doc["meshes"][n["mesh"]]["primitives"]:
            a = prim["attributes"]
            v = mesh_cull.read_accessor(g, a["POSITION"]).astype(float) @ world[:3, :3].T + world[:3, 3]
            nrm = mesh_cull.read_accessor(g, a["NORMAL"]).astype(float) @ world[:3, :3].T
            idx = mesh_cull.read_accessor(g, prim["indices"]).astype(int).reshape(-1, 3)
            t = v[idx]
            face = np.cross(t[:, 1] - t[:, 0], t[:, 2] - t[:, 0])
            bad_normals += int((np.einsum("ij,ikj->ik", face, nrm[idx]) <= 0).sum())
            nodes[n["name"]] = signed_volume(t)
    return nodes, bad_normals


def main_hull(path):
    """Hand-made `main` collider spanning the ground footprint (CoACD's largest piece is the cab alone => unsupported COM)."""
    g = cp.Gltf(str(path), lambda rl: sys.exit("external buffer"))
    lo, hi = np.array([-1.15, 0.55, -1.2 - HUB_Z]) + [0, SHIFT[1], 0], np.array([1.15, 0.85, 4.4 - HUB_Z]) + [0, SHIFT[1], 0]
    points, faces = cp.box(lo.tolist(), hi.tolist())
    positions, indices = cp.triangulate(points, faces)
    mesh = g.add_mesh("collider_chassis", positions, indices, [len(f) - 2 for f in faces])
    node = {"name": "collider_chassis", "mesh": mesh, "extras": {cp.HIDDEN: True}}
    cp.set_role(node, "collider", None, name="chassis", main=True)
    g.add_node(node, g.by_name(path.stem))
    g.save(str(path), None)


# ---------------------------------------------------------------- def / data

def hilux_display():
    d = json.loads((BUILTIN / "combinedassault/combinedassault/vehicles/toyota_hilux.json").read_text())
    return d["display"]["engine"], d["display"]["cabin_muffle"]


def write_def(vid, spec, info, out_pack):
    wheels = info["wheels"]
    n = len(wheels)
    mass = spec["mass"]
    radius = float(np.mean([w["radius"] for w in wheels.values()]))
    k = mass * G / n / SAG
    c = 2 * ZETA * math.sqrt(k * mass / n)
    scale = radius / 0.4516
    parts = [
        {"id": "driver", "name": f"part.{NS}.{vid}.driver", "type": f"{NS}:generic", "is_seat": True, "crew_roles": ["driver"],
         "pose": "drive"},
        {"id": "passenger", "name": f"part.{NS}.{vid}.passenger", "type": f"{NS}:generic", "is_seat": True,
         "crew_roles": ["commander"], "pose": "sit"},
        {"id": "rear_left", "name": f"part.{NS}.{vid}.rear_left", "type": f"{NS}:generic", "is_seat": True,
         "crew_roles": ["commander"], "pose": "sit"},
        {"id": "rear_right", "name": f"part.{NS}.{vid}.rear_right", "type": f"{NS}:generic", "is_seat": True,
         "crew_roles": ["commander"], "pose": "sit"},
    ]
    if "turret" in info:
        x_rot_min, x_rot_max = -info["server"]["Seats"][2]["MaxPitch"], -info["server"]["Seats"][2]["MinPitch"]
        yaw, pitch = info["server"]["PassengerWeaponStationTurnSpeed"]
        parts.insert(0, {
            "id": "turret", "name": f"part.{NS}.{vid}.turret", "type": f"{NS}:weapon", "crew_roles": ["gunner"],
            "max_health": 120, "component": "barrel", "render_bone": "turret", "pose": "stand",
            "operator_on_weapon_unit": False, "optical_sight_type": "optical_scope", "crosshair_style": "cross", "zoom_max": 3,
            "rot_info": {"x_rot_speed": round(pitch / 20, 3), "y_rot_speed": round(yaw / 20, 3), "x_rot_min": x_rot_min,
                         "x_rot_max": x_rot_max, "need_power": False},
            "weapons": [f"{NS}:spg9"], "protect_passenger": False})
    for wid in sorted(wheels):
        parts.append({"id": wid, "name": wid, "type": f"{NS}:suspension", "max_health": 40, "is_seat": False,
                      "spring_stiffness": round(k, -1), "damping": round(c, -1), "rest_length": round(0.388 * scale, 3),
                      "max_compression": round(0.388 * scale, 3), "max_extension": round(0.31 * scale, 3)})
    loaded = mass + 7
    engine, muffle = hilux_display()
    d = {
        "type": f"{NS}:wheeled_vehicle",
        "attributes": {"brake_force": round(loaded * 5), "forward_force": round(loaded * 5.5),
                       "backward_force": round(loaded * 2.8), "max_speed_forward": 1.81, "max_speed_backward": 0.2,
                       "steer_fade_speed": 0.78, "turn_step": 0.25, "max_turn": 2.5, "engine_power": 110},
        "max_health": spec["health"],
        "model": f"{NS}:models/ground/{vid}/{vid}.glb",
        "parts": parts,
        "physics_info": {"mass": mass},
        "view_info": {"third_person_distance": 8},
        "energy_info": {"energy_capacity": FUEL, "energy_consumption_per_tick": FUEL / 72000},
        "display": {"icon": f"{NS}:textures/slot/{vid}.png", "controller": f"{NS}:{vid}_controller", "engine": engine,
                    "cabin_muffle": muffle, "tab_index": spec["tab"]},
        "interactions": {"fuel_cap": {"node": "fuel_cap", "actions": [{"type": f"{NS}:refuel"}]}},
    }
    if "turret" not in info:
        d["mount_zones"] = [{"id": "bed", "min": [-0.45, round(0.78 + SHIFT[1], 3), round(-0.9 - HUB_Z, 3)],
                             "max": [0.45, round(0.78 + SHIFT[1], 3), round(1.0 - HUB_Z, 3)], "slots": 2,
                             "accepts": ["#tripod", "#mortar"]}]
    path = Path(out_pack) / NS / NS / "vehicles" / f"{vid}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(d, indent=4) + "\n")
    names = sorted(wheels)
    front = [x for x in names if x.startswith("wheel_0")]
    ctrl = {"name": f"{vid}_controller", "parameters": {}, "graph": {"type": "bone_binding", "special_bindings": [
        {"bones": names, "source": "driven_wheel_rotation", "axis": "x", "param": round(radius, 3)},
        {"bones": front, "source": "steering_angle", "axis": "y", "multiplier": 1.0, "min": -30.0, "max": 30.0}]}}
    cpath = Path(out_pack) / "assets" / NS / "animation_controllers" / f"{vid}_controller.json"
    cpath.parent.mkdir(parents=True, exist_ok=True)
    cpath.write_text(json.dumps(ctrl, indent=4) + "\n")
    recipe = json.loads((BUILTIN / "data/combinedassault/recipe/toyota_hilux.json").read_text())
    extra = 1.5 if "turret" in info else 1.2
    for m in recipe["materials"]:
        m["count"] = int(round(m["count"] * extra))
    recipe["result"]["components"]["minecraft:custom_data"]["CombinedAssaultId"] = f"{NS}:{vid}"
    recipe["printingTime"] = int(recipe["printingTime"] * extra)
    rpath = Path(out_pack) / "data" / NS / "recipe" / f"{vid}.json"
    rpath.parent.mkdir(parents=True, exist_ok=True)
    rpath.write_text(json.dumps(recipe, indent=4) + "\n")
    lang = {f"entity.{NS}.{vid}": spec["title"], f"part.{NS}.{vid}.driver": "driver",
            f"part.{NS}.{vid}.passenger": "passenger", f"part.{NS}.{vid}.rear_left": "rear left",
            f"part.{NS}.{vid}.rear_right": "rear right"}
    if "turret" in info:
        lang[f"part.{NS}.{vid}.turret"] = "Gunner (73 mm)"
    (Path(out_pack) / f"lang_{vid}.json").write_text(json.dumps(lang, indent=2) + "\n")
    return d


# ---------------------------------------------------------------- pipeline

def run(cmd):
    print("+", " ".join(map(str, cmd)), flush=True)
    subprocess.run(cmd, check=True, cwd=ROOT)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("bvp")
    ap.add_argument("out")
    ap.add_argument("ids", nargs="*")
    ap.add_argument("--no-hulls", action="store_true")
    ap.add_argument("--no-cull", action="store_true")
    args = ap.parse_args()
    out = Path(args.out).resolve()
    mesh_cull.PACK = str(out)
    for vid in args.ids or VARIANTS:
        spec = VARIANTS[vid]
        path, info = build_glb(vid, spec, args.bvp, out)
        write_def(vid, spec, info, out)
        print(vid, json.dumps(info["stats"]))
        volumes, bad = verify(path)
        print("  signed volume per drawn node (all > 0 required):", {k: round(v, 3) for k, v in sorted(volumes.items())})
        print(f"  triangles whose vertex normal opposes the winding: {bad}")
        assert bad == 0 and all(v > 0 for v in volumes.values())
        for wid, w in sorted(info["wheels"].items()):
            print(f"  {wid}: hub {np.round(w['hub'], 3).tolist()} r {w['radius']:.3f} width {w['width']:.3f}")
        if not args.no_hulls:
            py = str(VENV_PYTHON)
            run([py, "tools/gen_hulls.py", vid, "--pack", str(out), "--budget", "14"])
            main_hull(path)
        if not args.no_cull:
            boxes = [np.concatenate([np.array(b[:3]) + SHIFT, np.array(b[3:]) + SHIFT]) for b in EYE_BOXES]
            before, after = mesh_cull.cull_glb(str(path), str(path), boxes)
            print(f"{vid}: drawn triangles {before} -> {after}")
        (out / "assets" / NS / "textures/slot").mkdir(parents=True, exist_ok=True)
        run([sys.executable, "tools/model_icon.py", "--pack", str(out), f"{NS}:{vid}"])


if __name__ == "__main__":
    main()

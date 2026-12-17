#!/usr/bin/env python3
"""Stage the low-poly Valkyrie (valkyrie_lowpoly/valkyrie.glb + .png, sealed hull baked in Blender) as `valkyrie`.

    python3 tools/internal/stage_valkyrie.py      (from the repo root)

Writes models/aircraft/valkyrie/valkyrie.glb + textures/aircraft/valkyrie/valkyrie.png: body mesh, three skid legs
(clip `landing_gear` lifts them into the hull), part frames, leg markers, sockets, lights, HUD pane. Then, in order
(each rewrites the glb; a restage needs all of them again):

    ~/.cache/combinedassault-hulls/bin/python tools/gen_hulls.py valkyrie --nodes body
    python3 tools/aircraft_hits.py wings valkyrie --cut 4.5
    python3 tools/aircraft_hits.py hit valkyrie hit_engine --system engine --box=-2.6,2.2,-8.0,2.6,3.4,-4.5
    python3 tools/aircraft_hits.py hit valkyrie hit_fuel_fuselage --system fuel --box=-1.2,1.6,-3.5,1.2,2.6,1.5
    python3 tools/aircraft_hits.py hit valkyrie hit_fuel_wing_left --system fuel --side left --parent wing_left --box=4.7,1.85,-4.0,5.6,2.0,-1.0
    python3 tools/aircraft_hits.py hit valkyrie hit_fuel_wing_right --system fuel --side right --parent wing_right --box=-5.6,1.85,-4.0,-4.7,2.0,-1.0
    python3 tools/aircraft_hits.py hit valkyrie hit_ammo_drum --system ammo --box=0.2,1.5,6.2,1.0,2.0,7.4
    python3 tools/model_icon.py valkyrie

Frame: source already +Y up, nose +Z, port +X, belly 1.0 above the origin (= ground under the skids).
"""
import os
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
import convert_pack  # noqa: E402
import glb  # noqa: E402
import mqo  # noqa: E402

SRC = "valkyrie_lowpoly"
PACK = "src/main/resources/combinedassault_packs/combinedassault"
NS = "combinedassault"
MODEL = os.path.join(PACK, "assets", NS, "models", "aircraft", "valkyrie", "valkyrie.glb")
TEXTURE = os.path.join(PACK, "assets", NS, "textures", "aircraft", "valkyrie", "valkyrie.png")

# Skid legs: (node, x, z). Mains behind the centre of mass, nose leg under the cockpit.
LEGS = [("gear_nose", 0.0, 6.0), ("gear_l", 2.5, -1.5), ("gear_r", -2.5, -1.5)]
PAD = (0.22, 0.10, 0.45)  # half width, height, half length
STRUT = 0.08
GEAR_SECONDS = 1.5
STRUT_RGB, PAD_RGB = (72, 74, 79), (36, 36, 40)
SWATCH = 8  # texels per colour cell

SIGHT = np.array([0.0, 1.5, 7.6])  # chin sensor, inside the skin: single-sided hull culled => clear all round (as f35a)
SEAT = np.array([0.0, 2.3, 7.4])  # rider eye, inside the hull
EYE_Z, EYE_CLEAR = 7.6, 0.3  # first-person eye: this far above the canopy skin
HUD = (0.38, 0.081, 0.095)  # ahead of the eye, half width, half height
CANNON = np.array([0.6, 1.3, 8.0])
MISSILE, MISSILE_X = np.array([0.0, 1.5, -1.5]), 5.6
BOMB, BOMB_X, BOMB_Z = np.array([0.0, 0.9, 0.5]), 1.0, 0.9
FLARE, FLARE_X = np.array([0.0, 2.0, -7.4]), 0.44
COM, PIVOT = (0.0, 2.4, -0.6), (0.0, 2.4, 0.0)


def source_mesh():
    doc, blob = glb.read(os.path.join(SRC, "valkyrie.glb"))

    def acc(i):
        a = doc["accessors"][i]
        v = doc["bufferViews"][a["bufferView"]]
        n = {"SCALAR": 1, "VEC2": 2, "VEC3": 3}[a["type"]]
        dt = {5126: "<f4", 5125: "<u4", 5123: "<u2"}[a["componentType"]]
        return np.frombuffer(blob, dt, a["count"] * n, v.get("byteOffset", 0) + a.get("byteOffset", 0)).reshape(-1, n)

    prims = doc["meshes"][0]["primitives"]
    assert len(doc["meshes"]) == 1 and len(prims) == 1, "one mesh, one primitive"
    idx = acc(prims[0]["indices"]).reshape(-1).astype(np.int64)
    at = prims[0]["attributes"]
    return acc(at["POSITION"])[idx].astype(float), acc(at["NORMAL"])[idx].astype(float), \
        acc(at["TEXCOORD_0"])[idx].astype(float)


def heights(tris, x, z):
    """Sorted y where the vertical line through (x, z) meets the skin."""
    a, b, c = tris[:, 0], tris[:, 1], tris[:, 2]
    d = (b[:, 2] - c[:, 2]) * (a[:, 0] - c[:, 0]) + (c[:, 0] - b[:, 0]) * (a[:, 2] - c[:, 2])
    ok = np.abs(d) > 1e-12
    d = np.where(ok, d, 1.0)
    u = ((b[:, 2] - c[:, 2]) * (x - c[:, 0]) + (c[:, 0] - b[:, 0]) * (z - c[:, 2])) / d
    v = ((c[:, 2] - a[:, 2]) * (x - c[:, 0]) + (a[:, 0] - c[:, 0]) * (z - c[:, 2])) / d
    hit = ok & (u >= 0) & (v >= 0) & (u + v <= 1)
    return np.sort(u[hit] * a[hit, 1] + v[hit] * b[hit, 1] + (1 - u[hit] - v[hit]) * c[hit, 1])


def swatch(uv):
    """Paint two flat cells into unused atlas space; return their uv centres (strut, pad)."""
    img = Image.open(os.path.join(SRC, "valkyrie.png")).convert("RGBA")
    w, h = img.size
    used = np.zeros((h, w), bool)
    for t in uv.reshape(-1, 3, 2) * [w, h]:
        lo = np.maximum(np.floor(t.min(0)).astype(int) - 3, 0)
        hi = np.minimum(np.ceil(t.max(0)).astype(int) + 3, [w - 1, h - 1])
        xs, ys = np.meshgrid(np.arange(lo[0], hi[0] + 1) + 0.5, np.arange(lo[1], hi[1] + 1) + 0.5)
        e = [(t[(k + 1) % 3, 0] - t[k, 0]) * (ys - t[k, 1]) - (t[(k + 1) % 3, 1] - t[k, 1]) * (xs - t[k, 0])
             for k in range(3)]
        inside = ((e[0] >= 0) & (e[1] >= 0) & (e[2] >= 0)) | ((e[0] <= 0) & (e[1] <= 0) & (e[2] <= 0))
        used[lo[1]:hi[1] + 1, lo[0]:hi[0] + 1] |= inside
    grown = used.copy()
    for _ in range(4):  # keep clear of island bleed
        g = grown.copy()
        g[1:] |= grown[:-1]; g[:-1] |= grown[1:]; g[:, 1:] |= grown[:, :-1]; g[:, :-1] |= grown[:, 1:]
        grown = g
    bw, bh = 2 * SWATCH, SWATCH
    total = np.pad(grown.astype(np.int32).cumsum(0).cumsum(1), ((1, 0), (1, 0)))
    block = total[bh:, bw:] - total[:-bh, bw:] - total[bh:, :-bw] + total[:-bh, :-bw]
    free = np.argwhere(block == 0)
    assert len(free), "no free atlas block for the gear swatch"
    y, x = free[0]
    px = np.asarray(img).copy()
    px[y:y + bh, x:x + SWATCH] = STRUT_RGB + (255,)
    px[y:y + bh, x + SWATCH:x + bw] = PAD_RGB + (255,)
    os.makedirs(os.path.dirname(TEXTURE), exist_ok=True)
    Image.fromarray(px, "RGBA").save(TEXTURE)
    cy = (y + bh / 2) / h
    return ((x + SWATCH / 2) / w, cy), ((x + SWATCH * 1.5) / w, cy)


def boxes(parts):
    """[(lo, hi, uv)] -> unindexed flat-shaded pos, nrm, uv."""
    pos, nrm, uvs = [], [], []
    for lo, hi, uv in parts:
        points, faces = mqo.box(lo, hi)
        points = np.asarray(points, float)
        for f in faces:
            n = np.cross(points[f[1]] - points[f[0]], points[f[2]] - points[f[0]])
            n /= np.linalg.norm(n)
            for k in (1, 2):
                for i in (f[0], f[k], f[k + 1]):
                    pos.append(points[i]); nrm.append(n); uvs.append(uv)
    return np.array(pos), np.array(nrm), np.array(uvs)


def main():
    os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
    pos, nrm, uv = source_mesh()
    tris = pos.reshape(-1, 3, 3)
    strut_uv, pad_uv = swatch(uv)

    w = mqo.GltfWriter(None, f"{NS}:textures/aircraft/valkyrie/valkyrie.png", "tools/internal/stage_valkyrie.py")
    root = w.node("valkyrie")
    w.node("body", mesh=w.mesh("body", pos, nrm, uv), parent=root)

    legs, clip = [], []
    for name, x, z in LEGS:
        # Both sides measured: the baked hull is mirror-symmetric only to a few cm, the legs exactly.
        foot = [(s * (x + dx), z + dz) for s in (1, -1) for dx in (-PAD[0], 0, PAD[0]) for dz in (-PAD[2], 0, PAD[2])]
        belly = round(min(heights(tris, s * x, z)[0] for s in (1, -1)), 2)
        lift = round(max(heights(tris, fx, fz)[0] for fx, fz in foot) + 0.05, 2)  # pad wholly above the belly skin
        top = belly + 0.1
        assert top + lift < min(heights(tris, s * x, z)[-1] for s in (1, -1)) - 0.05, f"{name}: strut through the top"
        mesh = w.mesh(name, *boxes([
            ((-PAD[0], 0, -PAD[2]), (PAD[0], PAD[1], PAD[2]), pad_uv),
            ((-0.12, PAD[1], -0.2), (0.12, 0.3, 0.2), strut_uv),
            ((-STRUT, 0.3, -STRUT), (STRUT, top, STRUT), strut_uv)]))
        w.node(name, (x, 0, z), mesh, root)
        legs.append((name, x, z, belly))
        clip.append((name, "translation", [0.0, GEAR_SECONDS], [[x, 0, z], [x, lift, z]]))
        print(f"{name}: belly {belly:.2f}, lift {lift:.2f}")

    eye = np.array([0.0, heights(tris, 0.0, EYE_Z)[-1] + EYE_CLEAR, EYE_Z])
    ahead, hw, hh = HUD
    quad = np.array([[hw, -hh, ahead], [-hw, -hh, ahead], [-hw, hh, ahead], [hw, hh, ahead]]) + eye
    quad_uv = np.array([[0, 1], [1, 1], [1, 0], [0, 0]], float)
    order = [0, 1, 2, 0, 2, 3]
    hud = w.mesh("screen_hud", quad[order], np.tile([0.0, 0.0, -1.0], (6, 1)), quad_uv[order], material="screen_hud")
    w.doc["materials"][w.material("screen_hud")] = {
        "name": "screen_hud", "doubleSided": True, "alphaMode": "BLEND", "extras": {"textureSlot": "screen_hud"},
        "pbrMetallicRoughness": {"baseColorFactor": [0.8, 0.8, 0.8, 1], "metallicFactor": 0, "roughnessFactor": 0.5}}
    w.node("screen_hud", mesh=hud, parent=root)
    w.doc["buffers"][0].pop("extras", None)
    os.makedirs(os.path.dirname(MODEL), exist_ok=True)
    w.write(MODEL, None, {"staged_by": "tools/internal/stage_valkyrie.py", "source": "valkyrie_lowpoly/valkyrie.glb"})
    mqo.append_clip(MODEL, None, "landing_gear", clip)

    g = convert_pack.Gltf(MODEL, None)
    body = g.by_name("valkyrie")
    convert_pack.set_role(g.nodes[body], "body")

    def add(label, parent, at, role, iface=None, rotation=None, scale=None, mesh=None, hidden=True, **data):
        """Node at model-frame `at` under `parent` (frames here are unrotated)."""
        local = np.asarray(at, float) - g.world(parent)[:3, 3]
        node = {"name": label}
        if np.abs(local).max() > 1e-9:
            node["translation"] = [round(float(v), 4) for v in local]
        if rotation is not None:
            node["rotation"] = list(rotation)
        if scale is not None:
            node["scale"] = list(scale)
        if mesh is not None:
            node["mesh"] = mesh
        if hidden:
            node["extras"] = {convert_pack.HIDDEN: True}
        convert_pack.set_role(node, role, iface, **data)
        return g.add_node(node, parent)

    sight = add("sighting_system", body, SIGHT, "part", "sighting_system", hidden=False,
                x_rot_min=0, x_rot_max=80, y_rot_min=-60, y_rot_max=60)
    add("socket_seat_sighting_system", sight, SEAT, "seat", "sighting_system")
    add("socket_view_sighting_system", sight, eye, "view", "sighting_system")
    add("socket_sight_sighting_system", sight, SIGHT + [0, 0, 0.5], "sight", "sighting_system")

    def weapon(pid, at, bolts, barrel, system_on_part=False):
        part = add(pid, body, at, "part", pid, hidden=False, **({"system": "barrel"} if system_on_part else {}))
        pitch = add(pid + "_barrel", part, at, "pitch", pid, hidden=False,
                    **({} if system_on_part else {"system": "barrel"}))
        for i, offset in enumerate(bolts):
            add(f"socket_bolt_{pid}_{i}", pitch, np.asarray(at) + offset, "bolt", pid, scale=[1, 1, barrel], index=i)

    weapon("auto_cannon", CANNON, [(0, 0, 0)], 0.264, system_on_part=True)
    weapon("ir_missile", MISSILE, [(MISSILE_X, 0, 0), (-MISSILE_X, 0, 0)], 0.088)
    weapon("guided_bomb", BOMB, [(BOMB_X, 0, BOMB_Z), (-BOMB_X, 0, BOMB_Z), (BOMB_X, 0, -BOMB_Z),
                                 (-BOMB_X, 0, -BOMB_Z)], 0.088)
    weapon("decoy_flare", FLARE, [(FLARE_X, 0, 0), (-FLARE_X, 0, 0)], 0.088)

    gear = add("landing_gear", body, (0, 0, 0), "part", "landing_gear", hidden=False)
    for k, (name, x, z, belly) in enumerate(legs):
        points, faces = convert_pack.box((x - PAD[0], 0.0, z - PAD[2]), (x + PAD[0], belly, z + PAD[2]))
        positions, indices = convert_pack.triangulate(points, faces)
        mesh = g.add_mesh(f"collider_landing_gear_{k}", positions, indices, [len(f) - 2 for f in faces])
        add(f"collider_landing_gear_{k}", gear, (0, 0, 0), "collider", mesh=mesh, solid=False, name="landing_gear")

    add("socket_center_of_mass", body, COM, "center_of_mass")
    add("socket_pivot", body, PIVOT, "pivot")
    add("socket_camera", body, (0, 5, 0), "camera")
    add("socket_camera_zoomed", body, (0, 6, 0), "camera_zoomed")
    tip = pos[np.argmax(pos[:, 0])]
    for i, s in enumerate((1, -1)):
        add(f"socket_vortex_{i}", body, tip * [s, 1, 1], "vortex", index=i)
    add("socket_light_nav_l", body, tip, "light", rotation=[0, 0.574, 0, 0.819], kind="nav", color="#ff1a1a")
    add("socket_light_nav_r", body, tip * [-1, 1, 1], "light", rotation=[0, -0.574, 0, 0.819], kind="nav",
        color="#1aff40")
    tail_z = -7.5
    add("socket_light_nav_tail", body, (0, heights(tris, 0.0, tail_z)[-1] + 0.05, tail_z), "light",
        rotation=[0, 1, 0, 0], kind="nav")
    add("socket_light_taxi", body, (0, heights(tris, 0.0, 6.6)[0] - 0.05, 6.6), "light",
        rotation=[0.087, 0, 0, 0.996], kind="taxi")
    g.save(MODEL, None)
    print("eye", np.round(eye, 3).tolist(), "wing tip", np.round(tip, 3).tolist())
    print(MODEL)


if __name__ == "__main__":
    main()

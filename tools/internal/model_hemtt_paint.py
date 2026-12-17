#!/usr/bin/env python3
"""Paints the M983's sheet from model_hemtt.py's work dir and splices its meshes and screens into the source rig.

    python tools/internal/model_hemtt_paint.py <work dir> [--out <dir>]

The painter (decals, lettering, AO) is the riverine's; only the paint field and the splice are the truck's own.
"""
import argparse
import json
import math
import os
import subprocess
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [HERE, os.path.dirname(HERE)]
import glb  # noqa: E402
import interior_m1a2_paint as P  # noqa: E402
import model_riverine_paint as R  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(HERE))
PACK = os.path.join(ROOT, "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault")
MODEL = os.path.join(PACK, "models/ground/m983/m983.glb")
TEXTURES = os.path.join(PACK, "textures/ground/m983")
SHEET = "m983_hemtt_basecolor_512.png"      # the pack's existing name, whatever the size


GREEN, BROWN, DARK = np.array((88.0, 98, 66)), np.array((92.0, 73, 54)), np.array((40.0, 42, 38))
# no black under the stencils: (x, y, z, radius)
CLEAR = ((1.22, 1.55, 3.78, 0.42), (-1.22, 1.55, 3.78, 0.42), (0.0, 1.73, 4.48, 0.62), (1.2, 1.95, 1.14, 0.26), (-1.22, 0.98, -0.06, 0.30))


def camo_field(p):
    """Three-colour woodland: big soft-cornered patches in the truck's own space, so they run on from panel to panel."""
    q = p * np.array((0.95, 1.25, 0.80)) / 0.62
    q = q + np.stack([R.vnoise(q * 1.7 + 9.0, 61 + k) - 0.5 for k in range(3)], axis=1) * 0.75
    black = R.vnoise(q + 3.1, 71) + 0.22 * (R.vnoise(q * 2.3, 72) - 0.5)
    brown = R.vnoise(q * 0.92 + 41.3, 73) + 0.22 * (R.vnoise(q * 2.1, 74) - 0.5)
    for x, y, z, r in CLEAR:            # the black thins out towards a stencil, with the pattern's own ragged edge
        black = black - 0.30 * np.clip(1.7 - np.sqrt(((p - (x, y, z)) ** 2).sum(axis=1)) / r, 0, 1)
    out = np.tile(GREEN, (len(p), 1))
    out[brown > 0.625] = BROWN
    out[black > 0.600] = DARK
    return out


def carc_field(style, p, spec):
    """CARC with a little unevenness: sun-faded tops, road dust low down, run-off streaks."""
    base = camo_field(p) if style == "camo" else np.array(spec["c"], float)
    out = base + ((R.vnoise(p * 5.0, 41) - 0.5) * 8 + (R.vnoise(p * 23.0, 42) - 0.5) * 4)[:, None]
    fade = np.clip((p[:, 1] - 2.1) / 0.5, 0, 1)
    out = out + fade[:, None] * np.array((6.0, 6.0, 4.0))
    streak = R.vnoise(p * np.array((11.0, 1.4, 11.0)), 43)
    out = out * (1 - 0.09 * np.clip((streak - 0.66) / 0.2, 0, 1))[:, None]
    dust = np.clip((1.25 - p[:, 1]) / 0.85, 0, 1) * (0.35 + 0.65 * R.vnoise(p * 4.0, 44))
    out = out * (1 - 0.42 * dust)[:, None] + np.array((126.0, 110, 82)) * (0.42 * dust)[:, None]
    return np.clip(out * spec.get("tint", 1.0), 0, 255)


def d_seams(canvas, nu, nv):
    """Panel joints: nu by nv sheets."""
    w, h = canvas.W / 2, canvas.H / 2
    cuts = [((-w + 2 * w * k / nu, -h), (-w + 2 * w * k / nu, h)) for k in range(1, nu)]
    cuts += [((-w, -h + 2 * h * k / nv), (w, -h + 2 * h * k / nv)) for k in range(1, nv)]
    for a, b in cuts:
        canvas.line([a, b], (26, 28, 23), P.S * 1.1)


def field(style, p, spec):
    if style in ("carc", "camo"):
        return carc_field(style, p, spec)
    if style == "tread":
        # raised chequer plate in the face's own colour
        pitch = 0.055
        u, v = p[:, 0] / pitch, p[:, 2] / pitch
        i, j = np.floor(u), np.floor(v)
        fu, fv = u - i - 0.5, v - j - 0.5
        sign = np.where((i + j) % 2 == 0, 1.0, -1.0)
        a, b = (fu + sign * fv) * 0.7071, (fv - sign * fu) * 0.7071
        bump = (a / 0.40) ** 2 + (b / 0.14) ** 2 < 1
        grime = (R.vnoise(p * 7.0, 51) - 0.5) * 10 + (R.vnoise(p * 1.6, 52) - 0.5) * 14
        out = np.array(spec["c"], float) * spec.get("tint", 1.0) + grime[:, None]
        return np.clip(out + np.where(bump, np.where(fv > 0.02, 20.0, np.where(fv < -0.1, -16.0, 9.0)), 0.0)[:, None], 0, 255)
    raise ValueError(style)


# drawn node -> (parent group in the rig, material)
PAINT, DECOR, SCREENGLASS, WINDOW = "paint", "paint_decor", "windshield", "window"
NODES = {
    "CHASSIS": ("01_CHASSIS", PAINT), "CAB_SHELL": ("03_CAB_SHELL", PAINT), "CAB_LINING": ("08_CAB_INTERIOR", DECOR),
    "GLASS_SCREEN": ("05_WINDSCREEN", SCREENGLASS), "GLASS_REAR": ("03_CAB_SHELL", WINDOW),
    "GLASS_DOOR_L": ("06_CAB_DOOR_L", WINDOW), "GLASS_DOOR_R": ("06_CAB_DOOR_R", WINDOW),
    "DOOR_L": ("06_CAB_DOOR_L", PAINT), "DOOR_R": ("06_CAB_DOOR_R", PAINT), "FASCIA": ("04_FRONT_FASCIA", PAINT),
    "MIRROR_L": ("07_MIRROR_STEP_L", PAINT), "MIRROR_R": ("07_MIRROR_STEP_R", PAINT),
    "ENGINE": ("10_ENGINE_ENCLOSURE", PAINT), "EXHAUST": ("11_INTAKE_EXHAUST", PAINT), "TANKS": ("12_TANKS_AND_LOCKERS", PAINT),
    "SPARE": ("13_SPARE_TIRE_DECK", PAINT), "FENDERS": ("14_FENDER_REAR_L", PAINT), "FIFTH": ("15_FIFTH_WHEEL", PAINT),
    "REAR": ("16_REAR_BUMPER", PAINT), "DASH": ("08_CAB_INTERIOR", DECOR), 
    "COLUMN": ("08_CAB_INTERIOR", DECOR), "SEATS": ("08_CAB_INTERIOR", DECOR), "CAB_FITTINGS": ("08_CAB_INTERIOR", DECOR),
}


def frame(z_axis):
    """Columns x, y, z of a node whose z is `z_axis` and whose x stays athwart."""
    z = np.asarray(z_axis, float) / np.linalg.norm(z_axis)
    x = np.array((1.0, 0.0, 0.0))
    return np.column_stack([x, np.cross(z, x), z])


def quat(r):
    w = math.sqrt(max(0, 1 + r[0, 0] + r[1, 1] + r[2, 2])) / 2
    return [float((r[2, 1] - r[1, 2]) / (4 * w)), float((r[0, 2] - r[2, 0]) / (4 * w)), float((r[1, 0] - r[0, 1]) / (4 * w)), float(w)]


META = {}
# moving controls: node -> (pivot in the truck's frame, rest rotation of its mount); filled from the model's meta.json
PIVOTS = {}
SCREENS = {}


def measure(work):
    """What the model script laid out: wheel nodes, pivots and the panels the screens lie on."""
    with open(os.path.join(work, "meta.json")) as f:
        m = json.load(f)
    NODES.update({name: ("02_" + name, PAINT) for name in m["wheels"]})
    PIVOTS.update({"PEDAL_BRAKE": (m["pedals"]["PEDAL_BRAKE"], None), "PEDAL_GAS": (m["pedals"]["PEDAL_GAS"], None),
                   "PARK_LEVER": (m["park"], None), "STEER_WHEEL": (m["wheel_at"], frame(m["wheel_axis"]))})
    (x0, x1), lo, hi = m["dash"]
    edge = (1 - (x1 - x0) * 139 / 345 / math.dist(lo, hi)) / 2              # the layout is wider than the panel
    SCREENS["dash"] = panel(x0, x1, lo, hi, 0.0085, edge)
    (x0, x1), lo, hi = m["centre"]
    SCREENS["switches"] = panel(x0 + 0.006, x1 - 0.006, lo, hi, 0.003, 0.02)
    lo, hi = m["shelf"]
    tall = math.dist(lo, hi) * 0.90
    SCREENS["gear"] = panel(0.065, 0.065 + tall * 82 / 120, lo, hi, 0.003, 0.05)
    lo, hi = m["passenger"]
    edge = (1 - 0.17 / math.dist(lo, hi)) / 2
    SCREENS["radio"] = panel(-0.74, -0.38, lo, hi, 0.0265, edge)
    eye = {int(k): v for k, v in m["eye"].items()}
    for k, (x, y, z) in eye.items():
        SOCKETS["socket_view_seat%d" % k] = (x, y, z)
        SOCKETS["socket_seat_seat%d" % k] = (x, y + 0.01, z)
    META.update(m)


def panel(x0, x1, lo, hi, proud=0.003, edge=0.0):
    """A quad on the face running from lo (z, y) up to hi, as its viewer sees it: top left (port), then clockwise;
    `edge`: the share of its height left free at the top and at the bottom."""
    a, b = np.array((lo[1], lo[0]), float), np.array((hi[1], hi[0]), float)
    lo, hi = a + (b - a) * edge, b - (b - a) * edge
    up = np.array((0.0, hi[0] - lo[0], hi[1] - lo[1]))
    out = np.array((0.0, up[2], -up[1])) / np.linalg.norm(up)
    at = lambda x, e: np.array((x, e[0], e[1])) + out * proud
    return [at(x1, hi), at(x0, hi), at(x0, lo), at(x1, lo)]


def hull(points):
    """Convex hull of a few points as outward triangles; each flat face fanned from one corner."""
    pts = np.unique(np.round(np.array(points, float), 6), axis=0)
    centre = pts.mean(axis=0)
    faces = {}
    n = len(pts)
    for i in range(n):
        for j in range(i + 1, n):
            for k in range(j + 1, n):
                normal = np.cross(pts[j] - pts[i], pts[k] - pts[i])
                size = np.linalg.norm(normal)
                if size < 1e-9:
                    continue
                normal = normal / size
                if normal @ (pts[i] - centre) < 0:
                    normal = -normal
                off = (pts - pts[i]) @ normal
                if off.max() < 1e-5:
                    on = tuple(np.flatnonzero(off > -1e-5))
                    faces[on] = normal
    tris = []
    for on, normal in faces.items():
        ring = pts[list(on)]
        mid = ring.mean(axis=0)
        e1 = ring[0] - mid
        e1 = e1 / np.linalg.norm(e1)
        e2 = np.cross(normal, e1)
        order = np.argsort(np.arctan2((ring - mid) @ e2, (ring - mid) @ e1))
        ring = ring[order]
        tris += [(ring[0], ring[k], ring[k + 1]) for k in range(1, len(ring) - 1)]
    return np.array(tris)


# the rig's collision pieces whose parts kept their shape (by the node they were generated from)
KEPT = ("01_CHASSIS_mesh", "14_FENDER_FRONT_L_mesh", "14_FENDER_FRONT_R_mesh", "14_FENDER_REAR_L_mesh", "14_FENDER_REAR_R_mesh",
        "16_REAR_BUMPER_mesh")


def splice(work, out_path):
    doc, blob = glb.read(os.path.join(work, "source.glb"))
    blob = bytearray(blob)
    data = np.load(os.path.join(work, "mesh.npz"))
    names = {n["name"]: i for i, n in enumerate(doc["nodes"])}
    materials = doc["materials"]
    body = next(k for k, m in enumerate(materials) if m["name"].endswith("olive paint"))
    materials[body]["doubleSided"] = False
    texture = materials[body]["pbrMetallicRoughness"]["baseColorTexture"]["index"]
    # one colour sheet and nothing else: the old shine map was laid on the old texels, and a second band of maps would
    # push the sheet's three damage tiles past GemRender's atlas
    materials[body]["pbrMetallicRoughness"] = {"baseColorTexture": {"index": texture}, "metallicFactor": 0, "roughnessFactor": 0.85}
    doc["textures"] = [doc["textures"][texture]]
    doc["images"] = [doc["images"][doc["textures"][0]["source"]]]
    doc["textures"][0].update(source=0, sampler=0)
    doc["samplers"] = [{"magFilter": 9728, "minFilter": 9984}]
    materials[body]["pbrMetallicRoughness"]["baseColorTexture"] = {"index": 0}
    for m in materials:
        if "glass" in m["name"]:
            m["pbrMetallicRoughness"].pop("baseColorTexture", None)
    materials.append(dict(json.loads(json.dumps(materials[body])), name="M983_HEMTT | paint_decor"))
    where = {PAINT: body, DECOR: len(materials) - 1,
             SCREENGLASS: next(k for k, m in enumerate(materials) if m["name"].endswith("_armor:windshield")),
             WINDOW: next(k for k, m in enumerate(materials) if m["name"].endswith("_armor:window"))}
    for k in (where[SCREENGLASS], where[WINDOW]):
        materials[k]["pbrMetallicRoughness"]["baseColorFactor"] = [0.46, 0.58, 0.60, 0.13]
    plain = next(k for k, m in enumerate(materials) if m["name"].endswith("transparent glass"))
    materials[plain]["pbrMetallicRoughness"]["baseColorFactor"] = [0.46, 0.58, 0.60, 0.13]

    # every drawn mesh of the old rig goes; its group nodes stay
    for node in doc["nodes"]:
        if node["name"].endswith("_mesh") and not node["name"].startswith(("collider", "hit_")):
            node["drop"] = True

    def child(parent, name, **keys):
        doc["nodes"].append(dict({"name": name}, **keys))
        names[name] = len(doc["nodes"]) - 1
        doc["nodes"][names[parent]].setdefault("children", []).append(names[name])

    for name, (group, _) in NODES.items():
        if name in PIVOTS:
            continue
        child(group, name)
    for name, (pivot, turn) in PIVOTS.items():
        worlds = R.world(doc)
        inv = np.linalg.inv(worlds[names["08_CAB_INTERIOR"]][0])
        at = [round(float(v), 6) for v in (inv @ np.append(pivot, 1))[:3]]
        if turn is None:
            child("08_CAB_INTERIOR", name, translation=at)
        else:
            child("08_CAB_INTERIOR", name + "_MOUNT", translation=at, rotation=quat(turn))
            child(name + "_MOUNT", name)
        NODES[name] = ("", DECOR)
    worlds = R.world(doc)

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

    def mesh(name, pos, nrm, uv, idx, material):
        i = names[name]
        inv = np.linalg.inv(worlds[i][0])
        pos = (pos @ inv[:3, :3].T + inv[:3, 3]).astype("<f4")
        nrm = nrm @ worlds[i][0][:3, :3]
        nrm = (nrm / np.linalg.norm(nrm, axis=1, keepdims=True)).astype("<f4")
        wide = len(pos) > 65535
        prim = {"attributes": {"POSITION": add(pos, 5126, "VEC3", 34962, True), "NORMAL": add(nrm, 5126, "VEC3", 34962),
                               "TEXCOORD_0": add(uv.astype("<f4"), 5126, "VEC2", 34962)},
                "indices": add(idx.astype("<u4" if wide else "<u2").reshape(-1), 5125 if wide else 5123, "SCALAR", 34963),
                "material": material}
        doc["meshes"].append({"name": name, "primitives": [prim]})
        doc["nodes"][i]["mesh"] = len(doc["meshes"]) - 1

    built = sorted(k[:-2] for k in data.files if k.endswith("|p"))
    assert set(built) == set(NODES), "meshes and materials disagree: %s" % sorted(set(built) ^ set(NODES))
    for name in built:
        mesh(name, data[name + "|p"], data[name + "|n"], data[name + "|t"], data[name + "|i"], where[NODES[name][1]])

    for key, corner in SCREENS.items():
        name = "screen_" + key
        materials.append({"name": name, "doubleSided": True, "extras": {"textureSlot": name},
                          "pbrMetallicRoughness": {"baseColorFactor": [0.8, 0.8, 0.8, 1], "metallicFactor": 0,
                                                   "roughnessFactor": 0.5}})
        normal = np.cross(corner[1] - corner[0], corner[0] - corner[3])
        normal /= np.linalg.norm(normal)
        order = (0, 2, 1, 0, 3, 2)
        uv = np.array([((0, 0), (1, 0), (1, 1), (0, 1))[k] for k in order], float)
        child("08_CAB_INTERIOR", name)
        worlds = R.world(doc)
        mesh(name, np.array([corner[k] for k in order]), np.tile(normal, (6, 1)), uv, np.arange(6), len(materials) - 1)

    # collision solids of the parts that changed shape, in place of the pieces generated from the old ones
    def solid(name, tris, extras):
        pos = tris.reshape(-1, 3)
        inv = np.linalg.inv(worlds[names["M983_HEMTT_ROOT"]][0])
        pos = (pos @ inv[:3, :3].T + inv[:3, 3]).astype("<f4")
        doc["meshes"].append({"name": name, "primitives": [{
            "attributes": {"POSITION": add(pos, 5126, "VEC3", 34962, True)},
            "indices": add(np.arange(len(pos)).astype("<u2"), 5123, "SCALAR", 34963)}]})
        if name in names:
            doc["nodes"][names[name]]["mesh"] = len(doc["meshes"]) - 1
        else:
            child("M983_HEMTT_ROOT", name, mesh=len(doc["meshes"]) - 1, extras=extras)

    for node in doc["nodes"]:
        made = (node.get("extras") or {}).get("genHulls")
        if node["name"].startswith("collider_vehicle_body") and made and made["node"] not in KEPT:
            node["drop"] = True
    for k, (name, points) in enumerate(META["solids"].items()):
        solid("collider_body_" + name.replace(" ", "_"), hull(points), {
            "gemrenderHidden": True, "combinedassaultRole": "collider", "genHulls": {"locked": True},
            "combinedassault": {"name": name}})
    (x0, y0, z0), (x1, y1, z1) = META["fuel"]
    solid("hit_fuel", hull([(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]), None)

    # sockets follow the new seats and lamps
    for socket, at in SOCKETS.items():
        i = names[socket]
        parent = worlds[i][1]
        doc["nodes"][i]["translation"] = [round(float(v), 6) for v in (np.linalg.inv(parent) @ np.append(at, 1))[:3]]

    drop = {i for i, n in enumerate(doc["nodes"]) if n.pop("drop", False)}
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
    print("wrote", out_path, os.path.getsize(out_path), "bytes,", len(nodes), "nodes")


SOCKETS = {
    "socket_light_head_l": (1.045, 1.69, 4.56), "socket_light_head_r": (-1.045, 1.69, 4.56),
    "socket_light_high_l": (1.045, 1.69, 4.56), "socket_light_high_r": (-1.045, 1.69, 4.56),
    "socket_light_brake_l": (1.085, 1.275, -4.36), "socket_light_brake_r": (-1.085, 1.275, -4.36),
    "socket_light_reverse_l": (0.825, 1.275, -4.36), "socket_light_reverse_r": (-0.825, 1.275, -4.36),
    "socket_exhaust_0": (0.985, 2.82, 2.22), "socket_towable": (0.0, 0.84, 4.18),
}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work")
    parser.add_argument("--out")
    parser.add_argument("--font", default="arialbd.ttf")
    args = parser.parse_args()
    model, sheet = MODEL, os.path.join(TEXTURES, SHEET)
    if args.out:
        os.makedirs(args.out, exist_ok=True)
        model, sheet = os.path.join(args.out, "m983.glb"), os.path.join(args.out, SHEET)
    measure(args.work)
    R.field, R.FIELDS = field, ("carc", "camo", "tread")
    R.Canvas.d_seams = d_seams
    R.paint_atlas(args.work, args.font).save(sheet, optimize=True)
    print("wrote", sheet, os.path.getsize(sheet), "bytes")
    splice(args.work, model)
    if not args.out:
        subprocess.run([sys.executable, os.path.join(ROOT, "tools", "damage_textures.py"),
                        os.path.relpath(sheet, ROOT).replace(os.sep, "/")], cwd=ROOT, check=True)


if __name__ == "__main__":
    main()

"""Check the built riverine boat for defects (run in Blender, after model_riverine.py and the paint step).

    blender -b --factory-startup --python "$PWD/tools/internal/model_riverine_audit.py" -- <work dir> [model.glb]

Floating: a part nothing connects to the hull (mount yaw parts: to their own base). Dangling: a rod end in mid air.
Overlap: two assemblies cutting into each other that are not joined on purpose (JOINED).
Z-fight: faces lying on one another. Crew: geometry inside a rider's body boxes (rigs.txt in the work dir, boat frame,
from the game's seat rig). Sweep: each station's mount and gun against the boat over its whole arc, and the gun against
its own mount. Backs: pixels that differ with back faces culled, from many viewpoints (an open or one-sided surface).
"""
import json
import math
import os
import sys
import tempfile

import bpy
import numpy as np
from mathutils import Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_audit as A  # noqa: E402
import model_riverine as M  # noqa: E402

ROOT = M.ROOT
KIT = {"BOW_PORT": "m2", "BOW_STARBOARD": "m2", "STERN": "mk19"}
YAW = (-110, 110)
PITCH = (-45, 20)
# pairs bonded, bolted or bedded into one another on purpose
_HOSTS = {
    "deck": "anchor_locker ammo_cans bench collar crew_seat engine_hatches footrest foredeck_hatch gunwale_panels helm_seat "
            "hull jerry_cans mount_base_BOW_PORT mount_base_BOW_STARBOARD mount_base_STERN pad_eyes stowage_locker "
            "transom_armour cabin_walls",
    "collar": "aft_rails bow_pad cleats grab_line gunwale_panels hull rub_strake transom_armour",
    "cabin_walls": "arch cowl extinguisher instrument_panel life_ring medic_bag nav_lights radio_rack rear_grips "
                   "windscreen_frame",
    "arch": "antennas canopy canopy_frame hailer mast_lights radar_dome",
    "canopy_frame": "canopy searchlight windscreen_frame",
    "cowl": "compass cowl_rail instrument_panel nav_lights windscreen_frame",
    "instrument_panel": "displays steering throttle underdash",
    "hull": "jet_port jet_stbd transom_armour",
    "transom_armour": "smoke_launchers stern_light",
    "can_straps": "gunwale_panels jerry_cans",
}
JOINED = {tuple(sorted((host, other))) for host, others in _HOSTS.items() for other in others.split()}
# the seat each rider sits on, which they touch by design
OWN_SEAT = {"helm": ("helm_seat",), "crew_1": ("crew_seat",), "crew_2": ("bench",)}


def load(work):
    tris, comp, parts = A.load(work)
    nodes = np.array([parts[c]["node"] for c in comp])
    return tris, comp, parts, nodes


def floating(tris, comp, parts, nodes):
    out = []
    groups = [("boat", ~np.char.startswith(nodes.astype(str), "MOUNT_") | np.char.endswith(nodes.astype(str), "_BASE"), ("HULL",))]
    for name in M.MOUNTS:
        groups.append((name, np.isin(nodes, ("MOUNT_" + name, "MOUNT_%s_BASE" % name)), ("MOUNT_%s_BASE" % name,)))
    for label, mask, anchors in groups:
        idx = np.nonzero(mask)[0]
        tree = A.tree_of([tris[i] for i in idx])
        owner = [int(comp[i]) for i in idx]
        links = {c: set() for c in set(owner)}
        for i in idx:
            c = int(comp[i])
            for p in A.samples(tris[i]):
                for _, _, k, _ in tree.find_nearest_range(Vector(p), A.TOUCH):
                    if owner[k] != c:
                        links[c].add(owner[k])
                        links[owner[k]].add(c)
        reached = {int(comp[i]) for i in idx if nodes[i] in anchors}
        queue = list(reached)
        while queue:
            for d in links[queue.pop()]:
                if d not in reached:
                    reached.add(d)
                    queue.append(d)
        for c in sorted(set(owner) - reached):
            pts = np.concatenate([tris[i] for i in idx if comp[i] == c])
            out.append((label, parts[c]["asm"], parts[c]["kind"], pts.min(0).round(3).tolist(), pts.max(0).round(3).tolist()))
    return out


def overlaps(tris, comp, parts):
    """[(assembly, other, crossing triangle pairs, where)] for the static boat; mounts are covered by the sweep."""
    groups = {}
    for i, c in enumerate(comp):
        if not (parts[c]["node"].startswith("MOUNT_") and not parts[c]["node"].endswith("_BASE")):
            groups.setdefault(parts[c]["asm"], []).append(i)
    names = sorted(groups)
    trees = {n: A.tree_of([tris[i] for i in groups[n]]) for n in names}
    out = []
    for a, first in enumerate(names):
        for second in names[a + 1:]:
            hit = trees[first].overlap(trees[second])
            if hit and (first, second) not in JOINED:
                lo, hi = [], []
                for i, j in hit:
                    a_, b_ = tris[groups[first][i]], tris[groups[second][j]]
                    lo.append(np.maximum(a_.min(0), b_.min(0)))
                    hi.append(np.minimum(a_.max(0), b_.max(0)))
                out.append((first, second, len(hit), np.min(lo, 0).round(3).tolist(), np.max(hi, 0).round(3).tolist()))
    return out


def frames(parts):
    A.FRAMES.clear()
    A.ARMOUR.clear()
    for info in parts.values():
        node = info["node"]
        A.FRAMES[node] = node if node.startswith("MOUNT_") and not node.endswith("_BASE") else "boat"
    for key in set(A.FRAMES.values()):
        A.ARMOUR[key] = (key,)
    # a cleat's horns
    A.FREE_ENDS = {"cleats"}


def anchors(tris, nodes):
    out = {"boat": [t for t, n in zip(tris, nodes) if n in ("DECK", "COLLAR_TUBE")]}
    for name in M.MOUNTS:
        out["MOUNT_" + name] = [t for t, n in zip(tris, nodes) if n == "MOUNT_%s_BASE" % name]
    return out


def rigs(work):
    return A.rigs(work)


def gun(name):
    """The fitted gun's triangles in the gun frame (origin at the pivot, +z along the bore)."""
    sys.path.insert(0, os.path.join(ROOT, "tools"))
    import glb
    doc, blob = glb.read(os.path.join(ROOT, M.PACK, "models/weapon/%s/%s.glb" % (name, name)))
    worlds = M.K.world_matrices(doc)
    out = []
    for node, (i, _) in worlds.items():
        n = doc["nodes"][i]
        if "mesh" in n and not node.startswith(("socket", "hit", "collider")) and "barrel@short" not in node:
            out += [t[0] for t in M.K.triangles(doc, blob, worlds, node)]
    return np.array(out)


def spin(t, yaw, pitch, pivot, face):
    a, b = math.radians(pitch), math.radians(yaw)
    rx = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])
    ry = np.array([[math.cos(b), 0, math.sin(b)], [0, 1, 0], [-math.sin(b), 0, math.cos(b)]])
    flip = np.diag((face, 1, face))
    return t @ rx.T @ (ry @ flip).T + pivot


def turn(t, yaw, pivot):
    b = math.radians(yaw)
    ry = np.array([[math.cos(b), 0, math.sin(b)], [0, 1, 0], [-math.sin(b), 0, math.cos(b)]])
    return (t - pivot) @ ry.T + pivot


def sweeps(tris, comp, parts, nodes):
    asm = np.array([parts[c]["asm"] for c in comp])
    report = {}
    for name, (px, pz, face, _) in M.MOUNTS.items():
        pivot = np.array((px, M.PIVOT_Y, pz))
        mine = np.isin(nodes, ("MOUNT_" + name, "MOUNT_%s_BASE" % name))
        static = np.nonzero(~mine)[0]
        stree = A.tree_of([tris[i] for i in static])
        shield = np.nonzero(nodes == "MOUNT_" + name)[0]
        weapon = gun(KIT[name])
        hits = {}

        def note(key, yaw, pitch):
            row = hits.setdefault(key, [yaw, yaw, pitch, pitch, 0])
            row[0], row[1] = min(row[0], yaw), max(row[1], yaw)
            row[2], row[3] = min(row[2], pitch), max(row[3], pitch)
            row[4] += 1

        for pitch in range(PITCH[0], PITCH[1] + 1, 5):
            at_rest = spin(weapon, 0, pitch, pivot, face)
            wtree = A.tree_of(list(at_rest))
            for _, k in wtree.overlap(A.tree_of([tris[i] for i in shield])):
                note("gun vs own " + str(asm[shield[k]]), 0, pitch)
        for yaw in range(YAW[0], YAW[1] + 1, 5):
            moved = turn(tris[shield], yaw, pivot)
            for k, j in A.tree_of(list(moved)).overlap(stree):
                note("shield vs " + str(asm[static[j]]), yaw, 0)
            for pitch in range(PITCH[0], PITCH[1] + 1, 5):
                w = turn(spin(weapon, 0, pitch, pivot, face), yaw, pivot)
                for _, j in A.tree_of(list(w)).overlap(stree):
                    note("gun vs " + str(asm[static[j]]), yaw, pitch)
        report[name] = {k: v for k, v in sorted(hits.items())}
    return report


def backs(model, out_dir, count=60, size=(480, 320)):
    """Share of pixels that change when back faces are culled, over viewpoints around and inside the boat."""
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o)
    sc = bpy.context.scene
    bpy.ops.import_scene.gltf(filepath=model)
    sc.frame_set(0)
    for o in sc.collection.all_objects:
        if o.type == "MESH":
            o.hide_render = o.name.startswith(("collider", "hit_", "socket_"))
    for m in bpy.data.materials:
        m.diffuse_color = (0.5, 0.5, 0.5, 1)
    cam = bpy.data.cameras.new("c")
    ob = bpy.data.objects.new("c", cam)
    sc.collection.objects.link(ob)
    sc.camera = ob
    sc.render.engine = "BLENDER_WORKBENCH"
    sh = sc.display.shading
    sh.light, sh.color_type = "FLAT", "MATERIAL"
    sc.display.render_aa = "OFF"
    sc.render.film_transparent = True
    sc.render.resolution_x, sc.render.resolution_y = size
    eyes = [(0.3, 2.13, -0.66), (-0.42, 2.0, -0.6), (0, 2.0, -1.68), (0.57, 1.87, 2.48), (-0.57, 1.87, 2.48), (0, 1.87, -2.25),
            (0.57, 2.27, 2.28), (0, 2.27, -2.15), (0.3, 1.1, -0.9)]
    views = [(e, (e[0] + math.sin(a) * 2, e[1] + dy, e[2] + math.cos(a) * 2)) for e in eyes
             for a, dy in ((0, -0.6), (1.57, -0.9), (3.14, -0.5), (4.71, -0.9), (0.8, 1.6), (3.9, -2.4))]
    for k in range(count):
        a = k * 2.39996
        h = (k % 7) / 6.0
        views.append(((math.sin(a) * 7, -2.5 + h * 8, math.cos(a) * 8), (0, 0.9, math.cos(a * 1.7) * 2.5)))
    worst = []
    os.makedirs(out_dir, exist_ok=True)
    for n, (eye, target) in enumerate(views):
        ob.location = (eye[0], -eye[2], eye[1])
        d = Vector((target[0] - eye[0], -(target[2] - eye[2]), target[1] - eye[1]))
        ob.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()
        cam.angle = math.radians(80 if n < len(eyes) * 6 else 55)
        cam.clip_start = 0.05
        masks = []
        for cull in (False, True):
            sh.show_backface_culling = cull
            for m in bpy.data.materials:
                m.use_backface_culling = cull
            path = os.path.join(out_dir, "b%d.png" % int(cull))
            sc.render.filepath = path
            bpy.ops.render.render(write_still=True)
            img = bpy.data.images.load(path, check_existing=False)
            px = np.array(img.pixels[:], np.float32).reshape(size[1], size[0], 4)[::-1]
            bpy.data.images.remove(img)
            masks.append(px.copy())
        diff = np.abs(masks[0] - masks[1]).max(axis=2) > 0.12
        # single pixels along silhouettes are rasterisation, not holes
        solid = diff & np.roll(diff, 1, 0) & np.roll(diff, 1, 1)
        if solid.sum():
            ys, xs = np.nonzero(solid)
            worst.append((int(solid.sum()), n, [round(float(v), 2) for v in eye], [round(float(v), 2) for v in target],
                          [int(xs.mean()), int(ys.mean())]))
    worst.sort(reverse=True)
    return len(views), worst


def main(work, model):
    tris, comp, parts, nodes = load(work)
    print("== triangles", len(tris), "parts", len(parts))
    found = floating(tris, comp, parts, nodes)
    print("== floating:", len(found))
    for row in found:
        print("  ", row)
    frames(parts)
    armour = anchors(tris, nodes)
    found = A.dangling(tris, comp, parts, armour)
    print("== dangling:", len(found))
    for row in found:
        print("  ", row)
    found = A.zfight(tris, comp, parts, {k: [] for k in armour})
    print("== zfight:", len(found))
    for key, value in sorted(found.items()):
        print("  ", list(key), value)
    found = overlaps(tris, comp, parts)  # empty when every pair that meets is a listed joint
    print("== overlap:", len(found))
    for row in found:
        print("  ", row)
    bodies = rigs(work)
    hits = A.crew(tris, comp, parts, bodies) if bodies else {}
    hits = {k: v for k, v in hits.items() if k[2] not in OWN_SEAT.get(k[0], ())}
    print("== crew: %d (riders %d)" % (len(hits), len(bodies)))
    for key, value in sorted(hits.items()):
        print("  ", list(key), value)
    print("== sweep (yaw from..to, pitch from..to, samples)")
    for name, rows in sweeps(tris, comp, parts, nodes).items():
        print("  ", name, "clean" if not rows else "")
        for key, row in rows.items():
            print("      %-40s yaw %4d..%4d pitch %3d..%3d  (%d)" % (key, *row))
    if model:
        views, worst = backs(model, tempfile.mkdtemp())
        print("== backs: %d of %d views differ, %d pixels" % (len(worst), views, sum(w[0] for w in worst)))
        for row in worst[:12]:
            print("  ", row)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    main(args[0], args[1] if len(args) > 1 else None)

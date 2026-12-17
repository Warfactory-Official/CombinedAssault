"""Check the built M983 for defects (run in Blender, after model_hemtt.py and the paint step).

    blender -b --factory-startup --python "$PWD/tools/internal/model_hemtt_audit.py" -- <work dir> [model.glb]

Floating: a part nothing connects to the frame. Dangling: a rod end in mid air. Z-fight: faces lying on one another.
Intruders: outside parts standing inside the crew space, and cab parts sticking out through the skin. Wheels: the steered
and sprung wheels against everything fixed. Crew: geometry inside a rider's body boxes (rigs.txt in the work dir).
Holes: pixels that differ with back faces culled (an open or one-sided surface), from many viewpoints, the windows
plugged, from outside, and any sky at all seen from the crew's eyes past the lining with its windows plugged.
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
import model_hemtt as M  # noqa: E402

CAB = ("CAB_LINING", "DASH", "COLUMN", "SEATS", "CAB_FITTINGS", "STEER_WHEEL", "PEDAL_BRAKE", "PEDAL_GAS", "PARK_LEVER")
GLASS = ("GLASS_SCREEN", "GLASS_REAR", "GLASS_DOOR_L", "GLASS_DOOR_R")


def load(work):
    tris, comp, parts = A.load(work)
    return tris, comp, parts, np.array([parts[c]["node"] for c in comp])


def floating(tris, comp, parts, nodes):
    tree = A.tree_of(list(tris))
    owner = [int(c) for c in comp]
    links = {c: set() for c in set(owner)}
    for i, t in enumerate(tris):
        c = owner[i]
        for p in A.samples(t):
            for _, _, k, _ in tree.find_nearest_range(Vector(p), A.TOUCH):
                if owner[k] != c:
                    links[c].add(owner[k])
                    links[owner[k]].add(c)
    reached = {c for c in links if parts[c]["asm"] == "frame"}
    queue = list(reached)
    while queue:
        for d in links[queue.pop()]:
            if d not in reached:
                reached.add(d)
                queue.append(d)
    out = []
    for c in sorted(set(links) - reached):
        pts = tris[comp == c].reshape(-1, 3)
        out.append((parts[c]["node"], parts[c]["asm"], parts[c]["kind"], pts.min(0).round(3).tolist(), pts.max(0).round(3).tolist()))
    return out


def in_cab(p, slack=0.0):
    """Inside the lining's closed skin."""
    x, y, z = abs(p[0]), p[1], p[2]
    if y < M.FLOOR + slack or y > M.IROOF - slack:
        return False
    if y < M.SHELF + slack and z < M.RISER + slack:
        return False
    if y < M.ARCH[1] and z < M.ARCH[0] - (y - M.FLOOR) * (M.ARCH[0] - M.RISER) / (M.ARCH[1] - M.FLOOR) + slack:
        return False
    if z < (M.RISER if x < 0.46 + slack else M.IBACK) + slack:
        return False
    wide = M.iside_x(y) if y <= M.ISHOULDER else M.IHW_SHOULDER + (M.IHW_ROOF - M.IHW_SHOULDER) * (y - M.ISHOULDER) / (M.IROOF - M.ISHOULDER)
    if x > wide - slack:
        return False
    if y > M.BELT:
        front = M.iws_z(min(y, M.ISHOULDER))
    elif y > M.INOSE[1]:
        front = M.INOSE[0] + (y - M.INOSE[1]) * (M.iws_z(M.BELT) - M.INOSE[0]) / (M.BELT - M.INOSE[1])
    else:
        front = M.ICHIN[0] + (y - M.ICHIN[1]) * (M.INOSE[0] - M.ICHIN[0]) / (M.INOSE[1] - M.ICHIN[1])
    return z < front - slack


def intruders(tris, comp, parts, nodes):
    out = {}
    for t, c, n in zip(tris, comp, nodes):
        pts = list(A.samples(t))
        if parts[c]["asm"].startswith(("lining", "doghouse")):
            continue
        if n in CAB:
            bad = [p for p in pts if not in_cab(p, -0.045)]
            kind = "cab part outside"
        elif n in GLASS or n == "CAB_SHELL":
            continue
        else:
            bad = [p for p in pts if in_cab(p, 0.004)]
            kind = "outside part in the cab"
        if bad:
            row = out.setdefault((kind, n, parts[c]["asm"]), [0, None])
            row[0] += len(bad)
            row[1] = np.round(bad[len(bad) // 2], 3).tolist()
    return out


def wheels(tris, comp, parts, nodes, lift=0.10, steer=24):
    """Wheel envelopes (tyre radius and width, raised on its spring, the first two axles steered) against the rest."""
    fixed = [i for i, n in enumerate(nodes) if not parts[comp[i]]["asm"].startswith(("wheel_", "axle", "springs", "driveline"))]
    out = {}
    for name, (x, y, z) in M.WHEELS.items():
        yaws = range(-steer, steer + 1, 8) if z > 0 else (0,)
        for yaw in yaws:
            a = math.radians(yaw)
            axis, fore = np.array((math.cos(a), 0, -math.sin(a))), np.array((math.sin(a), 0, math.cos(a)))
            for up in (0.0, lift / 2, lift):
                centre = np.array((x, y + up, z))
                for i in fixed:
                    d = tris[i] - centre
                    if np.abs(d.mean(0)).max() > 2.2:
                        continue
                    for q in A.samples(tris[i], 0.05):
                        q = q - centre
                        if abs(q @ axis) < 0.205 and math.hypot(q @ fore, q[1]) < 0.64:
                            row = out.setdefault((name, parts[comp[i]]["asm"]), [yaw, up, 0])
                            row[2] += 1
                            break
    return out


def holes(model, out_dir, size=(480, 320)):
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o)
    sc = bpy.context.scene
    bpy.ops.import_scene.gltf(filepath=model)
    sc.frame_set(0)
    for o in sc.collection.all_objects:
        if o.type == "MESH":
            o.hide_render = o.name.startswith(("collider", "hit_", "socket_", "GLASS", "screen"))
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
    views = []
    for e in M.EYE.values():
        for k in range(12):
            a = math.radians(30 * k)
            for dy in (-1.4, -0.4, 0.8):
                views.append(("in", e, (e[0] + math.sin(a) * 2, e[1] + dy, e[2] + math.cos(a) * 2)))
    for k in range(72):
        a = k * 2.39996
        h = (k % 8) / 7.0
        views.append(("out", (math.sin(a) * 6.5, -1.5 + h * 7, math.cos(a) * 8.5), (0, 1.3, math.cos(a * 1.7) * 3.2)))
    plugs = {}
    for kind, made in (("out", (M.WS_HOLE.__getitem__, M.door_glass_hole, M.rear_hole)), ("in", (M.iws_hole, M.door_hole, M.irear_hole))):
        verts, faces = [], []
        for make in made:
            for side in (1, -1):
                hole = [np.asarray(q, float) for q in make(side)]
                way = np.cross(hole[2] - hole[0], hole[5] - hole[0])
                way = way / np.linalg.norm(way) * 0.0006
                for d, step in ((way, 1), (-way, -1)):
                    base = len(verts)
                    verts += [tuple((q + d)[[0, 2, 1]] * (1, -1, 1)) for q in hole]
                    faces.append([base + k for k in range(8)][::step])
        me = bpy.data.meshes.new("plug_" + kind)
        me.from_pydata(verts, [], faces)
        plugs[kind] = bpy.data.objects.new("plug_" + kind, me)
        sc.collection.objects.link(plugs[kind])
    drawn = [o for o in sc.collection.all_objects if o.type == "MESH" and not o.hide_render and not o.name.startswith("plug_")]
    worst = {"in": [], "out": []}
    os.makedirs(out_dir, exist_ok=True)
    for n, (kind, eye, target) in enumerate(views):
        ob.location = (eye[0], -eye[2], eye[1])
        d = Vector((target[0] - eye[0], -(target[2] - eye[2]), target[1] - eye[1]))
        ob.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()
        cam.angle = math.radians(80 if kind == "in" else 50)
        cam.clip_start = 0.02
        for o in drawn:
            o.hide_render = kind == "in" and o.name.split(".")[0] not in CAB
        for key, o in plugs.items():
            o.hide_render = key != kind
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
        diff = np.abs(masks[0] - masks[1]).max(axis=2) > 0.12 if kind == "out" else masks[1][..., 3] < 0.5
        solid = diff & np.roll(diff, 1, 0) & np.roll(diff, 1, 1)      # single pixels along silhouettes are rasterisation
        if solid.sum():
            ys, xs = np.nonzero(solid)
            worst[kind].append((int(solid.sum()), [round(float(v), 2) for v in eye], [round(float(v), 2) for v in target],
                                [int(np.median(xs)), int(np.median(ys))]))
    for rows in worst.values():
        rows.sort(reverse=True)
    return len(views), worst


def main(work, model):
    tris, comp, parts, nodes = load(work)
    print("== triangles", len(tris), "parts", len(parts))
    rows = floating(tris, comp, parts, nodes)
    print("== floating:", len(rows))
    seen = {}
    for row in rows:                    # one line an assembly: a loose wheel is two hundred parts
        seen.setdefault(row[:2], []).append(row[2:])
    for key, loose in seen.items():
        print("  ", key, len(loose), loose[0])
    A.FRAMES.clear()
    A.ARMOUR.clear()
    for info in parts.values():
        A.FRAMES[info["node"]] = "truck"
    A.ARMOUR["truck"] = ("truck",)
    A.FREE_ENDS = {"wiper_p", "wiper_s", "fifth_wheel"}         # blades and a pull handle
    none = {"truck": []}
    rows = A.dangling(tris, comp, parts, none)
    print("== dangling:", len(rows))
    for row in rows:
        print("  ", row)
    rows = A.zfight(tris, comp, parts, none)
    print("== zfight:", len(rows))
    for key, value in sorted(rows.items()):
        print("  ", list(key), value)
    rows = intruders(tris, comp, parts, nodes)
    print("== intruders:", len(rows))
    for key, value in sorted(rows.items()):
        print("  ", list(key), value)
    rows = wheels(tris, comp, parts, nodes)
    print("== wheels rub:", len(rows))
    for key, value in sorted(rows.items()):
        print("  ", list(key), value)
    bodies = A.rigs(work)
    rows = A.crew(tris, comp, parts, bodies) if bodies else {}
    print("== crew: %d (riders %d)" % (len(rows), len(bodies)))
    for key, value in sorted(rows.items()):
        print("  ", list(key), value)
    if model:
        views, worst = holes(model, tempfile.mkdtemp())
        print("== holes: %d views; outside %d, inside %d" % (views, len(worst["out"]), len(worst["in"])))
        for kind in ("out", "in"):
            for row in worst[kind][:10]:
                print("  ", kind, row)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    main(args[0], args[1] if len(args) > 1 else None)

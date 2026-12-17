"""Check the built MIM-104 for defects (run in Blender, after model_mim104.py and the paint step).

    blender -b --factory-startup --python "$PWD/tools/internal/model_mim104_audit.py" -- <work dir> [model.glb]

Floating, dangling, z-fight: as in interior_m1a2_audit.py, at rest. Clashes: what cuts into what as the launcher rises
and turns, the outriggers fold and the mast stands up; pairs that meet at a pin or a sleeve are listed in JOINTS.
Holes: pixels that differ with back faces culled (an open or one-sided surface), from many viewpoints.
"""
import math
import os
import sys
import tempfile

import bpy
import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_audit as A  # noqa: E402
import model_hemtt_audit as HA  # noqa: E402
import model_mim104 as M  # noqa: E402

PITCHED = ("CRADLE", "CANISTERS", "COVER_0", "COVER_1", "COVER_2", "COVER_3")
# assemblies made to run into each other, by the start of their names
JOINTS = (("cheek", "beams"), ("ram_foot", "ram"), ("beams", "ram"), ("mast_foot", "mast"), ("arm", "post"), ("link", "post"), ("foot", "post"), ("foot", "link"),
          ("outrigger_roots", "arm"), ("outrigger_roots", "link"), ("mast", "mast"), ("ram", "ram"), ("pad", "foot"), ("turntable", "base_plate"))


def about_x(tris, pin, degrees):
    a = math.radians(degrees)
    m = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])
    return (tris - pin) @ m.T + pin


def about_y(tris, pin, degrees):
    a = math.radians(degrees)
    m = np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])
    return (tris - pin) @ m.T + pin


def leg_pose(tris, nodes, fold):
    """Every outrigger folded by `fold` degrees, the leg kept upright, its pad drawn up and tipped with the fold."""
    out = tris.copy()
    share = fold / 95.0
    for leg, (x, z, _) in M.LEGS.items():
        m = M.out_of(leg)
        root = M.v3((x, 0, z))
        pin = lambda o, y: root + m @ M.v3((0, y, o))
        turn = lambda t, at, deg: about_x((t - at) @ m, np.zeros(3), -deg) @ m.T + at
        name = "OUT_%s_" % leg
        for part, at in (("ARM", M.TOP), ("LINK", M.LOW)):
            k = nodes == name + part
            out[k] = turn(tris[k], pin(*at), fold)
        tip = pin(*M.TIP)
        shift = turn(tip[None, None], pin(*M.TOP), fold)[0, 0] - tip
        up = M.v3((0, 0.42 * share, 0))
        for part, extra in (("POST", 0), ("FOOT", up), ("PAD", up)):
            k = nodes == name + part
            t = tris[k]
            if part == "PAD":
                t = turn(t, pin(M.TIP[0] + M.POST, 0.06), 86 * share) + m @ M.v3((0, 0, 0.085 * share))
            out[k] = t + shift + extra
    return out


def pose(tris, nodes, up=0.0, yaw=0.0, fold=0.0, mast=0.0):
    out = leg_pose(tris, nodes, fold) if fold else tris.copy()
    k = np.isin(nodes, PITCHED)
    out[k] = about_x(tris[k], M.HINGE, -up)
    k = np.char.startswith(nodes.astype(str), "MAST")
    out[k] = about_x(tris[k], M.MAST, -90 * mast)
    foot, head = M.ram_rest()
    e = math.radians(up)
    d = head - M.HINGE
    raised = M.HINGE + M.v3((0, d[1] * math.cos(e) + d[2] * math.sin(e), d[2] * math.cos(e) - d[1] * math.sin(e)))
    raised[0] = foot[0]
    angle = lambda v: math.degrees(math.atan2(v[1], v[2]))
    turn = angle(raised - foot) - angle(head - foot)
    run = float(np.linalg.norm(raised - foot) - np.linalg.norm(head - foot))
    along = (head - foot) / np.linalg.norm(head - foot)
    for s, side in ((1, "L"), (-1, "R")):
        for part, share in (("", 0.0), ("_MID", 0.5), ("_ROD", 1.0)):
            k = nodes == "RAM_%s%s" % (side, part)
            out[k] = about_x(tris[k] + along * run * share, foot * M.v3((s, 1, 1)), -turn)
    k = np.isin(nodes, PITCHED + ("PLATFORM",)) | np.char.startswith(nodes.astype(str), "RAM") | np.char.startswith(nodes.astype(str), "MAST")
    out[k] = about_y(out[k], M.YAW, yaw)
    return out


def group(node):
    if node in PITCHED:
        return "pitch"
    if node == "PLATFORM":
        return "yaw"
    if node.startswith("OUT_"):
        return node
    return node.split("_")[0] + node[-2:] if node.startswith(("RAM", "MAST")) else "fixed"


def clashes(tris, comp, parts, nodes):
    """(pose, assembly, assembly) -> touching triangle pairs between groups that move against each other."""
    groups = np.array([group(n) for n in nodes])
    names = sorted(set(groups))
    out = {}
    poses = [dict(up=u, yaw=0, mast=1.0) for u in (0, 10, 20, 38, 60, 80, 85)]
    poses += [dict(up=u, yaw=y, mast=1.0) for u in (0, 20, 45, 80) for y in (-110, -75, -40, -15, 15, 40, 75, 110)]
    poses += [dict(fold=f) for f in (15, 35, 55, 75, 95)] + [dict(fold=95, mast=0.0), dict(mast=0.3), dict(mast=0.7)]
    for p in poses:
        posed = pose(tris, nodes, **p)
        trees = {}
        for g in names:
            k = np.flatnonzero(groups == g)
            t = posed[k]
            trees[g] = (k, BVHTree.FromPolygons([tuple(v) for v in t.reshape(-1, 3)], [(3 * i, 3 * i + 1, 3 * i + 2) for i in range(len(t))], epsilon=0.0))
        for i, a in enumerate(names):
            for b in names[i + 1:]:
                if a[:6] == b[:6] and a.startswith("OUT_") and a[4:6] != b[4:6]:
                    continue
                for ta, tb in trees[a][1].overlap(trees[b][1]):
                    pa, pb = parts[comp[trees[a][0][ta]]]["asm"], parts[comp[trees[b][0][tb]]]["asm"]
                    if any(pa.startswith(u) and pb.startswith(v) or pb.startswith(u) and pa.startswith(v) for u, v in JOINTS):
                        continue
                    row = out.setdefault((pa, pb), [0, None, None])
                    row[0] += 1
                    if row[1] is None:
                        row[1] = p
                        row[2] = np.round(posed[trees[a][0][ta]].mean(0), 2).tolist()
    return out


def holes(model, size=(480, 320)):
    out_dir = tempfile.mkdtemp()
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o)
    sc = bpy.context.scene
    bpy.ops.import_scene.gltf(filepath=model)
    sc.frame_set(0)
    for o in sc.collection.all_objects:
        if o.type == "MESH":
            o.hide_render = o.name.startswith(("collider", "socket_"))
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
    cam.angle, cam.clip_start = math.radians(50), 0.02
    rows = []
    for k in range(80):
        a, h = k * 2.39996, (k % 8) / 7.0
        eye = (math.sin(a) * 7, -1.2 + h * 8, -4.2 + math.cos(a) * 9)
        target = (0, 1.8, -4.2 + math.cos(a * 1.7) * 3.6)
        ob.location = (eye[0], -eye[2], eye[1])
        ob.rotation_euler = Vector((target[0] - eye[0], -(target[2] - eye[2]), target[1] - eye[1])).to_track_quat("-Z", "Y").to_euler()
        masks = []
        for cull in (False, True):
            sh.show_backface_culling = cull
            for m in bpy.data.materials:
                m.use_backface_culling = cull
            sc.render.filepath = os.path.join(out_dir, "b.png")
            bpy.ops.render.render(write_still=True)
            img = bpy.data.images.load(sc.render.filepath, check_existing=False)
            masks.append(np.array(img.pixels[:], np.float32).reshape(size[1], size[0], 4)[::-1].copy())
            bpy.data.images.remove(img)
        diff = np.abs(masks[0] - masks[1]).max(axis=2) > 0.12
        solid = diff & np.roll(diff, 1, 0) & np.roll(diff, 1, 1)
        if solid.sum():
            ys, xs = np.nonzero(solid)
            rows.append((int(solid.sum()), np.round(eye, 2).tolist(), np.round(target, 2).tolist(), [int(np.median(xs)), int(np.median(ys))]))
    return sorted(rows, reverse=True)


def main(work, model):
    tris, comp, parts, nodes = HA.load(work)
    print("== triangles", len(tris), "parts", len(parts))
    rows = HA.floating(tris, comp, parts, nodes)
    print("== floating:", len(rows))
    seen = {}
    for row in rows:
        seen.setdefault(row[:2], []).append(row[2:])
    for key, loose in seen.items():
        print("  ", key, len(loose), loose[0])
    A.FRAMES.clear()
    A.ARMOUR.clear()
    for info in parts.values():
        A.FRAMES[info["node"]] = "trailer"
    A.ARMOUR["trailer"] = ("trailer",)
    A.FREE_ENDS = {"mast_3"}
    none = {"trailer": []}
    for name, rows in (("dangling", A.dangling(tris, comp, parts, none)), ("zfight", sorted(A.zfight(tris, comp, parts, none).items())),
                       ("clashes", sorted(clashes(tris, comp, parts, nodes).items(), key=lambda r: -r[1][0]))):
        print("== %s: %d" % (name, len(rows)))
        for row in rows[:40]:
            print("  ", row)
    if model:
        rows = holes(model)
        print("== holes: %d of 80 views" % len(rows))
        for row in rows[:10]:
            print("  ", row)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    main(args[0], args[1] if len(args) > 1 else None)

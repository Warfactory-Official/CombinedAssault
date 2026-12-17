"""Load a built Nimitz into its own headless Blender, render views, optionally keep a .blend.

    blender -b --factory-startup --python "$PWD/tools/internal/model_nimitz_view.py" -- <pack assets dir> <png dir>
        [--views name,name] [--free name:ex,ey,ez:tx,ty,tz:fov[:flat]] [--blend file.blend] [--colliders]

Views are given in the pack frame (x port, y up, z bow).
"""
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Vector

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
import glb  # noqa: E402

# name: eye, target, field of view (0 = orthographic with that width), lighting
VIEWS = {
    "port_bow": ((190, 105, 250), (0, 8, 0), 38, "studio"),
    "stbd_quarter": ((-190, 85, -245), (0, 8, -10), 38, "studio"),
    "stbd_side": ((-700, 18, 0), (0, 18, 0), -352, "studio"),
    "port_side": ((700, 18, 0), (0, 18, 0), -352, "studio"),
    "top": ((0, 700, 0), (0, 0, 0.001), -352, "flat"),
    "bow": ((55, 14, 250), (0, 10, 150), 45, "studio"),
    "stern": ((22, 24, -255), (0, 8, -160), 45, "studio"),
    "screws": ((45, -22, -215), (0, -7, -148), 42, "studio"),
    "island_port": ((18, 44, -6), (-30, 33, -54), 55, "studio"),
    "island_stbd": ((-100, 40, -20), (-30, 32, -55), 45, "studio"),
    "deck_from_bow": ((6, 30, 175), (0, 19, 40), 60, "studio"),
    "deck_edge": ((75, 22, -20), (25, 16, -70), 55, "studio"),
    "hangar_fwd": ((-9, 12.6, -66), (4, 10.4, 20), 80, "flat"),
    "hangar_aft": ((8, 11.5, -4), (-8, 10.5, -64), 85, "flat"),
    "hangar_ladder": ((-6, 11.0, -46), (-16, 12.5, -62), 75, "flat"),
    "elevator_opening": ((2, 10.0, -2), (-20, 11, -24), 80, "flat"),
    "fantail": ((-15, 12.2, -140.5), (6, 9.6, -158), 85, "flat"),
    "forecastle": ((11, 12.8, 74), (-4, 8.6, 128), 80, "flat"),
    "mess": ((0.4, 6.7, 9.0), (-7, 5.0, 30), 85, "flat"),
    "berthing": ((0.3, 6.6, -7.0), (-9, 5.0, -30), 85, "flat"),
    "cross_passage": ((-3.0, 6.3, 6.5), (13, 5.4, -2), 85, "flat"),
    "cdc": ((6.8, 18.0, -39.0), (-8, 16.9, -62), 85, "flat"),
    "ready": ((1.2, 18.1, -19.0), (-9, 16.9, -35), 85, "flat"),
    "passage": ((-16.3, 17.8, -19.0), (-16.6, 17.2, -60), 75, "flat"),
    "fdc": ((-25.2, 21.0, -41.0), (-32, 19.6, -58), 85, "flat"),
    "island_stairs": ((-28.4, 24.5, -62.6), (-35, 23.4, -58), 85, "flat"),
    "flag_bridge": ((-33.5, 28.0, -55), (-26, 26.9, -41), 85, "flat"),
    "bridge": ((-33.8, 31.6, -51), (-26, 30.4, -40), 85, "flat"),
    "helm_eye": ((-28.32, 31.09, -41.4), (-28.32, 30.7, 20), 80, "flat"),
    "captain_eye": ((-24.2, 31.09, -45.6), (0, 27, 10), 80, "flat"),
    "pri_fly": ((-32.5, 35.0, -60), (-23, 33.9, -45), 85, "flat"),
    "helm_close": ((-27.2, 31.2, -41.9), (-28.45, 30.35, -39.5), 70, "flat"),
    "hangar_wing": ((2.0, 12.6, 2.0), (6.0, 9.4, 40), 90, "flat"),
    "hangar_wing_aft": ((0.5, 13.0, -96), (-4, 9.2, -134), 90, "flat"),
    "hangar_aft_long": ((1.5, 11.4, 10.0), (-12, 10.0, -52), 55, "flat"),
    "reactor": ((-16.0, 6.4, -42.0), (2, 2.8, -53), 95, "flat"),
    "reactor_low": ((-12.0, 3.0, -44.0), (0, 2.4, -56), 90, "flat"),
    "machinery": ((-16.2, 6.4, -81.5), (-2, 2.4, -95), 95, "flat"),
    "machinery_low": ((0.3, 2.9, -81.0), (0.0, 2.2, -99), 90, "flat"),
    "machinery_two": ((13.8, 6.3, -101.5), (0, 3.0, -117), 95, "flat"),
    "eos": ((-5.6, 6.3, -119.4), (3, 5.3, -115.4), 95, "flat"),
    "arresting": ((-13.2, 18.0, -118.0), (4, 16.8, -97), 95, "flat"),
    "wardroom": ((-12.6, 18.0, 5.0), (3, 16.8, 18), 90, "flat"),
    "catapult": ((-12.8, 18.1, 41.0), (0, 16.8, 60), 90, "flat"),
    "ready_two": ((6.6, 18.1, -67.0), (-8, 16.8, -81), 90, "flat"),
    "cabin": ((-9.2, 18.0, 22.6), (4, 16.9, 27), 95, "flat"),
    "sick_bay": ((-1.5, 6.6, 40.9), (-9, 5.0, 54), 95, "flat"),
    "store": ((0.2, 6.6, 56.9), (-8, 5.2, 66), 90, "flat"),
    "fitness": ((0.2, 6.6, 70.9), (-9, 5.2, 82), 90, "flat"),
    "deck_gear": ((-18.0, 25.0, 20.0), (-32, 19.5, -3), 60, "studio"),
}


def B(p):
    return Vector((p[0], -p[2], p[1]))


def accessor(doc, blob, i):
    a = doc["accessors"][i]
    v = doc["bufferViews"][a["bufferView"]]
    dtype = {5126: np.float32, 5123: np.uint16, 5125: np.uint32}[a["componentType"]]
    width = {"SCALAR": 1, "VEC2": 2, "VEC3": 3}[a["type"]]
    return np.frombuffer(blob, dtype, a["count"] * width, v.get("byteOffset", 0)).reshape(a["count"], width)


def material(doc, i, assets, cache):
    if i not in cache:
        m = doc["materials"][i]
        mat = bpy.data.materials.new(m["name"])
        mat.use_backface_culling = True
        image = doc["images"][doc["textures"][m["pbrMetallicRoughness"]["baseColorTexture"]["index"]]["source"]]
        path = os.path.join(assets, image["extras"]["resourceLocation"].split(":", 1)[1])
        mat.use_nodes = True
        nt = mat.node_tree
        bsdf = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED")
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = bpy.data.images.load(path, check_existing=True)
        tex.interpolation = "Closest"
        nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
        if "emissiveFactor" in m:
            nt.links.new(tex.outputs["Color"], bsdf.inputs["Emission Color"])
            bsdf.inputs["Emission Strength"].default_value = 1.0
        nt.nodes.active = tex
        cache[i] = mat
    return cache[i]


def load(assets, colliders=False):
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o)
    doc, blob = glb.read(os.path.join(assets, "models/ships/nimitz/nimitz.glb"))
    sc = bpy.context.scene
    groups, cache = {}, {}
    parents = {}
    for i, n in enumerate(doc["nodes"]):
        for c in n.get("children", []):
            parents[c] = i

    def offset(i):
        t = np.array(doc["nodes"][i].get("translation", (0, 0, 0)), float)
        return t + offset(parents[i]) if i in parents else t

    boxes = [b for n in doc["nodes"] for b in n.get("extras", {}).get("combinedassault", {}).get("boxes", [])]
    if colliders and boxes:
        group = groups["colliders"] = bpy.data.collections.new("colliders")
        sc.collection.children.link(group)
        quads = ((0, 4, 6, 2), (1, 3, 7, 5), (0, 1, 5, 4), (2, 6, 7, 3), (0, 2, 3, 1), (4, 5, 7, 6))
        verts, faces = [], []
        for x0, y0, z0, x1, y1, z1 in boxes:
            base = len(verts)
            verts += [B((x1 if k & 1 else x0, y1 if k & 2 else y0, z1 if k & 4 else z0)) for k in range(8)]
            faces += [[base + k for k in q] for q in quads]
        mesh = bpy.data.meshes.new("collider_boxes")
        mesh.from_pydata(verts, [], faces)
        ob = bpy.data.objects.new("collider_boxes", mesh)
        group.objects.link(ob)
        ob.display_type = "WIRE"
        ob.hide_render = True
    for i, n in enumerate(doc["nodes"]):
        if "mesh" not in n:
            continue
        name = n["name"]
        hidden = name.startswith(("collider", "hit_", "socket_"))
        if hidden and not (colliders and name.startswith("collider")):
            continue
        at = offset(i)
        verts, faces, uvs, slots, mats = [], [], [], [], []
        for p in doc["meshes"][n["mesh"]]["primitives"]:
            pos = accessor(doc, blob, p["attributes"]["POSITION"]) + at
            ind = accessor(doc, blob, p["indices"]).reshape(-1, 3).astype(int)
            uv = accessor(doc, blob, p["attributes"]["TEXCOORD_0"]) if "TEXCOORD_0" in p["attributes"] else None
            base = len(verts)
            verts.extend(B(q) for q in pos)
            faces.extend((ind + base).tolist())
            for tri in ind:
                uvs.extend((float(uv[k][0]), 1.0 - float(uv[k][1])) if uv is not None else (0.0, 0.0) for k in tri)
            if "material" in p:
                mats.append(material(doc, p["material"], assets, cache))
                slots.extend([len(mats) - 1] * len(ind))
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata(verts, [], faces)
        for m in mats:
            mesh.materials.append(m)
        if mats:
            mesh.polygons.foreach_set("material_index", slots)
            layer = mesh.uv_layers.new()
            layer.data.foreach_set("uv", np.array(uvs, np.float32).ravel())
        mesh.update()
        ob = bpy.data.objects.new(name, mesh)
        group = "colliders" if hidden else ("interior" if name.startswith("interior") else "exterior")
        if group not in groups:  # colliders: may already hold the boxes
            groups[group] = bpy.data.collections.new(group)
            sc.collection.children.link(groups[group])
        groups[group].objects.link(ob)
        if hidden:
            ob.display_type = "WIRE"
            ob.hide_render = True
    if "colliders" in groups:      # there to switch on, not in the way
        bpy.context.view_layer.layer_collection.children["colliders"].hide_viewport = True
    cam = bpy.data.cameras.new("view")
    ob = bpy.data.objects.new("view", cam)
    sc.collection.objects.link(ob)
    sc.camera = ob
    sc.render.engine = "BLENDER_WORKBENCH"
    shading = sc.display.shading
    shading.color_type = "TEXTURE"
    shading.show_backface_culling = True
    sc.display.render_aa = "8"
    sc.world = bpy.data.worlds.new("sky")
    sc.world.color = (0.42, 0.55, 0.72)
    sc.view_settings.view_transform = "Standard"
    return sc


def shot(sc, path, eye, target, fov, light, size=(1280, 800)):
    ob = sc.camera
    cam = ob.data
    if fov < 0:
        cam.type = "ORTHO"
        cam.ortho_scale = -fov
    else:
        cam.type = "PERSP"
        cam.sensor_fit = "HORIZONTAL"
        cam.angle = math.radians(fov)
    cam.clip_start, cam.clip_end = 0.04, 3000
    ob.location = B(eye)
    ob.rotation_euler = (B(target) - B(eye)).to_track_quat("-Z", "Y").to_euler()
    if os.path.basename(path) == "top.png":
        ob.rotation_euler = (0.0, 0.0, math.radians(-90))      # bow to the right, port up
    sc.display.shading.light = "FLAT" if light == "flat" else "STUDIO"
    sc.render.resolution_x, sc.render.resolution_y = size
    sc.render.filepath = path
    bpy.ops.render.render(write_still=True)


def main():
    args = sys.argv[sys.argv.index("--") + 1:]
    assets, out = os.path.abspath(args[0]), os.path.abspath(args[1])
    sc = load(assets, "--colliders" in args)
    wanted = []
    for i, a in enumerate(args):
        if a == "--views":
            names = VIEWS if args[i + 1] == "all" else args[i + 1].split(",")
            wanted += [(n,) + VIEWS[n] for n in names]
        if a == "--free":
            name, eye, target, fov, *light = args[i + 1].split(":")
            wanted.append((name, tuple(map(float, eye.split(","))), tuple(map(float, target.split(","))), float(fov),
                           light[0] if light else "flat"))
    for name, eye, target, fov, light in wanted:
        shot(sc, os.path.join(out, name + ".png"), eye, target, fov, light)
    if "--blend" in args:
        for screen in bpy.data.screens:      # open textured, back faces culled as the game draws them
            for area in screen.areas:
                for space in area.spaces:
                    if space.type == "VIEW_3D":
                        space.shading.type = "SOLID"
                        space.shading.light = "STUDIO"
                        space.shading.color_type = "TEXTURE"
                        space.shading.show_backface_culling = True
                        space.clip_end = 3000
        for image in bpy.data.images:
            if image.filepath:
                image.pack()
        shot_view = VIEWS["port_bow"]
        sc.camera.location = B(shot_view[0])
        sc.camera.rotation_euler = (B(shot_view[1]) - B(shot_view[0])).to_track_quat("-Z", "Y").to_euler()
        bpy.ops.wm.save_as_mainfile(filepath=os.path.abspath(args[args.index("--blend") + 1]))


if __name__ == "__main__":
    main()

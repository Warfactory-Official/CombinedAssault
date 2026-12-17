"""A walk round the whole Nimitz: every compartment from its four corners and in plan with the ceiling cut away, and the
outside from all sides. Headless Blender; contact sheets are made afterwards by whatever reads the pictures.

    blender -b --factory-startup --python "$PWD/tools/internal/model_nimitz_tour.py" -- <pack assets dir> <png dir>
        [name prefix, ...]
"""
import math
import os
import sys

import bpy
from mathutils import Vector

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
from model_nimitz_view import B, load  # noqa: E402

# name: floor y, x0, x1, z0, z1
ROOMS = {
    "d2_mess_port": (4.4, 0, 18.2, 8, 40.1), "d2_mess_stbd": (4.4, -18.2, 0, 8, 40.1),
    "d2_cross": (4.4, -18.2, 18.2, -6.4, 8), "d2_berth_port": (4.4, 0, 18.2, -40.1, -6.4),
    "d2_berth_stbd": (4.4, -18.2, 0, -40.1, -6.4), "d2_ward": (4.4, 2, 18.2, 40.3, 56.1),
    "d2_surgery": (4.4, -18.2, -2, 40.3, 56.1), "d2_store": (4.4, -18.2, 18.2, 56.3, 70.1),
    "d2_fitness": (4.4, -18.2, 18.2, 70.3, 84.1),
    "e_reactor1_up": (4.4, -18, 18, -60, -40.5), "e_reactor1_low": (1.0, -13, 13, -58, -43),
    "e_reactor2_up": (4.4, -18, 18, -80, -60), "e_reactor2_low": (1.0, -13, 13, -78, -62),
    "e_mmr1_up": (4.4, -18, 18, -100, -80), "e_mmr1_low": (1.0, -13, 13, -98, -82),
    "e_mmr2_up": (4.4, -18, 18, -120, -100), "e_mmr2_low": (1.0, -13, 13, -118, -102),
    "e_eos": (4.4, -6.5, 6.5, -119.9, -115.2),
    "h_aft": (8.0, -16.5, 16.5, -139, -105), "h_aftmid": (8.0, -16.5, 16.5, -105, -66.5),
    "h_mid": (8.0, -16.5, 16.5, -65.5, -30), "h_fwdmid": (8.0, -16.5, 16.5, -30, 4),
    "h_fwd": (8.0, -16.5, 16.5, 5, 37), "h_bow": (8.0, -16.5, 16.5, 37, 69.3),
    "h_fantail": (8.0, -16.5, 16.5, -163, -139.6), "h_forecastle": (8.0, -15.5, 15.5, 70, 108),
    "h_forecastle_bow": (8.0, -9, 9, 108, 146),
    "g_arresting": (16.1, -13.8, 14, -129.9, -82.2), "g_ready2": (16.1, -13.8, 8, -81.8, -66.3),
    "g_cdc": (16.1, -13.8, 8, -65.9, -38.2), "g_ready": (16.1, -13.8, 2, -35.8, -18.2),
    "g_ready3": (16.1, -13.8, 12, -17.7, 3.9), "g_wardroom": (16.1, -13.8, 12, 4.2, 21.8),
    "g_cabin1": (16.1, -9.9, 12, 22.2, 27.9), "g_cabin3": (16.1, -9.9, 12, 34.2, 39.8),
    "g_cabin_hall": (16.1, -13.8, -10.1, 22.2, 39.8), "g_catapult": (16.1, -13.8, 12, 40.2, 66),
    "g_passage_aft": (16.1, -18.4, -14, -130, -66.3), "g_passage_mid": (16.1, -18.4, -14, -65.9, -18.2),
    "g_passage_fwd": (16.1, -18.4, -14, -17.7, 66), "g_vestibule": (16.1, -31.2, -18.7, -54.3, -46.9),
    "i_fdc": (19.0, -36.1, -24.7, -67.7, -40.3), "i_electronics": (22.6, -36.1, -24.7, -67.7, -40.3),
    "i_flag": (26.1, -36.1, -24.1, -66.9, -39.9), "i_bridge": (29.6, -36.5, -23.1, -65.9, -39.1),
    "i_prifly": (33.1, -36.1, -22.5, -64.1, -40.9),
}

# name: eye, target, field of view (negative: orthographic of that width)
OUTSIDE = {}


def outside():
    for side, x in (("port", 300), ("stbd", -300)):
        for k, z in enumerate((-140, -84, -28, 28, 84, 140)):
            OUTSIDE["x_%s_%d" % (side, k)] = ((x, 12, z), (0, 12, z), -58)
    for k, z in enumerate((-140, -84, -28, 28, 84, 140)):
        OUTSIDE["x_top_%d" % k] = ((0, 400, z), (0, 0, z + 0.001), -62)
    OUTSIDE["x_bow"] = ((0, 12, 400), (0, 12, 0), -90)
    OUTSIDE["x_stern"] = ((0, 12, -400), (0, 12, 0), -90)
    for k in range(8):
        a = math.radians(45 * k + 10)
        for tag, y, aim in (("lo", 30, 28), ("hi", 62, 36)):
            OUTSIDE["x_island_%s_%d" % (tag, k)] = ((-30 + 52 * math.sin(a), y, -56 + 52 * math.cos(a)), (-30, aim, -56), 48)
    OUTSIDE["x_island_deck_fwd"] = ((-18, 21, -20), (-30, 27, -52), 60)
    OUTSIDE["x_island_deck_aft"] = ((-17, 21, -100), (-30, 28, -68), 60)
    OUTSIDE["x_mast_top"] = ((-8, 66, -30), (-30, 52, -53), 40)
    OUTSIDE["x_aft_mast"] = ((-10, 44, -96), (-31, 34, -74), 45)
    for k, (eye, aim) in enumerate((((48, 12, 118), (18, 13, 100)), ((-48, 12, 118), (-18, 13, 100)),
                                    ((48, 12, -118), (18, 13, -138)), ((-48, 12, -118), (-18, 13, -138)),
                                    ((52, 24, -60), (24, 16, -78)), ((50, 24, -118), (24, 18, -134)))):
        OUTSIDE["x_sponson_%d" % k] = (eye, aim, 50)
    for k, (eye, aim) in enumerate((((-62, 26, 30), (-30, 15, 8)), ((-62, 26, -20), (-30, 15, -40)),
                                    ((-58, 25, -84), (-26, 15, -104)), ((60, 26, -40), (28, 15, -60)))):
        OUTSIDE["x_elevator_%d" % k] = (eye, aim, 55)
    for k, (eye, aim) in enumerate((((34, 15, 60), (22, 17.5, 30)), ((-38, 15, 110), (-18, 17.5, 80)),
                                    ((34, 24, 150), (8, 17, 150)), ((0, 8, 215), (0, 12, 160)),
                                    ((18, 4, -200), (0, 8, -160)), ((-26, 19, -192), (0, 13, -162)),
                                    ((30, -16, -185), (0, -7, -148)), ((60, -8, -110), (12, -8, -130)))):
        OUTSIDE["x_detail_%d" % k] = (eye, aim, 55)
    for k, (eye, aim) in enumerate((((-8, 30, -132), (6, 19, -150)), ((10, 28, 120), (-2, 19, 90)),
                                    ((6, 30, 30), (-8, 19, 0)), ((-6, 28, -30), (-26, 19, -8)),
                                    ((8, 27, -96), (-24, 19, -120)), ((14, 30, -60), (28, 19, -80)))):
        OUTSIDE["x_deck_%d" % k] = (eye, aim, 60)


def render(sc, path, eye, target, fov, light="flat", clip=0.04, plan=False, size=(800, 500)):
    ob = sc.camera
    cam = ob.data
    if fov < 0:
        cam.type, cam.ortho_scale = "ORTHO", -fov
    else:
        cam.type, cam.sensor_fit, cam.angle = "PERSP", "HORIZONTAL", math.radians(fov)
    cam.clip_start, cam.clip_end = clip, 3000
    ob.location = B(eye)
    if plan:                                     # looking down, bow to the right, port up
        ob.rotation_euler = (0.0, 0.0, math.radians(-90))
    else:
        ob.rotation_euler = (B(target) - B(eye)).to_track_quat("-Z", "Y").to_euler()
    sc.display.shading.light = "FLAT" if light == "flat" else "STUDIO"
    sc.render.resolution_x, sc.render.resolution_y = size
    sc.render.filepath = path
    bpy.ops.render.render(write_still=True)


def main():
    args = sys.argv[sys.argv.index("--") + 1:]
    assets, out, wanted = os.path.abspath(args[0]), os.path.abspath(args[1]), args[2:]
    sc = load(assets)
    outside()
    for name, (y, x0, x1, z0, z1) in ROOMS.items():
        if wanted and not any(name.startswith(w) for w in wanted):
            continue
        cx, cz = (x0 + x1) / 2, (z0 + z1) / 2
        cut = 2.15 if y != 8.0 else 5.0
        high = y + 40
        wide = max(z1 - z0, (x1 - x0) * 1.6) + 0.8
        render(sc, os.path.join(out, name + "_0plan.png"), (cx, high, cz), None, -wide, clip=high - (y + cut), plan=True)
        eye_y = y + (1.75 if y != 8.0 else 3.2)
        inset_x, inset_z = min(0.7, (x1 - x0) * 0.1), min(0.7, (z1 - z0) * 0.1)
        for k, (ex, ez) in enumerate(((x0 + inset_x, z0 + inset_z), (x1 - inset_x, z1 - inset_z),
                                      (x1 - inset_x, z0 + inset_z), (x0 + inset_x, z1 - inset_z)), 1):
            reach = 0.62
            aim = (ex + (cx - ex) * 2 * reach, y + 0.7, ez + (cz - ez) * 2 * reach)
            render(sc, os.path.join(out, "%s_%d.png" % (name, k)), (ex, eye_y, ez), aim, 92)
    for name, (eye, aim, fov) in OUTSIDE.items():
        if wanted and not any(name.startswith(w) for w in wanted):
            continue
        render(sc, os.path.join(out, name + ".png"), eye, aim, fov, light="studio", plan=name.startswith("x_top"),
               size=(1000, 625))


if __name__ == "__main__":
    main()

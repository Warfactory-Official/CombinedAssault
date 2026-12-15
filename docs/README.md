# CombinedAssault docs

Mod id `combinedassault`, package `com.wf.combinedassault`. Vehicles on WFLib.

| doc | scope |
|---|---|
| [vehicle-pack-format](vehicle-pack-format.md) | pack layout, sources, defs, glTF node roles, colliders, hit geometry, sockets |
| [hud](hud.md) | HUD presets on wflib UI: selection, divergences |
| [asset-tools](asset-tools.md) | Blender/Blockbench add-ons, validator, player reference |

Tools: `tools/convert_pack.py` (old Limitless layout -> pack), `tools/gen_hulls.py` (colliders), `tools/truck_wheels.py` (MTB `*WheelModel` pieces -> `wheel_<axle>_<l|r>` part frames + probe boxes; spring = static sag 0.11, zeta 0.4 like humvee/m983), `tools/blender/` (authoring add-on, validator; `asset-tools.md`), `tools/bake_addon_armor.py`, `tools/model_icon.py`, `tools/mesh_cull.py` (hidden-triangle cull by ray visibility, `diff` = pixel diff of two models), `tools/toyota_technical.py` (BVP `toyota_jihad_{s5,bmp1}` -> `toyota_technical{,_bmp1}`), `tools/paint_layers.py`, `tools/damage_textures.py`, `tools/script_clips.py`, `tools/pack_scaffold.py`, `tools/def_sockets.py`, `tools/split_stores.py`.

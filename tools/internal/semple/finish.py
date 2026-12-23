"""Bob Semple: interior atlas + meshes into outer.py's model, paint layer, damage sheets, icon.

    python3 tools/internal/semple/finish.py <work dir>
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import interior_m1a2_paint as P  # noqa: E402

MODEL = os.path.join(P.PACK, "models/ground/bob_semple/bob_semple.glb")
SHEETS = os.path.join(P.PACK, "textures/ground/bob_semple")
CAMO = "#4a5436,#7c6040,#30392a"


def tool(name, *args):
    subprocess.run([sys.executable, os.path.join(P.ROOT, "tools", name), *args], cwd=P.ROOT, check=True)


def main():
    work = sys.argv[1]
    P.paint_atlas(work, "Arialbd.TTF").save(os.path.join(SHEETS, "bob_semple_interior.png"), optimize=True)
    tmp = os.path.join(work, "bob_semple.glb")
    P.splice(work, tmp)
    tool("stitch_glb.py", os.path.abspath(tmp))
    os.replace(tmp, MODEL)
    rel = os.path.relpath(SHEETS, P.ROOT)
    tool("paint_layers.py", "mask", rel + "/bob_semple.png", CAMO)
    tool("damage_textures.py", rel + "/bob_semple.png", rel + "/bob_semple_interior.png", rel + "/bob_semple_track.png")
    tool("model_icon.py", "bob_semple")


if __name__ == "__main__":
    main()

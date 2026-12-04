"""Check the built M113 interior for defects (run in Blender, after interior_m113.py).

    blender -b --factory-startup --python "$PWD/tools/internal/interior_m113_audit.py" -- <work dir>

The checks are interior_m1a2_audit.py's, told the M113's moving frames: floating parts, rod ends in mid air, assemblies
cutting into each other, faces lying on one another, fittings right through the lining or the armour, and rider body
boxes (rigs.txt in the work dir). The one thing that turns is the cupola lid with the gun ring; the sweep here takes its
lining round against everything fixed. Lids, ramp and door are checked shut only.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_audit as A  # noqa: E402

A.FRAMES.clear()
A.FRAMES.update({"interior": "hull", "cargo_hatch_l_in": "cargo_l", "cargo_hatch_r_in": "cargo_r",
                 "cupola_hatch_lid_in": "turret", "driver_hatch_lid_in": "driver_lid", "ramp_in": "ramp",
                 "rear_door_in": "door"})
A.ARMOUR.clear()
A.ARMOUR.update({"hull": ("hull", "engine_bay", "engine_block"), "cargo_l": ("cargo_hatch_l",), "cargo_r": ("cargo_hatch_r",),
                 "turret": ("cupola_hatch_lid",), "driver_lid": ("driver_hatch_lid",), "ramp": ("ramp_leaf",),
                 "door": ("rear_door_leaf",)})
A.TURRET_AXIS = (0.15, 0.15)
# fenders and guards as mended: the armour is read from the finished model, not the source
_read = A.M.read_glb
A.M.read_glb = lambda path: _read(os.path.join(A.M.ROOT, A.M.PACK, "models/ground/m113/m113.glb"))
# mounts on what carries them
A.BEDDED.clear()
A.THROUGH = set()
A.FREE_ENDS = set()
A.M.SCREEN_EYES = {}


def sweeps(tris, comp, parts):
    frame = np.array([A.FRAMES[parts[c]["node"]] for c in comp])
    name = [parts[c]["asm"] for c in comp]
    hull = [i for i in range(len(tris)) if frame[i] == "hull"]
    lid = [i for i in range(len(tris)) if frame[i] == "turret"]
    tree = A.tree_of([tris[i] for i in hull])
    yawed = {}
    for deg in range(0, 360, 5):
        for a, b in A.tree_of(A.turned(tris[lid], math.radians(deg))).overlap(tree):
            yawed.setdefault((name[lid[a]], name[hull[b]]), set()).add(deg)
    return yawed, {}


A.sweeps = sweeps
A.PITCH = (0, 0)

if __name__ == "__main__":
    A.main(sys.argv[sys.argv.index("--") + 1])

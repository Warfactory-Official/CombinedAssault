"""Check the built Hilux cab for defects (run in Blender, after interior_hilux.py and interior_hilux_paint.py).

    blender -b --factory-startup --python "$PWD/tools/internal/interior_hilux_audit.py" -- <work dir> [model.glb]

The checks are interior_m1a2_audit.py's: floating parts, rod ends in mid air, assemblies cutting into each other, faces
lying on one another, fittings right through the lining or the truck's steel, and rider body boxes (rigs.txt in the work
dir). Of its own: the steering wheel turned right round and every control through its travel, against what stays put.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_hilux as M  # noqa: E402
import interior_m1a2_audit as A  # noqa: E402

A.FRAMES.clear()
A.FRAMES.update({"interior": "hull", "steering_wheel": "wheel", **{n: n for n in M.PIVOTS}})
A.ARMOUR.clear()
A.ARMOUR.update({"hull": ("body_cab", "body_front", "body_rear"), "wheel": ("interior",), **{n: ("interior",) for n in M.PIVOTS}})
A.BEDDED.clear()
# fittings set into what carries them
A.BEDDED.update({("dash_body", k) for k in ("vent_port", "vent_stbd", "dash_stack", "dash_climate", "dash_switches", "dash_glovebox", "dash_driver", "binnacle", "column", "cowl")})
A.BEDDED.update({("console", k) for k in ("armrest", "gate", "handbrake_boot", "rear_vent", "transfer_lever", "cup_holder", "bottle", "dash_body")})
A.BEDDED.update({("bench_base", "bench_port"), ("bench_base", "bench_stbd"), ("bench_port", "buckles"), ("bench_stbd", "buckles"), ("bench_port", "head_port"),
                 ("bench_stbd", "head_stbd"), ("binnacle", "dials"), ("bottle", "cup_holder"), ("column", "dash_driver"), ("column", "stalks"), ("cowl", "seal_screen"),
                 ("quarter_port", "seal_port"), ("quarter_stbd", "seal_stbd")})
A.BEDDED.update({("grab_front", "seal_stbd"), ("grab_rear_port", "seal_port"), ("grab_rear_stbd", "seal_stbd")})
for pair in list(A.BEDDED):
    A.BEDDED.add(tuple(sorted(pair)))
A.THROUGH = {("steering_wheel", "armour"), ("gear_lever", "armour"), ("handbrake", "armour")}
A.FREE_ENDS = {"stalks", "radio"}
A.M.SCREEN_EYES = {}
A.PITCH = (0, 0)


def sweeps(tris, comp, parts):
    frame = np.array([A.FRAMES[parts[c]["node"]] for c in comp])
    name = [parts[c]["asm"] for c in comp]
    still = [i for i in range(len(tris)) if frame[i] == "hull"]
    tree = A.tree_of([tris[i] for i in still])
    out = {}

    def turn(group, axis, pivot, angles):
        mine = [i for i in range(len(tris)) if frame[i] == group]
        axis = np.asarray(axis, float)
        k = np.array([[0, -axis[2], axis[1]], [axis[2], 0, -axis[0]], [-axis[1], axis[0], 0]])
        for deg in angles:
            a = math.radians(deg)
            r = np.eye(3) + math.sin(a) * k + (1 - math.cos(a)) * k @ k
            for p, q in A.tree_of((tris[mine] - pivot) @ r.T + pivot).overlap(tree):
                out.setdefault((group + ":" + name[mine[p]], name[still[q]]), set()).add(deg)

    turn("wheel", M.WHEEL_AXIS, np.array(M.WHEEL_C), range(0, 360, 10))
    # through the angles the controller gives them
    for part, axis, angles in (("pedal_brake", (1, 0, 0), range(0, -13, -3)), ("pedal_throttle", (1, 0, 0), range(0, 11, 2)),
                               ("handbrake", (1, 0, 0), range(0, -27, -5)), ("gear_lever", (1, 0, 0), range(-8, 9, 2))):
        turn(part, axis, np.array(M.PIVOTS[part]), angles)
    return out, {}


A.sweeps = sweeps

if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    model = args[1] if len(args) > 1 else os.path.join(M.ROOT, M.PACK, M.VEHICLES["toyota_technical"][0])
    reader = A.M.read_glb
    A.M.read_glb = lambda path: reader(model)
    A.main(args[0])

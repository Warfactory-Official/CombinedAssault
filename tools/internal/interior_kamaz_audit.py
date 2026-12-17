"""Check the built KamAZ cab for defects (run in Blender, after interior_kamaz.py and interior_kamaz_paint.py).

    blender -b --factory-startup --python "$PWD/tools/internal/interior_kamaz_audit.py" -- <work dir> [model.glb]

The checks are interior_m1a2_audit.py's: floating parts, rod ends in mid air, assemblies cutting into each other, faces
lying on one another, fittings right through the lining or the truck's steel, and rider body boxes (rigs.txt in the work
dir). Of its own: anything of the fixed body standing in the doorways (seen once a door is open), the steering wheel turned right round and the doors swung open, against everything that stays put.
"""
import json
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_kamaz as M  # noqa: E402
import interior_m1a2_audit as A  # noqa: E402

A.FRAMES.clear()
A.FRAMES.update({"interior": "hull", "steering_wheel": "wheel", "door_l_in": "door_l", "door_r_in": "door_r", **{n: n for n in M.PIVOTS}})
A.ARMOUR.clear()
A.ARMOUR.update({"hull": ("bodyModel",), "wheel": (), "door_l": ("door_l",), "door_r": ("door_r",), **{n: ("interior",) for n in M.PIVOTS}})
A.BEDDED.clear()
# fittings set into what carries them: plates and stays into the dash, bedding sunk into the mattress, handles into the trim
A.BEDDED.update({("column", "dash_body"), ("column", "stalks"), ("dash_body", "seal_glass"), ("bedding", "mattress"),
                 ("first_aid", "mattress"), ("handles_port", "trim_port"), ("handles_stbd", "trim_stbd"),
                 ("dash_body", "dash_locker"), ("dash_body", "dash_middle"), ("dash_body", "defroster"), ("dash_body", "instruments"),
                 ("dash_body", "pedals"), ("dash_body", "under_dash")})
# window rubbers and the divider's cover wrap the steel of the window frame, the glass rubber the pillar between the panes
# and the wheel's hub sits on the head of the column; the lever's boot stands in its flange, the handle in its valve
A.THROUGH = {("window_port", "armour"), ("window_stbd", "armour"), ("seal_glass", "armour"), ("steering_wheel", "armour"),
             ("gear_lever", "armour"), ("handbrake", "armour")}
A.FREE_ENDS = {"stalks", "coat_hooks", "handles_port", "handles_stbd"}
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
    for door, s in (("door_l", 1), ("door_r", -1)):
        # hinged at the front edge, opening outward
        turn(door, (0, 1, 0), np.array((s * 1.216, 2.034, 3.472)), [-s * d for d in range(2, 72, 5)])
    # moving controls through the angles the controller gives them
    for part, axis, angles in (("pedal_brake", (1, 0, 0), range(0, -13, -3)), ("pedal_throttle", (1, 0, 0), range(0, 13, 3)),
                               ("handbrake", (1, 0, 0), range(0, -51, -10)), ("gear_lever", (1, 0, 0), range(-9, 10, 3)), ("gear_lever", (0, 0, 1), range(-9, 10, 3))):
        turn(part, axis, np.array(M.PIVOTS[part]), angles)
    return out, {}


A.sweeps = sweeps


def doorways(model):
    """Faces of the fixed body inside the door openings: [(corners' bounds)]. The tanker came with a second pair of doors there."""
    doc, blob = A.M.read_glb(model)
    tris = [t[0] for t in A.M.triangles(doc, blob, A.M.world_matrices(doc), "bodyModel")]
    out = []
    for t in tris:
        w = np.array([(a, b, 1 - a - b) for a in np.linspace(0, 1, 13) for b in np.linspace(0, 1, 13) if a + b <= 1.0001]) @ t
        x, y, z = np.abs(w[:, 0]), w[:, 1], w[:, 2]
        wide = M.WALL_X - 0.02 - np.maximum(0, y - M.SILL_Y) * 0.0797
        # the opening less 25 mm all round; its lower front corner is cut off by the wheel arch
        if np.any((x > wide) & (x < 1.30) & (y > 1.665) & (y < 2.79) & (z > M.DOOR_Z + 0.025) & (z < 3.44 - np.maximum(0, y - M.SILL_Y) * 0.3187)):
            out.append([np.round(t.min(0), 3).tolist(), np.round(t.max(0), 3).tolist()])
    return out

if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    model = args[1] if len(args) > 1 else os.path.join(M.ROOT, M.PACK, M.VEHICLES["kamaz4310"][0])
    reader = A.M.read_glb
    A.M.read_glb = lambda path: reader(model)
    # the wheel hangs on the column
    A.ARMOUR["wheel"] = ("interior",)
    A.main(args[0])
    found = doorways(model)
    print("== doorway:", len(found))
    for lo, hi in found[:12]:
        print("  ", lo, hi)

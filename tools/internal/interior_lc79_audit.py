"""Check the built Land Cruiser cab for defects (run in Blender, after interior_lc79.py and interior_lc79_paint.py).

    blender -b --factory-startup --python "$PWD/tools/internal/interior_lc79_audit.py" -- <work dir> [model.glb]

The checks are interior_m1a2_audit.py's: floating parts, rod ends in mid air, assemblies cutting into each other, faces
lying on one another, fittings right through the lining or the truck's steel, and rider body boxes (rigs.txt in the work
dir). Of its own: anything of the fixed body standing in the doorways, and the steering wheel turned right round, the doors
swung open and every control through its travel, against what stays put.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_lc79 as M  # noqa: E402
import interior_m1a2_audit as A  # noqa: E402

A.FRAMES.clear()
A.FRAMES.update({"interior": "hull", "steering_wheel": "wheel", "door_l_in": "door_l", "door_r_in": "door_r", **{n: n for n in M.PIVOTS}})
A.ARMOUR.clear()
A.ARMOUR.update({"hull": ("bodyModel",), "wheel": ("interior",), "door_l": ("door_l",), "door_r": ("door_r",), **{n: ("interior",) for n in M.PIVOTS}})
A.BEDDED.clear()
A.THROUGH = set()
A.FREE_ENDS = {"stalks"}
A.M.SCREEN_EYES = {}
A.PITCH = (0, 0)
HINGE = (1.175, 1.195, 1.169)
SWING = 70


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
        turn(door, (0, 1, 0), np.array((s * HINGE[0], *HINGE[1:])), [-s * d for d in range(2, SWING + 1, 4)])
    # through the angles the controller gives them
    for part, axis, angles in (("pedal_brake", (1, 0, 0), range(0, -13, -3)), ("pedal_throttle", (1, 0, 0), range(0, -11, -2)), ("handbrake", (1, 0, 0), range(0, 11, 2)),
                               ("gear_lever", (1, 0, 0), range(-9, 10, 3)), ("gear_lever", (0, 0, 1), range(-9, 10, 3))):
        turn(part, axis, np.array(M.PIVOTS[part]), angles)
    return out, {}


A.sweeps = sweeps


def doorways(model):
    """Faces of the fixed body inside the door openings."""
    doc, blob = A.M.read_glb(model)
    tris = [t[0] for t in A.M.triangles(doc, blob, A.M.world_matrices(doc), "bodyModel")]
    w = np.array([(a, b, 1 - a - b) for a in np.linspace(0, 1, 13) for b in np.linspace(0, 1, 13) if a + b <= 1.0001])
    out = []
    for t in tris:
        q = w @ t
        x, y, z = np.abs(q[:, 0]), q[:, 1], q[:, 2]
        front = np.minimum(1.145, np.where(y > 1.20, 1.145 - (y - 1.20) * 0.68, 1.145))
        if np.any((x > 1.05) & (x < 1.26) & (y > 0.51) & (y < 2.09) & (z > -0.24) & (z < front)):
            out.append([np.round(t.min(0), 3).tolist(), np.round(t.max(0), 3).tolist()])
    return out


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    model = args[1] if len(args) > 1 else os.path.join(M.ROOT, M.PACK, "models/ground/%s/%s.glb" % (M.VEHICLE, M.VEHICLE))
    reader = A.M.read_glb
    A.M.read_glb = lambda path: reader(model)
    A.main(args[0])
    found = doorways(model)
    print("== doorway:", len(found))
    for lo, hi in found[:12]:
        print("  ", lo, hi)

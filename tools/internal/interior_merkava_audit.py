"""Check the built Merkava interior for defects (run in Blender, after interior_merkava.py).

    blender -b --factory-startup --python "$PWD/tools/internal/interior_merkava_audit.py" -- <work dir>

The checks are interior_m1a2_audit.py's, told the Merkava's frames, gun pivot and pitch range, and sight screens, plus
one of its own: turret fittings above and below the floor that read as one thing passing through it.
"""
import json
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_audit as A  # noqa: E402
import interior_merkava as M  # noqa: E402

A.FRAMES.clear()
A.FRAMES.update({"interior_hull": "hull", "body_back": "hull", "interior_turret": "turret", "turret_back": "turret",
                 "interior_screens": "turret", "interior_breech": "breech", "loader_hatch_lid_in": "loader_lid",
                 "commander_hatch_lid_in": "commander_lid", "driver_hatch_lid_in": "driver_lid",
                 "rear_door_upper_in": "door_upper", "rear_door_lower_in": "door_lower"})
A.ARMOUR.clear()
A.ARMOUR.update({"hull": ("body",), "turret": ("turret",), "breech": ("cannon", "barrel"), "loader_lid": ("loader_hatch_lid",),
                 "commander_lid": ("commander_hatch_lid",), "driver_lid": ("driver_hatch_lid",),
                 "door_upper": ("rear_door_upper",), "door_lower": ("rear_door_lower",)})
A.PIVOT = np.array((0.0, 1.808, 1.296))
A.PITCH = (-14, 5)
A.TURRET_LOW = 1.69
A.SWEEP_SHELLS = True
A.TURRET_AXIS = (0.0, 0.2)
# mounts on what carries them
A.BEDDED.clear()
A.BEDDED.update({("breech", "coax"), ("cdr_footrest", "cdr_seat"), ("hull_halon", "port_lines"), ("hydraulics", "port_lines")})
# grips and levers
A.FREE_ENDS = {"steering", "rear_door"}
# the gun through its mantlet, door furniture within the door
A.THROUGH = {("breech", "armour"), ("rear_door", "armour")}
A.M.SCREEN_EYES = M.SCREEN_EYES
# the loader's hatch lining hangs well under its lid in the source model, and moves with it
_floating = A.floating
A.floating = lambda *a: [row for row in _floating(*a) if row[0] != "loader_lid"]



def reads_through_floor(work):
    """Turret fittings that look like one thing passing through the floor, though nothing touches: under solid floor
    (outside the ring opening) one just below the hull lining and one just above the floor over the same spot of the
    plan. -> {(below, above): plan cells}"""
    mesh = np.load(os.path.join(work, "mesh.npz"))
    with open(os.path.join(work, "parts.json")) as f:
        parts = json.load(f)
    p, index, comp = (mesh["interior_turret|" + k] for k in "pic")
    cells = {}
    for t, c in zip(p[index.reshape(-1, 3)], comp):
        asm = parts[str(int(c))]["asm"]
        if asm.startswith("shell"):
            continue
        for q in A.samples(t, 0.012):
            if np.hypot(q[0] - A.TURRET_AXIS[0], q[2] - A.TURRET_AXIS[1]) < 0.99:
                continue
            band = 0 if 1.45 < q[1] < 1.668 else (1 if 1.712 < q[1] < 1.95 else None)
            if band is not None:
                cells.setdefault((int(q[0] // 0.03), int(q[2] // 0.06)), (set(), set()))[band].add(asm)
    out = {}
    for below, above in cells.values():
        for pair in ((lo, hi) for lo in below for hi in above):
            out[pair] = out.get(pair, 0) + 1
    return out


if __name__ == "__main__":
    work = sys.argv[sys.argv.index("--") + 1]
    A.main(work)
    found = reads_through_floor(work)
    print("== reads_through_floor:", len(found))
    for pair, count in sorted(found.items()):
        print("  ", list(pair), count)

"""Check the built T-90 interior for defects (run in Blender, after interior_t90.py and interior_t90_paint.py).

    blender -b --factory-startup --python "$PWD/tools/internal/interior_t90_audit.py" -- <work dir> [finished model]

The checks are interior_m1a2_audit.py's, told the T-90's frames, gun pivot and pitch range, turret axis and sight
screens. The armour is the finished model's drawn outer meshes (the pack's, unless a model is named): the plates the
paint script hides are not there to touch or pierce. Lids are checked shut only.
"""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_audit as A  # noqa: E402
import interior_t90 as M  # noqa: E402

A.FRAMES.clear()
A.FRAMES.update({"interior_hull": "hull", "body_back": "hull", "interior_turret": "turret", "turret_back": "turret",
                 "interior_screens": "turret", "interior_breech": "breech", "commander_hatch_lid_in": "commander_lid",
                 "gunner_hatch_lid_in": "gunner_lid", "driver_hatch_lid_in": "driver_lid"})
A.ARMOUR.clear()
A.ARMOUR.update({"hull": ("body",), "turret": ("turret",), "breech": ("cannon", "barrel"),
                 "commander_lid": ("commander_hatch_lid",), "gunner_lid": ("gunner_hatch_lid",),
                 "driver_lid": ("driver_hatch_lid",)})
A.PIVOT = np.array(M.PIVOT)
A.PITCH = (-14, 5)
A.TURRET_LOW = 1.465
A.SWEEP_SHELLS = True
A.TURRET_AXIS = M.AXIS
A.BEDDED.clear()
A.BEDDED.update({
    # the gun's own parts built into one another
    ("barrel_root", "cradle"), ("breech_block", "cradle"), ("breech_block", "guard"), ("breech_block", "recoil"),
    ("cradle", "recoil"), ("coax", "cradle"),
    # footrest struts from the seats, cables and pipes into the boxes they feed, the sights' joint
    ("cdr_seat", "cdr_seat_foot"), ("gnr_seat", "gnr_seat_foot"), ("bulkhead_pipes", "heater"), ("heater", "pdb"),
    ("bulkhead_pipes", "starboard_runs"), ("fuel_front", "starboard_runs"), ("sight_day", "sight_thermal"),
    # the rammer chain on the lift, the trunnion arms in the cradle
    ("az_lift", "rammer"), ("cradle", "trunnions"), ("barrel_root", "trunnions"), ("coax", "trunnions"),
    ("batteries", "port_runs"), ("gnr_junction", "gnr_panel")})
# grips, levers
A.FREE_ENDS = {"drv_tillers", "drv_gearbox", "gnr_handles", "cdr_sight", "breech_block", "coax"}
# the gun through its mantlet; and fittings that stand over outer armour which hangs into the turret room or the glacis,
# to cover it: the sight head's underside, a box by the commander, the rear flank and roof rails, the driver's periscope block
A.THROUGH = {("barrel_root", "armour"), ("sight_mount", "shell_turret_roof"), ("roof_rail_l", "shell_turret_roof"),
             ("roof_rail_r", "shell_turret_roof"), ("trunnions", "armour"), ("trunnions", "shell_turret_walls"), ("sight_mount", "armour"), ("cdr_junction", "armour"), ("firstaid", "armour"),
             ("roof_rail_l", "armour"), ("roof_rail_r", "armour"), ("drv_periscopes", "armour"), ("drv_periscopes", "shell_nose")}
A.M.SCREEN_EYES = M.SCREEN_EYES

if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    model = args[1] if len(args) > 1 else os.path.join(M.ROOT, M.PACK, "models/ground/t90/t90.glb")
    _read = A.M.read_glb
    A.M.read_glb = lambda path: _read(model)
    A.main(args[0])

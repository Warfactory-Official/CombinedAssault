"""Mi-24VP assault helicopter.

    blender -b --factory-startup --python "$PWD/tools/internal/model_mi24.py" -- <work dir>
    python3 tools/internal/mi24_paint.py <work dir> [--out dir]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402
import mi24_inner as I  # noqa: E402
import mi24_outer as O  # noqa: E402
import mi24_shape as S  # noqa: E402

W, HH = 4088, 1360


def main(work):
    os.makedirs(work, exist_ok=True)
    T.SIZE = W
    T.reset()
    O.build()
    pivots, screens = I.build()
    p = lambda q: S.raw(q[1], q[0])
    a, b = p(S.X(4.780, 0.085)), p(S.X(4.220, 0.085))
    T.finish(work, [(0, 0, W, HH)], {"vehicle": "mi24", "sheet": [W, HH], "axles": [], "pivots": pivots, "screens": screens, "handles": O.HANDLES,
                                     "canopy_hinge": ((a + b) / 2).tolist(), "canopy_drop": float((b[1] - a[1]) / (a[2] - b[2])),
                                     "door_hinge": (S.raw(S.s_at(1.930, 3.580), 3.580) * (-1, 1, 1)).tolist(),
                                     "cabin_hinges": [S.raw(S.s_at(y, 1.0), 1.0).tolist() for y in (S.DOOR_Y[1], S.DOOR_Y[0])], "gear_door_hinge": list(O.DOOR_HINGE),
                                     "shape": {"hub": O.HUB, "tail_hub": O.TAIL_HUB, "nose": [O.NOSE_PIVOT, O.NOSE], "main": [O.MAIN_PIVOT, O.MAIN], "door_open": O.DOOR_OPEN, "gun": O.GUN, "muzzle": O.MUZZLE, "sight": O.SIGHT,
                                               "tubes": O.TUBES, "pods": O.PODS, "tube_z": O.TUBE_Z[1], "pod_z": O.POD_Z[1], "pilot": S.PILOT, "gunner": S.GUNNER, "troop": S.TROOP}},
             samples=int(os.environ.get("AO_SAMPLES", 40)), distance=0.6)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--") + 1])

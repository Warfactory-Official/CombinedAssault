"""MH-60L gunship.

    blender -b --factory-startup --python "$PWD/tools/internal/model_mh60l.py" -- <work dir>
    python3 tools/internal/mh60l_paint.py <work dir> [--out dir]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402
import mh60l_inner as I  # noqa: E402
import mh60l_outer as O  # noqa: E402
import mh60l_shape as S  # noqa: E402

W, HH = 4088, 1360


def main(work):
    os.makedirs(work, exist_ok=True)
    T.SIZE = W
    T.reset()
    O.build()
    pivots, screens = I.build()
    T.finish(work, [(0, 0, W, HH)], {"vehicle": "mh60l", "sheet": [W, HH], "axles": [], "pivots": pivots, "screens": screens, "sight": O.SIGHT, "gun": O.GUN, "muzzle": O.MUZZLE, "pod": [*O.POD, O.POD_Z[1]], "hub_t": O.HUB_T, "cant": O.CANT,
                                     "eye": S.EYE, "cabin_eye": S.CABIN_EYE, "seats": I.SEATS, "hinge": [float(S.tube(S.s_at(1.25, 2.0), 2.0)[0]) - 0.010, 1.500, 2.020], "handles": O.HANDLE,
                                     "handle_x": {k: float(S.tube(S.s_at(y, z), z)[0]) for k, (z, y) in O.HANDLE.items()}, "slide": [S.SLIDE_OUT, S.SLIDE, S.GUN_SLIDE], "flare_z": O.FLARE_Z},
             samples=int(os.environ.get("AO_SAMPLES", 40)), distance=0.6)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--") + 1])

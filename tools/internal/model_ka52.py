"""Ka-52 attack helicopter.

    blender -b --factory-startup --python "$PWD/tools/internal/model_ka52.py" -- <work dir>
    python3 tools/internal/ka52_paint.py <work dir> [--out dir]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402
import ka52_inner as I  # noqa: E402
import ka52_outer as O  # noqa: E402
import ka52_shape as S  # noqa: E402

W, HH = 4088, 1360


def main(work):
    os.makedirs(work, exist_ok=True)
    T.SIZE = W
    T.reset()
    O.build()
    pivots, screens = I.build()
    a, b = S.raw(S.DOOR[0][1], 2.50), S.raw(S.DOOR[-1][1], 1.40)
    T.finish(work, [(0, 0, W, HH)], {"vehicle": "ka52", "sheet": [W, HH], "axles": [], "pivots": pivots, "screens": screens, "hinge": S.HINGE, "hinge_drop": float((b[1] - a[1]) / (a[2] - b[2])),
                                     "sight": O.SIGHT, "gun": O.GUN, "muzzle": O.MUZZLE, "tubes": O.TUBES, "eye": S.EYE}, samples=int(os.environ.get("AO_SAMPLES", 40)), distance=0.6)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--") + 1])

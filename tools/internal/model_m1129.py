"""M1129 mortar carrier.

    blender -b --factory-startup --python "$PWD/tools/internal/model_m1129.py" -- <work dir>
    python3 tools/internal/m1129_paint.py <work dir> [--out dir]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402
import m1129_inner as I  # noqa: E402
import m1129_outer as O  # noqa: E402

W, HH = 2720, 1360


def main(work):
    os.makedirs(work, exist_ok=True)
    T.SIZE = W
    T.reset()
    O.build()
    pivots, screens = I.build()
    T.finish(work, [(0, 0, W, HH)], {"vehicle": "m1129", "sheet": [W, HH], "axles": list(O.AXLES), "pivots": pivots, "screens": screens, "lean": I.LEAN}, samples=40, distance=0.6)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--") + 1])

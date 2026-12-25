"""M1129 mortar carrier.

FIXME: the pack's GLB has the lower hull beside wheels 0 / 1 narrowed to x 0.663, m1129_outer.py not => only the inner meshes may go into it.

    blender -b --factory-startup --python "$PWD/tools/internal/model_m1129.py" -- <work dir>
    python3 tools/internal/m1129_paint.py <work dir> [--out dir]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402
import m1129_inner as I  # noqa: E402
import m1129_outer as O  # noqa: E402

W, HH, IN = 2720, 1360, 2048


def main(work):
    os.makedirs(work, exist_ok=True)
    T.SIZE = W
    T.reset()
    O.build()
    ao = int(os.environ.get("AO_SAMPLES", 40))
    T.finish(work, [(0, 0, W, HH)], {"vehicle": "m1129", "sheet": [W, HH], "axles": list(O.AXLES)}, samples=ao, distance=0.6)
    T.SIZE = IN
    T.reset()
    pivots, screens = I.build()
    if "KEEP_UNSEEN" not in os.environ:                          # contacts of cabin_sweep --loose
        T.cull_unseen(I.LOOKS)
    inner = os.path.join(work, "inner")
    os.makedirs(inner, exist_ok=True)
    T.finish(inner, [(0, 0, IN, IN)], {"vehicle": "m1129", "sheet": [IN, IN], "axles": list(O.AXLES), "eye": I.DRIVER_EYE.tolist(), "pivots": pivots, "screens": screens, "lean": I.LEAN}, samples=ao, distance=0.45)


if __name__ == "__main__":
    main(sys.argv[sys.argv.index("--") + 1])

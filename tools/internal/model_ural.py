"""Ural-4320 6x6 troop and cargo truck: body, cab and load bed in one build, after a scale drawing, photographs and the maker's handbook.

    blender -b --factory-startup --python "$PWD/tools/internal/model_ural.py" -- <work dir> [outer]
    python tools/internal/ural_paint.py <work dir> [--out dir]

Keeps from the model of commit SOURCE only its nodes: seats, wheels, doors. Everything drawn is new, at life size.
The sheet is 2720 x 1360: the truck has no paint schemes, so only the three damage states are stacked (see model_ch47.py).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402

SOURCE = "46e05ddf"
W, H = 2720, 1360


def main(work, only=None):
    os.makedirs(work, exist_ok=True)
    T.SIZE = W
    T.reset()
    import ural_outer as O
    import ural_shape as U
    doors, handles = O.build()
    extra = {"pivots": {}, "screens": {}}
    if only != "outer":
        import ural_cab as C
        pivots, screens = C.build()
        extra = {"pivots": pivots, "screens": screens}
    T.finish(work, [(0, 0, W, H)], {"vehicle": "ural_4320", "source": SOURCE, "sheet": [W, H], "body": O.GREEN, "doors": doors, "handles": handles, "axles": list(U.AXLES), **extra}, samples=40, distance=0.6)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0], *args[1:2])

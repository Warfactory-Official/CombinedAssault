"""Boeing CH-47F Chinook: airframe, cockpit and cabin in one build, after photographs of US Army, Dutch and Japanese aircraft.

    blender -b --factory-startup --python "$PWD/tools/internal/model_ch47.py" -- <work dir> [outer]
    python tools/internal/ch47_paint.py <work dir> [--out dir]

Keeps from the model of commit SOURCE only its nodes: seats, guns, hitch, lights, parts. Everything drawn is new.
The sheet is 4088 x 1360: without paint schemes GemRender stacks the three damage states one above the other, so a tile may be
4096 wide, but at most 1364 high; an untextured material beside it would add rows and push it over.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402

SOURCE = "46e05ddf"
W, H = 4088, 1360


def main(work, only=None):
    os.makedirs(work, exist_ok=True)
    T.SIZE = W
    T.reset()
    import ch47_outer as O
    hinges = O.build()
    extra = {}
    if only != "outer":
        import ch47_cabin as C
        import ch47_cockpit as P
        hinges.update(C.build())
        pivots, screens = P.build()
        hinges.update(pivots)
        extra = {"screens": screens}
    T.finish(work, [(0, 0, W, H)], {"vehicle": "ch47", "source": SOURCE, "sheet": [W, H], "body": O.OLIVE, "hinges": hinges, **extra}, samples=40, distance=0.7)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0], *args[1:2])

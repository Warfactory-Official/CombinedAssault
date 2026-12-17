"""MD/Boeing AH-6M Little Bird: airframe, rotors, cockpit and cabin in one build, after photographs of 160th SOAR aircraft.

    blender -b --factory-startup --python "$PWD/tools/internal/model_ah6.py" -- <work dir> [outer]
    python tools/internal/ah6_paint.py <work dir> [--out dir]
    python tools/internal/ah6_displays.py

Keeps from the model of commit SOURCE only its nodes: seats, weapons, lights, parts. Everything drawn is new. One sheet of 1360,
the most that leaves room for damage tiles and paint schemes; the glass is a see-through patch of the same sheet.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import truck_kit as T  # noqa: E402

SOURCE = "46e05ddf"
SIZE = 1360


def main(work, only=None):
    os.makedirs(work, exist_ok=True)
    T.SIZE = SIZE
    T.reset()
    import ah6_outer as O
    moved, screens = O.build(), {}
    if only != "outer":
        import ah6_cockpit as C
        more, screens = C.build()
        moved.update(more)
    T.finish(work, [(0, 0, SIZE, SIZE)], {"vehicle": "ah_6", "source": SOURCE, "body": O.BODY, "mask": True, "moved": moved, "screens": screens}, samples=40, distance=0.5)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    main(args[0], *args[1:2])

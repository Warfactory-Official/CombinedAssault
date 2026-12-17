#!/usr/bin/env python3
"""Live instrument panel of the Ural-4320's cab, dials and lamps where the maker's handbook (fig. 15) and photographs show them.

    python3 tools/internal/ural_dash.py [layout.json]

Same workings as kamaz_dash.py, whose functions are used on these tables: the cab (ural_cab.py) takes bezels and the slot mesh
from them, the painter the faces at rest. Speed, revs, gear, fuel, damage, handbrake and lights come from the mod; oil, coolant,
air, tyre pressure and current have no model there and follow the engine.
Panel coordinates: metres from the panel's middle, dx to port (left as the driver sees it), v up.
"""
import importlib.util
import os
import sys

_HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("ural_dash_kit", os.path.join(_HERE, "kamaz_dash.py"))
D = importlib.util.module_from_spec(_spec)                                    # a copy of its own, the KamAZ's tables stay
_spec.loader.exec_module(D)

D.CX, D.PW, D.PH = 0.432, 0.800, 0.300
D.OUT = "src/main/resources/assets/combinedassault/wf_ui/layouts/ural_dash.json"
RED, GREEN, AMBER = D.RED, D.GREEN, D.AMBER
BIG, SMALL = D.BIG, D.SMALL

D.GAUGES = {"air": (0.318, 0.028, 0.042), "temp": (0.226, 0.082, 0.031), "oil": (0.226, 0.004, 0.031), "speed": (0.126, 0.048, 0.056),
            "rpm": (-0.012, 0.048, 0.056), "fuel": (-0.112, 0.082, 0.031), "amp": (-0.112, 0.004, 0.031), "tyre": (-0.204, 0.004, 0.039)}
D.SCALE = {**D.SCALE,
           "temp": (SMALL, (40, 120), 4, 1, {40: "40", 80: "80", 120: "120"}, "°C", -0.42, [(100, 120, RED)]),
           "oil": (SMALL, (0, 10), 5, 1, {2: "2", 6: "6", 10: "10"}, "МАСЛО", -0.42, [(0, 1, RED)]),
           "amp": (SMALL, (-50, 50), 4, 1, {-50: "50", 0: "0", 50: "50"}, "А", -0.42, []),
           "fuel": (SMALL, (0, 1), 4, 1, {0: "0", 0.5: "0,5", 1: "П"}, "ТОПЛ", -0.42, [(0, 0.15, RED)]),
           "tyre": (BIG, (0, 8), 8, 1, {v: str(v) for v in (0, 2, 4, 6, 8)}, "ШИНЫ", -0.70, [(0, 1.0, RED), (2.5, 3.6, GREEN)])}
D.NEEDLES = {**D.NEEDLES, "tyre": [("dash.check_tires ? 1.1 : smooth(3.2 * (1 - exp(-since(dash.engine_on) / 6)), 0.4)", "needle")]}
D.GEAR = (0.057, -0.034, 0.036, 0.026)
D.LAMPS = [
    (0.222, -0.092, 0.270, 0.027, [("ДВИГ", "red", "dash.check_engine"), ("МАСЛО", "red", "since(dash.engine_on) < 2.2"), ("ВОЗД", "red", "since(dash.engine_on) < 3"),
                                   ("КОРП", "red", "vehicle.hull < 0.5"), ("СТ.Т", "red", "dash.handbrake"), ("ШИНЫ", "amber", "dash.check_tires")]),
    (-0.108, -0.092, 0.270, 0.027, [("ТОПЛ", "amber", "dash.fuel < 0.15"), ("РАБ", "green", "true"), ("ФАРЫ", "green", "vehicle.light_head"),
                                    ("ДАЛЬН", "blue", "vehicle.light_high"), ("ПОВ", "green", "false"), ("ЭФУ", "amber", "since(dash.engine_on) < 4")])]
SWITCHES = [(dx, v) for v in (0.092, 0.018, -0.056) for dx in (-0.300, -0.355)]             # two columns of rockers
SPEAKER = (-0.204, 0.092, 0.034)

if __name__ == "__main__":
    sys.argv = sys.argv[:2]
    D.main()

#!/usr/bin/env python3
"""Live screens of the M142's cab: the truck's instrument panel after figure 2-1 of TM 9-2320-366-10-1, the fire control display and
the map display.

    python3 tools/internal/m142_dash.py [folder of wf_ui/layouts]

The panel uses kamaz_dash.py's functions on these tables. Speed, gear, fuel, damage, parking brake and lights come from the mod; oil,
water, air and voltage have no model there and follow the engine. Fire control: the launcher's `computer` values.
Panel coordinates: metres from the panel's middle, dx to port (left as the driver sees it), v up.
"""
import importlib.util
import json
import os
import sys

_HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("m142_dash_kit", os.path.join(_HERE, "kamaz_dash.py"))
D = importlib.util.module_from_spec(_spec)                                    # a copy of its own, the KamAZ's tables stay
_spec.loader.exec_module(D)

OUT = "src/main/resources/assets/combinedassault/wf_ui/layouts"
D.CX, D.PW, D.PH = 0.560, 0.660, 0.300
RED, GREEN, AMBER, BIG, SMALL = D.RED, D.GREEN, D.AMBER, D.BIG, D.SMALL
RPM = "max(nz(dash.rpm, 0), 700)"
D.GAUGES = {"oil": (0.165, 0.009, 0.031), "speed": (0.025, 0.003, 0.053), "fuel": (-0.115, 0.009, 0.031), "air1": (0.165, -0.090, 0.031), "air2": (0.082, -0.100, 0.031),
            "volts": (-0.032, -0.100, 0.031), "temp": (-0.115, -0.090, 0.031)}
D.SCALE = {
    "speed": (BIG, (0, 80), 8, 1, {v: str(v) for v in range(0, 81, 20)}, "MPH", -0.64, []),
    "oil": (SMALL, (0, 120), 4, 1, {0: "0", 60: "60", 120: "120"}, "OIL", -0.42, [(0, 15, RED)]),
    "fuel": (SMALL, (0, 1), 4, 1, {0: "E", 0.5: "1/2", 1: "F"}, "FUEL", -0.42, [(0, 0.15, RED)]),
    "air1": (SMALL, (0, 150), 5, 1, {0: "0", 60: "60", 150: "150"}, "FRONT", -0.42, [(0, 60, RED)]),
    "air2": (SMALL, (0, 150), 5, 1, {0: "0", 60: "60", 150: "150"}, "REAR", -0.42, [(0, 60, RED)]),
    "volts": (SMALL, (18, 32), 7, 0, {18: "18", 24: "24", 32: "32"}, "VOLTS", -0.42, [(18, 22, RED), (25, 30, GREEN)]),
    "temp": (SMALL, (100, 260), 4, 1, {100: "100", 180: "180", 260: "260"}, "WATER", -0.42, [(230, 260, RED)])}
_air = "smooth(%d - 24 * exp(-since(dash.engine_on) / %d)%s, 0.5)"
D.NEEDLES = {
    "speed": [("smooth(dash.speed * 0.621, 0.12)", "needle")], "fuel": [("smooth(dash.fuel, 0.4)", "needle")],
    "oil": [("smooth(14 + 52 * %s / 2600, 0.25)" % RPM, "needle")], "temp": [("smooth(104 + 78 * (1 - exp(-since(dash.engine_on) / 45)), 0.5)", "needle")],
    "air1": [(_air % (118, 9, ""), "needle")], "air2": [(_air % (112, 11, " - (dash.handbrake ? 14 : 0)"), "needle")],
    "volts": [("smooth(27.8 - 2.6 * exp(-since(dash.engine_on) / 3), 0.4)", "needle")]}
D.GEAR = (0.2575, 0.026, 0.056, 0.032)                       # the selector's window
D.LAMPS = [
    (0.025, 0.117, 0.300, 0.024, [("STOP", "red", "vehicle.hull < 0.35"), ("HI BEAM", "blue", "vehicle.light_high"), ("PARK", "red", "dash.handbrake"), ("LIGHTS", "green", "vehicle.light_head"),
                                  ("OIL", "red", "since(dash.engine_on) < 2.2"), ("CHEM", "amber", "false")]),
    (0.025, 0.088, 0.300, 0.024, [("AIR FR", "red", "since(dash.engine_on) < 3"), ("AIR RR", "red", "since(dash.engine_on) < 4"), ("ENGINE", "amber", "dash.check_engine"), ("CTIS", "amber", "dash.check_tires"),
                                  ("FUEL", "amber", "dash.fuel < 0.15"), ("TRANS", "amber", "false")])]
SWITCHES = [(dx, 0.105) for dx in (0.292, 0.256, 0.220, -0.168, -0.208, -0.248, -0.288)]
SELECTOR = (0.2575, -0.036, 0.102, 0.186)                    # dx, v, width, height: push-button gear selector
LIGHTS = (-0.205, -0.078, 0.080, 0.104)                      # light switch with its three levers
MINDER, KNOB, KEY, BUTTON = (-0.238, 0.016, 0.030), (-0.178, 0.030, 0.011), (-0.292, -0.040, 0.014), (-0.292, -0.098, 0.018)

FCS_W, FCS_H = 168, 112                                      # units; the glass is 0.210 x 0.140 m
MAP_W, MAP_H = 128, 92                                       # 0.180 x 0.129 m

CONST = {"bg": "#ff04090a", "fg": "#ffe6ede6", "dim": "#ff86978c", "line": "#ff2b3b34", "green": "#ff4fe07c", "amber": "#ffffb02e", "red": "#ffff4b36", "cyan": "#ff55c8ff", "bar": "#ff12211b"}
place = lambda x, y, child, pivot=None: {"type": "place", "x": x, "y": y, "child": child, **({"pivot": pivot} if pivot else {})}
text = lambda x, y, s, c="$fg", k=0.7, pivot=None: place(x, y, {"type": "text", "text": s, "color": c, "scale": k}, pivot)
rect = lambda x, y, w, h, c: place(x, y, {"type": "rect", "w": w, "h": h, "color": c})
line = lambda x0, y0, x1, y1, c="$fg", w=0.7: {"type": "line", "x0": x0, "y0": y0, "x1": x1, "y1": y1, "width": w, "color": c}
when = lambda cond, then, other=None: {"type": "when", "if": cond, "then": then, **({"else": other} if other else {})}
stack = lambda c: {"type": "stack", "children": c}
frame = lambda x, y, w, h, c="$line", t=0.6: [line(x, y, x + w, y, c, t), line(x, y + h, x + w, y + h, c, t), line(x, y, x, y + h, c, t), line(x + w, y, x + w, y + h, c, t)]
turn = lambda x, y, a, children: place(x, y, {"type": "transform", "rotate": a, "child": stack(children)})


def fire_control():
    """Round and state, lay and stops, range and flight time, the launcher seen from the side and from above."""
    c = [rect(0, 0, FCS_W, FCS_H, "$bg"), rect(0, 0, FCS_W, 11, "$bar"), text(4, 2.6, "M142 FIRE CONTROL", "$cyan", 0.68)]
    c += [when("computer.state == computer.state.ready", text(FCS_W - 4, 2.6, "READY", "$green", 0.72, "top_right")),
          when("computer.state == computer.state.loading", text(FCS_W - 4, 2.6, "LOADING", "$amber", 0.72, "top_right")),
          when("computer.state == computer.state.unloaded", text(FCS_W - 4, 2.6, "EMPTY", "$red", 0.72, "top_right")),
          when("computer.state == computer.state.stowed", text(FCS_W - 4, 2.6, "STOWED", "$dim", 0.72, "top_right"))]
    rows = [("ELEV", "{computer.elevation|.1} DEG", "$fg"), ("AZ", "{trunc(computer.bearing)|03} DEG", "$fg"), ("STOPS", "{trunc(computer.stop_low)} / {trunc(computer.stop_high)}", "$dim"),
            ("PITCH", "{computer.hull_pitch|.1}", "$dim"), ("ROLL", "{computer.hull_roll|.1}", "$dim")]
    for k, (a, b, colour) in enumerate(rows):
        y = 16 + 9.4 * k
        c += [text(4, y, a, "$dim", 0.62), text(80, y, b, colour, 0.72, "top_right")]
    c += [line(0, 64, 84, 64, "$line"), when("computer.state == computer.state.unloaded || computer.state == computer.state.stowed", text(4, 67.5, "NO ROCKETS", "$dim", 0.62), text(4, 68.2, "{primary.round}", "$amber", 0.40)),
          text(4, 77, "LOADED", "$dim", 0.62), text(80, 76.7, "{primary.ammo}", "$green", 0.72, "top_right"),
          when("computer.has_round", stack([text(4, 86.4, "RANGE", "$dim", 0.62), text(80, 86.1, "{trunc(computer.range)} M", "$green", 0.72, "top_right")]),
               stack([text(4, 86.4, "GUIDE", "$dim", 0.62), text(80, 86.1, "GPS / INS", "$green", 0.72, "top_right")]))]
    c += frame(4, 97, 76, 8) + [when("computer.state == computer.state.loading", place(5, 98, {"type": "bar", "value": "clamp(computer.load_progress, 0, 1)", "w": 74, "h": 6, "fill": "$amber", "back": "#ff0f1512"}),
                                     when("computer.state == computer.state.ready", rect(5, 98, 74, 6, "$green")))]
    c += [line(84, 11, 84, FCS_H, "$line")]
    # from the side: truck, launcher at its elevation, the stops
    gx, gy = 146, 46
    c += [line(92, 50, 160, 50, "$dim", 0.6), {"type": "poly", "points": [94, 47, 94, 36, 99, 31, 108, 31, 108, 47], "color": "#ff3a4a40"}, rect(94, 45, 64, 2.4, "#ff3a4a40")]
    for x in (100, 137, 147):
        c.append({"type": "arc", "cx": x, "cy": 48.4, "radius": 3.4, "thickness": 1.1, "start": 0, "sweep": 360, "color": "$dim"})
    c += [turn(gx, gy, "computer.stop_high", [line(0, 0, -38, 0, "#ff5a3c30", 0.5)]), turn(gx, gy, "computer.elevation", [{"type": "poly", "points": [1, -1, -36, -1, -36, -9, 1, -9], "color": "$green"}])]
    # from above: bearing rose
    cx, cy, r = 126, 84, 22
    c += [{"type": "arc", "cx": cx, "cy": cy, "radius": r, "thickness": 0.7, "start": 0, "sweep": 360, "color": "$dim"}]
    c += [turn(cx, cy, str(30 * k), [line(0, -r, 0, -r + (4 if k % 3 == 0 else 2.2), "$fg" if k % 3 == 0 else "$dim", 0.7)]) for k in range(12)]
    c += [text(cx, cy - r + 5, "N", "$fg", 0.55, "top"), turn(cx, cy, "computer.bearing", [{"type": "poly", "points": [0, -r + 2, 3.4, 8, 0, 5.4, -3.4, 8], "color": "$green"}])]
    return {"scaling": "absolute", "size": [FCS_W, FCS_H], "use": ["combinedassault:hud"], "constants": CONST, "root": stack(c)}


def map_display():
    c = [rect(0, 0, MAP_W, MAP_H, "$bg"), place(0, 0, {"type": "combinedassault:mfd_situation", "w": MAP_W, "h": MAP_H - 12}), rect(0, MAP_H - 12, MAP_W, 12, "$bar"),
         text(3, MAP_H - 9.2, "HDG {trunc(mfd.heading)|03}", "$green", 0.62), text(MAP_W / 2, MAP_H - 9.2, "{trunc(vehicle.ground_speed)} KPH", "$fg", 0.62, "top"), text(MAP_W - 3, MAP_H - 9.2, "{mfd.time}", "$fg", 0.62, "top_right")]
    return {"scaling": "absolute", "size": [MAP_W, MAP_H], "use": ["combinedassault:hud"], "constants": CONST, "root": stack(c)}


def main():
    folder = sys.argv[1] if len(sys.argv) > 1 else os.path.join(_HERE, "..", "..", OUT)
    sys.argv = [sys.argv[0], os.path.join(folder, "m142_dash.json")]
    D.main()
    for name, doc in (("m142_fire_control", fire_control()), ("m142_map", map_display())):
        path = os.path.join(folder, name + ".json")
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write("{\n" + "".join(" %s: %s,\n" % (json.dumps(k), json.dumps(v)) for k, v in doc.items() if k != "root"))
            f.write(' "root": {"type": "stack", "children": [\n' + ",\n".join("  " + json.dumps(q) for q in doc["root"]["children"]) + "\n ]}\n}\n")
        with open(path, encoding="utf-8") as f:
            assert json.load(f) == json.loads(json.dumps(doc))
        print("wrote", path, os.path.getsize(path), "bytes")


if __name__ == "__main__":
    main()

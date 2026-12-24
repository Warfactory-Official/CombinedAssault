#!/usr/bin/env python3
"""Live displays of the CH-47F's cockpit, after photographs of its CAAS pages: flight, engines and rotor, aircraft systems, map,
and one sheet for the two standby instruments and the two control units.

    python3 tools/internal/ch47_displays.py [folder of wf_ui/layouts]

From the mod: attitude, heading, speed, heights, rotor speed, collective, fuel and its time, system states, payload, warnings,
lamps, cargo door. Torque, gas generator speed and turbine temperature are worked out from rotor speed and collective.
"""
import json
import math
import os
import sys

OUT = "src/main/resources/assets/combinedassault/wf_ui/layouts"
W, H = 120, 155                            # the five tall screens: 0.172 x 0.222 m
CONST = {"bg": "#ff02040a", "fg": "#ffe8ecf0", "dim": "#ff8795a3", "line": "#ff2a3440", "green": "#ff44e070", "cyan": "#ff4cc8ff", "warn": "#ffffb02e", "alarm": "#ffff4436",
         "sky": "#ff2a6cc0", "earth": "#ff6e4a28", "magenta": "#ffe060e0"}
KNOTS = "vehicle.speed * 0.54"
NR = "clamp(rotary.rpm, 0, 110)"
TORQUE = "clamp(rotary.collective * rotary.rpm / 100 * %s, 0, 120)"
N1 = "clamp(rotary.rpm * (0.66 + 0.0034 * rotary.collective) * %s, 0, 110)"
PTIT = "clamp((20 + rotary.rpm / 100 * (430 + 4.3 * rotary.collective)) * %s, 0, 1000)"


def place(x, y, child, pivot=None):
    d = {"type": "place", "x": x, "y": y, "child": child}
    if pivot:
        d["pivot"] = pivot
    return d


def text(x, y, s, c="$fg", scale=0.7, pivot=None):
    return place(x, y, {"type": "text", "text": s, "color": c, "scale": scale}, pivot)


def rect(x, y, w, h, c):
    return place(x, y, {"type": "rect", "w": w, "h": h, "color": c})


def line(x0, y0, x1, y1, c="$fg", w=0.7):
    return {"type": "line", "x0": x0, "y0": y0, "x1": x1, "y1": y1, "width": w, "color": c}


def frame(x, y, w, h, c="#ff4a5664", t=0.5):
    return [line(x, y, x + w, y, c, t), line(x, y + h, x + w, y + h, c, t), line(x, y, x, y + h, c, t), line(x + w, y, x + w, y + h, c, t)]


def when(cond, then, other=None):
    d = {"type": "when", "if": cond, "then": then}
    if other:
        d["else"] = other
    return d


def stack(children):
    return {"type": "stack", "children": children}


def turn(x, y, angle, children):
    return place(x, y, {"type": "transform", "rotate": angle, "child": stack(children)})


def layout(children, w=W, h=H):
    return {"scaling": "absolute", "size": [w, h], "use": ["combinedassault:hud"], "constants": CONST, "root": stack([rect(0, 0, w, h, "$bg")] + children)}


def keys(top, foot):
    """Legends beside the bezel keys."""
    out = []
    for names, y in ((top, 2.5), (foot, H - 7.5)):
        for k, n in enumerate(names):
            if n:
                out.append(text(12 + 24 * k, y, n, "$cyan", 0.62, "top"))
    return out


# ------------------------------------------------------------------ flight page

def flight():
    c = [place(25, 11, {"type": "combinedassault:mfd_adi", "w": 70, "h": 62})]
    # speed to the left, height to the right, as boxes over short tapes
    for x, label, value, unit in ((2, "KIAS", "{trunc(%s)}" % KNOTS, None), (97, "BARO", "{trunc(vehicle.altitude)}", None)):
        c += [text(x + 10.5, 12, label, "$dim", 0.6, "top"), rect(x, 18, 21, 10, "#ff0a1018")] + frame(x, 18, 21, 10, "$fg", 0.6)
        c.append(text(x + 10.5, 20, value, "$green", 0.85, "top"))
    c += [text(12.5, 33, "GS", "$dim", 0.6, "top"), text(12.5, 38, "{trunc(vehicle.ground_speed * 0.54)}", "$fg", 0.75, "top"),
          text(107.5, 33, "RAD ALT", "$dim", 0.6, "top"), text(107.5, 38, "{trunc(mfd.agl)}", "mfd.agl < 15 ? $warn : $green", 0.85, "top"),
          text(12.5, 49, "TORQ", "$dim", 0.6, "top"), text(12.5, 54, "{trunc(%s)}" % (TORQUE % "1.0"), "$fg", 0.75, "top"),
          text(12.5, 62, "NR", "$dim", 0.6, "top"), text(12.5, 67, "{trunc(%s)}" % NR, "rotary.rpm > 104 ? $warn : $fg", 0.75, "top"),
          text(107.5, 49, "VSI", "$dim", 0.6, "top"), text(107.5, 54, "{trunc(vehicle.vspeed * 60)}", "$fg", 0.7, "top")]
    c += [line(107.5, 70, 107.5, "70 - clamp(vehicle.vspeed, -10, 10) * 0.8", "$magenta", 2.2), line(103, 70, 112, 70, "$dim", 0.6)]
    # heading rose
    cx, cy, r = 60, 115, 31
    rose = []
    for k in range(36):
        a = math.radians(10 * k)
        q = 0.90 if k % 3 else 0.84
        rose.append(line(round(r * math.sin(a), 2), round(-r * math.cos(a), 2), round(r * q * math.sin(a), 2), round(-r * q * math.cos(a), 2), "$fg", 0.6))
    for k, n in enumerate(("N", "3", "6", "E", "12", "15", "S", "21", "24", "W", "30", "33")):
        a = math.radians(30 * k)
        rose.append(place(round(r * 0.70 * math.sin(a), 2), round(-r * 0.70 * math.cos(a), 2), {"type": "transform", "rotate": 30 * k, "child": {"type": "text", "text": n, "color": "$fg", "scale": 0.62}}, "center"))
    c += [turn(cx, cy, "-mfd.heading", rose), {"type": "arc", "cx": cx, "cy": cy, "radius": r, "thickness": 0.6, "start": -90, "sweep": 360, "color": "$dim"}]
    c += [line(cx, cy - 4, cx, cy + 8, "$warn", 1.0), line(cx - 7, cy + 1, cx + 7, cy + 1, "$warn", 1.0), line(cx - 3, cy + 7, cx + 3, cy + 7, "$warn", 0.8)]
    c += [rect(51, 76, 18, 8, "#ff0a1018")] + frame(51, 76, 18, 8, "$fg", 0.6) + [text(60, 77.5, "{trunc(mfd.heading)|03}", "$green", 0.8, "top")]
    c += [text(3, 140, "FUEL {trunc(vehicle.fuel)}%", "vehicle.fuel < 15 ? $alarm : $fg", 0.6), text(117, 140, "{mfd.time}", "$fg", 0.6, "top_right")]
    c += [when("mfd.launch", text(60, 60, "MISSILE", "blink(0.25) ? $alarm : #ff701810", 1.1, "top"), when("mfd.lock", text(60, 60, "LOCK", "$warn", 1.0, "top")))]
    return layout(c + keys(("VSD", "HSD", "EICAS", "WCA", "MENU"), ("HDG", "ALT", "IAS", "HVR", "")))


# ------------------------------------------------------------------ engines

def bar(x, label, value, lo, hi, marks, colour="$green", y0=74, h=48, w=7.5):
    """Upright tape: marks = [(value, colour)], value in the label's units."""
    k = h / (hi - lo)
    out = [rect(x - w / 2, y0 - h, w, h, "#ff0c1420"), line(x, y0, x, "%g - clamp(%s - %g, 0, %g) * %.4f" % (y0, value, lo, hi - lo, k), colour, w - 1.4)]
    for m, c in marks:
        y = round(y0 - (m - lo) * k, 2)
        out.append(line(x - w / 2 - 1.5, y, x + w / 2 + 1.5, y, c, 0.9))
    out += frame(x - w / 2, y0 - h, w, h, "$dim", 0.6) + [text(x, y0 + 2.5, "{trunc(%s)}" % value, "$fg", 0.62, "top"), text(x, y0 - h - 6.5, label, "$cyan", 0.62, "top")]
    return out


def engine():
    c = [text(60, 10, "ENGINE / ROTOR", "$fg", 0.62, "top")]
    for x, n, k in ((14, "1", "1.0"), (25, "2", "0.985")):
        c += bar(x, n, TORQUE % k, 0, 120, [(100, "$warn"), (115, "$alarm")])
    for x, n, k in ((45.5, "1", "1.0"), (59.5, "2", "0.992")):
        c += bar(x, n, PTIT % k, 0, 1000, [(815, "$warn"), (900, "$alarm")])
    for x, n, k in ((80, "1", "1.0"), (91, "2", "0.99")):
        c += bar(x, n, N1 % k, 0, 110, [(105, "$alarm")])
    c += bar(109, "", NR, 0, 110, [(91, "$warn"), (106, "$alarm")], "rotary.rpm < 91 || rotary.rpm > 106 ? $warn : $green")
    for x, n in ((19.5, "TORQUE"), (52.5, "PTIT"), (85.5, "N1"), (109, "NR")):
        c.append(text(x, 84, n, "$dim", 0.65, "top"))
    c.append(line(4, 92, 116, 92, "$line", 0.6))
    # oil, hydraulics: round figures that follow the running engines
    for k, (n, v) in enumerate((("OIL 1 PSI", "58"), ("OIL 2 PSI", "60"), ("XMSN F", "46"), ("XMSN A", "47"), ("HYD 1", "3000"), ("HYD 2", "3010"))):
        x, y = 4 + 58 * (k % 2), 95 + 7.5 * (k // 2)
        c += [text(x, y, n, "$dim", 0.6), text(x + 53, y, "{trunc(%s * clamp(rotary.rpm / 60, 0, 1))}" % v, "rotary.rpm < 40 ? $warn : $green", 0.62, "top_right")]
    c.append(line(4, 119, 116, 119, "$line", 0.6))
    # fuel: tanks either side, total, time left
    for x, n in ((12, "L"), (96, "R")):
        c += [rect(x, 124, 12, 16, "#ff0c1420"), line(x + 6, 140, x + 6, "140 - vehicle.fuel * 0.16", "vehicle.fuel < 15 ? $alarm : $green", 11)] + frame(x, 124, 12, 16, "$fg", 0.5)
    c += [text(60, 123, "FUEL", "$dim", 0.65, "top"), text(60, 129, "{trunc(vehicle.fuel * 67)}", "vehicle.fuel < 15 ? $alarm : $fg", 0.95, "top"),
          text(60, 138, "{trunc(nz(vehicle.fuel_seconds, 0) / 60)} MIN", "$fg", 0.55, "top")]
    return layout(c + keys(("VSD", "HSD", "", "WCA", "MENU"), ("FUEL", "HYD", "OIL", "", "")))


# ------------------------------------------------------------------ cautions and systems

def systems():
    c = [text(60, 10, "WARN  CAUTION  ADVISORY", "$fg", 0.62, "top"), line(4, 17, 116, 17, "$line", 0.6)]
    c.append(place(4, 20, {"type": "repeat", "items": "vehicle.systems", "columns": 3, "gap": 2, "max": 12, "child": {
        "type": "box", "min_width": 36, "min_height": 11, "align": "center", "border_width": 0,
        "background": "system.state == 0 ? #ff0c2a16 : system.state == 1 ? #ff6a5a10 : system.state == 2 ? #ff8a4a10 : #ffa01810",
        "child": {"type": "text", "text": "{system.label}", "color": "system.state == 0 ? $green : #ffffffff", "scale": 0.65}}}))
    y = 74
    c.append(line(4, y - 3, 116, y - 3, "$line", 0.6))
    rows = [("mfd.launch", "MISSILE LAUNCH", "$alarm"), ("mfd.lock", "RADAR LOCK", "$warn"), ("vehicle.fuel < 15", "FUEL LOW", "$alarm"), ("!vehicle.engine", "ENG 1  ENG 2 OFF", "$warn"),
            ("vehicle.engine && rotary.rpm < 91", "ROTOR LOW", "$warn"), ("vehicle.hull < 0.5", "AIRFRAME", "$alarm"), ("vehicle.payload_pct > 100", "OVER GROSS WT", "$alarm"),
            ("mfd.agl < 3 && vehicle.speed < 4", "ON GROUND", "$green"), ("vehicle.light_search", "SEARCH LT ON", "$green"), ("vehicle.light_nav", "NAV LT ON", "$green")]
    c.append(place(4, y, {"type": "column", "gap": 1.5, "children": [when(a, {"type": "text", "text": t, "color": k, "scale": 0.68}) for a, t, k in rows]}))
    # hold, from above
    x0 = 74
    c += frame(x0, 78, 18, 46, "$dim", 0.7) + [line(x0, 124, x0 + 9, 131, "$dim", 0.7), line(x0 + 18, 124, x0 + 9, 131, "$dim", 0.7)]
    c += [when("vehicle.payload_shown", rect(x0 + 4, 90, 10, 22, "$cyan")), text(114, 80, "CARGO", "$dim", 0.6, "top_right"), text(114, 86, "{vehicle.payload_t|.1} T", "$fg", 0.62, "top_right"),
          text(114, 95, "MAX", "$dim", 0.6, "top_right"), text(114, 101, "{vehicle.payload_max_t|.1} T", "$fg", 0.62, "top_right"),
          text(114, 112, "{trunc(vehicle.payload_pct)}%", "vehicle.payload_pct > 100 ? $alarm : $green", 0.8, "top_right")]
    c += [text(3, 140, "{mfd.time}", "$fg", 0.6), text(117, 140, "HULL {trunc(vehicle.hull * 100)}%", "vehicle.hull < 0.5 ? $alarm : $green", 0.6, "top_right")]
    return layout(c + keys(("VSD", "HSD", "EICAS", "", "MENU"), ("ACK", "PAGE", "", "TEST", "")))


def moving_map():
    c = [place(0, 10, {"type": "combinedassault:mfd_situation", "w": 120, "h": 120}), rect(0, 130, 120, 25, "#ff060a12"), line(0, 130, 120, 130, "$dim", 0.6)]
    c += [text(3, 133, "HDG {trunc(mfd.heading)|03}", "$green", 0.62), text(60, 133, "GS {trunc(vehicle.ground_speed * 0.54)}", "$green", 0.62, "top"), text(117, 133, "{mfd.time}", "$fg", 0.62, "top_right"),
          text(3, 140, "ALT {trunc(vehicle.altitude)}", "$fg", 0.6), text(117, 140, "AGL {trunc(mfd.agl)}", "$fg", 0.6, "top_right")]
    return layout(c + keys(("VSD", "", "EICAS", "WCA", "MENU"), ("MAP", "TAC", "RNG", "", "")))


# ------------------------------------------------------------------ standby instruments and control units: one sheet, two by two

def avionics():
    """Upper left and right: standby horizon, engine figures. Lower left and right: the two control units."""
    w, h = 200, 176
    c = [line(100, 0, 100, h, "#ff000000", 1.0), line(0, 88, w, 88, "#ff000000", 1.0)]
    c += [place(6, 5, {"type": "combinedassault:mfd_adi", "w": 88, "h": 66}), text(8, 75, "{trunc(%s)} KT" % KNOTS, "$green", 1.0), text(93, 75, "{trunc(vehicle.altitude)}", "$green", 1.0, "top_right")]
    for k, (n, v, a) in enumerate((("TQ1", TORQUE % "1.0", 100), ("TQ2", TORQUE % "0.985", 100), ("NR", NR, 106), ("N1 1", N1 % "1.0", 105), ("N1 2", N1 % "0.99", 105))):
        y = 6 + 14.5 * k
        c += [text(105, y, n, "$dim", 1.0), text(194, y, "{trunc(%s)}" % v, "%s > %g ? $warn : $green" % (v, a), 1.15, "top_right"), line(105, y + 11.5, 195, y + 11.5, "$line", 0.6)]
    for x, pg in ((0, 0), (100, 1)):
        c += [text(x + 50, 91, "COMM" if pg else "FLIGHT PLAN", "$fg", 0.8, "top")]
        rows = [("ALT", "{trunc(vehicle.altitude)}", "$green"), ("BRG", "{trunc(mfd.heading)|03}", "$green"), ("ETE", "{trunc(nz(vehicle.fuel_seconds, 0) / 60)} MIN", "$fg"), ("GS", "{trunc(vehicle.ground_speed * 0.54)} KT", "$fg")] if not pg else \
               [("FM 1", "36.500", "$green"), ("VHF", "118.350", "$green"), ("RADIO", "{vehicle.radio ? 1 : 0}", "$fg"), ("XPDR", "4721", "$fg")]
        for k, (n, v, col) in enumerate(rows):
            y = 102 + 14 * k
            c += [text(x + 5, y, n, "$dim", 0.85), text(x + 95, y, v, col, 0.95, "top_right")]
        c += [line(x + 5, 161, x + 95, 161, "$dim", 0.6), text(x + 5, 164, "[          ]", "$cyan", 0.85)]
    return layout(c, w, h)


LAYOUTS = {"ch47_flight": flight, "ch47_engine": engine, "ch47_systems": systems, "ch47_map": moving_map, "ch47_avionics": avionics}
# screen of the model -> its pages; the first shows until the crew turns over
SCREENS = {"mfd_pilot_out": ["ch47_flight", "ch47_systems"], "mfd_pilot_in": ["ch47_map", "ch47_engine"], "mfd_centre": ["ch47_engine", "ch47_systems"],
           "mfd_copilot_in": ["ch47_systems", "ch47_map"], "mfd_copilot_out": ["ch47_flight", "ch47_engine"], "avionics": ["ch47_avionics"]}


def binding():
    """The vehicle definition's `screens`."""
    page = lambda n: {"layout": "combinedassault:" + n, "kind": "mfd", "max_fps": 30 if n == "ch47_flight" else 15}
    return {k: ({"pages": [page(n) for n in v]} if len(v) > 1 else page(v[0])) for k, v in SCREENS.items()}


if __name__ == "__main__":
    folder = sys.argv[1] if len(sys.argv) > 1 else OUT
    for name, make in LAYOUTS.items():
        with open(os.path.join(folder, name + ".json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump(make(), f, separators=(",", ":"))
        print("wrote", name)

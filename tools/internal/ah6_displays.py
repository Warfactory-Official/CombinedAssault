#!/usr/bin/env python3
"""Live displays of the AH-6M's cockpit, after photographs of its instrument column: flight, engine, systems, map and stores pages
on the three displays, one sheet for the standby dials, caution lights, digital bars, clock and weapons window, one for the two
control units on the console.

    python3 tools/internal/ah6_displays.py [folder of wf_ui/layouts]

From the mod: attitude, heading, speed, heights, rotor speed, collective, fuel and its time, system states, weapons, warnings,
lamps. Torque, gas generator speed and turbine temperature are worked out from rotor speed and collective.
Sheets and their cells are those ah6_cockpit.py cut its quads for: SHEET, CELLS, CDU.
"""
import json
import math
import os
import sys

OUT = "src/main/resources/assets/combinedassault/wf_ui/layouts"
W, H = 90, 129                             # the two upper displays: 0.106 x 0.152 m
LW, LH = 104, 128                          # the lower one: 0.128 x 0.158 m
SHEET = (400, 260)
CELLS = {"ias": (0, 0, 100, 100), "alt": (100, 0, 200, 100), "radalt": (200, 0, 300, 100), "vsi": (300, 0, 400, 100), "annun": (0, 102, 400, 136), "left": (0, 140, 190, 180), "right": (200, 140, 400, 180),
         "clock": (0, 186, 110, 256), "arm": (120, 186, 240, 256)}
CDU = (150, 106)
CONST = {"bg": "#ff02040a", "fg": "#ffe8ecf0", "dim": "#ff8795a3", "line": "#ff2a3440", "green": "#ff44e070", "cyan": "#ff4cc8ff", "warn": "#ffffb02e", "alarm": "#ffff4436",
         "magenta": "#ffe060e0", "ink": "#ffece8dc", "red": "#ffff5a3c", "inv": "#ff02040a"}
KNOTS = "vehicle.speed * 0.54"
NR = "clamp(rotary.rpm, 0, 110)"
TORQUE = "clamp(rotary.collective * rotary.rpm / 100, 0, 120)"
NG = "clamp(rotary.rpm * (0.66 + 0.0034 * rotary.collective), 0, 110)"
TOT = "clamp(20 + rotary.rpm / 100 * (430 + 3.9 * rotary.collective), 0, 1000)"


def place(x, y, child, pivot=None):
    d = {"type": "place", "x": x, "y": y, "child": child}
    if pivot:
        d["pivot"] = pivot
    return d


def text(x, y, s, c="$fg", scale=0.9, pivot=None):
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


def layout(children, w=W, h=H, bg="$bg"):
    return {"scaling": "absolute", "size": [w, h], "use": ["combinedassault:hud"], "constants": CONST, "root": stack([rect(0, 0, w, h, bg)] + children)}


def polar(r, deg):
    """Clockwise from the top."""
    a = math.radians(deg)
    return round(r * math.sin(a), 2), round(-r * math.cos(a), 2)


# ------------------------------------------------------------------ upper display

def warnings(x, y, scale):
    return when("mfd.launch", text(x, y, "MISSILE", "blink(0.25) ? $alarm : #ff701810", scale, "top"), when("mfd.lock", text(x, y, "LOCK", "$warn", scale, "top")))


def flight():
    c = [place(3, 15, {"type": "combinedassault:mfd_adi", "w": 84, "h": 58})]
    for x, wide, value, label, k in ((2, 28, "{trunc(%s)}" % KNOTS, "KT", 1.0), (57, 32, "{trunc(vehicle.altitude)}", "ALT", 0.8)):
        c += [rect(x, 2, wide, 11, "#ff0a1018")] + frame(x, 2, wide, 11, "$fg", 0.6) + [text(x + wide - 1.5, 8 - 4 * k, value, "$green", k, "top_right"), text(x + 1.5, 5.3, label, "$dim", 0.55)]
    c += [text(45, 3.5, "{trunc(mfd.heading)|03}", "$fg", 1.15, "top")]
    c += [text(3, 76, "TRQ", "$dim", 0.75), text(3, 83, "{trunc(%s)}%%" % TORQUE, "%s > 100 ? $warn : $green" % TORQUE, 1.0),
          text(87, 76, "AGL", "$dim", 0.75, "top_right"), text(87, 83, "{trunc(mfd.agl)}", "mfd.agl < 10 ? $warn : $green", 1.0, "top_right")]
    # heading rose, its upper half
    cx, cy, r = 45, 124, 43
    rose = []
    for k in range(36):
        x, y = polar(r, 10 * k)
        u, v = polar(r * (0.92 if k % 3 else 0.87), 10 * k)
        rose.append(line(x, y, u, v, "$fg", 0.7))
    for k, n in enumerate(("N", "3", "6", "E", "12", "15", "S", "21", "24", "W", "30", "33")):
        x, y = polar(r * 0.74, 30 * k)
        rose.append(place(x, y, {"type": "transform", "rotate": 30 * k, "child": {"type": "text", "text": n, "color": "$cyan" if k % 3 == 0 else "$fg", "scale": 0.85}}, "center"))
    c += [turn(cx, cy, "-mfd.heading", rose), {"type": "arc", "cx": cx, "cy": cy, "radius": r, "thickness": 0.7, "start": -90, "sweep": 360, "color": "$dim"}]
    c += [line(45, 77.5, 45, 82.5, "$warn", 1.4), line(45, 112, 45, 127, "$warn", 1.3), line(37, 117, 53, 117, "$warn", 1.3), line(41.5, 125.5, 48.5, 125.5, "$warn", 1.1)]
    c.append(warnings(45, 58, 1.2))
    return layout(c)


# ------------------------------------------------------------------ middle display

def bar(x, label, value, lo, hi, marks, colour="$green", y0=76, h=52, w=10):
    """Upright tape: marks = [(value, colour)], value in the label's units."""
    k = h / (hi - lo)
    out = [rect(x - w / 2, y0 - h, w, h, "#ff0c1420"), line(x, y0, x, "%g - clamp(%s - %g, 0, %g) * %.4f" % (y0, value, lo, hi - lo, k), colour, w - 1.6)]
    for m, c in marks:
        y = round(y0 - (m - lo) * k, 2)
        out.append(line(x - w / 2 - 1.5, y, x + w / 2 + 1.5, y, c, 1.0))
    return out + frame(x - w / 2, y0 - h, w, h, "$dim", 0.6) + [text(x, y0 + 3, "{trunc(%s)}" % value, "$fg", 0.85, "top"), text(x, y0 - h - 8.5, label, "$cyan", 0.85, "top")]


def engine():
    c = [text(45, 3, "ENGINE", "$fg", 0.9, "top")]
    c += bar(13, "TRQ", TORQUE, 0, 120, [(87, "$warn"), (100, "$alarm")]) + bar(34, "TOT", TOT, 0, 1000, [(810, "$warn"), (927, "$alarm")])
    c += bar(56, "NG", NG, 0, 110, [(105, "$alarm")]) + bar(77, "NR", NR, 0, 110, [(91, "$warn"), (106, "$alarm")], "rotary.rpm < 91 || rotary.rpm > 106 ? $warn : $green")
    c.append(line(3, 91, 87, 91, "$line", 0.7))
    c += [text(3, 94, "FUEL", "$cyan", 0.85), rect(28, 94.5, 36, 6.5, "#ff0c1420"), line(28, 97.75, "28 + clamp(vehicle.fuel, 0, 100) * 0.36", 97.75, "vehicle.fuel < 15 ? $alarm : $green", 5)] + frame(28, 94.5, 36, 6.5, "$dim", 0.5)
    c += [text(87, 94, "{trunc(vehicle.fuel * 4)}", "vehicle.fuel < 15 ? $alarm : $fg", 0.95, "top_right")]
    for k, (n, v) in enumerate((("OIL", "{trunc(102 * clamp(rotary.rpm / 60, 0, 1))}"), ("XMSN", "{trunc(48 * clamp(rotary.rpm / 60, 0, 1))}"))):
        c += [text(3 + 45 * k, 105, n, "$dim", 0.8), text(42 + 45 * k, 105, v, "rotary.rpm < 40 ? $warn : $green", 0.85, "top_right")]
    c += [text(3, 116, "{mfd.time}", "$fg", 0.85), text(87, 116, "{trunc(nz(vehicle.fuel_seconds, 0) / 60)} MIN", "$fg", 0.85, "top_right")]
    return layout(c)


def systems():
    c = [text(45, 3, "SYSTEMS", "$fg", 0.9, "top"), line(3, 12, 87, 12, "$line", 0.7)]
    c.append(place(3, 15, {"type": "repeat", "items": "vehicle.systems", "columns": 2, "gap": 2, "max": 8, "child": {
        "type": "box", "min_width": 41, "min_height": 12, "align": "center", "border_width": 0,
        "background": "system.state == 0 ? #ff0c2a16 : system.state == 1 ? #ff6a5a10 : system.state == 2 ? #ff8a4a10 : #ffa01810",
        "child": {"type": "text", "text": "{system.label}", "color": "system.state == 0 ? $green : #ffffffff", "scale": 0.8}}}))
    c.append(line(3, 72, 87, 72, "$line", 0.7))
    rows = [("mfd.launch", "MISSILE LAUNCH", "$alarm"), ("mfd.lock", "RADAR LOCK", "$warn"), ("!vehicle.engine", "ENGINE OFF", "$warn"), ("vehicle.fuel < 15", "FUEL LOW", "$alarm"),
            ("vehicle.engine && rotary.rpm < 91", "ROTOR LOW", "$warn"), ("vehicle.hull < 0.5", "AIRFRAME", "$alarm"), ("vehicle.light_search", "SEARCH LT", "$green"), ("vehicle.light_nav", "NAV LT", "$green")]
    c.append(place(3, 75, {"type": "column", "gap": 1.5, "children": [when(a, {"type": "text", "text": t, "color": k, "scale": 0.85}) for a, t, k in rows]}))
    c += [text(87, 117, "HULL {trunc(vehicle.hull * 100)}%", "vehicle.hull < 0.5 ? $alarm : $green", 0.85, "top_right")]
    return layout(c)


# ------------------------------------------------------------------ lower display

def moving_map():
    c = [place(0, 0, {"type": "combinedassault:mfd_situation", "w": 104, "h": 104}), rect(0, 104, 104, 24, "#ff060a12"), line(0, 104, 104, 104, "$dim", 0.7)]
    c += [text(3, 107, "HDG {trunc(mfd.heading)|03}", "$green", 0.85), text(101, 107, "GS {trunc(vehicle.ground_speed * 0.54)}", "$green", 0.85, "top_right"),
          text(3, 117, "ALT {trunc(vehicle.altitude)}", "$fg", 0.85), text(101, 117, "{mfd.time}", "$fg", 0.85, "top_right")]
    return layout(c, LW, LH)


def stores():
    """Aircraft from above with what hangs under its planks, the selected weapon lit."""
    c = [text(3, 3, "STORES", "$fg", 0.95), text(101, 3, "{mfd.time}", "$dim", 0.95, "top_right"), line(0, 13, 104, 13, "$dim", 0.7)]
    c += [{"type": "arc", "cx": 52, "cy": 34, "radius": 11, "thickness": 1.0, "start": -90, "sweep": 360, "color": "$dim"}, line(52, 45, 52, 70, "$dim", 2.0), line(45, 70, 59, 70, "$dim", 1.2), line(20, 37, 41, 37, "$dim", 2.0), line(63, 37, 84, 37, "$dim", 2.0)]
    for s in (-1, 1):
        x = 52 + s * 18
        c.append(line(x, 24, x, 44, "station.active_index == 0 ? $green : $dim", 2.4))
        x = 52 + s * 30
        c += [rect(x - 4, 26, 8, 24, "station.active_index == 1 ? $green : #ff3a444e")]
    c.append(place(3, 78, {"type": "repeat", "items": "station.weapons", "columns": 1, "gap": 2, "max": 3, "child": {"type": "sized", "w": 98, "h": 13, "child": {"type": "stack", "children": [
        when("index == station.active_index", {"type": "rect", "w": 98, "h": 12, "color": "$green"}),
        place(3, 2, {"type": "text", "text": "{weapon.name}", "color": "index == station.active_index ? $inv : $fg", "scale": 0.95, "max_width": 70}),
        place(95, 2, {"type": "text", "text": "{weapon.ammo}", "color": "index == station.active_index ? $inv : weapon.ammo == 0 ? $alarm : $fg", "scale": 0.95}, "top_right")]}}}))
    c.append(warnings(52, 117, 0.95))
    return layout(c, LW, LH)


# ------------------------------------------------------------------ standby instruments, caution lights, clock, weapons window

def needle(cx, cy, angle, length, w=2.6, c="$ink"):
    return turn(cx, cy, angle, [line(0, 9, 0, -length, c, w), line(0, -length * 0.62, 0, -length, c, w * 1.5)]) if w > 2 else turn(cx, cy, angle, [line(0, 7, 0, -length, c, w)])


def dial(cell, names, minor, title, unit):
    """Black face: names [(angle, text)], minor ticks as angles."""
    cx, cy = cell[0] + 50, cell[1] + 50
    c = []
    for a in minor:
        (x, y), (u, v) = polar(46, a), polar(41, a)
        c.append(line(cx + x, cy + y, cx + u, cy + v, "$ink", 1.0))
    for a, n in names:
        (x, y), (u, v), (p, q) = polar(46, a), polar(38, a), polar(29, a)
        c.append(line(cx + x, cy + y, cx + u, cy + v, "$ink", 2.0))
        c.append(text(round(cx + p, 1), round(cy + q, 1), n, "$ink", 1.45, "center"))
    if title:
        c.append(text(cx, cy + 7.5, title, "$dim", 0.7, "top"))
    if unit:
        c.append(text(cx, cy + 14.5, unit, "$dim", 0.65, "top"))
    return c


def hub(cell):
    return {"type": "arc", "cx": cell[0] + 50, "cy": cell[1] + 50, "radius": 5, "sweep": 360, "color": "#ff3a3a38"}


def gauges():
    c = [line(0, 101, 400, 101, "#ff000000", 1)]
    # airspeed: 0 to 150 knots, red line at 130
    at = lambda v: 24 + v * 2.08
    cell = CELLS["ias"]
    x, y = polar(47, at(130))
    u, v = polar(36, at(130))
    c += dial(cell, [(at(q), str(q)) for q in range(20, 141, 20)], [at(q) for q in range(10, 151, 10) if q % 20], "KNOTS", None)
    c += [line(50 + x, 50 + y, 50 + u, 50 + v, "$red", 3.0), needle(50, 50, "24 + clamp(%s, 0, 155) * 2.08" % KNOTS, 37), hub(cell)]
    # altimeter: one turn a hundred, hundreds in the window
    cell = CELLS["alt"]
    c += dial(cell, [(36 * k, str(k)) for k in range(10)], [36 * k + 7.2 * j for k in range(10) for j in range(1, 5)], None, None)
    c += [rect(cell[0] + 36.5, 57, 27, 11, "#ff000000")] + frame(cell[0] + 36.5, 57, 27, 11, "$dim", 0.8) + [text(cell[0] + 62, 59, "{trunc(vehicle.altitude)}", "$ink", 1.0, "top_right"), text(cell[0] + 50, 34, "ALT", "$dim", 0.95, "top")]
    c += [needle(cell[0] + 50, 50, "vehicle.altitude * 3.6", 37), hub(cell)]
    # radar altimeter: wide below fifty, warning lamp under ten
    cell = CELLS["radalt"]
    wide = lambda v: v * 3.4 if v <= 50 else 170 + (v - 50) * 0.95
    c += dial(cell, [(wide(q), n) for q, n in ((0, "0"), (10, "1"), (20, "2"), (30, "3"), (40, "4"), (50, "5"), (100, "10"), (150, "15"), (200, "20"))], [wide(q) for q in (5, 15, 25, 35, 45, 60, 70, 80, 90, 125, 175)], "ABS ALT", "X 10")
    c += [needle(cell[0] + 50, 50, "mfd.agl < 50 ? clamp(mfd.agl, 0, 50) * 3.4 : 170 + (clamp(mfd.agl, 50, 205) - 50) * 0.95", 37), hub(cell),
          {"type": "arc", "cx": cell[0] + 34, "cy": 42, "radius": 4.5, "sweep": 360, "color": "mfd.agl < 10 ? $warn : #ff2a2416"}]
    # vertical speed: level to the left, ten up or down towards the right
    cell = CELLS["vsi"]
    c += dial(cell, [(-90 + 16 * q, str(abs(q))) for q in (-10, -5, 0, 5, 10)], [-90 + 16 * q for q in range(-10, 11) if q % 5], None, None)
    c += [text(cell[0] + 56, 30, "UP", "$dim", 0.95, "top"), text(cell[0] + 56, 62, "DN", "$dim", 0.95, "top"), text(cell[0] + 66, 46, "VERT", "$dim", 0.8, "top"), needle(cell[0] + 50, 50, "-90 + clamp(vehicle.vspeed, -10.5, 10.5) * 16", 37), hub(cell)]
    # caution lights: dark until something is wrong
    x0, y0, x1, y1 = CELLS["annun"]
    n = 11
    w = (x1 - x0) / n
    tiles = [("vehicle.hull < 0.5 || vehicle.fuel < 15 || !vehicle.engine", "MSTR", "$warn"), ("!vehicle.engine", "ENG", "$alarm"), ("rotary.rpm < 91", "ROTOR", "$alarm"), ("vehicle.fuel < 15", "FUEL", "$warn"), ("vehicle.hull < 0.5", "HULL", "$alarm"),
             ("mfd.launch", "MISSL", "blink(0.25) ? $alarm : #ff701810"), ("mfd.lock", "LOCK", "$warn"), ("vehicle.light_nav", "NAV", "$green"), ("vehicle.light_search", "SRCH", "$green"), ("vehicle.radio", "RADIO", "$green"), ("mfd.agl < 2", "GND", "$cyan")]
    for k, (cond, name, col) in enumerate(tiles):
        x = x0 + k * w
        c += [rect(x + 1.5, y0 + 3, w - 3, y1 - y0 - 6, "#ff1c1e20"), when(cond, rect(x + 3, y0 + 5, w - 6, y1 - y0 - 10, col))]
        c.append(text(x + w / 2, y0 + 12.5, name, "%s ? #ff101010 : #ff5c6064" % ("(%s)" % cond), 1.15, "top"))
    # digital bars
    for name, pairs in (("left", (("TRQ", TORQUE), ("NR", NR))), ("right", (("TOT", TOT), ("NG", NG)))):
        x0, y0, x1, _ = CELLS[name]
        half = (x1 - x0) / 2
        c.append(rect(x0, y0, x1 - x0, 40, "#ff0c0303"))
        for k, (label, value) in enumerate(pairs):
            c += [text(x0 + half * k + 6, y0 + 14, label, "#ffb04030", 1.6), text(x0 + half * (k + 1) - 6, y0 + 9, "{trunc(%s)}" % value, "$red", 2.9, "top_right")]
    # clock, weapons window
    x0, y0, _, _ = CELLS["clock"]
    c += [rect(x0, y0, 110, 70, "#ff0a2a44"), text(x0 + 55, y0 + 14, "{mfd.time}", "#ff9fe0ff", 3.4, "top"), text(x0 + 55, y0 + 49, "LOCAL TIME", "#ff5aa0c8", 1.3, "top")]
    x0, y0, _, _ = CELLS["arm"]
    c += [rect(x0, y0, 120, 70, "#ff061208"), text(x0 + 60, y0 + 10, "{primary.name}", "$green", 1.7, "top"), text(x0 + 60, y0 + 32, "{primary.ammo}", "primary.ammo == 0 ? $alarm : $green", 3.4, "top")]
    for name in ("left", "right", "clock", "arm"):            # dark joints, so that no cell shows its neighbour at a distance
        a, b, p, q = CELLS[name]
        c += frame(a, b, p - a, q - b, "#ff000000", 1.5)
    return layout(c, *SHEET, bg="#ff0a0a0b")


# ------------------------------------------------------------------ control units

def control_units():
    w, h = CDU
    c = []
    show = lambda t, col: {"type": "text", "text": t, "color": col, "scale": 1.35, "max_width": 84}
    value = lambda v, col: dict(when(v, show("ON", col)), **{"else": show("OFF", col)}) if v.startswith("vehicle.") else show(v, col)
    pages = (("COMM / LIGHTS", [("RADIO", "{vehicle.radio_station}", "vehicle.radio ? $green : $dim"), ("NAV LT", "vehicle.light_nav", "vehicle.light_nav ? $green : $dim"), ("SRCH LT", "vehicle.light_search", "vehicle.light_search ? $green : $dim"), ("XPDR", "4721", "$fg")]),
             ("FLIGHT PLAN", [("BRG", "{trunc(mfd.heading)|03}", "$green"), ("GS", "{trunc(vehicle.ground_speed * 0.54)} KT", "$green"), ("ENDUR", "{trunc(nz(vehicle.fuel_seconds, 0) / 60)} MIN", "vehicle.fuel < 15 ? $alarm : $fg"), ("FUEL", "{trunc(vehicle.fuel)} %", "vehicle.fuel < 15 ? $alarm : $fg")]))
    for k, (title, rows) in enumerate(pages):                 # the first half is the starboard unit's
        x = w * k
        c += [text(x + w / 2, 5, title, "$fg", 1.35, "top"), line(x + 5, 19, x + w - 5, 19, "$dim", 0.8)]
        for j, (n, v, col) in enumerate(rows):
            y = 24 + 16.5 * j
            c += [text(x + 7, y, n, "$dim", 1.35), place(x + w - 7, y, value(v, col), "top_right")]
        c += [line(x + 5, 91, x + w - 5, 91, "$dim", 0.8), text(x + 7, 94.5, "{mfd.time}", "$cyan", 1.1)]
    c.append(line(w, 0, w, h, "#ff000000", 2.0))
    return layout(c, w * 2, h)


LAYOUTS = {"ah6_flight": flight, "ah6_engine": engine, "ah6_systems": systems, "ah6_map": moving_map, "ah6_stores": stores, "ah_6_gauges": gauges, "ah6_cdu": control_units}
# screen of the model -> its pages; the first shows until the crew turns over
SCREENS = {"mfd_top": ["ah6_flight"], "mfd_mid": ["ah6_engine", "ah6_systems"], "mfd_low": ["ah6_map", "ah6_stores"], "gauges": ["ah_6_gauges"], "cdu": ["ah6_cdu"]}
FPS = {"ah6_flight": 30, "ah_6_gauges": 30, "ah6_cdu": 10}


def binding():
    """The vehicle definition's `screens`."""
    page = lambda n: {"layout": "combinedassault:" + n, "kind": "mfd", "max_fps": FPS.get(n, 15)}
    return {k: ({"pages": [page(n) for n in v]} if len(v) > 1 else page(v[0])) for k, v in SCREENS.items()}


if __name__ == "__main__":
    folder = sys.argv[1] if len(sys.argv) > 1 else OUT
    for name, make in LAYOUTS.items():
        with open(os.path.join(folder, name + ".json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump(make(), f, separators=(",", ":"))
        print("wrote", name)

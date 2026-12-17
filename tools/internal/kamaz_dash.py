#!/usr/bin/env python3
"""Live instrument panel of the KamAZ cab: one table of dials and lamps, read by interior_kamaz.py (bezels and the
screen_dash slot mesh), interior_kamaz_paint.py (the faces baked on the truck's sheet) and by this script, which writes
the layout drawn on the slot.

    python3 tools/internal/kamaz_dash.py [layout.json]

Fed by the mod's `dash` subject: speed, revs, fuel, engine / tyre damage, handbrake, engine on; hull and lights come from
`vehicle`. The mod has no oil, coolant, air or battery model: those needles follow the engine (like the Centauro's).
Panel coordinates: metres from the panel's middle, dx to port (left as the driver sees it), v up.
"""
import json
import math
import os
import sys

CX, PW, PH = 0.755, 0.80, 0.22841          # the panel: pack x of its middle, width, height
UNIT = 0.002                               # metres a layout unit
OUT = "src/main/resources/assets/combinedassault/wf_ui/layouts/kamaz_dash.json"

# kind: (dx, v, radius); what the driver needs stands clear of the wheel rim
GAUGES = {"speed": (0.072, 0.024, 0.049), "rpm": (-0.046, 0.024, 0.049), "fuel": (0.196, 0.006, 0.029), "amp": (0.148, -0.064, 0.029),
          "temp": (-0.126, -0.064, 0.029), "oil": (-0.180, 0.006, 0.029), "air": (-0.270, -0.030, 0.042)}
RED, GREEN, AMBER = (186, 46, 34), (70, 150, 74), (206, 170, 44)
BIG, SMALL = (-125, 125), (-62, 62)        # needle travel, degrees clockwise from the top
# kind: (travel, value at each end, long ticks, short ticks between, labels {value: text}, unit, unit's height / radius,
#        coloured bands [(from, to, colour)])
SCALE = {
    "speed": (BIG, (0, 120), 12, 1, {v: str(v) for v in range(0, 121, 20)}, "км/ч", -0.64, []),
    "rpm": (BIG, (0, 30), 6, 4, {v: str(v) for v in range(0, 31, 5)}, "x100", -0.64, [(14, 22, GREEN), (22, 26, AMBER), (26, 30, RED)]),
    "amp": (SMALL, (-30, 30), 4, 1, {-30: "-", 0: "0", 30: "+"}, "А", -0.42, []),
    "fuel": (SMALL, (0, 1), 4, 1, {0: "0", 1: "П"}, "ТОПЛ", -0.42, [(0, 0.15, RED)]),
    "temp": (SMALL, (40, 120), 4, 1, {40: "40", 120: "120"}, "°C", -0.42, [(100, 120, RED)]),
    "oil": (SMALL, (0, 10), 5, 1, {0: "0", 10: "10"}, "МАСЛО", -0.42, [(0, 1, RED)]),
    "air": (BIG, (0, 10), 10, 1, {v: str(v) for v in (0, 2, 4, 6, 8, 10)}, "ВОЗДУХ", -0.70, [(0, 5.5, RED)])}

GEAR = (0.013, 0.083, 0.038, 0.025)         # window of the engaged gear: dx, v, width, height

ON = "dash.engine_on"
# the driver's own client stops working out the revs of a parked truck: never under the gearbox's idle_rpm
RPM = "max(nz(dash.rpm, 0), 600)"
AIR = "smooth(7.4 - 1.8 * exp(-since(dash.engine_on) / 9), 0.5)"
# kind: needles [(value in the scale's units, colour)]
NEEDLES = {
    "speed": [("smooth(dash.speed, 0.12)", "needle")],
    "rpm": [("smooth(%s / 100, 0.10)" % RPM, "needle")],
    "amp": [("3 + 14 * exp(-since(dash.engine_on) / 12)", "needle")],
    "fuel": [("smooth(dash.fuel, 0.4)", "needle")],
    "temp": [("smooth(40 + 44 * (1 - exp(-since(dash.engine_on) / 45)), 0.5)", "needle")],
    "oil": [("smooth(1.2 + 4.2 * %s / 2600, 0.25)" % RPM, "needle")],
    "air": [(AIR, "needle"), ("smooth(6.9 - 1.8 * exp(-since(dash.engine_on) / 11) - (dash.handbrake ? 1.2 : 0), 0.5)", "second")]}

# blocks of warning lamps: (dx, v, width, height, [(label, colour when lit, condition)])
CHECK = "since(dash.engine_on) < 1.4"      # every lamp lights as the engine starts
LAMPS = [
    (0.262, 0.083, 0.204, 0.027, [("ДВИГ", "red", "dash.check_engine"), ("МАСЛО", "red", "since(dash.engine_on) < 2.2"), ("КОРП", "red", "vehicle.hull < 0.5"),
                                  ("ШИНЫ", "amber", "dash.check_tires"), ("СТ.Т", "red", "dash.handbrake")]),
    (-0.250, 0.083, 0.204, 0.027, [("ТОПЛ", "amber", "dash.fuel < 0.15"), ("ВОЗД", "red", "since(dash.engine_on) < 3"), ("РАБ", "green", "true"),
                                   ("ФАРЫ", "green", "vehicle.light_head"), ("ДАЛЬН", "blue", "vehicle.light_high")])]


def units(dx, v):
    """Layout position of a panel point."""
    return (PW / 2 - dx) / UNIT, (PH / 2 - v) / UNIT


def angle(kind, value):
    (a0, a1), (lo, hi) = SCALE[kind][:2]
    return a0 + (a1 - a0) * (value - lo) / (hi - lo)


def ticks(kind):
    """(angle, long) of every tick."""
    (a0, a1), _, major, minor = SCALE[kind][:4]
    n = major * (minor + 1)
    return [(a0 + (a1 - a0) * k / n, k % (minor + 1) == 0) for k in range(n + 1)]


def layout():
    r2 = lambda q: round(q, 2)
    place = lambda x, y, child, **kw: dict({"type": "place", "x": r2(x), "y": r2(y), "child": child}, **kw)
    text = lambda x, y, t, colour, scale: place(x, y, {"type": "text", "text": t, "color": colour, "scale": str(r2(scale))}, pivot="center")
    arc = lambda x, y, r, colour, t=0.0, a0=-90.0, sweep=360.0: {
        "type": "arc", "cx": r2(x), "cy": r2(y), "radius": r2(r), "thickness": r2(t), "start": r2(a0), "sweep": r2(sweep), "color": colour}
    rgb = lambda c: "#ff%02x%02x%02x" % c
    W, H = PW / UNIT, PH / UNIT
    size = {"w": r2(W), "h": r2(H)}

    def marks(colour, quiet):
        """Ticks, numerals and units of every dial."""
        out = []
        for kind, (dx, v, radius) in GAUGES.items():
            x, y = units(dx, v)
            R = radius / UNIT
            big = radius > 0.035
            for a, major in ticks(kind):
                s, c = math.sin(math.radians(a)), math.cos(math.radians(a))
                q = 0.76 if major else 0.84
                out.append({"type": "line", "x0": r2(x + s * R * q), "y0": r2(y - c * R * q), "x1": r2(x + s * R * 0.91), "y1": r2(y - c * R * 0.91),
                            "width": r2(0.95 if major else 0.55), "color": colour if major else quiet})
            for value, t in SCALE[kind][4].items():
                a = math.radians(angle(kind, value))
                q = (0.57 if big else 0.50)
                out.append(text(x + math.sin(a) * R * q, y - math.cos(a) * R * q, t, colour, 0.62 if big else 0.5))
            out.append(text(x, y - SCALE[kind][6] * R, SCALE[kind][5], quiet, 0.42 if big else 0.36))
        return out

    def needles(live):
        out = []
        for kind, (dx, v, radius) in GAUGES.items():
            x, y = units(dx, v)
            R = radius / UNIT
            (a0, a1), (lo, hi) = SCALE[kind][:2]
            for value, colour in NEEDLES[kind]:
                turn = "%s + %s * (clamp(%s, %s, %s) - %s)" % (a0, r2((a1 - a0) / (hi - lo) * 1e4) / 1e4, value, lo, hi, "(%s)" % lo) if live \
                    else str(angle(kind, 0 if lo <= 0 else lo))
                w = 0.062 * R if radius > 0.035 else 0.085 * R
                blade = [-w, 0.22 * R, w, 0.22 * R, 0.35 * w, -0.80 * R, -0.35 * w, -0.80 * R]
                out.append(place(x, y, {"type": "transform", "rotate": turn, "child": {
                    "type": "poly", "points": [r2(q) for q in blade], "color": "$" + colour if live else "$%s_off" % colour}}))
            out.append(arc(x, y, 0.13 * R, "#ff2c2c2c"))
        return out

    base = [{"type": "rect", **size, "color": "#ff202022"}]
    for kind, (dx, v, radius) in GAUGES.items():
        x, y = units(dx, v)
        R = radius / UNIT
        base += [arc(x, y, R * 1.03, "#ff0e0e0f"), arc(x, y, R * 1.03, "#ff5c5c5a", 0.05 * R)]
        for lo, hi, c in SCALE[kind][7]:
            a0, a1 = angle(kind, lo), angle(kind, hi)
            base.append(arc(x, y, R * 0.945, rgb(c), R * 0.075, a0 - 90, a1 - a0))
    gx, gy = units(*GEAR[:2])
    gw, gh = GEAR[2] / UNIT, GEAR[3] / UNIT
    base.append({"type": "place", "x": r2(gx - gw / 2 - 1), "y": r2(gy - gh / 2 - 1), "child": {"type": "rect", "w": r2(gw + 2), "h": r2(gh + 2), "color": "#ff55554f"}})
    base.append({"type": "place", "x": r2(gx - gw / 2 + 0.6), "y": r2(gy - gh / 2 + 0.6), "child": {"type": "rect", "w": r2(gw - 1.2), "h": r2(gh - 1.2), "color": "#ff060606"}})
    cells = []
    for dx, v, w, h, lamps in LAMPS:
        x, y = units(dx, v)
        w, h = w / UNIT, h / UNIT
        base.append({"type": "place", "x": r2(x - w / 2 - 1), "y": r2(y - h / 2 - 1), "child": {"type": "rect", "w": r2(w + 2), "h": r2(h + 2), "color": "#ff111112"}})
        for k, (label, colour, when) in enumerate(lamps):
            cw = w / len(lamps)
            cells.append((x - w / 2 + cw * (k + 0.5), y, cw - 1.6, h - 2.4, label, colour, when))
    for x, y, w, h, label, colour, _ in cells:
        base.append({"type": "place", "x": r2(x - w / 2), "y": r2(y - h / 2), "child": {"type": "rect", "w": r2(w), "h": r2(h), "color": "$%s_off" % colour}})
        base.append(text(x, y, label, "#ff8a8a84", 0.5))

    lit = lambda items: {"type": "lit", "child": {"type": "sized", **size, "child": {"type": "stack", "children": items}}}
    glow = []
    for x, y, w, h, label, colour, when in cells:
        cond = when if "since" in when else "%s || %s" % (CHECK, when)          # its clock first: && and || stop early
        glow.append({"type": "when", "if": "(%s) && %s" % (cond, ON), "then": {"type": "stack", "children": [
            {"type": "place", "x": r2(x - w / 2), "y": r2(y - h / 2), "child": {"type": "rect", "w": r2(w), "h": r2(h), "color": "$%s_on" % colour}},
            text(x, y, label, "#ff101010", 0.5)]}})
    running = marks("$ink", "$quiet") + [text(gx, gy, "{dash.gear}", "$gear", 1.15)] + needles(True)
    return {
        "scaling": "absolute", "size": [r2(W), r2(H)], "use": ["combinedassault:hud"],
        "constants": {"ink": "#ffd6d0ba", "quiet": "#ff8f8b7c", "needle": "#ffee6a2c", "second": "#ffe4e0d0", "needle_off": "#ffb0522a", "second_off": "#ff9c998e",
                      "gear": "#ffffb640", "red_off": "#ff3a1512", "red_on": "#ffff4a30", "amber_off": "#ff3a2c10", "amber_on": "#ffffb428",
                      "green_off": "#ff14301a", "green_on": "#ff52e070", "blue_off": "#ff15203a", "blue_on": "#ff5c96ff"},
        "root": {"type": "stack", "children": [
            lit(base + marks("#ffb9b4a2", "#ff7c796c")),
            # running: instrument light on, needles alive; stopped: everything at rest, seen by daylight only
            {"type": "when", "if": ON, "then": {"type": "stack", "children": running}, "else": lit(needles(False))},
        ] + glow}}


def main():
    root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
    path = sys.argv[1] if len(sys.argv) > 1 else os.path.join(root, OUT)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("{\n")
        doc = layout()
        head = [k for k in doc if k != "root"]
        for k in head:
            f.write(" %s: %s,\n" % (json.dumps(k), json.dumps(doc[k], ensure_ascii=False)))
        f.write(' "root": {"type": "stack", "children": [\n')
        f.write(",\n".join("  " + json.dumps(c, ensure_ascii=False) for c in doc["root"]["children"]))
        f.write("\n ]}\n}\n")
    with open(path, encoding="utf-8") as f:
        assert json.load(f) == json.loads(json.dumps(doc))
    print("wrote", path, os.path.getsize(path), "bytes")


if __name__ == "__main__":
    main()

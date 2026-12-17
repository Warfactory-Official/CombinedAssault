#!/usr/bin/env python3
"""Live displays of the Hilux technicals' cab: one table of dials, lamps and screens, read by interior_hilux.py (the
screen_dash slot mesh), interior_hilux_paint.py (the faces baked on the sheet, at rest) and by this script, which writes the
layout drawn on the slot.

    python3 tools/internal/hilux_dash.py [layout.json]

The slot's pieces lie in different planes of the dash; on the layout each has a field of its own, all at one scale.
From the mod: speed, revs, gear, fuel, engine / tyre damage, handbrake, engine on (`dash`), heading and height (`vehicle`).
It has no coolant model: that needle follows the engine, and the climate display is only lit.
"""
import json
import math
import os
import sys

UNIT = 0.002                               # metres a layout unit
W, H = 360, 104                            # layout size, units
OUT = "src/main/resources/assets/combinedassault/wf_ui/layouts/hilux_dash.json"

# dial: centre on the dial plane (metres; dx to port, v up), radius, centre on the layout (units)
DIALS = {"rpm": ((0.150, -0.012), 0.066, (36, 52)), "speed": ((0.0, 0.0), 0.086, (116, 46)), "fuel": ((-0.150, -0.012), 0.066, (196, 52))}
# flat displays: width, height (metres), top left corner on the layout (units)
FIELDS = {"nav": (0.164, 0.090, (236, 4)), "info": (0.210, 0.030, (236, 54)), "climate": (0.120, 0.022, (236, 76))}
WHITE, RED = (226, 226, 220), (206, 40, 30)
AMBER = (226, 122, 30)
BIG = (-125, 125)                          # needle travel, degrees clockwise from the top
# scale: (travel, value at each end, long ticks, short ticks between, labels, [(from, to, colour) bands])
SCALE = {"speed": (BIG, (0, 200), 10, 3, {v: str(v) for v in range(0, 201, 20)}, [(0, 200, AMBER)]),
         "rpm": (BIG, (0, 6), 6, 3, {v: str(v) for v in range(0, 7)}, [(0, 4.4, AMBER), (4.4, 6, RED)]),
         "fuel": ((-125, -20), (0, 1), 4, 0, {0: "E", 1: "F"}, [(0, 0.14, RED)]),
         "temp": ((125, 20), (0, 1), 4, 0, {0: "C", 1: "H"}, [(0.86, 1, RED)])}
UNITS = {"speed": ("km/h", 0.30, 0.6), "rpm": ("x1000r/min", 0.30, 0.42)}
ON = "dash.engine_on"
RPM = "max(nz(dash.rpm, 0), 700)"          # the driver's client stops working out a parked truck's revs: not under idle_rpm
NEEDLES = {"speed": "smooth(dash.speed, 0.12)", "rpm": "smooth(%s / 1000, 0.10)" % RPM, "fuel": "smooth(dash.fuel, 0.4)",
           "temp": "smooth(0.5 * (1 - exp(-since(dash.engine_on) / 40)), 0.5)"}
CHECK = "since(dash.engine_on) < 1.4"      # every lamp lights as the engine starts
# lamps: dial, offset from its centre (units), label, colour, condition
LAMPS = [("rpm", (-10.5, 17.5), "CHECK", "amber", "dash.check_engine"), ("rpm", (10.5, 17.5), "OIL", "red", "since(dash.engine_on) < 2.2"),
         ("fuel", (-10.5, 17.5), "BRAKE", "red", "dash.handbrake"), ("fuel", (10.5, 17.5), "TYRE", "amber", "dash.check_tires"),
         ("fuel", (0, 9.0), "FUEL", "amber", "dash.fuel < 0.14")]
LAMP = (19.0, 7.0)
GEAR = (0.0, 24.0, 13.0, 11.0)             # window in the speedometer: offset, width, height
HEADING = "(vehicle.yaw + 180) % 360"


def face_of(kind):
    """The dial a scale is drawn on."""
    return "fuel" if kind == "temp" else kind


def angle(kind, value):
    (a0, a1), (lo, hi) = SCALE[kind][:2]
    return a0 + (a1 - a0) * (value - lo) / (hi - lo)


def ticks(kind):
    """(angle, long) of every tick."""
    (a0, a1), _, major, minor = SCALE[kind][:4]
    n = major * (minor + 1)
    return [(a0 + (a1 - a0) * k / n, k % (minor + 1) == 0) for k in range(n + 1)]


def uv_dial(kind, dx, v):
    """Layout position (0..1) of a point of a dial, offsets in metres from its centre."""
    cx, cy = DIALS[kind][2]
    return (cx - dx / UNIT) / W, (cy - v / UNIT) / H


def uv_field(name, a, b):
    """Layout position (0..1) of a display's point, a and b 0..1 from its top left corner."""
    w, h, (x, y) = FIELDS[name]
    return (x + a * w / UNIT) / W, (y + b * h / UNIT) / H


def layout():
    r2 = lambda q: round(q, 2)
    place = lambda x, y, child, **kw: dict({"type": "place", "x": r2(x), "y": r2(y), "child": child}, **kw)
    text = lambda x, y, t, colour, scale: place(x, y, {"type": "text", "text": t, "color": colour, "scale": str(r2(scale))}, pivot="center")
    rect = lambda x, y, w, h, colour: place(x, y, {"type": "rect", "w": r2(w), "h": r2(h), "color": colour})
    arc = lambda x, y, r, colour, t=0.0, a0=-90.0, sweep=360.0: {
        "type": "arc", "cx": r2(x), "cy": r2(y), "radius": r2(r), "thickness": r2(t), "start": r2(a0), "sweep": r2(sweep), "color": colour}
    rgb = lambda c, k=1.0: "#ff%02x%02x%02x" % tuple(int(q * k) for q in c)
    line = lambda x0, y0, x1, y1, w, colour: {"type": "line", "x0": r2(x0), "y0": r2(y0), "x1": r2(x1), "y1": r2(y1), "width": r2(w), "color": colour}

    def marks(colour, quiet, band):
        out = []
        for kind in SCALE:
            x, y = DIALS[face_of(kind)][2]
            R = DIALS[face_of(kind)][1] / UNIT
            for lo, hi, c in SCALE[kind][5]:
                a0, a1 = sorted((angle(kind, lo), angle(kind, hi)))
                out.append(arc(x, y, R * 0.95, rgb(c, band), R * 0.10, a0 - 90, a1 - a0))
            for a, major in ticks(kind):
                s, c = math.sin(math.radians(a)), math.cos(math.radians(a))
                q = 0.78 if major else 0.85
                out.append(line(x + s * R * q, y - c * R * q, x + s * R * 0.95, y - c * R * 0.95, 0.9 if major else 0.5, colour if major else quiet))
            for value, t in SCALE[kind][4].items():
                a = math.radians(angle(kind, value))
                q = 0.60 if kind != "speed" else 0.63
                out.append(text(x + math.sin(a) * R * q, y - math.cos(a) * R * q, t, colour, {"speed": 0.62, "rpm": 0.8}.get(kind, 0.62)))
            if kind in UNITS:
                t, up, scale = UNITS[kind]
                out.append(text(x, y - up * R, t, quiet, scale))
        return out

    def needles(live):
        out = []
        for kind, value in NEEDLES.items():
            x, y = DIALS[face_of(kind)][2]
            R = DIALS[face_of(kind)][1] / UNIT
            (a0, a1), (lo, hi) = SCALE[kind][:2]
            turn = "%s + %s * (clamp(%s, %s, %s) - %s)" % (a0, round((a1 - a0) / (hi - lo), 5), value, lo, hi, lo) if live else str(a0)
            w = 0.045 * R
            blade = [-w, 0.10 * R, w, 0.10 * R, 0.4 * w, -0.80 * R, -0.4 * w, -0.80 * R]
            out.append(place(x, y, {"type": "transform", "rotate": turn, "child": {"type": "poly", "points": [r2(q) for q in blade],
                                                                                  "color": "$needle" if live else "$needle_off"}}))
        for kind in DIALS:
            x, y = DIALS[kind][2]
            out.append(arc(x, y, 0.14 * DIALS[kind][1] / UNIT, "#ff242426"))
        return out

    base = [rect(0, 0, W, H, "#ff0b0b0d")]
    for kind, (_, radius, (x, y)) in DIALS.items():
        base += [arc(x, y, radius / UNIT * 1.03, "#ff0d0d0f"), arc(x, y, radius / UNIT * 1.03, "#ff8b8e92", 0.035 * radius / UNIT)]
    for dial, (dx, dy), label, colour, _ in LAMPS:
        x, y = DIALS[dial][2]
        base += [rect(x + dx - LAMP[0] / 2, y + dy - LAMP[1] / 2, *LAMP, "#ff17171a"), text(x + dx, y + dy, label, "#ff4c4c4e", 0.5)]
    x, y = DIALS["speed"][2]
    base.append(rect(x + GEAR[0] - GEAR[2] / 2, y + GEAR[1] - GEAR[3] / 2, GEAR[2], GEAR[3], "#ff1c1c1f"))

    # displays off: dark glass
    glow = []
    for dial, (dx, dy), label, colour, when in LAMPS:
        x, y = DIALS[dial][2]
        cond = when if "since" in when else "%s || %s" % (CHECK, when)         # its clock first: && and || stop early
        glow.append({"type": "when", "if": "(%s) && %s" % (cond, ON), "then": {"type": "stack", "children": [
            rect(x + dx - LAMP[0] / 2, y + dy - LAMP[1] / 2, *LAMP, "$" + colour), text(x + dx, y + dy, label, "#ff101010", 0.5)]}})

    w, h, (x0, y0) = FIELDS["nav"]
    w, h = w / UNIT, h / UNIT
    land, road, water = "#ff3f6f4a", "#ffe8c25a", "#ff2f5f9e"
    cx, cy = x0 + w / 2, y0 + h * 0.56
    nav = [rect(x0, y0, w, h, land), place(x0, y0, {"type": "poly", "points": [0, 0, 30, 0, 24, 14, 12, 22, 0, 24], "color": water}),
           place(x0, y0, {"type": "poly", "points": [62, 45, 82, 45, 82, 24, 70, 30], "color": water}),
           line(x0 + 4, y0 + h, cx, cy, 1.6, road), line(cx, cy, x0 + w - 14, y0 + 8, 1.6, road), line(x0 + 34, y0 + 8, cx + 6, y0 + h, 0.9, "#ffd8d8cc"),
           line(x0, y0 + 30, x0 + w, y0 + 20, 0.9, "#ffd8d8cc"),
           rect(x0, y0, w, 8, "#ff14202e"), rect(x0, y0 + h - 9, w, 9, "#ff14202e"),
           text(x0 + 15, y0 + 4.2, "{round(%s)}°" % HEADING, "#ffffffff", 0.6), text(x0 + w - 13, y0 + 4.2, "4x4", "#ff8fd0ff", 0.6),
           text(x0 + w / 2, y0 + h - 4.3, "{round(dash.speed)} km/h", "#ffffffff", 0.65),
           # north up: the arrow turns with the truck
           arc(cx, cy, 7.0, "#c0101820"), arc(cx, cy, 7.0, "#ffffffff", 0.7),
           place(cx, cy, {"type": "transform", "rotate": HEADING, "child": {"type": "poly", "points": [0, -5.6, 3.4, 3.6, 0, 1.8, -3.4, 3.6], "color": "#ffff5a3c"}})]
    w, h, (x0, y0) = FIELDS["info"]
    w, h = w / UNIT, h / UNIT
    info = [text(x0 + w * 0.27, y0 + h / 2, "HDG {round(%s)}" % HEADING, "$cyan", 0.85), text(x0 + w * 0.75, y0 + h / 2, "ALT {round(vehicle.altitude)}m", "$cyan", 0.85)]
    w, h, (x0, y0) = FIELDS["climate"]
    w, h = w / UNIT, h / UNIT
    climate = [rect(x0, y0, w, h, "#ff9fb83a"), text(x0 + w * 0.22, y0 + h / 2, "AUTO", "#ff20280c", 0.75), text(x0 + w * 0.76, y0 + h / 2, "22°C", "#ff20280c", 0.85)]

    size = {"w": W, "h": H}
    lit = lambda items: {"type": "lit", "child": {"type": "sized", **size, "child": {"type": "stack", "children": items}}}
    x, y = DIALS["speed"][2]
    running = marks("$ink", "$quiet", 1.0) + [text(x + GEAR[0], y + GEAR[1], "{dash.gear}", "$gear", 1.1)] + nav + info + climate + needles(True)
    return {
        "scaling": "absolute", "size": [W, H], "use": ["combinedassault:hud"],
        "constants": {"ink": "#ffe8e8e0", "quiet": "#ffa8a8a0", "needle": "#ffff4028", "needle_off": "#ff8a3020", "gear": "#ffffb040", "cyan": "#ff7fe0d0",
                      "red": "#ffff4a30", "amber": "#ffffb428"},
        "root": {"type": "stack", "children": [
            lit(base + marks("#ff9c9c96", "#ff66665f", 0.42)),
            # running: dials lit, screens on; stopped: everything at rest, seen by daylight only
            {"type": "when", "if": ON, "then": {"type": "stack", "children": running}, "else": lit(needles(False))},
        ] + glow}}


def main():
    root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
    path = sys.argv[1] if len(sys.argv) > 1 else os.path.join(root, OUT)
    doc = layout()
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("{\n")
        for k in doc:
            if k != "root":
                f.write(" %s: %s,\n" % (json.dumps(k), json.dumps(doc[k], ensure_ascii=False)))
        f.write(' "root": {"type": "stack", "children": [\n')
        f.write(",\n".join("  " + json.dumps(c, ensure_ascii=False) for c in doc["root"]["children"]))
        f.write("\n ]}\n}\n")
    with open(path, encoding="utf-8") as f:
        assert json.load(f) == json.loads(json.dumps(doc))
    print("wrote", path, os.path.getsize(path), "bytes")


if __name__ == "__main__":
    main()

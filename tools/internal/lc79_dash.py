#!/usr/bin/env python3
"""Live instruments of the Land Cruiser 79: one table of dials and lamps, read by interior_lc79.py (the screen_dash slot
mesh), interior_lc79_paint.py (the faces baked on the sheet, at rest) and by this script, which writes the layout.

    python3 tools/internal/lc79_dash.py [layout.json]

Cluster after the one fitted from late 2002 to 2006 (83800-6B451): two fuel gauges, tachometer, speedometer, volts, water.
The slot's pieces: the cluster's flat face, the two round gauges of the pod on the dash and the radio's display.
From the mod: speed, revs, fuel, damage, handbrake, engine on (`dash`), roll, pitch, height and radio (`vehicle`).
Two tanks share the one fuel level, the sub tank empties first; volts and water only follow the engine.
"""
import json
import math
import os
import sys

UNIT = 0.002                               # metres a layout unit
W, H = 340, 92                             # layout size, units
OUT = "src/main/resources/assets/combinedassault/wf_ui/layouts/lc79_dash.json"

# flat displays: width, height (metres), top left corner on the layout (units); the radio's ends at the layout's edge,
# so that a long station name is cut off there
FIELDS = {"cluster": (0.460, 0.168, (4, 4)), "radio": (0.104, 0.022, (288, 70))}
# round gauges of the pod: radius (metres), centre on the layout (units)
PODS = {"tilt": (0.046, (262, 30)), "alt": (0.046, (312, 30))}
WHITE, RED = (232, 232, 226), (214, 40, 30)
# cluster dials: centre (units from the cluster's top left corner), radius (units)
CENTRE = {"rpm": ((81.0, 44.0), 37.0), "speed": ((150.0, 44.0), 38.0), "sub": ((11.0, 20.0), 17.5), "fuel": ((13.0, 52.0), 17.5),
          "volt": ((220.0, 20.0), 17.5), "temp": ((218.0, 52.0), 17.5)}
# (needle travel in degrees clockwise from the top, value at each end, long ticks, short ticks between, labels, red band)
SCALE = {"speed": ((-110, 115), (0, 180), 9, 3, {v: str(v) for v in range(0, 181, 20)}, None),
         "rpm": ((-99, 40), (0, 6), 6, 4, {v: str(v) for v in range(0, 7)}, (4.4, 6)),
         "sub": ((118, 42), (0, 1), 2, 1, {0: "E", 1: "F"}, None),
         "fuel": ((118, 42), (0, 1), 2, 1, {0: "E", 1: "F"}, None),
         "volt": ((-122, -46), (8, 18), 2, 1, {8: "8", 18: "18"}, None),
         "temp": ((-118, -46), (0, 1), 2, 1, {0: "C", 1: "H"}, (0.86, 1))}
UNITS = {"speed": ("km/h", (0, -13.0), 0.8), "rpm": ("x1000r/min", (0, -13.0), 0.5), "sub": ("SUB", (0, 8.0), 0.5), "fuel": ("FUEL", (0, 8.0), 0.5),
         "volt": ("V", (0, 8.0), 0.6), "temp": ("TEMP", (0, 8.0), 0.5)}
ON = "dash.engine_on"
RPM = "max(nz(dash.rpm, 0), 700)"          # the driver's client stops working out a parked truck's revs: not under idle_rpm
REST = {"volt": 8, "temp": 0, "speed": 0, "rpm": 0, "sub": 0, "fuel": 0}
NEEDLES = {"speed": "smooth(dash.speed, 0.12)", "rpm": "smooth(%s / 1000, 0.10)" % RPM, "sub": "smooth(dash.fuel * 2 - 1, 0.4)",
           "fuel": "smooth(dash.fuel * 2, 0.4)", "volt": "smooth(14, 0.6)", "temp": "smooth(0.5 * (1 - exp(-since(dash.engine_on) / 40)), 0.5)"}
CHECK = "since(dash.engine_on) < 1.4"      # every lamp lights as the engine starts
# lamps in the slots under the dials: label, colour, condition; GLOW = the diesel's glow plugs
LAMPS = [("GLOW", "amber", "since(dash.engine_on) < 2.8"), ("OIL", "red", "since(dash.engine_on) < 2.2"), ("CHARGE", "red", "since(dash.engine_on) < 1.8"),
         ("BRAKE", "red", "dash.handbrake"), ("TYRE", "amber", "dash.check_tires"), ("FUEL", "amber", "dash.fuel < 0.14"), ("ENGINE", "amber", "dash.check_engine")]
LAMP = (26.0, 7.0)
LAMP_Y = 77.5
ALT = ((-135, 135), (0, 300), 6, 4, {v: str(v) for v in range(0, 301, 50)})
TILT = (-40, -30, -20, -10, 0, 10, 20, 30, 40)


def lamp_x(k):
    return 115.0 + (k - (len(LAMPS) - 1) / 2) * (LAMP[0] + 2.6) + (6 if k == len(LAMPS) - 1 else 0)          # clear of the trip knob


def angle(scale, value):
    (a0, a1), (lo, hi) = scale[:2]
    return a0 + (a1 - a0) * (value - lo) / (hi - lo)


def ticks(scale):
    """(angle, long) of every tick."""
    (a0, a1), _, major, minor = scale[:4]
    n = major * (minor + 1)
    return [(a0 + (a1 - a0) * k / n, k % (minor + 1) == 0) for k in range(n + 1)]


def uv_pod(kind, dx, v):
    """Layout position (0..1) of a point of a pod gauge; dx to port as the crew sees it left, v up, metres from its centre."""
    cx, cy = PODS[kind][1]
    return (cx - dx / UNIT) / W, (cy - v / UNIT) / H


def uv_field(name, a, b):
    """Layout position (0..1) of a display's point, a and b 0..1 from its top left corner."""
    w, h, (x, y) = FIELDS[name]
    return (x + a * w / UNIT) / W, (y + b * h / UNIT) / H


# a pickup in outline, from behind and from the side (nose to the right), units about its own middle
REAR = [(-8.0, 3.0), (-8.0, -1.0), (-6.4, -1.0), (-5.0, -6.0), (5.0, -6.0), (6.4, -1.0), (8.0, -1.0), (8.0, 3.0)]
SIDE = [(-11.0, 2.0), (-11.0, -1.6), (-1.5, -1.6), (-1.5, -6.0), (3.0, -6.0), (5.4, -1.9), (11.0, -1.2), (11.0, 2.0)]


def layout():
    r2 = lambda q: round(q, 2)
    place = lambda x, y, child, **kw: dict({"type": "place", "x": r2(x), "y": r2(y), "child": child}, **kw)
    text = lambda x, y, t, colour, scale: place(x, y, {"type": "text", "text": t, "color": colour, "scale": str(r2(scale))}, pivot="center")
    rect = lambda x, y, w, h, colour: place(x, y, {"type": "rect", "w": r2(w), "h": r2(h), "color": colour})
    arc = lambda x, y, r, colour, t=0.0, a0=-90.0, sweep=360.0: {
        "type": "arc", "cx": r2(x), "cy": r2(y), "radius": r2(r), "thickness": r2(t), "start": r2(a0), "sweep": r2(sweep), "color": colour}
    line = lambda x0, y0, x1, y1, w, colour: {"type": "line", "x0": r2(x0), "y0": r2(y0), "x1": r2(x1), "y1": r2(y1), "width": r2(w), "color": colour}
    ox, oy = FIELDS["cluster"][2]
    at = lambda kind: (ox + CENTRE[kind][0][0], oy + CENTRE[kind][0][1], CENTRE[kind][1])

    def scale_marks(scale, x, y, R, ink, quiet, red, band=None, size=0.62, label=0.70):
        out = []
        for a, major in ticks(scale):
            s, c = math.sin(math.radians(a)), math.cos(math.radians(a))
            q = 0.84 if major else 0.90
            hot = band and angle(scale, band[0]) - 0.1 <= a if scale[0][0] < scale[0][1] else False
            out.append(line(x + s * R * q, y - c * R * q, x + s * R, y - c * R, 1.1 if major else 0.6, red if hot else (ink if major else quiet)))
        for value, t in scale[4].items():
            a = math.radians(angle(scale, value))
            out.append(text(x + math.sin(a) * R * label, y - math.cos(a) * R * label, t, ink, size))
        return out

    def marks(ink, quiet, red):
        out = []
        for kind, scale in SCALE.items():
            x, y, R = at(kind)
            big = kind in ("speed", "rpm")
            out += scale_marks(scale, x, y, R, ink, quiet, red, scale[5], {"speed": 0.58, "rpm": 0.90}.get(kind, 0.6), 0.70 if big else 0.66)
            t, (dx, dy), s = UNITS[kind]
            out.append(text(x + dx, y + dy, t, quiet, s))
        for kind, (r, (x, y)) in PODS.items():
            R = r / UNIT * 0.90
            if kind == "alt":
                out += scale_marks(ALT, x, y, R, ink, quiet, red, None, 0.6, 0.66)
                out.append(text(x, y + R * 0.52, "m", quiet, 0.6))
            else:
                for a in TILT:
                    for sg in (-90, 90):
                        s, c = math.sin(math.radians(sg + a)), math.cos(math.radians(sg + a))
                        q = 0.86 if a % 20 == 0 else 0.92
                        out.append(line(x + s * R * q, y - c * R * q, x + s * R, y - c * R, 0.9 if a == 0 else 0.6, ink if a % 20 == 0 else quiet))
        return out

    def needle(x, y, R, w, turn, colour, tail=0.10):
        blade = [-w, tail * R, w, tail * R, 0.4 * w, -0.88 * R, -0.4 * w, -0.88 * R]
        return place(x, y, {"type": "transform", "rotate": turn, "child": {"type": "poly", "points": [r2(q) for q in blade], "color": colour}})

    def turned(scale, value):
        (a0, a1), (lo, hi) = scale[:2]
        return "%s + %s * (clamp(%s, %s, %s) - %s)" % (a0, round((a1 - a0) / (hi - lo), 5), value, lo, hi, lo)

    def needles(live):
        out = []
        for kind, value in NEEDLES.items():
            x, y, R = at(kind)
            out.append(needle(x, y, R, 0.9, turned(SCALE[kind], value) if live else str(r2(angle(SCALE[kind], REST[kind]))), "$needle" if live else "$needle_off"))
            out.append(arc(x, y, 5.2 if kind in ("speed", "rpm") else 3.6, "#ff1c1c1e"))
        r, (x, y) = PODS["alt"]
        out += [needle(x, y, r / UNIT * 0.9, 0.9, turned(ALT, "vehicle.altitude"), "$ink" if live else "#ff8e8e88"), arc(x, y, 2.6, "#ff1c1c1e")]
        return out

    def tilt(colour):
        """Both pickups tip with the truck; works without the engine, as the real one's weights do."""
        r, (x, y) = PODS["tilt"]
        flat = lambda pts: [r2(q) for p in pts for q in p]
        rear = [{"type": "poly", "points": flat(REAR), "color": colour}, rect(-7.4, 3.0, 2.6, 2.8, colour), rect(4.8, 3.0, 2.6, 2.8, colour)]
        side = [{"type": "poly", "points": flat(SIDE), "color": colour}, arc(-6.6, 2.4, 2.4, colour), arc(6.6, 2.4, 2.4, colour)]
        return [place(x, y - 7.5, {"type": "transform", "rotate": "clamp(vehicle.roll, -40, 40)", "child": {"type": "stack", "children": rear}}),
                place(x, y + 8.5, {"type": "transform", "rotate": "clamp(vehicle.pitch, -40, 40)", "child": {"type": "stack", "children": side}})]

    base = [rect(0, 0, W, H, "#ff0b0b0d")]
    for kind in ("rpm", "speed"):
        x, y, R = at(kind)
        base.append(arc(x, y, R + 1.6, "#ff101012"))
    for kind, (r, (x, y)) in PODS.items():
        base += [arc(x, y, r / UNIT * 1.02, "#ff0f0f11"), arc(x, y, r / UNIT * 1.02, "#ff3c3c40", 1.0)]
    for k, (label, _, _) in enumerate(LAMPS):
        x = ox + lamp_x(k)
        base += [rect(x - LAMP[0] / 2, oy + LAMP_Y - LAMP[1] / 2, *LAMP, "#ff161618"), text(x, oy + LAMP_Y, label, "#ff3f3f41", 0.55)]
    w, h, (x0, y0) = FIELDS["radio"]
    w, h = w / UNIT, h / UNIT
    base.append(rect(x0, y0, w, h, "#ff101a12"))

    glow = []
    for k, (label, colour, when) in enumerate(LAMPS):
        x = ox + lamp_x(k)
        cond = when if "since" in when else "%s || %s" % (CHECK, when)         # its clock first: && and || stop early
        glow.append({"type": "when", "if": "(%s) && %s" % (cond, ON), "then": {"type": "stack", "children": [
            rect(x - LAMP[0] / 2, oy + LAMP_Y - LAMP[1] / 2, *LAMP, "$" + colour), text(x, oy + LAMP_Y, label, "#ff101010", 0.55)]}})
    glow.append({"type": "when", "if": "%s && vehicle.radio" % ON, "then": {"type": "stack", "children": [
        rect(x0, y0, w, h, "#ff1d3a20"), place(x0 + 3, y0 + h / 2 - 3.2, {"type": "text", "text": "{vehicle.radio_station}", "color": "$lcd", "scale": "0.8"})]}})

    size = {"w": W, "h": H}
    lit = lambda items: {"type": "lit", "child": {"type": "sized", **size, "child": {"type": "stack", "children": items}}}
    return {
        "scaling": "absolute", "size": [W, H], "use": ["combinedassault:hud"],
        "constants": {"ink": "#ffe6ecd8", "quiet": "#ffa9b09c", "hot": "#ffff3c28", "needle": "#ffff4428", "needle_off": "#ff983226",
                      "red": "#ffff4a30", "amber": "#ffffb428", "lcd": "#ff9cf08c"},
        "root": {"type": "stack", "children": [
            lit(base + marks("#ffa6a6a0", "#ff6c6c66", "#ff8c2a20")),
            # running: dials lit from behind; stopped: everything at rest, seen by daylight only
            {"type": "when", "if": ON, "then": {"type": "stack", "children": marks("$ink", "$quiet", "$hot") + tilt("$ink") + needles(True)},
             "else": lit(tilt("#ff9a9a94") + needles(False))},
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

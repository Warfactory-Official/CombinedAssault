#!/usr/bin/env python3
"""The M983's live dashboard: wf_ui layouts for the four screen_<id> quads model_hemtt_paint.py lays in the cab.

    python tools/internal/hemtt_dash.py

Faces, bezels and legends are wrapped `lit` (shaded by the world like the cab round them); needles, readouts and lamps
that are on glow. Fed by the `dash` and `vehicle` subjects. The mod has no oil, coolant or air model: those needles
follow the engine.
"""
import json
import math
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
LAYOUTS = os.path.join(ROOT, "src/main/resources/assets/combinedassault/wf_ui/layouts")

PLATE, FACE, RIM = "#ff262726", "#ff0b0c0c", "#ff6f726c"
INK, DIM, NEEDLE, GLOW = "#ffe8e6da", "#ff9d9b91", "#ffff7a28", "#ff8cf09c"
RED, AMBER, GREEN, BLUE = "#ffff4a30", "#fff0b428", "#ff52e070", "#ff5c96ff"
MPH = 0.621371


class Page:
    def __init__(self, w, h, back=PLATE):
        self.w, self.h = w, h
        self.still = [{"type": "rect", "w": w, "h": h, "color": back}]
        self.live = []

    def doc(self):
        lit = {"type": "lit", "child": {"type": "sized", "w": self.w, "h": self.h,
                                        "child": {"type": "stack", "children": self.still}}}
        return {"scaling": "absolute", "size": [self.w, self.h], "use": ["combinedassault:hud"],
                "root": {"type": "stack", "children": [lit] + self.live}}

    def rect(self, x, y, w, h, color):
        self.still.append({"type": "place", "x": x, "y": y, "child": {"type": "rect", "w": w, "h": h, "color": color}})

    def text(self, x, y, s, scale=0.6, color=INK, live=False):
        (self.live if live else self.still).append(
            {"type": "place", "x": x, "y": y, "pivot": "center", "child": {"type": "text", "text": s, "color": color, "scale": scale}})

    def ring(self, x, y, r, thickness, color, start=-90.0, sweep=360.0):
        self.still.append({"type": "arc", "cx": x, "cy": y, "radius": r, "thickness": thickness, "start": round(start, 2),
                           "sweep": round(sweep, 2), "color": color})

    def spoke(self, x, y, deg, r0, r1, width, color):
        a = math.radians(deg)
        self.still.append({"type": "line", "x0": round(x + math.sin(a) * r0, 2), "y0": round(y - math.cos(a) * r0, 2),
                           "x1": round(x + math.sin(a) * r1, 2), "y1": round(y - math.cos(a) * r1, 2),
                           "width": width, "color": color})

    def needle(self, x, y, angle, length, half):
        self.live.append({"type": "place", "x": x, "y": y, "child": {"type": "transform", "rotate": angle, "child": {
            "type": "poly", "points": [-half, length * 0.22, half, length * 0.22, half * 0.3, -length, -half * 0.3, -length],
            "color": NEEDLE}}})
        self.live.append({"type": "arc", "cx": x, "cy": y, "radius": length * 0.13, "thickness": 0, "start": -90,
                          "sweep": 360, "color": "#ff3a3c3a"})

    def gauge(self, x, y, r, label, value, numbers=(), bands=(), unit=None, readout=None, start=-135, sweep=270, ticks=10):
        """A dial; `value` is an expression over 0..1 of the scale. Needles rest at the low stop with the engine off."""
        self.ring(x, y, r + 2.4, 0, RIM)
        self.ring(x, y, r + 0.9, 0, "#ff000000")
        self.ring(x, y, r, 0, FACE)
        for a, b, colour in bands:
            self.ring(x, y, r - 1.2, r * 0.1, colour, start + sweep * a - 90, sweep * (b - a))
        for k in range(ticks + 1):
            major = k % 2 == 0
            self.spoke(x, y, start + sweep * k / ticks, r * (0.74 if major else 0.83), r * 0.93, 1.0 if major else 0.6,
                       INK if major else DIM)
        for k, s in enumerate(numbers):
            a = math.radians(start + sweep * k / (len(numbers) - 1))
            self.text(round(x + math.sin(a) * r * 0.57, 2), round(y - math.cos(a) * r * 0.57, 2), s, r / 66)
        self.text(x, y - r * 0.28, label, max(r / 64, 0.34), DIM)
        if unit:
            self.text(x, y + r * 0.34, unit, max(r / 80, 0.3), DIM)
        if readout:
            self.rect(x - r * 0.34, y + r * 0.46, r * 0.68, r * 0.28, "#ff000000")
            self.text(x, y + r * 0.6, readout, r / 68, GLOW, live=True)
        self.needle(x, y, "%g + %g * clamp(smooth(%s, 0.15), 0, 1)" % (start, sweep, value), r * 0.86, max(r * 0.05, 0.8))

    def lamp(self, x, y, w, label, condition, colour, h=12):
        self.rect(x - 1, y - 1, w + 2, h + 2, RIM)
        self.rect(x, y, w, h, "#ff151616")
        self.text(x + w / 2, y + h / 2, label, 0.5, "#ff5a5c58")
        self.live.append({"type": "when", "if": condition, "then": {"type": "stack", "children": [
            {"type": "place", "x": x, "y": y, "child": {"type": "rect", "w": w, "h": h, "color": colour}},
            {"type": "place", "x": x + w / 2, "y": y + h / 2, "pivot": "center",
             "child": {"type": "text", "text": label, "color": "#ff101010", "scale": 0.5}}]}})

    def toggle(self, x, y, label, condition):
        """A switch in its slot: the lever up and its lamp lit while `condition` holds."""
        self.rect(x - 9, y - 2, 18, 28, RIM)
        self.rect(x - 8, y - 1, 16, 26, "#ff101111")
        self.rect(x - 2, y + 4, 4, 16, "#ff55585c")

        def state(lever, dot):
            return {"type": "stack", "children": [
                {"type": "place", "x": x - 6, "y": lever, "child": {"type": "rect", "w": 12, "h": 8, "color": "#ffd8d8d0"}},
                {"type": "place", "x": x - 3, "y": y - 8, "child": {"type": "rect", "w": 6, "h": 4, "color": dot}}]}
        self.live.append({"type": "when", "if": condition, "then": state(y + 1, GREEN), "else": state(y + 15, "#ff2c302c")})
        self.text(x, y + 33, label, 0.5)


def dash():
    """The panel before the driver: a row of warning lamps over speedometer, tachometer and six small gauges."""
    p = Page(345, 139)
    on = "(dash.engine_on ? 1 : 0)"
    lamps = (("PARK", "dash.handbrake", RED), ("ENGINE", "dash.check_engine", AMBER), ("TIRES", "dash.check_tires", AMBER),
             ("FUEL", "dash.fuel < 0.15", AMBER), ("LAMPS", "vehicle.light_head", GREEN), ("HIGH", "vehicle.light_high", BLUE),
             ("AIR", "!dash.engine_on", RED), ("OIL", "!dash.engine_on", RED))
    for i, (label, condition, colour) in enumerate(lamps):
        p.lamp(9 + i * 41.5, 5, 36, label, condition, colour)
    p.gauge(100, 79, 46, "SPEED", "dash.speed * %g / 70" % MPH, numbers=("0", "10", "20", "30", "40", "50", "60", "70"),
            unit="MPH", readout="{dash.speed * %g|.0}" % MPH, ticks=14)
    p.gauge(199, 79, 43, "TACH", "%s * dash.rpm / 3000" % on, numbers=("0", "5", "10", "15", "20", "25", "30"),
            unit="RPM x100", bands=((0.7, 1.0, "#ffba2e22"),), ticks=12)
    small = (("FUEL", "dash.fuel", ((0, 0.15, "#ffba2e22"),), ("E", "F")),
             ("OIL", "%s * (0.45 + dash.rpm / 8000)" % on, ((0, 0.2, "#ffba2e22"),), ()),
             ("AIR 1", "%s * 0.78" % on, ((0, 0.4, "#ffba2e22"),), ()),
             ("AIR 2", "%s * 0.74" % on, ((0, 0.4, "#ffba2e22"),), ()),
             ("TEMP", "%s * (0.45 + dash.rpm / 14000)" % on, ((0.82, 1, "#ffba2e22"),), ()),
             ("VOLTS", "dash.engine_on ? 0.7 : 0.45", ((0.55, 0.82, "#ff46964a"),), ()))
    for i, (label, value, bands, numbers) in enumerate(small):
        p.gauge(271 + 46 * (i % 2), 39 + 38 * (i // 2), 15.5, label, value, numbers=numbers, bands=bands, ticks=6)
    # gear and fuel left of the speedometer
    p.rect(12, 30, 34, 40, "#ff000000")
    p.text(29, 26, "GEAR", 0.5, DIM)
    p.text(29, 51, "{dash.gear}", 2.4, GLOW, live=True)
    p.rect(8, 84, 42, 28, "#ff000000")
    p.text(29, 80, "FUEL %", 0.45, DIM)
    p.text(29, 98, "{dash.fuel * 100|.0}", 1.0, GLOW, live=True)
    p.text(29, 126, "OSHKOSH", 0.55, DIM)
    return p


def switches():
    """The centre panel: switches that show what the truck is doing, the engine brake and the transfer case plate."""
    p = Page(245, 152, "#ff333632")
    p.rect(6, 6, 134, 86, "#ff262726")
    for i, (label, condition) in enumerate((("ENGINE", "dash.engine_on"), ("LIGHTS", "vehicle.light_head"),
                                            ("HIGH", "vehicle.light_high"), ("PARK", "dash.handbrake"))):
        p.toggle(25 + i * 32, 30, label, condition)
    p.text(73, 77, "DRIVE CONTROLS", 0.5, DIM)
    # engine brake push button
    p.text(175, 12, "JACOBS", 0.65)
    p.ring(175, 34, 15, 0, RIM)
    p.ring(175, 34, 12, 0, "#ff101512")
    p.ring(175, 34, 9, 0, "#ff1d2420")      # never lit: the mod has no engine brake to report
    p.text(175, 58, "ENGINE BRAKE", 0.5)
    p.rect(200, 8, 40, 84, "#ff262726")
    p.text(220, 17, "HULL", 0.5, DIM)
    p.live.append({"type": "place", "x": 205, "y": 26, "child": {"type": "bar", "w": 30, "h": 8, "value": "vehicle.hull",
                                                                "fill": GREEN, "back": "#ff101111"}})
    p.text(220, 47, "FUEL", 0.5, DIM)
    p.live.append({"type": "place", "x": 205, "y": 56, "child": {"type": "bar", "w": 30, "h": 8, "value": "dash.fuel",
                                                                "fill": AMBER, "back": "#ff101111"}})
    p.text(220, 80, "{dash.speed * %g|.0} MPH" % MPH, 0.55, GLOW, live=True)
    # caution placard and transfer case plate
    p.rect(8, 100, 92, 46, "#ffd8b828")
    for i, s in enumerate(("CAUTION", "SHIFT TRANSFER CASE", "WITH VEHICLE STOPPED", "AND IN NEUTRAL")):
        p.text(54, 108 + i * 10, s, 0.6 if i == 0 else 0.42, "#ff17150c")
    p.rect(110, 100, 128, 46, "#ff0d0e0e")
    p.text(174, 108, "TRANSFER CASE", 0.6)
    for i, s in enumerate(("HI", "N", "LO")):
        p.ring(134 + i * 40, 124, 8, 1.6, INK)
        p.text(134 + i * 40, 124, s, 0.5)
    p.live.append({"type": "when", "if": "dash.engine_on", "then": {
        "type": "arc", "cx": 134, "cy": 124, "radius": 5.5, "thickness": 0, "start": -90, "sweep": 360, "color": GREEN}})
    p.text(174, 140, "8x8 AUTOMATIC IN LO RANGE", 0.4, DIM)
    return p


def gear():
    """The Allison push-button selector: the window shows the gear the box is in."""
    p = Page(82, 120, "#ff17181a")
    p.text(41, 9, "ALLISON", 0.6, DIM)
    p.rect(9, 16, 64, 32, "#ff000000")
    p.text(41, 33, "{dash.gear}", 2.3, GLOW, live=True)
    for i, s in enumerate(("R", "N", "D", "MODE", "UP", "DOWN")):
        x, y = 8 + 36 * (i % 2), 56 + 21 * (i // 2)
        p.rect(x, y, 30, 17, RIM)
        p.rect(x + 1.5, y + 1.5, 27, 14, "#ff26282a")
        p.text(x + 15, y + 9, s, 0.8 if len(s) == 1 else 0.5)
    return p


def radio():
    p = Page(144, 68, "#ff2f332c")
    p.rect(5, 6, 134, 26, "#ff000000")
    p.text(72, 19, "{vehicle.radio_station}", 0.85, GLOW, live=True)
    p.text(22, 42, "TUNE", 0.55, DIM)
    p.rect(8, 48, 28, 14, "#ff101111")
    p.text(22, 55, "{vehicle.radio_key}", 0.7, GLOW, live=True)
    p.lamp(46, 45, 40, "FITTED", "vehicle.radio", GREEN, h=14)
    for x in (103, 126):
        p.ring(x, 51, 10, 0, RIM)
        p.ring(x, 51, 7, 0, "#ff141515")
        p.spoke(x, 51, 40, 0, 7, 1.4, INK)
    return p


def main():
    for key, page in (("dash", dash()), ("switches", switches()), ("gear", gear()), ("radio", radio())):
        path = os.path.join(LAYOUTS, "m983_%s.json" % key)
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            json.dump(page.doc(), f, separators=(",", ":"))
            f.write("\n")
        print("wrote", path)


if __name__ == "__main__":
    main()

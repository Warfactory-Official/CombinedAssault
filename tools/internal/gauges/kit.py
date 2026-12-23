"""Layout builder of the crew-station panels (panels.py). One layout unit = 1 mm of the panel, origin top left as the rider sees it.

lit = daylight only; glow = lit from inside. A gauge without a vehicle signal: fixed normal reading while the engine runs, `rest` when stopped.
"""
import json
import math
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..")
OUT = os.environ.get("GAUGES_OUT") or os.path.join(ROOT, "src/main/resources/assets/combinedassault/wf_ui/layouts")
ON = "vehicle.engine"
CHECK = "since(vehicle.engine) < 1.4"
SPIN = "vehicle.engine_speed"
r2 = lambda q: round(float(q), 2)


def rpm(idle, top):
    """Engine speed synced 0..1, 0.6 = idle."""
    return f"({SPIN} < 0.6 ? {SPIN} / 0.6 * {idle} : {idle} + ({SPIN} - 0.6) / 0.4 * {top - idle})"


def place(x, y, child, pivot=None):
    return {"type": "place", "x": r2(x) if not isinstance(x, str) else x, "y": r2(y) if not isinstance(y, str) else y,
            "child": child, **({"pivot": pivot} if pivot else {})}


def text(x, y, s, color, scale, pivot="center"):
    return place(x, y, {"type": "text", "text": s, "color": color, "scale": r2(scale)}, pivot)


def rect(x, y, w, h, color):
    return place(x, y, {"type": "rect", "w": w if isinstance(w, str) else r2(w), "h": h if isinstance(h, str) else r2(h), "color": color})


def disc(x, y, r, color, t=0.0, a0=0.0, sweep=360.0):
    """a0: degrees clockwise from the top."""
    return {"type": "arc", "cx": r2(x), "cy": r2(y), "radius": r2(r), "thickness": r2(t), "start": r2(a0 - 90), "sweep": sweep if isinstance(sweep, str) else r2(sweep), "color": color}


def line(x0, y0, x1, y1, w, color):
    return {"type": "line", "x0": r2(x0), "y0": r2(y0), "x1": r2(x1), "y1": r2(y1), "width": r2(w), "color": color}


def poly(points, color):
    return {"type": "poly", "points": [r2(q) for q in points], "color": color}


def turned(x, y, angle, child):
    return place(x, y, {"type": "transform", "rotate": angle, "child": child})


def stack(items):
    return {"type": "stack", "children": items}


def when(cond, then, other=None):
    return {"type": "when", "if": cond, "then": then if isinstance(then, dict) else stack(then), **({"else": other if isinstance(other, dict) else stack(other)} if other else {})}


class Panel:
    def __init__(self, name, w, h, color, ink="#ffe6e2d2", quiet="#ff9a978a", needle="#fff0ece0", face="#ff101112", rim="#ff4a4a46", power=ON):
        self.name, self.w, self.h = name, w, h
        self.ink, self.quiet, self.needle, self.face, self.rim, self.power = ink, quiet, needle, face, rim, power
        self.lit, self.off, self.on, self.glow = [], [], [], []
        if color:
            self.lit.append(rect(0, 0, w, h, color))

    def dial(self, x, y, r, lo, hi, a0, a1, major, minor, labels, unit, value, rest=None, bands=(), unit_at=0.42, num=0.60, size=None, usize=None,
             needle=None, live_off=False, hub=True, tip=0.80, seconds=(), width=None):
        """a0..a1: needle travel, degrees clockwise from the top; labels {value: text}; bands [(from, to, colour)]; rest: reading stopped."""
        size = size if size else r * 0.030
        usize = usize if usize else r * 0.022
        needle = needle or self.needle
        rest = lo if rest is None else rest
        turn = lambda v: a0 + (a1 - a0) * (v - lo) / (hi - lo)
        self.lit += [disc(x, y, r * 1.06, self.rim), disc(x, y, r, self.face)]
        for b0, b1, c in bands:
            self.lit.append(disc(x, y, r * 0.95, c, r * 0.085, turn(b0), turn(b1) - turn(b0)))
        n = major * (minor + 1)

        def marks(ink, quiet):
            out = []
            for k in range(n + 1):
                a = math.radians(a0 + (a1 - a0) * k / n)
                big = k % (minor + 1) == 0
                q = 0.77 if big else 0.84
                out.append(line(x + math.sin(a) * r * q, y - math.cos(a) * r * q, x + math.sin(a) * r * 0.93, y - math.cos(a) * r * 0.93,
                                r * (0.036 if big else 0.020), ink if big else quiet))
            for v, t in labels.items():
                a = math.radians(turn(v))
                out.append(text(x + math.sin(a) * r * num, y - math.cos(a) * r * num, t, ink, size))
            for i, u in enumerate(unit.split("\n") if unit else ()):
                out.append(text(x, y + r * unit_at + i * usize * 9, u, quiet, usize))
            return out

        def pointer(v, color, live):
            w = (width or 0.050) * r
            blade = poly([-w, 0.20 * r, w, 0.20 * r, 0.30 * w, -tip * r, -0.30 * w, -tip * r], color)
            angle = f"{r2(a0)} + {round((a1 - a0) / (hi - lo), 5)} * (clamp({v}, {lo}, {hi}) - ({lo}))" if live else str(r2(turn(v)))
            return turned(x, y, angle, blade)

        cap = [disc(x, y, r * 0.11, "#ff2b2b2b")] if hub else []
        dim = lambda c: "#ff" + "".join("%02x" % int(int(c[i:i + 2], 16) * 0.8) for i in (3, 5, 7))
        self.on += marks(self.ink, self.quiet) + [pointer(value, needle, True)] + [pointer(v, c, True) for v, c in seconds] + cap
        self.off += marks(dim(self.ink), dim(self.quiet)) + [pointer(value, dim(needle), True) if live_off else pointer(rest, dim(needle), False)] \
            + [pointer(lo, dim(c), False) for _, c in seconds] + cap
        return self

    def lamp(self, x, y, r, color, cond, label=None, check=True, label_at=None, ink=None):
        dark = "#ff" + "".join("%02x" % int(int(color[i:i + 2], 16) * 0.26 + 8) for i in (3, 5, 7))
        self.lit += [disc(x, y, r * 1.35, "#ff6a6a64"), disc(x, y, r * 1.08, "#ff1a1a1a"), disc(x, y, r, dark)]
        if label:
            for i, t in enumerate(label.split("\n")):
                self.lit.append(text(x, y + (label_at if label_at else r * 2.1) + i * 3.6, t, ink or self.quiet, 0.36))
        cond = cond if not check else (f"{cond} || {CHECK}" if "since" in cond else f"{CHECK} || {cond}")
        self.glow.append(when(f"({cond}) && {self.power}", [disc(x, y, r, color), disc(x - r * 0.25, y - r * 0.25, r * 0.35, "#ffffffff")]))
        return self

    def cell(self, x, y, w, h, label, color, cond, check=True, scale=0.5):
        """Annunciator: dark legend, coloured when lit."""
        dark = "#ff" + "".join("%02x" % int(int(color[i:i + 2], 16) * 0.20 + 6) for i in (3, 5, 7))
        self.lit += [rect(x - 0.8, y - 0.8, w + 1.6, h + 1.6, "#ff0c0c0d"), rect(x, y, w, h, dark), text(x + w / 2, y + h / 2, label, "#ff8a8a84", scale)]
        cond = cond if not check else (f"{cond} || {CHECK}" if "since" in cond else f"{CHECK} || {cond}")
        self.glow.append(when(f"({cond}) && {self.power}", [rect(x, y, w, h, color), text(x + w / 2, y + h / 2, label, "#ff101010", scale)]))
        return self

    def screws(self, *at, r=2.0):
        for x, y in at:
            self.lit += [disc(x, y, r, "#ff8b8b84"), line(x - r * 0.7, y - r * 0.7, x + r * 0.7, y + r * 0.7, r * 0.3, "#ff3a3a38")]
        return self

    def toggle(self, x, y, up=True, r=3.4, label=None, sub=None):
        s = -1 if up else 1
        self.lit += [disc(x, y, r, "#ff77776f"), disc(x, y, r * 0.72, "#ff2a2a2a"),
                     poly([x - r * .30, y, x + r * .30, y, x + r * .42, y + s * r * 2.0, x - r * .42, y + s * r * 2.0], "#ffc9c9c2")]
        if label:
            self.lit.append(text(x, y - r * 3.1, label, self.quiet, 0.34))
        if sub:
            self.lit.append(text(x, y + r * 3.1, sub, self.quiet, 0.34))
        return self

    def knob(self, x, y, r, angle=-40):
        a = math.radians(angle)
        self.lit += [disc(x, y, r * 1.12, "#ff0b0b0c"), disc(x, y, r, "#ff2c2d2e"), disc(x, y, r * 0.72, "#ff3a3b3c"),
                     line(x, y, x + math.sin(a) * r * 0.9, y - math.cos(a) * r * 0.9, r * 0.16, "#ffe0e0d8")]
        return self

    def button(self, x, y, w, h, label=None, face="#ff3a3c3c", scale=0.34):
        self.lit += [rect(x - w / 2 - .6, y - h / 2 - .6, w + 1.2, h + 1.2, "#ff0c0c0d"), rect(x - w / 2, y - h / 2, w, h, face), rect(x - w / 2, y - h / 2, w, h * 0.12, "#ff6a6c6a")]
        for i, t in enumerate(label.split("\n") if label else ()):
            self.lit.append(text(x, y + (i - (label.count("\n")) / 2) * scale * 9.5, t, "#ffd0d0c8", scale))
        return self

    def glass(self, x, y, w, h, items, color="#ff05090a", bezel="#ff17181a", power=None):
        """Display: dark glass, `items` in panel coordinates shown while powered."""
        self.lit += [rect(x - 3, y - 3, w + 6, h + 6, bezel), rect(x, y, w, h, "#ff0a0c0d")]
        self.glow.append(when(power or self.power, [rect(x, y, w, h, color)] + items))
        return self

    def write(self):
        size = {"w": r2(self.w), "h": r2(self.h)}
        lit = lambda items: {"type": "lit", "child": {"type": "sized", **size, "child": stack(items)}}
        children = [lit(self.lit)]
        if self.on:
            children.append({"type": "when", "if": self.power, "then": stack(self.on), "else": lit(self.off)})
        children += self.glow
        doc = {"scaling": "absolute", "size": [size["w"], size["h"]], "use": ["combinedassault:hud"], "root": stack(children)}
        path = os.path.join(OUT, self.name + ".json")
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write('{\n "scaling": "absolute", "size": %s, "use": ["combinedassault:hud"],\n "root": {"type": "stack", "children": [\n' % json.dumps(doc["size"]))
            f.write(",\n".join("  " + json.dumps(c, ensure_ascii=False) for c in children))
            f.write("\n ]}\n}\n")
        with open(path, encoding="utf-8") as f:
            assert json.load(f) == json.loads(json.dumps(doc))
        print(self.name, self.w, "x", self.h, os.path.getsize(path))

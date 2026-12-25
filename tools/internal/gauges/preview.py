#!/usr/bin/env python3
"""Offline picture of a layout: the widget subset kit.py emits, signals from SIGNALS + key=value arguments.

    python3 tools/internal/gauges/preview.py out.png px_per_unit [key=value..] layout.json..
"""
import json
import math
import re
import sys

from PIL import Image, ImageDraw, ImageFont

MONO = "/usr/share/fonts/TTF/DejaVuSans-Bold.ttf"
SIGNALS = {"vehicle.engine": True, "vehicle.engine_speed": 0.8, "dash.speed": 32, "dash.fuel": 0.7, "dash.gear": "D", "dash.engine_on": True, "dash.check_engine": False,
           "dash.check_tires": False, "dash.handbrake": False, "dash.tool": False, "vehicle.hull": 1, "vehicle.yaw": 30, "vehicle.pitch": 3, "vehicle.roll": -4,
           "vehicle.light_head": True, "vehicle.light_high": False, "world.hour": 14, "world.minute": 5, "since": 200,
           "ship.throttle": .5, "ship.rudder": .3, "ship.knots": 14, "ship.max_knots": 30, "ship.ordered_knots": 15, "ship.course": 47, "ship.keel": 6, "ship.depth": 20,
           "ship.depth_setting": 20, "ship.submarine": True, "ship.afloat": True, "ship.aground": False, "ship.shallow": False, "ship.crush": False, "ship.power": True, "vehicle.fuel": 70, "vehicle.light_nav": True, "vehicle.altitude": 412, "vehicle.ground_speed": 180, "vehicle.missile_incoming": False, "mfd.ias": 185, "mfd.heading": 47, "mfd.agl": 60, "mfd.time": "14:05", "ship.order": "AHEAD HALF"}
PALETTE = {"green": "#ff39ff6a"}
TOKEN = re.compile(r"\s*(#[0-9a-fA-F]{8}|\$\w+|\d+\.?\d*|\.\d+|[A-Za-z_][\w.]*|&&|\|\||[<>=!]=|'[^']*'|[-+*/%()?:<>!,])")
LEVELS = (("||",), ("&&",), ("==", "!="), ("<", ">", "<=", ">="), ("+", "-"), ("*", "/", "%"))
CALLS = {"rate": lambda v, *a: 0.01, "rad": math.radians, "deg": math.degrees, "smooth": lambda v, t: v, "min": min, "max": max, "exp": math.exp, "abs": abs, "clamp": lambda v, a, b: max(a, min(b, v)), "blink": lambda *a: True, "round": round,
         "sin": math.sin, "cos": math.cos, "floor": math.floor, "isnan": math.isnan, "mod": lambda a, b: a % b, "fract": lambda x: x % 1, "sqrt": lambda x: math.sqrt(max(x, 0)), "atan2": math.atan2, "pow": pow, "round": round, "sign": lambda x: (x > 0) - (x < 0), "log": math.log}


class Expr:
    def __init__(self, src, env):
        self.t, self.i, self.env = TOKEN.findall(src), 0, env
        assert "".join(self.t) == re.sub(r"\s", "", src), src

    def peek(self):
        return self.t[self.i] if self.i < len(self.t) else None

    def take(self):
        self.i += 1
        return self.t[self.i - 1]

    def ternary(self):
        c = self.binary(0)
        if self.peek() != "?":
            return c
        self.take()
        a = self.ternary()
        assert self.take() == ":"
        b = self.ternary()
        return a if c else b

    def binary(self, k):
        if k == len(LEVELS):
            return self.unary()
        a = self.binary(k + 1)
        while self.peek() in LEVELS[k]:
            op, b = self.take(), self.binary(k + 1)
            a = {"||": lambda: a or b, "&&": lambda: a and b, "==": lambda: a == b, "!=": lambda: a != b, "<": lambda: a < b, ">": lambda: a > b, "<=": lambda: a <= b,
                 ">=": lambda: a >= b, "+": lambda: a + b, "-": lambda: a - b, "*": lambda: a * b, "/": lambda: a / b, "%": lambda: math.fmod(a, b)}[op]()
        return a

    def unary(self):
        t = self.take()
        if t in "-!":
            v = self.unary()
            return -v if t == "-" else not v
        if t == "(":
            v = self.ternary()
            assert self.take() == ")"
            return v
        if t[0] == "#":
            return t
        if t[0] == "$":
            return PALETTE[t[1:]]
        if t[0] == "'":
            return t[1:-1]
        if t[0].isdigit() or t[0] == ".":
            return float(t)
        if self.peek() == "(":
            self.take()
            args = []
            while self.peek() != ")":
                args.append(self.ternary())
                if self.peek() == ",":
                    self.take()
            self.take()
            return (self.env["since"] if args[0] else 0) if t == "since" else CALLS[t](*args)
        return {"true": True, "false": False}[t] if t in ("true", "false") else self.env[t]


class Preview:
    def __init__(self, env, k):
        self.env, self.k = env, k

    def value(self, v):
        if not isinstance(v, str):
            return v
        e = Expr(v, self.env)
        out = e.ternary()
        assert e.i == len(e.t), v
        return out

    def format(self, s):
        def sub(m):
            src, fmt = (re.split(r"(?<!\|)\|(?!\|)", m[1]) + [""])[:2]
            v = self.value(src)
            if isinstance(v, str):
                return v
            return "%0*d" % (int(fmt), int(v)) if fmt and "." not in fmt else "%.*f" % (int(fmt[fmt.index(".") + 1:]), v) if fmt else "%d" % int(v)
        return re.sub(r"\{([^}]*)\}", sub, s)

    def colour(self, v):
        v = self.value(v)
        return tuple(int(v[i:i + 2], 16) for i in (3, 5, 7)) + (int(v[1:3], 16),)

    def draw(self, n, m):
        """m = (a, b, c, d, e, f): x' = a x + c y + e, y' = b x + d y + f, in pixels."""
        a, b, c, d, e, f = m
        at = lambda x, y: (a * x + c * y + e, b * x + d * y + f)
        k, t, v = math.hypot(a, b), n["type"], self.value
        if t == "stack":
            for q in n["children"]:
                self.draw(q, m)
        elif t in ("lit", "sized"):
            self.draw(n["child"], m)
        elif t == "when":
            q = n["then"] if v(n["if"]) else n.get("else")
            if q:
                self.draw(q, m)
        elif t == "place":
            x, y = at(v(n["x"]), v(n["y"]))
            if n["child"]["type"] == "text":
                q = n["child"]
                self.text(self.format(q["text"]), x, y, v(q["scale"]) * k, self.colour(q["color"]), n.get("pivot"))
            else:
                self.draw(n["child"], (a, b, c, d, x, y))
        elif t == "transform":
            r = math.radians(v(n["rotate"]))
            co, si = math.cos(r), math.sin(r)
            self.draw(n["child"], (a * co + c * si, b * co + d * si, -a * si + c * co, -b * si + d * co, e, f))
        elif t == "rect":
            w, h = v(n["w"]), v(n["h"])
            if w > 0 and h > 0:
                self.d.polygon([at(0, 0), at(w, 0), at(w, h), at(0, h)], fill=self.colour(n["color"]))
        elif t == "poly":
            p = n["points"]
            self.d.polygon([at(p[i], p[i + 1]) for i in range(0, len(p), 2)], fill=self.colour(n["color"]))
        elif t == "line":
            self.d.line([at(v(n["x0"]), v(n["y0"])), at(v(n["x1"]), v(n["y1"]))], fill=self.colour(n["color"]), width=max(1, round(n["width"] * k)))
        elif t == "arc":
            x, y = at(n.get("cx", 0), n.get("cy", 0))
            r, s = (n["radius"] + n.get("thickness", 0) / 2) * k, v(n.get("sweep", 360))
            lo, hi = sorted((n.get("start", 0), n.get("start", 0) + s))
            box = [x - r, y - r, x + r, y + r]
            if hi - lo > 0.01:
                if n.get("thickness", 0):
                    self.d.arc(box, lo, hi, fill=self.colour(n["color"]), width=max(1, round(n.get("thickness", 0) * k)))
                else:
                    self.d.pieslice(box, lo, hi, fill=self.colour(n["color"]))
        elif t == "bar":
            w, h, q = n["w"], n["h"], max(0, min(1, v(n["value"])))
            x, y, w, h = {"up": (0, h - h * q, w, h * q), "down": (0, 0, w, h * q), "left": (w - w * q, 0, w * q, h)}.get(n.get("direction", "right"), (0, 0, w * q, h))
            if w > 0 and h > 0:
                self.d.polygon([at(x, y), at(x + w, y), at(x + w, y + h), at(x, y + h)], fill=self.colour(n.get("fill", "#ffffffff")))
        elif t == "text":
            self.text(self.format(n["text"]), e, f, v(n.get("scale", 1)) * k, self.colour(n.get("color", "#ffffffff")), None)
        elif t == "repeat":
            q = n["child"]
            for i, (label, state) in enumerate((("ENGINE", 0), ("L TRACK", 0), ("R TRACK", 1), ("TURRET", 0), ("GUN", 2), ("FUEL", 0))[:n["max"]]):
                self.env.update({"system.state": state, "system.label": label})
                x, y = i % n["columns"] * (q["min_width"] + n["gap"]), i // n["columns"] * (q["min_height"] + n["gap"])
                self.d.polygon([at(x, y), at(x + q["min_width"], y), at(x + q["min_width"], y + q["min_height"]), at(x, y + q["min_height"])], fill=self.colour(q["background"]))
                self.text(label, *at(x + q["min_width"] / 2, y + q["min_height"] / 2), q["child"]["scale"] * k, (255, 255, 255, 255), "center")
        elif t == "combinedassault:mfd_situation":
            w, h = n["w"], n["h"]
            r = min(w * 0.46, (h - 13) / 2)
            x, y = at(w / 2, 12 + (h - 13) / 2)
            for q in (r, r / 2):
                self.d.ellipse([x - q * k, y - q * k, x + q * k, y + q * k], outline=(57, 255, 106, 255), width=max(1, round(k * 0.7)))
            self.text("%03d" % self.env["ship.course"], *at(w / 2, 6), 0.85 * k, (57, 255, 106, 255), "center")
        else:
            raise ValueError(t)

    def text(self, s, x, y, k, colour, pivot):
        font = ImageFont.truetype(MONO, max(4, round(8.6 * k)))
        self.d.text((x, y), s, font=font, fill=colour, anchor={"center": "mm", "left": "lm", "right": "rm"}.get(pivot, "la"))

    def render(self, path):
        with open(path, encoding="utf-8") as f:
            doc = json.load(f)
        w, h = doc["size"]
        s = self.k * 2
        im = Image.new("RGBA", (round(w * s), round(h * s)), (0, 0, 0, 255))
        self.d = ImageDraw.Draw(im, "RGBA")
        self.draw(doc["root"], (s, 0, 0, s, 0, 0))
        return im.convert("RGB").resize((round(w * self.k), round(h * self.k)), Image.LANCZOS)



if __name__ == "__main__":
    env, files = dict(SIGNALS), []
    for a in sys.argv[3:]:
        key, eq, val = a.partition("=")
        if eq:
            env[key] = json.loads(val) if val[:1] in "0123456789-tf." else val
        else:
            files.append(a)
    ims = [Preview(env, float(sys.argv[2])).render(f) for f in files]
    out = Image.new("RGB", (max(i.width for i in ims), sum(i.height + 6 for i in ims)), (90, 90, 90))
    y = 0
    for i in ims:
        out.paste(i, (0, y))
        y += i.height + 6
    out.save(sys.argv[1])

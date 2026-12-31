#!/usr/bin/env python3
"""Crew-station panel layouts (kit.py) -> wf_ui/layouts.   python3 tools/internal/gauges/panels.py [name..]"""
import math
import sys

from kit import ON, Panel, disc, line, place, poly, rect, rpm, stack, text, turned, when

RED, GREEN, AMBER, BLUE = "#ffd8402c", "#ff3f9a50", "#ffe0a828", "#ff4c86f0"
HEAD = "((vehicle.yaw + 180) % 360)"
VOLTS = "27.6"
WORN = "dash.check_engine"
labels = lambda *v, div=1: {q: str(q // div if q % div == 0 else q / div) for q in v}


def bob_semple():
    """Caterpillar D8 dash: fuel pressure, oil pressure, water temperature; no speedometer, no rev counter."""
    p = Panel("bob_semple_dash", 312, 142, "#ffb0862a", ink="#ffe8e0c8", quiet="#ffc8bfa4", rim="#ff8d8a80", face="#ff15140f")
    kw = dict(unit_at=0.46, major=6, minor=1, size=1.0, usize=.72, num=.58)
    p.dial(56, 70, 42, 0, 30, -120, 120, labels=labels(0, 10, 20, 30), unit="FUEL\nPRESSURE", bands=[(0, 5, RED), (9, 24, GREEN)],
           value="15", **kw)
    p.dial(156, 70, 42, 0, 60, -120, 120, labels=labels(0, 20, 40, 60), unit="OIL\nPRESSURE", bands=[(0, 10, RED), (20, 48, GREEN)],
           value="31", **kw)
    p.dial(256, 70, 42, 100, 220, -120, 120, labels=labels(100, 140, 180, 220), unit="WATER\n°F", bands=[(150, 195, GREEN), (205, 220, RED)],
           value="176", **kw)
    p.screws((8, 8), (304, 8), (8, 134), (304, 134), r=3)
    return p


def m113():
    """TM 9-2350-277-10 WP 0004, driver's instrument panel."""
    p = Panel("m113_dash", 322, 262, "#ffa9bba4", quiet="#ffb4b2a4")
    legend = "#ff1c211b"
    p.quiet, q = legend, p.quiet
    for x, y, up, a, b in ((29, 29, True, "D.V.E.", "POWER"), (91, 28, True, "BO SELECT", None), (196, 28, True, "FUEL TANK", "LEFT   RIGHT"), (30, 167, False, "BILGE PUMPS", None)):
        p.toggle(x, y, up, label=a, sub=b)
    p.lit += [rect(11, 52, 53, 86, "#ff8d9e88"), text(38, 58, "STOP   SER", legend, .34), text(38, 131, "PARK", legend, .34)]
    for x, y, a in ((38, 82, 0), (28, 112, -130), (48, 112, 130)):
        p.lit += [disc(x, y, 9, "#ff2b2d2a"), disc(x, y, 6, "#ff8f9088"), turned(x, y, str(a), poly([-1.6, 0, 1.6, 0, 2.6, -19, -2.6, -19], "#ffb9bab0"))]
    p.lit += [disc(91, 66, 8.5, "#ff55574f"), disc(91, 66, 5.5, "#ff1a1a19"), text(91, 53, "START", legend, .34), disc(301, 55, 8, "#ff55574f"), disc(301, 55, 5, "#ff1a1a19"),
              text(300, 33, "AIR BOX\nHEATER".split("\n")[0], legend, .34), text(300, 38, "HEATER", legend, .34)]
    p.quiet = q
    p.dial(140, 55, 25, 0, 4, -58, 58, 4, 0, {}, "BATT GEN\nINDICATOR", value="2.55", rest=1.45, unit_at=.30, usize=.40,
           bands=[(0, 1, RED), (1, 2, "#ffd8c040"), (2, 3, GREEN), (3, 4, RED)])
    p.dial(250, 54, 25, 0, 1, -75, 75, 4, 1, {0: "E", .5: "1/2", 1: "F"}, "FUEL\nLEVEL", value="smooth(dash.fuel, 0.4)", unit_at=.30, usize=.40, size=.62, num=.52, live_off=True)
    p.dial(122, 130, 38, 0, 40, -165, 165, 8, 4, labels(0, 5, 10, 15, 20, 25, 30, 35, 40), "RPM\nHUNDREDS", value=rpm(7, 28) , unit_at=-.40, usize=.36, size=.72, num=.66, width=.045)
    p.dial(271, 129, 39, 0, 60, -102, 90, 6, 1, labels(*range(0, 61, 10)), "MILES PER HOUR", value="smooth(dash.speed * 0.6214, 0.12)", unit_at=.70, usize=.50, size=.85, width=.045, live_off=True)
    for x, y, t in ((122, 141, "HOURS"), (271, 141, None)):
        p.lit += [rect(x - 14, y - 3.4, 28, 6.8, "#ffb9b6a8")] + [rect(x - 13.2 + k * 4.5, y - 2.6, 3.8, 5.2, "#ff111111") for k in range(6)]
    p.dial(195, 145, 24, 120, 240, -70, 70, 6, 1, {120: "120", 160: "160", 200: "200", 240: "240"}, "TEMP °F", value="182", unit_at=.45, usize=.44, size=.42, num=.60, bands=[(225, 240, RED)])
    for x in (176, 216):
        p.lit += [disc(x, 97, 8, "#ff5b5d55"), disc(x, 97, 5, "#ff2c2d2a")]
        p.glow.append(when(ON, [disc(x, 97, 3, "#fff2d8a0")]))
    p.quiet = legend
    p.lamp(80, 177, 6.5, GREEN, "false", "FRONT")
    p.lamp(161, 177, 6.5, GREEN, "false", "REAR")
    p.lit.append(text(120, 187, "BILGE PUMPS ON", legend, .36))
    p.lamp(230, 177, 6.5, GREEN, "true", "MASTER SWITCH ON", label_at=11)
    p.lit += [rect(112, 208, 154, 50, "#ff97a892"), rect(112, 208, 154, .8, "#ff5f6c5b")]
    for x, a, b, c, cond in ((137, "TRANS FILTER", "CLOGGED", AMBER, "false"), (172, "TRANS OIL", "LOW PRESS", RED, "false"),
                             (207, "PARKING", "BRAKE", RED, "dash.handbrake"), (241, "HEADLIGHTS", "HI BEAM", BLUE, "vehicle.light_high")):
        p.lamp(x, 233, 7, c, cond)
        p.lit += [text(x, 219, a, legend, .32), text(x, 247.5, b, legend, .32)]
    p.screws((6, 6), (316, 6), (6, 200), (316, 200), (118, 252), (260, 252))
    return p


def t90():
    """T-72 family driver's panel after a photograph (tankograd, T-72: dial faces, ranges, order); spread onto the wider pack panel."""
    p = Panel("t90_dash", 420, 280, "#ff70777a", ink="#fff0eee4", quiet="#ffc4c4bc", rim="#ff33363a", face="#ff0d0e0f")
    t = dict(major=6, minor=1, unit_at=.42, usize=.62, size=.80, num=.55)
    temps = {0: "0", 20: "20", 60: "60", 100: "100", 120: "120"}
    p.dial(56, 58, 33, 0, 120, -100, 100, labels=temps, unit="°C", value="82", bands=[(105, 120, RED)], **t)
    p.dial(134, 58, 33, 0, 120, -100, 100, labels=temps, unit="°C", value="76", bands=[(110, 120, RED)], **t)
    p.dial(56, 140, 33, 0, 1.5, -100, 100, labels={0: "0", .5: "0,5", 1: "1", 1.5: "1,5"}, unit="МПа", value="0.7", **{**t, "minor": 2})
    p.dial(134, 140, 33, 0, 6, -100, 100, labels=labels(0, 2, 4, 6), unit="кПа\nx100", value="2", **t)
    p.lit += [text(95, 98, "ВОДА — МАСЛО", "#ff101112", .55), text(95, 180, "ДВИГ — КП", "#ff101112", .55)]
    p.dial(222, 58, 36, 0, 1, -100, 100, 4, 1, {0: "0", .25: "1/4", .5: "1/2", .75: "3/4", 1: "П"}, "ТОПЛИВО", value="smooth(dash.fuel, 0.4)", unit_at=.45, usize=.55, size=.72, num=.55, bands=[(0, .12, RED)], live_off=True)
    p.lit += [rect(22, 196, 74, 62, "#ff131415"), rect(27, 201, 64, 38, "#ffe4e1cf"), disc(59, 249, 4.5, "#ff8c8c84")]
    for k in range(13):
        a = math.radians(-60 + 10 * k)
        p.lit.append(line(59 + math.sin(a) * 27, 236 - math.cos(a) * 27, 59 + math.sin(a) * (32 if k % 3 == 0 else 30), 236 - math.cos(a) * (32 if k % 3 == 0 else 30), .7, "#ff20201c"))
    p.lit += [text(41, 229, "0", "#ff20201c", .5), text(77, 229, "30", "#ff20201c", .5), text(59, 229, "В", "#ff20201c", .5)]
    volt = "-60 + 4 * (%s)"
    blade = poly([-.6, 0, .6, 0, .3, -29, -.3, -29], "#ff181814")
    p.on.append(turned(59, 236, volt % VOLTS, blade))
    p.off.append(turned(59, 236, volt % "24.2", blade))
    p.dial(160, 224, 47, 0, 100, -118, 104, 10, 1, labels(*range(0, 101, 20)), "км/ч", value="smooth(dash.speed, 0.12)", unit_at=.40, size=1.05, usize=.62, num=.60, live_off=True)
    p.dial(270, 206, 41, 0, 40, -150, 150, 8, 4, labels(*range(0, 41, 5)), "об/мин\nx100", value=rpm(8, 20), unit_at=.30, size=.80, usize=.48, num=.62)
    for x in (214, 274):
        p.lit += [disc(x, 128, 27, "#ff50565a"), disc(x, 128, 25.5, "#ff666d70"), rect(x - 17, 124, 34, 8, "#ff101112")] + [rect(x - 16 + 5.4 * k, 125, 4.6, 6, "#ffd8d6ca") for k in range(6)]
    p.lit += [text(214, 142, "КМ", "#ff15181a", .5), text(274, 142, "Ч", "#ff15181a", .5)]
    for i, (a, c, cond) in enumerate((("ДВИГ", RED, WORN), ("МАСЛО", RED, "false"), ("ТОПЛ", AMBER, "dash.fuel < 0.12"), ("ГУС", AMBER, "dash.check_tires"),
                                      ("ТОРМОЗ", RED, "dash.handbrake"), ("ФАРЫ", GREEN, "vehicle.light_head"), ("ДАЛЬН", BLUE, "vehicle.light_high"), ("КОРПУС", RED, "vehicle.hull < 0.5"))):
        p.cell(330 + 40 * (i % 2), 26 + 19 * (i // 2), 36, 13, a, c, cond, scale=.52)
    p.lit += [rect(328, 116, 76, 66, "#ff5a6164")]
    for k in range(6):
        p.toggle(342 + 24 * (k % 3), 133 + 32 * (k // 3), k not in (1, 5))
    for x in (342, 366, 390):
        p.toggle(x, 222, x != 366)
    p.knob(342, 252, 9, 20).knob(386, 252, 9, -60)
    p.lit += [rect(222, 258, 66, 2.4, "#ffb9bab4"), rect(118, 274, 84, 2.0, "#ffb9bab4")]
    p.screws((8, 8), (412, 8), (8, 272), (412, 272), (302, 8), (302, 272), r=3)
    return p


def bars(x, y, w, h, value, colour, back="#ff16211d"):
    return [rect(x, y, w, h, back), rect(x, y, f"{w} * clamp({value}, 0, 1)", h, colour)]


def sweep(x, y, r, lo, hi, value, colour, t=5, a0=-120, a1=120, back="#ff1b2a26"):
    return [disc(x, y, r, back, t, a0, a1 - a0), disc(x, y, r, colour, t, a0, f"{a1 - a0} * clamp(({value} - {lo}) / {hi - lo}, 0, 1)")]


def scale(x, y, r, lo, hi, step, colour, size, a0=-120, a1=120, inside=True, div=1):
    out = []
    n = int(round((hi - lo) / step))
    for k in range(n + 1):
        a = math.radians(a0 + (a1 - a0) * k / n)
        out.append(line(x + math.sin(a) * (r + 1), y - math.cos(a) * (r + 1), x + math.sin(a) * (r - 6), y - math.cos(a) * (r - 6), .6, colour))
        q = r - 13 if inside else r + 7
        out.append(text(x + math.sin(a) * q, y - math.cos(a) * q, str(int((lo + step * k) / div)), colour, size))
    return out


def t84():
    """Driver's digital instrument panel (maker's equipment list names it, no picture found): parameters of a sister panel, PT-91 PK-04."""
    p = Panel("t84_dash", 240, 210, "#ff34383a")
    g, d, w, a = "#ff58e08a", "#ff2e7a4c", "#ffe4f2e8", "#ffffb63c"
    revs = rpm(8, 28)
    items = sweep(62, 66, 38, 0, 80, "smooth(dash.speed, 0.12)", g) + scale(62, 66, 38, 0, 80, 20, d, .55) + [
        text(62, 64, "{dash.speed}", w, 2.0), text(62, 80, "км/год", d, .6)]
    items += sweep(154, 66, 38, 0, 30, revs, g) + scale(154, 66, 38, 0, 30, 10, d, .55) + [
        disc(154, 66, 38, a, 1.5, -120 + 240 * 26 / 30, 32), text(154, 64, "{%s * 100}" % revs, w, 1.35), text(154, 80, "об/хв", d, .6)]
    rows = (("ПАЛЬНЕ", "dash.fuel", "dash.fuel < 0.15", "{dash.fuel * 100}%"), ("КОРПУС", "vehicle.hull", "vehicle.hull < 0.5", "{vehicle.hull * 100}%"),
            ("ДВИГУН", "vehicle.engine_speed", WORN, "{vehicle.engine_speed * 100}%"))
    for i, (n, v, bad, t) in enumerate(rows):
        y = 112 + 13 * i
        items += [text(18, y, n, d, .62, "left")] + bars(58, y - 3.5, 108, 7, v, f"{bad} ? {a} : {g}") + [text(202, y, t, w, .75, "right")]
    items += [rect(12, 104, 192, .6, d), text(108, 46, "{dash.gear}", w, 2.2)]
    p.glass(12, 14, 192, 134, items)
    for i in range(6):
        p.button(219, 28 + 21 * i, 13, 12)
    for i, (n, c, cond) in enumerate((("ДВИГУН", RED, WORN), ("ГУСЕН", AMBER, "dash.check_tires"), ("ГАЛЬМО", RED, "dash.handbrake"), ("ФАРИ", GREEN, "vehicle.light_head"), ("КОРПУС", RED, "vehicle.hull < 0.5"))):
        p.cell(12 + 39 * i, 160, 36, 12, n, c, cond, scale=.5)
    for x in (30, 58, 86, 114):
        p.toggle(x, 192, x != 86)
    p.knob(170, 192, 9, 30).knob(206, 192, 9, -50)
    p.screws((6, 6), (234, 6), (6, 204), (234, 204))
    return p


def systems(x, y, columns, w, h, gap, most, size):
    colour = "system.state == 0 ? #ff0f3420 : system.state == 1 ? #ff6a5a10 : system.state == 2 ? #ff8a4a10 : #ffa01810"
    return place(x, y, {"type": "repeat", "items": "vehicle.systems", "columns": columns, "gap": gap, "max": most, "child": {
        "type": "box", "min_width": w, "min_height": h, "align": "center", "border_width": 0, "background": colour,
        "child": {"type": "text", "text": "{system.label}", "color": "#ffe8f4ea", "scale": size}}})


def merkava():
    """Colour flat panels per crewman, engine data and system states on the driver's (Mk 4 descriptions); arrangement approximate."""
    p = Panel("merkava_dash", 510, 152, "#ff4d5a68")
    c, d, w = "#ff4fc3e8", "#ff3a6478", "#fff0f6f8"
    revs = rpm(7, 26)
    items = [rect(16, 14, 296, 11, "#ff10313d"), text(22, 19.5, "{dash.gear}", w, .9, "left"), text(164, 19.5, "HDG {%s|03}" % HEAD, w, .72), text(306, 19.5, "{world.hour|02}:{world.minute|02}", w, .72, "right")]
    items += sweep(66, 82, 40, 0, 70, "smooth(dash.speed, 0.12)", c, 6) + scale(66, 82, 40, 0, 70, 10, "#ff9fb9c4", .55) + [text(66, 80, "{dash.speed}", w, 2.0), text(66, 96, "km/h", "#ff9fb9c4", .6)]
    items += sweep(164, 82, 40, 0, 30, revs, c, 6) + scale(164, 82, 40, 0, 30, 5, "#ff9fb9c4", .55) + [disc(164, 82, 40, RED, 1.6, 88, 32), text(164, 80, "{%s * 100}" % revs, w, 1.25), text(164, 96, "rpm", "#ff9fb9c4", .6)]
    for i, (n, v, t, bad) in enumerate((("FUEL", "dash.fuel", "{dash.fuel * 100}%", "dash.fuel < 0.15"), ("HULL", "vehicle.hull", "{vehicle.hull * 100}%", "vehicle.hull < 0.5"),
                                        ("PITCH", "0.5 - vehicle.pitch / 80", "{-vehicle.pitch}°", "abs(vehicle.pitch) > 30"), ("ROLL", "0.5 + vehicle.roll / 80", "{vehicle.roll}°", "abs(vehicle.roll) > 25"))):
        y = 33 + 25 * i
        items += [text(216, y + 3, n, "#ff9fb9c4", .58, "left"), text(306, y + 3, t, w, .66, "right")] + bars(216, y + 9, 90, 6, v, f"({bad}) ? #ffffb02e : {c}", "#ff13272f")
    p.glass(16, 14, 296, 122, items)
    p.glass(330, 14, 126, 122, [rect(330, 14, 126, 11, "#ff10313d"), text(393, 19.5, "SYSTEMS", w, .62), systems(334, 30, 3, 38, 13, 2, 21, .52)])
    for i, (col, cond) in enumerate(((GREEN, "true"), (AMBER, "dash.check_tires || dash.fuel < 0.15"), (RED, f"{WORN} || vehicle.hull < 0.5"))):
        p.lamp(484, 34 + 30 * i, 6, col, cond)
    for i in range(5):
        p.button(322.0, 26 + 24 * i, 5, 10)
    return p


def m1a2_did():
    """Driver's integrated display after the M1A2 SEP operator manual (driver's controls, items 1-18)."""
    p = Panel("m1a2_did", 340, 250, "#ff565b52")
    a, d = "#ffffb347", "#ff8a5c1e"
    lab = "#ffd8d6c8"
    p.lit += [rect(94, 20, 1, 210, "#ff2c2f2a"), rect(4, 4, 332, 1, "#ff7a8074"), disc(26, 34, 13, "#ff2a2d2a"), disc(26, 34, 8, "#ff444844"), rect(48, 26, 38, 13, "#ff9c2b20"),
              text(67, 18, "FIRE EXT", lab, .36), rect(10, 72, 78, 74, "#ff4a4f47"), text(49, 77, "ENGINE", lab, .36)]
    for x, y, px, py in ((26, 24.5, 0, -1), (26, 43.5, 0, 1), (16.5, 34, -1, 0), (35.5, 34, 1, 0)):
        p.lit.append(poly([x + px * 2.4, y + py * 2.4, x - px - py * 2.4, y - py - px * 2.4, x - px + py * 2.4, y - py + px * 2.4], "#ffd0d0c8"))
    p.toggle(26, 100, False, label="TAC IDLE")
    p.button(72, 98, 20, 17, "SHUT\nOFF").button(24, 132, 21, 17, "PUSH TO\nSTART", scale=.28).button(49, 132, 21, 17, "STARTER\nONLY", scale=.28).button(74, 132, 21, 17, "DECU\nRESET", scale=.30)
    p.button(26, 200, 24, 20, "MASTER\nPOWER", scale=.32).button(68, 200, 24, 20, "PANEL\nLIGHT", scale=.32)
    p.glow.append(when(ON, [rect(21, 191.5, 10, 2.4, "#ff52e070")]))
    x0, y0 = 106, 34
    W, H = 224, 126
    revs = rpm(9, 30)
    items = [rect(x0, y0 + 78, W, 1, a), rect(x0, y0 + 93, W, 1, a), rect(x0 + 62, y0, 1, 78, a), rect(x0 + 136, y0, 1, 78, a), rect(x0, y0 + 54, 62, 1, a), rect(x0 + 29, y0 + 54, 1, 24, a)]
    items += [text(x0 + 8, y0 + 8, "F", a, .7), text(x0 + 8, y0 + 40, "E", a, .7)]
    for i, n in enumerate(("L", "REAR", "R")):
        bx = x0 + 15 + 15.5 * i
        items += [rect(bx, y0 + 5, 12.5, 38, d), rect(bx + .8, y0 + 5.8, 10.9, 36.4, "#ff140d04"),
                  place(bx + .8, f"{y0 + 42.2} - 36.4 * clamp(dash.fuel, 0, 1)", {"type": "rect", "w": 10.9, "h": "36.4 * clamp(dash.fuel, 0, 1)", "color": f"dash.fuel < 0.125 ? #ffff5a36 : {a}"}),
                  text(bx + 6.2, y0 + 48.5, n, a, .45)]
        items += [rect(bx, y0 + 5 + 38 * k / 8, 12.5, .5, "#ff140d04") for k in range(1, 8)]
    items += [rect(x0 + 9, y0 + 59, 11, 7, a), rect(x0 + 10.5, y0 + 57.4, 2.5, 2, a), rect(x0 + 16, y0 + 57.4, 2.5, 2, a), text(x0 + 14.5, y0 + 72, "%s V" % VOLTS, a, .55),
              text(x0 + 46, y0 + 62, "{%s * 100}" % revs, a, .75), text(x0 + 46, y0 + 72, "RPM", a, .5)]
    cx, cy = x0 + 99.5, y0 + 36
    items += sweep(cx, cy, 31, 0, 60, "smooth(dash.speed * 0.6214, 0.12)", a, 6, back="#ff3a2508") + scale(cx, cy, 31, 0, 60, 15, a, .55) + [
        disc(cx, cy, 11, a, .8), text(cx, cy, "{dash.speed * 0.6214}", a, 1.0), text(cx, y0 + 60, "MPH", a, .62), rect(cx - 17, y0 + 66, 34, 9, a), rect(cx - 16.2, y0 + 66.8, 32.4, 7.4, "#ff140d04"), text(cx, y0 + 70.6, "{dash.gear}", a, .7)]
    qx, qy = x0 + 180, y0 + 43
    items += [text(x0 + 153, y0 + 7, "COMPASS", a, .55), disc(qx, qy, 25, a, 2.4), rect(qx - 4, qy - 6, 8, 12, a), rect(qx - 7, qy - 7, 2.4, 14, a), rect(qx + 4.6, qy - 7, 2.4, 14, a), rect(qx - .7, qy - 13, 1.4, 9, a)]
    for dx, dy, off in ((0, -25, 0), (25, 0, 90), (0, 25, 180), (-25, 0, 270)):
        items += [rect(qx + dx - 9.5, qy + dy - 5, 19, 10, a), rect(qx + dx - 8.7, qy + dy - 4.2, 17.4, 8.4, "#ff140d04"), text(qx + dx, qy + dy, "{(%s + %d) %% 360|03}" % (HEAD, off), a, .65)]
    warn = f"({WORN} || vehicle.hull < 0.5 || dash.fuel <= 0)"
    caut = "(dash.check_tires || dash.fuel < 0.125 || dash.handbrake)"
    items += [text(x0 + 12, y0 + 86, f"W {{{warn} ? 1 : 0|02}}", a, .62), text(x0 + 210, y0 + 86, f"C {{{caut} ? 1 : 0|02}}", a, .62), text(x0 + 160, y0 + 86, "G/TD", a, .62)]
    msg = lambda s: text(x0 + 74, y0 + 109.5, s, a, .75, "left")
    items += [when(f"{warn} || {caut}", [rect(x0 + 6, y0 + 100, 58, 19, a), when(warn, text(x0 + 35, y0 + 109.5, "WARNING", "#ff140d04", .9), text(x0 + 35, y0 + 109.5, "CAUTION", "#ff140d04", .9)),
              when(WORN, msg("ENGINE FAULT"), when("vehicle.hull < 0.5", msg("HULL DAMAGE"), when("dash.fuel <= 0", msg("FUEL EMPTY"),
                   when("dash.fuel < 0.125", msg("FUEL LOW"), when("dash.check_tires", msg("TRACK DAMAGE"), msg("PARKING BRAKE SET"))))))],
              stack([text(x0 + 19 + 37.3 * i, y0 + 109.5, t, a, .42) for i, t in enumerate(("POWER", "SMOKE", "LIGHTS", "HI BEAM", "AUX", "MAINT"))]))]
    p.glass(x0, y0, W, H, items, color="#ff140d04")
    p.button(x0 + 5, 184, 24, 19, "MAIN\nMENU", scale=.34)
    for i in range(6):
        p.button(x0 + 38 + 33 * i, 184, 21, 19, face="#ff141515")
    p.screws((7, 243), (333, 243), (333, 9), (7, 9))
    return p


def m1a2_power():
    """Right-hand panel: system states over the switch bank; arrangement approximate."""
    p = Panel("m1a2_power", 300, 270, "#ff565b52")
    a = "#ffffb347"
    p.glass(24, 28, 176, 86, [systems(28, 32, 4, 40, 14, 2, 20, .55)], color="#ff140d04")
    p.knob(246, 62, 20, 25)
    for i in range(12):
        p.button(44 + 45 * (i % 4), 145 + 28 * (i // 4), 30, 17, face="#ff2e312e")
    p.lit += [rect(224, 128, 44, 50, "#ffc9a227"), rect(232, 134, 28, 38, "#ff232421")]
    p.toggle(246, 156, True, r=6)
    p.lamp(232, 212, 7, GREEN, "true").lamp(262, 212, 7, RED, f"{WORN} || vehicle.hull < 0.5")
    for i, (n, c, cond) in enumerate((("ENGINE", RED, WORN), ("FUEL LOW", AMBER, "dash.fuel < 0.125"), ("TRACK", AMBER, "dash.check_tires"), ("BRAKE", RED, "dash.handbrake"), ("LIGHTS", GREEN, "vehicle.light_head"), ("HI BEAM", BLUE, "vehicle.light_high"))):
        p.cell(20 + 44 * i, 236, 40, 16, n, c, cond, scale=.55)
    p.screws((8, 8), (292, 8), (8, 262), (292, 262), r=3)
    return p


def m1a2_hydraulics():
    p = Panel("m1a2_hydraulics", 250, 190, "#ffb9b4a0", quiet="#ffb4b2a4")
    for x, a, b in ((72, 1500, 1620), (178, 1480, 1590)):
        p.dial(x, 82, 44, 0, 3000, -130, 130, 6, 4, {0: "0", 1000: "1", 2000: "2", 3000: "3"}, "PSI\nx1000", value=str((a + b) // 2), bands=[(1350, 1750, GREEN), (2400, 3000, RED)], size=1.1)
    p.toggle(125, 160, True, r=6)
    p.screws((12, 12), (238, 12), (12, 178), (238, 178), r=4)
    return p


def tunnelbore():
    """Tunnelling machine: cutter drive, hydraulics, engine, attitude for keeping line and grade; own arrangement."""
    p = Panel("tunnelbore_dash", 240, 186, "#ff3a4044", rim="#ff85888a")
    cut = "(dash.tool ? 1 : 0)"
    p.dial(50, 48, 36, 0, 30, -125, 125, 6, 4, labels(0, 5, 10, 15, 20, 25, 30), "RPM\nx100", value=rpm(7, 21), bands=[(18, 23, GREEN), (26, 30, RED)], size=.95)
    p.dial(134, 48, 36, 0, 400, -125, 125, 8, 1, labels(0, 100, 200, 300, 400), "CUTTER A", unit_at=.66, usize=.6, value=f"smooth({cut} * 235, 0.6)", bands=[(120, 290, GREEN), (330, 400, RED)], size=.85)
    small = dict(major=4, minor=1, unit_at=.40, usize=.42, size=.55, num=.56)
    p.dial(26, 113, 19, 0, 320, -110, 110, labels=labels(0, 160, 320), unit="BAR", value="150", bands=[(260, 320, RED)], **small)
    p.dial(69, 113, 19, 0, 8, -110, 110, labels=labels(0, 4, 8), unit="OIL BAR", value="4", bands=[(0, 1, RED)], **small)
    p.dial(112, 113, 19, 40, 120, -110, 110, labels=labels(40, 80, 120), unit="°C", value="84", bands=[(105, 120, RED)], **small)
    p.dial(155, 113, 19, 0, 1, -110, 110, labels={0: "E", .5: "1/2", 1: "F"}, unit="FUEL", value="smooth(dash.fuel, 0.4)", bands=[(0, .15, RED)], live_off=True, **small)
    for y, n, src, step in ((34, "PITCH", "-vehicle.pitch", 10), (99, "ROLL", "vehicle.roll", 10)):
        p.dial(207, y, 25, -20, 20, -80, 80, 4, 3, {-20: "20", -10: "10", 0: "0", 10: "10", 20: "20"}, n, value=f"smooth({src}, 0.2)", rest=0, unit_at=.42, size=.6, usize=.5, num=.55, live_off=True)
    for i, (n, c, cond) in enumerate((("ENGINE", RED, WORN), ("TRACK", AMBER, "dash.check_tires"), ("FUEL", AMBER, "dash.fuel < 0.15"), ("BRAKE", RED, "dash.handbrake"), ("CUTTER", GREEN, "dash.tool"), ("LIGHTS", BLUE, "vehicle.light_head"))):
        p.cell(8 + 26 * i, 141, 23, 11, n, c, cond, scale=.44)
    p.glass(168, 140, 62, 13, [text(173, 146.5, "{dash.gear}", "#ffffb347", 1.0, "left"), text(226, 146.5, "{dash.speed|.1} km/h", "#ffffb347", .72, "right")], color="#ff140d04")
    for i in range(6):
        p.toggle(20 + 24 * i, 171, i != 3, r=3)
    p.knob(176, 171, 7, 20)
    p.lit += [disc(214, 171, 11, "#ffd8b020"), disc(214, 171, 8, "#ffb82a1e"), disc(212, 169, 3, "#ffd85a4a")]
    p.screws((5, 5), (235, 5), (5, 181), (235, 181))
    return p


def m1129():
    """Stryker driver's panel, 2 : 1; no drawing found: instruments of the 8x8 family (air brakes, eight-wheel lamps), own arrangement."""
    p = Panel("m1129_dash", 320, 160, "#ff2c302b", rim="#ff5a5e55")
    p.dial(112, 58, 43, 0, 70, -125, 125, 7, 1, labels(*range(0, 71, 10)), "MPH", value="smooth(dash.speed * 0.6214, 0.12)", size=1.0, live_off=True, unit_at=.44)
    p.dial(208, 58, 43, 0, 30, -125, 125, 6, 4, labels(0, 5, 10, 15, 20, 25, 30), "RPM\nx100", value=rpm(7, 26), bands=[(24, 30, RED)], size=1.0)
    s = dict(major=4, minor=1, unit_at=.38, usize=.42, size=.55, num=.54)
    p.dial(33, 30, 20, 100, 260, -110, 110, labels=labels(100, 180, 260), unit="WATER\n°F", value="188", bands=[(230, 260, RED)], **s)
    p.dial(33, 80, 20, 0, 100, -110, 110, labels=labels(0, 50, 100), unit="OIL\nPSI", value="48", bands=[(0, 12, RED)], **s)
    p.dial(33, 130, 20, 100, 340, -110, 110, labels=labels(100, 220, 340), unit="TRANS\n°F", value="205", bands=[(300, 340, RED)], **s)
    p.dial(287, 30, 20, 0, 1, -110, 110, labels={0: "E", .5: "1/2", 1: "F"}, unit="FUEL", value="smooth(dash.fuel, 0.4)", bands=[(0, .15, RED)], live_off=True, **s)
    p.dial(287, 80, 20, 18, 32, -110, 110, labels=labels(18, 25, 32), unit="VOLTS", value=VOLTS, rest=24.2, bands=[(18, 22, RED), (26, 29, GREEN)], **s)
    p.dial(287, 130, 20, 0, 150, -110, 110, labels=labels(0, 75, 150), unit="AIR\nPSI", value="118", rest=88, bands=[(0, 60, RED)], seconds=(("112", "#ffe07a3a"),), **s)
    for i, (n, c, cond) in enumerate((("ENGINE", RED, WORN), ("OIL", RED, "false"), ("AIR", RED, "false"), ("TIRE", AMBER, "dash.check_tires"), ("FUEL", AMBER, "dash.fuel < 0.15"),
                                      ("BRAKE", RED, "dash.handbrake"), ("LIGHTS", GREEN, "vehicle.light_head"), ("HI BEAM", BLUE, "vehicle.light_high"), ("HULL", RED, "vehicle.hull < 0.5"), ("POWER", GREEN, "true"))):
        p.cell(66 + 38 * (i % 5), 110 + 15 * (i // 5), 34, 11, n, c, cond, scale=.5)
    p.glass(150, 10, 20, 17, [text(160, 19, "{dash.gear}", "#ffffb347", 1.6)], color="#ff140d04")
    for i in range(7):
        p.toggle(72 + 27 * i, 148, i not in (2, 5), r=2.8)
    p.screws((6, 6), (314, 6), (6, 154), (314, 154))
    return p


def fennek():
    """Driver's cluster after photographs: speed and revs, air twice, temperature, fuel; order and lamps between them approximate."""
    p = Panel("fennek_dash", 460, 128, "#ff17191b", ink="#ffe9ece8", quiet="#ffa9aeac", needle="#ffff5a36", rim="#ff34383a", face="#ff0d0e0f")
    p.dial(126, 65, 52, 0, 125, -125, 125, 5, 4, {0: "0", 25: "25", 50: "50", 75: "75", 100: "100", 125: "125"}, "km/h", value="smooth(dash.speed, 0.12)", size=1.25, num=.58, unit_at=.44, live_off=True)
    p.dial(334, 65, 52, 0, 30, -125, 125, 6, 4, labels(0, 5, 10, 15, 20, 25, 30), "1/min\nx100", value=rpm(6.5, 23), bands=[(24, 30, RED)], size=1.25, num=.58, unit_at=.40)
    s = dict(major=4, minor=1, unit_at=.46, usize=.60, size=.78, num=.52, width=.07)
    p.dial(36, 34, 26, 0, 10, -110, 110, labels=labels(0, 5, 10), unit="bar", value="7.8", rest=6.1, bands=[(0, 5, RED)], **s)
    p.dial(36, 94, 26, 0, 10, -110, 110, labels=labels(0, 5, 10), unit="bar", value="7.6", rest=6.0, bands=[(0, 5, RED)], **s)
    p.dial(424, 34, 26, 40, 120, -110, 110, labels=labels(40, 80, 120), unit="°C", value="84", bands=[(105, 120, RED)], **s)
    p.dial(424, 94, 26, 0, 1, -110, 110, labels={0: "0", .5: "1/2", 1: "1"}, unit="", value="smooth(dash.fuel, 0.4)", bands=[(0, .15, RED)], live_off=True, **s)
    p.glass(209, 8, 42, 34, [text(230, 25, "{dash.gear}", "#ffffb347", 2.6)], color="#ff140d04")
    for i, (c, cond) in enumerate(((RED, WORN), (RED, "dash.handbrake"), (AMBER, "dash.check_tires"), (AMBER, "dash.fuel < 0.15"), (GREEN, "vehicle.light_head"), (BLUE, "vehicle.light_high"))):
        p.lamp(207 + 23 * (i % 3), 56 + 19 * (i // 3), 6, c, cond)
    return p


def aardvark():
    """Mine flail: tractor instruments, flail pressure; own arrangement."""
    p = Panel("aardvark_dash", 320, 120, "#ff2f3335", rim="#ff85888a")
    p.dial(62, 58, 46, 0, 30, -125, 125, 6, 4, labels(0, 5, 10, 15, 20, 25, 30), "RPM\nx100", value=rpm(7, 21), bands=[(15, 22, GREEN), (26, 30, RED)], size=.95)
    p.dial(258, 58, 46, 0, 40, -125, 125, 8, 1, labels(0, 10, 20, 30, 40), "km/h", value="smooth(dash.speed, 0.12)", unit_at=.62, usize=.66, size=.95, live_off=True)
    small = dict(major=4, minor=1, unit_at=.40, usize=.42, size=.55, num=.56)
    p.dial(134, 30, 20, 0, 320, -110, 110, labels=labels(0, 160, 320), unit="FLAIL BAR", value="180", bands=[(260, 320, RED)], **small)
    p.dial(186, 30, 20, 0, 8, -110, 110, labels=labels(0, 4, 8), unit="OIL BAR", value="4", bands=[(0, 1, RED)], **small)
    p.dial(134, 80, 20, 40, 120, -110, 110, labels=labels(40, 80, 120), unit="\u00b0C", value="84", bands=[(105, 120, RED)], **small)
    p.dial(186, 80, 20, 0, 1, -110, 110, labels={0: "E", .5: "1/2", 1: "F"}, unit="FUEL", value="smooth(dash.fuel, 0.4)", bands=[(0, .15, RED)], live_off=True, **small)
    for i, (n, c, cond) in enumerate((("ENGINE", RED, WORN), ("TRACK", AMBER, "dash.check_tires"), ("FUEL", AMBER, "dash.fuel < 0.15"), ("BRAKE", RED, "dash.handbrake"), ("LIGHTS", BLUE, "vehicle.light_head"))):
        p.cell(88 + 29 * i, 105, 26, 10, n, c, cond, scale=.44)
    p.screws((5, 5), (315, 5), (5, 115), (315, 115))
    return p


ALL = [bob_semple, m113, t90, t84, merkava, m1a2_did, m1a2_power, m1a2_hydraulics, tunnelbore, m1129, fennek, aardvark]

if __name__ == "__main__":
    for f in ALL:
        if len(sys.argv) < 2 or f.__name__ in sys.argv[1:]:
            f().write()

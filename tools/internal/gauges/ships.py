#!/usr/bin/env python3
"""Bridge / control-room layouts (kit.py) -> wf_ui/layouts.   python3 tools/internal/gauges/ships.py [name..]"""
import math
import sys

from kit import ON, Panel, disc, line, place, poly, rect, rpm, stack, text, turned, when
from panels import AMBER, BLUE, GREEN, RED, VOLTS, bars, labels, scale, sweep, systems

HDG = "ship.course"
FUEL = "vehicle.fuel / 100"
ORDER = "ship.throttle"
SPEED = "smooth(ship.knots, 0.2)"
RUDDER = "smooth(ship.rudder * 35, 0.2)"


def keel(x, y, fmt, color, size, pivot="center", pre="", post=""):
    """NaN out of the water => dashes."""
    t = lambda q: text(x, y, pre + q + post, color, size, pivot)
    return when("isnan(ship.keel)", t("--"), t("{ship.keel|%s}" % fmt))


def angle(x, y, port, starboard, ink, size, label="RUDDER ", fmt=""):
    """Rudder angle with its side letter; none amidships."""
    t = lambda side: text(x, y, "%s{abs(ship.rudder) * 35%s}%s" % (label, fmt, side), ink, size)
    return when("ship.rudder > 0.014", t(" " + starboard), when("ship.rudder < -0.014", t(" " + port), t("")))


def rose(x, y, r, ink, quiet, size, names=("N", "E", "S", "W"), step=30, hdg=HDG):
    """Card turning under a fixed lubber line."""
    out = []
    for k in range(72):
        a = math.radians(5 * k)
        q = 0.86 if k % 2 == 0 else 0.92
        out.append(line(math.sin(a) * r * q, -math.cos(a) * r * q, math.sin(a) * r * 0.98, -math.cos(a) * r * 0.98, r * (0.022 if k % 2 == 0 else 0.012), ink if k % 6 == 0 else quiet))
    for d in range(0, 360, step):
        a = math.radians(d)
        t = names[d // 90] if d % 90 == 0 else str(d // 10)
        out.append(place(math.sin(a) * r * 0.70, -math.cos(a) * r * 0.70, {"type": "transform", "rotate": str(d), "child": {"type": "place", "x": 0, "y": 0, "pivot": "center", "child": {
            "type": "text", "text": t, "color": ink, "scale": round(size * (1.25 if d % 90 == 0 else 1), 2)}}}))
    return turned(x, y, f"-{hdg}", stack(out))


def compass(p, x, y, r, names=("N", "E", "S", "W"), rim="#ff4a4a46", digital=False, hdg=HDG):
    """Repeater: rose under glass; turns whenever the vehicle does, power or not."""
    p.lit += [disc(x, y, r * 1.08, rim), disc(x, y, r, p.face)]
    dim = "#ffb4b2a6"
    p.off.append(rose(x, y, r, dim, "#ff7a786e", r * .026, names, hdg=hdg))
    p.on.append(rose(x, y, r, p.ink, p.quiet, r * .026, names, hdg=hdg))
    for q in (p.on, p.off):
        q += [poly([x - r * .055, y - r * 1.02, x + r * .055, y - r * 1.02, x, y - r * .86], "#ffe07a3a"), poly([x, y - r * .42, x + r * .10, y + r * .26, x, y + r * .14, x - r * .10, y + r * .26], "#ff6f756f")]
    if digital:
        p.on += [rect(x - r * .30, y + r * .30, r * .60, r * .22, "#ff0a0f0b"), text(x, y + r * .41, "{%s|03}" % HDG, "#ff6df08c", r * .024)]


def rudder(p, x, y, r, unit, a, b):
    """Rudder angle, port left; a / b = side legends."""
    p.dial(x, y, r, -35, 35, -105, 105, 14, 0, {-30: "30", -20: "20", -10: "10", 0: "0", 10: "10", 20: "20", 30: "30"}, unit, value=RUDDER, rest=0, live_off=True, size=r * .026, num=.62, unit_at=.45,
           bands=[(-35, 0, "#ffb8372a"), (0, 35, "#ff3f9a50")])
    for q in (p.on, p.off):
        q += [text(x - r * .42, y + r * .30, a, "#ffd06a5c", r * .024), text(x + r * .42, y + r * .30, b, "#ff6cc07c", r * .024)]


K_FRAME, K_IN = "#ff66736a", "#ff465049"


def kilo_panel(name):
    p = Panel(name, 1150, 655, K_FRAME, ink="#fff0eee4", quiet="#ffb4b2a6", rim="#ff2c302d", face="#ff0c0d0d", needle="#fff07038")
    return p


def kilo_helm():
    """Steering stand: gyro repeater, shaft tachometer, rudder angle, log; dial set after the usual stand, positions = pack console."""
    p = kilo_panel("kilo_helm")
    p.lit += [rect(224, 6, 920, 612, "#ff2c332e"), rect(230, 12, 908, 600, K_IN)]
    p.dial(112, 185, 84, 0, 20, -125, 125, 4, 4, labels(0, 5, 10, 15, 20), "УЗЛЫ", unit_at=.64, value=SPEED, live_off=True)
    p.lamp(112, 345, 13, GREEN, "ship.power", check=False)
    p.toggle(112, 450, True, r=16)
    compass(p, 452, 190, 118, ("С", "В", "Ю", "З"), rim="#ff2c302d")
    p.dial(702, 190, 118, 0, 250, -130, 130, 5, 4, labels(0, 50, 100, 150, 200, 250), "ОБ/МИН", value=f"abs({ORDER}) * 250", rest=0, unit_at=.66, size=2.9)
    rudder(p, 938, 164, 90, "РУЛЬ", "Л", "П")
    p.glass(742, 372, 260, 142, [text(760, 400, "КУРС", "#ff3a9a56", 3.0, "left"), text(986, 400, "{%s|03}°" % HDG, "#ff6df08c", 3.4, "right"),
                                 text(760, 443, "ХОД", "#ff3a9a56", 3.0, "left"), text(986, 443, "{ship.knots|.1}", "#ff6df08c", 3.4, "right"),
                                 text(760, 486, "ЗАДАН", "#ff3a9a56", 3.0, "left"), text(986, 486, "{ship.ordered_knots|.1}", "#fff0b040", 3.4, "right")], color="#ff06130b")
    for r in range(2):
        for c in range(6):
            p.button(344 + 66 * c, 430 + 44 * r, 46, 30, face="#ff2f332f")
    p.lamp(270, 60, 11, GREEN, "ship.afloat").lamp(320, 60, 11, GREEN, "abs(ship.throttle) > 0.05").lamp(1090, 60, 11, AMBER, "ship.aground || ship.shallow")
    p.screws((22, 22), (22, 633), (1130, 636), (600, 636), r=6)
    return p


def kilo_planes():
    """Depth control stand: shallow and deep depth gauges, trim, heel; ship depths are metres."""
    p = kilo_panel("kilo_planes")
    p.lit += [rect(6, 6, 920, 612, "#ff2c332e"), rect(12, 12, 908, 600, K_IN)]
    p.dial(212, 190, 118, 0, 60, -135, 135, 6, 4, labels(*range(0, 61, 10)), "ГЛУБИНА М", unit_at=.68, value="smooth(ship.depth, 0.2)", live_off=True, bands=[(40, 60, RED)], seconds=(("ship.depth_setting", "#ff58c070"),))
    p.dial(542, 190, 118, -30, 30, -120, 120, 6, 4, {-30: "30", -20: "20", -10: "10", 0: "0", 10: "10", 20: "20", 30: "30"}, "ДИФФЕРЕНТ", value="smooth(-vehicle.pitch, 0.2)", rest=0, live_off=True, usize=1.9, unit_at=.70)
    p.dial(782, 164, 80, -45, 45, -110, 110, 6, 2, {-45: "45", -30: "30", -15: "15", 0: "0", 15: "15", 30: "30", 45: "45"}, "КРЕН", value="smooth(vehicle.roll, 0.2)", rest=0, live_off=True)
    p.dial(1038, 185, 84, 0, 300, -130, 130, 6, 4, labels(0, 100, 200, 300), "М", value="smooth(ship.depth, 0.2)", live_off=True, bands=[(240, 300, RED)])
    p.lamp(1038, 345, 13, GREEN, "ship.power", check=False)
    p.toggle(1038, 450, True, r=16)
    p.glass(112, 372, 260, 142, [text(130, 400, "ГЛУБ", "#ff3a9a56", 3.0, "left"), text(356, 400, "{max(ship.depth, 0)|.1}", "#ff6df08c", 3.4, "right"),
                                 text(130, 443, "ЗАДАН", "#ff3a9a56", 3.0, "left"), text(356, 443, "{ship.depth_setting|.0}", "#fff0b040", 3.4, "right"),
                                 text(130, 486, "ПОД КИЛ", "#ff3a9a56", 3.0, "left"), keel(356, 486, ".1", "#ff6df08c", 3.4, "right")], color="#ff06130b")
    for r in range(2):
        for c in range(6):
            p.button(464 + 66 * c, 430 + 44 * r, 46, 30, face="#ff2f332f")
    p.lamp(50, 60, 11, AMBER, "ship.shallow").lamp(824, 60, 11, GREEN, "ship.depth > 2").lamp(874, 60, 11, RED, "ship.crush")
    p.screws((1128, 22), (1128, 633), (20, 636), (550, 636), r=6)
    return p


def kilo_status():
    """Hull diagram over the live system states."""
    p = Panel("kilo_status", 1900, 380, "#ff14191b")
    hull = "#ffa9ada4"
    pts = [(30, 118), (140, 74), (800, 68), (836, 14), (1170, 14), (1190, 68), (1760, 74), (1870, 118), (1760, 168), (140, 168), (30, 118)]
    p.lit += [line(*a, *b, 6, hull) for a, b in zip(pts, pts[1:])] + [line(x, 72, x, 168, 5, hull) for x in (330, 590, 860, 1200, 1470)]
    for i, x in enumerate((1600, 1335, 1030, 725, 460, 230)):
        p.lit.append(text(x, 122, str(i + 1), hull, 5))
    p.glow.append(when(ON, [systems(26, 196, 6, 300, 52, 9, 18, 3.0)]))
    return p


def ppi(name, w, h, colour="#ff041008"):
    """Contacts of the vehicle's own tactical picture; empty sea = empty scope."""
    p = Panel(name, w, h, None)
    p.glass(0, 0, w, h, [place(0, 0, {"type": "combinedassault:mfd_situation", "w": w, "h": h})], color=colour, power="ship.power")
    p.lit[0] = rect(0, 0, w, h, "#ff0a0c0d")
    return p


def conning(name, w, knots, c="#ff58c8f0", ink="#fff0f6f8", quiet="#ff8fa9b6", back="#ff071018", tail=None, power="ship.power"):
    """Conning display 200 high: heading, rudder, speed, ordered against actual, water under the keel."""
    p = Panel(name, w, 200, None)
    q = [rect(0, 0, w, 15, "#ff10313d"), text(8, 7.5, "{ship.order}", ink, .85, "left"), text(w - 8, 7.5, "{world.hour|02}:{world.minute|02}", ink, .85, "right")]
    q += [disc(78, 92, 62, "#ff0d1c26"), rose(78, 92, 62, ink, quiet, .85), poly([74.5, 26, 81.5, 26, 78, 34], "#ffffb347"), poly([78, 74, 84, 100, 78, 95, 72, 100], c),
          rect(56, 108, 44, 14, back), text(78, 115, "{%s|03}°" % HDG, ink, 1.15)]
    x = 208
    q += sweep(x, 82, 48, 0, knots, SPEED, c, 7) + scale(x, 82, 48, 0, knots, 10, quiet, .62) + [text(x, 80, "{ship.knots|.1}", ink, 1.7), text(x, 98, "KN", quiet, .7),
          turned(x, 82, f"-120 + 240 * clamp(ship.ordered_knots / {knots}, 0, 1)", poly([-3, -57, 3, -57, 0, -49], "#ffffb347"))]
    q += [angle(78, 164, "P", "S", ink, .72), rect(16, 172, 124, 8, "#ff13272f"), rect(77.6, 170, .8, 12, ink)]
    q += [rect(16 + 62 / 35 * d + 62 - .3, 181, .6, 4, quiet) for d in range(-30, 31, 10)]
    q += [when("ship.rudder >= 0", rect(78, 172, "62 * clamp(ship.rudder, 0, 1)", 8, GREEN), place("78 + 62 * clamp(ship.rudder, -1, 0)", 172, {"type": "rect", "w": "-62 * clamp(ship.rudder, -1, 0)", "h": 8, "color": RED}))]
    q += [text(156, 146, "THRUST", quiet, .62, "left"), text(260, 146, "{%s * 100}%%" % ORDER, ink, .72, "right")] + bars(156, 152, 104, 6, f"abs({ORDER})", f"{ORDER} < 0 ? $A : {c}".replace("$A", AMBER), "#ff13272f")
    q += [text(156, 167, "KEEL", quiet, .62, "left"), keel(260, 167, ".1", "ship.shallow || ship.aground ? #ffff7040 : " + ink, .72, "right", post=" m")]
    q += [text(156, 180, "FUEL", quiet, .62, "left"), text(260, 180, "{vehicle.fuel}%", ink, .72, "right")]
    q += tail(p, ink, quiet) if tail else []
    q.append(when("ship.aground || ship.shallow", [rect(16, 188, 244, 11, "#ffa01810"), when("ship.aground", text(138, 193.5, "AGROUND", ink, .8), text(138, 193.5, "SHALLOW WATER", ink, .8))]))
    p.glass(0, 0, w, 200, q, color=back, power=power)
    p.lit[0] = rect(0, 0, w, 200, "#ff0a0c0d")
    return p


def systems_tail(p, ink, quiet):
    return [text(280, 24, "SYSTEMS", quiet, .7, "left"), systems(280, 32, 2, 56, 13, 3, 18, .55)]


def meko_conning():
    return conning("meko_conning", 400, 30, tail=systems_tail)


def visby_conning():
    return conning("visby_conning", 400, 40, c="#ff5fe0b8", tail=systems_tail)


def ship_ppi():
    return ppi("ship_ppi", 120, 120)


def ship_ppi_wide():
    return ppi("ship_ppi_wide", 126, 102)


def ship_chart():
    return ppi("ship_chart", 126, 102, "#ff061a30")


def nimitz_steer():
    """Integrated bridge, touch-screen helm: heading and rudder."""
    p = Panel("nimitz_steer", 310, 190, None)
    c, d, w = "#ff52d88a", "#ff6fa6b4", "#fff0f6f8"
    q = [rect(8, 8, 294, 26, "#ff0d2a33"), text(20, 21, "HDG {%s|03}" % HDG, w, 1.6, "left"), text(290, 21, "{ship.knots|.1} KN", w, 1.6, "right"),
         disc(88, 112, 68, "#ff0a1a22"), rose(88, 112, 68, w, d, .95), poly([84, 41, 92, 41, 88, 50], "#ffffb347"), poly([88, 92, 96, 124, 88, 117, 80, 124], c)]
    q += scale(230, 112, 54, -35, 35, 35, d, .01, -105, 105) + [disc(230, 112, 54, "#ff7a2a22", 6, -105, 105), disc(230, 112, 54, "#ff256a3c", 6, 0, 105)]
    for v in range(-30, 31, 10):
        a = math.radians(v * 3)
        q += [line(230 + math.sin(a) * 47, 112 - math.cos(a) * 47, 230 + math.sin(a) * 55, 112 - math.cos(a) * 55, 1, w), text(230 + math.sin(a) * 38, 112 - math.cos(a) * 38, str(abs(v)), d, .8)]
    q += [turned(230, 112, f"3 * {RUDDER}", poly([-2.4, 6, 2.4, 6, .8, -44, -.8, -44], "#ffffc04a")), disc(230, 112, 6, "#ff22343a"),
          angle(230, 146, "L", "R", w, 1.0, fmt="|02"), keel(230, 168, ".0", "ship.shallow || ship.aground ? #ffff7040 : " + d, .9, pre="KEEL ", post=" M")]
    p.glass(0, 0, 310, 190, q, color="#ff06141c", power="ship.power")
    p.lit[0] = rect(0, 0, 310, 190, "#ff0a0c0d")
    return p


def nimitz_lee():
    """Lee helm: one order drives all four shafts."""
    p = Panel("nimitz_lee", 310, 190, None)
    c, d, w = "#ff52d88a", "#ff6fa6b4", "#fff0f6f8"
    q = [rect(8, 8, 294, 26, "#ff0d2a33"), text(155, 21, "{ship.order}", w, 1.6)]
    for i, n in enumerate(("1", "2", "3", "4")):
        x = 20 + 34 * i
        q += [rect(x, 44, 22, 112, "#ff10262c"), rect(x, 116, 22, .8, w), when(f"{ORDER} >= 0", place(x, f"116 - 72 * clamp({ORDER}, 0, 1)", {"type": "rect", "w": 22, "h": f"72 * clamp({ORDER}, 0, 1)", "color": c}),
              rect(x, 116, 22, f"40 * clamp(-{ORDER}, 0, 1)", AMBER)), text(x + 11, 168, n, d, 1.0)]
    q += sweep(230, 98, 46, 0, 35, SPEED, c, 7) + scale(230, 98, 46, 0, 35, 5, d, .7) + [turned(230, 98, "-120 + 240 * clamp(ship.ordered_knots / 35, 0, 1)", poly([-3, -55, 3, -55, 0, -47], "#ffffb347")),
          text(230, 96, "{ship.knots|.1}", w, 1.6), text(230, 114, "KN", d, .8), text(182, 156, "ORDERED", d, .8, "left"), text(290, 156, "{ship.ordered_knots|.1}", "#ffffb347", 1.0, "right"),
          text(182, 172, "REACTOR", d, .8, "left"), when(ON, text(290, 172, "ON LINE", w, .8, "right"), text(290, 172, "SHUT DOWN", AMBER, .8, "right"))]
    p.glass(0, 0, 310, 190, q, color="#ff06141c", power="ship.power")
    p.lit[0] = rect(0, 0, 310, 190, "#ff0a0c0d")
    return p


def nimitz_strip():
    p = Panel("nimitz_strip", 350, 60, None)
    g = "#ff58f088"
    p.glass(0, 0, 350, 60, [text(62, 14, "HEADING", "#ff2f8a50", 1.0), text(62, 38, "{%s|03}" % HDG, g, 3.4), text(175, 14, "KNOTS", "#ff2f8a50", 1.0), text(175, 38, "{ship.knots|.0}", g, 3.4),
                            text(288, 14, "RUDDER", "#ff2f8a50", 1.0), angle(288, 38, "L", "R", g, 3.0, "", "|02")], color="#ff04100a", power="ship.power")
    p.lit[0] = rect(0, 0, 350, 60, "#ff0a0c0d")
    return p


def osa_helm():
    """1960s analogue stand: three M503 diesels, three shafts; dial set follows the machinery, arrangement approximate."""
    p = Panel("osa_helm", 860, 300, "#ff6d7a78", ink="#fff0eee4", quiet="#ffb4b2a6", rim="#ff2c302d", face="#ff0c0d0d")
    for i in range(3):
        p.dial(82 + 124 * i, 84, 54, 0, 25, -130, 130, 5, 4, labels(0, 5, 10, 15, 20, 25), "ОБ/МИН\nx100", value=rpm(7, 22), bands=[(22, 25, RED)], size=1.3, usize=.75)
        p.dial(82 + 124 * i, 212, 40, 0, 120, -110, 110, 6, 1, labels(0, 60, 120), "°C", value="78", bands=[(100, 120, RED)], size=1.1, usize=.9)
    compass(p, 484, 98, 78, ("С", "В", "Ю", "З"), rim="#ff2c302d")
    rudder(p, 666, 92, 66, "РУЛЬ", "Л", "П")
    p.dial(796, 84, 50, 0, 40, -130, 130, 4, 4, labels(0, 10, 20, 30, 40), "УЗЛЫ", unit_at=.64, value=SPEED, live_off=True, size=1.4)
    orders = (("ПОЛН", "> 0.875", "#ff3f9a50"), ("СРЕД", "> 0.375", "#ff3f9a50"), ("МАЛ", "> 0.05", "#ff3f9a50"), ("СТОП", None, AMBER), ("НАЗАД", "< -0.05", RED))
    done = "false"
    for i, (n, test, colour) in enumerate(orders):
        hit = f"{ORDER} {test}" if test else f"abs({ORDER}) <= 0.05"
        p.cell(596 + 48 * i, 178, 42, 22, n, colour, hit if not test or "<" in test else f"{hit} && !({done})", check=False, scale=1.0)
        done = hit if test and ">" in test else done
    p.dial(630, 252, 36, 0, 1, -100, 100, 4, 1, {0: "0", .5: "1/2", 1: "П"}, "ТОПЛ", value=f"smooth({FUEL}, 0.4)", live_off=True, bands=[(0, .15, RED)], size=1.0, usize=.9)
    p.dial(722, 252, 36, 0, 30, -100, 100, 3, 1, labels(0, 10, 20, 30), "В", value=VOLTS, rest=24.2, size=1.0, usize=1.0)
    p.lamp(796, 236, 9, AMBER, "ship.shallow || ship.aground").lamp(830, 236, 9, GREEN, "vehicle.light_nav").lamp(796, 272, 9, RED, "vehicle.hull < 0.5").lamp(830, 272, 9, GREEN, "true")
    for x in range(5):
        p.toggle(406 + 34 * x, 244, x != 3, r=7)
    p.screws((14, 14), (846, 14), (14, 286), (846, 286), r=5)
    return p


def narcosub_helm():
    """Plywood dash: steering compass, one marine diesel's gauges, a chart plotter; items after press photographs, arrangement approximate."""
    p = Panel("narcosub_helm", 700, 260, "#ff7a6848", ink="#fff0eee4", quiet="#ffb4b2a6", rim="#ffb8bab6", face="#ff0c0d0e")
    p.lit += [rect(0, y, 700, .8, "#ff66563a") for y in (31, 74, 121, 158, 203, 236)]
    compass(p, 96, 100, 74, rim="#ff1c1e20")
    p.dial(238, 78, 54, 0, 30, -125, 125, 6, 4, labels(0, 10, 20, 30), "RPM\nx100", value=rpm(7, 24), size=1.5, usize=1.0, bands=[(26, 30, RED)])
    s = dict(major=4, minor=1, size=1.05, usize=.85, num=.54, unit_at=.42)
    p.dial(200, 194, 34, 0, 100, -100, 100, labels=labels(0, 50, 100), unit="PSI", value="55", bands=[(0, 15, RED)], **s)
    p.dial(276, 194, 34, 40, 120, -100, 100, labels=labels(40, 80, 120), unit="°C", value="82", bands=[(100, 120, RED)], **s)
    p.dial(340, 58, 34, 10, 16, -100, 100, labels=labels(10, 13, 16), unit="VOLT", value="13.9", rest=12.6, **s)
    p.dial(340, 136, 34, 0, 1, -100, 100, labels={0: "E", .5: "1/2", 1: "F"}, unit="FUEL", value=f"smooth({FUEL}, 0.4)", live_off=True, bands=[(0, .15, RED)], **s)
    w, d, g = "#fff0f6f8", "#ff7fb0c8", "#ffffc04a"
    p.lit += [rect(392, 14, 292, 206, "#ff1a1c1e")]
    p.glass(402, 24, 214, 184, [rect(402, 24, 214, 16, "#ff14506e"), text(410, 32, "{world.hour|02}:{world.minute|02}", w, 1.1, "left"), text(608, 32, "GPS", w, 1.0, "right"),
                                place(402, 40, {"type": "combinedassault:mfd_situation", "w": 150, "h": 164}),
                                text(560, 56, "SOG", d, 1.0, "left"), text(610, 74, "{ship.knots|.1}", g, 1.8, "right"), text(560, 96, "COG", d, 1.0, "left"), text(610, 114, "{%s|03}°" % HDG, g, 1.8, "right"),
                                text(560, 136, "DEPTH", d, 1.0, "left"), text(610, 154, "{max(ship.depth, 0)|.1}", g, 1.6, "right"), text(560, 174, "KEEL", d, 1.0, "left"),
                                keel(610, 192, ".1", "ship.shallow || ship.aground ? #ffff7040 : " + g, 1.6, "right")], color="#ff06202e", power="ship.power")
    for i in range(5):
        p.button(650, 42 + 34 * i, 40, 20, face="#ff3a3d40")
    p.lamp(350, 206, 8, GREEN, "true").lamp(376, 206, 8, RED, "vehicle.hull < 0.5 || vehicle.fuel < 15")
    for i in range(5):
        p.toggle(420 + 44 * i, 241, i not in (1, 4), r=6)
    p.screws((12, 12), (688, 12), (12, 248), (688, 248), r=4)
    return p


ALL = [kilo_helm, kilo_planes, kilo_status, ship_ppi, ship_ppi_wide, ship_chart, nimitz_steer, nimitz_lee, nimitz_strip, meko_conning, visby_conning, osa_helm, narcosub_helm]

if __name__ == "__main__":
    for f in ALL:
        if len(sys.argv) < 2 or f.__name__ in sys.argv[1:]:
            f().write()

#!/usr/bin/env python3
"""Cockpit gaps beside the helis/ and jets/ kits (kit.py) -> wf_ui/layouts.   python3 tools/internal/gauges/aircraft.py [name..]"""
import math
import sys

from kit import ON, Panel, disc, line, place, rect, text, turned, when
from panels import AMBER, GREEN, RED, labels
from ships import compass

SELF = {"type": "combinedassault:mfd_situation"}


def glass(name, w, h, items, back, power=ON):
    p = Panel(name, w, h, None)
    p.glass(0, 0, w, h, items, color=back, power=power)
    p.lit[0] = rect(0, 0, w, h, "#ff0a0c0d")
    return p


def mi24_map():
    """Moving map beside the pilot's dials: contacts and heading only, no chart sheet."""
    return glass("mi24_map", 207, 153, [rect(0, 0, 207, 153, "#ff0c1a14"), place(27, 0, {**SELF, "w": 153, "h": 153})], "#ff0c1a14")


def mi24_operator():
    """Operator's flight instruments: airspeed, barometric altitude, heading, clock; arrangement approximate."""
    p = Panel("mi24_operator", 380, 150, "#ff2d5a66", rim="#ff1a1c1e", face="#ff0c0d0e", ink="#fff0eee4")
    p.dial(54, 74, 40, 0, 400, -140, 140, 8, 1, labels(0, 100, 200, 300, 400), "км/ч", value="smooth(mfd.ias, 0.2)", live_off=True, size=1.0, usize=1.0, unit_at=.40)
    p.lit += [disc(145, 74, 42.4, p.rim), disc(145, 74, 40, p.face)]
    for q, ink in ((p.on, p.ink), (p.off, "#ffb4b2a6")):
        for k in range(50):
            a = math.radians(7.2 * k)
            q.append(line(145 + math.sin(a) * (31 if k % 5 == 0 else 34), 74 - math.cos(a) * (31 if k % 5 == 0 else 34), 145 + math.sin(a) * 37, 74 - math.cos(a) * 37, 1.2 if k % 5 == 0 else .7, ink))
        q += [text(145 + math.sin(math.radians(36 * k)) * 24.5, 74 - math.cos(math.radians(36 * k)) * 24.5, str(k), ink, 1.0) for k in range(10)]
        q += [text(145, 88, "м", ink, .9)]
        q += [turned(145, 74, f"vehicle.altitude * {f}", {"type": "poly", "points": [-b, 6, b, 6, .5, -t, -.5, -t], "color": ink}) for f, b, t in ((.036, 2.6, 18), (.36, 1.5, 32))]
        q.append(disc(145, 74, 4, "#ff2b2b2b"))
    compass(p, 236, 74, 40, ("С", "В", "Ю", "З"), rim="#ff1a1c1e", hdg="mfd.heading")
    p.dial(327, 74, 40, 0, 12, 0, 360, 12, 4, {3: "3", 6: "6", 9: "9", 12: "12"}, None, value="(world.hour % 12) + world.minute / 60", live_off=True, tip=.50, width=.06, size=1.0, num=.62)
    for q in (p.on, p.off):
        q.insert(-1, turned(327, 74, "world.minute * 6", {"type": "poly", "points": [-1.4, 7, 1.4, 7, .5, -32, -.5, -32], "color": "#fff0ece0"}))
    p.lamp(14, 134, 4, RED, "vehicle.missile_incoming", check=True).lamp(30, 134, 4, AMBER, "vehicle.fuel < 15").lamp(46, 134, 4, RED, "vehicle.hull < 0.5")
    p.screws((8, 8), (372, 8), (372, 142), r=3)
    return p


def ah64d_cpg_ufd():
    g, y = "#ff62f07c", "#ffffd24a"
    row = lambda i, n, t, c=g: [text(6, 9 + 11.5 * i, n, g, .85, "left"), text(108, 9 + 11.5 * i, t, c, .85, "right")]
    caution = when("vehicle.hull < 0.5", text(57, 44, "HULL DAMAGE", y, .9), when("vehicle.fuel < 15", text(57, 44, "FUEL LOW", y, .9)))
    return glass("ah64d_cpg_ufd", 114, 61, row(0, "FUEL", "{vehicle.fuel}%") + row(1, "HDG", "{mfd.heading|03}") + [caution, text(108, 55, "{mfd.time}", g, .85, "right"), text(6, 55, "{vehicle.altitude} M", g, .85, "left")], "#ff06180a")


def ah64d_keyboard():
    """Keyboard unit scratchpad: nothing typed, cursor only."""
    return glass("ah64d_keyboard", 98, 42, [when("blink(1)", rect(8, 27, 8, 2.4, "#ff58f078"))], "#ff06200a")


def mv22_strip():
    b = "#ff8fc0ff"
    return glass("mv22_strip", 160, 31, [text(10, 16, "{mfd.heading|03}", b, 1.7, "left"), text(98, 16, "{mfd.ias}", b, 1.7, "right"), text(152, 16, "{vehicle.altitude}", b, 1.7, "right")], "#ff060c24")


def mv22_cdu():
    """Control display unit, progress page."""
    b, g, d = "#ffdfe8ff", "#ff62e08c", "#ff7f98c8"
    rows = (("HDG", "{mfd.heading|03}°"), ("GS", "{vehicle.ground_speed} km/h"), ("ALT", "{vehicle.altitude} m"), ("AGL", "{mfd.agl} m"), ("FUEL", "{vehicle.fuel}%"))
    items = [rect(4, 5, 106, 13, "#ff16244e"), text(57, 11.5, "PROGRESS", b, .95), text(107, 121, "{mfd.time}", d, .95, "right")]
    for i, (n, t) in enumerate(rows):
        items += [text(8, 29 + 18 * i, n, d, .95, "left"), text(107, 29 + 18 * i, t, g, 1.1, "right")]
    return glass("mv22_cdu", 114, 129, items, "#ff060c24")


def w3_cluster():
    """Hydraulics, gearbox oil temperature, fuel."""
    p = Panel("w3_cluster", 146, 154, "#ff202020", rim="#ff4a4a4a", face="#ff0a0b0b")
    s = dict(major=4, minor=1, size=.95, usize=.8, num=.55, unit_at=.42)
    p.dial(37, 38, 31, 0, 120, -120, 120, labels=labels(0, 60, 120), unit="kG/cm²", value="90", bands=[(80, 100, GREEN)], **s)
    p.dial(109, 38, 31, 0, 120, -120, 120, labels=labels(0, 60, 120), unit="kG/cm²", value="90", bands=[(80, 100, GREEN)], **s)
    p.dial(37, 116, 31, 0, 120, -120, 120, labels=labels(0, 60, 120), unit="°C", value="72", bands=[(100, 120, RED)], **s)
    p.dial(109, 116, 31, 0, 100, -120, 120, labels=labels(0, 50, 100), unit="FUEL %", value="smooth(vehicle.fuel, 0.4)", bands=[(0, 12, RED)], live_off=True, **s)
    return p


ALL = [mi24_map, mi24_operator, ah64d_cpg_ufd, ah64d_keyboard, mv22_strip, mv22_cdu, w3_cluster]

if __name__ == "__main__":
    for f in ALL:
        if len(sys.argv) < 2 or f.__name__ in sys.argv[1:]:
            f().write()

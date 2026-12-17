#!/usr/bin/env python3
"""The C-5 flight deck's working parts.

`apply(model)` (called by exterior_c5.py) lifts the levers, rudder pedals and tiller out of the baked interior into
nodes of their own, adds a gear handle, and lays a `screen_<id>` quad over each of the three instrument plates.
Run on its own, this writes the three screens' wf_ui layouts.
"""
import json
import math
import os

import numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
LAYOUTS = os.path.join(ROOT, "src/main/resources/assets/combinedassault/wf_ui/layouts")

# the instrument plates as interior_c5.py builds them: y and z of the lower and upper edge
LOW_Y, TOP_Y, LOW_Z, TOP_Z = 7.365, 7.745, 3.345, 3.305
# id: corners as (x, low?), the x that sits at u = 0, width, depth in front of the painted plate, layout size
PLATES = {
    "pilot": ([(0.40, 1), (1.52, 1), (1.16, 0), (0.40, 0)], 1.52, 1.12, 0.004, (448, 153)),
    "centre": ([(-0.40, 1), (0.40, 1), (0.40, 0), (-0.40, 0)], 0.40, 0.80, 0.016, (320, 153)),
    "copilot": ([(-1.52, 1), (-0.40, 1), (-0.40, 0), (-1.16, 0)], -0.40, 1.12, 0.004, (448, 153)),
}

# the other live surfaces: (layout size, [quads as corners top-left, top-right, bottom-right, bottom-left, u0, u1])
def _flat(x0, x1, y, z_top, z_bottom):
    """A level face read from above, facing forward: port (+x) to the left, the far edge at the top."""
    return [(x1, y, z_top), (x0, y, z_top), (x0, y, z_bottom), (x1, y, z_bottom)]


def _overhead():
    """The overhead box's underside (interior_c5.py: pitched 24 degrees); read looking up, the aft edge at the top."""
    c, s = math.cos(math.radians(24)), math.sin(math.radians(24))
    at = lambda x, z, y=-0.069: (x, 8.567 + y * c - z * s, 2.55 + y * s + z * c)
    return [at(0.31, -0.38), at(-0.31, -0.38), at(-0.31, 0.38), at(0.31, 0.38)]


def _autopilot(x):
    return [(x + 0.17, 7.815, 3.291), (x - 0.17, 7.815, 3.291), (x - 0.17, 7.759, 3.291), (x + 0.17, 7.759, 3.291)]


SURFACES = {
    "overhead": ((124, 152), [(_overhead(), 0.0, 1.0)]),
    "pedestal": ((112, 260), [(_flat(-0.28, 0.28, 7.399, 2.76, 1.46), 0.0, 1.0)]),
    "consoles": ((136, 280), [(_flat(1.49, 1.83, 7.454, 2.75, 1.35), 0.0, 0.5),
                              (_flat(-1.83, -1.49, 7.454, 2.75, 1.35), 0.5, 1.0)]),
    "autopilot": ((170, 28), [(_autopilot(0.62), 0.0, 1.0), (_autopilot(-0.62), 0.0, 1.0)]),
}


# ---------------------------------------------------------------- model

def read_mesh(model, name):
    """[(material, {attribute: per-corner array})] of a node's mesh, de-indexed."""
    out = []
    for prim in model.doc["meshes"][model.node(name)["mesh"]]["primitives"]:
        idx = model.acc(prim["indices"]).ravel().astype(int) if "indices" in prim else None
        attrs = {}
        for key, acc in prim["attributes"].items():
            data = model.acc(acc).astype(float)
            attrs[key] = data if idx is None else data[idx]
        out.append((prim["material"], attrs))
    return out


def primitive(model, attrs, material):
    kinds = {2: "VEC2", 3: "VEC3"}
    acc = {k: model.add(a, kinds[a.shape[1]], 34962, k == "POSITION") for k, a in attrs.items()}
    return {"attributes": acc, "material": material, "indices": model.counting(len(attrs["POSITION"]))}


def add_node(model, parent, name, pivot, prims):
    model.doc["meshes"].append({"name": name, "primitives": prims})
    model.child(parent, name, mesh=len(model.doc["meshes"]) - 1, translation=[float(c) for c in pivot])


def apply(model):
    ids = {n["name"]: i for i, n in enumerate(model.doc["nodes"])}
    worlds = model.worlds()
    assert np.allclose(worlds[ids["interior"]], np.eye(4), atol=1e-5), "interior is not at the model origin"
    parent = next(n["name"] for n in model.doc["nodes"] if ids["interior"] in n.get("children", []))

    (material, attrs), = read_mesh(model, "interior")
    corners = attrs["POSITION"].reshape(-1, 3, 3)
    free = np.ones(len(corners), bool)

    def lift(*boxes):
        """Corner indices of the triangles wholly inside any box ((x0, x1), (y0, y1), (z0, z1))."""
        hit = np.zeros(len(corners), bool)
        for box in boxes:
            lo, hi = np.array(box, float).T
            hit |= ((corners >= lo) & (corners <= hi)).all(axis=(1, 2))
        hit &= free
        free[hit] = False
        return (np.flatnonzero(hit)[:, None] * 3 + np.arange(3)).ravel()

    def part(name, pivot, at, expect):
        assert len(at) // 3 >= expect, "%s: %d triangles" % (name, len(at) // 3)
        cut = {k: a[at] for k, a in attrs.items()}
        cut["POSITION"] = cut["POSITION"] - pivot
        add_node(model, parent, name, pivot, [primitive(model, cut, material)])

    # four throttles on the drum's axis
    part("throttles", np.array((0.0, 7.36, 3.02)),
         lift(*[((x - 0.026, x + 0.034), (7.44, 7.64), (2.83, 3.012)) for x in (-0.135, -0.075, 0.045, 0.105)]), 80)
    levers = {}
    for name, s in (("lever_spoiler", 1), ("lever_flaps", -1)):
        levers[name] = lift(((s * 0.215 - 0.032, s * 0.215 + 0.032), (7.44, 7.60), (2.82, 3.012)))
        part(name, np.array((s * 0.215, 7.36, 3.02)), levers[name], 16)
    # a crew's left pedal is the one to port (+x); both seats' move together
    for name, dx in (("pedals_left", 0.17), ("pedals_right", -0.17)):
        boxes = [((s * 0.6 + dx - 0.09, s * 0.6 + dx + 0.09), (7.02, 7.34), (3.09, 3.27)) for s in (1, -1)]
        part(name, np.array((0.0, 7.04, 3.23)), lift(*boxes), 30)
    part("tiller", np.array((1.63, 7.60, 2.66)), lift(((1.52, 1.74), (7.575, 7.625), (2.55, 2.77))), 60)

    # fire handles, one an engine, port outer first
    for unit, x in enumerate((0.24, 0.08, -0.08, -0.24), 1):
        part("fire_handle_%d" % unit, np.array((x, 7.80, 3.30)),
             lift(((x - 0.03, x + 0.03), (7.77, 7.83), (3.235, 3.301))), 12)

    keep = np.repeat(free, 3)
    mesh = model.doc["meshes"][model.node("interior")["mesh"]]
    mesh["primitives"] = [primitive(model, {k: a[keep] for k, a in attrs.items()}, material)]

    # gear handle: a stalk and a wheel knob, coloured from the white lever's texels
    white = attrs["TEXCOORD_0"][levers["lever_spoiler"]][-3:].mean(axis=0)
    dark = attrs["TEXCOORD_0"][levers["lever_spoiler"]][:3].mean(axis=0)
    pos, nrm, uv = [], [], []

    def cube(centre, size, texel):
        for axis in range(3):
            for sign in (-1, 1):
                n = np.zeros(3)
                n[axis] = sign
                a, b = (axis + 1) % 3, (axis + 2) % 3
                quad = []
                for i, j in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                    p = np.array(centre, float)
                    p[axis] += sign * size[axis] / 2
                    p[a] += i * size[a] / 2
                    p[b] += j * size[b] / 2
                    quad.append(p)
                if sign < 0:
                    quad.reverse()
                for k in (0, 1, 2, 0, 2, 3):
                    pos.append(quad[k])
                    nrm.append(n)
                    uv.append(texel)

    cube((0, 0, -0.032), (0.014, 0.014, 0.064), dark)
    cube((0, 0, -0.072), (0.022, 0.052, 0.022), white)
    add_node(model, parent, "gear_handle", np.array((-0.365, 7.428, 3.322)), [primitive(
        model, {"POSITION": np.array(pos), "NORMAL": np.array(nrm), "TEXCOORD_0": np.array(uv)}, material)])

    def screen(key, positions, st, facing):
        name = "screen_" + key
        model.doc["materials"].append({"name": name, "doubleSided": True, "extras": {"textureSlot": name},
                                       "pbrMetallicRoughness": {"baseColorFactor": [0.8, 0.8, 0.8, 1],
                                                                "metallicFactor": 0, "roughnessFactor": 0.5}})
        add_node(model, parent, name, np.zeros(3), [primitive(
            model, {"POSITION": np.array(positions), "NORMAL": np.array(facing), "TEXCOORD_0": np.array(st)},
            len(model.doc["materials"]) - 1)])

    for key, (_, quads) in SURFACES.items():
        positions, st, facing = [], [], []
        for corner, u0, u1 in quads:
            corner = [np.array(c, float) for c in corner]
            normal = np.cross(corner[1] - corner[0], corner[0] - corner[3])
            normal /= np.linalg.norm(normal)
            uv = ((u0, 0), (u1, 0), (u1, 1), (u0, 1))
            for k in (0, 2, 1, 0, 3, 2):
                positions.append(corner[k])
                st.append(uv[k])
                facing.append(normal)
        screen(key, positions, st, facing)

    lean = lambda y: LOW_Z + (TOP_Z - LOW_Z) * (y - LOW_Y) / (TOP_Y - LOW_Y)
    normal = np.array((0.0, TOP_Z - LOW_Z, -(TOP_Y - LOW_Y)))
    normal /= np.linalg.norm(normal)
    for key, (outline, left, width, proud, _) in PLATES.items():
        pts = [np.array((x, LOW_Y if low else TOP_Y, lean(LOW_Y if low else TOP_Y) - proud)) for x, low in outline]
        fan = [pts[k] for k in (0, 1, 2, 0, 2, 3)]
        st = [((left - p[0]) / width, (TOP_Y - p[1]) / (TOP_Y - LOW_Y)) for p in fan]
        screen(key, fan, st, np.tile(normal, (6, 1)))


# ---------------------------------------------------------------- layouts

FACE, RIM = "#ff0f1012", "#ff23262a"
# screens ignore the world's light: the plate is repainted dark after dusk so that only the instruments glow
PLATE = "mfd.clock > 6 && mfd.clock < 18.5 ? #ff6d8a9c : #ff141b21"
INK, DIM, NEEDLE, AMBER = "#ffe8e6da", "#ff9d9b91", "#ffffffff", "#fff0b428"


def place(x, y, child, centre=True):
    out = {"type": "place", "x": x, "y": y, "child": child}
    if centre:
        out["pivot"] = "center"
    return out


def text(x, y, s, scale=0.6, color=INK):
    return place(x, y, {"type": "text", "text": s, "color": color, "scale": scale})


def box(x, y, w, h, color):
    return place(x, y, {"type": "rect", "w": w, "h": h, "color": color}, False)


def ring(x, y, r, thickness, color, start=-90, sweep=360):
    return {"type": "arc", "cx": x, "cy": y, "radius": r, "thickness": thickness, "start": round(start, 2),
            "sweep": round(sweep, 2), "color": color}


def spoke(x, y, deg, r0, r1, width, color):
    a = math.radians(deg)
    return {"type": "line", "x0": round(x + math.sin(a) * r0, 2), "y0": round(y - math.cos(a) * r0, 2),
            "x1": round(x + math.sin(a) * r1, 2), "y1": round(y - math.cos(a) * r1, 2), "width": width, "color": color}


def needle(x, y, angle, length, half, color=NEEDLE):
    return place(x, y, {"type": "transform", "rotate": angle, "child": {
        "type": "poly", "points": [-half, length * 0.24, half, length * 0.24, half * 0.3, -length, -half * 0.3, -length],
        "color": color}}, False)


def bezel(x, y, r):
    return [ring(x, y, r + 2.5, 0, RIM), ring(x, y, r, 0, FACE)]


def gauge(x, y, r, label, value, readout=None, bands=(), numbers=(), start=-135, sweep=270):
    """A round dial; `value` is an expression over 0..1 of the scale."""
    out = bezel(x, y, r)
    for a, b, colour in bands:
        out.append(ring(x, y, r - 1, r * 0.12, colour, start + sweep * a - 90, sweep * (b - a)))
    for k in range(11):
        major = k % 5 == 0
        out.append(spoke(x, y, start + sweep * k / 10, r * (0.72 if major else 0.82), r * 0.94,
                         1.0 if major else 0.6, INK if major else DIM))
    for k, s in enumerate(numbers):
        a = math.radians(start + sweep * k / (len(numbers) - 1))
        out.append(text(round(x + math.sin(a) * r * 0.55, 2), round(y - math.cos(a) * r * 0.55, 2), s, r / 62))
    out.append(text(x, y - r * 0.3, label, r / 58, DIM))
    if readout:
        out.append(box(x - r * 0.42, y + r * 0.3, r * 0.84, r * 0.34, "#ff000000"))
        out.append(text(x, y + r * 0.47, readout, r / 52))
    angle = "%g + %g * clamp(smooth(%s, 0.15), 0, 1)" % (start, sweep, value)
    out.append(needle(x, y, angle, r * 0.86, max(r * 0.055, 0.9)))
    out.append(ring(x, y, r * 0.1, 0, "#ff55585c"))
    return out


def altimeter(x, y, r):
    out = bezel(x, y, r)
    for k in range(50):
        out.append(spoke(x, y, k * 7.2, r * (0.78 if k % 5 == 0 else 0.87), r * 0.95, 0.9 if k % 5 == 0 else 0.5, INK))
    for k in range(10):
        a = math.radians(36 * k)
        out.append(text(round(x + math.sin(a) * r * 0.62, 2), round(y - math.cos(a) * r * 0.62, 2), str(k), r / 58))
    out.append(text(x, y - r * 0.28, "ALT", r / 60, DIM))
    out.append(box(x - r * 0.4, y + r * 0.16, r * 0.8, r * 0.3, "#ff000000"))
    out.append(text(x, y + r * 0.31, "{vehicle.altitude - 63|.0}", r / 55))
    out.append(needle(x, y, "smooth(vehicle.altitude - 63, 0.15) * 0.036", r * 0.55, r * 0.08))
    out.append(needle(x, y, "smooth(vehicle.altitude - 63, 0.15) * 0.36", r * 0.88, r * 0.045))
    out.append(ring(x, y, r * 0.09, 0, "#ff55585c"))
    return out


def attitude(x, y, r):
    side = r * 2
    return [ring(x, y, r + 5, 0, RIM), place(x - r, y - r, {"type": "combinedassault:mfd_adi", "w": side, "h": side}, False),
            ring(x, y, r * 1.42, r * 0.42, RIM)]


def compass(x, y, r):
    card = []
    for k in range(36):
        card.append(spoke(0, 0, k * 10, r * (0.8 if k % 3 == 0 else 0.88), r * 0.96, 0.8 if k % 3 == 0 else 0.45, INK))
    for k, s in enumerate(("N", "3", "6", "E", "12", "15", "S", "21", "24", "W", "30", "33")):
        a = math.radians(30 * k)
        card.append(text(round(math.sin(a) * r * 0.63, 2), round(-math.cos(a) * r * 0.63, 2), s, r / 52))
    return bezel(x, y, r) + [
        place(x, y, {"type": "transform", "rotate": "-mfd.heading", "child": {"type": "stack", "children": card}}, False),
        {"type": "poly", "points": [x, y - r * 0.98, x - 3.5, y - r - 4, x + 3.5, y - r - 4], "color": AMBER},
        spoke(x, y, 0, -r * 0.3, r * 0.4, 1.4, AMBER), spoke(x, y, 90, -r * 0.24, r * 0.24, 1.4, AMBER),
        box(x - 13, y + r * 0.2, 26, 10, "#ff000000"), text(x, y + r * 0.2 + 5, "{mfd.heading|.0}", 0.65)]


def lamp(x, y, w, label, condition, colour):
    face = lambda back, ink: {"type": "stack", "children": [box(x, y, w, 11, back), text(x + w / 2, y + 5.5, label, 0.55, ink)]}
    return [box(x - 1, y - 1, w + 2, 13, RIM),
            {"type": "when", "if": condition, "then": face(colour, "#ff101010"), "else": face("#ff17191c", "#ff55585c")}]


def pilot_panel(mirror):
    """A pilot's cluster; the copilot's is the same instruments laid from the other side."""
    X = (lambda x: 448 - x) if mirror else (lambda x: x)
    out = []
    out += attitude(X(356), 43, 30)
    out += compass(X(356), 115, 29)
    out += gauge(X(285), 43, 27, "IAS", "mfd.ias / 800", "{mfd.ias|.0}",
                 bands=[(0.2, 0.62, "#ff46964a"), (0.62, 0.8, "#ffceaa2c"), (0.8, 1, "#ffba2e22")],
                 numbers=("0", "2", "4", "6", "8"))
    out += altimeter(X(421), 43, 27)
    out += gauge(X(285), 113, 27, "RAD ALT", "mfd.agl / 200", "{mfd.agl|.0}", numbers=("0", "50", "100", "150", "200"))
    # vertical speed: zero at nine o'clock
    out += gauge(X(421), 113, 27, "V/S", "0.5 + vehicle.vspeed / 40", "{vehicle.vspeed|.0}",
                 numbers=("20", "10", "0", "10", "20"), start=-240, sweep=300)
    out += gauge(X(220), 43, 23, "AOA", "(mfd.aoa + 10) / 40", "{mfd.aoa|.0}",
                 bands=[(0.65, 0.8, "#ffceaa2c"), (0.8, 1, "#ffba2e22")])
    clock = bezel(X(218), 108, 21)
    for k in range(12):
        clock.append(spoke(X(218), 108, k * 30, 15, 19, 0.9 if k % 3 == 0 else 0.5, INK))
    clock += [needle(X(218), 108, "mfd.clock * 30", 11, 1.8), needle(X(218), 108, "mfd.clock * 360", 17, 1.1),
              ring(X(218), 108, 2, 0, "#ff55585c")]
    out += clock
    lamps = [("MASTER", "vehicle.missile_incoming || vehicle.being_locked || !vehicle.engine", "#ffff4a30"),
             ("MSL", "vehicle.missile_incoming", "#ffff4a30"), ("LOCK", "vehicle.being_locked", AMBER)]
    for i, (label, condition, colour) in enumerate(lamps):
        out += lamp(X(161) - 17, 92 + i * 17, 34, label, condition, colour)
    out.append(box(X(161) - 21, 140, 42, 10, FACE))
    out.append(text(X(161), 145, "{mfd.time}", 0.6))
    return out


def centre_panel():
    out = []
    power = "(vehicle.engine ? 0.22 + 0.0078 * vehicle.power : 0)"
    for i in range(4):
        out += gauge(24 + i * 40, 25, 17, "N1 %d" % (i + 1), power,
                     bands=[(0.22, 0.8, "#ff46964a"), (0.93, 1, "#ffba2e22")])
        heat = "(vehicle.engine ? 0.3 + 0.0058 * vehicle.power : 0)"
        out += gauge(24 + i * 40, 66, 17, "EGT %d" % (i + 1), heat,
                     bands=[(0.3, 0.85, "#ff46964a"), (0.85, 1, "#ffba2e22")])
    out += gauge(27, 110, 22, "FUEL", "vehicle.fuel / 100", "{vehicle.fuel|.0}",
                 bands=[(0, 0.15, "#ffba2e22")], numbers=("E", "", "F"), start=-100, sweep=200)
    out += gauge(78, 110, 22, "FLAPS", "fixed_wing.flaps", None, numbers=("UP", "", "DN"), start=-60, sweep=200)
    out += gauge(129, 110, 22, "THR", "vehicle.power / 100", "{vehicle.power|.0}")
    # the handle's slot, to starboard of the lamps
    out.append(box(299, 113, 15, 36, FACE))
    out.append(text(306, 107, "GEAR", 0.55))
    out.append(box(176, 4, 98, 98, RIM))
    out.append(place(178, 6, {"type": "combinedassault:mfd_situation", "w": 94, "h": 94}, False))
    out.append(box(278, 4, 38, 98, FACE))
    out.append(text(297, 9, "SYS", 0.55, DIM))
    out.append(place(280, 15, {"type": "repeat", "items": "vehicle.systems", "columns": 1, "gap": 1, "max": 9, "child": {
        "type": "box", "min_width": 34, "min_height": 8, "align": "center", "border_width": 0,
        "background": "system.state == 0 ? #ff0c2a12 : system.state == 1 ? #ff6a5a10 : system.state == 2 ? #ff8a4a10 : #ffa01810",
        "child": {"type": "text", "text": "{system.label}", "color": "#ffffffff", "scale": 0.45}}}, False))
    rows = [[("GEAR DN", "!fixed_wing.gear_up", "#ff52e070"), ("GEAR UP", "fixed_wing.gear_up", AMBER),
             ("FLAPS", "fixed_wing.flaps > 0.01", "#ff52e070"), ("SPOILER", "fixed_wing.airbrake", AMBER)],
            [("BRAKE", "fixed_wing.brake", AMBER), ("ENG OFF", "!vehicle.engine", "#ffff4a30"),
             ("FUEL LO", "vehicle.fuel < 15", "#ffff4a30"), ("LIGHTS", "vehicle.light_nav || vehicle.light_head", "#ff5c96ff")]]
    for j, row in enumerate(rows):
        for i, (label, condition, colour) in enumerate(row):
            out += lamp(154 + i * 36, 112 + j * 17, 33, label, condition, colour)
    return out


DARK = "mfd.clock > 6 && mfd.clock < 18.5 ? #ff2e3238 : #ff0c0e11"


def toggle(x, y, label, condition):
    """A guarded switch in a slot: the lever up and its lamp lit while `condition` holds."""
    def state(lever_y, lamp):
        return {"type": "stack", "children": [box(x + 7, lever_y, 12, 7, "#ffd8d8d0"), box(x + 10, y - 1, 6, 3, lamp)]}
    return [box(x + 8, y + 3, 10, 18, FACE), box(x + 11, y + 5, 4, 14, "#ff55585c"),
            {"type": "when", "if": condition, "then": state(y + 4, "#ff52e070"), "else": state(y + 13, "#ff303438")},
            text(x + 13, y + 26, label, 0.55)]


def meter(x, y, w, label, value, fill="#ff52e070"):
    return [text(x + w / 2, y, label, 0.55, DIM), place(x, y + 6, {
        "type": "bar", "w": w, "h": 6, "value": value, "fill": fill, "back": FACE}, False)]


def readout(x, y, w, label, template, scale=0.75):
    return [text(x + w / 2, y, label, 0.55, DIM), box(x, y + 6, w, 13, FACE),
            text(x + w / 2, y + 12.5, template, scale, "#ff7cf08c")]


def overhead_panel():
    out = []
    rows = [[("ENG %d" % (i + 1), "vehicle.engine") for i in range(4)],
            [("NAV", "vehicle.light_nav"), ("HEAD", "vehicle.light_head"), ("HIGH", "vehicle.light_high"),
             ("SRCH", "vehicle.light_search")],
            [("GEAR UP", "fixed_wing.gear_up"), ("FLAPS", "fixed_wing.flaps > 0.01"), ("SPLR", "fixed_wing.airbrake"),
             ("RADIO", "vehicle.radio")]]
    for j, row in enumerate(rows):
        out.append(box(5, 4 + j * 37, 114, 34, "#ff1b1e22"))
        for i, (label, condition) in enumerate(row):
            out += toggle(7 + i * 28, 7 + j * 37, label, condition)
    for i, (label, condition, colour) in enumerate((("PUMP", "vehicle.engine", "#ff52e070"), ("HYD", "vehicle.engine", "#ff52e070"),
                                                    ("GEN", "vehicle.engine", "#ff52e070"), ("FUEL LO", "vehicle.fuel < 15", "#ffff4a30"))):
        out += lamp(8 + i * 28, 118, 24, label, condition, colour)
    out += meter(8, 137, 52, "FUEL", "vehicle.fuel / 100")
    out += meter(64, 137, 52, "HULL", "vehicle.hull")
    return out


def pedestal_panel():
    out = []
    out += readout(6, 8, 100, "RADIO", "{vehicle.radio_station}", 0.6)
    out += readout(6, 32, 48, "TUNE KEY", "{vehicle.radio_key}", 0.6)
    out += readout(58, 32, 48, "TIME", "{mfd.time}")
    out += readout(6, 58, 48, "HDG", "{mfd.heading|.0}")
    out += readout(58, 58, 48, "IAS", "{mfd.ias|.0}")
    for i in range(4):
        out += meter(8, 88 + i * 16, 96, "THROTTLE %d" % (i + 1), "vehicle.power / 100", "#ffe8e6da")
    out += meter(8, 156, 96, "FLAPS", "fixed_wing.flaps")
    out += meter(8, 172, 96, "FUEL", "vehicle.fuel / 100", "#fff0b428")
    out += readout(6, 194, 100, "CARGO, TONNES", "{vehicle.payload_t|.1} / {vehicle.payload_max_t|.0}")
    for i, (label, condition, colour) in enumerate((("SPOILER", "fixed_wing.airbrake", AMBER), ("BRAKE", "fixed_wing.brake", AMBER),
                                                    ("GEAR DN", "!fixed_wing.gear_up", "#ff52e070"))):
        out += lamp(7 + i * 34, 222, 30, label, condition, colour)
    out += readout(6, 236, 100, "ENDURANCE, SECONDS", "{vehicle.fuel_seconds|.0}")
    return out


def consoles_panel():
    """Two halves: the port console's crew and warnings, the starboard one's systems."""
    cell = lambda body, back: {"type": "box", "min_width": 56, "min_height": 11, "align": "center", "border_width": 0,
                               "background": back, "child": body}
    out = [text(34, 9, "CREW", 0.7, DIM), text(102, 9, "SYSTEMS", 0.7, DIM)]
    out.append(place(6, 18, {"type": "repeat", "items": "vehicle.seats", "columns": 1, "gap": 2, "max": 6, "child": cell(
        {"type": "text", "text": "{seat.name}", "color": "#ffffffff", "scale": 0.6},
        "seat.occupied ? #ff1c6a30 : #ff15171a")}, False))
    out.append(place(74, 18, {"type": "repeat", "items": "vehicle.systems", "columns": 1, "gap": 2, "max": 12, "child": cell(
        {"type": "text", "text": "{system.label}", "color": "#ffffffff", "scale": 0.6},
        "system.state == 0 ? #ff0c2a12 : system.state == 1 ? #ff6a5a10 : system.state == 2 ? #ff8a4a10 : #ffa01810")}, False))
    for i, (label, condition, colour) in enumerate((("MISSILE", "vehicle.missile_incoming", "#ffff4a30"),
                                                    ("RADAR LOCK", "vehicle.being_locked", AMBER),
                                                    ("ENGINES OFF", "!vehicle.engine", "#ffff4a30"),
                                                    ("FUEL LOW", "vehicle.fuel < 15", "#ffff4a30"))):
        out += lamp(10, 112 + i * 17, 48, label, condition, colour)
    out += meter(8, 190, 52, "HULL", "vehicle.hull")
    out += meter(8, 208, 52, "FUEL", "vehicle.fuel / 100", "#fff0b428")
    out += readout(8, 230, 52, "ALT", "{vehicle.altitude - 63|.0}")
    out += readout(8, 256, 52, "V/S", "{vehicle.vspeed|.0}")
    return out


def autopilot_panel():
    out = []
    for i, (label, template) in enumerate((("HDG", "{mfd.heading|.0}"), ("IAS", "{mfd.ias|.0}"),
                                           ("ALT", "{vehicle.altitude - 63|.0}"))):
        out.append(text(28 + i * 57, 6, label, 0.6, DIM))
        out.append(box(5 + i * 57, 11, 46, 13, FACE))
        out.append(text(28 + i * 57, 17.5, template, 0.8, "#ff7cf08c"))
    return out


def layouts():
    pages = [(key, size, centre_panel() if key == "centre" else pilot_panel(key == "copilot"), PLATE)
             for key, (*_, size) in PLATES.items()]
    pages += [(key, SURFACES[key][0], widgets(), DARK) for key, widgets in
              (("overhead", overhead_panel), ("pedestal", pedestal_panel), ("consoles", consoles_panel),
               ("autopilot", autopilot_panel))]
    for key, (w, h), widgets, back in pages:
        doc = {"scaling": "absolute", "size": [w, h], "use": ["combinedassault:hud"],
               "root": {"type": "stack", "children": [{"type": "rect", "w": w, "h": h, "color": back}] + widgets}}
        path = os.path.join(LAYOUTS, "c5_%s.json" % key)
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            json.dump(doc, f, separators=(",", ":"))
            f.write("\n")
        print("wrote", path)


if __name__ == "__main__":
    layouts()

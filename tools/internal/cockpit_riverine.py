#!/usr/bin/env python3
"""The riverine boat's working helm: the wheel and throttle levers as nodes of their own, live screens over the painted
instruments, and the screens' wf_ui layouts.

Reads riverine.glb from SOURCE (model_riverine.py's output), so a rerun does not stack; rebuild the model first and move
SOURCE if the boat changes. The widgets are the C-5 flight deck's.
"""
import io
import json
import os
import subprocess
import sys

import numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path[:0] = [os.path.join(ROOT, "tools"), os.path.join(ROOT, "tools/internal")]
import glb  # noqa: E402
from cockpit_c5 import (AMBER, DIM, FACE, INK, add_node, box, compass, gauge, lamp, meter, place, primitive, read_mesh,  # noqa: E402
                        readout, text, toggle)
from exterior_c5 import Model, quat, repack  # noqa: E402

SOURCE = "46e05ddf"
PACK = "src/main/resources/combinedassault_packs/combinedassault/assets/combinedassault"
MODEL = "models/ships/riverine/riverine.glb"
LAYOUTS = os.path.join(ROOT, "src/main/resources/assets/combinedassault/wf_ui/layouts")

# the panel as model_riverine.py builds it: its face leans 0.1 in z per unit up, seen from aft (port, +x, to the left)
LEAN = 0.10
NORMAL = np.array((0.0, LEAN, -1.0)) / np.hypot(LEAN, 1.0)
HUB, AXIS = np.array((0.30, 1.375, -0.055)), np.array((0.0, 0.48, -0.877))
THROTTLE_PIVOT = np.array((0.005, 1.262, 0.037))


def panel_z(y):
    return 0.070 + (y - 1.20) * LEAN


def on_panel(x, y, proud):
    return np.array((x, y, panel_z(y))) + NORMAL * proud


def rect(x0, x1, y0, y1, proud=0.002):
    """Corners top-left, top-right, bottom-right, bottom-left as the crew see them."""
    return [on_panel(x1, y1, proud), on_panel(x0, y1, proud), on_panel(x0, y0, proud), on_panel(x1, y0, proud)]


def raised(x, y, w, h):
    """On a display's glass, which stands proud of the panel."""
    return rect(x - w / 2, x + w / 2, y - h / 2, y + h / 2, 0.0335)


BILGE = [np.array((x, y, 0.068)) for x, y in ((-0.31, 1.203), (-0.73, 1.203), (-0.73, 1.077), (-0.31, 1.077))]

# id: (corners, layout size)
SCREENS = {
    "gauges": (rect(0.450, 0.757, 1.235, 1.450), (184, 130)),
    "status": (rect(0.170, 0.420, 1.365, 1.465), (150, 60)),
    "helm": (rect(-0.085, 0.125, 1.335, 1.475), (126, 84)),
    "nav": (raised(-0.25, 1.355, 0.27, 0.185), (162, 111)),
    "radar": (raised(-0.60, 1.355, 0.27, 0.185), (162, 111)),
    "radio": (rect(0.775, 0.895, 1.255, 1.445), (72, 114)),
    "switches": (rect(-0.895, -0.775, 1.250, 1.450), (72, 120)),
    "bilge": (BILGE, (168, 50)),
}


def cut(model):
    node = model.node("HELM_CONSOLE")
    ids = {n["name"]: i for i, n in enumerate(model.doc["nodes"])}
    world = model.worlds()[ids["HELM_CONSOLE"]]
    turn = world[:3, :3]                                # the boat's root is a quarter turn about y
    assert np.allclose(world[:3, 3], 0, atol=1e-5), "the console is not at the model origin"
    (material, attrs), = read_mesh(model, "HELM_CONSOLE")
    local = attrs
    attrs = dict(attrs, POSITION=attrs["POSITION"] @ turn.T, NORMAL=attrs["NORMAL"] @ turn.T)
    # everything new hangs under one holder that undoes the root's turn, so it is all built as the boat is seen
    model.child("HELM_CONSOLE", "helm_live", rotation=quat(turn.T))
    corners = attrs["POSITION"].reshape(-1, 3, 3)

    # the wheel: rim, spokes and boss lie in a thin disc about the hub
    off = corners - HUB
    along = off @ AXIS
    radial = np.linalg.norm(off - along[..., None] * AXIS, axis=2)
    wheel = ((np.abs(along) < 0.026) & (radial < 0.19)).all(axis=1)
    x, y, z = corners[..., 0], corners[..., 1], corners[..., 2]
    levers = ((np.abs(x - 0.005) < 0.06) & (y > 1.292) & (y < 1.45) & (z > -0.07) & (z < 0.07)).all(axis=1) \
        & (y.max(axis=1) > 1.31) & ~wheel
    assert wheel.sum() > 100 and levers.sum() > 30, (wheel.sum(), levers.sum())

    def take(mask, pivot, turn=np.eye(3)):
        at = (np.flatnonzero(mask)[:, None] * 3 + np.arange(3)).ravel()
        part = {k: a[at] for k, a in attrs.items()}
        part["POSITION"] = (part["POSITION"] - pivot) @ turn
        part["NORMAL"] = part["NORMAL"] @ turn
        return [primitive(model, part, material)]

    # the wheel turns about its own z: a mount carries the column's rake
    za = AXIS / np.linalg.norm(AXIS)
    xa = np.array((1.0, 0.0, 0.0))
    frame = np.column_stack([xa, np.cross(za, xa), za])
    model.child("helm_live", "helm_wheel_mount", translation=[float(c) for c in HUB], rotation=quat(frame))
    add_node(model, "helm_wheel_mount", "helm_wheel", np.zeros(3), take(wheel, HUB, frame))
    add_node(model, "helm_live", "throttle_levers", THROTTLE_PIVOT, take(levers, THROTTLE_PIVOT))

    keep = np.repeat(~(wheel | levers), 3)
    model.doc["meshes"][node["mesh"]]["primitives"] = [primitive(model, {k: a[keep] for k, a in local.items()}, material)]


def screens(model):
    for key, (corner, _) in SCREENS.items():
        name = "screen_" + key
        model.doc["materials"].append({"name": name, "doubleSided": True, "extras": {"textureSlot": name},
                                       "pbrMetallicRoughness": {"baseColorFactor": [0.8, 0.8, 0.8, 1],
                                                                "metallicFactor": 0, "roughnessFactor": 0.5}})
        normal = np.cross(corner[1] - corner[0], corner[0] - corner[3])
        normal /= np.linalg.norm(normal)
        order = (0, 2, 1, 0, 3, 2)
        uv = ((0, 0), (1, 0), (1, 1), (0, 1))
        add_node(model, "helm_live", name, np.zeros(3), [primitive(model, {
            "POSITION": np.array([corner[k] for k in order]), "NORMAL": np.tile(normal, (6, 1)),
            "TEXCOORD_0": np.array([uv[k] for k in order], float)}, len(model.doc["materials"]) - 1)])


# ---------------------------------------------------------------- layouts

PLATE = "mfd.clock > 6 && mfd.clock < 18.5 ? #ff3a4030 : #ff0e100c"
GLASS = "#ff07140d"
GREEN = "#ff7cf08c"
POWER = "(vehicle.engine ? 0.12 + 0.88 * max(ship.throttle, -ship.throttle) : 0)"


def gauges():
    out = []
    dials = [("RPM P", POWER, ((0.8, 1, "#ffba2e22"),)), ("RPM S", POWER, ((0.8, 1, "#ffba2e22"),)),
             ("TEMP", "(vehicle.engine ? 0.45 + 0.25 * max(ship.throttle, -ship.throttle) : 0.05)", ((0.85, 1, "#ffba2e22"),)),
             ("OIL", "(vehicle.engine ? 0.4 + 0.2 * max(ship.throttle, -ship.throttle) : 0)", ((0, 0.2, "#ffba2e22"),)),
             ("VOLTS", "(vehicle.engine ? 0.7 : 0.5)", ((0.55, 0.8, "#ff46964a"),)),
             ("FUEL", "vehicle.fuel / 100", ((0, 0.15, "#ffba2e22"),))]
    for i, (label, value, bands) in enumerate(dials):
        out += gauge(32 + 60 * (i % 3), 31 + 56 * (i // 3), 25, label, value, bands=bands)
    out.append(text(92, 123, "ENGINES", 0.7, DIM))
    return out


def status():
    out = []
    for i, (label, condition, colour) in enumerate((("ENGINE", "vehicle.engine", "#ff52e070"), ("AFLOAT", "ship.afloat", "#ff5c96ff"),
                                                    ("SHALLOW", "ship.shallow", AMBER), ("AGROUND", "ship.aground", "#ffff4a30"),
                                                    ("FUEL LO", "vehicle.fuel < 15", "#ffff4a30"), ("HULL", "vehicle.hull < 0.6", "#ffff4a30"))):
        out += lamp(6 + 48 * (i % 3), 10 + 28 * (i // 3), 42, label, condition, colour)
    return out


def helm():
    out = [box(6, 5, 114, 20, FACE), text(63, 15, "{ship.order}", 0.85, GREEN), text(63, 34, "RUDDER", 0.6, DIM),
           box(8, 42, 110, 14, FACE)]
    for k in range(-4, 5):
        out.append(box(62.5 + k * 12.5, 42, 1, 14 if k == 0 else 7, "#ff55585c"))
    out.append({"type": "transform", "dx": "smooth(ship.rudder, 0.1) * 50", "child": {"type": "poly", "color": "#ffff6a2c",
                "points": [63, 43, 68, 55, 58, 55]}})
    out += [text(14, 62, "P", 0.65, "#ffff6a5a"), text(112, 62, "S", 0.65, GREEN)]
    out += meter(8, 70, 110, "THROTTLE", "max(ship.throttle, -ship.throttle)", INK)
    return out


def nav():
    out = compass(46, 50, 34)
    # the same warnings as the lamps behind the wheel, where the helm can always see them
    for condition, label, colour in (("ship.shallow && !ship.aground", "SHALLOW", AMBER), ("ship.aground", "AGROUND", "#ffff4a30")):
        out.append({"type": "when", "if": condition, "then": {"type": "stack", "children": [
            box(14, 92, 64, 14, colour), text(46, 99, label, 0.8, "#ff101010")]}})
    out += readout(94, 6, 60, "KNOTS", "{ship.knots|.1}", 0.85)
    out += readout(94, 30, 60, "COURSE", "{ship.course|.0}", 0.85)
    out += readout(94, 54, 60, "UNDER KEEL", "{ship.keel|.1}", 0.85)
    out += readout(94, 78, 60, "ORDERED", "{ship.ordered_knots|.0}", 0.85)
    return out


def radar():
    return [place(27, 2, {"type": "combinedassault:mfd_situation", "w": 108, "h": 108}, False),
            text(14, 8, "RDR", 0.6, DIM)]


def radio():
    out = readout(4, 8, 64, "VHF", "{vehicle.radio_station}", 0.5)
    out += readout(4, 34, 64, "TUNE KEY", "{vehicle.radio_key}", 0.65)
    out += readout(4, 60, 64, "TIME", "{mfd.time}", 0.75)
    out += lamp(14, 90, 44, "FITTED", "vehicle.radio", "#ff52e070")
    return out


def switches():
    out = []
    for i, (label, condition) in enumerate((("ENG", "vehicle.engine"), ("VHF", "vehicle.radio"),
                                            ("AHEAD", "ship.throttle > 0.01"), ("ASTERN", "ship.throttle < -0.01"))):
        out += toggle(8 + 32 * (i % 2), 8 + 40 * (i // 2), label, condition)
    out += lamp(6, 92, 26, "PWR", "vehicle.engine", "#ff52e070")
    out += lamp(40, 92, 26, "LOW", "vehicle.fuel < 15", "#ffff4a30")
    return out


def bilge():
    out = toggle(10, 7, "PUMP", "vehicle.hull < 0.999 && vehicle.engine")
    out += meter(50, 10, 108, "HULL", "vehicle.hull")
    out += meter(50, 30, 108, "FUEL", "vehicle.fuel / 100", "#fff0b428")
    return out


def layouts():
    pages = {"gauges": (gauges(), PLATE), "status": (status(), PLATE), "helm": (helm(), PLATE), "nav": (nav(), GLASS),
             "radar": (radar(), GLASS), "radio": (radio(), PLATE), "switches": (switches(), PLATE), "bilge": (bilge(), PLATE)}
    for key, (widgets, back) in pages.items():
        w, h = SCREENS[key][1]
        doc = {"scaling": "absolute", "size": [w, h], "use": ["combinedassault:hud"],
               "root": {"type": "stack", "children": [{"type": "rect", "w": w, "h": h, "color": back}] + widgets}}
        with open(os.path.join(LAYOUTS, "riverine_%s.json" % key), "w", encoding="utf-8", newline="\n") as f:
            json.dump(doc, f, separators=(",", ":"))
            f.write("\n")


def main():
    data = subprocess.run(["git", "-C", ROOT, "show", f"{SOURCE}:{PACK}/{MODEL}"], check=True, capture_output=True).stdout
    import tempfile
    with tempfile.TemporaryDirectory() as tmp:
        path = os.path.join(tmp, "riverine.glb")
        with open(path, "wb") as f:
            f.write(data)
        model = Model(*glb.read(path))
    cut(model)
    screens(model)
    repack(model)
    out = os.path.join(ROOT, PACK, MODEL)
    glb.write(out, model.doc, bytes(model.blob))
    layouts()
    print("wrote", out, len(model.doc["nodes"]), "nodes")


if __name__ == "__main__":
    main()

"""Check the built C-5 interior for defects (run in Blender, after interior_c5.py).

    blender -b --factory-startup --python "$PWD/tools/internal/interior_c5_audit.py" -- <work dir>

The checks are interior_m1a2_audit.py's, told the aircraft's moving frames: floating parts, rod ends in mid air,
assemblies cutting into each other, faces lying on one another, fittings right through the lining or the skin, and rider
body boxes (rigs.txt in the work dir). Doors, ramps and yokes are checked at rest only, but for three of its own:
deck_boxes, every deck collider the box the game will read it as; ramp_joints, the toe planks still on their ramps
with the doors open; and see_through, rays from where riders look that leave the aircraft without meeting any face
turned toward them, the cockpit windows excepted.
"""
import os
import sys

import numpy as np
from mathutils import Vector

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import interior_m1a2_audit as A  # noqa: E402

A.FRAMES.clear()
A.FRAMES.update({"interior": "hull", "yoke": "hull", "yoke_wheel": "hull", "yoke_2": "hull", "yoke_wheel_2": "hull",
                 "visor_in": "visor", "nose_ramp_in": "nose_ramp", "nose_ramp_ext": "nose_ext", "ramp_in": "ramp",
                 "ramp_ext": "ramp_ext", "clamshell_l_in": "clam_l", "clamshell_r_in": "clam_r"})
A.ARMOUR.clear()
A.ARMOUR.update({"hull": ("body",), "visor": ("visor",), "nose_ramp": ("nose_ramp",), "nose_ext": ("nose_ramp_ext",),
                 "ramp": ("ramp",), "ramp_ext": ("ramp_ext",), "clam_l": ("clamshell_l",), "clam_r": ("clamshell_r",)})
A.TURRET_AXIS = (0.0, 0.0)
A.THROUGH = set()
# surfaces whose far side no one sees: sinking into one this far is how a foot or a mount is fixed
A.HIDDEN_BEHIND = {name: 0.07 for name in (
    "shell_deck", "shell_walls", "shell_ceiling", "shell_sill", "shell_bulkhead", "shell_nose", "shell_visor",
    "shell_upper_floor", "shell_upper_walls", "shell_upper_rear", "shell_deck_floor", "shell_deck_side_p",
    "shell_deck_side_s", "shell_deck_nose_p", "shell_deck_nose_s", "shell_deck_roof_p", "shell_deck_roof_s",
    "shell_glare", "shell_nose_ramp", "shell_nose_ext", "shell_ramp", "shell_ramp_ext", "shell_clam_l", "shell_clam_r")}
A.BEDDED.clear()
# runs that go through the frames, what is fixed to frames and rails, and mounts on what carries them
_through_frames = ("cable_a", "cable_b", "cable_c", "duct", "rail")
for run in _through_frames:
    for side in "ps":
        for i in range(26):
            A.BEDDED.add(("%s_%s" % (run, side), "frame_%02d" % i))
            A.BEDDED.add(("frame_%02d" % i, "%s_%s" % (run, side)))
# joints, each looked at close up: trim on the panels and frames on one another, controls out of their consoles, things
# standing on desks, rods into the fittings that carry them
JOINTS = [("autopilot_p", "glare_lip"), ("autopilot_s", "glare_lip"), ("fire_handles", "glare_lip"),
          ("glare_lip", "panel_centre"), ("glare_lip", "panel_pilot"), ("glare_lip", "panel_copilot"),
          ("glare_lip", "window_frames"), ("panel_centre", "panel_pilot"), ("panel_centre", "panel_copilot"),
          ("panel_pilot", "window_frames"), ("panel_copilot", "window_frames"), ("pedestal", "pedestal_rail"),
          ("pedestal", "quadrant"), ("lever_p", "quadrant"), ("lever_s", "quadrant"), ("console_p", "mask_p"),
          ("console_s", "mask_s"), ("console_p", "tiller"), ("wheel_yoke", "yoke_yoke"), ("wheel_yoke_2", "yoke_yoke_2"),
          ("bunk", "mattress"), ("bunk_rail", "mattress"), ("galley", "jug"), ("fe_cabinet", "fe_desk"),
          ("nav_cabinet", "nav_desk"), ("desk_lamp", "nav_desk"), ("ladder", "ladder_hatch"), ("visor_lock", "visor_strut_1"),
          ("visor_lock", "visor_strut_-1")]
JOINTS += [("quadrant", "throttle_%d" % i) for i in range(4)]
JOINTS += [("post_%d_%s" % (i, side), "window_frames") for i in (0, 1, 2, 4) for side in "ps"]
for pair in JOINTS:
    A.BEDDED.add(pair)
    A.BEDDED.add(pair[::-1])
A.FREE_ENDS = set()
A.M.SCREEN_EYES = {}
A.PITCH = (0, 0)
A.sweeps = lambda tris, comp, parts: ({}, {})
# the toe planks are redrawn face for face in their own nodes: in the source copy those faces are still the old ones,
# which the splice replaces, so lying on them is not flicker
_zfight = A.zfight
A.zfight = lambda *a: {k: v for k, v in _zfight(*a).items() if not (k[2] in ("nose_ramp_ext", "ramp_ext") and k[1] == "armour")}


def front_hit(tree, tris, o, d, reach=400.0):
    """Distance to the first face turned toward the ray, or None."""
    o, d = Vector(o), Vector(d).normalized()
    travelled = 0.0
    while travelled < reach:
        hit, n, i, dist = tree.ray_cast(o, d, reach - travelled)
        if hit is None:
            return None
        # a lining may lie on the back of the skin: any face turned to the ray at this spot counts
        for _, _, k, _ in [(None, None, i, None)] + list(tree.find_nearest_range(hit, 0.0012)):
            t = tris[k]
            if np.dot(np.cross(t[1] - t[0], t[2] - t[0]), d) < 0:
                return travelled + dist
        o = hit + d * 0.0005
        travelled += dist + 0.0005
    return None


def glazing(p):
    """In the band of the cockpit windows, where the lining's frames are narrower than the skin's."""
    return 1.8 < p[2] < 3.9 and 7.62 < p[1] < 8.45 and abs(p[0]) < 1.85


def see_through(work, count=2500):
    """Rays from inside the closed aircraft that meet nothing turned toward them.
    {viewpoint: (rays, rays through the cockpit glazing band, a few exits elsewhere)}"""
    tris, comp, parts = A.load(work)
    doc, blob = A.M.read_glb(os.path.join(work, "source.glb"))
    worlds = A.M.world_matrices(doc)
    skin, glass = [], []
    for name in ("body", "visor", "nose_ramp", "nose_ramp_ext", "ramp", "ramp_ext", "clamshell_l", "clamshell_r", "airframe"):
        for p, _, mat in A.M.triangles(doc, blob, worlds, name):
            (glass if "glass" in mat else skin).append(p)
    every = list(tris) + skin
    tree = A.tree_of(every)
    panes = A.tree_of(glass)
    eyes = {"pilot": (0.62, 8.12, 2.72), "copilot": (-0.62, 8.12, 2.72), "deck": (0.0, 8.55, 0.9),
            "troop_0": (1.0, 8.34, -0.55), "troop_1": (-1.0, 8.34, -0.55), "troop_2": (0.72, 8.34, -2.6),
            "crew_aft": (0.1, 8.7, -3.8), "behind_pilot": (1.3, 7.9, 1.2), "under_panel": (0.42, 7.2, 3.2),
            "hold_nose": (0.5, 4.2, 1.0), "hold_front": (-1.5, 3.2, -6.0), "hold_mid": (0.3, 4.6, -18.0),
            "hold_low": (2.4, 2.6, -25.0), "hold_ramp": (-0.5, 4.0, -36.0), "hold_aft": (0.4, 5.4, -48.0),
            "visor": (0.0, 5.0, 4.5), "nose_floor": (2.2, 2.9, 0.2)}
    rng = np.random.default_rng(5)
    out = {}
    for name, eye in eyes.items():
        exits, margin = [], 0
        for _ in range(count):
            d = rng.normal(size=3)
            d /= np.linalg.norm(d)
            if front_hit(tree, every, eye, d) is not None:
                continue
            if panes.ray_cast(Vector(eye), Vector(d))[0] is not None:
                continue
            # the first thing crossed from behind is the skin beyond the gap
            hit = tree.ray_cast(Vector(eye), Vector(d))[0]
            if hit is not None and glazing(hit):
                margin += 1
                continue
            exits.append(tuple(round(float(v), 2) for v in (hit if hit is not None else d)))
        if exits or margin:
            out[name] = (len(exits), margin, exits[:6])
    return out


# toe planks and what they must still hang from with the doors open: clip, plank, deck, the deck's script-driven turn
RAMPS = (("cargo_doors", "ramp_ext", "ramp", -29.0), ("nose_doors", "nose_ramp_ext", "nose_ramp", 0.0))


def local(t, q):
    x, y, z, w = q
    m = np.eye(4)
    m[:3, :3] = ((1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)),
                 (2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)),
                 (2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)))
    m[:3, 3] = t
    return m


def opened(doc, blob, worlds, clip, name, turn):
    """Takes a node's rest points to where the clip's last key, then the script's turn about +x, leave them."""
    i, rest = worlds[name]
    node = doc["nodes"][i]
    was = {"translation": node.get("translation", (0, 0, 0)), "rotation": node.get("rotation", (0, 0, 0, 1))}
    now = dict(was)
    anim = next(a for a in doc["animations"] if a["name"] == clip)
    for c in anim["channels"]:
        if c["target"]["node"] == i:
            now[c["target"]["path"]] = A.M.accessor(doc, blob, anim["samplers"][c["sampler"]]["output"])[-1]
    parent = rest @ np.linalg.inv(local(was["translation"], was["rotation"]))
    moved = local(now["translation"], now["rotation"])
    half = np.radians(turn) / 2
    moved[:3, :3] = local((0, 0, 0), (np.sin(half), 0, 0, np.cos(half)))[:3, :3] @ moved[:3, :3]
    return parent @ moved @ np.linalg.inv(rest)


def deck_boxes(work):
    """Vehicles and walkers meet a deck collider as the box about it in its frame, not as its true shape:
    [(collider, metres its shape falls short of that box at a corner)] for every deck that is not the box."""
    doc, blob = A.M.read_glb(os.path.join(work, "source.glb"))
    worlds = A.M.world_matrices(doc)
    parent = {c: i for i, n in enumerate(doc["nodes"]) for c in n.get("children", ())}
    out = []
    for i, node in enumerate(doc["nodes"]):
        extras = node.get("extras", {})
        if extras.get("combinedassaultRole") != "collider" or not extras.get("combinedassault", {}).get("deck"):
            continue
        j = i
        while j in parent:
            j = parent[j]
            if doc["nodes"][j].get("extras", {}).get("combinedassaultRole") in ("part", "body"):
                break
        frame = worlds[doc["nodes"][j]["name"]][1][:3, :3]
        m = worlds[node["name"]][1]
        pts = np.concatenate([A.M.accessor(doc, blob, p["attributes"]["POSITION"]).astype(float)
                              for p in doc["meshes"][node["mesh"]]["primitives"]])
        pts = (pts @ m[:3, :3].T + m[:3, 3]) @ frame
        off = float(np.minimum(pts - pts.min(axis=0), pts.max(axis=0) - pts).max())
        if off > 0.03:
            out.append((node["name"], round(off, 3)))
    return out


def ramp_joints(work):
    """Doors open: [(plank, side, metres between it and its ramp)] for every half of a toe plank that has come away."""
    tris, comp, parts = A.load(work)
    doc, blob = A.M.read_glb(os.path.join(work, "source.glb"))
    worlds = A.M.world_matrices(doc)
    node = np.array([parts[c]["node"] for c in comp])
    out = []
    for clip, plank, deck, turn in RAMPS:
        sets = {}
        for key, names, extra, angle in ((plank, (plank,), [], 0.0),
                                         (deck, (deck, deck + "_in"), [t[0] for t in A.M.triangles(doc, blob, worlds, deck)], turn)):
            m = opened(doc, blob, worlds, clip, key, angle)
            pts = np.array(list(tris[np.isin(node, names)]) + extra)
            sets[key] = pts @ m[:3, :3].T + m[:3, 3]
        tree = A.tree_of(sets[deck])
        for side, label in ((1, "port"), (-1, "starboard")):
            half = sets[plank][sets[plank][:, :, 0].mean(axis=1) * side > 0]
            gap = min(tree.find_nearest(Vector(p))[3] for t in half for p in A.samples(t, 0.03))
            if gap > 0.01:
                out.append((plank, label, round(float(gap), 3)))
    return out


if __name__ == "__main__":
    work = sys.argv[sys.argv.index("--") + 1]
    A.main(work)
    for title, rows in (("deck_boxes", deck_boxes(work)), ("ramp_joints (doors open)", ramp_joints(work))):
        print("== %s: %d" % (title, len(rows)))
        for row in rows:
            print("  ", *row)
    found = see_through(work)
    print("== see_through: %d rays; %d more through the glazing band" % (sum(v[0] for v in found.values()),
                                                                        sum(v[1] for v in found.values())))
    for name, (n, margin, exits) in found.items():
        print("  ", name, n, margin, exits)

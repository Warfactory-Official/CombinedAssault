"""Faults in the Nimitz that a render can hide, measured on the model as built. Run in headless Blender.

    blender -b --factory-startup --python "$PWD/tools/internal/model_nimitz_inspect.py" [-- stretch,float,covered,clash]

stretch: textured faces whose texels are drawn much longer one way than the other.
float:   groups of faces that touch nothing leading back to the ship (nearer than 4.5 cm counts as touching).
covered: decals (signs, screens, doors) with something close in front of them, or nothing behind them.
clash:   two separate fittings passing through each other.
Not covered: a thing that touches something but stands in the wrong place; that takes looking.
"""
import collections
import math
import os
import sys

import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))
import model_nimitz as N  # noqa: E402
import model_nimitz_compartments as C  # noqa: E402
import model_nimitz_engineering as E  # noqa: E402
import model_nimitz_gear as G  # noqa: E402
import model_nimitz_interior as I  # noqa: E402

OBJECTS = {
    N: "box solid cyl tube bar sphere decal rail wall floor stairs guard face platform launcher",
    I: "big lamp sign chair console pipes bulkhead tractor engine_stand crates tank_rack cart chain rack "
       "ship_control_console opening wall_fittings bay_doors",
    C: "table lockers bed shelves gear_rack vests_across seats_block plot_board rhib",
    E: "panel_wall cabinets motor_pump valve turbine",
    G: "tool_chest bomb_cart fire_truck start_cart tow_tractor crash_crane",
}
SURFACES = {"face", "wall", "floor", "bulkhead", "stairs", "opening"}   # the ship itself: meant to be run into

STACK, COUNT, TRIS, DECALS = [], collections.Counter(), [], []


def caller():
    """file:line of the first frame outside this module."""
    f = sys._getframe(2)
    while f and f.f_code.co_filename == __file__:
        f = f.f_back
    return "%s:%d" % (os.path.basename(f.f_code.co_filename)[13:-3] or "core", f.f_lineno) if f else "?"


def wrap(fn, label):
    def inner(*a, **kw):
        if STACK:
            return fn(*a, **kw)
        COUNT[label] += 1
        STACK.append((label, COUNT[label], caller()))
        try:
            return fn(*a, **kw)
        finally:
            STACK.pop()
    return inner


def instrument():
    real_tri = N.Model.tri

    def tri(self, node, mat, pts, uvs, nrms=None):
        rec = self.node(node)["prims"].get(mat)
        before = len(rec[0]) if rec else 0
        real_tri(self, node, mat, pts, uvs, nrms)
        rec = self.node(node)["prims"].get(mat)
        if rec and len(rec[0]) > before:
            TRIS.append((len(rec[0]) - 3, np.array(rec[2][-3:], float), node, mat,
                         STACK[-1] if STACK else ("direct", 0, "?")))
    N.Model.tri = tri

    real_decal = N.decal

    def decal(node, mat, centre, normal, w, h, up=(0, 1, 0), lift=0.03):
        first, site = len(TRIS), caller()
        real_decal(node, mat, centre, normal, w, h, up=up, lift=lift)
        DECALS.append((node, mat.region, np.array(normal, float), np.array(up, float), first, len(TRIS), site))

    modules = [N, I, C, E, G]
    originals = {}
    for module, names in OBJECTS.items():
        for name in names.split():
            fn = getattr(module, name, None)
            if fn is None:
                continue
            originals[fn] = wrap(decal if name == "decal" else fn, name)
    for module in modules:
        for name, value in list(vars(module).items()):
            if callable(value) and value in originals:
                setattr(module, name, originals[value])


def region_of(mat, uv):
    key = mat.split("_")[1]
    sheet = N.sheet_of(key)
    if sheet is None:
        return key
    x, y = uv.mean(axis=0) * 1024.0
    for name, (rx, ry, rw, rh) in sheet.items():
        if rx <= x < rx + rw and ry <= y < ry + rh:
            return "%s:%s" % (key, name)
    return key + ":?"


def texture_sizes():
    import bpy
    root = os.path.join(HERE, "..", "..", "src", "main", "resources", "combinedassault_packs", "combinedassault",
                        "assets", "combinedassault", "textures", "ships", "nimitz")
    out = {}
    for key, (tex, _) in N.TEXTURES.items():
        image = bpy.data.images.load(os.path.abspath(os.path.join(root, "nimitz_%s.png" % tex)), check_existing=True)
        out[key] = tuple(image.size)
    return out


def stretch(points, uvs):
    sizes = texture_sizes()
    found = {}
    for k, (p, uv, node, mat, tag) in enumerate(TRIS):
        e1, e2 = p[1] - p[0], p[2] - p[0]
        a = np.linalg.norm(e1)
        if a < 1e-6:
            continue
        u = e1 / a
        b = float(e2 @ u)
        c = np.linalg.norm(e2 - b * u)
        area = a * c / 2
        if area < 0.03 or c < 1e-6:
            continue
        w, h = sizes[mat.split("_")[1]]
        t = np.array(((uv[1] - uv[0]) * (w, h), (uv[2] - uv[0]) * (w, h))).T
        s = np.linalg.svd(t @ np.linalg.inv(np.array(((a, b), (0, c)))), compute_uv=False)
        ratio = s[0] / max(s[1], 1e-6)
        if ratio < 1.6:
            continue
        key = (region_of(mat, uv), tag[0], node)
        entry = found.setdefault(key, [0, 0.0, 0.0, None])
        entry[0] += 1
        entry[1] += area
        if ratio > entry[2]:
            lo, hi = p.min(axis=0), p.max(axis=0)
            entry[2], entry[3] = ratio, "at %s size %s texels/m %.0f x %.0f" % (
                np.round(p.mean(axis=0), 1), np.round(hi - lo, 2), s[0], s[1])
    print("== stretch: %d groups" % len(found))
    for (region, tag, node), (n, area, worst, where) in sorted(found.items(), key=lambda kv: -kv[1][1]):
        print("STRETCH %-18s %-14s %-22s n=%-5d area=%-8.1f worst=%.1f %s" % (region, tag, node, n, area, worst, where))


class Union:
    def __init__(self, n):
        self.p = list(range(n))

    def find(self, i):
        while self.p[i] != i:
            self.p[i] = self.p[self.p[i]]
            i = self.p[i]
        return i

    def join(self, a, b):
        a, b = self.find(a), self.find(b)
        if a != b:
            self.p[a] = b


def floating(bvh):
    union = Union(len(TRIS))
    seen = {}
    for i, (p, *_) in enumerate(TRIS):
        for v in p:
            key = tuple(np.round(v * 1000).astype(int))
            if key in seen:
                union.join(i, seen[key])
            else:
                seen[key] = i
    for i, (p, *_) in enumerate(TRIS):
        samples = [p.mean(axis=0)]
        for a, b in ((p[0], p[1]), (p[1], p[2]), (p[2], p[0])):
            steps = max(1, min(600, int(math.ceil(np.linalg.norm(b - a) / 0.08))))
            samples.extend(a + (b - a) * (k / steps) for k in range(steps))
        mine = union.find(i)
        for q in samples:
            for _, _, j, _ in bvh.find_nearest_range(Vector(q), 0.045):
                if union.find(j) != mine:
                    union.join(i, j)
                    mine = union.find(i)
    groups = collections.defaultdict(list)
    for i in range(len(TRIS)):
        groups[union.find(i)].append(i)
    ranked = sorted(groups.values(), key=len, reverse=True)
    print("== float: %d groups off the ship (main body %d of %d triangles)" % (len(ranked) - 1, len(ranked[0]), len(TRIS)))
    summary = collections.defaultdict(list)
    for members in ranked[1:]:
        pts = np.concatenate([TRIS[i][0] for i in members])
        lo, hi = pts.min(axis=0), pts.max(axis=0)
        tags = collections.Counter("%s@%s" % (TRIS[i][4][0], TRIS[i][4][2]) for i in members)
        mats = collections.Counter(region_of(TRIS[i][3], TRIS[i][1]) for i in members)
        key = (TRIS[members[0]][2], ",".join(t for t, _ in tags.most_common(3)), ",".join(m for m, _ in mats.most_common(2)))
        summary[key].append((len(members), lo, hi))
    for key, items in sorted(summary.items(), key=lambda kv: -sum(i[0] for i in kv[1])):
        examples = " ; ".join("%s..%s" % (np.round(lo, 2), np.round(hi, 2)) for _, lo, hi in items[:3])
        print("FLOAT %-20s %-60s %-24s x%-3d %s" % (key + (len(items), examples)))


def covered(bvh):
    found = collections.defaultdict(list)
    for node, region, normal, up, first, last, site in DECALS:
        if last <= first:
            continue
        n = normal / np.linalg.norm(normal)
        up = up - n * (up @ n)
        up /= np.linalg.norm(up)
        right = np.cross(up, n)
        pts = np.concatenate([TRIS[i][0] for i in range(first, last)])    # as drawn, once pressed home
        c = (pts.min(axis=0) + pts.max(axis=0)) / 2
        w, h = np.ptp(pts @ right), np.ptp(pts @ up)
        front, bare, total, gaps = 0, 0, 0, []
        blockers = collections.Counter()
        for s in np.linspace(-0.46, 0.46, 7):
            for t in np.linspace(-0.46, 0.46, 7):
                q = c + right * (w * s) + up * (h * t)
                total += 1
                hit, _, j, dist = bvh.ray_cast(Vector(q + n * 0.002), Vector(n), 0.45)
                if hit is not None:
                    front += 1
                    blockers[(TRIS[j][4], region_of(TRIS[j][3], TRIS[j][1]))] += 1
                back, _, _, depth = bvh.ray_cast(Vector(q - n * 0.001), Vector(-n), 0.6)
                if back is None or depth > 0.036:
                    bare += 1
                gaps.append(depth if back is not None else 9.0)
        if front >= 2 or bare >= 4:
            found[(node, region, site)].append((front / total, bare / total, c, w, h, blockers.most_common(2),
                                                float(np.median(gaps))))
    print("== covered: %d kinds of %d decals" % (len(found), len(DECALS)))
    for (node, region, site), items in sorted(found.items(), key=lambda kv: -len(kv[1])):
        for front, bare, c, w, h, blockers, gap in items[:2]:
            print("COVERED %-20s %-12s %-18s x%-3d front %.2f bare %.2f gap %.2f at %s size %.2f x %.2f by %s"
                  % (node, region, site, len(items), front, bare, gap, np.round(c, 2), w, h,
                     [(t[0], t[2], r) for (t, r), _ in blockers]))


def clash():
    objects = collections.defaultdict(list)
    for i, (p, uv, node, mat, tag) in enumerate(TRIS):
        if tag[0] not in SURFACES and tag[0] != "direct":
            objects[(tag, node)].append(i)
    boxes = []
    for key, members in objects.items():
        pts = np.concatenate([TRIS[i][0] for i in members])
        boxes.append((pts.min(axis=0), pts.max(axis=0), key, members))
    cells = collections.defaultdict(list)
    for k, (lo, hi, *_) in enumerate(boxes):
        if np.any(hi - lo > 30):
            continue
        for x in range(int(lo[0] // 3), int(hi[0] // 3) + 1):
            for y in range(int(lo[1] // 3), int(hi[1] // 3) + 1):
                for z in range(int(lo[2] // 3), int(hi[2] // 3) + 1):
                    cells[(x, y, z)].append(k)
    trees, pairs = {}, set()

    def tree(k):
        if k not in trees:
            verts = [Vector(v) for i in boxes[k][3] for v in TRIS[i][0]]
            trees[k] = BVHTree.FromPolygons(verts, [(3 * j, 3 * j + 1, 3 * j + 2) for j in range(len(verts) // 3)])
        return trees[k]
    found = collections.defaultdict(list)
    named = {"box", "solid", "cyl", "tube", "bar", "sphere", "decal", "rail", "pipes"}
    for members in cells.values():
        for a in members:
            for b in members:
                if a >= b or (a, b) in pairs:
                    continue
                pairs.add((a, b))
                ta, tb = boxes[a][2][0][0], boxes[b][2][0][0]
                if ta in named and tb in named:     # pieces of one home-made thing join each other
                    continue
                lo = np.maximum(boxes[a][0], boxes[b][0]) + 0.025
                hi = np.minimum(boxes[a][1], boxes[b][1]) - 0.025
                if np.any(hi <= lo):
                    continue
                if tree(a).overlap(tree(b)):
                    sa, sb = "%s@%s" % (ta, boxes[a][2][0][2]), "%s@%s" % (tb, boxes[b][2][0][2])
                    found[tuple(sorted((sa, sb))) + (boxes[a][2][1],)].append((np.round(lo, 2), np.round(hi - lo, 2)))
    print("== clash: %d kinds" % len(found))
    for (ta, tb, node), items in sorted(found.items(), key=lambda kv: -len(kv[1])):
        print("CLASH %-30s %-30s %-20s x%-3d %s" % (ta, tb, node, len(items),
                                                 " ; ".join("at %s by %s" % i for i in items[:3])))


def main():
    wanted = sys.argv[sys.argv.index("--") + 1].split(",") if "--" in sys.argv else ["stretch", "float", "covered", "clash"]
    instrument()
    model = N.build()
    for k, (at, uvs, node, mat, tag) in enumerate(TRIS):
        TRIS[k] = (np.array(model.nodes[node]["prims"][mat][0][at:at + 3], float), uvs, node, mat, tag)
    verts = [Vector(v) for t in TRIS for v in t[0]]
    bvh = BVHTree.FromPolygons(verts, [(3 * i, 3 * i + 1, 3 * i + 2) for i in range(len(TRIS))], epsilon=0.0)
    print("built %d triangles, %d decals" % (len(TRIS), len(DECALS)))
    if "stretch" in wanted:
        stretch(None, None)
    if "covered" in wanted:
        covered(bvh)
    if "clash" in wanted:
        clash()
    if "float" in wanted:
        floating(bvh)


if __name__ == "__main__":
    main()

"""Walk a player through the Nimitz and check the seats and gun platforms (system python, no Blender).

    python tools/internal/model_nimitz_audit.py

The walker is wflib's DeckClip.sweep for axis boxes (every collider of this model is one): vertical first, then the two
horizontal axes, step-up by lifting 0.6 and dropping back. A 0.6 x 1.8 player under vanilla gravity.
"""
import math
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import model_nimitz as N  # noqa: E402

HALF, TALL, STEP, SKIN, EPS = 0.3, 1.8, 0.6, 0.005, 1e-7


class World:
    def __init__(self, model):
        self.names = [c[0] for c in model.colliders]
        self.lo = np.array([c[1] for c in model.colliders])
        self.hi = np.array([c[2] for c in model.colliders])

    def clip(self, centre, half, axis, move):
        if abs(move) < 1e-9:
            return move
        lo, hi = centre - half, centre + half
        others = [i for i in range(3) if i != axis]
        m = np.ones(len(self.lo), bool)
        for i in others:
            m &= (hi[i] > self.lo[:, i]) & (lo[i] < self.hi[:, i])
        if move > 0:
            m &= hi[axis] <= self.lo[:, axis] + SKIN
            if m.any():
                gap = (self.lo[m, axis] - hi[axis] - EPS).min()
                if gap < move:
                    return max(gap, 0.0)
        else:
            m &= lo[axis] >= self.hi[:, axis] - SKIN
            if m.any():
                gap = (self.hi[m, axis] - lo[axis] + EPS).max()
                if gap > move:
                    return min(gap, 0.0)
        return move

    def sweep(self, centre, half, want, on_ground):
        got_y = self.clip(centre, half, 1, want[1])
        down = want[1] < 0 and got_y > want[1]
        order = (0, 2) if abs(want[0]) >= abs(want[2]) else (2, 0)

        def flat(at):
            at = at.copy()
            out = [0.0, 0.0, 0.0]
            for ax in order:
                out[ax] = self.clip(at, half, ax, want[ax])
                at[ax] += out[ax]
            return out, at

        out, _ = flat(centre + (0, got_y, 0))
        if (out[0] != want[0] or out[2] != want[2]) and (down or on_ground):
            base = centre + (0, got_y, 0)
            lift = self.clip(base, half, 1, STEP)
            if lift > EPS:
                step, at = flat(base + (0, lift, 0))
                if step[0] ** 2 + step[2] ** 2 > out[0] ** 2 + out[2] ** 2:
                    drop = self.clip(at, half, 1, -lift)
                    out = step
                    got_y += lift + drop
                    down = down or drop > -lift
        return np.array((out[0], got_y, out[2])), down

    def overlaps(self, feet, half=HALF, tall=TALL):
        lo = np.array((feet[0] - half, feet[1] + 0.02, feet[2] - half))
        hi = np.array((feet[0] + half, feet[1] + tall, feet[2] + half))
        m = np.all((hi > self.lo + 1e-3) & (lo < self.hi - 1e-3), axis=1)
        return [self.names[i] for i in np.nonzero(m)[0]]

    def walk(self, start, points, speed=0.18):
        feet = np.array(start, float)
        vy, ground = 0.0, True
        for wx, wz in points:
            for _ in range(4000):
                dx, dz = wx - feet[0], wz - feet[2]
                d = math.hypot(dx, dz)
                if d < 0.12:
                    break
                s = min(speed, d)
                vy = -0.0784 if ground else (vy - 0.08) * 0.98
                half = np.array((HALF, TALL / 2, HALF))
                move, ground = self.sweep(feet + (0, TALL / 2, 0), half, np.array((dx / d * s, vy, dz / d * s)), ground)
                feet = feet + move
                if feet[1] < start[1] - 30:
                    return False, feet, "fell"
            else:
                return False, feet, "stuck heading for %.2f %.2f, near %s" % (
                    wx, wz, sorted(set(self.overlaps(feet, HALF + 0.25, TALL + STEP)))[:4])
        for _ in range(60):     # settle
            half = np.array((HALF, TALL / 2, HALF))
            vy = -0.0784 if ground else (vy - 0.08) * 0.98
            move, ground = self.sweep(feet + (0, TALL / 2, 0), half, np.array((0.0, vy, 0.0)), ground)
            feet = feet + move
        return True, feet, ""


def routes():
    d, h, g, s = N.DECK, N.HANGAR, N.GALLERY, N.SECOND
    f = N.FLOORS
    la, lb = sum(N.LANE_A) / 2, sum(N.LANE_B) / 2
    za, zb = N.STAIR_Z
    fdc = (N.FDC_STAIR[0] + N.FDC_STAIR[1]) / 2
    ladder = (N.HANGAR_LADDER[0] + N.HANGAR_LADDER[1]) / 2
    out = [
        ("flight deck, stern to bow", (0, d, -158), [(0, -60), (4, 0), (0, 90), (1, 163)], d),
        ("flight deck onto each elevator", (-12, d, -22), [(-30, -22), (-30, -4), (-30, 22), (-12, 22), (-12, -100),
                                                           (-30, -100), (0, -104), (28, -104)], d),
        ("deck into flight deck control", (-20, d, -45.4), [(-26.5, -45.4)], d),
        ("FDC to level 1", (-26.5, d, -45.4), [(-28, -45), (-31, -50), (-31, -63.2), (la, -63.0), (la, -56.9)], f[1]),
        ("level 1 to flag bridge", (la, f[1], -56.9), [(lb, -56.9), (lb, -63.2)], f[2]),
        ("flag bridge to navigation bridge", (lb, f[2], -63.2), [(la, -63.2), (la, -56.9)], f[3]),
        ("navigation bridge to pri-fly", (la, f[3], -56.9), [(lb, -56.9), (lb, -63.2)], f[4]),
        ("pri-fly out to vulture's row", (lb, f[4], -63.2), [(-29, -63.4), (-24, -59.5), (-21.3, -59.5), (-21.3, -57.5)], f[4]),
        ("stairs to the helm", (la, f[3], -56.9), [(-32.5, -55), (-32.5, -48), (-28.32, -44.2)], f[3]),
        ("pri-fly back down to the deck", (lb, f[4], -63.2), [(lb, -56.9), (la, -56.9), (la, -63.2), (lb, -63.2),
                                                              (lb, -56.9), (la, -56.9), (la, -63.2), (-31, -63.4),
                                                              (-31, -50), (-27, -45.4), (-20, -45.4)], d),
        ("FDC down to the gallery", (-28, d, -45), [(fdc, -47.8), (fdc, -53.4)], g),
        ("gallery back up to FDC", (fdc, g, -53.4), [(fdc, -48.0), (-27, -45.4)], d),
        ("vestibule to the hangar floor", (fdc, g, -53.4), [(-27, -53.4), (-22, -51.5), (-18.5, -51.5), (-16.6, -51.5),
                                                            (ladder, -55.0), (ladder, -57.5), (ladder, -67.0),
                                                            (-12, -67.5)], h),
        ("hangar up the ladder to the passage", (-12, h, -67.5), [(ladder, -67.0), (ladder, -57.4), (ladder, -55.0),
                                                                   (-16.4, -51.5)], g),
        ("passage into combat direction", (-16.4, g, -45.85), [(-13.9, -45.85), (-12.6, -45.85), (-9.5, -46.5)], g),
        ("passage into the ready room", (-16.4, g, -34.05), [(-13.9, -34.05), (-12.4, -34.05), (-12.4, -22)], g),
        ("combat direction through to the ready room", (-12.6, g, -45.85), [(-12.6, -40), (-11.65, -38.6), (-11.65, -37),
                                                                           (-0.85, -37), (-0.85, -34.5)], g),
        ("hangar down to the second deck, port", (11.9, h, -5.2), [(11.9, 1.4)], s),
        ("second deck back up, port", (11.9, s, 1.4), [(11.9, -5.2)], h),
        ("hangar down to the second deck, starboard", (-11.9, h, -5.2), [(-11.9, 1.4)], s),
        ("cross passage to the mess", (11.9, s, 1.4), [(11.9, 3), (0, 4), (0, 10), (0, 29)], s),
        ("cross passage to berthing", (-11.9, s, 1.4), [(-14.65, 3), (-14.65, -4), (-14.65, -9), (-8.8, -10), (-8.8, -38)], s),
        ("hangar to the fantail", (0, h, -134), [(0, -141), (0, -150), (0, -161), (-12, -158), (-11, -146)], h),
        ("hangar to the forecastle", (0, h, 66), [(0, 74), (0, 100), (0, 132), (0, 146)], h),
        ("hangar end to end", (0, h, -137), [(0, -70), (0, 0), (0, 67)], h),
        ("into an elevator opening", (-10, h, -22), [(-20.0, -22)], h),
        # engineering: in from berthing, along the gallery, down to the lower flat and aft through every bulkhead
        ("berthing into the reactor gallery", (-8.8, s, -38), [(0, -39), (0, -41.8)], s),
        ("gallery aft to the operating station", (0, s, -41.8), [(15.6, -41.8), (15.6, -60), (15.6, -80), (15.6, -100),
                                                                (15.6, -117.6), (9, -117.6), (7.5, -118), (5.6, -118),
                                                                (0, -117.6)], s),
        ("operating station down to the other side", (0, s, -117.6), [(-5.6, -118), (-9, -118), (-15.6, -117.6),
                                                                     (-15.6, -100), (-15.6, -80), (-15.6, -60),
                                                                     (-15.6, -41.8), (0, -41.8)], s),
        ("down a stair to the lower flat", (15.6, s, -46), [(15.6, -52.6), (12.3, -52.6), (12.3, -47.4), (14.1, -46.8)],
         1.0),
        ("lower flat from end to end", (14.1, 1.0, -46.8), [(14.1, -58), (14.1, -62), (14.1, -78), (14.1, -82),
                                                           (14.1, -98), (14.1, -102), (14.1, -118)], 1.0),
        ("lower flat back up", (14.1, 1.0, -100), [(14.1, -103.4), (12.3, -103.4), (12.3, -108.7), (15.0, -108.7)], s),
        ("hangar down the port hatch", (14.1, h, -96.6), [(14.1, -91.2), (15.6, -90)], s),
        ("hangar down the starboard hatch", (-14.1, h, -78.6), [(-14.1, -73.2), (-15.6, -72)], s),
        ("starboard hatch back up", (-15.6, s, -72), [(-14.1, -73.4), (-14.1, -78.8)], h),
        # the second deck forward and the longer gallery
        ("mess to the sick bay", (0, s, 29), [(0, 39), (0, 43)], s),
        ("sick bay through the store to the fitness room", (0, s, 43), [(0, 56), (0, 66), (0, 72), (0, 82)], s),
        ("sick bay passage into the ward", (0, s, 43), [(0, 44.3), (2.4, 44.3), (3.0, 47.0), (5.9, 47.0)], s),
        ("sick bay passage into the surgery", (0, s, 54), [(0, 51.9), (-2.6, 51.9), (-3.4, 46.4)], s),
        ("passage aft to the arresting gear", (-16.4, g, -62.4), [(-17.4, -62.4), (-16.7, -66), (-16.7, -68),
                                                                 (-16.2, -105.8), (-13.9, -105.8), (-12.6, -105.8),
                                                                 (-12.6, -118)], g),
        ("passage into the second ready room", (-16.2, g, -75), [(-13.9, -75), (-12.4, -75), (-12.4, -68)], g),
        ("passage forward to the catapult room", (-16.4, g, -22), [(-16.7, -18), (-16.7, -14), (-16.2, 42.2),
                                                                  (-13.9, 42.2), (-12.4, 42.2), (-12.4, 63)], g),
        ("passage into the wardroom", (-16.2, g, 7.0), [(-13.9, 7.0), (-12.2, 7.0), (-10.5, 14)], g),
        ("passage into a cabin and its bunk room", (-16.2, g, 23.6), [(-13.9, 23.6), (-11.4, 23.6), (-10.0, 23.9),
                                                    (-8.8, 24.8), (-4.8, 25.1), (0, 25.0), (2.6, 25.0)], g),
        ("bridge aft past the console island", (-32.5, f[3], -55), [(-32.5, -60.5), (-27, -60.5)], f[3]),
    ]
    return out


def catwalk_routes(world):
    out = []
    for side, z in N.CATWALK_LADDERS:
        group = [i for i, name in enumerate(world.names) if name.startswith("collider_catwalk_ladder_")
                 and abs(world.lo[i, 2] - z - 0.01) < 2.7 and world.lo[i, 2] >= z - 0.01 and world.lo[i, 0] * side > -1]
        x = float((world.lo[group[0], 0] + world.hi[group[0], 0]) / 2)
        out.append(("catwalk ladder %s z %.0f" % ("port" if side > 0 else "starboard", z), (x, 17.2, z - 0.6),
                    [(x, z + 2.4), (x - side * 2.5, z + 2.4)], N.DECK))
    return out


def main():
    model = N.build()
    world = World(model)
    todo = routes() + catwalk_routes(world)
    bad = 0
    for name, start, points, expect in todo:
        inside = world.overlaps(start)
        ok, feet, why = world.walk(start, points)
        good = ok and abs(feet[1] - expect) < 0.1 and not inside
        bad += not good
        print("%-4s %-46s ends %7.2f %6.2f %8.2f%s%s" % ("ok" if good else "FAIL", name, *feet, "  " + why if why else "",
                                                        "  starts inside %s" % inside if inside else ""))
    for seat, (eye, _, off) in N.SEATS.items():
        inside = world.overlaps(off)
        ok, feet, _ = world.walk(off, [])
        good = not inside and abs(feet[1] - off[1]) < 0.15
        bad += not good
        print("%-4s dismount %-37s stands at %.2f %s" % ("ok" if good else "FAIL", seat, feet[1], inside or ""))
    for key, (x, y, z, _) in N.EMPLACEMENTS.items():
        # a mounted close-in weapon: 3.1 wide, 4.8 tall
        lo = np.array((x - 1.55, y + 0.05, z - 1.55))
        hi = np.array((x + 1.55, y + 4.8, z + 1.55))
        m = np.all((hi > world.lo + 1e-3) & (lo < world.hi - 1e-3), axis=1)
        hits = sorted({world.names[i] for i in np.nonzero(m)[0]})
        drawn = {}
        for node, rec in model.nodes.items():
            if node.startswith("18_"):
                continue
            for pos, _, _ in rec["prims"].values():
                t = np.array(pos).reshape(-1, 3, 3)
                inside = np.all((t.max(axis=1) > lo) & (t.min(axis=1) < hi), axis=1)
                if inside.any():
                    drawn[node] = drawn.get(node, 0) + int(inside.sum())
        good = not hits and not drawn
        bad += not good
        print("%-4s emplacement %-34s colliders %s drawn %s" % ("ok" if good else "FAIL", key, hits, drawn or ""))
    print("problems:", bad)


if __name__ == "__main__":
    main()

package com.wf.combinedassault.rail.map;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.RoutePlanner;
import com.wf.combinedassault.rail.net.TrackCursor;
import org.junit.jupiter.api.Test;

import java.util.Random;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RailMapTest {
    private final RailMap map = new RailMap();

    private int lay(Pose start, double x, double y, double z) {
        RailMap.Laid laid = map.lay(RailMap.toPoint(start, x, y, z).orElseThrow());
        assertNull(laid.refusal());
        return laid.edge();
    }

    private Pose end(int edge) {
        TrackSample s = new TrackSample();
        map.path(edge).sample(map.path(edge).length(), s);
        return Pose.of(s);
    }

    private double route(int from, double at, int to, double goal) {
        return new RoutePlanner().plan(map.net(), new TrackCursor(from, at, true), to, goal, e -> 0, false)
                .map(RoutePlanner.Route::length).orElse(-1.0);
    }

    @Test
    void piecesLaidEndToEndCarryATrain() {
        int a = lay(new Pose(0, 64, 0, 0, 0), 100, 64, 0);
        int b = lay(map.snap(101, 64, 1, 0, 3), 180, 65, 30);
        int c = lay(map.snap(180, 65, 30, 0, 3), 200, 65, 90);
        assertEquals(map.path(a).length() - 10 + map.path(b).length() + 5, route(a, 10, c, 5), 1e-9);
    }

    @Test
    void branchCutsTheTrackAndMakesASwitch() {
        int a = lay(new Pose(0, 64, 0, 0, 0), 100, 64, 0);
        Pose branch = map.snap(40, 64, 1, 0.3, 3);
        assertEquals(40, branch.x(), 1e-9);
        int b = lay(branch, 90, 64, 20);
        int rest = map.nearest(80, 64, 0, 0.1).edge();
        assertEquals(40, map.path(a).length(), 1e-9);
        assertEquals(60, map.path(rest).length(), 1e-9);
        assertEquals(40 + 10, route(a, 0, b, 10), 1e-9);
        assertEquals(40 + 10, route(a, 0, rest, 10), 1e-9);
        assertEquals(-1, new RoutePlanner().plan(map.net(), new TrackCursor(b, 5, false), rest, 5, e -> 0, false)
                .map(RoutePlanner.Route::length).orElse(-1.0));
        assertEquals(RailNetwork.end(rest, false), map.net().selected(map.net().to(a), RailNetwork.end(a, true)));
    }

    @Test
    void cuttingKeepsDamageAndFarSwitchInPlace() {
        int a = lay(new Pose(0, 64, 0, 0, 0), 100, 64, 0);
        int left = lay(new Pose(100, 64, 0, 0, 0), 160, 64, 25);
        int right = lay(new Pose(100, 64, 0, 0, 0), 160, 64, -25);
        map.net().setSwitch(map.net().to(a), RailNetwork.end(a, true), RailNetwork.end(right, false));
        map.net().breakSpan(a, 30, 70);
        lay(map.snap(50, 64, 0, 0, 1), 99, 64, 20);
        int rest = map.nearest(80, 64, 0, 0.1).edge();
        assertTrue(map.net().broken(a, 35) && !map.net().broken(a, 25));
        assertTrue(map.net().broken(rest, 15) && !map.net().broken(rest, 25));
        assertEquals(RailNetwork.end(right, false), map.net().selected(map.net().to(rest), RailNetwork.end(rest, true)));
        assertEquals(50 + 10, route(rest, 25, left, 35), 1e-9);
    }

    @Test
    void refusesWhatTrainsCannotUse() {
        int a = lay(new Pose(0, 64, 0, 0, 0), 100, 64, 0);
        assertTrue(RailMap.toPoint(new Pose(0, 64, 0, 0, 0), 5, 64, 10).isEmpty());
        assertTrue(RailMap.toPoint(new Pose(0, 64, 0, 0, 0), -20, 64, 1).isEmpty());
        assertEquals(RailMap.Refusal.TOO_STEEP, map.check(RailMap.toPoint(new Pose(0, 80, 50, 0, 0), 50, 86, 50).orElseThrow()));
        assertEquals(RailMap.Refusal.ANGLE, map.check(RailMap.toPoint(new Pose(50, 64, 0, 1, 0), 60, 64, 40).orElseThrow()));
        assertEquals(RailMap.Refusal.ANGLE, map.check(RailMap.toPoint(new Pose(100, 64, 0, 1, 0), 120, 64, 40).orElseThrow()));
        lay(end(a), 160, 64, 25);
        lay(end(a), 160, 64, -25);
        assertEquals(RailMap.Refusal.DOUBLE_SWITCH,
                map.check(RailMap.toPoint(end(a).turned(), 40, 64, 15).orElseThrow()));
    }

    @Test
    void girdersKeepToThemselves() {
        Pose start = new Pose(0, 80, 0, 0, 0);
        int a = map.lay(TrackKind.MONORAIL, RailMap.toPoint(TrackKind.MONORAIL, start, 100, 80, 0).orElseThrow()).edge();
        int rails = lay(new Pose(50, 64, -40, Math.PI / 2, 0), 50, 64, 40);
        assertEquals(TrackKind.MONORAIL, map.kind(a));
        assertEquals(TrackKind.RAILS, map.kind(rails));
        assertNull(map.nearest(50, 80, 0, 3));
        assertEquals(a, map.nearest(TrackKind.MONORAIL, 50, 80, 0, 3).edge());
        assertEquals(a, map.overhead(50, 66, 1, 3).edge());
        assertNull(map.overhead(50, 66, 5, 3));
        assertEquals(RailMap.Refusal.CROSSING, map.check(TrackKind.MONORAIL,
                RailMap.toPoint(TrackKind.MONORAIL, new Pose(50, 80, -40, Math.PI / 2, 0), 50, 80, 40).orElseThrow()));
        TrackPath steep = RailMap.toPoint(TrackKind.MONORAIL, new Pose(0, 80, 90, 0, 0), 100, 85, 90).orElseThrow();
        assertNull(map.check(TrackKind.MONORAIL, steep));
        assertEquals(RailMap.Refusal.TOO_STEEP, map.check(steep));
        RailMap loaded = RailMap.fromBytes(map.toBytes());
        assertArrayEquals(map.toBytes(), loaded.toBytes());
        assertEquals(TrackKind.MONORAIL, loaded.kind(a));
        map.remove(a);
        assertNull(map.overhead(50, 66, 1, 3));
    }

    @Test
    void joinsTheEndOfAnotherTrack() {
        int a = lay(new Pose(0, 64, 0, 0, 0), 100, 64, 0);
        int b = lay(new Pose(200, 66, 100, Math.PI / 2, 0), 200, 66, 180);
        TrackPath link = RailMap.toPose(end(a), new Pose(200, 66, 100, Math.PI / 2, 0)).orElseThrow();
        RailMap.Laid laid = map.lay(link);
        assertNull(laid.refusal());
        assertEquals(100 + link.length() + 7, route(a, 0, b, 7), 1e-6);
    }

    @Test
    void splitTracesTheSameGround() {
        Random r = new Random(5);
        TrackSample whole = new TrackSample();
        TrackSample part = new TrackSample();
        for (int i = 0; i < 200; i++) {
            Pose start = new Pose(r.nextInt(900), 70, r.nextInt(900), r.nextDouble() * 6, 0.02 * r.nextDouble());
            double bearing = start.heading() + r.nextDouble() - 0.5;
            double far = 80 + r.nextInt(100);
            TrackPath path = RailMap.toPoint(start, start.x() + far * Math.cos(bearing), 71, start.z() + far * Math.sin(bearing))
                    .orElseThrow();
            double cut = path.length() * (0.05 + 0.9 * r.nextDouble());
            TrackPath[] parts = path.split(cut);
            assertEquals(path.length(), parts[0].length() + parts[1].length(), 1e-9);
            for (int k = 0; k <= 40; k++) {
                double s = path.length() * k / 40;
                path.sample(s, whole);
                (s < cut ? parts[0] : parts[1]).sample(s < cut ? s : s - cut, part);
                assertEquals(whole.x, part.x, 1e-8);
                assertEquals(whole.y, part.y, 1e-8);
                assertEquals(whole.z, part.z, 1e-8);
                assertEquals(whole.grade, part.grade, 1e-9);
                assertEquals(whole.curvature, part.curvature, 1e-9);
            }
            assertArrayEquals(path.toBytes(), TrackPath.fromBytes(path.toBytes()).toBytes());
        }
    }

    @Test
    void savedMapFindsAndExtendsTheSameTrack() {
        int a = lay(new Pose(0, 64, 0, 0, 0), 100, 64, 0);
        lay(map.snap(40, 64, 0, 0, 1), 90, 64, 20);
        RailMap loaded = RailMap.fromBytes(map.toBytes());
        assertArrayEquals(map.toBytes(), loaded.toBytes());
        assertEquals(map.nearest(70, 64, 9, 5), loaded.nearest(70, 64, 9, 5));
        Pose end = loaded.snap(100, 64, 0, 0, 1);
        assertNotNull(end);
        assertNull(loaded.lay(RailMap.toPoint(end, 160, 64, 10).orElseThrow()).refusal());
        loaded.remove(a);
        assertNull(loaded.nearest(20, 64, 0, 1));
    }

    @Test
    void replayedChangesGiveTheSameMap() {
        Random r = new Random(9);
        for (int z = -50; z <= 50; z += 20) {
            lay(new Pose(0, 64, z, 0, 0), 200, 64, z);
        }
        RailMap copy = RailChange.all(map).apply(null);
        var kinds = new java.util.EnumMap<RailChange.Kind, Integer>(RailChange.Kind.class);
        for (int i = 0; i < 600; i++) {
            RailMap.Hit hit = map.nearest(r.nextInt(200), 64, r.nextInt(120) - 60, 12);
            RailChange change = null;
            if (i % 40 == 39 && hit != null) {
                change = RailChange.remove(hit.edge());
            } else if (i % 5 == 4 && hit != null) {
                double from = Math.max(0, hit.chainage() - 1);
                double to = Math.min(map.path(hit.edge()).length(), hit.chainage() + 2);
                change = i % 2 == 0 ? RailChange.damage(hit.edge(), from, to) : RailChange.repair(hit.edge(), from, to);
            } else {
                Pose start = map.snap(r.nextInt(200), 64, r.nextInt(120) - 60, r.nextDouble() * 6, 12);
                var path = start == null ? java.util.Optional.<TrackPath>empty()
                        : RailMap.toPoint(start, start.x() + (r.nextInt(60) + 30) * Math.cos(start.heading()),
                                64, start.z() + r.nextInt(30) - 15);
                if (path.isPresent() && map.check(path.get()) == null) {
                    change = RailChange.lay(path.get());
                }
            }
            if (change != null) {
                kinds.merge(change.kind(), 1, Integer::sum);
                change.apply(map);
                change.apply(copy);
                assertArrayEquals(map.toBytes(), copy.toBytes());
            }
        }
        assertTrue(kinds.size() == 4 && kinds.get(RailChange.Kind.LAY) > 30, kinds.toString());
    }

    @Test
    void layingWorksFarFromTheOrigin() {
        Random r = new Random(3);
        for (double far : new double[] {0, 7_374_582, -29_000_000}) {
            RailMap here = new RailMap();
            for (int i = 0; i < 300; i++) {
                double x = far + 0.5 + 400 * i;
                double heading = Math.PI / 12 * r.nextInt(24);
                double reach = 6 + r.nextInt(60);
                double turn = i % 3 == 0 ? 0 : (r.nextDouble() - 0.5) * reach / 60;
                Pose start = new Pose(x, 64, -far + 0.5, heading, 0);
                var path = RailMap.toPoint(start, x + reach * Math.cos(heading + turn), 64, -far + 0.5 + reach * Math.sin(heading + turn));
                assertTrue(path.isPresent(), far + " #" + i + " no curve, reach " + reach + " turn " + turn);
                assertNull(here.check(path.get()), far + " #" + i);
                here.lay(path.get());
                TrackSample s = new TrackSample();
                path.get().sample(path.get().length(), s);
                Pose next = here.snap(s.x, s.y, s.z, 0, 0.5);
                var more = RailMap.toPoint(next, s.x + 20 * Math.cos(s.heading), 64, s.z + 20 * Math.sin(s.heading));
                assertTrue(more.isPresent(), far + " #" + i + " no continuation");
                assertNull(here.lay(more.get()).refusal(), far + " #" + i + " continuation");
            }
        }
    }

    @Test
    void bedCoversTheRailsWithoutHoles() {
        TrackPath path = RailMap.toPoint(new Pose(0.5, 64, 0.5, 0.7, 0), 60, 66, 90).orElseThrow();
        var bed = new java.util.HashMap<Long, RailMap.Bed>();
        RailMap.bed(path).forEach(b -> bed.put((long) b.x() << 32 | b.z() & 0xFFFFFFFFL, b));
        TrackSample s = new TrackSample();
        for (double at = 0; at <= path.length(); at += 0.1) {
            path.sample(at, s);
            for (double side : new double[] {-0.75, 0, 0.75}) {
                int x = (int) Math.floor(s.x - Math.sin(s.heading) * side);
                int z = (int) Math.floor(s.z + Math.cos(s.heading) * side);
                RailMap.Bed b = bed.get((long) x << 32 | z & 0xFFFFFFFFL);
                assertNotNull(b);
                double top = b.y() + b.layer() / 8.0;
                assertTrue(top >= s.y - 1e-6 && top <= s.y + 0.3, top + " vs " + s.y);
            }
        }
    }

    @Test
    void powerCrossesJointsAndStopsAtBareOrBrokenTrack() {
        int a = lay(new Pose(0, 64, 0, 0, 0), 100, 64, 0);
        int b = lay(map.snap(100, 64, 0, 0, 1), 200, 64, 0);
        int c = lay(map.snap(200, 64, 0, 0, 1), 300, 64, 0);
        map.supply(a, Supply.OVERHEAD, true);
        map.supply(b, Supply.OVERHEAD, true);
        map.mark(new Mark(0, Mark.Kind.SUBSTATION, a, 10, true, "", 7, 0));
        PowerGrid grid = new PowerGrid(map, Supply.OVERHEAD);
        assertEquals(List.of(7L), grid.substations(grid.section(b, 90)));
        assertEquals(-1, grid.section(c, 10));

        map.damage(a, 50, 52);
        grid = new PowerGrid(map, Supply.OVERHEAD);
        assertEquals(-1, grid.section(a, 51));
        assertEquals(List.of(7L), grid.substations(grid.section(a, 49)));
        assertEquals(List.of(), grid.substations(grid.section(b, 90)));

        map.repair(a, 50, 52);
        lay(map.snap(40, 64, 0, 0.3, 1), 90, 64, 20);
        RailMap read = RailMap.fromBytes(map.toBytes());
        grid = new PowerGrid(read, Supply.OVERHEAD);
        assertEquals(List.of(7L), grid.substations(grid.section(b, 90)));
        assertEquals(-1, grid.section(read.nearest(88, 64, 19, 2).edge(), 45));
    }
}

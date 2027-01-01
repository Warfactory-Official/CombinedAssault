package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.consist.Controls;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.TrackCursor;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrainsTest {
    private static final CarSpec LOCO = new CarSpec(18, 138_000, 1.8, 1.435, 300_000, 400_000, 2_000_000, 27, 138_000, 0.35 * 18, 1);
    private static final CarSpec WAGON = new CarSpec(14, 24_000, 1.6, 1.435, 150_000, 0, 0, 33, 0, 0.35 * 14, 1);

    private final RailMap map = new RailMap();
    private final Trains trains = new Trains(map.net());

    TrainsTest() {
        map.onCut(trains::edgeCut);
        trains.buffers(end -> map.buffer(end) != null);
    }

    private int lay(Pose start, double x, double z) {
        RailMap.Laid laid = map.lay(RailMap.toPoint(start, x, 64, z).orElseThrow());
        assertNull(laid.refusal());
        return laid.edge();
    }

    private UUID place(CarSpec spec, double x, double z, boolean forward) {
        RailMap.Hit hit = map.nearest(x, 64, z, 1);
        UUID id = new UUID(0, trains.all().size() + 100L * Math.round(x));
        assertNotNull(trains.place(id, spec, 0, new TrackCursor(hit.edge(), hit.chainage(), forward)));
        return id;
    }

    private static Controls parked() {
        Controls c = new Controls();
        c.trainBrake = 1;
        c.locoBrake = 1;
        return c;
    }

    /** Drives the loco's train toward the loco's own front (1) or back (-1). */
    private void drive(UUID loco, int way, double throttle, double brake, int ticks) {
        for (int i = 0; i < ticks; i++) {
            trains.tick(t -> {
                int at = t.indexOf(loco);
                if (at == -1) {
                    return parked();
                }
                Controls c = new Controls();
                c.lead = at;
                c.throttle = throttle;
                c.trainBrake = brake;
                c.reverser = t.cars().get(at).turned() ? -way : way;
                return c;
            }, 1);
        }
    }

    private Map<UUID, double[]> where() {
        Map<UUID, double[]> out = new HashMap<>();
        TrackSample s = new TrackSample();
        for (Train t : trains.all()) {
            for (int i = 0; i < t.cars().size(); i++) {
                t.path().sample(t.consist().position(i), s);
                double heading = s.heading + (t.cars().get(i).turned() ? Math.PI : 0);
                out.put(t.cars().get(i).id(), new double[] {s.x, s.z, Math.cos(heading), Math.sin(heading)});
            }
        }
        return out;
    }

    private void assertNobodyJumped(Map<UUID, double[]> before, double most) {
        where().forEach((id, now) -> {
            double[] was = before.get(id);
            assertTrue(Math.hypot(now[0] - was[0], now[1] - was[1]) < most, id + " jumped");
            assertEquals(1, now[2] * was[2] + now[3] * was[3], 0.02, id + " turned round");
        });
    }

    @Test
    void couplesOnContactWhicheverWayTheCarsFace() {
        lay(new Pose(0, 64, 0, 0, 0), 250, 0);
        for (boolean locoForward : new boolean[] {true, false}) {
            for (boolean wagonForward : new boolean[] {true, false}) {
                UUID loco = place(LOCO, 60, 0, locoForward);
                UUID wagon = place(WAGON, 90, 0, wagonForward);
                Map<UUID, double[]> last = where();
                for (int i = 0; i < 400 && trains.all().size() > 1; i++) {
                    last = where();
                    drive(loco, locoForward ? 1 : -1, 0.15, 0, 1);
                    assertNobodyJumped(last, 0.6);
                }
                Train train = trains.of(loco);
                assertSame(train, trains.of(wagon));
                assertEquals(1, trains.all().size());
                double x = where().get(wagon)[0];
                drive(loco, locoForward ? -1 : 1, 0.5, 0, 200);
                assertTrue(where().get(wagon)[0] < x - 5, "the wagon must follow when pulled back");
                assertEquals(16, where().get(wagon)[0] - where().get(loco)[0], 0.1);
                trains.remove(loco);
                trains.remove(wagon);
                assertTrue(trains.all().isEmpty());
            }
        }
    }

    @Test
    void uncoupledWagonsStayBehind() {
        lay(new Pose(0, 64, 0, 0, 0), 250, 0);
        UUID loco = place(LOCO, 100, 0, true);
        UUID wagon = place(WAGON, 83.8, 0, true);
        drive(loco, -1, 0.15, 0, 60);
        Train train = trains.of(loco);
        assertSame(train, trains.of(wagon));
        drive(loco, 1, 0, 1, 200);
        trains.split(train, 0);
        double x = where().get(wagon)[0];
        drive(loco, 1, 0.5, 0, 200);
        assertEquals(2, trains.all().size());
        assertEquals(x, where().get(wagon)[0], 0.05);
        assertTrue(where().get(loco)[0] > 110);
    }

    @Test
    void theEndOfTheTrackStopsACrawlingTrain() {
        lay(new Pose(0, 64, 0, 0, 0), 120, 0);
        UUID loco = place(LOCO, 110.8, 0, true);
        trains.of(loco).consist().push(0.45);
        drive(loco, 1, 0, 0, 30);
        assertEquals(120 - 9, where().get(loco)[0], 1e-6);
        assertEquals(0, trains.of(loco).consist().speed(0), 1e-9);
        assertTrue(trains.derailing().isEmpty());
    }

    private int buffer(double x) {
        int end = map.openEnd(x, 64, 0, 1);
        map.mark(Mark.buffer(end, RailNetwork.atTo(end) ? map.path(RailNetwork.edgeOf(end)).length() : 0));
        return end;
    }

    @Test
    void aBufferStopHoldsWhatItCanTake() {
        lay(new Pose(0, 64, 0, 0, 0), 120, 0);
        buffer(120);
        UUID loco = place(LOCO, 90, 0, true);
        trains.of(loco).consist().push(5.9);
        drive(loco, 1, 0, 0, 120);
        assertEquals(120 - 9, where().get(loco)[0], 1e-6);
        assertEquals(0, trains.of(loco).consist().speed(0), 1e-9);
        assertTrue(trains.derailing().isEmpty() && trains.rammed().isEmpty());
        Trains.Bump bump = trains.bumps().get(loco);
        assertTrue(bump.lost() == bump.speed() && bump.speed() > 5 && bump.speed() < 7, "" + bump);
        drive(loco, 0, 0, 0, 20);
        assertTrue(trains.bumps().isEmpty(), "standing against it");
    }

    @Test
    void aBufferStopGivesWayToMore() {
        lay(new Pose(0, 64, 0, 0, 0), 120, 0);
        int end = buffer(0);
        UUID loco = place(LOCO, 60, 0, false);
        trains.of(loco).consist().push(10);
        double before = trains.of(loco).consist().energy();
        drive(loco, 1, 0, 0, 120);
        assertEquals(List.of(loco), trains.derailing());
        assertEquals(List.of(end), trains.rammed());
        double left = trains.of(loco).consist().energy();
        assertTrue(left > 0.8 * (before - Trains.BUFFER) && left <= before - Trains.BUFFER, "left " + left + " of " + before);
        Trains.Bump bump = trains.bumps().get(loco);
        assertTrue(bump.lost() > 0 && bump.lost() < bump.speed(), "" + bump);
    }

    @Test
    void trackGoesOnOnlyWithoutTheBufferStop() {
        int edge = lay(new Pose(0, 64, 0, 0, 0), 120, 0);
        int end = buffer(120);
        var on = RailMap.toPoint(new Pose(120, 64, 0, 0, 0), 160, 64, 0).orElseThrow();
        assertEquals(RailMap.Refusal.BUFFERED, map.lay(on).refusal());
        lay(new Pose(60, 64, 0, 0, 0), 100, 12);
        int moved = map.openEnd(120, 64, 0, 1);
        assertTrue(moved != end && map.buffer(moved) != null, "lost where a switch cut the track");
        map.damage(RailNetwork.edgeOf(moved), map.path(RailNetwork.edgeOf(moved)).length() - 1, map.path(RailNetwork.edgeOf(moved)).length());
        assertNull(map.buffer(moved));
        assertNull(map.lay(on).refusal());
        assertEquals(-1, map.openEnd(120, 64, 0, 1));
        assertTrue(map.net().isLive(edge));
    }

    @Test
    void aTrainRunsOffTheEndOfTheTrack() {
        lay(new Pose(0, 64, 0, 0, 0), 120, 0);
        UUID loco = place(LOCO, 60, 0, true);
        trains.of(loco).consist().push(10);
        assertTrue(trains.permitted(trains.of(loco)) < 8);
        drive(loco, 1, 0, 0, 120);
        assertEquals(List.of(loco), trains.derailing());
        assertTrue(trains.of(loco).consist().speed(0) > 5);
    }

    @Test
    void takenOrShortTrackRefusesACar() {
        lay(new Pose(0, 64, 0, 0, 0), 60, 0);
        place(LOCO, 20, 0, true);
        assertNull(trains.place(new UUID(1, 1), WAGON, 0, new TrackCursor(0, 30, true)));
        assertNull(trains.place(new UUID(1, 1), WAGON, 0, new TrackCursor(0, 57, true)));
        assertNotNull(trains.place(new UUID(1, 1), WAGON, 0, new TrackCursor(0, 40, true)));
    }

    @Test
    void layingASwitchUnderATrainDoesNotMoveIt() {
        int main = lay(new Pose(0, 64, 0, 0, 0), 200, 0);
        for (boolean forward : new boolean[] {true, false}) {
            UUID loco = place(LOCO, forward ? 100 : 160, 0, forward);
            Map<UUID, double[]> before = where();
            lay(map.snap(forward ? 104 : 157, 64, 0, 0, 1), forward ? 170 : 199, forward ? 25 : -6);
            assertNobodyJumped(before, 1e-6);
            Map<UUID, double[]> then = where();
            drive(loco, 1, 0.3, 0, 40);
            assertTrue(Math.abs(where().get(loco)[0] - then.get(loco)[0]) > 0.5);
        }
        assertTrue(trains.holds(main) || trains.holds(main + 1) || trains.holds(main + 2));
    }

    @Test
    void joiningAcrossASwitchKeepsEveryCarOnItsTrack() {
        lay(new Pose(0, 64, 0, 0, 0), 60, 0);
        lay(new Pose(60, 64, 0, 0, 0), 200, 0);
        int branch = lay(new Pose(60, 64, 0, 0, 0), 130, 30);
        int node = map.net().from(branch);
        UUID wagon = place(WAGON, 60.5, 0, true);
        int stem = com.wf.combinedassault.rail.net.RailNetwork.end(0, true);
        map.net().setSwitch(node, stem, com.wf.combinedassault.rail.net.RailNetwork.end(branch, false));
        UUID loco = place(LOCO, 30, 0, true);
        for (int i = 0; i < 400 && trains.all().size() > 1; i++) {
            Map<UUID, double[]> before = where();
            drive(loco, 1, 0.15, 0, 1);
            assertNobodyJumped(before, 0.6);
        }
        assertEquals(1, trains.all().size());
        drive(loco, 1, 0.3, 0, 200);
        assertTrue(where().get(wagon)[0] > 75);
        assertEquals(0, where().get(wagon)[1], 1e-9);
        assertEquals(0, where().get(loco)[1], 1e-9);
    }

    @Test
    void brakesWorkFromWhicheverCarLeads() {
        lay(new Pose(0, 64, 0, 0, 0), 250, 0);
        UUID loco = place(LOCO, 40, 0, true);
        place(WAGON, 62, 0, true);
        place(WAGON, 80, 0, true);
        drive(loco, 1, 0.3, 0, 400);
        Train t = trains.of(loco);
        assertEquals(3, t.cars().size());
        assertEquals(2, t.indexOf(loco));
        drive(loco, 1, 0, 1, 4);
        assertTrue(t.consist().brakePressure(2) > t.consist().brakePressure(0));
        drive(loco, 1, 0, 1, 600);
        assertEquals(0, t.consist().speed(0), 1e-9);
    }

    @Test
    void savedTrainsGoOnExactlyAsBefore() {
        lay(new Pose(0, 64, 0, 0, 0), 250, 0);
        UUID loco = place(LOCO, 40, 0, false);
        place(WAGON, 62, 0, true);
        drive(loco, -1, 0.4, 0, 300);
        Trains loaded = Trains.fromBytes(trains.toBytes(), map.net());
        assertArrayEquals(trains.toBytes(), loaded.toBytes());
        for (Trains t : List.of(trains, loaded)) {
            for (int i = 0; i < 100; i++) {
                t.tick(x -> parked(), 1);
            }
        }
        assertArrayEquals(trains.toBytes(), loaded.toBytes());
        assertNotNull(loaded.of(loco));
    }

    @Test
    void warnsBeforeACurveInTimeToBrake() {
        lay(new Pose(0, 64, 0, 0, 0), 250, 0);
        lay(new Pose(250, 64, 0, 0, 0), 290, 25);
        UUID loco = place(LOCO, 20, 0, true);
        assertEquals(Double.POSITIVE_INFINITY, trains.permitted(trains.of(loco)));
        boolean warned = false;
        for (int i = 0; i < 2000 && !warned; i++) {
            drive(loco, 1, 1, 0, 1);
            warned = trains.of(loco).consist().speed(0) > trains.permitted(trains.of(loco));
        }
        assertTrue(warned);
        for (int i = 0; i < 2000 && where().get(loco)[0] < 255; i++) {
            boolean fast = trains.of(loco).consist().speed(0) > 0.9 * trains.permitted(trains.of(loco));
            drive(loco, 1, 0.2, fast ? 1 : 0, 1);
            assertTrue(trains.of(loco).consist().tipRatio(0) < 0.75, "tip " + trains.of(loco).consist().tipRatio(0));
        }
        assertTrue(where().get(loco)[0] >= 255);
    }
}

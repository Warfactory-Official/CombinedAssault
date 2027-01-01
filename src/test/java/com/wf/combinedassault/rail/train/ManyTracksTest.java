package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.consist.Controls;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.TrackCursor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManyTracksTest {
    private static final double D = CarSpec.SPACING;

    private final RailMap map = new RailMap();
    private final Trains trains = new Trains(map.net());
    private long ids;

    ManyTracksTest() {
        map.onCut(trains::edgeCut);
        trains.ground(map::beside);
    }

    private static CarSpec car(double length, double bogies, int tracks) {
        return new CarSpec(length, 100_000, 1.5, 1.435 + (tracks - 1) * D, 300_000, 300_000, 2_000_000, 27, 100_000, bogies, tracks);
    }

    private void lay(Pose start, Pose end) {
        lay(start, end, 1);
    }

    /** As the track item lays them: the first from {@code start}, the others to its right. */
    private void lay(Pose start, Pose end, int tracks) {
        TrackPath path = RailMap.toPose(start, end).orElseThrow();
        for (int i = 0; i < tracks; i++) {
            assertNull(map.lay(path.parallel(i * D).orElseThrow()).refusal());
        }
    }

    private void straight(int tracks, double length) {
        lay(new Pose(0, 64, 0, 0, 0), new Pose(length, 64, 0, 0, 0), tracks);
    }

    private UUID place(CarSpec spec, double x, double z, boolean forward) {
        RailMap.Hit hit = map.nearest(x, 64, z, 1);
        UUID id = new UUID(0, ++ids);
        return trains.place(id, spec, 0, new TrackCursor(hit.edge(), hit.chainage(), forward)) == null ? null : id;
    }

    /** Toward +x, or back. */
    private void drive(UUID car, int way, double throttle, int ticks) {
        for (int i = 0; i < ticks && trains.of(car) != null; i++) {
            trains.tick(t -> {
                Controls c = new Controls();
                int at = t.indexOf(car);
                if (at == -1) {
                    c.trainBrake = c.locoBrake = 1;
                    return c;
                }
                c.lead = at;
                c.throttle = throttle;
                c.reverser = way;
                return c;
            }, 1);
        }
    }

    private double[] middle(UUID car) {
        Train t = trains.of(car);
        int i = t.indexOf(car);
        TrackSample s = new TrackSample();
        t.path().sample(t.consist().position(i), s);
        double by = t.cars().get(i).middle();
        return new double[] {s.x - Math.sin(s.heading) * by, s.z + Math.cos(s.heading) * by};
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4, 8, 16})
    void standsInTheMiddleOfItsTracksWhicheverItIsSetDownOn(int tracks) {
        straight(tracks, 200);
        for (int on = 0; on < tracks; on++) {
            for (boolean forward : new boolean[] {true, false}) {
                UUID id = place(car(18, 6.3, tracks), 100, on * D, forward);
                assertNotNull(id, "track " + on);
                assertEquals(100, middle(id)[0], 1e-6);
                assertEquals((tracks - 1) * D / 2, middle(id)[1], 1e-6);
                for (int track = 0; track < tracks; track++) {
                    assertNull(place(car(14, 4.9, 1), 105, track * D, true), "room on track " + track);
                    assertTrue(trains.holds(map.nearest(100, 64, track * D, 1).edge()));
                }
                trains.remove(id);
                assertNotNull(id = place(car(14, 4.9, 1), 105, on * D, true));
                trains.remove(id);
            }
        }
    }

    @Test
    void needsAllItsTracks() {
        straight(3, 200);
        assertNull(place(car(18, 6.3, 4), 100, 0, true));
        assertNotNull(place(car(18, 6.3, 3), 100, 0, true));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 4, 16})
    void runsRoundACurveOnAllOfThem(int tracks) {
        // Turns right, so the last is the innermost.
        double r = 40 + tracks * D;
        Pose a = new Pose(0, 64, 0, 0, 0), b = new Pose(60, 64, 0, 0, 0), c = new Pose(60 + r, 64, r, Math.PI / 2, 0), d = new Pose(60 + r, 64, r + 60, Math.PI / 2, 0);
        lay(a, b, tracks);
        lay(b, c, tracks);
        lay(c, d, tracks);
        for (int lead : new int[] {0, tracks - 1}) {
            UUID id = place(car(18, 6.3, tracks), 20, lead * D, true);
            assertNotNull(id);
            double[] last = middle(id);
            double widest = 0;
            for (int i = 0; i < 4000 && middle(id)[1] < r + 30; i++) {
                drive(id, 1, trains.of(id).consist().speed(0) < 9 ? 0.2 : 0, 1);
                assertEquals(java.util.Map.of(), trains.refused(), "at " + last[0] + " " + last[1]);
                assertEquals(java.util.List.of(), trains.derailing());
                double[] now = middle(id);
                widest = Math.max(widest, Math.hypot(now[0] - last[0], now[1] - last[1]));
                last = now;
            }
            assertEquals(60 + r - (tracks - 1) * D / 2, last[0], 0.1);
            assertTrue(last[1] >= r + 30, "stopped at " + last[0] + " " + last[1]);
            assertTrue(widest < 1.6, "jumped " + widest);
            trains.remove(id);
        }
    }

    @Test
    void standsWhereOneOfItsTracksEndsAndDerailsThereAtSpeed() {
        lay(new Pose(0, 64, 0, 0, 0), new Pose(200, 64, 0, 0, 0));
        lay(new Pose(0, 64, D, 0, 0), new Pose(100, 64, D, 0, 0));
        UUID id = place(car(18, 6.3, 2), 92, 0, true);
        drive(id, 1, 0.02, 400);
        assertEquals(java.util.List.of(), trains.derailing());
        assertEquals(Trains.Refusal.NO_TRACK, trains.refused().get(id));
        assertEquals(100 - 6.3, middle(id)[0], 0.3);
        drive(id, -1, 0.1, 200);
        assertTrue(middle(id)[0] < 90, "cannot back out");
        trains.remove(id);

        id = place(car(18, 6.3, 2), 30, 0, true);
        for (int i = 0; i < 2000 && trains.derailing().isEmpty(); i++) {
            drive(id, 1, 1, 1);
        }
        assertEquals(java.util.List.of(id), trains.derailing());
        assertEquals(100 - 6.3, middle(id)[0], 2);
    }

    @Test
    void itsLimitComesDownBeforeTrackItCannotTake() {
        lay(new Pose(0, 64, 0, 0, 0), new Pose(250, 64, 0, 0, 0));
        lay(new Pose(0, 64, D, 0, 0), new Pose(100, 64, D, 0, 0));
        UUID id = place(car(18, 6.3, 2), 30, 0, true);
        assertEquals(Double.POSITIVE_INFINITY, trains.permitted(trains.of(id), 1));
        for (int i = 0; i < 2000 && middle(id)[0] < 85; i++) {
            drive(id, 1, 0.1, 1);
        }
        assertTrue(trains.permitted(trains.of(id), 1) < 3.5, "limit " + trains.permitted(trains.of(id), 1));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5, 16})
    void couplesWhicheverTrackEachFollowsAndWhicheverWayItFaces(int tracks) {
        straight(tracks, 250);
        for (int lead : new int[] {0, 1, tracks - 1}) {
            for (boolean forward : new boolean[] {true, false}) {
                UUID loco = place(car(18, 6.3, tracks), 60, 0, true), other = place(car(18, 6.3, tracks), 90, lead * D, forward);
                for (int i = 0; i < 400 && trains.all().size() > 1; i++) {
                    drive(loco, 1, 0.15, 1);
                }
                assertSame(trains.of(loco), trains.of(other), "lead " + lead + " " + forward);
                double x = middle(other)[0];
                assertEquals((tracks - 1) * D / 2, middle(other)[1], 1e-6);
                assertEquals(18, x - middle(loco)[0], 0.2);
                drive(loco, trains.of(loco).cars().get(trains.of(loco).indexOf(loco)).turned() ? 1 : -1, 0.5, 200);
                assertEquals((tracks - 1) * D / 2, middle(other)[1], 1e-6);
                assertNotEquals(x, middle(other)[0], 5);
                trains.remove(loco);
                trains.remove(other);
            }
        }
    }

    @Test
    void stopsAtAWagonOnAnyOfItsTracksAndAWagonAtIt() {
        straight(4, 250);
        for (int track = 0; track < 4; track++) {
            UUID wide = place(car(18, 6.3, 4), 60, D, true), one = place(car(14, 4.9, 1), 90, track * D, true);
            drive(wide, 1, 0.03, 900);
            assertEquals(2, trains.all().size(), "coupled on track " + track);
            assertEquals(90 - 7 - 9, middle(wide)[0], 0.5, "track " + track);
            drive(wide, -1, 0.3, 200);
            assertTrue(middle(wide)[0] < 70, "cannot back away");
            drive(one, -1, 0.03, 1500);
            assertEquals(middle(wide)[0] + 9 + 7, middle(one)[0], 0.5, "track " + track);
            trains.remove(wide);
            trains.remove(one);
        }
    }

    @Test
    void doesNotCoupleToOneOnOtherTracks() {
        straight(3, 250);
        UUID a = place(car(18, 6.3, 2), 60, 0, true);
        UUID b = place(car(18, 6.3, 2), 90, 2 * D, false);
        assertEquals(D / 2, middle(a)[1], 1e-6);
        assertEquals(D * 1.5, middle(b)[1], 1e-6);
        drive(a, 1, 0.03, 900);
        assertEquals(2, trains.all().size());
        assertEquals(72, middle(a)[0], 0.5);
    }

    @Test
    void aLongCarStandsBeforeACurveTooTightForIt() {
        for (double r : new double[] {27, 40, 60, 100}) {
            for (double length : new double[] {18, 35}) {
                RailMap map = new RailMap();
                Trains trains = new Trains(map.net());
                Pose bend = new Pose(60, 64, 0, 0, 0);
                for (Pose[] p : new Pose[][] {{new Pose(0, 64, 0, 0, 0), bend}, {bend, new Pose(60 + r, 64, r, Math.PI / 2, 0)},
                        {new Pose(60 + r, 64, r, Math.PI / 2, 0), new Pose(60 + r, 64, r + 60, Math.PI / 2, 0)}}) {
                    assertNull(map.lay(RailMap.toPose(p[0], p[1]).orElseThrow()).refusal());
                }
                UUID id = new UUID(1, 1);
                trains.place(id, car(length, 0.35 * length, 1), 0, new TrackCursor(map.nearest(20, 64, 0, 1).edge(), 20, true));
                boolean refused = false;
                for (int i = 0; i < 6000 && !refused; i++) {
                    trains.tick(t -> {
                        Controls c = new Controls();
                        c.throttle = t.consist().speed(0) < 0.4 ? 0.1 : 0;
                        c.reverser = 1;
                        return c;
                    }, 1);
                    refused = trains.refused().get(id) == Trains.Refusal.TIGHT;
                }
                assertTrue(trains.derailing().isEmpty());
                assertEquals(length > 18 && r < 47, refused, length + " m on " + r);
            }
        }
    }

    @Test
    void survivesASave() {
        straight(16, 200);
        UUID id = place(car(18, 6.3, 16), 100, 5 * D, false);
        double[] was = middle(id);
        Trains back = Trains.fromBytes(trains.toBytes(), map.net());
        back.ground(map::beside);
        Train.Car car = back.of(id).cars().getFirst();
        assertEquals(trains.of(id).cars().getFirst(), car);
        for (int track = 0; track < 16; track++) {
            assertTrue(back.holds(map.nearest(100, 64, track * D, 1).edge()));
        }
        assertFalse(back.room(car(14, 4.9, 1), new TrackCursor(map.nearest(100, 64, 0, 1).edge(), 100, true)));
        assertEquals(was[1], middle(id)[1], 1e-9);
    }

    @Test
    void tracksLaidTogetherStayBesideEachOther() {
        for (double turn : new double[] {1.2, Math.PI / 2, Math.PI}) {
            for (double climb : new double[] {0, 3}) {
                Pose a = new Pose(3, 64, 5, 0.7, 0), b = new Pose(3, 64, 5, 0.7, 0);
                double r = 130;
                double x = r * Math.sin(turn), z = r * (1 - Math.cos(turn));
                b = new Pose(3 + x * Math.cos(0.7) - z * Math.sin(0.7), 64 + climb, 5 + x * Math.sin(0.7) + z * Math.cos(0.7), 0.7 + turn, 0);
                TrackPath first = RailMap.toPose(a, b).orElseThrow();
                TrackSample s = new TrackSample(), o = new TrackSample(), end = new TrackSample();
                for (int track : new int[] {-15, -1, 1, 7, 15}) {
                    TrackPath beside = first.parallel(track * D).orElseThrow();
                    first.sample(first.length(), s);
                    beside.sample(beside.length(), end);
                    assertEquals(s.x - Math.sin(s.heading) * track * D, end.x, 0.01);
                    assertEquals(s.z + Math.cos(s.heading) * track * D, end.z, 0.01);
                    assertEquals(s.y, end.y, 0.01);
                    assertEquals(0, Math.IEEEremainder(s.heading - end.heading, 2 * Math.PI), 1e-9);
                    for (double at = 0; at < first.length(); at += 2) {
                        first.sample(at, s);
                        double px = s.x - Math.sin(s.heading) * track * D, pz = s.z + Math.cos(s.heading) * track * D;
                        double best = Double.POSITIVE_INFINITY, y = 0, heading = 0;
                        for (double t = 0; t < beside.length(); t += 0.02) {
                            beside.sample(t, o);
                            double away = Math.hypot(o.x - px, o.z - pz);
                            if (away < best) {
                                best = away;
                                y = o.y;
                                heading = o.heading;
                            }
                        }
                        assertTrue(best < 0.03, track + " is off by " + best + " at " + at);
                        assertEquals(s.y, y, 0.02);
                        assertEquals(0, Math.IEEEremainder(s.heading - heading, 2 * Math.PI), 2e-3);
                    }
                }
            }
        }
    }

    @Test
    void noTrackInsideTheCentreOfACurve() {
        TrackPath bend = RailMap.toPose(new Pose(0, 64, 0, 0, 0), new Pose(50, 64, 50, Math.PI / 2, 0)).orElseThrow();
        assertTrue(bend.parallel(60).isEmpty());
        assertTrue(bend.parallel(-60).isPresent());
    }

    /** Bogies 12.6 out of 17.5: the pad's boom reaches over the pit. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aLongCarHangsOutPastOpenTrackOnItsWheels(boolean forward) {
        straight(1, 120);
        UUID id = place(car(35, 12.6, 1), 102, 0, forward);
        for (int i = 0; i < 400; i++) {
            trains.of(id).consist().push(forward ? 0.4 : -0.4);
            drive(id, forward ? 1 : -1, 0, 1);
        }
        assertEquals(120 - 15, middle(id)[0], 1e-6);
        assertTrue(trains.derailing().isEmpty());
        assertEquals(0, trains.permitted(trains.of(id), forward ? 1 : -1), 1e-3);
        trains.of(id).consist().push(forward ? -1.5 : 1.5);
        drive(id, forward ? -1 : 1, 0, 100);
        assertTrue(middle(id)[0] < 120 - 17.5, "does not come back: " + middle(id)[0]);
        trains.remove(id);
        assertNotNull(place(car(35, 12.6, 1), 104, 0, forward));
        assertNull(place(car(35, 12.6, 1), 14.9, 0, forward));
        assertNull(place(car(18, 6.3, 1), 8.9, 0, forward));
    }

    @Test
    void aLongCarStaysShortOfABufferStop() {
        straight(1, 120);
        int end = map.openEnd(120, 64, 0, 1);
        map.mark(Mark.buffer(end, map.path(RailNetwork.edgeOf(end)).length()));
        trains.buffers(at -> map.buffer(at) != null);
        UUID id = place(car(35, 12.6, 1), 90, 0, true);
        trains.of(id).consist().push(1.5);
        drive(id, 1, 0, 400);
        assertEquals(120 - 17.5, middle(id)[0], 1e-6);
        assertNull(place(car(35, 12.6, 1), 104, 0, true));
    }

    @Test
    void aLongCarLeavesTheTrackAtSpeed() {
        straight(1, 120);
        UUID id = place(car(35, 12.6, 1), 90, 0, true);
        trains.of(id).consist().push(12);
        drive(id, 1, 0, 60);
        assertTrue(trains.derailing().contains(id));
    }
}

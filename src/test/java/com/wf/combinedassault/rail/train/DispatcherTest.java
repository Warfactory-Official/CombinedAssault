package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.consist.Controls;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailChange;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.net.TrackCursor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispatcherTest {
    private static final CarSpec LOCO = new CarSpec(18, 138_000, 1.8, 1.435, 300_000, 400_000, 2_000_000, 27, 138_000, 0.35 * 18, 1);
    private static final CarSpec WAGON = new CarSpec(14, 24_000, 1.6, 1.435, 150_000, 0, 0, 33, 0, 0.35 * 14, 1);

    private final RailMap map = new RailMap();
    private final Trains trains = new Trains(map.net());
    private final Dispatcher dispatcher = new Dispatcher(map, trains, change -> change.apply(map), yard());

    private double fill;
    private boolean powered;

    private Dispatcher.Yard yard() {
        return new Dispatcher.Yard() {
            @Override
            public double fill(UUID car) {
                return trains.of(car).cars().getFirst().id().equals(car) ? Double.NaN : fill;
            }

            @Override
            public boolean powered(long post) {
                return powered;
            }
        };
    }

    DispatcherTest() {
        map.onCut(trains::edgeCut);
    }

    private void lay(Pose start, double x, double z) {
        RailMap.Laid laid = map.lay(RailMap.toPoint(start, x, 64, z).orElseThrow());
        assertNull(laid.refusal());
    }

    /** Straight track along x, in pieces. */
    private void line(double from, double to, double z) {
        for (double x = from; x < to; x += 200) {
            lay(new Pose(x, 64, z, 0, 0), Math.min(to, x + 200), z);
        }
    }

    /** {@code east}: for trains going toward higher x. */
    private void mark(Mark.Kind kind, double x, double z, boolean east, String name) {
        RailMap.Hit hit = map.nearest(x, 64, z, 1);
        RailChange.mark(new Mark(0, kind, hit.edge(), hit.chainage(), east, name, map.marks().size(), 0)).apply(map);
    }

    private UUID train(double x, double z, int wagons) {
        UUID loco = place(LOCO, x, z);
        for (int i = 0; i < wagons; i++) {
            UUID wagon = place(WAGON, x - 16.2 - 14.2 * i, z);
            trains.of(wagon).consist().stopShifted(0.35 * (i + 1));
        }
        tick();
        assertEquals(wagons + 1, trains.of(loco).cars().size());
        return loco;
    }

    private UUID place(CarSpec spec, double x, double z) {
        RailMap.Hit hit = map.nearest(x, 64, z, 1);
        UUID id = UUID.nameUUIDFromBytes((x + "," + z).getBytes());
        assertNotNull(trains.place(id, spec, 0, new TrackCursor(hit.edge(), hit.chainage(), true)));
        return id;
    }

    private double x(UUID car) {
        Train t = trains.of(car);
        var s = new com.wf.combinedassault.rail.geom.TrackSample();
        t.path().sample(t.consist().position(t.indexOf(car)), s);
        return s.x;
    }

    private void tick() {
        dispatcher.tick();
        trains.tick(t -> {
            Controls c = dispatcher.drive(t);
            if (c == null) {
                c = new Controls();
                c.trainBrake = 1;
            }
            return c;
        }, 1);
        assertTrue(trains.derailing().isEmpty(), "derailed");
    }

    private interface Until {
        boolean met();
    }

    private int run(int ticks, Until until) {
        for (int i = 0; i < ticks; i++) {
            tick();
            if (until.met()) {
                return i;
            }
        }
        throw new AssertionError("not within " + ticks + " ticks; trains at " + trains.all().stream()
                .map(t -> t.path().cursor(t.consist().head()).edge + "@" + t.path().cursor(t.consist().head()).chainage + " v " + t.consist().speed(0)).toList());
    }

    private static Schedule stops(int wait, String... names) {
        return new Schedule(java.util.Arrays.stream(names).map(n -> new Schedule.Stop(n, Schedule.Until.TIME, wait)).toList());
    }

    private boolean waits(UUID loco, int stop) {
        return dispatcher.state(loco) == Dispatcher.State.WAITING && dispatcher.next(loco) == stop;
    }

    @Test
    void shuttlesBetweenTwoStops() {
        line(0, 1000, 0);
        mark(Mark.Kind.STOP, 950, 0, true, "East");
        mark(Mark.Kind.STOP, 30, 0, false, "West");
        UUID loco = train(150, 0, 4);
        dispatcher.schedule(loco, stops(100, "East", "West"));
        for (int round = 0; round < 2; round++) {
            run(3000, () -> waits(loco, 0));
            assertEquals(950 - 9, x(loco), 1.6);
            int stood = run(200, () -> !waits(loco, 0));
            assertTrue(stood >= 99, "left after " + stood);
            run(4000, () -> waits(loco, 1));
            assertEquals(1, trains.all().size());
            Train t = trains.of(loco);
            assertEquals(30, Math.min(x(t.cars().getFirst().id()) - 9, x(t.cars().getLast().id()) - 7), 1.6);
        }
    }

    @Test
    void anEditedScheduleGoesOnFromItsStop() {
        Schedule round = stops(100, "A", "B", "A", "C");
        assertEquals(2, stops(5, "A", "B", "A", "D").resume(round, 2));
        assertEquals(3, stops(5, "X", "A", "B", "A", "C").resume(round, 2));
        assertEquals(0, stops(5, "A", "C").resume(round, 1), "a deleted stop hands over to the next one kept");
        assertEquals(0, stops(5, "A", "B").resume(round, 3));
        assertEquals(0, stops(5, "X", "Y").resume(round, 2));
    }

    @Test
    void anEditKeepsTheTimeStoodAtAStop() {
        line(0, 1000, 0);
        mark(Mark.Kind.STOP, 950, 0, true, "East");
        mark(Mark.Kind.STOP, 30, 0, false, "West");
        UUID loco = train(150, 0, 4);
        dispatcher.schedule(loco, stops(100, "West", "East"));
        run(6000, () -> waits(loco, 1));
        for (int i = 0; i < 60; i++) {
            tick();
        }
        dispatcher.schedule(loco, stops(100, "Depot", "West", "East"));
        assertTrue(waits(loco, 2));
        int stood = run(200, () -> !waits(loco, 2));
        assertTrue(stood > 30 && stood < 45, "left after " + stood + " more");
    }

    @Test
    void waitsAtASignalForTheTrainAhead() {
        line(0, 1000, 0);
        mark(Mark.Kind.STOP, 900, 0, true, "A");
        mark(Mark.Kind.SIGNAL, 500, 0, true, "");
        UUID parked = place(WAGON, 700, 0);
        UUID loco = train(150, 0, 3);
        dispatcher.schedule(loco, stops(100, "A"));
        run(3000, () -> dispatcher.state(loco) == Dispatcher.State.HELD && trains.of(loco).consist().speed(0) == 0);
        assertEquals(499, x(loco) + 9, 2);
        trains.remove(parked);
        run(3000, () -> waits(loco, 0));
        assertEquals(891, x(loco), 1.6);
    }

    @Test
    void stopsShortOfATrainWithoutSignals() {
        line(0, 1000, 0);
        mark(Mark.Kind.STOP, 900, 0, true, "A");
        place(WAGON, 700, 0);
        UUID loco = train(150, 0, 3);
        dispatcher.schedule(loco, stops(100, "A"));
        run(3000, () -> x(loco) > 600 && trains.of(loco).consist().speed(0) == 0);
        assertEquals(2, trains.all().size());
        assertEquals(700 - 7 - 5, x(loco) + 9, 2);
        assertEquals(Dispatcher.State.BEHIND, dispatcher.state(loco));
    }

    @Test
    void takesTheBranchToItsStop() {
        line(0, 600, 0);
        lay(map.snap(300, 64, 0, 0, 1), 420, 30);
        mark(Mark.Kind.STOP, 415, 28, true, "Yard");
        mark(Mark.Kind.STOP, 580, 0, true, "Main");
        UUID loco = train(150, 0, 2);
        dispatcher.schedule(loco, stops(20, "Yard", "Main"));
        run(3000, () -> waits(loco, 0));
        assertTrue(x(loco) > 380 && x(loco) < 415);
        assertTrue(Math.abs(map.path(trains.of(loco).path().cursor(trains.of(loco).consist().head()).edge).length()) < 140);
    }

    @Test
    void oneWayTrackIsNotTakenBackwards() {
        line(0, 600, 0);
        mark(Mark.Kind.STOP, 580, 0, true, "East");
        mark(Mark.Kind.SIGNAL, 400, 0, false, "");
        UUID loco = train(150, 0, 1);
        dispatcher.schedule(loco, stops(20, "East"));
        for (int i = 0; i < 100; i++) {
            tick();
        }
        assertEquals(Dispatcher.State.NO_WAY, dispatcher.state(loco));
        mark(Mark.Kind.SIGNAL, 400, 0, true, "");
        run(3000, () -> waits(loco, 0));
    }

    @Test
    void trainsMergeInTurn() {
        line(0, 1000, 0);
        lay(new Pose(500, 64, 0, Math.PI, 0), 380, -30);
        lay(map.snap(380, 64, -30, Math.PI, 3), 260, -60);
        mark(Mark.Kind.SIGNAL, 370, 0, true, "");
        RailMap.Hit side = map.nearest(380, 64, -30, 3);
        double at = Math.min(5, side.chainage());
        RailChange.mark(new Mark(0, Mark.Kind.SIGNAL, side.edge(), side.chainage() > 5 ? side.chainage() - 1 : at, false, "", 0, 0)).apply(map);
        mark(Mark.Kind.SIGNAL, 620, 0, true, "");
        mark(Mark.Kind.SIGNAL, 800, 0, true, "");
        mark(Mark.Kind.STOP, 980, 0, true, "End");
        mark(Mark.Kind.STOP, 760, 0, true, "Mid");
        UUID one = train(300, 0, 1);
        RailMap.Hit start = map.nearest(280, 64, -57, 6);
        UUID two = new UUID(7, 7);
        TrackCursor cursor = new TrackCursor(start.edge(), start.chainage(), false);
        assertNotNull(trains.place(two, LOCO, 0, cursor));
        dispatcher.schedule(one, stops(20, "End"));
        dispatcher.schedule(two, stops(20, "Mid"));
        boolean[] done = new boolean[2];
        run(4000, () -> {
            assertEquals(2, trains.all().size(), "met");
            done[0] |= waits(one, 0);
            done[1] |= waits(two, 0);
            return done[0] && done[1];
        });
    }

    @Test
    void leavesWhenTheConditionIsMet() {
        line(0, 400, 0);
        mark(Mark.Kind.STOP, 300, 0, true, "A");
        UUID loco = train(150, 0, 2);
        dispatcher.schedule(loco, new Schedule(List.of(new Schedule.Stop("A", Schedule.Until.FULL, 0),
                new Schedule.Stop("A", Schedule.Until.EMPTY, 0), new Schedule.Stop("A", Schedule.Until.IDLE, 60),
                new Schedule.Stop("A", Schedule.Until.REDSTONE, 0), new Schedule.Stop("A", Schedule.Until.TIME, 5))));
        run(3000, () -> waits(loco, 0));
        fill = 0.9;
        stays(loco, 0, 100);
        fill = 1;
        run(100, () -> waits(loco, 1));
        stays(loco, 1, 100);
        fill = 0;
        run(100, () -> waits(loco, 2));
        for (int i = 0; i < 5; i++) {
            fill += 0.1;
            stays(loco, 2, 40);
        }
        run(100, () -> waits(loco, 3));
        stays(loco, 3, 100);
        powered = true;
        run(100, () -> waits(loco, 4));
    }

    private void stays(UUID loco, int stop, int ticks) {
        for (int i = 0; i < ticks; i++) {
            tick();
            assertTrue(waits(loco, stop), "left stop " + stop);
        }
    }

    @Test
    void aSecondTrainTakesTheFreeStopOfThatName() {
        line(0, 600, 0);
        lay(map.snap(300, 64, 0, 0, 1), 420, 30);
        mark(Mark.Kind.STOP, 415, 28, true, "Yard");
        mark(Mark.Kind.STOP, 580, 0, true, "Yard");
        UUID one = train(200, 0, 1);
        UUID two = train(120, 0, 1);
        dispatcher.schedule(one, stops(70000, "Yard"));
        dispatcher.schedule(two, stops(70000, "Yard"));
        run(4000, () -> waits(one, 0) && waits(two, 0));
        assertTrue(Math.abs(x(one) - x(two)) > 100);
    }

    private void limit(String name, int trains) {
        Mark mark = map.marks().stream().filter(m -> m.name().equals(name)).findFirst().orElseThrow();
        map.unmark(mark.id());
        map.mark(mark.withLimit(trains));
    }

    @Test
    void aFullStopKeepsTheNextTrainWhereItIs() {
        line(0, 1600, 0);
        mark(Mark.Kind.STOP, 980, 0, true, "Yard");
        mark(Mark.Kind.STOP, 1580, 0, true, "End");
        limit("Yard", 1);
        limit("End", 1);
        UUID last = train(1550, 0, 0);
        UUID one = train(600, 0, 1);
        UUID two = train(200, 0, 1);
        double start = x(two);
        dispatcher.schedule(last, stops(70000, "End"));
        dispatcher.schedule(one, stops(20, "Yard", "End"));
        dispatcher.schedule(two, stops(70000, "Yard"));
        run(4000, () -> dispatcher.next(one) == 1 && dispatcher.state(one) == Dispatcher.State.FULL);
        for (int i = 0; i < 200; i++) {
            tick();
            assertEquals(Dispatcher.State.FULL, dispatcher.state(two), "the train still standing there does not count");
            assertEquals(start, x(two), 0.5);
        }
        Dispatcher again = new Dispatcher(map, trains, c -> {
        }, yard());
        again.read(dispatcher.toBytes());
        assertArrayEquals(dispatcher.toBytes(), again.toBytes());
        dispatcher.schedule(last, null);
        run(6000, () -> waits(two, 0));
        assertTrue(x(one) > 1000, "still in the way");
    }

    @Test
    void aLowerLimitTurnsNobodyBackOnTheWay() {
        line(0, 1000, 0);
        mark(Mark.Kind.STOP, 980, 0, true, "Yard");
        UUID one = train(600, 0, 1);
        UUID two = train(200, 0, 1);
        dispatcher.schedule(one, stops(70000, "Yard"));
        dispatcher.schedule(two, stops(70000, "Yard"));
        run(200, () -> trains.of(two).consist().speed(0) > 1);
        limit("Yard", 1);
        run(4000, () -> waits(one, 0));
        run(4000, () -> dispatcher.state(two) == Dispatcher.State.BEHIND && trains.of(two).consist().speed(0) == 0);
        assertTrue(x(two) > 900);
    }

    @Test
    void marksSurviveCutsAndSaves() {
        line(0, 200, 0);
        mark(Mark.Kind.STOP, 150, 0, true, "Here");
        mark(Mark.Kind.CHAIN, 40, 0, false, "");
        lay(map.snap(100, 64, 0, 0, 1), 180, 20);
        RailMap loaded = RailMap.fromBytes(map.toBytes());
        assertArrayEquals(map.toBytes(), loaded.toBytes());
        List<Mark> marks = List.copyOf(loaded.marks());
        assertEquals(50, marks.get(0).at(), 1e-6);
        assertEquals(40, marks.get(1).at(), 1e-6);
        assertTrue(marks.get(0).edge() != marks.get(1).edge());
        loaded.remove(marks.get(0).edge());
        assertEquals(1, loaded.marks().size());
        dispatcher.schedule(new UUID(1, 2), stops(40, "Here", "There"));
        Dispatcher again = new Dispatcher(map, trains, c -> {
        }, yard());
        again.read(dispatcher.toBytes());
        assertEquals(dispatcher.schedule(new UUID(1, 2)), again.schedule(new UUID(1, 2)));
    }
}

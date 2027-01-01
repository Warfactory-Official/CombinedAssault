package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.consist.Consist;
import com.wf.combinedassault.rail.consist.Controls;
import com.wf.combinedassault.rail.geom.Arc;
import com.wf.combinedassault.rail.geom.Easement;
import com.wf.combinedassault.rail.geom.PlanElement;
import com.wf.combinedassault.rail.geom.Straight;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.net.Occupancy;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.RoutePlanner;
import com.wf.combinedassault.rail.net.TrackCursor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Hill, passing loop, hill: west - (main | siding) - east. The east edge is laid from its far end. */
class TrainPathTest {
    private static final double DT = 0.05;
    private static final double CAR = 15.0;

    private final RailNetwork net = new RailNetwork();
    private final int west;
    private final int main;
    private final int siding;
    private final int east;
    private final int fork;
    private final int merge;

    TrainPathTest() {
        TrackPath a = new TrackPath(0, 64, 0, 0, 0, List.of(new Straight(1500)),
                List.of(new TrackPath.GradePoint(0, 0), new TrackPath.GradePoint(500, 0.015), new TrackPath.GradePoint(1000, -0.01),
                        new TrackPath.GradePoint(1400, 0)), List.of());
        TrackSample at = end(a);
        List<PlanElement> plan = new ArrayList<>();
        swerve(plan, 1);
        plan.add(new Straight(900));
        swerve(plan, -1);
        TrackPath s = new TrackPath(at.x, at.y, at.z, at.heading, 0, plan, List.of(), List.of());
        TrackSample out = end(s);
        assertEquals(at.z, out.z, 1e-6);
        assertEquals(at.heading, out.heading, 1e-9);
        TrackPath m = new TrackPath(at.x, at.y, at.z, at.heading, 0, List.of(new Straight(out.x - at.x)), List.of(), List.of());
        TrackPath e = new TrackPath(out.x, out.y, out.z, 0, 0, List.of(new Straight(2000)),
                List.of(new TrackPath.GradePoint(0, 0), new TrackPath.GradePoint(800, 0.01), new TrackPath.GradePoint(2000, 0)),
                List.of()).reversed();
        int n0 = net.addNode();
        fork = net.addNode();
        merge = net.addNode();
        int n3 = net.addNode();
        west = net.addEdge(a, n0, fork);
        main = net.addEdge(m, fork, merge);
        siding = net.addEdge(s, fork, merge);
        east = net.addEdge(e, n3, merge);
        net.connect(fork, RailNetwork.end(west, true), RailNetwork.end(main, false));
        net.connect(fork, RailNetwork.end(west, true), RailNetwork.end(siding, false));
        net.connect(merge, RailNetwork.end(east, true), RailNetwork.end(main, true));
        net.connect(merge, RailNetwork.end(east, true), RailNetwork.end(siding, true));
    }

    private static void swerve(List<PlanElement> plan, int side) {
        for (int turn : new int[] {side, -side}) {
            double k = turn / 300.0;
            plan.add(new Easement(30, 0, k));
            plan.add(new Arc(20, k));
            plan.add(new Easement(30, k, 0));
        }
    }

    private static TrackSample end(TrackPath path) {
        TrackSample out = new TrackSample();
        path.sample(path.length(), out);
        return out;
    }

    private static Consist train(int wagons, double headAt) {
        CarSpec[] cars = new CarSpec[wagons + 1];
        cars[0] = new CarSpec(CAR, 138_000, 1.8, 1.435, 140_000, 400_000, 4_000_000, 30, 138_000, 0.35 * CAR, 1);
        for (int i = 1; i <= wagons; i++) {
            cars[i] = new CarSpec(CAR, 60_000, 1.5, 1.435, 60_000, 0, 0, 0, 0, 0.35 * CAR, 1);
        }
        return new Consist(cars, headAt, 0);
    }

    private static double head(Consist c) {
        return c.position(0) + CAR / 2;
    }

    private static double tail(Consist c) {
        return c.position(c.size() - 1) - CAR / 2;
    }

    private static Controls controls(double throttle, int reverser, double brake) {
        Controls c = new Controls();
        c.throttle = throttle;
        c.reverser = reverser;
        c.trainBrake = brake;
        return c;
    }

    private void throwSwitches(int leg) {
        net.setSwitch(fork, RailNetwork.end(west, true), RailNetwork.end(leg, false));
        net.setSwitch(merge, RailNetwork.end(east, true), RailNetwork.end(leg, true));
    }

    /** Steps the train and checks that every car moves by its speed and keeps its distance to the next one. */
    private void drive(Consist c, TrainPath path, Controls controls, int ticks, boolean switchesFlap) {
        TrackSample[] before = new TrackSample[c.size()];
        TrackSample now = new TrackSample();
        for (int t = 0; t < ticks; t++) {
            assertTrue(path.cover(tail(c), head(c)));
            for (int i = 0; i < c.size(); i++) {
                before[i] = new TrackSample();
                path.sample(c.position(i), before[i]);
            }
            double[] at = new double[c.size()];
            for (int i = 0; i < c.size(); i++) {
                at[i] = c.position(i);
            }
            c.step(path, controls, 1, DT);
            assertEquals(-1, c.partedAt());
            assertTrue(path.cover(tail(c), head(c)));
            for (int i = 0; i < c.size(); i++) {
                path.sample(c.position(i), now);
                double moved = Math.sqrt(sq(now.x - before[i].x) + sq(now.y - before[i].y) + sq(now.z - before[i].z));
                assertEquals(Math.abs(c.position(i) - at[i]), moved, 1e-3, "car " + i + " tick " + t);
                facesFront(path, c.position(i), now);
            }
            if (switchesFlap) {
                throwSwitches(t / 20 % 2 == 0 ? main : siding);
            }
        }
    }

    /** Heading, grade and curvature agree with the track half a block further to the front. */
    private static void facesFront(TrainPath path, double s, TrackSample here) {
        TrackSample ahead = new TrackSample();
        path.sample(s + 0.5, ahead);
        double flat = 0.5 * Math.sqrt(1 - sq(here.grade));
        assertEquals(here.x + flat * Math.cos(here.heading), ahead.x, 2e-3);
        assertEquals(here.z + flat * Math.sin(here.heading), ahead.z, 2e-3);
        assertEquals(here.y + 0.5 * here.grade, ahead.y, 2e-3);
        assertEquals(0.25 * (here.curvature + ahead.curvature),
                Math.IEEEremainder(ahead.heading - here.heading, 2 * Math.PI), 1e-4);
    }

    private static double sq(double v) {
        return v * v;
    }

    @Test
    void plannedRouteTakesTheTrainThroughTheSidingAndBack() {
        TrackCursor start = new TrackCursor(west, 700, true);
        Consist c = train(30, 0);
        TrainPath path = new TrainPath(net, start, 0);
        throwSwitches(main);
        RoutePlanner.Route route = new RoutePlanner().plan(net, start, siding, 700, e -> 0, false).orElseThrow();
        assertArrayEquals(new int[] {RailNetwork.end(siding, false)}, route.throughEnd());
        net.setSwitch(route.nodes()[0], RailNetwork.end(west, true), route.throughEnd()[0]);
        int ticks = 0;
        while (head(c) < route.length() - 150 && ticks++ < 6000) {
            drive(c, path, controls(c.speed(0) < 12 ? 0.6 : 0, 1, 0), 1, false);
        }
        for (int i = 0; i < 1200 && c.speed(0) != 0; i++) {
            drive(c, path, controls(0, 1, Math.min(0.6, i / 200.0)), 1, false);
        }
        assertEquals(0.0, c.speed(0), 0.0);
        assertEquals(siding, path.cursor(head(c)).edge);
        assertEquals(siding, path.cursor(tail(c)).edge);

        throwSwitches(main);
        ticks = 0;
        while (path.cursor(head(c)).edge == siding && ticks++ < 8000) {
            drive(c, path, controls(c.speed(0) > -10 ? 0.6 : 0, -1, 0), 1, false);
        }
        assertEquals(west, path.cursor(head(c)).edge);
    }

    @Test
    void switchesThrownUnderTheTrainDoNotMoveCars() {
        Consist c = train(40, 0);
        TrainPath path = new TrainPath(net, new TrackCursor(west, 1450, true), 0);
        drive(c, path, controls(0.8, 1, 0), 1500, true);
        assertTrue(path.cursor(head(c)).edge != west);
        drive(c, path, controls(0, 0, 0.5), 1500, true);
        drive(c, path, controls(0.8, -1, 0), 1500, true);
    }

    @Test
    void trainAcrossTheMergeBacksOntoTheLegItCameFrom() {
        for (int leg : new int[] {main, siding}) {
            throwSwitches(leg);
            Consist c = train(20, 0);
            TrainPath path = new TrainPath(net, new TrackCursor(east, net.shape(east).length() - 100, false), 0);
            assertTrue(path.cover(tail(c), head(c)));
            assertEquals(leg, path.cursor(tail(c)).edge);
            throwSwitches(leg == main ? siding : main);
            drive(c, path, controls(0.8, -1, 0), 600, false);
            assertEquals(leg, path.cursor(head(c)).edge);
        }
    }

    @Test
    void savedTrainContinuesBitIdentical() {
        Consist a = train(20, 0);
        TrainPath pa = new TrainPath(net, new TrackCursor(west, 1200, true), 0);
        drive(a, pa, controls(0.7, 1, 0), 900, false);
        Consist b = Consist.fromBytes(a.toBytes());
        TrainPath pb = TrainPath.fromBytes(pa.toBytes(), net);
        drive(a, pa, controls(0.7, 1, 0), 900, false);
        drive(b, pb, controls(0.7, 1, 0), 900, false);
        assertArrayEquals(a.toBytes(), b.toBytes());
        assertArrayEquals(pa.toBytes(), pb.toBytes());
    }

    @Test
    void endOfTrackIsReported() {
        TrainPath path = new TrainPath(net, new TrackCursor(west, 100, true), 0);
        assertTrue(path.cover(-100, 0));
        assertFalse(path.cover(-100.5, 0));
    }

    @Test
    void occupancyFollowsTheTrainAcrossEdges() {
        Occupancy occupancy = new Occupancy();
        TrainPath path = new TrainPath(net, new TrackCursor(west, 1490, true), 0);
        assertTrue(path.cover(-40, 60));
        path.occupy(occupancy, 3, -40, 60);
        double westLength = net.shape(west).length();
        assertEquals(3, occupancy.occupant(west, 1450.5, 1451, -1));
        assertEquals(-1, occupancy.occupant(west, 0, 1450, -1));
        assertEquals(3, occupancy.occupant(main, 0, 1, -1));
        assertEquals(-1, occupancy.occupant(main, 60 - (westLength - 1490), 500, -1));
        assertEquals(-1, occupancy.occupant(main, 0, 1, 3));
        occupancy.clear(3);
        assertEquals(-1, occupancy.occupant(west, 0, westLength, -1));
    }

    @Test
    void benchmarkTrainOnRealTrack() {
        Consist c = train(49, 0);
        TrainPath path = new TrainPath(net, new TrackCursor(west, 1450, true), 0);
        Occupancy occupancy = new Occupancy();
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 6; round++) {
            Controls k = controls(0.6, round % 2 == 0 ? 1 : -1, 0);
            long t = System.nanoTime();
            for (int i = 0; i < 500; i++) {
                path.cover(tail(c), head(c));
                c.step(path, k, 1, DT);
                path.occupy(occupancy, 0, tail(c), head(c));
            }
            best = Math.min(best, (System.nanoTime() - t) / 500e3);
        }
        System.out.printf("50 cars on real track: %.1f us/tick%n", best);
    }
}

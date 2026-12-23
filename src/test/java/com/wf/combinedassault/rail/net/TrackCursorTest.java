package com.wf.combinedassault.rail.net;

import com.wf.combinedassault.rail.geom.TrackSample;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackCursorTest {

    private static final double EPS = 1e-9;

    private record FlipChain(RailNetwork net, int e0, int e1, int e2, int e3) {
    }

    private static FlipChain flipChain() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int n4 = net.addNode();
        int e0 = net.addEdge(new StraightShape(10), n0, n1);
        int e1 = net.addEdge(new StraightShape(5), n2, n1);
        int e2 = net.addEdge(new StraightShape(8), n2, n3);
        int e3 = net.addEdge(new StraightShape(4), n3, n4);
        net.connect(n1, RailNetwork.end(e0, true), RailNetwork.end(e1, true));
        net.connect(n2, RailNetwork.end(e1, false), RailNetwork.end(e2, false));
        net.connect(n3, RailNetwork.end(e2, true), RailNetwork.end(e3, false));
        return new FlipChain(net, e0, e1, e2, e3);
    }

    private static void assertCursor(TrackCursor c, int edge, double chainage, boolean forward) {
        assertEquals(edge, c.edge);
        assertEquals(chainage, c.chainage, EPS);
        assertEquals(forward, c.forward);
    }

    @Test
    void advanceAcrossEdgesInBothDirectionsFlipsForward() {
        FlipChain ch = flipChain();
        RailNetwork net = ch.net();
        TrackCursor c = new TrackCursor(ch.e0(), 4.0, true);

        assertEquals(TrackCursor.Stop.NONE, c.advance(net, 5.0));
        assertCursor(c, ch.e0(), 9.0, true);
        assertEquals(0.0, c.remaining(), EPS);

        assertEquals(TrackCursor.Stop.NONE, c.advance(net, 4.0));
        assertCursor(c, ch.e1(), 2.0, false);

        assertEquals(TrackCursor.Stop.NONE, c.advance(net, 5.0));
        assertCursor(c, ch.e2(), 3.0, true);

        assertEquals(TrackCursor.Stop.NONE, c.advance(net, -5.0));
        assertCursor(c, ch.e1(), 2.0, false);

        assertEquals(TrackCursor.Stop.NONE, c.advance(net, -4.0));
        assertCursor(c, ch.e0(), 9.0, true);

        assertEquals(TrackCursor.Stop.END_OF_TRACK, c.advance(net, -9.0));
        assertCursor(c, ch.e0(), 0.0, true);
        assertEquals(0.0, c.remaining(), EPS);
    }

    @Test
    void plusDistanceThenMinusDistanceReturnsToStart() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int e0 = net.addEdge(new StraightShape(3), n0, n1);
        int e1 = net.addEdge(new StraightShape(4), n2, n1);
        int e2 = net.addEdge(new StraightShape(5), n2, n3);
        int e3 = net.addEdge(new StraightShape(2), n3, n0);
        net.connect(n1, RailNetwork.end(e0, true), RailNetwork.end(e1, true));
        net.connect(n2, RailNetwork.end(e1, false), RailNetwork.end(e2, false));
        net.connect(n3, RailNetwork.end(e2, true), RailNetwork.end(e3, false));
        net.connect(n0, RailNetwork.end(e3, true), RailNetwork.end(e0, false));
        int[] edges = {e0, e1, e2, e3};
        double[] fractions = {0.25, 0.6};
        boolean[] forwards = {true, false};
        for (int edge : edges) {
            double length = net.shape(edge).length();
            for (double fraction : fractions) {
                double chainage = length * fraction;
                for (boolean forward : forwards) {
                    TrackCursor c = new TrackCursor(edge, chainage, forward);
                    c.advance(net, 20.75);
                    assertEquals(TrackCursor.Stop.NONE, c.advance(net, -20.75));
                    assertCursor(c, edge, chainage, forward);
                    assertEquals(0.0, c.remaining(), EPS);
                }
            }
        }
    }

    @Test
    void facingAndTrailingSwitchMoves() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int s = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int trunk = net.addEdge(new StraightShape(10), n0, s);
        int legA = net.addEdge(new StraightShape(5), s, n2);
        int legB = net.addEdge(new StraightShape(7), s, n3);
        net.connect(s, RailNetwork.end(trunk, true), RailNetwork.end(legA, false));
        net.connect(s, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));
        assertEquals(RailNetwork.end(legA, false), net.selected(s, RailNetwork.end(trunk, true)));

        TrackCursor facing = new TrackCursor(trunk, 8.0, true);
        assertEquals(TrackCursor.Stop.NONE, facing.advance(net, 5.0));
        assertCursor(facing, legA, 3.0, true);

        net.setSwitch(s, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));
        assertEquals(RailNetwork.end(legB, false), net.selected(s, RailNetwork.end(trunk, true)));
        facing = new TrackCursor(trunk, 8.0, true);
        assertEquals(TrackCursor.Stop.NONE, facing.advance(net, 5.0));
        assertCursor(facing, legB, 3.0, true);

        TrackCursor trailingA = new TrackCursor(legA, 1.0, false);
        assertEquals(TrackCursor.Stop.NONE, trailingA.advance(net, 2.0));
        assertCursor(trailingA, trunk, 9.0, false);

        TrackCursor trailingB = new TrackCursor(legB, 2.0, false);
        assertEquals(TrackCursor.Stop.NONE, trailingB.advance(net, 5.0));
        assertCursor(trailingB, trunk, 7.0, false);
    }

    @Test
    void trailingMoveIgnoresSwitchSelection() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int s = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int trunk = net.addEdge(new StraightShape(10), n0, s);
        int legA = net.addEdge(new StraightShape(5), s, n2);
        int legB = net.addEdge(new StraightShape(7), s, n3);
        net.connect(s, RailNetwork.end(trunk, true), RailNetwork.end(legA, false));
        net.connect(s, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));
        net.setSwitch(s, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));

        TrackCursor c = new TrackCursor(legA, 0.5, false);
        assertEquals(TrackCursor.Stop.NONE, c.advance(net, 1.0));
        assertCursor(c, trunk, 9.5, false);
    }

    @Test
    void legToLegIsImpossible() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int s = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int trunk = net.addEdge(new StraightShape(10), n0, s);
        int legA = net.addEdge(new StraightShape(5), s, n2);
        int legB = net.addEdge(new StraightShape(7), s, n3);
        net.connect(s, RailNetwork.end(trunk, true), RailNetwork.end(legA, false));
        net.connect(s, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));
        net.setSwitch(s, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));

        TrackCursor c = new TrackCursor(legA, 3.0, false);
        assertEquals(TrackCursor.Stop.END_OF_TRACK, c.advance(net, 20.0));
        assertCursor(c, trunk, 0.0, false);
        assertEquals(7.0, c.remaining(), EPS);

        TrackCursor away = new TrackCursor(legA, 2.0, true);
        assertEquals(TrackCursor.Stop.END_OF_TRACK, away.advance(net, 20.0));
        assertCursor(away, legA, 5.0, true);
        assertEquals(17.0, away.remaining(), EPS);
    }

    @Test
    void crossingKeepsToItsOwnTrack() {
        RailNetwork net = new RailNetwork();
        int a = net.addNode();
        int b = net.addNode();
        int c = net.addNode();
        int d = net.addNode();
        int x = net.addNode();
        int c1 = net.addEdge(new StraightShape(4), a, x);
        int c2 = net.addEdge(new StraightShape(6), x, b);
        int d1 = net.addEdge(new StraightShape(5), c, x);
        int d2 = net.addEdge(new StraightShape(7), x, d);
        net.connect(x, RailNetwork.end(c1, true), RailNetwork.end(c2, false));
        net.connect(x, RailNetwork.end(d1, true), RailNetwork.end(d2, false));
        assertThrows(IllegalArgumentException.class,
                () -> net.selected(x, RailNetwork.end(c1, true)));

        TrackCursor onC = new TrackCursor(c1, 3.0, true);
        assertEquals(TrackCursor.Stop.NONE, onC.advance(net, 3.0));
        assertCursor(onC, c2, 2.0, true);

        TrackCursor onD = new TrackCursor(d1, 4.0, true);
        assertEquals(TrackCursor.Stop.NONE, onD.advance(net, 3.0));
        assertCursor(onD, d2, 2.0, true);

        TrackCursor backC = new TrackCursor(c2, 1.0, true);
        assertEquals(TrackCursor.Stop.NONE, backC.advance(net, -3.0));
        assertCursor(backC, c1, 2.0, true);

        TrackCursor backD = new TrackCursor(d2, 2.0, false);
        assertEquals(TrackCursor.Stop.NONE, backD.advance(net, 3.0));
        assertCursor(backD, d1, 4.0, false);
    }

    @Test
    void stopAtEndOfTrackFromBothDirections() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int e = net.addEdge(new StraightShape(10), n0, n1);

        TrackCursor forward = new TrackCursor(e, 4.0, true);
        assertEquals(TrackCursor.Stop.END_OF_TRACK, forward.advance(net, 8.0));
        assertCursor(forward, e, 10.0, true);
        assertEquals(2.0, forward.remaining(), EPS);
        assertEquals(TrackCursor.Stop.END_OF_TRACK, forward.advance(net, 3.0));
        assertCursor(forward, e, 10.0, true);
        assertEquals(3.0, forward.remaining(), EPS);

        TrackCursor back = new TrackCursor(e, 4.0, true);
        assertEquals(TrackCursor.Stop.END_OF_TRACK, back.advance(net, -8.0));
        assertCursor(back, e, 0.0, true);
        assertEquals(-4.0, back.remaining(), EPS);

        TrackCursor facingBackwards = new TrackCursor(e, 6.0, false);
        assertEquals(TrackCursor.Stop.END_OF_TRACK, facingBackwards.advance(net, 8.0));
        assertCursor(facingBackwards, e, 0.0, false);
        assertEquals(2.0, facingBackwards.remaining(), EPS);

        TrackCursor backwards = new TrackCursor(e, 6.0, false);
        assertEquals(TrackCursor.Stop.END_OF_TRACK, backwards.advance(net, -8.0));
        assertCursor(backwards, e, 10.0, false);
        assertEquals(-4.0, backwards.remaining(), EPS);
    }

    @Test
    void stopAtBrokenSpanFromBothSides() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int e = net.addEdge(new StraightShape(10), n0, n1);
        net.breakSpan(e, 3.0, 7.0);
        assertTrue(net.broken(e, 3.0));
        assertTrue(net.broken(e, 5.0));
        assertTrue(net.broken(e, 7.0));
        assertFalse(net.broken(e, 2.9));
        assertFalse(net.broken(e, 7.1));

        TrackCursor fromLeft = new TrackCursor(e, 1.0, true);
        assertEquals(TrackCursor.Stop.BROKEN, fromLeft.advance(net, 5.0));
        assertCursor(fromLeft, e, 3.0, true);
        assertEquals(3.0, fromLeft.remaining(), EPS);
        assertEquals(TrackCursor.Stop.BROKEN, fromLeft.advance(net, 4.0));
        assertCursor(fromLeft, e, 3.0, true);
        assertEquals(4.0, fromLeft.remaining(), EPS);

        TrackCursor fromRight = new TrackCursor(e, 9.0, true);
        assertEquals(TrackCursor.Stop.BROKEN, fromRight.advance(net, -5.0));
        assertCursor(fromRight, e, 7.0, true);
        assertEquals(-3.0, fromRight.remaining(), EPS);

        TrackCursor fromRightPositive = new TrackCursor(e, 9.0, false);
        assertEquals(TrackCursor.Stop.BROKEN, fromRightPositive.advance(net, 5.0));
        assertCursor(fromRightPositive, e, 7.0, false);
        assertEquals(3.0, fromRightPositive.remaining(), EPS);

        TrackCursor inside = new TrackCursor(e, 5.0, true);
        assertEquals(TrackCursor.Stop.BROKEN, inside.advance(net, 2.0));
        assertCursor(inside, e, 5.0, true);
        assertEquals(2.0, inside.remaining(), EPS);
        assertEquals(TrackCursor.Stop.BROKEN, inside.advance(net, -2.0));
        assertCursor(inside, e, 5.0, true);
        assertEquals(-2.0, inside.remaining(), EPS);
    }

    @Test
    void closedLoopTenLapsReturnsToSamePlace() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int e0 = net.addEdge(new StraightShape(3), n0, n1);
        int e1 = net.addEdge(new StraightShape(4), n2, n1);
        int e2 = net.addEdge(new StraightShape(5), n2, n3);
        int e3 = net.addEdge(new StraightShape(2), n3, n0);
        net.connect(n1, RailNetwork.end(e0, true), RailNetwork.end(e1, true));
        net.connect(n2, RailNetwork.end(e1, false), RailNetwork.end(e2, false));
        net.connect(n3, RailNetwork.end(e2, true), RailNetwork.end(e3, false));
        net.connect(n0, RailNetwork.end(e3, true), RailNetwork.end(e0, false));
        double perimeter = 14.0;

        TrackCursor single = new TrackCursor(e0, 1.5, true);
        assertEquals(TrackCursor.Stop.NONE, single.advance(net, 10.0 * perimeter));
        assertCursor(single, e0, 1.5, true);
        assertEquals(0.0, single.remaining(), EPS);

        TrackCursor perLap = new TrackCursor(e0, 1.5, true);
        for (int lap = 0; lap < 10; lap++) {
            assertEquals(TrackCursor.Stop.NONE, perLap.advance(net, perimeter));
        }
        assertCursor(perLap, e0, 1.5, true);
        assertEquals(0.0, perLap.remaining(), EPS);
    }

    @Test
    void sampleFollowsFacing() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int e = net.addEdge(new StraightShape(10), n0, n1);
        TrackSample sample = new TrackSample();

        TrackCursor c = new TrackCursor(e, 4.0, true);
        c.sample(net, sample);
        assertEquals(4.0, sample.x, EPS);
        assertEquals(0.0, sample.heading, EPS);

        c.forward = false;
        c.sample(net, sample);
        assertEquals(4.0, sample.x, EPS);
        assertEquals(Math.PI, Math.abs(sample.heading), EPS);
    }

    @Test
    void copySetAndInvalidArguments() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int e = net.addEdge(new StraightShape(10), n0, n1);

        TrackCursor original = new TrackCursor(e, 8.0, true);
        original.advance(net, 5.0);
        assertEquals(3.0, original.remaining(), EPS);
        TrackCursor copy = original.copy();
        assertNotSame(original, copy);
        assertCursor(copy, e, 10.0, true);
        assertEquals(3.0, copy.remaining(), EPS);

        TrackCursor target = new TrackCursor(e, 1.0, false);
        target.set(original);
        assertCursor(target, e, 10.0, true);
        assertEquals(3.0, target.remaining(), EPS);

        IllegalArgumentException negativeEdge =
                assertThrows(IllegalArgumentException.class, () -> new TrackCursor(-7, 0.0, true));
        assertTrue(negativeEdge.getMessage().contains("-7"));
        IllegalArgumentException negativeChainage =
                assertThrows(IllegalArgumentException.class, () -> new TrackCursor(0, -2.5, true));
        assertTrue(negativeChainage.getMessage().contains("-2.5"));
        IllegalArgumentException nan =
                assertThrows(IllegalArgumentException.class, () -> new TrackCursor(0, Double.NaN, true));
        assertTrue(nan.getMessage().contains("NaN"));

        TrackCursor tooFar = new TrackCursor(e, 11.0, true);
        IllegalArgumentException chainage =
                assertThrows(IllegalArgumentException.class, () -> tooFar.advance(net, 1.0));
        assertTrue(chainage.getMessage().contains("11.0"));
        IllegalArgumentException distance =
                assertThrows(IllegalArgumentException.class, () -> original.advance(net, Double.NaN));
        assertTrue(distance.getMessage().contains("NaN"));
        TrackCursor removedEdge = new TrackCursor(e + 5, 0.0, true);
        assertThrows(IllegalArgumentException.class, () -> removedEdge.sample(net, new TrackSample()));
    }
}

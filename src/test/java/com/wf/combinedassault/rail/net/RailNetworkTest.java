package com.wf.combinedassault.rail.net;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RailNetworkTest {

    private static final double EPS = 1e-9;

    @Test
    void idsAreNeverReusedAndLookupValidates() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        assertEquals(0, n0);
        assertEquals(1, n1);
        int e0 = net.addEdge(new StraightShape(5), n0, n1);
        int e1 = net.addEdge(new StraightShape(6), n1, n0);
        assertEquals(0, e0);
        assertEquals(1, e1);
        assertEquals(5.0, net.shape(e0).length(), EPS);
        assertEquals(n0, net.from(e0));
        assertEquals(n1, net.to(e0));
        assertEquals(n1, net.from(e1));
        assertEquals(n0, net.to(e1));

        net.removeEdge(e0);
        assertThrows(IllegalArgumentException.class, () -> net.shape(e0));
        assertThrows(IllegalArgumentException.class, () -> net.from(e0));
        assertThrows(IllegalArgumentException.class, () -> net.to(e0));
        assertThrows(IllegalArgumentException.class, () -> net.removeEdge(e0));
        assertThrows(IllegalArgumentException.class, () -> net.removeEdge(-1));

        assertEquals(2, net.addEdge(new StraightShape(7), n0, n1));
        assertEquals(2, net.addNode());
    }

    @Test
    void edgeEndPackingRoundTrip() {
        int[] edges = {0, 1, 2, 12345};
        for (int edge : edges) {
            for (boolean atTo : new boolean[]{false, true}) {
                int packed = RailNetwork.end(edge, atTo);
                assertEquals(edge, RailNetwork.edgeOf(packed));
                assertEquals(atTo, RailNetwork.atTo(packed));
            }
        }
        assertThrows(IllegalArgumentException.class, () -> RailNetwork.end(-1, true));
        assertThrows(IllegalArgumentException.class, () -> RailNetwork.edgeOf(-1));
        assertThrows(IllegalArgumentException.class, () -> RailNetwork.atTo(-1));
    }

    @Test
    void constructionAndConnectionValidation() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int n2 = net.addNode();
        int e0 = net.addEdge(new StraightShape(5), n0, n1);
        int e1 = net.addEdge(new StraightShape(5), n0, n1);
        int e2 = net.addEdge(new StraightShape(5), n0, n2);

        IllegalArgumentException badNode = assertThrows(IllegalArgumentException.class,
                () -> net.connect(9, RailNetwork.end(e0, false), RailNetwork.end(e1, false)));
        assertTrue(badNode.getMessage().contains("9"));
        IllegalArgumentException badEdgeNode = assertThrows(IllegalArgumentException.class,
                () -> net.addEdge(new StraightShape(1), 0, 99));
        assertTrue(badEdgeNode.getMessage().contains("99"));
        assertThrows(IllegalArgumentException.class, () -> net.addEdge(new StraightShape(0), n0, n1));
        assertThrows(IllegalArgumentException.class, () -> net.addEdge(new StraightShape(-2), n0, n1));
        assertThrows(IllegalArgumentException.class,
                () -> net.addEdge(new StraightShape(Double.NaN), n0, n1));
        assertThrows(IllegalArgumentException.class, () -> net.addEdge(null, n0, n1));

        int e0From = RailNetwork.end(e0, false);
        int e0To = RailNetwork.end(e0, true);
        int e1From = RailNetwork.end(e1, false);
        int e1To = RailNetwork.end(e1, true);
        int e2From = RailNetwork.end(e2, false);
        assertThrows(IllegalArgumentException.class, () -> net.connect(n0, e0From, e0To));
        assertThrows(IllegalArgumentException.class, () -> net.connect(n0, e0From, e0From));
        net.connect(n0, e0From, e1From);
        IllegalArgumentException duplicate =
                assertThrows(IllegalArgumentException.class, () -> net.connect(n0, e1From, e0From));
        assertTrue(duplicate.getMessage().contains("duplicate"));

        net.connect(n0, e0From, e2From);
        int e3 = net.addEdge(new StraightShape(4), n0, n2);
        int e4 = net.addEdge(new StraightShape(4), n0, n2);
        assertThrows(IllegalArgumentException.class, () -> net.connect(n0, e1From, RailNetwork.end(e3, false)));
        net.connect(n0, RailNetwork.end(e3, false), RailNetwork.end(e4, false));
        assertThrows(IllegalArgumentException.class,
                () -> net.connect(n0, RailNetwork.end(e3, false), e1From));

        int trunk = e0From;
        assertEquals(RailNetwork.end(e1, false), net.selected(n0, trunk));
        net.setSwitch(n0, trunk, e2From);
        assertEquals(e2From, net.selected(n0, trunk));
        assertThrows(IllegalArgumentException.class, () -> net.setSwitch(n0, trunk, RailNetwork.end(e3, false)));
        assertThrows(IllegalArgumentException.class, () -> net.setSwitch(n0, e1From, e2From));
        assertThrows(IllegalArgumentException.class, () -> net.selected(n0, e1From));
    }

    @Test
    void brokenSpansMergeAndRepair() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int e = net.addEdge(new StraightShape(10), n0, n1);

        net.breakSpan(e, 3.0, 7.0);
        net.breakSpan(e, 5.0, 9.0);
        assertTrue(net.broken(e, 3.0));
        assertTrue(net.broken(e, 6.0));
        assertTrue(net.broken(e, 9.0));
        assertFalse(net.broken(e, 2.5));
        assertFalse(net.broken(e, 9.5));

        net.breakSpan(e, 0.0, 1.0);
        assertTrue(net.broken(e, 0.0));
        assertTrue(net.broken(e, 0.5));
        assertTrue(net.broken(e, 1.0));
        assertFalse(net.broken(e, 2.0));

        net.repairSpan(e, 0.0, 1.0);
        assertFalse(net.broken(e, 0.0));
        assertFalse(net.broken(e, 0.5));
        assertFalse(net.broken(e, 1.0));

        net.repairSpan(e, 4.0, 6.0);
        assertTrue(net.broken(e, 3.5));
        assertTrue(net.broken(e, 7.0));
        assertFalse(net.broken(e, 5.0));
        net.repairSpan(e, 3.0, 4.0);
        assertFalse(net.broken(e, 3.5));
        assertFalse(net.broken(e, 4.0));
        assertTrue(net.broken(e, 7.0));
        net.repairSpan(e, 6.0, 9.0);
        assertFalse(net.broken(e, 7.0));

        IllegalArgumentException badSpan = assertThrows(IllegalArgumentException.class,
                () -> net.breakSpan(e, 5.0, 5.0));
        assertTrue(badSpan.getMessage().contains("5.0"));
        assertThrows(IllegalArgumentException.class, () -> net.breakSpan(e, -1.0, 2.0));
        assertThrows(IllegalArgumentException.class, () -> net.breakSpan(e, 0.0, 11.0));
        assertThrows(IllegalArgumentException.class, () -> net.breakSpan(e, Double.NaN, 2.0));
        assertThrows(IllegalArgumentException.class, () -> net.repairSpan(e, 2.0, 2.0));
        assertThrows(IllegalArgumentException.class, () -> net.broken(e, -0.1));
        assertThrows(IllegalArgumentException.class, () -> net.broken(e, 10.1));
        assertThrows(IllegalArgumentException.class, () -> net.broken(e, Double.NaN));
        net.removeEdge(e);
        assertThrows(IllegalArgumentException.class, () -> net.breakSpan(e, 0.0, 1.0));
    }

    @Test
    void removingEdgeCleansPassesAndSwitchSelection() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int s = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int n4 = net.addNode();
        int trunk = net.addEdge(new StraightShape(10), n0, s);
        int legA = net.addEdge(new StraightShape(5), s, n2);
        int legB = net.addEdge(new StraightShape(5), s, n3);
        int legC = net.addEdge(new StraightShape(5), s, n4);
        net.connect(s, RailNetwork.end(trunk, true), RailNetwork.end(legA, false));
        net.connect(s, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));
        net.connect(s, RailNetwork.end(trunk, true), RailNetwork.end(legC, false));
        net.setSwitch(s, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));
        assertEquals(RailNetwork.end(legB, false), net.selected(s, RailNetwork.end(trunk, true)));

        net.removeEdge(legB);
        assertEquals(RailNetwork.end(legA, false), net.selected(s, RailNetwork.end(trunk, true)));
        TrackCursor c = new TrackCursor(trunk, 9.0, true);
        assertEquals(TrackCursor.Stop.NONE, c.advance(net, 3.0));
        assertEquals(legA, c.edge);
        assertEquals(2.0, c.chainage, EPS);

        net.removeEdge(legC);
        assertThrows(IllegalArgumentException.class, () -> net.selected(s, RailNetwork.end(trunk, true)));
        TrackCursor joint = new TrackCursor(trunk, 9.0, true);
        assertEquals(TrackCursor.Stop.NONE, joint.advance(net, 2.0));
        assertEquals(legA, joint.edge);
        assertEquals(1.0, joint.chainage, EPS);
        TrackCursor trailing = new TrackCursor(legA, 1.0, false);
        assertEquals(TrackCursor.Stop.NONE, trailing.advance(net, 2.0));
        assertEquals(trunk, trailing.edge);
        assertEquals(9.0, trailing.chainage, EPS);
    }

    @Test
    void saveLoadRoundTrip() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int trunk = net.addEdge(new StraightShape(6), n0, n1);
        int legA = net.addEdge(new StraightShape(3), n1, n2);
        int legB = net.addEdge(new StraightShape(4), n1, n3);
        int link = net.addEdge(new StraightShape(5), n2, n3);
        int removed = net.addEdge(new StraightShape(9), n0, n2);
        net.connect(n1, RailNetwork.end(trunk, true), RailNetwork.end(legA, false));
        net.connect(n1, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));
        net.connect(n2, RailNetwork.end(legA, true), RailNetwork.end(link, false));
        net.connect(n3, RailNetwork.end(legB, true), RailNetwork.end(link, true));
        net.setSwitch(n1, RailNetwork.end(trunk, true), RailNetwork.end(legB, false));
        net.breakSpan(legA, 1.0, 2.0);
        net.breakSpan(legA, 1.5, 2.5);
        net.breakSpan(link, 0.0, 1.0);
        net.removeEdge(removed);

        LengthCodec codec = new LengthCodec();
        byte[] bytes = net.toBytes(codec);
        assertEquals(1, bytes[0]);
        assertArrayEquals(bytes, net.toBytes(codec));

        RailNetwork loaded = RailNetwork.fromBytes(bytes, codec);
        int[] liveEdges = {trunk, legA, legB, link};
        double[] lengths = {6.0, 3.0, 4.0, 5.0};
        for (int i = 0; i < liveEdges.length; i++) {
            int e = liveEdges[i];
            assertEquals(lengths[i], loaded.shape(e).length(), EPS);
            assertEquals(net.from(e), loaded.from(e));
            assertEquals(net.to(e), loaded.to(e));
        }
        assertThrows(IllegalArgumentException.class, () -> loaded.shape(removed));
        assertThrows(IllegalArgumentException.class, () -> loaded.from(removed));
        assertThrows(IllegalArgumentException.class, () -> loaded.to(removed));

        assertEquals(RailNetwork.end(legB, false), loaded.selected(n1, RailNetwork.end(trunk, true)));
        assertTrue(loaded.broken(legA, 1.0));
        assertTrue(loaded.broken(legA, 2.0));
        assertTrue(loaded.broken(legA, 2.5));
        assertFalse(loaded.broken(legA, 0.5));
        assertFalse(loaded.broken(legA, 2.6));
        assertTrue(loaded.broken(link, 0.5));
        assertFalse(loaded.broken(link, 1.5));

        TrackCursor before = new TrackCursor(trunk, 4.0, true);
        TrackCursor after = new TrackCursor(trunk, 4.0, true);
        before.advance(net, 5.0);
        after.advance(loaded, 5.0);
        assertEquals(before.edge, after.edge);
        assertEquals(legB, after.edge);
        assertEquals(before.chainage, after.chainage, EPS);
        assertEquals(before.forward, after.forward);
        assertEquals(3.0, after.chainage, EPS);
        assertTrue(after.forward);

        TrackCursor brokenBefore = new TrackCursor(legA, 0.0, true);
        TrackCursor brokenAfter = new TrackCursor(legA, 0.0, true);
        assertEquals(TrackCursor.Stop.BROKEN, brokenBefore.advance(net, 5.0));
        assertEquals(TrackCursor.Stop.BROKEN, brokenAfter.advance(loaded, 5.0));
        assertEquals(1.0, brokenAfter.chainage, EPS);
        assertEquals(4.0, brokenAfter.remaining(), EPS);

        assertArrayEquals(bytes, loaded.toBytes(codec));
        assertEquals(4, loaded.addNode());
        assertEquals(5, loaded.addEdge(new StraightShape(2), n0, n1));

        assertThrows(IllegalArgumentException.class, () -> RailNetwork.fromBytes(new byte[0], codec));
        IllegalArgumentException version =
                assertThrows(IllegalArgumentException.class, () -> RailNetwork.fromBytes(new byte[]{2}, codec));
        assertTrue(version.getMessage().contains("2"));
        byte[] truncated = new byte[bytes.length - 1];
        System.arraycopy(bytes, 0, truncated, 0, truncated.length);
        assertThrows(IllegalArgumentException.class, () -> RailNetwork.fromBytes(truncated, codec));
    }
}

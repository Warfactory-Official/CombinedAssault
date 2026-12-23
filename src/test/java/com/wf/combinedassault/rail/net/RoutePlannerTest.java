package com.wf.combinedassault.rail.net;

import com.wf.combinedassault.rail.net.RoutePlanner.Route;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutePlannerTest {

    private static final double EPS = 1e-9;
    private static final double INF = Double.POSITIVE_INFINITY;

    private static final RoutePlanner.EdgeCost FREE = edge -> 0.0;

    private record Chain(RailNetwork net, int n1, int n2, int e0, int e1, int e2) {
    }

    private static Chain chain() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int e0 = net.addEdge(new StraightShape(10), n0, n1);
        int e1 = net.addEdge(new StraightShape(6), n1, n2);
        int e2 = net.addEdge(new StraightShape(4), n2, n3);
        net.connect(n1, RailNetwork.end(e0, true), RailNetwork.end(e1, false));
        net.connect(n2, RailNetwork.end(e1, true), RailNetwork.end(e2, false));
        return new Chain(net, n1, n2, e0, e1, e2);
    }

    private record Loop(RailNetwork net, int n0, int n1, int n2, int n3,
                        int e0, int e1, int e2, int e3) {
    }

    private static Loop loop() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int n2 = net.addNode();
        int n3 = net.addNode();
        int e0 = net.addEdge(new StraightShape(3), n0, n1);
        int e1 = net.addEdge(new StraightShape(4), n1, n2);
        int e2 = net.addEdge(new StraightShape(5), n2, n3);
        int e3 = net.addEdge(new StraightShape(2), n3, n0);
        net.connect(n1, RailNetwork.end(e0, true), RailNetwork.end(e1, false));
        net.connect(n2, RailNetwork.end(e1, true), RailNetwork.end(e2, false));
        net.connect(n3, RailNetwork.end(e2, true), RailNetwork.end(e3, false));
        net.connect(n0, RailNetwork.end(e3, true), RailNetwork.end(e0, false));
        return new Loop(net, n0, n1, n2, n3, e0, e1, e2, e3);
    }

    @Test
    void plannedRouteDetailsAndCost() {
        Chain ch = chain();
        RailNetwork net = ch.net();
        double[] extras = {1.0, 2.0, 3.0};
        RoutePlanner.EdgeCost cost = edge -> extras[edge];
        TrackCursor from = new TrackCursor(ch.e0(), 2.0, true);

        Route route = new RoutePlanner().plan(net, from, ch.e2(), 2.0, cost, false).orElseThrow();
        double expected = (10.0 - 2.0) + 1.0 + 6.0 + 2.0 + 2.0 + 3.0;
        assertEquals(expected, route.length(), EPS);
        assertArrayEquals(new int[]{ch.n1(), ch.n2()}, route.nodes());
        assertArrayEquals(new int[]{
                RailNetwork.end(ch.e1(), false),
                RailNetwork.end(ch.e2(), false)
        }, route.throughEnd());
        assertFalse(route.reversed());

        Route direct = new RoutePlanner().plan(net, from, ch.e0(), 7.0, cost, false).orElseThrow();
        assertEquals(5.0 + 1.0, direct.length(), EPS);
        assertEquals(0, direct.nodes().length);
        assertEquals(0, direct.throughEnd().length);
        assertFalse(direct.reversed());

        Route samePoint = new RoutePlanner().plan(net, from, ch.e0(), 2.0, cost, false).orElseThrow();
        assertEquals(0.0, samePoint.length(), EPS);
        assertEquals(0, samePoint.nodes().length);
    }

    @Test
    void startEdgeGoalAheadAndBehind() {
        Chain ch = chain();
        RailNetwork net = ch.net();
        RoutePlanner planner = new RoutePlanner();

        TrackCursor ahead = new TrackCursor(ch.e0(), 5.0, true);
        Route forward = planner.plan(net, ahead, ch.e0(), 8.0, FREE, false).orElseThrow();
        assertEquals(3.0, forward.length(), EPS);
        assertEquals(0, forward.nodes().length);
        assertFalse(forward.reversed());

        TrackCursor behind = new TrackCursor(ch.e0(), 7.0, true);
        assertTrue(planner.plan(net, behind, ch.e0(), 2.0, FREE, false).isEmpty());
        Route reversed = planner.plan(net, behind, ch.e0(), 2.0, FREE, true).orElseThrow();
        assertEquals(5.0, reversed.length(), EPS);
        assertEquals(0, reversed.nodes().length);
        assertTrue(reversed.reversed());

        TrackCursor same = new TrackCursor(ch.e0(), 5.0, false);
        Route zero = planner.plan(net, same, ch.e0(), 5.0, FREE, false).orElseThrow();
        assertEquals(0.0, zero.length(), EPS);
        assertFalse(zero.reversed());

        TrackCursor atEndFacingOut = new TrackCursor(ch.e0(), 0.0, false);
        assertTrue(planner.plan(net, atEndFacingOut, ch.e0(), 3.0, FREE, false).isEmpty());
        Route away = planner.plan(net, atEndFacingOut, ch.e0(), 3.0, FREE, true).orElseThrow();
        assertEquals(3.0, away.length(), EPS);
        assertTrue(away.reversed());
    }

    @Test
    void mayReverseChoosesShorterAndTieKeepsFacing() {
        Loop lp = loop();
        RailNetwork net = lp.net();
        RoutePlanner planner = new RoutePlanner();

        TrackCursor nearBehind = new TrackCursor(lp.e0(), 2.0, true);
        Route facing = planner.plan(net, nearBehind, lp.e0(), 1.0, FREE, false).orElseThrow();
        assertEquals(13.0, facing.length(), EPS);
        assertFalse(facing.reversed());
        assertArrayEquals(new int[]{lp.n1(), lp.n2(), lp.n3(), lp.n0()}, facing.nodes());
        assertArrayEquals(new int[]{
                RailNetwork.end(lp.e1(), false),
                RailNetwork.end(lp.e2(), false),
                RailNetwork.end(lp.e3(), false),
                RailNetwork.end(lp.e0(), false)
        }, facing.throughEnd());

        Route reversed = planner.plan(net, nearBehind, lp.e0(), 1.0, FREE, true).orElseThrow();
        assertEquals(1.0, reversed.length(), EPS);
        assertTrue(reversed.reversed());
        assertEquals(0, reversed.nodes().length);

        TrackCursor tieStart = new TrackCursor(lp.e0(), 0.0, true);
        Route tie = planner.plan(net, tieStart, lp.e2(), 0.0, FREE, true).orElseThrow();
        assertEquals(7.0, tie.length(), EPS);
        assertFalse(tie.reversed());
        assertArrayEquals(new int[]{lp.n1(), lp.n2()}, tie.nodes());
        assertArrayEquals(new int[]{
                RailNetwork.end(lp.e1(), false),
                RailNetwork.end(lp.e2(), false)
        }, tie.throughEnd());
    }

    @Test
    void impassableBrokenAndValidation() {
        Chain ch = chain();
        RailNetwork net = ch.net();
        RoutePlanner planner = new RoutePlanner();
        TrackCursor start = new TrackCursor(ch.e0(), 0.0, true);

        Route baseline = planner.plan(net, start, ch.e2(), 2.0, FREE, false).orElseThrow();
        assertEquals(18.0, baseline.length(), EPS);

        double[] extras = {0.0, INF, 0.0};
        RoutePlanner.EdgeCost blockedCost = edge -> extras[edge];
        assertTrue(planner.plan(net, start, ch.e2(), 2.0, blockedCost, false).isEmpty());

        double[] finite = {1.0, 2.0, 3.0};
        RoutePlanner.EdgeCost finiteCost = edge -> finite[edge];
        Route costed = planner.plan(net, start, ch.e2(), 2.0, finiteCost, false).orElseThrow();
        assertEquals(10.0 + 1.0 + 6.0 + 2.0 + 2.0 + 3.0, costed.length(), EPS);

        net.breakSpan(ch.e1(), 2.0, 5.0);
        assertTrue(planner.plan(net, start, ch.e2(), 2.0, FREE, false).isEmpty());
        Route beforeBreak = planner.plan(net, start, ch.e1(), 1.5, FREE, false).orElseThrow();
        assertEquals(10.0 + 1.5, beforeBreak.length(), EPS);
        assertArrayEquals(new int[]{ch.n1()}, beforeBreak.nodes());
        assertArrayEquals(new int[]{RailNetwork.end(ch.e1(), false)}, beforeBreak.throughEnd());
        assertTrue(planner.plan(net, start, ch.e1(), 2.5, FREE, false).isEmpty());

        net.repairSpan(ch.e1(), 2.0, 5.0);
        net.breakSpan(ch.e0(), 4.0, 6.0);
        TrackCursor midStart = new TrackCursor(ch.e0(), 2.0, true);
        assertTrue(planner.plan(net, midStart, ch.e0(), 8.0, FREE, false).isEmpty());
        Route reachable = planner.plan(net, midStart, ch.e0(), 3.0, FREE, false).orElseThrow();
        assertEquals(1.0, reachable.length(), EPS);

        assertThrows(IllegalArgumentException.class,
                () -> planner.plan(net, start, 99, 0.0, FREE, false));
        IllegalArgumentException goalAt = assertThrows(IllegalArgumentException.class,
                () -> planner.plan(net, start, ch.e1(), -0.5, FREE, false));
        assertTrue(goalAt.getMessage().contains("-0.5"));
        assertThrows(IllegalArgumentException.class,
                () -> planner.plan(net, start, ch.e1(), 6.1, FREE, false));
        TrackCursor badCursor = new TrackCursor(ch.e0(), 11.0, true);
        assertThrows(IllegalArgumentException.class,
                () -> planner.plan(net, badCursor, ch.e1(), 0.0, FREE, false));
        RoutePlanner.EdgeCost nanCost = edge -> Double.NaN;
        IllegalArgumentException nan = assertThrows(IllegalArgumentException.class,
                () -> planner.plan(net, start, ch.e1(), 0.0, nanCost, false));
        assertTrue(nan.getMessage().contains("NaN"));
        RoutePlanner.EdgeCost negativeCost = edge -> -1.0;
        IllegalArgumentException negative = assertThrows(IllegalArgumentException.class,
                () -> planner.plan(net, start, ch.e1(), 0.0, negativeCost, false));
        assertTrue(negative.getMessage().contains("-1.0"));
    }

    @Test
    void plannerRefusesPathNeedingTurnOnSpot() {
        RailNetwork net = new RailNetwork();
        int n0 = net.addNode();
        int n1 = net.addNode();
        int e = net.addEdge(new StraightShape(10), n0, n1);
        RoutePlanner planner = new RoutePlanner();

        TrackCursor mid = new TrackCursor(e, 6.0, true);
        assertTrue(planner.plan(net, mid, e, 2.0, FREE, false).isEmpty());
        Route reverse = planner.plan(net, mid, e, 2.0, FREE, true).orElseThrow();
        assertEquals(4.0, reverse.length(), EPS);
        assertTrue(reverse.reversed());
        assertEquals(0, reverse.nodes().length);

        TrackCursor atToEnd = new TrackCursor(e, 10.0, true);
        assertTrue(planner.plan(net, atToEnd, e, 6.0, FREE, false).isEmpty());
        Route back = planner.plan(net, atToEnd, e, 6.0, FREE, true).orElseThrow();
        assertEquals(4.0, back.length(), EPS);
        assertTrue(back.reversed());

        TrackCursor atFromEnd = new TrackCursor(e, 0.0, false);
        assertTrue(planner.plan(net, atFromEnd, e, 5.0, FREE, false).isEmpty());
        Route forward = planner.plan(net, atFromEnd, e, 5.0, FREE, true).orElseThrow();
        assertEquals(5.0, forward.length(), EPS);
        assertTrue(forward.reversed());
    }

    @Test
    void plannerMatchesBruteForceOn200SeededNetworks() {
        Random rnd = new Random(20261222L);
        for (int trial = 0; trial < 200; trial++) {
            int nodeCount = 2 + rnd.nextInt(4);
            int edgeCount = 2 + rnd.nextInt(6);
            RailNetwork net = new RailNetwork();
            for (int n = 0; n < nodeCount; n++) {
                net.addNode();
            }
            int[] from = new int[edgeCount];
            int[] to = new int[edgeCount];
            int[] lengths = new int[edgeCount];
            double[] extras = new double[edgeCount];
            for (int e = 0; e < edgeCount; e++) {
                from[e] = rnd.nextInt(nodeCount);
                int t;
                do {
                    t = rnd.nextInt(nodeCount);
                } while (t == from[e]);
                to[e] = t;
                lengths[e] = 1 + rnd.nextInt(6);
                net.addEdge(new StraightShape(lengths[e]), from[e], to[e]);
                double r = rnd.nextDouble();
                if (r < 0.1) {
                    extras[e] = INF;
                } else if (r < 0.55) {
                    extras[e] = 0.0;
                } else {
                    extras[e] = 0.5 * (1 + rnd.nextInt(4));
                }
            }
            List<List<int[]>> passes = new ArrayList<>();
            for (int n = 0; n < nodeCount; n++) {
                passes.add(new ArrayList<>());
            }
            for (int node = 0; node < nodeCount; node++) {
                List<Integer> ends = new ArrayList<>();
                for (int e = 0; e < edgeCount; e++) {
                    if (from[e] == node) {
                        ends.add(RailNetwork.end(e, false));
                    }
                    if (to[e] == node) {
                        ends.add(RailNetwork.end(e, true));
                    }
                }
                if (ends.isEmpty()) {
                    continue;
                }
                Collections.shuffle(ends, rnd);
                int idx = 0;
                if (ends.size() >= 3 && rnd.nextInt(2) == 0) {
                    int trunk = ends.get(idx++);
                    int remaining = ends.size() - idx;
                    int legCount = 2 + rnd.nextInt(remaining - 1);
                    List<Integer> legs = new ArrayList<>();
                    for (int k = 0; k < legCount; k++) {
                        int leg = ends.get(idx++);
                        net.connect(node, trunk, leg);
                        passes.get(node).add(new int[]{trunk, leg});
                        legs.add(leg);
                    }
                    if (rnd.nextBoolean()) {
                        int chosen = legs.get(rnd.nextInt(legs.size()));
                        net.setSwitch(node, trunk, chosen);
                    }
                    while (idx + 1 < ends.size()) {
                        if (rnd.nextBoolean()) {
                            int a = ends.get(idx);
                            int b = ends.get(idx + 1);
                            net.connect(node, a, b);
                            passes.get(node).add(new int[]{a, b});
                            idx += 2;
                        } else {
                            idx++;
                        }
                    }
                } else {
                    while (idx + 1 < ends.size()) {
                        if (rnd.nextBoolean()) {
                            int a = ends.get(idx);
                            int b = ends.get(idx + 1);
                            net.connect(node, a, b);
                            passes.get(node).add(new int[]{a, b});
                            idx += 2;
                        } else {
                            idx++;
                        }
                    }
                }
            }
            List<List<double[]>> broken = new ArrayList<>();
            for (int e = 0; e < edgeCount; e++) {
                broken.add(new ArrayList<>());
                if (rnd.nextDouble() < 0.35) {
                    int a = rnd.nextInt(lengths[e]);
                    int b = a + 1 + rnd.nextInt(lengths[e] - a);
                    net.breakSpan(e, a, b);
                    broken.get(e).add(new double[]{a, b});
                }
            }
            int goalEdge = rnd.nextInt(edgeCount);
            double goalAt = rnd.nextInt(lengths[goalEdge] + 1);
            int startEdge = rnd.nextInt(edgeCount);
            double startChain = rnd.nextInt(lengths[startEdge] + 1);
            boolean startForward = rnd.nextBoolean();
            boolean mayReverse = rnd.nextBoolean();
            TrackCursor cursor = new TrackCursor(startEdge, startChain, startForward);
            BruteNet brute = new BruteNet(edgeCount, from, to, lengths, extras,
                    passes, broken);
            double expected = brute.shortest(startEdge, startChain, startForward,
                    goalEdge, goalAt, mayReverse);
            RoutePlanner.EdgeCost cost = edge -> extras[edge];
            Optional<RoutePlanner.Route> result = new RoutePlanner()
                    .plan(net, cursor, goalEdge, goalAt, cost, mayReverse);
            String context = "trial " + trial + " start=" + startEdge + "@" + startChain
                    + (startForward ? "+" : "-") + " goal=" + goalEdge + "@" + goalAt
                    + " reverse=" + mayReverse;
            if (expected == INF) {
                assertTrue(result.isEmpty(), context);
            } else {
                assertTrue(result.isPresent(), context);
                RoutePlanner.Route route = result.get();
                assertEquals(expected, route.length(), EPS, context);
                assertEquals(route.nodes().length, route.throughEnd().length, context);
                for (int i = 0; i < route.nodes().length; i++) {
                    int end = route.throughEnd()[i];
                    int edge = RailNetwork.edgeOf(end);
                    assertTrue(edge >= 0 && edge < edgeCount, context);
                    int node = RailNetwork.atTo(end) ? to[edge] : from[edge];
                    assertEquals(node, route.nodes()[i], context);
                }
            }
        }
    }

    private static final class BruteNet {
        private final int edgeCount;
        private final int[] from;
        private final int[] to;
        private final int[] lengths;
        private final double[] extras;
        private final List<List<int[]>> passes;
        private final List<List<double[]>> broken;

        BruteNet(int edgeCount, int[] from, int[] to, int[] lengths,
                 double[] extras, List<List<int[]>> passes, List<List<double[]>> broken) {
            this.edgeCount = edgeCount;
            this.from = from;
            this.to = to;
            this.lengths = lengths;
            this.extras = extras;
            this.passes = passes;
            this.broken = broken;
        }

        double shortest(int startEdge, double startChain, boolean startForward,
                        int goalEdge, double goalAt, boolean mayReverse) {
            double best = INF;
            int options = mayReverse ? 2 : 1;
            for (int opt = 0; opt < options; opt++) {
                boolean rising = opt == 0 ? startForward : !startForward;
                if (startEdge == goalEdge) {
                    boolean ahead = rising ? goalAt >= startChain : goalAt <= startChain;
                    if (ahead) {
                        double dist = Math.abs(goalAt - startChain);
                        if (!blocked(startEdge, startChain, goalAt)
                                && (dist == 0.0 || passable(startEdge))) {
                            best = Math.min(best, partialCost(startEdge, dist));
                        }
                    }
                }
                double startLen = lengths[startEdge];
                double exitChain = rising ? startLen : 0.0;
                double exitDist = Math.abs(exitChain - startChain);
                if (blocked(startEdge, startChain, exitChain)
                        || (exitDist != 0.0 && !passable(startEdge))) {
                    continue;
                }
                double initCost = partialCost(startEdge, exitDist);
                int exitEnd = RailNetwork.end(startEdge, rising);
                int exitNode = rising ? to[startEdge] : from[startEdge];
                for (int leave : routes(exitNode, exitEnd)) {
                    int state = (RailNetwork.edgeOf(leave) << 1) | (RailNetwork.atTo(leave) ? 1 : 0);
                    best = Math.min(best, dfs(state, initCost, goalEdge, goalAt, new boolean[edgeCount * 2]));
                }
            }
            return best;
        }

        private double dfs(int state, double dist, int goalEdge, double goalAt,
                           boolean[] onPath) {
            int edge = state >>> 1;
            boolean rising = (state & 1) == 0;
            if (onPath[state]) {
                return INF;
            }
            onPath[state] = true;
            double best = INF;
            if (edge == goalEdge) {
                double entry = rising ? 0.0 : lengths[edge];
                double seg = Math.abs(goalAt - entry);
                if (!blocked(edge, entry, goalAt) && (seg == 0.0 || passable(edge))) {
                    best = dist + partialCost(edge, seg);
                }
            }
            if (passable(edge) && !blocked(edge, 0.0, lengths[edge])) {
                int exitEnd = RailNetwork.end(edge, rising);
                int exitNode = rising ? to[edge] : from[edge];
                for (int leave : routes(exitNode, exitEnd)) {
                    int next = (RailNetwork.edgeOf(leave) << 1) | (RailNetwork.atTo(leave) ? 1 : 0);
                    best = Math.min(best, dfs(next, dist + lengths[edge] + extras[edge], goalEdge, goalAt, onPath));
                }
            }
            onPath[state] = false;
            return best;
        }

        private List<Integer> routes(int node, int incomingEnd) {
            List<Integer> out = new ArrayList<>();
            for (int[] pass : passes.get(node)) {
                if (pass[0] == incomingEnd) {
                    out.add(pass[1]);
                } else if (pass[1] == incomingEnd) {
                    out.add(pass[0]);
                }
            }
            return out;
        }

        private boolean passable(int edge) {
            return extras[edge] != INF;
        }

        private double partialCost(int edge, double dist) {
            return dist == 0.0 ? 0.0 : dist + extras[edge];
        }

        private boolean blocked(int edge, double p, double q) {
            double lo = Math.min(p, q);
            double hi = Math.max(p, q);
            for (double[] span : broken.get(edge)) {
                if (span[0] < hi && span[1] > lo) {
                    return true;
                }
            }
            return false;
        }
    }
}

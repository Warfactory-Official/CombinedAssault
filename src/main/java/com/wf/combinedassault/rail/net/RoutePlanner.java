package com.wf.combinedassault.rail.net;

import java.util.Arrays;
import java.util.Optional;

/** Shortest route over directed edge states. Every switch leg is a candidate; the caller sets switches from the route. */
public final class RoutePlanner {

    public interface EdgeCost {
        /** Cost in metres added to the edge length; +infinity marks the edge impassable. */
        double extra(int edge);
    }

    public interface WayCost {
        /** As {@link EdgeCost#extra}, for trains going toward higher chainage ({@code rising}) or lower. */
        double extra(int edge, boolean rising);
    }

    /**
     * {@code length} is the total traversal cost including {@link EdgeCost} extras.
     * {@code nodes} and {@code throughEnd} list each node passed and the edge end left by, in order.
     * {@code reversed} is true when the route sets off against the cursor's facing.
     */
    public record Route(double length, int[] nodes, int[] throughEnd, boolean reversed) {
    }

    public Optional<Route> plan(RailNetwork net, TrackCursor from, int goalEdge, double goalAt,
                                EdgeCost cost, boolean mayReverse) {
        return plan(net, from, goalEdge, goalAt, 0, (edge, rising) -> cost.extra(edge), mayReverse);
    }

    /** {@code goalWay}: 1 reaches the goal toward higher chainage, -1 toward lower, 0 either. */
    public Optional<Route> plan(RailNetwork net, TrackCursor from, int goalEdge, double goalAt, int goalWay,
                                WayCost cost, boolean mayReverse) {
        double fromLen = net.lengthOf(from.edge);
        if (!(from.chainage >= 0.0 && from.chainage <= fromLen)) {
            throw new IllegalArgumentException("chainage: " + from.chainage);
        }
        double goalLen = net.lengthOf(goalEdge);
        if (!Double.isFinite(goalAt) || goalAt < 0.0 || goalAt > goalLen) {
            throw new IllegalArgumentException("goal chainage: " + goalAt);
        }
        int limit = net.edgeLimit() * 2;
        double[] extra = new double[limit];
        double[] weight = new double[limit];
        boolean[] passable = new boolean[limit];
        for (int e = 0; e < limit; e++) {
            if (!net.isLive(e >>> 1)) {
                continue;
            }
            double ex = cost.extra(e >>> 1, (e & 1) == 0);
            if (Double.isNaN(ex) || ex < 0.0) {
                throw new IllegalArgumentException("edge cost extra: " + ex + " for edge " + (e >>> 1));
            }
            extra[e] = ex;
            if (ex == Double.POSITIVE_INFINITY) {
                weight[e] = Double.POSITIVE_INFINITY;
            } else {
                double w = net.lengthOf(e >>> 1) + ex;
                weight[e] = w;
                passable[e] = !Double.isInfinite(w);
            }
        }
        Route best = planDirection(net, from, goalEdge, goalAt, goalLen, goalWay, extra, weight, passable,
                from.forward, false);
        if (mayReverse) {
            Route reverse = planDirection(net, from, goalEdge, goalAt, goalLen, goalWay, extra, weight, passable,
                    !from.forward, true);
            if (reverse != null && (best == null || reverse.length() < best.length())) {
                best = reverse;
            }
        }
        return Optional.ofNullable(best);
    }

    private static Route planDirection(RailNetwork net, TrackCursor from, int goalEdge, double goalAt,
                                       double goalLen, int goalWay, double[] extra, double[] weight,
                                       boolean[] passable, boolean rising, boolean reversed) {
        Route bestRoute = null;
        double bestLength = Double.POSITIVE_INFINITY;
        int start = stateIndex(from.edge, rising);
        if (from.edge == goalEdge && goalWay != (rising ? -1 : 1)) {
            double c = from.chainage;
            double g = goalAt;
            boolean ahead = rising ? g >= c : g <= c;
            if (ahead) {
                double dist = Math.abs(g - c);
                if (!net.brokenBetween(from.edge, c, g) && (dist == 0.0 || passable[start])) {
                    double length = dist == 0.0 ? 0.0 : dist + extra[start];
                    bestRoute = new Route(length, new int[0], new int[0], reversed);
                    bestLength = length;
                }
            }
        }

        double startLen = net.lengthOf(from.edge);
        double exitChain = rising ? startLen : 0.0;
        double exitDist = Math.abs(exitChain - from.chainage);
        if (net.brokenBetween(from.edge, from.chainage, exitChain)
                || (exitDist != 0.0 && !passable[start])) {
            return bestRoute;
        }
        double initDist = exitDist == 0.0 ? 0.0 : exitDist + extra[start];

        int stateCount = net.edgeLimit() * 2;
        double[] dist = new double[stateCount];
        Arrays.fill(dist, Double.POSITIVE_INFINITY);
        int[] parent = new int[stateCount];
        Arrays.fill(parent, -1);
        int[] viaNode = new int[stateCount];
        int[] viaEnd = new int[stateCount];
        boolean[] settled = new boolean[stateCount];
        PrimitiveHeap heap = new PrimitiveHeap();
        int initNode = rising ? net.to(from.edge) : net.from(from.edge);
        int initExit = RailNetwork.end(from.edge, rising);
        for (int k = 0, leave = net.exit(initExit, 0); leave != -1; leave = net.exit(initExit, ++k)) {
            int state = stateIndex(RailNetwork.edgeOf(leave), !RailNetwork.atTo(leave));
            dist[state] = initDist;
            viaNode[state] = initNode;
            viaEnd[state] = leave;
            heap.push(state, initDist);
        }

        while (!heap.isEmpty()) {
            int curr = heap.minState();
            double d = heap.minKey();
            heap.popMin();
            if (settled[curr] || d != dist[curr]) {
                continue;
            }
            settled[curr] = true;
            int edge = curr >>> 1;
            boolean curRising = (curr & 1) == 0;
            if (!passable[curr]) {
                continue;
            }
            double lenE = net.lengthOf(edge);
            if (net.brokenBetween(edge, 0.0, lenE)) {
                continue;
            }
            double nd = d + weight[curr];
            int exitNode = curRising ? net.to(edge) : net.from(edge);
            int exitEnd = RailNetwork.end(edge, curRising);
            for (int k = 0, leave = net.exit(exitEnd, 0); leave != -1; leave = net.exit(exitEnd, ++k)) {
                int next = stateIndex(RailNetwork.edgeOf(leave), !RailNetwork.atTo(leave));
                if (settled[next]) {
                    continue;
                }
                if (nd < dist[next]) {
                    dist[next] = nd;
                    parent[next] = curr;
                    viaNode[next] = exitNode;
                    viaEnd[next] = leave;
                    heap.push(next, nd);
                } else if (nd == dist[next] && parent[next] != -1 && curr < parent[next]) {
                    parent[next] = curr;
                    viaNode[next] = exitNode;
                    viaEnd[next] = leave;
                }
            }
        }

        int graphState = -1;
        double graphLength = Double.POSITIVE_INFINITY;
        for (int bit = 0; bit < 2; bit++) {
            boolean goalRising = bit == 0;
            if (goalWay == (goalRising ? -1 : 1)) {
                continue;
            }
            int state = stateIndex(goalEdge, goalRising);
            double d = dist[state];
            if (d == Double.POSITIVE_INFINITY) {
                continue;
            }
            double entry = goalRising ? 0.0 : goalLen;
            double seg = Math.abs(goalAt - entry);
            if (net.brokenBetween(goalEdge, entry, goalAt)) {
                continue;
            }
            if (seg > 0.0 && !passable[state]) {
                continue;
            }
            double total = d + (seg == 0.0 ? 0.0 : seg + extra[state]);
            if (total < graphLength || (total == graphLength && state < graphState)) {
                graphLength = total;
                graphState = state;
            }
        }
        if (graphState != -1 && (graphLength < bestLength || bestRoute == null)) {
            int count = 0;
            for (int s = graphState; s != -1; s = parent[s]) {
                count++;
            }
            int[] nodes = new int[count];
            int[] ends = new int[count];
            int idx = count - 1;
            for (int s = graphState; s != -1; s = parent[s]) {
                nodes[idx] = viaNode[s];
                ends[idx] = viaEnd[s];
                idx--;
            }
            bestRoute = new Route(graphLength, nodes, ends, reversed);
        }
        return bestRoute;
    }

    private static int stateIndex(int edge, boolean rising) {
        return (edge << 1) | (rising ? 0 : 1);
    }

    private static final class PrimitiveHeap {
        private int[] states = new int[16];
        private double[] keys = new double[16];
        private int size;

        boolean isEmpty() {
            return size == 0;
        }

        int minState() {
            return states[0];
        }

        double minKey() {
            return keys[0];
        }

        void push(int state, double key) {
            if (size == states.length) {
                int newCap = states.length * 2;
                states = Arrays.copyOf(states, newCap);
                keys = Arrays.copyOf(keys, newCap);
            }
            int i = size++;
            states[i] = state;
            keys[i] = key;
            while (i > 0) {
                int p = (i - 1) >>> 1;
                if (!less(keys[i], states[i], keys[p], states[p])) {
                    break;
                }
                swap(i, p);
                i = p;
            }
        }

        void popMin() {
            size--;
            if (size == 0) {
                return;
            }
            states[0] = states[size];
            keys[0] = keys[size];
            int i = 0;
            while (true) {
                int left = 2 * i + 1;
                if (left >= size) {
                    break;
                }
                int right = left + 1;
                int min = left;
                if (right < size && less(keys[right], states[right], keys[left], states[left])) {
                    min = right;
                }
                if (!less(keys[min], states[min], keys[i], states[i])) {
                    break;
                }
                swap(i, min);
                i = min;
            }
        }

        private static boolean less(double k1, int s1, double k2, int s2) {
            if (k1 != k2) {
                return k1 < k2;
            }
            return s1 < s2;
        }

        private void swap(int a, int b) {
            int ts = states[a];
            states[a] = states[b];
            states[b] = ts;
            double tk = keys[a];
            keys[a] = keys[b];
            keys[b] = tk;
        }
    }
}

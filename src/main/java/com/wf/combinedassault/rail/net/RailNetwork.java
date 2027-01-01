package com.wf.combinedassault.rail.net;

import com.wf.combinedassault.rail.geom.TrackShape;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;

/** Pure-data track topology shared by all network users. */
public final class RailNetwork {

    /** Serialises track shapes for {@link #toBytes} and {@link #fromBytes}. */
    public interface ShapeCodec {
        byte[] write(TrackShape s);

        TrackShape read(byte[] b);
    }

    private static final byte FORMAT_VERSION = 1;

    private int nextNodeId;
    private int[] nodePassHead = new int[0];
    private int[] nodePassTail = new int[0];
    private int[] nodeSelected = new int[0];

    private int[] passA = new int[0];
    private int[] passB = new int[0];
    private int[] passNode = new int[0];
    private int[] passNext = new int[0];
    private boolean[] passAlive = new boolean[0];
    private int passCount;

    private long version;
    private int nextEdgeId;
    private TrackShape[] shapes = new TrackShape[0];
    private int[] edgeFrom = new int[0];
    private int[] edgeTo = new int[0];
    private double[] edgeLength = new double[0];
    private boolean[] edgeLive = new boolean[0];

    private double[][] spanFrom = new double[0][];
    private double[][] spanTo = new double[0][];
    private int[] spanCount = new int[0];

    private void ensureNodeCapacity(int capacity) {
        if (capacity <= nodePassHead.length) {
            return;
        }
        int oldLen = nodePassHead.length;
        int newCap = Math.max(capacity, Math.max(8, oldLen * 2));
        nodePassHead = Arrays.copyOf(nodePassHead, newCap);
        nodePassTail = Arrays.copyOf(nodePassTail, newCap);
        nodeSelected = Arrays.copyOf(nodeSelected, newCap);
        for (int i = oldLen; i < newCap; i++) {
            nodePassHead[i] = -1;
            nodePassTail[i] = -1;
            nodeSelected[i] = -1;
        }
    }

    private void ensureEdgeCapacity(int capacity) {
        if (capacity <= shapes.length) {
            return;
        }
        int newCap = Math.max(capacity, Math.max(8, shapes.length * 2));
        shapes = Arrays.copyOf(shapes, newCap);
        edgeFrom = Arrays.copyOf(edgeFrom, newCap);
        edgeTo = Arrays.copyOf(edgeTo, newCap);
        edgeLength = Arrays.copyOf(edgeLength, newCap);
        edgeLive = Arrays.copyOf(edgeLive, newCap);
        spanFrom = Arrays.copyOf(spanFrom, newCap);
        spanTo = Arrays.copyOf(spanTo, newCap);
        spanCount = Arrays.copyOf(spanCount, newCap);
    }

    private void ensurePassCapacity(int capacity) {
        if (capacity <= passA.length) {
            return;
        }
        int newCap = Math.max(capacity, Math.max(8, passA.length * 2));
        passA = Arrays.copyOf(passA, newCap);
        passB = Arrays.copyOf(passB, newCap);
        passNode = Arrays.copyOf(passNode, newCap);
        passNext = Arrays.copyOf(passNext, newCap);
        passAlive = Arrays.copyOf(passAlive, newCap);
    }

    /** Changes whenever a path over the network may. */
    public long version() {
        return version;
    }

    /** Allocates a node id; ids are never reused. */
    public int addNode() {
        int id = nextNodeId;
        ensureNodeCapacity(id + 1);
        nodePassHead[id] = -1;
        nodePassTail[id] = -1;
        nodeSelected[id] = -1;
        nextNodeId = id + 1;
        return id;
    }

    /** Adds an edge whose chainage 0 lies at {@code from} and whose length lies at {@code to}. */
    public int addEdge(TrackShape shape, int from, int to) {
        if (shape == null) {
            throw new IllegalArgumentException("shape: null");
        }
        requireNode(from);
        requireNode(to);
        double len = shape.length();
        if (!(len > 0.0) || !Double.isFinite(len)) {
            throw new IllegalArgumentException("shape length: " + len);
        }
        int id = nextEdgeId;
        ensureEdgeCapacity(id + 1);
        shapes[id] = shape;
        edgeFrom[id] = from;
        edgeTo[id] = to;
        edgeLength[id] = len;
        edgeLive[id] = true;
        spanFrom[id] = null;
        spanTo[id] = null;
        spanCount[id] = 0;
        nextEdgeId = id + 1;
        version++;
        return id;
    }

    public void removeEdge(int edge) {
        requireEdge(edge);
        edgeLive[edge] = false;
        version++;
        shapes[edge] = null;
        spanFrom[edge] = null;
        spanTo[edge] = null;
        spanCount[edge] = 0;
        int a = edgeFrom[edge];
        int b = edgeTo[edge];
        removePassesAtNode(a, edge);
        cleanSelection(a);
        if (b != a) {
            removePassesAtNode(b, edge);
            cleanSelection(b);
        }
    }

    /**
     * Cuts an edge: {@code edge} keeps the part before {@code chainage}, the returned edge gets the rest. Passes, switch
     * positions and broken spans stay where they are on the ground.
     */
    public int splitEdge(int edge, double chainage, TrackShape before, TrackShape after, int node) {
        requireEdge(edge);
        requireNode(node);
        int rest = addEdge(after, node, edgeTo[edge]);
        int oldEnd = end(edge, true);
        int newEnd = end(rest, true);
        int far = edgeTo[edge];
        for (int p = nodePassHead[far]; p != -1; p = passNext[p]) {
            if (passA[p] == oldEnd) {
                passA[p] = newEnd;
            }
            if (passB[p] == oldEnd) {
                passB[p] = newEnd;
            }
        }
        if (nodeSelected[far] == oldEnd) {
            nodeSelected[far] = newEnd;
        }
        double[] from = spanFrom[edge];
        double[] to = spanTo[edge];
        int spans = spanCount[edge];
        spanFrom[edge] = null;
        spanTo[edge] = null;
        spanCount[edge] = 0;
        shapes[edge] = before;
        edgeLength[edge] = before.length();
        edgeTo[edge] = node;
        for (int i = 0; i < spans; i++) {
            if (from[i] < chainage) {
                breakSpan(edge, from[i], Math.min(to[i], edgeLength[edge]));
            }
            if (to[i] > chainage) {
                breakSpan(rest, Math.max(from[i] - chainage, 0), Math.min(to[i] - chainage, edgeLength[rest]));
            }
        }
        connect(node, end(edge, true), end(rest, false));
        return rest;
    }

    /** Edge ids below this have been handed out. */
    public int edgeLimit() {
        return nextEdgeId;
    }

    public boolean isLive(int edge) {
        return edge >= 0 && edge < nextEdgeId && edgeLive[edge];
    }

    private void removePassesAtNode(int node, int edge) {
        int prev = -1;
        int cur = nodePassHead[node];
        while (cur != -1) {
            int next = passNext[cur];
            if (edgeOf(passA[cur]) == edge || edgeOf(passB[cur]) == edge) {
                if (prev == -1) {
                    nodePassHead[node] = next;
                } else {
                    passNext[prev] = next;
                }
                if (nodePassTail[node] == cur) {
                    nodePassTail[node] = prev;
                }
                passAlive[cur] = false;
                passNext[cur] = -1;
            } else {
                prev = cur;
            }
            cur = next;
        }
    }

    private void cleanSelection(int node) {
        if (nodeSelected[node] == -1) {
            return;
        }
        int trunk = trunkAtNode(node);
        if (trunk == -1 || !passExists(node, trunk, nodeSelected[node])) {
            nodeSelected[node] = -1;
        }
    }

    public TrackShape shape(int edge) {
        requireEdge(edge);
        return shapes[edge];
    }

    public int from(int edge) {
        requireEdge(edge);
        return edgeFrom[edge];
    }

    public int to(int edge) {
        requireEdge(edge);
        return edgeTo[edge];
    }

    /**
     * Adds an unordered pass between two live edge ends at {@code node}.
     * Each node may have at most one end in more than one pass (its switch trunk).
     */
    public void connect(int node, int edgeEndA, int edgeEndB) {
        version++;
        requireNode(node);
        requireEndAtNode(node, edgeEndA);
        requireEndAtNode(node, edgeEndB);
        if (edgeEndA == edgeEndB) {
            throw new IllegalArgumentException("self pass: " + edgeEndA);
        }
        for (int p = nodePassHead[node]; p != -1; p = passNext[p]) {
            if ((passA[p] == edgeEndA && passB[p] == edgeEndB)
                    || (passA[p] == edgeEndB && passB[p] == edgeEndA)) {
                throw new IllegalArgumentException(
                        "duplicate pass at node " + node + ": " + edgeEndA + "," + edgeEndB);
            }
        }
        int degA = countPassesContaining(node, edgeEndA);
        int degB = countPassesContaining(node, edgeEndB);
        int trunk = trunkAtNode(node);
        if (trunk != -1) {
            if (edgeEndA == trunk) {
                if (degB > 0) {
                    throw new IllegalArgumentException("second trunk end: " + edgeEndB);
                }
            } else if (edgeEndB == trunk) {
                if (degA > 0) {
                    throw new IllegalArgumentException("second trunk end: " + edgeEndA);
                }
            } else if (degA > 0 || degB > 0) {
                throw new IllegalArgumentException(
                        "second trunk end at node " + node + ": " + (degA > 0 ? edgeEndA : edgeEndB));
            }
        } else if (degA > 0 && degB > 0) {
            throw new IllegalArgumentException("second trunk end at node " + node + ": " + edgeEndA);
        }
        ensurePassCapacity(passCount + 1);
        int p = passCount++;
        passA[p] = edgeEndA;
        passB[p] = edgeEndB;
        passNode[p] = node;
        passNext[p] = -1;
        passAlive[p] = true;
        if (nodePassTail[node] == -1) {
            nodePassHead[node] = p;
        } else {
            passNext[nodePassTail[node]] = p;
        }
        nodePassTail[node] = p;
    }

    private int countPassesContaining(int node, int end) {
        int count = 0;
        for (int p = nodePassHead[node]; p != -1; p = passNext[p]) {
            if (passA[p] == end || passB[p] == end) {
                count++;
            }
        }
        return count;
    }

    private int trunkAtNode(int node) {
        for (int p = nodePassHead[node]; p != -1; p = passNext[p]) {
            if (countPassesContaining(node, passA[p]) >= 2) {
                return passA[p];
            }
            if (countPassesContaining(node, passB[p]) >= 2) {
                return passB[p];
            }
        }
        return -1;
    }

    private boolean passExists(int node, int endA, int endB) {
        for (int p = nodePassHead[node]; p != -1; p = passNext[p]) {
            if ((passA[p] == endA && passB[p] == endB)
                    || (passA[p] == endB && passB[p] == endA)) {
                return true;
            }
        }
        return false;
    }

    public static int end(int edge, boolean atTo) {
        if (edge < 0) {
            throw new IllegalArgumentException("edge: " + edge);
        }
        return (edge << 1) | (atTo ? 1 : 0);
    }

    public static int edgeOf(int end) {
        if (end < 0) {
            throw new IllegalArgumentException("end: " + end);
        }
        return end >>> 1;
    }

    public static boolean atTo(int end) {
        if (end < 0) {
            throw new IllegalArgumentException("end: " + end);
        }
        return (end & 1) != 0;
    }

    /** Selects the leg taken by a facing move from {@code trunkEnd}; default is the first connected leg. */
    public void setSwitch(int node, int trunkEnd, int legEnd) {
        requireNode(node);
        requireEndAtNode(node, trunkEnd);
        requireEndAtNode(node, legEnd);
        if (trunkEnd == legEnd) {
            throw new IllegalArgumentException("switch end equals leg: " + legEnd);
        }
        if (countPassesContaining(node, trunkEnd) < 2) {
            throw new IllegalArgumentException("not a switch trunk: " + trunkEnd);
        }
        if (!passExists(node, trunkEnd, legEnd)) {
            throw new IllegalArgumentException("leg " + legEnd + " is not connected to trunk " + trunkEnd);
        }
        nodeSelected[node] = legEnd;
        version++;
    }

    /** The trunk end and then every leg of the switch at {@code node}; empty when there is none. */
    public int[] switchEnds(int node) {
        requireNode(node);
        int trunk = trunkAtNode(node);
        if (trunk == -1) {
            return new int[0];
        }
        int[] ends = new int[1 + countPassesContaining(node, trunk)];
        ends[0] = trunk;
        int n = 1;
        for (int p = nodePassHead[node]; p != -1; p = passNext[p]) {
            if (passA[p] == trunk || passB[p] == trunk) {
                ends[n++] = passA[p] == trunk ? passB[p] : passA[p];
            }
        }
        return ends;
    }

    public int selected(int node, int trunkEnd) {
        requireNode(node);
        requireEndAtNode(node, trunkEnd);
        if (countPassesContaining(node, trunkEnd) < 2) {
            throw new IllegalArgumentException("not a switch trunk: " + trunkEnd);
        }
        int sel = nodeSelected[node];
        if (sel != -1) {
            return sel;
        }
        for (int p = nodePassHead[node]; p != -1; p = passNext[p]) {
            if (passA[p] == trunkEnd) {
                return passB[p];
            }
            if (passB[p] == trunkEnd) {
                return passA[p];
            }
        }
        throw new IllegalStateException("switch has no leg: " + trunkEnd);
    }

    /** Marks a damaged span; overlapping or touching spans merge. */
    public void breakSpan(int edge, double from, double to) {
        requireEdge(edge);
        requireSpan(from, to, edgeLength[edge]);
        int n = spanCount[edge];
        double[] nf = new double[n + 1];
        double[] nt = new double[n + 1];
        if (n > 0) {
            System.arraycopy(spanFrom[edge], 0, nf, 0, n);
            System.arraycopy(spanTo[edge], 0, nt, 0, n);
        }
        nf[n] = from;
        nt[n] = to;
        for (int i = n; i > 0 && nf[i] < nf[i - 1]; i--) {
            double tf = nf[i];
            nf[i] = nf[i - 1];
            nf[i - 1] = tf;
            double tt = nt[i];
            nt[i] = nt[i - 1];
            nt[i - 1] = tt;
        }
        double[] mf = new double[n + 1];
        double[] mt = new double[n + 1];
        int m = 0;
        for (int i = 0; i <= n; i++) {
            if (m == 0 || nf[i] > mt[m - 1]) {
                mf[m] = nf[i];
                mt[m] = nt[i];
                m++;
            } else if (nt[i] > mt[m - 1]) {
                mt[m - 1] = nt[i];
            }
        }
        spanFrom[edge] = Arrays.copyOf(mf, m);
        spanTo[edge] = Arrays.copyOf(mt, m);
        spanCount[edge] = m;
    }

    /** Removes {@code [from, to]} from the broken spans of {@code edge}. */
    public void repairSpan(int edge, double from, double to) {
        requireEdge(edge);
        requireSpan(from, to, edgeLength[edge]);
        int n = spanCount[edge];
        if (n == 0) {
            return;
        }
        double[] of = spanFrom[edge];
        double[] ot = spanTo[edge];
        double[] nf = new double[n * 2];
        double[] nt = new double[n * 2];
        int m = 0;
        for (int i = 0; i < n; i++) {
            double a = of[i];
            double b = ot[i];
            if (b <= from || a >= to) {
                nf[m] = a;
                nt[m] = b;
                m++;
            } else {
                if (a < from) {
                    nf[m] = a;
                    nt[m] = from;
                    m++;
                }
                if (b > to) {
                    nf[m] = to;
                    nt[m] = b;
                    m++;
                }
            }
        }
        spanFrom[edge] = Arrays.copyOf(nf, m);
        spanTo[edge] = Arrays.copyOf(nt, m);
        spanCount[edge] = m;
    }

    /** from, to, from, to..., ascending. */
    public double[] brokenSpans(int edge) {
        requireEdge(edge);
        double[] out = new double[spanCount[edge] * 2];
        for (int i = 0; i < spanCount[edge]; i++) {
            out[i * 2] = spanFrom[edge][i];
            out[i * 2 + 1] = spanTo[edge][i];
        }
        return out;
    }

    /** True when {@code at} lies in a broken span, endpoints included. */
    public boolean broken(int edge, double at) {
        requireEdge(edge);
        if (!Double.isFinite(at) || at < 0.0 || at > edgeLength[edge]) {
            throw new IllegalArgumentException("chainage: " + at);
        }
        int n = spanCount[edge];
        double[] f = spanFrom[edge];
        double[] t = spanTo[edge];
        for (int i = 0; i < n; i++) {
            if (f[i] <= at && at <= t[i]) {
                return true;
            }
        }
        return false;
    }

    private void requireSpan(double from, double to, double length) {
        if (!Double.isFinite(from) || !Double.isFinite(to)
                || from < 0.0 || from >= to || to > length) {
            throw new IllegalArgumentException("span [" + from + ", " + to + "] for length " + length);
        }
    }

    private void requireNode(int node) {
        if (node < 0 || node >= nextNodeId) {
            throw new IllegalArgumentException("node: " + node);
        }
    }

    private void requireEdge(int edge) {
        if (edge < 0 || edge >= nextEdgeId || !edgeLive[edge]) {
            throw new IllegalArgumentException("edge: " + edge);
        }
    }

    private void requireEndAtNode(int node, int edgeEnd) {
        int edge = edgeOf(edgeEnd);
        requireEdge(edge);
        int actual = atTo(edgeEnd) ? edgeTo[edge] : edgeFrom[edge];
        if (actual != node) {
            throw new IllegalArgumentException("end " + edgeEnd + " is not at node " + node);
        }
    }

    double lengthOf(int edge) {
        requireEdge(edge);
        return edgeLength[edge];
    }

    /** Distance from {@code at} to the near boundary of a broken span ahead, or +inf. */
    double distanceToBroken(int edge, double at, boolean rising) {
        int n = spanCount[edge];
        if (n == 0) {
            return Double.POSITIVE_INFINITY;
        }
        double[] f = spanFrom[edge];
        double[] t = spanTo[edge];
        if (rising) {
            for (int i = 0; i < n; i++) {
                if (t[i] <= at) {
                    continue;
                }
                if (f[i] <= at) {
                    return 0.0;
                }
                return f[i] - at;
            }
        } else {
            for (int i = n - 1; i >= 0; i--) {
                if (f[i] >= at) {
                    continue;
                }
                if (t[i] >= at) {
                    return 0.0;
                }
                return at - t[i];
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    /** True when a broken span blocks travel along the segment from {@code p} to {@code q}. */
    boolean brokenBetween(int edge, double p, double q) {
        double lo = Math.min(p, q);
        double hi = Math.max(p, q);
        int n = spanCount[edge];
        double[] f = spanFrom[edge];
        double[] t = spanTo[edge];
        for (int i = 0; i < n; i++) {
            if (f[i] < hi && t[i] > lo) {
                return true;
            }
        }
        return false;
    }

    /** The {@code index}-th end a train arriving at {@code incomingEnd} may leave by under some switch position, or -1. */
    int exit(int incomingEnd, int index) {
        int edge = edgeOf(incomingEnd);
        int node = atTo(incomingEnd) ? edgeTo[edge] : edgeFrom[edge];
        int seen = 0;
        for (int p = nodePassHead[node]; p != -1; p = passNext[p]) {
            int partner = passA[p] == incomingEnd ? passB[p] : passB[p] == incomingEnd ? passA[p] : -1;
            if (partner != -1 && seen++ == index) {
                return partner;
            }
        }
        return -1;
    }

    /** End a train arriving at {@code incomingEnd} leaves by with the switches as set; -1 at an end of track. */
    public int exitAt(int incomingEnd) {
        int edge = edgeOf(incomingEnd);
        int node = atTo(incomingEnd) ? edgeTo[edge] : edgeFrom[edge];
        int count = 0;
        int firstPartner = -1;
        for (int p = nodePassHead[node]; p != -1; p = passNext[p]) {
            if (passA[p] == incomingEnd) {
                count++;
                if (firstPartner == -1) {
                    firstPartner = passB[p];
                }
            } else if (passB[p] == incomingEnd) {
                count++;
                if (firstPartner == -1) {
                    firstPartner = passA[p];
                }
            }
        }
        if (count == 0) {
            return -1;
        }
        if (count == 1) {
            return firstPartner;
        }
        int sel = nodeSelected[node];
        return sel != -1 ? sel : firstPartner;
    }

    /** Serialises live edges, passes, switch selections and broken spans; version byte first. */
    public byte[] toBytes(ShapeCodec codec) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(FORMAT_VERSION);
            out.writeInt(nextNodeId);
            out.writeInt(nextEdgeId);
            int liveEdges = 0;
            for (int e = 0; e < nextEdgeId; e++) {
                if (edgeLive[e]) {
                    liveEdges++;
                }
            }
            out.writeInt(liveEdges);
            for (int e = 0; e < nextEdgeId; e++) {
                if (!edgeLive[e]) {
                    continue;
                }
                byte[] blob = codec.write(shapes[e]);
                if (blob == null) {
                    throw new IllegalArgumentException("shape codec wrote null for edge " + e);
                }
                out.writeInt(e);
                out.writeInt(edgeFrom[e]);
                out.writeInt(edgeTo[e]);
                out.writeInt(blob.length);
                out.write(blob);
            }
            int livePasses = 0;
            for (int p = 0; p < passCount; p++) {
                if (passAlive[p]) {
                    livePasses++;
                }
            }
            out.writeInt(livePasses);
            for (int p = 0; p < passCount; p++) {
                if (passAlive[p]) {
                    out.writeInt(passNode[p]);
                    out.writeInt(passA[p]);
                    out.writeInt(passB[p]);
                }
            }
            int selections = 0;
            for (int n = 0; n < nextNodeId; n++) {
                if (nodeSelected[n] != -1) {
                    selections++;
                }
            }
            out.writeInt(selections);
            for (int n = 0; n < nextNodeId; n++) {
                if (nodeSelected[n] != -1) {
                    out.writeInt(n);
                    out.writeInt(nodeSelected[n]);
                }
            }
            int brokenEdges = 0;
            for (int e = 0; e < nextEdgeId; e++) {
                if (edgeLive[e] && spanCount[e] > 0) {
                    brokenEdges++;
                }
            }
            out.writeInt(brokenEdges);
            for (int e = 0; e < nextEdgeId; e++) {
                if (!edgeLive[e] || spanCount[e] == 0) {
                    continue;
                }
                out.writeInt(e);
                out.writeInt(spanCount[e]);
                for (int i = 0; i < spanCount[e]; i++) {
                    out.writeDouble(spanFrom[e][i]);
                    out.writeDouble(spanTo[e][i]);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    /** Restores a network written by {@link #toBytes}; rejects unknown versions or malformed data. */
    public static RailNetwork fromBytes(byte[] data, ShapeCodec codec) {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("network bytes: empty");
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            int version = in.readUnsignedByte();
            if (version != FORMAT_VERSION) {
                throw new IllegalArgumentException("version: " + version);
            }
            int nodes = in.readInt();
            int edges = in.readInt();
            if (nodes < 0) {
                throw new IllegalArgumentException("node count: " + nodes);
            }
            if (edges < 0) {
                throw new IllegalArgumentException("next edge id: " + edges);
            }
            RailNetwork net = new RailNetwork();
            net.nextNodeId = nodes;
            net.ensureNodeCapacity(nodes);
            net.nextEdgeId = edges;
            net.ensureEdgeCapacity(edges);
            int edgeCount = in.readInt();
            if (edgeCount < 0 || edgeCount > edges) {
                throw new IllegalArgumentException("edge count: " + edgeCount);
            }
            for (int i = 0; i < edgeCount; i++) {
                int id = in.readInt();
                int from = in.readInt();
                int to = in.readInt();
                int blobLen = in.readInt();
                if (id < 0 || id >= edges) {
                    throw new IllegalArgumentException("edge id: " + id);
                }
                if (net.edgeLive[id]) {
                    throw new IllegalArgumentException("duplicate edge id: " + id);
                }
                if (from < 0 || from >= nodes) {
                    throw new IllegalArgumentException("node: " + from);
                }
                if (to < 0 || to >= nodes) {
                    throw new IllegalArgumentException("node: " + to);
                }
                if (blobLen < 0) {
                    throw new IllegalArgumentException("shape byte count: " + blobLen);
                }
                byte[] blob = new byte[blobLen];
                in.readFully(blob);
                TrackShape shape = codec.read(blob);
                if (shape == null) {
                    throw new IllegalArgumentException("shape codec read null for edge " + id);
                }
                double len = shape.length();
                if (!(len > 0.0) || !Double.isFinite(len)) {
                    throw new IllegalArgumentException("shape length: " + len);
                }
                net.shapes[id] = shape;
                net.edgeFrom[id] = from;
                net.edgeTo[id] = to;
                net.edgeLength[id] = len;
                net.edgeLive[id] = true;
            }
            int passCount = in.readInt();
            if (passCount < 0) {
                throw new IllegalArgumentException("pass count: " + passCount);
            }
            for (int i = 0; i < passCount; i++) {
                int node = in.readInt();
                int a = in.readInt();
                int b = in.readInt();
                net.connect(node, a, b);
            }
            int selectionCount = in.readInt();
            if (selectionCount < 0) {
                throw new IllegalArgumentException("switch selection count: " + selectionCount);
            }
            for (int i = 0; i < selectionCount; i++) {
                int node = in.readInt();
                int legEnd = in.readInt();
                if (node < 0 || node >= nodes) {
                    throw new IllegalArgumentException("node: " + node);
                }
                int trunk = net.trunkAtNode(node);
                if (trunk == -1) {
                    throw new IllegalArgumentException("switch node: " + node);
                }
                net.setSwitch(node, trunk, legEnd);
            }
            int brokenEdges = in.readInt();
            if (brokenEdges < 0) {
                throw new IllegalArgumentException("broken edge count: " + brokenEdges);
            }
            for (int i = 0; i < brokenEdges; i++) {
                int edge = in.readInt();
                int spans = in.readInt();
                if (spans < 0) {
                    throw new IllegalArgumentException("span count: " + spans);
                }
                if (!net.isLive(edge)) {
                    throw new IllegalArgumentException("edge: " + edge);
                }
                for (int s = 0; s < spans; s++) {
                    double from = in.readDouble();
                    double to = in.readDouble();
                    net.breakSpan(edge, from, to);
                }
            }
            return net;
        } catch (IOException e) {
            throw new IllegalArgumentException("malformed network bytes", e);
        }
    }
}

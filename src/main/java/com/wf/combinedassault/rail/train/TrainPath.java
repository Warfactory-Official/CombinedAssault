package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.Line;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.net.Occupancy;
import com.wf.combinedassault.rail.net.RailNetwork;
import com.wf.combinedassault.rail.net.TrackCursor;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Track under one train, as a line in the train's own chainage. Switches are read only when an end of the train
 * enters an edge: throwing one under the train does not move its cars.
 */
public final class TrainPath implements Line {

    private final RailNetwork net;
    private int[] edges = new int[4];
    private boolean[] rising = new boolean[4];
    private double[] starts = new double[4];
    private int count;

    private final TrackSample scratch = new TrackSample();
    private double sampledAt = Double.NaN;

    /** The front of the train stands at {@code head}, facing its way, at train chainage {@code headAt}. */
    public TrainPath(RailNetwork net, TrackCursor head, double headAt) {
        this.net = net;
        edges[0] = head.edge;
        rising[0] = head.forward;
        starts[0] = headAt - (head.forward ? head.chainage : length(head.edge) - head.chainage);
        count = 1;
    }

    private TrainPath(RailNetwork net) {
        this.net = net;
    }

    public TrainPath copy() {
        TrainPath copy = new TrainPath(net);
        copy.edges = edges.clone();
        copy.rising = rising.clone();
        copy.starts = starts.clone();
        copy.count = count;
        return copy;
    }

    /** Extends to and trims around {@code [tail, head]}; false when the track ends inside it. */
    public boolean cover(double tail, double head) {
        if (!(tail <= head)) {
            throw new IllegalArgumentException("span [" + tail + ", " + head + "]");
        }
        sampledAt = Double.NaN;
        boolean covered = true;
        while (head > end()) {
            int next = net.exitAt(RailNetwork.end(edges[count - 1], rising[count - 1]));
            if (next == -1) {
                covered = false;
                break;
            }
            insert(count, RailNetwork.edgeOf(next), !RailNetwork.atTo(next), end());
        }
        while (tail < starts[0]) {
            int next = net.exitAt(RailNetwork.end(edges[0], !rising[0]));
            if (next == -1) {
                covered = false;
                break;
            }
            int edge = RailNetwork.edgeOf(next);
            insert(0, edge, RailNetwork.atTo(next), starts[0] - length(edge));
        }
        int last = count - 1;
        while (last > 0 && starts[last] > head) {
            last--;
        }
        int first = 0;
        while (first < last && starts[first + 1] < tail) {
            first++;
        }
        count = last - first + 1;
        System.arraycopy(edges, first, edges, 0, count);
        System.arraycopy(rising, first, rising, 0, count);
        System.arraycopy(starts, first, starts, 0, count);
        return covered;
    }

    private void insert(int at, int edge, boolean up, double start) {
        if (count == edges.length) {
            edges = Arrays.copyOf(edges, count * 2);
            rising = Arrays.copyOf(rising, count * 2);
            starts = Arrays.copyOf(starts, count * 2);
        }
        System.arraycopy(edges, at, edges, at + 1, count - at);
        System.arraycopy(rising, at, rising, at + 1, count - at);
        System.arraycopy(starts, at, starts, at + 1, count - at);
        edges[at] = edge;
        rising[at] = up;
        starts[at] = start;
        count++;
    }

    private double length(int edge) {
        return net.shape(edge).length();
    }

    private double end() {
        return starts[count - 1] + length(edges[count - 1]);
    }

    private int legAt(double s) {
        int i = count - 1;
        while (i > 0 && starts[i] > s) {
            i--;
        }
        return i;
    }

    private double chainage(int leg, double s) {
        double len = length(edges[leg]);
        double in = Math.max(0.0, Math.min(len, s - starts[leg]));
        return rising[leg] ? in : len - in;
    }

    public double from() {
        return starts[0];
    }

    public double to() {
        return end();
    }

    public boolean holds(int edge) {
        for (int i = 0; i < count; i++) {
            if (edges[i] == edge) {
                return true;
            }
        }
        return false;
    }

    /** Train chainage of a point of the network, NaN when it is not on this path. */
    public double locate(TrackCursor point) {
        for (int i = 0; i < count; i++) {
            if (edges[i] == point.edge) {
                return starts[i] + (rising[i] ? point.chainage : length(edges[i]) - point.chainage);
            }
        }
        return Double.NaN;
    }

    /** The same track for the train facing the other way: chainages change sign. */
    public void reverse() {
        sampledAt = Double.NaN;
        TrainPath old = copy();
        for (int i = 0; i < count; i++) {
            int k = count - 1 - i;
            edges[i] = old.edges[k];
            rising[i] = !old.rising[k];
            starts[i] = -(old.starts[k] + length(old.edges[k]));
        }
    }

    /** Adds the track under the train behind, its chainages moved by {@code shift}. */
    public void extendBack(TrainPath behind, double shift) {
        sampledAt = Double.NaN;
        for (int i = behind.count - 1; i >= 0; i--) {
            if (behind.starts[i] + shift < starts[0] - 1e-3) {
                insert(0, behind.edges[i], behind.rising[i], behind.starts[i] + shift);
            }
        }
    }

    /** The network cut {@code edge}, now {@code cut} long, and moved what follows to {@code rest}. */
    public void edgeCut(int edge, double cut, int rest) {
        sampledAt = Double.NaN;
        for (int i = 0; i < count; i++) {
            if (edges[i] == edge) {
                if (rising[i]) {
                    insert(i + 1, rest, true, starts[i] + cut);
                } else {
                    double start = starts[i];
                    starts[i] = start + length(rest);
                    insert(i, rest, false, start);
                }
                i++;
            }
        }
    }

    /** Position on the network at train chainage {@code s}, facing the front of the train. */
    public TrackCursor cursor(double s) {
        int leg = legAt(s);
        return new TrackCursor(edges[leg], chainage(leg, s), rising[leg]);
    }

    /** Centreline at train chainage {@code s}, facing the front of the train. */
    public void sample(double s, TrackSample out) {
        int leg = legAt(s);
        net.shape(edges[leg]).sample(chainage(leg, s), out);
        if (!rising[leg]) {
            out.reverse();
        }
    }

    private TrackSample at(double s) {
        if (s != sampledAt) {
            sample(s, scratch);
            sampledAt = s;
        }
        return scratch;
    }

    @Override
    public double grade(double s) {
        return at(s).grade;
    }

    @Override
    public double curvature(double s) {
        return at(s).curvature;
    }

    @Override
    public double cant(double s) {
        return at(s).cant;
    }

    /** Replaces what {@code owner} holds with the track under {@code [tail, head]}. */
    public void occupy(Occupancy occupancy, int owner, double tail, double head) {
        occupancy.clear(owner);
        stretches(tail, head, (edge, from, to) -> occupancy.occupy(owner, edge, from, to));
    }

    interface Stretch {
        void on(int edge, double from, double to);
    }

    void stretches(double tail, double head, Stretch out) {
        for (int i = 0; i < count; i++) {
            double a = chainage(i, tail);
            double b = chainage(i, head);
            if (a != b) {
                out.on(edges[i], Math.min(a, b), Math.max(a, b));
            }
        }
    }

    /** Another owner on the track under {@code [tail, head]}, or -1. */
    public int taken(Occupancy occupancy, int owner, double tail, double head) {
        for (int i = 0; i < count; i++) {
            double a = chainage(i, tail);
            double b = chainage(i, head);
            if (a != b) {
                int other = occupancy.occupant(edges[i], Math.min(a, b), Math.max(a, b), owner);
                if (other != -1) {
                    return other;
                }
            }
        }
        return -1;
    }

    public byte[] toBytes() {
        ByteBuffer buf = ByteBuffer.allocate(4 + 13 * count);
        buf.putInt(count);
        for (int i = 0; i < count; i++) {
            buf.putInt(edges[i]);
            buf.put((byte) (rising[i] ? 1 : 0));
            buf.putDouble(starts[i]);
        }
        return buf.array();
    }

    public static TrainPath fromBytes(byte[] data, RailNetwork net) {
        ByteBuffer buf = ByteBuffer.wrap(data);
        TrainPath path = new TrainPath(net);
        int count = buf.getInt();
        for (int i = 0; i < count; i++) {
            int edge = buf.getInt();
            boolean up = buf.get() != 0;
            path.insert(i, edge, up, buf.getDouble());
        }
        return path;
    }
}

package com.wf.combinedassault.rail.net;

import com.wf.combinedassault.rail.geom.TrackSample;

/** Mutable position on a network: edge, chainage, and facing (true toward rising chainage). */
public final class TrackCursor {

    public enum Stop { NONE, END_OF_TRACK, BROKEN }

    public int edge;
    public double chainage;
    public boolean forward;
    private double remaining;

    public TrackCursor(int edge, double chainage, boolean forward) {
        if (edge < 0) {
            throw new IllegalArgumentException("edge: " + edge);
        }
        if (!Double.isFinite(chainage) || chainage < 0.0) {
            throw new IllegalArgumentException("chainage: " + chainage);
        }
        this.edge = edge;
        this.chainage = chainage;
        this.forward = forward;
    }

    /**
     * Moves along the track by a signed distance in metres; positive travels in the facing direction,
     * negative moves against it without flipping {@code forward}.
     * On a stop the cursor rests at the obstacle and {@link #remaining()} is the signed distance not travelled.
     */
    public Stop advance(RailNetwork net, double distance) {
        double len = net.lengthOf(edge);
        requireChainage(len);
        if (!Double.isFinite(distance)) {
            throw new IllegalArgumentException("distance: " + distance);
        }
        if (distance == 0.0) {
            remaining = 0.0;
            return Stop.NONE;
        }
        boolean positive = distance > 0.0;
        double rem = Math.abs(distance);
        while (true) {
            int tdir = (forward == positive) ? 1 : -1;
            double distToEnd = tdir > 0 ? len - chainage : chainage;
            double distToBroken = net.distanceToBroken(edge, chainage, tdir > 0);
            double limit = Math.min(distToEnd, distToBroken);
            if (rem < limit) {
                chainage += tdir * rem;
                remaining = 0.0;
                return Stop.NONE;
            }
            boolean hitBroken = distToBroken <= distToEnd;
            if (limit > 0.0) {
                chainage += tdir * limit;
                rem -= limit;
            }
            if (hitBroken) {
                remaining = rem == 0.0 ? 0.0 : (positive ? rem : -rem);
                return Stop.BROKEN;
            }
            chainage = tdir > 0 ? len : 0.0;
            int exitEnd = RailNetwork.end(edge, tdir > 0);
            int leaveEnd = net.exitAt(exitEnd);
            if (leaveEnd == -1) {
                remaining = rem == 0.0 ? 0.0 : (positive ? rem : -rem);
                return Stop.END_OF_TRACK;
            }
            edge = RailNetwork.edgeOf(leaveEnd);
            boolean atTo = RailNetwork.atTo(leaveEnd);
            len = net.lengthOf(edge);
            chainage = atTo ? len : 0.0;
            forward = (!atTo) == positive;
            if (rem == 0.0) {
                remaining = 0.0;
                return Stop.NONE;
            }
        }
    }

    /** Signed distance left over by the last {@link #advance}: same sign as the distance passed in. */
    public double remaining() {
        return remaining;
    }

    /** Samples the centreline in the direction the cursor faces. */
    public void sample(RailNetwork net, TrackSample out) {
        double len = net.lengthOf(edge);
        requireChainage(len);
        net.shape(edge).sample(chainage, out);
        if (!forward) {
            out.reverse();
        }
    }

    public TrackCursor copy() {
        TrackCursor copy = new TrackCursor(edge, chainage, forward);
        copy.remaining = remaining;
        return copy;
    }

    public void set(TrackCursor other) {
        edge = other.edge;
        chainage = other.chainage;
        forward = other.forward;
        remaining = other.remaining;
    }

    private void requireChainage(double len) {
        if (!(chainage >= 0.0 && chainage <= len)) {
            throw new IllegalArgumentException("chainage: " + chainage);
        }
    }
}

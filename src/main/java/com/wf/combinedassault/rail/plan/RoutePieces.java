package com.wf.combinedassault.rail.plan;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.wflib.rail.api.AlignElement;
import com.wf.wflib.rail.api.Centreline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** A planned route as the pieces of track that make it. */
public final class RoutePieces {

    /** Aimed length of one piece, m. */
    public static final double PIECE = 24;
    /** Ends level, a piece is at its steepest twice its mean slope: gentler lines are tried down to that. */
    private static final double[] EASED = {0.97, 0.85, 0.75, 0.65, 0.55, 0.49};

    private RoutePieces() {
    }

    /** Chainages the pieces meet at: every end of a straight or an arc, evenly in between, and each fixed height. */
    private static double[] joints(Centreline line, double[] fixed) {
        List<Double> out = new ArrayList<>();
        out.add(0.0);
        double from = 0;
        for (AlignElement element : line.elements()) {
            double length = element.length();
            if (length < 1e-6) {
                continue;
            }
            int parts = Math.max(1, (int) Math.round(length / PIECE));
            for (int i = 1; i <= parts; i++) {
                out.add(from + length * i / parts);
            }
            from += length;
        }
        Set<Double> kept = new HashSet<>();
        for (int i = 1; i < fixed.length && i < from; i++) {
            if (!Double.isNaN(fixed[i])) {
                kept.add((double) i);
            }
        }
        out.removeAll(kept);
        out.addAll(kept);
        Collections.sort(out);
        // A sliver between two joints is no piece of track.
        for (int i = out.size() - 2; i > 0; i--) {
            if (kept.contains(out.get(i))) {
                continue;
            }
            if (out.get(i + 1) - out.get(i) < PIECE / 4 || out.get(i) - out.get(i - 1) < PIECE / 4) {
                out.remove(i);
            }
        }
        return out.stream().mapToDouble(Double::doubleValue).toArray();
    }

    /**
     * @param ground surface under the route, one sample a metre
     * @param fixed  heights wanted, as {@link HeightProfile#solve}
     * @return null when no track follows the route: two fixed heights too far apart, or a bend too sharp
     */
    public static List<TrackPath> plan(Centreline line, double[] ground, double[] fixed, double grade) {
        double steepest = Math.min(grade, RailMap.MAX_GRADE);
        double[] joints = joints(line, fixed);
        double least = HeightProfile.least(fixed);
        for (double eased : EASED) {
            double rise = Math.max(steepest * eased, least);
            double[] heights = HeightProfile.solve(ground, fixed, rise);
            if (heights == null) {
                return null;
            }
            double[] at = new double[joints.length];
            for (int i = 0; i < at.length; i++) {
                int k = Math.min((int) joints[i], heights.length - 2);
                at[i] = heights[k] + (heights[k + 1] - heights[k]) * (joints[i] - k);
            }
            List<TrackPath> pieces = lay(line, joints, at);
            if (pieces == null || pieces.stream().allMatch(piece -> steepest(piece) <= steepest)) {
                return pieces;
            }
            if (rise == least) {
                return null;
            }
        }
        return null;
    }

    private static double steepest(TrackPath piece) {
        TrackSample s = new TrackSample();
        double out = 0;
        for (int i = 0; i <= 8; i++) {
            piece.sample(piece.length() * i / 8, s);
            out = Math.max(out, Math.abs(s.grade));
        }
        return out;
    }

    private static List<TrackPath> lay(Centreline line, double[] joints, double[] heights) {
        int n = joints.length;
        double[] slopes = new double[n];
        for (int i = 1; i < n - 1; i++) {
            double before = (heights[i] - heights[i - 1]) / (joints[i] - joints[i - 1]);
            double after = (heights[i + 1] - heights[i]) / (joints[i + 1] - joints[i]);
            slopes[i] = before * after <= 0 ? 0 : Math.signum(before) * Math.min(Math.abs(before), Math.abs(after));
        }
        List<TrackPath> out = new ArrayList<>();
        Pose start = pose(line, joints[0], heights[0], slopes[0]);
        for (int i = 1; i < n; i++) {
            Pose end = pose(line, joints[i], heights[i], slopes[i]);
            List<TrackPath> piece = join(start, end);
            if (piece == null) {
                return null;
            }
            out.addAll(piece);
            start = end;
        }
        return out;
    }

    /** One bend, else two opposite ones; null when neither fits. */
    static List<TrackPath> join(Pose from, Pose to) {
        Optional<TrackPath> bend = RailMap.toPose(from, to);
        if (bend.isPresent()) {
            return List.of(bend.get());
        }
        double dx = to.x() - from.x();
        double dz = to.z() - from.z();
        double ax = Math.cos(from.heading());
        double az = Math.sin(from.heading());
        double bx = Math.cos(to.heading());
        double bz = Math.sin(to.heading());
        // Biarc, all four tangents equal: 2(1 - a.b) t^2 + 2 d.(a + b) t - d.d = 0.
        double square = 2 * (1 - ax * bx - az * bz);
        double half = dx * (ax + bx) + dz * (az + bz);
        double tangent = (dx * dx + dz * dz) / (half + Math.sqrt(half * half + square * (dx * dx + dz * dz)));
        if (!(tangent > 0)) {
            return null;
        }
        double wayX = dx - tangent * (ax + bx);
        double wayZ = dz - tangent * (az + bz);
        Pose middle = new Pose(from.x() + tangent * ax + wayX / 2, (from.y() + to.y()) / 2, from.z() + tangent * az + wayZ / 2,
                Math.atan2(wayZ, wayX), (to.y() - from.y()) / Math.hypot(dx, dz));
        Optional<TrackPath> first = RailMap.toPose(from, middle);
        Optional<TrackPath> second = RailMap.toPose(middle, to);
        return first.isPresent() && second.isPresent() ? List.of(first.get(), second.get()) : null;
    }

    private static Pose pose(Centreline line, double chainage, double y, double slope) {
        AlignElement.Sample at = line.at(chainage);
        return new Pose(at.x(), y, at.z(), at.heading(), slope);
    }
}

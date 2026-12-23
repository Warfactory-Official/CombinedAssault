package com.wf.combinedassault.rail.plan;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.wflib.rail.api.AlignElement;
import com.wf.wflib.rail.api.AlignPoint;
import com.wf.wflib.rail.api.Alignment;
import com.wf.wflib.rail.api.Centreline;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

/** The track from an open end onto a route and along what is left of it. */
public final class RoutePlan {

    /** Tried in turn: how far along the route the track meets it, m past the point nearest the open end. */
    private static final double[] MEETS = {16, 32, 48, 72, 110, 160};
    /** Climb from the open end to the route, both ends level. */
    private static final double EASY = RailMap.MAX_GRADE / 2 * 0.95;
    private static final double SEARCH = 4;

    private RoutePlan() {
    }

    /**
     * Any thread.
     *
     * @param ground surface height at x, z
     * @return empty when nothing of the route is left, null when no track fits
     */
    public static List<TrackPath> from(Pose end, Alignment alignment, DoubleBinaryOperator ground) {
        Centreline route = alignment.compile().centreline();
        Centreline line = distance(end, route.at(0)) <= distance(end, route.at(route.length())) ? route : route.reversed();
        double nearest = 0;
        for (double s = 0; s <= line.length(); s += SEARCH) {
            if (distance(end, line.at(s)) < distance(end, line.at(nearest))) {
                nearest = s;
            }
        }
        if (line.length() - nearest < MEETS[0]) {
            return List.of();
        }
        double[] set = HeightProfile.free((int) Math.ceil(line.length()) + 1);
        for (AlignPoint point : alignment.points()) {
            if (point.hasHeight()) {
                int at = 0;
                double best = Double.POSITIVE_INFINITY;
                for (int s = 0; s < set.length; s++) {
                    AlignElement.Sample there = line.at(Math.min(s, line.length()));
                    double away = Math.hypot(there.x() - point.x(), there.z() - point.z());
                    if (away < best) {
                        best = away;
                        at = s;
                    }
                }
                set[at] = point.height();
            }
        }
        for (double past : MEETS) {
            double from = Math.min(nearest + past, line.length());
            AlignElement.Sample at = line.at(from);
            double away = distance(end, at);
            double wanted = ground.applyAsDouble(at.x(), at.z());
            for (int s = (int) nearest; s <= from && s < set.length; s++) {
                wanted = Double.isNaN(set[s]) ? wanted : set[s];
            }
            double y = Math.clamp(wanted, end.y() - away * EASY, end.y() + away * EASY);
            List<TrackPath> onto = RoutePieces.join(end, new Pose(at.x(), y, at.z(), at.heading(), 0));
            if (onto == null || onto.stream().mapToDouble(TrackPath::length).sum() > Math.min(RailMap.MAX_LENGTH, away * 1.5)
                    || onto.stream().anyMatch(piece -> new RailMap().check(piece) != null)) {
                continue;
            }
            List<TrackPath> out = new ArrayList<>(onto);
            Centreline rest = line.part(from, line.length());
            if (rest.length() >= SEARCH) {
                double[] heights = new double[(int) Math.ceil(rest.length()) + 1];
                for (int i = 0; i < heights.length; i++) {
                    AlignElement.Sample s = rest.at(i);
                    heights[i] = ground.applyAsDouble(s.x(), s.z());
                }
                double[] fixed = HeightProfile.free(heights.length);
                for (int i = 1; i < fixed.length; i++) {
                    int s = (int) Math.round(from + i);
                    fixed[i] = s < set.length ? set[s] : Double.NaN;
                }
                fixed[0] = y;
                List<TrackPath> along = RoutePieces.plan(rest, heights, fixed, RailMap.MAX_GRADE);
                if (along == null) {
                    return null;
                }
                out.addAll(along);
            }
            return out;
        }
        return null;
    }

    private static double distance(Pose end, AlignElement.Sample at) {
        return Math.hypot(end.x() - at.x(), end.z() - at.z());
    }
}

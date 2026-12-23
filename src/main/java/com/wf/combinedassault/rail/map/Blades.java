package com.wf.combinedassault.rail.map;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.net.RailNetwork;

/** The movable rails of the switches. Left and right as seen leaving the switch along a leg. */
public final class Blades {

    /** The legs' centre lines this far apart: the blade ends. */
    private static final double SPREAD = 0.25;
    private static final double LONGEST = 20;
    private static final double STEP = 0.25;

    private Blades() {
    }

    /** Length from the switch over which a rail of {@code leg} moves; 0 = it is a running rail there. */
    public static double length(RailMap map, int node, int leg, boolean right) {
        double out = 0;
        int[] ends = map.net().switchEnds(node);
        for (int i = 1; i < ends.length; i++) {
            double apart = ends[i] == leg ? 0 : apart(map, leg, ends[i]);
            if (apart != 0 && apart > 0 == right) {
                out = Math.max(out, Math.abs(apart));
            }
        }
        return out;
    }

    /** Whether the blade lies against the running rail beside it, as the switch is set. */
    public static boolean closed(RailMap map, int node, int leg, boolean right) {
        int set = map.net().selected(node, map.net().switchEnds(node)[0]);
        return set == leg || apart(map, leg, set) > 0 != right;
    }

    /** Along {@code leg} from the switch, in the direction of leaving it. */
    public static void sample(RailMap map, int leg, double at, TrackSample out) {
        TrackPath path = map.path(RailNetwork.edgeOf(leg));
        boolean back = RailNetwork.atTo(leg);
        path.sample(back ? path.length() - at : at, out);
        if (back) {
            out.heading += Math.PI;
            out.grade = -out.grade;
        }
    }

    /** Where {@code other} has parted from {@code leg}, m from the switch; negative = to its left, 0 = never. */
    private static double apart(RailMap map, int leg, int other) {
        double end = Math.min(LONGEST, Math.min(map.path(RailNetwork.edgeOf(leg)).length(), map.path(RailNetwork.edgeOf(other)).length()));
        TrackSample a = new TrackSample();
        TrackSample b = new TrackSample();
        double aside = 0;
        for (double at = STEP; at <= end; at += STEP) {
            sample(map, leg, at, a);
            sample(map, other, at, b);
            aside = (b.z - a.z) * Math.cos(a.heading) - (b.x - a.x) * Math.sin(a.heading);
            if (Math.abs(aside) >= SPREAD) {
                return Math.signum(aside) * at;
            }
        }
        return Math.signum(aside) * end;
    }
}

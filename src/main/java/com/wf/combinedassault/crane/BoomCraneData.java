package com.wf.combinedassault.crane;

import com.google.gson.annotations.SerializedName;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** {@code crane} block of a vehicle definition. Blocks, degrees, kg, seconds. */
public class BoomCraneData {

    public static class Turn {
        public String part;
        public float speed;
        public float ease = 0.6F;
    }

    public static class Telescope {
        public List<String> nodes = List.of();
        /** Per section. */
        public float travel;
        /** Of the tip. */
        public float speed;
    }

    public static class Winch {
        @Nullable
        public String drum;
        public float radius = 0.3F;
        public float speed;
        /** Tip to hook block, shortest and longest. */
        public float[] rope;
    }

    public static class Hook {
        public String tip;
        public String block;
        public String ropes;
        public float sling = 1.5F;
        /** Rest pose of block and ropes = travel position. */
        public boolean stow;
        public boolean missiles;
    }

    public static class Run {
        public String node;
        public String to;
    }

    public static class Ram {
        public String barrel;
        public String rod;
    }

    public static class Level {
        /** Rotatable part. */
        public String node;
        public float share;
        public float max;
    }

    public static class Outriggers {
        public String part;
        public List<String> feet = List.of();
        /** Ground this far under a sole still carries it. */
        public float reach = 0.5F;
        /** Share of the chart with them in. */
        public float without;
    }

    public static class Clearance {
        public float[] slew;
        public float luff;
    }

    public static class Travel {
        /** Share of the chart. */
        public float load;
        /** Blocks per tick. */
        public float speed;
    }

    /** Seat part. */
    public String operator;
    @Nullable
    public String unfold;
    public Turn slew;
    public Turn luff;
    @Nullable
    public Telescope telescope;
    public Winch winch;
    public Hook hook;
    public List<Run> runs = List.of();
    public List<Ram> rams = List.of();
    @Nullable
    public Level level;
    @Nullable
    public Outriggers outriggers;
    /** Rows of reach, kg. */
    public double[][] chart;
    public List<Clearance> clearance = List.of();
    @SerializedName("keep_out")
    public List<double[]> keepOut = List.of();
    public Travel travel = new Travel();

    public double extension() {
        return telescope == null ? 0 : telescope.travel * telescope.nodes.size();
    }

    /** kg at a horizontal reach from the slew axis. */
    public double rated(double reach) {
        if (reach <= chart[0][0]) {
            return chart[0][1];
        }
        for (int i = 1; i < chart.length; i++) {
            if (reach <= chart[i][0]) {
                double t = (reach - chart[i - 1][0]) / (chart[i][0] - chart[i - 1][0]);
                return chart[i - 1][1] + t * (chart[i][1] - chart[i - 1][1]);
            }
        }
        return 0;
    }

    /** Lowest boom angle at a slew. */
    public float floor(float slew) {
        float floor = 0;
        for (Clearance c : clearance) {
            if (Math.abs(slew) > c.slew[0] && Math.abs(slew) < c.slew[1]) {
                floor = Math.max(floor, c.luff);
            }
        }
        return floor;
    }
}

package com.wf.combinedassault.walker;

/**
 * Leg layout and step limits, blocks and ticks. Vehicle frame: +x left, +z forward.
 *
 * @param homeX      rest foot position per leg
 * @param foldX      foot position per leg, parked
 * @param hipX       hip joint per leg
 * @param walk       step group per leg, slow gait: groups swing one at a time
 * @param trot       step group per leg above {@code trotSpeed}
 * @param stride     body travel per full cycle
 * @param extent     furthest a planted foot may trail its home; motion stops there
 * @param climb      rise per stride
 * @param clearance  sole height over the highest block passed
 * @param footRadius half width of the sole
 * @param minTicks   fastest step, weight shift included
 * @param maxTicks   slowest step
 * @param leg        hip joint to sole, straight
 * @param hip        hip joint over the sole, standing
 * @param fold       highest a foot tucks up from standing
 * @param belly      belly over the ground, standing
 * @param level      share of the ground's slope the body takes
 */
public record GaitSpec(double[] homeX, double[] homeZ, double[] foldX, double[] foldZ, double[] hipX, double[] hipZ, int[] walk, int[] trot, double trotSpeed, double stride,
                       double extent, double climb, double clearance, double footRadius, double minTicks,
                       double maxTicks, double leg, double hip, double fold, double belly, double level) {

    /** Parks on its rest positions. */
    public GaitSpec(double[] homeX, double[] homeZ, double[] hipX, double[] hipZ, int[] walk, int[] trot, double trotSpeed, double stride,
                    double extent, double climb, double clearance, double footRadius, double minTicks,
                    double maxTicks, double leg, double hip, double fold, double belly, double level) {
        this(homeX, homeZ, homeX, homeZ, hipX, hipZ, walk, trot, trotSpeed, stride, extent, climb, clearance, footRadius,
                minTicks, maxTicks, leg, hip, fold, belly, level);
    }

    public GaitSpec {
        int legs = homeX.length;
        if (legs < 2 || homeZ.length != legs || foldX.length != legs || foldZ.length != legs || hipX.length != legs || hipZ.length != legs || walk.length != legs || trot.length != legs) {
            throw new IllegalArgumentException("gait: needs 2+ legs, one home and one group per gait each");
        }
        if (groups(walk) < 2 || groups(trot) < 2) {
            throw new IllegalArgumentException("gait: needs 2+ step groups, else every foot lifts at once");
        }
        if (!(stride > 0) || !(extent > stride / 2) || !(climb > 0) || !(clearance > 0) || !(footRadius > 0)
                || !(minTicks >= 2) || !(maxTicks >= minTicks) || !(leg > hip) || !(hip > belly) || !(belly > 0) || !(fold > 0)) {
            throw new IllegalArgumentException("gait: needs stride, climb, clearance, foot_radius > 0, "
                    + "extent > stride / 2, 2 <= min_ticks <= max_ticks, leg > hip > belly > 0, fold > 0");
        }
    }

    public int legs() {
        return homeX.length;
    }

    /** Blocks/tick at which steps reach {@code minTicks}. */
    public double topSpeed() {
        return stride / (groups(trot) * minTicks);
    }

    static int groups(int[] group) {
        int max = 0;
        for (int g : group) {
            max = Math.max(max, g + 1);
        }
        return max;
    }
}

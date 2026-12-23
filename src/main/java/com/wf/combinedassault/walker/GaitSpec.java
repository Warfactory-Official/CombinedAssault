package com.wf.combinedassault.walker;

/**
 * Leg layout and step limits, blocks and ticks. Vehicle frame: +x left, +z forward.
 *
 * @param homeX      rest foot position per leg
 * @param walk       step group per leg, slow gait: groups swing one at a time
 * @param trot       step group per leg above {@code trotSpeed}
 * @param stride     body travel per full cycle
 * @param extent     furthest a planted foot may trail its home; motion stops there
 * @param climb      largest height change of one step
 * @param clearance  sole height over the highest block passed
 * @param footRadius half width of the sole
 * @param minTicks   fastest step, weight shift included
 * @param maxTicks   slowest step
 */
public record GaitSpec(double[] homeX, double[] homeZ, int[] walk, int[] trot, double trotSpeed, double stride,
                       double extent, double climb, double clearance, double footRadius, double minTicks,
                       double maxTicks) {

    public GaitSpec {
        int legs = homeX.length;
        if (legs < 2 || homeZ.length != legs || walk.length != legs || trot.length != legs) {
            throw new IllegalArgumentException("gait: needs 2+ legs, one home and one group per gait each");
        }
        if (groups(walk) < 2 || groups(trot) < 2) {
            throw new IllegalArgumentException("gait: needs 2+ step groups, else every foot lifts at once");
        }
        if (!(stride > 0) || !(extent > stride / 2) || !(climb > 0) || !(clearance > 0) || !(footRadius > 0)
                || !(minTicks >= 2) || !(maxTicks >= minTicks)) {
            throw new IllegalArgumentException("gait: needs stride, climb, clearance, foot_radius > 0, "
                    + "extent > stride / 2, 2 <= min_ticks <= max_ticks");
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

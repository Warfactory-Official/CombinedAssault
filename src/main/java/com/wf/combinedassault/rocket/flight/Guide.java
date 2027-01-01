package com.wf.combinedassault.rocket.flight;

/** Degrees off straight up to hold on the way up. */
public final class Guide {

    private static final double FROM = 200;
    private static final double TO = 6000;
    private static final double MOST = 15;
    private static final double SHAPE = 0.7;
    /** Degrees of nose up per m/s of fall, upper stage. */
    private static final double HOLD = 0.8;
    private static final double MOST_HOLD = 50;

    private Guide() {
    }

    /** @param upper the upper stage is lit: level off and hold the height */
    public static double tilt(double y, double vy, boolean upper) {
        if (upper) {
            return 90 - Math.clamp(-vy * HOLD, 0, MOST_HOLD);
        }
        return MOST * Math.pow(Math.clamp((y - FROM) / (TO - FROM), 0, 1), SHAPE);
    }
}

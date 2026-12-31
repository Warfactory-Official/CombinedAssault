package com.wf.combinedassault.aircraft;

/** Water forces on a planing hull: blocks, ticks, unit mass. */
public final class PlaningHull {

    /** Added support at lift-off speed, share of hydrostatic. TODO estimate. */
    private static final double PLANING = 4;
    /** Peak resistance / weight, at {@link #HUMP_SPEED}. TODO estimate. */
    private static final double HUMP_DRAG = 0.16;
    /** Skin friction / weight at lift-off speed. TODO estimate. */
    private static final double SKIN_DRAG = 0.1;
    /** Hump centre and width, share of lift-off speed. */
    private static final double HUMP_SPEED = 0.4;
    private static final double HUMP_WIDTH = 0.2;
    /** Deg nose up at the hump. */
    private static final double HUMP_TRIM = 4;
    private static final double MAX_IMMERSION = 4;
    /** b/t under which resistance fades to 0 => comes to rest. */
    private static final double CREEP = 0.05;
    private static final double MAX_DAMPING = 0.8;

    private PlaningHull() {
    }

    /**
     * @param immersion mean keel depth / draft
     * @param ride forward speed / lift-off speed
     * @return upward acceleration; at rest == gravity at immersion 1
     */
    public static double support(double gravity, double immersion, double ride) {
        return gravity * Math.min(immersion, MAX_IMMERSION) * stiffness(ride);
    }

    /** Share of vertical speed lost this tick, critical. */
    public static double heaveDamping(double gravity, double draft, double immersion, double ride) {
        return Math.min(MAX_DAMPING, 2 * Math.sqrt(gravity * stiffness(ride) / draft) * Math.min(1, immersion * 2));
    }

    /** Deceleration along the heading, signed as {@code speed}. */
    public static double drag(double gravity, double support, double speed, double ride) {
        double carried = Math.min(1, support / gravity);
        return gravity * carried * (HUMP_DRAG * hump(ride) + SKIN_DRAG * ride) * Math.tanh(speed / CREEP);
    }

    /** Deg, nose up. */
    public static double trim(double ride) {
        return HUMP_TRIM * hump(ride);
    }

    private static double stiffness(double ride) {
        return 1 + PLANING * ride * ride;
    }

    private static double hump(double ride) {
        double x = (ride - HUMP_SPEED) / HUMP_WIDTH;
        return Math.exp(-x * x);
    }
}

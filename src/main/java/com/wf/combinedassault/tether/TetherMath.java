package com.wf.combinedassault.tether;

import net.minecraft.world.phys.Vec3;

/** The rope as a length limit between a fixed and a free end; blocks and blocks a tick. */
public final class TetherMath {

    /** Rope left out at the end of a reel. */
    public static final double STOP = 1;
    private static final double REEL_SPEED = 0.1;
    private static final double REEL_CREEP = 0.03;

    private TetherMath() {
    }

    /** Rope the reel takes in this tick with {@code length} out; slower near the end. */
    public static double reelStep(double length) {
        return Math.clamp(0.05 * (length - STOP), REEL_CREEP, REEL_SPEED);
    }

    /** Rope out after a tick of reeling, the free end {@code distance} out; {@code length} NaN: the reel just started. */
    public static double reel(double length, double distance) {
        double out = Double.isNaN(length) ? distance : Math.min(length, distance);
        return Math.max(STOP, out - reelStep(out));
    }

    /** Move that brings the free end, at {@code out} from the fixed one, back within {@code length}. */
    public static Vec3 pull(Vec3 out, double length) {
        double distance = out.length();
        return distance > length ? out.scale(length / distance - 1) : Vec3.ZERO;
    }

    /**
     * Velocity of a free end on a taut rope: the part leading away from the fixed end is gone, relative to that end's
     * own velocity.
     */
    public static Vec3 hold(Vec3 velocity, Vec3 fixed, Vec3 out) {
        Vec3 along = out.normalize();
        double away = velocity.subtract(fixed).dot(along);
        return away > 0 ? velocity.subtract(along.scale(away)) : velocity;
    }
}

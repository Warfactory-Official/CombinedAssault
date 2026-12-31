package com.wf.combinedassault.walker;

import net.minecraft.network.FriendlyByteBuf;

import java.util.function.DoubleBinaryOperator;
import com.wf.wflib.core.api.Turn;

/**
 * Balance of a legged body: a shove topples it, tilts it or is walked off. Rigid body pivoting over the edge of its feet;
 * SI in, blocks and ticks out.
 */
final class Stagger {
    /** Off-balance that floors; below {@link #ABSORB} no reaction. */
    static final double FALL = 1, ABSORB = 0.06;
    /** Real hull against the rigid ideal: joints give, crew startled. */
    private static final double GAIN = 2;
    private static final double GRAVITY = 9.81, TICKS = 20;
    /** Drift and carried off-balance kept per tick. */
    private static final double DRIFT = 0.88, RECOVERY = 0.96;
    private static final double SPRING = 0.045, DAMPING = 0.24;
    /** Peak tilt rate, rad/tick, of a shove at {@link #FALL}. */
    private static final double KICK = 0.075;
    private static final double MAX_TILT = 0.3;
    private static final int DOWN_TICKS = 40;

    private double momentX, momentZ, impulseX, impulseZ;
    private double carried;
    private int down;
    double driftX, driftZ;
    /** Rise per block along world x / z. */
    double tiltX, tiltZ;
    private double rateX, rateZ;

    /** @param arm height of the hit over the feet, m; impulse N s */
    void shove(double x, double z, double arm) {
        impulseX += x;
        impulseZ += z;
        momentX += x * arm;
        momentZ += z * arm;
    }

    /** Angular impulse, N m s, that tips {@code mass} kg with its centre {@code height} up over an edge {@code base} away. */
    static double capacity(double mass, double height, double base) {
        double radius = Math.hypot(height, base);
        return mass * radius * Math.sqrt(2 * GRAVITY * (radius - height));
    }

    /** @param base distance from the body to the edge of its feet towards (x, z) */
    void tick(double mass, double height, DoubleBinaryOperator base) {
        double moment = Math.hypot(momentX, momentZ);
        double ratio = moment == 0 ? 0
                : GAIN * moment / capacity(mass, height, base.applyAsDouble(momentX / moment, momentZ / moment));
        carried *= RECOVERY;
        if (ratio > ABSORB) {
            carried += ratio;
            driftX += impulseX / mass / TICKS;
            driftZ += impulseZ / mass / TICKS;
            double kick = KICK * Math.min(ratio, FALL);
            rateX -= kick * momentX / moment;
            rateZ -= kick * momentZ / moment;
            if (carried >= FALL) {
                down = DOWN_TICKS;
            }
        }
        momentX = momentZ = impulseX = impulseZ = 0;
        down = Math.max(0, down - 1);
        driftX *= DRIFT;
        driftZ *= DRIFT;
        rateX += -SPRING * tiltX - DAMPING * rateX;
        rateZ += -SPRING * tiltZ - DAMPING * rateZ;
        tiltX = Math.clamp(tiltX + rateX, -MAX_TILT, MAX_TILT);
        tiltZ = Math.clamp(tiltZ + rateZ, -MAX_TILT, MAX_TILT);
        if (steady()) {
            driftX = driftZ = tiltX = tiltZ = rateX = rateZ = carried = 0;
        }
    }

    /** Ticks of travel at the drift speed until the body stands over its feet again. */
    static double capture(double height) {
        return Math.sqrt(height / GRAVITY) * TICKS;
    }

    void blocked() {
        driftX = driftZ = 0;
    }

    void crossed(Turn turn) {
        double x = momentX;
        double z = momentZ;
        momentX = turn.directionX(x, z);
        momentZ = turn.directionZ(x, z);
        x = impulseX;
        z = impulseZ;
        impulseX = turn.directionX(x, z);
        impulseZ = turn.directionZ(x, z);
        x = driftX;
        z = driftZ;
        driftX = turn.directionX(x, z);
        driftZ = turn.directionZ(x, z);
        x = tiltX;
        z = tiltZ;
        tiltX = turn.directionX(x, z);
        tiltZ = turn.directionZ(x, z);
        x = rateX;
        z = rateZ;
        rateX = turn.directionX(x, z);
        rateZ = turn.directionZ(x, z);
    }

    void write(FriendlyByteBuf buf) {
        for (double v : new double[]{momentX, momentZ, impulseX, impulseZ, carried, driftX, driftZ, tiltX, tiltZ, rateX, rateZ}) {
            buf.writeDouble(v);
        }
        buf.writeVarInt(down);
    }

    void read(FriendlyByteBuf buf) {
        momentX = buf.readDouble();
        momentZ = buf.readDouble();
        impulseX = buf.readDouble();
        impulseZ = buf.readDouble();
        carried = buf.readDouble();
        driftX = buf.readDouble();
        driftZ = buf.readDouble();
        tiltX = buf.readDouble();
        tiltZ = buf.readDouble();
        rateX = buf.readDouble();
        rateZ = buf.readDouble();
        down = buf.readVarInt();
    }

    /** 0 steady .. {@link #FALL} floored. */
    double carried() {
        return carried;
    }

    boolean down() {
        return down > 0;
    }

    boolean steady() {
        return down == 0 && carried < 0.01 && Math.hypot(driftX, driftZ) < 1.0e-3 && Math.hypot(tiltX, tiltZ) < 1.0e-3
                && Math.hypot(rateX, rateZ) < 1.0e-3;
    }
}

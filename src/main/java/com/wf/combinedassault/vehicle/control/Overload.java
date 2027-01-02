package com.wf.combinedassault.vehicle.control;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import com.wf.wflib.core.api.Turn;

public final class Overload {

    public static final int FAINT_TICKS = 60;

    public float currentG = 1;
    public float stamina = 100;
    public boolean lostControl;
    public int endureTick;
    public int unconsciousnessTick;
    /** Null: not flying a tick ago. */
    @Nullable
    private Vec3 lastVelocity;

    public void crossed(Turn turn) {
        lastVelocity = lastVelocity == null ? null : turn.direction(lastVelocity);
    }

    public void reset() {
        stamina = 100;
        lostControl = false;
        endureTick = 0;
        unconsciousnessTick = 0;
        currentG = 1;
        lastVelocity = null;
    }

    /** {@code velocity} blocks/tick, null => not flying; {@code up} the hull's up axis. */
    public void tick(double capacityMultiplier, double gravity, @Nullable Vec3 velocity, Vec3 up) {
        if (stamina != 100) {
            stamina += stamina < 100 ? 1 : -1;
        }
        if (lostControl && unconsciousnessTick > 0 && --unconsciousnessTick <= 0) {
            lostControl = false;
        }
        if (velocity == null) {
            endureTick = 0;
            currentG = 1;
            lastVelocity = null;
            return;
        }
        Vec3 apparent = velocity.subtract(lastVelocity == null ? velocity : lastVelocity).scale(400).subtract(new Vec3(0, -gravity, 0));
        currentG = (float) (apparent.dot(up.normalize()) / gravity);
        if (!lostControl) {
            if (currentG >= 2 || currentG <= -1) {
                endureTick += 1;
            } else if (endureTick > 0) {
                endureTick -= 1;
            }
            float positiveLimit = (float) (100 - 100 * capacityMultiplier);
            float negativeLimit = (float) (100 + 60 * capacityMultiplier);
            stamina = Mth.clamp(stamina - (currentG - 1) * 0.8f, positiveLimit, negativeLimit);
            if (stamina <= positiveLimit || stamina >= negativeLimit) {
                lostControl = true;
                unconsciousnessTick = FAINT_TICKS;
            }
        }
        lastVelocity = velocity;
    }
}

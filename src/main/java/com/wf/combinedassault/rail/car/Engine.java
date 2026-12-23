package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.rail.map.Supply;

import javax.annotation.Nullable;

/** What the railway needs to run a car's engine without its entity. {@code burn}: energy a tick at full power; {@code capacity} in the same units. */
public record Engine(float burn, float capacity, int fePerUnit, @Nullable Supply collector) {

    private static final float IDLE = 0.05F;

    /** Of its full burn at {@code throttle}. */
    public static float share(float throttle) {
        return IDLE + (1 - IDLE) * throttle;
    }
}

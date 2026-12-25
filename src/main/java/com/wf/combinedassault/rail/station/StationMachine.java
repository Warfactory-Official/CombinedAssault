package com.wf.combinedassault.rail.station;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Block entity drawn as one model over the track. */
public interface StationMachine {

    /** Foot of the machine, middle of the track. */
    Vec3 middle();

    /** From the track to the side with the lift or the bin. */
    Direction lift();

    /** Draw the model. */
    default boolean assembled() {
        return true;
    }
}

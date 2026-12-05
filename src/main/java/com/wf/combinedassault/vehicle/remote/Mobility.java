package com.wf.combinedassault.vehicle.remote;

/** How a vehicle class moves, for autonomy; the controls it takes decide the rest. */
public enum Mobility {
    /** Fixed in place: no movement task can be flown. */
    NONE,
    /** Steer and throttle by keys on a surface. */
    SURFACE,
    /** Heading, pitch and throttle. */
    FIXED_WING,
    /** Takes a velocity setpoint directly. */
    ROTARY
}

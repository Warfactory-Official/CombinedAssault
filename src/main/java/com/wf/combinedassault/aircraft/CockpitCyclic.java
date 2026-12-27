package com.wf.combinedassault.aircraft;

/** Helicopter cockpit mouse: stick = turn rate, eased in and out. Feel after Superb Warfare {@code HelicopterDynamics}. */
final class CockpitCyclic {

    /** Ticks the disc lags the stick at {@link #NIMBLE}. */
    private static final float PITCH_LAG = 1.8f;
    private static final float YAW_LAG = 2.2f;
    /** Rotation acceleration (deg/tick^2, pack) of the lightest hull; others lag by the root of the ratio. */
    private static final float NIMBLE = 1.5f;
    /** Share of the rate error closed per tick. */
    private static final float GRIP = 0.27f;
    private static final float DEAD_ROTOR_GRIP = 0.3f;
    /** Pitch (deg) where the stick starts to give way outward, and where it is spent. */
    private static final float PITCH_HEAVY = 30;
    private static final float PITCH_SPENT = 75;
    private static final float ROLL_GAIN = 0.12f;

    /** Disc command, deg/tick. */
    float pitch;
    float yaw;

    float pitch(float rate, float stick, float hullPitch, float max, float acceleration, float authority) {
        float outward = stick * hullPitch <= 0 ? 1
                : Math.clamp((PITCH_SPENT - Math.abs(hullPitch)) / (PITCH_SPENT - PITCH_HEAVY), 0, 1);
        pitch += (stick * outward * max * authority - pitch) * follow(PITCH_LAG, acceleration);
        return grip(rate, pitch, authority);
    }

    float yaw(float rate, float stick, float max, float acceleration, float authority) {
        yaw += (stick * max * authority - yaw) * follow(YAW_LAG, acceleration);
        return grip(rate, yaw, authority);
    }

    float roll(float rate, float error, float max, float authority) {
        return grip(rate, Math.clamp(error * ROLL_GAIN, -max, max) * authority, authority);
    }

    private static float follow(float lag, float acceleration) {
        return 1 - (float) Math.exp(-1 / (lag * Math.sqrt(NIMBLE / Math.max(acceleration, 0.05f))));
    }

    private static float grip(float rate, float command, float authority) {
        return rate + (command - rate) * GRIP * Math.max(authority, DEAD_ROTOR_GRIP);
    }
}

package com.wf.combinedassault.vehicle.control;

import net.minecraft.util.Mth;

public final class CockpitInput {

    private static final float STICK_GAIN = 0.01F;
    private static final float STICK_RECENTRE = 0.8F;
    /** Mouse degrees (camera scale) for full wheel lock. */
    private static final float WHEEL_FULL_LOCK = 60F;
    private static final float WHEEL_FADE_IN = 0.35F;
    private static final float WHEEL_FADE_OUT = 0.08F;
    private static final float HELI_PITCH = 30;
    private static final float HELI_HEADING_LEAD = 60;
    private static final float MOUSE_DEGREES = 0.15F;

    /** Fixed-wing stick, -1..1; recentres per tick. */
    public float stickX;
    public float stickY;
    /** Helicopter attitude command, degrees. */
    public float heliPitch;
    public float heliHeading;
    /** Wanted steering lock, -1..1 (+ right); A / D move it and it recentres on release. */
    public float wheel;
    public float wheelFade;
    public float wheelFadeO;
    private boolean wheelKeyed;
    private boolean wasPilot;

    /**
     * @param seated   driving a wheeled vehicle
     * @param steering wheel is the mouse/keys target (cockpit driver)
     * @param lock     hull steering lock 0..1
     * @param step     lock fraction per tick of key input
     */
    public void tickWheel(boolean left, boolean right, boolean seated, boolean steering, float lock, float step) {
        wheelFadeO = wheelFade;
        if (!seated || !steering) {
            wheel = 0;
            wheelKeyed = false;
        } else if (left != right) {
            wheel = Mth.clamp(wheel + (right ? step : -step), -1, 1);
            wheelKeyed = true;
        } else if (wheelKeyed) {
            wheel = wheel < 0 ? Math.min(wheel + step, 0) : Math.max(wheel - step, 0);
            wheelKeyed = wheel != 0;
        }
        float target = seated && lock > 0.02F ? 1 : 0;
        wheelFade += (target - wheelFade) * (target > wheelFade ? WHEEL_FADE_IN : WHEEL_FADE_OUT);
        if (target == 0 && wheelFade < 0.01F) {
            wheelFade = 0;
        }
    }

    public void wheelMouse(double yRot) {
        wheel = Mth.clamp(wheel + (float) yRot * MOUSE_DEGREES / WHEEL_FULL_LOCK, -1, 1);
        wheelKeyed = false;
    }

    public void stickMouse(double yRot, double xRot) {
        stickX = Mth.clamp(stickX + (float) yRot * STICK_GAIN, -1, 1);
        stickY = Mth.clamp(stickY + (float) xRot * STICK_GAIN, -1, 1);
    }

    public void heliMouse(double yRot, double xRot, float hullYRot) {
        heliPitch = Mth.clamp(heliPitch + (float) xRot * MOUSE_DEGREES, -HELI_PITCH, HELI_PITCH);
        heliHeading = hullYRot + Mth.clamp(Mth.wrapDegrees(heliHeading + (float) yRot * MOUSE_DEGREES - hullYRot),
                -HELI_HEADING_LEAD, HELI_HEADING_LEAD);
    }

    /** Taking the cockpit seeds the commands from the airframe. */
    public void tickPilot(boolean pilot, float hullXRot, float hullYRot) {
        if (pilot && !wasPilot) {
            stickX = 0;
            stickY = 0;
            heliPitch = hullXRot;
            heliHeading = hullYRot;
        }
        wasPilot = pilot;
        stickX *= STICK_RECENTRE;
        stickY *= STICK_RECENTRE;
    }
}

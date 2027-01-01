package com.wf.combinedassault.vehicle.control;

import org.joml.Vector3f;

/** Third-person camera: mouse turns show in the frame they are made; turns made by ticks, distance and anchor are eased. */
public final class ChaseCamera {
    private static final float MIN_SCALE = 0.5F;
    private static final float MAX_SCALE = 2.5F;
    private static final float SCALE_STEP = 1.15F;
    /** 1/s. */
    private static final double EASE = 10;
    /** Longer without a frame => cut, s. */
    private static final double CUT = 0.25;
    /** Float noise of summed mouse turns, deg. */
    private static final float NOISE = 0.01F;

    /** Free space behind the anchor, at most {@code wanted}. */
    @FunctionalInterface
    public interface Clip {
        float limit(float wanted);
    }

    private float scale = 1;
    private float distance;
    private long distanceAt;
    private boolean placed;
    private final Vector3f anchor = new Vector3f();
    private long anchorAt;
    private boolean anchored;

    private boolean looking;
    private int tick;
    private float seenYaw;
    private float seenPitch;
    private float easeYaw;
    private float easePitch;
    private float yaw;
    private float pitch;

    /** Next frame cuts instead of easing; the wheel's distance stays. */
    public void release() {
        looking = false;
        placed = false;
        anchored = false;
    }

    /** Wheel notch: {@code +1} farther, {@code -1} closer. */
    public void zoom(int notches) {
        scale = Math.clamp(scale * (float) Math.pow(SCALE_STEP, notches), MIN_SCALE, MAX_SCALE);
    }

    public void mouseTurned(float yaw, float pitch) {
        seenYaw += yaw;
        seenPitch += pitch;
    }

    /** Per frame, before {@link #yaw()} / {@link #pitch()}; {@code tick} = any counter that moves once per client tick. */
    public void look(float playerYaw, float playerPitch, int tick, float partialTick) {
        float turnYaw = wrap(playerYaw - seenYaw);
        float turnPitch = playerPitch - seenPitch;
        if (!looking) {
            looking = true;
            easeYaw = 0;
            easePitch = 0;
        } else if (tick != this.tick) {
            easeYaw = turnYaw;
            easePitch = turnPitch;
        } else if (Math.abs(turnYaw) > NOISE || Math.abs(turnPitch) > NOISE) {
            easeYaw = 0;
            easePitch = 0;
        }
        this.tick = tick;
        seenYaw = playerYaw;
        seenPitch = playerPitch;
        yaw = playerYaw - easeYaw * (1 - partialTick);
        pitch = playerPitch - easePitch * (1 - partialTick);
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    /** In at once for a wall, out eased. */
    public float distance(float base, Clip clip, long nanos) {
        float wanted = base * scale;
        double dt = (nanos - distanceAt) * 1e-9;
        distance = placed && dt < CUT ? distance + (wanted - distance) * ease(dt) : wanted;
        distance = Math.min(distance, clip.limit(distance));
        distanceAt = nanos;
        placed = true;
        return distance;
    }

    /** Anchor offset, hull frame. */
    public Vector3f anchor(Vector3f wanted, long nanos) {
        double dt = (nanos - anchorAt) * 1e-9;
        anchor.lerp(wanted, anchored && dt < CUT ? ease(dt) : 1);
        anchorAt = nanos;
        anchored = true;
        return anchor;
    }

    private static float ease(double dt) {
        return (float) -Math.expm1(-EASE * dt);
    }

    private static float wrap(float degrees) {
        return (float) Math.IEEEremainder(degrees, 360);
    }
}

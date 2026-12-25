package com.wf.combinedassault.vehicle.hands;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Two hands on one steering wheel: each rides the rim within its own half and grips anew, one hand at a time, before
 * the arms would cross. Wheel-local frame, rad about the axle (learned from the first turn). Hand 0 right, 1 left.
 */
public final class WheelGrip {
    /** Off level on the hand's own side: grips anew / slides on the rim. */
    static final float RANGE = (float) Math.toRadians(70), LIMIT = (float) Math.toRadians(80);
    /** New grip: this far past level, against the turn. */
    private static final float LEAD = (float) Math.toRadians(30);
    static final float REGRIP_S = 0.22f;
    /**
     * Wheel still this long: hand back to its contact as turned (bar, yoke: nothing to hold elsewhere); contact out of
     * {@link #RANGE} and hand > {@link #STRAY} off level => level.
     */
    static final float SETTLE_S = 0.5f;
    private static final float STRAY = (float) Math.toRadians(35);
    /** Rad/s. */
    private static final float STILL = (float) Math.toRadians(5);
    /** Hand off the rim mid-regrip, m. */
    private static final float LIFT = 0.05f;
    private static final float SEEN = (float) Math.toRadians(3);

    private final Vector3f axis = new Vector3f();
    private final Vector3f side = new Vector3f();
    private final Vector3f scratch = new Vector3f();
    private final Quaternionf turn = new Quaternionf();
    private final float[] rest = new float[2];
    private final float[] at = new float[2];
    private final float[] from = new float[2];
    private final float[] to = new float[2];
    /** Regrip progress, < 0 = holding. */
    private final float[] move = {-1, -1};
    private boolean updated;
    private boolean seen;
    private boolean wheel;
    private float angle;
    private float still;

    /** @param turned wheel off its rest pose; {@code right} / {@code left} = rest contacts from the wheel's pivot */
    public void update(Quaternionfc turned, Vector3fc right, Vector3fc left, float dt) {
        if (!seen) {
            learn(turned, right, left);
        }
        updated = true;
        if (!wheel) {
            return;
        }
        float now = angle(turned);
        float step = wrap(now - angle);
        angle = now;
        if (step != 0 && Math.abs(step) >= STILL * dt) {
            still = 0;
        } else {
            still += dt;
        }
        for (int h = 0; h < 2; h++) {
            if (move[h] >= 0) {
                move[h] = Math.min(1, move[h] + dt / REGRIP_S);
                at[h] = Mth.lerp(move[h] * move[h] * (3 - 2 * move[h]), from[h], to[h]);
                if (move[h] == 1) {
                    move[h] = -1;
                }
                continue;
            }
            at[h] = Mth.clamp(at[h] + step, -LIMIT, LIMIT);
            if (move[1 - h] >= 0) {
                continue;
            }
            if (Math.abs(at[h]) > RANGE) {
                regrip(h, -Math.signum(at[h]) * LEAD);
            } else if (still > SETTLE_S) {
                float contact = rest[h] + angle;
                boolean near = Math.abs(contact) <= RANGE;
                if (near ? Math.abs(at[h] - contact) > SEEN : Math.abs(at[h] - rest[h]) > STRAY) {
                    regrip(h, near ? contact : rest[h]);
                }
            }
        }
    }

    /** {@code grip} (rest contact of {@code hand}) -> its contact on the wheel as turned, both wheel-local. */
    public Vector3f place(int hand, Vector3f grip) {
        return wheel ? grip.rotate(turn.rotationAxis(at[hand] - rest[hand] - angle, axis)) : grip;
    }

    /** Towards the rider, m. */
    public float lift(int hand) {
        return move[hand] < 0 ? 0 : LIFT * Mth.sin(Mth.PI * move[hand]);
    }

    private void regrip(int h, float target) {
        from[h] = at[h];
        to[h] = target;
        move[h] = 0;
    }

    /** Grips on one side of the axle (tiller, spade grips) => no wheel. */
    private void learn(Quaternionfc turned, Vector3fc right, Vector3fc left) {
        axis.set(turned.x(), turned.y(), turned.z());
        float sine = axis.length();
        if (2 * Math.asin(Math.min(1, sine)) < SEEN) {
            return;
        }
        seen = true;
        axis.div(sine);
        side.set(right).sub(left);
        side.fma(-axis.dot(side), axis);
        scratch.set(right).add(left);
        scratch.fma(-axis.dot(scratch), axis);
        if (scratch.length() >= side.length()) {
            return;
        }
        wheel = true;
        rest[0] = at[0] = side.angleSigned(right.x(), right.y(), right.z(), axis.x, axis.y, axis.z);
        side.negate();
        rest[1] = at[1] = side.angleSigned(left.x(), left.y(), left.z(), axis.x, axis.y, axis.z);
        angle = updated ? 0 : angle(turned);
    }

    private float angle(Quaternionfc q) {
        return wrap(2 * (float) Math.atan2(axis.dot(q.x(), q.y(), q.z()), q.w()));
    }

    private static float wrap(float a) {
        return a - Mth.TWO_PI * Math.round(a / Mth.TWO_PI);
    }
}

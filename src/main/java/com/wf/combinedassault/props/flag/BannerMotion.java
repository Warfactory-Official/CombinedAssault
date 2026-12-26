package com.wf.combinedassault.props.flag;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Cloth hung by its top edge: damped pendulum, columns of {@link ClothMotion#COLUMNS}. Frame: +Y up, +Z out of the picture. Client only. */
public final class BannerMotion {
    /** Blocks per tick -> share of gravity. */
    private static final float DRAG = 1.5f;
    private static final float SPRING = 0.12f;
    private static final float DAMPING = 0.85f;
    private static final float MAX_PITCH = 1.55f;
    private static final float MAX_ROLL = 0.45f;

    private float pitch;
    private float pitchO;
    private float pitchSpeed;
    private float roll;
    private float rollO;
    private float rollSpeed;
    private float flutter;
    private float phase;
    private float phaseO;
    private final Quaternionf turn = new Quaternionf();

    /**
     * @param down world down, banner frame
     * @param wind apparent, banner frame, blocks per tick
     * @param room free height below the top edge / cloth height, <= 1; less => trails backwards over the ground
     */
    public void tick(Vector3f down, Vector3f wind, float room) {
        pitchO = pitch;
        rollO = roll;
        phaseO = phase;
        Vector3f pull = new Vector3f(wind).mul(DRAG).add(down);
        float lift = Math.max(-pull.y, 0.05f);
        float wanted = Mth.clamp((float) Math.atan2(-pull.z, lift), -MAX_PITCH, MAX_PITCH);
        float folded = Math.min((float) Math.acos(Mth.clamp(room, 0, 1)), MAX_PITCH);
        pitchSpeed = (pitchSpeed + (wanted - pitch) * SPRING) * DAMPING;
        pitch += pitchSpeed;
        if (Math.abs(pitch) < folded) {
            pitch = folded;
            pitchSpeed = 0;
        }
        rollSpeed = (rollSpeed + (Mth.clamp((float) Math.atan2(pull.x, lift), -MAX_ROLL, MAX_ROLL) - roll) * SPRING) * DAMPING;
        roll += rollSpeed;
        float speed = wind.length();
        flutter += ((room < 1 ? 0 : 0.03f + 0.15f * speed / (speed + 0.3f)) - flutter) * 0.2f;
        phase += 0.12f + 0.8f * speed;
    }

    public float pitch() {
        return pitch;
    }

    /** As {@link ClothMotion#write}; top edge centred on the origin. */
    public void write(float partialTick, float width, float height, float[] state, int first, int stride) {
        float p = Mth.lerp(partialTick, pitchO, pitch);
        float r = Mth.lerp(partialTick, rollO, roll);
        float f = Mth.lerp(partialTick, phaseO, phase);
        for (int i = 0; i < ClothMotion.COLUMNS; i++) {
            float s = i / (float) (ClothMotion.COLUMNS - 1);
            turn.rotationZ(r).rotateX(p + flutter * Mth.sin(5 * s - f));
            int at = (first + i) * stride;
            state[at] = (s - 0.5f) * width;
            state[at + 1] = 0;
            state[at + 2] = 0;
            state[at + 3] = turn.x;
            state[at + 4] = turn.y;
            state[at + 5] = turn.z;
            state[at + 6] = turn.w;
            state[at + 7] = 1;
            state[at + 8] = height;
            state[at + 9] = 1;
        }
    }
}

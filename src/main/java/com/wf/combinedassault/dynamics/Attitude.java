package com.wf.combinedassault.dynamics;

import net.minecraft.util.Mth;
import org.joml.Math;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The vehicle entity's rotation convention: R = Ry(-yaw) Rx(pitch) Rz(roll), degrees. */
public final class Attitude {

    private Attitude() {
    }

    public static Quaternionf compose(float yaw, float pitch, float roll) {
        return compose(yaw, pitch, roll, new Quaternionf());
    }

    public static Quaternionf compose(float yaw, float pitch, float roll, Quaternionf dest) {
        return dest.identity().rotateY(Math.toRadians(-yaw)).rotateX(Math.toRadians(pitch)).rotateZ(Math.toRadians(roll));
    }

    /**
     * Euler angles (x = pitch, y = yaw, z = roll, degrees) of {@code rotation}: the YXZ branch (p, y, r) or its twin
     * (180-p, y+180, r+180), whichever is nearer the hint (a fixed branch jumps 180 in yaw and roll as pitch crosses
     * 90); yaw unwrapped next to the hint's. {@code lockRoll} => roll 0, no twin.
     * @return false when not finite
     */
    public static boolean decompose(Quaternionf rotation, float hintPitch, float hintYaw, float hintRoll,
                                    boolean lockRoll, Vector3f dest) {
        rotation.getEulerAnglesYXZ(dest);
        if (!Float.isFinite(dest.x) || !Float.isFinite(dest.y) || !Float.isFinite(dest.z)) {
            return false;
        }
        float x = (float) Math.toDegrees(dest.x);
        float y = -(float) Math.toDegrees(dest.y);
        float z = (float) Math.toDegrees(dest.z);
        if (lockRoll) {
            dest.set(x, hintYaw + Mth.wrapDegrees(y - hintYaw), 0);
            return true;
        }
        float fx = Mth.wrapDegrees(180 - x), fy = y + 180, fz = Mth.wrapDegrees(z + 180);
        float direct = Math.abs(Mth.wrapDegrees(x - hintPitch)) + Math.abs(Mth.wrapDegrees(y - hintYaw)) + Math.abs(Mth.wrapDegrees(z - hintRoll));
        float flipped = Math.abs(Mth.wrapDegrees(fx - hintPitch)) + Math.abs(Mth.wrapDegrees(fy - hintYaw)) + Math.abs(Mth.wrapDegrees(fz - hintRoll));
        if (flipped < direct) {
            x = fx;
            y = fy;
            z = fz;
        }
        dest.set(x, hintYaw + Mth.wrapDegrees(y - hintYaw), z);
        return true;
    }

    /** {@link #compose} memoised on its inputs. */
    public static final class Cache {
        private final Quaternionf value = new Quaternionf();
        private float yaw = Float.NaN;
        private float pitch = Float.NaN;
        private float roll = Float.NaN;

        /** Shared; read-only until the angles change. */
        public Quaternionf of(float yaw, float pitch, float roll) {
            if (yaw != this.yaw || pitch != this.pitch || roll != this.roll) {
                compose(yaw, pitch, roll, value);
                this.yaw = yaw;
                this.pitch = pitch;
                this.roll = roll;
            }
            return value;
        }

        public void invalidate() {
            yaw = Float.NaN;
            pitch = Float.NaN;
            roll = Float.NaN;
        }
    }
}

package com.wf.combinedassault.vehicle.entity;

import com.wf.combinedassault.dynamics.Attitude;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Pure tick-to-frame interpolation of a vehicle's position and YXZ attitude (degrees). */
public final class VehiclePose {

    private VehiclePose() {
    }

    public static float angle(float previous, float current, float partialTick) {
        return partialTick == 1.0F ? current : Mth.lerp(partialTick, previous, current);
    }

    /** Previous yaw unwrapped to within 180 of the current one, so a 359 -> 1 turn lerps through 0. */
    public static float yaw(float previous, float current, float partialTick) {
        float delta = current - previous;
        if (Math.abs(delta) > 180) {
            previous += Math.signum(delta) * 360;
        }
        return angle(previous, current, partialTick);
    }

    public static Quaternionf rotation(float yaw, float pitch, float roll) {
        return Attitude.compose(yaw, pitch, roll);
    }

    public static Quaternionf rotation(float previousYaw, float previousPitch, float previousRoll,
                                       float yaw, float pitch, float roll, float partialTick) {
        Quaternionf current = rotation(yaw, pitch, roll);
        return partialTick == 1.0F ? current : rotation(previousYaw, previousPitch, previousRoll).slerp(current, partialTick);
    }

    public static Vec3 position(Vec3 previous, Vec3 current, float partialTick) {
        return partialTick == 1.0F ? current : new Vec3(Mth.lerp(partialTick, previous.x, current.x),
                Mth.lerp(partialTick, previous.y, current.y), Mth.lerp(partialTick, previous.z, current.z));
    }
}

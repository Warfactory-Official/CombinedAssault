package com.wf.combinedassault.vehicle.entity;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VehiclePoseTest {

    @Test
    void fullPartialTickIsTheCurrentValue() {
        assertEquals(30, VehiclePose.angle(10, 30, 1.0F));
        assertEquals(30, VehiclePose.yaw(10, 30, 1.0F));
    }

    @Test
    void yawLerpsThroughZeroAcrossTheWrap() {
        assertEquals(0, VehiclePose.yaw(350, 10, 0.5F), 1e-4);
        assertEquals(0, net.minecraft.util.Mth.wrapDegrees(VehiclePose.yaw(10, 350, 0.5F)), 1e-4);
    }

    @Test
    void readingYawNeverChangesTheInputs() {
        float previous = 350;
        VehiclePose.yaw(previous, 10, 0.3F);
        assertEquals(350, previous);
    }

    @Test
    void rotationInterpolatesHalfwayAndEndsAtCurrent() {
        Quaternionf half = VehiclePose.rotation(0, 0, 0, 90, 0, 0, 0.5F);
        Vector3f forward = half.transform(new Vector3f(0, 0, 1));
        Vector3f expected = VehiclePose.rotation(45, 0, 0).transform(new Vector3f(0, 0, 1));
        assertEquals(expected.x, forward.x, 1e-5);
        assertEquals(expected.z, forward.z, 1e-5);
        assertTrue(VehiclePose.rotation(0, 0, 0, 90, 20, 5, 1.0F).equals(VehiclePose.rotation(90, 20, 5), 1e-6F));
    }

    @Test
    void positionLerps() {
        Vec3 p = VehiclePose.position(new Vec3(0, 0, 0), new Vec3(2, 4, 6), 0.5F);
        assertEquals(new Vec3(1, 2, 3), p);
    }
}

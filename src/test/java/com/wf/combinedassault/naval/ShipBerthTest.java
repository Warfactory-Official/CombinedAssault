package com.wf.combinedassault.naval;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShipBerthTest {

    /** As {@code AbstractVehicle}s are drawn: about the centre offset. */
    private static Vec3 drawn(ShipBerth berth, Vec3 local, Vec3 centre) {
        return berth.origin().add(centre).add(local.subtract(centre).yRot((float) Math.toRadians(-berth.yaw())));
    }

    @Test
    void sternLiesOffTheQuayWhicheverWayItFaces() {
        AABB flat = new AABB(-4, 0, -30, 6, 0, 50);
        Vec3 centre = new Vec3(0.5, 2, 7), quay = new Vec3(100.5, 0, -20.5);
        for (float yaw = 0; yaw < 360; yaw += 90) {
            ShipBerth berth = ShipBerth.at(null, flat, centre, 1.5, 3, quay, yaw, 62);
            Vec3 stern = drawn(berth, new Vec3(1, 1.5, -30), centre), bow = drawn(berth, new Vec3(1, 1.5, 50), centre);
            Vec3 ahead = new Vec3(0, 0, 1).yRot((float) Math.toRadians(-yaw));
            double off = 2 + ShipBerth.apron(80);
            assertEquals(0, stern.distanceTo(new Vec3(quay.x, 62, quay.z).add(ahead.scale(off))), 1e-3, "stern at " + yaw);
            assertEquals(0, bow.distanceTo(new Vec3(quay.x, 62, quay.z).add(ahead.scale(off + 80))), 1e-3, "bow at " + yaw);
            assertEquals(59, berth.hull().minY, 1e-6);
            assertEquals(80, Math.max(berth.hull().getXsize(), berth.hull().getZsize()), 1e-3);
        }
    }
}

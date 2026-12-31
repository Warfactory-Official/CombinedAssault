package com.wf.combinedassault.indirect;

import com.wf.combinedassault.vehicle.control.ControlUnit;
import com.wf.wflib.core.api.Turn;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayingOverAnEdgeTest {

    private static final Turn EDGE = new Turn(0, -1, 1, 0, 41_088, -700);

    @Test
    void aLaidGunStaysOnItsTarget() {
        RoundSpec shell = new RoundSpec(20, 0.01, 0.05, 1200);
        Vec3 gun = new Vec3(120, 70, -40);
        Vec3 target = new Vec3(520, 74, 260);
        GunLaying laying = new GunLaying();
        assertTrue(laying.solveTo(shell, gun, target));
        double elevation = laying.elevation();
        laying.crossed(EDGE);
        double azimuth = laying.azimuth();
        assertTrue(laying.solveTo(shell, EDGE.point(gun), EDGE.point(target)));
        assertEquals(elevation, laying.elevation(), 1e-6);
        assertEquals(0, Mth.wrapDegrees(azimuth - laying.azimuth()), 1e-4);
        assertEquals(0, laying.target().distanceTo(EDGE.point(target)), 1e-9);
    }

    /** Read before the edge, applied after it, or the other way round. */
    @Test
    void anInputOnItsWayOverAnEdgeKeepsItsHeading() {
        for (int read = 0; read < 4; read++) {
            for (int now = 0; now < 4; now++) {
                ControlUnit input = new ControlUnit();
                input.quarter = (byte) read;
                input.yRot = 30 + 90 * read;
                input.face(now);
                assertEquals(0, Mth.wrapDegrees(input.yRot - 30 - 90 * now), 1e-4);
                float once = input.yRot;
                input.face(now);
                assertEquals(once, input.yRot);
            }
        }
    }
}

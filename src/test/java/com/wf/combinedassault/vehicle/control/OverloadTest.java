package com.wf.combinedassault.vehicle.control;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OverloadTest {

    private static final double G = 0.0245 * 400;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    @Test
    void groundedHoldsOneG() {
        Overload o = new Overload();
        o.tick(1, G, null, UP);
        assertEquals(1, o.currentG, 1e-6);
        assertEquals(0, o.endureTick);
    }

    @Test
    void aSeatInAMovingVehicleIsNoJolt() {
        Overload o = new Overload();
        o.tick(1, G, null, UP);
        o.tick(1, G, new Vec3(0, 5, 0), UP);
        assertEquals(1, o.currentG, 1e-6);
    }

    @Test
    void sustainedPullFaintsAndRecovers() {
        Overload o = new Overload();
        o.tick(1, G, new Vec3(0, 0, 0), UP);
        double v = 0;
        int ticks = 0;
        while (!o.lostControl && ticks++ < 2000) {
            v += G * 4 / 400 / 400 * 400;
            o.tick(0.5, G, new Vec3(0, v, 0), UP);
        }
        assertTrue(o.lostControl, "never fainted");
        assertEquals(Overload.FAINT_TICKS, o.unconsciousnessTick);
        for (int i = 0; i < Overload.FAINT_TICKS; i++) {
            o.tick(0.5, G, null, UP);
        }
        assertFalse(o.lostControl);
    }

    @Test
    void resetRestoresFullStamina() {
        Overload o = new Overload();
        o.stamina = 3;
        o.lostControl = true;
        o.reset();
        assertEquals(100, o.stamina);
        assertFalse(o.lostControl);
    }
}

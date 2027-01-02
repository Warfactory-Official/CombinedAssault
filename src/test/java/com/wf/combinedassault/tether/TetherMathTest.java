package com.wf.combinedassault.tether;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TetherMathTest {

    private static void assertNear(Vec3 expected, Vec3 actual) {
        assertTrue(expected.distanceTo(actual) < 1.0e-9, actual.toString());
    }

    @Test
    void pullOnlyPastTheLength() {
        assertNear(Vec3.ZERO, TetherMath.pull(new Vec3(3, 4, 0), 5));
        assertNear(new Vec3(-3, -4, 0), TetherMath.pull(new Vec3(6, 8, 0), 5));
    }

    @Test
    void tautRopeTakesTheOutwardPartAndKeepsTheSwing() {
        Vec3 out = new Vec3(10, 0, 0);
        assertNear(new Vec3(0, 0.2, 0.1), TetherMath.hold(new Vec3(0.5, 0.2, 0.1), Vec3.ZERO, out));
        assertNear(new Vec3(-0.5, 0.2, 0), TetherMath.hold(new Vec3(-0.5, 0.2, 0), Vec3.ZERO, out));
    }

    @Test
    void outwardIsRelativeToTheShip() {
        Vec3 out = new Vec3(10, 0, 0);
        Vec3 ship = new Vec3(-0.4, 0, 0);
        assertNear(new Vec3(-0.4, 0.2, 0), TetherMath.hold(new Vec3(0, 0.2, 0), ship, out));
        assertNear(new Vec3(3, 0, 0), TetherMath.hold(new Vec3(3, 0, 0), new Vec3(3, 0, 0), out));
    }

    @Test
    void reelIsModestSlowsAndStops() {
        assertEquals(0.1, TetherMath.reelStep(20), 1.0e-9);
        assertTrue(TetherMath.reelStep(2) < TetherMath.reelStep(3));
        double length = TetherMath.reel(Double.NaN, 15);
        assertEquals(14.9, length, 1.0e-9);
        int ticks = 1;
        while (length > TetherMath.STOP) {
            length = TetherMath.reel(length, length);
            assertTrue(++ticks < 400);
        }
        assertEquals(TetherMath.STOP, length, 1.0e-9);
    }

    @Test
    void reelNeverPaysOutWhenTheFreeEndDrifts() {
        assertEquals(9.9, TetherMath.reel(10, 12), 1.0e-9);
        assertEquals(7.9, TetherMath.reel(10, 8), 1.0e-9);
    }
}

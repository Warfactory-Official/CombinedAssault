package com.wf.combinedassault.vehicle.control;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChaseCameraTest {
    private static final long FRAME = 10_000_000L;

    @Test
    void mouseTurnShowsInItsOwnFrame() {
        ChaseCamera c = new ChaseCamera();
        c.look(170, 0, 1, 0.2F);
        c.mouseTurned(20, 5);
        c.look(190, 5, 1, 0.4F);
        assertEquals(190, c.yaw(), 1e-4);
        assertEquals(5, c.pitch(), 1e-4);
    }

    @Test
    void tickTurnIsSpreadOverItsFrames() {
        ChaseCamera c = new ChaseCamera();
        c.look(179, 0, 1, 0.9F);
        c.look(-171, 0, 2, 0);
        assertEquals(-181, c.yaw(), 1e-4);
        c.mouseTurned(3, 0);
        c.look(-168, 0, 2, 0.5F);
        assertEquals(-173, c.yaw(), 1e-4);
        c.look(-168, 0, 3, 0);
        assertEquals(-168, c.yaw(), 1e-4);
    }

    @Test
    void viewSwitchCuts() {
        ChaseCamera c = new ChaseCamera();
        c.look(0, 0, 1, 0.5F);
        c.release();
        c.look(90, 10, 2, 0);
        assertEquals(90, c.yaw(), 1e-4);
        c.look(30, 0, 2, 0.5F);
        assertEquals(30, c.yaw(), 1e-4);
    }

    @Test
    void wallPullsInAtOnceAndLetsOutEased() {
        ChaseCamera c = new ChaseCamera();
        long t = 0;
        assertEquals(10, c.distance(10, d -> d, t), 1e-4);
        assertEquals(4, c.distance(10, d -> Math.min(d, 4), t += FRAME), 1e-4);
        float out = c.distance(10, d -> d, t += FRAME);
        assertTrue(out > 4 && out < 5, "jumped to " + out);
        for (int i = 0; i < 100; i++) {
            out = c.distance(10, d -> d, t += FRAME);
        }
        assertEquals(10, out, 0.01);
    }

    @Test
    void easingDoesNotDependOnFrameRate() {
        ChaseCamera fast = new ChaseCamera();
        ChaseCamera slow = new ChaseCamera();
        fast.distance(10, d -> d, 0);
        slow.distance(10, d -> d, 0);
        fast.zoom(3);
        slow.zoom(3);
        float a = 0;
        for (int i = 1; i <= 10; i++) {
            a = fast.distance(10, d -> d, i * FRAME);
        }
        assertEquals(a, slow.distance(10, d -> d, 10 * FRAME), 1e-3);
    }

    @Test
    void wheelStopsAtItsLimits() {
        ChaseCamera c = new ChaseCamera();
        c.zoom(100);
        assertEquals(25, c.distance(10, d -> d, 0), 1e-4);
        c.release();
        c.zoom(-100);
        assertEquals(5, c.distance(10, d -> d, 0), 1e-4);
    }

    @Test
    void anchorGlides() {
        ChaseCamera c = new ChaseCamera();
        c.anchor(new Vector3f(0, 3, 0), 0);
        float y = c.anchor(new Vector3f(0, 5, 0), FRAME).y;
        assertTrue(y > 3 && y < 3.5, "at " + y);
    }
}

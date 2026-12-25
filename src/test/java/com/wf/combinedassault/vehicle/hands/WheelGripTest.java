package com.wf.combinedassault.vehicle.hands;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WheelGripTest {
    private static final float DT = 1 / 60f;
    private static final Vector3f RIGHT = new Vector3f(-0.169f, 0, 0.0975f);
    private static final Vector3f LEFT = new Vector3f(0.169f, 0, 0.0975f);

    /** BMP-2 bar. */
    private static final Vector3f BAR_RIGHT = new Vector3f(-0.19f, 0.057f, 0.011f);
    private static final Vector3f BAR_LEFT = new Vector3f(0.19f, 0.057f, 0.011f);

    private static Quaternionf turned(float degrees) {
        return new Quaternionf().rotationY((float) Math.toRadians(degrees));
    }

    /** Contact in the frame the wheel turns in. */
    private static Vector3f hand(WheelGrip grip, int hand, float degrees) {
        return grip.place(hand, new Vector3f(hand == 0 ? RIGHT : LEFT)).rotate(turned(degrees));
    }

    @Test
    void handsNeverCrossLockToLock() {
        for (float rate : new float[]{60, 200, 500, 1200}) {
            WheelGrip grip = new WheelGrip();
            float degrees = 0;
            float way = 1;
            int regrips = 0;
            for (int i = 0; i < 3000; i++) {
                degrees += way * rate * DT;
                if (Math.abs(degrees) > 210) {
                    way = -Math.signum(degrees);
                }
                grip.update(turned(degrees), RIGHT, LEFT, DT);
                Vector3f right = hand(grip, 0, degrees);
                Vector3f left = hand(grip, 1, degrees);
                assertTrue(right.x < -0.03f && left.x > 0.03f, rate + " deg/s at " + degrees + ": " + right + left);
                assertEquals(RIGHT.length(), right.length(), 1e-4f);
                assertEquals(LEFT.length(), left.length(), 1e-4f);
                assertTrue(grip.lift(0) == 0 || grip.lift(1) == 0, "both hands off the wheel");
                regrips += grip.lift(0) > 0 || grip.lift(1) > 0 ? 1 : 0;
            }
            assertTrue(regrips > 0);
        }
    }

    @Test
    void smallTurnsKeepTheGrip() {
        WheelGrip grip = new WheelGrip();
        for (int i = 0; i < 600; i++) {
            float degrees = 30 * (float) Math.sin(i * DT * 3);
            grip.update(turned(degrees), RIGHT, LEFT, DT);
            assertTrue(hand(grip, 0, degrees).distance(new Vector3f(RIGHT).rotate(turned(degrees))) < 1e-3f);
            assertEquals(0, grip.lift(0) + grip.lift(1));
        }
    }

    @Test
    void handsReturnToRestOnAHeldWheel() {
        WheelGrip grip = new WheelGrip();
        for (float degrees = 0; degrees < 150; degrees += 3) {
            grip.update(turned(degrees), RIGHT, LEFT, DT);
        }
        for (int i = 0; i < 120; i++) {
            grip.update(turned(150), RIGHT, LEFT, DT);
        }
        assertTrue(hand(grip, 0, 150).distance(RIGHT) < 0.12f);
        assertTrue(hand(grip, 1, 150).distance(LEFT) < 0.12f);
    }

    @Test
    void heldBarKeepsTheHandsOnItsGrips() {
        for (float lock : new float[]{54, -54}) {
            WheelGrip grip = new WheelGrip();
            for (int i = 0; i < 300; i++) {
                float degrees = Math.clamp(i * 2, 0, 54) * Math.signum(lock);
                grip.update(turned(degrees), BAR_RIGHT, BAR_LEFT, DT);
                assertTrue(grip.place(0, new Vector3f(BAR_RIGHT)).distance(BAR_RIGHT) < 1e-3f);
                assertTrue(grip.place(1, new Vector3f(BAR_LEFT)).distance(BAR_LEFT) < 1e-3f);
                assertEquals(0, grip.lift(0) + grip.lift(1));
            }
        }
    }

    @Test
    void handsFindTheirContactsAgainAfterFullTurns() {
        WheelGrip grip = new WheelGrip();
        for (float degrees = 0; degrees < 300; degrees += 3) {
            grip.update(turned(degrees), RIGHT, LEFT, DT);
        }
        for (float degrees = 300; degrees > 0; degrees -= 3) {
            grip.update(turned(degrees), RIGHT, LEFT, DT);
        }
        for (int i = 0; i < 120; i++) {
            grip.update(turned(0), RIGHT, LEFT, DT);
        }
        assertTrue(hand(grip, 0, 0).distance(RIGHT) < 0.02f);
        assertTrue(hand(grip, 1, 0).distance(LEFT) < 0.02f);
    }

    @Test
    void gripsBehindThePivotStayOnTheirMount() {
        WheelGrip grip = new WheelGrip();
        Vector3f right = new Vector3f(-0.16f, 0.06f, -0.5f);
        Vector3f left = new Vector3f(0.16f, 0.06f, -0.5f);
        for (float degrees = 0; degrees < 170; degrees += 2) {
            grip.update(turned(degrees), right, left, DT);
            assertEquals(right, grip.place(0, new Vector3f(right)));
            assertEquals(left, grip.place(1, new Vector3f(left)));
        }
    }
}

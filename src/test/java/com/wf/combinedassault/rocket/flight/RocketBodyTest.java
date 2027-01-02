package com.wf.combinedassault.rocket.flight;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RocketBodyTest {

    private static final double DT = 0.05;
    private static final double G = 9.81;
    private static final double GIMBAL = Math.toRadians(5);
    private static final Vector3d STRAIGHT = new Vector3d();
    private static final Vector3d OUT = new Vector3d(1, 0, 0);

    /** Real masses and thrusts, rounded. */
    private static Stage core() {
        return new Stage("core", 6545, 90100, 27.8, 1.3, 792_000, 313, GIMBAL, 2);
    }

    private static Stage booster(double gimbal) {
        return new Stage("booster", 3784, 39160, 19.6, 1.1, 838_500, 325, gimbal, 1);
    }

    /** Core 0, boosters 1-4, third stage 5, payload 6. */
    private static RocketBody soyuz(double gimbal) {
        Stack s = new Stack(core());
        for (int k = 0; k < 4; k++) {
            double a = k * Math.PI / 2;
            Quaterniond lean = new Quaterniond().rotateY(-a).rotateZ(0.0597);
            s.join(booster(gimbal), 0, new Vector3d(2.45 * Math.cos(a), 0, 2.45 * Math.sin(a)), lean);
        }
        int third = s.join(new Stage("third", 2355, 25400, 6.7, 1.33, 298_000, 93, GIMBAL, 0), 0,
                new Vector3d(0, 27.8, 0), new Quaterniond());
        s.join(new Stage("payload", 10_000, 0, 11.4, 1.5, 0, 0, 0, 0), third, new Vector3d(0, 6.7, 0), new Quaterniond());
        for (int i = 0; i < 5; i++) {
            s.part(i).lit = true;
        }
        return new RocketBody(s);
    }

    private static double tilt(RocketBody b) {
        return Math.toDegrees(Math.acos(Math.min(1, b.rotation.transform(new Vector3d(0, 1, 0)).y)));
    }

    private static Vector3d spinMomentum(RocketBody b, Vector3d about) {
        Vector3d own = b.stack.inertia(new Matrix3d()).transform(b.rotation.transformInverse(b.spin, new Vector3d()));
        Vector3d arm = b.centre(new Vector3d()).sub(about);
        return b.rotation.transform(own).add(arm.cross(b.velocity, new Vector3d()).mul(b.stack.mass()));
    }

    @Test
    void brakingShedsSpeedAlongTheWayAndEndsAtRest() {
        RocketBody b = soyuz(GIMBAL);
        b.velocity.set(300, 1100, -200);
        Vector3d way = b.velocity.normalize(new Vector3d());
        double speed = b.velocity.length();
        b.brake(30, DT);
        assertEquals(speed - 1.5, b.velocity.length(), 1e-9);
        assertEquals(1, b.velocity.normalize(new Vector3d()).dot(way), 1e-12);
        for (int i = 0; i < 1000; i++) {
            b.brake(30, DT);
        }
        assertEquals(0, b.velocity.length());
        b.brake(30, DT);
        assertEquals(0, b.velocity.length());
    }

    @Test
    void wholeRocketWeighsItsPartsAndBalancesOnItsAxis() {
        Stack s = soyuz(GIMBAL).stack;
        assertEquals(306_176, s.mass(), 1);
        assertEquals(0, s.centre().x(), 1e-9);
        assertEquals(0, s.centre().z(), 1e-9);
        Matrix3d i = s.inertia(new Matrix3d());
        assertEquals(i.m00, i.m22, i.m00 * 1e-9);
        assertTrue(i.m11 < i.m00 / 10, "long and thin");
    }

    @Test
    void inertiaOfOneRodMatchesTheFormula() {
        Matrix3d i = new Stack(new Stage("rod", 12, 0, 10, 0.5, 0, 0, 0, 0)).inertia(new Matrix3d());
        assertEquals(12 * (0.25 / 2 + 100 / 12.0), i.m00, 1e-9);
        assertEquals(12 * 0.25, i.m11, 1e-9);
    }

    @Test
    void climbsStraightPastTheEdgeOfSpace() {
        RocketBody b = soyuz(GIMBAL);
        double t = 0;
        while (b.position.y < 1900 && t < 120) {
            b.step(1, STRAIGHT, 0, G, DT);
            t += DT;
        }
        assertTrue(t > 20 && t < 40, "seconds " + t);
        assertEquals(0, tilt(b), 1e-3);
        assertEquals(0, b.position.x, 1e-3);
    }

    @Test
    void fuelBurntIsMassLost() {
        RocketBody b = soyuz(GIMBAL);
        for (int i = 0; i < 200; i++) {
            b.step(1, STRAIGHT, 0, G, DT);
        }
        assertEquals(306_176 - 10 * (313 + 4 * 325), b.stack.mass(), 1e-3);
    }

    @Test
    void dryEngineStopsPushing() {
        RocketBody b = soyuz(GIMBAL);
        b.stack.part(1).fuel(0);
        assertEquals(792_000 + 3 * 838_500, b.stack.thrust(), 1e-6);
    }

    @Test
    void gimbalHoldsARocketWithAWeakBoosterAndOnlyAGimbalDoes() {
        RocketBody steered = soyuz(GIMBAL);
        RocketBody fixed = soyuz(0);
        fixed.stack.part(0).lit = false;
        steered.stack.part(1).health = 0.9;
        fixed.stack.part(1).health = 0.9;
        for (int i = 0; i < 200; i++) {
            steered.step(1, STRAIGHT, 0, G, DT);
            fixed.step(1, STRAIGHT, 0, G, DT);
        }
        assertTrue(tilt(steered) < 3, "steered " + tilt(steered));
        assertTrue(tilt(fixed) > 10, "fixed " + tilt(fixed));
        assertTrue(fixed.rotation.transform(new Vector3d(0, 1, 0)).x > 0, "falls toward the weak side");
    }

    @Test
    void turnsAtTheAskedRate() {
        for (Vector3d ask : new Vector3d[] {new Vector3d(0.05, 0, 0), new Vector3d(0, 0, -0.05), new Vector3d(0, 0.05, 0)}) {
            RocketBody b = soyuz(GIMBAL);
            for (int i = 0; i < 100; i++) {
                b.step(1, ask, 0, G, DT);
            }
            Vector3d own = b.rotation.transformInverse(b.spin, new Vector3d());
            assertEquals(0, own.distance(ask), 0.005, "asked " + ask + " got " + own);
        }
    }

    @Test
    void splittingKeepsMomentumAndPlaces() {
        RocketBody b = soyuz(GIMBAL);
        b.position.set(100, 900, -40);
        b.velocity.set(30, 210, -12);
        b.rotation.rotateXYZ(0.3, 1.1, -0.4);
        b.spin.set(0.2, -0.1, 0.35);
        Vector3d about = new Vector3d(90, 880, -50);
        Vector3d linear = new Vector3d(b.velocity).mul(b.stack.mass());
        Vector3d angular = spinMomentum(b, about);
        Vector3d tip = b.rotation.transform(new Vector3d(b.stack.part(5).place())).add(b.position);

        RocketBody off = b.split(5, 20_000, new Vector3d(0, 1, 0));

        assertEquals(5, b.stack.size());
        assertEquals(2, off.stack.size());
        assertEquals(0, off.stack.part(1).holder());
        assertEquals(0, tip.distance(off.position), 1e-9);
        Vector3d after = new Vector3d(b.velocity).mul(b.stack.mass()).fma(off.stack.mass(), off.velocity);
        assertEquals(0, after.distance(linear), linear.length() * 1e-9);
        assertEquals(0, spinMomentum(b, about).add(spinMomentum(off, about)).distance(angular), angular.length() * 1e-9);
    }

    @Test
    void droppedBoostersFallAwayOutwardAndTheRestFliesOn() {
        RocketBody b = soyuz(GIMBAL);
        for (int i = 0; i < 400; i++) {
            b.step(1, STRAIGHT, 0, G, DT);
        }
        for (int i = 4; i >= 1; i--) {
            Vector3d side = new Vector3d(b.stack.part(i).place()).normalize();
            RocketBody off = b.split(i, 8000, side);
            assertTrue(off.velocity.dot(side) > 0, "outward");
            off.stack.part(0).lit = false;
            for (int k = 0; k < 40; k++) {
                off.step(0, STRAIGHT, 0, G, DT);
            }
        }
        assertEquals(3, b.stack.size());
        assertEquals(1, b.stack.part(2).holder());
        assertEquals(0, tilt(b), 0.1);
        // One after another: each push meets a lighter rocket.
        assertEquals(0, Math.hypot(b.velocity.x, b.velocity.z), 0.1);
        double speed = b.velocity.y;
        for (int i = 0; i < 40; i++) {
            b.step(1, STRAIGHT, 0, 0, DT);
        }
        assertTrue(b.velocity.y > speed);
    }

    @Test
    void airSlowsAndSidewaysFlightLoadsTheHull() {
        RocketBody b = soyuz(GIMBAL);
        b.velocity.set(0, 300, 0);
        b.step(0, STRAIGHT, 1.2, 0, DT);
        assertTrue(b.velocity.y < 300);
        assertEquals(0, b.sideLoad(), 1e-6);
        b.rotation.rotateX(Math.toRadians(20));
        b.step(0, STRAIGHT, 1.2, 0, DT);
        assertTrue(b.sideLoad() > 1_000_000, "N " + b.sideLoad());
    }

    @Test
    void partZeroCannotBeLetGo() {
        assertThrows(IllegalArgumentException.class, () -> soyuz(0).split(0, 0, OUT));
    }
}

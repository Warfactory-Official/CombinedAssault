package com.wf.combinedassault.rail.geom;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class TrackFitTest {

    private static void assertNear(String msg, double expected, double actual, double tol) {
        assertTrue(Math.abs(expected - actual) <= tol,
                msg + ": expected " + expected + " got " + actual + " diff " + Math.abs(expected - actual));
    }

    private static void assertAngleNear(String msg, double expected, double actual, double tol) {
        double d = Math.IEEEremainder(expected - actual, 2 * Math.PI);
        assertNear(msg, 0, d, tol);
    }

    private static double[] targetPose(double x1, double y1, double z1, double h1,
                                       double angle, double a, double b, double y2) {
        double t1x = Math.cos(h1);
        double t1z = Math.sin(h1);
        double h2 = h1 + angle;
        double t2x = Math.cos(h2);
        double t2z = Math.sin(h2);
        return new double[] {
                x1 + a * t1x + b * t2x, y2, z1 + a * t1z + b * t2z, h2
        };
    }

    @Test
    void joinMeetsEndPoseForAnglesAndDirections() {
        double x1 = 12;
        double y1 = 5;
        double z1 = -7;
        double h1 = 0.4;
        double[] angles = {0.3, Math.PI / 4, Math.PI / 2, 2.0, -0.5, -1.2, -2.3};
        double[] grades1 = {0.0, 0.02, -0.04, 0.03, 0.0, 0.05, -0.02};
        double[] grades2 = {0.0, -0.01, 0.03, -0.02, 0.04, 0.0, 0.01};
        double minRadius = 30;
        double easement = 15;
        for (int i = 0; i < angles.length; i++) {
            double[] tf = targetPose(x1, y1, z1, h1, angles[i], 200, 180, y1 + 9);
            Optional<TrackPath> opt = TrackFit.join(x1, y1, z1, h1, grades1[i],
                    tf[0], tf[1], tf[2], tf[3], grades2[i], minRadius, easement);
            assertTrue(opt.isPresent(), "fit should exist for angle " + angles[i]);
            TrackPath path = opt.get();
            TrackSample s = new TrackSample();
            path.sample(0, s);
            assertNear("start x", x1, s.x, 1e-9);
            assertNear("start y", y1, s.y, 1e-9);
            assertNear("start z", z1, s.z, 1e-9);
            assertAngleNear("start heading", h1, s.heading, 1e-9);
            assertNear("start grade", grades1[i], s.grade, 1e-9);
            assertNear("start curvature", 0, s.curvature, 1e-9);

            path.sample(path.length(), s);
            assertNear("end x angle " + angles[i], tf[0], s.x, 1e-6);
            assertNear("end y angle " + angles[i], tf[1], s.y, 1e-6);
            assertNear("end z angle " + angles[i], tf[2], s.z, 1e-6);
            assertAngleNear("end heading", tf[3], s.heading, 1e-6);
            assertNear("end grade", grades2[i], s.grade, 1e-6);
            assertNear("end curvature", 0, s.curvature, 1e-9);
        }
    }

    @Test
    void joinUsesLargestRadiusSingleArc() {
        double x1 = 0;
        double z1 = 0;
        double h1 = 0;
        double tf[] = targetPose(x1, 0, z1, h1, Math.PI / 2, 100, 100, 0);
        Optional<TrackPath> opt = TrackFit.join(x1, 0, z1, h1, 0,
                tf[0], 0, tf[2], tf[3], 0, 10, 0);
        assertTrue(opt.isPresent());
        TrackPath path = opt.get();
        TrackSample s = new TrackSample();
        path.sample(0, s);
        // tangent length available is 100 = R * tan(45 deg), so R = 100 and curvature = 0.01.
        assertNear("curvature", 0.01, s.curvature, 1e-9);
        assertNear("length", 100 * Math.PI / 2, path.length(), 1e-6);
        path.sample(path.length(), s);
        assertNear("end x", tf[0], s.x, 1e-6);
        assertNear("end z", tf[2], s.z, 1e-6);
        assertAngleNear("end heading", tf[3], s.heading, 1e-6);
    }

    @Test
    void joinStraight() {
        double h = 0.7;
        double x2 = 20 + 150 * Math.cos(h);
        double z2 = -4 + 150 * Math.sin(h);
        Optional<TrackPath> opt = TrackFit.join(20, 3, -4, h, 0,
                x2, 3, z2, h, 0, 50, 20);
        assertTrue(opt.isPresent());
        TrackPath path = opt.get();
        assertNear("length", 150, path.length(), 1e-9);
        TrackSample s = new TrackSample();
        path.sample(path.length(), s);
        assertNear("end x", x2, s.x, 1e-6);
        assertNear("end z", z2, s.z, 1e-6);
        assertNear("end y", 3, s.y, 1e-6);
        assertAngleNear("end heading", h, s.heading, 1e-9);
        assertNear("end curvature", 0, s.curvature, 1e-9);
    }

    @Test
    void joinStraightWithHeightChange() {
        double h = -0.4;
        double x2 = 5 + 200 * Math.cos(h);
        double z2 = 2 + 200 * Math.sin(h);
        Optional<TrackPath> opt = TrackFit.join(5, 10, 2, h, 0.03,
                x2, 23, z2, h, -0.02, 50, 20);
        assertTrue(opt.isPresent());
        TrackPath path = opt.get();
        TrackSample s = new TrackSample();
        path.sample(0, s);
        assertNear("start grade", 0.03, s.grade, 1e-9);
        path.sample(path.length(), s);
        assertNear("end y", 23, s.y, 1e-6);
        assertNear("end grade", -0.02, s.grade, 1e-6);
        assertNear("end x", x2, s.x, 1e-6);
        assertNear("end z", z2, s.z, 1e-6);
    }

    @Test
    void joinHalfTurn() {
        Optional<TrackPath> opt = TrackFit.join(0, 2, 0, 0, 0,
                0, 2, 50, Math.PI, 0, 5, 0);
        assertTrue(opt.isPresent());
        TrackPath path = opt.get();
        TrackSample s = new TrackSample();
        path.sample(0, s);
        assertNear("curvature", 1.0 / 25, s.curvature, 1e-9);
        assertNear("length", Math.PI * 25, path.length(), 1e-6);
        path.sample(path.length(), s);
        assertNear("end x", 0, s.x, 1e-6);
        assertNear("end y", 2, s.y, 1e-6);
        assertNear("end z", 50, s.z, 1e-6);
        assertAngleNear("end heading", Math.PI, s.heading, 1e-6);
    }

    @Test
    void joinRefusesImpossibleGeometry() {
        // Parallel headings with lateral offset.
        assertTrue(TrackFit.join(0, 0, 0, 0, 0, 50, 0, 10, 0, 0, 20, 10).isEmpty());
        // Required radius would be 100 > available tangent length 10 at 60 degrees? need radius below min.
        double[] tf = targetPose(0, 0, 0, 0, Math.PI / 3, 10, 10, 0);
        assertTrue(TrackFit.join(0, 0, 0, 0, 0, tf[0], 0, tf[2], tf[3], 0, 100, 10).isEmpty());
        // Tangent intersection behind the start pose.
        double a = -20;
        double b = 40;
        double h2 = Math.PI / 2;
        double x2 = a * 1 + b * 0;
        double z2 = a * 0 + b * 1;
        assertTrue(TrackFit.join(0, 0, 0, 0, 0, x2, 0, z2, h2, 0, 5, 0).isEmpty());
        // Easement needs a larger radius than fits.
        double[] tf2 = targetPose(0, 0, 0, 0, 0.2, 100, 100, 0);
        assertTrue(TrackFit.join(0, 0, 0, 0, 0, tf2[0], 0, tf2[2], tf2[3], 0, 5, 100).isEmpty());
        // Same heading but backwards.
        assertTrue(TrackFit.join(0, 0, 0, 0, 0, -50, 0, 0, 0, 0, 20, 10).isEmpty());
    }

    @Test
    void invalidJoinArgumentsThrow() {
        assertThrows(IllegalArgumentException.class,
                () -> TrackFit.join(0, 0, 0, 0, 0, 10, 0, 0, 0, 0, 0, 5));
        assertThrows(IllegalArgumentException.class,
                () -> TrackFit.join(0, 0, 0, 0, 0, 10, 0, 0, 0, 0, 10, -1));
        assertThrows(IllegalArgumentException.class,
                () -> TrackFit.join(0, 0, 0, 0, 1.2, 10, 0, 0, 0, 0, 10, 5));
        assertThrows(IllegalArgumentException.class,
                () -> TrackFit.join(Double.NaN, 0, 0, 0, 0, 10, 0, 0, 0, 0, 10, 5));
    }

    @Test
    void joinHeightProfileContinuous() {
        double h1 = 0.1;
        double[] tf = targetPose(3, 4, 5, h1, 1.3, 150, 150, 20);
        Optional<TrackPath> opt = TrackFit.join(3, 4, 5, h1, 0.04,
                tf[0], tf[1], tf[2], tf[3], -0.03, 20, 12);
        assertTrue(opt.isPresent());
        TrackPath path = opt.get();
        TrackSample a = new TrackSample();
        TrackSample b = new TrackSample();
        TrackSample c = new TrackSample();
        double h = 1e-4;
        for (int i = 1; i < 100; i++) {
            double s = path.length() * i / 100.0;
            path.sample(s, c);
            path.sample(s - h, a);
            path.sample(s + h, b);
            double dy = (b.y - a.y) / (2 * h);
            assertNear("dy/ds", c.grade, dy, 1e-6);
        }
        path.sample(path.length(), b);
        assertNear("end y", 20, b.y, 1e-6);
    }

    @Test
    void joinToleratesHeadingRoundoff() {
        for (double noise : new double[] {1e-11, -1e-11, 5e-10, -5e-10}) {
            for (double turn : new double[] {0, Math.PI}) {
                double z2 = turn == 0 ? 0 : 200;
                TrackPath path = TrackFit.join(0, 0, 0, 0, 0, 300, 0, z2, turn + noise, 0, 20, 20).orElseThrow();
                TrackSample s = new TrackSample();
                path.sample(path.length(), s);
                assertNear("end x", 300, s.x, 1e-6);
                assertNear("end z", z2, s.z, 1e-6);
            }
        }
    }
}

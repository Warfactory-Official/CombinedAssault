package com.wf.combinedassault.rail.geom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TrackPathTest {

    private static double dsGrade(double horizontalGrade) {
        return horizontalGrade / Math.sqrt(1 + horizontalGrade * horizontalGrade);
    }

    private static void assertNear(String msg, double expected, double actual, double tol) {
        assertTrue(Math.abs(expected - actual) <= tol,
                msg + ": expected " + expected + " got " + actual + " diff " + Math.abs(expected - actual));
    }

    @Test
    void arcMatchesCircle() {
        double x0 = 2;
        double y0 = 3;
        double z0 = -1;
        double h0 = 0.3;
        double k = 0.02;
        double len = 50;
        TrackPath path = new TrackPath(x0, y0, z0, h0, 0,
                List.of(new Arc(len, k)), List.of(), List.of());
        double r = 1 / k;
        double cx = x0 - Math.sin(h0) * r;
        double cz = z0 + Math.cos(h0) * r;
        double rx = x0 - cx;
        double rz = z0 - cz;
        TrackSample s = new TrackSample();
        for (double u = 0; u <= len; u += 7.5) {
            path.sample(u, s);
            double ang = k * u;
            double ex = cx + rx * Math.cos(ang) - rz * Math.sin(ang);
            double ez = cz + rx * Math.sin(ang) + rz * Math.cos(ang);
            assertNear("x", ex, s.x, 1e-12);
            assertNear("z", ez, s.z, 1e-12);
            assertNear("y", y0, s.y, 1e-12);
            assertNear("radius", r, Math.hypot(s.x - cx, s.z - cz), 1e-9);
            assertNear("heading", h0 + ang, s.heading, 1e-12);
            assertNear("curvature", k, s.curvature, 1e-12);
        }
    }

    @Test
    void clothoidEndHeadingIsMeanCurvature() {
        double h0 = 0.5;
        double k0 = 0.001;
        double k1 = 0.011;
        double len = 100;
        TrackPath path = new TrackPath(0, 0, 0, h0, 0,
                List.of(new Easement(len, k0, k1)), List.of(), List.of());
        TrackSample s = new TrackSample();
        path.sample(path.length(), s);
        assertNear("end heading", h0 + len * (k0 + k1) / 2, s.heading, 1e-12);
    }

    @Test
    void clothoidMatchesFineIntegration() {
        double h0 = -0.2;
        double k0 = 0.002;
        double k1 = 0.02;
        double len = 120;
        TrackPath path = new TrackPath(1, 0, -2, h0, 0,
                List.of(new Easement(len, k0, k1)), List.of(), List.of());
        double slope = (k1 - k0) / len;
        TrackSample s = new TrackSample();
        double step = 1e-3;
        for (double target : new double[] {15, 47.3, 90, 120}) {
            int n = (int) Math.round(target / step);
            double hstep = target / n;
            double ix = 0;
            double iz = 0;
            double ih = 0;
            // composite Simpson over heading h(u) = h0 + k0*u + 0.5*slope*u^2
            for (int i = 0; i <= n; i++) {
                double u = i * hstep;
                double h = h0 + k0 * u + 0.5 * slope * u * u;
                double w = (i == 0 || i == n) ? 1 : (i % 2 == 1 ? 4 : 2);
                ix += w * Math.cos(h);
                iz += w * Math.sin(h);
            }
            ix *= hstep / 3;
            iz *= hstep / 3;
            path.sample(target, s);
            assertNear("x", 1 + ix, s.x, 1e-7);
            assertNear("z", -2 + iz, s.z, 1e-7);
            assertNear("heading", h0 + k0 * target + 0.5 * slope * target * target, s.heading, 1e-12);
        }
    }

    @Test
    void clothoidHeadingMatchesNumericalIntegral() {
        double h0 = 0.3;
        double k0 = 0.001;
        double k1 = 0.013;
        double len = 80;
        TrackPath path = new TrackPath(0, 0, 0, h0, 0,
                List.of(new Easement(len, k0, k1)), List.of(), List.of());
        double step = 1e-4;
        TrackSample s = new TrackSample();
        for (double target : new double[] {20, 53.7, 80}) {
            int n = (int) Math.round(target / step);
            double hstep = target / n;
            double sum = 0;
            for (int i = 0; i <= n; i++) {
                double u = i * hstep;
                double k = k0 + (k1 - k0) * u / len;
                double w = (i == 0 || i == n) ? 1 : (i % 2 == 1 ? 4 : 2);
                sum += w * k;
            }
            sum *= hstep / 3;
            path.sample(target, s);
            assertNear("heading", h0 + sum, s.heading, 1e-9);
        }
    }

    @Test
    void longClothoidAccuracy() {
        double len = 2000;
        double k0 = -0.003;
        double k1 = 0.007;
        TrackPath path = new TrackPath(0, 0, 0, 0.4, 0,
                List.of(new Easement(len, k0, k1)), List.of(), List.of());
        double slope = (k1 - k0) / len;
        TrackSample s = new TrackSample();
        path.sample(len, s);
        int n = 200000;
        double hstep = len / n;
        double ix = 0;
        double iz = 0;
        for (int i = 0; i <= n; i++) {
            double u = i * hstep;
            double h = 0.4 + k0 * u + 0.5 * slope * u * u;
            double w = (i == 0 || i == n) ? 1 : (i % 2 == 1 ? 4 : 2);
            ix += w * Math.cos(h);
            iz += w * Math.sin(h);
        }
        ix *= hstep / 3;
        iz *= hstep / 3;
        assertNear("x", ix, s.x, 1e-6);
        assertNear("z", iz, s.z, 1e-6);
    }

    @Test
    void parabolicVerticalCurveHeights() {
        double g0 = 0.02;
        double g1 = -0.06;
        double len = 200;
        TrackPath path = new TrackPath(5, 10, 0, 0, g0,
                List.of(new Straight(len)),
                List.of(new TrackPath.GradePoint(0, g0), new TrackPath.GradePoint(len, g1)),
                List.of());
        TrackSample s = new TrackSample();
        for (int i = 0; i <= 20; i++) {
            double ch = len / 20.0 * i;
            // straight heading 0 at grade 0: chainage is not horizontal, so fetch u from x - 5.
            path.sample(ch, s);
            double u = s.x - 5;
            double expectedY = 10 + g0 * u + 0.5 * (g1 - g0) / len * u * u;
            assertNear("y", expectedY, s.y, 1e-9);
            double g = g0 + (g1 - g0) / len * u;
            assertNear("grade", dsGrade(g), s.grade, 1e-12);
        }
        path.sample(path.length(), s);
        double endU = s.x - 5;
        assertNear("full horizontal reach", len, endU, 1e-9);
        assertNear("end y", 10 + 0.5 * (g0 + g1) * len, s.y, 1e-9);
    }

    @Test
    void constantGradeLengthIsHorizontalTimesSqrt() {
        double g = 0.3;
        double len = 100;
        TrackPath fromPose = new TrackPath(0, 0, 0, 0, g,
                List.of(new Straight(len)), List.of(), List.of());
        assertNear("length", len * Math.sqrt(1 + g * g), fromPose.length(), 1e-10);
        TrackPath fromProfile = new TrackPath(0, 0, 0, 0, g,
                List.of(new Straight(len)),
                List.of(new TrackPath.GradePoint(0, g), new TrackPath.GradePoint(len, g)),
                List.of());
        assertNear("profile length", len * Math.sqrt(1 + g * g), fromProfile.length(), 1e-10);
        TrackSample s = new TrackSample();
        fromPose.sample(fromPose.length() / 2, s);
        double u = len / 2;
        assertNear("x", u, s.x, 1e-9);
        assertNear("y", g * u, s.y, 1e-9);
        assertNear("grade", dsGrade(g), s.grade, 1e-12);
    }

    @Test
    void varyingProfileLengthMatchesNumericalIntegral() {
        double len = 1000;
        TrackPath path = new TrackPath(0, 0, 0, 0, 0.05,
                List.of(new Straight(len)),
                List.of(new TrackPath.GradePoint(0, 0.05), new TrackPath.GradePoint(len, 0.2)),
                List.of());
        int n = 20000;
        double h = len / n;
        double sum = 0;
        for (int i = 0; i <= n; i++) {
            double u = i * h;
            double g = 0.05 + 0.15 * u / len;
            double w = (i == 0 || i == n) ? 1 : (i % 2 == 1 ? 4 : 2);
            sum += w * Math.sqrt(1 + g * g);
        }
        sum *= h / 3;
        assertNear("space length", sum, path.length(), 1e-7);
        TrackSample s = new TrackSample();
        path.sample(path.length(), s);
        assertNear("end x", len, s.x, 1e-7);
        assertNear("end y", 0.5 * (0.05 + 0.2) * len, s.y, 1e-7);
    }

    @Test
    void numericalDerivativeMatchesHeadingAndGrade() {
        double x0 = -3;
        double y0 = 4;
        double z0 = 2;
        double h0 = 0.7;
        double g0 = 0.04;
        List<PlanElement> plan = List.of(
                new Straight(30),
                new Easement(40, 0, 0.02),
                new Arc(50, 0.02),
                new Easement(35, 0.02, -0.01),
                new Straight(25));
        List<TrackPath.GradePoint> profile = List.of(
                new TrackPath.GradePoint(0, g0),
                new TrackPath.GradePoint(80, -0.03),
                new TrackPath.GradePoint(160, 0.05));
        List<TrackPath.CantPoint> cant = List.of(
                new TrackPath.CantPoint(0, 0),
                new TrackPath.CantPoint(100, 0.06),
                new TrackPath.CantPoint(180, -0.02));
        TrackPath path = new TrackPath(x0, y0, z0, h0, g0, plan, profile, cant);
        TrackSample a = new TrackSample();
        TrackSample b = new TrackSample();
        TrackSample c = new TrackSample();
        double h = 1e-4;
        for (int i = 1; i < 200; i++) {
            double s = path.length() * i / 200.0;
            path.sample(s, c);
            path.sample(s - h, a);
            path.sample(s + h, b);
            double dx = (b.x - a.x) / (2 * h);
            double dy = (b.y - a.y) / (2 * h);
            double dz = (b.z - a.z) / (2 * h);
            double dh = (b.heading - a.heading) / (2 * h);
            double horizontal = Math.sqrt(1 - c.grade * c.grade);
            assertNear("dx/ds", Math.cos(c.heading) * horizontal, dx, 1e-6);
            assertNear("dy/ds", c.grade, dy, 1e-6);
            assertNear("dz/ds", Math.sin(c.heading) * horizontal, dz, 1e-6);
            if (c.curvature != 0) {
                assertNear("dheading/ds", c.curvature, dh, 1e-6);
            }
        }
    }

    @Test
    void boundaryContinuity() {
        List<PlanElement> plan = List.of(
                new Straight(25),
                new Easement(30, 0, 0.03),
                new Arc(40, 0.03),
                new Easement(20, 0.03, 0));
        TrackPath path = new TrackPath(1, 2, 3, 0.2, 0.01,
                plan,
                List.of(new TrackPath.GradePoint(0, 0.01), new TrackPath.GradePoint(115, 0.02)),
                List.of());
        double acc = 0;
        TrackSample a = new TrackSample();
        TrackSample b = new TrackSample();
        TrackSample c = new TrackSample();
        for (PlanElement e : plan) {
            acc += e.length();
            path.sample(acc - 1e-9, a);
            path.sample(acc, b);
            path.sample(acc + 1e-9, c);
            assertNear("cont left", 0, Math.hypot(a.x - b.x, Math.hypot(a.y - b.y, a.z - b.z)), 5e-9);
            assertNear("cont right", 0, Math.hypot(c.x - b.x, Math.hypot(c.y - b.y, c.z - b.z)), 5e-9);
        }
    }

    @Test
    void reversedVisitsSamePoints() {
        List<PlanElement> plan = List.of(
                new Straight(20),
                new Easement(30, 0, 0.025),
                new Arc(45, 0.025),
                new Easement(25, 0.025, 0.005),
                new Straight(15));
        List<TrackPath.GradePoint> profile = List.of(
                new TrackPath.GradePoint(0, 0.01),
                new TrackPath.GradePoint(60, -0.02),
                new TrackPath.GradePoint(135, 0.03));
        List<TrackPath.CantPoint> cant = List.of(
                new TrackPath.CantPoint(0, 0),
                new TrackPath.CantPoint(70, 0.05),
                new TrackPath.CantPoint(135, -0.01));
        TrackPath path = new TrackPath(4, 7, -2, 1.1, 0.01, plan, profile, cant);
        TrackPath rev = path.reversed();
        assertNear("length", path.length(), rev.length(), 1e-9);
        TrackSample o = new TrackSample();
        TrackSample r = new TrackSample();
        for (int i = 0; i <= 100; i++) {
            double s = path.length() * i / 100.0;
            path.sample(s, o);
            rev.sample(path.length() - s, r);
            assertNear("x", o.x, r.x, 1e-7);
            assertNear("y", o.y, r.y, 1e-7);
            assertNear("z", o.z, r.z, 1e-7);
            TrackSample expected = new TrackSample();
            expected.x = o.x;
            expected.y = o.y;
            expected.z = o.z;
            expected.heading = o.heading;
            expected.grade = o.grade;
            expected.curvature = o.curvature;
            expected.cant = o.cant;
            expected.reverse();
            double dh = Math.IEEEremainder(r.heading - expected.heading, 2 * Math.PI);
            assertNear("heading", 0, dh, 1e-7);
            assertNear("grade", expected.grade, r.grade, 1e-9);
            assertNear("curvature", expected.curvature, r.curvature, 1e-9);
            assertNear("cant", expected.cant, r.cant, 1e-9);
        }
    }

    @Test
    void chainageClampsToEnds() {
        TrackPath path = new TrackPath(0, 0, 0, 0, 0,
                List.of(new Arc(10, 0.1)), List.of(), List.of());
        TrackSample a = new TrackSample();
        TrackSample b = new TrackSample();
        TrackSample start = new TrackSample();
        TrackSample end = new TrackSample();
        path.sample(-5, a);
        path.sample(0, start);
        path.sample(1000, b);
        path.sample(path.length(), end);
        assertEquals(start.x, a.x);
        assertEquals(start.z, a.z);
        assertEquals(end.x, b.x);
        assertEquals(end.z, b.z);
    }

    @Test
    void invalidConstructionThrows() {
        assertThrows(IllegalArgumentException.class, () -> new Straight(0));
        assertThrows(IllegalArgumentException.class, () -> new Straight(-3));
        assertThrows(IllegalArgumentException.class, () -> new Arc(10, 0));
        assertThrows(IllegalArgumentException.class, () -> new Easement(10, 0.1, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new Easement(10, 0.1, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new TrackPath(0, 0, 0, 0, 0,
                List.of(), List.of(), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new TrackPath(0, 0, 0, 0, 0,
                List.of(new Straight(10)),
                List.of(new TrackPath.GradePoint(5, 0.1), new TrackPath.GradePoint(5, 0.2)),
                List.of()));
        assertThrows(IllegalArgumentException.class, () -> new TrackPath(0, 0, 0, 0, 0,
                List.of(new Straight(10)),
                List.of(new TrackPath.GradePoint(0, 0.1)), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new TrackPath(0, 0, 0, 0, Double.NaN,
                List.of(new Straight(10)), List.of(), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new TrackPath(0, 0, 0, 0, 0,
                List.of(new Straight(10)), List.of(),
                List.of(new TrackPath.CantPoint(8, 0.1), new TrackPath.CantPoint(4, 0.2))));
    }
}

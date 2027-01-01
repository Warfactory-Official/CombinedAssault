package com.wf.combinedassault.rail.consist;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ConsistTest {

    private static final double G = 9.80665;
    private static final double DT = 1.0 / 20.0;
    private static final double LBF_TO_N = 4.4482216152605;
    private static final double SHORT_TON_TO_KG = 907.18474;
    private static final double MPH_TO_MS = 0.44704;
    private static final double COUPLER_K = 5.0e7;
    private static final double SLACK = 0.04;

    private static final class ConstLine implements Line {
        final double grade;
        final double curvature;
        final double cant;

        ConstLine(double grade, double curvature, double cant) {
            this.grade = grade;
            this.curvature = curvature;
            this.cant = cant;
        }

        @Override
        public double grade(double s) {
            return grade;
        }

        @Override
        public double curvature(double s) {
            return curvature;
        }

        @Override
        public double cant(double s) {
            return cant;
        }
    }

    private static final ConstLine FLAT = new ConstLine(0.0, 0.0, 0.0);

    private static CarSpec car(double length, double mass, double brake, double startTraction, double power,
                               double maxSpeed, double adhesiveMass) {
        return new CarSpec(length, mass, 1.5, 1.435, brake, startTraction, power, maxSpeed, adhesiveMass, 0.35 * length, 1);
    }

    private static Controls controls(double throttle, int reverser, double trainBrake, double locoBrake, boolean sand) {
        Controls c = new Controls();
        c.throttle = throttle;
        c.reverser = reverser;
        c.trainBrake = trainBrake;
        c.locoBrake = locoBrake;
        c.sand = sand;
        return c;
    }

    private static void step(Consist consist, Line line, Controls controls, double adhesion, int ticks) {
        for (int i = 0; i < ticks; i++) {
            consist.step(line, controls, adhesion, DT);
        }
    }

    private static double[] davisForce(double massKg) {
        double tons = massKg / SHORT_TON_TO_KG;
        double w = tons / 4.0;
        double a = LBF_TO_N * tons * (1.3 + 29.0 / w);
        double b = LBF_TO_N * tons * 0.045 / MPH_TO_MS;
        double c = LBF_TO_N * tons * 0.0005 * (100.0 / (4.0 * w)) / (MPH_TO_MS * MPH_TO_MS);
        return new double[] {a, b, c};
    }

    @Test
    void coastingOnGradeMatchesAnalyticSpeed() {
        double mass = 80_000.0;
        ConstLine line = new ConstLine(-0.02, 0.0, 0.0);
        Consist c = new Consist(new CarSpec[] {car(10.0, mass, 0.0, 0.0, 0.0, 0.0, 0.0)}, 100.0, 0.0);
        Controls controls = controls(0.0, 0, 0.0, 0.0, false);
        double[] d = davisForce(mass);
        double a0 = G * 0.02 - d[0] / mass;
        double b = d[1] / mass;
        double cc = d[2] / mass;
        double disc = Math.sqrt(b * b + 4.0 * cc * a0);
        double r = (-b + disc) / (2.0 * cc);
        double alpha = (b + disc) / (2.0 * cc);
        double sRate = cc * (r + alpha);

        assertTrue(a0 > 0.0, "grade must overcome Davis A at rest");
        for (int tick = 1; tick <= 160; tick++) {
            c.step(line, controls, 1.0, DT);
            if (tick == 60 || tick == 120 || tick == 160) {
                double t = tick * DT;
                double expected = alpha * r * (Math.expm1(sRate * t)) / (r + alpha * Math.exp(sRate * t));
                assertEquals(expected, c.speed(0), 0.001 * Math.max(1.0, expected));
            }
        }
    }

    @Test
    void stoppingDistanceMatchesDirectIntegral() {
        double mass = 80_000.0;
        double brake = 120_000.0;
        double v0 = 15.0;
        CarSpec loco = car(10.0, mass, brake, 400_000.0, 5_000_000.0, 40.0, mass);
        Consist c = new Consist(new CarSpec[] {loco}, 100.0, v0);
        double start = c.position(0);
        Controls controls = controls(0.0, 0, 0.0, 1.0, false);
        double[] d = davisForce(mass);
        int intervals = 20_000;
        double h = v0 / intervals;
        double integral = 0.0;
        for (int i = 0; i <= intervals; i++) {
            double v = i * h;
            double f = mass * v / (brake + d[0] + d[1] * v + d[2] * v * v);
            double weight = (i == 0 || i == intervals) ? 1.0 : (i % 2 == 0 ? 2.0 : 4.0);
            integral += weight * f;
        }
        double expectedDistance = integral * h / 3.0;

        int ticks = 0;
        while (c.speed(0) != 0.0 && ticks < 1000) {
            c.step(FLAT, controls, 1.0, DT);
            ticks++;
        }
        assertTrue(c.speed(0) == 0.0, "locomotive must stop");
        double actualDistance = c.position(0) - start;
        assertEquals(expectedDistance, actualDistance, 0.05 * expectedDistance);

        Consist locked = new Consist(new CarSpec[] {car(10.0, mass, 250_000.0, 0.0, 0.0, 0.0, 0.0)}, 100.0, v0);
        step(locked, FLAT, controls(0.0, 0, 1.0, 0.0, false), 1.0, 60);
        assertTrue(locked.slipping(0));
    }

    @Test
    void balancingSpeedWhereTractionEqualsResistanceOnGrade() {
        double mass = 100_000.0;
        double power = 400_000.0;
        ConstLine grade = new ConstLine(0.005, 0.0, 0.0);
        CarSpec loco = car(12.0, mass, 250_000.0, 250_000.0, power, 60.0, mass);
        double[] d = davisForce(mass);
        double gradeForce = mass * G * grade.grade;
        double lo = 0.0;
        double hi = 60.0;
        for (int i = 0; i < 200; i++) {
            double mid = 0.5 * (lo + hi);
            double net = power / mid - (d[0] + d[1] * mid + d[2] * mid * mid) - gradeForce;
            if (net > 0.0) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        double vBal = 0.5 * (lo + hi);
        assertTrue(vBal > 5.0 && vBal < 50.0);

        Consist c = new Consist(new CarSpec[] {loco}, 100.0, vBal - 0.5);
        Controls controls = controls(1.0, 1, 0.0, 0.0, false);
        step(c, grade, controls, 1.0, 24_000);
        assertEquals(vBal, c.speed(0), 0.02);
    }

    @Test
    void brakedTrainHoldsOnGradeForAnHourWithZeroCreep() {
        CarSpec loco = car(10.0, 50_000.0, 100_000.0, 0.0, 0.0, 0.0, 0.0);
        CarSpec wagon = car(10.0, 50_000.0, 100_000.0, 0.0, 0.0, 0.0, 0.0);
        Consist c = new Consist(new CarSpec[] {loco, wagon}, 100.0, 0.0);
        Controls controls = controls(0.0, 0, 1.0, 0.0, false);
        step(c, FLAT, controls, 1.0, 100);
        assertEquals(1.0, c.brakePressure(0), 1e-12);
        assertEquals(1.0, c.brakePressure(1), 1e-12);

        ConstLine grade = new ConstLine(0.02, 0.0, 0.0);
        double p0 = c.position(0);
        double p1 = c.position(1);
        for (int tick = 0; tick < 72_000; tick++) {
            c.step(grade, controls, 1.0, DT);
        }
        assertEquals(Double.doubleToRawLongBits(p0), Double.doubleToRawLongBits(c.position(0)));
        assertEquals(Double.doubleToRawLongBits(p1), Double.doubleToRawLongBits(c.position(1)));
        assertTrue(c.speed(0) == 0.0 && c.speed(1) == 0.0);
    }

    @Test
    void couplingConservesMomentumAndPlacesAtMidSlack() {
        CarSpec a = car(10.0, 50_000.0, 80_000.0, 0.0, 0.0, 0.0, 0.0);
        CarSpec b = car(8.0, 30_000.0, 50_000.0, 0.0, 0.0, 0.0, 0.0);
        Consist front = new Consist(new CarSpec[] {a}, 200.0, 3.0);
        Consist back = new Consist(new CarSpec[] {b}, 150.0, 1.0);
        front.setLoad(0, 10_000.0);
        double before = (50_000.0 + 10_000.0) * 3.0 + 30_000.0 * 1.0;
        front.couple(back);
        double after = (50_000.0 + 10_000.0) * front.speed(0) + 30_000.0 * front.speed(1);
        assertEquals(before, after, 1e-9);

        double gap = (front.position(0) - 5.0) - (front.position(1) + 4.0);
        assertEquals(SLACK / 2.0, gap, 1e-12);
        assertEquals(0.0, front.couplerForce(0), 0.0);
    }

    @Test
    void momentumConservedWhileCouplersActInTension() {
        double mass = 50_000.0;
        CarSpec spec = car(10.0, mass, 0.0, 0.0, 0.0, 0.0, 0.0);
        Consist head = new Consist(new CarSpec[] {spec}, 100.0, 0.25);
        Consist tail = new Consist(new CarSpec[] {spec}, 0.0, -0.25);
        head.couple(tail);
        Controls none = controls(0.0, 0, 0.0, 0.0, false);
        boolean sawTension = false;
        for (int tick = 0; tick < 40; tick++) {
            head.step(FLAT, none, 1.0, DT);
            boolean tension = head.couplerForce(0) > 0.0;
            sawTension |= tension;
            double p = mass * (head.speed(0) + head.speed(1));
            assertEquals(0.0, p, 1e-6);
        }
        assertTrue(sawTension, "coupler must act in tension");
    }

    @Test
    void energyNeverGrowsWithoutTraction() {
        double mass = 50_000.0;
        CarSpec spec = car(10.0, mass, 0.0, 0.0, 0.0, 0.0, 0.0);
        Consist head = new Consist(new CarSpec[] {spec}, 100.0, 0.25);
        Consist tail = new Consist(new CarSpec[] {spec}, 0.0, -0.25);
        head.couple(tail);
        Controls none = controls(0.0, 0, 0.0, 0.0, false);
        double initial = mass * 0.25 * 0.25;
        for (int tick = 0; tick < 80; tick++) {
            head.step(FLAT, none, 1.0, DT);
            double gap = head.position(0) - head.position(1) - 10.0;
            double deflection = gap > SLACK ? gap - SLACK : (gap < 0.0 ? -gap : 0.0);
            double spring = 0.5 * COUPLER_K * deflection * deflection;
            double kinetic = 0.5 * mass * (head.speed(0) * head.speed(0)
                    + head.speed(1) * head.speed(1));
            double total = kinetic + spring;
            assertTrue(total <= initial + 1e-7 * initial,
                    "energy grew at tick " + tick + ": " + total + " > " + initial);
        }

        double m = 80_000.0;
        double gradeValue = -0.02;
        ConstLine grade = new ConstLine(gradeValue, 0.0, 0.0);
        Consist coast = new Consist(new CarSpec[] {car(10.0, m, 0.0, 0.0, 0.0, 0.0, 0.0)}, 100.0, 0.0);
        double s0 = coast.position(0);
        double maxTotal = Double.NEGATIVE_INFINITY;
        for (int tick = 0; tick < 400; tick++) {
            coast.step(grade, none, 1.0, DT);
            double v = coast.speed(0);
            double total = 0.5 * m * v * v + m * G * gradeValue * (coast.position(0) - s0);
            maxTotal = Math.max(maxTotal, total);
        }
        assertTrue(maxTotal <= 1e-6, "grade energy grew by " + maxTotal);
    }

    @Test
    void slackRunsOutThenInAndTailStartsLater() {
        CarSpec loco = car(10.0, 20_000.0, 80_000.0, 80_000.0, 2_000_000.0, 30.0, 20_000.0);
        CarSpec wagon = car(10.0, 20_000.0, 0.0, 0.0, 0.0, 0.0, 0.0);

        Consist pull = new Consist(new CarSpec[] {loco, wagon}, 100.0, 0.0);
        Controls forward = controls(0.5, 1, 0.0, 0.0, false);
        int firstHead = -1;
        int firstTail = -1;
        boolean tension = false;
        for (int tick = 1; tick <= 20; tick++) {
            pull.step(FLAT, forward, 1.0, DT);
            if (firstHead < 0 && pull.speed(0) != 0.0) {
                firstHead = tick;
            }
            if (firstTail < 0 && pull.speed(1) != 0.0) {
                firstTail = tick;
            }
            tension |= pull.couplerForce(0) > 0.0;
        }
        assertTrue(firstHead > 0 && firstTail > firstHead, "tail must start after head");
        assertTrue(tension, "pulling uses tension after slack runs out");

        Consist push = new Consist(new CarSpec[] {loco, wagon}, 100.0, 0.0);
        Controls reverse = controls(0.5, -1, 0.0, 0.0, false);
        firstHead = -1;
        firstTail = -1;
        boolean compression = false;
        for (int tick = 1; tick <= 20; tick++) {
            push.step(FLAT, reverse, 1.0, DT);
            if (firstHead < 0 && push.speed(0) != 0.0) {
                firstHead = tick;
            }
            if (firstTail < 0 && push.speed(1) != 0.0) {
                firstTail = tick;
            }
            compression |= push.couplerForce(0) < 0.0;
        }
        assertTrue(firstHead > 0 && firstTail > firstHead, "tail must start after head in compression");
        assertTrue(compression, "reversing uses compression after slack runs in");
    }

    private static Consist airTrain() {
        CarSpec[] cars = new CarSpec[20];
        Arrays.fill(cars, car(10.0, 50_000.0, 100_000.0, 0.0, 0.0, 0.0, 0.0));
        return new Consist(cars, 300.0, 0.0);
    }

    /** Seconds between head and tail cylinders crossing half pressure. */
    private static double tailLag(Consist c, Controls controls, boolean rising) {
        int head = -1;
        int tail = -1;
        for (int tick = 1; tick <= 200; tick++) {
            c.step(FLAT, controls, 1.0, DT);
            if (head < 0 && c.brakePressure(0) > 0.5 == rising) {
                head = tick;
            }
            if (tail < 0 && c.brakePressure(c.size() - 1) > 0.5 == rising) {
                tail = tick;
            }
        }
        assertTrue(head > 0 && tail > 0);
        return (tail - head) * DT;
    }

    @Test
    void airBrakeTravelsAtPropagationSpeed() {
        Consist c = airTrain();
        double distance = c.position(0) - c.position(c.size() - 1);
        double apply = tailLag(c, controls(0.0, 0, 1.0, 0.0, false), true);
        double release = tailLag(c, controls(0.0, 0, 0.0, 0.0, false), false);
        // The pipe smears the front: half pressure in the cylinder comes earlier than the nominal arrival.
        assertTrue(apply > 0.5 * distance / 250.0 && apply <= 1.1 * distance / 250.0, "apply " + apply);
        assertTrue(release > 0.5 * distance / 150.0 && release <= 1.1 * distance / 150.0, "release " + release);
        assertTrue(release > apply);
    }

    @Test
    void reapplyingBeforeReleaseReachesTailBrakesEveryCar() {
        CarSpec[] cars = new CarSpec[50];
        Arrays.fill(cars, car(15.0, 80_000.0, 80_000.0, 0.0, 0.0, 0.0, 0.0));
        Consist c = new Consist(cars, 0.0, 0.0);
        step(c, FLAT, controls(0.0, 0, 0.8, 0.0, false), 1.0, 400);
        step(c, FLAT, controls(0.0, 0, 0.0, 0.0, false), 1.0, 20);
        step(c, FLAT, controls(0.0, 0, 0.8, 0.0, false), 1.0, 300);
        for (int i = 0; i < c.size(); i++) {
            assertTrue(c.brakePressure(i) > 0.5, "car " + i + " pressure " + c.brakePressure(i));
        }
    }

    @Test
    void longTrainSurvivesGradualBrakingOnly() {
        assertEquals(-1, stopLongTrain(200));
        assertTrue(stopLongTrain(1) >= 0);
    }

    private static int stopLongTrain(int leverTicks) {
        CarSpec[] cars = new CarSpec[80];
        Arrays.fill(cars, car(15.0, 80_000.0, 80_000.0, 0.0, 0.0, 0.0, 0.0));
        Consist c = new Consist(cars, 0.0, 20.0);
        for (int tick = 1; tick <= 1200; tick++) {
            c.step(FLAT, controls(0.0, 0, Math.min(1.0, tick / (double) leverTicks), 0.0, false), 1.0, DT);
            if (c.partedAt() >= 0) {
                return c.partedAt();
            }
        }
        assertEquals(0.0, c.speed(0), 0.0);
        return -1;
    }

    @Test
    void adhesionAtRestIsCurtiusKniffler() {
        double limit = (0.161 + 7.5 / 44.0) * 100_000.0 * G;
        assertFalse(startSlips(0.99 * limit));
        assertTrue(startSlips(1.01 * limit));
    }

    private static boolean startSlips(double traction) {
        Consist c = new Consist(new CarSpec[] {car(10.0, 100_000.0, 0.0, traction, 1.0e9, 40.0, 100_000.0)}, 0.0, 0.0);
        c.step(FLAT, controls(1.0, 1, 0.0, 0.0, false), 1.0, 0.001);
        return c.slipping(0);
    }

    @Test
    void splitAndCoupleResyncAirBrakeRelease() {
        CarSpec wagon = car(10.0, 50_000.0, 100_000.0, 0.0, 0.0, 0.0, 0.0);
        Controls apply = controls(0.0, 0, 1.0, 0.0, false);
        Controls release = controls(0.0, 0, 0.0, 0.0, false);
        Consist split = new Consist(new CarSpec[] {wagon, wagon}, 100.0, 0.0);
        step(split, FLAT, apply, 1.0, 100);
        Consist back = split.splitAt(0);
        step(split, FLAT, release, 1.0, 140);
        step(back, FLAT, release, 1.0, 140);
        assertEquals(0.0, split.brakePressure(0), 0.0);
        assertEquals(0.0, back.brakePressure(0), 0.0);

        Consist front = new Consist(new CarSpec[] {wagon}, 100.0, 0.0);
        Consist rear = new Consist(new CarSpec[] {wagon}, 50.0, 0.0);
        step(front, FLAT, apply, 1.0, 100);
        step(rear, FLAT, apply, 1.0, 100);
        front.couple(rear);
        step(front, FLAT, release, 1.0, 140);
        assertEquals(0.0, front.brakePressure(0), 0.0);
        assertEquals(0.0, front.brakePressure(1), 0.0);
    }

    @Test
    void repeatedAirApplicationsWeakenBrake() {
        CarSpec wagon = car(10.0, 50_000.0, 120_000.0, 0.0, 0.0, 0.0, 0.0);
        Consist c = new Consist(new CarSpec[] {wagon}, 100.0, 0.0);
        Controls apply = controls(0.0, 0, 1.0, 0.0, false);
        Controls release = controls(0.0, 0, 0.0, 0.0, false);
        step(c, FLAT, apply, 1.0, 80);
        double first = c.brakePressure(0);
        assertEquals(1.0, first, 1e-12);
        step(c, FLAT, release, 1.0, 20);
        step(c, FLAT, apply, 1.0, 80);
        double second = c.brakePressure(0);
        assertTrue(second < first - 0.1, "second application " + second + " vs first " + first);
        assertTrue(second > 0.5, "reservoir should retain most air");
    }

    @Test
    void heavyTrainSlipsOnWetRailAndSandCuresIt() {
        CarSpec loco = car(10.0, 100_000.0, 200_000.0, 200_000.0, 10_000_000.0, 40.0, 100_000.0);
        CarSpec[] cars = new CarSpec[11];
        cars[0] = loco;
        for (int i = 1; i < cars.length; i++) {
            cars[i] = car(10.0, 80_000.0, 150_000.0, 0.0, 0.0, 0.0, 0.0);
        }
        Consist c = new Consist(cars, 300.0, 0.0);
        Controls wet = controls(1.0, 1, 0.0, 0.0, false);
        c.step(FLAT, wet, 0.5, DT);
        assertTrue(c.slipping(0), "wet rail with full throttle must slip");
        double vWet = c.speed(0);

        Controls wetSand = controls(1.0, 1, 0.0, 0.0, true);
        c.step(FLAT, wetSand, 0.5, DT);
        assertFalse(c.slipping(0), "sand must restore adhesion for the demand");
        assertTrue(c.speed(0) > vWet);
    }

    @Test
    void tipRatioThresholdIsAbout19Point4MetresPerSecond() {
        double gauge = 1.435;
        double com = 1.5;
        double radius = 80.0;
        double threshold = Math.sqrt(G * 0.5 * gauge / com * radius);
        assertEquals(19.4, threshold, 0.05);
        ConstLine curve = new ConstLine(0.0, 1.0 / radius, 0.0);
        CarSpec spec = car(10.0, 80_000.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        Controls none = controls(0.0, 0, 0.0, 0.0, false);

        Consist below = new Consist(new CarSpec[] {spec}, 100.0, 19.3);
        below.step(curve, none, 1.0, DT);
        assertTrue(below.tipRatio(0) < 1.0);

        Consist above = new Consist(new CarSpec[] {spec}, 100.0, 19.45);
        above.step(curve, none, 1.0, DT);
        assertTrue(above.tipRatio(0) > 1.0);

        double cant = 0.08;
        ConstLine canted = new ConstLine(0.0, 1.0 / radius, cant);
        Consist side = new Consist(new CarSpec[] {spec}, 100.0, 15.0);
        side.step(canted, none, 1.0, DT);
        double expectedLateral = side.speed(0) * side.speed(0) / radius - G * Math.sin(cant);
        assertEquals(expectedLateral, side.lateral(0), 1e-12);
    }

    @Test
    void loadRaisesComAndTipRatio() {
        double gauge = 1.435;
        double com = 1.5;
        ConstLine curve = new ConstLine(0.0, 1.0 / 80.0, 0.0);
        CarSpec spec = car(10.0, 40_000.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        Controls none = controls(0.0, 0, 0.0, 0.0, false);
        Consist loaded = new Consist(new CarSpec[] {spec}, 100.0, 19.2);
        loaded.setLoad(0, 60_000.0);
        loaded.step(curve, none, 1.0, DT);
        double effectiveCom = com * (40_000.0 + 2.0 * 60_000.0) / 100_000.0;
        double expected = Math.abs(loaded.lateral(0)) / (G * 0.5 * gauge / effectiveCom);
        assertEquals(expected, loaded.tipRatio(0), 1e-12);
        assertTrue(loaded.tipRatio(0) > 1.0);
    }

    @Test
    void climbRatioUsesNadalAndCouplerSideForce() {
        CarSpec spec = car(10.0, 80_000.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        Consist head = new Consist(new CarSpec[] {spec}, 100.0, 10.15);
        Consist tail = new Consist(new CarSpec[] {spec}, 0.0, 10.0);
        head.couple(tail);
        ConstLine curve = new ConstLine(0.0, 1.0 / 80.0, 0.0);
        Controls none = controls(0.0, 0, 0.0, 0.0, false);
        boolean tension = false;
        for (int i = 0; i < 10 && !tension; i++) {
            head.step(curve, none, 1.0, DT);
            tension = head.couplerForce(0) > 0.0;
        }
        assertTrue(tension);
        double limit = (Math.tan(Math.toRadians(70.0)) - 0.3)
                / (1.0 + 0.3 * Math.tan(Math.toRadians(70.0)));
        double f = head.couplerForce(0);
        for (int car = 0; car < 2; car++) {
            double side = 0.5 * f * 10.0 * (1.0 / 80.0);
            double wheelLateral = 80_000.0 * head.lateral(car) - side;
            double expected = Math.abs(wheelLateral) / (80_000.0 * G * limit);
            assertEquals(expected, head.climbRatio(car), 1e-12);
        }
    }

    @Test
    void couplerBreaksAndSplitAtPreservesCarState() {
        CarSpec spec = car(10.0, 50_000.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        Consist head = new Consist(new CarSpec[] {spec}, 100.0, 6.0);
        Consist tail = new Consist(new CarSpec[] {spec}, 0.0, -6.0);
        head.couple(tail);
        Controls none = controls(0.0, 0, 0.0, 0.0, false);
        head.step(FLAT, none, 1.0, DT);
        assertEquals(0, head.partedAt());
        assertEquals(0.0, head.couplerForce(0), 0.0);

        double rearPos = head.position(1);
        double rearVel = head.speed(1);
        Consist back = head.splitAt(0);
        assertEquals(1, head.size());
        assertEquals(1, back.size());
        assertEquals(rearPos, back.position(0), 1e-12);
        assertEquals(rearVel, back.speed(0), 1e-12);
        assertEquals(-1, head.partedAt());
        assertThrows(IllegalArgumentException.class, () -> head.couplerForce(0));
    }

    @Test
    void splitAtKeepsPositionsAndLoads() {
        CarSpec[] specs = {
            car(10.0, 30_000.0, 80_000.0, 40_000.0, 1_000_000.0, 30.0, 30_000.0),
            car(9.0, 25_000.0, 60_000.0, 0.0, 0.0, 0.0, 0.0),
            car(8.0, 20_000.0, 50_000.0, 0.0, 0.0, 0.0, 0.0),
            car(7.0, 15_000.0, 40_000.0, 0.0, 0.0, 0.0, 0.0)
        };
        Consist c = new Consist(specs, 200.0, 2.0);
        c.setLoad(3, 5_000.0);
        Controls forward = controls(0.4, 1, 0.0, 0.0, false);
        step(c, FLAT, forward, 1.0, 20);
        double p0 = c.position(0);
        double p1 = c.position(1);
        double p2 = c.position(2);
        double p3 = c.position(3);
        double v3 = c.speed(3);
        Consist back = c.splitAt(2);
        assertEquals(3, c.size());
        assertEquals(1, back.size());
        assertEquals(p0, c.position(0), 0.0);
        assertEquals(p1, c.position(1), 0.0);
        assertEquals(p2, c.position(2), 0.0);
        assertEquals(p3, back.position(0), 0.0);
        assertEquals(v3, back.speed(0), 0.0);

        Consist reference = new Consist(new CarSpec[] {specs[3]},
                back.position(0) + 0.5 * specs[3].length(), v3);
        reference.setLoad(0, 5_000.0);
        Controls none = controls(0.0, 0, 0.0, 0.0, false);
        step(back, FLAT, none, 1.0, 10);
        step(reference, FLAT, none, 1.0, 10);
        assertEquals(Double.doubleToRawLongBits(reference.position(0)),
                Double.doubleToRawLongBits(back.position(0)));
        assertEquals(Double.doubleToRawLongBits(reference.speed(0)),
                Double.doubleToRawLongBits(back.speed(0)));
    }

    @Test
    void identicalRunsAndSaveRestoreAreBitIdentical() {
        CarSpec[] specs = new CarSpec[12];
        specs[0] = car(12.0, 100_000.0, 250_000.0, 350_000.0, 3_000_000.0, 40.0, 100_000.0);
        for (int i = 1; i < specs.length; i++) {
            specs[i] = car(10.0, 60_000.0 + (i % 3) * 10_000.0, 150_000.0, 0.0, 0.0, 0.0, 0.0);
        }
        ConstLine line = new ConstLine(-0.006, 0.001, 0.01);
        Consist a = new Consist(specs, 1000.0, 4.0);
        Consist b = new Consist(specs, 1000.0, 4.0);
        a.setLoad(3, 20_000.0);
        b.setLoad(3, 20_000.0);
        Consist restored;
        for (int tick = 0; tick < 200; tick++) {
            Controls c = scenarioControls(tick);
            a.step(line, c, 0.8, DT);
            if (tick < 73) {
                b.step(line, c, 0.8, DT);
            }
        }
        restored = Consist.fromBytes(b.toBytes());
        for (int tick = 73; tick < 200; tick++) {
            Controls c = scenarioControls(tick);
            restored.step(line, c, 0.8, DT);
        }
        assertArrayEquals(a.toBytes(), restored.toBytes());

        Consist cRun = new Consist(specs, 1000.0, 4.0);
        cRun.setLoad(3, 20_000.0);
        for (int tick = 0; tick < 200; tick++) {
            cRun.step(line, scenarioControls(tick), 0.8, DT);
        }
        assertArrayEquals(a.toBytes(), cRun.toBytes());
        for (int i = 0; i < a.size(); i++) {
            assertEquals(Double.doubleToRawLongBits(a.position(i)), Double.doubleToRawLongBits(restored.position(i)));
            assertEquals(Double.doubleToRawLongBits(a.speed(i)), Double.doubleToRawLongBits(restored.speed(i)));
            assertEquals(Double.doubleToRawLongBits(a.brakePressure(i)),
                    Double.doubleToRawLongBits(restored.brakePressure(i)));
            assertEquals(a.slipping(i), restored.slipping(i));
            assertEquals(Double.doubleToRawLongBits(a.tipRatio(i)), Double.doubleToRawLongBits(restored.tipRatio(i)));
        }
        assertEquals(a.partedAt(), restored.partedAt());
    }

    private static Controls scenarioControls(int tick) {
        if (tick < 40) {
            return controls(0.8, 1, 0.0, 0.0, false);
        }
        if (tick < 80) {
            return controls(0.0, 0, 0.6, 0.0, tick >= 60);
        }
        if (tick < 120) {
            return controls(0.0, 0, 0.0, 0.3, false);
        }
        if (tick < 160) {
            return controls(0.5, -1, 0.3, 0.0, false);
        }
        return controls(0.0, 0, 0.0, 0.8, false);
    }

    @Test
    void invalidConstructionAndStateFailFast() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new CarSpec(-1.0, 1000.0, 1.5, 1.435, 0.0, 0.0, 0.0, 0.0, 0.0, 1, 1));
        assertTrue(e.getMessage().contains("-1.0"));
        e = assertThrows(IllegalArgumentException.class,
                () -> new Consist(new CarSpec[0], 0.0, 0.0));
        assertTrue(e.getMessage().contains("0"));
        CarSpec valid = car(10.0, 1000.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        Consist c = new Consist(new CarSpec[] {valid}, 0.0, 0.0);
        assertThrows(IllegalArgumentException.class, () -> c.setLoad(0, -5.0));
        assertThrows(IllegalArgumentException.class, () -> c.position(1));
        assertThrows(IllegalArgumentException.class, () -> c.couplerForce(0));
        assertThrows(IllegalArgumentException.class, () -> c.step(FLAT, controls(1.5, 1, 0.0, 0.0, false), 1.0, DT));
        assertThrows(IllegalArgumentException.class, () -> Consist.fromBytes(new byte[] {1, 2, 3}));
        byte[] encoded = c.toBytes();
        assertArrayEquals(encoded, Consist.fromBytes(encoded).toBytes());
        assertEquals(1, c.size());
        assertEquals(-1, c.partedAt());
        assertFalse(c.slipping(0));
    }

    @Test
    void benchmark50CarStep() {
        CarSpec[] specs = new CarSpec[50];
        specs[0] = car(12.0, 100_000.0, 250_000.0, 350_000.0, 4_000_000.0, 40.0, 100_000.0);
        for (int i = 1; i < specs.length; i++) {
            specs[i] = car(10.0, 80_000.0, 150_000.0, 0.0, 0.0, 0.0, 0.0);
        }
        Consist c = new Consist(specs, 1000.0, 5.0);
        Controls drive = controls(0.7, 1, 0.0, 0.0, false);
        for (int i = 0; i < 1000; i++) {
            c.step(FLAT, drive, 1.0, DT);
        }
        int ticks = 1000;
        long start = System.nanoTime();
        for (int i = 0; i < ticks; i++) {
            c.step(FLAT, drive, 1.0, DT);
        }
        long elapsed = System.nanoTime() - start;
        double microsPerStep = elapsed / 1000.0 / ticks;
        double trainsAt20HzPerCore = 1_000_000.0 / microsPerStep / 20.0;
        System.out.printf(Locale.ROOT, "50-car step benchmark: %.1f us/step, %.0f trains at 20 Hz per core%n",
                microsPerStep, trainsAt20HzPerCore);
    }

    @Test
    void aSidePullTipsALightCarBeforeAHeavyOne() {
        CarSpec spec = new CarSpec(14, 24000, 1.5, 1.435, 0, 0, 0, 50, 0, 4.9, 1);
        Consist c = new Consist(new CarSpec[] {spec, spec}, 0, 0);
        c.setLoad(1, 40000);
        double tips = 24000 * G * 1.435 / 2 / 1.2;
        assertTrue(c.stands(0, tips * 0.99, 0, 1.2));
        assertFalse(c.stands(0, tips * 1.01, 0, 1.2));
        assertFalse(c.stands(0, tips * 0.99, 24000 * G * 0.1, 1.2));
        assertTrue(c.stands(1, tips * 1.01, 0, 1.2));
    }
}

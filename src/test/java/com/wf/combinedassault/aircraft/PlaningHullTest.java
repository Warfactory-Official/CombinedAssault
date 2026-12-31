package com.wf.combinedassault.aircraft;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaningHullTest {
    private static final double G = 9.8 / 400;
    private static final double LIFT_OFF = 1.6;

    /** Wing lift = weight at LIFT_OFF; thrust constant. */
    private static final class Run {
        double keel, vy, speed, dragPeak, trimPeak;
        final double draft;

        Run(double draft, double keel) {
            this.draft = draft;
            this.keel = keel;
        }

        double ride() {
            return Math.min(1, speed / LIFT_OFF);
        }

        void tick(double thrustToWeight) {
            double depth = Math.max(0, keel) / draft;
            double support = PlaningHull.support(G, depth, ride());
            double drag = PlaningHull.drag(G, support, speed, ride());
            vy += support - vy * PlaningHull.heaveDamping(G, draft, depth, ride()) - G + G * ride() * ride();
            speed += G * thrustToWeight - drag;
            keel -= vy;
            dragPeak = Math.max(dragPeak, drag / G);
            trimPeak = Math.max(trimPeak, PlaningHull.trim(ride()));
        }
    }

    @Test
    void settlesOnItsWaterline() {
        for (double draft : new double[] {0.35, 0.6, 1.2}) {
            Run dropped = new Run(draft, -1);
            for (int i = 0; i < 300; i++) {
                dropped.tick(0);
            }
            assertEquals(draft, dropped.keel, 0.01, "draft " + draft);
            assertEquals(0, dropped.vy, 1e-4);
        }
    }

    @Test
    void climbsOntoTheStepAndLiftsOff() {
        for (double draft : new double[] {0.35, 0.6, 1.2}) {
            Run run = new Run(draft, draft);
            int ticks = 0;
            while (run.speed < LIFT_OFF && ticks < 1200) {
                run.tick(0.3);
                ticks++;
            }
            assertTrue(ticks < 600, "draft " + draft + " took " + ticks);
            assertTrue(run.keel < draft * 0.3, "still deep at " + run.keel);
            assertTrue(run.dragPeak > 0.12 && run.trimPeak > 3.9, "no hump");
        }
    }

    @Test
    void weakEngineStaysBehindTheHump() {
        Run run = new Run(0.6, 0.6);
        for (int i = 0; i < 3000; i++) {
            run.tick(0.08);
        }
        assertTrue(run.ride() < 0.4, "ride " + run.ride());
    }
}

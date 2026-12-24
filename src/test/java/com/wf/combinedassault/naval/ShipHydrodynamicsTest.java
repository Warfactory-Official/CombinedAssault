package com.wf.combinedassault.naval;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShipHydrodynamicsTest {
    private static ShipHydrodynamics.Params params(boolean sub) {
        ShipHydrodynamics.Params p = new ShipHydrodynamics.Params();
        p.waterline = 3;
        p.draft = 6;
        p.submarine = sub;
        p.maxDepth = 40;
        p.crushDepth = 60;
        p.implodeDepth = 90;
        p.floodDraft = 3;
        return p;
    }

    private static ShipHydrodynamics.Environment sea() {
        ShipHydrodynamics.Environment e = new ShipHydrodynamics.Environment();
        e.afloat = true;
        e.surfaceY = 64;
        e.waterDepth = 200;
        e.keelClearance = 190;
        return e;
    }

    private static void run(ShipHydrodynamics m, ShipHydrodynamics.Params p, ShipHydrodynamics.Pose pose,
                            ShipHydrodynamics.Controls c, int ticks) {
        for (int i = 0; i < ticks; i++) {
            m.step(p, pose, c, sea(), 1000, 1000, 100, 10, d -> d);
            pose.y += pose.vy;
        }
    }

    private static ShipHydrodynamics.Pose level(ShipHydrodynamics.Params p) {
        ShipHydrodynamics.Pose pose = new ShipHydrodynamics.Pose();
        pose.y = 64 - p.waterline;
        return pose;
    }

    @Test
    void aFloodedHullSettlesThenSinksListingToTheFloodedSide() {
        ShipHydrodynamics.Params p = params(false);
        ShipHydrodynamics m = new ShipHydrodynamics();
        ShipHydrodynamics.Pose pose = level(p);
        ShipHydrodynamics.Controls c = new ShipHydrodynamics.Controls();
        c.flood = 0.3;
        c.list = 1;
        run(m, p, pose, c, 400);
        double settled = 64 - p.waterline - pose.y;
        assertEquals(p.floodDraft * 0.5, settled, 0.3);
        assertTrue(pose.roll > 2, "list to starboard " + pose.roll);
        c.flood = 0.7;
        run(m, p, pose, c, 1200);
        assertTrue(64 - p.waterline - pose.y > 50, "sinks " + (64 - p.waterline - pose.y));
    }

    @Test
    void aHolesBallastTankLetsTheSubmarineSinkPastItsDepthLimit() {
        ShipHydrodynamics.Params p = params(true);
        ShipHydrodynamics m = new ShipHydrodynamics();
        ShipHydrodynamics.Pose pose = level(p);
        ShipHydrodynamics.Controls c = new ShipHydrodynamics.Controls();
        c.ballast = 0.2;
        run(m, p, pose, c, 3000);
        assertTrue(m.depthSetting > p.maxDepth, "setting " + m.depthSetting);
        c.ballast = 1.0;
        m.depthSetting = 20;
        c.rise = true;
        run(m, p, pose, c, 10);
        assertTrue(m.depthSetting < 20);
    }

    @Test
    void crushBandRampsThenImplodes() {
        ShipHydrodynamics.Params p = params(true);
        ShipHydrodynamics m = new ShipHydrodynamics();
        m.depth = 59;
        assertFalse(m.crushed(p));
        m.depth = 75;
        assertTrue(m.crushed(p));
        assertEquals(0.5, m.crushFraction(p), 1e-9);
        assertFalse(m.imploded(p));
        m.depth = 91;
        assertTrue(m.imploded(p));
        assertFalse(m.imploded(params(false)));
    }

    @Test
    void theDepthOrderStopsAtMaxDepthUnlessCapsAreOff() {
        ShipHydrodynamics.Params p = params(true);
        ShipHydrodynamics capped = new ShipHydrodynamics();
        ShipHydrodynamics.Controls c = new ShipHydrodynamics.Controls();
        c.dive = true;
        run(capped, p, level(p), c, 1000);
        assertEquals(p.maxDepth, capped.depthSetting, 1e-9);

        ShipHydrodynamics free = new ShipHydrodynamics();
        c.depthCaps = false;
        run(free, p, level(p), c, 1000);
        assertTrue(free.depthSetting > p.maxDepth + 10, "setting " + free.depthSetting);
        assertTrue(free.depthSetting <= sea().waterDepth - p.draft - p.minKeelClearance, "seabed still bounds " + free.depthSetting);
    }

    @Test
    void anAirCushionTakesTheSlopeSlowsUphillAndSagsWithoutPower() {
        double[] speed = new double[2];
        for (int uphill = 0; uphill < 2; uphill++) {
            ShipHydrodynamics.Params p = params(false);
            p.waterline = 0;
            p.airCushion = 1.25;
            ShipHydrodynamics m = new ShipHydrodynamics();
            ShipHydrodynamics.Pose pose = level(p);
            ShipHydrodynamics.Controls c = new ShipHydrodynamics.Controls();
            ShipHydrodynamics.Environment ground = sea();
            ground.overLand = true;
            ground.slopePitch = -4 * uphill;
            m.throttle = 1;
            p.trim = 0;
            for (int i = 0; i < 600; i++) {
                m.step(p, pose, c, ground, 1000, 1000, 25, 10, d -> d);
                pose.y += pose.vy;
            }
            speed[uphill] = m.surge;
            assertEquals(-4 * uphill, pose.pitch, 0.1);
            assertEquals(64, pose.y, 0.05);
            m.throttle = 0;
            c.power = 0;
            for (int i = 0; i < 300; i++) {
                m.step(p, pose, c, ground, 1000, 1000, 25, 10, d -> d);
                pose.y += pose.vy;
            }
            assertEquals(64 - 0.625, pose.y, 0.05);
            assertEquals(0, m.surge, 1e-3);
        }
        assertTrue(speed[1] > 0.1 && speed[1] < speed[0] * 0.9, speed[0] + " level, " + speed[1] + " uphill");
    }
}

package com.wf.combinedassault.rail.plan;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.wflib.rail.align.AlignCompiler;
import com.wf.wflib.rail.api.AlignPoint;
import com.wf.wflib.rail.api.Centreline;
import com.wf.wflib.rail.api.DesignClass;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeightProfileTest {

    private static final double RISE = 0.025;

    private static double[] flat(int n, double y) {
        double[] out = new double[n];
        java.util.Arrays.fill(out, y);
        return out;
    }

    private static double[] solve(double[] ground) {
        return HeightProfile.solve(ground, HeightProfile.free(ground.length), RISE);
    }

    @Test
    void levelGroundIsFollowed() {
        for (double y : solve(flat(500, 64))) {
            assertEquals(64, y, 0.01);
        }
    }

    @Test
    void aMountainIsTunnelledNotClimbed() {
        double[] ground = flat(2000, 64);
        for (int i = 900; i < 1100; i++) {
            ground[i] = 160;
        }
        double[] line = solve(ground);
        assertTrue(line[1000] < 72, "climbed to " + line[1000]);
        assertEquals(64, line[200], 0.01);
    }

    @Test
    void aGorgeIsBridged() {
        double[] ground = flat(2000, 64);
        for (int i = 990; i < 1010; i++) {
            ground[i] = 10;
        }
        assertTrue(solve(ground)[1000] > 58);
    }

    @Test
    void fixedHeightsHold() {
        double[] fixed = HeightProfile.free(1000);
        fixed[500] = 74;
        fixed[999] = 64;
        double[] line = HeightProfile.solve(flat(1000, 64), fixed, RISE);
        assertEquals(74, line[500], 1e-9);
        assertEquals(64, line[0], 0.3);
        fixed[600] = 64;
        assertNull(HeightProfile.solve(flat(1000, 64), fixed, RISE), "10 m in 100 m at 2.5 %");
    }

    @Test
    void aLowRiseIsClimbedNotDugThrough() {
        double[] ground = flat(4000, 64);
        for (int i = 1000; i < 3000; i++) {
            ground[i] = 76;
        }
        assertEquals(76, solve(ground)[2000], 0.3);
    }

    @Test
    void neverSteeperThanAsked() {
        Random random = new Random(3);
        double[] ground = new double[3000];
        double[] fixed = HeightProfile.free(3000);
        for (int i = 0; i < ground.length; i++) {
            ground[i] = 64 + random.nextInt(60);
        }
        fixed[0] = 70.3;
        fixed[1500] = 95.8;
        double[] line = HeightProfile.solve(ground, fixed, RISE);
        for (int i = 1; i < line.length; i++) {
            assertTrue(Math.abs(line[i] - line[i - 1]) <= RISE + 1e-9, "at " + i);
        }
        assertEquals(95.8, line[1500], 1e-9);
    }

    @Test
    void anyRouteOverAnyGroundCanBeLaid() {
        Random random = new Random(7);
        for (int round = 0; round < 200; round++) {
            DesignClass type = DesignClass.values()[round % DesignClass.values().length];
            List<AlignPoint> points = new ArrayList<>();
            double heading = random.nextDouble() * 6;
            double x = 0;
            double z = 0;
            for (int i = 0; i < 5; i++) {
                points.add(new AlignPoint(x, z, type.defaultRadius()));
                double leg = type.defaultRadius() * (3 + random.nextDouble() * 3);
                x += Math.cos(heading) * leg;
                z += Math.sin(heading) * leg;
                heading += (random.nextDouble() - 0.5) * 1.8;
            }
            Centreline line = AlignCompiler.compile(points, type).centreline();
            double[] ground = new double[(int) Math.ceil(line.length()) + 1];
            double h = 70;
            for (int i = 0; i < ground.length; i++) {
                h += (random.nextDouble() - 0.5) * 4;
                ground[i] = Math.floor(h);
            }
            List<TrackPath> pieces = RoutePieces.plan(line, ground, HeightProfile.free(ground.length), 1);
            assertNotNull(pieces, "round " + round + " " + type);
            RailMap map = new RailMap();
            for (int i = 0; i < pieces.size(); i++) {
                RailMap.Laid laid = map.lay(pieces.get(i));
                assertNull(laid.refusal(), "round " + round + " " + type + " piece " + i + " of " + pieces.size() + ", " + pieces.get(i).length() + " m");
            }
            assertEquals(pieces.size(), map.connected(0).size(), "round " + round + " joined up");
        }
    }
}

package com.wf.combinedassault.walker;

import org.junit.jupiter.api.Test;

import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class GaitTest {
    private static final double FAR = 12_000_000;
    private static final GaitSpec QUAD = new GaitSpec(new double[]{1.5, 1.5, -1.5, -1.5}, new double[]{-2, 2, -2, 2},
            new double[]{1.5, 1.5, -1.5, -1.5}, new double[]{-1.4, 1.4, -1.4, 1.4},
            new int[]{0, 1, 2, 3}, new int[]{0, 1, 1, 0}, 0.08, 2.4, 2.2, 2.5, 0.35, 0.3, 6, 14, 3.87, 2.3, 2.05, 2.05, 0.75);
    private static final GaitSpec SPIDER = new GaitSpec(new double[]{1.76, -1.76, 2.85, -2.85, 2.85, -2.85, 1.76, -1.76},
            new double[]{2.43, 2.43, 0.93, 0.93, -0.93, -0.93, -2.43, -2.43},
            new double[]{0.71, -0.71, 1.14, -1.14, 1.14, -1.14, 0.71, -0.71},
            new double[]{0.97, 0.97, 0.37, 0.37, -0.37, -0.37, -0.97, -0.97},
            new int[]{0, 2, 1, 3, 2, 0, 3, 1}, new int[]{0, 1, 1, 0, 0, 1, 1, 0}, 0.08, 4.4, 3.5, 3.5, 0.35, 0.3, 8, 14, 7, 2.3, 4, 1.7, 0.75);
    private static final GaitSpec BIPED = new GaitSpec(new double[]{1, -1}, new double[]{0, 0},
            new double[]{1, -1}, new double[]{0, 0},
            new int[]{0, 1}, new int[]{0, 1}, 1, 3.2, 2.6, 2.5, 0.4, 0.35, 6, 14, 3.65, 2.55, 2, 2, 0.75);

    private static Terrain terrain(IntBinaryOperator height) {
        return (x, y, z) -> y < height.applyAsInt(x - (int) FAR, z) ? y + 1 : Double.NaN;
    }

    private static final Terrain FLAT = terrain((x, z) -> 0);

    private static final class Walk {
        final GaitSpec spec;
        final Gait gait;
        final Terrain tops;
        double x = FAR, z = 0.5, yaw;
        double maxTrail, maxClip, maxLoadStep, maxHeightStep;
        int minPlanted = Integer.MAX_VALUE, steps;

        Walk(GaitSpec spec, Terrain tops) {
            this.spec = spec;
            this.tops = tops;
            gait = new Gait(spec);
            gait.place(x, 0, z, 0, tops);
        }

        Walk run(int ticks, double speed, double yawRate) {
            int legs = spec.legs();
            for (int t = 0; t < ticks; t++) {
                double[] px = new double[legs], py = new double[legs], pz = new double[legs], load = new double[legs];
                boolean[] planted = new boolean[legs];
                for (int i = 0; i < legs; i++) {
                    px[i] = gait.footX(i);
                    py[i] = gait.footY(i);
                    pz[i] = gait.footZ(i);
                    load[i] = gait.load(i);
                    planted[i] = !gait.airborne(i);
                }
                double height = gait.height();
                boolean stepping = gait.stepping();
                double vx = -Math.sin(Math.toRadians(yaw)) * speed, vz = Math.cos(Math.toRadians(yaw)) * speed;
                double allowed = gait.allowed();
                x += vx * allowed;
                z += vz * allowed;
                yaw += yawRate * allowed;
                gait.tick(x, z, yaw, vx, vz, yawRate, Math.abs(speed), tops);
                steps += gait.stepping() && !stepping ? 1 : 0;
                double sum = 0;
                int down = 0;
                for (int i = 0; i < legs; i++) {
                    sum += gait.load(i);
                    maxLoadStep = Math.max(maxLoadStep, Math.abs(gait.load(i) - load[i]));
                    if (gait.airborne(i)) {
                        assertEquals(0, gait.load(i), 1e-9);
                        double ground = Double.NEGATIVE_INFINITY;
                        for (int y = -8; y < 40; y++) {
                            double top = tops.top((int) Math.floor(gait.footX(i)), y, (int) Math.floor(gait.footZ(i)));
                            ground = Double.isNaN(top) ? ground : top;
                        }
                        maxClip = Math.max(maxClip, ground - gait.footY(i));
                        continue;
                    }
                    down++;
                    if (planted[i]) {
                        assertEquals(px[i], gait.footX(i), 0, "planted foot skated");
                        assertEquals(py[i], gait.footY(i), 0);
                        assertEquals(pz[i], gait.footZ(i), 0);
                    }
                    double a = Math.toRadians(yaw);
                    double hx = x + spec.homeX()[i] * Math.cos(a) - spec.homeZ()[i] * Math.sin(a);
                    double hz = z + spec.homeX()[i] * Math.sin(a) + spec.homeZ()[i] * Math.cos(a);
                    maxTrail = Math.max(maxTrail, Math.hypot(gait.footX(i) - hx, gait.footZ(i) - hz));
                }
                assertEquals(1, sum, 1e-9);
                minPlanted = Math.min(minPlanted, down);
                maxHeightStep = Math.max(maxHeightStep, Math.abs(gait.height() - height));
            }
            return this;
        }

        @Override
        public String toString() {
            return String.format("z %.2f yaw %.1f h %.2f trail %.2f clip %.3f dLoad %.2f dHeight %.2f planted %d", z, yaw,
                    gait.height(), maxTrail, maxClip, maxLoadStep, maxHeightStep, minPlanted);
        }
    }

    private static Walk report(String name, Walk walk) {
        System.out.println("GAIT " + name + ": " + walk);
        return walk;
    }

    @Test
    void walksAndTrotsOnTheFlatAtFullSpeed() {
        Walk slow = report("quad walk", new Walk(QUAD, FLAT).run(400, 0.07, 0));
        assertEquals(28.5, slow.z, 0.3);
        assertEquals(3, slow.minPlanted);
        Walk fast = report("quad trot", new Walk(QUAD, FLAT).run(400, 0.19, 0));
        assertEquals(76.5, fast.z, 0.3);
        assertEquals(2, fast.minPlanted);
        Walk biped = report("biped", new Walk(BIPED, FLAT).run(400, 0.25, 0));
        assertEquals(100.5, biped.z, 0.3);
        assertEquals(1, biped.minPlanted);
        for (Walk walk : new Walk[]{slow, fast, biped}) {
            assertTrue(walk.maxTrail <= walk.spec.extent(), walk.toString());
            assertTrue(walk.maxLoadStep < 0.6, walk.toString());
        }
    }

    @Test
    void climbsAndDescendsOneToOneStairs() {
        Terrain up = terrain((x, z) -> Math.clamp(z - 6, 0, 20));
        Terrain down = terrain((x, z) -> -Math.clamp(z - 6, 0, 6));
        for (GaitSpec spec : new GaitSpec[]{QUAD, BIPED}) {
            Walk climb = report("stairs up", new Walk(spec, up).run(800, 0.12, 0));
            assertEquals(20, climb.gait.height(), 1e-6);
            assertTrue(climb.maxClip <= 0.02, climb.toString());
            Walk descend = report("stairs down", new Walk(spec, down).run(600, 0.12, 0));
            assertEquals(-6, descend.gait.height(), 1e-6);
            assertTrue(descend.maxClip <= 0.02, descend.toString());
        }
    }

    @Test
    void slopeFollowsTheStairs() {
        Walk climb = new Walk(QUAD, terrain((x, z) -> Math.clamp(z - 6, 0, 200))).run(500, 0.12, 0);
        assertEquals(1, climb.gait.slope(QUAD.homeZ()), 0.35);
        assertEquals(0, climb.gait.slope(QUAD.homeX()), 0.35);
    }

    @Test
    void crossesATrenchAndStopsAtAChasmAndAWall() {
        Terrain trench = terrain((x, z) -> z == 8 ? -30 : 0);
        Terrain chasm = terrain((x, z) -> z >= 8 && z < 20 ? -30 : 0);
        Terrain wall = terrain((x, z) -> z >= 8 ? 5 : 0);
        for (GaitSpec spec : new GaitSpec[]{QUAD, BIPED}) {
            assertTrue(report("trench", new Walk(spec, trench).run(400, 0.12, 0)).z > 40);
            Walk edge = report("chasm", new Walk(spec, chasm).run(400, 0.12, 0));
            assertTrue(edge.z < 9 && edge.z > 3, edge.toString());
            Walk blocked = report("wall", new Walk(spec, wall).run(400, 0.12, 0));
            assertTrue(blocked.z > 3 && blocked.gait.height() == 0, blocked.toString());
            double stopped = blocked.z;
            assertTrue(report("back off", blocked.run(60, -0.12, 0)).z < stopped - 5, "backs away from the wall");
        }
    }

    @Test
    void walksOffASteepSpawn() {
        Walk climb = report("steep spawn", new Walk(QUAD, terrain((x, z) -> z)).run(400, 0.12, 0));
        assertTrue(climb.z > 12, climb.toString());
    }

    @Test
    void speedsUpWithoutStumbling() {
        GaitSpec spec = new GaitSpec(QUAD.homeX(), QUAD.homeZ(), QUAD.hipX(), QUAD.hipZ(), QUAD.walk(), QUAD.trot(), 0.08, 4, 2.6, 2.5, 0.35, 0.3, 8, 14, 3.87, 2.3, 2.05, 2.05, 0.75);
        Gait gait = new Gait(spec);
        gait.place(FAR, 0, 0.5, 0, FLAT);
        double z = 0.5, slowest = 1;
        for (int t = 1; t <= 80; t++) {
            double speed = Math.min(0.25, t * 0.01);
            gait.tick(FAR, z, 0, 0, speed, 0, 0.25, FLAT);
            double allowed = gait.allowed();
            slowest = Math.min(slowest, allowed);
            z += speed * allowed;
        }
        System.out.println("GAIT speed up: slowest " + slowest + " z " + z);
        assertTrue(slowest > 0.8, "held back to " + slowest);
    }

    @Test
    void feetNeverSnap() {
        GaitSpec spec = new GaitSpec(QUAD.homeX(), QUAD.homeZ(), QUAD.hipX(), QUAD.hipZ(), QUAD.walk(), QUAD.trot(), 0.08, 4, 2.6, 2.5, 0.35, 0.3, 8, 14, 3.87, 2.3, 2.05, 2.05, 0.75);
        for (Terrain tops : new Terrain[]{FLAT, terrain((x, z) -> Math.clamp(z - 12, 0, 60))}) {
            for (double speed : new double[]{0.07, 0.15, 0.25}) {
                Walk walk = new Walk(spec, tops);
                double[][] at = new double[4][3], moved = new double[4][3];
                double jolt = 0;
                for (int t = 0; t < 400; t++) {
                    walk.run(1, speed, 0);
                    for (int i = 0; i < 4; i++) {
                        double[] now = {walk.gait.footX(i), walk.gait.footY(i), walk.gait.footZ(i)};
                        double sum = 0;
                        for (int k = 0; k < 3; k++) {
                            double step = now[k] - at[i][k];
                            sum += (step - moved[i][k]) * (step - moved[i][k]);
                            moved[i][k] = step;
                        }
                        at[i] = now;
                        if (t>=2 && Math.sqrt(sum) > 0.65) System.out.printf("JOLT v%.2f t%d leg%d p%.2f y%.2f z%.2f moved %.2f %.2f %.2f apex %.2f from %.2f to %.2f,%.2f ticks %.1f hang %b%n", speed, t, i, walk.gait.foot(i).progress, now[1], now[2], moved[i][0], moved[i][1], moved[i][2], walk.gait.foot(i).step().apex(), walk.gait.foot(i).step().fromY(), walk.gait.foot(i).step().toY(), walk.gait.foot(i).step().toZ(), walk.gait.foot(i).step().ticks(), walk.gait.foot(i).hanging);
                        jolt = t < 2 ? 0 : Math.max(jolt, Math.sqrt(sum));
                    }
                }
                assertTrue(jolt < 0.65, "speed " + speed + ": foot speed jumps " + jolt + " in a tick");
            }
        }
    }

    @Test
    void climbsAtFullSpeedFromAnyStart() {
        GaitSpec spec = new GaitSpec(QUAD.homeX(), QUAD.homeZ(), QUAD.hipX(), QUAD.hipZ(), QUAD.walk(), QUAD.trot(), 0.08, 4, 2.6, 2.5, 0.35, 0.3, 8, 14, 3.87, 2.3, 2.05, 2.05, 0.75);
        Terrain stairs = terrain((x, z) -> Math.clamp(z - 12, 0, 20));
        int stuck = 0, runs = 0, slowest = 0;
        for (int start = 0; start < 24; start++) {
            for (double yaw : new double[]{0, 4, -9, 20}) {
                Walk walk = new Walk(spec, stairs);
                walk.z = 0.5 + start / 12.0;
                walk.x += start * 0.37 % 1;
                walk.yaw = yaw;
                walk.gait.place(walk.x, 0, walk.z, yaw, stairs);
                int ticks = 0;
                while (walk.z < 36 && ticks < 900) {
                    walk.run(20, 0.25, 0);
                    ticks += 20;
                }
                runs++;
                stuck += walk.z < 36 ? 1 : 0;
                slowest = Math.max(slowest, ticks);
            }
        }
        System.out.println("GAIT full speed stairs: stuck " + stuck + "/" + runs + " slowest " + slowest);
        assertEquals(0, stuck);
    }

    @Test
    void climbsTwoBlockLedgesAndSideSlopes() {
        Terrain ledges = terrain((x, z) -> 2 * Math.clamp(Math.floorDiv(z - 6, 4), 0, 8));
        Terrain side = terrain((x, z) -> x + Math.clamp((z - 6) / 2, 0, 12));
        for (GaitSpec spec : new GaitSpec[]{QUAD, BIPED, SPIDER}) {
            assertTrue(report("ledges", new Walk(spec, ledges).run(900, 0.12, 0)).gait.height() > 15.9);
            assertTrue(report("side slope", new Walk(spec, side).run(900, 0.12, 0)).z > 60);
        }
    }

    @Test
    void aSpiderStepsOverWallsAndCarriesLegsWithoutGround() {
        Terrain wall = terrain((x, z) -> z >= 10 && z < 12 ? 3 : 0);
        Terrain ridge = terrain((x, z) -> z >= 10 && x > 2 ? -20 : 0);
        assertTrue(report("wall", new Walk(SPIDER, wall).run(500, 0.2, 0)).z > 40);
        assertTrue(report("ridge", new Walk(SPIDER, ridge).run(500, 0.2, 0)).z > 40);
    }

    @Test
    void turnsOnTheSpot() {
        for (GaitSpec spec : new GaitSpec[]{QUAD, BIPED}) {
            Walk turn = report("turn", new Walk(spec, FLAT).run(180, 0, 2));
            assertEquals(360, turn.yaw, 1);
            assertTrue(turn.maxTrail <= spec.extent(), turn.toString());
        }
    }

    @Test
    void feetComeHomeAndRestAfterStopping() {
        for (Terrain tops : new Terrain[]{FLAT, terrain((x, z) -> Math.floorMod(x * 7 + z * 13, 5) == 0 ? 1 : 0)}) {
            for (GaitSpec spec : new GaitSpec[]{QUAD, BIPED}) {
                Walk walk = new Walk(spec, tops).run(157, 0.12, 1).run(100, 0, 0);
                int settled = walk.steps;
                walk.run(200, 0, 0);
                assertEquals(settled, walk.steps, "steps at rest");
                assertFalse(walk.gait.stepping());
            }
        }
    }

    @Test
    void rejectsLayoutsThatCannotWalk() {
        assertThrows(IllegalArgumentException.class, () -> new GaitSpec(new double[]{1, -1}, new double[2], new double[]{1, -1}, new double[2], new int[2],
                new int[]{0, 1}, 1, 3, 2, 1, 0.4, 0.3, 6, 14, 3.65, 2.55, 2, 2, 0.75));
        assertThrows(IllegalArgumentException.class, () -> new GaitSpec(new double[]{1, -1}, new double[2], new double[]{1, -1}, new double[2],
                new int[]{0, 1}, new int[]{0, 1}, 1, 3, 1.5, 1, 0.4, 0.3, 6, 14, 3.65, 2.55, 2, 2, 0.75));
    }
}

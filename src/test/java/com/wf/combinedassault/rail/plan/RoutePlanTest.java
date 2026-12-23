package com.wf.combinedassault.rail.plan;

import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.wflib.rail.api.AlignPoint;
import com.wf.wflib.rail.api.Alignment;
import com.wf.wflib.rail.api.DesignClass;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class RoutePlanTest {

    private static final double GROUND = 64;

    /** Map clicks fall on whole blocks, track on halves. */
    @Test
    void meetsARouteBesideTheEndOfTheTrack() {
        for (double aside : new double[] {-3, -0.5, 0, 0.5, 1, 3}) {
            for (double angle : new double[] {-0.1, 0, 0.1}) {
                List<TrackPath> pieces = RoutePlan.from(new Pose(aside, GROUND, 50.5, Math.PI / 2 + angle, 0), route(100, 0), (x, z) -> GROUND);
                String of = aside + " aside, " + angle + " rad: ";
                assertNotNull(pieces, of);
                laid(pieces, of);
            }
        }
    }

    @Test
    void reachesTheHeightsSet() {
        for (double[] climb : new double[][] {{60, 1}, {80, 1}, {100, 2}, {150, 3}, {200, 4}, {60, -1}}) {
            List<TrackPath> pieces = RoutePlan.from(new Pose(0.5, GROUND, 50.5, Math.PI / 2, 0), route(climb[0], climb[1]), (x, z) -> GROUND);
            String of = climb[1] + " up in " + climb[0] + ": ";
            assertNotNull(pieces, of);
            laid(pieces, of);
            TrackSample s = new TrackSample();
            double nearest = Double.POSITIVE_INFINITY;
            double y = 0;
            for (TrackPath piece : pieces) {
                for (double at = 0; at <= piece.length(); at += 0.25) {
                    piece.sample(at, s);
                    if (Math.abs(s.z - 50 - climb[0]) < nearest) {
                        nearest = Math.abs(s.z - 50 - climb[0]);
                        y = s.y;
                    }
                }
            }
            assertEquals(GROUND + climb[1], y, 0.05, of);
        }
        assertNull(RoutePlan.from(new Pose(0.5, GROUND, 50.5, Math.PI / 2, 0), route(60, 3), (x, z) -> GROUND), "5 in 100");
    }

    @Test
    void heightsAreReachedOnBendsToo() {
        Random random = new Random(3);
        for (int round = 0; round < 200; round++) {
            List<AlignPoint> points = new ArrayList<>();
            double heading = Math.PI / 2;
            double x = 0;
            double z = 0;
            for (int i = 0; i < 5; i++) {
                points.add(new AlignPoint(x, z, 120, i == 0 ? AlignPoint.GROUND : GROUND + random.nextInt(5)));
                double leg = 400 + random.nextDouble() * 200;
                x += Math.cos(heading) * leg;
                z += Math.sin(heading) * leg;
                heading += (random.nextDouble() - 0.5) * 1.8;
            }
            List<TrackPath> pieces = RoutePlan.from(new Pose(0.5, GROUND, 0.5, Math.PI / 2, 0), route(points), (px, pz) -> GROUND);
            assertNotNull(pieces, "round " + round);
            laid(pieces, "round " + round + ": ");
        }
    }

    private static void laid(List<TrackPath> pieces, String of) {
        RailMap map = new RailMap();
        for (int i = 0; i < pieces.size(); i++) {
            assertNull(map.lay(pieces.get(i)).refusal(), of + "piece " + i + " of " + pieces.size());
        }
        assertEquals(pieces.size(), map.connected(0).size(), of + "joined up");
    }

    private static Alignment route(double half, double up) {
        return route(List.of(new AlignPoint(0, 50, 120), new AlignPoint(0, 50 + half, 120, GROUND + up), new AlignPoint(0, 50 + 2 * half, 120, GROUND)));
    }

    private static Alignment route(List<AlignPoint> points) {
        return new Alignment(UUID.randomUUID(), "", UUID.randomUUID(), null, DesignClass.BRANCH, 0, points);
    }
}

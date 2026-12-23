package com.wf.combinedassault.rail.map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BladesTest {

    /** Trunk toward +x, straight on, right (+z) and left. */
    private static RailMap map(boolean away) {
        RailMap map = new RailMap();
        Pose at = new Pose(40, 64, 0, 0, 0);
        lay(map, new Pose(0, 64, 0, 0, 0), at);
        for (Pose to : new Pose[] {new Pose(90, 64, 0, 0, 0), new Pose(90, 64, 12, 0.48, 0), new Pose(90, 64, -12, -0.48, 0)}) {
            if (away) {
                lay(map, at, to);
            } else {
                lay(map, to.turned(), at.turned());
            }
        }
        return map;
    }

    private static void lay(RailMap map, Pose from, Pose to) {
        assertEquals(null, map.lay(RailMap.toPose(from, to).orElseThrow()).refusal());
    }

    @Test
    void onlyInnerRailsMoveAndOneWayLiesClosed() {
        for (boolean away : new boolean[] {true, false}) {
            RailMap map = map(away);
            int node = map.switchNear(40, 64, 0, 1);
            int[] ends = map.net().switchEnds(node);
            assertEquals(4, ends.length);
            for (int round = 1; round < ends.length; round++) {
                map.throwSwitch(node);
                int set = way(map, map.net().selected(node, ends[0]));
                for (int i = 1; i < ends.length; i++) {
                    int leg = way(map, ends[i]);
                    for (boolean right : new boolean[] {false, true}) {
                        double length = Blades.length(map, node, ends[i], right);
                        String of = "leg " + leg + (right ? " right" : " left") + ", set " + set + ", away " + away;
                        if (leg == (right ? 1 : -1)) {
                            assertEquals(0, length, of);
                        } else {
                            assertTrue(length > 2 && length < 20, of + ": " + length);
                            assertEquals(right ? set <= leg : set >= leg, Blades.closed(map, node, ends[i], right), of);
                        }
                    }
                }
            }
        }
    }

    @Test
    void plainTrackHasNone() {
        RailMap map = new RailMap();
        Pose at = new Pose(40, 64, 0, 0, 0);
        lay(map, new Pose(0, 64, 0, 0, 0), at);
        lay(map, at, new Pose(90, 64, 0, 0, 0));
        assertEquals(-1, map.switchNear(40, 64, 0, 1));
        assertFalse(map.net().switchEnds(map.net().to(0)).length > 0);
    }

    private static int way(RailMap map, int leg) {
        var s = new com.wf.combinedassault.rail.geom.TrackSample();
        Blades.sample(map, leg, 30, s);
        return Math.abs(s.z) < 0.5 ? 0 : s.z > 0 ? 1 : -1;
    }
}

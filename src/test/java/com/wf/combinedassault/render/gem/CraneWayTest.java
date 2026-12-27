package com.wf.combinedassault.render.gem;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraneWayTest {

    private static final float HOOK = 3.5f;
    private static final Vector3f REAR = new Vector3f(0, HOOK, -6);
    private static final Vector3f FRONT = new Vector3f(0, HOOK, 6);

    private static CraneWay hall() {
        return new CraneWay(HOOK, new Vector3f(-3.7f, 0, -6.5f), new Vector3f(3.7f, 0, 6.5f));
    }

    private static Vector3f[] block(float x0, float x1, float z0, float z1, float y0, float y1) {
        List<Vector3f> out = new ArrayList<>();
        for (float x = x0; x <= x1 + 1e-3f; x += 0.08f) {
            for (float z = z0; z <= z1 + 1e-3f; z += 0.08f) {
                for (float y = y0; y <= y1 + 1e-3f; y += 0.08f) {
                    out.add(new Vector3f(x, y, z));
                }
                out.add(new Vector3f(x, y1, z));
            }
        }
        return out.toArray(Vector3f[]::new);
    }

    @Test
    void goesStraightOverWhatIsLowerThanTheHook() {
        CraneWay way = hall();
        way.build(block(-1.5f, 1.5f, -4, 4, 1, HOOK - 0.1f));
        CraneWay.Route route = way.way(REAR, FRONT);
        assertNotNull(route);
        assertEquals(2, route.corners().size());
        assertEquals(0, route.at(0.5f, new Vector3f()).distance(0, HOOK, 0), 1e-4f);
    }

    @Test
    void goesRoundWhatIsHigher() {
        CraneWay way = hall();
        Vector3f[] turret = block(-1, 1, -1, 1, 2, HOOK + 0.4f);
        way.build(turret);
        CraneWay.Route route = way.way(REAR, FRONT);
        assertNotNull(route);
        assertEquals(0, route.at(1, new Vector3f()).distance(FRONT), 1e-4f);
        for (int s = 0; s <= 400; s++) {
            Vector3f at = route.at(s / 400f, new Vector3f());
            assertFalse(CraneWay.over(turret, at), "in the turret at " + at);
        }
    }

    @Test
    void bridgeDoesNotPassAnAerialAnywhere() {
        CraneWay way = hall();
        way.build(block(1.5f, 1.5f, -2, -2, 2, HOOK + 1.2f));
        assertNull(way.way(REAR, FRONT));
        assertNotNull(way.way(REAR, new Vector3f(0, HOOK, -4)));
        assertNotNull(way.way(FRONT, new Vector3f(0, HOOK, 0)));
    }

    @Test
    void standsNextToWhatIsUnderIt() {
        CraneWay way = hall();
        way.build(block(-1.5f, 1.5f, -5.9f, 0, 1, HOOK + 0.6f));
        assertFalse(way.straight(REAR, REAR));
        Vector3f aside = way.nearest(REAR);
        assertNotNull(aside);
        assertTrue(way.straight(aside, aside));
        assertTrue(aside.distance(REAR) < 1);
    }

    @Test
    void copyKeepsWhatWasBuiltThen() {
        CraneWay way = hall(), before = way.copy();
        way.build(block(-3.7f, 3.7f, 0, 0, 2, HOOK + 0.4f));
        assertNull(way.way(REAR, FRONT));
        assertNotNull(before.way(REAR, FRONT));
    }

    @Test
    void loadMayCrossFromOneSideOnly() {
        CraneWay way = hall();
        way.build(block(-1, 1, -4, 0, 1, 3));
        Vector3f grip = new Vector3f(0, 2, 3);
        List<Vector3f[]> load = List.<Vector3f[]>of(block(-0.5f, 0.5f, 2.5f, 3.5f, 0.5f, 2));
        CraneWay.Route rear = way.way(REAR, grip), front = way.way(FRONT, grip);
        assertNotNull(rear);
        assertNotNull(front);
        assertEquals(1, way.depth(rear, load, grip), 0.1f);
        assertEquals(0, way.depth(front, load, grip), 1e-4f);
    }

    @Test
    void partHigherThanItsGripFoulsTheTrolley() {
        Vector3f grip = new Vector3f(0, 2, 0);
        assertFalse(CraneWay.fouls(block(0.4f, 0.5f, 0, 0, 1, 2.5f), grip));
        assertTrue(CraneWay.fouls(block(0.4f, 0.5f, 0, 0, 1, 2.6f), grip));
        assertTrue(CraneWay.fouls(block(2, 2, 0, 0, 1, 3), grip));
        assertFalse(CraneWay.fouls(block(2, 2, 1, 1, 1, 3), grip));
    }
}

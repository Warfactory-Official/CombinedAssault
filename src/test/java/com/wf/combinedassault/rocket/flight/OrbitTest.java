package com.wf.combinedassault.rocket.flight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class OrbitTest {

    @Test
    void cleanCutoffIsAFullLowOrbit() {
        Orbit orbit = Orbit.of(20_000, Orbit.SPEED, 0, 0, 0);
        assertNotNull(orbit);
        assertEquals(Orbit.Tier.LEO, orbit.tier());
        assertEquals(1, orbit.fuel(), 1e-9);
        assertEquals(0, orbit.heading(), 1e-9);
    }

    @Test
    void sloppyCutoffCostsFuel() {
        assertEquals(0.5, Orbit.of(3000, 0, 0, Orbit.SPEED - 30, 0).fuel(), 1e-9);
        assertEquals(0.5, Orbit.of(3000, Orbit.SPEED, 30, 0, 0).fuel(), 1e-9);
        assertEquals(Math.PI / 2, Orbit.of(3000, 0, 0, Orbit.SPEED, 0).heading(), 1e-9);
    }

    @Test
    void upperStageTrimsOnlySoMuch() {
        assertEquals(1, Orbit.of(3000, Orbit.SPEED, 15, 0, 15).fuel(), 1e-9);
        assertEquals(1 - 20 / Orbit.SPARE, Orbit.of(3000, Orbit.SPEED, 40, 0, 500).fuel(), 1e-9);
    }

    @Test
    void lowSlowOrDivingIsNoOrbit() {
        assertNull(Orbit.of(Orbit.EDGE - 1, Orbit.SPEED, 0, 0, 0));
        assertNull(Orbit.of(3000, Orbit.SPEED - Orbit.SPARE, 0, 0, 0));
        assertNull(Orbit.of(3000, Orbit.SPEED, -Orbit.SPARE, 0, 0));
        assertNull(Orbit.of(30_000, 0, 0, 0, Orbit.TRIM));
    }

    @Test
    void speedBuysTheHigherClasses() {
        assertEquals(Orbit.Tier.LEO, Orbit.of(3000, 420, 0, 0, 0).tier());
        assertEquals(Orbit.Tier.MEO, Orbit.of(3000, 430, 0, 0, 0).tier());
        assertEquals(Orbit.Tier.HEO, Orbit.of(3000, 530, 0, 0, 0).tier());
    }
}

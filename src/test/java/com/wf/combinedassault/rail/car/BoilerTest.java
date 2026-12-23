package com.wf.combinedassault.rail.car;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoilerTest {

    private static final class Stores implements Boiler.Feed {
        int coal;
        int water;

        Stores(int coal, int water) {
            this.coal = coal;
            this.water = water;
        }

        @Override
        public int fuel() {
            return coal-- > 0 ? 1600 : 0;
        }

        @Override
        public boolean water(int mb) {
            if (water < mb) {
                return false;
            }
            water -= mb;
            return true;
        }
    }

    private static Boiler run(Boiler boiler, Stores stores, int ticks, float throttle) {
        for (int i = 0; i < ticks; i++) {
            boiler.tick(true, throttle, stores);
        }
        return boiler;
    }

    @Test
    void raisesFullPressureFromCold() {
        Stores stores = new Stores(64, 12000);
        assertTrue(run(new Boiler(), stores, 2700, 0).pressure() > 15.5F);
        assertTrue(stores.coal >= 48 && stores.water > 7000, stores.coal + " coal, " + stores.water + " mB");
    }

    @Test
    void fullThrottleOutrunsTheFire() {
        Boiler boiler = new Boiler();
        boiler.setPressure(Boiler.FULL);
        assertTrue(run(boiler, new Stores(64, 12000), 1200, 1).pressure() < 13);
    }

    @Test
    void burnsNothingWithoutWater() {
        Stores stores = new Stores(20, 0);
        assertTrue(run(new Boiler(), stores, 1000, 0).pressure() < 0.05F);
        assertEquals(19, stores.coal);
    }
}

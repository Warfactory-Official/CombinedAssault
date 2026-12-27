package com.wf.combinedassault.vehicle.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CockpitInputTest {

    @Test
    void keysTurnTheWheelAndReleaseRecentres() {
        CockpitInput c = new CockpitInput();
        for (int i = 0; i < 3; i++) {
            c.tickWheel(false, true, true, true, 0, 0.2F);
        }
        assertEquals(0.6F, c.wheel, 1e-6);
        for (int i = 0; i < 5; i++) {
            c.tickWheel(false, false, true, true, 0, 0.2F);
        }
        assertEquals(0, c.wheel, 1e-6);
    }

    @Test
    void mouseWheelHoldsAfterKeysRelease() {
        CockpitInput c = new CockpitInput();
        c.wheelMouse(60 / 0.15);
        assertEquals(1, c.wheel, 1e-6);
        c.tickWheel(false, false, true, true, 0, 0.2F);
        assertEquals(1, c.wheel, 1e-6);
    }

    @Test
    void leavingTheSeatZeroesTheWheel() {
        CockpitInput c = new CockpitInput();
        c.wheelMouse(100);
        c.tickWheel(false, false, false, false, 0, 0);
        assertEquals(0, c.wheel);
    }

    @Test
    void wheelFadeFollowsLock() {
        CockpitInput c = new CockpitInput();
        c.tickWheel(false, false, true, true, 0.5F, 0.2F);
        assertTrue(c.wheelFade > 0);
        for (int i = 0; i < 200; i++) {
            c.tickWheel(false, false, true, true, 0, 0.2F);
        }
        assertEquals(0, c.wheelFade);
    }

    @Test
    void takingTheCockpitDropsOldTravelAndStickRecentres() {
        CockpitInput c = new CockpitInput();
        c.heliMouse(100, 100);
        c.tickPilot(true);
        ControlUnit to = new ControlUnit();
        c.takeHeli(to, 4, 4, false);
        assertEquals(0, to.stickX);
        c.stickMouse(100, 0);
        float x = c.stickX;
        c.tickPilot(true);
        assertEquals(x * 0.8F, c.stickX, 1e-6);
    }

    @Test
    void heliTravelIsSpentInOneTickUpToTheTopRate() {
        CockpitInput c = new CockpitInput();
        ControlUnit to = new ControlUnit();
        c.heliMouse(1 / 0.15, 0);
        c.heliMouse(1 / 0.15, 600);
        c.takeHeli(to, 4, 4, false);
        assertEquals(0.5F, to.stickX, 1e-5);
        assertEquals(1, to.stickY);
        c.takeHeli(to, 4, 4, false);
        assertEquals(0, to.stickX);
        assertEquals(0, to.stickY);
    }

    @Test
    void freeLookHoldsTheHelicopter() {
        CockpitInput c = new CockpitInput();
        ControlUnit to = new ControlUnit();
        c.heliMouse(50, 50);
        c.takeHeli(to, 4, 4, true);
        assertEquals(0, to.stickX);
        assertEquals(0, to.stickY);
    }
}

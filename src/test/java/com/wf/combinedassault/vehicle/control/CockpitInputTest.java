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
    void takingTheCockpitSeedsFromTheHullAndStickRecentres() {
        CockpitInput c = new CockpitInput();
        c.tickPilot(true, 12, 90);
        assertEquals(12, c.heliPitch);
        assertEquals(90, c.heliHeading);
        c.stickMouse(100, 0);
        float x = c.stickX;
        c.tickPilot(true, 0, 0);
        assertEquals(x * 0.8F, c.stickX, 1e-6);
        assertEquals(12, c.heliPitch);
    }

    @Test
    void heliHeadingLeadsHullByAtMostSixtyDegrees() {
        CockpitInput c = new CockpitInput();
        c.heliMouse(600, 0, 10);
        assertEquals(70, c.heliHeading, 1e-3);
    }
}

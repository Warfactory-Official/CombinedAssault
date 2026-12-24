package com.wf.combinedassault.vehicle.pose;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeatPosesTest {

    @Test
    void neckStopsAtItsLimitAndNeverJumps() {
        assertEquals(40, SeatPoses.neck(40));
        assertEquals(-75, SeatPoses.neck(-120));
        assertEquals(0, SeatPoses.neck(180));
        for (int yaw = -180; yaw < 180; yaw++) {
            assertTrue(Math.abs(SeatPoses.neck(yaw + 1) - SeatPoses.neck(yaw)) <= 2, "jump at " + yaw);
        }
    }
}

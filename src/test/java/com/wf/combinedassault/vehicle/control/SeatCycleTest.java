package com.wf.combinedassault.vehicle.control;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SeatCycleTest {

    @Test
    void wrapsToSeatsBeforeTheCurrentOne() {
        assertEquals(0, SeatCycle.next(1, 4, seat -> seat == 0));
    }

    @Test
    void takesNearestFreeSeatAfterCurrent() {
        assertEquals(2, SeatCycle.next(0, 4, seat -> seat != 1));
    }

    @Test
    void noFreeSeatOrOnlyOwnReturnsNone() {
        assertEquals(-1, SeatCycle.next(1, 4, seat -> false));
        assertEquals(-1, SeatCycle.next(0, 1, seat -> true));
    }
}

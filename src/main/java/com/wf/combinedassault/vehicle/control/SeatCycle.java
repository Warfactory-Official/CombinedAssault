package com.wf.combinedassault.vehicle.control;

import java.util.function.IntPredicate;

public final class SeatCycle {

    public static final long DEBOUNCE_MS = 500;

    private SeatCycle() {
    }

    /** First free seat after {@code current}, wrapping; -1 when none. */
    public static int next(int current, int seats, IntPredicate free) {
        for (int step = 1; step < seats; step++) {
            int seat = (current + step) % seats;
            if (free.test(seat)) {
                return seat;
            }
        }
        return -1;
    }
}

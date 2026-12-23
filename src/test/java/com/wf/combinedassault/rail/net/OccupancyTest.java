package com.wf.combinedassault.rail.net;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OccupancyTest {

    @Test
    void overlapAndTouching() {
        Occupancy occ = new Occupancy();
        occ.occupy(7, 1, 2.0, 5.0);
        assertEquals(7, occ.occupant(1, 3.0, 4.0, -1));
        assertEquals(7, occ.occupant(1, 0.0, 2.5, -1));
        assertEquals(7, occ.occupant(1, 4.5, 9.0, -1));
        assertEquals(-1, occ.occupant(1, 0.0, 2.0, -1));
        assertEquals(-1, occ.occupant(1, 5.0, 8.0, -1));
        assertEquals(-1, occ.occupant(2, 0.0, 10.0, -1));
        assertEquals(-1, occ.occupant(1, 3.0, 4.0, 7));

        occ.occupy(8, 1, 5.0, 8.0);
        assertEquals(7, occ.occupant(1, 4.0, 6.0, -1));
        assertEquals(8, occ.occupant(1, 6.0, 7.0, -1));
        assertEquals(8, occ.occupant(1, 4.0, 6.0, 7));
        assertEquals(-1, occ.occupant(1, 5.0, 6.0, 8));
    }

    @Test
    void clearRemovesOnlyOwner() {
        Occupancy occ = new Occupancy();
        occ.occupy(7, 1, 2.0, 5.0);
        occ.occupy(8, 1, 5.0, 8.0);
        occ.occupy(7, 2, 0.0, 3.0);

        occ.clear(7);
        assertEquals(-1, occ.occupant(1, 2.0, 4.0, -1));
        assertEquals(8, occ.occupant(1, 5.0, 8.0, -1));
        assertEquals(-1, occ.occupant(2, 0.0, 3.0, -1));

        occ.clear(8);
        assertEquals(-1, occ.occupant(1, 0.0, 10.0, -1));
        occ.clear(99);
    }

    @Test
    void invalidSpansAndEdgesThrowNamingValue() {
        Occupancy occ = new Occupancy();
        IllegalArgumentException badEdge = assertThrows(IllegalArgumentException.class,
                () -> occ.occupy(1, -3, 0.0, 1.0));
        assertEquals(true, badEdge.getMessage().contains("-3"));
        IllegalArgumentException badSpan = assertThrows(IllegalArgumentException.class,
                () -> occ.occupy(1, 0, 5.0, 5.0));
        assertEquals(true, badSpan.getMessage().contains("5.0"));
        IllegalArgumentException reversed = assertThrows(IllegalArgumentException.class,
                () -> occ.occupy(1, 0, 4.0, 2.0));
        assertEquals(true, reversed.getMessage().contains("4.0"));
        IllegalArgumentException nan = assertThrows(IllegalArgumentException.class,
                () -> occ.occupant(0, 0.0, Double.NaN, -1));
        assertEquals(true, nan.getMessage().contains("NaN"));
    }
}

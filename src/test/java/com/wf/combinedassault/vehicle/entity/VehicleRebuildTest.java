package com.wf.combinedassault.vehicle.entity;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class VehicleRebuildTest {

    @Test
    void ridersReturnToTheirSeatsAndExtrasAreDropped() {
        List<AbstractVehicle.Seat> seats = new ArrayList<>(List.of(new AbstractVehicle.Seat(0, null), new AbstractVehicle.Seat(1, null)));
        VehicleRebuild.restoreRiders(seats, new int[]{7, 8, 9});
        assertEquals(7, seats.get(0).passengerId);
        assertEquals(8, seats.get(1).passengerId);
    }

    @Test
    void shrunkSeatListKeepsTheNewSeatsEmpty() {
        List<AbstractVehicle.Seat> seats = new ArrayList<>(List.of(new AbstractVehicle.Seat(0, null), new AbstractVehicle.Seat(1, null)));
        VehicleRebuild.restoreRiders(seats, new int[]{7});
        assertEquals(-1, seats.get(1).passengerId);
    }

    @Test
    void entryNamingNoSwitchablePartFailsTheBuild() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> VehicleRebuild.resolveEntries(Map.of(), List.of("hatch"), "ca:x"));
        assertTrue(e.getMessage().contains("hatch"));
        assertTrue(VehicleRebuild.resolveEntries(Map.of(), List.of(), "ca:x").isEmpty());
    }
}

package com.wf.combinedassault.vehicle.entity;

import com.wf.combinedassault.dynamics.part.SuspensionUnit;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What survives a data (re)build: riders per seat, part sync versions; plus the indexes derived from the new parts. */
final class VehicleRebuild {

    record Result(List<PartUnit<?>> parts, List<AbstractVehicle.Seat> seats, List<SuspensionUnit<?>> suspensions,
                  Map<String, PartUnit<?>> byId, List<SwitchableUnit<?>> entries) {}

    private VehicleRebuild() {
    }

    static Result continued(BaseVehicleData.PartUnitsAndSeats created, List<PartUnit<?>> replaced, int[] riders,
                            List<String> entryIds, Object vehicleId) {
        List<PartUnit<?>> parts = new ArrayList<>(created.partUnitMap().values());
        // Fresh holders restart at version 0 => tracking clients drop every update until it passes theirs.
        for (int i = 0; i < Math.min(replaced.size(), parts.size()); i++) {
            parts.get(i).getSyncData().continueFrom(replaced.get(i).getSyncData());
        }
        List<SuspensionUnit<?>> suspensions = new ArrayList<>();
        Map<String, PartUnit<?>> byId = new HashMap<>();
        for (PartUnit<?> part : parts) {
            byId.put(part.getId(), part);
            if (part instanceof SuspensionUnit<?> suspension) {
                suspensions.add(suspension);
            }
        }
        List<AbstractVehicle.Seat> seats = new ArrayList<>(created.seats());
        restoreRiders(seats, riders);
        return new Result(parts, seats, suspensions, byId, resolveEntries(byId, entryIds, vehicleId));
    }

    static void restoreRiders(List<AbstractVehicle.Seat> seats, int[] riders) {
        for (int i = 0; i < Math.min(riders.length, seats.size()); i++) {
            seats.get(i).passengerId = riders[i];
        }
    }

    static List<SwitchableUnit<?>> resolveEntries(Map<String, PartUnit<?>> byId, List<String> entryIds, Object vehicleId) {
        List<SwitchableUnit<?>> entries = new ArrayList<>();
        for (String entryId : entryIds) {
            if (!(byId.get(entryId) instanceof SwitchableUnit<?> switchable)) {
                throw new IllegalArgumentException(vehicleId + ": entry " + entryId + " is not a switchable part");
            }
            entries.add(switchable);
        }
        return List.copyOf(entries);
    }
}

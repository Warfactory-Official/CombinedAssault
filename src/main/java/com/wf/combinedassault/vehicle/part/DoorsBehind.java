package com.wf.combinedassault.vehicle.part;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Server: shuts the door or hatch a rider came through, and the one beside the seat taken. */
public final class DoorsBehind {

    /** Ticks an entry stays open for others on foot beside it. */
    public static final int WAIT = 100;
    private static final double BESIDE = 5;

    private final AbstractVehicle vehicle;
    /** Part id -> tick it shuts at the latest. */
    private final Map<String, Integer> closing = new HashMap<>();

    public DoorsBehind(AbstractVehicle vehicle) {
        this.vehicle = vehicle;
    }

    /** {@code rider} still stands where it boarded from. */
    public void boarded(LivingEntity rider, AbstractVehicle.Seat seat) {
        boolean entries = !vehicle.entries().isEmpty();
        SwitchableUnit<?> used = null;
        double nearest = entries ? AbstractVehicle.ENTRY_REACH : Double.MAX_VALUE;
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (!(part instanceof SwitchableUnit<?> door) || !door.isOn() || door.isDetached() || door == seat.partUnit.hatch()) {
                continue;
            }
            boolean leads = !entries ? seat.partUnit.doors().contains(door) && door != vehicle.cargoDoor()
                    : vehicle.entries().contains(door) && vehicle.serves(door, seat) && vehicle.opened(door);
            double distance = door.worldPosition(door.getPivotOffset()).distanceTo(rider.getEyePosition());
            if (leads && distance <= nearest) {
                nearest = distance;
                used = door;
            }
        }
        if (used != null) {
            closing.put(used.getId(), vehicle.tickCount + WAIT);
        }
        seated(seat);
    }

    public void seated(AbstractVehicle.Seat seat) {
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part instanceof DoorUnit door && door.isOn() && door.getSeatUnitOfDoor() == seat.partUnit) {
                closing.put(door.getId(), vehicle.tickCount + (vehicle.entries().isEmpty() ? WAIT : 0));
            }
        }
    }

    /** A rider changed between {@code cab} and an open seat. */
    public void crossed(AbstractVehicle.Seat cab) {
        for (SwitchableUnit<?> door : cab.partUnit.doors()) {
            if (door.isOn() && door != vehicle.cargoDoor()) {
                closing.put(door.getId(), vehicle.tickCount);
            }
        }
    }

    public void tick() {
        if (closing.isEmpty()) {
            return;
        }
        if (vehicle.seats.stream().allMatch(seat -> seat.passengerId == -1)) {
            closing.clear();
            return;
        }
        Iterator<Map.Entry<String, Integer>> it = closing.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Integer> entry = it.next();
            if (!(vehicle.getPartUnit(entry.getKey()).orElse(null) instanceof SwitchableUnit<?> door) || !door.isOn()
                    || door.isDestroyed()) {
                it.remove();
            } else if (vehicle.tickCount >= entry.getValue() || !awaited(door)) {
                it.remove();
                if (vehicle.seats.stream().noneMatch(seat -> seat.passengerId != -1 && seat.partUnit.hatch() == door)
                        && vehicle.mayClose(door, null)) {
                    door.setOn(false);
                }
            }
        }
    }

    private boolean awaited(SwitchableUnit<?> door) {
        if (vehicle.seats.stream().noneMatch(seat -> seat.passengerId == -1
                && (vehicle.entries().isEmpty() ? seat.partUnit.doors().contains(door) : vehicle.serves(door, seat)))) {
            return false;
        }
        for (Player player : vehicle.level().players()) {
            if (EntitySelector.NO_SPECTATORS.test(player) && player.isAlive() && !player.isPassenger() && VehicleLock.permits(vehicle, player)
                    && door.worldPosition(door.getPivotOffset()).distanceTo(player.getEyePosition()) <= BESIDE) {
                return true;
            }
        }
        return false;
    }
}

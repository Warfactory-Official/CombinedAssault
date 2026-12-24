package com.wf.combinedassault.dynamics.dig;

import com.wf.combinedassault.dynamics.VehicleSettings;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Dozer blade: on = raised. Lowered and driven forward, it mines the cells its {@code dig} zones overlap. */
public class BladeUnit extends SwitchableUnit<BladeUnitData> {

    /** Blocks/tick along the hull. */
    private static final double MOVING = 0.02;

    private final BlockDigger digger;
    private boolean working;

    public BladeUnit(int index, AbstractVehicle vehicle, BladeUnitData data) {
        super(index, vehicle, data);
        this.digger = new BlockDigger(vehicle);
    }

    @Override
    public void tick() {
        super.tick();
        AbstractVehicle vehicle = getVehicle();
        if (!(vehicle.level() instanceof ServerLevel level)) {
            return;
        }
        if (isOn() || !advancing(vehicle) || !VehicleSettings.current().canDestroyBlock()) {
            if (working) {
                working = false;
                digger.clear(level);
            }
            return;
        }
        working = true;
        UUID operator = vehicle.getDriver() instanceof Player player ? player.getUUID() : null;
        for (VehicleCubeOBB piece : vehicle.colliderPieces()) {
            DigSpec spec = piece.dig();
            if (spec != null && spec.id().equals(getData().dig)) {
                digger.dig(level, spec, piece.obb(), operator);
            }
        }
    }

    /** Rolling forward, or pushing against something with the pedal down. */
    private static boolean advancing(AbstractVehicle vehicle) {
        double along = vehicle.getDeltaMovement().dot(Vec3.directionFromRotation(0, vehicle.getYRot()));
        return along > MOVING || along > -MOVING && vehicle.isEngineOn() && vehicle.controlUnit.forward && !vehicle.controlUnit.backward;
    }
}

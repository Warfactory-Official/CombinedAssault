package com.wf.combinedassault.satellite;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.VehicleContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SatelliteContent {
    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, CombinedAssault.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<SatelliteVehicle>> SATELLITE =
            VehicleContent.registerVehicle(ENTITIES, "satellite", SatelliteVehicle::new, false);

    private SatelliteContent() {
    }
}

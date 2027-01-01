package com.wf.combinedassault.rocket;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.VehicleContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RocketContent {
    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, CombinedAssault.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<RocketVehicle>> ROCKET =
            VehicleContent.registerVehicle(ENTITIES, "rocket", RocketVehicle::new, false);

    private RocketContent() {
    }
}

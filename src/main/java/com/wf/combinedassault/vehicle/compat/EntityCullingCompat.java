package com.wf.combinedassault.vehicle.compat;

import com.wf.combinedassault.vehicle.VehicleContent;
import dev.tr7zw.entityculling.EntityCullingModBase;
import net.minecraft.world.entity.EntityType;
import net.neoforged.fml.ModList;

import java.util.Set;

/** Entity Culling skips the client tick of what is out of view => vehicle freezes at its last drawn pose, then snaps. */
public final class EntityCullingCompat {

    private EntityCullingCompat() {
    }

    public static void init() {
        if (ModList.get().isLoaded("entityculling")) {
            Backend.init();
        }
    }

    private static final class Backend {

        static void init() {
            Set<EntityType<?>> ticking = EntityCullingModBase.instance.tickCullWhitelists;
            ticking.addAll(VehicleContent.vehicleTypes());
            ticking.add(VehicleContent.partType());
        }
    }
}

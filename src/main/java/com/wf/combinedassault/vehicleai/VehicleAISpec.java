package com.wf.combinedassault.vehicleai;

import com.wf.combinedassault.indirect.FireArc;
import com.wf.combinedassault.weapon.part.data.VehicleAIPojo;
import net.minecraft.resources.ResourceLocation;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import com.wf.wflib.platform.ids.Ids;

/** Station's pack {@code vehicle_ai}; {@code range} horizontal, {@code verticalRange} vertical. */
public record VehicleAISpec(double range, double verticalRange, double minRange, int scanInterval, float aimTolerance, float energyPerTick,
                              boolean thermal,
                              boolean indirect, FireArc arc, List<ResourceLocation> classes,
                              @Nullable VehicleAISpec direct, VehicleAI.Mode placed) {

    public static VehicleAISpec of(VehicleAIPojo pojo) {
        return of(pojo, pojo.indirect);
    }

    private static VehicleAISpec of(VehicleAIPojo pojo, boolean indirect) {
        return new VehicleAISpec(pojo.range, pojo.verticalRange < 0 ? pojo.range : pojo.verticalRange, pojo.minRange, Math.max(1, pojo.scanInterval), pojo.aimTolerance,
                pojo.energyPerTick, pojo.thermal, indirect, FireArc.valueOf(pojo.arc.toUpperCase(Locale.ROOT)),
                pojo.classes.stream().map(Ids::parse).toList(),
                indirect && pojo.direct != null ? of(pojo.direct, false) : null,
                VehicleAI.Mode.valueOf(pojo.mode.toUpperCase(Locale.ROOT)));
    }
}

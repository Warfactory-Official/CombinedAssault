package com.wf.combinedassault.firecontrol;

import com.wf.combinedassault.indirect.FireArc;
import com.wf.combinedassault.weapon.part.data.FireControlPojo;
import net.minecraft.resources.ResourceLocation;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import com.wf.wflib.platform.ids.Ids;

/** Station's pack {@code fire_control}; {@code range} horizontal, {@code verticalRange} vertical. */
public record FireControlSpec(double range, double verticalRange, double minRange, int scanInterval, float aimTolerance, float energyPerTick,
                              boolean thermal,
                              boolean indirect, FireArc arc, List<ResourceLocation> classes,
                              @Nullable FireControlSpec direct, FireControl.Mode placed) {

    public static FireControlSpec of(FireControlPojo pojo) {
        return of(pojo, pojo.indirect);
    }

    private static FireControlSpec of(FireControlPojo pojo, boolean indirect) {
        return new FireControlSpec(pojo.range, pojo.verticalRange < 0 ? pojo.range : pojo.verticalRange, pojo.minRange, Math.max(1, pojo.scanInterval), pojo.aimTolerance,
                pojo.energyPerTick, pojo.thermal, indirect, FireArc.valueOf(pojo.arc.toUpperCase(Locale.ROOT)),
                pojo.classes.stream().map(Ids::parse).toList(),
                indirect && pojo.direct != null ? of(pojo.direct, false) : null,
                FireControl.Mode.valueOf(pojo.mode.toUpperCase(Locale.ROOT)));
    }
}

package com.wf.combinedassault.cargo;

import com.wf.wfweight.api.WeightQueries;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** Configured item kg -> {@link ItemMass}. UW absent => 0 => built-in mass. */
public final class UltimateWeightCompat {

    private static Boolean loaded;

    private UltimateWeightCompat() {
    }

    /** Whole-stack weight (count included), kg. 0 when UW absent: callers never branch. */
    public static double kilograms(ItemStack stack) {
        if (loaded == null) {
            loaded = ModList.get().isLoaded("wfweight");
        }
        return loaded && !stack.isEmpty() ? WeightQueries.weightOf(stack) : 0;
    }

}

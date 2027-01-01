package com.wf.combinedassault.cargo;

import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/** Items no vehicle hold takes, by hand or by automation. Stacks already aboard stay and come out freely. */
public final class HoldRules {

    private static final List<Predicate<ItemStack>> REFUSED = new CopyOnWriteArrayList<>();

    private HoldRules() {
    }

    /** Asked on both sides, per insertion; common setup or earlier. */
    public static void refuse(Predicate<ItemStack> items) {
        REFUSED.add(items);
    }

    public static boolean accepts(ItemStack stack) {
        for (Predicate<ItemStack> refused : REFUSED) {
            if (refused.test(stack)) {
                return false;
            }
        }
        return true;
    }

}

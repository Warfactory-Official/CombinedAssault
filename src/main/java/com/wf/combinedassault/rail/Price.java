package com.wf.combinedassault.rail;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** What track, wire and third rail cost by length. Inventory methods: the player's thread. */
public final class Price {

    /** Laid for one item, m. */
    private static final double PER_ITEM = 2;

    private Price() {
    }

    public static int items(double length) {
        return (int) Math.ceil(length / PER_ITEM);
    }

    /** Never more than was paid, however the track was split since. */
    static int refund(double length) {
        return (int) (length / PER_ITEM);
    }

    public static int held(Player player, Item item) {
        return player.hasInfiniteMaterials() ? Integer.MAX_VALUE : player.getInventory().countItem(item);
    }

    /** {@code last}: used up after every other stack. */
    public static void take(Player player, ItemStack last, int count) {
        if (player.hasInfiniteMaterials()) {
            return;
        }
        Item item = last.getItem();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && count > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack != last && stack.is(item)) {
                int taken = Math.min(count, stack.getCount());
                stack.shrink(taken);
                count -= taken;
            }
        }
        last.shrink(count);
    }

    static void give(Player player, Item item, int count) {
        if (player.hasInfiniteMaterials()) {
            return;
        }
        ItemStack back = new ItemStack(item);
        while (count > 0) {
            int stack = Math.min(count, back.getMaxStackSize());
            player.getInventory().placeItemBackInInventory(new ItemStack(item, stack));
            count -= stack;
        }
    }
}

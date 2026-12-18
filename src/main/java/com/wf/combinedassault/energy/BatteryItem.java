package com.wf.combinedassault.energy;

import com.wf.combinedassault.energy.pojo.EnergyInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Swappable FE battery for a vehicle's battery bay ({@link VehicleBattery}); charge in {@link EnergyContent#CHARGE}. */
public class BatteryItem extends Item {

    /** FE per tick in and out. */
    public static final int RATE = EnergyInfo.DEFAULT_CHARGE_RATE;

    private final int capacity;

    public BatteryItem(Properties properties, int capacity) {
        super(properties.stacksTo(1));
        this.capacity = capacity;
    }

    public int capacity() {
        return capacity;
    }

    public static int charge(ItemStack stack) {
        return stack.getOrDefault(EnergyContent.CHARGE, 0);
    }

    public static ItemStack full(Item battery) {
        ItemStack stack = new ItemStack(battery);
        stack.set(EnergyContent.CHARGE, ((BatteryItem) battery).capacity);
        return stack;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return charge(stack) > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Mth.clamp(Math.round(13f * charge(stack) / capacity), 1, 13);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0x3FD0E0;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.combinedassault.battery", charge(stack), capacity));
    }
}

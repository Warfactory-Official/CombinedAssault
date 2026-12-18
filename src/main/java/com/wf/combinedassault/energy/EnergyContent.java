package com.wf.combinedassault.energy;

import com.wf.combinedassault.CombinedAssault;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

public final class EnergyContent {

    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, CombinedAssault.MOD_ID);

    static final DeferredRegister<DataComponentType<?>> DATA_COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, CombinedAssault.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SimpleFluidContent>> FLUID = DATA_COMPONENTS
            .register("fluid", () -> DataComponentType.<SimpleFluidContent>builder().persistent(SimpleFluidContent.CODEC).build());

    /** FE stored in a {@link BatteryItem}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CHARGE = DATA_COMPONENTS
            .register("charge", () -> DataComponentType.<Integer>builder().persistent(Codec.INT).build());

    public static final DeferredHolder<Item, Item> FUEL_TANK = ITEMS.register("fuel_tank",
            () -> new FuelTankItem(new Item.Properties().stacksTo(1)));

    public static final DeferredHolder<Item, BatteryItem> BATTERY_SMALL = ITEMS.register("battery_small",
            () -> new BatteryItem(new Item.Properties(), 10_000));
    public static final DeferredHolder<Item, BatteryItem> BATTERY_MEDIUM = ITEMS.register("battery_medium",
            () -> new BatteryItem(new Item.Properties(), 40_000));
    public static final DeferredHolder<Item, BatteryItem> BATTERY_LARGE = ITEMS.register("battery_large",
            () -> new BatteryItem(new Item.Properties(), 160_000));

    public static final List<DeferredHolder<Item, BatteryItem>> BATTERIES = List.of(BATTERY_SMALL, BATTERY_MEDIUM, BATTERY_LARGE);

    private EnergyContent() {
    }
}

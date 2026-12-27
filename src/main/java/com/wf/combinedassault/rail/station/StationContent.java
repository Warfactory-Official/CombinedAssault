package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.VehicleTabs;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Machines over and beside the track. */
public final class StationContent {

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, CombinedAssault.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, CombinedAssault.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CombinedAssault.MOD_ID);

    public static final DeferredHolder<Block, StationBlock> LOADER = BLOCKS.register("rail_loader",
            () -> new StationBlock(StationFrame.LOADER, StationContent.LOADER_ENTITY, properties()));
    public static final DeferredHolder<Block, StationBlock> UNLOADER = BLOCKS.register("rail_unloader",
            () -> new StationBlock(StationFrame.UNLOADER, StationContent.UNLOADER_ENTITY, properties()));
    public static final DeferredHolder<Item, StationItem> LOADER_ITEM = ITEMS.register("rail_loader", () -> new StationItem(LOADER.get(), new Item.Properties()));
    public static final DeferredHolder<Item, StationItem> UNLOADER_ITEM = ITEMS.register("rail_unloader", () -> new StationItem(UNLOADER.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LoaderBlockEntity>> LOADER_ENTITY = BLOCK_ENTITIES.register("rail_loader",
            () -> BlockEntityType.Builder.of(LoaderBlockEntity::new, LOADER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<UnloaderBlockEntity>> UNLOADER_ENTITY = BLOCK_ENTITIES.register("rail_unloader",
            () -> BlockEntityType.Builder.of(UnloaderBlockEntity::new, UNLOADER.get()).build(null));

    public static final DeferredHolder<Block, StationBlock> FLUID = BLOCKS.register("rail_fluid",
            () -> new StationBlock(StationFrame.FLUID, StationContent.FLUID_ENTITY, properties()));
    public static final DeferredHolder<Item, StationItem> FLUID_ITEM = ITEMS.register("rail_fluid", () -> new StationItem(FLUID.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FluidBlockEntity>> FLUID_ENTITY = BLOCK_ENTITIES.register("rail_fluid",
            () -> BlockEntityType.Builder.of(FluidBlockEntity::new, FLUID.get()).build(null));

    public static final DeferredHolder<Block, StationBlock> CHARGER = BLOCKS.register("rail_charger",
            () -> new StationBlock(StationFrame.CHARGER, StationContent.CHARGER_ENTITY, properties()));
    public static final DeferredHolder<Item, StationItem> CHARGER_ITEM = ITEMS.register("rail_charger", () -> new StationItem(CHARGER.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ChargerBlockEntity>> CHARGER_ENTITY = BLOCK_ENTITIES.register("rail_charger",
            () -> BlockEntityType.Builder.of(ChargerBlockEntity::new, CHARGER.get()).build(null));

    public static final DeferredHolder<Block, StationBlock> CRANE = BLOCKS.register("rail_crane",
            () -> new StationBlock(StationFrame.CRANE, StationContent.CRANE_ENTITY, properties()));
    public static final DeferredHolder<Item, StationItem> CRANE_ITEM = ITEMS.register("rail_crane", () -> new StationItem(CRANE.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CraneBlockEntity>> CRANE_ENTITY = BLOCK_ENTITIES.register("rail_crane",
            () -> BlockEntityType.Builder.of(CraneBlockEntity::new, CRANE.get()).build(null));

    public static final DeferredHolder<Block, StationBlock> SHOP = BLOCKS.register("rail_shop",
            () -> new StationBlock(StationFrame.SHOP, StationContent.SHOP_ENTITY, properties()));
    public static final DeferredHolder<Item, StationItem> SHOP_ITEM = ITEMS.register("rail_shop", () -> new StationItem(SHOP.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShopBlockEntity>> SHOP_ENTITY = BLOCK_ENTITIES.register("rail_shop",
            () -> BlockEntityType.Builder.of(ShopBlockEntity::new, SHOP.get()).build(null));

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4, 8).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK)
                .noOcclusion().noLootTable().isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos) -> false);
    }

    private StationContent() {
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        VehicleTabs.addMisc(LOADER_ITEM);
        VehicleTabs.addMisc(UNLOADER_ITEM);
        VehicleTabs.addMisc(FLUID_ITEM);
        VehicleTabs.addMisc(CHARGER_ITEM);
        VehicleTabs.addMisc(CRANE_ITEM);
        VehicleTabs.addMisc(SHOP_ITEM);
        modBus.addListener(RegisterCapabilitiesEvent.class, event -> {
            event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, entity, side) -> {
                StationBlockEntity core = StationBlock.core(level, pos, state);
                return core == null ? null : core.items;
            }, LOADER.get(), UNLOADER.get(), SHOP.get());
            event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, entity, side) -> {
                StationBlockEntity core = StationBlock.core(level, pos, state);
                return core == null ? null : core.power;
            }, LOADER.get(), UNLOADER.get(), FLUID.get(), CHARGER.get(), CRANE.get(), SHOP.get());
            event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, entity, side) ->
                    StationBlock.core(level, pos, state) instanceof FluidBlockEntity core ? core.tank : null, FLUID.get());
        });
    }
}

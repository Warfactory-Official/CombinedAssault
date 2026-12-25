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

    public static final DeferredHolder<Block, LoaderBlock> LOADER = BLOCKS.register("rail_loader", () -> new LoaderBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4, 8).sound(SoundType.METAL).pushReaction(PushReaction.BLOCK)
                    .noOcclusion().noLootTable().isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos) -> false)));
    public static final DeferredHolder<Item, LoaderItem> LOADER_ITEM = ITEMS.register("rail_loader", () -> new LoaderItem(new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LoaderBlockEntity>> LOADER_ENTITY = BLOCK_ENTITIES.register("rail_loader",
            () -> BlockEntityType.Builder.of(LoaderBlockEntity::new, LOADER.get()).build(null));

    private StationContent() {
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        VehicleTabs.addMisc(LOADER_ITEM);
        modBus.addListener(RegisterCapabilitiesEvent.class, event -> {
            event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, entity, side) -> {
                LoaderBlockEntity core = LoaderBlock.core(level, pos, state);
                return core == null ? null : core.hopper;
            }, LOADER.get());
            event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, entity, side) -> {
                LoaderBlockEntity core = LoaderBlock.core(level, pos, state);
                return core == null ? null : core.power;
            }, LOADER.get());
        });
    }
}

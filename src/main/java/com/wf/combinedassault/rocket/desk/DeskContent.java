package com.wf.combinedassault.rocket.desk;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.VehicleTabs;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class DeskContent {

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, CombinedAssault.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, CombinedAssault.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CombinedAssault.MOD_ID);

    public static final DeferredHolder<Block, ControlDeskBlock> DESK = BLOCKS.register("control_desk",
            () -> new ControlDeskBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3, 6)
                    .sound(SoundType.METAL).noOcclusion()));
    public static final DeferredHolder<Item, BlockItem> DESK_ITEM = ITEMS.register("control_desk",
            () -> new BlockItem(DESK.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ControlDeskBlockEntity>> DESK_ENTITY =
            BLOCK_ENTITIES.register("control_desk",
                    () -> BlockEntityType.Builder.of(ControlDeskBlockEntity::new, DESK.get()).build(null));

    private DeskContent() {
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        VehicleTabs.addMisc(DESK_ITEM);
    }
}

package com.wf.combinedassault.rail;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.Supply;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.vehicle.VehicleContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;

public final class RailContent {

    static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, CombinedAssault.MOD_ID);
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, CombinedAssault.MOD_ID);

    public static final DeferredHolder<Block, TrackBlock> TRACK = BLOCKS.register("track", () -> new TrackBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(1.5F, 6).sound(SoundType.GRAVEL)
                    .pushReaction(PushReaction.BLOCK).noOcclusion().noLootTable()));
    public static final DeferredHolder<Block, GirderBlock> GIRDER = BLOCKS.register("monorail_girder", () -> new GirderBlock(steel()));
    public static final DeferredHolder<Block, PillarBlock> PILLAR = BLOCKS.register("monorail_pillar", () -> new PillarBlock(steel()));
    static final List<DeferredHolder<Item, BlockItem>> BLOCK_ITEMS = new ArrayList<>();
    public static final DeferredHolder<Item, TrackItem> TRACK_ITEM = ITEMS.register("track",
            () -> new TrackItem(TrackKind.RAILS, new Item.Properties()));
    public static final DeferredHolder<Item, TrackItem> MONORAIL_ITEM = ITEMS.register("monorail_girder",
            () -> new TrackItem(TrackKind.MONORAIL, new Item.Properties()));

    public static final DeferredHolder<Block, PostBlock> SIGNAL = post("rail_signal", Mark.Kind.SIGNAL);
    public static final DeferredHolder<Block, PostBlock> CHAIN_SIGNAL = post("rail_chain_signal", Mark.Kind.CHAIN);
    public static final DeferredHolder<Block, PostBlock> STOP = post("rail_stop", Mark.Kind.STOP);

    public static final DeferredHolder<Block, PumpBlock> PUMP = BLOCKS.register("rail_pump", () -> new PumpBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3, 6).sound(SoundType.METAL)));

    public static final DeferredHolder<Block, SubstationBlock> SUBSTATION = BLOCKS.register("rail_substation", () -> new SubstationBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3, 6).sound(SoundType.METAL)));
    public static final DeferredHolder<Item, WireItem> OVERHEAD_WIRE = ITEMS.register("overhead_wire",
            () -> new WireItem(Supply.OVERHEAD, new Item.Properties()));
    public static final DeferredHolder<Item, WireItem> THIRD_RAIL = ITEMS.register("third_rail",
            () -> new WireItem(Supply.THIRD_RAIL, new Item.Properties()));

    public static final DeferredHolder<Item, BufferItem> BUFFER_STOP = ITEMS.register("buffer_stop",
            () -> new BufferItem(new Item.Properties()));

    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CombinedAssault.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PowerBlockEntity>> POWER_ENTITY =
            BLOCK_ENTITIES.register("rail_power", () -> BlockEntityType.Builder.of(PowerBlockEntity::new, SUBSTATION.get()).build(null));

    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, CombinedAssault.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<RailCar>> RAIL_CAR =
            VehicleContent.registerVehicle(ENTITIES, "rail_car", RailCar::new, false);

    static {
        BLOCK_ITEMS.add(ITEMS.register("rail_pump", () -> new RailBlockItem("rail_pump", PUMP.get())));
        BLOCK_ITEMS.add(ITEMS.register("rail_substation", () -> new RailBlockItem("rail_substation", SUBSTATION.get())));
    }

    private RailContent() {
    }

    private static BlockBehaviour.Properties steel() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4, 9).sound(SoundType.METAL)
                .pushReaction(PushReaction.BLOCK).noOcclusion().noLootTable();
    }

    static Block block(TrackKind kind) {
        return (kind == TrackKind.RAILS ? TRACK : GIRDER).get();
    }

    static TrackItem item(TrackKind kind) {
        return (kind == TrackKind.RAILS ? TRACK_ITEM : MONORAIL_ITEM).get();
    }

    private static DeferredHolder<Block, PostBlock> post(String name, Mark.Kind kind) {
        DeferredHolder<Block, PostBlock> block = BLOCKS.register(name, () -> new PostBlock(kind,
                BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2, 6).sound(SoundType.METAL)
                        .pushReaction(PushReaction.BLOCK).noOcclusion()));
        BLOCK_ITEMS.add(ITEMS.register(name, () -> new RailBlockItem(name, block.get())));
        return block;
    }
}

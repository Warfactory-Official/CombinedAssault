package com.wf.combinedassault.rocket.ground;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.VehicleTabs;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Propellant tags, liquid oxygen and the stand-in pad. */
public final class PadContent {

    public static final TagKey<Fluid> KEROSENE = FluidTags.create(CombinedAssault.modLocation("rocket_kerosene"));
    public static final TagKey<Fluid> OXIDIZER = FluidTags.create(CombinedAssault.modLocation("rocket_oxidizer"));

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, CombinedAssault.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, CombinedAssault.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CombinedAssault.MOD_ID);
    private static final DeferredRegister<FluidType> FLUID_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, CombinedAssault.MOD_ID);
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, CombinedAssault.MOD_ID);

    private static final DeferredHolder<FluidType, FluidType> OXYGEN_TYPE = FLUID_TYPES.register("liquid_oxygen",
            () -> new FluidType(FluidType.Properties.create().density(1141).viscosity(200).temperature(90)));
    public static final DeferredHolder<Fluid, BaseFlowingFluid> LIQUID_OXYGEN =
            FLUIDS.register("liquid_oxygen", () -> new BaseFlowingFluid.Source(PadContent.oxygen()));
    private static final DeferredHolder<Fluid, BaseFlowingFluid> FLOWING_OXYGEN =
            FLUIDS.register("flowing_liquid_oxygen", () -> new BaseFlowingFluid.Flowing(PadContent.oxygen()));

    public static final DeferredHolder<Block, PadBlock> PAD = BLOCKS.register("rocket_pad",
            () -> new PadBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4, 1200).sound(SoundType.METAL)
                    .pushReaction(PushReaction.BLOCK).noLootTable()));
    public static final DeferredHolder<Item, BlockItem> PAD_ITEM = ITEMS.register("rocket_pad",
            () -> new BlockItem(PAD.get(), new Item.Properties()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PadBlockEntity>> PAD_ENTITY =
            BLOCK_ENTITIES.register("rocket_pad",
                    () -> BlockEntityType.Builder.of(PadBlockEntity::new, PAD.get()).build(null));

    private PadContent() {
    }

    /** {@link Fluids#EMPTY} for an empty tag. */
    public static Fluid first(TagKey<Fluid> tag) {
        for (var fluid : BuiltInRegistries.FLUID.getTagOrEmpty(tag)) {
            return fluid.value();
        }
        return Fluids.EMPTY;
    }

    private static BaseFlowingFluid.Properties oxygen() {
        return new BaseFlowingFluid.Properties(OXYGEN_TYPE, LIQUID_OXYGEN, FLOWING_OXYGEN);
    }

    public static void register(IEventBus modBus) {
        FLUID_TYPES.register(modBus);
        FLUIDS.register(modBus);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        VehicleTabs.addMisc(PAD_ITEM);
    }
}

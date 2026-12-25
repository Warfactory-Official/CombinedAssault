package com.wf.combinedassault.rail.station;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Every block of the wagon loader; the core draws it all and holds what is in it. */
public class LoaderBlock extends BaseEntityBlock {

    public enum Part implements StringRepresentable {
        CORE, FULL;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    /** From the track to the lift. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final MapCodec<LoaderBlock> CODEC = simpleCodec(LoaderBlock::new);

    public LoaderBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PART, Part.FULL).setValue(FACING, Direction.EAST));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, FACING);
    }

    /** {@code middle}: the track block under the chute. */
    static boolean hasRoom(Level level, BlockPos middle, Direction lift) {
        return LoaderFrame.CELLS.keySet().stream().allMatch(cell -> {
            BlockPos pos = middle.offset(LoaderFrame.turned(cell, lift));
            return level.isLoaded(pos) && level.isInWorldBounds(pos) && level.getBlockState(pos).canBeReplaced()
                    && level.isUnobstructed(null, Shapes.block().move(pos.getX(), pos.getY(), pos.getZ()));
        });
    }

    void build(Level level, BlockPos middle, Direction lift) {
        BlockState state = defaultBlockState().setValue(FACING, lift);
        level.setBlock(middle.offset(LoaderFrame.turned(LoaderFrame.CORE, lift)), state.setValue(PART, Part.CORE), UPDATE_ALL);
        LoaderFrame.CELLS.forEach((cell, part) -> {
            if (part != Part.CORE) {
                level.setBlock(middle.offset(LoaderFrame.turned(cell, lift)), state.setValue(PART, part), UPDATE_ALL);
            }
        });
    }

    @Nullable
    public static LoaderBlockEntity core(BlockGetter level, BlockPos pos, BlockState state) {
        Direction lift = state.getValue(FACING);
        for (var cell : LoaderFrame.CELLS.entrySet()) {
            if (cell.getValue() != state.getValue(PART)) {
                continue;
            }
            BlockPos core = pos.subtract(LoaderFrame.turned(cell.getKey(), lift)).offset(LoaderFrame.turned(LoaderFrame.CORE, lift));
            if (level instanceof LevelReader reader && !reader.hasChunkAt(core)) {
                continue;
            }
            if (level.getBlockEntity(core) instanceof LoaderBlockEntity loader && loader.getBlockState().getValue(FACING) == lift) {
                return loader;
            }
        }
        return null;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        LoaderBlockEntity core = player.getAbilities().instabuild ? core(level, pos, state) : null;
        if (core != null) {
            core.free = true;
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Any part gone => the core goes => every part goes. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (now.is(this)) {
            return;
        }
        LoaderBlockEntity core = level.isClientSide ? null : core(level, pos, state);
        super.onRemove(state, level, pos, now, moved);
        if (core == null) {
            return;
        }
        if (state.getValue(PART) != Part.CORE) {
            level.removeBlock(core.getBlockPos(), false);
            return;
        }
        core.spill();
        BlockPos middle = LoaderFrame.middle(pos, state.getValue(FACING));
        LoaderFrame.CELLS.keySet().forEach(cell -> {
            BlockPos at = middle.offset(LoaderFrame.turned(cell, state.getValue(FACING)));
            if (level.getBlockState(at).is(this)) {
                level.removeBlock(at, false);
            }
        });
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.CORE ? new LoaderBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return state.getValue(PART) != Part.CORE ? null
                : createTickerHelper(type, StationContent.LOADER_ENTITY.get(), (at, pos, block, loader) -> loader.tick());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(StationContent.LOADER_ITEM.get());
    }
}

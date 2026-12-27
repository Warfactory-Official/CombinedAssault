package com.wf.combinedassault.rail.station;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.function.Supplier;

/** Every block of a station; the core draws it all and holds what is in it. */
public class StationBlock extends BaseEntityBlock {

    public enum Part implements StringRepresentable {
        CORE, FULL;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    /** {@link StationMachine#lift}. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    final StationFrame frame;
    private final Supplier<? extends BlockEntityType<? extends StationBlockEntity>> entity;

    StationBlock(StationFrame frame, Supplier<? extends BlockEntityType<? extends StationBlockEntity>> entity, Properties properties) {
        super(properties);
        this.frame = frame;
        this.entity = entity;
        registerDefaultState(defaultBlockState().setValue(PART, Part.FULL).setValue(FACING, Direction.EAST));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(properties -> new StationBlock(frame, entity, properties));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, FACING);
    }

    /** {@code middle}: the track block under the chute. */
    boolean hasRoom(Level level, BlockPos middle, Direction lift) {
        return frame.cells.stream().allMatch(cell -> {
            BlockPos pos = middle.offset(StationFrame.turned(cell, lift));
            return level.isLoaded(pos) && level.isInWorldBounds(pos) && level.getBlockState(pos).canBeReplaced()
                    && level.isUnobstructed(null, Shapes.block().move(pos.getX(), pos.getY(), pos.getZ()));
        });
    }

    void build(Level level, BlockPos middle, Direction lift) {
        BlockState state = defaultBlockState().setValue(FACING, lift);
        level.setBlock(middle.offset(StationFrame.turned(frame.core, lift)), state.setValue(PART, Part.CORE), UPDATE_ALL);
        for (BlockPos cell : frame.cells) {
            if (!cell.equals(frame.core)) {
                level.setBlock(middle.offset(StationFrame.turned(cell, lift)), state, UPDATE_ALL);
            }
        }
    }

    @Nullable
    public static StationBlockEntity core(BlockGetter level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof StationBlock block)) {
            return null;
        }
        Direction lift = state.getValue(FACING);
        StationFrame frame = block.frame;
        for (BlockPos cell : frame.cells) {
            if (cell.equals(frame.core) != (state.getValue(PART) == Part.CORE)) {
                continue;
            }
            BlockPos core = pos.subtract(StationFrame.turned(cell, lift)).offset(StationFrame.turned(frame.core, lift));
            if (level instanceof LevelReader reader && !reader.hasChunkAt(core)) {
                continue;
            }
            if (level.getBlockEntity(core) instanceof StationBlockEntity station && station.getBlockState().is(block) && station.lift() == lift) {
                return station;
            }
        }
        return null;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        StationBlockEntity core = player.getAbilities().instabuild ? core(level, pos, state) : null;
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
        StationBlockEntity core = level.isClientSide ? null : core(level, pos, state);
        super.onRemove(state, level, pos, now, moved);
        if (core == null) {
            return;
        }
        if (state.getValue(PART) != Part.CORE) {
            level.removeBlock(core.getBlockPos(), false);
            return;
        }
        core.spill();
        BlockPos middle = frame.middle(pos, state.getValue(FACING));
        frame.cells.forEach(cell -> {
            BlockPos at = middle.offset(StationFrame.turned(cell, state.getValue(FACING)));
            if (level.getBlockState(at).is(this)) {
                level.removeBlock(at, false);
            }
        });
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        StationBlockEntity core = player.getMainHandItem().isEmpty() ? core(level, pos, state) : null;
        return core != null && core.clicked(player) ? InteractionResult.sidedSuccess(level.isClientSide) : InteractionResult.PASS;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        StationBlockEntity core = stack.isEmpty() ? null : core(level, pos, state);
        if (core == null || !core.handed(stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            player.setItemInHand(hand, ItemHandlerHelper.insertItemStacked(core.items, stack, false));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.CORE ? entity.get().create(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return state.getValue(PART) != Part.CORE ? null
                : (at, pos, block, entity) -> {
                    StationBlockEntity station = (StationBlockEntity) entity;
                    station.tick();
                    if (at.isClientSide) {
                        StationBlockEntity.clientTick.accept(station);
                    }
                };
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
        return new ItemStack(this);
    }
}

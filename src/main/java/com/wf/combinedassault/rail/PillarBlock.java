package com.wf.combinedassault.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** What a monorail's pillar fills; drawn with the network. Lost as a whole. */
public class PillarBlock extends Block {

    public static final BooleanProperty TOP = BooleanProperty.create("top");

    public PillarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(TOP, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TOP);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState there, LevelAccessor level, BlockPos pos, BlockPos from) {
        boolean stands = side == Direction.DOWN ? there.is(this) || there.isFaceSturdy(level, from, Direction.UP)
                : side != Direction.UP || state.getValue(TOP) || there.is(this);
        return stands ? state : Blocks.AIR.defaultBlockState();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (level instanceof ServerLevel server && !now.is(this) && state.getValue(TOP)) {
            BlockPos at = pos.immutable();
            server.getServer().execute(() -> RailLevel.get(server).unpost(at));
        }
        super.onRemove(state, level, pos, now, moved);
    }
}

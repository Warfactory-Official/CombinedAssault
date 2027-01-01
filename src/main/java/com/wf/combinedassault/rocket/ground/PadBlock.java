package com.wf.combinedassault.rocket.ground;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/** Creative stand-in for a launch pad: a rocket's base rests on its top; endless propellants. */
public final class PadBlock extends BaseEntityBlock {

    private static final MapCodec<PadBlock> CODEC = simpleCodec(PadBlock::new);

    public PadBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<PadBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PadBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, PadContent.PAD_ENTITY.get(), (l, pos, s, pad) -> pad.tick());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof PadBlockEntity entity) {
            entity.pad().drain(!entity.pad().draining());
            entity.setChanged();
            player.displayClientMessage(Component.translatable("tips.combinedassault.rocket_pad."
                    + (entity.pad().draining() ? "draining" : "filling")), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!state.is(now.getBlock()) && level instanceof ServerLevel server
                && level.getBlockEntity(pos) instanceof PadBlockEntity entity) {
            entity.pad().drop(server);
        }
        super.onRemove(state, level, pos, now, moved);
    }
}

package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.map.Mark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Signal, stop or substation; the first two for trains that pass with it on their right. A stop is renamed with a name tag, its train limit set by sneaking. */
public class PostBlock extends Block {

    public static final BooleanProperty CLEAR = BooleanProperty.create("clear");
    private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 16, 11);

    private final Mark.Kind kind;

    public PostBlock(Mark.Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(CLEAR, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CLEAR);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (level instanceof ServerLevel server) {
            Component given = stack.get(DataComponents.CUSTOM_NAME);
            String name = kind != Mark.Kind.STOP ? "" : given != null ? given.getString() : pos.getX() + " " + pos.getZ();
            server.getServer().execute(() -> {
                if (!RailLevel.get(server).post(pos, kind, name)) {
                    RailLevel.onOwner(server, pos, () -> server.destroyBlock(pos, true));
                    tell(placer, Component.translatable("rail.combinedassault.no_track"));
                } else if (kind == Mark.Kind.STOP) {
                    tellStop(server, pos, placer);
                }
            });
        }
    }

    private static void tellStop(ServerLevel level, BlockPos pos, @Nullable LivingEntity who) {
        Mark mark = RailLevel.get(level).markAt(pos);
        if (mark != null) {
            tell(who, mark.limit() == 0 ? Component.translatable("rail.combinedassault.stop", mark.name())
                    : Component.translatable("rail.combinedassault.stop_limited", mark.name(), mark.limit()));
        }
    }

    static void tell(@Nullable LivingEntity who, Component what) {
        if (who instanceof ServerPlayer player) {
            player.displayClientMessage(what, true);
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        if (kind != Mark.Kind.STOP || !stack.is(Items.NAME_TAG) || name == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level instanceof ServerLevel server) {
            String to = name.getString();
            server.getServer().execute(() -> {
                RailLevel.get(server).post(pos, kind, to);
                tellStop(server, pos, player);
            });
        }
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (kind != Mark.Kind.STOP) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            server.getServer().execute(() -> {
                if (player.isSecondaryUseActive()) {
                    RailLevel.get(server).stepLimit(pos);
                }
                tellStop(server, pos, player);
            });
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (level instanceof ServerLevel server && !now.is(this)) {
            server.getServer().execute(() -> RailLevel.get(server).unpost(pos));
        }
        super.onRemove(state, level, pos, now, moved);
    }
}

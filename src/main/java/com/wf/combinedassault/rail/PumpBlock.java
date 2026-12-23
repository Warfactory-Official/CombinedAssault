package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.car.RailCar;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** Moves fluid between the tanks touching it and a tank car standing beside it; an empty hand turns it round. */
public class PumpBlock extends Block {

    public static final BooleanProperty UNLOADS = BooleanProperty.create("unloads");

    /** x {@link #MB_PER_TICK} = a bucket: cauldrons take no less. */
    private static final int INTERVAL = 10;
    private static final int MB_PER_TICK = 100;
    private static final double REACH = 2.5;

    public PumpBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(UNLOADS, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(UNLOADS);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
        if (!before.is(this)) {
            level.scheduleTick(pos, this, INTERVAL);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, INTERVAL);
        for (RailCar car : level.getEntitiesOfClass(RailCar.class, new AABB(pos).inflate(REACH),
                c -> c.isRailed() && c.railSpeed() == 0 && c.cargoTank() != null)) {
            int left = MB_PER_TICK * INTERVAL;
            for (Direction side : Direction.values()) {
                IFluidHandler tank = level.getCapability(Capabilities.FluidHandler.BLOCK, pos.relative(side), side.getOpposite());
                if (tank != null) {
                    left -= state.getValue(UNLOADS) ? FluidUtil.tryFluidTransfer(tank, car.cargoTank(), left, true).getAmount()
                            : FluidUtil.tryFluidTransfer(car.cargoTank(), tank, left, true).getAmount();
                }
                if (left == 0) {
                    return;
                }
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            BlockState turned = state.cycle(UNLOADS);
            level.setBlock(pos, turned, Block.UPDATE_ALL);
            player.displayClientMessage(Component.translatable("rail.combinedassault.pump_" + (turned.getValue(UNLOADS) ? "unloads" : "loads")), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.car.RailCar;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Takes power from cables and charges the electric locomotives standing beside it. */
public class ChargerBlock extends Block implements EntityBlock {

    private static final int INTERVAL = 10;
    private static final double REACH = 2.5;

    public ChargerBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PowerBlockEntity(pos, state);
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
        PowerBlockEntity charger = (PowerBlockEntity) level.getBlockEntity(pos);
        for (RailCar car : level.getEntitiesOfClass(RailCar.class, new AABB(pos).inflate(REACH),
                c -> c.isRailed() && c.railSpeed() == 0 && c.isElectric())) {
            charger.take(car.charge(charger.buffer.getEnergyStored(), INTERVAL));
        }
    }
}

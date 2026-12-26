package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/** Accumulators that cables fill between trains; the arm empties them into the locomotive under it. */
public class ChargerBlockEntity extends StationBlockEntity implements Charging.Machine {

    private static final int CAPACITY = 4_000_000;
    /** Of the locomotive's own charging speed. */
    private static final int PACE = 2;

    private final Charging charging = new Charging();

    public ChargerBlockEntity(BlockPos pos, BlockState state) {
        super(StationContent.CHARGER_ENTITY.get(), pos, state, CAPACITY);
    }

    @Override
    public Charging charging() {
        return charging;
    }

    @Override
    void tick() {
        if (level.isClientSide) {
            charging.tickClient();
            return;
        }
        int taken = charging.tick(level, middle(), lift(), power.getEnergyStored(), PACE, (double) power.getEnergyStored() / CAPACITY);
        if (taken > 0) {
            power.spend(taken);
        }
        if (charging.takeChanged()) {
            send();
        }
    }

    @Override
    CompoundTag show(HolderLookup.Provider registries) {
        return charging.save();
    }

    @Override
    void shown(CompoundTag tag, HolderLookup.Provider registries) {
        charging.load(tag);
    }
}

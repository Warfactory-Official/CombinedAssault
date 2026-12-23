package com.wf.combinedassault.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.EnergyStorage;

/** What cables fill: charger and substation. */
public class PowerBlockEntity extends BlockEntity {

    private static final int CAPACITY = 100_000;

    final Buffer buffer = new Buffer();

    public PowerBlockEntity(BlockPos pos, BlockState state) {
        super(RailContent.POWER_ENTITY.get(), pos, state);
    }

    /** Up to {@code amount} FE out of the buffer. */
    int take(int amount) {
        int taken = Math.min(amount, buffer.getEnergyStored());
        if (taken > 0) {
            buffer.spend(taken);
        }
        return taken;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("energy", buffer.serializeNBT(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("energy")) {
            buffer.deserializeNBT(registries, tag.get("energy"));
        }
    }

    final class Buffer extends EnergyStorage {

        private Buffer() {
            super(CAPACITY, CAPACITY, 0);
        }

        @Override
        public int receiveEnergy(int offered, boolean simulate) {
            int taken = super.receiveEnergy(offered, simulate);
            if (taken > 0 && !simulate) {
                setChanged();
            }
            return taken;
        }

        private void spend(int amount) {
            energy -= amount;
            setChanged();
        }
    }
}

package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/** Hopper over the track: fills from what touches the foot of the lift and from pipes, empties into the car under the chute. */
public class LoaderBlockEntity extends StationBlockEntity implements Loading.Machine {

    /** Items per {@link Loading#INTERVAL}, without and with power. */
    public static final int BY_HAND = 8;
    public static final int POWERED = 64;

    private final Loading loading = new Loading();

    public LoaderBlockEntity(BlockPos pos, BlockState state) {
        super(StationContent.LOADER_ENTITY.get(), pos, state);
    }

    @Override
    public Loading loading() {
        return loading;
    }

    @Override
    void tick() {
        loading.tick(level, middle());
        if (level.isClientSide) {
            clientTick.accept(this);
        } else if ((level.getGameTime() + worldPosition.asLong()) % Loading.INTERVAL == 0) {
            work();
        }
    }

    private void work() {
        boolean powered = power.getEnergyStored() >= POWERED * ENERGY_PER_ITEM;
        int batch = powered ? POWERED : BY_HAND;
        fill(batch);
        int moved = loading.work(level, middle(), items, batch);
        if (moved > 0 && powered) {
            power.spend(moved * ENERGY_PER_ITEM);
        }
        if (loading.takeChanged()) {
            send();
        }
    }

    private void fill(int most) {
        for (int z = -1; z <= 1 && most > 0; z++) {
            for (int y = 1; y <= 2 && most > 0; y++) {
                IItemHandler from = level.getCapability(Capabilities.ItemHandler.BLOCK, at(4, y, z), lift().getOpposite());
                if (from != null) {
                    most -= Loading.move(from, items, most, false);
                }
            }
        }
    }

    @Override
    CompoundTag show(HolderLookup.Provider registries) {
        return loading.save(registries);
    }

    @Override
    void shown(CompoundTag tag, HolderLookup.Provider registries) {
        loading.load(tag, registries);
    }
}

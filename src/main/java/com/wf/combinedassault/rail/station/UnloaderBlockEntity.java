package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/** Bin beside the track: the grab fills it from the car below, it empties into what touches its outer foot; pipes take from it too. */
public class UnloaderBlockEntity extends StationBlockEntity implements Unloading.Machine {

    /** Items per trip, without and with power; a powered trip takes half the time. */
    public static final int BY_HAND = 128;
    public static final int POWERED = 512;
    private static final int INTERVAL = 10;

    private final Unloading unloading = new Unloading();

    public UnloaderBlockEntity(BlockPos pos, BlockState state) {
        super(StationContent.UNLOADER_ENTITY.get(), pos, state);
    }

    @Override
    public Unloading unloading() {
        return unloading;
    }

    @Override
    void tick() {
        if (level.isClientSide) {
            unloading.tickClient();
            clientTick.accept(this);
            return;
        }
        boolean powered = power.getEnergyStored() >= POWERED * ENERGY_PER_ITEM;
        int taken = unloading.tick(level, middle(), items, powered ? 2 : 1, powered ? POWERED : BY_HAND);
        if (taken > 0 && powered) {
            power.spend(taken * ENERGY_PER_ITEM);
        }
        if (!unloading.idle()) {
            setChanged();
        }
        if (unloading.takeChanged()) {
            send();
        }
        if ((level.getGameTime() + worldPosition.asLong()) % INTERVAL == 0) {
            hand(POWERED);
        }
    }

    private void hand(int most) {
        for (int z = -1; z <= 1 && most > 0; z++) {
            for (int y = 0; y <= 1 && most > 0; y++) {
                IItemHandler to = level.getCapability(Capabilities.ItemHandler.BLOCK, at(7, y, z), lift().getOpposite());
                if (to != null) {
                    most -= Loading.move(items, to, most, false);
                }
            }
        }
    }

    @Override
    void spill() {
        unloading.empty().forEach(stack -> Block.popResource(level, worldPosition, stack));
        super.spill();
    }

    @Override
    CompoundTag show(HolderLookup.Provider registries) {
        return unloading.save(registries);
    }

    @Override
    void shown(CompoundTag tag, HolderLookup.Provider registries) {
        unloading.load(tag, registries);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("grab", unloading.serializeNBT(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("grab")) {
            unloading.deserializeNBT(registries, tag.getCompound("grab"));
        }
    }
}

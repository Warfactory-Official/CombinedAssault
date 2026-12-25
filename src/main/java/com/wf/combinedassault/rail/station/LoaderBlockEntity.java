package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.function.Consumer;

/** Hopper over the track: fills from what touches the foot of the lift and from pipes, empties into the car under the chute. */
public class LoaderBlockEntity extends BlockEntity implements Loading.Machine {

    /** Items per {@link Loading#INTERVAL}, without and with power. */
    public static final int BY_HAND = 8;
    public static final int POWERED = 64;
    public static final int ENERGY_PER_ITEM = 20;
    private static final int CAPACITY = 100_000;
    /** Set by the client. */
    public static Consumer<LoaderBlockEntity> clientTick = loader -> {
    };

    public static Consumer<LoaderBlockEntity> clientGone = loader -> {
    };

    final ItemStackHandler hopper = new ItemStackHandler(18) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    final Power power = new Power();
    boolean free;
    private final Loading loading = new Loading();

    public LoaderBlockEntity(BlockPos pos, BlockState state) {
        super(StationContent.LOADER_ENTITY.get(), pos, state);
    }

    @Override
    public Loading loading() {
        return loading;
    }

    @Override
    public Direction lift() {
        return getBlockState().getValue(LoaderBlock.FACING);
    }

    @Override
    public Vec3 middle() {
        return LoaderFrame.chute(worldPosition, lift());
    }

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
        lift(batch);
        int moved = loading.work(level, middle(), hopper, batch);
        if (moved > 0 && powered) {
            power.spend(moved * ENERGY_PER_ITEM);
        }
        if (loading.takeChanged()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private void lift(int most) {
        for (int z = -1; z <= 1 && most > 0; z++) {
            for (int y = 1; y <= 2 && most > 0; y++) {
                BlockPos at = middleBlock().offset(LoaderFrame.turned(new BlockPos(4, y, z), lift()));
                IItemHandler from = level.getCapability(Capabilities.ItemHandler.BLOCK, at, lift().getOpposite());
                if (from != null) {
                    most -= Loading.move(from, hopper, most, false);
                }
            }
        }
    }

    private BlockPos middleBlock() {
        return LoaderFrame.middle(worldPosition, lift());
    }

    void spill() {
        for (int slot = 0; slot < hopper.getSlots(); slot++) {
            Block.popResource(level, worldPosition, hopper.getStackInSlot(slot));
        }
        if (!free) {
            Block.popResource(level, worldPosition, new ItemStack(StationContent.LOADER_ITEM.get()));
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) {
            clientGone.accept(this);
        }
    }

    /** Parts in other chunks answered null while this one was not loaded. */
    @Override
    public void onLoad() {
        super.onLoad();
        LoaderFrame.CELLS.keySet().forEach(cell -> level.invalidateCapabilities(middleBlock().offset(LoaderFrame.turned(cell, lift()))));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("hopper", hopper.serializeNBT(registries));
        tag.put("energy", power.serializeNBT(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("hopper")) {
            hopper.deserializeNBT(registries, tag.getCompound("hopper"));
            power.deserializeNBT(registries, tag.get("energy"));
        }
        if (tag.contains("open")) {
            loading.load(tag, registries);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return loading.save(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    final class Power extends EnergyStorage {

        private Power() {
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

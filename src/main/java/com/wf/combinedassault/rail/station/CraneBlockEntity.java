package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

/** Gantry over the track and the pad beside it. An empty hand takes the controls. */
public class CraneBlockEntity extends StationBlockEntity implements Lifting.Machine {

    /** Share of the full speed on the hand chain. */
    private static final float BY_HAND = 0.25F;
    /** FE per tick in motion, and per tonne on the hook. */
    private static final int MOVE = 40, PER_TONNE = 2;

    private final Lifting lifting = new Lifting();

    public CraneBlockEntity(BlockPos pos, BlockState state) {
        super(StationContent.CRANE_ENTITY.get(), pos, state);
    }

    @Override
    public Lifting lifting() {
        return lifting;
    }

    @Override
    void tick() {
        if (!(level instanceof ServerLevel server)) {
            lifting.tickClient(level, middle(), lift());
            return;
        }
        int needed = MOVE + (int) (lifting.mass() / 1000) * PER_TONNE;
        boolean powered = power.getEnergyStored() >= needed;
        lifting.tick(server, middle(), lift(), powered ? 1 : BY_HAND);
        if (lifting.moving()) {
            if (powered) {
                power.spend(needed);
            }
            setChanged();
        }
        if (lifting.takeChanged()) {
            setChanged();
            send();
        }
    }

    @Override
    public boolean clicked(Player player) {
        if (level.isClientSide) {
            Lifting.steer.accept(this);
        }
        return true;
    }

    @Override
    void spill() {
        lifting.drop(level);
        super.spill();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        lifting.unload();
    }

    @Override
    CompoundTag show(HolderLookup.Provider registries) {
        return lifting.save(registries);
    }

    @Override
    void shown(CompoundTag tag, HolderLookup.Provider registries) {
        lifting.load(tag, registries);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("crane", lifting.serializeNBT(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("crane")) {
            lifting.deserializeNBT(registries, tag.getCompound("crane"));
        }
    }
}

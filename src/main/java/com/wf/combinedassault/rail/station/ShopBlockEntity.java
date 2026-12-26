package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Hall over two tracks, repairs on the second. An empty hand sends the nearer car across, plates go in by hand. */
public class ShopBlockEntity extends StationBlockEntity implements Hoisting.Machine, Mending.Machine {

    /** Share of the full speed on the hand chain. */
    private static final float BY_HAND = 0.25F;
    /** FE per tick in motion, and per tonne on the shoes. */
    private static final int MOVE = 40, PER_TONNE = 1, MEND = 60;

    private final Hoisting hoisting = new Hoisting();
    private final Mending mending = new Mending();

    public ShopBlockEntity(BlockPos pos, BlockState state) {
        super(StationContent.SHOP_ENTITY.get(), pos, state);
    }

    @Override
    public Hoisting hoisting() {
        return hoisting;
    }

    @Override
    public Mending mending() {
        return mending;
    }

    @Override
    boolean takes(ItemStack stack) {
        return stack.is(Mending.PLATES);
    }

    @Override
    boolean handed(ItemStack stack) {
        return takes(stack);
    }

    /** Slot with a plate, -1: none. */
    private int plate() {
        for (int slot = 0; slot < items.getSlots(); slot++) {
            if (!items.getStackInSlot(slot).isEmpty()) {
                return slot;
            }
        }
        return -1;
    }

    @Override
    void tick() {
        if (!(level instanceof ServerLevel server)) {
            hoisting.tickClient(level, middle());
            return;
        }
        int needed = MOVE + (int) (hoisting.mass() / 1000) * PER_TONNE;
        boolean powered = power.getEnergyStored() >= needed;
        hoisting.tick(server, middle(), lift(), powered ? 1 : BY_HAND);
        if (hoisting.moving()) {
            if (powered) {
                power.spend(needed);
            }
            setChanged();
        }
        int plate = plate();
        if (mending.tick(server, middle(), lift(), plate >= 0 && power.getEnergyStored() >= MEND)) {
            items.extractItem(plate, 1, false);
        }
        if (mending.working()) {
            power.spend(MEND);
        }
        if (hoisting.takeChanged() | mending.takeChanged()) {
            setChanged();
            send();
        }
    }

    @Override
    boolean clicked(Player player) {
        if (level instanceof ServerLevel server) {
            hoisting.shift(server, middle(), lift(), Hoisting.nearer(level, middle(), lift(), player.position()), refusal -> {
                if (refusal != Hoisting.Refusal.NONE) {
                    player.displayClientMessage(refusal.text(), true);
                }
            });
        }
        return true;
    }

    @Override
    CompoundTag show(HolderLookup.Provider registries) {
        CompoundTag tag = hoisting.save();
        tag.putBoolean("mending", mending.working());
        return tag;
    }

    @Override
    void shown(CompoundTag tag, HolderLookup.Provider registries) {
        hoisting.load(tag, Hoisting.SLACK);
        mending.show(tag.getBoolean("mending"));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("hoist", hoisting.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("hoist")) {
            hoisting.load(tag.getCompound("hoist"), 0);
        }
    }
}

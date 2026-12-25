package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

/** Tank with a hose: between the car and what touches its outer foot; pipes reach the tank too. An empty hand turns it round. */
public class FluidBlockEntity extends StationBlockEntity implements Hosing.Machine {

    /** mB per tick, without and with power. */
    public static final int BY_HAND = 25;
    public static final int POWERED = 200;
    private static final int ENERGY_PER_BUCKET = 200;
    private static final int CAPACITY = 32_000;
    private static final int INTERVAL = 10;

    final FluidTank tank = new FluidTank(CAPACITY) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };
    private final Hosing hosing = new Hosing();
    private boolean fills = true;

    public FluidBlockEntity(BlockPos pos, BlockState state) {
        super(StationContent.FLUID_ENTITY.get(), pos, state);
    }

    @Override
    public Hosing hosing() {
        return hosing;
    }

    @Override
    void tick() {
        if (level.isClientSide) {
            hosing.tickClient();
            return;
        }
        boolean powered = power.getEnergyStored() >= POWERED * ENERGY_PER_BUCKET / 1000;
        int moved = hosing.tick(level, middle(), lift(), tank, fills, powered ? POWERED : BY_HAND);
        if (moved > 0 && powered) {
            power.spend(moved * ENERGY_PER_BUCKET / 1000);
        }
        if (hosing.takeChanged()) {
            send();
        }
        if ((level.getGameTime() + worldPosition.asLong()) % INTERVAL == 0) {
            exchange(POWERED * INTERVAL);
        }
    }

    private void exchange(int most) {
        for (int z = -2; z <= 2 && most > 0; z++) {
            for (int y = 0; y <= 1 && most > 0; y++) {
                IFluidHandler next = level.getCapability(Capabilities.FluidHandler.BLOCK, at(7, y, z), lift().getOpposite());
                if (next != null) {
                    most -= (fills ? FluidUtil.tryFluidTransfer(tank, next, most, true) : FluidUtil.tryFluidTransfer(next, tank, most, true)).getAmount();
                }
            }
        }
    }

    @Override
    public boolean clicked(Player player) {
        if (!level.isClientSide) {
            fills = !fills;
            setChanged();
            player.displayClientMessage(Component.translatable("rail.combinedassault.pump_" + (fills ? "loads" : "unloads")), true);
        }
        return true;
    }

    @Override
    CompoundTag show(HolderLookup.Provider registries) {
        return hosing.save(registries);
    }

    @Override
    void shown(CompoundTag tag, HolderLookup.Provider registries) {
        hosing.load(tag, registries);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("tank", tank.writeToNBT(registries, new CompoundTag()));
        tag.putBoolean("fills", fills);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("tank")) {
            tank.readFromNBT(registries, tag.getCompound("tank"));
            fills = tag.getBoolean("fills");
        }
    }
}

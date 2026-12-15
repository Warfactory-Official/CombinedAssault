package com.wf.combinedassault.energy;

import com.wf.combinedassault.energy.pojo.CargoTankInfo;
import net.minecraft.nbt.CompoundTag;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Bulk tank ({@code energy_info.cargo_tank}), source of hose refuelling. One fluid at a time; empty clears it. Server state only. */
public final class VehicleCargoTank implements IFluidHandler {

    private final int capacity;
    private final FuelSpec accepts;
    private Fluid fluid = Fluids.EMPTY;
    private int amount;

    public VehicleCargoTank(CargoTankInfo info) {
        if (info.capacity <= 0) {
            throw new IllegalArgumentException("cargo_tank.capacity must be > 0");
        }
        this.capacity = info.capacity;
        this.accepts = FuelSpec.declared(info.fluids);
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public @NotNull FluidStack getFluidInTank(int tank) {
        return amount <= 0 ? FluidStack.EMPTY : new FluidStack(fluid, amount);
    }

    @Override
    public int getTankCapacity(int tank) {
        return capacity;
    }

    @Override
    public boolean isFluidValid(int tank, @NotNull FluidStack stack) {
        return canAccept(stack.getFluid());
    }

    public boolean accepts(Fluid candidate) {
        return accepts.accepts(candidate);
    }

    public List<String> describeAccepted() {
        return accepts.describe();
    }

    public boolean canAccept(Fluid candidate) {
        return accepts(candidate) && (amount <= 0 || fluid == candidate);
    }

    public boolean isFull() {
        return amount >= capacity;
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource.isEmpty() || !canAccept(resource.getFluid())) {
            return 0;
        }
        int filled = Math.min(capacity - amount, resource.getAmount());
        if (filled > 0 && action.execute()) {
            fluid = resource.getFluid();
            amount += filled;
        }
        return Math.max(filled, 0);
    }

    @Override
    public @NotNull FluidStack drain(FluidStack resource, FluidAction action) {
        return resource.isEmpty() || amount <= 0 || fluid != resource.getFluid()
                ? FluidStack.EMPTY : drain(resource.getAmount(), action);
    }

    @Override
    public @NotNull FluidStack drain(int maxDrain, FluidAction action) {
        int drained = Math.min(maxDrain, amount);
        if (drained <= 0) {
            return FluidStack.EMPTY;
        }
        FluidStack out = new FluidStack(fluid, drained);
        if (action.execute()) {
            amount -= drained;
            if (amount == 0) {
                fluid = Fluids.EMPTY;
            }
        }
        return out;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (amount > 0) {
            tag.putString("Fluid", String.valueOf(FuelSpec.idOf(fluid)));
            tag.putInt("Amount", amount);
        }
        return tag;
    }

    /** Unregistered fluid or over-capacity amount in a save => tank loads empty / clamped. */
    public void load(CompoundTag tag) {
        Fluid saved = Nbt.contains(tag, "Fluid", Tag.TAG_STRING) ? FuelSpec.fluidOf(Nbt.getString(tag, "Fluid")) : Fluids.EMPTY;
        amount = saved == Fluids.EMPTY ? 0 : Math.min(capacity, Nbt.getInt(tag, "Amount"));
        fluid = amount > 0 ? saved : Fluids.EMPTY;
    }
}

package com.wf.combinedassault.rocket.ground;

import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

public final class PadBlockEntity extends BlockEntity implements Pad.Machine {

    private final Pad pad = new Pad();
    private final IFluidHandler endless = new Endless();

    public PadBlockEntity(BlockPos pos, BlockState state) {
        super(PadContent.PAD_ENTITY.get(), pos, state);
    }

    void tick() {
        if (!(level instanceof ServerLevel server)) {
            pad.tickClient();
            return;
        }
        pad.tick(server, worldPosition, this);
        if (!isRemoved() && pad.takeChanged()) {
            setChanged();
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public Vec3 base() {
        return Vec3.atBottomCenterOf(worldPosition.above());
    }

    @Override
    public boolean whole() {
        return true;
    }

    @Override
    public IFluidHandler supply() {
        return endless;
    }

    @Override
    public Pad pad() {
        return pad;
    }

    @Override
    public void wrecked() {
        level.removeBlock(worldPosition, false);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("pad", pad.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (Nbt.contains(tag, "pad")) {
            pad.load(Nbt.getCompound(tag, "pad"));
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = Nbt.tag();
        tag.put("pad", pad.save());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    private static final class Endless implements IFluidHandler {

        private static Fluid fluid(int tank) {
            return tank == 0 ? PadContent.first(PadContent.KEROSENE) : PadContent.LIQUID_OXYGEN.get();
        }

        @Override
        public int getTanks() {
            return 2;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            Fluid fluid = fluid(tank);
            return fluid == Fluids.EMPTY ? FluidStack.EMPTY : new FluidStack(fluid, Integer.MAX_VALUE);
        }

        @Override
        public int getTankCapacity(int tank) {
            return Integer.MAX_VALUE;
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return stack.is(fluid(tank));
        }

        @Override
        public int fill(FluidStack stack, FluidAction action) {
            return stack.getAmount();
        }

        @Override
        public FluidStack drain(FluidStack stack, FluidAction action) {
            return stack.copy();
        }

        @Override
        public FluidStack drain(int most, FluidAction action) {
            return getFluidInTank(0).isEmpty() ? FluidStack.EMPTY : new FluidStack(fluid(0), most);
        }
    }
}

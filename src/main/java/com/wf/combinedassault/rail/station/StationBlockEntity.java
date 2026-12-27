package com.wf.combinedassault.rail.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.function.Consumer;

/** Core of a station: its items, its power, both reached from every block of it. */
public abstract class StationBlockEntity extends BlockEntity implements StationMachine {

    public static final int ENERGY_PER_ITEM = 20;
    private static final int CAPACITY = 100_000;
    /** Set by the client. */
    public static Consumer<StationBlockEntity> clientTick = station -> {
    };

    public static Consumer<StationBlockEntity> clientGone = station -> {
    };

    final ItemStackHandler items = new ItemStackHandler(18) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return takes(stack);
        }
    };
    final Power power;
    boolean free;

    StationBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        this(type, pos, state, CAPACITY);
    }

    StationBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int capacity) {
        super(type, pos, state);
        power = new Power(capacity);
    }

    abstract void tick();

    /** To the client; key {@code "station"} apart from what is saved. */
    abstract CompoundTag show(HolderLookup.Provider registries);

    abstract void shown(CompoundTag tag, HolderLookup.Provider registries);

    private StationFrame frame() {
        return ((StationBlock) getBlockState().getBlock()).frame;
    }

    @Override
    public Direction lift() {
        return getBlockState().getValue(StationBlock.FACING);
    }

    @Override
    public Vec3 middle() {
        return frame().foot(worldPosition, lift());
    }

    /** World position of a cell. */
    BlockPos at(int x, int y, int z) {
        return frame().middle(worldPosition, lift()).offset(StationFrame.turned(new BlockPos(x, y, z), lift()));
    }

    boolean takes(ItemStack stack) {
        return true;
    }

    /** Goes into {@link #items} from the hand. */
    boolean handed(ItemStack stack) {
        return false;
    }

    /** Empty hand. */
    boolean clicked(Player player) {
        return false;
    }

    void send() {
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    void spill() {
        for (int slot = 0; slot < items.getSlots(); slot++) {
            Block.popResource(level, worldPosition, items.getStackInSlot(slot));
        }
        if (!free) {
            Block.popResource(level, worldPosition, new ItemStack(getBlockState().getBlock()));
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
        frame().cells.forEach(cell -> level.invalidateCapabilities(at(cell.getX(), cell.getY(), cell.getZ())));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("items", items.serializeNBT(registries));
        tag.put("energy", power.serializeNBT(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("items")) {
            items.deserializeNBT(registries, tag.getCompound("items"));
            power.deserializeNBT(registries, tag.get("energy"));
        }
        if (tag.contains("station")) {
            shown(tag.getCompound("station"), registries);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("station", show(registries));
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    final class Power extends EnergyStorage {

        private Power(int capacity) {
            super(capacity, capacity, 0);
        }

        @Override
        public int receiveEnergy(int offered, boolean simulate) {
            int taken = super.receiveEnergy(offered, simulate);
            if (taken > 0 && !simulate) {
                setChanged();
            }
            return taken;
        }

        void spend(int amount) {
            energy -= amount;
            setChanged();
        }
    }
}

package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.rail.car.RailCar;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Hopper over the track: fills from what touches the foot of the lift and from pipes, empties into the car under the chute. */
public class LoaderBlockEntity extends BlockEntity {

    public static final int INTERVAL = 10;
    /** Items per {@link #INTERVAL}, without and with power. */
    public static final int BY_HAND = 8;
    public static final int POWERED = 64;
    public static final int ENERGY_PER_ITEM = 20;
    /** Ticks from shut to pouring. */
    public static final int CHUTE_TICKS = 32;
    private static final int LINGER = 40;
    private static final int CAPACITY = 100_000;
    /** The chute clears the car's end by this much. */
    private static final double END = 1.2;
    private static final int KINDS = 2;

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
    /** Client only: the falling items. */
    public Object fx;

    private boolean open;
    private boolean pouring;
    private int chute;
    private int chuteBefore;
    private int idle;
    private double surface;
    private List<ItemStack> samples = List.of();

    public LoaderBlockEntity(BlockPos pos, BlockState state) {
        super(StationContent.LOADER_ENTITY.get(), pos, state);
    }

    public Direction lift() {
        return getBlockState().getValue(LoaderBlock.FACING);
    }

    /** Foot of the machine, middle of the track. */
    public Vec3 middle() {
        return LoaderFrame.chute(worldPosition, lift());
    }

    public boolean pouring() {
        return pouring && chute == CHUTE_TICKS;
    }

    public float chute(float partial) {
        return Mth.lerp(partial, chuteBefore, chute) / CHUTE_TICKS;
    }

    /** What falls, at most {@value #KINDS} kinds. */
    public List<ItemStack> samples() {
        return samples;
    }

    /** World height of the cargo under the chute. */
    public double surface() {
        return surface;
    }

    void tick() {
        chuteBefore = chute;
        chute = Mth.clamp(chute + (open ? 1 : -1), 0, CHUTE_TICKS);
        if (level.isClientSide) {
            clientTick.accept(this);
            return;
        }
        if (chute != chuteBefore && (chuteBefore == 0 || chuteBefore == CHUTE_TICKS)) {
            level.playSound(null, BlockPos.containing(middle().add(0, 7, 0)), SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1, 0.6F);
        }
        if ((level.getGameTime() + worldPosition.asLong()) % INTERVAL == 0) {
            work();
        }
    }

    private void work() {
        boolean powered = power.getEnergyStored() >= POWERED * ENERGY_PER_ITEM;
        int batch = powered ? POWERED : BY_HAND;
        lift(batch);
        RailCar car = car();
        int moved = car == null ? 0 : pour(car, batch, chute < CHUTE_TICKS);
        if (moved > 0 && chute == CHUTE_TICKS && powered) {
            power.spend(moved * ENERGY_PER_ITEM);
        }
        idle = moved > 0 ? 0 : idle + INTERVAL;
        show(car != null && (moved > 0 || open && idle < LINGER), moved > 0, car);
    }

    /** The car standing with its hold under the chute. */
    @Nullable
    public RailCar car() {
        Vec3 at = middle();
        for (RailCar car : level.getEntitiesOfClass(RailCar.class, new AABB(at, at.add(0, 6, 0)).inflate(1, 0, 1))) {
            double along = Math.hypot(car.getX() - at.x, car.getZ() - at.z);
            if (car.isRailed() && car.railSpeed() == 0 && car.hasContainer() && along < car.length() / 2 - END) {
                return car;
            }
        }
        return null;
    }

    private void lift(int most) {
        for (int z = -1; z <= 1 && most > 0; z++) {
            for (int y = 1; y <= 2 && most > 0; y++) {
                BlockPos at = middleBlock().offset(LoaderFrame.turned(new BlockPos(4, y, z), lift()));
                IItemHandler from = level.getCapability(Capabilities.ItemHandler.BLOCK, at, lift().getOpposite());
                if (from != null) {
                    most -= move(from, hopper, most, false);
                }
            }
        }
    }

    private BlockPos middleBlock() {
        return LoaderFrame.middle(worldPosition, lift());
    }

    private int pour(RailCar car, int most, boolean simulate) {
        return move(hopper, car.getItemHandler(), most, simulate);
    }

    private static int move(IItemHandler from, IItemHandler to, int most, boolean simulate) {
        int moved = 0;
        for (int slot = 0; slot < from.getSlots() && moved < most; slot++) {
            ItemStack offered = from.extractItem(slot, most - moved, true);
            if (offered.isEmpty()) {
                continue;
            }
            int fits = offered.getCount() - ItemHandlerHelper.insertItemStacked(to, offered, true).getCount();
            if (fits > 0 && !simulate) {
                ItemHandlerHelper.insertItemStacked(to, from.extractItem(slot, fits, false), false);
            }
            moved += fits;
        }
        return moved;
    }

    private void show(boolean open, boolean pouring, @Nullable RailCar car) {
        List<ItemStack> kinds = new ArrayList<>();
        for (int slot = 0; pouring && slot < hopper.getSlots() && kinds.size() < KINDS; slot++) {
            ItemStack stack = hopper.getStackInSlot(slot);
            if (!stack.isEmpty() && kinds.stream().noneMatch(kind -> ItemStack.isSameItemSameComponents(kind, stack))) {
                kinds.add(stack.copyWithCount(1));
            }
        }
        // a batch can empty the hopper: what fell last goes on falling
        List<ItemStack> now = kinds.isEmpty() ? samples : kinds;
        double height = car == null ? surface : Math.round(car.cargoSurface() * 8) / 8.0;
        if (open != this.open || pouring != this.pouring || height != surface || !same(now, samples)) {
            this.open = open;
            this.pouring = pouring;
            surface = height;
            samples = now;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static boolean same(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!ItemStack.isSameItemSameComponents(a.get(i), b.get(i))) {
                return false;
            }
        }
        return true;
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
            open = tag.getBoolean("open");
            pouring = tag.getBoolean("pouring");
            surface = tag.getDouble("surface");
            samples = tag.getList("samples", Tag.TAG_COMPOUND).stream().map(kind -> ItemStack.parseOptional(registries, (CompoundTag) kind)).toList();
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("open", open);
        tag.putBoolean("pouring", pouring);
        tag.putDouble("surface", surface);
        ListTag kinds = new ListTag();
        samples.forEach(kind -> kinds.add(kind.save(registries)));
        tag.put("samples", kinds);
        return tag;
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

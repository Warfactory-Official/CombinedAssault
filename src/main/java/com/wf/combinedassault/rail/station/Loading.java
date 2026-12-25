package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.rail.car.RailCar;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Chute over the track and what pours out of it into the car below. Owner: ticks it on both sides, sends {@link #save} when {@link #takeChanged}. */
public final class Loading {

    public static final int INTERVAL = 10;
    /** Ticks from shut to pouring. */
    public static final int CHUTE_TICKS = 32;
    private static final int LINGER = 40;
    /** The chute clears the car's end by this much. */
    private static final double END = 1.2;
    private static final int KINDS = 2;

    /** Client only: the falling items. */
    public Object fx;

    private boolean open;
    private boolean pouring;
    private boolean changed;
    private int chute;
    private int chuteBefore;
    private int idle;
    private double surface;
    private List<ItemStack> samples = List.of();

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

    /** {@code middle}: foot of the machine, middle of the track. */
    public void tick(Level level, Vec3 middle) {
        chuteBefore = chute;
        chute = Mth.clamp(chute + (open ? 1 : -1), 0, CHUTE_TICKS);
        if (!level.isClientSide && chute != chuteBefore && (chuteBefore == 0 || chuteBefore == CHUTE_TICKS)) {
            level.playSound(null, BlockPos.containing(middle.add(0, 7, 0)), SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1, 0.6F);
        }
    }

    /** Every {@link #INTERVAL}, server. Returns the items moved. */
    public int work(Level level, Vec3 middle, IItemHandler from, int most) {
        RailCar car = car(level, middle);
        boolean ready = chute == CHUTE_TICKS;
        int moved = car == null ? 0 : move(from, car.getItemHandler(), most, !ready);
        idle = moved > 0 ? 0 : idle + INTERVAL;
        show(from, car != null && (moved > 0 || open && idle < LINGER), moved > 0, car);
        return ready ? moved : 0;
    }

    public void shut() {
        show(null, false, false, null);
    }

    public boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    /** The car standing with its hold under the chute. */
    @Nullable
    public static RailCar car(Level level, Vec3 middle) {
        for (RailCar car : level.getEntitiesOfClass(RailCar.class, new AABB(middle, middle.add(0, 6, 0)).inflate(1, 0, 1))) {
            double along = Math.hypot(car.getX() - middle.x, car.getZ() - middle.z);
            if (car.isRailed() && car.railSpeed() == 0 && car.hasContainer() && along < car.length() / 2 - END) {
                return car;
            }
        }
        return null;
    }

    public static int move(IItemHandler from, IItemHandler to, int most, boolean simulate) {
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

    private void show(@Nullable IItemHandler from, boolean open, boolean pouring, @Nullable RailCar car) {
        List<ItemStack> kinds = new ArrayList<>();
        for (int slot = 0; pouring && slot < from.getSlots() && kinds.size() < KINDS; slot++) {
            ItemStack stack = from.getStackInSlot(slot);
            if (!stack.isEmpty() && kinds.stream().noneMatch(kind -> ItemStack.isSameItemSameComponents(kind, stack))) {
                kinds.add(stack.copyWithCount(1));
            }
        }
        // a batch can empty the source: what fell last goes on falling
        List<ItemStack> now = kinds.isEmpty() ? samples : kinds;
        double height = car == null ? surface : Math.round(car.cargoSurface() * 8) / 8.0;
        if (open != this.open || pouring != this.pouring || height != surface || !ItemStack.listMatches(now, samples)) {
            this.open = open;
            this.pouring = pouring;
            surface = height;
            samples = now;
            changed = true;
        }
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("open", open);
        tag.putBoolean("pouring", pouring);
        tag.putDouble("surface", surface);
        ListTag kinds = new ListTag();
        samples.forEach(kind -> kinds.add(kind.save(registries)));
        tag.put("samples", kinds);
        return tag;
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        open = tag.getBoolean("open");
        pouring = tag.getBoolean("pouring");
        surface = tag.getDouble("surface");
        samples = tag.getList("samples", Tag.TAG_COMPOUND).stream().map(kind -> ItemStack.parseOptional(registries, (CompoundTag) kind)).toList();
    }

    /** Block entity with a chute; {@link com.wf.combinedassault.rail.station.client.LoadingVisual} draws it. */
    public interface Machine {

        Loading loading();

        /** Foot of the machine, middle of the track. */
        Vec3 middle();

        /** From the track to the lift. */
        Direction lift();

        /** Draw the model. */
        default boolean assembled() {
            return true;
        }
    }
}

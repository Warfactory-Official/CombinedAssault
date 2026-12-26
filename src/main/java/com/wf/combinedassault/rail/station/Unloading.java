package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.rail.RailSounds;
import com.wf.combinedassault.rail.car.RailCar;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * Grab that takes a load out of the car below, carries it to the bin and drops it there: one trip after another.
 * Owner: ticks it on both sides, sends {@link #save} when {@link #takeChanged}; saved whole, load included.
 */
public final class Unloading implements INBTSerializable<CompoundTag> {

    /** Steps of one trip: down until, shut until, up until, over the bin at, drops at, back over the track. */
    private static final int OPEN = 10, DOWN = 45, SHUT = 60, UP = 90, OVER = 115, DROP = 127;
    public static final int TRIP = 160;
    private static final int JAW_STEPS = 10;
    /** Of the drawn machine, tools/internal/model_station.py: way of the trolley, of the grab; middle and floor of the bin. */
    public static final float TRAVEL = 4.2F, DEPTH = 4;
    public static final double BIN = 4.5, BIN_FLOOR = 1;
    /** Shut tip over the track block. */
    private static final double TIP = 5.1;
    /** The tip digs in by this much. */
    private static final double BITE = 0.35;
    private static final int KINDS = 4;

    /** Client only: the falling items. */
    public Object fx;

    private final List<ItemStack> load = new ArrayList<>();
    private List<ItemStack> samples = List.of();
    private boolean running;
    private boolean changed;
    private int speed = 1;
    private int step;
    private int stepBefore;
    private int jaws;
    private int jawsBefore;
    /** Share of {@link #DEPTH}. */
    private float reach;
    private int moved;

    /** 0 = over the track, 1 = over the bin. */
    public float travel(float partial) {
        float at = Mth.lerp(partial, stepBefore, step);
        return at < DROP ? smooth(UP, OVER, at) : 1 - smooth(DROP + 5, TRIP, at);
    }

    /** 0 = up, 1 = cables all out. */
    public float lowered(float partial) {
        float at = Mth.lerp(partial, stepBefore, step);
        return reach * (at < SHUT ? smooth(OPEN, DOWN, at) : 1 - smooth(SHUT, UP, at));
    }

    /** 0 = shut, 1 = open. */
    public float jaws(float partial) {
        return Mth.lerp(partial, jawsBefore, jaws) / JAW_STEPS;
    }

    private static float smooth(int from, int to, float at) {
        float share = Mth.clamp((at - from) / (to - from), 0, 1);
        return share * share * (3 - 2 * share);
    }

    /** In the grab, at most {@value #KINDS} kinds. */
    public List<ItemStack> samples() {
        return samples;
    }

    public boolean carrying() {
        return step >= SHUT && step < DROP + 4 && !samples.isEmpty();
    }

    public boolean dropping() {
        return step > DROP && step <= DROP + 8 && !samples.isEmpty();
    }

    public boolean running() {
        return running;
    }

    /** Items of the last trip. */
    public int moved() {
        return moved;
    }

    public boolean idle() {
        return !running && step == 0;
    }

    /** False while it waits, for room in the bin too. */
    public boolean moving() {
        return step != stepBefore;
    }

    /**
     * Server. {@code speed}: steps per tick; {@code most}: items per trip. Returns the items taken out of the car this tick.
     * {@code speed == 0} stops the grab where it is.
     */
    public int tick(Level level, Vec3 middle, IItemHandler bin, int speed, int most) {
        if (speed != this.speed) {
            this.speed = speed;
            changed = true;
        }
        RailCar car = running ? step < SHUT ? Loading.car(level, middle) : null : level.getGameTime() % 10 == 0 ? Loading.car(level, middle) : null;
        int taken = 0;
        if (step == 0 && !running && speed > 0 && car != null && fits(car.getItemHandler(), bin)) {
            running = true;
            reach = (float) Mth.clamp((TIP + BITE - (car.cargoSurface() - middle.y)) / DEPTH, 0, 1);
            changed = true;
        }
        int before = step;
        advance();
        if (before < SHUT && step >= SHUT) {
            taken = car == null ? 0 : take(car.getItemHandler(), bin, most);
            moved = taken;
            RailSounds.at((ServerLevel) level, middle.add(0, 3, 0), RailSounds.GRAB_BITE);
        } else if (step > OPEN && step < SHUT && car == null) {
            // the car left: up again from the same height
            float down = lowered(1);
            step = SHUT;
            while (step < UP && lowered(1) > down) {
                step++;
            }
            stepBefore = step;
            changed = true;
        }
        if (step >= UP && load.isEmpty() && step < DROP) {
            step = stepBefore = 0;
            running = false;
            moved = 0;
            changed = true;
        }
        if (step == DROP && !load.isEmpty()) {
            drop(bin);
            if (load.isEmpty()) {
                RailSounds.at((ServerLevel) level, middle.add(0, 3, 0), RailSounds.GRAB_DROP);
                changed = true;
            }
        }
        if (step == TRIP) {
            step = 0;
            stepBefore = 0;
            running = false;
            samples = List.of();
            changed = true;
        }
        return taken;
    }

    /** Client. */
    public void tickClient() {
        advance();
    }

    private void advance() {
        stepBefore = step;
        jawsBefore = jaws;
        if (running) {
            for (int stop : new int[]{SHUT, DROP, TRIP}) {
                if (step < stop) {
                    step = Math.min(step + speed, stop);
                    break;
                }
            }
            // the load does not fit the bin yet
            if (stepBefore == DROP && !load.isEmpty()) {
                step = DROP;
            }
        }
        if (speed > 0) {
            boolean open = running && (step > 0 && step < DOWN || step >= DROP && step < TRIP - 20 && load.isEmpty());
            jaws = Mth.clamp(jaws + (open ? speed : -speed), 0, JAW_STEPS);
        }
    }

    private static boolean fits(IItemHandler from, IItemHandler bin) {
        for (int slot = 0; slot < from.getSlots(); slot++) {
            ItemStack offered = from.extractItem(slot, 1, true);
            if (!offered.isEmpty() && ItemHandlerHelper.insertItemStacked(bin, offered, true).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** No more than the bin has room for: the grab opens only over room for its whole load. */
    private int take(IItemHandler from, IItemHandler bin, int most) {
        IItemHandler room = copy(bin);
        int taken = 0;
        List<ItemStack> kinds = new ArrayList<>();
        for (int slot = 0; slot < from.getSlots() && taken < most; slot++) {
            ItemStack offered = from.extractItem(slot, most - taken, true);
            int fits = offered.getCount() - ItemHandlerHelper.insertItemStacked(room, offered, false).getCount();
            if (fits == 0) {
                continue;
            }
            ItemStack stack = from.extractItem(slot, fits, false);
            taken += stack.getCount();
            load.add(stack);
            if (kinds.size() < KINDS && kinds.stream().noneMatch(kind -> ItemStack.isSameItemSameComponents(kind, stack))) {
                kinds.add(stack.copyWithCount(1));
            }
        }
        samples = kinds;
        changed = true;
        return taken;
    }

    private static IItemHandler copy(IItemHandler bin) {
        ItemStackHandler copy = new ItemStackHandler(bin.getSlots()) {
            @Override
            public int getSlotLimit(int slot) {
                return bin.getSlotLimit(slot);
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return bin.isItemValid(slot, stack);
            }
        };
        for (int slot = 0; slot < bin.getSlots(); slot++) {
            copy.setStackInSlot(slot, bin.getStackInSlot(slot).copy());
        }
        return copy;
    }

    private void drop(IItemHandler bin) {
        load.replaceAll(stack -> ItemHandlerHelper.insertItemStacked(bin, stack, false));
        load.removeIf(ItemStack::isEmpty);
    }

    /** What hangs in the grab, left to the caller. */
    public List<ItemStack> empty() {
        List<ItemStack> left = List.copyOf(load);
        load.clear();
        samples = List.of();
        running = false;
        step = stepBefore = 0;
        changed = true;
        return left;
    }

    public boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("running", running);
        tag.putInt("speed", speed);
        tag.putInt("step", step);
        tag.putInt("jaws", jaws);
        tag.putFloat("reach", reach);
        tag.putBoolean("full", !load.isEmpty());
        tag.put("samples", list(samples, registries));
        return tag;
    }

    /** Client: of {@link #save}. */
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        read(tag, registries);
        // stands in for the load: holds the grab over a full bin
        load.clear();
        if (tag.getBoolean("full")) {
            load.addAll(samples);
        }
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        CompoundTag tag = save(registries);
        tag.put("load", list(load, registries));
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        read(tag, registries);
        load.clear();
        load.addAll(stacks(tag, "load", registries));
    }

    private void read(CompoundTag tag, HolderLookup.Provider registries) {
        running = tag.getBoolean("running");
        speed = tag.getInt("speed");
        step = stepBefore = tag.getInt("step");
        jaws = jawsBefore = tag.getInt("jaws");
        reach = tag.getFloat("reach");
        samples = stacks(tag, "samples", registries);
    }

    /** Saved with its count apart: a load can hold more than a stack of 99. */
    private static ListTag list(List<ItemStack> stacks, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (ItemStack stack : stacks) {
            CompoundTag entry = new CompoundTag();
            entry.put("item", stack.copyWithCount(1).save(registries));
            entry.putInt("count", stack.getCount());
            list.add(entry);
        }
        return list;
    }

    private static List<ItemStack> stacks(CompoundTag tag, String key, HolderLookup.Provider registries) {
        return tag.getList(key, Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .map(entry -> ItemStack.parseOptional(registries, entry.getCompound("item")).copyWithCount(entry.getInt("count")))
                .filter(stack -> !stack.isEmpty()).toList();
    }

    /** Block entity with a grab; {@link com.wf.combinedassault.rail.station.client.UnloadingVisual} draws it. */
    public interface Machine extends StationMachine {

        Unloading unloading();
    }
}

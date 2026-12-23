package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.wflib.missile.api.MissileItem;
import net.minecraft.world.item.ItemStack;

import java.util.function.BiFunction;

/** A car's missile racks as its cargo slots, holder after holder: what hoppers and schedules see. */
final class Cradles {

    private final RailCar car;

    Cradles(RailCar car) {
        this.car = car;
    }

    boolean any() {
        return size() > 0;
    }

    int size() {
        int size = 0;
        for (PartUnit<?> part : car.getPartUnits()) {
            size += part instanceof MissileHolderUnit holder ? holder.getCapacity() : 0;
        }
        return size;
    }

    private <T> T at(int slot, T none, BiFunction<MissileHolderUnit, Integer, T> use) {
        int left = slot;
        for (PartUnit<?> part : car.getPartUnits()) {
            if (part instanceof MissileHolderUnit holder) {
                if (left >= 0 && left < holder.getCapacity()) {
                    return use.apply(holder, left);
                }
                left -= holder.getCapacity();
            }
        }
        return none;
    }

    ItemStack get(int slot) {
        return at(slot, ItemStack.EMPTY, MissileHolderUnit::round);
    }

    ItemStack take(int slot) {
        return at(slot, ItemStack.EMPTY, MissileHolderUnit::take);
    }

    boolean takes(int slot, ItemStack stack) {
        return at(slot, false, (holder, i) -> holder.canLoad(i, stack));
    }

    void set(int slot, ItemStack stack) {
        take(slot);
        if (!stack.isEmpty()) {
            at(slot, null, (holder, i) -> {
                holder.load(i, stack);
                return null;
            });
        }
    }

    /** Fullest holder: they may share the room. */
    double fill() {
        double fill = 0;
        for (PartUnit<?> part : car.getPartUnits()) {
            if (part instanceof MissileHolderUnit holder && holder.getCapacity() > 0) {
                fill = Math.max(fill, (double) holder.loaded() / holder.getCapacity());
            }
        }
        return fill;
    }

    double kilograms() {
        double total = 0;
        for (int i = 0; i < size(); i++) {
            total += get(i).getItem() instanceof MissileItem missile ? missile.preset().massKg() : 0;
        }
        return total;
    }
}

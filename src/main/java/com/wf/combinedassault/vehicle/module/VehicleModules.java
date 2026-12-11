package com.wf.combinedassault.vehicle.module;

import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Pack {@code modules}: kinded item slots on the hull; what a module does = its reader (other mods). */
public final class VehicleModules {

    public record Slot(ResourceLocation kind, int count) {
    }

    @FunctionalInterface
    public interface Fit {
        boolean fits(AbstractVehicle vehicle, ResourceLocation kind, ItemStack module);
    }

    /** Any true answer => fits. */
    public static final OrderedRegistry<Fit> FITS = OrderedRegistry.create("combinedassault:module_fit");

    private List<Slot> layout = List.of();
    private NonNullList<ItemStack> items = NonNullList.create();
    /** Saved modules read before the def laid the slots out. */
    @Nullable
    private ListTag pending;
    @Nullable
    private HolderLookup.Provider pendingRegistries;

    /** Def (re)applied: contents kept by index, past the new size dropped. */
    public void layout(List<Slot> slots) {
        int n = slots.stream().mapToInt(Slot::count).sum();
        NonNullList<ItemStack> next = NonNullList.withSize(n, ItemStack.EMPTY);
        for (int i = 0; i < Math.min(n, items.size()); i++) {
            next.set(i, items.get(i));
        }
        layout = List.copyOf(slots);
        items = next;
        apply();
    }

    public int size() {
        return items.size();
    }

    @Nullable
    public ResourceLocation kind(int index) {
        int i = index;
        for (Slot s : layout) {
            if (i < s.count()) {
                return s.kind();
            }
            i -= s.count();
        }
        return null;
    }

    public ItemStack get(int index) {
        return items.get(index);
    }

    public void set(int index, ItemStack stack) {
        items.set(index, stack);
    }

    public static boolean fits(AbstractVehicle vehicle, ResourceLocation kind, ItemStack module) {
        for (Fit f : FITS.values()) {
            if (f.fits(vehicle, kind, module)) {
                return true;
            }
        }
        return false;
    }

    /** Non-empty modules in {@code kind} slots. */
    public List<ItemStack> installed(ResourceLocation kind) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            if (!items.get(i).isEmpty() && kind.equals(kind(i))) {
                out.add(items.get(i));
            }
        }
        return out;
    }

    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (int i = 0; i < items.size(); i++) {
            if (!items.get(i).isEmpty()) {
                CompoundTag e = (CompoundTag) items.get(i).save(registries);
                e.putInt("Slot", i);
                list.add(e);
            }
        }
        if (!list.isEmpty()) {
            tag.put("Modules", list);
        }
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        pending = tag.getList("Modules", Tag.TAG_COMPOUND);
        pendingRegistries = registries;
        apply();
    }

    private void apply() {
        if (pending == null || items.isEmpty()) {
            return;
        }
        for (Tag t : pending) {
            CompoundTag e = (CompoundTag) t;
            int slot = e.getInt("Slot");
            if (slot < items.size()) {
                items.set(slot, ItemStack.parse(pendingRegistries, e).orElse(ItemStack.EMPTY));
            }
        }
        pending = null;
        pendingRegistries = null;
    }
}

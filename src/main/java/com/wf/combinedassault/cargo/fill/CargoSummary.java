package com.wf.combinedassault.cargo.fill;

import com.wf.combinedassault.vehicle.entity.ContainerCraft;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What a client is told of a hold: up to {@link #KINDS} item kinds, their shares, a fill level. Coarse on purpose:
 * a stack moved in a full hold sends nothing.
 *
 * @param level occupied slots, in {@link #LEVELS}ths, rounded up
 * @param kinds ordered by item id
 */
public record CargoSummary(int level, List<Kind> kinds) {

    public static final int LEVELS = 32;
    public static final int SHARES = 16;
    public static final int KINDS = 4;
    /** Bytes a synced kind may take; past it the plain item. */
    private static final int MAX_KIND_BYTES = 2048;
    /** Not looks. */
    private static final List<DataComponentType<?>> STRIPPED = List.of(DataComponents.CONTAINER,
            DataComponents.BUNDLE_CONTENTS, DataComponents.BLOCK_ENTITY_DATA, DataComponents.ENTITY_DATA,
            DataComponents.BUCKET_ENTITY_DATA, DataComponents.WRITTEN_BOOK_CONTENT,
            DataComponents.WRITABLE_BOOK_CONTENT, DataComponents.LORE, DataComponents.CUSTOM_NAME,
            DataComponents.DAMAGE);

    /** @param share of the drawn cargo, 1..{@link #SHARES} */
    public record Kind(ItemStack item, int share) {
    }

    private static final class Sum {
        final ItemStack item;
        double weight;

        Sum(ItemStack item) {
            this.item = item;
        }

        String id() {
            return BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
        }
    }

    /** Empty tag: empty hold. */
    public static CompoundTag of(ContainerCraft craft) {
        List<Sum> sums = new ArrayList<>();
        int size = craft.getContainerSize();
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = craft.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack kind = stack.copyWithCount(1);
            STRIPPED.forEach(kind::remove);
            Sum sum = null;
            for (Sum other : sums) {
                if (ItemStack.isSameItemSameComponents(other.item, kind)) {
                    sum = other;
                    break;
                }
            }
            if (sum == null) {
                sums.add(sum = new Sum(kind));
            }
            sum.weight += (double) stack.getCount() / stack.getMaxStackSize();
        }
        CompoundTag tag = new CompoundTag();
        if (sums.isEmpty()) {
            return tag;
        }
        sums.sort(Comparator.<Sum>comparingDouble(sum -> -sum.weight).thenComparing(Sum::id));
        List<Sum> shown = new ArrayList<>(sums.subList(0, Math.min(KINDS, sums.size())));
        shown.sort(Comparator.comparing(Sum::id).thenComparing(sum -> sum.item.getComponentsPatch().toString()));
        double total = shown.stream().mapToDouble(sum -> sum.weight).sum();
        HolderLookup.Provider registries = craft.registryAccess();
        ListTag kinds = new ListTag();
        for (Sum sum : shown) {
            Tag item = sum.item.save(registries);
            if (item.sizeInBytes() > MAX_KIND_BYTES) {
                item = new ItemStack(sum.item.getItem()).save(registries);
            }
            CompoundTag kind = new CompoundTag();
            kind.put("Item", item);
            kind.putByte("Share", (byte) Math.max(1, Math.round(sum.weight / total * SHARES)));
            kinds.add(kind);
        }
        tag.putByte("Level", (byte) Math.ceil(craft.getContainerFillRate() * LEVELS));
        tag.put("Kinds", kinds);
        return tag;
    }

    public static CargoSummary read(CompoundTag tag, HolderLookup.Provider registries) {
        List<Kind> kinds = new ArrayList<>();
        for (Tag entry : Nbt.getList(tag, "Kinds", Tag.TAG_COMPOUND)) {
            CompoundTag kind = (CompoundTag) entry;
            kinds.add(new Kind(ItemStack.parseOptional(registries, Nbt.getCompound(kind, "Item")), Nbt.getByte(kind, "Share")));
        }
        return new CargoSummary(Nbt.getByte(tag, "Level"), List.copyOf(kinds));
    }
}

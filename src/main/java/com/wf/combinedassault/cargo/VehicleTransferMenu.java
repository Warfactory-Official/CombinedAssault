package com.wf.combinedassault.cargo;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Two vehicle holds, no player inventory. Slots = side 0 then side 1; scroll moves rows, never slot indices; scroll
 * is client-only. Only pick up / place / shift-click / drag: throw, swap, clone, collect-all and click-outside are
 * ignored (client + server), so nothing leaves the two holds. Carried stack on close: source hold, other hold, then
 * player inventory.
 */
public class VehicleTransferMenu extends AbstractContainerMenu {

    public static final int COLUMNS = 9;
    public static final int SLOT = 18;
    public static final int PAD = 8;
    public static final int TITLE = 18;
    public static final int LABEL = 12;
    public static final int BAR = 8;
    public static final int BAR_GAP = 3;
    private static final int MAX_WINDOW_ROWS = 4;
    private static final int GAP = 6;
    private static final int BOTTOM = 8;

    private record Side(IItemHandler hold, int size, Component name, @Nullable AbstractVehicle vehicle) {
    }

    /** Server: menus open now; an entry whose owner no longer has it as containerMenu is stale. */
    private static final Set<VehicleTransferMenu> OPEN = ConcurrentHashMap.newKeySet();

    private final Side[] sides;
    @Nullable
    private final ServerPlayer owner;
    private final Predicate<Player> valid;
    private final int[] scroll = new int[2];
    private final int[] top = new int[2];
    private int carriedFrom;

    /** Server. */
    public VehicleTransferMenu(int containerId, ServerPlayer owner, AbstractVehicle probed, AbstractVehicle other) {
        this(containerId, owner,
                new Side(probed.getItemHandler(), probed.getContainerSize(), probed.getDisplayName(), probed),
                new Side(other.getItemHandler(), other.getContainerSize(), other.getDisplayName(), other),
                player -> CargoTransfer.linked(probed, other, player));
    }

    /** Client: scratch holds filled by content sync. */
    public VehicleTransferMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf data) {
        this(containerId, null, side(data), side(data), player -> true);
    }

    private static Side side(RegistryFriendlyByteBuf data) {
        int size = Math.max(0, data.readVarInt());
        return new Side(new ItemStackHandler(size), size, ComponentSerialization.STREAM_CODEC.decode(data), null);
    }

    private VehicleTransferMenu(int containerId, @Nullable ServerPlayer owner, Side first, Side second,
                                Predicate<Player> valid) {
        super(CargoContent.VEHICLE_TRANSFER.get(), containerId);
        this.owner = owner;
        this.sides = new Side[]{first, second};
        this.valid = valid;
        for (int s = 0; s < 2; s++) {
            for (int index = 0; index < sides[s].size(); index++) {
                addSlot(new WindowSlot(s, index));
            }
        }
        top[0] = TITLE + LABEL;
        top[1] = top[0] + windowRows(0) * SLOT + GAP + LABEL;
        place();
        if (owner != null) {
            OPEN.add(this);
        }
    }

    /** Server: some player other than {@code player} has {@code vehicle} in an open transfer menu. */
    static boolean claimed(AbstractVehicle vehicle, ServerPlayer player) {
        OPEN.removeIf(menu -> menu.owner.isRemoved() || menu.owner.containerMenu != menu);
        for (VehicleTransferMenu menu : OPEN) {
            if (menu.owner != player && (menu.sides[0].vehicle() == vehicle || menu.sides[1].vehicle() == vehicle)) {
                return true;
            }
        }
        return false;
    }

    public Component name(int side) {
        return sides[side].name();
    }

    public int size(int side) {
        return sides[side].size();
    }

    public int rows(int side) {
        return (sides[side].size() + COLUMNS - 1) / COLUMNS;
    }

    public int windowRows(int side) {
        return Math.min(rows(side), MAX_WINDOW_ROWS);
    }

    public int maxScroll(int side) {
        return rows(side) - windowRows(side);
    }

    public int scrollRow(int side) {
        return scroll[side];
    }

    /** Window top, menu-relative. */
    public int top(int side) {
        return top[side];
    }

    public int width() {
        return PAD + COLUMNS * SLOT + BAR_GAP + BAR + PAD;
    }

    public int height() {
        return top[1] + windowRows(1) * SLOT + BOTTOM;
    }

    public void scrollTo(int side, int row) {
        int target = Mth.clamp(row, 0, maxScroll(side));
        if (target != scroll[side]) {
            scroll[side] = target;
            place();
        }
    }

    private int sideOf(int slotId) {
        return slotId < sides[0].size() ? 0 : 1;
    }

    private void place() {
        int index = 0;
        for (int s = 0; s < 2; s++) {
            for (int n = 0; n < sides[s].size(); n++, index++) {
                Slot slot = slots.get(index);
                slot.x = PAD + (n % COLUMNS) * SLOT + 1;
                slot.y = top[s] + (n / COLUMNS - scroll[s]) * SLOT + 1;
            }
        }
    }

    @Override
    public void clicked(int slotId, int button, @NotNull ClickType clickType, @NotNull Player player) {
        switch (clickType) {
            case PICKUP, QUICK_MOVE -> {
                if (slotId < 0) {
                    return;
                }
            }
            case QUICK_CRAFT -> {
            }
            default -> {
                return;
            }
        }
        ItemStack before = getCarried().copy();
        super.clicked(slotId, button, clickType, player);
        ItemStack carried = getCarried();
        if (clickType == ClickType.PICKUP && !carried.isEmpty()
                && (before.isEmpty() || !ItemStack.isSameItemSameComponents(before, carried))) {
            carriedFrom = sideOf(slotId);
        }
    }

    @NotNull
    @Override
    public ItemStack quickMoveStack(@NotNull Player player, int index) {
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack rest = ItemHandlerHelper.insertItemStacked(sides[1 - sideOf(index)].hold(), stack.copy(), false);
        int moved = stack.getCount() - rest.getCount();
        if (moved == 0) {
            return ItemStack.EMPTY;
        }
        ItemStack original = stack.copyWithCount(moved);
        slot.remove(moved);
        return original;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return valid.test(player);
    }

    @Override
    public void removed(@NotNull Player player) {
        if (!(player instanceof ServerPlayer)) {
            return;
        }
        OPEN.remove(this);
        ItemStack rest = getCarried();
        setCarried(ItemStack.EMPTY);
        for (Side side : new Side[]{sides[carriedFrom], sides[1 - carriedFrom]}) {
            if (!rest.isEmpty() && !side.vehicle().isRemoved()) {
                rest = ItemHandlerHelper.insertItemStacked(side.hold(), rest, false);
            }
        }
        if (!rest.isEmpty()) {
            player.getInventory().placeItemBackInInventory(rest);
        }
    }

    public class WindowSlot extends SlotItemHandler {

        private final int side;
        private final int row;

        WindowSlot(int side, int index) {
            super(sides[side].hold(), index, 0, 0);
            this.side = side;
            this.row = index / COLUMNS;
        }

        @Override
        public boolean isActive() {
            return row >= scroll[side] && row < scroll[side] + windowRows(side);
        }
    }
}

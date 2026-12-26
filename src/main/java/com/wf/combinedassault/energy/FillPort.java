package com.wf.combinedassault.energy;

import com.wf.combinedassault.vehicle.wheel.ActionWheel;
import com.wf.combinedassault.vehicle.audio.VehicleSoundEvents;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.probe.api.ProbeInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidActionResult;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Hand-filling a vehicle cargo tank from carried fluid storage. Storage = any stack with a fluid handler holding
 * fluid, searched selected slot, off hand, rest of the inventory, then the wflib carry. Creative players do not drain
 * what they pour.
 */
public final class FillPort {

    /** Storages at or above this count are offered as a wheel instead of one row each. */
    public static final int WHEEL_FROM = 3;
    /** {@link Storage#slot} of the wflib carry; inventory slots are their {@link Inventory} index. */
    public static final int CARRIED = 200;

    /** @param slot {@link Inventory} index or {@link #CARRIED} */
    public record Storage(int slot, ItemStack stack, FluidStack fluid) {
    }

    private FillPort() {
    }

    /** Same answer on both sides. */
    public static List<Storage> storages(Player player) {
        Inventory inventory = player.getInventory();
        List<Storage> out = new ArrayList<>();
        add(out, inventory.selected, inventory.getItem(inventory.selected));
        add(out, Inventory.SLOT_OFFHAND, player.getOffhandItem());
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (i != inventory.selected && i != Inventory.SLOT_OFFHAND) {
                add(out, i, inventory.getItem(i));
            }
        }
        add(out, CARRIED, Carry.carried(player));
        return out;
    }

    private static void add(List<Storage> out, int slot, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        FluidStack fluid = FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
        if (!fluid.isEmpty()) {
            out.add(new Storage(slot, stack, fluid));
        }
    }

    /** Wheel slots: all storages (capped at the wheel's size) from {@link #WHEEL_FROM}, else none (direct rows). */
    public static List<Storage> wheel(List<Storage> storages) {
        return storages.size() < WHEEL_FROM ? List.of() : storages.subList(0, Math.min(storages.size(), ActionWheel.MAX_SLOTS));
    }

    /** Why {@code fluid} cannot go into {@code tank} now; null = it can. */
    @Nullable
    public static Component refusal(VehicleCargoTank tank, FluidStack fluid) {
        if (!tank.accepts(fluid.getFluid())) {
            return Component.translatable("message.combinedassault.fill.rejected", fluid.getHoverName(),
                    String.join(", ", tank.describeAccepted()));
        }
        if (!tank.canAccept(fluid.getFluid())) {
            return Component.translatable("message.combinedassault.fuel.mixed",
                    tank.getFluidInTank(0).getHoverName(), fluid.getHoverName());
        }
        return tank.isFull() ? Component.translatable("message.combinedassault.fuel.full") : null;
    }

    /** Client: cargo tank level and what the player holds, from synced state. */
    public static void describe(ProbeInfo info, AbstractVehicle vehicle, Player player, boolean cargo, boolean held) {
        if (cargo && vehicle.cargoTank() != null) {
            FluidStack in = vehicle.cargoTankView();
            int capacity = vehicle.cargoTank().getTankCapacity(0);
            info.entry(Component.translatable("probe.combinedassault.cargo"), in.isEmpty()
                    ? Component.translatable("probe.combinedassault.cargo.empty", capacity)
                    : Component.translatable("probe.combinedassault.cargo.level", in.getHoverName(), in.getAmount(), capacity));
            info.bar(in.isEmpty() ? 0 : (float) in.getAmount() / capacity, 80, 0xFFE0A020);
        }
        if (held) {
            for (Storage s : storages(player)) {
                info.iconRow(s.stack(), Component.translatable("probe.combinedassault.can", s.stack().getHoverName(),
                        s.fluid().getHoverName(), s.fluid().getAmount()));
            }
        }
    }

    /** Server. Pours the storage in {@code slot} into the tank; refusal answered in the action bar. @return whether fluid moved */
    public static boolean pour(ServerPlayer player, VehicleCargoTank tank, int slot) {
        Storage storage = storages(player).stream().filter(s -> s.slot == slot).findFirst().orElse(null);
        if (storage == null) {
            return false;
        }
        Component refusal = refusal(tank, storage.fluid);
        if (refusal != null) {
            player.displayClientMessage(refusal, true);
            return false;
        }
        int before = tank.getFluidInTank(0).getAmount();
        // null => FluidUtil's bucket sound stays silent
        boolean can = storage.stack.getItem() instanceof FuelTankItem;
        Player sounding = can ? null : player;
        boolean ok;
        if (player.getAbilities().instabuild) {
            ok = FluidUtil.tryEmptyContainer(storage.stack.copy(), tank, Integer.MAX_VALUE, sounding, true).isSuccess();
        } else if (slot == CARRIED) {
            FluidActionResult result = FluidUtil.tryEmptyContainer(storage.stack, tank, Integer.MAX_VALUE, sounding, true);
            ok = result.isSuccess();
            if (ok) {
                Carry.set(player, result.getResult());
            }
        } else {
            FluidActionResult result = FluidUtil.tryEmptyContainerAndStow(storage.stack, tank,
                    new InvWrapper(player.getInventory()), Integer.MAX_VALUE, sounding, true);
            ok = result.isSuccess();
            if (ok) {
                player.getInventory().setItem(slot, result.getResult());
            }
        }
        if (!ok) {
            return false;
        }
        if (can) {
            FuelPour.sound(player, VehicleSoundEvents.FUEL_CAN_POUR.get());
        }
        FluidStack now = tank.getFluidInTank(0);
        player.displayClientMessage(Component.translatable("message.combinedassault.fill.done",
                now.getAmount() - before, now.getHoverName(), now.getAmount(), tank.getTankCapacity(0)), true);
        return true;
    }
}

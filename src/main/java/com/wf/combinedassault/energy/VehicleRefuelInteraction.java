package com.wf.combinedassault.energy;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidActionResult;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.Nullable;

/**
 * Refuelling and charging by hand.
 *
 * <p>Click with a full container to fuel, sneak-click with any container to draw fuel back out, click
 * with a battery to charge. A refusal is answered in the action bar and eats the click, because
 * silently boarding the vehicle instead is the one outcome nobody meant.
 */
public final class VehicleRefuelInteraction {

    private VehicleRefuelInteraction() {
    }

    /** @return whether the click was consumed */
    public static boolean handle(AbstractVehicle vehicle, Player player, InteractionHand hand, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return vehicle.isElectric()
                ? charge(vehicle, player, stack)
                : fuel(vehicle, player, hand, stack);
    }

    private static boolean charge(AbstractVehicle vehicle, Player player, ItemStack stack) {
        int room = vehicle.energyInfo.feCapacity() - vehicle.energyBuffer().getEnergyStored();
        int moved = 0;
        boolean isBattery = false;
        IEnergyStorage battery = stack.getCapability(Capabilities.EnergyStorage.ITEM);
        if (battery != null && battery.canExtract()) {
            isBattery = true;
            if (room > 0) {
                moved = vehicle.addCharge(battery.extractEnergy(room, false));
            }
        }
        if (moved == 0 && GregTechCompat.isAvailable()) {
            int fromEu = GregTechCompat.dischargeHeldItem(vehicle, stack, Math.max(room, 0));
            if (fromEu > 0) {
                isBattery = true;
                moved = fromEu;
            }
        }
        if (moved > 0) {
            player.displayClientMessage(Component.translatable("message.combinedassault.charge.transferred", moved), true);
            return true;
        }
        if (isBattery && room <= 0) {
            player.displayClientMessage(Component.translatable("message.combinedassault.charge.full"), true);
            return true;
        }
        // An electric vehicle cannot be fuelled, and a player holding a bucket deserves to be told
        // that rather than to find themselves in the driver's seat.
        if (!FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY).isEmpty()) {
            player.displayClientMessage(Component.translatable("message.combinedassault.fuel.electric"), true);
            return true;
        }
        return false;
    }

    private static boolean fuel(AbstractVehicle vehicle, Player player, InteractionHand hand, ItemStack stack) {
        VehicleFuelTank tank = vehicle.fuelTank();
        IItemHandler inventory = new InvWrapper(player.getInventory());
        boolean freeCan = player.getAbilities().instabuild && stack.getItem() instanceof FuelTankItem;
        if (player.isShiftKeyDown()) {
            if (freeCan) {
                return FuelPour.atOnce(vehicle, player, stack, true);
            }
            FluidActionResult result = FluidUtil.tryFillContainerAndStow(
                    stack, tank, inventory, Integer.MAX_VALUE, player, true);
            if (result.isSuccess()) {
                player.setItemInHand(hand, result.getResult());
                return true;
            }
            return false;
        }
        FluidStack held = FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
        if (held.isEmpty()) {
            return false;
        }
        Component refusal = refusal(vehicle, held);
        if (refusal != null) {
            player.displayClientMessage(refusal, true);
            return true;
        }
        if (freeCan) {
            return FuelPour.atOnce(vehicle, player, stack, false);
        }
        FluidActionResult result = FluidUtil.tryEmptyContainerAndStow(
                stack, tank, inventory, Integer.MAX_VALUE, player, true);
        if (result.isSuccess()) {
            player.setItemInHand(hand, result.getResult());
            return true;
        }
        player.displayClientMessage(Component.translatable("message.combinedassault.fuel.full"), true);
        return true;
    }

    /** Why {@code fluid} cannot go into the fuel tank now; null = it can. */
    @Nullable
    static Component refusal(AbstractVehicle vehicle, FluidStack fluid) {
        VehicleFuelTank tank = vehicle.fuelTank();
        if (!vehicle.fuelSpec().accepts(fluid.getFluid())) {
            return Component.translatable("message.combinedassault.fuel.rejected",
                    fluid.getHoverName(), String.join(", ", vehicle.fuelSpec().describe()));
        }
        if (tank.wouldMix(fluid.getFluid())) {
            return Component.translatable("message.combinedassault.fuel.mixed",
                    tank.getFluidInTank(0).getHoverName(), fluid.getHoverName());
        }
        return tank.storedMb() >= tank.getTankCapacity(0) ? Component.translatable("message.combinedassault.fuel.full") : null;
    }

}

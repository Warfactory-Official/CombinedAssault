package com.wf.combinedassault.energy;

import com.wf.combinedassault.vehicle.audio.VehicleSoundEvents;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server: fuel can held against a vehicle, the vehicle's whole tank in {@link #FLOW_TICKS} while the use key is down. */
final class FuelPour {

    /** Cap off, spout on: {@code OPEN} of {@code tools/fuel_can.py}. */
    static final int LEAD_TICKS = 20;
    static final int FLOW_TICKS = 40;
    /** {@code cap}, {@code spout} keys of the same clip; shut counts from the release. */
    private static final int OPEN_TICK = 4, SPOUT_TICK = 13, SHUT_TICKS = 14;
    /** {@code fuel_can_pour_*}, {@code fuel_can_draw_*} less their cross-fade. */
    private static final int GLUG_TICKS = 10;
    private static final double REACH_SLACK = 3;
    private static final Map<UUID, Job> JOBS = new HashMap<>();
    /** Game time at which the cap goes back on. */
    private static final Map<UUID, Long> SHUTS = new HashMap<>();

    private record Job(int vehicle, boolean draw, boolean done) {
    }

    private FuelPour() {
    }

    /** Sneaking => draw out. @return whether the click was consumed */
    static boolean start(AbstractVehicle vehicle, Player player, InteractionHand hand, ItemStack can) {
        if (player.isUsingItem()) {
            return true;
        }
        boolean draw = player.isShiftKeyDown();
        if (draw) {
            if (move(vehicle, can, true, 1, false).isEmpty()) {
                return false;
            }
        } else {
            if (FuelTankItem.contents(can).isEmpty()) {
                return false;
            }
            Component refusal = VehicleRefuelInteraction.refusal(vehicle, FuelTankItem.contents(can));
            if (refusal != null) {
                player.displayClientMessage(refusal, true);
                return true;
            }
        }
        JOBS.put(player.getUUID(), new Job(vehicle.getId(), draw, false));
        player.startUsingItem(hand);
        return true;
    }

    static void tick(LivingEntity user, ItemStack can, int elapsed) {
        Job job = JOBS.get(user.getUUID());
        if (job == null || !(user instanceof Player player)
                || !(user.level().getEntity(job.vehicle) instanceof AbstractVehicle vehicle)
                || !player.canInteractWithEntity(vehicle, REACH_SLACK)) {
            user.stopUsingItem();
            return;
        }
        if (elapsed == OPEN_TICK) {
            sound(user, VehicleSoundEvents.FUEL_CAN_OPEN.get());
        } else if (elapsed == SPOUT_TICK) {
            sound(user, VehicleSoundEvents.FUEL_CAN_SPOUT.get());
        }
        if (elapsed < LEAD_TICKS || job.done) {
            return;
        }
        FluidStack moved = move(vehicle, can, job.draw, Math.ceilDiv(vehicle.fuelTank().getTankCapacity(0), FLOW_TICKS), true);
        if (moved.isEmpty()) {
            // stopUsingItem here FORBIDDEN: key still down => vanilla re-clicks into doors / seats
            JOBS.put(user.getUUID(), new Job(job.vehicle, job.draw, true));
            if (!job.draw && !FuelTankItem.contents(can).isEmpty()) {
                player.displayClientMessage(Component.translatable("message.combinedassault.fuel.full"), true);
            }
            return;
        }
        if ((elapsed - LEAD_TICKS) % GLUG_TICKS == 0) {
            sound(user, (job.draw ? VehicleSoundEvents.FUEL_CAN_DRAW : VehicleSoundEvents.FUEL_CAN_POUR).get());
        }
    }

    static void stop(LivingEntity user, int elapsed) {
        if (JOBS.remove(user.getUUID()) != null && elapsed >= OPEN_TICK) {
            SHUTS.put(user.getUUID(), user.level().getGameTime() + SHUT_TICKS);
        }
    }

    /** Every tick with the can in hand. */
    static void held(LivingEntity user) {
        Long due = SHUTS.get(user.getUUID());
        if (due != null && user.level().getGameTime() >= due) {
            SHUTS.remove(user.getUUID());
            if (user.level().getGameTime() == due && !user.isUsingItem()) {
                sound(user, VehicleSoundEvents.FUEL_CAN_CLOSE.get());
            }
        }
    }

    /** Creative: whole can, can unchanged. */
    static boolean atOnce(AbstractVehicle vehicle, Player player, ItemStack can, boolean draw) {
        if (move(vehicle, can.copy(), draw, Integer.MAX_VALUE, true).isEmpty()) {
            return false;
        }
        sound(player, (draw ? VehicleSoundEvents.FUEL_CAN_DRAW : VehicleSoundEvents.FUEL_CAN_POUR).get());
        return true;
    }

    static void sound(LivingEntity user, SoundEvent sound) {
        user.level().playSound(null, user.getX(), user.getY() + 1, user.getZ(), sound, SoundSource.PLAYERS, 0.7f,
                0.95f + 0.1f * user.getRandom().nextFloat());
    }

    private static FluidStack move(AbstractVehicle vehicle, ItemStack can, boolean draw, int amount, boolean execute) {
        VehicleFuelTank tank = vehicle.fuelTank();
        var held = new FuelTankItem.FuelTankFluidHandler(can);
        return draw ? FluidUtil.tryFluidTransfer(held, tank, amount, execute) : FluidUtil.tryFluidTransfer(tank, held, amount, execute);
    }
}

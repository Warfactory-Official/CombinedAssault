package com.wf.combinedassault.ballistics.fire;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.VehiclePart;
import com.wf.wflib.core.api.HitRouter;
import com.wf.wflib.damage.api.event.ThermalAttackEvent;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.fire.api.event.FireContactEvent;
import com.wf.wflib.fire.api.event.FireDouseEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import org.jetbrains.annotations.Nullable;

/** Routes flames and water to {@link VehicleFire}, on the vehicle's owner. */
public final class FireContacts {
    /** Of a water jet, per contact tick. */
    private static final float DOUSE = 0.012f, SMOTHER = 0.02f;

    private FireContacts() {
    }

    @SubscribeEvent
    public static void onFire(FireContactEvent event) {
        AbstractVehicle vehicle = vehicle(event.target());
        if (vehicle != null) {
            route(vehicle, () -> vehicle.fire().heat(event.type(), event.at(), event.ticks(), event.source()));
        }
    }

    @SubscribeEvent
    public static void onThermal(ThermalAttackEvent event) {
        AbstractVehicle vehicle = vehicle(event.target());
        if (vehicle != null && event.contact()) {
            route(vehicle, () -> vehicle.fire().heat(FireType.THERMITE, event.at(), 20, event.attacker()));
        }
    }

    @SubscribeEvent
    public static void onDouse(FireDouseEvent event) {
        AbstractVehicle vehicle = vehicle(event.target());
        if (vehicle != null) {
            route(vehicle, () -> vehicle.fire().douse(event.smothers() ? SMOTHER : DOUSE, event.smothers()));
        }
    }

    /** Crouching: a new charge for a spent automatic extinguisher; else PASS, the item sprays. */
    public static InteractionResult extinguisher(AbstractVehicle vehicle, Player player, InteractionHand hand) {
        if (player.isShiftKeyDown() && !player.level().isClientSide() && vehicle.fire().recharge()) {
            ItemStack stack = player.getItemInHand(hand);
            stack.hurtAndBreak(stack.getMaxDamage() / 3, player, LivingEntity.getSlotForHand(hand));
            player.displayClientMessage(Component.translatable("message.combinedassault.fire.recharged"), true);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    private static void route(AbstractVehicle vehicle, Runnable change) {
        if (HitRouter.foreign(vehicle.level(), vehicle)) {
            HitRouter.defer(vehicle.level(), vehicle, change);
        } else {
            change.run();
        }
    }

    private static @Nullable AbstractVehicle vehicle(Entity target) {
        return target instanceof AbstractVehicle vehicle && !(target instanceof VehiclePart) ? vehicle : null;
    }
}

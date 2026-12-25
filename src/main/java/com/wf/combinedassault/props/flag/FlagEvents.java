package com.wf.combinedassault.props.flag;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class FlagEvents {

    private FlagEvents() {
    }

    /** Before the vehicle's own sneak click (hold, pick up). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !event.getItemStack().isEmpty()
                || !(event.getTarget() instanceof AbstractVehicle vehicle)) {
            return;
        }
        FlagUnit flag = FlagPlacement.pick(player, vehicle);
        if (flag == null) {
            return;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            FlagPlacement.remove(serverPlayer, flag);
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
}

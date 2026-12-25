package com.wf.combinedassault.vehicle;

import com.wf.combinedassault.ballistics.spall.Spall;
import com.wf.combinedassault.vehicle.command.RootCommand;
import com.wf.combinedassault.deck.VehicleMounts;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.item.VehicleItem;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.combinedassault.vehicle.part.DoorUnit;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import net.minecraft.server.level.ServerPlayer;
import com.wf.wflib.carry.api.Carry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class VehicleEvents {

    private VehicleEvents() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        RootCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onPlayerQuit(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().isPassenger() && event.getEntity().getVehicle() instanceof AbstractVehicle) {
            event.getEntity().stopRiding();
        }
    }

    @SubscribeEvent
    public static void onPlayerTeleport(EntityTeleportEvent event) {
        if (event.getEntity() instanceof Player player) {
            if (player.isPassenger() && player.getVehicle() instanceof AbstractVehicle) {
                player.stopRiding();
            }
        }
    }

    /** Carried vehicle item + click on the ground: placed there (after wflib carry's storage deposit). */
    @SubscribeEvent
    public static void onCarriedPlace(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)
                || !Carry.carrying(player) || !(Carry.carried(player).getItem() instanceof VehicleSpawnItem)) {
            return;
        }
        ItemStack carried = Carry.carried(player);
        BaseVehicleData<?> data = VehicleSpawnItem.vehicleData(carried);
        if (data == null) {
            return;
        }
        VehicleSpawnItem.Aim aim = VehicleSpawnItem.aim(event.getLevel(), player, data);
        if (aim.fate() == VehicleSpawnItem.Fate.PLACE
                && VehicleSpawnItem.place(event.getLevel(), data, aim.position(), player.getYRot(), carried)) {
            Carry.set(player, ItemStack.EMPTY);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    /** Carried vehicle item + click on a carrier: mounted on its point; before carry's own cancel of held-item clicks. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onCarriedMount(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)
                || !(event.getTarget() instanceof AbstractVehicle carrier) || !Carry.carrying(player)
                || !(Carry.carried(player).getItem() instanceof VehicleSpawnItem)) {
            return;
        }
        ItemStack carried = Carry.carried(player);
        if (VehicleMounts.place(carrier, player, carried)) {
            if (carried.isEmpty()) {
                Carry.set(player, ItemStack.EMPTY);
            }
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        ItemStack itemStack = event.getItemStack();
        Player player = event.getEntity();
        if (itemStack.getItem() instanceof VehicleItem vehicleItem) {
            InteractionResult result = vehicleItem.interactEntity(itemStack, player, event.getTarget(), event.getHand());
            if (result != null && result != InteractionResult.PASS) {
                event.setCancellationResult(result);
                event.setCanceled(true);
                return;
            }
        }
        if (event.getTarget() instanceof AbstractVehicle vehicle) {
            PartUnit<?> partUnit = VectorUtil.pickPartUnit(player, vehicle);
            if (partUnit != null) {
                if (!partUnit.onInteract(player, event.getHand())) {
                    event.setCanceled(true);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onEntityMount(EntityMountEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (event.getEntityBeingMounted() instanceof AbstractVehicle vehicle && event.getEntityMounting() instanceof LivingEntity livingEntity) {
            if (event.isMounting()) {
                if (livingEntity instanceof ServerPlayer serverPlayer) {
                    if (VehicleConfig.common().checkTeamOnEnterVehicle() && serverPlayer.getTeam() != null) {
                        if (vehicle.getPassengers().stream()
                                .anyMatch(entity -> entity instanceof ServerPlayer passenger
                                        && passenger.getTeam() != null
                                        && !passenger.getTeam().isAlliedTo(serverPlayer.getTeam()))) {
                            event.setCanceled(true);
                        }
                    }
                }
            } else {
                if (!event.getLevel().isClientSide()) {
                    DoorUnit doorUnit = vehicle.getNearestDoorUnit(livingEntity);
                    if (doorUnit != null && !doorUnit.isOn() && doorUnit.getData().opensOnDismount()
                            && vehicle.openRefusal(doorUnit, livingEntity) == null) {
                        doorUnit.setOn(true);
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingDamageEvent.Pre event) {
        if (event.getEntity().getVehicle() instanceof AbstractVehicle vehicle) {
            if (vehicle.getDetachedBodyAnchor(event.getEntity()) != null) {
                event.getEntity().stopRiding();
                return;
            }
            PartUnit<?> seat = vehicle.getOwnOperatorUnit(event.getEntity());
            Boolean protect = seat == null ? null : seat.getData().getProtectPassenger();
            if ((protect == null ? vehicle.protectPassenger : protect)
                    && !event.getSource().is(VehicleDamageTypes.BREECH_FIRE)
                    && !Spall.delivering()) {
                event.setNewDamage(0);
            }
        }
    }

    @SubscribeEvent
    public static void onSeatedBodyTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity rider && rider.getVehicle() instanceof AbstractVehicle vehicle
                && vehicle.getDetachedBodyAnchor(rider) == null) {
            PartUnit<?> seat = vehicle.getOwnOperatorUnit(rider);
            if (seat != null) {
                float rot = seat.getSeatRot();
                rider.yBodyRot = rot;
                rider.yBodyRotO = rot;
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        LeadTickets.tick(event.getServer());
    }
}

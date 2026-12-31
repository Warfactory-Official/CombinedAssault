package com.wf.combinedassault.vehicle.part;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import com.wf.combinedassault.weapon.part.WeaponBayUnit;
import com.wf.wflib.probe.api.ProbeActions;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.carry.api.Carry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Access node actions, sent as probe action packets: door toggle ({@code arg} = part index), board ({@code arg} = seat), storage, pick up. */
public final class AccessActions {

    public static final ResourceLocation TOGGLE = CombinedAssault.modLocation("toggle_door");
    public static final ResourceLocation BOARD = CombinedAssault.modLocation("board_seat");
    public static final ResourceLocation STORAGE = CombinedAssault.modLocation("open_storage");
    public static final ResourceLocation PICK_UP = CombinedAssault.modLocation("pick_up");
    /** arg = target {@link VehicleLock} ordinal. */
    public static final ResourceLocation LOCK = CombinedAssault.modLocation("lock");

    private AccessActions() {
    }

    public static void register() {
        ProbeActions.registerEntity(TOGGLE, (player, entity, arg) -> entity instanceof AbstractVehicle vehicle
                && VehicleLock.check(vehicle, player) && sees(player, vehicle, arg) && toggle(player, vehicle, arg));
        ProbeActions.registerEntity(BOARD, (player, entity, arg) -> entity instanceof AbstractVehicle vehicle
                && !vehicle.isRemote() && !vehicle.isDestroyed() && !player.isPassenger() && !player.isShiftKeyDown()
                && VehicleLock.check(vehicle, player) && vehicle.board(player, arg));
        ProbeActions.registerEntity(STORAGE, (player, entity, arg) -> {
            if (!(entity instanceof AbstractVehicle vehicle) || !vehicle.hasContainer() || player.isPassenger()) {
                return false;
            }
            vehicle.openCustomInventoryScreen(player);
            return true;
        });
        ProbeActions.registerEntity(PICK_UP, (player, entity, arg) -> entity instanceof AbstractVehicle vehicle
                && VehicleLock.check(vehicle, player) && pickUp(player, vehicle));
        ProbeActions.registerEntity(LOCK, (player, entity, arg) -> entity instanceof AbstractVehicle vehicle
                && arg >= 0 && arg < VehicleLock.values().length && VehicleLock.set(player, vehicle, VehicleLock.values()[arg]));
    }

    /** Crewed, operated, carried or wrecked => refused. Autonomy state (route, orders) not kept; engine off. */
    public static boolean pickUp(ServerPlayer player, AbstractVehicle vehicle) {
        if (!vehicle.pickup || vehicle.isDestroyed() || player.isPassenger()) {
            return false;
        }
        if (vehicle.isVehicle() || vehicle.isPassenger()) {
            player.displayClientMessage(Component.translatable("access.combinedassault.pick_up.occupied"), true);
            return false;
        }
        if (vehicle.holdsItems()) {
            player.displayClientMessage(Component.translatable("access.combinedassault.pick_up.storage"), true);
            return false;
        }
        stow(player, vehicle);
        return true;
    }

    /** Vehicle -> spawn item with its state in the player's inventory; Free vehicles only: a harness would be saved into the state. */
    public static void stow(Player player, AbstractVehicle vehicle) {
        CompoundTag state = new CompoundTag();
        vehicle.addAdditionalSaveData(state);
        state.remove("Drone");
        state.putBoolean("Engine", false);
        ItemStack stack = VehicleSpawnItem.of(vehicle.getVehicleId());
        CompoundTag tag = stack.get(DataComponents.CUSTOM_DATA).copyTag();
        tag.put(VehicleSpawnItem.TAG_STATE, state);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        vehicle.discard();
        if (player instanceof ServerPlayer carrier && stack.is(Carry.CARRY_ONLY) && !Carry.exempt(carrier)
                && !Carry.carrying(carrier)) {
            Carry.set(carrier, stack);
        } else if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /** Doors, hatches, canopies, tailgates, hand-worked bays; not gear, airbrakes, powered bays or arming switches. */
    public static boolean isDoor(PartUnit<?> part) {
        return part instanceof DoorUnit || part.getClass() == SwitchableUnit.class
                || part instanceof WeaponBayUnit bay && bay.handWorked();
    }

    /** Probe line of sight to part {@code index}'s anchor ({@link VehicleHits#probeReaches}); bad index => true. */
    public static boolean sees(ServerPlayer player, AbstractVehicle vehicle, int index) {
        VehicleHits hits = vehicle.hits();
        if (hits == null || index < 0 || index >= vehicle.getPartUnits().size()) {
            return true;
        }
        PartUnit<?> part = vehicle.getPartUnits().get(index);
        return hits.probeReaches(player.getEyePosition(), VehicleHits.anchor(hits, part), hits.ofPart(part));
    }

    /** Lang key {@code access.combinedassault.<part id>.open|close}, if present, replaces the plain verb. */
    public static Component verb(AbstractVehicle vehicle, SwitchableUnit<?> door) {
        String key = "access.combinedassault.";
        String verb = door.isOn() ? "close" : "open";
        String own = key + door.getId() + "." + verb;
        if (Language.getInstance().has(own)) {
            return Component.translatable(own);
        }
        if (door.getId().equals(vehicle.towing.towable.stowedBy)) {
            verb = door.isOn() ? "stow" : "deploy";
        }
        return Component.translatable(key + verb);
    }

    public static boolean toggle(ServerPlayer player, AbstractVehicle vehicle, int index) {
        if (vehicle.isDestroyed() || index < 0 || index >= vehicle.getPartUnits().size()
                || !(vehicle.getPartUnits().get(index) instanceof SwitchableUnit<?> door) || !isDoor(door)) {
            return false;
        }
        if (door.isDestroyed()) {
            player.displayClientMessage(Component.translatable("door.combinedassault.jammed"), true);
            return false;
        }
        if (!vehicle.mayClose(door, player) || !vehicle.mayOpen(door, player)) {
            return false;
        }
        if (!door.isOn() && door.getId().equals(vehicle.towing.towable.stowedBy) && TowLinks.isTowed(vehicle)) {
            player.displayClientMessage(Component.translatable("door.combinedassault.deploy.towed"), true);
            return false;
        }
        door.setOn(!door.isOn());
        return true;
    }
}

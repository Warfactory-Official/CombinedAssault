package com.wf.combinedassault.cargo;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.combinedassault.vehicle.wheel.ActionWheel;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.probe.api.ProbeActions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Hull-node probe action: item storage of the probed vehicle <-> another vehicle's, no player inventory. {@code arg} = other vehicle's entity id. */
public final class CargoTransfer {

    public static final ResourceLocation TRANSFER = CombinedAssault.modLocation("transfer_cargo");
    /** Probe action replacing the per-vehicle {@link #TRANSFER} rows at {@link #WHEEL_FROM}+ partners. */
    public static final ResourceLocation WHEEL = CombinedAssault.modLocation("transfer_wheel");
    public static final int WHEEL_FROM = 2;
    public static final int WHEEL_MAX = 8;

    /** Blocks beyond {@link CargoConfig#transferRange} before an open menu closes. */
    public static final double SLACK = 2;

    private CargoTransfer() {
    }

    public static void register() {
        ProbeActions.registerEntity(TRANSFER, (player, entity, arg) -> entity instanceof AbstractVehicle vehicle
                && open(player, vehicle, arg));
        ProbeActions.registerEntity(WHEEL, (player, entity, arg) -> entity instanceof AbstractVehicle vehicle
                && openWheel(player, vehicle));
    }

    /** Wheel slots: the nearest {@link #WHEEL_MAX} partners; empty below {@link #WHEEL_FROM} (direct rows instead). */
    public static List<AbstractVehicle> wheel(AbstractVehicle probed, Player player) {
        List<AbstractVehicle> partners = partners(probed, player);
        return partners.size() < WHEEL_FROM ? List.of() : partners.subList(0, Math.min(partners.size(), WHEEL_MAX));
    }

    /** Snapshot to the client; a pick re-enters {@link #open}. */
    public static boolean openWheel(ServerPlayer player, AbstractVehicle probed) {
        List<AbstractVehicle> partners = wheel(probed, player);
        if (partners.isEmpty() || player.isPassenger() || !VehicleLock.check(probed, player)) {
            return false;
        }
        ActionWheel.open(player, probed, Component.translatable("gui.combinedassault.transfer.wheel"), partners.stream()
                .map(v -> new ActionWheel.Slot(VehicleSpawnItem.of(v.getVehicleId()), v.getDisplayName(),
                        Component.translatable("gui.combinedassault.transfer.detail",
                                String.format(Locale.ROOT, "%.1f", gap(probed.getBoundingBox(), v.getBoundingBox())),
                                used(v), v.getContainerSize()), null, TRANSFER, v.getId()))
                .toList());
        return true;
    }

    private static int used(AbstractVehicle vehicle) {
        int used = 0;
        for (int i = 0; i < vehicle.getContainerSize(); i++) {
            if (!vehicle.getItem(i).isEmpty()) {
                used++;
            }
        }
        return used;
    }

    /** Euclidean distance between the boxes; 0 when they touch or overlap. */
    public static double gap(AABB a, AABB b) {
        double dx = Math.max(0, Math.max(a.minX - b.maxX, b.minX - a.maxX));
        double dy = Math.max(0, Math.max(a.minY - b.maxY, b.minY - a.maxY));
        double dz = Math.max(0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Other vehicles with a hold within range, nearest first; none while cargo is off or {@code vehicle} has no hold. */
    public static List<AbstractVehicle> partners(AbstractVehicle vehicle, Player player) {
        if (!vehicle.hasContainer() || !WFSystems.enabled(CombinedAssault.MOD_ID + ":cargo")) {
            return List.of();
        }
        double range = CargoConfig.transferRange();
        return vehicle.level().getEntitiesOfClass(AbstractVehicle.class, vehicle.getBoundingBox().inflate(range),
                        v -> v != vehicle && !v.isRemoved() && v.hasContainer() && VehicleLock.permits(v, player)
                                && gap(vehicle.getBoundingBox(), v.getBoundingBox()) <= range).stream()
                .sorted(Comparator.<AbstractVehicle>comparingDouble(v -> gap(vehicle.getBoundingBox(), v.getBoundingBox()))
                        .thenComparingInt(AbstractVehicle::getId))
                .toList();
    }

    /** Menu validity, server every tick. */
    static boolean linked(AbstractVehicle probed, AbstractVehicle other, Player player) {
        return !probed.isRemoved() && !other.isRemoved() && probed.level() == player.level()
                && other.level() == probed.level() && probed.inReach(player)
                && VehicleLock.permits(probed, player) && VehicleLock.permits(other, player)
                && gap(probed.getBoundingBox(), other.getBoundingBox()) <= CargoConfig.transferRange() + SLACK;
    }

    public static boolean open(ServerPlayer player, AbstractVehicle probed, int otherId) {
        if (player.isPassenger() || !VehicleLock.check(probed, player)
                || !(probed.level().getEntity(otherId) instanceof AbstractVehicle other)
                || !partners(probed, player).contains(other)) {
            return false;
        }
        if (VehicleTransferMenu.claimed(probed, player) || VehicleTransferMenu.claimed(other, player)) {
            player.displayClientMessage(Component.translatable("message.combinedassault.transfer.busy"), true);
            return false;
        }
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new VehicleTransferMenu(id, player, probed, other),
                Component.translatable("gui.combinedassault.transfer")), buffer -> {
            buffer.writeVarInt(probed.getContainerSize());
            ComponentSerialization.STREAM_CODEC.encode(buffer, probed.getDisplayName());
            buffer.writeVarInt(other.getContainerSize());
            ComponentSerialization.STREAM_CODEC.encode(buffer, other.getDisplayName());
        });
        return true;
    }
}

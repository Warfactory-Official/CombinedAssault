package com.wf.combinedassault.deck;

import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.deck.pojo.MountZoneInfo;
import com.wf.combinedassault.dynamics.VehicleSettings;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.ICustomVehicle;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.combinedassault.vehicle.part.AccessActions;
import com.wf.wflib.physics.api.DeckFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * Placing vehicles on the mount points other vehicles declare, and keeping them there across a save.
 *
 * <p>The holding itself is {@link VehicleHarness}'s locked mode; everything here is about deciding
 * which point a click meant, whether the thing in hand belongs there, and how the pair find each
 * other again after a reload.
 */
public final class VehicleMounts {

    private static final String TAG_CARRIER = "MountCarrier";
    private static final String TAG_POINT = "MountPoint";
    private static final String TAG_CHUNK = "MountCarrierChunk";
    private static final String TAG_OFFSET = "MountOffset";
    private static final String TAG_POSE = "MountPose";
    private static final String TAG_PARKED = "MountParked";

    /** How near a point the player has to be aiming, in blocks perpendicular to their look. */
    private static final double AIM_TOLERANCE = 2.0;

    /** How far along their look a point may be. Beyond this they are aiming past the vehicle. */
    private static final double AIM_REACH = 16.0;

    /** Ticks between attempts to find a carrier that has not loaded yet. */
    private static final int RELINK_INTERVAL = 10;

    /** Ticks a saved mount keeps looking while its carrier's chunk has entities loaded. */
    private static final int RELINK_TIMEOUT = 20 * 60;

    private VehicleMounts() {
    }

    /**
     * A mount or deck park waiting for its carrier: read back from a save, or left behind when the
     * carrier's chunk unloaded first. Point pose kept => a carrier with no pack (stock) restores too.
     * {@code parked}: {@code point} = harness pose in the deck frame (pivot-relative), id empty.
     */
    public static final class Pending {

        public final UUID carrier;
        public final MountPointInfo point;
        public final boolean parked;
        /** Carrier's chunk when last seen; timeout only runs while its entities are loaded. */
        final long chunk;
        /** Stood on a railed car: the railway's save holds it, its chunk's does not. */
        final boolean railway;
        public int ticks;
        int attempts;

        Pending(UUID carrier, MountPointInfo point, boolean parked, long chunk, boolean railway) {
            this.carrier = carrier;
            this.point = point;
            this.parked = parked;
            this.chunk = chunk;
            this.railway = railway;
        }

    }

    /** A pending mount back onto carrier, for a vehicle whose carrier is leaving the level. */
    public static Pending pendingFor(HarnessCarrier carrier, MountPointInfo point) {
        return new Pending(carrier.getUUID(), point, false, chunkOf(carrier), railway(carrier));
    }

    /** Whether the railway's save holds this vehicle: it stands on a railed car, or did when one of the two left the level. */
    public static boolean keptByRailway(AbstractVehicle vehicle) {
        HarnessCarrier carrier = VehicleHarness.carrierOf(vehicle);
        return carrier != null ? railway(carrier) : vehicle.pendingMount() != null && vehicle.pendingMount().railway;
    }

    private static boolean railway(HarnessCarrier carrier) {
        return carrier instanceof AbstractVehicle hull && (hull.isRailed() || keptByRailway(hull));
    }

    /** A pending park at a pose in the carrier's deck frame. */
    static Pending pendingPark(HarnessCarrier carrier, Vector3d local, Quaternionf rotation, boolean harnessed) {
        MountPointInfo point = new MountPointInfo();
        point.offset = new Vec3(local.x, local.y, local.z);
        float[] euler = DeckFrame.toEulerYXZ(rotation, new Matrix3f(), new float[3]);
        point.yaw = euler[0];
        point.pitch = euler[1];
        point.roll = euler[2];
        return new Pending(carrier.getUUID(), point, true, chunkOf(carrier), harnessed && railway(carrier));
    }

    private static long chunkOf(HarnessCarrier carrier) {
        return ChunkPos.asLong(BlockPos.containing(carrier.position()));
    }

    // ---------------------------------------------------------------- geometry

    /**
     * Where a point sits in the world right now. Offsets are stated from the vehicle origin and the
     * hull turns about its pivot, which is the same conversion a seat uses.
     */
    public static Vec3 worldPositionOf(AbstractVehicle carrier, MountPointInfo point) {
        return worldPositionOf(carrier, point, 1.0F);
    }

    /** {@link #worldPositionOf(AbstractVehicle, MountPointInfo)} on the carrier's interpolated pose. */
    public static Vec3 worldPositionOf(AbstractVehicle carrier, MountPointInfo point, float partialTick) {
        Vector3f rotated = carrier.rotYXZ(partialTick)
                .transform(point.offset.subtract(carrier.centerOffset).toVector3f());
        return carrier.position(partialTick).add(carrier.centerOffset).add(rotated.x, rotated.y, rotated.z);
    }

    // ---------------------------------------------------------------- occupancy

    public static boolean isOccupied(AbstractVehicle carrier, String pointId) {
        for (AbstractVehicle mounted : carrier.harnessedVehicles()) {
            if (pointId.equals(VehicleHarness.mountIdOf(mounted))) {
                return true;
            }
        }
        return false;
    }

    /** Null when unoccupied. */
    @Nullable
    public static AbstractVehicle occupantOf(AbstractVehicle carrier, String pointId) {
        for (AbstractVehicle mounted : carrier.harnessedVehicles()) {
            if (pointId.equals(VehicleHarness.mountIdOf(mounted))) {
                return mounted;
            }
        }
        return null;
    }

    /**
     * Picks the point the player is aiming at that would take this vehicle.
     *
     * <p>Aim rather than proximity, so a bed with two brackets a block apart is still two brackets.
     */
    @Nullable
    public static MountPointInfo aimedPoint(AbstractVehicle carrier, Player player,
                                            String vehicleId, List<String> tags, float mass) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        MountPointInfo best = null;
        double bestOffAxis = Double.MAX_VALUE;
        for (MountPointInfo point : carrier.mountPoints) {
            if (!point.accepts(vehicleId, tags)) {
                continue;
            }
            if (point.maxMass > 0 && mass > point.maxMass) {
                continue;
            }
            if (isOccupied(carrier, point.id)) {
                continue;
            }
            Vec3 world = worldPositionOf(carrier, point);
            double along = world.subtract(eye).dot(look);
            if (along < 0 || along > AIM_REACH) {
                continue;
            }
            double offAxis = world.distanceTo(eye.add(look.scale(along)));
            if (offAxis < bestOffAxis && offAxis <= AIM_TOLERANCE) {
                bestOffAxis = offAxis;
                best = point;
            }
        }
        return best != null ? best : aimedZonePoint(carrier, player, vehicleId, tags, mass);
    }

    /**
     * Free placement: the look ray meets the zone surface, the hit is clamped into the zone and snapped.
     * Null: no zone aimed within {@link #AIM_TOLERANCE}, not accepted, no free slot, or too close to a mounted one.
     */
    @Nullable
    private static MountPointInfo aimedZonePoint(AbstractVehicle carrier, Player player,
                                                 String vehicleId, List<String> tags, float mass) {
        Quaternionf inverse = carrier.rotYXZ().conjugate();
        Vec3 eye = toOffset(carrier, inverse, player.getEyePosition());
        Vec3 look = rotate(inverse, player.getLookAngle());
        MountPointInfo best = null;
        double bestMiss = Double.MAX_VALUE;
        for (MountZoneInfo zone : carrier.mountZones) {
            if (look.y >= 0 || eye.y < zone.max.y) {
                continue;
            }
            double along = (zone.max.y - eye.y) / look.y;
            if (along > AIM_REACH) {
                continue;
            }
            double hitX = eye.x + look.x * along;
            double hitZ = eye.z + look.z * along;
            Vec3 origin = zone.clampSnap(hitX, hitZ);
            double miss = Math.hypot(origin.x - hitX, origin.z - hitZ);
            if (miss > AIM_TOLERANCE || miss >= bestMiss) {
                continue;
            }
            int slot = freeSlot(carrier, zone, origin);
            if (slot < 0) {
                continue;
            }
            MountPointInfo point = zone.pointAt(slot, origin, player.getYRot() - carrier.getYRot());
            if (point.accepts(vehicleId, tags) && (point.maxMass <= 0 || mass <= point.maxMass)) {
                bestMiss = miss;
                best = point;
            }
        }
        return best;
    }

    /** Lowest unoccupied slot when {@code origin} clears every mounted origin of the zone; else -1. */
    private static int freeSlot(AbstractVehicle carrier, MountZoneInfo zone, Vec3 origin) {
        boolean[] taken = new boolean[zone.slots];
        for (AbstractVehicle mounted : carrier.harnessedVehicles()) {
            MountPointInfo held = VehicleHarness.mountPointOf(mounted);
            if (held == null || !zone.owns(held.id)) {
                continue;
            }
            if (Math.hypot(held.offset.x - origin.x, held.offset.z - origin.z) < zone.clearance) {
                return -1;
            }
            taken[Integer.parseInt(held.id.substring(held.id.lastIndexOf('#') + 1))] = true;
        }
        for (int slot = 0; slot < taken.length; slot++) {
            if (!taken[slot]) {
                return slot;
            }
        }
        return -1;
    }

    /** Inverse of {@link #worldPositionOf}: a world position as an offset in the carrier's frame. */
    private static Vec3 toOffset(AbstractVehicle carrier, Quaternionf inverse, Vec3 world) {
        Vec3 local = rotate(inverse, world.subtract(carrier.position()).subtract(carrier.centerOffset));
        return local.add(carrier.centerOffset);
    }

    private static Vec3 rotate(Quaternionf rotation, Vec3 vector) {
        Vector3f rotated = rotation.transform(vector.toVector3f());
        return new Vec3(rotated.x, rotated.y, rotated.z);
    }

    // ---------------------------------------------------------------- placing

    /** Whether clicking this carrier with a spawn item is a mount attempt at all. */
    public static boolean accepts(AbstractVehicle carrier) {
        return VehicleSettings.current().vehicleMounts() && !(carrier.mountPoints.isEmpty() && carrier.mountZones.isEmpty());
    }

    /** Why a click does not mount; {@link #NONE} => {@link Target#point} set. */
    public enum Refusal {
        NONE,
        NOT_MOUNTABLE,
        NO_POINT
    }

    /**
     * Where {@code data} would sit: the point, and the vehicle origin and facing a mount there gives.
     * World yaw = carrier yaw + point yaw; pitch = point pitch.
     */
    public record Target(@Nullable MountPointInfo point, Refusal refusal, Vec3 position, float yaw, float pitch) {
    }

    private static final Target NOT_MOUNTABLE = new Target(null, Refusal.NOT_MOUNTABLE, Vec3.ZERO, 0, 0);
    private static final Target NO_POINT = new Target(null, Refusal.NO_POINT, Vec3.ZERO, 0, 0);

    /** The decision {@link #place} acts on; the placement ghost reads the same. */
    public static Target target(AbstractVehicle carrier, Player player, BaseVehicleData<?> data, ResourceLocation vehicleId) {
        if (!data.getMountable().enabled) {
            return NOT_MOUNTABLE;
        }
        MountPointInfo point = aimedPoint(carrier, player, vehicleId.toString(),
                data.getMountable().tags, data.getPhysicsInfo().mass);
        if (point == null) {
            return NO_POINT;
        }
        return new Target(point, Refusal.NONE, worldPositionOf(carrier, point), carrier.getYRot() + point.yaw, point.pitch);
    }

    /**
     * Tries to bolt the vehicle in the player's hand onto a point of this carrier.
     * @return whether the click was consumed; false means this carrier has nothing to do with
     * mounting and the click should fall through to whatever it would have done (boarding, usually)
     */
    public static boolean place(AbstractVehicle carrier, Player player, ItemStack stack) {
        if (!accepts(carrier)) {
            return false;
        }
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        ResourceLocation vehicleId = Ids.tryParse(Nbt.getString(tag, ICustomVehicle.TAG_VEHICLE_ID));
        if (vehicleId == null) {
            return false;
        }
        Optional<BaseVehicleData> found = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicleId);
        if (found.isEmpty()) {
            return false;
        }
        BaseVehicleData<?> data = found.get();
        Target target = target(carrier, player, data, vehicleId);
        if (target.refusal() != Refusal.NONE) {
            player.displayClientMessage(Component.translatable(target.refusal() == Refusal.NOT_MOUNTABLE
                    ? "message.combinedassault.mount.not_mountable" : "message.combinedassault.mount.no_point"), true);
            return true;
        }
        MountPointInfo point = target.point();
        AbstractVehicle mounted = data.construct(carrier.level(), target.position(), target.pitch(), target.yaw());
        if (Nbt.contains(tag, VehicleSpawnItem.TAG_STATE, Tag.TAG_COMPOUND)) {
            mounted.readAdditionalSaveData(Nbt.getCompound(tag, VehicleSpawnItem.TAG_STATE));
        }
        carrier.level().addFreshEntity(mounted);
        if (!VehicleHarness.mount(mounted, carrier, point)) {
            mounted.discard();
            return true;
        }
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return true;
    }

    /** Sneak + empty hand: the mount comes off and goes back to the player as its item, state kept. */
    public static boolean pickUp(Player player, AbstractVehicle mounted) {
        if (!VehicleHarness.isMounted(mounted)) {
            return false;
        }
        if (mounted.isVehicle()) {
            player.displayClientMessage(Component.translatable("access.combinedassault.pick_up.occupied"), true);
            return true;
        }
        VehicleHarness.detach(mounted, false);
        if (player.getAbilities().instabuild) {
            mounted.discard();
        } else {
            AccessActions.stow(player, mounted);
        }
        return true;
    }

    // ---------------------------------------------------------------- persistence

    /** Records the mount or deck park, if there is one, so it survives a reload. */
    public static void save(AbstractVehicle vehicle, CompoundTag compound) {
        // Still waiting for a carrier: keep the link rather than forgetting it because the world saved mid-search.
        Pending pending = vehicle.pendingMount() != null ? vehicle.pendingMount() : VehicleHarness.pendingOf(vehicle);
        if (pending == null) {
            return;
        }
        Nbt.putUUID(compound, TAG_CARRIER, pending.carrier);
        compound.putBoolean(TAG_PARKED, pending.parked);
        compound.putLong(TAG_CHUNK, pending.chunk);
        compound.putString(TAG_POINT, pending.point.id);
        ListTag offset = new ListTag();
        offset.add(DoubleTag.valueOf(pending.point.offset.x));
        offset.add(DoubleTag.valueOf(pending.point.offset.y));
        offset.add(DoubleTag.valueOf(pending.point.offset.z));
        compound.put(TAG_OFFSET, offset);
        ListTag pose = new ListTag();
        pose.add(FloatTag.valueOf(pending.point.yaw));
        pose.add(FloatTag.valueOf(pending.point.pitch));
        pose.add(FloatTag.valueOf(pending.point.roll));
        compound.put(TAG_POSE, pose);
    }

    /** Reads a recorded mount back as a pending link; the carrier is resolved on a later tick. */
    public static void load(AbstractVehicle vehicle, CompoundTag compound) {
        if (!Nbt.hasUUID(compound, TAG_CARRIER) || !Nbt.contains(compound, TAG_POINT, Tag.TAG_STRING)) {
            return;
        }
        MountPointInfo point = new MountPointInfo();
        point.id = Nbt.getString(compound, TAG_POINT);
        ListTag offset = Nbt.getList(compound, TAG_OFFSET, Tag.TAG_DOUBLE);
        if (offset.size() == 3) {
            point.offset = new Vec3(Nbt.getDouble(offset, 0), Nbt.getDouble(offset, 1), Nbt.getDouble(offset, 2));
        }
        ListTag pose = Nbt.getList(compound, TAG_POSE, Tag.TAG_FLOAT);
        if (pose.size() == 3) {
            point.yaw = Nbt.getFloat(pose, 0);
            point.pitch = Nbt.getFloat(pose, 1);
            point.roll = Nbt.getFloat(pose, 2);
        }
        vehicle.setPendingMount(new Pending(Nbt.getUUID(compound, TAG_CARRIER), point, Nbt.getBoolean(compound, TAG_PARKED),
                Nbt.contains(compound, TAG_CHUNK, Tag.TAG_LONG) ? Nbt.getLong(compound, TAG_CHUNK) : UNKNOWN_CHUNK, false));
    }

    /** No chunk recorded => timeout always runs. */
    private static final long UNKNOWN_CHUNK = Long.MIN_VALUE;

    /**
     * Re-establishes a saved mount once its carrier is in the level.
     *
     * <p>Both ends were saved at the same place, so nothing moves when this succeeds; it only puts the
     * parenting back. Server side.
     */
    public static void tickPending(AbstractVehicle vehicle) {
        Pending pending = vehicle.pendingMount();
        if (pending == null) {
            return;
        }
        if (VehicleHarness.isHarnessed(vehicle)) {
            vehicle.setPendingMount(null);
            return;
        }
        if (!(vehicle.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        // An unloaded carrier is not a missing one: wait as long as it stays unloaded.
        if (pending.chunk == UNKNOWN_CHUNK || serverLevel.areEntitiesLoaded(pending.chunk)) {
            if (++pending.ticks > RELINK_TIMEOUT) {
                vehicle.setPendingMount(null);
                return;
            }
        }
        if (++pending.attempts % RELINK_INTERVAL != 0) {
            return;
        }
        relink(vehicle, serverLevel, pending);
    }

    /** Released from a hold with its carrier: reattach now, not on the next {@link #RELINK_INTERVAL}. */
    public static void relinkNow(AbstractVehicle vehicle) {
        Pending pending = vehicle.pendingMount();
        if (pending != null && !VehicleHarness.isHarnessed(vehicle) && vehicle.level() instanceof ServerLevel serverLevel) {
            relink(vehicle, serverLevel, pending);
        }
    }

    private static void relink(AbstractVehicle vehicle, ServerLevel serverLevel, Pending pending) {
        Entity found = serverLevel.getEntity(pending.carrier);
        if (found == null) {
            return;
        }
        if (pending.parked) {
            // Deck = carrier's own scan; none before its first tick => keep holding.
            if (!(found instanceof AbstractVehicle hull) || hull.isRemoved() || hull.deckSnapshot().deckCount() == 0) {
                return;
            }
            vehicle.setPendingMount(null);
            VehicleHarness.repark(vehicle, hull, pending.point);
            return;
        }
        MountPointInfo point = pending.point;
        HarnessCarrier carrier;
        if (found instanceof AbstractVehicle hull) {
            // The pack is authoritative over a saved pose; a point it no longer declares is gone.
            point = hull.mountPoints.stream().filter(declared -> declared.id.equals(pending.point.id))
                    .findFirst()
                    .or(() -> hull.mountZones.stream().filter(zone -> zone.owns(pending.point.id))
                            .findFirst().map(zone -> zone.resolve(pending.point)))
                    .orElse(null);
            carrier = hull;
        } else {
            carrier = found instanceof HarnessCarrier other ? other : null;
        }
        if (carrier == null || point == null) {
            vehicle.setPendingMount(null);
            return;
        }
        // Carrier pose is empty until its first tick; mounting against it throws the child to the origin.
        if (carrier.deckSnapshot().count() == 0) {
            return;
        }
        // Cleared first: posing it into a section not yet tracked unloads it inside mount, which leaves a new link.
        vehicle.setPendingMount(null);
        if (!VehicleHarness.mount(vehicle, carrier, point)) {
            // Slot taken, carrier wrecked: RELINK_TIMEOUT ends it.
            vehicle.setPendingMount(pending);
        }
    }

}

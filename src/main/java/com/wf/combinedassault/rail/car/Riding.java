package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.deck.VehicleMounts;
import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.rail.RailTraffic;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.physics.api.DeckFrame;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector2d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The vehicles standing on a car. On the track they are saved, stored and brought back with it. */
final class Riding {

    static final int LOOSE = 1;
    static final int STRAPPED = 2;

    private static final String STRAP = "strap:";

    /** Tyres on a steel deck: full brakes hold, a curve near its limit or a blow does not. */
    private static final double GRIP = 0.35;
    private static final double SLIP_GRIP = 0.3;
    private static final double G = 9.81;

    private final RailCar car;
    private List<AbstractVehicle> aboard = List.of();
    /** m/s along the deck, of those that slip. */
    private final Map<UUID, Vector2d> slipping = new HashMap<>();
    @Nullable
    private RailTraffic.Place before;
    /** Back with the car, not yet in the world. */
    private final List<CompoundTag> waiting = new ArrayList<>();

    Riding(RailCar car) {
        this.car = car;
    }

    /** {@link #LOOSE} | {@link #STRAPPED}. */
    byte tick(ServerLevel level) {
        for (AbstractVehicle vehicle : aboard) {
            if (unloaded(vehicle) && VehicleMounts.keptByRailway(vehicle)) {
                waiting.add(snapshot(vehicle));
            }
        }
        if (!waiting.isEmpty() && car.deckSnapshot().deckCount() > 0) {
            List<CompoundTag> back = List.copyOf(waiting);
            waiting.clear();
            back.forEach(tag -> bringBack(level, tag));
        }
        aboard = held();
        int state = 0;
        for (AbstractVehicle vehicle : car.harnessedVehicles()) {
            state |= VehicleHarness.isMounted(vehicle) ? strapped(vehicle) ? STRAPPED : 0 : LOOSE;
        }
        return (byte) state;
    }

    List<AbstractVehicle> aboard() {
        return aboard;
    }

    /** What is not strapped keeps its own motion once the car's exceeds its grip. */
    void slide(RailTraffic.Place place) {
        double gained = before == null ? 0 : place.speed() - before.speed();
        double seconds = before == null ? 0 : (place.time() - before.time()) / 20.0;
        before = place;
        slipping.keySet().removeIf(id -> car.harnessedVehicles().stream().noneMatch(v -> v.getUUID().equals(id)));
        // Deck frame: x to the left, z to the front.
        Vector2d push = new Vector2d(place.aside() * seconds, -gained + Math.sin(Math.toRadians(place.pitch())) * G * seconds);
        for (AbstractVehicle vehicle : List.copyOf(car.harnessedVehicles())) {
            if (VehicleHarness.isMounted(vehicle)) {
                continue;
            }
            Vector2d slip = slipping.get(vehicle.getUUID());
            if (slip == null) {
                if (push.length() <= GRIP * G * seconds) {
                    continue;
                }
                slip = new Vector2d();
            }
            slip.add(push);
            double left = slip.length() - SLIP_GRIP * G * seconds;
            if (left <= 0 || blocked(vehicle, slip)) {
                slipping.remove(vehicle.getUUID());
                continue;
            }
            slip.normalize(left);
            slipping.put(vehicle.getUUID(), slip);
            VehicleHarness.slide(vehicle, slip.x * seconds, slip.y * seconds);
        }
    }

    private boolean blocked(AbstractVehicle vehicle, Vector2d slip) {
        for (AbstractVehicle other : car.harnessedVehicles()) {
            if (other != vehicle && OBB.isColliding(vehicle.getMainCubeOBB().obb(), other.getMainCubeOBB().obb())) {
                var from = vehicle.deckLocal();
                var to = other.deckLocal();
                if ((to.x() - from.x()) * slip.x + (to.z() - from.z()) * slip.y > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private void bringBack(ServerLevel level, CompoundTag tag) {
        Entity entity = EntityType.loadEntityRecursive(tag, level, e -> e);
        if (entity == null) {
            return;
        }
        // The harness takes a pose over 16 blocks away for a jump.
        entity.moveTo(car.getX(), car.getY(), car.getZ(), entity.getYRot(), entity.getXRot());
        if (level.tryAddFreshEntityWithPassengers(entity) && entity instanceof AbstractVehicle vehicle) {
            VehicleMounts.relinkNow(vehicle);
        }
    }

    void strap() {
        for (AbstractVehicle vehicle : List.copyOf(car.harnessedVehicles())) {
            if (VehicleHarness.isMounted(vehicle)) {
                continue;
            }
            MountPointInfo point = new MountPointInfo();
            point.id = STRAP + vehicle.getUUID();
            var at = vehicle.deckLocal();
            point.offset = new Vec3(at.x(), at.y(), at.z()).add(car.carrierCenterOffset());
            float[] turn = new float[3];
            DeckFrame.toEulerYXZ(vehicle.deckLocalRotation(), new Matrix3f(), turn);
            point.yaw = turn[0];
            point.pitch = turn[1];
            point.roll = turn[2];
            List<MountPointInfo> points = new ArrayList<>(car.mountPoints);
            points.removeIf(p -> p.id.equals(point.id));
            points.add(point);
            car.mountPoints = points;
            VehicleHarness.detach(vehicle, false);
            VehicleHarness.mount(vehicle, car, point);
        }
    }

    void release() {
        for (AbstractVehicle vehicle : List.copyOf(car.harnessedVehicles())) {
            if (strapped(vehicle)) {
                VehicleHarness.detach(vehicle, false);
            }
        }
        List<MountPointInfo> points = new ArrayList<>(car.mountPoints);
        points.removeIf(p -> p.id.startsWith(STRAP));
        car.mountPoints = points;
    }

    /** Of each strapped vehicle: entity id, then its pose on the car. */
    CompoundTag straps() {
        ListTag out = new ListTag();
        for (AbstractVehicle vehicle : car.harnessedVehicles()) {
            if (strapped(vehicle)) {
                MountPointInfo point = VehicleHarness.mountPointOf(vehicle);
                CompoundTag strap = new CompoundTag();
                strap.putInt("vehicle", vehicle.getId());
                strap.putDouble("x", point.offset.x);
                strap.putDouble("y", point.offset.y);
                strap.putDouble("z", point.offset.z);
                strap.putFloat("yaw", point.yaw);
                strap.putFloat("pitch", point.pitch);
                strap.putFloat("roll", point.roll);
                out.add(strap);
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.put("straps", out);
        return tag;
    }

    private static boolean strapped(AbstractVehicle vehicle) {
        String point = VehicleHarness.mountIdOf(vehicle);
        return point != null && point.startsWith(STRAP);
    }

    private static boolean unloaded(AbstractVehicle vehicle) {
        Entity.RemovalReason reason = vehicle.getRemovalReason();
        return reason != null && !reason.shouldDestroy() && reason != Entity.RemovalReason.CHANGED_DIMENSION;
    }

    /** Carriers before what they carry. */
    private List<AbstractVehicle> collect() {
        List<AbstractVehicle> all = new ArrayList<>(car.harnessedVehicles());
        for (int i = 0; i < all.size(); i++) {
            all.addAll(all.get(i).harnessedVehicles());
        }
        return all;
    }

    /** {@link #collect}, and what its own or the car's chunk parted from it and is still in the level. */
    private List<AbstractVehicle> held() {
        List<AbstractVehicle> all = collect();
        for (AbstractVehicle vehicle : aboard) {
            if (!vehicle.isRemoved() && VehicleMounts.keptByRailway(vehicle) && !all.contains(vehicle)) {
                all.add(vehicle);
            }
        }
        return all;
    }

    static CompoundTag snapshot(Entity entity) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", EntityType.getKey(entity.getType()).toString());
        return entity.saveWithoutId(tag);
    }

    /** With all it carries, for the railway's save. */
    void store(CompoundTag tag) {
        ListTag list = new ListTag();
        list.addAll(waiting);
        for (AbstractVehicle vehicle : aboard) {
            if (unloaded(vehicle) && VehicleMounts.keptByRailway(vehicle)) {
                list.add(snapshot(vehicle));
            }
        }
        held().forEach(vehicle -> list.add(snapshot(vehicle)));
        tag.put("Aboard", list);
    }

    void discard() {
        for (AbstractVehicle vehicle : held()) {
            clear(vehicle);
            vehicle.discard();
        }
    }

    static void clear(Entity carrier) {
        List.copyOf(carrier.getPassengers()).forEach(p -> {
            if (!(p instanceof Player)) {
                p.discard();
            }
        });
    }

    void save(CompoundTag tag) {
        ListTag straps = new ListTag();
        for (MountPointInfo point : car.mountPoints) {
            if (point.id.startsWith(STRAP)) {
                CompoundTag strap = new CompoundTag();
                strap.putString("id", point.id);
                strap.putDouble("x", point.offset.x);
                strap.putDouble("y", point.offset.y);
                strap.putDouble("z", point.offset.z);
                strap.putFloat("yaw", point.yaw);
                strap.putFloat("pitch", point.pitch);
                strap.putFloat("roll", point.roll);
                straps.add(strap);
            }
        }
        tag.put("Straps", straps);
        if (!waiting.isEmpty()) {
            ListTag list = new ListTag();
            list.addAll(waiting);
            tag.put("Aboard", list);
        }
    }

    void load(CompoundTag tag) {
        List<MountPointInfo> points = new ArrayList<>(car.mountPoints);
        points.removeIf(p -> p.id.startsWith(STRAP));
        for (Tag t : Nbt.getList(tag, "Straps", Tag.TAG_COMPOUND)) {
            CompoundTag strap = (CompoundTag) t;
            MountPointInfo point = new MountPointInfo();
            point.id = Nbt.getString(strap, "id");
            point.offset = new Vec3(Nbt.getDouble(strap, "x"), Nbt.getDouble(strap, "y"), Nbt.getDouble(strap, "z"));
            point.yaw = Nbt.getFloat(strap, "yaw");
            point.pitch = Nbt.getFloat(strap, "pitch");
            point.roll = Nbt.getFloat(strap, "roll");
            points.add(point);
        }
        car.mountPoints = points;
        waiting.clear();
        for (Tag t : Nbt.getList(tag, "Aboard", Tag.TAG_COMPOUND)) {
            waiting.add((CompoundTag) t);
        }
    }
}

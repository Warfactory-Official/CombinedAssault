package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.deck.VehicleMounts;
import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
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
import org.joml.Matrix3f;

import java.util.ArrayList;
import java.util.List;

/** The vehicles standing on a car. On the track they are saved, stored and brought back with it. */
final class Riding {

    static final int LOOSE = 1;
    static final int STRAPPED = 2;

    private static final String STRAP = "strap:";

    private final RailCar car;
    private List<AbstractVehicle> aboard = List.of();
    /** Back with the car, not yet in the world. */
    private final List<CompoundTag> waiting = new ArrayList<>();

    Riding(RailCar car) {
        this.car = car;
    }

    /** {@link #LOOSE} | {@link #STRAPPED}. */
    byte tick(ServerLevel level) {
        for (AbstractVehicle vehicle : aboard) {
            if (unloaded(vehicle)) {
                waiting.add(snapshot(vehicle));
            }
        }
        if (!waiting.isEmpty() && car.deckSnapshot().deckCount() > 0) {
            List<CompoundTag> back = List.copyOf(waiting);
            waiting.clear();
            back.forEach(tag -> bringBack(level, tag));
        }
        aboard = collect();
        int state = 0;
        for (AbstractVehicle vehicle : car.harnessedVehicles()) {
            state |= VehicleHarness.isMounted(vehicle) ? strapped(vehicle) ? STRAPPED : 0 : LOOSE;
        }
        return (byte) state;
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

    static CompoundTag snapshot(Entity entity) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", EntityType.getKey(entity.getType()).toString());
        return entity.saveWithoutId(tag);
    }

    /** With all it carries, for the railway's save. */
    void store(CompoundTag tag) {
        ListTag list = new ListTag();
        list.addAll(waiting);
        List<AbstractVehicle> now = collect();
        now.forEach(vehicle -> list.add(snapshot(vehicle)));
        for (AbstractVehicle vehicle : aboard) {
            if (unloaded(vehicle)) {
                list.add(snapshot(vehicle));
            }
        }
        tag.put("Aboard", list);
    }

    void discard() {
        for (AbstractVehicle vehicle : collect()) {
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

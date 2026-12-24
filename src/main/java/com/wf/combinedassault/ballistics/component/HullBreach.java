package com.wf.combinedassault.ballistics.component;

import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.wf.wflib.platform.nbt.Nbt;

/** Hole in a ship's skin over a damaged {@link HullComponents} pool; vehicle frame. Identity equality: the client keys its mesh by instance. */
public final class HullBreach {
    /** Blocks searched either side of the strike for the skin. */
    private static final double SEARCH = 1.5;

    public final String pool;
    public final Vector3f point;
    /** Outward. */
    public final Vector3f normal;

    public HullBreach(String pool, Vector3f point, Vector3f normal) {
        this.pool = pool;
        this.point = point;
        this.normal = normal;
    }

    /** Opens a hole at {@code at} when the strike just resolved took health from something behind the skin. */
    public static void strike(AbstractVehicle vehicle, @Nullable Vec3 at, @Nullable Vec3 outward) {
        HullComponents pools = vehicle.hullComponents();
        int struck = pools.takeHoled();
        VehicleHits hits = struck < 0 || at == null ? null : vehicle.hits();
        if (hits == null) {
            return;
        }
        Vec3 core = new Vec3(vehicle.mainBox().center());
        Vec3 away = outward != null && outward.lengthSqr() > 1.0e-6 ? outward.normalize() : at.subtract(core).normalize();
        VehicleHits.Hit skin = hits.surface(at.add(away.scale(SEARCH)), at.subtract(away.scale(SEARCH)));
        if (skin == null || hits.model().nodes().get(skin.node()).part() != null) {
            return;
        }
        pools.breach(new HullBreach(pools.id(struck), toFrame(vehicle, skin.point()),
                new Quaternionf(vehicle.rotYXZ()).conjugate().transform(new Vector3f(skin.normal())).normalize()));
    }

    /** World -> vehicle frame. */
    public static Vector3f toFrame(AbstractVehicle vehicle, Vec3 world) {
        Vector3f c = vehicle.centerOffset.toVector3f();
        Vector3f v = world.subtract(vehicle.position()).toVector3f().sub(c);
        return new Quaternionf(vehicle.rotYXZ()).conjugate().transform(v).add(c);
    }

    /** Vehicle frame -> world. */
    public static Vec3 toWorld(AbstractVehicle vehicle, Vector3f frame) {
        Vector3f c = vehicle.centerOffset.toVector3f();
        Vector3f v = vehicle.rotYXZ().transform(new Vector3f(frame).sub(c)).add(c);
        return vehicle.position().add(v.x, v.y, v.z);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Pool", pool);
        put(tag, "P", point);
        put(tag, "N", normal);
        return tag;
    }

    static HullBreach load(CompoundTag tag) {
        return new HullBreach(Nbt.getString(tag, "Pool"), get(tag, "P"), get(tag, "N"));
    }

    private static void put(CompoundTag tag, String key, Vector3f v) {
        tag.putFloat(key + "x", v.x);
        tag.putFloat(key + "y", v.y);
        tag.putFloat(key + "z", v.z);
    }

    private static Vector3f get(CompoundTag tag, String key) {
        return new Vector3f(Nbt.getFloat(tag, key + "x"), Nbt.getFloat(tag, key + "y"), Nbt.getFloat(tag, key + "z"));
    }

    boolean same(HullBreach other) {
        return pool.equals(other.pool) && point.equals(other.point);
    }
}

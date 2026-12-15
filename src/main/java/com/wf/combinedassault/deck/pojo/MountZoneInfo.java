package com.wf.combinedassault.deck.pojo;

import com.google.gson.annotations.SerializedName;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Free-placement area on a carrier: a bed. Each placement becomes a {@link MountPointInfo} with id
 * {@code <zone>#<slot>}, so everything downstream (harness, save, relink) sees an ordinary point.
 */
public class MountZoneInfo {

    @SerializedName("id")
    public String id = "";

    /** Corners in the carrier's frame, same convention as {@link MountPointInfo#offset}. Origins sit on {@code max.y}. */
    @SerializedName("min")
    public Vec3 min = Vec3.ZERO;

    @SerializedName("max")
    public Vec3 max = Vec3.ZERO;

    @SerializedName("slots")
    public int slots = 1;

    @SerializedName("accepts")
    public List<String> accepts = List.of();

    /** Zero: no limit. */
    @SerializedName("max_mass")
    public float maxMass = 0;

    /** Grid step of the placed origin, blocks. */
    @SerializedName("snap")
    public float snap = 0.1f;

    /** Fixed facing relative to the carrier, degrees; null: faces the placing player. */
    @SerializedName("yaw")
    @Nullable
    public Float yaw;

    /** Minimum horizontal distance between two origins, blocks. */
    @SerializedName("clearance")
    public float clearance = 1.0f;

    public void validate() {
        if (id.isEmpty() || id.contains("#")) {
            throw new IllegalArgumentException("mount zone id must be non-empty and contain no '#': '" + id + "'");
        }
        if (min.x > max.x || min.y > max.y || min.z > max.z) {
            throw new IllegalArgumentException("mount zone " + id + ": min must not exceed max");
        }
        if (slots < 1 || snap <= 0 || clearance < 0) {
            throw new IllegalArgumentException("mount zone " + id + ": need slots >= 1, snap > 0, clearance >= 0");
        }
    }

    public String slotId(int slot) {
        return id + "#" + slot;
    }

    public boolean owns(String pointId) {
        int hash = pointId.lastIndexOf('#');
        if (hash < 0 || !id.equals(pointId.substring(0, hash))) {
            return false;
        }
        try {
            int slot = Integer.parseInt(pointId.substring(hash + 1));
            return slot >= 0 && slot < slots;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Origin nearest {@code (x, z)} inside the zone, snapped to the grid, at the surface. */
    public Vec3 clampSnap(double x, double z) {
        return new Vec3(clampSnap(x, min.x, max.x), max.y, clampSnap(z, min.z, max.z));
    }

    private double clampSnap(double value, double lo, double hi) {
        double snapped = lo + Math.round((value - lo) / snap) * (double) snap;
        return Mth.clamp(snapped, lo, hi);
    }

    public MountPointInfo pointAt(int slot, Vec3 offset, float facing) {
        MountPointInfo point = new MountPointInfo();
        point.id = slotId(slot);
        point.offset = offset;
        point.yaw = yaw != null ? yaw : Mth.wrapDegrees(facing);
        point.accepts = accepts;
        point.maxMass = maxMass;
        return point;
    }

    /** A saved point read back against this zone: pack authoritative over a saved origin. */
    public MountPointInfo resolve(MountPointInfo saved) {
        return pointAt(Integer.parseInt(saved.id.substring(saved.id.lastIndexOf('#') + 1)),
                clampSnap(saved.offset.x, saved.offset.z), saved.yaw);
    }

}

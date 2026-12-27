package com.wf.combinedassault.tow;

import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.dynamics.part.PartClipTracks;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Tractor's hitch: shaped like a mount point but holds no pose; towed vehicle's position is solved per tick from here + ground. */
public class HitchInfo {

    /** Unique per vehicle; saved links reference it by this id. */
    @SerializedName("id")
    public String id = "";

    /** Translation key for the readout; empty => falls back to id. */
    @SerializedName("name")
    public String name = "";

    /** Joint position, blocks, tractor's own frame (cf. {@code seat_offset}). */
    @SerializedName("offset")
    public Vec3 offset = Vec3.ZERO;

    /** Couplings this hitch offers; empty list => hitch unusable. */
    @SerializedName("modes")
    public List<TowMode> modes = List.of(TowMode.HITCH);

    /** Vehicle ids or {@code #tag}; empty accepts any towable. */
    @SerializedName("accepts")
    public List<String> accepts = List.of();

    /** Max train mass behind hitch, kg; 0 = unlimited. */
    @SerializedName("max_mass")
    public float maxMass = 0;

    /** Cable paid out when used on a CABLE coupling, blocks. */
    @SerializedName("cable_length")
    public float cableLength = 8;

    /** Underlift: takes the front of any ground vehicle, wrecks too; {@link #accepts} and the towed side's modes not asked. */
    @SerializedName("recovery")
    public boolean recovery = false;

    /** Part whose clip carries the joint along {@link #path}; null => fixed at {@link #offset}. */
    @SerializedName("lifted_by")
    public String liftedBy = null;

    /** Joint at evenly spaced clip fractions, first = part off. */
    @SerializedName("path")
    public List<Vec3> path = List.of();

    /** Deg the towed heading may differ from this vehicle's on a HITCH coupling. */
    @SerializedName("yaw_limit")
    public float yawLimit = (float) TowSolver.JACKKNIFE_LIMIT;

    /** CABLE only; null => fixed length. */
    @SerializedName("winch")
    public WinchInfo winch = null;

    public Vec3 at(AbstractVehicle tractor, float partialTick) {
        PartClipTracks tracks = liftedBy == null ? null : tractor.clipTracks();
        PartClipTracks.Track track = tracks == null ? null : tracks.track(liftedBy);
        if (track == null || path.size() < 2) {
            return offset;
        }
        float t = track.progress(partialTick) * (path.size() - 1);
        int i = Math.min((int) t, path.size() - 2);
        return path.get(i).lerp(path.get(i + 1), t - i);
    }

    public boolean supports(TowMode mode) {
        return modes.contains(mode);
    }

    public boolean accepts(String vehicleId, List<String> tags) {
        if (accepts.isEmpty()) {
            return true;
        }
        for (String accepted : accepts) {
            if (accepted.startsWith("#")) {
                if (tags.contains(accepted.substring(1))) {
                    return true;
                }
            } else if (accepted.equals(vehicleId)) {
                return true;
            }
        }
        return false;
    }

}

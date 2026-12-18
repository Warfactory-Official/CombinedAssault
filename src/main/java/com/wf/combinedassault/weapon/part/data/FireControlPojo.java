package com.wf.combinedassault.weapon.part.data;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public class FireControlPojo {

    /** Mode when placed: {@code OFF} | {@code AUTO}. */
    @SerializedName("mode")
    public String mode = "OFF";

    /** Horizontal acquisition range, blocks. */
    @SerializedName("range")
    public double range = 32;

    /** Vertical acquisition range, blocks; negative => {@link #range}. */
    @SerializedName("vertical_range")
    public double verticalRange = -1;

    /** Nearer targets ignored, blocks. */
    @SerializedName("min_range")
    public double minRange = 3;

    /** Ticks between searches while targetless. */
    @SerializedName("scan_interval")
    public int scanInterval = 10;

    /** Degrees off the solution that still fires. */
    @SerializedName("aim_tolerance")
    public float aimTolerance = 5;

    /** Vehicle energy units drawn per tick while not OFF; short => idle. */
    @SerializedName("energy_per_tick")
    public float energyPerTick = 0;

    /** Sees invisible entities. */
    @SerializedName("thermal")
    public boolean thermal = true;

    /** Indirect: no line of sight, target must stand under open sky; laid by {@code indirect_fire} on {@code arc}. */
    @SerializedName("indirect")
    public boolean indirect = false;

    /** {@code low} | {@code high}; indirect only. */
    @SerializedName("arc")
    public String arc = "high";

    /** Indirect station only: second profile, mode {@code AUTO_DIRECT}; its own {@code indirect} ignored. */
    @SerializedName("direct")
    public FireControlPojo direct = null;

    /** Target class ids engaged when placed. */
    @SerializedName("classes")
    public List<String> classes = List.of("combinedassault:hostile", "combinedassault:missiles",
            "combinedassault:autonomous");
}

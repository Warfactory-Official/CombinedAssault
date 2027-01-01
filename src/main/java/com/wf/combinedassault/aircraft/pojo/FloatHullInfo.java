package com.wf.combinedassault.aircraft.pojo;

import com.google.gson.annotations.SerializedName;

/** Seaplane hull or float pair; blocks, vehicle frame. */
public class FloatHullInfo {

    /** Origin Y -> water surface, at rest at full weight. */
    @SerializedName("waterline")
    public float waterline;

    /** Waterline -> keel. */
    @SerializedName("draft")
    public float draft;

    @SerializedName("length")
    public float length;

    /** Outer width of hull or float pair. */
    @SerializedName("beam")
    public float beam;

    /** Width of one float of a pair; 0 = single hull. */
    @SerializedName("hull_beam")
    public float hullBeam;

    public void validate() {
        if (!(draft > 0) || !(length > 0) || !(beam > 0)) {
            throw new IllegalArgumentException("float_hull needs draft, length, beam > 0");
        }
        if (hullBeam < 0 || hullBeam * 2 > beam) {
            throw new IllegalArgumentException("float_hull needs 0 <= hull_beam <= beam / 2");
        }
    }
}

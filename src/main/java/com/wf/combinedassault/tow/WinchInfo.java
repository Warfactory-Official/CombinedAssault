package com.wf.combinedassault.tow;

import com.google.gson.annotations.SerializedName;

/** Cable hitch key {@code winch}: the rope can be reeled in and paid out with a load on it. */
public class WinchInfo {

    /** Blocks per second. */
    @SerializedName("speed")
    public float speed = 0.8f;

    /** Heaviest train it reels in, kg; towing on the rope by driving is not limited by it. */
    @SerializedName("max_mass")
    public float maxMass = 30000;

}

package com.wf.combinedassault.vehicle.pojo;

import com.google.gson.annotations.SerializedName;

/** Role: extends its side's network while parked and powered. Absent => only joins one. */
public class NetworkNodeInfo {

    /** Blocks; a link is as long as its shorter end. */
    @SerializedName("link_range")
    public double linkRange = 512;

    /** Antenna above the vehicle's origin, blocks. */
    @SerializedName("mast")
    public double mast = 8;
}

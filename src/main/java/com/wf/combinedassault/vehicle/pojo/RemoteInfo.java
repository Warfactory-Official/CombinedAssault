package com.wf.combinedassault.vehicle.pojo;

import com.google.gson.annotations.SerializedName;

/** Role: operated from a parked body over a datalink. Absent => manned. */
public class RemoteInfo {

    /** Seats are boarded too: remote only while an operator is connected. */
    @SerializedName("crewed")
    public boolean crewed;

    /** Seat whose sight is the feed lens. */
    @SerializedName("camera_seat")
    public int cameraSeat = 0;

    /** Datalink reach, blocks; null => config default. Config may ignore or cap it. */
    @SerializedName("link_range")
    public Double linkRange;

    /** Heaviest this vehicle may be for a drone net to catch it, kg; null => config default. */
    @SerializedName("net_max_kg")
    public Double netMaxKg;

    /** Autopilot: absent => manual only. */
    @SerializedName("autonomy")
    public AutonomyInfo autonomy;

}

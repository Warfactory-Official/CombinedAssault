package com.wf.combinedassault.service;

import com.google.gson.annotations.SerializedName;

/** Vehicle key {@code service}: slow, free repair of vehicles parked next to this one. */
public class ServiceInfo {

    /** Hull to hull, blocks. */
    @SerializedName("reach")
    public double reach = 4;

    /** One system of each neighbour goes up one band per this many seconds. */
    @SerializedName("seconds")
    public int seconds = 30;

}

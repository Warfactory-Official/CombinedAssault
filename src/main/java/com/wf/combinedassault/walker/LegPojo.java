package com.wf.combinedassault.walker;

import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.dynamics.part.data.SuspensionUnitPojo;

public class LegPojo extends SuspensionUnitPojo {

    @SerializedName("thigh")
    public String thigh;

    @SerializedName("shin")
    public String shin;

    /** Hip above the sole at rest, blocks: where the leg carries the body. */
    @SerializedName("hip")
    public double hip;

    @SerializedName("walk_group")
    public int walkGroup;

    @SerializedName("trot_group")
    public int trotGroup;
}

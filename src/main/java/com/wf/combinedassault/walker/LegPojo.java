package com.wf.combinedassault.walker;

import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.dynamics.part.data.SuspensionUnitPojo;
import java.util.List;
import org.jetbrains.annotations.Nullable;

public class LegPojo extends SuspensionUnitPojo {

    @SerializedName("thigh")
    public String thigh;

    @SerializedName("shin")
    public String shin;

    /** Hip to ankle, instead of {@link #thigh} + {@link #shin}. */
    @Nullable
    @SerializedName("bones")
    public List<String> bones;

    /** Hip above the sole at rest, blocks: where the leg carries the body. */
    @SerializedName("hip")
    public double hip;

    /** Hip joint to ankle joint with a straight knee, blocks. */
    @SerializedName("length")
    public double length;

    /** Ankle joint above the sole, blocks. */
    @SerializedName("ankle")
    public double ankle;

    /** Hip joint x, z; none: over the foot. */
    @Nullable
    @SerializedName("joint")
    public double[] joint;

    /** Foot x, z while parked; none: at rest position. */
    @Nullable
    @SerializedName("folded")
    public double[] folded;

    @SerializedName("walk_group")
    public int walkGroup;

    @SerializedName("trot_group")
    public int trotGroup;
}

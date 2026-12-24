package com.wf.combinedassault.dynamics.dig;

import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.vehicle.part.data.PartUnitPojo;

public class BladeUnitPojo extends PartUnitPojo {

    /** {@link DigSpec#id()} of its zones. */
    @SerializedName("dig")
    public String dig;
}

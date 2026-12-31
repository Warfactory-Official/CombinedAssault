package com.wf.combinedassault.mine;

import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.vehicle.part.data.PartUnitPojo;
import net.minecraft.world.phys.Vec3;

public class MinePloughPojo extends PartUnitPojo {

    /** Mine item, taken from the vehicle's storage. */
    @SerializedName("mine")
    public String mine;

    /** Blocks between mines. */
    @SerializedName("spacing")
    public double spacing;

    /** Where mines leave the chute, vehicle frame. */
    @SerializedName("chute")
    public Vec3 chute;
}

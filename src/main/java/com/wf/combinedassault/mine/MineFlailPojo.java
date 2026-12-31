package com.wf.combinedassault.mine;

import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.vehicle.part.data.PartUnitPojo;
import net.minecraft.world.phys.Vec3;

public class MineFlailPojo extends PartUnitPojo {

    /** Two opposite corners of the box the chains beat, vehicle frame. */
    @SerializedName("strike")
    public Vec3[] strike;
}

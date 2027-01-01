package com.wf.combinedassault.mine;

import com.wf.combinedassault.vehicle.part.data.PartUnitData;
import net.minecraft.world.phys.AABB;

public class MineFlailData extends PartUnitData {

    /** Vehicle frame. */
    public final AABB strike;

    public MineFlailData(MineFlailPojo pojo) {
        super(pojo);
        if (pojo.strike == null || pojo.strike.length != 2) {
            throw new IllegalArgumentException("part " + pojo.id + ": mine flail needs strike, two corners");
        }
        this.strike = new AABB(pojo.strike[0], pojo.strike[1]);
    }
}

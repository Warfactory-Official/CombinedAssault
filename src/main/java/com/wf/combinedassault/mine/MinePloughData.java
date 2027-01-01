package com.wf.combinedassault.mine;

import com.wf.combinedassault.vehicle.part.data.PartUnitData;
import com.wf.wflib.mine.api.MineItem;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.Vec3;

public class MinePloughData extends PartUnitData {

    public final MineItem mine;
    public final double spacing;
    public final Vec3 chute;

    public MinePloughData(MinePloughPojo pojo) {
        super(pojo);
        if (pojo.mine == null || pojo.chute == null || !(pojo.spacing > 0)) {
            throw new IllegalArgumentException("part " + pojo.id + ": mine plough needs mine, chute, spacing > 0");
        }
        if (!(BuiltInRegistries.ITEM.get(Ids.parse(pojo.mine)) instanceof MineItem item)) {
            throw new IllegalArgumentException("part " + pojo.id + ": " + pojo.mine + " is not a mine item");
        }
        this.mine = item;
        this.spacing = pojo.spacing;
        this.chute = pojo.chute;
    }
}

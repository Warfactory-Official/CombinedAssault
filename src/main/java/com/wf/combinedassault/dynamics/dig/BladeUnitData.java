package com.wf.combinedassault.dynamics.dig;

import com.wf.combinedassault.vehicle.part.data.PartUnitData;

public class BladeUnitData extends PartUnitData {

    public final String dig;

    public BladeUnitData(BladeUnitPojo pojo) {
        super(pojo);
        if (pojo.dig == null) {
            throw new IllegalArgumentException("part " + pojo.id + ": blade without dig");
        }
        this.dig = pojo.dig;
    }
}

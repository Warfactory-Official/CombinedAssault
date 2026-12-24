package com.wf.combinedassault.walker;

import com.wf.combinedassault.dynamics.part.data.SuspensionUnitData;
import org.jetbrains.annotations.Nullable;

public class LegData extends SuspensionUnitData {
    final String thigh;
    final String shin;
    final double hip, length, ankle;
    @Nullable
    final double[] joint;
    final int walkGroup;
    final int trotGroup;

    public LegData(LegPojo pojo) {
        super(pojo);
        if (pojo.thigh == null || pojo.shin == null || getRenderBone() == null) {
            throw new IllegalArgumentException("leg: needs thigh, shin and render_bone (foot) nodes");
        }
        if (!(pojo.hip > 0)) {
            throw new IllegalArgumentException("leg: hip must be above the sole");
        }
        thigh = pojo.thigh;
        shin = pojo.shin;
        hip = pojo.hip;
        length = pojo.length;
        ankle = pojo.ankle;
        joint = pojo.joint;
        walkGroup = pojo.walkGroup;
        trotGroup = pojo.trotGroup;
    }
}

package com.wf.combinedassault.walker;

import com.wf.combinedassault.dynamics.part.data.SuspensionUnitData;
import java.util.List;
import org.jetbrains.annotations.Nullable;

public class LegData extends SuspensionUnitData {
    final List<String> bones;
    final double hip, length, ankle;
    @Nullable
    final double[] joint;
    @Nullable
    final double[] folded;
    final int walkGroup;
    final int trotGroup;

    public LegData(LegPojo pojo) {
        super(pojo);
        if (pojo.bones == null && (pojo.thigh == null || pojo.shin == null) || getRenderBone() == null) {
            throw new IllegalArgumentException("leg: needs thigh, shin or bones, and render_bone (foot) nodes");
        }
        if (!(pojo.hip > 0)) {
            throw new IllegalArgumentException("leg: hip must be above the sole");
        }
        bones = pojo.bones != null ? List.copyOf(pojo.bones) : List.of(pojo.thigh, pojo.shin);
        hip = pojo.hip;
        length = pojo.length;
        ankle = pojo.ankle;
        joint = pojo.joint;
        folded = pojo.folded;
        walkGroup = pojo.walkGroup;
        trotGroup = pojo.trotGroup;
    }
}

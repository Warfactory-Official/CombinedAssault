package com.wf.combinedassault.dynamics.part;

import org.joml.Quaternionf;

/** Part drawn as thigh + shin reaching for its foot node. */
public interface JointedLeg {
    String upperNode();

    String lowerNode();

    String footNode();

    /** Vehicle frame. */
    Quaternionf soleRotation(float partialTick);
}

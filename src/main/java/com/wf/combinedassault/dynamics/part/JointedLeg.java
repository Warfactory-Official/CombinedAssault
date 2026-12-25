package com.wf.combinedassault.dynamics.part;

import java.util.List;
import org.joml.Quaternionf;

/** Part drawn as bones reaching for its foot node. */
public interface JointedLeg {
    /** Hip to ankle, each under the one before. */
    List<String> boneNodes();

    String footNode();

    /** Vehicle frame. */
    Quaternionf soleRotation(float partialTick);
}

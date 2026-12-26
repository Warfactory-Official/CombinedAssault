package com.wf.combinedassault.dynamics.part;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Bones from hip to ankle, model space. */
public abstract class LegBones {
    static final float REACH = 0.999f;

    /** Bone {@code i} from {@code joint[i]} to {@code joint[i + 1]}; last = ankle, within reach. */
    public final Vector3f[] joint;
    public final Quaternionf[] rotation;

    LegBones(int bones) {
        joint = new Vector3f[bones + 1];
        rotation = new Quaternionf[bones];
        for (int i = 0; i <= bones; i++) {
            joint[i] = new Vector3f();
        }
        for (int i = 0; i < bones; i++) {
            rotation[i] = new Quaternionf();
        }
    }

    /** @param up world up in model space */
    public abstract void solve(Vector3f target, Vector3f up);

    public final Vector3f ankle() {
        return joint[joint.length - 1];
    }

    /** @param joints rest pose, hip to ankle */
    public static LegBones of(String name, Vector3f[] joints, Quaternionf[] rest) {
        return switch (rest.length) {
            case 2 -> new TwoBone(name, joints, rest);
            case 3 -> new PantographLeg(name, joints, rest);
            case 4 -> new ArchedLeg(name, joints, rest);
            default -> throw new IllegalStateException("leg " + name + ": 2 to 4 bones, not " + rest.length);
        };
    }
}

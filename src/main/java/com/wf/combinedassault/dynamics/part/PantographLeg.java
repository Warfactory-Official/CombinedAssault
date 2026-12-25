package com.wf.combinedassault.dynamics.part;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Three bones, the last parallel to the first: a horse's stifle and hock (elbow and carpus) flex as one. Folds to its rest side. */
final class PantographLeg extends LegBones {
    private final Vector3f hip, pole;
    private final float upper, middle, lower;
    private final Vector3f[] rest = new Vector3f[3];
    private final Quaternionf[] restRotation;
    private final Vector3f line = new Vector3f(), side = new Vector3f(), way = new Vector3f();

    PantographLeg(String name, Vector3f[] joints, Quaternionf[] restRotation) {
        super(3);
        this.restRotation = restRotation;
        hip = new Vector3f(joints[0]);
        upper = joints[0].distance(joints[1]);
        middle = joints[1].distance(joints[2]);
        lower = joints[2].distance(joints[3]);
        for (int i = 0; i < 3; i++) {
            rest[i] = joints[i + 1].sub(joints[i], new Vector3f()).normalize();
        }
        joints[3].sub(hip, line).normalize();
        pole = new Vector3f(rest[0]).fma(-rest[0].dot(line), line);
        if (pole.lengthSquared() < 1.0e-4f || rest[0].dot(rest[2]) < 0.999f) {
            throw new IllegalStateException("leg " + name + ": rest pose needs a bent knee, first and last bone parallel");
        }
    }

    @Override
    public void solve(Vector3f target, Vector3f up) {
        target.sub(hip, line);
        float distance = line.length();
        line.div(distance);
        float ends = upper + lower;
        float reach = Math.clamp(distance, Math.abs(ends - middle) + 1.0e-3f, (ends + middle) * REACH);
        side.set(pole).fma(-pole.dot(line), line).normalize();
        float along = (ends * ends - middle * middle + reach * reach) / (2 * reach);
        way.set(line).mul(along).fma((float) Math.sqrt(Math.max(0, ends * ends - along * along)), side).div(ends);
        joint[0].set(hip);
        joint[1].set(hip).fma(upper, way);
        joint[3].set(hip).fma(reach, line);
        joint[2].set(joint[3]).fma(-lower, way);
        for (int i = 0; i < 3; i++) {
            joint[i + 1].sub(joint[i], way).normalize();
            rotation[i].rotationTo(rest[i], way).mul(restRotation[i]);
        }
    }
}

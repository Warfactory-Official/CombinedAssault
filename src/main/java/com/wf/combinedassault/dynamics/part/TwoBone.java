package com.wf.combinedassault.dynamics.part;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Hip -> knee -> ankle in model space from the rest pose; the knee keeps its rest side of the hip -> ankle line. */
final class TwoBone extends LegBones {
    private final Vector3f hip, thigh, shin, pole;
    private final Quaternionf restUpper, restLower;
    private final float thighLength, shinLength;
    private final Vector3f line = new Vector3f(), side = new Vector3f();

    TwoBone(String name, Vector3f[] joints, Quaternionf[] rest) {
        super(2);
        hip = new Vector3f(joints[0]);
        restUpper = new Quaternionf(rest[0]);
        restLower = new Quaternionf(rest[1]);
        Vector3f restKnee = joints[1], restAnkle = joints[2];
        thigh = restKnee.sub(hip, new Vector3f());
        shin = restAnkle.sub(restKnee, new Vector3f());
        thighLength = thigh.length();
        shinLength = shin.length();
        thigh.div(thighLength);
        shin.div(shinLength);
        restAnkle.sub(hip, line).normalize();
        pole = new Vector3f(thigh).fma(-thigh.dot(line), line);
        if (pole.lengthSquared() < 1.0e-4f) {
            throw new IllegalStateException("leg " + name + ": rest pose needs a bent knee");
        }
    }

    @Override
    public void solve(Vector3f target, Vector3f up) {
        Vector3f knee = joint[1], ankle = joint[2];
        target.sub(hip, line);
        float distance = line.length();
        line.div(distance);
        float reach = Math.clamp(distance, Math.abs(thighLength - shinLength) + 1.0e-3f, (thighLength + shinLength) * REACH);
        side.set(pole).fma(-pole.dot(line), line).normalize();
        float along = (thighLength * thighLength - shinLength * shinLength + reach * reach) / (2 * reach);
        float out = (float) Math.sqrt(Math.max(0, thighLength * thighLength - along * along));
        knee.set(line).mul(along).fma(out, side);
        ankle.set(line).mul(reach);
        rotation[0].rotationTo(thigh, side.set(knee).normalize()).mul(restUpper);
        rotation[1].rotationTo(shin, ankle.sub(knee, side).normalize()).mul(restLower);
        joint[0].set(hip);
        knee.add(hip);
        ankle.add(hip);
    }
}

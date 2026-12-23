package com.wf.combinedassault.dynamics.part;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Hip -> knee -> ankle in model space from the rest pose; the knee keeps its rest side of the hip -> ankle line. */
public final class TwoBone {
    private static final float REACH = 0.999f;

    private final Vector3f hip, thigh, shin, pole;
    private final Quaternionf restUpper, restLower;
    private final float thighLength, shinLength;
    private final Vector3f line = new Vector3f(), side = new Vector3f();

    /** Solved pose, model space; {@link #ankle} within reach. */
    public final Vector3f knee = new Vector3f(), ankle = new Vector3f();
    public final Quaternionf upper = new Quaternionf(), lower = new Quaternionf();

    public TwoBone(String name, Vector3f hip, Quaternionf restUpper, Vector3f restKnee, Quaternionf restLower, Vector3f restAnkle) {
        this.hip = new Vector3f(hip);
        this.restUpper = new Quaternionf(restUpper);
        this.restLower = new Quaternionf(restLower);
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

    public void solve(Vector3f target) {
        target.sub(hip, line);
        float distance = line.length();
        line.div(distance);
        float reach = Math.clamp(distance, Math.abs(thighLength - shinLength) + 1.0e-3f, (thighLength + shinLength) * REACH);
        side.set(pole).fma(-pole.dot(line), line).normalize();
        float along = (thighLength * thighLength - shinLength * shinLength + reach * reach) / (2 * reach);
        float out = (float) Math.sqrt(Math.max(0, thighLength * thighLength - along * along));
        knee.set(line).mul(along).fma(out, side);
        ankle.set(line).mul(reach);
        upper.rotationTo(thigh, side.set(knee).normalize()).mul(restUpper);
        lower.rotationTo(shin, ankle.sub(knee, side).normalize()).mul(restLower);
        knee.add(hip);
        ankle.add(hip);
    }
}

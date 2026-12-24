package com.wf.combinedassault.render.gem.shard;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Mass, balance point and inertia of one wreck piece, from the plates it still has. {@code at}: world place of model point {@link #origin}. */
public final class ShardBody {

    final float mass;
    private final Vector3f origin, balance;
    /** Model frame, about {@link #balance}. */
    private final Matrix3f inverse;

    private final Vector3f arm = new Vector3f(), turned = new Vector3f();
    private final Quaternionf turn = new Quaternionf();

    /** @param points centre of each part; {@code masses}, {@code radii} (gyration) alongside */
    public ShardBody(Vector3f origin, Vector3f[] points, float[] masses, float[] radii, int count) {
        this.origin = origin;
        float sum = 0;
        balance = new Vector3f();
        for (int i = 0; i < count; i++) {
            sum += masses[i];
            balance.fma(masses[i], points[i]);
        }
        mass = Math.max(sum, 1e-3f);
        if (sum > 0) {
            balance.div(sum);
        } else {
            balance.set(origin);
        }
        float xx = 0, yy = 0, zz = 0, xy = 0, xz = 0, yz = 0;
        for (int i = 0; i < count; i++) {
            Vector3f r = points[i].sub(balance, turned);
            float m = masses[i], own = m * radii[i] * radii[i];
            xx += m * (r.y * r.y + r.z * r.z) + own;
            yy += m * (r.x * r.x + r.z * r.z) + own;
            zz += m * (r.x * r.x + r.y * r.y) + own;
            xy -= m * r.x * r.y;
            xz -= m * r.x * r.z;
            yz -= m * r.y * r.z;
        }
        float least = mass * 0.05f;
        inverse = new Matrix3f(xx + least, xy, xz, xy, yy + least, yz, xz, yz, zz + least).invert();
    }

    /** World arm from {@code at} to the balance point. */
    Vector3f arm(Quaternionf rotation, Vector3f out) {
        return rotation.transform(out.set(balance).sub(origin));
    }

    /** World angular velocity change from world angular impulse {@code l}, in place. */
    Vector3f yield(Quaternionf rotation, Vector3f l) {
        return rotation.transform(inverse.transform(rotation.transformInverse(l)));
    }

    /** Moves by {@code step} ticks, turning about the balance point; {@code v} stays the velocity of {@code at}. */
    public void move(Vector3f at, Quaternionf rotation, Vector3f v, Vector3f w, float step) {
        arm(rotation, arm);
        v.add(w.cross(arm, turned));
        at.add(arm).fma(step, v);
        float angle = w.length() * step;
        if (angle > 1e-6f) {
            float k = step / angle;
            rotation.premul(turn.rotationAxis(angle, w.x * k, w.y * k, w.z * k)).normalize();
        }
        arm(rotation, arm);
        at.sub(arm);
        v.sub(w.cross(arm, turned));
    }
}

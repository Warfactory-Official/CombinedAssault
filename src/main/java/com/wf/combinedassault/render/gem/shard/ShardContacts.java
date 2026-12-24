package com.wf.combinedassault.render.gem.shard;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;

/** Ground contacts of one wreck piece and the impulses they give it: no bounce, Coulomb friction, crushed skin resists rolling. */
public final class ShardContacts {

    @FunctionalInterface
    public interface Ground {
        /** Surface above a point inside the ground, -inf in the open. */
        float top(Vector3f point);
    }

    private static final float SLOP = 0.04f;
    private static final float FRICTION = 0.9f;
    /** Blocks the skin flattens under load: lever holding the piece against rolling. */
    private static final float DENT = 0.35f;
    /** Deeper than this: ran into a wall, not onto a surface. */
    private static final float STEP_UP = 1.2f;
    private static final float LIFT_MAX = 0.35f;
    private static final int ROUNDS = 8;

    /** Mean contact. */
    public final Vector3f where = new Vector3f();
    private int count;
    private float lift;
    private boolean wall;
    /** Per contact: place xyz, normal xyz, impulse along the normal, friction impulse xyz. */
    private static final int STRIDE = 10;
    private float[] data = new float[STRIDE * 32];

    private final Vector3f r = new Vector3f(), n = new Vector3f(), u = new Vector3f(), l = new Vector3f(),
            arm = new Vector3f(), t = new Vector3f(), f = new Vector3f(), vel = new Vector3f();

    /** @return contacts found */
    public int find(Vector3f[] feet, int size, Vector3f at, Vector3f v, Vector3f w, Ground ground) {
        count = 0;
        lift = 0;
        wall = false;
        where.zero();
        for (int i = 0; i < size; i++) {
            Vector3f foot = feet[i];
            float depth = ground.top(r.set(foot.x, foot.y - SLOP, foot.z)) - foot.y;
            if (depth <= -SLOP) {
                continue;
            }
            n.set(0, 1, 0);
            if (depth > STEP_UP) {
                w.cross(r.set(foot).sub(at), u).add(v);
                float flat = (float) Math.sqrt(u.x * u.x + u.z * u.z);
                if (flat > 0.02f) {
                    n.set(-u.x / flat, 0, -u.z / flat);
                    wall = true;
                }
            } else {
                lift = Math.max(lift, depth);
            }
            if ((count + 1) * STRIDE > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            int k = count++ * STRIDE;
            data[k] = foot.x;
            data[k + 1] = foot.y;
            data[k + 2] = foot.z;
            data[k + 3] = n.x;
            data[k + 4] = n.y;
            data[k + 5] = n.z;
            data[k + 6] = data[k + 7] = data[k + 8] = data[k + 9] = 0;
            where.add(foot);
        }
        if (count > 0) {
            where.div(count);
        }
        return count;
    }

    /** Stops the piece at the contacts of the last {@link #find}. */
    public void solve(ShardBody body, Vector3f at, Quaternionf rotation, Vector3f v, Vector3f w, float step) {
        body.arm(rotation, arm);
        v.add(w.cross(arm, u));
        float px = at.x + arm.x, py = at.y + arm.y, pz = at.z + arm.z;
        for (int round = 0; round < ROUNDS; round++) {
            for (int k = 0; k < count * STRIDE; k += STRIDE) {
                r.set(data[k] - px, data[k + 1] - py, data[k + 2] - pz);
                n.set(data[k + 3], data[k + 4], data[k + 5]);
                w.cross(r, vel).add(v);
                float had = data[k + 6];
                float push = Math.max(0, had - vel.dot(n) / give(body, rotation, n));
                data[k + 6] = push;
                apply(body, rotation, v, w, u.set(n).mul(push - had));

                w.cross(r, vel).add(v);
                t.set(vel).fma(-vel.dot(n), n);
                float slip = t.length();
                f.set(data[k + 7], data[k + 8], data[k + 9]);
                u.set(f);
                if (slip > 1e-6f) {
                    t.div(slip);
                    f.fma(-slip / give(body, rotation, t), t);
                }
                float most = FRICTION * push, size = f.length();
                if (size > most) {
                    f.mul(most / size);
                }
                data[k + 7] = f.x;
                data[k + 8] = f.y;
                data[k + 9] = f.z;
                f.sub(u, u);
                apply(body, rotation, v, w, u);
            }
        }
        float load = 0;
        for (int k = 0; k < count * STRIDE; k += STRIDE) {
            load += data[k + 6];
        }
        float spin = w.length();
        if (spin > 1e-6f) {
            float eases = body.yield(rotation, l.set(w).div(spin)).dot(w) / spin;
            w.mul(1 - Math.min(1, load * DENT * eases / spin));
        }
        if (wall) {
            at.x -= v.x * step;
            at.z -= v.z * step;
        }
        at.y += Math.min(lift, LIFT_MAX);
        v.sub(w.cross(arm, u));
    }

    /** Speed gained along {@code d} at {@link #r} per unit impulse along it. */
    private float give(ShardBody body, Quaternionf rotation, Vector3f d) {
        return 1 / body.mass + body.yield(rotation, r.cross(d, l)).cross(r).dot(d);
    }

    private void apply(ShardBody body, Quaternionf rotation, Vector3f v, Vector3f w, Vector3f impulse) {
        v.fma(1 / body.mass, impulse);
        w.add(body.yield(rotation, r.cross(impulse, l)));
    }
}

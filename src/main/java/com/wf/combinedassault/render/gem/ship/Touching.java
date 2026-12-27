package com.wf.combinedassault.render.gem.ship;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.List;

/** Which of many pieces come within {@link #reach} of each other, by points on their skin. Any thread. */
final class Touching {

    @FunctionalInterface
    interface Pair {
        void meet(int a, int b, Vector3f at);
    }

    final float reach;
    /** Per piece, xyz. */
    private final float[][] points;
    private final Long2IntOpenHashMap first = new Long2IntOpenHashMap();
    private int[] next;
    private int[] owner;
    private float[] all;

    Touching(List<float[]> points, float reach) {
        this.reach = reach;
        this.points = points.toArray(float[][]::new);
        int n = 0;
        for (float[] p : this.points) {
            n += p.length / 3;
        }
        next = new int[n];
        owner = new int[n];
        all = new float[n * 3];
        first.defaultReturnValue(-1);
        int at = 0;
        for (int i = 0; i < this.points.length; i++) {
            float[] p = this.points[i];
            System.arraycopy(p, 0, all, at * 3, p.length);
            for (int k = 0; k < p.length; k += 3) {
                next[at] = first.put(key(p[k], p[k + 1], p[k + 2], reach, 0, 0, 0), at);
                owner[at++] = i;
            }
        }
    }

    /** Each touching pair once, a < b, with a point of the contact. */
    void pairs(Pair out) {
        LongOpenHashSet met = new LongOpenHashSet();
        Vector3f at = new Vector3f();
        for (int p = 0; p < owner.length; p++) {
            float x = all[p * 3], y = all[p * 3 + 1], z = all[p * 3 + 2];
            for (int d = 0; d < 27; d++) {
                for (int q = first.get(key(x, y, z, reach, d % 3 - 1, d / 3 % 3 - 1, d / 9 - 1)); q >= 0; q = next[q]) {
                    int a = owner[p], b = owner[q];
                    if (a < b && square(q, x, y, z) <= reach * reach && met.add((long) a << 32 | b)) {
                        out.meet(a, b, at.set(x, y, z));
                    }
                }
            }
        }
    }

    /** Nearest point of a piece marked in {@code of}, searched as far as {@code reach}. */
    boolean touches(float x, float y, float z, boolean[] of) {
        for (int d = 0; d < 27; d++) {
            for (int q = first.get(key(x, y, z, reach, d % 3 - 1, d / 3 % 3 - 1, d / 9 - 1)); q >= 0; q = next[q]) {
                if (of[owner[q]] && square(q, x, y, z) <= reach * reach) {
                    return true;
                }
            }
        }
        return false;
    }

    /** {piece, distance} nearest to {@code from} among those marked. */
    float[] nearest(int from, boolean[] of) {
        float[] own = points[from];
        int step = Math.max(1, own.length / 3 / 24) * 3;
        float least = Float.MAX_VALUE;
        int best = -1;
        for (int q = 0; q < owner.length; q++) {
            if (!of[owner[q]] || owner[q] == from) {
                continue;
            }
            for (int k = 0; k < own.length; k += step) {
                float s = square(q, own[k], own[k + 1], own[k + 2]);
                if (s < least) {
                    least = s;
                    best = owner[q];
                }
            }
        }
        return new float[]{best, (float) Math.sqrt(least)};
    }

    float[] of(int piece) {
        return points[piece];
    }

    private float square(int q, float x, float y, float z) {
        float dx = all[q * 3] - x, dy = all[q * 3 + 1] - y, dz = all[q * 3 + 2] - z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Points at most {@code spacing} apart on triangles of {@link ShipPlan#STRIDE} floats a corner. */
    static float[] sample(FloatArrayList v, int[] triangles, float spacing) {
        LongOpenHashSet seen = new LongOpenHashSet();
        FloatArrayList out = new FloatArrayList();
        float[] raw = v.elements();
        float[] c = new float[9];
        for (int t : triangles) {
            for (int k = 0; k < 3; k++) {
                System.arraycopy(raw, t * ShipPlan.TRIANGLE + k * ShipPlan.STRIDE, c, k * 3, 3);
            }
            int base = 0;
            for (int k = 1; k < 3; k++) {
                if (distance(c, k * 3, (k + 1) % 3 * 3) > distance(c, base * 3, (base + 1) % 3 * 3)) {
                    base = k;
                }
            }
            int a = base * 3, b = (base + 1) % 3 * 3, top = (base + 2) % 3 * 3;
            float length = distance(c, a, b);
            float height = twiceArea(c) / Math.max(length, 1e-6f);
            int rows = Math.max(1, (int) Math.ceil(height / spacing));
            for (int r = 0; r <= rows; r++) {
                float up = (float) r / rows;
                int steps = Math.max(1, (int) Math.ceil(length * (1 - up) / spacing));
                for (int k = 0; k <= steps; k++) {
                    float s = (1 - up) * k / steps, o = 1 - up - s;
                    float x = c[a] * o + c[b] * s + c[top] * up, y = c[a + 1] * o + c[b + 1] * s + c[top + 1] * up,
                            z = c[a + 2] * o + c[b + 2] * s + c[top + 2] * up;
                    if (seen.add(key(x, y, z, spacing * 0.8f, 0, 0, 0))) {
                        out.add(x);
                        out.add(y);
                        out.add(z);
                    }
                }
            }
        }
        return out.toFloatArray();
    }

    private static float distance(float[] c, int a, int b) {
        float x = c[a] - c[b], y = c[a + 1] - c[b + 1], z = c[a + 2] - c[b + 2];
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private static float twiceArea(float[] c) {
        return new Vector3f(c[3] - c[0], c[4] - c[1], c[5] - c[2]).cross(c[6] - c[0], c[7] - c[1], c[8] - c[2]).length();
    }

    /** Connected sets of triangles with common corners. */
    static List<int[]> welded(FloatArrayList v, float tolerance) {
        int n = v.size() / ShipPlan.TRIANGLE;
        int[] root = new int[n];
        Arrays.setAll(root, i -> i);
        Long2IntOpenHashMap corners = new Long2IntOpenHashMap();
        corners.defaultReturnValue(-1);
        for (int t = 0; t < n; t++) {
            for (int k = 0; k < 3; k++) {
                int at = t * ShipPlan.TRIANGLE + k * ShipPlan.STRIDE;
                int other = corners.putIfAbsent(key(v.getFloat(at), v.getFloat(at + 1), v.getFloat(at + 2), tolerance, 0, 0, 0), t);
                if (other >= 0) {
                    union(root, t, other);
                }
            }
        }
        return sets(root);
    }

    static List<int[]> sets(int[] root) {
        Long2ObjectOpenHashMap<IntArrayList> sets = new Long2ObjectOpenHashMap<>();
        for (int i = 0; i < root.length; i++) {
            sets.computeIfAbsent(find(root, i), k -> new IntArrayList()).add(i);
        }
        return sets.values().stream().map(IntArrayList::toIntArray).sorted((a, b) -> Integer.compare(a[0], b[0])).toList();
    }

    static int find(int[] root, int i) {
        while (root[i] != i) {
            i = root[i] = root[root[i]];
        }
        return i;
    }

    static void union(int[] root, int a, int b) {
        root[find(root, a)] = find(root, b);
    }

    private static long key(float px, float py, float pz, float cell, int dx, int dy, int dz) {
        long x = (long) Math.floor(px / cell) + dx, y = (long) Math.floor(py / cell) + dy, z = (long) Math.floor(pz / cell) + dz;
        return (x & 0x1FFFFF) << 42 | (y & 0x1FFFFF) << 21 | z & 0x1FFFFF;
    }
}

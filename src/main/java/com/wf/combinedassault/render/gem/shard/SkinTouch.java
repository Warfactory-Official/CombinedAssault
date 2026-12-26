package com.wf.combinedassault.render.gem.shard;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.joml.Intersectionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Which pieces of skin touch, from points {@link #SPACING} apart on their triangles. Any thread. */
public final class SkinTouch {

    /** Gap (blocks) still counted as touching. */
    public static final float REACH = 0.12f;
    /** Gap up to which two pieces look like one. */
    private static final float JOINED = 0.02f;
    private static final float SPACING = 0.08f;

    /** Per piece: its points. */
    public final Vector3f[][] points;
    /** Per piece: pieces within {@link #REACH}, ascending. */
    public final int[][] near;
    /** Per piece: those of {@link #near} without a visible gap; after {@link #join}. */
    public int[][] joined;
    /** Points by {@link #REACH} cell: indices into {@link #all}. */
    private final Long2ObjectOpenHashMap<IntArrayList> cells;
    private final List<Vector3f> all;
    private final IntArrayList owner;

    private SkinTouch(Vector3f[][] points, int[][] near, Long2ObjectOpenHashMap<IntArrayList> cells,
                      List<Vector3f> all, IntArrayList owner) {
        this.points = points;
        this.near = near;
        this.cells = cells;
        this.all = all;
        this.owner = owner;
    }

    /** @param pieces triangles of each, 9 floats apiece */
    public static SkinTouch of(List<float[]> pieces) {
        int n = pieces.size();
        Vector3f[][] points = new Vector3f[n][];
        Long2ObjectOpenHashMap<IntArrayList> cells = new Long2ObjectOpenHashMap<>();
        List<Vector3f> all = new ArrayList<>();
        IntArrayList owner = new IntArrayList();
        for (int i = 0; i < n; i++) {
            Long2ObjectOpenHashMap<Vector3f> own = new Long2ObjectOpenHashMap<>();
            float[] t = pieces.get(i);
            for (int at = 0; at < t.length; at += 9) {
                sample(t, at, own);
            }
            points[i] = own.values().toArray(Vector3f[]::new);
            for (Vector3f p : points[i]) {
                cells.computeIfAbsent(key(p, REACH, 0, 0, 0), k -> new IntArrayList()).add(all.size());
                all.add(p);
                owner.add(i);
            }
        }
        IntOpenHashSet[] near = new IntOpenHashSet[n];
        Arrays.setAll(near, i -> new IntOpenHashSet());
        for (Long2ObjectMap.Entry<IntArrayList> cell : cells.long2ObjectEntrySet()) {
            Vector3f any = all.get(cell.getValue().getInt(0));
            for (int d = 0; d < 27; d++) {
                IntArrayList others = cells.get(key(any, REACH, d % 3 - 1, d / 3 % 3 - 1, d / 9 - 1));
                if (others == null) {
                    continue;
                }
                for (int a : cell.getValue()) {
                    int i = owner.getInt(a);
                    for (int b : others) {
                        int k = owner.getInt(b);
                        if (k > i && !near[i].contains(k) && all.get(a).distanceSquared(all.get(b)) <= REACH * REACH) {
                            near[i].add(k);
                            near[k].add(i);
                        }
                    }
                }
            }
        }
        return new SkinTouch(points, sorted(near), cells, all, owner);
    }

    /** Fills {@link #joined}. @param pieces as in {@link #of} */
    public SkinTouch join(List<float[]> pieces) {
        IntOpenHashSet[] found = new IntOpenHashSet[near.length];
        Arrays.setAll(found, i -> new IntOpenHashSet());
        for (int i = 0; i < near.length; i++) {
            for (int k : near[i]) {
                if (k > i && meet(pieces.get(i), pieces.get(k))) {
                    found[i].add(k);
                    found[k].add(i);
                }
            }
        }
        joined = sorted(found);
        return this;
    }

    private static boolean meet(float[] a, float[] b) {
        float[] box = box(b, 0, b.length);
        for (int i = 0; i < a.length; i += 9) {
            float[] own = box(a, i, 9);
            if (apart(own, box)) {
                continue;
            }
            for (int k = 0; k < b.length; k += 9) {
                if (!apart(own, box(b, k, 9)) && (meet(a, i, b, k) || meet(b, k, a, i))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A corner of {@code a} lies on {@code b} or a side of it passes through. */
    private static boolean meet(float[] a, int i, float[] b, int k) {
        Vector3f at = new Vector3f();
        for (int c = 0; c < 3; c++) {
            int p = i + c * 3, q = i + (c + 1) % 3 * 3;
            Intersectionf.findClosestPointOnTriangle(b[k], b[k + 1], b[k + 2], b[k + 3], b[k + 4], b[k + 5],
                    b[k + 6], b[k + 7], b[k + 8], a[p], a[p + 1], a[p + 2], at);
            if (at.distanceSquared(a[p], a[p + 1], a[p + 2]) <= JOINED * JOINED
                    || Intersectionf.intersectLineSegmentTriangle(a[p], a[p + 1], a[p + 2], a[q], a[q + 1], a[q + 2],
                    b[k], b[k + 1], b[k + 2], b[k + 3], b[k + 4], b[k + 5], b[k + 6], b[k + 7], b[k + 8], 1e-9f, at)) {
                return true;
            }
        }
        return false;
    }

    /** Lowest corner, highest corner. */
    private static float[] box(float[] t, int from, int length) {
        float[] box = {t[from], t[from + 1], t[from + 2], t[from], t[from + 1], t[from + 2]};
        for (int i = from; i < from + length; i += 3) {
            for (int c = 0; c < 3; c++) {
                box[c] = Math.min(box[c], t[i + c]);
                box[c + 3] = Math.max(box[c + 3], t[i + c]);
            }
        }
        return box;
    }

    private static boolean apart(float[] a, float[] b) {
        for (int c = 0; c < 3; c++) {
            if (a[c] > b[c + 3] + JOINED || b[c] > a[c + 3] + JOINED) {
                return true;
            }
        }
        return false;
    }

    private static int[][] sorted(IntOpenHashSet[] sets) {
        return Arrays.stream(sets).map(s -> {
            int[] out = s.toIntArray();
            Arrays.sort(out);
            return out;
        }).toArray(int[][]::new);
    }

    /** {@code p} is within {@link #REACH} of a piece marked in {@code of}. */
    public boolean touches(Vector3f p, boolean[] of) {
        for (int d = 0; d < 27; d++) {
            IntArrayList others = cells.get(key(p, REACH, d % 3 - 1, d / 3 % 3 - 1, d / 9 - 1));
            for (int k = 0; others != null && k < others.size(); k++) {
                int at = others.getInt(k);
                if (of[owner.getInt(at)] && all.get(at).distanceSquared(p) <= REACH * REACH) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Connected component of each piece, no gaps: its lowest piece. @param pieces as in {@link #of} */
    static int[] islands(List<float[]> pieces) {
        int n = pieces.size();
        float[][] box = pieces.stream().map(t -> box(t, 0, t.length)).toArray(float[][]::new);
        int[] root = new int[n];
        Arrays.fill(root, -1);
        IntArrayList open = new IntArrayList();
        for (int i = 0; i < n; i++) {
            if (root[i] >= 0) {
                continue;
            }
            root[i] = i;
            open.add(i);
            while (!open.isEmpty()) {
                int at = open.removeInt(open.size() - 1);
                for (int k = i + 1; k < n; k++) {
                    if (root[k] < 0 && !apart(box[at], box[k]) && meet(pieces.get(at), pieces.get(k))) {
                        root[k] = i;
                        open.add(k);
                    }
                }
            }
        }
        return root;
    }

    /** Smallest distance between two pieces' points. */
    public float gap(int a, int b) {
        float least = Float.MAX_VALUE;
        for (Vector3f p : points[a]) {
            for (Vector3f q : points[b]) {
                least = Math.min(least, p.distanceSquared(q));
            }
        }
        return (float) Math.sqrt(least);
    }

    /** Rows along the longest side. */
    private static void sample(float[] t, int at, Long2ObjectOpenHashMap<Vector3f> out) {
        Vector3f[] v = new Vector3f[3];
        for (int k = 0; k < 3; k++) {
            v[k] = new Vector3f(t[at + k * 3], t[at + k * 3 + 1], t[at + k * 3 + 2]);
        }
        int base = 0;
        for (int k = 1; k < 3; k++) {
            if (v[k].distanceSquared(v[(k + 1) % 3]) > v[base].distanceSquared(v[(base + 1) % 3])) {
                base = k;
            }
        }
        Vector3f a = v[base], b = v[(base + 1) % 3], c = v[(base + 2) % 3];
        float length = a.distance(b);
        float area = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).length();
        int rows = Math.max(1, (int) Math.ceil(area / Math.max(length, 1e-6f) / SPACING));
        for (int r = 0; r <= rows; r++) {
            float up = (float) r / rows;
            Vector3f from = new Vector3f(a).lerp(c, up), to = new Vector3f(b).lerp(c, up);
            int steps = Math.max(1, (int) Math.ceil(from.distance(to) / SPACING));
            for (int s = 0; s <= steps; s++) {
                Vector3f p = new Vector3f(from).lerp(to, (float) s / steps);
                out.putIfAbsent(key(p, SPACING, 0, 0, 0), p);
            }
        }
    }

    private static long key(Vector3f p, float cell, int dx, int dy, int dz) {
        long x = (long) Math.floor(p.x / cell) + dx, y = (long) Math.floor(p.y / cell) + dy, z = (long) Math.floor(p.z / cell) + dz;
        return (x & 0x1FFFFF) << 42 | (y & 0x1FFFFF) << 21 | z & 0x1FFFFF;
    }
}

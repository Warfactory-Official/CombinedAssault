package com.wf.combinedassault.render.gem;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Where an overhead crane gets past what is already built. Its bridge lies along x and runs along z; everything travels
 * with the hook at its highest. Any thread.
 */
final class CraneWay {

    /** Half width of the magnet. */
    static final float MAGNET = 0.35f;
    /** Above the hook at its highest: undersides of trolley and bridge. */
    private static final float TROLLEY = 0.53f;
    private static final float BRIDGE = 0.89f;
    private static final float TROLLEY_X = 0.58f;
    private static final float TROLLEY_Z = 0.5f;
    private static final float BRIDGE_Z = 0.17f;
    /** Skin this much too high still passes: sampled points are not exact. */
    private static final float GRAZE = 0.01f;
    private static final float STEP = 0.1f;

    /** @param dip it ends this much lower than the hook at its highest */
    record Route(List<Vector3f> corners, float dip) {

        static Route straight(Vector3f from, Vector3f to, float y) {
            return new Route(List.of(new Vector3f(from.x, y, from.z), new Vector3f(to.x, y, to.z)), 0);
        }

        Route dipping(CraneWay past, float dip) {
            for (int i = 0; i + 1 < corners.size(); i++) {
                for (Vector3f[] skin : past.built) {
                    for (Vector3f p : skin) {
                        if (p.y > past.hook - dip && hits(p, corners.get(i), corners.get(i + 1), MAGNET, MAGNET)) {
                            return this;
                        }
                    }
                }
            }
            return new Route(corners, dip);
        }

        float length() {
            float length = 0;
            for (int i = 0; i + 1 < corners.size(); i++) {
                length += corners.get(i).distance(corners.get(i + 1));
            }
            return length;
        }

        /** @param s share of its length */
        Vector3f at(float s, Vector3f out) {
            float left = s * length();
            for (int i = 0; i + 1 < corners.size(); i++) {
                float part = corners.get(i).distance(corners.get(i + 1));
                if (left < part) {
                    return corners.get(i).lerp(corners.get(i + 1), left / part, out);
                }
                left -= part;
            }
            return out.set(corners.getLast());
        }
    }

    private final float hook;
    private final float x;
    private final float z;
    private final int columns;
    private final int rows;
    /** Cells (z, x) the crane may not stand over. */
    private final boolean[] blocked;
    private final List<Vector3f[]> built;
    /** Highest built point per {@link #cell}. */
    private final Map<Long, Float> tops;
    /** Built points above the hook. */
    private final List<Vector3f> high;

    /** @param hook its highest; the crane goes between the corners {@code from} and {@code to} */
    CraneWay(float hook, Vector3f from, Vector3f to) {
        this.hook = hook;
        x = Math.min(from.x, to.x);
        z = Math.min(from.z, to.z);
        columns = 1 + Math.round(Math.abs(to.x - from.x) / STEP);
        rows = 1 + Math.round(Math.abs(to.z - from.z) / STEP);
        blocked = new boolean[columns * rows];
        built = new ArrayList<>();
        tops = new HashMap<>();
        high = new ArrayList<>();
    }

    private CraneWay(CraneWay of) {
        tops = new HashMap<>(of.tops);
        hook = of.hook;
        x = of.x;
        z = of.z;
        columns = of.columns;
        rows = of.rows;
        blocked = of.blocked.clone();
        built = new ArrayList<>(of.built);
        high = new ArrayList<>(of.high);
    }

    CraneWay copy() {
        return new CraneWay(this);
    }

    void build(Vector3f[] skin) {
        built.add(skin);
        for (Vector3f p : skin) {
            tops.merge(cell(p.x, p.z), p.y, Math::max);
            if (p.y <= hook + GRAZE) {
                continue;
            }
            high.add(p);
            block(p, MAGNET, MAGNET);
            if (p.y > hook + TROLLEY + GRAZE) {
                block(p, TROLLEY_X, TROLLEY_Z);
            }
            if (p.y > hook + BRIDGE + GRAZE) {
                block(p, Float.MAX_VALUE, BRIDGE_Z);
            }
        }
    }

    private void block(Vector3f p, float halfX, float halfZ) {
        int left = (int) Math.max(0, Math.ceil((p.x - halfX - x) / STEP - 0.5f));
        int right = (int) Math.min(columns - 1, Math.floor((p.x + halfX - x) / STEP + 0.5f));
        int back = (int) Math.max(0, Math.ceil((p.z - halfZ - z) / STEP - 0.5f));
        int front = (int) Math.min(rows - 1, Math.floor((p.z + halfZ - z) / STEP + 0.5f));
        for (int row = back; row <= front && left <= right; row++) {
            Arrays.fill(blocked, row * columns + left, row * columns + right + 1, true);
        }
    }

    /** Highest built skin in the magnet's column at {@code at}. */
    float top(Vector3f at) {
        float top = -Float.MAX_VALUE;
        for (Vector3f[] skin : built) {
            for (Vector3f p : skin) {
                if (p.y > top && Math.abs(p.x - at.x) < MAGNET && Math.abs(p.z - at.z) < MAGNET) {
                    top = p.y;
                }
            }
        }
        return top;
    }

    /** How deep {@code load}, held at {@code grip}, goes into what is built on its way over; 0 = clears it. */
    float depth(Route route, List<Vector3f[]> load, Vector3f grip) {
        Map<Long, Float> under = new HashMap<>();
        load.forEach(skin -> Arrays.stream(skin).forEach(p -> under.merge(cell(p.x - grip.x, p.z - grip.z), p.y - grip.y, Math::min)));
        float depth = 0;
        Vector3f at = new Vector3f();
        int steps = 1 + (int) (route.length() / (2 * STEP));
        for (int s = 0; s <= steps; s++) {
            route.at((float) s / steps, at);
            for (Map.Entry<Long, Float> e : under.entrySet()) {
                Float top = tops.get(cell(at.x + ((int) (e.getKey() >> 32) + 0.5f) * STEP, at.z + (e.getKey().intValue() + 0.5f) * STEP));
                if (top != null) {
                    depth = Math.max(depth, top - hook - e.getValue());
                }
            }
        }
        return depth;
    }

    private static long cell(float x, float z) {
        return (long) Math.floor(x / STEP) << 32 | (int) Math.floor(z / STEP) & 0xFFFFFFFFL;
    }

    /** Any of {@code skin} in the magnet's way down to {@code at}. */
    static boolean over(Vector3f[] skin, Vector3f at) {
        for (Vector3f p : skin) {
            if (p.y > at.y + GRAZE && Math.abs(p.x - at.x) < MAGNET && Math.abs(p.z - at.z) < MAGNET) {
                return true;
            }
        }
        return false;
    }

    /** {@code skin} hanging from the magnet at {@code grip} reaches into trolley or bridge. */
    static boolean fouls(Vector3f[] skin, Vector3f grip) {
        for (Vector3f p : skin) {
            float over = p.y - grip.y - GRAZE, dx = Math.abs(p.x - grip.x), dz = Math.abs(p.z - grip.z);
            if (over > TROLLEY && dx < TROLLEY_X && dz < TROLLEY_Z || over > BRIDGE && dz < BRIDGE_Z) {
                return true;
            }
        }
        return false;
    }

    /** The crane passes straight from {@code a} to {@code b}, heights aside. */
    boolean straight(Vector3f a, Vector3f b) {
        for (Vector3f p : high) {
            if (hits(p, a, b, MAGNET, MAGNET) || p.y > hook + TROLLEY + GRAZE && hits(p, a, b, TROLLEY_X, TROLLEY_Z)
                    || p.y > hook + BRIDGE + GRAZE && hits(p, a, b, Float.MAX_VALUE, BRIDGE_Z)) {
                return false;
            }
        }
        return true;
    }

    private static boolean hits(Vector3f p, Vector3f a, Vector3f b, float halfX, float halfZ) {
        float from = 0, to = 1;
        for (int axis = 0; axis < 3; axis += 2) {
            float half = axis == 0 ? halfX : halfZ, at = a.get(axis) - p.get(axis), by = b.get(axis) - a.get(axis);
            if (Math.abs(by) < 1e-6f) {
                if (Math.abs(at) >= half) {
                    return false;
                }
                continue;
            }
            float one = (-half - at) / by, two = (half - at) / by;
            from = Math.max(from, Math.min(one, two));
            to = Math.min(to, Math.max(one, two));
        }
        return from < to;
    }

    /** Corners of the shortest way at the hook's height, ends included; null = none. */
    @Nullable Route way(Vector3f from, Vector3f to) {
        Vector3f a = new Vector3f(from.x, hook, from.z), b = new Vector3f(to.x, hook, to.z);
        if (straight(a, b)) {
            return new Route(List.of(a, b), 0);
        }
        if (!straight(a, a) || !straight(b, b)) {
            return null;
        }
        float[] cost = new float[blocked.length];
        int[] back = new int[blocked.length];
        Arrays.fill(cost, Float.MAX_VALUE);
        PriorityQueue<float[]> open = new PriorityQueue<>(Comparator.comparingDouble(e -> e[1]));
        for (int cell : beside(a)) {
            cost[cell] = at(cell).distance(a);
            back[cell] = -1;
            open.add(new float[]{cell, cost[cell] + at(cell).distance(b)});
        }
        List<Integer> ends = beside(b);
        int end = -1;
        while (!open.isEmpty() && end < 0) {
            float[] entry = open.poll();
            int cell = (int) entry[0];
            Vector3f here = at(cell);
            if (entry[1] > cost[cell] + here.distance(b) + 1e-3f) {
                continue;
            }
            if (ends.contains(cell)) {
                end = cell;
                break;
            }
            for (int k = 0; k < 9; k++) {
                int column = cell % columns + k % 3 - 1, row = cell / columns + k / 3 - 1, next = row * columns + column;
                if (column < 0 || row < 0 || column >= columns || row >= rows || blocked[next]) {
                    continue;
                }
                float sum = cost[cell] + here.distance(at(next));
                if (sum < cost[next] - 1e-4f) {
                    cost[next] = sum;
                    back[next] = cell;
                    open.add(new float[]{next, sum + at(next).distance(b)});
                }
            }
        }
        if (end < 0) {
            return null;
        }
        List<Vector3f> all = new ArrayList<>(List.of(b));
        for (int cell = end; cell >= 0; cell = back[cell]) {
            all.add(at(cell));
        }
        all.add(a);
        Collections.reverse(all);
        List<Vector3f> out = new ArrayList<>(List.of(a));
        for (int i = 0; i < all.size() - 1; ) {
            int next = all.size() - 1;
            while (next > i + 1 && !straight(all.get(i), all.get(next))) {
                next--;
            }
            out.add(all.get(next));
            i = next;
        }
        return new Route(out, 0);
    }

    /** Place next to {@code p} the crane may stand at. */
    @Nullable Vector3f nearest(Vector3f p) {
        Vector3f out = null;
        for (int cell = 0; cell < blocked.length; cell++) {
            Vector3f at = at(cell);
            if (!blocked[cell] && (out == null || at.distanceSquared(p) < out.distanceSquared(p))) {
                out = at;
            }
        }
        return out;
    }

    private Vector3f at(int cell) {
        return new Vector3f(x + cell % columns * STEP, hook, z + cell / columns * STEP);
    }

    private List<Integer> beside(Vector3f p) {
        List<Integer> out = new ArrayList<>();
        int column = Math.round((p.x - x) / STEP), row = Math.round((p.z - z) / STEP);
        for (int r = Math.max(0, row - 2); r <= Math.min(rows - 1, row + 2); r++) {
            for (int c = Math.max(0, column - 2); c <= Math.min(columns - 1, column + 2); c++) {
                int cell = r * columns + c;
                if (!blocked[cell] && straight(p, at(cell))) {
                    out.add(cell);
                }
            }
        }
        return out;
    }
}

package com.wf.combinedassault.render.gem.shard;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Where an airframe comes apart, read off its area distribution along z (length) and x (span): centre, front, rear,
 * per side an inner and (long wings) outer panel, one per rotor.
 *
 * @param of     section per plate
 * @param parent section each one hangs on; the centre (0) on itself
 * @param struck section the hit tears off, its seam at the hit; 0 = none
 */
record Sections(int[] of, int[] parent, int struck) {

    private static final float SLICE = 0.5f;
    /** Area share of a slice inside its half width: rotor blades and probes do not count as wing. */
    private static final double WIDTH_SHARE = 0.85;
    private static final float WING_RATIO = 1.6f;
    /** Panels longer than this (blocks) break in two. */
    private static final float LONG_PANEL = 4.5f;
    private static final float MIN_AREA_SHARE = 0.012f;

    /** Hit within this share of a panel from its root: the whole wing goes. */
    private static final float AT_ROOT = 0.25f;
    /** Longest nose or tail a hit takes off, share of the length; least skin, share of the area (probes, booms). */
    private static final float LONG_END = 0.5f, TORN_SHARE = 0.08f;

    private static final int FRONT = 1, REAR = 2, INNER = 3, OUTER = 5, ROTOR = 7;

    /** @param hit plate struck, -1 = unknown */
    static Sections of(Vector3f[] centre, float[] area, int[] rotor, int hit, long seed) {
        Random random = new Random(seed);
        int n = centre.length;
        int[] body = IntStream.range(0, n).filter(i -> rotor[i] == 0).toArray();
        int[] raw = new int[n];
        int rotors = Arrays.stream(rotor).max().orElse(0);
        for (int i = 0; i < n; i++) {
            raw[i] = rotor[i] == 0 ? 0 : ROTOR + rotor[i] - 1;
        }
        int torn = body.length == 0 ? 0 : split(centre, area, body, raw, hit < 0 ? null : centre[hit], random);

        float total = 0;
        float[] sum = new float[ROTOR + rotors];
        for (int i = 0; i < n; i++) {
            sum[raw[i]] += area[i];
            total += area[i];
        }
        int[] id = new int[sum.length];
        List<Integer> parents = new ArrayList<>(List.of(0));
        for (int s = 1; s < sum.length; s++) {
            if (s < ROTOR ? sum[s] < total * MIN_AREA_SHARE : sum[s] == 0) {
                id[s] = s >= OUTER && s < ROTOR ? id[s - 2] : 0;
                continue;
            }
            id[s] = parents.size();
            parents.add(s >= OUTER && s < ROTOR ? id[s - 2] : 0);
        }
        int[] of = new int[n];
        for (int i = 0; i < n; i++) {
            of[i] = id[raw[i]];
        }
        return new Sections(of, parents.stream().mapToInt(Integer::intValue).toArray(), id[torn]);
    }

    /** {@code sign * z} where the fuselage from its {@code sign} end holds {@link #TORN_SHARE} of the skin. */
    private static float end(Vector3f[] centre, float[] area, int[] body, float root, int sign) {
        float total = 0;
        for (int i : body) {
            total += area[i];
        }
        Integer[] order = Arrays.stream(body).filter(i -> Math.abs(centre[i].x) <= root).boxed()
                .sorted(Comparator.comparingDouble(i -> -sign * centre[i].z)).toArray(Integer[]::new);
        float sum = 0;
        for (int i : order) {
            sum += area[i];
            if (sum >= total * TORN_SHARE) {
                return sign * centre[i].z;
            }
        }
        return -Float.MAX_VALUE;
    }

    /** @return raw section the hit takes off, 0 = none */
    private static int split(Vector3f[] centre, float[] area, int[] body, int[] raw, @Nullable Vector3f hit,
                             Random random) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE, span = 0;
        for (int i : body) {
            lo = Math.min(lo, centre[i].z);
            hi = Math.max(hi, centre[i].z);
            span = Math.max(span, Math.abs(centre[i].x));
        }
        float length = hi - lo;
        int slices = Math.max(1, (int) Math.ceil(length / SLICE + 1e-3f));
        float[] width = new float[slices];
        for (int s = 0; s < slices; s++) {
            float from = lo + s * SLICE;
            width[s] = width(centre, area, Arrays.stream(body)
                    .filter(i -> centre[i].z >= from && centre[i].z < from + SLICE).boxed().toArray(Integer[]::new));
        }
        float[] sorted = width.clone();
        Arrays.sort(sorted);
        float half = Math.clamp(sorted[(int) (slices * 0.3f)], 0.4f, Math.max(0.41f, span * 0.35f));
        int widest = 0;
        for (int s = 1; s < slices; s++) {
            widest = width[s] > width[widest] ? s : widest;
        }
        boolean winged = width[widest] > half * WING_RATIO;
        int from = widest, to = widest;
        while (winged && from > 0 && width[from - 1] > half * WING_RATIO) {
            from--;
        }
        while (winged && to < slices - 1 && width[to + 1] > half * WING_RATIO) {
            to++;
        }
        float wingRear = lo + from * SLICE, wingFront = lo + (to + 1) * SLICE;
        float front = Math.min(winged ? wingFront : hi, hi - length * (0.24f + random.nextFloat() * 0.08f));
        float rear = Math.max(winged ? wingRear : lo, lo + length * (0.2f + random.nextFloat() * 0.08f));
        float root = half * 1.3f;
        float tip = span - root > LONG_PANEL ? root + (span - root) * (0.45f + random.nextFloat() * 0.15f)
                : Float.MAX_VALUE;
        float[] tips = {tip, tip};
        int torn = 0;
        if (hit != null) {
            float x = Math.abs(hit.x);
            int side = hit.x < 0 ? 1 : 0;
            if (winged && x > root && hit.z >= wingRear && hit.z < wingFront) {
                boolean whole = x < root + (span - root) * AT_ROOT;
                torn = (whole ? INNER : OUTER) + side;
                if (!whole) {
                    tips[side] = x - SLICE;
                }
            } else if (hit.z > lo + length * 0.5f) {
                torn = FRONT;
                front = Math.clamp(Math.min(hit.z, end(centre, area, body, root, 1)), hi - length * LONG_END, hi);
            } else {
                torn = REAR;
                rear = Math.clamp(Math.max(hit.z, -end(centre, area, body, root, -1)), lo, lo + length * LONG_END);
            }
        }
        for (int i : body) {
            Vector3f c = centre[i];
            float x = Math.abs(c.x);
            int side = c.x < 0 ? 1 : 0;
            if (winged && x > root && c.z >= wingRear && c.z < wingFront) {
                raw[i] = (x > tips[side] ? OUTER : INNER) + side;
            } else {
                raw[i] = c.z >= front ? FRONT : c.z < rear ? REAR : 0;
            }
        }
        return torn;
    }

    private static float width(Vector3f[] centre, float[] area, Integer[] slice) {
        Arrays.sort(slice, (a, b) -> Float.compare(Math.abs(centre[a].x), Math.abs(centre[b].x)));
        double total = Arrays.stream(slice).mapToDouble(i -> area[i]).sum(), run = 0;
        for (int i : slice) {
            run += area[i];
            if (run >= total * WIDTH_SHARE) {
                return Math.abs(centre[i].x);
            }
        }
        return 0;
    }
}

package com.wf.combinedassault.rail.plan;

import java.util.Arrays;

/** Track heights along a route: the least digging and filling no steeper than asked. */
final class HeightProfile {

    /** Samples between two heights chosen. */
    private static final int STATION = 8;
    /** Heights between level and the steepest a station may rise. */
    private static final int STEPS = 2;
    /** A cutting deeper than this is a tunnel, fill higher than this a bridge: no dearer the deeper it is. */
    private static final double CUT = 10;
    private static final double FILL = 8;
    /** Of a station climbing at the steepest, in m of cutting along it. */
    private static final double CLIMB = 0.1;

    private HeightProfile() {
    }

    /**
     * @param ground surface at samples 1 m apart
     * @param fixed  height wanted there, NaN = none
     * @param rise   most height gained or lost over a sample
     * @return null when two fixed heights are too far apart for {@code rise}
     */
    static double[] solve(double[] ground, double[] fixed, double rise) {
        int n = ground.length;
        double[] floor = new double[n];
        double[] ceiling = new double[n];
        for (int i = 0; i < n; i++) {
            boolean set = !Double.isNaN(fixed[i]);
            floor[i] = set ? fixed[i] : Double.NEGATIVE_INFINITY;
            ceiling[i] = set ? fixed[i] : Double.POSITIVE_INFINITY;
        }
        spread(floor, rise, 1);
        spread(ceiling, rise, -1);
        for (int i = 0; i < n; i++) {
            if (floor[i] > ceiling[i] + 1e-6) {
                return null;
            }
        }
        double[] out = cheapest(ground, floor, ceiling, rise);
        for (int i = 0; i < n; i++) {
            out[i] = Math.clamp(out[i], Math.min(floor[i], ceiling[i]), ceiling[i]);
        }
        return out;
    }

    /** What the fixed heights leave open: {@code side} 1 = no lower than, -1 = no higher than. */
    private static void spread(double[] h, double rise, int side) {
        for (int i = 1; i < h.length; i++) {
            h[i] = side * Math.max(side * h[i], side * h[i - 1] - rise);
        }
        for (int i = h.length - 2; i >= 0; i--) {
            h[i] = side * Math.max(side * h[i], side * h[i + 1] - rise);
        }
    }

    private static double[] cheapest(double[] ground, double[] floor, double[] ceiling, double rise) {
        int n = ground.length;
        int stations = (n - 1 + STATION - 1) / STATION + 1;
        double step = rise * STATION / STEPS;
        double base = Arrays.stream(ground).min().orElseThrow();
        double top = Arrays.stream(ground).max().orElseThrow();
        for (int i = 0; i < n; i++) {
            if (Double.isFinite(floor[i])) {
                base = Math.min(base, floor[i]);
                top = Math.max(top, floor[i]);
            }
        }
        int heights = (int) Math.ceil((top - base) / step) + 1;
        double[] cost = new double[heights];
        byte[][] came = new byte[stations][heights];
        for (int s = 0; s < stations; s++) {
            double[] next = new double[heights];
            for (int h = 0; h < heights; h++) {
                double best = s == 0 ? 0 : Double.POSITIVE_INFINITY;
                for (int d = -STEPS; s > 0 && d <= STEPS; d++) {
                    int from = h - d;
                    if (from >= 0 && from < heights) {
                        double c = cost[from] + Math.abs(d) * CLIMB * STATION / STEPS;
                        if (c < best) {
                            best = c;
                            came[s][h] = (byte) d;
                        }
                    }
                }
                next[h] = best + work(ground, floor, ceiling, s, base + h * step);
            }
            cost = next;
        }
        int h = 0;
        for (int i = 1; i < heights; i++) {
            if (cost[i] < cost[h]) {
                h = i;
            }
        }
        double[] chosen = new double[stations];
        for (int s = stations - 1; s >= 0; s--) {
            chosen[s] = base + h * step;
            h -= came[s][h];
        }
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            int s = Math.min(i / STATION, Math.max(0, stations - 2));
            double t = i / (double) STATION - s;
            out[i] = stations == 1 ? chosen[0] : chosen[s] + (chosen[s + 1] - chosen[s]) * t;
        }
        return out;
    }

    private static double work(double[] ground, double[] floor, double[] ceiling, int station, double y) {
        double sum = 0;
        for (int i = Math.max(0, station * STATION - STATION / 2); i < Math.min(ground.length, station * STATION + STATION / 2); i++) {
            double at = Math.clamp(y, Math.min(floor[i], ceiling[i]), ceiling[i]);
            sum += Math.clamp(ground[i] - at, -FILL, CUT) * (at > ground[i] ? -1 : 1) + Math.abs(at - y);
        }
        return sum;
    }

    /** The gentlest rise a sample that joins the fixed heights. */
    static double least(double[] fixed) {
        double out = 0;
        int last = -1;
        for (int i = 0; i < fixed.length; i++) {
            if (Double.isNaN(fixed[i])) {
                continue;
            }
            if (last != -1) {
                out = Math.max(out, Math.abs(fixed[i] - fixed[last]) / (i - last));
            }
            last = i;
        }
        return out;
    }

    /** Nothing fixed. */
    static double[] free(int n) {
        double[] out = new double[n];
        Arrays.fill(out, Double.NaN);
        return out;
    }
}

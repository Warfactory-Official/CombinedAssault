package com.wf.combinedassault.rail.geom;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Joins two track poses with one tangent circular curve and clothoid easements. */
public final class TrackFit {

    private static final double[] GL_X = TrackPath.GL_X;
    private static final double[] GL_W = TrackPath.GL_W;

    /** Radians; headings closer than this count as parallel or opposite. */
    private static final double PARALLEL = 1e-9;

    private TrackFit() {
    }

    /**
     * Joins two poses with straight, easement, arc, easement, straight using the largest arc
     * radius at least {@code minRadius} that fits. Pose grades are dy/ds ({@link TrackSample}
     * convention). Empty when no such curve exists.
     */
    public static Optional<TrackPath> join(double x1, double y1, double z1, double heading1, double grade1,
                                           double x2, double y2, double z2, double heading2, double grade2,
                                           double minRadius, double easementLength) {
        requireFinite("x1", x1);
        requireFinite("y1", y1);
        requireFinite("z1", z1);
        requireFinite("heading1", heading1);
        requireFinite("grade1", grade1);
        requireFinite("x2", x2);
        requireFinite("y2", y2);
        requireFinite("z2", z2);
        requireFinite("heading2", heading2);
        requireFinite("grade2", grade2);
        requireFinite("minRadius", minRadius);
        requireFinite("easementLength", easementLength);
        if (minRadius <= 0) {
            throw new IllegalArgumentException("minRadius must be > 0: " + minRadius);
        }
        if (easementLength < 0) {
            throw new IllegalArgumentException("easementLength must be >= 0: " + easementLength);
        }
        if (!(Math.abs(grade1) < 1)) {
            throw new IllegalArgumentException("grade1 must be in (-1, 1) dy/ds: " + grade1);
        }
        if (!(Math.abs(grade2) < 1)) {
            throw new IllegalArgumentException("grade2 must be in (-1, 1) dy/ds: " + grade2);
        }

        double t1x = Math.cos(heading1);
        double t1z = Math.sin(heading1);
        double dx = x2 - x1;
        double dz = z2 - z1;
        double delta = Math.IEEEremainder(heading2 - heading1, 2 * Math.PI);

        if (Math.abs(delta) <= PARALLEL) {
            double lateral = -dx * t1z + dz * t1x;
            if (Math.abs(lateral) > 1e-6) {
                return Optional.empty();
            }
            double along = dx * t1x + dz * t1z;
            if (along <= 0) {
                return Optional.empty();
            }
            List<PlanElement> plan = List.of(new Straight(along));
            return buildPath(x1, y1, z1, heading1, grade1, y2, grade2, plan);
        }

        if (Math.abs(Math.abs(delta) - Math.PI) <= PARALLEL) {
            return joinOpposite(x1, y1, z1, heading1, grade1, t1x, t1z, dx, dz,
                    y2, grade2, minRadius, easementLength);
        }

        return joinGeneral(x1, y1, z1, heading1, grade1, t1x, t1z, dx, dz, delta,
                y2, grade2, minRadius, easementLength);
    }

    private static Optional<TrackPath> joinGeneral(double x1, double y1, double z1, double heading1,
                                                   double grade1, double t1x, double t1z,
                                                   double dx, double dz, double delta,
                                                   double y2, double grade2,
                                                   double minRadius, double easementLength) {
        double t2x = Math.cos(heading1 + delta);
        double t2z = Math.sin(heading1 + delta);
        double cross = t1x * t2z - t1z * t2x;
        double a = (dx * t2z - dz * t2x) / cross;
        double c = (dx * t1z - dz * t1x) / cross;
        double tAvail = Math.min(a, -c);
        if (tAvail <= 0) {
            return Optional.empty();
        }
        double deltaAbs = Math.abs(delta);
        double sigma = Math.signum(delta);
        double le = easementLength;
        double rMin = Math.max(minRadius, le / deltaAbs);

        double tMin = tangentDistance(rMin, sigma, deltaAbs, le, delta);
        double tol = 1e-12 * Math.max(1.0, tAvail);
        if (tMin > tAvail + tol) {
            return Optional.empty();
        }
        double r = rMin;
        if (tMin < tAvail - tol) {
            double lo = rMin;
            double hi = rMin;
            double tHi = tMin;
            boolean bracketed = false;
            for (int it = 0; it < 200; it++) {
                hi *= 2;
                tHi = tangentDistance(hi, sigma, deltaAbs, le, delta);
                if (tHi >= tAvail) {
                    bracketed = true;
                    break;
                }
                lo = hi;
            }
            if (!bracketed) {
                return Optional.empty();
            }
            for (int it = 0; it < 100; it++) {
                double mid = 0.5 * (lo + hi);
                if (hi - lo <= 1e-13 * Math.max(1.0, hi)) {
                    break;
                }
                double tm = tangentDistance(mid, sigma, deltaAbs, le, delta);
                if (tm < tAvail) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            r = lo;
        }

        double k = sigma / r;
        double arcLen = deltaAbs * r - le;
        if (arcLen < 0) {
            arcLen = 0;
        }
        double tActual = tangentDistance(r, sigma, deltaAbs, le, delta);
        double s1 = a - tActual;
        double s2 = -c - tActual;
        if (s1 < 0) {
            s1 = 0;
        }
        if (s2 < 0) {
            s2 = 0;
        }
        List<PlanElement> plan = new ArrayList<>();
        if (s1 > 1e-9) {
            plan.add(new Straight(s1));
        }
        if (le > 0) {
            plan.add(new Easement(le, 0, k));
        }
        if (arcLen > 0) {
            plan.add(new Arc(arcLen, k));
        }
        if (le > 0) {
            plan.add(new Easement(le, k, 0));
        }
        if (s2 > 1e-9) {
            plan.add(new Straight(s2));
        }
        return buildPath(x1, y1, z1, heading1, grade1, y2, grade2, plan);
    }

    private static Optional<TrackPath> joinOpposite(double x1, double y1, double z1, double heading1,
                                                    double grade1, double t1x, double t1z,
                                                    double dx, double dz, double y2, double grade2,
                                                    double minRadius, double easementLength) {
        double dAlong = dx * t1x + dz * t1z;
        double dLeft = -dx * t1z + dz * t1x;
        double le = easementLength;
        double rMin = Math.max(minRadius, le / Math.PI);
        double[] signs = {1, -1};
        for (double sigma : signs) {
            double target = sigma * dLeft;
            if (target <= 1e-12) {
                continue;
            }
            double uMin = sigma * oppositeZ(sigma / rMin, rMin, le);
            if (uMin > target + 1e-12 * Math.max(1.0, target)) {
                continue;
            }
            double r = rMin;
            if (uMin < target - 1e-12 * Math.max(1.0, target)) {
                double lo = rMin;
                double hi = rMin;
                boolean bracketed = false;
                for (int it = 0; it < 200; it++) {
                    hi *= 2;
                    double u = sigma * oppositeZ(sigma / hi, hi, le);
                    if (u >= target) {
                        bracketed = true;
                        break;
                    }
                    lo = hi;
                }
                if (!bracketed) {
                    continue;
                }
                for (int it = 0; it < 100; it++) {
                    double mid = 0.5 * (lo + hi);
                    if (hi - lo <= 1e-13 * Math.max(1.0, hi)) {
                        break;
                    }
                    double u = sigma * oppositeZ(sigma / mid, mid, le);
                    if (u < target) {
                        lo = mid;
                    } else {
                        hi = mid;
                    }
                }
                r = 0.5 * (lo + hi);
            }
            double k = sigma / r;
            double arcLen = Math.PI * r - le;
            if (arcLen < 0) {
                arcLen = 0;
            }
            double xComp = composite(k, arcLen, le)[0];
            double sDiff = dAlong - xComp;
            double s1 = Math.max(0, sDiff);
            double s2 = Math.max(0, -sDiff);
            List<PlanElement> plan = new ArrayList<>();
            if (s1 > 1e-9) {
                plan.add(new Straight(s1));
            }
            if (le > 0) {
                plan.add(new Easement(le, 0, k));
            }
            if (arcLen > 0) {
                plan.add(new Arc(arcLen, k));
            }
            if (le > 0) {
                plan.add(new Easement(le, k, 0));
            }
            if (s2 > 1e-9) {
                plan.add(new Straight(s2));
            }
            return buildPath(x1, y1, z1, heading1, grade1, y2, grade2, plan);
        }
        return Optional.empty();
    }

    private static double oppositeZ(double k, double r, double le) {
        double arcLen = Math.PI * r - le;
        if (arcLen < 0) {
            arcLen = 0;
        }
        return composite(k, arcLen, le)[1];
    }

    private static Optional<TrackPath> buildPath(double x1, double y1, double z1, double heading1,
                                                 double grade1, double y2, double grade2,
                                                 List<PlanElement> plan) {
        if (plan.isEmpty()) {
            return Optional.empty();
        }
        double u = 0;
        for (int i = 0; i < plan.size(); i++) {
            u += plan.get(i).length();
        }
        double gA = grade1 / Math.sqrt(1 - grade1 * grade1);
        double gB = grade2 / Math.sqrt(1 - grade2 * grade2);
        double gm = 2 * (y2 - y1) / u - 0.5 * (gA + gB);
        List<TrackPath.GradePoint> profile = List.of(
                new TrackPath.GradePoint(0, gA),
                new TrackPath.GradePoint(0.5 * u, gm),
                new TrackPath.GradePoint(u, gB));
        return Optional.of(new TrackPath(x1, y1, z1, heading1, gA, plan, profile, List.of()));
    }

    private static double tangentDistance(double r, double sigma, double deltaAbs,
                                          double le, double delta) {
        double k = sigma / r;
        double arcLen = deltaAbs * r - le;
        if (arcLen < 0) {
            arcLen = 0;
        }
        double z = composite(k, arcLen, le)[1];
        return z / Math.sin(delta);
    }

    // Displacement of easement(0->k), arc(k), easement(k->0) in local frame (along t1, left).
    private static double[] composite(double k, double arcLen, double le) {
        double x = 0;
        double z = 0;
        double h = 0;
        if (le > 0) {
            double[] seg = integrateSegment(0, k / le, le);
            x += seg[0] * Math.cos(h) - seg[1] * Math.sin(h);
            z += seg[0] * Math.sin(h) + seg[1] * Math.cos(h);
            h += 0.5 * k * le;
        }
        if (arcLen > 0) {
            double[] seg = integrateSegment(k, 0, arcLen);
            x += seg[0] * Math.cos(h) - seg[1] * Math.sin(h);
            z += seg[0] * Math.sin(h) + seg[1] * Math.cos(h);
            h += k * arcLen;
        }
        if (le > 0) {
            double[] seg = integrateSegment(k, -k / le, le);
            x += seg[0] * Math.cos(h) - seg[1] * Math.sin(h);
            z += seg[0] * Math.sin(h) + seg[1] * Math.cos(h);
        }
        return new double[] {x, z};
    }

    // Local displacement starting on heading 0 with linear curvature k0 + slope*u.
    private static double[] integrateSegment(double k0, double slope, double len) {
        if (len <= 0) {
            return new double[] {0, 0};
        }
        if (slope == 0) {
            if (k0 == 0) {
                return new double[] {len, 0};
            }
            double h = k0 * len;
            return new double[] {Math.sin(h) / k0, (1 - Math.cos(h)) / k0};
        }
        double k1 = k0 + slope * len;
        double maxK = Math.max(Math.abs(k0), Math.abs(k1));
        long nPanels = (long) Math.ceil(maxK * len / (Math.PI / 16));
        if (nPanels < 1) {
            nPanels = 1;
        }
        int n = (int) nPanels;
        double width = len / n;
        double dx = 0;
        double dz = 0;
        for (int j = 0; j < n; j++) {
            double u0 = j * width;
            double hStart = k0 * u0 + 0.5 * slope * u0 * u0;
            double kStart = k0 + slope * u0;
            double mid = 0.5 * width;
            for (int g = 0; g < GL_X.length; g++) {
                double t = mid * (GL_X[g] + 1);
                double phase = hStart + kStart * t + 0.5 * slope * t * t;
                double wt = GL_W[g] * mid;
                dx += wt * Math.cos(phase);
                dz += wt * Math.sin(phase);
            }
        }
        return new double[] {dx, dz};
    }

    private static void requireFinite(String name, double v) {
        if (!Double.isFinite(v)) {
            throw new IllegalArgumentException(name + " must be finite: " + v);
        }
    }
}

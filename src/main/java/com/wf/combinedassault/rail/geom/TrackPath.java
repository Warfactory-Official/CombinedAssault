package com.wf.combinedassault.rail.geom;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;

/**
 * Track centreline from horizontal plan elements plus vertical and cant profiles.
 * Heading is measured from +X toward +Z. The constructor {@code grade} and {@link GradePoint}
 * grades are rise over run (dy per horizontal block); {@link TrackSample#grade} is dy/ds.
 * {@link CantPoint} positions use horizontal distance.
 */
public final class TrackPath implements TrackShape {

    /** Grade at a horizontal distance; linear between points, constant outside. */
    public record GradePoint(double at, double grade) {
        public GradePoint {
            if (!Double.isFinite(at)) {
                throw new IllegalArgumentException("at must be finite: " + at);
            }
            if (!Double.isFinite(grade)) {
                throw new IllegalArgumentException("grade must be finite: " + grade);
            }
        }
    }

    /** Cant at a horizontal distance; linear between points, constant outside. */
    public record CantPoint(double at, double cant) {
        public CantPoint {
            if (!Double.isFinite(at)) {
                throw new IllegalArgumentException("at must be finite: " + at);
            }
            if (!Double.isFinite(cant)) {
                throw new IllegalArgumentException("cant must be finite: " + cant);
            }
        }
    }

    /** Easements that stand in for one beside it. */
    private static final int EASED = 16;

    // 12-point Gauss-Legendre on [-1, 1], built deterministically by Newton iteration.
    static final double[] GL_X = new double[12];
    static final double[] GL_W = new double[12];

    static {
        int n = GL_X.length;
        for (int i = 0; i < n; i++) {
            double z = Math.cos(Math.PI * (i + 0.75) / (n + 0.5));
            double pp = 0;
            for (int it = 0; it < 100; it++) {
                double p1 = 1;
                double p2 = 0;
                for (int j = 1; j <= n; j++) {
                    double p3 = p2;
                    p2 = p1;
                    p1 = ((2 * j - 1) * z * p2 - (j - 1) * p3) / j;
                }
                pp = n * (z * p1 - p2) / (z * z - 1);
                double z1 = z;
                z = z1 - p1 / pp;
                if (Math.abs(z - z1) < 1e-16) {
                    break;
                }
            }
            GL_X[i] = z;
            GL_W[i] = 2 / ((1 - z * z) * pp * pp);
        }
    }

    private static final class Clothoid {
        final double k0;
        final double slope;
        final double width;
        final int count;
        final double[] px;
        final double[] pz;
        final double endX;
        final double endZ;

        Clothoid(double k0, double slope, double width, int count,
                 double[] px, double[] pz, double endX, double endZ) {
            this.k0 = k0;
            this.slope = slope;
            this.width = width;
            this.count = count;
            this.px = px;
            this.pz = pz;
            this.endX = endX;
            this.endZ = endZ;
        }
    }

    private final double y0;
    private final PlanElement[] plan;
    private final double[] elemU;
    private final double[] elemX;
    private final double[] elemZ;
    private final double[] elemH;
    private final Clothoid[] clothoids;

    private final double[] profU;
    private final double[] profG;
    private final double[] profSlope;
    private final double[] profS;
    private final double[] profY;

    private final double[] cantAt;
    private final double[] cantVal;
    private final GradePoint[] profilePts;
    private final CantPoint[] cantPts;
    private final double flatGrade;

    private final double totalU;
    private final double totalSpace;

    public TrackPath(double x, double y, double z, double heading, double grade,
                     List<PlanElement> plan, List<GradePoint> profile, List<CantPoint> cant) {
        requireFinite("x", x);
        requireFinite("y", y);
        requireFinite("z", z);
        requireFinite("heading", heading);
        requireFinite("grade", grade);
        if (plan == null || plan.isEmpty()) {
            throw new IllegalArgumentException("plan must not be empty: " + plan);
        }
        if (profile == null) {
            throw new IllegalArgumentException("profile must not be null");
        }
        if (cant == null) {
            throw new IllegalArgumentException("cant must not be null");
        }
        for (int i = 0; i < plan.size(); i++) {
            if (plan.get(i) == null) {
                throw new IllegalArgumentException("plan element " + i + " is null");
            }
        }
        checkProfileOrder(profile);
        checkCantOrder(cant);

        this.y0 = y;
        this.plan = plan.toArray(new PlanElement[0]);
        this.clothoids = new Clothoid[this.plan.length];
        this.elemU = new double[this.plan.length + 1];
        this.elemX = new double[this.plan.length];
        this.elemZ = new double[this.plan.length];
        this.elemH = new double[this.plan.length];

        double u = 0;
        double px = x;
        double pz = z;
        double ph = heading;
        for (int i = 0; i < this.plan.length; i++) {
            PlanElement e = this.plan[i];
            elemU[i] = u;
            elemX[i] = px;
            elemZ[i] = pz;
            elemH[i] = ph;
            double len = e.length();
            if (e instanceof Straight) {
                px += len * Math.cos(ph);
                pz += len * Math.sin(ph);
            } else if (e instanceof Arc a) {
                double k = a.curvature();
                double hEnd = ph + k * len;
                px += (Math.sin(hEnd) - Math.sin(ph)) / k;
                pz -= (Math.cos(hEnd) - Math.cos(ph)) / k;
                ph = hEnd;
            } else {
                Easement es = (Easement) e;
                double k0 = es.from();
                double k1 = es.to();
                double slope = (k1 - k0) / len;
                double maxK = Math.max(Math.abs(k0), Math.abs(k1));
                // 12-point GL on quadratic phase, heading span <= pi/16 per panel: error < 1e-12 blocks.
                long nPanels = (long) Math.ceil(maxK * len / (Math.PI / 16));
                if (nPanels < 1) {
                    nPanels = 1;
                }
                if (nPanels > Integer.MAX_VALUE - 8) {
                    throw new IllegalArgumentException("easement needs too many panels: " + len);
                }
                int n = (int) nPanels;
                double width = len / n;
                double[] cpx = new double[n];
                double[] cpz = new double[n];
                double accX = 0;
                double accZ = 0;
                for (int j = 0; j < n; j++) {
                    cpx[j] = accX;
                    cpz[j] = accZ;
                    double u0 = j * width;
                    double hStart = k0 * u0 + 0.5 * slope * u0 * u0;
                    double kStart = k0 + slope * u0;
                    double mid = 0.5 * width;
                    double dx = 0;
                    double dz = 0;
                    for (int g = 0; g < GL_X.length; g++) {
                        double t = mid * (GL_X[g] + 1);
                        double phase = hStart + kStart * t + 0.5 * slope * t * t;
                        double wt = GL_W[g] * mid;
                        dx += wt * Math.cos(phase);
                        dz += wt * Math.sin(phase);
                    }
                    accX += dx;
                    accZ += dz;
                }
                this.clothoids[i] = new Clothoid(k0, slope, width, n, cpx, cpz, accX, accZ);
                double cosH = Math.cos(ph);
                double sinH = Math.sin(ph);
                px += accX * cosH - accZ * sinH;
                pz += accX * sinH + accZ * cosH;
                ph += 0.5 * (k0 + k1) * len;
            }
            u += len;
        }
        elemU[this.plan.length] = u;
        this.totalU = u;

        // Build profile knots over [0, totalU].
        if (profile.isEmpty()) {
            flatGrade = grade;
            profU = new double[] {0, totalU};
            profG = new double[] {grade, grade};
        } else {
            flatGrade = 0;
            double gh0 = profileGradeAt(profile, 0.0);
            if (Math.abs(gh0 - grade) > 1e-12) {
                throw new IllegalArgumentException(
                        "grade disagrees with profile at 0: " + grade + " vs " + gh0);
            }
            int count = 2;
            for (int i = 0; i < profile.size(); i++) {
                double at = profile.get(i).at();
                if (at > 0 && at < totalU) {
                    count++;
                }
            }
            double[] ku = new double[count];
            double[] kg = new double[count];
            int idx = 0;
            ku[idx] = 0;
            kg[idx++] = profileGradeAt(profile, 0.0);
            for (int i = 0; i < profile.size(); i++) {
                double at = profile.get(i).at();
                if (at > 0 && at < totalU) {
                    ku[idx] = at;
                    kg[idx++] = profile.get(i).grade();
                }
            }
            ku[idx] = totalU;
            kg[idx] = profileGradeAt(profile, totalU);
            profU = ku;
            profG = kg;
        }
        profSlope = new double[profU.length - 1];
        profS = new double[profU.length];
        profY = new double[profU.length];
        for (int i = 0; i + 1 < profU.length; i++) {
            double du = profU[i + 1] - profU[i];
            profSlope[i] = (profG[i + 1] - profG[i]) / du;
            profS[i + 1] = profS[i] + spaceIntegral(profG[i], profG[i + 1], du);
            profY[i + 1] = profY[i] + 0.5 * (profG[i] + profG[i + 1]) * du;
        }
        totalSpace = profS[profS.length - 1];

        cantAt = new double[cant.size()];
        cantVal = new double[cant.size()];
        for (int i = 0; i < cant.size(); i++) {
            cantAt[i] = cant.get(i).at();
            cantVal[i] = cant.get(i).cant();
        }
        profilePts = profile.toArray(new GradePoint[0]);
        cantPts = cant.toArray(new CantPoint[0]);
    }

    @Override
    public double length() {
        return totalSpace;
    }

    /** Same ground, chainage measured from the opposite end with reversed orientation. */
    public TrackPath reversed() {
        TrackSample end = new TrackSample();
        sample(totalSpace, end);
        List<PlanElement> revPlan = new ArrayList<>(plan.length);
        for (int i = plan.length - 1; i >= 0; i--) {
            PlanElement e = plan[i];
            if (e instanceof Straight st) {
                revPlan.add(new Straight(st.length()));
            } else if (e instanceof Arc a) {
                revPlan.add(new Arc(a.length(), -a.curvature()));
            } else {
                Easement es = (Easement) e;
                revPlan.add(new Easement(es.length(), -es.to(), -es.from()));
            }
        }
        List<GradePoint> revProfile = new ArrayList<>(profilePts.length);
        for (int i = profilePts.length - 1; i >= 0; i--) {
            revProfile.add(new GradePoint(totalU - profilePts[i].at(), -profilePts[i].grade()));
        }
        List<CantPoint> revCant = new ArrayList<>(cantPts.length);
        for (int i = cantPts.length - 1; i >= 0; i--) {
            revCant.add(new CantPoint(totalU - cantPts[i].at(), -cantPts[i].cant()));
        }
        double revGrade = revProfile.isEmpty() ? -flatGrade : profileGradeAt(revProfile, 0.0);
        return new TrackPath(end.x, end.y, end.z,
                Math.IEEEremainder(end.heading + Math.PI, 2 * Math.PI),
                revGrade, revPlan, revProfile, revCant);
    }

    /** The track {@code aside} m to the right, as high as this one beside every point of it; empty where that would fold over itself. */
    public Optional<TrackPath> parallel(double aside) {
        List<PlanElement> out = new ArrayList<>();
        List<GradePoint> grades = new ArrayList<>();
        double at = 0;
        for (int i = 0; i < plan.length; i++) {
            double len = plan[i].length();
            double from = plan[i] instanceof Easement e ? e.from() : plan[i] instanceof Arc a ? a.curvature() : 0;
            double to = plan[i] instanceof Easement e ? e.to() : from;
            double[] cuts = cuts(elemU[i], elemU[i] + len, from == to ? 1 : EASED);
            for (int c = 1; c < cuts.length; c++) {
                double du = cuts[c] - cuts[c - 1];
                double k0 = from + (to - from) * (cuts[c - 1] - elemU[i]) / len;
                double k1 = from + (to - from) * (cuts[c] - elemU[i]) / len;
                double f0 = 1 - aside * k0;
                double f1 = 1 - aside * k1;
                if (!(f0 > 0.01 && f1 > 0.01)) {
                    return Optional.empty();
                }
                double run = du;
                if (k0 != k1) {
                    run = du * (f0 + f1) / 2;
                    // Turns by exactly as much as this one.
                    double turn = du * (k0 + k1) / (run * (k0 / f0 + k1 / f1));
                    out.add(new Easement(run, turn * k0 / f0, turn * k1 / f1));
                } else if (k0 != 0) {
                    run = du * f0;
                    out.add(new Arc(run, k0 / f0));
                } else {
                    out.add(new Straight(run));
                }
                double grade = gradeAt(cuts[c - 1]) / f0;
                if (grades.isEmpty()) {
                    grades.add(new GradePoint(at, grade));
                } else if (Math.abs(grades.getLast().grade() - grade) > 1e-12) {
                    grades.add(new GradePoint(at + 1e-6, grade));
                }
                at += run;
                grades.add(new GradePoint(at, gradeAt(cuts[c]) / f1));
            }
        }
        double x = elemX[0] - Math.sin(elemH[0]) * aside;
        double z = elemZ[0] + Math.cos(elemH[0]) * aside;
        return Optional.of(new TrackPath(x, y0, z, elemH[0], grades.getFirst().grade(), out, grades, List.of()));
    }

    /** {@code from}, {@code to}, what parts them evenly and the bends of the profile between. */
    private double[] cuts(double from, double to, int parts) {
        return DoubleStream.concat(IntStream.rangeClosed(0, parts).mapToDouble(i -> i == parts ? to : from + (to - from) * i / parts),
                Arrays.stream(profU).filter(u -> u > from + 1e-3 && u < to - 1e-3)).sorted().toArray();
    }

    private double gradeAt(double u) {
        int segment = profileSegment(u);
        return profG[segment] + profSlope[segment] * (u - profU[segment]);
    }

    /** The parts before and after {@code chainage}, same ground and direction. */
    public TrackPath[] split(double chainage) {
        if (!(chainage > 0 && chainage < totalSpace)) {
            throw new IllegalArgumentException("chainage: " + chainage);
        }
        double cut = uAtSpace(chainage);
        List<PlanElement> before = new ArrayList<>();
        List<PlanElement> after = new ArrayList<>();
        for (int i = 0; i < plan.length; i++) {
            double len = plan[i].length();
            double in = cut - elemU[i];
            if (in >= len - 1e-9) {
                before.add(plan[i]);
            } else if (in <= 1e-9) {
                after.add(plan[i]);
            } else if (plan[i] instanceof Easement e) {
                double k = e.from() + (e.to() - e.from()) * in / len;
                before.add(new Easement(in, e.from(), k));
                after.add(new Easement(len - in, k, e.to()));
            } else if (plan[i] instanceof Arc a) {
                before.add(new Arc(in, a.curvature()));
                after.add(new Arc(len - in, a.curvature()));
            } else {
                before.add(new Straight(in));
                after.add(new Straight(len - in));
            }
        }
        int segment = profileSegment(cut);
        double grade = profG[segment] + profSlope[segment] * (cut - profU[segment]);
        List<GradePoint> gradesBefore = new ArrayList<>();
        List<GradePoint> gradesAfter = new ArrayList<>(List.of(new GradePoint(0, grade)));
        for (GradePoint p : profilePts) {
            if (p.at() < cut - 1e-9) {
                gradesBefore.add(p);
            } else if (p.at() > cut + 1e-9) {
                gradesAfter.add(new GradePoint(p.at() - cut, p.grade()));
            }
        }
        gradesBefore.add(new GradePoint(cut, grade));
        List<CantPoint> cantsBefore = new ArrayList<>();
        List<CantPoint> cantsAfter = new ArrayList<>(List.of(new CantPoint(0, cantAt(cut))));
        for (CantPoint p : cantPts) {
            if (p.at() < cut - 1e-9) {
                cantsBefore.add(p);
            } else if (p.at() > cut + 1e-9) {
                cantsAfter.add(new CantPoint(p.at() - cut, p.cant()));
            }
        }
        cantsBefore.add(new CantPoint(cut, cantAt(cut)));
        TrackSample at = new TrackSample();
        sample(chainage, at);
        return new TrackPath[] {
                new TrackPath(elemX[0], y0, elemZ[0], elemH[0], profileGradeAt(gradesBefore, 0), before, gradesBefore, cantsBefore),
                new TrackPath(at.x, at.y, at.z, at.heading, grade, after, gradesAfter, cantsAfter)};
    }

    public byte[] toBytes() {
        ByteBuffer buf = ByteBuffer.allocate(52 + 25 * plan.length + 16 * (profilePts.length + cantPts.length));
        buf.putDouble(elemX[0]).putDouble(y0).putDouble(elemZ[0]).putDouble(elemH[0]).putDouble(profG[0]);
        buf.putInt(plan.length);
        for (PlanElement e : plan) {
            if (e instanceof Easement es) {
                buf.put((byte) 2).putDouble(es.length()).putDouble(es.from()).putDouble(es.to());
            } else if (e instanceof Arc a) {
                buf.put((byte) 1).putDouble(a.length()).putDouble(a.curvature());
            } else {
                buf.put((byte) 0).putDouble(e.length());
            }
        }
        buf.putInt(profilePts.length);
        for (GradePoint p : profilePts) {
            buf.putDouble(p.at()).putDouble(p.grade());
        }
        buf.putInt(cantPts.length);
        for (CantPoint p : cantPts) {
            buf.putDouble(p.at()).putDouble(p.cant());
        }
        return Arrays.copyOf(buf.array(), buf.position());
    }

    public static TrackPath fromBytes(byte[] data) {
        ByteBuffer buf = ByteBuffer.wrap(data);
        double x = buf.getDouble();
        double y = buf.getDouble();
        double z = buf.getDouble();
        double heading = buf.getDouble();
        double grade = buf.getDouble();
        List<PlanElement> plan = new ArrayList<>();
        for (int n = buf.getInt(); n > 0; n--) {
            byte kind = buf.get();
            plan.add(switch (kind) {
                case 0 -> new Straight(buf.getDouble());
                case 1 -> new Arc(buf.getDouble(), buf.getDouble());
                case 2 -> new Easement(buf.getDouble(), buf.getDouble(), buf.getDouble());
                default -> throw new IllegalArgumentException("plan element: " + kind);
            });
        }
        List<GradePoint> profile = new ArrayList<>();
        for (int n = buf.getInt(); n > 0; n--) {
            profile.add(new GradePoint(buf.getDouble(), buf.getDouble()));
        }
        List<CantPoint> cant = new ArrayList<>();
        for (int n = buf.getInt(); n > 0; n--) {
            cant.add(new CantPoint(buf.getDouble(), buf.getDouble()));
        }
        return new TrackPath(x, y, z, heading, grade, plan, profile, cant);
    }

    @Override
    public void sample(double chainage, TrackSample out) {
        double s;
        if (chainage <= 0) {
            s = 0;
        } else if (chainage >= totalSpace) {
            s = totalSpace;
        } else {
            s = chainage;
        }
        double u = uAtSpace(s);
        int idx = elementAt(u);
        double ul = u - elemU[idx];
        double len = plan[idx].length();
        if (ul < 0) {
            ul = 0;
        } else if (ul > len) {
            ul = len;
        }
        PlanElement e = plan[idx];
        double ex = elemX[idx];
        double ez = elemZ[idx];
        double eh = elemH[idx];
        double h;
        double x;
        double z;
        double kH;
        if (e instanceof Straight) {
            h = eh;
            x = ex + ul * Math.cos(eh);
            z = ez + ul * Math.sin(eh);
            kH = 0;
        } else if (e instanceof Arc a) {
            double k = a.curvature();
            h = eh + k * ul;
            x = ex + (Math.sin(h) - Math.sin(eh)) / k;
            z = ez - (Math.cos(h) - Math.cos(eh)) / k;
            kH = k;
        } else {
            Easement es = (Easement) e;
            Clothoid c = clothoids[idx];
            double k0 = c.k0;
            double slope = c.slope;
            h = eh + k0 * ul + 0.5 * slope * ul * ul;
            kH = k0 + slope * ul;
            double localX;
            double localZ;
            if (ul <= 0) {
                localX = 0;
                localZ = 0;
            } else if (ul >= len) {
                localX = c.endX;
                localZ = c.endZ;
            } else {
                int j = (int) (ul / c.width);
                if (j >= c.count) {
                    j = c.count - 1;
                }
                double u0 = j * c.width;
                double hStart = k0 * u0 + 0.5 * slope * u0 * u0;
                double kStart = k0 + slope * u0;
                double du = ul - u0;
                double mid = 0.5 * du;
                double dx = 0;
                double dz = 0;
                for (int g = 0; g < GL_X.length; g++) {
                    double t = mid * (GL_X[g] + 1);
                    double phase = hStart + kStart * t + 0.5 * slope * t * t;
                    double wt = GL_W[g] * mid;
                    dx += wt * Math.cos(phase);
                    dz += wt * Math.sin(phase);
                }
                localX = c.px[j] + dx;
                localZ = c.pz[j] + dz;
            }
            double cosH = Math.cos(eh);
            double sinH = Math.sin(eh);
            x = ex + localX * cosH - localZ * sinH;
            z = ez + localX * sinH + localZ * cosH;
        }

        int si = profileSegment(u);
        double g0 = profG[si];
        double gH = g0 + profSlope[si] * (u - profU[si]);
        double y = y0 + profY[si] + 0.5 * (g0 + gH) * (u - profU[si]);
        double rate = Math.sqrt(1 + gH * gH);

        out.x = x;
        out.y = y;
        out.z = z;
        out.heading = h;
        out.grade = gH / rate;
        out.curvature = kH / rate;
        out.cant = cantAt(u);
    }

    private int elementAt(double u) {
        int lo = 0;
        int hi = plan.length - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (elemU[mid] <= u) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo;
    }

    private int profileSegment(double u) {
        int lo = 0;
        int hi = profU.length - 2;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (profU[mid] <= u) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo;
    }

    private double uAtSpace(double s) {
        if (s <= 0) {
            return 0;
        }
        if (s >= totalSpace) {
            return totalU;
        }
        int lo = 0;
        int hi = profU.length - 2;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (profS[mid] <= s) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        int i = lo;
        double target = s - profS[i];
        double duMax = profU[i + 1] - profU[i];
        double segLen = profS[i + 1] - profS[i];
        double ul = duMax * (target / segLen);
        if (ul < 0) {
            ul = 0;
        } else if (ul > duMax) {
            ul = duMax;
        }
        double ga = profG[i];
        double slope = profSlope[i];
        for (int it = 0; it < 12; it++) {
            double g = ga + slope * ul;
            double calc = spaceIntegral(ga, g, ul);
            double err = calc - target;
            if (Math.abs(err) < 1e-13) {
                break;
            }
            double deriv = Math.sqrt(1 + g * g);
            ul -= err / deriv;
            if (ul < 0) {
                ul = 0;
            } else if (ul > duMax) {
                ul = duMax;
            }
        }
        return profU[i] + ul;
    }

    private double cantAt(double u) {
        int n = cantAt.length;
        if (n == 0) {
            return 0;
        }
        if (u <= cantAt[0]) {
            return cantVal[0];
        }
        if (u >= cantAt[n - 1]) {
            return cantVal[n - 1];
        }
        int lo = 0;
        int hi = n - 1;
        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (cantAt[mid] <= u) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        double t = (u - cantAt[lo]) / (cantAt[hi] - cantAt[lo]);
        return cantVal[lo] + t * (cantVal[hi] - cantVal[lo]);
    }

    // Integral of sqrt(1 + g(u)^2) du for linear g from ga to gb over du.
    private static double spaceIntegral(double ga, double gb, double du) {
        if (du <= 0) {
            return 0;
        }
        double d = gb - ga;
        if (d == 0) {
            return du * Math.sqrt(1 + ga * ga);
        }
        if (Math.abs(d) < 1e-5) {
            double mid = 0.5 * du;
            double acc = 0;
            for (int g = 0; g < GL_X.length; g++) {
                double t = mid * (GL_X[g] + 1);
                double v = ga + d * (t / du);
                acc += GL_W[g] * Math.sqrt(1 + v * v);
            }
            return mid * acc;
        }
        double ia = antideriv(ga);
        double ib = antideriv(gb);
        return du * (ib - ia) / d;
    }

    private static double antideriv(double g) {
        return 0.5 * (g * Math.sqrt(1 + g * g) + asinh(g));
    }

    private static double asinh(double x) {
        if (x >= 0) {
            return Math.log(x + Math.sqrt(1 + x * x));
        }
        return -Math.log(-x + Math.sqrt(1 + x * x));
    }

    private static double profileGradeAt(List<GradePoint> profile, double u) {
        int n = profile.size();
        if (u <= profile.get(0).at()) {
            return profile.get(0).grade();
        }
        if (u >= profile.get(n - 1).at()) {
            return profile.get(n - 1).grade();
        }
        int lo = 0;
        int hi = n - 1;
        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (profile.get(mid).at() <= u) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        GradePoint a = profile.get(lo);
        GradePoint b = profile.get(hi);
        if (u == a.at()) {
            return a.grade();
        }
        double t = (u - a.at()) / (b.at() - a.at());
        return a.grade() + t * (b.grade() - a.grade());
    }

    private static void checkProfileOrder(List<GradePoint> profile) {
        for (int i = 0; i < profile.size(); i++) {
            if (profile.get(i) == null) {
                throw new IllegalArgumentException("profile point " + i + " is null");
            }
            if (i > 0 && profile.get(i).at() <= profile.get(i - 1).at()) {
                throw new IllegalArgumentException(
                        "profile at must be strictly increasing: " + profile.get(i).at());
            }
        }
    }

    private static void checkCantOrder(List<CantPoint> cant) {
        for (int i = 0; i < cant.size(); i++) {
            if (cant.get(i) == null) {
                throw new IllegalArgumentException("cant point " + i + " is null");
            }
            if (i > 0 && cant.get(i).at() <= cant.get(i - 1).at()) {
                throw new IllegalArgumentException(
                        "cant at must be strictly increasing: " + cant.get(i).at());
            }
        }
    }

    private static void requireFinite(String name, double v) {
        if (!Double.isFinite(v)) {
            throw new IllegalArgumentException(name + " must be finite: " + v);
        }
    }
}

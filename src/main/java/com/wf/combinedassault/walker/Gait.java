package com.wf.combinedassault.walker;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Foothold planner of a legged vehicle: planted feet stay fixed in the world, the neediest step group swings. State is a
 * function of the {@link #tick} inputs alone.
 */
public final class Gait {
    private static final double MIN_STEP = 0.25;
    private static final double SEARCH = 1.0;
    private static final double SEARCH_PITCH = 0.25;
    private static final double LEVEL = 0.15;
    private static final double UNEVEN_COST = 0.5;
    private static final double RETARGET = 0.25;
    private static final double EPSILON = 1.0e-6;
    private static final int RETRY_TICKS = 5;
    /** Trail limit of a leg held short of its aim, share of the stride. */
    private static final double SHORT_TRAIL = 0.25;
    private static final double BRAKE = 0.6;
    /** Mean rise lost to whole-block treads. */
    private static final double TREAD = 0.5;
    /** Landing this far off the aim = out of ground, not just the nearer tread. */
    private static final double SHORT = 1;
    private static final double SPEED_UP = 0.08, SLOW_DOWN = 0.3;
    private static final double LIFT = 0.3;
    private static final double LIFT_GAIN = 0.5;
    private static final double TILT = 0.04;
    private static final double MIN_BASE = 0.5;
    private static final double BRACE = 0.6;
    private static final double LEVEL_GRADE = 0.05;
    /** Vigour of a walk on level ground. */
    private static final double STROLL = 0.35;
    /** Look-ahead from the body, blocks: front homes .. a stride past them. */
    private static final double NEAR = 2, FAR = 5;
    /** Lift owed before the body waits for it. */
    private static final double LAG = 0.7;
    private static final double[][] OFFSETS = offsets();

    private final GaitSpec spec;
    private final int legs;
    private final Foot[] feet;
    private final double[] aimX, aimZ;
    private final int[] retry;
    private final boolean[] tried;
    private final boolean[] held;
    private final boolean[] lost;
    private int standingLegs;
    private boolean trotting;
    private int swinging = -1;
    private double stepTicks;

    private double bodyX, bodyZ, yaw;
    private double homeX, homeZ;
    private double standing, forwardSlope, leftSlope;
    private double lag;
    private double allowed = 1;
    private double grade;
    private double raised;
    private double vigour = 1;
    private double shoveX, shoveZ, capture;
    private double leanX, leanZ;
    private double foundX, foundY, foundZ, foundApex;
    private Footing foundOn = Footing.GROUND;

    public Gait(GaitSpec spec) {
        this.spec = spec;
        legs = spec.legs();
        feet = new Foot[legs];
        for (int i = 0; i < legs; i++) {
            feet[i] = new Foot();
        }
        aimX = new double[legs];
        aimZ = new double[legs];
        retry = new int[legs];
        tried = new boolean[legs];
        held = new boolean[legs];
        lost = new boolean[legs];
        standingLegs = legs;
    }

    /** The leg carries nothing and never steps again; its neighbours stand in towards its corner. */
    void lose(int leg, boolean gone) {
        if (lost[leg] == gone) {
            return;
        }
        lost[leg] = gone;
        standingLegs += gone ? -1 : 1;
        feet[leg].hang();
        if (swinging >= 0) {
            boolean swings = false;
            for (int i = 0; i < legs; i++) {
                swings |= feet[i].progress < 1;
            }
            swinging = swings ? swinging : -1;
        }
    }

    /** What the next tick starts from. */
    void write(FriendlyByteBuf buf) {
        for (double v : new double[]{bodyX, bodyZ, yaw, standing,
                forwardSlope, leftSlope, lag, allowed, grade, stepTicks, raised, vigour, leanX, leanZ}) {
            buf.writeDouble(v);
        }
        buf.writeBoolean(trotting);
        buf.writeByte(swinging);
        for (int i = 0; i < legs; i++) {
            feet[i].write(buf);
            buf.writeDouble(aimX[i]);
            buf.writeDouble(aimZ[i]);
            buf.writeByte(retry[i]);
            buf.writeByte((tried[i] ? 1 : 0) | (held[i] ? 2 : 0) | (lost[i] ? 4 : 0));
        }
    }

    void read(FriendlyByteBuf buf, IntFunction<Footing> footings) {
        bodyX = buf.readDouble();
        bodyZ = buf.readDouble();
        yaw = buf.readDouble();
        standing = buf.readDouble();
        forwardSlope = buf.readDouble();
        leftSlope = buf.readDouble();
        lag = buf.readDouble();
        allowed = buf.readDouble();
        grade = buf.readDouble();
        stepTicks = buf.readDouble();
        raised = buf.readDouble();
        vigour = buf.readDouble();
        leanX = buf.readDouble();
        leanZ = buf.readDouble();
        trotting = buf.readBoolean();
        swinging = buf.readByte();
        standingLegs = legs;
        for (int i = 0; i < legs; i++) {
            feet[i].read(buf, footings);
            aimX[i] = buf.readDouble();
            aimZ[i] = buf.readDouble();
            retry[i] = buf.readByte();
            int flags = buf.readByte();
            tried[i] = (flags & 1) != 0;
            held[i] = (flags & 2) != 0;
            lost[i] = (flags & 4) != 0;
            standingLegs -= lost[i] ? 1 : 0;
        }
    }

    /** Dead legs: feet in the air come down, none lifts. */
    void settle() {
        swinging = -1;
        for (Foot foot : feet) {
            foot.advance();
        }
    }

    public int legs() {
        return legs;
    }

    int standingLegs() {
        return standingLegs;
    }

    /** Weight moves over the remaining feet: the empty corner's share of a home coordinate. */
    private double braced(double[] homes, int leg) {
        double home = homes[leg];
        for (int i = 0; i < legs; i++) {
            if (lost[i] && !lost[leg] && homes[i] * home < 0 && other(homes)[i] * other(homes)[leg] > 0) {
                home *= 1 - BRACE;
            }
        }
        return home;
    }

    private double[] other(double[] homes) {
        return homes == spec.homeX() ? spec.homeZ() : spec.homeX();
    }

    private int groups(boolean trot) {
        return trot && standingLegs == legs ? GaitSpec.groups(spec.trot()) : GaitSpec.groups(spec.walk()) - legs + standingLegs;
    }

    /** Stands every foot at its home, on the ground nearest {@code groundY}. */
    public void place(double bodyX, double groundY, double bodyZ, double yaw, Terrain tops) {
        at(bodyX, bodyZ, yaw);
        swinging = -1;
        trotting = false;
        for (int i = 0; i < legs; i++) {
            home(i, bodyX, bodyZ, yaw);
            double ground = ground(homeX, homeZ, groundY, spec.extent() + spec.climb(), tops);
            feet[i].stand(Double.isNaN(ground) ? Footing.GROUND : tops.footing(homeX, ground, homeZ), homeX, Double.isNaN(ground) ? groundY : ground, homeZ, lost[i] || Double.isNaN(ground));
            retry[i] = 0;
            held[i] = false;
        }
        forwardSlope = slope(spec.homeZ());
        leftSlope = slope(spec.homeX());
        standing = height() - forwardSlope * mean(spec.homeZ()) - leftSlope * mean(spec.homeX());
        lag = 0;
        allowed = 1;
        grade = 0;
    }

    /**
     * One tick, after the body moved. The motion is the one asked for, before {@link #allowed}: planned from the
     * slowed motion, a held mech aims under itself and never frees its feet.
     *
     * @param yaw     entity yaw, degrees
     * @param yawRate degrees/tick
     * @param pace speed being accelerated to: sets gait and tempo, else the first long steps are outrun
     */
    public void tick(double bodyX, double bodyZ, double yaw, double vx, double vz, double yawRate, double pace,
                     Terrain tops) {
        at(bodyX, bodyZ, yaw);
        double speed = Math.max(pace, Math.hypot(shoveX, shoveZ));
        for (int i = 0; i < legs; i++) {
            retry[i] = Math.max(0, retry[i] - 1);
            if (feet[i].progress >= 1 && !feet[i].hanging && !supported(feet[i], tops)) {
                feet[i].hang();
                retry[i] = 0;
            }
            home(i, bodyX, bodyZ, yaw);
            speed = Math.max(speed, Math.hypot(homeVx(vx, bodyZ, yawRate), homeVz(vz, bodyX, yawRate)));
        }
        boolean trot = speed > spec.trotSpeed() && standingLegs == legs;
        int groups = groups(trot);
        double steepest = Math.max(Math.hypot(forwardSlope, leftSlope), ahead(vx, vz, tops));
        grade += Math.clamp(steepest - grade, -TILT, 2 * TILT);
        double stride = vigour * Math.min(spec.stride(), (spec.climb() - TREAD) / Math.max(grade, EPSILON));
        double slowed = Math.min(1, stride / Math.max(EPSILON, speed * groups * spec.minTicks()));
        speed *= slowed;
        vx *= slowed;
        vz *= slowed;
        yawRate *= slowed;
        if (swinging >= 0) {
            swing(bodyX, bodyZ, yaw, vx, vz, yawRate, tops);
        }
        pose(tops);
        if (swinging < 0) {
            trotting = trot;
            stepTicks = speed * groups * spec.maxTicks() <= stride ? spec.maxTicks()
                    : Math.max(spec.minTicks(), stride / (speed * groups));
            lift(groups, bodyX, bodyZ, yaw, vx, vz, yawRate, tops);
        }
        allowed += Math.clamp(slowed * limit(bodyX, bodyZ, yaw, vx, vz, yawRate) - allowed, -SLOW_DOWN, SPEED_UP);
    }

    /** Feet along with the hulls they stand on, the body's height with them. */
    void follow() {
        double was = height();
        for (Foot foot : feet) {
            foot.follow();
        }
        standing += height() - was;
    }

    /** Fraction (0..1) of the wanted motion the feet allow, eased: a mech stops at a missing foothold, no jolt. */
    public double allowed() {
        return allowed;
    }

    /** Falls to 0 as a foot that found no foothold trails its home. */
    private double limit(double bodyX, double bodyZ, double yaw, double vx, double vz, double yawRate) {
        double free = Math.clamp(1 - (lag - LAG) / LAG, 0, 1);
        for (int i = 0; i < legs; i++) {
            if (lost[i] || airborne(i)) {
                continue;
            }
            home(i, bodyX, bodyZ, yaw);
            double hx = homeVx(vx, bodyZ, yawRate), hz = homeVz(vz, bodyX, yawRate);
            double speed = Math.hypot(hx, hz);
            if (speed < EPSILON) {
                continue;
            }
            double trail = ((homeX - feet[i].x) * hx + (homeZ - feet[i].z) * hz) / speed;
            double limit = held[i] ? SHORT_TRAIL * spec.stride() : spec.extent();
            free = Math.min(free, Math.clamp((limit - trail) / BRAKE, 0, 1));
        }
        return free;
    }

    private void at(double bodyX, double bodyZ, double yaw) {
        this.bodyX = bodyX;
        this.bodyZ = bodyZ;
        this.yaw = yaw;
    }

    /** Plane through the smoothed ground under the homes: the feet's own plane jumps with every footfall. */
    private void pose(Terrain tops) {
        double mean = 0, forward = 0, left = 0, forwards = 0, lefts = 0;
        double mz = mean(spec.homeZ()), mx = mean(spec.homeX());
        for (int i = 0; i < legs; i++) {
            home(i, bodyX, bodyZ, yaw);
            double h = smoothed(homeX, homeZ, base(i), tops), dz = spec.homeZ()[i] - mz, dx = spec.homeX()[i] - mx;
            mean += h / legs;
            forward += dz * h;
            left += dx * h;
            forwards += dz * dz;
            lefts += dx * dx;
        }
        forward = forwards < EPSILON ? 0 : forward / forwards;
        left = lefts < EPSILON ? 0 : left / lefts;
        forwardSlope += Math.clamp(forward - forwardSlope, -TILT, TILT);
        leftSlope += Math.clamp(left - leftSlope, -TILT, TILT);
        lag = mean - forwardSlope * mz - leftSlope * mx - standing;
        standing += Math.clamp(lag * LIFT_GAIN, -LIFT, LIFT);
    }

    /** Mean ground over a 2-block square: exactly linear along stairs. No ground within a climb of {@code ref} => ref. */
    private double smoothed(double px, double pz, double ref, Terrain tops) {
        double sum = 0;
        for (int cx = Mth.floor(px - 1); cx < px + 1; cx++) {
            double wx = Math.min(cx + 1, px + 1) - Math.max(cx, px - 1);
            for (int cz = Mth.floor(pz - 1); cz < pz + 1; cz++) {
                double wz = Math.min(cz + 1, pz + 1) - Math.max(cz, pz - 1);
                double top = ground(cx + 0.5, cz + 0.5, ref, spec.climb() + 1, tops);
                sum += wx * wz * (Double.isNaN(top) ? ref : top);
            }
        }
        return sum / 4;
    }

    /** Vigour the way ahead takes: a slope, a tread or a foot without a foothold wants the whole leg. */
    double demand() {
        if (grade > LEVEL_GRADE) {
            return 1;
        }
        for (int i = 0; i < legs; i++) {
            if (!lost[i] && (held[i] || feet[i].hanging)) {
                return 1;
            }
        }
        return STROLL;
    }

    private double climb() {
        return spec.climb() * vigour;
    }

    /**
     * @param raised body height off its standing one
     * @param vigour share of stride and climb the legs have at that height; 0 cannot walk
     */
    public void posture(double raised, double vigour) {
        this.raised = raised;
        this.vigour = vigour;
    }

    /**
     * Shoved body: feet land where it comes to rest (capture point), in quick steps.
     *
     * @param capture ticks of travel at the shove speed until it stands over its feet
     * @param leanX   rise of the body per block along world x
     */
    void shoved(double vx, double vz, double capture, double leanX, double leanZ) {
        shoveX = vx;
        shoveZ = vz;
        this.capture = capture;
        this.leanX = leanX;
        this.leanZ = leanZ;
    }

    /** Distance from the body to the outermost planted foot towards the unit vector (x, z). */
    double base(double x, double z) {
        double base = MIN_BASE;
        for (int i = 0; i < legs; i++) {
            if (!lost[i] && !airborne(i)) {
                base = Math.max(base, (feet[i].x - bodyX) * x + (feet[i].z - bodyZ) * z);
            }
        }
        return base;
    }

    /** Slope met by the front feet next, over the ground along (vx, vz). */
    private double ahead(double vx, double vz, Terrain tops) {
        double speed = Math.hypot(vx, vz);
        if (speed < EPSILON) {
            return 0;
        }
        double near = smoothed(bodyX + vx / speed * NEAR, bodyZ + vz / speed * NEAR, standing, tops);
        double mid = (NEAR + FAR) / 2;
        double half = smoothed(bodyX + vx / speed * mid, bodyZ + vz / speed * mid, near, tops);
        return Math.abs(smoothed(bodyX + vx / speed * FAR, bodyZ + vz / speed * FAR, half, tops) - near) / (FAR - NEAR);
    }

    private int[] pattern() {
        return trotting ? spec.trot() : spec.walk();
    }

    private void home(int leg, double bodyX, double bodyZ, double yaw) {
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        double x = braced(spec.homeX(), leg), z = braced(spec.homeZ(), leg);
        homeX = bodyX + x * cos - z * sin;
        homeZ = bodyZ + x * sin + z * cos;
    }

    private double homeVx(double vx, double bodyZ, double yawRate) {
        return vx - (homeZ - bodyZ) * Math.toRadians(yawRate);
    }

    private double homeVz(double vz, double bodyX, double yawRate) {
        return vz + (homeX - bodyX) * Math.toRadians(yawRate);
    }

    /** Touchdown point centring the coming stance on the home. {@code ticks} until touchdown. */
    private void aim(int leg, double ticks, double bodyX, double bodyZ, double yaw, double vx, double vz,
                     double yawRate) {
        double stance = (groups(trotting) - (1 - 2 * Foot.SHIFT)) * stepTicks;
        double ahead = ticks + stance / 2;
        home(leg, bodyX + vx * ahead + shoveX * capture, bodyZ + vz * ahead + shoveZ * capture, yaw + yawRate * ahead);
    }

    private void lift(int groups, double bodyX, double bodyZ, double yaw, double vx, double vz, double yawRate,
                      Terrain tops) {
        double touchdown = (1 - Foot.SHIFT) * stepTicks;
        for (int i = 0; i < legs; i++) {
            aim(i, touchdown, bodyX, bodyZ, yaw, vx, vz, yawRate);
            aimX[i] = homeX;
            aimZ[i] = homeZ;
            tried[i] = false;
        }
        int[] pattern = pattern();
        for (int attempt = 0; attempt < groups; attempt++) {
            int group = -1;
            double most = MIN_STEP;
            for (int i = 0; i < legs; i++) {
                double need = need(i);
                if (!lost[i] && !tried[i] && retry[i] == 0 && need > most) {
                    most = need;
                    group = pattern[i];
                }
            }
            if (group < 0) {
                return;
            }
            for (int i = 0; i < legs; i++) {
                if (pattern[i] != group || lost[i]) {
                    continue;
                }
                tried[i] = true;
                if (retry[i] > 0 || need(i) <= MIN_STEP) {
                    continue;
                }
                double reach = step(i, tops);
                held[i] = reach == 0 || Math.hypot(aimX[i] - foundX, aimZ[i] - foundZ) > SHORT;
                if (reach == 0) {
                    retry[i] = RETRY_TICKS;
                    continue;
                }
                feet[i].lift(foundOn, foundX, foundY, foundZ, foundApex, stepTicks);
                swinging = group;
            }
            if (swinging >= 0) {
                return;
            }
        }
    }

    /** Fraction of the way to the aim that has a foothold, 0 none: steep ground puts the reachable tread nearer. */
    private double step(int leg, Terrain tops) {
        double ax = aimX[leg], az = aimZ[leg];
        for (double reach = 1; reach > 0; reach -= 0.25) {
            if (foothold(leg, Mth.lerp(reach, feet[leg].x, ax), Mth.lerp(reach, feet[leg].z, az), tops)
                    && Math.hypot(foundX - feet[leg].x, foundZ - feet[leg].z) > MIN_STEP) {
                return reach;
            }
        }
        return 0;
    }

    private double need(int leg) {
        return feet[leg].hanging ? Double.MAX_VALUE : Math.hypot(aimX[leg] - feet[leg].x, aimZ[leg] - feet[leg].z);
    }

    private static boolean supported(Foot foot, Terrain tops) {
        if (foot.on() != Footing.GROUND) {
            return foot.on().present();
        }
        double top = tops.top((int) Math.floor(foot.x), (int) Math.ceil(foot.y) - 1, (int) Math.floor(foot.z));
        return Math.abs(top - foot.y) <= LEVEL;
    }

    private void swing(double bodyX, double bodyZ, double yaw, double vx, double vz, double yawRate, Terrain tops) {
        boolean done = true;
        for (int i = 0; i < legs; i++) {
            if (feet[i].progress >= 1) {
                continue;
            }
            double p = feet[i].next();
            if (Foot.air(p) < 0.5) {
                aim(i, (1 - Foot.SHIFT - p) * stepTicks, bodyX, bodyZ, yaw, vx, vz, yawRate);
                if (Math.hypot(homeX - aimX[i], homeZ - aimZ[i]) > RETARGET) {
                    aimX[i] = homeX;
                    aimZ[i] = homeZ;
                    if (foothold(i, homeX, homeZ, tops)) {
                        feet[i].retarget(foundOn, foundX, foundY, foundZ, foundApex);
                    }
                }
            }
            feet[i].advance();
            done &= p >= 1;
        }
        if (done) {
            swinging = -1;
        }
    }

    private boolean foothold(int leg, double ax, double az, Terrain tops) {
        double best = Double.POSITIVE_INFINITY;
        double r = spec.footRadius();
        double ref = airborne(leg) ? feet[leg].fromY() : feet[leg].y;
        double range = feet[leg].hanging ? spec.extent() + spec.climb() : climb();
        for (double[] offset : OFFSETS) {
            if (offset[2] >= best) {
                break;
            }
            double cx = ax + offset[0], cz = az + offset[1];
            double centre = ground(cx, cz, ref, range, tops);
            if (Double.isNaN(centre)) {
                continue;
            }
            int level = 0;
            boolean buried = false;
            for (int c = 0; c < 4; c++) {
                double corner = ground(cx + ((c & 1) == 0 ? -r : r), cz + ((c & 2) == 0 ? -r : r), centre, climb(),
                        tops);
                buried |= Double.isNaN(corner) ? solid(cx + ((c & 1) == 0 ? -r : r), centre,
                        cz + ((c & 2) == 0 ? -r : r), tops) : corner > centre + LEVEL;
                level += Math.abs(corner - centre) <= LEVEL ? 1 : 0;
            }
            if (buried || level < 2) {
                continue;
            }
            double cost = offset[2] + UNEVEN_COST * (4 - level) / 4;
            if (cost >= best) {
                continue;
            }
            double high = highest(feet[leg].x, feet[leg].z, cx, cz, Math.min(ref, centre), Math.max(ref, centre), tops);
            if (Double.isNaN(high)) {
                continue;
            }
            best = cost;
            foundX = cx;
            foundY = centre;
            foundZ = cz;
            foundApex = high + spec.clearance();
        }
        if (best == Double.POSITIVE_INFINITY) {
            return false;
        }
        foundOn = tops.footing(foundX, foundY, foundZ);
        return true;
    }

    /** Standable top nearest {@code ref} within {@code range}, two cells of headroom; NaN none. */
    private static double ground(double px, double pz, double ref, double range, Terrain tops) {
        double climb = range + EPSILON;
        double found = Double.NaN;
        for (int cy = Mth.floor(ref + climb); cy >= Mth.floor(ref - climb) - 1; cy--) {
            double top = tops.top(px, cy, pz);
            if (Double.isNaN(top) || Math.abs(top - ref) > climb
                    || !Double.isNaN(tops.top(px, cy + 1, pz)) || !Double.isNaN(tops.top(px, cy + 2, pz))) {
                continue;
            }
            if (Double.isNaN(found) || Math.abs(top - ref) < Math.abs(found - ref)) {
                found = top;
            }
        }
        return found;
    }

    private static boolean solid(double px, double py, double pz, Terrain tops) {
        return !Double.isNaN(tops.top(px, Mth.floor(py + LEVEL), pz));
    }

    /** Highest top the sole passes over; NaN when it stands more than one climb over both ends. */
    private double highest(double ax, double az, double bx, double bz, double low, double high, Terrain tops) {
        double r = spec.footRadius();
        double limit = high + climb() + EPSILON;
        double result = high;
        int steps = Math.max(1, Mth.ceil(Math.hypot(bx - ax, bz - az) / SEARCH_PITCH));
        for (int s = 0; s <= steps; s++) {
            double px = Mth.lerp((double) s / steps, ax, bx), pz = Mth.lerp((double) s / steps, az, bz);
            for (int cx = Mth.floor(px - r); cx <= Mth.floor(px + r); cx++) {
                for (int cz = Mth.floor(pz - r); cz <= Mth.floor(pz + r); cz++) {
                    boolean ground = false;
                    for (int cy = Mth.floor(low) - 1; cy <= Mth.floor(limit); cy++) {
                        double top = tops.top(cx, cy, cz);
                        if (Double.isNaN(top)) {
                            if (ground) {
                                break;
                            }
                            continue;
                        }
                        ground = true;
                        if (top > limit) {
                            return Double.NaN;
                        }
                        result = Math.max(result, top);
                    }
                }
            }
        }
        return result;
    }

    private static double[][] offsets() {
        List<double[]> all = new ArrayList<>();
        int n = (int) (SEARCH / SEARCH_PITCH);
        for (int i = -n; i <= n; i++) {
            for (int j = -n; j <= n; j++) {
                double dx = i * SEARCH_PITCH, dz = j * SEARCH_PITCH;
                double cost = (dx * dx + dz * dz) / (SEARCH * SEARCH);
                if (cost <= 1) {
                    all.add(new double[]{dx, dz, cost});
                }
            }
        }
        all.sort(Comparator.comparingDouble(o -> o[2]));
        return all.toArray(double[][]::new);
    }

    public double footX(int leg) {
        return feet[leg].x;
    }

    public double footY(int leg) {
        return feet[leg].y;
    }

    public double footZ(int leg) {
        return feet[leg].z;
    }

    public boolean airborne(int leg) {
        return feet[leg].airborne();
    }

    public boolean stepping() {
        return swinging >= 0;
    }

    /** Share of the vehicle's weight on this foot; all legs sum to 1, continuous over a step. */
    public double load(int leg) {
        double sum = 0;
        for (int i = 0; i < legs; i++) {
            sum += weight(i);
        }
        return sum == 0 ? 0 : weight(leg) / sum;
    }

    private double weight(int leg) {
        return feet[leg].hanging ? 0 : feet[leg].weight();
    }

    /** Ground height under the leg, without the swing arc. */
    public double base(int leg) {
        return feet[leg].base();
    }

    /**
     * Height the body stands on at world (px, pz); NaN while {@code leg} has no ground.
     *
     * @param level 0 body stays level .. 1 body follows the ground's slope
     */
    public double support(int leg, double px, double pz, double level) {
        if (feet[leg].hanging) {
            return Double.NaN;
        }
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        double dx = px - bodyX, dz = pz - bodyZ;
        return standing + raised + leanX * dx + leanZ * dz + level * (forwardSlope * (dz * cos - dx * sin) + leftSlope * (dx * cos + dz * sin));
    }

    /** Normal of the plane {@link #support} describes. */
    Vector3f up(double level) {
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        double x = leanX + level * (leftSlope * cos - forwardSlope * sin);
        double z = leanZ + level * (forwardSlope * cos + leftSlope * sin);
        return new Vector3f((float) -x, 1, (float) -z).normalize();
    }

    private static double mean(double[] values) {
        double sum = 0;
        for (double v : values) {
            sum += v;
        }
        return sum / values.length;
    }

    Foot foot(int leg) {
        return feet[leg];
    }

    /** Mean of {@link #base}. */
    public double height() {
        double sum = 0;
        for (int i = 0; i < legs; i++) {
            sum += base(i);
        }
        return sum / legs;
    }

    /** Rise per block forward ({@code homes = homeZ}) or left ({@code homeX}) of the ground under the feet. */
    public double slope(double[] homes) {
        double mean = mean(homes);
        double num = 0, den = 0;
        for (int i = 0; i < legs; i++) {
            num += (homes[i] - mean) * base(i);
            den += (homes[i] - mean) * (homes[i] - mean);
        }
        return den < EPSILON ? 0 : num / den;
    }
}

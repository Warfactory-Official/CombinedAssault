package com.wf.combinedassault.walker;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntFunction;
import com.wf.wflib.core.api.Turn;

/**
 * Foothold planner of a legged vehicle: planted feet stay fixed in the world, the neediest step group swings. State is a
 * function of the {@link #tick} inputs alone.
 */
public final class Gait {
    private static final double MIN_STEP = 0.25;
    private static final double HIP_OUT = 0.6;
    private static final double BELLY_INSET = 0.5, BELLY_AHEAD = 1, BELLY_LENGTH = 1;
    private static final double SEARCH = 3.0;
    private static final double SEARCH_PITCH = 0.25;
    private static final double LEVEL = 0.15;
    private static final double UNEVEN_COST = 0.5;
    /** Per block off the slope the body follows; per block the body has to shift for it. */
    private static final double HEIGHT_COST = 0.15, SHIFT_COST = 0.5;
    /** Share of the straight leg used: a straight knee snaps. */
    private static final double STRAIGHT = 0.97;
    private static final double RETARGET = 0.25;
    /** Many-legged body off its standing height on a 1:1 slope, as far as the planted legs reach: feet stay under the hips, knees off the hull. */
    private static final double RISE = 0.8;
    /** Room beside the hip a passing foot keeps, furthest it goes round for that. */
    private static final double BESIDE = 1.6, BOW = 2.5;
    /** Room between two soles, between two legs seen from above; cost of a shared foothold, of crossed legs. */
    private static final double APART = 0.1, ABREAST = 0.5, SHARED = 20, CROSSED = 4;
    /** Fore-aft room to a neighbour's sole, share of that between their homes; cost per block short of it, waived for a leg that finds no step with it. */
    private static final double STRIP = 0.45, STRIP_COST = 4;
    private static final double EPSILON = 1.0e-6;
    private static final int RETRY_TICKS = 5, IDLE_RETRY_TICKS = 40;
    /** Trail limit of a leg without a foothold ahead, share of the stride. */
    private static final double SHORT_TRAIL = 0.25;
    private static final double BRAKE = 0.6;
    /** Fewest planted feet that let another one go. */
    static final int CARRIERS = 4;
    /** Ground further off is a cliff or a pit, not a slope. */
    private static final double SMOOTH = 4;
    /** Mean rise lost to whole-block treads. */
    private static final double TREAD = 0.5;
    /** Landing this far off the aim = out of ground, not just the nearer tread. */
    private static final double SHORT = 1;
    private static final double SPEED_UP = 0.08, SLOW_DOWN = 0.3;
    /** Most a swing is raised to clear an edge close to either end. */
    private static final double STEEPER = 0.75;
    private static final double LIFT = 0.3;
    private static final double LIFT_GAIN = 0.5;
    private static final double TILT = 0.04;
    /** Steepest the body leans sideways per block of half track, tan: past it the weight leaves the feet. At least tan 20 deg. */
    private static final double LEAN_PER_BLOCK = 0.24, LEAN = 0.36;
    /** Steepest it pitches, tan 39 deg; tan 45 deg on a long wheelbase. */
    private static final double PITCH = 0.8, LONG_PITCH = 1;
    /** Both together, tan 45 deg: struts fade out towards 60. */
    private static final double STEEPEST = 1;
    /** Feet standing wide of the hips come in this share of the way from {@code DRAW_FROM} to a 1:1 slope past it: less height between them. */
    private static final double DRAW = 0.5, DRAW_FROM = 0.3;
    private static final double MIN_BASE = 0.5;
    private static final double BRACE = 0.6;
    private static final double LEVEL_GRADE = 0.05;
    /** Share of a step after which a walking quadruped lifts the next foot: on the ground 63 % of the stride, a horse's. */
    private static final double OVERLAP = 0.57;
    /** Rise per block from which a quadruped is fully gathered; feet pulled in by then, share of their distance fore and aft. */
    static final double STEEP = 0.5;
    private static final double GATHER = 0.125;
    /** Allowed speed below which a quadruped's feet look aside, how far apart, how often. */
    private static final double STUCK = 0.05, ASIDE = 0.4;
    private static final int ASIDES = 2;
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
    private boolean folded;
    private int swinging = -1;
    private int next;
    private double stepTicks;

    private double bodyX, bodyZ, yaw;
    private double homeX, homeZ;
    private double standing, forwardSlope, leftSlope;
    private double lag;
    private double strip;
    private boolean standable, idle;
    @Nullable
    private Footholds given;
    private Footholds made = new Footholds();
    private final double[] nearX, nearY, nearZ, nearHipX, nearHipZ;
    private double nearSin, nearCos;
    private double allowed = 1;
    private double grade;
    private double raised;
    private double vigour = 1;
    private double shoveX, shoveZ, capture;
    private double leanX, leanZ;
    private double up, down, hipX, hipZ;
    private double fromX, fromY, fromZ;
    private final double halfX, halfZ;
    private final double steepestLean, steepestPitch;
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
        nearX = new double[legs];
        nearY = new double[legs];
        nearZ = new double[legs];
        nearHipX = new double[legs];
        nearHipZ = new double[legs];
        standingLegs = legs;
        steepestLean = Math.clamp(LEAN_PER_BLOCK * Arrays.stream(spec.homeX()).max().orElseThrow(), LEAN, PITCH);
        steepestPitch = Math.clamp(LEAN_PER_BLOCK * Arrays.stream(spec.homeZ()).max().orElseThrow(), PITCH, LONG_PITCH);
        halfX = hull(spec.homeX(), spec.hipX()) - BELLY_INSET;
        halfZ = Math.max(BELLY_LENGTH, hull(spec.homeZ(), spec.hipZ()));
    }

    /** Feet far out to the side stand beside the hull. */
    private static double hull(double[] homes, double[] hips) {
        return Math.min(Arrays.stream(homes).max().orElseThrow(), Arrays.stream(hips).max().orElseThrow() + HIP_OUT);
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

    void crossed(Turn turn) {
        double x = bodyX, z = bodyZ;
        bodyX = turn.x(x, z);
        bodyZ = turn.z(x, z);
        yaw += turn.yaw();
        x = leanX;
        z = leanZ;
        leanX = turn.directionX(x, z);
        leanZ = turn.directionZ(x, z);
        for (int i = 0; i < legs; i++) {
            feet[i].crossed(turn);
            x = aimX[i];
            z = aimZ[i];
            aimX[i] = turn.x(x, z);
            aimZ[i] = turn.z(x, z);
        }
    }

    /** What the next tick starts from. */
    void write(FriendlyByteBuf buf) {
        for (double v : new double[]{bodyX, bodyZ, yaw, standing,
                forwardSlope, leftSlope, lag, allowed, grade, stepTicks, raised, vigour, leanX, leanZ}) {
            buf.writeDouble(v);
        }
        buf.writeBoolean(trotting);
        buf.writeBoolean(folded);
        buf.writeByte(swinging);
        buf.writeByte(next);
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
        folded = buf.readBoolean();
        swinging = buf.readByte();
        next = buf.readByte();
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
        double home = drawn(homes, leg);
        if (standingLegs > 3) {
            return home;
        }
        for (int i = 0; i < legs; i++) {
            if (lost[i] && !lost[leg] && homes[i] * home < 0 && other(homes)[i] * other(homes)[leg] > 0) {
                home *= 1 - BRACE;
            }
        }
        return home;
    }

    private double drawn(double[] homes, int leg) {
        if (folded) {
            return (homes == spec.homeX() ? spec.foldX() : spec.foldZ())[leg];
        }
        double hip = (homes == spec.homeX() ? spec.hipX() : spec.hipZ())[leg], out = homes[leg] - hip, wide = Math.abs(out) - HIP_OUT;
        return wide <= 0 ? homes[leg] : hip + Math.copySign(HIP_OUT + wide * (1 - DRAW * Math.clamp(grade - DRAW_FROM, 0, 1)), out);
    }

    private double[] other(double[] homes) {
        return homes == spec.homeX() ? spec.homeZ() : spec.homeX();
    }

    private int groups(boolean trot) {
        if (trot && standingLegs == legs) {
            return GaitSpec.groups(spec.trot());
        }
        int groups = 0;
        for (int i = 0; i < legs; i++) {
            groups |= lost[i] ? 0 : 1 << spec.walk()[i];
        }
        return Integer.bitCount(groups);
    }

    /** Stands every foot at its home, on the ground nearest {@code groundY}. */
    public void place(double bodyX, double groundY, double bodyZ, double yaw, Terrain tops) {
        at(bodyX, bodyZ, yaw);
        grade = 0;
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
        made = new Footholds();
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
        idle = speed == 0;
        for (int i = 0; i < legs && !idle; i++) {
            retry[i] = Math.min(retry[i], RETRY_TICKS);
        }
        boolean trot = speed > spec.trotSpeed() && standingLegs == legs;
        int groups = groups(trot);
        double beats = groups * overlap(trot);
        double steepest = Math.max(Math.hypot(forwardSlope, leftSlope), ahead(vx, vz, tops));
        grade += Math.clamp(steepest - grade, -TILT, 2 * TILT);
        double stride = vigour * Math.min(spec.stride(), (spec.climb() - TREAD) / Math.max(grade, EPSILON));
        double slowed = Math.min(1, stride / Math.max(EPSILON, speed * beats * spec.minTicks()));
        speed *= slowed;
        vx *= slowed;
        vz *= slowed;
        yawRate *= slowed;
        if (swinging >= 0) {
            swing(bodyX, bodyZ, yaw, vx, vz, yawRate, tops);
        }
        pose(tops);
        if (ready(trot)) {
            trotting = trot;
            stepTicks = speed * beats * spec.maxTicks() <= stride ? spec.maxTicks()
                    : Math.max(spec.minTicks(), stride / (speed * beats));
            lift(groups, bodyX, bodyZ, yaw, vx, vz, yawRate, tops);
        }
        allowed += Math.clamp(slowed * limit(bodyX, bodyZ, yaw, vx, vz, yawRate) - allowed, -SLOW_DOWN, SPEED_UP);
    }

    /** Searches of the next {@link #tick} done elsewhere: a spot is checked, "none" is believed (costs its sender a step). Null: search here. */
    void given(@Nullable Footholds footholds) {
        given = footholds;
    }

    /** Searches of the last {@link #tick}. */
    Footholds made() {
        return made;
    }

    /** Feet along with the hulls they stand on, the body's height with them. */
    void follow() {
        double was = height();
        for (Foot foot : feet) {
            foot.follow();
        }
        standing += height() - was;
    }

    /** Feet step to their parked places, or back. */
    void fold(boolean folded) {
        if (this.folded != folded) {
            this.folded = folded;
            Arrays.fill(retry, 0);
        }
    }

    boolean folded() {
        return folded;
    }

    /** Every foot at its home, or nowhere to stand there. */
    boolean settled() {
        if (stepping()) {
            return false;
        }
        for (int i = 0; i < legs; i++) {
            home(i, bodyX, bodyZ, yaw);
            if (!lost[i] && retry[i] == 0 && (feet[i].hanging || Math.hypot(homeX - feet[i].x, homeZ - feet[i].z) > MIN_STEP)) {
                return false;
            }
        }
        return true;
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
            double drop = spec.hip() + body(hipX, hipZ) - feet[i].to().y, leg = STRAIGHT * spec.leg();
            double dx = feet[i].x - hipX, dz = feet[i].z - hipZ, along = (dx * hx + dz * hz) / speed;
            double reach = along + Math.sqrt(Math.max(0, leg * leg - drop * drop - dx * dx - dz * dz + along * along));
            double limit = held[i] && legs <= CARRIERS ? SHORT_TRAIL * spec.stride() : spec.extent();
            double left = Math.min(limit - trail, reach);
            if ((held[i] || feet[i].hanging || reach < BRAKE) && left < BRAKE && spared(i)) {
                feet[i].hang();
                continue;
            }
            free = Math.min(free, Math.clamp(left / BRAKE, 0, 1));
        }
        return free;
    }

    /** The body stays inside the other planted feet without this one. */
    private boolean spared(int leg) {
        int carriers = 0;
        for (int i = 0; i < legs; i++) {
            if (!carries(i, leg)) {
                continue;
            }
            carriers++;
            boolean left = false, right = false;
            for (int j = 0; j < legs; j++) {
                if (carries(j, leg)) {
                    double side = (feet[i].x - bodyX) * (feet[j].z - bodyZ) - (feet[i].z - bodyZ) * (feet[j].x - bodyX);
                    left |= side > 0;
                    right |= side < 0;
                }
            }
            if (!left || !right) {
                return false;
            }
        }
        return carriers >= CARRIERS;
    }

    private boolean carries(int leg, int without) {
        return leg != without && !lost[leg] && !feet[leg].hanging && !airborne(leg);
    }

    private void at(double bodyX, double bodyZ, double yaw) {
        this.bodyX = bodyX;
        this.bodyZ = bodyZ;
        this.yaw = yaw;
    }

    /** Plane through the smoothed ground under the homes: the feet's own plane jumps with every footfall. */
    private void pose(Terrain tops) {
        double mean = 0, forward = 0, left = 0, forwards = 0, lefts = 0, mz = 0, mx = 0;
        for (int i = 0; i < legs; i++) {
            mz += drawn(spec.homeZ(), i) / legs;
            mx += drawn(spec.homeX(), i) / legs;
        }
        for (int i = 0; i < legs; i++) {
            home(i, bodyX, bodyZ, yaw);
            double h = smoothed(homeX, homeZ, base(i), tops), dz = drawn(spec.homeZ(), i) - mz, dx = drawn(spec.homeX(), i) - mx;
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
        lag = mean + (legs > CARRIERS ? RISE * Math.min(1, Math.hypot(forwardSlope, leftSlope)) : 0) - forwardSlope * mz - leftSlope * mx - standing;
        lag += shift(lag, tops);
        standing += Math.clamp(lag * LIFT_GAIN, -LIFT, LIFT);
    }

    /** Height the hip clears over the sole at horizontal distance {@code d}, off standing. */
    private double droop(double d) {
        double leg = STRAIGHT * spec.leg();
        return d >= leg ? Double.NEGATIVE_INFINITY : Math.sqrt(leg * leg - d * d) - spec.hip();
    }

    private double pitch(double level) {
        return Math.clamp(level * forwardSlope, -steepestPitch, steepestPitch) * within(level);
    }

    private double lean(double level) {
        return Math.clamp(level * leftSlope, -steepestLean, steepestLean) * within(level);
    }

    private double within(double level) {
        double both = Math.hypot(Math.clamp(level * forwardSlope, -steepestPitch, steepestPitch),
                Math.clamp(level * leftSlope, -steepestLean, steepestLean));
        return both <= STEEPEST ? 1 : STEEPEST / both;
    }

    /** Slope under the feet: springs alone do not hold the body on it. */
    boolean sloped() {
        return Math.hypot(forwardSlope, leftSlope) > LEVEL_GRADE;
    }

    private double body(double px, double pz) {
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw)), dx = px - bodyX, dz = pz - bodyZ;
        return standing + raised + pitch(spec.level()) * (dz * cos - dx * sin) + lean(spec.level()) * (dx * cos + dz * sin);
    }

    /** {@link #up} / {@link #down}: how far the body can shift with every foot but {@code leg}'s where it is. */
    private void room(int leg) {
        up = spec.fold();
        down = spec.fold();
        for (int i = 0; i < legs; i++) {
            if (i == leg || lost[i] || feet[i].hanging) {
                continue;
            }
            home(i, bodyX, bodyZ, yaw);
            double body = body(hipX, hipZ), foot = feet[i].to().y;
            up = Math.min(up, foot + droop(Math.hypot(feet[i].to().x - hipX, feet[i].to().z - hipZ)) - body);
            down = Math.min(down, body + spec.fold() - foot);
        }
        up = Math.max(0, up);
        down = Math.max(0, down);
    }

    /** What the body gives way from {@code rise} off its height, for the feet to reach. */
    private double shift(double rise, Terrain tops) {
        double low = Double.NEGATIVE_INFINITY, high = Double.POSITIVE_INFINITY;
        for (int i = 0; i < legs; i++) {
            if (lost[i] || feet[i].hanging) {
                continue;
            }
            home(i, bodyX, bodyZ, yaw);
            double body = body(hipX, hipZ) + rise, foot = feet[i].to().y;
            low = Math.max(low, foot - spec.fold() - body);
            high = Math.min(high, foot + Math.max(-spec.fold(), droop(Math.hypot(feet[i].to().x - hipX, feet[i].to().z - hipZ))) - body);
        }
        double shift = low > high ? (low + high) / 2 : Math.clamp(0, low, high);
        return Math.max(shift, Math.min(high, belly(tops) - rise));
    }

    /** Rise that lifts the belly, a full {@link GaitSpec#belly} up, off the ground between the feet and a step ahead. */
    private double belly(Terrain tops) {
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw)), most = Double.NEGATIVE_INFINITY;
        for (double z = -halfZ; z <= halfZ + BELLY_AHEAD; z++) {
            for (double x = -halfX; x <= halfX; x += halfX) {
                double px = bodyX + x * cos - z * sin, pz = bodyZ + x * sin + z * cos, body = body(px, pz);
                double top = ground(px, pz, body, spec.belly() + spec.fold(), tops);
                most = Double.isNaN(top) ? most : Math.max(most, top - spec.belly() - body);
            }
        }
        return most;
    }

    /** Mean ground over a 2-block square: exactly linear along stairs. No ground within a climb of {@code ref} => ref. */
    private double smoothed(double px, double pz, double ref, Terrain tops) {
        double sum = 0;
        for (int cx = Mth.floor(px - 1); cx < px + 1; cx++) {
            double wx = Math.min(cx + 1, px + 1) - Math.max(cx, px - 1);
            for (int cz = Mth.floor(pz - 1); cz < pz + 1; cz++) {
                double wz = Math.min(cz + 1, pz + 1) - Math.max(cz, pz - 1);
                double top = ground(cx + 0.5, cz + 0.5, ref, SMOOTH, tops);
                sum += wx * wz * (Double.isNaN(top) ? ref : top);
            }
        }
        return sum / 4;
    }

    /** Slope under the feet or ahead of them, the steeper, eased. */
    double grade() {
        return grade;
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

    /** Farthest foot from its home, one in the air by where it lands. */
    double spread() {
        double most = 0;
        for (int i = 0; i < legs; i++) {
            if (!lost[i] && !feet[i].hanging) {
                home(i, bodyX, bodyZ, yaw);
                most = Math.max(most, Math.hypot(feet[i].to().x - homeX, feet[i].to().z - homeZ));
            }
        }
        return most;
    }

    private double gathered() {
        return legs == CARRIERS ? 1 - GATHER * Math.min(1, grade / STEEP) : 1;
    }

    private double overlap(boolean trot) {
        return !trot && legs == CARRIERS && standingLegs == legs && grade <= LEVEL_GRADE ? OVERLAP : 1;
    }

    /** No foot in the air, or the last one far enough along for the next. */
    private boolean ready(boolean trot) {
        if (swinging < 0) {
            return true;
        }
        if (trot != trotting) {
            return false;
        }
        double least = 1;
        for (Foot foot : feet) {
            least = Math.min(least, foot.progress);
        }
        return least >= overlap(trot);
    }

    private int[] pattern() {
        return trotting ? spec.trot() : spec.walk();
    }

    private void home(int leg, double bodyX, double bodyZ, double yaw) {
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        double x = braced(spec.homeX(), leg), z = braced(spec.homeZ(), leg) * gathered();
        homeX = bodyX + x * cos - z * sin;
        homeZ = bodyZ + x * sin + z * cos;
        x = spec.hipX()[leg];
        z = spec.hipZ()[leg];
        hipX = bodyX + x * cos - z * sin;
        hipZ = bodyZ + x * sin + z * cos;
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
        double stance = (groups(trotting) * overlap(trotting) - (1 - 2 * Foot.SHIFT)) * stepTicks;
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
            boolean lifted = false;
            double most = MIN_STEP;
            for (int i = 0; i < legs; i++) {
                double need = need(i);
                if (!lost[i] && !tried[i] && retry[i] == 0 && feet[i].progress >= 1 && need > most) {
                    most = legs == CARRIERS && pattern[i] == next && !feet[i].hanging ? Double.MAX_VALUE : need;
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
                if (retry[i] > 0 || feet[i].progress < 1 || need(i) <= MIN_STEP) {
                    continue;
                }
                room(i);
                hip(i, touchdown, vx, vz, yawRate);
                from(i);
                boolean steps = step(i, tops);
                held[i] = !steps || Math.hypot(aimX[i] - foundX, aimZ[i] - foundZ) > SHORT;
                if (!steps) {
                    retry[i] = idle ? IDLE_RETRY_TICKS : RETRY_TICKS;
                    continue;
                }
                if (feet[i].hanging) {
                    feet[i].stand(Footing.GROUND, fromX, fromY, fromZ, true);
                }
                double bow = legs > CARRIERS ? bow(i, tops) : 0, side = Math.toRadians(yaw);
                feet[i].lift(foundOn, foundX, foundY, foundZ, foundApex, Math.max(stepTicks, swingTicks(fromY)), bow * Math.cos(side), bow * Math.sin(side));
                swinging = group;
                lifted = true;
            }
            if (swinging == group && lifted) {
                next = (group + 1) % GaitSpec.groups(pattern);
                return;
            }
        }
    }

    /** Start of the next step. A hanging foot goes along with the body: from where it let go the hill is in the way. */
    private void from(int leg) {
        Foot foot = feet[leg];
        fromX = foot.hanging ? homeX : foot.x;
        fromZ = foot.hanging ? homeZ : foot.z;
        fromY = foot.hanging ? body(homeX, homeZ) : airborne(leg) ? foot.fromY() : foot.y;
    }

    /** Finds the next foothold, short of the aim if need be: steep ground puts the reachable tread nearer. */
    private boolean step(int leg, Terrain tops) {
        boolean steps = (vigour > 0 || shoveX != 0 || shoveZ != 0) && (given == null || !given.searched(leg) ? searched(leg, tops)
                : given.found(leg) && (checked(leg, tops) && (tucks(leg) || better(leg)) || searched(leg, tops)));
        if (steps) {
            made.at(leg, foundX, foundZ);
        } else {
            made.none(leg);
        }
        return steps;
    }

    private boolean searched(int leg, Terrain tops) {
        strip = legs > CARRIERS ? STRIP_COST * allowed : 0;
        standable = false;
        boolean steps = reach(leg, tops);
        if (!steps && strip > 0 && standable) {
            strip = 0;
            steps = reach(leg, tops);
        }
        strip = 0;
        return steps;
    }

    private boolean better(int leg) {
        return feet[leg].hanging ? need(leg, foundX, foundZ) <= SHORT || !spared(leg) : need(leg, foundX, foundZ) < need(leg) - MIN_STEP;
    }

    private boolean reach(int leg, Terrain tops) {
        double ax = aimX[leg], az = aimZ[leg];
        for (double reach = 1; reach > (feet[leg].hanging ? 0.99 : 0); reach -= 0.25) {
            if (foothold(leg, Mth.lerp(reach, fromX, ax), Mth.lerp(reach, fromZ, az), tops) && better(leg)) {
                return true;
            }
        }
        return tucks(leg) ? tucked(leg, tops) : legs == CARRIERS && allowed < STUCK && aside(leg, tops);
    }

    private boolean tucks(int leg) {
        return legs > CARRIERS && feet[leg].hanging;
    }

    /** Down a steep face only the ground close under the hip is in reach. Left hanging, the feet behind hold the body up and it stops. */
    private boolean tucked(int leg, Terrain tops) {
        return foothold(leg, (aimX[leg] + hipX) / 2, (aimZ[leg] + hipZ) / 2, tops) || foothold(leg, hipX, hipZ, tops);
    }

    /** Nothing ahead: the nearest foothold beside the way. */
    private boolean aside(int leg, Terrain tops) {
        double ax = aimX[leg], az = aimZ[leg], cos = Math.cos(Math.toRadians(yaw)), sin = Math.sin(Math.toRadians(yaw));
        for (int side = 1; side <= ASIDES; side++) {
            double dx = side * ASIDE * cos, dz = side * ASIDE * sin;
            for (double reach = 1; reach >= 0; reach -= 0.25) {
                double x = Mth.lerp(reach, fromX, ax), z = Mth.lerp(reach, fromZ, az);
                if (foothold(leg, x + dx, z + dz, tops) && better(leg) || foothold(leg, x - dx, z - dz, tops) && better(leg)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Fastest swing to the found foothold and back down: the foot's acceleration is a one-block step's. */
    private double swingTicks(double from) {
        return spec.minTicks() * Math.sqrt(Math.max(1, (foundApex - Math.min(from, foundY)) / (1 + spec.clearance())));
    }

    private double need(int leg, double x, double z) {
        return Math.hypot(aimX[leg] - x, aimZ[leg] - z);
    }

    /** Where the hip really is in {@code ticks}, at the pace the feet allow now. */
    private void hip(int leg, double ticks, double vx, double vz, double yawRate) {
        double go = ticks * allowed;
        home(leg, bodyX + vx * go + shoveX * ticks, bodyZ + vz * go + shoveZ * ticks, yaw + yawRate * go);
    }

    private double need(int leg) {
        return feet[leg].hanging ? spared(leg) ? 2 * MIN_STEP : Double.MAX_VALUE : need(leg, feet[leg].x, feet[leg].z);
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
                    room(i);
                    hip(i, (1 - Foot.SHIFT - p) * stepTicks, vx, vz, yawRate);
                    from(i);
                    if (given != null && given.searched(i) ? given.found(i) && (checked(i, tops) && nearer(i) || foothold(i, aimX[i], aimZ[i], tops) && nearer(i))
                            : foothold(i, aimX[i], aimZ[i], tops) && nearer(i)) {
                        feet[i].retarget(foundOn, foundX, foundY, foundZ, foundApex);
                        made.at(i, foundX, foundZ);
                    } else {
                        made.none(i);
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

    private boolean nearer(int leg) {
        return need(leg, foundX, foundZ) < need(leg, feet[leg].to().x, feet[leg].to().z)
                && swingTicks(feet[leg].fromY()) <= feet[leg].step().ticks() + EPSILON;
    }

    /** The given spot by the rules of {@link #foothold}, but for its cost; false: none, or not allowed. */
    private boolean checked(int leg, Terrain tops) {
        double cx = given.x(leg), cz = given.z(leg);
        // NaN fails
        if (!(off(cx, cz, fromX, fromZ, aimX[leg] - fromX, aimZ[leg] - fromZ) <= SEARCH + EPSILON)
                && !(tucks(leg) && off(cx, cz, hipX, hipZ, aimX[leg] - hipX, aimZ[leg] - hipZ) <= SEARCH + EPSILON)) {
            return false;
        }
        double body = body(hipX, hipZ), top = body + spec.fold() + up;
        double bottom = body - droop(Math.hypot(cx - hipX, cz - hipZ)) - down;
        double ref = Math.clamp(body(cx, cz) - raised, Math.min(bottom, top), top);
        double centre = ground(cx, cz, ref, Math.max(top - ref, ref - bottom), tops);
        if (Double.isNaN(centre) || centre > top || centre < bottom || level(cx, cz, centre, tops) < 2) {
            return false;
        }
        double high = highest(fromX, fromZ, cx, cz, fromY, centre, Math.max(top, Math.max(fromY, centre)), 0, 0, tops);
        if (Double.isNaN(high)) {
            return false;
        }
        foundX = cx;
        foundY = centre;
        foundZ = cz;
        foundApex = high + spec.clearance();
        foundOn = tops.footing(cx, centre, cz);
        return true;
    }

    /** Corners of the sole level with its centre; 0: one is buried. */
    private int level(double cx, double cz, double centre, Terrain tops) {
        double r = spec.footRadius();
        int level = 0;
        for (int c = 0; c < 4; c++) {
            double px = cx + ((c & 1) == 0 ? -r : r), pz = cz + ((c & 2) == 0 ? -r : r), corner = ground(px, pz, centre, spec.fold(), tops);
            if (Double.isNaN(corner) ? solid(px, centre, pz, tops) : corner > centre + LEVEL) {
                return 0;
            }
            level += Math.abs(corner - centre) <= LEVEL ? 1 : 0;
        }
        return level;
    }

    private boolean foothold(int leg, double ax, double az, Terrain tops) {
        double best = Double.POSITIVE_INFINITY;
        double body = body(hipX, hipZ), top = body + spec.fold() + up;
        if (legs > CARRIERS) {
            near();
        }
        for (double[] offset : OFFSETS) {
            if (offset[2] >= best) {
                break;
            }
            double cx = ax + offset[0], cz = az + offset[1];
            double droop = droop(Math.hypot(cx - hipX, cz - hipZ)), bottom = body - droop - down;
            double ref = Math.clamp(body(cx, cz) - raised, Math.min(bottom, top), top);
            double centre = ground(cx, cz, ref, Math.max(top - ref, ref - bottom), tops);
            if (Double.isNaN(centre) || centre > top || centre < bottom) {
                continue;
            }
            double least = offset[2] + HEIGHT_COST * Math.abs(centre - ref)
                    + SHIFT_COST * Math.max(0, Math.max(centre - body - spec.fold(), body - droop - centre)) - EPSILON;
            if (least >= best) {
                continue;
            }
            double crowded = legs > CARRIERS ? crowding(leg, cx, cz, centre) : 0;
            if (least + crowded >= best) {
                continue;
            }
            int level = level(cx, cz, centre, tops);
            if (level < 2) {
                continue;
            }
            double cost = offset[2] + UNEVEN_COST * (4 - level) / 4 + HEIGHT_COST * Math.abs(centre - ref)
                    + SHIFT_COST * Math.max(0, Math.max(centre - body - spec.fold(), body - droop - centre)) + crowded;
            if (cost >= best) {
                continue;
            }
            double high = highest(fromX, fromZ, cx, cz, fromY, centre,
                    Math.max(top, Math.max(fromY, centre)), 0, 0, tops);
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
        standable = true;
        return true;
    }

    /** Blocks sideways at mid-swing: lifted straight up, a foot closes in on a tilted hull. Raises {@link #foundApex} over what lies there. */
    private double bow(int leg, Terrain tops) {
        Vector3f normal = up(1);
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw)), way = Math.signum(spec.hipX()[leg]);
        double tilt = -(normal.x * cos + normal.z * sin) / normal.y;
        double mx = (fromX + foundX) / 2 - hipX, mz = (fromZ + foundZ) / 2 - hipZ, my = foundApex - body(hipX, hipZ);
        double out = ((mx * cos + mz * sin) + my * tilt) / Math.sqrt(1 + tilt * tilt) * way;
        double bow = Math.min(BOW, BESIDE - out);
        if (bow <= 0) {
            return 0;
        }
        bow *= way;
        double high = highest(fromX, fromZ, foundX, foundZ, fromY, foundY, foundApex + 1, bow * cos, bow * sin, tops);
        if (Double.isNaN(high)) {
            return 0;
        }
        foundApex = Math.max(foundApex, high + spec.clearance());
        return bow;
    }

    /** Cost of a foothold that puts the leg through another one, seen from above. */
    private double crowding(int leg, double px, double pz, double py) {
        double cost = 0;
        for (int i = 0; i < legs; i++) {
            if (i == leg || lost[i] || feet[i].hanging) {
                continue;
            }
            double ox = nearX[i], oz = nearZ[i];
            if (Math.max(Math.abs(ox - px), Math.abs(oz - pz)) < 2 * spec.footRadius() + APART) {
                cost += Math.abs(nearY[i] - py) < spec.clearance() ? SHARED : CROSSED;
                continue;
            }
            if (spec.hipX()[i] * spec.hipX()[leg] > 0) {
                double apart = spec.homeZ()[leg] - spec.homeZ()[i];
                double ahead = ((pz - oz) * nearCos - (px - ox) * nearSin) * Math.signum(apart);
                cost += strip * Math.max(0, STRIP * Math.abs(apart) - ahead);
            }
            if (gap(hipX, px, nearHipX[i], ox) < ABREAST && gap(hipZ, pz, nearHipZ[i], oz) < ABREAST
                    && between(hipX, hipZ, px, pz, nearHipX[i], nearHipZ[i], ox, oz) < ABREAST) {
                cost += CROSSED;
            }
        }
        return cost;
    }

    /** The other legs, for {@link #crowding}. */
    private void near() {
        double hx = hipX, hz = hipZ, homeWasX = homeX, homeWasZ = homeZ;
        nearSin = Math.sin(Math.toRadians(yaw));
        nearCos = Math.cos(Math.toRadians(yaw));
        for (int i = 0; i < legs; i++) {
            Vec3 to = feet[i].to();
            nearX[i] = to.x;
            nearY[i] = to.y;
            nearZ[i] = to.z;
            home(i, bodyX, bodyZ, yaw);
            nearHipX[i] = hipX;
            nearHipZ[i] = hipZ;
        }
        hipX = hx;
        hipZ = hz;
        homeX = homeWasX;
        homeZ = homeWasZ;
    }

    /** Between spans a-b, c-d of one axis; negative: overlap. */
    private static double gap(double a, double b, double c, double d) {
        return Math.max(Math.min(a, b) - Math.max(c, d), Math.min(c, d) - Math.max(a, b));
    }

    /** Least distance of segments a-b, c-d. */
    private static double between(double ax, double az, double bx, double bz, double cx, double cz, double dx, double dz) {
        double abx = bx - ax, abz = bz - az, cdx = dx - cx, cdz = dz - cz, cross = abx * cdz - abz * cdx;
        double s = ((cx - ax) * cdz - (cz - az) * cdx) / cross, u = ((cx - ax) * abz - (cz - az) * abx) / cross;
        if (s >= 0 && s <= 1 && u >= 0 && u <= 1) {
            return 0;
        }
        return Math.min(Math.min(off(ax, az, cx, cz, cdx, cdz), off(bx, bz, cx, cz, cdx, cdz)),
                Math.min(off(cx, cz, ax, az, abx, abz), off(dx, dz, ax, az, abx, abz)));
    }

    /** Distance of p from the segment at c along d. */
    private static double off(double px, double pz, double cx, double cz, double dx, double dz) {
        double at = Math.clamp(((px - cx) * dx + (pz - cz) * dz) / Math.max(EPSILON, dx * dx + dz * dz), 0, 1);
        return Math.hypot(cx + at * dx - px, cz + at * dz - pz);
    }

    /** Standable top nearest {@code ref} within {@code range}, two cells of headroom; NaN none. */
    private static double ground(double px, double pz, double ref, double range, Terrain tops) {
        double climb = range + EPSILON, found = Double.NaN, off = climb;
        int middle = Mth.floor(ref);
        // outwards, nearer cell first; equally near: the higher one
        for (int up = middle, down = middle - 1; up - ref <= off || ref - down - 1 <= off; ) {
            int cy = up - ref <= ref - down - 1 ? up++ : down--;
            double top = tops.top(px, cy, pz), away = Math.abs(top - ref);
            if (Double.isNaN(top) || away > off || away == off && top < found
                    || !Double.isNaN(tops.top(px, cy + 1, pz)) || !Double.isNaN(tops.top(px, cy + 2, pz))) {
                continue;
            }
            found = top;
            off = away;
        }
        return found;
    }

    private static boolean solid(double px, double py, double pz, Terrain tops) {
        return !Double.isNaN(tops.top(px, Mth.floor(py + LEVEL), pz));
    }

    /** Highest top the sole passes over; NaN over {@code limit}. */
    private double highest(double ax, double az, double bx, double bz, double low0, double low1, double limit, double bowX, double bowZ, Terrain tops) {
        double r = spec.footRadius();
        double low = Math.min(low0, low1), result = Math.max(low0, low1);
        int steps = Math.max(1, Mth.ceil((Math.hypot(bx - ax, bz - az) + 2 * Math.hypot(bowX, bowZ)) / SEARCH_PITCH));
        for (int s = 0; s <= steps; s++) {
            double bow = bowX == 0 && bowZ == 0 ? 0 : Foot.bowed((double) s / steps);
            double px = Mth.lerp((double) s / steps, ax, bx) + bowX * bow, pz = Mth.lerp((double) s / steps, az, bz) + bowZ * bow;
            for (int cx = Mth.floor(px - r); cx <= Mth.floor(px + r); cx++) {
                for (int cz = Mth.floor(pz - r); cz <= Mth.floor(pz + r); cz++) {
                    boolean ground = false;
                    for (int cy = Mth.floor(low) - 1; cy <= Mth.floor(limit) + 1; cy++) {
                        double top = tops.top(cx, cy, cz);
                        if (Double.isNaN(top)) {
                            if (ground) {
                                break;
                            }
                            continue;
                        }
                        ground = true;
                        if (top <= limit + EPSILON) {
                            double from = 2 * s <= steps ? low0 : low1;
                            result = Math.max(result, Math.min(top + STEEPER, from + (top - from) / Foot.risen((double) s / steps)));
                        } else if (cx == Mth.floor(px) && cz == Mth.floor(pz)) {
                            return Double.NaN;
                        }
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
                double cost = dx * dx + dz * dz;
                if (cost <= SEARCH * SEARCH) {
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
        return standing + raised + leanX * dx + leanZ * dz + pitch(level) * (dz * cos - dx * sin) + lean(level) * (dx * cos + dz * sin);
    }

    /** Normal of the plane {@link #support} describes. */
    Vector3f up(double level) {
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        double x = leanX + lean(level) * cos - pitch(level) * sin;
        double z = leanZ + pitch(level) * cos + lean(level) * sin;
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

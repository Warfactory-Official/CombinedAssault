package com.wf.combinedassault.walker;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

import java.util.function.IntFunction;
import com.wf.wflib.core.api.Turn;

/** One foot through its steps. The server plans, clients replay the same swing from {@link Step}. */
final class Foot {
    /** Share of a step spent shifting weight off the foot, and again onto it. */
    static final double SHIFT = 0.08;

    /**
     * Everything the swing is a function of, from the last change of plan on. Rates per swing fraction: a new target
     * takes over the foot's motion, not only its place. Lengths in the frame of {@code hull}'s {@link Footing}.
     */
    record Step(int hull, double x, double y, double z, double fromY, double toX, double toY, double toZ, float apex, float ticks,
                float progress, float vx, float vy, float vz, float ax, float ay, float az, float bowX, float bowZ, boolean hanging) {
        static final Step NONE = new Step(-1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, true);

        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(hull + 1);
            for (double v : new double[]{x, y, z, fromY, toX, toY, toZ}) {
                buf.writeDouble(v);
            }
            for (float v : new float[]{apex, ticks, progress, vx, vy, vz, ax, ay, az, bowX, bowZ}) {
                buf.writeFloat(v);
            }
            buf.writeBoolean(hanging);
        }

        static Step read(FriendlyByteBuf buf) {
            Step step = new Step(buf.readVarInt() - 1, buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean());
            return step.equals(NONE) ? NONE : step;
        }

        /** Over an edge of the ground; on a hull the step is in its frame. */
        Step turned(Turn t) {
            return hull >= 0 || this == NONE ? this : new Step(hull, t.x(x, z), y, t.z(x, z), fromY, t.x(toX, toZ), toY, t.z(toX, toZ),
                    apex, ticks, progress, (float) t.directionX(vx, vz), vy, (float) t.directionZ(vx, vz),
                    (float) t.directionX(ax, az), ay, (float) t.directionZ(ax, az),
                    (float) t.directionX(bowX, bowZ), (float) t.directionZ(bowX, bowZ), hanging);
        }

        private double x(double air, int order) {
            double from = air(progress);
            return quintic(x, vx, ax, toX, 1 - from, air - from, order);
        }

        private double z(double air, int order) {
            double from = air(progress);
            return quintic(z, vz, az, toZ, 1 - from, air - from, order);
        }

        private double y(double air, int order) {
            double from = air(progress);
            return air < 0.5 ? quintic(y, vy, ay, apex, 0.5 - from, air - from, order)
                    : quintic(apex, 0, 0, toY, 0.5, air - 0.5, order);
        }

        Vec3 at(double progress) {
            return progress >= 1 - SHIFT ? new Vec3(toX, toY, toZ)
                    : new Vec3(x(air(progress), 0) + bowX * bow(air(progress)), y(air(progress), 0), z(air(progress), 0) + bowZ * bow(air(progress)));
        }
    }

    double x, y, z;
    double progress = 1;
    boolean hanging = true;
    private Step step = Step.NONE;
    private Footing on = Footing.GROUND;

    void stand(Footing on, double x, double y, double z, boolean hanging) {
        this.on = on;
        this.x = x;
        this.y = y;
        this.z = z;
        this.hanging = hanging;
        progress = 1;
        Vec3 at = on.local(new Vec3(x, y, z));
        step = new Step(on.id(), at.x, at.y, at.z, at.y, at.x, at.y, at.z, (float) at.y, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0, hanging);
    }

    void hang() {
        stand(Footing.GROUND, x, y, z, true);
    }

    /** {@code bowX, bowZ}: off the straight way at mid-swing. */
    void lift(Footing on, double toX, double toY, double toZ, double apex, double ticks, double bowX, double bowZ) {
        this.on = on;
        progress = 0;
        hanging = false;
        Vec3 from = on.local(new Vec3(x, y, z)), to = on.local(new Vec3(toX, toY, toZ)), bow = on.local(new Vec3(x + bowX, y, z + bowZ)).subtract(from);
        step = new Step(on.id(), from.x, from.y, from.z, from.y, to.x, to.y, to.z, (float) on.local(new Vec3(toX, apex, toZ)).y,
                (float) ticks, 0, 0, 0, 0, 0, 0, 0, (float) bow.x, (float) bow.z, false);
    }

    /** Before mid-swing. */
    void retarget(Footing on, double toX, double toY, double toZ, double apex) {
        double air = air(progress), fromY = fromY(), high = Math.max(height(step.apex), apex);
        this.on = on;
        Vec3 from = on.local(new Vec3(x, y, z)), to = on.local(new Vec3(toX, toY, toZ));
        double out = bow(air);
        step = new Step(on.id(), from.x - step.bowX * out, from.y, from.z - step.bowZ * out, on.local(new Vec3(x, fromY, z)).y, to.x, to.y, to.z,
                (float) on.local(new Vec3(toX, high, toZ)).y, step.ticks,
                (float) progress, (float) step.x(air, 1), (float) step.y(air, 1), (float) step.z(air, 1),
                (float) step.x(air, 2), (float) step.y(air, 2), (float) step.z(air, 2), step.bowX, step.bowZ, false);
    }

    Step step() {
        return step;
    }

    /** Where it stands, or will. */
    Vec3 to() {
        return on.world(new Vec3(step.toX, step.toY, step.toZ));
    }

    Footing on() {
        return on;
    }

    void replay(Step from, Footing on) {
        this.on = on;
        step = from;
        progress = from.progress;
        hanging = from.hanging;
        follow();
    }

    void crossed(Turn turn) {
        step = step.turned(turn);
        double wasX = x;
        x = turn.x(wasX, z);
        z = turn.z(wasX, z);
    }

    void copy(Foot from) {
        on = from.on;
        step = from.step;
        x = from.x;
        y = from.y;
        z = from.z;
        progress = from.progress;
        hanging = from.hanging;
    }

    /** Along with what it stands on. */
    void follow() {
        Vec3 at = on.world(step.at(progress));
        x = at.x;
        y = at.y;
        z = at.z;
    }

    /** World height of a height in the step's frame. */
    private double height(double local) {
        return on.world(new Vec3(step.toX, local, step.toZ)).y;
    }

    void write(FriendlyByteBuf buf) {
        step.write(buf);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeDouble(progress);
    }

    void read(FriendlyByteBuf buf, IntFunction<Footing> footings) {
        step = Step.read(buf);
        on = footings.apply(step.hull);
        x = buf.readDouble();
        y = buf.readDouble();
        z = buf.readDouble();
        progress = buf.readDouble();
        hanging = step.hanging;
    }

    double fromY() {
        return height(step.fromY);
    }

    double next() {
        return Math.min(1, progress + 1 / step.ticks);
    }

    void advance() {
        if (progress >= 1) {
            return;
        }
        progress = next();
        follow();
    }

    /** Swing fraction of step fraction {@code progress}. */
    static double air(double progress) {
        return Math.clamp((progress - SHIFT) / (1 - 2 * SHIFT), 0, 1);
    }

    /** Share of the bow {@code along} the way, 0..1. */
    static double bowed(double along) {
        return bow(swung(Math.min(along, 1 - along)));
    }

    /** Share of the apex reached {@code along} the way, 0..1, from the nearer end. */
    static double risen(double along) {
        return Math.max(1.0e-3, quintic(0, 0, 0, 1, 1, 2 * swung(Math.min(along, 1 - along)), 0));
    }

    /** Swing fraction at {@code u} <= 0.5 of the way. */
    private static double swung(double u) {
        double low = 0, high = 0.5;
        for (int i = 0; i < 12; i++) {
            double mid = (low + high) / 2;
            if (quintic(0, 0, 0, 1, 1, mid, 0) < u) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return high;
    }

    /** 0 at rest at both ends of the swing, 1 halfway. */
    private static double bow(double air) {
        double u = 4 * air * (1 - air);
        return u * u * u;
    }

    boolean airborne() {
        return progress > SHIFT && progress < 1 - SHIFT;
    }

    double weight() {
        return Math.max(0, Math.max(1 - progress / SHIFT, 1 - (1 - progress) / SHIFT));
    }

    double base() {
        return progress >= 1 ? y : height(quintic(step.fromY, 0, 0, step.toY, 1, air(progress), 0));
    }

    /** Minimum-jerk run of length {@code h} from (p, v, a) to rest at {@code to}: derivative {@code order} at {@code t}. */
    private static double quintic(double p, double v, double a, double to, double h, double t, int order) {
        double d = to - p - v * h - a * h * h / 2, dv = -(v + a * h) * h, da = -a * h * h;
        double c3 = (10 * d - 4 * dv + da / 2) / (h * h * h);
        double c4 = (-15 * d + 7 * dv - da) / (h * h * h * h);
        double c5 = (6 * d - 3 * dv + da / 2) / (h * h * h * h * h);
        return switch (order) {
            case 0 -> p + t * (v + t * (a / 2 + t * (c3 + t * (c4 + t * c5))));
            case 1 -> v + t * (a + t * (3 * c3 + t * (4 * c4 + t * 5 * c5)));
            default -> a + t * (6 * c3 + t * (12 * c4 + t * 20 * c5));
        };
    }
}

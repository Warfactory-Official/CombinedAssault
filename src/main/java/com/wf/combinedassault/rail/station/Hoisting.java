package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.RailSounds;
import com.wf.combinedassault.rail.RailTraffic;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.INBTSerializable;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Two bridges over two tracks, {@link #SIDE} apart, that carry a car from one to the other. Owner: ticks it on both
 * sides, sends {@link #save} when {@link #takeChanged}; saved whole.
 */
public final class Hoisting implements INBTSerializable<CompoundTag> {

    public interface Machine extends StationMachine {
        Hoisting hoisting();
    }

    /** {@code OPEN}: shoes; {@code BOARD}: asks the railway; {@code BUILD}: {@link #build}. */
    public enum Step { REST, FETCH, LOWER, GRIP, RAISE, CARRY, SET, BOARD, OPEN, CLEAR, BUILD }

    public enum Refusal { NONE, BUSY, NO_CAR, COUPLED, MOVING, OFF_MIDDLE, NO_TRACK;

        public Component text() {
            return Component.translatable("rail.combinedassault.shop." + name().toLowerCase(Locale.ROOT));
        }
    }

    public static final int SPREAD = 0, TROLLEY = 1, HOIST = 2, SHOES = 3, ALONG = 4;
    private static final int AXES = 5;
    /** Second track from the first, towards {@link StationMachine#lift}. */
    public static final int SIDE = 7;
    /** Of the drawn machine, tools/internal/model_station.py: way of the beams, of a bridge off the hall's middle. */
    public static final float LIFT = 3.6F, NEAR = 3.2F, FAR = 6.4F;
    /** Shoes 0 = under the sill, 1 = turned out. */
    private static final float ASTRAY = 2.5F;
    private static final float[] LOW = {NEAR, 0, 0, 0, -ASTRAY}, HIGH = {FAR, SIDE, LIFT, 1, ASTRAY};
    /** Blocks (shoes: turns) a tick, with power. */
    private static final float[] SPEED = {0.05F, 0.05F, 0.03F, 0.04F, 0.05F}, GAIN = {0.002F, 0.0015F, 0.0015F, 0.01F, 0.002F};
    private static final float CLOSE = 0.004F;
    /** {@link #load} on the client. */
    public static final float SLACK = 0.3F;
    /** Shoes from the car's ends. */
    private static final double OVERHANG = 3;
    private static final double REACH = 1;
    private static final int PATIENCE = 40, RESEND = 20;

    private final float[] at = {FAR, 0, 0, 1, 0}, before = at.clone(), speed = new float[AXES], goal = at.clone();
    private Step step = Step.REST;
    private float pace = 1;
    @Nullable
    private UUID held;
    /** Of the held car where it stood and where it goes, off the hall's middle. */
    private Vec3 start = Vec3.ZERO, end = Vec3.ZERO;
    private float yaw;
    /** Entity id, for the client. */
    private int heldId;
    /** Track the car goes to: 0 or 1. */
    private int to;
    private int waited;
    private boolean changed;
    private boolean asked;
    /** Client. */
    private float mass;

    public Step step() {
        return step;
    }

    public boolean busy() {
        return step != Step.REST;
    }

    public float at(int axis, float partial) {
        return Mth.lerp(partial, before[axis], at[axis]);
    }

    /** 0..1 of its way. */
    public float share(int axis, float partial) {
        return (at(axis, partial) - LOW[axis]) / (HIGH[axis] - LOW[axis]);
    }

    /** Bridge {@code k}, 0 or 1, off the hall's middle along the track. */
    public double bridge(int k, float partial) {
        return at(ALONG, partial) + (k * 2 - 1) * at(SPREAD, partial);
    }

    /** Of the full speed, 0..1. */
    public float rate(int axis) {
        return Math.abs(speed[axis]) / SPEED[axis];
    }

    public boolean moving() {
        for (float v : speed) {
            if (v != 0) {
                return true;
            }
        }
        return false;
    }

    /** kg on the shoes. */
    public float mass() {
        return mass;
    }

    /** Middle of a track in the hall. */
    static Vec3 track(Vec3 middle, Direction lift, int k) {
        return middle.relative(lift, k * SIDE);
    }

    /** Standing or not; nearest to the hall's middle. */
    @Nullable
    public static RailCar car(Level level, Vec3 middle, Direction lift, int k) {
        Vec3 at = track(middle, lift, k);
        return level.getEntitiesOfClass(RailCar.class, new AABB(at, at).inflate(2, 3, 2), RailCar::isRailed).stream()
                .min(Comparator.comparingDouble(car -> car.position().distanceToSqr(at))).orElse(null);
    }

    /** Track with a car on it nearer to {@code from}. */
    public static int nearer(Level level, Vec3 middle, Direction lift, Vec3 from) {
        int near = from.distanceToSqr(track(middle, lift, 0)) <= from.distanceToSqr(track(middle, lift, 1)) ? 0 : 1;
        return car(level, middle, lift, near) != null ? near : 1 - near;
    }

    /** Takes the car on track {@code from} over to the other; {@code told} on this thread, now or later. */
    public void shift(ServerLevel level, Vec3 middle, Direction lift, int from, Consumer<Refusal> told) {
        RailCar car = car(level, middle, lift, from);
        Refusal refusal = refusal(car, middle, lift, from);
        if (refusal != Refusal.NONE) {
            told.accept(refusal);
            return;
        }
        Vec3 at = car.position(), want = at.relative(lift, SIDE * (1 - 2 * from));
        double heading = car.trackHeading();
        RailTraffic.of(level).ask(rail -> {
            Vec3 across = rail.across(car.spec(), at, want, heading, REACH);
            RailLevel.onOwner(level, BlockPos.containing(middle), () -> {
                Refusal now = across == null ? Refusal.NO_TRACK : refusal(car, middle, lift, from);
                if (now == Refusal.NONE) {
                    begin(car, middle, lift, from, across);
                }
                told.accept(now);
            });
        });
    }

    private Refusal refusal(@Nullable RailCar car, Vec3 middle, Direction lift, int from) {
        return busy() ? Refusal.BUSY : car == null || !car.isRailed() ? Refusal.NO_CAR
                : car.coupled(true) || car.coupled(false) ? Refusal.COUPLED : car.railSpeed() != 0 ? Refusal.MOVING
                : Math.abs(astray(car, middle, lift)) > ASTRAY ? Refusal.OFF_MIDDLE : Refusal.NONE;
    }

    private static double astray(RailCar car, Vec3 middle, Direction lift) {
        Direction way = lift.getClockWise();
        return (car.getX() - middle.x) * way.getStepX() + (car.getZ() - middle.z) * way.getStepZ();
    }

    private void begin(RailCar car, Vec3 middle, Direction lift, int from, Vec3 across) {
        held = car.getUUID();
        to = 1 - from;
        start = car.position().subtract(middle);
        end = start.add(across);
        yaw = car.getYRot();
        float along = (float) astray(car, middle, lift);
        goal(ALONG, along);
        goal(SPREAD, (float) Mth.clamp(car.length() / 2 - OVERHANG, NEAR, FAR - Math.abs(along)));
        goal(TROLLEY, from * SIDE);
        next(Step.FETCH);
    }

    /** Of the held car. */
    private Vec3 stand(Vec3 middle) {
        float way = at[TROLLEY] / SIDE;
        return middle.add(start.lerp(end, to == 1 ? way : 1 - way)).add(0, LIFT - at[HOIST], 0);
    }

    /**
     * The shoes hold a new car's body over the first track, or come {@code down} with it onto the frame. Every tick
     * until {@link #landed}, then {@link #built}; without it they let go.
     */
    public void build(double length, boolean down) {
        if (step != Step.BUILD) {
            if (busy()) {
                return;
            }
            next(Step.BUILD);
        }
        waited = 0;
        goal(ALONG, 0);
        goal(SPREAD, (float) Mth.clamp(length / 2 - OVERHANG, NEAR, FAR));
        goal(TROLLEY, 0);
        goal(SHOES, 0);
        goal(HOIST, down ? LIFT : 0);
    }

    public boolean landed() {
        return step == Step.BUILD && at[HOIST] == LIFT;
    }

    public void built() {
        if (step == Step.BUILD) {
            letGo();
        }
    }

    /** Of a load over its place on the track. */
    public float raised(float partial) {
        return LIFT - at(HOIST, partial);
    }

    private void goal(int axis, float to) {
        changed |= goal[axis] != to;
        goal[axis] = to;
    }

    private void next(Step step) {
        this.step = step;
        waited = 0;
        asked = false;
        changed = true;
    }

    private boolean there(int... axes) {
        for (int axis : axes) {
            if (at[axis] != goal[axis]) {
                return false;
            }
        }
        return true;
    }

    /** Server. {@code pace}: share of the full speed. */
    public void tick(ServerLevel level, Vec3 middle, Direction lift, float pace) {
        changed |= pace != this.pace;
        this.pace = pace;
        advance();
        waited++;
        RailCar car = held == null ? null : level.getEntity(held) instanceof RailCar found ? found : null;
        if (car == null || car.isDestroyed()) {
            if (busy() && step != Step.OPEN && step != Step.CLEAR && waited > PATIENCE) {
                letGo();
            }
        } else {
            work(level, middle, lift, car);
        }
        if (step == Step.OPEN && there(SHOES)) {
            goal(HOIST, 0);
            next(Step.CLEAR);
        } else if (step == Step.CLEAR && there(HOIST)) {
            next(Step.REST);
        }
        float now = holding() && car != null ? (float) car.physicsEngine.mass : 0;
        changed |= now != mass || moving() && level.getGameTime() % RESEND == 0;
        mass = now;
    }

    private void work(ServerLevel level, Vec3 middle, Direction lift, RailCar car) {
        heldId = car.getId();
        boolean carrying = step.compareTo(Step.RAISE) >= 0 && step.compareTo(Step.SET) <= 0;
        if (car.isRailed() && (carrying || step.compareTo(Step.GRIP) <= 0 && (car.railSpeed() != 0 || car.coupled(true) || car.coupled(false)))) {
            letGo();
            return;
        }
        Vec3 stand = stand(middle);
        if (holding()) {
            car.hold(stand, yaw);
        }
        switch (step) {
            case FETCH -> {
                if (there(ALONG, SPREAD, TROLLEY)) {
                    goal(HOIST, LIFT);
                    next(Step.LOWER);
                }
            }
            case LOWER -> {
                if (there(HOIST)) {
                    goal(SHOES, 0);
                    next(Step.GRIP);
                }
            }
            case GRIP -> {
                if (!there(SHOES)) {
                    return;
                }
                if (!car.isRailed()) {
                    RailSounds.at(level, stand, RailSounds.SLING);
                    goal(HOIST, 0);
                    next(Step.RAISE);
                } else if (!asked) {
                    asked = true;
                    Vec3 from = middle.add(start), target = middle.add(end);
                    double heading = car.trackHeading();
                    RailTraffic.of(level).ask(rail -> {
                        if (rail.across(car.spec(), from, target, heading, REACH) != null) {
                            rail.lift(car.getUUID());
                        }
                    });
                    waited = 0;
                } else if (waited > PATIENCE) {
                    letGo();
                }
            }
            case RAISE -> {
                if (there(HOIST)) {
                    goal(TROLLEY, to * SIDE);
                    next(Step.CARRY);
                }
            }
            case CARRY -> {
                if (there(TROLLEY)) {
                    goal(HOIST, LIFT);
                    next(Step.SET);
                }
            }
            case SET -> {
                if (there(HOIST)) {
                    RailSounds.at(level, stand, RailSounds.LOAD_DOWN);
                    next(Step.BOARD);
                }
            }
            case BOARD -> {
                if (car.isRailed()) {
                    letGo();
                } else if (waited % PATIENCE == 1) {
                    Vec3 target = middle.add(end);
                    double heading = car.trackHeading(), load = car.hauled();
                    RailTraffic.of(level).ask(rail -> rail.board(car, load, target, heading, REACH));
                }
            }
            default -> {
            }
        }
    }

    /** Car on the shoes, or on the track between them. */
    private boolean holding() {
        return held != null && step.compareTo(Step.GRIP) >= 0 && step.compareTo(Step.BOARD) <= 0;
    }

    private void letGo() {
        held = null;
        goal(SHOES, 1);
        goal(HOIST, at[HOIST]);
        next(Step.OPEN);
    }

    /** The car goes with the drawn shoes, not with its own late updates. */
    public void tickClient(Level level, Vec3 middle) {
        advance();
        if (holding() && level.getEntity(heldId) instanceof RailCar car && car.isHeld()) {
            car.setPos(stand(middle));
        }
    }

    private void advance() {
        for (int axis = 0; axis < AXES; axis++) {
            before[axis] = at[axis];
            float off = goal[axis] - at[axis];
            if (Math.abs(off) < CLOSE) {
                at[axis] = goal[axis];
                speed[axis] = 0;
                continue;
            }
            float want = Math.signum(off) * Math.min(SPEED[axis] * pace, Math.min(Math.abs(off), Mth.sqrt(GAIN[axis] * Math.abs(off))));
            speed[axis] += Mth.clamp(want - speed[axis], -GAIN[axis], GAIN[axis]);
            at[axis] = Mth.clamp(at[axis] + speed[axis], LOW[axis], HIGH[axis]);
        }
    }

    public boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    private static void put(CompoundTag tag, String key, Vec3 at) {
        tag.putDouble(key + "X", at.x);
        tag.putDouble(key + "Y", at.y);
        tag.putDouble(key + "Z", at.z);
    }

    private static Vec3 vec(CompoundTag tag, String key) {
        return new Vec3(tag.getDouble(key + "X"), tag.getDouble(key + "Y"), tag.getDouble(key + "Z"));
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        return save();
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        load(tag, 0);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        for (int axis = 0; axis < AXES; axis++) {
            tag.putFloat("at" + axis, at[axis]);
            tag.putFloat("speed" + axis, speed[axis]);
            tag.putFloat("goal" + axis, goal[axis]);
        }
        tag.putFloat("pace", pace);
        tag.putFloat("mass", mass);
        tag.putString("step", step.name());
        tag.putInt("to", to);
        put(tag, "start", start);
        put(tag, "end", end);
        tag.putInt("heldId", heldId);
        tag.putFloat("yaw", yaw);
        if (held != null) {
            Nbt.putUUID(tag, "held", held);
        }
        return tag;
    }

    /** {@code slack}: own place kept while no farther off, against a jerk. */
    public void load(CompoundTag tag, float slack) {
        for (int axis = 0; axis < AXES; axis++) {
            if (Math.abs(tag.getFloat("at" + axis) - at[axis]) >= slack) {
                at[axis] = tag.getFloat("at" + axis);
                speed[axis] = tag.getFloat("speed" + axis);
            }
            goal[axis] = tag.getFloat("goal" + axis);
        }
        pace = tag.getFloat("pace");
        mass = tag.getFloat("mass");
        step = Step.valueOf(tag.getString("step"));
        to = tag.getInt("to");
        start = vec(tag, "start");
        end = vec(tag, "end");
        heldId = tag.getInt("heldId");
        yaw = tag.getFloat("yaw");
        held = Nbt.hasUUID(tag, "held") ? Nbt.getUUID(tag, "held") : null;
    }
}

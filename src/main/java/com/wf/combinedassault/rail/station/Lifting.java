package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.rail.RailSounds;
import com.wf.combinedassault.tow.CraneHook;
import com.wf.combinedassault.tow.MissileSling;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowMode;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.INBTSerializable;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Bridge along the track, trolley across it, hook under the trolley, steered by one player at a time.
 * Owner: ticks it on both sides, sends {@link #save} when {@link #takeChanged}; saved whole.
 */
public final class Lifting implements INBTSerializable<CompoundTag> {

    public interface Machine extends StationMachine {
        Lifting lifting();
    }

    /** At work with nobody at the controls. */
    public enum Mode { HAND, LOAD, UNLOAD }

    /** Of the crane at work by itself. */
    public enum Report { WORKING, NO_TRAIN, NOTHING, NO_ROOM, TOO_WIDE }

    public static final int BRIDGE = 0, TROLLEY = 1, HOIST = 2;
    /** Of the runway, post to post. */
    public static final int BAY = 14;
    /** kg. */
    public static final double CAPACITY = 80_000;
    /** Of the drawn machine, tools/internal/model_station.py: range of bridge, trolley, hook; rope's upper end, rope with the hook up, hook to pads. */
    private static final float[] LOW = {-4.5F, -2.1F, 0}, HIGH = {4.5F, 8.1F, 6.4F};
    /** Way of the bridge per turn of its wheels, drawn radius 0.3. */
    private static final float TURN = 0.6F * Mth.PI;
    private static final double TOP = 11.74, ROPE = 2.22, SLING = 2.58;
    /** Pads over the foot with the hook up. */
    static final double RAISED = TOP - ROPE - SLING;
    /** Pads: across and along the track from the rope; farthest over a roof that takes it. */
    private static final double PAD_X = 0.62, PAD_Z = 2.1, GRASP = 0.6;
    /** Largest drawn lean of the rope, rad: 35 degrees. */
    private static final float LEAN = 0.6109F;
    /** Blocks per tick, with power. */
    private static final float[] SPEED = {0.12F, 0.1F, 0.07F};
    private static final float GAIN = 0.006F;
    /** Of a goal: there. */
    private static final float CLOSE = 0.02F;
    /** Rope past a load that stands. */
    private static final double SLACK = 0.05;
    /** Ticks without a word from the player at the controls. */
    private static final int SILENCE = 30;
    private static final int RESEND = 20;

    /** Client: the player takes the controls. */
    public static Consumer<BlockEntity> steer = machine -> {
    };

    private final CraneHook hook = new CraneHook(SLING);
    private final MissileSling missile = new MissileSling();
    private final float[] at = {0, 3, 0}, before = {0, 3, 0}, speed = new float[3];
    private final int[] wish = new int[3], drive = new int[3];
    /** Where an axis goes by itself; NaN: steered. */
    private final float[] goal = {Float.NaN, Float.NaN, Float.NaN};
    private final LiftingJob job = new LiftingJob(this);
    private Mode mode = Mode.HAND;
    private Report report = Report.WORKING;
    private float pace = 1;
    private int bays = 1;
    @Nullable
    private UUID operator;
    private int silence;
    /** Lifted since it last stood. */
    private boolean aloft;
    private boolean changed;
    /** Client. */
    private int loadId = -1;
    private float mass;
    /** Of the load's roof over the point it hangs from. */
    private double rise;
    private final float[] lean = new float[2], leanBefore = new float[2];

    /** 0..1 of the drawn way of {@code axis}; bridge: from {@link #ahead}. */
    public float share(int axis, float partial) {
        return (Mth.lerp(partial, before[axis], at[axis]) - (axis == BRIDGE ? ahead(partial) : 0) - LOW[axis]) / (HIGH[axis] - LOW[axis]);
    }

    /** Whole wheel turns the bridge is past the end of its drawn way. */
    public float ahead(float partial) {
        return Math.max(0, Mth.ceil((Mth.lerp(partial, before[BRIDGE], at[BRIDGE]) - HIGH[BRIDGE]) / TURN) * TURN);
    }

    public int bays() {
        return bays;
    }

    /** Runway runs on past the first bay, towards {@code lift.getClockWise()}. */
    public void bays(int bays) {
        changed |= bays != this.bays;
        this.bays = bays;
        at[BRIDGE] = Math.min(at[BRIDGE], high(BRIDGE));
    }

    float low(int axis) {
        return LOW[axis];
    }

    float high(int axis) {
        return axis == BRIDGE ? HIGH[axis] + (bays - 1) * BAY : HIGH[axis];
    }

    /** Client: rope off plumb across (0) and along (1) the track, 0..1, 0.5 = plumb. */
    public float lean(int way, float partial) {
        return 0.5F + Mth.clamp(Mth.lerp(partial, leanBefore[way], lean[way]) / LEAN, -1, 1) / 2;
    }

    /** Foot of a pad; {@code across}, {@code beside}: -1 or 1. Client. */
    public Vec3 pad(Vec3 middle, Direction lift, int across, int beside, float partial) {
        return hanging(middle, lift, across * PAD_X, 0, beside * PAD_Z, partial);
    }

    /** Point {@code below} the pads' plane, off their middle across and along the track. Client. */
    public Vec3 hanging(Vec3 middle, Direction lift, double across, double below, double beside, float partial) {
        Vector3f arm = leaning(partial).transform(new Vector3f((float) across, (float) -(ROPE + SLING + below + Mth.lerp(partial, before[HOIST], at[HOIST])), (float) beside));
        return middle.relative(lift, Mth.lerp(partial, before[TROLLEY], at[TROLLEY]) + arm.x)
                .relative(lift.getClockWise(), Mth.lerp(partial, before[BRIDGE], at[BRIDGE]) + arm.z).add(0, TOP + arm.y, 0);
    }

    /** Of what hangs, in the machine's axes: x across, z along the track. Client. */
    public Quaternionf leaning(float partial) {
        return new Quaternionf().rotateZ((lean(0, partial) - 0.5F) * 2 * LEAN).rotateX((0.5F - lean(1, partial)) * 2 * LEAN);
    }

    public MissileSling missile() {
        return missile;
    }

    /** Client. */
    @Nullable
    public AbstractVehicle load(Level level) {
        return level.getEntity(loadId) instanceof AbstractVehicle vehicle ? vehicle : null;
    }

    public float at(int axis) {
        return at[axis];
    }

    public boolean moving() {
        return speed[BRIDGE] != 0 || speed[TROLLEY] != 0 || speed[HOIST] != 0;
    }

    /** Of the full speed, 0..1. */
    public float rate(int axis) {
        return Math.abs(speed[axis]) / SPEED[axis];
    }

    /** kg, either side. */
    public float mass() {
        return mass;
    }

    public boolean loaded() {
        return mass > 0;
    }

    public boolean powered() {
        return pace == 1;
    }

    public boolean steeredBy(UUID player) {
        return player.equals(operator);
    }

    /** False: someone else steers. */
    public boolean take(UUID player) {
        if (operator != null && !operator.equals(player)) {
            return false;
        }
        if (operator == null) {
            job.reset();
            changed = true;
        }
        operator = player;
        silence = 0;
        return true;
    }

    public Mode mode() {
        return mode;
    }

    public void mode(Mode mode) {
        changed |= mode != this.mode;
        this.mode = mode;
        job.reset();
    }

    public Report report() {
        return report;
    }

    void report(Report report) {
        changed |= report != this.report;
        this.report = report;
    }

    void goal(int axis, float to) {
        changed |= Float.compare(goal[axis], to) != 0;
        goal[axis] = to;
    }

    void halt() {
        for (int axis = 0; axis < 3; axis++) {
            goal(axis, Float.NaN);
        }
        steer(0, 0, 0);
    }

    /** Lowering, and what goes down stands. */
    boolean landed() {
        return wish[HOIST] > 0 && drive[HOIST] == 0;
    }

    boolean lowest() {
        return at[HOIST] == HIGH[HOIST];
    }

    /** Of the hook from plumb, blocks. */
    double stray(Vec3 middle, Direction lift) {
        return hook.position() == null ? 0 : hook.position().subtract(top(middle, lift)).horizontalDistance();
    }

    /** -1, 0, 1 each. */
    public void steer(int bridge, int trolley, int hoist) {
        wish[BRIDGE] = Integer.signum(bridge);
        wish[TROLLEY] = Integer.signum(trolley);
        wish[HOIST] = Integer.signum(hoist);
    }

    public void leave() {
        operator = null;
        steer(0, 0, 0);
        changed = true;
    }

    /** Picks up or sets down. */
    public CraneHook.Refusal grab(ServerLevel level, Direction lift) {
        CraneHook.Refusal refusal = swap(level, lift);
        if (refusal == CraneHook.Refusal.NONE) {
            RailSounds.at(level, pads(), RailSounds.SLING);
        }
        return refusal;
    }

    private CraneHook.Refusal swap(ServerLevel level, Direction lift) {
        if (hook.loaded()) {
            letGo();
            return CraneHook.Refusal.NONE;
        }
        if (hook.position() == null) {
            return CraneHook.Refusal.NOTHING;
        }
        if (missile.loaded()) {
            boolean done = missile.set(level, pads());
            changed |= done;
            return done ? CraneHook.Refusal.NONE : CraneHook.Refusal.NO_ROOM;
        }
        if (clearance(level, lift) > GRASP) {
            boolean done = missile.pick(level, pads(), Vec3.atLowerCornerOf(lift.getClockWise().getNormal()));
            changed |= done;
            return done ? CraneHook.Refusal.NONE : CraneHook.Refusal.NOTHING;
        }
        AbstractVehicle vehicle = hook.under(level);
        CraneHook.Refusal refusal = hook.pick(level, CAPACITY);
        if (refusal == CraneHook.Refusal.NONE) {
            rise = rise(vehicle, lift);
            hook.sling(SLING + rise);
        }
        return refusal;
    }

    @Nullable
    public AbstractVehicle load() {
        return hook.load();
    }

    /** Server, before the level's physics step. {@code pace}: share of the full speed. */
    public void tick(ServerLevel level, Vec3 middle, Direction lift, float pace) {
        if (operator != null && ++silence > SILENCE) {
            leave();
        }
        if (operator == null && mode != Mode.HAND) {
            job.tick(level, middle, lift);
        }
        changed |= pace != this.pace;
        this.pace = pace;
        for (int axis = 0; axis < 3; axis++) {
            int now = axis == HOIST && wish[axis] > 0 && stands(level, lift) ? 0 : wish[axis];
            changed |= now != drive[axis];
            drive[axis] = now;
        }
        if (drive[HOIST] == 0 && wish[HOIST] > 0) {
            speed[HOIST] = 0;
            if (aloft) {
                aloft = false;
                RailSounds.at(level, pads(), RailSounds.LOAD_DOWN);
            }
        }
        aloft = loaded() && (aloft || speed[HOIST] < 0);
        advance();
        hook.tick(level, top(middle, lift), ROPE + at[HOIST], CAPACITY);
        float now = (float) (hook.mass() + missile.mass());
        int id = hook.load() == null ? -1 : hook.load().getId();
        changed |= id != loadId || moving() && level.getGameTime() % RESEND == 0;
        mass = now;
        loadId = id;
    }

    /** Lowering on would pay out rope over a load, or push the pads into a roof. */
    private boolean stands(ServerLevel level, Direction lift) {
        return hook.loaded() ? hook.slack() > SLACK && hook.load() != null && hook.load().getDeltaMovement().y > -0.01
                : !missile.loaded() && clearance(level, lift) <= 0.03 || hook.position() != null && missile.stands(level, pads());
    }

    private Vec3 pads() {
        return hook.position().subtract(0, SLING, 0);
    }

    /** Pads over the roof below them. */
    private double clearance(ServerLevel level, Direction lift) {
        AbstractVehicle vehicle = hook.under(level);
        return vehicle == null ? Double.POSITIVE_INFINITY
                : hook.position().y - SLING - TowLinks.attachPoint(vehicle, TowMode.SLING).y - rise(vehicle, lift);
    }

    private static double rise(AbstractVehicle vehicle, Direction lift) {
        Vec3 eye = TowLinks.attachPoint(vehicle, TowMode.SLING);
        double rise = 0;
        for (int side = -1; side <= 1; side += 2) {
            for (int k = -2; k <= 2; k++) {
                Vec3 foot = eye.relative(lift, side * PAD_X).relative(lift.getClockWise(), k * PAD_Z / 2);
                for (OBB box : vehicle.getOBBs()) {
                    Vec3 roof = box.clip(foot.add(0, 8, 0), foot);
                    rise = roof == null ? rise : Math.max(rise, roof.y - eye.y);
                }
            }
        }
        return rise;
    }

    public void tickClient(Level level, Vec3 middle, Direction lift) {
        advance();
        Vec3 from = top(middle, lift);
        AbstractVehicle load = load(level);
        hook.swing(from, ROPE + at[HOIST]);
        Vec3 line = (load == null ? hook.position() : TowLinks.attachPoint(load, TowMode.SLING)).subtract(from);
        double across = along(line, lift), beside = along(line, lift.getClockWise());
        leanBefore[0] = lean[0];
        leanBefore[1] = lean[1];
        lean[0] = (float) Math.atan2(across, -line.y);
        lean[1] = (float) Math.asin(Mth.clamp(beside / Math.max(line.length(), 0.1), -1, 1));
    }

    private static double along(Vec3 line, Direction way) {
        return line.x * way.getStepX() + line.z * way.getStepZ();
    }

    /** Where the rope leaves the drum. */
    private Vec3 top(Vec3 middle, Direction lift) {
        return middle.relative(lift, at[TROLLEY]).relative(lift.getClockWise(), at[BRIDGE]).add(0, TOP, 0);
    }

    private void advance() {
        for (int axis = 0; axis < 3; axis++) {
            before[axis] = at[axis];
            float off = goal[axis] - at[axis];
            if (Math.abs(off) < CLOSE && Math.abs(speed[axis]) < CLOSE) {
                at[axis] = goal[axis];
                speed[axis] = 0;
                continue;
            }
            float want = Float.isNaN(off) ? drive[axis] * SPEED[axis] * pace
                    : Math.signum(off) * Math.min(SPEED[axis] * pace, Math.min(Math.abs(off), Mth.sqrt(GAIN * Math.abs(off))));
            float v = speed[axis] + Mth.clamp(want - speed[axis], -GAIN, GAIN);
            float left = v > 0 ? high(axis) - at[axis] : at[axis] - LOW[axis];
            float most = Mth.sqrt(2 * GAIN * Math.max(0, left));
            v = Mth.clamp(v, -most, most);
            at[axis] = Mth.clamp(at[axis] + v, LOW[axis], high(axis));
            speed[axis] = at[axis] == before[axis] ? 0 : v;
        }
    }

    public boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    /** Owner unloaded. */
    public void unload() {
        hook.unload();
    }

    /** Owner gone. */
    public void drop(Level level) {
        letGo();
        if (hook.position() != null) {
            missile.drop(level, pads());
        }
    }

    private void letGo() {
        hook.release();
        rise = 0;
        hook.sling(SLING);
    }

    /** To the client. */
    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = place(registries);
        for (int axis = 0; axis < 3; axis++) {
            tag.putFloat("speed" + axis, speed[axis]);
            tag.putInt("drive" + axis, drive[axis]);
            tag.putFloat("goal" + axis, goal[axis]);
        }
        tag.putFloat("pace", pace);
        tag.putByte("report", (byte) report.ordinal());
        tag.putInt("load", loadId);
        tag.putFloat("mass", mass);
        if (operator != null) {
            Nbt.putUUID(tag, "operator", operator);
        }
        return tag;
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        place(tag, registries);
        for (int axis = 0; axis < 3; axis++) {
            speed[axis] = tag.getFloat("speed" + axis);
            drive[axis] = tag.getInt("drive" + axis);
            goal[axis] = tag.getFloat("goal" + axis);
        }
        pace = tag.getFloat("pace");
        report = Report.values()[tag.getByte("report")];
        loadId = tag.getInt("load");
        mass = tag.getFloat("mass");
        operator = Nbt.hasUUID(tag, "operator") ? Nbt.getUUID(tag, "operator") : null;
    }

    /** To disk. */
    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider registries) {
        CompoundTag tag = place(registries);
        tag.put("hook", hook.save());
        tag.putDouble("rise", rise);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider registries, CompoundTag tag) {
        place(tag, registries);
        for (int axis = 0; axis < 3; axis++) {
            before[axis] = at[axis];
        }
        hook.load(tag.getCompound("hook"));
        rise = tag.getDouble("rise");
        hook.sling(SLING + rise);
    }

    private CompoundTag place(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("missile", missile.save(registries));
        tag.putInt("bays", bays);
        tag.putByte("mode", (byte) mode.ordinal());
        for (int axis = 0; axis < 3; axis++) {
            tag.putFloat("at" + axis, at[axis]);
        }
        return tag;
    }

    private void place(CompoundTag tag, HolderLookup.Provider registries) {
        missile.load(tag.getCompound("missile"), registries);
        bays = Math.max(1, tag.getInt("bays"));
        mode = Mode.values()[tag.getByte("mode")];
        for (int axis = 0; axis < 3; axis++) {
            at[axis] = Mth.clamp(tag.getFloat("at" + axis), LOW[axis], high(axis));
        }
    }
}

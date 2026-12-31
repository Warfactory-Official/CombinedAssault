package com.wf.combinedassault.crane;

import com.wf.combinedassault.dynamics.part.PartClipTracks;
import com.wf.combinedassault.tow.CraneHook;
import com.wf.combinedassault.tow.MissileSling;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowMode;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.RotatableUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.Locale;
import com.wf.wflib.core.api.Turn;

/** Boom on a vehicle: slew, boom angle, extension, rope. A load it cannot bear is refused; it never tips. */
public final class BoomCrane {

    private static final float TICK = 1 / 20F;
    /** Most the carrier may lean to lift, cosine. */
    private static final float UPRIGHT = Mth.cos(6 * Mth.DEG_TO_RAD);
    private static final double STANDING = 0.01;
    private static final int SLEW = 0, LUFF = 1, EXTEND = 2, HOIST = 3;
    /** Hook block's bottom under its axle. */
    private static final double BLOCK = 0.5;
    /** Ticks without a word from the operator. */
    private static final int SILENCE = 15;
    private static final int TELL_EVERY = 20, LOOK_EVERY = 10;

    /** Degrees, boom up positive; blocks. */
    public record Pose(float slew, float luff, double extension, double rope) {
    }

    private final AbstractVehicle vehicle;
    private final BoomCraneData data;
    private final BoomGeometry geometry;
    private final PartUnit<?> operator;
    private final RotatableUnit<?> slewPart;
    private final RotatableUnit<?> luffPart;
    @Nullable
    private final RotatableUnit<?> levelPart;
    @Nullable
    private final SwitchableUnit<?> outriggers;
    @Nullable
    private final SwitchableUnit<?> unfold;
    private CraneHook hook;
    private final MissileSling sling;
    private double extension, extensionO;
    private double rope, ropeO;
    private boolean stowed;
    private boolean supported;
    private boolean homing;
    /** -1..1: slew right, boom up, extend, hoist up. */
    private final float[] wanted = new float[4];
    private final float[] eased = new float[4];
    private int silence;
    private int toldAt = -TELL_EVERY;
    @Nullable
    private BoomCraneState sent;
    /** Client. */
    @Nullable
    private BoomCraneState state;
    @Nullable
    private Vec3 hookO, hookAt;

    /** {@code before}: this vehicle's crane until its parts were rebuilt. */
    public BoomCrane(AbstractVehicle vehicle, BoomCraneData data, @Nullable BoomCrane before) {
        this.vehicle = vehicle;
        this.data = data;
        geometry = new BoomGeometry(data, vehicle);
        operator = part(data.operator);
        slewPart = (RotatableUnit<?>) part(data.slew.part);
        luffPart = (RotatableUnit<?>) part(data.luff.part);
        levelPart = data.level == null ? null : (RotatableUnit<?>) part(data.level.node);
        outriggers = data.outriggers == null ? null : (SwitchableUnit<?>) part(data.outriggers.part);
        unfold = data.unfold == null ? null : (SwitchableUnit<?>) part(data.unfold);
        if (before == null) {
            hook = new CraneHook(data.hook.sling, vehicle);
            sling = new MissileSling();
            rope = ropeO = data.winch.rope[0];
            stowed = data.hook.stow;
        } else {
            hook = before.hook;
            hook.sling(data.hook.sling);
            sling = before.sling;
            extension = extensionO = before.extension;
            rope = ropeO = before.rope;
            stowed = before.stowed;
            state = before.state;
        }
    }

    private PartUnit<?> part(String id) {
        return vehicle.getPartUnit(id).orElseThrow(() -> new IllegalArgumentException(vehicle.getVehicleId() + ": no crane part " + id));
    }

    public BoomCraneData data() {
        return data;
    }

    public BoomGeometry geometry() {
        return geometry;
    }

    public void crossed(Turn turn) {
        hook.crossed(turn);
        if (hookAt != null) {
            hookAt = turn.point(hookAt);
            hookO = hookO == null ? null : turn.point(hookO);
        }
    }

    public CraneHook hook() {
        return hook;
    }

    public MissileSling sling() {
        return sling;
    }

    /** Turned by the crane. */
    public boolean turns(PartUnit<?> part) {
        return part == slewPart || part == luffPart || part == levelPart;
    }

    public boolean stowed() {
        return stowed;
    }

    public boolean supported() {
        return supported;
    }

    public Pose pose(float partialTick) {
        return new Pose(slewPart.getViewYRot(partialTick), -luffPart.getViewXRot(partialTick),
                Mth.lerp(partialTick, extensionO, extension), Mth.lerp(partialTick, ropeO, rope));
    }

    private Vector3f tip(Pose p) {
        return geometry.at(data.hook.tip, p);
    }

    /** Where the rope leaves the boom, world. */
    public Vec3 tip() {
        return TowLinks.worldPoint(vehicle, new Vec3(tip(pose(1))));
    }

    private Vec3 pads() {
        Vec3 at = hook.position() == null ? tip().subtract(0, rope, 0) : hook.position();
        return at.subtract(0, data.hook.sling, 0);
    }

    /** Along a hanging missile, vehicle frame: across the boom. */
    public Vector3f across(Pose p) {
        return geometry.frame(data.hook.tip, p).transformDirection(new Vector3f(1, 0, 0));
    }

    /** Either side. */
    @Nullable
    public AbstractVehicle load() {
        return vehicle.level().isClientSide()
                ? state != null && vehicle.level().getEntity(state.load()) instanceof AbstractVehicle load ? load : null
                : hook.load();
    }

    private boolean loaded() {
        return sling.loaded() || (vehicle.level().isClientSide() ? state != null && state.load() >= 0 : hook.loaded());
    }

    /** kg on the hook, either side. */
    public double mass() {
        AbstractVehicle load = load();
        return sling.mass() + (load == null ? 0 : load.physicsEngine.mass);
    }

    /** kg at this pose as the carrier stands. */
    public double capacity(Pose p) {
        double rated = data.rated(geometry.reach(tip(p)));
        return data.outriggers == null || supported ? rated : rated * data.outriggers.without;
    }

    public double reach() {
        return geometry.reach(tip(pose(1)));
    }

    /** Boom foot to tip. */
    public double length() {
        Pose pose = pose(1);
        return geometry.at(data.hook.tip, pose).distance(geometry.at(data.luff.part, pose));
    }

    /** Outriggers, 0 in .. 1 down. */
    public float legs() {
        return outriggers == null ? 0 : vehicle.clipTracks().track(data.outriggers.part).progress(1);
    }

    /** Of the carrier, degrees: to its right, ahead. */
    public Vec2 lean() {
        return new Vec2(vehicle.getZRot(), vehicle.getXRot());
    }

    /** Outriggers run out and every sole over ground. */
    private boolean stands() {
        if (outriggers == null || !outriggers.isOn() || legs() < 1) {
            return false;
        }
        for (String foot : data.outriggers.feet) {
            Vec3 sole = vehicle.hits().origin(vehicle.hits().model().indexOf(foot));
            HitResult ground = vehicle.level().clip(new ClipContext(sole.add(0, 0.5, 0), sole.subtract(0, data.outriggers.reach, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (ground.getType() == HitResult.Type.MISS) {
                return false;
            }
        }
        return true;
    }

    private boolean folded() {
        return slewPart.getYRot() == 0 && luffPart.getXRot() == 0 && extension == 0;
    }

    /** In the travel pose. */
    private boolean packed() {
        return folded() && (stowed || !data.hook.stow && rope == data.winch.rope[0]);
    }

    private boolean rigged() {
        return outriggers != null && outriggers.isOn() || unfold != null && unfold.isOn();
    }

    private boolean unfolded() {
        if (unfold == null) {
            return true;
        }
        PartClipTracks.Track track = vehicle.clipTracks().track(data.unfold);
        return unfold.isOn() && track.progress(1) == 1;
    }

    /** Most the carrier may drive now, blocks per tick; 0: held. */
    public float speedLimit() {
        if (packed() && !rigged()) {
            return Float.MAX_VALUE;
        }
        return rigged() || mass() > data.rated(reach()) * data.travel.load ? 0 : data.travel.speed;
    }

    /** {@code part} must stay as it is. */
    public boolean locks(PartUnit<?> part) {
        return (part == outriggers || part == unfold) && (!packed() || !standing());
    }

    private boolean standing() {
        return vehicle.getDeltaMovement().horizontalDistance() <= STANDING;
    }

    public void steer(float slew, float luff, float extend, float hoist) {
        silence = 0;
        homing &= slew == 0 && luff == 0 && extend == 0 && hoist == 0;
        if (!homing) {
            wanted[SLEW] = slew;
            wanted[LUFF] = luff;
            wanted[EXTEND] = extend;
            wanted[HOIST] = hoist;
        }
    }

    /** Sets up, or brings boom and hook home and packs up. Null: under way; else the refusal. */
    @Nullable
    public Component toggleOutriggers() {
        if (loaded()) {
            return Component.translatable("vehicle.combinedassault.crane.loaded");
        }
        if (rigged() || !packed()) {
            homing = true;
            return null;
        }
        if (!standing()) {
            return Component.translatable("vehicle.combinedassault.crane.outriggers_locked");
        }
        rig(true);
        return null;
    }

    private void rig(boolean out) {
        if (outriggers != null) {
            outriggers.setOn(out);
        }
        if (unfold != null) {
            unfold.setOn(out);
        }
    }

    /** Server, before the level's physics step. */
    public void tick(ServerLevel level) {
        if (vehicle.isDestroyed()) {
            if (loaded()) {
                drop();
                sync();
            }
            return;
        }
        if (++silence > SILENCE && !homing) {
            Arrays.fill(wanted, 0);
        }
        if (stowed && !homing && !wakes()) {
            if ((supported || rigged()) && vehicle.tickCount % LOOK_EVERY == 0) {
                supported = stands();
                sync();
            }
            return;
        }
        extensionO = extension;
        ropeO = rope;
        supported = stands();
        if (homing) {
            home();
        }
        if (stowed) {
            return;
        }
        Pose pose = turn(pose(1));
        slewPart.setYAimRot(pose.slew);
        luffPart.setXAimRot(-pose.luff);
        if (levelPart != null) {
            levelPart.setXAimRot(-Math.min(pose.luff * data.level.share, data.level.max));
        }
        pose = hoist(level, extend(pose));
        extension = pose.extension;
        rope = pose.rope;
        hook.tick(level, TowLinks.worldPoint(vehicle, new Vec3(tip(pose))), rope, capacity(pose));
        if (data.hook.stow && !loaded() && folded() && wanted[HOIST] > 0 && rope == data.winch.rope[0]) {
            stow();
        }
        sync();
    }

    /** Steered out of the travel pose. */
    private boolean wakes() {
        if (wanted[HOIST] >= 0 && wanted[SLEW] == 0 && wanted[LUFF] <= 0 && wanted[EXTEND] <= 0) {
            return false;
        }
        if (!unfolded()) {
            tell(Component.translatable("vehicle.combinedassault.crane.folded"));
            return false;
        }
        stowed = false;
        return true;
    }

    private void stow() {
        stowed = true;
        hook = new CraneHook(data.hook.sling, vehicle);
        Arrays.fill(wanted, 0);
        Arrays.fill(eased, 0);
    }

    /** Hook up and boom in, then round, then down. */
    private void home() {
        if (packed()) {
            homing = false;
            Arrays.fill(wanted, 0);
            rig(false);
            return;
        }
        boolean in = extension == 0 && rope == data.winch.rope[0];
        boolean ahead = slewPart.getYRot() == 0;
        wanted[EXTEND] = extension > 0 ? -1 : 0;
        wanted[HOIST] = 1;
        wanted[SLEW] = in ? towards(slewHome(slewPart.getYRot()), data.slew) : 0;
        wanted[LUFF] = in && ahead ? towards(luffPart.getXRot(), data.luff) : 0;
    }

    private static float towards(float way, BoomCraneData.Turn turn) {
        return Math.signum(way) * Mth.clamp(Math.abs(way) / (turn.speed * turn.ease), 0.1F, 1);
    }

    private float slewHome(float slew) {
        return slewPart.getYRotMax() - slewPart.getYRotMin() >= 360 ? Mth.wrapDegrees(-slew) : -slew;
    }

    private float ease(int axis, float seconds) {
        return eased[axis] = Mth.approach(eased[axis], wanted[axis], TICK / seconds);
    }

    private Pose turn(Pose pose) {
        float slew = ease(SLEW, data.slew.ease) * data.slew.speed * TICK;
        float luff = ease(LUFF, data.luff.ease) * data.luff.speed * TICK;
        if (homing) {
            float way = slewHome(pose.slew);
            slew = Math.abs(slew) > Math.abs(way) ? way : slew;
        }
        float to = RotatableUnit.clampYaw(pose.slew + slew, slewPart.getYRotMin() - slewPart.ySelfRot, slewPart.getYRotMax() - slewPart.ySelfRot);
        float floor = slew == 0 ? 0 : data.floor(Mth.wrapDegrees(to));
        if (pose.luff < floor) {
            return attempt(pose, new Pose(pose.slew, Math.min(floor, pose.luff + data.luff.speed * TICK), pose.extension, pose.rope), LUFF);
        }
        pose = attempt(pose, new Pose(pose.slew, Mth.clamp(pose.luff + luff, Math.max(0, -luffPart.getXRotMax()), -luffPart.getXRotMin()),
                pose.extension, pose.rope), LUFF);
        return attempt(pose, new Pose(to, pose.luff, pose.extension, pose.rope), SLEW);
    }

    private Pose extend(Pose pose) {
        if (data.telescope == null) {
            return pose;
        }
        double step = ease(EXTEND, data.slew.ease) * data.telescope.speed * TICK;
        return attempt(pose, new Pose(pose.slew, pose.luff, Mth.clamp(pose.extension + step, 0, data.extension()), pose.rope), EXTEND);
    }

    private Pose hoist(ServerLevel level, Pose pose) {
        double step = -ease(HOIST, data.slew.ease) * data.winch.speed * TICK * (loaded() ? 1 : 2);
        if (step > 0 && lies(level)) {
            eased[HOIST] = 0;
            return pose;
        }
        return attempt(pose, new Pose(pose.slew, pose.luff, pose.extension, Mth.clamp(pose.rope + step, data.winch.rope[0], data.winch.rope[1])), HOIST);
    }

    /** Hook, or what is on it, already rests on something. */
    private boolean lies(ServerLevel level) {
        if (hook.loaded()) {
            return hook.slack() > 0.05 && hook.load() != null && hook.load().getDeltaMovement().y > -0.01;
        }
        if (hook.position() == null) {
            return false;
        }
        if (data.hook.missiles && sling.stands(level, pads())) {
            return true;
        }
        if (sling.loaded()) {
            return false;
        }
        AbstractVehicle under = hook.under(level);
        Vec3 at = hook.position();
        return under != null && at.y - BLOCK <= TowLinks.attachPoint(under, TowMode.SLING).y
                || level.clip(new ClipContext(at, at.subtract(0, BLOCK, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty())).getType() != HitResult.Type.MISS;
    }

    /** {@code next} unless it takes the load past the chart, the boom under its clearance or the hook into the carrier; the way back always works. */
    private Pose attempt(Pose pose, Pose next, int axis) {
        if (geometry.reach(tip(next)) > geometry.reach(tip(pose)) + 1.0e-4 && mass() > capacity(next)) {
            eased[axis] = 0;
            tell(Component.translatable("vehicle.combinedassault.crane.overload"));
            return pose;
        }
        if (next.luff < pose.luff && next.luff < data.floor(Mth.wrapDegrees(next.slew)) || buried(next) > buried(pose) + 1.0e-4) {
            eased[axis] = 0;
            return pose;
        }
        return next;
    }

    /** Depth of hook block or load in the carrier's boxes, blocks. */
    private double buried(Pose p) {
        Vector3f tip = tip(p);
        double low = tip.y - p.rope - (loaded() ? data.hook.sling : BLOCK);
        double depth = 0;
        for (double[] box : data.keepOut) {
            if (tip.x > box[0] && tip.x < box[3] && tip.z > box[2] && tip.z < box[5]) {
                depth = Math.max(depth, box[4] - low);
            }
        }
        return depth;
    }

    private void tell(Component message) {
        if (operator.getOwner() instanceof ServerPlayer player && vehicle.tickCount - toldAt >= TELL_EVERY) {
            toldAt = vehicle.tickCount;
            player.displayClientMessage(message, true);
        }
    }

    /** Lets go, else takes what is under the hook. Null: done; else the refusal. */
    @Nullable
    public Component swap(ServerLevel level) {
        if (hook.position() == null) {
            return refusal(CraneHook.Refusal.NOTHING);
        }
        if (hook.loaded()) {
            hook.release();
            return null;
        }
        if (sling.loaded()) {
            return sling.set(level, pads()) ? null : refusal(CraneHook.Refusal.NO_ROOM);
        }
        if (vehicle.rotYXZShared().transform(new Vector3f(0, 1, 0)).y < UPRIGHT) {
            return Component.translatable("vehicle.combinedassault.crane.tilted");
        }
        Pose pose = pose(1);
        double capacity = capacity(pose);
        if (data.hook.missiles && sling.pick(level, pads(), vehicle.relativeRotDirection(new Vec3(across(pose)), false))) {
            if (sling.mass() <= capacity) {
                return null;
            }
            sling.set(level, pads());
            return tooHeavy();
        }
        CraneHook.Refusal refusal = hook.pick(level, capacity);
        if (refusal == CraneHook.Refusal.NONE) {
            double taut = tip().distanceTo(TowLinks.attachPoint(hook.load(), TowMode.SLING)) - data.hook.sling;
            rope = ropeO = Mth.clamp(taut, data.winch.rope[0], data.winch.rope[1]);
            return null;
        }
        return refusal == CraneHook.Refusal.TOO_HEAVY ? tooHeavy() : refusal(refusal);
    }

    private Component tooHeavy() {
        return supported || data.outriggers == null ? refusal(CraneHook.Refusal.TOO_HEAVY)
                : Component.translatable("vehicle.combinedassault.crane.unsupported");
    }

    private static Component refusal(CraneHook.Refusal refusal) {
        return Component.translatable("rail.combinedassault.crane." + refusal.name().toLowerCase(Locale.ROOT));
    }

    public BoomCraneState state() {
        AbstractVehicle load = hook.load();
        return new BoomCraneState(vehicle.getId(), (float) extension, (float) rope, stowed, supported, load == null ? -1 : load.getId(), sling.save(vehicle.registryAccess()));
    }

    private void sync() {
        BoomCraneState now = state();
        if (!now.equals(sent)) {
            sent = now;
            PacketDistributor.sendToPlayersTrackingEntity(vehicle, now);
        }
    }

    /** Client. */
    public void accept(BoomCraneState next) {
        if (state == null) {
            extension = extensionO = next.extension();
            rope = ropeO = next.rope();
        }
        state = next;
        supported = next.supported();
        sling.load(next.missile(), vehicle.registryAccess());
        if (stowed && !next.stowed()) {
            hook = new CraneHook(data.hook.sling, vehicle);
            hookO = hookAt = null;
        }
        stowed = next.stowed();
    }

    public void clientTick() {
        extensionO = extension;
        ropeO = rope;
        if (state == null || stowed) {
            return;
        }
        if (data.telescope != null) {
            extension = follow(extension, state.extension(), data.telescope.speed);
        }
        rope = follow(rope, state.rope(), 2 * data.winch.speed);
        hook.swing(tip(), rope);
        hookO = hookAt == null ? hook.position() : hookAt;
        hookAt = hook.position();
    }

    /** At its own pace, faster the farther behind. */
    private static double follow(double at, double to, double speed) {
        double way = to - at;
        return Math.abs(way) < 1.0e-3 ? to : at + Math.signum(way) * Math.min(Math.abs(way), Math.max(speed * TICK, Math.abs(way) * 0.3));
    }

    /** Client: the empty hook, world. */
    @Nullable
    public Vec3 hookAt(float partialTick) {
        return hookAt == null ? null : hookO.lerp(hookAt, partialTick);
    }

    public void drop() {
        hook.release();
        if (sling.loaded()) {
            sling.drop(vehicle.level(), pads());
        }
    }

    public boolean worksIt(Player player) {
        return operator.getOwner() == player;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("extension", extension);
        tag.putDouble("rope", rope);
        tag.putBoolean("stowed", stowed);
        tag.put("hook", hook.save());
        tag.put("sling", sling.save(registries));
        return tag;
    }

    /** After the parts. */
    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        extension = extensionO = tag.getDouble("extension");
        rope = ropeO = tag.getDouble("rope");
        stowed = tag.getBoolean("stowed");
        hook.load(tag.getCompound("hook"));
        sling.load(tag.getCompound("sling"), registries);
    }
}

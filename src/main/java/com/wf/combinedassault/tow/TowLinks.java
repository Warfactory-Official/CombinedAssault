package com.wf.combinedassault.tow;

import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.GroundVehicle;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import com.wf.wflib.platform.nbt.Nbt;

/** Couples vehicles + persists across reload. Towed vehicle holds the link (names its tractor) => train is a chain, walkable front-to-back by {@link TowSolver}. */
public final class TowLinks {

    private static final String TAG_TRACTOR = "TowTractor";
    private static final String TAG_HITCH = "TowHitch";
    private static final String TAG_MODE = "TowMode";
    private static final String TAG_CABLE = "TowCable";
    private static final String TAG_CHUNK = "TowTractorChunk";

    /** No chunk recorded => timeout always runs. */
    private static final long UNKNOWN_CHUNK = Long.MIN_VALUE;

    /** Blocks. */
    public static final double COUPLE_REACH = 3.5;

    /** Cable paid out = distance at couple time (no slack to swing on), floored here, capped by the hitch's {@code cable_length}. */
    static final double MIN_CABLE = 3.0;

    /** Retry period, ticks. */
    private static final int RELINK_INTERVAL = 10;

    /** Giveup horizon, ticks; counts only while the tractor's chunk holds loaded entities. */
    private static final int RELINK_TIMEOUT = 20 * 60;

    /** Towed vehicles per level; what the solve iterates. Copy-on-write: step threads read, any thread couples. */
    private static final Map<Level, List<AbstractVehicle>> TOWED = new ConcurrentHashMap<>();

    private TowLinks() {
    }

    /** Waiting for its tractor: from a save load, or the tractor's chunk unloading first. */
    public static final class Pending {

        public final UUID tractor;
        public final String hitch;
        public final TowMode mode;
        public final double cable;
        /** Tractor's chunk as last seen; timeout runs only while it holds loaded entities. */
        final long chunk;
        public int ticks;
        int attempts;

        Pending(UUID tractor, String hitch, TowMode mode, double cable, long chunk) {
            this.tractor = tractor;
            this.hitch = hitch;
            this.mode = mode;
            this.cable = cable;
            this.chunk = chunk;
        }

    }

    // ---------------------------------------------------------------- geometry

    /** Vehicle-frame point -> world; same transform as seat placement (pivot = {@code centerOffset}). */
    public static Vec3 worldPoint(AbstractVehicle vehicle, Vec3 offset) {
        Vector3f rotated = vehicle.rotYXZ().transform(offset.subtract(vehicle.centerOffset).toVector3f());
        return vehicle.position().add(vehicle.centerOffset).add(rotated.x, rotated.y, rotated.z);
    }

    public static Vec3 hitchPoint(AbstractVehicle tractor, HitchInfo hitch) {
        return worldPoint(tractor, hitch.at(tractor, 1));
    }

    public static Vec3 couplingPoint(AbstractVehicle towed) {
        return worldPoint(towed, towed.towing.towable.offset);
    }

    /** Sling eye: top centre of the main hull box, own frame. */
    public static Vec3 slingOffset(AbstractVehicle towed) {
        VehicleCubeOBB main = towed.getMainCubeOBB();
        return main == null ? Vec3.ZERO : main.offset().add(0, main.obb().extents().y, 0);
    }

    /** Sling legs per load: top corners of the main hull box, inset. */
    public static final int SLING_LEGS = 4;

    private static final double SLING_INSET = 0.85;

    /** Leg {@code i} eye, own frame: hull top corner. */
    public static Vec3 slingLegOffset(AbstractVehicle towed, int i) {
        VehicleCubeOBB main = towed.getMainCubeOBB();
        if (main == null) {
            return Vec3.ZERO;
        }
        Vector3f e = main.obb().extents();
        return main.offset().add((i & 1) == 0 ? e.x * SLING_INSET : -e.x * SLING_INSET, e.y,
                (i & 2) == 0 ? e.z * SLING_INSET : -e.z * SLING_INSET);
    }

    /** Leg length hanging the load level at the single-rope drop: {@code sqrt(cable^2 + run^2)}, run = corner's horizontal distance from the top-centre eye. */
    public static double slingLegLength(AbstractVehicle towed, double cable, int i) {
        Vec3 run = slingLegOffset(towed, i).subtract(slingOffset(towed));
        return Math.sqrt(cable * cable + run.x * run.x + run.z * run.z);
    }

    /** Where this mode's rope or joint meets the towed vehicle. */
    public static Vec3 attachPoint(AbstractVehicle towed, TowMode mode) {
        return mode == TowMode.SLING ? worldPoint(towed, slingOffset(towed)) : couplingPoint(towed);
    }

    /** Where {@code hitch} takes hold of the towed vehicle. */
    public static Vec3 attachPoint(AbstractVehicle towed, HitchInfo hitch, TowMode mode) {
        return hitch.recovery ? worldPoint(towed, recoveryEye(towed)) : attachPoint(towed, mode);
    }

    public static Vec3 recoveryEye(AbstractVehicle towed) {
        if (towed.towing.towable.liftEye != null) {
            return towed.towing.towable.liftEye;
        }
        VehicleCubeOBB main = towed.getMainCubeOBB();
        Vector3f e = main.obb().extents();
        return main.offset().add(0, -e.y, e.z + LIFT_GAP);
    }

    /** Wheels left on the ground with the nose lifted. */
    public static Vec3 recoveryAxle(AbstractVehicle towed) {
        VehicleCubeOBB main = towed.getMainCubeOBB();
        double middle = towed.getSuspensionUnits().stream().mapToDouble(u -> u.getPivotOffset().z).average().orElse(0);
        return new Vec3(0, 0, towed.getSuspensionUnits().stream().mapToDouble(u -> u.getPivotOffset().z).filter(z -> z < middle - 0.1)
                .average().orElse(main.offset().z - main.obb().extents().z * REAR_WHEELS));
    }

    private static final double REAR_WHEELS = 0.55;

    /** Bumper corners swing clear of the crossbar up to the shipped underlift's {@code yaw_limit}. */
    private static final double LIFT_GAP = 0.35;

    /** Joint may stand this far from the bumper in height at coupling; more => underlift not lowered. */
    private static final double RECOVERY_RISE = 0.5;

    // ---------------------------------------------------------------- state

    public static boolean isTowed(AbstractVehicle vehicle) {
        return vehicle.towLink() != null;
    }

    @Nullable
    public static AbstractVehicle tractorOf(AbstractVehicle vehicle) {
        TowLink link = vehicle.towLink();
        return link == null ? null : link.tractor();
    }

    /** Direct only; unordered. */
    public static List<AbstractVehicle> towedBy(AbstractVehicle tractor) {
        List<AbstractVehicle> index = TOWED.get(tractor.level());
        if (index == null || index.isEmpty()) {
            return List.of();
        }
        List<AbstractVehicle> out = new ArrayList<>(1);
        for (AbstractVehicle towed : index) {
            if (tractorOf(towed) == tractor) {
                out.add(towed);
            }
        }
        return out;
    }

    public static boolean tows(AbstractVehicle tractor) {
        List<AbstractVehicle> index = TOWED.get(tractor.level());
        if (index != null) {
            for (AbstractVehicle towed : index) {
                if (tractorOf(towed) == tractor) {
                    return true;
                }
            }
        }
        return false;
    }

    public static AbstractVehicle head(AbstractVehicle vehicle) {
        AbstractVehicle at = vehicle;
        for (int guard = 0; guard < 16; guard++) {
            AbstractVehicle tractor = tractorOf(at);
            if (tractor == null) {
                return at;
            }
            at = tractor;
        }
        return at;
    }

    public static List<AbstractVehicle> train(AbstractVehicle head) {
        List<AbstractVehicle> out = new ArrayList<>(2);
        collect(head, out);
        return out;
    }

    private static void collect(AbstractVehicle vehicle, List<AbstractVehicle> out) {
        if (out.size() >= 16 || out.contains(vehicle)) {
            return;
        }
        out.add(vehicle);
        for (AbstractVehicle towed : towedBy(vehicle)) {
            collect(towed, out);
        }
    }

    public static float loadBehind(AbstractVehicle tractor) {
        float mass = 0;
        for (AbstractVehicle towed : towedBy(tractor)) {
            mass += towed.physicsEngine.mass + loadBehind(towed);
        }
        return mass;
    }

    /** Joined by hitch / sling links only: hulls deliberately overlap (fifth-wheel: trailer nose over the tractor's rear axle) => no mutual push. A cable anywhere between => collide. */
    public static boolean overlaps(AbstractVehicle one, AbstractVehicle other) {
        return rigidAncestor(one, other) || rigidAncestor(other, one);
    }

    private static boolean rigidAncestor(AbstractVehicle towed, AbstractVehicle ancestor) {
        AbstractVehicle at = towed;
        for (int guard = 0; guard < 16; guard++) {
            TowLink link = at.towLink();
            if (link == null || link.mode() == TowMode.CABLE) {
                return false;
            }
            at = link.tractor();
            if (at == ancestor) {
                return true;
            }
        }
        return false;
    }

    /** Must not sleep: towed by a tractor that's moving, airborne, or gone. Tractor: its own motion decides (parked train stepped every tick otherwise). */
    public static boolean awake(AbstractVehicle vehicle) {
        TowLink link = vehicle.towLink();
        if (link == null) {
            return false;
        }
        AbstractVehicle tractor = link.tractor();
        return tractor.isRemoved() || tractor.getDeltaMovement().lengthSqr() > 1.0E-6
                || !tractor.onGround();
    }

    // ---------------------------------------------------------------- coupling

    /** Why a coupling attempt failed; {@link #NONE} = it didn't. */
    public enum Refusal {
        NONE,
        NOT_TOWABLE,
        WRONG_MODE,
        NOT_ACCEPTED,
        NOT_STOWED,
        TOO_HEAVY,
        OCCUPIED,
        ALREADY_TOWED,
        WOULD_LOOP,
        OUT_OF_REACH
    }

    /** Pure: tests eligibility without coupling. */
    public static Refusal check(AbstractVehicle tractor, AbstractVehicle towed, HitchInfo hitch,
                                TowMode mode, boolean checkReach) {
        TowableInfo towable = towed.towing.towable;
        boolean recovery = hitch.recovery && mode == TowMode.HITCH && towed instanceof GroundVehicle && !towed.balances()
                && towed.getMainCubeOBB() != null;
        if (!recovery && !towable.supports(mode)) {
            return towable.enabled ? Refusal.WRONG_MODE : Refusal.NOT_TOWABLE;
        }
        if (!hitch.supports(mode) || hitch.recovery && !recovery) {
            return Refusal.WRONG_MODE;
        }
        if (!recovery && !hitch.accepts(towed.getVehicleId().toString(), towable.tags)) {
            return Refusal.NOT_ACCEPTED;
        }
        if (!recovery && !stowed(towed)) {
            return Refusal.NOT_STOWED;
        }
        if (hitch.maxMass > 0 && towed.physicsEngine.mass + loadBehind(towed) > hitch.maxMass) {
            return Refusal.TOO_HEAVY;
        }
        if (isTowed(towed)) {
            return Refusal.ALREADY_TOWED;
        }
        if (occupant(tractor, hitch.id) != null) {
            return Refusal.OCCUPIED;
        }
        if (tractor == towed || head(tractor) == towed || tractor.level() != towed.level()) {
            return Refusal.WOULD_LOOP;
        }
        if (checkReach) {
            double reach = mode.rope() ? hitch.cableLength : COUPLE_REACH;
            Vec3 joint = hitchPoint(tractor, hitch);
            Vec3 eye = attachPoint(towed, hitch, mode);
            if (joint.distanceTo(eye) > reach || recovery && Math.abs(joint.y - eye.y) > RECOVERY_RISE) {
                return Refusal.OUT_OF_REACH;
            }
        }
        return Refusal.NONE;
    }

    /** {@code stowed_by} part off (or none). */
    public static boolean stowed(AbstractVehicle towed) {
        String id = towed.towing.towable.stowedBy;
        return id == null || towed.getPartUnit(id).map(p -> p instanceof SwitchableUnit<?> s && !s.isOn()).orElse(true);
    }

    @Nullable
    public static AbstractVehicle occupant(AbstractVehicle tractor, String hitchId) {
        for (AbstractVehicle towed : towedBy(tractor)) {
            TowLink link = towed.towLink();
            if (link != null && link.hitchId().equals(hitchId)) {
                return towed;
            }
        }
        return null;
    }

    /** Hangs towed off tractor's hitch; false => {@link #check} refused it. */
    public static boolean couple(AbstractVehicle tractor, AbstractVehicle towed, HitchInfo hitch,
                                 TowMode mode) {
        if (check(tractor, towed, hitch, mode, false) != Refusal.NONE) {
            return false;
        }
        double cable = mode == TowMode.CABLE ? Mth.clamp(hitchPoint(tractor, hitch).distanceTo(attachPoint(towed, hitch, mode)),
                MIN_CABLE, hitch.cableLength) : mode.rope() ? hitch.cableLength : 0;
        couple(tractor, towed, hitch, mode, cable);
        return true;
    }

    private static void couple(AbstractVehicle tractor, AbstractVehicle towed, HitchInfo hitch, TowMode mode, double cable) {
        TowLink link = new TowLink(tractor, hitch.id, mode, cable);
        towed.setTowLink(link);
        towed.setPendingTow(null);
        index(towed).add(towed);
        int index = tractor.towing.hitches.indexOf(hitch);
        towed.setTowTractorId(tractor.getId());
        towed.setTowHitch(index < 0 ? -1 : index * TowMode.COUNT + mode.ordinal());
        towed.setTowCable((float) cable);
    }

    /** No reposition/velocity reset: towed vehicle keeps wherever it is, moving at whatever it had. */
    public static boolean uncouple(AbstractVehicle towed) {
        if (towed.towLink() == null) {
            return false;
        }
        towed.setTowLink(null);
        towed.setTowTractorId(-1);
        towed.setTowHitch(-1);
        List<AbstractVehicle> index = TOWED.get(towed.level());
        if (index != null) {
            index.remove(towed);
        }
        return true;
    }

    /** Direct children only, not the whole train behind them. */
    public static void releaseAll(AbstractVehicle tractor) {
        for (AbstractVehicle towed : towedBy(tractor)) {
            uncouple(towed);
        }
    }

    /** Call when a vehicle leaves the level. */
    public static void detach(AbstractVehicle vehicle) {
        uncouple(vehicle);
        releaseAll(vehicle);
    }

    /** Chunk unload: this vehicle's own link is saved via NBT already; what it tows gets a {@link Pending} to wait for its return. */
    public static void unload(AbstractVehicle vehicle) {
        uncouple(vehicle);
        for (AbstractVehicle towed : towedBy(vehicle)) {
            TowLink link = towed.towLink();
            uncouple(towed);
            towed.setPendingTow(new Pending(vehicle.getUUID(), link.hitchId(), link.mode(), link.cable(),
                    ChunkPos.asLong(vehicle.blockPosition())));
        }
    }

    private static List<AbstractVehicle> index(AbstractVehicle vehicle) {
        return TOWED.computeIfAbsent(vehicle.level(), level -> new CopyOnWriteArrayList<>());
    }

    public static List<AbstractVehicle> towedIn(Level level) {
        List<AbstractVehicle> towed = TOWED.get(level);
        if (towed == null || towed.isEmpty()) {
            return List.of();
        }
        towed.removeIf(vehicle -> vehicle.isRemoved() || vehicle.level() != level
                || vehicle.towLink() == null);
        return towed;
    }

    public static void forget(Level level) {
        TOWED.remove(level);
    }

    // ---------------------------------------------------------------- persistence

    public static void save(AbstractVehicle vehicle, CompoundTag tag) {
        TowLink link = vehicle.towLink();
        if (link != null) {
            Nbt.putUUID(tag, TAG_TRACTOR, link.tractor().getUUID());
            tag.putString(TAG_HITCH, link.hitchId());
            tag.putString(TAG_MODE, link.mode().lowerName());
            tag.putDouble(TAG_CABLE, link.cable());
            tag.putLong(TAG_CHUNK, ChunkPos.asLong(link.tractor().blockPosition()));
            return;
        }
        Pending pending = vehicle.pendingTow();
        if (pending != null) {
            Nbt.putUUID(tag, TAG_TRACTOR, pending.tractor);
            tag.putString(TAG_HITCH, pending.hitch);
            tag.putString(TAG_MODE, pending.mode.lowerName());
            tag.putDouble(TAG_CABLE, pending.cable);
            tag.putLong(TAG_CHUNK, pending.chunk);
        }
    }

    public static void load(AbstractVehicle vehicle, CompoundTag tag) {
        if (!Nbt.hasUUID(tag, TAG_TRACTOR)) {
            return;
        }
        TowMode mode = TowMode.CABLE.lowerName().equals(Nbt.getString(tag, TAG_MODE))
                ? TowMode.CABLE : TowMode.HITCH;
        vehicle.setPendingTow(new Pending(Nbt.getUUID(tag, TAG_TRACTOR), Nbt.getString(tag, TAG_HITCH), mode,
                Nbt.getDouble(tag, TAG_CABLE), Nbt.contains(tag, TAG_CHUNK, Tag.TAG_LONG) ? Nbt.getLong(tag, TAG_CHUNK) : UNKNOWN_CHUNK));
    }

    /** Retries finding a saved-pending tractor; halves of a train can load in either order. Gives up after {@link #RELINK_TIMEOUT} rather than hunt forever for one destroyed while unloaded. */
    public static void tickPending(AbstractVehicle vehicle) {
        Pending pending = vehicle.pendingTow();
        if (pending == null || !(vehicle.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        // Unloaded != missing: timer only accrues while the tractor's chunk holds loaded entities.
        if (pending.chunk == UNKNOWN_CHUNK || serverLevel.areEntitiesLoaded(pending.chunk)) {
            if (++pending.ticks > RELINK_TIMEOUT) {
                vehicle.setPendingTow(null);
                return;
            }
        }
        if (++pending.attempts % RELINK_INTERVAL != 0) {
            return;
        }
        Entity found = serverLevel.getEntity(pending.tractor);
        if (!(found instanceof AbstractVehicle tractor)) {
            return;
        }
        HitchInfo hitch = tractor.towing.hitch(pending.hitch);
        if (hitch == null) {
            vehicle.setPendingTow(null);
            return;
        }
        vehicle.setPendingTow(null);
        if (check(tractor, vehicle, hitch, pending.mode, false) == Refusal.NONE) {
            couple(tractor, vehicle, hitch, pending.mode, pending.cable);
        }
    }

}

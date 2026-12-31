package com.wf.combinedassault.tow;

import com.wf.combinedassault.cargo.VehicleParachute;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.dynamics.PhysicsEngine;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hook on a rope of changing length, with or without a vehicle under it. The owner (gantry, boom) gives the point the
 * rope runs from and what it can bear, every server tick before the level's physics step, and gets back the pull on
 * that point. The rope acts on the load's velocity only: the load still meets ground, decks and other hulls.
 */
public final class CraneHook {

    /** Of the hook to the middle of a load's top: across, over and under the sling's end. */
    private static final double REACH = 2.5, OVER = 2.5, UNDER = 3;
    /** Horizontal velocity relative to the rope's upper end lost per tick. */
    private static final double DAMPING = 0.05;
    /** Largest change of a load's velocity in one tick: a rope found far too long closes gently. */
    private static final double SNATCH = 0.35;
    /** Pull over the rated load's weight before the winch slips. */
    private static final double RESERVE = 1.5;
    /** Ticks a saved load may stay away. */
    private static final int WAIT = 20 * 60;
    private static final double STRAY = 2;
    /** Loads on any hook. */
    private static final Map<UUID, CraneHook> HUNG = new ConcurrentHashMap<>();

    public enum Refusal {
        NONE, NOTHING, HUNG, HELD_DOWN, COUPLED, TOO_HEAVY, NO_ROOM
    }

    /** Hook to the load's top, blocks. */
    private double sling;
    /** Never picked, nor what is coupled to it. */
    @Nullable
    private final AbstractVehicle carrier;
    private Vec3 from;
    /** The hook itself. */
    private Vec3 at;
    private Vec3 motion = Vec3.ZERO;
    @Nullable
    private UUID loadId;
    @Nullable
    private AbstractVehicle load;
    private int away;
    private double slack;

    public CraneHook(double sling) {
        this(sling, null);
    }

    /** On a vehicle. */
    public CraneHook(double sling, @Nullable AbstractVehicle carrier) {
        this.sling = sling;
        this.carrier = carrier;
    }

    /**
     * {@code from}: upper end of the rope, world; {@code rope}: from there to the hook; {@code capacity}: kg.
     * Returns the force on {@code from}, N.
     */
    public Vec3 tick(ServerLevel level, Vec3 from, double rope, double capacity) {
        find(level, from, rope + sling + STRAY);
        if (load == null) {
            swing(from, rope);
            return Vec3.ZERO;
        }
        Vec3 way = follow(from, rope);
        double length = rope + sling;
        Vec3 eye = TowLinks.attachPoint(load, TowMode.SLING);
        Vec3 pull = pull(eye, way, from, length, capacity);
        Vec3 line = eye.subtract(from);
        double far = line.length();
        slack = Math.max(0, length - far);
        // Slack: the hook hangs plumb, no lower than the load's top.
        Vec3 next = far > length - 0.1 ? from.add(line.scale(rope / far)) : from.subtract(0, Math.min(rope, from.y - eye.y), 0);
        motion = next.subtract(at);
        at = next;
        return pull;
    }

    private Vec3 follow(Vec3 from, double rope) {
        Vec3 way = this.from == null ? Vec3.ZERO : from.subtract(this.from);
        this.from = from;
        if (at == null) {
            at = from.subtract(0, rope, 0);
        }
        return way;
    }

    /** One tick of the empty hook, either side. */
    public void swing(Vec3 from, double rope) {
        Vec3 way = follow(from, rope);
        slack = 0;
        motion = motion.add(way.subtract(motion).multiply(DAMPING, 0, DAMPING)).add(0, -PhysicsEngine.G, 0);
        Vec3 line = at.add(motion).subtract(from);
        Vec3 next = line.length() > rope ? from.add(line.normalize().scale(rope)) : from.add(line);
        motion = next.subtract(at);
        at = next;
    }

    private Vec3 pull(Vec3 eye, Vec3 way, Vec3 from, double length, double capacity) {
        Vec3 motion = load.getDeltaMovement();
        boolean asleep = VehicleHarness.isHarnessed(load);
        Vec3 line = eye.add(asleep ? Vec3.ZERO : motion.add(0, -PhysicsEngine.G, 0)).subtract(from);
        double over = line.length() - length;
        if (over <= 0) {
            return Vec3.ZERO;
        }
        if (asleep) {
            VehicleHarness.wake(load);
        }
        double most = Math.min(SNATCH, capacity * PhysicsEngine.G * RESERVE / load.physicsEngine.mass);
        Vec3 dv = line.normalize().scale(-Math.min(over, most));
        if (load.onGround()) {
            load.setDeltaMovement(motion.add(dv));
            load.hasImpulse = true;
            load.fallDistance = 0;
        } else {
            Vec3 sway = way.subtract(motion).multiply(DAMPING, 0, DAMPING);
            VehicleParachute.steady(load, dv.add(sway).toVector3f());
        }
        return dv.scale(-load.physicsEngine.mass * 400);
    }

    /** A load found again out of the rope's reach is let go. */
    private void find(ServerLevel level, Vec3 from, double reach) {
        if (loadId == null) {
            return;
        }
        if (load != null && !load.isRemoved()) {
            return;
        }
        if (load != null && load.getRemovalReason() != null && load.getRemovalReason().shouldDestroy()) {
            release();
            return;
        }
        load = level.getEntity(loadId) instanceof AbstractVehicle vehicle ? vehicle : null;
        away = load == null ? away + 1 : 0;
        if (away > WAIT || load != null && TowLinks.attachPoint(load, TowMode.SLING).distanceTo(from) > reach) {
            release();
        }
    }

    /** The vehicle a pick-up would take: nearest with its top under the hook. */
    @Nullable
    public AbstractVehicle under(ServerLevel level) {
        if (at == null) {
            return null;
        }
        return level.getEntitiesOfClass(AbstractVehicle.class, AABB.ofSize(at, 24, 24, 24), v -> !v.isRemoved() && reaches(v)).stream()
                .min(Comparator.comparingDouble(v -> TowLinks.worldPoint(v, TowLinks.slingOffset(v)).distanceToSqr(at))).orElse(null);
    }

    private boolean reaches(AbstractVehicle vehicle) {
        if (vehicle.isRailed() || carrier != null && TowLinks.train(head(carrier)).contains(vehicle)) {
            return false;
        }
        Vec3 off = TowLinks.worldPoint(vehicle, TowLinks.slingOffset(vehicle)).subtract(at);
        return off.horizontalDistance() <= REACH && off.y <= OVER - sling && off.y >= -sling - UNDER;
    }

    private static AbstractVehicle head(AbstractVehicle vehicle) {
        AbstractVehicle tractor = TowLinks.tractorOf(vehicle);
        return tractor == null ? vehicle : head(tractor);
    }

    /** For the next load, or this one after a reload. */
    public void sling(double sling) {
        this.sling = sling;
    }

    public Refusal pick(ServerLevel level, double capacity) {
        AbstractVehicle vehicle = loadId == null ? under(level) : null;
        if (vehicle == null) {
            return Refusal.NOTHING;
        }
        if (VehicleHarness.isMounted(vehicle)) {
            return Refusal.HELD_DOWN;
        }
        if (TowLinks.isTowed(vehicle) || TowLinks.tows(vehicle)) {
            return Refusal.COUPLED;
        }
        if (vehicle.physicsEngine.mass > capacity) {
            return Refusal.TOO_HEAVY;
        }
        if (HUNG.putIfAbsent(vehicle.getUUID(), this) != null) {
            return Refusal.HUNG;
        }
        load = vehicle;
        loadId = vehicle.getUUID();
        away = 0;
        return Refusal.NONE;
    }

    /** The load keeps the motion it has. Owner gone for good: call this. */
    public void release() {
        if (loadId != null) {
            HUNG.remove(loadId);
        }
        loadId = null;
        load = null;
        away = 0;
    }

    /** Owner unloaded: the load stays noted for {@link #load(CompoundTag)}. */
    public void unload() {
        if (loadId != null) {
            HUNG.remove(loadId);
        }
        load = null;
    }

    @Nullable
    public AbstractVehicle load() {
        return load;
    }

    public boolean loaded() {
        return loadId != null;
    }

    /** Rope paid out past a resting load, blocks. */
    public double slack() {
        return slack;
    }

    /** Hook this vehicle hangs on. */
    @Nullable
    public static CraneHook holding(AbstractVehicle vehicle) {
        return HUNG.isEmpty() ? null : HUNG.get(vehicle.getUUID());
    }

    /** Null: fixed to the ground. */
    @Nullable
    public AbstractVehicle carrier() {
        return carrier;
    }

    /** Carrier and load went over an edge of the ground. */
    public void crossed(Turn turn) {
        if (at == null) {
            return;
        }
        at = turn.point(at);
        motion = turn.direction(motion);
        if (from != null) {
            from = turn.point(from);
        }
    }

    /** kg on the hook. */
    public double mass() {
        return load == null ? 0 : load.physicsEngine.mass;
    }

    /** Null before the first tick. */
    @Nullable
    public Vec3 position() {
        return at;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (loadId != null) {
            Nbt.putUUID(tag, "load", loadId);
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        release();
        if (Nbt.hasUUID(tag, "load")) {
            loadId = Nbt.getUUID(tag, "load");
            HUNG.put(loadId, this);
        }
    }
}

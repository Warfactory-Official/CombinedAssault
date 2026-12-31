package com.wf.combinedassault.cargo;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.cargo.CargoHold.Stowed;
import com.wf.combinedassault.cargo.pojo.CargoInfo;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import com.wf.wflib.physics.api.DeckFrame;
import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.probe.api.ProbeActions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Loading through a side door ({@code cargo.winch}). A load is always whole on one side: a vehicle in the world or an
 * entry of the hold; the way between is only drawn.
 */
public final class CargoWinch {

    public static final ResourceLocation WINCH = CombinedAssault.modLocation("cargo_winch");
    /** Timed action {@code arg}; else the load's entity id + 1. */
    public static final int OUT = 0;
    public static final int TICKS = 100;
    /** Ticks the load is drawn on its way. */
    public static final int SLIDE = 60;
    /** Blocks from the loading spot to a load's box. */
    private static final double REACH = 2;
    private static final double GAP = 0.1;
    /** Blocks the ground may lie above / below the loading spot: a taildragger's door sill on a slope. */
    private static final double GROUND = 1.5;
    private static final double GROUND_STEP = 0.125;
    private static final int CLICK_TICKS = 8;

    /** Carrier model frame. */
    public record Pose(Vec3 at, Quaternionf rotation) {

        /** {@code child}, held fixed to a body that goes from {@code from} to this. */
        Pose carry(Pose from, Pose child) {
            Quaternionf turn = new Quaternionf(rotation).mul(new Quaternionf(from.rotation).conjugate());
            return new Pose(at.add(turned(turn, child.at.subtract(from.at))), turn.mul(child.rotation, new Quaternionf()));
        }
    }

    private record Slide(Stowed load, List<Pose> path, long from) {
    }

    private final CargoHold hold;
    private final AbstractVehicle carrier;
    private final CargoInfo info;
    /** Last load moved; {@link #leaving} => spawned once drawn outside. */
    @Nullable
    private Slide slide;
    private boolean leaving;

    CargoWinch(CargoHold hold, AbstractVehicle carrier, CargoInfo info) {
        this.hold = hold;
        this.carrier = carrier;
        this.info = info;
    }

    static void register() {
        ProbeActions.registerTimedEntity(WINCH, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                CargoWinch winch = of(entity);
                if (winch == null) {
                    return 0;
                }
                String refusal = winch.refusal(player, arg);
                if (refusal != null) {
                    player.displayClientMessage(message(refusal), true);
                    return 0;
                }
                if (player.getAbilities().instabuild) {
                    perform(player, entity, arg);
                    return 0;
                }
                return TICKS;
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                CargoWinch winch = of(entity);
                if (winch == null || winch.refusal(player, arg) != null) {
                    return false;
                }
                if (entity.tickCount % CLICK_TICKS == 0) {
                    winch.click();
                }
                return true;
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                CargoWinch winch = of(entity);
                if (winch == null || winch.refusal(player, arg) != null) {
                    return false;
                }
                if (arg == OUT) {
                    winch.out();
                } else {
                    winch.in((AbstractVehicle) entity.level().getEntity(arg - 1));
                }
                return true;
            }
        });
    }

    @Nullable
    private static CargoWinch of(Entity entity) {
        return entity instanceof AbstractVehicle vehicle && !vehicle.isDestroyed() && vehicle.cargoHold() != null
                ? vehicle.cargoHold().winch() : null;
    }

    public static Component message(String refusal) {
        return Component.translatable("message.combinedassault.winch." + refusal);
    }

    // ---------------------------------------------------------------- what may move

    /** Nearest vehicle at the loading spot. */
    @Nullable
    public AbstractVehicle waiting() {
        Vec3 spot = hold.toWorld(info.winch);
        return carrier.level().getEntitiesOfClass(AbstractVehicle.class, new AABB(spot, spot).inflate(REACH),
                        v -> v != carrier && !v.isRemoved() && !v.isDestroyed() && !VehicleHarness.isMounted(v))
                .stream().min(Comparator.comparingDouble(v -> v.position().distanceToSqr(spot))).orElse(null);
    }

    /** Client: from synced state; the server's {@link #refusal} decides. */
    @Nullable
    public String loadRefusal(Player player, AbstractVehicle load) {
        AABB box = restBox(load);
        if (!load.getPassengers().isEmpty()) {
            return "occupied";
        }
        if (CargoHold.towLinked(load)) {
            return "towing";
        }
        if (!VehicleLock.permits(load, player)) {
            return "locked";
        }
        if (box.getXsize() > info.baySize.x || box.maxY > info.baySize.y || box.getZsize() > info.baySize.z) {
            return "too_big";
        }
        return null;
    }

    @Nullable
    private String refusal(ServerPlayer player, int arg) {
        if (hold.door() == null || !hold.door().isOn()) {
            return "door";
        }
        if (!hold.grounded()) {
            return "moving";
        }
        if (leaving) {
            return "busy";
        }
        if (!VehicleLock.permits(carrier, player)) {
            return "locked";
        }
        if (arg == OUT) {
            Stowed next = next();
            return next == null || outside(next) == null ? "blocked" : null;
        }
        if (!(carrier.level().getEntity(arg - 1) instanceof AbstractVehicle load) || load != waiting()) {
            return "blocked";
        }
        String refusal = loadRefusal(player, load);
        if (refusal != null) {
            return refusal;
        }
        if (info.maxMass > 0 && hold.mass() + CargoHold.groupMass(load) > info.maxMass) {
            return "too_heavy";
        }
        return Double.isNaN(slot(restBox(load).getZsize())) ? "no_room" : null;
    }

    boolean mayClose(@Nullable Player player) {
        if (leaving && player != null) {
            player.displayClientMessage(message("busy"), true);
        }
        return !leaving;
    }

    // ---------------------------------------------------------------- moving

    private void in(AbstractVehicle load) {
        AABB box = restBox(load);
        Pose from = new Pose(hold.toLocal(load.position()), localRotation(load));
        Pose to = new Pose(new Vec3(info.bayCenter.x - box.getCenter().x, hold.bayMin().y, slot(box.getZsize()) - box.minZ),
                new Quaternionf());
        List<Pose> path = path(from, to, box);
        hold.stow(load, s -> {
            Pose placed = to.carry(from, new Pose(s.local(), s.rotation()));
            boolean top = s.parent() == null;
            Stowed kept = new Stowed(s.entity(), placed.at, placed.rotation, top ? corner(box, false) : s.lo(),
                    top ? corner(box, true) : s.hi(), s.mass(), s.model(), s.chute(), s.uuid(), s.parent());
            if (top) {
                slide = new Slide(kept, path, carrier.level().getGameTime());
            }
            return kept;
        });
        hold.changed();
    }

    private void out() {
        Stowed next = next();
        Pose spot = outside(next);
        List<Pose> path = new ArrayList<>(path(spot, new Pose(next.local(), next.rotation()), new AABB(next.lo(), next.hi())));
        Collections.reverse(path);
        slide = new Slide(next, path, carrier.level().getGameTime());
        leaving = true;
        hold.changed();
    }

    void tick() {
        if (slide == null) {
            return;
        }
        long elapsed = carrier.level().getGameTime() - slide.from;
        if (elapsed < SLIDE) {
            if (elapsed % CLICK_TICKS == 0) {
                click();
            }
            return;
        }
        Stowed load = slide.load;
        boolean done = leaving;
        slide = null;
        leaving = false;
        if (done && hold.grounded() && hold.stowed().contains(load) && outside(load) instanceof Pose spot) {
            hold.releaseGroup(load, hold.toWorld(spot.at), hold.worldRotation(spot.rotation), Vec3.ZERO, false);
        }
        if (done) {
            hold.changed();
        }
    }

    /** Nearest the door along the bay. */
    @Nullable
    private Stowed next() {
        return hold.stowed().stream().filter(s -> s.parent() == null)
                .min(Comparator.comparingDouble(s -> Math.abs(s.local().z - info.winch.z))).orElse(null);
    }

    /** Rear edge of the foremost free stretch of {@code length}; NaN = none. */
    private double slot(double length) {
        double front = hold.bayMax().z;
        List<Stowed> tops = hold.stowed().stream().filter(s -> s.parent() == null)
                .sorted(Comparator.comparingDouble(s -> -s.local().z)).toList();
        for (Stowed s : tops) {
            if (front - length >= s.local().z + s.hi().z + GAP) {
                return front - length;
            }
            front = s.local().z + s.lo().z - GAP;
        }
        return front - length >= hold.bayMin().z ? front - length : Double.NaN;
    }

    /** Level on the ground at the loading spot, along the carrier; null = something stands there. */
    @Nullable
    private Pose outside(Stowed s) {
        Vec3 spot = hold.toWorld(info.winch);
        AABB box = new AABB(s.lo(), s.hi());
        for (double y = -GROUND; y <= GROUND; y += GROUND_STEP) {
            Vec3 at = spot.add(0, y, 0);
            if (clear(box, at, carrier.getYRot())) {
                // Free from the lowest step on: a hole or drop, not ground.
                if (y == -GROUND) {
                    return null;
                }
                return new Pose(hold.toLocal(at), DeckFrame.toLocalRotation(carrier.rotYXZ().conjugate(),
                        DeckFrame.fromEulerYXZ(carrier.getYRot(), 0, 0, new Quaternionf()), new Quaternionf()));
            }
        }
        return null;
    }

    /** Carrier wrecked: beside the door, spread as stowed, unless that is inside something. */
    Vec3 wreckExit(Stowed s) {
        Vec3 beside = hold.toWorld(new Vec3(info.winch.x, s.local().y, s.local().z));
        return clear(new AABB(s.lo(), s.hi()), beside, carrier.getYRot()) ? beside : hold.toWorld(s.local());
    }

    private void click() {
        Vec3 at = hold.toWorld(new Vec3(info.bayCenter.x, hold.bayMin().y, info.winch.z));
        carrier.level().playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_STEP, SoundSource.PLAYERS, 0.6f, 0.6f);
    }

    // ---------------------------------------------------------------- drawing

    /** Ground -> end-on in the doorway -> cabin at the door -> its place. */
    private List<Pose> path(Pose ground, Pose stowed, AABB box) {
        double side = Math.signum(info.winch.x);
        Quaternionf endOn = new Quaternionf().rotateY((float) (-side * Math.PI / 2));
        double floor = hold.bayMin().y;
        double sill = info.bayCenter.x + side * (info.baySize.x + box.getZsize()) / 2;
        return List.of(ground, new Pose(new Vec3(sill, floor, info.winch.z), endOn),
                new Pose(new Vec3(stowed.at.x, floor, info.winch.z), stowed.rotation), stowed);
    }

    /** Adds the way of {@code s} to its synced entry while it is under way. */
    void view(Stowed s, CompoundTag entry) {
        if (slide == null || carrier.level().getGameTime() - slide.from >= SLIDE) {
            return;
        }
        Stowed top = s;
        while (top.parent() != null) {
            UUID up = top.parent();
            top = hold.stowed().stream().filter(o -> up.equals(o.uuid())).findFirst().orElseThrow();
        }
        if (top != slide.load) {
            return;
        }
        Pose rest = new Pose(top.local(), top.rotation());
        ListTag path = new ListTag();
        for (Pose key : slide.path) {
            Pose at = key.carry(rest, new Pose(s.local(), s.rotation()));
            path.add(CargoHold.floats((float) at.at.x, (float) at.at.y, (float) at.at.z,
                    at.rotation.x, at.rotation.y, at.rotation.z, at.rotation.w));
        }
        entry.put("way", path);
        entry.putLong("t", slide.from);
    }

    /** Client: pose of a synced stowed entry. */
    public static Pose drawn(CompoundTag entry, long time, float partial) {
        ListTag way = Nbt.getList(entry, "way", Tag.TAG_LIST);
        if (way.isEmpty()) {
            return rest(entry);
        }
        float at = Mth.clamp((time - Nbt.getLong(entry, "t") + partial) / SLIDE, 0, 1) * (way.size() - 1);
        int leg = Math.min((int) at, way.size() - 2);
        float t = at - leg;
        t = t * t * (3 - 2 * t);
        Pose a = key((ListTag) way.get(leg));
        Pose b = key((ListTag) way.get(leg + 1));
        return new Pose(a.at.lerp(b.at, t), a.rotation.slerp(b.rotation, t));
    }

    private static Pose rest(CompoundTag entry) {
        ListTag p = Nbt.getList(entry, "p", Tag.TAG_FLOAT);
        ListTag q = Nbt.getList(entry, "q", Tag.TAG_FLOAT);
        return new Pose(new Vec3(Nbt.getFloat(p, 0), Nbt.getFloat(p, 1), Nbt.getFloat(p, 2)),
                new Quaternionf(Nbt.getFloat(q, 0), Nbt.getFloat(q, 1), Nbt.getFloat(q, 2), Nbt.getFloat(q, 3)));
    }

    private static Pose key(ListTag k) {
        return new Pose(new Vec3(Nbt.getFloat(k, 0), Nbt.getFloat(k, 1), Nbt.getFloat(k, 2)),
                new Quaternionf(Nbt.getFloat(k, 3), Nbt.getFloat(k, 4), Nbt.getFloat(k, 5), Nbt.getFloat(k, 6)));
    }

    // ---------------------------------------------------------------- shape

    /** {@code vehicle} at rest with everything mounted on it, its own frame. */
    private static AABB restBox(AbstractVehicle vehicle) {
        AABB box = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicle.getVehicleId()).orElseThrow().restBox();
        Quaternionf inverse = vehicle.rotYXZ().conjugate();
        for (AbstractVehicle child : vehicle.harnessedVehicles()) {
            AABB own = restBox(child);
            Quaternionf turn = new Quaternionf(inverse).mul(child.rotYXZ());
            Vec3 at = turned(inverse, child.position().subtract(vehicle.position()));
            for (int i = 0; i < 8; i++) {
                Vec3 c = turned(turn, new Vec3((i & 1) == 0 ? own.minX : own.maxX, (i & 2) == 0 ? own.minY : own.maxY,
                        (i & 4) == 0 ? own.minZ : own.maxZ)).add(at);
                box = box.minmax(new AABB(c, c));
            }
        }
        return box;
    }

    private Quaternionf localRotation(AbstractVehicle vehicle) {
        return DeckFrame.toLocalRotation(carrier.rotYXZ().conjugate(),
                DeckFrame.fromEulerYXZ(vehicle.getYRot(), vehicle.getXRot(), vehicle.getZRot(), new Quaternionf()), new Quaternionf());
    }

    private static Vec3 turned(Quaternionf rotation, Vec3 v) {
        Vector3f out = rotation.transform(v.toVector3f());
        return new Vec3(out.x, out.y, out.z);
    }

    private static Vec3 corner(AABB box, boolean high) {
        return high ? new Vec3(box.maxX, box.maxY, box.maxZ) : new Vec3(box.minX, box.minY, box.minZ);
    }

    private boolean clear(AABB box, Vec3 at, float yRot) {
        // Origin = ground: tyres carry no collider.
        AABB world = turnedBox(box.setMinY(Math.min(0, box.minY)), yRot).move(at);
        return !carrier.level().getBlockCollisions(null, world.deflate(0.05)).iterator().hasNext()
                && carrier.level().getEntitiesOfClass(LivingEntity.class, world, LivingEntity::isAlive).isEmpty()
                && carrier.level().getEntitiesOfClass(AbstractVehicle.class, world, v -> v != carrier).isEmpty();
    }

    private static AABB turnedBox(AABB box, float yRot) {
        float rad = -yRot * Mth.DEG_TO_RAD;
        AABB out = null;
        for (int i = 0; i < 4; i++) {
            Vec3 c = new Vec3((i & 1) == 0 ? box.minX : box.maxX, 0, (i & 2) == 0 ? box.minZ : box.maxZ).yRot(rad);
            AABB at = new AABB(c.x, box.minY, c.z, c.x, box.maxY, c.z);
            out = out == null ? at : out.minmax(at);
        }
        return out;
    }
}

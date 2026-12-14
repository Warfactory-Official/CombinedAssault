package com.wf.combinedassault.firecontrol;

import com.wf.combinedassault.ballistics.component.StationSupport;
import com.wf.combinedassault.indirect.BallisticSolver;
import com.wf.combinedassault.indirect.FireArc;
import com.wf.combinedassault.indirect.FireSolution;
import com.wf.combinedassault.indirect.GunLaying;
import com.wf.combinedassault.indirect.IndirectFire;
import com.wf.combinedassault.indirect.LayingMode;
import com.wf.combinedassault.indirect.RoundSpec;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.VehicleLaser;
import com.wf.combinedassault.weapon.VehicleMissile;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.part.data.WeaponUnitData;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.missile.api.InterceptTarget;
import com.wf.wflib.missile.api.InterceptTargets;
import com.wf.wflib.recon.api.ReconOwners;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/** A station's {@code fire_control}: unmanned acquisition + lead + fire, settings by probe; idle while operated. */
public final class FireControl {

    public enum Mode {
        OFF,
        /** Acquires and engages on its own. */
        AUTO,
        /** AUTO on the {@code direct} profile. */
        AUTO_DIRECT,
        /** Fires on {@link #queue()} points only (indirect stations). */
        QUEUE
    }

    /** True = refuse; for rules a class toggle cannot express (stealth). */
    public static final OrderedRegistry<BiPredicate<FireControl, Entity>> VETOES =
            OrderedRegistry.create("combinedassault:fire_control_veto");

    public static final int MAX_WHITELIST = 64;
    public static final int MAX_NAME = 25;
    public static final int MAX_FILTER = 1024;
    public static final int MAX_QUEUE = 32;
    /** Lead iterations: flight time -> aim point -> flight time. */
    private static final int LEAD_PASSES = 3;
    /** Held target may drift to this x range before it is dropped. */
    private static final double KEEP_RANGE = 1.1;

    private final WeaponUnit unit;
    private final FireControlSpec base;
    private FireControlSpec spec;
    private Mode mode;
    /** Enabled class ids (save / probe); {@link #engaged} = their resolved tests. */
    private final List<ResourceLocation> classes;
    private TargetClasses.TargetClass[] engaged;
    private final List<String> whitelist = new ArrayList<>();
    private final List<ResourceLocation> filter = new ArrayList<>();
    /** true: {@link #filter} entries are refused; false: only they are engaged. */
    private boolean blacklist = true;
    private final Deque<Vec3> queue = new ArrayDeque<>();

    @Nullable
    private Entity target;
    private int scan;
    private boolean engaging;

    public FireControl(WeaponUnit unit, FireControlSpec spec) {
        this.unit = unit;
        this.base = spec;
        this.spec = spec;
        this.mode = spec.placed();
        this.classes = new ArrayList<>(spec.classes());
        this.engaged = TargetClasses.resolve(classes);
    }

    public WeaponUnit unit() {
        return unit;
    }

    public FireControlSpec spec() {
        return spec;
    }

    /** Runtime range / draw over the pack spec (upgrades); not saved => re-apply on load. */
    public void tune(double range, float energyPerTick) {
        spec = new FireControlSpec(range, base.minRange(), base.scanInterval(), base.aimTolerance(), energyPerTick,
                base.thermal(), base.indirect(), base.arc(), base.classes(), base.direct(), base.placed());
    }

    /** Pack spec, untuned. */
    public FireControlSpec base() {
        return base;
    }

    /** Spec of the running mode. */
    public FireControlSpec profile() {
        return mode == Mode.AUTO_DIRECT ? spec.direct() : spec;
    }

    /** Running: reload and pod swaps proceed with nobody aboard. */
    public boolean active() {
        return mode != Mode.OFF;
    }

    /** Server tick. */
    public void tick() {
        AbstractVehicle vehicle = unit.getVehicle();
        if (!(vehicle.level() instanceof ServerLevel level)) {
            return;
        }
        engaging = false;
        if (mode == Mode.OFF || unit.getOwner() != null || vehicle.isDestroyed() || unit.isDestroyed()
                || unit.needPower && !vehicle.hasPower() || StationSupport.sensor(unit) <= 0 || !StationSupport.powered(unit)) {
            target = null;
            return;
        }
        float draw = spec.energyPerTick();
        if (draw > 0) {
            if (vehicle.getEnergy() < draw) {
                target = null;
                return;
            }
            vehicle.setEnergy(vehicle.getEnergy() - draw);
        }
        AbstractVehicleWeapon<?> weapon = unit.getCurrentWeapon().orElse(null);
        if (weapon == null) {
            return;
        }
        if (mode == Mode.QUEUE) {
            Vec3 point = queue.peek();
            if (point != null && layIndirect(weapon, point) && fire(weapon, point, null)) {
                queue.poll();
            }
            return;
        }
        if (target != null && !(accepts(target) && visible(level, target, KEEP_RANGE))) {
            target = null;
        }
        if (target == null && --scan <= 0) {
            scan = profile().scanInterval();
            target = acquire(level);
        }
        if (target == null) {
            return;
        }
        engaging = true;
        // spins while engaged, laid or not
        weapon.spunUp();
        Vec3 aim = profile().indirect() ? lead(weapon, centre(target)) : aimPoint(weapon, target);
        boolean laid = profile().indirect() ? layIndirect(weapon, aim) : layDirect(aim);
        if (laid) {
            fire(weapon, aim, target);
        }
    }

    @Nullable
    private Entity acquire(ServerLevel level) {
        Vec3 from = unit.aimPivot();
        Entity best = null;
        double bestSqr = Double.MAX_VALUE;
        for (Entity e : level.getEntities(unit.getVehicle(), new AABB(from, from).inflate(profile().range()), this::accepts)) {
            double d = e.distanceToSqr(from);
            if (d < bestSqr && visible(level, e, 1.0)) {
                best = e;
                bestSqr = d;
            }
        }
        return best;
    }

    /** Class + filters, no geometry. */
    public boolean accepts(Entity e) {
        if (!e.isAlive() || e.isSpectator() || e instanceof Player p && (p.isCreative() || p.isSpectator())) {
            return false;
        }
        AbstractVehicle vehicle = unit.getVehicle();
        if (e == vehicle || e.getRootVehicle() == vehicle.getRootVehicle()) {
            return false;
        }
        UUID side = ReconOwners.owningEntity(vehicle);
        if (side != null) {
            InterceptTarget t = InterceptTargets.of(e);
            UUID theirs = t != null && t.interceptTeamId() != null ? t.interceptTeamId() : ReconOwners.owningEntity(e);
            if (side.equals(theirs)) {
                return false;
            }
        }
        String name = e instanceof Player p ? p.getGameProfile().getName()
                : e.hasCustomName() ? e.getCustomName().getString() : null;
        if (name != null && whitelist.contains(name)) {
            return false;
        }
        if (!(e instanceof Player) && !filter.isEmpty()
                && filter.contains(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType())) == blacklist) {
            return false;
        }
        for (BiPredicate<FireControl, Entity> veto : VETOES.values()) {
            if (veto.test(this, e)) {
                return false;
            }
        }
        for (TargetClasses.TargetClass c : engaged) {
            if (c.test().test(e)) {
                return true;
            }
        }
        return false;
    }

    private boolean visible(ServerLevel level, Entity e, double rangeScale) {
        Vec3 from = unit.aimPivot();
        Vec3 at = centre(e);
        double d = at.distanceTo(from);
        if (d < profile().minRange() || d > profile().range() * rangeScale || e.isInvisible() && !profile().thermal()) {
            return false;
        }
        if (profile().indirect()) {
            BlockPos column = e.blockPosition();
            return level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ())
                    <= e.getBoundingBox().maxY;
        }
        return level.clip(new ClipContext(from, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                unit.getVehicle())).getType() == HitResult.Type.MISS;
    }

    private static Vec3 centre(Entity e) {
        return e.getBoundingBox().getCenter();
    }

    /** Point to lay on: lead for anything a {@link RoundSpec} describes, else the target itself. */
    private Vec3 aimPoint(AbstractVehicleWeapon<?> weapon, Entity e) {
        if (weapon instanceof VehicleLaser || weapon instanceof VehicleMissile missile && missile.homing()) {
            return centre(e);
        }
        return lead(weapon, centre(e));
    }

    /** Target motion relative to the mount (rounds inherit the vehicle's) x flight time. Unsolvable => {@code at}. */
    private Vec3 lead(AbstractVehicleWeapon<?> weapon, Vec3 at) {
        RoundSpec round = weapon.leadSpec();
        if (round == null || target == null) {
            return at;
        }
        Vec3 muzzle = unit.aimPivot();
        Vec3 velocity = target.position().subtract(target.xOld, target.yOld, target.zOld)
                .subtract(unit.getVehicle().getDeltaMovement());
        Vec3 aim = at;
        for (int i = 0; i < LEAD_PASSES; i++) {
            FireSolution s = BallisticSolver.solve(round, muzzle, aim, profile().indirect() ? profile().arc() : FireArc.LOW);
            if (s == null) {
                return aim;
            }
            aim = at.add(velocity.scale(s.flightTicks()));
        }
        return aim;
    }

    /** Direct: ballistic elevation for {@code aim}, bearing off the pivot. */
    private boolean layDirect(Vec3 aim) {
        if (unit.indirectFire().isIndirect()) {
            unit.indirectFire().setMode(LayingMode.DIRECT);
        }
        Vec3 muzzle = unit.aimPivot();
        AbstractVehicleWeapon<?> weapon = unit.currentWeapon();
        RoundSpec round = weapon.leadSpec();
        FireSolution s = round == null ? null : BallisticSolver.solve(round, muzzle, aim, FireArc.LOW);
        Vec3 dir = s == null ? aim.subtract(muzzle).normalize()
                : VectorUtil.rotToVec((float) -s.elevationDegrees(), (float) s.azimuthDegrees()).normalize();
        unit.aimAlong(dir, aim.distanceTo(muzzle));
        return Math.toDegrees(VectorUtil.angleBetween(unit.worldVec(), dir))
                <= profile().aimTolerance() + StationSupport.MAX_AIM_ERROR * (1 - StationSupport.sensor(unit));
    }

    private boolean layIndirect(AbstractVehicleWeapon<?> weapon, Vec3 point) {
        GunLaying laying = unit.indirectFire();
        laying.setMode(LayingMode.AUTO);
        laying.setArc(profile().arc());
        if (!IndirectFire.solveTo(unit, point)) {
            return false;
        }
        weapon.setTargetLocation(point);
        IndirectFire.lay(unit);
        var rot = unit.worldRot();
        double tolerance = IndirectFire.selfGuided(unit) ? 1.0 : profile().aimTolerance();
        return laying.error(-rot.x, rot.y) <= tolerance + StationSupport.MAX_AIM_ERROR * (1 - StationSupport.sensor(unit));
    }

    private boolean fire(AbstractVehicleWeapon<?> weapon, Vec3 aim, @Nullable Entity locked) {
        if (weapon.isReloading() || weapon.isCoolingDown()) {
            return false;
        }
        WeaponUnit root = unit.getRootParentWeaponUnit();
        if (locked != null && weapon instanceof VehicleMissile missile && missile.homing()) {
            root.setLockedEntity(locked);
        }
        List<AimContext> contexts = unit.getFiringMode() == WeaponUnitData.FiringMode.RIPPLE
                ? List.of(unit.aimContext()) : unit.aimContexts();
        contexts.forEach(c -> c.position = aim);
        int shots = weapon.shotCount();
        unit.shoot(weapon.getIndex(), contexts, null);
        return weapon.shotCount() != shots;
    }

    // -- settings -----------------------------------------------------------------------------------

    public Mode mode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
        target = null;
    }

    /** Modes this station offers: QUEUE needs {@code indirect_fire}. */
    public List<Mode> modes() {
        List<Mode> modes = new ArrayList<>(List.of(Mode.OFF, Mode.AUTO));
        if (spec.direct() != null) {
            modes.add(Mode.AUTO_DIRECT);
        }
        if (unit.getIndirectFireSpec() != null) {
            modes.add(Mode.QUEUE);
        }
        return modes;
    }

    public List<ResourceLocation> classes() {
        return classes;
    }

    public void toggle(ResourceLocation id) {
        if (!classes.remove(id)) {
            classes.add(id);
        }
        engaged = TargetClasses.resolve(classes);
        target = null;
    }

    public List<String> whitelist() {
        return whitelist;
    }

    public boolean whitelist(String name) {
        if (name.length() > MAX_NAME || whitelist.size() >= MAX_WHITELIST || whitelist.contains(name)) {
            return false;
        }
        whitelist.add(name);
        target = null;
        return true;
    }

    public List<ResourceLocation> filter() {
        return filter;
    }

    public boolean filter(ResourceLocation type) {
        if (filter.size() >= MAX_FILTER || filter.contains(type) || !BuiltInRegistries.ENTITY_TYPE.containsKey(type)) {
            return false;
        }
        filter.add(type);
        target = null;
        return true;
    }

    public boolean blacklist() {
        return blacklist;
    }

    public void setBlacklist(boolean blacklist) {
        this.blacklist = blacklist;
        target = null;
    }

    public Deque<Vec3> queue() {
        return queue;
    }

    /** Server API: points for {@link Mode#QUEUE} (probe, other mods' designators). */
    public boolean enqueue(Vec3 point) {
        if (queue.size() >= MAX_QUEUE || point.distanceTo(unit.aimPivot()) > spec.range()) {
            return false;
        }
        queue.add(point);
        return true;
    }

    @Nullable
    public Entity target() {
        return target;
    }

    public boolean engaging() {
        return engaging;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Mode", mode.name());
        ListTag on = new ListTag();
        classes.forEach(id -> on.add(StringTag.valueOf(id.toString())));
        tag.put("Classes", on);
        ListTag names = new ListTag();
        whitelist.forEach(n -> names.add(StringTag.valueOf(n)));
        tag.put("Whitelist", names);
        ListTag types = new ListTag();
        filter.forEach(id -> types.add(StringTag.valueOf(id.toString())));
        tag.put("Filter", types);
        tag.putBoolean("Blacklist", blacklist);
        ListTag points = new ListTag();
        for (Vec3 p : queue) {
            CompoundTag point = new CompoundTag();
            point.putDouble("X", p.x);
            point.putDouble("Y", p.y);
            point.putDouble("Z", p.z);
            points.add(point);
        }
        tag.put("Queue", points);
        return tag;
    }

    public void load(CompoundTag tag) {
        mode = Mode.valueOf(Nbt.getString(tag, "Mode"));
        classes.clear();
        Nbt.getList(tag, "Classes", Tag.TAG_STRING).forEach(t -> classes.add(Ids.parse(Nbt.getAsString(t))));
        engaged = TargetClasses.resolve(classes);
        whitelist.clear();
        Nbt.getList(tag, "Whitelist", Tag.TAG_STRING).forEach(t -> whitelist.add(Nbt.getAsString(t)));
        filter.clear();
        Nbt.getList(tag, "Filter", Tag.TAG_STRING).forEach(t -> filter.add(Ids.parse(Nbt.getAsString(t))));
        blacklist = Nbt.getBoolean(tag, "Blacklist");
        queue.clear();
        Nbt.getList(tag, "Queue", Tag.TAG_COMPOUND).forEach(t -> {
            CompoundTag p = (CompoundTag) t;
            queue.add(new Vec3(Nbt.getDouble(p, "X"), Nbt.getDouble(p, "Y"), Nbt.getDouble(p, "Z")));
        });
    }
}

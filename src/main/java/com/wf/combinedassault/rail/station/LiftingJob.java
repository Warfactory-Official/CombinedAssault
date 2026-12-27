package com.wf.combinedassault.rail.station;

import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.tow.CraneHook;
import com.wf.combinedassault.tow.MissileSling;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowMode;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.missile.api.MissileItem;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The crane working by itself between standing trains and the pad: vehicles to and from flat cars, missiles to and
 * from racks. Server. Boxes and places are off the crane's foot: x towards the pad, z along the runway.
 */
final class LiftingJob {

    private enum Step { LOOK, FETCH, LOWER, RAISE, CARRY, SET, CLEAR }

    /** Where the rope hangs. {@code car}: null on the pad. {@code thing}: what is picked there. */
    private record Spot(double x, double z, @Nullable RailCar car, @Nullable Entity thing) {
    }

    /** {@code box}: off the point it hangs from. */
    private record Load(AABB box, @Nullable AbstractVehicle vehicle, @Nullable ItemStack round) {
    }

    private static final int LOOK_EVERY = 20;
    /** Ticks: rope plumb or load down before the next step; longest wait for either; a thing that could not be picked is left alone. */
    private static final int SETTLE = 10, PATIENCE = 200, SHUN = 600;
    private static final double PLUMB = 0.06, MOVED = 0.4;
    /** Pad across the track, between the widest car and the far posts. */
    private static final double PAD_NEAR = 2.4, PAD_FAR = 9.4, PAD_STEP = 0.5;
    private static final double[] LANES = {6, 5, 7, 4, 8};
    /** Widest load on a flat car; a vehicle parked askew is wider. */
    private static final double WIDEST = 4.4;
    private static final double GAP = 0.3;
    /** Half a hanging missile's box. */
    private static final double ROUND_X = 0.5, ROUND_Z = 2.5;
    private static final double FLOOR = 1.5;

    private final Lifting crane;
    private final Map<UUID, Long> shunned = new HashMap<>();
    private ServerLevel level;
    private Vec3 middle;
    private Direction lift;
    private Step step = Step.LOOK;
    private Spot from, to;
    private boolean bridgeFirst;
    private int still, waited, hung;

    LiftingJob(Lifting crane) {
        this.crane = crane;
    }

    void reset() {
        step = Step.LOOK;
        from = to = null;
        still = waited = hung = 0;
        crane.halt();
    }

    void tick(ServerLevel level, Vec3 middle, Direction lift) {
        this.level = level;
        this.middle = middle;
        this.lift = lift;
        waited++;
        switch (step) {
            case LOOK -> {
                crane.goal(Lifting.HOIST, 0);
                if (level.getGameTime() % LOOK_EVERY == 0) {
                    look();
                }
            }
            case FETCH -> {
                if (gone(from)) {
                    next(Step.LOOK);
                } else if (up() && over(from, true) && plumb()) {
                    if (from.car != null && from.thing != null) {
                        from.car.strap(false);
                    }
                    next(Step.LOWER);
                }
            }
            case LOWER -> {
                if (gone(from)) {
                    next(Step.LOOK);
                } else if (down()) {
                    crane.grab(level, lift);
                    next(Step.RAISE);
                } else if (waited > PATIENCE && crane.lowest()) {
                    next(Step.RAISE);
                }
            }
            case RAISE -> {
                if (up()) {
                    if (!crane.loaded() && from.thing != null) {
                        shunned.put(from.thing.getUUID(), level.getGameTime() + SHUN);
                    }
                    if (strapped(from)) {
                        next(Step.LOOK);
                        look();
                    }
                }
            }
            case CARRY -> {
                if (!crane.loaded() || gone(to)) {
                    next(Step.LOOK);
                } else if (over(to, bridgeFirst) && plumb()) {
                    next(Step.SET);
                }
            }
            case SET -> {
                if (!crane.loaded() || gone(to)) {
                    next(Step.LOOK);
                } else if (down()) {
                    next(crane.grab(level, lift) == CraneHook.Refusal.NONE ? Step.CLEAR : Step.LOOK);
                } else if (waited > PATIENCE && crane.lowest()) {
                    next(Step.LOOK);
                }
            }
            case CLEAR -> {
                if (up() && strapped(to)) {
                    next(Step.LOOK);
                    look();
                }
            }
        }
    }

    private void next(Step step) {
        this.step = step;
        still = waited = hung = 0;
        crane.halt();
    }

    private boolean up() {
        crane.goal(Lifting.HOIST, 0);
        return crane.at(Lifting.HOIST) == 0;
    }

    /** Lowering until it stands. */
    private boolean down() {
        crane.steer(0, 0, 1);
        still = crane.landed() ? still + 1 : 0;
        return still > SETTLE;
    }

    private boolean over(Spot spot, boolean bridgeFirst) {
        int first = bridgeFirst ? Lifting.BRIDGE : Lifting.TROLLEY, second = bridgeFirst ? Lifting.TROLLEY : Lifting.BRIDGE;
        float z = (float) spot.z, x = (float) spot.x;
        crane.goal(first, bridgeFirst ? z : x);
        if (crane.at(first) != (bridgeFirst ? z : x)) {
            return false;
        }
        crane.goal(second, bridgeFirst ? x : z);
        return crane.at(second) == (bridgeFirst ? x : z);
    }

    private boolean plumb() {
        still = crane.stray(middle, lift) < PLUMB ? still + 1 : 0;
        // A load that leans on something never hangs plumb.
        return still > SETTLE || ++hung > PATIENCE;
    }

    /** What stands on the car is strapped again; true once done or not needed. */
    private boolean strapped(Spot spot) {
        if (spot.car == null || !spot.car.flat() || gone(spot)) {
            return true;
        }
        if (waited <= PATIENCE && spot == to && spot.thing instanceof AbstractVehicle load && VehicleHarness.carrierOf(load) != spot.car) {
            return false;
        }
        spot.car.strap(true);
        return true;
    }

    private boolean gone(Spot spot) {
        if (spot.car != null && (spot.car.isRemoved() || !standing(spot.car))) {
            return true;
        }
        return spot == from && spot.thing != null && (spot.thing.isRemoved() || local(eye(spot.thing)).subtract(spot.x, 0, spot.z).horizontalDistance() > MOVED);
    }

    private static boolean standing(RailCar car) {
        return car.isRailed() && car.railSpeed() == 0;
    }

    // ---------------------------------------------------------------- planning

    private void look() {
        shunned.values().removeIf(until -> until < level.getGameTime());
        List<RailCar> cars = level.getEntitiesOfClass(RailCar.class, world(runway(-2, 2)), LiftingJob::standing);
        if (cars.isEmpty()) {
            crane.report(Lifting.Report.NO_TRAIN);
            return;
        }
        boolean loads = crane.mode() == Lifting.Mode.LOAD;
        if (crane.loaded()) {
            Load load = hanging();
            if (load != null) {
                from = new Spot(crane.at(Lifting.TROLLEY), crane.at(Lifting.BRIDGE), null, null);
                to = place(load, cars, loads);
                crane.report(to == null ? Lifting.Report.NO_ROOM : Lifting.Report.WORKING);
                if (to != null) {
                    next(Step.CARRY);
                }
            }
            return;
        }
        List<Spot> sources = loads ? padded() : aboard(cars);
        Lifting.Report report = Lifting.Report.NOTHING;
        for (Spot source : sources) {
            Load load = load(source);
            if (load.vehicle != null && load.box.getXsize() > WIDEST) {
                report = Lifting.Report.TOO_WIDE;
                continue;
            }
            from = source;
            if (place(load, cars, loads) != null) {
                crane.report(Lifting.Report.WORKING);
                next(Step.FETCH);
                return;
            }
            report = Lifting.Report.NO_ROOM;
        }
        crane.report(report);
    }

    private AABB runway(double near, double far) {
        return new AABB(near, -FLOOR, crane.low(Lifting.BRIDGE), far, 6, crane.high(Lifting.BRIDGE));
    }

    private boolean within(double x, double z) {
        return x >= crane.low(Lifting.TROLLEY) && x <= crane.high(Lifting.TROLLEY) && z >= crane.low(Lifting.BRIDGE) && z <= crane.high(Lifting.BRIDGE);
    }

    private void add(List<Spot> out, Vec3 at, @Nullable RailCar car, @Nullable Entity thing) {
        if (within(at.x, at.z) && (thing == null || !shunned.containsKey(thing.getUUID()))) {
            out.add(new Spot(at.x, at.z, car, thing));
        }
    }

    private List<Spot> nearest(List<Spot> spots) {
        spots.sort(Comparator.comparingDouble(spot -> Math.abs(spot.z - crane.at(Lifting.BRIDGE)) + Math.abs(spot.x - crane.at(Lifting.TROLLEY))));
        return spots;
    }

    private List<Spot> padded() {
        List<Spot> out = new ArrayList<>();
        AABB pad = world(runway(PAD_NEAR, PAD_FAR));
        for (AbstractVehicle vehicle : level.getEntitiesOfClass(AbstractVehicle.class, pad, this::liftable)) {
            if (!VehicleHarness.isHarnessed(vehicle) && local(eye(vehicle)).x > PAD_NEAR) {
                add(out, local(eye(vehicle)), null, vehicle);
            }
        }
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, pad, item -> item.onGround() && item.getItem().getItem() instanceof MissileItem)) {
            add(out, local(item.position()), null, item);
        }
        return nearest(out);
    }

    private List<Spot> aboard(List<RailCar> cars) {
        List<Spot> out = new ArrayList<>();
        for (RailCar car : cars) {
            if (car.flat()) {
                car.harnessedVehicles().stream().filter(this::liftable).forEach(vehicle -> add(out, local(eye(vehicle)), car, vehicle));
            }
            if (car.getPartUnits().stream().noneMatch(WeaponUnit.class::isInstance)) {
                for (PartUnit<?> part : car.getPartUnits()) {
                    for (int slot = 0; part instanceof MissileHolderUnit rack && slot < rack.getCapacity(); slot++) {
                        if (MissileSling.level(rack, slot) && rack.loaded(slot) && rack.round(slot).getItem() instanceof MissileItem) {
                            add(out, local(rack.station(slot).origin()), car, null);
                        }
                    }
                }
            }
        }
        return nearest(out);
    }

    private boolean liftable(AbstractVehicle vehicle) {
        return !vehicle.isRemoved() && !vehicle.isRailed() && !vehicle.isDestroyed() && vehicle.getPassengers().isEmpty() && vehicle.getMainCubeOBB() != null
                && vehicle.physicsEngine.mass <= Lifting.CAPACITY && !TowLinks.isTowed(vehicle) && !TowLinks.tows(vehicle)
                && vehicle.getDeltaMovement().horizontalDistance() < 0.02;
    }

    private Load load(Spot source) {
        if (source.thing instanceof AbstractVehicle vehicle) {
            return new Load(box(vehicle).move(local(eye(vehicle)).scale(-1)), vehicle, null);
        }
        return round(source.thing instanceof ItemEntity item ? item.getItem() : rounds(source));
    }

    private ItemStack rounds(Spot source) {
        for (PartUnit<?> part : source.car.getPartUnits()) {
            for (int slot = 0; part instanceof MissileHolderUnit rack && slot < rack.getCapacity(); slot++) {
                if (MissileSling.level(rack, slot) && rack.loaded(slot) && local(rack.station(slot).origin()).subtract(source.x, 0, source.z).horizontalDistance() < 0.01) {
                    return rack.round(slot);
                }
            }
        }
        throw new IllegalStateException("no missile at " + source);
    }

    private static Load round(ItemStack round) {
        double below = MissileSling.below(round);
        return new Load(new AABB(-ROUND_X, -below - MissileSling.depth(round), -ROUND_Z, ROUND_X, 0, ROUND_Z), null, round);
    }

    @Nullable
    private Load hanging() {
        if (crane.missile().loaded()) {
            return round(crane.missile().round());
        }
        AbstractVehicle vehicle = crane.load();
        return vehicle == null ? null : new Load(box(vehicle).move(local(eye(vehicle)).scale(-1)), vehicle, null);
    }

    /** Free place for {@code load} with a clear way there from {@link #from}; sets {@link #bridgeFirst}. */
    @Nullable
    private Spot place(Load load, List<RailCar> cars, boolean onTrain) {
        List<Spot> spots = new ArrayList<>();
        if (!onTrain) {
            pad(load, spots);
        } else {
            for (RailCar car : cars) {
                if (load.vehicle != null && car.flat()) {
                    deck(load, car, spots);
                } else if (load.round != null) {
                    racks(load, car, spots);
                }
            }
        }
        for (Spot spot : nearest(spots)) {
            for (boolean first : new boolean[]{true, false}) {
                if (clear(load, spot, first)) {
                    bridgeFirst = first;
                    return spot;
                }
            }
        }
        return null;
    }

    private void deck(Load load, RailCar car, List<Spot> out) {
        Vec3 at = local(car.position());
        double x = at.x - load.box.getCenter().x;
        for (double[] room : car.room(Vec3.atLowerCornerOf(lift.getClockWise().getNormal()))) {
            double low = at.z + room[0] + GAP - load.box.minZ, high = at.z + room[1] - GAP - load.box.maxZ;
            double z = Math.max(low, crane.low(Lifting.BRIDGE));
            if (z <= Math.min(high, crane.high(Lifting.BRIDGE))) {
                out.add(new Spot(x, z, car, load.vehicle));
            }
        }
    }

    private void racks(Load load, RailCar car, List<Spot> out) {
        for (PartUnit<?> part : car.getPartUnits()) {
            for (int slot = 0; part instanceof MissileHolderUnit rack && slot < rack.getCapacity(); slot++) {
                if (MissileSling.level(rack, slot) && rack.canLoad(slot, load.round)) {
                    add(out, local(rack.station(slot).origin()), car, null);
                }
            }
        }
    }

    private void pad(Load load, List<Spot> out) {
        for (double x : LANES) {
            for (double z = crane.low(Lifting.BRIDGE); z <= crane.high(Lifting.BRIDGE); z += PAD_STEP) {
                AABB box = load.box.move(x, 0, z);
                AABB stand = new AABB(box.minX, 0.1, box.minZ, box.maxX, Lifting.RAISED, box.maxZ).inflate(GAP, 0, GAP);
                if (box.minX >= PAD_NEAR && within(x, z) && free(stand, load) && missiles(stand) && floor(x, z)) {
                    out.add(new Spot(x, z, null, load.vehicle));
                }
            }
        }
    }

    private boolean floor(double x, double z) {
        return !level.noBlockCollision(null, world(new AABB(x - 0.5, -FLOOR, z - 0.5, x + 0.5, 0.05, z + 0.5)));
    }

    private boolean missiles(AABB stand) {
        return level.getEntitiesOfClass(ItemEntity.class, world(stand), item -> item.getItem().getItem() instanceof MissileItem).isEmpty();
    }

    /** With the hook up, first along one axis, then the other. */
    private boolean clear(Load load, Spot spot, boolean bridgeFirst) {
        double x = bridgeFirst ? from.x : spot.x, z = bridgeFirst ? spot.z : from.z;
        AABB start = hung(load, from.x, from.z), corner = hung(load, x, z), end = hung(load, spot.x, spot.z);
        return free(start.minmax(corner), load) && free(corner.minmax(end), load);
    }

    private static AABB hung(Load load, double x, double z) {
        return load.box.move(x, Lifting.RAISED, z);
    }

    private boolean free(AABB box, Load load) {
        AABB at = world(box);
        return level.noBlockCollision(null, at) && level.getEntitiesOfClass(AbstractVehicle.class, at.inflate(16),
                other -> other != load.vehicle && !other.isRemoved() && OBB.toAABB(other.getOBBs()).intersects(at)).isEmpty();
    }

    // ---------------------------------------------------------------- frame

    private static Vec3 eye(Entity thing) {
        return thing instanceof AbstractVehicle vehicle ? TowLinks.attachPoint(vehicle, TowMode.SLING) : thing.position();
    }

    private AABB box(AbstractVehicle vehicle) {
        AABB box = OBB.toAABB(vehicle.getOBBs());
        return new AABB(local(box.getMinPosition()), local(box.getMaxPosition()));
    }

    private Vec3 local(Vec3 at) {
        Vec3 off = at.subtract(middle);
        Direction along = lift.getClockWise();
        return new Vec3(off.x * lift.getStepX() + off.z * lift.getStepZ(), off.y, off.x * along.getStepX() + off.z * along.getStepZ());
    }

    private AABB world(AABB box) {
        return new AABB(world(box.getMinPosition()), world(box.getMaxPosition()));
    }

    private Vec3 world(Vec3 at) {
        return middle.relative(lift, at.x).relative(lift.getClockWise(), at.z).add(0, at.y, 0);
    }
}

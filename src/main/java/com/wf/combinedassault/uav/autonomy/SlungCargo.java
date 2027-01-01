package com.wf.combinedassault.uav.autonomy;

import com.wf.combinedassault.tow.HitchInfo;
import com.wf.combinedassault.tow.TowLink;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowMode;
import com.wf.combinedassault.tow.Winch;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.drone.api.DroneState;
import com.wf.wflib.drone.api.TerrainSampler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/** Cargo hook of an autonomous aircraft: what hangs on it, what it may take, and how much air the rope needs. */
final class SlungCargo {

    /** Ordered place -> load, horizontal, blocks. */
    private static final double SEARCH = 8;
    /** wflib releases and picks up at or below this height. */
    private static final double WORK_HEIGHT = 3.5;
    /** Rope share left slack at pickup. */
    private static final double PICKUP_SLACK = 0.5;
    /** Load this far clear of the ground before it is carried off, blocks. */
    static final double CLEAR = 4;
    /** Landing spot beside a load or a parked vehicle, blocks. */
    private static final double ASIDE = 16;

    private final AbstractVehicle vehicle;

    SlungCargo(AbstractVehicle vehicle) {
        this.vehicle = vehicle;
    }

    @Nullable
    HitchInfo hook() {
        for (HitchInfo hitch : vehicle.towing.hitches) {
            if (hitch.supports(TowMode.SLING)) {
                return hitch;
            }
        }
        return null;
    }

    @Nullable
    AbstractVehicle load() {
        for (AbstractVehicle towed : TowLinks.towedBy(vehicle)) {
            TowLink link = towed.towLink();
            if (link != null && link.mode() == TowMode.SLING) {
                return towed;
            }
        }
        return null;
    }

    /** Nearest vehicle at {@code at} the hook takes; null => none. */
    @Nullable
    AbstractVehicle find(Vec3 at) {
        HitchInfo hook = hook();
        return near(at).stream()
                .filter(v -> TowLinks.check(vehicle, v, hook, TowMode.SLING, false) == TowLinks.Refusal.NONE)
                .findFirst().orElse(null);
    }

    /** Why nothing at {@code at} can be taken; null => something can, or the place is not loaded. */
    @Nullable
    String refusal(Vec3 at) {
        if (Double.isNaN(TerrainSampler.measure((ServerLevel) vehicle.level(), at.x, at.z)) || find(at) != null) {
            return null;
        }
        List<AbstractVehicle> near = near(at);
        if (near.isEmpty()) {
            return "no vehicle there";
        }
        AbstractVehicle nearest = near.getFirst();
        HitchInfo hook = hook();
        return TowLinks.check(vehicle, nearest, hook, TowMode.SLING, false) == TowLinks.Refusal.TOO_HEAVY
                ? Winch.heavy(nearest, hook.maxMass).getString()
                : nearest.getDisplayName().getString() + " cannot be slung";
    }

    private List<AbstractVehicle> near(Vec3 at) {
        AABB reach = new AABB(at, at).inflate(SEARCH, vehicle.level().getHeight(), SEARCH);
        return Ground.of(vehicle.level()).areas(reach).stream()
                .flatMap(area -> vehicle.level().getEntitiesOfClass(AbstractVehicle.class, area,
                        v -> v != vehicle && horizontal(v, at) <= SEARCH).stream())
                .distinct().sorted(Comparator.comparingDouble(v -> horizontal(v, at))).toList();
    }

    static double horizontal(AbstractVehicle v, Vec3 at) {
        return Math.sqrt(Ground.of(v.level()).horizontalSq(at.x, at.z, v.getX(), v.getZ()));
    }

    boolean take(AbstractVehicle load) {
        HitchInfo hook = hook();
        return TowLinks.check(vehicle, load, hook, TowMode.SLING, true) == TowLinks.Refusal.NONE
                && TowLinks.couple(vehicle, load, hook, TowMode.SLING);
    }

    /** Aircraft origin above the origin of a load on a taut rope. */
    private double hang(AbstractVehicle load) {
        HitchInfo hook = hook();
        return hook.cableLength + TowLinks.slingOffset(load).y - hook.at(vehicle, 1).y;
    }

    /** Extra height above ground the rope and load need in {@code state}. */
    double rigging(DroneState state, @Nullable Vec3 destination) {
        AbstractVehicle load = load();
        if (load != null) {
            return state == DroneState.DELIVER ? hang(load) - WORK_HEIGHT : hang(load);
        }
        if (state != DroneState.COLLECT || destination == null) {
            return 0;
        }
        load = find(destination);
        return load == null ? 0 : hang(load) - hook().cableLength * PICKUP_SLACK - WORK_HEIGHT;
    }

    boolean standing(AbstractVehicle load) {
        return load.onGround() || height(load) <= 0.4;
    }

    double height(AbstractVehicle load) {
        return load.getY() - TerrainSampler.groundY((ServerLevel) load.level(), load.getX(), load.getZ(), load.getY());
    }

    /** A vehicle stands where this one would touch down. */
    boolean blockedBelow() {
        return occupied(vehicle.position());
    }

    private boolean occupied(Vec3 at) {
        Vec3 here = vehicle.position();
        Ground ground = Ground.of(vehicle.level());
        AABB box = ground.leaving(here.x, here.z, at.x, at.z).box(vehicle.getBoundingBox().move(at.subtract(here)));
        return ground.areas(box.expandTowards(0, -ASIDE, 0)).stream().anyMatch(area ->
                !vehicle.level().getEntitiesOfClass(AbstractVehicle.class, area, v -> v != vehicle).isEmpty());
    }

    /** Free spot beside here, the one nearest in height; null => none. */
    @Nullable
    Vec3 aside() {
        ServerLevel level = (ServerLevel) vehicle.level();
        Vec3 here = vehicle.position();
        double ground = TerrainSampler.groundY(level, here.x, here.z, here.y);
        Vec3 best = null;
        double step = Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI / 4 * i;
            double x = here.x + ASIDE * Math.cos(angle);
            double z = here.z + ASIDE * Math.sin(angle);
            double y = TerrainSampler.measure(level, x, z);
            if (Math.abs(y - ground) < step && !occupied(new Vec3(x, here.y, z))) {
                step = Math.abs(y - ground);
                best = new Vec3(x, y, z);
            }
        }
        return best == null ? null : Ground.of(level).real(here, best);
    }
}

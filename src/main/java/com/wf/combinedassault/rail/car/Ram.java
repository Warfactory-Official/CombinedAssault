package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.rail.RailTraffic;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.rail.train.Trains;
import com.wf.combinedassault.vehicle.VehicleDamageTypes;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.core.api.HitRouter;
import com.wf.wflib.damage.api.BodyImpulses;
import com.wf.wflib.geom.api.OBB;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** What the leading end of a train runs into. */
final class Ram {

    /** Below this it pushes without harm, m/s. */
    private static final double HARMLESS = 2;
    /** Damage to a living thing per m/s above that. */
    private static final double HURT = 2;
    /** Hull damage per tonne of reduced mass and (m/s)^2; as {@link AbstractVehicle#impact}. */
    private static final double WRECK = 0.125;
    /** From just under the rail head: what lies between the rails is hit too. */
    private static final double SKIRT = 0.2;
    private static final double DEPTH = 0.3;

    private Ram() {
    }

    /** {@code moved}: way made since the last sweep. */
    static void sweep(ServerLevel level, RailCar car, RailTraffic.Place place, double moved) {
        double speed = Math.abs(place.speed());
        OBB hull = car.getMainCubeOBB().obb();
        if (speed < 0.1 || (place.speed() > 0 ? place.coupledFront() : place.coupledRear())) {
            return;
        }
        Vec3 way = new Vec3(place.vx(), place.vy(), place.vz()).normalize();
        double top = hull.centerY() + hull.extents().y;
        double bottom = car.kind() == TrackKind.RAILS ? place.y() - SKIRT : hull.centerY() - hull.extents().y;
        double depth = DEPTH + speed / 20 + moved;
        Vec3 face = new Vec3(place.x(), (top + bottom) / 2, place.z()).add(way.scale(car.spec().length() / 2 + depth / 2 - moved));
        OBB front = new OBB(face.toVector3f(), new Vector3f(hull.extents().x, (float) (top - bottom) / 2, (float) depth / 2),
                new Quaternionf(hull.rotation()));
        for (Entity entity : level.getEntities(car, front.bounds(), EntitySelector.NO_SPECTATORS)) {
            if (entity instanceof AbstractVehicle other) {
                if (!other.isRailed() && !ridesTrain(other) && other.collision && other.getMainCubeOBB() != null
                        && OBB.isColliding(front, other.getMainCubeOBB().obb())) {
                    HitRouter.apply(level, other, () -> hit(level, car, other, way, speed));
                }
            } else if (entity instanceof LivingEntity living && !living.isPassenger() && OBB.isColliding(front, living.getBoundingBox())) {
                HitRouter.apply(level, living, () -> hit(level, car, living, way, speed));
            }
        }
    }

    private static boolean ridesTrain(AbstractVehicle vehicle) {
        return VehicleHarness.carrierOf(vehicle) instanceof AbstractVehicle carrier && (carrier.isRailed() || ridesTrain(carrier));
    }

    private static DamageSource source(ServerLevel level, AbstractVehicle by) {
        return VehicleDamageTypes.Sources.vehicleCollision(level.registryAccess(), by, by.getDriver(), null);
    }

    private static void hit(ServerLevel level, RailCar car, LivingEntity living, Vec3 way, double speed) {
        double closing = speed - living.getDeltaMovement().dot(way) * 20;
        if (closing <= 0) {
            return;
        }
        if (living instanceof ServerPlayer player) {
            BodyImpulses.ram(player, player.position().add(0, player.getBbHeight(), 0), way.scale(closing));
        }
        if (closing > HARMLESS) {
            living.hurt(source(level, car), (float) ((closing - HARMLESS) * HURT));
        }
        living.setDeltaMovement(living.getDeltaMovement().add(way.scale(closing / 20)).add(0, Math.min(0.4, closing / 40), 0));
        living.hurtMarked = true;
    }

    /** Damage of {@code lost} m/s taken by something that stays where it is. */
    static void crumple(ServerLevel level, RailCar car, double lost, double speed) {
        if (speed > HARMLESS) {
            car.hurt(source(level, car), (float) (WRECK * lost * car.laserMassKg() / 1000 * speed));
        }
    }

    /** Inelastic: both leave at one speed. */
    private static void hit(ServerLevel level, RailCar car, AbstractVehicle other, Vec3 way, double speed) {
        double closing = speed - other.getDeltaMovement().dot(way) * 20;
        if (closing <= 0) {
            return;
        }
        double own = car.laserMassKg();
        double met = other.laserMassKg();
        double lost = closing * met / (own + met);
        other.setDeltaMovement(other.getDeltaMovement().add(way.scale((closing - lost) / 20)));
        other.holdAwake();
        if (closing > HARMLESS) {
            float damage = (float) (WRECK * lost * own / 1000 * closing);
            other.hurt(source(level, car), damage);
            HitRouter.apply(level, car, () -> car.hurt(source(level, other), damage));
        }
        RailTraffic traffic = RailTraffic.of(level);
        traffic.ask(rail -> rail.trains().jolt(car.getUUID(), lost));
        if (lost > Trains.JOLT) {
            car.leave(traffic);
        }
    }
}

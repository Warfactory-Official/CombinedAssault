package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.geom.api.OBB;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.wf.combinedassault.dynamics.PhysicsEngine;
import com.wf.combinedassault.dynamics.VehicleSettings;
import com.wf.combinedassault.rail.RailContent;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.RailTraffic;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.rail.train.Trains;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Blocks standing on the track before the free end of a train. */
final class Obstacles {

    /** What lies lower passes under the car, above the rail head. */
    private static final double CLEARS = 0.3;
    private static final double REACH = 0.3;
    /** Slower counts as standing, m/s. */
    private static final double STANDS = 1e-4;

    private Obstacles() {
    }

    /** {@code moved}: way made since the last sweep. */
    static void sweep(ServerLevel level, RailCar car, RailTraffic traffic, RailTraffic.Place place, double moved) {
        int was = traffic.blocked(car.getUUID());
        int blocked = 0;
        for (int end = 1; end <= 2; end++) {
            boolean front = end == 1;
            double speed = Math.max(0, front ? place.speed() : -place.speed());
            if (speed < STANDS && (was & end) == 0) {
                continue;
            }
            if (!(front ? place.coupledFront() : place.coupledRear()) && !clear(level, car, traffic, place, front, speed, moved)) {
                blocked |= end;
            }
            BlockPos hit = struck(level, car, place, front, speed);
            if (hit != null) {
                blocked |= end;
                if (car.getDriver() instanceof ServerPlayer driver) {
                    driver.displayClientMessage(Component.translatable("rail.combinedassault.load_strikes", level.getBlockState(hit).getBlock().getName(),
                            hit.getX(), hit.getY(), hit.getZ()), true);
                }
            }
        }
        traffic.blocked(car.getUUID(), blocked);
        if ((blocked & ~was) != 0 && car.getDriver() instanceof ServerPlayer driver) {
            driver.displayClientMessage(Component.translatable("rail.combinedassault.blocked"), true);
        }
    }

    /** A block in the way of what stands on the car and reaches out over it, or null. */
    @Nullable
    private static BlockPos struck(ServerLevel level, RailCar car, RailTraffic.Place place, boolean front, double speed) {
        double yaw = Math.toRadians(place.yaw());
        double ahead = (front ? 1 : -1) * (REACH + speed / 20);
        Vec3 way = new Vec3(-Math.sin(yaw) * ahead, 0, Math.cos(yaw) * ahead);
        for (AbstractVehicle load : car.aboard()) {
            OBB box = load.getMainCubeOBB().obb();
            if (within(car.getMainCubeOBB().obb(), box)) {
                continue;
            }
            OBB next = box.copy();
            next.translate(way.x, way.y, way.z);
            AABB around = next.bounds();
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(around.minX, around.minY, around.minZ),
                    BlockPos.containing(around.maxX, around.maxY, around.maxZ))) {
                if (!level.isLoaded(pos)) {
                    continue;
                }
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.is(RailContent.TRACK)) {
                    continue;
                }
                VoxelShape shape = state.getCollisionShape(level, pos);
                if (!shape.isEmpty() && OBB.isColliding(next, shape.bounds().move(pos))) {
                    return pos.immutable();
                }
            }
        }
        return null;
    }

    /** Seen from above. */
    private static boolean within(OBB car, OBB load) {
        Quaternionf toCar = new Quaternionf(car.rotation()).conjugate();
        Vector3f at = load.centerVec().subtract(car.centerVec()).toVector3f().rotate(toCar);
        Vector3f x = new Vector3f(load.extents().x, 0, 0).rotate(load.rotation()).rotate(toCar).absolute();
        Vector3f y = new Vector3f(0, load.extents().y, 0).rotate(load.rotation()).rotate(toCar).absolute();
        Vector3f z = new Vector3f(0, 0, load.extents().z).rotate(load.rotation()).rotate(toCar).absolute();
        return Math.abs(at.x) + x.x + y.x + z.x <= car.extents().x && Math.abs(at.z) + x.z + y.z + z.z <= car.extents().z;
    }

    /** False when something there holds the car. */
    private static boolean clear(ServerLevel level, RailCar car, RailTraffic traffic, RailTraffic.Place place, boolean front,
                                 double speed, double moved) {
        double yaw = Math.toRadians(place.yaw());
        double pitch = Math.toRadians(place.pitch());
        double sign = front ? 1 : -1;
        Vec3 way = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)).scale(sign);
        Vec3 face = new Vec3(place.x(), place.y(), place.z()).add(way.scale(car.spec().length() / 2));
        var hull = car.getMainCubeOBB().obb();
        double high = hull.centerY() + hull.extents().y - place.y();
        double low = car.kind() == TrackKind.RAILS ? CLEARS : hull.centerY() - hull.extents().y - place.y();
        double ahead = REACH + speed / 20;
        AABB around = new AABB(face.add(way.scale(-moved)), face.add(way.scale(ahead)))
                .inflate(RailMap.HALF_WIDTH, 0, RailMap.HALF_WIDTH).expandTowards(0, high, 0).expandTowards(0, low, 0);
        double perHardness = VehicleSettings.current().ramBreakMomentum();
        double mass = car.laserMassKg();
        double momentum = mass * speed / 20;
        double left = momentum;
        boolean held = false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(around.minX, around.minY, around.minZ),
                BlockPos.containing(around.maxX, around.maxY, around.maxZ))) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.is(RailContent.TRACK) || state.is(RailContent.GIRDER)) {
                continue;
            }
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty() || !meets(shape.bounds().move(pos), face, way, moved, ahead, low, high)
                    || !(car.kind() == TrackKind.RAILS ? overTrack(level, pos, face.y) : underGirder(level, pos, face.y))) {
                continue;
            }
            float hardness = state.getDestroySpeed(level, pos);
            double cost = hardness * perHardness;
            if (!VehicleSettings.current().canDestroyBlock() || hardness < 0 || hardness >= PhysicsEngine.UNBREAKABLE_HARDNESS || cost > left) {
                held = true;
                continue;
            }
            left -= cost;
            BlockPos broken = pos.immutable();
            RailLevel.onOwner(level, broken, () -> level.destroyBlock(broken, false, car));
        }
        double lost = held ? speed : (momentum - left) / mass * 20;
        if (lost > 0) {
            Ram.crumple(level, car, lost, speed);
        }
        if (!held) {
            if (lost > 0) {
                traffic.ask(rail -> rail.trains().jolt(car.getUUID(), lost));
            }
            return true;
        }
        if (speed > Trains.JOLT) {
            // Keeps its speed: off the track the hull meets the block itself.
            car.leave(traffic);
            return true;
        }
        return false;
    }

    private static boolean meets(AABB box, Vec3 face, Vec3 way, double moved, double ahead, double low, double high) {
        Vec3 to = box.getCenter().subtract(face);
        double flat = Math.hypot(way.x, way.z);
        double along = (to.x * way.x + to.z * way.z) / flat;
        double aside = Math.abs(to.x * way.z - to.z * way.x) / flat;
        double half = (Math.abs(way.x) * box.getXsize() + Math.abs(way.z) * box.getZsize()) / flat / 2;
        double rail = face.y + along * way.y / flat;
        return aside <= RailMap.HALF_WIDTH && along + half > -moved && along - half < ahead
                && box.maxY > rail + low && box.minY < rail + high;
    }

    /** A car is wider than its girder. */
    private static boolean underGirder(ServerLevel level, BlockPos pos, double lineY) {
        int y = (int) Math.floor(lineY);
        for (BlockPos at : BlockPos.betweenClosed(pos.getX() - 1, y - 1, pos.getZ() - 1, pos.getX() + 1, y + 1, pos.getZ() + 1)) {
            if (level.getBlockState(at).is(RailContent.GIRDER)) {
                return true;
            }
        }
        return false;
    }

    private static boolean overTrack(ServerLevel level, BlockPos pos, double railY) {
        BlockPos.MutableBlockPos bed = new BlockPos.MutableBlockPos();
        int y = (int) Math.floor(railY);
        for (int dy = 1; dy >= -1; dy--) {
            if (level.getBlockState(bed.set(pos.getX(), y + dy, pos.getZ())).is(RailContent.TRACK)) {
                return true;
            }
        }
        return false;
    }
}

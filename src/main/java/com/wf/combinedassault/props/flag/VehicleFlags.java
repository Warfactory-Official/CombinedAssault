package com.wf.combinedassault.props.flag;

import com.wf.wflib.flag.api.FlagCarrier;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagImage;
import com.wf.wflib.flag.api.FlagRefusal;
import com.wf.wflib.flag.api.FlatSpot;
import com.wf.wflib.compat.api.WarforgeCompat;
import net.minecraft.world.entity.Entity;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.ballistics.hit.SurfaceMaterial;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.dynamics.part.SuspensionUnit;
import com.wf.combinedassault.dynamics.part.TrackUnit;
import com.wf.combinedassault.props.flag.message.ServerFlagSync;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import com.wf.combinedassault.vehicle.part.PartUnit;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;

/** Where a flag goes, and taking it off again. Cloth on a multirotor, wherever aimed: one banner under the belly. */
public final class VehicleFlags implements FlagCarrier {
    public static final double REACH = 5.0;
    public static final int MAX_FLAGS = 32;
    /** normal.up at or above: pole stands straight up; below its negative: no pole. */
    private static final float ROOF = 0.25f;
    /** Pole lean off a wall: up, out. */
    private static final float WALL_UP = 0.8f;
    private static final float WALL_OUT = 0.6f;
    /** |normal.up| above: no wall to hang a banner on. */
    private static final float WALL = 0.7f;
    private static final float BRACKET = 0.06f;
    private static final float SKIN = 0.008f;
    private static final double BELOW = 2;

    public VehicleFlags() {
    }

    @Override
    @Nullable
    public Hit aim(Player player, Vec3 from, Vec3 to) {
        Hit best = null;
        for (AbstractVehicle vehicle : player.level().getEntitiesOfClass(AbstractVehicle.class, new AABB(from, to).inflate(2))) {
            VehicleHits.Hit hit = vehicle.hits() == null ? null : vehicle.hits().surface(from, to);
            if (hit != null && (best == null || hit.fraction() < best.fraction())) {
                best = new Hit(vehicle, hit.fraction());
            }
        }
        return best;
    }

    @Override
    public boolean carries(Entity entity) {
        return entity instanceof AbstractVehicle;
    }

    @Override
    @Nullable
    public FlagRefusal place(ServerPlayer player, ItemStack stack, Entity entity, Vec3 from, Vec3 to, float aspect) {
        return entity instanceof AbstractVehicle vehicle && vehicle.inReach(player)
                ? place(player, stack, vehicle, from, to, aspect) : FlagRefusal.SILENT;
    }

    /** @return null: placed, one item used */
    @Nullable
    public static FlagRefusal place(ServerPlayer player, ItemStack stack, AbstractVehicle vehicle, Vec3 from, Vec3 to,
                                    float aspect) {
        if (!VehicleLock.check(vehicle, player)) {
            return FlagRefusal.SILENT;
        }
        if (vehicle.getDecorationUnits().values().stream().filter(FlagUnit.class::isInstance).count() >= MAX_FLAGS) {
            return FlagRefusal.FULL;
        }
        boolean painted = stack.is(FlagContent.PAINTED_FLAG.get());
        VehicleHits hits = vehicle.hits();
        VehicleHits.Hit hit = hits == null ? null : hits.surface(from, to);
        if (hit == null) {
            return FlagRefusal.MISSED;
        }
        FlagChoice choice = stack.get(FlagContent.FLAG_CHOICE.get());
        boolean belly = !painted && multirotor(vehicle);
        if (belly) {
            if (vehicle.getDecorationUnits().values().stream().anyMatch(u -> u instanceof FlagUnit f && f.hanging)) {
                return FlagRefusal.FULL;
            }
            hit = belly(vehicle, hits);
            if (hit == null) {
                return FlagRefusal.SURFACE;
            }
        }
        PartUnit<?> part = hits.part(hit.node());
        if (hit.material() == SurfaceMaterial.RUBBER || hits.model().nodes().get(hit.node()).mesh().disc() != null
                || part instanceof SuspensionUnit || part instanceof TrackUnit) {
            return FlagRefusal.SURFACE;
        }
        FlagUnit flag = new FlagUnit(UUID.randomUUID().toString(), vehicle);
        flag.painted = painted;
        flag.hanging = belly || !painted && choice.banner();
        flag.aspect = aspect;
        flag.choice = choice;
        Vector3f normal = new Vector3f(hit.normal()).normalize();
        Quaternionf frame = vehicle.rotYXZ();
        Vector3f up = frame.transform(new Vector3f(0, 1, 0));
        Vec3 point = hit.point();
        Quaternionf facing;
        if (flag.painted) {
            Vector3f top = Math.abs(normal.dot(up)) > 0.8f
                    ? Vec3.directionFromRotation(0, player.getYRot()).toVector3f() : new Vector3f(up);
            facing = FlatSpot.basis(top, normal);
            PartUnit<?> aimed = part;
            FlatSpot spot = FlatSpot.find((a, b) -> {
                VehicleHits.Hit probe = hits.surface(a, b);
                return probe == null || hits.part(probe.node()) != aimed ? null : probe.point();
            }, point, facing, choice.size().height, Mth.clamp(aspect, 0.5f, 2));
            if (spot == null) {
                return FlagRefusal.UNEVEN;
            }
            flag.roomWidth = spot.width();
            flag.roomHeight = spot.height();
            point = spot.centre().add(new Vec3(normal).scale(SKIN));
        } else if (!belly && choice.banner()) {
            if (Math.abs(normal.dot(up)) > WALL) {
                return FlagRefusal.SURFACE;
            }
            facing = FlatSpot.basis(up, new Vector3f(normal).sub(new Vector3f(up).mul(normal.dot(up))).normalize());
            point = point.add(new Vec3(normal).scale(BRACKET));
        } else if (belly) {
            facing = FlatSpot.basis(up, frame.transform(new Vector3f(0, 0, 1)));
            point = point.subtract(new Vec3(up).scale(SKIN));
        } else {
            float rise = normal.dot(up);
            if (rise < -ROOF) {
                return FlagRefusal.SURFACE;
            }
            Vector3f pole = rise >= ROOF ? up : up.mul(WALL_UP).add(new Vector3f(normal).mul(WALL_OUT)).normalize();
            // Cloth (+X) to the rear.
            Vector3f side = frame.transform(new Vector3f(1, 0, 0));
            facing = FlatSpot.basis(pole, side.sub(new Vector3f(pole).mul(side.dot(pole))).normalize());
        }
        Matrix4f node = hits.pose(hit.node(), point, new Matrix4f());
        flag.facing.set(node.getUnnormalizedRotation(new Quaternionf()).conjugate().mul(facing)).normalize();
        flag.baseBoneName = hits.model().nodes().get(hit.node()).mesh().name();
        flag.offsetFromBone = new Vec3(node.invert().transformPosition(new Vector3f()));
        if (flag.choice.image() instanceof FlagImage.Faction faction) {
            flag.factionFlag = WarforgeCompat.factionFlag(faction.id());
        }
        vehicle.getDecorationUnits().put(flag.getId(), flag);
        PacketDistributor.sendToPlayersTrackingEntity(vehicle, ServerFlagSync.of(flag));
        vehicle.level().playSound(null, point.x, point.y, point.z, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1, 1);
        stack.consume(1, player);
        return null;
    }

    private static boolean multirotor(AbstractVehicle vehicle) {
        return vehicle instanceof RotaryWingVehicle rotor && rotor.multirotor != null;
    }

    /** Lowest hull point under the middle, seen from below. */
    @Nullable
    private static VehicleHits.Hit belly(AbstractVehicle vehicle, VehicleHits hits) {
        Vec3 up = new Vec3(vehicle.rotYXZ().transform(new Vector3f(0, 1, 0)));
        Vec3 middle = hits.centre(node -> true);
        return hits.surface(middle.subtract(up.scale(BELOW)), middle.add(up.scale(BELOW)));
    }

    /** Flag under the crosshair in front of the hull, or null. */
    @Nullable
    public static FlagUnit pick(Player player, AbstractVehicle vehicle) {
        Vec3 from = player.getEyePosition();
        return pick(vehicle, from, from.add(player.getLookAngle().scale(REACH)));
    }

    @Nullable
    public static FlagUnit pick(AbstractVehicle vehicle, Vec3 from, Vec3 to) {
        if (vehicle.hits() == null) {
            return null;
        }
        VehicleHits.Hit hull = vehicle.hits().surface(from, to);
        double nearest = hull == null ? 1 : hull.fraction() + 0.1 / from.distanceTo(to);
        FlagUnit best = null;
        for (var unit : vehicle.getDecorationUnits().values()) {
            if (unit instanceof FlagUnit flag) {
                // Landed: the cloth is out of sight below the hull.
                double at = flag.hanging && hull != null && multirotor(vehicle) ? hull.fraction() : flag.clip(from, to);
                if (at < nearest) {
                    nearest = at;
                    best = flag;
                }
            }
        }
        return best;
    }

    public static boolean remove(ServerPlayer player, FlagUnit flag) {
        AbstractVehicle vehicle = flag.getVehicle();
        if (!VehicleLock.check(vehicle, player) || !vehicle.getDecorationUnits().remove(flag.getId(), flag)) {
            return false;
        }
        PacketDistributor.sendToPlayersTrackingEntity(vehicle, ServerFlagSync.removed(flag));
        vehicle.level().playSound(null, vehicle.blockPosition(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1, 1);
        if (!player.getAbilities().instabuild) {
            ItemStack stack = flag.item();
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
        return true;
    }
}

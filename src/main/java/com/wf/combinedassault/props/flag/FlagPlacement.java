package com.wf.combinedassault.props.flag;

import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.ballistics.hit.SurfaceMaterial;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.dynamics.part.SuspensionUnit;
import com.wf.combinedassault.dynamics.part.TrackUnit;
import com.wf.combinedassault.props.PropsContent;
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
public final class FlagPlacement {
    public static final double REACH = 5.0;
    public static final int MAX_FLAGS = 32;
    /** normal.up at or above: pole stands straight up; below its negative: no pole. */
    private static final float ROOF = 0.25f;
    /** Pole lean off a wall: up, out. */
    private static final float WALL_UP = 0.8f;
    private static final float WALL_OUT = 0.6f;
    /** Painted flag, blocks: rise it covers, drop it bridges; higher fittings poke through. */
    private static final float FLAT = 0.03f;
    private static final float GROOVE = 0.05f;
    private static final float STUD_HEIGHT = 0.2f;
    /** Share of the area fittings may take. */
    private static final float STUDS = 0.15f;
    /** Probe spacing: chosen size / CELLS; {@link #SMALLEST} in cells. */
    private static final int CELLS = 8;
    private static final int SMALLEST = 2;
    private static final float SKIN = 0.008f;
    private static final double BELOW = 2;

    public enum Refusal {
        MISSED, SURFACE, UNEVEN, FULL, LOCKED
    }

    public record Aim(AbstractVehicle vehicle, Vec3 from, Vec3 to) {
    }

    private FlagPlacement() {
    }

    /** Vehicle surface under the crosshair, not behind a block. */
    @Nullable
    public static Aim aim(Player player) {
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getLookAngle().scale(REACH));
        HitResult block = player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
        AbstractVehicle best = null;
        double nearest = Double.MAX_VALUE;
        for (AbstractVehicle vehicle : player.level().getEntitiesOfClass(AbstractVehicle.class,
                new AABB(from, end).inflate(2))) {
            VehicleHits.Hit hit = vehicle.hits() == null ? null : vehicle.hits().surface(from, end);
            if (hit != null && hit.fraction() < nearest) {
                nearest = hit.fraction();
                best = vehicle;
            }
        }
        return best == null ? null : new Aim(best, from, to);
    }

    /** @return null: placed, one item used */
    @Nullable
    public static Refusal place(ServerPlayer player, ItemStack stack, AbstractVehicle vehicle, Vec3 from, Vec3 to,
                                float aspect) {
        if (!VehicleLock.check(vehicle, player)) {
            return Refusal.LOCKED;
        }
        if (vehicle.getDecorationUnits().values().stream().filter(FlagUnit.class::isInstance).count() >= MAX_FLAGS) {
            return Refusal.FULL;
        }
        boolean painted = ((FlagItem) stack.getItem()).painted;
        VehicleHits hits = vehicle.hits();
        VehicleHits.Hit hit = hits == null ? null : hits.surface(from, to);
        if (hit == null) {
            return Refusal.MISSED;
        }
        boolean hanging = !painted && vehicle instanceof RotaryWingVehicle rotor && rotor.multirotor != null;
        if (hanging) {
            if (vehicle.getDecorationUnits().values().stream().anyMatch(u -> u instanceof FlagUnit f && f.hanging)) {
                return Refusal.FULL;
            }
            hit = belly(vehicle, hits);
            if (hit == null) {
                return Refusal.SURFACE;
            }
        }
        PartUnit<?> part = hits.part(hit.node());
        if (hit.material() == SurfaceMaterial.RUBBER || hits.model().nodes().get(hit.node()).mesh().disc() != null
                || part instanceof SuspensionUnit || part instanceof TrackUnit) {
            return Refusal.SURFACE;
        }
        FlagUnit flag = new FlagUnit(UUID.randomUUID().toString(), vehicle);
        flag.painted = painted;
        flag.hanging = hanging;
        flag.choice = stack.get(PropsContent.FLAG_CHOICE.get());
        Vector3f normal = new Vector3f(hit.normal()).normalize();
        Quaternionf frame = vehicle.rotYXZ();
        Vector3f up = frame.transform(new Vector3f(0, 1, 0));
        Vec3 point = hit.point();
        Quaternionf facing;
        if (flag.painted) {
            Vector3f top = Math.abs(normal.dot(up)) > 0.8f
                    ? Vec3.directionFromRotation(0, player.getYRot()).toVector3f() : new Vector3f(up);
            facing = basis(top, normal);
            Vec3 centre = fit(flag, hits, hit, normal, facing, Mth.clamp(aspect, 0.5f, 2));
            if (centre == null) {
                return Refusal.UNEVEN;
            }
            point = centre.add(new Vec3(normal).scale(SKIN));
        } else if (hanging) {
            facing = basis(up, frame.transform(new Vector3f(0, 0, 1)));
            point = point.subtract(new Vec3(up).scale(SKIN));
        } else {
            float rise = normal.dot(up);
            if (rise < -ROOF) {
                return Refusal.SURFACE;
            }
            Vector3f pole = rise >= ROOF ? up : up.mul(WALL_UP).add(new Vector3f(normal).mul(WALL_OUT)).normalize();
            // Cloth (+X) to the rear.
            Vector3f side = frame.transform(new Vector3f(1, 0, 0));
            facing = basis(pole, side.sub(new Vector3f(pole).mul(side.dot(pole))).normalize());
        }
        Matrix4f node = hits.pose(hit.node(), point, new Matrix4f());
        flag.facing.set(node.getUnnormalizedRotation(new Quaternionf()).conjugate().mul(facing)).normalize();
        flag.baseBoneName = hits.model().nodes().get(hit.node()).mesh().name();
        flag.offsetFromBone = new Vec3(node.invert().transformPosition(new Vector3f()));
        if (flag.choice.image() instanceof FlagImage.Faction faction) {
            flag.factionFlag = FactionFlags.of(faction.id());
        }
        vehicle.getDecorationUnits().put(flag.getId(), flag);
        PacketDistributor.sendToPlayersTrackingEntity(vehicle, ServerFlagSync.of(flag));
        vehicle.level().playSound(null, point.x, point.y, point.z, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1, 1);
        stack.consume(1, player);
        return null;
    }

    /** Lowest hull point under the middle, seen from below. */
    @Nullable
    private static VehicleHits.Hit belly(AbstractVehicle vehicle, VehicleHits hits) {
        Vec3 up = new Vec3(vehicle.rotYXZ().transform(new Vector3f(0, 1, 0)));
        Vec3 middle = hits.centre(node -> true);
        return hits.surface(middle.subtract(up.scale(BELOW)), middle.add(up.scale(BELOW)));
    }

    /** Rotation with +Z = {@code z} (unit), +Y nearest {@code y}. */
    private static Quaternionf basis(Vector3f y, Vector3f z) {
        Vector3f x = new Vector3f(y).cross(z).normalize();
        return new Quaternionf().setFromNormalized(new Matrix3f(x, new Vector3f(z).cross(x), z));
    }

    /**
     * Largest flat room up to the chosen size that contains the aimed point, moved off edges before it shrinks.
     *
     * @return its centre on the surface's highest covered rise, or null
     */
    @Nullable
    private static Vec3 fit(FlagUnit flag, VehicleHits hits, VehicleHits.Hit aimed, Vector3f normal,
                            Quaternionf facing, float aspect) {
        Vec3 out = new Vec3(normal);
        float height = flag.choice.size().height;
        Vec3 right = new Vec3(facing.transform(new Vector3f(1, 0, 0))).scale(height * aspect / CELLS);
        Vec3 top = new Vec3(facing.transform(new Vector3f(0, 1, 0))).scale(height / CELLS);
        int side = 2 * CELLS + 1;
        // Rise per grid point; +inf: a fitting pokes through; NaN: edge, gap or another part.
        double[] rise = new double[side * side];
        for (int i = 0; i < side; i++) {
            for (int j = 0; j < side; j++) {
                Vec3 at = aimed.point().add(right.scale(i - CELLS)).add(top.scale(j - CELLS));
                VehicleHits.Hit hit = hits.surface(at.add(out.scale(STUD_HEIGHT)), at.subtract(out.scale(GROOVE)));
                double r = hit == null ? Double.NaN : hit.point().subtract(at).dot(out);
                rise[i * side + j] = r > FLAT ? Double.POSITIVE_INFINITY
                        : hit != null && hits.part(hit.node()) != hits.part(aimed.node()) ? Double.NaN : r;
            }
        }
        for (int cells = CELLS; cells >= SMALLEST; cells--) {
            Vec3 best = null;
            int nearest = Integer.MAX_VALUE;
            for (int i = CELLS - cells; i <= CELLS; i++) {
                for (int j = CELLS - cells; j <= CELLS; j++) {
                    int di = 2 * i + cells - 2 * CELLS;
                    int dj = 2 * j + cells - 2 * CELLS;
                    int off = di * di + dj * dj;
                    double bump = off < nearest ? bump(rise, side, i, j, cells) : Double.NaN;
                    if (!Double.isNaN(bump)) {
                        nearest = off;
                        best = aimed.point().add(right.scale(di / 2.0)).add(top.scale(dj / 2.0)).add(out.scale(bump));
                    }
                }
            }
            if (best != null) {
                flag.roomHeight = height * cells / CELLS;
                flag.roomWidth = flag.roomHeight * aspect;
                return best;
            }
        }
        return null;
    }

    private static double bump(double[] rise, int side, int i0, int j0, int cells) {
        double highest = 0;
        int studs = 0;
        for (int i = i0; i <= i0 + cells; i++) {
            for (int j = j0; j <= j0 + cells; j++) {
                double r = rise[i * side + j];
                if (Double.isNaN(r)) {
                    return Double.NaN;
                }
                if (Double.isInfinite(r)) {
                    studs++;
                } else {
                    highest = Math.max(highest, r);
                }
            }
        }
        return studs > STUDS * (cells + 1) * (cells + 1) ? Double.NaN : highest;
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
                double at = flag.hanging && hull != null ? hull.fraction() : flag.clip(from, to);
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

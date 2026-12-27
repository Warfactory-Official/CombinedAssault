package com.wf.combinedassault.naval;

import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.naval.data.ShipVehicleData;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * Where a shipyard launches a ship: bow away from its quay, afloat at the waterline.
 *
 * @param origin of the ship
 * @param yaw    degrees, a multiple of 90
 * @param hull   from the keel to the surface
 */
public record ShipBerth(ResourceLocation ship, Vec3 origin, float yaw, AABB hull) {

    /** Blocks between quay and dock. */
    private static final double GAP = 2;

    /** Cranes that build a ship this long. */
    public static int cranes(double length) {
        return Math.clamp((int) Math.round(length / 25), 2, 8);
    }

    /** Dock beyond either end of the ship, where cranes are left. */
    public static float apron(double length) {
        return Math.max(3, (float) length * 0.03F) * ((cranes(length) + 1) / 2);
    }

    /**
     * @param quay    middle of the quay's edge; {@code y} ignored
     * @param surface of the water
     * @return null: not a ship
     */
    @SuppressWarnings("rawtypes")
    public static @Nullable ShipBerth of(ResourceLocation ship, Vec3 quay, float yaw, double surface) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(ship);
        if (data.isEmpty() || !(data.get() instanceof ShipVehicleData own)) {
            return null;
        }
        return at(ship, flat(own), own.getCenterOffset(), own.params.waterline, own.params.draft, quay, yaw, surface);
    }

    /** {@link BaseVehicleData#footprint} leaves the main hull out: NaN when that is the only box. */
    private static AABB flat(ShipVehicleData ship) {
        VehicleCubeOBB main = ship.getVehicleStructObbs().mainCubeOBB();
        Vec3 half = Vec3.ZERO.add(main.getWidth() / 2, 0, main.getDepth() / 2), middle = main.offset().multiply(1, 0, 1);
        AABB hull = new AABB(middle.subtract(half), middle.add(half));
        return ship.getStructureLength() > 0 ? hull.minmax(ship.footprint(Vec3.ZERO, 0, 0)) : hull;
    }

    /** @param flat at yaw 0; {@code centre}: entities turn about it, footprints about the origin */
    static ShipBerth at(ResourceLocation ship, AABB flat, Vec3 centre, double waterline, double draft, Vec3 quay, float yaw, double surface) {
        double length = flat.getZsize();
        double out = GAP + apron(length) - flat.minZ;
        float turn = -yaw * Mth.DEG_TO_RAD;
        Vec3 middle = Vec3.ZERO.add((flat.minX + flat.maxX) / 2, 0, 0);
        Vec3 at = Vec3.ZERO.add(quay.x, surface - waterline, quay.z).add(Vec3.ZERO.add(-middle.x, 0, out).yRot(turn))
                .subtract(turned(Vec3.ZERO, centre, turn));
        Vec3 a = at.add(turned(Vec3.ZERO.add(flat.minX, 0, flat.minZ), centre, turn));
        Vec3 b = at.add(turned(Vec3.ZERO.add(flat.maxX, 0, flat.maxZ), centre, turn));
        return new ShipBerth(ship, at, yaw,
                new AABB(a.x, surface - Math.max(0, draft), a.z, b.x, surface, b.z));
    }

    private static Vec3 turned(Vec3 point, Vec3 centre, float turn) {
        Vec3 flat = Vec3.ZERO.add(centre.x, 0, centre.z);
        return point.subtract(flat).yRot(turn).add(flat);
    }

    /** Loaded, water down to the keel, nobody in the way. By heightmaps: a carrier's box is 2.6M blocks. */
    public static boolean clear(Level level, AABB hull) {
        WaterColumn column = new WaterColumn();
        for (int x = Mth.floor(hull.minX); x <= Mth.floor(hull.maxX); x++) {
            for (int z = Mth.floor(hull.minZ); z <= Mth.floor(hull.maxZ); z++) {
                if (!column.sample(level, x + 0.5, z + 0.5, hull.maxY) || Math.abs(column.surfaceY - hull.maxY) > 0.5
                        || column.bedY > hull.minY) {
                    return false;
                }
            }
        }
        return level.getEntities((Entity) null, hull.expandTowards(0, 3, 0), entity -> !entity.isSpectator()
                && (entity instanceof Player || entity instanceof AbstractVehicle)).isEmpty();
    }

    /** Vehicles where the ship goes. */
    public static List<AbstractVehicle> lying(Level level, Vec3 origin, AABB hull) {
        double near = Math.max(hull.getXsize(), hull.getZsize()) * 0.25;
        return level.getEntitiesOfClass(AbstractVehicle.class, hull.expandTowards(0, 3, 0),
                vehicle -> vehicle.position().subtract(origin).horizontalDistance() < near);
    }
}

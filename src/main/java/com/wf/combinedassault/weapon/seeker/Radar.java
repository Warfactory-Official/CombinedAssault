package com.wf.combinedassault.weapon.seeker;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.recon.api.Band;
import net.minecraft.util.Mth;
import com.wf.combinedassault.radar.RadarUnit;
import com.wf.combinedassault.vehicle.ClientTracking;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.missile.api.SeekerDecoy;
import com.wf.wflib.round.api.RocketEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

public class Radar {

    public static Entity checkTarget(Entity fromEntity, List<Entity> entities, Entity target) {
        if (!entities.contains(target)) {
            return null;
        }
        List<SeekerDecoy> obstructions = entities.stream()
                .filter(entity -> foolsRadar(entity) && near(entity, target))
                .map(SeekerDecoy.class::cast)
                .toList();
        int rcsWeight = rcsWeight(fromEntity, target);
        int totalWeight = rcsWeight + obstructions.size();
        if (totalWeight == 0) {
            return target;
        }
        int randomIndex = ThreadLocalRandom.current().nextInt(totalWeight);
        if (randomIndex < rcsWeight) {
            return target;
        } else {
            return (Entity) obstructions.get(randomIndex - rcsWeight);
        }
    }

    public static List<Entity> scanTargets(Entity radarOwner, Vec3 worldRadarPosition, double maxScanDistance, Function<Vec3, Boolean> check) {
        Level level = radarOwner.level();
        Ground ground = Ground.of(level);
        List<Entity> scannedEntities = new ArrayList<>();
        double maxScanDistanceSqr = maxScanDistance * maxScanDistance;
        AABB scanBox = new AABB(worldRadarPosition.subtract(maxScanDistance, maxScanDistance, maxScanDistance),
                worldRadarPosition.add(maxScanDistance, maxScanDistance, maxScanDistance));
        for (Entity entity : level.isClientSide() ? getClientLevelEntities(radarOwner, scanBox) : inside(level, radarOwner, scanBox)) {
            if (entity.getVehicle() != null
                    || !entity.isAlive()
                    || entity instanceof PartEntity<?>
                    || entity.getBoundingBox().getSize() < 1 && !(entity instanceof RocketEntity)
                    || ground.distanceSq(radarOwner.position(), entity.position()) > maxScanDistanceSqr) {
                continue;
            }
            if (!check.apply(ground.seen(worldRadarPosition, entity.getBoundingBox().getCenter()))) {
                continue;
            }
            scannedEntities.add(entity);
        }
        return scannedEntities;
    }

    public static List<Entity> detectTargets(Entity radarOwner, Vec3 worldRadarPosition, double maxScanDistance, boolean antiGround, Function<Vec3, Boolean> check) {
        Level level = radarOwner.level();
        Ground ground = Ground.of(level);
        List<Entity> detectedEntities = new ArrayList<>();
        List<SeekerDecoy> decoys = new ArrayList<>();
        double maxScanDistanceSqr = maxScanDistance * maxScanDistance;
        AABB scanBox = new AABB(worldRadarPosition.subtract(maxScanDistance, maxScanDistance, maxScanDistance),
                worldRadarPosition.add(maxScanDistance, maxScanDistance, maxScanDistance));
        for (Entity entity : level.isClientSide() ? getClientLevelEntities(radarOwner, scanBox) : inside(level, radarOwner, scanBox)) {
            float rcs = 1;
            if (entity instanceof AbstractVehicle vehicle) {
                if (vehicle.isDestroyed()) {
                    continue;
                } else {
                    rcs = vehicle.physicsEngine.radarCrossSection;
                }
            }
            if (entity.getVehicle() != null
                    || !entity.isAlive()
                    || entity instanceof PartEntity<?>
                    || entity.getBoundingBox().getSize() < 1 && !(entity instanceof RocketEntity)
                    || ground.distanceSq(radarOwner.position(), entity.position()) > maxScanDistanceSqr * Mth.square(rcs * reach(entity))) {
                continue;
            }
            if (!check.apply(ground.seen(worldRadarPosition, entity.getBoundingBox().getCenter()))) {
                continue;
            }
            // Non-look-down radar: skip targets masked by ground clutter (ray past target dips below terrain).
            if (!antiGround) {
                Vec3 entityPos = ground.seen(worldRadarPosition, entity.position());
                Vec3 checkPos = entityPos.add(entityPos.subtract(worldRadarPosition).normalize().scale(128));
                if (checkPos.y < radarOwner.level().getHeight(Heightmap.Types.MOTION_BLOCKING, radarOwner.getBlockX(), radarOwner.getBlockZ())) {
                    continue;
                }
            }
            detectedEntities.add(entity);
            if (foolsRadar(entity)) {
                decoys.add((SeekerDecoy) entity);
            }
        }
        detectedEntities.removeIf(target -> {
            if (!(target instanceof SeekerDecoy)) {
                long nearby = decoys.stream().filter(ob -> near((Entity) ob, target)).count();
                int weight = rcsWeight(radarOwner, target);
                int totalWeight = weight + (int) nearby;
                if (totalWeight == 0) {
                    return false;
                }
                int randomIndex = ThreadLocalRandom.current().nextInt(totalWeight);
                return randomIndex >= weight;
            }
            return false;
        });
        return detectedEntities;
    }

    public static Entity findTarget(RadarUnit radarUnit, float fov, WeaponUnit weaponUnit) {
        if (radarUnit == null) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.getMainCamera();
        Entity bestEntity = null;
        double minDegree = Double.MAX_VALUE;
        double maxScanDistanceSqr = radarUnit.getMaxScanDistance() * radarUnit.getMaxScanDistance();
        Vec3 worldedRadarPosition = radarUnit.worldRadarPosition();
        Ground ground = Ground.of(radarUnit.getVehicle().level());
        for (RadarUnit.DetectedObject detectedObject : radarUnit.getDetectedEntities().values()) {
            Entity entity = detectedObject.entity;
            float rcs = 1;
            if (entity instanceof AbstractVehicle vehicle) {
                rcs = vehicle.physicsEngine.radarCrossSection;
            }
            if (entity == camera.getEntity()
                    || entity.getVehicle() != null
                    || entity == radarUnit.getVehicle()
                    || !entity.isAlive()
                    || entity.isSpectator()
                    || entity.getBoundingBox().getSize() < 1 && !(entity instanceof RocketEntity)
                    || ground.distanceSq(worldedRadarPosition, entity.position()) > maxScanDistanceSqr * Mth.square(rcs * reach(entity))) {
                continue;
            }
            Vec3 vLock = ground.seen(weaponUnit.worldPivotPosition(), entity.getBoundingBox().getCenter())
                    .subtract(weaponUnit.worldPivotPosition());
            Vec3 vAim = weaponUnit.worldVec();
            double degree = Math.toDegrees(VectorUtil.angleBetween(vLock, vAim));
            if (degree <= fov && degree < minDegree) {
                minDegree = degree;
                bestEntity = entity;
            }
        }
        return bestEntity;
    }

    public static List<Entity> getClientLevelEntities(Entity radarOwner, AABB scanBox) {
        List<Entity> entities = new ArrayList<>();
        HashSet<Integer> entityIds = new HashSet<>();
        inside(radarOwner.level(), radarOwner, scanBox).forEach(entity -> {
            entities.add(entity);
            entityIds.add(entity.getId());
        });
        entities.addAll(ClientTracking.get().serverEntities.values().stream()
                .filter(serverEntity -> !entityIds.contains(serverEntity.entity.getId()))
                .map(serverEntity -> serverEntity.entity)
                .toList());
        return entities;
    }

    private static List<Entity> inside(Level level, Entity except, AABB box) {
        List<AABB> areas = Ground.of(level).areas(box);
        List<Entity> out = level.getEntities(except, areas.get(0));
        for (int i = 1; i < areas.size(); i++) {
            out.addAll(level.getEntities(except, areas.get(i)));
        }
        return out;
    }

    private static boolean near(Entity a, Entity b) {
        return Ground.of(a.level()).distanceSq(a.position(), b.position()) < 16 * 16;
    }

    private static float reach(Entity entity) {
        return entity.level().isClientSide() ? ClientTracking.get().reach(entity) : 1;
    }

    private static boolean foolsRadar(Entity entity) {
        return entity instanceof SeekerDecoy decoy && decoy.decoyStrength(Band.RADAR) > 0;
    }

    public static int rcsWeight(Entity radarEntity, Entity target) {
        Vec3 from = radarEntity.position();
        Turn there = Ground.of(target.level()).view(from.x, from.z, target.getX(), target.getZ());
        double v39 = Math.abs(there.direction(target.getDeltaMovement())
                .dot(there.point(target.position()).subtract(from).normalize()));
        float rcs = 1;
        if (target instanceof AbstractVehicle vehicle) {
            rcs = vehicle.physicsEngine.radarCrossSection;
        }
        // y = ln(1 + speed * rcs) * scale
        return (int) (Math.log1p(v39 * rcs) * 1000);
    }

}

package com.wf.combinedassault.weapon.seeker;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.VehicleMissile;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.grenade.api.SightBlocker;
import com.wf.wflib.missile.api.SeekerDecoy;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

import java.util.Optional;

public class Infrared {

    public static Entity checkTarget(WeaponUnit weaponUnit, Entity target) {
        Optional<AbstractVehicleWeapon<?>> weaponOptional = weaponUnit.getCurrentWeapon();
        Vec3 checkStart = weaponUnit.worldPivotPosition();
        Vec3 checkEnd = Ground.of(target.level()).seen(checkStart, target.getBoundingBox().getCenter());
        if (weaponOptional.isPresent() && weaponOptional.get() instanceof VehicleMissile missile) {
            weaponUnit = missile.getWeaponUnit();
            checkStart = missile.getWeaponUnit().worldPivotPosition();
            Vec3 vLock = checkEnd.subtract(checkStart);
            Vec3 vAim = weaponUnit.worldVec();
            if (Math.toDegrees(VectorUtil.angleBetween(vLock, vAim)) > missile.seekerFov()) {
                return null;
            }
        }
        AbstractVehicle vehicle = weaponUnit.getVehicle();
        for (Ground.Leg leg : Ground.of(target.level()).legs(checkStart, checkEnd)) {
            if (SightLine.blocked(vehicle, leg.from(), leg.to())) {
                return null;
            }
            EntityHitResult entityHit = VectorUtil.hitEntity(vehicle, leg.from(), leg.to());
            if (entityHit != null) {
                Entity entity = entityHit.getEntity();
                if (entity instanceof SightBlocker) {
                    return null;
                }
                if (entity instanceof SeekerDecoy) {
                    return entity;
                }
            }
        }
        return target;
    }

    public static Entity findTarget(WeaponUnit weaponUnit, float fov) {
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.getMainCamera();
        Entity bestEntity = null;
        AbstractVehicle vehicle = weaponUnit.getVehicle();
        Ground ground = Ground.of(vehicle.level());
        double minDegree = Double.MAX_VALUE;
        Vec3 worldPivotPosition = weaponUnit.worldPivotPosition();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity == camera.getEntity()
                    || entity.getVehicle() != null
                    || entity == weaponUnit.getVehicle()
                    || !entity.isAlive()
                    || entity instanceof PartEntity<?>
                    || entity.isSpectator()
                    || entity.getBoundingBox().getSize() < 1
                    || ground.distance(worldPivotPosition, entity.position()) > 512) {
                continue;
            }
            if (SightLine.hidden(vehicle, worldPivotPosition, entity.getEyePosition())) {
                continue;
            }
            Vec3 vLock = ground.seen(worldPivotPosition, entity.getBoundingBox().getCenter()).subtract(worldPivotPosition);
            Vec3 vAim = weaponUnit.worldVec();
            double degree = Math.toDegrees(VectorUtil.angleBetween(vLock, vAim));
            if (degree <= fov && degree < minDegree) {
                minDegree = degree;
                bestEntity = entity;
            }
        }
        return bestEntity;
    }

}

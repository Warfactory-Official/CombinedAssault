package com.wf.combinedassault.weapon.seeker;

import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.grenade.api.SightBlocker;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public class ElectroOptical {

    public static Entity checkTarget(WeaponUnit weaponUnit, Entity target) {
        if (SightLine.hidden(weaponUnit.getVehicle(), weaponUnit.worldPivotPosition(),
                target.getBoundingBox().getCenter())) {
            return null;
        }
        return target;
    }

    public static Entity findTarget(WeaponUnit weaponUnit, Vec3 lookAtPos) {
        Vec3 opticalSightPosition = weaponUnit.worldOpticalSightPosition(1f);
        Vec3 direction = lookAtPos.subtract(opticalSightPosition).normalize();
        EntityHitResult entityHit = VectorUtil.hitEntity(weaponUnit.getVehicle(), opticalSightPosition, opticalSightPosition.add(direction.scale(LocalVehiclePlayer.renderDistance())));
        if (entityHit != null) {
            Entity entity = entityHit.getEntity();
            if (entity instanceof SightBlocker) {
                return null;
            } else {
                return entity;
            }
        } else {
            return null;
        }
    }

}

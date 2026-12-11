package com.wf.combinedassault.weapon;

import com.wf.combinedassault.indirect.RoundSpec;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.data.VehicleSprayPodWeaponData;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.mist.api.spray.SprayJet;
import com.wf.wflib.mist.api.spray.SprayJetEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.List;

/** {@link VehicleSprayPod} tank, one {@link SprayJetEntity} per aim context per shot toward the aim point. */
public class VehicleSprayJet extends VehicleSprayPod {

    public VehicleSprayJet(AbstractVehicle vehicle, WeaponUnit unit, int index, VehicleSprayPodWeaponData data,
                           String serializeId) {
        super(vehicle, unit, index, data, serializeId);
    }

    @Override
    public boolean shoot(List<AimContext> aimContexts, LivingEntity shooter) {
        Fluid fluid = fluid();
        if (!weaponUnit.supported() || isCoolingDown() || fluid == Fluids.EMPTY || remainAmmo < getData().mbPerShot
                || aimContexts.isEmpty() || !(vehicle.level() instanceof ServerLevel level) || !spunUp()) {
            return false;
        }
        Entity owner = weaponUnit.getRootParentWeaponUnit().getOwner();
        for (AimContext aim : aimContexts) {
            Vec3 direction = aim.position == null ? weaponUnit.worldVec() : aim.position.subtract(aim.from);
            SprayJetEntity.fire(level, fluid, aim.from, direction, owner != null ? owner : vehicle);
        }
        drain(getData().mbPerShot, FluidAction.EXECUTE);
        markShot();
        return true;
    }

    @Nullable
    @Override
    public RoundSpec leadSpec() {
        Fluid fluid = fluid();
        if (fluid == Fluids.EMPTY) {
            return null;
        }
        SprayJet jet = SprayJetEntity.jetOf(fluid);
        return new RoundSpec(jet.speed(), 1.0 - jet.airDrag(), jet.gravity(), jet.maxAge());
    }
}

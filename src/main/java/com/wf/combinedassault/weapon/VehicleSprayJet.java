package com.wf.combinedassault.weapon;

import com.wf.combinedassault.indirect.RoundSpec;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.data.VehicleSprayPodWeaponData;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.mist.api.spray.SprayJet;
import com.wf.wflib.mist.api.spray.SprayJets;
import com.wf.wflib.mist.api.spray.SprayStream;
import com.wf.wflib.mist.api.spray.Sprays;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.List;

/** {@link VehicleSprayPod} tank, one parcel ({@link Sprays#jet}) per aim context per shot toward the aim point. */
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
        SprayStream stream = new SprayStream(owner != null ? owner : vehicle, getIndex(), null, false, null);
        for (AimContext aim : aimContexts) {
            Vec3 direction = aim.position == null ? weaponUnit.worldVec() : Ground.of(level).seen(aim.from, aim.position).subtract(aim.from);
            Sprays.jet(level, stream, fluid, aim.from, direction, 0F, 1);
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
        SprayJet jet = SprayJets.of(fluid);
        return new RoundSpec(jet.speed(), 1.0 - jet.airDrag(), jet.gravity(), jet.maxAge());
    }
}

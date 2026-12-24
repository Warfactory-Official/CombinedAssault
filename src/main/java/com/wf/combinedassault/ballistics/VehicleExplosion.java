package com.wf.combinedassault.ballistics;

import com.wf.combinedassault.ballistics.message.ServerVehicleExplosion;
import com.wf.combinedassault.vehicle.VehicleDamageTypes;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.GroundVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.ordnance.Munitions;
import com.wf.combinedassault.weapon.part.BarrelCharge;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.core.api.ViewRange;
import com.wf.wflib.explosion.api.BlastPayload;
import com.wf.wflib.explosion.api.EntityProcessorCross;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.explosion.api.PlayerProcessorStandard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

public final class VehicleExplosion {

    private static final float AMMUNITION_SCALE = 1.5f;

    private VehicleExplosion() {
    }

    /** A ground vehicle's large-bore gun has a shell loaded or in the stores. Server. */
    public static boolean shellsAboard(AbstractVehicle vehicle) {
        if (!(vehicle instanceof GroundVehicle)) {
            return false;
        }
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part instanceof WeaponUnit unit) {
                for (AbstractVehicleWeapon<?> weapon : unit.weapons) {
                    if (Munitions.caliber(weapon.solutionRound()) >= BarrelCharge.LARGE_BORE_MM
                            && (weapon.hasAmmo() || weapon.hasStorageAmmo())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static BlastPayload payload(float radius) {
        return BlastPayload.ofSize(2 * radius).withThermal(2 * radius);
    }

    public static void detonate(AbstractVehicle wreck, @Nullable Entity killer, boolean ammunition) {
        Vec3 at = wreck.position();
        float radius = wreck.mainBox().extents().z * (ammunition ? AMMUNITION_SCALE : CargoSpill.blast(wreck));
        DamageSource source = VehicleDamageTypes.Sources.explosion(wreck.level().registryAccess(), wreck, killer, at);
        new ExplosionAEF(wreck.level(), at.x, at.y, at.z, radius, wreck)
                .payload(payload(radius))
                .setEntityProcessor(new EntityProcessorCross() {
                    @Override
                    public void attackEntity(Entity entity, ExplosionAEF explosion, float amount, Vec3 aim) {
                        entity.hurt(source, amount);
                    }
                })
                .setPlayerProcessor(new PlayerProcessorStandard())
                .setSFX((explosion, level, x, y, z, size) -> {
                    ServerVehicleExplosion packet = new ServerVehicleExplosion(killer == null ? -1 : killer.getId(), x, y, z, size,
                            ammunition);
                    double range = ViewRange.fx();
                    for (ServerPlayer player : ((ServerLevel) level).getPlayers(p -> p.distanceToSqr(x, y, z) < range * range)) {
                        PacketDistributor.sendToPlayer(player, packet);
                    }
                })
                .explode();
        CargoSpill.release((ServerLevel) wreck.level(), wreck);
    }
}

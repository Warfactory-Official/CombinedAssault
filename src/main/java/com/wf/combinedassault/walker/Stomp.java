package com.wf.combinedassault.walker;

import com.wf.combinedassault.vehicle.VehicleDamageTypes;
import com.wf.wflib.damage.api.BodyImpulses;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A foot coming down on the living: hurt by the weight on it, players thrown clear. */
final class Stomp {

    /** Damage per tonne on the foot. */
    private static final double HURT = 6;
    /** Speed a player leaves with, m/s. */
    private static final double AWAY = 7, UP = 2.5;
    private static final double DEPTH = 0.5;

    private Stomp() {
    }

    static void land(WalkerVehicle walker, Vec3 sole, double radius) {
        float damage = (float) (HURT * walker.laserMassKg() / 1000 / walker.getSuspensionUnits().size());
        AABB under = AABB.ofSize(sole, 2 * radius, 2 * DEPTH, 2 * radius);
        for (LivingEntity victim : walker.level().getEntitiesOfClass(LivingEntity.class, under, v -> !v.isPassenger() && !v.isSpectator())) {
            if (victim instanceof ServerPlayer player) {
                Vec3 out = player.position().subtract(sole).multiply(1, 0, 1).normalize();
                Vec3 way = out == Vec3.ZERO ? walker.getLookAngle().multiply(1, 0, 1).normalize() : out;
                BodyImpulses.ram(player, player.position().add(0, player.getBbHeight() / 2, 0), way.scale(AWAY).add(0, UP, 0));
            }
            victim.hurt(VehicleDamageTypes.Sources.vehicleCollision(walker.level().registryAccess(), walker, walker.getDriver(), null), damage);
        }
    }
}

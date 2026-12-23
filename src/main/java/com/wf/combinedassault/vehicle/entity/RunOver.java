package com.wf.combinedassault.vehicle.entity;

import com.wf.wflib.damage.api.BodyImpulses;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** A hull meeting a living thing: hurt by the speed it takes on, not by the hull's energy. */
final class RunOver {

    private static final double BODY_KG = 80;
    /** Speed taken on without harm, m/s. */
    private static final double HARMLESS = 3;
    /** Damage per m/s above that. */
    private static final double HURT = 2;

    private RunOver() {
    }

    /** Knocks {@code victim} along; @return damage due */
    static float hit(AbstractVehicle vehicle, LivingEntity victim) {
        if (vehicle.level().isClientSide()) {
            return 0;
        }
        Vec3 way = vehicle.getDeltaMovement().normalize();
        double own = Ragdolls.motion(victim).dot(way);
        double mass = vehicle.laserMassKg();
        double gained = (vehicle.getDeltaMovement().length() * 20 - own) * mass / (mass + BODY_KG);
        if (gained <= 0) {
            return 0;
        }
        if (victim instanceof ServerPlayer player) {
            double top = Math.min(vehicle.getBoundingBox().maxY, player.getBoundingBox().maxY);
            BodyImpulses.ram(player, player.position().add(0, top - player.getY(), 0), way.scale(gained));
        }
        if (!(victim instanceof ServerPlayer)) {
            victim.setDeltaMovement(victim.getDeltaMovement().add(way.scale(gained / 20)));
            victim.hurtMarked = true;
        }
        return (float) (Math.max(0, gained - HARMLESS) * HURT);
    }
}

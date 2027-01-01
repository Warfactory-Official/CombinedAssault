package com.wf.combinedassault.labs;

import com.wf.combinedassault.ballistics.VehicleBlastResolver;
import com.wf.wflib.damage.api.Threat;
import com.wf.wflib.damage.api.event.ProjectileStrikeEvent;
import com.wf.wflib.explosion.api.BlastPayload;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissilePresets;
import com.wf.wflib.round.api.KineticPreset;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

/** One round or missile at the plate: {@code Rounds.strike} / {@code MissileFuze.post}, then the warhead. */
record LabStrike(String launcher, String round, Vec3 velocity, Threat threat, float damage, float penExponent,
                 boolean detonates, boolean postPen, float halfAngle, float size,
                 @Nullable BlastPayload payload) {

    /** {@code Rounds.POST_PEN_DEPTH}. */
    private static final double POST_PEN_DEPTH = 1.0;

    static LabStrike round(String launcher, KineticPreset preset, VehicleProducer.Arrival arrival) {
        return new LabStrike(launcher, preset.id().toString(), arrival.velocity(), arrival.threat(), arrival.damage(),
                preset.penExponent(), preset.detonateOnEntity(), preset.postPen(), preset.blastHalfAngleDeg(),
                preset.blastSize(), preset.payload());
    }

    static LabStrike missile(ServerLevel level, ResourceLocation id) {
        MissileEntity missile = MissilePresets.get(id).builder(level, Vec3.ZERO).build();
        BlastPayload payload = missile.fuze().payload();
        return new LabStrike("missile", id.toString(), new Vec3(0, 0, 10), missile.fuze().threat(),
                missile.fuze().save().getFloat("ImpactDamage"), 2, true, false, missile.blastHalfAngleDeg(),
                missile.fuze().getBlastSize(), payload);
    }

    private boolean jetOwned() {
        return payload != null && (payload.jet() != null || payload.efp() != null);
    }

    void hit(ServerLevel level, VehicleRig rig, VehicleShots.Ray ray) {
        Vec3 at = ray.hit().point();
        Vec3 flight = ray.dir().scale(2 * rig.reach);
        Threat direct = jetOwned() ? threat.withPenetration(0) : threat;
        StrikeSource source = new StrikeSource(level, direct, ray.start(), flight);
        ProjectileStrikeEvent strike = NeoForge.EVENT_BUS.post(new ProjectileStrikeEvent(null, source.key(), rig.vehicle,
                at, ray.dir().scale(velocity.length()), threat).withPenExponent(penExponent));
        ProjectileStrikeEvent.Outcome outcome = strike.outcome();
        if (outcome == ProjectileStrikeEvent.Outcome.PASS || outcome == ProjectileStrikeEvent.Outcome.DUD) {
            return;
        }
        rig.vehicle.hurt(source, damage);
        boolean through = outcome == ProjectileStrikeEvent.Outcome.THROUGH;
        if (payload == null || !detonates || postPen != through) {
            return;
        }
        Vec3 centre = strike.detonation() != null ? strike.detonation()
                : postPen ? at.add(ray.dir().scale(POST_PEN_DEPTH)) : at;
        ExplosionAEF blast = new ExplosionAEF(level, centre.x, centre.y, centre.z,
                size > 0 ? size : payload.blast() != null ? VehicleBlastResolver.sizeForKg(payload.blast().tntKg()) : 1)
                .payload(payload);
        if (jetOwned()) {
            blast.makeShapedCharge(ray.dir(), halfAngle, 0);
        }
        VehicleBlastResolver.resolve(rig.vehicle, blast.compat, blast, payload, centre);
    }
}

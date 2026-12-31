package com.wf.combinedassault.weapon.ordnance;

import com.wf.combinedassault.ballistics.VehicleBlast;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.explosion.api.BlastPayload;
import com.wf.wflib.explosion.api.BlockAllocatorWater;
import com.wf.wflib.explosion.api.BlockProcessorStandard;
import com.wf.wflib.explosion.api.EntityProcessorCross;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.explosion.api.ExplosionCreator;
import com.wf.wflib.explosion.api.PlayerProcessorStandard;
import com.wf.wflib.recon.api.ReconOwners;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.warhead.api.WarheadCarrier;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Influence fuze of {@code depth_charge} munitions: trips on submarines only, by distance to the hull. */
public final class DepthCharges {
    private static final Map<ResourceLocation, Double> INFLUENCE = new ConcurrentHashMap<>();

    private static final double CONTACT = 0.5;
    private static final float BED_SHARE = 0.45f;
    private static final int BED_RESOLUTION = 24;

    private DepthCharges() {
    }

    /** @return the warhead id */
    static ResourceLocation register(ResourceLocation id, double influence, float waterBlast, float tntKg) {
        INFLUENCE.put(id, influence);
        Warheads.register(id, (source, pos) -> detonate(source, pos, waterBlast, tntKg));
        return id;
    }

    /** Sets off every charge under water at its closest to {@code submarine}, inside its influence radius. */
    public static void sweep(ServerLevel level, AbstractVehicle submarine) {
        if (INFLUENCE.isEmpty() || Rounds.count(level) == 0) {
            return;
        }
        double reach = 0;
        for (double r : INFLUENCE.values()) {
            reach = Math.max(reach, r);
        }
        for (long key : Rounds.within(level, submarine.getBoundingBox().inflate(reach))) {
            KineticPreset preset = Rounds.preset(level, key);
            Vec3 at = Rounds.position(level, key);
            Double influence = preset == null ? null : INFLUENCE.get(preset.id());
            if (influence == null || at == null || level.getFluidState(BlockPos.containing(at)).isEmpty()) {
                continue;
            }
            double now = gap(submarine, at);
            if (now > influence || now > CONTACT && gap(submarine, at.add(Rounds.velocity(level, key))) < now) {
                continue;
            }
            Entity shooter = Rounds.shooter(level, key);
            if (Rounds.destroy(level, key)) {
                Warheads.get(preset.warheadId()).detonate(new Charge(level, preset, shooter,
                        shooter == null ? null : ReconOwners.owningEntity(shooter)), at);
            }
        }
    }

    private static double gap(AbstractVehicle hull, Vec3 at) {
        return VehicleBlast.nearestHullPoint(hull, at).distanceTo(at);
    }

    /** Water carries the shock: full {@code water_blast} on hulls, a share of it on the bed. Dry => plain bomb. */
    private static void detonate(WarheadCarrier source, Vec3 pos, float waterBlast, float tntKg) {
        Level level = source.level();
        if (level.isClientSide()) {
            return;
        }
        if (level.getFluidState(BlockPos.containing(pos)).isEmpty()) {
            Warheads.STANDARD.detonate(source, pos);
            return;
        }
        ExplosionAEF bed = new ExplosionAEF(level, pos.x, pos.y, pos.z, waterBlast * BED_SHARE, source.exploder());
        bed.setBlockAllocator(new BlockAllocatorWater(BED_RESOLUTION));
        bed.setBlockProcessor(new BlockProcessorStandard().setNoDrop());
        bed.igniterFaction(source.igniterFactionId());
        bed.explode();
        ExplosionAEF shock = new ExplosionAEF(level, pos.x, pos.y, pos.z, waterBlast, source.exploder());
        shock.setEntityProcessor(new EntityProcessorCross());
        shock.setPlayerProcessor(new PlayerProcessorStandard());
        shock.igniterFaction(source.igniterFactionId());
        shock.payload(BlastPayload.blast(tntKg));
        shock.explode();
        ExplosionCreator.composeEffectStandard(level, pos.x, pos.y, pos.z);
    }

    private record Charge(ServerLevel level, KineticPreset preset, @Nullable Entity exploder,
                          @Nullable UUID igniterFactionId) implements WarheadCarrier {

        @Override
        public int getFragmentCount() {
            return 0;
        }

        @Override
        public Vec3 angle() {
            return new Vec3(0, -1, 0);
        }
    }
}

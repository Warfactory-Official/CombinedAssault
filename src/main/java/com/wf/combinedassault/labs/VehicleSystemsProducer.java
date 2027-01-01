package com.wf.combinedassault.labs;

import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.ballistics.component.VehicleMobility;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.VehiclePart;
import com.wf.wflib.labs.api.LabArmors;
import com.wf.wflib.labs.api.LabContext;
import com.wf.wflib.labs.api.LabProducer;
import com.wf.wflib.labs.api.LabSink;
import com.wf.wflib.labs.api.LabTable;
import com.wf.wflib.labs.api.LabTicks;
import com.wf.wflib.missile.api.MissilePresets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Real strike (event, direct hit, warhead) on a resting vehicle, one round per aspect and aim, repeated until the CA
 * kill predicates hold (cap {@value #CAP} shots): systems hit by the first shot and shots to mobility / firepower /
 * catastrophic kill. Params: {@code range} (500), {@code missiles} preset glob (none; launcher = "missile", point of
 * impact on the aspect's line, no flight). Default launchers only.
 */
public final class VehicleSystemsProducer implements LabProducer {

    static final LabTable TABLE = tableOf();
    static final int CAP = 30;

    private static final String[][] ASPECTS = {{"front", "0", "0"}, {"left", "90", "0"}, {"rear", "180", "0"},
            {"right", "270", "0"}, {"top", "0", "60"}};

    private static LabTable tableOf() {
        LabTable.Builder b = LabTable.of("combinedassault:vehicle_systems")
                .dimStr("vehicle").dimStr("launcher").dimStr("round").dimNum("range_m", "m").dimStr("aspect").dimStr("aim")
                .measureStr("verdict").measure("hull_damage", "").measureStr("struck_system");
        for (var kind : SystemsProbe.KINDS) {
            b.measure("loss_" + kind.code, "");
        }
        return b.measure("mobility_after_first", "").measure("shots_mobility_kill", "").measure("shots_firepower_kill", "")
                .measure("shots_catastrophic", "").measure("shots_aimed_part_lost", "").build();
    }

    @Override
    public String domain() {
        return "vehicle";
    }

    @Override
    public String id() {
        return TABLE.name();
    }

    @Override
    public LabTable table() {
        return TABLE;
    }

    @Override
    public boolean ticksWorld() {
        return true;
    }

    @Override
    public void produce(LabContext ctx, LabSink sink) {
        double range = ctx.paramNum("range", 500);
        VehicleProducer.Sweep sweep = VehicleProducer.sweep(ctx, new double[]{range});
        String missiles = ctx.param("missiles", null);
        List<LabStrike> strikes = new ArrayList<>();
        for (VehicleProducer.Launch launch : sweep.launches()) {
            VehicleProducer.Arrival arrival = launch.byRange().get(0);
            if (arrival != null && launch.launcher().id().startsWith("wflib:")) {
                strikes.add(LabStrike.round(launch.launcher().id(), launch.preset(), arrival));
            }
        }
        if (missiles != null) {
            for (ResourceLocation id : MissilePresets.ids()) {
                if (LabArmors.glob(missiles, id.toString())) {
                    strikes.add(LabStrike.missile(ctx.level(), id));
                }
            }
        }
        boolean parts = !"hull".equals(ctx.param("aims", "parts"));
        for (Map.Entry<ResourceLocation, BaseVehicleData> e : VehicleRig.roster(ctx.param("vehicles", null)).entrySet()) {
            VehicleRig rig = VehicleRig.spawnLive(ctx.level(), e.getKey(), e.getValue(), parts);
            boolean armoured = rig.vehicle.armorProfile != null && rig.vehicle.armorProfile.isDefined();
            if (!armoured && ctx.paramNum("unarmoured", 0) == 0) {
                rig.vehicle.discard();
                continue;
            }
            for (LabStrike strike : strikes) {
                for (int aim = 0; aim < rig.aims.size(); aim++) {
                    for (String[] aspect : ASPECTS) {
                        if (row(ctx, rig, strike, rig.aims.get(aim), aspect, range, sink)) {
                            clear(ctx.level(), rig);
                            rig = VehicleRig.spawnLive(ctx.level(), e.getKey(), e.getValue(), parts);
                        }
                    }
                }
            }
            clear(ctx.level(), rig);
        }
    }

    /** Wreck parts leave with the vehicle; the tick frees both and ends the strikes' tick-scoped state. */
    private static void clear(ServerLevel level, VehicleRig rig) {
        rig.vehicle.discard();
        level.getEntitiesOfClass(VehiclePart.class, rig.vehicle.getBoundingBox().inflate(16)).forEach(Entity::discard);
        LabTicks.tick(level.getServer());
    }

    /** @return true: what {@link SystemsProbe#reset} does not undo (thrown track, worn part, wreck) */
    private static boolean row(LabContext ctx, VehicleRig rig, LabStrike strike, VehicleRig.Aim aim, String[] aspect,
                               double range, LabSink sink) {
        VehicleShots.Ray ray = VehicleShots.ray(rig, aim.point(), Double.parseDouble(aspect[1]), Double.parseDouble(aspect[2]));
        if (ray.hit() == null) {
            return false;
        }
        SystemsProbe.reset(rig.vehicle);
        double[][] before = SystemsProbe.totals(rig.vehicle);
        Map<String, Double> labels = SystemsProbe.byLabel(rig.vehicle);
        double[] lost = null;
        String struck = "";
        double mobility = 1;
        double hull = 0;
        int mob = 0, fire = 0, cat = 0, part = 0;
        PartUnit<?> aimed = rig.vehicle.getPartUnit(aim.name()).orElse(null);
        double sound = partHealth(rig);
        VehicleShots.Result first = VehicleShots.shoot(ctx.level(), rig, ray, strike.velocity(), strike.threat(), strike.damage());
        SystemsProbe.reset(rig.vehicle);
        for (int shot = 1; shot <= CAP; shot++) {
            float health = rig.vehicle.getHealth();
            strike.hit(ctx.level(), rig, ray);
            if (shot == 1) {
                lost = SystemsProbe.lost(before, SystemsProbe.totals(rig.vehicle));
                struck = SystemsProbe.worstCell(rig.vehicle, labels);
                mobility = VehicleMobility.of(rig.vehicle).speedScale();
                hull = health - rig.vehicle.getHealth();
            }
            if (mob == 0 && SystemsProbe.mobilityKilled(rig.vehicle)) {
                mob = shot;
            }
            if (fire == 0 && SystemsProbe.firepowerKilled(rig.vehicle)) {
                fire = shot;
            }
            if (part == 0 && aimed != null && (aimed.isDestroyed() || aimed.isDetached())) {
                part = shot;
            }
            if (rig.vehicle.isDestroyed() || SystemsProbe.catastrophic(rig.vehicle)) {
                cat = shot;
                break;
            }
        }
        SystemsProbe.reset(rig.vehicle);
        List<Object> row = new ArrayList<>(List.of(rig.id.toString(), strike.launcher(), strike.round(), range,
                aspect[0], aim.name(), first.verdict(), hull, struck));
        for (double l : lost) {
            row.add(l);
        }
        row.add((double) mobility);
        row.add(mob == 0 ? null : mob);
        row.add(fire == 0 ? null : fire);
        row.add(cat == 0 ? null : cat);
        row.add(part == 0 ? null : part);
        sink.row(row.toArray());
        return mob + fire + cat + part > 0 || partHealth(rig) < sound;
    }

    private static double partHealth(VehicleRig rig) {
        double sum = 0;
        for (PartUnit<?> part : rig.vehicle.getPartUnits()) {
            sum += part.getHealth();
        }
        return sum;
    }
}

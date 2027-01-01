package com.wf.combinedassault.weapon.ordnance;

import com.google.gson.JsonObject;
import com.wf.wflib.damage.api.ThreatKind;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissileModels;
import com.wf.wflib.missile.api.MissilePreset;
import com.wf.wflib.missile.api.MissilePresets;
import com.wf.wflib.missile.api.SeekerMode;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.KineticPresets;
import com.wf.wflib.round.api.VehicleOrdnance;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.resources.ResourceLocation;

/**
 * {@code combinedassault/<ns>/munitions/<path>.json}: rocket, bomb or missile preset + its item. SI: kg, m, N, s,
 * m/s, m/s^2 in g; blast radius in blocks.
 */
final class MunitionDefs {
    private static final double TICKS = 20.0;
    private static final double SEEKER_FOV = 30.0;
    private static final double GRAVITY = 9.8 / 400.0;
    private static final double WATER_DRAG = 0.25;

    enum Type {
        ROCKET,
        BOMB,
        DEPTH_CHARGE,
        GUIDED_BOMB,
        MISSILE,
        BALLISTIC
    }

    private MunitionDefs() {
    }

    static void register(ResourceLocation id, JsonObject json) {
        DefReader in = new DefReader(json);
        switch (in.choice("type", Type.class, null)) {
            case ROCKET -> KineticPresets.register(rocket(id, in));
            case BOMB -> {
                KineticPreset p = VehicleOrdnance.bomb(id, in.pos("mass"), in.pos("cda"), (float) in.num("blast"),
                        (float) in.num("burrow", 0));
                in.end();
                KineticPresets.register(p);
            }
            case DEPTH_CHARGE -> depthCharge(id, in);
            case GUIDED_BOMB -> {
                MissilePreset p = VehicleOrdnance.guidedBomb(id, in.pos("mass"), in.pos("cda"), (float) in.num("blast"));
                in.end();
                MissilePresets.register(p);
            }
            case MISSILE -> missile(id, in);
            case BALLISTIC -> {
                MissilePreset.Builder b = airframe(id, in, false).highAltitude(in.pos("cruise_altitude"));
                in.end();
                MissilePresets.register(b.build());
            }
        }
    }

    private static void depthCharge(ResourceLocation id, DefReader in) {
        double mass = in.pos("mass"), influence = in.pos("influence");
        float blast = (float) in.pos("blast");
        MissileModels.register(id, Ids.of(id.getNamespace(), "entity/missiles/bomb_" + id.getPath()), 1.0f);
        KineticPreset p = KineticPreset.builder(id, id, DepthCharges.register(id, influence, (float) in.pos("water_blast"), (float) in.pos("tnt")))
                .item("bomb_" + id.getPath())
                .threat(ThreatKind.HE)
                .blast(blast, true)
                .speed(in.pos("speed") / TICKS)
                .drag(0.0)
                .quadraticDrag(in.pos("cda") / mass)
                .gravity(GRAVITY)
                .water(WATER_DRAG, in.pos("sink_speed") / TICKS * WATER_DRAG / GRAVITY)
                .life(1200)
                .mass(mass)
                .caliber(in.pos("caliber"))
                .stackSize(4)
                .build();
        in.end();
        KineticPresets.register(p);
    }

    private static KineticPreset rocket(ResourceLocation id, DefReader in) {
        double mass = in.pos("mass");
        float blast = (float) in.num("blast");
        ResourceLocation warhead = in.id("warhead");
        KineticPreset p = KineticPreset.builder(id, MissileModels.rl("micro"), warhead != null ? warhead
                        : blast <= 0 ? Warheads.rl("inert") : Warheads.defaultId())
                .item("rocket_" + id.getPath())
                .threat(ThreatKind.HE)
                .blast(blast, true)
                .speed(in.pos("speed") / TICKS)
                .drag(0.0)
                .quadraticDrag(in.pos("cda") / mass)
                .motor(in.pos("thrust") / mass / 400.0, ticks(in.pos("burn")))
                .gravity(9.8 / 400.0)
                .life(1200)
                .mass(mass)
                .impactDamage(in.num("damage"))
                .headshot(1.5)
                .caliber(in.pos("caliber"))
                .stackSize(in.count("stack_size", 16))
                .build();
        in.end();
        return p;
    }

    private static void missile(ResourceLocation id, DefReader in) {
        SeekerMode seeker = in.choice("seeker", SeekerMode.class, null);
        MissilePreset.Builder b = airframe(id, in, seeker != SeekerMode.BEAM_RIDING);
        in.end();
        ResourceLocation direct = Ids.of("wflib", "direct");
        MissilePresets.register(b.cruiseStage(direct).attackStage(direct).terrainFollow(0.0)
                .seekerMode(seeker, (float) SEEKER_FOV, seeker == SeekerMode.BEAM_RIDING ? 0.0 : 1024.0).build());
    }

    /** Model first: a preset built on an unregistered one falls back to {@link MissileModels#DEFAULT}. */
    private static MissilePreset.Builder airframe(ResourceLocation id, DefReader in, boolean glides) {
        ResourceLocation model = in.id("model");
        MissileModels.register(id, model != null ? model
                : Ids.of(id.getNamespace(), "entity/missiles/missile_" + id.getPath()), 1.0f);
        ThreatKind threat = in.choice("threat", ThreatKind.class, ThreatKind.HE);
        float caliber = (float) in.pos("caliber");
        ResourceLocation warhead = in.id("warhead");
        float damage = (float) in.num("damage"), blast = (float) in.num("blast"), proximity = (float) in.num("proximity", 0);
        double mass = in.pos("mass"), thrust = in.pos("thrust"), cda = in.pos("cda"), maxG = in.pos("max_g"), refSpeed = in.pos("ref_speed") / TICKS;
        int burn = ticks(in.pos("burn"));
        MissilePreset.Builder b = warhead == null
                ? VehicleOrdnance.base(id, id, threat, caliber, damage, blast, proximity, mass, thrust, burn, cda, maxG, refSpeed, glides)
                : armed(id, warhead, threat, caliber, damage, blast, proximity, mass, thrust, burn, cda, maxG, refSpeed, glides);
        if (in.has("armor_pen")) {
            b.threat(threat, caliber, (float) in.pos("armor_pen"));
        }
        return b;
    }

    // TODO: copy of VehicleOrdnance.base, which picks its warhead itself; drop once it takes one
    private static MissilePreset.Builder armed(ResourceLocation id, ResourceLocation warhead, ThreatKind threat, float caliber,
                                               float damage, float blast, float proximity, double mass, double thrust,
                                               int burn, double cda, double maxG, double refSpeed, boolean glides) {
        double accel = thrust / mass / 400.0;
        double k = cda / mass;
        double cruise = Math.sqrt(accel / k);
        return MissilePreset.builder(id, id, warhead)
                .cruiseSpeed(cruise)
                .accel(accel, Math.max(accel, k * cruise * cruise))
                .fuel(MissileEntity.FuelType.SOLID, burn)
                .drag(k, glides)
                .gLimit(maxG * 9.8 / 400.0, Math.max(0.05, refSpeed))
                .mass(mass)
                .impactDamage(damage)
                .threat(threat, caliber, 0)
                .blast(blast, true)
                .proximity(proximity)
                .ascentStage(Ids.of("wflib", "air_launch"));
    }

    private static int ticks(double seconds) {
        return Math.max(1, (int) Math.round(seconds * TICKS));
    }
}

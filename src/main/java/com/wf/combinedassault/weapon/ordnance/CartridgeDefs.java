package com.wf.combinedassault.weapon.ordnance;

import com.google.gson.JsonObject;
import com.wf.wflib.ammo.api.AmmoVariant;
import com.wf.wflib.ammo.api.Calibre;
import com.wf.wflib.ammo.api.CalibreKind;
import com.wf.wflib.ammo.api.CaseMaterial;
import com.wf.wflib.ammo.api.Casing;
import com.wf.wflib.damage.api.Core;
import com.wf.wflib.damage.api.Penetrator;
import com.wf.wflib.damage.api.ThreatKind;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/** {@code calibres/} and {@code rounds/} pack defs: WFLib {@link Calibre} / {@link AmmoVariant}. */
final class CartridgeDefs {

    private CartridgeDefs() {
    }

    static Calibre calibre(ResourceLocation id, JsonObject json) {
        DefReader in = new DefReader(json);
        CalibreKind kind = CalibreKind.byKey(in.str("kind"));
        float bullet = (float) in.pos("bulletMm");
        float head = (float) in.pos("caseMm");
        CaseMaterial material = in.has("caseMaterial") ? CaseMaterial.byKey(in.str("caseMaterial")) : CaseMaterial.BRASS;
        Calibre c = new Calibre(id, in.str("name"), kind, bullet, (float) in.pos("caseLengthMm"), head,
                (float) in.pos("neckMm", head), (float) in.pos("rimMm", head), (float) in.pos("overallMm"),
                (float) in.pos("projectileLengthMm"), material,
                in.has("casing") ? Casing.byKey(in.str("casing")) : Calibre.defaultCasing(kind, bullet, material),
                (float) in.num("massKg", 0), in.count("stackSize", Calibre.defaultStack(kind)));
        in.end();
        return c;
    }

    static AmmoVariant round(ResourceLocation id, JsonObject json) {
        DefReader in = new DefReader(json);
        AmmoVariant.Builder b = AmmoVariant.builder(id, Objects.requireNonNull(in.id("calibre"), "calibre missing"),
                        in.str("name"))
                .flight((float) in.pos("speed"), (float) in.pos("projectileMassKg"), (float) in.num("quadraticDrag", 0))
                .drag((float) in.num("drag", 0))
                .gravity((float) in.num("gravity", 9.8))
                .damagePerKJ((float) in.num("damagePerKJ"))
                .pellets(in.count("pellets", 1))
                .pattern((float) in.num("patternDeg", 0))
                .coneMul((float) in.pos("coneMul", 1))
                .tracer(in.rgb("tracer", AmmoVariant.NONE))
                .tip(in.rgb("tip", AmmoVariant.NONE))
                .light((float) in.num("light", 0))
                .blockPen((float) in.num("blockPen", 0))
                .armorPen((float) in.num("armorPenMm", 0))
                .filler((float) in.num("fillerKg", 0))
                .penetrator(in.choice("penetrator", Penetrator.class, Penetrator.SMALL_ARMS));
        if (in.has("core")) {
            b.core(in.choice("core", Core.class, null));
        }
        if (in.has("threat")) {
            b.threat(in.choice("threat", ThreatKind.class, null));
        }
        DefReader explosive = in.object("explosive");
        if (explosive != null) {
            b.explosive(Objects.requireNonNull(explosive.id("warhead"), "warhead missing"),
                    (float) explosive.num("size"));
            explosive.end();
        }
        DefReader motor = in.object("motor");
        if (motor != null) {
            b.motor((float) motor.num("accel"), (float) motor.num("burn"));
            motor.end();
        }
        in.end();
        return b.build();
    }
}

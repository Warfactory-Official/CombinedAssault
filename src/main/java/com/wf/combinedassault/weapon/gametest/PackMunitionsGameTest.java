package com.wf.combinedassault.weapon.gametest;

import com.google.gson.JsonObject;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.weapon.ordnance.Munitions;
import com.wf.wflib.missile.api.MissilePreset;
import com.wf.wflib.missile.api.MissilePresets;
import com.wf.wflib.packs.api.PackHost;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.KineticPresets;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** {@code munitions/}, {@code calibres/} and {@code rounds/} defs reach the registries with their own numbers. */
@PrefixGameTestTemplate(false)
public class PackMunitionsGameTest {

    private static final String TEMPLATE = "empty";

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE)
    public static void everyPackMunitionIsLive(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        Map<ResourceLocation, PackHost.Def> defs = CombinedAssault.packs().defs("munitions");
        defs.forEach((id, def) -> {
            JsonObject json = def.json();
            switch (json.get("type").getAsString()) {
                case "rocket", "bomb", "depth_charge" -> {
                    KineticPreset p = KineticPresets.get(id);
                    if (p == null || p.blastSize() != json.get("blast").getAsFloat() || p.mass() != json.get("mass").getAsFloat()) {
                        problems.add(id + ": " + (p == null ? "missing" : p.blastSize() + " / " + p.mass() + " kg"));
                    }
                }
                default -> {
                    MissilePreset p = MissilePresets.exists(id) ? MissilePresets.get(id) : null;
                    boolean airframe = json.has("thrust");
                    if (p == null || airframe && (!p.modelId().equals(id)
                            || p.massKg() != json.get("mass").getAsDouble())) {
                        problems.add(id + ": " + (p == null ? "missing" : p.massKg() + " kg, drawn as " + p.modelId()));
                    }
                }
            }
        });
        if (defs.isEmpty() || !problems.isEmpty()) {
            helper.fail(defs.size() + " munitions: " + String.join("; ", problems));
        }
        helper.succeed();
    }

    /** cannon_100mm takes its pack's 100 mm loads, first = AP, and no foreign shell. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE)
    public static void aPackCalibreFeedsItsGun(GameTestHelper helper) {
        var reload = CommonAssetsManager.vehicleWeaponManager().getIndex(CombinedAssault.modLocation("cannon_100mm"))
                .orElseThrow().data().getReload();
        ItemStack round = BombRoundsGameTest.own("cartridge_100x695r");
        KineticPreset p = Munitions.kinetic(round);
        if (!reload.isAmmo(round) || reload.isAmmo(BombRoundsGameTest.wflib("cartridge_120mm"))) {
            helper.fail("cannon_100mm ammo: own round " + reload.isAmmo(round));
        }
        if (p == null || !p.id().getPath().equals("100x695r/ap") || p.armorPenetrationMm() != 235
                || Math.abs(p.muzzleSpeed() - 887 / 20f) > 1e-3) {
            helper.fail("100 mm default load: " + (p == null ? "missing" : p.id() + " " + p.armorPenetrationMm() + " mm "
                    + p.muzzleSpeed()));
        }
        helper.succeed();
    }
}

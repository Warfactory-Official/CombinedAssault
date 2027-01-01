package com.wf.combinedassault.vehicle.light.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.ModelData;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.light.VehicleLight;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

@PrefixGameTestTemplate(false)
public class VehicleLightGameTest {

    private static final String[] HEADLAMPS = {"centauro", "fennek", "leopard_2a4", "pzh_2000", "gepard", "humvee", "avenger", "sa8", "kamaz4310", "kamaz_tanker", "m1129", "m113", "btr60", "bmp2", "tos1m", "m142",
            "m1a2", "m983", "merkava", "rail_battery", "rail_drill", "rail_electric", "rail_locomotive", "rail_steam",
            "t55", "t84", "t90", "toyota_land_cruiser_79", "toyota_technical", "toyota_technical_bmp1",
            "tunnelbore", "ural_4320", "ural_command", "walker_biped", "walker_quad", "walker_quad_cargo", "walker_quad_sam", "walker_spider_rocket"};
    private static final String[] BRAKE_LAMPS = {"toyota_land_cruiser_79", "toyota_technical", "toyota_technical_bmp1"};

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty")
    public static void modelledHeadlampsHaveLights(GameTestHelper helper) {
        List<String> dark = new ArrayList<>();
        for (String id : HEADLAMPS) {
            require(id, dark, VehicleLight.Kind.HEAD, VehicleLight.Kind.HIGH);
        }
        for (String id : BRAKE_LAMPS) {
            require(id, dark, VehicleLight.Kind.BRAKE);
        }
        helper.assertTrue(dark.isEmpty(), "no light: " + dark);
        helper.succeed();
    }

    private static void require(String id, List<String> dark, VehicleLight.Kind... kinds) {
        List<VehicleLight> lights = CommonAssetsManager.modelData(CombinedAssault.modLocation(id))
                .map(ModelData::lights).orElse(List.of());
        for (VehicleLight.Kind kind : kinds) {
            if (lights.stream().noneMatch(light -> light.kind() == kind)) {
                dark.add(id + " " + kind);
            }
        }
    }
}

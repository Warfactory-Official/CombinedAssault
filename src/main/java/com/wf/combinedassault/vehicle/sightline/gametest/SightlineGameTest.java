package com.wf.combinedassault.vehicle.sightline.gametest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.sightline.CamAudit;
import com.wf.combinedassault.vehicle.sightline.Sightlines;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import com.wf.wflib.platform.ids.Ids;

/**
 * Every camera of every loaded vehicle ({@code -PoptionalPacks} adds optional packs; {@code -PoptionalOnly} filters
 * paths) within its {@link Sightlines.Role} limit. Results -> {@code camaudit.ndjson} in the run dir.
 */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class SightlineGameTest {

    /** Worst pose as measured; a camera may only improve. Key: {@code <vehicle id> <part> <camera>}. */
    private record Known(int centre, float frac) {
    }

    private static final Map<String, Known> KNOWN = Map.ofEntries(
            Map.entry("combinedassault:at_tripod_prone gun sight", new Known(5, 0.087f)),
            Map.entry("combinedassault:at_tripod_sit gun sight", new Known(0, 0.155f)),
            Map.entry("combinedassault:at_tripod_stand gun sight", new Known(0, 0.154f)),
            Map.entry("combinedassault:soyuz_core seat view", new Known(0, 0.889f)),
            Map.entry("combinedassault:soyuz_third_stage seat view", new Known(0, 0.858f)),
            // Faces the panel; windows at the sides.
            Map.entry("combinedassault:soyuz_ship commander view", new Known(0, 1.000f)),
            Map.entry("combinedassault:aardvark driver view", new Known(0, 0.499f)),
            Map.entry("combinedassault:beaver pilot view", new Known(0, 0.274f)),
            Map.entry("combinedassault:be12 pilot view", new Known(0, 0.418f)),
            Map.entry("combinedassault:c130j pilot view", new Known(0, 0.353f)),
            Map.entry("combinedassault:c47 pilot view", new Known(0, 0.349f)),
            Map.entry("combinedassault:c5 pilot view", new Known(0, 0.063f)),
            Map.entry("combinedassault:kamaz4310 driver view", new Known(0, 0.262f)),
            Map.entry("combinedassault:kamaz_tanker driver view", new Known(0, 0.262f)),
            Map.entry("combinedassault:lcac helm view", new Known(0, 0.291f)),
            Map.entry("combinedassault:lcac gun_l view", new Known(0, 0.280f)),
            Map.entry("combinedassault:lcac gun_l sight", new Known(106, 0.251f)),
            Map.entry("combinedassault:lcac gun_r view", new Known(0, 0.280f)),
            Map.entry("combinedassault:lcac gun_r sight", new Known(144, 0.442f)),
            Map.entry("combinedassault:bueffel anti_aircraft_machine_gun sight", new Known(229, 0.558f)),
            Map.entry("combinedassault:bueffel anti_aircraft_machine_gun view", new Known(0, 0.499f)),
            Map.entry("combinedassault:bueffel commander periscope", new Known(0, 0.108f)),
            Map.entry("combinedassault:bueffel crane_operator view", new Known(0, 0.222f)),
            Map.entry("combinedassault:lcm3 gun_l sight", new Known(94, 0.231f)),
            Map.entry("combinedassault:lcm3 gun_l view", new Known(0, 0.225f)),
            Map.entry("combinedassault:lcm3 gun_r sight", new Known(94, 0.231f)),
            Map.entry("combinedassault:lcm3 gun_r view", new Known(0, 0.234f)),
            Map.entry("combinedassault:lcm3 helm view", new Known(0, 0.197f)),
            Map.entry("combinedassault:leopard_2a4 turret sight", new Known(19, 0.124f)),
            Map.entry("combinedassault:leopard_2a4 commander periscope", new Known(13, 0.235f)),
            Map.entry("combinedassault:leopard_2a4 driver_out view", new Known(0, 0.328f)),
            Map.entry("combinedassault:leopard_2a4 commander_out view", new Known(0, 0.206f)),
            Map.entry("combinedassault:leopard_2a4 loader_out view", new Known(0, 0.191f)),
            Map.entry("combinedassault:leopard_2a4 anti_aircraft_machine_gun view", new Known(0, 0.472f)),
            Map.entry("combinedassault:leopard_2a4 anti_aircraft_machine_gun sight", new Known(240, 0.930f)),
            Map.entry("combinedassault:t55 turret sight", new Known(29, 0.152f)),
            Map.entry("combinedassault:t55 commander periscope", new Known(12, 0.147f)),
            Map.entry("combinedassault:t55 driver_out view", new Known(0, 0.290f)),
            Map.entry("combinedassault:t55 anti_aircraft_machine_gun view", new Known(0, 0.519f)),
            Map.entry("combinedassault:t55 anti_aircraft_machine_gun sight", new Known(185, 0.434f)),
            Map.entry("combinedassault:toyota_land_cruiser_79 driver view", new Known(0, 0.171f)),
            Map.entry("combinedassault:toyota_technical driver view", new Known(0, 0.319f)),
            Map.entry("combinedassault:toyota_technical_bmp1 turret view", new Known(0, 0.176f)),
            Map.entry("combinedassault:toyota_technical_bmp1 turret sight", new Known(13, 0.099f)),
            Map.entry("combinedassault:toyota_technical_bmp1 driver view", new Known(0, 0.319f)),
            Map.entry("combinedassault:mobile_crane driver view", new Known(0, 0.215f)),
            Map.entry("combinedassault:tu95ms pilot view", new Known(0, 0.300f)),
            Map.entry("combinedassault:tu95ms sighting_system sight", new Known(8, 0.236f)),
            Map.entry("combinedassault:ural_4320 driver view", new Known(0, 0.242f)),
            Map.entry("combinedassault:ural_command driver view", new Known(0, 0.242f)),
            Map.entry("combinedassault:flak36 gun view", new Known(0, 0.208f)),
            Map.entry("combinedassault:ah_6 sighting_system view", new Known(0, 0.291f)),
            Map.entry("combinedassault:bob_semple turret view", new Known(0, 0.170f)),
            Map.entry("combinedassault:bob_semple turret sight", new Known(0, 0.189f)),
            Map.entry("combinedassault:t84 commander sight", new Known(41, 0.113f)),
            Map.entry("combinedassault:btr60 turret sight", new Known(220, 0.442f)),
            Map.entry("combinedassault:ju87 pilot view", new Known(0, 0.214f)),
            Map.entry("combinedassault:ju87 pilot sight", new Known(0, 0.065f)),
            Map.entry("combinedassault:ju87 rear_gun view", new Known(0, 0.509f)),
            Map.entry("combinedassault:ju87 rear_gun sight", new Known(158, 0.390f)),
            Map.entry("combinedassault:p51d pilot view", new Known(0, 0.153f)),
            Map.entry("combinedassault:mig21 sighting_system view", new Known(0, 0.200f)),
            Map.entry("combinedassault:f5a sighting_system view", new Known(0, 0.178f)),
            Map.entry("combinedassault:walker_spider_rocket commander sight", new Known(0, 0.234f)),
            Map.entry("combinedassault:zu23 gun view", new Known(0, 0.385f)),
            Map.entry("combinedassault:zu23 gun sight", new Known(44, 0.320f)),
            Map.entry("combinedassault:bmp2 turret sight", new Known(88, 0.242f)),
            Map.entry("combinedassault:bmp2 commander periscope", new Known(75, 0.423f)),
            Map.entry("combinedassault:bmp2 crew periscope", new Known(85, 0.571f)),
            Map.entry("combinedassault:tos1m commander periscope", new Known(11, 0.335f)),
            Map.entry("combinedassault:tos1m turret sight", new Known(0, 0.294f)),
            Map.entry("combinedassault:centauro mg_l view", new Known(0, 0.359f)),
            Map.entry("combinedassault:centauro mg_l sight", new Known(98, 0.375f)),
            Map.entry("combinedassault:centauro mg_r view", new Known(0, 0.412f)),
            Map.entry("combinedassault:centauro mg_r sight", new Known(96, 0.344f)),
            Map.entry("combinedassault:centauro driver periscope", new Known(0, 0.110f)),
            Map.entry("combinedassault:centauro driver_out view", new Known(0, 0.260f)),
            Map.entry("combinedassault:ch47 pilot view", new Known(0, 0.194f)),
            Map.entry("combinedassault:ch47 pilot sight", new Known(11, 0.623f)),
            Map.entry("combinedassault:ch47 door_gun_r view", new Known(0, 0.635f)),
            Map.entry("combinedassault:ch47 door_gun_r sight", new Known(121, 0.608f)),
            Map.entry("combinedassault:ch47 door_gun_l view", new Known(0, 0.635f)),
            Map.entry("combinedassault:ch47 door_gun_l sight", new Known(117, 0.581f)),
            Map.entry("combinedassault:fennek driver view", new Known(0, 0.333f)),
            Map.entry("combinedassault:fennek commander sight", new Known(240, 0.708f)),
            Map.entry("combinedassault:fennek gun sight", new Known(67, 0.084f)),
            Map.entry("combinedassault:fennek commander_out view", new Known(0, 0.220f)),
            Map.entry("combinedassault:avenger driver view", new Known(0, 0.465f)),
            Map.entry("combinedassault:avenger turret sight", new Known(72, 0.406f)),
            Map.entry("combinedassault:sa8 driver view", new Known(0, 0.278f)),
            Map.entry("combinedassault:sa8 commander periscope", new Known(0, 0.279f)),
            Map.entry("combinedassault:sa8 turret sight", new Known(0, 0.068f)),
            Map.entry("combinedassault:humvee driver view", new Known(0, 0.513f)),
            Map.entry("combinedassault:humvee roof_mount view", new Known(0, 0.434f)),
            Map.entry("combinedassault:humvee roof_mount sight", new Known(240, 0.851f)),
            Map.entry("combinedassault:kilo bridge view", new Known(0, 0.146f)),
            Map.entry("combinedassault:krupp_c34 gun view", new Known(0, 1.000f)),
            Map.entry("combinedassault:m1129 commander periscope", new Known(0, 0.324f)),
            Map.entry("combinedassault:m1129 mg view", new Known(0, 0.618f)),
            Map.entry("combinedassault:m1129 mg sight", new Known(176, 0.400f)),
            Map.entry("combinedassault:m113 commander periscope", new Known(56, 0.776f)),
            Map.entry("combinedassault:m113 mg view", new Known(0, 1.000f)),
            Map.entry("combinedassault:m113 mg sight", new Known(205, 0.469f)),
            Map.entry("combinedassault:m142 driver view", new Known(0, 0.704f)),
            Map.entry("combinedassault:m1a2 turret sight", new Known(0, 0.277f)),
            Map.entry("combinedassault:m1a2 anti_aircraft_machine_gun sight", new Known(50, 0.158f)),
            Map.entry("combinedassault:armored_dozer gunner sight", new Known(52, 0.198f)),
            Map.entry("combinedassault:armored_dozer port_left sight", new Known(8, 0.076f)),
            Map.entry("combinedassault:armored_dozer port_right sight", new Known(8, 0.076f)),
            Map.entry("combinedassault:armored_dozer port_rear sight", new Known(8, 0.162f)),
            Map.entry("combinedassault:m1a2 loader_machine_gun view", new Known(0, 0.566f)),
            Map.entry("combinedassault:m1a2 loader_machine_gun sight", new Known(207, 0.600f)),
            Map.entry("combinedassault:m1a2 seat periscope", new Known(0, 0.167f)),
            Map.entry("combinedassault:m1a2 commander_out view", new Known(0, 0.201f)),
            Map.entry("combinedassault:m777 gun view", new Known(0, 0.554f)),
            Map.entry("combinedassault:m777 gun sight", new Known(201, 0.586f)),
            Map.entry("combinedassault:m983 seat0 view", new Known(0, 0.207f)),
            Map.entry("combinedassault:m984 seat0 view", new Known(0, 0.207f)),
            Map.entry("combinedassault:meko_a200 main_gun view", new Known(0, 0.409f)),
            Map.entry("combinedassault:meko_a200 main_gun sight", new Known(240, 1.000f)),
            Map.entry("combinedassault:merkava turret sight", new Known(2, 0.219f)),
            Map.entry("combinedassault:merkava anti_aircraft_machine_gun view", new Known(0, 0.349f)),
            Map.entry("combinedassault:merkava anti_aircraft_machine_gun sight", new Known(171, 0.475f)),
            Map.entry("combinedassault:merkava seat periscope", new Known(0, 0.129f)),
            Map.entry("combinedassault:merkava commander periscope", new Known(228, 0.601f)),
            Map.entry("combinedassault:mh60l sighting_system sight", new Known(7, 0.227f)),
            Map.entry("combinedassault:mh60l door_gun_r view", new Known(0, 0.693f)),
            Map.entry("combinedassault:mh60l door_gun_r sight", new Known(240, 1.000f)),
            Map.entry("combinedassault:mh60l door_gun_l view", new Known(0, 0.636f)),
            Map.entry("combinedassault:mh60l door_gun_l sight", new Known(240, 1.000f)),
            Map.entry("combinedassault:mv22 pilot view", new Known(0, 0.194f)),
            Map.entry("combinedassault:mv22 pilot sight", new Known(0, 0.471f)),
            Map.entry("combinedassault:narcosub helm view", new Known(0, 1.000f)),
            Map.entry("combinedassault:visby helm view", new Known(0, 0.406f)),
            Map.entry("combinedassault:meko_a200 helm view", new Known(0, 0.224f)),
            Map.entry("combinedassault:nimitz helm view", new Known(0, 0.181f)),
            Map.entry("combinedassault:osa helm view", new Known(0, 0.590f)),
            Map.entry("combinedassault:osa gun_fwd view", new Known(0, 1.000f)),
            Map.entry("combinedassault:osa gun_fwd sight", new Known(240, 1.000f)),
            Map.entry("combinedassault:osa gun_aft view", new Known(0, 1.000f)),
            Map.entry("combinedassault:rail_battery driver view", new Known(0, 0.120f)),
            Map.entry("combinedassault:rail_drill driver view", new Known(0, 0.120f)),
            Map.entry("combinedassault:rail_electric driver view", new Known(0, 0.120f)),
            Map.entry("combinedassault:rail_locomotive driver view", new Known(0, 0.120f)),
            Map.entry("combinedassault:rail_steam driver view", new Known(0, 0.454f)),
            Map.entry("combinedassault:riverine gun_bow_port view", new Known(0, 0.402f)),
            Map.entry("combinedassault:riverine gun_bow_port sight", new Known(205, 0.316f)),
            Map.entry("combinedassault:riverine gun_bow_starboard view", new Known(0, 0.417f)),
            Map.entry("combinedassault:riverine gun_bow_starboard sight", new Known(205, 0.386f)),
            Map.entry("combinedassault:riverine gun_stern view", new Known(0, 0.367f)),
            Map.entry("combinedassault:riverine gun_stern sight", new Known(9, 0.180f)),
            Map.entry("combinedassault:spg9 gun sight", new Known(0, 0.073f)),
            Map.entry("combinedassault:spg9 sight sight", new Known(0, 0.073f)),
            Map.entry("combinedassault:t84 turret sight", new Known(7, 0.289f)),
            Map.entry("combinedassault:t84 seat periscope", new Known(0, 0.081f)),
            Map.entry("combinedassault:t84 driver_out view", new Known(0, 0.063f)),
            Map.entry("combinedassault:t84 commander_out view", new Known(0, 0.201f)),
            Map.entry("combinedassault:t90 turret sight", new Known(0, 0.066f)),
            Map.entry("combinedassault:t90 commander_out view", new Known(0, 0.269f)),
            Map.entry("combinedassault:gepard turret sight", new Known(0, 0.163f)),
            Map.entry("combinedassault:gepard commander periscope", new Known(0, 0.108f)),
            Map.entry("combinedassault:pzh_2000 turret sight", new Known(7, 0.113f)),
            Map.entry("combinedassault:pzh_2000 commander periscope", new Known(7, 0.349f)),
            Map.entry("combinedassault:pzh_2000 driver_out view", new Known(0, 0.097f)),
            Map.entry("combinedassault:pzh_2000 commander_out view", new Known(0, 0.214f)),
            Map.entry("combinedassault:pzh_2000 loader_out view", new Known(0, 0.190f)),
            Map.entry("combinedassault:pzh_2000 anti_aircraft_machine_gun view", new Known(0, 0.520f)),
            Map.entry("combinedassault:pzh_2000 anti_aircraft_machine_gun sight", new Known(240, 0.671f)),
            Map.entry("combinedassault:t90 commander sight", new Known(124, 0.536f)),
            Map.entry("combinedassault:t90 driver_out view", new Known(0, 0.242f)),
            Map.entry("combinedassault:t90 gunner_out view", new Known(0, 0.310f)),
            Map.entry("combinedassault:tunnelbore drill view", new Known(0, 0.449f)),
            Map.entry("combinedassault:visby gun_57mm sight", new Known(240, 0.752f)),
            Map.entry("combinedassault:uh1d pilot view", new Known(0, 0.422f)),
            Map.entry("combinedassault:uh1d door_gun_r view", new Known(0, 0.645f)),
            Map.entry("combinedassault:uh1d door_gun_r sight", new Known(168, 0.496f)),
            Map.entry("combinedassault:uh1d door_gun_l view", new Known(0, 0.648f)),
            Map.entry("combinedassault:uh1d door_gun_l sight", new Known(168, 0.385f)),
            Map.entry("combinedassault:w3 door_gun view", new Known(0, 0.800f)),
            Map.entry("combinedassault:w3 door_gun sight", new Known(221, 0.847f))
    );

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    @GameTest(template = "empty", timeoutTicks = 4000)
    public static void everyCameraSeesPastItsOwnVehicle(GameTestHelper helper) {
        String only = System.getProperty("combinedassault.optionalPacks.only", "");
        Set<String> keep = only.isEmpty() ? Set.of() : Set.of(only.split(","));
        List<ResourceLocation> ids = new ArrayList<>(CommonAssetsManager.vehicleDataManager().getVehicleData().keySet()
                .stream().filter(id -> keep.isEmpty() || keep.contains(id.getPath())).sorted().toList());
        List<String> problems = new ArrayList<>();
        List<String> lines = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int[] cameras = new int[1];
        var sequence = helper.startSequence();
        for (ResourceLocation id : ids) {
            sequence = sequence.thenExecute(() -> {
                List<Sightlines.Result> results;
                try {
                    results = CamAudit.of(helper.getLevel(), id);
                } catch (RuntimeException e) {
                    problems.add(id + ": " + e);
                    CombinedAssault.LOGGER.error("[camaudit] {}", id, e);
                    return;
                }
                for (Sightlines.Result r : results) {
                    cameras[0]++;
                    String key = id + " " + r.part() + " " + r.camera();
                    seen.add(key);
                    lines.add(GSON.toJson(Map.of("vehicle", id.toString(), "result", r)));
                    CombinedAssault.LOGGER.info("[camaudit] {} {}", id, r.line());
                    Known known = KNOWN.get(key);
                    if (known == null) {
                        if (!r.pass()) {
                            problems.add(id + " " + r.line());
                        }
                    } else if (r.pass()) {
                        problems.add(key + " passes now: drop it from KNOWN");
                    } else if (r.centre() > known.centre || r.frac() > known.frac + 0.005f) {
                        problems.add(String.format(Locale.ROOT, "%s regressed from centre %d frac %.3f: %s", key,
                                known.centre, known.frac, r.line()));
                    }
                }
            }).thenIdle(1);
        }
        sequence.thenExecute(() -> {
            try {
                Files.write(Path.of("camaudit.ndjson"), lines, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            for (String key : KNOWN.keySet()) {
                ResourceLocation id = Ids.parse(key.substring(0, key.indexOf(' ')));
                if (ids.contains(id) && !seen.contains(key)) {
                    problems.add(key + " no such camera: drop it from KNOWN");
                }
            }
            CombinedAssault.LOGGER.info("[camaudit] {} vehicles, {} cameras, {} problems", ids.size(), cameras[0],
                    problems.size());
            if (!problems.isEmpty()) {
                helper.fail(problems.size() + " camera problems: " + String.join("; ", problems));
            }
        }).thenSucceed();
    }
}

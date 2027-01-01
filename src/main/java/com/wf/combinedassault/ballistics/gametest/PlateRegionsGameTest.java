package com.wf.combinedassault.ballistics.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.HitModel;
import com.wf.combinedassault.ballistics.hit.TriangleBvh;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.wflib.armor.api.hull.HullProfile;
import com.wf.wflib.armor.api.hull.HullResolver;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Plate under the crosshair == bound id: every plate a vehicle declares is probed at faces the mesh binds to it, rays
 * from outside along the face normal, through {@link VehicleHits#surface} and {@link HullResolver#plate}. A vehicle
 * with no {@code armor.plates} checks nothing.
 */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class PlateRegionsGameTest {

    private static final String TEMPLATE = "empty";
    private static final String BATCH = "plateregions";
    private static final int LANE_Z = -3000, LANE_PITCH = -64, FLOOR_X = 6, FLOOR_Z = 8;
    private static final int SAMPLES = 8;
    private static final float REACHED = 0.03f, COVERED = 0.002f;
    private static final double STANDOFF = 3.0, CLEARANCE = 0.25;
    private static final float[][] CENTRE = {{1 / 3f, 1 / 3f, 1 / 3f}}, SPREAD = spread();

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void humveePlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 0, "humvee");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void m113PlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 1, "m113");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void bmp2PlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 7, "bmp2");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void tos1mPlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 9, "tos1m");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void m1a2PlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 2, "m1a2");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void t90PlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 3, "t90");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void bobSemplePlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 4, "bob_semple");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void armoredDozerPlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 10, "armored_dozer");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void fennekPlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 12, "fennek");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void leopardPlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 8, "leopard_2a4");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void pzhPlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 6, "pzh_2000");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void gepardPlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 5, "gepard");
    }

    @GameTest(template = TEMPLATE, batch = BATCH, timeoutTicks = 300)
    public static void t55PlatesAreWhereTheMeshBindsThem(GameTestHelper helper) {
        probe(helper, 11, "t55");
    }

    private static void probe(GameTestHelper helper, int lane, String vehicle) {
        ResourceLocation id = CombinedAssault.modLocation(vehicle);
        TestLanes.run(helper, LANE_Z + lane * LANE_PITCH, FLOOR_X, FLOOR_Z, id, (seq, v) -> seq
                .thenExecute(() -> check(helper, v.get())), at -> { });
    }

    private static void check(GameTestHelper helper, AbstractVehicle vehicle) {
        var profile = vehicle.armorProfile;
        VehicleHits hits = vehicle.hits();
        if (profile == null || profile.plates.isEmpty() || hits == null) {
            return;
        }
        Map<String, Integer> reached = new HashMap<>();
        for (String id : profile.plates.keySet()) {
            reached.put(id, 0);
        }
        for (float[][] at : new float[][][]{CENTRE, SPREAD}) {
            if (!probe(helper, vehicle, profile, hits, reached, at)) {
                return;
            }
        }
        reached.forEach((plate, count) -> helper.assertTrue(count > 0, "plate '" + plate
                + "': no bound face reachable from outside"));
    }

    /** False = failed. Plates already reached by an earlier pattern are skipped. */
    private static boolean probe(GameTestHelper helper, AbstractVehicle vehicle, HullProfile profile, VehicleHits hits,
                                 Map<String, Integer> reached, float[][] pattern) {
        Set<String> done = new HashSet<>();
        reached.forEach((plate, count) -> {
            if (count > 0) {
                done.add(plate);
            }
        });
        Matrix4f pose = new Matrix4f();
        Vector3f n = new Vector3f();
        float[] normal = new float[3];
        for (int i = 0; i < hits.model().nodes().size(); i++) {
            HitModel.Node node = hits.model().nodes().get(i);
            TriangleBvh bvh = node.mesh().mesh();
            if (bvh == null || node.mesh().module() || !hits.live(i)) {
                continue;
            }
            hits.pose(i, vehicle.position(), pose);
            float[] t = bvh.triangles();
            for (int tri = 0; tri < bvh.triangleCount(); tri++) {
                String plate = hits.model().mesh().plateId(bvh.plate(tri));
                if (plate == null || done.contains(plate)) {
                    continue;
                }
                bvh.normal(tri, normal);
                pose.transformDirection(n.set(normal[0], normal[1], normal[2])).normalize();
                int a = tri * 9;
                for (float[] w : pattern) {
                    if (reached.get(plate) >= SAMPLES) {
                        break;
                    }
                    Vector3f c = pose.transformPosition(new Vector3f(
                            t[a] * w[0] + t[a + 3] * w[1] + t[a + 6] * w[2],
                            t[a + 1] * w[0] + t[a + 4] * w[1] + t[a + 7] * w[2],
                            t[a + 2] * w[0] + t[a + 5] * w[1] + t[a + 8] * w[2]));
                    Vec3 centre = vehicle.position().add(c.x, c.y, c.z);
                    for (int side = -1; side <= 1; side += 2) {
                        Vec3 dir = new Vec3(n.x, n.y, n.z).scale(-side);
                        Vec3 to = centre.add(dir.scale(0.05));
                        VehicleHits.Hit hit = hits.surface(centre.subtract(dir.scale(STANDOFF)), to);
                        // Another node in the way: traverse uncovers a turret plate the hull hides at rest.
                        if (hit != null && hit.node() != i) {
                            hit = hits.surface(centre.subtract(dir.scale(CLEARANCE)), to);
                        }
                        if (hit == null || hit.point().distanceTo(centre) > REACHED) {
                            continue;
                        }
                        // A fitting standing off the plate, or a face crossing it, is what the ray meets.
                        if (!plate.equals(hit.plate()) && (hit.point().distanceTo(centre) > COVERED
                                || Math.abs(hit.normal().dot(dir.toVector3f())) < 0.99f)) {
                            continue;
                        }
                        HullResolver.Plate resolved = HullResolver.plate(vehicle, profile, hit.node(), hit.point(),
                                hit.normal(), hit.plate(), dir, false);
                        if (!plate.equals(hit.plate()) || resolved == null || !plate.equals(resolved.plateId())) {
                            helper.fail(String.format(Locale.ROOT, "%s: triangle %d of %s bound to '%s' read '%s' / resolver '%s'; "
                                            + "centre %.3f %.3f %.3f, struck node %s",
                                    vehicle.getType(), tri, node.mesh().name(), plate, hit.plate(),
                                    resolved == null ? null : resolved.plateId(), c.x, c.y, c.z,
                                    hits.model().nodes().get(hit.node()).mesh().name()));
                            return false;
                        }
                        reached.merge(plate, 1, Integer::sum);
                        break;
                    }
                }
            }
        }
        return true;
    }

    private static float[][] spread() {
        List<float[]> out = new ArrayList<>();
        for (int a = 1; a < 7; a++) {
            for (int b = 1; b < 8 - a; b++) {
                out.add(new float[]{a / 8f, b / 8f, (8 - a - b) / 8f});
            }
        }
        return out.toArray(float[][]::new);
    }
}

package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.ballistics.hit.GltfReader;
import com.wf.combinedassault.render.gem.AircraftAssembly.Arm;
import com.wf.combinedassault.render.gem.AircraftAssembly.Bridge;
import com.wf.combinedassault.render.gem.AircraftAssembly.Shop;
import com.wf.combinedassault.render.gem.AircraftPlan.Part;
import com.wf.combinedassault.render.gem.shard.ShardCut;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfMesh;
import com.wf.gemrender.gltf.GltfPaletteLayout;
import com.wf.gemrender.gltf.MeshGeometry;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.morph.GltfMorphLayout;
import com.wf.gemrender.gltf.skin.SkinnedBounds;
import com.wf.gemrender.gltf.skin.VertexSkinning;
import com.wf.gemrender.texture.SpriteUv;
import com.wf.gemrender.texture.VariantUv;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.SimpleModel;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AircraftPlanTest {

    private static final float REACH = 5.68f;
    private static final float FASTEST = 0.95f, HARDEST = 0.028f;

    /**
     * {@code side}, {@code rails}: hall, blocks, {@code side} 0 = built by drones in the open; {@code gaps}: parts the model itself leaves hanging.
     */
    @ParameterizedTest
    @CsvSource({"ah_6,800,5.2,6.9,4,1,0", "uh1d,800,5.2,6.9,4,1,0", "amazog,1400,3,5,5.7,1,0", "uh1d,6000,5.2,6.9,4,1,0", "f16c,6000,13.6,7,13.5,2,0",
            "a10,1600,13.6,7,13.5,2,0", "av8b,1200,13.6,7,13.5,2,1", "f16c,1400,13.6,7,13.5,2,0", "f22a,1400,13.6,7,13.5,2,0",
            "f35a,1400,13.6,7,13.5,2,0", "rafale,1400,13.6,7,13.5,2,0", "su33,1400,13.6,7,13.5,2,0", "su47,1400,13.6,7,13.5,2,0",
            "tornado,1400,13.6,7,13.5,2,1", "mq9,1400,13.6,7,13.5,2,0", "ah64d,1400,13.6,7,13.5,2,0", "ka52,1400,13.6,7,13.5,2,0",
            "mh60l,1400,13.6,7,13.5,2,0", "w3,1400,13.6,7,13.5,2,0",
            "mi24,1600,10,9.1,10.5,2,0", "ch47,3000,10.2,9,13,2,0", "mv22,1600,13.9,12.6,9.4,2,0", "b2a,1600,28.3,7.7,10.4,2,2",
            "c130j,3000,22.2,14.5,15.2,3,0", "tu95ms,3000,27,15.1,24.6,4,5", "c5,6000,36,22.4,37.6,7,0",
            "mi24,4800,0,0,0,1,0", "mi24,2400,0,0,0,2,0", "ch47,2400,0,0,0,2,0", "mv22,2400,0,0,0,2,0", "b2a,4800,0,0,0,2,2",
            "c130j,9600,0,0,0,1,0", "c130j,4800,0,0,0,2,0", "tu95ms,7200,0,0,0,3,5", "c5,48000,0,0,0,1,0", "c5,9600,0,0,0,5,0",
            "ah_6,18000,5.2,6.9,4,1,0", "av8b,30000,13.6,7,13.5,2,1", "a10,36000,13.6,7,13.5,2,0"})
    void nothingFloats(String id, int ticks, float side, float rails, float half, int bridges, int gaps) throws IOException {
        GemRenderGltfModel model = model(id);
        Matrix4f[] pose = model.restPalette();
        AircraftPlan.Nodes nodes = AircraftPlan.Nodes.of(model, pose);
        ShardCut cut = ShardCut.parts(model, pose, pose, nodes.whole(), -1);
        Vector3f lo = new Vector3f(Float.MAX_VALUE), hi = new Vector3f(-Float.MAX_VALUE);
        for (Vector3f[] plate : cut.touch.points) {
            for (Vector3f p : plate) {
                lo.min(p);
                hi.max(p);
            }
        }
        float middle = (lo.z + hi.z) / 2;
        float size = side == 3 ? 0.55f : 1;
        Shop shop = side == 0 ? Shop.around(lo, hi, bridges)
                : new Shop(new Vector3f(-side, 2.3f, middle - half), new Vector3f(side, rails, middle + half), middle - half + 1, middle + half - 1,
                bridges, side < 6 ? 2.4f : side, REACH * size, 0.65f * size, 0.62f + 1.15f * size, 1.51f, false);
        float ceiling = shop.hi().y;
        AircraftPlan plan = AircraftPlan.of(cut, nodes, shop, ticks);

        boolean[] on = new boolean[cut.shards.length];
        Set<Part> there = new HashSet<>();
        for (int round = 1; round <= plan.rounds(); round++) {
            int now = round;
            List<Part> placed = plan.parts.stream().filter(p -> p.round == now).toList();
            for (Part part : placed) {
                assertTrue(part.propped || there.contains(part.on) || part.plates.stream().anyMatch(i -> stands(cut, i)
                        || Arrays.stream(cut.touch.near[i]).anyMatch(k -> on[k])), part.stage + " at " + part.centre + " held by nothing");
            }
            placed.forEach(p -> p.plates.forEach(i -> on[i] = true));
            there.addAll(placed);
        }
        for (boolean plate : on) {
            assertTrue(plate, "left out");
        }
        List<Part> hanging = plan.parts.stream().filter(p -> p.gap > 0).toList();
        assertTrue(hanging.size() <= gaps && hanging.stream().allMatch(p -> p.gap < 0.35f), "touching nothing: " + hanging.size());

        AircraftMotion motion = new AircraftMotion(plan);
        Matrix4f place = new Matrix4f();
        Bridge[] idle = AircraftMotion.idle(shop);
        Vector3f[][] flight = new Vector3f[bridges][], speed = new Vector3f[bridges][3];
        float fastest = 0, hardest = 0;
        int hard = 0;
        Vector3f[][] tools = new Vector3f[bridges][2];
        int[][] still = new int[bridges][2];
        int resting = 0, longest = 0;
        String where = "", there2 = "";
        for (int t = 0; t <= ticks; t++) {
            float progress = (float) t / ticks, before = Float.NEGATIVE_INFINITY;
            for (int b = 0; b < bridges; b++) {
                Bridge bridge = motion.bridge(b, progress);
                assertTrue(bridge.z() - before > AircraftPlan.GAP - 0.01f, "bridges run into each other at " + progress);
                assertTrue(bridge.hook().isFinite(), "hook at " + progress);
                if (shop.flown()) {
                    List<Vector3f> drones = List.of(bridge.hook(), bridge.arms()[0].at(), bridge.arms()[1].at());
                    for (int d = 0; t > 0 && d < drones.size(); d++) {
                        float way = drones.get(d).distance(flight[b][d]);
                        if (way > fastest) {
                            fastest = way;
                            where = (d == 0 ? "hook" : "tool") + " in round " + progress / AircraftPlan.PAINT * plan.rounds() + " of " + plan.rounds();
                        }
                        Vector3f now = new Vector3f(drones.get(d)).sub(flight[b][d]);
                        float push = speed[b][d] == null ? 0 : now.distance(speed[b][d]);
                        speed[b][d] = now;
                        if (push > HARDEST) {
                            hard++;
                        }
                        if (push > hardest) {
                            hardest = push;
                            there2 = (d == 0 ? "hook" : "tool") + " in round " + progress / AircraftPlan.PAINT * plan.rounds();
                        }
                        assertTrue(drones.get(d).y > -0.05f, "underground at " + progress);
                    }
                    flight[b] = drones.toArray(Vector3f[]::new);
                } else {
                    assertTrue(bridge.hook().y <= ceiling - 1.5f, "hook at " + progress);
                }
                before = bridge.z();
                for (int a = 0; a < 2; a++) {
                    Vector3f at = bridge.arms()[a].at();
                    boolean rests = bridge.arms()[a].work() == VehicleAssembly.Work.MOVE && tools[b][a] != null && at.distance(tools[b][a]) < 0.002f;
                    still[b][a] = rests ? still[b][a] + 1 : 0;
                    resting += rests ? 1 : 0;
                    longest = Math.max(longest, still[b][a]);
                    tools[b][a] = new Vector3f(at);
                }
                for (Arm arm : bridge.arms()) {
                    float reach = new Vector3f(arm.at()).fma(shop.tool(), arm.normal()).distance(arm.shoulder());
                    assertTrue(reach <= shop.reach() + 0.03f, "arm " + reach + " at " + progress);
                    assertTrue(arm.shoulder().y <= ceiling - shop.hang() + 1e-3f, "mast shorter than none at " + progress);
                }
                if (t == 0) {
                    assertEquals(0, bridge.hook().distance(idle[b].hook()) + bridge.arms()[0].at().distance(idle[b].arms()[0].at()), 1e-3f);
                }
            }
        }
        if (!shop.flown()) {
            System.out.printf("ARMS %s %d rounds %d parts %d at rest %.0f %%, longest %d%n", id, ticks, plan.rounds(), plan.parts.size(),
                    100f * resting / ticks / bridges / 2, longest);
            assertTrue(resting < 0.12f * ticks * bridges * 2, "arms at rest");
        }
        if (shop.flown()) {
            System.out.println("FLOWN " + id + " " + ticks + "/" + bridges + " rounds " + plan.rounds() + " parts " + plan.parts.size() + " fastest " + fastest + " " + where + " hardest " + hardest + " " + there2 + " over " + 100f * hard / ticks / bridges / 3 + " %");
        }
        assertTrue(fastest < FASTEST, id + ": a drone at " + fastest + " blocks a tick, " + where);
        for (Part part : plan.parts) {
            assertFalse(motion.place(part, 0, place), "there at the start");
            assertTrue(motion.place(part, AircraftPlan.PAINT, place) && place.equals(new Matrix4f(), 1e-4f), "in its place once built");
        }
        assertEquals(0, motion.propped(1), 1e-4f);
        assertTrue(motion.painted(lo.z, 1) && motion.painted(hi.z, 1) && !motion.painted(lo.z, AircraftPlan.PAINT));
    }

    private static boolean stands(ShardCut cut, int plate) {
        return Arrays.stream(cut.touch.points[plate]).anyMatch(p -> p.y < 0.1f);
    }

    private static GemRenderGltfModel model(String id) throws IOException {
        Path file;
        try (var files = Files.walk(Path.of(System.getProperty("combinedassault.rawGlbs")))) {
            file = files.filter(p -> p.endsWith(Path.of("aircraft", id, id + ".glb"))).findFirst().orElseThrow();
        }
        GltfReader.Model read = GltfReader.read(Files.readAllBytes(file), (uri, location) -> {
            throw new IOException("external buffer " + uri);
        });
        int n = read.nodes().size();
        String[] names = new String[n];
        int[] parents = new int[n];
        float[] trs = new float[n * NodeTable.TRS_STRIDE];
        int vertices = read.nodes().stream().mapToInt(node -> node.triangles().length / 3).sum(), v = 0;
        float[] positions = new float[vertices * 3], normals = new float[vertices * 3], weights = new float[vertices * 4];
        int[] joints = new int[vertices * 4], indices = new int[vertices];
        for (int i = 0; i < n; i++) {
            GltfReader.Node node = read.nodes().get(i);
            names[i] = node.name();
            parents[i] = node.parent();
            Vector3f at = node.local().getTranslation(new Vector3f()), scale = node.local().getScale(new Vector3f());
            Quaternionf turn = node.local().getNormalizedRotation(new Quaternionf());
            System.arraycopy(new float[]{at.x, at.y, at.z, turn.x, turn.y, turn.z, turn.w, scale.x, scale.y, scale.z}, 0, trs,
                    i * NodeTable.TRS_STRIDE, 10);
            if (read.undrawn().get(i) || node.role().equals("collider") || node.role().equals("hit")) {
                continue;
            }
            float[] t = node.triangles();
            for (int k = 0; k < t.length; k += 9) {
                Vector3f a = new Vector3f(t[k], t[k + 1], t[k + 2]);
                Vector3f normal = new Vector3f(t[k + 3], t[k + 4], t[k + 5]).sub(a).cross(new Vector3f(t[k + 6], t[k + 7], t[k + 8]).sub(a));
                if (normal.lengthSquared() > 0) {
                    normal.normalize();
                }
                for (int corner = 0; corner < 3; corner++, v++) {
                    for (int axis = 0; axis < 3; axis++) {
                        positions[v * 3 + axis] = t[k + corner * 3 + axis];
                        normals[v * 3 + axis] = normal.get(axis);
                    }
                    Arrays.fill(joints, v * 4, v * 4 + 4, i);
                    weights[v * 4] = 1;
                    indices[v] = v;
                }
            }
        }
        positions = Arrays.copyOf(positions, v * 3);
        VertexSkinning skin = VertexSkinning.weighted(v, Arrays.copyOf(joints, v * 4), Arrays.copyOf(weights, v * 4));
        MeshGeometry mesh = MeshGeometry.of(positions, Arrays.copyOf(normals, v * 3), new float[v * 2], Arrays.copyOf(indices, v), skin,
                SpriteUv.IDENTITY, 0);
        SkinnedBounds.Builder bounds = new SkinnedBounds.Builder();
        bounds.add(positions, v, skin);
        return new GemRenderGltfModel(new SimpleModel(List.of(new Model.ConfiguredMesh(SimpleMaterial.builder().build(), new GltfMesh(mesh)))),
                GltfPaletteLayout.ofNodes(NodeTable.ofNodes(names, parents, trs)), bounds.build(), GltfMorphLayout.NONE, Map.of(), null, List.of(),
                List.of(VariantUv.NONE), -1, List.of());
    }
}

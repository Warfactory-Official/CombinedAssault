package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.ballistics.hit.GltfReader;
import com.wf.combinedassault.render.gem.CarPlan.Pose;
import com.wf.combinedassault.render.gem.CarPlan.Trip;
import com.wf.combinedassault.render.gem.VehicleAssembly.Work;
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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CarPlanTest {

    private static final float FLOOR = -0.36F, RAISED = 3.6F;
    /** Blocks a tick: tool, foot along its rail. */
    private static final float FASTEST = 0.5F, SLIDING = 0.6F;
    /** Arms' speed over the usual where the shortest recipe leaves no choice. */
    private static final float HURRIED = 1.7F;
    /** Share of ticks an arm may brush past a post. */
    private static final float BRUSHES = 0.015F;

    @ParameterizedTest
    @CsvSource({"rail_flatbed,650", "rail_wagon,650", "rail_coach,650", "rail_steam,650", "rail_locomotive,650",
            "rail_flatbed,5850", "rail_wagon,5850", "rail_coach,5850", "rail_steam,5850", "rail_locomotive,5850",
            "rail_coach,11850", "rail_locomotive,2250",
            "rail_flatbed,11850", "rail_wagon,11850", "rail_tanker,14250", "rail_coach,14250", "rail_steam,14250", "rail_transporter,17850",
            "rail_pylon,21450", "rail_locomotive,21450", "rail_drill,23850", "rail_mim104,23850", "rail_battery,23850", "rail_electric,29850"})
    void armsPutItTogether(String id, int ticks) throws IOException {
        GemRenderGltfModel model = model(id);
        NodeTable table = model.layout().nodeTable();
        Matrix4f[] pose = model.restPalette();
        ShardCut cut = ShardCut.parts(model, pose, pose, CarPlan.whole(table, pose.length), -1);
        float length = 0;
        for (Vector3f[] plate : cut.touch.points) {
            for (Vector3f p : plate) {
                length = Math.max(length, 2 * Math.abs(p.z));
            }
        }
        long began = System.nanoTime();
        CarPlan plan = new CarPlan(cut, table, new CarPlan.Shop(FLOOR, RAISED, Math.clamp(length / 2 - 3, 3.2F, 6.4F)), ticks);
        long took = (System.nanoTime() - began) / 1_000_000;

        Matrix4f place = new Matrix4f();
        Vector3f p = new Vector3f();
        Pose arm = new Pose();
        Vector3f[] tools = new Vector3f[CarPlan.LANES], feet = new Vector3f[CarPlan.LANES];
        float fastest = 0, sliding = 0, short_ = 0, foul = 0;
        int fouled = 0, welding = 0, bolting = 0, carrying = 0;
        String where = "", at = "", reach = "";
        for (int t = 0; t <= ticks + CarPlan.PARK; t++) {
            for (int lane = 0; lane < CarPlan.LANES; lane++) {
                plan.arm(lane, t, arm);
                assertTrue(arm.at.isFinite() && arm.normal.isFinite() && arm.base.isFinite(), "arm " + lane + " at " + t);
                if (tools[lane] != null) {
                    float way = tools[lane].distance(arm.at);
                    if (way > fastest) {
                        fastest = way;
                        where = lane + "@" + t;
                    }
                    sliding = Math.max(sliding, feet[lane].distance(arm.base));
                }
                tools[lane] = new Vector3f(arm.at);
                feet[lane] = new Vector3f(arm.base);
                if (arm.work != Work.MOVE) {
                    float over = plan.stretch(arm) - CarPlan.REACH;
                    if (over > short_) {
                        short_ = over;
                        reach = lane + "@" + t + " " + arm.work + " " + arm.at + " " + arm.normal + " base " + arm.base;
                    }
                }
                float in = plan.fouls(arm);
                fouled += in > 0.1F ? 1 : 0;
                if (in > foul) {
                    foul = in;
                    at = lane + "@" + t + " " + arm.work + " " + arm.at + " base " + arm.base;
                }
                welding += arm.work == Work.WELD ? 1 : 0;
                bolting += arm.work == Work.BOLT ? 1 : 0;
                assertTrue(arm.work != Work.WELD && arm.work != Work.BOLT || arm.tool == (arm.work == Work.BOLT ? -1 : 1), "wrong tool");
                carrying += arm.work == Work.CARRY ? 1 : 0;
            }
        }
        int hanging = 0;
        for (Trip trip : plan.trips) {
            hanging += trip.gap > 0.2F ? 1 : 0;
            float seen = trip.start - 200;
            while (!plan.place(trip, seen, place)) {
                seen += 0.25F;
            }
            for (int i : trip.plates) {
                for (Vector3f q : cut.touch.points[i]) {
                    place.transformPosition(p.set(q).add(0, trip.stage.high() ? RAISED : 0, 0));
                    assertTrue(p.y < FLOOR, "seen to appear: " + trip.stage + " " + p);
                }
            }
            for (float t = trip.picked; t < trip.placed; t++) {
                plan.arm(trip.lane, t, arm);
                assertTrue(plan.place(trip, t, place) && arm.work == Work.CARRY);
                assertTrue(place.transformPosition(p.set(trip.clamp)).distance(arm.at) < 0.1F, "out of its gripper");
            }
            assertTrue(trip.placed <= ticks && trip.picked > trip.start && trip.end > trip.placed, "in time");
            assertTrue(plan.place(trip, trip.placed - 1e-3F, place) && place.equals(new Matrix4f(), 1e-2F), "lands on its place");
        }
        double deepest = plan.trips.stream().filter(trip -> trip.stage.high()).mapToDouble(trip -> trip.size.x).max().orElse(0);
        straps(id, plan);
        System.out.printf("PLAN %s %d rounds %d trips %d plates %d haste %.2f plan %d ms | round %.0f fetch %.0f carry %.0f | tool %.2f at %s foot %.2f | short %.2f foul %.2f for %d at %s | straps %d weld %d bolt %d carry %d hanging %d deep %.2f stages %s%n",
                id, ticks, plan.rounds, plan.trips.size(), cut.shards.length, plan.haste, took,
                plan.trips.stream().mapToDouble(trip -> trip.end - trip.start).average().orElse(0),
                plan.trips.stream().mapToDouble(trip -> trip.picked - trip.start).average().orElse(0),
                plan.trips.stream().mapToDouble(trip -> trip.placed - trip.picked).average().orElse(0),
                fastest, where, sliding, short_, foul, fouled, at, plan.trips.stream().mapToInt(trip -> trip.straps.size()).sum(), welding, bolting, carrying, hanging, deepest,
                Arrays.stream(CarPlan.Stage.values()).map(s -> s + "=" + plan.trips.stream().filter(trip -> trip.stage == s).count()
                        + "/" + plan.trips.stream().filter(trip -> trip.stage == s).mapToInt(trip -> trip.round).distinct().count()).toList());
        for (Trip trip : plan.of) {
            assertTrue(trip != null, "left out");
        }
        assertTrue(plan.haste <= (ticks < 1000 ? HURRIED : 1), "arms hurried " + plan.haste);
        assertEquals(0, hanging, "held by nothing");
        assertTrue(welding > 0 && bolting > 0, "joined one way only");
        assertTrue(short_ < 0.03F, "arm short by " + short_ + ": " + reach);
        assertTrue(foul < 0.6F && fouled < BRUSHES * CarPlan.LANES * ticks, "arm in something, " + fouled + ": " + at);
        assertTrue(ticks < 1000 || fastest < FASTEST && sliding < SLIDING, "too fast: " + fastest + " " + where + ", foot " + sliding);
        assertFalse(plan.place(plan.trips.getFirst(), 0, place), "there at the start");
        for (int lane = 0; lane < CarPlan.LANES; lane++) {
            plan.arm(lane, ticks + CarPlan.PARK, arm);
            assertTrue(arm.at.equals(plan.arm(lane, 0, new Pose()).at, 1e-3F), "parked again");
        }
    }

    /** Straps leave without a jump and wholly. */
    private static void straps(String id, CarPlan plan) {
        float step = 0.25F, worst = 0, longest = 0, late = 0;
        Matrix4f place = new Matrix4f(), bar = new Matrix4f();
        Pose arm = new Pose();
        for (Trip trip : plan.trips) {
            float from = plan.loosed(trip) - 2, to = plan.loosed(trip) + CarPlan.WIND / plan.haste;
            for (Vector3f[] strap : trip.straps) {
                Vector3f a = null, b = null;
                for (float t = from; t <= to + 2; t += step) {
                    plan.place(trip, t, place);
                    if (trip.stage.high()) {
                        place.translate(0, RAISED, 0);
                    }
                    plan.arm(trip.lane, t, arm);
                    if (!plan.strap(trip, strap, t, place, arm.at, bar)) {
                        break;
                    }
                    assertTrue(t < to + step, id);
                    Vector3f start = bar.transformPosition(new Vector3f()), end = bar.transformPosition(new Vector3f(0, 0, 1));
                    assertTrue(start.isFinite() && end.isFinite(), id);
                    if (a != null) {
                        worst = Math.max(worst, Math.max(a.distance(start), b.distance(end)) / step);
                    }
                    a = start;
                    b = end;
                }
                longest = Math.max(longest, a.distance(b));
                late = Math.max(late, to);
            }
        }
        System.out.printf("STRAPS %s fastest %.2f a tick, left over %.3f, last gone %.0f of %d%n", id, worst, longest, late, (int) plan.ticks);
        assertTrue(longest < 0.05F, id + " " + longest);
        assertTrue(plan.ticks < 1000 || worst < 0.6F, id + " " + worst);
    }

    private static GemRenderGltfModel model(String id) throws IOException {
        Path file;
        try (var files = Files.walk(Path.of(System.getProperty("combinedassault.rawGlbs")))) {
            file = files.filter(p -> p.endsWith(Path.of("ground", id, id + ".glb"))).findFirst().orElseThrow();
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

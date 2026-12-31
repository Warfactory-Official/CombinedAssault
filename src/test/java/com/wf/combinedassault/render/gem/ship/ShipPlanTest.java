package com.wf.combinedassault.render.gem.ship;

import com.wf.combinedassault.ballistics.hit.GltfReader;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShipPlanTest {

    private static final float REACH = 5.68f;

    /** {@code gaps}: details the model itself leaves hanging. */
    @ParameterizedTest
    @CsvSource({"riverine,400,0.36,0", "riverine,6000,0.36,0", "riverine,12000,0.36,0", "narcosub,1200,2.18,0", "lcac,2400,0,0", "osa,2400,1.65,0", "visby,4800,2.2,0", "kilo,4800,3,0",
            "meko_a200,6000,4.3,2", "nimitz,12000,0,0"})
    void nothingFloats(String ship, int ticks, float waterline, int gaps) throws IOException {
        ShipPlan plan = plan(ship, ticks);
        int[] floating = plan.floating();
        assertEquals(0, floating[1], "put on before what carries it");
        assertTrue(floating[0] <= gaps, "touching nothing: " + floating[0]);

        ShipMotion motion = new ShipMotion(plan, waterline, REACH);
        Vector3f hook = new Vector3f(), normal = new Vector3f();
        Matrix4f place = new Matrix4f();
        for (int t = 0; t <= ticks; t += 5) {
            float progress = (float) t / ticks, before = Float.NEGATIVE_INFINITY;
            for (int crane = 0; crane < plan.cranes; crane++) {
                motion.hook(crane, progress, hook);
                assertTrue(hook.z > before, "cranes " + crane + " pass each other at " + progress);
                assertTrue(hook.y <= plan.dock.bridge() + 1e-3f, "hook through its bridge at " + progress);
                before = hook.z;
                for (int side = -1; side <= 1; side += 2) {
                    motion.arm(crane, side, progress, hook, normal);
                    assertTrue(hook.isFinite() && Math.abs(normal.length() - 1) < 1e-3f, "arm at " + progress);
                }
            }
        }
        assertEquals(0, motion.raise(1), 1e-4f);
        for (ShipPlan.Piece piece : plan.pieces) {
            assertEquals(piece.gone > 1, motion.place(piece, ShipPlan.BUILT, place), "there once built");
            assertTrue(place.equals(new Matrix4f(), 1e-4f) || piece.gone <= 1, "in its place once built");
        }
    }

    private static ShipPlan plan(String ship, int ticks) throws IOException {
        Path raw = Path.of(System.getProperty("combinedassault.rawGlbs"));
        Path file;
        try (var files = Files.walk(raw)) {
            file = files.filter(p -> p.endsWith(Path.of("ships", ship, ship + ".glb"))).findFirst().orElseThrow();
        }
        GltfReader.Model model = GltfReader.read(Files.readAllBytes(file), (uri, location) -> {
            throw new IOException("external buffer " + uri);
        });
        int n = model.nodes().size();
        String[] names = new String[n];
        int[] parents = new int[n];
        List<ShipPlan.Part> parts = new ArrayList<>();
        Vector3f p = new Vector3f();
        for (int i = 0; i < n; i++) {
            GltfReader.Node node = model.nodes().get(i);
            names[i] = node.name();
            parents[i] = node.parent();
            float[] t = node.triangles();
            if (model.undrawn().get(i) || t.length == 0 || node.name().startsWith("collider")) {
                continue;
            }
            float[] v = new float[t.length / 3 * ShipPlan.STRIDE];
            for (int k = 0; k < t.length / 3; k++) {
                node.world().transformPosition(p.set(t[k * 3], t[k * 3 + 1], t[k * 3 + 2]));
                v[k * ShipPlan.STRIDE] = p.x;
                v[k * ShipPlan.STRIDE + 1] = p.y;
                v[k * ShipPlan.STRIDE + 2] = p.z;
            }
            parts.add(new ShipPlan.Part(i, 0, v));
        }
        return new ShipPlan(names, parents, parts, ticks);
    }
}

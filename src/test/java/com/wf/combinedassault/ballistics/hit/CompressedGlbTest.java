package com.wf.combinedassault.ballistics.hit;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** gltfpack output (build-time {@code compressGlbs}) must read as the raw glb through {@link GltfReader}; gltfpack drops coincident / degenerate triangles (accepted), so area may shrink, never grow. */
class CompressedGlbTest {
    private static GltfReader.Model read(Path file) throws IOException {
        return GltfReader.read(Files.readAllBytes(file), (uri, location) -> {
            throw new IOException("external buffer " + uri);
        });
    }

    private static double area(float[] t) {
        double sum = 0;
        for (int i = 0; i + 8 < t.length; i += 9) {
            double ux = t[i + 3] - t[i], uy = t[i + 4] - t[i + 1], uz = t[i + 5] - t[i + 2];
            double vx = t[i + 6] - t[i], vy = t[i + 7] - t[i + 1], vz = t[i + 8] - t[i + 2];
            sum += Math.sqrt(Math.pow(uy * vz - uz * vy, 2) + Math.pow(uz * vx - ux * vz, 2) + Math.pow(ux * vy - uy * vx, 2)) / 2;
        }
        return sum;
    }

    private static void sameMatrix(Matrix4f a, Matrix4f b, String where) {
        float[] x = a.get(new float[16]);
        float[] y = b.get(new float[16]);
        for (int i = 0; i < 16; i++) {
            assertEquals(x[i], y[i], 1e-4f * Math.max(1f, Math.abs(x[i])), where + " matrix[" + i + "]");
        }
    }

    @Test
    void everyJarGlbReadsAsTheRawOne() throws IOException {
        String compressed = System.getProperty("combinedassault.compressedGlbs");
        Assumptions.assumeTrue(compressed != null, "compress_glb=false");
        Path raw = Path.of(System.getProperty("combinedassault.rawGlbs"));
        List<Path> files;
        try (Stream<Path> walk = Files.walk(raw)) {
            files = walk.filter(p -> p.toString().endsWith(".glb")).toList();
        }
        assertTrue(files.size() > 50, "glbs found: " + files.size());
        List<String> bad = new ArrayList<>();
        for (Path file : files) {
            String rel = raw.relativize(file).toString();
            GltfReader.Model a = read(file);
            GltfReader.Model b = read(Path.of(compressed).resolve(rel));
            try {
                assertEquals(a.nodes().size(), b.nodes().size(), "node count");
                assertEquals(a.materials(), b.materials(), "materials");
                assertEquals(a.looks(), b.looks(), "looks");
                for (int i = 0; i < a.nodes().size(); i++) {
                    GltfReader.Node x = a.nodes().get(i);
                    GltfReader.Node y = b.nodes().get(i);
                    String where = x.name();
                    assertEquals(x.name(), y.name());
                    assertEquals(x.parent(), y.parent(), where + " parent");
                    assertEquals(x.role(), y.role(), where + " role");
                    assertEquals(x.iface(), y.iface(), where + " iface");
                    assertEquals(x.meta(), y.meta(), where + " meta");
                    sameMatrix(x.world(), y.world(), where);
                    NodeRole role = NodeRole.of(x.role());
                    if (role != null && role.kind == NodeRole.Kind.SHAPE) {
                        assertTrue(Arrays.equals(x.triangles(), y.triangles()), where + " shape geometry changed");
                    }
                    double ax = area(x.triangles());
                    assertTrue(area(y.triangles()) <= ax * (1 + 5e-3), where + " area grew");
                    assertTrue(x.triangles().length == 0 || y.triangles().length > 0, where + " lost every triangle");
                    assertEquals(a.undrawn().get(i), b.undrawn().get(i), where + " undrawn");
                }
                assertEquals(a.clips().size(), b.clips().size(), "clips");
                for (int c = 0; c < a.clips().size(); c++) {
                    GltfReader.Clip x = a.clips().get(c);
                    GltfReader.Clip y = b.clips().get(c);
                    assertEquals(x.name(), y.name());
                    assertEquals(x.duration(), y.duration(), 1e-5f, x.name() + " duration");
                    assertEquals(x.channels().size(), y.channels().size(), x.name() + " channels");
                    for (int k = 0; k < x.channels().size(); k++) {
                        float[] sa = new float[4];
                        float[] sb = new float[4];
                        for (float t : new float[]{0f, x.duration() * 0.37f, x.duration()}) {
                            x.channels().get(k).sample(t, sa);
                            y.channels().get(k).sample(t, sb);
                            if (x.channels().get(k).path() == GltfReader.ROTATION) {
                                float dot = Math.abs(sa[0] * sb[0] + sa[1] * sb[1] + sa[2] * sb[2] + sa[3] * sb[3]);
                                assertTrue(dot > 1f - 1e-4f, x.name() + " channel " + k + " @" + t + " dot " + dot);
                                continue;
                            }
                            for (int i = 0; i < 4; i++) {
                                assertEquals(sa[i], sb[i], 2e-3f, x.name() + " channel " + k + " @" + t);
                            }
                        }
                    }
                }
            } catch (AssertionError e) {
                bad.add(rel + ": " + e.getMessage());
            }
        }
        assertTrue(bad.isEmpty(), bad.size() + " glb differ:\n" + String.join("\n", bad));
    }
}

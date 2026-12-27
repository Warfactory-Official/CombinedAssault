package com.wf.combinedassault.render.gem.ship;

import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DirectStaging;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfMesh;
import com.wf.gemrender.gltf.GltfPaletteLayout;
import com.wf.gemrender.gltf.MeshGeometry;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.morph.GltfMorphLayout;
import com.wf.gemrender.gltf.skin.SkinnedBounds;
import com.wf.gemrender.gltf.skin.VertexSkinning;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.SpriteUv;
import com.wf.gemrender.texture.VariantUv;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.SimpleModel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntFunction;

/** Triangles baked once, moved by slot. {@link #triangle} and {@link #bake}: any thread; the rest: render thread. */
@OnlyIn(Dist.CLIENT)
public final class SlotMesh {

    private static final int GROUP = 255;
    private static final int WIDTH = 10;

    /** Writes the slot's place; false = hidden. */
    @FunctionalInterface
    public interface Placement {
        boolean place(int slot, Matrix4f out);
    }

    record Baked(int skin, GltfMesh mesh) {
    }

    private final int slots;
    /** Per group, by skin. */
    private final List<TreeMap<Integer, Vertices>> building = new ArrayList<>();
    final List<List<Baked>> baked = new ArrayList<>();
    /** Null: nothing in the group. */
    private final List<SkinnedBounds> bounds = new ArrayList<>();
    private final List<GltfPaletteLayout> layouts = new ArrayList<>();

    public SlotMesh(int slots) {
        this.slots = slots;
        for (int at = 0; at < slots; at += GROUP) {
            building.add(new TreeMap<>());
        }
    }

    /** @param v corners of {@link ShipPlan#STRIDE} floats from {@code at} */
    public void triangle(int slot, int skin, float[] v, int at, int second, int third, int color, boolean reversed) {
        Vertices out = building.get(slot / GROUP).computeIfAbsent(skin, k -> new Vertices());
        out.add(v, at, slot % GROUP, color, reversed);
        out.add(v, reversed ? third : second, slot % GROUP, color, reversed);
        out.add(v, reversed ? second : third, slot % GROUP, color, reversed);
    }

    public SlotMesh bake() {
        for (int g = 0; g < building.size(); g++) {
            int count = Math.min(GROUP, slots - g * GROUP);
            SkinnedBounds.Builder box = new SkinnedBounds.Builder();
            List<Baked> meshes = new ArrayList<>();
            building.get(g).forEach((skin, vertices) -> {
                VertexSkinning skinning = vertices.skinning();
                MeshGeometry geometry = vertices.geometry(skinning);
                box.add(geometry.positions(), geometry.vertexCount(), skinning);
                meshes.add(new Baked(skin, new GltfMesh(geometry)));
            });
            baked.add(meshes);
            bounds.add(meshes.isEmpty() ? null : box.build());
            layouts.add(layout(count));
        }
        building.clear();
        return this;
    }

    private static GltfPaletteLayout layout(int count) {
        String[] names = new String[count];
        int[] parents = new int[count];
        float[] trs = new float[count * NodeTable.TRS_STRIDE];
        for (int i = 0; i < count; i++) {
            names[i] = "slot" + i;
            parents[i] = -1;
            trs[i * NodeTable.TRS_STRIDE + NodeTable.ROTATION + 3] = 1;
            Arrays.fill(trs, i * NodeTable.TRS_STRIDE + NodeTable.SCALE, i * NodeTable.TRS_STRIDE + NodeTable.SCALE + 3, 1);
        }
        return GltfPaletteLayout.ofNodes(NodeTable.ofNodes(names, parents, trs));
    }

    /** One set of materials on the meshes; {@code skins}: none = not drawn. */
    public Dressed dress(GemRenderGltfModel source, IntFunction<List<Material>> skins) {
        Dressed out = new Dressed(source.paintReference());
        for (int g = 0; g < baked.size(); g++) {
            List<Model.ConfiguredMesh> meshes = new ArrayList<>();
            for (Baked mesh : baked.get(g)) {
                skins.apply(mesh.skin).forEach(material -> meshes.add(new Model.ConfiguredMesh(material, mesh.mesh)));
            }
            if (!meshes.isEmpty()) {
                GemRenderGltfModel model = new GemRenderGltfModel(new SimpleModel(meshes), layouts.get(g), bounds.get(g),
                        GltfMorphLayout.NONE, Map.of(), source.atlas(), source.textures(), source.variants(), source.paintReference(),
                        List.of());
                out.groups.add(new Dressed.Group(model, g * GROUP, model.newPalette(), model.newPalette()));
            }
        }
        return out;
    }

    public static final class Dressed {

        private record Group(GemRenderGltfModel model, int first, Matrix4f[] palette, Matrix4f[] rest) {
        }

        private final List<Group> groups = new ArrayList<>();
        private final int paintReference;

        private Dressed(int paintReference) {
            this.paintReference = paintReference;
        }

        /** False => uploading, ask again. */
        public boolean ready() {
            boolean ready = true;
            for (Group group : groups) {
                ready &= DirectStaging.ready(group.model);
            }
            return ready;
        }

        public void draw(Placement placement, Matrix4f pose, int light, Paint paint) {
            for (Group group : groups) {
                boolean any = false;
                for (int k = 0; k < group.palette.length; k++) {
                    if (placement.place(group.first + k, group.palette[k])) {
                        any = true;
                    } else {
                        group.palette[k].scaling(0);
                    }
                }
                if (any) {
                    DirectRenderer.submitPalette(group.model, group.palette, null, pose, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF,
                            DirectPass.LEVEL, VariantUv.NONE, TextureSlots.NONE, DrawLook.BODY, paint, paintReference, group.rest);
                }
            }
        }

        public void release() {
            groups.forEach(group -> DirectRenderer.release(group.model));
            groups.clear();
        }
    }

    /** Like corners shared. xyz, normal, uv, slot, colour. */
    private static final class Vertices {
        private float[] raw = new float[1024 * WIDTH];
        private int n;
        private int[] indices = new int[3072];
        private int used;
        private int[] table = new int[4096];
        private final float[] next = new float[WIDTH];

        void add(float[] v, int at, int slot, int color, boolean reversed) {
            System.arraycopy(v, at, next, 0, ShipPlan.STRIDE);
            for (int k = 3; k < 6 && reversed; k++) {
                next[k] = -next[k];
            }
            next[8] = slot;
            next[9] = Float.intBitsToFloat(color & 0xFFFFFF);
            if (used == indices.length) {
                indices = Arrays.copyOf(indices, used * 2);
            }
            indices[used++] = find();
        }

        private int find() {
            if (n * 2 >= table.length) {
                table = new int[table.length * 2];
                for (int i = 0; i < n; i++) {
                    int at = hash(raw, i * WIDTH) & table.length - 1;
                    while (table[at] != 0) {
                        at = at + 1 & table.length - 1;
                    }
                    table[at] = i + 1;
                }
            }
            int at = hash(next, 0) & table.length - 1;
            while (table[at] != 0) {
                int known = (table[at] - 1) * WIDTH;
                if (Arrays.equals(raw, known, known + WIDTH, next, 0, WIDTH)) {
                    return table[at] - 1;
                }
                at = at + 1 & table.length - 1;
            }
            table[at] = n + 1;
            if ((n + 1) * WIDTH > raw.length) {
                raw = Arrays.copyOf(raw, raw.length * 2);
            }
            System.arraycopy(next, 0, raw, n * WIDTH, WIDTH);
            return n++;
        }

        private static int hash(float[] v, int at) {
            int h = 1;
            for (int k = 0; k < WIDTH; k++) {
                h = h * 31 + Float.floatToIntBits(v[at + k]);
            }
            h *= 0x9E3779B9;
            return h ^ h >>> 15;
        }

        private float[] channel(int from, int width) {
            float[] out = new float[n * width];
            for (int i = 0; i < n; i++) {
                System.arraycopy(raw, i * WIDTH + from, out, i * width, width);
            }
            return out;
        }

        VertexSkinning skinning() {
            int[] joints = new int[n * 4];
            float[] weights = new float[n * 4];
            for (int i = 0; i < n; i++) {
                Arrays.fill(joints, i * 4, i * 4 + 4, (int) raw[i * WIDTH + 8]);
                weights[i * 4] = 1;
            }
            return VertexSkinning.weighted(n, joints, weights);
        }

        MeshGeometry geometry(VertexSkinning skinning) {
            int[] colors = new int[n];
            Arrays.setAll(colors, i -> Float.floatToRawIntBits(raw[i * WIDTH + 9]) | 0xFF000000);
            return MeshGeometry.of(channel(0, 3), channel(3, 3), channel(6, 2), Arrays.copyOf(indices, used), skinning,
                    SpriteUv.IDENTITY, 0, colors);
        }
    }
}

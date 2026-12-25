package com.wf.combinedassault.render.item;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.vertex.MutableVertexList;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.QuadMesh;
import dev.engine_room.flywheel.lib.model.SingleMeshModel;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.util.ArrayList;
import java.util.List;

/** An item as it lies on the ground, tints baked in, about its own middle. */
public final class ItemMesh implements QuadMesh {

    public record Tinted(BakedQuad quad, int rgb) {
    }

    /** @param quads never empty */
    public record Look(BakedModel model, List<Tinted> quads) {
    }

    /** Equal by model and tints: some models bake new quads on every call. */
    private record Key(BakedModel model, List<Tinted> quads, List<Integer> tints) {

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && key.model == model && key.tints.equals(tints);
        }

        @Override
        public int hashCode() {
            return 31 * System.identityHashCode(model) + tints.hashCode();
        }
    }

    private static final RendererReloadCache<Key, Model> MODELS = new RendererReloadCache<>(key -> new SingleMeshModel(new ItemMesh(key),
            SimpleMaterial.builder().texture(InventoryMenu.BLOCK_ATLAS).cutout(CutoutShaders.ONE_TENTH).backfaceCulling(false).mipmap(false).build()));
    /** x y z, nx ny nz, u v, r g b. */
    private static final int STRIDE = 11;
    /** Ints of one vertex in a {@link BakedQuad}. */
    private static final int BAKED = 8;

    private final float[] data;
    private final Vector4fc sphere;

    public static Model of(ItemStack stack, ClientLevel level) {
        Look look = look(stack, level);
        return MODELS.get(new Key(look.model, look.quads, look.quads.stream().map(Tinted::rgb).toList()));
    }

    /** Items drawn by code have no quads: a barrel instead. */
    public static Look look(ItemStack stack, ClientLevel level) {
        BakedModel model = Minecraft.getInstance().getItemRenderer().getModel(stack, level, null, 0);
        List<Tinted> quads = model.isCustomRenderer() ? List.of() : quads(stack, model);
        return quads.isEmpty() ? look(new ItemStack(Items.BARREL), level) : new Look(model, quads);
    }

    private static List<Tinted> quads(ItemStack stack, BakedModel model) {
        RandomSource random = RandomSource.create();
        List<Tinted> quads = new ArrayList<>();
        for (BakedModel pass : model.getRenderPasses(stack, true)) {
            for (int side = 0; side <= 6; side++) {
                random.setSeed(42);
                for (BakedQuad quad : pass.getQuads(null, side == 6 ? null : Direction.from3DDataValue(side), random, ModelData.EMPTY, null)) {
                    quads.add(new Tinted(quad, quad.isTinted() ? Minecraft.getInstance().getItemColors().getColor(stack, quad.getTintIndex()) : -1));
                }
            }
        }
        return quads;
    }

    private ItemMesh(Key key) {
        PoseStack pose = new PoseStack();
        key.model.applyTransform(ItemDisplayContext.GROUND, pose, false);
        data = new float[key.quads.size() * 4 * STRIDE];
        Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
        Vector3f[] corner = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
        Vector3f normal = new Vector3f(), edge = new Vector3f();
        int at = 0;
        for (Tinted tinted : key.quads) {
            int[] baked = tinted.quad.getVertices();
            for (int i = 0; i < 4; i++) {
                int from = i * BAKED;
                pose.last().pose().transformPosition(Float.intBitsToFloat(baked[from]), Float.intBitsToFloat(baked[from + 1]), Float.intBitsToFloat(baked[from + 2]), corner[i]);
                min.min(corner[i]);
                max.max(corner[i]);
            }
            corner[2].sub(corner[0], normal).cross(corner[3].sub(corner[1], edge));
            if (normal.lengthSquared() > 0) {
                normal.normalize();
            }
            for (int i = 0; i < 4; i++) {
                int from = i * BAKED;
                data[at++] = corner[i].x;
                data[at++] = corner[i].y;
                data[at++] = corner[i].z;
                data[at++] = normal.x;
                data[at++] = normal.y;
                data[at++] = normal.z;
                data[at++] = Float.intBitsToFloat(baked[from + 4]);
                data[at++] = Float.intBitsToFloat(baked[from + 5]);
                data[at++] = (tinted.rgb >> 16 & 255) / 255F;
                data[at++] = (tinted.rgb >> 8 & 255) / 255F;
                data[at++] = (tinted.rgb & 255) / 255F;
            }
        }
        Vector3f middle = min.add(max, new Vector3f()).mul(0.5F);
        for (int i = 0; i < data.length; i += STRIDE) {
            data[i] -= middle.x;
            data[i + 1] -= middle.y;
            data[i + 2] -= middle.z;
        }
        sphere = new Vector4f(0, 0, 0, max.distance(min) / 2);
    }

    @Override
    public int vertexCount() {
        return data.length / STRIDE;
    }

    @Override
    public void write(MutableVertexList to) {
        for (int i = 0, at = 0; i < vertexCount(); i++, at += STRIDE) {
            to.x(i, data[at]);
            to.y(i, data[at + 1]);
            to.z(i, data[at + 2]);
            to.normalX(i, data[at + 3]);
            to.normalY(i, data[at + 4]);
            to.normalZ(i, data[at + 5]);
            to.u(i, data[at + 6]);
            to.v(i, data[at + 7]);
            to.r(i, data[at + 8]);
            to.g(i, data[at + 9]);
            to.b(i, data[at + 10]);
            to.a(i, 1);
            to.overlay(i, OverlayTexture.NO_OVERLAY);
            to.light(i, 0);
        }
    }

    @Override
    public Vector4fc boundingSphere() {
        return sphere;
    }
}

package com.wf.combinedassault.render.gem;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.cache.RemovalListener;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.StaticMesh;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.texture.VariantUv;
import dev.engine_room.flywheel.api.model.Mesh;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;
import dev.engine_room.flywheel.lib.vertex.FullVertexView;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

import java.time.Duration;

/** One-mesh Flywheel models of quads in the block atlas, drawn where Flywheel is off. Render thread. */
@OnlyIn(Dist.CLIENT)
public final class DirectMesh {

    private static final LoadingCache<Model, GemRenderGltfModel> MODELS = CacheBuilder.newBuilder()
            .weakKeys()
            .expireAfterAccess(Duration.ofSeconds(10))
            .removalListener((RemovalListener<Model, GemRenderGltfModel>) gone -> DirectRenderer.release(gone.getValue()))
            .build(CacheLoader.from(DirectMesh::bake));

    private DirectMesh() {
    }

    public static void submit(Model model, Matrix4f pose, int light, int argb) {
        DirectRenderer.submit(MODELS.getUnchecked(model), null, 0, pose, light, OverlayTexture.NO_OVERLAY, argb,
                DirectPass.LEVEL, VariantUv.NONE, TextureSlots.all(InventoryMenu.BLOCK_ATLAS), DrawLook.BODY);
    }

    private static GemRenderGltfModel bake(Model model) {
        Mesh mesh = model.meshes().getFirst().mesh();
        int count = mesh.vertexCount();
        MemoryBlock block = MemoryBlock.malloc(count * FullVertexView.STRIDE);
        try {
            FullVertexView view = new FullVertexView();
            view.ptr(block.ptr());
            view.vertexCount(count);
            mesh.write(view);
            StaticMesh.Builder built = StaticMesh.builder("direct_mesh");
            built.section("atlas", StaticMesh.Alpha.CUTOUT, true);
            for (int i = 0; i < count; i++) {
                built.vertex(view.x(i), view.y(i), view.z(i), view.u(i), view.v(i), view.normalX(i), view.normalY(i), view.normalZ(i),
                        FastColor.ARGB32.colorFromFloat(1, view.r(i), view.g(i), view.b(i)));
                if (i % 4 == 3) {
                    built.quad(i - 3, i - 2, i - 1, i);
                }
            }
            return built.build();
        } finally {
            block.free();
        }
    }
}

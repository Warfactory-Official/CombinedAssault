package com.wf.combinedassault.rail.station.client;

import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.vertex.MutableVertexList;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.QuadMesh;
import dev.engine_room.flywheel.lib.model.SingleMeshModel;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/** Still fluid behind a sight glass: facing +x, unit height from y = 0, {@value #HALF} to each side of z = 0. */
record FluidMesh(TextureAtlasSprite sprite, int rgb) implements QuadMesh {

    private static final float HALF = 0.17F;
    private static final RendererReloadCache<FluidMesh, Model> MODELS = new RendererReloadCache<>(mesh -> new SingleMeshModel(mesh,
            SimpleMaterial.builder().texture(InventoryMenu.BLOCK_ATLAS).mipmap(false).build()));
    private static final Vector4fc SPHERE = new Vector4f(0, 0.5F, 0, 0.6F);

    static Model of(FluidStack fluid) {
        IClientFluidTypeExtensions look = IClientFluidTypeExtensions.of(fluid.getFluid());
        return MODELS.get(new FluidMesh(Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(look.getStillTexture(fluid)), look.getTintColor(fluid) & 0xFFFFFF));
    }

    @Override
    public int vertexCount() {
        return 4;
    }

    @Override
    public void write(MutableVertexList to) {
        for (int i = 0; i < 4; i++) {
            boolean up = i >= 2, far = i == 1 || i == 2;
            to.x(i, 0);
            to.y(i, up ? 1 : 0);
            to.z(i, far ? -HALF : HALF);
            to.normalX(i, 1);
            to.normalY(i, 0);
            to.normalZ(i, 0);
            to.u(i, sprite.getU(far ? 2 * HALF : 0));
            to.v(i, sprite.getV(up ? 0 : 1));
            to.r(i, (rgb >> 16 & 255) / 255F);
            to.g(i, (rgb >> 8 & 255) / 255F);
            to.b(i, (rgb & 255) / 255F);
            to.a(i, 1);
            to.overlay(i, OverlayTexture.NO_OVERLAY);
            to.light(i, 0);
        }
    }

    @Override
    public Vector4fc boundingSphere() {
        return SPHERE;
    }
}

package com.wf.combinedassault.render.gem;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.wf.combinedassault.CombinedAssault;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.direct.GemRenderItemRenderer;
import com.wf.gemrender.direct.ItemAppearance;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.Nullable;

/** {@code models/item/<name>.glb} as an item: life size in third person, model origin in the hand. */
@OnlyIn(Dist.CLIENT)
public final class GlbItemClient {

    private GlbItemClient() {
    }

    /**
     * @param hangs    carried by a handle, model hangs along the arm; else upright on the front of the fist
     * @param middle   m, origin -> middle of the model, downward
     * @param guiScale m -> slot
     */
    public static IClientItemExtensions of(String name, boolean hangs, float middle, float guiScale) {
        return new IClientItemExtensions() {
            @Nullable
            private GemRenderItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new GemRenderItemRenderer(new Appearance(name, hangs, middle, guiScale));
                }
                return renderer;
            }
        };
    }

    private static final class Appearance implements ItemAppearance {

        private final ModelCache.Handle<GemRenderGltfModel> handle;
        private final boolean hangs;
        private final float middle, guiScale;

        Appearance(String name, boolean hangs, float middle, float guiScale) {
            this.handle = GemRenderModels.handle(CombinedAssault.modLocation("models/item/" + name + ".glb"));
            this.hangs = hangs;
            this.middle = middle;
            this.guiScale = guiScale;
        }

        @Nullable
        @Override
        public GemRenderGltfModel model(ItemStack stack, ItemDisplayContext context) {
            return handle.get();
        }

        @Override
        public void transform(ItemStack stack, ItemDisplayContext context, PoseStack pose) {
            switch (context) {
                case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> {
                    pose.mulPose(Axis.XP.rotationDegrees(90));
                    if (!hangs) {
                        pose.translate(0, 0.04f, -0.04f);
                    }
                }
                case GUI -> {
                    pose.mulPose(Axis.XP.rotationDegrees(18));
                    pose.mulPose(Axis.YP.rotationDegrees(-65));
                    pose.scale(guiScale, guiScale, guiScale);
                    pose.translate(0, middle, 0);
                }
                default -> {
                    pose.mulPose(Axis.YP.rotationDegrees(-90));
                    pose.translate(0, middle, 0);
                }
            }
        }
    }
}

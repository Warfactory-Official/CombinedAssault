package com.wf.combinedassault.props.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.props.PlainTextureItem;
import com.wf.combinedassault.render.item.SlotQuad;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import javax.annotation.Nonnull;
import com.wf.wflib.platform.nbt.Nbt;

public class PlainTextureItemRenderer extends BlockEntityWithoutLevelRenderer {

    public PlainTextureItemRenderer(BlockEntityRenderDispatcher pBlockEntityRenderDispatcher, EntityModelSet pEntityModelSet) {
        super(pBlockEntityRenderDispatcher, pEntityModelSet);
    }

    @Override
    public void renderByItem(@Nonnull ItemStack itemStack, @Nonnull ItemDisplayContext transformType, @Nonnull PoseStack poseStack, @Nonnull MultiBufferSource pBuffer, int pPackedLight, int pPackedOverlay) {
        if (itemStack.getItem() instanceof PlainTextureItem) {
            CompoundTag tag = itemStack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            ResourceLocation textureLocation = CombinedAssault.resourceLocation(Nbt.getString(tag, "textureLocation"));
            poseStack.pushPose();
            {
                poseStack.translate(0.5, 0.5, 0.5);
                VertexConsumer buffer = pBuffer.getBuffer(RenderType.entityTranslucent(textureLocation));
                SlotQuad.render(poseStack, buffer, pPackedLight, pPackedOverlay);
            }
            poseStack.popPose();
        }
    }

}

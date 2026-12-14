package com.wf.combinedassault.render.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.pack.client.ClientAssetsManager;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.joml.Matrix4f;

import javax.annotation.Nonnull;
import com.wf.wflib.platform.nbt.Nbt;

import static com.wf.combinedassault.vehicle.entity.ICustomVehicle.TAG_VEHICLE_ID;

public class VehicleSpawnItemRenderer extends BlockEntityWithoutLevelRenderer {

    public VehicleSpawnItemRenderer(BlockEntityRenderDispatcher pBlockEntityRenderDispatcher, EntityModelSet pEntityModelSet) {
        super(pBlockEntityRenderDispatcher, pEntityModelSet);
    }

    @Override
    public void renderByItem(@Nonnull ItemStack itemStack, @Nonnull ItemDisplayContext transformType, @Nonnull PoseStack poseStack, @Nonnull MultiBufferSource pBuffer, int pPackedLight, int pPackedOverlay) {
        if (itemStack.getItem() instanceof VehicleSpawnItem) {
            CompoundTag tag = itemStack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            ResourceLocation vehicleId = CombinedAssault.resourceLocation(Nbt.getString(tag, TAG_VEHICLE_ID));
            var display = ClientAssetsManager.INSTANCE.getVehicleDisplay(vehicleId).orElse(null);
            poseStack.pushPose();
            {
                poseStack.translate(0.5, 0.5, 0.5);
                if (display != null) {
                    ResourceLocation slotTexture = display.getSlotTexture();
                    if (slotTexture != null) {
                        if (transformType != ItemDisplayContext.GUI) {
                            poseStack.mulPose(Axis.YN.rotationDegrees(-45f));
                        }
                        renderExperimentalMark(transformType, vehicleId, poseStack, pBuffer, pPackedLight);
                        VertexConsumer buffer = pBuffer.getBuffer(RenderType.entityTranslucent(slotTexture));
                        SlotQuad.render(poseStack, buffer, pPackedLight, pPackedOverlay);
                        poseStack.popPose();
                        return;
                    }
                }
                VertexConsumer buffer = pBuffer.getBuffer(RenderType.entityTranslucent(MissingTextureAtlasSprite.getLocation()));
                SlotQuad.render(poseStack, buffer, pPackedLight, pPackedOverlay);
                renderExperimentalMark(transformType, vehicleId, poseStack, pBuffer, pPackedLight);
            }
            poseStack.popPose();
        }
    }

    private void renderExperimentalMark(@Nonnull ItemDisplayContext transformType, ResourceLocation vehicleId, @Nonnull PoseStack poseStack, @Nonnull MultiBufferSource pBuffer, int pPackedLight) {
        if (transformType != ItemDisplayContext.GUI) {
            return;
        }
        var vehicleData = CommonAssetsManager.vehicleDataManager().getVehicleData(vehicleId).orElse(null);
        if (vehicleData == null || !vehicleData.isExperimental()) {
            return;
        }
        Matrix4f matrix4f = poseStack.last().pose();
        VertexConsumer backgroundBuffer = pBuffer.getBuffer(RenderType.gui());
        backgroundBuffer.addVertex(matrix4f, -0.5f, 0.5f, 0.0f).setColor(64, 64, 64, 153);
        backgroundBuffer.addVertex(matrix4f, -0.5f, -0.5f, 0.0f).setColor(64, 64, 64, 153);
        backgroundBuffer.addVertex(matrix4f, 0.5f, -0.5f, 0.0f).setColor(64, 64, 64, 153);
        backgroundBuffer.addVertex(matrix4f, 0.5f, 0.5f, 0.0f).setColor(64, 64, 64, 153);
        var font = Minecraft.getInstance().font;
        Component text = Component.translatable("tips.experimental");
        poseStack.pushPose();
        {
            poseStack.translate(-0.45, 0.45f, 0);
            float scale = 0.03F;
            poseStack.scale(scale, -scale, scale);
            Matrix4f textMatrix = poseStack.last().pose();
            font.drawInBatch(text, 0, 0, 0xFFFF0000, true,
                    textMatrix, pBuffer, Font.DisplayMode.NORMAL,
                    0, pPackedLight);
        }
        poseStack.popPose();
    }

}

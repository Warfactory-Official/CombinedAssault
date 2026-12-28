package com.wf.combinedassault.weapon.ordnance;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.wf.wflib.missile.api.MissileModels;
import com.wf.wflib.missile.api.ModelledItem;
import com.wf.wflib.missile.api.client.ModModels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Map;

/** A racked WFLib round drawn as its own airframe at true size, centred on the pose, nose +Z. */
@OnlyIn(Dist.CLIENT)
public final class RackedMissiles {

    private static final double PAD = 0.3;
    private static final Map<Cut, Float> UNDERSIDES = new HashMap<>();

    private RackedMissiles() {
    }

    /** Baked airframe of a WFLib round; null otherwise. */
    @Nullable
    static ResourceLocation baked(ItemStack round) {
        return round.getItem() instanceof ModelledItem modelled && ModModels.baked(modelled.modelId())
                ? modelled.modelId() : null;
    }

    public static boolean canRender(ItemStack round) {
        return !round.isEmpty() && baked(round) != null;
    }

    /** Fit the carried mesh to the original glTF store, falling back to the default load on empty bones. */
    public static float fittedLength(ItemStack round, ItemStack standard, Vector3f store) {
        ResourceLocation id = baked(round);
        ResourceLocation reference = baked(standard);
        if (id == null || reference == null) {
            return Float.POSITIVE_INFINITY;
        }
        Vec3 stock = MissileModels.dimensions(reference);
        boolean measured = store.x > 0 && store.y > 0 && store.z > 0;
        Vec3 size = MissileModels.dimensions(id);
        double scale = Math.min((measured ? store.x : stock.x) / size.x, Math.min(
                (measured ? store.z : stock.y) / size.y, (measured ? store.y : stock.z) / size.z));
        return (float) (MissileModels.length(id) * scale);
    }

    /** Airframe centred on the pose origin, nose +Z; longer than {@code length} => scaled down to it. */
    public static boolean renderCentered(ItemStack round, float length, PoseStack poseStack, MultiBufferSource bufferSource,
                                  int packedLight) {
        ResourceLocation id = baked(round);
        if (id == null) {
            return false;
        }
        ModModels.RenderModel model = ModModels.render(id);
        Vec3 center = model.center();
        poseStack.pushPose();
        float scale = (float) Math.min(1, length / model.length());
        poseStack.scale(scale, scale, scale);
        poseStack.mulPose(Axis.XP.rotationDegrees(90));
        poseStack.translate(-center.x, -center.y, -center.z);
        Minecraft.getInstance().getItemRenderer().renderModelLists(model.baked(), round, packedLight,
                OverlayTexture.NO_OVERLAY, poseStack, bufferSource.getBuffer(Sheets.cutoutBlockSheet()));
        poseStack.popPose();
        return true;
    }

    /** Racked airframe's depth below its centre line, {@code along} toward the nose, across a pad {@link #PAD} wide each way; 0 = none there. */
    public static float underside(ItemStack round, float along) {
        ResourceLocation id = baked(round);
        return id == null ? 0 : UNDERSIDES.computeIfAbsent(new Cut(id, Math.round(along * 100)), cut -> (float) MissileModels.underside(cut.id, cut.cm / 100.0, PAD));
    }

    private record Cut(ResourceLocation id, int cm) {
    }

}

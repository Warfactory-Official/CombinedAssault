package com.wf.combinedassault.cargo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.render.gem.GemModels;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Quaternionf;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/** Stowed cargo (rest pose, authored paint) and deployed cargo parachutes; vehicle model frame. */
@OnlyIn(Dist.CLIENT)
public final class CargoRenderer {

    private static final ResourceLocation CANOPY = CombinedAssault.modLocation("models/effect/cargo_parachute.glb");
    /** Canopy rig: lines meet the load on a square this wide, blocks. */
    private static final float RIG_SPAN = 7.9f;
    /** Kg per canopy in a cluster. */
    private static final float CANOPY_LOAD = 8000f;
    private static final int MAX_CANOPIES = 6;

    private CargoRenderer() {
    }

    public static void render(AbstractVehicle vehicle, PoseStack pose, int light) {
        CompoundTag view = vehicle.cargoView();
        if (!view.isEmpty()) {
            ListTag stowed = Nbt.getList(view, "v", Tag.TAG_COMPOUND);
            for (int i = 0; i < stowed.size(); i++) {
                CompoundTag entry = Nbt.getCompound(stowed, i);
                ResourceLocation model = Ids.tryParse(Nbt.getString(entry, "m"));
                if (model == null) {
                    continue;
                }
                ListTag p = Nbt.getList(entry, "p", Tag.TAG_FLOAT);
                ListTag q = Nbt.getList(entry, "q", Tag.TAG_FLOAT);
                pose.pushPose();
                pose.translate(Nbt.getFloat(p, 0), Nbt.getFloat(p, 1), Nbt.getFloat(p, 2));
                pose.mulPose(new Quaternionf(Nbt.getFloat(q, 0), Nbt.getFloat(q, 1), Nbt.getFloat(q, 2), Nbt.getFloat(q, 3)));
                GemModels.draw(model, pose, light);
                pose.popPose();
            }
        }
        if (vehicle.parachuteDeployed()) {
            canopies(vehicle, pose, light);
        }
    }

    private static void canopies(AbstractVehicle vehicle, PoseStack pose, int light) {
        AABB box = vehicle.getBoundingBox();
        float span = (float) Math.max(box.getXsize(), box.getZsize());
        float top = (float) (box.maxY - vehicle.getY());
        int count = Mth.clamp(Mth.ceil(vehicle.physicsEngine.mass / CANOPY_LOAD), 1, MAX_CANOPIES);
        float scale = Mth.clamp(span / RIG_SPAN, 0.6f, 1.6f);
        float ring = count == 1 ? 0 : RIG_SPAN * scale * 0.55f;
        for (int i = 0; i < count; i++) {
            float angle = Mth.TWO_PI * i / count;
            pose.pushPose();
            pose.translate(0, top, 0);
            pose.mulPose(new Quaternionf().rotateY(angle));
            if (count > 1) {
                pose.mulPose(new Quaternionf().rotateX(0.35f));
            }
            pose.translate(0, 0, ring);
            pose.scale(scale, scale, scale);
            GemModels.draw(CANOPY, pose, light);
            pose.popPose();
        }
    }

}

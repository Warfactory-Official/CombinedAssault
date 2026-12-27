package com.wf.combinedassault.naval.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wf.combinedassault.render.fx.WakeFx;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Depth-only lid over the water surface in the room the local player sits in; the hull below it is drawn before. */
@EventBusSubscriber(value = Dist.CLIENT)
public final class DryCabinMask {

    /** Lid to surface, towards the eye. */
    private static final double CLEAR = 0.02;

    private DryCabinMask() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return;
        }
        LocalVehiclePlayer local = LocalVehiclePlayer.instance();
        AbstractVehicle v = local.vehicle;
        if (v == null || v.dryCabin == null || !v.isInWater()
                || local.viewType != LocalVehiclePlayer.ViewType.OPERATOR || local.periscope()) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 eye = event.getCamera().getPosition();
        Quaternionf rot = v.rotYXZ(partial);
        Vec3 pivot = v.getPosition(partial).add(v.centerOffset);
        float[] room = v.dryCabin;
        Vector3f at = rot.conjugate(new Quaternionf()).transform(eye.subtract(pivot).toVector3f());
        double x = at.x + v.centerOffset.x;
        double z = at.z + v.centerOffset.z;
        if (x < room[0] || x > room[2] || z < room[1] || z > room[3]) {
            return;
        }
        double surface = WakeFx.surface(Minecraft.getInstance().level, eye.x, eye.y, eye.z, 4);
        if (Double.isNaN(surface)) {
            return;
        }
        float y = (float) (surface - eye.y);
        y += y < 0 ? CLEAR : -CLEAR;
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(RenderType.waterMask());
        float[][] corners = {{room[0], room[1]}, {room[0], room[3]}, {room[2], room[3]}, {room[2], room[1]}};
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[side == 0 ? i : 3 - i];
                Vector3f p = rot.transform(new Vector3f(c[0] - (float) v.centerOffset.x, at.y, c[1] - (float) v.centerOffset.z));
                out.addVertex(pose.last(), (float) (pivot.x - eye.x) + p.x, y, (float) (pivot.z - eye.z) + p.z);
            }
        }
        buffers.endBatch(RenderType.waterMask());
    }
}

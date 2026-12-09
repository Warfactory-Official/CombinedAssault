package com.wf.combinedassault.camo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.camo.CamoLayer;
import com.wf.combinedassault.dynamics.structure.VehicleCubeGroup;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.render.model.VehicleRenderState;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Vehicle camo as GemRender resident meshes ({@link CamoMesh}): one submit per (bone, sheet), light per submit.
 * Re-bake triggers: layer version, new model instance after reload, biome move. Shaderpack shadow pass: same submit
 * (direct path routes it).
 */
public final class VehicleCamoRenderer {

    /** Ticks between sweeps for gone vehicles. */
    private static final int SWEEP_INTERVAL = 200;
    /** Blocks driven before foliage tint re-resolves to the new biome. */
    private static final double REBAKE_DISTANCE = 24;

    private static final PoseStack SCRATCH = new PoseStack();
    private static final Map<AbstractVehicle, Entry> CACHE = new HashMap<>();
    private static int sweepCountdown = SWEEP_INTERVAL;

    private VehicleCamoRenderer() {
    }

    private static final class Entry {
        private CamoMesh mesh;
        private VehicleModelInstance instance;
        private int bakedVersion = Integer.MIN_VALUE;
        private double bakedX;
        private double bakedZ;

        private void release() {
            if (mesh != null) {
                mesh.release();
                mesh = null;
            }
        }
    }

    /** From inside the entity render: pose stack carries the vehicle transform, model instance posed for this frame. */
    public static void enqueue(AbstractVehicle vehicle, PoseStack poseStack, MultiBufferSource bufferSource,
                               int packedLight, float partialTick) {
        CamoLayer layer = vehicle.getCamoLayer();
        VehicleModelInstance instance = VehicleRenderState.of(vehicle).hull;
        if (layer.isEmpty() || instance == null) {
            return;
        }
        Entry entry = CACHE.computeIfAbsent(vehicle, unused -> new Entry());
        if (entry.mesh == null || entry.bakedVersion != layer.version() || entry.instance != instance
                || movedBiomes(entry, vehicle)) {
            entry.release();
            entry.mesh = CamoMesh.bake(vehicle, layer);
            entry.instance = instance;
            entry.bakedVersion = layer.version();
            entry.bakedX = vehicle.getX();
            entry.bakedZ = vehicle.getZ();
        }
        for (CamoMesh.Group group : entry.mesh.groups()) {
            // PoseStack, not hand matrix math: must match how the group's own collision cubes are posed (what the
            // placement trace inverted).
            SCRATCH.pushPose();
            SCRATCH.mulPose(poseStack.last().pose());
            VehicleCubeGroup attachment = entry.mesh.attachment(group.attachment());
            if (attachment != null) {
                CamoMesh.applyAttachment(SCRATCH, attachment, partialTick);
            }
            DirectRenderer.submit(group.model(), null, 0.0f, SCRATCH.last().pose(), packedLight,
                    OverlayTexture.NO_OVERLAY, -1, DirectPass.LEVEL, VariantUv.NONE, CamoMesh.SLOTS, DrawLook.BODY);
            SCRATCH.popPose();
        }
    }

    /** Foliage tint keeps the biome it was baked in until driven far enough to look wrong. */
    private static boolean movedBiomes(Entry entry, AbstractVehicle vehicle) {
        double dx = vehicle.getX() - entry.bakedX;
        double dz = vehicle.getZ() - entry.bakedZ;
        return dx * dx + dz * dz > REBAKE_DISTANCE * REBAKE_DISTANCE;
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            sweep();
        }
    }

    /** Drops entries for vehicles that are gone; not a weak map: a GC'd entry would leak its GPU meshes. */
    private static void sweep() {
        if (--sweepCountdown > 0) {
            return;
        }
        sweepCountdown = SWEEP_INTERVAL;
        Iterator<Map.Entry<AbstractVehicle, Entry>> iterator = CACHE.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<AbstractVehicle, Entry> cached = iterator.next();
            AbstractVehicle vehicle = cached.getKey();
            if (vehicle.isRemoved() || vehicle.level() != Minecraft.getInstance().level) {
                cached.getValue().release();
                iterator.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            clear();
        }
    }

    public static void clear() {
        for (Entry entry : CACHE.values()) {
            entry.release();
        }
        CACHE.clear();
    }
}

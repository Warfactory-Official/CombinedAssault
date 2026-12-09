package com.wf.combinedassault.ballistics.addon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wf.combinedassault.ballistics.addon.*;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.camo.client.CamoMesh;
import com.wf.combinedassault.dynamics.structure.VehicleCubeGroup;
import com.wf.combinedassault.vehicle.compat.IrisCompat;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.*;

/**
 * ERA and slat: one GemRender resident mesh ({@link AddonMesh}) and one submit per installed panel; rebuilt only when
 * the panel's own state changes; light per submit. Shaderpack shadow pass: same submit (direct path routes it).
 */
public final class AddonArmorRenderer {

    private static final int SWEEP_INTERVAL = 200;

    private static final Map<AbstractVehicle, Panel[]> CACHE = new HashMap<>();
    /** This frame's vehicles: placement outlines. */
    private static final List<Pending> PENDING = new ArrayList<>();
    private static final PoseStack SCRATCH = new PoseStack();
    private static int sweepCountdown = SWEEP_INTERVAL;

    private AddonArmorRenderer() {
    }

    private static final class Panel {
        private long signature = Long.MIN_VALUE;
        @Nullable
        private GemRenderGltfModel model;

        private void release() {
            if (model != null) {
                DirectRenderer.release(model);
                model = null;
            }
        }
    }

    private record Pending(AbstractVehicle vehicle, Matrix4f pose, float partialTick) {
    }

    /** From inside the vehicle's entity render: {@code poseStack} carries the vehicle's own transform. */
    public static void enqueue(AbstractVehicle vehicle, PoseStack poseStack, MultiBufferSource bufferSource,
                               int packedLight, float partialTick) {
        AddonArmorLayer layer = vehicle.addonArmor();
        if (layer.isEmpty()) {
            return;
        }
        Panel[] panels = CACHE.get(vehicle);
        if (panels == null || panels.length != layer.mounts().size()) {
            if (panels != null) {
                for (Panel panel : panels) {
                    panel.release();
                }
            }
            panels = new Panel[layer.mounts().size()];
            for (int i = 0; i < panels.length; i++) {
                panels[i] = new Panel();
            }
            CACHE.put(vehicle, panels);
        }
        for (int i = 0; i < panels.length; i++) {
            Panel panel = panels[i];
            AddonMountState state = layer.state(i);
            long signature = signature(state);
            if (signature != panel.signature) {
                panel.signature = signature;
                panel.release();
                panel.model = state.isEmpty() ? null : AddonMesh.bake(layer.mounts().get(i), state);
            }
            if (panel.model == null) {
                continue;
            }
            SCRATCH.pushPose();
            SCRATCH.mulPose(poseStack.last().pose());
            toPanel(SCRATCH, vehicle, layer, i, partialTick);
            DirectRenderer.submit(panel.model, null, 0.0f, SCRATCH.last().pose(), packedLight,
                    OverlayTexture.NO_OVERLAY, -1, DirectPass.LEVEL, VariantUv.NONE, AddonMesh.SLOTS, DrawLook.BODY);
            SCRATCH.popPose();
        }
        if (!IrisCompat.isRenderingShadowPass()) {
            PENDING.add(new Pending(vehicle, new Matrix4f(poseStack.last().pose()), partialTick));
        }
    }

    private static long signature(AddonMountState state) {
        return (long) state.fit.ordinal() << 56 ^ state.live * 0x9E3779B97F4A7C15L ^ Arrays.hashCode(state.bars);
    }

    /** Vehicle frame -> panel frame; same composition the server poses the trace with. */
    private static void toPanel(PoseStack poseStack, AbstractVehicle vehicle, AddonArmorLayer layer, int mount,
                                float partialTick) {
        VehicleCubeGroup group = layer.group(vehicle, mount);
        if (group != null) {
            CamoMesh.applyAttachment(poseStack, group, partialTick);
        }
        AddonMount m = layer.mounts().get(mount);
        poseStack.translate(m.cx, m.cy, m.cz);
        poseStack.mulPose(m.rotation);
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            PENDING.clear();
            sweep();
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            outlines(event);
            PENDING.clear();
        }
    }

    /** With a kit or welder in hand: where it can go. The aimed point brighter. */
    private static void outlines(RenderLevelStageEvent event) {
        Player player = Minecraft.getInstance().player;
        if (player == null || PENDING.isEmpty()) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        AddonFit kit = held.getItem() instanceof AddonArmorItem item ? item.fit() : null;
        boolean welder = held.is(ComponentKind.HULL.toolTag);
        if (kit == null && !welder) {
            return;
        }
        AddonTargeting.Target aimed = AddonTargeting.underCrosshair(player);
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        PoseStack poseStack = new PoseStack();
        for (Pending pending : PENDING) {
            AbstractVehicle vehicle = pending.vehicle();
            AddonArmorLayer layer = vehicle.addonArmor();
            for (int i = 0; i < layer.mounts().size(); i++) {
                AddonMount mount = layer.mounts().get(i);
                AddonMountState state = layer.state(i);
                boolean fits = kit != null ? mount.info.kind == kit.kind
                        && (state.isEmpty() || (state.fit == kit && state.liveCells() < mount.cells()))
                        : state.fit.kind == AddonKind.SLAT && (state.bentBars() > 0 || state.intactBars() < mount.bars);
                if (!fits) {
                    continue;
                }
                boolean isAimed = aimed != null && aimed.vehicle() == vehicle && aimed.mount() == i;
                AddonFit shape = state.isEmpty() ? (kit != null ? kit : AddonFit.SLAT) : state.fit;
                poseStack.pushPose();
                poseStack.mulPose(pending.pose());
                toPanel(poseStack, vehicle, layer, i, pending.partialTick());
                AABB box = new AABB(-mount.halfWidth, -mount.halfHeight, mount.zMin(shape),
                        mount.halfWidth, mount.halfHeight, Math.max(mount.zMax(shape), mount.zMin(shape) + 0.02));
                LevelRenderer.renderLineBox(poseStack, lines, box, 1.0f, isAimed ? 1.0f : 0.85f,
                        isAimed ? 1.0f : 0.2f, isAimed ? 1.0f : 0.6f);
                poseStack.popPose();
            }
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void sweep() {
        if (--sweepCountdown > 0) {
            return;
        }
        sweepCountdown = SWEEP_INTERVAL;
        Iterator<Map.Entry<AbstractVehicle, Panel[]>> iterator = CACHE.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<AbstractVehicle, Panel[]> cached = iterator.next();
            AbstractVehicle vehicle = cached.getKey();
            if (vehicle.isRemoved() || vehicle.level() != Minecraft.getInstance().level) {
                for (Panel panel : cached.getValue()) {
                    panel.release();
                }
                iterator.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            for (Panel[] panels : CACHE.values()) {
                for (Panel panel : panels) {
                    panel.release();
                }
            }
            CACHE.clear();
            PENDING.clear();
        }
    }
}

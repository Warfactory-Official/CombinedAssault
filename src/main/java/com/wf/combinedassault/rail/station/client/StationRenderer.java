package com.wf.combinedassault.rail.station.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.rail.station.StationMachine;
import com.wf.combinedassault.render.gem.DirectMesh;
import com.wf.combinedassault.render.gem.DirectRopes;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.gltf.GltfPose;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/** {@link StationLook} where Flywheel is off: its backend stands down under a shader pack. */
public class StationRenderer<T extends BlockEntity & StationMachine> implements BlockEntityRenderer<T> {

    /** A multiblock's own blocks stay hidden at any distance. */
    private static final int VIEW = 512;

    private final Supplier<StationLook<T>> look;
    private final Map<T, StationLook<T>> looks = new WeakHashMap<>();
    private final Direct direct = new Direct();

    public StationRenderer(Supplier<StationLook<T>> look) {
        this.look = look;
    }

    @Override
    public void render(T machine, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (VisualizationManager.supportsVisualization(machine.getLevel())) {
            looks.remove(machine);
            return;
        }
        direct.pose = pose.last().pose();
        direct.origin = machine.getBlockPos();
        direct.time = machine.getLevel().getGameTime() + partial;
        looks.computeIfAbsent(machine, gone -> look.get()).draw(machine, direct, partial);
    }

    @Override
    public int getViewDistance() {
        return VIEW;
    }

    /** Whole models are culled by their own bounds. */
    @Override
    public AABB getRenderBoundingBox(T machine) {
        return AABB.INFINITE;
    }

    @Override
    public boolean shouldRenderOffScreen(T machine) {
        return true;
    }

    private static final class Direct implements Stage {

        private final GltfPose.Scratch scratch = new GltfPose.Scratch();
        private Matrix4f pose;
        private BlockPos origin;
        private double time;

        @Override
        public Vec3i origin() {
            return origin;
        }

        @Override
        public void model(GemRenderGltfModel model, GltfAnimation[] clips, float[] times, Matrix4f at, int light) {
            Matrix4f[] palette = scratch.palette(model.jointCount());
            GltfPose.evaluate(model.layout(), clips, times, palette, model.morphs(), null, scratch);
            DirectRenderer.submitPalette(model, palette, null, pose.mul(at, at), light, OverlayTexture.NO_OVERLAY, -1,
                    DirectPass.LEVEL, VariantUv.NONE, TextureSlots.NONE, DrawLook.BODY, Paint.NONE, 0, null);
        }

        @Override
        public void mesh(Model model, Matrix4f at, int light) {
            DirectMesh.submit(model, pose.mul(at, at), light, -1);
        }

        @Override
        public void rope(ResourceLocation texture, int rings, int sides, Vec3 from, Vec3 to, float sag, float throb, float radius, int light) {
            DirectRopes.rope(pose, Vec3.atLowerCornerOf(origin), from, to, sag, throb, (float) (time / 20 % 1000), radius, texture, light, light);
        }

        @Override
        public void falling(ItemFall fall) {
            fall.draw(pose, origin, time);
        }
    }
}

package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.render.model.VehicleRenderState;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.client.StationPip;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.texture.Paint;
import com.wf.gemrender.texture.VariantUv;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** Hull and mounts where no {@link VehicleGemVisual} runs: Flywheel's backend stands down under a shader pack. */
@OnlyIn(Dist.CLIENT)
public final class DirectHull {

    private static final Matrix4f POSE = new Matrix4f();
    private static final Matrix4f SIGHT = new Matrix4f();

    private DirectHull() {
    }

    /** {@code pose}: as {@link GemScreens#draw}. */
    // TODO damage per part: the direct path has one variant per model; a damaged, not destroyed vehicle looks intact.
    public static void draw(AbstractVehicle vehicle, VehicleModelInstance instance, Matrix4f pose, int light,
                            float partialTick) {
        if (VisualizationManager.supportsVisualization(vehicle.level())
                || !(instance instanceof GemRenderModelInstance gem)) {
            return;
        }
        GemRenderGltfModel gltf = ((GemRenderVehicleModel) gem.model()).gltf();
        GemRenderModelInstance.Snapshot snapshot = gem.snapshot();
        if (gltf == null || snapshot == null) {
            return;
        }
        submit(gltf, snapshot.palette(), snapshot.morphBlock(), pose, light, vehicle);
        VehicleRenderState state = VehicleRenderState.of(vehicle);
        state.cargo.draw(vehicle, gltf, snapshot.palette(), snapshot.jointCount(), pose, light);
        if (state.mounts == null) {
            state.mounts = VehicleMount.read(vehicle);
        }
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        BlockPos origin = BlockPos.containing(camera);
        for (VehicleMount mount : state.mounts) {
            GemRenderGltfModel model = mount.handle.get();
            int slot = gltf.layout().nodeTable().slotOfName(mount.bone);
            if (model == null || slot < 0 || slot >= snapshot.jointCount() || mount.part.isDetached()
                    || !mount.mount.carriedBy(mount.part)) {
                continue;
            }
            if (mount.bound != model) {
                mount.bind(model);
            }
            mount.track(vehicle.clipTracks());
            POSE.set(pose).mul(snapshot.palette()[slot]);
            submit(model, mount.still() ? mount.rest : mount.posed(model, partialTick), null, POSE, light, vehicle);
            StationPip.mount(mount.part, model, SIGHT.translation((float) (camera.x - origin.getX()),
                    (float) (camera.y - origin.getY()), (float) (camera.z - origin.getZ())).mul(POSE), origin);
        }
    }

    private static void submit(GemRenderGltfModel model, Matrix4f[] palette, @Nullable float[] morphs, Matrix4f pose,
                               int light, AbstractVehicle vehicle) {
        VariantUv variant = vehicle.isDestroyed() && model.variantCount() > 1
                ? DamageSkin.destroyed(model, vehicle) : VariantUv.NONE;
        DirectRenderer.submitPalette(model, palette, morphs, pose, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF,
                DirectPass.LEVEL, variant, TextureSlots.NONE, DrawLook.BODY, Paint.NONE, 0, null);
    }
}

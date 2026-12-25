package com.wf.combinedassault.rail.station.client;

import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Draws one frame of a station; what is not drawn again is gone. Matrices are world axes off {@link #origin}. */
public interface Stage {

    Vec3i origin();

    /** Clips at their times, s, layered in order. */
    void model(GemRenderGltfModel model, GltfAnimation[] clips, float[] times, Matrix4f at, int light);

    /** One mesh in the block atlas. */
    void mesh(Model model, Matrix4f at, int light);

    /** World ends. {@code throb}: swing, blocks. */
    void rope(ResourceLocation texture, int rings, int sides, Vec3 from, Vec3 to, float sag, float throb, float radius, int light);

    void falling(ItemFall fall);
}

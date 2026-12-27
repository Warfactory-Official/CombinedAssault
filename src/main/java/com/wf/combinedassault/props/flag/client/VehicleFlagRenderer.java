package com.wf.combinedassault.props.flag.client;

import com.wf.combinedassault.props.flag.FlagUnit;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.render.model.VehicleRenderState;
import com.wf.gemrender.direct.DirectPass;
import com.wf.wflib.flag.api.client.FlagRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Render thread only: scratch is shared. */
public final class VehicleFlagRenderer {
    private static final Matrix4f POSE = new Matrix4f();
    private static final Quaternionf TURN = new Quaternionf();
    private static final Vector3f AT = new Vector3f();

    private VehicleFlagRenderer() {
    }

    /** @param vehiclePose vehicle model frame -> camera */
    public static void draw(FlagUnit flag, Matrix4f vehiclePose, int packedLight, float partialTick) {
        VehicleModelInstance hull = VehicleRenderState.of(flag.getVehicle()).hull;
        int bone = hull == null ? -1 : hull.boneIndex(flag.baseBoneName);
        if (bone < 0) {
            return;
        }
        // Hit-node frame = rigid part of the bone's transform; the bone's scale is in the hit mesh's vertices.
        Matrix4f node = hull.globalTransform(bone);
        POSE.set(vehiclePose).translate(node.getTranslation(AT)).rotate(node.getNormalizedRotation(TURN))
                .translate((float) flag.offsetFromBone.x, (float) flag.offsetFromBone.y, (float) flag.offsetFromBone.z)
                .rotate(flag.facing);
        int light = flag.getVehicle().isDestroyed()
                ? LightTexture.pack((int) (LightTexture.block(packedLight) / 1.5f), (int) (LightTexture.sky(packedLight) / 1.5f))
                : packedLight;
        if (flag.painted) {
            FlagRenderer.painted(POSE, flag.choice.image(), flag.factionFlag, flag.roomWidth, flag.roomHeight, light);
        } else if (flag.hanging) {
            FlagRenderer.banner(POSE, flag.choice, flag.factionFlag, flag.banner, light, partialTick);
        } else {
            FlagRenderer.cloth(POSE, flag.choice, flag.factionFlag, flag.cloth, light, partialTick, DirectPass.LEVEL);
        }
    }
}

package com.wf.combinedassault.props.flag.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.props.flag.ClothMotion;
import com.wf.combinedassault.props.flag.FlagChoice;
import com.wf.combinedassault.props.flag.FlagUnit;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.render.model.VehicleRenderState;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.StaticMesh;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.texture.VariantUv;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Render thread only: scratch is shared. */
public final class FlagRenderer {
    private static final ResourceLocation MODEL = CombinedAssault.modLocation("models/effect/flag.glb");
    /** flag.glb: node 0 pole, 1 cloth mesh, 2.. columns. */
    private static final int FIRST_COLUMN = 2;
    private static final GemRenderGltfModel QUAD = quad();
    private static final Matrix4f POSE = new Matrix4f();
    private static final Quaternionf TURN = new Quaternionf();
    private static final Vector3f AT = new Vector3f();
    private static final float[] STATE = new float[(FIRST_COLUMN + ClothMotion.COLUMNS) * NodeTable.TRS_STRIDE];

    static {
        for (int i = 0; i < FIRST_COLUMN; i++) {
            STATE[i * NodeTable.TRS_STRIDE + NodeTable.ROTATION + 3] = 1;
            for (int k = 0; k < 3; k++) {
                STATE[i * NodeTable.TRS_STRIDE + NodeTable.SCALE + k] = 1;
            }
        }
    }

    private FlagRenderer() {
    }

    private static GemRenderGltfModel quad() {
        StaticMesh.Builder b = StaticMesh.builder("painted_flag").section("flag", StaticMesh.Alpha.CUTOUT, false);
        return b.quad(b.vertex(-0.5f, -0.5f, 0, 0, 1, 0, 0, 1, -1), b.vertex(0.5f, -0.5f, 0, 1, 1, 0, 0, 1, -1),
                b.vertex(0.5f, 0.5f, 0, 1, 0, 0, 0, 1, -1), b.vertex(-0.5f, 0.5f, 0, 0, 0, 0, 0, 1, -1)).build();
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
            TextureSlots picture = TextureSlots.all(FlagImages.texture(flag.choice.image(), flag.factionFlag));
            float aspect = FlagImages.aspect(flag.choice.image(), flag.factionFlag);
            float width = Math.min(flag.roomWidth, flag.roomHeight * aspect);
            // Depth buffer steps grow with distance squared.
            POSE.translate(0, 0, POSE.getTranslation(AT).lengthSquared() * 2.5e-6f).scale(width, width / aspect, 1);
            DirectRenderer.submit(QUAD, null, 0, POSE, light, OverlayTexture.NO_OVERLAY, -1, DirectPass.LEVEL,
                    VariantUv.NONE, picture, DrawLook.BODY);
            return;
        }
        if (flag.hanging) {
            banner(flag, light, partialTick);
            return;
        }
        cloth(POSE, flag.choice, flag.factionFlag, flag.cloth, light, partialTick, DirectPass.LEVEL);
    }

    private static void banner(FlagUnit flag, int light, float partialTick) {
        GemRenderGltfModel model = GemRenderModels.get(MODEL);
        if (model == null) {
            return;
        }
        float height = flag.choice.size().height;
        poleScale(0, 0);
        flag.banner.write(partialTick, height * FlagImages.aspect(flag.choice.image(), flag.factionFlag), height, STATE,
                FIRST_COLUMN, NodeTable.TRS_STRIDE);
        DirectRenderer.submitState(model, STATE, POSE, light, OverlayTexture.NO_OVERLAY, -1, DirectPass.LEVEL,
                VariantUv.NONE, TextureSlots.all(FlagImages.texture(flag.choice.image(), flag.factionFlag)), DrawLook.BODY);
    }

    private static void poleScale(float thickness, float length) {
        STATE[NodeTable.SCALE] = thickness;
        STATE[NodeTable.SCALE + 1] = length;
        STATE[NodeTable.SCALE + 2] = thickness;
    }

    /** @param pose foot of the pole, +Y up it */
    static void cloth(Matrix4f pose, FlagChoice choice, String factionFlag, ClothMotion cloth, int light, float partialTick,
                      DirectPass pass) {
        GemRenderGltfModel model = GemRenderModels.get(MODEL);
        if (model == null) {
            return;
        }
        float height = choice.size().height;
        poleScale(height, ClothMotion.POLE * height);
        cloth.write(partialTick, height * FlagImages.aspect(choice.image(), factionFlag), height, STATE, FIRST_COLUMN, NodeTable.TRS_STRIDE);
        DirectRenderer.submitState(model, STATE, pose, light, OverlayTexture.NO_OVERLAY, -1, pass,
                VariantUv.NONE, TextureSlots.all(FlagImages.texture(choice.image(), factionFlag)), DrawLook.BODY);
    }
}

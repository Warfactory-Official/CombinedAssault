package com.wf.combinedassault.camo.client;

import com.mojang.blaze3d.vertex.*;
import com.wf.combinedassault.camo.CamoLayer;
import com.wf.combinedassault.camo.CamoPiece;
import com.wf.combinedassault.dynamics.structure.VehicleCubeGroup;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.StaticMesh;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.*;

/**
 * Layer baked to one {@link StaticMesh} per (bone, sheet) pair; resident on the GPU until {@link #release}.
 * Rebuilt only on paint, not per frame.
 * Baked in bone-local space: bone's global transform applied at draw time, so a rotating turret invalidates nothing.
 * Bone = structure group, not display group. Collision skeleton (server-posed) and display skeleton
 * (client-animated) don't share bone names; camo is traced against collision cubes, so it draws in the
 * structure group's frame.
 */
@OnlyIn(Dist.CLIENT)
public final class CamoMesh {

    /**
     * +Z push, as fraction of piece size. 0 deliberately: ray tracer's normal isn't reliably outward,
     * so centred (not offset) straddles the skin whichever way the normal faces.
     */
    private static final float SURFACE_BIAS = 0f;
    /** Block models are baked with a fixed seed: camo must not shimmer between rebuilds. */
    private static final long MODEL_SEED = 42L;

    /** Block atlas sheet. */
    static final TextureSlots SLOTS = TextureSlots.all(TextureAtlas.LOCATION_BLOCKS);
    private static final String SLOT = "blocks";

    private static final Direction[] FACES_AND_GENERAL = new Direction[]{
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null
    };

    /**
     * One draw: everything on {@code attachment} on one sheet.
     *
     * @param attachment index into the mesh's own attachment list, or -1 for the vehicle's root frame
     */
    public record Group(int attachment, GemRenderGltfModel model) {
    }

    private final List<Group> groups;
    private final List<VehicleCubeGroup> attachments;

    private CamoMesh(List<Group> groups, List<VehicleCubeGroup> attachments) {
        this.groups = groups;
        this.attachments = attachments;
    }

    public List<Group> groups() {
        return groups;
    }

    /** Frees the GPU meshes. Render thread. */
    public void release() {
        for (Group group : groups) {
            DirectRenderer.release(group.model());
        }
    }

    /** The structure group a draw group hangs off, or null for the vehicle's own frame. */
    public VehicleCubeGroup attachment(int index) {
        return index < 0 ? null : attachments.get(index);
    }

    public boolean isEmpty() {
        return groups.isEmpty();
    }

    /** Resolve a layer into draw groups. Render thread only; it reads the block model bakery. */
    public static CamoMesh bake(AbstractVehicle vehicle, CamoLayer layer) {
        Map<Long, Builder> builders = new LinkedHashMap<>();
        Map<String, VehicleCubeGroup> hullGroups = groupsByName(vehicle);
        List<VehicleCubeGroup> attachments = new ArrayList<>();
        Map<String, Integer> attachmentIds = new HashMap<>();
        Minecraft minecraft = Minecraft.getInstance();
        BlockRenderDispatcher blockRenderer = minecraft.getBlockRenderer();
        BlockColors blockColors = minecraft.getBlockColors();
        RandomSource random = RandomSource.create();
        BlockPos pos = vehicle.blockPosition();

        for (CamoPiece piece : layer.pieces()) {
            String boneName = layer.bone(piece.bone());
            int attachment = -1;
            if (!boneName.isEmpty()) {
                VehicleCubeGroup group = hullGroups.get(boneName);
                // Dropped, not reattached: falling back to root would silently move a whole model's camo to hull origin.
                if (group == null) {
                    continue;
                }
                Integer existing = attachmentIds.get(boneName);
                if (existing == null) {
                    existing = attachments.size();
                    attachments.add(group);
                    attachmentIds.put(boneName, existing);
                }
                attachment = existing;
            }
            BlockState state = layer.material(piece.material());
            if (state.isAir()) {
                continue;
            }
            Matrix4f transform = transformOf(piece);
            Matrix3f normalMatrix = transform.normal(new Matrix3f());
            switch (piece.kind()) {
                case CUBE -> bakeCube(builders, blockRenderer, blockColors, random, vehicle, pos,
                        state, attachment, transform, normalMatrix);
                case PLATE -> bakePlate(builders, blockRenderer, blockColors, random, vehicle, pos,
                        state, attachment, transform, normalMatrix);
            }
        }

        List<Group> groups = new ArrayList<>(builders.size());
        for (Builder builder : builders.values()) {
            Group group = builder.build();
            if (group != null) {
                groups.add(group);
            }
        }
        return new CamoMesh(groups, attachments);
    }

    /** Built per bake, not held on the vehicle: only used here, and bake is already rare (unchanged layer isn't re-resolved). */
    private static Map<String, VehicleCubeGroup> groupsByName(AbstractVehicle vehicle) {
        Map<String, VehicleCubeGroup> byName = new HashMap<>();
        for (VehicleCubeOBB cube : VectorUtil.hullCubes(vehicle)) {
            for (VehicleCubeGroup group = cube.group; group != null; group = group.parent) {
                if (!group.name.isEmpty()) {
                    byName.putIfAbsent(group.name, group);
                }
            }
        }
        return byName;
    }

    /** Move a pose stack into a structure group's frame, the way the group's own cubes are posed. */
    public static void applyAttachment(PoseStack poseStack, VehicleCubeGroup group, float partialTick) {
        VehicleCubeGroup.GlobalTransform transform = group.globalTransform(partialTick);
        poseStack.translate(transform.offset().x, transform.offset().y, transform.offset().z);
        poseStack.mulPose(transform.rotation());
    }

    /**
     * Piece placement in bone space. Rotation order matches {@link com.wf.combinedassault.props.part.DecorationUnit}:
     * Y, X, Z, yaw negated. Piece and decoration at the same hit land identically.
     */
    private static Matrix4f transformOf(CamoPiece piece) {
        return new Matrix4f()
                .translate(piece.x(), piece.y(), piece.z())
                .rotateYXZ((float) Math.toRadians(-piece.yaw()),
                        (float) Math.toRadians(piece.pitch()),
                        (float) Math.toRadians(piece.roll()))
                .scale(piece.scale());
    }

    private static void bakeCube(Map<Long, Builder> builders, BlockRenderDispatcher blockRenderer,
                                 BlockColors blockColors, RandomSource random, AbstractVehicle vehicle,
                                 BlockPos pos, BlockState state, int attachment,
                                 Matrix4f transform, Matrix3f normalMatrix) {
        BakedModel model = blockRenderer.getBlockModel(state);
        // Block models live in [0,1]^3, origin at a corner; centre on the piece.
        Matrix4f local = new Matrix4f(transform).translate(-0.5f, -0.5f, -0.5f + SURFACE_BIAS);
        random.setSeed(MODEL_SEED);
        for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
            Builder builder = builderFor(builders, attachment, sheetFor(chunkType));
            for (Direction face : FACES_AND_GENERAL) {
                random.setSeed(MODEL_SEED);
                for (BakedQuad quad : model.getQuads(state, face, random, ModelData.EMPTY, chunkType)) {
                    int tint = quad.isTinted()
                            ? blockColors.getColor(state, vehicle.level(), pos, quad.getTintIndex())
                            : -1;
                    builder.quad(quad, local, normalMatrix, tint);
                }
            }
        }
    }

    private static void bakePlate(Map<Long, Builder> builders, BlockRenderDispatcher blockRenderer,
                                  BlockColors blockColors, RandomSource random, AbstractVehicle vehicle,
                                  BlockPos pos, BlockState state, int attachment,
                                  Matrix4f transform, Matrix3f normalMatrix) {
        BakedModel model = blockRenderer.getBlockModel(state);
        random.setSeed(MODEL_SEED);
        TextureAtlasSprite sprite = model.getParticleIcon(ModelData.EMPTY);
        // Plate = one square of the block's texture; belongs on the block's own sheet.
        StaticMesh.Alpha sheet = StaticMesh.Alpha.CUTOUT;
        for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
            sheet = sheetFor(chunkType);
            break;
        }
        int tint = blockColors.getColor(state, vehicle.level(), pos, 0);
        builderFor(builders, attachment, sheet)
                .plate(sprite, new Matrix4f(transform).translate(0, 0, SURFACE_BIAS), normalMatrix, tint);
    }

    /**
     * No-cull deliberately: a rotated block scrap's winding-based "rear face" isn't the camera-facing one.
     * Solid and cutout share one sheet; alpha-testing opaque costs nothing here.
     */
    private static StaticMesh.Alpha sheetFor(RenderType chunkType) {
        if (chunkType == RenderType.translucent() || chunkType == RenderType.tripwire()) {
            return StaticMesh.Alpha.BLENDED;
        }
        return StaticMesh.Alpha.CUTOUT;
    }

    private static Builder builderFor(Map<Long, Builder> builders, int attachment, StaticMesh.Alpha sheet) {
        long key = ((long) (attachment + 1) << 32) | sheet.ordinal();
        return builders.computeIfAbsent(key, ignored -> new Builder(attachment, sheet));
    }

    private static final class Builder {

        private final int attachment;
        private final StaticMesh.Builder mesh = StaticMesh.builder("camo");
        private boolean empty = true;

        private Builder(int attachment, StaticMesh.Alpha sheet) {
            this.attachment = attachment;
            mesh.section(SLOT, sheet, true);
        }

        void quad(BakedQuad quad, Matrix4f transform, Matrix3f normalMatrix, int tint) {
            int[] data = quad.getVertices();
            int stride = data.length / 4;
            Vector3f faceNormal = new Vector3f(quad.getDirection().getStepX(),
                    quad.getDirection().getStepY(), quad.getDirection().getStepZ());
            normalMatrix.transform(faceNormal).normalize();
            Vector3f scratch = new Vector3f();
            int first = -1;
            for (int v = 0; v < 4; v++) {
                int base = v * stride;
                scratch.set(Float.intBitsToFloat(data[base]),
                        Float.intBitsToFloat(data[base + 1]),
                        Float.intBitsToFloat(data[base + 2]));
                transform.transformPosition(scratch);
                int index = vertex(scratch, Float.intBitsToFloat(data[base + 4]),
                        Float.intBitsToFloat(data[base + 5]), faceNormal, modulate(data[base + 3], tint));
                first = v == 0 ? index : first;
            }
            mesh.quad(first, first + 1, first + 2, first + 3);
        }

        void plate(TextureAtlasSprite sprite, Matrix4f transform, Matrix3f normalMatrix, int tint) {
            if (sprite == null) {
                return;
            }
            // No-cull sheet: a second winding would double-draw the same pixels.
            Vector3f front = normalMatrix.transform(new Vector3f(0, 0, 1)).normalize();
            emitQuad(transform, front, modulate(-1, tint), sprite, false);
        }

        private void emitQuad(Matrix4f transform, Vector3f normal, int argb,
                              TextureAtlasSprite sprite, boolean flip) {
            float u0 = sprite.getU0();
            float u1 = sprite.getU1();
            float v0 = sprite.getV0();
            float v1 = sprite.getV1();
            float[] xs = flip ? new float[]{0.5f, 0.5f, -0.5f, -0.5f} : new float[]{-0.5f, -0.5f, 0.5f, 0.5f};
            float[] ys = {-0.5f, 0.5f, 0.5f, -0.5f};
            float[] us = flip ? new float[]{u1, u1, u0, u0} : new float[]{u0, u0, u1, u1};
            float[] vs = {v1, v0, v0, v1};
            Vector3f scratch = new Vector3f();
            int first = -1;
            for (int i = 0; i < 4; i++) {
                scratch.set(xs[i], ys[i], 0);
                transform.transformPosition(scratch);
                int index = vertex(scratch, us[i], vs[i], normal, argb);
                first = i == 0 ? index : first;
            }
            mesh.quad(first, first + 1, first + 2, first + 3);
        }

        private int vertex(Vector3f position, float u, float v, Vector3f normalVector, int argb) {
            empty = false;
            return mesh.vertex(position.x, position.y, position.z, u, v, normalVector.x, normalVector.y,
                    normalVector.z, argb);
        }

        /** The BLOCK format stores colour as four little-endian bytes, so the low byte is red. */
        private static int modulate(int bakedAbgr, int tintRgb) {
            int r = bakedAbgr & 0xFF;
            int g = (bakedAbgr >> 8) & 0xFF;
            int b = (bakedAbgr >> 16) & 0xFF;
            int a = (bakedAbgr >> 24) & 0xFF;
            if (tintRgb != -1) {
                r = r * ((tintRgb >> 16) & 0xFF) / 255;
                g = g * ((tintRgb >> 8) & 0xFF) / 255;
                b = b * (tintRgb & 0xFF) / 255;
            }
            return FastColor.ARGB32.color(a, r, g, b);
        }

        Group build() {
            return empty ? null : new Group(attachment, mesh.build());
        }
    }
}

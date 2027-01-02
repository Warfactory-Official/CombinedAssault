package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.tow.client.TowCable;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.StaticMesh;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.rope.RopeCurve;
import com.wf.gemrender.texture.VariantUv;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Cables, hose, held rope and {@link VehicleLines} of a vehicle where Flywheel is off ({@link DirectHull}). */
@OnlyIn(Dist.CLIENT)
public final class DirectRopes {

    private static final int SIDES = 4;
    private static final int MAX_PIECES = 48;
    /** One texture repeat per piece. */
    private static final float PIECE = 0.5F;
    /** Closes the joints of a bent rope. */
    private static final float OVERLAP = 1.02F;
    public static final float THROB_RATE = 9, THROB_WAVES = 3;

    private static final Vector3f DOWN = new Vector3f(0, -1, 0);
    private static GemRenderGltfModel piece;
    private static final Matrix4f POSE = new Matrix4f();
    private static final Vector3f A = new Vector3f();
    private static final Vector3f B = new Vector3f();
    private static final Vector3f SIDE = new Vector3f();
    private static final Vector3f UP = new Vector3f();
    private static final Vector3f ACROSS = new Vector3f();

    private DirectRopes() {
    }

    /** {@code pose}: world axes at the vehicle's drawn position. */
    public static void draw(AbstractVehicle vehicle, Matrix4f pose, float partialTick) {
        if (VisualizationManager.supportsVisualization(vehicle.level())) {
            return;
        }
        Vec3[] cable = TowCable.ends(vehicle, partialTick);
        for (int i = 0; cable != null && i < cable.length / 2; i++) {
            Vec3 from = cable[i * 2], to = cable[i * 2 + 1];
            rope(vehicle, pose, partialTick, from, to,
                    TowCable.sag(from, to, TowCableVisual.length(vehicle, cable, i)), TowCable.RADIUS, TowCable.TEXTURE);
        }
        Vec3[] hose = HoseVisual.ends(vehicle, partialTick);
        if (hose != null) {
            rope(vehicle, pose, partialTick, hose[0], hose[1],
                    TowCable.sag(hose[0], hose[1], hose[0].distanceTo(hose[1]) * HoseVisual.SLACK), HoseVisual.RADIUS, HoseVisual.TEXTURE);
        }
        Vec3[] held = HeldRopeVisual.ends(vehicle, partialTick);
        if (held != null) {
            rope(vehicle, pose, partialTick, held[0], held[1],
                    TowCable.sag(held[0], held[1], held[0].distanceTo(held[1]) * HeldRopeVisual.SLACK), HeldRopeVisual.RADIUS, HeldRopeVisual.TEXTURE);
        }
        for (VehicleLines.Line line : VehicleLines.of(vehicle, partialTick)) {
            rope(pose, vehicle.getPosition(partialTick), line.from(), line.to(), line.bow(), line.sag(), 0, 0, line.radius(), line.texture(),
                    LevelRenderer.getLightColor(vehicle.level(), BlockPos.containing(line.from())),
                    LevelRenderer.getLightColor(vehicle.level(), BlockPos.containing(line.to())));
        }
    }

    private static void rope(AbstractVehicle vehicle, Matrix4f pose, float partialTick, Vec3 from, Vec3 to, float sag,
                             float radius, ResourceLocation texture) {
        // Between the ends: a slack rope's middle can hang inside a block.
        rope(pose, vehicle.getPosition(partialTick), from, to, sag, radius, texture,
                LevelRenderer.getLightColor(vehicle.level(), BlockPos.containing(from)),
                LevelRenderer.getLightColor(vehicle.level(), BlockPos.containing(to)));
    }

    private static void rope(Matrix4f pose, Vec3 origin, Vec3 from, Vec3 to, float sag, float radius, ResourceLocation texture,
                             int near, int far) {
        rope(pose, origin, from, to, sag, 0, 0, radius, texture, near, far);
    }

    /** {@code pose}: world axes at {@code origin}; {@code throb}: swing, blocks, at {@code time}, s; packed light at each end. */
    public static void rope(Matrix4f pose, Vec3 origin, Vec3 from, Vec3 to, float sag, float throb, float time, float radius,
                            ResourceLocation texture, int near, int far) {
        rope(pose, origin, from, to, DOWN, sag, throb, time, radius, texture, near, far);
    }

    private static void rope(Matrix4f pose, Vec3 origin, Vec3 from, Vec3 to, Vector3f bow, float sag, float throb, float time,
                             float radius, ResourceLocation texture, int near, int far) {
        if (piece == null) {
            piece = bake();
        }
        Vector3f a = from.subtract(origin).toVector3f(), b = to.subtract(origin).toVector3f();
        int pieces = Mth.clamp(Mth.ceil(from.distanceTo(to) / PIECE), 1, MAX_PIECES);
        RopeCurve.point(A, a.x, a.y, a.z, b.x, b.y, b.z, bow.x, bow.y, bow.z, sag, 0);
        for (int i = 1; i <= pieces; i++) {
            RopeCurve.point(B, a.x, a.y, a.z, b.x, b.y, b.z, bow.x, bow.y, bow.z, sag, (float) i / pieces);
            if (throb > 0) {
                float t = (float) i / pieces, phase = THROB_RATE * time + THROB_WAVES * Mth.TWO_PI * t, swing = throb * Mth.sin(Mth.PI * t);
                B.add(ACROSS.set(b).sub(a).cross(0, 1, 0).normalize(swing * Mth.sin(phase))).add(0, swing * Mth.cos(phase * 0.7F), 0);
            }
            Vector3f along = B.sub(A, new Vector3f());
            float length = along.length();
            if (length > 1e-4F) {
                along.div(length);
                along.cross(Math.abs(along.y) > 0.999F ? 1 : 0, Math.abs(along.y) > 0.999F ? 0 : 1, 0, SIDE).normalize();
                SIDE.cross(along, UP);
                float l = length * OVERLAP;
                POSE.set(pose).mul(new Matrix4f(
                        SIDE.x * radius, SIDE.y * radius, SIDE.z * radius, 0,
                        UP.x * radius, UP.y * radius, UP.z * radius, 0,
                        -along.x * l, -along.y * l, -along.z * l, 0,
                        B.x, B.y, B.z, 1));
                float t = (i - 0.5F) / pieces;
                int light = LightTexture.pack(Math.round(Mth.lerp(t, LightTexture.block(near), LightTexture.block(far))),
                        Math.round(Mth.lerp(t, LightTexture.sky(near), LightTexture.sky(far))));
                DirectRenderer.submit(piece, null, 0, POSE, light,
                        OverlayTexture.NO_OVERLAY, -1, DirectPass.LEVEL, VariantUv.NONE, slot -> texture, DrawLook.BODY);
            }
            A.set(B);
        }
    }

    /** Unit tube along +Z, both sides drawn. */
    private static GemRenderGltfModel bake() {
        StaticMesh.Builder mesh = StaticMesh.builder("rope_piece");
        mesh.section("rope", StaticMesh.Alpha.CUTOUT, true);
        for (int i = 0; i < SIDES; i++) {
            float p = Mth.TWO_PI * i / SIDES, q = Mth.TWO_PI * (i + 1) / SIDES, m = (p + q) / 2;
            float px = Mth.cos(p), py = Mth.sin(p), qx = Mth.cos(q), qy = Mth.sin(q), nx = Mth.cos(m), ny = Mth.sin(m);
            float u0 = (float) i / SIDES, u1 = (float) (i + 1) / SIDES;
            int first = mesh.vertex(px, py, 0, u0, 0, nx, ny, 0, -1);
            mesh.vertex(qx, qy, 0, u1, 0, nx, ny, 0, -1);
            mesh.vertex(qx, qy, 1, u1, 1, nx, ny, 0, -1);
            mesh.vertex(px, py, 1, u0, 1, nx, ny, 0, -1);
            mesh.quad(first, first + 1, first + 2, first + 3);
        }
        return mesh.build();
    }
}

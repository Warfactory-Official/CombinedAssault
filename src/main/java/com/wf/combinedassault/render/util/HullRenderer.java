package com.wf.combinedassault.render.util;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.hit.HitMesh;
import com.wf.combinedassault.ballistics.hit.HitModel;
import com.wf.combinedassault.ballistics.hit.TriangleBvh;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.armor.api.hull.HullProfile;
import com.wf.wflib.armor.api.hull.HullResolver;
import com.wf.wflib.physics.api.ConvexHull;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * Convex hull wireframe, the way {@link OBBRenderer} draws a box.
 * Load-time checks can't see a hull facing the wrong way or mirrored; this can.
 * Drawn in the pose collision code would use, not a reconstruction of it.
 */
@OnlyIn(Dist.CLIENT)
public final class HullRenderer {

    /** Told-apart palette, not a decorative one: running gear warm, weapons cool, fuel/ammo brightest (crew-killers). */
    private static final Map<ComponentKind, float[]> COLOURS = new EnumMap<>(ComponentKind.class);

    static {
        COLOURS.put(ComponentKind.TRACK, new float[]{1.00F, 0.55F, 0.10F});
        COLOURS.put(ComponentKind.WHEEL, new float[]{1.00F, 0.72F, 0.32F});
        COLOURS.put(ComponentKind.ENGINE, new float[]{1.00F, 0.25F, 0.15F});
        COLOURS.put(ComponentKind.TURRET, new float[]{0.20F, 0.80F, 1.00F});
        COLOURS.put(ComponentKind.BARREL, new float[]{0.35F, 0.50F, 1.00F});
        COLOURS.put(ComponentKind.FUEL, new float[]{1.00F, 0.90F, 0.20F});
        COLOURS.put(ComponentKind.AMMO, new float[]{1.00F, 0.25F, 0.80F});
        COLOURS.put(ComponentKind.OPTICS, new float[]{0.50F, 1.00F, 0.60F});
        COLOURS.put(ComponentKind.SENSOR, new float[]{0.95F, 1.00F, 0.40F});
        COLOURS.put(ComponentKind.ELECTRICAL, new float[]{0.40F, 0.95F, 1.00F});
        COLOURS.put(ComponentKind.CREW, new float[]{1.00F, 0.78F, 0.78F});
        COLOURS.put(ComponentKind.ROTOR, new float[]{0.70F, 0.50F, 1.00F});
        COLOURS.put(ComponentKind.TAIL_ROTOR, new float[]{0.90F, 0.55F, 1.00F});
        COLOURS.put(ComponentKind.WING, new float[]{0.30F, 0.90F, 0.80F});
        COLOURS.put(ComponentKind.GENERIC, new float[]{0.65F, 0.90F, 0.65F});
    }

    /** No kind => plain structure colour. */
    private static final float[] UNTAGGED = {0.20F, 1.00F, 0.20F};

    /** Collision pieces; hit geometry draws in system colours. */
    private static final float[] COLLISION = {0.95F, 0.95F, 0.95F};

    /** Non-colliding piece draws half-lit: reads as a ghost. */
    private static final float SEE_THROUGH = 0.45F;

    private HullRenderer() {}

    public static float[] colourOf(@Nullable ComponentKind kind) {
        float[] colour = kind == null ? null : COLOURS.get(kind);
        return colour == null ? UNTAGGED : colour;
    }

    /** Parts always turret-colour, whatever the node's own kind. */
    private static final float[] PART = {0.20F, 0.80F, 1.00F};
    /** Faint: duplicates the model the player already sees. */
    private static final float SURFACE = 0.35F;
    private static final int DISC_SIDES = 24;
    /** LOS armour from the camera, log scale: blue at {@link #RAMP_LO} mm -> red at {@link #RAMP_HI}; 0 mm grey. */
    public static final float RAMP_LO = 5, RAMP_HI = 1000;
    private static final float[] NO_ARMOR = {0.5F, 0.5F, 0.5F};
    private static final float ARMOR_ALPHA = 0.8F;

    public static float[] armorColour(float mm) {
        if (mm <= 0) {
            return NO_ARMOR;
        }
        float t = Mth.clamp((float) (Math.log(mm / RAMP_LO) / Math.log(RAMP_HI / RAMP_LO)), 0, 1);
        int rgb = Mth.hsvToRgb((1 - t) * 2 / 3F, 1, 1);
        return new float[]{(rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F};
    }

    private static final Map<String, float[]> PLATE_COLOURS = new HashMap<>();

    /** Stable per id: golden-angle hue steps off the id's hash; unbound faces keep the LOS ramp. */
    public static float[] plateColour(String plate) {
        return PLATE_COLOURS.computeIfAbsent(plate, id -> {
            int rgb = Mth.hsvToRgb((float) (((id.hashCode() * 0.61803398875) % 1 + 1) % 1), 0.75F, 1);
            return new float[]{(rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F};
        });
    }

    /**
     * Hit geometry at its current pose: surface triangles faint (part / system colour), {@code hit_*} modules solid,
     * rotor discs as rings. {@code poseStack} at the entity.
     */
    public static void renderHits(AbstractVehicle vehicle, PoseStack poseStack, VertexConsumer buffer) {
        VehicleHits hits = vehicle.hits();
        if (hits == null) {
            return;
        }
        Matrix4f pose = new Matrix4f();
        HullProfile profile = vehicle.armorProfile;
        boolean armored = profile != null && profile.isDefined();
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        for (int i = 0; i < hits.model().nodes().size(); i++) {
            HitModel.Node node = hits.model().nodes().get(i);
            if (!hits.live(i)) {
                continue;
            }
            float[] colour = node.part() != null && !node.mesh().module() ? PART : colourOf(node.kind());
            float alpha = node.mesh().module() ? 1.0F : SURFACE;
            hits.pose(i, vehicle.position(), pose);
            poseStack.pushPose();
            poseStack.last().pose().mul(pose);
            PoseStack.Pose last = poseStack.last();
            TriangleBvh mesh = node.mesh().mesh();
            if (mesh != null) {
                float[] t = mesh.triangles();
                for (int k = 0; k < t.length; k += 9) {
                    if (armored && !node.mesh().module()) {
                        String plate = hits.model().mesh().plateId(mesh.plate(k / 9));
                        colour = plate != null ? plateColour(plate)
                                : armorColour(armor(vehicle, profile, i, mesh, k / 9, pose, eye));
                        alpha = ARMOR_ALPHA;
                    }
                    line(last, buffer, t, k / 3, k / 3 + 1, colour[0], colour[1], colour[2], alpha);
                    line(last, buffer, t, k / 3 + 1, k / 3 + 2, colour[0], colour[1], colour[2], alpha);
                    line(last, buffer, t, k / 3 + 2, k / 3, colour[0], colour[1], colour[2], alpha);
                }
            }
            HitMesh.Disc disc = node.mesh().disc();
            if (disc != null) {
                float[] ring = new float[(DISC_SIDES * 2) * 3];
                int u = (disc.axis() + 1) % 3;
                int w = (disc.axis() + 2) % 3;
                for (int k = 0; k < DISC_SIDES; k++) {
                    double angle = 2 * Math.PI * k / DISC_SIDES;
                    for (int level = 0; level < 2; level++) {
                        int at = (level * DISC_SIDES + k) * 3;
                        ring[at + disc.axis()] = level == 0 ? disc.lo() : disc.hi();
                        ring[at + u] = (float) (disc.radius() * Math.cos(angle));
                        ring[at + w] = (float) (disc.radius() * Math.sin(angle));
                    }
                }
                for (int k = 0; k < DISC_SIDES; k++) {
                    int next = (k + 1) % DISC_SIDES;
                    line(last, buffer, ring, k, next, colour[0], colour[1], colour[2], 1.0F);
                    line(last, buffer, ring, DISC_SIDES + k, DISC_SIDES + next, colour[0], colour[1], colour[2], 1.0F);
                    if (k % (DISC_SIDES / 4) == 0) {
                        line(last, buffer, ring, k, DISC_SIDES + k, colour[0], colour[1], colour[2], 1.0F);
                    }
                }
            }
            poseStack.popPose();
        }
    }

    private static final float[] LIGHT = {0.35F, 0.80F, 0.48F};

    /**
     * Armour hit surfaces as shaded plate-coloured triangles (quad buffer, last vertex doubled): reads where
     * {@link #renderHits} wire turns to a blob at small scale. Modules are skipped; unbound faces grey.
     */
    public static void renderHitsSolid(AbstractVehicle vehicle, PoseStack poseStack, VertexConsumer buffer, float alpha) {
        VehicleHits hits = vehicle.hits();
        if (hits == null) {
            return;
        }
        Matrix4f pose = new Matrix4f();
        for (int i = 0; i < hits.model().nodes().size(); i++) {
            HitModel.Node node = hits.model().nodes().get(i);
            TriangleBvh mesh = node.mesh().mesh();
            if (!hits.live(i) || node.mesh().module() || mesh == null) {
                continue;
            }
            hits.pose(i, vehicle.position(), pose);
            Matrix4f m = new Matrix4f(poseStack.last().pose()).mul(pose);
            float[] t = mesh.triangles();
            float[] n = new float[3];
            Vector3f normal = new Vector3f();
            for (int k = 0; k < t.length; k += 9) {
                String plate = hits.model().mesh().plateId(mesh.plate(k / 9));
                float[] c = plate != null ? plateColour(plate) : NO_ARMOR;
                mesh.normal(k / 9, n);
                pose.transformDirection(normal.set(n[0], n[1], n[2])).normalize();
                float shade = 0.5F + 0.5F * Math.abs(normal.x * LIGHT[0] + normal.y * LIGHT[1] + normal.z * LIGHT[2]);
                for (int v = 0; v < 4; v++) {
                    int at = k + Math.min(v, 2) * 3;
                    buffer.addVertex(m, t[at], t[at + 1], t[at + 2]).setColor(c[0] * shade, c[1] * shade, c[2] * shade, alpha);
                }
            }
        }
    }

    /** {@link ArmorResolver#plate} KE LOS mm of triangle {@code t}, shot from {@code eye} to its centre. */
    private static float armor(AbstractVehicle vehicle, HullProfile profile, int node, TriangleBvh mesh, int t,
                               Matrix4f pose, Vec3 eye) {
        float[] tri = mesh.triangles();
        int i = t * 9;
        Vector3f point = pose.transformPosition(new Vector3f((tri[i] + tri[i + 3] + tri[i + 6]) / 3,
                (tri[i + 1] + tri[i + 4] + tri[i + 7]) / 3, (tri[i + 2] + tri[i + 5] + tri[i + 8]) / 3));
        float[] n = new float[3];
        mesh.normal(t, n);
        Vector3f normal = pose.transformDirection(new Vector3f(n[0], n[1], n[2])).normalize();
        Vec3 world = vehicle.position().add(point.x, point.y, point.z);
        HullResolver.Plate plate = HullResolver.plate(vehicle, profile, node, world, normal, null,
                world.subtract(eye).normalize(), false);
        return plate == null ? 0 : plate.effective();
    }

    public static void render(Vec3 viewOrigin, VehicleCubeOBB cube, PoseStack poseStack,
                              VertexConsumer buffer) {
        render(viewOrigin, cube, true, poseStack, buffer);
    }

    /**
     * As above; collides=false draws see-through (shot/bound still apply, collision doesn't).
     * Covers two causes that look the same in a pack: tag not solid, or dropped (inside hull's own shape).
     */
    public static void render(Vec3 viewOrigin, VehicleCubeOBB cube, boolean collides,
                              PoseStack poseStack, VertexConsumer buffer) {
        render(viewOrigin, cube, poseStack, buffer, COLLISION[0], COLLISION[1], COLLISION[2],
                cube.tag().solid() && collides ? 1.0F : SEE_THROUGH);
    }

    /** No-op if the cube has no hull. */
    public static void render(Vec3 viewOrigin, VehicleCubeOBB cube, PoseStack poseStack,
                              VertexConsumer buffer, float red, float green, float blue, float alpha) {
        ConvexHull hull = cube.hull();
        if (hull == null) {
            return;
        }
        Vector3f centre = cube.obb().center();
        render(hull, centre.x - (float) viewOrigin.x, centre.y - (float) viewOrigin.y,
                centre.z - (float) viewOrigin.z, cube.obb().rotation(),
                poseStack, buffer, red, green, blue, alpha);
    }

    /**
     * Each hull edge is walked twice (once per adjoining face, opposite directions);
     * keeping only the ascending half draws every edge exactly once, no dedup set needed.
     */
    public static void render(ConvexHull hull, float x, float y, float z, Quaternionf rotation,
                              PoseStack poseStack, VertexConsumer buffer,
                              float red, float green, float blue, float alpha) {
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.mulPose(rotation);
        PoseStack.Pose pose = poseStack.last();

        float[] points = hull.points();
        int[] vertices = hull.faceVertices();
        for (int face = 0; face < hull.faceCount(); face++) {
            int from = hull.faceStart(face);
            int to = hull.faceEnd(face);
            for (int i = from; i < to; i++) {
                int a = vertices[i];
                int b = vertices[i + 1 == to ? from : i + 1];
                if (a >= b) {
                    continue;
                }
                line(pose, buffer, points, a, b, red, green, blue, alpha);
            }
        }
        poseStack.popPose();
    }

    private static void line(PoseStack.Pose pose, VertexConsumer buffer, float[] points, int a, int b,
                             float red, float green, float blue, float alpha) {
        float ax = points[a * 3], ay = points[a * 3 + 1], az = points[a * 3 + 2];
        float bx = points[b * 3], by = points[b * 3 + 1], bz = points[b * 3 + 2];
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1.0e-6f) {
            return;
        }
        dx /= length;
        dy /= length;
        dz /= length;
        buffer.addVertex(pose, ax, ay, az).setColor(red, green, blue, alpha).setNormal(pose, dx, dy, dz);
        buffer.addVertex(pose, bx, by, bz).setColor(red, green, blue, alpha).setNormal(pose, dx, dy, dz);
    }

}

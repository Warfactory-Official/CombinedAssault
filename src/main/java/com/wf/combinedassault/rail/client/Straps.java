package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.client.TowCable;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.StaticMesh;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.texture.VariantUv;
import com.wf.wflib.physics.api.DeckFrame;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector2d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Webbing over vehicles strapped to a rail car: taut across the hull from one deck edge to the other. */
public final class Straps {

    private static final int WEBBING = 0xFFE8A524;
    private static final int STEEL = 0xFF5A5F63;
    private static final float WIDTH = 0.05F;
    /** Off the paint. */
    private static final double CLEAR = 0.025;
    private static final int RAYS = 48;
    /** Metres of vehicle per strap. */
    private static final double SPACING = 2.6;
    /** Share of the vehicle's length between the outer straps. */
    private static final double SPREAD = 0.6;
    private static final Map<RailCar, Lashing> LASHED = new HashMap<>();
    private static final Matrix4f POSE = new Matrix4f();

    private Straps() {
    }

    private record Lashing(CompoundTag of, GemRenderGltfModel model) {
    }

    public static void tick(RailCar car) {
        CompoundTag tag = car.straps();
        Lashing old = LASHED.get(car);
        if (old != null && old.of.equals(tag)) {
            return;
        }
        if (old != null) {
            DirectRenderer.release(LASHED.remove(car).model);
        }
        List<List<Vector3f>> belts = new ArrayList<>();
        for (Tag each : Nbt.getList(tag, "straps", Tag.TAG_COMPOUND)) {
            CompoundTag strap = (CompoundTag) each;
            if (!(car.level().getEntity(Nbt.getInt(strap, "vehicle")) instanceof AbstractVehicle vehicle) || vehicle.hits() == null) {
                return;
            }
            Vec3 at = new Vec3(Nbt.getDouble(strap, "x"), Nbt.getDouble(strap, "y"), Nbt.getDouble(strap, "z"));
            Quaternionf turn = DeckFrame.fromEulerYXZ(Nbt.getFloat(strap, "yaw"), Nbt.getFloat(strap, "pitch"), Nbt.getFloat(strap, "roll"), new Quaternionf());
            belts.addAll(over(vehicle, at, turn, car.getMainCubeOBB().obb().extents().x));
        }
        if (!belts.isEmpty()) {
            LASHED.put(car, new Lashing(tag.copy(), bake(belts)));
        }
    }

    /** Car frame. */
    private static List<List<Vector3f>> over(AbstractVehicle vehicle, Vec3 at, Quaternionf turn, double edge) {
        var box = vehicle.getMainCubeOBB().obb();
        Vector3f forward = turn.transform(new Vector3f(0, 0, 1));
        double half = Math.abs(forward.z) * box.extents().z + Math.abs(forward.x) * box.extents().x;
        Vec3 middle = toVehicle(vehicle, new Vec3(box.center().x, box.center().y, box.center().z));
        Vector3f centre = turn.transform(middle.toVector3f());
        double from = at.z + centre.z - half * SPREAD;
        int count = Math.max(2, (int) Math.round(2 * half / SPACING));
        List<List<Vector3f>> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            double z = from + 2 * half * SPREAD * i / (count - 1);
            List<Vector2d> points = new ArrayList<>();
            for (int ray = 0; ray <= RAYS; ray++) {
                double angle = Math.PI * ray / RAYS;
                double x = Math.cos(angle) * 8;
                double y = Math.sin(angle) * 8;
                Vec3 outside = toWorld(vehicle, at, turn, new Vec3(at.x + x, at.y + 0.4 + y, z));
                Vec3 inside = toWorld(vehicle, at, turn, new Vec3(at.x, at.y + 0.4, z));
                VehicleHits.Hit hit = vehicle.hits().surface(outside, inside);
                if (hit != null) {
                    double left = 1 - hit.fraction();
                    points.add(new Vector2d(at.x + x * left + Math.cos(angle) * CLEAR, at.y + 0.4 + y * left + Math.sin(angle) * CLEAR));
                }
            }
            if (points.isEmpty()) {
                continue;
            }
            points.add(new Vector2d(-edge, at.y));
            points.add(new Vector2d(edge, at.y));
            List<Vector3f> belt = new ArrayList<>();
            for (Vector2d p : taut(points)) {
                belt.add(new Vector3f((float) p.x, (float) p.y, (float) z));
            }
            out.add(belt);
        }
        return out;
    }

    private static Vec3 toVehicle(AbstractVehicle vehicle, Vec3 world) {
        return vehicle.relativeRotDirection(world.subtract(vehicle.position().add(vehicle.centerOffset)), true).add(vehicle.centerOffset);
    }

    /** By the pose on the car, not the car's: the two tick apart. */
    private static Vec3 toWorld(AbstractVehicle vehicle, Vec3 at, Quaternionf turn, Vec3 onCar) {
        return TowLinks.worldPoint(vehicle, new Vec3(turn.transformInverse(onCar.subtract(at).toVector3f())));
    }

    /** Upper convex hull, left to right. */
    private static List<Vector2d> taut(List<Vector2d> points) {
        points.sort(Comparator.<Vector2d>comparingDouble(p -> p.x).thenComparingDouble(p -> p.y));
        List<Vector2d> hull = new ArrayList<>();
        for (Vector2d p : points) {
            while (hull.size() > 1) {
                Vector2d a = hull.get(hull.size() - 2);
                Vector2d b = hull.getLast();
                if ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x) < 0) {
                    break;
                }
                hull.removeLast();
            }
            hull.add(p);
        }
        return hull;
    }

    private static GemRenderGltfModel bake(List<List<Vector3f>> belts) {
        StaticMesh.Builder mesh = StaticMesh.builder("straps");
        mesh.section("webbing", StaticMesh.Alpha.OPAQUE, false);
        for (List<Vector3f> belt : belts) {
            for (int i = 0; i + 1 < belt.size(); i++) {
                piece(mesh, WEBBING, belt.get(i), belt.get(i + 1), WIDTH, 0.008F);
            }
        }
        mesh.section("steel", StaticMesh.Alpha.OPAQUE, false);
        for (List<Vector3f> belt : belts) {
            for (boolean first : new boolean[] {true, false}) {
                Vector3f end = first ? belt.getFirst() : belt.getLast();
                Vector3f along = new Vector3f(first ? belt.get(1) : belt.get(belt.size() - 2)).sub(end);
                float length = along.length();
                along.normalize();
                piece(mesh, STEEL, end, new Vector3f(end).fma(Math.min(0.12F, length), along), 0.03F, 0.02F);
                if (first && length > 0.5F) {
                    piece(mesh, STEEL, new Vector3f(end).fma(0.28F, along), new Vector3f(end).fma(0.46F, along), 0.065F, 0.035F);
                }
            }
        }
        return mesh.build();
    }

    /** Bar across the car, {@code half} wide along it. */
    private static void piece(StaticMesh.Builder mesh, int argb, Vector3f a, Vector3f b, float half, float thick) {
        Vector3f along = new Vector3f(b).sub(a);
        float length = along.length();
        if (length < 1e-4F) {
            return;
        }
        along.div(length);
        Vector3f side = new Vector3f(0, 0, 1);
        Vector3f up = new Vector3f(side).cross(along);
        Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            p[i] = new Vector3f((i & 1) == 0 ? a : b).fma((i & 2) == 0 ? -half : half, side).fma((i & 4) == 0 ? -thick : thick, up);
        }
        Vector3f down = new Vector3f(up).negate();
        Vector3f back = new Vector3f(side).negate();
        TrackMesh.quad(mesh, argb, up, length, 2 * half, p[4], p[5], p[7], p[6]);
        TrackMesh.quad(mesh, argb, down, length, 2 * half, p[0], p[1], p[3], p[2]);
        TrackMesh.quad(mesh, argb, side, length, 2 * thick, p[2], p[3], p[7], p[6]);
        TrackMesh.quad(mesh, argb, back, length, 2 * thick, p[0], p[1], p[5], p[4]);
    }

    static void draw(Vec3 camera, Frustum frustum, Matrix4fc view) {
        LASHED.entrySet().removeIf(each -> {
            if (each.getKey().isRemoved()) {
                DirectRenderer.release(each.getValue().model);
            }
            return each.getKey().isRemoved();
        });
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(false);
        LASHED.forEach((car, lashing) -> {
            if (car.level() != minecraft.level || !frustum.isVisible(car.getBoundingBoxForCulling().inflate(3))) {
                return;
            }
            Vec3 origin = TowCable.point(car, Vec3.ZERO, partialTick);
            POSE.set(view).translate((float) (origin.x - camera.x), (float) (origin.y - camera.y), (float) (origin.z - camera.z))
                    .rotate(car.rotYXZ(partialTick));
            DirectRenderer.submit(lashing.model, null, 0, POSE, LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(origin.add(0, 2, 0))),
                    OverlayTexture.NO_OVERLAY, -1, DirectPass.LEVEL, VariantUv.NONE, TrackMesh.SLOTS, DrawLook.BODY);
        });
    }

    public static void clear() {
        LASHED.values().forEach(each -> DirectRenderer.release(each.model));
        LASHED.clear();
    }
}

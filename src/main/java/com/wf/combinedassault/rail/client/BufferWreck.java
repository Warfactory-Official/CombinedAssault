package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.client.TrackMesh.Frame;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.render.Vanilla;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Parts of a buffer stop a train ran down, thrown ahead of it. Blocks, ticks. */
final class BufferWreck {

    private static final int LIFE = 400, SHRINK = 20;
    private static final double GRAVITY = 0.045, DRAG = 0.99;
    private static final double BOUNCE = 0.35, GRIP = 0.8, SOFTEST = 0.12;
    private static final float LIES_DOWN = 0.25F;
    /** Never rests on end: a side this many times further out than the nearest. */
    private static final double ON_END = 2.5;
    /** Off the cars' way even at the slowest ramming. */
    private static final double KICK = 0.25;
    private static final double STILL = 0.01;
    private static final int RECHECK = 10;
    /** Slowest car that can have broken it, and how far its front may be from the end of the track: it is drawn late. */
    private static final double RAMMING = 0.1, NEAR = 10;
    /** Ticks it stands on until the car, as drawn, is there. */
    private static final int LATEST = 10;
    private static final double LONGEST = 32;
    /** Ticks made up for at once: the server sets the clock. */
    private static final int CATCH_UP = 5;

    private static final List<Piece> PIECES = new ArrayList<>();
    private static List<TrackMesh> meshes = List.of();
    private static ClientLevel level;
    private static long time;

    private BufferWreck() {
    }

    /** The buffer stop at {@code end} is about to go; nothing flies when no car ran into it. */
    static void gone(ClientLevel in, Pose end) {
        Vec3 at = new Vec3(end.x(), end.y(), end.z());
        TrackSample s = new TrackSample();
        s.heading = end.heading();
        s.grade = end.grade();
        Frame f = new Frame(s, new TrackSample());
        Vec3 along = vec(f.along);
        double speed = 0, gap = 0;
        for (RailCar car : in.getEntitiesOfClass(RailCar.class, new AABB(at, at).inflate(LONGEST))) {
            double left = car.position().distanceTo(at) - car.length() / 2;
            double toward = new Vec3(car.getX() - car.xo, 0, car.getZ() - car.zo).dot(along);
            if (Math.abs(left) < NEAR && toward > speed) {
                speed = toward;
                gap = left;
            }
        }
        if (speed < RAMMING) {
            return;
        }
        if (level != in) {
            clear();
            level = in;
        }
        if (PIECES.isEmpty()) {
            time = in.getGameTime();
        }
        if (meshes.isEmpty()) {
            meshes = BufferMesh.PARTS.stream().map(BufferMesh::loose).toList();
        }
        Quaternionf turned = new Quaternionf().setFromNormalized(new Matrix3f(f.along, f.up, f.right));
        int wait = (int) Math.clamp(gap / speed - 1, 0, LATEST);
        for (int i = 0; i < meshes.size(); i++) {
            PIECES.add(new Piece(meshes.get(i), BufferMesh.PARTS.get(i), at, along, f, turned, speed, wait, in.random));
        }
    }

    private static void clear() {
        PIECES.clear();
        meshes.forEach(mesh -> DirectRenderer.release(mesh.model));
        meshes = List.of();
        level = null;
    }

    static void draw(Vec3 camera, Frustum frustum, Matrix4fc view) {
        if (PIECES.isEmpty()) {
            return;
        }
        if (Minecraft.getInstance().level != level) {
            clear();
            return;
        }
        long now = level.getGameTime();
        for (long i = Math.max(time, now - CATCH_UP); i < now; i++) {
            PIECES.removeIf(piece -> !piece.tick());
        }
        time = now;
        if (PIECES.isEmpty()) {
            clear();
            return;
        }
        float partial = Vanilla.partialTick();
        for (Piece piece : PIECES) {
            piece.draw(camera, frustum, view, partial);
        }
    }

    private static Vec3 vec(Vector3f v) {
        return new Vec3(v.x, v.y, v.z);
    }

    private static final class Piece {

        private final TrackMesh mesh;
        private final Vector3f half;
        private final double thin;
        private final Quaternionf turned, turnedBefore;
        private final Vector3f spin;
        private Vec3 at, before, velocity;
        private int age, wait;
        private boolean lies;

        Piece(TrackMesh mesh, BufferMesh.Part part, Vec3 end, Vec3 along, Frame f, Quaternionf turned, double speed, int wait, RandomSource random) {
            this.wait = wait;
            this.mesh = mesh;
            half = part.half();
            thin = Math.min(half.x, Math.min(half.y, half.z));
            Vector3f middle = part.middle();
            at = before = end.add(vec(f.point(middle.x, middle.z, middle.y)));
            this.turned = new Quaternionf(turned);
            turnedBefore = new Quaternionf(turned);
            // what stands higher is hit squarely
            double share = 0.85 + 0.3 * Math.min(1, middle.y) + 0.3 * random.nextDouble();
            velocity = along.scale(KICK + speed * share)
                    .add(vec(f.right).scale(0.15 * speed * middle.z + (KICK + 0.2 * speed) * (random.nextDouble() - 0.5)))
                    .add(0, 0.2 + speed * (0.1 + 0.2 * random.nextDouble()), 0);
            spin = new Vector3f(f.right).mul(-0.15F - 0.35F * random.nextFloat())
                    .add((random.nextFloat() - 0.5F) * 0.3F, (random.nextFloat() - 0.5F) * 0.4F, (random.nextFloat() - 0.5F) * 0.3F);
        }

        boolean tick() {
            before = at;
            turnedBefore.set(turned);
            if (wait > 0) {
                wait--;
                return true;
            }
            if (++age >= LIFE) {
                return false;
            }
            if (lies) {
                lies = age % RECHECK != 0 || move(new Vec3(0, -0.1, 0)).y > -0.09;
                return true;
            }
            turn(spin);
            velocity = velocity.scale(DRAG).add(0, -GRAVITY, 0);
            Vec3 moved = move(velocity);
            at = at.add(moved);
            boolean ground = velocity.y < 0 && moved.y > velocity.y + 1e-6;
            double x = Math.abs(moved.x - velocity.x) > 1e-6 ? -velocity.x * BOUNCE : velocity.x;
            double z = Math.abs(moved.z - velocity.z) > 1e-6 ? -velocity.z * BOUNCE : velocity.z;
            double y = Math.abs(moved.y - velocity.y) > 1e-6 ? -velocity.y > SOFTEST ? -velocity.y * BOUNCE : 0 : velocity.y;
            velocity = ground ? new Vec3(x * GRIP, y, z * GRIP) : new Vec3(x, y, z);
            if (ground) {
                spin.mul(0.6F);
                if (y == 0) {
                    lies = lieDown() && velocity.horizontalDistance() < STILL;
                }
            }
            return true;
        }

        /** Toward the nearest side it can lie on, long sides first; true once there. */
        private boolean lieDown() {
            Vector3f best = null;
            float most = 0;
            for (int axis = 0; axis < 3; axis++) {
                if (half.get(axis) > ON_END * thin) {
                    continue;
                }
                Vector3f way = turned.transform(new Vector3f(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0));
                float score = Math.abs(way.y) / (float) Math.sqrt(half.get(axis));
                if (score > most) {
                    most = score;
                    best = way;
                }
            }
            Quaternionf rest = new Quaternionf().rotationTo(best, new Vector3f(0, Math.signum(best.y), 0));
            boolean flat = Math.abs(best.y) > 0.9995F;
            turn(flat ? rest : new Quaternionf().slerp(rest, LIES_DOWN));
            return flat;
        }

        private void turn(Vector3f by) {
            float angle = by.length();
            if (angle > 1e-4F) {
                turn(new Quaternionf().rotationAxis(angle, by.x / angle, by.y / angle, by.z / angle));
            }
        }

        /** Off the ground by as much as it now reaches further down. */
        private void turn(Quaternionf by) {
            double was = reach();
            turned.premul(by).normalize();
            double more = reach() - was;
            if (more < 0 ? velocity.y == 0 : !level.noCollision(box())) {
                at = at.add(0, more, 0);
            }
        }

        private double reach() {
            Matrix3f m = turned.get(new Matrix3f());
            return Math.abs(m.m01) * half.x + Math.abs(m.m11) * half.y + Math.abs(m.m21) * half.z;
        }

        private AABB box() {
            double reach = reach();
            return new AABB(at.x - thin, at.y - reach, at.z - thin, at.x + thin, at.y + reach, at.z + thin);
        }

        private Vec3 move(Vec3 by) {
            return Entity.collideBoundingBox(null, by, box(), level, List.of());
        }

        void draw(Vec3 camera, Frustum frustum, Matrix4fc view, float partial) {
            Vec3 now = before.lerp(at, partial);
            if (!frustum.isVisible(new AABB(now, now).inflate(half.length()))) {
                return;
            }
            Matrix4f pose = new Matrix4f(view).translate((float) (now.x - camera.x), (float) (now.y - camera.y), (float) (now.z - camera.z))
                    .rotate(new Quaternionf(turnedBefore).slerp(turned, partial)).scale(Math.min(1, (LIFE - age - partial) / SHRINK));
            TrackRenderer.submit(mesh, pose, TrackRenderer.light(now.x, now.y, now.z), -1, DrawLook.BODY);
        }
    }
}

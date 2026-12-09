package com.wf.combinedassault.render.gem;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.aircraft.FixedWingVehicle;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.render.model.VehicleModelInstance;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.combinedassault.render.gem.shard.ShardCloud;
import com.wf.gemrender.texture.Paint;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.AxisAngle4f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * Airframe destroyed in view (seen alive, then {@code isDestroyed}) => the hull model is replaced by a
 * {@link ShardCloud}: 1..3-triangle rigid shards, client-simulated against block collisions, drawn with the vehicle's
 * paint and charred variant. A wreck first seen already destroyed keeps its hull.
 */
@OnlyIn(Dist.CLIENT)
public final class VehicleShards {

    /** Shards per airframe; triangles past {@code BUDGET * MAX_TRIANGLES} are dropped. */
    private static final int BUDGET = 1400;
    /** Chunk-tier shards: whole mesh cells. */
    private static final int CHUNKS = 40;
    /** Chunk physics: heavy, slow, barely bouncing. */
    private static final float CHUNK_KICK = 0.45f;
    private static final float CHUNK_SPIN = 0.12f;
    private static final float CHUNK_BOUNCE = 0.12f;
    private static final float CHUNK_FRICTION = 0.5f;
    private static final float CHUNK_DROP = 0.5f;
    private static final float CHUNK_DROP_MAX = 1.2f;
    /** Burning chunks smoke this long (ticks); thrown fragments only while young. */
    private static final int CHUNK_SMOKE_TICKS = 600;
    private static final int FRAGMENT_SMOKE_TICKS = 30;
    private static final int FRAGMENT_SMOKE_EVERY = 7;
    private static final float GRAVITY = 0.05f;
    private static final float DRAG = 0.985f;
    private static final float BOUNCE = 0.35f;
    private static final float GROUND_FRICTION = 0.6f;
    private static final float REST_SPEED = 0.03f;
    private static final int MAX_CATCH_UP = 3;
    /** Blast kick, blocks/tick: scatter speed range about the model centre. */
    private static final float KICK_MIN = 0.1f;
    private static final float KICK_SPREAD = 0.55f;
    private static final float KICK_LIFT = 0.15f;
    private static final float SPIN_MAX = 0.45f;
    private static final int DAMAGED_VARIANT = 2;
    /** Chunk impact speed (blocks/tick) that bursts it into its pieces. */
    private static final float BREAK_SPEED = 0.35f;
    private static final float PIECE_KICK_MIN = 0.08f;
    private static final float PIECE_KICK_SPREAD = 0.15f;
    private static final float PIECE_LIFT = 0.1f;
    /** Alive-velocity smoothing: weight of the newest tick. */
    private static final float TRACK = 0.7f;

    private static final Map<AbstractVehicle, State> STATES = new WeakHashMap<>();

    private VehicleShards() {
    }

    private static final class State {
        boolean alive;
        boolean failed;
        ShardCloud cloud;
        Vec3 anchor;
        Quaternionf base = new Quaternionf();
        int tick = Integer.MIN_VALUE;
        float[] px, py, pz, ox, oy, oz, vx, vy, vz;
        Quaternionf[] rot, rotO;
        Vector3f[] spin;
        boolean[] asleep;
        boolean[] big;
        boolean[] hidden;
        float[] drop;
        int[][] children;
        int age;
        /** Airframe motion while alive, per tick: what the shards inherit at the break. */
        Vec3 velocity = Vec3.ZERO;
        final Vector3f omega = new Vector3f();
        final Quaternionf lastRot = new Quaternionf();
        boolean haveRot;
        int trackTick = Integer.MIN_VALUE;
    }

    /** Hull is drawn by the cloud: {@link VehicleGemVisual} draws nothing. */
    public static boolean hides(AbstractVehicle vehicle) {
        synchronized (STATES) {
            State state = STATES.get(vehicle);
            return state != null && state.cloud != null;
        }
    }

    /** Clouds of removed vehicles: GPU meshes freed. */
    private static void sweep() {
        synchronized (STATES) {
            STATES.entrySet().removeIf(entry -> {
                if (!entry.getKey().isRemoved()) {
                    return false;
                }
                if (entry.getValue().cloud != null) {
                    entry.getValue().cloud.release();
                }
                return true;
            });
        }
    }

    private static boolean eligible(AbstractVehicle vehicle) {
        return vehicle instanceof FixedWingVehicle || vehicle instanceof RotaryWingVehicle;
    }

    /** Entity renderer, {@code poseStack} at the entity origin, before the vehicle rotation. */
    public static void render(AbstractVehicle vehicle, VehicleModelInstance active, PoseStack poseStack, int light,
                              float partialTick) {
        sweep();
        if (!eligible(vehicle)) {
            return;
        }
        State state;
        synchronized (STATES) {
            state = STATES.computeIfAbsent(vehicle, v -> new State());
        }
        if (!vehicle.isDestroyed()) {
            state.alive = true;
            track(state, vehicle);
            return;
        }
        if (state.cloud == null) {
            if (!state.alive || state.failed || !(active instanceof GemRenderModelInstance gem)) {
                return;
            }
            state.failed = true;
            build(state, vehicle, gem);
            if (state.cloud == null) {
                return;
            }
        }
        step(state, vehicle);
        GemRenderGltfModel gltf = ((GemRenderVehicleModel) ((GemRenderModelInstance) active).model()).gltf();
        Paint paint = VehiclePaints.forVehicle(vehicle, gltf);
        Vec3 origin = vehicle.getPosition(partialTick);
        float ax = (float) (state.anchor.x - origin.x), ay = (float) (state.anchor.y - origin.y),
                az = (float) (state.anchor.z - origin.z);
        Quaternionf turn = new Quaternionf();
        state.cloud.draw((shard, out) -> {
            float t = partialTick;
            if (state.hidden[shard]) {
                out.scaling(1.0e-6f);
                return;
            }
            out.translation(ax + Mth.lerp(t, state.ox[shard], state.px[shard]),
                    ay + Mth.lerp(t, state.oy[shard], state.py[shard]),
                    az + Mth.lerp(t, state.oz[shard], state.pz[shard]));
            state.rotO[shard].slerp(state.rot[shard], t, turn);
            out.rotate(turn).rotate(state.base);
        }, new Matrix4f(poseStack.last().pose()), light, 0xFFFFFFFF,
                gltf.variant(Math.min(DAMAGED_VARIANT, gltf.variantCount() - 1)), paint);
    }

    /** Position and orientation change per tick while alive: linear velocity and angular velocity (world, rad/tick). */
    private static void track(State state, AbstractVehicle vehicle) {
        if (vehicle.tickCount == state.trackTick) {
            return;
        }
        state.trackTick = vehicle.tickCount;
        Vec3 now = new Vec3(vehicle.getX() - vehicle.xo, vehicle.getY() - vehicle.yo, vehicle.getZ() - vehicle.zo);
        state.velocity = state.velocity.scale(1 - TRACK).add(now.scale(TRACK));
        Quaternionf rotation = new Quaternionf(vehicle.rotYXZ());
        if (state.haveRot) {
            Quaternionf delta = new Quaternionf(rotation).mul(new Quaternionf(state.lastRot).invert());
            if (delta.w < 0) {
                delta.set(-delta.x, -delta.y, -delta.z, -delta.w);
            }
            AxisAngle4f axis = new AxisAngle4f(delta);
            Vector3f omega = new Vector3f(axis.x, axis.y, axis.z).mul(axis.angle);
            if (Float.isFinite(omega.x) && Float.isFinite(omega.y) && Float.isFinite(omega.z)) {
                state.omega.mul(1 - TRACK).add(omega.mul(TRACK));
            }
        }
        state.lastRot.set(rotation);
        state.haveRot = true;
    }

    private static void build(State state, AbstractVehicle vehicle, GemRenderModelInstance gem) {
        GemRenderModelInstance.Snapshot snapshot = gem.snapshot();
        GemRenderGltfModel gltf = ((GemRenderVehicleModel) gem.model()).gltf();
        if (snapshot == null || gltf == null) {
            return;
        }
        long seed = vehicle.getId() * 0x9E3779B97F4A7C15L;
        ShardCloud cloud = ShardCloud.of(gltf, snapshot.palette(), RestPalettes.of(gltf), BUDGET, CHUNKS, seed);
        if (cloud == null) {
            return;
        }
        state.base.set(vehicle.rotYXZ());
        Vec3 centre = vehicle.centerOffset;
        state.anchor = vehicle.position();
        int n = cloud.size();
        state.px = new float[n];
        state.py = new float[n];
        state.pz = new float[n];
        state.ox = new float[n];
        state.oy = new float[n];
        state.oz = new float[n];
        state.vx = new float[n];
        state.vy = new float[n];
        state.vz = new float[n];
        state.rot = new Quaternionf[n];
        state.rotO = new Quaternionf[n];
        state.spin = new Vector3f[n];
        state.asleep = new boolean[n];
        state.big = new boolean[n];
        state.hidden = new boolean[n];
        int[] parents = new int[n];
        state.drop = new float[n];
        Random random = new Random(seed);
        Vec3 motion = state.velocity;
        Vector3f spinning = new Vector3f();
        Vector3f local = new Vector3f();
        Vector3f out = new Vector3f();
        for (int i = 0; i < n; i++) {
            Vector3f c = cloud.centre(i);
            local.set(c.x - (float) centre.x, c.y - (float) centre.y, c.z - (float) centre.z);
            state.base.transform(local, out);
            state.px[i] = state.ox[i] = out.x + (float) centre.x;
            state.py[i] = state.oy[i] = out.y + (float) centre.y;
            state.pz[i] = state.oz[i] = out.z + (float) centre.z;
            float length = out.length();
            state.big[i] = cloud.big(i);
            parents[i] = cloud.parent(i);
            state.hidden[i] = parents[i] >= 0;
            state.drop[i] = state.big[i] ? Math.min(CHUNK_DROP_MAX, cloud.extent(i) * CHUNK_DROP) : 0;
            float kick = (KICK_MIN + random.nextFloat() * KICK_SPREAD) * (state.big[i] ? CHUNK_KICK : 1);
            float dx = length > 1e-4f ? out.x / length : random.nextFloat() - 0.5f;
            float dy = length > 1e-4f ? out.y / length : 0.5f;
            float dz = length > 1e-4f ? out.z / length : random.nextFloat() - 0.5f;
            state.omega.cross(out, spinning);
            state.vx[i] = (float) motion.x + spinning.x + dx * kick + (random.nextFloat() - 0.5f) * 0.1f;
            state.vy[i] = (float) motion.y + spinning.y + dy * kick + KICK_LIFT * random.nextFloat();
            state.vz[i] = (float) motion.z + spinning.z + dz * kick + (random.nextFloat() - 0.5f) * 0.1f;
            state.rot[i] = new Quaternionf();
            state.rotO[i] = new Quaternionf();
            state.spin[i] = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f)
                    .normalize().mul(random.nextFloat() * (state.big[i] ? CHUNK_SPIN : SPIN_MAX));
        }
        state.children = new int[n][];
        for (int i = 0; i < n; i++) {
            if (parents[i] < 0) {
                continue;
            }
            int parent = parents[i];
            int[] old = state.children[parent] == null ? new int[0] : state.children[parent];
            int[] grown = java.util.Arrays.copyOf(old, old.length + 1);
            grown[old.length] = i;
            state.children[parent] = grown;
        }
        state.tick = vehicle.tickCount;
        state.cloud = cloud;
        ShredFx.burst(vehicle.level(), state.anchor.add(0, centre.y, 0), vehicle.mainBox().extents().z);
    }

    private static void step(State state, AbstractVehicle vehicle) {
        int ticks = vehicle.tickCount - state.tick;
        if (ticks <= 0) {
            return;
        }
        state.tick = vehicle.tickCount;
        for (int k = 0; k < Math.min(ticks, MAX_CATCH_UP); k++) {
            stepOnce(state, vehicle.level());
        }
    }

    private static void stepOnce(State state, Level level) {
        BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
        Quaternionf delta = new Quaternionf();
        int n = state.px.length;
        state.age++;
        double wx = state.anchor.x, wy = state.anchor.y, wz = state.anchor.z;
        for (int i = 0; i < n; i++) {
            if (state.hidden[i]) {
                continue;
            }
            state.ox[i] = state.px[i];
            state.oy[i] = state.py[i];
            state.oz[i] = state.pz[i];
            state.rotO[i].set(state.rot[i]);
            boolean big = state.big[i];
            if (big && state.age < CHUNK_SMOKE_TICKS) {
                double speed = Math.sqrt(state.vx[i] * state.vx[i] + state.vy[i] * state.vy[i] + state.vz[i] * state.vz[i]);
                ShredFx.chunkTrail(level, wx + state.px[i], wy + state.py[i], wz + state.pz[i],
                        state.asleep[i] ? 0 : speed, state.age);
            } else if (!big && !state.asleep[i] && state.age < FRAGMENT_SMOKE_TICKS && i % FRAGMENT_SMOKE_EVERY == 0) {
                ShredFx.fragmentTrail(level, wx + state.px[i], wy + state.py[i], wz + state.pz[i]);
            }
            if (state.asleep[i]) {
                continue;
            }
            float impact = (float) Math.sqrt(state.vx[i] * state.vx[i] + state.vy[i] * state.vy[i]
                    + state.vz[i] * state.vz[i]);
            boolean hit = false;
            float bounce = big ? CHUNK_BOUNCE : BOUNCE;
            float friction = big ? CHUNK_FRICTION : GROUND_FRICTION;
            state.vy[i] -= GRAVITY;
            state.vx[i] *= DRAG;
            state.vy[i] *= DRAG;
            state.vz[i] *= DRAG;
            boolean ground = false;
            float nx = state.px[i] + state.vx[i];
            if (solid(level, cell, wx + nx, wy + state.py[i], wz + state.pz[i])) {
                hit = true;
                state.vx[i] *= -bounce;
            } else {
                state.px[i] = nx;
            }
            float nz = state.pz[i] + state.vz[i];
            if (solid(level, cell, wx + state.px[i], wy + state.py[i], wz + nz)) {
                hit = true;
                state.vz[i] *= -bounce;
            } else {
                state.pz[i] = nz;
            }
            float ny = state.py[i] + state.vy[i];
            float probe = state.vy[i] < 0 ? ny - state.drop[i] : ny + state.drop[i] * 0.5f;
            if (solid(level, cell, wx + state.px[i], wy + probe, wz + state.pz[i])) {
                ground = state.vy[i] < 0;
                hit |= ground;
                state.vy[i] *= -bounce;
            } else {
                state.py[i] = ny;
            }
            if (hit && big && state.children[i] != null && impact > BREAK_SPEED) {
                breakUp(state, level, i, wx, wy, wz);
                continue;
            }
            if (ground) {
                state.vx[i] *= friction;
                state.vz[i] *= friction;
                state.spin[i].mul(friction);
                if (Math.abs(state.vy[i]) < REST_SPEED && Math.abs(state.vx[i]) < REST_SPEED
                        && Math.abs(state.vz[i]) < REST_SPEED) {
                    state.asleep[i] = true;
                    continue;
                }
            }
            float angle = state.spin[i].length();
            if (angle > 1e-4f) {
                state.rot[i].premul(delta.rotationAxis(angle, state.spin[i].x / angle, state.spin[i].y / angle,
                        state.spin[i].z / angle)).normalize();
            }
        }
    }

    /** Chunk {@code i} bursts: hidden, its pieces take its pose and motion plus an outward kick; impact fx. */
    private static void breakUp(State state, Level level, int i, double wx, double wy, double wz) {
        state.hidden[i] = true;
        ShredFx.impact(level, wx + state.px[i], wy + state.py[i], wz + state.pz[i], state.cloud.extent(i));
        Quaternionf world = new Quaternionf(state.rot[i]).mul(state.base);
        java.util.Random random = new java.util.Random(Float.floatToIntBits(state.px[i]) * 31L + i);
        Vector3f rel = new Vector3f();
        for (int c : state.children[i]) {
            rel.set(state.cloud.centre(c)).sub(state.cloud.centre(i));
            world.transform(rel);
            state.px[c] = state.ox[c] = state.px[i] + rel.x;
            state.py[c] = state.oy[c] = state.py[i] + rel.y;
            state.pz[c] = state.oz[c] = state.pz[i] + rel.z;
            state.rot[c].set(state.rot[i]);
            state.rotO[c].set(state.rot[i]);
            float length = Math.max(1e-3f, rel.length());
            float kick = PIECE_KICK_MIN + random.nextFloat() * PIECE_KICK_SPREAD;
            state.vx[c] = state.vx[i] * 0.6f + rel.x / length * kick;
            state.vy[c] = state.vy[i] * 0.6f + rel.y / length * kick + PIECE_LIFT * random.nextFloat();
            state.vz[c] = state.vz[i] * 0.6f + rel.z / length * kick;
            state.spin[c].set(state.spin[i]).mul(0.5f).add((random.nextFloat() - 0.5f) * 0.2f,
                    (random.nextFloat() - 0.5f) * 0.2f, (random.nextFloat() - 0.5f) * 0.2f);
            state.hidden[c] = false;
            state.asleep[c] = false;
        }
    }

    private static boolean solid(Level level, BlockPos.MutableBlockPos cell, double x, double y, double z) {
        cell.set(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        if (!level.isLoaded(cell)) {
            return true;
        }
        BlockState block = level.getBlockState(cell);
        return !block.isAir() && !block.getCollisionShape(level, cell).isEmpty();
    }
}

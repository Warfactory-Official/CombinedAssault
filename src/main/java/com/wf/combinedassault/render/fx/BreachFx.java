package com.wf.combinedassault.render.fx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.component.HullBreach;
import com.wf.combinedassault.ballistics.component.HullComponents;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** {@link HullBreach} as seen: a torn patch laid on the skin, widening as what is behind it goes, and the sea coming in. */
@EventBusSubscriber(value = Dist.CLIENT)
public final class BreachFx {
    private static final ResourceLocation TEXTURE = CombinedAssault.modLocation("textures/fx/breach.png");
    private static final double RANGE_SQR = 160 * 160;
    private static final int SPOKES = 18;
    /** Share of the radius per ring, and its row in the left half of the texture; the last ring is dithered soot. */
    private static final float[] RING = {0, 0.6f, 1, 1.45f}, ROW = {0.02f, 0.3f, 0.55f, 0.98f};
    private static final float STRETCH = 1.35f;
    private static final float MIN_RADIUS = 0.3f, MAX_RADIUS = 2.4f;
    /** Radius at a lost pool, share of the hull's half height. */
    private static final float HULL_SHARE = 0.6f;
    /** Share of the gap to the target radius closed per tick, above and under water. */
    private static final float WIDEN = 0.01f, WIDEN_WET = 0.025f;
    private static final float REBUILD = 0.05f;
    /** Blocks behind the outer skin an inner wall is looked for. */
    private static final double[] WALL = {0.2, 0.5, 1, 2, 3.5};
    private static final int SMOKE_TICKS = 1200;
    private static final float GRAVITY = SplashFx.GRAVITY;
    /** Seconds: longer falls out through the bottom. */
    private static final float INBOARD_LIFE = 0.4F;

    private static final Map<HullBreach, Hole> HOLES = new WeakHashMap<>();

    private static final class Hole {
        float open;
        float built = -1;
        int age;
        final List<Patch> patches = new ArrayList<>();
        /** Where the water comes out inboard, vehicle frame. */
        Vector3f inner;
    }

    /** {@code ring[k][spoke]}: vehicle frame; null = off the hull. {@code out}: away from the plating. */
    private record Patch(Vector3f[][] ring, Vector3f out, float radius) {
    }

    private BreachFx() {
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused() || !mc.level.tickRateManager().runsNormally()) {
            return;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof AbstractVehicle vehicle && !vehicle.hullComponents().breaches().isEmpty()
                    && vehicle.distanceToSqr(mc.player) < RANGE_SQR) {
                for (HullBreach breach : vehicle.hullComponents().breaches()) {
                    tick(mc.level, vehicle, breach, HOLES.computeIfAbsent(breach, b -> new Hole()));
                }
            }
        }
    }

    private static void tick(ClientLevel level, AbstractVehicle vehicle, HullBreach breach, Hole hole) {
        HullComponents pools = vehicle.hullComponents();
        Vec3 at = HullBreach.toWorld(vehicle, breach.point);
        Vector3f n = vehicle.rotYXZ().transform(new Vector3f(breach.normal));
        Vec3 out = new Vec3(n);
        Vec3 sea = at.add(out.scale(0.6));
        double depth = WakeFx.surface(level, sea.x, sea.y, sea.z, 3) - at.y;
        float full = Mth.clamp(vehicle.mainBox().extents().y * HULL_SHARE, MIN_RADIUS * 2, MAX_RADIUS);
        float target = Mth.lerp(pools.lost(breach), MIN_RADIUS, full);
        if (hole.age++ == 0) {
            hole.open = Math.min(target, MIN_RADIUS + 0.35f * (target - MIN_RADIUS));
        }
        hole.open += Math.max(0, target - hole.open) * (depth > -hole.open ? WIDEN_WET : WIDEN);
        if (hole.open - hole.built > REBUILD) {
            build(vehicle, breach, hole);
        }
        if (depth > -hole.open) {
            flood(level, vehicle, hole, at, out, depth);
        } else if (hole.age < SMOKE_TICKS && level.random.nextInt(3) == 0) {
            Vec3 from = at.add(out.scale(0.2));
            level.addParticle(ParticleTypes.LARGE_SMOKE, true, from.x, from.y + hole.open * 0.5, from.z,
                    out.x * 0.02, 0.05, out.z * 0.02);
        }
    }

    private static void flood(ClientLevel level, AbstractVehicle vehicle, Hole hole, Vec3 at, Vec3 out, double depth) {
        RandomSource random = level.random;
        double surface = at.y + depth, r = hole.open;
        int lit = ParticleLook.lit(level, at.x + out.x, surface + 0.5, at.z + out.z, ParticleLook.WHITE);
        Vec3 inner = hole.inner == null ? at : HullBreach.toWorld(vehicle, hole.inner);
        Vec3 along = new Vec3(-out.z, 0, out.x).normalize();
        double head = Mth.clamp(depth + r * 0.5, 0.3, 6), jet = Math.sqrt(2 * GRAVITY * head) * 0.8;
        ParticleEmitter water = HitFxWorld.emitter(HitFxKind.WATER, inner.x, inner.y, inner.z);
        for (int i = 0, drops = 3 + Mth.ceil(6 * r); water != null && i < drops; i++) {
            double a = random.nextDouble() * Mth.TWO_PI, d = r * 0.8 * Math.sqrt(random.nextDouble());
            double y = Math.min(inner.y + Math.sin(a) * d, surface), side = Math.cos(a) * d * STRETCH;
            double push = jet * (0.7 + 0.5 * random.nextDouble());
            water.spawn(inner.x + along.x * side - out.x * 0.1, y, inner.z + along.z * side - out.z * 0.1,
                    -out.x * push + random.nextGaussian() * 0.5, random.nextGaussian() * 0.5 + 0.4,
                    -out.z * push + random.nextGaussian() * 0.5, INBOARD_LIFE * (0.7F + 0.3F * random.nextFloat()),
                    0.2F + 0.3F * random.nextFloat(), 0, 1, lit);
        }
        ParticleEmitter mist = HitFxWorld.emitter(HitFxKind.SPRAY, inner.x, inner.y, inner.z);
        if (mist != null && random.nextInt(2) == 0) {
            mist.spawn(inner.x - out.x * 0.4, Math.min(inner.y, surface), inner.z - out.z * 0.4, -out.x * jet * 0.4, 0.8,
                    -out.z * jet * 0.4, 0.5F, (float) (1 + r), random.nextFloat() * Mth.TWO_PI, 1, lit);
        }
        Vec3 edge = at.add(out.scale(0.15 + 0.35 * random.nextDouble()));
        double side = random.nextGaussian() * r;
        if (depth < 6 && random.nextInt(3) == 0) {
            ParticleEmitter foam = HitFxWorld.emitter(HitFxKind.FOAM, edge.x, surface, edge.z);
            if (foam != null) {
                foam.spawnDecal(edge.x + along.x * side, surface + 0.02, edge.z + along.z * side, 0, 1, 0,
                        1.5F + random.nextFloat(), (float) (0.8 + r * 0.7), random.nextFloat() * Mth.TWO_PI, lit);
            }
        }
        if (depth < r) {
            // Sill at the waterline: the sea pours over it.
            ParticleEmitter pour = HitFxWorld.emitter(HitFxKind.WATER, edge.x, surface, edge.z);
            for (int i = 0; pour != null && i < 2 + 4 * r; i++) {
                double s = (random.nextDouble() * 2 - 1) * r * STRETCH;
                pour.spawn(edge.x + along.x * s, surface + 0.1, edge.z + along.z * s, -out.x * 4, 0.6, -out.z * 4,
                        0.3F, 0.3F + 0.3F * random.nextFloat(), 0, 1, lit);
            }
        } else {
            ParticleEmitter bubbles = HitFxWorld.emitter(HitFxKind.BUBBLE, at.x, at.y, at.z);
            for (int i = 0; bubbles != null && i < 1 + 2 * r; i++) {
                double s = (random.nextDouble() * 2 - 1) * r;
                bubbles.spawn(edge.x + along.x * s, at.y + random.nextDouble() * r, edge.z + along.z * s, out.x, 1, out.z,
                        (float) Mth.clamp(depth / 2, 0.2, 3), 0.8F + random.nextFloat(), 0, 1, ParticleLook.NONE);
            }
        }
    }

    private static void build(AbstractVehicle vehicle, HullBreach breach, Hole hole) {
        VehicleHits hits = vehicle.hits();
        hole.built = hole.open;
        hole.patches.clear();
        hole.inner = null;
        if (hits == null) {
            return;
        }
        hole.patches.add(patch(vehicle, hits, breach, breach.point, breach.normal, hole.open));
        Vec3 at = HullBreach.toWorld(vehicle, breach.point);
        Vec3 in = new Vec3(vehicle.rotYXZ().transform(new Vector3f(breach.normal))).reverse();
        for (double wall : WALL) {
            VehicleHits.Hit back = hits.surface(at.add(in.scale(wall)), at.add(in.scale(0.03)));
            if (back != null) {
                hole.inner = HullBreach.toFrame(vehicle, back.point());
                hole.patches.add(patch(vehicle, hits, breach, hole.inner, new Vector3f(breach.normal).negate(), hole.open));
                return;
            }
        }
    }

    private static Patch patch(AbstractVehicle vehicle, VehicleHits hits, HullBreach breach, Vector3f centre, Vector3f out,
                               float radius) {
        Vector3f t = Math.abs(breach.normal.y) > 0.95f ? new Vector3f(1, 0, 0)
                : new Vector3f(breach.normal).cross(0, 1, 0).normalize();
        Vector3f b = new Vector3f(breach.normal).cross(t);
        RandomSource jag = RandomSource.create(breach.point.hashCode());
        Vector3f[][] ring = new Vector3f[RING.length][SPOKES];
        for (int s = 0; s < SPOKES; s++) {
            float angle = Mth.TWO_PI * s / SPOKES, reach = radius * (0.65f + 0.55f * jag.nextFloat());
            for (int k = 0; k < RING.length; k++) {
                Vector3f flat = new Vector3f(centre).fma(Mth.cos(angle) * reach * RING[k] * STRETCH, t)
                        .fma(Mth.sin(angle) * reach * RING[k], b);
                ring[k][s] = onSkin(vehicle, hits, flat, out, radius);
            }
        }
        return new Patch(ring, out, radius);
    }

    @Nullable
    private static Vector3f onSkin(AbstractVehicle vehicle, VehicleHits hits, Vector3f flat, Vector3f out, float radius) {
        Vec3 from = HullBreach.toWorld(vehicle, new Vector3f(flat).fma(0.15f + radius * 0.5f, out));
        Vec3 to = HullBreach.toWorld(vehicle, new Vector3f(flat).fma(-0.15f - radius * 0.5f, out));
        VehicleHits.Hit hit = hits.surface(from, to);
        return hit == null ? null : HullBreach.toFrame(vehicle, hit.point()).fma(0.02f + 0.015f * radius, out);
    }

    /** {@code poseStack}: vehicle frame. */
    public static void render(AbstractVehicle vehicle, PoseStack poseStack, MultiBufferSource buffers, int light) {
        List<HullBreach> breaches = vehicle.hullComponents().breaches();
        if (breaches.isEmpty()) {
            return;
        }
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        PoseStack.Pose pose = poseStack.last();
        for (HullBreach breach : breaches) {
            Hole hole = HOLES.get(breach);
            if (hole == null) {
                continue;
            }
            for (Patch patch : hole.patches) {
                draw(buffer, pose, patch, light);
            }
        }
    }

    private static void draw(VertexConsumer buffer, PoseStack.Pose pose, Patch patch, int light) {
        Vector3f[][] ring = patch.ring;
        for (int s = 0; s < SPOKES; s++) {
            int next = (s + 1) % SPOKES;
            float u0 = 0.5f * s / SPOKES, u1 = 0.5f * (s + 1) / SPOKES;
            for (int k = 0; k + 1 < RING.length; k++) {
                Vector3f a = ring[k][s], b = ring[k + 1][s], c = ring[k + 1][next], d = ring[k][next];
                if (a != null && b != null && c != null && d != null) {
                    vertex(buffer, pose, a, patch.out, u0, ROW[k], light);
                    vertex(buffer, pose, b, patch.out, u0, ROW[k + 1], light);
                    vertex(buffer, pose, c, patch.out, u1, ROW[k + 1], light);
                    vertex(buffer, pose, d, patch.out, u1, ROW[k], light);
                }
            }
            Vector3f from = ring[2][s], to = ring[2][next], beyond = ring[3][s];
            if (from != null && to != null && beyond != null) {
                // Plate edge curled back off the hole.
                float curl = patch.radius * (0.15f + 0.2f * (s * 7 % 5) / 4f);
                Vector3f tip = new Vector3f(from).lerp(to, 0.4f).lerp(beyond, 0.55f).fma(curl, patch.out);
                Vector3f shade = new Vector3f(patch.out).mul(0.5f).add(0, 0.5f, 0).normalize();
                vertex(buffer, pose, from, shade, 0.55f, 0.95f, light);
                vertex(buffer, pose, to, shade, 0.95f, 0.95f, light);
                vertex(buffer, pose, tip, shade, 0.78f, 0.05f, light);
                vertex(buffer, pose, tip, shade, 0.72f, 0.05f, light);
            }
        }
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vector3f p, Vector3f n, float u, float v, int light) {
        buffer.addVertex(pose.pose(), p.x, p.y, p.z).setColor(255, 255, 255, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
    }
}

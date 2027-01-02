package com.wf.combinedassault.rocket.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.pojo.Exhaust;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.render.fx.HitFxKind;
import com.wf.combinedassault.render.fx.HitFxWorld;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.vehicle.audio.HullLoop;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.gemrender.light.LightSink;
import com.wf.gemrender.light.Lights;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Burning rocket stages: one plume per stage round its nozzles, one trail, ground cloud, light and roar per rocket.
 * Plume widens as the air thins. Client only.
 */
public final class RocketExhaustFx {

    private static final double RANGE = 1000;
    private static final double DETAIL_RANGE = 200;
    /** s: two tick generations alive. */
    private static final float FLAME_LIFE = 0.1F;
    /** Nozzle -> tail. */
    private static final int[] PLUME = {ParticleLook.of(0xFFE6B0), ParticleLook.of(0xFFD892), ParticleLook.of(0xFFCA78), ParticleLook.of(0xFFBC62),
            ParticleLook.of(0xFFAE52), ParticleLook.of(0xFFA248), ParticleLook.of(0xFF9640), ParticleLook.of(0xFF8C3A),
            ParticleLook.of(0xFF8436), ParticleLook.of(0xFF7C34)};
    private static final int LOOK_CORE = ParticleLook.of(0xFFF4DC);
    /** Wider than {@link #LENGTH} / this at the tail, else beads. */
    private static final int PUFFS = 16;
    /** Plume length, plume radii. */
    private static final float LENGTH = 20;
    /** Blocks over which the plume grows by its own width. */
    private static final float THIN_AIR = 700;
    private static final float WIDEST = 3.6F;
    private static final double GROUND_REACH = 45;
    private static final int AWAY_TICKS = 100;
    private static final int LIGHT_RGB = 0xFFB468;
    private static final SoundSpec ROAR = SoundSpec.of(CombinedAssault.modLocation("rocket_roar"), 1, 900);
    private static final SoundSpec ROAR_FAR = new SoundSpec(CombinedAssault.modLocation("rocket_roar_far"), 1, 1, 0, 2400, 0, 160, false);

    private static final RandomSource RANDOM = RandomSource.create();
    private static final Int2ObjectOpenHashMap<Roar> ROARS = new Int2ObjectOpenHashMap<>();
    private static final Quaternionf ROT = new Quaternionf();
    private static final Quaternionf PREV = new Quaternionf();
    private static final Vector3f AT = new Vector3f();
    private static final Vector3f DIR = new Vector3f();
    private static double px;
    private static double py;
    private static double pz;

    private static final class Roar {
        private final HullLoop near = new HullLoop(ROAR, AudioCategory.VEHICLES, 0.04F);
        private final HullLoop far = new HullLoop(ROAR_FAR, AudioCategory.VEHICLES, 0.04F);
        private Vec3 at = Vec3.ZERO;
        private Vec3 way = Vec3.ZERO;
        private float level;

        void tick(Vec3 from, Vec3 speed, float burn) {
            at = from;
            way = speed;
            level = burn;
            near.tick(at, () -> at, level, 1);
            far.tick(at, () -> at, level, 1);
        }

        /** The rocket left the client's view, still loud. @return silent */
        boolean fade() {
            tick(at.add(way), way, Math.max(0, level - 1F / AWAY_TICKS));
            return level <= 0;
        }

        void stop() {
            near.stop();
            far.stop();
        }
    }

    private RocketExhaustFx() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        Lights.register(RocketExhaustFx::collect);
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            ROARS.clear();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof RocketVehicle v) || v.exhausts().isEmpty()) {
                continue;
            }
            float burn = v.burn();
            boolean leads = burn > 0 && leads(v);
            roar(v, leads ? burn : 0);
            double d2 = e.distanceToSqr(cam);
            if (burn <= 0 || d2 > RANGE * RANGE) {
                continue;
            }
            pose(v, pt);
            plume(v, burn, d2 > DETAIL_RANGE * DETAIL_RANGE);
            if (leads) {
                smoke(level, v, burn);
            }
        }
        ROARS.int2ObjectEntrySet().removeIf(e -> {
            boolean over = level.getEntity(e.getIntKey()) == null && e.getValue().fade();
            if (over) {
                e.getValue().stop();
            }
            return over;
        });
    }

    /** The lowest burning stage speaks for the whole rocket. */
    private static boolean leads(RocketVehicle v) {
        return !(VehicleHarness.carrierOf(v) instanceof RocketVehicle below && below.burn() > 0);
    }

    private static int burning(RocketVehicle v) {
        int n = 1;
        for (AbstractVehicle held : v.harnessedVehicles()) {
            if (held instanceof RocketVehicle part && part.burn() > 0) {
                n++;
            }
        }
        return n;
    }

    private static void roar(RocketVehicle v, float level) {
        Roar roar = ROARS.get(v.getId());
        if (roar == null) {
            if (level <= 0) {
                return;
            }
            roar = new Roar();
            ROARS.put(v.getId(), roar);
        }
        roar.tick(v.relativeRotPos(v.position().add(v.exhausts().getFirst().offset), false),
                new Vec3(v.getX() - v.xo, v.getY() - v.yo, v.getZ() - v.zo), level);
    }

    private static void pose(RocketVehicle v, float pt) {
        px = Mth.lerp(pt, v.xo, v.getX());
        py = Mth.lerp(pt, v.yo, v.getY());
        pz = Mth.lerp(pt, v.zo, v.getZ());
        PREV.identity().rotateY(-v.yRotO * Mth.DEG_TO_RAD).rotateX(v.xRotO * Mth.DEG_TO_RAD)
                .rotateZ(v.zRotO * Mth.DEG_TO_RAD);
        PREV.slerp(v.rotYXZShared(), pt, ROT);
    }

    /** {@link #AT} = {@code local} relative to the posed origin, world axes. */
    private static void place(RocketVehicle v, double x, double y, double z) {
        Vec3 c = v.centerOffset;
        AT.set((float) (x - c.x), (float) (y - c.y), (float) (z - c.z)).rotate(ROT).add((float) c.x, (float) c.y, (float) c.z);
    }

    /** {@link #AT}, {@link #DIR} = middle of the stage's nozzles. @return its radius */
    private static float cluster(RocketVehicle v) {
        double x = 0;
        double y = 0;
        double z = 0;
        int n = v.exhausts().size();
        for (Exhaust e : v.exhausts()) {
            x += e.offset.x / n;
            y += e.offset.y / n;
            z += e.offset.z / n;
        }
        Exhaust first = v.exhausts().getFirst();
        place(v, x, y, z);
        DIR.set((float) first.direction.x, (float) first.direction.y, (float) first.direction.z).rotate(ROT);
        return first.radius + (float) Math.hypot(first.offset.x - x, first.offset.z - z);
    }

    private static void plume(RocketVehicle v, float burn, boolean far) {
        ParticleEmitter em = HitFxWorld.emitter(HitFxKind.JET_FLAME, px, py, pz);
        if (em == null) {
            return;
        }
        double ux = (v.getX() - v.xo) * 20;
        double uy = (v.getY() - v.yo) * 20;
        double uz = (v.getZ() - v.zo) * 20;
        float r = cluster(v);
        float wide = v.surroundings().space() ? WIDEST
                : Math.min(WIDEST, 1 + Math.max(0, (float) (py - v.level().getSeaLevel())) / THIN_AIR);
        float length = LENGTH * r * (0.5F + 0.5F * burn);
        int step = far ? 2 : 1;
        for (int i = 0; i < PUFFS; i += step) {
            float along = (i + RANDOM.nextFloat()) / PUFFS;
            float size = 2 * r * (1.6F + 0.8F * along * wide) * (1 - 0.5F * along * along) * (far ? 1.3F : 1) * (0.9F + 0.2F * RANDOM.nextFloat());
            spawn(em, along * length, size, burn * (1 - 0.6F * along), PLUME[(int) (along * PLUME.length)], ux, uy, uz);
        }
        if (far) {
            return;
        }
        for (int i = 0; i < 4; i++) {
            spawn(em, i * 1.1F * r, r * (1.7F - 0.25F * i), 0.9F * burn, LOOK_CORE, ux, uy, uz);
        }
        for (Exhaust e : v.exhausts()) {
            place(v, e.offset.x, e.offset.y, e.offset.z);
            spawn(em, 0.4F * e.radius, 2.6F * e.radius, burn, LOOK_CORE, ux, uy, uz);
        }
    }

    private static void spawn(ParticleEmitter em, float along, float size, float strength, int look, double ux, double uy, double uz) {
        em.spawn(px + AT.x + DIR.x * along, py + AT.y + DIR.y * along, pz + AT.z + DIR.z * along, ux, uy, uz,
                FLAME_LIFE, size, RANDOM.nextFloat() * Mth.TWO_PI, strength, look);
    }

    private static void smoke(ClientLevel level, RocketVehicle v, float burn) {
        ParticleEmitter cloud = HitFxWorld.emitter(HitFxKind.ROCKET_SMOKE, px, py, pz);
        ParticleEmitter trail = HitFxWorld.emitter(HitFxKind.JET_SMOKE, px, py, pz);
        if (cloud == null || trail == null) {
            return;
        }
        float r = cluster(v) * Mth.sqrt(burning(v));
        double x = px + AT.x;
        double y = py + AT.y;
        double z = pz + AT.z;
        Vec3 from = new Vec3(x, y, z);
        BlockHitResult ground = level.clip(new ClipContext(from, from.add(DIR.x * GROUND_REACH, DIR.y * GROUND_REACH, DIR.z * GROUND_REACH),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, v));
        if (ground.getType() != HitResult.Type.MISS) {
            Vec3 at = ground.getLocation();
            float near = (float) (1 - at.distanceTo(from) / GROUND_REACH) * burn;
            int look = look(level, 0xD8D2C8, at);
            for (int i = 0; i < 10; i++) {
                float way = RANDOM.nextFloat() * Mth.TWO_PI;
                float fast = (14 + 26 * RANDOM.nextFloat()) * (0.4F + 0.6F * near);
                cloud.spawn(at.x + Mth.cos(way) * r, at.y + 0.6, at.z + Mth.sin(way) * r, Mth.cos(way) * fast,
                        1 + 4 * RANDOM.nextFloat(), Mth.sin(way) * fast, 4 + 4 * RANDOM.nextFloat(),
                        r * (1.2F + RANDOM.nextFloat()), RANDOM.nextFloat() * Mth.TWO_PI, 1, look);
            }
        }
        double way = Math.sqrt(v.distanceToSqr(v.xo, v.yo, v.zo));
        int n = Mth.clamp((int) (way / r), 2, 7);
        int look = look(level, 0xC8C4BE, from);
        for (int i = 0; i < n; i++) {
            double behind = LENGTH * 0.45 * r + way * (i + RANDOM.nextFloat()) / n;
            trail.spawn(x + DIR.x * behind, y + DIR.y * behind, z + DIR.z * behind, DIR.x * 8 + RANDOM.nextGaussian(),
                    DIR.y * 8 + RANDOM.nextGaussian(), DIR.z * 8 + RANDOM.nextGaussian(), 6 + 3 * RANDOM.nextFloat(),
                    2 * r * (1.5F + 0.6F * RANDOM.nextFloat()), RANDOM.nextFloat() * Mth.TWO_PI, 1, look);
        }
    }

    private static int look(ClientLevel level, int rgb, Vec3 at) {
        BlockPos pos = BlockPos.containing(at.x, at.y + 0.5, at.z);
        return ParticleLook.of(rgb, level.getBrightness(LightLayer.BLOCK, pos),
                pos.getY() >= level.getMaxBuildHeight() ? 15 : level.getBrightness(LightLayer.SKY, pos));
    }

    private static void collect(LightSink sink, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof RocketVehicle v && !v.exhausts().isEmpty() && v.burn() > 0 && leads(v)) {
                pose(v, partialTick);
                float r = cluster(v);
                float intensity = 60 * v.burn() * Mth.sqrt(burning(v));
                sink.point(px + AT.x + DIR.x * 4 * r, py + AT.y + DIR.y * 4 * r, pz + AT.z + DIR.z * 4 * r, 64, LIGHT_RGB,
                        intensity, false, false, 5);
            }
        }
    }
}

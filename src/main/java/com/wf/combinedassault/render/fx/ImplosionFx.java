package com.wf.combinedassault.render.fx;

import com.wf.combinedassault.vehicle.audio.VehicleSounds;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.client.Sounds;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Sea around a hull that gives way: rushes in, bursts back out, air rises to the surface. {@code half}, {@code radius}: hull, blocks. */
@OnlyIn(Dist.CLIENT)
public final class ImplosionFx {
    private static final double RISE = 2.5;

    private ImplosionFx() {
    }

    public static void collapse(ClientLevel level, Vec3 centre, Vec3 axis, float half, float radius) {
        RandomSource random = level.random;
        ParticleEmitter bubbles = HitFxWorld.emitter(HitFxKind.BUBBLE, centre.x, centre.y, centre.z);
        for (int i = 0; bubbles != null && i < 200 + 20 * radius; i++) {
            Vec3 out = around(random, axis);
            Vec3 at = centre.add(axis.scale((random.nextDouble() * 2 - 1) * half)).add(out.scale(radius * (2 + random.nextDouble())));
            double in = radius * 5;
            bubbles.spawn(at.x, at.y, at.z, -out.x * in, -out.y * in, -out.z * in, 0.35F,
                    size(radius) * (1.5F + 2 * random.nextFloat()), 0, 1,
                    ParticleLook.NONE);
        }
        long seed = Double.doubleToLongBits(centre.x) * 31 + Double.doubleToLongBits(centre.z);
        Sounds.at(VehicleSounds.HULL_IMPLOSION, centre.x, centre.y, centre.z, AudioCategory.EXPLOSIONS, seed);
    }

    public static void burst(ClientLevel level, Vec3 centre, Vec3 axis, float half, float radius) {
        RandomSource random = level.random;
        int lit = ParticleLook.lit(level, centre.x, centre.y, centre.z, ParticleLook.WHITE);
        double depth = depth(level, centre);
        ParticleEmitter bubbles = HitFxWorld.emitter(HitFxKind.BUBBLE, centre.x, centre.y, centre.z);
        for (int i = 0; bubbles != null && i < 700; i++) {
            Vec3 out = around(random, axis);
            Vec3 at = centre.add(axis.scale((random.nextDouble() * 2 - 1) * half)).add(out.scale(radius * 0.5));
            double speed = radius * 6 * random.nextDouble();
            bubbles.spawn(at.x, at.y, at.z, out.x * speed, out.y * speed + 1, out.z * speed,
                    (float) Mth.clamp(depth / RISE, 0.5, 8) * (0.4F + 0.6F * random.nextFloat()),
                    size(radius) * (1 + 4 * random.nextFloat() * random.nextFloat()),
                    0, 1, ParticleLook.NONE);
        }
        ParticleEmitter mist = HitFxWorld.emitter(HitFxKind.SPRAY, centre.x, centre.y, centre.z);
        for (int i = 0; mist != null && i < 24 + 4 * half; i++) {
            Vec3 out = around(random, axis);
            Vec3 at = centre.add(axis.scale((random.nextDouble() * 2 - 1) * half));
            double speed = radius * 3 * random.nextDouble();
            mist.spawn(at.x, at.y, at.z, out.x * speed, out.y * speed + 5, out.z * speed, 0.6F + 0.5F * random.nextFloat(),
                    radius * (1 + random.nextFloat()), random.nextFloat() * Mth.TWO_PI, 1, lit);
        }
    }

    /** Per tick. {@code share}: 1 fresh, 0 dry. */
    public static void leak(ClientLevel level, Vec3 centre, Vec3 axis, float half, float radius, float share) {
        RandomSource random = level.random;
        double depth = depth(level, centre);
        ParticleEmitter bubbles = HitFxWorld.emitter(HitFxKind.BUBBLE, centre.x, centre.y, centre.z);
        for (int i = 0; bubbles != null && i < 8 * share; i++) {
            Vec3 at = centre.add(axis.scale(random.nextGaussian() * 0.4 * half));
            bubbles.spawn(at.x + random.nextGaussian() * radius * 0.4, at.y + 0.3, at.z + random.nextGaussian() * radius * 0.4,
                    random.nextGaussian() * 0.4, 1.5, random.nextGaussian() * 0.4, (float) Mth.clamp(depth / RISE, 0.5, 8),
                    size(radius) * (0.8F + 1.5F * random.nextFloat()), 0, 1, ParticleLook.NONE);
        }
        double x = centre.x + axis.x * random.nextGaussian() * half * 0.4 + random.nextGaussian() * radius;
        double z = centre.z + axis.z * random.nextGaussian() * half * 0.4 + random.nextGaussian() * radius;
        ParticleEmitter foam = random.nextFloat() < share ? HitFxWorld.emitter(HitFxKind.FOAM, x, centre.y + depth, z) : null;
        if (foam != null) {
            foam.spawnDecal(x, centre.y + depth + 0.02, z, 0, 1, 0, 2 + 2 * random.nextFloat(), radius * (0.6F + 0.6F * random.nextFloat()),
                    random.nextFloat() * Mth.TWO_PI, ParticleLook.lit(level, x, centre.y + depth + 0.5, z, ParticleLook.WHITE));
        }
    }

    private static float size(float radius) {
        return Mth.clamp(radius / 2, 1, 3);
    }

    private static double depth(ClientLevel level, Vec3 at) {
        return Math.max(0, level.getHeight(Heightmap.Types.WORLD_SURFACE, Mth.floor(at.x), Mth.floor(at.z)) - 0.1 - at.y);
    }

    /** Unit, square to {@code axis}. */
    private static Vec3 around(RandomSource random, Vec3 axis) {
        Vec3 out = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
        out = out.subtract(axis.scale(out.dot(axis)));
        return out.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : out.normalize();
    }
}

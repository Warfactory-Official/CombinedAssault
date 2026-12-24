package com.wf.combinedassault.render.fx;

import com.wf.combinedassault.aircraft.EntityUtil;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.OptionalDouble;

/** {@code combinedassault:splash}: water burst out of a tank; velocity x = blocks it reaches. Draws nothing itself. */
public final class SplashFx implements ParticleProvider<SimpleParticleType> {
    /** Blocks/s^2. */
    static final float GRAVITY = 18;
    /** Launch speed over the drag-free one. */
    private static final float DRAG_FIT = 1.15F;
    /** Tank top over the ground, blocks. */
    private static final double ABOVE_GROUND = 3;
    private static final double GROUND_DROP = 6;

    @Override
    public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                   double reach, double vy, double vz) {
        burst(level, x, y, z, (float) reach);
        return null;
    }

    private static void burst(ClientLevel level, double x, double y, double z, float reach) {
        RandomSource random = level.random;
        int look = ParticleLook.lit(level, x, y + 1, z, ParticleLook.WHITE);
        ParticleEmitter water = HitFxWorld.emitter(HitFxKind.WATER, x, y, z);
        for (int i = 0; water != null && i < 100 + 70 * reach; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI, rim = Math.pow(random.nextDouble(), 0.4);
            double peak = reach * (0.3 + 0.7 * (1 - rim)) * (0.6 + 0.8 * random.nextDouble());
            double up = Math.sqrt(2 * GRAVITY * peak), life = up / GRAVITY + Math.sqrt(2 * (peak + ABOVE_GROUND) / GRAVITY);
            double out = reach * rim / life * DRAG_FIT, dx = Math.cos(angle), dz = Math.sin(angle);
            water.spawn(x + dx, y, z + dz, dx * out, up * DRAG_FIT, dz * out, (float) life,
                    0.2F + 0.4F * random.nextFloat() * random.nextFloat() + 0.02F * reach, random.nextFloat() * Mth.TWO_PI, 1, look);
        }
        ParticleEmitter mist = HitFxWorld.emitter(HitFxKind.SPRAY, x, y, z);
        for (int i = 0; mist != null && i < 8 * reach; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI, out = reach * random.nextDouble();
            mist.spawn(x, y, z, Math.cos(angle) * out, 2 + reach * 0.6 * random.nextDouble(), Math.sin(angle) * out,
                    0.5F + 0.5F * random.nextFloat(), 1.5F + 0.2F * reach, random.nextFloat() * Mth.TWO_PI, 1, look);
        }
        for (int i = 0; i < 5 * reach; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI, out = reach * Math.sqrt(random.nextDouble());
            double px = x + Math.cos(angle) * out, pz = z + Math.sin(angle) * out;
            OptionalDouble ground = EntityUtil.blockSurfaceY(level, new Vec3(px, y, pz), GROUND_DROP);
            ParticleEmitter foam = ground.isEmpty() ? null : HitFxWorld.emitter(HitFxKind.FOAM, px, ground.getAsDouble(), pz);
            if (foam != null) {
                foam.spawnDecal(px, ground.getAsDouble() + 0.02 + 0.01 * random.nextDouble(), pz, 0, 1, 0,
                        2 + 4 * random.nextFloat(), 0.8F + 1.2F * random.nextFloat(), random.nextFloat() * Mth.TWO_PI, look);
            }
        }
    }
}

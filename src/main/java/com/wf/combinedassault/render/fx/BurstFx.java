package com.wf.combinedassault.render.fx;

import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** Vanilla flash / flame / lava particles on GemRender, for one-shot bursts and trails. Velocities in blocks/tick. */
public final class BurstFx {
    private static final RandomSource RANDOM = RandomSource.create();

    private BurstFx() {
    }

    /** Vanilla firework flash: 4 ticks, side {@code size}. */
    public static void flash(ClientLevel level, double x, double y, double z, float size) {
        ParticleEmitter em = HitFxWorld.emitter(HitFxKind.FLASH, x, y, z);
        if (em != null) {
            em.spawn(x, y, z, 0, 0, 0, 0.2F, size, RANDOM.nextFloat() * Mth.TWO_PI, 1, ParticleLook.NONE);
        }
    }

    public static void flame(ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
        ParticleEmitter em = HitFxWorld.emitter(HitFxKind.FLAME, x, y, z);
        if (em != null) {
            float life = ((int) (8 / (RANDOM.nextFloat() * 0.8F + 0.2F)) + 4) / 20F;
            float size = 0.2F * (RANDOM.nextFloat() * 0.5F + 0.5F) * 2;
            em.spawn(x, y, z, vx * 20, vy * 20, vz * 20, life, size, 0, 1, ParticleLook.NONE);
        }
    }

    /** @param size blocks */
    public static void fire(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, float size) {
        ParticleEmitter em = HitFxWorld.emitter(HitFxKind.FIREBALL, x, y, z);
        if (em != null) {
            float life = 0.45F + RANDOM.nextFloat() * 0.65F;
            em.spawn(x, y, z, vx * 20, vy * 20, vz * 20, life, size * (0.6F + RANDOM.nextFloat() * 0.8F),
                    (RANDOM.nextFloat() - 0.5F) * 0.8F, 1, ParticleLook.NONE);
        }
    }

    /** Fireball of a blast {@code radius} blocks wide. */
    public static void fireball(ClientLevel level, double x, double y, double z, float radius) {
        float reach = Math.min(radius, 16);
        int count = Math.round(60 + 14 * reach);
        for (int i = 0; i < count; i++) {
            double angle = RANDOM.nextDouble() * Mth.TWO_PI, up = RANDOM.nextDouble(), out = Math.sqrt(1 - up * up);
            double speed = reach * 0.13 * Math.sqrt(RANDOM.nextDouble()), dx = Math.cos(angle) * out, dz = Math.sin(angle) * out;
            double from = reach * 0.3;
            fire(level, x + dx * from, y + 1 + up * from, z + dz * from, dx * speed, up * speed + 0.05, dz * speed,
                    1 + reach * 0.2F);
        }
        for (int i = 0; i < 2 * reach; i++) {
            lava(level, x, y + 0.5, z, RANDOM.nextGaussian() * 0.25, 0.2 + RANDOM.nextDouble() * 0.5, RANDOM.nextGaussian() * 0.25);
        }
    }

    /** {@code combinedassault:fire}: one tongue of {@link #fire}, 1.1 blocks; delta = velocity. Draws nothing itself. */
    public static final class Fire implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            fire(level, x, y, z, vx, vy, vz, 1.1F);
            return null;
        }
    }

    public static void lava(ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
        ParticleEmitter em = HitFxWorld.emitter(HitFxKind.LAVA, x, y, z);
        if (em != null) {
            float life = (int) (16 / (RANDOM.nextFloat() * 0.8F + 0.2F)) / 20F;
            float size = 0.2F * (RANDOM.nextFloat() * 2 + 0.2F) * 2;
            em.spawn(x, y, z, vx * 20, vy * 20, vz * 20, life, size, 0, 1, ParticleLook.NONE);
        }
    }
}

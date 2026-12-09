package com.wf.combinedassault.render.fx;

import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import net.minecraft.client.multiplayer.ClientLevel;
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

    public static void lava(ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
        ParticleEmitter em = HitFxWorld.emitter(HitFxKind.LAVA, x, y, z);
        if (em != null) {
            float life = (int) (16 / (RANDOM.nextFloat() * 0.8F + 0.2F)) / 20F;
            float size = 0.2F * (RANDOM.nextFloat() * 2 + 0.2F) * 2;
            em.spawn(x, y, z, vx * 20, vy * 20, vz * 20, life, size, 0, 1, ParticleLook.NONE);
        }
    }
}

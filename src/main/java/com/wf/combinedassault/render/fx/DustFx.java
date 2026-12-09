package com.wf.combinedassault.render.fx;

import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/** Track dust (sand, snow) and ground crumbs under wheels on GemRender. Velocities in blocks/tick, as the call sites. */
public final class DustFx {
    private static final RandomSource RANDOM = RandomSource.create();
    private static final HitFxKind[] SAND = {HitFxKind.SAND_0, HitFxKind.SAND_1, HitFxKind.SAND_2};
    /** Per-tick drag factor: discrete sum 1 / (1 - f) vs continuous -1 / ln f. */
    private static final float DRAG_FIT = -(float) Math.log(HitFxKind.DUST_DRAG) / (1 - HitFxKind.DUST_DRAG);

    private DustFx() {
    }

    /** {@code scale}: size multiplier over the 0.2-0.4 block base; {@code gravity}: vanilla particle gravity in [-0.12, 0], bucketed. */
    public static void sand(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, int rgb,
                            float scale, float gravity) {
        int bucket = Mth.clamp((int) (-gravity / 0.12F * SAND.length), 0, SAND.length - 1);
        ParticleEmitter em = HitFxWorld.emitter(SAND[bucket], x, y, z);
        if (em == null) {
            return;
        }
        float v = 20 * DRAG_FIT;
        float life = (70 + RANDOM.nextInt(70)) / 20F;
        float size = (0.2F + 0.2F * RANDOM.nextFloat()) * scale;
        em.spawn(x, y, z, vx * v, vy * v, vz * v, life, size, 0, 1, ParticleLook.lit(level, x, y + 1, z, rgb));
    }

    /** One crumb of {@code state}: random direction, vanilla terrain particle speed, life, size and gravity. */
    public static void crumb(ClientLevel level, double x, double y, double z, BlockPos pos, BlockState state) {
        ParticleEmitter em = HitFxWorld.emitter(HitFxKind.GROUND_CHIP, x, y, z);
        if (em == null) {
            return;
        }
        double dx = RANDOM.nextDouble() * 2 - 1, dy = RANDOM.nextDouble() * 2 - 1, dz = RANDOM.nextDouble() * 2 - 1;
        double speed = 20 * 0.4 * (RANDOM.nextFloat() + RANDOM.nextFloat() + 1) * 0.15 / Math.sqrt(dx * dx + dy * dy + dz * dz);
        float life = (int) (4 / (RANDOM.nextFloat() * 0.9F + 0.1F)) / 20F;
        float size = 1 + RANDOM.nextFloat();
        em.spawn(level, x, y, z, dx * speed, dy * speed, dz * speed, life, size, 0, 1, 0,
                ParticleLook.lit(level, x, y, z, ParticleLook.blockColour(level, pos, state)));
    }
}

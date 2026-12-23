package com.wf.combinedassault.render.gem;

import com.wf.combinedassault.render.fx.BurstFx;
import com.wf.combinedassault.render.particle.SmokeCloudOption;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.Blasts;
import com.wf.wflib.audio.api.client.Sounds;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/** Particles of an airframe breaking up ({@link Breakup}): fireball, burning trails, ground impacts. */
@OnlyIn(Dist.CLIENT)
final class ShredFx {

    private static final int FIRE_HOT = 0xFFB020;
    private static final int FIRE_RED = 0xFF5A10;
    private static final int EMBER = 0x401000;
    private static final int SOOT = 0x555555;
    private static final int SOOT_END = 0x101010;
    /** Blocks between trail puffs. */
    private static final double PUFF_SPACING = 0.55;
    /** Trail smoke starts this far behind the flame. */
    private static final float FLAME_TICKS = 3;
    private static final int TRAIL_SMOKE = 0x2E2623;

    private ShredFx() {
    }

    private static SmokeCloudOption cloud(int color, int end, float alpha, int life, float size, float endSize,
                                          float gravity) {
        return new SmokeCloudOption(true, color, end, alpha, 0f, life, size, endSize, gravity);
    }

    /** {@code radius}: half the airframe length. */
    static void burst(Level level, Vec3 centre, float radius) {
        var random = level.random;
        float scale = Math.clamp(radius / 5, 0.6f, 2.0f);
        BurstFx.flash((ClientLevel) level, centre.x, centre.y, centre.z, 14);
        int fire = 40 + (int) (radius * 6);
        for (int i = 0; i < fire; i++) {
            double dx = random.nextGaussian(), dy = Math.abs(random.nextGaussian()) * 0.7, dz = random.nextGaussian();
            double length = Math.max(1e-3, Math.sqrt(dx * dx + dy * dy + dz * dz));
            double speed = (0.05 + random.nextDouble() * 0.25) * scale;
            double reach = radius * 0.3 * random.nextDouble();
            level.addParticle(cloud(random.nextBoolean() ? FIRE_HOT : FIRE_RED, EMBER, 0.95f,
                            22 + random.nextInt(20), radius * 0.25f, radius * 0.7f, -0.004f), true,
                    centre.x + dx / length * reach, centre.y + dy / length * reach, centre.z + dz / length * reach,
                    dx / length * speed, dy / length * speed, dz / length * speed);
        }
        for (int i = 0; i < 50; i++) {
            BurstFx.flame((ClientLevel) level, centre.x, centre.y, centre.z,
                    random.nextGaussian() * 0.25 * scale, random.nextDouble() * 0.3 * scale,
                    random.nextGaussian() * 0.25 * scale);
        }
        for (int i = 0; i < 30; i++) {
            BurstFx.lava((ClientLevel) level, centre.x, centre.y, centre.z,
                    random.nextGaussian() * 0.2, random.nextDouble() * 0.35, random.nextGaussian() * 0.2);
        }
        for (int i = 0; i < 20; i++) {
            level.addParticle(cloud(0x3A3A3A, SOOT_END, 0.8f, 100 + random.nextInt(40), 2.0f, 5.0f, -0.003f), true,
                    centre.x + random.nextGaussian() * radius * 0.2, centre.y, centre.z + random.nextGaussian() * radius * 0.2,
                    random.nextGaussian() * 0.03, 0.1 + random.nextDouble() * 0.1, random.nextGaussian() * 0.03);
        }
    }

    /** {@code size}: section extent, blocks. */
    static void impact(Level level, Vec3 at, float size) {
        double x = at.x, y = at.y, z = at.z;
        var random = level.random;
        float s = Math.max(0.5f, Math.min(2.5f, size / 2));
        BurstFx.flash((ClientLevel) level, x, y, z, 14);
        int fire = 10 + (int) (size * 4);
        for (int i = 0; i < fire; i++) {
            level.addParticle(cloud(random.nextBoolean() ? FIRE_HOT : FIRE_RED, EMBER, 0.95f, 14 + random.nextInt(10),
                            0.6f * s, 1.6f * s, -0.003f), true, x, y, z,
                    random.nextGaussian() * 0.12 * s, 0.05 + random.nextDouble() * 0.15 * s, random.nextGaussian() * 0.12 * s);
        }
        for (int i = 0; i < 6; i++) {
            level.addParticle(cloud(0x3A3A3A, SOOT_END, 0.75f, 50 + random.nextInt(20), 1.0f * s, 3.0f * s, -0.003f),
                    true, x, y + 0.2, z, random.nextGaussian() * 0.04, 0.05 + random.nextDouble() * 0.06,
                    random.nextGaussian() * 0.04);
        }
        for (int i = 0; i < 12; i++) {
            BurstFx.lava((ClientLevel) level, x, y, z, random.nextGaussian() * 0.15, 0.1 + random.nextDouble() * 0.2,
                    random.nextGaussian() * 0.15);
        }
        long seed = Double.doubleToLongBits(x) * 31 + Double.doubleToLongBits(z);
        Sounds.at(size < 1.5f ? Blasts.small() : Blasts.large(Math.min(200, 90 + size * 30)), x, y, z,
                AudioCategory.EXPLOSIONS, seed);
    }

    /** A section tearing off: flash and fire puff at the seam. {@code size}: section extent, blocks. */
    static void snap(Level level, Vec3 at, float size) {
        var random = level.random;
        float s = Math.clamp(size / 4, 0.5f, 1.6f);
        BurstFx.flash((ClientLevel) level, at.x, at.y, at.z, 5 * s);
        for (int i = 0; i < 8; i++) {
            level.addParticle(cloud(i % 2 == 0 ? FIRE_HOT : FIRE_RED, SOOT_END, 0.95f, 16 + random.nextInt(14), 0.5f * s,
                            1.3f * s, -0.003f), true, at.x, at.y, at.z, random.nextGaussian() * 0.12,
                    random.nextGaussian() * 0.12, random.nextGaussian() * 0.12);
        }
    }

    /** Burning hole dragged {@code from -> to} in one tick: short flame, long black smoke starting behind it. */
    static void trail(Level level, Vec3 from, Vec3 to, Vector3f motion) {
        var random = level.random;
        int puffs = Math.clamp((int) Math.ceil(from.distanceTo(to) / PUFF_SPACING), 1, 6);
        for (int i = 0; i < puffs; i++) {
            Vec3 at = from.lerp(to, (i + random.nextFloat()) / puffs);
            level.addParticle(cloud(random.nextInt(4) == 0 ? FIRE_HOT : FIRE_RED, EMBER, 0.95f, 9 + random.nextInt(14),
                            0.4f + random.nextFloat() * 0.25f, 0.75f, -0.002f), true,
                    at.x + random.nextGaussian() * 0.12, at.y + random.nextGaussian() * 0.12,
                    at.z + random.nextGaussian() * 0.12, motion.x * 0.12, motion.y * 0.12, motion.z * 0.12);
            Vec3 behind = at.subtract(motion.x * FLAME_TICKS, motion.y * FLAME_TICKS, motion.z * FLAME_TICKS);
            level.addParticle(cloud(TRAIL_SMOKE, SOOT_END, 0.92f, 60 + random.nextInt(70), 0.5f + random.nextFloat() * 0.3f,
                            1.0f + random.nextFloat() * 0.8f, -0.002f), true,
                    behind.x + random.nextGaussian() * 0.2, behind.y + random.nextGaussian() * 0.2,
                    behind.z + random.nextGaussian() * 0.2, motion.x * 0.04, motion.y * 0.04, motion.z * 0.04);
        }
        BurstFx.flame((ClientLevel) level, to.x, to.y, to.z, motion.x * 0.5, motion.y * 0.5, motion.z * 0.5);
    }

    /** A section burning where it came to rest. */
    static void smoulder(Level level, Vec3 at, int age) {
        var random = level.random;
        if (age % 3 == 0) {
            level.addParticle(cloud(SOOT, SOOT_END, 0.7f, 60 + random.nextInt(40), 0.6f, 1.9f, -0.004f), true, at.x,
                    at.y + 0.3, at.z, random.nextGaussian() * 0.01, 0.05, random.nextGaussian() * 0.01);
        }
        BurstFx.flame((ClientLevel) level, at.x + random.nextGaussian() * 0.3, at.y + 0.1,
                at.z + random.nextGaussian() * 0.3, 0, 0.03, 0);
    }

    static void fragmentTrail(Level level, Vec3 at) {
        level.addParticle(cloud(SOOT, SOOT_END, 0.5f, 25, 0.25f, 0.6f, -0.002f), true, at.x, at.y, at.z, 0, 0.01, 0);
    }
}

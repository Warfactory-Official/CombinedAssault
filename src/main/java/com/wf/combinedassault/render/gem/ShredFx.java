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

/** Particles of an airframe breaking up ({@link VehicleShards}): fireball, smoke column, per-chunk burning trails. */
@OnlyIn(Dist.CLIENT)
final class ShredFx {

    private static final int FIRE_HOT = 0xFFB020;
    private static final int FIRE_RED = 0xFF5A10;
    private static final int EMBER = 0x401000;
    private static final int SOOT = 0x555555;
    private static final int SOOT_END = 0x101010;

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

    /** A chunk bursting on impact: fire puff, smoke, ember sparks, blast sound. {@code size}: chunk extent, blocks. */
    static void impact(Level level, double x, double y, double z, float size) {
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

    /** One tick of a burning chunk: soot trail, flames while young. {@code age} in ticks since the break-up. */
    static void chunkTrail(Level level, double x, double y, double z, double speed, int age) {
        var random = level.random;
        if (speed > 0.05 || age % 4 == 0) {
            level.addParticle(cloud(SOOT, SOOT_END, 0.7f, 50, 1.0f, 2.6f, -0.003f), true, x, y, z,
                    random.nextGaussian() * 0.01, 0.02, random.nextGaussian() * 0.01);
        }
        if (age < 80) {
            level.addParticle(cloud(FIRE_HOT, EMBER, 0.9f, 10, 0.9f, 0.4f, -0.002f), true, x, y, z, 0, 0.02, 0);
            BurstFx.flame((ClientLevel) level, x, y, z, random.nextGaussian() * 0.02, 0.02,
                    random.nextGaussian() * 0.02);
        }
    }

    /** A thrown fragment, young and moving: thin smoke. */
    static void fragmentTrail(Level level, double x, double y, double z) {
        level.addParticle(cloud(SOOT, SOOT_END, 0.5f, 25, 0.35f, 0.9f, -0.002f), true, x, y, z, 0, 0.01, 0);
    }
}

package com.wf.combinedassault.render.fx;

import com.wf.combinedassault.aircraft.EntityUtil;
import com.wf.gemrender.particle.DecalRing;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.gemrender.particle.ParticleStyle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.OptionalDouble;

/** Soot on the ground round a destroyed vehicle: blots on each column's own surface, thinning outward. Client thread. */
public final class ScorchFx {
    private static final int RING = 4096;
    private static final float LIFE_SECONDS = 180;
    /** Blots per square block of the spread. */
    private static final float DENSITY = 1.1f;
    /** Blocks, ground searched above and below the blast. */
    private static final double DROP = 2;

    private static final DecalRing MARKS = DecalRing.create("combinedassault:textures/particle/scorch.png",
            ParticleStyle.builder().build(), RING, DecalRing.Support.NOT_AIR, HitFxWorld.RECENTRE, HitFxWorld.REACH);

    private ScorchFx() {
    }

    /** Region ticks before the first mark: created lazily, the first mark would find no emitter. */
    public static void init() {
    }

    /** @param radius blocks, outermost blot */
    public static void burn(ClientLevel level, double x, double y, double z, float radius) {
        RandomSource random = level.random;
        int blots = (int) (Math.PI * radius * radius * DENSITY);
        for (int i = 0; i < blots; i++) {
            double out = Math.pow(random.nextDouble(), 0.65);
            double angle = random.nextDouble() * 2 * Math.PI;
            double px = x + Math.cos(angle) * out * radius, pz = z + Math.sin(angle) * out * radius;
            OptionalDouble ground = EntityUtil.blockSurfaceY(level, new Vec3(px, y, pz), DROP);
            if (ground.isEmpty()) {
                continue;
            }
            double py = ground.getAsDouble() + 0.002 + 0.004 * random.nextDouble();
            float size = (float) (3.6 - 2.6 * out) * (0.7f + 0.6f * random.nextFloat());
            MARKS.spawn(level, px, py, pz, 0, 1, 0, LIFE_SECONDS, size, (float) (random.nextDouble() * 2 * Math.PI),
                    ParticleLook.lit(level, px, py + 0.5, pz, ParticleLook.WHITE));
        }
    }
}

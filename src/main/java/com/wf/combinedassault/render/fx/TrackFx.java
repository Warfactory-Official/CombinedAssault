package com.wf.combinedassault.render.fx;

import com.wf.gemrender.particle.DecalRing;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.gemrender.particle.ParticleStyle;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/** Tread marks: {@link DecalRing}, linear fade over the whole life; mark over air => cleared. Client thread. */
public final class TrackFx {
    static final int RING = 16384;
    static final int LIFE_TICKS = 1200;

    static final DecalRing MARKS = DecalRing.create("combinedassault:textures/particle/track.png",
            ParticleStyle.builder().build(), RING, DecalRing.Support.NOT_AIR, HitFxWorld.RECENTRE, HitFxWorld.REACH);

    private TrackFx() {
    }

    /** Region ticks before the first mark: created lazily, the first mark would find no emitter. */
    public static void init() {
    }

    /** Provider for {@code combinedassault:track}: delta = (half extent, yaw degrees, -). Draws nothing itself. */
    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double size, double yaw, double unused) {
            mark(level, x, y, z, (float) size, (float) yaw);
            return null;
        }
    }

    /** Quad half extent {@code size}, rotated by vehicle yaw (degrees); texture orientation as the old sheet particle. */
    public static void mark(ClientLevel level, double x, double y, double z, float size, float yawDegrees) {
        float roll = Mth.HALF_PI - (float) Math.toRadians(yawDegrees);
        MARKS.spawn(level, x, y, z, 0, 1, 0, LIFE_TICKS / 20F, 2 * size, roll,
                ParticleLook.lit(level, x, y + 0.5, z, ParticleLook.WHITE));
    }
}

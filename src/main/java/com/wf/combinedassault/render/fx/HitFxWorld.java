package com.wf.combinedassault.render.fx;

import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleRegion;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/** One {@link ParticleRegion} of every {@link HitFxKind}. Client thread. */
public final class HitFxWorld {
    static final int RECENTRE = 512;
    static final int REACH = 1024;

    private static final ParticleRegion REGION = ParticleRegion.create(Arrays.stream(HitFxKind.values())
            .map(k -> new ParticleRegion.Kind(k.type, k::style, k::model, k.ring, k.rigid()))
            .toList(), RECENTRE, REACH);

    private HitFxWorld() {
    }

    @Nullable
    static ClientLevel currentLevel() {
        return REGION.level();
    }

    /** Null => no FX (no level, no Flywheel, out of reach). */
    @Nullable
    public static ParticleEmitter emitter(HitFxKind kind, double x, double y, double z) {
        return REGION.emitter(kind.ordinal(), x, y, z);
    }

    /** Region ticks from the first one. */
    static void init() {
    }
}

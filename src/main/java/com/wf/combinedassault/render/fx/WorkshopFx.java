package com.wf.combinedassault.render.fx;

import com.wf.gemrender.particle.LevelContactProbe;
import com.wf.gemrender.particle.ParticleLook;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Weld particles for other mods' machines. Client thread, once per tick per tool. */
@OnlyIn(Dist.CLIENT)
public final class WorkshopFx {

    private static final RandomSource RANDOM = RandomSource.create();

    private WorkshopFx() {
    }

    public static void weld(ClientLevel level, Vec3 at, Vec3 normal) {
        HitFx.flash(at, 0.16F + 0.1F * RANDOM.nextFloat());
        HitFx.burst(HitFxKind.SPARK, LevelContactProbe.of(level), at, normal, 3 + RANDOM.nextInt(3), 1.5F, 4.5F, 0.8F, 0.55F,
                ParticleLook.NONE);
    }
}

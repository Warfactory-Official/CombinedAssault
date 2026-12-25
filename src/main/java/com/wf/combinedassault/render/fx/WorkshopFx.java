package com.wf.combinedassault.render.fx;

import com.wf.gemrender.particle.LevelContactProbe;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Weld and spray-gun particles for other mods' machines. Client thread, once per tick per tool. */
@OnlyIn(Dist.CLIENT)
public final class WorkshopFx {

    private static final RandomSource RANDOM = RandomSource.create();

    private WorkshopFx() {
    }

    public static void weld(ClientLevel level, Vec3 at, Vec3 normal) {
        HitFx.flash(at, 0.16F + 0.1F * RANDOM.nextFloat());
        HitFx.burst(HitFxKind.SPARK, LevelContactProbe.of(level), at, normal, 3 + RANDOM.nextInt(3), 1.5F, 4.5F, 0.8F, 0.55F,
                ParticleLook.NONE);
        if (RANDOM.nextInt(5) == 0) {
            HitFx.puffs(HitFxKind.SMOKE, at, normal, 1, 0.35F, HitFx.look(level, at, 0xB4B4B0));
        }
    }

    /** @param flow from the nozzle to the surface */
    public static void spray(ClientLevel level, Vec3 nozzle, Vec3 flow, int rgb) {
        ParticleEmitter em = HitFxWorld.emitter(HitFxKind.DUST, nozzle.x, nozzle.y, nozzle.z);
        if (em == null) {
            return;
        }
        int look = HitFx.look(level, nozzle, FastColor.ARGB32.lerp(0.55F, rgb, 0xFFFFFF));
        for (int i = 0; i < 4; i++) {
            Vec3 v = flow.scale(2.6 + RANDOM.nextFloat()).add(RANDOM.nextGaussian() * 0.55, RANDOM.nextGaussian() * 0.55,
                    RANDOM.nextGaussian() * 0.55);
            em.spawn(nozzle.x, nozzle.y, nozzle.z, v.x, v.y, v.z, 0.25F + 0.2F * RANDOM.nextFloat(),
                    0.5F + 0.3F * RANDOM.nextFloat(), RANDOM.nextFloat() * HitFx.TAU, 0.6F, look);
        }
    }
}

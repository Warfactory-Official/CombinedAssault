package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.rail.RailSounds;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.client.Sounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Smoke and the four beats a wheel turn of a steam locomotive. Client only. */
final class Exhaust {

    /** Chimney, in the car's frame. */
    private static final Vec3 CHIMNEY = new Vec3(0, 4.15, 4.55);
    /** Quarter turn of a driving wheel, m. */
    private static final double BEAT = Math.PI * 0.66 / 2;
    /** Above this the beats run together, ticks. */
    private static final int CLOSEST = 3;

    private final RailCar car;
    private long beats;
    private int since;

    Exhaust(RailCar car) {
        this.car = car;
    }

    void tick() {
        Level level = car.level();
        Vec3 at = car.position().add(car.relativeRotDirection(CHIMNEY, false));
        Vec3 drift = car.getDeltaMovement().scale(0.3);
        float work = car.throttle();
        since++;
        long now = (long) Math.floor(car.rolled(1) / BEAT);
        if (now != beats && since >= CLOSEST) {
            if (work > 0) {
                Sounds.at(RailSounds.CHUFF.withVolume(0.3F + 0.7F * work), at.x, at.y, at.z, AudioCategory.VEHICLES, now);
                for (int i = 0; i < 2 + 4 * work; i++) {
                    level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, at.x, at.y, at.z, drift.x, 0.12 + 0.1 * work, drift.z);
                }
            }
            since = 0;
        }
        beats = now;
        if (car.isEngineOn() && car.rawEnergy() > 0 && car.tickCount % (work > 0 ? 1 : 8) == 0) {
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, at.x, at.y, at.z, drift.x, 0.05, drift.z);
        }
    }
}

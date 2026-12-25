package com.wf.combinedassault.vehicle.audio;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.EngineSound;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.audio.api.client.Emitter;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.function.Supplier;

/** One loop on a hull point or any other, gain slewed by {@code fade} per tick; owner ticks it every client tick. */
@OnlyIn(Dist.CLIENT)
public final class HullLoop {
    private final SoundSpec spec;
    private final AudioCategory category;
    private final float fade;
    private Emitter emitter;
    private float gain;

    public HullLoop(SoundSpec spec, AudioCategory category, float fade) {
        this.spec = spec;
        this.category = category;
        this.fade = fade;
    }

    /** {@code offset}: vehicle-local. */
    public void tick(AbstractVehicle vehicle, Vec3 offset, boolean on, float pitchScale) {
        tick(vehicle, offset, on ? 1F : 0F, pitchScale);
    }

    /** {@code level}: gain to slew toward, 0..1. */
    public void tick(AbstractVehicle vehicle, Vec3 offset, float level, float pitchScale) {
        if (wakes(level, vehicle.position())) {
            start(() -> vehicle.isRemoved() ? null : vehicle.relativeRotPos(vehicle.position().add(offset), false), pitchScale);
        }
        hold(pitchScale);
    }

    /** {@code from}: world, now; {@code at}: null => stop. */
    public void tick(Vec3 from, Supplier<Vec3> at, float level, float pitchScale) {
        if (wakes(level, from)) {
            start(at, pitchScale);
        }
        hold(pitchScale);
    }

    private boolean wakes(float level, Vec3 from) {
        gain += Math.clamp(level - gain, -fade, fade);
        if (emitter != null && (emitter.isStopped() || gain <= EngineSound.SILENT)) {
            emitter.end();
            emitter = null;
        }
        return emitter == null && gain > EngineSound.SILENT
                && Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(from) < spec.range();
    }

    private void start(Supplier<Vec3> at, float pitchScale) {
        emitter = Emitter.tracking(spec, category, at, true);
        hold(pitchScale);
        emitter.refresh();
        Minecraft.getInstance().getSoundManager().play(emitter);
    }

    private void hold(float pitchScale) {
        if (emitter != null) {
            emitter.setLevel(gain);
            emitter.setPitchScale(pitchScale);
        }
    }

    public void stop() {
        if (emitter != null) {
            emitter.end();
            emitter = null;
        }
        gain = 0;
    }
}

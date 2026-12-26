package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.RailSounds;
import com.wf.combinedassault.rail.station.Charging;
import com.wf.combinedassault.rail.station.Hoisting;
import com.wf.combinedassault.rail.station.Hosing;
import com.wf.combinedassault.rail.station.Lifting;
import com.wf.combinedassault.rail.station.Loading;
import com.wf.combinedassault.rail.station.StationMachine;
import com.wf.combinedassault.rail.station.Unloading;
import com.wf.combinedassault.vehicle.audio.HullLoop;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Motors, chains, pump and pouring of one machine. Never keeps the machine. */
public final class StationAudio {

    private static final Map<BlockEntity, StationAudio> ALL = new WeakHashMap<>();
    /** Ticks without {@link #tick}: the machine is gone. */
    private static final int GONE = 10;
    private static final float FADE = 0.12F;

    private final class Loop {

        private final HullLoop loop;
        private Vec3 at;

        private Loop(SoundSpec spec) {
            loop = new HullLoop(spec, AudioCategory.VEHICLES, FADE);
        }

        private void play(Vec3 at, float level, float pitch) {
            this.at = at;
            loop.tick(at, () -> clock() - ticked > GONE ? null : this.at, level, pitch);
        }
    }

    private final List<Loop> loops = new ArrayList<>();
    private long ticked;

    private StationAudio(SoundSpec... specs) {
        for (SoundSpec spec : specs) {
            loops.add(new Loop(spec));
        }
    }

    private static long clock() {
        return Minecraft.getInstance().level == null ? Long.MAX_VALUE : Minecraft.getInstance().level.getGameTime();
    }

    /** Every client tick of the machine, assembled or not. */
    public static <T extends BlockEntity> void tick(T machine) {
        if (machine instanceof StationMachine station) {
            StationAudio audio = ALL.computeIfAbsent(machine, any -> of(station));
            audio.ticked = clock();
            audio.play(station, station.assembled() ? 1 : 0);
        }
    }

    private static StationAudio of(StationMachine station) {
        return switch (station) {
            case Loading.Machine loader -> new StationAudio(RailSounds.LOADER_LIFT, RailSounds.ORE_POUR);
            case Unloading.Machine unloader -> new StationAudio(RailSounds.CRANE_TRAVEL, RailSounds.CRANE_HOIST);
            case Hosing.Machine fluid -> new StationAudio(RailSounds.PUMP);
            case Charging.Machine charger -> new StationAudio(RailSounds.CHARGE, RailSounds.CRANE_HOIST);
            case Lifting.Machine crane -> new StationAudio(RailSounds.CRANE_TRAVEL, RailSounds.CRANE_HOIST);
            case Hoisting.Machine shop -> new StationAudio(RailSounds.CRANE_TRAVEL, RailSounds.CRANE_HOIST);
            default -> new StationAudio();
        };
    }

    private void play(StationMachine station, float on) {
        Vec3 middle = station.middle();
        Direction lift = station.lift();
        switch (station) {
            case Loading.Machine loader -> {
                Loading loading = loader.loading();
                loops.get(0).play(middle.relative(lift, 3).add(0, 4, 0), loading.chute(1) > 0 ? on : 0, 1);
                loops.get(1).play(new Vec3(middle.x, loading.surface(), middle.z), loading.pouring() ? on : 0, 1);
            }
            case Unloading.Machine unloader -> {
                Unloading grab = unloader.unloading();
                Vec3 at = middle.relative(lift, grab.travel(1) * Unloading.TRAVEL).add(0, 9, 0);
                float way = Math.abs(grab.travel(1) - grab.travel(0)) * Unloading.TRAVEL, rope = Math.abs(grab.lowered(1) - grab.lowered(0)) * Unloading.DEPTH;
                motor(loops.get(0), at, on * Math.min(1, way / 0.2F));
                motor(loops.get(1), at, on * Math.min(1, rope / 0.16F));
            }
            case Hosing.Machine fluid -> loops.get(0).play(middle.relative(lift, 3).add(0, 1, 0), fluid.hosing().pumping() ? on : 0, 1);
            case Charging.Machine charger -> {
                Charging charging = charger.charging();
                loops.get(0).play(middle.relative(lift, 4.5).add(0, 3, 0), charging.flowing() ? on : 0, 1);
                loops.get(1).play(middle.add(0, 8, 0), charging.moving() ? 0.4F * on : 0, 1.2F);
            }
            case Lifting.Machine crane -> {
                Lifting lifting = crane.lifting();
                Vec3 at = middle.relative(lift, lifting.at(Lifting.TROLLEY)).relative(lift.getClockWise(), lifting.at(Lifting.BRIDGE)).add(0, 11, 0);
                motor(loops.get(0), at, on * Math.max(lifting.rate(Lifting.BRIDGE), lifting.rate(Lifting.TROLLEY)));
                motor(loops.get(1), at, on * lifting.rate(Lifting.HOIST));
            }
            case Hoisting.Machine shop -> {
                Hoisting hoisting = shop.hoisting();
                Vec3 at = middle.relative(lift, hoisting.at(Hoisting.TROLLEY, 1)).add(0, 12, 0);
                motor(loops.get(0), at, on * Math.max(hoisting.rate(Hoisting.SPREAD), hoisting.rate(Hoisting.TROLLEY)));
                motor(loops.get(1), at, on * hoisting.rate(Hoisting.HOIST));
            }
            default -> {
            }
        }
    }

    private static void motor(Loop loop, Vec3 at, float rate) {
        loop.play(at, rate > 0.02F ? 0.35F + 0.65F * rate : 0, 0.7F + 0.3F * rate);
    }
}

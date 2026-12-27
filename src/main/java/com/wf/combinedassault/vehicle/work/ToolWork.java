package com.wf.combinedassault.vehicle.work;

import com.wf.wflib.probe.api.ProbeJobs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;

/** Server: timed probe actions done with a tool in view, told to everyone watching the player ({@link ServerToolWork}). */
public final class ToolWork {

    private static final Map<UUID, Job> JOBS = new HashMap<>();

    private static final class Job {
        final ServerPlayer player;
        final ServerToolWork start;
        final IntConsumer tick;
        int elapsed;

        Job(ServerPlayer player, ServerToolWork start, IntConsumer tick) {
            this.player = player;
            this.start = start;
            this.tick = tick;
        }
    }

    private ToolWork() {
    }

    /** From {@code TimedEntity.ticks} about to return > 0. {@code tick}: elapsed ticks from 1, while the action runs. */
    public static void begin(ServerPlayer player, Entity target, ResourceLocation action, int arg, IntConsumer tick) {
        Job job = new Job(player, new ServerToolWork(player.getId(), target.getId(), action, arg, true), tick);
        JOBS.put(player.getUUID(), job);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, job.start);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Job> it = JOBS.values().iterator(); it.hasNext(); ) {
            Job job = it.next();
            if (ProbeJobs.busy(job.player)) {
                job.tick.accept(++job.elapsed);
            } else {
                it.remove();
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(job.player, job.start.ended());
            }
        }
    }
}

package com.wf.combinedassault.vehicle.work.client;

import com.wf.combinedassault.vehicle.work.ServerToolWork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Client: who is at work with a tool ({@link ServerToolWork}), and the per-tick effect of each action. */
public final class ToolWorkers {

    @FunctionalInterface
    public interface Effect {
        void tick(Player worker, Entity target, int arg, int elapsed);
    }

    private static final class Work {
        final ServerToolWork start;
        int elapsed;

        Work(ServerToolWork start) {
            this.start = start;
        }
    }

    private static final Map<Integer, Work> WORKERS = new HashMap<>();
    private static final Map<ResourceLocation, Effect> EFFECTS = new HashMap<>();

    private ToolWorkers() {
    }

    public static void effect(ResourceLocation action, Effect effect) {
        EFFECTS.put(action, effect);
    }

    public static void accept(ServerToolWork message) {
        if (!message.on()) {
            WORKERS.remove(message.player());
            return;
        }
        WORKERS.put(message.player(), new Work(message));
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.player.getId() == message.player()) {
            // Key still down when the work ends => vanilla re-clicks, last item used up => boards the vehicle.
            minecraft.options.keyUse.setDown(false);
        }
    }

    public static boolean working(LocalPlayer player, ResourceLocation action) {
        Work work = WORKERS.get(player.getId());
        return work != null && work.start.action().equals(action);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            WORKERS.clear();
            return;
        }
        for (Iterator<Work> it = WORKERS.values().iterator(); it.hasNext(); ) {
            Work work = it.next();
            Entity target = level.getEntity(work.start.target());
            if (!(level.getEntity(work.start.player()) instanceof Player worker) || target == null) {
                it.remove();
                continue;
            }
            Effect effect = EFFECTS.get(work.start.action());
            if (effect != null) {
                effect.tick(worker, target, work.start.arg(), work.elapsed);
            }
            work.elapsed++;
        }
    }
}

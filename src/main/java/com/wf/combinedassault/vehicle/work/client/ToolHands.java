package com.wf.combinedassault.vehicle.work.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.wflib.view.api.HandClip;
import com.wf.wflib.view.api.HandClipView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * First-person tool: clips {@code hands/<name>_draw}, {@code _idle} and a work clip whose {@code [open, close]} loops while the work lasts.
 * Shown while held, and while worked with from the inventory.
 */
public final class ToolHands {

    private static final float BACK_OUT = 1.5f, HURRY = 2.5f;
    /** s without a hand render => tool was put away. */
    private static final float AWAY = 1;

    private static final List<ToolHands> TOOLS = new ArrayList<>();
    private static ToolHands shown;
    private static HandClip clip;
    private static float time;
    private static float last = Float.NEGATIVE_INFINITY;
    private static boolean closing;

    private final String name, action;
    private final float open, close;
    /** Work clip ends with the tool out of view. */
    private final boolean leaves;
    private final Predicate<ItemStack> item;
    private final Predicate<LocalPlayer> working;
    private final HandClipView.Prop[] props;
    private HandClip draw, idle, work;

    /** {@code models}: prop track, glb name pairs. */
    private ToolHands(String name, String action, float open, float close, boolean leaves, Predicate<ItemStack> item,
                      Predicate<LocalPlayer> working, String... models) {
        this.name = name;
        this.action = action;
        this.open = open;
        this.close = close;
        this.leaves = leaves;
        this.item = item;
        this.working = working;
        this.props = new HandClipView.Prop[models.length / 2];
        Arrays.setAll(props, i -> new HandClipView.Prop(models[2 * i], CombinedAssault.modLocation("models/item/" + models[2 * i + 1] + ".glb")));
    }

    /** Mod construction. */
    public static void register(String name, String action, float open, float close, boolean leaves, Predicate<ItemStack> item,
                                Predicate<LocalPlayer> working, String... models) {
        TOOLS.add(new ToolHands(name, action, open, close, leaves, item, working, models));
    }

    public static void load(ResourceManager resources) {
        for (ToolHands tool : TOOLS) {
            tool.draw = tool.clip(resources, "draw");
            tool.idle = tool.clip(resources, "idle");
            tool.work = tool.clip(resources, tool.action);
        }
        shown = null;
    }

    private HandClip clip(ResourceManager resources, String clip) {
        return HandClip.load(resources, CombinedAssault.modLocation("hands/" + name + "_" + clip + ".json"));
    }

    @SubscribeEvent
    public static void hands(RenderHandEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        float now = (player.tickCount + event.getPartialTick()) / 20;
        float dt = now - last;
        last = now;
        if (dt < 0 || dt > AWAY) {
            shown = null;
            dt = 0;
        }
        ToolHands wanted = wanted(player);
        if (shown == null || wanted != null && wanted != shown) {
            shown = wanted;
            if (shown == null) {
                return;
            }
            play(shown.draw);
        } else {
            shown.advance(dt, shown.working.test(player), shown.item.test(player.getMainHandItem()));
            if (shown == null) {
                return;
            }
        }
        HandClipView.render(event, player, clip, time, shown.props);
    }

    private static ToolHands wanted(LocalPlayer player) {
        for (ToolHands tool : TOOLS) {
            if (tool.working.test(player)) {
                return tool;
            }
        }
        for (ToolHands tool : TOOLS) {
            if (tool.item.test(player.getMainHandItem())) {
                return tool;
            }
        }
        return null;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (shown == null || player == null || !Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            return;
        }
        float since = (float) (player.tickCount + event.getPartialTick()) / 20 - last;
        if (since >= 0 && since <= AWAY) {
            HandClipView.camera(event, clip, time);
        }
    }

    private static void play(HandClip next) {
        clip = next;
        time = 0;
        closing = false;
    }

    private void advance(float dt, boolean working, boolean held) {
        if (clip == work) {
            work(dt, working, held);
            return;
        }
        if (!working && !held) {
            if (clip != draw) {
                clip = draw;
                time = draw.duration;
            }
            time -= dt;
            if (time <= 0) {
                shown = null;
            }
            return;
        }
        time += clip == draw && working ? dt * HURRY : dt;
        if (working && (clip == idle || time >= clip.duration)) {
            play(work);
        } else if (time >= clip.duration) {
            time -= clip.duration;
            clip = idle;
        }
    }

    private void work(float dt, boolean working, boolean held) {
        closing |= !working && time >= open;
        if (closing) {
            time += time < close ? dt * HURRY : dt;
        } else if (working) {
            time += dt;
            if (time >= close) {
                time -= close - open;
            }
        } else {
            time -= dt * BACK_OUT;
        }
        if (time >= work.duration && leaves) {
            if (held) {
                play(draw);
            } else {
                shown = null;
            }
        } else if (!working && time <= 0 || time >= work.duration) {
            play(idle);
        }
    }
}

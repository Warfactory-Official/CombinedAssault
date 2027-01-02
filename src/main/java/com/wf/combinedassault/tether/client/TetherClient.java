package com.wf.combinedassault.tether.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.wf.combinedassault.render.gem.VehicleLines;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.tether.Tether;
import com.wf.combinedassault.tether.TetherBoardMessage;
import com.wf.combinedassault.tether.TetherHold;
import com.wf.wflib.core.api.client.KeyContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** The local player's end of the rope and the reel key. */
@OnlyIn(Dist.CLIENT)
public final class TetherClient {

    public static final KeyMapping REEL = new KeyMapping("key.combinedassault.tether_reel.desc", KeyContext.HANDS,
            KeyModifier.NONE, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, "key.category.combinedassault");
    private static final int BOARD_EVERY = 5;

    @Nullable
    private static RocketVehicle ship;
    private static TetherHold hold;

    private TetherClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, event -> event.register(REEL));
        VehicleLines.register(TetherLines::of);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (mc.isPaused()) {
            return;
        }
        RocketVehicle now = player == null || player.isPassenger() ? null : shipOf(mc, player);
        if (now != ship) {
            ship = now;
            hold = new TetherHold();
        }
        if (ship == null) {
            return;
        }
        boolean reeling = REEL.isDown();
        hold.tick(player, Tether.anchor(ship, 1), reeling);
        if (reeling && player.tickCount % BOARD_EVERY == 0
                && Tether.anchor(ship, 1).distanceTo(Tether.waist(player, 1)) <= Tether.BOARD_REACH) {
            PacketDistributor.sendToServer(new TetherBoardMessage(ship.getId()));
        }
    }

    @Nullable
    private static RocketVehicle shipOf(Minecraft mc, LocalPlayer player) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof RocketVehicle rocket && Tether.holds(rocket, player.getId())) {
                return rocket;
            }
        }
        return null;
    }
}

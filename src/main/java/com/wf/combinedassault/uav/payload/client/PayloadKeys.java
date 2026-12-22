package com.wf.combinedassault.uav.payload.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import com.wf.wflib.core.api.client.KeyContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/** No keybind for firing: reuses the host's vehicle-shoot key, so rebinding shoot rebinds detonate too. */
public final class PayloadKeys {

    public static final KeyMapping ARM_PAYLOAD = new KeyMapping(
            "key.combinedassault.arm_payload.desc",
            KeyContext.CREW,
            KeyModifier.NONE,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_5,
            "key.category.combinedassault");

    public static final KeyMapping RADIO_STATION = new KeyMapping(
            "key.combinedassault.radio_station.desc",
            KeyContext.CREW,
            KeyModifier.NONE,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "key.category.combinedassault");

    private PayloadKeys() {
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(ARM_PAYLOAD);
        event.register(RADIO_STATION);
    }

}

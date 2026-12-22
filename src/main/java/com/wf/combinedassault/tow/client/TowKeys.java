package com.wf.combinedassault.tow.client;

import com.wf.wflib.core.api.client.KeyContext;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/** Toggle (driver can't name hitches one-handed); server works out the rest. */
public final class TowKeys {

    public static final KeyMapping TOGGLE_COUPLING = new KeyMapping(
            "key.combinedassault.tow_couple.desc",
            KeyContext.CREW,
            KeyModifier.NONE,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_UNKNOWN,
            "key.category.combinedassault");

    private TowKeys() {
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_COUPLING);
    }

}

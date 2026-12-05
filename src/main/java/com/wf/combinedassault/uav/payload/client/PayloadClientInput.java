package com.wf.combinedassault.uav.payload.client;

import com.wf.combinedassault.uav.payload.PayloadTypes;
import com.wf.combinedassault.uav.payload.PayloadUnit;
import com.wf.combinedassault.uav.payload.net.PayloadTriggerMessage;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.client.VehicleKeys;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.message.ClientVehicleCommand;
import com.wf.combinedassault.vehicle.message.VehicleCommand;
import com.wf.wflib.radio.api.client.RadioClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Arm rides the host's vehicle-action packet (hardpoint is a switchable unit); fire needed one of its own. */
public final class PayloadClientInput {

    private PayloadClientInput() {
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        handle(event.getKey(), event.getScanCode(), event.getAction());
    }

    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        handle(event.getButton(), 0, event.getAction());
    }

    private static void handle(int key, int scanCode, int action) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (action != GLFW.GLFW_PRESS || player == null || player.isSpectator() || mc.screen != null) {
            return;
        }
        if (!LocalVehiclePlayer.instance().onVehicle()) {
            return;
        }
        AbstractVehicle vehicle = LocalVehiclePlayer.instance().vehicle;
        if (matches(PayloadKeys.RADIO_STATION, key, scanCode)) {
            RadioClient.cycle(vehicle, 1);
            return;
        }
        PayloadUnit hardpoint = PayloadUnit.on(vehicle);
        if (hardpoint == null || !hardpoint.isLoaded()) {
            return;
        }
        if (matches(PayloadKeys.ARM_PAYLOAD, key, scanCode)) {
            ClientVehicleCommand.send(vehicle, new VehicleCommand.TogglePart(hardpoint.getIndex()));
        } else if (hardpoint.isArmed() && matches(VehicleKeys.MAIN_WEAPON_SHOOT, key, scanCode)) {
            PacketDistributor.sendToServer(new PayloadTriggerMessage(vehicle.getId(), false));
        } else if (hardpoint.isArmed() && hardpoint.payloadType() == PayloadTypes.WARHEAD
                && matches(VehicleKeys.SECONDARY_WEAPON_SHOOT, key, scanCode)) {
            PacketDistributor.sendToServer(new PayloadTriggerMessage(vehicle.getId(), true));
        }
    }

    private static boolean matches(KeyMapping mapping, int key, int scanCode) {
        return mapping.matches(key, scanCode) || mapping.matchesMouse(key);
    }

}

package com.wf.combinedassault.crane.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.crane.BoomCrane;
import com.wf.combinedassault.crane.BoomCraneMessage;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.control.InputHandler;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiHud;
import com.wf.wflib.ui.api.UiInstance;
import com.wf.wflib.ui.api.UiLayouts;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.stream.Collectors;

import static com.wf.combinedassault.vehicle.client.VehicleKeys.*;

/** Keys and panel of the player in a boom crane's operator seat. */
public final class BoomCraneControl {

    private static final Subject<BoomCrane> CRANE = Subject.register("boom_crane", BoomCrane.class, BoomCraneControl::worked);
    private static final int REPEAT = 5;

    private static UiInstance panel;
    private static byte slew, luff, extend, hoist;

    private BoomCraneControl() {
    }

    public static void register() {
        Signals.num(CRANE, "tonnes", crane -> crane.mass() / 1000);
        Signals.num(CRANE, "most", crane -> crane.capacity(crane.pose(1)) / 1000);
        Signals.num(CRANE, "reach", BoomCrane::reach);
        Signals.num(CRANE, "used", crane -> crane.mass() / Math.max(1, crane.capacity(crane.pose(1))));
        Signals.num(CRANE, "angle", crane -> crane.pose(1).luff());
        Signals.num(CRANE, "rope", crane -> crane.pose(1).rope());
        Signals.num(CRANE, "length", BoomCrane::length);
        Signals.num(CRANE, "legs", BoomCrane::legs);
        Signals.num(CRANE, "roll", crane -> crane.lean().x);
        Signals.num(CRANE, "pitch", crane -> crane.lean().y);
        Signals.bool(CRANE, "supported", BoomCrane::supported);
        Signals.bool(CRANE, "telescopes", crane -> crane.data().telescope != null);
        Signals.text(CRANE, "slew_keys", 24, crane -> names(LEFT, RIGHT));
        Signals.text(CRANE, "luff_keys", 24, crane -> names(BACKWARD, FORWARD));
        Signals.text(CRANE, "hoist_keys", 24, crane -> names(UP, DOWN));
        Signals.text(CRANE, "extend_keys", 24, crane -> names(FUNCTIONAL_UP, FUNCTIONAL_DOWN));
        Signals.text(CRANE, "grab_key", 24, crane -> names(SWITCH_AMMO));
        Signals.text(CRANE, "rig_key", 24, crane -> names(TOGGLE_LANDING_GEAR));
        UiHud.addSource(UiHud.Layer.MAIN, CombinedAssault.modLocation("boom_crane"), 1, out -> {
            if (worked() == null) {
                return;
            }
            if (panel == null || !panel.current()) {
                panel = UiLayouts.get(CombinedAssault.modLocation("boom_crane")).instantiate();
            }
            out.add(panel);
        });
    }

    private static String names(KeyMapping... keys) {
        return Arrays.stream(keys).map(key -> key.getTranslatedKeyMessage().getString()).collect(Collectors.joining(" / "));
    }

    @Nullable
    private static BoomCrane worked() {
        LocalVehiclePlayer local = LocalVehiclePlayer.instance();
        BoomCrane crane = local.onVehicle() ? local.vehicle.crane() : null;
        return crane != null && crane.worksIt(local.getPlayer()) ? crane : null;
    }

    public static void tick(AbstractVehicle vehicle, LocalPlayer player) {
        if (vehicle.crane() == null || !vehicle.crane().worksIt(player)) {
            return;
        }
        byte s = way(RIGHT, LEFT), l = way(BACKWARD, FORWARD), e = way(FUNCTIONAL_UP, FUNCTIONAL_DOWN), h = way(UP, DOWN);
        boolean held = (s | l | e | h) != 0;
        if (s != slew || l != luff || e != extend || h != hoist || held && player.tickCount % REPEAT == 0) {
            slew = s;
            luff = l;
            extend = e;
            hoist = h;
            send(vehicle, BoomCraneMessage.STEER);
        }
    }

    /** False: no key of the crane's. */
    public static boolean press(AbstractVehicle vehicle, LocalPlayer player, int key, int scanCode) {
        if (vehicle.crane() == null || !vehicle.crane().worksIt(player)) {
            return false;
        }
        if (InputHandler.matchesKey(SWITCH_AMMO, key, scanCode)) {
            send(vehicle, BoomCraneMessage.GRAB);
            return true;
        }
        if (InputHandler.matchesKey(TOGGLE_LANDING_GEAR, key, scanCode)) {
            send(vehicle, BoomCraneMessage.OUTRIGGERS);
            return true;
        }
        return false;
    }

    private static void send(AbstractVehicle vehicle, byte act) {
        PacketDistributor.sendToServer(new BoomCraneMessage(vehicle.getId(), slew, luff, extend, hoist, act));
    }

    private static byte way(KeyMapping more, KeyMapping less) {
        return (byte) ((more.isDown() ? 1 : 0) - (less.isDown() ? 1 : 0));
    }
}

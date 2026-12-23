package com.wf.combinedassault.hud;

import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.client.VehicleKeys;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.wflib.ui.api.Signals;

import java.util.ArrayList;
import java.util.List;

import static com.wf.combinedassault.hud.HudSubjects.*;

/** HUD parts shown only for a while, or only while they say something. */
final class HudReveal {
    private static final long CONTROLS_NS = 8_000_000_000L;
    private static final long WEAPONS_NS = 2_500_000_000L;

    private static final List<HudCache.SystemCell> HURT = new ArrayList<>();
    private static AbstractVehicle.Seat seat;
    private static AbstractVehicleWeapon<?> primary;
    private static AbstractVehicleWeapon<?> secondary;
    private static long controlsUntil = System.nanoTime();
    private static long weaponsUntil = System.nanoTime();

    private HudReveal() {
    }

    static void register() {
        Signals.bool(LOCAL, "controls", l -> VehicleKeys.SHOW_CONTROLS.isDown() || System.nanoTime() - controlsUntil < 0);
        Signals.bool(LOCAL, "weapon_switched", l -> System.nanoTime() - weaponsUntil < 0);
        Signals.bool(SEAT, "mine", s -> s == LocalVehiclePlayer.instance().seat);
        Signals.bool(VEHICLE, "radio_on", v -> !v.radioStation().isEmpty());
        Signals.items(VEHICLE, "hurt_systems", HudReveal::hurt, SYSTEM);
    }

    static void refresh(AbstractVehicle.Seat own, AbstractVehicleWeapon<?> main, AbstractVehicleWeapon<?> second) {
        long now = System.nanoTime();
        if (own != seat) {
            seat = own;
            controlsUntil = now + CONTROLS_NS;
        }
        if (main != primary || second != secondary) {
            primary = main;
            secondary = second;
            weaponsUntil = now + WEAPONS_NS;
        }
    }

    private static List<HudCache.SystemCell> hurt(AbstractVehicle vehicle) {
        HURT.clear();
        List<HudCache.SystemCell> all = HudCache.systems(vehicle);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).state() > 0) {
                HURT.add(all.get(i));
            }
        }
        return HURT;
    }
}

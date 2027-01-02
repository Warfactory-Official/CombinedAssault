package com.wf.combinedassault.rocket.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.hud.CaHudPresets;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.rocket.flight.Guide;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import net.minecraft.client.Minecraft;

/** Readings of the rocket a desk operator or a crew flies. */
public final class RocketHud {

    static final Subject<RocketVehicle> ROCKET = Subject.register("ca_rocket", RocketVehicle.class, RocketHud::flown);
    /** Press that lights the upper stage. */
    private static final int UPPER = 3;

    private RocketHud() {
    }

    public static void register() {
        Signals.num(ROCKET, "speed", r -> Math.hypot(r.climb(), r.flat()));
        Signals.num(ROCKET, "climb", RocketVehicle::climb);
        Signals.num(ROCKET, "height", RocketVehicle::height);
        Signals.num(ROCKET, "tilt", RocketVehicle::tilt);
        Signals.num(ROCKET, "aim", r -> Guide.tilt(r.height(), r.climb(), r.presses() >= UPPER));
        Signals.num(ROCKET, "tank", RocketVehicle::tank);
        Signals.num(ROCKET, "throttle", RocketVehicle::throttleSet);
        Signals.num(ROCKET, "presses", RocketVehicle::presses);
        Signals.num(ROCKET, "time", r -> r.launched() == 0 ? 0 : (r.level().getGameTime() - r.launched()) / 20.0);
        Signals.bool(ROCKET, "launched", r -> r.launched() != 0);
        Signals.bool(ROCKET, "panel", r -> atPanel());
        CaHudPresets.own(RocketVehicle.class, CombinedAssault.modLocation("rocket"));
    }

    /** The cabin's own screens show it. */
    private static boolean atPanel() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player.getVehicle() instanceof RocketVehicle rocket && rocket.crewed() && minecraft.options.getCameraType().isFirstPerson();
    }

    private static RocketVehicle flown() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && minecraft.player.getVehicle() instanceof RocketVehicle rocket ? rocket.root() : null;
    }
}

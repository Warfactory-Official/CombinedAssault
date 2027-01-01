package com.wf.combinedassault.rocket.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.rocket.flight.Guide;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiHud;
import com.wf.wflib.ui.api.UiInstance;
import com.wf.wflib.ui.api.UiLayouts;
import net.minecraft.client.Minecraft;

/** Readout for a desk operator or a crew. */
public final class RocketHud {

    static final Subject<RocketVehicle> ROCKET = Subject.register("ca_rocket", RocketVehicle.class, RocketHud::flown);
    /** Press that lights the upper stage. */
    private static final int UPPER = 3;

    private static UiInstance readout;

    private RocketHud() {
    }

    public static void register() {
        Signals.num(ROCKET, "speed", r -> {
            double x = r.getX() - r.xo;
            double y = r.getY() - r.yo;
            double z = r.getZ() - r.zo;
            return Math.sqrt(x * x + y * y + z * z) * 20;
        });
        Signals.num(ROCKET, "climb", r -> (r.getY() - r.yo) * 20);
        Signals.num(ROCKET, "height", RocketVehicle::getY);
        Signals.num(ROCKET, "tilt", RocketVehicle::tilt);
        Signals.num(ROCKET, "aim", r -> Guide.tilt(r.getY(), (r.getY() - r.yo) * 20, r.presses() >= UPPER));
        Signals.num(ROCKET, "tank", RocketVehicle::tank);
        Signals.num(ROCKET, "throttle", RocketVehicle::throttleSet);
        Signals.num(ROCKET, "presses", RocketVehicle::presses);
        Signals.num(ROCKET, "time", r -> r.launched() == 0 ? 0 : (r.level().getGameTime() - r.launched()) / 20.0);
        UiHud.addSource(UiHud.Layer.MAIN, CombinedAssault.modLocation("rocket"), 1, out -> {
            if (flown() == null || atPanel()) {
                return;
            }
            if (readout == null || !readout.current()) {
                readout = UiLayouts.get(CombinedAssault.modLocation("rocket")).instantiate();
            }
            out.add(readout);
        });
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

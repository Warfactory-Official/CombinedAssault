package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiHud;
import com.wf.wflib.ui.api.UiInstance;
import com.wf.wflib.ui.api.UiLayouts;
import net.minecraft.client.Minecraft;

/** The driver's desk. */
public final class RailHud {

    private static final Subject<RailCar> CAR = Subject.register("rail_car", RailCar.class, RailHud::driven);
    private static final float KMH = 3.6F;

    private static UiInstance desk;

    private RailHud() {
    }

    public static void register() {
        Signals.num(CAR, "speed", c -> Math.abs(c.railSpeed()) * KMH);
        Signals.num(CAR, "limit", c -> Float.isInfinite(c.permitted()) ? 0 : c.permitted() * KMH);
        Signals.bool(CAR, "limited", c -> !Float.isInfinite(c.permitted()));
        Signals.bool(CAR, "overspeed", RailCar::overspeed);
        Signals.num(CAR, "throttle", RailCar::throttle);
        Signals.num(CAR, "reverser", RailCar::reverser);
        Signals.num(CAR, "train_brake", RailCar::trainBrake);
        Signals.num(CAR, "loco_brake", RailCar::locoBrake);
        Signals.num(CAR, "brake_pressure", RailCar::brakePressure);
        UiHud.addSource(UiHud.Layer.MAIN, CombinedAssault.modLocation("rail"), 1, out -> {
            if (driven() == null) {
                return;
            }
            if (desk == null || !desk.current()) {
                desk = UiLayouts.get(CombinedAssault.modLocation("rail")).instantiate();
            }
            out.add(desk);
        });
    }

    private static RailCar driven() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && minecraft.player.getVehicle() instanceof RailCar car && car.isRailed()
                && car.isLocomotive() && car.getDriver() == minecraft.player ? car : null;
    }
}

package com.wf.combinedassault.rail.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.hud.CaHudPresets;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import net.minecraft.client.Minecraft;

/** Readings of the locomotive the player drives. */
public final class RailHud {

    private static final Subject<RailCar> CAR = Subject.register("rail_car", RailCar.class, RailHud::driven);
    private static final float KMH = 3.6F;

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
        CaHudPresets.own(RailCar.class, CombinedAssault.modLocation("rail"));
    }

    private static RailCar driven() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && minecraft.player.getVehicle() instanceof RailCar car && car.isRailed()
                && car.isLocomotive() && car.driver() == minecraft.player ? car : null;
    }
}

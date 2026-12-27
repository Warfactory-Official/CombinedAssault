package com.wf.combinedassault.rail.car;

import com.google.gson.JsonObject;
import com.wf.combinedassault.vehicle.interact.InteractionAction;
import com.wf.combinedassault.vehicle.interact.InteractionContext;
import com.wf.combinedassault.vehicle.interact.InteractionTypes;
import net.minecraft.network.chat.Component;

/** {@code combinedassault:rail_doors}: a standing car's passenger doors. */
public final class DoorAction implements InteractionAction {

    private DoorAction() {
    }

    public static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        if (!params.keySet().isEmpty()) {
            throw new IllegalArgumentException("takes no parameters");
        }
        return new DoorAction();
    }

    @Override
    public void offer(InteractionContext ctx, Rows out) {
        out.add(0, Component.translatable("access.combinedassault.rail_doors." + (((RailCar) ctx.vehicle()).doorsOpen() ? "close" : "open")), null);
    }

    @Override
    public boolean available(InteractionContext ctx) {
        return ctx.vehicle() instanceof RailCar car && car.railSpeed() == 0;
    }

    @Override
    public boolean riders() {
        return true;
    }

    @Override
    public boolean apply(InteractionContext ctx, int arg) {
        if (!available(ctx)) {
            return false;
        }
        RailCar car = (RailCar) ctx.vehicle();
        car.openDoors(!car.doorsOpen());
        return true;
    }
}

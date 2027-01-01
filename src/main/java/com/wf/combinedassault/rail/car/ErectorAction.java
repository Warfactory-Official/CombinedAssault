package com.wf.combinedassault.rail.car;

import com.google.gson.JsonObject;
import com.wf.combinedassault.vehicle.interact.InteractionAction;
import com.wf.combinedassault.vehicle.interact.InteractionContext;
import com.wf.combinedassault.vehicle.interact.InteractionTypes;
import net.minecraft.network.chat.Component;

/** {@code combinedassault:erector}: raises and lowers a standing car's boom. No parameters. */
public final class ErectorAction implements InteractionAction {

    private static final int RAISE = 0;
    private static final int LOWER = 1;

    private ErectorAction() {
    }

    public static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        if (!params.keySet().isEmpty()) {
            throw new IllegalArgumentException("takes no parameters");
        }
        return new ErectorAction();
    }

    @Override
    public void offer(InteractionContext ctx, Rows out) {
        RailCar car = (RailCar) ctx.vehicle();
        Component moving = car.railSpeed() == 0 ? null : Component.translatable("access.combinedassault.strap.moving");
        out.add(RAISE, Component.translatable("access.combinedassault.erector.raise"), moving);
        out.add(LOWER, Component.translatable("access.combinedassault.erector.lower"), moving);
    }

    @Override
    public boolean available(InteractionContext ctx) {
        return ctx.vehicle() instanceof RailCar car && car.erector() != null;
    }

    @Override
    public boolean apply(InteractionContext ctx, int arg) {
        if (!available(ctx) || ((RailCar) ctx.vehicle()).railSpeed() != 0) {
            return false;
        }
        ((RailCar) ctx.vehicle()).erector().raise(arg == RAISE);
        return true;
    }
}

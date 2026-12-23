package com.wf.combinedassault.rail.car;

import com.google.gson.JsonObject;
import com.wf.combinedassault.vehicle.interact.InteractionAction;
import com.wf.combinedassault.vehicle.interact.InteractionContext;
import com.wf.combinedassault.vehicle.interact.InteractionTypes;
import net.minecraft.network.chat.Component;

/** {@code combinedassault:strap}: no parameters. */
public final class StrapAction {

    private static final int STRAP = 0;
    private static final int RELEASE = 1;

    private StrapAction() {
    }

    public static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        if (!params.keySet().isEmpty()) {
            throw new IllegalArgumentException("takes no parameters");
        }
        return new InteractionAction() {
            @Override
            public void offer(InteractionContext ctx, Rows out) {
                RailCar car = (RailCar) ctx.vehicle();
                Component moving = car.railSpeed() == 0 ? null : Component.translatable("access.combinedassault.strap.moving");
                if (car.carries(Riding.LOOSE)) {
                    out.add(STRAP, Component.translatable("access.combinedassault.strap"), moving);
                }
                if (car.carries(Riding.STRAPPED)) {
                    out.add(RELEASE, Component.translatable("access.combinedassault.strap.release"), moving);
                }
            }

            @Override
            public boolean available(InteractionContext ctx) {
                return ctx.vehicle() instanceof RailCar car && car.carries(Riding.LOOSE | Riding.STRAPPED);
            }

            @Override
            public boolean apply(InteractionContext ctx, int arg) {
                if (!available(ctx) || ((RailCar) ctx.vehicle()).railSpeed() != 0) {
                    return false;
                }
                ((RailCar) ctx.vehicle()).strap(arg == STRAP);
                return true;
            }
        };
    }
}

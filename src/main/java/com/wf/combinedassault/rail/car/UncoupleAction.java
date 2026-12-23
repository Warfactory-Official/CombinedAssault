package com.wf.combinedassault.rail.car;

import com.google.gson.JsonObject;
import com.wf.combinedassault.rail.RailTraffic;
import com.wf.combinedassault.vehicle.interact.InteractionAction;
import com.wf.combinedassault.vehicle.interact.InteractionContext;
import com.wf.combinedassault.vehicle.interact.InteractionTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/** {@code combinedassault:uncouple}: {@code end} = {@code front} | {@code rear}. */
public final class UncoupleAction {

    private UncoupleAction() {
    }

    public static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        String end = params.has("end") ? params.remove("end").getAsString() : "";
        if (!params.keySet().isEmpty() || !end.equals("front") && !end.equals("rear")) {
            throw new IllegalArgumentException("needs end = front | rear and nothing else");
        }
        boolean front = end.equals("front");
        return new InteractionAction() {
            @Override
            public void offer(InteractionContext ctx, Rows out) {
                out.add(0, Component.translatable("access.combinedassault.uncouple"), null);
            }

            @Override
            public boolean available(InteractionContext ctx) {
                return ctx.vehicle() instanceof RailCar car && car.coupled(front);
            }

            @Override
            public boolean apply(InteractionContext ctx, int arg) {
                if (!available(ctx) || !(ctx.vehicle().level() instanceof ServerLevel level)) {
                    return false;
                }
                RailTraffic.of(level).ask(rail -> rail.uncouple(ctx.vehicle().getUUID(), front));
                return true;
            }
        };
    }
}

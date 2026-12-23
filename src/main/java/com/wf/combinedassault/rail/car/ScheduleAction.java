package com.wf.combinedassault.rail.car;

import com.google.gson.JsonObject;
import com.wf.combinedassault.rail.RailTraffic;
import com.wf.combinedassault.rail.ScheduleMessage;
import com.wf.combinedassault.vehicle.interact.InteractionAction;
import com.wf.combinedassault.vehicle.interact.InteractionContext;
import com.wf.combinedassault.vehicle.interact.InteractionTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** {@code combinedassault:train_schedule}. */
public final class ScheduleAction implements InteractionAction {

    private ScheduleAction() {
    }

    public static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        if (!params.keySet().isEmpty()) {
            throw new IllegalArgumentException("takes no parameters");
        }
        return new ScheduleAction();
    }

    @Override
    public void offer(InteractionContext ctx, Rows out) {
        out.add(0, Component.translatable("access.combinedassault.train_schedule"), null);
    }

    @Override
    public boolean available(InteractionContext ctx) {
        return ctx.vehicle() instanceof RailCar car && car.isLocomotive() && car.isRailed();
    }

    @Override
    public boolean riders() {
        return true;
    }

    @Override
    public boolean apply(InteractionContext ctx, int arg) {
        if (!available(ctx) || !(ctx.vehicle().level() instanceof ServerLevel level) || !(ctx.player() instanceof ServerPlayer player)) {
            return false;
        }
        RailTraffic.of(level).ask(rail -> ScheduleMessage.open(rail, player, (RailCar) ctx.vehicle()));
        return true;
    }
}

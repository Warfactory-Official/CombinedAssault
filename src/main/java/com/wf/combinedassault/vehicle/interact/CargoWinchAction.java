package com.wf.combinedassault.vehicle.interact;

import com.google.gson.JsonObject;
import com.wf.combinedassault.cargo.CargoHold;
import com.wf.combinedassault.cargo.CargoWinch;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.probe.api.ProbeActions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** {@code combinedassault:cargo_winch}: loads / unloads a hold with {@code cargo.winch}; timed. No params. */
final class CargoWinchAction {

    private static final int IN = 0;
    private static final int OUT = 1;

    private CargoWinchAction() {
    }

    static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        if (!params.keySet().isEmpty()) {
            throw new IllegalArgumentException("unknown key " + params.keySet().iterator().next());
        }
        return new InteractionAction() {
            @Override
            public void offer(InteractionContext ctx, Rows out) {
                CargoWinch winch = winch(ctx.vehicle());
                boolean shut = !ctx.vehicle().cargoHold().door().isOn();
                AbstractVehicle load = winch.waiting();
                if (load != null) {
                    String refusal = shut ? "door" : winch.loadRefusal(ctx.player(), load);
                    out.add(IN, Component.translatable("access.combinedassault.cargo_winch_in", load.getDisplayName()),
                            refusal == null ? null : CargoWinch.message(refusal));
                }
                if (ctx.vehicle().carriesStowed()) {
                    out.add(OUT, Component.translatable("access.combinedassault.cargo_winch_out"), shut ? CargoWinch.message("door") : null);
                }
            }

            @Override
            public boolean available(InteractionContext ctx) {
                CargoWinch winch = winch(ctx.vehicle());
                return winch != null && ctx.vehicle().cargoHold().door() != null
                        && (ctx.vehicle().carriesStowed() || winch.waiting() != null);
            }

            @Override
            public boolean apply(InteractionContext ctx, int arg) {
                CargoWinch winch = winch(ctx.vehicle());
                AbstractVehicle load = winch == null || arg != IN ? null : winch.waiting();
                if (winch == null || arg == IN && load == null) {
                    return false;
                }
                ProbeActions.performEntity((ServerPlayer) ctx.player(), ctx.vehicle(), CargoWinch.WINCH,
                        load == null ? CargoWinch.OUT : load.getId() + 1);
                return true;
            }
        };
    }

    @Nullable
    private static CargoWinch winch(AbstractVehicle vehicle) {
        CargoHold hold = vehicle.cargoHold();
        return hold == null ? null : hold.winch();
    }
}

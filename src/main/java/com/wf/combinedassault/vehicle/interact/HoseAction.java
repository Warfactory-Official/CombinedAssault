package com.wf.combinedassault.vehicle.interact;

import com.google.gson.JsonObject;
import com.wf.combinedassault.energy.FillPort;
import com.wf.combinedassault.energy.FuelHose;
import com.wf.wflib.probe.api.ProbeInfo;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.network.chat.Component;

/** {@code combinedassault:hose}: tanker hose node (needs {@code energy_info.cargo_tank}); extend, or retract a held / plugged hose. No params. */
final class HoseAction {

    private static final int EXTEND = 0;
    private static final int RETRACT = 1;

    private HoseAction() {
    }

    static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        if (!params.keySet().isEmpty()) {
            throw new IllegalArgumentException("unknown key " + params.keySet().iterator().next());
        }
        return new InteractionAction() {
            @Override
            public void describe(InteractionContext ctx, ProbeInfo info) {
                FillPort.describe(info, ctx.vehicle(), ctx.player(), true, false);
            }

            @Override
            public void offer(InteractionContext ctx, Rows out) {
                if (FuelHose.of(ctx.vehicle()) == null) {
                    out.add(EXTEND, Component.translatable("access.combinedassault.hose_extend"), null);
                } else {
                    out.add(RETRACT, Component.translatable("access.combinedassault.hose_retract"), null);
                }
            }

            @Override
            public boolean available(InteractionContext ctx) {
                return ctx.vehicle().cargoTank() != null;
            }

            @Override
            public boolean apply(InteractionContext ctx, int arg) {
                AbstractVehicle tanker = ctx.vehicle();
                if (arg == EXTEND) {
                    return FuelHose.extend(tanker, ctx.player(), ctx.at());
                }
                boolean out = arg == RETRACT && FuelHose.of(tanker) != null;
                FuelHose.retract(tanker);
                return out;
            }
        };
    }
}

package com.wf.combinedassault.vehicle.interact;

import com.google.gson.JsonObject;
import com.wf.combinedassault.energy.FillPort;
import com.wf.combinedassault.energy.FuelHose;
import com.wf.wflib.probe.api.ProbeInfo;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.network.chat.Component;

/** {@code combinedassault:refuel}: fuel cap node; holding a hose => plug in, else a plugged hose => unplug. No params. */
final class RefuelAction {

    private static final int PLUG = 0;
    private static final int UNPLUG = 1;

    private RefuelAction() {
    }

    static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        if (!params.keySet().isEmpty()) {
            throw new IllegalArgumentException("unknown key " + params.keySet().iterator().next());
        }
        return new InteractionAction() {
            @Override
            public void describe(InteractionContext ctx, ProbeInfo info) {
                FillPort.describe(info, ctx.vehicle(), ctx.player(), false, true);
            }

            @Override
            public void offer(InteractionContext ctx, Rows out) {
                AbstractVehicle vehicle = ctx.vehicle();
                AbstractVehicle held = FuelHose.heldTanker(ctx.player());
                if (held != null) {
                    out.add(PLUG, Component.translatable("access.combinedassault.hose_plug", held.getDisplayName()), null);
                } else if (FuelHose.supplier(vehicle) != null) {
                    out.add(UNPLUG, Component.translatable("access.combinedassault.hose_unplug"), null);
                }
            }

            @Override
            public boolean available(InteractionContext ctx) {
                return !ctx.vehicle().isElectric();
            }

            @Override
            public boolean apply(InteractionContext ctx, int arg) {
                return arg == PLUG ? FuelHose.plug(ctx.vehicle(), ctx.player(), ctx.at())
                        : arg == UNPLUG && FuelHose.unplug(ctx.vehicle(), ctx.player());
            }
        };
    }
}

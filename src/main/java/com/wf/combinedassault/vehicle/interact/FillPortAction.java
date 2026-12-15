package com.wf.combinedassault.vehicle.interact;

import com.google.gson.JsonObject;
import com.wf.combinedassault.energy.FillPort;
import com.wf.combinedassault.energy.FuelHose;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.wheel.ActionWheel;
import com.wf.wflib.probe.api.ProbeInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code combinedassault:fill_port}: cargo-tank intake (needs {@code energy_info.cargo_tank}). Rows: plug the held hose
 * ({@link FuelHose#plugIntake}), unplug, pour carried fluid storage ({@link FillPort}), or a wheel of those from
 * {@link FillPort#WHEEL_FROM} storages. No params.
 */
final class FillPortAction {

    static final int PLUG = 0;
    static final int UNPLUG = 1;
    static final int WHEEL = 2;
    /** Row arg = POUR + {@link FillPort.Storage#slot}. */
    static final int POUR = 0x100;

    private FillPortAction() {
    }

    static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        if (!params.keySet().isEmpty()) {
            throw new IllegalArgumentException("unknown key " + params.keySet().iterator().next());
        }
        return new InteractionAction() {
            @Override
            public void describe(InteractionContext ctx, ProbeInfo info) {
                FillPort.describe(info, ctx.vehicle(), ctx.player(), true, true);
            }

            @Override
            public void offer(InteractionContext ctx, Rows out) {
                AbstractVehicle vehicle = ctx.vehicle();
                AbstractVehicle held = FuelHose.heldTanker(ctx.player());
                if (held != null && held != vehicle) {
                    out.add(PLUG, Component.translatable("access.combinedassault.hose_plug", held.getDisplayName()), null);
                } else if (FuelHose.supplier(vehicle) != null) {
                    out.add(UNPLUG, Component.translatable("access.combinedassault.hose_unplug"), null);
                }
                List<FillPort.Storage> storages = FillPort.storages(ctx.player());
                if (!FillPort.wheel(storages).isEmpty()) {
                    out.add(WHEEL, Component.translatable("access.combinedassault.fill_wheel"), null);
                    return;
                }
                for (FillPort.Storage s : storages) {
                    out.add(POUR + s.slot(), Component.translatable("access.combinedassault.fill_with", s.stack().getHoverName(),
                            s.fluid().getHoverName(), s.fluid().getAmount()),
                            FillPort.refusal(vehicle.cargoTank(), s.fluid()), s.stack());
                }
            }

            @Override
            public boolean available(InteractionContext ctx) {
                return ctx.vehicle().cargoTank() != null;
            }

            @Override
            public boolean apply(InteractionContext ctx, int arg) {
                AbstractVehicle vehicle = ctx.vehicle();
                if (vehicle.cargoTank() == null || !(ctx.player() instanceof ServerPlayer player)) {
                    return false;
                }
                if (arg == PLUG) {
                    return FuelHose.plugIntake(vehicle, player, ctx.at());
                }
                if (arg == UNPLUG) {
                    return FuelHose.unplug(vehicle, player);
                }
                if (arg == WHEEL) {
                    return openWheel(ctx, player);
                }
                return arg >= POUR && FillPort.pour(player, vehicle.cargoTank(), arg - POUR);
            }

            private boolean openWheel(InteractionContext ctx, ServerPlayer player) {
                List<FillPort.Storage> storages = FillPort.wheel(FillPort.storages(player));
                int interaction = ctx.vehicle().interactions().indexOf(ctx.interaction());
                int self = ctx.interaction() == null ? -1 : ctx.interaction().actions().indexOf(this);
                if (storages.isEmpty() || interaction < 0 || self < 0) {
                    return false;
                }
                List<ActionWheel.Slot> slots = new ArrayList<>();
                for (FillPort.Storage s : storages) {
                    FluidStack fluid = s.fluid();
                    slots.add(new ActionWheel.Slot(s.stack().copyWithCount(1), s.stack().getHoverName(),
                            Component.translatable("gui.combinedassault.fill.detail", fluid.getHoverName(), fluid.getAmount()),
                            FillPort.refusal(ctx.vehicle().cargoTank(), fluid), InteractionActions.INTERACT,
                            InteractionActions.arg(interaction, self, POUR + s.slot())));
                }
                ActionWheel.open(player, ctx.vehicle(), Component.translatable("gui.combinedassault.fill.wheel"), slots);
                return true;
            }
        };
    }

}

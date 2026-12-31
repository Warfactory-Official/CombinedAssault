package com.wf.combinedassault.weapon;

import com.google.gson.JsonObject;
import com.wf.combinedassault.vehicle.interact.InteractionAction;
import com.wf.combinedassault.vehicle.interact.InteractionContext;
import com.wf.combinedassault.vehicle.interact.InteractionTypes;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.probe.api.ProbeInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;

/** {@code combinedassault:jammer}: works a jammer station from outside; {@code control} = {@link Control}. */
public final class JammerAction implements InteractionAction {

    public enum Control {
        POWER, MODE, AIM
    }

    private static final float STEP = 15;
    private static final String KEY = "access.combinedassault.jammer.";
    /** AIM rows: right, left, up, down. */
    private static final String[] AIMS = {"right", "left", "up", "down"};

    private final String part;
    private final Control control;

    private JammerAction(String part, Control control) {
        this.part = part;
        this.control = control;
    }

    public static InteractionAction create(JsonObject params, InteractionTypes.Def def) {
        if (!params.keySet().equals(Set.of("part", "control"))) {
            throw new IllegalArgumentException("takes part and control");
        }
        String part = params.get("part").getAsString();
        if (!def.partIds().contains(part)) {
            throw new IllegalArgumentException("no part " + part);
        }
        return new JammerAction(part, Control.valueOf(params.get("control").getAsString().toUpperCase(Locale.ROOT)));
    }

    @Nullable
    private VehicleJammer jammer(InteractionContext ctx) {
        return ctx.vehicle().getPartUnit(part).orElse(null) instanceof WeaponUnit station
                && station.getCurrentWeapon().orElse(null) instanceof VehicleJammer jammer ? jammer : null;
    }

    @Override
    public boolean available(InteractionContext ctx) {
        VehicleJammer jammer = jammer(ctx);
        return jammer != null && !jammer.getWeaponUnit().isDestroyed() && switch (control) {
            case POWER -> true;
            case MODE -> jammer.getWeaponUnit().weapons.size() > 1;
            case AIM -> jammer.getData().directional();
        };
    }

    @Override
    public void describe(InteractionContext ctx, ProbeInfo info) {
        VehicleJammer jammer = jammer(ctx);
        if (jammer != null) {
            info.text(jammer.getDisplayName());
        }
    }

    @Override
    public void offer(InteractionContext ctx, Rows out) {
        VehicleJammer jammer = jammer(ctx);
        switch (control) {
            case POWER -> out.add(0, Component.translatable(KEY + (jammer.running() ? "off" : "on")),
                    jammer.running() || jammer.ready() ? null : Component.translatable(KEY + "not_ready"));
            case MODE -> out.add(0, Component.translatable(KEY + "mode"), null);
            case AIM -> {
                for (int i = 0; i < AIMS.length; i++) {
                    out.add(i, Component.translatable(KEY + AIMS[i]), null);
                }
            }
        }
    }

    @Override
    public boolean apply(InteractionContext ctx, int arg) {
        if (!available(ctx) || arg < 0 || arg >= AIMS.length) {
            return false;
        }
        VehicleJammer jammer = jammer(ctx);
        WeaponUnit station = jammer.getWeaponUnit();
        switch (control) {
            case POWER -> {
                return jammer.toggle();
            }
            case MODE -> station.switchWeapon(false, true, false);
            case AIM -> {
                if (arg < 2) {
                    station.setYAimRot(Mth.wrapDegrees(station.getYAimRot() + (arg == 0 ? STEP : -STEP)));
                } else {
                    station.setXAimRot(Math.clamp(station.getXAimRot() + (arg == 2 ? -STEP : STEP),
                            station.getXRotMin(), station.getXRotMax()));
                }
            }
        }
        return true;
    }
}

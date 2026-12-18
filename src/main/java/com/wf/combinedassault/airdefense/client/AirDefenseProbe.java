package com.wf.combinedassault.airdefense.client;

import com.wf.combinedassault.airdefense.AirDefense;
import com.wf.combinedassault.airdefense.AirDefenseActions;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.client.PartNames;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.probe.api.ProbeAction;
import com.wf.wflib.probe.api.ProbeContext;
import com.wf.wflib.probe.api.ProbeInfo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import com.wf.wflib.platform.nbt.Nbt;

public final class AirDefenseProbe {

    private static final String KEY = "air_defense.combinedassault.";

    private AirDefenseProbe() {
    }

    public static void append(ProbeInfo info, ProbeContext ctx, AbstractVehicle vehicle) {
        CompoundTag data = Nbt.getCompound(ctx.data(), AirDefenseActions.DATA);
        if (data.isEmpty()) {
            return;
        }
        String side = Nbt.getString(data, "Side");
        info.entry(Component.translatable(KEY + "owner"),
                side.isEmpty() ? Component.translatable(KEY + "unowned") : Component.literal(side));
        boolean may = Nbt.getBoolean(data, "May");
        Component refused = Component.translatable(KEY + "not_yours");
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (!(part instanceof WeaponUnit unit) || unit.airDefense() == null) {
                continue;
            }
            CompoundTag station = Nbt.getCompound(data, Integer.toString(unit.getIndex()));
            AirDefense.Mode mode = AirDefense.Mode.valueOf(Nbt.getString(station, "Mode"));
            AirDefense.Source source = AirDefense.Source.valueOf(Nbt.getString(station, "Source"));
            String savedFireMode = Nbt.getString(station, "FireMode");
            AirDefense.FireMode fireMode = savedFireMode.isEmpty() ? AirDefense.FireMode.CLOSE
                    : AirDefense.FireMode.valueOf(savedFireMode);
            int salvo = Nbt.getInt(station, "Salvo");
            info.entry(PartNames.name(unit), name("mode", mode));
            info.entry(Component.translatable(KEY + "status"), mode == AirDefense.Mode.AUTO
                    ? Component.translatable(KEY + "state." + Nbt.getString(station, "State").toLowerCase(Locale.ROOT))
                    : Component.translatable(KEY + "state.manual"));
            boolean beam = Nbt.getBoolean(station, "Beam");
            if (!beam) {
                info.entry(Component.translatable(KEY + "fire_mode"), name("fire_mode", fireMode));
                info.entry(Component.translatable(KEY + "interceptors"), Component.literal(
                        Integer.toString(Nbt.getInt(station, "Interceptors"))));
            }
            int index = unit.getIndex();
            AirDefense.Mode nextMode = AirDefense.Mode.values()[(mode.ordinal() + 1) % AirDefense.Mode.values().length];
            AirDefense.Source nextSource =
                    AirDefense.Source.values()[(source.ordinal() + 1) % AirDefense.Source.values().length];
            AirDefense.FireMode nextFireMode =
                    AirDefense.FireMode.values()[(fireMode.ordinal() + 1) % AirDefense.FireMode.values().length];
            int nextSalvo = salvo % AirDefense.MAX_SALVO + 1;
            offer(info, may, refused, ProbeAction.of(AirDefenseActions.MODE,
                    AirDefenseActions.arg(index, nextMode.ordinal()),
                    Component.translatable(KEY + "set_mode", name("mode", nextMode))));
            offer(info, may, refused, ProbeAction.of(AirDefenseActions.SOURCE,
                    AirDefenseActions.arg(index, nextSource.ordinal()),
                    Component.translatable(KEY + "set_source", name("source", nextSource),
                            name("source", source))));
            if (!beam) {
                offer(info, may, refused, ProbeAction.of(AirDefenseActions.FIRE_MODE,
                        AirDefenseActions.arg(index, nextFireMode.ordinal()),
                        Component.translatable(KEY + "set_fire_mode", name("fire_mode", nextFireMode),
                                name("fire_mode", fireMode))));
                offer(info, may, refused, ProbeAction.of(AirDefenseActions.SALVO, AirDefenseActions.arg(index, nextSalvo),
                        Component.translatable(KEY + "set_salvo", nextSalvo, salvo)));
            }
        }
        if (Nbt.getBoolean(data, "Claimed")) {
            offer(info, may, refused, ProbeAction.of(AirDefenseActions.CLAIM, 0,
                    Component.translatable(KEY + "release")));
        } else {
            ProbeAction claim = ProbeAction.of(AirDefenseActions.CLAIM, 1, Component.translatable(KEY + "claim"));
            offer(info, may, refused, Nbt.getBoolean(data, "HasSide") ? claim
                    : claim.unavailable(Component.translatable(KEY + "no_side")));
        }
    }

    private static void offer(ProbeInfo info, boolean may, Component refused, ProbeAction action) {
        info.action(may ? action : action.unavailable(refused));
    }

    private static Component name(String kind, Enum<?> value) {
        return Component.translatable(KEY + kind + "." + value.name().toLowerCase(Locale.ROOT));
    }
}

package com.wf.combinedassault.firecontrol.client;

import com.wf.combinedassault.firecontrol.FireControl;
import com.wf.combinedassault.firecontrol.FireControlActions;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.client.PartNames;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.probe.api.ProbeAction;
import com.wf.wflib.probe.api.ProbeContext;
import com.wf.wflib.probe.api.ProbeInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.wf.wflib.platform.nbt.Nbt;

/** Hull node rows of each {@code fire_control} station; all from server data. Target settings live in
 * the wheel behind one row. */
public final class FireControlProbe {

    private static final String KEY = "fire_control.combinedassault.";

    private FireControlProbe() {
    }

    public static void append(ProbeInfo info, ProbeContext ctx, AbstractVehicle vehicle) {
        CompoundTag data = Nbt.getCompound(ctx.data(), FireControlActions.DATA);
        if (data.isEmpty()) {
            return;
        }
        boolean may = Nbt.getBoolean(data, "May");
        Component refused = Component.translatable("air_defense.combinedassault.not_yours");
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (!(part instanceof WeaponUnit unit) || unit.fireControl() == null) {
                continue;
            }
            CompoundTag station = Nbt.getCompound(data, Integer.toString(unit.getIndex()));
            if (station.isEmpty()) {
                continue;
            }
            int index = unit.getIndex();
            FireControl.Mode mode = FireControl.Mode.valueOf(Nbt.getString(station, "Mode"));
            List<String> modes = Nbt.getList(station, "Modes", Tag.TAG_STRING).stream().map(Nbt::getAsString).toList();
            info.entry(PartNames.name(unit), Component.translatable(KEY + "mode." + lower(mode.name())));
            String target = Nbt.getString(station, "Target");
            info.entry(Component.translatable(KEY + "target"),
                    target.isEmpty() ? Component.translatable(KEY + "none") : Component.literal(target));
            boolean screen = vehicle.ownScreen();
            int next = screen ? (mode == FireControl.Mode.OFF ? live(modes) : modes.indexOf(FireControl.Mode.OFF.name()))
                    : (modes.indexOf(mode.name()) + 1) % modes.size();
            offer(info, may, refused, ProbeAction.of(FireControlActions.MODE, FireControlActions.arg(index, next),
                    Component.translatable(KEY + "set_mode",
                            Component.translatable(KEY + "mode." + lower(modes.get(next))))));
            if (!screen) {
                int on = Nbt.getList(station, "Classes", Tag.TAG_STRING).size();
                int always = Nbt.getList(station, "Always", Tag.TAG_STRING).size();
                int never = Nbt.getList(station, "Never", Tag.TAG_STRING).size();
                info.entry(Component.translatable(KEY + "targets"),
                        Component.translatable(KEY + "targets_summary", on, always, never));
                offer(info, may, refused, ProbeAction.of(FireControlActions.WHEEL, FireControlActions.arg(index, 0),
                        Component.translatable(KEY + "targets_open")));
                offer(info, may, refused, ProbeAction.of(FireControlActions.ALWAYS_ADD,
                        FireControlActions.arg(index, 0), Component.translatable(KEY + "whitelist_add"))
                        .withInput(Component.translatable(KEY + "whitelist_prompt"), FireControl.MAX_ENTRY,
                                suggestions()));
                offer(info, may, refused, ProbeAction.of(FireControlActions.NEVER_ADD,
                        FireControlActions.arg(index, 0), Component.translatable(KEY + "blacklist_add"))
                        .withInput(Component.translatable(KEY + "blacklist_prompt"), FireControl.MAX_ENTRY,
                                suggestions()));
            }

            if (modes.contains(FireControl.Mode.QUEUE.name())) {
                int queued = Nbt.getList(station, "Queue", Tag.TAG_COMPOUND).size();
                info.entry(Component.translatable(KEY + "queue"), Component.literal(Integer.toString(queued)));
                offer(info, may, refused, ProbeAction.of(FireControlActions.QUEUE_ADD, FireControlActions.arg(index, 0),
                        Component.translatable(KEY + "queue_add")).withInput(Component.translatable(KEY + "queue_prompt"),
                        40, List.of()));
                if (queued > 0) {
                    offer(info, may, refused, ProbeAction.of(FireControlActions.QUEUE_CLEAR,
                            FireControlActions.arg(index, 0), Component.translatable(KEY + "queue_clear")));
                }
            }
        }
    }

    private static int live(List<String> modes) {
        for (int i = 0; i < modes.size(); i++) {
            if (!modes.get(i).equals(FireControl.Mode.OFF.name())) {
                return i;
            }
        }
        throw new IllegalStateException("no live mode: " + modes);
    }

    /** Online player names + every entity type id: what the two list rows accept. */
    private static List<String> suggestions() {
        List<String> out = new ArrayList<>();
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            connection.getOnlinePlayers().forEach(info -> out.add(info.getProfile().getName()));
        }
        BuiltInRegistries.ENTITY_TYPE.keySet().forEach(id -> out.add(id.toString()));
        out.sort(String::compareToIgnoreCase);
        return out;
    }

    private static void offer(ProbeInfo info, boolean may, Component refused, ProbeAction action) {
        info.action(may ? action : action.unavailable(refused));
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}

package com.wf.combinedassault.firecontrol.client;

import com.wf.combinedassault.firecontrol.FireControl;
import com.wf.combinedassault.firecontrol.FireControlActions;
import com.wf.combinedassault.firecontrol.TargetClasses;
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
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import com.wf.wflib.platform.nbt.Nbt;

/** Hull node rows of each {@code fire_control} station; all from server data. */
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
                Set<String> on = new HashSet<>();
                Nbt.getList(station, "Classes", Tag.TAG_STRING).forEach(t -> on.add(Nbt.getAsString(t)));
                List<TargetClasses.TargetClass> classes = TargetClasses.CLASSES.values();
                for (int i = 0; i < classes.size(); i++) {
                    ResourceLocation id = classes.get(i).id();
                    boolean enabled = on.contains(id.toString());
                    Component name = Component.translatable(KEY + "class." + id.getNamespace() + "." + id.getPath());
                    offer(info, may, refused, ProbeAction.of(FireControlActions.CLASS, FireControlActions.arg(index, i),
                            Component.translatable(KEY + (enabled ? "class_off" : "class_on"), name)));
                }

                ListTag names = Nbt.getList(station, "Whitelist", Tag.TAG_STRING);
                offer(info, may, refused, ProbeAction.of(FireControlActions.WHITELIST_ADD, FireControlActions.arg(index, 0),
                        Component.translatable(KEY + "whitelist_add")).withInput(Component.translatable(KEY + "whitelist_prompt"),
                        FireControl.MAX_NAME, players()));
                for (int i = 0; i < names.size(); i++) {
                    offer(info, may, refused, ProbeAction.of(FireControlActions.WHITELIST_REMOVE,
                            FireControlActions.arg(index, i), Component.translatable(KEY + "remove", Nbt.getString(names, i))));
                }
            }

            boolean blacklist = Nbt.getBoolean(station, "Blacklist");
            ListTag filter = Nbt.getList(station, "Filter", Tag.TAG_STRING);
            info.entry(Component.translatable(KEY + "filter"), Component.translatable(KEY + (blacklist ? "filter.blacklist"
                    : "filter.whitelist"), filter.size()));
            offer(info, may, refused, ProbeAction.of(FireControlActions.BLACKLIST,
                    FireControlActions.arg(index, blacklist ? 0 : 1),
                    Component.translatable(KEY + (blacklist ? "filter.to_whitelist" : "filter.to_blacklist"))));
            offer(info, may, refused, ProbeAction.of(FireControlActions.FILTER_ADD, FireControlActions.arg(index, 0),
                    Component.translatable(KEY + "filter_add")).withInput(Component.translatable(KEY + "filter_prompt"),
                    96, BuiltInRegistries.ENTITY_TYPE.keySet().stream().map(ResourceLocation::toString).sorted().toList()));
            for (int i = 0; i < filter.size(); i++) {
                offer(info, may, refused, ProbeAction.of(FireControlActions.FILTER_REMOVE,
                        FireControlActions.arg(index, i), Component.translatable(KEY + "remove", Nbt.getString(filter, i))));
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

    private static List<String> players() {
        var connection = Minecraft.getInstance().getConnection();
        return connection == null ? List.of() : connection.getOnlinePlayers().stream()
                .map(info -> info.getProfile().getName()).sorted().toList();
    }

    private static void offer(ProbeInfo info, boolean may, Component refused, ProbeAction action) {
        info.action(may ? action : action.unavailable(refused));
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}

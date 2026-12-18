package com.wf.combinedassault.firecontrol;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.wheel.ActionWheel;
import com.wf.combinedassault.vehicle.wheel.TargetClassIcons;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeProviders;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;


import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/** Probe settings of {@code fire_control} stations; {@code arg} = part index << {@link #SHIFT} | value. */
public final class FireControlActions {

    public static final int SHIFT = 16;
    public static final int VALUE = (1 << SHIFT) - 1;
    public static final ResourceLocation MODE = CombinedAssault.modLocation("fire_control_mode");
    /** value = index in {@link TargetClasses#CLASSES}. */
    public static final ResourceLocation CLASS = CombinedAssault.modLocation("fire_control_class");
    /** value = 0 class wheel, 1 the two lists, 2 whitelist entries, 3 blacklist entries. */
    public static final ResourceLocation WHEEL = CombinedAssault.modLocation("fire_control_wheel");
    /** text = player name or entity type; an entry already listed removes it. */
    public static final ResourceLocation ALWAYS_ADD = CombinedAssault.modLocation("fire_control_always_add");
    public static final ResourceLocation NEVER_ADD = CombinedAssault.modLocation("fire_control_never_add");
    /** value = index in the list. */
    public static final ResourceLocation ALWAYS_REMOVE = CombinedAssault.modLocation("fire_control_always_remove");
    public static final ResourceLocation NEVER_REMOVE = CombinedAssault.modLocation("fire_control_never_remove");
    /** Text {@code x y z}. */
    public static final ResourceLocation QUEUE_ADD = CombinedAssault.modLocation("fire_control_queue_add");
    public static final ResourceLocation QUEUE_CLEAR = CombinedAssault.modLocation("fire_control_queue_clear");
    public static final String DATA = "FireControl";
    private static final String KEY = "fire_control.combinedassault.";
    private FireControlActions() {
    }

    public static int arg(int part, int value) {
        return part << SHIFT | value;
    }

    public static void register() {
        ProbeActions.registerEntity(MODE, (p, e, arg) -> set(p, e, arg, (fc, v) -> {
            if (v >= fc.modes().size()) {
                return false;
            }
            fc.setMode(fc.modes().get(v));
            return true;
        }));
        ProbeActions.registerEntity(CLASS, (p, e, arg) -> set(p, e, arg, (fc, v) -> {
            List<TargetClasses.TargetClass> all = TargetClasses.CLASSES.values();
            if (v >= all.size()) {
                return false;
            }
            fc.toggle(all.get(v).id());
            return true;
        }));
        ProbeActions.registerEntity(WHEEL, (p, e, arg) -> e instanceof AbstractVehicle vehicle
                && openWheel(p, vehicle, arg >>> SHIFT, arg & VALUE));
        ProbeActions.registerEntity(ALWAYS_ADD, (ProbeActions.EntityText) (p, e, arg, text) ->
                set(p, e, arg, (fc, v) -> fc.always(text.strip())));
        ProbeActions.registerEntity(NEVER_ADD, (ProbeActions.EntityText) (p, e, arg, text) ->
                set(p, e, arg, (fc, v) -> fc.never(text.strip())));
        ProbeActions.registerEntity(ALWAYS_REMOVE, (p, e, arg) -> set(p, e, arg,
                (fc, v) -> v < fc.always().size() && fc.always().remove((int) v) != null));
        ProbeActions.registerEntity(NEVER_REMOVE, (p, e, arg) -> set(p, e, arg,
                (fc, v) -> v < fc.never().size() && fc.never().remove((int) v) != null));
        ProbeActions.registerEntity(QUEUE_ADD, (ProbeActions.EntityText) (p, e, arg, text) -> set(p, e, arg, (fc, v) -> {
            Vec3 point = parse(text);
            return point != null && fc.enqueue(point);
        }));
        ProbeActions.registerEntity(QUEUE_CLEAR, (p, e, arg) -> set(p, e, arg, (fc, v) -> {
            fc.queue().clear();
            return true;
        }));
        ProbeProviders.addEntityData(CombinedAssault.modLocation("fire_control"),
                entity -> entity instanceof AbstractVehicle vehicle && controlled(vehicle),
                FireControlActions::data, ProbeProviders.CAPABILITY_PRIORITY);
    }

    /** The station's wheel: the class toggles, the two lists one click down, a list's entries two clicks down. */
    private static boolean openWheel(ServerPlayer player, AbstractVehicle vehicle, int part, int mode) {
        if (!vehicle.mayCommand(player)) {
            return false;
        }
        FireControl fc = station(vehicle, part);
        if (fc == null) {
            return false;
        }
        List<ActionWheel.Slot> slots = new ArrayList<>();
        if (mode == 0) {
            List<TargetClasses.TargetClass> classes = TargetClasses.CLASSES.values();
            for (int i = 0; i < classes.size(); i++) {
                ResourceLocation id = classes.get(i).id();
                slots.add(new ActionWheel.Slot(TargetClassIcons.of(id),
                        Component.translatable(KEY + "class." + id.getNamespace() + "." + id.getPath()),
                        Component.translatable(KEY + (fc.classes().contains(id) ? "slot_on" : "slot_off")),
                        null, CLASS, arg(part, i)));
            }
            slots.add(new ActionWheel.Slot(new ItemStack(Items.PAPER), Component.translatable(KEY + "lists"),
                    Component.translatable(KEY + "lists_detail", fc.always().size(), fc.never().size()),
                    null, WHEEL, arg(part, 1)));
            ActionWheel.open(player, vehicle, Component.translatable(KEY + "wheel"), slots);
        } else if (mode == 1) {
            slots.add(new ActionWheel.Slot(new ItemStack(Items.WRITABLE_BOOK),
                    Component.translatable(KEY + "whitelist"),
                    Component.translatable(KEY + "entries", fc.always().size()), null, WHEEL, arg(part, 2)));
            slots.add(new ActionWheel.Slot(new ItemStack(Items.BARRIER),
                    Component.translatable(KEY + "blacklist"),
                    Component.translatable(KEY + "entries", fc.never().size()), null, WHEEL, arg(part, 3)));
            ActionWheel.open(player, vehicle, Component.translatable(KEY + "lists"), slots);
        } else {
            boolean always = mode == 2;
            List<String> entries = always ? fc.always() : fc.never();
            ItemStack icon = new ItemStack(always ? Items.WRITABLE_BOOK : Items.BARRIER);
            if (entries.isEmpty()) {
                slots.add(new ActionWheel.Slot(icon, Component.translatable(KEY + "slot_empty"),
                        Component.translatable(KEY + "slot_remove"),
                        Component.translatable(KEY + "slot_add_row"), ALWAYS_ADD, arg(part, 0)));
            } else {
                for (int i = 0; i < entries.size(); i++) {
                    slots.add(new ActionWheel.Slot(icon, Component.literal(entries.get(i)),
                            Component.translatable(KEY + "slot_remove"), null,
                            always ? ALWAYS_REMOVE : NEVER_REMOVE, arg(part, i)));
                }
            }
            ActionWheel.open(player, vehicle, Component.translatable(KEY + (always ? "whitelist" : "blacklist")),
                    slots);
        }
        return true;
    }

    /** {@code x y z}, block coordinates; null when malformed. */
    @Nullable
    static Vec3 parse(String text) {
        String[] parts = text.strip().split("[\\s,]+");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new Vec3(Integer.parseInt(parts[0]) + 0.5, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]) + 0.5);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static boolean controlled(AbstractVehicle vehicle) {
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part instanceof WeaponUnit unit && unit.fireControl() != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean set(ServerPlayer player, Entity entity, int arg, BiPredicate<FireControl, Integer> apply) {
        FireControl fc = entity instanceof AbstractVehicle vehicle && vehicle.mayCommand(player)
                ? station(vehicle, arg >>> SHIFT) : null;
        return fc != null && apply.test(fc, arg & ((1 << SHIFT) - 1));
    }

    @Nullable
    private static FireControl station(AbstractVehicle vehicle, int index) {
        return index < vehicle.getPartUnits().size() && vehicle.getPartUnits().get(index) instanceof WeaponUnit unit
                ? unit.fireControl() : null;
    }

    /** {@code DATA}: permission + per station (key = part index) settings and state. */
    private static void data(CompoundTag data, ServerPlayer player, Entity entity) {
        AbstractVehicle vehicle = (AbstractVehicle) entity;
        CompoundTag out = new CompoundTag();
        out.putBoolean("May", vehicle.mayCommand(player));
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part instanceof WeaponUnit unit && unit.fireControl() != null) {
                FireControl fc = unit.fireControl();
                CompoundTag station = fc.save();
                ListTag modes = new ListTag();
                fc.modes().forEach(m -> modes.add(StringTag.valueOf(m.name())));
                station.put("Modes", modes);
                Entity target = fc.target();
                station.putString("Target", target == null ? "" : target.getDisplayName().getString());
                station.putBoolean("Engaging", fc.engaging());
                out.put(Integer.toString(unit.getIndex()), station);
            }
        }
        data.put(DATA, out);
    }
}

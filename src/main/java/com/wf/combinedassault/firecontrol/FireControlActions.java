package com.wf.combinedassault.firecontrol;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeProviders;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.BiPredicate;
import com.wf.wflib.platform.ids.Ids;

/** Probe settings of {@code fire_control} stations; {@code arg} = part index << {@link #SHIFT} | value. */
public final class FireControlActions {

    public static final int SHIFT = 16;
    public static final ResourceLocation MODE = CombinedAssault.modLocation("fire_control_mode");
    /** value = index in {@link TargetClasses#CLASSES}. */
    public static final ResourceLocation CLASS = CombinedAssault.modLocation("fire_control_class");
    public static final ResourceLocation BLACKLIST = CombinedAssault.modLocation("fire_control_blacklist");
    public static final ResourceLocation WHITELIST_ADD = CombinedAssault.modLocation("fire_control_whitelist_add");
    public static final ResourceLocation WHITELIST_REMOVE = CombinedAssault.modLocation("fire_control_whitelist_remove");
    public static final ResourceLocation FILTER_ADD = CombinedAssault.modLocation("fire_control_filter_add");
    public static final ResourceLocation FILTER_REMOVE = CombinedAssault.modLocation("fire_control_filter_remove");
    /** Text {@code x y z}. */
    public static final ResourceLocation QUEUE_ADD = CombinedAssault.modLocation("fire_control_queue_add");
    public static final ResourceLocation QUEUE_CLEAR = CombinedAssault.modLocation("fire_control_queue_clear");
    public static final String DATA = "FireControl";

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
        ProbeActions.registerEntity(BLACKLIST, (p, e, arg) -> set(p, e, arg, (fc, v) -> {
            fc.setBlacklist(v == 1);
            return true;
        }));
        ProbeActions.registerEntity(WHITELIST_ADD, (ProbeActions.EntityText) (p, e, arg, text) ->
                set(p, e, arg, (fc, v) -> fc.whitelist(text.strip())));
        ProbeActions.registerEntity(WHITELIST_REMOVE, (p, e, arg) -> set(p, e, arg,
                (fc, v) -> v < fc.whitelist().size() && fc.whitelist().remove((int) v) != null));
        ProbeActions.registerEntity(FILTER_ADD, (ProbeActions.EntityText) (p, e, arg, text) -> set(p, e, arg, (fc, v) -> {
            ResourceLocation id = Ids.tryParse(text.strip());
            return id != null && fc.filter(id);
        }));
        ProbeActions.registerEntity(FILTER_REMOVE, (p, e, arg) -> set(p, e, arg,
                (fc, v) -> v < fc.filter().size() && fc.filter().remove((int) v) != null));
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

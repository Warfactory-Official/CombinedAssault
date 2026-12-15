package com.wf.combinedassault.weapon.kit;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.vehicle.wheel.ActionWheel;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.carry.api.Shoulder;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeInventory;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** Kit fitted / taken off at a hardpoint probe node, timed {@code install_ticks}; arg = part index << 8 | kit index. */
public final class Hardpoints {

    public static final ResourceLocation FIT = CombinedAssault.modLocation("hardpoint_fit");
    public static final ResourceLocation TAKE_OFF = CombinedAssault.modLocation("hardpoint_take_off");
    /** Probe row replacing the per-kit mount rows at {@link #WHEEL_FROM}+ owned kits; arg = part index << 8. */
    public static final ResourceLocation WHEEL = CombinedAssault.modLocation("hardpoint_wheel");
    public static final int WHEEL_FROM = 4;
    private static final String KEY = "hardpoint.combinedassault.";
    /** Eye to the hardpoint part's pivot, blocks. */
    public static final double REACH = 4.0;

    private Hardpoints() {
    }

    public static void register() {
        timed(FIT, true);
        timed(TAKE_OFF, false);
        ProbeActions.registerEntity(WHEEL, (player, entity, arg) -> unit(entity, arg) instanceof WeaponUnit unit
                && openWheel(player, unit));
    }

    /** Kit indices of {@code unit} the player can fit from what they hold; creative: all. */
    public static List<Integer> owned(Player player, WeaponUnit unit) {
        List<HardwareKit> kits = unit.hardpoint().kits();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < kits.size(); i++) {
            if (owns(player, kits.get(i))) {
                out.add(i);
            }
        }
        return out;
    }

    private static boolean owns(Player player, HardwareKit kit) {
        return player.getAbilities().instabuild || kit.matches(Carry.carried(player))
                || ProbeInventory.count(player, kit::matches) >= 1;
    }

    /** Fit picker over {@link #owned}; the pick is the same timed {@link #FIT} as a row. */
    private static boolean openWheel(ServerPlayer player, WeaponUnit unit) {
        List<Integer> owned = owned(player, unit);
        if (unit.kit() != null || owned.size() < WHEEL_FROM) {
            return false;
        }
        List<ActionWheel.Slot> slots = new ArrayList<>();
        for (int i : owned) {
            HardwareKit kit = unit.hardpoint().kits().get(i);
            slots.add(new ActionWheel.Slot(kit.stack(), kit.name(),
                    Component.translatable(KEY + "seconds", String.format(Locale.ROOT, "%.1f", kit.installTicks() / 20F)),
                    fitRefusal(player, unit, i), FIT, arg(unit, i)));
        }
        ActionWheel.open(player, unit.getVehicle(), Component.translatable(KEY + "wheel"), slots);
        return true;
    }

    public static int arg(WeaponUnit unit, int kit) {
        return unit.getIndex() << 8 | kit;
    }

    private static void timed(ResourceLocation id, boolean fit) {
        ProbeActions.registerTimedEntity(id, new ProbeActions.TimedEntity() {
            @Override
            public int ticks(ServerPlayer player, Entity entity, int arg) {
                Component refusal = refusal(player, entity, arg, fit);
                if (refusal != null) {
                    player.displayClientMessage(refusal.copy().withStyle(ChatFormatting.RED), true);
                    return 0;
                }
                WeaponUnit unit = unit(entity, arg);
                return unit.hardpoint().kits().get(fit ? arg & 0xFF : unit.kitIndex()).installTicks();
            }

            @Override
            public boolean holds(ServerPlayer player, Entity entity, int arg) {
                return refusal(player, entity, arg, fit) == null;
            }

            @Override
            public boolean perform(ServerPlayer player, Entity entity, int arg) {
                if (refusal(player, entity, arg, fit) != null) {
                    return false;
                }
                if (fit) {
                    fit(player, unit(entity, arg), arg & 0xFF);
                } else {
                    takeOff(player, unit(entity, arg));
                }
                return true;
            }
        });
    }

    @Nullable
    private static WeaponUnit unit(Entity entity, int arg) {
        return entity instanceof AbstractVehicle vehicle && vehicle.getPartUnit(arg >> 8).orElse(null) instanceof WeaponUnit
                unit && unit.isHardpoint() ? unit : null;
    }

    @Nullable
    private static Component refusal(Player player, Entity entity, int arg, boolean fit) {
        WeaponUnit unit = unit(entity, arg);
        if (unit == null) {
            return Component.translatable(KEY + "refused");
        }
        return fit ? fitRefusal(player, unit, arg & 0xFF) : takeOffRefusal(player, unit);
    }

    /** Null = kit {@code kit} may be fitted now. Same answer for the probe row and the handler. */
    @Nullable
    public static Component fitRefusal(Player player, WeaponUnit unit, int kit) {
        if (kit < 0 || kit >= unit.hardpoint().kits().size() || unit.getVehicle().isDestroyed() || unit.isDetached()) {
            return Component.translatable(KEY + "refused");
        }
        if (unit.kit() != null) {
            return Component.translatable(KEY + "occupied");
        }
        SwitchableUnit<?> door = unit.hardpointDoor();
        if (door != null && !unit.getVehicle().opened(door)) {
            return Component.translatable(KEY + "door_shut", partName(door));
        }
        Component busy = handsOff(player, unit);
        if (busy != null) {
            return busy;
        }
        HardwareKit wanted = unit.hardpoint().kits().get(kit);
        if (!owns(player, wanted)) {
            return Component.translatable(KEY + "need", wanted.name());
        }
        return null;
    }

    /** Null = the fitted kit may come off now. */
    @Nullable
    public static Component takeOffRefusal(Player player, WeaponUnit unit) {
        if (unit.kit() == null || unit.isDetached()) {
            return Component.translatable(KEY + "refused");
        }
        return handsOff(player, unit);
    }

    @Nullable
    private static Component handsOff(Player player, WeaponUnit unit) {
        if (unit.worldPivotPosition().distanceToSqr(player.getEyePosition()) > REACH * REACH) {
            return Component.translatable(KEY + "reach");
        }
        VehicleHits hits = unit.getVehicle().hits();
        if (hits != null && hits.hidden(player.getEyePosition(), VehicleHits.anchor(hits, unit))) {
            return Component.translatable(KEY + "hidden");
        }
        for (AbstractVehicle.Seat seat : unit.getVehicle().seats) {
            if (seat.partUnit == unit && seat.passengerId != -1) {
                return Component.translatable(KEY + "manned");
            }
        }
        return null;
    }

    /** Both sides: lang key as {@code PartNames} resolves it, without the client-only I18n check. */
    public static Component partName(PartUnit<?> part) {
        String id = part.getId();
        String spelled = id.replace('_', ' ');
        return Component.translatableWithFallback("part.combinedassault." + id,
                spelled.substring(0, 1).toUpperCase(Locale.ROOT) + spelled.substring(1));
    }

    /** Null = {@code door} may close: no fitted hardpoint names it. */
    @Nullable
    public static Component doorRefusal(AbstractVehicle vehicle, SwitchableUnit<?> door) {
        if (!door.isOn()) {
            return null;
        }
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part instanceof WeaponUnit unit && unit.hardpointDoor() == door && unit.kit() != null) {
                return Component.translatable("door.combinedassault.gun_fitted", HardwareKits.get(unit.kit()).name());
            }
        }
        return null;
    }

    public static Predicate<ItemStack> matcher(ResourceLocation kit) {
        HardwareKit found = HardwareKits.get(kit);
        return stack -> found != null && found.matches(stack);
    }

    /** Server, refusal checked: item taken (survival; carried first, kept on the part), kit fitted, first weapon selected. */
    public static void fit(ServerPlayer player, WeaponUnit unit, int kit) {
        HardwareKit fitted = unit.hardpoint().kits().get(kit);
        ItemStack carried = fitted.stack();
        Shoulder.stash(player);
        if (!player.getAbilities().instabuild && fitted.matches(Carry.carried(player))) {
            carried = Carry.carried(player).copy();
            Carry.set(player, ItemStack.EMPTY);
        } else if (!player.getAbilities().instabuild) {
            carried = ProbeInventory.find(player, fitted::matches).split(1);
            player.getInventory().setChanged();
        }
        unit.fitKit(kit);
        unit.setKitStack(carried);
        sound(player, unit);
    }

    /** Server, refusal checked: kit item (the stack fitted, else a fresh one) back to {@code player} (survival); wflib carry-only => carried. */
    public static void takeOff(ServerPlayer player, WeaponUnit unit) {
        ItemStack item = unit.kitStack();
        unit.fitKit(-1);
        if (!player.getAbilities().instabuild && !player.getInventory().add(item)) {
            player.drop(item, false);
        }
        sound(player, unit);
    }

    private static void sound(Player player, WeaponUnit unit) {
        var at = unit.worldPivotPosition();
        player.level().playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS,
                1.0f, 1.0f);
    }
}

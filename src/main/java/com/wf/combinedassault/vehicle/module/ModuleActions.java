package com.wf.combinedassault.vehicle.module;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeInventory;
import com.wf.wflib.probe.api.ProbeProviders;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/** Probe: install a carried fitting module in an empty slot ({@code arg} = slot), take one out. */
public final class ModuleActions {

    public static final ResourceLocation INSTALL = CombinedAssault.modLocation("module_install");
    public static final ResourceLocation REMOVE = CombinedAssault.modLocation("module_remove");
    public static final String DATA = "Modules";

    private ModuleActions() {
    }

    public static void register() {
        ProbeActions.registerEntity(INSTALL, ModuleActions::install);
        ProbeActions.registerEntity(REMOVE, ModuleActions::remove);
        ProbeProviders.addEntityData(CombinedAssault.modLocation("modules"),
                e -> e instanceof AbstractVehicle v && v.modules().size() > 0, ModuleActions::data,
                ProbeProviders.CAPABILITY_PRIORITY);
    }

    private static boolean install(ServerPlayer player, Entity entity, int slot) {
        if (!(entity instanceof AbstractVehicle vehicle) || !vehicle.mayCommand(player)) {
            return false;
        }
        VehicleModules modules = vehicle.modules();
        if (slot < 0 || slot >= modules.size() || !modules.get(slot).isEmpty()) {
            return false;
        }
        ResourceLocation kind = modules.kind(slot);
        ItemStack found = ProbeInventory.find(player, s -> VehicleModules.fits(vehicle, kind, s));
        if (found.isEmpty()) {
            return false;
        }
        ItemStack one = found.copyWithCount(1);
        if (!ProbeInventory.take(player, s -> ItemStack.isSameItemSameComponents(s, one), 1)) {
            return false;
        }
        modules.set(slot, one);
        return true;
    }

    private static boolean remove(ServerPlayer player, Entity entity, int slot) {
        if (!(entity instanceof AbstractVehicle vehicle) || !vehicle.mayCommand(player)) {
            return false;
        }
        VehicleModules modules = vehicle.modules();
        if (slot < 0 || slot >= modules.size() || modules.get(slot).isEmpty()) {
            return false;
        }
        player.getInventory().placeItemBackInInventory(modules.get(slot));
        modules.set(slot, ItemStack.EMPTY);
        return true;
    }

    /** {@code DATA}: one compound per slot (empty = none), kind under {@code Kind}. */
    private static void data(CompoundTag data, ServerPlayer player, Entity entity) {
        VehicleModules modules = ((AbstractVehicle) entity).modules();
        ListTag list = new ListTag();
        for (int i = 0; i < modules.size(); i++) {
            ItemStack stack = modules.get(i);
            CompoundTag slot = stack.isEmpty() ? new CompoundTag() : (CompoundTag) stack.save(player.registryAccess());
            slot.putString("Kind", String.valueOf(modules.kind(i)));
            list.add(slot);
        }
        data.put(DATA, list);
        data.putBoolean(DATA + "May", ((AbstractVehicle) entity).mayCommand(player));
    }
}

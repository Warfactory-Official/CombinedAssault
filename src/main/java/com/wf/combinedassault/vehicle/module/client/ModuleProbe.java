package com.wf.combinedassault.vehicle.module.client;

import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.module.ModuleActions;
import com.wf.combinedassault.vehicle.module.VehicleModules;
import com.wf.wflib.probe.api.ProbeAction;
import com.wf.wflib.probe.api.ProbeContext;
import com.wf.wflib.probe.api.ProbeInfo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Hull node rows: module slots, install a carried fit, remove; contents from server data. */
public final class ModuleProbe {

    private static final String KEY = "modules.combinedassault.";

    private ModuleProbe() {
    }

    public static void append(ProbeInfo info, ProbeContext ctx, AbstractVehicle vehicle) {
        ListTag slots = ctx.data().getList(ModuleActions.DATA, Tag.TAG_COMPOUND);
        if (slots.isEmpty()) {
            return;
        }
        boolean may = ctx.data().getBoolean(ModuleActions.DATA + "May");
        Component refused = Component.translatable("air_defense.combinedassault.not_yours");
        for (int i = 0; i < slots.size(); i++) {
            CompoundTag slot = slots.getCompound(i);
            ResourceLocation kind = ResourceLocation.parse(slot.getString("Kind"));
            Component kindName = Component.translatable(KEY + "kind." + kind.getNamespace() + "." + kind.getPath());
            ItemStack module = slot.contains("id") ? ItemStack.parse(vehicle.registryAccess(), slot).orElse(ItemStack.EMPTY)
                    : ItemStack.EMPTY;
            info.entry(Component.translatable(KEY + "slot", kindName, i + 1),
                    module.isEmpty() ? Component.translatable(KEY + "empty") : module.getHoverName());
            ProbeAction action;
            if (module.isEmpty()) {
                ItemStack carried = ctx.find(s -> VehicleModules.fits(vehicle, kind, s));
                action = ProbeAction.of(ModuleActions.INSTALL, i, carried.isEmpty()
                        ? Component.translatable(KEY + "install", kindName)
                        : Component.translatable(KEY + "install_item", carried.getHoverName()));
                if (carried.isEmpty()) {
                    action = action.unavailable(Component.translatable(KEY + "none_carried"));
                }
            } else {
                action = ProbeAction.of(ModuleActions.REMOVE, i, Component.translatable(KEY + "remove", module.getHoverName()));
            }
            info.action(may ? action : action.unavailable(refused));
        }
    }
}

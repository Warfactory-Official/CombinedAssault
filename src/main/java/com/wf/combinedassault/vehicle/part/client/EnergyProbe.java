package com.wf.combinedassault.vehicle.part.client;

import com.wf.combinedassault.energy.EnergyConfig;
import com.wf.combinedassault.energy.EnergySystem;
import com.wf.combinedassault.energy.pojo.EnergyInfo;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.probe.api.ProbeInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Hull probe rows: fuel tank, or the charge buffer of an electric vehicle. None when fuel is not consumed. */
final class EnergyProbe {

    private static final String PROBE = "probe.combinedassault.";

    private EnergyProbe() {
    }

    static void append(ProbeInfo info, AbstractVehicle vehicle) {
        if (!EnergySystem.active() || EnergyConfig.get().infiniteFuel()) {
            return;
        }
        float capacity = vehicle.energyInfo.capacityUnits();
        if (capacity <= 0) {
            return;
        }
        float stored = Mth.clamp(vehicle.rawEnergy(), 0, capacity);
        String percent = Math.round(100 * stored / capacity) + "%";
        if (vehicle.isElectric()) {
            int fe = vehicle.energyInfo.fePerUnit();
            info.entry(Component.translatable(PROBE + "charge"),
                    Component.literal(compact(stored * fe) + " / " + compact(capacity * fe) + " FE (" + percent + ")"));
            return;
        }
        float mb = stored * EnergyInfo.MB_PER_UNIT;
        Component fluid = stored <= 0 ? Component.translatable(PROBE + "fuel_empty")
                : vehicle.fuelFluid().getFluidType().getDescription();
        info.entry(Component.translatable(PROBE + "fuel"), Component.empty().append(fluid)
                .append(" " + Math.round(mb) + " / " + vehicle.energyInfo.tankCapacityMb() + " mB (" + percent + ")"));
    }

    /** Charge of an FE battery item as {@code " 42%"}; null when the item does not report one. */
    @Nullable
    static String batteryCharge(ItemStack battery) {
        IEnergyStorage fe = battery.getCapability(Capabilities.EnergyStorage.ITEM);
        if (fe == null || fe.getMaxEnergyStored() <= 0) {
            return null;
        }
        return " " + Math.round(100f * fe.getEnergyStored() / fe.getMaxEnergyStored()) + "%";
    }

    private static String compact(float value) {
        if (value >= 1_000_000) {
            return String.format(Locale.ROOT, "%.1fM", value / 1_000_000);
        }
        if (value >= 1_000) {
            return String.format(Locale.ROOT, "%.1fk", value / 1_000);
        }
        return Integer.toString(Math.round(value));
    }
}

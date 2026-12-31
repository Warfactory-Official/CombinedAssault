package com.wf.combinedassault.energy.pojo;

import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.energy.EnergyType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public class EnergyInfo {

    public static final int DEFAULT_FE_PER_UNIT = 20;
    public static final int DEFAULT_CHARGE_RATE = 4096;

    @SerializedName("energy_type")
    public String energyType = "fuel";

    @SerializedName("energy_capacity")
    public float energyCapacity = 80f;

    @SerializedName("energy_consumption_per_tick")
    public float energyConsumptionPerTick = 0.001f;

    /** Fluids this vehicle burns. Empty falls back to {@code EnergyConfig.DEFAULT_FUELS}. */
    @SerializedName("fuels")
    public List<FuelEntry> fuels = new ArrayList<>();

    /** Tank size in energy units (1 unit = 1 kg of fuel). Overrides {@code energy_capacity}. */
    @SerializedName("tank_capacity")
    public int tankCapacity = 0;

    /** Fluid behind one energy unit: scales what refuelling takes, never range or fuel mass. */
    @SerializedName("mb_per_unit")
    public int mbPerUnit = 1;

    /** FE worth one energy unit. Sets how much charge an electric vehicle's buffer holds. */
    @SerializedName("fe_per_unit")
    public int fePerUnit = 0;

    /** Ceiling on how fast charge goes in, in FE/t. */
    @SerializedName("charge_rate")
    public int chargeRate = 0;

    /** Takes a swappable battery item (FE or GT); drains into the tank regardless of {@link #energyType}. */
    @SerializedName("battery_slot")
    public boolean batterySlot = false;

    @SerializedName("cargo_tank")
    public CargoTankInfo cargoTank;

    @SerializedName("engine_particle_offsets")
    public List<Vec3> engineParticleOffsets = new ArrayList<>();

    public EnergyType type() {
        return EnergyType.parse(energyType);
    }

    public boolean isElectric() {
        return type() == EnergyType.ELECTRIC;
    }

    /** Capacity in energy units, whichever way the pack spelled it. */
    public float capacityUnits() {
        return tankCapacity > 0 ? tankCapacity : Math.max(0, energyCapacity);
    }

    public int tankCapacityMb() {
        return Math.round(capacityUnits() * mbPerUnit);
    }

    public int fePerUnit() {
        return fePerUnit > 0 ? fePerUnit : DEFAULT_FE_PER_UNIT;
    }

    public int feCapacity() {
        return (int) Math.min(Integer.MAX_VALUE, (long) (capacityUnits() * fePerUnit()));
    }

    public int chargeRateFe() {
        return chargeRate > 0 ? chargeRate : DEFAULT_CHARGE_RATE;
    }

}

package com.wf.combinedassault.energy.pojo;

import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.List;

/** {@code energy_info.cargo_tank}: bulk fluid carried for hose refuelling; the vehicle's own fuel tank is separate. */
public class CargoTankInfo {

    @SerializedName("capacity")
    public int capacity = 0;

    /** Same entry syntax as {@code fuels}; {@code efficiency} unused. */
    @SerializedName("fluids")
    public List<FuelEntry> fluids = new ArrayList<>();
}

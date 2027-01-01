package com.wf.combinedassault.weapon.data;

import com.google.gson.annotations.SerializedName;

/** RF jammer: all round, or a cone along the aim that also blinds radars standing in it. */
public class VehicleJammerWeaponData extends BaseVehicleWeaponData {

    /** Blocks. */
    @SerializedName("range")
    public double range;

    /** Full opening of the cone, degrees; 0 = all round. */
    @SerializedName("angle")
    public float angle = 0.0f;

    /** Share of a radar's range at which it still sees through; datalinks take the fourth power. */
    @SerializedName("range_left")
    public float rangeLeft = 0.1f;

    @SerializedName("energy_per_tick")
    public float energyPerTick = 0.0f;

    public boolean directional() {
        return angle > 0;
    }

    @Override
    protected boolean needsReload() {
        return false;
    }

    @Override
    public void loaded() {
        super.loaded();
        if (range <= 0 || angle < 0 || angle >= 360 || rangeLeft < 0 || rangeLeft >= 1) {
            throw new IllegalStateException("jammer weapon: range " + range + ", angle " + angle + ", range_left " + rangeLeft);
        }
    }
}

package com.wf.combinedassault.weapon.part.data;

import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.vehicle.crew.WeaponLoading;
import com.wf.combinedassault.vehicle.part.data.RotatableUnitPojo;
import com.wf.combinedassault.weapon.pojo.Bolt;
import com.wf.combinedassault.weapon.pojo.Eject;
import com.wf.combinedassault.weapon.pojo.IndirectFirePojo;
import com.wf.combinedassault.weapon.pojo.WeaponInfo;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class WeaponUnitPojo extends RotatableUnitPojo {

    @SerializedName("bolts")
    public List<Bolt> bolts = null;

    @SerializedName("ejects")
    public List<Eject> ejects = List.of();

    @SerializedName("ammo_capacity")
    public int ammoCapacity = -1;

    @SerializedName("firing_mode")
    public WeaponUnitData.FiringMode firingMode = WeaponUnitData.FiringMode.RIPPLE;

    @SerializedName("cold_launch_time_tick")
    public int coldLaunchTimeTick = 0;

    @SerializedName("cold_launch_velocity")
    public Vec3 coldLaunchVelocity = new Vec3(0, -1, 0);

    @SerializedName("parent_weapon_unit_aim")
    public boolean parentWeaponUnitAim = false;

    /** Weapon part this gun is laid and fired with, one shot at a time in turn; its own gunner can split it off. */
    @SerializedName("follows")
    public String follows = null;

    @SerializedName("optical_sight_offset")
    public Vec3 opticalSightOffset = Vec3.ZERO;

    @SerializedName("operator_view_offset")
    public Vec3 operatorViewOffset = Vec3.ZERO;

    @SerializedName("operator_on_weapon_unit")
    public boolean operatorOnWeaponUnit = true;

    @SerializedName("lock_sensor_type")
    public WeaponUnitData.LockSensorType lockSensorType = WeaponUnitData.LockSensorType.NONE;

    @SerializedName("optical_sight_type")
    public WeaponUnitData.OpticalSightType opticalSightType;

    @SerializedName("with_stabilizer")
    public boolean withStabilizer = false;

    @SerializedName("with_focus_locker")
    public boolean withFocusLocker = false;

    @SerializedName("with_thermal_imager")
    public boolean withThermalImager = false;

    @SerializedName("with_night_vision")
    public boolean withNightVision = false;

    @SerializedName("with_ir")
    public boolean withIr = false;

    @SerializedName("loading")
    public WeaponLoading loading = WeaponLoading.SELF;

    @SerializedName("zoom_min")
    public float zoomMin = 1;

    @SerializedName("zoom_max")
    public float zoomMax = 8;

    @SerializedName("crosshair_style")
    public WeaponUnitData.CrosshairStyle crosshairStyle = WeaponUnitData.CrosshairStyle.CIRCLE;

    @SerializedName("handling")
    public WeaponUnitData.Handling handling = WeaponUnitData.Handling.REMOTE;

    /** Absent => no picture-in-picture sight. */
    @SerializedName("optic")
    public OpticSpec optic = null;

    /** Absent => no laser rangefinder. */
    @SerializedName("rangefinder")
    public RangefinderPojo rangefinder = null;

    public static final class RangefinderPojo {
        /** {@code info}: reading only; {@code zero}: reading also zeroes the gun. */
        @SerializedName("mode")
        public String mode = "zero";
        @SerializedName("max_range")
        public float maxRange = 4000;
    }

    /** Absent => direct fire only. */
    @SerializedName("indirect_fire")
    public IndirectFirePojo indirectFire = null;

    /** Absent => no automatic interception, no interceptor lock pick. */
    @SerializedName("air_defense")
    public AirDefensePojo airDefense = null;

    /** Absent => no unmanned engagement. */
    @SerializedName("vehicle_ai")
    public VehicleAIPojo vehicleAI = null;

    @SerializedName("weapons")
    public List<WeaponInfo> weapons = List.of();

    /** Kits fitted here ({@code HardwareKits.expand} filled {@code weapons} / {@code mounts} from them). */
    @SerializedName("hardpoint")
    public JsonObject hardpoint = null;

}

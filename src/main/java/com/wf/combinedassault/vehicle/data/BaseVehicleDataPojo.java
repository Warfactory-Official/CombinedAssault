package com.wf.combinedassault.vehicle.data;

import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import com.wf.combinedassault.ballistics.addon.AddonMountInfo;
import com.wf.combinedassault.ballistics.pojo.DefenseStats;
import com.wf.combinedassault.cargo.pojo.CargoInfo;
import com.wf.combinedassault.cargo.pojo.StorageInfo;
import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.deck.pojo.MountZoneInfo;
import com.wf.combinedassault.dynamics.pojo.PhysicsInfo;
import com.wf.combinedassault.energy.pojo.EnergyInfo;
import com.wf.combinedassault.pack.part.PartUnitEntry;
import com.wf.combinedassault.service.ServiceInfo;
import com.wf.combinedassault.tow.TowInfo;
import com.wf.combinedassault.vehicle.pojo.MountableInfo;
import com.wf.combinedassault.vehicle.pojo.NetworkNodeInfo;
import com.wf.combinedassault.vehicle.pojo.RemoteInfo;
import com.wf.combinedassault.vehicle.pojo.ViewInfo;
import com.wf.combinedassault.vehicle.screen.ScreenInfo;
import com.wf.combinedassault.weapon.pojo.LoadoutInfo;
import com.wf.combinedassault.crane.BoomCraneData;
import com.wf.wflib.armor.api.hull.HullProfile;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class BaseVehicleDataPojo {

    @SerializedName("max_health")
    public float maxHealth = 100f;

    @SerializedName("view_info")
    public ViewInfo viewInfo = new ViewInfo();

    @SerializedName("energy_info")
    public EnergyInfo energyInfo = new EnergyInfo();

    @SerializedName("physics_info")
    public PhysicsInfo physicsInfo = new PhysicsInfo();

    @SerializedName("defense_stats")
    public DefenseStats defenseStats = new DefenseStats();

    @SerializedName("armor")
    public HullProfile armor = new HullProfile();

    @SerializedName("storage")
    public StorageInfo storage = new StorageInfo();

    /** Repairs what stands beside it. */
    @SerializedName("service")
    public ServiceInfo service = null;

    /** ERA and slat mount points. */
    @SerializedName("addon_armor")
    public List<AddonMountInfo> addonArmor = List.of();

    /** Places on this vehicle where other vehicles can be bolted down. */
    @SerializedName("mount_points")
    public List<MountPointInfo> mountPoints = List.of();

    /** Areas where other vehicles can be bolted down anywhere inside. */
    @SerializedName("mount_zones")
    public List<MountZoneInfo> mountZones = List.of();

    /** Whether this vehicle can itself be bolted onto someone else's mount point. */
    @SerializedName("mountable")
    public MountableInfo mountable = new MountableInfo();

    /** What this vehicle can tow and what can tow it. */
    @SerializedName("towing")
    public TowInfo towing = new TowInfo();

    /** Absent => no crane. */
    @SerializedName("crane")
    public BoomCraneData crane;

    /** Model screen id => binding ({@link ScreenInfo}). */
    @SerializedName("screens")
    public Map<String, ScreenInfo> screens = Map.of();

    @SerializedName("cargo")
    public CargoInfo cargo = CargoInfo.NONE;

    /** Absent => manned. */
    @SerializedName("remote")
    public RemoteInfo remote;

    /** Absent => joins networks, extends none. */
    @SerializedName("network_node")
    public NetworkNodeInfo networkNode;

    /** Seconds to breach this vehicle's lock; null => server config. */
    @SerializedName("fire_suppression")
    public int fireSuppression = 0;

    @SerializedName("breach_seconds")
    public Integer breachSeconds = null;

    @SerializedName("pickup")
    public boolean pickup = false;

    /** Its spawn item is a wflib carry-only item: carried in both hands in survival, never in the inventory. */
    @SerializedName("carry")
    public boolean carry = false;

    @SerializedName("loadouts")
    public List<LoadoutInfo> loadouts = List.of();

    @SerializedName("can_wade")
    public boolean canWade = false;

    /** Watertight room, vehicle frame, m: x0, z0, x1, z1. No water surface drawn in it for an eye inside. */
    @SerializedName("dry_cabin")
    public float[] dryCabin;

    @SerializedName("with_warning_receiver")
    public boolean withWarningReceiver = false;

    @SerializedName("protect_passenger")
    public boolean protectPassenger = true;

    /** Switchable part ids: boarding only through one, open and within reach. */
    @SerializedName("entry")
    public List<String> entry = List.of();

    /** Interaction id -> {node, name?, actions}; parsed by {@code InteractionTypes}. */
    @SerializedName("interactions")
    public LinkedHashMap<String, JsonObject> interactions = new LinkedHashMap<>();

    @SerializedName("experimental")
    public boolean experimental = false;

    @SerializedName("center_offset")
    public Vec3 centerOffset = Vec3.ZERO;

    @SerializedName("parts")
    public List<PartUnitEntry<?, ?>> parts = List.of();

}

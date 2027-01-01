package com.wf.combinedassault.weapon.part;

import com.mojang.math.Axis;
import com.wf.combinedassault.airdefense.AirDefense;
import com.wf.combinedassault.vehicleai.VehicleAI;
import com.wf.combinedassault.ballistics.component.ComponentDamage;
import com.wf.combinedassault.ballistics.component.ComponentState;
import com.wf.combinedassault.ballistics.component.StationSupport;
import com.wf.combinedassault.ballistics.hit.ModelData;
import com.wf.combinedassault.dynamics.structure.VehicleCubeGroup;
import com.wf.combinedassault.indirect.*;
import com.wf.combinedassault.indirect.client.FireMissions;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.pack.sync.SyncDataHolder;
import com.wf.combinedassault.pack.sync.SyncDataSerializers;
import com.wf.combinedassault.pack.weapon.VehicleWeaponIndex;
import com.wf.combinedassault.radar.RadarUnit;
import com.wf.combinedassault.radar.ReconBridge;
import com.wf.combinedassault.vehicle.LocalVehiclePlayer;
import com.wf.combinedassault.vehicle.VehicleContent;
import com.wf.combinedassault.vehicle.audio.CueLoop;
import com.wf.combinedassault.vehicle.audio.VehicleSounds;
import com.wf.combinedassault.vehicle.crew.WeaponLoading;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.event.VehicleFireEvent;
import com.wf.combinedassault.vehicle.hands.RiderHand;
import com.wf.combinedassault.vehicle.message.ClientStationAction;
import com.wf.combinedassault.vehicle.message.ClientVehicleCommand;
import com.wf.combinedassault.vehicle.message.VehicleCommand;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.RotatableUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.vehicle.pojo.WarnType;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.CcipUtil;
import com.wf.combinedassault.weapon.VehicleMissile;
import com.wf.combinedassault.weapon.VehicleWeaponAgent;
import com.wf.combinedassault.weapon.barrel.GunBarrel;
import com.wf.combinedassault.weapon.kit.HardwareKit;
import com.wf.combinedassault.weapon.kit.HardwareKits;
import com.wf.combinedassault.weapon.message.ServerVehicleFire;
import com.wf.combinedassault.weapon.ordnance.Munitions;
import com.wf.combinedassault.weapon.part.data.OpticSpec;
import com.wf.combinedassault.weapon.part.data.WeaponUnitData;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.combinedassault.weapon.pojo.Bolt;
import com.wf.combinedassault.weapon.pojo.Eject;
import com.wf.combinedassault.weapon.seeker.ElectroOptical;
import com.wf.combinedassault.weapon.seeker.Infrared;
import com.wf.combinedassault.weapon.seeker.Radar;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.audio.api.WfAudio;
import com.wf.wflib.cam.api.CameraMode;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.missile.api.SeekerMode;
import com.wf.wflib.missile.api.client.SimGhostEntities;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.sim.api.SimTargets;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

public class WeaponUnit extends RotatableUnit<WeaponUnitData> {

    /** No bolts declared: fire from the pitch pivot. */
    private static final List<Bolt> PIVOT_BOLT = List.of(new Bolt(Vec3.ZERO, 0, 0, 0));
    private int ammoCapacity;
    private int currentBoltIndex;
    private WeaponUnitData.FiringMode firingMode;
    private final int coldLaunchTimeTick;
    private final Vec3 coldLaunchVelocity;
    /** Camera offset from the pivot, ADS (scoped) view. */
    private Vec3 opticalSightOffset;
    /** Camera offset from the pivot, operator view. */
    private Vec3 operatorViewOffset;
    private boolean operatorOnWeaponUnit = true;
    public WeaponUnitData.OpticalSightType opticalSightType;
    private boolean withStabilizer;
    private boolean withFocusLocker;
    private boolean withThermalImager;
    private boolean withNightVision;
    private boolean withIr;
    private WeaponLoading loading;
    private float zoomMin;
    private float zoomMax;
    private float zoom;
    private WeaponUnit parentWeaponUnit;
    private final List<WeaponUnit> subWeaponUnits = new ArrayList<>();
    @Nullable
    private WeaponUnit leader, follower;
    private boolean split;
    private WeaponUnitData.LockSensorType lockSensorType;
    private Vec3 focusLockPos;
    private Entity lockedEntity;
    private int loseLockTick;
    private boolean parentWeaponUnitAim;
    private final List<RadarUnit> radarUnits = new ArrayList<>();
    private boolean seekerOn;
    private int lockCoolingTick;
    private Vec3 worldAimVec = Vec3.ZERO;
    private Vec3 worldVec = Vec3.ZERO;
    /** Third-person crosshair only. */
    public WeaponUnitData.CrosshairStyle crosshairStyle;
    private VehicleCubeGroup xTurnGroup;
    /** |aim pitch| beyond this => yaw undefined, held. */
    private static final float NEAR_VERTICAL = 85.0f, LAID_VERTICAL = 89.95f;
    public float xBarrelSelfRot;
    public float yBarrelSelfRot;
    public final List<AbstractVehicleWeapon<?>> weapons = new ArrayList<>();
    public final List<AbstractVehicleWeapon<?>> secondaryWeapons = new ArrayList<>();
    public final List<AbstractVehicleWeapon<?>> fullSalvoWeapons = new ArrayList<>();
    public final List<AbstractVehicleWeapon<?>> independentWeapons = new ArrayList<>();
    public final List<AbstractVehicleWeapon<?>> indexedWeapons = new ArrayList<>();
    public final Map<AbstractVehicleWeapon<?>, WeaponBayUnit> weaponBayUnits = new HashMap<>();
    private final Map<AbstractVehicleWeapon<?>, String> salvoGroups = new HashMap<>();
    private final Map<AbstractVehicleWeapon<?>, List<AbstractVehicleWeapon<?>>> salvos = new HashMap<>();
    private int currentWeaponIndex = -1;
    public SyncDataHolder<Integer> currentWeaponIndexHolder;
    private int currentSecondaryWeaponIndex = -1;
    public SyncDataHolder<Integer> currentSecondaryIndexHolder;
    public boolean rotByAim = true;
    public Vec3 weaponHitPos;
    public Vec3 weaponHitPosO;
    public int ignoreRemoteRotTick;
    @OnlyIn(Dist.CLIENT)
    private CueLoop irTrackAlarm;
    private final GunLaying indirectFire = new GunLaying();
    /** Blocks; 0 = boresight. Root's governs its sub units. */
    public static final int ZERO_STEP = 100;
    private static final long RANGE_SHOW_NANOS = 5_000_000_000L;
    // TODO: zero client-local, unsynced => other clients' sight feeds show the bore line.
    private int zeroRange;
    private float zeroElevation;
    private int zeroSolved = -1;
    @Nullable
    private RoundSpec zeroSpec;
    @Nullable
    private final AirDefense airDefense;
    @Nullable
    private final VehicleAI vehicleAI;
    /** Hardpoint-free station data; {@link #data} = its variant for the fitted kit. */
    private final WeaponUnitData base;
    /** Index into the hardpoint's kits; -1 = none fitted. */
    private int kit = -1;
    private final Map<AbstractVehicleWeapon<?>, ResourceLocation> weaponKits = new HashMap<>();
    /** Server: the carried stack the fitted kit came from; empty = a fresh one ({@code fitted} at spawn, creative). */
    private ItemStack kitStack = ItemStack.EMPTY;
    /** Hardpoint {@code door}; null = none. */
    @Nullable
    private SwitchableUnit<?> hardpointDoor;
    /** Client: operator's standing fire mission. */
    @Nullable
    private FireMission fireMission;

    public WeaponUnit(int index, AbstractVehicle vehicle, WeaponUnitData data) {
        super(index, vehicle, data);
        this.base = data;
        this.coldLaunchTimeTick = data.getColdLaunchTimeTick();
        this.coldLaunchVelocity = data.getColdLaunchVelocity();
        this.parentWeaponUnitAim = data.isParentWeaponUnitAim();
        if (data.getHardpoint() != null) {
            this.kit = data.getHardpoint().indexOf(data.getHardpoint().fitted());
            this.data = data.variant(kit());
        }
        bindStation();
        this.getSyncData().define(SyncDataSerializers.INT, this::applyKit, () -> kit, -1);
        this.airDefense = data.getAirDefense() == null ? null : new AirDefense(this, data.getAirDefense());
        this.vehicleAI = data.getVehicleAI() == null ? null : new VehicleAI(this, data.getVehicleAI());
        this.currentWeaponIndexHolder = this.getSyncData().define(
                SyncDataSerializers.INT,
                this::setCurrentWeaponIndex,
                this::getCurrentWeaponIndex,
                currentWeaponIndex
        );
        this.currentSecondaryIndexHolder = this.getSyncData().define(
                SyncDataSerializers.INT,
                this::setCurrentSecondaryWeaponIndex,
                this::getCurrentSecondaryWeaponIndex,
                currentSecondaryWeaponIndex
        );
        this.getSyncData().define(SyncDataSerializers.BOOLEAN, v -> split = v, () -> split, false);
        currentWeaponIndex = 0;
        currentSecondaryWeaponIndex = 0;
    }

    @Override
    public void buildStructure(Map<VehicleCubeGroup, VehicleCubeGroup> vehicleCubeGroupCopy) {
        super.buildStructure(vehicleCubeGroupCopy);
        this.xTurnGroup = vehicleCubeGroupCopy.get(data.getRawXTurnGroup());
        if (this.xTurnGroup != null) {
            Vector3f barrelSelfRot = new Vector3f();
            this.xTurnGroup.baseRotation.getEulerAnglesYXZ(barrelSelfRot);
            this.xBarrelSelfRot = (float) Math.toDegrees(barrelSelfRot.x);
            this.yBarrelSelfRot = (float) Math.toDegrees(-barrelSelfRot.y);
        }
    }

    /** {@link #data}'s station keys into the copied fields (kit fitted / taken off); aim and zoom kept in range. */
    private void bindStation() {
        WeaponUnitData d = data;
        this.seatRot = d.getSeatRot();
        this.seatOffset = d.getSeatOffset();
        this.dismountOffset = d.getDismountOffset();
        var rotInfo = d.getRotInfo();
        this.xRotSpeed = rotInfo.xRotSpeed;
        this.yRotSpeed = rotInfo.yRotSpeed;
        this.xRotMax = rotInfo.xRotMax;
        this.xRotMin = rotInfo.xRotMin;
        this.yRotMax = rotInfo.yRotMax;
        this.yRotMin = rotInfo.yRotMin;
        this.needPower = rotInfo.needPower;
        this.ammoCapacity = d.getAmmoCapacity();
        this.firingMode = d.getFiringMode();
        Vec3 kitSight = base.getKitSight(kit());
        this.opticalSightOffset = kitSight != null ? kitSight : d.getOpticalSightOffset();
        this.operatorViewOffset = d.getOperatorViewOffset();
        this.operatorOnWeaponUnit = d.isOperatorOnWeaponUnit();
        this.lockSensorType = d.getLockSensorType();
        this.opticalSightType = d.getOpticalSightType();
        this.withStabilizer = d.withStabilizer();
        this.withFocusLocker = d.withFocusLocker();
        this.withThermalImager = d.withThermalImager();
        this.withNightVision = d.withNightVision();
        this.withIr = d.withIr();
        this.loading = d.getLoading();
        this.zoomMin = d.getZoomMin();
        this.zoomMax = d.getZoomMax();
        this.zoom = Math.max(zoomMin, Math.min(zoomMax, zoom == 0 ? zoomMin : zoom));
        this.crosshairStyle = d.getCrosshairStyle();
        this.xAimRot = Math.max(xRotMin, Math.min(xRotMax, xAimRot));
        this.xRot = Math.max(xRotMin, Math.min(xRotMax, xRot));
    }

    public boolean isHardpoint() {
        return base.getHardpoint() != null;
    }

    @Nullable
    public HardwareKits.Hardpoint hardpoint() {
        return base.getHardpoint();
    }

    /** Fitted kit; null = none, or no hardpoint. */
    @Nullable
    public ResourceLocation kit() {
        return kit < 0 ? null : base.getHardpoint().kits().get(kit).id();
    }

    public int kitIndex() {
        return kit;
    }

    /** Fitted kit as carried: the stack it was fitted from, else a fresh one; empty without a kit. */
    public ItemStack kitStack() {
        HardwareKit fitted = HardwareKits.get(kit());
        return fitted == null ? ItemStack.EMPTY : kitStack.isEmpty() ? fitted.stack() : kitStack.copy();
    }

    public void setKitStack(ItemStack stack) {
        this.kitStack = stack;
    }

    @Nullable
    public SwitchableUnit<?> hardpointDoor() {
        return hardpointDoor;
    }

    /** {@code weapon} is the part's own or the fitted kit's. */
    public boolean carries(AbstractVehicleWeapon<?> weapon) {
        ResourceLocation from = weaponKits.get(weapon);
        return from == null || from.equals(weapon.getWeaponUnit().kit());
    }

    /** Fitted kit's weapon, also when another station fires it; no hardpoint => {@link #currentWeapon()}. */
    @Nullable
    public AbstractVehicleWeapon<?> mountedWeapon() {
        if (!isHardpoint() || hardpoint().firedBy() == null) {
            return currentWeapon();
        }
        List<AbstractVehicleWeapon<?>> all = parentWeaponUnit.weapons;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getWeaponUnit() == this && parentWeaponUnit.carries(all.get(i))) {
                return all.get(i);
            }
        }
        return null;
    }

    /** Index into {@link #weapons} of the first one on the vehicle hung on {@code part} (null = any); -1 = none. */
    private int firstCarried(@Nullable WeaponUnit part) {
        for (int i = 0; i < weapons.size(); i++) {
            if ((part == null || weapons.get(i).getWeaponUnit() == part) && carries(weapons.get(i))) {
                return i;
            }
        }
        return -1;
    }

    /** Both sides (sync setter): {@code index} fitted, -1 = none; its station bound. */
    private void applyKit(int index) {
        if (index == kit) {
            return;
        }
        kit = index;
        data = base.variant(kit());
        bindStation();
    }

    /** Server: {@code index} fitted (-1 = taken off); its first weapon selected, else the station's next one left. */
    public void fitKit(int index) {
        applyKit(index);
        kitStack = ItemStack.EMPTY;
        WeaponUnit station = hardpoint().firedBy() == null ? this : parentWeaponUnit;
        int pick = station.firstCarried(kit() == null ? null : this);
        if (pick >= 0 && (kit() != null || station.currentWeaponId() == null)) {
            station.selectWeaponIndex(false, pick, true);
        }
    }

    public void switchWeapon(boolean secondary, boolean next, boolean modding) {
        int size = secondary ? secondaryWeapons.size() : weapons.size();
        if (size < 2) {
            WeaponUnit second = leader != null ? this : follower;
            if (secondary && second != null) {
                second.split = !second.split;
            }
            return;
        }
        int at = secondary ? currentSecondaryWeaponIndex : currentWeaponIndex;
        for (int step = 1; step < size; step++) {
            int index = Math.floorMod(at + (next ? step : -step), size);
            AbstractVehicleWeapon<?> candidate = (secondary ? secondaryWeapons : weapons).get(index);
            if (salvo(candidate).getFirst() != candidate) {
                continue;
            }
            if (secondary || carries(candidate)) {
                selectWeaponIndex(secondary, index, modding);
                return;
            }
        }
    }

    /** Laid and fired by the leader's gunner. */
    public boolean following() {
        return leader != null && (!split || getOwner() == null);
    }

    @Nullable
    private WeaponUnit linked() {
        return following() ? leader : follower != null && follower.following() ? follower : null;
    }

    @Override
    @Nullable
    public LivingEntity gunner() {
        return following() ? leader.getOwner() : getOwner();
    }

    /** What the main trigger fires now. Linked guns: the one that has waited longer, a shot interval apart. */
    public List<AbstractVehicleWeapon<?>> trigger() {
        AbstractVehicleWeapon<?> own = currentWeapon();
        if (own == null || following()) {
            return List.of();
        }
        AbstractVehicleWeapon<?> other = linked() == null ? null : follower.currentWeapon();
        if (other == null) {
            return salvo(own);
        }
        if (own.isCoolingDown() || other.isCoolingDown()) {
            return List.of();
        }
        boolean next = own.hasAmmo() == other.hasAmmo() ? other.lastShot() < own.lastShot() : other.hasAmmo();
        return List.of(next ? other : own);
    }

    /** One trigger pull with {@code weapon} current: its {@code salvo} group on the same trigger, else itself. */
    public List<AbstractVehicleWeapon<?>> salvo(AbstractVehicleWeapon<?> weapon) {
        return salvos.computeIfAbsent(weapon, w -> {
            String group = salvoGroups.get(w);
            if (group == null) {
                return List.of(w);
            }
            List<AbstractVehicleWeapon<?>> members = new ArrayList<>();
            for (AbstractVehicleWeapon<?> other : secondaryWeapons.contains(w) ? secondaryWeapons : weapons) {
                if (group.equals(salvoGroups.get(other))) {
                    members.add(other);
                }
            }
            return List.copyOf(members);
        });
    }

    public void selectWeaponIndex(boolean secondary, int index, boolean modding) {
        if (secondary) {
            this.getCurrentSecondaryWeapon().ifPresent(AbstractVehicleWeapon::onSwitchFrom);
            setCurrentSecondaryWeaponIndex(index);
            this.getCurrentSecondaryWeapon().ifPresent(AbstractVehicleWeapon::onSwitchTo);
        } else {
            this.getCurrentWeapon().ifPresent(AbstractVehicleWeapon::onSwitchFrom);
            setCurrentWeaponIndex(index);
            this.getCurrentWeapon().ifPresent(AbstractVehicleWeapon::onSwitchTo);
        }
        SoundSpec cue = modding ? getCurrentWeapon().get().getData().sound("reload") : VehicleSounds.SELECT_WEAPON;
        if (cue != null) {
            VehicleSounds.at(vehicle, worldPivotPosition(), cue, AudioCategory.WEAPONS);
        }
        if (getOwner() instanceof Player player) {
            (secondary ? getCurrentSecondaryWeapon() : getCurrentWeapon()).ifPresent(weapon -> player.displayClientMessage(Component.translatable("tips.use_weapon", weapon.getDisplayName()), true));
        }
    }

    public void initWeapon(int index) {
        if (index < 0 || index >= weapons.size() || index == currentWeaponIndex) {
            return;
        }
        this.currentWeaponIndex = index;
    }

    @Override
    public void combineAndInit(Map<String, PartUnit<?>> partUnitsView, AbstractVehicle vehicle) {
        super.combineAndInit(partUnitsView, vehicle);
        String door = isHardpoint() ? hardpoint().door() : null;
        if (door != null) {
            if (!(partUnitsView.get(door) instanceof SwitchableUnit<?> switchable)) {
                throw new IllegalArgumentException("part " + getId() + ": hardpoint door " + door + " is not a switchable part");
            }
            this.hardpointDoor = switchable;
            if (kit >= 0) {
                switchable.setOn(true);
            }
        }
        if (data.getFollows() != null) {
            if (!(partUnitsView.get(data.getFollows()) instanceof WeaponUnit unit) || unit == this || unit.follower != null
                    || unit.data.getFollows() != null) {
                throw new IllegalArgumentException("part " + getId() + ": follows " + data.getFollows() + ", not a free weapon part");
            }
            leader = unit;
            unit.follower = this;
        }
        int index = 0;
        WeaponUnit parentWeaponUnit = this;
        for (var weaponInfo : data.getWeapons()) {
            if (weaponInfo.id == null && weaponInfo.partUnitId != null) {
                if (partUnitsView.get(weaponInfo.partUnitId) instanceof WeaponUnit agentWeaponUnit && agentWeaponUnit != parentWeaponUnit) {
                    if (agentWeaponUnit.getParentWeaponUnit() == null) {
                        agentWeaponUnit.setParentWeaponUnit(parentWeaponUnit);
                    }
                    parentWeaponUnit.addSubWeaponUnit(agentWeaponUnit);
                    if (agentWeaponUnit.data.getWeapons().isEmpty()) {
                        continue;
                    }
                    VehicleWeaponAgent weaponAgent = new VehicleWeaponAgent(vehicle, agentWeaponUnit, index);
                    if (weaponInfo.secondary) {
                        secondaryWeapons.add(weaponAgent);
                    } else {
                        weapons.add(weaponAgent);
                    }
                    if (weaponInfo.fullSalvo) {
                        fullSalvoWeapons.add(weaponAgent);
                    }
                    if (weaponInfo.salvo != null) {
                        salvoGroups.put(weaponAgent, weaponInfo.salvo);
                    }
                    indexedWeapons.add(weaponAgent);
                    if (weaponInfo.weaponBayUnitId != null
                            && partUnitsView.get(weaponInfo.weaponBayUnitId) instanceof WeaponBayUnit weaponBayUnit) {
                        weaponBayUnits.put(weaponAgent, weaponBayUnit);
                    }
                    index += 1;
                }
            }
            else {
                VehicleWeaponIndex<?, ?> vehicleWeaponIndex = CommonAssetsManager.vehicleWeaponManager().getIndex(weaponInfo.id).orElse(null);
                if (vehicleWeaponIndex != null) {
                    AbstractVehicleWeapon<?> weapon;
                    if (weaponInfo.partUnitId != null
                            && partUnitsView.get(weaponInfo.partUnitId) instanceof WeaponUnit subWeaponUnit
                            && subWeaponUnit != parentWeaponUnit) {
                        if (subWeaponUnit.getParentWeaponUnit() == null) {
                            subWeaponUnit.setParentWeaponUnit(parentWeaponUnit);
                        }
                        parentWeaponUnit.addSubWeaponUnit(subWeaponUnit);
                        weapon = vehicleWeaponIndex.create(vehicle, subWeaponUnit, index, weaponInfo.saveId);
                    } else {
                        weapon = vehicleWeaponIndex.create(vehicle, parentWeaponUnit, index, weaponInfo.saveId);
                    }
                    weapon.bindParts(partUnitsView);
                    weapon.defineSyncData(this.getSyncData());
                    weapon.setRoundBones(weaponInfo.roundBones);
                    if (vehicleWeaponIndex.data().independent) {
                        independentWeapons.add(weapon);
                    } else if (weaponInfo.secondary) {
                        secondaryWeapons.add(weapon);
                    } else {
                        weapons.add(weapon);
                    }
                    if (weaponInfo.kit != null) {
                        weaponKits.put(weapon, weaponInfo.kit);
                    }
                    if (weaponInfo.fullSalvo) {
                        fullSalvoWeapons.add(weapon);
                    }
                    if (weaponInfo.salvo != null) {
                        salvoGroups.put(weapon, weaponInfo.salvo);
                    }
                    indexedWeapons.add(weapon);
                    if (weaponInfo.weaponBayUnitId != null
                            && partUnitsView.get(weaponInfo.weaponBayUnitId) instanceof WeaponBayUnit weaponBayUnit) {
                        weaponBayUnits.put(weapon, weaponBayUnit);
                    }
                    index += 1;
                }
            }
        }
        for (String subPartUnitId : data.getSubPartUnitIds()) {
            if (partUnitsView.get(subPartUnitId) instanceof RadarUnit radarUnit) {
                radarUnits.add(radarUnit);
                addSubPartUnit(radarUnit);
                radarUnit.setParentPartUnit(this);
            }
        }
        // Ringless sub-turret: no own structureGroup, pivots via the parent's xTurnGroup.
        for (PartUnit<?> partUnit : partUnitsView.values()) {
            if (partUnit instanceof WeaponUnit weaponUnit) {
                if (weaponUnit.structureGroup == null && weaponUnit.xTurnGroup != null) {
                    if (structureGroup != null && structureGroup.children.contains(weaponUnit.xTurnGroup)) {
                        attPartUnits.add(weaponUnit);
                        weaponUnit.basePartUnit = this;
                    }
                }
            }
        }
        // Spawn-fitted kit: its first weapon, not index 0 (another kit's => nothing fires).
        currentWeaponIndex = Math.max(0, firstCarried(null));
    }

    @Override
    public void tick() {
        if (vehicle.level().isClientSide()) {
            tickLocalAim();
        } else {
            if (vehicle.tickCount % 2 == 0 && getLockSensorType() == WeaponUnitData.LockSensorType.RF && !radarUnits.isEmpty()) {
                RadarUnit mainRadarUnit = getMainRadarUnit();
                if (mainRadarUnit.getLockedEntity() instanceof AbstractVehicle target) {
                    ReconBridge.send(target, vehicle.getId(), target.getId(), WarnType.RADAR_LOCK, mainRadarUnit.getRadarType());
                }
            }
            if (airDefense != null) {
                airDefense.tick();
            }
            if (vehicleAI != null) {
                wakeEngine();
                vehicleAI.tick();
            }
            if (lockedEntity != null) {
                SimTargets.keep(lockedEntity);
            }
        }
        super.tick();
        for (int i = 0; i < indexedWeapons.size(); i++) {
            AbstractVehicleWeapon<?> weapon = indexedWeapons.get(i);
            // Unfitted kit gun: no reload from the stores, barrel state frozen until refit.
            if (carries(weapon)) {
                weapon.tick();
            }
        }
    }

    /** Power only comes from the running engine: an enabled powered station starts it, once a second. */
    private void wakeEngine() {
        if (needPower && vehicle.tickCount % 20 == 0 && vehicleAI.mode() != VehicleAI.Mode.OFF
                && !vehicle.isEngineOn() && !vehicle.hasPower() && vehicle.getEnergy() > 0) {
            vehicle.toggleEngine(true);
        }
    }

    @Override
    protected void tickRot() {
        super.tickRot();
        if (withStabilizer && gunner() != null
                && !isDestroyed() && (!needPower || vehicle.hasPower())
                && VectorUtil.angleBetween(worldAimVec, worldVec) < Math.PI / 36) {
            Vec2 aimLocalRot = worldVecToLocalRot(worldAimVec);
            Vec2 currentLocalRot = worldVecToLocalRot(worldVec);
            Vec2 error = aimError();
            float targetXRot = Mth.approachDegrees(currentLocalRot.x, aimLocalRot.x + error.x, xRotSpeed);
            float targetYRot = Mth.approachDegrees(currentLocalRot.y, aimLocalRot.y + error.y, yRotSpeed);
            targetXRot = Mth.clamp(targetXRot, xRotMin - xSelfRot, xRotMax - xSelfRot);
            targetYRot = clampYaw(targetYRot, yRotMin - ySelfRot, yRotMax - ySelfRot);
            setXAimRot(targetXRot);
            setYAimRot(targetYRot);
            setXRot(targetXRot);
            setYRot(targetYRot);
            float dXRot = xRot - xRotO;
            float dYRot = yRot - yRotO;
            if (Math.abs(dXRot) > 180) {
                xRotO += Math.signum(dXRot) * 360;
            }
            if (Math.abs(dYRot) > 180) {
                yRotO += Math.signum(dYRot) * 360;
            }
            updateRot();
        }
        worldVec = worldVec();
    }

    @Override
    protected float traverse() {
        return StationSupport.powered(this) ? super.traverse() : 0;
    }

    @Override
    protected Vec2 aimError() {
        return StationSupport.aimError(this, StationSupport.sensor(this));
    }

    @Override
    protected void tickRemoteRot() {
        if (!vehicle.level().isClientSide()) {
            return;
        }
        if (ignoreRemoteRotTick > 0 && VectorUtil.angleBetween(worldVec(xRemoteAimRot, yRemoteAimRot), worldVec) < Math.PI / 36) {
            ignoreRemoteRotTick -= 1;
            return;
        } else {
            ignoreRemoteRotTick = 0;
        }
        if (!aimedLocally() || !rotByAim) {
            xAimRot = xRemoteAimRot;
            yAimRot = yRemoteAimRot;
            updateWorldAimVec();
        }
    }

    /** Owner unless spotted or crew-split ({@link #aimedFromSensorSeat}); spotter through {@code sensor}. */
    private boolean aimedLocally() {
        LocalVehiclePlayer local = LocalVehiclePlayer.instance();
        Player me = local.getPlayer();
        return gunner() == me ? !spottedBy(me) && !aimedFromSensorSeat() : local.sightUnit() == this;
    }

    public void afterVehicleRot(float dXRot, float dYRot, float dZRot) {
        if (!vehicle.level().isClientSide()) {
            return;
        }
        if (Math.abs(dXRot) > 0.01 || Math.abs(dYRot) > 0.01 || Math.abs(dZRot) > 0.01) {
            ignoreRemoteRotTick = 3;
        }
    }

    @Override
    public void updateRot() {
        if (structureGroup != null) {
            structureGroup.rotationO = new Quaternionf(structureGroup.rotation);
        }
        if (xTurnGroup != null && xTurnGroup != structureGroup) {
            xTurnGroup.rotationO = new Quaternionf(xTurnGroup.rotation);
        }
        poseRot();
    }

    @Override
    protected void poseRot() {
        if (structureGroup != null) {
            structureGroup.rotation = new Quaternionf(structureGroup.baseRotation).mul(Axis.YN.rotationDegrees(yRot));
            if (xTurnGroup == structureGroup) {
                structureGroup.rotation = structureGroup.rotation.mul(Axis.XP.rotationDegrees(xRot));
                return;
            }
        }
        if (xTurnGroup != null) {
            xTurnGroup.rotation = new Quaternionf(xTurnGroup.baseRotation).mul(Axis.XP.rotationDegrees(xRot));
        }
    }

    @Override
    protected Quaternionf getViewGroupRotation(VehicleCubeGroup group, float partialTick) {
        if (partialTick == 1.0F) {
            return super.getViewGroupRotation(group, 1.0F);
        }
        if (group == structureGroup) {
            Quaternionf rotation = new Quaternionf(group.baseRotation)
                    .mul(Axis.YN.rotationDegrees(getViewYRot(partialTick)));
            if (xTurnGroup == structureGroup) {
                rotation.mul(Axis.XP.rotationDegrees(getViewXRot(partialTick)));
            }
            return rotation;
        }
        if (group == xTurnGroup) {
            return new Quaternionf(group.baseRotation)
                    .mul(Axis.XP.rotationDegrees(getViewXRot(partialTick)));
        }
        return super.getViewGroupRotation(group, partialTick);
    }

    @OnlyIn(Dist.CLIENT)
    public void tickLocalAim() {
        if (vehicle.getPassengers().isEmpty()) {
            return;
        }
        if (getOwner() != LocalVehiclePlayer.instance().getPlayer()) {
            lockedEntity = null;
            return;
        }
        if (indirectFire.isIndirect()) {
            IndirectFire.lay(this);
            FireMissions.tick(this);
            return;
        }
        if (withFocusLocker && focusLockPos != null) {
            aim(focusLockPos);
            return;
        }
        VehicleMissile missileWeapon = null;
        Optional<AbstractVehicleWeapon<?>> weaponOptional = getCurrentWeapon();
        if (weaponOptional.isPresent()) {
            AbstractVehicleWeapon<?> weapon = weaponOptional.get();
            if (weapon instanceof VehicleMissile vehicleMissile) {
                missileWeapon = vehicleMissile;
            }
        }
        if (lockedEntity != null && SimGhostEntities.current(lockedEntity) != lockedEntity) {
            setLockedEntity(SimGhostEntities.current(lockedEntity));
        }
        if (lockedEntity != null) {
            Vec3 center = lockedEntity.getBoundingBox().getCenter();
            aim(center);
            Entity checkEntity = null;
            switch (getLockSensorType()) {
                case IR -> checkEntity = Infrared.checkTarget(this, lockedEntity);
                case EO -> checkEntity = ElectroOptical.checkTarget(this, lockedEntity);
                case RF -> {
                    if (missileWeapon != null && missileWeapon.seekerMode() == SeekerMode.SEMI_ACTIVE_RADAR) {
                        checkEntity = getMainRadarUnit().getLockedEntity();
                    } else {
                        checkEntity = Radar.checkTarget(vehicle, getRadarDetectedEntities().stream()
                                .map(detectedObject -> detectedObject.entity).toList(), lockedEntity);
                    }
                }
                default -> {}
            }
            if (checkEntity != lockedEntity) {
                setLockedEntity(checkEntity);
            }
            // Same id, different object: radar can hand back a different local/remote twin of the entity.
            if (getLockSensorType() == WeaponUnitData.LockSensorType.RF && radarUnits != null && lockedEntity != null) {
                RadarUnit.DetectedObject detectedObject = null;
                for (RadarUnit radarUnit : radarUnits) {
                    detectedObject = radarUnit.getDetectedEntities().get(lockedEntity.getId());
                    if (detectedObject != null) {
                        break;
                    }
                }
                if (detectedObject != null && detectedObject.entity != lockedEntity) {
                    setLockedEntity(detectedObject.entity);
                }
            }
            if (lockedEntity != null) {
                if (!lockedEntity.isAlive()) {
                    if (loseLockTick > 20) {
                        setLockedEntity(null);
                    } else {
                        loseLockTick += 1;
                    }
                }
            }
        }
        else if (isSeekerOn() && lockedEntity == null) {
            lockCoolingTick += 1;
            if (lockCoolingTick > 20) {
                if (missileWeapon != null) {
                    Entity entity = null;
                    if (getLockSensorType() == WeaponUnitData.LockSensorType.IR) {
                        entity = Infrared.findTarget(missileWeapon.getWeaponUnit(), missileWeapon.seekerFov());
                    }
                    else if (getLockSensorType() == WeaponUnitData.LockSensorType.RF) {
                        if (missileWeapon.seekerMode() == SeekerMode.ACTIVE_RADAR) {
                            entity = Radar.findTarget(getMainRadarUnit(), missileWeapon.seekerFov(), this);
                        }
                        else if (missileWeapon.seekerMode() == SeekerMode.SEMI_ACTIVE_RADAR) {
                            entity = getMainRadarUnit().getLockedEntity();
                            if (entity != null) {
                                Vec3 vLock = entity.getBoundingBox().getCenter().subtract(worldPivotPosition());
                                Vec3 vAim = worldVec();
                                double degree = Math.toDegrees(VectorUtil.angleBetween(vLock, vAim));
                                if (degree > missileWeapon.seekerFov()) {
                                    entity = null;
                                }
                            }
                        }
                    }
                    if (entity != null) {
                        setLockedEntity(entity);
                    }
                }
            }
        }
    }

    @OnlyIn(Dist.CLIENT)
    public void tickHit() {
        weaponHitPosO = weaponHitPos;
        weaponHitPos = currentWeaponHitPosition();
    }

    @Override
    public boolean onInteract(Player player, InteractionHand hand) {
        if (!vehicle.level().isClientSide() && hand == InteractionHand.MAIN_HAND && isInteractive() && player.isShiftKeyDown()) {
            if (player.getItemInHand(hand).getItem() == VehicleContent.MODDING_TOOL.get() && !isHardpoint()) {
                switchWeapon(false, true, true);
                AbstractVehicleWeapon<?> weapon = getCurrentWeapon().get();
                player.displayClientMessage(Component.translatable("tips.use_weapon", weapon.getDisplayName()), true);
            }
            return false;
        }
        return true;
    }

    @OnlyIn(Dist.CLIENT)
    public void toggleTargetLock() {
        if (!radarUnits.isEmpty()) {
            RadarUnit mainRadarUnit = getMainRadarUnit();
            if (mainRadarUnit.getLockedEntity() != null) {
                mainRadarUnit.setLockedEntity(null);
                return;
            }
        }
        if (lockedEntity != null) {
            setLockedEntity(null);
            return;
        }
        WeaponUnitData.LockSensorType sensorType = getLockSensorType();
        if (airDefense != null) {
            Vec3 lookAtPos = sightAimPos();
            if (lookAtPos != null) {
                setLockedEntity(airDefense.lockCandidate(lookAtPos));
            }
            return;
        }
        if (sensorType == WeaponUnitData.LockSensorType.EO) {
            Vec3 lookAtPos = sightAimPos();
            if (lookAtPos == null) {
                return;
            }
            Entity lockedEntity = ElectroOptical.findTarget(this, lookAtPos);
            setLockedEntity(lockedEntity);
            if (lockedEntity != null) {
                setFocusLockPos(null);
                return;
            }
        }
        if (sensorType == WeaponUnitData.LockSensorType.RF && !radarUnits.isEmpty()) {
            RadarUnit mainRadarUnit = getMainRadarUnit();
            Entity lockedEntity = Radar.findTarget(mainRadarUnit, mainRadarUnit.getScanSectorAngle(), this);
            if (lockedEntity != null) {
                mainRadarUnit.setLockedEntity(lockedEntity);
                return;
            }
        }
        if (withFocusLocker && LocalVehiclePlayer.instance().viewType == LocalVehiclePlayer.ViewType.SCOPE) {
            if (focusLockPos == null) {
                setFocusLockPos(LocalVehiclePlayer.instance().scopeAimPos());
            } else {
                setFocusLockPos(null);
            }
        } else if (focusLockPos != null) {
            setFocusLockPos(null);
        }
    }

    /** Where the operator is looking; null in a view with no sight line. */
    @OnlyIn(Dist.CLIENT)
    @Nullable
    private Vec3 sightAimPos() {
        return switch (LocalVehiclePlayer.instance().viewType) {
            case THIRD_PERSON, OPERATOR, SCOPE -> LocalVehiclePlayer.instance().viewAimPos();
            default -> null;
        };
    }

    @OnlyIn(Dist.CLIENT)
    public void toggleSeeker(Boolean on) {
        Optional<AbstractVehicleWeapon<?>> weaponOptional = getCurrentWeapon();
        if (weaponOptional.isPresent()) {
            AbstractVehicleWeapon<?> weapon = weaponOptional.get();
            if (weapon.withSeeker()) {
                if (weapon.getRemainAmmo() == 0) {
                    on = false;
                }
                if (on == null) {
                    seekerOn = !seekerOn;
                } else {
                    seekerOn = on;
                }
                lockCoolingTick = 0;
                if (lockedEntity != null) {
                    setLockedEntity(null);
                }
            }
        }
    }

    public void shoot(int weaponIndex, List<AimContext> aimContexts, @Nullable LivingEntity operator) {
        if (currentWeaponId() == null || ComponentDamage.state(this) == ComponentState.BROKEN
                || operator != null && vehicle.linkLost() || !StationSupport.fed(this) || !StationSupport.powered(this)) {
            // Wrecked well before the part is annihilated, which is when the stock gate fires.
            return;
        }
        if (weaponIndex < indexedWeapons.size()) {
            AbstractVehicleWeapon<?> weapon = indexedWeapons.get(weaponIndex);
            WeaponUnit linked = linked();
            if (linked != null && linked.currentWeapon() != null && linked.currentWeapon().isCoolingDown()) {
                return;
            }
            WeaponBayUnit weaponBayUnit = weaponBayUnits.get(weapon);
            if (weaponBayUnit != null && !weaponBayUnit.isOn()) {
                weaponBayUnit.setOn(true);
                return;
            }
            VehicleFireEvent.Pre __fireEvent = new VehicleFireEvent.Pre(vehicle, weapon, operator);
            NeoForge.EVENT_BUS.post(__fireEvent);
            if (__fireEvent.isCanceled()) {
                return;
            }
            if (weapon.shoot(aimContexts, operator)) {
                NeoForge.EVENT_BUS.post(new VehicleFireEvent.Post(vehicle, weapon, operator));
                int entityId = vehicle.getId();
                int operatorId = operator == null ? -1 : operator.getId();
                ServerVehicleFire packet = new ServerVehicleFire(entityId, operatorId, index, weapon.getIndex());
                PacketDistributor.sendToPlayersTrackingEntity(vehicle, packet);
                WfAudio.shot((ServerLevel) vehicle.level(), worldPivotPosition(), weapon.soundOwner(),
                        weapon.getData().sound("fire"), weapon.getData().report(), WfAudio.trackers(vehicle));
            }
        }
    }

    @OnlyIn(Dist.CLIENT)
    public void toggleCurrentWeaponBay() {
        getCurrentWeapon().ifPresent(weapon -> {
            WeaponBayUnit weaponBayUnit = weaponBayUnits.get(weapon);
            if (weaponBayUnit != null) {
                ClientVehicleCommand.send(vehicle, new VehicleCommand.TogglePart(weaponBayUnit.getIndex()));
            }
        });
    }

    @OnlyIn(Dist.CLIENT)
    public void onClientFire() {
        Optional<AbstractVehicleWeapon<?>> weaponOptional = getCurrentWeapon();
        WeaponUnit rootParentWeaponUnit = getRootParentWeaponUnit();
        if (weaponOptional.isEmpty()) {
            if (rootParentWeaponUnit != null) {
                weaponOptional = rootParentWeaponUnit.getCurrentWeapon();
            }
        }
        if (weaponOptional.isPresent()) {
            if (weaponOptional.get() instanceof VehicleMissile vehicleMissile && vehicleMissile.homing()) {
                rootParentWeaponUnit.toggleSeeker(false);
            }
        }
    }

    public GunLaying indirectFire() {
        return indirectFire;
    }

    /** Null: no pack {@code air_defense}. */
    @Nullable
    public AirDefense airDefense() {
        return airDefense;
    }

    /** Null: no pack {@code vehicle_ai}. */
    @Nullable
    public VehicleAI vehicleAI() {
        return vehicleAI;
    }

    /** Runs with nobody aboard: reloads and pod swaps proceed. */
    public boolean unmanned() {
        return this instanceof AutoWeaponUnit || vehicleAI != null && vehicleAI.active()
                || airDefense != null && airDefense.mode() == AirDefense.Mode.AUTO;
    }

    /** Null: direct fire only. */
    @Nullable
    public IndirectFireSpec getIndirectFireSpec() {
        return data.getIndirectFire();
    }

    @Nullable
    public FireMission fireMission() {
        return fireMission;
    }

    public void setFireMission(@Nullable FireMission fireMission) {
        this.fireMission = fireMission;
    }

    /** The point a firing solution is measured from: where {@link #aimRot} takes its bearings. */
    public Vec3 aimPivot() {
        if (xTurnGroup == null) {
            return vehicle.position();
        }
        return vehicle.relativeRotPos(vehicle.position().add(xTurnGroup.globalTransform().offset()), false);
    }

    private boolean laid() {
        return (following() ? leader : this).indirectFire.isIndirect();
    }

    /** Lay the mount along a world direction rather than at a world point. */
    public void aimAlong(Vec3 direction, double distance) {
        aimAt(aimPivot().add(direction.normalize().scale(distance)));
    }

    public void aim(Vec3 worldPos) {
        // A gun laid to a figure is not aimed by looking at things; see IndirectFire.lay.
        if (indirectFire.isIndirect() || following()) {
            return;
        }
        aimAt(worldPos);
    }

    private void aimAt(Vec3 worldPos) {
        if (rotByAim) {
            Vec2 rot = aimRot(worldPos);
            rot = new Vec2(rot.x - xBarrelSelfRot - zeroElevation, rot.y - yBarrelSelfRot);
            if (xAimRot != rot.x || yAimRot != rot.y) {
                xAimRot = rot.x;
                yAimRot = rot.y;
                updateWorldAimVec();
                sendAim();
            }
        }
        subWeaponUnits.forEach(weaponUnit -> weaponUnit.aimAt(worldPos));
        if (follower != null && follower.following()) {
            follower.aimAt(worldPos);
        }
    }

    /** The guns this one's gunner lays besides it. */
    public void aimAlongside(Vec3 worldPos) {
        subWeaponUnits.forEach(weaponUnit -> weaponUnit.aim(worldPos));
        if (follower != null && follower.following()) {
            follower.aimAt(worldPos);
        }
    }

    private void sendAim() {
        if (vehicle.level().isClientSide()) {
            ClientStationAction control = new ClientStationAction();
            control.vehicleEntityId = vehicle.getId();
            control.partUnitIndex = index;
            control.xAimRot = xAimRot;
            control.yAimRot = yAimRot;
            PacketDistributor.sendToServer(control);
        }
    }

    public int zeroRange() {
        return getRootParentWeaponUnit().zeroRange;
    }

    /** Bore above the sight line, deg; client, kept by {@link #tickZero}. Sight = barrel + this (xRot). */
    public float zeroElevation() {
        return zeroElevation;
    }

    /**
     * Root zero to the next {@link #ZERO_STEP} multiple up / down (a laser zero off the grid snaps back onto it);
     * false => below boresight, or a round can't reach it in the mount's elevation.
     */
    public boolean stepZero(int steps) {
        int current = getRootParentWeaponUnit().zeroRange;
        int base = Math.floorDiv(current, ZERO_STEP);
        int range = (steps > 0 ? base + steps : current % ZERO_STEP == 0 ? base + steps : base + steps + 1) * ZERO_STEP;
        return setZero(range);
    }

    /** Root zero := {@code range} m; false => below boresight, or a round can't reach it in the mount's elevation. */
    public boolean setZero(int range) {
        WeaponUnit root = getRootParentWeaponUnit();
        if (range < 0) {
            return false;
        }
        if (range > 0) {
            List<WeaponUnit> units = new ArrayList<>(root.subWeaponUnits);
            units.add(root);
            for (WeaponUnit unit : units) {
                RoundSpec spec = IndirectFire.specOf(unit);
                if (spec != null && !(BallisticSolver.zeroElevation(spec, range) <= unit.maxZeroElevation())) {
                    return false;
                }
            }
        }
        root.zeroRange = range;
        return true;
    }

    @Nullable
    public WeaponUnitData.Rangefinder rangefinder() {
        return data.getRangefinder();
    }

    /** Client: last laser reading, m; 0 = no return. Valid while {@link #rangeReadingLive}. */
    public float rangeReading;
    private long rangeReadAt;

    public void setRangeReading(float metres) {
        rangeReading = metres;
        rangeReadAt = System.nanoTime();
    }

    public boolean rangeReadingLive() {
        return rangeReadAt != 0 && System.nanoTime() - rangeReadAt < RANGE_SHOW_NANOS;
    }

    /** Highest bore elevation over a level sight line the pitch stops allow. */
    private float maxZeroElevation() {
        return -(xRotMin - xSelfRot + xBarrelSelfRot);
    }

    /** Client, operated unit: re-solve on zero / round / laying change; barrel aim shifted by the change => sight holds its point. */
    public void tickZero() {
        RoundSpec spec = IndirectFire.specOf(this);
        int range = indirectFire.isIndirect() || spec == null ? 0 : zeroRange();
        if (range == zeroSolved && Objects.equals(spec, zeroSpec)) {
            return;
        }
        zeroSolved = range;
        zeroSpec = spec;
        float elevation = 0;
        if (range > 0) {
            double solved = BallisticSolver.zeroElevation(spec, range);
            // round swapped to one that falls short => its furthest throw
            elevation = (float) Math.min(Double.isNaN(solved) ? BallisticSolver.bestElevation(spec) : solved, maxZeroElevation());
        }
        float change = elevation - zeroElevation;
        zeroElevation = elevation;
        if (change != 0 && rotByAim) {
            xAimRot = Mth.clamp(xAimRot - change, xRotMin - xSelfRot, xRotMax - xSelfRot);
            updateWorldAimVec();
            sendAim();
        }
    }

    /**
     * Yaw about the traverse axis; pitch from the trunnion swung to that yaw. Trunnion at its current
     * position => origin moves with the turret => aim chases itself (forward trunnion, point over the hull).
     */
    @Override
    public Vec2 aimRot(Vec3 worldPosition) {
        if (xTurnGroup == null) {
            return new Vec2(0, 0);
        }
        Vec3 trunnion = worldGroupPivot(xTurnGroup);
        Vec3 axis = structureGroup == null ? trunnion : worldGroupPivot(structureGroup);
        Vec3 target = worldVecToLocalVec(worldPosition.subtract(axis));
        Vec2 about = VectorUtil.vecToRot(target);
        float yaw = Math.abs(about.x) > (laid() ? LAID_VERTICAL : NEAR_VERTICAL) || yRotSpeed == 0 ? yRot + yBarrelSelfRot : about.y;
        float swing = clampYaw(yaw - yBarrelSelfRot, yRotMin - ySelfRot, yRotMax - ySelfRot) - yRot;
        Vector3f arm = worldVecToLocalVec(trunnion.subtract(axis)).toVector3f();
        Axis.YN.rotationDegrees(swing).transform(arm);
        return new Vec2(VectorUtil.vecToRot(target.subtract(new Vec3(arm))).x, yaw);
    }

    public VehicleCubeGroup getXTurnGroup() {
        return xTurnGroup;
    }

    private Vec3 worldGroupPivot(VehicleCubeGroup group) {
        return vehicle.relativeRotPos(vehicle.position().add(group.globalTransform().offset()), false);
    }

    private Vec3 currentWeaponHitPosition() {
        Optional<AbstractVehicleWeapon<?>> vehicleWeaponOptional = getCurrentWeapon();
        if (vehicleWeaponOptional.isPresent()) {
            AbstractVehicleWeapon<?> vehicleWeapon = vehicleWeaponOptional.get();
            WeaponUnit currentWeaponUnit = vehicleWeapon.getWeaponUnit();
            if (currentWeaponUnit.isParentWeaponUnitAim()) {
                currentWeaponUnit = currentWeaponUnit.getRootParentWeaponUnit();
            }
            Vec3 aimHitPosition = null;
            if (getLockSensorType() == WeaponUnitData.LockSensorType.CCIP) {
                List<Vec3> releasePositions = currentWeaponUnit.aimContexts().stream()
                        .map(context -> context.from)
                        .toList();
                double releaseX = releasePositions.stream().mapToDouble(pos -> pos.x).average().orElse(0);
                double releaseY = releasePositions.stream().mapToDouble(pos -> pos.y).average().orElse(0);
                double releaseZ = releasePositions.stream().mapToDouble(pos -> pos.z).average().orElse(0);
                Vec3 releasePos = new Vec3(releaseX, releaseY, releaseZ).add(vehicle.getDeltaMovement());
                // Pipper follows the breech round.
                KineticPreset round = Munitions.kinetic(vehicleWeapon.solutionRound());
                if (round != null) {
                    AimContext aimContext = currentWeaponUnit.aimContext();
                    Vec3 aimDir = VectorUtil.rotToVec(aimContext.direction.x, aimContext.direction.y).normalize();
                    aimHitPosition = CcipUtil.computeCcip(vehicle.level(), vehicle, releasePos,
                            aimDir.scale(round.muzzleSpeed() * vehicleWeapon.launchSpeed()).add(vehicle.getDeltaMovement()), aimDir, round);
                }
            }
            if (aimHitPosition == null) {
                aimHitPosition = currentWeaponUnit.aimHitPosition();
            }
            return aimHitPosition;
        } else {
            return aimHitPosition();
        }
    }

    public Vec3 toAimPosition() {
        if (xTurnGroup == null) {
            return aimHitPosition();
        }
        VehicleCubeGroup.GlobalTransform globalTransform = aimGlobalTransform();
        List<Vec3> positions = getBolts().stream()
                .map(bolt -> aimContext(bolt, globalTransform).from)
                .toList();
        double x = positions.stream().mapToDouble(pos -> pos.x).average().orElse(0);
        double y = positions.stream().mapToDouble(pos -> pos.y).average().orElse(0);
        double z = positions.stream().mapToDouble(pos -> pos.z).average().orElse(0);
        AimContext aimContext = aimContext(getCurrentBolt(), globalTransform);
        Vec3 start = new Vec3(x, y, z);
        Vec3 end = start.add(VectorUtil.rotToVec(aimContext.direction.x + zeroElevation, aimContext.direction.y).normalize().scale(1024));
        return VectorUtil.hitPosition(vehicle, start, end);
    }

    public Vec3 aimHitPosition() {
        List<Vec3> positions = aimContexts().stream().map(context -> context.from).toList();
        double x = positions.stream().mapToDouble(pos -> pos.x).average().orElse(0);
        double y = positions.stream().mapToDouble(pos -> pos.y).average().orElse(0);
        double z = positions.stream().mapToDouble(pos -> pos.z).average().orElse(0);
        AimContext aimContext = aimContext();
        Vec3 start = new Vec3(x, y, z);
        Vec3 end = start.add(VectorUtil.rotToVec(aimContext.direction.x + zeroElevation, aimContext.direction.y).normalize().scale(1024));
        return VectorUtil.hitPosition(vehicle, start, end);
    }

    public List<AimContext> aimContexts() {
        List<AimContext> positions = new ArrayList<>();
        for (Bolt bolt : getBolts()) {
            positions.add(aimContext(bolt));
        }
        return positions;
    }

    public AimContext aimContext() {
        return aimContext(getCurrentBolt());
    }

    public AimContext aimContext(Bolt bolt) {
        if (xTurnGroup == null) {
            AimContext aimContext = new AimContext();
            aimContext.from = this.vehicle.position();
            aimContext.direction = new Vec2(this.vehicle.getXRot(), this.vehicle.getYRot());
            return aimContext;
        }
        return aimContext(bolt, xTurnGroup.globalTransform());
    }

    private AimContext aimContext(Bolt bolt, VehicleCubeGroup.GlobalTransform globalTransform) {
        AimContext aimContext = new AimContext();
        Quaternionf rotation = globalTransform.rotation();
        Vec3 boltPosition = worldBoltPosition(bolt, globalTransform);
        Vector3f worldRot = new Vector3f();
        vehicle.rotYXZ().mul(rotation).getEulerAnglesYXZ(worldRot);
        aimContext.direction = new Vec2((float) Math.toDegrees(worldRot.x) + bolt.xRot, (float) Math.toDegrees(-worldRot.y) + bolt.yRot);
        Vec3 direction = VectorUtil.rotToVec(aimContext.direction.x, aimContext.direction.y);
        aimContext.from = boltPosition.add(direction.scale(barrelLength(bolt)));
        return aimContext;
    }

    /** Breech -> muzzle, blocks: the current weapon's fitted barrel variant, else the bolt's. */
    public float barrelLength(Bolt bolt) {
        return getCurrentWeapon().map(AbstractVehicleWeapon::barrel).map(GunBarrel::length).orElse(bolt.barrelLength);
    }

    public Vec3 worldCurrentBoltPosition() {
        Bolt bolt = getCurrentBolt();
        VehicleCubeGroup.GlobalTransform globalTransform = xTurnGroup.globalTransform();
        return worldBoltPosition(bolt, globalTransform);
    }

    public Vec3 worldBoltPosition(Bolt bolt, VehicleCubeGroup.GlobalTransform globalTransform) {
        return worldPitchPosition(bolt.offset, globalTransform);
    }

    /** {@code [port, throw velocity blocks/s]} in the world, current pose; null => this bolt ejects nothing. */
    @Nullable
    public Vec3[] worldEject(int bolt) {
        List<Eject> ejects = data.getEjects();
        if (xTurnGroup == null || bolt >= ejects.size()) {
            return null;
        }
        Eject eject = ejects.get(bolt);
        VehicleCubeGroup.GlobalTransform globalTransform = xTurnGroup.globalTransform();
        Vector3f dir = vehicle.rotYXZ().mul(globalTransform.rotation()).transform(eject.direction.toVector3f());
        return new Vec3[]{worldPitchPosition(eject.offset, globalTransform), new Vec3(dir.mul(eject.speed))};
    }

    public int getCurrentBoltIndex() {
        return currentBoltIndex % getBolts().size();
    }

    private Vec3 worldPitchPosition(Vec3 offset, VehicleCubeGroup.GlobalTransform globalTransform) {
        Quaternionf rotation = globalTransform.rotation();
        Vector3f boltOffset = new Vector3f((float) offset.x, (float) offset.y, (float) offset.z);
        rotation.transform(boltOffset);
        Vec3 pivot = globalTransform.offset();
        Vector3f rotatedBoltOffset = vehicle.rotYXZ().transform(pivot
                .add(boltOffset.x, boltOffset.y, boltOffset.z).toVector3f()
                .sub(vehicle.centerOffset.toVector3f()));
        return vehicle.position().add(vehicle.centerOffset).add(rotatedBoltOffset.x, rotatedBoltOffset.y, rotatedBoltOffset.z);
    }

    @Override
    @Nullable
    protected VehicleCubeGroup seatFrame() {
        return operatorOnWeaponUnit || structureGroup == null || gripsTraverse() ? structureGroup
                : structureGroup.parent;
    }

    /** Rest hand on the traverse frame (pintle spades) => rider faces it, though seated off it. */
    private boolean gripsTraverse() {
        ModelData model = CommonAssetsManager.modelData(vehicle.getVehicleId()).orElse(null);
        ResourceLocation fitted = kit();
        return model != null && RiderHand.restOn(model, getId(), fitted == null ? null : fitted.toString(),
                structureGroup.name);
    }

    @Override
    public Vec3 worldSeatPosition() {
        float eyeHeight = getOwner() == null ? 2 : owner.getEyeHeight();
        if (!operatorOnWeaponUnit) {
            return worldPositionWithBaseRot(new Vec3(seatOffset.x, seatOffset.y  - eyeHeight, seatOffset.z));
        }
        return worldPositionWithSelfRot(new Vec3(seatOffset.x, seatOffset.y  - eyeHeight, seatOffset.z));
    }

    @Override
    public Vec3 worldOwnerViewPosition(float partialTick) {
        boolean scope = operatorViewOffset != null && !operatorOnWeaponUnit
                && LocalVehiclePlayer.instance().viewType == LocalVehiclePlayer.ViewType.SCOPE;
        return ownerViewPosition(scope, owner == null ? 2 : owner.getEyeHeight(), partialTick);
    }

    /** {@link #worldOwnerViewPosition} without client state: {@code scope} = SCOPE view. */
    public Vec3 ownerViewPosition(boolean scope, float eyeHeight, float partialTick) {
        if (operatorViewOffset == null) {
            return worldPosition(pivotOffset.add(new Vec3(0, eyeHeight, 0)), partialTick);
        }
        Vec3 offsetFromVehicle = pivotOffset.add(operatorViewOffset);
        if (!operatorOnWeaponUnit && !scope) {
            return worldPositionWithBaseRot(offsetFromVehicle, partialTick);
        }
        if (getOpticalSightType() == WeaponUnitData.OpticalSightType.OPERATOR && xTurnGroup != null) {
            return worldPositionWithGroupRot(offsetFromVehicle, xTurnGroup, partialTick);
        }
        return worldPosition(offsetFromVehicle, partialTick);
    }

    /** Sight, else operator view, in the yaw frame: no client view state. */
    @Override
    public Vec3 worldCameraPosition() {
        Vec3 offset = opticalSightOffset != null ? opticalSightOffset : operatorViewOffset;
        return offset == null ? super.worldCameraPosition() : worldPosition(pivotOffset.add(offset), 1.0F);
    }

    @Nullable
    public Vec3 getOpticalSightOffset() {
        return opticalSightOffset;
    }

    /** SCOPE camera ({@code LocalVehiclePlayer.cameraPosition}) at full ADS, without client state. */
    public Vec3 scopeEye(float eyeHeight) {
        if (adsCapable()) {
            return worldSightEye(1.0F);
        }
        return getOpticalSightType() != WeaponUnitData.OpticalSightType.OPERATOR && opticalSightOffset != null
                ? worldPosition(pivotOffset.add(opticalSightOffset), 1.0F) : ownerViewPosition(true, eyeHeight, 1.0F);
    }

    /** SCOPE = ADS: manual + {@code sight} socket + (operator sight or optic with lens). */
    public boolean adsCapable() {
        return data.getHandling() == WeaponUnitData.Handling.MANUAL && opticalSightOffset != null
                && (getOpticalSightType() == WeaponUnitData.OpticalSightType.OPERATOR
                || optic() != null && lensNode() != null);
    }

    /** Sight eye riding the pitch frame (the gun), whatever the sight type. */
    public Vec3 worldSightEye(float partialTick) {
        Vec3 offsetFromVehicle = pivotOffset.add(opticalSightOffset);
        return xTurnGroup != null ? worldPositionWithGroupRot(offsetFromVehicle, xTurnGroup, partialTick)
                : worldPosition(offsetFromVehicle, partialTick);
    }

    @Nullable
    public OpticSpec optic() {
        return data.getOptic();
    }

    /** Node of the fitted model's {@code sight_lens}; null => none. */
    @Nullable
    public String lensNode() {
        return base.getLens(kit());
    }

    public Vec3 worldOpticalSightPosition(float partialTick) {
        if (opticalSightOffset == null) {
            return worldOwnerViewPosition(partialTick);
        }
        Vec3 offsetFromVehicle = pivotOffset.add(opticalSightOffset);
        if (getOpticalSightType() == WeaponUnitData.OpticalSightType.OPERATOR && xTurnGroup != null) {
            return worldPositionWithGroupRot(offsetFromVehicle, xTurnGroup, partialTick);
        }
        return worldPosition(offsetFromVehicle, partialTick);
    }

    @Override
    public Quaternionf baseRot() {
        Quaternionf rotation = vehicle.rotYXZ();
        VehicleCubeGroup group = structureGroup;
        if (group == null) {
            group = xTurnGroup;
        }
        if (group != null) {
            rotation.mul(group.baseRotation);
            if (group.parent != null) {
                rotation.mul(group.parent.globalTransform().rotation());
            }
        }
        return rotation;
    }

    private VehicleCubeGroup.GlobalTransform aimGlobalTransform() {
        Quaternionf globalRotation;
        if (xTurnGroup == structureGroup) {
            globalRotation = new Quaternionf(xTurnGroup.baseRotation)
                    .mul(Axis.YN.rotationDegrees(yAimRot))
                    .mul(Axis.XP.rotationDegrees(xAimRot));
        } else {
            globalRotation = new Quaternionf(xTurnGroup.baseRotation)
                    .mul(Axis.XP.rotationDegrees(xAimRot));
        }
        Vector3f globalPivot = xTurnGroup.pivot.toVector3f();
        VehicleCubeGroup parentGroup = xTurnGroup.parent;
        while (parentGroup != null) {
            Quaternionf parentRotation = parentGroup == structureGroup
                    ? new Quaternionf(parentGroup.baseRotation).mul(Axis.YN.rotationDegrees(yAimRot))
                    : parentGroup.rotation;
            parentRotation.transform(globalPivot);
            globalPivot.add((float) parentGroup.pivot.x, (float) parentGroup.pivot.y, (float) parentGroup.pivot.z);
            globalRotation.premul(parentRotation);
            parentGroup = parentGroup.parent;
        }
        return new VehicleCubeGroup.GlobalTransform(new Vec3(globalPivot), globalRotation);
    }

    public void updateWorldAimVec() {
        worldAimVec = worldVec(xAimRot, yAimRot);
    }

    public int getAmmoCapacity() {
        return ammoCapacity;
    }

    public Bolt getCurrentBolt() {
        List<Bolt> bolts = getBolts();
        return bolts.get(currentBoltIndex % bolts.size());
    }

    /** {@link #data}'s: the fitted kit's variant carries its mount's. */
    public List<Bolt> getBolts() {
        List<Bolt> bolts = data.getBolts();
        return bolts != null ? bolts : PIVOT_BOLT;
    }

    /** Null = the selected weapon's kit is not fitted: nothing fires. */
    @Nullable
    public ResourceLocation currentWeaponId() {
        Optional<AbstractVehicleWeapon<?>> current = getCurrentWeapon();
        if (current.isEmpty() || !carries(current.get())) {
            return null;
        }
        return current.get().getData().getWeaponId();
    }

    public WeaponUnitData.FiringMode getFiringMode() {
        return firingMode;
    }

    public int getColdLaunchTimeTick() {
        return coldLaunchTimeTick;
    }

    public Vec3 getColdLaunchVelocity() {
        return coldLaunchVelocity;
    }

    public void countFire(int times) {
        this.currentBoltIndex = (this.currentBoltIndex + times) % getBolts().size();
    }

    public WeaponUnitData.OpticalSightType getOpticalSightType() {
        return opticalSightType;
    }

    public boolean withStabilizer() {
        return withStabilizer;
    }

    public boolean withThermalImager() {
        return withThermalImager;
    }

    public float getZoomMax() {
        return zoomMax;
    }

    public WeaponLoading getLoading() {
        return loading;
    }

    /** CRT sight modes; OPTICAL always fitted. */
    public boolean fitted(CameraMode mode) {
        return switch (mode) {
            case OPTICAL -> true;
            case THERMAL -> withThermalImager;
            case INTENSIFIER -> withNightVision;
            case IR -> withIr;
        };
    }

    public CameraMode nextSightMode(CameraMode from) {
        CameraMode next = from;
        do {
            next = CameraMode.byOrdinal(next.ordinal() + 1);
        } while (!fitted(next));
        return next;
    }

    public boolean withFocusLocker() {
        return withFocusLocker;
    }

    public float getZoom() {
        return zoom;
    }

    /** Doubling steps up to zoom_max, then back to zoom_min. */
    public void stepZoom() {
        zoom = zoom >= zoomMax ? zoomMin : Math.min(zoom * 2, zoomMax);
    }

    public void switchZoom() {
        if (zoom == zoomMax) {
            zoom = zoomMin;
        } else {
            zoom = zoomMax;
        }
    }

    public Collection<RadarUnit.DetectedObject> getRadarDetectedEntities() {
        Set<RadarUnit.DetectedObject> radarDetectedEntities = new HashSet<>();
        for (RadarUnit radarUnit : radarUnits) {
            radarDetectedEntities.addAll(radarUnit.getDetectedEntities().values());
        }
        return radarDetectedEntities;
    }

    public Vec3 getFocusLockPos() {
        return focusLockPos;
    }

    @Override
    public void crossed(Turn turn) {
        indirectFire.crossed(turn);
        if (focusLockPos != null) {
            focusLockPos = turn.point(focusLockPos);
        }
        worldAimVec = turn.direction(worldAimVec);
        worldVec = turn.direction(worldVec);
        if (weaponHitPos != null) {
            weaponHitPos = turn.point(weaponHitPos);
        }
        if (weaponHitPosO != null) {
            weaponHitPosO = turn.point(weaponHitPosO);
        }
    }

    public void setFocusLockPos(Vec3 focusLockPos) {
        this.focusLockPos = focusLockPos;
    }

    public Entity getLockedEntity() {
        return lockedEntity;
    }

    public void setLockedEntity(Entity lockedEntity) {
        this.lockedEntity = lockedEntity;
        loseLockTick = 0;
        if (vehicle.level().isClientSide()) {
            if (irTrackAlarm == null) {
                irTrackAlarm = new CueLoop(VehicleSounds.IR_TRACK_ALARM);
            }
            irTrackAlarm.set(lockedEntity != null
                    && getLockSensorType() == WeaponUnitData.LockSensorType.IR);
            ClientVehicleCommand.send(vehicle, new VehicleCommand.Lock(lockedEntity == null ? -1 : lockedEntity.getId()));
        }
    }

    @Override
    public LivingEntity getOwner() {
        if (parentWeaponUnit != null) {
            return parentWeaponUnit.getOwner();
        }
        return super.getOwner();
    }

    public boolean isOperatorOnWeaponUnit() {
        return operatorOnWeaponUnit;
    }

    public WeaponUnit getParentWeaponUnit() {
        return parentWeaponUnit;
    }

    public WeaponUnit getRootParentWeaponUnit() {
        WeaponUnit rootParentWeaponUnit = parentWeaponUnit;
        if (rootParentWeaponUnit == null) {
            return this;
        }
        while (rootParentWeaponUnit.getParentWeaponUnit() != null) {
            rootParentWeaponUnit = rootParentWeaponUnit.getParentWeaponUnit();
        }
        return rootParentWeaponUnit;
    }

    public void setParentWeaponUnit(WeaponUnit parentWeaponUnit) {
        this.parentWeaponUnit = parentWeaponUnit;
    }

    public void addSubWeaponUnit(WeaponUnit subWeaponUnit) {
        this.subWeaponUnits.add(subWeaponUnit);
    }

    public List<WeaponUnit> getSubWeaponUnits() {
        return subWeaponUnits;
    }

    public WeaponUnitData.LockSensorType getLockSensorType() {
        AbstractVehicleWeapon<?> current = currentWeapon();
        if (current != null && current.getWeaponUnit() != this) {
            return current.getWeaponUnit().getLockSensorType();
        }
        return lockSensorType;
    }

    public boolean isInteractive() {
        return parentWeaponUnit != null || isHardpoint();
    }

    public boolean isParentWeaponUnitAim() {
        return parentWeaponUnitAim;
    }

    public List<RadarUnit> getRadarUnits() {
        return radarUnits;
    }

    public RadarUnit getMainRadarUnit() {
        if (radarUnits.isEmpty()) {
            return null;
        }
        return radarUnits.get(0);
    }

    public boolean isSeekerOn() {
        return seekerOn;
    }

    public float getSeekerFov() {
        Optional<AbstractVehicleWeapon<?>> weaponOptional = getCurrentWeapon();
        if (weaponOptional.isPresent() && weaponOptional.get() instanceof VehicleMissile missile) {
            return missile.seekerFov();
        }
        return 30;
    }

    public int getLockCoolingTick() {
        return lockCoolingTick;
    }

    public AbstractVehicleWeapon<?> proxyWeapon(AbstractVehicleWeapon<?> weapon) {
        while (weapon instanceof VehicleWeaponAgent weaponAgent) {
            AbstractVehicleWeapon<?> current = weaponAgent.getWeaponUnit().currentWeapon();
            if (current == null) {
                break;
            }
            weapon = current;
        }
        return weapon;
    }

    public Optional<AbstractVehicleWeapon<?>> getCurrentWeapon() {
        return Optional.ofNullable(currentWeapon());
    }

    /** {@link #getCurrentWeapon()} without the Optional; per-frame callers. */
    @Nullable
    public AbstractVehicleWeapon<?> currentWeapon() {
        if (currentWeaponIndex >= 0 && currentWeaponIndex < weapons.size()) {
            return proxyWeapon(weapons.get(currentWeaponIndex));
        }
        return null;
    }

    public int getCurrentWeaponIndex() {
        return currentWeaponIndex;
    }

    public void setCurrentWeaponIndex(int index) {
        this.currentWeaponIndex = index;
        setLockedEntity(null);
    }

    public Optional<AbstractVehicleWeapon<?>> getCurrentSecondaryWeapon() {
        return Optional.ofNullable(currentSecondaryWeapon());
    }

    @Nullable
    public AbstractVehicleWeapon<?> currentSecondaryWeapon() {
        if (currentSecondaryWeaponIndex >= 0 && currentSecondaryWeaponIndex < secondaryWeapons.size()) {
            return secondaryWeapons.get(currentSecondaryWeaponIndex);
        }
        return null;
    }

    public int getCurrentSecondaryWeaponIndex() {
        return currentSecondaryWeaponIndex;
    }

    public void setCurrentSecondaryWeaponIndex(int currentSecondaryWeaponIndex) {
        this.currentSecondaryWeaponIndex = currentSecondaryWeaponIndex;
        setLockedEntity(null);
    }

    public List<AbstractVehicleWeapon<?>> getIndexedWeapons() {
        return indexedWeapons;
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = super.serializeNBT(provider);
        tag.putInt("CurrentWeaponIndex", currentWeaponIndex);
        if (isHardpoint()) {
            tag.putString("Kit", kit() == null ? "" : kit().toString());
            if (!kitStack.isEmpty()) {
                tag.put("KitItem", kitStack.save(provider));
            }
        }
        CompoundTag weaponTag = new CompoundTag();
        this.indexedWeapons.forEach(weapon -> {
            String serializeId = weapon.getSerializeId();
            if (serializeId != null) {
                CompoundTag weaponData = weapon.serializeNBT(provider);
                if (weaponData.isEmpty()) {
                    return;
                }
                weaponTag.put(serializeId, weaponData);
            }
        });
        tag.put("WeaponTag", weaponTag);
        if (airDefense != null) {
            tag.put("AirDefense", airDefense.save());
        }
        if (vehicleAI != null) {
            tag.put("VehicleAI", vehicleAI.save());
        }
        return tag;
    }

    @Override
      public void deserializeNBT(HolderLookup.Provider provider, CompoundTag nbt) {
          super.deserializeNBT(provider, nbt);
          worldVec = worldVec();
          worldAimVec = worldVec;
          if (isHardpoint() && Nbt.contains(nbt, "Kit", Tag.TAG_STRING)) {
              String saved = Nbt.getString(nbt, "Kit");
              applyKit(saved.isEmpty() ? -1 : hardpoint().indexOf(Ids.tryParse(saved)));
              kitStack = kit >= 0 && Nbt.contains(nbt, "KitItem") ? ItemStack.parseOptional(provider, Nbt.getCompound(nbt, "KitItem"))
                      : ItemStack.EMPTY;
          }
          this.initWeapon(Nbt.getInt(nbt, "CurrentWeaponIndex"));
        CompoundTag weaponTag = Nbt.getCompound(nbt, "WeaponTag");
        this.indexedWeapons.forEach(weapon -> {
            if (Nbt.contains(weaponTag, weapon.getSerializeId(), Tag.TAG_COMPOUND)) {
                String serializeId = weapon.getSerializeId();
                if (serializeId != null) {
                    weapon.deserializeNBT(provider, Nbt.getCompound(weaponTag, serializeId));
                }
            }
        });
        if (airDefense != null && Nbt.contains(nbt, "AirDefense", Tag.TAG_COMPOUND)) {
            airDefense.load(Nbt.getCompound(nbt, "AirDefense"));
        }
        if (vehicleAI != null && Nbt.contains(nbt, "VehicleAI", Tag.TAG_COMPOUND)) {
            vehicleAI.load(Nbt.getCompound(nbt, "VehicleAI"));
        }
    }

}

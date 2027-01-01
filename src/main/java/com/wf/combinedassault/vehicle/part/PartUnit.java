package com.wf.combinedassault.vehicle.part;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.combinedassault.ballistics.component.ComponentDamage;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.pojo.DefenseStats;
import com.wf.combinedassault.dynamics.structure.VehicleCubeGroup;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.pack.sync.PartUnitSyncData;
import com.wf.combinedassault.pack.sync.SyncDataEntry;
import com.wf.combinedassault.pack.sync.SyncDataSerializers;
import com.wf.combinedassault.vehicle.VehicleContent;
import com.wf.combinedassault.vehicle.crew.CrewRole;
import com.wf.combinedassault.vehicle.crew.CrewRules;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.VehiclePart;
import com.wf.combinedassault.vehicle.message.ClientStationAction;
import com.wf.combinedassault.vehicle.part.data.PartUnitData;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.geom.api.OBB;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.common.util.INBTSerializable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnmodifiableView;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import com.wf.wflib.platform.nbt.Nbt;

public class PartUnit<T extends PartUnitData> implements INBTSerializable<CompoundTag> {

    protected final int index;
    protected final String id;
    private ComponentKind componentKind;
    protected final Component name;
    protected final AbstractVehicle vehicle;
    protected VehicleCubeGroup structureGroup;
    @Nullable
    protected VehicleCubeGroup rideGroup;
    protected List<VehicleCubeOBB> partCubeOBBs;
    protected LivingEntity owner;
    protected int ownerId;
    protected boolean detached;
    protected float health;
    protected float maxHealth;
    protected DefenseStats defenseStats = new DefenseStats();
    protected String renderBoneName;
    protected boolean isSeat;
    protected float seatRot;
    protected Vec3 seatOffset = Vec3.ZERO;
    protected Vec3 dismountOffset;
    protected Vec3 ownerViewOffset = null;
    protected Vec3 pivotOffset = Vec3.ZERO;
    protected ResourceLocation displayId;
    protected Vec3 displayOffset;
    protected PartUnit<?> parentPartUnit;
    protected List<PartUnit<?>> subPartUnits = new ArrayList<>();
    protected PartUnit<?> basePartUnit;
    protected List<PartUnit<?>> attPartUnits = new ArrayList<>();
    protected T data;
    protected PartUnitSyncData syncData;
    private SwitchableUnit<?> needsOn;
    @Nullable
    private SwitchableUnit<?> hatch;
    @Nullable
    private PartUnit<?> turnOut;
    @Nullable
    private SwitchableUnit<?> entryVia;
    private final List<SwitchableUnit<?>> doors = new ArrayList<>();

    public PartUnit(int index, AbstractVehicle vehicle, T data) {
        this.index = index;
        this.id = data.getId();
        this.name = Component.translatable(data.getName());
        this.vehicle = vehicle;
        this.data = data;
        this.health = data.getMaxHealth();
        this.maxHealth = data.getMaxHealth();
        this.defenseStats = data.getDefenseStats();
        this.renderBoneName = data.getRenderBone();
        this.isSeat = data.isSeat();
        this.seatRot = data.getSeatRot();
        this.seatOffset = data.getSeatOffset();
        this.dismountOffset = data.getDismountOffset();
        this.ownerViewOffset = data.getOwnerViewOffset();
        this.pivotOffset = data.getPivotOffset();
        this.displayId = data.getDisplayId();
        this.displayOffset = data.getDisplayOffset();
        this.syncData = new PartUnitSyncData(this);
        this.syncData.define(SyncDataSerializers.BOOLEAN, this::setDetached, this::isDetached, this.detached);
        this.syncData.define(SyncDataSerializers.FLOAT, this::setHealth, this::getHealth, this.health);
        this.syncData.define(SyncDataSerializers.VEC3, this::setSeatOffset, this::getSeatOffset, Vec3.ZERO);
    }

    public void buildStructure(Map<VehicleCubeGroup, VehicleCubeGroup> vehicleCubeGroupCopy) {
        this.partCubeOBBs = data.getRawPartCubeOBBs().stream().map(VehicleCubeOBB::new).collect(Collectors.toList());
        this.partCubeOBBs.forEach(cubeOBB -> cubeOBB.group = vehicleCubeGroupCopy.get(cubeOBB.group));
        this.structureGroup = vehicleCubeGroupCopy.get(data.getRawStructureGroup());
        this.rideGroup = vehicleCubeGroupCopy.get(data.getRawRideGroup());
    }

    /** {@code ride_frame} seat's frame group, else null. */
    @Nullable
    public VehicleCubeGroup rideGroup() {
        return rideGroup;
    }

    /** Hull, or for a {@code ride_frame} seat its frame: rider position and look follow it. */
    public Quaternionf rideRotation(float partialTick) {
        Quaternionf rot = vehicle.rotYXZ(partialTick);
        return rideGroup == null ? rot : rot.mul(rideGroup.globalTransform(partialTick).rotation());
    }

    /** Yaw the ride frame turned last tick relative to the hull, deg (vehicle yaw sense); 0 without one. */
    public float rideYawStep() {
        if (rideGroup == null) {
            return 0;
        }
        Quaternionf step = rideGroup.globalTransform(1).rotation().mul(rideGroup.globalTransform(0).rotation().invert(new Quaternionf()));
        return (float) -Math.toDegrees(step.getEulerAnglesYXZ(new Vector3f()).y);
    }

    /** Per part, after all parts of the vehicle exist; vehicle not yet attached to parts or added to the world. */
    public void combineAndInit(@UnmodifiableView Map<String, PartUnit<?>> partUnitsView, AbstractVehicle vehicle) {
        String needsOn = data.getNeedsOn();
        if (needsOn != null) {
            if (!(partUnitsView.get(needsOn) instanceof SwitchableUnit<?> switchable)) {
                throw new IllegalArgumentException("part " + id + ": needs_on " + needsOn + " is not a switchable part");
            }
            this.needsOn = switchable;
        }
        String hatch = data.getHatch();
        if (hatch != null) {
            if (!(partUnitsView.get(hatch) instanceof SwitchableUnit<?> switchable)) {
                throw new IllegalArgumentException("part " + id + ": hatch " + hatch + " is not a switchable part");
            }
            this.hatch = switchable;
        }
        String turnOut = data.getTurnOut();
        if (turnOut != null) {
            PartUnit<?> out = partUnitsView.get(turnOut);
            if (out == null || !out.getData().isSeat() || out.getData().getHatch() == null) {
                throw new IllegalArgumentException("part " + id + ": turn_out " + turnOut + " is not a seat with a hatch");
            }
            this.turnOut = out;
        }
        String via = data.getEntryVia();
        if (via != null) {
            if (!(partUnitsView.get(via) instanceof SwitchableUnit<?> switchable)) {
                throw new IllegalArgumentException("part " + id + ": entry_via " + via + " is not a switchable part");
            }
            this.entryVia = switchable;
        }
        for (String door : data.getDoors()) {
            if (!(partUnitsView.get(door) instanceof SwitchableUnit<?> switchable)) {
                throw new IllegalArgumentException("part " + id + ": doors " + door + " is not a switchable part");
            }
            addDoor(switchable);
        }
        for (String subPartUnitId : data.getSubPartUnitIds()) {
            PartUnit<?> subPartUnit = partUnitsView.get(subPartUnitId);
            if (subPartUnit != null) {
                addSubPartUnit(subPartUnit);
                subPartUnit.setParentPartUnit(this);
            }
        }
        for (PartUnit<?> partUnit : partUnitsView.values()) {
            if (structureGroup != null && structureGroup.children.contains(partUnit.structureGroup)) {
                attPartUnits.add(partUnit);
                partUnit.basePartUnit = this;
            }
        }
    }

    /** False while the {@code needs_on} part is off. */
    public boolean supported() {
        return needsOn == null || needsOn.isOn();
    }

    /** {@link #supported()} and its motion over. */
    public boolean supportSettled() {
        return needsOn == null || needsOn.isOn() && needsOn.settled();
    }

    /** Seat {@code hatch} part, or null. */
    @Nullable
    public SwitchableUnit<?> hatch() {
        return hatch;
    }

    /** Seat {@code entry_via} part, or null. */
    @Nullable
    public SwitchableUnit<?> entryVia() {
        return entryVia;
    }

    void addDoor(SwitchableUnit<?> door) {
        if (!doors.contains(door)) {
            doors.add(door);
        }
    }

    /** Doors between this seat and the outside; empty => open seat. */
    public List<SwitchableUnit<?>> doors() {
        return doors;
    }

    /** Seat {@code turn_out} part, or null. */
    @Nullable
    public PartUnit<?> turnOut() {
        return turnOut;
    }

    public void onRemoved() {}

    @OnlyIn(Dist.CLIENT)
    public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, float partialTick) {}

    public void tick() {
        if (!this.getVehicle().level().isClientSide()) {
            syncData.tick();
        } else {
            tickParticle();
        }
    }

    @OnlyIn(Dist.CLIENT)
    protected void tickParticle() {}

    public void afterVehicleRot(float dXRot, float dYRot, float dZRot) {}

    /** Vehicle went over an edge of the ground: world positions and directions kept between ticks go along. */
    public void crossed(Turn turn) {}

    public boolean onInteract(Player player, InteractionHand hand) {
        return true;
    }

    public void hurt(DamageSource damageSource, float amount) {
        setHealth(Math.max(0, health - amount));
    }

    public PartUnitSyncData getSyncData() {
        return syncData;
    }

    public List<VehicleCubeOBB> getPartCubeOBBs() {
        return partCubeOBBs;
    }

    public List<OBB> getOBBs() {
        return partCubeOBBs.stream().map(VehicleCubeOBB::obb).toList();
    }

    public VehicleCubeOBB getLargestCube() {
        VehicleCubeOBB largestCube = null;
        double largestVolume = 0;
        for (VehicleCubeOBB cubeOBB : getPartCubeOBBs()) {
            double volume = cubeOBB.volume();
            if (volume > largestVolume) {
                largestVolume = volume;
                largestCube = cubeOBB;
            }
        }
        return largestCube;
    }

    public Vec3 worldPivotPosition() {
        return worldPositionWithBaseRot(pivotOffset);
    }

    public Vec3 worldSeatPosition() {
        float eyeHeight = getOwner() == null ? 2 : owner.getEyeHeight();
        return worldPositionWithSelfRot(new Vec3(seatOffset.x, seatOffset.y  - eyeHeight, seatOffset.z));
    }

    /** {@code sensor}: weapon part this seat looks through (spotter); null => none. */
    @Nullable
    public WeaponUnit sensorUnit() {
        String sensor = data.getSensor();
        return sensor == null ? null : (WeaponUnit) vehicle.getPartUnit(sensor).orElseThrow();
    }

    /** Crew on + a seat declares {@code sensor} = this station: that seat aims, the station seat only fires. */
    public boolean aimedFromSensorSeat() {
        if (!CrewRules.enabled()) {
            return false;
        }
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part.sensorUnit() == this) {
                return true;
            }
        }
        return false;
    }

    /** Another occupant spots through this sight: their slew owns it. */
    public boolean spottedBy(@Nullable LivingEntity except) {
        for (PartUnit<?> part : vehicle.getPartUnits()) {
            if (part != this && part.getOwner() != null && part.getOwner() != except && part.sensorUnit() == this) {
                return true;
            }
        }
        return false;
    }

    public Vec3 worldDismountPosition() {
        if (dismountOffset == null) {
            return null;
        }
        return worldPosition(dismountOffset);
    }

    /** Remote camera lens (UAV feed); server safe. */
    public Vec3 worldCameraPosition() {
        return worldOwnerViewPosition(1.0F);
    }

    public Vec3 worldOwnerViewPosition(float partialTick) {
        return worldPosition(ownerViewOffset == null ? seatOffset : ownerViewOffset, partialTick);
    }

    public Vec3 worldPeriscopePosition(float partialTick) {
        return data.getPeriscopeOffset() != null ? worldPosition(data.getPeriscopeOffset(), partialTick)
                : worldOwnerViewPosition(partialTick);
    }

    /**
     * {@code offsetFromVehicle}: pivot-relative offset in the unrotated frame; rotated through hull/part/attachment
     * to world space.
     */
    public Vec3 worldPosition(Vec3 offsetFromVehicle) {
        return worldPosition(offsetFromVehicle, 1.0F);
    }

    public Vec3 worldPositionWithBaseRot(Vec3 offsetFromVehicle) {
        return worldPositionWithBaseRot(offsetFromVehicle, 1.0F);
    }

    public Vec3 worldPositionWithSelfRot(Vec3 offsetFromVehicle) {
        return worldPositionWithSelfRot(offsetFromVehicle, 1.0F);
    }

    public Vec3 worldPosition(Vec3 offsetFromVehicle, float partialTick) {
        if (offsetFromVehicle == null) {
            return vehicle.position(partialTick);
        }
        return worldPositionWithSelfRot(offsetFromVehicle, partialTick);
    }

    public Vec3 worldPositionWithBaseRot(Vec3 offsetFromVehicle, float partialTick) {
        if (structureGroup == null || structureGroup.parent == null) {
            return worldPositionWithVehicleRot(offsetFromVehicle, partialTick);
        }
        return worldPositionWithGroupRot(offsetFromVehicle, structureGroup.parent, partialTick);
    }

    public Vec3 worldPositionWithSelfRot(Vec3 offsetFromVehicle, float partialTick) {
        VehicleCubeGroup group = structureGroup != null ? structureGroup : rideGroup;
        if (group == null) {
            return worldPositionWithVehicleRot(offsetFromVehicle, partialTick);
        }
        return worldPositionWithGroupRot(offsetFromVehicle, group, partialTick);
    }

    public Vec3 worldPositionWithGroupRot(Vec3 offsetFromVehicle, VehicleCubeGroup group, float partialTick) {
        Vec3 rotatedOffset = group.globalTransform(offsetFromVehicle.subtract(group.pivotOffset), true,
                        currentGroup -> getViewGroupRotation(currentGroup, partialTick),
                        currentGroup -> currentGroup.offsetO.lerp(currentGroup.offset, partialTick))
                .offset()
                .subtract(vehicle.centerOffset);
        Vector3f worldOffset = vehicle.rotYXZ(partialTick).transform(rotatedOffset.toVector3f());
        return vehicle.position(partialTick).add(vehicle.centerOffset)
                .add(worldOffset.x, worldOffset.y, worldOffset.z);
    }

    private Vec3 worldPositionWithVehicleRot(Vec3 offsetFromVehicle, float partialTick) {
        Vector3f worldOffset = vehicle.rotYXZ(partialTick)
                .transform(offsetFromVehicle.subtract(vehicle.centerOffset).toVector3f());
        return vehicle.position(partialTick).add(vehicle.centerOffset)
                .add(worldOffset.x, worldOffset.y, worldOffset.z);
    }

    protected Quaternionf getViewGroupRotation(VehicleCubeGroup group, float partialTick) {
        if (partialTick != 1.0F && group.rotationO != null) {
            return new Quaternionf(group.rotationO).slerp(group.rotation, partialTick);
        }
        return new Quaternionf(group.rotation);
    }

    public Component getName() {
        return name;
    }

    public float getHealth() {
        return health;
    }

    /** kg carried on top of curb weight: fitted hardware, payload. */
    public float mass() {
        return 0;
    }

    public void setHealth(float health) {
        this.health = health;
    }

    public float getMaxHealth() {
        return maxHealth;
    }

    public void setMaxHealth(float maxHealth) {
        this.maxHealth = maxHealth;
    }

    public DefenseStats getDefenseStats() {
        return defenseStats;
    }

    public String getRenderBoneName() {
        return renderBoneName;
    }

    public int getIndex() {
        return index;
    }

    @NotNull
    public AbstractVehicle getVehicle() {
        return vehicle;
    }

    public VehicleCubeGroup getStructureGroup() {
        return structureGroup;
    }

    public boolean isSeat() {
        return isSeat;
    }

    public LivingEntity getOwner() {
        if (this.owner == null && this.ownerId != -1) {
            if (this.vehicle.level().getEntity(this.ownerId) instanceof LivingEntity livingEntity) {
                this.owner = livingEntity;
            }
        }
        return this.owner;
    }

    /** Who aims and fires it. */
    @Nullable
    public LivingEntity gunner() {
        return getOwner();
    }

    public void setOwner(LivingEntity owner) {
        if (owner == null) {
            this.owner = null;
            this.ownerId = -1;
        } else {
            this.owner = owner;
            this.ownerId = owner.getId();
        }
    }

    public void setOwnerId(int ownerId) {
        this.ownerId = ownerId;
    }

    public Vec3 getOwnerViewOffset() {
        return ownerViewOffset;
    }

    public Vec3 getPivotOffset() {
        return pivotOffset;
    }

    public Vec3 getOffset() {
        return structureGroup == null ? Vec3.ZERO : structureGroup.offset;
    }

    public void setOffset(Vec3 offset) {
        if (structureGroup != null) {
            structureGroup.offset = offset;
        }
    }

    public void setPivotOffset(Vec3 pivotOffset) {
        this.pivotOffset = pivotOffset;
    }

    public ResourceLocation getDisplayId() {
        return displayId;
    }

    public Vec3 getDisplayOffset() {
        return displayOffset;
    }

    public float getSeatRot() {
        return vehicle.getYRot() + seatRot + frameYaw(seatFrame(), 1.0F);
    }

    /** {@link #getSeatRot()} as drawn: hull yaw + frame traverse interpolated. */
    public float getSeatRot(float partialTick) {
        return vehicle.getViewYRot(partialTick) + seatRot + frameYaw(seatFrame(), partialTick);
    }

    /** Frame the seat position rides ({@link #worldSeatPosition}); null => hull. */
    @Nullable
    protected VehicleCubeGroup seatFrame() {
        return structureGroup != null ? structureGroup : rideGroup;
    }

    /** {@code group}'s yaw off the hull, deg (vehicle yaw sense). */
    protected float frameYaw(@Nullable VehicleCubeGroup group, float partialTick) {
        Quaternionf rot = new Quaternionf();
        for (VehicleCubeGroup at = group; at != null; at = at.parent) {
            rot.premul(getViewGroupRotation(at, partialTick));
        }
        return (float) -Math.toDegrees(rot.getEulerAnglesYXZ(new Vector3f()).y);
    }

    public void applySeatRot(LivingEntity passenger) {
        float takeSeatRot = getSeatRot();
        passenger.setYRot(takeSeatRot);
        passenger.setYBodyRot(takeSeatRot);
        passenger.setYHeadRot(takeSeatRot);
    }

    public Vec3 getSeatOffset() {
        return seatOffset;
    }

    public void setSeatOffset(Vec3 seatOffset) {
        this.seatOffset = seatOffset;
    }

    public Vec3 getDismountOffset() {
        return dismountOffset;
    }

    /** Part listing this one in {@code sub_part_unit_ids}, or null. */
    @Nullable
    public PartUnit<?> getParentPartUnit() {
        return parentPartUnit;
    }

    public void setParentPartUnit(PartUnit<?> parentPartUnit) {
        this.parentPartUnit = parentPartUnit;
    }

    public void addSubPartUnit(PartUnit<?> partUnit) {
        this.subPartUnits.add(partUnit);
    }

    public List<PartUnit<?>> getAttPartUnits() {
        return attPartUnits;
    }

    @OnlyIn(Dist.CLIENT)
    public void onUpdateReceived(List<SyncDataEntry<?>> entries) {
        syncData.onUpdateReceived(entries);
    }

    public void onClientMessageReceived(ClientStationAction message, Player player) {
        // Aim and fire name any part by index: only that part's owner (crew on => its gunner), or aim from its spotter seat.
        PartUnit<?> target = vehicle.getPartUnits().get(message.partUnitIndex);
        PartUnit<?> own = vehicle.getOwnOperatorUnit(player);
        boolean spotting = !message.shoot && own != null && own.sensorUnit() == target;
        if (!spotting && (target.gunner() != player || CrewRules.enabled() && (!CrewRules.has(vehicle, player, CrewRole.GUNNER)
                || !message.shoot && target.aimedFromSensorSeat()))) {
            return;
        }
        if (message.shoot) {
            vehicle.shoot(message.partUnitIndex, message.weaponIndex, message.aimContexts, player);
        } else {
            PartUnit<?> partUnit = vehicle.getPartUnits().get(message.partUnitIndex);
            if (partUnit instanceof RotatableUnit<?> rotatableUnit) {
                rotatableUnit.setXAimRot(message.xAimRot);
                rotatableUnit.setYAimRot(message.yAimRot);
                if (rotatableUnit instanceof WeaponUnit weaponUnit) {
                    weaponUnit.updateWorldAimVec();
                }
            }
        }
    }

    public T getData() {
        return data;
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Detached", detached);
        tag.putFloat("Health", health);
        return tag;
    }

    @Override
    public void deserializeNBT(@NotNull HolderLookup.Provider provider, @NotNull CompoundTag nbt) {
        if (Nbt.contains(nbt, "Detached", Tag.TAG_ANY_NUMERIC)) {
            this.detached = Nbt.getBoolean(nbt, "Detached");
        }
        if (Nbt.contains(nbt, "Health", Tag.TAG_ANY_NUMERIC)) {
            this.health = Nbt.getFloat(nbt, "Health");
        }
    }

    public VehiclePart detach() {
        VehicleCubeOBB largestCube = getLargestCube();
        if (largestCube == null) {
            return null;
        }
        largestCube.update(vehicle);
        OBB worldObb = largestCube.obb();
        Vec3 cubeCenterWorld = new Vec3(worldObb.center().x, worldObb.center().y, worldObb.center().z);
        double halfHeight = largestCube.height / 2;
        VehiclePart vehiclePart = new VehiclePart(VehicleContent.VEHICLE_PART.get(), vehicle.level());
        vehiclePart.initPart(this);
        if (this instanceof RotatableUnit<?> rotatableUnit) {
            Vec2 rot = rotatableUnit.worldRot();
            vehiclePart.setXRot(rot.x);
            vehiclePart.setYRot(rot.y);
            vehiclePart.setZRot(rotatableUnit.worldZRot());
        } else {
            vehiclePart.setXRot(vehicle.getXRot());
            vehiclePart.setYRot(vehicle.getYRot());
            vehiclePart.setZRot(vehicle.getZRot());
        }
        Vector3f bottomWorldOffset = vehiclePart.rotYXZ().transform(new Vector3f(0, (float) halfHeight, 0));
        Vec3 bottomWorld = cubeCenterWorld.subtract(bottomWorldOffset.x, bottomWorldOffset.y, bottomWorldOffset.z);
        vehiclePart.setPos(bottomWorld.x, bottomWorld.y, bottomWorld.z);
        setDetached(true);
        return vehiclePart;
    }

    @NotNull
    public String getId() {
        return id;
    }

    /** Id, class and data are fixed per instance. */
    public ComponentKind componentKind() {
        if (componentKind == null) {
            componentKind = ComponentDamage.resolve(this);
        }
        return componentKind;
    }

    public boolean isDefensive() {
        return health > 0;
    }

    public boolean isDestroyed() {
        return health == 0;
    }

    public boolean isDetachable() {
        return data.isDetachable() && renderBoneName != null && !renderBoneName.isBlank() && structureGroup != null;
    }

    public boolean isDetached() {
        return detached || (basePartUnit != null && basePartUnit.isDetached());
    }

    public void setDetached(boolean detached) {
        this.detached = detached;
    }

}

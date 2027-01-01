package com.wf.combinedassault.aircraft;

import com.wf.combinedassault.aircraft.client.FixedWingVehicleContext;
import com.wf.combinedassault.aircraft.client.FixedWingVehicleDisplay;
import com.wf.combinedassault.aircraft.part.AirbrakeUnit;
import com.wf.combinedassault.aircraft.part.FlapUnit;
import com.wf.combinedassault.aircraft.part.ThrustUnit;
import com.wf.combinedassault.aircraft.part.data.FlapUnitData;
import com.wf.combinedassault.aircraft.pojo.Exhaust;
import com.wf.combinedassault.aircraft.pojo.FloatHullInfo;
import com.wf.combinedassault.ballistics.component.ComponentDamage;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.ComponentLoss;
import com.wf.combinedassault.ballistics.component.HullComponents;
import com.wf.combinedassault.ballistics.component.VehicleRotors;
import com.wf.combinedassault.ballistics.component.VehicleSystems;
import com.wf.combinedassault.dynamics.Attitude;
import com.wf.combinedassault.dynamics.PhysicsHelper;
import com.wf.combinedassault.dynamics.part.LandingGearUnit;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.pack.IAnimationEntity;
import com.wf.combinedassault.pack.IAnimationInstance;
import com.wf.combinedassault.naval.WaterColumn;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplay;
import com.wf.combinedassault.vehicle.VehicleDamageTypes;
import com.wf.combinedassault.vehicle.audio.HullLoop;
import com.wf.combinedassault.vehicle.audio.VehicleSounds;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.message.VehicleCommand;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.remote.Mobility;
import com.wf.combinedassault.vehicle.util.ParticleUtil;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.physics.api.BodyState;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.EngineSound;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import com.wf.wflib.platform.nbt.Nbt;

public class FixedWingVehicle extends AbstractVehicle
        implements IAnimationEntity<FixedWingVehicle, FixedWingVehicleContext> {

    public static final EntityDataAccessor<Float> THROTTLE_LEVEL = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Boolean> AUTOPILOT = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.BOOLEAN);
    /** Hold targets, set at engage: height (blocks), heading (yaw deg). */
    public static final EntityDataAccessor<Float> AUTOPILOT_Y = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> AUTOPILOT_YAW = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> PITCH_INPUT = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> YAW_INPUT = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> ROLL_INPUT = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Boolean> AEROBATIC_SMOKE_ON = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Integer> AEROBATIC_SMOKE_R = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Integer> AEROBATIC_SMOKE_G = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<Integer> AEROBATIC_SMOKE_B = SynchedEntityData.defineId(FixedWingVehicle.class, EntityDataSerializers.INT);
    @OnlyIn(Dist.CLIENT)
    private HullLoop landing;
    @OnlyIn(Dist.CLIENT)
    private HullLoop smoke;
    public VehicleCubeOBB aerodynamicCubeOBB;
    public float thrust = 8000f;
    public float thrustK = 1.5f;
    public float ceiling = 512;
    public float ceilingHard;
    public float xRotInputStep = 0.2f;
    public float yRotInputStep = 0.5f;
    public float zRotInputStep = 0.2f;
    public float airDragKMin = 2f;
    public float airDragKMax = 8f;
    public float liftToDragK = 6;
    /** Pack attribute: altitude + heading hold available. */
    public boolean hasAutopilot;
    /** Nose-up deg that holds level at the current speed; integrated while engaged. */
    private float autopilotTrim;
    /** Mouse aim at engage: leaving it by {@link #AUTOPILOT_BREAKOUT} disengages. */
    private float autopilotAimX, autopilotAimY;
    private static final float AUTOPILOT_BREAKOUT = 25;
    /** Stick deflection that disengages. */
    private static final float AUTOPILOT_STICK = 0.35f;
    public float groundPitch = 0;
    public float angleOfAttackMin = -10f;
    public float angleOfAttackMax = 25f;
    public float xRotInputDragK = 1f;
    public float yRotInputDragK = 1f / 4;
    public float zRotInputDragK = 1f / 8;
    public float turnRateBySpeed = 1f / 2.5f;
    public float xTurnRate = 2;
    public float yTurnRate = 3;
    public float zTurnRate = 8;
    public float vtolTurnRate = 0;
    public float propellerSpeed = 0;
    public float directionalStability = 1;
    public float propellerWash = 0;
    public List<Vec3> vortexOffsets;
    public List<Vec3> aerobaticSmokeOffsets;
    public List<Exhaust> exhausts = List.of();
    @Nullable
    public FloatHullInfo floatHull;
    private final WaterColumn waterColumn = new WaterColumn();
    /** Mean keel depth / draft this tick; 0 = clear of the water. */
    private double immersion;
    public float throttleLevelO;
    public float throttleLevel;
    public float pitchInput;
    public float pitchInputO;
    public float yawInput;
    public float yawInputO;
    public float rollInput;
    public float rollInputO;
    public LandingGearUnit landingGear;
    public AirbrakeUnit airbrakeUnit;
    public List<FlapUnit> flapUnits = List.of();
    public ThrustUnit thrustUnit;
    private IAnimationInstance<FixedWingVehicleContext> animationInstance;

    /** Flight response; fixed-wing uses only its sideslip term, the rest is its own. */
    protected final AircraftAerodynamics aerodynamics = new AircraftAerodynamics();
    private final WingLoss wingLoss = new WingLoss();

    public FixedWingVehicle(EntityType<? extends AbstractVehicle> pEntityType, Level pLevel) {
        super(pEntityType, pLevel);
        this.driverXYRotControl = true;
        this.physicsEngine.lockCenterRot = true;
    }


    @Override
    public IAnimationInstance<FixedWingVehicleContext> getAnimationInstance() {
        return animationInstance;
    }

    @Override
    public void initDisplayData(VehicleDisplay<?, ?> display) {
        super.initDisplayData(display);
        if (display instanceof FixedWingVehicleDisplay fixedWingVehicleDisplay) {
            this.animationInstance = fixedWingVehicleDisplay.createAnimationInstance(this);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(THROTTLE_LEVEL, 0f);
        builder.define(AUTOPILOT, false);
        builder.define(AUTOPILOT_Y, 0f);
        builder.define(AUTOPILOT_YAW, 0f);
        builder.define(PITCH_INPUT, 0f);
        builder.define(YAW_INPUT, 0f);
        builder.define(ROLL_INPUT, 0f);
        builder.define(AEROBATIC_SMOKE_ON, false);
        builder.define(AEROBATIC_SMOKE_R, 179);
        builder.define(AEROBATIC_SMOKE_G, 179);
        builder.define(AEROBATIC_SMOKE_B, 179);
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putFloat("ThrottleLevel", getThrottleLevel());
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (Nbt.contains(compound, "ThrottleLevel")) {
            setThrottleLevel(Mth.clamp(Nbt.getFloat(compound, "ThrottleLevel"), 0, 100));
        }
        if (landingGear != null) {
            LandingGearUnit.setAll(this, isLandingGearUp());
        }
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        super.writeSpawnData(buffer);
        buffer.writeBoolean(isLandingGearUp());
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        super.readSpawnData(buffer);
        if (landingGear != null) {
            LandingGearUnit.setAll(this, isLandingGearUp());
        }
    }

    @Override
    public void onCommand(VehicleCommand command, Player player) {
        switch (command) {
            case VehicleCommand.Gear g -> {
                if (landingGear == null) {
                    player.displayClientMessage(Component.translatable("tips.no_landing_gear"), true);
                } else if (hasPower()) {
                    LandingGearUnit.setAll(this, !isLandingGearUp());
                }
            }
            case VehicleCommand.Airbrake a -> {
                if (airbrakeUnit == null) {
                    player.displayClientMessage(Component.translatable("tips.no_airbrake"), true);
                } else if (hasPower()) {
                    airbrakeUnit.setOn(!airbrakeUnit.isOn());
                }
            }
            case VehicleCommand.Autopilot a -> {
                if (!hasAutopilot) {
                    player.displayClientMessage(Component.translatable("tips.no_autopilot"), true);
                } else if (isAutopilot()) {
                    disengageAutopilot(player);
                } else if (onGround() || afloat() || !hasPower() || isDestroyed()) {
                    player.displayClientMessage(Component.translatable("tips.autopilot_unavailable"), true);
                } else {
                    engageAutopilot();
                    player.displayClientMessage(Component.translatable("tips.autopilot_on", (int) getY(), (int) Mth.wrapDegrees(getYRot())), true);
                }
            }
            case VehicleCommand.FlapStep f -> {
                if (flapUnits.isEmpty()) {
                    player.displayClientMessage(Component.translatable("tips.no_flaps"), true);
                } else if (hasPower()) {
                    for (FlapUnit flap : flapUnits) {
                        flap.step(f.step());
                    }
                }
            }
            case VehicleCommand.Smoke s -> {
                setAerobaticSmokeOn(!isAerobaticSmokeOn());
                setAerobaticSmokeR(s.r() & 0xFF);
                setAerobaticSmokeG(s.g() & 0xFF);
                setAerobaticSmokeB(s.b() & 0xFF);
                if (isAerobaticSmokeOn()) {
                    VehicleSounds.at(this, position(), VehicleSounds.SMOKE_START, AudioCategory.VEHICLES);
                }
            }
            default -> super.onCommand(command, player);
        }
    }

    @Override
    public void shoot(int partUnitIndex, int weaponIndex, List<AimContext> aimContexts, @Nullable LivingEntity operator) {
        if (partUnits.get(partUnitIndex) instanceof WeaponUnit weaponUnit) {
            weaponUnit.shoot(weaponIndex, aimContexts, operator);
        }
    }

    @Override
    protected boolean shredsWhenDestroyed() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            tickInput();
        } else {
            wingLoss.tick(this);
        }
    }

    @Override
    public void updateOBBs() {
        super.updateOBBs();
        aerodynamicCubeOBB.update(this);
    }

    @Override
    protected void tickEnergy() {
        float energy = getEnergy();
        energy = org.joml.Math.max(0, energy - burnPerTick() * getPower() / 100 * getThrottleLevel() / 100);
        setEnergy(energy);
    }

    private void tickInput() {
        throttleLevelO = throttleLevel;
        pitchInputO = pitchInput;
        yawInputO = yawInput;
        rollInputO = rollInput;
        if (level().isClientSide()) {
            throttleLevel = getThrottleLevel();
            pitchInput = getPitchInput();
            yawInput = getYawInput();
            rollInput = getRollInput();
        }
    }

    public boolean isAutopilot() {
        return entityData.get(AUTOPILOT);
    }

    public float getAutopilotYaw() {
        return entityData.get(AUTOPILOT_YAW);
    }

    /** Server. Holds this height and heading; trim seeded from the current attitude less the climb angle. */
    private void engageAutopilot() {
        entityData.set(AUTOPILOT, true);
        entityData.set(AUTOPILOT_Y, (float) getY());
        entityData.set(AUTOPILOT_YAW, getYRot());
        autopilotTrim = -getXRot() - (float) Math.toDegrees(pathAngle());
        autopilotAimX = controlUnit.xRot;
        autopilotAimY = controlUnit.yRot;
    }

    /** Test hook: engage without a player. */
    public void engageAutopilotForTest() {
        engageAutopilot();
    }

    private void disengageAutopilot(@Nullable Player player) {
        entityData.set(AUTOPILOT, false);
        if (player != null) {
            player.displayClientMessage(Component.translatable("tips.autopilot_off"), true);
        }
    }

    /** Climb angle of the actual track, rad. */
    private double pathAngle() {
        double rise = getY() - yo;
        return Math.atan2(rise, Math.max(1.0E-3, Math.hypot(getX() - xo, getZ() - zo)));
    }

    private float autopilotPitch;

    /** Commanded nose-up deg. */
    private float autopilotPitch() {
        return autopilotPitch;
    }

    /**
     * Altitude loop: height error -> wanted climb angle (<= {@link #AP_MAX_CLIMB}); trim integrates the climb-angle error,
     * pitch = trim + proportional. Heading is the aim yaw the mouse-aim roll / rudder logic already flies.
     * Disengages on stick / key / mouse breakout, ground contact, power loss. @return engaged this tick
     */
    private boolean tickAutopilot(Vec3 upDirection) {
        if (!isAutopilot()) {
            return false;
        }
        boolean keys = controlUnit.up || controlUnit.down || controlUnit.left || controlUnit.right
                || controlUnit.leftYaw || controlUnit.rightYaw;
        boolean stick = controlUnit.stick && (Math.abs(controlUnit.stickX) > AUTOPILOT_STICK || Math.abs(controlUnit.stickY) > AUTOPILOT_STICK);
        boolean mouse = !controlUnit.stick && (Math.abs(controlUnit.xRot - autopilotAimX) > AUTOPILOT_BREAKOUT
                || Math.abs(Mth.wrapDegrees(controlUnit.yRot - autopilotAimY)) > AUTOPILOT_BREAKOUT);
        if (level().isClientSide()) {
            // Server decides; client predicts with the synced state until it clears.
            return computeAutopilot();
        }
        if (keys || stick || mouse && getDriver() != null || onGround() || afloat() || !hasPower() || isDestroyed() || getDriver() == null && !autopilotControl) {
            disengageAutopilot(getDriver() instanceof Player p ? p : null);
            return false;
        }
        return computeAutopilot();
    }

    private static final float AP_MAX_CLIMB = 8;
    private static final float AP_CLIMB_PER_BLOCK = 0.4f;
    private static final float AP_P = 1.2f;
    private static final float AP_I = 0.02f;

    private boolean computeAutopilot() {
        float error = entityData.get(AUTOPILOT_Y) - (float) getY();
        float wanted = Mth.clamp(error * AP_CLIMB_PER_BLOCK, -AP_MAX_CLIMB, AP_MAX_CLIMB);
        float miss = wanted - (float) Math.toDegrees(pathAngle());
        autopilotTrim = Mth.clamp(autopilotTrim + miss * AP_I, -10, 20);
        autopilotPitch = Mth.clamp(autopilotTrim + miss * AP_P, -25, 25);
        return true;
    }

    @Override
    protected Vec3 tickMove() {
        // Wreck: rigid body only.
        physicsEngine.lockCenterRot = false;
        physicsEngine.yawRotOnly = false;
        if (isDestroyed()) {
            weathervane();
            return Vec3.ZERO;
        }
        Vector3f[] axes;
        // gear feet resting: onGround(); groundedOrOnDeck() tests the block under the origin (> 1 block up on tall gear)
        boolean onGround = onGround() || groundedOrOnDeck();
        // Stance (below) owns pitch / roll only with the gear down; propped (hull on a vehicle, a ledge, gear leg
        // severed) => free. Latched until it rolls or flies: stance re-engaging at rest lifts the feet again.
        if (!onGround || getDeltaMovement().horizontalDistanceSqr() > TAXI * TAXI) {
            propped = false;
        }
        propped |= onGround && rollsOnGear() && !standsOnGear();
        boolean stance = onGround && rollsOnGear() && !propped;
        sampleWater();
        boolean afloat = immersion > 0 && !stance;
        physicsEngine.yawRotOnly = stance;
        if (onGround) {
            axes = getMainCubeOBB().obb().getAxes();
        } else {
            axes = aerodynamicCubeOBB.obb().getAxes();
        }
        Vec3 forwardDirection = new Vec3(axes[2]);
        Vec3 upDirection = new Vec3(axes[1]);
        Vec3 leftDirection = new Vec3(axes[0]);
        float throttleLevel = getThrottleLevel();
        if (controlUnit.forward || controlUnit.backward) {
            if (thrustK > 1) {
                if (controlUnit.forward && throttleLevel + 5 > 100) {
                    throttleLevel = 100 * thrustK;
                } else if (controlUnit.backward && throttleLevel > 100) {
                    throttleLevel = 100;
                } else {
                    throttleLevel = Mth.clamp(throttleLevel + (controlUnit.forward ? 5 : -5), 0, 100);
                }
            } else {
                throttleLevel = Mth.clamp(throttleLevel + (controlUnit.forward ? 5 : -5), 0, 100);
            }
        }
        setThrottleLevel(Math.max(0f, throttleLevel));
        if (thrustUnit != null) {
            if ((controlUnit.functionalUp || controlUnit.functionalDown)) {
                if (controlUnit.functionalUp) {
                    thrustUnit.setXAimRot(Math.max(thrustUnit.getXAimRot() - 5, thrustUnit.getXRotMin()));
                } else {
                    thrustUnit.setXAimRot(Math.min(thrustUnit.getXAimRot() + 5, thrustUnit.getXRotMax()));
                }
                if (operatorChannel.get() instanceof Player player) {
                    player.displayClientMessage(Component.translatable("tips.thrust_vector", thrustUnit.getXAimRot()), true);
                }
            }
        }
        tickInput();
        boolean autopilot = tickAutopilot(upDirection);
        float xRotInput = pitchInput;
        float yRotInput = yawInput;
        float zRotInput = rollInput;
        if (controlUnit.up || controlUnit.down) {
            xRotInput += (controlUnit.up ? -1 : 1) * xRotInputStep;
            xRotInput = Math.signum(xRotInput) * Math.min(1, Math.abs(xRotInput));
        }
        if (controlUnit.leftYaw || controlUnit.rightYaw) {
            yRotInput += (controlUnit.leftYaw ? 1 : -1) * yRotInputStep;
            yRotInput = Math.signum(yRotInput) * Math.min(1, Math.abs(yRotInput));
        }
        if (controlUnit.left || controlUnit.right) {
            zRotInput += (controlUnit.left ? -1 : 1) * zRotInputStep;
            zRotInput = Math.signum(zRotInput) * Math.min(1, Math.abs(zRotInput));
        }
        if (getDriver() == null && !autopilotControl) {
            controlUnit.xRot = 0;
            controlUnit.yRot = getYRot();
        }
        if (controlUnit.stick && !autopilot) {
            // Cockpit stick: pitch/roll straight from the mouse; yaw keys only, else weathercock.
            if (!(controlUnit.up || controlUnit.down)) {
                xRotInput = controlUnit.stickY;
            }
            if (!(controlUnit.left || controlUnit.right)) {
                zRotInput = controlUnit.stickX;
            }
            if (!(controlUnit.leftYaw || controlUnit.rightYaw)) {
                yRotInput = 0;
            }
        } else {
            float aimYaw = autopilot ? getAutopilotYaw() : controlUnit.yRot;
            Vec3 aimVec = autopilot ? VectorUtil.rotToVec(-autopilotPitch(), aimYaw)
                    : VectorUtil.rotToVec(controlUnit.xRotKeep ? getXRot() : controlUnit.xRot, controlUnit.yRotKeep ? getYRot() : controlUnit.yRot);
            if (!(controlUnit.up || controlUnit.down)) {
                double xDiff = aimVec.dot(upDirection);
                xRotInput = (float) (Math.signum(-xDiff) * Math.min(1, Math.abs(xDiff) * xRotInputStep * 40));
            }
            if (!(controlUnit.leftYaw || controlUnit.rightYaw)) {
                double yDiff = aimVec.dot(leftDirection);
                // Dead band: float noise held the rudder off zero, so the fin (weathercock) never acted.
                yRotInput = (float) (Math.signum(yDiff) * Math.min(1, Math.max(0, Math.abs(yDiff) - AIM_YAW_DEAD) * yRotInputStep * 40));
            }
            if (!(controlUnit.left || controlUnit.right)) {
                float yRotDiff = Mth.wrapDegrees(VectorUtil.vecToRot(forwardDirection).y - aimYaw);
                double yDiff = aimVec.dot(leftDirection);
                float zRot = getZRot();
                if (Math.abs(yRotDiff) > 5) {
                    if (Math.abs(yDiff) <= 0.05) {
                        zRotInput = zRotInput / 4;
                    } else {
                        zRotInput = (float) (Math.signum(-yDiff) * Math.min(1, Math.abs(yDiff) * zRotInputStep * 4));
                    }
                } else {
                    float toZRotInput = -Math.signum(zRot) * Math.min(1, Math.abs(zRot) / 128);
                    float zRotInputDiff = toZRotInput - zRotInput;
                    if (Math.abs(zRotInputDiff) < zRotInputStep) {
                        zRotInput = toZRotInput;
                    } else {
                        zRotInput += Math.signum(zRotInputDiff) * zRotInputStep;
                    }
                }
            }
        }
        double mass = physicsEngine.mass;
        Vec3 airSpeed = getDeltaMovement();
        if (onGround) {
            double al = airSpeed.length();
            if (controlUnit.leftYaw || controlUnit.rightYaw) {
                float k = (float) (al / 1.4);
                turnBy(controlUnit.leftYaw ? -k : k);
                forwardDirection = getLookAngle();
                airSpeed = forwardDirection.scale(Math.max(0, al - 0.0001));
            }
            if (isLandingGearUp() && airSpeed.length() > 0.1) {
                airSpeed = airSpeed.normalize().scale(Math.max(0, al - 0.001));
                hurt(VehicleDamageTypes.Sources.vehicleCollision(level().registryAccess(), this, this.getDriver(), null), 1);
            } else if (controlUnit.backward) {
                airSpeed = airSpeed.normalize().scale(Math.max(0, al - 0.0001));
            }
        }
        float power = (float) (throttleLevel / 100 * getPower() / 100 * strain());
        // Props / proprotors (rotor systems) carry the thrust.
        float propulsion = power * VehicleRotors.of(this).lift() * VehicleSystems.engineScale(this)
                * AirLimits.thrust(position().y, AirLimits.scaled(ceiling), flameoutY());
        double advance = getDeltaMovement().dot(forwardDirection) * PhysicsHelper.TICKS_PER_SECOND;
        float thrust = this.thrust * propulsion * (propellerSpeed > 0 && advance > propellerSpeed ? (float) (propellerSpeed / advance) : 1);
        double a = PhysicsHelper.accelerationPerTick(thrust, mass);
        Vec3 thrustDirection = onGround || afloat ? new Vec3(forwardDirection.x, 0, forwardDirection.z).normalize() : forwardDirection;
        if (thrustUnit != null) {
            thrustDirection = thrustUnit.worldVec();
        }
        airSpeed = airSpeed.add(thrustDirection.scale(a));
        if (position().y > flameoutY() && airSpeed.y > 0) {
            airSpeed = new Vec3(airSpeed.x, 0, airSpeed.z);
        }
        // angle of attack
        double angelX = VectorUtil.angleBetween(airSpeed, upDirection) - Math.PI / 2;
        // air drag
        float scaleAir = airDensityScale();
        double liftToDragK = this.liftToDragK * scaleAir;
        double k = ((airDragKMax - airDragKMin) * Math.abs(Math.sin(angelX)) + airDragKMin);
        double al = airSpeed.length();
        double speedSquared = al * al * PhysicsHelper.TICKS_PER_SECOND_SQUARED;
        double f = speedSquared * k;
        airSpeed = airSpeed.normalize().scale(al - PhysicsHelper.accelerationPerTick(f, mass));
        // Sideslip drag prevents the plane from drifting sideways as cheaply as it flies forward.
        Vec3 right = relativeRotDirection(new Vec3(1, 0, 0), false);
        double lateral = airSpeed.dot(right);
        airSpeed = airSpeed.subtract(right.scale(aerodynamics.sideslipBleed((float) lateral)));
        double aRaw = airSpeed.length();
        double degreeX = Math.toDegrees(angelX);
        float[] wings = WingLoss.intact(hullComponents());
        float wingLift = (wings[0] + wings[1]) / 2;
        double fl = lift(f, degreeX, liftToDragK, scaleAir) * wingLift;
        Vec3 force = upDirection.scale(fl);
        if (fl != 0) {
            airSpeed = airSpeed.add(upDirection.scale(PhysicsHelper.accelerationPerTick(fl, mass)));
        }
        // tail/rudder force
        double angelY = VectorUtil.angleBetween(airSpeed, leftDirection) - Math.PI / 2;
        double at = airSpeed.dot(forwardDirection);
        double ft = at * at * PhysicsHelper.TICKS_PER_SECOND_SQUARED * 8 * k * Math.sin(angelY) * directionalStability;
        airSpeed = airSpeed.add(leftDirection.scale(PhysicsHelper.accelerationPerTick(ft, mass)));
        // Drag rudders fly the yaw stability a fin does not give (rad/tick).
        double yawAuthority = Math.toRadians(Math.min(yTurnRate, scaleAir * al * turnRateBySpeed * yTurnRate)) / load();
        double augmented = yawAuthority <= 0 ? 0 : Mth.clamp(
                scaleAir * al * turnRateBySpeed * -(VectorUtil.angleBetween(airSpeed, leftDirection) - Math.PI / 2) / 5
                        * (1 - directionalStability), -yawAuthority, yawAuthority) * (1 - Math.abs(yRotInput));
        double controlDrag = (Math.abs(xRotInput) * xRotInputDragK
                + (Math.abs(yRotInput) + (yawAuthority <= 0 ? 0 : Math.abs(augmented) / yawAuthority)) * yRotInputDragK
                + Math.abs(zRotInput) * zRotInputDragK
                + (landingGear != null ? landingGear.level() * landingGear.getDragK() : 0)
                + (airbrakeUnit != null ? airbrakeUnit.level() * airbrakeUnit.getDragK() : 0)
                + flaps(Flap.DRAG)
        ) * airDragKMin;
        double fc = speedSquared * controlDrag;
        aRaw -= PhysicsHelper.accelerationPerTick(fc, mass);
        airSpeed = airSpeed.normalize().scale(aRaw);
        al = airSpeed.length();
        if (immersion > 0) {
            airSpeed = waterForces(airSpeed, forwardDirection, propulsion);
        }
        Quaternionf q = rotYXZ();
        double ke = scaleAir * al * turnRateBySpeed;
        double keTail = ke + scaleAir * propellerWash / PhysicsHelper.TICKS_PER_SECOND * propulsion * turnRateBySpeed;
        double hover = thrustUnit == null ? 0 : Math.abs(Math.sin(Math.toRadians(thrustUnit.getXRot())));
        double rcs = vtolTurnRate * power * hover;
        if (hover > HOVER_HOLD && !onGround && !(controlUnit.forward || controlUnit.backward)
                && (getDriver() != null || autopilotControl)) {
            // Nozzles down, throttle untouched: trims to hold height (helicopter collective rule).
            float delta = aerodynamics.altitudeHoldDelta((float) (airSpeed.y - physicsEngine.G));
            if (delta != 0) {
                setThrottleLevel(Mth.clamp(getThrottleLevel() + delta * 100f, 0f, 100f));
            }
        }
        // Commanded rates are unladen: cargo inertia divides them.
        double inertia = 1 / load();
        // Weight on the ground resists the surfaces: authority = stall-angle lift / weight (current lift: see stance below).
        double stallLift = lift(f, angleOfAttackMax - flaps(Flap.STALL_SHIFT), liftToDragK, scaleAir) * wingLift;
        float unloaded = onGround || afloat ? Mth.clamp((float) (stallLift / (mass * PhysicsHelper.GRAVITY)), 0, 1) : 1;
        if (zRotInput != 0) {
            // Aileron moment ~ lift share; gear righting moment ~ the rest.
            double d = Math.max(Math.min(zTurnRate, ke * zTurnRate) * Math.max(0, 2 * unloaded - 1), rcs * zTurnRate);
            q.rotateZ((float) Math.toRadians(zRotInput * d * inertia));
        }
        // Past the stall angle (signed, deg); 0 on the ground and hovering on vectored thrust.
        double stallAngle = angleOfAttackMax - flaps(Flap.STALL_SHIFT);
        double stalled = onGround || afloat || rcs != 0 ? 0
                : degreeX > stallAngle ? degreeX - stallAngle : degreeX < angleOfAttackMin ? degreeX - angleOfAttackMin : 0;
        // Dynamic pressure, of that at lift-off speed.
        double pressure = al / liftOffSpeed();
        pressure = Math.min(1, pressure * pressure);
        if (xRotInput != 0) {
            // Stalled elevator: authority falls with the excess.
            double d = Math.max(Math.min(xTurnRate, keTail * xTurnRate) * Math.cos(Math.toRadians(stalled)) * (stance ? 1 : unloaded),
                    rcs * xTurnRate);
            q.rotateX((float) Math.toRadians(xRotInput * d * inertia));
        }
        if (yRotInput != 0) {
            double d0 = Math.min(yTurnRate, keTail * yTurnRate);
            double d1 = yRotInput * d0;
            double d2 = Math.toDegrees(VectorUtil.angleBetween(airSpeed, leftDirection) - Math.PI / 2);
            double d3 = Math.min(1, 2 / Math.abs(d2));
            double r1 = d1 * d3;
            if (thrustUnit != null) {
                r1 += yRotInput * yTurnRate / 2f * power * Math.abs(thrustUnit.worldRot().x - getXRot()) / 90;
            }
            q.rotateY((float) Math.toRadians(r1 * inertia));
        }
        if (Math.abs(yRotInput) < 1) {
            // Fin weathercock, fading as the rudder is held over.
            double d = VectorUtil.angleBetween(airSpeed, leftDirection) - Math.PI / 2;
            q.rotateY((float) (ke * -d / 5 * directionalStability * (1 - Math.abs(yRotInput)) + augmented));
        }
        // Stall spin: nose-down airspeed yaws further into the stall.
        Vec3 downDirection = upDirection.scale(-1);
        if (VectorUtil.angleBetween(airSpeed, downDirection) < Math.PI / 4) {
            double vd = airSpeed.dot(downDirection);
            // A 10-block drop at zero airspeed yawed 28 deg otherwise.
            q.rotateY((float) (Math.PI / 72 * Math.min(1.5, vd) * pressure));
        }
        // The tail pitches a stalled nose into the airflow; fell flat at any sink rate otherwise.
        q.rotateX((float) Math.toRadians(STALL_PITCH * xTurnRate * Math.sin(Math.toRadians(stalled)) * pressure));
        if (wings[0] != wings[1]) {
            double horizontal = Math.sqrt(airSpeed.x * airSpeed.x + airSpeed.z * airSpeed.z);
            q.rotateZ((float) Math.toRadians((wings[0] < wings[1] ? -1 : 1) * WING_LOSS_ROLL * horizontal));
        }
        Vector3f rot = new Vector3f();
        if (!Attitude.decompose(q, getXRot(), getYRot(), getZRot(), false, rot)) {
            rot.set(getXRot(), getYRot(), getZRot());
        }
        if (stance) {
            // yawRotOnly => contacts never pitch / roll the hull: look-up 10 deg sat an A-10 on its tail at 0.07 b/t,
            // landed one parked at -10. Gear stance eases to ground_pitch (pre-rewrite AUTO_LEVEL_EASE), released as lift at
            // the stall angle reaches weight (current lift: ease held AoA down, never flew).
            float keep = GEAR_LEVEL_EASE + (1 - GEAR_LEVEL_EASE) * unloaded;
            float rest = groundSlope.pitch() - groundPitch;
            float bank = groundSlope.roll();
            rot.x = rest + (rot.x - rest) * keep;
            rot.z = bank + (rot.z - bank) * keep;
        } else if (afloat) {
            float keep = GEAR_LEVEL_EASE + (1 - GEAR_LEVEL_EASE) * unloaded;
            float rest = -(float) PlaningHull.trim(waterRide(airSpeed.dot(forwardDirection)));
            rot.x += Mth.clamp((rest - rot.x) * (1 - keep), -WATER_RIGHTING, WATER_RIGHTING);
            rot.z += Mth.clamp(-rot.z * (1 - keep), -WATER_RIGHTING, WATER_RIGHTING);
        }
        setXRot(rot.x);
        setYRot(rot.y);
        setZRot(rot.z);
        setDeltaMovement(airSpeed);
        setPitchInput(xRotInput);
        setYawInput(yRotInput);
        setRollInput(zRotInput);
        return force;
    }

    /** Riding on a float hull. */
    public boolean afloat() {
        return immersion > 0;
    }

    @Override
    public boolean weightCarried() {
        return afloat() && !isDestroyed();
    }

    @Override
    protected boolean restSupported() {
        return super.restSupported() || afloat();
    }

    private double waterRide(double forward) {
        return Mth.clamp(forward / liftOffSpeed(), 0, 1);
    }

    /** Keel depth under bow, stern, both beam ends, centre. */
    private void sampleWater() {
        immersion = 0;
        if (floatHull == null) {
            return;
        }
        // Shared buoyancy levels and damps: no takeoff.
        physicsEngine.density = 0;
        double sum = 0;
        for (int i = 0; i < 5; i++) {
            double along = i == 0 ? 0.5 : i == 1 ? -0.5 : 0;
            double across = i == 2 ? 0.5 : i == 3 ? -0.5 : 0;
            Vec3 keel = relativeRotPos(position().add(across * floatHull.beam, floatHull.waterline - floatHull.draft,
                    along * floatHull.length), false);
            if (waterColumn.sample(level(), keel.x, keel.z, keel.y) && keel.y > waterColumn.bedY - 1) {
                sum += Math.max(0, waterColumn.surfaceY - keel.y);
            }
        }
        immersion = sum / 5 / floatHull.draft;
    }

    private Vec3 waterForces(Vec3 velocity, Vec3 heading, double propulsion) {
        double g = physicsEngine.G;
        Vec3 ahead = new Vec3(heading.x, 0, heading.z).normalize();
        Vec3 abeam = new Vec3(ahead.z, 0, -ahead.x);
        double forward = velocity.dot(ahead);
        double ride = waterRide(forward);
        double support = PlaningHull.support(g, immersion, ride);
        double wet = Math.min(1, immersion);
        if (controlUnit.leftYaw || controlUnit.rightYaw) {
            double rate = WATER_TURN * wet * Math.min(1, Math.abs(forward) / WATER_STEERAGE + propulsion) * (1 - ride);
            turnBy((float) (controlUnit.leftYaw ? -rate : rate));
        }
        return velocity
                .add(0, support - g - velocity.y * PlaningHull.heaveDamping(g, floatHull.draft, immersion, ride), 0)
                .subtract(ahead.scale(PlaningHull.drag(g, support, forward, ride)))
                .subtract(abeam.scale(velocity.dot(abeam) * WATER_KEEL * wet));
    }

    @Override
    public double flameoutY() {
        return AirLimits.hard(ceiling, ceilingHard);
    }

    private float airDensityScale() {
        return Math.max(0.001f, (float) AirLimits.density(position().y, AirLimits.ceiling(ceiling), 0.5));
    }

    /** Blocks/tick at which stall-angle lift == weight (current flaps, wing loss, altitude); gear stance releases at the same point. */
    public double liftOffSpeed() {
        float scaleAir = airDensityScale();
        double stall = angleOfAttackMax - flaps(Flap.STALL_SHIFT);
        float[] wings = WingLoss.intact(hullComponents());
        double wingLift = (wings[0] + wings[1]) / 2;
        double perF = lift(1, stall, liftToDragK * scaleAir, scaleAir) * wingLift;
        if (perF <= 0) {
            return Double.POSITIVE_INFINITY;
        }
        double k = (airDragKMax - airDragKMin) * Math.abs(Math.sin(Math.toRadians(stall))) + airDragKMin;
        return Math.sqrt(physicsEngine.mass * PhysicsHelper.GRAVITY / (perF * k)) / PhysicsHelper.TICKS_PER_SECOND;
    }

    /**
     * Lift force at angle of attack {@code degreeX}: 0 at {@link #ZERO_LIFT_AOA}, linear to the (flap-lowered) stall angle,
     * decaying past either end.
     */
    public double lift(double f, double degreeX, double liftToDragK, float scaleAir) {
        double stall = angleOfAttackMax - flaps(Flap.STALL_SHIFT);
        double edge = Mth.clamp(degreeX, angleOfAttackMin, stall);
        double perDegree = (liftToDragK + 2 * scaleAir * LIFT_REF_AOA / angleOfAttackMax) * (1 + flaps(Flap.LIFT_GAIN))
                / (LIFT_REF_AOA - ZERO_LIFT_AOA);
        return f * perDegree * (edge - ZERO_LIFT_AOA) * Math.exp(-Math.abs(degreeX - edge));
    }

    /**
     * Cambered wing. Fleet trim at top speed AoA 0.3-1.8 (av8b, mv22 < 0) => full-throttle level nose ~ level flight.
     * lift_to_drag_k as AoA-0 lift FORBIDDEN: 2-7x weight at top speed => level nose climbs.
     */
    private static final double ZERO_LIFT_AOA = -3;
    /** Pack `lift_to_drag_k` tuning point: rotation attitude; lift here == old curve => takeoff runs unchanged. */
    private static final double LIFT_REF_AOA = 10;

    private enum Flap { LIFT_GAIN, STALL_SHIFT, DRAG }

    /** Mean over flap parts of deployed level x that part's coefficient. */
    private double flaps(Flap term) {
        if (flapUnits.isEmpty()) {
            return 0;
        }
        double sum = 0;
        for (FlapUnit flap : flapUnits) {
            FlapUnitData data = flap.getData();
            sum += flap.level() * switch (term) {
                case LIFT_GAIN -> data.liftGain();
                case STALL_SHIFT -> data.stallShift();
                case DRAG -> data.dragK();
            };
        }
        return sum / flapUnits.size();
    }

    /** THROTTLE > 1 = afterburner; SPEED over 300 m/s. */
    @Override
    public float audioInput(EngineSound.Input input) {
        return switch (input) {
            case RPM -> getPower() / 100;
            case THROTTLE -> getThrottleLevel() / 100;
            case SPEED -> (float) (getDeltaMovement().length() * 20 / 300);
            default -> super.audioInput(input);
        };
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    protected void tickSound() {
        super.tickSound();
        if (landing == null) {
            landing = new HullLoop(VehicleSounds.LANDING, AudioCategory.VEHICLES, 0.02F);
            smoke = new HullLoop(VehicleSounds.SMOKE_LOOP, AudioCategory.VEHICLES, 0.02F);
        }
        landing.tick(this, Vec3.ZERO, groundedOrOnDeck() && getDeltaMovement().length() > 0.05, 1);
        smoke.tick(this, Vec3.ZERO, isAerobaticSmokeOn(), 1);
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    protected void tickParticle() {
        super.tickParticle();
        Vec3 airSpeed = getDeltaMovement();
        if (airSpeed.length() > 1) {
            Vector3f[] axes = mainCubeOBB.obb().getAxes();
            double angleX = VectorUtil.angleBetween(airSpeed, new Vec3(axes[1])) - Math.PI / 2;
            double degreesX = Math.toDegrees(angleX);
            if (degreesX < angleOfAttackMin * 3f || degreesX > angleOfAttackMax * 0.9f) {
                ParticleUtil.spawnWingVortices(level(), vortexOffsets, position(), pos -> relativeRotPos(pos, false));
            }
        }
        if (hasPower()) {
            float engineSpeed = getPower();
            float throttlelevel = getThrottleLevel();
            if ((engineSpeed > 0 && engineParticleTick > Mth.clamp(10 - throttlelevel / 10, 3, 10))) {
                ParticleUtil.spawnEngineSmoke(level(), energyInfo.engineParticleOffsets, position(), new Vec3(xo, yo, zo),
                        pos -> relativeRotPos(pos, false), getLookAngle().normalize().scale(-0.3),
                        1, 20, 0.3f, 0.4f);
                engineParticleTick = 0;
            } else {
                engineParticleTick += 1;
            }
        }
        if (level().isClientSide() && isAerobaticSmokeOn() && aerobaticSmokeOffsets != null) {
            ParticleUtil.spawnAerobaticSmoke(level(), random, aerobaticSmokeOffsets,
                    position(), new Vec3(xo, yo, zo), getDeltaMovement(),
                    pos -> relativeRotPos(pos, false),
                    getAerobaticSmokeR() / 255f,
                    getAerobaticSmokeG() / 255f,
                    getAerobaticSmokeB() / 255f);
        }
    }

    /** Engine on => rotor/prop thrust and attitude control are live input. */
    @Override
    protected boolean controlsNeutral() {
        return super.controlsNeutral() && !isEngineOn();
    }

    @Override
    protected boolean predictable() {
        return true;
    }

    @Override
    public void predictStep() {
        super.predictStep();
        if (thrustUnit != null) {
            thrustUnit.predictRot();
        }
    }

    @Override
    protected void writePrediction(FriendlyByteBuf buf) {
        super.writePrediction(buf);
        buf.writeFloat(getThrottleLevel());
        buf.writeFloat(getPitchInput());
        buf.writeFloat(getYawInput());
        buf.writeFloat(getRollInput());
        aerodynamics.writePrediction(buf);
        if (thrustUnit != null) {
            thrustUnit.writePrediction(buf);
        }
    }

    @Override
    public void crossed(Turn turn) {
        autopilotAimY += turn.yaw();
        entityData.set(AUTOPILOT_YAW, getAutopilotYaw() + turn.yaw());
        super.crossed(turn);
    }

    @Override
    protected void readPrediction(FriendlyByteBuf buf) {
        super.readPrediction(buf);
        setThrottleLevel(buf.readFloat());
        setPitchInput(buf.readFloat());
        setYawInput(buf.readFloat());
        setRollInput(buf.readFloat());
        aerodynamics.readPrediction(buf);
        if (thrustUnit != null) {
            thrustUnit.readPrediction(buf);
        }
    }

    public float getThrottleLevel() {
        return this.entityData.get(THROTTLE_LEVEL);
    }

    public void setThrottleLevel(float value) {
        throttleLevel = value;
        this.entityData.set(THROTTLE_LEVEL, value);
    }

    public float getPitchInput() {
        return this.entityData.get(PITCH_INPUT);
    }

    public void setPitchInput(float value) {
        pitchInput = value;
        this.entityData.set(PITCH_INPUT, value);
    }

    public float getYawInput() {
        return this.entityData.get(YAW_INPUT);
    }

    public void setYawInput(float value) {
        yawInput = value;
        this.entityData.set(YAW_INPUT, value);
    }

    public float getRollInput() {
        return this.entityData.get(ROLL_INPUT);
    }

    public void setRollInput(float value) {
        rollInput = value;
        this.entityData.set(ROLL_INPUT, value);
    }

    public boolean isLandingGearUp() {
        return landingGear != null && landingGear.isOn();
    }

    private static final float GEAR_LEVEL_EASE = 0.7f;
    /** Deg/tick, at most, toward the floating trim. TODO estimate. */
    private static final float WATER_RIGHTING = 2;
    /** Water rudder + asymmetric thrust, deg/tick. TODO estimate. */
    private static final double WATER_TURN = 1.2;
    /** b/t at full water rudder authority. */
    private static final double WATER_STEERAGE = 0.15;
    /** Share of sideways speed lost per tick. TODO estimate. */
    private static final double WATER_KEEL = 0.2;
    /** Deg/tick per b/t horizontal airspeed with one wing gone (Flan's EntityPlane). */
    private static final float WING_LOSS_ROLL = 7;

    @Override
    public boolean rollsOnGear() {
        return !isLandingGearUp();
    }

    /** Consecutive solved steps on the ground. */
    private int groundRun;

    /**
     * Rolling on gear for {@code GROUND_RUN_SETTLED}+ steps => contacts are pitch/rotation scrape, not a crash:
     * 0.5*mass*dv^2*impact_multiplier one-shots a laden hull at dv > 5 m/s. Landing (airborne => grounded) still hurts.
     * TODO: ground wall hits are also exempt; needs contact normal.
     */
    @Override
    protected boolean impactsHurt() {
        groundRun = onGround() ? groundRun + 1 : 0;
        return !(rollsOnGear() && groundRun > GROUND_RUN_SETTLED);
    }

    private static final int GROUND_RUN_SETTLED = 10;

    /** Blocks under the lowest gear foot within which the airframe stands. */
    private static final double FOOT_REST = 0.3;
    /** b/t horizontal: rolling, not parked. */
    private static final double TAXI = 0.1;
    private boolean propped;

    private static final GroundSlope LEVEL = new GroundSlope(0, 0, 0, true);
    private GroundSlope groundSlope = LEVEL;

    /** Every gear foot over ground, the lowest within {@link #FOOT_REST} of it, none severed; or riding a deck. */
    private boolean standsOnGear() {
        groundSlope = LEVEL;
        if (deckCarrierId() >= 0 || harnessCarrierId() >= 0) {
            return true;
        }
        for (PartUnit<?> unit : getPartUnits()) {
            if (unit instanceof LandingGearUnit gear && !gear.isDetached() && ComponentDamage.severed(gear)) {
                return false;
            }
        }
        GroundSlope slope = GroundSlope.under(this);
        if (!slope.footed() || !(slope.gap() < FOOT_REST)) {
            return false;
        }
        groundSlope = slope;
        return true;
    }

    /** Aerodynamic damping of contact spin on a flying airframe. TODO estimate; scale with airspeed. */
    private static final float LIVE_SPIN_RETENTION = 0.85f;
    /** Speculative contact margin, blocks. */
    private static final float CONTACT_REACH = 0.75f;

    /** Wreck nose-to-airflow spin gain, rad/t^2 per (b/t)^2 at 90 deg off. TODO estimate. */
    private static final float WEATHERVANE = 0.004f;
    /** Stalled nose-drop rate at 90 deg past the stall angle and lift-off dynamic pressure, of {@code xTurnRate}. TODO estimate. */
    private static final float STALL_PITCH = 1f;
    /** sin(nozzle pitch) past which hands-off throttle holds height. TODO estimate. */
    private static final double HOVER_HOLD = 0.7;
    /** sin(0.25 deg): aim error under which mouse-aim leaves the rudder centred. */
    private static final double AIM_YAW_DEAD = 0.0044;
    /** Tail damps the weathervane swing. TODO estimate. */
    private static final float WRECK_SPIN_RETENTION = 0.97f;

    @Override
    public float airSpinRetention() {
        return isDestroyed() ? WRECK_SPIN_RETENTION : LIVE_SPIN_RETENTION;
    }

    /** Any wing gone, or every engine, or every propeller. */
    @Override
    public boolean isDisabled() {
        ComponentLoss loss = ComponentLoss.of(this);
        return loss.anyBroken(ComponentKind.WING) || loss.allBroken(ComponentKind.ENGINE)
                || loss.allBroken(ComponentKind.PROPELLER);
    }

    @Override
    public boolean bodyDrag() {
        return isDestroyed();
    }

    /** Airborne wreck: tail turns the nose into the airflow (fell level, pitch 0, the whole way down otherwise). */
    private void weathervane() {
        Vec3 velocity = getDeltaMovement();
        if (onGround() || velocity.lengthSqr() < 1.0e-4) {
            return;
        }
        Vector3f forward = getMainCubeOBB().obb().getAxes()[2];
        Vector3f flow = new Vector3f((float) velocity.x, (float) velocity.y, (float) velocity.z);
        physicsEngine.angularVelocity.add(new Vector3f(forward).cross(flow.normalize(new Vector3f())).mul(WEATHERVANE * flow.lengthSquared()));
    }

    /** Wing struck harder than its pool takes as impact damage: it shears, the hull keeps the shearing impulse. */
    @Override
    protected float impactYield(Vec3 at, Vector3f lost) {
        HullComponents pools = hullComponents();
        // Contact = mid-gap at the step's start pose; the step closed the gap => gap = travel left along the normal.
        BodyState step = bodyState();
        Vector3f into = new Vector3f(lost).normalize();
        Vec3 after = getDeltaMovement();
        float gap = (float) Math.max(0, after.x * into.x + after.y * into.y + after.z * into.z);
        Vector3f struck = new Vector3f((float) (at.x - step.pivotX), (float) (at.y - step.pivotY), (float) (at.z - step.pivotZ))
                .sub(into.mul(gap / 2));
        rotYXZShared().transform(step.entityRotation.transformInverse(struck));
        Vec3 hull = position().add(centerOffset).add(struck.x, struck.y, struck.z);
        int pool = wingLoss.poolAt(this, hull, CONTACT_REACH);
        float perSpeedSquared = 0.5f * physicsEngine.mass / PhysicsHelper.KILOGRAMS_PER_TONNE * defenseStats.impactMultiplier;
        if (pool < 0 || !(perSpeedSquared > 0)) {
            return 1;
        }
        double shear = Math.sqrt(pools.maxHealth(pool) / perSpeedSquared) / PhysicsHelper.TICKS_PER_SECOND;
        if (lost.length() <= shear) {
            return 1;
        }
        pools.setHealth(pool, 0);
        return (float) (shear / lost.length());
    }

    @Override
    protected boolean pieceShed(VehicleCubeOBB cube) {
        return wingLoss.sheds(this, cube);
    }

    public boolean isAirbrakeOn() {
        return airbrakeUnit != null && airbrakeUnit.isOn();
    }

    public boolean isAerobaticSmokeOn() {
        return this.entityData.get(AEROBATIC_SMOKE_ON);
    }

    public void setAerobaticSmokeOn(boolean value) {
        this.entityData.set(AEROBATIC_SMOKE_ON, value);
    }

    public int getAerobaticSmokeR() {
        return this.entityData.get(AEROBATIC_SMOKE_R);
    }

    public void setAerobaticSmokeR(int value) {
        this.entityData.set(AEROBATIC_SMOKE_R, value);
    }

    public int getAerobaticSmokeG() {
        return this.entityData.get(AEROBATIC_SMOKE_G);
    }

    public void setAerobaticSmokeG(int value) {
        this.entityData.set(AEROBATIC_SMOKE_G, value);
    }

    public int getAerobaticSmokeB() {
        return this.entityData.get(AEROBATIC_SMOKE_B);
    }

    public void setAerobaticSmokeB(int value) {
        this.entityData.set(AEROBATIC_SMOKE_B, value);
    }

    @Override
    public Mobility mobility() {
        return Mobility.FIXED_WING;
    }
}

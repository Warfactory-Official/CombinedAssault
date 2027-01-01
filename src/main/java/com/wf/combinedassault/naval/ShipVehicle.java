package com.wf.combinedassault.naval;

import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.ComponentLoss;
import com.wf.combinedassault.ballistics.component.HullComponents;
import com.wf.combinedassault.ballistics.component.NodeSystems;
import com.wf.combinedassault.ballistics.component.VehicleMobility;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.naval.client.ShipVehicleContext;
import com.wf.combinedassault.naval.client.ShipVehicleDisplay;
import com.wf.combinedassault.naval.trial.TrialProfile;
import com.wf.combinedassault.pack.IAnimationEntity;
import com.wf.combinedassault.pack.IAnimationInstance;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplay;
import com.wf.combinedassault.vehicle.VehicleConfig;
import com.wf.combinedassault.vehicle.audio.VehicleSounds;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.remote.Mobility;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.combinedassault.weapon.ordnance.DepthCharges;
import com.wf.wflib.audio.api.AudioCategory;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * A surface ship or a submarine: a hull held up by the water rather than by contacts.
 *
 * <p>Motion: {@link ShipHydrodynamics}, fed by {@link SeaProbe}; afloat => no step gravity. Seabed, banks: ordinary
 * contacts, full inertia. Pitch/roll: afloat => model attitude as spin into the step (contacts resist; water kills
 * contact pitch/roll spin each tick); dry => contacts + gravity only.
 */
public class ShipVehicle extends AbstractVehicle
        implements IAnimationEntity<ShipVehicle, ShipVehicleContext> {

    public static final EntityDataAccessor<Float> THROTTLE = SynchedEntityData.defineId(ShipVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> RUDDER = SynchedEntityData.defineId(ShipVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> SURGE = SynchedEntityData.defineId(ShipVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> KEEL_CLEARANCE = SynchedEntityData.defineId(ShipVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> DEPTH = SynchedEntityData.defineId(ShipVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> DEPTH_SETTING = SynchedEntityData.defineId(ShipVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Boolean> AFLOAT = SynchedEntityData.defineId(ShipVehicle.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Boolean> SHALLOW = SynchedEntityData.defineId(ShipVehicle.class, EntityDataSerializers.BOOLEAN);
    public static final EntityDataAccessor<Boolean> AGROUND = SynchedEntityData.defineId(ShipVehicle.class, EntityDataSerializers.BOOLEAN);

    /** Ticks between crush-depth hits. */
    private static final int CRUSH_INTERVAL = 20;
    /** Share of max health a crush hit takes, per interval. */
    private static final float CRUSH_DAMAGE = 0.02f;
    /** Crush damage at {@code implode_depth} as a multiple of the rate at {@code crush_depth}, minus one. */
    private static final float IMPLODE_RAMP = 9.0f;
    /** Of {@code crush_depth}. */
    private static final double GROANS_FROM = 0.8;
    private int nextGroan;
    /** Smoothing of the tick-cost readout. */
    private static final double COST_SMOOTHING = 0.05;
    private static final double STUCK_SMOOTHING = 0.2;
    private static final double STUCK_MIN_SPEED = 0.02;
    private static final double STUCK_FRACTION = 0.25;
    /** Ticks a block reading persists after the last tick that showed it. */
    private static final int BLOCKED_HOLD = 10;
    /** Blocks ground contact may lift the hull off its floating line before thrust that way stops. */
    private static final double RIDE_LIFT = 0.1;

    private ShipHydrodynamics.Params params = new ShipHydrodynamics.Params();
    private List<Propeller> propellers = List.of();
    private final ShipHydrodynamics model = new ShipHydrodynamics();
    private final SeaProbe probe = new SeaProbe();
    private final ShipHydrodynamics.Controls controls = new ShipHydrodynamics.Controls();
    private final ShipHydrodynamics.Pose pose = new ShipHydrodynamics.Pose();
    private ShipHydrodynamics.Environment environment = new ShipHydrodynamics.Environment();
    private IAnimationInstance<ShipVehicleContext> animationInstance;
    /** Server tick cost, exponentially smoothed, for the naval status readout. */
    private double tickCostNanos;
    /** The last tick's cost unsmoothed, which is what a trial samples: a spike is the point of it. */
    private long lastTickNanos;
    private int groundedTicks;
    /** Smoothed horizontal speed the hull asked for and the speed it actually made, for stuck detection. */
    private double intendedSpeed;
    private double realisedSpeed;
    private double lastX = Double.NaN, lastZ;
    private int blockedTicks;
    /** Whether the world refused this tick's motion, which is half of what "aground" means. */
    private boolean blocked;
    /** Throttle sign when blocking last began. */
    private double pinnedThrottle;
    /** Lowest height over the floating line since ground contact began; NaN = no contact. */
    private double rideBase = Double.NaN;
    private int rideTicks;
    /** Throttle sign that lifted the hull; 0 = not riding up. */
    private double rideThrottle;

    public ShipVehicle(EntityType<? extends AbstractVehicle> type, Level level) {
        super(type, level);
    }


    public void setParams(ShipHydrodynamics.Params params) {
        this.params = params;
    }

    public void setPropellers(List<Propeller> propellers) {
        this.propellers = propellers;
    }

    public List<Propeller> propellers() {
        return propellers;
    }

    public ShipHydrodynamics.Params params() {
        return params;
    }

    public ShipHydrodynamics model() {
        return model;
    }

    public ShipHydrodynamics.Environment environment() {
        return environment;
    }

    public double tickCostNanos() {
        return tickCostNanos;
    }

    public long lastTickNanos() {
        return lastTickNanos;
    }

    /** The world is refusing the hull's motion: a contact, a bank, or nothing it can push against. */
    public boolean blocked() {
        return blocked;
    }

    public boolean isSubmarine() {
        return params.submarine;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(THROTTLE, 0f);
        builder.define(RUDDER, 0f);
        builder.define(SURGE, 0f);
        builder.define(KEEL_CLEARANCE, Float.NaN);
        builder.define(DEPTH, 0f);
        builder.define(DEPTH_SETTING, 0f);
        builder.define(AFLOAT, false);
        builder.define(SHALLOW, false);
        builder.define(AGROUND, false);
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putDouble("Throttle", model.throttle);
        compound.putDouble("Rudder", model.rudder);
        compound.putDouble("DepthSetting", model.depthSetting);
        compound.putDouble("Lift", model.lift);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        model.throttle = Nbt.getDouble(compound, "Throttle");
        model.rudder = Nbt.getDouble(compound, "Rudder");
        model.depthSetting = Nbt.getDouble(compound, "DepthSetting");
        model.lift = Nbt.getDouble(compound, "Lift");
    }

    @Override
    public void tick() {
        boolean server = !level().isClientSide();
        long start = server ? System.nanoTime() : 0;
        super.tick();
        if (server) {
            airEnclosedSeats();
            groan();
            if (params.submarine && !isDestroyed() && level() instanceof ServerLevel water) {
                DepthCharges.sweep(water, this);
            }
            lastTickNanos = System.nanoTime() - start;
            tickCostNanos += (lastTickNanos - tickCostNanos) * COST_SMOOTHING;
        }
    }

    /** Heard before {@code crush_depth} costs any health, more often towards {@code implode_depth}. */
    private void groan() {
        double from = params.crushDepth * GROANS_FROM;
        if (!params.submarine || !VehicleConfig.server().depthCaps() || isDestroyed() || depth() <= from || tickCount < nextGroan) {
            return;
        }
        float strain = (float) Math.clamp((depth() - from) / (params.implodeDepth - from), 0, 1);
        VehicleSounds.at(this, getBoundingBox().getCenter(), VehicleSounds.groan(strain), AudioCategory.VEHICLES);
        nextGroan = tickCount + (int) (Mth.lerp(strain, 320, 60) * (0.7f + 0.6f * random.nextFloat()));
    }

    /**
     * A seat inside the pressure hull sits under the waterline even surfaced. Here and not in {@link #tickMove}: a resting
     * hull runs that only on its heartbeat.
     */
    private void airEnclosedSeats() {
        for (Entity passenger : getPassengers()) {
            if (passenger instanceof LivingEntity rider) {
                PartUnit<?> seat = getOwnOperatorUnit(rider);
                if (seat != null && seat.getData().isEnclosed()) {
                    rider.setAirSupply(rider.getMaxAirSupply());
                }
            }
        }
    }

    @Override
    public void shoot(int partUnitIndex, int weaponIndex, List<AimContext> aimContexts, @Nullable LivingEntity operator) {
        if (partUnits.get(partUnitIndex) instanceof WeaponUnit weaponUnit) {
            weaponUnit.shoot(weaponIndex, aimContexts, operator);
        }
    }

    @Override
    public IAnimationInstance<ShipVehicleContext> getAnimationInstance() {
        return animationInstance;
    }

    @Override
    public void initDisplayData(VehicleDisplay<?, ?> display) {
        super.initDisplayData(display);
        if (display instanceof ShipVehicleDisplay shipDisplay) {
            this.animationInstance = shipDisplay.createAnimationInstance(this);
        }
    }

    /** A ship climbs nothing: a rising seabed is a grounding, not a step. */
    @Override
    public float maxUpStep() {
        return 0.0F;
    }

    @Override
    protected Vec3 tickMove() {
        if (getDriver() == null) {
            controlUnit.reset();
        }
        VehicleCubeOBB hull = getMainCubeOBB();
        if (hull == null) {
            return Vec3.ZERO;
        }
        double halfBeam = hull.obb().extents().x;
        double halfLength = hull.obb().extents().z;
        double waterlineY = getY() + params.waterline;
        double keelY = waterlineY - params.draft;
        long probeAt = TrialProfile.start();
        environment = params.airCushion > 0
                ? probe.cushion(level(), getX(), getZ(), getYRot(), getXRot(), getZRot(), halfLength, halfBeam, waterlineY, params.airCushion)
                : probe.probe(level(), getX(), getZ(), getYRot(), halfLength, halfBeam, waterlineY, keelY);
        TrialProfile.stop(TrialProfile.Stage.SEA, probeAt);

        Vec3 asked = deltaMovementO == null ? Vec3.ZERO : deltaMovementO;
        double askedSpeed = Math.sqrt(asked.x * asked.x + asked.z * asked.z);
        double made = Double.isNaN(lastX) ? askedSpeed
                : Math.sqrt((getX() - lastX) * (getX() - lastX) + (getZ() - lastZ) * (getZ() - lastZ));
        lastX = getX();
        lastZ = getZ();
        intendedSpeed += (askedSpeed - intendedSpeed) * STUCK_SMOOTHING;
        realisedSpeed += (made - realisedSpeed) * STUCK_SMOOTHING;
        boolean stuck = (intendedSpeed > STUCK_MIN_SPEED && realisedSpeed < STUCK_FRACTION * intendedSpeed)
                // Supported: heave presses the bow into a shelf edge => jam every tick, any throttle.
                || physicsEngine.blockedByContacts && !onGround();
        // Blocked hull stops pushing; hold the reading while throttle stays set and speed stays near zero.
        // Reversal releases; held => astern surge 0, grounded bow never backs off.
        boolean stillPinned = blockedTicks > 0 && Math.abs(model.throttle) > 0.05
                && Math.signum(model.throttle) == pinnedThrottle && realisedSpeed < STUCK_MIN_SPEED * 0.25;
        if (stuck && (blockedTicks == 0 || pinnedThrottle == 0)) {
            pinnedThrottle = Math.signum(model.throttle);
        }
        blockedTicks = stuck || stillPinned ? BLOCKED_HOLD : Math.max(0, blockedTicks - 1);
        blocked = blockedTicks > 0;

        VehicleMobility mobility = VehicleMobility.of(this);
        controls.riding = ridingUp(waterlineY);
        controls.blocked = blocked || controls.riding;
        controls.ahead = controlUnit.forward;
        controls.astern = controlUnit.backward;
        controls.port = controlUnit.left;
        controls.starboard = controlUnit.right;
        controls.dive = controlUnit.down;
        controls.rise = controlUnit.up;
        controls.power = hasPower() ? getPower() / 100.0 * strain() : 0.0;
        controls.depthCaps = VehicleConfig.server().depthCaps();
        tickCompartments();
        controls.speedScale = mobility.speedScale();
        controls.turnScale = mobility.turnScale();
        if (!hasPower()) {
            model.throttle = ShipHydrodynamics.approach(model.throttle, 0, params.throttleRate / 20.0);
        }

        Vec3 velocity = getDeltaMovement();
        pose.y = getY();
        pose.yaw = getYRot();
        pose.pitch = getXRot();
        pose.roll = getZRot();
        pose.vx = velocity.x;
        pose.vy = velocity.y;
        pose.vz = velocity.z;
        double maxYaw = Math.toDegrees(physicsEngine.effectiveMaxRotV());
        long stepAt = TrialProfile.start();
        model.step(params, pose, controls, environment, physicsEngine.mass, curbWeight, halfLength * 2,
                maxYaw, degrees -> turnBy((float) degrees));
        TrialProfile.stop(TrialProfile.Stage.SEA, stepAt);
        setDeltaMovement(pose.vx, pose.vy, pose.vz);
        if (environment.afloat) {
            steerAttitude(pose.pitch, pose.roll);
        }

        boolean grounded = environment.afloat
                && (blocked || model.turnBlocked
                    || (!Double.isNaN(environment.keelClearance) && environment.keelClearance <= 0));
        groundedTicks = grounded ? Math.min(groundedTicks + 1, 40) : Math.max(groundedTicks - 1, 0);

        entityData.set(THROTTLE, (float) model.throttle);
        entityData.set(RUDDER, (float) model.rudder);
        entityData.set(SURGE, blocked ? 0f : (float) model.surge);
        entityData.set(KEEL_CLEARANCE, (float) environment.keelClearance);
        entityData.set(DEPTH, (float) model.depth);
        entityData.set(DEPTH_SETTING, (float) model.depthSetting);
        entityData.set(AFLOAT, environment.afloat);
        entityData.set(SHALLOW, model.shallow);
        entityData.set(AGROUND, groundedTicks >= 20);

        if (params.submarine) {
            tickSubmarine();
        }
        return Vec3.ZERO;
    }

    /** Ground under the bow reads as support, not as a block => thrust would walk the hull up any low bank. */
    private boolean ridingUp(double waterlineY) {
        rideTicks = onGround() ? BLOCKED_HOLD : Math.max(0, rideTicks - 1);
        if (rideTicks == 0 || !environment.afloat || params.airCushion > 0) {
            rideBase = Double.NaN;
            rideThrottle = 0;
            return false;
        }
        double line = waterlineY - environment.surfaceY;
        rideBase = Double.isNaN(rideBase) ? line : Math.min(rideBase, line);
        double sign = Math.abs(model.throttle) > 0.05 ? Math.signum(model.throttle) : 0;
        if (line <= RIDE_LIFT || line - rideBase <= RIDE_LIFT) {
            rideThrottle = 0;
        } else if (rideThrottle == 0) {
            rideThrottle = sign;
        }
        return rideThrottle != 0 && sign == rideThrottle;
    }

    /**
     * Kinematic set FORBIDDEN: levelling into the bed => push-out lifted the hull, and a grounded hull never took
     * the bed's tilt. Contact yaw spin kept.
     */
    private void steerAttitude(float pitch, float roll) {
        Quaternionf now = attitude(getYRot(), getXRot(), getZRot());
        Quaternionf delta = attitude(getYRot(), pitch, roll).mul(now.conjugate());
        if (delta.w < 0) {
            delta.set(-delta.x, -delta.y, -delta.z, -delta.w);
        }
        float sin = (float) Math.sqrt(delta.x * delta.x + delta.y * delta.y + delta.z * delta.z);
        float scale = sin < 1.0e-7f ? 2 : 2 * (float) Math.atan2(sin, delta.w) / sin;
        Vector3f spin = physicsEngine.angularVelocity;
        spin.set(delta.x * scale, spin.y + delta.y * scale, delta.z * scale);
    }

    private static Quaternionf attitude(float yaw, float pitch, float roll) {
        return new Quaternionf().rotateY((float) Math.toRadians(-yaw)).rotateX((float) Math.toRadians(pitch))
                .rotateZ((float) Math.toRadians(roll));
    }

    @Override
    protected boolean predictable() {
        return true;
    }

    @Override
    protected void writePrediction(FriendlyByteBuf buf) {
        super.writePrediction(buf);
        buf.writeDouble(model.throttle);
        buf.writeDouble(model.rudder);
        buf.writeBoolean(model.rudderHeld);
        buf.writeDouble(model.yawRate);
        buf.writeDouble(model.lift);
        buf.writeDouble(model.depthSetting);
        buf.writeDouble(model.surge);
        buf.writeDouble(model.sway);
        buf.writeDouble(model.depth);
        buf.writeBoolean(model.shallow);
        buf.writeBoolean(model.submerged);
        buf.writeBoolean(model.turnBlocked);
        buf.writeDouble(model.writtenVx());
        buf.writeDouble(model.writtenVz());
        buf.writeDouble(intendedSpeed);
        buf.writeDouble(realisedSpeed);
        buf.writeDouble(lastX);
        buf.writeDouble(lastZ);
        buf.writeInt(blockedTicks);
        buf.writeBoolean(blocked);
        buf.writeDouble(pinnedThrottle);
        buf.writeDouble(rideBase);
        buf.writeInt(rideTicks);
        buf.writeDouble(rideThrottle);
        buf.writeInt(groundedTicks);
    }

    @Override
    protected void turnState(Turn turn) {
        super.turnState(turn);
        model.crossed(turn);
        if (!Double.isNaN(lastX)) {
            double x = lastX;
            lastX = turn.x(x, lastZ);
            lastZ = turn.z(x, lastZ);
        }
    }

    @Override
    protected void readPrediction(FriendlyByteBuf buf) {
        super.readPrediction(buf);
        model.throttle = buf.readDouble();
        model.rudder = buf.readDouble();
        model.rudderHeld = buf.readBoolean();
        model.yawRate = buf.readDouble();
        model.lift = buf.readDouble();
        model.depthSetting = buf.readDouble();
        model.surge = buf.readDouble();
        model.sway = buf.readDouble();
        model.depth = buf.readDouble();
        model.shallow = buf.readBoolean();
        model.submerged = buf.readBoolean();
        model.turnBlocked = buf.readBoolean();
        model.setWritten(buf.readDouble(), buf.readDouble());
        intendedSpeed = buf.readDouble();
        realisedSpeed = buf.readDouble();
        lastX = buf.readDouble();
        lastZ = buf.readDouble();
        blockedTicks = buf.readInt();
        blocked = buf.readBoolean();
        pinnedThrottle = buf.readDouble();
        rideBase = buf.readDouble();
        rideTicks = buf.readInt();
        rideThrottle = buf.readDouble();
        groundedTicks = buf.readInt();
        entityData.set(THROTTLE, (float) model.throttle);
        entityData.set(RUDDER, (float) model.rudder);
        entityData.set(SURGE, blocked ? 0f : (float) model.surge);
        entityData.set(DEPTH, (float) model.depth);
        entityData.set(DEPTH_SETTING, (float) model.depthSetting);
        entityData.set(SHALLOW, model.shallow);
        entityData.set(AGROUND, groundedTicks >= 20);
    }

    /** Throttle and rudder persist after the keys lift; a held order is live input. Flooding never sleeps: the sink timer runs in tickMove. */
    @Override
    protected boolean controlsNeutral() {
        return super.controlsNeutral() && model.throttle == 0 && model.rudder == 0 && controls.flood <= 0
                && Math.abs(model.yawRate) < YAW_REST
                && (params.airCushion <= 0 || model.lift == (hasPower() ? 1 : 0))
                && (!params.submarine || Math.abs(model.depth - model.depthSetting) < DEPTH_REST);
    }

    private static final double YAW_REST = 1.0e-5;
    private static final double DEPTH_REST = 0.05;

    @Override
    protected boolean restSupported() {
        return super.restSupported() || environment.afloat;
    }

    /** Every engine or every propeller gone, or flooded past the sink level. */
    @Override
    public boolean isDisabled() {
        ComponentLoss loss = ComponentLoss.of(this);
        return loss.allBroken(ComponentKind.ENGINE) || loss.allBroken(ComponentKind.PROPELLER)
                || controls.flood >= params.sinkAt;
    }

    /** Afloat: heave is the model's. */
    @Override
    public boolean weightCarried() {
        return environment.afloat;
    }

    private void tickCompartments() {
        HullComponents pools = hullComponents();
        double flooded = 0, side = 0, ballast = 0;
        int compartments = 0, tanks = 0;
        for (int i = 0, n = pools.size(); i < n; i++) {
            ComponentKind kind = pools.kind(i);
            if (kind == ComponentKind.COMPARTMENT) {
                double lost = 1.0 - pools.effectiveness(i);
                flooded += lost;
                side += lost * switch (NodeSystems.side(pools.id(i))) {
                    case LEFT -> -1.0;
                    case RIGHT -> 1.0;
                    default -> 0.0;
                };
                compartments++;
            } else if (kind == ComponentKind.BALLAST) {
                ballast += pools.effectiveness(i);
                tanks++;
            }
        }
        controls.flood = compartments == 0 ? 0 : flooded / compartments;
        controls.list = flooded <= 0 ? 0 : side / flooded;
        controls.ballast = tanks == 0 ? 1.0 : ballast / tanks;
        if (model.sunk(params, controls) && !level().isClientSide()) {
            interceptKill();
        }
    }

    private void tickSubmarine() {
        if (model.submerged) {
            for (Entity passenger : getPassengers()) {
                if (passenger instanceof LivingEntity living) {
                    living.setAirSupply(living.getMaxAirSupply());
                }
            }
        }
        if (!controls.depthCaps) {
            return;
        }
        if (model.imploded(params)) {
            interceptKill();
            return;
        }
        if (model.crushed(params) && tickCount % CRUSH_INTERVAL == 0) {
            float damage = Math.max(getMaxHealth() * CRUSH_DAMAGE * (1.0f + IMPLODE_RAMP * (float) model.crushFraction(params)), 1.0f);
            float health = getHealth() - damage;
            if (health <= 0) {
                interceptKill();
            } else {
                setHealth(health);
            }
        }
    }

    @Override
    protected void tickEngineSpeed() {
        float target = hasPower() ? 60 + 40 * (float) Math.abs(model.throttle) : 0;
        float engineSpeed = getEngineSpeed();
        setEngineSpeed(engineSpeed < target ? Math.min(target, engineSpeed + 1) : Math.max(target, engineSpeed - 1));
    }

    /**
     * Vanilla scans every block in the bounding box for fluid twice a tick. At carrier scale that is
     * millions of reads; the probe already knows where the water is.
     */
    @Override
    protected boolean updateInWaterStateAndDoFluidPushing() {
        this.fluidHeight.clear();
        this.forgeFluidTypeHeight.clear();
        boolean wet = entityData.get(AFLOAT) && params.airCushion <= 0;
        if (wet) {
            double surface = level().isClientSide() || Double.isNaN(environment.surfaceY)
                    ? getY() + params.waterline : environment.surfaceY;
            double height = Math.max(0.0, surface - getBoundingBox().minY);
            this.fluidHeight.put(FluidTags.WATER, height);
            setFluidTypeHeight(NeoForgeMod.WATER_TYPE.value(), height);
        }
        this.wasTouchingWater = wet;
        return wet;
    }

    /** Also a bounding-box scan; a hull is never in a portal, a cobweb or a fire. */
    @Override
    protected void checkInsideBlocks() {
    }

    public float throttle() {
        return entityData.get(THROTTLE);
    }

    public float rudder() {
        return entityData.get(RUDDER);
    }

    public float surge() {
        return entityData.get(SURGE);
    }

    public float keelClearance() {
        return entityData.get(KEEL_CLEARANCE);
    }

    public float depth() {
        return entityData.get(DEPTH);
    }

    @Override
    public boolean implodes() {
        return params.submarine && VehicleConfig.server().depthCaps() && depth() > params.crushDepth;
    }

    @Override
    protected boolean shredsWhenDestroyed() {
        return implodes();
    }

    public float depthSetting() {
        return entityData.get(DEPTH_SETTING);
    }

    public boolean afloat() {
        return entityData.get(AFLOAT);
    }

    public boolean shallow() {
        return entityData.get(SHALLOW);
    }

    public boolean aground() {
        return entityData.get(AGROUND);
    }

    @Override
    public Mobility mobility() {
        return Mobility.SURFACE;
    }

    /** Sets the telegraph and rudder directly; for commands and tests. */
    public void setHelm(double throttle, double rudder) {
        model.throttle = Mth.clamp(throttle, -1, 1);
        model.rudder = Mth.clamp(rudder, -1, 1);
        model.rudderHeld = model.rudder != 0;
    }

    public void setDepthSetting(double depth) {
        model.depthSetting = Math.max(0, depth);
    }

}

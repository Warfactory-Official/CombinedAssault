package com.wf.combinedassault.vehicle.entity;

import com.wf.combinedassault.ballistics.component.VehicleMobility;
import com.wf.combinedassault.dynamics.PhysicsEngine;
import com.wf.combinedassault.dynamics.PhysicsHelper;
import com.wf.combinedassault.pack.IAnimationEntity;
import com.wf.combinedassault.pack.IAnimationInstance;
import com.wf.combinedassault.pack.client.vehicle.TrackedVehicleDisplay;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplay;
import com.wf.combinedassault.render.animation.context.TrackedVehicleContext;
import com.wf.combinedassault.vehicle.drive.TrackSlip;
import com.wf.combinedassault.vehicle.drive.Transmission;
import com.wf.combinedassault.vehicle.remote.Mobility;
import com.wf.combinedassault.vehicle.util.ParticleUtil;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.audio.api.EngineSound;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class TrackedVehicle extends GroundVehicle
        implements IAnimationEntity<TrackedVehicle, TrackedVehicleContext> {

    public static final EntityDataAccessor<Float> FORWARD_SPEED = SynchedEntityData.defineId(TrackedVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> TURN_SPEED = SynchedEntityData.defineId(TrackedVehicle.class, EntityDataSerializers.FLOAT);
    public static final EntityDataAccessor<Float> TRACK_SLIP = SynchedEntityData.defineId(TrackedVehicle.class, EntityDataSerializers.FLOAT);
    /** Drive force per unit belly share (frictionless belly), as a fraction of {@code drive_grip * G}. */
    private static final double BELLY_DRIVE = 0.5;
    /** Rolling resistance coefficient under power straight ahead; the rest of the pack friction is track scrub. */
    private static final double TRACK_ROLLING = 0.04;
    /** Per tick: scrub fades out / in over 0.5 s. */
    private static final float CRUISE_STEP = 0.1f;
    @Nullable
    public TrackSlip trackSlip;
    /** 0 scrubbing .. 1 rolling free; in the prediction snapshot. */
    private float cruise;
    /** Drive on the kinetic budget ({@link TrackSlip#slipping}). */
    private boolean slipping;
    private boolean gripApplied;
    public float brakeAcceleration = 0.025f;
    public float forwardAcceleration = 0.01f;
    public float backwardAcceleration = 0.01f;
    public float maxSpeedForward = 0.5f;
    public float maxSpeedBackward = 0.2f;
    public float turnAcceleration = 1f;
    public float maxTurn = 2f;
    public float trackSize = 0.3f;
    public double trackLength;
    private IAnimationInstance<TrackedVehicleContext> animationInstance;

    public TrackedVehicle(EntityType<? extends AbstractVehicle> pEntityType, Level pLevel) {
        super(pEntityType, pLevel);
    }

    @Override
    public IAnimationInstance<TrackedVehicleContext> getAnimationInstance() {
        return animationInstance;
    }

    @Override
    public void initDisplayData(VehicleDisplay<?, ?> display) {
        super.initDisplayData(display);
        if (display instanceof TrackedVehicleDisplay trackedVehicleDisplay) {
            this.animationInstance = trackedVehicleDisplay.createAnimationInstance(this);
        }
    }

    @Override
    protected boolean predictable() {
        return true;
    }

    @Override
    protected void writePrediction(FriendlyByteBuf buf) {
        super.writePrediction(buf);
        buf.writeFloat(entityData.get(FORWARD_SPEED));
        buf.writeFloat(entityData.get(TURN_SPEED));
        buf.writeFloat(entityData.get(TRACK_SLIP));
        buf.writeBoolean(slipping);
        buf.writeFloat(cruise);
    }

    @Override
    protected void readPrediction(FriendlyByteBuf buf) {
        super.readPrediction(buf);
        entityData.set(FORWARD_SPEED, buf.readFloat());
        entityData.set(TURN_SPEED, buf.readFloat());
        entityData.set(TRACK_SLIP, buf.readFloat());
        slipping = buf.readBoolean();
        cruise = buf.readFloat();
    }

    /** Drive gain (blocks/tick) after the grip cap; identity without {@code track_slip}. */
    private double gripped(double gain) {
        if (trackSlip == null) {
            return gain;
        }
        float share = isInWater() && canWade ? 1 : physicsEngine.tractionShare();
        double mu = trackSlip.driveGrip * PhysicsEngine.G;
        double budget = mu * share;
        gripApplied = true;
        slipping = trackSlip.slipping(slipping, gain, budget);
        double delivered = trackSlip.delivered(gain, budget, mu * BELLY_DRIVE * physicsEngine.bellyShare(), slipping);
        entityData.set(TRACK_SLIP, TrackSlip.slip(gain, delivered));
        return delivered;
    }

    @Override
    public float getForwardSpeed() {
        return this.entityData.get(FORWARD_SPEED);
    }

    @Override
    public void setDrawnMotion(float forward, float turn) {
        entityData.set(FORWARD_SPEED, forward);
        entityData.set(TURN_SPEED, turn);
    }

    @Override
    public double trackSpeed(double lateral) {
        return getForwardSpeed() * 20.0 + getTurnSpeed() * lateral;
    }

    public float getTurnSpeed() {
        return this.entityData.get(TURN_SPEED);
    }

    @Override
    protected boolean controlsNeutral() {
        return super.controlsNeutral() && getTurnSpeed() == 0;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FORWARD_SPEED, 0f);
        builder.define(TURN_SPEED, 0f);
        builder.define(TRACK_SLIP, 0f);
    }

    @Override
    public void shoot(int partUnitIndex, int weaponIndex, List<AimContext> aimContexts, @Nullable LivingEntity operator) {
        if (partUnits.get(partUnitIndex) instanceof WeaponUnit weaponUnit) {
            weaponUnit.shoot(weaponIndex, aimContexts, operator);
        }
    }

    /** Speed gain (b/t per tick) at {@code speed} under the engine's power; {@code load} = laden / pack mass. */
    private double powerLimited(double gain, double speed, float load) {
        double perTick = PhysicsHelper.accelerationPerTick(1, physicsEngine.mass * load);
        return powerLimited(gain / perTick, speed) * perTick;
    }

    @Override
    protected Vec3 tickMove() {
        if (getDriver() == null && !autopilotControl) {
            controlUnit.reset();
        }

        float vt = entityData.get(TURN_SPEED);
        // Forward component only; sideways (a ram, a skid) slides off at tyre grip instead of turning into speed.
        Vec3 heading = new Vec3(getLookAngle().x, 0, getLookAngle().z).normalize();
        Vec3 planar = new Vec3(getDeltaMovement().x, 0, getDeltaMovement().z);
        double along = planar.dot(heading);
        int sig = along > 0 ? 1 : -1;
        float vf = (float) Math.min(Math.abs(along), Math.abs(entityData.get(FORWARD_SPEED))) * sig;
        Vec3 sideways = planar.subtract(heading.scale(along));
        double slide = sideways.length();
        double grip = PhysicsEngine.TYRE_GRIP * PhysicsEngine.G;
        sideways = slide <= grip ? Vec3.ZERO : sideways.scale((slide - grip) / slide);
        if (!hasPower()) {
            cruise = 0;
            if (transmission != null) {
                drivetrain(transmission, vf, maxSpeedForward, maxSpeedBackward, false);
            }
            entityData.set(FORWARD_SPEED, vf);
            entityData.set(TURN_SPEED, 0f);
            if (hasTraction()) {
                setDeltaMovement(heading.scale(along).add(sideways).add(0, getDeltaMovement().y, 0));
            }
            return new Vec3(0, 0, 0);
        }

        // No vehicle declares a mobility part today => always FULL.
        VehicleMobility mobility = VehicleMobility.of(this);
        // Pack accelerations are unladen: cargo divides them, overload strains the engine.
        float load = (float) load();
        float strain = (float) strain();
        float brake = brakeAcceleration / load;
        float turn = turnAcceleration / load;

        gripApplied = false;
        if (transmission != null) {
            drivetrain(transmission, vf, maxSpeedForward, maxSpeedBackward, false);
            if (braking || engineBraking) {
                float stop = braking ? brake : brake * ENGINE_BRAKE;
                vf = vf > 0 ? Math.max(0, vf - stop) : Math.min(0, vf + stop);
            } else if (push > 0) {
                vf = Math.max(vf, Math.min(pushCap, vf + (float) gripped(powerLimited(forwardAcceleration * pushScale * strain / load, vf, load))));
            } else if (push < 0) {
                vf = Math.min(vf, Math.max(-pushCap, vf - (float) gripped(powerLimited(backwardAcceleration * strain / load, vf, load))));
            }
        } else if (controlUnit.forward || controlUnit.backward) {
            setPedals((controlUnit.forward ? THROTTLE : 0) | (controlUnit.backward ? BRAKE : 0));
            if (controlUnit.forward) {
                if (vf < 0) {
                    vf += brake;
                } else {
                    vf += (float) gripped(powerLimited(forwardAcceleration * strain / load, vf, load));
                }
            } else {
                if (vf > 0) {
                    vf -= brake;
                } else {
                    vf -= (float) gripped(powerLimited(backwardAcceleration * strain / load, vf, load));
                }
            }
        }
        if (transmission == null && (controlUnit.left || controlUnit.right) && vf < 0 && !controlUnit.backward) {
            vf += brake;
        }
        if (trackSlip != null && !gripApplied) {
            slipping = false;
            entityData.set(TRACK_SLIP, 0f);
        }
        vf = Mth.clamp(vf, -maxSpeedBackward * mobility.speedScale() * strain,
                maxSpeedForward * mobility.speedScale() * strain);
        entityData.set(FORWARD_SPEED, vf);

        if (controlUnit.left || controlUnit.right) {
            vt += controlUnit.right ? turn : -turn;
            vt = Mth.clamp(vt, -maxTurn * mobility.turnScale(), maxTurn * mobility.turnScale());
        } else {
            if (vt < 0) {
                vt += turn;
                vt = Math.min(vt, 0);
            } else if (vt > 0) {
                vt -= turn;
                vt = Math.max(vt, 0);
            }
        }
        entityData.set(TURN_SPEED, vt);

        boolean powered = transmission != null ? push != 0 : controlUnit.forward ? vf > 0 : controlUnit.backward && vf < 0;
        boolean opposed = transmission != null ? braking : controlUnit.forward && vf < 0 || controlUnit.backward && vf > 0;
        // Brake: full scrub at once.
        cruise = opposed ? 0 : Mth.clamp(cruise + (powered && vt == 0 ? CRUISE_STEP : -CRUISE_STEP), 0, 1);

        if (transmission == null && !(controlUnit.forward || controlUnit.backward)) {
            setPedals(0);
        }
        if (hasTraction() || (isInWater() && canWade)) {
            // No gearbox: S while still rolling forward is the brake, steering stays.
            if (transmission != null ? getGear() == Transmission.REVERSE : controlUnit.backward && vf <= 0) {
                vt *= -1;
            }
            float yaw = vt + Math.abs(vf) / maxSpeedForward * vt / 5;
            this.turnBy(trackSlip == null ? yaw : (float) (yaw * trackSlip.turnScale(slipping)));
            if (Math.abs(vt) > 0) {
                vf *= 1 - 0.02f * (1 - cruise);
            }

            // Horizontal: speed is read back from the planar velocity; along the pitched look => vf x (1 - cos pitch)
            // lost per tick (T-90 stalled on a 1:4 stair hill). Steps lift via rigid-step rows at travel x CLIMB_GRADIENT.
            double drive = vf;
            // The step takes the whole pack friction off: prepay the faded scrub.
            if (cruise > 0 && physicsEngine.tractionShare() > 0) {
                drive += Math.signum(vf) * cruise * Math.max(0, PhysicsHelper.accelerationPerTick(physicsEngine.friction,
                        physicsEngine.mass) - TRACK_ROLLING * PhysicsEngine.G);
            }
            Vec3 motion = heading.scale(drive).add(sideways);
            motion = motion.add(0, Math.min(0, getDeltaMovement().y), 0);
            this.setDeltaMovement(motion);
        }
        return new Vec3(0, 0, 0);
    }

    @Override
    protected void tickEngineSpeed() {
        if (transmission != null) {
            return;
        }
        super.tickEngineSpeed();
        float engineSpeed = getEngineSpeed();
        if (controlUnit.forward || controlUnit.backward || controlUnit.left || controlUnit.right) {
            if (hasPower()) {
                Vec3 velocity = getDeltaMovement();
                Vec3 vehicleDirection = getLookAngle();
                float angle = (float) Math.toDegrees(VectorUtil.angleBetween(velocity, vehicleDirection));
                if ((angle < 90 && controlUnit.forward) || (angle > 90 && controlUnit.backward)) {
                    setEngineSpeed(Mth.clamp(engineSpeed + 1, 0, 100));
                } else if (controlUnit.left || controlUnit.right) {
                    setEngineSpeed(Mth.clamp(engineSpeed + 2, 0, 100));
                } else {
                    setEngineSpeed(Mth.clamp(engineSpeed - 2, 0, 100));
                }
            }
        } else {
            if (engineSpeed > 60) {
                setEngineSpeed(Mth.clamp(engineSpeed - 2, 0, 100));
            }
        }
    }

    @Override
    public float audioInput(EngineSound.Input input) {
        if (input == EngineSound.Input.SPEED) {
            return (float) (Math.abs(getDeltaMovement().dot(new Vec3(axes()[2]))) / maxSpeedForward);
        }
        return super.audioInput(input);
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    protected void tickParticle() {
        super.tickParticle();
        trackLength += getDeltaMovement().length();
        if (trackLength >= 1) {
            trackLength = 0;
            if (hasSuspension()) {
                ParticleUtil.spawnSuspensionTracks(this, trackSize);
            } else {
                Vec3 trackLeftPos = relativeRotPos(position().add(mainCubeOBB.obb().extents().x, 0, -mainCubeOBB.obb().extents().z), false);
                Vec3 trackRightPos = relativeRotPos(position().add(-mainCubeOBB.obb().extents().x, 0, -mainCubeOBB.obb().extents().z), false);
                ParticleUtil.spawnTracks(level(), trackSize, getYRot(), trackLeftPos, trackRightPos);
            }
        }
        if (getDeltaMovement().horizontalDistanceSqr() > 0.01 || getTurnSpeed() != 0) {
            if (hasSuspension()) {
                ParticleUtil.spawnSuspensionDust(this);
            } else {
                ParticleUtil.spawnTrackDust(this,
                        relativeRotPos(position().add(mainCubeOBB.obb().extents().x, 0, -mainCubeOBB.obb().extents().z), false),
                        relativeRotPos(position().add(-mainCubeOBB.obb().extents().x, 0, -mainCubeOBB.obb().extents().z), false));
            }
        }
        if (hasPower()) {
            double velocity = Math.abs(entityData.get(FORWARD_SPEED)) + Math.abs(entityData.get(TURN_SPEED));
            if (engineParticleTick > (maxSpeedForward * 0.5 - velocity) / maxSpeedForward * 10) {
                ParticleUtil.spawnEngineSmoke(level(), energyInfo.engineParticleOffsets, position(), new Vec3(xo, yo, zo),
                        pos -> relativeRotPos(pos, false), this::exhaustVelocity,
                        (int) Math.ceil(velocity / 16 + 1), 20, 0.3f, 0.4f);
                engineParticleTick = 0;
            } else {
                engineParticleTick += 1;
            }
        }
    }

    /** Exhausts ahead of the turret: straight back = through turret and crew. */
    private Vec3 exhaustVelocity(Vec3 offset) {
        Vec3 back = getLookAngle().normalize().scale(-0.2);
        if (offset.z <= 0) {
            return back;
        }
        Vec3 out = relativeRotDirection(new Vec3(Math.signum(offset.x) * 0.15, 0.08, 0), false);
        return back.scale(0.5).add(out);
    }

    @Override
    public Mobility mobility() {
        return Mobility.SURFACE;
    }

    @Override
    protected boolean pivotsWhenBlocked() {
        return !towedOnWheels();
    }
}

package com.wf.combinedassault.uav.autonomy;

import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.uav.payload.PayloadTrigger;
import com.wf.combinedassault.uav.payload.PayloadUnit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.pojo.AutonomyInfo;
import com.wf.combinedassault.vehicle.remote.Mobility;
import com.wf.wflib.drone.api.*;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.geom.api.flight.FlightAttitude;
import com.wf.wflib.missile.api.MissileChunkLoader;
import com.wf.wflib.missile.api.WFEventType;
import com.wf.wflib.missile.api.WFTelemetryService;
import com.wf.wflib.recon.api.Telemetry;
import com.wf.wflib.recon.api.TelemetryLog;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * A UAV vehicle as a wflib autonomy body. Plans fly only while nobody is aboard: a remote pilot suspends them and
 * the mission resumes from wherever they let go.
 */
public final class VehicleDrone implements ControllableDrone {

    private final AbstractVehicle vehicle;
    private final Set<DroneTask.Kind> tasks = EnumSet.noneOf(DroneTask.Kind.class);
    private final Autopilot pilot;
    private final DroneFlight flight = new DroneFlight(this);
    private final DroneRoute route = new DroneRoute(this);
    private final DroneOrders orders = new DroneOrders(this);
    private final DroneSquadRole squad = new DroneSquadRole(this);
    /** Own tickets along the route; a remote pilot's session holds its own (DetachedBodyStream). */
    private final MissileChunkLoader chunkLoader = new MissileChunkLoader();
    private final SlungCargo cargo;
    @Nullable
    private String callsign;
    @Nullable
    private UUID operatorId;
    /** Kamikaze terminal dive: flown straight in, plans ignored, impact fuze does the rest. */
    private static final double DIVE_SPEED = 1.0;
    /** A slung load comes down to the ground within this distance of its place, blocks. */
    private static final double LOWERING = 4;

    @Nullable
    private Vec3 dive;
    /** Landing already moved off a load or a parked vehicle once. */
    private boolean movedAside;
    private Vec3 desired = Vec3.ZERO;
    private Vec3 feedForward = Vec3.ZERO;
    private float yaw;

    public VehicleDrone(AbstractVehicle vehicle, AutonomyInfo info) {
        this.vehicle = vehicle;
        this.cargo = new SlungCargo(vehicle);
        for (String id : info.tasks) {
            this.tasks.add(DroneTask.Kind.byId(id));
        }
        this.pilot = Autopilot.of(vehicle, info);
        if (info.cruiseSpeed != null) {
            this.flight.setCruiseSpeed(info.cruiseSpeed);
        }
        this.flight.setReleaseSpeed(info.releaseSpeed != null ? info.releaseSpeed : this.flight.getCruiseSpeed());
        if (this.pilot.grounded()) {
            this.flight.setCruiseAltitude(0.0);
        } else if (info.cruiseAltitude != null) {
            this.flight.setCruiseAltitude(info.cruiseAltitude);
        }
        this.yaw = vehicle.getYRot();
    }

    /** Server, every tick before the physics step. */
    public void tick() {
        this.flight.tick();
        this.vehicle.autopilotControl = false;
        ServerLevel level = (ServerLevel) this.vehicle.level();
        if (!this.flight.getDroneState().airborne()) {
            this.chunkLoader.releaseAll(this.vehicle, level);
            if (this.vehicle.remote().linkLost() && !this.vehicle.onGround()) {
                this.vehicle.autopilotControl = true;
                this.pilot.fly(this.vehicle, Vec3.ZERO, Vec3.ZERO, this.vehicle.getYRot());
            }
            return;
        }
        this.chunkLoader.update(this.vehicle, level, this.vehicle.position(), this.vehicle.getDeltaMovement(), true);
        if (piloted()) {
            return;
        }
        if (!this.vehicle.isEngineOn()) {
            this.vehicle.toggleEngine(true);
        }
        this.vehicle.autopilotControl = true;
        if (this.dive != null) {
            Vec3 at = this.vehicle.position();
            Vec3 run = Ground.of(level).seen(at, this.dive).subtract(at);
            this.pilot.fly(this.vehicle, run.normalize().scale(DIVE_SPEED), Vec3.ZERO,
                    (float) Math.toDegrees(Math.atan2(-run.x, run.z)));
            return;
        }
        this.pilot.fly(this.vehicle, this.desired, this.feedForward, this.yaw);
    }

    /** Remote pilot aboard with a working link; lost link => the program flies. */
    private boolean piloted() {
        return this.vehicle.getDriver() != null && !this.vehicle.remote().linkLost();
    }

    public void crossed(Turn turn) {
        this.desired = turn.direction(this.desired);
        this.feedForward = turn.direction(this.feedForward);
        this.yaw += turn.yaw();
        this.route.crossed(turn);
    }

    /** Server, leaving the level. */
    public void release() {
        this.chunkLoader.releaseAll(this.vehicle, (ServerLevel) this.vehicle.level());
    }

    @Override
    public Entity asEntity() {
        return this.vehicle;
    }

    @Override
    public DroneFlight flight() {
        return this.flight;
    }

    @Override
    public DroneRoute route() {
        return this.route;
    }

    @Override
    public DroneOrders orders() {
        return this.orders;
    }

    @Override
    public DroneSquadRole squad() {
        return this.squad;
    }

    @Override
    public String callsign() {
        return this.callsign != null ? this.callsign : this.vehicle.getVehicleId().getPath();
    }

    @Override
    public void setCallsign(@Nullable String callsign) {
        this.callsign = callsign;
    }

    @Override
    @Nullable
    public UUID getTeamId() {
        return this.vehicle.remote().side();
    }

    /** Mission side stamps the claim only when the vehicle has none. */
    @Override
    public void setTeamId(@Nullable UUID teamId) {
        if (teamId != null && this.vehicle.getSide() == null) {
            this.vehicle.setSide(teamId);
        }
    }

    @Override
    @Nullable
    public UUID getOperatorId() {
        return this.operatorId;
    }

    @Override
    public void setOperatorId(@Nullable UUID operatorId) {
        this.operatorId = operatorId;
    }

    @Override
    public void recordEvent(WFEventType type, String detail) {
        if (this.orders.isClassified()) {
            return;
        }
        WFTelemetryService.record(this.vehicle.getUUID(), type, this.vehicle.level().getGameTime(),
                this.vehicle.position(), false, detail);
        TelemetryLog.post(this.vehicle, type, detail);
    }

    @Override
    public double chargeFraction() {
        float capacity = this.vehicle.energyInfo.capacityUnits();
        return capacity <= 0 ? 0.0 : this.vehicle.getEnergy() / capacity;
    }

    @Override
    public boolean supports(DroneTask.Kind kind) {
        return this.tasks.contains(kind) && switch (kind) {
            case STRIKE -> this.loaded();
            case COLLECT, DELIVER -> this.cargo.hook() != null;
            default -> true;
        };
    }

    @Override
    @Nullable
    public String refuse(DroneProgram program) {
        boolean carrying = this.cargo.load() != null;
        for (DroneTask task : program.tasks()) {
            if (task instanceof DroneTask.Collect collect) {
                if (carrying) {
                    return this.callsign() + " already carries a load";
                }
                String refusal = this.cargo.refusal(collect.at());
                if (refusal != null) {
                    return refusal;
                }
                carrying = true;
            } else if (task instanceof DroneTask.Deliver) {
                if (!carrying) {
                    return this.callsign() + " carries no load, add a pick up first";
                }
                carrying = false;
            }
        }
        return null;
    }

    private boolean loaded() {
        PayloadUnit hardpoint = PayloadUnit.on(this.vehicle);
        return hardpoint != null && hardpoint.isLoaded();
    }

    /** Leaving the ground starts the engine; touching down idle stops it. */
    @Override
    public void onStateChanged(DroneState state) {
        if (piloted()) {
            return;
        }
        if (state == DroneState.IDLE || state == DroneState.TAKEOFF) {
            this.movedAside = false;
        }
        if (state.airborne()) {
            this.vehicle.toggleEngine(true);
        } else if (state == DroneState.IDLE) {
            this.vehicle.toggleEngine(false);
        }
        PayloadUnit hardpoint = PayloadUnit.on(this.vehicle);
        if (state == DroneState.PAYLOAD_RUN && hardpoint != null && !hardpoint.isArmed()) {
            hardpoint.setOn(true);
        }
    }

    @Override
    public void onAttitude(FlightAttitude attitude) {
    }

    @Override
    @Nullable
    public Telemetry datalink() {
        return this.vehicle.datalink();
    }

    /** Charge in wflib units: ticks of full-power burn x stock hover drain, so PowerPolicy reserves read the same. */
    private double charge(double energy) {
        return energy / Math.max(1.0E-9, this.vehicle.burnPerTick()) * PowerProfile.DEFAULT.hoverDrain();
    }

    @Override
    public DroneSnapshot snapshot(ServerLevel level, long gameTime) {
        Vec3 pos = this.vehicle.position();
        Vec3 destination = this.route.getDestination();
        double groundY = TerrainSampler.groundY(level, pos.x, pos.z, pos.y - this.flight.getCruiseAltitude());
        if (this.pilot.grounded()) {
            // Origin sits under the surface top by the static sag: altitude < 0 never completed TAKEOFF.
            groundY = Math.min(groundY, pos.y);
        }
        double destGroundY = destination == null ? groundY
                : TerrainSampler.groundY(level, destination.x, destination.z, destination.y);
        this.flight.noteGround(groundY);
        DroneState state = this.flight.getDroneState();
        double rigging = this.cargo.rigging(state, destination);
        boolean overLoad = state == DroneState.COLLECT || state == DroneState.DELIVER || state == DroneState.LANDING;
        double cruise = this.flight.getCruiseAltitude() + (overLoad ? 0 : rigging);
        if (overLoad) {
            groundY += rigging;
            destGroundY += rigging;
        }
        return new DroneSnapshot(this.vehicle.getUUID(), false, pos, this.vehicle.getDeltaMovement(),
                (float) -Math.toRadians(this.vehicle.getYRot()), this.pilot.attitude(this.vehicle),
                this.pilot.envelope(this.vehicle), this.route.sampleNav(level, pos, groundY, gameTime),
                this.flight.getDroneState(), this.flight.stateTicks(), destination, this.route.nextLeg(),
                this.orders.getProgram(), this.route.getExfil(), this.cargo.load() != null, this.loaded(), false,
                this.orders.dropZoneClear(level), this.orders.sweepForContacts(level),
                this.charge(this.vehicle.getEnergy()), this.charge(this.vehicle.energyInfo.capacityUnits()),
                PowerProfile.DEFAULT, this.flight.getCruiseSpeed(), cruise,
                this.flight.getClimbRate(), this.flight.getReleaseSpeed(), groundY, destGroundY,
                this.squad.squadId(), this.squad.leader(), this.squad.squadSize(), null, gameTime,
                this.vehicle.getUUID().getLeastSignificantBits());
    }

    /** Remote pilot aboard: plan dropped, state machine keeps reading the real position. */
    @Override
    public void apply(ServerLevel level, DronePlan plan) {
        if (piloted()) {
            return;
        }
        if (this.flight.getDroneState() == DroneState.LANDING && this.clearLanding()) {
            return;
        }
        for (DroneAction action : plan.actions()) {
            this.perform(action);
        }
        if (plan.nextState() != null) {
            this.flight.setState(plan.nextState());
        }
        this.desired = plan.desired();
        this.feedForward = plan.feedForward();
        this.yaw = (float) -Math.toDegrees(plan.yaw());
        this.brakeForHome();
        this.guardLoad();
    }

    /** wflib cruises into home at full speed; a helicopter needs its stopping distance. */
    private void brakeForHome() {
        Vec3 home = this.route.getExfil();
        if (this.flight.getDroneState() != DroneState.EXFIL || this.vehicle.mobility() != Mobility.ROTARY || home == null) {
            return;
        }
        double limit = this.pilot.envelope(this.vehicle).approachSpeed(this.away(home));
        double speed = this.desired.horizontalDistance();
        if (speed > limit) {
            this.desired = this.desired.multiply(limit / speed, 1, limit / speed);
        }
    }

    private double away(Vec3 place) {
        return Math.sqrt(Ground.of(this.vehicle.level()).horizontalSq(this.vehicle.getX(), this.vehicle.getZ(), place.x, place.z));
    }

    /** Over the load before it goes down for it; straight up with it until it hangs free, down with it only near its place. */
    private void guardLoad() {
        DroneState state = this.flight.getDroneState();
        AbstractVehicle load = this.cargo.load();
        if (load != null) {
            Vec3 place = state == DroneState.DELIVER ? this.route.getDestination() : null;
            double floor = place == null ? SlungCargo.CLEAR
                    : Math.min(this.flight.getCruiseAltitude(), SlungCargo.CLEAR + this.away(place) - LOWERING);
            if (state != DroneState.TRANSIT && state != DroneState.EXFIL && place == null || floor < SlungCargo.CLEAR) {
                return;
            }
            double climb = this.flight.getClimbRate();
            double height = this.cargo.height(load);
            if (height < SlungCargo.CLEAR) {
                this.desired = new Vec3(0, climb, 0);
                this.feedForward = Vec3.ZERO;
            } else {
                this.desired = new Vec3(this.desired.x, Math.max(this.desired.y, Math.clamp(floor - height, -climb, climb)), this.desired.z);
            }
            return;
        }
        Vec3 destination = this.route.getDestination();
        if (state != DroneState.COLLECT || destination == null) {
            return;
        }
        AbstractVehicle target = this.cargo.find(destination);
        if (target != null && SlungCargo.horizontal(target, destination) > 0.25) {
            this.route.setDestination(target.position());
        }
    }

    /** Sets a load down first, then lands beside it. @return true => this tick's plan is void */
    private boolean clearLanding() {
        AbstractVehicle load = this.cargo.load();
        if (load != null) {
            if (!this.cargo.standing(load)) {
                return false;
            }
            this.putDown(load);
        } else if (this.movedAside || !this.cargo.blockedBelow()) {
            return false;
        }
        this.movedAside = true;
        Vec3 aside = this.cargo.aside();
        return aside != null && this.recall(aside);
    }

    private void putDown(AbstractVehicle load) {
        TowLinks.uncouple(load);
        this.recordEvent(WFEventType.CARGO_DROP, load.getDisplayName().getString());
    }

    private void pickUp(Vec3 at) {
        AbstractVehicle load = this.cargo.find(at);
        if (load == null || !this.cargo.take(load)) {
            this.orders.abandonProgram(load == null ? "nothing to pick up" : "load out of reach");
            return;
        }
        this.recordEvent(WFEventType.CARGO_PICKUP, load.getDisplayName().getString());
    }

    @Override
    public void coast(ServerLevel level) {
    }

    private void perform(DroneAction action) {
        switch (action) {
            case DroneAction.AdvanceLeg ignored -> this.route.advanceLeg();
            case DroneAction.AdvanceTask ignored -> this.orders.advanceTask();
            case DroneAction.AbortProgram abort -> this.orders.abandonProgram(abort.reason());
            case DroneAction.CompleteMission complete -> {
                this.route.setDestination(null);
                this.recordEvent(WFEventType.MISSION_COMPLETE, complete.reason());
            }
            case DroneAction.Retarget retarget -> this.route.setDestination(retarget.destination());
            case DroneAction.Log log -> this.recordEvent(log.type(), log.detail());
            case DroneAction.DropPayload drop -> this.release(drop.aim());
            case DroneAction.PickUpCargo pick -> this.pickUp(pick.at());
            case DroneAction.DropCargo ignored -> this.putDown(this.cargo.load());
            default -> throw new IllegalStateException(this.vehicle.getVehicleId() + " cannot " + action
                    + "; autonomy.tasks lists more than it flies");
        }
    }

    /** Drone-consuming payload => dive on {@code aim}; else drop one. */
    private void release(Vec3 aim) {
        PayloadUnit hardpoint = PayloadUnit.on(this.vehicle);
        if (hardpoint.getPayload().consumesDrone(PayloadTrigger.OPERATOR)) {
            this.dive = aim;
        } else {
            hardpoint.fire(PayloadTrigger.OPERATOR, null, 0);
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("Flight", this.flight.save());
        tag.put("Route", this.route.save());
        tag.put("Orders", this.orders.save());
        tag.put("Squad", this.squad.save());
        if (this.callsign != null) {
            tag.putString("Callsign", this.callsign);
        }
        if (this.operatorId != null) {
            Nbt.putUUID(tag, "Operator", this.operatorId);
        }
        if (this.dive != null) {
            tag.putDouble("DiveX", this.dive.x);
            tag.putDouble("DiveY", this.dive.y);
            tag.putDouble("DiveZ", this.dive.z);
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        this.flight.load(Nbt.getCompound(tag, "Flight"));
        this.route.load(Nbt.getCompound(tag, "Route"));
        this.orders.load(Nbt.getCompound(tag, "Orders"));
        this.squad.load(Nbt.getCompound(tag, "Squad"));
        this.callsign = Nbt.contains(tag, "Callsign") ? Nbt.getString(tag, "Callsign") : null;
        this.operatorId = Nbt.hasUUID(tag, "Operator") ? Nbt.getUUID(tag, "Operator") : null;
        this.dive = Nbt.contains(tag, "DiveX")
                ? new Vec3(Nbt.getDouble(tag, "DiveX"), Nbt.getDouble(tag, "DiveY"), Nbt.getDouble(tag, "DiveZ")) : null;
    }
}

package com.wf.combinedassault.rocket;

import com.wf.wflib.core.api.Surroundings;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.physics.api.DeckFrame;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.pojo.Exhaust;
import com.wf.combinedassault.cargo.VehicleParachute;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.rocket.desk.DeskContent;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.rocket.flight.Orbit;
import com.wf.combinedassault.rocket.flight.RocketBody;
import com.wf.combinedassault.rocket.flight.Stack;
import com.wf.combinedassault.rocket.flight.Stage;
import com.wf.combinedassault.rocket.ground.Pad;
import com.wf.combinedassault.satellite.SatelliteVehicle;
import com.wf.combinedassault.vehicle.message.VehicleCommand;
import com.wf.combinedassault.vehicle.control.ControlUnit;
import com.wf.combinedassault.vehicle.Airfall;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.audio.VehicleSounds;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.DoorUnit;
import com.wf.combinedassault.vehicle.entity.NoneVehicle;
import com.wf.combinedassault.vehicle.remote.RemoteRole;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.physics.api.BodyState;
import com.wf.wflib.physics.api.StepResult;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionfc;
import org.joml.Matrix3f;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * One rocket stage. Joined stages are mounted on the one that holds them; the lowest solves for all as one body.
 */
public class RocketVehicle extends NoneVehicle {

    private static final double DT = 0.05;
    private static final double SEA_LEVEL_AIR = 1.225;
    /** Joint further than this off the axis => parts sideways. */
    private static final double SIDE_JOINT = 0.5;

    /** Throttle while burning, else 0. */
    private static final EntityDataAccessor<Float> BURN = SynchedEntityData.defineId(RocketVehicle.class, EntityDataSerializers.FLOAT);

    private static final EntityDataAccessor<Integer> PRESSES = SynchedEntityData.defineId(RocketVehicle.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> THROTTLE = SynchedEntityData.defineId(RocketVehicle.class, EntityDataSerializers.FLOAT);
    /** Least fuel share of a lit engine aboard. */
    private static final EntityDataAccessor<Float> CLIMB = SynchedEntityData.defineId(RocketVehicle.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> FLAT = SynchedEntityData.defineId(RocketVehicle.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> TANK = SynchedEntityData.defineId(RocketVehicle.class, EntityDataSerializers.FLOAT);
    /** This stage's own, in hundredths: one packet per percent. */
    private static final EntityDataAccessor<Integer> FUEL = SynchedEntityData.defineId(RocketVehicle.class, EntityDataSerializers.INT);
    /** Game time of the first press; 0 = on the pad. */
    private static final EntityDataAccessor<Long> LAUNCHED = SynchedEntityData.defineId(RocketVehicle.class, EntityDataSerializers.LONG);

    /** rad/s at a held key. */
    private static final double PITCH_RATE = Math.toRadians(8);
    private static final double YAW_RATE = Math.toRadians(8);
    private static final double ROLL_RATE = Math.toRadians(15);
    /** Throttle share per tick of a held key. */
    private static final double THROTTLE_STEP = 0.025;
    /** Boarded by nobody: flown from a desk, the operator's body kept there. */
    private static final RemoteRole REMOTE = new RemoteRole() {
        @Override
        public boolean operated() {
            return true;
        }

        @Override
        public boolean linkable() {
            return false;
        }
    };
    /** Mass only, for a satellite riding a stage. */
    private static final double CARGO_LENGTH = 3.1;
    private static final double CARGO_RADIUS = 0.8;

    private static final SoundSpec IGNITION = SoundSpec.of(CombinedAssault.modLocation("rocket_ignition"), 1, 600);
    private static final SoundSpec SEPARATION = SoundSpec.of(CombinedAssault.modLocation("rocket_separation"), 1, 400);

    /** Safety lines out, see {@code Tether}. */
    private static final EntityDataAccessor<CompoundTag> TETHERS = SynchedEntityData.defineId(RocketVehicle.class, EntityDataSerializers.COMPOUND_TAG);

    private RocketPojo.Attributes attributes;
    private Stage stage;
    /** kg; NaN = not filled yet. */
    private double fuel = Double.NaN;
    /** Presses of the staging control so far. */
    private int presses;
    private double throttle = 1;
    /** rad/s, own frame; y = roll. */
    private final Vector3d turn = new Vector3d();
    /** This tick's whole rocket; null = not solved by this part. */
    @Nullable
    private Stack flying;
    private Mission mission = new Mission(null, 0, null, null);
    /** The ship's panel hangs above a crew on their backs, degrees. */
    private static final float PANEL_PITCH = -22;

    private final Airfall airfall = new Airfall();
    private boolean burntOut;

    /** Ticks between looks for the pad. */
    private static final int PAD_CHECK = 20;
    /** Blocks and degrees a tick a held rocket settles by. */
    private static final double SETTLE = 0.1;
    private static final float LEVEL = 0.2F;
    private static final double GRAVITY = 9.81;
    /** m/s^2. Nothing falls in space: a lone crewed ship not on its way down comes to rest, so crew can leave it and others can dock. */
    private static final double STATION_BRAKE = 30;

    /** {@code stages}: joined when taken; fewer => it is not whole. */
    private record Clamp(BlockPos pad, Vec3 base, int stages) {
    }

    /** A block that sets a rocket's part down and moves it: an assembly hall's stands and cranes. */
    public interface Holder {

        boolean holds(RocketVehicle part);
    }

    /** Server. */
    @Nullable
    private BlockPos holder;

    /** Held by a pad; on the lowest stage only. */
    @Nullable
    private Clamp clamp;

    public RocketVehicle(EntityType<? extends AbstractVehicle> type, Level level) {
        super(type, level);
    }

    void configure(RocketPojo.Attributes attributes, Stage stage) {
        this.attributes = attributes;
        this.stage = stage;
        if (Double.isNaN(fuel)) {
            fuel = stage.fuelMass();
        }
    }

    /** Stage {@code id} with its joints filled by the first vehicle each accepts, added to the level. */
    public static RocketVehicle assemble(ServerLevel level, ResourceLocation id, Vec3 at, float yaw) {
        return assemble(level, id, at, yaw, null);
    }

    /** @param payload satellite or crewed ship on top; null = each joint's first choice */
    public static RocketVehicle assemble(ServerLevel level, ResourceLocation id, Vec3 at, float yaw, @Nullable ResourceLocation payload) {
        if (!(add(level, id, at, yaw) instanceof RocketVehicle rocket)) {
            throw new IllegalArgumentException("no rocket stage " + id);
        }
        // No pose before the first tick: held stages would land at the world origin.
        rocket.updateOBBs();
        for (MountPointInfo joint : rocket.mountPoints) {
            if (joint.accepts.isEmpty() || joint.accepts.getFirst().startsWith("#")) {
                continue;
            }
            boolean chosen = payload != null && joint.accepts.contains(payload.toString());
            ResourceLocation held = chosen ? payload : Ids.parse(joint.accepts.getFirst());
            boolean stage = CommonAssetsManager.vehicleDataManager().getVehicleData(held).orElse(null) instanceof RocketData;
            if (!stage && !chosen && crewed(payload)) {
                continue;
            }
            AbstractVehicle part = stage ? assemble(level, held, at, yaw, payload) : add(level, held, at, yaw);
            if (!VehicleHarness.mount(part, rocket, joint)) {
                throw new IllegalStateException(id + " joint " + joint.id);
            }
        }
        return rocket;
    }

    private static boolean crewed(@Nullable ResourceLocation id) {
        return id != null && CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElse(null) instanceof RocketData data
                && data.crewed();
    }

    /** One stage alone, nothing on its joints. */
    public static RocketVehicle bare(ServerLevel level, ResourceLocation id, Vec3 at, float yaw) {
        if (!(add(level, id, at, yaw) instanceof RocketVehicle rocket)) {
            throw new IllegalArgumentException("no rocket stage " + id);
        }
        rocket.updateOBBs();
        return rocket;
    }

    private static AbstractVehicle add(ServerLevel level, ResourceLocation id, Vec3 at, float yaw) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(id);
        if (data.isEmpty()) {
            throw new IllegalArgumentException("no vehicle " + id);
        }
        AbstractVehicle vehicle = data.get().construct(level, at, 0, yaw);
        vehicle.setDisplayId(id);
        if (!level.addFreshEntity(vehicle)) {
            throw new IllegalStateException("could not add " + id);
        }
        return vehicle;
    }

    /** Every tank dry: how a hall puts a rocket up. */
    public RocketVehicle empty() {
        List<RocketVehicle> all = stages();
        // Carried before carrier: a stage's mass holds its load's.
        for (int i = all.size() - 1; i >= 0; i--) {
            all.get(i).fuel = 0;
            all.get(i).tanks();
        }
        return this;
    }

    /** kg this stage's tank still takes. */
    public double room() {
        return stage.fuelMass() - fuel;
    }

    /** Server: {@code kg} into this stage's tank, negative out of it. */
    public void load(double kg) {
        fuel = Math.clamp(fuel + kg, 0, stage.fuelMass());
        tanks();
    }

    private void tanks() {
        entityData.set(FUEL, hasTank() ? (int) Math.ceil(fuel / stage.fuelMass() * 100) : 0);
        refreshMass();
    }

    /** Server: on a car or a pad, and not yet free to stage. */
    public boolean clamped() {
        RocketVehicle root = root();
        return VehicleHarness.isMounted(root) || root.clamp != null && root.presses > 0;
    }

    public boolean clampedByPad() {
        return root().clamp != null;
    }

    public boolean clampedBy(BlockPos pad) {
        return clamp != null && clamp.pad().equals(pad);
    }

    /** Server, lowest stage: off whatever carries it, drawn down to {@code base} and held there. */
    public void clamp(BlockPos pad, Vec3 base) {
        VehicleHarness.detach(this, false);
        clamp = new Clamp(pad.immutable(), base, stages().size());
        setDeltaMovement(Vec3.ZERO);
        physicsEngine.angularVelocity.set(0);
    }

    public void unclamp() {
        clamp = null;
        holdAwake();
    }

    /** Any engine of the stack is pushing. */
    public boolean firing() {
        return root().presses > 0 && stages().stream().anyMatch(part -> part.burn() > 0);
    }

    /** Server, lowest stage: every engine of the first press delivers and together they outweigh it. */
    public boolean lifts() {
        if (presses == 0) {
            return false;
        }
        List<RocketVehicle> all = stages();
        if (clamp != null && all.size() < clamp.stages()) {
            return false;
        }
        for (RocketVehicle part : all) {
            if (part.attributes.ignite == 1 && !(part.lit() && part.fuel > 0)) {
                return false;
            }
        }
        Stack stack = stack(all);
        return stack.thrust() * throttle > stack.mass() * GRAVITY * surroundings().gravity(position());
    }

    /**
     * Server: taken by {@code by}, which poses it from now on; call again to move it. No physics until
     * {@link #free}, or until the block there no longer {@link Holder#holds} it.
     */
    public void hold(BlockPos by, Vec3 at, Quaternionfc rotation) {
        float[] euler = new float[3];
        DeckFrame.toEulerYXZ(new Quaternionf(rotation), new Matrix3f(), euler);
        holder = by.immutable();
        setPos(at.x, at.y, at.z);
        setYRot(euler[0]);
        setXRot(euler[1]);
        setZRot(euler[2]);
        setDeltaMovement(Vec3.ZERO);
        physicsEngine.angularVelocity.set(0);
        updateOBBs();
    }

    public void free() {
        holder = null;
        holdAwake();
    }

    public boolean held() {
        return holder != null;
    }

    @Override
    protected boolean pinned() {
        return clamp != null || holder != null;
    }

    @Override
    public void setDestroyed() {
        RocketVehicle root = root();
        Clamp held = level().isClientSide() ? null : root.clamp;
        boolean fuelled = held != null && root.stages().stream().anyMatch(part -> part.fuel > 0);
        super.setDestroyed();
        if (fuelled) {
            root.clamp = null;
            if (level().getBlockEntity(held.pad()) instanceof Pad.Machine machine) {
                machine.pad().wreck();
            }
        }
    }

    @Override
    public int terrainRadius(int view) {
        return root().airfall.aloft() ? 0 : view;
    }

    /** A client is not told which harnesses are mounts. */
    private static boolean joined(RocketVehicle part) {
        return part.level().isClientSide() ? VehicleHarness.isHarnessed(part) : VehicleHarness.isMounted(part);
    }

    /** The stage that solves for the rocket this one is part of. */
    public RocketVehicle root() {
        RocketVehicle at = this;
        while (joined(at) && VehicleHarness.carrierOf(at) instanceof RocketVehicle below) {
            at = below;
        }
        return at;
    }

    /** This stage and all it holds, holders first. */
    public List<RocketVehicle> stages() {
        List<RocketVehicle> all = new ArrayList<>();
        all.add(this);
        for (int i = 0; i < all.size(); i++) {
            for (AbstractVehicle held : all.get(i).harnessedVehicles()) {
                if (held instanceof RocketVehicle rocket && joined(rocket)) {
                    all.add(rocket);
                }
            }
        }
        return all;
    }

    public boolean hasTank() {
        return stage.fuelMass() > 0;
    }

    /** 0..1 of this stage's own tank, to a hundredth; both sides. */
    public float fuelShare() {
        return entityData.get(FUEL) / 100F;
    }

    /** m */
    public float length() {
        return (float) stage.length();
    }

    /** m */
    public float radius() {
        return (float) stage.radius();
    }

    /** Press that lets go of it, 0 = never. */
    public int separates() {
        return attributes.separate;
    }

    public double fuel() {
        return fuel;
    }

    public boolean lit() {
        return attributes.ignite > 0 && presses >= attributes.ignite && presses < attributes.cutoff && !isDestroyed();
    }

    /** Throttle while burning, else 0; both sides. */
    public float burn() {
        return entityData.get(BURN);
    }

    public List<Exhaust> exhausts() {
        return attributes.exhausts;
    }

    /** Satellite still joined to any stage of this rocket. */
    @Nullable
    public SatelliteVehicle payload() {
        for (RocketVehicle part : stages()) {
            for (AbstractVehicle held : part.harnessedVehicles()) {
                if (held instanceof SatelliteVehicle satellite && VehicleHarness.isMounted(satellite)) {
                    return satellite;
                }
            }
        }
        return null;
    }

    /** People sit inside; the other stages are only flown from a desk. */
    public boolean crewed() {
        return attributes.crewed;
    }

    /** In this stage's own commander's seat; passengers beside them do not fly. */
    @Nullable
    private Player atControls() {
        return (crewed() ? getDriver() : getFirstPassenger()) instanceof Player player ? player : null;
    }

    /** Joined stage the controls are worked from; a crew's own before a desk's. */
    @Nullable
    private RocketVehicle helm() {
        RocketVehicle remote = null;
        for (RocketVehicle part : stages()) {
            if (part.atControls() != null) {
                if (part.crewed()) {
                    return part;
                }
                remote = remote == null ? part : remote;
            }
        }
        return remote;
    }

    /** Who flies this stage and all it holds. */
    @Nullable
    public Player pilot() {
        RocketVehicle helm = helm();
        return helm == null ? null : helm.atControls();
    }

    /**
     * Puts {@code operator} at the controls; their body stays where it stands.
     *
     * @return false if refused
     */
    public boolean seat(Player operator) {
        setDetachedBodyAnchor(operator, operator.position());
        if (operator.startRiding(this)) {
            return true;
        }
        setDetachedBodyAnchor(operator, null);
        return false;
    }

    public Mission mission() {
        return mission;
    }

    public void mission(Mission mission) {
        this.mission = mission;
    }

    public int presses() {
        return entityData.get(PRESSES);
    }

    /** 0..1, set by the pilot; both sides. */
    public float throttleSet() {
        return entityData.get(THROTTLE);
    }

    /** 0..1 of the emptiest lit tank, none lit: its own; both sides. */
    public float tank() {
        return entityData.get(TANK);
    }

    /** Game time of the first press; 0 = on the pad. */
    public long launched() {
        return entityData.get(LAUNCHED);
    }

    /** @param throttle 0..1 */
    public void throttle(double throttle) {
        root().throttle = Math.clamp(throttle, 0, 1);
    }

    /** Asked turn rate, rad/s, in the rocket's own frame; y = roll. */
    public void turn(Vector3dc rate) {
        root().turn.set(rate);
    }

    /**
     * Next press of the staging control: engines light or stop, parts let go.
     *
     * @return the rocket that flies on
     */
    public RocketVehicle stage() {
        RocketVehicle root = root();
        if (!level().isClientSide() && root.clamped()) {
            return root;
        }
        int press = root.presses + 1;
        List<RocketVehicle> all = root.stages();
        int last = all.stream().mapToInt(part -> Math.max(part.attributes.ignite, part.attributes.separate)).max().orElse(0);
        for (RocketVehicle part : all) {
            part.presses(press);
            part.holdAwake();
        }
        if (press == 1) {
            root.entityData.set(LAUNCHED, level().getGameTime());
            for (RocketVehicle part : all) {
                for (PartUnit<?> unit : part.getPartUnits()) {
                    if (unit instanceof DoorUnit door) {
                        door.setOn(false);
                    }
                }
            }
        }
        if (press > last) {
            root.release();
            return root;
        }
        RocketVehicle on = root;
        boolean parted = false;
        for (RocketVehicle part : all) {
            if (part != root && part.attributes.separate == press) {
                if (!parted) {
                    VehicleSounds.at(part, part.position(), SEPARATION, AudioCategory.VEHICLES);
                    parted = true;
                }
                part.separate();
                if (part.attributes.ignite >= press) {
                    on = part;
                }
            }
        }
        if (all.stream().anyMatch(part -> part.attributes.ignite == press && part.lit())) {
            VehicleSounds.at(on, on.position(), IGNITION, AudioCategory.VEHICLES);
        }
        if (on != root) {
            on.mission = root.mission;
            on.entityData.set(LAUNCHED, root.launched());
            if (root.getFirstPassenger() instanceof Player pilot) {
                pilot.stopRiding();
                on.seat(pilot);
            }
        }
        return on;
    }

    private void presses(int presses) {
        this.presses = presses;
        entityData.set(PRESSES, presses);
    }

    /** The satellite leaves: into orbit if the flight pays for one, else as a loose vehicle. */
    private void release() {
        SatelliteVehicle satellite = payload();
        if (satellite == null) {
            return;
        }
        Orbit orbit = orbit();
        VehicleHarness.detach(satellite, false);
        if (orbit != null) {
            Launch.hand((ServerLevel) level(), satellite, orbit, mission, pilot());
            return;
        }
        Vector3f nose = rotYXZ().transform(new Vector3f(0, 1, 0)).mul(0.05F);
        satellite.setDeltaMovement(getDeltaMovement().add(nose.x, nose.y, nose.z));
        satellite.drop(airfall);
        Launch.tell((ServerLevel) level(), mission, pilot(), Component.translatable("tips.combinedassault.rocket.no_orbit"));
    }

    @Nullable
    private Orbit orbit() {
        Vec3 way = getDeltaMovement().scale(20);
        return surroundings().space() ? null : Orbit.of(getY(), way.x, way.y, way.z, Orbit.trim(stage, fuel, 0));
    }

    /** The last stage has run dry: hand the satellite over if that buys an orbit. */
    private void cutoff() {
        if (clamp != null || payload() == null || stages().stream().anyMatch(part -> part.attributes.ignite > presses) || orbit() == null) {
            return;
        }
        while (payload() != null) {
            stage();
        }
    }

    /** Lets go of the part holding this one. */
    public void separate() {
        RocketVehicle root = root();
        if (root == this) {
            throw new IllegalStateException(this + " is not joined");
        }
        List<RocketVehicle> all = root.stages();
        RocketBody body = root.body(root.stack(all));
        int index = all.indexOf(this);
        Vec3 at = VehicleHarness.mountPointOf(this).offset;
        Vector3d way = Math.hypot(at.x, at.z) > SIDE_JOINT ? new Vector3d(at.x, 0, at.z) : new Vector3d(0, 1, 0);
        body.stack.part(body.stack.part(index).holder()).turn().transform(way);
        RocketBody off = body.split(index, attributes.separationImpulse, way);
        airfall.part(root.airfall, this, (ServerLevel) level());
        VehicleHarness.detach(this, false);
        throttle = root.throttle;
        turn.set(root.turn);
        entityData.set(LAUNCHED, root.launched());
        root.moving(body);
        moving(off);
    }

    private Stack stack(List<RocketVehicle> all) {
        Stack stack = new Stack(stage);
        Quaternionf turned = new Quaternionf();
        for (int i = 1; i < all.size(); i++) {
            RocketVehicle part = all.get(i);
            MountPointInfo joint = VehicleHarness.mountPointOf(part);
            DeckFrame.fromEulerYXZ(joint.yaw, joint.pitch, joint.roll, turned);
            stack.join(part.stage, all.indexOf((RocketVehicle) VehicleHarness.carrierOf(part)),
                    new Vector3d(joint.offset.x, joint.offset.y, joint.offset.z), new Quaterniond(turned));
        }
        for (int i = 0; i < all.size(); i++) {
            stack.part(i).fuel(all.get(i).fuel);
            stack.part(i).lit = all.get(i).lit();
        }
        // After the rockets: their indices are the stack's.
        for (int i = 0; i < all.size(); i++) {
            for (AbstractVehicle held : all.get(i).harnessedVehicles()) {
                if (held instanceof SatelliteVehicle && VehicleHarness.isMounted(held)) {
                    MountPointInfo joint = VehicleHarness.mountPointOf(held);
                    stack.join(new Stage("cargo", held.unladenMass(), 0, CARGO_LENGTH, CARGO_RADIUS, 0, 0, 0, 0), i,
                            new Vector3d(joint.offset.x, joint.offset.y, joint.offset.z), new Quaterniond());
                }
            }
        }
        stack.weigh();
        return stack;
    }

    private RocketBody body(Stack stack) {
        RocketBody body = new RocketBody(stack);
        body.position.set(getX(), getY(), getZ());
        body.rotation.set(rotYXZ());
        Vec3 way = getDeltaMovement();
        body.velocity.set(way.x, way.y, way.z).mul(20);
        body.spin.set(physicsEngine.angularVelocity).mul(20);
        return body;
    }

    private void moving(RocketBody body) {
        setDeltaMovement(body.velocity.x / 20, body.velocity.y / 20, body.velocity.z / 20);
        physicsEngine.angularVelocity.set(body.spin.x / 20, body.spin.y / 20, body.spin.z / 20);
        physicsEngine.mass = (float) body.stack.mass();
        holdAwake();
    }

    private double air() {
        return SEA_LEVEL_AIR * surroundings().air(position());
    }

    public Surroundings surroundings() {
        return Surroundings.of(level());
    }

    /** Blocks over the ground's zero. */
    public double height() {
        return surroundings().height(position());
    }

    /** m/s away from the ground. */
    public double climb() {
        return entityData.get(CLIMB);
    }

    /** m/s along the ground. */
    public double flat() {
        return entityData.get(FLAT);
    }

    // Client positions glide to reports that come unevenly: no speed from them.
    private void clock() {
        Vec3 step = getDeltaMovement().scale(20);
        Vec3 up = up();
        double climb = step.dot(up);
        entityData.set(CLIMB, (float) climb);
        entityData.set(FLAT, (float) step.subtract(up.scale(climb)).length());
    }

    /** Away from the ground. */
    public Vec3 up() {
        return surroundings().up(position());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BURN, 0F);
        builder.define(PRESSES, 0);
        builder.define(THROTTLE, 1F);
        builder.define(CLIMB, 0F);
        builder.define(FLAT, 0F);
        builder.define(TANK, 0F);
        builder.define(FUEL, 100);
        builder.define(LAUNCHED, 0L);
        builder.define(TETHERS, Nbt.tag());
    }

    /** Both sides; not to be edited in place. */
    public CompoundTag tethers() {
        return entityData.get(TETHERS);
    }

    public void tethers(CompoundTag tethers) {
        entityData.set(TETHERS, tethers);
    }

    @Override
    protected Vec3 tickMove() {
        flying = null;
        if (!level().isClientSide()) {
            engines();
        }
        return Vec3.ZERO;
    }

    /** The controls, then the engines of the whole rocket; clamped, fuel burns and nothing moves. */
    private void engines() {
        RocketVehicle helm = helm();
        if (helm != null) {
            ControlUnit keys = helm.controlUnit;
            turn.set(PITCH_RATE * axis(keys.forward, keys.backward), ROLL_RATE * axis(keys.leftYaw, keys.rightYaw),
                    YAW_RATE * axis(keys.right, keys.left));
            throttle = Math.clamp(throttle + THROTTLE_STEP * axis(keys.up, keys.down), 0, 1);
        }
        List<RocketVehicle> all = stages();
        Stack stack = stack(all);
        flying = stack;
        boolean burning = stack.thrust() * throttle > 0;
        if (clamp != null) {
            if (burning) {
                stack.burn(throttle, DT);
                burnt(all, stack);
            }
        } else if (burning || !onGround()) {
            RocketBody body = body(stack);
            body.accelerate(throttle, turn, air(), DT);
            if (!burning && crewed() && all.size() == 1 && surroundings().space() && getDeltaMovement().dot(up()) >= 0) {
                body.brake(STATION_BRAKE, DT);
            }
            body.burn(throttle, DT);
            burnt(all, stack);
            Vec3 way = new Vec3(body.velocity.x, body.velocity.y, body.velocity.z).scale(DT);
            setDeltaMovement(way);
            physicsEngine.angularVelocity.set(body.spin.x / 20, body.spin.y / 20, body.spin.z / 20);
        }
        double tank = stage.fuelMass() > 0 ? fuel / stage.fuelMass() : 0;
        for (RocketVehicle part : all) {
            part.entityData.set(FUEL, part.hasTank() ? (int) Math.ceil(part.fuel / part.stage.fuelMass() * 100) : 0);
            part.entityData.set(BURN, part.lit() && part.fuel > 0 ? (float) throttle : 0F);
            if (part.lit() && part.stage.fuelMass() > 0) {
                tank = Math.min(tank, part.fuel / part.stage.fuelMass());
            }
        }
        entityData.set(TANK, (float) tank);
        entityData.set(THROTTLE, (float) throttle);
        if (burning) {
            holdAwake();
        }
        physicsEngine.mass = (float) stack.mass();
    }

    private void burnt(List<RocketVehicle> all, Stack stack) {
        double before = fuel;
        for (int i = 0; i < all.size(); i++) {
            all.get(i).fuel = stack.part(i).fuel();
        }
        burntOut |= lit() && before > 0 && fuel <= 0;
    }

    private void held(ServerLevel level) {
        if (isDestroyed() || (level.getGameTime() + getId()) % PAD_CHECK == 0 && level.isLoaded(clamp.pad())
                && !(level.getBlockEntity(clamp.pad()) instanceof Pad.Machine)) {
            unclamp();
            return;
        }
        Vec3 way = clamp.base().subtract(position());
        double off = way.length();
        if (off > 0) {
            setPos(off <= SETTLE ? clamp.base() : position().add(way.scale(SETTLE / off)));
        }
        setXRot(Mth.approach(getXRot(), 0, LEVEL));
        setZRot(Mth.approach(getZRot(), 0, LEVEL));
        setDeltaMovement(Vec3.ZERO);
        physicsEngine.angularVelocity.set(0);
        flying = null;
        if (presses > 0 || helm() != null) {
            engines();
        }
    }

    private static int axis(boolean plus, boolean minus) {
        return (plus ? 1 : 0) - (minus ? 1 : 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) {
            return;
        }
        if (clamp != null) {
            held(level);
        }
        if (holder != null && (level.getGameTime() + getId()) % PAD_CHECK == 0 && level.isLoaded(holder)
                && !(level.getBlockEntity(holder) instanceof Holder by && by.holds(this))) {
            free();
        }
        if (burntOut) {
            burntOut = false;
            cutoff();
        }
        if (!crewed() && !getPassengers().isEmpty() && (isDestroyed() || deskGone(level))) {
            ejectPassengers();
        }
        if (crewed() && launched() != 0 && !onGround() && getDeltaMovement().y < 0 && !surroundings().space()
                && getY() < level.getMaxBuildHeight() + VehicleParachute.stopping(getDeltaMovement().length())
                && !VehicleHarness.isMounted(this) && harnessedVehicles().isEmpty()) {
            parachute().setFitted(true);
        }
        if (!VehicleHarness.isMounted(this)) {
            clock();
        }
        if (launched() != 0 && clamp == null && !VehicleHarness.isMounted(this)) {
            airfall.tick(this, level);
        } else {
            airfall.release(this, level);
        }
    }

    @Override
    protected boolean skipRestingSolve() {
        return airfall.hanging() || super.skipRestingSolve();
    }

    /** Taken down; an unloaded desk stands. */
    private boolean deskGone(ServerLevel level) {
        BlockPos desk = mission.desk();
        return desk != null && level.isLoaded(desk) && !level.getBlockState(desk).is(DeskContent.DESK.get());
    }

    @Override
    public void crossed(Turn turn) {
        super.crossed(turn);
        if (level() instanceof ServerLevel level) {
            airfall.crossed(this, level);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        if (level() instanceof ServerLevel level) {
            airfall.release(this, level);
        }
        super.onRemovedFromLevel();
    }

    @Override
    public void initData() {
        super.initData();
        // Seatless parts stay ordinary vehicles to a hand.
        if (!seats.isEmpty() && !crewed()) {
            setRemote(REMOTE);
        }
    }

    /** Client: flies over chunks the client lacks, where vanilla stops ticking an entity for good. */
    @Override
    public boolean isAlwaysTicking() {
        return level().isClientSide() || root().airfall.aloft();
    }

    /** Aloft its chunk unloads at once: saved only with the server. */
    @Override
    public boolean shouldBeSaved() {
        return super.shouldBeSaved() && !(root().airfall.aloft() && level().getServer().isRunning());
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel level && reason.shouldDestroy() && airfall.aloft()) {
            for (RocketVehicle part : stages()) {
                if (part != this) {
                    part.airfall.part(airfall, part, level);
                }
            }
            SatelliteVehicle satellite = payload();
            if (satellite != null) {
                satellite.drop(airfall);
            }
        }
        super.remove(reason);
    }

    @Override
    public boolean boardsInThirdPerson() {
        return !crewed();
    }

    @Override
    public float seatedPitch(float current) {
        return crewed() ? PANEL_PITCH : current;
    }

    @Override
    public boolean crewReclined() {
        return crewed();
    }

    @Override
    public void onCommand(VehicleCommand command, Player player) {
        if (command instanceof VehicleCommand.Engine) {
            if (player == pilot()) {
                if (clamped()) {
                    player.displayClientMessage(Component.translatable("tips.combinedassault.rocket.clamped"), true);
                }
                stage();
            }
            return;
        }
        super.onCommand(command, player);
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide() && passenger instanceof Player) {
            root().turn.zero();
        }
    }

    @Override
    public void capture(BodyState step, boolean async) {
        super.capture(step, async);
        if (clamp != null) {
            step.inverseMass = 0;
            step.inverseInertia.zero();
            step.acceleration.zero();
            return;
        }
        if (flying == null) {
            return;
        }
        Vector3dc centre = flying.centre();
        step.comLocal.set(centre.x() - centerOffset.x, centre.y() - centerOffset.y, centre.z() - centerOffset.z);
        Vector3f arm = step.entityRotation.transform(new Vector3f(step.comLocal));
        step.comX = step.pivotX + arm.x;
        step.comY = step.pivotY + arm.y;
        step.comZ = step.pivotZ + arm.z;
        step.inverseMass = (float) (1 / flying.mass());
        Matrix3d turned = new Matrix3d().set(step.entityRotation);
        Matrix3d world = turned.mul(flying.inertia(new Matrix3d()).invert(), new Matrix3d()).mul(turned.transpose());
        step.inverseInertia.set((float) world.m00, (float) world.m01, (float) world.m02, (float) world.m10, (float) world.m11,
                (float) world.m12, (float) world.m20, (float) world.m21, (float) world.m22);
        if (flying.thrust() * throttle > 0) {
            step.spinRetention = 1;
        }
    }

    @Override
    public void complete(StepResult step) {
        if (clamp == null) {
            super.complete(step);
        }
    }

    @Override
    public float unladenMass() {
        return super.unladenMass() + (float) (Double.isNaN(fuel) ? 0 : fuel);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putDouble("RocketFuel", fuel);
        tag.putInt("RocketPresses", presses);
        tag.putDouble("RocketThrottle", throttle);
        tag.putLong("RocketLaunched", launched());
        tag.put("RocketMission", mission.save());
        if (clamp != null) {
            CompoundTag held = Nbt.tag();
            held.putLong("pad", clamp.pad().asLong());
            held.putDouble("x", clamp.base().x);
            held.putDouble("y", clamp.base().y);
            held.putDouble("z", clamp.base().z);
            held.putInt("stages", clamp.stages());
            tag.put("RocketClamp", held);
        }
        if (holder != null) {
            tag.putLong("RocketHolder", holder.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        holder = tag.contains("RocketHolder") ? BlockPos.of(tag.getLong("RocketHolder")) : null;
        if (tag.contains("RocketFuel")) {
            fuel = tag.getDouble("RocketFuel");
            presses(tag.getInt("RocketPresses"));
            throttle = tag.getDouble("RocketThrottle");
            entityData.set(THROTTLE, (float) throttle);
            entityData.set(LAUNCHED, tag.getLong("RocketLaunched"));
            mission = Mission.load(tag.getCompound("RocketMission"));
            tanks();
        }
        if (tag.contains("RocketClamp")) {
            CompoundTag held = tag.getCompound("RocketClamp");
            clamp = new Clamp(BlockPos.of(held.getLong("pad")), new Vec3(held.getDouble("x"), held.getDouble("y"), held.getDouble("z")),
                    held.getInt("stages"));
        }
    }

    /** Degrees the nose is off straight up. */
    public double tilt() {
        return Math.toDegrees(Math.acos(Mth.clamp(rotYXZ().transform(new Vector3f(0, 1, 0)).dot(up().toVector3f()), -1, 1)));
    }
}

package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.ballistics.hit.ModelMounts;
import com.wf.combinedassault.pack.IAnimationEntity;
import com.wf.combinedassault.pack.IAnimationInstance;
import com.wf.combinedassault.pack.client.vehicle.SimpleVehicleDisplay;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplay;
import com.wf.combinedassault.rail.RailSounds;
import com.wf.combinedassault.rail.RailTraffic;
import com.wf.combinedassault.rail.client.Straps;
import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.map.Supply;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.rail.train.Trains;
import com.wf.combinedassault.render.animation.context.VehicleContext;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.vehicle.crew.CrewRole;
import com.wf.combinedassault.vehicle.crew.CrewRules;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.audio.api.EngineSound;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.physics.api.BodyState;
import com.wf.wflib.physics.api.StepResult;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** On the track: goes where the rail tick puts it, and lives in the railway's save. Off it: a vehicle like any other. */
public class RailCar extends AbstractVehicle implements IAnimationEntity<AbstractVehicle, VehicleContext<AbstractVehicle>> {

    /** Health one hit must cost to throw a car off the track; a missile on a wagon: 105. */
    private static final float DERAILING = 75;

    private static final EntityDataAccessor<Boolean> RAILED = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> THROTTLE = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> REVERSER = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> TRAIN_BRAKE = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> LOCO_BRAKE = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DIGGING = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> AWAY = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HELD = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PERMITTED = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> BRAKE_PRESSURE = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Byte> COUPLED = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.BYTE);

    /** How far from the track a car may be set down. */
    private static final double SET_DOWN = 2.5;
    /** Ticks a hoist's word lasts: regions tick apart. */
    private static final int HOLD = 3;

    private record Hold(Vec3 at, float yaw, long until) {
    }

    /** Car length without deck, each end; shortest vehicle worth a place on it. */
    private static final double BUFFERS = 0.8, SMALLEST = 4;

    /** Lever travel per tick. */
    private static final float THROTTLE_STEP = 0.025F;
    private static final float BRAKE_STEP = 0.04F;

    private static final EntityDataAccessor<CompoundTag> STRAPS = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Byte> RIDING = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.BYTE);

    private static final EntityDataAccessor<Boolean> COLLECTING = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.BOOLEAN);
    /** Degrees the front and the rear bogie are turned under the car. */
    private static final EntityDataAccessor<Vector3f> BOGIES = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> DOORS = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> BOOM = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> JAWS = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.FLOAT);
    /** Ticks the doors take. */
    private static final int DOOR_TIME = 24;
    /** A hanging car swings about this, below the running surface (tools/internal/model_tram.py PIVOT). */
    private static final Vec3 PIVOT = new Vec3(0, -0.45, 0);
    private static final EntityDataAccessor<Boolean> HORN = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> UNDER_WIRE = SynchedEntityData.defineId(RailCar.class, EntityDataSerializers.BOOLEAN);
    /** Steps of pressure clients are told, bar. */
    private static final float SHOWN = 0.05F;
    /** Ticks a collector takes to rise. */
    private static final int RAISING = 40;
    /** Turns a tick. */
    private static final float DRILL_SPEED = 0.01F;

    private final Riding riding = new Riding(this);
    private final Cradles cradles = new Cradles(this);
    /** Who sat where when the railway put the car away. */
    private final Map<UUID, Integer> places = new HashMap<>();
    private boolean broughtBack;
    CarSpec spec;
    TrackKind kind = TrackKind.RAILS;
    @Nullable
    Supply collector;
    @Nullable
    Boiler boiler;
    private final Bunker bunker = new Bunker(this);
    /** Used while stored; not yet taken from the hold and the tank. */
    private int owedFuel;
    private int owedWater;
    boolean drill;
    boolean flat;
    int drones;
    float wireElevation = 90;
    @Nullable
    SoundSpec horn;
    List<Vec3> fluidPorts = List.of();
    @Nullable
    Vec3 chargeContact;
    /** Until this tick the battery counts as cargo. */
    private int plugged;
    private float turnSpeed;
    private float turned;
    private float turnedBefore;
    private float raised;
    private float raisedBefore;
    private float doors;
    private float doorsBefore;
    @Nullable
    Erector erector;
    private float boom;
    private float boomBefore;
    private float jaws;
    private float jawsBefore;
    private final Vector3f bogies = new Vector3f();
    private final Vector3f bogiesBefore = new Vector3f();
    private boolean atStop;
    /** Its place on the track in the last tick. */
    @Nullable
    private Vec3 stood;
    private double rolled;
    private double rolledBefore;
    private final Exhaust exhaust = new Exhaust(this);
    private CarAudio audio;
    private boolean seekTrack;
    /** Asked off the track; its place is stale until the railway has heard. */
    private volatile boolean leaving;
    private boolean bumping;
    private int wreckAge;
    private boolean stored;
    private boolean reverserHeld;
    private boolean automatic;
    private double fill = Double.NaN;
    private long tickedAt;
    private IAnimationInstance<VehicleContext<AbstractVehicle>> animationInstance;

    @Nullable
    private volatile Hold hold;

    public RailCar(EntityType<? extends AbstractVehicle> type, Level level) {
        super(type, level);
    }

    void seekTrack() {
        seekTrack = true;
    }

    public CarSpec spec() {
        return spec;
    }

    public boolean isDrill() {
        return drill;
    }

    public int drones() {
        return drones;
    }

    @Override
    public int dronesAboard() {
        return drones - entityData.get(AWAY);
    }

    @Override
    public boolean underWire() {
        return entityData.get(UNDER_WIRE);
    }

    /** Weapons come down at their own pace. */
    private void clearWire() {
        for (PartUnit<?> part : getPartUnits()) {
            if (part instanceof WeaponUnit weapon) {
                float highest = weapon.getData().getRotInfo().xRotMin;
                if (!underWire()) {
                    weapon.xRotMin = highest;
                } else if (-wireElevation > highest) {
                    weapon.xRotMin = Mth.approach(Math.max(weapon.xRotMin, Math.min(weapon.getXRot(), -wireElevation)), -wireElevation, weapon.xRotSpeed);
                }
            }
        }
    }

    private void underWire(boolean under) {
        if (under && !underWire() && wireElevation < 90) {
            for (Entity rider : getPassengers()) {
                if (rider instanceof ServerPlayer player) {
                    player.displayClientMessage(Component.translatable("rail.combinedassault.under_wire", Math.round(wireElevation)), true);
                }
            }
        }
        entityData.set(UNDER_WIRE, under);
    }

    /** Null in a car without a boom. */
    @Nullable
    public Erector erector() {
        return erector;
    }

    @Override
    public float boomAngle(float partialTick) {
        return Mth.lerp(partialTick, boomBefore, boom);
    }

    /** Client: {@link Erector#jaws}. */
    @Override
    public float erectorJaws(float partialTick) {
        return Mth.lerp(partialTick, jawsBefore, jaws);
    }

    public boolean isLocomotive() {
        return spec != null && spec.startTraction() > 0;
    }

    @Override
    public boolean isRailed() {
        return entityData.get(RAILED);
    }

    /** Off the track in a hoist, met but not moved. */
    public boolean isHeld() {
        return entityData.get(HELD);
    }

    /** Server, every tick of the hoist; without it the car is loose again. */
    public void hold(Vec3 at, float yaw) {
        hold = new Hold(at, yaw, level().getGameTime() + HOLD);
    }

    public float throttle() {
        return entityData.get(THROTTLE);
    }

    /** -1 back, 0 neutral, 1 forward. */
    public int reverser() {
        return entityData.get(REVERSER);
    }

    public float trainBrake() {
        return entityData.get(TRAIN_BRAKE);
    }

    public float locoBrake() {
        return entityData.get(LOCO_BRAKE);
    }

    /** Toward the car's front, m/s. */
    public float railSpeed() {
        return entityData.get(SPEED);
    }

    /** What the track ahead allows, m/s; infinite when it does not limit. */
    public float permitted() {
        return entityData.get(PERMITTED);
    }

    public boolean overspeed() {
        return Math.abs(railSpeed()) > permitted();
    }

    public boolean blowsHorn() {
        return entityData.get(HORN);
    }

    public boolean isDigging() {
        return entityData.get(DIGGING);
    }

    public float brakePressure() {
        return entityData.get(BRAKE_PRESSURE);
    }

    public boolean coupled(boolean front) {
        return (entityData.get(COUPLED) & (front ? 1 : 2)) != 0;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(RAILED, false);
        builder.define(HELD, false);
        builder.define(THROTTLE, 0F);
        builder.define(REVERSER, 0);
        builder.define(TRAIN_BRAKE, 1F);
        builder.define(LOCO_BRAKE, 1F);
        builder.define(SPEED, 0F);
        builder.define(DIGGING, false);
        builder.define(AWAY, 0);
        builder.define(PERMITTED, Float.POSITIVE_INFINITY);
        builder.define(BRAKE_PRESSURE, 0F);
        builder.define(COUPLED, (byte) 0);
        builder.define(RIDING, (byte) 0);
        builder.define(STRAPS, new CompoundTag());
        builder.define(COLLECTING, false);
        builder.define(UNDER_WIRE, false);
        builder.define(HORN, false);
        builder.define(BOGIES, new Vector3f());
        builder.define(DOORS, false);
        builder.define(BOOM, 0F);
        builder.define(JAWS, 0F);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Reverser", reverser());
        riding.save(tag);
        if (boiler != null) {
            tag.put("Boiler", boiler.save());
        }
        if (erector != null) {
            erector.save(tag);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(REVERSER, Mth.clamp(Nbt.getInt(tag, "Reverser"), -1, 1));
        riding.load(tag);
        if (erector != null) {
            erector.load(tag);
            entityData.set(BOOM, erector.angle());
            entityData.set(JAWS, erector.jaws());
        }
        if (boiler != null) {
            CompoundTag saved = Nbt.getCompound(tag, "Boiler");
            boiler.load(saved);
            owedFuel = saved.getInt("usedFuel");
            owedWater = saved.getInt("usedWater");
        }
        broughtBack = Nbt.contains(tag, "Places");
        for (Tag entry : Nbt.getList(tag, "Places", Tag.TAG_COMPOUND)) {
            CompoundTag place = (CompoundTag) entry;
            places.put(Nbt.getUUID(place, "rider"), place.getInt("seat"));
        }
    }

    /** The railway's save holds it while it is on the track. */
    @Override
    public boolean shouldBeSaved() {
        return !isRailed() && super.shouldBeSaved();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        float before = getHealth();
        boolean hurt = super.hurt(source, amount);
        if (isRailed() && level() instanceof ServerLevel level && (isDestroyed() || !bumping && before - getHealth() > DERAILING)) {
            leave(RailTraffic.of(level));
        }
        return hurt;
    }

    void leave(RailTraffic traffic) {
        leaving = true;
        traffic.ask(rail -> rail.trains().derail(getUUID()));
    }

    /** On the track it is met, not moved. */
    @Override
    public void capture(BodyState step, boolean async) {
        super.capture(step, async);
        if (isRailed() || isHeld()) {
            step.inverseMass = 0;
            step.inverseInertia.zero();
            step.acceleration.zero();
        } else {
            step.spinRetention = airSpinRetention();
        }
    }

    @Override
    public void complete(StepResult step) {
        if (!isRailed() && !isHeld()) {
            super.complete(step);
        }
    }

    @Override
    protected void tickPosAndRot() {
        super.tickPosAndRot();
        clearWire();
        if (!(level() instanceof ServerLevel level)) {
            turnSpeed = Mth.approach(turnSpeed, entityData.get(DIGGING) ? DRILL_SPEED : 0, DRILL_SPEED / 40);
            turnedBefore = turned;
            turned += turnSpeed;
            raisedBefore = raised;
            rolledBefore = rolled;
            rolled += railSpeed() / 20;
            if (boiler != null && isRailed()) {
                exhaust.tick();
            }
            Straps.tick(this);
            raised = Mth.approach(raised, entityData.get(COLLECTING) ? 1 : 0, 1F / RAISING);
            doorsBefore = doors;
            doors = Mth.approach(doors, doorsOpen() ? 1 : 0, 1F / DOOR_TIME);
            bogiesBefore.set(bogies);
            bogies.lerp(entityData.get(BOGIES), 0.4F);
            boomBefore = boom;
            boom = entityData.get(BOOM);
            jawsBefore = jaws;
            jaws = entityData.get(JAWS);
            return;
        }
        RailTraffic traffic = RailTraffic.of(level);
        tickedAt = level.getGameTime();
        entityData.set(RIDING, riding.tick(level));
        entityData.set(STRAPS, riding.straps());
        if (erector != null) {
            erector.tick();
            entityData.set(BOOM, erector.angle());
            entityData.set(JAWS, erector.jaws());
        }
        if (seekTrack && spec != null) {
            seekTrack = false;
            Vec3 at = position();
            double heading = trackHeading();
            double load = hauled();
            traffic.ask(rail -> rail.board(this, load, at, heading, SET_DOWN));
        }
        RailTraffic.Place place = traffic.place(getUUID());
        if (place == null) {
            leaving = false;
            stood = null;
            entityData.set(RAILED, false);
            entityData.set(COLLECTING, false);
            underWire(false);
            entityData.set(COUPLED, (byte) traffic.dragging(getUUID()));
            entityData.set(SPEED, 0F);
            entityData.set(DIGGING, false);
            entityData.set(AWAY, 0);
            entityData.set(PERMITTED, Float.POSITIVE_INFINITY);
            boolean held = hold != null && level.getGameTime() <= hold.until;
            entityData.set(HELD, held);
            if (held) {
                setDeltaMovement(hold.at.subtract(position()));
                setPos(hold.at);
                setYRot(hold.yaw);
                setXRot(0);
                setZRot(0);
                physicsEngine.angularVelocity.set(0);
                return;
            }
            wrecked(traffic);
            return;
        }
        Vec3 stands = new Vec3(place.x(), place.y(), place.z());
        double moved = stood != null ? stood.distanceTo(stands) : 0;
        stood = stands;
        stand(place);
        riding.slide(place);
        setDeltaMovement(place.vx(), place.vy(), place.vz());
        entityData.set(RAILED, true);
        entityData.set(HELD, false);
        entityData.set(COLLECTING, traffic.collecting.contains(getUUID()));
        underWire(place.underWire());
        Integer granted = traffic.granted.remove(getUUID());
        if (granted != null) {
            addCharge(granted);
        }
        physicsEngine.angularVelocity.set(0);
        entityData.set(SPEED, (float) place.speed());
        entityData.set(BOGIES, new Vector3f(place.frontBogie(), place.rearBogie(), 0));
        boolean stop = traffic.atStop.contains(getUUID());
        if (place.speed() != 0) {
            openDoors(false);
        } else if (stop != atStop) {
            openDoors(stop);
        }
        atStop = stop;
        entityData.set(DIGGING, traffic.digging.contains(getUUID()));
        entityData.set(AWAY, Math.min(drones, traffic.away.getOrDefault(getUUID(), 0)));
        entityData.set(PERMITTED, (float) place.permitted());
        entityData.set(BRAKE_PRESSURE, (float) place.brake());
        entityData.set(COUPLED, (byte) ((place.coupledFront() ? 1 : 0) | (place.coupledRear() ? 2 : 0) | traffic.dragging(getUUID())));
        drive(traffic.automatic(getUUID()));
        if (!leaving) {
            Ram.sweep(level, this, place, moved);
        }
        if (!leaving) {
            Obstacles.sweep(level, this, traffic, place, moved);
        }
        float output = boiler != null ? steam() : hasPower() ? getPower() / 100 : 0;
        traffic.order(this, new RailTraffic.Order(driver() != null, throttle(), reverser(), trainBrake(), locoBrake(),
                controlUnit.functionalRight, output, hauled(), fill(), wants()));
    }

    public double trackHeading() {
        return Math.toRadians(getYRot() + 90);
    }

    private void stand(RailTraffic.Place at) {
        setPos(at.x(), at.y(), at.z());
        setYRot(at.yaw());
        setXRot(at.pitch());
        setZRot(at.roll());
        if (kind == TrackKind.MONORAIL) {
            setPos(position().add(position().add(PIVOT)).subtract(TowLinks.worldPoint(this, PIVOT)));
        }
    }

    public TrackKind kind() {
        return kind;
    }

    public boolean doorsOpen() {
        return entityData.get(DOORS);
    }

    boolean hasDoors() {
        return interactions().stream().anyMatch(i -> i.actions().stream().anyMatch(DoorAction.class::isInstance));
    }

    void openDoors(boolean open) {
        entityData.set(DOORS, open);
    }

    private void wrecked(RailTraffic traffic) {
        RailTraffic.Throw thrown = traffic.thrown(getUUID());
        wreckAge++;
        if (thrown != null) {
            wreckAge = 0;
            stand(thrown.from());
            setDeltaMovement(thrown.velocity().x, thrown.velocity().y, thrown.velocity().z);
            physicsEngine.angularVelocity.set(thrown.spin());
        }
        RailTraffic.Pull pull = traffic.pulled(getUUID());
        if (pull != null) {
            setDeltaMovement(getDeltaMovement().add(pull.velocity().x, pull.velocity().y, pull.velocity().z));
            physicsEngine.angularVelocity.add((float) pull.spin().x, (float) pull.spin().y, (float) pull.spin().z);
            holdAwake();
        }
        if (traffic.dragging(getUUID()) == 0) {
            return;
        }
        // Zero until the first step off the track: no turning by the couplers for that tick.
        Matrix3d inverseInertia = new Matrix3d(bodyState().inverseInertia);
        Vec3 pivot = position().add(centerOffset);
        Vector3d centre = new Vector3d(rotYXZ().transform(new Vector3f(bodyState().comLocal))).add(pivot.x, pivot.y, pivot.z);
        Vec3 way = getDeltaMovement();
        traffic.loose(new RailTraffic.Loose(this, wreckAge, coupler(1), coupler(-1), centre, new Vector3d(way.x, way.y, way.z),
                new Vector3d(physicsEngine.angularVelocity), 1 / physicsEngine.mass, inverseInertia));
    }

    private Vector3d coupler(int end) {
        Vec3 at = TowLinks.worldPoint(this, new Vec3(0, RailTraffic.COUPLER, end * spec.length() / 2));
        return new Vector3d(at.x, at.y, at.z);
    }

    private int tankMb() {
        IFluidHandler tank = cargoTank();
        return tank == null ? 0 : tank.getFluidInTank(0).getAmount();
    }

    public double length() {
        return spec.length();
    }

    /** Vehicles are strapped on its deck. */
    public boolean flat() {
        return flat;
    }

    /** Free stretches of a flat car's deck: from, to, m off its middle along {@code way}, a unit vector along the car. */
    public List<double[]> room(Vec3 way) {
        List<double[]> taken = new ArrayList<>();
        for (AbstractVehicle vehicle : harnessedVehicles()) {
            double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
            for (OBB box : vehicle.getOBBs()) {
                for (Vector3f corner : box.getVertices()) {
                    double at = new Vec3(corner).subtract(position()).dot(way);
                    low = Math.min(low, at);
                    high = Math.max(high, at);
                }
            }
            taken.add(new double[]{low, high});
        }
        taken.sort(Comparator.comparingDouble(stretch -> stretch[0]));
        List<double[]> free = new ArrayList<>();
        double half = length() / 2 - BUFFERS, from = -half;
        for (double[] stretch : taken) {
            if (stretch[0] > from) {
                free.add(new double[]{from, Math.min(stretch[0], half)});
            }
            from = Math.max(from, stretch[1]);
        }
        if (from < half) {
            free.add(new double[]{from, half});
        }
        return free;
    }

    /** Of the deck; 1: no room for another car. */
    private double decked() {
        double free = 0, longest = 0;
        for (double[] stretch : room(new Vec3(rotYXZ().transform(new Vector3f(0, 0, 1))))) {
            free += stretch[1] - stretch[0];
            longest = Math.max(longest, stretch[1] - stretch[0]);
        }
        return longest < SMALLEST ? 1 : 1 - free / (length() - 2 * BUFFERS);
    }

    /** Couplings for a filling station, world. */
    public List<Vec3> fluidPorts(float partial) {
        Vec3 pivot = getPosition(partial).add(centerOffset);
        return fluidPorts.stream().map(at -> pivot.add(new Vec3(rotYXZ(partial).transform(at.toVector3f())))).toList();
    }

    /** Where a charging station's arm lands, world; null: has none. */
    @Nullable
    public Vec3 chargeContact() {
        return chargeContact == null ? null : position().add(centerOffset).add(new Vec3(rotYXZ().transform(chargeContact.toVector3f())));
    }

    /** A charging station's arm is on it: a train waiting to be full waits for the battery. */
    public void plugged() {
        plugged = tickCount + 2;
    }

    /** World height a load dropped in from above lands on. */
    public double cargoSurface() {
        if (cargoFills.isEmpty()) {
            return getBoundingBox().maxY;
        }
        ModelMounts.Mount area = cargoFills.getFirst();
        return getY() + area.origin().y + (getContainerFillRate() - 0.5) * area.scale().y;
    }

    /** kg; a mB weighs as much as water. */
    public double hauled() {
        return cargoMass() + tankMb() + cradles.kilograms();
    }

    private double fill() {
        if (tickCount < plugged) {
            return rawEnergy() / maxEnergy();
        }
        if (cradles.any()) {
            return cradles.fill();
        }
        if (erector != null) {
            return erector.loaded() ? 1 : 0;
        }
        if (flat) {
            return decked();
        }
        if (tickCount % 5 == 0 || Double.isNaN(fill)) {
            int slots = getContainerSize();
            double sum = 0;
            for (int i = 0; i < getContainerSize(); i++) {
                ItemStack stack = getItem(i);
                sum += stack.isEmpty() ? 0 : (double) stack.getCount() / stack.getMaxStackSize();
            }
            IFluidHandler tank = cargoTank();
            if (tank != null) {
                sum += (double) tankMb() / tank.getTankCapacity(0);
                slots++;
            }
            fill = slots == 0 ? Double.NaN : sum / slots;
        }
        return fill;
    }

    /** One tick of the boiler; share of full traction. */
    private float steam() {
        if (freeEnergy()) {
            return 1;
        }
        while (owedFuel > 0) {
            int ticks = bunker.fuel();
            owedFuel = ticks == 0 ? 0 : owedFuel - ticks;
        }
        if (owedWater > 0) {
            bunker.water(Math.min(owedWater, bunker.waterLeft()));
            owedWater = 0;
        }
        if (Math.abs(rawEnergy() - boiler.pressure()) > SHOWN * 1.5F) {
            boiler.setPressure(rawEnergy());
        }
        boiler.tick(isEngineOn(), throttle(), bunker);
        if (Math.abs(rawEnergy() - boiler.pressure()) > SHOWN) {
            setEnergy(boiler.pressure());
        }
        return boiler.output();
    }

    @Override
    public float burnPerTick() {
        return super.burnPerTick() * Engine.share(throttle());
    }

    public Engine engine() {
        IEnergyStorage battery = battery();
        return new Engine(freeEnergy() ? 0 : super.burnPerTick(), maxEnergy(),
                battery == null ? 0 : Math.round(battery.getMaxEnergyStored() / maxEnergy()), battery == null ? null : collector);
    }

    /** FE it would take from the track now. */
    private int wants() {
        IEnergyStorage battery = collector == null ? null : battery();
        return battery == null ? 0 : battery.receiveEnergy(Integer.MAX_VALUE, true);
    }

    @Nullable
    private IEnergyStorage battery() {
        return isElectric() ? getCapability(Capabilities.EnergyStorage.ENTITY, null) : null;
    }

    /** {@code ticks} of charging with up to {@code offered} FE; the FE taken. */
    public int charge(int offered, int ticks) {
        IEnergyStorage battery = battery();
        int taken = 0;
        for (int i = 0; battery != null && i < ticks; i++) {
            taken += battery.receiveEnergy(offered - taken, false);
        }
        return taken;
    }

    @Override
    public double rolled(float partialTick) {
        return Mth.lerp(partialTick, rolledBefore, rolled);
    }

    @Override
    public float drillTurned(float partialTick) {
        return Mth.lerp(partialTick, turnedBefore, turned);
    }

    @Override
    public float collectorRaised(float partialTick) {
        return Mth.lerp(partialTick, raisedBefore, raised);
    }

    @Override
    public float doorsOpened(float partialTick) {
        return Mth.lerp(partialTick, doorsBefore, doors);
    }

    @Override
    public float bogieTurned(int bogie, float partialTick) {
        return Mth.lerp(partialTick, bogiesBefore.get(bogie), bogies.get(bogie));
    }

    /** Null in a car without a driver's seat, whoever is aboard. */
    @Nullable
    public LivingEntity driver() {
        return seats.stream().anyMatch(seat -> CrewRules.roles(seat).contains(CrewRole.DRIVER)) ? getDriver() : null;
    }

    private void drive(@Nullable Double schedule) {
        entityData.set(HORN, driver() != null && controlUnit.functionalLeft);
        if (driver() == null) {
            controlUnit.reset();
            if (isLocomotive() && (schedule != null) != automatic) {
                toggleEngine(schedule != null);
                automatic = isEngineOn();
            }
            entityData.set(THROTTLE, schedule == null ? 0F : schedule.floatValue());
            entityData.set(TRAIN_BRAKE, 1F);
            entityData.set(LOCO_BRAKE, 1F);
            return;
        }
        automatic = false;
        move(THROTTLE, controlUnit.forward, controlUnit.backward, THROTTLE_STEP);
        move(TRAIN_BRAKE, controlUnit.up, controlUnit.down, BRAKE_STEP);
        move(LOCO_BRAKE, controlUnit.right, controlUnit.left, BRAKE_STEP);
        int turn = (controlUnit.functionalUp ? 1 : 0) - (controlUnit.functionalDown ? 1 : 0);
        if (turn != 0 && !reverserHeld && throttle() == 0 && railSpeed() == 0) {
            entityData.set(REVERSER, Mth.clamp(reverser() + turn, -1, 1));
        }
        reverserHeld = turn != 0;
    }

    private void move(EntityDataAccessor<Float> lever, boolean more, boolean less, float step) {
        float to = entityData.get(lever) + (more ? step : 0) - (less ? step : 0);
        entityData.set(lever, Mth.clamp(Math.round(to / step) * step, 0, 1));
    }

    /** Against a buffer stop, whose rams take {@link Trains#JOLT} without harm. */
    public void bumped(ServerLevel level, Trains.Bump bump) {
        RailSounds.at(level, position(), RailSounds.BUFFER.withVolume((float) Math.clamp(bump.lost() / 3, 0.2, 1)));
        if (bump.lost() > Trains.JOLT) {
            bumping = true;
            Ram.crumple(level, this, bump.lost() - Trains.JOLT, bump.speed());
            bumping = false;
        }
    }

    /** Main thread: stands in a chunk whose entities stopped ticking. */
    public boolean leftBehind(ServerLevel level) {
        return level.getGameTime() - tickedAt > 5 && !level.isPositionEntityTicking(blockPosition());
    }

    @Override
    public int getContainerSize() {
        return cradles.any() ? cradles.size() : super.getContainerSize();
    }

    /** Cradles load by hand at the cradle: no menu. */
    @Override
    public boolean hasContainer() {
        return !cradles.any() && super.hasContainer();
    }

    @Override
    public boolean holdsItems() {
        return super.holdsItems() || cradles.fill() > 0;
    }

    @Override
    public boolean isEmpty() {
        return !holdsItems();
    }

    @Override
    public ItemStack getItem(int slot) {
        return cradles.any() ? cradles.get(slot) : super.getItem(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        return cradles.any() ? count > 0 ? cradles.take(slot) : ItemStack.EMPTY : super.removeItem(slot, count);
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return cradles.any() ? cradles.take(slot) : super.removeItemNoUpdate(slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (cradles.any()) {
            cradles.set(slot, stack);
        } else {
            super.setItem(slot, stack);
        }
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return cradles.any() ? cradles.takes(slot, stack) : super.canPlaceItem(slot, stack);
    }

    @Override
    public int getMaxStackSize() {
        return cradles.any() ? 1 : super.getMaxStackSize();
    }

    /** With all that rides on it. */
    public CompoundTag stow() {
        CompoundTag tag = Riding.snapshot(this);
        riding.store(tag);
        ListTag seated = new ListTag();
        for (Entity rider : getPassengers()) {
            for (int i = 0; i < seats.size(); i++) {
                if (seats.get(i).passengerId == rider.getId()) {
                    CompoundTag place = new CompoundTag();
                    Nbt.putUUID(place, "rider", rider.getUUID());
                    place.putInt("seat", i);
                    seated.add(place);
                }
            }
        }
        tag.put("Places", seated);
        if (boiler != null) {
            CompoundTag stores = Nbt.getCompound(tag, "Boiler");
            stores.putInt("fuel", bunker.fuelLeft());
            stores.putInt("water", bunker.waterLeft());
            tag.put("Boiler", stores);
        }
        return tag;
    }

    @Override
    protected boolean keepsRiders() {
        return broughtBack;
    }

    @Override
    public void onEnterVehicle(LivingEntity rider) {
        Integer place = places.remove(rider.getUUID());
        if (place != null) {
            requestedSeat = place;
        }
        super.onEnterVehicle(rider);
        requestedSeat = -1;
    }

    /** Client: {@link Riding#straps}. */
    public CompoundTag straps() {
        return entityData.get(STRAPS);
    }

    @Override
    public float lever(String name) {
        return switch (name) {
            case "rail_throttle" -> throttle();
            case "rail_train_brake" -> trainBrake();
            case "rail_loco_brake" -> locoBrake();
            case "rail_reverser" -> reverser();
            default -> Float.NaN;
        };
    }

    /** Any of the {@link Riding} flags. */
    boolean carries(int flags) {
        return (entityData.get(RIDING) & flags) != 0;
    }

    /** What stands on it, and on that. */
    List<AbstractVehicle> aboard() {
        return riding.aboard();
    }

    public void strap(boolean on) {
        if (on) {
            riding.strap();
        } else {
            riding.release();
        }
    }

    /** The train stands before track one of its cars cannot take. */
    public void refused(Trains.Refusal why) {
        if (getDriver() instanceof ServerPlayer driver) {
            driver.displayClientMessage(Component.translatable("rail.combinedassault." + why.name().toLowerCase(Locale.ROOT)), true);
        }
    }

    /** The railway keeps the car from here on; this entity goes. */
    public void store() {
        stored = true;
        riding.discard();
        Riding.clear(this);
        discard();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!stored && reason.shouldDestroy() && level() instanceof ServerLevel level) {
            RailTraffic.of(level).ask(rail -> rail.lost(getUUID()));
        }
        if (!stored && !reason.shouldDestroy() && isRailed() && level() instanceof ServerLevel level) {
            stored = true;
            CompoundTag tag = stow();
            Engine engine = engine();
            RailTraffic.of(level).ask(rail -> rail.away(getUUID(), tag, engine));
            riding.discard();
        }
        super.remove(reason);
    }

    @Override
    protected Vec3 tickMove() {
        return Vec3.ZERO;
    }

    @Override
    protected void tickEngineSpeed() {
        super.tickEngineSpeed();
        if (hasPower() && getEngineSpeed() >= 60) {
            setEngineSpeed(Mth.clamp(Mth.approach(getEngineSpeed(), 60 + 40 * throttle(), 1), 60, 100));
        }
    }

    @Override
    public float audioInput(EngineSound.Input input) {
        if (input == EngineSound.Input.SPEED && spec != null) {
            return (float) (Math.abs(railSpeed()) / spec.maxSpeed());
        }
        return super.audioInput(input);
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    protected void tickSound() {
        super.tickSound();
        if (spec == null) {
            return;
        }
        if (audio == null) {
            audio = new CarAudio(this);
        }
        audio.tick();
    }

    @Override
    public void shoot(int partUnitIndex, int weaponIndex, List<AimContext> aimContexts, @Nullable LivingEntity operator) {
        if (partUnits.get(partUnitIndex) instanceof WeaponUnit weaponUnit) {
            weaponUnit.shoot(weaponIndex, aimContexts, operator);
        }
    }

    @Override
    public IAnimationInstance<VehicleContext<AbstractVehicle>> getAnimationInstance() {
        return animationInstance;
    }

    @Override
    public void initDisplayData(VehicleDisplay<?, ?> display) {
        super.initDisplayData(display);
        if (display instanceof SimpleVehicleDisplay simple) {
            animationInstance = simple.createAnimationInstance(this);
        }
    }
}

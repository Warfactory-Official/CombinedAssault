package com.wf.combinedassault.walker;

import com.wf.combinedassault.dynamics.PhysicsEngine;
import com.wf.combinedassault.dynamics.part.SuspensionUnit;
import com.wf.combinedassault.pack.IAnimationEntity;
import com.wf.combinedassault.pack.IAnimationInstance;
import com.wf.combinedassault.pack.client.vehicle.SimpleVehicleDisplay;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplay;
import com.wf.combinedassault.render.animation.context.VehicleContext;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.GroundVehicle;
import com.wf.combinedassault.vehicle.remote.Mobility;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import com.wf.wflib.core.api.Turn;

/** Legged vehicle. */
public class WalkerVehicle extends GroundVehicle implements IAnimationEntity<AbstractVehicle, VehicleContext<AbstractVehicle>> {
    private static final float HEADING = 0.1f, MAX_HEADING = 0.02f;
    private static final int FOOTHOLDS = 8;
    private static final EntityDataAccessor<Float> FORWARD_SPEED = SynchedEntityData.defineId(WalkerVehicle.class, EntityDataSerializers.FLOAT);
    /** Every leg off the ground this long => falling: feet follow the body. */
    private static final int FALL_TICKS = 5;
    private static final double POSTURE_RATE = 0.06, POSTURE_EASE = 0.008;
    /** Shares of the crouch where steps begin to shorten, and where none are left. */
    private static final double CRAWL = 0.35, SQUAT = 0.8;
    /** Vigour left with the legs stretched. */
    private static final double STRETCHED = 0.65;
    /** Share of the way to the ground per tick: knees give way, then push up. */
    private static final double COLLAPSE = 0.12, RISE = 0.025;
    /** Ticks a corrected height outlasts its reason: no nodding from tread to tread. */
    private static final int HOLD_HEIGHT = 30;
    /** Shares of the way per tick: down with no driver, up with one. */
    private static final double PARK = 0.02, UNPARK = 0.025;
    /** Share of {@link #parked} below which folded feet step out again. */
    private static final double UNFOLD = 0.3;
    private static final double MIN_CENTRE = 0.5;
    /** Recoil kept off the body by a full brace; shares of the crouch where the brace starts and is full. */
    private static final double DUG_IN = 0.75, HALF_DOWN = 0.5, NEARLY_DOWN = 0.9;
    /** Righting per rad of error, spin shed per tick, most it can turn per tick: rad/tick. */
    private static final float RIGHTING = 0.05f, SPIN_SHED = 0.25f, MAX_RIGHTING = 0.035f;
    /** Quad sinks to SPREAD_DROP * spread - FOLDED: lower over a foot still out => knee above the hip. */
    private static final double SPREAD_DROP = 2, FOLDED = 3.25, SINK = 0.08;
    /** Vigour while it waits for them. */
    private static final double GATHERING = 0.1;
    private static final float LEVEL = 0.985f;
    /** On its feet: braking on two of them, steep hills. */
    private static final float FIRM_RIGHTING = 0.2f, FIRM_SHED = 0.55f, MAX_FIRM = 0.06f, FIRM_HEADING = 0.3f, MAX_FIRM_HEADING = 0.05f;
    private static final float BALANCE = 0.15f, BALANCE_SHED = 0.45f, MAX_BALANCE = 0.1f;
    /** Sinking struts carry too little to hold the nose up against the brakes, blocks/tick. */
    private static final double LEVELLING = 0.005;
    /** Tilt off the wanted one, rad: full pace below, none above. */
    private static final double ON = 0.2, OFF = 0.45;
    /** cos 75 deg: past it the legs reach nothing. */
    private static final float LOST = 0.2588f;

    private WalkerPojo.Attributes attributes;
    @Nullable
    private Gait gait;
    /** Heading held on a slope while nobody turns: hillside contact adds up to 50 degrees over a climb. */
    private float course;
    /** Server: arrived ahead of their input. */
    private final ArrayDeque<ClientFootholds> footholds = new ArrayDeque<>();
    /** Client: seq whose footholds went out; replays send nothing. */
    private int footholdsSent = -1;
    @Nullable
    private HullTerrain terrain;
    private float turn;
    /** Body height off its standing one: Space up, Shift down. */
    private double posture;
    private double postureRate;
    /** Height off {@link #posture} the steps ahead take. */
    private double adjusted;
    private int demanded;
    private double height, heightRate;
    private final Stagger stagger = new Stagger();
    /** 0 on its legs .. 1 on its belly after a fall. */
    private double sunk;
    /** 0 standing .. 1 folded down for boarding. */
    private double parked;
    /** Has legs that park elsewhere than at rest. */
    private boolean folds;
    private int falling;
    private IAnimationInstance<VehicleContext<AbstractVehicle>> animationInstance;

    public WalkerVehicle(EntityType<? extends AbstractVehicle> type, Level level) {
        super(type, level);
    }

    void configure(WalkerPojo.Attributes attributes) {
        this.attributes = attributes;
        gait = null;
    }

    @Nullable
    public Gait gait() {
        return gait;
    }

    void keep(ClientFootholds sent) {
        if (footholds.size() >= FOOTHOLDS) {
            footholds.poll();
        }
        footholds.add(sent);
    }

    /** Null: none came for the input in effect, or it has been used. */
    @Nullable
    private Footholds footholds() {
        while (!footholds.isEmpty() && footholds.peek().seq() < controlUnit.seq) {
            footholds.poll();
        }
        return footholds.isEmpty() || footholds.peek().seq() != controlUnit.seq ? null : footholds.poll().footholds();
    }

    private void sendFootholds() {
        if (controlUnit.seq <= footholdsSent) {
            return;
        }
        footholdsSent = controlUnit.seq;
        if (!gait.made().isEmpty()) {
            PacketDistributor.sendToServer(new ClientFootholds(getId(), controlUnit.seq, gait.made()));
        }
    }

    double support(int leg, double x, double z) {
        return gait == null || isDestroyed() ? Double.NaN : gait.support(leg, x, z, attributes.bodySlope);
    }

    private GaitSpec spec() {
        List<SuspensionUnit<?>> units = getSuspensionUnits();
        int legs = units.size();
        double[] x = new double[legs], z = new double[legs], foldX = new double[legs], foldZ = new double[legs], jointX = new double[legs], jointZ = new double[legs];
        int[] walk = new int[legs], trot = new int[legs];
        folds = false;
        for (int i = 0; i < legs; i++) {
            LegUnit leg = (LegUnit) units.get(i);
            x[i] = leg.getPivotOffset().x;
            z[i] = leg.getPivotOffset().z;
            double[] folded = leg.leg().folded;
            folds |= folded != null;
            foldX[i] = folded == null ? x[i] : folded[0];
            foldZ[i] = folded == null ? z[i] : folded[1];
            double[] joint = leg.leg().joint;
            jointX[i] = joint == null ? x[i] : joint[0];
            jointZ[i] = joint == null ? z[i] : joint[1];
            walk[i] = leg.leg().walkGroup;
            trot[i] = leg.leg().trotGroup;
        }
        LegData leg = ((LegUnit) units.getFirst()).leg();
        WalkerPojo.Attributes a = attributes;
        return new GaitSpec(x, z, foldX, foldZ, jointX, jointZ, walk, trot, a.trotSpeed, a.stride, a.extent, a.climb, a.clearance, a.footRadius,
                a.minStepTicks, a.maxStepTicks, leg.length, leg.hip - leg.ankle,
                a.tuck > 0 ? a.tuck : a.park, a.park, a.bodySlope);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FORWARD_SPEED, 0f);
    }

    @Override
    protected Vec3 tickMove() {
        if (getDriver() == null && !autopilotControl) {
            controlUnit.reset();
        }
        if (terrain == null) {
            terrain = new HullTerrain(level());
        }
        terrain.refresh(this);
        Terrain tops = terrain;
        falling = physicsEngine.wheelsGrounded() || physicsEngine.bellyShare() > 0 ? 0 : falling + 1;
        if (gait == null) {
            gait = new Gait(spec());
            gait.fold(folds && parked > UNFOLD);
            course = getYRot();
            falling = FALL_TICKS;
        } else if (isDestroyed()) {
            entityData.set(FORWARD_SPEED, 0f);
            gait.settle();
            return Vec3.ZERO;
        }
        List<SuspensionUnit<?>> units = getSuspensionUnits();
        for (int i = 0; i < units.size(); i++) {
            gait.lose(i, units.get(i).isDestroyed() || units.get(i).isDetached());
        }
        if (biped() && crippled() && physicsEngine.bellyShare() > 0 && !level().isClientSide()) {
            getPassengers().forEach(Entity::stopRiding);
            setDestroyed();
            return Vec3.ZERO;
        }
        if (falling >= FALL_TICKS) {
            gait.place(getX(), getY(), getZ(), getYRot(), tops);
        }

        boolean power = hasPower() && !crippled(), ready = power && parked == 0;
        float load = (float) load(), strain = (float) strain();
        float gain = attributes.acceleration * strain / load, brake = attributes.brakeAcceleration / load;
        float speed = getForwardSpeed();
        float wanted = !ready || controlUnit.forward == controlUnit.backward ? 0
                : controlUnit.forward ? attributes.maxSpeedForward * strain : -attributes.maxSpeedBackward * strain;
        speed = Mth.approach(speed, wanted, wanted == 0 || speed * wanted < 0 ? brake : gain);
        float turning = !ready || controlUnit.left == controlUnit.right ? 0
                : controlUnit.right ? attributes.maxTurn : -attributes.maxTurn;
        turn = Mth.approach(turn, turning, attributes.turnAcceleration / load);

        Vec3 shove = new Vec3(stagger.driftX, 0, stagger.driftZ);
        if (turn != 0 || toppled() || carrierLink().active()) {
            course = getYRot();
        } else if (!inclined()) {
            course = Mth.approachDegrees(course, getYRot(), 1);
        }
        stagger();
        double yaw = Math.toRadians(getYRot());
        Vec3 heading = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 intent = heading.scale(speed);
        if (speed == 0 && turn == 0) {
            double at = parkedAt();
            if (folds) {
                gait.fold(at == 1 ? gait.folded() || posture >= -attributes.crouch * CRAWL : parked > UNFOLD);
            }
            parked = Math.clamp(at, parked - UNPARK, !folds || gait.folded() && (parked > 0 || gait.settled()) ? parked + PARK : parked);
        }
        // Still rolling out counts: sinking takes the steps away and stops it dead.
        posture(power, wanted != 0 || turning != 0 || speed != 0 || turn != 0);
        gait.given(footholds());
        gait.tick(getX(), getZ(), getYRot(), intent.x, intent.z, turn, Math.abs(wanted), tops);
        if (predicted()) {
            sendFootholds();
        }
        if (hasTraction()) {
            double allowed = gait.allowed() * steady();
            Vec3 planar = new Vec3(getDeltaMovement().x, 0, getDeltaMovement().z).subtract(shove);
            Vec3 sideways = planar.subtract(heading.scale(planar.dot(heading)));
            double slide = sideways.length(), grip = PhysicsEngine.TYRE_GRIP * PhysicsEngine.G;
            sideways = slide <= grip ? Vec3.ZERO : sideways.scale((slide - grip) / slide);
            setDeltaMovement(intent.scale(allowed).add(sideways)
                    .add(stagger.driftX, Math.min(0, getDeltaMovement().y), stagger.driftZ));
            turnBy((float) (turn * allowed));
        }
        entityData.set(FORWARD_SPEED, speed);
        setPedals((controlUnit.forward ? THROTTLE : 0) | (controlUnit.backward ? BRAKE : 0));
        return Vec3.ZERO;
    }

    /** Nearest height to {@code from} whose legs have {@code vigour}. */
    private double within(double from, double vigour) {
        return Math.clamp(from, -attributes.crouch * (SQUAT - vigour * (SQUAT - CRAWL)),
                attributes.raise * Math.min(1, (1 - vigour) / (1 - STRETCHED)));
    }

    /** Driven where the chosen height cannot step: takes the nearest that can, back afterwards. Shift or Space held => driver's call. */
    private void adjust(boolean driven) {
        if (controlUnit.up != controlUnit.down) {
            demanded = 0;
            // Handed over: the driver goes on from the height it is at.
            posture = Math.clamp(posture + adjusted, -attributes.crouch, attributes.raise);
            adjusted = 0;
            return;
        }
        double demand = driven ? gait.demand() : 0;
        demanded = demand == 1 ? HOLD_HEIGHT : Math.max(0, demanded - 1);
        double target = demand == 0 && demanded == 0 ? 0 : within(posture, demanded > 0 ? 1 : demand) - posture;
        adjusted += Math.clamp((target - adjusted) / 4, -POSTURE_RATE, POSTURE_RATE);
        if (Math.abs(target - adjusted) < 1.0e-3) {
            adjusted = target;
        }
    }

    private double vigour(double height) {
        return height >= 0 ? 1 - (1 - STRETCHED) * (attributes.raise == 0 ? 0 : height / attributes.raise)
                : Math.clamp((SQUAT + height / attributes.crouch) / (SQUAT - CRAWL), 0, 1);
    }

    private static double eased(double t) {
        return t * t * (3 - 2 * t);
    }

    /** No power => stays as it is. */
    private double parkedAt() {
        return getDriver() == null && !autopilotControl ? 1 : hasPower() ? 0 : parked;
    }

    private void posture(boolean power, boolean driven) {
        adjust(power && driven);
        double wanted = folds && !gait.folded() && parkedAt() == 1 && posture < 0 ? POSTURE_RATE
                : !power || controlUnit.up == controlUnit.down ? 0 : controlUnit.up ? POSTURE_RATE : -POSTURE_RATE;
        // Slows into both ends: no bump on the stop.
        double room = wanted > 0 ? attributes.raise - posture : posture + attributes.crouch;
        wanted = Math.clamp(wanted, -room / 4, room / 4);
        postureRate = Math.abs(wanted) < 1.0e-3 && Math.abs(postureRate) <= POSTURE_EASE ? 0
                : postureRate + Math.clamp(wanted - postureRate, -POSTURE_EASE, POSTURE_EASE);
        posture = Math.clamp(posture + postureRate, -attributes.crouch, attributes.raise);
        double was = height;
        height = Mth.lerp(eased(parked), posture + adjusted, -attributes.park);
        height = Math.min(height, Mth.lerp(eased(sunk), height, -attributes.crouch));
        double held = gait.legs() == Gait.CARRIERS && !isDestroyed() && sunk == 0 ? Math.min(was, Math.max(was - SINK, SPREAD_DROP * gait.spread() - FOLDED)) : height;
        boolean waits = held > height;
        height = Math.max(height, held);
        double vigour = vigour(height);
        if (waits) {
            vigour = Math.max(vigour, GATHERING);
        }
        double stoop = attributes.stoop * Math.min(1, gait.grade() / Gait.STEEP);
        height = Math.max(Math.min(height, -attributes.crouch), height - stoop);
        gait.posture(height, vigour);
        heightRate = height - was;
    }

    private void stagger() {
        double centre = Math.max(MIN_CENTRE, getMainCubeOBB().obb().centerVec().y - gait.height());
        if (physicsEngine.blockedByContacts) {
            stagger.blocked();
        }
        stagger.tick(physicsEngine.mass, centre, gait::base);
        sunk = Mth.clamp(sunk + (stagger.down() || crippled() ? COLLAPSE : -RISE), 0, 1);
        if (!stagger.steady() || sunk > 0 || falling > 0 || Math.abs(heightRate) > LEVELLING || biped() || gait.stepping() || inclined() || gait.standingLegs() < getSuspensionUnits().size()) {
            keepUpright();
        }
        gait.shoved(stagger.driftX, stagger.driftZ, Stagger.capture(centre), stagger.tiltX, stagger.tiltZ);
    }

    /** On a slope: 0 off balance .. 1 steady. Waits for the body, else it walks itself over. */
    private double steady() {
        if (!gait.sloped()) {
            return 1;
        }
        float off = rotYXZ().transform(new Vector3f(0, 1, 0)).angle(gait.up(attributes.bodySlope));
        return Math.clamp((OFF - off) / (OFF - ON), 0, 1);
    }

    /** Over a crest the ground levels out before the body does. */
    private boolean inclined() {
        return gait.sloped() || gait.legs() == Gait.CARRIERS && rotYXZ().transform(new Vector3f(0, 1, 0)).y < LEVEL;
    }

    boolean toppled() {
        return rotYXZ().transform(new Vector3f(0, 1, 0)).y < LOST;
    }

    /** Struts hold nothing where the ground went with the shell. */
    private void keepUpright() {
        Vector3f up = rotYXZ().transform(new Vector3f(0, 1, 0));
        if (isDestroyed() || biped() && crippled() || toppled()) {
            return;
        }
        Vector3f spin = physicsEngine.angularVelocity;
        boolean firm = gait.legs() == Gait.CARRIERS && sunk == 0 && falling == 0 && stagger.steady();
        float shed = biped() ? BALANCE_SHED : firm ? FIRM_SHED : SPIN_SHED, most = biped() ? MAX_BALANCE : firm ? MAX_FIRM : MAX_RIGHTING;
        Vector3f turn = up.cross(gait.up(attributes.bodySlope)).mul(biped() ? BALANCE : firm ? FIRM_RIGHTING : RIGHTING)
                .sub(spin.x * shed, 0, spin.z * shed);
        turn.y = 0;
        float size = turn.length();
        if (size > most) {
            turn.mul(most / size);
        }
        float hold = firm ? FIRM_HEADING : HEADING, hardest = firm ? MAX_FIRM_HEADING : MAX_HEADING;
        // Planted feet hold the heading against a hull scraping a hillside.
        turn.y = inclined() && hasTraction()
                ? Math.clamp((float) Math.toRadians(Mth.wrapDegrees(getYRot() - course)) * hold, -hardest, hardest) - spin.y : 0;
        physicsEngine.addImpulse(turn);
    }

    @Override
    public void shoved(Vec3 at, Vec3 impulse) {
        if (gait != null) {
            stagger.shove(impulse.x, impulse.z, Math.max(0, at.y - gait.height()));
        }
    }

    @Override
    public void recoiled(Vec3 at, Vec3 impulse) {
        shoved(at, impulse.scale(1 - DUG_IN * braced()));
    }

    /** Squatting still on its feet. */
    @Override
    public float braced() {
        if (gait == null || gait.stepping() || getForwardSpeed() != 0 || turn != 0) {
            return 0;
        }
        return (float) Math.clamp((-height / attributes.crouch - HALF_DOWN) / (NEARLY_DOWN - HALF_DOWN), 0, 1);
    }

    /** Two struts in line hold no pitch: always balancing; one leg gone => falls, wreck. */
    private boolean biped() {
        return getSuspensionUnits().size() == 2;
    }

    @Override
    public boolean balances() {
        return biped();
    }

    /** Too few legs to stand: no majority. */
    public boolean crippled() {
        return gait != null && gait.standingLegs() <= getSuspensionUnits().size() / 2;
    }

    /** On its belly, or getting up from there. */
    public boolean floored() {
        return sunk > 0;
    }

    int planted() {
        int planted = 0;
        for (SuspensionUnit<?> unit : getSuspensionUnits()) {
            planted += ((LegUnit) unit).planted() ? 1 : 0;
        }
        return planted;
    }

    /** Body height off the standing one, blocks; read off the drawn legs, so any client has it. */
    public double stance(float partialTick) {
        double sum = 0;
        int planted = 0;
        for (SuspensionUnit<?> unit : getSuspensionUnits()) {
            if (((LegUnit) unit).planted()) {
                sum -= unit.getVisualOffset(partialTick).y;
                planted++;
            }
        }
        return planted == 0 ? 0 : sum / planted;
    }

    public double highest() {
        return attributes.raise;
    }

    public double lowest() {
        return -Math.max(attributes.crouch, attributes.park);
    }

    /** Lowest {@link #stance} that still steps. */
    public double lowestWalking() {
        return -attributes.crouch * SQUAT;
    }

    public boolean trotting() {
        return Math.abs(getForwardSpeed()) >= attributes.trotSpeed;
    }

    /** 0 steady .. 1 floored; the driver's own client only, 0 elsewhere. */
    public double offBalance() {
        return Math.min(1, stagger.carried());
    }

    public double posture() {
        return posture;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putDouble("Posture", posture);
        tag.putDouble("Parked", parked);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        posture = tag.getDouble("Posture");
        parked = tag.getDouble("Parked");
    }

    @Override
    protected boolean predictable() {
        return true;
    }

    /** Null until the server's first ack: no feet to step from, and a null never matches an ack. */
    @Override
    @Nullable
    public byte[] snapshot() {
        return gait == null ? null : super.snapshot();
    }

    @Override
    public void restoreSnapshot(@Nullable byte[] state) {
        if (state != null) {
            super.restoreSnapshot(state);
        }
    }

    @Override
    public void predictStep() {
        if (gait != null) {
            super.predictStep();
        }
    }

    @Override
    public void tick() {
        if (level().isClientSide() && !predicted()) {
            gait = null;
        }
        super.tick();
    }

    @Override
    protected void writePrediction(FriendlyByteBuf buf) {
        super.writePrediction(buf);
        buf.writeFloat(getForwardSpeed());
        buf.writeFloat(turn);
        buf.writeFloat(course);
        buf.writeDouble(posture);
        buf.writeDouble(postureRate);
        buf.writeDouble(adjusted);
        buf.writeVarInt(demanded);
        buf.writeDouble(height);
        buf.writeDouble(heightRate);
        buf.writeDouble(sunk);
        buf.writeDouble(parked);
        buf.writeVarInt(falling);
        stagger.write(buf);
        gait.write(buf);
    }

    @Override
    protected void turnState(Turn turn) {
        super.turnState(turn);
        course += turn.yaw();
        stagger.crossed(turn);
        if (gait != null) {
            gait.crossed(turn);
        }
    }

    @Override
    protected void readPrediction(FriendlyByteBuf buf) {
        super.readPrediction(buf);
        entityData.set(FORWARD_SPEED, buf.readFloat());
        turn = buf.readFloat();
        course = buf.readFloat();
        posture = buf.readDouble();
        postureRate = buf.readDouble();
        adjusted = buf.readDouble();
        demanded = buf.readVarInt();
        height = buf.readDouble();
        heightRate = buf.readDouble();
        sunk = buf.readDouble();
        parked = buf.readDouble();
        falling = buf.readVarInt();
        stagger.read(buf);
        if (gait == null) {
            gait = new Gait(spec());
        }
        gait.read(buf, id -> Objects.requireNonNullElse(footing(id), Footing.GROUND));
    }

    /** Null: its hull is not here. */
    @Nullable
    Footing footing(int id) {
        return id < 0 ? Footing.GROUND : level().getEntity(id) instanceof AbstractVehicle hull ? new HullFooting(hull) : null;
    }

    /** After any carry by a deck. */
    @Override
    protected void tickParts() {
        if (gait != null) {
            gait.follow();
        }
        super.tickParts();
    }

    @Override
    public boolean legsLift() {
        return true;
    }

    @Override
    protected boolean controlsNeutral() {
        return super.controlsNeutral() && turn == 0 && postureRate == 0 && adjusted == 0 && sunk == 0 && parked == parkedAt() && stagger.steady() && getForwardSpeed() == 0 && (gait == null || !gait.stepping());
    }

    @Override
    public float getForwardSpeed() {
        return entityData.get(FORWARD_SPEED);
    }

    @Override
    public double trackSpeed(double lateral) {
        return 0;
    }

    @Override
    public Mobility mobility() {
        return Mobility.SURFACE;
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

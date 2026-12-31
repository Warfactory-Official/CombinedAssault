package com.wf.combinedassault.walker;

import java.util.List;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.dynamics.part.JointedLeg;
import com.wf.combinedassault.dynamics.part.SuspensionUnit;
import com.wf.combinedassault.pack.part.PartUnitType;
import com.wf.combinedassault.pack.serialize.GsonUtil;
import com.wf.combinedassault.pack.sync.SyncDataSerializer;
import com.wf.combinedassault.vehicle.audio.VehicleSounds;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.util.ParticleUtil;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.client.Sounds;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.physics.api.CellTops;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Strut at the foot's home, standing on the gait's support height; the foot itself is wherever the gait put it. */
public class LegUnit extends SuspensionUnit<LegData> implements JointedLeg {
    public static final PartUnitType<LegUnit, LegData> TYPE =
            PartUnitType.Builder.<LegUnit, LegData>of(CombinedAssault.modLocation("leg"))
                    .setFactory(LegUnit::new)
                    .setDataSerializer(json -> new LegData(GsonUtil.GSON.fromJson(json, LegPojo.class)))
                    .build();
    public static final SyncDataSerializer<Foot.Step> STEP =
            SyncDataSerializer.create((buf, step) -> step.write(buf), Foot.Step::read, Foot.Step::equals);

    private static final Vec3 DOWN = new Vec3(0, -1, 0);
    /** cos 60 deg. */
    private static final float UPRIGHT = 0.5f;
    /** Longer than any step: spawn, teleport. */
    private static final double SNAP = 6;
    private static final double FADE = 0.6;
    private static final float DANGLE = 0.15f;
    /** A leg without ground while the others carry: sole over its rest, blocks. */
    private static final double TUCKED = 1;
    private static final int PUFFS = 6;
    private static final double SOLE = 0.4;

    private int leg = -1;
    private final Foot drawn = new Foot();
    /** {@link #drawn} at the last tick; frames run its curve on from there, not its chords. */
    private Foot.Step shown = Foot.Step.NONE;
    private double shownProgress = 1;
    /** What {@link #shown} is planned on, at the last tick and at this one. */
    private Footing shownFrom = Footing.GROUND, shownOn = Footing.GROUND;
    private Footing lies = Footing.GROUND;
    /** Drawn minus planned position after a correction from the server, fading. */
    private Vec3 gap = Vec3.ZERO, gapO = Vec3.ZERO, correction = Vec3.ZERO;
    private float dangle = 1, dangleO = 1;
    private boolean placed;
    private boolean steered;
    private boolean aloft;
    private Foot.Step planned = Foot.Step.NONE;

    public LegUnit(int index, AbstractVehicle vehicle, LegData data) {
        super(index, vehicle, data);
        syncData.define(STEP, this::replay, () -> foot().step(), Foot.Step.NONE);
    }

    private WalkerVehicle walker() {
        return (WalkerVehicle) vehicle;
    }

    LegData leg() {
        return data;
    }

    private int ordinal() {
        if (leg < 0) {
            leg = vehicle.getSuspensionUnits().indexOf(this);
        }
        return leg;
    }

    private Foot foot() {
        Gait gait = walker().gait();
        return gait == null ? drawn : gait.foot(ordinal());
    }

    /** The server's plan; the driver's own runs ahead of it. */
    private void replay(Foot.Step step) {
        planned = step;
        if (walker().gait() == null) {
            redraw(() -> plan(step));
        }
    }

    /** A hull not here yet => leg hangs until it is. */
    private void plan(Foot.Step step) {
        Footing on = walker().footing(step.hull());
        if (on != null) {
            drawn.replay(step, on);
        } else {
            drawn.stand(Footing.GROUND, vehicle.getX(), vehicle.getY(), vehicle.getZ(), true);
        }
    }

    @Override
    public void crossed(Turn turn) {
        super.crossed(turn);
        drawn.crossed(turn);
        shown = shown.turned(turn);
        planned = planned.turned(turn);
        gap = turn.direction(gap);
        gapO = turn.direction(gapO);
        correction = turn.direction(correction);
    }

    private void redraw(Runnable plan) {
        drawn.follow();
        Vec3 was = new Vec3(drawn.x, drawn.y, drawn.z);
        plan.run();
        if (!placed && !drawn.step().equals(Foot.Step.NONE)) {
            place();
            return;
        }
        Vec3 jump = was.subtract(new Vec3(drawn.x, drawn.y, drawn.z));
        correction = jump.length() > SNAP ? Vec3.ZERO : correction.add(jump);
    }

    /** First plan since it came into view: nothing drawn before to blend from. */
    private void place() {
        placed = true;
        shown = drawn.step();
        shownProgress = drawn.progress;
        shownOn = shownFrom = lies = drawn.on().frozen();
        dangle = dangleO = drawn.hanging ? 1 : 0;
    }

    /** Straight down while the body is upright: a leg stands under a pitched hull, a hull-fixed strut lets go at 45 degrees. */
    @Override
    protected Vec3 strut(Quaternionf rotation) {
        return rotation.transform(new Vector3f(0, 1, 0)).y > UPRIGHT ? DOWN : super.strut(rotation);
    }

    @Override
    protected double mountHeight() {
        return data.hip;
    }

    @Override
    protected Vec3[] buildSupportOffsets() {
        return new Vec3[]{super.buildSupportOffsets()[0].add(0, data.hip, 0)};
    }

    @Override
    protected double probe(double ox, double oy, double oz, Vec3 direction, int index, double recovery, CellTops tops) {
        if (direction.y >= 0) {
            return Double.POSITIVE_INFINITY;
        }
        double support = walker().support(ordinal(), ox, oz);
        probeOnDeck = foot().on() instanceof HullFooting on && on.hull() == vehicle.carrierLink().carrier();
        double length = (support - oy) / direction.y;
        return length <= reach(index) ? length : Double.POSITIVE_INFINITY;
    }

    @Override
    public void tick() {
        if (vehicle.level().isClientSide()) {
            shown = drawn.step();
            shownProgress = drawn.progress;
            shownOn = drawn.on().frozen();
            shownFrom = lies.id() == shownOn.id() ? lies : shownOn;
            drawn.follow();
            boolean flying = drawn.airborne();
            drawn.advance();
            Gait gait = walker().gait();
            if (gait != null) {
                redraw(() -> drawn.copy(gait.foot(ordinal())));
            } else if (steered || drawn.step().hull() != planned.hull()) {
                replay(planned);
            }
            steered = gait != null;
            if (flying && !drawn.airborne() && !drawn.hanging) {
                footfall();
            } else if (!flying && drawn.airborne() && walker().hasPower()) {
                Sounds.at(VehicleSounds.WALKER_SERVO, drawn.x, drawn.y + data.hip, drawn.z, AudioCategory.VEHICLES, vehicle.level().random.nextLong());
            }
            lies = drawn.on().frozen();
            gapO = gap.add(correction);
            gap = gapO.scale(FADE);
            correction = Vec3.ZERO;
            dangleO = dangle;
            dangle = Mth.approach(dangle, drawn.hanging ? 1 : 0, DANGLE);
        } else {
            Foot foot = foot();
            if (aloft && !foot.airborne() && !foot.hanging && !isDestroyed() && !isDetached()) {
                Stomp.land(walker(), new Vec3(foot.x, foot.y, foot.z), SOLE);
            }
            aloft = foot.airborne();
        }
        super.tick();
    }

    /** On the ground, as drawn. */
    public boolean planted() {
        return !drawn.hanging && !drawn.airborne() && !isDestroyed() && !isDetached();
    }

    private void footfall() {
        for (int i = 0; i < PUFFS; i++) {
            double angle = Math.TAU * i / PUFFS;
            ParticleUtil.spawnTrackDust(vehicle, new Vec3(drawn.x + SOLE * Math.cos(angle), drawn.y, drawn.z + SOLE * Math.sin(angle)));
        }
        Sounds.at(VehicleSounds.WALKER_FOOTFALL, drawn.x, drawn.y, drawn.z, AudioCategory.VEHICLES, vehicle.level().random.nextLong());
    }

    @Override
    protected void updateTransform() {
        super.updateTransform();
        Foot foot = foot();
        // Toppled: stiff on the hull. Its collider held at a world point levers the hull over.
        if (structureGroup != null && !walker().toppled()) {
            setOffset(foot.hanging ? hang() : offset(new Vec3(foot.x, foot.y, foot.z), 1));
        }
    }

    /** Vehicle-frame displacement of the sole from its rest that puts it at {@code world}. */
    private Vec3 offset(Vec3 world, float partialTick) {
        Vec3 arm = world.subtract(vehicle.position(partialTick)).subtract(vehicle.centerOffset);
        return new Vec3(vehicle.rotYXZ(partialTick).conjugate().transform(arm.toVector3f())).add(vehicle.centerOffset)
                .subtract(getPivotOffset()).subtract(supportOffset(0)).add(0, data.hip, 0);
    }

    private Vec3 hang() {
        if (walker().planted() >= Gait.CARRIERS) {
            return new Vec3(0, TUCKED, 0);
        }
        return new Vec3(0, data.hip - reach(0), 0);
    }

    @Override
    public Vec3 getVisualOffset(float partialTick) {
        if (walker().toppled()) {
            return getOffset();
        }
        if (!placed) {
            return Vec3.ZERO;
        }
        float loose = Mth.lerp(partialTick, dangleO, dangle);
        if (loose >= 1) {
            return hang();
        }
        double progress = Mth.lerp(partialTick, shownProgress, Math.min(1, shownProgress + 1 / shown.ticks()));
        Vec3 at = shown.at(progress);
        return offset(shownFrom.world(at).lerp(shownOn.world(at), partialTick).add(gapO.lerp(gap, partialTick)), partialTick).lerp(hang(), loose);
    }

    @Override
    public List<String> boneNodes() {
        return data.bones;
    }

    @Override
    public String footNode() {
        return getRenderBoneName();
    }

    @Override
    public Quaternionf soleRotation(float partialTick) {
        float yaw = Mth.rotLerp(partialTick, vehicle.yRotO, vehicle.getYRot());
        return vehicle.rotYXZ(partialTick).conjugate().rotateY((float) Math.toRadians(-yaw));
    }
}

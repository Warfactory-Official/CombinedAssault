package com.wf.combinedassault.vehicle.collision;

import com.wf.combinedassault.dynamics.PhysicsEngine;
import com.wf.combinedassault.dynamics.PhysicsRig;
import com.wf.combinedassault.dynamics.PhysicsTrace;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.wflib.geom.api.Capsule;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.physics.api.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Collision geometry of one vehicle and the rules for moving it through the world. Geometry only:
 * damage, entity pushes and pose writes stay with the owner.
 * <p>
 * Not thread-safe; one instance per vehicle. {@link #solve} is worker-safe given a rig bound to
 * pinned sections.
 */
public final class VehicleBody {

    /** What the body reads from its vehicle. */
    public interface Owner {

        /** Null before the pack's hull data arrives. */
        @Nullable
        VehicleCubeOBB hullCube();

        /** Max climb, 0 for unsprung. */
        float stepHeight();

        CarrierLink carrier();

        @Nullable
        PhysicsTrace trace();

        /** Angular speed, rad/tick. */
        float spin();

        void recordSweep(PhysicsTrace trace, PhysicsRig rig, int substep, int substeps, Vec3 requested);
    }

    /** Upper bound on movement substeps; caps a fast vehicle's per-tick cost. */
    public static final int MAX_SUBSTEPS = 16;
    /** Blocks per collision step; half block width hides between samples. */
    public static final double SAFE_STEP = 0.5;
    /** Most one tick may move: what the substep loop can slice safely. */
    public static final double MAX_TRAVEL = MAX_SUBSTEPS * SAFE_STEP;

    /** Clearance above max step height in sweep hull; avoids clipping on boundary-height steps. */
    private static final double STEP_MARGIN = 0.05;
    private static final int STEP_UP_ITERATIONS = 4;
    /**
     * Raised retry must gain this share of the move. Slop-level gain at a wall face => M983
     * ratcheted up a 2-block wall.
     */
    private static final double STEP_UP_MIN_GAIN = 0.05;
    /** |x axis . up| at which the skirt band is gone; fades from {@link PhysicsEngine#MAX_STEP_ROLL} (sin 20 deg). */
    private static final double SKIRT_GONE_ROLL = 0.5;
    /** Band quantum: cast shape rebuilt per distinct skirt. */
    private static final double SKIRT_STEPS = 8;
    /** support() resolve passes; one pass sums overlapping pushes, re-test converges. */
    public static final int SUPPORT_PASSES = 4;

    private final Owner owner;

    /** Hull swept against world, rewritten per substep; must not live on shared cube groups. */
    private final OBB sweepHull = new OBB(new Vector3f(), new Vector3f(), new Quaternionf());
    private final SweptHull.Broadphase broadphase = new SweptHull.Broadphase();
    private final OBB.SatFrame sweepFrame = new OBB.SatFrame();
    /**
     * Real cast shape, for a vehicle whose pack drew one. Cut to climb skirt, held in cast box's
     * frame: rebuilt only on skirt/shape change (rare). Pose = rotation, once/tick.
     */
    private final ConvexSweep castSweep = new ConvexSweep();
    @Nullable
    private ConvexHull castHull;
    @Nullable
    private ConvexHull castSource;
    private double castSkirt = Double.NaN;
    private float castExtentY = Float.NaN;
    /**
     * Pieces beyond the physics hull. Empty unless the pack drew shapes the hull does not already
     * cover; a hull file is not by itself a compound.
     */
    private final CompoundBody pieces = new CompoundBody();
    private double legX, legZ;

    private final BoxBuffer turnBoxes = new BoxBuffer();
    private final OBB turnTrialHull = new OBB(new Vector3f(), new Vector3f(), new Quaternionf());
    private final Quaternionf turnSpin = new Quaternionf();
    private OBB turnTrial = turnTrialHull;

    private final Capsule supportBody = new Capsule();
    private final Capsule.Box supportPiece = new Capsule.Box();
    private final double[] supportPush = new double[4];
    private final Vector3f supportMtv = new Vector3f();

    public VehicleBody(Owner owner) {
        this.owner = owner;
    }

    public CompoundBody pieces() {
        return pieces;
    }

    // ---------------------------------------------------------------- plan

    /** Per tick, before {@link #solve}: points the broadphase at the sections the solve may read. */
    public void plan(SectionSource sections, Quaternionf hullRotation) {
        broadphase.init(sections);
        sweepFrame.set(hullRotation);
    }

    /** As above, over world boxes already in world coordinates. */
    public void plan(BoxBuffer world, Quaternionf hullRotation) {
        broadphase.init(world);
        sweepFrame.set(hullRotation);
    }

    public static boolean overBudget(double travel) {
        return travel > MAX_TRAVEL && travel > 1.0e-9;
    }

    public static Vec3 clampTravel(Vec3 movement) {
        double length = movement.length();
        return overBudget(length) ? movement.scale(MAX_TRAVEL / length) : movement;
    }

    /** Slices for this tick's movement; the furthest point of the whole vehicle decides how fine. */
    public int substeps(Vec3 movement) {
        Vector3f extents = owner.hullCube().obb().extents();
        float radius = pieces.hasPieces()
                ? Math.max(extents.length(), pieces.reachRadius())
                : extents.length();
        double tipDisplacement = movement.length() + owner.spin() * radius;
        return Mth.clamp(Mth.ceil(tipDisplacement / SAFE_STEP), 1, MAX_SUBSTEPS);
    }

    // ---------------------------------------------------------------- shape

    /**
     * Hull-local Y of the underside swept against the world, at this attitude. Rolled past step-up => nothing lifts
     * the hull over band geometry => band fades: M142 (chassis wholly in band) rolled 37 deg slid 0.56 into a wall.
     */
    public double skirt(Quaternionf rotation) {
        VehicleCubeOBB main = owner.hullCube();
        // No step => no margin: 0.05 over the underside sank a dropped base plate 5 cm into the floor.
        float step = owner.stepHeight();
        float extentY = main.obb().extents().y;
        double skirt = Math.min(main.climbSkirt(),
                -extentY + step + (step > 0 ? STEP_MARGIN : SweptHull.SLOP));
        double roll = Math.abs(2 * (rotation.x * rotation.y + rotation.z * rotation.w));
        double keep = Mth.clamp((SKIRT_GONE_ROLL - roll) / (SKIRT_GONE_ROLL - PhysicsEngine.MAX_STEP_ROLL), 0, 1);
        keep = Math.ceil(keep * SKIRT_STEPS) / SKIRT_STEPS;
        return -extentY + (skirt + extentY) * keep;
    }

    /** How far the swept climb box's centre sits above the hull's own, in the hull's frame. */
    private float rise(Quaternionf rotation) {
        return SweptHull.climbRise(owner.hullCube().obb().extents().y, skirt(rotation));
    }

    private float bottom(Quaternionf rotation) {
        return SweptHull.climbBottom(owner.hullCube().obb().extents().y, skirt(rotation));
    }

    /**
     * The shape to cast this step, or null to cast the box. A vehicle with no hull in its pack, or
     * one whose hull is shorter than its own ride band, sweeps the box; the box is larger than any
     * shape inside it, so that answer stops early rather than passing through anything.
     */
    @Nullable
    private ConvexSweep castShape(OBB posed) {
        VehicleCubeOBB main = owner.hullCube();
        ConvexHull shape = main == null ? null : main.hull();
        if (shape == null) {
            castSweep.clear();
            return null;
        }
        float extentY = main.obb().extents().y;
        double skirt = skirt(posed.rotation());
        if (shape != castSource || skirt != castSkirt || extentY != castExtentY) {
            castSource = shape;
            castSkirt = skirt;
            castExtentY = extentY;
            castHull = SweptHull.castShape(shape, extentY, skirt);
        }
        if (castHull == null) {
            castSweep.clear();
            return null;
        }
        castSweep.pose(castHull, posed.rotation());
        return castSweep.ready() ? castSweep : null;
    }

    // ---------------------------------------------------------------- sweep

    /** One sweep cast against world boxes and carrier decks, for every piece the vehicle is. */
    private double castToi(OBB hull, BoxBuffer near, double moveX, double moveY, double moveZ,
                           @Nullable SweptHull.Probe probe) {
        double toi = SweptHull.timeOfImpact(hull, castShape(hull), near, moveX, moveY, moveZ,
                probe, sweepFrame);
        if (pieces.hasPieces()) {
            double hullAlone = toi;
            toi = pieces.timeOfImpact(hull, rise(hull.rotation()), bottom(hull.rotation()), near,
                    moveX, moveY, moveZ, toi);
            if (probe != null && toi < hullAlone) {
                // The blocker stays whatever the hull met; the probe carries one, and what matters
                // to a trace is that the step was cut and by how much.
                probe.outcome = SweptHull.Outcome.CLIPPED;
                probe.toi = toi;
            }
        }
        CarrierLink carrier = owner.carrier();
        if (carrier.active()) {
            toi = Math.min(toi, carrier.timeOfImpact(hull, moveX, moveY, moveZ));
        }
        return toi;
    }

    /** Larger-magnitude axis swept first (carries the probe). */
    private void sweepHorizontal(OBB hull, BoxBuffer near, double moveX, double moveZ,
                                 @Nullable SweptHull.Probe probe) {
        if (Math.abs(moveX) >= Math.abs(moveZ)) {
            legX(hull, near, moveX, probe);
            legZ(hull, near, moveZ, null);
        } else {
            legZ(hull, near, moveZ, probe);
            legX(hull, near, moveX, null);
        }
    }

    private void legX(OBB hull, BoxBuffer near, double moveX, @Nullable SweptHull.Probe probe) {
        legX = 0;
        if (moveX != 0) {
            legX = moveX * castToi(hull, near, moveX, 0, 0, probe);
            hull.translate(legX, 0, 0);
        }
    }

    private void legZ(OBB hull, BoxBuffer near, double moveZ, @Nullable SweptHull.Probe probe) {
        legZ = 0;
        if (moveZ != 0) {
            legZ = moveZ * castToi(hull, near, 0, 0, moveZ, probe);
            hull.translate(0, 0, legZ);
        }
    }

    /** Retries a clipped horizontal step with the hull raised, returning the smallest lift that helps. */
    private double stepUp(OBB hull, BoxBuffer near, double baseX, double baseY, double baseZ,
                          double moveX, double moveZ, double baseGain) {
        double stepLen = Math.sqrt(moveX * moveX + moveZ * moveZ);
        double budget = Math.min(owner.stepHeight(), stepLen * PhysicsEngine.CLIMB_GRADIENT);
        if (budget <= 1.0e-4) {
            return 0;
        }
        hull.setCenter(baseX, baseY, baseZ);
        budget *= castToi(hull, near, 0, budget, 0, null);
        if (budget <= 1.0e-4) {
            return 0;
        }
        hull.setCenter(baseX, baseY + budget, baseZ);
        sweepHorizontal(hull, near, moveX, moveZ, null);
        double raisedGain = Math.abs(legX) + Math.abs(legZ);
        if (raisedGain <= baseGain + STEP_UP_MIN_GAIN * stepLen) {
            return 0;
        }
        double bestX = legX;
        double bestZ = legZ;
        double lo = 0;
        double hi = budget;
        for (int i = 0; i < STEP_UP_ITERATIONS; i++) {
            double mid = (lo + hi) * 0.5;
            hull.setCenter(baseX, baseY + mid, baseZ);
            sweepHorizontal(hull, near, moveX, moveZ, null);
            if (Math.abs(legX) + Math.abs(legZ) >= raisedGain - 1.0e-7) {
                hi = mid;
                bestX = legX;
                bestZ = legZ;
            } else {
                lo = mid;
            }
        }
        legX = bestX;
        legZ = bestZ;
        return hi;
    }

    private static boolean horizontal(Vec3 step) {
        return step.x != 0 || step.z != 0;
    }

    /**
     * The substep sweep: slices {@code rig.travelMovement}, clips each against the world, and records
     * each slice on the rig. Reads prepared snapshots only.
     */
    public void solve(PhysicsRig rig) {
        boolean swept = rig.swept;
        int substeps = rig.substeps;
        Vec3 stepMovement = substeps > 1 ? rig.travelMovement.scale(1.0 / substeps) : rig.travelMovement;
        PhysicsTrace recorded = owner.trace();
        PhysicsTrace trace = recorded != null && recorded.isRecording() ? recorded : null;
        SweptHull.Probe probe = trace != null ? trace.probe() : null;
        boolean sidewaysTick = horizontal(stepMovement);
        // Gathered once for the whole tick: every slice's query bound is contained in the bound of the
        // tick's full movement, since a slice can only move the hull less than it asked for.
        BoxBuffer near = null;
        if (swept) {
            OBB tickHull = SweptHull.climbHull(rig.hull, skirt(rig.hull.rotation()), sweepHull);
            Vec3 whole = rig.travelMovement;
            double lift = whole.y + (sidewaysTick ? owner.stepHeight() : 0);
            // A compound reaches past the hull's own box; its bound is not centred on the hull.
            near = pieces.hasPieces()
                    ? broadphase.near(tickHull, pieces.sweptCentre(rise(rig.hull.rotation())),
                            pieces.sweptExtents(), whole.x, lift, whole.z)
                    : broadphase.near(tickHull, whole.x, lift, whole.z);
        }
        for (int step = 0; step < substeps; step++) {
            Vec3 clipped = stepMovement;
            if (swept) {
                OBB hull = SweptHull.climbHull(rig.hull, skirt(rig.hull.rotation()), sweepHull);
                double stepY = stepMovement.y;
                if (stepY != 0) {
                    stepY *= castToi(hull, near, 0, stepY, 0, sidewaysTick ? null : probe);
                }
                double movedX = 0;
                double movedZ = 0;
                double stepUpLift = 0;
                if (sidewaysTick) {
                    hull.translate(0, stepY, 0);
                    double baseX = hull.centerX();
                    double baseY = hull.centerY();
                    double baseZ = hull.centerZ();
                    sweepHorizontal(hull, near, stepMovement.x, stepMovement.z, probe);
                    movedX = legX;
                    movedZ = legZ;
                    double got = Math.abs(movedX) + Math.abs(movedZ);
                    double wanted = Math.abs(stepMovement.x) + Math.abs(stepMovement.z);
                    if (got < wanted - 1.0e-7 && rig.onGround()
                            && Math.abs(rig.hull.getAxes()[0].y) <= PhysicsEngine.MAX_STEP_ROLL) {
                        stepUpLift = stepUp(hull, near, baseX, baseY, baseZ,
                                stepMovement.x, stepMovement.z, got);
                        if (stepUpLift > 0) {
                            movedX = legX;
                            movedZ = legZ;
                            if (trace != null) {
                                trace.add(PhysicsTrace.Source.STEP_UP, stepUpLift);
                            }
                        }
                    }
                }
                clipped = new Vec3(movedX, stepY + stepUpLift, movedZ);
            } else if (probe != null) {
                probe.reset();
            }
            rig.move(clipped.x, clipped.y, clipped.z);
            if (trace != null) {
                if (swept) {
                    // Measured against the tick's buffer, a superset of a fresh gather at this pose;
                    // re-gathering would clobber the shared scratch.
                    OBB ended = SweptHull.climbHull(rig.hull, skirt(rig.hull.rotation()), sweepHull);
                    SweptHull.measurePenetration(ended, near, probe);
                }
                owner.recordSweep(trace, rig, step, substeps, stepMovement);
            }
        }
    }

    // ---------------------------------------------------------------- turn

    /** Boxes the entity gathers for {@link #turnRam}. */
    public BoxBuffer turnBoxes() {
        return turnBoxes;
    }

    /** The hull as {@link #turnRam} last posed it. */
    public OBB turnTrial() {
        return turnTrial;
    }

    /**
     * Trial of turning the hull by {@code degrees} about the pivot against {@link #turnBoxes}.
     *
     * @return the box that refuses the turn, or null if it is free
     */
    @Nullable
    public AABB turnRam(float degrees, double pivotX, double pivotY, double pivotZ) {
        OBB obb = owner.hullCube().obb();
        turnSpin.rotationY((float) Math.toRadians(-degrees));
        turnTrialHull.extents().set(obb.extents());
        turnSpin.mul(obb.rotation(), turnTrialHull.rotation());
        // Spin the hull's offset from the pivot, then put it back; the arm is formed in doubles so
        // the rotation is about the vehicle's real position rather than a narrowed one.
        Vector3f arm = turnTrialHull.center().set(
                (float) (obb.centerX() - pivotX),
                (float) (obb.centerY() - pivotY),
                (float) (obb.centerZ() - pivotZ));
        turnSpin.transform(arm);
        turnTrialHull.setCenter(pivotX + arm.x, pivotY + arm.y, pivotZ + arm.z);
        OBB trial = SweptHull.climbHull(turnTrialHull, skirt(turnTrialHull.rotation()), sweepHull);
        turnTrial = trial;
        int hit = SweptHull.firstOverlappingBox(trial, castShape(trial), turnBoxes);
        return hit >= 0 ? turnBoxes.get(hit)
                : pieces.firstOverlap(trial, rise(trial.rotation()), bottom(trial.rotation()), turnBoxes);
    }

    // ---------------------------------------------------------------- support

    /**
     * Penetration depth of an entity into one piece, 0 when apart. Entity = upright {@link Capsule} in its box
     * (radius half width). The push-out is left in {@link #supportMtv}.
     */
    public float supportDepth(OBB piece, AABB entity) {
        double offX = (entity.minX + entity.maxX) * 0.5 - piece.centerX();
        double offY = (entity.minY + entity.maxY) * 0.5 - piece.centerY();
        double offZ = (entity.minZ + entity.maxZ) * 0.5 - piece.centerZ();
        double halfX = (entity.maxX - entity.minX) * 0.5;
        double halfY = (entity.maxY - entity.minY) * 0.5;
        double halfZ = (entity.maxZ - entity.minZ) * 0.5;
        double reach = piece.extents().length() + Math.sqrt(halfX * halfX + halfY * halfY + halfZ * halfZ);
        if (offX * offX + offY * offY + offZ * offZ > reach * reach) {
            return 0;
        }
        supportBody.set(entity.minX + halfX, entity.minY + halfY, entity.minZ + halfZ,
                halfX, halfY, Capsule.crown(halfX, halfY));
        if (!supportBody.overlaps(supportPiece.set(piece))) {
            return 0;
        }
        double depth = supportBody.push(supportPiece, true, 0, supportPush);
        supportMtv.set((float) supportPush[0], (float) supportPush[1], (float) supportPush[2]);
        return (float) depth;
    }

    public Vector3f supportMtv() {
        return supportMtv;
    }

    /** Where a point resting on the hull at its previous pose has been carried to. */
    public Vec3 carriedDisplacement(Vec3 worldPos, Vec3 fallback) {
        VehicleCubeOBB main = owner.hullCube();
        Vec3 prevPos = main.positionO;
        Quaternionf prevRot = main.rotationO;
        Vec3 currPos = main.position;
        Quaternionf currRot = main.rotation;
        if (prevPos == null || prevRot == null || currPos == null || currRot == null) {
            return fallback;
        }
        Vector3f offset = new Vector3f(
                (float) (worldPos.x - prevPos.x),
                (float) (worldPos.y - prevPos.y),
                (float) (worldPos.z - prevPos.z));
        new Quaternionf(prevRot).conjugate().transform(offset);
        currRot.transform(offset);
        return new Vec3(currPos.x + offset.x - worldPos.x,
                currPos.y + offset.y - worldPos.y,
                currPos.z + offset.z - worldPos.z);
    }
}

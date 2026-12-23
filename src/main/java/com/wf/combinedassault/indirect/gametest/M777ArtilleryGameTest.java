package com.wf.combinedassault.indirect.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.indirect.BallisticSolver;
import com.wf.combinedassault.indirect.FireArc;
import com.wf.combinedassault.indirect.FireSolution;
import com.wf.combinedassault.indirect.GunLaying;
import com.wf.combinedassault.indirect.IndirectFire;
import com.wf.combinedassault.indirect.LayingMode;
import com.wf.combinedassault.indirect.RoundSpec;
import com.wf.combinedassault.indirect.Trajectory;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.ammo.api.AmmoItems;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * M777 fire mission end to end: the laying tools solve pitch and yaw, the mount slews to them, the
 * breech fires, the shell crosses ground nobody loaded and lands on the preloaded target at the
 * dive angle the solver predicted.
 */
@PrefixGameTestTemplate(false)
public class M777ArtilleryGameTest {

    private static final String TEMPLATE = "empty";
    private static final ResourceLocation M777 = CombinedAssault.modLocation("m777");
    private static final ResourceLocation HE = Ids.of("wflib", "155mm/he");

    /** Chunks held round the target. */
    private static final int TARGET_RADIUS = 2;
    /** Share of range, horizontal impact vs target: measured <=0.75% (muzzle speed scatter, 0.01 deg laying). */
    private static final double IMPACT_TOLERANCE = 0.01;
    /** Share of range: ~1 deg low arc, ~1000 blocks per degree amplifies the same scatter (measured <=1.7%). */
    private static final double FLAT_ARC_TOLERANCE = 0.04;
    /** Degrees, bore vs solution: 0.01 deg ~ 10 blocks of range on a 0.9 deg low arc at 666 blocks. */
    private static final double LAID_TOLERANCE = 0.01;
    /** Degrees, dive angle at impact vs closed form at the observed flight time. */
    private static final double DIVE_TOLERANCE = 1.5;
    private static final int TIMEOUT = 4000;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = TIMEOUT, batch = "m777_far")
    public static void aFarShotOverUnloadedGroundLandsOnThePreloadedTarget(GameTestHelper helper) {
        mission(helper, 0.55, true, IMPACT_TOLERANCE, 0.5);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = TIMEOUT, batch = "m777_short")
    public static void aShortShotLandsAtTheSolvedDiveAngle(GameTestHelper helper) {
        mission(helper, 0.2, false, FLAT_ARC_TOLERANCE, 0.5);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = TIMEOUT, batch = "m777_max")
    public static void aNearMaximumRangeShotLandsOnThePreloadedTarget(GameTestHelper helper) {
        mission(helper, 0.9, true, IMPACT_TOLERANCE, -0.5);
    }

    /**
     * @param fraction        share of the round's maximum range
     * @param unloadedBetween true: the round must cross the midpoint with its chunk not loaded
     * @param tolerance       share of range, horizontal, impact vs target
     * @param bearingShare    share of the traverse stop, signed: tests sharing a world need disjoint corridors, a round
     *                        holds the chunks it crosses; one batch each: neighbours' barrels overlap
     */
    private static void mission(GameTestHelper helper, double fraction, boolean unloadedBetween, double tolerance,
                                double bearingShare) {
        ServerLevel level = helper.getLevel();
        AbstractVehicle gun = spawn(helper);
        WeaponUnit unit = gun == null ? null : (WeaponUnit) gun.getPartUnit("gun").orElse(null);
        if (unit == null) {
            helper.fail("the M777 has no 'gun' station");
            return;
        }
        ((SwitchableUnit<?>) gun.getPartUnit("deploy").orElseThrow()).setOn(true);
        AbstractVehicleWeapon<?> weapon = unit.getCurrentWeapon().orElseThrow();
        weapon.setRemainAmmo(1);
        weapon.setLoadedRound(AmmoItems.stack(HE, 1));
        RoundSpec spec = IndirectFire.specOf(unit);
        if (spec == null) {
            helper.fail("the M777 has no firing solution for " + HE);
            return;
        }

        Vec3 muzzle = IndirectFire.muzzleOf(unit);
        double minElevation = -unit.getXRotMax();
        double maxElevation = -unit.getXRotMin();
        double bearing = bearingShare * Math.min(Math.abs(unit.getYRotMin()), Math.abs(unit.getYRotMax()));
        double range = fraction * BallisticSolver.maxRange(spec);
        double allowed = tolerance * range;
        double dx = -range * Math.sin(Math.toRadians(bearing));
        double dz = range * Math.cos(Math.toRadians(bearing));
        BlockPos rough = BlockPos.containing(muzzle.x + dx, muzzle.y, muzzle.z + dz);

        List<ChunkPos> held = new ArrayList<>();
        ChunkPos centre = new ChunkPos(rough);
        for (int x = -TARGET_RADIUS; x <= TARGET_RADIUS; x++) {
            for (int z = -TARGET_RADIUS; z <= TARGET_RADIUS; z++) {
                held.add(new ChunkPos(centre.x + x, centre.z + z));
            }
        }
        ForcedChunks.set(level, held, true);

        Vec3[] target = new Vec3[1];
        FireSolution[] solution = new FireSolution[1];
        long[] key = {Long.MIN_VALUE};
        long[] shotTick = new long[1];
        List<Vec3[]> track = new ArrayList<>();
        ChunkPos[] midpoint = new ChunkPos[1];
        boolean[] landed = new boolean[1];

        Runnable cleanup = () -> {
            ForcedChunks.set(level, held, false);
            gun.discard();
        };

        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, held))
                .thenExecute(() -> {
                    int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, rough.getX(), rough.getZ());
                    target[0] = new Vec3(rough.getX() + 0.5, ground, rough.getZ() + 0.5);
                    GunLaying laying = unit.indirectFire();
                    laying.setMode(LayingMode.AUTO);
                    for (FireArc arc : new FireArc[]{FireArc.LOW, FireArc.HIGH}) {
                        laying.setArc(arc);
                        if (IndirectFire.solveTo(unit, target[0]) && laying.elevation() >= minElevation - 1.0E-6
                                && laying.elevation() <= maxElevation + 1.0E-6) {
                            solution[0] = laying.solution();
                            break;
                        }
                    }
                    if (solution[0] == null) {
                        cleanup.run();
                        helper.fail(String.format(Locale.ROOT, "no arc lays on %s from %s inside the stops %.1f..%.1f",
                                target[0], muzzle, minElevation, maxElevation));
                        return;
                    }
                    midpoint[0] = new ChunkPos(BlockPos.containing(
                            (muzzle.x + target[0].x) / 2, 0, (muzzle.z + target[0].z) / 2));
                })
                .thenWaitUntil(() -> {
                    IndirectFire.lay(unit);
                    var rot = unit.worldRot();
                    double error = unit.indirectFire().error(-rot.x, rot.y);
                    helper.assertTrue(error <= LAID_TOLERANCE, String.format(Locale.ROOT,
                            "tick %d bore %.3f/%.3f, laid %.3f/%.3f, error %.3f", helper.getTick(), -rot.x, rot.y,
                            unit.indirectFire().elevation(), unit.indirectFire().azimuth(), error));
                })
                .thenExecute(() -> {
                    if (unloadedBetween && level.getChunkSource().getChunkNow(midpoint[0].x, midpoint[0].z) != null) {
                        cleanup.run();
                        helper.fail("premise: the midpoint chunk " + midpoint[0] + " is loaded before the shot");
                        return;
                    }
                    shotTick[0] = level.getGameTime();
                    boolean fired = weapon.shoot(new ArrayList<>(List.of(unit.aimContext())), null);
                    AABB near = new AABB(unit.aimContext().from, unit.aimContext().from).inflate(8.0);
                    long[] rounds = Rounds.within(level, near);
                    if (!fired || rounds.length != 1) {
                        cleanup.run();
                        helper.fail("fired " + fired + ", rounds at the muzzle " + rounds.length);
                        return;
                    }
                    key[0] = rounds[0];
                    helper.onEachTick(() -> {
                        if (key[0] == Long.MIN_VALUE || landed[0]) {
                            return;
                        }
                        Vec3 at = Rounds.position(level, key[0]);
                        if (at == null) {
                            landed[0] = true;
                            return;
                        }
                        if (track.isEmpty() || !track.get(track.size() - 1)[0].equals(at)) {
                            track.add(new Vec3[]{at, Rounds.velocity(level, key[0])});
                        }
                    });
                })
                .thenWaitUntil(() -> helper.assertTrue(landed[0], "round still flying, " + track.size() + " ticks"))
                .thenExecute(() -> {
                    long flown = level.getGameTime() - shotTick[0];
                    cleanup.run();
                    if (track.isEmpty()) {
                        helper.fail("the round was never seen in flight");
                        return;
                    }
                    Vec3[] last = track.get(track.size() - 1);
                    Vec3 at = last[0];
                    Vec3 v = last[1];
                    double t = v.y < 0 ? Math.max(0.0, (at.y - target[0].y) / -v.y) : 0.0;
                    Vec3 impact = at.add(v.scale(t));
                    double miss = Math.hypot(impact.x - target[0].x, impact.z - target[0].z);

                    Vec3 laid = new Vec3(0, Math.sin(Math.toRadians(solution[0].elevationDegrees())),
                            Math.cos(Math.toRadians(solution[0].elevationDegrees()))).scale(spec.muzzleSpeed());
                    Vec3 expected = Trajectory.velocityAt(laid, spec, track.size());
                    double expectedDive = Math.toDegrees(Math.atan2(-expected.y, expected.horizontalDistance()));
                    double dive = Math.toDegrees(Math.atan2(-v.y, v.horizontalDistance()));

                    if (miss > allowed) {
                        helper.fail(String.format(Locale.ROOT,
                                "landed %.1f blocks from the target (impact %s, target %s, laid %.3f deg / %.3f deg, flight %d ticks, solver %.0f)",
                                miss, impact, target[0], solution[0].elevationDegrees(), solution[0].azimuthDegrees(),
                                flown, solution[0].flightTicks()));
                    } else if (Math.abs(dive - expectedDive) > DIVE_TOLERANCE) {
                        helper.fail(String.format(Locale.ROOT, "hit at a %.2f deg dive, the solution says %.2f", dive,
                                expectedDive));
                    } else if (Math.abs(track.size() - solution[0].flightTicks()) > 3.0) {
                        helper.fail(String.format(Locale.ROOT, "flew %d ticks, the solution says %.1f",
                                track.size(), solution[0].flightTicks()));
                    } else {
                        CombinedAssault.LOGGER.info(String.format(Locale.ROOT,
                                "M777 mission range %.0f: miss %.2f of %.1f blocks, dive %.2f vs %.2f deg, flight %d ticks",
                                range, miss, allowed, dive, expectedDive, track.size()));
                        helper.succeed();
                    }
                });
    }

    private static AbstractVehicle spawn(GameTestHelper helper) {
        BaseVehicleData<?> data = CommonAssetsManager.vehicleDataManager().getVehicleData(M777).orElse(null);
        if (data == null) {
            helper.fail(M777 + " is not in the roster");
            return null;
        }
        BlockPos at = helper.absolutePos(new BlockPos(1, 6, 1));
        AbstractVehicle vehicle = data.construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        vehicle.setDisplayId(M777);
        vehicle.setNoGravity(true);
        helper.getLevel().addFreshEntity(vehicle);
        return vehicle;
    }
}

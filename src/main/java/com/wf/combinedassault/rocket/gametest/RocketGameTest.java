package com.wf.combinedassault.rocket.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@PrefixGameTestTemplate(false)
public class RocketGameTest {

    private static final String TEMPLATE = "empty";
    private static final int LANE_X = 18000, LANE_PITCH = 160, PAD = 6;
    private static final double SPACE = 1900, ALOFT = 2600;
    /** Booster off the core's axis, joined. */
    private static final double JOINED = 2.45;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void aFuelledRocketStandsOnItsPad(GameTestHelper helper) {
        RocketVehicle rocket = onPad(helper, 0);
        stacked(helper, rocket);
        double floor = rocket.getY();
        helper.startSequence().thenIdle(200).thenExecute(() -> {
            String state = state(rocket);
            int stages = rocket.stages().size();
            stacked(helper, rocket);
            boolean stands = rocket.tilt() < 0.5 && Math.abs(rocket.getY() - floor) < 0.3 && rocket.physicsEngine.mass > 300_000;
            clear(helper, 0, List.of(rocket));
            helper.assertTrue(stages == 7 && stands, state);
        }).thenSucceed();
    }

    /** Boosters off at the edge of space, then the third stage leaves the core. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 1600)
    public static void aRocketClimbsToSpaceAndDropsItsStages(GameTestHelper helper) {
        RocketVehicle core = onPad(helper, 1);
        List<RocketVehicle> all = core.stages();
        RocketVehicle third = all.stream().filter(s -> s.getVehicleId().getPath().equals("soyuz_third_stage")).findFirst().orElseThrow();
        List<RocketVehicle> boosters = all.stream().filter(s -> s.getVehicleId().getPath().equals("soyuz_booster")).toList();
        double[] at = new double[3];
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    at[0] = helper.getLevel().getGameTime();
                    core.stage();
                })
                .thenWaitUntil(() -> helper.assertTrue(core.getY() > SPACE, state(core)))
                .thenExecute(() -> {
                    CombinedAssault.LOGGER.info("[rocket] space after {} t: {}", helper.getLevel().getGameTime() - at[0], state(core));
                    helper.assertTrue(core.tilt() < 1, "leans " + state(core));
                    helper.assertTrue(core.fuel() < 90_100 - 313 * 20, "burns fuel " + core.fuel());
                    at[1] = core.getDeltaMovement().y;
                    helper.assertTrue(core.stage() == core, "core flies on");
                    helper.assertTrue(core.stages().size() == 3, "stages left " + core.stages().size());
                    for (RocketVehicle booster : boosters) {
                        helper.assertTrue(!VehicleHarness.isHarnessed(booster) && !booster.lit(), "booster let go");
                        helper.assertTrue(Math.abs(booster.getDeltaMovement().y - at[1]) < 0.05, "keeps its speed " + booster.getDeltaMovement());
                    }
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    for (RocketVehicle booster : boosters) {
                        double out = Math.hypot(booster.getX() - core.getX(), booster.getZ() - core.getZ());
                        helper.assertTrue(out > JOINED + 0.5 && !booster.isDestroyed(), "booster " + out + " m off, " + state(booster));
                    }
                    helper.assertTrue(core.tilt() < 1 && !core.isDestroyed(), "after boosters " + state(core));
                    helper.assertTrue(core.stage() == third, "third stage flies on");
                    at[2] = third.getY() - core.getY();
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    String state = state(third) + " | " + state(core);
                    double gap = third.getY() - core.getY() - at[2];
                    boolean flies = third.lit() && !core.lit() && third.stages().size() == 2 && third.tilt() < 2;
                    clear(helper, 1, all);
                    helper.assertTrue(gap > 5 && flies, "gap " + gap + " " + state);
                })
                .thenSucceed();
    }

    /** Nothing loaded around it, then set down far off, as an edge between two faces of a planet does. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void aRocketAloftFliesOnOverAnEdge(GameTestHelper helper) {
        RocketVehicle rocket = onPad(helper, 10);
        List<RocketVehicle> all = rocket.stages();
        Turn turn = Turn.shift(0, 1088);
        double[] at = new double[2];
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(rocket::stage)
                .thenIdle(20)
                .thenExecute(() -> {
                    double up = ALOFT - rocket.getY();
                    all.forEach(part -> part.setPos(part.position().add(0, up, 0)));
                })
                .thenWaitUntil(() -> helper.assertTrue(rocket.isAlwaysTicking(), "not aloft " + state(rocket)))
                .thenIdle(5)
                .thenExecute(() -> {
                    for (RocketVehicle part : all) {
                        part.setPos(turn.point(part.position()));
                        part.setDeltaMovement(turn.direction(part.getDeltaMovement()));
                        part.crossed(turn);
                    }
                    at[0] = rocket.fuel();
                    at[1] = rocket.getY();
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    String state = state(rocket);
                    boolean flies = rocket.fuel() < at[0] && rocket.getY() > at[1] + 5 && rocket.stages().size() == 7;
                    stacked(helper, rocket);
                    clear(helper, 10, all);
                    helper.assertTrue(flies, "stands still " + state);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void aJoinedRocketTurnsWholeForSpace(GameTestHelper helper) {
        RocketVehicle rocket = onPad(helper, 9);
        helper.startSequence().thenIdle(40).thenExecute(() -> {
            List<AbstractVehicle> all = rocket.stages().getLast().crossesSpaceWith();
            AbstractVehicle top = all.getLast();
            ArmorStand rider = new ArmorStand(helper.getLevel(), top.getX(), top.getY(), top.getZ());
            helper.getLevel().addFreshEntity(rider);
            boolean seated = rider.startRiding(top, true);
            List<Vec3> arms = all.stream().map(part -> part.position().subtract(rocket.position())).toList();
            Quaterniond turn = new Quaterniond().rotateYXZ(2.1, -0.9, 0.7);
            all.forEach(part -> part.turnForSpace(turn));
            rocket.updateOBBs();
            VehicleHarness.applyChildren(rocket);
            double off = 0;
            for (int i = 0; i < all.size(); i++) {
                Vector3d arm = turn.transform(new Vector3d(arms.get(i).x, arms.get(i).y, arms.get(i).z));
                Vec3 at = all.get(i).position().subtract(rocket.position());
                off = Math.max(off, arm.distance(at.x, at.y, at.z));
            }
            Vec3 sits = rider.position();
            top.positionRider(rider);
            double left = rider.position().distanceTo(sits);
            rider.discard();
            boolean leads = all.getFirst() == rocket && all.containsAll(rocket.stages());
            clear(helper, 9, List.of(rocket));
            helper.assertTrue(leads, "goes along: " + all.size());
            helper.assertTrue(off < 0.02, "parts off by " + off);
            helper.assertTrue(seated && left < 0.02, "rider left behind by " + left);
        }).thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 800)
    public static void aRocketTurnsAsAsked(GameTestHelper helper) {
        RocketVehicle rocket = onPad(helper, 2);
        List<RocketVehicle> all = rocket.stages();
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(rocket::stage)
                .thenIdle(100)
                .thenExecute(() -> rocket.turn(new Vector3d(Math.toRadians(3), 0, 0)))
                .thenIdle(100)
                .thenExecute(() -> {
                    String state = state(rocket);
                    double tilt = rocket.tilt();
                    clear(helper, 2, all);
                    helper.assertTrue(tilt > 10 && tilt < 17, "asked 15 degrees: " + state);
                })
                .thenSucceed();
    }

    /** Let go where nothing is loaded: falls without terrain, then onto it. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 2400)
    public static void aBoosterFallsFromAboveAllChunksOntoTheGround(GameTestHelper helper) {
        RocketVehicle core = onPad(helper, 3);
        ServerLevel level = helper.getLevel();
        List<RocketVehicle> all = core.stages();
        RocketVehicle booster = all.stream().filter(s -> s.getVehicleId().getPath().equals("soyuz_booster")).findFirst().orElseThrow();
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(core::stage)
                .thenWaitUntil(() -> helper.assertTrue(core.getY() > 2900, state(core)))
                .thenExecute(() -> {
                    helper.assertTrue(core.isAlwaysTicking() && booster.isAlwaysTicking(), "held by chunks");
                    force(level, base(helper, 3), false);
                    core.stage();
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(!booster.isRemoved() && booster.isAlwaysTicking(), "lost " + booster.getRemovalReason());
                    all.stream().filter(r -> r != booster).toList().forEach(RocketVehicle::discard);
                })
                .thenWaitUntil(() -> helper.assertTrue(booster.onGround() || booster.isDestroyed(), state(booster)))
                .thenExecute(() -> {
                    int ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                            booster.getBlockX(), booster.getBlockZ());
                    String state = state(booster) + ", ground " + ground + ", removed " + booster.getRemovalReason();
                    boolean down = !booster.isRemoved() && !booster.isAlwaysTicking() && Math.abs(booster.getY() - ground) < 8;
                    booster.discard();
                    clear(helper, 3, List.of());
                    helper.assertTrue(down, state);
                })
                .thenSucceed();
    }

    private static String state(RocketVehicle r) {
        return String.format(Locale.ROOT, "%s at %s, %.1f m/s, tilt %.2f, %.0f kg, hp %.0f", r.getVehicleId(), r.position(),
                r.getDeltaMovement().length() * 20, r.tilt(), r.physicsEngine.mass, r.getHealth());
    }

    private static BlockPos base(GameTestHelper helper, int lane) {
        return helper.absolutePos(BlockPos.ZERO).offset(LANE_X + lane * LANE_PITCH, 4, 0);
    }

    private static RocketVehicle onPad(GameTestHelper helper, int lane) {
        ServerLevel level = helper.getLevel();
        BlockPos base = base(helper, lane);
        force(level, base, true);
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-PAD, -1, -PAD), base.offset(PAD, -1, PAD))) {
            level.setBlock(at, Blocks.STONE.defaultBlockState(), 2);
        }
        return RocketVehicle.assemble(level, CombinedAssault.modLocation("soyuz_core"),
                new Vec3(base.getX() + 0.5, base.getY() + 1, base.getZ() + 0.5), 0);
    }

    private static void stacked(GameTestHelper helper, RocketVehicle rocket) {
        for (RocketVehicle part : rocket.stages()) {
            double up = part.getY() - rocket.getY();
            double wanted = switch (part.getVehicleId().getPath()) {
                case "soyuz_third_stage" -> 27.8;
                case "soyuz_payload" -> 34.5;
                default -> 0;
            };
            helper.assertTrue(Math.abs(up - wanted) < 0.05 && part.position().subtract(rocket.position()).horizontalDistance() < 3,
                    part.getVehicleId() + " at " + part.position() + ", core at " + rocket.position());
        }
    }

    private static void clear(GameTestHelper helper, int lane, List<RocketVehicle> rockets) {
        rockets.stream().map(RocketVehicle::payload).filter(Objects::nonNull).distinct().toList().forEach(AbstractVehicle::discard);
        rockets.stream().flatMap(r -> r.stages().stream()).distinct().toList().forEach(RocketVehicle::discard);
        BlockPos base = base(helper, lane);
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-PAD, -1, -PAD), base.offset(PAD, -1, PAD))) {
            helper.getLevel().setBlock(at, Blocks.AIR.defaultBlockState(), 2);
        }
        force(helper.getLevel(), base, false);
    }

    private static void force(ServerLevel level, BlockPos at, boolean forced) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                ForcedChunks.set(level, (at.getX() >> 4) + dx, (at.getZ() >> 4) + dz, forced);
            }
        }
    }
}

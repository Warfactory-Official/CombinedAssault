package com.wf.combinedassault.rocket.ground.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.car.Erector;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.gametest.TrainGameTest;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.rocket.ground.PadBlockEntity;
import com.wf.combinedassault.rocket.ground.PadContent;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@PrefixGameTestTemplate(false)
public class PadGameTest {

    private static final String TEMPLATE = "empty";
    private static final String BATCH = "rocket_pad";
    /** Upright rocket axis ahead of the erector's middle; base from the track's line. */
    private static final double AXIS = 20, BASE = -2.64;
    /** Heading of the upright rocket from its car's: the tower's arm ends at the capsule's hatch. */
    private static final float HATCH = 90;

    /** What one test lays and spawns. */
    /** Floats step by whole blocks there; middle of a chunk, as the lanes. */
    private static final int FAR = 13_000_008;

    private static final class Site {
        final ServerLevel level;
        final Vec3 from;
        final List<ChunkPos> chunks;
        int edge = -1;
        RailCar car;
        RocketVehicle rocket;
        List<RocketVehicle> stages = List.of();
        BlockPos pad;

        Site(GameTestHelper helper, int lane) {
            this(helper, TrainGameTest.lane(helper, lane));
        }

        Site(GameTestHelper helper, Vec3 from) {
            level = helper.getLevel();
            this.from = from;
            chunks = ForcedChunks.along(from.add(-16, 0, -48), from.add(16, 0, 200));
            ForcedChunks.set(level, chunks, true);
        }

        void track(GameTestHelper helper, double length, double carAt) {
            edge = TrainGameTest.lay(helper, from, length);
            car = TrainGameTest.car(helper, "rail_rocket_erector", from.add(0, 0.5, carAt));
        }

        void load() {
            rocket = RocketVehicle.assemble(level, CombinedAssault.modLocation("soyuz_core"), car.position(), 0);
            stages = rocket.stages();
            MountPointInfo point = car.mountPoints.stream().filter(p -> p.id.equals(Erector.POINT)).findFirst().orElseThrow();
            if (!VehicleHarness.mount(rocket, car, point)) {
                throw new IllegalStateException("not loaded");
            }
        }

        void padUnder(BlockPos at) {
            pad = at;
            level.setBlockAndUpdate(pad, PadContent.PAD.get().defaultBlockState());
        }

        Vec3 top() {
            return Vec3.atBottomCenterOf(pad.above());
        }

        void stand() {
            rocket = RocketVehicle.assemble(level, CombinedAssault.modLocation("soyuz_core"), top(), 0);
            stages = rocket.stages();
        }

        PadBlockEntity entity(GameTestHelper helper) {
            helper.assertTrue(level.getBlockEntity(pad) instanceof PadBlockEntity, "no pad");
            return (PadBlockEntity) level.getBlockEntity(pad);
        }

        void clear() {
            stages.stream().map(RocketVehicle::payload).filter(java.util.Objects::nonNull).distinct().toList()
                    .forEach(AbstractVehicle::discard);
            stages.forEach(RocketVehicle::discard);
            if (car != null) {
                car.discard();
            }
            if (pad != null) {
                level.removeBlock(pad, false);
            }
            ForcedChunks.set(level, chunks, false);
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, batch = BATCH, timeoutTicks = 1200)
    public static void anErectorHaulsARocketAndStandsItUp(GameTestHelper helper) {
        Site site = new Site(helper, 70);
        double[] went = new double[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(site.level, site.chunks))
                .thenExecute(() -> site.track(helper, 200, 40))
                .thenWaitUntil(() -> helper.assertTrue(site.car.isRailed(), "not on the track"))
                .thenExecute(site::load)
                .thenIdle(40)
                .thenExecute(() -> {
                    double mass = RailLevel.get(site.level).trains().of(site.car.getUUID()).consist().mass(0);
                    helper.assertTrue(mass > 60_000 + 300_000, "the rocket is not the car's load: " + mass);
                    helper.assertTrue(Math.abs(site.rocket.tilt() - 90) < 0.5, "not lying " + site.rocket.tilt());
                    went[0] = site.car.getZ();
                    RailLevel.get(site.level).trains().of(site.car.getUUID()).consist().push(8);
                })
                .thenIdle(40)
                .thenWaitUntil(() -> helper.assertTrue(
                        RailLevel.get(site.level).trains().of(site.car.getUUID()).consist().speed(0) == 0, "still rolling"))
                .thenExecute(() -> {
                    helper.assertTrue(site.car.getZ() > went[0] + 5, "did not move");
                    site.car.erector().raise(true);
                })
                .thenWaitUntil(() -> helper.assertTrue(site.car.erector().angle() == Erector.RAISED, "raising"))
                .thenIdle(5)
                .thenExecute(() -> {
                    Vec3 off = site.rocket.position().subtract(site.car.position());
                    String state = String.format(Locale.ROOT, "tilt %.2f, off the car %s", site.rocket.tilt(), off);
                    helper.assertTrue(site.rocket.tilt() < 0.5 && Math.abs(off.x) < 0.1 && Math.abs(off.z - AXIS) < 0.1
                            && Math.abs(site.rocket.getY() - site.from.y - BASE) < 0.1, state);
                    helper.assertTrue(Math.abs(Mth.wrapDegrees(site.rocket.getYRot() - site.car.getYRot() - HATCH)) < 1,
                            "hatch away from the tower, heading " + site.rocket.getYRot());
                    for (RocketVehicle part : site.stages) {
                        if (part.getVehicleId().getPath().equals("soyuz_third_stage")) {
                            helper.assertTrue(Math.abs(part.getY() - site.rocket.getY() - 27.8) < 0.1, "third stage " + part.position());
                        }
                    }
                    site.clear();
                })
                .thenSucceed();
    }

    /** Track ends 5 m short of a launch pad's axis. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, batch = BATCH, timeoutTicks = 600)
    public static void anErectorStopsInLineWithThePad(GameTestHelper helper) {
        Site site = new Site(helper, 79);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(site.level, site.chunks))
                .thenExecute(() -> site.track(helper, 80, 62))
                .thenWaitUntil(() -> helper.assertTrue(site.car.isRailed(), "not on the track"))
                .thenExecuteFor(200, () -> RailLevel.get(site.level).trains().of(site.car.getUUID()).consist().push(0.4))
                .thenExecute(() -> {
                    double off = site.from.z + 80 + 5 - AXIS - site.car.getZ();
                    helper.assertTrue(site.car.isRailed() && Math.abs(off) < 0.05, "off by " + off);
                    site.clear();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, batch = BATCH, timeoutTicks = 1200)
    public static void aHalfRaisedRocketSurvivesBeingStowed(GameTestHelper helper) {
        Site site = new Site(helper, 71);
        java.util.UUID[] ids = new java.util.UUID[2];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(site.level, site.chunks))
                .thenExecute(() -> site.track(helper, 120, 40))
                .thenWaitUntil(() -> helper.assertTrue(site.car.isRailed(), "not on the track"))
                .thenExecute(site::load)
                .thenIdle(40)
                .thenExecute(() -> site.car.erector().raise(true))
                .thenWaitUntil(() -> helper.assertTrue(site.car.erector().angle() > 30, "raising"))
                .thenExecute(() -> {
                    ids[0] = site.car.getUUID();
                    ids[1] = site.rocket.getUUID();
                    ForcedChunks.set(site.level, site.chunks, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(site.car.isRemoved() && site.rocket.isRemoved(),
                        "still loaded"))
                .thenExecute(() -> ForcedChunks.set(site.level, site.chunks, true))
                .thenWaitUntil(() -> {
                    helper.assertTrue(site.level.getEntity(ids[0]) instanceof RailCar, "car not back");
                    helper.assertTrue(site.level.getEntity(ids[1]) instanceof RocketVehicle back && VehicleHarness.isMounted(back)
                            && back.stages().size() == 7, "rocket not back on it whole");
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    site.car = (RailCar) site.level.getEntity(ids[0]);
                    site.rocket = (RocketVehicle) site.level.getEntity(ids[1]);
                    site.stages = site.rocket.stages();
                    double angle = site.car.erector().angle();
                    helper.assertTrue(angle > 30 && Math.abs(90 - angle - site.rocket.tilt()) < 1,
                            "boom " + angle + ", tilt " + site.rocket.tilt());
                })
                .thenWaitUntil(() -> helper.assertTrue(site.car.erector().angle() == Erector.RAISED && site.rocket.tilt() < 0.5,
                        "does not finish raising"))
                .thenExecute(site::clear)
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, batch = BATCH, timeoutTicks = 400)
    public static void aClampedRocketDoesNotIgnite(GameTestHelper helper) {
        Site site = new Site(helper, 72);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(site.level, site.chunks))
                .thenExecute(() -> site.track(helper, 80, 40))
                .thenWaitUntil(() -> helper.assertTrue(site.car.isRailed(), "not on the track"))
                .thenExecute(site::load)
                .thenIdle(20)
                .thenExecute(() -> site.rocket.stage())
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(site.rocket.presses() == 0 && site.rocket.launched() == 0
                            && VehicleHarness.isMounted(site.rocket), "ignited on the car");
                    helper.assertTrue(site.stages.stream().allMatch(part -> part.burn() == 0), "burns");
                    site.clear();
                })
                .thenSucceed();
    }

    /** Rail car -> pad -> fuel -> drain -> fuel -> launch. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, batch = BATCH, timeoutTicks = 3600)
    public static void aPadTakesFuelsAndLetsGo(GameTestHelper helper) {
        Site site = new Site(helper, 73);
        double[] held = new double[2];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(site.level, site.chunks))
                .thenExecute(() -> site.track(helper, 80, 19))
                .thenWaitUntil(() -> helper.assertTrue(site.car.isRailed(), "not on the track"))
                .thenExecute(() -> {
                    site.load();
                    site.rocket.empty();
                    Vec3 axis = site.car.position().add(0, 0, AXIS);
                    site.padUnder(BlockPos.containing(axis.x, site.from.y - 4, axis.z));
                    site.car.erector().raise(true);
                })
                .thenWaitUntil(() -> helper.assertTrue(site.rocket.clampedByPad() && !VehicleHarness.isMounted(site.rocket),
                        "the pad has not taken it, tilt " + site.rocket.tilt() + ", at " + site.rocket.position()))
                .thenExecute(() -> site.car.erector().raise(false))
                .thenWaitUntil(() -> helper.assertTrue(site.stages.stream().allMatch(part -> part.room() < 1), "filling"))
                .thenExecute(() -> {
                    helper.assertTrue(site.rocket.position().distanceTo(site.top()) < 0.01, "not settled " + site.rocket.position());
                    helper.assertTrue(site.entity(helper).pad().arms(1) == 1, "arms open");
                    held[0] = site.rocket.fuel();
                    site.entity(helper).pad().drain(true);
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    helper.assertTrue(site.stages.stream().anyMatch(part -> part.room() > 1000), "not drained");
                    site.entity(helper).pad().drain(false);
                })
                .thenWaitUntil(() -> helper.assertTrue(site.stages.stream().allMatch(part -> part.room() < 1), "filling again"))
                .thenExecute(() -> {
                    held[1] = site.rocket.getY();
                    site.rocket.stage();
                })
                .thenWaitUntil(() -> helper.assertTrue(!site.rocket.clampedByPad() && site.rocket.getY() > held[1] + 20,
                        "on the pad at " + site.rocket.getY()))
                .thenExecute(() -> {
                    helper.assertTrue(site.rocket.stages().size() == 7 && !site.rocket.isDestroyed(), "broke up");
                    helper.assertTrue(site.entity(helper).pad().held() == null, "arms still hold");
                    site.clear();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, batch = BATCH, timeoutTicks = 400)
    public static void armsStayShutOnAnEngineFailure(GameTestHelper helper) {
        Site site = new Site(helper, 74);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(site.level, site.chunks))
                .thenExecute(() -> {
                    site.padUnder(BlockPos.containing(site.from));
                    site.stand();
                })
                .thenWaitUntil(() -> helper.assertTrue(site.rocket.clampedByPad(), "not taken"))
                .thenExecute(() -> {
                    RocketVehicle booster = site.stages.stream()
                            .filter(part -> part.getVehicleId().getPath().equals("soyuz_booster")).findFirst().orElseThrow();
                    booster.load(-booster.fuel());
                    site.entity(helper).pad().drain(true);
                    site.rocket.stage();
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    helper.assertTrue(site.rocket.clampedByPad() && Math.abs(site.rocket.getY() - site.top().y) < 0.01,
                            "let go at " + site.rocket.getY());
                    site.rocket.stage();
                    helper.assertTrue(site.rocket.presses() == 1, "staged while held");
                    site.clear();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, batch = BATCH, timeoutTicks = 400)
    public static void aFuelledRocketDestroyedWrecksThePad(GameTestHelper helper) {
        Site site = new Site(helper, 75);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(site.level, site.chunks))
                .thenExecute(() -> {
                    site.padUnder(BlockPos.containing(site.from));
                    site.stand();
                })
                .thenWaitUntil(() -> helper.assertTrue(site.rocket.clampedByPad(), "not taken"))
                .thenExecute(() -> site.rocket.setDestroyed())
                .thenWaitUntil(() -> helper.assertTrue(site.level.getBlockState(site.pad).isAir(), "the pad stands"))
                .thenExecute(site::clear)
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, batch = BATCH, timeoutTicks = 600)
    public static void aRocketWithoutAPadFliesAsBefore(GameTestHelper helper) {
        Site site = new Site(helper, 76);
        double[] floor = new double[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(site.level, site.chunks))
                .thenExecute(() -> {
                    site.pad = BlockPos.containing(site.from);
                    site.level.setBlockAndUpdate(site.pad, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    site.stand();
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(!site.rocket.clamped() && !site.rocket.clampedByPad(), "held by nothing");
                    helper.assertTrue(site.rocket.fuel() > 90_000, "starts full");
                    floor[0] = site.rocket.getY();
                    site.rocket.stage();
                })
                .thenWaitUntil(() -> helper.assertTrue(site.rocket.getY() > floor[0] + 20, "on the ground"))
                .thenExecute(site::clear)
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, batch = BATCH, timeoutTicks = 800)
    public static void aLoadOverhangingItsCarStopsAtABlock(GameTestHelper helper) {
        Site site = new Site(helper, Vec3.atBottomCenterOf(BlockPos.containing(FAR, TrainGameTest.lane(helper, 77).y, FAR - 8)));
        double[] box = new double[1];
        BlockPos block = BlockPos.containing(site.from.add(0, 5, 20));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(site.level, site.chunks))
                .thenExecute(() -> site.track(helper, 200, 70))
                .thenWaitUntil(() -> helper.assertTrue(site.car.isRailed(), "not on the track"))
                .thenExecute(site::load)
                .thenIdle(40)
                .thenExecute(() -> {
                    site.level.setBlockAndUpdate(block, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    box[0] = site.car.getZ() - site.stages.stream().mapToDouble(s -> s.getMainCubeOBB().obb().bounds().minZ).min().orElseThrow();
                    helper.assertTrue(box[0] > 17.5 + 5, "does not overhang: " + box[0]);
                })
                .thenExecuteFor(300, () -> {
                    var train = RailLevel.get(site.level).trains().of(site.car.getUUID());
                    if (Math.abs(train.consist().speed(0)) < 2) {
                        train.consist().push(train.cars().getFirst().turned() ? 2 : -2);
                    }
                })
                .thenExecute(() -> {
                    double nose = site.car.getZ() - box[0];
                    double face = block.getZ() + 1;
                    site.level.removeBlock(block, false);
                    helper.assertTrue(nose > face - 0.3 && nose < face + 2.5, "nose at " + nose + ", block face at " + face);
                })
                .thenExecute(site::clear)
                .thenSucceed();
    }
}

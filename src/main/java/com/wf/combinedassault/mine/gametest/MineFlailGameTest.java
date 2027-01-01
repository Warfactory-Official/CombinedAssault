package com.wf.combinedassault.mine.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.mine.MineFlailUnit;
import com.wf.combinedassault.weapon.VehicleTool;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.mine.api.MineItem;
import com.wf.wflib.mine.api.MineEntity;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Aardvark against buried anti-tank mines, and up a one-block step. */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class MineFlailGameTest {

    private static final String TEMPLATE = "empty";
    private static final int LANE_Z = 7400;
    private static final int LANE_PITCH = 160;
    private static final int LENGTH = 90;
    private static final int HALF_WIDTH = 6;
    /** Settling, and the flail's way down. */
    private static final int SETTLE = 110;
    private static final int RUN = 320;
    private static final int FIRST_MINE = 14;
    private static final int GAP = 5;
    private static final int MINES = 8;
    /** Hull left after {@link #MINES} mines. */
    private static final float SOUND = 0.7f;

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 120)
    public static void aMineFlailClearsARowOfMines(GameTestHelper helper) {
        Lane lane = lane(helper, 0, 0);
        ServerLevel level = helper.getLevel();
        List<MineEntity> mines = new ArrayList<>();
        double[] nearest = {LENGTH};
        helper.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    for (int i = 0; i < MINES; i++) {
                        mines.add(bury(level, lane.start, i % 3 - 1, FIRST_MINE + i * GAP));
                    }
                    lane.flail().setOn(true);
                })
                .thenIdle(SETTLE)
                .thenExecute(() -> lane.vehicle.toggleEngine(true))
                .thenExecuteFor(RUN, () -> {
                    lane.vehicle.operatorChannel.set(lane.driver);
                    lane.vehicle.controlUnit.forward = lane.vehicle.getZ() - lane.start.getZ() < FIRST_MINE + MINES * GAP;
                    for (MineEntity mine : mines) {
                        if (!mine.isRemoved()) {
                            nearest[0] = Math.min(nearest[0], mine.getZ() - lane.vehicle.getZ());
                        }
                    }
                })
                .thenExecute(() -> {
                    long left = mines.stream().filter(mine -> !mine.isRemoved()).count();
                    float hull = lane.vehicle.getHealth() / lane.vehicle.getMaxHealth();
                    double moved = lane.vehicle.getZ() - lane.start.getZ();
                    String report = String.format("%d of %d mines left, nearest %.2f ahead, hull %.2f, crew %.1f of %.1f, moved %.1f, wreck %s",
                            left, MINES, nearest[0], hull, lane.driver.getHealth(), lane.driver.getMaxHealth(), moved, lane.vehicle.isRemoved());
                    lane.end(mines);
                    if (left > 0 || nearest[0] < 2.5 || hull < SOUND || moved < FIRST_MINE + (MINES - 1) * GAP) {
                        helper.fail(report);
                    }
                    CombinedAssault.LOGGER.info("[flail] {}", report);
                })
                .thenSucceed();
    }

    /** Mine under the drum: raised or still, the flail leaves it; lowered + turning, it goes off. */
    @GameTest(template = TEMPLATE, timeoutTicks = 3 * SETTLE + 200)
    public static void aMineFlailBeatsOnlyLoweredAndTurning(GameTestHelper helper) {
        Lane lane = lane(helper, 1, 0);
        List<MineEntity> mines = new ArrayList<>();
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    mines.add(bury(helper.getLevel(), lane.start, 0, 4));
                    lane.vehicle.toggleEngine(true);
                })
                .thenIdle(SETTLE)
                .thenExecute(() -> {
                    lane.check(helper, mines, lane.vehicle.isEngineOn(), "engine did not start");
                    lane.check(helper, mines, !mines.getFirst().isRemoved(), "a raised flail set the mine off");
                    lane.vehicle.toggleEngine(false);
                    WeaponUnit station = (WeaponUnit) lane.vehicle.getPartUnit("driver").orElseThrow();
                    lane.check(helper, mines, station.getCurrentWeapon().orElse(null) instanceof VehicleTool tool && !tool.spinning(), "no idle flail on the driver's weapon key");
                    lane.flail().setOn(true);
                    lane.check(helper, mines, ((VehicleTool) station.getCurrentWeapon().orElseThrow()).spinning(), "the weapon row does not follow the lever");
                })
                .thenIdle(SETTLE)
                .thenExecute(() -> {
                    lane.check(helper, mines, !mines.getFirst().isRemoved(), "a still drum set the mine off");
                    lane.vehicle.toggleEngine(true);
                })
                .thenIdle(SETTLE)
                .thenExecute(() -> {
                    lane.check(helper, mines, mines.getFirst().isRemoved(), "the turning drum left the mine");
                    lane.end(mines);
                })
                .thenSucceed();
    }

    /** Hull short of an edge, drum past it. */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void aMineFlailReachesOverAnEdge(GameTestHelper helper) {
        Lane lane = lane(helper, 4, 0);
        List<MineEntity> mines = new ArrayList<>();
        int x = lane.start.getX();
        int z = lane.start.getZ();
        Ground ground = new Folded(z + 3, z + 30, new Turn(0, -1, 1, 0, x + z + 5.0, z - x + 54.0));
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    mines.add(bury(helper.getLevel(), lane.start, 0, 54));
                    lane.flail().beat(helper.getLevel(), Ground.FLAT);
                    lane.check(helper, mines, !mines.getFirst().isRemoved(), "the drum reached 50 blocks over flat ground");
                    lane.flail().beat(helper.getLevel(), ground);
                    lane.check(helper, mines, mines.getFirst().isRemoved(), "the drum left the mine past the edge");
                    lane.end(mines);
                })
                .thenSucceed();
    }

    /** Edge at z = {@code edge}; the ground past it lies beyond z = {@code other}. */
    private record Folded(double edge, double other, Turn turn) implements Ground {

        @Override
        public Turn view(double fromX, double fromZ, double x, double z) {
            return fromZ > other == z > other ? Turn.NONE : z > other ? turn.inverse() : turn;
        }

        @Override
        public Turn leaving(double fromX, double fromZ, double x, double z) {
            return fromZ < other && z > edge ? turn : Turn.NONE;
        }

        @Override
        public double edge(double fromX, double fromZ, double x, double z) {
            return 1.0;
        }

        @Override
        public Vec3 travel(double fromX, double y, double fromZ, double dx, double dz) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<AABB> areas(AABB box) {
            return box.maxZ > edge && box.maxZ < other ? List.of(box, turn.box(box)) : List.of(box);
        }

        @Override
        public List<Turn> within(double x, double z, double reach) {
            return List.of(Turn.NONE);
        }
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aMineFlailClimbsStairsRaised(GameTestHelper helper) {
        climb(helper, 2, false);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 500)
    public static void aMineFlailClimbsStairsLowered(GameTestHelper helper) {
        climb(helper, 3, true);
    }

    /** Four steps, one block each, four blocks long. */
    private static void climb(GameTestHelper helper, int at, boolean lowered) {
        Lane lane = lane(helper, at, 4);
        helper.startSequence()
                .thenIdle(10)
                .thenExecute(() -> lane.flail().setOn(lowered))
                .thenIdle(SETTLE)
                .thenExecute(() -> lane.vehicle.toggleEngine(true))
                .thenExecuteFor(300, () -> {
                    lane.vehicle.operatorChannel.set(lane.driver);
                    lane.vehicle.controlUnit.forward = lane.vehicle.getZ() - lane.start.getZ() < 50;
                })
                .thenExecute(() -> {
                    double up = lane.vehicle.getY() - lane.start.getY() - 1;
                    String report = String.format("lowered %s: %.2f up, %.1f along, pitch %.1f", lowered, up, lane.vehicle.getZ() - lane.start.getZ(), lane.vehicle.getXRot());
                    CombinedAssault.LOGGER.info("[flail] stairs {}", report);
                    lane.end(List.of());
                    if (up < 3.5) {
                        helper.fail(report);
                    }
                })
                .thenSucceed();
    }

    private record Lane(ServerLevel level, BlockPos start, AbstractVehicle vehicle, LivingEntity driver) {

        MineFlailUnit flail() {
            return (MineFlailUnit) vehicle.getPartUnit("flail").orElseThrow();
        }

        void check(GameTestHelper helper, List<MineEntity> mines, boolean held, String problem) {
            if (!held) {
                end(mines);
                helper.fail(problem);
            }
        }

        void end(List<MineEntity> mines) {
            mines.forEach(MineEntity::discard);
            vehicle.discard();
            driver.discard();
            floor(level, start, 0, Blocks.AIR);
            force(level, start, false);
        }
    }

    private static Lane lane(GameTestHelper helper, int lane, int steps) {
        ServerLevel level = helper.getLevel();
        BlockPos start = helper.absolutePos(BlockPos.ZERO).offset(0, 0, LANE_Z + lane * LANE_PITCH);
        force(level, start, true);
        floor(level, start, steps, Blocks.GRASS_BLOCK);
        ResourceLocation id = Ids.of(CombinedAssault.MOD_ID, "aardvark");
        AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                .construct(level, new Vec3(start.getX() + 0.5, start.getY() + 1.1, start.getZ()), 0, 0);
        vehicle.setDisplayId(id);
        level.addFreshEntity(vehicle);
        vehicle.updateOBBs();
        vehicle.setEnergy(vehicle.energyInfo.capacityUnits());
        ArmorStand driver = new ArmorStand(level, vehicle.getX(), vehicle.getY() + 2, vehicle.getZ());
        level.addFreshEntity(driver);
        helper.assertTrue(driver.startRiding(vehicle, true), "nobody gets into the Aardvark");
        vehicle.operatorChannel.set(driver);
        return new Lane(level, start, vehicle, driver);
    }

    private static MineEntity bury(ServerLevel level, BlockPos start, int x, int z) {
        MineEntity mine = ((MineItem) BuiltInRegistries.ITEM.get(Ids.of("wflib", "mine_heat"))).preset().build(level, 0);
        mine.moveTo(start.getX() + 0.5 + x, start.getY() + 1, start.getZ() + 0.5 + z, 0, 0);
        if (!mine.digIn()) {
            throw new IllegalStateException("mine did not dig in at " + mine.position());
        }
        level.addFreshEntity(mine);
        return mine;
    }

    private static void floor(ServerLevel level, BlockPos start, int steps, Block block) {
        for (int x = -HALF_WIDTH; x <= HALF_WIDTH; x++) {
            for (int z = -20; z <= LENGTH; z++) {
                for (int y = 0; y <= (block == Blocks.AIR ? 4 : Math.clamp((z - 16) / 4, 0, steps)); y++) {
                    level.setBlockAndUpdate(start.offset(x, y, z), block.defaultBlockState());
                }
            }
        }
    }

    private static void force(ServerLevel level, BlockPos start, boolean forced) {
        for (int cx = (start.getX() - 16) >> 4; cx <= (start.getX() + 16) >> 4; cx++) {
            for (int cz = (start.getZ() - 32) >> 4; cz <= (start.getZ() + LENGTH + 16) >> 4; cz++) {
                ForcedChunks.set(level, cx, cz, forced);
            }
        }
    }
}

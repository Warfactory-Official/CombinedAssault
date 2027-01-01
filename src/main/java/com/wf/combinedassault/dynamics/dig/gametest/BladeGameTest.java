package com.wf.combinedassault.dynamics.dig.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.dynamics.dig.BladeUnit;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Dozer or recovery tank against a wall across its lane: lower half one block, upper half another. */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class BladeGameTest {

    private static final String TEMPLATE = "empty";
    private static final int LANE_Z = 4600;
    private static final int LANE_PITCH = 100;
    private static final int SETTLE = 60;
    private static final int RUN = 260;
    private static final int WALL_AT = 18;
    private static final int WALL_DEPTH = 2;
    private static final int WALL_HEIGHT = 5;
    private static final int HALF_WIDTH = 6;
    /** Of the speed it met the wall with. */
    private static final double KEPT = 0.8;

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 100)
    public static void aLoweredBladeGoesThroughPlanksAndGlass(GameTestHelper helper) {
        run(helper, 0, "armored_dozer", WALL_HEIGHT, Blocks.OAK_PLANKS, Blocks.GLASS, false, true);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 100)
    public static void aLoweredBladeStopsAtStone(GameTestHelper helper) {
        run(helper, 1, "armored_dozer", WALL_HEIGHT, Blocks.STONE, Blocks.STONE, false, false);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 100)
    public static void aRaisedBladeBreaksNothing(GameTestHelper helper) {
        run(helper, 2, "armored_dozer", WALL_HEIGHT, Blocks.OAK_PLANKS, Blocks.GLASS, true, false);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 100)
    public static void aRecoveryTanksBladeGoesThroughPlanksAndGlass(GameTestHelper helper) {
        run(helper, 3, "bueffel", 4, Blocks.OAK_PLANKS, Blocks.GLASS, false, true);
    }

    private static void run(GameTestHelper helper, int lane, String name, int opening, Block low, Block high, boolean raised, boolean through) {
        ServerLevel level = helper.getLevel();
        BlockPos start = helper.absolutePos(BlockPos.ZERO).offset(0, 0, LANE_Z + lane * LANE_PITCH);
        for (int cx = (start.getX() - 16) >> 4; cx <= (start.getX() + 16) >> 4; cx++) {
            for (int cz = (start.getZ() - 16) >> 4; cz <= (start.getZ() + 80) >> 4; cz++) {
                ForcedChunks.set(level, cx, cz, true);
            }
        }
        build(level, start, low, high, true);
        AbstractVehicle[] dozer = new AbstractVehicle[1];
        ArmorStand[] driver = new ArmorStand[1];
        double[] speed = {0, Double.MAX_VALUE};
        helper.startSequence()
                .thenExecute(() -> {
                    ResourceLocation id = Ids.of(CombinedAssault.MOD_ID, name);
                    dozer[0] = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                            .construct(level, new Vec3(start.getX() + 0.5, start.getY() + 1.2, start.getZ() + 0.5), 0, 0);
                    dozer[0].setDisplayId(id);
                    level.addFreshEntity(dozer[0]);
                    ((BladeUnit) dozer[0].getPartUnit("blade").orElseThrow()).setOn(raised);
                    driver[0] = new ArmorStand(level, dozer[0].getX(), dozer[0].getY(), dozer[0].getZ());
                    driver[0].setNoGravity(true);
                    level.addFreshEntity(driver[0]);
                })
                .thenIdle(SETTLE)
                .thenExecute(() -> {
                    dozer[0].setEnergy(dozer[0].energyInfo.energyCapacity);
                    dozer[0].operatorChannel.set(driver[0]);
                    dozer[0].toggleEngine(true);
                    dozer[0].controlUnit.forward = true;
                })
                .thenExecuteFor(RUN, () -> {
                    double nose = dozer[0].getZ() - start.getZ() + 4.5;
                    double now = dozer[0].getDeltaMovement().z;
                    if (nose < WALL_AT - 0.5) {
                        speed[0] = now;
                    } else if (nose < WALL_AT + WALL_DEPTH + 8) {
                        speed[1] = Math.min(speed[1], now);
                    }
                })
                .thenExecute(() -> {
                    double z = dozer[0].getZ() - start.getZ();
                    int left = 0;
                    int beside = 0;
                    for (int y = 1; y <= WALL_HEIGHT; y++) {
                        for (int d = 0; d < WALL_DEPTH; d++) {
                            for (int x = -HALF_WIDTH; x <= HALF_WIDTH; x++) {
                                boolean stands = !level.getBlockState(start.offset(x, y, WALL_AT + d)).isAir();
                                if (Math.abs(x) <= 1 && y <= opening) {
                                    left += stands ? 1 : 0;
                                } else if (Math.abs(x) >= 4) {
                                    beside += stands ? 1 : 0;
                                }
                            }
                        }
                    }
                    boolean floor = !level.getBlockState(start.offset(0, 0, WALL_AT)).isAir();
                    int lane3 = 3 * opening * WALL_DEPTH;
                    int sides = 2 * (HALF_WIDTH - 3) * WALL_HEIGHT * WALL_DEPTH;
                    String report = String.format("z %.2f, left %d of %d, beside %d of %d, floor %s, speed %.3f -> %.3f",
                            z, left, lane3, beside, sides, floor, speed[0], speed[1]);
                    CombinedAssault.LOGGER.info("[blade] {} {} raised {}: {}", name, low, raised, report);
                    driver[0].discard();
                    dozer[0].discard();
                    build(level, start, low, high, false);
                    boolean ok = through
                            ? left == 0 && z > WALL_AT + WALL_DEPTH && speed[1] > speed[0] * KEPT
                            : left == lane3 && z < WALL_AT;
                    if (!ok || beside != sides || !floor) {
                        helper.fail(report);
                    }
                })
                .thenSucceed();
    }

    /** Plank floor: weak, under the blade, to stay. */
    private static void build(ServerLevel level, BlockPos start, Block low, Block high, boolean place) {
        for (int x = -HALF_WIDTH; x <= HALF_WIDTH; x++) {
            for (int z = -8; z <= 75; z++) {
                level.setBlockAndUpdate(start.offset(x, 0, z), (place ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState());
                for (int y = 1; y <= WALL_HEIGHT; y++) {
                    boolean wall = place && z >= WALL_AT && z < WALL_AT + WALL_DEPTH;
                    level.setBlockAndUpdate(start.offset(x, y, z),
                            (wall ? y <= WALL_HEIGHT / 2 ? low : high : Blocks.AIR).defaultBlockState());
                }
            }
        }
    }
}

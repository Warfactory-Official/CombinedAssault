package com.wf.combinedassault.vehicle.part.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Graded roads at speed: run-up on the flat, then {@link #STEPS} 1-block steps, treads = 1 / grade of wflib's
 * highway, road and track. One {@code [roadgrade]} row per case: speed at the first step, mean and lowest on the climb.
 * {@code -Pbench=roadgrade}.
 */
@GameTestHolder(ClimbBench.NAMESPACE)
public class RoadGradeBench {

    private static final String[] VEHICLES = {"humvee", "m1129", "m983", "t90", "m1a2"};
    private static final int[] TREADS = {14, 10, 7};
    private static final int STEPS = 10;
    private static final int LANE_X = -14000;
    private static final int LANE_PITCH = 48;
    private static final int HALF_WIDTH = 5;
    private static final int RUN_UP = 170;
    private static final int AFTER = 24;
    private static final int SETTLE_TICKS = 30;
    private static final int DRIVE_TICKS = 1200;

    @GameTestGenerator
    public static List<TestFunction> roadGradeBench() {
        List<TestFunction> tests = new ArrayList<>();
        int lane = 1;
        for (String vehicle : VEHICLES) {
            for (int tread : TREADS) {
                String name = String.format(Locale.ROOT, "roadgrade_%s_%d", vehicle, tread);
                if (!name.contains(System.getProperty("combinedassault.bench.filter", ""))) {
                    continue;
                }
                int at = lane++;
                tests.add(new TestFunction("roadgrade", name, ClimbBench.NAMESPACE + ":empty",
                        SETTLE_TICKS + DRIVE_TICKS + 100, 0, false, helper -> run(helper, name, vehicle, tread, at)));
            }
        }
        return tests;
    }

    private static void run(GameTestHelper helper, String test, String name, int tread, int lane) {
        ServerLevel level = helper.getLevel();
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation(name));
        if (data.isEmpty()) {
            CombinedAssault.LOGGER.info("[roadgrade] {} absent", test);
            helper.succeed();
            return;
        }
        BlockPos start = new BlockPos(LANE_X + lane * LANE_PITCH, helper.absolutePos(BlockPos.ZERO).getY() - 1, 3000);
        setChunks(level, start, tread, true);
        build(level, start, tread, true);
        double floor = start.getY() + 1;
        AbstractVehicle vehicle = data.get().construct(level,
                new Vec3(start.getX() + 0.5, floor + 0.5, start.getZ() - RUN_UP + 10), 0, 0);
        vehicle.setDisplayId(CombinedAssault.modLocation(name));
        level.addFreshEntity(vehicle);
        vehicle.physicsEngine.canDestroyBlock = false;
        ArmorStand driver = new ArmorStand(level, vehicle.getX(), vehicle.getY(), vehicle.getZ());
        driver.setNoGravity(true);
        level.addFreshEntity(driver);
        double end = start.getZ() + STEPS * tread;
        double[] entry = {Double.NaN};
        double[] low = {Double.POSITIVE_INFINITY};
        double[] last = new double[2];
        int[] ticks = new int[2];
        helper.startSequence()
                .thenIdle(SETTLE_TICKS)
                .thenExecute(() -> {
                    vehicle.setEnergy(vehicle.energyInfo.energyCapacity);
                    vehicle.operatorChannel.set(driver);
                    vehicle.toggleEngine(true);
                    vehicle.controlUnit.forward = true;
                    last[0] = vehicle.getZ();
                })
                .thenExecuteFor(DRIVE_TICKS, () -> {
                    double front = vehicle.getZ() + vehicle.getMainCubeOBB().obb().extents().z;
                    double v = vehicle.getZ() - last[0];
                    last[0] = vehicle.getZ();
                    if (front >= start.getZ() - 1 && Double.isNaN(entry[0])) {
                        entry[0] = v;
                        last[1] = vehicle.getZ();
                    }
                    if (!Double.isNaN(entry[0]) && ticks[1] == 0) {
                        ticks[0]++;
                        low[0] = Math.min(low[0], v);
                        if (vehicle.getZ() >= end) {
                            ticks[1] = ticks[0];
                            last[1] = vehicle.getZ() - last[1];
                            vehicle.controlUnit.forward = false;
                        }
                        if (Boolean.getBoolean("combinedassault.bench.trace")) {
                            CombinedAssault.LOGGER.info(String.format(Locale.ROOT,
                                    "[roadgradetrace] %s t%d front %.2f y %.3f pitch %.1f v %.3f,%.3f share %.2f grounded %d",
                                    test, ticks[0], front - start.getZ(), vehicle.getY() - floor, vehicle.getXRot(), v,
                                    vehicle.getDeltaMovement().y, vehicle.physicsEngine.tractionShare(),
                                    vehicle.getSuspensionUnits().stream().mapToInt(u -> u.isGrounded() ? u.contactCount() : 0).sum()));
                        }
                    }
                })
                .thenExecute(() -> {
                    boolean over = ticks[1] > 0;
                    CombinedAssault.LOGGER.info(String.format(Locale.ROOT,
                            "[roadgrade] %-20s %-6s entry %.3f mean %.3f low %.3f kept %3.0f%% ticks %d",
                            test, over ? "UP" : "STUCK", entry[0], over ? last[1] / ticks[1] : 0, low[0],
                            over ? 100 * last[1] / ticks[1] / entry[0] : 0, ticks[1]));
                    driver.discard();
                    vehicle.discard();
                    build(level, start, tread, false);
                    setChunks(level, start, tread, false);
                })
                .thenSucceed();
    }

    private static int height(int z, int tread) {
        return z < 0 ? 0 : Math.min(STEPS, z / tread + 1);
    }

    private static void build(ServerLevel level, BlockPos start, int tread, boolean place) {
        for (int x = -HALF_WIDTH; x <= HALF_WIDTH; x++) {
            for (int z = -RUN_UP; z <= STEPS * tread + AFTER; z++) {
                level.setBlock(start.offset(x, 0, z), (place ? Blocks.STONE : Blocks.GRASS_BLOCK).defaultBlockState(), 2);
                for (int y = 1; y <= height(z, tread); y++) {
                    level.setBlock(start.offset(x, y, z), (place ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
                }
            }
        }
    }

    private static void setChunks(ServerLevel level, BlockPos start, int tread, boolean forced) {
        for (int cx = (start.getX() - HALF_WIDTH) >> 4; cx <= (start.getX() + HALF_WIDTH) >> 4; cx++) {
            for (int cz = (start.getZ() - RUN_UP) >> 4; cz <= (start.getZ() + STEPS * tread + AFTER) >> 4; cz++) {
                level.setChunkForced(cx, cz, forced);
            }
        }
    }
}

package com.wf.combinedassault.naval.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Nimitz absent: a basin for its 330 m costs millions of blocks. */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class ShipSteeringGameTest {

    private static final int LANE_Z = 4000;
    private static final int HALF = 90;
    private static final int DEPTH = 14;
    private static final int SETTLE = 60;
    private static final int RUN = 160;
    private static final List<String> SHIPS = List.of("riverine", "lcac", "narcosub", "osa", "visby", "kilo", "meko_a200", "lcm3", "ghadir", "zodiac");

    @GameTest(template = "empty", batch = "naval_steering", timeoutTicks = 20 * (SETTLE + RUN + 5) + 100)
    public static void everyShipTurnsWithItsRudder(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(BlockPos.ZERO).offset(0, 0, LANE_Z);
        for (int cx = (centre.getX() - HALF) >> 4; cx <= (centre.getX() + HALF) >> 4; cx++) {
            for (int cz = (centre.getZ() - HALF) >> 4; cz <= (centre.getZ() + HALF) >> 4; cz++) {
                ForcedChunks.set(level, cx, cz, true);
            }
        }
        basin(level, centre, true);
        List<String> wrong = new ArrayList<>();
        GameTestSequence sequence = helper.startSequence();
        for (String id : SHIPS) {
            for (int side : new int[]{1, -1}) {
                ShipVehicle[] ship = new ShipVehicle[1];
                float[] turned = new float[2];
                sequence.thenExecute(() -> {
                            ship[0] = (ShipVehicle) CommonAssetsManager.vehicleDataManager()
                                    .getVehicleData(CombinedAssault.modLocation(id)).orElseThrow()
                                    .construct(level, new Vec3(centre.getX() + 0.5, centre.getY() + DEPTH, centre.getZ() - 20.5), 0, 0);
                            ship[0].setDisplayId(CombinedAssault.modLocation(id));
                            ship[0].setPos(ship[0].getX(), centre.getY() + DEPTH + 8.0 / 9.0 - ship[0].params().waterline, ship[0].getZ());
                            level.addFreshEntity(ship[0]);
                            ship[0].setEnergy(ship[0].energyInfo.capacityUnits());
                        })
                        .thenIdle(SETTLE)
                        .thenExecute(() -> {
                            ship[0].toggleEngine(true);
                            ship[0].setPower(100);
                            ship[0].setHelm(0.5, side);
                            turned[1] = ship[0].getYRot();
                        })
                        .thenExecuteFor(RUN, () -> {
                            float yaw = ship[0].getYRot();
                            turned[0] += Mth.wrapDegrees(yaw - turned[1]);
                            turned[1] = yaw;
                        })
                        .thenExecute(() -> {
                            if (turned[0] * side <= 0) {
                                wrong.add(id + (side > 0 ? " starboard" : " port") + " turned " + turned[0]);
                            }
                            ship[0].discard();
                        })
                        .thenIdle(2);
            }
        }
        sequence.thenExecute(() -> {
                    basin(level, centre, false);
                    if (!wrong.isEmpty()) {
                        helper.fail("against the rudder: " + wrong);
                    }
                })
                .thenSucceed();
    }

    private static void basin(ServerLevel level, BlockPos centre, boolean place) {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (int y = place ? 0 : DEPTH; place ? y <= DEPTH : y >= 0; y += place ? 1 : -1) {
            for (int x = -HALF; x <= HALF; x++) {
                for (int z = -HALF; z <= HALF; z++) {
                    boolean stone = y == 0 || Math.abs(x) == HALF || Math.abs(z) == HALF;
                    level.setBlock(at.setWithOffset(centre, x, y, z), !place ? air
                            : (stone ? Blocks.STONE : Blocks.WATER).defaultBlockState(), flags);
                }
            }
        }
    }
}

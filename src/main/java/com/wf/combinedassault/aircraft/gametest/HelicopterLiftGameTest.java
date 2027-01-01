package com.wf.combinedassault.aircraft.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.RotaryWingVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public class HelicopterLiftGameTest {

    private static final int LANE_X = -4100;
    private static final int SPACING = 48;
    private static final int PAD = 12;
    private static final String[] HELIS = {"ah64d", "ah_6", "ch47", "ka52", "kmax", "mh60l", "mi24", "uh1d", "w3"};

    /** Fuelled, engine started cold, collective key held from the first tick. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 500)
    public static void helicoptersClimbOnTheCollective(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RotaryWingVehicle[] helis = new RotaryWingVehicle[HELIS.length];
        BlockPos[] pads = new BlockPos[HELIS.length];
        for (int i = 0; i < HELIS.length; i++) {
            pads[i] = helper.absolutePos(BlockPos.ZERO).offset(LANE_X - SPACING * i, 40, 0);
            force(level, pads[i], true);
            for (BlockPos p : BlockPos.betweenClosed(pads[i].offset(-PAD, -1, -PAD), pads[i].offset(PAD, -1, PAD))) {
                level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
            }
            helis[i] = (RotaryWingVehicle) CommonAssetsManager.vehicleDataManager()
                    .getVehicleData(CombinedAssault.modLocation(HELIS[i])).orElseThrow()
                    .construct(level, Vec3.atBottomCenterOf(pads[i]), 0, 0);
            helis[i].setDisplayId(CombinedAssault.modLocation(HELIS[i]));
            level.addFreshEntity(helis[i]);
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (RotaryWingVehicle heli : helis) {
                        helper.assertTrue(heli.tickCount > 20, "not ticking");
                    }
                })
                .thenExecute(() -> {
                    for (RotaryWingVehicle heli : helis) {
                        heli.setEnergy(heli.energyInfo.capacityUnits());
                        heli.toggleEngine(true);
                        heli.autopilotControl = true;
                    }
                })
                .thenExecuteFor(200, () -> {
                    for (RotaryWingVehicle heli : helis) {
                        heli.controlUnit.up = true;
                        heli.controlUnit.yRot = heli.getYRot();
                    }
                })
                .thenExecute(() -> {
                    StringBuilder grounded = new StringBuilder();
                    for (int i = 0; i < helis.length; i++) {
                        RotaryWingVehicle heli = helis[i];
                        double climb = heli.getY() - pads[i].getY();
                        String state = String.format("%s climb %.1f collective %.0f power %.0f engine %s energy %.0f; ", HELIS[i], climb,
                                heli.getCollectivePitch(), heli.getPower(), heli.isEngineOn(), heli.getEnergy());
                        CombinedAssault.LOGGER.info("[helilift] {}", state);
                        if (climb < 5) {
                            grounded.append(state);
                        }
                        heli.discard();
                        BlockPos.betweenClosed(pads[i].offset(-PAD, -1, -PAD), pads[i].offset(PAD, -1, PAD))
                                .forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), 2));
                        force(level, pads[i], false);
                    }
                    helper.assertTrue(grounded.isEmpty(), grounded.toString());
                })
                .thenSucceed();
    }

    private static void force(ServerLevel level, BlockPos at, boolean forced) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ForcedChunks.set(level, (at.getX() >> 4) + dx, (at.getZ() >> 4) + dz, forced);
            }
        }
    }
}

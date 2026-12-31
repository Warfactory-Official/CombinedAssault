package com.wf.combinedassault.mine.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.mine.MinePloughUnit;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.tow.HitchInfo;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowMode;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.mine.api.MineEntity;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Comparator;
import java.util.List;

/** PMZ-4 behind each truck that has a pintle for it, straight down a lane. */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class MinePloughGameTest {

    private static final String TEMPLATE = "empty";
    private static final int LANE_Z = 6200;
    private static final int LANE_PITCH = 160;
    private static final int SETTLE = 100;
    private static final int RUN = 200;
    private static final int LENGTH = 110;
    private static final int HALF_WIDTH = 5;
    private static final int STOCK = 5;
    private static final double SPACING = 4;

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 120)
    public static void aLoweredMinePloughBuriesARowBehindAUral(GameTestHelper helper) {
        run(helper, 0, "ural_4320", Blocks.GRASS_BLOCK, false, STOCK);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 120)
    public static void aLoweredMinePloughBuriesARowBehindAKamaz(GameTestHelper helper) {
        run(helper, 1, "kamaz4310", Blocks.GRASS_BLOCK, false, STOCK);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 120)
    public static void aLoweredMinePloughBuriesARowBehindAHumvee(GameTestHelper helper) {
        run(helper, 2, "humvee", Blocks.GRASS_BLOCK, false, STOCK);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 120)
    public static void aLoweredMinePloughKeepsItsMinesOnStone(GameTestHelper helper) {
        run(helper, 3, "ural_4320", Blocks.STONE, false, 0);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = SETTLE + RUN + 120)
    public static void aRaisedMinePloughLaysNothing(GameTestHelper helper) {
        run(helper, 4, "ural_4320", Blocks.GRASS_BLOCK, true, 0);
    }

    private static void run(GameTestHelper helper, int lane, String truckId, Block ground, boolean raised, int expected) {
        ServerLevel level = helper.getLevel();
        BlockPos start = helper.absolutePos(BlockPos.ZERO).offset(0, 0, LANE_Z + lane * LANE_PITCH);
        force(level, start, true);
        floor(level, start, ground);
        AbstractVehicle truck = spawn(level, start, truckId, 0);
        AbstractVehicle trailer = spawn(level, start, "pmz4", 0);
        HitchInfo hitch = truck.towing.hitch("pintle");
        if (hitch == null) {
            helper.fail(truckId + " has no pintle");
            return;
        }
        Vec3 at = TowLinks.hitchPoint(truck, hitch).subtract(trailer.towing.towable.offset);
        trailer.setPos(at.x, at.y, at.z);
        trailer.updateOBBs();
        helper.assertTrue(TowLinks.couple(truck, trailer, hitch, TowMode.HITCH), truckId + " does not take the minelayer");
        MinePloughUnit plough = (MinePloughUnit) trailer.getPartUnit("plough").orElseThrow();
        helper.assertTrue(plough.isOn(), "a new minelayer stands with its plough down");
        ArmorStand[] driver = new ArmorStand[1];
        float health = trailer.getHealth();
        AABB row = new AABB(Vec3.atLowerCornerOf(start.offset(-HALF_WIDTH, -2, -20)), Vec3.atLowerCornerOf(start.offset(HALF_WIDTH, 4, LENGTH)));
        helper.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    trailer.setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(Ids.of("wflib", "mine_heat")), STOCK));
                    helper.assertTrue(trailer.getItem(0).getCount() == STOCK, "the minelayer holds no mines");
                    plough.setOn(raised);
                })
                .thenIdle(SETTLE)
                .thenExecute(() -> {
                    driver[0] = new ArmorStand(level, truck.getX() + HALF_WIDTH, truck.getY() + 8, truck.getZ());
                    driver[0].setNoGravity(true);
                    level.addFreshEntity(driver[0]);
                    truck.setEnergy(truck.energyInfo.capacityUnits());
                    truck.operatorChannel.set(driver[0]);
                    truck.toggleEngine(true);
                })
                .thenExecuteFor(RUN, () -> {
                    truck.controlUnit.reset();
                    truck.operatorChannel.set(driver[0]);
                    truck.controlUnit.forward = truck.getZ() - start.getZ() < LENGTH - 30;
                })
                .thenExecute(() -> {
                    List<MineEntity> mines = level.getEntitiesOfClass(MineEntity.class, row).stream()
                            .sorted(Comparator.comparingDouble(MineEntity::getZ)).toList();
                    double closest = LENGTH;
                    double widest = 0;
                    for (int i = 1; i < mines.size(); i++) {
                        double gap = mines.get(i).getZ() - mines.get(i - 1).getZ();
                        closest = Math.min(closest, gap);
                        widest = Math.max(widest, gap);
                    }
                    boolean buried = mines.stream().allMatch(MineEntity::isBuried);
                    int left = trailer.getItem(0).getCount();
                    double moved = trailer.getZ() - start.getZ();
                    boolean towed = TowLinks.isTowed(trailer);
                    String report = String.format("%d mines, buried %s, gaps %.2f..%.2f, %d left, trailer at %.1f, towed %s, health %.0f of %.0f, tilt %.1f",
                            mines.size(), buried, closest, widest, left, moved, towed, trailer.getHealth(), health, trailer.getXRot());
                    CombinedAssault.LOGGER.info("[plough] {} {} raised {}: {}", truckId, ground, raised, report);
                    mines.forEach(MineEntity::discard);
                    driver[0].discard();
                    TowLinks.uncouple(trailer);
                    truck.discard();
                    trailer.discard();
                    floor(level, start, Blocks.AIR);
                    force(level, start, false);
                    boolean spaced = mines.size() < 2 || closest >= SPACING - 0.05 && widest < SPACING + 1.5;
                    if (mines.size() != expected || left != STOCK - expected || !buried || !spaced || !towed || moved < 24
                            || trailer.getHealth() < health) {
                        helper.fail(report);
                    }
                })
                .thenSucceed();
    }

    private static AbstractVehicle spawn(ServerLevel level, BlockPos start, String name, double z) {
        ResourceLocation id = Ids.of(CombinedAssault.MOD_ID, name);
        AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                .construct(level, new Vec3(start.getX() + 0.5, start.getY() + 1.1, start.getZ() + z), 0, 0);
        vehicle.setDisplayId(id);
        level.addFreshEntity(vehicle);
        vehicle.updateOBBs();
        return vehicle;
    }

    private static void floor(ServerLevel level, BlockPos start, Block block) {
        for (int x = -HALF_WIDTH; x <= HALF_WIDTH; x++) {
            for (int z = -20; z <= LENGTH; z++) {
                level.setBlockAndUpdate(start.offset(x, 0, z), block.defaultBlockState());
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

package com.wf.combinedassault.rail.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.station.LoaderBlock;
import com.wf.combinedassault.rail.station.LoaderBlockEntity;
import com.wf.combinedassault.rail.station.LoaderItem;
import com.wf.combinedassault.rail.station.StationContent;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static com.wf.combinedassault.rail.gametest.TrainGameTest.car;
import static com.wf.combinedassault.rail.gametest.TrainGameTest.lane;
import static com.wf.combinedassault.rail.gametest.TrainGameTest.lay;

@PrefixGameTestTemplate(false)
public final class StationGameTest {

    private StationGameTest() {
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1200)
    public static void aLoaderFillsTheWagonUnderIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 34);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-6, 0, 0), from.add(6, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        LoaderBlockEntity[] loader = new LoaderBlockEntity[1];
        long[] at = new long[1];
        BlockPos middle = BlockPos.containing(from.add(0, 0, 30));
        BlockPos chest = middle.offset(4, 1, 0);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    LoaderItem.Spot spot = LoaderItem.spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
                    helper.assertTrue(spot.refusal() == null && spot.lift() == Direction.EAST && spot.middle().equals(middle), "spot " + spot);
                    helper.assertTrue(LoaderItem.place(level, spot) == null, "not placed");
                    helper.assertTrue(LoaderItem.place(level, spot) != null, "placed into itself");
                    loader[0] = LoaderBlock.core(level, middle.above(7), level.getBlockState(middle.above(7)));
                    level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
                    ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.RAW_IRON, 64));
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 45));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecuteAfter(60, () -> helper.assertTrue(car[0].countItem(Items.RAW_IRON) == 0 && loader[0].loading().chute(1) == 0, "poured past a wagon out of reach"))
                .thenExecute(() -> {
                    car[0].discard();
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 30));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].countItem(Items.RAW_IRON) > 0, "nothing in the wagon"))
                .thenExecute(() -> helper.assertTrue(loader[0].loading().chute(1) == 1, "poured through a shut chute"))
                .thenWaitUntil(() -> helper.assertTrue(car[0].countItem(Items.RAW_IRON) == 64, "holds " + car[0].countItem(Items.RAW_IRON)))
                .thenWaitUntil(() -> helper.assertTrue(loader[0].loading().chute(1) == 0, "chute still down"))
                .thenExecute(() -> {
                    IEnergyStorage power = level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(-3, 1, -2), null);
                    helper.assertTrue(power != null && power.receiveEnergy(100_000, false) == 100_000, "takes no power");
                    for (int slot = 0; slot < 8; slot++) {
                        ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(slot, new ItemStack(Items.RAW_COPPER, 64));
                    }
                    at[0] = level.getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].countItem(Items.RAW_COPPER) == 512, "holds " + car[0].countItem(Items.RAW_COPPER)))
                .thenExecute(() -> {
                    long took = level.getGameTime() - at[0];
                    helper.assertTrue(took < 180, "took " + took);
                    level.removeBlock(middle.offset(-3, 4, 2), false);
                    helper.assertTrue(level.getBlockState(middle.above(7)).isAir() && level.getBlockState(middle.offset(3, 1, 1)).isAir(), "still stands");
                    helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(middle).inflate(12),
                            item -> item.getItem().is(StationContent.LOADER_ITEM.get())).size() == 1, "not one loader dropped");
                    level.removeBlock(chest, false);
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }
}

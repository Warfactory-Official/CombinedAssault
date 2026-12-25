package com.wf.combinedassault.rail.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.station.FluidBlockEntity;
import com.wf.combinedassault.rail.station.LoaderBlockEntity;
import com.wf.combinedassault.rail.station.StationBlock;
import com.wf.combinedassault.rail.station.StationContent;
import com.wf.combinedassault.rail.station.StationItem;
import com.wf.combinedassault.rail.station.UnloaderBlockEntity;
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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static com.wf.combinedassault.rail.gametest.TrainGameTest.car;
import static com.wf.combinedassault.rail.gametest.TrainGameTest.lane;
import static com.wf.combinedassault.rail.gametest.TrainGameTest.lay;
import static net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked;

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
                    StationItem.Spot spot = StationItem.spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
                    helper.assertTrue(spot.refusal() == null && spot.lift() == Direction.EAST && spot.middle().equals(middle), "spot " + spot);
                    helper.assertTrue(StationContent.LOADER_ITEM.get().place(level, spot) == null, "not placed");
                    helper.assertTrue(StationContent.LOADER_ITEM.get().place(level, spot) != null, "placed into itself");
                    loader[0] = (LoaderBlockEntity) StationBlock.core(level, middle.above(7), level.getBlockState(middle.above(7)));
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

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 2000)
    public static void anUnloaderEmptiesTheWagonUnderIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 35);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-8, 0, 0), from.add(8, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        UnloaderBlockEntity[] unloader = new UnloaderBlockEntity[1];
        long[] at = new long[1];
        BlockPos middle = BlockPos.containing(from.add(0, 0, 30));
        BlockPos core = middle.offset(6, 1, 0), chest = middle.offset(7, 0, 1);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    StationItem.Spot spot = StationItem.spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
                    helper.assertTrue(StationContent.UNLOADER_ITEM.get().place(level, spot) == null, "not placed");
                    unloader[0] = (UnloaderBlockEntity) level.getBlockEntity(core);
                    level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 30));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> insertItemStacked(car[0].getItemHandler(), new ItemStack(Items.RAW_IRON, 64), false))
                .thenWaitUntil(() -> helper.assertTrue(car[0].countItem(Items.RAW_IRON) == 0, "still in the wagon"))
                .thenExecute(() -> {
                    helper.assertTrue(count(level, chest) == 0 && unloader[0].unloading().carrying(), "not in the grab");
                    // a reload in the middle of a trip
                    var saved = unloader[0].saveWithFullMetadata(level.registryAccess());
                    unloader[0].unloading().empty();
                    unloader[0].loadWithComponents(saved, level.registryAccess());
                })
                .thenWaitUntil(() -> helper.assertTrue(count(level, chest) == 64, "chest holds " + count(level, chest)))
                .thenWaitUntil(() -> helper.assertTrue(unloader[0].unloading().idle(), "still moving"))
                .thenExecute(() -> {
                    IEnergyStorage power = level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(6, 5, 1), null);
                    helper.assertTrue(power != null && power.receiveEnergy(100_000, false) == 100_000, "takes no power");
                    insertItemStacked(car[0].getItemHandler(), new ItemStack(Items.RAW_COPPER, 64), false);
                    insertItemStacked(car[0].getItemHandler(), new ItemStack(Items.RAW_GOLD, 64), false);
                    at[0] = level.getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(count(level, chest) == 192, "chest holds " + count(level, chest)))
                .thenExecute(() -> {
                    helper.assertTrue(level.getGameTime() - at[0] < 100, "took " + (level.getGameTime() - at[0]));
                    insertItemStacked(car[0].getItemHandler(), new ItemStack(Items.RAW_COPPER, 64), false);
                })
                .thenWaitUntil(() -> helper.assertTrue(unloader[0].unloading().idle(), "still moving"))
                .thenWaitUntil(() -> helper.assertTrue(unloader[0].unloading().lowered(1) > 0.3, "not going down"))
                .thenExecute(() -> car[0].discard())
                .thenWaitUntil(() -> helper.assertTrue(unloader[0].unloading().idle(), "grab stuck without a wagon"))
                .thenExecute(() -> {
                    helper.assertTrue(count(level, chest) == 192, "items out of nothing");
                    level.removeBlock(middle.offset(-3, 4, 4), false);
                    helper.assertTrue(level.getBlockState(core).isAir() && level.getBlockState(middle.offset(4, 2, 1)).isAir(), "still stands");
                    helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(middle).inflate(12),
                            item -> item.getItem().is(StationContent.UNLOADER_ITEM.get())).size() == 1, "not one unloader dropped");
                    level.removeBlock(chest, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 2000)
    public static void aFluidStationFillsAndEmptiesATankCar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 36);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-8, 0, 0), from.add(8, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        FluidBlockEntity[] station = new FluidBlockEntity[1];
        IFluidHandler[] tank = new IFluidHandler[1];
        BlockPos middle = BlockPos.containing(from.add(0, 0, 30));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    StationItem.Spot spot = StationItem.spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
                    helper.assertTrue(StationContent.FLUID_ITEM.get().place(level, spot) == null, "not placed");
                    station[0] = (FluidBlockEntity) level.getBlockEntity(middle.offset(6, 1, 1));
                    tank[0] = level.getCapability(Capabilities.FluidHandler.BLOCK, middle.offset(4, 3, -1), null);
                    helper.assertTrue(tank[0].fill(new FluidStack(Fluids.WATER, 5000), IFluidHandler.FluidAction.EXECUTE) == 5000, "tank refused");
                    // off by three blocks: out of the hose's reach
                    car[0] = car(helper, "rail_tanker", from.add(0, 0.5, 33));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecuteAfter(60, () -> helper.assertTrue(station[0].hosing().reach(1) == 0 && water(car[0].cargoTank()) == 0, "reached a car three blocks off"))
                .thenExecute(() -> {
                    car[0].discard();
                    car[0] = car(helper, "rail_tanker", from.add(0, 0.5, 30));
                })
                .thenWaitUntil(() -> helper.assertTrue(water(car[0].cargoTank()) > 0, "nothing pumped"))
                .thenExecute(() -> helper.assertTrue(station[0].hosing().reach(1) == 1, "pumped before it was coupled"))
                .thenWaitUntil(() -> helper.assertTrue(water(car[0].cargoTank()) == 5000 && water(tank[0]) == 0, "car holds " + water(car[0].cargoTank())))
                .thenWaitUntil(() -> helper.assertTrue(station[0].hosing().reach(1) == 0, "hose still out"))
                .thenExecute(() -> {
                    IEnergyStorage power = level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(3, 4, 2), null);
                    helper.assertTrue(power != null && power.receiveEnergy(100_000, false) == 100_000, "takes no power");
                    helper.assertTrue(station[0].clicked(helper.makeMockPlayer(GameType.SURVIVAL)), "does not turn round");
                })
                .thenWaitUntil(() -> helper.assertTrue(station[0].hosing().pumping(), "does not pump back"))
                .thenExecute(() -> car[0].discard())
                .thenWaitUntil(() -> helper.assertTrue(station[0].hosing().reach(1) == 0, "hose hangs in the air"))
                .thenExecute(() -> {
                    helper.assertTrue(water(tank[0]) > 0, "pumped nothing back");
                    level.removeBlock(middle.offset(4, 7, -1), false);
                    helper.assertTrue(level.getBlockState(middle.offset(6, 1, 1)).isAir() && level.getBlockState(middle.offset(3, 6, 0)).isAir(), "still stands");
                    helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(middle).inflate(12),
                            item -> item.getItem().is(StationContent.FLUID_ITEM.get())).size() == 1, "not one station dropped");
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    private static int water(IFluidHandler tank) {
        return tank.getFluidInTank(0).getAmount();
    }

    private static int count(ServerLevel level, BlockPos chest) {
        int count = 0;
        for (int slot = 0; slot < 27; slot++) {
            count += ((ChestBlockEntity) level.getBlockEntity(chest)).getItem(slot).getCount();
        }
        return count;
    }
}

package com.wf.combinedassault.rail.gametest;

import net.neoforged.neoforge.items.IItemHandler;
import com.wf.combinedassault.ballistics.component.VehicleSystems;
import net.minecraft.network.chat.Component;
import com.wf.combinedassault.rail.station.ShopBlockEntity;
import com.wf.combinedassault.rail.station.Hoisting;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.rail.RailContent;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.station.ChargerBlockEntity;
import com.wf.combinedassault.rail.station.CraneBlockEntity;
import com.wf.combinedassault.rail.station.FluidBlockEntity;
import com.wf.combinedassault.rail.station.Lifting;
import com.wf.combinedassault.rail.station.LoaderBlockEntity;
import com.wf.combinedassault.rail.station.StationBlock;
import com.wf.combinedassault.rail.station.StationContent;
import com.wf.combinedassault.rail.station.StationItem;
import com.wf.combinedassault.rail.station.UnloaderBlockEntity;
import com.wf.combinedassault.rail.train.Schedule;
import com.wf.combinedassault.tow.CraneHook;
import com.wf.combinedassault.tow.MissileSling;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.IntSupplier;
import java.util.UUID;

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
                    StationItem.Spot spot = StationContent.LOADER_ITEM.get().spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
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

    /** Humvee off the pad, reloaded in the air, onto a flatbed; nobody at the controls => stands still; broken crane => load falls whole. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3000)
    public static void aCraneLoadsAHumvee(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 37);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-16, 0, 0), from.add(16, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        AbstractVehicle[] load = new AbstractVehicle[1];
        CraneBlockEntity[] crane = new CraneBlockEntity[1];
        float[] seen = new float[3];
        UUID hand = UUID.randomUUID();
        BlockPos middle = BlockPos.containing(from.add(0, 0, 30)), core = middle.offset(10, 1, -7);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    BlockPos.betweenClosed(middle.offset(3, -1, -6), middle.offset(9, -1, 6)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
                    StationItem.Spot spot = StationContent.CRANE_ITEM.get().spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
                    helper.assertTrue(spot.refusal() == null && StationContent.CRANE_ITEM.get().place(level, spot) == null, "not placed: " + spot);
                    helper.assertTrue(StationContent.CRANE_ITEM.get().spot(rail.map(), from.add(0, 0, 4), from.add(5, 0, 4)).refusal() == null, "refused near the end");
                    crane[0] = (CraneBlockEntity) level.getBlockEntity(core);
                    IEnergyStorage power = level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(-4, 1, 7), null);
                    helper.assertTrue(power != null && power.receiveEnergy(100_000, false) == 100_000, "takes no power");
                    car[0] = car(helper, "rail_flatbed", from.add(0, 0.5, 30));
                    load[0] = (AbstractVehicle) CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation("humvee")).orElseThrow()
                            .construct(level, from.add(6, 0.1, 30), 0, 0);
                    level.addFreshEntity(load[0]);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    Lifting lifting = crane[0].lifting();
                    helper.assertTrue(lifting.take(hand) && !lifting.take(UUID.randomUUID()), "two at the controls");
                    helper.assertTrue(lifting.grab(level, Direction.EAST) == CraneHook.Refusal.NOTHING, "picked with the hook up");
                    seen[0] = load[0].getHealth();
                    lifting.steer(0, 1, 0);
                })
                .thenWaitUntil(() -> helper.assertTrue(crane[0].lifting().at(Lifting.TROLLEY) > 5.6F && held(crane[0], hand, 0, 0, 0), "at " + crane[0].lifting().at(Lifting.TROLLEY)))
                .thenExecuteFor(200, () -> held(crane[0], hand, 0, 0, 1))
                .thenExecute(() -> {
                    seen[1] = crane[0].lifting().at(Lifting.HOIST);
                    helper.assertTrue(seen[1] > 3 && seen[1] < 5.5, "pads stopped at " + seen[1]);
                    CraneHook.Refusal refusal = crane[0].lifting().grab(level, Direction.EAST);
                    helper.assertTrue(refusal == CraneHook.Refusal.NONE && crane[0].lifting().load() == load[0], "refused: " + refusal);
                })
                .thenExecuteFor(140, () -> held(crane[0], hand, 0, 0, -1))
                .thenExecute(() -> {
                    helper.assertTrue(load[0].getY() - middle.getY() > 2.5, "hangs at " + (load[0].getY() - middle.getY()));
                    var saved = crane[0].saveWithFullMetadata(level.registryAccess());
                    BlockState state = level.getBlockState(core);
                    level.removeBlockEntity(core);
                    crane[0] = (CraneBlockEntity) BlockEntity.loadStatic(core, state, saved, level.registryAccess());
                    level.setBlockEntity(crane[0]);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(crane[0].lifting().load() == load[0] && load[0].getY() - middle.getY() > 2.5, "lost over the reload");
                    helper.assertTrue(crane[0].lifting().take(hand), "controls not free");
                    crane[0].lifting().steer(0, -1, 0);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(!crane[0].lifting().steeredBy(hand) && !crane[0].lifting().moving(), "runs on with nobody there");
                    seen[2] = crane[0].lifting().at(Lifting.TROLLEY);
                })
                .thenWaitUntil(() -> helper.assertTrue(held(crane[0], hand, 0, crane[0].lifting().at(Lifting.TROLLEY) > 0.9F ? -1 : 0, 0)
                        && Math.abs(crane[0].lifting().at(Lifting.TROLLEY)) < 0.6F && !crane[0].lifting().moving(), "from " + seen[2] + " to " + crane[0].lifting().at(Lifting.TROLLEY)))
                .thenExecuteFor(100, () -> held(crane[0], hand, 0, 0, 0))
                .thenExecuteFor(80, () -> held(crane[0], hand, 0, 0, 1))
                .thenExecute(() -> {
                    CombinedAssault.LOGGER.info("[crane] pads stopped at {}, stopped {} after let go, set down at {}, load {} {} {}, health {} -> {}", seen[1], seen[2],
                            crane[0].lifting().at(Lifting.HOIST), load[0].getX() - from.x, load[0].getY() - middle.getY(), load[0].getZ() - from.z - 30, seen[0], load[0].getHealth());
                    helper.assertTrue(crane[0].lifting().grab(level, Direction.EAST) == CraneHook.Refusal.NONE && crane[0].lifting().load() == null, "not let go");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(VehicleHarness.carrierOf(load[0]) == car[0], "not on the car: " + VehicleHarness.carrierOf(load[0]) + " at " + (load[0].getY() - middle.getY()));
                    helper.assertTrue(load[0].getHealth() == seen[0], "hurt: " + seen[0] + " -> " + load[0].getHealth());
                    CraneHook.Refusal refusal = crane[0].lifting().grab(level, Direction.EAST);
                    helper.assertTrue(refusal == CraneHook.Refusal.NONE, "not off the car again: " + refusal);
                })
                .thenExecuteFor(100, () -> held(crane[0], hand, 0, 0, -1))
                .thenExecute(() -> {
                    helper.assertTrue(load[0].getY() - middle.getY() > 3 && VehicleHarness.carrierOf(load[0]) == null, "still on the car");
                    level.removeBlock(middle.offset(-4, 4, 0), false);
                    helper.assertTrue(level.getBlockState(core).isAir(), "still stands");
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(!load[0].isRemoved() && load[0].getY() - middle.getY() < 2.5, "fell to " + (load[0].getY() - middle.getY()));
                    load[0].discard();
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    /** Nothing without a second track; over to it across a reload, repaired there, back; broken hall => car falls. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 7000)
    public static void aWorkshopShiftsACarAcross(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 43);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-16, 0, 0), from.add(16, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[2];
        RailCar[] car = new RailCar[2];
        ShopBlockEntity[] shop = new ShopBlockEntity[1];
        Hoisting.Refusal[] told = new Hoisting.Refusal[1];
        double[] seen = new double[4];
        long[] at = new long[1];
        // Second track a little off its place.
        Vec3 aside = new Vec3(7.3, 0, 0);
        BlockPos middle = BlockPos.containing(from.add(0, 0, 30)), core = middle.offset(-4, 2, 0);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    StationItem.Spot spot = StationContent.SHOP_ITEM.get().spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
                    Component refusal = spot.refusal() != null ? spot.refusal() : StationContent.SHOP_ITEM.get().place(level, spot);
                    helper.assertTrue(refusal == null && spot.lift() == Direction.EAST, "not placed: " + spot + refusal);
                    shop[0] = (ShopBlockEntity) level.getBlockEntity(core);
                    IEnergyStorage power = level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(11, 0, 0), null);
                    helper.assertTrue(power != null && power.receiveEnergy(100_000, false) == 100_000, "takes no power");
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 31.5));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed() && car[0].railSpeed() == 0, "not on the track"))
                .thenExecute(() -> {
                    car[0].getItemHandler().insertItem(0, new ItemStack(Items.RAW_IRON, 64), false);
                    seen[0] = car[0].getHealth();
                    shift(shop[0], level, 0, told);
                })
                .thenWaitUntil(() -> helper.assertTrue(told[0] == Hoisting.Refusal.NO_TRACK, "told " + told[0]))
                .thenExecute(() -> {
                    edge[1] = lay(helper, from.add(aside), 60);
                    shift(shop[0], level, 0, told);
                    at[0] = level.getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(shop[0].hoisting().step() == Hoisting.Step.CARRY, "at " + shop[0].hoisting().step() + ", told " + told[0]))
                .thenExecute(() -> {
                    helper.assertTrue(car[0].isHeld() && rail.trains().of(car[0].getUUID()) == null, "not in the hoist");
                    seen[1] = car[0].getY() - middle.getY();
                    var saved = shop[0].saveWithFullMetadata(level.registryAccess());
                    BlockState state = level.getBlockState(core);
                    level.removeBlockEntity(core);
                    shop[0] = (ShopBlockEntity) BlockEntity.loadStatic(core, state, saved, level.registryAccess());
                    level.setBlockEntity(shop[0]);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    double high = car[0].getY() - middle.getY();
                    helper.assertTrue(car[0].isHeld() && Math.abs(high - seen[1]) < 0.1, "fell over the reload: " + seen[1] + " -> " + high);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not down again, " + shop[0].hoisting().step()))
                .thenExecute(() -> {
                    seen[2] = level.getGameTime() - at[0];
                    CombinedAssault.LOGGER.info("[shop] over in {} ticks, hung {} up, stands {} {} {}", seen[2], seen[1],
                            car[0].getX() - from.x, car[0].getY() - middle.getY(), car[0].getZ() - from.z);
                    helper.assertTrue(Math.abs(car[0].getX() - from.x - aside.x) < 0.05 && Math.abs(car[0].getZ() - from.z - 31.5) < 0.1, "stands at " + car[0].position().subtract(from));
                    helper.assertTrue(car[0].getHealth() == seen[0] && car[0].countItem(Items.RAW_IRON) == 64, "hurt or emptied");
                    shift(shop[0], level, 1, told);
                    helper.assertTrue(told[0] == Hoisting.Refusal.BUSY, "two at once: " + told[0]);
                    fill(shop[0]);
                    VehicleSystems.cells(car[0]).forEach(cell -> cell.members().forEach(member -> member.setHealth(member.maxHealth() * 0.6F)));
                    helper.assertTrue(car[0].getHealth() < seen[0], "not damaged");
                })
                .thenIdle(150)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].getHealth() < seen[0] && !shop[0].mending().working(), "repaired out of nothing");
                    IItemHandler plates = level.getCapability(Capabilities.ItemHandler.BLOCK, middle.offset(4, 2, 3), null);
                    helper.assertTrue(plates.insertItem(0, new ItemStack(Items.DIRT), false).getCount() == 1, "takes dirt");
                    helper.assertTrue(plates.insertItem(0, new ItemStack(Items.IRON_INGOT, 64), false).isEmpty(), "takes no iron");
                })
                .thenWaitUntil(() -> helper.assertTrue(VehicleSystems.cells(car[0]).stream().allMatch(cell -> cell.ratio() == 1) && !shop[0].mending().working(), "still damaged"))
                .thenExecute(() -> {
                    int used = 64 - level.getCapability(Capabilities.ItemHandler.BLOCK, core, null).getStackInSlot(0).getCount();
                    CombinedAssault.LOGGER.info("[shop] repaired {} systems for {} iron", VehicleSystems.cells(car[0]).size(), used);
                    helper.assertTrue(used > 0 && used < 32, "used " + used);
                    fill(shop[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(!shop[0].hoisting().busy(), "hoists still down"))
                .thenExecute(() -> shift(shop[0], level, 1, told))
                .thenWaitUntil(() -> helper.assertTrue(told[0] == Hoisting.Refusal.NONE && !shop[0].hoisting().busy(), "at " + shop[0].hoisting().step() + ", told " + told[0]))
                .thenExecute(() -> {
                    helper.assertTrue(car[0].isRailed() && Math.abs(car[0].getX() - from.x) < 0.05, "not back: " + car[0].position().subtract(from));
                    fill(shop[0]);
                    shift(shop[0], level, 0, told);
                })
                .thenWaitUntil(() -> helper.assertTrue(shop[0].hoisting().step() == Hoisting.Step.CARRY, "at " + shop[0].hoisting().step()))
                .thenExecute(() -> level.removeBlock(middle.offset(-4, 6, 0), false))
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(core).isAir() && !car[0].isHeld() && car[0].getY() - middle.getY() < seen[1] - 1,
                            "still up: " + (car[0].getY() - middle.getY()));
                    car[0].discard();
                    helper.assertTrue(rail.remove(edge[0]) && rail.remove(edge[1]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    private static void fill(ShopBlockEntity shop) {
        shop.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, shop.getBlockPos(), null).receiveEnergy(100_000, false);
    }

    private static void shift(ShopBlockEntity shop, ServerLevel level, int from, Hoisting.Refusal[] told) {
        told[0] = null;
        shop.hoisting().shift(level, shop.middle(), shop.lift(), from, refusal -> told[0] = refusal);
    }

    /** Two humvees onto a flat car and back, then a missile into a rack and back. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 12000)
    public static void aCraneWorksAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 40);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-16, 0, 0), from.add(16, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        AbstractVehicle[] load = new AbstractVehicle[2];
        CraneBlockEntity[] crane = new CraneBlockEntity[1];
        long[] at = new long[5];
        float[] health = new float[1];
        UUID hand = UUID.randomUUID();
        Item nuclear = TrainGameTest.missile("nuclear");
        BlockPos middle = BlockPos.containing(from.add(0, 0, 30)), core = middle.offset(10, 1, -7);
        AABB pad = AABB.ofSize(from.add(6, 1, 30), 7, 4, 16);
        IntSupplier strapped = () -> (int) Arrays.stream(load).filter(v -> VehicleHarness.carrierOf(v) == car[0] && VehicleHarness.isMounted(v)).count();
        Supplier<String> state = () -> crane[0].lifting().report() + " at " + crane[0].lifting().at(0) + " " + crane[0].lifting().at(1) + " " + crane[0].lifting().at(2)
                + " holds " + crane[0].lifting().mass() + ", " + Arrays.stream(load).map(v -> v.position().subtract(from.add(0, 0, 30)).toString()).toList();
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    BlockPos.betweenClosed(middle.offset(3, -1, -6), middle.offset(9, -1, 6)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
                    StationItem.Spot spot = StationContent.CRANE_ITEM.get().spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
                    helper.assertTrue(spot.refusal() == null && StationContent.CRANE_ITEM.get().place(level, spot) == null, "not placed: " + spot);
                    crane[0] = (CraneBlockEntity) level.getBlockEntity(core);
                    crane[0].lifting().mode(Lifting.Mode.LOAD);
                    for (int i = 0; i < 2; i++) {
                        load[i] = (AbstractVehicle) CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation("humvee")).orElseThrow()
                                .construct(level, from.add(6, 0.1, 26.7 + 6.6 * i), 0, 0);
                        level.addFreshEntity(load[i]);
                    }
                })
                .thenExecuteFor(60, () -> level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(-4, 1, 7), null).receiveEnergy(100_000, false))
                .thenExecute(() -> {
                    helper.assertTrue(crane[0].lifting().report() == Lifting.Report.NO_TRAIN && !crane[0].lifting().moving(), "without a train: " + state.get());
                    car[0] = car(helper, "rail_flatbed", from.add(0, 0.5, 30));
                    health[0] = load[0].getHealth();
                    at[0] = level.getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(strapped.getAsInt() == 1, "none strapped: " + state.get()))
                .thenExecute(() -> {
                    var saved = crane[0].saveWithFullMetadata(level.registryAccess());
                    BlockState block = level.getBlockState(core);
                    level.removeBlockEntity(core);
                    crane[0] = (CraneBlockEntity) BlockEntity.loadStatic(core, block, saved, level.registryAccess());
                    level.setBlockEntity(crane[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(strapped.getAsInt() == 2 && !crane[0].lifting().moving(), "one strapped: " + state.get()))
                .thenExecute(() -> {
                    at[1] = level.getGameTime();
                    level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(-4, 1, 7), null).receiveEnergy(100_000, false);
                    crane[0].lifting().mode(Lifting.Mode.UNLOAD);
                })
                .thenWaitUntil(() -> helper.assertTrue(Arrays.stream(load).allMatch(v -> VehicleHarness.carrierOf(v) == null && v.getX() > from.x + 3 && v.getY() < middle.getY() + 1)
                        && !crane[0].lifting().loaded(), "not both on the pad: " + state.get()))
                .thenExecute(() -> {
                    at[2] = level.getGameTime();
                    helper.assertTrue(load[0].getHealth() == health[0] && load[1].getHealth() == health[0], "hurt: " + load[0].getHealth() + " " + load[1].getHealth());
                    Arrays.stream(load).forEach(Entity::discard);
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    car[0] = car(helper, "rail_transporter", from.add(0, 0.5, 30));
                    level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(-4, 1, 7), null).receiveEnergy(100_000, false);
                    crane[0].lifting().mode(Lifting.Mode.LOAD);
                    level.addFreshEntity(new ItemEntity(level, from.x + 6, middle.getY() + 0.1, from.z + 32, new ItemStack(nuclear, 1), 0, 0, 0));
                })
                .thenWaitUntil(() -> helper.assertTrue(crane[0].lifting().missile().loaded() && crane[0].lifting().at(Lifting.HOIST) == 0, "not picked: " + state.get()))
                .thenExecute(() -> car[0].discard())
                .thenIdle(100)
                .thenExecute(() -> {
                    helper.assertTrue(crane[0].lifting().missile().loaded() && crane[0].lifting().report() == Lifting.Report.NO_TRAIN && !crane[0].lifting().moving(), "train gone: " + state.get());
                    car[0] = car(helper, "rail_transporter", from.add(0, 0.5, 30));
                })
                .thenWaitUntil(() -> helper.assertTrue(crane[0].lifting().moving(), "does not go on: " + state.get()))
                .thenExecuteFor(60, () -> held(crane[0], hand, 0, 0, 0))
                .thenExecute(() -> helper.assertTrue(!crane[0].lifting().moving() && crane[0].lifting().missile().loaded(), "moves under a player's hand: " + state.get()))
                .thenWaitUntil(() -> helper.assertTrue(car[0].getItem(2).is(nuclear), "missile not in the rack: " + state.get()))
                .thenExecute(() -> {
                    at[3] = level.getGameTime();
                    crane[0].lifting().mode(Lifting.Mode.UNLOAD);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isEmpty() && level.getEntitiesOfClass(ItemEntity.class, pad, item -> item.getItem().is(nuclear)).size() == 1, "missile not on the pad: " + state.get()))
                .thenExecute(() -> {
                    at[4] = level.getGameTime();
                    CombinedAssault.LOGGER.info("[crane] alone: two humvees on in {}, off in {}, missile off in {}", at[1] - at[0], at[2] - at[1], at[4] - at[3]);
                    level.getEntitiesOfClass(ItemEntity.class, pad.inflate(12)).forEach(ItemEntity::discard);
                    level.removeBlock(middle.offset(-4, 4, 0), false);
                    level.getEntitiesOfClass(ItemEntity.class, pad.inflate(12)).forEach(ItemEntity::discard);
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void aCraneLoadsAMissile(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 38);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-16, 0, 0), from.add(16, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        CraneBlockEntity[] crane = new CraneBlockEntity[1];
        float[] seen = new float[4];
        UUID hand = UUID.randomUUID();
        Item nuclear = TrainGameTest.missile("nuclear");
        BlockPos middle = BlockPos.containing(from.add(0, 0, 30)), core = middle.offset(10, 1, -7);
        AABB pad = AABB.ofSize(from.add(5.1, 1, 30), 4, 4, 4);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    BlockPos.betweenClosed(middle.offset(3, -1, -6), middle.offset(9, -1, 6)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
                    StationItem.Spot spot = StationContent.CRANE_ITEM.get().spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
                    helper.assertTrue(spot.refusal() == null && StationContent.CRANE_ITEM.get().place(level, spot) == null, "not placed: " + spot);
                    crane[0] = (CraneBlockEntity) level.getBlockEntity(core);
                    level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(-4, 1, 7), null).receiveEnergy(100_000, false);
                    car[0] = car(helper, "rail_transporter", from.add(0, 0.5, 30));
                    level.addFreshEntity(new ItemEntity(level, from.x + 5.1, middle.getY() + 0.1, from.z + 30, new ItemStack(nuclear, 1), 0, 0, 0));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenWaitUntil(() -> helper.assertTrue(held(crane[0], hand, 0, crane[0].lifting().at(Lifting.TROLLEY) < 4.3F ? 1 : 0, 0)
                        && crane[0].lifting().at(Lifting.TROLLEY) > 4.2F && !crane[0].lifting().moving(), "at " + crane[0].lifting().at(Lifting.TROLLEY)))
                .thenExecuteFor(200, () -> held(crane[0], hand, 0, 0, 1))
                .thenExecute(() -> {
                    Lifting lifting = crane[0].lifting();
                    seen[0] = lifting.at(Lifting.HOIST);
                    CraneHook.Refusal refusal = lifting.grab(level, Direction.EAST);
                    helper.assertTrue(refusal == CraneHook.Refusal.NONE && lifting.missile().round().is(nuclear), "not picked at " + lifting.at(Lifting.TROLLEY) + " " + seen[0] + ": " + refusal);
                })
                .thenExecuteFor(140, () -> held(crane[0], hand, 0, 0, -1))
                .thenExecute(() -> {
                    helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, pad).isEmpty(), "still on the pad");
                    helper.assertTrue(crane[0].lifting().mass() == (float) TrainGameTest.missile("nuclear").preset().massKg(), "weighs " + crane[0].lifting().mass());
                    helper.assertTrue(crane[0].lifting().grab(level, Direction.EAST) == CraneHook.Refusal.NO_ROOM, "let go in the air");
                    var saved = crane[0].saveWithFullMetadata(level.registryAccess());
                    BlockState state = level.getBlockState(core);
                    level.removeBlockEntity(core);
                    crane[0] = (CraneBlockEntity) BlockEntity.loadStatic(core, state, saved, level.registryAccess());
                    level.setBlockEntity(crane[0]);
                })
                .thenIdle(20)
                .thenWaitUntil(() -> helper.assertTrue(held(crane[0], hand, 0, crane[0].lifting().at(Lifting.TROLLEY) > 0.9F ? -1 : 0, 0)
                        && Math.abs(crane[0].lifting().at(Lifting.TROLLEY)) < 0.6F && !crane[0].lifting().moving(), "at " + crane[0].lifting().at(Lifting.TROLLEY)))
                .thenExecuteFor(160, () -> held(crane[0], hand, 0, 0, 1))
                .thenExecute(() -> {
                    seen[1] = crane[0].lifting().at(Lifting.HOIST);
                    CraneHook.Refusal refusal = crane[0].lifting().grab(level, Direction.EAST);
                    helper.assertTrue(refusal == CraneHook.Refusal.NONE && car[0].getItem(2).is(nuclear) && !crane[0].lifting().missile().loaded(), "not in the long cradle at " + seen[1] + ": " + refusal);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    CraneHook.Refusal refusal = crane[0].lifting().grab(level, Direction.EAST);
                    helper.assertTrue(refusal == CraneHook.Refusal.NONE && car[0].isEmpty(), "not off the car again: " + refusal);
                })
                .thenExecuteFor(140, () -> held(crane[0], hand, 0, 0, -1))
                .thenWaitUntil(() -> helper.assertTrue(held(crane[0], hand, 0, crane[0].lifting().at(Lifting.TROLLEY) < 4.3F ? 1 : 0, 0)
                        && crane[0].lifting().at(Lifting.TROLLEY) > 4.2F && !crane[0].lifting().moving(), "at " + crane[0].lifting().at(Lifting.TROLLEY)))
                .thenExecuteFor(200, () -> held(crane[0], hand, 0, 0, 1))
                .thenExecute(() -> {
                    seen[2] = crane[0].lifting().at(Lifting.HOIST);
                    CraneHook.Refusal refusal = crane[0].lifting().grab(level, Direction.EAST);
                    CombinedAssault.LOGGER.info("[crane] missile picked at {}, into the car at {}, down at {}, depth {}", seen[0], seen[1], seen[2], MissileSling.depth(new ItemStack(nuclear)));
                    helper.assertTrue(refusal == CraneHook.Refusal.NONE && level.getEntitiesOfClass(ItemEntity.class, pad).size() == 1, "not down on the pad: " + refusal);
                    helper.assertTrue(crane[0].lifting().grab(level, Direction.EAST) == CraneHook.Refusal.NONE, "not up again");
                    level.removeBlock(middle.offset(-4, 4, 0), false);
                    helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, pad.inflate(2), item -> item.getItem().is(nuclear)).size() == 1, "lost with the crane");
                    level.getEntitiesOfClass(ItemEntity.class, pad.inflate(12)).forEach(ItemEntity::discard);
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    private static boolean held(CraneBlockEntity crane, UUID hand, int bridge, int trolley, int hoist) {
        if (!crane.lifting().take(hand)) {
            throw new IllegalStateException("controls taken");
        }
        crane.lifting().steer(bridge, trolley, hoist);
        return true;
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
                    StationItem.Spot spot = StationContent.UNLOADER_ITEM.get().spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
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

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3600)
    public static void aChargingStationFillsABatteryLocomotive(GameTestHelper helper) {
        charges(helper, 41, "rail_battery");
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3600)
    public static void aChargingStationFillsAnOverheadLocomotive(GameTestHelper helper) {
        charges(helper, 42, "rail_electric");
    }

    /** A train that waits at the station until it is full, then drives on. */
    private static void charges(GameTestHelper helper, int lane, String id) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, lane);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-4, 0, 0), from.add(-4, 0, 140));
        chunks.addAll(ForcedChunks.along(from.add(6, 0, 0), from.add(6, 0, 140)));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        ChargerBlockEntity[] station = new ChargerBlockEntity[1];
        IEnergyStorage[] power = new IEnergyStorage[1];
        BlockPos middle = BlockPos.containing(from.add(0, 0, 40));
        BlockPos dock = BlockPos.containing(from.add(-2, 0, 49)), yard = BlockPos.containing(from.add(-2, 0, 130));
        Supplier<String> state = () -> "z " + (car[0].getZ() - from.z) + " energy " + car[0].rawEnergy() + " arm " + station[0].charging().lowered(1)
                + " flowing " + station[0].charging().flowing() + " stored " + power[0].getEnergyStored();
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 140);
                    StationItem item = StationContent.CHARGER_ITEM.get();
                    helper.assertTrue(item.place(level, item.spot(rail.map(), from.add(0, 0, 40), from.add(5, 0, 40))) == null, "not placed");
                    station[0] = (ChargerBlockEntity) level.getBlockEntity(middle.offset(5, 1, 2));
                    power[0] = level.getCapability(Capabilities.EnergyStorage.BLOCK, middle.offset(3, 5, 1), null);
                    helper.assertTrue(power[0].receiveEnergy(3_000_000, false) == 3_000_000 && !power[0].canExtract(), "takes no power");
                    TrainGameTest.post(level, dock, RailContent.STOP.get(), "Dock");
                    TrainGameTest.post(level, yard, RailContent.STOP.get(), "Yard");
                    // off by three blocks: out of the arm's reach
                    car[0] = car(helper, id, from.add(0, 0.5, 43));
                    car[0].setEnergy(car[0].maxEnergy() / 2);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecuteAfter(60, () -> helper.assertTrue(station[0].charging().lowered(1) == 0 && power[0].getEnergyStored() == 3_000_000, "reached a car three blocks off"))
                .thenExecute(() -> {
                    car[0].discard();
                    car[0] = car(helper, id, from.add(0, 0.5, 14));
                    car[0].setEnergy(car[0].maxEnergy() / 2);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed() && rail.map().marks().stream().filter(m -> m.post() == dock.asLong() || m.post() == yard.asLong()).count() == 2, "not set up"))
                .thenExecute(() -> rail.dispatcher().schedule(car[0].getUUID(), new Schedule(List.of(
                        new Schedule.Stop("Dock", Schedule.Until.FULL, 0), new Schedule.Stop("Yard", Schedule.Until.TIME, 12000)))))
                .thenWaitUntil(() -> helper.assertTrue(station[0].charging().flowing(), "not charged: " + state.get()))
                .thenExecute(() -> {
                    double pads = middle.getY() + 7.08 - station[0].charging().lowered(1);
                    helper.assertTrue(Math.abs(pads - car[0].chargeContact().y) < 0.01, "pads at " + pads + ", contact at " + car[0].chargeContact().y);
                    helper.assertTrue(car[0].rawEnergy() < car[0].maxEnergy() && car[0].railSpeed() == 0, "full before the arm was down");
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].rawEnergy() > 0.999 * car[0].maxEnergy(), "not full: " + state.get()))
                .thenExecute(() -> helper.assertTrue(Math.abs(car[0].getZ() - from.z - 40) < 1.5 && power[0].getEnergyStored() < 3_000_000, "left early or free: " + state.get()))
                .thenWaitUntil(() -> helper.assertTrue(car[0].getZ() - from.z > 90 && station[0].charging().lowered(1) == 0, "did not leave: " + state.get()))
                .thenExecute(() -> {
                    level.removeBlock(dock, false);
                    level.removeBlock(yard, false);
                    car[0].discard();
                    level.removeBlock(middle.offset(5, 3, 0), false);
                    helper.assertTrue(level.getBlockState(middle.offset(5, 1, 2)).isAir() && level.getBlockState(middle.offset(0, 8, 0)).isAir(), "still stands");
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
                    StationItem.Spot spot = StationContent.FLUID_ITEM.get().spot(rail.map(), from.add(0, 0, 30), from.add(5, 0, 30));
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

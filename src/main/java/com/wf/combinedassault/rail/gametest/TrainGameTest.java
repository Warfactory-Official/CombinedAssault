package com.wf.combinedassault.rail.gametest;

import com.wf.combinedassault.dynamics.VehicleSettings;
import com.wf.wflib.rail.api.DesignClass;
import com.wf.wflib.rail.api.Routes;
import com.wf.wflib.rail.api.Alignment;
import com.wf.wflib.rail.api.AlignPoint;
import com.wf.combinedassault.rail.TrackBuilder;
import net.minecraft.core.Direction;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.rail.PostBlock;
import com.wf.combinedassault.rail.PumpBlock;
import com.wf.combinedassault.rail.RailContent;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.Supply;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.train.Dispatcher;
import com.wf.combinedassault.rail.station.StationContent;
import com.wf.combinedassault.rail.station.StationItem;
import com.wf.combinedassault.rail.train.Schedule;
import com.wf.combinedassault.rail.train.Train;
import com.wf.combinedassault.vehicle.part.DoorUnit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.physics.api.PhysicsStep;
import com.wf.wflib.physics.api.RegionHost;
import com.wf.wflib.testkit.api.ForcedChunks;
import com.wf.wflib.world.api.Deeprock;
import com.wf.wflib.drone.api.CrateEntity;
import com.wf.wflib.round.api.KineticPresets;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.warhead.api.Warheads;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissileContent;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.Satellite;
import com.wf.wflib.orbital.api.SatSpec;
import com.wf.wflib.orbital.api.SatPayloads;
import com.wf.wflib.orbital.api.OrbitElements;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import com.wf.wflib.missile.api.MissileItem;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.wf.combinedassault.rail.car.Rerail;
import com.wf.combinedassault.ballistics.BallisticsContent;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.minecraft.server.level.ServerPlayer;
import com.wf.wflib.probe.api.ProbeJobs;
import com.wf.wflib.probe.api.ProbeActions;
import org.joml.Vector3f;
import java.util.stream.Stream;
import java.util.concurrent.atomic.AtomicInteger;

@PrefixGameTestTemplate(false)
public class TrainGameTest {

    private static final int HEIGHT = 24;

    /** Clear of every arena and its forced chunks: a derailed car lands on what is below. */
    public static Vec3 lane(GameTestHelper helper, int lane) {
        BlockPos arena = helper.absolutePos(BlockPos.ZERO);
        return new Vec3(((arena.getX() - 800 - 200 * lane) & ~15) + 8.5, arena.getY() + HEIGHT, (arena.getZ() & ~15) + 0.5);
    }

    public static int lay(GameTestHelper helper, Vec3 from, double length) {
        RailLevel rail = RailLevel.get(helper.getLevel());
        var refusal = rail.lay(RailMap.toPoint(new Pose(from.x, from.y, from.z, Math.PI / 2, 0), from.x, from.y, from.z + length).orElseThrow());
        helper.assertTrue(refusal == null, "not laid: " + refusal);
        return rail.map().nearest(from.x, from.y, from.z + 1, 1).edge();
    }

    public static RailCar car(GameTestHelper helper, String id, Vec3 at) {
        return car(helper, id, at, 0);
    }

    public static RailCar car(GameTestHelper helper, String id, Vec3 at, float yaw) {
        ServerLevel level = helper.getLevel();
        RailCar car = (RailCar) CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation(id)).orElseThrow()
                .construct(level, at, 0, yaw);
        level.addFreshEntity(car);
        return car;
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 500)
    public static void carsStandOnTheTrackAndRollTogether(GameTestHelper helper) {
        RailLevel rail = RailLevel.get(helper.getLevel());
        Vec3 from = lane(helper, 1);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 60));
        ForcedChunks.set(helper.getLevel(), chunks, true);
        int[] edge = new int[1];
        RailCar[] cars = new RailCar[2];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(helper.getLevel(), chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    cars[0] = car(helper, "rail_locomotive", from.add(0.4, 0.5, 12));
                    cars[1] = car(helper, "rail_wagon", from.add(0, 0.5, 28.3));
                })
                .thenWaitUntil(() -> helper.assertTrue(cars[0].isRailed() && cars[1].isRailed(), "not on the track"))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(Math.abs(cars[0].getX() - from.x) < 1e-3 && Math.abs(cars[0].getY() - from.y - 0.36) < 1e-3,
                            "stands beside the track: " + cars[0].position().subtract(from));
                    helper.assertTrue(!cars[0].shouldBeSaved(), "a car on the track is saved twice");
                    Train train = rail.trains().of(cars[0].getUUID());
                    train.consist().stopShifted(0.45);
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(cars[0].getUUID()) == rail.trains().of(cars[1].getUUID())
                        && cars[0].coupled(true) && cars[1].coupled(false), "touching cars must couple"))
                .thenExecute(() -> {
                    CompoundTag saved = rail.save(new CompoundTag(), helper.getLevel().registryAccess());
                    RailLevel loaded = RailLevel.load(helper.getLevel(), saved);
                    helper.assertTrue(loaded.trains().of(cars[0].getUUID()).cars().size() == 2, "the save lost the train");
                    helper.assertTrue(saved.getList("cars", Tag.TAG_COMPOUND).stream().map(car -> ((CompoundTag) car).getUUID("id")).toList()
                            .containsAll(List.of(cars[0].getUUID(), cars[1].getUUID())), "the save lost the cars");
                    rail.uncouple(cars[1].getUUID(), false);
                    helper.assertTrue(rail.trains().of(cars[0].getUUID()) != rail.trains().of(cars[1].getUUID()), "still coupled");
                    helper.assertTrue(!rail.remove(edge[0]), "track taken from under a train");
                    cars[0].discard();
                    cars[1].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(cars[0].getUUID()) == null && rail.remove(edge[0]), "discarded cars stay on the track"))
                .thenExecute(() -> ForcedChunks.set(helper.getLevel(), chunks, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 500)
    public static void aBufferStopHoldsAWagonUntilOneComesTooFast(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 31);
        Vec3 end = from.add(0, 0, 40);
        List<ChunkPos> chunks = ForcedChunks.along(from, end.add(0, 0, 20));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 40);
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 30));
                    helper.assertTrue(rail.buffer(end, 3).cost() == 0, "set up in mid-air");
                    BlockPos.betweenClosed(BlockPos.containing(end.add(-2, -1, 0)), BlockPos.containing(end.add(2, -1, 3)))
                            .forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
                    helper.assertTrue(rail.buffer(from.add(0, 0, 20), 3).cost() == 0, "set up on open track");
                    helper.assertTrue(rail.buffer(end, 3).cost() == 1, "not set up");
                    helper.assertTrue(rail.buffer(end, 3).cost() == -1, "not handed back");
                    helper.assertTrue(rail.buffer(end, 3).cost() == 1, "not set up again");
                    RailMap loaded = RailLevel.load(level, rail.save(new CompoundTag(), level.registryAccess())).map();
                    helper.assertTrue(loaded.buffer(loaded.openEnd(end.x, end.y, end.z, 1)) != null, "the save lost it");
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> rail.trains().of(car[0].getUUID()).consist().push(2.5))
                .thenIdle(80)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].getHealth() == car[0].getMaxHealth(), "a gentle bump did harm");
                    rail.trains().of(car[0].getUUID()).consist().stopShifted(-3);
                    rail.trains().of(car[0].getUUID()).consist().push(8);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    double gap = end.z - car[0].getZ() - rail.trains().of(car[0].getUUID()).consist().length(0) / 2;
                    helper.assertTrue(car[0].isRailed() && Math.abs(gap) < 0.01, "stands " + gap + " from the buffer stop");
                    helper.assertTrue(rail.map().buffer(rail.map().openEnd(end.x, end.y, end.z, 1)) != null, "gave way to a slow wagon");
                    float left = car[0].getHealth() / car[0].getMaxHealth();
                    helper.assertTrue(left < 0.95 && left > 0.7, "health left " + left);
                    rail.trains().of(car[0].getUUID()).consist().stopShifted(-1);
                    rail.trains().of(car[0].getUUID()).consist().push(20);
                })
                .thenWaitUntil(() -> helper.assertTrue(!car[0].isRailed(), "held a wagon at 20 m/s"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.map().buffer(rail.map().openEnd(end.x, end.y, end.z, 1)) == null, "still stands");
                    helper.assertTrue(car[0].getDeltaMovement().horizontalDistance() < 0.8, "lost no speed: " + car[0].getDeltaMovement());
                    car[0].discard();
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    BlockPos.betweenClosed(BlockPos.containing(end.add(-2, -1, 0)), BlockPos.containing(end.add(2, -1, 3)))
                            .forEach(pos -> level.removeBlock(pos, false));
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    /** A row across the track, {@code high} blocks; {@code from} the lane, {@code z} along it. */
    private static void across(ServerLevel level, Vec3 from, double z, int high, BlockState state) {
        BlockPos.betweenClosed(BlockPos.containing(from.add(-1, 1, z)), BlockPos.containing(from.add(1, high, z)))
                .forEach(pos -> level.setBlock(pos, state, 2));
    }

    /** From the front of {@code car} to the row at 50. */
    private static double ahead(RailCar car, Vec3 from) {
        return BlockPos.containing(from.add(0, 1, 50)).getZ() - car.getZ() - car.spec().length() / 2;
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 700)
    public static void blocksOnTheTrackBreakHoldOrDerail(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 32);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 110));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        // Speed last tick, most lost in one.
        double[] speed = new double[2];
        RailCar[] car = new RailCar[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 8));
                    BlockPos.betweenClosed(BlockPos.containing(from.add(-6, -1, 0)), BlockPos.containing(from.add(6, -1, 110)))
                            .forEach(pos -> level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2));
                    edge[0] = lay(helper, from, 108);
                    // A platform and a carpet are no obstacle.
                    BlockPos.betweenClosed(BlockPos.containing(from.add(2, 0, 0)), BlockPos.containing(from.add(2, 1, 60)))
                            .forEach(pos -> level.setBlock(pos, Blocks.OBSIDIAN.defaultBlockState(), 2));
                    across(level, from, 18, 1, Blocks.STONE.defaultBlockState());
                    across(level, from, 50, 1, Blocks.OBSIDIAN.defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    speed[0] = 6;
                    rail.trains().of(car[0].getUUID()).consist().push(6);
                })
                .thenExecuteFor(20, () -> {
                    double now = rail.trains().of(car[0].getUUID()).consist().speed(0);
                    speed[1] = Math.max(speed[1], speed[0] - now);
                    speed[0] = now;
                })
                .thenExecute(() -> {
                    helper.assertTrue(car[0].isRailed() && level.getBlockState(BlockPos.containing(from.add(0, 1, 18))).isAir(), "held by stone");
                    // Its brakes are on: up to 0.15 a tick more.
                    double cost = 3 * 1.5 * VehicleSettings.current().ramBreakMomentum() / car[0].laserMassKg() * 20;
                    helper.assertTrue(speed[1] > cost && speed[1] < cost + 0.15, "lost " + speed[1] + " m/s, not " + cost);
                })
                .thenWaitUntil(() -> {
                    rail.trains().of(car[0].getUUID()).consist().push(2);
                    helper.assertTrue(ahead(car[0], from) < 0.6, "still " + ahead(car[0], from) + " from the obsidian");
                })
                .thenExecuteFor(30, () -> {
                    rail.trains().of(car[0].getUUID()).consist().push(2);
                    helper.assertTrue(car[0].isRailed() && ahead(car[0], from) > -0.05, "pushed into the obsidian: " + ahead(car[0], from));
                })
                .thenWaitUntil(() -> {
                    rail.trains().of(car[0].getUUID()).consist().push(-2);
                    helper.assertTrue(ahead(car[0], from) > 8, "does not back away");
                })
                .thenWaitUntil(() -> {
                    if (rail.trains().of(car[0].getUUID()) != null) {
                        rail.trains().of(car[0].getUUID()).consist().push(12);
                        // A region may tick it again before the railway hears of the blow.
                        car[0].tick();
                        car[0].tick();
                    }
                    helper.assertTrue(!car[0].isRailed(), "took obsidian at 12 m/s");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    // 0.125 a tonne and (m/s)^2, once.
                    double blow = 0.125 * car[0].laserMassKg() / 1000 * 12 * 12;
                    double took = car[0].getMaxHealth() - car[0].getHealth();
                    helper.assertTrue(!car[0].isRemoved() && !car[0].isDestroyed() && took > 0.5 * blow && took < 1.5 * blow, "took " + took + ", one blow is " + blow);
                    helper.assertTrue(level.getBlockState(BlockPos.containing(from.add(0, 1, 50))).is(Blocks.OBSIDIAN) && ahead(car[0], from) < 5 && ahead(car[0], from) > -3, "went through: " + ahead(car[0], from));
                    car[0].discard();
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    BlockPos.betweenClosed(BlockPos.containing(from.add(-6, -1, 0)), BlockPos.containing(from.add(6, 1, 110)))
                            .forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2));
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 500)
    public static void aCarLeavesTheTrackWhereItIsBroken(GameTestHelper helper) {
        RailLevel rail = RailLevel.get(helper.getLevel());
        Vec3 from = lane(helper, 2);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 40));
        ForcedChunks.set(helper.getLevel(), chunks, true);
        int[] edge = new int[1];
        RailCar[] cars = new RailCar[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(helper.getLevel(), chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 40);
                    cars[0] = car(helper, "rail_wagon", from.add(0, 0.5, 10));
                })
                .thenWaitUntil(() -> helper.assertTrue(cars[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    helper.getLevel().removeBlock(BlockPos.containing(from.add(0, 0, 13)), false);
                    rail.trains().of(cars[0].getUUID()).consist().push(6);
                })
                .thenWaitUntil(() -> helper.assertTrue(!cars[0].isRailed() && rail.trains().of(cars[0].getUUID()) == null, "rolled over the gap"))
                .thenExecute(() -> helper.assertTrue(cars[0].getDeltaMovement().horizontalDistance() > 0.1, "lost its speed: " + cars[0].getDeltaMovement()))
                .thenWaitUntil(() -> helper.assertTrue(cars[0].getY() < from.y + 0.2, "a derailed car must drop off the rails: " + (cars[0].getY() - from.y)))
                .thenExecute(() -> {
                    cars[0].discard();
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                })
                .thenExecute(() -> ForcedChunks.set(helper.getLevel(), chunks, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1500)
    public static void aCarRollsThroughUnloadedChunksAndComesBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 0);
        List<ChunkPos> near = ForcedChunks.along(from, from.add(0, 0, 15));
        List<ChunkPos> track = ForcedChunks.along(from, from.add(0, 0, 120));
        ForcedChunks.set(level, near, true);
        ForcedChunks.set(level, track, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 120);
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 8));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> ForcedChunks.set(level, track, false))
                .thenWaitUntil(() -> helper.assertTrue(!level.isPositionEntityTicking(BlockPos.containing(from.add(0, 0, 40))), "far chunk still ticks"))
                .thenExecute(() -> rail.trains().of(car[0].getUUID()).consist().push(14))
                .thenWaitUntil(() -> {
                    Train train = rail.trains().of(car[0].getUUID());
                    helper.assertTrue(train != null && train.consist().speed(0) == 0, "still rolling");
                    helper.assertTrue(car[0].isRemoved() && level.getEntity(car[0].getUUID()) == null, "the entity stayed behind");
                })
                .thenExecute(() -> ForcedChunks.set(level, track, true))
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(car[0].getUUID()) instanceof RailCar back && back.isRailed(), "not back"))
                .thenExecute(() -> {
                    RailCar back = (RailCar) level.getEntity(car[0].getUUID());
                    helper.assertTrue(back != car[0] && back.getZ() > from.z + 30, "back in the wrong place: " + (back.getZ() - from.z));
                    back.discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> {
                    ForcedChunks.set(level, track, false);
                    ForcedChunks.set(level, near, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1500)
    public static void aTrainSpansTwoRegions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        int n = 22;
        Vec3 from = lane(helper, 3);
        List<ChunkPos> track = ForcedChunks.along(from, from.add(0, 0, 360));
        List<ChunkPos> ends = new ArrayList<>(ForcedChunks.along(from, from.add(0, 0, 40)));
        ends.addAll(ForcedChunks.along(from.add(0, 0, 290), from.add(0, 0, 340)));
        ForcedChunks.set(level, ends, true);
        ForcedChunks.set(level, track, true);
        int[] edges = new int[3];
        UUID[] cars = new UUID[n];
        double[] was = new double[2];
        AtomicInteger[] region = {new AtomicInteger(-1), new AtomicInteger(-1)};
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    for (int i = 0; i < edges.length; i++) {
                        edges[i] = lay(helper, from.add(0, 0, 120 * i), 120);
                    }
                    for (int i = 0; i < n; i++) {
                        cars[i] = car(helper, "rail_wagon", from.add(0, 0.5, 10 + 14.3 * i)).getUUID();
                    }
                })
                .thenWaitUntil(() -> {
                    for (UUID car : cars) {
                        helper.assertTrue(level.getEntity(car) instanceof RailCar c && c.isRailed(), "not on the track");
                    }
                })
                .thenExecute(() -> {
                    for (int i = 0; i < n; i++) {
                        rail.trains().of(cars[i]).consist().stopShifted(-0.45 * i);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(cars[0]).cars().size() == n, "not one train"))
                .thenExecute(() -> ForcedChunks.set(level, track, false))
                .thenWaitUntil(() -> {
                    helper.assertTrue(level.getEntity(cars[n / 2]) == null, "the middle is still loaded");
                    helper.assertTrue(level.getEntity(cars[0]) != null && level.getEntity(cars[n - 1]) != null, "an end is gone");
                })
                .thenWaitUntil(() -> {
                    RegionHost host = PhysicsStep.regionHost();
                    if (host != null) {
                        for (int i = 0; i < 2; i++) {
                            AtomicInteger at = region[i];
                            host.runOnOwner(level, level.getEntity(cars[i * (n - 1)]).blockPosition(), () -> at.set(host.currentRegion()));
                        }
                        helper.assertTrue(region[0].get() != -1 && region[1].get() != -1 && region[0].get() != region[1].get(),
                                "both ends in one region: " + region[0] + ", " + region[1]);
                    }
                })
                .thenExecute(() -> {
                    was[0] = level.getEntity(cars[0]).getZ();
                    was[1] = level.getEntity(cars[n - 1]).getZ();
                    rail.trains().of(cars[0]).consist().push(8);
                })
                .thenIdle(5)
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(cars[0]).consist().speed(0) == 0, "still rolling"))
                .thenIdle(10)
                .thenExecute(() -> {
                    double first = level.getEntity(cars[0]).getZ() - was[0];
                    double last = level.getEntity(cars[n - 1]).getZ() - was[1];
                    helper.assertTrue(Math.abs(first) > 2 && Math.abs(first - last) < 2, "the ends moved apart: " + first + ", " + last);
                    Train train = rail.trains().of(cars[0]);
                    helper.assertTrue(train.cars().size() == n && train == rail.trains().of(cars[n - 1]), "the train came apart");
                    for (UUID car : cars) {
                        if (level.getEntity(car) != null) {
                            level.getEntity(car).discard();
                        }
                        rail.lost(car);
                    }
                })
                .thenWaitUntil(() -> {
                    for (int edge : edges) {
                        helper.assertTrue(!rail.map().net().isLive(edge) || rail.remove(edge), "still on the track");
                    }
                })
                .thenExecute(() -> ForcedChunks.set(level, ends, false))
                .thenSucceed();
    }

    private static void collide(GameTestHelper helper, int lane, String id, boolean derails) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, lane);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 80));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        AbstractVehicle[] other = new AbstractVehicle[1];
        LivingEntity[] cow = new LivingEntity[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(from.add(-5, -1, 0)), BlockPos.containing(from.add(5, -1, 75)))) {
                        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
                    }
                    edge[0] = lay(helper, from, 78);
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 8));
                    other[0] = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation(id)).orElseThrow()
                            .construct(level, from.add(0, 0.3, 27), 0, 0);
                    level.addFreshEntity(other[0]);
                    cow[0] = EntityType.COW.create(level);
                    cow[0].moveTo(from.add(0, 0.3, 19));
                    ((Mob) cow[0]).setNoAi(true);
                    level.addFreshEntity(cow[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(cow[0].isAlive() && Math.abs(other[0].getZ() - from.z - 27) < 1, "disturbed before the train came");
                    rail.trains().of(car[0].getUUID()).consist().push(16);
                })
                .thenWaitUntil(() -> helper.assertTrue(!cow[0].isAlive(), "the cow lives"))
                .thenWaitUntil(() -> helper.assertTrue(other[0].getZ() - from.z > 28, "not pushed: " + (other[0].getZ() - from.z)))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].isRailed() != derails, id + (derails ? " did not derail" : " derailed") + " the wagon");
                    helper.assertTrue(other[0].getHealth() < other[0].getMaxHealth() && car[0].getHealth() < car[0].getMaxHealth(), "no damage");
                    double gap = other[0].getZ() - car[0].getZ();
                    helper.assertTrue(gap > (derails ? 10 : 8.5), "went through each other: " + gap);
                    car[0].discard();
                    other[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(!rail.map().net().isLive(edge[0])
                        || rail.trains().of(car[0].getUUID()) == null && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> ForcedChunks.set(level, chunks, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 700)
    public static void aTrainShovesALightVehicleAside(GameTestHelper helper) {
        collide(helper, 4, "humvee", false);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 700)
    public static void aTankOnTheTrackDerailsAWagon(GameTestHelper helper) {
        collide(helper, 5, "m1a2", true);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 700)
    public static void aStandingTrainStopsAVehicle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 6);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        AbstractVehicle[] tank = new AbstractVehicle[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(from.add(-5, -1, 0)), BlockPos.containing(from.add(5, -1, 58)))) {
                        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
                    }
                    edge[0] = lay(helper, from, 58);
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 40));
                    tank[0] = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation("m1a2")).orElseThrow()
                            .construct(level, from.add(0, 0.3, 20), 0, 0);
                    level.addFreshEntity(tank[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenIdle(20)
                .thenExecute(() -> tank[0].setDeltaMovement(0, 0, 0.8))
                .thenWaitUntil(() -> helper.assertTrue(car[0].getZ() - tank[0].getZ() < 17, "the tank did not get there"))
                .thenIdle(60)
                .thenExecute(() -> {
                    double gap = car[0].getZ() - tank[0].getZ();
                    helper.assertTrue(gap > 10 && gap < 17, "the wagon did not stop it: " + gap);
                    helper.assertTrue(car[0].isRailed() && Math.abs(car[0].getZ() - from.z - 40) < 0.01, "the wagon moved: " + (car[0].getZ() - from.z));
                    car[0].discard();
                    tank[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> ForcedChunks.set(level, chunks, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 4000)
    public static void aScheduledTrainObeysASignalAndStops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 7);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 160));
        chunks.addAll(ForcedChunks.along(from, from.add(0, 0, 160)));
        ForcedChunks.set(level, chunks, true);
        int[] edges = new int[2];
        RailCar[] cars = new RailCar[2];
        BlockPos signal = BlockPos.containing(from.add(-2, 0, 60));
        BlockPos stop = BlockPos.containing(from.add(-2, 0, 145));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edges[0] = lay(helper, from, 80);
                    edges[1] = lay(helper, from.add(0, 0, 80), 80);
                    cars[0] = car(helper, "rail_locomotive", from.add(0, 0.5, 20));
                    cars[1] = car(helper, "rail_wagon", from.add(0, 0.5, 100));
                    post(level, signal, RailContent.SIGNAL.get(), "");
                    post(level, stop, RailContent.STOP.get(), "Depot");
                })
                .thenWaitUntil(() -> helper.assertTrue(cars[0].isRailed() && cars[1].isRailed() && rail.map().marks().stream()
                        .filter(m -> m.post() == signal.asLong() || m.post() == stop.asLong()).filter(Mark::rising).count() == 2, "not set up"))
                .thenExecute(() -> {
                    cars[0].setEnergy(1000);
                    rail.dispatcher().schedule(cars[0].getUUID(), new Schedule(List.of(new Schedule.Stop("Depot", Schedule.Until.TIME, 12000))));
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.dispatcher().state(cars[0].getUUID()) == Dispatcher.State.HELD
                        && cars[0].getZ() - from.z > 45 && cars[0].railSpeed() == 0, "not held: " + rail.dispatcher().state(cars[0].getUUID())
                        + " z " + (cars[0].getZ() - from.z) + " power " + cars[0].getPower()))
                .thenExecute(() -> {
                    helper.assertTrue(cars[0].getZ() - from.z < 51.5, "ran the signal: " + (cars[0].getZ() - from.z));
                    helper.assertTrue(!level.getBlockState(signal).getValue(PostBlock.CLEAR), "the lamp is green");
                    cars[1].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.dispatcher().state(cars[0].getUUID()) == Dispatcher.State.WAITING, "not at the stop"))
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(Math.abs(cars[0].getZ() - from.z - 145.5 + 9) < 2, "stopped at " + (cars[0].getZ() - from.z));
                    level.removeBlock(signal, false);
                    level.removeBlock(stop, false);
                    cars[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(cars[0].getUUID()) == null
                        && rail.map().marks().stream().noneMatch(m -> m.post() == signal.asLong() || m.post() == stop.asLong()), "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edges[0]) && rail.remove(edges[1]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3000)
    public static void aChargedBatteryLocomotiveDrivesOff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 17);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-3, 0, 0), from.add(-3, 0, 120));
        chunks.addAll(ForcedChunks.along(from, from.add(0, 0, 120)));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        BlockPos stop = BlockPos.containing(from.add(-2, 0, 110));
        BlockPos charger = BlockPos.containing(from.add(5, 1, 22));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 120);
                    car[0] = car(helper, "rail_battery", from.add(0, 0.5, 20));
                    car[0].setEnergy(0);
                    post(level, stop, RailContent.STOP.get(), "Yard");
                    StationItem item = StationContent.CHARGER_ITEM.get();
                    helper.assertTrue(item.place(level, item.spot(rail.map(), from.add(0, 0, 20), from.add(5, 0, 20))) == null, "charger not placed");
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed()
                        && rail.map().marks().stream().anyMatch(m -> m.post() == stop.asLong()), "not set up"))
                .thenExecute(() -> rail.dispatcher().schedule(car[0].getUUID(),
                        new Schedule(List.of(new Schedule.Stop("Yard", Schedule.Until.TIME, 12000)))))
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].railSpeed() == 0 && car[0].rawEnergy() == 0, "drove on an empty battery");
                    IEnergyStorage cable = level.getCapability(Capabilities.EnergyStorage.BLOCK, charger, Direction.UP);
                    helper.assertTrue(cable.receiveEnergy(100_000, false) == 100_000 && !cable.canExtract(), "charger refuses power");
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.dispatcher().state(car[0].getUUID()) == Dispatcher.State.WAITING
                        && car[0].getZ() - from.z > 80, "z " + (car[0].getZ() - from.z) + " energy " + car[0].rawEnergy()))
                .thenExecute(() -> {
                    helper.assertTrue(car[0].rawEnergy() < 100, "drove for free: " + car[0].rawEnergy());
                    level.removeBlock(stop, false);
                    level.removeBlock(charger, false);
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null
                        && rail.map().marks().stream().noneMatch(m -> m.post() == stop.asLong()), "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3000)
    public static void aLocomotiveRunsUnderTheWire(GameTestHelper helper) {
        runsOn(helper, 18, "rail_electric", Supply.OVERHEAD);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3000)
    public static void aBatteryLocomotiveRunsOnTheThirdRail(GameTestHelper helper) {
        runsOn(helper, 19, "rail_battery", Supply.THIRD_RAIL);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3000)
    public static void theWireChargesALocomotiveInUnloadedChunks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 20);
        List<ChunkPos> track = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 160));
        ForcedChunks.set(level, track, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        BlockPos substation = BlockPos.containing(from.add(-2, 0, 155));
        List<ChunkPos> end = List.of(new ChunkPos(substation));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 160);
                    car[0] = car(helper, "rail_electric", from.add(0, 0.5, 12));
                    car[0].setEnergy(0);
                    post(level, substation, RailContent.SUBSTATION.get(), "");
                    helper.assertTrue(rail.electrify(edge[0], Supply.OVERHEAD, true) == null, "no room for the wire");
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed()
                        && rail.map().marks().stream().anyMatch(m -> m.post() == substation.asLong()), "not set up"))
                .thenExecute(() -> {
                    ForcedChunks.set(level, track, false);
                    ForcedChunks.set(level, end, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(car[0].getUUID()) == null
                        && !level.isLoaded(BlockPos.containing(from.add(0, 0, 12))), "still loaded"))
                .thenExecute(() -> {
                    IEnergyStorage cable = level.getCapability(Capabilities.EnergyStorage.BLOCK, substation, Direction.UP);
                    helper.assertTrue(cable != null && cable.receiveEnergy(100_000, false) == 100_000, "substation refuses power");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    IEnergyStorage cable = level.getCapability(Capabilities.EnergyStorage.BLOCK, substation, Direction.UP);
                    helper.assertTrue(cable.getEnergyStored() == 0, "section took nothing");
                    level.removeBlock(substation, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.map().marks().stream().noneMatch(m -> m.post() == substation.asLong()), "still feeding"))
                .thenExecute(() -> ForcedChunks.set(level, track, true))
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(car[0].getUUID()) instanceof RailCar back && back.isRailed(), "car not back"))
                .thenExecute(() -> {
                    RailCar back = (RailCar) level.getEntity(car[0].getUUID());
                    helper.assertTrue(Math.abs(back.rawEnergy() - 100) < 1, "came back with " + back.rawEnergy());
                    back.discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> ForcedChunks.set(level, track, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 4000)
    public static void aSteamLocomotiveBurnsItsStoresLoadedAndUnloaded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 21);
        List<ChunkPos> track = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 250));
        ForcedChunks.set(level, track, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        int[] water = new int[1];
        BlockPos stop = BlockPos.containing(from.add(-2, 0, 240));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 250);
                    car[0] = car(helper, "rail_steam", from.add(0, 0.5, 12));
                    post(level, stop, RailContent.STOP.get(), "Coaling");
                    car[0].toggleEngine(true);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed()
                        && rail.map().marks().stream().anyMatch(m -> m.post() == stop.asLong()), "not set up"))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].rawEnergy() == 0, "steam from nothing: " + car[0].rawEnergy());
                    car[0].setItem(0, new ItemStack(Items.DIRT, 5));
                    car[0].setItem(1, new ItemStack(Items.COAL, 20));
                    car[0].cargoTank().fill(new FluidStack(Fluids.WATER, 5000), IFluidHandler.FluidAction.EXECUTE);
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    float bar = car[0].rawEnergy();
                    helper.assertTrue(bar > 1 && bar < 1.6, "raised " + bar + " bar in 200 ticks");
                    helper.assertTrue(car[0].countItem(Items.COAL) < 20 && car[0].countItem(Items.DIRT) == 5, "burnt the wrong thing");
                    water[0] = car[0].cargoTank().getFluidInTank(0).getAmount();
                    helper.assertTrue(water[0] < 5000, "boiled nothing");
                    rail.dispatcher().schedule(car[0].getUUID(), new Schedule(List.of(new Schedule.Stop("Coaling", Schedule.Until.TIME, 12000))));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].getZ() > from.z + 18, "at " + (car[0].getZ() - from.z)))
                .thenExecute(() -> ForcedChunks.set(level, track, false))
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(car[0].getUUID()) == null
                        && !level.isLoaded(BlockPos.containing(from.add(0, 0, 60))), "still loaded"))
                .thenWaitUntil(() -> helper.assertTrue(rail.dispatcher().state(car[0].getUUID()) == Dispatcher.State.WAITING, "not there"))
                .thenExecute(() -> ForcedChunks.set(level, track, true))
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(car[0].getUUID()) instanceof RailCar back && back.isRailed(), "car not back"))
                .thenIdle(5)
                .thenExecute(() -> {
                    RailCar back = (RailCar) level.getEntity(car[0].getUUID());
                    helper.assertTrue(back.getZ() > from.z + 220, "at " + (back.getZ() - from.z));
                    int left = back.cargoTank().getFluidInTank(0).getAmount();
                    helper.assertTrue(left < water[0] - 100 && left > 0, "water " + water[0] + " -> " + left + ", coal " + back.countItem(Items.COAL)
                            + ", bar " + back.rawEnergy() + ", tick " + helper.getTick());
                    helper.assertTrue(back.countItem(Items.COAL) < 19 && back.countItem(Items.COAL) > 0, "coal " + back.countItem(Items.COAL));
                    helper.assertTrue(back.rawEnergy() > 0, "no steam left");
                    level.removeBlock(stop, false);
                    back.discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null
                        && rail.map().marks().stream().noneMatch(m -> m.post() == stop.asLong()) && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> ForcedChunks.set(level, track, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 4000)
    public static void aDrillBuildsAPlannedRoute(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 22);
        List<ChunkPos> track = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 60));
        ForcedChunks.set(level, track, true);
        List<AlignPoint> points = List.of(new AlignPoint(from.x, from.z + 30, 45), new AlignPoint(from.x, from.z + 65, 45),
                new AlignPoint(from.x + 25, from.z + 105, 45, from.y + 1));
        Alignment route = new Alignment(UUID.randomUUID(), "drilled", null, null, DesignClass.YARD, 0, points);
        RailCar[] car = new RailCar[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    lay(helper, from, 30);
                    car[0] = car(helper, "rail_drill", from.add(0, 0.5, 12), 180);
                    for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(from.add(-4, -1, 40)), BlockPos.containing(from.add(4, 8, 42)))) {
                        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
                    }
                    for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(from.add(-1, 1, 41)), BlockPos.containing(from.add(1, 3, 41)))) {
                        level.setBlock(pos, (Deeprock.BLOCK.isBound() ? Deeprock.BLOCK.get() : Blocks.DEEPSLATE).defaultBlockState(), 2);
                    }
                    Routes.put(level, route);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    car[0].setEnergy(1000);
                    rail.builder().build(car[0].getUUID(), route.id(), null);
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.builder().state(car[0].getUUID()) == TrackBuilder.State.NO_BLOCKS, "state " + rail.builder().state(car[0].getUUID())))
                .thenExecute(() -> {
                    for (int i = 0; i < 10; i++) {
                        car[0].setItem(i, new ItemStack(Items.COBBLESTONE, 64));
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.builder().state(car[0].getUUID()) == TrackBuilder.State.NO_TRACK, "state " + rail.builder().state(car[0].getUUID())))
                .thenExecute(() -> {
                    helper.assertTrue(rail.map().nearest(from.x, from.y, from.z + 38, 3) == null, "laid track without any");
                    car[0].setItem(10, new ItemStack(RailContent.TRACK_ITEM.get(), 64));
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.builder().state(car[0].getUUID()) == null, "at " + car[0].position().subtract(from)
                        + " state " + rail.builder().state(car[0].getUUID()) + " track " + car[0].countItem(RailContent.TRACK_ITEM.get())))
                .thenExecute(() -> {
                    RailMap.Hit end = rail.map().nearest(from.x + 25, from.y + 1, from.z + 105, 4);
                    helper.assertTrue(end != null, "the track does not reach the end of the route");
                    TrackSample last = new TrackSample();
                    rail.map().path(end.edge()).sample(end.chainage(), last);
                    helper.assertTrue(Math.abs(last.y - from.y - 1) < 0.2, "ends at height " + (last.y - from.y));
                    helper.assertTrue(!Routes.get(level, route.id()).built().spans().isEmpty(), "the map does not show it built");
                    helper.assertTrue(rail.map().connected(end.edge()).contains(rail.map().nearest(from.x, from.y, from.z + 1, 1).edge()), "not joined to where it set out");
                    helper.assertTrue(level.getBlockState(BlockPos.containing(from.add(0, 2, 41))).isAir(), "the wall still stands in the way");
                    helper.assertTrue(level.getBlockState(BlockPos.containing(from.add(-4, 8, 41))).is(Blocks.STONE), "dug more than the way through");
                    helper.assertTrue(!car[0].isRemoved(), "left behind by its own loading");
                    int used = 64 - car[0].countItem(RailContent.TRACK_ITEM.get());
                    helper.assertTrue(used >= 35 && used <= 50, "track used " + used);
                    helper.assertTrue(car[0].countItem(Items.COBBLESTONE) < 640, "bridged for free");
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "still on the track"))
                .thenExecute(() -> {
                    Routes.remove(level, route.id());
                    for (int edge : List.copyOf(rail.map().connected(rail.map().nearest(from.x, from.y, from.z + 1, 1).edge()))) {
                        helper.assertTrue(rail.remove(edge), "track still held");
                    }
                    ForcedChunks.set(level, track, false);
                })
                .thenSucceed();
    }

    private static void runsOn(GameTestHelper helper, int lane, String id, Supply supply) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, lane);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-3, 0, 0), from.add(-3, 0, 120));
        chunks.addAll(ForcedChunks.along(from, from.add(0, 0, 120)));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        BlockPos stop = BlockPos.containing(from.add(-2, 0, 110));
        BlockPos substation = BlockPos.containing(from.add(-2, 0, 20));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 120);
                    car[0] = car(helper, id, from.add(0, 0.5, 20));
                    car[0].setEnergy(0);
                    post(level, stop, RailContent.STOP.get(), "Supplied by " + supply);
                    post(level, substation, RailContent.SUBSTATION.get(), "");
                    helper.assertTrue(rail.electrify(edge[0], supply, true) == null, "no room for the wire");
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed()
                        && rail.map().marks().stream().anyMatch(m -> m.post() == stop.asLong()), "not set up"))
                .thenExecute(() -> rail.dispatcher().schedule(car[0].getUUID(),
                        new Schedule(List.of(new Schedule.Stop("Supplied by " + supply, Schedule.Until.TIME, 12000)))))
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].railSpeed() == 0 && car[0].rawEnergy() == 0, "drove under a dead supply");
                    IEnergyStorage cable = level.getCapability(Capabilities.EnergyStorage.BLOCK, substation, Direction.UP);
                    helper.assertTrue(cable.receiveEnergy(100_000, false) == 100_000 && !cable.canExtract(), "substation refuses power");
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.dispatcher().state(car[0].getUUID()) == Dispatcher.State.WAITING
                        && car[0].getZ() - from.z > 80, "z " + (car[0].getZ() - from.z) + " energy " + car[0].rawEnergy()))
                .thenExecute(() -> {
                    level.removeBlock(stop, false);
                    level.removeBlock(substation, false);
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null
                        && rail.map().marks().stream().noneMatch(m -> m.post() == stop.asLong() || m.post() == substation.asLong()), "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1200)
    public static void hoppersLoadAndUnloadAWagon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 8);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] wagon = new RailCar[1];
        BlockPos above = BlockPos.containing(from.add(0, 4, 30));
        BlockPos below = BlockPos.containing(from.add(0, -1, 32));
        BlockState ground = level.getBlockState(below);
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    wagon[0] = car(helper, "rail_wagon", from.add(0, 0.5, 30));
                })
                .thenWaitUntil(() -> helper.assertTrue(wagon[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    level.setBlockAndUpdate(above, Blocks.HOPPER.defaultBlockState());
                    ((HopperBlockEntity) level.getBlockEntity(above)).setItem(0, new ItemStack(Items.COAL, 5));
                })
                .thenWaitUntil(() -> helper.assertTrue(wagon[0].countItem(Items.COAL) == 5, "loaded " + wagon[0].countItem(Items.COAL)))
                .thenExecute(() -> level.setBlockAndUpdate(below, Blocks.HOPPER.defaultBlockState()))
                .thenWaitUntil(() -> helper.assertTrue(wagon[0].isEmpty()
                        && ((HopperBlockEntity) level.getBlockEntity(below)).countItem(Items.COAL) == 5, "not unloaded"))
                .thenExecute(() -> {
                    level.removeBlock(above, false);
                    level.setBlockAndUpdate(below, ground);
                    wagon[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(wagon[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1200)
    public static void aPumpFillsAndEmptiesATankCar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 9);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        double[] empty = new double[1];
        BlockPos pump = BlockPos.containing(from.add(-2, 0, 30));
        BlockPos source = pump.west();
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    car[0] = car(helper, "rail_tanker", from.add(0, 0.5, 30));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    empty[0] = rail.trains().of(car[0].getUUID()).consist().mass(0);
                    level.setBlockAndUpdate(source, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
                    level.setBlockAndUpdate(pump, RailContent.PUMP.get().defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].cargoTank().getFluidInTank(0).getAmount() == 1000
                        && level.getBlockState(source).is(Blocks.CAULDRON), "holds " + car[0].cargoTank().getFluidInTank(0).getAmount()))
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()).consist().mass(0) == empty[0] + 1000, "no heavier"))
                .thenExecute(() -> level.setBlockAndUpdate(pump, RailContent.PUMP.get().defaultBlockState().setValue(PumpBlock.UNLOADS, true)))
                .thenWaitUntil(() -> helper.assertTrue(car[0].cargoTank().getFluidInTank(0).isEmpty()
                        && level.getBlockState(source).is(Blocks.WATER_CAULDRON), "not emptied"))
                .thenExecute(() -> {
                    level.removeBlock(pump, false);
                    level.removeBlock(source, false);
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1200)
    public static void hoppersLoadMissilesOntoATransporter(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 16);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        double[] empty = new double[1];
        BlockPos above = BlockPos.containing(from.add(0, 3, 30));
        BlockPos below = BlockPos.containing(from.add(0, -1, 32));
        BlockState ground = level.getBlockState(below);
        MissileItem cruise = missile("cruise");
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    car[0] = car(helper, "rail_transporter", from.add(0, 0.5, 30));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    empty[0] = rail.trains().of(car[0].getUUID()).consist().mass(0);
                    level.setBlockAndUpdate(above, Blocks.HOPPER.defaultBlockState());
                    HopperBlockEntity hopper = (HopperBlockEntity) level.getBlockEntity(above);
                    hopper.setItem(0, new ItemStack(missile("nuclear")));
                    hopper.setItem(1, new ItemStack(cruise));
                    hopper.setItem(2, new ItemStack(cruise));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].getItem(2).getItem() == missile("nuclear"), "nuclear not on the long cradle"))
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(car[0].countItem(cruise) == 0, "end cradles filled under a long round");
                    helper.assertTrue(rail.trains().of(car[0].getUUID()).consist().mass(0) == empty[0] + missile("nuclear").preset().massKg(), "no heavier");
                    car[0].setItem(2, ItemStack.EMPTY);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].getItem(0).getItem() == cruise && car[0].getItem(1).getItem() == cruise, "end cradles not loaded"))
                .thenExecute(() -> {
                    helper.assertFalse(car[0].canPlaceItem(2, new ItemStack(cruise)), "long cradle open over loaded ends");
                    car[0].setItem(0, ItemStack.EMPTY);
                    helper.assertFalse(car[0].canPlaceItem(0, new ItemStack(missile("stealth"))), "11 m round on an 8.5 m cradle");
                    level.removeBlock(above, false);
                    level.setBlockAndUpdate(below, Blocks.HOPPER.defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isEmpty()
                        && ((HopperBlockEntity) level.getBlockEntity(below)).countItem(cruise) == 1, "not unloaded"))
                .thenExecute(() -> {
                    level.setBlockAndUpdate(below, ground);
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    static MissileItem missile(String id) {
        return (MissileItem) BuiltInRegistries.ITEM.get(Ids.of("wflib", "missile_" + id));
    }

    /** Registered content: an owed impact finds its round by id. */
    private static long shell(ServerLevel level, Vec3 wagon) {
        return Rounds.launch(level, KineticPresets.get(CombinedAssault.modLocation("s8")), wagon.add(1.2, 60, 0), new Vec3(0, -4, 0), null, null);
    }

    /** Blast below wflib's preload size: only the railway keeps it waiting. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1200)
    public static void aShellHitsAWagonInUnloadedChunks(GameTestHelper helper) {
        strike(helper, 10, TrainGameTest::shell);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void aMissileHitsAWagonInUnloadedChunks(GameTestHelper helper) {
        strike(helper, 11, (level, wagon) -> {
            Vec3 at = wagon.add(0, 100, 500);
            MissileEntity missile = MissileEntity.builder(MissileContent.STEALTH_MISSILE.get(), level).target(wagon)
                    .detonation(Warheads.rl("standard")).highAltitude(wagon.y + 100).startInCruise().startArmed().attackAngle(80).turnRate(0.3).fuel(MissileEntity.FuelType.SOLID, 2000).build();
            missile.moveTo(at.x, at.y, at.z, 180, 0);
            missile.setDeltaMovement(0, 0, -2);
            level.addFreshEntity(missile);
            return null;
        });
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void anOrbitalRodHitsAWagonInUnloadedChunks(GameTestHelper helper) {
        strike(helper, 12, (level, wagon) -> {
            OrbitalNet.dropRod(level, new Satellite(1, SatSpec.of(SatPayloads.INERT),
                    OrbitElements.leo(level.getGameTime(), wagon.x, wagon.z, 0)), wagon.x, wagon.z);
            return null;
        });
    }

    /** {@code weapon}: key of its round, if it is one. */
    private static void strike(GameTestHelper helper, int lane, BiFunction<ServerLevel, Vec3, Long> weapon) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, lane);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 60));
        ForcedChunks.set(level, chunks, true);
        List<ChunkPos> launch = List.of(new ChunkPos(BlockPos.containing(from.add(0, 0, 530))));
        ForcedChunks.set(level, launch, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[2];
        List<String> seen = new ArrayList<>();
        Long[] round = new Long[1];
        boolean[] owed = new boolean[1];
        BlockPos at = BlockPos.containing(from.add(0, 0, 30));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenWaitUntil(ForcedChunks.ticking(level, launch))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    BlockPos.betweenClosed(at.offset(-6, -1, -10), at.offset(6, -1, 10)).forEach(p -> level.setBlock(p, Blocks.OBSIDIAN.defaultBlockState(), 2));
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 30));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> ForcedChunks.set(level, chunks, false))
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRemoved() && !level.isLoaded(at), "still loaded"))
                // Unloaded but not yet saved: wflib reads the column from disk as air.
                .thenWaitUntil(() -> helper.assertTrue(chunks.stream().allMatch(c -> level.getChunkSource().chunkMap.read(c).join().isPresent()), "not saved"))
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(rail.trains().of(car[0].getUUID()) != null, "off the railway");
                    round[0] = weapon.apply(level, from.add(0, 0, 30));
                })
                .thenWaitUntil(() -> {
                    boolean onTrack = rail.trains().of(car[0].getUUID()) != null;
                    String now = level.getEntity(car[0].getUUID()) instanceof RailCar back
                            ? "back, health " + back.getHealth() + ", on the track " + onTrack : "away, on the track " + onTrack;
                    if (seen.isEmpty() || !seen.getLast().endsWith(now)) {
                        seen.add(helper.getTick() + ": " + now);
                    }
                    if (!owed[0] && round[0] != null && now.startsWith("away") && Rounds.position(level, round[0]) == null) {
                        // Loaded slower than the round waits: its impact is owed to the chunk.
                        owed[0] = true;
                        ForcedChunks.set(level, chunks, true);
                    }
                    if (now.startsWith("away")) {
                        // Chunks finish loading in the idle time between ticks: tests have none, a round waits only so many ticks.
                        for (long until = System.nanoTime() + 20_000_000; System.nanoTime() < until; ) {
                            level.getChunkSource().pollTask();
                        }
                    }
                    helper.assertTrue(level.getEntity(car[0].getUUID()) instanceof RailCar back
                            && back.getHealth() < back.getMaxHealth() && !onTrack && !back.isRailed(), seen.toString());
                    car[1] = (RailCar) level.getEntity(car[0].getUUID());
                })
                .thenExecute(() -> {
                    car[1].discard();
                    BlockPos.betweenClosed(at.offset(-6, -1, -10), at.offset(6, -1, 10)).forEach(p -> level.removeBlock(p, false));
                    ForcedChunks.set(level, launch, false);
                    if (owed[0]) {
                        ForcedChunks.set(level, chunks, false);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[1].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void theDoorsOfATrainOpen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 47);
        List<ChunkPos> track = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 140));
        ForcedChunks.set(level, track, true);
        int[] edge = new int[1];
        RailCar[] cars = new RailCar[2];
        Villager[] driver = new Villager[1];
        BlockPos stop = BlockPos.containing(from.add(-2, 0, 125));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 140);
                    cars[0] = car(helper, "rail_locomotive", from.add(0, 0.5, 38.3));
                    cars[1] = car(helper, "rail_coach", from.add(0, 0.5, 20));
                    post(level, stop, RailContent.STOP.get(), "Platform");
                })
                .thenWaitUntil(() -> helper.assertTrue(cars[0].isRailed() && cars[1].isRailed(), "not on the track"))
                .thenExecute(() -> rail.trains().of(cars[1].getUUID()).consist().stopShifted(0.45))
                .thenWaitUntil(() -> helper.assertTrue(cars[0].coupled(false) && cars[1].coupled(true)
                        && rail.map().marks().stream().anyMatch(m -> m.post() == stop.asLong()), "not set up"))
                .thenExecute(() -> {
                    driver[0] = EntityType.VILLAGER.create(level);
                    driver[0].setNoAi(true);
                    driver[0].moveTo(cars[0].position().add(3, 0, 6));
                    level.addFreshEntity(driver[0]);
                    helper.assertTrue(!cars[0].mayBoard(driver[0], cars[0].seats.get(0)), "boards through a shut door");
                    for (String door : List.of("door_fl", "door_rr")) {
                        ((DoorUnit) cars[0].getPartUnit(door).orElseThrow()).setOn(true);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(cars[0].mayBoard(driver[0], cars[0].seats.get(0))
                        && cars[0].mayBoard(driver[0], cars[0].seats.get(2)), "the open doors let nobody in"))
                .thenExecute(() -> {
                    driver[0].discard();
                    helper.assertTrue(!cars[1].doorsOpen(), "the coach stands open");
                    cars[0].setEnergy(1000);
                    rail.dispatcher().schedule(cars[0].getUUID(), new Schedule(List.of(new Schedule.Stop("Platform", Schedule.Until.TIME, 12000))));
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(cars[1].railSpeed() == 0 || !cars[1].doorsOpen(), "drives with its doors open");
                    helper.assertTrue(rail.dispatcher().state(cars[0].getUUID()) == Dispatcher.State.WAITING, "not at the stop");
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(cars[1].doorsOpen(), "doors shut at the stop");
                    level.removeBlock(stop, false);
                    cars[0].discard();
                    cars[1].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(cars[0].getUUID()) == null && rail.trains().of(cars[1].getUUID()) == null
                        && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> ForcedChunks.set(level, track, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void passengersTravelThroughUnloadedChunks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 15);
        List<ChunkPos> track = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 160));
        ForcedChunks.set(level, track, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        Villager[] riders = new Villager[3];
        Vec3[] seat = new Vec3[riders.length];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 160);
                    car[0] = car(helper, "rail_coach", from.add(0, 0.5, 12));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    for (int i = 0; i < riders.length; i++) {
                        riders[i] = EntityType.VILLAGER.create(level);
                        riders[i].setPersistenceRequired();
                        riders[i].moveTo(car[0].position());
                        level.addFreshEntity(riders[i]);
                        helper.assertTrue(riders[i].startRiding(car[0], true), "refused rider " + i);
                    }
                    helper.assertTrue(car[0].changeSeat(riders[0], 13), "seat 13 taken");
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    for (int i = 0; i < riders.length; i++) {
                        seat[i] = riders[i].position().subtract(car[0].position());
                    }
                    rail.trains().of(car[0].getUUID()).consist().push(14);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].getZ() > from.z + 15, "at " + (car[0].getZ() - from.z));
                    ForcedChunks.set(level, track, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(car[0].getUUID()) == null && level.getEntity(riders[0].getUUID()) == null
                        && !level.isLoaded(BlockPos.containing(from.add(0, 0, 40))), "still loaded"))
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()).consist().speed(0) == 0, "still rolling"))
                .thenExecute(() -> ForcedChunks.set(level, track, true))
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(car[0].getUUID()) instanceof RailCar back && back.isRailed(), "car not back"))
                .thenIdle(20)
                .thenExecute(() -> {
                    RailCar back = (RailCar) level.getEntity(car[0].getUUID());
                    helper.assertTrue(back.getZ() > from.z + 20, "at " + (back.getZ() - from.z));
                    for (int i = 0; i < riders.length; i++) {
                        helper.assertTrue(level.getEntity(riders[i].getUUID()) instanceof Villager there && there.getVehicle() == back, "rider " + i + " not aboard");
                        double off = level.getEntity(riders[i].getUUID()).position().subtract(back.position()).distanceTo(seat[i]);
                        helper.assertTrue(off < 0.1, "rider " + i + " off its seat by " + off);
                    }
                    int count = level.getEntitiesOfClass(Villager.class, new AABB(from.add(-20, -30, -20), from.add(20, 30, 180))).size();
                    helper.assertTrue(count == riders.length, count + " villagers on the lane");
                    List.copyOf(back.getPassengers()).forEach(Entity::discard);
                    back.discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> ForcedChunks.set(level, track, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void aStrappedVehicleTravelsWithItsCar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 13);
        List<ChunkPos> track = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 160));
        ForcedChunks.set(level, track, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        AbstractVehicle[] load = new AbstractVehicle[1];
        double[] empty = new double[1];
        Vec3[] seat = new Vec3[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 160);
                    car[0] = car(helper, "rail_flatbed", from.add(0, 0.5, 12));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    empty[0] = rail.trains().of(car[0].getUUID()).consist().mass(0);
                    load[0] = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation("humvee")).orElseThrow()
                            .construct(level, car[0].position().add(0, 1.6, 0), 0, 0);
                    level.addFreshEntity(load[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(VehicleHarness.carrierOf(load[0]) == car[0], "not at rest on the car: " + load[0].position().subtract(car[0].position())))
                .thenExecute(() -> {
                    car[0].strap(true);
                    helper.assertTrue(VehicleHarness.isMounted(load[0]), "not strapped");
                    helper.assertTrue(!load[0].shouldBeSaved(), "saved twice");
                    seat[0] = load[0].position().subtract(car[0].position());
                    load[0].hurt(level.damageSources().generic(), 40);
                })
                .thenWaitUntil(() -> helper.assertTrue(load[0].getHealth() < load[0].getMaxHealth() && VehicleHarness.isMounted(load[0]), "unhurt or loose"))
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()).consist().mass(0) > empty[0] + 1000, "no heavier"))
                .thenExecute(() -> rail.trains().of(car[0].getUUID()).consist().push(14))
                .thenIdle(20)
                .thenExecute(() -> {
                    double off = load[0].position().subtract(car[0].position()).distanceTo(seat[0]);
                    helper.assertTrue(car[0].getZ() > from.z + 15 && off < 0.1, "at " + (car[0].getZ() - from.z) + ", off its place by " + off);
                    ForcedChunks.set(level, track, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(car[0].getUUID()) == null && level.getEntity(load[0].getUUID()) == null
                        && !level.isLoaded(BlockPos.containing(from.add(0, 0, 40))), "still loaded"))
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()).consist().speed(0) == 0, "still rolling"))
                .thenExecute(() -> ForcedChunks.set(level, track, true))
                .thenWaitUntil(() -> {
                    helper.assertTrue(level.getEntity(car[0].getUUID()) instanceof RailCar, "car not back");
                    helper.assertTrue(level.getEntity(load[0].getUUID()) instanceof AbstractVehicle back && VehicleHarness.isMounted(back), "load not back on it");
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    RailCar back = (RailCar) level.getEntity(car[0].getUUID());
                    AbstractVehicle there = (AbstractVehicle) level.getEntity(load[0].getUUID());
                    double off = there.position().subtract(back.position()).distanceTo(seat[0]);
                    helper.assertTrue(back.getZ() > from.z + 20 && off < 0.1, "at " + (back.getZ() - from.z) + ", off its place by " + off);
                    helper.assertTrue(there.getHealth() == load[0].getHealth(), "damage forgotten");
                    int count = level.getEntitiesOfClass(AbstractVehicle.class, new AABB(from.add(-20, -30, -20), from.add(20, 30, 180))).size();
                    helper.assertTrue(count == 2, count + " vehicles on the lane");
                    back.strap(false);
                    helper.assertTrue(!VehicleHarness.isMounted(there), "not released");
                    there.discard();
                    back.discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> ForcedChunks.set(level, track, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1200)
    public static void aStrappedVehicleDerailsWithItsCar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 14);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        AbstractVehicle[] load = new AbstractVehicle[1];
        Vec3[] seat = new Vec3[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 60);
                    car[0] = car(helper, "rail_flatbed", from.add(0, 0.5, 12));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    load[0] = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation("humvee")).orElseThrow()
                            .construct(level, car[0].position().add(0, 1.6, 0), 0, 0);
                    level.addFreshEntity(load[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(VehicleHarness.carrierOf(load[0]) == car[0], "not at rest on the car"))
                .thenExecute(() -> {
                    car[0].strap(true);
                    seat[0] = load[0].position().subtract(car[0].position());
                    level.removeBlock(BlockPos.containing(from.add(0, 0, 24)), false);
                    rail.trains().of(car[0].getUUID()).consist().push(8);
                })
                .thenWaitUntil(() -> helper.assertTrue(!car[0].isRailed() && car[0].getY() < from.y + 0.2, "still up: " + (car[0].getY() - from.y)))
                .thenIdle(60)
                .thenExecute(() -> {
                    double off = Math.abs(load[0].position().distanceTo(car[0].position()) - seat[0].length());
                    helper.assertTrue(VehicleHarness.isMounted(load[0]) && off < 0.2, "mounted " + VehicleHarness.isMounted(load[0]) + ", off its place by " + off);
                    helper.assertTrue(load[0].shouldBeSaved(), "off the track nobody saves it");
                    load[0].discard();
                    car[0].discard();
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    static void post(ServerLevel level, BlockPos pos, PostBlock block, String name) {
        ItemStack stack = new ItemStack(block);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        level.setBlock(pos, block.defaultBlockState(), 3);
        block.setPlacedBy(level, pos, block.defaultBlockState(), null, stack);
    }

    /** The player's own way: a structure file, {@code /wflib build}. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 6000)
    public static void aPylonCarBuildsABlueprint(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 23);
        List<ChunkPos> track = ForcedChunks.along(from.add(-3, 0, 0), from.add(18, 0, 40));
        ForcedChunks.set(level, track, true);
        BlockPos site = BlockPos.containing(from.add(12, 0, 20));
        Vec3i size = new Vec3i(5, 4, 5);
        Map<BlockPos, BlockState> house = new HashMap<>();
        RailCar[] car = new RailCar[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    lay(helper, from, 40);
                    car[0] = car(helper, "rail_pylon", from.add(0, 0.5, 20));
                    for (BlockPos pos : BlockPos.betweenClosed(site, site.offset(4, 3, 4))) {
                        BlockPos in = pos.subtract(site);
                        boolean edge = in.getX() == 0 || in.getX() == 4 || in.getZ() == 0 || in.getZ() == 4;
                        if (in.getY() == 0 || in.getY() == 3 || edge) {
                            level.setBlock(pos, (in.getY() == 0 || in.getY() == 3 ? Blocks.OAK_PLANKS : Blocks.COBBLESTONE).defaultBlockState(), 2);
                        }
                    }
                    BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
                    level.setBlock(site.offset(2, 1, 0), door, 2);
                    level.setBlock(site.offset(2, 2, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
                    level.setBlock(site.offset(3, 2, 3), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.WEST), 2);
                    for (BlockPos pos : BlockPos.betweenClosed(site, site.offset(4, 3, 4))) {
                        house.put(pos.immutable(), level.getBlockState(pos));
                    }
                    StructureTemplate template = new StructureTemplate();
                    template.fillFromWorld(level, site, size, false, null);
                    Path file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("wflib/blueprints/ca_pylon_house.nbt");
                    try {
                        Files.createDirectories(file.getParent());
                        NbtIo.writeCompressed(template.save(new CompoundTag()), file);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                    for (int y = 3; y >= 0; y--) {
                        for (BlockPos pos : BlockPos.betweenClosed(site.offset(0, y, 0), site.offset(4, y, 4))) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
                        }
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    car[0].setItem(0, new ItemStack(Items.OAK_PLANKS, 60));
                    car[0].setItem(1, new ItemStack(Items.COBBLESTONE, 40));
                    car[0].setItem(2, new ItemStack(Items.OAK_DOOR));
                    car[0].setItem(3, new ItemStack(Items.TORCH));
                    List<String> said = new ArrayList<>();
                    CommandSource ear = new CommandSource() {
                        @Override
                        public void sendSystemMessage(Component message) {
                            said.add(message.getString());
                        }

                        @Override
                        public boolean acceptsSuccess() {
                            return true;
                        }

                        @Override
                        public boolean acceptsFailure() {
                            return true;
                        }

                        @Override
                        public boolean shouldInformAdmins() {
                            return false;
                        }
                    };
                    level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSource(ear).withLevel(level).withPosition(from),
                            "wflib build ca_pylon_house %d %d %d".formatted(site.getX(), site.getY(), site.getZ()));
                    helper.assertTrue(said.stream().anyMatch(line -> line.startsWith("Queued")), "the command said " + said);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].dronesAboard() < 4, "no drone has left"))
                .thenWaitUntil(() -> house.forEach((pos, state) -> helper.assertTrue(level.getBlockState(pos).equals(state),
                        "at " + pos.subtract(site).toShortString() + " " + level.getBlockState(pos) + " not " + state)))
                .thenWaitUntil(() -> helper.assertTrue(car[0].dronesAboard() == 4, "aboard " + car[0].dronesAboard()))
                .thenExecute(() -> {
                    helper.assertTrue(car[0].countItem(Items.OAK_PLANKS) == 10, "planks left " + car[0].countItem(Items.OAK_PLANKS));
                    helper.assertTrue(car[0].countItem(Items.COBBLESTONE) == 10, "stone left " + car[0].countItem(Items.COBBLESTONE));
                    helper.assertTrue(car[0].countItem(Items.OAK_DOOR) + car[0].countItem(Items.TORCH) == 0, "built for free");
                    car[0].discard();
                    house.keySet().forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16));
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "still on the track"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(rail.map().nearest(from.x, from.y, from.z + 1, 1).edge()), "track still held");
                    ForcedChunks.set(level, track, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 9000)
    public static void dronesRaiseThePillarsOfABridge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 24);
        List<ChunkPos> track = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 110));
        ForcedChunks.set(level, track, true);
        List<AlignPoint> points = List.of(new AlignPoint(from.x, from.z + 48, 45, from.y), new AlignPoint(from.x, from.z + 75, 45, from.y),
                new AlignPoint(from.x, from.z + 105, 45, from.y));
        Alignment route = new Alignment(UUID.randomUUID(), "bridged", null, null, DesignClass.YARD, 0, points);
        RailCar[] car = new RailCar[2];
        boolean[] waited = new boolean[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    lay(helper, from, 48);
                    car[0] = car(helper, "rail_drill", from.add(0, 0.5, 30), 180);
                    car[1] = car(helper, "rail_pylon", from.add(0, 0.5, 11.7));
                    for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(from.add(-4, 0, 80)), BlockPos.containing(from.add(4, 9, 98)))) {
                        level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
                    }
                    Routes.put(level, route);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed() && car[1].isRailed(), "not on the track"))
                .thenExecute(() -> rail.trains().of(car[1].getUUID()).consist().stopShifted(0.45))
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == rail.trains().of(car[1].getUUID()), "not one train"))
                .thenExecute(() -> {
                    car[0].setEnergy(1000);
                    for (int i = 0; i < 20; i++) {
                        car[1].setItem(i, new ItemStack(Items.COBBLESTONE, 64));
                    }
                    car[0].setItem(0, new ItemStack(RailContent.TRACK_ITEM.get(), 64));
                    car[0].setItem(1, new ItemStack(Items.SEA_LANTERN, 8));
                    rail.builder().build(car[0].getUUID(), route.id(), null);
                })
                .thenWaitUntil(() -> {
                    TrackBuilder.State state = rail.builder().state(car[0].getUUID());
                    waited[0] |= state == TrackBuilder.State.PIERS;
                    helper.assertTrue(state == null, "state " + state + " at " + car[0].position().subtract(from) + " drones " + car[1].dronesAboard());
                })
                .thenWaitUntil(() -> helper.assertTrue(car[1].dronesAboard() == 4, "aboard " + car[1].dronesAboard()))
                .thenExecute(() -> {
                    helper.assertTrue(waited[0], "never waited for a pillar");
                    int crates = level.getEntitiesOfClass(CrateEntity.class, new AABB(BlockPos.containing(from)).inflate(20, 60, 130)).size();
                    helper.assertTrue(crates == 0 && car[1].countItem(Items.COBBLESTONE) > 1280, "crates left " + crates + ", stone " + car[1].countItem(Items.COBBLESTONE));
                    int pillars = 0;
                    int lamps = 0;
                    for (int z = 48; z < 105; z++) {
                        BlockPos foot = BlockPos.containing(from.add(-1.2, -HEIGHT, z));
                        boolean whole = true;
                        for (BlockPos pos = foot; pos.getY() < Math.floor(from.y) - 1; pos = pos.above()) {
                            whole &= level.getBlockState(pos).is(Blocks.COBBLESTONE);
                        }
                        pillars += whole ? 1 : 0;
                        lamps += level.getBlockState(BlockPos.containing(from.add(0, 7, z))).is(Blocks.SEA_LANTERN) ? 1 : 0;
                    }
                    helper.assertTrue(pillars >= 3 && pillars <= 7, "whole pillars " + pillars);
                    helper.assertTrue(lamps >= 1 && lamps <= 3 && car[0].countItem(Items.SEA_LANTERN) == 8 - lamps, "lamps " + lamps + ", left " + car[0].countItem(Items.SEA_LANTERN));
                    car[0].discard();
                    car[1].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null && rail.trains().of(car[1].getUUID()) == null, "still on the track"))
                .thenExecute(() -> {
                    Routes.remove(level, route.id());
                    for (int edge : List.copyOf(rail.map().connected(rail.map().nearest(from.x, from.y, from.z + 1, 1).edge()))) {
                        helper.assertTrue(rail.remove(edge), "track still held");
                    }
                    ForcedChunks.set(level, track, false);
                })
                .thenSucceed();
    }

    private static void floor(ServerLevel level, BlockPos a, BlockPos b, BlockState state) {
        BlockPos.betweenClosed(a, b).forEach(p -> level.setBlock(p, state, 2));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 900)
    public static void aDerailedWagonIsDraggedUntilItsCouplerBreaks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 25);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 200));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] cars = new RailCar[3];
        double[] fastest = new double[1];
        BlockPos low = BlockPos.containing(from.add(-7, -1, 0));
        BlockPos high = BlockPos.containing(from.add(7, -1, 199));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    floor(level, low, high, Blocks.STONE.defaultBlockState());
                    edge[0] = lay(helper, from, 200);
                    for (int i = 0; i < 3; i++) {
                        cars[i] = car(helper, "rail_wagon", from.add(0, 0.5, 10 + 14.1 * i));
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(Stream.of(cars).allMatch(RailCar::isRailed), "not on the track"))
                .thenExecute(() -> {
                    rail.trains().of(cars[1].getUUID()).consist().stopShifted(0.35);
                    rail.trains().of(cars[0].getUUID()).consist().stopShifted(0.6);
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(cars[0].getUUID()).cars().size() == 3, "not coupled"))
                .thenExecute(() -> {
                    Train train = rail.trains().of(cars[0].getUUID());
                    train.consist().push(cars[2].getUUID().equals(train.cars().getFirst().id()) ? 14 : -14);
                    rail.trains().derail(cars[0].getUUID());
                })
                .thenWaitUntil(() -> helper.assertTrue(!cars[0].isRailed(), "still on the track"))
                .thenWaitUntil(() -> {
                    fastest[0] = Math.max(fastest[0], cars[0].getDeltaMovement().length() * 20);
                    helper.assertTrue(cars[1].railSpeed() == 0 && cars[0].getDeltaMovement().length() < 0.01, "still moving: train "
                            + cars[1].railSpeed() + ", wreck " + cars[0].getDeltaMovement());
                })
                .thenExecute(() -> {
                    String where = "wreck " + cars[0].position().subtract(from) + ", next " + cars[1].position().subtract(from) + ", fastest " + fastest[0];
                    helper.assertTrue(cars[0].coupled(true) && cars[1].coupled(false) && cars[1].isRailed(), "came apart: " + where);
                    helper.assertTrue(cars[0].getZ() - from.z > 15 && cars[0].position().distanceTo(cars[1].position()) < 15.2, "left behind: " + where);
                    helper.assertTrue(fastest[0] < 16, "thrown forward: " + where);
                    Train train = rail.trains().of(cars[1].getUUID());
                    train.consist().push(cars[2].getUUID().equals(train.cars().getFirst().id()) ? 20 : -20);
                })
                .thenWaitUntil(() -> helper.assertTrue(!cars[0].coupled(true) && !cars[1].coupled(false), "the coupler holds"))
                .thenExecute(() -> {
                    for (RailCar car : cars) {
                        car.discard();
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(Stream.of(cars).allMatch(car -> rail.trains().of(car.getUUID()) == null)
                        && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> {
                    floor(level, low, high, Blocks.AIR.defaultBlockState());
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void aWagonTooFastForTheCurveOverturns(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 26);
        List<ChunkPos> chunks = new ArrayList<>();
        for (int x = -16; x <= 80; x += 16) {
            chunks.addAll(ForcedChunks.along(from.add(x, 0, 0), from.add(x, 0, 100)));
        }
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        double[] least = {1};
        BlockPos low = BlockPos.containing(from.add(-16, -1, 0));
        BlockPos high = BlockPos.containing(from.add(70, -1, 90));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    floor(level, low, high, Blocks.STONE.defaultBlockState());
                    var refusal = rail.lay(RailMap.toPoint(new Pose(from.x, from.y, from.z, Math.PI / 2, 0), from.x + 40, from.y, from.z + 40).orElseThrow());
                    helper.assertTrue(refusal == null, "not laid: " + refusal);
                    edge[0] = rail.map().nearest(from.x, from.y, from.z + 1, 1).edge();
                    car[0] = car(helper, "rail_wagon", from.add(0, 0.5, 8));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> rail.trains().of(car[0].getUUID()).consist().push(17))
                .thenWaitUntil(() -> helper.assertTrue(!car[0].isRailed(), "took the curve"))
                .thenWaitUntil(() -> {
                    least[0] = Math.min(least[0], car[0].rotYXZ().transform(new Vector3f(0, 1, 0)).y);
                    helper.assertTrue(car[0].getDeltaMovement().length() < 0.01, "still moving, " + car[0].getDeltaMovement());
                })
                .thenExecute(() -> {
                    Vector3f up = car[0].rotYXZ().transform(new Vector3f(0, 1, 0));
                    helper.assertTrue(up.y < 0.5 && up.x < 0, "not on its outer side: " + up + ", least " + least[0]);
                    TrackSample s = new TrackSample();
                    rail.map().path(edge[0]).sample(20, s);
                    Vec3 beside = new Vec3(s.x - 3, car[0].getY(), s.z);
                    car[0].setPos(beside);
                    ServerPlayer player = FakePlayerFactory.getMinecraft(level);
                    player.setGameMode(GameType.SURVIVAL);
                    player.getInventory().clearContent();
                    player.setPos(beside.add(-3, 0, 0));
                    ProbeActions.performEntity(player, car[0], Rerail.ACTION, 0);
                    helper.assertTrue(!ProbeJobs.busy(player), "started with no tool");
                    player.getInventory().setItem(20, new ItemStack(BallisticsContent.REPAIR_TOOL.get()));
                    ProbeActions.performEntity(player, car[0], Rerail.ACTION, 0);
                    helper.assertTrue(ProbeJobs.busy(player), "did not start with the tool");
                    for (int i = 0; i <= Rerail.TICKS; i++) {
                        ProbeJobs.tickAll();
                    }
                    helper.assertTrue(!ProbeJobs.busy(player), "never done");
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed() && rail.trains().of(car[0].getUUID()) != null, "not back on the track"))
                .thenIdle(5)
                .thenExecute(() -> {
                    Vector3f up = car[0].rotYXZ().transform(new Vector3f(0, 1, 0));
                    helper.assertTrue(car[0].isRailed() && up.y > 0.99 && car[0].railSpeed() == 0, "does not stand on the track: " + up);
                    FakePlayerFactory.getMinecraft(level).getInventory().clearContent();
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(!rail.map().net().isLive(edge[0]) || rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> {
                    floor(level, low, high, Blocks.AIR.defaultBlockState());
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    /** One tick of about 2 m/s^2 toward +Z, against the brakes of a train without a driver. */
    private static void pull(RailLevel rail, RailCar car) {
        Train train = rail.trains().of(car.getUUID());
        train.consist().nudge(0, (train.cars().getFirst().turned() ? -1 : 1) * 0.25);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1500)
    public static void anUnstrappedVehicleSlidesOffWhenItsCarStopsDead(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 27);
        List<ChunkPos> track = ForcedChunks.along(from.add(-3, 0, 0), from.add(3, 0, 240));
        ForcedChunks.set(level, track, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        AbstractVehicle[] load = new AbstractVehicle[1];
        Vec3[] seat = new Vec3[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, track))
                .thenExecute(() -> {
                    edge[0] = lay(helper, from, 240);
                    car[0] = car(helper, "rail_flatbed", from.add(0, 0.5, 12));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    load[0] = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation("humvee")).orElseThrow()
                            .construct(level, car[0].position().add(0, 1.6, 0), 0, 0);
                    level.addFreshEntity(load[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(VehicleHarness.carrierOf(load[0]) == car[0], "not at rest on the car"))
                .thenExecute(() -> seat[0] = load[0].position().subtract(car[0].position()))
                .thenWaitUntil(() -> {
                    pull(rail, car[0]);
                    helper.assertTrue(car[0].railSpeed() > 10, "slow: " + car[0].railSpeed());
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].railSpeed() == 0, "still rolling"))
                .thenIdle(3)
                .thenExecute(() -> {
                    double off = load[0].position().subtract(car[0].position()).distanceTo(seat[0]);
                    helper.assertTrue(off < 0.1, "full brakes moved it by " + off);
                })
                .thenWaitUntil(() -> {
                    pull(rail, car[0]);
                    helper.assertTrue(car[0].railSpeed() > 10, "slow: " + car[0].railSpeed());
                })
                .thenExecute(() -> rail.trains().of(car[0].getUUID()).consist().stopShifted(0))
                .thenWaitUntil(() -> helper.assertTrue(VehicleHarness.carrierOf(load[0]) == null
                        && load[0].getZ() - car[0].getZ() > 8 && load[0].getY() < car[0].getY() + 1, "still aboard, ahead by " + (load[0].getZ() - car[0].getZ())))
                .thenExecute(() -> {
                    load[0].discard();
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> ForcedChunks.set(level, track, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 1500)
    public static void anUnstrappedVehicleSlidesOutwardInACurve(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 28);
        List<ChunkPos> chunks = new ArrayList<>();
        for (int x = -16; x <= 80; x += 16) {
            chunks.addAll(ForcedChunks.along(from.add(x, 0, 0), from.add(x, 0, 100)));
        }
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        AbstractVehicle[] load = new AbstractVehicle[1];
        double[] across = new double[1];
        BlockPos low = BlockPos.containing(from.add(-16, -1, 0));
        BlockPos high = BlockPos.containing(from.add(70, -1, 90));
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    floor(level, low, high, Blocks.STONE.defaultBlockState());
                    var refusal = rail.lay(RailMap.toPoint(new Pose(from.x, from.y, from.z, Math.PI / 2, 0), from.x + 40, from.y, from.z + 40).orElseThrow());
                    helper.assertTrue(refusal == null, "not laid: " + refusal);
                    edge[0] = rail.map().nearest(from.x, from.y, from.z + 1, 1).edge();
                    car[0] = car(helper, "rail_flatbed", from.add(0, 0.5, 12));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    load[0] = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation("humvee")).orElseThrow()
                            .construct(level, car[0].position().add(0, 1.6, 0), 0, 0);
                    level.addFreshEntity(load[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(VehicleHarness.carrierOf(load[0]) == car[0], "not at rest on the car"))
                .thenExecute(() -> {
                    across[0] = load[0].deckLocal().x();
                    rail.trains().of(car[0].getUUID()).consist().push(13);
                })
                .thenWaitUntil(() -> {
                    if (Math.abs(car[0].railSpeed()) < 13) {
                        pull(rail, car[0]);
                    }
                    // The curve turns left, deck x points left.
                    double moved = load[0].deckLocal().x() - across[0];
                    helper.assertTrue(moved < -0.3, "moved " + moved + " at " + car[0].railSpeed() + ", railed " + car[0].isRailed());
                })
                .thenExecute(() -> {
                    helper.assertTrue(car[0].isRailed(), "the car left the track");
                    load[0].discard();
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null && rail.remove(edge[0]), "still on the track"))
                .thenExecute(() -> {
                    floor(level, low, high, Blocks.AIR.defaultBlockState());
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }
}

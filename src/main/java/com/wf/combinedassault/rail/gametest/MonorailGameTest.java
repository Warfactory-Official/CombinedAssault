package com.wf.combinedassault.rail.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.RailContent;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.geom.TrackSample;
import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.rail.train.Dispatcher;
import com.wf.combinedassault.rail.train.Schedule;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static com.wf.combinedassault.rail.gametest.TrainGameTest.car;

@PrefixGameTestTemplate(false)
public class MonorailGameTest {

    /** Of a girder: its middle on a block edge, its underside on a block. */
    private static Vec3 lane(GameTestHelper helper, int lane) {
        return TrainGameTest.lane(helper, lane).add(-0.5, TrackKind.UNDERSIDE, 0);
    }

    private static int lay(GameTestHelper helper, Pose from, Vec3 to) {
        RailLevel rail = RailLevel.get(helper.getLevel());
        TrackPath path = RailMap.toPoint(TrackKind.MONORAIL, from, to.x, to.y, to.z).orElseThrow();
        var refusal = rail.lay(TrackKind.MONORAIL, path);
        helper.assertTrue(refusal == null, "not laid: " + refusal);
        TrackSample s = new TrackSample();
        path.sample(path.length() / 2, s);
        return rail.map().nearest(TrackKind.MONORAIL, s.x, s.y, s.z, 1).edge();
    }

    private static Pose south(Vec3 at) {
        return new Pose(at.x, at.y, at.z, Math.PI / 2, 0);
    }

    /** Against its brake: nobody drives it. */
    private static void keep(RailLevel rail, RailCar car, double speed) {
        var consist = rail.trains().of(car.getUUID()).consist();
        consist.push(speed - consist.speed(0));
    }

    private static List<BlockPos> pillars(RailLevel rail, int edge) {
        return rail.map().marksOn(edge).stream().filter(m -> m.kind() == Mark.Kind.PILLAR).map(m -> BlockPos.of(m.post())).toList();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3000)
    public static void aTramRunsUnderItsGirderToAStop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 44);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-5, 0, 0), from.add(-5, 0, 120));
        chunks.addAll(ForcedChunks.along(from.add(5, 0, 0), from.add(5, 0, 120)));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        BlockPos stop = BlockPos.containing(from.add(-2, -10, 100));
        BlockPos substation = BlockPos.containing(from.add(-2, -10, 20));
        BlockPos girder = BlockPos.containing(from.add(0.5, 0, 50));
        List<BlockPos> stood = new ArrayList<>();
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, south(from), from.add(0, 0, 120));
                    for (BlockPos pos : List.of(girder, girder.above(), girder.west(), girder.west().above())) {
                        helper.assertTrue(level.getBlockState(pos).is(RailContent.GIRDER), "no girder at " + pos);
                    }
                    stood.addAll(pillars(rail, edge[0]));
                    helper.assertTrue(stood.size() == 5, "pillars: " + stood.size());
                    car[0] = car(helper, "rail_tram", from.add(0.3, -1, 20));
                    car[0].setEnergy(0);
                    TrainGameTest.post(level, stop, RailContent.STOP.get(), "Below the girder");
                    TrainGameTest.post(level, substation, RailContent.SUBSTATION.get(), "");
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed()
                        && rail.map().marks().stream().anyMatch(m -> m.post() == stop.asLong()), "not set up"))
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].position().distanceTo(from.add(0, 0, car[0].getZ() - from.z)) < 1e-3,
                            "hangs beside the girder: " + car[0].position().subtract(from));
                    stood.forEach(top -> helper.assertTrue(level.getBlockState(top).is(RailContent.PILLAR)
                            && level.getBlockState(top.below(10)).is(RailContent.PILLAR), "no pillar at " + top));
                    RailMap loaded = RailLevel.load(level, rail.save(new CompoundTag(), level.registryAccess())).map();
                    helper.assertTrue(loaded.kind(edge[0]) == TrackKind.MONORAIL && loaded.marksOn(edge[0]).size() == rail.map().marksOn(edge[0]).size(),
                            "the save lost the girder");
                    Villager rider = new Villager(EntityType.VILLAGER, level);
                    rider.setPos(car[0].position().add(0, -3, 0));
                    level.addFreshEntity(rider);
                    helper.assertTrue(rider.startRiding(car[0], true), "no seat");
                    rail.dispatcher().schedule(car[0].getUUID(),
                            new Schedule(List.of(new Schedule.Stop("Below the girder", Schedule.Until.TIME, 12000))));
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].railSpeed() == 0 && !car[0].doorsOpen(), "drove without power");
                    var cable = level.getCapability(Capabilities.EnergyStorage.BLOCK, substation, Direction.UP);
                    helper.assertTrue(cable.receiveEnergy(100_000, false) == 100_000, "substation refuses power");
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(car[0].railSpeed() == 0 || !car[0].doorsOpen(), "drives with its doors open");
                    helper.assertTrue(rail.dispatcher().state(car[0].getUUID()) == Dispatcher.State.WAITING
                            && car[0].getZ() - from.z > 80, "z " + (car[0].getZ() - from.z) + " energy " + car[0].rawEnergy());
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(car[0].doorsOpen(), "doors shut at the stop");
                    helper.assertTrue(car[0].getPassengers().size() == 1, "nobody aboard");
                    car[0].getPassengers().getFirst().discard();
                    level.removeBlock(stop, false);
                    level.removeBlock(substation, false);
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    RailLevel.TakenUp taken = rail.takeUp(TrackKind.MONORAIL, from.add(0, -8, 50), 3);
                    helper.assertTrue(taken.items().containsKey(RailContent.MONORAIL_ITEM.get()), "not taken down: " + taken.message().getString());
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(!level.getBlockState(girder).is(RailContent.GIRDER), "girder left");
                    stood.forEach(top -> helper.assertTrue(!level.getBlockState(top).is(RailContent.PILLAR)
                            && !level.getBlockState(top.below(10)).is(RailContent.PILLAR), "pillar left at " + top));
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 900)
    public static void aTramSwingsOutInACurveAndStopsAtTheEnd(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 45);
        Vec3 bend = from.add(0, 0, 40);
        Vec3 end = bend.add(-40, 0, 60);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(3, 0, 0), bend.add(3, 0, 60));
        for (int x = 0; x <= 64; x += 16) {
            chunks.addAll(ForcedChunks.along(from.add(-x, 0, 0), bend.add(-x, 0, 80)));
        }
        ForcedChunks.set(level, chunks, true);
        int[] edges = new int[2];
        RailCar[] car = new RailCar[1];
        double[] most = new double[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edges[0] = lay(helper, south(from), bend);
                    edges[1] = lay(helper, rail.map().snap(TrackKind.MONORAIL, bend.x, bend.y, bend.z, Math.PI / 2, 1), end);
                    car[0] = car(helper, "rail_tram", from.add(0, 0, 10));
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the girder"))
                .thenWaitUntil(() -> {
                    helper.assertTrue(car[0].isRailed(), "fell off in the curve");
                    keep(rail, car[0], 12);
                    // Right turn: outward is to the car's left.
                    Vec3 hangs = TowLinks.worldPoint(car[0], new Vec3(0, -3.45, 0)).subtract(TowLinks.worldPoint(car[0], new Vec3(0, -0.45, 0)));
                    double yaw = Math.toRadians(car[0].getYRot());
                    double left = hangs.x * Math.cos(yaw) + hangs.z * Math.sin(yaw);
                    most[0] = Math.abs(left) > Math.abs(most[0]) ? left : most[0];
                    helper.assertTrue(most[0] > 0.2, "swung " + most[0]);
                })
                .thenWaitUntil(() -> {
                    keep(rail, car[0], car[0].position().distanceTo(end) > 25 ? 12 : 2.5);
                    helper.assertTrue(car[0].position().distanceTo(end) < 6.75, "on the way: " + car[0].position().subtract(end));
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    double gap = car[0].position().distanceTo(end) - 13.4 / 2;
                    helper.assertTrue(car[0].isRailed() && car[0].railSpeed() == 0 && Math.abs(gap) < 0.1, "stands " + gap + " from the end");
                    helper.assertTrue(car[0].getHealth() == car[0].getMaxHealth(), "a gentle bump did harm");
                    car[0].discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    rail.takeUp(TrackKind.MONORAIL, bend.add(0, 0, -20), 1);
                    TrackSample s = new TrackSample();
                    rail.map().path(edges[1]).sample(0.5, s);
                    helper.assertTrue(level.getBlockState(BlockPos.containing(s.x, s.y, s.z)).is(RailContent.GIRDER), "took the next girder's blocks");
                    rail.takeUp(TrackKind.MONORAIL, end, 2);
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 500)
    public static void aBlockShotOutCutsTheGirderThrough(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = lane(helper, 46);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-5, 0, 0), from.add(-5, 0, 60));
        chunks.addAll(ForcedChunks.along(from.add(5, 0, 0), from.add(5, 0, 60)));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        BlockPos hit = BlockPos.containing(from.add(0.5, 0, 30));
        List<BlockPos> through = List.of(hit, hit.above(), hit.west(), hit.west().above());
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = lay(helper, south(from), from.add(0, 0, 60));
                    level.removeBlock(hit, false);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(rail.map().net().broken(edge[0], 30), "still whole");
                    through.forEach(pos -> helper.assertTrue(level.getBlockState(pos).isAir(), "an unseen block is left at " + pos));
                    helper.assertTrue(level.getBlockState(hit.south(4)).is(RailContent.GIRDER), "more than the hole is gone");
                    helper.assertTrue(rail.repair(TrackKind.MONORAIL, from.x, from.y, from.z + 30, 2), "not repaired");
                    through.forEach(pos -> helper.assertTrue(level.getBlockState(pos).is(RailContent.GIRDER), "not closed at " + pos));
                    helper.assertTrue(!rail.map().net().broken(edge[0], 30), "still broken");
                    BlockPos top = pillars(rail, edge[0]).getFirst();
                    level.removeBlock(top.below(5), false);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(pillars(rail, edge[0]).size() == 1, "a cut pillar still stands");
                    rail.takeUp(TrackKind.MONORAIL, from.add(0, 0, 30), 2);
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }
}

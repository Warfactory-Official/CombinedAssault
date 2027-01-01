package com.wf.combinedassault.rail.car;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.TrackItem;
import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.gametest.TrainGameTest;
import com.wf.combinedassault.rail.geom.TrackPath;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.TrackKind;
import com.wf.combinedassault.rail.train.Trains;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@PrefixGameTestTemplate(false)
public class ManyTracksGameTest {

    private static final double D = CarSpec.SPACING;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 900)
    public static void aCarOnThreeTracksStopsWhereOneEnds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = TrainGameTest.lane(helper, 51);
        List<ChunkPos> chunks = ForcedChunks.along(from.add(-2 * D - 4, 0, 0), from.add(4, 0, 110));
        ForcedChunks.set(level, chunks, true);
        RailCar[] car = new RailCar[1];
        int[] edges = new int[4];
        // South: right is -x.
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    List<TrackPath> paths = TrackItem.plan(TrackKind.RAILS, rail.map(), new Pose(from.x, from.y, from.z, Math.PI / 2, 0), from.add(0, 0, 60), 3);
                    helper.assertTrue(paths.size() == 3, "planned " + paths.size());
                    helper.assertTrue(rail.lay(TrackKind.RAILS, paths) == null, "not laid");
                    for (int i = 0; i < 3; i++) {
                        RailMap.Hit hit = rail.map().nearest(from.x - i * D, from.y, from.z + 30, 0.01);
                        helper.assertTrue(hit != null, "no track " + i);
                        edges[i] = hit.edge();
                    }
                    edges[3] = TrainGameTest.lay(helper, from.add(0, 0, 60), 40);
                    car[0] = TrainGameTest.car(helper, "rail_flatbed", from.add(0, 0.5, 50));
                    CarSpec s = car[0].spec;
                    car[0].spec = new CarSpec(s.length(), s.emptyMass(), s.comHeight(), s.gauge() + 2 * D, s.maxBrakeForce(), 0, 0, s.maxSpeed(), 0, s.bogies(), 3);
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0] != null && car[0].isRailed(), "not on the track"))
                .thenIdle(5)
                .thenExecute(() -> {
                    Vec3 off = car[0].position().subtract(from);
                    helper.assertTrue(Math.abs(off.x + D) < 0.01 && Math.abs(off.z - 50) < 0.6, "stands at " + off);
                    for (int i = 0; i < 3; i++) {
                        helper.assertTrue(!rail.remove(edges[i]), "track " + i + " taken up under it");
                    }
                    Trains saved = RailLevel.load(level, rail.save(new CompoundTag(), level.registryAccess())).trains();
                    helper.assertTrue(saved.of(car[0].getUUID()).cars().equals(rail.trains().of(car[0].getUUID()).cars()), "the save lost its tracks");
                    for (int i = 0; i < 3; i++) {
                        helper.assertTrue(saved.holds(edges[i]), "loaded off track " + i);
                    }
                })
                .thenExecuteFor(300, () -> {
                    var consist = rail.trains().of(car[0].getUUID()).consist();
                    int way = rail.trains().of(car[0].getUUID()).cars().getFirst().turned() ? -1 : 1;
                    if (consist.speed(0) * way < 0.3) {
                        consist.push(0.4 * way);
                    }
                })
                .thenExecute(() -> {
                    Vec3 off = car[0].position().subtract(from);
                    helper.assertTrue(car[0].isRailed() && Math.abs(off.x + D) < 0.01 && Math.abs(off.z - (60 - car[0].spec.bogies())) < 0.3, "ended at " + off);
                    car[0].discard();
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    for (int edge : edges) {
                        helper.assertTrue(rail.remove(edge), "still held");
                    }
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }
}

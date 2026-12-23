package com.wf.combinedassault.rail.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.RailContent;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.TrackItem;
import com.wf.combinedassault.rail.map.Pose;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.wflib.rail.api.RailTags;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@PrefixGameTestTemplate(false)
public class TrackGameTest {

    /** Clear of the arena's barriers. */
    private static final int HEIGHT = 12;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void trackIsLaidBrokenSavedAndRepaired(GameTestHelper helper) {
        RailLevel rail = RailLevel.get(helper.getLevel());
        Vec3 from = helper.absoluteVec(new Vec3(2.5, HEIGHT, 1.5));
        Vec3 to = helper.absoluteVec(new Vec3(2.5, HEIGHT, 7.5));
        double heading = Math.atan2(to.z - from.z, to.x - from.x);
        BlockPos middle = BlockPos.containing(from.add(to).scale(0.5));

        BlockPos block = middle;
        helper.getLevel().setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
        TrackItem.Click start = TrackItem.click(rail, null, from, heading);
        helper.assertTrue(start.next() != null, "first click must set a start");
        Pose blocked = TrackItem.click(rail, start.next(), to, heading).next();
        helper.assertTrue(blocked.equals(start.next()) && rail.map().nearest(middle.getX() + 0.5, from.y, middle.getZ() + 0.5, 1) == null,
                "a stone in the way must refuse the piece");
        helper.getLevel().setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());
        TrackItem.Click laid = TrackItem.click(rail, start.next(), to, heading);
        helper.assertTrue(!laid.next().equals(start.next()), "clear ground must take the piece: " + laid.message() + " " + start.next());

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getBlockState(middle).is(RailContent.TRACK), "no bed under the track"))
                .thenExecute(() -> helper.assertTrue(helper.getLevel().getBlockState(middle).is(RailTags.RAILWAY),
                        "tunnelling machines would dig through the track"))
                .thenExecute(() -> helper.getLevel().removeBlock(middle, false))
                .thenWaitUntil(() -> helper.assertTrue(broken(rail.map(), middle), "lost bed must break the track"))
                .thenExecute(() -> {
                    RailMap.Hit hit = hit(rail.map(), middle);
                    RailMap loaded = RailLevel.load(helper.getLevel(), rail.save(new CompoundTag(), helper.getLevel().registryAccess())).map();
                    RailMap.Hit again = hit(loaded, middle);
                    helper.assertTrue(again.equals(hit) && loaded.net().broken(again.edge(), again.chainage()), "save lost the damage");
                    TrackItem.Click repaired = TrackItem.click(rail, null, Vec3.atBottomCenterOf(middle), heading);
                    helper.assertTrue(repaired.next() == null && !rail.map().net().broken(hit.edge(), hit.chainage()), "not repaired");
                })
                .thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getBlockState(middle).is(RailContent.TRACK), "repair must restore the bed"))
                .thenExecute(() -> rail.remove(hit(rail.map(), middle).edge()))
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 400)
    public static void anExplosionBreaksOnlyTheTrackItReaches(GameTestHelper helper) {
        RailLevel rail = RailLevel.get(helper.getLevel());
        Vec3 from = helper.absoluteVec(new Vec3(2.5, HEIGHT, 1.5));
        Vec3 to = helper.absoluteVec(new Vec3(2.5, HEIGHT, 31.5));
        double heading = Math.atan2(to.z - from.z, to.x - from.x);
        BlockPos near = BlockPos.containing(from.lerp(to, 0.1));
        BlockPos far = BlockPos.containing(from.lerp(to, 0.9));
        List<ChunkPos> chunks = ForcedChunks.along(near.getCenter(), near.getCenter());
        ForcedChunks.set(helper.getLevel(), chunks, true);
        TrackItem.Click laid = TrackItem.click(rail, TrackItem.click(rail, null, from, heading).next(), to, heading);
        helper.assertTrue(hit(rail.map(), near) != null, "not laid: " + laid.message());
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(helper.getLevel(), chunks))
                .thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getBlockState(near).is(RailContent.TRACK), "no bed under the track"))
                .thenExecute(() -> {
                    PrimedTnt tnt = new PrimedTnt(helper.getLevel(), near.getX() + 0.5, near.getY() + 0.5, near.getZ() + 0.5, null);
                    tnt.setFuse(2);
                    helper.getLevel().addFreshEntity(tnt);
                })
                .thenWaitUntil(() -> helper.assertTrue(broken(rail.map(), near), "the blast left the track whole"))
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(!broken(rail.map(), far), "broken out of the blast's reach");
                    rail.remove(hit(rail.map(), near).edge());
                    ForcedChunks.set(helper.getLevel(), chunks, false);
                })
                .thenSucceed();
    }

    private static boolean broken(RailMap map, BlockPos at) {
        RailMap.Hit hit = hit(map, at);
        return map.net().broken(hit.edge(), hit.chainage());
    }

    private static RailMap.Hit hit(RailMap map, BlockPos at) {
        return map.nearest(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1);
    }
}

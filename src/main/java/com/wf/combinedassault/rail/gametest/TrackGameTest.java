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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import com.wf.combinedassault.rail.Price;
import com.wf.combinedassault.rail.WireItem;
import com.wf.combinedassault.rail.map.Supply;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import java.util.List;
import java.util.Map;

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
        TrackItem.Click start = TrackItem.click(rail, null, from, heading, 99);
        helper.assertTrue(start.next() != null, "first click must set a start");
        Pose blocked = TrackItem.click(rail, start.next(), to, heading, 99).next();
        helper.assertTrue(blocked.equals(start.next()) && rail.map().nearest(middle.getX() + 0.5, from.y, middle.getZ() + 0.5, 1) == null,
                "a stone in the way must refuse the piece");
        helper.getLevel().setBlockAndUpdate(block.below(), Blocks.DIRT.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(block, Blocks.POPPY.defaultBlockState());
        TrackItem.Click laid = TrackItem.click(rail, start.next(), to, heading, 99);
        helper.assertTrue(!laid.next().equals(start.next()), "a flower must not stop the piece: " + laid.message() + " " + start.next());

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
                    TrackItem.Click repaired = TrackItem.click(rail, null, Vec3.atBottomCenterOf(middle), heading, 99);
                    helper.assertTrue(repaired.next() == null && !rail.map().net().broken(hit.edge(), hit.chainage()), "not repaired");
                })
                .thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getBlockState(middle).is(RailContent.TRACK), "repair must restore the bed"))
                .thenExecute(() -> {
                    rail.remove(hit(rail.map(), middle).edge());
                    helper.getLevel().removeBlock(middle.below(), false);
                    helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(middle).inflate(16),
                            item -> item.getItem().is(Items.POPPY)).forEach(ItemEntity::discard);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void takingUpAPieceLeavesTheNextOneWhole(GameTestHelper helper) {
        RailLevel rail = RailLevel.get(helper.getLevel());
        Vec3 from = helper.absoluteVec(new Vec3(2.5, HEIGHT, 1.5));
        Vec3 joint = helper.absoluteVec(new Vec3(2.5, HEIGHT, 7.5));
        Vec3 to = helper.absoluteVec(new Vec3(2.5, HEIGHT, 13.5));
        double heading = Math.atan2(to.z - from.z, to.x - from.x);
        Pose next = TrackItem.click(rail, TrackItem.click(rail, null, from, heading, 99).next(), joint, heading, 99).next();
        helper.assertTrue(TrackItem.click(rail, next, to, heading, 99).cost() == 3, "second piece not laid");
        BlockPos first = BlockPos.containing(from.lerp(joint, 0.4));
        BlockPos second = BlockPos.containing(joint.lerp(to, 0.4));
        helper.assertTrue(RailContent.THIRD_RAIL.get().click(rail, from, false, 9).cost() == 3, "third rail not laid");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getBlockState(first).is(RailContent.TRACK), "no bed under the track"))
                .thenExecute(() -> {
                    Map<Item, Integer> items = rail.takeUp(Vec3.atBottomCenterOf(first), 1.5).items();
                    helper.assertTrue(items.equals(Map.of(RailContent.TRACK_ITEM.get(), 3, RailContent.THIRD_RAIL.get(), 3)), "handed back " + items);
                })
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(helper.getLevel().getBlockState(first).isAir(), "bed left behind");
                    helper.assertTrue(hit(rail.map(), second) != null && !broken(rail.map(), second) && !broken(rail.map(), BlockPos.containing(joint)),
                            "the next piece was damaged");
                    rail.takeUp(Vec3.atBottomCenterOf(second), 1.5);
                    helper.assertTrue(hit(rail.map(), second) == null, "second piece still there");
                })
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
        TrackItem.Click laid = TrackItem.click(rail, TrackItem.click(rail, null, from, heading, 99).next(), to, heading, 99);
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

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void trackAndWireArePaidByLength(GameTestHelper helper) {
        RailLevel rail = RailLevel.get(helper.getLevel());
        Vec3 from = helper.absoluteVec(new Vec3(2.5, HEIGHT, 1.5));
        Vec3 to = helper.absoluteVec(new Vec3(2.5, HEIGHT, 7.5));
        double heading = Math.atan2(to.z - from.z, to.x - from.x);
        Pose start = TrackItem.click(rail, null, from, heading, 0).next();
        TrackItem.Click poor = TrackItem.click(rail, start, to, heading, 2);
        helper.assertTrue(poor.cost() == 0 && poor.next().equals(start) && rail.map().nearest(from.x, from.y, from.z + 3, 1) == null, "laid 6 m for 2 items");
        TrackItem.Click paid = TrackItem.click(rail, start, to, heading, 3);
        helper.assertTrue(paid.cost() == 3, "6 m cost " + paid.cost() + ": " + paid.message());

        WireItem wire = RailContent.THIRD_RAIL.get();
        helper.assertTrue(wire.click(rail, from, false, 2).cost() == 0 && !rail.map().supplied(hit(rail.map(), BlockPos.containing(from)).edge(), Supply.THIRD_RAIL), "strung without the items");
        helper.assertTrue(wire.click(rail, from, true, 3).cost() == 3, "third rail not paid for");
        helper.assertTrue(wire.click(rail, from, true, 0).cost() == -3, "third rail not handed back");
        rail.remove(hit(rail.map(), BlockPos.containing(from)).edge());

        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack hand = new ItemStack(RailContent.TRACK_ITEM.get(), 4);
        player.getInventory().setItem(0, hand);
        player.getInventory().setItem(5, new ItemStack(RailContent.TRACK_ITEM.get(), 2));
        Price.take(player, hand, 3);
        helper.assertTrue(player.getInventory().getItem(5).isEmpty() && hand.getCount() == 3 && Price.held(player, hand.getItem()) == 3, "paid wrongly, hand " + hand);
        Player creative = helper.makeMockPlayer(GameType.CREATIVE);
        creative.getAbilities().instabuild = true;
        creative.getInventory().setItem(0, hand);
        Price.take(creative, hand, 3);
        helper.assertTrue(hand.getCount() == 3, "creative paid");
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty")
    public static void everyRailItemCanBeCrafted(GameTestHelper helper) {
        for (String id : List.of("track", "rail_signal", "rail_chain_signal", "rail_stop", "rail_pump", "rail_charger", "rail_substation", "overhead_wire", "third_rail", "buffer_stop")) {
            var recipe = helper.getLevel().getRecipeManager().byKey(CombinedAssault.modLocation(id));
            helper.assertTrue(recipe.isPresent(), "no recipe for " + id);
            ItemStack made = recipe.get().value().getResultItem(helper.getLevel().registryAccess());
            helper.assertTrue(BuiltInRegistries.ITEM.getKey(made.getItem()).equals(CombinedAssault.modLocation(id)), id + " makes " + made);
        }
        helper.succeed();
    }

    private static boolean broken(RailMap map, BlockPos at) {
        RailMap.Hit hit = hit(map, at);
        return map.net().broken(hit.edge(), hit.chainage());
    }

    private static RailMap.Hit hit(RailMap map, BlockPos at) {
        return map.nearest(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1);
    }
}

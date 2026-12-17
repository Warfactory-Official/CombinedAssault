package com.wf.combinedassault.tow.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.tow.HitchInfo;
import com.wf.combinedassault.tow.TowInfo;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowMode;
import com.wf.combinedassault.tow.TowRope;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Hand-pulled cable tow, driven through the probe action's server path. */
@PrefixGameTestTemplate(false)
public class TowRopeGameTest {

    private static final ResourceLocation TRUCK = CombinedAssault.modLocation("humvee");

    private static int ropeIndex(AbstractVehicle vehicle) {
        for (int i = 0; i < vehicle.towing.hitches.size(); i++) {
            if (vehicle.towing.hitches.get(i).id.equals(TowInfo.ROPE_ID)) {
                return i;
            }
        }
        return -1;
    }

    private static void stand(FakePlayer player, Vec3 at) {
        player.setPos(at.x, at.y - player.getEyeHeight(), at.z);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void aRopeIsPulledAttachedDetachedAndDropped(GameTestHelper helper) {
        AbstractVehicle tractor = TestLanes.spawn(helper, TRUCK, helper.absoluteVec(new Vec3(1.5, 2, 8)));
        AbstractVehicle towed = TestLanes.spawn(helper, TRUCK, helper.absoluteVec(new Vec3(1.5, 2, 2)));
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "tow_rope"));
        try {
            helper.assertTrue(helper.getLevel().addFreshEntity(player), "fake player could not be added");
            int index = ropeIndex(tractor);
            helper.assertTrue(index >= 0 && TowRope.eye(towed), "a ground vehicle must have a rear rope hitch and a front eye");
            HitchInfo hitch = tractor.towing.hitches.get(index);
            Vec3 rear = TowLinks.hitchPoint(tractor, hitch);
            Vec3 front = TowLinks.couplingPoint(towed);

            stand(player, rear.add(0, 0, -30));
            helper.assertTrue(!TowRope.perform(player, tractor, TowRope.arg(TowRope.PULL, index)), "pull from 30 blocks must be refused");
            stand(player, rear);
            helper.assertTrue(TowRope.perform(player, tractor, TowRope.arg(TowRope.PULL, index)) && TowRope.held(player) == tractor,
                    "pull must put the rope in hand");
            helper.assertTrue(!TowRope.perform(player, tractor, TowRope.arg(TowRope.PULL, index)), "a second pull must be refused");

            stand(player, front);
            helper.assertTrue(!TowRope.perform(player, tractor, TowRope.arg(TowRope.ATTACH, 0)), "a rope cannot attach to its own vehicle");
            helper.assertTrue(TowRope.perform(player, towed, TowRope.arg(TowRope.ATTACH, 0)), "attach to the front eye refused");
            helper.assertTrue(TowRope.cableLink(towed) != null && TowLinks.tractorOf(towed) == tractor && TowRope.held(player) == null,
                    "attach must couple a cable and empty the hand");
            helper.assertTrue(TowLinks.couple(tractor, towed, hitch, TowMode.CABLE) == false, "hitch must be occupied now");

            helper.assertTrue(TowRope.perform(player, towed, TowRope.arg(TowRope.DETACH, 0)), "detach refused");
            helper.assertTrue(TowRope.cableLink(towed) == null && TowRope.held(player) == tractor, "detach must hand the rope back");

            helper.assertTrue(TowRope.perform(player, tractor, TowRope.arg(TowRope.DROP, index)) && TowRope.held(player) == null,
                    "drop must clear the rope");
            helper.succeed();
        } finally {
            tractor.discard();
            towed.discard();
            player.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void aLooseRopeBreaksWhenTheHolderWalksOff(GameTestHelper helper) {
        AbstractVehicle tractor = TestLanes.spawn(helper, TRUCK, helper.absoluteVec(new Vec3(1.5, 2, 4)));
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "tow_rope_far"));
        try {
            helper.assertTrue(helper.getLevel().addFreshEntity(player), "fake player could not be added");
            int index = ropeIndex(tractor);
            stand(player, TowLinks.hitchPoint(tractor, tractor.towing.hitches.get(index)));
            helper.assertTrue(TowRope.pull(tractor, index, player), "pull refused");
            stand(player, player.position().add(0, player.getEyeHeight(), -40));
            TowRope.tick(tractor);
            helper.assertTrue(!TowRope.loose(tractor), "a rope must part past its length");
            helper.succeed();
        } finally {
            tractor.discard();
            player.discard();
        }
    }
}

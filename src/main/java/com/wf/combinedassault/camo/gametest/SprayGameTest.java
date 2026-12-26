package com.wf.combinedassault.camo.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.camo.CamoContent;
import com.wf.combinedassault.camo.Finishes;
import com.wf.combinedassault.camo.SprayActions;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeJobs;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@PrefixGameTestTemplate(false)
public class SprayGameTest {

    private static final ResourceLocation TRUCK = CombinedAssault.modLocation("humvee");

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void aSurvivalSprayTakesTimeCreativeIsAtOnce(GameTestHelper helper) {
        AbstractVehicle truck = TestLanes.spawn(helper, TRUCK, helper.absoluteVec(new Vec3(2.5, 2, 1.5)));
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "sprayer"));
        helper.getLevel().addFreshEntity(player);
        // Beside or above: arena barrier between => no probe sight.
        player.setPos(truck.position());
        ResourceLocation first = Finishes.of(TRUCK).get(1), second = Finishes.of(TRUCK).get(2);
        try {
            ProbeActions.performEntity(player, truck, SprayActions.SPRAY, 1);
            helper.assertTrue(!ProbeJobs.busy(player), "started without a can");
            player.getInventory().setItem(20, new ItemStack(CamoContent.SPRAY_CAN.get()));
            ProbeActions.performEntity(player, truck, SprayActions.SPRAY, 1);
            helper.assertTrue(ProbeJobs.busy(player) && truck.getDisplayId().equals(TRUCK), "survival click must only start the spray");
            for (int i = 0; i < 99; i++) {
                ProbeJobs.tickAll();
            }
            helper.assertTrue(truck.getDisplayId().equals(TRUCK), "painted before the end");
            ProbeJobs.tickAll();
            helper.assertTrue(!ProbeJobs.busy(player) && truck.getDisplayId().equals(first), "finish after the spray: " + truck.getDisplayId());

            player.getAbilities().instabuild = true;
            ProbeActions.performEntity(player, truck, SprayActions.SPRAY, 2);
            helper.assertTrue(!ProbeJobs.busy(player) && truck.getDisplayId().equals(second), "creative spray must be instant");
            helper.succeed();
        } finally {
            truck.discard();
            player.discard();
        }
    }
}

package com.wf.combinedassault.uav.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.indirect.CallForFire;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.uav.UavTablet;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.cam.api.CameraNet;
import com.wf.wflib.cam.api.FeedTarget;
import com.wf.wflib.drone.api.DroneStatus;
import com.wf.wflib.drone.api.PdaDrones;
import com.wf.wflib.drone.api.RemoteBody;
import com.wf.wflib.pda.api.PdaContent;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/** wflib PDA as UAV controller: links + feed rights; call for fire refused without uplink. */
@PrefixGameTestTemplate(false)
public class PdaUavGameTest {
    private static final String TEMPLATE = "empty";
    private static final ResourceLocation DRONE = CombinedAssault.modLocation("mavic");

    /** Vehicle data (incl. {@code uav}) applies after spawn => checked a few ticks later. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void pdaLinksAUavAndEntitlesItsFeed(GameTestHelper helper) {
        AbstractVehicle drone = spawnDrone(helper);
        if (drone == null) {
            return;
        }
        FakePlayer operator = operator(helper, "uav_linker");
        helper.runAfterDelay(5, () -> {
            ItemStack pda = operator.getMainHandItem();
            InteractionResult result = UavTablet.interact(pda, operator, drone);
            if (!result.consumesAction()) {
                helper.fail("PDA on an owned-by-nobody UAV must link it: " + result + " uav=" + drone.isRemote()
                        + " mayCommand=" + drone.mayCommand(operator));
                return;
            }
            if (!UavTablet.channels(pda).has(FeedTarget.ofDrone(drone.getUUID()))) {
                helper.fail("the UAV is not in the PDA's UAV links: " + UavTablet.channels(pda).targets());
                return;
            }
            DroneStatus.Entry entry = PdaDrones.status(operator).drones().get(0);
            if (!entry.refusal().isEmpty() || entry.feedId() != drone.getId() || entry.cells().isEmpty()) {
                helper.fail("Drones app entry for a free UAV: " + entry);
                return;
            }
            CameraNet.subscribe(operator, drone.getId());
            if (!CameraNet.subscribers(helper.getLevel(), drone.getId()).contains(operator)) {
                helper.fail("a linked UAV's feed must be watchable from the held PDA");
                return;
            }
            CameraNet.unsubscribe(operator);
            drone.discard();
            operator.discard();
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void unlinkedPdaGetsNoUavFeed(GameTestHelper helper) {
        AbstractVehicle drone = spawnDrone(helper);
        if (drone == null) {
            return;
        }
        FakePlayer stranger = operator(helper, "uav_stranger");
        CameraNet.subscribe(stranger, drone.getId());
        if (CameraNet.subscribers(helper.getLevel(), drone.getId()).contains(stranger)) {
            helper.fail("a PDA without the link was given the UAV's feed");
            return;
        }
        drone.discard();
        stranger.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void callForFireWithoutUplinkIsRefused(GameTestHelper helper) {
        FakePlayer observer = operator(helper, "cff_observer");
        BlockPos at = helper.absolutePos(new BlockPos(8, 1, 8));
        if (CallForFire.request(observer, Vec3.atCenterOf(at)) != -1) {
            helper.fail("no net node in range: the request must be refused");
            return;
        }
        observer.discard();
        helper.succeed();
    }

    /** Crewed + remote: taken from the PDA or boarded by hand, never both. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aCrewedLauncherIsBoardedOrConnected(GameTestHelper helper) {
        AbstractVehicle car = spawn(helper, CombinedAssault.modLocation("rail_mim104"));
        if (car == null) {
            return;
        }
        // Never joined: FakePlayer refuses every ride.
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(),
                new GameProfile(UUID.randomUUID(), "pda_operator"), ClientInformation.createDefault());
        player.connection = operator(helper, "pda_silent").connection;
        Vec3 body = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.moveTo(body.x, body.y, body.z);
        ItemStack pda = new ItemStack(PdaContent.PDA.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, pda);
        ArmorStand crew = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(1, 1, 1));
        // Vanilla boarding cooldown after a ride.
        ArmorStand relief = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(1, 1, 1));
        RemoteBody[] remote = new RemoteBody[1];
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(!car.isRemote(), "remote with nobody connected");
                    helper.assertTrue(UavTablet.interact(pda, player, car).consumesAction(), "PDA does not link it");
                    remote[0] = RemoteBody.of(car);
                    helper.assertTrue(remote[0] != null, "no PDA entry");
                    helper.assertTrue(car.board(crew, 0), "seat not boardable");
                    helper.assertTrue(car.getDetachedBodyAnchor(crew) == null && !car.isRemote(), "crew counts as remote");
                    helper.assertTrue("in use".equals(remote[0].connectRefusal(player)), "crewed: " + remote[0].connectRefusal(player));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(!car.linkLost(), "crew has no link to lose");
                    crew.stopRiding();
                    helper.assertTrue(remote[0].connectRefusal(player) == null, "free: " + remote[0].connectRefusal(player));
                    remote[0].connect(player);
                    helper.assertTrue(player.getVehicle() == car && car.isRemote(), "not connected");
                    helper.assertTrue(!car.board(relief, 0), "boarded while connected");
                    // Left in the same tick: DetachedBodyStream needs a joined player.
                    helper.assertTrue(player.getVehicle() == car && player.position().distanceTo(body) < 0.1,
                            "body moved to " + player.position());
                    player.stopRiding();
                    helper.assertTrue(!car.isRemote(), "still remote after leaving, car removed " + car.isRemoved() + " by " + car.getRemovalReason()
                            + " destroyed " + car.isDestroyed() + " riding " + player.getVehicle());
                    helper.assertTrue(player.position().distanceTo(body) < 1, "left at " + player.position());
                    helper.assertTrue(car.board(relief, 0), "not boardable again");
                    crew.discard();
                    relief.discard();
                    car.discard();
                    player.discard();
                })
                .thenSucceed();
    }

    private static FakePlayer operator(GameTestHelper helper, String name) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PdaContent.PDA.get()));
        return player;
    }

    @Nullable
    private static AbstractVehicle spawnDrone(GameTestHelper helper) {
        return spawn(helper, DRONE);
    }

    @Nullable
    private static AbstractVehicle spawn(GameTestHelper helper, ResourceLocation id) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(id);
        if (data.isEmpty()) {
            helper.fail(id + " is not in the vehicle roster");
            return null;
        }
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        AbstractVehicle drone = data.get().construct(helper.getLevel(),
                new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        drone.setDisplayId(id);
        if (!helper.getLevel().addFreshEntity(drone)) {
            helper.fail("the drone could not be added to the world");
            return null;
        }
        return drone;
    }
}

package com.wf.combinedassault.vehicle.part.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.uav.payload.PayloadUnit;
import com.wf.combinedassault.uav.payload.gametest.KamikazeKit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.combinedassault.vehicle.part.AccessActions;
import com.wf.combinedassault.weapon.kit.Loadouts;
import com.wf.wflib.ammo.api.AmmoItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wf.combinedassault.deck.VehicleMounts;
import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.deck.pojo.MountZoneInfo;
import com.wf.combinedassault.vehicle.VehicleContent;
import com.wf.wflib.carry.api.Carry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import java.util.List;
import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

/** `pickup` vehicles: probe pick up -> spawn item with save state -> placed back with it; others refused. */
@PrefixGameTestTemplate(false)
public class PickupGameTest {

    private static final String TEMPLATE = "empty";

    private static ServerPlayer player(GameTestHelper helper, String name, Vec3 at) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.moveTo(at.x + 1.5, at.y, at.z);
        return player;
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aPickedUpMavicComesBackAsItWas(GameTestHelper helper) {
        AbstractVehicle drone = TestLanes.spawn(helper, CombinedAssault.modLocation("mavic"),
                helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        helper.runAfterDelay(2, () -> {
            ServerPlayer player = player(helper, "ca_pickup", drone.position());
            for (int i = 0; i < drone.loadouts().size(); i++) {
                if (drone.loadouts().get(i).id.equals("kamikaze")) {
                    Loadouts.select(drone, i, null);
                }
            }
            player.getInventory().add(AmmoItems.stack(KamikazeKit.PG7V, 1));
            Loadouts.install(player, drone);
            drone.setEnergy(drone.energyInfo.capacityUnits() * 0.4f);
            float energy = drone.getEnergy();
            ResourceLocation id = drone.getVehicleId();
            boolean taken = AccessActions.pickUp(player, drone);
            ItemStack item = player.getInventory().items.stream()
                    .filter(s -> s.getItem() instanceof VehicleSpawnItem).findFirst().orElse(ItemStack.EMPTY);
            boolean state = Nbt.contains(item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag(), VehicleSpawnItem.TAG_STATE);
            Vec3 at = helper.absoluteVec(new Vec3(3.5, 2, 3.5));
            boolean placed = VehicleSpawnItem.place(helper.getLevel(),
                    CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow(), at, 0, item);
            helper.runAfterDelay(2, () -> {
                List<AbstractVehicle> back = helper.getLevel().getEntitiesOfClass(AbstractVehicle.class,
                        new AABB(at, at).inflate(1));
                AbstractVehicle again = back.isEmpty() ? null : back.get(0);
                PayloadUnit hardpoint = again == null ? null : again.getPartUnits().stream()
                        .filter(PayloadUnit.class::isInstance).map(PayloadUnit.class::cast).findFirst().orElse(null);
                if (again != null) {
                    again.discard();
                }
                helper.assertTrue(taken && drone.isRemoved(), "taken " + taken + ", removed " + drone.isRemoved());
                helper.assertTrue(state && placed && item.isEmpty(), "state " + state + ", placed " + placed
                        + ", item left " + item);
                helper.assertTrue(again != null && Math.abs(again.getEnergy() - energy) < 1e-4,
                        "energy " + (again == null ? "no vehicle" : again.getEnergy()) + ", was " + energy);
                helper.assertTrue(hardpoint != null && hardpoint.contents().size() == 1,
                        "strapped " + (hardpoint == null ? "no hardpoint" : hardpoint.contents()));
                helper.succeed();
            });
        });
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void onlyPickupVehiclesAndOnlyEmpty(GameTestHelper helper) {
        AbstractVehicle humvee = TestLanes.spawn(helper, CombinedAssault.modLocation("humvee"),
                helper.absoluteVec(new Vec3(2.5, 2, 2.5)));
        AbstractVehicle octo = TestLanes.spawn(helper, CombinedAssault.modLocation("amazog"),
                helper.absoluteVec(new Vec3(6.5, 2, 2.5)));
        helper.runAfterDelay(2, () -> {
            ServerPlayer player = player(helper, "ca_pickup_no", octo.position());
            ArmorStand rider = new ArmorStand(helper.getLevel(), octo.getX(), octo.getY(), octo.getZ());
            helper.getLevel().addFreshEntity(rider);
            boolean humveeTaken = AccessActions.pickUp(player, humvee);
            boolean boarded = rider.startRiding(octo, true);
            boolean riddenTaken = AccessActions.pickUp(player, octo);
            rider.stopRiding();
            boolean octoTaken = AccessActions.pickUp(player, octo);
            humvee.discard();
            octo.discard();
            rider.discard();
            player.getInventory().clearContent();
            helper.assertTrue(!humveeTaken, "humvee taken");
            helper.assertTrue(boarded && !riddenTaken, "boarded " + boarded + ", ridden amazog taken " + riddenTaken);
            helper.assertTrue(octoTaken, "empty amazog refused");
            helper.succeed();
        });
    }

    private static final ResourceLocation TRIPOD = CombinedAssault.modLocation("spg9");

    private static ServerPlayer carrier(GameTestHelper helper, String name, GameType mode) {
        ServerPlayer player = player(helper, name, helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        player.setGameMode(mode);
        Carry.set(player, ItemStack.EMPTY);
        return player;
    }

    private static boolean noneInInventory(ServerPlayer player) {
        return player.getInventory().isEmpty();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aSurvivalPickUpOfACarryDefIsCarriedNotHeld(GameTestHelper helper) {
        AbstractVehicle tripod = TestLanes.spawn(helper, TRIPOD, helper.absoluteVec(new Vec3(3.5, 2, 3.5)));
        helper.runAfterDelay(2, () -> {
            ServerPlayer player = carrier(helper, "ca_carry_pick", GameType.SURVIVAL);
            boolean taken = AccessActions.pickUp(player, tripod);
            ItemStack carried = Carry.carried(player);
            boolean item = carried.is(VehicleContent.EMPLACEMENT.get())
                    && VehicleSpawnItem.vehicleData(carried) != null
                    && Nbt.contains(carried.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag(),
                    VehicleSpawnItem.TAG_STATE);
            boolean carrying = Carry.carrying(player);
            boolean held = noneInInventory(player);
            boolean second = AccessActions.pickUp(player, TestLanes.spawn(helper, TRIPOD,
                    helper.absoluteVec(new Vec3(5.5, 2, 3.5))));
            Carry.set(player, ItemStack.EMPTY);
            player.getInventory().clearContent();
            helper.assertTrue(taken && tripod.isRemoved(), "taken " + taken + ", removed " + tripod.isRemoved());
            helper.assertTrue(item, "carried " + carried);
            helper.assertTrue(carrying && held, "carrying " + carrying + ", inventory empty " + held);
            helper.assertTrue(second, "a second pick up while carrying is refused to the floor, not lost");
            helper.getLevel().getEntitiesOfClass(AbstractVehicle.class, new AABB(player.position(), player.position()).inflate(20))
                    .forEach(AbstractVehicle::discard);
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aCreativePickUpOfACarryDefGoesToTheInventory(GameTestHelper helper) {
        AbstractVehicle tripod = TestLanes.spawn(helper, TRIPOD, helper.absoluteVec(new Vec3(3.5, 2, 3.5)));
        helper.runAfterDelay(2, () -> {
            ServerPlayer player = carrier(helper, "ca_carry_creative", GameType.CREATIVE);
            boolean taken = AccessActions.pickUp(player, tripod);
            boolean inventory = player.getInventory().items.stream().anyMatch(s -> s.is(VehicleContent.EMPLACEMENT.get()));
            boolean empty = Carry.carried(player).isEmpty() && !Carry.carrying(player);
            player.getInventory().clearContent();
            helper.assertTrue(taken && inventory && empty, "taken " + taken + ", inventory " + inventory + ", carry empty " + empty);
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aCarriedItemIsPlacedByTheGroundClickAndTheCarryEnds(GameTestHelper helper) {
        BlockPos floor = helper.absolutePos(new BlockPos(1, 0, 1));
        helper.getLevel().setBlock(floor, Blocks.STONE.defaultBlockState(), 3);
        ServerPlayer player = carrier(helper, "ca_carry_place", GameType.SURVIVAL);
        player.moveTo(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 37f, 90f);
        Carry.set(player, VehicleSpawnItem.of(TRIPOD));
        boolean emplacement = Carry.carried(player).is(VehicleContent.EMPLACEMENT.get());
        var click = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, floor,
                new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false));
        NeoForge.EVENT_BUS.post(click);
        List<AbstractVehicle> placed = helper.getLevel().getEntitiesOfClass(AbstractVehicle.class,
                new AABB(floor).inflate(2, 3, 2));
        boolean ended = Carry.carried(player).isEmpty() && !Carry.carrying(player);
        boolean cancelled = click.isCanceled() && click.getCancellationResult() == InteractionResult.SUCCESS;
        placed.forEach(AbstractVehicle::discard);
        helper.assertTrue(emplacement, "VehicleSpawnItem.of(carry def) is not the emplacement item");
        helper.assertTrue(placed.size() == 1 && ended && cancelled,
                "placed " + placed.size() + ", carry ended " + ended + ", cancelled " + cancelled);
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aCarriedItemIsPlacedOnACarrierByTheEntityClick(GameTestHelper helper) {
        AbstractVehicle carrier = TestLanes.spawn(helper, CombinedAssault.modLocation("humvee"),
                helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        helper.runAfterDelay(2, () -> {
            MountZoneInfo zone = new MountZoneInfo();
            zone.id = "bed";
            zone.min = new Vec3(-1, 1.5, -3);
            zone.max = new Vec3(1, 1.5, -1);
            zone.slots = 2;
            carrier.mountZones = List.of(zone);
            carrier.updateOBBs();
            ServerPlayer player = carrier(helper, "ca_carry_mount", GameType.SURVIVAL);
            MountPointInfo target = new MountPointInfo();
            target.offset = new Vec3(0, 1.5, -2);
            Vec3 world = VehicleMounts.worldPositionOf(carrier, target);
            Vec3 stand = world.add(4, 0, 0);
            player.moveTo(stand.x, stand.y, stand.z, 0f, 0f);
            Vec3 toTarget = world.subtract(player.getEyePosition()).normalize();
            player.setYRot((float) -Math.toDegrees(Math.atan2(toTarget.x, toTarget.z)));
            player.setXRot((float) -Math.toDegrees(Math.asin(toTarget.y)));
            Carry.set(player, VehicleSpawnItem.of(TRIPOD));
            var click = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, carrier);
            NeoForge.EVENT_BUS.post(click);
            AbstractVehicle mounted = VehicleMounts.occupantOf(carrier, "bed#0");
            boolean ended = Carry.carried(player).isEmpty() && !Carry.carrying(player);
            boolean cancelled = click.isCanceled() && click.getCancellationResult() == InteractionResult.SUCCESS;
            boolean back = mounted != null && VehicleMounts.pickUp(player, mounted);
            ItemStack again = Carry.carried(player);
            boolean carriedAgain = again.is(VehicleContent.EMPLACEMENT.get()) && noneInInventory(player);
            Carry.set(player, ItemStack.EMPTY);
            carrier.discard();
            helper.assertTrue(mounted != null && ended && cancelled,
                    "mounted " + mounted + ", carry ended " + ended + ", cancelled " + cancelled);
            helper.assertTrue(back && carriedAgain, "pick up " + back + ", carried again " + carriedAgain);
            helper.succeed();
        });
    }
}

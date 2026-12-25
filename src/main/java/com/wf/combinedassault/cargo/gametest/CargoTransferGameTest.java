package com.wf.combinedassault.cargo.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.cargo.CargoConfig;
import com.wf.combinedassault.cargo.CargoTransfer;
import com.wf.combinedassault.cargo.VehicleTransferMenu;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Consumer;

/** Two vehicles side by side along X, A = probed. Holds: A 12 slots, B 20 slots (B's menu slots start at 12). */
@PrefixGameTestTemplate(false)
public class CargoTransferGameTest {

    private static final String TEMPLATE = "empty";
    private static final ResourceLocation TRUCK = CombinedAssault.modLocation("humvee");
    private static final int A_SLOTS = 12;
    private static final int B_SLOTS = 20;

    /** FakePlayer.openMenu is a no-op; this one opens for real, keeping the extra data a client would get. */
    private static final class TestPlayer extends FakePlayer {

        RegistryFriendlyByteBuf sent;

        TestPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "transfer_tester"));
        }

        @Override
        public OptionalInt openMenu(MenuProvider provider, Consumer<RegistryFriendlyByteBuf> writer) {
            if (containerMenu != inventoryMenu) {
                doCloseContainer();
            }
            containerMenu = provider.createMenu(1, getInventory(), this);
            sent = new RegistryFriendlyByteBuf(Unpooled.buffer(), registryAccess());
            writer.accept(sent);
            return OptionalInt.of(1);
        }
    }

    private record Pair(AbstractVehicle a, AbstractVehicle b, TestPlayer player) {

        void discard() {
            a.discard();
            b.discard();
            player.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void partnersFollowTheRange(GameTestHelper helper) {
        Pair pair = pair(helper, CargoConfig.transferRange() - 0.5);
        if (pair == null) {
            return;
        }
        if (!CargoTransfer.partners(pair.a, pair.player).contains(pair.b)) {
            helper.fail("a vehicle 0.5 inside the range must be offered");
            return;
        }
        regap(pair, CargoConfig.transferRange() + 0.5);
        if (CargoTransfer.partners(pair.a, pair.player).contains(pair.b)) {
            helper.fail("a vehicle 0.5 past the range must not be offered");
            return;
        }
        if (CargoTransfer.open(pair.player, pair.a, pair.b.getId()) || pair.player.containerMenu instanceof VehicleTransferMenu) {
            helper.fail("opening past the range must be refused");
            return;
        }
        regap(pair, CargoConfig.transferRange() - 0.5);
        pair.b.setContainerSize(0);
        if (CargoTransfer.partners(pair.a, pair.player).contains(pair.b)) {
            helper.fail("a vehicle with no hold must not be offered");
            return;
        }
        pair.b.setContainerSize(B_SLOTS);
        if (!CargoTransfer.open(pair.player, pair.a, pair.b.getId())
                || !(pair.player.containerMenu instanceof VehicleTransferMenu)) {
            helper.fail("opening inside the range must succeed");
            return;
        }
        if (pair.b.getName().equals(pair.b.getType().getDescription())) {
            helper.fail("a vehicle must carry its def name, not " + pair.b.getName());
            return;
        }
        VehicleTransferMenu client = new VehicleTransferMenu(1, pair.player.getInventory(), pair.player.sent);
        if (client.size(0) != A_SLOTS || client.size(1) != B_SLOTS || client.slots.size() != A_SLOTS + B_SLOTS
                || !client.name(1).equals(pair.b.getDisplayName())) {
            helper.fail("the client menu must mirror both holds, sizes " + client.size(0) + " / " + client.size(1));
            return;
        }
        pair.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void wheelNeedsTwoPartnersAndIsNearestFirstCapped(GameTestHelper helper) {
        Pair pair = pair(helper, 3);
        if (pair == null) {
            return;
        }
        if (!CargoTransfer.wheel(pair.a, pair.player).isEmpty() || CargoTransfer.openWheel(pair.player, pair.a)) {
            helper.fail("one partner must keep the direct row, no wheel");
            return;
        }
        List<AbstractVehicle> extra = new ArrayList<>();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        for (int i = 0; i < CargoTransfer.WHEEL_MAX + 2; i++) {
            AbstractVehicle v = CommonAssetsManager.vehicleDataManager().getVehicleData(TRUCK).orElseThrow().construct(
                    helper.getLevel(), new Vec3(at.getX() + 0.5 + (i % 5 - 2) * 3, at.getY(), at.getZ() + 0.5 + (i < 5 ? 7 : -7)), 0, 0);
            v.setContainerSize(B_SLOTS);
            helper.getLevel().addFreshEntity(v);
            extra.add(v);
        }
        List<AbstractVehicle> wheel = CargoTransfer.wheel(pair.a, pair.player);
        List<AbstractVehicle> again = CargoTransfer.wheel(pair.a, pair.player);
        double last = -1;
        for (AbstractVehicle v : wheel) {
            double gap = CargoTransfer.gap(pair.a.getBoundingBox(), v.getBoundingBox());
            if (gap < last) {
                helper.fail("wheel slots must be nearest first, " + gap + " after " + last);
                return;
            }
            last = gap;
        }
        if (wheel.size() != CargoTransfer.WHEEL_MAX || !wheel.equals(again)) {
            helper.fail("wheel must hold the nearest " + CargoTransfer.WHEEL_MAX + " in a stable order, got " + wheel.size() + " of "
                    + CargoTransfer.partners(pair.a, pair.player).size() + " partners");
            return;
        }
        extra.forEach(AbstractVehicle::discard);
        pair.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void itemsMoveBothWaysAndShiftClickCrosses(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        VehicleTransferMenu menu = open(helper, pair);
        if (menu == null) {
            return;
        }
        pair.a.setItem(3, new ItemStack(Items.DIAMOND, 5));
        menu.clicked(3, 0, ClickType.PICKUP, pair.player);
        if (!menu.getCarried().is(Items.DIAMOND) || !pair.a.getItem(3).isEmpty()) {
            helper.fail("pick-up from A should carry the stack, carried " + menu.getCarried() + ", A slot " + pair.a.getItem(3));
            return;
        }
        menu.clicked(A_SLOTS + 7, 0, ClickType.PICKUP, pair.player);
        if (!menu.getCarried().isEmpty() || pair.b.getItem(7).getCount() != 5) {
            helper.fail("placing on B should land 5 diamonds in B slot 7, found " + pair.b.getItem(7));
            return;
        }
        menu.clicked(A_SLOTS + 7, 0, ClickType.QUICK_MOVE, pair.player);
        if (!pair.b.getItem(7).isEmpty() || count(pair.a, Items.DIAMOND) != 5) {
            helper.fail("shift-click on B should send all 5 to A, A holds " + count(pair.a, Items.DIAMOND)
                    + ", B slot 7 " + pair.b.getItem(7));
            return;
        }
        pair.b.setItem(0, new ItemStack(Items.GOLD_INGOT, 64));
        pair.b.setItem(1, new ItemStack(Items.GOLD_INGOT, 10));
        menu.clicked(A_SLOTS + 1, 0, ClickType.QUICK_MOVE, pair.player);
        menu.clicked(A_SLOTS, 0, ClickType.QUICK_MOVE, pair.player);
        if (count(pair.a, Items.GOLD_INGOT) != 74 || count(pair.b, Items.GOLD_INGOT) != 0) {
            helper.fail("shift-click on B should move both gold stacks to A, A has " + count(pair.a, Items.GOLD_INGOT));
            return;
        }
        if (untouched(helper, pair)) {
            return;
        }
        pair.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void dragSpreadsAcrossBothHolds(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        VehicleTransferMenu menu = open(helper, pair);
        if (menu == null) {
            return;
        }
        pair.a.setItem(0, new ItemStack(Items.DIAMOND, 4));
        menu.clicked(0, 0, ClickType.PICKUP, pair.player);
        menu.clicked(-999, 0, ClickType.QUICK_CRAFT, pair.player);
        menu.clicked(1, 1, ClickType.QUICK_CRAFT, pair.player);
        menu.clicked(A_SLOTS, 1, ClickType.QUICK_CRAFT, pair.player);
        menu.clicked(-999, 2, ClickType.QUICK_CRAFT, pair.player);
        if (!menu.getCarried().isEmpty() || pair.a.getItem(1).getCount() != 2 || pair.b.getItem(0).getCount() != 2) {
            helper.fail("a drag over A slot 1 and B slot 0 should leave 2 + 2, A1 " + pair.a.getItem(1)
                    + ", B0 " + pair.b.getItem(0) + ", carried " + menu.getCarried());
            return;
        }
        if (untouched(helper, pair)) {
            return;
        }
        pair.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void carriedStackGoesBackToItsSourceOnClose(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        VehicleTransferMenu menu = open(helper, pair);
        if (menu == null) {
            return;
        }
        pair.b.setItem(5, new ItemStack(Items.EMERALD, 9));
        menu.clicked(A_SLOTS + 5, 0, ClickType.PICKUP, pair.player);
        pair.player.closeContainer();
        if (count(pair.b, Items.EMERALD) != 9 || count(pair.a, Items.EMERALD) != 0) {
            helper.fail("a stack carried from B must return to B, B has " + count(pair.b, Items.EMERALD)
                    + ", A emeralds " + count(pair.a, Items.EMERALD));
            return;
        }
        if (untouched(helper, pair)) {
            return;
        }
        pair.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void carriedStackFallsBackToTheOtherHold(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        VehicleTransferMenu menu = open(helper, pair);
        if (menu == null) {
            return;
        }
        pair.a.setItem(0, new ItemStack(Items.DIAMOND, 6));
        menu.clicked(0, 0, ClickType.PICKUP, pair.player);
        for (int slot = 0; slot < A_SLOTS; slot++) {
            pair.a.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        pair.player.closeContainer();
        if (count(pair.b, Items.DIAMOND) != 6 || count(pair.a, Items.DIAMOND) != 0) {
            helper.fail("with A full the carried 6 diamonds must go to B, B has " + count(pair.b, Items.DIAMOND));
            return;
        }
        if (untouched(helper, pair)) {
            return;
        }
        pair.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void nothingCanBeDroppedOrReachThePlayer(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        VehicleTransferMenu menu = open(helper, pair);
        if (menu == null) {
            return;
        }
        pair.player.getInventory().setItem(0, new ItemStack(Items.COAL, 7));
        pair.a.setItem(0, new ItemStack(Items.DIAMOND, 5));
        pair.a.setItem(1, new ItemStack(Items.DIAMOND, 3));
        menu.clicked(0, 0, ClickType.PICKUP, pair.player);
        menu.clicked(-999, 0, ClickType.PICKUP, pair.player);
        menu.clicked(-999, 1, ClickType.PICKUP, pair.player);
        menu.clicked(0, 1, ClickType.THROW, pair.player);
        menu.clicked(1, 1, ClickType.THROW, pair.player);
        menu.clicked(1, 0, ClickType.SWAP, pair.player);
        menu.clicked(1, 40, ClickType.SWAP, pair.player);
        menu.clicked(1, 0, ClickType.CLONE, pair.player);
        menu.clicked(1, 0, ClickType.PICKUP_ALL, pair.player);
        if (menu.getCarried().getCount() != 5 || pair.a.getItem(1).getCount() != 3) {
            helper.fail("ignored clicks must change nothing; carried " + menu.getCarried() + ", A slot 1 " + pair.a.getItem(1));
            return;
        }
        menu.clicked(1, 0, ClickType.QUICK_MOVE, pair.player);
        pair.player.closeContainer();
        if (count(pair.a, Items.DIAMOND) + count(pair.b, Items.DIAMOND) != 8) {
            helper.fail("8 diamonds must still be in the holds, found " + count(pair.a, Items.DIAMOND)
                    + " + " + count(pair.b, Items.DIAMOND));
            return;
        }
        if (pair.player.getInventory().getItem(0).getCount() != 7 || inventoryItems(pair.player) != 7) {
            helper.fail("the player inventory must be untouched, holds " + inventoryItems(pair.player) + " items");
            return;
        }
        if (untouched(helper, pair)) {
            return;
        }
        pair.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void fullHoldsRefuseWhatDoesNotFit(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        VehicleTransferMenu menu = open(helper, pair);
        if (menu == null) {
            return;
        }
        for (int slot = 0; slot < B_SLOTS; slot++) {
            pair.b.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        pair.a.setItem(0, new ItemStack(Items.DIAMOND, 5));
        menu.clicked(0, 0, ClickType.QUICK_MOVE, pair.player);
        if (pair.a.getItem(0).getCount() != 5 || count(pair.b, Items.DIAMOND) != 0) {
            helper.fail("a full B must refuse the shift-click, A slot 0 " + pair.a.getItem(0));
            return;
        }
        pair.b.setItem(4, new ItemStack(Items.STONE, 60));
        pair.a.setItem(1, new ItemStack(Items.STONE, 10));
        menu.clicked(1, 0, ClickType.QUICK_MOVE, pair.player);
        if (pair.a.getItem(1).getCount() != 6 || pair.b.getItem(4).getCount() != 64) {
            helper.fail("only the 4 that fit may move, A slot 1 " + pair.a.getItem(1) + ", B slot 4 " + pair.b.getItem(4));
            return;
        }
        pair.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void removingEitherVehicleClosesTheMenu(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        VehicleTransferMenu menu = open(helper, pair);
        if (menu == null) {
            return;
        }
        if (!menu.stillValid(pair.player)) {
            helper.fail("a fresh menu must be valid");
            return;
        }
        pair.b.setItem(0, new ItemStack(Items.DIAMOND, 4));
        menu.clicked(A_SLOTS, 0, ClickType.PICKUP, pair.player);
        pair.b.discard();
        if (menu.stillValid(pair.player)) {
            helper.fail("removing B must invalidate the menu");
            return;
        }
        pair.player.closeContainer();
        if (count(pair.a, Items.DIAMOND) != 4) {
            helper.fail("with the source gone the carried 4 diamonds must go to A, A has " + count(pair.a, Items.DIAMOND));
            return;
        }
        pair.a.discard();
        pair.player.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void drivingApartClosesTheMenuPastTheSlack(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        VehicleTransferMenu menu = open(helper, pair);
        if (menu == null) {
            return;
        }
        regap(pair, CargoConfig.transferRange() + CargoTransfer.SLACK - 0.25);
        if (!menu.stillValid(pair.player)) {
            helper.fail("inside range + slack the menu must stay open");
            return;
        }
        regap(pair, CargoConfig.transferRange() + CargoTransfer.SLACK + 0.25);
        if (menu.stillValid(pair.player)) {
            helper.fail("past range + slack the menu must close");
            return;
        }
        pair.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void aVehicleIsInOneMenuAtATime(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        TestPlayer second = player(helper);
        second.setPos(pair.player.position());
        if (open(helper, pair) == null) {
            return;
        }
        if (CargoTransfer.open(second, pair.a, pair.b.getId()) || second.containerMenu instanceof VehicleTransferMenu) {
            helper.fail("a second player must be refused while the first has the pair open");
            return;
        }
        if (CargoTransfer.open(second, pair.b, pair.a.getId())) {
            helper.fail("the claim must hold with the pair probed the other way round");
            return;
        }
        pair.player.closeContainer();
        if (!CargoTransfer.open(second, pair.a, pair.b.getId())) {
            helper.fail("the second player must be allowed once the first closed");
            return;
        }
        second.closeContainer();
        if (!CargoTransfer.open(pair.player, pair.a, pair.b.getId())) {
            helper.fail("reopening after a close must work");
            return;
        }
        pair.player.discard();
        if (!CargoTransfer.open(second, pair.a, pair.b.getId())) {
            helper.fail("a removed owner's claim must not block");
            return;
        }
        pair.a.discard();
        pair.b.discard();
        second.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void twoPlayersNeverDuplicate(GameTestHelper helper) {
        Pair pair = pair(helper, 2);
        TestPlayer second = player(helper);
        VehicleTransferMenu first = open(helper, pair);
        if (first == null) {
            return;
        }
        second.setPos(pair.player.position());
        VehicleTransferMenu other = new VehicleTransferMenu(2, second, pair.a, pair.b);
        second.containerMenu = other;
        pair.a.setItem(0, new ItemStack(Items.DIAMOND, 5));
        first.clicked(0, 0, ClickType.PICKUP, pair.player);
        other.clicked(0, 0, ClickType.PICKUP, second);
        if (!other.getCarried().isEmpty() || first.getCarried().getCount() != 5) {
            helper.fail("the second player must get nothing from a slot the first emptied; first carries "
                    + first.getCarried() + ", second " + other.getCarried());
            return;
        }
        pair.a.setItem(1, new ItemStack(Items.IRON_INGOT, 8));
        first.clicked(1, 0, ClickType.QUICK_MOVE, pair.player);
        other.clicked(1, 0, ClickType.QUICK_MOVE, second);
        other.clicked(A_SLOTS, 0, ClickType.PICKUP, second);
        first.clicked(A_SLOTS, 0, ClickType.PICKUP, pair.player);
        pair.player.closeContainer();
        second.closeContainer();
        int diamonds = count(pair.a, Items.DIAMOND) + count(pair.b, Items.DIAMOND);
        int iron = count(pair.a, Items.IRON_INGOT) + count(pair.b, Items.IRON_INGOT);
        if (diamonds != 5 || iron != 8) {
            helper.fail("5 diamonds + 8 iron in, found " + diamonds + " + " + iron);
            return;
        }
        if (untouched(helper, pair) || inventoryItems(second) != 0) {
            return;
        }
        pair.discard();
        second.discard();
        helper.succeed();
    }

    private static boolean untouched(GameTestHelper helper, Pair pair) {
        List<ItemEntity> spawned = helper.getLevel().getEntitiesOfClass(ItemEntity.class, pair.a.getBoundingBox().inflate(64));
        if (!spawned.isEmpty()) {
            helper.fail("an item entity was spawned: " + spawned);
            return true;
        }
        return false;
    }

    private static int inventoryItems(ServerPlayer player) {
        int total = 0;
        for (ItemStack stack : player.getInventory().items) {
            total += stack.getCount();
        }
        return total;
    }

    private static int count(AbstractVehicle vehicle, Item item) {
        int total = 0;
        for (int slot = 0; slot < vehicle.getContainerSize(); slot++) {
            if (vehicle.getItem(slot).is(item)) {
                total += vehicle.getItem(slot).getCount();
            }
        }
        return total;
    }

    private static VehicleTransferMenu open(GameTestHelper helper, Pair pair) {
        if (pair == null) {
            return null;
        }
        if (!CargoTransfer.open(pair.player, pair.a, pair.b.getId())
                || !(pair.player.containerMenu instanceof VehicleTransferMenu menu)) {
            helper.fail("the transfer menu did not open");
            return null;
        }
        return menu;
    }

    private static TestPlayer player(GameTestHelper helper) {
        return new TestPlayer(helper.getLevel());
    }

    private static void regap(Pair pair, double gap) {
        double got = 0;
        for (int pass = 0; pass < 4; pass++) {
            got = CargoTransfer.gap(pair.a.getBoundingBox(), pair.b.getBoundingBox());
            if (Math.abs(got - gap) <= 1e-6) {
                return;
            }
            pair.b.setPos(pair.b.getX() - (got - gap), pair.b.getY(), pair.b.getZ());
        }
        throw new IllegalStateException("wanted a gap of " + gap + ", got " + got);
    }

    private static Pair pair(GameTestHelper helper, double gap) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(TRUCK);
        if (data.isEmpty()) {
            helper.fail("the test vehicle " + TRUCK + " is not in the roster");
            return null;
        }
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle a = data.get().construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        AbstractVehicle b = data.get().construct(helper.getLevel(), new Vec3(at.getX() + 40.5, at.getY(), at.getZ() + 0.5), 0, 0);
        if (!helper.getLevel().addFreshEntity(a) || !helper.getLevel().addFreshEntity(b)) {
            helper.fail("the test vehicles could not be added to the world");
            return null;
        }
        a.setContainerSize(A_SLOTS);
        b.setContainerSize(B_SLOTS);
        TestPlayer player = player(helper);
        player.setPos(a.position());
        Pair pair = new Pair(a, b, player);
        regap(pair, gap);
        return pair;
    }
}

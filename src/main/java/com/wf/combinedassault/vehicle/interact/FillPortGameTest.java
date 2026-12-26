package com.wf.combinedassault.vehicle.interact;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.energy.EnergyContent;
import com.wf.combinedassault.energy.EnergyFluids;
import com.wf.combinedassault.energy.FillPort;
import com.wf.combinedassault.energy.FuelHose;
import com.wf.combinedassault.energy.FuelTankItem;
import net.minecraft.world.InteractionHand;
import com.wf.combinedassault.energy.pojo.CargoTankInfo;
import com.wf.combinedassault.energy.pojo.EnergyInfo;
import com.wf.combinedassault.energy.pojo.FuelEntry;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** {@code combinedassault:fill_port} + the fuel can as fluid storage. */
@PrefixGameTestTemplate(false)
public class FillPortGameTest {

    private static final ResourceLocation TRUCK = CombinedAssault.modLocation("humvee");

    private static AbstractVehicle tanker(GameTestHelper helper, double x, int capacity, String fluid) {
        EnergyInfo info = new EnergyInfo();
        info.cargoTank = new CargoTankInfo();
        info.cargoTank.capacity = capacity;
        info.cargoTank.fluids.add(new FuelEntry(fluid, 1f));
        AbstractVehicle vehicle = TestLanes.spawn(helper, TRUCK, helper.absoluteVec(new Vec3(x, 2, 1.5)));
        vehicle.setEnergyInfo(info);
        return vehicle;
    }

    private static ItemStack can(Fluid fluid, int amount) {
        return FuelTankItem.filled(EnergyContent.FUEL_TANK.get(), fluid, amount);
    }

    private static InteractionContext at(FakePlayer player, AbstractVehicle vehicle) {
        return new InteractionContext(player, vehicle, null, vehicle.position().add(0, 3, 0), p -> null);
    }

    private static List<Integer> rows(InteractionAction action, InteractionContext ctx) {
        List<Integer> out = new ArrayList<>();
        action.offer(ctx, (arg, label, refusal) -> out.add(refusal == null ? arg : -arg));
        return out;
    }

    private static FakePlayer player(GameTestHelper helper, AbstractVehicle near) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "fill_port"));
        helper.getLevel().addFreshEntity(player);
        player.setPos(near.position().add(2, 0, 0));
        return player;
    }

    private static int stored(AbstractVehicle vehicle) {
        return vehicle.cargoTank().getFluidInTank(0).getAmount();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void aCanFillsAFuelTankerAndRefusesWater(GameTestHelper helper) {
        AbstractVehicle tanker = tanker(helper, 2.5, 1500, "#combinedassault:fuel");
        FakePlayer player = player(helper, tanker);
        try {
            InteractionAction port = FillPortAction.create(new JsonObject(), null);
            InteractionContext ctx = at(player, tanker);
            Fluid fuel = EnergyFluids.FUEL_SOURCE.get();
            player.getInventory().setItem(3, can(Fluids.WATER, 2000));
            helper.assertTrue(rows(port, ctx).equals(List.of(-(FillPortAction.POUR + 3))), "water can must be a refused row: " + rows(port, ctx));
            helper.assertFalse(port.apply(ctx, FillPortAction.POUR + 3) || stored(tanker) != 0, "water entered a fuel tanker");

            player.getInventory().setItem(3, can(fuel, 1000));
            helper.assertTrue(port.apply(ctx, FillPortAction.POUR + 3) && stored(tanker) == 1000, "fuel pour: " + stored(tanker));
            helper.assertTrue(FuelTankItem.contents(player.getInventory().getItem(3)).isEmpty(), "can kept its fuel");
            player.getInventory().setItem(3, can(fuel, 5000));
            helper.assertTrue(port.apply(ctx, FillPortAction.POUR + 3) && stored(tanker) == 1500
                    && FuelTankItem.contents(player.getInventory().getItem(3)).getAmount() == 4500, "partial pour must stop at the tank's capacity");
            helper.assertFalse(port.apply(ctx, FillPortAction.POUR + 3), "pour into a full tank");
            helper.succeed();
        } finally {
            tanker.discard();
            player.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void anyFluidCansAndAnyFluidTankers(GameTestHelper helper) {
        AbstractVehicle any = tanker(helper, 2.5, 4000, "*");
        FakePlayer player = player(helper, any);
        try {
            ItemStack empty = new ItemStack(EnergyContent.FUEL_TANK.get());
            IFluidHandler handler = empty.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.ITEM);
            helper.assertTrue(handler != null && handler.getTankCapacity(0) == FuelTankItem.CAPACITY_MB, "can capacity");
            helper.assertTrue(handler.fill(new FluidStack(Fluids.LAVA, 700), IFluidHandler.FluidAction.EXECUTE) == 700
                    && FuelTankItem.contents(empty).is(Fluids.LAVA), "can refused lava");
            helper.assertTrue(handler.fill(new FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.SIMULATE) == 0,
                    "can mixed two fluids");
            player.getInventory().setItem(0, empty);
            InteractionAction port = FillPortAction.create(new JsonObject(), null);
            helper.assertTrue(port.apply(at(player, any), FillPortAction.POUR + 0) && stored(any) == 700
                    && any.cargoTank().getFluidInTank(0).is(Fluids.LAVA), "a * tanker must take lava");
            helper.succeed();
        } finally {
            any.discard();
            player.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void creativePlayersDoNotDrainTheCan(GameTestHelper helper) {
        AbstractVehicle tanker = tanker(helper, 2.5, 3000, "#combinedassault:fuel");
        FakePlayer player = player(helper, tanker);
        try {
            player.getAbilities().instabuild = true;
            player.getInventory().setItem(0, can(EnergyFluids.FUEL_SOURCE.get(), 1000));
            InteractionAction port = FillPortAction.create(new JsonObject(), null);
            for (int i = 0; i < 2; i++) {
                helper.assertTrue(port.apply(at(player, tanker), FillPortAction.POUR + 0), "creative pour " + i);
            }
            helper.assertTrue(stored(tanker) == 2000 && FuelTankItem.contents(player.getInventory().getItem(0)).getAmount() == 1000,
                    "creative can drained: tank " + stored(tanker));
            helper.succeed();
        } finally {
            tanker.discard();
            player.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void threeStoragesBecomeAWheel(GameTestHelper helper) {
        AbstractVehicle tanker = tanker(helper, 2.5, 3000, "#combinedassault:fuel");
        FakePlayer player = player(helper, tanker);
        try {
            InteractionAction port = FillPortAction.create(new JsonObject(), null);
            InteractionContext ctx = at(player, tanker);
            Fluid fuel = EnergyFluids.FUEL_SOURCE.get();
            player.getInventory().setItem(5, can(fuel, 100));
            player.getInventory().setItem(7, new ItemStack(EnergyContent.FUEL_TANK.get()));
            player.getInventory().setItem(8, can(Fluids.WATER, 100));
            helper.assertTrue(FillPort.storages(player).size() == 2 && FillPort.wheel(FillPort.storages(player)).isEmpty(),
                    "empty cans are no storage, two = direct rows");
            helper.assertTrue(rows(port, ctx).equals(List.of(FillPortAction.POUR + 5, -(FillPortAction.POUR + 8))),
                    "two rows: " + rows(port, ctx));
            player.getInventory().setItem(9, can(fuel, 200));
            player.getInventory().selected = 9;
            List<FillPort.Storage> wheel = FillPort.wheel(FillPort.storages(player));
            helper.assertTrue(wheel.size() == 3 && wheel.get(0).slot() == 9, "wheel order: selected first, got " + wheel);
            helper.assertTrue(rows(port, ctx).equals(List.of(FillPortAction.WHEEL)), "wheel row: " + rows(port, ctx));
            helper.succeed();
        } finally {
            tanker.discard();
            player.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void aHoseFeedsTheFillPort(GameTestHelper helper) {
        AbstractVehicle source = tanker(helper, 1.5, 1000, "#combinedassault:fuel");
        AbstractVehicle sink = tanker(helper, 6.5, 1000, "#combinedassault:fuel");
        FakePlayer player = player(helper, source);
        try {
            source.cargoTank().fill(new FluidStack(EnergyFluids.FUEL_SOURCE.get(), 600), IFluidHandler.FluidAction.EXECUTE);
            InteractionAction port = FillPortAction.create(new JsonObject(), null);
            InteractionContext atSink = at(player, sink);
            helper.assertTrue(rows(port, atSink).isEmpty(), "no hose held, no storage => no rows");
            helper.assertTrue(FuelHose.extend(source, player, source.position().add(1, 1, 0)), "extend");
            helper.assertTrue(rows(port, atSink).equals(List.of(FillPortAction.PLUG)), "plug row: " + rows(port, atSink));
            helper.assertTrue(port.apply(atSink, FillPortAction.PLUG) && FuelHose.supplier(sink) == source
                    && FuelHose.of(source).intake(), "plug into the port");
            helper.assertTrue(rows(port, atSink).equals(List.of(FillPortAction.UNPLUG)), "unplug row");
            for (int i = 0; i < 40; i++) {
                FuelHose.tick(source);
            }
            helper.assertTrue(stored(sink) == 600 && stored(source) == 0, "hose moved " + stored(sink));
            helper.succeed();
        } finally {
            source.discard();
            sink.discard();
            player.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void aSurvivalCanPoursAndDrawsOverTimeCreativeAtOnce(GameTestHelper helper) {
        AbstractVehicle truck = TestLanes.spawn(helper, TRUCK, helper.absoluteVec(new Vec3(2.5, 2, 1.5)));
        EnergyInfo info = new EnergyInfo();
        info.tankCapacity = 3000;
        truck.setEnergyInfo(info);
        truck.setEnergy(0);
        FakePlayer player = player(helper, truck);
        ItemStack can = can(EnergyFluids.FUEL_SOURCE.get(), 5000);
        player.setItemInHand(InteractionHand.MAIN_HAND, can);
        FuelTankItem item = (FuelTankItem) can.getItem();
        try {
            click(item, player, truck);
            helper.assertTrue(player.isUsingItem() && truck.fuelTank().storedMb() == 0, "survival click must only start the pour");
            hold(item, player, 20);
            helper.assertTrue(truck.fuelTank().storedMb() == 0, "fuel before the spout is on");
            hold(item, player, 22);
            helper.assertTrue(truck.fuelTank().storedMb() == 150, "two ticks of flow: " + truck.fuelTank().storedMb());
            hold(item, player, 70);
            helper.assertTrue(player.isUsingItem() && truck.fuelTank().storedMb() == 3000
                    && FuelTankItem.contents(can).getAmount() == 2000, "flow must stop at the tank's capacity, the hold must not");
            player.stopUsingItem();

            player.setShiftKeyDown(true);
            click(item, player, truck);
            hold(item, player, 22);
            helper.assertTrue(truck.fuelTank().storedMb() == 2850 && FuelTankItem.contents(can).getAmount() == 2150, "draw out");
            player.stopUsingItem();

            player.setShiftKeyDown(false);
            player.getAbilities().instabuild = true;
            click(item, player, truck);
            helper.assertTrue(!player.isUsingItem() && truck.fuelTank().storedMb() == 3000, "creative pour must be instant");
            helper.succeed();
        } finally {
            truck.discard();
            player.discard();
        }
    }

    private static void click(FuelTankItem item, FakePlayer player, AbstractVehicle vehicle) {
        item.interactEntity(player.getMainHandItem(), player, vehicle, InteractionHand.MAIN_HAND);
    }

    /** Use ticks 0 .. {@code ticks} - 1; fake players do not tick. */
    private static void hold(FuelTankItem item, FakePlayer player, int ticks) {
        ItemStack stack = player.getMainHandItem();
        int full = item.getUseDuration(stack, player);
        for (int i = ticks == 22 ? 20 : 0; i < ticks && player.isUsingItem(); i++) {
            item.onUseTick(player.level(), player, stack, full - i);
        }
    }
}

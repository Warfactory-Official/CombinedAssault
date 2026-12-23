package com.wf.combinedassault.energy.gametest;

import com.google.gson.Gson;
import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.energy.EnergyFluids;
import com.wf.combinedassault.energy.FuelHose;
import com.wf.combinedassault.energy.VehicleCargoTank;
import com.wf.combinedassault.energy.pojo.CargoTankInfo;
import com.wf.combinedassault.energy.pojo.EnergyInfo;
import com.wf.combinedassault.energy.pojo.FuelEntry;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Hose refuelling from a tanker's cargo tank. Everything in a test runs inside one tick, so {@link FuelHose#tick}
 * is the only thing moving fluid; players are fake and are added to the level so the hose can find them by id.
 */
@PrefixGameTestTemplate(false)
public class FuelHoseGameTest {

    private static final String TEMPLATE = "empty";
    private static final ResourceLocation TRUCK = CombinedAssault.modLocation("humvee");
    private static final int RECEIVER_CAPACITY = 2000;
    private static final int CARGO_CAPACITY = 5000;

    private static final class Scene {
        final GameTestHelper helper;
        final List<Entity> spawned = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
        }

        AbstractVehicle tanker(double x) {
            EnergyInfo info = new EnergyInfo();
            info.cargoTank = cargoInfo(CARGO_CAPACITY, "combinedassault:fuel", "minecraft:lava", "minecraft:water");
            return vehicle(x, info);
        }

        AbstractVehicle receiver(double x, int capacityMb) {
            EnergyInfo info = new EnergyInfo();
            info.tankCapacity = capacityMb;
            AbstractVehicle vehicle = vehicle(x, info);
            vehicle.fuelTank().drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
            return vehicle;
        }

        AbstractVehicle vehicle(double x, EnergyInfo info) {
            AbstractVehicle vehicle = TestLanes.spawn(helper, TRUCK, helper.absoluteVec(new Vec3(x, 2, 1.5)));
            vehicle.setEnergyInfo(info);
            spawned.add(vehicle);
            return vehicle;
        }

        FakePlayer player() {
            FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "hose_tester"));
            helper.assertTrue(helper.getLevel().addFreshEntity(player), "fake player could not be added to the level");
            spawned.add(player);
            return player;
        }

        void discard() {
            spawned.forEach(Entity::discard);
        }
    }

    private static CargoTankInfo cargoInfo(int capacity, String... fluids) {
        CargoTankInfo info = new CargoTankInfo();
        info.capacity = capacity;
        for (String fluid : fluids) {
            info.fluids.add(new FuelEntry(fluid, 1f));
        }
        return info;
    }

    private static Fluid fuel(AbstractVehicle vehicle) {
        return vehicle.fuelSpec().defaultFuel();
    }

    private static void load(AbstractVehicle tanker, Fluid fluid, int amount) {
        int filled = tanker.cargoTank().fill(new FluidStack(fluid, amount), IFluidHandler.FluidAction.EXECUTE);
        if (filled != amount) {
            throw new IllegalStateException("cargo took " + filled + " of " + amount);
        }
    }

    private static int cargo(AbstractVehicle tanker) {
        return tanker.cargoTank().getFluidInTank(0).getAmount();
    }

    /** Puts the player's hand on {@code target}. */
    private static void handAt(FakePlayer player, Vec3 target) {
        Vec3 offset = FuelHose.hand(player, 1).subtract(player.position());
        Vec3 at = target.subtract(offset);
        player.setPos(at.x, at.y, at.z);
    }

    private static Vec3 node(AbstractVehicle vehicle, double dx) {
        return vehicle.position().add(dx, 1, 0);
    }

    private static void tick(AbstractVehicle tanker, int times) {
        for (int i = 0; i < times; i++) {
            FuelHose.tick(tanker);
        }
    }

    private static void connect(GameTestHelper helper, AbstractVehicle tanker, AbstractVehicle receiver, FakePlayer player) {
        helper.assertTrue(FuelHose.extend(tanker, player, node(tanker, 1)), "extend refused");
        helper.assertTrue(FuelHose.plug(receiver, player, node(receiver, -1)), "plug refused");
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aHoseDrainsTheTankerIntoTheReceiverAndRunsDry(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle tanker = scene.tanker(1.5);
            AbstractVehicle receiver = scene.receiver(7.5, RECEIVER_CAPACITY);
            FakePlayer player = scene.player();
            load(tanker, fuel(receiver), 1000);
            handAt(player, node(tanker, 1));

            helper.assertTrue(FuelHose.extend(tanker, player, node(tanker, 1)), "extend refused");
            FuelHose.State held = FuelHose.of(tanker);
            helper.assertTrue(held != null && !held.plugged() && held.peer() == player.getId()
                    && FuelHose.heldTanker(player) == tanker, "extended hose is not held by the player: " + held);
            helper.assertTrue(FuelHose.plug(receiver, player, node(receiver, -1)), "plug refused");
            FuelHose.State plugged = FuelHose.of(tanker);
            helper.assertTrue(plugged != null && plugged.plugged() && plugged.peer() == receiver.getId()
                    && FuelHose.supplier(receiver) == tanker && FuelHose.heldTanker(player) == null,
                    "plugged hose state " + plugged);

            tick(tanker, 1);
            helper.assertTrue(receiver.fuelTank().storedMb() == FuelHose.RATE_MB_PER_TICK
                            && cargo(tanker) == 1000 - FuelHose.RATE_MB_PER_TICK,
                    "one tick moved " + receiver.fuelTank().storedMb() + ", cargo " + cargo(tanker));
            tick(tanker, 100);
            helper.assertTrue(receiver.fuelTank().storedMb() == 1000 && cargo(tanker) == 0
                            && tanker.cargoTank().getFluidInTank(0).isEmpty(),
                    "dry tanker: receiver " + receiver.fuelTank().storedMb() + ", cargo " + cargo(tanker));
            helper.assertTrue(FuelHose.of(tanker) != null && FuelHose.of(tanker).plugged(), "hose left the receiver when the tanker ran dry");
            load(tanker, fuel(receiver), 100);
            tick(tanker, 10);
            helper.assertTrue(receiver.fuelTank().storedMb() == 1100 && cargo(tanker) == 0,
                    "refilled tanker: receiver " + receiver.fuelTank().storedMb() + ", cargo " + cargo(tanker));
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aFullReceiverStopsTheFlowAndKeepsTheRest(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle tanker = scene.tanker(1.5);
            AbstractVehicle receiver = scene.receiver(7.5, 100);
            FakePlayer player = scene.player();
            load(tanker, fuel(receiver), 1000);
            handAt(player, node(tanker, 1));
            connect(helper, tanker, receiver, player);
            tick(tanker, 20);
            helper.assertTrue(receiver.fuelTank().storedMb() == 100 && cargo(tanker) == 900,
                    "receiver " + receiver.fuelTank().storedMb() + ", cargo " + cargo(tanker));
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void unplugHandsTheHoseBackAndRetractRemovesIt(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle tanker = scene.tanker(1.5);
            AbstractVehicle receiver = scene.receiver(7.5, RECEIVER_CAPACITY);
            FakePlayer player = scene.player();
            load(tanker, fuel(receiver), 1000);
            handAt(player, node(tanker, 1));
            connect(helper, tanker, receiver, player);
            tick(tanker, 4);
            helper.assertTrue(FuelHose.unplug(receiver, player), "unplug refused");
            FuelHose.State held = FuelHose.of(tanker);
            helper.assertTrue(held != null && !held.plugged() && held.peer() == player.getId()
                    && FuelHose.supplier(receiver) == null, "unplugged hose state " + held);
            tick(tanker, 10);
            helper.assertTrue(receiver.fuelTank().storedMb() == 4 * FuelHose.RATE_MB_PER_TICK,
                    "fuel flowed with the hose unplugged: " + receiver.fuelTank().storedMb());
            FuelHose.retract(tanker);
            helper.assertTrue(FuelHose.of(tanker) == null && FuelHose.heldTanker(player) == null, "retract left a hose");
            helper.assertTrue(FuelHose.extend(tanker, player, node(tanker, 1)), "a fresh hose after retract was refused");
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aHeldHoseBreaksPastTheLengthWithoutSideEffects(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle tanker = scene.tanker(1.5);
            AbstractVehicle receiver = scene.receiver(7.5, RECEIVER_CAPACITY);
            FakePlayer player = scene.player();
            load(tanker, fuel(receiver), 1000);
            double length = FuelHose.length();
            helper.assertTrue(length == 10, "default hose length " + length);
            Vec3 start = node(tanker, 1);
            handAt(player, start);
            helper.assertTrue(FuelHose.extend(tanker, player, start), "extend refused");
            AABB area = new AABB(start, start).inflate(length + 20);
            int entities = helper.getLevel().getEntitiesOfClass(Entity.class, area).size();
            handAt(player, start.add(length - 0.1, 0, 0));
            tick(tanker, 1);
            helper.assertTrue(FuelHose.of(tanker) != null, "hose broke inside its length");
            handAt(player, start.add(length + 0.1, 0, 0));
            tick(tanker, 1);
            helper.assertTrue(FuelHose.of(tanker) == null && FuelHose.heldTanker(player) == null, "hose survived past its length");
            helper.assertTrue(cargo(tanker) == 1000 && receiver.fuelTank().storedMb() == 0
                            && player.getInventory().isEmpty()
                            && !tanker.isDestroyed() && !receiver.isDestroyed()
                            && !tanker.isRemoved() && !receiver.isRemoved()
                            && helper.getLevel().getEntitiesOfClass(Entity.class, area).size() == entities,
                    "break had side effects: cargo " + cargo(tanker) + " receiver " + receiver.fuelTank().storedMb());
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aPluggedHoseBreaksWhenEitherVehicleMovesPastTheLength(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle tanker = scene.tanker(1.5);
            AbstractVehicle receiver = scene.receiver(7.5, RECEIVER_CAPACITY);
            FakePlayer player = scene.player();
            load(tanker, fuel(receiver), 1000);
            handAt(player, node(tanker, 1));
            connect(helper, tanker, receiver, player);
            double length = FuelHose.length();
            Vec3 receiverHome = receiver.position();

            receiver.setPos(receiverHome.add(length - 5, 0, 0));
            tick(tanker, 1);
            helper.assertTrue(FuelHose.of(tanker) != null, "hose broke inside its length");
            int stored = receiver.fuelTank().storedMb();
            int cargo = cargo(tanker);
            receiver.setPos(receiverHome.add(length + 1, 0, 0));
            tick(tanker, 1);
            helper.assertTrue(FuelHose.of(tanker) == null && FuelHose.supplier(receiver) == null
                            && receiver.getEntityData().get(AbstractVehicle.HOSE_IN) == -1,
                    "hose survived the receiver leaving");
            helper.assertTrue(receiver.fuelTank().storedMb() == stored && cargo(tanker) == cargo
                            && !tanker.isDestroyed() && !receiver.isDestroyed() && player.getInventory().isEmpty(),
                    "receiver leaving had side effects");

            receiver.setPos(receiverHome);
            helper.assertTrue(FuelHose.extend(tanker, player, node(tanker, 1)), "re-extend refused");
            helper.assertTrue(FuelHose.plug(receiver, player, node(receiver, -1)), "re-plug refused");
            tanker.setPos(tanker.position().add(-length - 1, 0, 0));
            int before = receiver.fuelTank().storedMb();
            tick(tanker, 1);
            helper.assertTrue(FuelHose.of(tanker) == null && FuelHose.supplier(receiver) == null
                            && receiver.fuelTank().storedMb() == before,
                    "hose survived the tanker leaving");
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aHoseGoneWhenItsHolderOrReceiverIsRemoved(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle tanker = scene.tanker(1.5);
            AbstractVehicle receiver = scene.receiver(7.5, RECEIVER_CAPACITY);
            FakePlayer player = scene.player();
            load(tanker, fuel(receiver), 1000);
            handAt(player, node(tanker, 1));
            helper.assertTrue(FuelHose.extend(tanker, player, node(tanker, 1)), "extend refused");
            player.discard();
            tick(tanker, 1);
            helper.assertTrue(FuelHose.of(tanker) == null, "hose outlived its holder");
            FakePlayer second = scene.player();
            handAt(second, node(tanker, 1));
            connect(helper, tanker, receiver, second);
            receiver.discard();
            tick(tanker, 1);
            helper.assertTrue(FuelHose.of(tanker) == null && cargo(tanker) == 1000, "hose outlived its receiver");
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void electricVehiclesAndWrongFluidsRefuseTheHose(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle tanker = scene.tanker(1.5);
            EnergyInfo electricInfo = new EnergyInfo();
            electricInfo.energyType = "electric";
            AbstractVehicle electric = scene.vehicle(7.5, electricInfo);
            AbstractVehicle receiver = scene.receiver(11.5, RECEIVER_CAPACITY);
            FakePlayer player = scene.player();
            handAt(player, node(tanker, 1));
            helper.assertTrue(FuelHose.extend(tanker, player, node(tanker, 1)), "extend refused");
            Vec3 cap = node(receiver, -1);
            helper.assertTrue(!FuelHose.plug(receiver, player, cap), "plugged with an empty tanker");

            load(tanker, Fluids.WATER, 500);
            helper.assertTrue(!FuelHose.plug(receiver, player, cap), "water accepted by a fuel vehicle");
            tanker.cargoTank().drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);

            load(tanker, fuel(receiver), 500);
            helper.assertTrue(!FuelHose.plug(electric, player, node(electric, -1))
                            && FuelHose.supplier(electric) == null && FuelHose.heldTanker(player) == tanker,
                    "an electric vehicle took the hose");

            receiver.fuelTank().fill(new FluidStack(fuel(receiver), 100), IFluidHandler.FluidAction.EXECUTE);
            tanker.cargoTank().drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
            load(tanker, Fluids.LAVA, 500);
            helper.assertTrue(!FuelHose.plug(receiver, player, cap), "lava accepted on top of fuel");
            helper.assertTrue(FuelHose.heldTanker(player) == tanker && FuelHose.of(tanker) != null && !FuelHose.of(tanker).plugged(),
                    "a refusal dropped the held hose");

            receiver.fuelTank().drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.EXECUTE);
            helper.assertTrue(FuelHose.plug(receiver, player, cap), "lava refused by an empty fuel vehicle");
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void oneHoseHeldPerPlayerAndOneHosePerReceiver(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle a = scene.tanker(1.5);
            AbstractVehicle b = scene.tanker(1.5 + 3);
            AbstractVehicle receiver = scene.receiver(8.5, RECEIVER_CAPACITY);
            FakePlayer p = scene.player();
            FakePlayer q = scene.player();
            load(a, fuel(receiver), 1000);
            load(b, fuel(receiver), 1000);
            handAt(p, node(a, 1));
            handAt(q, node(b, 1));

            helper.assertTrue(FuelHose.extend(a, p, node(a, 1)), "first extend refused");
            helper.assertTrue(!FuelHose.extend(b, p, node(b, 1)) && FuelHose.of(b) == null, "a player held two hoses");
            helper.assertTrue(!FuelHose.extend(a, q, node(a, 1)), "a tanker paid out two hoses");
            helper.assertTrue(FuelHose.extend(b, q, node(b, 1)), "second player's extend refused");
            helper.assertTrue(FuelHose.plug(receiver, p, node(receiver, -1)), "first plug refused");
            helper.assertTrue(!FuelHose.plug(receiver, q, node(receiver, -2)) && FuelHose.supplier(receiver) == a
                            && FuelHose.heldTanker(q) == b,
                    "a second hose plugged into one receiver");
            helper.assertTrue(FuelHose.unplug(receiver, p) && FuelHose.heldTanker(p) == a, "unplug refused");
            helper.assertTrue(FuelHose.plug(receiver, q, node(receiver, -2)) && FuelHose.supplier(receiver) == b,
                    "second hose refused after the receiver freed");
            helper.assertTrue(!FuelHose.plug(receiver, p, node(receiver, -1)) && FuelHose.heldTanker(p) == a,
                    "first hose plugged into the occupied receiver");
            helper.assertTrue(!FuelHose.unplug(receiver, p), "unplug while holding another hose");
            tick(a, 5);
            tick(b, 5);
            helper.assertTrue(cargo(a) == 1000 && cargo(b) == 1000 - 5 * FuelHose.RATE_MB_PER_TICK
                            && receiver.fuelTank().storedMb() == 5 * FuelHose.RATE_MB_PER_TICK,
                    "only the plugged tanker may flow: a " + cargo(a) + " b " + cargo(b));
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aVehicleWithoutACargoTankCannotPayOutAHose(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle plain = scene.receiver(1.5, RECEIVER_CAPACITY);
            FakePlayer player = scene.player();
            helper.assertTrue(plain.cargoTank() == null && !FuelHose.extend(plain, player, node(plain, 1))
                    && FuelHose.of(plain) == null, "a vehicle with no cargo tank paid out a hose");
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aReloadedTankerKeepsItsCargo(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            AbstractVehicle tanker = TestLanes.spawn(helper, CombinedAssault.modLocation("kamaz_tanker"), helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
            scene.spawned.add(tanker);
            tanker.cargoTank().fill(new FluidStack(EnergyFluids.FUEL_SOURCE.get(), 700), IFluidHandler.FluidAction.EXECUTE);
            CompoundTag saved = tanker.saveWithoutId(new CompoundTag());
            AbstractVehicle back = (AbstractVehicle) tanker.getType().create(helper.getLevel());
            back.load(saved);
            FluidStack held = back.cargoTank().getFluidInTank(0);
            helper.assertTrue(held.is(EnergyFluids.FUEL_SOURCE.get()) && held.getAmount() == 700, "came back with " + held);
            helper.succeed();
        } finally {
            scene.discard();
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aCargoTankDeclaredInEnergyInfoHoldsOneAcceptedFluid(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            EnergyInfo info = new Gson().fromJson("""
                    {"cargo_tank": {"capacity": 3000, "fluids": [{"fluid": "minecraft:lava"}, {"fluid": "#minecraft:water"}]}}
                    """, EnergyInfo.class);
            AbstractVehicle tanker = scene.vehicle(1.5, info);
            VehicleCargoTank tank = tanker.cargoTank();
            helper.assertTrue(tank != null && tank.getTankCapacity(0) == 3000, "declared capacity not applied");
            IFluidHandler cap = tanker.getCapability(Capabilities.FluidHandler.ENTITY, null);
            helper.assertTrue(cap != null && cap.getTanks() == 2, "entity handler tanks " + (cap == null ? -1 : cap.getTanks()));

            int lava = tank.fill(new FluidStack(Fluids.LAVA, 4000), IFluidHandler.FluidAction.EXECUTE);
            int water = tank.fill(new FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.EXECUTE);
            int milk = tank.fill(new FluidStack(Fluids.EMPTY, 100), IFluidHandler.FluidAction.EXECUTE);
            helper.assertTrue(lava == 3000 && water == 0 && milk == 0, "fill: lava " + lava + " water " + water);

            CompoundTag saved = tank.save();
            VehicleCargoTank other = new VehicleCargoTank(info.cargoTank);
            other.load(saved);
            helper.assertTrue(other.getFluidInTank(0).is(Fluids.LAVA) && other.getFluidInTank(0).getAmount() == 3000,
                    "save round trip " + other.getFluidInTank(0));
            tank.drain(3000, IFluidHandler.FluidAction.EXECUTE);
            helper.assertTrue(tank.fill(new FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.EXECUTE) == 100,
                    "an emptied tank kept its old fluid");

            for (String bad : List.of("{\"cargo_tank\": {\"capacity\": 0, \"fluids\": [{\"fluid\": \"minecraft:lava\"}]}}",
                    "{\"cargo_tank\": {\"capacity\": 10}}",
                    "{\"cargo_tank\": {\"capacity\": 10, \"fluids\": [{\"fluid\": \"nope:nothing\"}]}}")) {
                EnergyInfo broken = new Gson().fromJson(bad, EnergyInfo.class);
                try {
                    new VehicleCargoTank(broken.cargoTank);
                    helper.fail("accepted " + bad);
                } catch (IllegalArgumentException expected) {
                    // load error
                }
            }
            helper.succeed();
        } finally {
            scene.discard();
        }
    }
}

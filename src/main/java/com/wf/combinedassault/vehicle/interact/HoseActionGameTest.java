package com.wf.combinedassault.vehicle.interact;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.energy.FuelHose;
import com.wf.combinedassault.energy.pojo.CargoTankInfo;
import com.wf.combinedassault.energy.pojo.EnergyInfo;
import com.wf.combinedassault.energy.pojo.FuelEntry;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** {@code combinedassault:hose} and {@code combinedassault:refuel} node actions, driven the way the probe drives them. */
@PrefixGameTestTemplate(false)
public class HoseActionGameTest {

    private static final ResourceLocation TRUCK = CombinedAssault.modLocation("humvee");

    private static AbstractVehicle vehicle(GameTestHelper helper, double x, EnergyInfo info) {
        AbstractVehicle vehicle = TestLanes.spawn(helper, TRUCK, helper.absoluteVec(new Vec3(x, 2, 1.5)));
        vehicle.setEnergyInfo(info);
        return vehicle;
    }

    private static List<Integer> rows(InteractionAction action, InteractionContext ctx) {
        List<Integer> out = new ArrayList<>();
        action.offer(ctx, (arg, label, refusal) -> out.add(arg));
        return out;
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void theHoseNodesOfferAndPerformEachStep(GameTestHelper helper) {
        EnergyInfo tankerInfo = new EnergyInfo();
        tankerInfo.cargoTank = new CargoTankInfo();
        tankerInfo.cargoTank.capacity = 1000;
        tankerInfo.cargoTank.fluids.add(new FuelEntry("combinedassault:fuel", 1f));
        EnergyInfo receiverInfo = new EnergyInfo();
        receiverInfo.tankCapacity = 1000;
        EnergyInfo electricInfo = new EnergyInfo();
        electricInfo.energyType = "electric";
        AbstractVehicle tanker = vehicle(helper, 1.5, tankerInfo);
        AbstractVehicle receiver = vehicle(helper, 7.5, receiverInfo);
        AbstractVehicle electric = vehicle(helper, 13.5, electricInfo);
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "hose_action"));
        try {
            helper.assertTrue(helper.getLevel().addFreshEntity(player), "fake player could not be added");
            player.setPos(tanker.position().add(1, 0, 0));
            tanker.cargoTank().fill(new FluidStack(receiver.fuelSpec().defaultFuel(), 500), IFluidHandler.FluidAction.EXECUTE);
            InteractionAction hose = HoseAction.create(new JsonObject(), null);
            InteractionAction cap = RefuelAction.create(new JsonObject(), null);
            InteractionContext atTanker = new InteractionContext(player, tanker, null, tanker.position().add(1, 1, 0), p -> null);
            InteractionContext atReceiver = new InteractionContext(player, receiver, null, receiver.position().add(-1, 1, 0), p -> null);
            InteractionContext atElectric = new InteractionContext(player, electric, null, electric.position(), p -> null);

            helper.assertTrue(hose.available(atTanker) && !hose.available(atReceiver), "hose node must need a cargo tank");
            helper.assertTrue(cap.available(atReceiver) && !cap.available(atElectric), "fuel cap must hide on an electric vehicle");
            helper.assertTrue(rows(hose, atTanker).equals(List.of(0)) && rows(cap, atReceiver).isEmpty(),
                    "rows before extending: hose " + rows(hose, atTanker) + " cap " + rows(cap, atReceiver));

            helper.assertTrue(hose.apply(atTanker, 0) && !hose.apply(atTanker, 0), "extend must succeed once");
            helper.assertTrue(rows(hose, atTanker).equals(List.of(1)) && rows(cap, atReceiver).equals(List.of(0)),
                    "rows while held: hose " + rows(hose, atTanker) + " cap " + rows(cap, atReceiver));

            helper.assertTrue(cap.apply(atReceiver, 0) && FuelHose.supplier(receiver) == tanker, "plug failed");
            helper.assertTrue(rows(cap, atReceiver).equals(List.of(1)) && rows(hose, atTanker).equals(List.of(1)),
                    "rows while plugged: hose " + rows(hose, atTanker) + " cap " + rows(cap, atReceiver));

            helper.assertTrue(cap.apply(atReceiver, 1) && FuelHose.supplier(receiver) == null
                    && FuelHose.heldTanker(player) == tanker, "unplug must hand the hose back");
            helper.assertTrue(hose.apply(atTanker, 1) && FuelHose.of(tanker) == null && !hose.apply(atTanker, 1),
                    "retract must remove the hose once");
            try {
                HoseAction.create(withKey(), null);
                helper.fail("unknown param accepted");
            } catch (IllegalArgumentException expected) {
                // load error
            }
            helper.succeed();
        } finally {
            tanker.discard();
            receiver.discard();
            electric.discard();
            player.discard();
        }
    }

    private static JsonObject withKey() {
        JsonObject json = new JsonObject();
        json.addProperty("x", 1);
        return json;
    }
}

package com.wf.combinedassault.naval.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Locale;
import java.util.UUID;

/** Bank one block above the pool's water, {@code lcm3} nosed into it. */
@PrefixGameTestTemplate(false)
public class LandingCraftGameTest {

    private static final double SURFACE = 11 + 8.0 / 9.0;
    private static final int BANK = 27;
    /** Well floor under the parked load, over the keel. */
    private static final double FLOOR = 0.85;
    private static final double ZODIAC_FLOOR = 0.24;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_landing", template = "water_pool", timeoutTicks = 1500)
    public static void aLandingCraftFerriesAHumvee(GameTestHelper helper) {
        ferry(helper, "humvee");
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_landing", template = "water_pool", timeoutTicks = 1500)
    public static void aLandingCraftFerriesABtr(GameTestHelper helper) {
        ferry(helper, "btr60");
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_landing", template = "water_pool", timeoutTicks = 1500)
    public static void aLandingCraftFerriesATruck(GameTestHelper helper) {
        ferry(helper, "ural_4320");
    }

    /** Floor stays over the water at rest and at full throttle; a beach stops the boat; astern gets it off. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_landing", template = "water_pool", timeoutTicks = 900)
    public static void aZodiacStaysDryAndBeaches(GameTestHelper helper) {
        bank(helper);
        Vec3 zero = Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO));
        ShipVehicle boat = (ShipVehicle) spawn(helper, "zodiac", zero.add(24, SURFACE - 0.2, 5), 0);
        double[] seen = {9, 0, 0, 0};
        Runnable watch = () -> {
            double pitch = Math.toRadians(boat.getXRot());
            for (double end : new double[]{-1.1, 1.2}) {
                seen[0] = Math.min(seen[0], boat.getY() + ZODIAC_FLOOR - end * Math.sin(pitch) - zero.y - SURFACE);
            }
            seen[1] = Math.max(seen[1], boat.surge());
        };
        helper.startSequence().thenIdle(60).thenExecuteFor(60, watch).thenExecute(() -> {
            seen[2] = seen[0];
            boat.toggleEngine(true);
            boat.setPower(100);
            boat.setHelm(1, 0);
        }).thenExecuteFor(28, watch).thenIdle(120).thenExecute(() -> {
            seen[3] = boat.getZ() - zero.z;
            boat.setHelm(-1, 0);
        }).thenIdle(120).thenExecute(() -> {
            double back = seen[3] - (boat.getZ() - zero.z);
            String report = String.format(Locale.ROOT, "floor %.3f over the water at rest, %.3f under way, top %.2f b/t, beached at %.2f, %.2f astern, health %.0f",
                    seen[2], seen[0], seen[1], seen[3], back, boat.getHealth());
            CombinedAssault.LOGGER.info("zodiac {}", report);
            boolean fine = seen[2] > 0 && seen[0] > -0.05 && seen[1] > 0.25 && seen[3] < BANK && back > 3 && boat.afloat() && boat.getHealth() > 0.8f * boat.getMaxHealth();
            boat.discard();
            helper.assertTrue(fine, report);
        }).thenSucceed();
    }

    /** Nose in, ramp down, load drives aboard, ramp up, astern, ahead again, ramp down, load backs off. */
    private static void ferry(GameTestHelper helper, String load) {
        bank(helper);
        Vec3 zero = Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO));
        ShipVehicle boat = (ShipVehicle) spawn(helper, "lcm3", zero.add(24, SURFACE - 0.5, 14), 0);
        AbstractVehicle truck = spawn(helper, load, zero.add(24, 12.1, 40), 180);
        SwitchableUnit<?> ramp = (SwitchableUnit<?>) boat.getPartUnit("ramp_bow").orElseThrow();
        float empty = boat.physicsEngine.mass;
        float mass = truck.physicsEngine.mass;
        UUID id = truck.getUUID();
        ArmorStand driver = new ArmorStand(helper.getLevel(), truck.getX(), truck.getY(), truck.getZ());
        AbstractVehicle[] now = {truck};
        double[] beached = new double[1], away = new double[1];
        String[] report = {load + ": "};
        GameTestSequence sequence = helper.startSequence().thenIdle(40).thenExecute(() -> {
            boat.toggleEngine(true);
            boat.setPower(100);
            boat.setHelm(0.7, 0);
        }).thenIdle(140).thenExecute(() -> {
            beached[0] = boat.getZ() - zero.z;
            report[0] += String.format(Locale.ROOT, "beached at %.2f, waterline %.2f, pitch %.1f, surge %.3f; ", beached[0], boat.getY() + 0.5 - zero.y - SURFACE, boat.getXRot(), boat.surge());
            if (Math.abs(boat.surge()) > 0.05 || beached[0] < BANK - 8 || beached[0] > BANK - 4) {
                helper.fail(report[0]);
            }
            boat.setHelm(0.25, 0);
            ramp.setOn(true);
            man(truck, driver);
        }).thenIdle(160);
        for (int tick = 0; tick < 260; tick++) {
            sequence = sequence.thenExecute(() -> {
                double left = truck.getZ() - boat.getZ() - 1.2;
                steer(truck, driver, left > 0.4 && horizontal(truck) < Mth.clamp(left * 0.04, 0.05, 0.14), false, left <= 0.4);
            }).thenIdle(1);
        }
        sequence.thenExecute(() -> {
            truck.operatorChannel.set(null);
            truck.controlUnit.reset();
            report[0] += String.format(Locale.ROOT, "aboard at %.2f, %.2f over the keel, %.2f off centre, boat moved %.2f; ", truck.getZ() - boat.getZ(),
                    truck.getY() - boat.getY(), truck.getX() - boat.getX(), boat.getZ() - zero.z - beached[0]);
            if (Math.abs(truck.getZ() - boat.getZ() - 1.2) > 1.5 || truck.getY() - boat.getY() > FLOOR + 0.15 || !boat.mayClose(ramp, null)) {
                helper.fail(report[0]);
            }
            ramp.setOn(false);
        }).thenIdle(20).thenExecute(() -> {
            float carried = boat.physicsEngine.mass - empty;
            report[0] += String.format(Locale.ROOT, "lashed %.0f kg; ", carried);
            if (!truck.isRemoved() || Math.abs(carried - mass) > 200) {
                helper.fail(report[0]);
            }
            boat.setHelm(-1, 0);
        }).thenIdle(160).thenExecute(() -> {
            away[0] = beached[0] - (boat.getZ() - zero.z);
            report[0] += String.format(Locale.ROOT, "%.1f astern, waterline %.2f; ", away[0], boat.getY() + 0.5 - zero.y - SURFACE);
            if (away[0] < 4 || !boat.afloat()) {
                helper.fail(report[0]);
            }
            boat.setHelm(0.7, 0);
        }).thenIdle(200).thenExecute(() -> {
            boat.setHelm(0.25, 0);
            ramp.setOn(true);
        }).thenIdle(160).thenExecute(() -> {
            Entity back = helper.getLevel().getEntity(id);
            if (!(back instanceof AbstractVehicle out)) {
                helper.fail(report[0] + "not unlashed");
                return;
            }
            now[0] = out;
            man(out, driver);
        }).thenExecuteFor(200, () -> steer(now[0], driver, false, horizontal(now[0]) < 0.14, false)).thenExecute(() -> {
            double inland = now[0].getZ() - zero.z - BANK;
            report[0] += String.format(Locale.ROOT, "off, %.2f inland at %.2f", inland, now[0].getY() - zero.y);
            CombinedAssault.LOGGER.info("landing craft {}", report[0]);
            driver.discard();
            now[0].discard();
            boat.discard();
            if (inland < 6 || Math.abs(now[0].getY() - zero.y - 12) > 0.6) {
                helper.fail(report[0]);
            }
        }).thenSucceed();
    }

    private static void bank(GameTestHelper helper) {
        for (int x = 1; x < 47; x++) {
            for (int z = BANK; z < 47; z++) {
                for (int y = 2; y <= 11; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                }
            }
        }
    }

    private static void man(AbstractVehicle vehicle, ArmorStand driver) {
        vehicle.setEnergy(vehicle.energyInfo.capacityUnits());
        vehicle.operatorChannel.set(driver);
        vehicle.toggleEngine(true);
    }

    private static void steer(AbstractVehicle vehicle, ArmorStand driver, boolean ahead, boolean astern, boolean brake) {
        vehicle.controlUnit.reset();
        vehicle.operatorChannel.set(driver);
        vehicle.controlUnit.forward = ahead;
        vehicle.controlUnit.backward = astern;
        vehicle.controlUnit.up = brake;
    }

    private static double horizontal(AbstractVehicle vehicle) {
        return vehicle.getDeltaMovement().horizontalDistance();
    }

    private static AbstractVehicle spawn(GameTestHelper helper, String name, Vec3 at, float yaw) {
        AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation(name)).orElseThrow()
                .construct(helper.getLevel(), at, 0, yaw);
        vehicle.setDisplayId(CombinedAssault.modLocation(name));
        helper.getLevel().addFreshEntity(vehicle);
        vehicle.setEnergy(vehicle.energyInfo.capacityUnits());
        return vehicle;
    }
}

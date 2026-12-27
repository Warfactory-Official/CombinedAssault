package com.wf.combinedassault.ballistics.fire.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.VehicleSystems;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.fire.api.FireType;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Vehicles alight: what lights them, what burns first, what puts them out. */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class VehicleFireGameTest {
    private static final String TEMPLATE = "empty";

    private static AbstractVehicle spawn(GameTestHelper helper, String id) {
        BaseVehicleData data = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation(id)).orElseThrow();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle vehicle = data.construct(helper.getLevel(), Vec3.atBottomCenterOf(at), 0, 0);
        vehicle.setDisplayId(CombinedAssault.modLocation(id));
        helper.getLevel().addFreshEntity(vehicle);
        vehicle.updateOBBs();
        vehicle.addEnergy(1000);
        return vehicle;
    }

    private static float health(AbstractVehicle vehicle, ComponentKind kind) {
        float ratio = 1;
        for (VehicleSystems.Cell cell : VehicleSystems.cells(vehicle)) {
            if (cell.kind() == kind) {
                ratio = Math.min(ratio, cell.ratio());
            }
        }
        return ratio;
    }

    private static void burnFor(GameTestHelper helper, AbstractVehicle vehicle, int seconds) {
        for (int i = 0; i < seconds * 20 && !vehicle.isDestroyed(); i++) {
            vehicle.fire().tick(helper.getLevel());
        }
    }

    private static void clear(GameTestHelper helper, AbstractVehicle vehicle) {
        helper.getLevel().getEntitiesOfClass(FireLingeringEntity.class, new AABB(vehicle.blockPosition()).inflate(12))
                .forEach(FireLingeringEntity::discard);
        vehicle.discard();
    }

    @GameTest(template = TEMPLATE, batch = "vehicle_fire_pool", timeoutTicks = 500)
    public static void aTruckParkedInBurningFuelCatchesFire(GameTestHelper helper) {
        AbstractVehicle truck = spawn(helper, "kamaz4310");
        Vec3 at = truck.position();
        FireLingeringEntity pool = FireLingeringEntity.spawn(helper.getLevel(), at.x, at.y, at.z, 2.5f, 1.5f, 400, FireType.NORMAL);
        helper.succeedWhen(() -> {
            helper.assertTrue(truck.fire().burning(), "not alight: pool " + pool.getBoundingBox() + " age " + pool.tickCount
                    + ", truck " + truck.getBoundingBox() + " " + truck.unladenMass() + " kg age " + truck.tickCount + " " + truck.fire().heat());
            clear(helper, truck);
        });
    }

    @GameTest(template = TEMPLATE, batch = "vehicle_fire_deck", skyAccess = true)
    public static void fallingFireStaysOnTheTankAndRidesAlong(GameTestHelper helper) {
        AbstractVehicle tank = spawn(helper, "m1a2");
        Vec3 over = tank.position().add(0, 5, 0);
        FireLingeringEntity fire = FireLingeringEntity.spawn(helper.getLevel(), over.x, over.y, over.z, 1, 1, 300, FireType.THERMITE);
        double[] up = new double[1];
        helper.runAfterDelay(40, () -> {
            up[0] = fire.getY() - tank.getY();
            helper.assertTrue(up[0] > 1, "went through: " + up[0] + " above the tracks");
            tank.setPos(tank.getX() + 3, tank.getY(), tank.getZ());
            tank.updateOBBs();
        });
        helper.runAfterDelay(44, () -> {
            Vec3 at = fire.position().subtract(tank.position());
            helper.assertTrue(at.horizontalDistance() < 2 && Math.abs(at.y - up[0]) < 0.2, "left behind at " + at + ", was " + up[0]
                    + " up, tank " + tank.position());
            clear(helper, tank);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE)
    public static void aTankTakesFireOnItsEngineLongBeforeItsFlank(GameTestHelper helper) {
        AbstractVehicle flank = spawn(helper, "m1a2"), deck = spawn(helper, "m1a2");
        Vec3 engine = null;
        for (VehicleSystems.Cell cell : VehicleSystems.cells(deck)) {
            if (cell.kind() == ComponentKind.ENGINE) {
                engine = cell.members().getFirst().anchor(deck);
            }
        }
        helper.assertTrue(engine != null, "m1a2 engine has no place");
        int[] ticks = new int[2];
        AbstractVehicle[] tanks = {flank, deck};
        Vec3[] at = {flank.position().add(0, 1, 3.5), engine};
        for (int i = 0; i < 2; i++) {
            while (!tanks[i].fire().burning() && ticks[i] < 20_000) {
                ticks[i]++;
                tanks[i].tickCount++;
                tanks[i].fire().heat(FireType.NORMAL, at[i], 1, null);
            }
        }
        clear(helper, flank);
        clear(helper, deck);
        helper.assertTrue(ticks[1] * 3 < ticks[0] && ticks[0] < 20_000, "flank " + ticks[0] + " t, engine " + ticks[1] + " t");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void fireEatsTheEngineFirstAndATruckBurnsOut(GameTestHelper helper) {
        AbstractVehicle truck = spawn(helper, "kamaz4310");
        truck.fire().ignite(FireType.NORMAL, null);
        burnFor(helper, truck, 11);
        float engine = health(truck, ComponentKind.ENGINE), fuel = health(truck, ComponentKind.FUEL);
        helper.assertTrue(engine < 1 && fuel == 1, "after 11 s: engine " + engine + ", fuel " + fuel);
        burnFor(helper, truck, 400);
        boolean destroyed = truck.isDestroyed();
        float hull = truck.getHealth();
        clear(helper, truck);
        helper.assertTrue(destroyed, "still whole, hull " + hull);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void aTankWithoutShellsLosesItsEngineNotItsHull(GameTestHelper helper) {
        AbstractVehicle tank = spawn(helper, "m1a2");
        tank.fireSuppression = 0;
        tank.fire().ignite(FireType.NORMAL, null);
        burnFor(helper, tank, 400);
        float engine = health(tank, ComponentKind.ENGINE), hull = tank.getHealth() / tank.getMaxHealth();
        boolean destroyed = tank.isDestroyed(), burning = tank.fire().burning();
        clear(helper, tank);
        helper.assertTrue(!destroyed && !burning && engine < 0.15f && hull > 0.35f,
                "destroyed " + destroyed + ", burning " + burning + ", engine " + engine + ", hull " + hull);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void theAutomaticExtinguisherWorksOnceUntilRecharged(GameTestHelper helper) {
        AbstractVehicle tank = spawn(helper, "m1a2");
        tank.fire().ignite(FireType.NORMAL, null);
        burnFor(helper, tank, 4);
        boolean first = tank.fire().burning();
        tank.fire().ignite(FireType.NORMAL, null);
        burnFor(helper, tank, 4);
        boolean second = tank.fire().burning();
        tank.fire().out();
        boolean recharged = tank.fire().recharge() && tank.fire().charges() == 1;
        clear(helper, tank);
        helper.assertTrue(!first && second && recharged, "first " + first + ", second " + second + ", recharged " + recharged);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void waterPutsOutFuelAndFoamThermiteToo(GameTestHelper helper) {
        AbstractVehicle truck = spawn(helper, "kamaz4310");
        truck.fire().ignite(FireType.THERMITE, null);
        truck.fire().douse(1, false);
        boolean thermite = truck.fire().burning();
        truck.fire().douse(1, true);
        boolean foamed = truck.fire().burning();
        truck.fire().ignite(FireType.NORMAL, null);
        truck.fire().douse(1, false);
        boolean fuel = truck.fire().burning();
        clear(helper, truck);
        helper.assertTrue(thermite && !foamed && !fuel, "after water: thermite " + thermite + ", fuel " + fuel + "; thermite after foam " + foamed);
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void burningFuelDripsFromTheHull(GameTestHelper helper) {
        AbstractVehicle truck = spawn(helper, "kamaz4310");
        truck.fire().ignite(FireType.NORMAL, null);
        burnFor(helper, truck, 15);
        int drops = helper.getLevel().getEntitiesOfClass(FireLingeringEntity.class,
                new AABB(truck.blockPosition()).inflate(6)).size();
        clear(helper, truck);
        helper.assertTrue(drops > 0, "no drops");
        helper.succeed();
    }
}

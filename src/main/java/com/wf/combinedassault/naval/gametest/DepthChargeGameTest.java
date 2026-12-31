package com.wf.combinedassault.naval.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.ordnance.Munitions;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.Rounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Locale;

@PrefixGameTestTemplate(false)
public class DepthChargeGameTest {

    private static final String TRENCH = "sea_trench";
    private static final double SURFACE = 37 + 8.0 / 9.0;
    /** Outside the influence radius. */
    private static final double CLEAR = 5;
    private static final ResourceLocation K_GUN = CombinedAssault.modLocation("k_gun");

    /** Ahead of the bow third, clear of the hull's side: the entity position is 9 blocks off. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_depth", template = TRENCH, timeoutTicks = 2400)
    public static void aCoastalSubmarineDiesToDepthCharges(GameTestHelper helper) {
        sink(helper, "ghadir", 2.3, 12, 2, 4);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_depth", template = TRENCH, timeoutTicks = 2400)
    public static void aSmugglerSubmarineDiesToDepthCharges(GameTestHelper helper) {
        sink(helper, "narcosub", 0.8, 8, 1, 3);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_depth_kilo", template = TRENCH, timeoutTicks = 2400)
    public static void aPatrolSubmarineTakesAPattern(GameTestHelper helper) {
        sink(helper, "kilo", 3.0, 14, 3, 7);
    }

    private static void sink(GameTestHelper helper, String id, double draught, double depth, int atLeast, int atMost) {
        ServerLevel level = helper.getLevel();
        Vec3 zero = Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO));
        ShipVehicle sub = spawn(helper, id, zero.add(48, SURFACE - draught, 12.5));
        KineticPreset charge = charge();
        long[] round = {0};
        int[] used = {0};
        String[] report = {id + ": "};
        helper.startSequence().thenIdle(60).thenExecute(() -> {
            sub.toggleEngine(true);
            sub.setPower(100);
            sub.setDepthSetting(depth);
        }).thenIdle(400).thenExecute(() -> {
            Vec3 beside = abeam(sub, CLEAR);
            round[0] = Rounds.launch(level, charge, beside.add(0, 4, 0), Vec3.ZERO, null, null);
        }).thenIdle(30).thenExecute(() -> {
            Vec3 at = Rounds.position(level, round[0]);
            helper.assertTrue(at != null && at.y < sub.getY() && sub.getHealth() == sub.getMaxHealth(),
                    "charge " + CLEAR + " off the hull: at " + at + ", health " + sub.getHealth());
            Rounds.destroy(level, round[0]);
            round[0] = 0;
        }).thenWaitUntil(() -> {
            if (sub.getHealth() > 0 && used[0] < atMost && Rounds.position(level, round[0]) == null) {
                report[0] += String.format(Locale.ROOT, "%.0f, ", sub.getHealth());
                used[0]++;
                round[0] = Rounds.launch(level, charge, abeam(sub, 1.5).add(0, 6, 0), Vec3.ZERO, null, null);
            }
            helper.assertTrue(sub.getHealth() <= 0, report[0] + "still alive after " + used[0]);
        }).thenExecute(() -> {
            CombinedAssault.LOGGER.info("depth charges {} dead after {}", report[0], used[0]);
            sub.discard();
            helper.assertTrue(used[0] >= atLeast && used[0] <= atMost, report[0] + used[0] + " charges");
        }).thenSucceed();
    }

    /** Off the bow third's side, {@code gap} from the hull box. */
    private static Vec3 abeam(ShipVehicle sub, double gap) {
        var hull = sub.getMainCubeOBB().obb();
        Vec3 side = sub.getForward().cross(new Vec3(0, 1, 0)).normalize();
        return new Vec3(hull.center()).add(sub.getForward().scale(hull.extents().z * 0.7))
                .add(side.scale(hull.extents().x + gap));
    }

    /** K-gun on a patrol boat: thrown clear, sinks at its own rate past the hull, off on the bottom. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_depth", template = TRENCH, timeoutTicks = 900)
    public static void aPatrolBoatThrowsADepthChargeClear(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 zero = Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO));
        ShipVehicle boat = spawn(helper, "riverine", zero.add(48, SURFACE - 0.6, 12.5));
        ItemStack item = new ItemStack(BuiltInRegistries.ITEM.get(CombinedAssault.modLocation("bomb_depth_charge")));
        WeaponUnit gun = (WeaponUnit) boat.getPartUnit("gun_stern").orElseThrow();
        long[] round = {0};
        double[] y = {0};
        helper.startSequence().thenIdle(60).thenExecute(() -> {
            gun.fitKit(-1);
            gun.fitKit(gun.hardpoint().indexOf(K_GUN));
            var weapon = gun.getCurrentWeapon().orElseThrow();
            helper.assertTrue(weapon.getData().getReload().isAmmo(item) && weapon.launchSpeed() == 1, "K-gun takes no depth charge");
            Vec3 muzzle = gun.aimContext().from;
            Munitions.fire(boat, gun, gun.aimContext(), item, 0, null, null, 0, weapon.launchSpeed());
            long[] flying = Rounds.within(level, new AABB(muzzle, muzzle).inflate(2));
            helper.assertTrue(flying.length == 1, flying.length + " charges in the air");
            round[0] = flying[0];
            double speed = Rounds.velocity(level, round[0]).subtract(boat.getDeltaMovement()).length();
            helper.assertTrue(Math.abs(speed - 1.2) < 0.05, "thrown at " + speed);
        }).thenIdle(60).thenExecute(() -> {
            Vec3 at = Rounds.position(level, round[0]);
            helper.assertTrue(at != null && at.distanceTo(boat.position()) > 10, "after 3 s at " + at + ", boat " + boat.position());
            y[0] = at.y;
        }).thenIdle(20).thenExecute(() -> {
            Vec3 at = Rounds.position(level, round[0]);
            helper.assertTrue(at != null && Math.abs(y[0] - at.y - 4.4) < 0.3, "sinks " + (at == null ? "gone" : y[0] - at.y) + " m/s");
        }).thenWaitUntil(() -> helper.assertTrue(Rounds.position(level, round[0]) == null, "never went off")).thenIdle(5).thenExecute(() -> {
            helper.assertTrue(boat.getHealth() == boat.getMaxHealth(), "own charge hurt the boat: " + boat.getHealth());
            boat.discard();
        }).thenSucceed();
    }

    /** Aircraft bomb racks take it and let it fall. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_depth", template = "empty")
    public static void bombRacksDropADepthCharge(GameTestHelper helper) {
        ItemStack item = new ItemStack(BuiltInRegistries.ITEM.get(CombinedAssault.modLocation("bomb_depth_charge")));
        AbstractVehicle plane = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation("be12")).orElseThrow()
                .construct(helper.getLevel(), Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))), 0, 0);
        plane.setDisplayId(CombinedAssault.modLocation("be12"));
        helper.getLevel().addFreshEntity(plane);
        boolean taken = plane.getPartUnits().stream().filter(WeaponUnit.class::isInstance).map(WeaponUnit.class::cast)
                .flatMap(u -> u.weapons.stream())
                .anyMatch(w -> w.getData().getReload() != null && w.getData().getReload().isAmmo(item) && w.launchSpeed() == 0);
        String racks = plane.getPartUnits().stream().filter(WeaponUnit.class::isInstance).map(WeaponUnit.class::cast)
                .flatMap(u -> u.weapons.stream()).map(w -> w.getData().getWeaponId() + " " + (w.getData().getReload() != null && w.getData().getReload().isAmmo(item)) + " " + w.launchSpeed()).toList().toString();
        plane.discard();
        helper.assertTrue(taken, "no Be-12 rack drops a depth charge: " + racks);
        helper.succeed();
    }

    private static KineticPreset charge() {
        return Munitions.kinetic(new ItemStack(BuiltInRegistries.ITEM.get(CombinedAssault.modLocation("bomb_depth_charge"))));
    }

    private static ShipVehicle spawn(GameTestHelper helper, String id, Vec3 at) {
        ResourceLocation rl = CombinedAssault.modLocation(id);
        AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(rl).orElseThrow().construct(helper.getLevel(), at, 0, 90);
        vehicle.setDisplayId(rl);
        helper.getLevel().addFreshEntity(vehicle);
        vehicle.setEnergy(vehicle.energyInfo.capacityUnits());
        return (ShipVehicle) vehicle;
    }
}

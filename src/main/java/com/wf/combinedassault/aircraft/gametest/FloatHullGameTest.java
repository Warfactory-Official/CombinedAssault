package com.wf.combinedassault.aircraft.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.FixedWingVehicle;
import com.wf.combinedassault.aircraft.pojo.FloatHullInfo;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.combinedassault.weapon.part.WeaponBayUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.missile.api.MissileEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Float hull fitted to a land plane, in ShipGameTest's basin. */
@PrefixGameTestTemplate(false)
public class FloatHullGameTest {

    private static final String POOL = "water_pool";
    private static final double POOL_SURFACE = 11 + 8.0 / 9.0;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval", template = POOL, timeoutTicks = 400)
    public static void aFloatPlaneRidesLevelAtItsWaterline(GameTestHelper helper) {
        ridesLevel(helper, spawn(helper));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval", template = POOL, timeoutTicks = 400)
    public static void aBeaverRidesLevelOnItsFloats(GameTestHelper helper) {
        ridesLevel(helper, spawn(helper, "beaver"));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval", template = POOL, timeoutTicks = 400)
    public static void aBe12RidesLevelOnItsHull(GameTestHelper helper) {
        ridesLevel(helper, spawn(helper, "be12"));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval", template = POOL, timeoutTicks = 200)
    public static void aTorpedoDroppedFromABe12RunsUnderWater(GameTestHelper helper) {
        FixedWingVehicle plane = spawn(helper, "be12");
        plane.setPos(plane.position().add(0, 10, 0));
        Vec3 aim = plane.position().add(0, -12, 18);
        MissileEntity[] torpedo = new MissileEntity[1];
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    ItemStack round = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("wflib:missile_torpedo")));
                    helper.assertTrue(MissileHolderUnit.tryLoad(plane, round), "torpedo refused");
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    WeaponUnit sight = (WeaponUnit) plane.getPartUnit("sighting_system").orElseThrow();
                    AimContext context = new AimContext();
                    context.position = aim;
                    plane.setPower(100);
                    sight.shoot(0, new ArrayList<>(List.of(context)), null);
                    helper.assertTrue(((WeaponBayUnit) plane.getPartUnit("bay_doors").orElseThrow()).isOn(), "bay stayed shut");
                    sight.shoot(0, new ArrayList<>(List.of(context)), null);
                    torpedo[0] = helper.getLevel().getEntitiesOfClass(MissileEntity.class, plane.getBoundingBox().inflate(20))
                            .stream().findFirst().orElseThrow(() -> new GameTestAssertException("no torpedo left the bay"));
                    plane.discard();
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(torpedo[0].isAlive() && torpedo[0].isSubmerged(), "torpedo at " + torpedo[0].position()
                            + ", alive " + torpedo[0].isAlive() + ", surface " + surface(helper));
                    torpedo[0].discard();
                })
                .thenSucceed();
    }

    private static void ridesLevel(GameTestHelper helper, FixedWingVehicle plane) {
        plane.setXRot(8);
        plane.setZRot(-10);
        helper.startSequence()
                .thenIdle(200)
                .thenExecute(() -> {
                    double line = plane.getY() + plane.floatHull.waterline - surface(helper);
                    if (!plane.afloat() || Math.abs(line) > 0.1) {
                        helper.fail("afloat " + plane.afloat() + ", waterline off by " + line);
                    }
                    if (Math.abs(plane.getXRot()) > 1 || Math.abs(plane.getZRot()) > 1) {
                        helper.fail("lies at pitch " + plane.getXRot() + " roll " + plane.getZRot());
                    }
                    if (!plane.resting()) {
                        helper.fail("never rests, moves " + plane.getDeltaMovement());
                    }
                    plane.discard();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval", template = POOL, timeoutTicks = 400)
    public static void aFloatPlaneTaxiesAndTurnsOnWater(GameTestHelper helper) {
        FixedWingVehicle plane = spawn(helper);
        Vec3[] start = new Vec3[1];
        helper.startSequence()
                .thenIdle(100)
                .thenExecute(() -> {
                    start[0] = plane.position();
                    plane.setEnergy(plane.energyInfo.capacityUnits());
                    plane.toggleEngine(true);
                    plane.setPower(100);
                    plane.setThrottleLevel(30);
                })
                .thenExecuteFor(60, () -> {
                    plane.wakeForStep();
                    plane.controlUnit.rightYaw = true;
                    plane.autopilotControl = true;
                })
                .thenExecute(() -> {
                    double moved = plane.position().subtract(start[0]).horizontalDistance();
                    float yaw = Mth.wrapDegrees(plane.getYRot());
                    double line = plane.getY() + plane.floatHull.waterline - surface(helper);
                    if (moved < 1 || yaw < 15) {
                        helper.fail("moved " + moved + ", turned " + yaw);
                    }
                    if (Math.abs(line) > 0.4) {
                        helper.fail("left its waterline by " + line);
                    }
                    plane.discard();
                })
                .thenSucceed();
    }

    private static double surface(GameTestHelper helper) {
        return helper.absolutePos(BlockPos.ZERO).getY() + POOL_SURFACE;
    }

    private static FixedWingVehicle spawn(GameTestHelper helper) {
        FixedWingVehicle plane = spawn(helper, "mq9");
        plane.floatHull = new FloatHullInfo();
        plane.floatHull.waterline = 0.8f;
        plane.floatHull.draft = 0.6f;
        plane.floatHull.length = 7;
        plane.floatHull.beam = 2.5f;
        return plane;
    }

    private static FixedWingVehicle spawn(GameTestHelper helper, String name) {
        var id = CombinedAssault.modLocation(name);
        BlockPos at = helper.absolutePos(new BlockPos(24, 13, 24));
        AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                .construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        vehicle.setDisplayId(id);
        FixedWingVehicle plane = (FixedWingVehicle) vehicle;
        helper.getLevel().addFreshEntity(plane);
        return plane;
    }
}

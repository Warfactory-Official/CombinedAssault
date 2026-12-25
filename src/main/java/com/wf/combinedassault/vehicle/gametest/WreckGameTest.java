package com.wf.combinedassault.vehicle.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.component.ComponentKind;
import com.wf.combinedassault.ballistics.component.HullComponents;
import com.wf.combinedassault.ballistics.component.VehicleSystems;
import com.wf.combinedassault.energy.EnergyFluids;
import com.wf.combinedassault.energy.pojo.CargoTankInfo;
import com.wf.combinedassault.energy.pojo.EnergyInfo;
import com.wf.combinedassault.energy.pojo.FuelEntry;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.VehiclePart;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Killed aircraft leaves the level (client break-up replaces it). Ground vehicle killed
 * moving (user: hulls slide when they explode): wreck stops like a dragged hull. Lane forces +-16 blocks.
 */
@PrefixGameTestTemplate(false)
public class WreckGameTest {

    private static final String TEMPLATE = "empty";
    private static final int REST = 250;
    /** Blocks/tick (6 m/s). */
    private static final double KILL_SPEED = 0.3;
    private static final int GONE = 20;
    /** Slide limit, blocks. Humvee measured 2.7 alone, 6.1 under full-suite load; free roll 27.6. */
    private static final double SLIDE = 10;
    /** Off-gear wrecks (side, roof, belly), Flan's: 1.5 x the mu 0.5 stop. */
    private static final double DRAG_SLIDE = 5.5;
    /** Posed (rolled, on the ridge) wreck falls and settles first: slide measured from rest. */
    private static final int POSE_SETTLE = 40;
    /** Ridge half length, blocks: lane floor +-16. */
    private static final int RIDGE = 15;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aKilledJetLeavesTheLevel(GameTestHelper helper) {
        airframe(helper, -8400, CombinedAssault.modLocation("a10"));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aKilledHelicopterLeavesTheLevel(GameTestHelper helper) {
        airframe(helper, -8600, CombinedAssault.modLocation("ka52"));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aTruckKilledMovingStopsOnItsBelly(GameTestHelper helper) {
        groundWreck(helper, -6000, CombinedAssault.modLocation("humvee"));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aTankKilledMovingStopsOnItsBelly(GameTestHelper helper) {
        groundWreck(helper, -5800, CombinedAssault.modLocation("m1a2"));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aTruckWreckOnItsSideStops(GameTestHelper helper) {
        groundWreck(helper, -6400, CombinedAssault.modLocation("humvee"), 90, false, DRAG_SLIDE);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aTruckWreckOnItsRoofStops(GameTestHelper helper) {
        groundWreck(helper, -6600, CombinedAssault.modLocation("humvee"), 180, false, DRAG_SLIDE);
    }

    /** High-centred on a 1-block ridge under the belly: gear intact, wheels hanging. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aTruckWreckSlidingOnItsBellyStops(GameTestHelper helper) {
        groundWreck(helper, -6800, CombinedAssault.modLocation("humvee"), 0, true, DRAG_SLIDE);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aTankWreckSlidingOnItsBellyStops(GameTestHelper helper) {
        groundWreck(helper, -7200, CombinedAssault.modLocation("m1a2"), 0, true, DRAG_SLIDE);
    }

    /** Flan's WW2 jeep, `-PoptionalPacks=flans_ww2`; absent => vacuous. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aFlansJeepKilledMovingStops(GameTestHelper helper) {
        if (!List.of(System.getProperty("combinedassault.optionalPacks", "").split(",")).contains("flans_ww2")) {
            helper.succeed();
            return;
        }
        groundWreck(helper, -7600, Ids.of("flans_ww2", "jeep"), 0, false, DRAG_SLIDE);
    }

    private static boolean bvpAbsent(GameTestHelper helper) {
        if (List.of(System.getProperty("combinedassault.optionalPacks", "").split(",")).contains("bvp")) {
            return false;
        }
        helper.succeed();
        return true;
    }

    /** Bert's Vehicle Pack lanes, `-PoptionalPacks=bvp`; absent => vacuous. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aBvpTankKilledMovingStopsOnItsBelly(GameTestHelper helper) {
        if (!bvpAbsent(helper)) {
            groundWreck(helper, -9000, Ids.of("bvp", "t72b3"));
        }
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aBvpWheeledApcKilledMovingStops(GameTestHelper helper) {
        if (!bvpAbsent(helper)) {
            groundWreck(helper, -9200, Ids.of("bvp", "btr80a"));
        }
    }

    /** User: the turret comes off only when the ammunition goes up. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aHitOnTheShellsThrowsTheTurret(GameTestHelper helper) {
        double[] top = new double[1];
        int[] left = {REST};
        TestLanes.run(helper, -7800, 12, 16, CombinedAssault.modLocation("m1a2"), (seq, vehicle) -> seq
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    ((WeaponUnit) turret(v)).weapons.get(0).setRemainAmmo(1);
                    strikeAmmunition(helper, v);
                    helper.assertTrue(v.isDestroyed() && turret(v).isDetached(), "destroyed " + v.isDestroyed()
                            + ", turret off " + turret(v).isDetached());
                })
                .thenWaitUntil(() -> {
                    for (VehiclePart part : parts(helper, vehicle.get().blockPosition())) {
                        if (part.getPartUnit().getId().equals("turret")) {
                            top[0] = Math.max(top[0], part.getY() - vehicle.get().getY());
                        }
                    }
                    helper.assertTrue(--left[0] <= 0, "in flight");
                })
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    VehiclePart turret = parts(helper, v.blockPosition()).stream()
                            .filter(p -> p.getPartUnit().getId().equals("turret")).findFirst().orElse(null);
                    String state = turret == null ? "no turret" : String.format(Locale.ROOT,
                            "turret rose %.1f, rests %.1f away at %.1f, speed %.3f, roll %.0f pitch %.0f", top[0],
                            turret.distanceTo(v), turret.getY() - v.getY(), turret.getDeltaMovement().length(),
                            turret.getZRot(), turret.getXRot());
                    CombinedAssault.LOGGER.info("[ammunition] {}", state);
                    helper.assertTrue(turret != null && top[0] > 5 && turret.getDeltaMovement().length() < 0.05
                            && !v.isRemoved(), state);
                }), at -> parts(helper, at).forEach(VehiclePart::discard));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void anEmptyTankKeepsItsTurret(GameTestHelper helper) {
        TestLanes.run(helper, -5200, 12, 16, CombinedAssault.modLocation("m1a2"), (seq, vehicle) -> seq
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    strikeAmmunition(helper, v);
                    helper.assertTrue(!v.isDestroyed(), "empty ammunition stores exploded");
                    for (VehicleSystems.Cell cell : VehicleSystems.cells(v)) {
                        cell.members().forEach(m -> m.setHealth(0));
                    }
                    v.hurt(helper.getLevel().damageSources().generic(), 1);
                    helper.assertTrue(v.isDestroyed() && !turret(v).isDetached(), "destroyed " + v.isDestroyed()
                            + ", turret off " + turret(v).isDetached());
                }), at -> parts(helper, at).forEach(VehiclePart::discard));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aFullFuelTruckBurns(GameTestHelper helper) {
        tanker(helper, -8200, EnergyFluids.FUEL_SOURCE.get(), true);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aWaterTankerOnlySpills(GameTestHelper helper) {
        tanker(helper, -8800, Fluids.WATER, false);
    }

    private static void tanker(GameTestHelper helper, int lane, Fluid cargo, boolean burns) {
        TestLanes.run(helper, lane, 12, 16, CombinedAssault.modLocation("kamaz_tanker"), (seq, vehicle) -> seq
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    EnergyInfo info = new EnergyInfo();
                    info.cargoTank = new CargoTankInfo();
                    info.cargoTank.capacity = 5000;
                    info.cargoTank.fluids.add(new FuelEntry("*", 1));
                    v.setEnergyInfo(info);
                    v.cargoTank().fill(new FluidStack(cargo, 5000), IFluidHandler.FluidAction.EXECUTE);
                    for (VehicleSystems.Cell cell : VehicleSystems.cells(v)) {
                        cell.members().forEach(m -> m.setHealth(0));
                    }
                    v.hurt(helper.getLevel().damageSources().generic(), 1);
                    int fires = fires(helper, v.blockPosition()).size();
                    helper.assertTrue(v.isDestroyed() && v.cargoTank().getFluidInTank(0).isEmpty() && fires > 0 == burns,
                            "destroyed " + v.isDestroyed() + ", left " + v.cargoTank().getFluidInTank(0) + ", fires " + fires);
                }), at -> {
            fires(helper, at).forEach(FireLingeringEntity::discard);
            parts(helper, at).forEach(VehiclePart::discard);
        });
    }

    private static List<FireLingeringEntity> fires(GameTestHelper helper, BlockPos at) {
        return helper.getLevel().getEntitiesOfClass(FireLingeringEntity.class, new AABB(at).inflate(12));
    }

    private static PartUnit<?> turret(AbstractVehicle v) {
        return v.getPartUnits().stream().filter(p -> p.getId().equals("turret")).findFirst().orElseThrow();
    }

    private static List<VehiclePart> parts(GameTestHelper helper, BlockPos at) {
        return helper.getLevel().getEntitiesOfClass(VehiclePart.class, new AABB(at).inflate(32));
    }

    private static void strikeAmmunition(GameTestHelper helper, AbstractVehicle v) {
        HullComponents pools = v.hullComponents();
        for (int i = 0; i < pools.size(); i++) {
            if (pools.kind(i) == ComponentKind.AMMO) {
                pools.hurt(pools.id(i), pools.maxHealth(i));
            }
        }
        v.hurt(helper.getLevel().damageSources().generic(), 1);
    }

    private static void airframe(GameTestHelper helper, int lane, ResourceLocation id) {
        TestLanes.run(helper, lane, 24, 48, id, (seq, vehicle) -> seq
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    for (VehicleSystems.Cell cell : VehicleSystems.cells(v)) {
                        cell.members().forEach(m -> m.setHealth(0));
                    }
                    v.hurt(helper.getLevel().damageSources().generic(), 1);
                    helper.assertTrue(v.isDestroyed(), id + " survived the kill");
                    v.hurt(helper.getLevel().damageSources().generic(), v.getMaxHealth() * 10);
                    helper.assertTrue(!v.isRemoved(), id + " removed before the client knows it was destroyed");
                })
                .thenIdle(GONE)
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    helper.assertTrue(v.isRemoved(), id + " wreck still in the level");
                    int parts = helper.getLevel().getEntitiesOfClass(VehiclePart.class, new AABB(v.blockPosition()).inflate(24)).size();
                    helper.assertTrue(parts == 0, id + " left " + parts + " parts");
                }), at -> {});
    }

    private static void groundWreck(GameTestHelper helper, int lane, ResourceLocation id) {
        groundWreck(helper, lane, id, 0, false, SLIDE);
    }

    /**
     * Killed through {@code hurt} at {@link #KILL_SPEED} forwards; posed first ({@code roll} deg, raised clear of the
     * floor, or high-centred on a ridge) and settled; mu 0.5 drag => {@code v^2 / 2 mu g} ~ 3.7 blocks; frictionless => off the floor.
     */
    private static void groundWreck(GameTestHelper helper, int lane, ResourceLocation id, float roll, boolean ridge,
                                    double limit) {
        Vec3[] killedAt = new Vec3[1];
        TestLanes.run(helper, lane, 12, 16, id, (seq, vehicle) -> seq
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    if (ridge) {
                        BlockPos under = v.blockPosition().below();
                        for (int z = -RIDGE; z <= RIDGE; z++) {
                            helper.getLevel().setBlockAndUpdate(under.offset(0, 1, z), Blocks.STONE.defaultBlockState());
                        }
                    }
                    double lift = roll == 0 ? (ridge ? 1.2 : 0) : v.getBbHeight() + 0.5;
                    v.setPos(v.getX(), v.getY() + lift, v.getZ() - 10);
                    v.setZRot(roll);
                    v.updateOBBs();
                })
                .thenIdle(roll == 0 && !ridge ? 0 : POSE_SETTLE)
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    killedAt[0] = v.position();
                    v.setDeltaMovement(0, 0, KILL_SPEED);
                    for (VehicleSystems.Cell cell : VehicleSystems.cells(v)) {
                        cell.members().forEach(m -> m.setHealth(0));
                    }
                    v.hurt(helper.getLevel().damageSources().generic(), 1);
                    helper.assertTrue(v.isDestroyed(), id + " survived the kill");
                })
                .thenIdle(REST)
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    Vec3 slid = v.position().subtract(killedAt[0]);
                    String state = String.format(Locale.ROOT, "%s (roll %.0f%s) slid %.2f (x %.2f z %.2f), speed %.3f, yaw %.1f, roll %.1f",
                            id, roll, ridge ? ", ridge" : "", slid.horizontalDistance(), slid.x, slid.z, v.getDeltaMovement().horizontalDistance(),
                            Mth.wrapDegrees(v.getYRot()), Mth.wrapDegrees(v.getZRot()));
                    CombinedAssault.LOGGER.info("[wreck] {}", state);
                    helper.assertTrue(v.getDeltaMovement().horizontalDistance() < 0.01, "wreck still sliding: " + state);
                    helper.assertTrue(slid.horizontalDistance() < limit, "wreck slid: " + state);
                }), at -> {
            helper.getLevel().getEntitiesOfClass(VehiclePart.class, new AABB(at).inflate(24))
                    .forEach(VehiclePart::discard);
            for (int z = -RIDGE; z <= RIDGE; z++) {
                helper.getLevel().setBlockAndUpdate(at.offset(0, 1, z), Blocks.AIR.defaultBlockState());
            }
        });
    }

    /** Damage follows the speed taken on: none at walking pace, survivable at 8 m/s, fatal at 14. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 700)
    public static void damageFollowsTheSpeedTheVictimTakesOn(GameTestHelper helper) {
        float[] lost = new float[3];
        double[] speeds = {2.5, 8, 14};
        TestLanes.run(helper, -4600, 8, 8, CombinedAssault.modLocation("humvee"), (seq, truck) -> seq.thenExecute(() -> {
            for (int i = 0; i < speeds.length; i++) {
                LivingEntity husk = helper.spawnWithNoFreeWill(EntityType.HUSK, BlockPos.ZERO);
                husk.setPos(truck.get().position().add(0, 0, 5));
                truck.get().setDeltaMovement(new Vec3(0, 0, speeds[i] / 20));
                truck.get().impact(husk);
                lost[i] = husk.getMaxHealth() - husk.getHealth();
                husk.discard();
            }
            truck.get().setDeltaMovement(Vec3.ZERO);
            String read = String.format(Locale.ROOT, "lost %.1f, %.1f, %.1f", lost[0], lost[1], lost[2]);
            helper.assertTrue(lost[0] == 0 && lost[1] > 4 && lost[1] < 14 && lost[2] >= 18, read);
        }), at -> {
        });
    }

    /** A humvee rolled into a standing player: floored, thrown clear ahead, not left inside the hull. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void aRollingHullFloorsAPlayerAndPushesThemAhead(GameTestHelper helper) {
        FakePlayer[] p = new FakePlayer[1];
        double[] start = new double[2], inside = new double[1];
        boolean[] down = new boolean[1];
        int[] left = {30};
        TestLanes.run(helper, -4680, 6, 24, CombinedAssault.modLocation("humvee"), (seq, truck) -> seq.thenExecute(() -> {
            AbstractVehicle t = truck.get();
            p[0] = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "run-over"));
            p[0].setPos(t.getX(), t.getY(), t.getBoundingBox().maxZ + 1.0);
            p[0].setOnGround(true);
            p[0].getAbilities().invulnerable = false;
            helper.getLevel().addFreshEntity(p[0]);
            start[0] = p[0].getZ();
            start[1] = t.getZ();
        }).thenWaitUntil(() -> {
            AbstractVehicle t = truck.get();
            t.holdAwake();
            t.setDeltaMovement(new Vec3(0, t.getDeltaMovement().y, 0.3));
            // A FakePlayer never ticks: its own pushEntities would do this.
            if (t.getBoundingBox().intersects(p[0].getBoundingBox())) {
                t.push(p[0]);
            }
            down[0] |= Ragdolls.velocity(p[0]) != null;
            if (down[0]) {
                inside[0] = Math.max(inside[0], t.getBoundingBox().maxZ - p[0].getZ());
            }
            helper.assertTrue(--left[0] <= 0, "driving");
        }).thenExecute(() -> {
            String read = String.format(Locale.ROOT, "truck moved %.1f, down %s, moved %.1f, deepest %.2f inside the bounds",
                    truck.get().getZ() - start[1], down[0],
                    p[0].getZ() - start[0], inside[0]);
            CombinedAssault.LOGGER.info("run over: {}", read);
            truck.get().setDeltaMovement(Vec3.ZERO);
            p[0].discard();
            helper.assertTrue(down[0] && p[0].getZ() - start[0] > 2.0 && inside[0] < 1.0, read);
        }), at -> {
        });
    }

    /** A wreck lying still solves on the heartbeat only. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void aStillWreckRests(GameTestHelper helper) {
        TestLanes.run(helper, -8300, 12, 16, CombinedAssault.modLocation("m1a2"), (seq, vehicle) -> seq
                .thenExecute(() -> {
                    AbstractVehicle v = vehicle.get();
                    VehicleSystems.cells(v).forEach(cell -> cell.members().forEach(m -> m.setHealth(0)));
                    v.hurt(helper.getLevel().damageSources().generic(), 1);
                })
                .thenWaitUntil(() -> helper.assertTrue(vehicle.get().isDestroyed() && vehicle.get().resting(),
                        "destroyed " + vehicle.get().isDestroyed() + ", awake at " + vehicle.get().getDeltaMovement())), at -> {
        });
    }

    /** Sunk across a step: lies along it and rests, instead of being levelled against its contacts for ever. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void aTankSunkAcrossAStepLiesAlongItAndRests(GameTestHelper helper) {
        TestLanes.run(helper, -8400, 8, 10, CombinedAssault.modLocation("m1a2"), (seq, vehicle) -> seq.thenExecute(() -> {
            AbstractVehicle v = vehicle.get();
            BlockPos at = BlockPos.containing(v.getX(), v.getY() - 0.5, v.getZ());
            v.setPos(v.getX(), v.getY() + 2.5, v.getZ());
            v.holdAwake();
            pool(helper, at, Blocks.STONE, Blocks.WATER);
        }).thenIdle(40).thenWaitUntil(() -> {
            AbstractVehicle v = vehicle.get();
            helper.assertTrue(v.isInWater() && v.resting() && Math.abs(v.getXRot()) > 3, String.format(Locale.ROOT,
                    "in water %s, resting %s, pitch %.2f, v %s", v.isInWater(), v.resting(), v.getXRot(), v.getDeltaMovement()));
        }), at -> pool(helper, at, Blocks.AIR, Blocks.AIR));
    }

    /** Walled basin 17 x 21, 6 deep; its +Z half one block higher. */
    private static void pool(GameTestHelper helper, BlockPos floor, Block solid, Block fill) {
        for (int y = 1; y <= 6; y++) {
            for (int x = -8; x <= 8; x++) {
                for (int z = -10; z <= 10; z++) {
                    boolean wall = Math.abs(x) == 8 || Math.abs(z) == 10 || y == 1 && z > 0;
                    helper.getLevel().setBlock(floor.offset(x, y, z), (wall ? solid : fill).defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }
}

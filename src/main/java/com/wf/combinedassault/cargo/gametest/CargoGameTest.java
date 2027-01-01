package com.wf.combinedassault.cargo.gametest;

import org.joml.Vector3f;
import com.wf.combinedassault.walker.LegUnit;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.walker.WalkerVehicle;
import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.FixedWingVehicle;
import com.wf.combinedassault.cargo.CargoContent;
import com.wf.combinedassault.cargo.CargoParachuteItem;
import com.wf.combinedassault.cargo.CargoWinch;
import com.wf.combinedassault.cargo.VehicleParachute;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.tow.CraneHook;
import com.wf.combinedassault.tow.HitchInfo;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowMode;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.probe.api.ProbeJobs;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Holds (C-5, CH-47): stow on close, persistence, unload, close veto; airdrop by parachute, hard landing, sling.
 * Own lanes, stone pads.
 */
@PrefixGameTestTemplate(false)
public class CargoGameTest {

    private static final String TEMPLATE = "empty";
    /** Clear of every other lane (settle 1400, climb 2000, physics 12000). */
    private static final int LANE_Z = 4000;
    private static final int LANE_PITCH = 160;
    /** PAD_X covers the sling carry (12) + rope (8) + load: past the forced chunks a load stops ticking. */
    private static final int PAD_X = 32, PAD_FRONT = 16, PAD_BACK = 70;
    /** Hold floor top (C-5 frame) + clearance. */
    private static final double FLOOR = 2.6;
    /** Sling carry speed, blocks/tick (6 m/s). */
    private static final double CARRY = 0.3;
    /** C-5 airdrop speed, blocks/tick (50 m/s). */
    private static final double FLIGHT = 2.5;
    /** Stone + forced chunks past the pad front, blocks: a flight-speed drop lands well ahead. */
    private static final int RUNWAY = 220;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aHoldStowsAndUnloadsAVehicle(GameTestHelper helper) {
        stowAndUnload(helper, 0, "c5", "humvee", new Vec3(0, FLOOR, -10));
    }

    /** Drive-in load (ca_c5_load): a 65 t tank fits the bay and stows. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aGalaxyStowsAndUnloadsAMerkava(GameTestHelper helper) {
        stowAndUnload(helper, 6, "c5", "merkava", new Vec3(0, FLOOR, -10));
    }

    /** Ramp hold: humvee drives up the ramp itself. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aChinookStowsAndUnloadsAHumvee(GameTestHelper helper) {
        stowAndUnload(helper, 5, "ch47", "humvee", new Vec3(0, 0.3, -21), -6.8);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aHerculesStowsAndUnloadsAHumvee(GameTestHelper helper) {
        stowAndUnload(helper, 8, "c130j", "humvee", new Vec3(0, 0.3, -15), -1.5);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aLowLoaderStowsAFoldedBiped(GameTestHelper helper) {
        stowAndUnload(helper, 12, "m172", "walker_biped", new Vec3(0, 1.1, -5.5));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aGalaxyStowsAFoldedQuad(GameTestHelper helper) {
        stowAndUnload(helper, 13, "c5", "walker_quad", new Vec3(0, 2.28, -16));
    }

    /** Steps over the deckhouses; without a driver its feet come in between them. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 1400)
    public static void aSpiderBoardsAHovercraftAndFolds(GameTestHelper helper) {
        Lane lane = new Lane(helper, 18);
        AbstractVehicle[] craft = new AbstractVehicle[1];
        WalkerVehicle[] spider = new WalkerVehicle[1];
        double[] worst = new double[1];
        int[] tick = {0};
        lane.ready()
                .thenExecute(() -> craft[0] = lane.spawn("lcac", new Vec3(0, 0, -24)))
                .thenIdle(60)
                .thenExecute(() -> {
                    for (PartUnit<?> part : craft[0].getPartUnits()) {
                        if (part.getId().equals("ramp_bow")) {
                            ((SwitchableUnit<?>) part).setOn(true);
                        }
                    }
                    spider[0] = (WalkerVehicle) lane.spawn("walker_spider", new Vec3(0, 0.5, 5));
                    spider[0].setYRot(180);
                    spider[0].setEnergy(spider[0].energyInfo.capacityUnits());
                    spider[0].toggleEngine(true);
                    spider[0].setPower(100);
                    spider[0].autopilotControl = true;
                })
                .thenIdle(80)
                .thenExecuteFor(500, () -> {
                    WalkerVehicle w = spider[0];
                    boolean aboard = w.getZ() - craft[0].getZ() < 1;
                    w.controlUnit.forward = !aboard && w.autopilotControl;
                    if (aboard && w.getForwardSpeed() == 0) {
                        w.autopilotControl = false;
                    }
                    worst[0] = Math.max(worst[0], Math.max(Math.abs(w.getXRot()), Math.abs(w.getZRot())));
                    if (tick[0]++ % 25 == 0) {
                        Vec3 at = w.position().subtract(craft[0].position());
                        CombinedAssault.LOGGER.info(String.format(Locale.ROOT, "[cargo] spider t%d at %.2f %.2f %.2f tilt %.1f, craft y %.2f pitch %.1f roll %.1f",
                                tick[0], at.x, at.y, at.z, worst[0], craft[0].getY() - lane.floorY, craft[0].getXRot(), craft[0].getZRot()));
                    }
                })
                .thenExecute(() -> {
                    WalkerVehicle w = spider[0];
                    StringBuilder feet = new StringBuilder();
                    boolean inside = true;
                    for (PartUnit<?> part : w.getPartUnits()) {
                        if (part instanceof LegUnit) {
                            for (VehicleCubeOBB piece : part.getPartCubeOBBs()) {
                                Vector3f at = piece.obb().centerVec().toVector3f();
                                double x = at.x - craft[0].getX(), y = at.y - craft[0].getY(), z = at.z - craft[0].getZ();
                                feet.append(String.format(Locale.ROOT, " %s %.1f %.1f %.1f", part.getId(), x, y, z));
                                inside &= Math.abs(x) < 4.12 && y > 2 && y < 3.6;
                            }
                        }
                    }
                    Vec3 at = w.position().subtract(craft[0].position());
                    CombinedAssault.LOGGER.info("[cargo] spider feet{}", feet);
                    lane.check(at.z < 2 && inside && worst[0] < 20 && !w.isDestroyed(), "spider at " + at + " tilt " + worst[0] + feet);
                })
                .thenExecute(lane::close)
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aSurvivalChuteTakesTimeToFitAndRemoveCreativeIsAtOnce(GameTestHelper helper) {
        AbstractVehicle truck = TestLanes.spawn(helper, CombinedAssault.modLocation("humvee"), helper.absoluteVec(new Vec3(2.5, 2, 1.5)));
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "rigger"));
        helper.getLevel().addFreshEntity(player);
        // Beside or above: arena barrier between => no probe sight.
        player.setPos(truck.position());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(CargoContent.CARGO_PARACHUTE.get(), 2));
        try {
            chute(truck, player);
            helper.assertTrue(ProbeJobs.busy(player) && !truck.parachute().fitted(), "survival click must only start the fitting");
            chute(truck, player);
            helper.assertTrue(ProbeJobs.busy(player), "second click stopped the fitting");
            finish(player);
            helper.assertTrue(truck.parachute().fitted() && player.getMainHandItem().getCount() == 1, "fitted, one used");
            player.setShiftKeyDown(true);
            chute(truck, player);
            helper.assertTrue(truck.parachute().fitted(), "taken off at once");
            finish(player);
            helper.assertTrue(!truck.parachute().fitted() && player.getInventory().countItem(CargoContent.CARGO_PARACHUTE.get()) == 2,
                    "removed, one back");
            player.setShiftKeyDown(false);
            player.getAbilities().instabuild = true;
            chute(truck, player);
            helper.assertTrue(!ProbeJobs.busy(player) && truck.parachute().fitted(), "creative fitting must be instant");
            helper.succeed();
        } finally {
            truck.discard();
            player.discard();
        }
    }

    private static void chute(AbstractVehicle truck, FakePlayer player) {
        CargoParachuteItem.tryFit(truck, player, player.getMainHandItem());
    }

    private static void finish(FakePlayer player) {
        for (int i = 0; i < 200 && ProbeJobs.busy(player); i++) {
            ProbeJobs.tickAll();
        }
    }

    /** Not through the floor, onto the ground under the carrier. */
    private static void checkSoles(Lane lane, AbstractVehicle carrier, AbstractVehicle cargo, double floor) {
        for (PartUnit<?> part : cargo.getPartUnits()) {
            if (!(part instanceof LegUnit)) {
                continue;
            }
            for (VehicleCubeOBB piece : part.getPartCubeOBBs()) {
                double sole = Double.MAX_VALUE;
                for (Vector3f corner : piece.obb().getVertices()) {
                    sole = Math.min(sole, corner.y - carrier.getY());
                }
                lane.check(Math.abs(sole - floor) < 0.2, String.format(Locale.ROOT, "%s sole at %.2f, floor %.2f", part.getId(), sole, floor));
            }
        }
    }

    /** Walking pace; brakes once inside. */
    private static void driveIn(AbstractVehicle carrier, AbstractVehicle cargo, double driveTo) {
        boolean inside = cargo.getZ() - carrier.getZ() > driveTo;
        cargo.autopilotControl = true;
        cargo.controlUnit.forward = !inside && cargo.getDeltaMovement().horizontalDistance() < 0.22;
        cargo.controlUnit.backward = inside && cargo.getDeltaMovement().z > 0.02;
    }

    private static void stowAndUnload(GameTestHelper helper, int index, String carrierId, String cargoId, Vec3 parking) {
        stowAndUnload(helper, index, carrierId, cargoId, parking, Double.NaN);
    }

    /** {@code driveTo}: cargo starts at {@code from} and drives in up to this z of the carrier; NaN = it is put down there. */
    private static void stowAndUnload(GameTestHelper helper, int index, String carrierId, String cargoId, Vec3 from, double driveTo) {
        boolean driven = !Double.isNaN(driveTo);
        Lane lane = new Lane(helper, index);
        AbstractVehicle[] carrier = new AbstractVehicle[1];
        AbstractVehicle[] cargo = new AbstractVehicle[1];
        UUID[] id = new UUID[1];
        Vec3[] local = new Vec3[1];
        float[] before = new float[3];
        lane.ready()
                .thenExecute(() -> carrier[0] = lane.spawn(carrierId, Vec3.ZERO))
                .thenIdle(40)
                .thenExecute(() -> doors(carrier[0]).setOn(true))
                .thenIdle(60)
                .thenExecute(() -> {
                    cargo[0] = lane.spawnIn(carrier[0], cargoId, from);
                    if (driven) {
                        cargo[0].setEnergy(cargo[0].energyInfo.capacityUnits());
                        cargo[0].toggleEngine(true);
                        cargo[0].setPower(100);
                    }
                })
                .thenExecuteFor(driven ? 270 : 60, () -> {
                    if (driven) {
                        driveIn(carrier[0], cargo[0], driveTo);
                    }
                })
                .thenExecute(() -> {
                    id[0] = cargo[0].getUUID();
                    local[0] = cargo[0].position().subtract(carrier[0].position());
                    lane.check(!driven || local[0].z > driveTo - 1, cargoId + " did not get up the ramp: " + local[0]);
                    checkSoles(lane, carrier[0], cargo[0], from.y);
                    before[0] = cargo[0].getHealth();
                    before[1] = carrier[0].physicsEngine.mass;
                    before[2] = cargo[0].physicsEngine.mass;
                    lane.check(carrier[0].cargoHold().mayClose(doors(carrier[0]), null), "closing refused with a parked " + cargoId + " in the bay at " + local[0]);
                    doors(carrier[0]).setOn(false);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    lane.check(cargo[0].isRemoved() && lane.level.getEntity(id[0]) == null, cargoId + " still in the world after stowing at " + local[0]);
                    lane.check(Math.abs(carrier[0].physicsEngine.mass - before[1] - before[2]) < 1, String.format(Locale.ROOT,
                            "carrier mass %.0f, expected %.0f + %.0f", carrier[0].physicsEngine.mass, before[1], before[2]));
                    CompoundTag saved = new CompoundTag();
                    carrier[0].saveWithoutId(saved);
                    AbstractVehicle copy = (AbstractVehicle) carrier[0].getType().create(lane.level);
                    copy.load(saved);
                    lane.check(copy.cargoHold() != null && Math.abs(copy.cargoHold().mass() - before[2]) < 1,
                            "stowed " + cargoId + " lost in a save round trip");
                    copy.discard();
                    doors(carrier[0]).setOn(true);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    AbstractVehicle back = lane.level.getEntity(id[0]) instanceof AbstractVehicle v ? v : null;
                    lane.check(back != null, cargoId + " not unloaded with the doors open on the ground");
                    Vec3 drift = back.position().subtract(carrier[0].position()).subtract(local[0]);
                    // Legs stand up, then fold again.
                    double rise = back instanceof WalkerVehicle ? 0.5 : 0.1;
                    lane.check(drift.horizontalDistance() < 0.1 && Math.abs(drift.y) < rise, "unloaded " + drift.length() + " from its stowed pose");
                    lane.check(back.getHealth() == before[0], "health " + back.getHealth() + " != " + before[0]);
                    lane.check(carrier[0].cargoHold().isEmpty(), "hold not empty after unloading");
                })
                .thenExecute(lane::close)
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void anOccupiedVehicleKeepsTheHoldOpen(GameTestHelper helper) {
        Lane lane = new Lane(helper, 1);
        AbstractVehicle[] carrier = new AbstractVehicle[1];
        AbstractVehicle[] humvee = new AbstractVehicle[1];
        lane.ready()
                .thenExecute(() -> carrier[0] = lane.spawn("c5", Vec3.ZERO))
                .thenIdle(40)
                .thenExecute(() -> doors(carrier[0]).setOn(true))
                .thenIdle(60)
                .thenExecute(() -> humvee[0] = lane.spawnIn(carrier[0], "humvee", new Vec3(0, FLOOR, -10)))
                .thenIdle(40)
                .thenExecute(() -> {
                    ArmorStand rider = new ArmorStand(EntityType.ARMOR_STAND, lane.level);
                    rider.setPos(humvee[0].position());
                    lane.level.addFreshEntity(rider);
                    lane.check(rider.startRiding(humvee[0], true), "armour stand would not board");
                    lane.check(!carrier[0].cargoHold().mayClose(doors(carrier[0]), null), "hold closable over an occupied vehicle");
                    rider.stopRiding();
                    rider.discard();
                    lane.check(carrier[0].cargoHold().mayClose(doors(carrier[0]), null), "hold still refused once empty");
                })
                .thenExecute(lane::close)
                .thenSucceed();
    }

    /** Pinned in the air, doors open: the chuted humvee leaves and lands slowly; the rearmost, unchuted, stays. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void anAirdropLeavesOnlyWithAParachute(GameTestHelper helper) {
        Lane lane = new Lane(helper, 2);
        AbstractVehicle[] carrier = new AbstractVehicle[1];
        Vec3[] pinned = new Vec3[1];
        AbstractVehicle[] cargo = new AbstractVehicle[2];
        UUID[] chuted = new UUID[1];
        float[] health = new float[1];
        List<String> trace = new ArrayList<>();
        double[] peakFall = new double[1];
        boolean[] opened = new boolean[1];
        var sequence = lane.ready()
                .thenExecute(() -> {
                    carrier[0] = lane.spawn("c5", new Vec3(0, 40, 0));
                    pinned[0] = carrier[0].position();
                    doors(carrier[0]).setOn(true);
                })
                .thenExecuteFor(60, () -> pin(carrier[0], pinned[0]))
                .thenExecute(() -> {
                    cargo[0] = lane.spawnIn(carrier[0], "humvee", new Vec3(0, FLOOR, -8));
                    cargo[1] = lane.spawnIn(carrier[0], "humvee", new Vec3(0, FLOOR, -24));
                    cargo[0].parachute().setFitted(true);
                    chuted[0] = cargo[0].getUUID();
                    health[0] = cargo[0].getHealth();
                })
                .thenExecuteFor(60, () -> pin(carrier[0], pinned[0]))
                .thenExecute(() -> {
                    lane.check(carrier[0].cargoHold().mayClose(doors(carrier[0]), null), "hold refused two parked humvees");
                    doors(carrier[0]).setOn(false);
                })
                .thenExecuteFor(5, () -> pin(carrier[0], pinned[0]))
                .thenExecute(() -> {
                    lane.check(cargo[0].isRemoved() && cargo[1].isRemoved(), "both humvees should be stowed");
                    doors(carrier[0]).setOn(true);
                })
                .thenExecuteFor(400, () -> {
                    pin(carrier[0], pinned[0]);
                    if (lane.level.getEntity(chuted[0]) instanceof AbstractVehicle dropped) {
                        opened[0] |= dropped.parachuteDeployed();
                        if (!dropped.onGround()) {
                            peakFall[0] = Math.max(peakFall[0], -dropped.getDeltaMovement().y);
                        }
                        trace.add(String.format(Locale.ROOT, "y%.1f vy%.2f %s", dropped.getY() - lane.floorY,
                                dropped.getDeltaMovement().y, dropped.parachuteDeployed() ? "C" : "-"));
                    }
                });
        sequence.thenExecute(() -> {
            AbstractVehicle dropped = lane.level.getEntity(chuted[0]) instanceof AbstractVehicle v ? v : null;
            lane.check(dropped != null, "chuted humvee never left the hold");
            String report = String.format(Locale.ROOT, "[airdrop] opened %s, ground %s, health %.1f -> %.1f, hold %.0f kg; %s",
                    opened[0], dropped.onGround(), health[0], dropped.getHealth(), carrier[0].cargoHold().mass(),
                    String.join(" ", trace.subList(Math.max(0, trace.size() - 60), trace.size())));
            CombinedAssault.LOGGER.info(report);
            lane.check(opened[0], "canopy never opened; " + report);
            lane.check(dropped.onGround(), "not down after 400 ticks; " + report);
            lane.check(!dropped.parachute().fitted(), "chute not spent on landing; " + report);
            lane.check(dropped.getHealth() >= health[0] * 0.99f, "hurt under canopy; " + report);
            lane.check(Math.abs(carrier[0].cargoHold().mass() - cargo[1].physicsEngine.mass) < 1, "unchuted humvee left the aircraft; " + report);
        }).thenExecute(lane::close).thenSucceed();
    }

    /**
     * Carrier driven along +Z at {@link #FLIGHT} (pose set each tick), doors opened in flight: the chuted humvee
     * leaves at the carrier's speed, the canopy opens and bleeds it, it lands ahead of the exit point unhurt.
     */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void anAirdropAtFlightSpeedLandsUnhurt(GameTestHelper helper) {
        Lane lane = new Lane(helper, 7);
        lane.runway(true);
        AbstractVehicle[] carrier = new AbstractVehicle[1];
        Vec3[] at = new Vec3[1];
        UUID[] chuted = new UUID[1];
        float[] health = new float[1];
        Vec3[] exit = new Vec3[1];
        double[] exitSpeed = new double[1];
        boolean[] opened = new boolean[1];
        List<String> trace = new ArrayList<>();
        Runnable fly = () -> {
            at[0] = at[0].add(0, 0, FLIGHT);
            carrier[0].setPos(at[0]);
            carrier[0].setDeltaMovement(new Vec3(0, 0, FLIGHT));
        };
        var sequence = lane.ready()
                .thenExecute(() -> {
                    carrier[0] = lane.spawn("c5", new Vec3(0, 40, -PAD_BACK + 20));
                    at[0] = carrier[0].position();
                    doors(carrier[0]).setOn(true);
                })
                .thenExecuteFor(40, () -> pin(carrier[0], at[0]))
                .thenExecute(() -> {
                    AbstractVehicle humvee = lane.spawnIn(carrier[0], "humvee", new Vec3(0, FLOOR, -8));
                    humvee.parachute().setFitted(true);
                    chuted[0] = humvee.getUUID();
                    health[0] = humvee.getHealth();
                })
                .thenExecuteFor(60, () -> pin(carrier[0], at[0]))
                .thenExecute(() -> doors(carrier[0]).setOn(false))
                .thenExecuteFor(5, () -> pin(carrier[0], at[0]))
                .thenExecute(() -> lane.check(carrier[0].cargoHold().mass() > 0, "humvee not stowed"))
                .thenExecuteFor(10, fly)
                .thenExecute(() -> doors(carrier[0]).setOn(true))
                .thenExecuteFor(400, () -> {
                    if (carrier[0].getZ() < lane.centre.getZ() + RUNWAY - 40) {
                        fly.run();
                    } else if (!carrier[0].isRemoved()) {
                        carrier[0].discard();
                    }
                    if (lane.level.getEntity(chuted[0]) instanceof AbstractVehicle dropped) {
                        if (exit[0] == null) {
                            exit[0] = dropped.position();
                            exitSpeed[0] = dropped.getDeltaMovement().horizontalDistance();
                        }
                        opened[0] |= dropped.parachuteDeployed();
                        trace.add(String.format(Locale.ROOT, "y%.1f z%.1f vz%.2f %s", dropped.getY() - lane.floorY,
                                dropped.getZ() - lane.centre.getZ(), dropped.getDeltaMovement().z,
                                dropped.parachuteDeployed() ? "C" : "-"));
                    }
                });
        sequence.thenExecute(() -> {
            AbstractVehicle dropped = lane.level.getEntity(chuted[0]) instanceof AbstractVehicle v ? v : null;
            lane.check(dropped != null && exit[0] != null, "chuted humvee never left the hold");
            double carried = dropped.getZ() - exit[0].z;
            String report = String.format(Locale.ROOT, "[airdrop flight] exit speed %.2f b/t, carried %.1f, opened %s,"
                            + " ground %s, health %.1f -> %.1f; %s", exitSpeed[0], carried, opened[0], dropped.onGround(),
                    health[0], dropped.getHealth(), String.join(" ", trace.subList(0, Math.min(40, trace.size()))));
            CombinedAssault.LOGGER.info(report);
            lane.check(exitSpeed[0] > FLIGHT * 0.8, "left slower than the carrier; " + report);
            lane.check(opened[0], "canopy never opened; " + report);
            lane.check(dropped.onGround(), "not down; " + report);
            lane.check(carried > 5, "no forward carry; " + report);
            lane.check(dropped.getHealth() >= health[0] * 0.99f, "hurt; " + report);
        }).thenExecute(() -> lane.runway(false)).thenExecute(lane::close).thenSucceed();
    }

    /** Same 40-block fall: free => hurt; under canopy => unhurt. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aHardLandingHurtsAndAParachuteDoesNot(GameTestHelper helper) {
        Lane lane = new Lane(helper, 3);
        AbstractVehicle[] pair = new AbstractVehicle[2];
        float[] start = new float[2];
        double[] peak = new double[2];
        lane.ready().thenExecute(() -> {
            pair[0] = lane.spawn("humvee", new Vec3(-6, 40, 0));
            pair[1] = lane.spawn("humvee", new Vec3(6, 40, 0));
            pair[1].parachute().setFitted(true);
            start[0] = pair[0].getHealth();
            start[1] = pair[1].getHealth();
        }).thenExecuteFor(300, () -> {
            AbstractVehicle free = pair[0], chuted = pair[1];
            peak[0] = Math.max(peak[0], -free.getDeltaMovement().y);
            peak[1] = Math.max(peak[1], chuted.parachuteDeployed() ? -chuted.getDeltaMovement().y : 0);
        }).thenExecute(() -> {
            AbstractVehicle free = pair[0], chuted = pair[1];
            String report = String.format(Locale.ROOT,
                    "[hard landing] free %.1f -> %.1f (peak %.2f b/t); chuted %.1f -> %.1f (canopy peak %.2f b/t, terminal %.2f)",
                    start[0], free.getHealth(), peak[0], start[1], chuted.getHealth(), peak[1], VehicleParachute.TERMINAL);
            CombinedAssault.LOGGER.info(report);
            lane.check((free.isDestroyed() || free.onGround()) && chuted.onGround(), "not down; " + report);
            lane.check(free.isDestroyed() || free.getHealth() < start[0] * 0.9f, "free fall barely hurt; " + report);
            lane.check(chuted.getHealth() >= start[1] * 0.99f, "hurt under canopy; " + report);
        }).thenExecute(lane::close).thenSucceed();
    }

    /** Pinned hook: load lifted clear, hangs within the sling, carried sideways, swing damps; released => falls. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 800)
    public static void aHelicopterLiftsASlungHumvee(GameTestHelper helper) {
        sling(helper, 4, "mh60l", new Vec3(0, 8, 0), "humvee");
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 800)
    public static void aChinookLiftsASlungBiped(GameTestHelper helper) {
        sling(helper, 15, "ch47", new Vec3(0, 10, 5.9), "walker_biped");
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 800)
    public static void aChinookLiftsASlungQuad(GameTestHelper helper) {
        sling(helper, 16, "ch47", new Vec3(0, 9, 6), "walker_quad");
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 800)
    public static void aHueyLiftsASlungZodiac(GameTestHelper helper) {
        sling(helper, 17, "uh1d", new Vec3(0, 6, 0), "zodiac");
    }

    private static void sling(GameTestHelper helper, int index, String aircraft, Vec3 above, String load) {
        Lane lane = new Lane(helper, index);
        AbstractVehicle[] pair = new AbstractVehicle[2];
        Vec3[] hover = new Vec3[1];
        double[] hung = new double[3];
        lane.ready()
                .thenExecute(() -> {
                    pair[1] = lane.spawn(load, Vec3.ZERO);
                    pair[0] = lane.spawn(aircraft, above);
                    hover[0] = pair[0].position();
                })
                .thenExecuteFor(40, () -> pin(pair[0], hover[0]))
                .thenExecute(() -> {
                    HitchInfo hook = pair[0].towing.hitch("cargo_hook");
                    lane.check(hook != null, aircraft + " has no cargo hook");
                    TowLinks.Refusal refusal = TowLinks.check(pair[0], pair[1], hook, TowMode.SLING, true);
                    lane.check(refusal == TowLinks.Refusal.NONE, "sling refused: " + refusal + ", hook "
                            + TowLinks.hitchPoint(pair[0], hook).subtract(lane.centre.getX(), lane.floorY, lane.centre.getZ())
                            + ", eye " + TowLinks.attachPoint(pair[1], TowMode.SLING).subtract(lane.centre.getX(), lane.floorY, lane.centre.getZ()));
                    lane.check(TowLinks.couple(pair[0], pair[1], hook, TowMode.SLING), "sling not coupled");
                })
                .thenExecuteFor(60, () -> {
                    hover[0] = hover[0].add(0, 0.25, 0);
                    pin(pair[0], hover[0]);
                })
                .thenExecuteFor(40, () -> pin(pair[0], hover[0]))
                .thenExecute(() -> {
                    hung[0] = pair[1].getY() - lane.floorY;
                    hung[1] = TowLinks.hitchPoint(pair[0], pair[0].towing.hitch("cargo_hook"))
                            .distanceTo(TowLinks.attachPoint(pair[1], TowMode.SLING));
                })
                .thenExecuteFor(40, () -> {
                    hover[0] = hover[0].add(CARRY, 0, 0);
                    pin(pair[0], hover[0]);
                    pair[0].setDeltaMovement(CARRY, 0, 0);
                })
                .thenExecuteFor(160, () -> {
                    pin(pair[0], hover[0]);
                    hung[2] = Math.max(hung[2], Math.abs(pair[1].getX() - pair[0].getX()));
                })
                .thenExecute(() -> {
                    double settled = Math.abs(pair[1].getX() - pair[0].getX());
                    String report = String.format(Locale.ROOT, "[sling] " + load + " lifted to %.2f above the pad, rope %.2f (8), swing after stop %.2f, settled %.2f",
                            hung[0], hung[1], hung[2], settled);
                    CombinedAssault.LOGGER.info(report);
                    lane.check(hung[0] > 3 && !pair[1].onGround(), "not lifted; " + report);
                    lane.check(hung[1] < 8.3, "rope stretched; " + report);
                    lane.check(hung[2] < 6 && settled < 1.5, "load swing undamped; " + report);
                    lane.check(TowLinks.uncouple(pair[1]), "release failed");
                })
                .thenExecuteFor(120, () -> pin(pair[0], hover[0]))
                .thenExecute(() -> lane.check(pair[1].onGround(), "released load still in the air"))
                .thenExecute(lane::close)
                .thenSucceed();
    }

    private static final double SLING = 1.6;

    /** Hook from a moving point: refuses what is too heavy, lifts a humvee, stops without a lasting swing, sets it down unhurt. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void aCraneHookCarriesAHumvee(GameTestHelper helper) {
        Lane lane = new Lane(helper, 4);
        AbstractVehicle[] load = new AbstractVehicle[1];
        CraneHook[] hook = {new CraneHook(SLING)};
        Vec3[] from = new Vec3[1];
        double[] rope = {6}, seen = new double[4];
        float[] health = new float[1];
        double capacity = 40_000;
        Runnable hold = () -> {
            Vec3 pull = hook[0].tick(helper.getLevel(), from[0], rope[0], capacity);
            seen[2] = pull.y;
        };
        lane.ready()
                .thenExecute(() -> load[0] = lane.spawn("humvee", Vec3.ZERO))
                .thenIdle(40)
                .thenExecute(() -> {
                    Vec3 eye = TowLinks.attachPoint(load[0], TowMode.SLING);
                    from[0] = eye.add(0.4, rope[0] + SLING - 0.3, 0);
                    health[0] = load[0].getHealth();
                    hold.run();
                    lane.check(hook[0].pick(helper.getLevel(), 1000) == CraneHook.Refusal.TOO_HEAVY, "took more than it may");
                    CraneHook.Refusal refusal = hook[0].pick(helper.getLevel(), capacity);
                    lane.check(refusal == CraneHook.Refusal.NONE, "refused: " + refusal);
                    lane.check(new CraneHook(SLING).pick(helper.getLevel(), capacity) == CraneHook.Refusal.NOTHING, "a hook that hangs nowhere picked");
                })
                .thenExecuteFor(80, () -> {
                    rope[0] -= 0.05;
                    hold.run();
                })
                .thenExecuteFor(40, hold)
                .thenExecute(() -> {
                    seen[0] = load[0].getY() - lane.floorY;
                    lane.check(seen[0] > 2.5 && !load[0].onGround(), "not lifted: " + seen[0]);
                    double weight = load[0].physicsEngine.mass * 9.81;
                    lane.check(Math.abs(seen[2] + weight) < weight * 0.2, "pull " + seen[2] + " N, weight " + weight);
                    // reload of the owner
                    CompoundTag saved = hook[0].save();
                    hook[0].unload();
                    hook[0] = new CraneHook(SLING);
                    hook[0].load(saved);
                })
                .thenExecuteFor(40, () -> {
                    from[0] = from[0].add(0.12, 0, 0);
                    hold.run();
                })
                .thenExecuteFor(160, () -> {
                    hold.run();
                    seen[1] = Math.max(seen[1], load[0].position().subtract(from[0]).horizontalDistance());
                })
                .thenExecute(() -> {
                    seen[3] = load[0].position().subtract(from[0]).horizontalDistance();
                    CombinedAssault.LOGGER.info("[hook] lifted {}, swing {}, settled {}, tilt {}", seen[0], seen[1], seen[3], load[0].getXRot());
                    lane.check(hook[0].load() == load[0], "lost over the reload");
                    lane.check(seen[1] < 2.5 && seen[3] < 0.8, "swing " + seen[1] + ", settled " + seen[3]);
                })
                .thenExecuteFor(140, () -> {
                    rope[0] = Math.min(6.5, rope[0] + 0.05);
                    hold.run();
                })
                .thenExecute(() -> {
                    lane.check(load[0].onGround(), "not down");
                    lane.check(load[0].getHealth() == health[0], "hurt: " + health[0] + " -> " + load[0].getHealth());
                    hook[0].release();
                    lane.check(!hook[0].loaded(), "still on the hook");
                    hook[0] = new CraneHook(SLING, load[0]);
                    hold.run();
                    lane.check(hook[0].pick(helper.getLevel(), capacity) == CraneHook.Refusal.NOTHING, "picked its own carrier");
                })
                .thenExecute(lane::close)
                .thenSucceed();
    }

    /** Ground beside the C-47's cargo door, tail down. */
    private static final Vec3 AT_THE_DOOR = new Vec3(3.6, 0, -5.9);

    /** ZU-23: refused past a shut door, winched in, saved, held back by a blocked spot, winched out. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void aWinchTakesAGunThroughASideDoor(GameTestHelper helper) {
        Lane lane = new Lane(helper, 9);
        FakePlayer player = new FakePlayer(lane.level, new GameProfile(UUID.randomUUID(), "loadmaster"));
        AbstractVehicle[] pair = new AbstractVehicle[2];
        UUID[] id = new UUID[1];
        float[] mass = new float[2];
        BlockPos[] block = new BlockPos[1];
        lane.ready()
                .thenExecute(() -> {
                    pair[0] = lane.spawn("c47", Vec3.ZERO);
                    player.setPos(pair[0].position().add(4.5, 0, -10));
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    pair[1] = lane.spawn("zu23", AT_THE_DOOR);
                    id[0] = pair[1].getUUID();
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    mass[0] = pair[0].physicsEngine.mass;
                    mass[1] = pair[1].physicsEngine.mass;
                    lane.check(pair[0].cargoHold().winch().waiting() == pair[1], "gun at " + pair[1].position().subtract(pair[0].position()) + " not found at the door");
                    lane.check(!winch(player, pair[0], pair[1]), "winched through a shut door");
                    doors(pair[0]).setOn(true);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    lane.check(winch(player, pair[0], pair[1]), "winch would not start: " + pair[0].cargoHold().winch().loadRefusal(player, pair[1]));
                    lane.check(!pair[1].isRemoved(), "loaded at once in survival");
                    finish(player);
                    lane.check(pair[1].isRemoved(), "gun still outside after winching");
                    lane.check(pair[0].carriesStowed(), "hold not shown as taken");
                    lane.check(!pair[0].cargoHold().isEmpty() && Math.abs(pair[0].cargoHold().mass() - mass[1]) < 1, "hold carries " + pair[0].cargoHold().mass() + " kg");
                })
                .thenIdle(CargoWinch.SLIDE + 5)
                .thenExecute(() -> {
                    lane.check(Math.abs(pair[0].physicsEngine.mass - mass[0] - mass[1]) < 1, "aircraft weighs " + pair[0].physicsEngine.mass);
                    CompoundTag saved = new CompoundTag();
                    pair[0].saveWithoutId(saved);
                    AbstractVehicle copy = (AbstractVehicle) pair[0].getType().create(lane.level);
                    copy.load(saved);
                    lane.check(Math.abs(copy.cargoHold().mass() - mass[1]) < 1, "gun lost in a save round trip");
                    copy.discard();
                    block[0] = BlockPos.containing(pair[0].position().add(AT_THE_DOOR).add(0, 0.5, 0));
                    pillar(lane.level, block[0], Blocks.STONE);
                    lane.check(!winch(player, pair[0], null), "winched out into a wall");
                    pillar(lane.level, block[0], Blocks.AIR);
                    lane.check(winch(player, pair[0], null), "winch out would not start");
                    finish(player);
                    lane.check(!pair[0].cargoHold().mayClose(doors(pair[0]), null), "door closable while the gun is on its way");
                })
                .thenIdle(20)
                .thenExecute(() -> pillar(lane.level, block[0], Blocks.STONE))
                .thenIdle(CargoWinch.SLIDE)
                .thenExecute(() -> {
                    lane.check(lane.level.getEntity(id[0]) == null && !pair[0].cargoHold().isEmpty(), "gun set down inside a wall");
                    pillar(lane.level, block[0], Blocks.AIR);
                    lane.check(winch(player, pair[0], null), "winch out would not start again");
                    finish(player);
                })
                .thenIdle(CargoWinch.SLIDE + 40)
                .thenExecute(() -> {
                    AbstractVehicle back = lane.level.getEntity(id[0]) instanceof AbstractVehicle v ? v : null;
                    lane.check(back != null, "gun not set down");
                    Vec3 at = back.position().subtract(pair[0].position());
                    lane.check(at.multiply(1, 0, 1).distanceTo(AT_THE_DOOR.multiply(1, 0, 1)) < 0.6 && Math.abs(back.getY() - lane.floorY) < 0.3, "set down at " + at);
                    lane.check(pair[0].cargoHold().isEmpty() && !pair[0].carriesStowed(), "hold not empty");
                    lane.check(Math.abs(pair[0].physicsEngine.mass - mass[0]) < 1, "aircraft weighs " + pair[0].physicsEngine.mass);
                })
                .thenExecute(lane::close)
                .thenSucceed();
    }

    /** Too big, occupied and locked loads stay outside; a lost aircraft leaves its load beside it. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aWinchRefusesWhatDoesNotFitOrIsNotYours(GameTestHelper helper) {
        Lane lane = new Lane(helper, 10);
        FakePlayer player = new FakePlayer(lane.level, new GameProfile(UUID.randomUUID(), "loadmaster"));
        FakePlayer owner = new FakePlayer(lane.level, new GameProfile(UUID.randomUUID(), "owner"));
        AbstractVehicle[] set = new AbstractVehicle[3];
        UUID[] id = new UUID[1];
        lane.ready()
                .thenExecute(() -> {
                    set[0] = lane.spawn("c47", Vec3.ZERO);
                    player.setPos(set[0].position().add(4.5, 0, -10));
                    owner.setPos(player.position());
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    doors(set[0]).setOn(true);
                    set[1] = lane.spawn("humvee", AT_THE_DOOR);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    lane.check(set[0].cargoHold().winch().waiting() == set[1], "humvee not found at the door");
                    lane.check("too_big".equals(set[0].cargoHold().winch().loadRefusal(player, set[1])) && !winch(player, set[0], set[1]), "humvee taken");
                    set[1].discard();
                    set[2] = lane.spawn("zu23", AT_THE_DOOR);
                    id[0] = set[2].getUUID();
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    ArmorStand rider = new ArmorStand(EntityType.ARMOR_STAND, lane.level);
                    rider.setPos(set[2].position());
                    lane.level.addFreshEntity(rider);
                    lane.check(rider.startRiding(set[2], true), "armour stand would not board");
                    lane.check(!winch(player, set[0], set[2]), "occupied gun taken");
                    rider.stopRiding();
                    rider.discard();
                    VehicleLock.set(owner, set[2], VehicleLock.PLAYER);
                    lane.check(!winch(player, set[0], set[2]), "another player's locked gun taken");
                    lane.check(winch(owner, set[0], set[2]), "owner refused");
                    finish(owner);
                    lane.check(set[2].isRemoved(), "gun not loaded");
                })
                .thenIdle(CargoWinch.SLIDE + 5)
                .thenExecute(() -> {
                    set[0].cargoHold().releaseAll();
                    AbstractVehicle back = lane.level.getEntity(id[0]) instanceof AbstractVehicle v ? v : null;
                    lane.check(back != null && back.getX() - set[0].getX() > 2, "load of a lost aircraft not beside it");
                })
                .thenExecute(lane::close)
                .thenSucceed();
    }

    /** Full throttle from rest with the gun in the hold: airborne and climbing before the runway ends. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void aWinchedGunFliesOffAShortField(GameTestHelper helper) {
        Lane lane = new Lane(helper, 11);
        lane.runway(true);
        FakePlayer player = new FakePlayer(lane.level, new GameProfile(UUID.randomUUID(), "loadmaster"));
        player.getAbilities().instabuild = true;
        FixedWingVehicle[] plane = new FixedWingVehicle[1];
        AbstractVehicle[] gun = new AbstractVehicle[1];
        double[] run = new double[4];
        List<String> trace = new ArrayList<>();
        Vec3 start = new Vec3(0, 0, 20 - PAD_BACK);
        lane.ready()
                .thenExecute(() -> {
                    plane[0] = (FixedWingVehicle) lane.spawn("c47", start);
                    player.setPos(plane[0].position().add(4.5, 0, -10));
                    doors(plane[0]).setOn(true);
                })
                .thenIdle(100)
                .thenExecute(() -> gun[0] = lane.spawn("zu23", start.add(AT_THE_DOOR)))
                .thenIdle(40)
                .thenExecute(() -> {
                    winch(player, plane[0], gun[0]);
                    lane.check(gun[0].isRemoved(), "creative winch must load at once");
                })
                .thenIdle(CargoWinch.SLIDE + 5)
                .thenExecute(() -> {
                    doors(plane[0]).setOn(false);
                    plane[0].setEnergy(plane[0].energyInfo.capacityUnits());
                    plane[0].toggleEngine(true);
                    plane[0].setPower(100);
                    plane[0].setThrottleLevel(100);
                    plane[0].autopilotControl = true;
                    run[0] = plane[0].getZ();
                })
                .thenExecuteFor(400, () -> {
                    FixedWingVehicle v = plane[0];
                    if (v.isRemoved()) {
                        return;
                    }
                    double speed = v.getDeltaMovement().horizontalDistance();
                    v.controlUnit.xRot = speed > 0.8 ? -10 : 0;
                    v.controlUnit.yRot = 0;
                    if (run[1] == 0 && !v.onGround() && v.getY() - lane.floorY > 1.5) {
                        run[1] = v.getZ() - run[0];
                        run[2] = speed;
                    }
                    run[3] = Math.max(run[3], v.getY() - lane.floorY);
                    if (v.tickCount % 10 == 0) {
                        trace.add(String.format(Locale.ROOT, "z%.0f y%.1f v%.2f p%.0f", v.getZ() - run[0], v.getY() - lane.floorY, speed, -v.getXRot()));
                    }
                    if (v.getZ() > lane.centre.getZ() + RUNWAY - 10) {
                        v.discard();
                    }
                })
                .thenExecute(() -> {
                    String report = String.format(Locale.ROOT, "[takeoff] off after %.0f blocks at %.0f km/h, %.0f up at the end; %s", run[1], run[2] * 72, run[3], String.join(" ", trace));
                    CombinedAssault.LOGGER.info(report);
                    lane.runway(false);
                    lane.check(run[1] > 0 && run[3] > 10, report);
                })
                .thenExecute(lane::close)
                .thenSucceed();
    }

    /** Taller than the ground may rise beside the door. */
    private static void pillar(ServerLevel level, BlockPos foot, Block block) {
        for (int y = 0; y < 3; y++) {
            level.setBlockAndUpdate(foot.above(y), block.defaultBlockState());
        }
    }

    /** Whether the winch starts; {@code load} null = out. */
    private static boolean winch(FakePlayer player, AbstractVehicle carrier, AbstractVehicle load) {
        ProbeActions.performEntity(player, carrier, CargoWinch.WINCH, load == null ? CargoWinch.OUT : load.getId() + 1);
        return ProbeJobs.busy(player);
    }

    // ---------------------------------------------------------------- lane

    private static void pin(AbstractVehicle vehicle, Vec3 at) {
        vehicle.setPos(at);
        vehicle.setDeltaMovement(Vec3.ZERO);
    }

    private static SwitchableUnit<?> doors(AbstractVehicle carrier) {
        for (PartUnit<?> part : carrier.getPartUnits()) {
            if (part instanceof SwitchableUnit<?> door && carrier.cargoHold() != null && carrier.cargoHold().isDoor(part)) {
                return door;
            }
        }
        throw new IllegalStateException(carrier.getVehicleId() + " has no cargo door");
    }

    private static final class Lane {

        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos centre;
        final double floorY;
        final List<AbstractVehicle> spawned = new ArrayList<>();

        Lane(GameTestHelper helper, int index) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.centre = helper.absolutePos(BlockPos.ZERO).offset(0, 0, LANE_Z + index * LANE_PITCH);
            this.floorY = centre.getY() + 1;
            pad(Blocks.STONE.defaultBlockState(), true);
        }

        GameTestSequence ready() {
            return helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(centre), "lane not ticking yet"));
        }

        AbstractVehicle spawn(String name, Vec3 offset) {
            AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation(name))
                    .orElseThrow().construct(level, new Vec3(centre.getX() + 0.5, floorY, centre.getZ() + 0.5).add(offset), 0, 0);
            vehicle.setDisplayId(CombinedAssault.modLocation(name));
            level.addFreshEntity(vehicle);
            spawned.add(vehicle);
            return vehicle;
        }

        /** {@code local}: carrier model frame; carrier yaw 0 => world offset. */
        AbstractVehicle spawnIn(AbstractVehicle carrier, String name, Vec3 local) {
            Vec3 at = carrier.position().add(local);
            return spawn(name, at.subtract(centre.getX() + 0.5, floorY, centre.getZ() + 0.5));
        }

        void check(boolean ok, String failure) {
            if (!ok) {
                close();
                helper.fail(failure);
            }
        }

        void close() {
            for (AbstractVehicle vehicle : spawned) {
                if (!vehicle.isRemoved()) {
                    vehicle.discard();
                }
            }
            for (AbstractVehicle vehicle : level.getEntitiesOfClass(AbstractVehicle.class,
                    new AABB(centre).inflate(PAD_BACK, 80, PAD_BACK))) {
                vehicle.discard();
            }
            pad(Blocks.AIR.defaultBlockState(), false);
        }

        /** Strip {@code PAD_FRONT..RUNWAY} ahead, x within 12: placed + forced, or cleared + released. */
        void runway(boolean on) {
            BlockState state = (on ? Blocks.STONE : Blocks.AIR).defaultBlockState();
            for (int x = -12; x <= 12; x++) {
                for (int z = PAD_FRONT + 1; z <= RUNWAY; z++) {
                    level.setBlockAndUpdate(centre.offset(x, 0, z), state);
                }
            }
            for (int cx = (centre.getX() - 12) >> 4; cx <= (centre.getX() + 12) >> 4; cx++) {
                for (int cz = (centre.getZ() + PAD_FRONT + 1) >> 4; cz <= (centre.getZ() + RUNWAY) >> 4; cz++) {
                    ForcedChunks.set(level, cx, cz, on);
                }
            }
        }

        private void pad(BlockState state, boolean force) {
            for (int x = -PAD_X; x <= PAD_X; x++) {
                for (int z = -PAD_BACK; z <= PAD_FRONT; z++) {
                    level.setBlockAndUpdate(centre.offset(x, 0, z), state);
                }
            }
            for (int cx = (centre.getX() - PAD_X) >> 4; cx <= (centre.getX() + PAD_X) >> 4; cx++) {
                for (int cz = (centre.getZ() - PAD_BACK) >> 4; cz <= (centre.getZ() + PAD_FRONT) >> 4; cz++) {
                    ForcedChunks.set(level, cx, cz, force);
                }
            }
        }

    }

}

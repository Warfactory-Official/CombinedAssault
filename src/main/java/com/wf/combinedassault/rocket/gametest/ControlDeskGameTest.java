package com.wf.combinedassault.rocket.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rocket.Mission;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.rocket.desk.ControlDesk;
import com.wf.combinedassault.rocket.desk.ControlDeskBlockEntity;
import com.wf.combinedassault.rocket.desk.DeskContent;
import com.wf.combinedassault.rocket.flight.Guide;
import com.wf.combinedassault.rocket.flight.Orbit;
import com.wf.combinedassault.satellite.SatelliteVehicle;
import com.wf.combinedassault.vehicle.control.ControlUnit;
import com.wf.combinedassault.vehicle.message.VehicleCommand;
import com.wf.combinedassault.vehicle.part.DoorUnit;
import com.wf.wflib.orbital.api.DeorbitReason;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.SatView;
import com.wf.combinedassault.satellite.gametest.MockPlayers;
import com.wf.wflib.recon.api.HubIndex;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@PrefixGameTestTemplate(false)
public class ControlDeskGameTest {

    private static final String TEMPLATE = "empty";
    private static final int LANE_X = 30000, LANE_PITCH = 400, PAD = 6;
    private static final int CREW_LANE = 9;
    /** Pad centre -> desk. */
    private static final int DESK = 20;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 700)
    public static void aDeskFliesTheRocketUntilItsOperatorLeaves(GameTestHelper helper) {
        Site site = site(helper, 0);
        double[] held = new double[2];
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(site.connect(site.player()), "refused");
                    helper.assertTrue(site.rocket.pilot() == site.player(), "no pilot");
                    helper.assertTrue(desk(site).equals(site.rocket.mission().desk()), "desk " + site.rocket.mission());
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(site.player().getVehicle() == site.rocket, "not aboard");
                    site.rocket.onCommand(new VehicleCommand.Engine(), site.player());
                    helper.assertTrue(site.rocket.presses() == 1, "presses " + site.rocket.presses());
                })
                .thenIdle(60)
                .thenExecuteFor(40, () -> site.hold(keys -> keys.forward = true))
                .thenExecute(() -> {
                    helper.assertTrue(site.rocket.tilt() > 8, "did not pitch: " + state(site.rocket));
                    helper.assertTrue(noseZ(site.rocket) > 0.1, "pitched the wrong way");
                })
                .thenExecuteFor(20, () -> site.hold(keys -> keys.down = true))
                .thenExecuteFor(5, () -> site.hold(keys -> {
                }))
                .thenExecute(() -> {
                    held[0] = site.rocket.throttleSet();
                    helper.assertTrue(held[0] > 0.4 && held[0] < 0.6, "throttle " + held[0]);
                })
                .thenExecuteFor(5, () -> site.hold(keys -> keys.forward = true))
                .thenExecute(() -> site.player().stopRiding())
                .thenIdle(60)
                .thenExecute(() -> {
                    held[1] = site.rocket.tilt();
                    helper.assertTrue(site.rocket.pilot() == null, "still flown");
                    helper.assertTrue(site.player().position().distanceTo(site.stand) < 1.5, "body at " + site.player().position());
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(Math.abs(site.rocket.tilt() - held[1]) < 1, "still turning " + held[1] + " -> " + site.rocket.tilt());
                    helper.assertTrue(site.rocket.throttleSet() == held[0] && site.rocket.burn() == (float) held[0],
                            "throttle " + site.rocket.burn());
                    helper.assertTrue(site.connect(site.player()), "not taken again");
                })
                .thenIdle(5)
                .thenExecute(() -> helper.getLevel().setBlockAndUpdate(desk(site), Blocks.AIR.defaultBlockState()))
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(site.rocket.pilot() == null, "flown from a desk that is gone");
                    site.done();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void aSecondOperatorIsRefused(GameTestHelper helper) {
        Site site = site(helper, 1);
        ServerPlayer second = site.join();
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(site.connect(site.player()), "refused");
                    helper.assertTrue(!site.connect(second), "two operators");
                    helper.assertTrue(site.rocket.pilot() == site.player() && second.getVehicle() == null, "seat moved");
                    site.done();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void controlSurvivesEverySeparation(GameTestHelper helper) {
        Site site = site(helper, 2);
        RocketVehicle core = site.rocket;
        RocketVehicle third = core.stages().stream().filter(s -> s.getVehicleId().getPath().equals("soyuz_third_stage"))
                .findFirst().orElseThrow();
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> helper.assertTrue(site.connect(site.player()), "refused"))
                .thenExecute(site::press)
                .thenIdle(40)
                .thenExecute(site::press)
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(site.player().getVehicle() == core, "lost at booster separation");
                    site.press();
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(site.player().getVehicle() == third && third.pilot() == site.player(),
                            "not on the third stage: " + site.player().getVehicle());
                    helper.assertTrue(core.pilot() == null, "two seats");
                    Vec3 body = third.getDetachedBodyAnchor(site.player());
                    helper.assertTrue(body != null && body.distanceTo(site.stand) < 1.5, "body kept at " + body);
                    helper.assertTrue(third.mission().equals(core.mission()) && third.launched() == core.launched(), "mission left behind");
                })
                .thenExecuteFor(20, () -> site.hold(third, keys -> keys.right = true))
                .thenExecute(() -> {
                    helper.assertTrue(third.physicsEngine.angularVelocity.length() > 0.002, "no answer: " + state(third));
                    site.press();
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(site.player().getVehicle() == third && third.stages().size() == 1, "lost at the fairing");
                    helper.assertTrue(third.payload() != null, "satellite lost");
                    site.done();
                })
                .thenSucceed();
    }

    /** The whole ascent, keys only, along {@link Guide}. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 4500)
    public static void aGoodAscentLeavesOneSatelliteRecord(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Site site = site(helper, 3);
        Flight flight = new Flight(site);
        BlockPos hub = desk(site).offset(5, 0, 0);
        long net = 0x5EED;
        UUID owner = UUID.randomUUID();
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    HubIndex.register(level, hub, net);
                    helper.assertTrue(site.connect(site.player()), "refused");
                    HubIndex.unregister(level, hub);
                    Mission taken = site.rocket.mission();
                    helper.assertTrue(taken.netId() == net && hub.equals(taken.station()), "mission " + taken);
                    site.rocket.mission(new Mission(owner, taken.netId(), taken.station(), taken.desk()));
                })
                .thenIdle(5)
                .thenWaitUntil(() -> helper.assertTrue(flight.fly(helper), "flying"))
                .thenIdle(5)
                .thenExecute(() -> {
                    List<SatView> mine = records(level, owner);
                    helper.assertTrue(mine.size() == 1, "records " + mine.size() + ", " + flight);
                    helper.assertTrue(flight.besideLow == 6 && flight.besideHigh == 0,
                            "chunks beside " + flight.besideLow + " low, " + flight.besideHigh + " high");
                    SatView record = mine.getFirst();
                    CombinedAssault.LOGGER.info("[rocket] orbit after {} t: {} fuel {} class {}", flight.ticks, flight,
                            record.fuel() / record.fuelCapacity(), record.elements().altitude());
                    helper.assertTrue(record.netId() == net && record.payload().getPath().equals("recon_radar"), "record");
                    helper.assertTrue(record.elements().periodTicks() == 2400 && record.fuel() > record.fuelCapacity() / 2,
                            "orbit " + record.elements() + " fuel " + record.fuel());
                    helper.assertTrue(flight.ticks >= 2400 && flight.ticks <= 3600, "ascent " + flight.ticks + " t");
                    helper.assertTrue(satellites(site, flight.stage).isEmpty() && flight.stage.payload() == null, "vehicle left");
                    ControlDeskBlockEntity desk = (ControlDeskBlockEntity) level.getBlockEntity(desk(site));
                    helper.assertTrue(desk.report().getString().contains(record.callsign()), "desk " + desk.report().getString());
                    OrbitalNet.deorbit(level, record.id(), DeorbitReason.REMOVED);
                    site.done();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void aBadAscentGivesNoRecordAndThePartsFall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Site site = site(helper, 4);
        UUID owner = UUID.randomUUID();
        SatelliteVehicle[] loose = new SatelliteVehicle[1];
        double[] height = new double[1];
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(site.connect(site.player()), "refused");
                    site.rocket.mission(new Mission(owner, 0, null, desk(site)));
                    site.press();
                })
                .thenIdle(120)
                .thenExecute(site::press)
                .thenIdle(10)
                .thenExecute(site::press)
                .thenIdle(10)
                .thenExecute(site::press)
                .thenIdle(10)
                .thenExecute(() -> {
                    RocketVehicle third = (RocketVehicle) site.player().getVehicle();
                    loose[0] = third.payload();
                    helper.assertTrue(loose[0] != null, "no satellite aboard");
                    third.onCommand(new VehicleCommand.Engine(), site.player());
                    helper.assertTrue(third.payload() == null, "still joined");
                    height[0] = loose[0].getY();
                })
                .thenWaitUntil(() -> helper.assertTrue(loose[0].getDeltaMovement().y < -0.5 && loose[0].getY() < height[0],
                        "not falling " + loose[0].position()))
                .thenExecute(() -> {
                    helper.assertTrue(records(level, owner).isEmpty(), "record for a failed flight");
                    helper.assertTrue(!loose[0].isRemoved() && !loose[0].bound() && loose[0].shouldBeSaved(), "satellite vanished");
                    loose[0].discard();
                    site.done();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void aBurntOutUpperStageReleasesByItself(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Site site = site(helper, 6);
        UUID owner = UUID.randomUUID();
        RocketVehicle[] third = new RocketVehicle[1];
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    site.rocket.mission(new Mission(owner, 0, null, null));
                    site.rocket.stage();
                    site.rocket.stage();
                    third[0] = site.rocket.stage();
                    third[0].stage();
                    third[0].setPos(third[0].getX(), 20_000, third[0].getZ());
                    // Upright: the burn outweighs gravity by 45 m/s over its length.
                    third[0].setDeltaMovement(0, -45.0 / 20, Orbit.SPEED / 20);
                })
                .thenExecute(() -> helper.assertTrue(records(level, owner).isEmpty(), "released while burning"))
                .thenWaitUntil(() -> helper.assertTrue(!records(level, owner).isEmpty(), "still aboard: " + state(third[0])))
                .thenExecute(() -> {
                    helper.assertTrue(third[0].payload() == null && third[0].fuel() == 0, state(third[0]));
                    OrbitalNet.deorbit(level, records(level, owner).getFirst().id(), DeorbitReason.REMOVED);
                    site.done();
                })
                .thenSucceed();
    }

    /** Joined through a chunk unload; in orbit through a save and reload. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 900)
    public static void aReleaseSavedAndReloadedIsExactlyOneSatellite(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Site site = site(helper, 5);
        UUID owner = UUID.randomUUID();
        UUID[] ids = new UUID[1];
        RocketVehicle[] at = new RocketVehicle[1];
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    ids[0] = site.rocket.getUUID();
                    site.force(false);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(ids[0]) == null, "still loaded"))
                .thenExecute(() -> site.force(true))
                .thenWaitUntil(() -> helper.assertTrue(level.getEntity(ids[0]) instanceof RocketVehicle rocket
                        && rocket.stages().size() == 7 && rocket.payload() != null, "not back"))
                .thenIdle(20)
                .thenExecute(() -> {
                    RocketVehicle core = (RocketVehicle) level.getEntity(ids[0]);
                    site.rocket = core;
                    helper.assertTrue(satellites(site, core).size() == 1, "satellites " + satellites(site, core).size());
                    core.mission(new Mission(owner, 0, null, null));
                    core.stage();
                    core.stage();
                    RocketVehicle third = core.stage();
                    third.stage();
                    third.setPos(third.getX(), 3000, third.getZ());
                    third.setDeltaMovement(0, 0, Orbit.SPEED / 20);
                    SatelliteVehicle satellite = third.payload();
                    third.stage();
                    helper.assertTrue(satellite.isRemoved(), "vehicle kept");
                    helper.assertTrue(records(level, owner).size() == 1, "records " + records(level, owner).size());
                    third.stage();
                    helper.assertTrue(records(level, owner).size() == 1, "released twice");
                    CompoundTagOf stage = new CompoundTagOf(third);
                    third.discard();
                    RocketVehicle back = (RocketVehicle) EntityType.loadEntityRecursive(stage.tag, level, e -> e);
                    level.addFreshEntity(back);
                    at[0] = back;
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(at[0].payload() == null && satellites(site, at[0]).isEmpty(), "satellite came back");
                    helper.assertTrue(records(level, owner).size() == 1, "records after reload");
                    OrbitalNet.deorbit(level, records(level, owner).getFirst().id(), DeorbitReason.REMOVED);
                    at[0].discard();
                    site.done();
                })
                .thenSucceed();
    }

    private static final class CompoundTagOf {
        final net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();

        CompoundTagOf(Entity entity) {
            if (!entity.saveAsPassenger(tag)) {
                throw new IllegalStateException("not saved: " + entity);
            }
        }
    }

    private static List<SatView> records(ServerLevel level, UUID owner) {
        return OrbitalNet.all(level).stream().filter(s -> owner.equals(s.owner())).toList();
    }

    /** Vehicles near the pad or {@code stage}. */
    private static List<SatelliteVehicle> satellites(Site site, RocketVehicle stage) {
        List<SatelliteVehicle> found = new ArrayList<>(site.helper.getLevel().getEntitiesOfClass(SatelliteVehicle.class,
                new AABB(site.base).inflate(64), s -> !s.isRemoved()));
        site.helper.getLevel().getEntitiesOfClass(SatelliteVehicle.class, stage.getBoundingBox().inflate(64), s -> !s.isRemoved())
                .stream().filter(s -> !found.contains(s)).forEach(found::add);
        return found;
    }

    private static BlockPos desk(Site site) {
        return site.base.offset(DESK, 0, 0);
    }

    private static double noseZ(RocketVehicle rocket) {
        return rocket.rotYXZ().transform(new Vector3f(0, 1, 0)).z;
    }

    private static String state(RocketVehicle r) {
        return String.format(Locale.ROOT, "y %.0f, v %s, tilt %.1f, fuel %.0f, presses %d", r.getY(),
                r.getDeltaMovement().scale(20), r.tilt(), r.fuel(), r.presses());
    }

    private interface Keys {
        void set(ControlUnit keys);
    }

    private static final class Site {
        final GameTestHelper helper;
        final BlockPos base;
        final Vec3 stand;
        final List<ServerPlayer> players = new ArrayList<>();
        RocketVehicle rocket;
        private int seq;

        Site(GameTestHelper helper, BlockPos base) {
            this.helper = helper;
            this.base = base;
            stand = Vec3.atBottomCenterOf(base.offset(DESK + 2, 0, 0));
        }

        ServerPlayer player() {
            return players.getFirst();
        }

        ServerPlayer join() {
            ServerPlayer player = MockPlayers.join(helper);
            player.moveTo(stand);
            players.add(player);
            return player;
        }

        boolean connect(ServerPlayer player) {
            return ControlDesk.connect(player, base.offset(DESK, 0, 0), rocket.root());
        }

        /** The staging key, from the first player. */
        void press() {
            ((RocketVehicle) player().getVehicle()).onCommand(new VehicleCommand.Engine(), player());
        }

        void hold(Keys keys) {
            hold((RocketVehicle) player().getVehicle(), keys);
        }

        /** As the first player's client sends them. */
        void hold(RocketVehicle on, Keys keys) {
            ControlUnit input = new ControlUnit();
            keys.set(input);
            input.seq = ++seq;
            on.operatorChannel.receive(player(), input);
        }

        void force(boolean forced) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    ForcedChunks.set(helper.getLevel(), (base.getX() >> 4) + dx, (base.getZ() >> 4) + dz, forced);
                }
            }
        }

        void done() {
            players.forEach(MockPlayers::remove);
            ServerLevel level = helper.getLevel();
            for (RocketVehicle left : level.getEntities(com.wf.combinedassault.rocket.RocketContent.ROCKET.get(),
                    r -> r.getX() > base.getX() - LANE_PITCH / 2.0 && r.getX() < base.getX() + LANE_PITCH / 2.0)) {
                if (left.payload() != null) {
                    left.payload().discard();
                }
                left.discard();
            }
            level.setBlockAndUpdate(base.offset(DESK, 0, 0), Blocks.AIR.defaultBlockState());
            floor(level, base, Blocks.AIR);
            force(false);
        }
    }

    private static void floor(ServerLevel level, BlockPos base, net.minecraft.world.level.block.Block block) {
        for (BlockPos at : BlockPos.betweenClosed(base.offset(-PAD, -1, -PAD), base.offset(DESK + 4, -1, PAD))) {
            level.setBlock(at, block.defaultBlockState(), 2);
        }
    }

    /** Three aboard fly from the commander's seat, leave on the ship and come down alive under its canopy. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 2400)
    public static void aCrewRocketCarriesThreeUpAndDown(GameTestHelper helper) {
        Site site = site(helper, CREW_LANE, CombinedAssault.modLocation("soyuz_ship"));
        List<ServerPlayer> crew = List.of(site.player(), site.join(), site.join());
        RocketVehicle ship = site.rocket.stages().stream().filter(RocketVehicle::crewed).findFirst().orElseThrow();
        List<DoorUnit> hatches = new ArrayList<>();
        site.rocket.stages().forEach(part -> part.getPartUnits().forEach(unit -> {
            if (unit instanceof DoorUnit door) {
                hatches.add(door);
            }
        }));
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(site.rocket.payload() == null, "a satellite beside the ship");
                    helper.assertTrue(site.rocket.stages().size() == 9, "stages " + site.rocket.stages().size());
                    helper.assertTrue(hatches.size() == 2, "hatches " + hatches.size());
                    helper.assertTrue(!ship.board(crew.getFirst(), 0), "boarded from the ground through a shut hatch");
                    hatches.forEach(door -> door.setOn(true));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    Vec3 gantry = ship.position().add(2, 4.5, -1.7);
                    for (int i = 0; i < 3; i++) {
                        crew.get(i).moveTo(gantry);
                        helper.assertTrue(ship.board(crew.get(i), i), "seat " + i + " refused: " + hatches.stream().map(door -> door.getId() + " on " + door.isOn() + " at " + door.worldPosition(door.getPivotOffset())).toList() + " eye " + crew.get(i).getEyePosition() + " opened " + ship.entries().stream().map(ship::opened).toList());
                    }
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(site.rocket.pilot() == crew.get(0), "flown by " + site.rocket.pilot());
                    ship.onCommand(new VehicleCommand.Engine(), crew.get(1));
                    helper.assertTrue(site.rocket.presses() == 0, "launched from a side seat");
                    site.press();
                    helper.assertTrue(site.rocket.presses() == 1, "no ignition");
                    helper.assertTrue(hatches.stream().noneMatch(DoorUnit::isOn), "hatch open at ignition");
                })
                .thenIdle(60)
                .thenExecuteFor(40, () -> site.hold(keys -> keys.forward = true))
                .thenExecute(() -> helper.assertTrue(site.rocket.tilt() > 8, "did not pitch: " + state(site.rocket)))
                .thenExecuteFor(5, () -> site.hold(keys -> {
                }))
                .thenExecute(site::press).thenIdle(20)
                .thenExecute(site::press).thenIdle(20)
                .thenExecute(site::press).thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(ship.root() != ship, "ship off early");
                    site.press();
                    helper.assertTrue(ship.root() == ship && ship.stages().size() == 1, "ship not free: " + ship.stages().size());
                    // A return from orbit height: 520 m/s.
                    ship.setPos(ship.getX(), helper.getLevel().getMaxBuildHeight() + 1900, ship.getZ());
                    ship.setDeltaMovement(0, -26, 0);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(crew.stream().allMatch(p -> p.getVehicle() == ship && p.isAlive()), "crew lost: " + state(ship));
                    helper.assertTrue(ship.onGround(), "up: " + state(ship));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    CombinedAssault.LOGGER.info("[rocket] crew down: health {} of {}, {}", ship.getHealth(), ship.getMaxHealth(), state(ship));
                    helper.assertTrue(!ship.isDestroyed() && ship.getHealth() > ship.getMaxHealth() * 0.8F, "landed on " + ship.getHealth());
                    helper.assertTrue(crew.stream().allMatch(p -> p.isAlive() && p.getHealth() == p.getMaxHealth()), "crew hurt");
                    site.done();
                })
                .thenSucceed();
    }

    private static Site site(GameTestHelper helper, int lane) {
        return site(helper, lane, null);
    }

    private static Site site(GameTestHelper helper, int lane, @Nullable ResourceLocation payload) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO).offset(LANE_X + lane * LANE_PITCH, 4, 0);
        Site site = new Site(helper, base);
        site.force(true);
        floor(level, base, Blocks.STONE);
        level.setBlockAndUpdate(base.offset(DESK, 0, 0), DeskContent.DESK.get().defaultBlockState());
        site.rocket = RocketVehicle.assemble(level, CombinedAssault.modLocation("soyuz_core"),
                new Vec3(base.getX() + 0.5, base.getY() + 1, base.getZ() + 0.5), 0, payload);
        site.join();
        return site;
    }

    /** Keys and staging along the guide. */
    private static final class Flight {
        final Site site;
        RocketVehicle stage;
        long started;
        long ticks;
        private int wait;
        private Vec3 last = Vec3.ZERO;
        /** Chunks loaded 0..5 east of the rocket: most near the ground, most once the dropped stages are far behind. */
        int besideLow;
        int besideHigh;

        Flight(Site site) {
            this.site = site;
        }

        /** @return the satellite has left */
        boolean fly(GameTestHelper helper) {
            if (site.player().getVehicle() instanceof RocketVehicle on) {
                stage = on;
            }
            helper.assertTrue(site.player().getVehicle() == stage && !stage.isDestroyed(), "lost the rocket " + this + ", riding " + site.player().getVehicle() + " alive " + site.player().isAlive() + " removed " + stage.getRemovalReason() + " destroyed " + stage.isDestroyed() + " hp " + stage.getHealth() + " at " + stage.position() + " player " + site.player().position());
            if (stage.presses() == 0) {
                started = helper.getLevel().getGameTime();
                site.press();
                return false;
            }
            Vec3 way = stage.getDeltaMovement().scale(20);
            last = way;
            int beside = 0;
            for (int dx = 0; dx <= 5; dx++) {
                beside += helper.getLevel().getChunkSource().hasChunk(stage.chunkPosition().x + dx, stage.chunkPosition().z) ? 1 : 0;
            }
            besideLow = stage.getY() < 400 ? Math.max(besideLow, beside) : besideLow;
            besideHigh = stage.getY() > 20_000 ? Math.max(besideHigh, beside) : besideHigh;
            Vector3f nose = stage.rotYXZ().transform(new Vector3f(0, 1, 0));
            double off = Guide.tilt(stage.getY(), way.y, stage.presses() >= 3) - Math.toDegrees(Math.atan2(nose.z, nose.y));
            double rate = stage.physicsEngine.angularVelocity.x * 20 * Mth.RAD_TO_DEG;
            site.hold(keys -> {
                keys.forward = off - rate > 1;
                keys.backward = off - rate < -1;
            });
            boolean due = switch (stage.presses()) {
                case 1 -> stage.tank() <= 0;
                case 2 -> way.y < 100;
                case 3 -> true;
                default -> Math.hypot(way.x, way.z) >= Orbit.SPEED;
            };
            if (due && ++wait >= 20) {
                wait = 0;
                site.press();
                ticks = helper.getLevel().getGameTime() - started;
                return stage.payload() == null && stage.presses() >= 4 && stage.pilot() != null && stage.presses() >= 5;
            }
            return false;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "y %.0f, v %s, downrange %.0f, fuel %.0f, presses %d, t %d", stage.getY(), last,
                    stage.getZ() - site.base.getZ(), stage.fuel(), stage.presses(), ticks);
        }
    }
}

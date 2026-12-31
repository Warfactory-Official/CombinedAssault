package com.wf.combinedassault.radar.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.radar.RadarUnit;
import com.wf.combinedassault.radar.VehicleSignature;
import com.wf.combinedassault.uav.UavRole;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.combinedassault.vehicle.message.VehicleCommand;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.api.Interference;
import com.wf.wflib.recon.api.ReconConfig;
import com.wf.wflib.recon.api.ReconLink;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconOwners;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@PrefixGameTestTemplate(false)
public class VehicleNetworkGameTest {
    private static final String TEMPLATE = "empty";
    private static final int LANE_Z = -21000;

    private static UUID side(int n) {
        return new UUID(0xCA_4E7L, n);
    }

    private static List<RadarUnit> radars(AbstractVehicle vehicle) {
        return vehicle.getPartUnits().stream().filter(RadarUnit.class::isInstance).map(RadarUnit.class::cast).toList();
    }

    /** Parked and powered => node of its side; driven off => none. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aParkedCommandTruckCarriesTheSignal(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TestLanes.run(helper, LANE_Z, 12, 12, CombinedAssault.modLocation("ural_4320"), (seq, v) -> seq
                .thenExecute(() -> {
                    v.get().setSide(side(1));
                    v.get().setEnergy(v.get().energyInfo.capacityUnits());
                    v.get().toggleEngine(true);
                    v.get().setPower(100);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    AbstractVehicle truck = v.get();
                    Vec3 west = truck.position().add(-900, 60, 0);
                    Vec3 east = truck.position().add(900, 60, 0);
                    float own = ReconLink.route(level, side(1), west, east, 1200);
                    float stranger = ReconLink.route(level, side(2), west, east, 1200);
                    helper.assertTrue(truck.network().relaying() && own > 0.3f && stranger == 0f, "relaying "
                            + truck.network().relaying() + ", power " + truck.getPower() + ", own side " + own
                            + ", stranger " + stranger);
                    truck.setPos(truck.position().add(3, 0, 0));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    AbstractVehicle truck = v.get();
                    float moved = ReconLink.route(level, side(1), truck.position().add(-900, 60, 0),
                            truck.position().add(900, 60, 0), 1200);
                    helper.assertTrue(!truck.network().relaying() && moved == 0f,
                            "on the move: relaying " + truck.network().relaying() + ", route " + moved);
                }), at -> {
        });
    }

    /** Mast folded: no relay, drives; raised: relays, held; neither raised cold nor worked on the move. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 1200)
    public static void theCommandTruckRelaysOnlyWithItsMastUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3[] from = new Vec3[1];
        TestLanes.run(helper, LANE_Z - 400, 12, 40, CombinedAssault.modLocation("ural_command"), (seq, v) -> seq
                .thenExecute(() -> {
                    AbstractVehicle truck = v.get();
                    truck.setSide(side(7));
                    helper.assertTrue(!truck.mayClose(mast(truck), null), "raised without power");
                    truck.setEnergy(truck.energyInfo.capacityUnits());
                    truck.toggleEngine(true);
                    truck.setPower(100);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    AbstractVehicle truck = v.get();
                    helper.assertTrue(!truck.network().relaying() && truck.network().speedLimit() > 0
                            && truck.mayClose(mast(truck), null), "folded: relaying " + truck.network().relaying());
                    mast(truck).setOn(true);
                })
                .thenIdle(60)
                .thenExecute(() -> helper.assertTrue(!v.get().network().relaying(), "relays before the mast is up"))
                .thenIdle(180)
                .thenExecute(() -> {
                    AbstractVehicle truck = v.get();
                    float far = ReconLink.route(level, side(7), truck.position().add(-3000, 100, 0),
                            truck.position().add(3000, 100, 0), 4000);
                    helper.assertTrue(truck.network().relaying() && far > 0.05f, "raised: relaying "
                            + truck.network().relaying() + ", route " + far + ", power " + truck.getPower());
                    truck.autopilotControl = true;
                    truck.controlUnit.forward = true;
                    from[0] = truck.position();
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    AbstractVehicle truck = v.get();
                    double crept = truck.position().subtract(from[0]).horizontalDistance();
                    helper.assertTrue(crept < 0.1, "drove " + crept + " with the mast up");
                    truck.controlUnit.forward = false;
                    mast(truck).setOn(false);
                })
                .thenIdle(240)
                .thenExecute(() -> {
                    v.get().controlUnit.forward = true;
                    from[0] = v.get().position();
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    AbstractVehicle truck = v.get();
                    double drove = truck.position().subtract(from[0]).horizontalDistance();
                    boolean worked = truck.mayClose(mast(truck), null);
                    helper.assertTrue(drove > 1 && !worked && !truck.network().relaying(), "folded again: drove " + drove
                            + ", mast works on the move " + worked + ", relaying " + truck.network().relaying());
                }), at -> {
        });
    }

    private static SwitchableUnit<?> mast(AbstractVehicle truck) {
        return (SwitchableUnit<?>) truck.getPartUnit("mast").orElseThrow();
    }

    /** No node in reach => a net of its own; a stranger's node changes nothing; its side's node links it. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aVehicleJoinsOnlyItsOwnSidesNodes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long own = ReconNet.netId(side(3));
        long other = ReconNet.netId(side(4));
        BlockPos[] node = new BlockPos[1];
        TestLanes.run(helper, LANE_Z - 100, 12, 12, CombinedAssault.modLocation("gepard"), (seq, v) -> seq
                .thenExecute(() -> {
                    v.get().setSide(side(3));
                    node[0] = v.get().blockPosition().offset(0, 20, 0);
                    ReconNet.registerNode(level, node[0], other, 128, 0, true, "stranger");
                    ReconNet.holdNode(level, node[0], other);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(!v.get().network().linked()
                            && v.get().network().netId() == ReconNet.netId(v.get().getUUID()), "joined a stranger");
                    ReconNet.registerNode(level, node[0], own, 128, 0, true, "ours");
                    ReconNet.holdNode(level, node[0], own);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    boolean linked = v.get().network().linked() && v.get().network().netId() == own;
                    ReconNet.unregisterNode(level, node[0], own);
                    ReconNet.unregisterNode(level, node[0], other);
                    helper.assertTrue(linked, "its own side's node 20 blocks away did not link it");
                }), at -> {
        });
    }

    /** Radars without a gunner's station answer to the driver, on the server, and stay off through a save. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void theCrewSilencesTheRadar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TestLanes.run(helper, LANE_Z - 200, 12, 12, CombinedAssault.modLocation("gepard"), (seq, v) -> seq
                .thenExecute(() -> {
                    AbstractVehicle vehicle = v.get();
                    ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(side(5), "radar_crew"));
                    player.setPos(vehicle.position());
                    vehicle.seats.getFirst().passengerId = player.getId();
                    boolean before = radars(vehicle).stream().allMatch(RadarUnit::isOn);
                    vehicle.onCommand(new VehicleCommand.Radar(), player);
                    boolean silent = radars(vehicle).stream().noneMatch(RadarUnit::isOn);
                    RadarUnit radar = radars(vehicle).getFirst();
                    var saved = radar.serializeNBT(level.registryAccess());
                    vehicle.onCommand(new VehicleCommand.Radar(), player);
                    boolean back = radars(vehicle).stream().allMatch(RadarUnit::isOn);
                    radar.deserializeNBT(level.registryAccess(), saved);
                    boolean kept = !radar.isOn();
                    vehicle.seats.getFirst().passengerId = -1;
                    helper.assertTrue(before && silent && back && kept, "on at first " + before + ", silenced " + silent
                            + ", back on " + back + ", silence saved " + kept);
                }), at -> {
        });
    }

    /** A jammer beside the target shortens cockpit radars to a tenth. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aJammerHidesFromCockpitRadar(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TestLanes.run(helper, LANE_Z - 300, 12, 12, CombinedAssault.modLocation("gepard"), (seq, v) -> seq
                .thenExecute(() -> {
                    float clean = VehicleSignature.radarReach(level, v.get());
                    Interference.put(level, side(6), new Interference.Area(Band.RADAR, Interference.Scope.TARGET,
                            v.get().position(), 5, ReconConfig.get().jammerFactor(), level.getLevelData().getGameTime() + 1, 0));
                    float jammed = VehicleSignature.radarReach(level, v.get());
                    helper.assertTrue(clean == 1f && Math.abs(jammed - 0.1f) < 0.02f,
                            "clean " + clean + ", jammed " + jammed);
                }), at -> {
        });
    }

    /** Pilot past the drone's own range: a node between them keeps the link. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aFarDroneFliesThroughTheNetwork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        AbstractVehicle quad = TestLanes.spawn(helper, CombinedAssault.modLocation("mavic"),
                helper.absoluteVec(Vec3.ZERO.add(1.5, 30, 1.5)));
        quad.setEnergy(quad.energyInfo.capacityUnits());
        quad.toggleEngine(true);
        quad.setPower(100);
        ArmorStand pilot = new ArmorStand(level, quad.getX(), quad.getY(), quad.getZ());
        PlayerTeam team = level.getScoreboard().addPlayerTeam("net_far_drone");
        level.getScoreboard().addPlayerToTeam(pilot.getScoreboardName(), team);
        BlockPos[] node = new BlockPos[1];
        long[] net = new long[1];
        float[] link = new float[1];
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    level.addFreshEntity(pilot);
                    helper.assertTrue(pilot.startRiding(quad, true), "pilot could not board");
                    double range = ((UavRole) quad.remote()).range();
                    quad.setDetachedBodyAnchor(pilot, quad.position().add(range + 100, 100, 0));
                    node[0] = BlockPos.containing(quad.position().add((range + 100) / 2, 100, 0));
                    net[0] = ReconNet.netId(ReconOwners.owningEntity(pilot));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(quad.linkLost(), "link past range " + quad.link());
                    ReconNet.registerNode(level, node[0], net[0], 4000, 0, true, "relay");
                    ReconNet.holdNode(level, node[0], net[0]);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    link[0] = quad.link();
                    ReconNet.unregisterNode(level, node[0], net[0]);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    boolean lost = quad.linkLost();
                    level.getScoreboard().removePlayerTeam(team);
                    pilot.discard();
                    quad.discard();
                    helper.assertTrue(link[0] > 0.5f && lost, "through the node " + link[0] + ", node gone: lost " + lost);
                })
                .thenSucceed();
    }
}

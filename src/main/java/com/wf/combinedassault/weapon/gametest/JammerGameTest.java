package com.wf.combinedassault.weapon.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.radar.VehicleSignature;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.combinedassault.vehicle.interact.Interaction;
import com.wf.combinedassault.vehicle.interact.InteractionActions;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.combinedassault.weapon.VehicleJammer;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.api.Interference;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@PrefixGameTestTemplate(false)
public class JammerGameTest {
    private static final String TEMPLATE = "empty";
    private static final int LANE_Z = -21700;

    private static WeaponUnit station(AbstractVehicle vehicle, String id) {
        return (WeaponUnit) vehicle.getPartUnit(id).orElseThrow();
    }

    private static void press(WeaponUnit station) {
        station.shoot(station.getCurrentWeapon().orElseThrow().getIndex(), List.of(station.aimContext()), null);
    }

    private static boolean running(WeaponUnit station) {
        return ((VehicleJammer) station.getCurrentWeapon().orElseThrow()).running();
    }

    private static float link(ServerLevel level, Vec3 at) {
        return Interference.factorAt(level, Band.RADAR, at);
    }

    /** All round: links near it die, further out not, itself stays in sight; switched to the beam it runs on, ahead only. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aJammerFloodsThenPoints(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        float[] fuel = new float[1];
        TestLanes.run(helper, LANE_Z, 12, 12, CombinedAssault.modLocation("jammer_trailer"), (seq, v) -> seq
                .thenExecute(() -> {
                    v.get().setEnergy(v.get().energyInfo.capacityUnits());
                    fuel[0] = v.get().getEnergy();
                    press(station(v.get(), "jammer"));
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    Vec3 at = v.get().position();
                    float near = link(level, at.add(0, 40, -60));
                    float far = link(level, at.add(0, 60, 120));
                    float self = VehicleSignature.radarReach(level, v.get());
                    double sight = Interference.radarSight(level, at.add(0, 0, 40));
                    helper.assertTrue(near < 0.01f && far == 1f && self == 1f && sight == 1 && v.get().getEnergy() < fuel[0],
                            "all round: near " + near + ", far " + far + ", itself " + self + ", radar beside it " + sight
                                    + ", fuel " + fuel[0] + " -> " + v.get().getEnergy());
                    station(v.get(), "jammer").switchWeapon(false, true, false);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    WeaponUnit station = station(v.get(), "jammer");
                    Vec3 from = station.aimContext().from;
                    Vec3 aim = station.worldVec().normalize();
                    float ahead = link(level, from.add(aim.scale(200)));
                    float behind = link(level, from.subtract(aim.scale(20)));
                    float beside = link(level, from.add(aim.yRot(0.5f).scale(100)));
                    double sight = Interference.radarSight(level, from.add(aim.scale(200)));
                    helper.assertTrue(running(station) && ahead < 0.01f && behind == 1f && beside == 1f && sight < 0.2,
                            "directional: running " + running(station) + ", ahead " + ahead + ", behind " + behind
                                    + ", 29 degrees off " + beside + ", radar ahead " + sight);
                    press(station);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    WeaponUnit station = station(v.get(), "jammer");
                    float ahead = link(level, station.aimContext().from.add(station.worldVec().normalize().scale(100)));
                    helper.assertTrue(!running(station) && ahead == 1f, "second press: running " + running(station) + ", ahead " + ahead);
                    v.get().setEnergy(0);
                    press(station);
                    helper.assertTrue(!running(station), "runs without fuel");
                }), at -> {
        });
    }

    /** Worked from the ground at its console: on, to the beam, the antenna round, off; out of sight of it nothing. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aJammerIsWorkedAtItsConsole(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(new UUID(0xCA_4E8L, 1), "jammer_crew"));
        TestLanes.run(helper, LANE_Z - 200, 12, 12, CombinedAssault.modLocation("jammer_trailer"), (seq, v) -> seq
                .thenIdle(40)
                .thenExecute(() -> {
                    AbstractVehicle trailer = v.get();
                    trailer.setEnergy(trailer.energyInfo.capacityUnits());
                    WeaponUnit station = station(trailer, "jammer");
                    player.setPos(TowLinks.worldPoint(trailer, Vec3.ZERO.add(-1.6, 0, 0.66)));
                    helper.assertTrue(trailer.seats.isEmpty() && !player.startRiding(trailer), "the trailer seats somebody");
                    boolean behind = work(player, trailer, "power", 0);
                    player.setPos(TowLinks.worldPoint(trailer, Vec3.ZERO.add(1.6, 0, 0.66)));
                    boolean on = work(player, trailer, "power", 0) && running(station);
                    boolean early = work(player, trailer, "aim", 0);
                    boolean beam = work(player, trailer, "mode", 0) && running(station);
                    boolean turned = work(player, trailer, "aim", 0) && work(player, trailer, "aim", 0) && work(player, trailer, "aim", 2);
                    helper.assertTrue(!behind && on && !early && beam && turned, "from behind " + behind + ", on " + on
                            + ", aimed all round " + early + ", beam " + beam + ", turned " + turned);
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    WeaponUnit station = station(v.get(), "jammer");
                    boolean off = work(player, v.get(), "power", 0) && !running(station);
                    helper.assertTrue(Math.abs(station.getYRot() - 30) < 0.5 && Math.abs(station.getXRot() + 15) < 0.5 && off,
                            "yaw " + station.getYRot() + ", pitch " + station.getXRot() + ", off " + off);
                }), at -> {
        });
    }

    private static boolean work(ServerPlayer player, AbstractVehicle vehicle, String id, int row) {
        int at = vehicle.interactions().stream().map(Interaction::id).toList().indexOf(id);
        return InteractionActions.perform(player, vehicle, InteractionActions.arg(at, 0, row));
    }

    /** The command truck jams only with its antenna up, and lowering it ends that. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 1200)
    public static void theCommandTruckJamsWithItsMastUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TestLanes.run(helper, LANE_Z - 100, 12, 12, CombinedAssault.modLocation("ural_command"), (seq, v) -> seq
                .thenExecute(() -> {
                    v.get().setEnergy(v.get().energyInfo.capacityUnits());
                    v.get().toggleEngine(true);
                    v.get().setPower(100);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    press(station(v.get(), "operator_r"));
                    helper.assertTrue(!running(station(v.get(), "operator_r")), "jams with the mast down");
                    mast(v.get()).setOn(true);
                })
                .thenIdle(260)
                .thenExecute(() -> press(station(v.get(), "operator_r")))
                .thenIdle(5)
                .thenExecute(() -> {
                    float near = link(level, v.get().position().add(120, 20, 0));
                    helper.assertTrue(running(station(v.get(), "operator_r")) && near < 0.01f, "mast up: running "
                            + running(station(v.get(), "operator_r")) + ", link " + near + ", power " + v.get().getPower());
                    mast(v.get()).setOn(false);
                })
                .thenIdle(3)
                .thenExecute(() -> helper.assertTrue(!running(station(v.get(), "operator_r")), "jams on while folding")), at -> {
        });
    }

    private static SwitchableUnit<?> mast(AbstractVehicle truck) {
        return (SwitchableUnit<?>) truck.getPartUnit("mast").orElseThrow();
    }
}

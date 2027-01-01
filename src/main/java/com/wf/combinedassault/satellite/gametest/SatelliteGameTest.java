package com.wf.combinedassault.satellite.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rocket.RocketVehicle;
import com.wf.combinedassault.satellite.SatelliteVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.orbital.api.DeorbitReason;
import com.wf.wflib.orbital.api.OrbitElements;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.SatId;
import com.wf.wflib.orbital.api.SatPayloads;
import com.wf.wflib.orbital.api.SatSpec;
import com.wf.wflib.orbital.api.Satellite;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.KineticPresets;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Each orbit test on its own lane far east of the arenas, high above everything. */
@PrefixGameTestTemplate(false)
public class SatelliteGameTest {

    private static final String TEMPLATE = "empty";
    private static final int LANE_X = 22000, LANE_PITCH = 600, ALTITUDE = 3000;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void aSatelliteAppearsAndFollowsItsOrbit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 over = over(helper, 0);
        SatId id = OrbitalNet.orbit(level, spec(), OrbitElements.leo(level.getGameTime(), over.x, over.z, 0)).id();
        Set<ChunkPos> path = new LinkedHashSet<>();
        for (int t = 0; t <= 200; t += 1) {
            path.addAll(ForcedChunks.along(at(helper, id, t), at(helper, id, t + 1)));
        }
        ForcedChunks.set(level, path, true);
        ServerPlayer player = MockPlayers.join(helper);
        Vec3[] first = new Vec3[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    stay(helper, id, player);
                    body(helper, id);
                })
                .thenExecute(() -> first[0] = body(helper, id).position())
                .thenExecuteFor(20, () -> {
                    stay(helper, id, player);
                    SatelliteVehicle body = body(helper, id);
                    double off = body.position().distanceTo(at(helper, id, 0));
                    helper.assertTrue(off < 25, "body " + off + " off its orbit");
                })
                .thenExecute(() -> {
                    SatelliteVehicle body = body(helper, id);
                    double flown = body.position().distanceTo(first[0]);
                    helper.assertTrue(flown > 150 && Math.abs(body.getY() - at(helper, id, 0).y) < 1, "flown " + flown + " " + body.position());
                    helper.assertTrue(!body.shouldBeSaved(), "saved with its chunk");
                    done(helper, id, player, path);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void aShotOffPanelStaysOff(GameTestHelper helper) {
        Orbit orbit = parked(helper, 1);
        SatId id = orbit.id;
        orbit.seq()
                .thenExecute(() -> {
                    Vec3 at = body(helper, id).position();
                    shoot(helper, at.add(2.2, 5, 0), new Vec3(0, -1, 0));
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    SatelliteVehicle body = body(helper, id);
                    helper.assertTrue(panelsLost(body) == 1, "panels lost: " + panelsLost(body) + ", " + condition(helper, id));
                    helper.assertTrue(!body.isDestroyed(), "one round on a panel killed it");
                    orbit.away();
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(bodies(helper, id).isEmpty(), "body outlived its watcher");
                    helper.assertTrue(record(helper, id).condition().solar() == 0.5f, "solar " + condition(helper, id));
                    orbit.near();
                })
                .thenWaitUntil(() -> body(helper, id))
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(panelsLost(body(helper, id)) == 1, "panel grew back");
                    String status = OrbitalNet.command(helper.getLevel(), id, "status");
                    helper.assertTrue(status.contains("lost: ") && status.contains("panel"), status);
                    orbit.done();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void aDeadBusLeavesAWreckOnTheSameOrbit(GameTestHelper helper) {
        Orbit orbit = parked(helper, 2);
        SatId id = orbit.id;
        orbit.seq()
                .thenExecute(() -> body(helper, id).hurt(helper.getLevel().damageSources().generic(), 1000))
                .thenExecuteFor(5, orbit::chase)
                .thenExecute(() -> {
                    helper.assertTrue(body(helper, id).isDestroyed(), "bus still alive");
                    helper.assertTrue(!record(helper, id).alive(), "record health " + record(helper, id).health());
                    orbit.away();
                })
                .thenIdle(10)
                .thenExecute(orbit::near)
                .thenExecuteFor(20, orbit::chase)
                .thenExecute(() -> {
                    helper.assertTrue(body(helper, id).isDestroyed(), "wreck came back whole");
                    helper.assertTrue(OrbitalNet.command(helper.getLevel(), id, "status").equals("err: satellite lost"), "took a command");
                    orbit.done();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void weaponRoundsDestroyIt(GameTestHelper helper) {
        Orbit orbit = parked(helper, 3);
        SatId id = orbit.id;
        GameTestSequence seq = orbit.seq();
        for (int i = 0; i < 12; i++) {
            seq = seq.thenExecute(() -> {
                if (record(helper, id).alive()) {
                    Vec3 at = body(helper, id).position();
                    shoot(helper, at.add(0, 3, 5), new Vec3(0, 0, -1));
                }
            }).thenExecuteFor(3, () -> {
                if (!record(helper, id).alive()) {
                    orbit.chase();
                }
            });
        }
        seq.thenExecute(() -> {
            helper.assertTrue(!record(helper, id).alive() && body(helper, id).isDestroyed(),
                    "after 12 rounds: record " + record(helper, id).health() + ", hull " + body(helper, id).getHealth());
            orbit.done();
        }).thenSucceed();
    }

    /** No player near: a rocket is a {@code wflib:satellite_watchers} entity. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void anUncrewedRocketBringsUpTheBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 over = over(helper, 4);
        SatId id = park(helper, over);
        Set<ChunkPos> chunks = new LinkedHashSet<>(ForcedChunks.along(over, over.add(120, 0, 0)));
        ForcedChunks.set(level, chunks, true);
        RocketVehicle[] rocket = new RocketVehicle[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(bodies(helper, id).isEmpty(), "body with nothing near");
                    rocket[0] = RocketVehicle.assemble(level, CombinedAssault.modLocation("soyuz_payload"), over.add(100, 0, 0), 0);
                })
                .thenWaitUntil(() -> body(helper, id))
                .thenExecute(() -> {
                    rocket[0].stages().forEach(RocketVehicle::discard);
                    OrbitalNet.deorbit(level, id, DeorbitReason.REMOVED);
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 600)
    public static void aLooseSatelliteFallsAndIsSaved(GameTestHelper helper) {
        TestLanes.run(helper, -1700, 8, 8, CombinedAssault.modLocation("sat_lacrosse"), (seq, v) -> seq
                .thenExecute(() -> v.get().setPos(v.get().position().add(0, 12, 0)))
                .thenIdle(60)
                .thenExecute(() -> {
                    SatelliteVehicle loose = (SatelliteVehicle) v.get();
                    double floor = Math.floor(loose.getY());
                    helper.assertTrue(!loose.bound() && loose.onGround() && !loose.isDestroyed(),
                            "at " + loose.position() + " floor " + floor + " hp " + loose.getHealth());
                    loose.getPartUnits().get(0).setHealth(0);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    CompoundTag saved = new CompoundTag();
                    helper.assertTrue(v.get().shouldBeSaved() && v.get().saveAsPassenger(saved), "not saved");
                    v.get().discard();
                    SatelliteVehicle loaded = (SatelliteVehicle) EntityType.loadEntityRecursive(saved, helper.getLevel(), e -> e);
                    helper.assertTrue(loaded != null, "did not load");
                    helper.getLevel().addFreshEntity(loaded);
                    helper.assertTrue(panelsLost(loaded) == 1, "panel grew back");
                    loaded.discard();
                }), at -> {
        });
    }

    private record Orbit(GameTestHelper helper, SatId id, ServerPlayer player, Set<ChunkPos> chunks) {
        GameTestSequence seq() {
            return helper.startSequence()
                    .thenWaitUntil(() -> body(helper, id))
                    .thenIdle(5);
        }

        void away() {
            move(helper, player, id, 400);
        }

        void near() {
            move(helper, player, id, 100);
        }

        /** A dead bird unparks. */
        void chase() {
            stay(helper, id, player);
        }

        void done() {
            SatelliteGameTest.done(helper, id, player, chunks);
        }
    }

    private static Orbit parked(GameTestHelper helper, int lane) {
        Vec3 over = over(helper, lane);
        Set<ChunkPos> chunks = new LinkedHashSet<>(ForcedChunks.along(over.add(-16, 0, 0), over.add(2000, 0, 0)));
        ForcedChunks.set(helper.getLevel(), chunks, true);
        SatId id = park(helper, over);
        ServerPlayer player = MockPlayers.join(helper);
        move(helper, player, id, 100);
        return new Orbit(helper, id, player, chunks);
    }

    private static SatId park(GameTestHelper helper, Vec3 over) {
        ServerLevel level = helper.getLevel();
        OrbitElements elements = new OrbitElements(level.getGameTime(), over.y, over.x, over.z, 0.0, 0.5, 2400.0, 0.0);
        SatId id = OrbitalNet.orbit(level, spec(), elements).id();
        helper.assertTrue(OrbitalNet.park(level, id, over.x, over.z), "could not park");
        return id;
    }

    private static SatSpec spec() {
        return SatSpec.of(SatPayloads.RECON_RADAR).body(CombinedAssault.modLocation("sat_lacrosse"));
    }

    private static Vec3 over(GameTestHelper helper, int lane) {
        Vec3 origin = helper.absoluteVec(new Vec3(0.5, 0, 0.5));
        return new Vec3(origin.x + LANE_X + lane * LANE_PITCH, ALTITUDE, origin.z);
    }

    private static Satellite record(GameTestHelper helper, SatId id) {
        return OrbitalNet.record(helper.getLevel(), id);
    }

    private static String condition(GameTestHelper helper, SatId id) {
        return String.valueOf(record(helper, id).condition());
    }

    private static Vec3 at(GameTestHelper helper, SatId id, int ahead) {
        return record(helper, id).position(Ground.of(helper.getLevel()), helper.getLevel().getGameTime() + ahead);
    }

    private static List<SatelliteVehicle> bodies(GameTestHelper helper, SatId id) {
        Vec3 at = at(helper, id, 0);
        return helper.getLevel().getEntitiesOfClass(SatelliteVehicle.class, new AABB(at, at).inflate(32),
                body -> body.satId() == id.value());
    }

    private static SatelliteVehicle body(GameTestHelper helper, SatId id) {
        List<SatelliteVehicle> found = bodies(helper, id);
        helper.assertTrue(found.size() == 1, "bodies: " + found.size());
        return found.get(0);
    }

    private static int panelsLost(SatelliteVehicle body) {
        return (body.lost("left_panel") ? 1 : 0) + (body.lost("right_panel") ? 1 : 0);
    }

    private static void move(GameTestHelper helper, ServerPlayer player, SatId id, double away) {
        Vec3 at = at(helper, id, 0);
        player.moveTo(at.x, at.y + 3, at.z + away);
    }

    private static void stay(GameTestHelper helper, SatId id, ServerPlayer player) {
        move(helper, player, id, 40);
    }

    private static void shoot(GameTestHelper helper, Vec3 from, Vec3 dir) {
        ServerLevel level = helper.getLevel();
        ArmorStand shooter = new ArmorStand(level, from.x, from.y + 20, from.z);
        shooter.setInvisible(true);
        shooter.setNoGravity(true);
        level.addFreshEntity(shooter);
        KineticPreset preset = KineticPresets.get(Ids.parse("wflib:12.7x99/ball"));
        Rounds.launch(level, preset, from, dir.scale(preset.muzzleSpeed()), shooter, null, 1.0f, 0, 0);
    }

    private static void done(GameTestHelper helper, SatId id, ServerPlayer player, Set<ChunkPos> chunks) {
        OrbitalNet.deorbit(helper.getLevel(), id, DeorbitReason.REMOVED);
        MockPlayers.remove(player);
        ForcedChunks.set(helper.getLevel(), chunks, false);
    }
}

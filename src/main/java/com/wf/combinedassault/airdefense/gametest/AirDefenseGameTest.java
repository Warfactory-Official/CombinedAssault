package com.wf.combinedassault.airdefense.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.airdefense.AirDefense;
import com.wf.combinedassault.airdefense.AirDefenseActions;
import com.wf.combinedassault.indirect.gametest.HimarsGameTest;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.map.Supply;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.gametest.TrainGameTest;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.combinedassault.weapon.VehicleMissile;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.combinedassault.weapon.part.StationActions;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.missile.api.InterceptBattery;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissileModels;
import com.wf.wflib.missile.api.MissilePresets;
import com.wf.wflib.missile.api.SimMissile;
import com.wf.wflib.missile.api.SimMissileManager;
import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.recon.api.ReconBound;
import com.wf.wflib.recon.api.ReconContent;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconOwners;
import com.wf.wflib.testkit.api.ForcedChunks;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;
import com.wf.wflib.platform.ids.Ids;

@PrefixGameTestTemplate(false)
public class AirDefenseGameTest {

    private static final String TEMPLATE = "empty";
    private static final ResourceLocation MIM104 = CombinedAssault.modLocation("mim104");
    private static final Item INTERCEPTOR = item("missile_interceptor_hypersonic");
    private static final Item BALLISTIC = item("missile_ballistic");
    private static final Item GMLRS = item("missile_gmlrs");
    private static final Item CRUISE = item("missile_cruise");
    private static final int LANE_Z = -1500, LANE_PITCH = -48, FLOOR_X = 3, FLOOR_Z = 10;
    private static final Vec3 THREAT_FROM = new Vec3(10, 60, 0);
    private static final Vec3 THREAT_TO = new Vec3(10, 260, 0);
    private static final int DEADLINE = 250;

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.get(Ids.of("wflib", path));
    }

    private static void onLane(GameTestHelper helper, int lane, TestLanes.Body body) {
        TestLanes.run(helper, LANE_Z + lane * LANE_PITCH, FLOOR_X, FLOOR_Z, MIM104, body, at -> {
        });
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void theCanistersTakeFourLargeRounds(GameTestHelper helper) {
        onLane(helper, 0, (seq, v) -> seq.thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            MissileHolderUnit rack = rack(helper, vehicle);
            boolean pod = MissileHolderUnit.tryLoad(vehicle, new ItemStack(GMLRS));
            boolean medium = MissileHolderUnit.tryLoad(vehicle, new ItemStack(CRUISE));
            int taken = 0;
            for (int i = 0; i < 5; i++) {
                taken += MissileHolderUnit.tryLoad(vehicle, new ItemStack(i % 2 == 0 ? INTERCEPTOR : BALLISTIC)) ? 1 : 0;
            }
            // The trailer settles on its legs: stations are checked against the launcher's bore, not world +Z.
            Vec3 bore = launcher(helper, vehicle).worldVec();
            List<String> stations = new ArrayList<>();
            for (int i = 0; i < rack.getCapacity(); i++) {
                MissileHolderUnit.StationPose station = rack.station(i);
                if (station == null) {
                    stations.add(i + ": none");
                } else if (new Vec3(forward(station)).dot(bore) < 0.999) {
                    stations.add(i + ": faces " + forward(station) + ", bore " + bore);
                }
            }
            helper.assertFalse(pod || medium, "the canisters took a " + (pod ? "GMLRS" : "medium cruise missile"));
            helper.assertTrue(rack.getCapacity() == 4 && taken == 4,
                    "rack of " + rack.getCapacity() + " took " + taken + " of 5 large rounds");
            helper.assertTrue(stations.isEmpty(), "stations off the launcher bore: " + stations);
        }));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400,
            batch = "airdefence_intercept_missile")
    public static void unmannedItInterceptsAHostileMissile(GameTestHelper helper) {
        MissileEntity[] threat = new MissileEntity[1];
        int[] ticks = {0};
        onLane(helper, 1, (seq, v) -> seq.thenExecute(() -> {
            WeaponUnit launcher = launcher(helper, v.get());
            HimarsGameTest.seed(helper, rack(helper, v.get()), INTERCEPTOR, BALLISTIC);
            launcher.airDefense().setMode(AirDefense.Mode.AUTO);
            launcher.airDefense().setSource(AirDefense.Source.ORGANIC);
            threat[0] = threat(helper, v.get());
        }).thenWaitUntil(() -> {
            Vec3 hold = v.get().position().add(THREAT_FROM);
            threat[0].moveTo(hold.x, hold.y, hold.z, 0.0f, 0.0f);
            threat[0].setDeltaMovement(Vec3.ZERO);
            helper.assertTrue(fired(helper, v.get()) != null || ++ticks[0] >= DEADLINE, "waiting");
        }).thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            WeaponUnit launcher = launcher(helper, vehicle);
            MissileEntity interceptor = fired(helper, vehicle);
            String picture = picture(helper, launcher);
            float elevation = -launcher.worldRot().x;
            UUID lock = interceptor == null ? null : interceptor.interceptor().lockTarget();
            boolean ballisticKept = rack(helper, vehicle).count(BALLISTIC) == 1;
            InterceptBattery.State state = launcher.airDefense().state();
            cleanUp(helper, vehicle, threat[0]);
            helper.assertTrue(interceptor != null, "no interceptor fired; state " + state + ", picture " + picture);
            helper.assertTrue(threat[0].getUUID().equals(lock), "interceptor locked on "
                    + TestLanes.describe(helper, lock, vehicle) + ", not the threat");
            helper.assertTrue(elevation >= 19.5f && elevation <= 80.5f,
                    String.format(Locale.ROOT, "launched at %.1f deg, outside 20..80", elevation));
            helper.assertTrue(ballisticKept, "the battery fired the ballistic round");
        }));
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400,
            batch = "airdefence_intercept_uav")
    public static void unmannedItInterceptsAHostileUav(GameTestHelper helper) {
        AbstractVehicle[] uav = new AbstractVehicle[1];
        int[] ticks = {0};
        onLane(helper, 5, (seq, v) -> seq.thenExecute(() -> {
            WeaponUnit launcher = launcher(helper, v.get());
            HimarsGameTest.seed(helper, rack(helper, v.get()), INTERCEPTOR);
            launcher.airDefense().setMode(AirDefense.Mode.AUTO);
            launcher.airDefense().setSource(AirDefense.Source.ORGANIC);
            uav[0] = TestLanes.spawn(helper, CombinedAssault.modLocation("mavic"), v.get().position().add(THREAT_FROM));
        }).thenWaitUntil(() -> {
            Vec3 hold = v.get().position().add(THREAT_FROM);
            uav[0].moveTo(hold.x, hold.y, hold.z, 0.0f, 0.0f);
            uav[0].setDeltaMovement(Vec3.ZERO);
            helper.assertTrue(fired(helper, v.get()) != null || ++ticks[0] >= DEADLINE, "waiting");
        }).thenExecute(() -> {
            WeaponUnit launcher = launcher(helper, v.get());
            MissileEntity interceptor = fired(helper, v.get());
            String picture = picture(helper, launcher);
            UUID lock = interceptor == null ? null : interceptor.interceptor().lockTarget();
            InterceptBattery.State state = launcher.airDefense().state();
            cleanUp(helper, v.get(), uav[0]);
            helper.assertTrue(interceptor != null, "no interceptor fired; state " + state + ", picture " + picture);
            helper.assertTrue(uav[0].getUUID().equals(lock), "interceptor locked on "
                    + TestLanes.describe(helper, lock, v.get()) + ", not the UAV");
        }));
    }

    /** AUTO on the network picture with no radar on the side's net: holds fire. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void networkSourceWithoutCoverageHolds(GameTestHelper helper) {
        MissileEntity[] threat = new MissileEntity[1];
        onLane(helper, 2, (seq, v) -> seq.thenExecute(() -> {
            WeaponUnit launcher = launcher(helper, v.get());
            HimarsGameTest.seed(helper, rack(helper, v.get()), INTERCEPTOR);
            launcher.airDefense().setMode(AirDefense.Mode.AUTO);
            threat[0] = threat(helper, v.get());
        }).thenIdle(80).thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            MissileEntity interceptor = fired(helper, vehicle);
            InterceptBattery.State state = launcher(helper, vehicle).airDefense().state();
            cleanUp(helper, vehicle, threat[0]);
            helper.assertTrue(interceptor == null, "fired with no radar coverage");
            helper.assertTrue(state == InterceptBattery.State.NO_PICTURE, "state " + state + ", not NO_PICTURE");
        }));
    }

    /** Operator's lock: the racked interceptor homes on it and leaves along its canister. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void aLockedInterceptorLeavesAlongItsCanister(GameTestHelper helper) {
        MissileEntity[] threat = new MissileEntity[1];
        onLane(helper, 3, (seq, v) -> seq.thenExecute(() -> {
            WeaponUnit launcher = launcher(helper, v.get());
            HimarsGameTest.seed(helper, rack(helper, v.get()), BALLISTIC, INTERCEPTOR);
            launcher.setXAimRot(-40);
            threat[0] = threat(helper, v.get());
        }).thenIdle(30).thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            WeaponUnit launcher = launcher(helper, vehicle);
            MissileHolderUnit rack = rack(helper, vehicle);
            Vector3f canister = forward(rack.station(1));
            VehicleMissile missile = (VehicleMissile) launcher.getIndexedWeapons().get(0);
            missile.selectRound(INTERCEPTOR.getDefaultInstance());
            missile.tick();
            launcher.setLockedEntity(threat[0]);
            AimContext aim = new AimContext();
            aim.position = threat[0].position();
            missile.shoot(new ArrayList<>(List.of(aim)), null);
            MissileEntity interceptor = fired(helper, vehicle);
            // Launch impulse: what the rail added to the trailer's own motion.
            Vec3 impulse = interceptor == null ? Vec3.ZERO
                    : interceptor.getDeltaMovement().subtract(vehicle.getDeltaMovement()).normalize();
            double off = Math.toDegrees(Math.acos(Math.min(1.0, impulse.dot(new Vec3(canister)))));
            UUID lock = interceptor == null ? null : interceptor.interceptor().lockTarget();
            int ballistic = rack.count(BALLISTIC);
            cleanUp(helper, vehicle, threat[0]);
            helper.assertTrue(interceptor != null, "no interceptor left");
            helper.assertTrue(threat[0].getUUID().equals(lock), "interceptor locked on " + lock + ", not the lock");
            helper.assertTrue(off <= 1.0, String.format(Locale.ROOT,
                    "left %.1f deg off its canister: impulse %s, canister %s", off, impulse, canister));
            helper.assertTrue(ballistic == 1, "the ballistic round left instead");
        }));
    }

    /** Probe: claim stamps the player's side on the launcher; another side may not change settings; fire mode is a setting. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void theProbeClaimsForTheSideAndLocksOthersOut(GameTestHelper helper) {
        onLane(helper, 4, (seq, v) -> seq.thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            WeaponUnit launcher = launcher(helper, vehicle);
            ServerPlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
            player.setGameMode(GameType.SURVIVAL);
            player.moveTo(vehicle.position().add(2, 0, 0));
            var scoreboard = helper.getLevel().getScoreboard();
            PlayerTeam red = scoreboard.addPlayerTeam("ad_red");
            PlayerTeam blue = scoreboard.addPlayerTeam("ad_blue");
            scoreboard.addPlayerToTeam(player.getScoreboardName(), red);
            UUID redSide = ReconOwners.owningEntity(player);
            ProbeActions.performEntity(player, vehicle, AirDefenseActions.CLAIM, 1);
            UUID claimed = vehicle.getSide();
            ProbeActions.performEntity(player, vehicle, AirDefenseActions.FIRE_MODE,
                    AirDefenseActions.arg(launcher.getIndex(), AirDefense.FireMode.EARLY.ordinal()));
            AirDefense.FireMode fireMode = launcher.airDefense().fireMode();
            scoreboard.addPlayerToTeam(player.getScoreboardName(), blue);
            ProbeActions.performEntity(player, vehicle, AirDefenseActions.MODE,
                    AirDefenseActions.arg(launcher.getIndex(), AirDefense.Mode.AUTO.ordinal()));
            AirDefense.Mode mode = launcher.airDefense().mode();
            scoreboard.removePlayerFromTeam(player.getScoreboardName());
            scoreboard.removePlayerTeam(red);
            scoreboard.removePlayerTeam(blue);
            helper.assertTrue(redSide != null && redSide.equals(claimed),
                    "claimed " + claimed + ", player's side " + redSide);
            helper.assertTrue(fireMode == AirDefense.FireMode.EARLY, "the owner could not switch fire mode: " + fireMode);
            helper.assertTrue(mode == AirDefense.Mode.MANUAL, "another side switched the launcher to " + mode);
        }));
    }

    /** Radar at 10km covers a 20km shot; EARLY engages from the network track before it enters the 2km close ring. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 2000,
            batch = "airdefence_early")
    public static void earlyModeFiresOnTheNetworkPictureBeforeCloseRange(GameTestHelper helper) {
        UUID side = UUID.fromString("00000000-0000-0000-0000-00000000ad01");
        UUID[] threatId = new UUID[1];
        BlockPos[] radarPos = new BlockPos[1];
        double[] firedDistance = {-1.0};
        double[] firstTrackDistance = {-1.0};
        int[] ticks = {0};
        onLane(helper, 8, (seq, v) -> seq.thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            WeaponUnit launcher = launcher(helper, vehicle);
            ServerLevel level = helper.getLevel();
            vehicle.setSide(side);
            BlockPos node = vehicle.blockPosition().offset(0, 6, 0);
            ReconNet.registerNode(level, node, ReconNet.netId(side), 64, 0, true, "test");
            ReconNet.holdNode(level, node, ReconNet.netId(side));
            BlockPos radar = vehicle.blockPosition().offset(0, 4, 0);
            radarPos[0] = radar;
            level.setBlockAndUpdate(radar, ReconContent.earlyWarningRadar().defaultBlockState());
            helper.assertTrue(level.getBlockEntity(radar) instanceof ReconBound,
                    "early warning radar has no block entity");
            ((ReconBound) level.getBlockEntity(radar)).bindNet(side);
            HimarsGameTest.seed(helper, rack(helper, vehicle), INTERCEPTOR);
            launcher.airDefense().setMode(AirDefense.Mode.AUTO);
            launcher.airDefense().setSource(AirDefense.Source.NETWORK);
            launcher.airDefense().setFireMode(AirDefense.FireMode.EARLY);
            SimMissile sm = new SimMissile();
            sm.id = UUID.randomUUID();
            sm.pos = new Vec3(vehicle.getX() + 20000.0, 300.0, vehicle.getZ());
            sm.simY = 300.0;
            sm.target = new Vec3(vehicle.getX(), vehicle.getY(), vehicle.getZ());
            sm.speed = 12.0;
            sm.cruiseMode = MissileEntity.CruiseMode.HIGH_ALTITUDE;
            sm.cruiseAltitude = 300.0;
            sm.modelId = MissileModels.defaultId();
            sm.detonationId = Warheads.rl("inert");
            sm.fuel = 3000;
            sm.fuelCapacity = 3000;
            sm.rcs = 1.0f;
            sm.lastGameTime = level.getGameTime();
            sm.role = SimMissile.Role.NORMAL;
            SimMissileManager.tier(level).add(sm);
            threatId[0] = sm.id;
        }).thenWaitUntil(() -> {
            AbstractVehicle vehicle = v.get();
            ServerLevel level = helper.getLevel();
            SimMissile threat = SimMissileManager.find(level, threatId[0]);
            double dist = threat == null ? -1.0
                    : Math.hypot(threat.pos.x - vehicle.getX(), threat.pos.z - vehicle.getZ());
            if (threat != null && !ReconNet.picture(level, ReconNet.netId(side)).tracks().isEmpty()
                    && firstTrackDistance[0] < 0.0) {
                firstTrackDistance[0] = dist;
                helper.assertTrue(dist <= 10_050.0,
                        "radar saw the missile at " + dist + " blocks, past its 10km coverage");
            }
            SimMissile shot = null;
            for (SimMissile rec : SimMissileManager.tier(level).view()) {
                if (rec.role == SimMissile.Role.INTERCEPTOR) {
                    shot = rec;
                    break;
                }
            }
            if (shot != null) {
                firedDistance[0] = dist;
            }
            helper.assertTrue(shot != null || ++ticks[0] >= 1600,
                    "waiting for early shot; state " + launcher(helper, vehicle).airDefense().state());
        }).thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            ServerLevel level = helper.getLevel();
            SimMissile shot = null;
            for (SimMissile rec : SimMissileManager.tier(level).view()) {
                if (rec.role == SimMissile.Role.INTERCEPTOR) {
                    shot = rec;
                    break;
                }
            }
            InterceptBattery.State state = launcher(helper, vehicle).airDefense().state();
            List<String> tracks = ReconNet.picture(level, ReconNet.netId(side)).tracks().stream()
                    .map(t -> t.guess() + "/" + t.quality() + "@" + Math.round(t.distanceSqTo(
                            vehicle.getX(), vehicle.getY(), vehicle.getZ()))).toList();
            for (SimMissile rec : new ArrayList<>(SimMissileManager.tier(level).view())) {
                if (rec.id.equals(threatId[0]) || rec.role == SimMissile.Role.INTERCEPTOR) {
                    SimMissileManager.tier(level).remove(rec);
                }
            }
            if (radarPos[0] != null) {
                level.setBlockAndUpdate(radarPos[0], Blocks.AIR.defaultBlockState());
            }
            level.getEntitiesOfClass(MissileEntity.class, new AABB(vehicle.blockPosition()).inflate(128),
                    m -> vehicle.getUUID().equals(m.getControlId())).forEach(Entity::discard);
            helper.assertTrue(shot != null, "no early interceptor launched; state " + state + ", tracks " + tracks);
            helper.assertTrue(threatId[0].equals(shot.interceptTarget), "interceptor targeted "
                    + shot.interceptTarget + ", not the threat " + threatId[0]);
            helper.assertTrue(firedDistance[0] > 2000.0, "fired at " + firedDistance[0] + " blocks, inside 2km");
            helper.assertTrue(firedDistance[0] <= 10_050.0, "fired beyond radar coverage: " + firedDistance[0]);
            helper.assertTrue(Math.abs(shot.speed - 18.0) < 1.0e-6,
                    "interceptor speed " + shot.speed + ", not the hypersonic preset");
        }));
    }

    /** CLOSE keeps to line-of-sight: a track 9km away stays unfired. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 1500,
            batch = "airdefence_close")
    public static void closeModeIgnoresTheDistantNetworkPicture(GameTestHelper helper) {
        UUID side = UUID.fromString("00000000-0000-0000-0000-00000000ad02");
        UUID[] threatId = new UUID[1];
        BlockPos[] radarPos = new BlockPos[1];
        onLane(helper, 9, (seq, v) -> seq.thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            WeaponUnit launcher = launcher(helper, vehicle);
            ServerLevel level = helper.getLevel();
            vehicle.setSide(side);
            BlockPos node = vehicle.blockPosition().offset(0, 6, 0);
            ReconNet.registerNode(level, node, ReconNet.netId(side), 64, 0, true, "test");
            ReconNet.holdNode(level, node, ReconNet.netId(side));
            BlockPos radar = vehicle.blockPosition().offset(0, 4, 0);
            radarPos[0] = radar;
            level.setBlockAndUpdate(radar, ReconContent.earlyWarningRadar().defaultBlockState());
            ((ReconBound) level.getBlockEntity(radar)).bindNet(side);
            HimarsGameTest.seed(helper, rack(helper, vehicle), INTERCEPTOR);
            launcher.airDefense().setMode(AirDefense.Mode.AUTO);
            launcher.airDefense().setSource(AirDefense.Source.NETWORK);
            launcher.airDefense().setFireMode(AirDefense.FireMode.CLOSE);
            SimMissile sm = new SimMissile();
            sm.id = UUID.randomUUID();
            sm.pos = new Vec3(vehicle.getX() + 20000.0, 300.0, vehicle.getZ());
            sm.simY = 300.0;
            sm.target = new Vec3(vehicle.getX(), vehicle.getY(), vehicle.getZ());
            sm.speed = 12.0;
            sm.cruiseMode = MissileEntity.CruiseMode.HIGH_ALTITUDE;
            sm.cruiseAltitude = 300.0;
            sm.modelId = MissileModels.defaultId();
            sm.detonationId = Warheads.rl("inert");
            sm.fuel = 3000;
            sm.fuelCapacity = 3000;
            sm.rcs = 1.0f;
            sm.lastGameTime = level.getGameTime();
            sm.role = SimMissile.Role.NORMAL;
            SimMissileManager.tier(level).add(sm);
            threatId[0] = sm.id;
        }).thenIdle(900).thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            ServerLevel level = helper.getLevel();
            boolean tracked = !ReconNet.picture(level, ReconNet.netId(side)).tracks().isEmpty();
            boolean launched = SimMissileManager.tier(level).view().stream()
                    .anyMatch(rec -> rec.role == SimMissile.Role.INTERCEPTOR);
            SimMissile threat = SimMissileManager.find(level, threatId[0]);
            double dist = threat == null ? -1.0
                    : Math.hypot(threat.pos.x - vehicle.getX(), threat.pos.z - vehicle.getZ());
            for (SimMissile rec : new ArrayList<>(SimMissileManager.tier(level).view())) {
                if (rec.id.equals(threatId[0]) || rec.role == SimMissile.Role.INTERCEPTOR) {
                    SimMissileManager.tier(level).remove(rec);
                }
            }
            if (radarPos[0] != null) {
                level.setBlockAndUpdate(radarPos[0], Blocks.AIR.defaultBlockState());
            }
            helper.assertTrue(tracked, "radar had no track to test CLOSE against");
            helper.assertTrue(!launched, "CLOSE launched at " + dist + " blocks from a network track");
        }));
    }

    /** Probe on foot: carried round -> that canister only; unload hands it back; a pod round does not fit. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void theProbeLoadsAndEmptiesOneCanister(GameTestHelper helper) {
        onLane(helper, 6, (seq, v) -> seq.thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            MissileHolderUnit rack = rack(helper, vehicle);
            ServerPlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.moveTo(vehicle.position().add(2, 0, 0));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(GMLRS));
            ProbeActions.performEntity(player, vehicle, StationActions.LOAD, StationActions.holder(rack.getIndex(), 2));
            boolean pod = !rack.round(2).isEmpty();
            player.getInventory().add(new ItemStack(INTERCEPTOR, 2));
            ProbeActions.performEntity(player, vehicle, StationActions.LOAD, StationActions.holder(rack.getIndex(), 2));
            boolean[] loaded = {!rack.round(0).isEmpty(), !rack.round(1).isEmpty(), rack.round(2).is(INTERCEPTOR),
                    !rack.round(3).isEmpty()};
            int carried = player.getInventory().countItem(INTERCEPTOR);
            ProbeActions.performEntity(player, vehicle, StationActions.UNLOAD, StationActions.holder(rack.getIndex(), 2));
            boolean emptied = rack.round(2).isEmpty();
            int back = player.getInventory().countItem(INTERCEPTOR);
            player.getInventory().clearContent();
            helper.assertFalse(pod, "canister 2 took a GMLRS pod round");
            helper.assertTrue(!loaded[0] && !loaded[1] && loaded[2] && !loaded[3] && carried == 1,
                    "load: canisters " + Arrays.toString(loaded) + ", carried " + carried);
            helper.assertTrue(emptied && back == 2, "unload: emptied " + emptied + ", carried " + back);
        }));
    }

    /** Empty-handed: load draws from the vehicle's hold (one round per click, hold shrinks); carried rounds win over the hold. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void theProbeLoadsACanisterFromStorage(GameTestHelper helper) {
        onLane(helper, 7, (seq, v) -> seq.thenExecute(() -> {
            AbstractVehicle vehicle = v.get();
            MissileHolderUnit rack = rack(helper, vehicle);
            ServerPlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.moveTo(vehicle.position().add(2, 0, 0));
            vehicle.setItem(0, new ItemStack(GMLRS, 4));
            vehicle.setItem(1, new ItemStack(INTERCEPTOR, 2));
            ProbeActions.performEntity(player, vehicle, StationActions.LOAD, StationActions.holder(rack.getIndex(), 0));
            ProbeActions.performEntity(player, vehicle, StationActions.LOAD, StationActions.holder(rack.getIndex(), 1));
            boolean fromHold = rack.round(0).is(INTERCEPTOR) && rack.round(1).is(INTERCEPTOR)
                    && vehicle.getItem(1).isEmpty() && vehicle.getItem(0).getCount() == 4;
            player.getInventory().add(new ItemStack(BALLISTIC));
            vehicle.setItem(1, new ItemStack(INTERCEPTOR));
            ProbeActions.performEntity(player, vehicle, StationActions.LOAD, StationActions.holder(rack.getIndex(), 2));
            boolean carriedFirst = rack.round(2).is(BALLISTIC) && vehicle.getItem(1).getCount() == 1;
            player.getInventory().clearContent();
            vehicle.clearContent();
            helper.assertTrue(fromHold, "hold -> canisters 0, 1: " + rack.round(0) + ", " + rack.round(1) + ", hold "
                    + vehicle.getItem(0) + " / " + vehicle.getItem(1));
            helper.assertTrue(carriedFirst, "carried round not preferred: canister 2 " + rack.round(2) + ", hold "
                    + vehicle.getItem(1));
        }));
    }

    private static MissileEntity threat(GameTestHelper helper, AbstractVehicle vehicle) {
        Vec3 from = vehicle.position().add(THREAT_FROM);
        MissileEntity threat = MissilePresets.get(MissilePresets.rl("cruise"))
                .build(helper.getLevel(), vehicle.position().add(THREAT_TO));
        threat.moveTo(from.x, from.y, from.z, 0.0f, 0.0f);
        helper.getLevel().addFreshEntity(threat);
        return threat;
    }

    private static String picture(GameTestHelper helper, WeaponUnit launcher) {
        return ReconNet.picture(helper.getLevel(), launcher.airDefense().netId()).tracks().stream()
                .map(t -> t.guess() + "/" + t.quality() + "/" + t.iff()).toList().toString();
    }

    @Nullable
    private static MissileEntity fired(GameTestHelper helper, AbstractVehicle vehicle) {
        return helper.getLevel().getEntitiesOfClass(MissileEntity.class, vehicle.getBoundingBox().inflate(64),
                        m -> m.interceptor().isActive() && vehicle.getUUID().equals(m.getControlId()))
                .stream().findFirst().orElse(null);
    }

    private static void cleanUp(GameTestHelper helper, AbstractVehicle vehicle, Entity threat) {
        helper.getLevel().getEntitiesOfClass(MissileEntity.class, vehicle.getBoundingBox().inflate(64),
                m -> vehicle.getUUID().equals(m.getControlId())).forEach(Entity::discard);
        threat.discard();
    }

    private static Vector3f forward(MissileHolderUnit.StationPose station) {
        return station.forward();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 800,
            batch = "airdefence_rail_launcher")
    public static void aRailLauncherInterceptsFromTheTrack(GameTestHelper helper) {
        railIntercept(helper, 30, false);
    }

    /** Never higher than the wire, and still intercepts. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 800,
            batch = "airdefence_rail_launcher_wire")
    public static void aRailLauncherInterceptsUnderTheWire(GameTestHelper helper) {
        railIntercept(helper, 40, true);
    }

    private static void railIntercept(GameTestHelper helper, int lane, boolean wire) {
        ServerLevel level = helper.getLevel();
        RailLevel rail = RailLevel.get(level);
        Vec3 from = TrainGameTest.lane(helper, lane);
        List<ChunkPos> chunks = ForcedChunks.along(from, from.add(0, 0, 60));
        ForcedChunks.set(level, chunks, true);
        int[] edge = new int[1];
        int[] ticks = {0};
        float[] highest = {0};
        RailCar[] car = new RailCar[1];
        MissileEntity[] threat = new MissileEntity[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                .thenExecute(() -> {
                    edge[0] = TrainGameTest.lay(helper, from, 60);
                    car[0] = TrainGameTest.car(helper, "rail_mim104", from.add(0, 0.5, 30));
                    if (wire) {
                        helper.assertTrue(rail.electrify(edge[0], Supply.OVERHEAD, true) == null, "no room for the wire");
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(car[0].isRailed(), "not on the track"))
                .thenExecute(() -> {
                    int taken = 0;
                    for (int i = 0; i < 5; i++) {
                        taken += MissileHolderUnit.tryLoad(car[0], new ItemStack(INTERCEPTOR)) ? 1 : 0;
                    }
                    helper.assertTrue(taken == 4, "took " + taken + " of 5 interceptors");
                    launcher(helper, car[0]).airDefense().setMode(AirDefense.Mode.AUTO);
                    launcher(helper, car[0]).airDefense().setSource(AirDefense.Source.ORGANIC);
                    threat[0] = threat(helper, car[0]);
                })
                .thenWaitUntil(() -> {
                    float raised = -launcher(helper, car[0]).getXRot();
                    highest[0] = Math.max(highest[0], raised);
                    Vec3 hold = car[0].position().add(THREAT_FROM);
                    threat[0].moveTo(hold.x, hold.y, hold.z, 0.0f, 0.0f);
                    threat[0].setDeltaMovement(Vec3.ZERO);
                    helper.assertTrue(fired(helper, car[0]) != null || ++ticks[0] >= DEADLINE, "waiting");
                })
                .thenExecute(() -> {
                    MissileEntity interceptor = fired(helper, car[0]);
                    UUID lock = interceptor == null ? null : interceptor.interceptor().lockTarget();
                    String seen = launcher(helper, car[0]).airDefense().state() + ", " + picture(helper, launcher(helper, car[0]));
                    boolean railed = car[0].isRailed();
                    int left = rack(helper, car[0]).count(INTERCEPTOR);
                    cleanUp(helper, car[0], threat[0]);
                    car[0].discard();
                    helper.assertTrue(interceptor != null, "no interceptor fired; " + seen);
                    helper.assertTrue(threat[0].getUUID().equals(lock), "locked on " + lock);
                    helper.assertTrue(wire ? highest[0] < 20.1 : highest[0] > 40, "raised to " + highest[0]);
                    helper.assertTrue(railed && left == 3, "railed " + railed + ", interceptors left " + left);
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    ForcedChunks.set(level, chunks, false);
                })
                .thenSucceed();
    }

    private static MissileHolderUnit rack(GameTestHelper helper, AbstractVehicle vehicle) {
        helper.assertTrue(vehicle.getPartUnit("canisters").orElse(null) instanceof MissileHolderUnit,
                "the MIM-104 has no canisters");
        return (MissileHolderUnit) vehicle.getPartUnit("canisters").get();
    }

    private static WeaponUnit launcher(GameTestHelper helper, AbstractVehicle vehicle) {
        helper.assertTrue(vehicle.getPartUnit("launcher").orElse(null) instanceof WeaponUnit unit
                && unit.airDefense() != null, "the MIM-104 has no air defence launcher");
        return (WeaponUnit) vehicle.getPartUnit("launcher").get();
    }
}

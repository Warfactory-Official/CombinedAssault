package com.wf.combinedassault.crane.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.crane.BoomCrane;
import com.wf.combinedassault.crane.BoomCraneData;
import com.wf.combinedassault.crane.BoomCraneState;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.rail.RailLevel;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.rail.gametest.TrainGameTest;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowMode;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import com.wf.wflib.testkit.api.ForcedChunks;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

@PrefixGameTestTemplate(false)
public final class BoomCraneGameTest {

    private static final String LOCKED = "vehicle.combinedassault.crane.outriggers_locked";
    /** Mobile crane: slew axis behind the hull's origin; boom angle of every lift. */
    private static final double AXIS = -2.261;
    private static final float LUFF = 45;

    private BoomCraneGameTest() {
    }

    /** APC from behind the crane onto a flat car beside it, then boom and outriggers home. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 4000)
    public static void aMobileCraneLoadsAnApcOntoAWagon(GameTestHelper helper) {
        Site site = new Site(helper, 60, "mobile_crane", new Vec3(9, 0, 30));
        RailLevel rail = RailLevel.get(site.level);
        int[] edge = new int[1];
        RailCar[] car = new RailCar[1];
        double[] seen = new double[3];
        site.start()
                .thenExecute(() -> {
                    edge[0] = TrainGameTest.lay(helper, site.from, 60);
                    car[0] = TrainGameTest.car(helper, "rail_flatbed", site.from.add(0, 0.5, 30 + AXIS));
                    site.load("m113", new Vec3(9, 0.1, 30 + AXIS - 11));
                })
                .thenExecuteAfter(40, () -> {
                    seen[0] = site.load.getHealth();
                    helper.assertTrue(site.crane().toggleOutriggers() == null, "outriggers refused");
                })
                .thenWaitUntil(() -> site.drive(180, LUFF, 0, 3))
                .thenExecute(site::matches)
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(11), 3))
                .thenExecute(() -> helper.assertTrue(site.crane().supported(), "not on its outriggers"))
                .thenWaitUntil(() -> site.lower())
                .thenExecute(site::pick)
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(11), site.taut - 4))
                .thenExecute(() -> helper.assertTrue(site.load.getY() - site.from.y > 3, "hangs at " + (site.load.getY() - site.from.y)))
                .thenWaitUntil(() -> {
                    seen[1] = Math.max(seen[1], site.swing());
                    site.drive(90, LUFF, site.extension(9), site.taut - 4);
                })
                .thenExecuteFor(100, () -> {
                    seen[1] = Math.max(seen[1], site.swing());
                    site.hold();
                })
                .thenExecute(() -> seen[2] = site.swing())
                .thenWaitUntil(site::setDown)
                .thenExecuteAfter(40, () -> {
                    CombinedAssault.LOGGER.info("[boom] swing {} settled {}, on the car {} {} {}, crane moved {} leans {} {}", seen[1], seen[2], site.load.getX() - site.from.x,
                            site.load.getY() - site.from.y, site.load.getZ() - car[0].getZ(), site.moved(), site.carrier.getXRot(), site.carrier.getZRot());
                    helper.assertTrue(VehicleHarness.carrierOf(site.load) == car[0], "not on the car: " + VehicleHarness.carrierOf(site.load) + " at " + site.load.position().subtract(car[0].position()));
                    helper.assertTrue(site.load.getHealth() == seen[0], "hurt: " + seen[0] + " -> " + site.load.getHealth());
                    helper.assertTrue(seen[1] < 3 && seen[2] < 0.6, "swing " + seen[1] + ", settled " + seen[2]);
                    site.upright();
                    helper.assertTrue(site.crane().toggleOutriggers() == null, "does not pack up");
                })
                .thenWaitUntil(site::packed)
                .thenExecute(() -> {
                    helper.assertTrue(site.crane().speedLimit() == Float.MAX_VALUE, "still held");
                    car[0].discard();
                    site.close();
                })
                .thenWaitUntil(() -> helper.assertTrue(rail.trains().of(car[0].getUUID()) == null, "left behind"))
                .thenExecute(() -> {
                    helper.assertTrue(rail.remove(edge[0]), "track still held");
                    site.release();
                })
                .thenSucceed();
    }

    /** A tank is refused at 11 m; an APC only on outriggers, and then no farther than the chart. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 4000)
    public static void aMobileCraneRefusesAnOverload(GameTestHelper helper) {
        Site site = new Site(helper, 61, "mobile_crane", new Vec3(0, 0, 30));
        site.start()
                .thenExecute(() -> site.load("merkava", new Vec3(0, 0.1, 30 + AXIS - 13)))
                .thenExecuteAfter(40, () -> site.crane().toggleOutriggers())
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(13), 3))
                .thenWaitUntil(() -> site.lower())
                .thenExecute(() -> {
                    site.refused(site.crane().swap(site.level), "rail.combinedassault.crane.too_heavy");
                    helper.assertTrue(site.crane().load() == null, "took it all the same");
                    site.load.discard();
                    helper.assertTrue(site.crane().toggleOutriggers() == null, "does not pack up");
                })
                .thenWaitUntil(site::packed)
                .thenExecute(() -> site.load("m113", new Vec3(0, 0.1, 30 + AXIS - 11)))
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(11), 3))
                .thenWaitUntil(() -> site.lower())
                .thenExecute(() -> {
                    site.refused(site.crane().swap(site.level), "vehicle.combinedassault.crane.unsupported");
                    site.crane().toggleOutriggers();
                })
                .thenWaitUntil(site::packed)
                .thenExecute(() -> helper.assertTrue(site.crane().toggleOutriggers() == null, "does not set up"))
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(11), 3))
                .thenWaitUntil(() -> site.lower())
                .thenExecute(site::pick)
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(11), site.taut - 3))
                .thenExecuteFor(300, () -> site.steer(180, LUFF, 40, site.crane().pose(1).rope()))
                .thenExecute(() -> {
                    double reach = site.crane().reach(), limit = site.load.physicsEngine.mass;
                    CombinedAssault.LOGGER.info("[boom] {} kg stopped at {} m, rated {}", limit, reach, site.crane().capacity(site.crane().pose(1)));
                    helper.assertTrue(reach > 18 && reach < 21 && site.crane().capacity(site.crane().pose(1)) >= limit, "reached " + reach);
                    site.refused(site.crane().toggleOutriggers(), "vehicle.combinedassault.crane.loaded");
                    site.upright();
                    site.close();
                    site.release();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void aHangingLoadOutlastsAReload(GameTestHelper helper) {
        Site site = new Site(helper, 62, "mobile_crane", new Vec3(0, 0, 30));
        BoomCrane.Pose[] before = new BoomCrane.Pose[1];
        site.start()
                .thenExecute(() -> site.load("m113", new Vec3(0, 0.1, 30 + AXIS - 11)))
                .thenExecuteAfter(40, () -> site.crane().toggleOutriggers())
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(11), 3))
                .thenWaitUntil(() -> site.lower())
                .thenExecute(site::pick)
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(11), site.taut - 5))
                .thenExecuteFor(40, site::hold)
                .thenExecute(() -> {
                    before[0] = site.crane().pose(1);
                    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), site.level.registryAccess(), ConnectionType.NEOFORGE);
                    BoomCraneState.STREAM_CODEC.encode(buffer, site.crane().state());
                    helper.assertTrue(BoomCraneState.STREAM_CODEC.decode(buffer).equals(site.crane().state()) && buffer.readableBytes() == 0, "sent otherwise");
                    CompoundTag saved = new CompoundTag();
                    site.carrier.save(saved);
                    site.carrier.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    site.carrier = (AbstractVehicle) EntityType.loadEntityRecursive(saved, site.level, entity -> entity);
                    helper.assertTrue(site.level.addFreshEntity(site.carrier), "not read back");
                })
                .thenExecuteFor(60, site::hold)
                .thenExecute(() -> {
                    BoomCrane.Pose now = site.crane().pose(1);
                    helper.assertTrue(site.crane().load() == site.load && site.load.getY() - site.from.y > 3, "lost over the reload at " + (site.load.getY() - site.from.y));
                    helper.assertTrue(Math.abs(Mth.wrapDegrees(now.slew() - before[0].slew())) < 0.1 && Math.abs(now.luff() - before[0].luff()) < 0.1
                            && Math.abs(now.extension() - before[0].extension()) < 0.01 && Math.abs(now.rope() - before[0].rope()) < 0.01, before[0] + " -> " + now);
                    helper.assertTrue(site.crane().supported() && site.swing() < 1, "swings " + site.swing());
                    site.close();
                    site.release();
                })
                .thenSucceed();
    }

    /** Outriggers stay in on the move and hold the crane once out; a light load may be driven about at a crawl. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3000)
    public static void aMobileCraneDrivesByItsRules(GameTestHelper helper) {
        Site site = new Site(helper, 63, "mobile_crane", new Vec3(0, 0, 16));
        Vec3[] at = new Vec3[1];
        double[] fastest = new double[1];
        site.start()
                .thenExecuteFor(80, () -> site.throttle(true))
                .thenExecute(() -> {
                    helper.assertTrue(site.carrier.getDeltaMovement().horizontalDistance() > 0.05, "does not drive: " + site.carrier.getDeltaMovement());
                    site.refused(site.crane().toggleOutriggers(), LOCKED);
                    helper.assertTrue(!site.carrier.mayOpen(site.outriggers(), null) || !site.carrier.mayClose(site.outriggers(), null), "handle works on the move");
                    helper.assertTrue(!site.outriggers().isOn(), "out on the move");
                })
                .thenWaitUntil(() -> {
                    site.brake();
                    helper.assertTrue(site.carrier.getDeltaMovement().horizontalDistance() < 0.001, "rolls " + site.carrier.getDeltaMovement());
                })
                .thenExecute(() -> {
                    helper.assertTrue(site.crane().toggleOutriggers() == null, "refused at a stand");
                    at[0] = site.carrier.position();
                })
                .thenExecuteFor(200, () -> site.throttle(true))
                .thenExecute(() -> {
                    double way = site.carrier.position().subtract(at[0]).horizontalDistance();
                    helper.assertTrue(way < 0.2, "drove " + way + " on its outriggers");
                    site.throttle(false);
                    site.crane().toggleOutriggers();
                })
                .thenWaitUntil(site::packed)
                .thenExecuteAfter(130, () -> site.load("humvee", site.carrier.position().subtract(site.from).add(0, 0.1, AXIS - 10)))
                .thenExecuteAfter(40, () -> {
                })
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(10), 3))
                .thenWaitUntil(() -> site.lower())
                .thenExecute(site::pick)
                .thenWaitUntil(() -> site.drive(180, LUFF, site.extension(10), site.taut - 3))
                .thenExecute(() -> at[0] = site.carrier.position())
                .thenExecuteFor(160, () -> {
                    site.throttle(true);
                    fastest[0] = Math.max(fastest[0], site.carrier.getDeltaMovement().horizontalDistance());
                })
                .thenExecute(() -> {
                    double way = site.carrier.position().subtract(at[0]).horizontalDistance();
                    CombinedAssault.LOGGER.info("[boom] carried a humvee {} m, fastest {}, swing {}", way, fastest[0], site.swing());
                    helper.assertTrue(way > 3 && fastest[0] < 0.085, "drove " + way + ", fastest " + fastest[0]);
                    helper.assertTrue(site.crane().load() == site.load && site.load.getY() - site.from.y > 2 && site.swing() < 1.5, "swing " + site.swing());
                    site.upright();
                    site.close();
                    site.release();
                })
                .thenSucceed();
    }

    /** Mast up, a humvee from beside the truck to behind it, all stowed again. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3000)
    public static void aRecoveryTruckLiftsAHumvee(GameTestHelper helper) {
        Site site = new Site(helper, 64, "m984", new Vec3(0, 0, 30));
        double[] seen = new double[1];
        site.start()
                .thenExecute(() -> site.load("humvee", new Vec3(-5.3, 0.1, 30 - 3.45)))
                .thenExecuteAfter(40, () -> {
                    helper.assertTrue(site.crane().toggleOutriggers() == null, "does not set up");
                    site.crane().steer(-1, 1, 0, 0);
                })
                .thenExecuteAfter(3, () -> helper.assertTrue(site.crane().stowed() && site.crane().pose(1).slew() == 0, "turned under a folded mast"))
                .thenWaitUntil(() -> site.drive(-180, 40, 0, 1))
                .thenExecute(site::matches)
                .thenWaitUntil(() -> site.drive(-180, 40, site.extension(4.6, 40), 1))
                .thenWaitUntil(() -> site.lower())
                .thenExecute(site::pick)
                .thenWaitUntil(() -> site.drive(-180, 40, site.extension(4.6, 40), site.taut - 1.5))
                .thenExecute(() -> helper.assertTrue(site.load.getY() - site.from.y > 1, "hangs at " + (site.load.getY() - site.from.y)))
                .thenWaitUntil(() -> {
                    seen[0] = Math.max(seen[0], site.swing());
                    site.drive(-130, 40, site.extension(4.6, 40), site.taut - 1.5);
                })
                .thenExecuteFor(60, site::hold)
                .thenWaitUntil(site::setDown)
                .thenExecuteAfter(20, () -> {
                    CombinedAssault.LOGGER.info("[boom] m984 swing {}, load at {}, truck moved {} leans {} {}", seen[0], site.load.position().subtract(site.carrier.position()),
                            site.moved(), site.carrier.getXRot(), site.carrier.getZRot());
                    helper.assertTrue(site.load.onGround() && site.load.getZ() < site.carrier.getZ() - 5, "set down at " + site.load.position().subtract(site.carrier.position()));
                    site.upright();
                    helper.assertTrue(site.crane().toggleOutriggers() == null, "does not pack up");
                })
                .thenWaitUntil(site::packed)
                .thenExecute(() -> {
                    site.close();
                    site.release();
                })
                .thenSucceed();
    }

    /** Infantry fighting vehicle from beside the tank to ahead of it, no outriggers. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 3000)
    public static void aRecoveryTankLiftsABmp(GameTestHelper helper) {
        Site site = new Site(helper, 65, "bueffel", new Vec3(0, 0, 30));
        double[] seen = new double[1];
        site.start()
                .thenExecute(() -> site.load("bmp2", new Vec3(-1.02 - 4.4, 0.1, 30 + 2.3)))
                .thenExecuteAfter(40, () -> helper.assertTrue(site.crane().stowed(), "not stowed"))
                .thenWaitUntil(() -> site.drive(0, LUFF, 0, 1))
                .thenWaitUntil(() -> site.drive(-90, LUFF, 0, 1))
                .thenExecute(site::matches)
                .thenWaitUntil(site::lower)
                .thenExecute(site::pick)
                .thenWaitUntil(() -> site.drive(-90, LUFF, 0, site.taut - 1))
                .thenExecute(() -> helper.assertTrue(site.load.getY() - site.from.y > 0.5, "hangs at " + (site.load.getY() - site.from.y)))
                .thenWaitUntil(() -> {
                    seen[0] = Math.max(seen[0], site.swing());
                    site.drive(-120, LUFF, 0, site.taut - 1);
                })
                .thenExecuteFor(60, site::hold)
                .thenWaitUntil(site::setDown)
                .thenExecuteAfter(20, () -> {
                    CombinedAssault.LOGGER.info("[boom] bueffel swing {}, load at {}, tank moved {} leans {} {}", seen[0], site.load.position().subtract(site.carrier.position()),
                            site.moved(), site.carrier.getXRot(), site.carrier.getZRot());
                    helper.assertTrue(site.load.onGround() && site.load.getZ() > site.carrier.getZ() + 3, "set down at " + site.load.position().subtract(site.carrier.position()));
                    site.upright();
                    site.close();
                    site.release();
                })
                .thenSucceed();
    }

    /** One crane on a stone floor. */
    private static final class Site {

        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 from, at;
        final String id;
        final List<ChunkPos> chunks;
        AbstractVehicle carrier, load;
        /** Rope with the load on the ground. */
        double taut;
        private double rope;

        Site(GameTestHelper helper, int lane, String id, Vec3 at) {
            this.helper = helper;
            this.id = id;
            this.at = at;
            level = helper.getLevel();
            from = TrainGameTest.lane(helper, lane);
            chunks = ChunkPos.rangeClosed(new ChunkPos(BlockPos.containing(from.add(-32, 0, -16))), new ChunkPos(BlockPos.containing(from.add(32, 0, 76)))).toList();
            ForcedChunks.set(level, chunks, true);
        }

        GameTestSequence start() {
            return helper.startSequence()
                    .thenWaitUntil(ForcedChunks.ticking(level, chunks))
                    .thenExecute(() -> {
                        floor(Blocks.STONE);
                        carrier = spawn(id, at.add(0, 0.1, 0));
                        carrier.setEnergy(carrier.energyInfo.capacityUnits());
                        carrier.toggleEngine(true);
                        carrier.setPower(100);
                    })
                    .thenIdle(40);
        }

        private void floor(Block block) {
            BlockPos.betweenClosed(BlockPos.containing(from.add(-24, -1, 0)), BlockPos.containing(from.add(24, -1, 60)))
                    .forEach(pos -> level.setBlockAndUpdate(pos, block.defaultBlockState()));
        }

        private AbstractVehicle spawn(String name, Vec3 offset) {
            AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation(name)).orElseThrow()
                    .construct(level, from.add(offset), 0, 0);
            level.addFreshEntity(vehicle);
            return vehicle;
        }

        void load(String name, Vec3 offset) {
            load = spawn(name, offset);
        }

        BoomCrane crane() {
            return carrier.crane();
        }

        SwitchableUnit<?> outriggers() {
            return (SwitchableUnit<?>) carrier.getPartUnit(crane().data().outriggers.part).orElseThrow();
        }

        void steer(float slew, float luff, double extension, double rope) {
            BoomCrane.Pose p = crane().pose(1);
            BoomCraneData data = crane().data();
            crane().steer(way((id.equals("m984") ? slew - p.slew() : Mth.wrapDegrees(slew - p.slew())) / (data.slew.speed * 0.4)),
                    way((luff - p.luff()) / (data.luff.speed * 0.4)), way((extension - p.extension()) / 1.2), way((p.rope() - rope) / 1.2));
        }

        private static float way(double part) {
            return (float) (Math.abs(part) < 0.004 ? 0 : Mth.clamp(part, -1, 1));
        }

        /** Fails until the pose is reached. */
        void drive(float slew, float luff, double extension, double rope) {
            steer(slew, luff, extension, rope);
            BoomCrane.Pose p = crane().pose(1);
            helper.assertTrue(crane().mass() <= crane().capacity(p) + 1, crane().mass() + " kg past the chart at " + p);
            helper.assertTrue(Math.abs(Mth.wrapDegrees(p.slew() - slew)) < 0.5 && Math.abs(p.luff() - luff) < 0.3 && Math.abs(p.extension() - extension) < 0.05
                    && Math.abs(p.rope() - rope) < 0.05, "at " + p + ", wanted " + slew + " " + luff + " " + extension + " " + rope);
        }

        void hold() {
            crane().steer(0, 0, 0, 0);
        }

        /** Until the hook block meets the load. */
        void lower() {
            BoomCrane.Pose p = crane().pose(1);
            crane().steer(0, 0, 0, -1);
            boolean stopped = p.rope() == rope;
            rope = p.rope();
            double over = crane().hook().position().y - TowLinks.attachPoint(load, TowMode.SLING).y;
            helper.assertTrue(stopped && over < 1.2, "hook " + over + " over the load at " + p);
        }

        void pick() {
            helper.assertTrue(crane().hook().position().y > TowLinks.attachPoint(load, TowMode.SLING).y, "hook inside the load");
            Component refusal = crane().swap(level);
            helper.assertTrue(refusal == null && crane().load() == load, "refused: " + refusal);
            taut = crane().pose(1).rope();
        }

        /** Until the load stands, then lets go. */
        void setDown() {
            crane().steer(0, 0, 0, -1);
            helper.assertTrue(crane().hook().slack() > 0.05 && load.getDeltaMovement().length() < 0.01, "hangs at " + (load.getY() - from.y) + ", slack " + crane().hook().slack());
            helper.assertTrue(crane().swap(level) == null && crane().load() == null, "not let go");
        }

        /** Load off plumb, blocks. */
        double swing() {
            return TowLinks.attachPoint(load, TowMode.SLING).subtract(crane().tip()).horizontalDistance();
        }

        double extension(double reach) {
            return extension(reach, LUFF);
        }

        double extension(double reach, float luff) {
            double extension = 0;
            while (crane().geometry().reach(crane().geometry().at(crane().data().hook.tip, new BoomCrane.Pose(0, luff, extension, 0))) < reach) {
                extension += 0.05;
            }
            return Math.min(extension, crane().data().extension());
        }

        /** Computed boom, unextended, against the hit model's; ropes and rams drawn along what they join. */
        void matches() {
            BoomCrane.Pose p = crane().pose(1);
            BoomCraneData data = crane().data();
            for (String node : new String[]{data.hook.tip, data.hook.block, data.rams.getFirst().rod}) {
                Vec3 off = TowLinks.worldPoint(carrier, new Vec3(crane().geometry().at(node, p))).subtract(carrier.hits().origin(carrier.hits().model().indexOf(node)));
                helper.assertTrue(off.length() < 0.02, node + " off by " + off + " at " + p);
            }
            BoomCrane.Pose rest = new BoomCrane.Pose(0, 0, 0, 0);
            data.runs.forEach(run -> along(run.node, run.to, rest));
            data.rams.forEach(ram -> along(ram.barrel, ram.rod, rest));
        }

        private void along(String node, String to, BoomCrane.Pose rest) {
            var mesh = carrier.hits().model().nodes().get(carrier.hits().model().indexOf(node)).mesh();
            Vector3f line = crane().geometry().at(to, rest).sub(crane().geometry().at(node, rest)).normalize();
            float dot = new Quaternionf(mesh.rotation()).transform(new Vector3f(0, 0, 1)).dot(line);
            helper.assertTrue(dot > 0.999F, node + " modelled off its line to " + to + ": " + dot);
        }

        void throttle(boolean on) {
            carrier.autopilotControl = true;
            carrier.controlUnit.forward = on;
            carrier.controlUnit.backward = false;
            carrier.controlUnit.up = false;
        }

        void brake() {
            throttle(false);
            carrier.controlUnit.up = true;
        }

        double moved() {
            return carrier.position().subtract(from.add(at)).horizontalDistance();
        }

        void upright() {
            helper.assertTrue(Math.abs(carrier.getXRot()) < 3 && Math.abs(carrier.getZRot()) < 3, "leans " + carrier.getXRot() + " " + carrier.getZRot());
        }

        void packed() {
            helper.assertTrue(crane().stowed() && !outriggers().isOn(), "under way: " + crane().pose(1));
        }

        void refused(@Nullable Component refusal, String key) {
            helper.assertTrue(refusal != null && ((TranslatableContents) refusal.getContents()).getKey().equals(key), "wanted " + key + ", got " + refusal);
        }

        void close() {
            carrier.discard();
            load.discard();
        }

        void release() {
            floor(Blocks.AIR);
            ForcedChunks.set(level, chunks, false);
        }
    }
}

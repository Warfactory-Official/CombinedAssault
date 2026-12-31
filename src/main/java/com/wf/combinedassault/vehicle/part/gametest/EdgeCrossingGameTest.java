package com.wf.combinedassault.vehicle.part.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.tow.TowMode;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.tow.HitchInfo;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** What an edge of a planet does to a vehicle at speed: a quarter turn, here about its own position on flat ground. */
@GameTestHolder(CombinedAssault.MOD_ID)
public class EdgeCrossingGameTest {

    private static final String TEMPLATE = CombinedAssault.MOD_ID + ":empty";
    private static final String[] VEHICLES = {"humvee", "m1a2", "m1129", "walker_quad", "walker_biped", "m983"};
    private static final int LANE_X = 14000;
    private static final int LANE_PITCH = 256;
    private static final int REACH = 96;
    private static final int LENGTH = 160;
    private static final int SETTLE_TICKS = 30;
    private static final int DRIVE_TICKS = 100;
    private static final int AFTER_TICKS = 40;
    private static final float QUARTER = 90;

    @GameTestGenerator
    public static List<TestFunction> edges() {
        List<TestFunction> out = new ArrayList<>();
        for (int i = 0; i < VEHICLES.length; i++) {
            int lane = i;
            out.add(new TestFunction("edge_crossing", "edgecrossing" + VEHICLES[i], TEMPLATE, Rotation.NONE,
                    SETTLE_TICKS + DRIVE_TICKS + AFTER_TICKS + 700, 0, true,
                    helper -> run(helper, VEHICLES[lane], lane)));
        }
        return out;
    }

    private static void turn(AbstractVehicle vehicle, Turn turn) {
        vehicle.setPos(turn.point(vehicle.position()));
        vehicle.setYRot(vehicle.getYRot() + turn.yaw());
        vehicle.setDeltaMovement(turn.direction(vehicle.getDeltaMovement()));
        vehicle.crossed(turn);
    }

    private static AbstractVehicle spawn(ServerLevel level, String name, Vec3 at) {
        ResourceLocation id = CombinedAssault.modLocation(name);
        AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                .construct(level, at, 0, 0);
        vehicle.setDisplayId(id);
        level.addFreshEntity(vehicle);
        vehicle.updateOBBs();
        return vehicle;
    }

    private static void chunks(ServerLevel level, int x, boolean on) {
        for (int cx = x - REACH >> 4; cx <= x + REACH >> 4; cx++) {
            for (int cz = -2; cz <= LENGTH >> 4; cz++) {
                ForcedChunks.set(level, cx, cz, on);
            }
        }
    }

    private static void run(GameTestHelper helper, String name, int lane) {
        ServerLevel level = helper.getLevel();
        int x = LANE_X + lane * LANE_PITCH;
        int y = helper.absolutePos(BlockPos.ZERO).getY();
        chunks(level, x, true);
        AbstractVehicle[] v = new AbstractVehicle[2];
        ArmorStand[] driver = new ArmorStand[1];
        double[] speed = new double[2];
        float[] yaw = new float[1];
        double[] gap = new double[2];
        List<String> wrong = new ArrayList<>();
        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (int z = 0; z <= LENGTH; z += 16) {
                        helper.assertTrue(level.isPositionEntityTicking(new BlockPos(x, y, z)), "lane not ticking");
                    }
                })
                .thenExecute(() -> {
                    AbstractVehicle vehicle = v[0] = spawn(level, name, new Vec3(x + 0.5, y + 0.6, 20.5));
                    if (name.equals("m983")) {
                        HitchInfo hitch = vehicle.towing.hitch("fifth_wheel");
                        AbstractVehicle trailer = v[1] = spawn(level, "mim104", vehicle.position());
                        trailer.setPos(TowLinks.hitchPoint(vehicle, hitch).subtract(trailer.towing.towable.offset));
                        trailer.updateOBBs();
                        helper.assertTrue(TowLinks.couple(vehicle, trailer, hitch, TowMode.HITCH), "would not couple");
                        helper.assertTrue(trailer.crossesWith() == vehicle, "trailer does not go with its tractor");
                    }
                    driver[0] = new ArmorStand(level, vehicle.getX(), vehicle.getY(), vehicle.getZ());
                    driver[0].setNoGravity(true);
                    level.addFreshEntity(driver[0]);
                    vehicle.setEnergy(vehicle.energyInfo.energyCapacity);
                    vehicle.operatorChannel.set(driver[0]);
                    vehicle.toggleEngine(true);
                })
                .thenIdle(SETTLE_TICKS)
                .thenExecute(() -> v[0].controlUnit.forward = true)
                .thenIdle(DRIVE_TICKS)
                .thenExecute(() -> {
                    AbstractVehicle vehicle = v[0];
                    Vec3 p = vehicle.position();
                    Turn turn = new Turn(0, -1, 1, 0, p.x + p.z, p.z - p.x);
                    speed[0] = vehicle.getDeltaMovement().horizontalDistance();
                    yaw[0] = vehicle.getYRot();
                    gap[0] = v[1] == null ? 0 : v[1].position().distanceTo(p);
                    byte[] before = vehicle.snapshot();
                    turn(vehicle, turn);
                    byte[] after = vehicle.snapshot();
                    if (!Arrays.equals(after, vehicle.turnSnapshot(before, turn))) {
                        wrong.add("snapshot turns to another state");
                    }
                    vehicle.restoreSnapshot(after);
                    if (v[1] != null) {
                        turn(v[1], turn);
                    }
                })
                .thenIdle(2)
                .thenExecute(() -> speed[1] = v[0].getDeltaMovement().horizontalDistance())
                .thenIdle(AFTER_TICKS)
                .thenExecute(() -> {
                    AbstractVehicle vehicle = v[0];
                    Vec3 d = vehicle.getDeltaMovement();
                    double end = d.horizontalDistance();
                    double heading = Math.toDegrees(Math.atan2(-d.x, d.z));
                    float turned = Mth.wrapDegrees(vehicle.getYRot() - yaw[0]);
                    double slip = Math.abs(Mth.wrapDegrees(heading - vehicle.getYRot()));
                    gap[1] = v[1] == null ? 0 : v[1].position().distanceTo(vehicle.position());
                    CombinedAssault.LOGGER.info(String.format(Locale.ROOT,
                            "[edge] %-12s speed %.3f -> %.3f -> %.3f turned %.2f slip %.2f gap %.3f -> %.3f", name,
                            speed[0], speed[1], end, turned, slip, gap[0], gap[1]));
                    if (speed[0] < 0.05) {
                        wrong.add("setup: not moving");
                    }
                    if (speed[1] < 0.9 * speed[0] || end < 0.9 * speed[0]) {
                        wrong.add("lost speed " + speed[0] + " -> " + speed[1] + " -> " + end);
                    }
                    if (Math.abs(turned - QUARTER) > 3) {
                        wrong.add("turned " + turned);
                    }
                    if (slip > 5) {
                        wrong.add("slides " + slip);
                    }
                    if (Math.abs(gap[1] - gap[0]) > 0.1) {
                        wrong.add("hitch " + gap[0] + " -> " + gap[1]);
                    }
                    if (vehicle.getMainCubeOBB().obb().getAxes()[1].y < 0.98) {
                        wrong.add("tilted");
                    }
                    driver[0].discard();
                    for (AbstractVehicle each : v) {
                        if (each != null) {
                            TowLinks.uncouple(each);
                            each.discard();
                        }
                    }
                    chunks(level, x, false);
                    if (!wrong.isEmpty()) {
                        helper.fail(name + ": " + String.join("; ", wrong));
                    }
                })
                .thenSucceed();
    }
}

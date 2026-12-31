package com.wf.combinedassault.uav.autonomy.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.tow.TowLinks;
import com.wf.combinedassault.uav.UavRole;
import com.wf.combinedassault.uav.autonomy.VehicleDrone;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.wflib.drone.api.DroneProgram;
import com.wf.wflib.drone.api.DroneState;
import com.wf.wflib.drone.api.DroneTask;
import com.wf.wflib.drone.api.DroneTasking;
import com.wf.wflib.drone.api.DroneTracker;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.List;

/** Sling helicopter flies the PDA's orders: pick up, deliver, home. */
@PrefixGameTestTemplate(false)
public class SlungDeliveryGameTest {

    private static final String TEMPLATE = "empty";
    private static final String DRONE = "kmax";
    private static final int LANE_Z = -4200, LANE_PITCH = -80, ROUTE = 96;

    private static final class Lane {

        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos origin;
        AbstractVehicle drone;
        AbstractVehicle load;

        Lane(GameTestHelper helper, int index) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.origin = helper.absolutePos(new BlockPos(1, 1, 1)).offset(0, 0, LANE_Z + index * LANE_PITCH);
            force(true);
        }

        void force(boolean on) {
            for (int cx = (origin.getX() >> 4) - 2; cx <= (origin.getX() + ROUTE >> 4) + 2; cx++) {
                for (int cz = (origin.getZ() >> 4) - 2; cz <= (origin.getZ() >> 4) + 2; cz++) {
                    ForcedChunks.set(level, cx, cz, on);
                }
            }
        }

        Vec3 at(double x) {
            return Vec3.atBottomCenterOf(origin).add(x, 0, 0);
        }

        VehicleDrone autopilot() {
            return ((UavRole) drone.remote()).vehicleDrone();
        }

        void spawn(String loadId) {
            drone = TestLanes.spawn(helper, CombinedAssault.modLocation(DRONE), at(0));
            drone.setYRot(-90);
            drone.setEnergy(drone.energyInfo.capacityUnits());
            load = TestLanes.spawn(helper, CombinedAssault.modLocation(loadId), at(32));
            DroneTracker.track(autopilot());
        }

        String order(DroneTask... tasks) {
            return DroneTasking.assign(autopilot(), null, DroneProgram.of(List.of(tasks)));
        }

        String report() {
            return autopilot().flight().getDroneState() + ", drone " + drone.position().subtract(at(0)) + ", load "
                    + load.position().subtract(at(0)) + ", slung " + TowLinks.isTowed(load) + ", health " + load.getHealth();
        }

        void close() {
            DroneTracker.untrack(autopilot());
            drone.discard();
            load.discard();
            force(false);
        }
    }

    private static GameTestSequence ready(Lane lane, String loadId) {
        return lane.helper.startSequence()
                .thenWaitUntil(() -> lane.helper.assertTrue(lane.level.isPositionEntityTicking(lane.origin), "lane not ticking"))
                .thenExecute(() -> lane.spawn(loadId))
                .thenIdle(40);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 4000)
    public static void aSlingDroneDeliversAHumveeAndFliesHome(GameTestHelper helper) {
        Lane lane = new Lane(helper, 0);
        float[] health = new float[1];
        double[] top = new double[1];
        ready(lane, "humvee")
                .thenExecute(() -> {
                    health[0] = lane.load.getHealth();
                    String error = lane.order(new DroneTask.Collect(lane.at(35)), new DroneTask.Deliver(lane.at(ROUTE)));
                    helper.assertTrue(error == null, "refused: " + error);
                })
                .thenWaitUntil(() -> {
                    top[0] = Math.max(top[0], lane.load.getY() - lane.at(0).y);
                    helper.assertTrue(top[0] > 10 && !TowLinks.isTowed(lane.load), "not delivered: " + lane.report());
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(lane.load.position().subtract(lane.at(ROUTE)).horizontalDistance() < 4, "off target: " + lane.report());
                    helper.assertTrue(lane.load.getHealth() == health[0], "set down hard: " + lane.report());
                })
                .thenWaitUntil(() -> helper.assertTrue(lane.autopilot().flight().getDroneState() == DroneState.IDLE
                        && lane.drone.position().subtract(lane.at(0)).horizontalDistance() < 6, "not home: " + lane.report()))
                .thenExecute(lane::close)
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 4000)
    public static void aSlingDroneWithoutADestinationLandsBesideItsLoad(GameTestHelper helper) {
        Lane lane = new Lane(helper, 1);
        boolean[] lifted = new boolean[1];
        ready(lane, "humvee")
                .thenExecute(() -> {
                    String error = lane.order(new DroneTask.Collect(lane.at(32)));
                    helper.assertTrue(error == null, "refused: " + error);
                })
                .thenWaitUntil(() -> {
                    lifted[0] |= lane.load.getY() - lane.at(0).y > 4;
                    helper.assertTrue(lifted[0] && lane.autopilot().flight().getDroneState() == DroneState.IDLE, "not landed: " + lane.report());
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(!TowLinks.isTowed(lane.load) && lane.load.onGround(), "load not set down: " + lane.report());
                    helper.assertTrue(lane.drone.position().subtract(lane.load.position()).horizontalDistance() > 8
                            && lane.drone.getY() - lane.at(0).y < 1.5, "landed on its load: " + lane.report());
                })
                .thenExecute(lane::close)
                .thenSucceed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void aSlingDroneRefusesWhatItCannotCarry(GameTestHelper helper) {
        Lane lane = new Lane(helper, 2);
        ready(lane, "m1a2")
                .thenExecute(() -> {
                    helper.assertTrue(lane.order(new DroneTask.Collect(lane.at(32))) != null, "took a tank");
                    helper.assertTrue(lane.order(new DroneTask.Collect(lane.at(70))) != null, "took nothing");
                    helper.assertTrue(lane.order(new DroneTask.Deliver(lane.at(ROUTE))) != null, "delivers without a load");
                    helper.assertTrue(lane.autopilot().flight().getDroneState() == DroneState.IDLE, "took off: " + lane.report());
                })
                .thenExecute(lane::close)
                .thenSucceed();
    }
}

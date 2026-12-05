package com.wf.combinedassault.naval.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.uav.UavRole;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.pojo.AutonomyInfo;
import com.wf.combinedassault.vehicle.pojo.RemoteInfo;
import com.wf.wflib.drone.api.DroneTask;
import com.wf.wflib.drone.api.DroneTasking;
import com.wf.wflib.drone.api.DroneTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Surface autopilot on a ship; body attached in-test (shipped packs give ships no autonomy block). */
@PrefixGameTestTemplate(false)
public class NavalAutopilotGameTest {

    private static final ResourceLocation BOAT = CombinedAssault.modLocation("riverine");

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval", template = "water_pool", timeoutTicks = 1200)
    public static void shipSailsAMoveTo(GameTestHelper helper) {
        var data = CommonAssetsManager.vehicleDataManager().getVehicleData(BOAT);
        if (data.isEmpty()) {
            helper.fail(BOAT + " is not in the roster");
            return;
        }
        BlockPos start = helper.absolutePos(new BlockPos(24, 13, 6));
        AbstractVehicle vehicle = data.get().construct(helper.getLevel(),
                new Vec3(start.getX() + 0.5, start.getY(), start.getZ() + 0.5), 0, 0);
        vehicle.setDisplayId(BOAT);
        if (!(vehicle instanceof ShipVehicle ship) || !helper.getLevel().addFreshEntity(vehicle)) {
            helper.fail(BOAT + " is not a ship or could not be added");
            return;
        }
        ship.setEnergy(ship.energyInfo.capacityUnits());
        Vec3 target = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(24, 13, 30)));
        helper.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    ship.toggleEngine(true);
                    ship.setPower(100);
                    AutonomyInfo info = new AutonomyInfo();
                    info.tasks = List.of("moveto");
                    info.minSpeed = 0.3;
                    RemoteInfo remote = new RemoteInfo();
                    remote.autonomy = info;
                    ship.setRemote(new UavRole(ship, remote));
                    var drone = ((UavRole) ship.remote()).vehicleDrone();
                    DroneTracker.track(drone);
                    String error = DroneTasking.assign(drone, null, DroneTask.Kind.MOVE_TO, target);
                    helper.assertTrue(error == null, "assign: " + error);
                })
                .thenWaitUntil(() -> helper.assertTrue(ship.position().subtract(target).horizontalDistance() < 4.0,
                        "at " + ship.position().subtract(target) + " surge " + ship.surge()))
                .thenExecute(() -> {
                    DroneTracker.untrack(((UavRole) ship.remote()).vehicleDrone());
                    ship.discard();
                })
                .thenSucceed();
    }
}

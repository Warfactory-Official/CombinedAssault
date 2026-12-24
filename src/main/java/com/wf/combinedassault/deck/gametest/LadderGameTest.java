package com.wf.combinedassault.deck.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.dynamics.structure.VehicleCubeOBB;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.wflib.physics.api.VehicleParenting;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

@PrefixGameTestTemplate(false)
public class LadderGameTest {

    /** Up the cabin ladder of a hull under way: reaches the top, neither slides off nor is left behind. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval", template = "sea_trench", timeoutTicks = 400)
    public static void aLadderTakesItsClimberUpOnAMovingHull(GameTestHelper helper) {
        BlockPos zero = helper.absolutePos(BlockPos.ZERO);
        ShipVehicle craft = (ShipVehicle) CommonAssetsManager.vehicleDataManager()
                .getVehicleData(CombinedAssault.modLocation("lcac")).orElseThrow()
                .construct(helper.getLevel(), new Vec3(zero.getX() + 17, zero.getY() + 39, zero.getZ() + 12), -90, 0);
        craft.setDisplayId(CombinedAssault.modLocation("lcac"));
        helper.getLevel().addFreshEntity(craft);
        craft.setInvulnerable(true);
        craft.setEnergy(craft.energyInfo.capacityUnits());
        craft.toggleEngine(true);
        craft.setPower(100);
        Husk[] climber = new Husk[1];
        Vector3d at = new Vector3d();
        double[] seen = {0, 0, 0, 0};    // zone top, highest, way off sideways, craft x at the start
        double[] start = new double[2];
        helper.startSequence()
                .thenIdle(120)
                .thenExecute(() -> craft.setHelm(0.4, 0.0))
                .thenIdle(20)
                .thenExecute(() -> {
                    VehicleCubeOBB zone = craft.colliderPieces().stream().filter(VehicleCubeOBB::ladder).findFirst().orElseThrow();
                    Vec3 foot = zone.obb().centerVec().subtract(0, zone.obb().extents().y - 0.1, 0);
                    seen[0] = zone.localCenter().y + zone.obb().extents().y;
                    seen[1] = -100;
                    seen[3] = craft.getX();
                    climber[0] = new Husk(EntityType.HUSK, helper.getLevel());
                    climber[0].removeAllGoals(goal -> true);
                    climber[0].setPersistenceRequired();
                    climber[0].setPos(foot);
                    helper.getLevel().addFreshEntity(climber[0]);
                    VehicleParenting.toLocal(craft.deckSnapshot(), foot.x, foot.y, foot.z, at);
                    start[0] = at.x;
                    start[1] = at.z;
                })
                .thenExecuteFor(40, () -> {
                    climber[0].getJumpControl().jump();
                    VehicleParenting.toLocal(craft.deckSnapshot(), climber[0].getX(), climber[0].getY(), climber[0].getZ(), at);
                    seen[1] = Math.max(seen[1], at.y);
                    seen[2] = Math.max(seen[2], Math.hypot(at.x - start[0], at.z - start[1]));
                })
                .thenExecute(() -> {
                    double way = Math.abs(craft.getX() - seen[3]);
                    climber[0].discard();
                    craft.discard();
                    if (way < 3) {
                        helper.fail("hull moved only " + way);
                    }
                    if (seen[1] < seen[0] - 0.3) {
                        helper.fail("climbed to " + seen[1] + ", ladder top " + seen[0]);
                    }
                    if (seen[2] > 0.8) {
                        helper.fail("drifted " + seen[2] + " off the ladder");
                    }
                })
                .thenSucceed();
    }
}

package com.wf.combinedassault.weapon.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Every shipped tripod takes the CA kits at its own rider eye; MA-only pools stay optional. */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class TripodKitGameTest {

    /** tripod -> rider eye over the ground. */
    private static final String[] TRIPODS = {"at_tripod_stand", "at_tripod_sit", "at_tripod_prone", "spg9"};
    private static final double[] EYES = {1.62, 1.0, 0.31, 1.15};
    private static final String[] KITS = {"m2", "kord", "mk19", "spg9"};

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void everyTripodTakesEveryNativeKitAtItsEye(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        for (int t = 0; t < TRIPODS.length; t++) {
            ResourceLocation rl = CombinedAssault.modLocation(TRIPODS[t]);
            BaseVehicleData<?> data = CommonAssetsManager.vehicleDataManager().getVehicleData(rl).orElseThrow(() -> new AssertionError("no vehicle " + rl));
            AbstractVehicle vehicle = data.construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
            helper.assertTrue(helper.getLevel().addFreshEntity(vehicle), rl + " not added");
            try {
                WeaponUnit unit = (WeaponUnit) vehicle.getPartUnit("gun").orElseThrow(() -> new AssertionError(rl + " has no gun part"));
                for (String kit : KITS) {
                    ResourceLocation id = CombinedAssault.modLocation(kit);
                    int index = unit.hardpoint().indexOf(id);
                    helper.assertTrue(index >= 0, TRIPODS[t] + " offers no " + id);
                    unit.fitKit(index);
                    helper.assertTrue(id.equals(unit.kit()) && unit.getCurrentWeapon().orElseThrow().getSerializeId().startsWith(id + "/"),
                            TRIPODS[t] + " fitted " + unit.kit() + ", gun " + unit.currentWeaponId());
                    double eye = unit.getSeatOffset().y;
                    helper.assertTrue(Math.abs(eye - EYES[t]) < 0.02, TRIPODS[t] + " " + kit + " eye " + eye + ", want " + EYES[t]);
                }
            } finally {
                vehicle.discard();
            }
        }
        helper.succeed();
    }
}

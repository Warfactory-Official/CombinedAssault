package com.wf.combinedassault.vehicle.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.entity.ICustomVehicle;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The Toyota Hilux became the Land Cruiser 79: what players saved under the old ids still loads. */
@PrefixGameTestTemplate(false)
public class VehicleRenameGameTest {

    /** Own batch: two more tests in the default one shift its groups of 50, and neighbours disturb each other. */
    private static final String BATCH = "vehicle_rename";
    private static final ResourceLocation FORMER = CombinedAssault.modLocation("toyota_hilux");
    private static final ResourceLocation NOW = CombinedAssault.modLocation("toyota_land_cruiser_79");

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", batch = BATCH)
    public static void aVehicleSavedUnderItsFormerIdLoadsAsTheNewOne(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        BaseVehicleData<?> data = CommonAssetsManager.vehicleDataManager().getVehicleData(NOW).orElseThrow();
        CompoundTag saved = new CompoundTag();
        data.construct(helper.getLevel(), Vec3.atBottomCenterOf(at), 0, 0).addAdditionalSaveData(saved);
        saved.putString(ICustomVehicle.TAG_VEHICLE_ID, FORMER.toString());
        saved.putString(ICustomVehicle.TAG_VEHICLE_DISPLAY_ID, FORMER + "_woodland");

        AbstractVehicle loaded = data.construct(helper.getLevel(), Vec3.atBottomCenterOf(at), 0, 0);
        loaded.readAdditionalSaveData(saved);
        helper.assertTrue(!loaded.isRemoved(), "discarded on load");
        helper.assertTrue(NOW.equals(loaded.getVehicleId()), "loaded as " + loaded.getVehicleId());
        helper.assertTrue(loaded.getDisplayId().equals(CombinedAssault.modLocation(NOW.getPath() + "_woodland")),
                "painted as " + loaded.getDisplayId());
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", batch = BATCH)
    public static void aSpawnItemWithTheFormerIdPlacesTheNewOne(GameTestHelper helper) {
        BaseVehicleData<?> data = VehicleSpawnItem.vehicleData(VehicleSpawnItem.of(FORMER));
        helper.assertTrue(data != null && NOW.equals(data.getVehicleId()), "places " + (data == null ? null : data.getVehicleId()));
        helper.succeed();
    }
}

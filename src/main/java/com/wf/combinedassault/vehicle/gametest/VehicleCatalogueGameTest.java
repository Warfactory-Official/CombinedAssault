package com.wf.combinedassault.vehicle.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.api.VehicleCatalogue;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.walker.WalkerVehicle;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class VehicleCatalogueGameTest {
    private static final float YAW = 37;

    @GameTest(template = "empty")
    public static void aSummonedVehicleIsAPlainSpawnOnItsSoles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.3, 60.7, 1.1));
        List<String> wrong = new ArrayList<>();
        int walkers = 0, others = 0;
        for (ResourceLocation id : VehicleCatalogue.ids()) {
            AbstractVehicle summoned = summon(level, at, id);
            boolean walker = summoned instanceof WalkerVehicle;
            Vec3 stands = at;
            if (walker) {
                walkers++;
                double sole = summoned.getY() + summoned.getSuspensionUnits().stream().mapToDouble(leg -> leg.restGround()).min().orElseThrow();
                if (Math.abs(sole - at.y) > 1e-9) {
                    wrong.add(id + ": sole " + (sole - at.y) + " off the ground");
                }
                stands = summoned.position();
            } else {
                others++;
            }
            AbstractVehicle plain = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                    .construct(level, stands, 0, YAW);
            plain.setDisplayId(id);
            helper.assertTrue(level.addFreshEntity(plain), id + " could not be added");
            if (!summoned.position().equals(plain.position())) {
                wrong.add(id + ": at " + summoned.position() + ", plain " + plain.position());
            }
            if (!walker && !summoned.getBoundingBox().equals(plain.getBoundingBox())) {
                wrong.add(id + ": box " + summoned.getBoundingBox() + ", plain " + plain.getBoundingBox());
            }
            if (summoned.getPartUnits().size() != plain.getPartUnits().size()) {
                wrong.add(id + ": parts " + summoned.getPartUnits().size() + ", plain " + plain.getPartUnits().size());
            }
            CompoundTag a = saved(summoned), b = saved(plain);
            for (String key : a.getAllKeys()) {
                if (!a.get(key).equals(b.get(key))) {
                    wrong.add(id + ": " + key + " " + a.get(key) + ", plain " + b.get(key));
                }
            }
            if (!a.getAllKeys().equals(b.getAllKeys())) {
                wrong.add(id + ": keys " + a.getAllKeys() + ", plain " + b.getAllKeys());
            }
            summoned.discard();
            plain.discard();
        }
        CombinedAssault.LOGGER.info("catalogue summon: {} walkers, {} others, {} differences", walkers, others, wrong.size());
        helper.assertTrue(walkers > 0 && others > 0, "walkers " + walkers + ", others " + others);
        helper.assertTrue(wrong.isEmpty(), String.join("\n", wrong));
        helper.succeed();
    }

    private static AbstractVehicle summon(ServerLevel level, Vec3 at, ResourceLocation id) {
        if (!VehicleCatalogue.summon(level, at, YAW, id)) {
            throw new IllegalStateException(id + " not summoned");
        }
        return level.getEntitiesOfClass(AbstractVehicle.class, AABB.ofSize(at, 8, 8, 8),
                v -> !v.isRemoved() && id.equals(v.getDisplayId())).getFirst();
    }

    private static CompoundTag saved(AbstractVehicle vehicle) {
        CompoundTag tag = vehicle.saveWithoutId(new CompoundTag());
        tag.remove("UUID");
        return tag;
    }
}

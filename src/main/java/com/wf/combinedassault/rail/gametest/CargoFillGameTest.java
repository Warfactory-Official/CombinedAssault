package com.wf.combinedassault.rail.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.ModelMounts;
import com.wf.combinedassault.cargo.fill.CargoSummary;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.rail.car.RailCar;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.ContainerCraft;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The wagon's {@code cargo_fill} box, and what clients are told of the hold. */
@PrefixGameTestTemplate(false)
public final class CargoFillGameTest {

    private static final int SYNCED = ContainerCraft.FILL_INTERVAL + 2;

    private CargoFillGameTest() {
    }

    private static CargoSummary summary(GameTestHelper helper, RailCar car) {
        return CargoSummary.read(car.cargoFill(), helper.getLevel().registryAccess());
    }

    private static void near(GameTestHelper helper, double actual, double expected, String what) {
        helper.assertTrue(Math.abs(actual - expected) < 1e-3, what + ": " + actual + ", expected " + expected);
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void theWagonsHoldShowsInItsBox(GameTestHelper helper) {
        ResourceLocation id = CombinedAssault.modLocation("rail_wagon");
        BaseVehicleData<?> data = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow();
        Vec3 at = TrainGameTest.lane(helper, 39);
        List<ChunkPos> chunks = ForcedChunks.along(at.add(-16, 0, -16), at.add(16, 0, 16));
        ForcedChunks.set(helper.getLevel(), chunks, true);
        RailCar car = (RailCar) data.construct(helper.getLevel(), at, 0, 0);
        car.setDisplayId(id);
        car.setNoGravity(true);

        int slots = car.getContainerSize();
        CompoundTag[] sent = new CompoundTag[1];
        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(helper.getLevel(), chunks))
                .thenExecute(() -> {
                    helper.getLevel().addFreshEntity(car);
                    helper.assertTrue(car.cargoFills().size() == 1, "boxes " + car.cargoFills());
                    ModelMounts.Mount box = car.cargoFills().getFirst();
                    near(helper, box.origin().y - box.scale().y / 2, 1.3, "floor");
                    near(helper, box.origin().y + box.scale().y / 2, 2.6, "full");
                    helper.assertTrue(box.scale().x <= 2.64f && box.scale().z <= 12.84f, "wider than the hold: " + box.scale());
                })
                .thenExecuteAfter(SYNCED, () -> {
                    helper.assertTrue(car.cargoFill().isEmpty(), "empty hold sends " + car.cargoFill());
                    near(helper, car.cargoSurface() - car.getY(), 1.3, "empty surface");
                    for (int slot = 0; slot < slots / 2; slot++) {
                        car.setItem(slot, new ItemStack(Items.IRON_INGOT, 64));
                    }
                })
                .thenExecuteAfter(SYNCED, () -> {
                    CargoSummary half = summary(helper, car);
                    helper.assertTrue(half.level() == CargoSummary.LEVELS / 2 && half.kinds().size() == 1
                            && half.kinds().getFirst().item().is(Items.IRON_INGOT)
                            && half.kinds().getFirst().share() == CargoSummary.SHARES, "half " + car.cargoFill());
                    near(helper, car.cargoSurface() - car.getY(), 1.95, "half surface");
                    sent[0] = car.cargoFill();
                    // Stacks moved about and topped down: nothing a client can see.
                    car.setItem(slots - 1, car.removeItemNoUpdate(0));
                    car.removeItem(1, 1);
                })
                .thenExecuteAfter(SYNCED, () -> {
                    helper.assertTrue(car.cargoFill() == sent[0], "sent again: " + car.cargoFill());
                    for (int slot = 0; slot < slots; slot++) {
                        car.setItem(slot, new ItemStack(slot % 2 == 0 ? Items.COBBLESTONE : Items.IRON_INGOT, 64));
                    }
                })
                .thenExecuteAfter(SYNCED, () -> {
                    CargoSummary full = summary(helper, car);
                    helper.assertTrue(full.level() == CargoSummary.LEVELS && full.kinds().size() == 2
                            && full.kinds().get(0).item().is(Items.COBBLESTONE)
                            && full.kinds().get(0).share() == CargoSummary.SHARES / 2, "full " + car.cargoFill());
                    near(helper, car.cargoSurface() - car.getY(), 2.6, "full surface");
                    car.clearContent();
                })
                .thenExecuteAfter(SYNCED, () -> {
                    helper.assertTrue(car.cargoFill().isEmpty(), "emptied hold sends " + car.cargoFill());
                    car.discard();
                    ForcedChunks.set(helper.getLevel(), chunks, false);
                })
                .thenSucceed();
    }
}

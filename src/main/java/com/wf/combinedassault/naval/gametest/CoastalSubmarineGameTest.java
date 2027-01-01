package com.wf.combinedassault.naval.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.naval.ShipVehicle;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.part.MissileHolderUnit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.missile.api.MissileEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@PrefixGameTestTemplate(false)
public class CoastalSubmarineGameTest {

    private static final double SURFACE = 37 + 8.0 / 9.0;
    private static final double DEPTH = 20;

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, batch = "naval_coastal", template = "sea_trench", timeoutTicks = 1600)
    public static void aCoastalSubmarineFiresFromDepthAndSurfaces(GameTestHelper helper) {
        Vec3 zero = Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO));
        AbstractVehicle vehicle = CommonAssetsManager.vehicleDataManager().getVehicleData(CombinedAssault.modLocation("ghadir")).orElseThrow()
                .construct(helper.getLevel(), zero.add(70, SURFACE - 2.3, 12.5), 0, 90);
        vehicle.setDisplayId(CombinedAssault.modLocation("ghadir"));
        helper.getLevel().addFreshEntity(vehicle);
        vehicle.setEnergy(vehicle.energyInfo.capacityUnits());
        ShipVehicle sub = (ShipVehicle) vehicle;
        List<MissileEntity> salvo = new ArrayList<>();
        List<Vec3> mouths = new ArrayList<>();
        String[] report = {""};
        helper.startSequence().thenIdle(100).thenExecute(() -> {
            double line = depth(sub, zero);
            report[0] += String.format(Locale.ROOT, "afloat %.2f under, pitch %.1f roll %.1f; ", line, sub.getXRot(), sub.getZRot());
            helper.assertTrue(Math.abs(line) < 0.2, report[0]);
            ItemStack round = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("wflib:missile_torpedo")));
            int taken = 0;
            while (taken < 3 && MissileHolderUnit.tryLoad(sub, round.copy())) {
                taken++;
            }
            helper.assertTrue(taken == 2, taken + " torpedoes for two tubes");
            sub.toggleEngine(true);
            sub.setPower(100);
            sub.setDepthSetting(DEPTH);
        }).thenIdle(450).thenExecute(() -> {
            report[0] += String.format(Locale.ROOT, "dived to %.2f; ", depth(sub, zero));
            helper.assertTrue(Math.abs(depth(sub, zero) - DEPTH) < 0.5 && sub.getHealth() == sub.getMaxHealth(), report[0]);
            List<AimContext> tubes = ((WeaponUnit) sub.getPartUnit("torpedo_tubes").orElseThrow()).aimContexts();
            tubes.forEach(tube -> tube.position = sub.position().add(sub.getForward().scale(60)).add(0, 1.3, 0));
            ((WeaponUnit) sub.getPartUnit("helm").orElseThrow()).shoot(0, new ArrayList<>(tubes), null);
            salvo.addAll(helper.getLevel().getEntitiesOfClass(MissileEntity.class, sub.getBoundingBox().inflate(40)));
            salvo.forEach(torpedo -> mouths.add(torpedo.position()));
            helper.assertTrue(salvo.size() == 2, report[0] + salvo.size() + " torpedoes left the tubes");
        }).thenIdle(30).thenExecute(() -> {
            for (int i = 0; i < 2; i++) {
                MissileEntity torpedo = salvo.get(i);
                double run = torpedo.position().subtract(mouths.get(i)).dot(sub.getForward());
                report[0] += String.format(Locale.ROOT, "tube %d: from %.1f ahead, ran %.1f, under water %b; ", i,
                        mouths.get(i).subtract(sub.position()).dot(sub.getForward()), run, torpedo.isSubmerged());
                helper.assertTrue(torpedo.isAlive() && torpedo.isSubmerged() && run > 5, report[0]);
            }
            helper.assertTrue(sub.getHealth() == sub.getMaxHealth(), report[0] + "hull hurt");
            salvo.forEach(MissileEntity::discard);
            sub.setDepthSetting(0);
        }).thenIdle(450).thenExecute(() -> {
            report[0] += String.format(Locale.ROOT, "surfaced %.2f under", depth(sub, zero));
            helper.assertTrue(Math.abs(depth(sub, zero)) < 0.4, report[0]);
            CombinedAssault.LOGGER.info("coastal submarine {}", report[0]);
            sub.discard();
        }).thenSucceed();
    }

    private static double depth(ShipVehicle sub, Vec3 zero) {
        return zero.y + SURFACE - sub.getY() - sub.params().waterline;
    }
}

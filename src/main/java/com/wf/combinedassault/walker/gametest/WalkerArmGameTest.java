package com.wf.combinedassault.walker.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.kit.HardwareKit;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.combinedassault.weapon.part.data.WeaponUnitData;
import com.wf.combinedassault.weapon.pojo.AimContext;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Walker arm hardpoint: kits hung on {@code arm}, selected and fired by the pilot ({@code fired_by}). */
@PrefixGameTestTemplate(false)
public class WalkerArmGameTest {

    private static final String TEMPLATE = "empty";
    private static final ResourceLocation BIPED = CombinedAssault.modLocation("walker_biped");

    /** Every kit: pilot's selected gun, from a muzzle ahead of the housing, nothing of another kit in the list. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE)
    public static void walkerArmTakesEveryKit(GameTestHelper helper) {
        AbstractVehicle walker = spawn(helper);
        WeaponUnit pilot = unit(walker, "turret");
        WeaponUnit arm = unit(walker, "arm");
        List<String> problems = new ArrayList<>();
        if (!CombinedAssault.modLocation("m134").equals(pilot.currentWeaponId())) {
            problems.add("spawned with " + pilot.currentWeaponId());
        }
        List<HardwareKit> kits = arm.hardpoint().kits();
        for (int i = 0; i < kits.size(); i++) {
            arm.fitKit(-1);
            arm.fitKit(i);
            AbstractVehicleWeapon<?> gun = pilot.currentWeapon();
            String kit = kits.get(i).id().getPath();
            if (pilot.currentWeaponId() == null || gun.getWeaponUnit() != arm || arm.mountedWeapon() != gun) {
                problems.add(kit + " fitted, pilot has " + pilot.currentWeaponId());
                continue;
            }
            Vec3 muzzle = arm.aimContext().from.subtract(walker.position());
            if (muzzle.z < 1 || Math.abs(muzzle.x) < 1.1 || Math.abs(muzzle.y - 3.97) > 0.4) {
                problems.add(kit + " muzzle " + muzzle);
            }
            long listed = pilot.weapons.stream().filter(w -> w.getWeaponUnit() == arm && pilot.carries(w)).count();
            if (listed != kits.get(i).weapons().size()) {
                problems.add(kit + " lists " + listed + " arm guns");
            }
        }
        walker.discard();
        helper.assertTrue(kits.size() >= 5 && problems.isEmpty(), kits.size() + " kits: " + String.join("; ", problems));
        helper.succeed();
    }

    /** Off => rockets selected, no arm gun left to pick; saved and loaded => kit and selection kept. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE)
    public static void walkerArmEmptyLeavesTheRockets(GameTestHelper helper) {
        AbstractVehicle walker = spawn(helper);
        WeaponUnit pilot = unit(walker, "turret");
        WeaponUnit arm = unit(walker, "arm");
        arm.fitKit(-1);
        ResourceLocation left = pilot.currentWeaponId();
        boolean armGun = false;
        for (int i = 0; i < pilot.weapons.size(); i++) {
            pilot.switchWeapon(false, true, false);
            armGun |= pilot.currentWeapon().getWeaponUnit() == arm;
        }
        arm.fitKit(arm.hardpoint().indexOf(CombinedAssault.modLocation("m2")));
        ResourceLocation fitted = pilot.currentWeaponId();
        CompoundTag saved = walker.saveWithoutId(new CompoundTag());
        walker.discard();
        AbstractVehicle loaded = spawn(helper);
        loaded.load(saved);
        ResourceLocation kept = unit(loaded, "turret").currentWeaponId();
        loaded.discard();
        helper.assertTrue(CombinedAssault.modLocation("hydra_70").equals(left) && !armGun, "bare arm: " + left
                + ", arm gun offered " + armGun);
        helper.assertTrue(CombinedAssault.modLocation("gun_12.7mm").equals(fitted) && fitted.equals(kept),
                "M2 fitted " + fitted + ", after reload " + kept);
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE)
    public static void walkerArmLaunchesAStinger(GameTestHelper helper) {
        AbstractVehicle walker = spawn(helper);
        WeaponUnit pilot = unit(walker, "turret");
        WeaponUnit arm = unit(walker, "arm");
        arm.fitKit(arm.hardpoint().indexOf(CombinedAssault.modLocation("stinger_pod")));
        AbstractVehicleWeapon<?> pod = pilot.currentWeapon();
        boolean infrared = pilot.getLockSensorType() == WeaponUnitData.LockSensorType.IR;
        pod.setLoadedRound(new ItemStack(BuiltInRegistries.ITEM.get(Ids.parse("wflib:missile_fim_92"))));
        pod.setRemainAmmo(4);
        AimContext aim = arm.aimContext();
        Vec3 muzzle = aim.from;
        aim.position = muzzle.add(0, 0, 200);
        boolean shot = pod.shoot(new ArrayList<>(List.of(aim)), null);
        List<MissileEntity> missiles = helper.getLevel().getEntitiesOfClass(MissileEntity.class, new AABB(muzzle, muzzle).inflate(2));
        int flown = missiles.size();
        missiles.forEach(MissileEntity::discard);
        int left = pod.getRemainAmmo();
        walker.discard();
        helper.assertTrue(infrared && shot && flown == 1 && left == 3, "infrared " + infrared + ", shot " + shot + ", "
                + flown + " missiles, " + left + " left");
        helper.succeed();
    }

    private static WeaponUnit unit(AbstractVehicle vehicle, String part) {
        return (WeaponUnit) vehicle.getPartUnit(part).orElseThrow();
    }

    /** One missile out of each canister. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aSamQuadEmptiesItsCanisters(GameTestHelper helper) {
        AbstractVehicle walker = spawn(helper, CombinedAssault.modLocation("walker_quad_sam"));
        WeaponUnit gunner = unit(walker, "turret");
        AbstractVehicleWeapon<?> rail = gunner.currentWeapon();
        boolean radar = gunner.getLockSensorType() == WeaponUnitData.LockSensorType.RF;
        rail.setLoadedRound(new ItemStack(BuiltInRegistries.ITEM.get(CombinedAssault.modLocation("missile_fb_10"))));
        rail.setRemainAmmo(4);
        AimContext aim = unit(walker, "launcher").aimContext();
        Vec3 muzzle = aim.from;
        aim.position = muzzle.add(0, 100, 200);
        List<Vec3> flown = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            rail.shoot(new ArrayList<>(List.of(aim)), null);
            for (MissileEntity missile : helper.getLevel().getEntitiesOfClass(MissileEntity.class, new AABB(muzzle, muzzle).inflate(6))) {
                flown.add(missile.position().subtract(walker.position()));
                missile.discard();
            }
        }
        int left = rail.getRemainAmmo();
        long places = flown.stream().map(at -> Math.round(at.x * 5) + " " + Math.round(at.y * 5)).distinct().count();
        walker.discard();
        helper.assertTrue(radar && left == 0 && places == 4, "radar lock " + radar + ", " + left + " left, launched from " + flown);
        helper.succeed();
    }

    private static AbstractVehicle spawn(GameTestHelper helper) {
        return spawn(helper, BIPED);
    }

    private static AbstractVehicle spawn(GameTestHelper helper, ResourceLocation id) {
        BaseVehicleData<?> data = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle vehicle = data.construct(helper.getLevel(), Vec3.atBottomCenterOf(at), 0, 0);
        vehicle.setDisplayId(id);
        helper.assertTrue(helper.getLevel().addFreshEntity(vehicle), id + " not added");
        return vehicle;
    }
}

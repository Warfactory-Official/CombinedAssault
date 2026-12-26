package com.wf.combinedassault.walker.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.indirect.GunLaying;
import com.wf.combinedassault.indirect.IndirectFire;
import com.wf.combinedassault.indirect.LayingMode;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.ammo.api.AmmoItems;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Commander: on his target whatever the turret does. Twin guns: linked = one gunner, shots in turn; split = each gunner his own, kept on target while the turret turns. */
@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class SpiderGunGameTest {
    private static final int LAID = 200, SPLIT = 400, LEFT = 420;

    @GameTest(template = "empty", timeoutTicks = 500, batch = "spider_guns")
    public static void spiderGunsLinkAndSplit(GameTestHelper helper) {
        var id = CombinedAssault.modLocation("walker_spider");
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle spider = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                .construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY() + 80, at.getZ() + 0.5), 0, 0);
        spider.setDisplayId(id);
        spider.setNoGravity(true);
        helper.getLevel().addFreshEntity(spider);
        spider.setEnergy(spider.energyInfo.capacityUnits());
        spider.toggleEngine(true);
        WeaponUnit left = (WeaponUnit) spider.getPartUnit("turret").orElseThrow(), right = (WeaponUnit) spider.getPartUnit("gun_right").orElseThrow(),
                roof = (WeaponUnit) spider.getPartUnit("commander").orElseThrow();
        LivingEntity first = EntityType.VILLAGER.create(helper.getLevel()), second = EntityType.VILLAGER.create(helper.getLevel()),
                commander = EntityType.VILLAGER.create(helper.getLevel());
        List<String> wrong = new ArrayList<>();
        int[] tick = {0};
        helper.onEachTick(() -> {
            int t = tick[0]++;
            if (t > LEFT) {
                return;
            }
            left.setOwner(first);
            right.setOwner(t > LAID && t < LEFT ? second : null);
            Vec3 a = spider.position().add(-150, 30, 260), b = spider.position().add(-190, 10, 230), c = spider.position().add(-120, 30, 275);
            left.aim(t <= LAID ? a : c);
            Vec3 behind = spider.position().add(60, 10, -200);
            roof.setOwner(commander);
            roof.aim(behind);
            if ((t > LAID - 50 && t < LAID || t > SPLIT - 150 && t < SPLIT) && off(roof, behind) > 1) {
                check(wrong, "t" + t + " roof gun off " + off(roof, behind), false);
            }
            if (t < LAID) {
                right.aim(spider.position().add(0, 0, 300));
            } else if (t > LAID) {
                right.aim(b);
            }
            if (t == LAID) {
                check(wrong, "linked", right.following() && right.gunner() == first);
                check(wrong, "left on a " + off(left, a), off(left, a) < 1);
                check(wrong, "right on a " + off(right, a), off(right, a) < 1);
                List<WeaponUnit> shots = new ArrayList<>();
                for (WeaponUnit gun : List.of(left, right)) {
                    gun.currentWeapon().setLoadedRound(AmmoItems.stack(Ids.of("wflib", "155mm/he"), 1));
                    gun.currentWeapon().setRemainAmmo(1);
                }
                for (int shot = 0; shot < 2; shot++) {
                    List<AbstractVehicleWeapon<?>> trigger = left.trigger();
                    check(wrong, "one barrel per pull " + trigger.size(), trigger.size() == 1);
                    if (trigger.size() != 1) {
                        break;
                    }
                    WeaponUnit gun = trigger.getFirst().getWeaponUnit();
                    gun.shoot(0, List.of(gun.aimContext()), first);
                    shots.add(gun);
                    check(wrong, "barrel " + shot + " empty", gun.currentWeapon().getRemainAmmo() == 0);
                    check(wrong, "gap after shot " + shot, left.trigger().isEmpty());
                    WeaponUnit other = gun == left ? right : left;
                    if (shot == 0) {
                        other.shoot(0, List.of(other.aimContext()), first);
                        check(wrong, "server holds the other barrel", other.currentWeapon().getRemainAmmo() == 1);
                        pause(gun.currentWeapon().getShootInterval());
                    }
                }
                check(wrong, "in turn " + shots.size(), shots.size() == 2 && shots.get(0) != shots.get(1));
                check(wrong, "second gunner has no trigger while linked", right.trigger().isEmpty());
                left.switchWeapon(true, true, false);
            }
            if (t > SPLIT - 150 && t < SPLIT && off(right, b) > 1) {
                check(wrong, "t" + t + " right off b " + off(right, b), false);
            }
            if (t == SPLIT) {
                check(wrong, "split", !right.following() && right.gunner() == second && left.trigger().size() <= 1);
                check(wrong, "left on c " + off(left, c), off(left, c) < 1);
                pause(right.currentWeapon().getShootInterval());
                check(wrong, "second gunner's own trigger", right.trigger().equals(List.of(right.currentWeapon()))
                        && left.trigger().equals(List.of(left.currentWeapon())));
            }
            if (t == LEFT) {
                check(wrong, "empty seat => linked again", right.following() && right.gunner() == first);
                CombinedAssault.LOGGER.info("[spider] guns left {} right {} roof {} wrong {}", off(left, c), off(right, b), off(roof, behind), wrong);
                spider.discard();
                if (wrong.isEmpty()) {
                    helper.succeed();
                } else {
                    helper.fail(String.join("; ", wrong.subList(0, Math.min(6, wrong.size()))));
                }
            }
        });
    }

    /** Both guns swung with the hull level; tilted hull: laid angles only, a hull tilted every tick drifts out of the ticking chunks. */
    @GameTest(template = "empty", timeoutTicks = 1700, batch = "spider_guns_upright")
    public static void spiderGunsLayUpright(GameTestHelper helper) {
        var id = CombinedAssault.modLocation("walker_spider");
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle spider = CommonAssetsManager.vehicleDataManager().getVehicleData(id).orElseThrow()
                .construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY() + 80, at.getZ() + 0.5), 0, 0);
        spider.setDisplayId(id);
        spider.setNoGravity(true);
        helper.getLevel().addFreshEntity(spider);
        spider.setEnergy(spider.energyInfo.capacityUnits());
        spider.toggleEngine(true);
        WeaponUnit left = (WeaponUnit) spider.getPartUnit("turret").orElseThrow(), right = (WeaponUnit) spider.getPartUnit("gun_right").orElseThrow();
        LivingEntity gunner = EntityType.VILLAGER.create(helper.getLevel());
        double[][] lays = {{45, 0}, {80, 60}, {87, -70}, {89, 150}, {89.9, 20}};
        List<String> wrong = new ArrayList<>();
        int[] tick = {0};
        helper.onEachTick(() -> {
            int t = tick[0]++, lay = t / LAID;
            if (lay >= lays.length) {
                return;
            }
            left.setOwner(gunner);
            GunLaying laying = left.indirectFire();
            laying.setMode(LayingMode.MANUAL);
            laying.setElevation(lays[lay][0]);
            laying.setAzimuth(lays[lay][1]);
            IndirectFire.lay(left);
            if (t % LAID != LAID - 1) {
                return;
            }
            for (WeaponUnit gun : List.of(left, right)) {
                Vec3 bore = gun.worldVec().normalize();
                double off = Math.toDegrees(Math.acos(Math.min(1, bore.dot(laying.direction()))));
                double bearing = Math.abs(Mth.wrapDegrees(gun.worldRot().y - lays[lay][1]));
                CombinedAssault.LOGGER.info("[spider] laid {} / {}: {} off {} bearing off {} hull {}/{}", lays[lay][0], lays[lay][1],
                        gun.getData().getId(), off, bearing, spider.getXRot(), spider.getZRot());
                check(wrong, gun.getData().getId() + " at " + lays[lay][0] + " off " + off + " bearing " + bearing, off < 0.05 && bearing < 3);
            }
            spider.setXRot(6);
            spider.setZRot(-4);
            IndirectFire.lay(left);
            for (WeaponUnit gun : List.of(left, right)) {
                Vec3 bore = gun.worldVec(gun.getXAimRot(), gun.getYAimRot()).normalize();
                double off = Math.toDegrees(Math.acos(Math.min(1, bore.dot(laying.direction()))));
                CombinedAssault.LOGGER.info("[spider] tilted, laid {}: {} off {}", lays[lay][0], gun.getData().getId(), off);
                check(wrong, gun.getData().getId() + " tilted at " + lays[lay][0] + " off " + off, off < 0.05);
            }
            spider.setXRot(0);
            spider.setZRot(0);
            if (lay == lays.length - 1) {
                spider.discard();
                if (wrong.isEmpty()) {
                    helper.succeed();
                } else {
                    helper.fail(String.join("; ", wrong));
                }
            }
        });
    }

    /** Shot intervals run on the wall clock. */
    private static void pause(long ms) {
        try {
            Thread.sleep(ms + 50);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void check(List<String> wrong, String what, boolean ok) {
        if (!ok) {
            wrong.add(what);
        }
    }

    /** deg between bore and the line from the gun to {@code target}. */
    private static double off(WeaponUnit gun, Vec3 target) {
        return Math.toDegrees(Math.acos(Math.min(1, gun.worldVec().normalize().dot(target.subtract(gun.aimPivot()).normalize()))));
    }
}

package com.wf.combinedassault.firecontrol.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.firecontrol.FireControl;
import com.wf.combinedassault.firecontrol.TargetClasses;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.combinedassault.weapon.AbstractVehicleWeapon;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.ammo.api.AmmoItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;

/** Mk 15 {@code fire_control}: unmanned acquisition + fire on a class, filters refuse, settings round-trip. */
@PrefixGameTestTemplate(false)
public class FireControlGameTest {

    private static final String TEMPLATE = "empty";
    private static final ResourceLocation MK15 = CombinedAssault.modLocation("mk15");
    private static final ResourceLocation AP = ResourceLocation.fromNamespaceAndPath("wflib", "20x102/ap");
    /** Pitch > 2 x mk15 range: no station sees another lane's target. */
    private static final int LANE_Z = -6200, LANE_PITCH = -256, FLOOR_X = 3, FLOOR_Z = 24;
    /** Zombie stands this far down the lane. */
    private static final Vec3 ZOMBIE_AT = new Vec3(0, 1, 18);
    private static final int WATCH = 80;

    private static void onLane(GameTestHelper helper, int lane, TestLanes.Body body) {
        TestLanes.run(helper, LANE_Z + lane * LANE_PITCH, FLOOR_X, FLOOR_Z, MK15, body, at -> {
        });
    }

    private static WeaponUnit station(AbstractVehicle vehicle) {
        return (WeaponUnit) vehicle.getPartUnit("ciws").orElseThrow();
    }

    /** AUTO, hostile on, loaded; returns the gun. */
    private static AbstractVehicleWeapon<?> arm(AbstractVehicle vehicle, Consumer<FireControl> settings) {
        WeaponUnit unit = station(vehicle);
        FireControl fc = unit.fireControl();
        fc.setMode(FireControl.Mode.AUTO);
        fc.toggle(TargetClasses.HOSTILE);
        settings.accept(fc);
        AbstractVehicleWeapon<?> gun = unit.currentWeapon();
        gun.setRemainAmmo(400);
        gun.setLoadedRound(AmmoItems.stack(AP, 1));
        return gun;
    }

    private static Zombie zombie(GameTestHelper helper, AbstractVehicle vehicle) {
        Zombie zombie = EntityType.ZOMBIE.create(helper.getLevel());
        Vec3 at = vehicle.position().add(ZOMBIE_AT);
        zombie.moveTo(at.x, at.y, at.z, 180, 0);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        helper.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void unmannedItKillsAHostile(GameTestHelper helper) {
        Zombie[] z = new Zombie[1];
        int[] shots = {0};
        int[] ticks = {0};
        onLane(helper, 0, (seq, v) -> seq.thenExecute(() -> {
            AbstractVehicleWeapon<?> gun = arm(v.get(), fc -> {
            });
            shots[0] = gun.shotCount();
            z[0] = zombie(helper, v.get());
        }).thenWaitUntil(() -> helper.assertTrue(!z[0].isAlive() || ++ticks[0] >= WATCH, "waiting"))
                .thenExecute(() -> {
                    int fired = station(v.get()).currentWeapon().shotCount() - shots[0];
                    boolean dead = !z[0].isAlive();
                    z[0].discard();
                    helper.assertTrue(fired > 0, "no shot in " + WATCH + " ticks");
                    helper.assertTrue(dead, "zombie survived " + fired + " firings");
                }));
    }

    /** Whitelisted name, blacklisted type, class off: three lanes, no shot at the zombie in any. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void refusedTargetsAreNotEngaged(GameTestHelper helper) {
        Zombie[] z = new Zombie[1];
        int[] ticks = {0};
        onLane(helper, 1, (seq, v) -> seq.thenExecute(() -> {
            arm(v.get(), fc -> {
                fc.whitelist("Friend");
                fc.filter(ResourceLocation.withDefaultNamespace("husk"));
                fc.setBlacklist(true);
            });
            z[0] = zombie(helper, v.get());
            z[0].setCustomName(Component.literal("Friend"));
        }).thenWaitUntil(() -> helper.assertTrue(++ticks[0] >= WATCH, "waiting")).thenExecute(() -> {
            FireControl fc = station(v.get()).fireControl();
            int fired = station(v.get()).currentWeapon().shotCount();
            boolean alive = z[0].isAlive();
            // type filter: unnamed zombie, zombie type blacklisted
            z[0].setCustomName(null);
            fc.filter().clear();
            fc.filter(ResourceLocation.withDefaultNamespace("zombie"));
            boolean typeRefused = !fc.accepts(z[0]);
            // whitelist mode: only listed types engaged
            fc.setBlacklist(false);
            boolean typeOnly = fc.accepts(z[0]);
            // class off
            fc.toggle(TargetClasses.HOSTILE);
            boolean classOff = !fc.accepts(z[0]);
            z[0].discard();
            helper.assertTrue(fired == 0 && alive, "fired " + fired + " at a whitelisted name");
            helper.assertTrue(typeRefused, "blacklisted type accepted");
            helper.assertTrue(typeOnly, "whitelist-mode listed type refused");
            helper.assertTrue(classOff, "accepted with its class off");
        }));
    }

    /** Settings survive save -> load; queue only on indirect stations. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void settingsRoundTrip(GameTestHelper helper) {
        onLane(helper, 2, (seq, v) -> seq.thenExecute(() -> {
            FireControl fc = station(v.get()).fireControl();
            fc.setMode(FireControl.Mode.AUTO);
            fc.toggle(TargetClasses.PLAYERS);
            fc.whitelist("Alice");
            fc.filter(ResourceLocation.withDefaultNamespace("creeper"));
            fc.setBlacklist(false);
            FireControl copy = new FireControl(station(v.get()), fc.spec());
            copy.load(fc.save());
            helper.assertTrue(copy.mode() == FireControl.Mode.AUTO, "mode " + copy.mode());
            helper.assertTrue(copy.classes().equals(fc.classes()), "classes " + copy.classes());
            helper.assertTrue(copy.whitelist().equals(fc.whitelist()), "whitelist " + copy.whitelist());
            helper.assertTrue(copy.filter().equals(fc.filter()) && !copy.blacklist(), "filter " + copy.filter());
            helper.assertTrue(!fc.modes().contains(FireControl.Mode.QUEUE), "CIWS offers QUEUE");
            fc.setMode(FireControl.Mode.OFF);
        }));
    }
}

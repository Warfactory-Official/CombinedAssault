package com.wf.combinedassault.vehicleai.gametest;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.vehicleai.VehicleAI;
import com.wf.combinedassault.vehicleai.TargetClasses;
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

import java.util.List;
import java.util.function.Consumer;
import com.wf.wflib.platform.ids.Ids;

/** Mk 15 {@code vehicle_ai}: unmanned acquisition + fire on a class, filters refuse, settings round-trip. */
@PrefixGameTestTemplate(false)
public class VehicleAIGameTest {

    private static final String TEMPLATE = "empty";
    private static final ResourceLocation MK15 = CombinedAssault.modLocation("mk15");
    private static final ResourceLocation AP = Ids.of("wflib", "20x102/ap");
    /** Pitch > 2 x {@link #RANGE}: no station sees another lane's target. */
    private static final int LANE_Z = -6200, LANE_PITCH = -256, FLOOR_X = 3, FLOOR_Z = 24;
    /** Zombie stands this far down the lane. */
    private static final Vec3 ZOMBIE_AT = new Vec3(0, 1, 18);
    private static final int WATCH = 80;
    private static final double RANGE = 96;

    private static void onLane(GameTestHelper helper, int lane, TestLanes.Body body) {
        TestLanes.run(helper, LANE_Z + lane * LANE_PITCH, FLOOR_X, FLOOR_Z, MK15, body, at -> {
        });
    }

    private static WeaponUnit station(AbstractVehicle vehicle) {
        return (WeaponUnit) vehicle.getPartUnit("ciws").orElseThrow();
    }

    /** AUTO, hostile on, loaded; returns the gun. */
    private static AbstractVehicleWeapon<?> arm(AbstractVehicle vehicle, Consumer<VehicleAI> settings) {
        vehicle.setEnergy(vehicle.energyInfo.capacityUnits());
        WeaponUnit unit = station(vehicle);
        VehicleAI fc = unit.vehicleAI();
        fc.tune(RANGE, fc.base().energyPerTick());
        fc.setMode(VehicleAI.Mode.AUTO);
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

    /** Never-list name live, never-list type, never beats always, always beats classes, class off. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void refusedTargetsAreNotEngaged(GameTestHelper helper) {
        Zombie[] z = new Zombie[1];
        int[] ticks = {0};
        onLane(helper, 1, (seq, v) -> seq.thenExecute(() -> {
            arm(v.get(), fc -> fc.never("Friend"));
            z[0] = zombie(helper, v.get());
            z[0].setCustomName(Component.literal("Friend"));
        }).thenWaitUntil(() -> helper.assertTrue(++ticks[0] >= WATCH, "waiting")).thenExecute(() -> {
            VehicleAI fc = station(v.get()).vehicleAI();
            int fired = station(v.get()).currentWeapon().shotCount();
            boolean alive = z[0].isAlive();
            boolean nameRefused = !fc.accepts(z[0]);
            String zombie = Ids.withDefaultNamespace("zombie").toString();
            fc.never("Friend");
            fc.never(zombie);
            boolean typeRefused = !fc.accepts(z[0]);
            fc.always(zombie);
            boolean neverBeatsAlways = !fc.accepts(z[0]);
            fc.never(zombie);
            fc.toggle(TargetClasses.HOSTILE);
            boolean alwaysBeatsClasses = fc.accepts(z[0]);
            fc.always(zombie);
            boolean classOff = !fc.accepts(z[0]);
            z[0].discard();
            helper.assertTrue(fired == 0 && alive, "fired " + fired + " at a never-listed name");
            helper.assertTrue(nameRefused, "never-listed name accepted");
            helper.assertTrue(typeRefused, "never-listed type accepted");
            helper.assertTrue(neverBeatsAlways, "always beat the never list");
            helper.assertTrue(alwaysBeatsClasses, "always-listed type refused with classes off");
            helper.assertTrue(classOff, "accepted with its class off and unlisted");
        }));
    }

    /** Disjoint classes: a remote ground station is ground, a UAV autonomous, a manned helicopter aerial;
     * the CIWS default classes refuse both vehicle kinds. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void classesAreDisjointGroundAerialAutonomous(GameTestHelper helper) {
        onLane(helper, 3, (seq, v) -> seq.thenExecute(() -> {
            AbstractVehicle mk15 = v.get();
            VehicleAI fc = station(mk15).vehicleAI();
            boolean ciwsDefault = fc.classes().equals(List.of(TargetClasses.MISSILES, TargetClasses.AUTONOMOUS));
            AbstractVehicle emplacement = TestLanes.spawn(helper, CombinedAssault.modLocation("laser_emplacement"),
                    mk15.position().add(0, 0, 6));
            AbstractVehicle drone = TestLanes.spawn(helper, CombinedAssault.modLocation("mavic"),
                    mk15.position().add(0, 3, 6));
            AbstractVehicle helicopter = TestLanes.spawn(helper, CombinedAssault.modLocation("w3"),
                    mk15.position().add(0, 0, 12));
            boolean stationRefused = !fc.accepts(emplacement);
            boolean droneAccepted = fc.accepts(drone);
            boolean aircraftRefused = !fc.accepts(helicopter);
            fc.toggle(TargetClasses.GROUND);
            boolean stationAccepted = fc.accepts(emplacement);
            boolean groundIsNotAerial = !fc.accepts(helicopter);
            fc.toggle(TargetClasses.AERIAL);
            boolean aerialAccepted = fc.accepts(helicopter);
            emplacement.discard();
            drone.discard();
            helicopter.discard();
            fc.toggle(TargetClasses.GROUND);
            fc.toggle(TargetClasses.AERIAL);
            helper.assertTrue(ciwsDefault, "default classes " + fc.classes());
            helper.assertTrue(stationRefused, "CIWS engaged a ground station with vehicles off");
            helper.assertTrue(droneAccepted, "autonomous class refused a UAV");
            helper.assertTrue(aircraftRefused, "CIWS engaged a manned aircraft with vehicles off");
            helper.assertTrue(stationAccepted, "ground class on refused a ground station");
            helper.assertTrue(groundIsNotAerial, "ground class engaged an aircraft");
            helper.assertTrue(aerialAccepted, "aerial class refused an aircraft");
        }));
    }

    /** Settings survive save -> load; queue only on indirect stations. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void settingsRoundTrip(GameTestHelper helper) {
        onLane(helper, 2, (seq, v) -> seq.thenExecute(() -> {
            VehicleAI fc = station(v.get()).vehicleAI();
            fc.setMode(VehicleAI.Mode.AUTO);
            fc.toggle(TargetClasses.PLAYERS);
            fc.always("Alice");
            fc.never(Ids.withDefaultNamespace("zombie").toString());
            VehicleAI copy = new VehicleAI(station(v.get()), fc.spec());
            copy.load(fc.save());
            helper.assertTrue(copy.mode() == VehicleAI.Mode.AUTO, "mode " + copy.mode());
            helper.assertTrue(copy.classes().equals(fc.classes()), "classes " + copy.classes());
            helper.assertTrue(copy.always().equals(fc.always()), "always " + copy.always());
            helper.assertTrue(copy.never().equals(fc.never()), "never " + copy.never());
            helper.assertTrue(!fc.modes().contains(VehicleAI.Mode.QUEUE), "CIWS offers QUEUE");
            fc.setMode(VehicleAI.Mode.OFF);
        }));
    }
}

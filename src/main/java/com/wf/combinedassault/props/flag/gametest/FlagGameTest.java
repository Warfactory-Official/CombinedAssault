package com.wf.combinedassault.props.flag.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.VehicleHits;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagRefusal;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.flag.api.FlagImage;
import com.wf.combinedassault.props.flag.VehicleFlags;
import com.wf.wflib.flag.api.FlagSize;
import com.wf.combinedassault.props.flag.FlagUnit;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.gametest.TestLanes;
import com.wf.combinedassault.vehicle.lock.VehicleLock;
import com.wf.combinedassault.vehicle.part.PartUnit;
import com.wf.combinedassault.vehicle.part.RotatableUnit;
import com.wf.combinedassault.vehicle.part.SwitchableUnit;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.UUID;

@GameTestHolder(CombinedAssault.MOD_ID)
@PrefixGameTestTemplate(false)
public class FlagGameTest {
    private static final String TEMPLATE = "empty";
    private static final FlagImage HAZARD = new FlagImage.Resource(Ids.of("wflib", "hazard"));

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aPoleFlagTurnsWithTheTurret(GameTestHelper helper) {
        AbstractVehicle tank = spawn(helper, "t90");
        helper.runAfterDelay(5, () -> {
            FakePlayer player = player(helper, tank);
            RotatableUnit<?> turret = (RotatableUnit<?>) tank.getPartUnit("turret").orElseThrow();
            FlagUnit flag = placeOn(helper, player, tank, turret, false, new Vec3(0, 1, 0));
            Vec3 before = foot(flag);
            Vec3 up = axis(flag, new Vector3f(0, 1, 0));
            helper.assertTrue(up.y > 0.99, "pole not upright: " + up);
            turret.setYRot(turret.getYRot() + 90);
            helper.runAfterDelay(5, () -> {
                Vec3 after = foot(flag);
                tank.discard();
                helper.assertTrue(before.distanceTo(after) > 0.3, "turret turned, flag stayed: " + before + " -> " + after);
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void aPaintedFlagSwingsWithTheDoor(GameTestHelper helper) {
        AbstractVehicle humvee = spawn(helper, "humvee");
        helper.runAfterDelay(5, () -> {
            SwitchableUnit<?> door = (SwitchableUnit<?>) humvee.getPartUnit("door_fl").orElseThrow();
            FlagUnit flag = placeOn(helper, player(helper, humvee), humvee, door, true, new Vec3(1, 0, 0));
            helper.assertTrue(flag.roomHeight > 0 && flag.roomHeight <= FlagSize.SMALL.height, "room " + flag.roomHeight);
            Vec3 shut = axis(flag, new Vector3f(0, 0, 1));
            helper.assertTrue(shut.x > 0.8, "picture does not face out: " + shut);
            door.setOn(true);
            helper.runAfterDelay(80, () -> {
                Vec3 open = axis(flag, new Vector3f(0, 0, 1));
                humvee.discard();
                helper.assertTrue(shut.dot(open) < 0.8, "door open, flag still faces " + open);
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aFlagComesOffAsItsItem(GameTestHelper helper) {
        AbstractVehicle tank = spawn(helper, "t90");
        helper.runAfterDelay(5, () -> {
            FakePlayer player = player(helper, tank);
            FlagUnit flag = placeOn(helper, player, tank, tank.getPartUnit("turret").orElseThrow(), false, new Vec3(0, 1, 0));
            helper.assertTrue(player.getMainHandItem().isEmpty(), "item not used up");
            Vec3 pole = foot(flag).add(0, 0.6, 0);
            FlagUnit picked = VehicleFlags.pick(tank, pole.add(2, 0, 0), pole.subtract(2, 0, 0));
            boolean removed = picked == flag && VehicleFlags.remove(player, picked);
            int left = tank.getDecorationUnits().size();
            tank.discard();
            helper.assertTrue(removed && left == 0, "picked " + picked + ", left " + left);
            helper.assertTrue(player.getInventory().contains(s -> s.is(FlagContent.CLOTH_FLAG.get())
                    && new FlagChoice(HAZARD, FlagSize.SMALL, false).equals(s.get(FlagContent.FLAG_CHOICE.get()))), "item not returned");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aFlagSurvivesSavingAndLoading(GameTestHelper helper) {
        AbstractVehicle tank = spawn(helper, "t90");
        helper.runAfterDelay(5, () -> {
            FlagUnit flag = placeOn(helper, player(helper, tank), tank, tank.getPartUnit("turret").orElseThrow(), false, new Vec3(0, 1, 0));
            CompoundTag saved = new CompoundTag();
            tank.saveWithoutId(saved);
            AbstractVehicle copy = spawn(helper, "t90");
            copy.load(saved);
            FlagUnit loaded = copy.getDecorationUnits().get(flag.getId()) instanceof FlagUnit f ? f : null;
            tank.discard();
            copy.discard();
            helper.assertTrue(loaded != null, "flag not loaded: " + copy.getDecorationUnits());
            helper.assertTrue(loaded.choice.equals(flag.choice) && loaded.painted == flag.painted
                    && loaded.baseBoneName.equals(flag.baseBoneName) && loaded.offsetFromBone.distanceTo(flag.offsetFromBone) < 1e-4
                    && loaded.facing.equals(flag.facing, 1e-5f), "loaded " + loaded.choice + " on " + loaded.baseBoneName);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aLockedVehicleTakesNoFlagFromAStranger(GameTestHelper helper) {
        AbstractVehicle tank = spawn(helper, "t90");
        helper.runAfterDelay(5, () -> {
            FakePlayer owner = player(helper, tank);
            FlagUnit flag = placeOn(helper, owner, tank, tank.getPartUnit("turret").orElseThrow(), false, new Vec3(0, 1, 0));
            VehicleLock.set(owner, tank, VehicleLock.PLAYER);
            FakePlayer stranger = player(helper, tank);
            ItemStack stack = stack(false, HAZARD);
            Vec3 at = foot(flag);
            FlagRefusal refusal = VehicleFlags.place(stranger, stack, tank, at.add(0.3, 2, 0), at.add(0.3, -1, 0), 1.5f);
            boolean removed = VehicleFlags.remove(stranger, flag);
            int flags = tank.getDecorationUnits().size();
            tank.discard();
            helper.assertTrue(refusal == FlagRefusal.SILENT && stack.getCount() == 1 && !removed && flags == 1,
                    refusal + ", stack " + stack.getCount() + ", removed " + removed + ", flags " + flags);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aFactionFlagWithoutItsFactionIsPlain(GameTestHelper helper) {
        AbstractVehicle tank = spawn(helper, "t90");
        helper.runAfterDelay(5, () -> {
            FlagUnit flag = placeOn(helper, player(helper, tank), tank, tank.getPartUnit("turret").orElseThrow(), false,
                    new Vec3(0, 1, 0), new FlagImage.Faction(UUID.randomUUID()));
            flag.factionFlag = "gone";
            flag.pollFaction();
            tank.discard();
            helper.assertTrue(flag.factionFlag.isEmpty(), "flag id " + flag.factionFlag);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aClothFlagHangsUnderADrone(GameTestHelper helper) {
        AbstractVehicle drone = spawn(helper, "mavic");
        helper.runAfterDelay(5, () -> {
            FakePlayer player = player(helper, drone);
            Vec3 middle = drone.hits().centre(node -> true);
            ItemStack stack = stack(false, HAZARD);
            FlagRefusal refusal = VehicleFlags.place(player, stack, drone, middle.add(0, 2, 0), middle.subtract(0, 1, 0), 1.5f);
            FlagUnit flag = refusal == null ? (FlagUnit) drone.getDecorationUnits().values().iterator().next() : null;
            Vec3 edge = flag == null ? Vec3.ZERO : foot(flag);
            Vec3 front = flag == null ? Vec3.ZERO : axis(flag, new Vector3f(0, 0, 1));
            Vec3 nose = new Vec3(drone.rotYXZ().transform(new Vector3f(0, 0, 1)));
            FlagRefusal second = VehicleFlags.place(player, stack(false, HAZARD), drone, middle.add(0, 2, 0), middle.subtract(0, 1, 0), 1.5f);
            FlagUnit picked = VehicleFlags.pick(drone, middle.add(0, 2, 0), middle.subtract(0, 1, 0));
            drone.discard();
            helper.assertTrue(flag != null && flag.hanging && edge.y < middle.y && front.dot(nose) > 0.99,
                    "refused " + refusal + ", edge " + edge + ", middle " + middle + ", faces " + front);
            helper.assertTrue(second == FlagRefusal.FULL, "second banner: " + second);
            helper.assertTrue(picked == flag, "banner cannot be taken off from above");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aBannerHangsOnAHullSide(GameTestHelper helper) {
        AbstractVehicle carrier = spawn(helper, "m113");
        helper.runAfterDelay(5, () -> {
            Vec3 middle = carrier.hits().centre(node -> true);
            ItemStack stack = FlagContent.stack(false, new FlagChoice(HAZARD, FlagSize.SMALL, true), "");
            FlagRefusal refusal = VehicleFlags.place(player(helper, carrier), stack, carrier, middle.add(4, 0.4, 0), middle.add(0, 0.4, 0), 1.5f);
            FlagUnit flag = refusal == null ? (FlagUnit) carrier.getDecorationUnits().values().iterator().next() : null;
            Vec3 out = flag == null ? Vec3.ZERO : axis(flag, new Vector3f(0, 0, 1));
            Vec3 up = flag == null ? Vec3.ZERO : axis(flag, new Vector3f(0, 1, 0));
            Vec3 cloth = flag == null ? Vec3.ZERO : foot(flag).subtract(0, 0.3, 0);
            FlagUnit picked = VehicleFlags.pick(carrier, cloth.add(2, 0, 0), cloth.subtract(1, 0, 0));
            carrier.discard();
            helper.assertTrue(flag != null && flag.hanging && out.x > 0.99 && up.y > 0.99, "refused " + refusal + ", faces " + out);
            helper.assertTrue(picked == flag, "banner not picked");
            helper.succeed();
        });
    }

    /** View along the surface normal. */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aRoofIsPaintedFromStraightAbove(GameTestHelper helper) {
        AbstractVehicle carrier = spawn(helper, "m113");
        helper.runAfterDelay(5, () -> {
            Vec3 roof = carrier.position().add(0.6, 2, 0.9);
            FlagRefusal refusal = VehicleFlags.place(player(helper, carrier), stack(true, HAZARD), carrier,
                    roof.add(0, 2, 0), roof, 1.5f);
            FlagUnit flag = refusal == null ? (FlagUnit) carrier.getDecorationUnits().values().iterator().next() : null;
            Vec3 out = flag == null ? Vec3.ZERO : axis(flag, new Vector3f(0, 0, 1));
            carrier.discard();
            helper.assertTrue(out.y > 0.99, "refused " + refusal + ", faces " + out);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aTornOffPartDropsItsFlag(GameTestHelper helper) {
        AbstractVehicle tank = spawn(helper, "t90");
        helper.runAfterDelay(5, () -> {
            PartUnit<?> turret = tank.getPartUnit("turret").orElseThrow();
            placeOn(helper, player(helper, tank), tank, turret, false, new Vec3(0, 1, 0));
            turret.setDetached(true);
            helper.runAfterDelay(5, () -> {
                int left = tank.getDecorationUnits().size();
                int dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, tank.getBoundingBox().inflate(3),
                        e -> e.getItem().is(FlagContent.CLOTH_FLAG.get())).size();
                tank.discard();
                helper.assertTrue(left == 0 && dropped == 1, "left " + left + ", dropped " + dropped);
                helper.succeed();
            });
        });
    }

    private static AbstractVehicle spawn(GameTestHelper helper, String id) {
        return TestLanes.spawn(helper, CombinedAssault.modLocation(id), helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
    }

    private static FakePlayer player(GameTestHelper helper, AbstractVehicle vehicle) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "flag_hand"));
        player.moveTo(vehicle.getX() + 3, vehicle.getY(), vehicle.getZ());
        return player;
    }

    private static ItemStack stack(boolean painted, FlagImage image) {
        ItemStack stack = new ItemStack(painted ? FlagContent.PAINTED_FLAG.get() : FlagContent.CLOTH_FLAG.get());
        stack.set(FlagContent.FLAG_CHOICE.get(), new FlagChoice(image, FlagSize.SMALL, false));
        return stack;
    }

    private static FlagUnit placeOn(GameTestHelper helper, FakePlayer player, AbstractVehicle vehicle, PartUnit<?> part,
                                    boolean painted, Vec3 side) {
        return placeOn(helper, player, vehicle, part, painted, side, HAZARD);
    }

    /** Rays against {@code side} across the part until one takes the flag on that part. */
    private static FlagUnit placeOn(GameTestHelper helper, FakePlayer player, AbstractVehicle vehicle, PartUnit<?> part,
                                    boolean painted, Vec3 side, FlagImage image) {
        VehicleHits hits = vehicle.hits();
        Vec3 centre = hits.centre(part);
        ItemStack stack = stack(painted, image);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 across = new Vec3(side.y, side.x, 0);
        Vec3 along = new Vec3(0, 0, 1);
        FlagRefusal last = null;
        for (int i = 0; i < 81; i++) {
            Vec3 at = centre.add(across.scale((i % 9 - 4) * 0.15)).add(along.scale((i / 9 - 4) * 0.15));
            Vec3 from = at.add(side.scale(2));
            Vec3 to = at.subtract(side);
            VehicleHits.Hit hit = hits.surface(from, to);
            if (hit == null || hits.part(hit.node()) != part) {
                continue;
            }
            last = VehicleFlags.place(player, stack, vehicle, from, to, 1.5f);
            if (last == null) {
                return (FlagUnit) vehicle.getDecorationUnits().values().iterator().next();
            }
        }
        helper.fail("no place on " + part.getId() + " around " + centre + ", last " + last);
        throw new IllegalStateException();
    }

    private static Vec3 foot(FlagUnit flag) {
        return new Vec3(pose(flag).getTranslation(new Vector3f())).add(flag.getVehicle().position());
    }

    private static Vec3 axis(FlagUnit flag, Vector3f axis) {
        return new Vec3(pose(flag).transformDirection(axis));
    }

    private static Matrix4f pose(FlagUnit flag) {
        return flag.pose(flag.getVehicle().position(), new Matrix4f());
    }
}

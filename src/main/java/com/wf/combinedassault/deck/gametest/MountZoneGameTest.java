package com.wf.combinedassault.deck.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.deck.VehicleHarness;
import com.wf.combinedassault.deck.VehicleMounts;
import com.wf.combinedassault.deck.pojo.MountPointInfo;
import com.wf.combinedassault.deck.pojo.MountZoneInfo;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.VehicleContent;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import com.wf.combinedassault.dynamics.Attitude;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

/** Mount zones: free placement inside a declared bed, slots, clearance, whitelist, mass, wreck, pick-up. */
@PrefixGameTestTemplate(false)
public class MountZoneGameTest {

    private static final String TEMPLATE = "empty";
    private static final ResourceLocation CARRIER = CombinedAssault.modLocation("humvee");
    private static final ResourceLocation MORTAR = CombinedAssault.modLocation("m252a1");
    private static final ResourceLocation TRIPOD = CombinedAssault.modLocation("spg9");

    private static MountZoneInfo bed() {
        MountZoneInfo zone = new MountZoneInfo();
        zone.id = "bed";
        zone.min = new Vec3(-1, 1.5, -3);
        zone.max = new Vec3(1, 1.5, -1);
        zone.slots = 2;
        return zone;
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aZoneClampsAndSnapsTheAimedPoint(GameTestHelper helper) {
        AbstractVehicle carrier = carrier(helper, bed());
        if (carrier == null) {
            return;
        }
        FakePlayer player = aiming(helper, carrier, new Vec3(0.33, 1.5, -2.07));
        MountPointInfo snapped = VehicleMounts.aimedPoint(carrier, player, MORTAR.toString(), List.of("mortar"), 1f);
        if (!require(helper, snapped != null && near(snapped.offset, new Vec3(0.3, 1.5, -2.1)),
                "aim at (0.33,-2.07) should snap to (0.3,-2.1), got " + (snapped == null ? null : snapped.offset))) {
            return;
        }
        if (!require(helper, "bed#0".equals(snapped.id), "first slot id, got " + snapped.id)) {
            return;
        }
        player.discard();
        player = aiming(helper, carrier, new Vec3(1.4, 1.5, -2));
        MountPointInfo clamped = VehicleMounts.aimedPoint(carrier, player, MORTAR.toString(), List.of("mortar"), 1f);
        if (!require(helper, clamped != null && near(clamped.offset, new Vec3(1.0, 1.5, -2.0)),
                "aim past the edge should clamp to x=1, got " + (clamped == null ? null : clamped.offset))) {
            return;
        }
        float facing = Mth.wrapDegrees(player.getYRot() - carrier.getYRot());
        if (!require(helper, Math.abs(Mth.degreesDifference(clamped.yaw, facing)) < 1e-3, "free yaw should face the player")) {
            return;
        }
        player.discard();
        player = aiming(helper, carrier, new Vec3(4.5, 1.5, -2));
        if (!require(helper, VehicleMounts.aimedPoint(carrier, player, MORTAR.toString(), List.of("mortar"), 1f) == null,
                "aiming 3.5 blocks off the bed should place nothing")) {
            return;
        }
        player.discard();
        carrier.mountZones = List.of(fixedYaw());
        player = aiming(helper, carrier, new Vec3(0, 1.5, -2));
        MountPointInfo fixed = VehicleMounts.aimedPoint(carrier, player, MORTAR.toString(), List.of("mortar"), 1f);
        discard(carrier);
        player.discard();
        if (!require(helper, fixed != null && fixed.yaw == 90f, "a zone with yaw should fix the facing")) {
            return;
        }
        helper.succeed();
    }

    private static MountZoneInfo fixedYaw() {
        MountZoneInfo zone = bed();
        zone.yaw = 90f;
        return zone;
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void placingFromAnItemFillsSlotsThenRefuses(GameTestHelper helper) {
        AbstractVehicle carrier = carrier(helper, bed());
        if (carrier == null) {
            return;
        }
        FakePlayer first = aiming(helper, carrier, new Vec3(-0.5, 1.5, -2));
        ItemStack firstStack = item(MORTAR);
        if (!require(helper, VehicleMounts.place(carrier, first, firstStack) && firstStack.isEmpty(), "first placement")) {
            return;
        }
        FakePlayer second = aiming(helper, carrier, new Vec3(0.5, 1.5, -2));
        if (!require(helper, VehicleMounts.place(carrier, second, item(MORTAR)), "second placement")) {
            return;
        }
        AbstractVehicle a = VehicleMounts.occupantOf(carrier, "bed#0");
        AbstractVehicle b = VehicleMounts.occupantOf(carrier, "bed#1");
        if (!require(helper, a != null && b != null && a != b, "both slots should hold a vehicle")) {
            return;
        }
        if (!require(helper, VehicleHarness.isMounted(a) && VehicleHarness.isMounted(b), "both should be mounted")) {
            return;
        }
        Vec3 expected = VehicleMounts.worldPositionOf(carrier, VehicleHarness.mountPointOf(b));
        if (!require(helper, b.position().distanceTo(expected) < 1e-4, "second mount should sit at its offset")) {
            return;
        }
        FakePlayer third = aiming(helper, carrier, new Vec3(0, 1.5, -1.2));
        ItemStack thirdStack = item(MORTAR);
        boolean consumed = VehicleMounts.place(carrier, third, thirdStack);
        boolean full = VehicleMounts.aimedPoint(carrier, third, MORTAR.toString(), List.of("mortar"), 1f) == null;
        boolean kept = !thirdStack.isEmpty() && carrier.harnessedVehicles().size() == 2;
        discard(carrier, a, b);
        first.discard();
        second.discard();
        third.discard();
        if (!require(helper, consumed && full && kept, "a full zone must refuse and keep the item")) {
            return;
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void twoMountsKeepTheirClearance(GameTestHelper helper) {
        MountZoneInfo zone = bed();
        zone.slots = 4;
        AbstractVehicle carrier = carrier(helper, zone);
        if (carrier == null) {
            return;
        }
        FakePlayer player = aiming(helper, carrier, new Vec3(-0.5, 1.5, -2));
        if (!require(helper, VehicleMounts.place(carrier, player, item(MORTAR)), "first placement")) {
            return;
        }
        AbstractVehicle mounted = VehicleMounts.occupantOf(carrier, "bed#0");
        player.discard();
        player = aiming(helper, carrier, new Vec3(0.0, 1.5, -2));
        boolean tooClose = VehicleMounts.aimedPoint(carrier, player, MORTAR.toString(), List.of("mortar"), 1f) == null;
        player.discard();
        player = aiming(helper, carrier, new Vec3(0.6, 1.5, -2));
        MountPointInfo apart = VehicleMounts.aimedPoint(carrier, player, MORTAR.toString(), List.of("mortar"), 1f);
        discard(carrier, mounted);
        player.discard();
        if (!require(helper, tooClose, "0.5 blocks from a mounted origin is inside clearance 1.0")) {
            return;
        }
        if (!require(helper, apart != null && "bed#1".equals(apart.id), "1.1 blocks apart should take the next slot")) {
            return;
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aZoneWhitelistFiltersByTagAndMass(GameTestHelper helper) {
        MountZoneInfo zone = bed();
        zone.accepts = List.of("#tripod");
        zone.maxMass = 100;
        AbstractVehicle carrier = carrier(helper, zone);
        if (carrier == null) {
            return;
        }
        FakePlayer player = aiming(helper, carrier, new Vec3(0, 1.5, -2));
        boolean mortarRefused = VehicleMounts.aimedPoint(carrier, player, MORTAR.toString(), List.of("mortar"), 1f) == null;
        boolean heavyRefused = VehicleMounts.aimedPoint(carrier, player, TRIPOD.toString(), List.of("tripod"), 500f) == null;
        boolean tripodTaken = VehicleMounts.aimedPoint(carrier, player, TRIPOD.toString(), List.of("tripod"), 50f) != null;
        boolean spg9Tagged = CommonAssetsManager.vehicleDataManager().getVehicleData(TRIPOD)
                .map(data -> data.getMountable().tags.contains("tripod")).orElse(false);
        discard(carrier);
        player.discard();
        if (!require(helper, mortarRefused, "a #tripod zone took a mortar")
                || !require(helper, heavyRefused, "max_mass 100 took 500")
                || !require(helper, tripodTaken, "a tripod should be accepted")
                || !require(helper, spg9Tagged, "spg9 must carry the tripod tag")) {
            return;
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 200)
    public static void aZoneMountKeepsItsPoseThroughASave(GameTestHelper helper) {
        AbstractVehicle carrier = carrier(helper, bed());
        if (carrier == null) {
            return;
        }
        FakePlayer player = aiming(helper, carrier, new Vec3(0.33, 1.5, -2.07));
        if (!require(helper, VehicleMounts.place(carrier, player, item(MORTAR)), "placement")) {
            return;
        }
        AbstractVehicle mounted = VehicleMounts.occupantOf(carrier, "bed#0");
        MountPointInfo before = VehicleHarness.mountPointOf(mounted);
        CompoundTag saved = new CompoundTag();
        mounted.addAdditionalSaveData(saved);
        VehicleHarness.detach(mounted, false);
        mounted.discard();
        AbstractVehicle reloaded = spawn(helper, MORTAR, 6);
        if (reloaded == null) {
            return;
        }
        VehicleMounts.load(reloaded, saved);
        helper.runAfterDelay(30, () -> {
            MountPointInfo after = VehicleHarness.mountPointOf(reloaded);
            boolean same = after != null && after.id.equals("bed#0") && near(after.offset, before.offset)
                    && Math.abs(Mth.degreesDifference(after.yaw, before.yaw)) < 1e-3;
            boolean linked = VehicleHarness.carrierOf(reloaded) == carrier;
            discard(carrier, reloaded);
            player.discard();
            if (!require(helper, linked && same, "reloaded zone mount lost its slot or pose: " + (after == null ? null : after.id + after.offset))) {
                return;
            }
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 300)
    public static void aCarrierUnloadingFirstLeavesAZoneMountWaiting(GameTestHelper helper) {
        MountZoneInfo zone = bed();
        AbstractVehicle carrier = carrier(helper, zone);
        if (carrier == null) {
            return;
        }
        FakePlayer player = aiming(helper, carrier, new Vec3(0.33, 1.5, -2.07));
        if (!require(helper, VehicleMounts.place(carrier, player, item(MORTAR)), "placement")) {
            return;
        }
        AbstractVehicle mounted = VehicleMounts.occupantOf(carrier, "bed#0");
        MountPointInfo before = VehicleHarness.mountPointOf(mounted);
        CompoundTag carrierSave = new CompoundTag();
        carrier.save(carrierSave);
        carrier.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        if (!require(helper, mounted.pendingMount() != null && !VehicleHarness.isHarnessed(mounted),
                "the carrier unloading should leave the mount waiting")) {
            return;
        }
        helper.runAfterDelay(20, () -> {
            Entity back = EntityType.loadEntityRecursive(carrierSave, helper.getLevel(), entity -> entity);
            if (!(back instanceof AbstractVehicle reloaded) || !helper.getLevel().addFreshEntity(reloaded)) {
                helper.fail("the carrier could not be read back");
                return;
            }
            reloaded.mountZones = List.of(zone);
            helper.runAfterDelay(30, () -> {
                MountPointInfo after = VehicleHarness.mountPointOf(mounted);
                boolean relinked = VehicleHarness.carrierOf(mounted) == reloaded && after != null
                        && after.id.equals("bed#0") && near(after.offset, before.offset);
                discard(reloaded, mounted);
                player.discard();
                if (!require(helper, relinked, "the waiting zone mount never relinked to its slot")) {
                    return;
                }
                helper.succeed();
            });
        });
    }

    /** Tracking ends on carrier first (reason null), mount saved after; mount loads before its carrier exists. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 400)
    public static void aMountLoadedBeforeItsCarrierHoldsAndRestoresItsSavedPose(GameTestHelper helper) {
        MountZoneInfo zone = bed();
        AbstractVehicle carrier = carrier(helper, zone);
        if (carrier == null) {
            return;
        }
        FakePlayer player = aiming(helper, carrier, new Vec3(0.33, 1.5, -2.07));
        if (!require(helper, VehicleMounts.place(carrier, player, item(MORTAR)), "placement")) {
            return;
        }
        player.discard();
        AbstractVehicle mounted = VehicleMounts.occupantOf(carrier, "bed#0");
        Vec3 seated = mounted.position();
        carrier.onRemovedFromLevel();
        mounted.onRemovedFromLevel();
        CompoundTag carrierSave = new CompoundTag();
        carrier.save(carrierSave);
        CompoundTag mountedSave = new CompoundTag();
        mounted.save(mountedSave);
        discard(carrier, mounted);
        if (!require(helper, Nbt.contains(mountedSave, "MountCarrier"), "tracking end dropped the mount link from the save")) {
            return;
        }
        Entity first = EntityType.loadEntityRecursive(mountedSave, helper.getLevel(), entity -> entity);
        if (!(first instanceof AbstractVehicle reloadedMount) || !helper.getLevel().addFreshEntity(reloadedMount)) {
            helper.fail("the mount could not be read back");
            return;
        }
        helper.runAfterDelay(25, () -> {
            if (!require(helper, reloadedMount.pendingMount() != null && reloadedMount.position().distanceTo(seated) < 0.05,
                    "a mount waiting for its carrier should hold its pose, at " + reloadedMount.position() + " not " + seated)) {
                discard(reloadedMount);
                return;
            }
            reloadedMount.setPos(seated.x, seated.y - 0.5, seated.z);
            Entity second = EntityType.loadEntityRecursive(carrierSave, helper.getLevel(), entity -> entity);
            if (!(second instanceof AbstractVehicle reloadedCarrier) || !helper.getLevel().addFreshEntity(reloadedCarrier)) {
                discard(reloadedMount);
                helper.fail("the carrier could not be read back");
                return;
            }
            reloadedCarrier.mountZones = List.of(zone);
            helper.runAfterDelay(60, () -> {
                boolean linked = VehicleHarness.carrierOf(reloadedMount) == reloadedCarrier;
                MountPointInfo point = VehicleHarness.mountPointOf(reloadedMount);
                Vec3 at = reloadedMount.position();
                boolean seatedAgain = point != null && "bed#0".equals(point.id)
                        && at.distanceTo(VehicleMounts.worldPositionOf(reloadedCarrier, point)) < 0.1;
                discard(reloadedCarrier, reloadedMount);
                if (!require(helper, linked, "the mount never relinked")
                        || !require(helper, seatedAgain, "relink left the mount at " + at + " off its bed slot")) {
                    return;
                }
                helper.succeed();
            });
        });
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aMountedVehicleLoadsTheCarrier(GameTestHelper helper) {
        AbstractVehicle carrier = carrier(helper, bed());
        if (carrier == null) {
            return;
        }
        carrier.refreshMass();
        float empty = carrier.physicsEngine.mass;
        FakePlayer player = aiming(helper, carrier, new Vec3(0, 1.5, -2));
        if (!require(helper, VehicleMounts.place(carrier, player, item(MORTAR)), "placement")) {
            return;
        }
        AbstractVehicle mounted = VehicleMounts.occupantOf(carrier, "bed#0");
        float expected = empty + mounted.physicsEngine.mass;
        boolean loaded = Math.abs(carrier.physicsEngine.mass - expected) < 1e-3
                && Math.abs(carrier.cargoMass() - mounted.physicsEngine.mass) < 1e-3;
        float seen = carrier.physicsEngine.mass;
        VehicleHarness.detach(mounted, false);
        boolean freed = Math.abs(carrier.physicsEngine.mass - empty) < 1e-3;
        discard(carrier, mounted);
        player.discard();
        if (!require(helper, loaded, "carrier mass " + seen + " should be " + expected)
                || !require(helper, freed, "mass should return to " + empty)) {
            return;
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void aWreckReleasesItsMounts(GameTestHelper helper) {
        AbstractVehicle carrier = carrier(helper, bed());
        if (carrier == null) {
            return;
        }
        FakePlayer player = aiming(helper, carrier, new Vec3(0, 1.5, -2));
        if (!require(helper, VehicleMounts.place(carrier, player, item(MORTAR)), "placement")) {
            return;
        }
        AbstractVehicle mounted = VehicleMounts.occupantOf(carrier, "bed#0");
        carrier.setDestroyed();
        boolean released = !VehicleHarness.isHarnessed(mounted) && carrier.harnessedVehicles().isEmpty();
        boolean remountRefused = !VehicleHarness.mount(mounted, carrier, bed().pointAt(0, new Vec3(0, 1.5, -2), 0));
        discard(carrier, mounted);
        player.discard();
        if (!require(helper, released, "destroying the carrier should release the mount")
                || !require(helper, remountRefused, "a wreck should not take a mount")) {
            return;
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void sneakPickUpReturnsTheItemWithItsState(GameTestHelper helper) {
        AbstractVehicle carrier = carrier(helper, bed());
        if (carrier == null) {
            return;
        }
        FakePlayer player = aiming(helper, carrier, new Vec3(0, 1.5, -2));
        if (!require(helper, VehicleMounts.place(carrier, player, item(MORTAR)), "placement")) {
            return;
        }
        AbstractVehicle mounted = VehicleMounts.occupantOf(carrier, "bed#0");
        mounted.setEnergy(123f);
        if (!require(helper, VehicleMounts.pickUp(player, mounted), "the gesture should be consumed")) {
            return;
        }
        ItemStack back = ItemStack.EMPTY;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof VehicleSpawnItem) {
                back = stack;
            }
        }
        CompoundTag tag = back.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        boolean returned = !back.isEmpty() && Nbt.contains(tag, VehicleSpawnItem.TAG_STATE, net.minecraft.nbt.Tag.TAG_COMPOUND);
        boolean gone = mounted.isRemoved() && carrier.harnessedVehicles().isEmpty();
        boolean replaced = false;
        if (returned) {
            FakePlayer again = aiming(helper, carrier, new Vec3(0, 1.5, -2));
            replaced = VehicleMounts.place(carrier, again, back)
                    && VehicleMounts.occupantOf(carrier, "bed#0") != null
                    && Math.abs(VehicleMounts.occupantOf(carrier, "bed#0").getEnergy() - 123f) < 1e-3;
            AbstractVehicle second = VehicleMounts.occupantOf(carrier, "bed#0");
            if (second != null) {
                second.discard();
            }
            again.discard();
        }
        discard(carrier);
        player.discard();
        if (!require(helper, returned, "pick-up should return the spawn item carrying its state")
                || !require(helper, gone, "the picked-up vehicle should be gone from the bed")
                || !require(helper, replaced, "re-placing the item should mount it with the state kept")) {
            return;
        }
        helper.succeed();
    }

    /** The ghost reads {@link VehicleMounts#target}; the placed vehicle must land exactly there. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void theMountTargetIsThePlacedPose(GameTestHelper helper) {
        AbstractVehicle carrier = carrier(helper, bed());
        if (carrier == null) {
            return;
        }
        FakePlayer player = aiming(helper, carrier, new Vec3(0.33, 1.5, -2.07));
        BaseVehicleData<?> data = VehicleSpawnItem.vehicleData(item(MORTAR));
        VehicleMounts.Target target = VehicleMounts.target(carrier, player, data, MORTAR);
        boolean refused = VehicleMounts.target(carrier, aiming(helper, carrier, new Vec3(4.5, 1.5, -2)), data, MORTAR)
                .refusal() == VehicleMounts.Refusal.NO_POINT;
        if (!require(helper, target.point() != null && refused, "target: point for the aimed bed, NO_POINT off it")) {
            return;
        }
        if (!require(helper, VehicleMounts.place(carrier, player, item(MORTAR)), "placement")) {
            return;
        }
        AbstractVehicle mounted = VehicleMounts.occupantOf(carrier, target.point().id);
        Quaternionf ghost = carrier.rotYXZ(1.0F).mul(Attitude.compose(target.point().yaw, target.point().pitch,
                target.point().roll, new Quaternionf()));
        boolean there = mounted != null && mounted.position().distanceTo(target.position()) < 1e-3
                && Math.abs(Mth.degreesDifference(mounted.getYRot(), target.yaw())) < 1e-3
                && Math.abs(mounted.getXRot() - target.pitch()) < 1e-3
                && ghost.difference(mounted.rotYXZ(1.0F), new Quaternionf()).angle() < 1e-3;
        Vec3 first = target.position();
        carrier.setPos(carrier.position().add(3, 0, 1));
        boolean follows = VehicleMounts.worldPositionOf(carrier, target.point(), 1.0F).distanceTo(first) > 3;
        discard(carrier);
        if (mounted != null) {
            mounted.discard();
        }
        player.discard();
        if (!require(helper, there, "the mounted vehicle is not at the target pose")
                || !require(helper, follows, "the target must follow the carrier")) {
            return;
        }
        helper.succeed();
    }

    /** {@link VehicleSpawnItem#aim} is what {@code use} places at; entity in the way and empty sky refuse. */
    @GameTest(templateNamespace = CombinedAssault.MOD_ID, template = TEMPLATE, timeoutTicks = 100)
    public static void theGroundAimIsThePlacedPose(GameTestHelper helper) {
        BlockPos floor = helper.absolutePos(new BlockPos(1, 0, 1));
        helper.getLevel().setBlock(floor, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ground_tester"));
        player.moveTo(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 37f, 90f);
        ItemStack stack = item(MORTAR);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        BaseVehicleData<?> data = VehicleSpawnItem.vehicleData(stack);
        VehicleSpawnItem.Aim aim = VehicleSpawnItem.aim(helper.getLevel(), player, data);
        if (!require(helper, aim.fate() == VehicleSpawnItem.Fate.PLACE
                && aim.position().y == Math.floor(aim.position().y), "looking down at the floor: PLACE on a block top, got " + aim)) {
            return;
        }
        Entity blocker = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(1, 1, 1));
        boolean blocked = VehicleSpawnItem.aim(helper.getLevel(), player, data).fate() == VehicleSpawnItem.Fate.BLOCKED;
        blocker.discard();
        player.moveTo(floor.getX() + 0.5, floor.getY() + 41, floor.getZ() + 0.5, 37f, 90f);
        boolean empty = VehicleSpawnItem.aim(helper.getLevel(), player, data).fate() == VehicleSpawnItem.Fate.NO_TARGET;
        player.moveTo(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5, 37f, 90f);
        var used = stack.getItem().use(helper.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
        AbstractVehicle placed = helper.getLevel().getEntitiesOfClass(AbstractVehicle.class,
                new net.minecraft.world.phys.AABB(aim.position().subtract(1, 1, 1), aim.position().add(1, 3, 1))).stream()
                .findFirst().orElse(null);
        boolean there = placed != null && placed.position().distanceTo(aim.position()) < 1e-6
                && Math.abs(placed.getYRot() - player.getYRot()) < 1e-6 && placed.getXRot() == 0;
        if (placed != null) {
            placed.discard();
        }
        player.discard();
        if (!require(helper, blocked, "an entity between the eye and the floor should read BLOCKED")
                || !require(helper, empty, "no block within reach should read NO_TARGET")
                || !require(helper, used.getResult().consumesAction() && there, "use() should place at the aimed pose, yaw of the player")) {
            return;
        }
        helper.succeed();
    }

    private static boolean require(GameTestHelper helper, boolean condition, String message) {
        if (!condition) {
            helper.fail(message);
        }
        return condition;
    }

    private static boolean near(Vec3 a, Vec3 b) {
        return a.distanceTo(b) < 1e-4;
    }

    private static ItemStack item(ResourceLocation id) {
        return ((VehicleSpawnItem) VehicleContent.VEHICLE_SPAWN_ITEM.get()).createInstance(id);
    }

    @Nullable
    private static AbstractVehicle carrier(GameTestHelper helper, MountZoneInfo zone) {
        AbstractVehicle carrier = spawn(helper, CARRIER, 2);
        if (carrier != null) {
            carrier.mountZones = List.of(zone);
            carrier.updateOBBs();
        }
        return carrier;
    }

    /** Angles from the real eye position, looking down at the carrier-frame offset from 4 blocks east. */
    private static FakePlayer aiming(GameTestHelper helper, AbstractVehicle carrier, Vec3 offset) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "zone_tester"));
        MountPointInfo target = new MountPointInfo();
        target.offset = offset;
        Vec3 world = VehicleMounts.worldPositionOf(carrier, target);
        Vec3 stand = world.add(4, 0, 0);
        player.moveTo(stand.x, stand.y, stand.z, 0f, 0f);
        Vec3 toTarget = world.subtract(player.getEyePosition()).normalize();
        player.setYRot((float) -Math.toDegrees(Math.atan2(toTarget.x, toTarget.z)));
        player.setXRot((float) -Math.toDegrees(Math.asin(toTarget.y)));
        return player;
    }

    private static void discard(AbstractVehicle... vehicles) {
        for (AbstractVehicle vehicle : vehicles) {
            vehicle.discard();
        }
    }

    @Nullable
    private static AbstractVehicle spawn(GameTestHelper helper, ResourceLocation id, int height) {
        Optional<BaseVehicleData> data = CommonAssetsManager.vehicleDataManager().getVehicleData(id);
        if (data.isEmpty()) {
            helper.fail("the test vehicle " + id + " is not in the roster");
            return null;
        }
        // Bed slots reach 2.1 back: any nearer the arena's edge and a mount can sit in a chunk nothing ticks.
        BlockPos at = helper.absolutePos(new BlockPos(1, height, 3));
        AbstractVehicle vehicle = data.get().construct(helper.getLevel(),
                new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        vehicle.setDisplayId(id);
        if (!helper.getLevel().addFreshEntity(vehicle)) {
            helper.fail("the test vehicle " + id + " could not be added to the world");
            return null;
        }
        return vehicle;
    }

}

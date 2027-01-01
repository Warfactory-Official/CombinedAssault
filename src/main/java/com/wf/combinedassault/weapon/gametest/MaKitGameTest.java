package com.wf.combinedassault.weapon.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.hit.ModelData;
import com.wf.combinedassault.ballistics.hit.ModelMounts;
import com.wf.combinedassault.ballistics.hit.NodeRole;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.entity.AbstractVehicle;
import com.wf.combinedassault.vehicle.hands.RiderHand;
import com.wf.combinedassault.weapon.kit.Hardpoints;
import com.wf.combinedassault.weapon.kit.HardwareKit;
import com.wf.combinedassault.weapon.kit.HardwareKits;
import com.wf.combinedassault.weapon.part.WeaponUnit;
import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.carry.api.Shoulder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import com.wf.wflib.platform.ids.Ids;

/** MineAssault gun kits ({@code tools/internal/stage_ma_kits.py}); generated only with MA loaded ({@code -PmaJar}). */
@GameTestHolder(CombinedAssault.MOD_ID)
public class MaKitGameTest {

    private static final String TEMPLATE = CombinedAssault.MOD_ID + ":empty";
    private static final String MA_ITEMS = "ma_";

    /** vehicle, hardpoint part, kits. */
    private static final String[][] CASES = {
            {"w3", "door_gun", "ma_pkm", "ma_m240b", "ma_m249"},
            {"mh60l", "door_gun_r", "ma_m240b", "ma_m249"},
            {"mh60l", "door_gun_l", "ma_m240b", "ma_m249"},
            {"uh1d", "door_gun_r", "ma_m240b", "ma_m249"},
            {"uh1d", "door_gun_l", "ma_m240b", "ma_m249"},
            {"humvee", "roof_mount", "ma_pkm", "ma_m240b", "ma_m249"},
            {"at_tripod_sit", "gun", "ma_lahti_l39", "ma_ntw20", "ma_trex", "ma_alligator"},
            {"at_tripod_prone", "gun", "ma_lahti_l39", "ma_ntw20", "ma_trex", "ma_alligator"},
            {"at_tripod_stand", "gun", "ma_lahti_l39", "ma_ntw20", "ma_trex", "ma_alligator"},
            {"walker_biped", "arm", "ma_lahti_l39", "ma_ntw20", "ma_trex", "ma_alligator"}};

    /** vehicle, hardpoint part, MA crew kits replacing the native CA kit of the same model. */
    private static final String[][] REPLACED = {
            {"humvee", "roof_mount", "ma_m2", "ma_kord", "ma_mk19"},
            {"spg9", "gun", "ma_spg9", "ma_m2"},
            {"mh60l", "door_gun_r", "ma_m134"}};

    @GameTestGenerator
    public static List<TestFunction> maKits() {
        List<TestFunction> tests = new ArrayList<>();
        if (!ModList.get().isLoaded("mineassault")) {
            return tests;
        }
        for (String[] c : CASES) {
            for (int k = 2; k < c.length; k++) {
                String kit = c[k];
                String name = String.format(Locale.ROOT, "makit_%s_%s_%s", c[0], c[1], kit);
                tests.add(new TestFunction("makits", name, TEMPLATE, 100, 0, true,
                        helper -> fitted(helper, c[0], c[1], kit)));
            }
        }
        for (String[] c : REPLACED) {
            for (int k = 2; k < c.length; k++) {
                String kit = c[k];
                tests.add(new TestFunction("makits", String.format(Locale.ROOT, "makit_crew_%s_%s_%s", c[0], c[1], kit),
                        TEMPLATE, 100, 0, true, helper -> replaced(helper, c[0], c[1], kit)));
            }
        }
        tests.add(new TestFunction("makits", "makit_carry_only_lahti", TEMPLATE, 100, 0, true, MaKitGameTest::carried));
        return tests;
    }

    /** Native kit id resolves to the crew kit; offered, fits, native weapon; carried as a carry-only MA item. */
    private static void replaced(GameTestHelper helper, String id, String part, String kitName) {
        ResourceLocation rl = CombinedAssault.modLocation(id);
        BaseVehicleData<?> data = CommonAssetsManager.vehicleDataManager().getVehicleData(rl).orElseThrow();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle vehicle = data.construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        vehicle.setDisplayId(rl);
        helper.assertTrue(helper.getLevel().addFreshEntity(vehicle), id + " not added");
        try {
            WeaponUnit unit = (WeaponUnit) vehicle.getPartUnit(part).orElseThrow();
            ResourceLocation kitId = CombinedAssault.modLocation(kitName);
            int index = unit.hardpoint().indexOf(kitId);
            helper.assertTrue(index >= 0, part + " offers no " + kitId);
            HardwareKit kit = unit.hardpoint().kits().get(index);
            helper.assertTrue(kit.replaces() != null && kitId.equals(HardwareKits.resolve(kit.replaces())),
                    kitId + " replaces " + kit.replaces());
            unit.fitKit(-1);
            unit.fitKit(index);
            ResourceLocation weapon = Ids.parse(kit.weapons().get(0).getAsString());
            helper.assertTrue(kitId.equals(unit.kit()) && weapon.equals(unit.currentWeaponId()),
                    "fitted " + unit.kit() + ", gun " + unit.currentWeaponId());
            ItemStack item = kit.stack();
            helper.assertTrue("ma_crew".equals(BuiltInRegistries.ITEM.getKey(item.getItem()).getNamespace())
                    && item.is(Carry.CARRY_ONLY), "carried as " + item);
        } finally {
            vehicle.discard();
        }
        helper.succeed();
    }

    /** Survival: Lahti in the inventory -> carried; fitted from the carry; take-off -> carried again; self-shoulder state kept. */
    private static void carried(GameTestHelper helper) {
        ResourceLocation rl = CombinedAssault.modLocation("at_tripod_sit");
        BaseVehicleData<?> data = CommonAssetsManager.vehicleDataManager().getVehicleData(rl).orElseThrow();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle vehicle = data.construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        vehicle.setDisplayId(rl);
        helper.assertTrue(helper.getLevel().addFreshEntity(vehicle), "tripod not added");
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "lahti_carrier"));
        player.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
        Item lahti = BuiltInRegistries.ITEM.get(Ids.parse("ma_ww2:lahti_l39"));
        try {
            player.getInventory().add(new ItemStack(lahti));
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Pre(player));
            helper.assertTrue(Carry.carried(player).is(lahti) && !player.getInventory().contains(new ItemStack(lahti)),
                    "inventory Lahti not carried: " + Carry.carried(player));
            Shoulder.arm(player);
            player.getData(Shoulder.HELD).set(DataComponents.CUSTOM_NAME, Component.literal("worn"));
            Shoulder.stash(player);
            helper.assertTrue(Carry.carried(player).has(DataComponents.CUSTOM_NAME), "shouldered state lost on stash");
            WeaponUnit unit = (WeaponUnit) vehicle.getPartUnit("gun").orElseThrow();
            int index = unit.hardpoint().indexOf(CombinedAssault.modLocation("ma_lahti_l39"));
            Component refused = Hardpoints.fitRefusal(player, unit, index);
            helper.assertTrue(refused == null, "fit refused: " + (refused == null ? "" : refused.getString()));
            Hardpoints.fit(player, unit, index);
            helper.assertTrue(Carry.carried(player).isEmpty() && unit.kitStack().has(DataComponents.CUSTOM_NAME),
                    "fit did not take the carried Lahti");
            Hardpoints.takeOff(player, unit);
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Pre(player));
            helper.assertTrue(Carry.carried(player).is(lahti), "taken off, not carried: " + Carry.carried(player));
        } finally {
            vehicle.discard();
            player.setData(Carry.CARRIED, ItemStack.EMPTY);
        }
        helper.succeed();
    }

    /** Offered, fits, its weapon, carried as the MA item; belt kit: belt feed + mouth; both reload hand goals, reload clip. */
    private static void fitted(GameTestHelper helper, String id, String part, String kitName) {
        ResourceLocation rl = CombinedAssault.modLocation(id);
        BaseVehicleData<?> data = CommonAssetsManager.vehicleDataManager().getVehicleData(rl).orElseThrow();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        AbstractVehicle vehicle = data.construct(helper.getLevel(), new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5), 0, 0);
        vehicle.setDisplayId(rl);
        helper.assertTrue(helper.getLevel().addFreshEntity(vehicle), id + " not added");
        WeaponUnit unit = (WeaponUnit) vehicle.getPartUnit(part).orElseThrow();
        ResourceLocation kitId = CombinedAssault.modLocation(kitName);
        int index = unit.hardpoint().indexOf(kitId);
        helper.assertTrue(index >= 0, part + " offers no " + kitId);
        HardwareKit kit = unit.hardpoint().kits().get(index);
        unit.fitKit(-1);
        unit.fitKit(index);
        ResourceLocation gun = unit.mountedWeapon() == null ? null : unit.mountedWeapon().getData().getWeaponId();
        String item = BuiltInRegistries.ITEM.getKey(kit.stack().getItem()).getNamespace();
        vehicle.discard();
        helper.assertTrue(kitId.equals(unit.kit()) && kitId.equals(gun), "fitted " + unit.kit() + ", gun " + gun);
        ModelData model = CommonAssetsManager.modelData(vehicle.getVehicleId()).orElseThrow();
        String scope = kitId.toString();
        helper.assertTrue(item.startsWith(MA_ITEMS), "carried as " + item);
        if (kit.fits().contains("at_tripod")) {
            helper.assertTrue(kit.belt() == null && kit.stack().is(Carry.CARRY_ONLY), "crew AT: belt / not carry-only");
            if (!unit.isSeat()) {
                helper.succeed();
                return;
            }
            hands(helper, model, scope, part);
            return;
        }
        helper.assertTrue(kit.belt() != null, "no belt");
        int feed = 0, mouth = 0;
        for (ModelMounts.Mount mount : model.mounts().mounts()) {
            if (mount.role() == NodeRole.BELT && scope.equals(mount.kit()) && mount.target().equals(part)) {
                feed += mount.index() == 0 ? 1 : 0;
                mouth += mount.index() == 1 ? 1 : 0;
            }
        }
        helper.assertTrue(feed == 1 && mouth == 1, "belt feed " + feed + ", mouth " + mouth);
        hands(helper, model, scope, part);
    }

    private static void hands(GameTestHelper helper, ModelData model, String scope, String part) {
        int right = 0, left = 0;
        for (RiderHand hand : model.hands()) {
            if (scope.equals(hand.kit()) && hand.part().equals(part) && !hand.foot() && "reload".equals(hand.action())) {
                left += hand.left() ? 1 : 0;
                right += hand.left() ? 0 : 1;
            }
        }
        helper.assertTrue(right == 1 && left == 1, "reload hands right " + right + ", left " + left);
        String clip = part + ".reload";
        helper.assertTrue(model.clips() != null && model.clips().clips().stream().anyMatch(c -> c.name().equals(clip)),
                "no clip " + clip);
        helper.succeed();
    }
}

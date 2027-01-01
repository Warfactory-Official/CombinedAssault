package com.wf.combinedassault.vehicle;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.pack.client.ClientAssetsManager;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.combinedassault.props.PropsContent;
import com.wf.combinedassault.weapon.kit.HardwareKits;
import com.wf.combinedassault.weapon.ordnance.Ordnance;
import com.wf.wflib.ammo.api.Ammo;
import com.wf.wflib.ammo.api.AmmoItems;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.missile.api.MissileContent;
import com.wf.wflib.round.api.RoundContent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

public class VehicleTabs {

    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CombinedAssault.MOD_ID);
    private static final List<Supplier<? extends ItemLike>> MISC_ITEMS = new ArrayList<>();
    private static final List<Supplier<ItemStack>> MISC_STACKS = new ArrayList<>();

    /** Figure box when props is on. */
    private static ItemStack icon() {
        return new ItemStack(WFSystems.enabled(CombinedAssault.MOD_ID + ":props")
                ? PropsContent.FIGURE_BOX.get() : VehicleContent.MODDING_TOOL.get());
    }

    public static void addMiscStack(Supplier<ItemStack> stack) {
        MISC_STACKS.add(stack);
    }

    public static void addMisc(Supplier<? extends ItemLike> item) {
        MISC_ITEMS.add(item);
    }

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB_MISC = TABS.register("tab_misc", () ->
            CreativeModeTab
                    .builder()
                    .title(Component.translatable("tab.misc"))
                    .icon(VehicleTabs::icon)
                    .displayItems((displayParams, output) -> {
                        MISC_ITEMS.forEach(itemLike -> output.accept(itemLike.get()));
                        MISC_STACKS.forEach(stack -> output.accept(stack.get()));
                        CommonAssetsManager.ensureLoaded();
                        HardwareKits.all().stream().filter(kit -> kit.item() == null).forEach(kit -> output.accept(kit.stack()));
                        MissileContent.missileItems().stream().map(DeferredHolder::get)
                                .filter(i -> Ordnance.owns(i.preset().id()))
                                .forEach(output::accept);
                        RoundContent.shellItems().stream().map(DeferredHolder::get)
                                .filter(i -> Ordnance.owns(i.preset().id()))
                                .forEach(output::accept);
                        Ammo.calibres().stream().filter(c -> Ordnance.owns(c.id()))
                                .flatMap(c -> Ammo.variantsOf(c.id()).stream())
                                .forEach(v -> output.accept(AmmoItems.stack(v.id(), 1)));
                    })
                    .build());

    /** One tab per pack; icon = its first vehicle. */
    public static void addVehicleTab(String name, Component title, String pack) {
        TABS.register(name, () ->
                CreativeModeTab
                        .builder()
                        .title(title)
                        .icon(() -> CommonAssetsManager.vehicleDataManager().getVehicleData().keySet().stream()
                                .filter(id -> pack.equals(CommonAssetsManager.packOf(id))).findFirst()
                                .map(id -> VehicleSpawnItem.of(id))
                                .orElseGet(VehicleTabs::icon))
                        .displayItems((displayParams, output) ->
                                CommonAssetsManager.vehicleDataManager().getVehicleData().values().stream()
                                        .filter(vehicleData -> pack.equals(CommonAssetsManager.packOf(vehicleData.getVehicleId())))
                                        .sorted(Comparator.comparingInt(vehicleData ->
                                                ClientAssetsManager.INSTANCE
                                                        .getVehicleDisplay(vehicleData.getVehicleId())
                                                        .map(baseDisplay -> baseDisplay.getTabIndex() + (vehicleData.isExperimental() ? 1_000_000 : 0))
                                                        .orElse(0)))
                                        .forEach(vehicleData -> output.accept(VehicleSpawnItem.of(vehicleData.getVehicleId()))))
                        .build());
    }

    public static void register(IEventBus eventBus) {
        CombinedAssault.packs().packs().forEach(pack -> addVehicleTab("tab_" + pack.id().replaceAll("[^a-z0-9_]", "_"),
                Component.literal(pack.description()), pack.id()));
        TABS.register(eventBus);
    }

    public enum Category {
        VEHICLE,
        MISC,
        NONE
    }

}

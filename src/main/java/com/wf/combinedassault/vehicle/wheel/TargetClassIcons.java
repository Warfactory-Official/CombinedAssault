package com.wf.combinedassault.vehicle.wheel;

import com.wf.combinedassault.aircraft.data.FixedWingVehicleData;
import com.wf.combinedassault.aircraft.data.RotaryWingVehicleData;
import com.wf.combinedassault.naval.data.ShipVehicleData;
import com.wf.combinedassault.naval.data.VesselVehicleData;
import com.wf.combinedassault.pack.CommonAssetsManager;
import com.wf.combinedassault.vehicle.VehicleContent;
import com.wf.combinedassault.vehicle.data.BaseVehicleData;
import com.wf.combinedassault.vehicle.data.TrackedVehicleData;
import com.wf.combinedassault.vehicle.data.WheeledVehicleData;
import com.wf.combinedassault.vehicle.item.VehicleSpawnItem;
import com.wf.wflib.missile.api.MissileItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Wheel icon per target class. First rule with a needle occurring in the class id path wins; none => paper.
 * Vehicle kinds show the lowest-id registered non-experimental vehicle of that kind.
 */
public final class TargetClassIcons {

    private record Rule(List<String> needles, Supplier<ItemStack> icon) {
        Rule(String needle, Supplier<ItemStack> icon) {
            this(List.of(needle), icon);
        }
    }

    private static final List<Rule> RULES = List.of(
            new Rule("missile", TargetClassIcons::missile),
            new Rule("player", () -> new ItemStack(VehicleContent.PLAYER_ICON.get())),
            new Rule("passive", () -> new ItemStack(VehicleContent.PASSIVE_ICON.get())),
            new Rule("hostile", () -> new ItemStack(VehicleContent.HOSTILE_ICON.get())),
            new Rule("autonomous", () -> vehicle(data -> data.remote() != null)),
            new Rule(List.of("air", "aerial", "aircraft", "heli", "plane"), () -> vehicle(data -> data instanceof FixedWingVehicleData
                    || data instanceof RotaryWingVehicleData)),
            new Rule("naval", () -> vehicle(data -> data instanceof ShipVehicleData
                    || data instanceof VesselVehicleData)),
            new Rule("ground", () -> vehicle(data -> data instanceof WheeledVehicleData
                    || data instanceof TrackedVehicleData)));

    private TargetClassIcons() {
    }

    public static ItemStack of(ResourceLocation classId) {
        String path = classId.getPath();
        for (Rule rule : RULES) {
            if (rule.needles().stream().anyMatch(path::contains)) {
                return rule.icon().get();
            }
        }
        return new ItemStack(Items.PAPER);
    }

    private static ItemStack missile() {
        return BuiltInRegistries.ITEM.stream()
                .filter(MissileItem.class::isInstance)
                .map(Item::getDefaultInstance)
                .min((a, b) -> BuiltInRegistries.ITEM.getKey(a.getItem()).compareTo(BuiltInRegistries.ITEM.getKey(b.getItem())))
                .orElseGet(() -> new ItemStack(Items.PAPER));
    }

    private static ItemStack vehicle(Predicate<BaseVehicleData<?>> kind) {
        Optional<ItemStack> stack = CommonAssetsManager.vehicleDataManager().getVehicleData().entrySet().stream()
                .filter(entry -> !entry.getValue().isExperimental() && kind.test(entry.getValue()))
                .map(entry -> entry.getKey())
                .min(ResourceLocation::compareTo)
                .map(VehicleSpawnItem::of);
        return stack.orElseGet(() -> new ItemStack(Items.PAPER));
    }
}

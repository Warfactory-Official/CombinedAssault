package com.wf.combinedassault.pack;

import com.google.common.collect.ImmutableMap;
import com.google.gson.JsonObject;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.pack.weapon.VehicleWeaponIndex;
import com.wf.wflib.barrel.api.BarrelTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.wf.wflib.platform.ids.Ids;

public class VehicleWeaponManager implements IVehicleWeaponManager {

    private final Map<ResourceLocation, VehicleWeaponIndex<?, ?>> indexes;

    public VehicleWeaponManager(Map<ResourceLocation, JsonObject> defs, List<String> problems) {
        indexes = parseIndexes(defs, problems);
    }

    public Map<ResourceLocation, VehicleWeaponIndex<?, ?>> getIndexes() {
        return indexes;
    }

    public Optional<VehicleWeaponIndex<?, ?>> getIndex(ResourceLocation id) {
        return Optional.ofNullable(indexes.get(id));
    }

    private static Map<ResourceLocation, VehicleWeaponIndex<?, ?>> parseIndexes(Map<ResourceLocation, JsonObject> map,
                                                                                List<String> problems) {
        var registry = PackTypes.VEHICLE_WEAPONS;
        ImmutableMap.Builder<ResourceLocation, VehicleWeaponIndex<?, ?>> builder = ImmutableMap.builder();
        for (var entry : map.entrySet()) {
            ResourceLocation weaponId = entry.getKey();
            try {
                JsonObject weaponData = entry.getValue();
                String rawType = GsonHelper.getAsString(weaponData, "type");
                if (!rawType.contains(":")) {
                    rawType = CombinedAssault.MOD_ID + ":" + rawType;
                }
                var typeId = Ids.tryParse(rawType);
                var weaponType = typeId == null ? null : registry.get(typeId);
                if (weaponType == null) {
                    problems.add("weapon " + weaponId + ": unknown type " + rawType);
                    continue;
                }
                var index = weaponType.parseAndLoad(weaponId, weaponData);
                if (index == null) {
                    problems.add("weapon " + weaponId + ": type " + typeId + " refused it");
                    continue;
                }
                if (index.data().getWeaponId() == null) {
                    index.data().setWeaponId(weaponId);
                }
                index.data().loaded();
                builder.put(weaponId, index);
            } catch (Exception e) {
                problems.add("weapon " + weaponId + ": " + e);
            }
        }
        ImmutableMap<ResourceLocation, VehicleWeaponIndex<?, ?>> built = builder.build();
        BarrelTypes.reload(CombinedAssault.MOD_ID, built.values().stream()
                .flatMap(index -> index.data().barrelType().stream()).toList());
        return built;
    }

}

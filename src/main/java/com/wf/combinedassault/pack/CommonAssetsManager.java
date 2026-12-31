package com.wf.combinedassault.pack;

import com.google.gson.JsonObject;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.ballistics.addon.EraTypePacks;
import com.wf.combinedassault.ballistics.hit.ModelData;
import com.wf.combinedassault.ballistics.hit.ModelDataManager;
import com.wf.combinedassault.vehicle.api.VehicleCatalogue;
import com.wf.combinedassault.weapon.kit.HardwareKits;
import com.wf.wflib.packs.api.PackHost;
import com.wf.wflib.packs.api.PackHosts;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Pack defs, parsed: weapons + hardware kits -> vehicle models -> vehicles. One per JVM (both sides read the same
 * packs; the handshake keeps a remote client's identical). Built on first read or at common setup; {@code /reload}
 * rescans the packs.
 */
@EventBusSubscriber
public final class CommonAssetsManager {

    private static volatile CommonAssetsManager INSTANCE;
    @Nullable
    private static CompletableFuture<Prepared> ahead;

    private final Map<ResourceLocation, JsonObject> vehicleDefs;
    private final Map<ResourceLocation, JsonObject> weaponDefs;
    private final Map<ResourceLocation, String> vehiclePacks;
    private final Map<ResourceLocation, ModelData> models;
    private final VehicleWeaponManager weapons;
    private final VehicleDataManager vehicles;

    private CommonAssetsManager(Map<ResourceLocation, JsonObject> vehicleDefs, Map<ResourceLocation, JsonObject> weaponDefs,
                                Map<ResourceLocation, String> vehiclePacks,
                                Map<ResourceLocation, ModelData> models, VehicleWeaponManager weapons,
                                VehicleDataManager vehicles) {
        this.vehicleDefs = vehicleDefs;
        this.weaponDefs = weaponDefs;
        this.vehiclePacks = vehiclePacks;
        this.models = models;
        this.weapons = weapons;
        this.vehicles = vehicles;
    }

    /** Defs + models: the item registry only, no other. */
    private record Prepared(Map<ResourceLocation, JsonObject> weaponDefs, Map<ResourceLocation, JsonObject> vehicleDefs,
                            Map<ResourceLocation, String> vehiclePacks, Map<ResourceLocation, ModelData> models,
                            List<String> problems) {
    }

    /** Once every mod's items are registered: absent kit item => kit and its vehicles dropped. */
    static synchronized void prepareAhead() {
        ahead = CompletableFuture.supplyAsync(CommonAssetsManager::prepare);
    }

    private static Prepared prepare() {
        List<String> problems = new ArrayList<>();
        Map<ResourceLocation, JsonObject> weaponDefs = json(CombinedAssault.packs().defs("weapons"));
        Map<ResourceLocation, PackHost.Def> vehicleFiles = CombinedAssault.packs().defs("vehicles");
        Map<ResourceLocation, JsonObject> vehicleDefs = json(vehicleFiles);
        OffSystemDefs.skip(vehicleDefs);
        VehicleCatalogue.DEF_PATCHES.values().forEach(patch -> vehicleDefs.forEach(patch));
        EraTypePacks.load(json(CombinedAssault.packs().defs("era_types")), problems);
        HardwareKits.load(json(CombinedAssault.packs().defs("hardware")), problems);
        vehicleDefs.entrySet().removeIf(e -> {
            try {
                HardwareKits.expand(e.getValue());
                return false;
            } catch (HardwareKits.AbsentKitsException ex) {
                CombinedAssault.LOGGER.info("vehicle {} skipped: {}", e.getKey(), ex.getMessage());
                return true;
            } catch (RuntimeException ex) {
                problems.add("vehicle " + e.getKey() + ": " + ex.getMessage());
                return true;
            }
        });
        Map<ResourceLocation, String> vehiclePacks = new LinkedHashMap<>();
        vehicleFiles.forEach((id, def) -> vehiclePacks.put(id, def.pack().id()));
        return new Prepared(weaponDefs, vehicleDefs, vehiclePacks, ModelDataManager.build(vehicleDefs), problems);
    }

    /** Every problem across all packs => one exception. */
    public static synchronized void load() {
        long start = System.nanoTime();
        Prepared in = ahead != null ? ahead.join() : prepare();
        ahead = null;
        List<String> problems = in.problems();
        VehicleWeaponManager weapons = new VehicleWeaponManager(in.weaponDefs(), problems);
        VehicleRenames.load(in.vehicleDefs(), problems);
        VehicleDataManager vehicles = new VehicleDataManager(in.vehicleDefs(), in.models(), problems);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("CombinedAssault content:\n  " + String.join("\n  ", problems));
        }
        INSTANCE = new CommonAssetsManager(Map.copyOf(in.vehicleDefs()), Map.copyOf(in.weaponDefs()),
                Map.copyOf(in.vehiclePacks()), in.models(), weapons, vehicles);
        CombinedAssault.LOGGER.info("CombinedAssault content: {} vehicles, {} weapons in {} ms", in.vehicleDefs().size(),
                in.weaponDefs().size(), (System.nanoTime() - start) / 1_000_000);
    }

    private static Map<ResourceLocation, JsonObject> json(Map<ResourceLocation, PackHost.Def> defs) {
        Map<ResourceLocation, JsonObject> out = new LinkedHashMap<>();
        defs.forEach((id, def) -> out.put(id, def.json()));
        return out;
    }

    @SubscribeEvent
    public static void onReload(AddReloadListenerEvent event) {
        event.addListener((barrier, resourceManager, preparationProfiler, reloadProfiler, backgroundExecutor, gameExecutor)
                -> barrier.wait(Void.TYPE).thenRunAsync(
                        ServerLifecycleHooks.getCurrentServer() == null ? CommonAssetsManager::ensureLoaded
                                : CommonAssetsManager::reload, gameExecutor));
    }

    /** Rescan + reparse; connected clients told the new pack list. */
    public static void reload() {
        CombinedAssault.packs().rescan();
        load();
        if (ServerLifecycleHooks.getCurrentServer() != null) {
            PackHosts.broadcast();
        }
    }

    /** First reader loads: the client's first resource reload runs before common setup. */
    private static CommonAssetsManager instance() {
        CommonAssetsManager instance = INSTANCE;
        if (instance == null) {
            ensureLoaded();
            instance = INSTANCE;
        }
        return instance;
    }

    public static synchronized void ensureLoaded() {
        if (INSTANCE == null) {
            load();
        }
    }

    public static Optional<ModelData> modelData(ResourceLocation vehicle) {
        return Optional.ofNullable(instance().models.get(vehicle));
    }

    /** Pack id of a vehicle def, null if none. */
    public static String packOf(ResourceLocation vehicle) {
        return instance().vehiclePacks.get(vehicle);
    }

    /** Vehicle defs after def patches and hardpoint expansion, before glTF socket defaults. */
    public static Map<ResourceLocation, JsonObject> vehicleDefs() {
        return instance().vehicleDefs;
    }

    public static Map<ResourceLocation, JsonObject> weaponDefs() {
        return instance().weaponDefs;
    }

    public static IVehicleWeaponManager vehicleWeaponManager() {
        return instance().weapons;
    }

    public static IVehicleDataManager vehicleDataManager() {
        return instance().vehicles;
    }
}

package com.wf.combinedassault.pack;

import com.google.gson.JsonObject;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Former vehicle and paint variant ids ({@code replaces}) -> the id they load as: saved vehicles, spawn items, printers. */
public final class VehicleRenames {

    private static volatile Map<ResourceLocation, ResourceLocation> renamed = Map.of();

    private VehicleRenames() {
    }

    public static void load(Map<ResourceLocation, JsonObject> vehicleDefs, List<String> problems) {
        Map<ResourceLocation, ResourceLocation> out = new HashMap<>();
        vehicleDefs.forEach((id, def) -> {
            try {
                put(out, vehicleDefs, def, id);
                JsonObject variants = GsonHelper.getAsJsonObject(GsonHelper.getAsJsonObject(def, "display", new JsonObject()),
                        "variants", new JsonObject());
                for (String variant : variants.keySet()) {
                    put(out, vehicleDefs, GsonHelper.getAsJsonObject(variants, variant), Ids.of(id.getNamespace(), variant));
                }
            } catch (RuntimeException e) {
                problems.add("vehicle " + id + ": " + e.getMessage());
            }
        });
        renamed = Map.copyOf(out);
    }

    private static void put(Map<ResourceLocation, ResourceLocation> out, Map<ResourceLocation, JsonObject> vehicleDefs,
                            JsonObject def, ResourceLocation id) {
        if (!def.has("replaces")) {
            return;
        }
        ResourceLocation former = Ids.parse(GsonHelper.getAsString(def, "replaces"));
        // A pack that still ships the former id keeps it.
        if (!vehicleDefs.containsKey(former) && out.putIfAbsent(former, id) != null) {
            throw new IllegalArgumentException(former + " replaced twice");
        }
    }

    /** {@code id}, or the id that replaced it. */
    public static ResourceLocation resolve(ResourceLocation id) {
        return renamed.getOrDefault(id, id);
    }
}

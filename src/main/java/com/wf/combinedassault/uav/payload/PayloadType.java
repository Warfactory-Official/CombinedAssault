package com.wf.combinedassault.uav.payload;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

/**
 * Two factories: JSON parse on first build, NBT restore on load; only the first has numbers to read.
 *
 * @param id registry id; also the string written to NBT
 */
public record PayloadType(
        ResourceLocation id,
        FromJson fromJson,
        Empty empty
) {

    @FunctionalInterface
    public interface FromJson {
        Payload create(PayloadType type, JsonObject json);
    }

    @FunctionalInterface
    public interface Empty {
        Payload create(PayloadType type);
    }

}

package com.wf.combinedassault.uav.payload;

import com.google.gson.JsonObject;
import com.wf.combinedassault.CombinedAssault;
import com.wf.wflib.core.api.WFRegistry;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Looked up by name from JSON/NBT only; no NeoForge registry sync. */
public final class PayloadTypes {

    public static final WFRegistry<PayloadType> REGISTRY = WFRegistry.create("combinedassault:fpv_payload_type");

    /** Impact-fuzed warhead; the kamikaze drone's reason for existing. */
    public static final PayloadType WARHEAD = new PayloadType(
            CombinedAssault.modLocation("warhead"),
            WarheadPayload::new,
            type -> new WarheadPayload(type, new JsonObject())
    );

    public static final PayloadType GRENADE_RACK = new PayloadType(
            CombinedAssault.modLocation("grenade_rack"),
            GrenadeRackPayload::new,
            type -> new GrenadeRackPayload(type, new JsonObject())
    );

    public static final PayloadType SPEAKER = new PayloadType(
            CombinedAssault.modLocation("speaker"),
            SpeakerPayload::new,
            type -> new SpeakerPayload(type, new JsonObject())
    );

    private PayloadTypes() {
    }

    public static void registerTypes() {
        for (PayloadType type : new PayloadType[]{WARHEAD, GRENADE_RACK, SPEAKER}) {
            REGISTRY.register(type.id(), type);
        }
    }

    @Nullable
    public static PayloadType get(@Nullable ResourceLocation id) {
        return id == null ? null : REGISTRY.get(id);
    }

}

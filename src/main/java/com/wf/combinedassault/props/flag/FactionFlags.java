package com.wf.combinedassault.props.flag;

import com.wf.combinedassault.CombinedAssault;
import com.wf.wflib.compat.api.WarforgeCompat;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.UUID;

/**
 * Server: faction -> WarForge flag id.
 * TODO: reflection until WarforgeCompat offers the flag id.
 */
public final class FactionFlags {

    private FactionFlags() {
    }

    /** "" => no WarForge, faction gone, or no flag chosen. */
    public static String of(UUID faction) {
        if (!WarforgeCompat.isActive() || Handles.GET_FACTION == null) {
            return "";
        }
        try {
            Object found = Handles.GET_FACTION.invoke(faction);
            String flag = found == null ? null : (String) Handles.GET_FLAG_ID.invoke(found);
            return flag == null ? "" : flag;
        } catch (Throwable e) {
            throw new IllegalStateException("WarForge faction flag of " + faction, e);
        }
    }

    private static final class Handles {
        @Nullable
        static final MethodHandle GET_FACTION;
        @Nullable
        static final MethodHandle GET_FLAG_ID;

        static {
            MethodHandle getFaction = null;
            MethodHandle getFlagId = null;
            try {
                Object storage = Class.forName("com.flansmod.warforge.common.WarForgeMod").getField("FACTIONS").get(null);
                Object registry = storage.getClass().getField("registry").get(storage);
                var lookup = registry.getClass().getMethod("getFaction", UUID.class);
                getFlagId = MethodHandles.publicLookup().unreflect(lookup.getReturnType().getMethod("getFlagId"));
                getFaction = MethodHandles.publicLookup().unreflect(lookup).bindTo(registry);
            } catch (ReflectiveOperationException e) {
                CombinedAssault.LOGGER.error("WarForge without readable faction flags: plain cloth instead", e);
            }
            GET_FACTION = getFaction;
            GET_FLAG_ID = getFlagId;
        }
    }
}

package com.wf.combinedassault.deck;

import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Finds the {@link HarnessCarrier} behind an entity id. */
public final class DeckCarriers {

    private DeckCarriers() {
    }

    /** Null when the id names no entity, or that entity carries nothing. */
    @Nullable
    public static HarnessCarrier byId(Level level, int entityId) {
        return entityId >= 0 && level.getEntity(entityId) instanceof HarnessCarrier carrier ? carrier : null;
    }
}

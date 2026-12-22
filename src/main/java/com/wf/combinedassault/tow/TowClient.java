package com.wf.combinedassault.tow;

import com.wf.combinedassault.tow.client.TowKeys;
import net.neoforged.bus.api.IEventBus;

/** Server-unsafe half of {@link TowSystem}. */
final class TowClient {

    private TowClient() {
    }

    static void start(IEventBus modBus) {
        modBus.register(TowKeys.class);
    }
}

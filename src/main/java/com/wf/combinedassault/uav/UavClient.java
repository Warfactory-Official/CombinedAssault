package com.wf.combinedassault.uav;

import com.wf.combinedassault.uav.payload.client.PayloadClientInput;
import com.wf.combinedassault.uav.payload.client.PayloadKeys;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;

/** Server-unsafe half of {@link UavSystem}. */
final class UavClient {

    private UavClient() {
    }

    static void start(IEventBus modBus) {
        modBus.register(PayloadKeys.class);
        NeoForge.EVENT_BUS.register(PayloadClientInput.class);
    }
}

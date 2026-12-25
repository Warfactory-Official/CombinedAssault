package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.rail.station.LoaderBlockEntity;
import com.wf.combinedassault.rail.station.StationContent;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

public final class StationClient {

    private StationClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            LoaderBlockEntity.clientTick = ItemFall::tick;
            LoaderBlockEntity.clientGone = loader -> {
                if (loader.fx instanceof ItemFall fall) {
                    fall.close();
                }
            };
            SimpleBlockEntityVisualizer.builder(StationContent.LOADER_ENTITY.get()).factory(LoaderVisual::new).skipVanillaRender(loader -> true).apply();
        }));
    }
}

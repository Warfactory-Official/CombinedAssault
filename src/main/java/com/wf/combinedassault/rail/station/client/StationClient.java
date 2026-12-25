package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.station.LoaderBlockEntity;
import com.wf.combinedassault.rail.station.StationContent;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

public final class StationClient {

    private static final ModelCache.Handle<GemRenderGltfModel> MODEL = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_loader.glb"));

    private StationClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            LoaderBlockEntity.clientTick = loader -> ItemFall.tick(loader.loading(), (ClientLevel) loader.getLevel(), loader.middle());
            LoaderBlockEntity.clientGone = loader -> ItemFall.end(loader.loading());
            SimpleBlockEntityVisualizer.builder(StationContent.LOADER_ENTITY.get())
                    .factory((context, loader, partial) -> new LoadingVisual<>(context, loader, partial, MODEL)).skipVanillaRender(loader -> true).apply();
        }));
    }
}

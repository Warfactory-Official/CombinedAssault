package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.station.Loading;
import com.wf.combinedassault.rail.station.StationBlockEntity;
import com.wf.combinedassault.rail.station.StationContent;
import com.wf.combinedassault.rail.station.Unloading;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

public final class StationClient {

    private static final ModelCache.Handle<GemRenderGltfModel> LOADER = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_loader.glb"));
    private static final ModelCache.Handle<GemRenderGltfModel> UNLOADER = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_unloader.glb"));

    private static final ModelCache.Handle<GemRenderGltfModel> FLUID = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_fluid.glb"));
    private static final ModelCache.Handle<GemRenderGltfModel> NOZZLE = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_nozzle.glb"));
    private static final ModelCache.Handle<GemRenderGltfModel> CRANE = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_crane.glb"));

    private StationClient() {
    }

    public static void register(IEventBus modBus) {
        CraneControl.listen();
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            CraneControl.register();
            StationBlockEntity.clientTick = station -> {
                ClientLevel level = (ClientLevel) station.getLevel();
                if (station instanceof Loading.Machine loader) {
                    ItemFall.tick(loader.loading(), level, station.middle());
                } else if (station instanceof Unloading.Machine unloader) {
                    ItemFall.tick(unloader.unloading(), level, station.middle(), station.lift());
                }
            };
            StationBlockEntity.clientGone = station -> {
                if (station instanceof Loading.Machine loader) {
                    ItemFall.end(loader.loading().fx);
                } else if (station instanceof Unloading.Machine unloader) {
                    ItemFall.end(unloader.unloading().fx);
                }
            };
            SimpleBlockEntityVisualizer.builder(StationContent.LOADER_ENTITY.get())
                    .factory((context, loader, partial) -> new LoadingVisual<>(context, loader, partial, LOADER)).skipVanillaRender(loader -> true).apply();
            SimpleBlockEntityVisualizer.builder(StationContent.UNLOADER_ENTITY.get())
                    .factory((context, unloader, partial) -> new UnloadingVisual<>(context, unloader, partial, UNLOADER)).skipVanillaRender(unloader -> true).apply();
            SimpleBlockEntityVisualizer.builder(StationContent.FLUID_ENTITY.get())
                    .factory((context, station, partial) -> new HosingVisual<>(context, station, partial, FLUID, NOZZLE)).skipVanillaRender(station -> true).apply();
            SimpleBlockEntityVisualizer.builder(StationContent.CRANE_ENTITY.get())
                    .factory((context, crane, partial) -> new CraneVisual<>(context, crane, partial, CRANE)).skipVanillaRender(crane -> false).apply();
            BlockEntityRenderers.register(StationContent.CRANE_ENTITY.get(), context -> new HungMissileRenderer<>());
        }));
    }
}

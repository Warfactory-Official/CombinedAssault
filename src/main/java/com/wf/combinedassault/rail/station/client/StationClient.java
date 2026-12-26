package com.wf.combinedassault.rail.station.client;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.rail.station.Loading;
import com.wf.combinedassault.rail.station.Mending;
import com.wf.combinedassault.rail.station.StationBlockEntity;
import com.wf.combinedassault.rail.station.StationContent;
import com.wf.combinedassault.rail.station.StationMachine;
import com.wf.combinedassault.rail.station.Unloading;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.function.Supplier;

public final class StationClient {

    private static final ModelCache.Handle<GemRenderGltfModel> LOADER = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_loader.glb"));
    private static final ModelCache.Handle<GemRenderGltfModel> UNLOADER = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_unloader.glb"));

    private static final ModelCache.Handle<GemRenderGltfModel> FLUID = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_fluid.glb"));
    private static final ModelCache.Handle<GemRenderGltfModel> NOZZLE = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_nozzle.glb"));
    private static final ModelCache.Handle<GemRenderGltfModel> CHARGER = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_charger.glb"));
    private static final ModelCache.Handle<GemRenderGltfModel> CRANE = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_crane.glb"));

    private static final ModelCache.Handle<GemRenderGltfModel> SHOP = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_shop.glb"));
    private static final ModelCache.Handle<GemRenderGltfModel> HOIST = GemRenderModels.handle(CombinedAssault.modLocation("models/station/rail_hoist.glb"));

    private StationClient() {
    }

    public static void register(IEventBus modBus) {
        CraneControl.listen();
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            CraneControl.register();
            StationBlockEntity.clientTick = station -> {
                ClientLevel level = (ClientLevel) station.getLevel();
                StationAudio.tick(station);
                if (station instanceof Mending.Machine shop) {
                    MendingFx.tick(shop, level);
                }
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
            show(StationContent.LOADER_ENTITY.get(), () -> new LoadingLook<>(LOADER));
            show(StationContent.UNLOADER_ENTITY.get(), () -> new UnloadingLook<>(UNLOADER));
            show(StationContent.FLUID_ENTITY.get(), () -> new HosingLook<>(FLUID, NOZZLE));
            show(StationContent.CHARGER_ENTITY.get(), () -> new ChargingLook<>(CHARGER));
            show(StationContent.SHOP_ENTITY.get(), () -> new HoistingLook<>(SHOP, HOIST));
            SimpleBlockEntityVisualizer.builder(StationContent.CRANE_ENTITY.get())
                    .factory((context, crane, partial) -> new StationVisual<>(context, crane, partial, new CraneLook<>(CRANE))).skipVanillaRender(crane -> false).apply();
            BlockEntityRenderers.register(StationContent.CRANE_ENTITY.get(), context -> new HungMissileRenderer<>(() -> new CraneLook<>(CRANE)));
        }));
    }

    private static <T extends BlockEntity & StationMachine> void show(BlockEntityType<T> type, Supplier<StationLook<T>> look) {
        SimpleBlockEntityVisualizer.builder(type)
                .factory((context, machine, partial) -> new StationVisual<>(context, machine, partial, look.get())).skipVanillaRender(machine -> true).apply();
        BlockEntityRenderers.register(type, context -> new StationRenderer<>(look));
    }
}

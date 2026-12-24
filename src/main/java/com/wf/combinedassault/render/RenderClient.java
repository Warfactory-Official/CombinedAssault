package com.wf.combinedassault.render;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.aircraft.AircraftContent;
import com.wf.combinedassault.cargo.CargoContent;
import com.wf.combinedassault.debug.DebugCommands;
import com.wf.combinedassault.debug.PhysicsTelemetry;
import com.wf.combinedassault.pack.client.ClientAssetsManager;
import com.wf.combinedassault.radar.RadarContent;
import com.wf.combinedassault.radar.client.RadarMarkerRenderer;
import com.wf.combinedassault.render.entity.vehicle.RotorDebrisRender;
import com.wf.combinedassault.render.entity.vehicle.VehiclePartRender;
import com.wf.combinedassault.render.entity.vehicle.VehicleRender;
import com.wf.combinedassault.render.fx.HitFx;
import com.wf.combinedassault.render.fx.JetExhaustFx;
import com.wf.combinedassault.render.fx.BurstFx;
import com.wf.combinedassault.render.fx.SplashFx;
import com.wf.combinedassault.render.fx.ScorchFx;
import com.wf.combinedassault.render.fx.TrackFx;
import com.wf.combinedassault.render.fx.WakeFx;
import com.wf.combinedassault.render.gem.GemRenderSetup;
import com.wf.combinedassault.render.gem.VehicleShards;
import com.wf.combinedassault.render.gem.PlacementGhost;
import com.wf.combinedassault.render.handler.RenderLivingHandler;
import com.wf.combinedassault.render.particle.*;
import com.wf.combinedassault.render.shader.ModShaders;
import com.wf.combinedassault.render.shader.OverloadHandler;
import com.wf.combinedassault.render.util.CollisionMeshRenderer;
import com.wf.combinedassault.vehicle.VehicleContent;
import com.wf.combinedassault.vehicle.util.VectorUtil;
import com.wf.wflib.core.api.WFSystems;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Server-unsafe half of {@link RenderSystem}. */
final class RenderClient {

    private RenderClient() {
    }

    static void start(IEventBus modBus) {
        VeilBoolUniforms.install();
        modBus.addListener(FMLClientSetupEvent.class, RenderClient::onClientSetup);
        modBus.addListener(RegisterParticleProvidersEvent.class, RenderClient::registerParticles);
        modBus.addListener(RegisterClientReloadListenersEvent.class, event -> {
            ClientAssetsManager.INSTANCE.registerListeners(event::registerReloadListener);
            GemRenderSetup.registerListeners(event::registerReloadListener);
        });
        modBus.register(ModShaders.class);
        NeoForge.EVENT_BUS.register(RenderLivingHandler.class);
        NeoForge.EVENT_BUS.register(OverloadHandler.class);
        NeoForge.EVENT_BUS.register(CollisionMeshRenderer.class);
        NeoForge.EVENT_BUS.register(PhysicsTelemetry.class);
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, DebugCommands::register);
        NeoForge.EVENT_BUS.register(VehicleRender.class);
        NeoForge.EVENT_BUS.register(VehicleShards.class);
        NeoForge.EVENT_BUS.register(PlacementGhost.class);
        NeoForge.EVENT_BUS.register(VectorUtil.class);
    }

    @SuppressWarnings("removal")
    private static void onClientSetup(FMLClientSetupEvent event) {
        HitFx.register();
        TrackFx.init();
        ScorchFx.init();
        WakeFx.register();
        JetExhaustFx.register();
        // Must precede renderer registration: reload racing ahead of this => built-in loader for the session.
        event.enqueueWork(GemRenderSetup::init);
        event.enqueueWork(() -> VehicleContent.vehicleTypes().forEach(type -> EntityRenderers.register(type, VehicleRender::new)));
        event.enqueueWork(() -> EntityRenderers.register(VehicleContent.VEHICLE_PART.get(), VehiclePartRender::new));
        event.enqueueWork(() -> EntityRenderers.register(AircraftContent.ROTOR_DEBRIS.get(), RotorDebrisRender::new));
        if (WFSystems.enabled(CombinedAssault.MOD_ID + ":radar")) {
            event.enqueueWork(() -> EntityRenderers.register(RadarContent.RADAR_MARKER.get(), RadarMarkerRenderer::new));
        }
        if (WFSystems.enabled(CombinedAssault.MOD_ID + ":cargo")) {
            event.enqueueWork(() -> EntityRenderers.register(CargoContent.PARAGLIDER_CANOPY.get(), NoopRenderer::new));
        }
    }

    private static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpecial(RenderParticles.TRACK.get(), new TrackFx.Provider());
        event.registerSpecial(RenderParticles.FIRE.get(), new BurstFx.Fire());
        event.registerSpecial(RenderParticles.SPLASH.get(), new SplashFx());
        event.registerSpriteSet(RenderParticles.CHANGING_CLOUD.get(), SmokeCloudParticle::provider);
        event.registerSpriteSet(RenderParticles.FIXED_CLOUD.get(), SmokeCloudParticle::provider);
        event.registerSpecial(RenderParticles.BULLET_HOLE.get(), new BulletHoleParticle.Provider());
    }
}

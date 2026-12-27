package com.wf.combinedassault.radar;

import java.util.Set;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import com.wf.combinedassault.radar.gametest.VehicleNetworkGameTest;
import com.wf.combinedassault.vehicle.VehicleNetwork;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.pack.BuiltinPartUnits;
import com.wf.combinedassault.radar.message.ClientRadarAction;
import com.wf.combinedassault.radar.message.ClientRadarScope;
import com.wf.combinedassault.radar.message.ServerBroadcastEntities;
import com.wf.combinedassault.radar.message.ServerRadarScope;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class RadarSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "radar";
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        BuiltinPartUnits.add(RadarPartTypes.RADAR);
        RadarContent.ENTITIES.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, RadarConfig.SPEC, "combinedassault/radar.toml");
        modBus.addListener(ModConfigEvent.Loading.class, RadarConfig::onLoad);
        modBus.addListener(ModConfigEvent.Reloading.class, RadarConfig::onLoad);
        RadarConfig.loadExternal();
        NeoForge.EVENT_BUS.register(RadarBroadcast.class);
        NeoForge.EVENT_BUS.register(RadarAudience.class);
        NeoForge.EVENT_BUS.register(RadarScopeFeed.class);
        ReconBridge.register();
        GameTestSetup.testsNeeding(modBus, Set.of("uav"), VehicleNetworkGameTest.class);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> VehicleNetwork.clear());
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("radar-1");
            registrar.playToServer(ClientRadarAction.TYPE, ClientRadarAction.STREAM_CODEC, ClientRadarAction::handle);
            registrar.playToServer(ClientRadarScope.TYPE, ClientRadarScope.STREAM_CODEC, ClientRadarScope::handle);
            registrar.playToClient(ServerRadarScope.TYPE, ServerRadarScope.STREAM_CODEC, ServerRadarScope::handle);
            registrar.playToClient(ServerBroadcastEntities.TYPE, ServerBroadcastEntities.STREAM_CODEC, ServerBroadcastEntities::handle);
        });
    }
}

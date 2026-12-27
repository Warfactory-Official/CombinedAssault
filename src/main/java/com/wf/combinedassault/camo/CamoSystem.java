package com.wf.combinedassault.camo;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.camo.client.CamoBrush;
import com.wf.combinedassault.camo.client.SprayMist;
import com.wf.combinedassault.camo.client.VehicleCamoRenderer;
import com.wf.combinedassault.camo.message.ClientCamoAction;
import com.wf.combinedassault.camo.message.ServerCamoAction;
import com.wf.combinedassault.camo.message.ServerCamoSync;
import com.wf.combinedassault.camo.gametest.SprayGameTest;
import com.wf.combinedassault.render.gem.GlbItemClient;
import com.wf.combinedassault.vehicle.VehicleTabs;
import com.wf.combinedassault.vehicle.command.RootCommand;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import com.wf.combinedassault.vehicle.work.client.ToolHands;
import com.wf.combinedassault.vehicle.work.client.ToolWorkers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class CamoSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "camo";
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        CamoContent.ITEMS.register(modBus);
        VehicleTabs.addMisc(CamoContent.CAMO_KIT);
        VehicleTabs.addMisc(CamoContent.SPRAY_CAN);
        SprayActions.register();
        GameTestSetup.tests(modBus, SprayGameTest.class);
        container.registerConfig(ModConfig.Type.COMMON, CamoConfig.SPEC, "combinedassault/camo.toml");
        modBus.addListener(ModConfigEvent.Loading.class, CamoConfig::onLoad);
        modBus.addListener(ModConfigEvent.Reloading.class, CamoConfig::onLoad);
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("camo-1");
            registrar.playToServer(ClientCamoAction.TYPE, ClientCamoAction.STREAM_CODEC, ClientCamoAction::handle);
            registrar.playToClient(ServerCamoAction.TYPE, ServerCamoAction.STREAM_CODEC, ServerCamoAction::handle);
            registrar.playToClient(ServerCamoSync.TYPE, ServerCamoSync.STREAM_CODEC, ServerCamoSync::handle);
        });
        RootCommand.SUBCOMMANDS.register(CombinedAssault.modLocation("camo"), 0, CamoCommand::get);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        NeoForge.EVENT_BUS.register(CamoBrush.class);
        NeoForge.EVENT_BUS.register(VehicleCamoRenderer.class);
        // tools/spray_can.py: OPEN, OPEN + SWEEP
        ToolHands.register("spray_can", "spray", 1.1f, 2.7f, false, stack -> stack.is(CamoContent.SPRAY_CAN.get()),
                player -> ToolWorkers.working(player, SprayActions.SPRAY), "can", "spray_can");
        ToolWorkers.effect(SprayActions.SPRAY, SprayMist::tick);
        modBus.addListener(RegisterClientExtensionsEvent.class, event ->
                event.registerItem(GlbItemClient.of("spray_can", false, 0, 4.4f), CamoContent.SPRAY_CAN.get()));
    }
}

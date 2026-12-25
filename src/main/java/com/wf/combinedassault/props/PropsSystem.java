package com.wf.combinedassault.props;

import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.props.client.FigureBoxBlockRenderer;
import com.wf.combinedassault.props.flag.FlagEvents;
import com.wf.combinedassault.props.flag.client.FlagHand;
import com.wf.combinedassault.props.flag.client.FlagImages;
import com.wf.combinedassault.props.flag.client.HeldFlag;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import com.wf.combinedassault.props.flag.gametest.FlagGameTest;
import com.wf.combinedassault.props.flag.message.ClientFlagAsk;
import com.wf.combinedassault.props.flag.message.ClientFlagChoose;
import com.wf.combinedassault.props.flag.message.ClientFlagPlace;
import com.wf.combinedassault.props.flag.message.ServerFlagPicker;
import com.wf.combinedassault.props.flag.message.ServerFlagSync;
import com.wf.combinedassault.props.message.ClientDecorationAction;
import com.wf.combinedassault.props.message.ClientFigureBoxUpdate;
import com.wf.combinedassault.props.message.ClientMachineMaxAction;
import com.wf.combinedassault.props.message.ServerDecorationAction;
import com.wf.combinedassault.vehicle.VehicleTabs;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class PropsSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "props";
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        PropsContent.BLOCKS.register(modBus);
        PropsContent.ITEMS.register(modBus);
        PropsContent.BLOCK_ENTITIES.register(modBus);
        PropsContent.DATA_COMPONENTS.register(modBus);
        NeoForge.EVENT_BUS.register(FlagEvents.class);
        GameTestSetup.tests(modBus, FlagGameTest.class);
        VehicleTabs.addMisc(PropsContent.FIGURE_BOX);
        VehicleTabs.addMisc(PropsContent.MACHINE_MAX_BLOCK_ITEM);
        VehicleTabs.addMisc(PropsContent.DECORATION_ITEM);
        VehicleTabs.addMisc(PropsContent.CLOTH_FLAG);
        VehicleTabs.addMisc(PropsContent.PAINTED_FLAG);
        container.registerConfig(ModConfig.Type.COMMON, PropsConfig.SPEC, "combinedassault/props.toml");
        modBus.addListener(ModConfigEvent.Loading.class, PropsConfig::onLoad);
        modBus.addListener(ModConfigEvent.Reloading.class, PropsConfig::onLoad);
        PropsConfig.loadBlacklist();
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("props-1");
            registrar.playToServer(ClientMachineMaxAction.TYPE, ClientMachineMaxAction.STREAM_CODEC, ClientMachineMaxAction::handle);
            registrar.playToServer(ClientFigureBoxUpdate.TYPE, ClientFigureBoxUpdate.STREAM_CODEC, ClientFigureBoxUpdate::handle);
            registrar.playToServer(ClientDecorationAction.TYPE, ClientDecorationAction.STREAM_CODEC, ClientDecorationAction::handle);
            registrar.playToClient(ServerDecorationAction.TYPE, ServerDecorationAction.STREAM_CODEC, ServerDecorationAction::handle);
            registrar.playToServer(ClientFlagAsk.TYPE, ClientFlagAsk.STREAM_CODEC, ClientFlagAsk::handle);
            registrar.playToServer(ClientFlagChoose.TYPE, ClientFlagChoose.STREAM_CODEC, ClientFlagChoose::handle);
            registrar.playToServer(ClientFlagPlace.TYPE, ClientFlagPlace.STREAM_CODEC, ClientFlagPlace::handle);
            registrar.playToClient(ServerFlagPicker.TYPE, ServerFlagPicker.STREAM_CODEC, ServerFlagPicker::handle);
            registrar.playToClient(ServerFlagSync.TYPE, ServerFlagSync.STREAM_CODEC, ServerFlagSync::handle);
        });
    }

    @Override
    public void registerClient(IEventBus modBus) {
        NeoForge.EVENT_BUS.register(FlagHand.class);
        NeoForge.EVENT_BUS.register(HeldFlag.class);
        modBus.addListener(RegisterClientExtensionsEvent.class, event ->
                event.registerItem(HeldFlag.extensions(), PropsContent.CLOTH_FLAG.get()));
        modBus.addListener(RegisterClientReloadListenersEvent.class, event -> event.registerReloadListener(new FlagImages()));
        modBus.addListener(FMLClientSetupEvent.class, event -> {
            ItemBlockRenderTypes.setRenderLayer(PropsContent.FIGURE_BOX_BLOCK.get(), RenderType.cutout());
            BlockEntityRenderers.register(PropsContent.FIGURE_BOX_BLOCK_ENTITY.get(), FigureBoxBlockRenderer::new);
        });
    }
}

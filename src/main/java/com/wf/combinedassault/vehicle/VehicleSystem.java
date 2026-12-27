package com.wf.combinedassault.vehicle;

import com.wf.combinedassault.vehicle.client.ActionWheelScreen;
import com.wf.combinedassault.vehicle.wheel.ServerOpenActionWheel;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.vehicle.audio.VehicleSoundEvents;
import com.wf.combinedassault.vehicle.command.RootCommand;
import com.wf.combinedassault.vehicle.command.SpawnCommand;
import com.wf.combinedassault.vehicle.command.SummonCommand;
import com.wf.combinedassault.vehicle.compat.CreateCompat;
import com.wf.combinedassault.vehicle.compat.sable.SableCompat;
import com.wf.combinedassault.vehicle.crew.CrewCommand;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import com.wf.combinedassault.vehicle.gametest.VehicleCatalogueGameTest;
import com.wf.combinedassault.vehicle.gametest.VehicleRenameGameTest;
import com.wf.combinedassault.vehicle.gametest.WreckGameTest;
import com.wf.combinedassault.vehicle.interact.InteractionActions;
import com.wf.combinedassault.vehicle.light.IrSightMessage;
import com.wf.combinedassault.vehicle.light.LightToggleMessage;
import com.wf.combinedassault.vehicle.light.gametest.VehicleLightGameTest;
import com.wf.combinedassault.vehicle.lock.VehicleLockMessage;
import com.wf.combinedassault.vehicle.message.*;
import com.wf.combinedassault.vehicle.part.AccessActions;
import com.wf.combinedassault.vehicle.part.gametest.AccessGameTest;
import com.wf.combinedassault.vehicle.part.gametest.PickupGameTest;
import com.wf.combinedassault.vehicle.pose.SeatPoses;
import com.wf.combinedassault.vehicle.pose.gametest.SeatPoseGameTest;
import com.wf.combinedassault.vehicle.sightline.CamAudit;
import com.wf.combinedassault.vehicle.work.ServerToolWork;
import com.wf.combinedassault.vehicle.work.ToolWork;
import com.wf.combinedassault.vehicle.work.client.ToolHands;
import com.wf.combinedassault.vehicle.work.client.ToolWorkers;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Set;

public final class VehicleSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "vehicle";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:physics", "wflib:armor", "wflib:probe", "wflib:laser", "wflib:drone", "wflib:nvg");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        GameTestSetup.tests(modBus, SeatPoseGameTest.class);
        GameTestSetup.testsNeeding(modBus, Set.of("uav"), PickupGameTest.class);
        GameTestSetup.tests(modBus, VehicleRenameGameTest.class, VehicleCatalogueGameTest.class);
        GameTestSetup.tests(modBus, WreckGameTest.class);
        GameTestSetup.tests(modBus, VehicleLightGameTest.class);
        GameTestSetup.testsNeeding(modBus, Set.of("cargo"), AccessGameTest.class);
        VehicleContent.ITEMS.register(modBus);
        VehicleContent.ENTITIES.register(modBus);
        VehicleContent.RECIPE_SERIALIZERS.register(modBus);
        VehicleSoundEvents.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, VehicleConfig.COMMON_SPEC, "combinedassault/vehicle.toml");
        container.registerConfig(ModConfig.Type.SERVER, VehicleConfig.SERVER_SPEC, "combinedassault/vehicle-server.toml");
        modBus.addListener(ModConfigEvent.Loading.class, VehicleConfig::onLoad);
        modBus.addListener(ModConfigEvent.Reloading.class, VehicleConfig::onLoad);
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("vehicle-1");
            registrar.playToServer(ClientVehicleMoveControl.TYPE, ClientVehicleMoveControl.STREAM_CODEC, ClientVehicleMoveControl::handle);
            registrar.playToServer(ClientStationAction.TYPE, ClientStationAction.STREAM_CODEC, ClientStationAction::handle);
            registrar.playToServer(ClientVehicleCommand.TYPE, ClientVehicleCommand.STREAM_CODEC, ClientVehicleCommand::handle);
            registrar.playToClient(ServerVehicleSeatsChange.TYPE, ServerVehicleSeatsChange.STREAM_CODEC, ServerVehicleSeatsChange::handle);
            registrar.playToClient(ServerEntityDataUpdate.TYPE, ServerEntityDataUpdate.STREAM_CODEC, ServerEntityDataUpdate::handle);
            registrar.playToClient(ServerVehicleChangeDisplay.TYPE, ServerVehicleChangeDisplay.STREAM_CODEC, ServerVehicleChangeDisplay::handle);
            registrar.playToServer(ClientVehicleChangeDisplay.TYPE, ClientVehicleChangeDisplay.STREAM_CODEC, ClientVehicleChangeDisplay::handle);
            registrar.playToServer(LightToggleMessage.TYPE, LightToggleMessage.STREAM_CODEC, LightToggleMessage::handle);
            registrar.playToServer(VehicleLockMessage.TYPE, VehicleLockMessage.STREAM_CODEC, VehicleLockMessage::handle);
            registrar.playToServer(IrSightMessage.TYPE, IrSightMessage.STREAM_CODEC, IrSightMessage::handle);
            registrar.playToClient(ServerOpenActionWheel.TYPE, ServerOpenActionWheel.STREAM_CODEC, ServerOpenActionWheel::handle);
            registrar.playToClient(ServerToolWork.TYPE, ServerToolWork.STREAM_CODEC, ServerToolWork::handle);
        });
        RootCommand.SUBCOMMANDS.register(CombinedAssault.modLocation("summon"), 0, SummonCommand::get);
        RootCommand.SUBCOMMANDS.register(CombinedAssault.modLocation("spawn"), 0, SpawnCommand::get);
        RootCommand.SUBCOMMANDS.register(CombinedAssault.modLocation("camaudit"), 0,
                CamAudit::command);
        RootCommand.SUBCOMMANDS.register(CombinedAssault.modLocation("crew"), 0, CrewCommand::get);
        NeoForge.EVENT_BUS.register(VehicleEvents.class);
        NeoForge.EVENT_BUS.register(ToolWork.class);
        AccessActions.register();
        InteractionActions.register();
        SeatPoses.register();
        SableCompat.init(modBus);
        CreateCompat.init();
    }

    @Override
    public void registerClient(IEventBus modBus) {
        VehicleClient.start(modBus);
        NeoForge.EVENT_BUS.register(ToolHands.class);
        NeoForge.EVENT_BUS.register(ToolWorkers.class);
        modBus.addListener(RegisterClientReloadListenersEvent.class, event ->
                event.registerReloadListener((ResourceManagerReloadListener) ToolHands::load));
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(ActionWheelScreen::register));
    }
}

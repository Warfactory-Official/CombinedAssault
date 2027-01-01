package com.wf.combinedassault.rocket;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.pack.VehicleDataTypes;
import com.wf.combinedassault.pack.client.DisplayTypes;
import com.wf.combinedassault.pack.client.vehicle.SimpleVehicleDisplay;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplayPojo;
import com.wf.combinedassault.pack.serialize.GsonUtil;
import com.wf.combinedassault.render.animation.context.AnimationContextFactory;
import com.wf.combinedassault.rocket.client.RocketContext;
import com.wf.combinedassault.rocket.client.RocketExhaustFx;
import com.wf.combinedassault.rocket.client.RocketHud;
import com.wf.combinedassault.rocket.client.RocketWidgets;
import com.wf.combinedassault.rocket.desk.DeskContent;
import com.wf.combinedassault.rocket.desk.DeskMessage;
import com.wf.combinedassault.rocket.gametest.ControlDeskGameTest;
import com.wf.combinedassault.rocket.gametest.RocketGameTest;
import com.wf.combinedassault.rocket.ground.PadContent;
import com.wf.combinedassault.rocket.ground.gametest.PadGameTest;
import com.wf.combinedassault.vehicle.command.RootCommand;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Set;

public final class RocketSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "rocket";
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:physics", "satellite", "cargo");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        RocketContent.ENTITIES.register(modBus);
        DeskContent.register(modBus);
        PadContent.register(modBus);
        VehicleDataTypes.register("rocket", json -> {
            RocketData data = new RocketData();
            data.build(GsonUtil.GSON.fromJson(json, RocketPojo.class));
            return data;
        });
        DisplayTypes.register("rocket", json -> new SimpleVehicleDisplay(GsonUtil.GSON.fromJson(json, VehicleDisplayPojo.class)),
                (AnimationContextFactory<RocketVehicle, RocketContext>) RocketContext::new);
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("rocket-1")
                .playToClient(DeskMessage.TYPE, DeskMessage.STREAM_CODEC, DeskMessage::show)
                .playToServer(DeskMessage.Connect.TYPE, DeskMessage.Connect.STREAM_CODEC, DeskMessage.Connect::handle));
        RootCommand.SUBCOMMANDS.register(CombinedAssault.modLocation("rocket"), 0, RocketCommand::get);
        GameTestSetup.tests(modBus, RocketGameTest.class, ControlDeskGameTest.class);
        GameTestSetup.testsNeeding(modBus, Set.of("rail"), PadGameTest.class);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        RocketExhaustFx.register();
        RocketWidgets.register();
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(RocketHud::register));
    }
}

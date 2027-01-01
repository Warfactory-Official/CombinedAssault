package com.wf.combinedassault.uav;

import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.aircraft.gametest.AcroFlightGameTest;
import com.wf.combinedassault.pack.BuiltinPartUnits;
import com.wf.combinedassault.uav.autonomy.gametest.AutopilotClassesGameTest;
import com.wf.combinedassault.uav.autonomy.gametest.AutopilotGameTest;
import com.wf.combinedassault.uav.autonomy.gametest.SlungDeliveryGameTest;
import com.wf.combinedassault.uav.gametest.CounterplayGameTest;
import com.wf.combinedassault.uav.gametest.DatalinkGameTest;
import com.wf.combinedassault.uav.gametest.PdaUavGameTest;
import com.wf.combinedassault.uav.multirotor.gametest.AmazogGameTest;
import com.wf.combinedassault.uav.multirotor.gametest.MultirotorGameTest;
import com.wf.combinedassault.uav.multirotor.gametest.RotorDamageGameTest;
import com.wf.combinedassault.uav.payload.PayloadTypes;
import com.wf.combinedassault.uav.payload.PayloadUnitType;
import com.wf.combinedassault.uav.payload.gametest.DroneRideGameTest;
import com.wf.combinedassault.uav.payload.net.PayloadTriggerMessage;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import com.wf.combinedassault.vehicle.remote.RemoteRoles;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Set;

public final class UavSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "uav";
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:drone");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        GameTestSetup.tests(modBus, AutopilotGameTest.class, AutopilotClassesGameTest.class, SlungDeliveryGameTest.class, DroneRideGameTest.class, AcroFlightGameTest.class, AmazogGameTest.class, RotorDamageGameTest.class, MultirotorGameTest.class, CounterplayGameTest.class, DatalinkGameTest.class, PdaUavGameTest.class);
        BuiltinPartUnits.add(PayloadUnitType.PAYLOAD);
        PayloadTypes.registerTypes();
        RemoteRoles.register(UavRole::new);
        container.registerConfig(ModConfig.Type.COMMON, UavConfig.SPEC, "combinedassault/uav.toml");
        modBus.addListener(ModConfigEvent.Loading.class, UavConfig::onLoad);
        modBus.addListener(ModConfigEvent.Reloading.class, UavConfig::onLoad);
        EmpBurst.register();
        UavCamera.register();
        UavTablet.register();
        NeoForge.EVENT_BUS.register(UavEvents.class);
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("uav-1");
            registrar.playToServer(PayloadTriggerMessage.TYPE, PayloadTriggerMessage.STREAM_CODEC, PayloadTriggerMessage::handle);
        });
    }

    @Override
    public void registerClient(IEventBus modBus) {
        UavClient.start(modBus);
    }
}

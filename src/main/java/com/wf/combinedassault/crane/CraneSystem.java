package com.wf.combinedassault.crane;

import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.crane.client.BoomCraneControl;
import com.wf.combinedassault.crane.gametest.BoomCraneGameTest;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Set;

public final class CraneSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "crane";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:physics");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        GameTestSetup.testsNeeding(modBus, Set.of("rail"), BoomCraneGameTest.class);
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("crane-1")
                .playToServer(BoomCraneMessage.TYPE, BoomCraneMessage.STREAM_CODEC, BoomCraneMessage::handle)
                .playToClient(BoomCraneState.TYPE, BoomCraneState.STREAM_CODEC, BoomCraneState::handle));
    }

    @Override
    public void registerClient(IEventBus modBus) {
        BoomCraneControl.register();
    }
}

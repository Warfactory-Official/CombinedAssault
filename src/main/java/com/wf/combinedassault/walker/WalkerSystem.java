package com.wf.combinedassault.walker;

import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.pack.BuiltinPartUnits;
import com.wf.combinedassault.pack.VehicleDataTypes;
import com.wf.combinedassault.pack.client.DisplayTypes;
import com.wf.combinedassault.pack.client.vehicle.SimpleVehicleDisplay;
import com.wf.combinedassault.pack.client.vehicle.VehicleDisplayPojo;
import com.wf.combinedassault.pack.serialize.GsonUtil;
import com.wf.combinedassault.pack.sync.SyncDataManager;
import com.wf.combinedassault.render.animation.context.AnimationContextFactory;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import com.wf.combinedassault.walker.gametest.WalkerArmGameTest;
import com.wf.combinedassault.walker.gametest.WalkerGameTest;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Set;

public final class WalkerSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "walker";
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:physics");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        WalkerContent.ENTITIES.register(modBus);
        BuiltinPartUnits.add(LegUnit.TYPE);
        modBus.addListener(FMLCommonSetupEvent.class, event ->
                event.enqueueWork(() -> SyncDataManager.get().registerSerializer(LegUnit.STEP)));
        modBus.addListener(RegisterPayloadHandlersEvent.class, event ->
                event.registrar("walker-1").playToServer(ClientFootholds.TYPE, ClientFootholds.STREAM_CODEC, ClientFootholds::handle));
        VehicleDataTypes.register("walker", json -> {
            WalkerData data = new WalkerData();
            data.build(GsonUtil.GSON.fromJson(json, WalkerPojo.class));
            return data;
        });
        DisplayTypes.register("walker", json -> new SimpleVehicleDisplay(GsonUtil.GSON.fromJson(json, VehicleDisplayPojo.class)),
                AnimationContextFactory.vehicle());
        GameTestSetup.tests(modBus, WalkerArmGameTest.class);
        GameTestSetup.tests(modBus, WalkerGameTest.class);
    }
}

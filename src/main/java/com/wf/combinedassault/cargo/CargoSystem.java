package com.wf.combinedassault.cargo;

import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.cargo.client.VehicleStorageScreen;
import com.wf.combinedassault.cargo.client.VehicleTransferScreen;
import com.wf.combinedassault.cargo.gametest.CargoGameTest;
import com.wf.combinedassault.cargo.gametest.CargoLoadGameTest;
import com.wf.combinedassault.cargo.gametest.CargoTransferGameTest;
import com.wf.combinedassault.cargo.gametest.VehicleStorageGameTest;
import com.wf.combinedassault.cargo.message.ClientOpenParachute;
import com.wf.combinedassault.render.gem.GlbItemClient;
import com.wf.combinedassault.vehicle.VehicleTabs;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import com.wf.combinedassault.vehicle.work.client.ToolHands;
import com.wf.combinedassault.vehicle.work.client.ToolWorkers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Set;

public final class CargoSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "cargo";
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:physics", "wflib:magazine");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        GameTestSetup.tests(modBus, CargoGameTest.class, CargoLoadGameTest.class);
        GameTestSetup.tests(modBus, VehicleStorageGameTest.class, CargoTransferGameTest.class);
        container.registerConfig(ModConfig.Type.SERVER, CargoConfig.SPEC, "combinedassault/cargo-server.toml");
        CargoTransfer.register();
        CargoParachuteItem.register();
        CargoWinch.register();
        CargoContent.ITEMS.register(modBus);
        CargoContent.ENTITIES.register(modBus);
        CargoContent.MENUS.register(modBus);
        VehicleTabs.addMisc(CargoContent.CARGO_PARACHUTE);
        VehicleTabs.addMisc(CargoContent.PARACHUTE_PACK);
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("cargo-1");
            registrar.playToServer(ClientOpenParachute.TYPE, ClientOpenParachute.STREAM_CODEC, ClientOpenParachute::handle);
        });
        NeoForge.EVENT_BUS.register(ParachutePackItem.class);
        ItemMass.init();
    }

    @Override
    public void registerClient(IEventBus modBus) {
        modBus.addListener(RegisterMenuScreensEvent.class, event -> {
            event.register(CargoContent.VEHICLE_STORAGE.get(), VehicleStorageScreen::new);
            event.register(CargoContent.VEHICLE_TRANSFER.get(), VehicleTransferScreen::new);
        });
        // tools/cargo_parachute.py: OPEN, OPEN + PULL
        ToolHands.register("cargo_parachute", "fit", 0.9f, 1.5f, true, stack -> stack.getItem() instanceof CargoParachuteItem,
                player -> ToolWorkers.working(player, CargoParachuteItem.FIT),
                "pack", "cargo_parachute_pack", "ratchet", "cargo_parachute_ratchet");
        modBus.addListener(RegisterClientExtensionsEvent.class, event ->
                event.registerItem(GlbItemClient.of("cargo_parachute", true, 0.16f, 1.75f), CargoContent.CARGO_PARACHUTE.get()));
    }
}

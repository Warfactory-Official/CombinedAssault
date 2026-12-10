package com.wf.combinedassault.hud;

import com.wf.combinedassault.CombinedAssaultSystem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Set;

/** Client-only: vehicle HUD sources, overlays, first-person view handling. */
public final class HudSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "hud";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:magazine", "wflib:armor");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, HudConfig.SPEC, "combinedassault/client.toml");
    }

    @Override
    public void registerClient(IEventBus modBus) {
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(CaHudSource::register));
        NeoForge.EVENT_BUS.register(OverlayHandler.class);
        NeoForge.EVENT_BUS.register(AimPoint.class);
        NeoForge.EVENT_BUS.register(ArmorDebugText.class);
        NeoForge.EVENT_BUS.register(FirstPersonHandler.class);
        NeoForge.EVENT_BUS.register(LocalVehiclePlayerEvent.class);
    }
}

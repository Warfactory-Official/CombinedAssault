package com.wf.combinedassault.weapon;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.render.gem.CarriedHardware;
import com.wf.combinedassault.vehicle.screen.SightScreens;
import com.wf.combinedassault.weapon.client.*;
import com.wf.wflib.carry.api.client.CarryLook;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Server-unsafe half of {@link WeaponSystem}. */
final class WeaponClient {

    private WeaponClient() {
    }

    static void start(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, BarrelKeys::onRegisterKeys);
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(BarrelNodes::register));
        CarryLook.LOOKS.register(CombinedAssault.modLocation("hardware"), 0, CarriedHardware::kit);
        CarryLook.LOOKS.register(CombinedAssault.modLocation("emplacement"), 0, CarriedHardware::vehicle);
        NeoForge.EVENT_BUS.register(BarrelKeys.class);
        NeoForge.EVENT_BUS.register(BarrelFx.class);
        NeoForge.EVENT_BUS.register(AmmoSelect.class);
        NeoForge.EVENT_BUS.register(StationAds.class);
        NeoForge.EVENT_BUS.register(StationPip.class);
        NeoForge.EVENT_BUS.register(SightScreens.class);
        NeoForge.EVENT_BUS.register(StationRecoil.class);
    }
}

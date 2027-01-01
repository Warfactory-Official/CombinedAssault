package com.wf.combinedassault.pack;

import com.wf.combinedassault.CombinedAssault;
import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.pack.client.DisplayTypes;
import com.wf.combinedassault.vehicle.VehicleTabs;
import com.wf.combinedassault.vehicle.command.RootCommand;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.Set;
import java.util.function.Consumer;

public final class PackSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "pack";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public Set<String> requires() {
        return Set.of("wflib:packs", "wflib:barrel", "wflib:magazine");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        BuiltinPartUnits.registerTypes();
        VehicleWeaponTypes.registerTypes();
        VehicleDataTypes.registerTypes();
        DisplayTypes.registerTypes();
        VehicleTabs.register(modBus);
        RootCommand.SUBCOMMANDS.register(CombinedAssault.modLocation("reload"), 0, ReloadCommand::get);
        modBus.addListener(RegisterEvent.class, new Consumer<>() {
            private boolean items;

            @Override
            public void accept(RegisterEvent event) {
                if (event.getRegistryKey().equals(Registries.ITEM)) {
                    items = true;
                } else if (items) {
                    items = false;
                    CommonAssetsManager.prepareAhead();
                }
            }
        });
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(CommonAssetsManager::ensureLoaded));
    }
}

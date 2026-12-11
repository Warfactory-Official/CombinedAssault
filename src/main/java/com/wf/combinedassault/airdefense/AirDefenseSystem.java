package com.wf.combinedassault.airdefense;

import com.wf.combinedassault.firecontrol.FireControlActions;
import com.wf.combinedassault.firecontrol.gametest.FireControlGameTest;

import com.wf.combinedassault.CombinedAssaultSystem;
import com.wf.combinedassault.airdefense.gametest.AirDefenseGameTest;
import com.wf.combinedassault.airdefense.gametest.LaserGameTest;
import com.wf.combinedassault.vehicle.gametest.GameTestSetup;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

import java.util.Set;

public final class AirDefenseSystem implements CombinedAssaultSystem {

    @Override
    public String id() {
        return "airdefense";
    }

    @Override
    public Set<String> requires() {
        return Set.of("radar", "wflib:probe");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        GameTestSetup.testsNeeding(modBus, Set.of("uav"), AirDefenseGameTest.class, LaserGameTest.class,
                FireControlGameTest.class);
        AirDefenseActions.register();
        FireControlActions.register();
    }
}

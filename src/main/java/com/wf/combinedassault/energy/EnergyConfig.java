package com.wf.combinedassault.energy;

import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class EnergyConfig {

    /** Fluid id fragments burnt by a vehicle that declares no fuels. */
    public static final List<String> DEFAULT_FUELS = List.of("fuel", "gas", "lava");

    public record Snapshot(boolean infiniteFuel, boolean parkedResupply) {
    }

    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue INFINITE_FUEL;
    private static final ModConfigSpec.BooleanValue PARKED_RESUPPLY;
    private static volatile Snapshot snapshot = new Snapshot(false, true);

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        INFINITE_FUEL = builder.comment("Vehicles operate without fuel")
                .define("infiniteFuel", false);
        PARKED_RESUPPLY = builder.comment("Parked vehicles refuel/recharge automatically from tanks or power blocks (the energy system cannot push into entities, so the vehicle pulls)")
                .define("parkedResupply", true);
        SPEC = builder.build();
    }

    private EnergyConfig() {
    }

    public static Snapshot get() {
        return snapshot;
    }

    static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            snapshot = new Snapshot(INFINITE_FUEL.get(), PARKED_RESUPPLY.get());
        }
    }
}

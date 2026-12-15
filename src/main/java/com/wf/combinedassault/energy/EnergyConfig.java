package com.wf.combinedassault.energy;

import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class EnergyConfig {

    /** Fluid id fragments burnt by a vehicle that declares no fuels. */
    public static final List<String> DEFAULT_FUELS = List.of("fuel", "gas", "lava");

    public record Snapshot(boolean infiniteFuel, boolean parkedResupply, double hoseLength) {
    }

    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue INFINITE_FUEL;
    private static final ModConfigSpec.BooleanValue PARKED_RESUPPLY;
    private static final ModConfigSpec.DoubleValue HOSE_LENGTH;
    private static volatile Snapshot snapshot = new Snapshot(false, true, 10.0);

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        INFINITE_FUEL = builder.comment("Vehicles operate without fuel")
                .define("infiniteFuel", false);
        PARKED_RESUPPLY = builder.comment("Parked vehicles refuel/recharge automatically from tanks or power blocks (the energy system cannot push into entities, so the vehicle pulls)")
                .define("parkedResupply", true);
        HOSE_LENGTH = builder.comment("Fuel hose: longest distance from its tanker end to the player's hand (held) or to the receiving vehicle (plugged), in blocks; past it the hose is gone")
                .defineInRange("hoseLength", 10.0, 1.0, FuelHose.MAX_LENGTH);
        SPEC = builder.build();
    }

    private EnergyConfig() {
    }

    public static Snapshot get() {
        return snapshot;
    }

    static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            snapshot = new Snapshot(INFINITE_FUEL.get(), PARKED_RESUPPLY.get(), HOSE_LENGTH.get());
        }
    }
}

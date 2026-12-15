package com.wf.combinedassault.cargo;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class CargoConfig {

    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.DoubleValue TRANSFER_RANGE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        TRANSFER_RANGE = builder.comment("Cargo transfer between two vehicles: largest gap between their hulls, in blocks")
                .defineInRange("transferRange", 8.0, 0.0, 64.0);
        SPEC = builder.build();
    }

    private CargoConfig() {
    }

    /** Live: server config syncs to clients, which offer the row. */
    public static double transferRange() {
        return TRANSFER_RANGE.get();
    }
}

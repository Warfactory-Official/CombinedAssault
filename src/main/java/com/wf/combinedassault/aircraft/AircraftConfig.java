package com.wf.combinedassault.aircraft;

import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class AircraftConfig {

    public record Snapshot(double ceilingRatio) {
    }

    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.DoubleValue CEILING_RATIO;
    private static final ModConfigSpec.IntValue SMOKE_R;
    private static final ModConfigSpec.IntValue SMOKE_G;
    private static final ModConfigSpec.IntValue SMOKE_B;
    private static volatile Snapshot snapshot = new Snapshot(1.0);

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        CEILING_RATIO = builder.comment("Multiplier on every vehicle soft and hard ceiling")
                .defineInRange("ceilingRatio", 1.0, 0.05, 8.0);
        SMOKE_R = builder.comment("Aerobatic smoke colour, red").defineInRange("aerobaticSmokeR", 255, 0, 255);
        SMOKE_G = builder.comment("Aerobatic smoke colour, green").defineInRange("aerobaticSmokeG", 0, 0, 255);
        SMOKE_B = builder.comment("Aerobatic smoke colour, blue").defineInRange("aerobaticSmokeB", 0, 0, 255);
        SPEC = builder.build();
    }

    private AircraftConfig() {
    }

    public static Snapshot get() {
        return snapshot;
    }

    /** Live: the modding tool screen writes them. */
    public static ModConfigSpec.IntValue smokeR() {
        return SMOKE_R;
    }

    public static ModConfigSpec.IntValue smokeG() {
        return SMOKE_G;
    }

    public static ModConfigSpec.IntValue smokeB() {
        return SMOKE_B;
    }

    static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            snapshot = new Snapshot(CEILING_RATIO.get());
        }
    }
}

package com.wf.combinedassault.camo;

import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class CamoConfig {

    public record Snapshot(int maxPieces, double strokeSpacing) {
    }

    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.IntValue MAX_PIECES;
    private static final ModConfigSpec.DoubleValue STROKE_SPACING;
    private static volatile Snapshot snapshot = new Snapshot(512, 0.30);

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        MAX_PIECES = builder.comment("Maximum camo pieces per vehicle")
                .defineInRange("maxPieces", 512, 0, 4096);
        STROKE_SPACING = builder.comment("Minimum spacing in blocks between adjacent camo pieces when painting")
                .defineInRange("strokeSpacing", 0.30, 0.05, 4.0);
        SPEC = builder.build();
    }

    private CamoConfig() {
    }

    public static Snapshot get() {
        return snapshot;
    }

    static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            snapshot = new Snapshot(MAX_PIECES.get(), STROKE_SPACING.get());
        }
    }
}

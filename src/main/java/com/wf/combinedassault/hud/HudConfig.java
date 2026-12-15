package com.wf.combinedassault.hud;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class HudConfig {
    static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue THIRD_PERSON_RETICLE;
    static final ModConfigSpec.BooleanValue PLACEMENT_HOLOGRAM;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        THIRD_PERSON_RETICLE = b.comment("Vehicle third-person view: aim circle and weapon impact markers.")
                .define("thirdPersonReticle", true);
        PLACEMENT_HOLOGRAM = b.comment("Holding a vehicle spawn item: translucent ghost where it would be placed or mounted.")
                .define("placementHologram", true);
        SPEC = b.build();
    }

    private HudConfig() {
    }

    public static boolean placementHologram() {
        return PLACEMENT_HOLOGRAM.get();
    }
}

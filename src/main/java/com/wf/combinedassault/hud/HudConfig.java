package com.wf.combinedassault.hud;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class HudConfig {
    static final ModConfigSpec SPEC;
    static final ModConfigSpec.BooleanValue THIRD_PERSON_RETICLE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        THIRD_PERSON_RETICLE = b.comment("Vehicle third-person view: aim circle and weapon impact markers.")
                .define("thirdPersonReticle", true);
        SPEC = b.build();
    }

    private HudConfig() {
    }
}

package com.wf.combinedassault.dynamics;

import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class DynamicsConfig {

    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue VEHICLE_MOUNTS;
    private static final ModConfigSpec.BooleanValue PREDICT_DRIVING;
    private static final ModConfigSpec.BooleanValue CAN_DESTROY_BLOCK;
    private static final ModConfigSpec.DoubleValue RAM_BREAK_MOMENTUM;
    private static final ModConfigSpec.DoubleValue RIGHTING_EFFORT_PER_PLAYER;
    private static final ModConfigSpec.BooleanValue CRASH_CRATERS;
    private static final ModConfigSpec.DoubleValue CRASH_CRATER_SPEED;
    private static final ModConfigSpec.DoubleValue CRASH_ENERGY_PER_HARDNESS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        CAN_DESTROY_BLOCK = builder.comment("Whether vehicles can destroy blocks")
                .define("canDestroyBlock", true);
        RAM_BREAK_MOMENTUM = builder.comment("Momentum (kg*blocks/tick per point of block hardness) needed to ram through a block; lower breaks more easily")
                .defineInRange("ramBreakMomentum", 125.0, 0.0, Double.MAX_VALUE);
        RIGHTING_EFFORT_PER_PLAYER = builder.comment("Vehicle mass*volume (kg * main collider volume) each sneaking player can right; ceil(mass*volume/value) players must push together; 0 disables manual righting")
                .defineInRange("rightingEffortPerPlayer", 30000.0, 0.0, Double.MAX_VALUE);
        CRASH_CRATERS = builder.comment("A hard impact excavates the ground under the hull (needs canDestroyBlock)")
                .define("crashCraters", true);
        CRASH_CRATER_SPEED = builder.comment("m/s an impact must cancel, or a hull must slide at, before it excavates")
                .defineInRange("crashCraterSpeed", 10.0, 0.0, Double.MAX_VALUE);
        CRASH_ENERGY_PER_HARDNESS = builder.comment("J of impact energy per point of block hardness excavated; lower = bigger craters")
                .defineInRange("crashEnergyPerHardness", 250000.0, 1.0, Double.MAX_VALUE);
        VEHICLE_MOUNTS = builder.comment("Vehicles can mount on mount points declared by other vehicles (e.g. a mortar on a pickup bed)")
                .define("vehicleMounts", true);
        PREDICT_DRIVING = builder.comment("Client: predict the vehicle you drive (no input round trip); server stays authoritative and corrects")
                .define("predictDriving", true);
        SPEC = builder.build();
    }

    private DynamicsConfig() {
    }

    static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            VehicleSettings.configure(new VehicleSettings(VEHICLE_MOUNTS.get(), PREDICT_DRIVING.get(), CAN_DESTROY_BLOCK.get(), RAM_BREAK_MOMENTUM.get(),
                    RIGHTING_EFFORT_PER_PLAYER.get(), CRASH_CRATERS.get(), CRASH_CRATER_SPEED.get(),
                    CRASH_ENERGY_PER_HARDNESS.get()));
        }
    }
}

package com.wf.combinedassault.uav;

import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.Nullable;

public final class UavConfig {

    /** Link reach and net-catch mass in force; per-vehicle values already resolved. */
    public record Snapshot(boolean perVehicle, double defaultRange, double rangeCap, double defaultNetKg) {

        /** Blocks. */
        public double range(@Nullable Double vehicle) {
            double range = perVehicle && vehicle != null ? vehicle : defaultRange;
            return rangeCap > 0 ? Math.min(range, rangeCap) : range;
        }

        /** Kg. */
        public double netKg(@Nullable Double vehicle) {
            return perVehicle && vehicle != null ? vehicle : defaultNetKg;
        }
    }

    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue PER_VEHICLE;
    private static final ModConfigSpec.DoubleValue DEFAULT_RANGE;
    private static final ModConfigSpec.DoubleValue RANGE_CAP;
    private static final ModConfigSpec.DoubleValue DEFAULT_NET_KG;
    private static volatile Snapshot snapshot = new Snapshot(true, 4000, 0, 25);

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        PER_VEHICLE = builder.comment("Honour each vehicle def's link_range and net_max_kg; off => the defaults below for all")
                .define("perVehicle", true);
        DEFAULT_RANGE = builder.comment("Datalink reach, blocks, for a vehicle with no link_range of its own")
                .defineInRange("defaultRange", 4000.0, 1.0, 1.0e6);
        RANGE_CAP = builder.comment("Longest datalink reach, blocks, whatever a vehicle def says; 0 = no cap")
                .defineInRange("rangeCap", 0.0, 0.0, 1.0e6);
        DEFAULT_NET_KG = builder.comment("Heaviest vehicle a drone net holds, kg, for a def with no net_max_kg")
                .defineInRange("defaultNetKg", 25.0, 0.0, 1.0e6);
        SPEC = builder.build();
    }

    private UavConfig() {
    }

    public static Snapshot get() {
        return snapshot;
    }

    static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            snapshot = new Snapshot(PER_VEHICLE.get(), DEFAULT_RANGE.get(), RANGE_CAP.get(), DEFAULT_NET_KG.get());
        }
    }
}

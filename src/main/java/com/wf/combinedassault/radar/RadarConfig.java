package com.wf.combinedassault.radar;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class RadarConfig {

    public record Snapshot(boolean recon, double radarRange, int broadcastInterval, double relayRangeScale, int relayParkedTicks,
                           double camoRangeLeft, double periscopeDepth) {
    }

    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue RECON;
    private static final ModConfigSpec.DoubleValue RADAR_RANGE;
    private static final ModConfigSpec.IntValue BROADCAST_INTERVAL;
    private static final ModConfigSpec.DoubleValue RELAY_RANGE_SCALE;
    private static final ModConfigSpec.IntValue RELAY_PARKED_TICKS;
    private static final ModConfigSpec.DoubleValue CAMO_RANGE_LEFT;
    private static final ModConfigSpec.DoubleValue PERISCOPE_DEPTH;
    private static volatile Snapshot snapshot = new Snapshot(true, 512.0, 5, 1, 40, 0.5, 4);
    private static volatile List<String> broadcastWhitelist = List.of();
    private static final Map<EntityType<?>, Boolean> BROADCASTS = new ConcurrentHashMap<>();

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        RECON = builder.comment("Contribute vehicles to the WFLib sensor net, and let a vehicle's radar join it as a sensor.",
                        "Off keeps every radar on its own private scan.")
                .define("recon", true);
        RADAR_RANGE = builder.comment("Ceiling on the base range a vehicle radar contributes to the sensor net, in blocks.",
                        "The net detects a reference target at this range and scales by the fourth root of signature, so a raw max_scan_distance of a few thousand would make one fighter outrange every fixed installation in the game.")
                .defineInRange("radarRange", 512.0, 16.0, 4096.0);
        BROADCAST_INTERVAL = builder.comment("Interval in ticks between server broadcasts of beyond-visual-range entities to players in the same world")
                .defineInRange("broadcastInterval", 5, 1, 72000);
        RELAY_RANGE_SCALE = builder.comment("Multiplies network_node.link_range of every relay vehicle")
                .defineInRange("relayRangeScale", 1.0, 0.01, 100.0);
        RELAY_PARKED_TICKS = builder.comment("Ticks a relay vehicle must stand still before it relays")
                .defineInRange("relayParkedTicks", 40, 0, 72000);
        CAMO_RANGE_LEFT = builder.comment("Share of a radar's range at which it still sees a fully camouflaged vehicle")
                .defineInRange("camoRangeLeft", 0.5, 0.05, 1.0);
        PERISCOPE_DEPTH = builder.comment("Blocks below the waterline at which radar loses a submarine")
                .defineInRange("periscopeDepth", 4.0, 0.0, 512.0);
        SPEC = builder.build();
    }

    private RadarConfig() {
    }

    public static Snapshot get() {
        return snapshot;
    }

    /** Entity-type regexes (config/combinedassault/server_broadcast_entity_whitelist.txt) broadcast beyond the vehicle set. */
    public static boolean broadcasts(EntityType<?> type) {
        return BROADCASTS.computeIfAbsent(type, t -> {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(t).toString();
            return broadcastWhitelist.stream().anyMatch(id::matches);
        });
    }

    static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            snapshot = new Snapshot(RECON.get(), RADAR_RANGE.get(), BROADCAST_INTERVAL.get(),
                    RELAY_RANGE_SCALE.get(), RELAY_PARKED_TICKS.get(), CAMO_RANGE_LEFT.get(), PERISCOPE_DEPTH.get());
        }
    }

    public static void loadExternal() {
        Path configDir = FMLPaths.CONFIGDIR.get().resolve("combinedassault");
        Path whitelistPath = configDir.resolve("server_broadcast_entity_whitelist.txt");
        try {
            Files.createDirectories(configDir);
            if (Files.notExists(whitelistPath)) {
                Files.write(whitelistPath, Arrays.asList("superbwarfare:.*"));
            }
            broadcastWhitelist = Files.readAllLines(whitelistPath).stream()
                    .filter(line -> !line.startsWith("#") && !line.trim().isEmpty()).toList();
            BROADCASTS.clear();
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + whitelistPath, e);
        }
    }
}

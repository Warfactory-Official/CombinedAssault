package com.wf.combinedassault.rail;

import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.PowerGrid;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.map.Supply;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Power on a dimension's electrified track; a substation's share stays usable while its chunk is unloaded. Main thread only. */
final class RailPower {

    /** FE a substation holds for its section. */
    private static final int CAPACITY = 4_000_000;
    private static final int INTERVAL = 10;

    private final RailMap map;
    /** Substation post -> FE. */
    private final Map<Long, Integer> held = new HashMap<>();
    private final Map<Supply, PowerGrid> grids = new EnumMap<>(Supply.class);
    private int version = -1;

    RailPower(RailMap map) {
        this.map = map;
    }

    private PowerGrid grid(Supply supply) {
        if (version != map.version()) {
            grids.clear();
            version = map.version();
        }
        return grids.computeIfAbsent(supply, s -> new PowerGrid(map, s));
    }

    boolean live(Supply supply, int edge, double at) {
        return grid(supply).section(edge, at) != -1;
    }

    /** Up to {@code wanted} FE from the section there. */
    int draw(Supply supply, int edge, double at, int wanted) {
        PowerGrid grid = grid(supply);
        int left = wanted;
        for (long post : grid.substations(grid.section(edge, at))) {
            int taken = Math.min(left, held.getOrDefault(post, 0));
            if (taken > 0) {
                held.merge(post, -taken, Integer::sum);
                left -= taken;
            }
        }
        return wanted - left;
    }

    /** Empties the substations' buffers into their sections. */
    void fill(ServerLevel level) {
        if (level.getGameTime() % INTERVAL != 0) {
            return;
        }
        for (Mark mark : map.marks()) {
            BlockPos pos = BlockPos.of(mark.post());
            int room = CAPACITY - held.getOrDefault(mark.post(), 0);
            if (mark.kind() == Mark.Kind.SUBSTATION && room > 0 && level.isPositionEntityTicking(pos)) {
                RailLevel.onOwner(level, pos, () -> {
                    int taken = level.getBlockEntity(pos) instanceof PowerBlockEntity cables ? cables.take(room) : 0;
                    if (taken > 0) {
                        RailTraffic.of(level).ask(rail -> rail.power().held.merge(mark.post(), taken, Integer::sum));
                    }
                });
            }
        }
    }

    void forget(long post) {
        held.remove(post);
    }

    Component report(BlockPos post) {
        Mark mark = map.marks().stream().filter(m -> m.post() == post.asLong()).findFirst().orElse(null);
        if (mark != null) {
            for (Supply supply : Supply.values()) {
                PowerGrid grid = grid(supply);
                List<Long> posts = grid.substations(grid.section(mark.edge(), mark.at()));
                if (!posts.isEmpty()) {
                    int stored = posts.stream().mapToInt(p -> held.getOrDefault(p, 0) / 1000).sum();
                    return Component.translatable("rail.combinedassault.section", stored, posts.size() * (CAPACITY / 1000), posts.size());
                }
            }
        }
        return Component.translatable("rail.combinedassault.not_electrified");
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        held.forEach((post, fe) -> tag.putInt(Long.toString(post), fe));
        return tag;
    }

    void load(CompoundTag tag) {
        for (String post : tag.getAllKeys()) {
            held.put(Long.parseLong(post), tag.getInt(post));
        }
    }
}

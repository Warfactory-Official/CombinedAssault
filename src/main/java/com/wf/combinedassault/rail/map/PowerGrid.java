package com.wf.combinedassault.rail.map;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Track that shares one supply's power: joined electrified pieces, parted by broken spans and bare track. */
public final class PowerGrid {

    private record Stretch(double from, double to, int id) {
    }

    private final Map<Integer, List<Stretch>> stretches = new HashMap<>();
    private final List<Integer> parents = new ArrayList<>();
    private final Map<Integer, List<Long>> substations = new HashMap<>();

    public PowerGrid(RailMap map, Supply supply) {
        Map<Integer, Integer> atNode = new HashMap<>();
        for (int e = 0; e < map.net().edgeLimit(); e++) {
            if (!map.net().isLive(e) || !map.supplied(e, supply)) {
                continue;
            }
            double[] broken = map.net().brokenSpans(e);
            double length = map.path(e).length();
            List<Stretch> parts = new ArrayList<>();
            double from = 0;
            for (int i = 0; i <= broken.length; i += 2) {
                double to = i < broken.length ? broken[i] : length;
                if (to > from) {
                    int id = parents.size();
                    parents.add(id);
                    parts.add(new Stretch(from, to, id));
                    if (from == 0) {
                        join(atNode, map.net().from(e), id);
                    }
                    if (to == length) {
                        join(atNode, map.net().to(e), id);
                    }
                }
                from = i < broken.length ? broken[i + 1] : length;
            }
            stretches.put(e, parts);
        }
        for (Mark mark : map.marks()) {
            int section = mark.kind() == Mark.Kind.SUBSTATION ? section(mark.edge(), mark.at()) : -1;
            if (section != -1) {
                substations.computeIfAbsent(section, s -> new ArrayList<>()).add(mark.post());
            }
        }
    }

    private void join(Map<Integer, Integer> atNode, int node, int id) {
        Integer there = atNode.putIfAbsent(node, id);
        if (there != null) {
            parents.set(root(id), root(there));
        }
    }

    private int root(int id) {
        while (parents.get(id) != id) {
            id = parents.get(id);
        }
        return id;
    }

    /** -1 where there is none. */
    public int section(int edge, double at) {
        for (Stretch s : stretches.getOrDefault(edge, List.of())) {
            if (at >= s.from && at <= s.to) {
                return root(s.id);
            }
        }
        return -1;
    }

    /** Posts of the substations feeding a section. */
    public List<Long> substations(int section) {
        return substations.getOrDefault(section, List.of());
    }
}

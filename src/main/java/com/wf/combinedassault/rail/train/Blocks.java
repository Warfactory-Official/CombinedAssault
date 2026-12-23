package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.map.Mark;
import com.wf.combinedassault.rail.map.RailMap;
import com.wf.combinedassault.rail.net.RailNetwork;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntConsumer;

/** Track cut at its signals; what stays joined, switches included, is one block. */
final class Blocks {

    private final double[][] cuts;
    private final int[] first;
    private final int[] parent;

    Blocks(RailMap map) {
        RailNetwork net = map.net();
        int edges = net.edgeLimit();
        cuts = new double[edges][];
        first = new int[edges];
        int count = 0;
        for (int e = 0; e < edges; e++) {
            first[e] = count;
            if (net.isLive(e)) {
                cuts[e] = map.marksOn(e).stream().filter(Mark::signal).mapToDouble(Mark::at).sorted().distinct().toArray();
                count += cuts[e].length + 1;
            }
        }
        parent = new int[count];
        for (int i = 0; i < count; i++) {
            parent[i] = i;
        }
        Map<Integer, Integer> nodes = new HashMap<>();
        for (int e = 0; e < edges; e++) {
            if (cuts[e] != null) {
                union(nodes, net.from(e), first[e]);
                union(nodes, net.to(e), first[e] + cuts[e].length);
            }
        }
    }

    private void union(Map<Integer, Integer> nodes, int node, int piece) {
        Integer other = nodes.putIfAbsent(node, piece);
        if (other != null) {
            parent[root(piece)] = root(other);
        }
    }

    private int root(int piece) {
        while (parent[piece] != piece) {
            parent[piece] = parent[parent[piece]];
            piece = parent[piece];
        }
        return piece;
    }

    /** Every block touched between two chainages of an edge; a stretch ending on a signal does not touch the far side. */
    void along(int edge, double from, double to, IntConsumer out) {
        double lo = Math.min(from, to);
        double hi = Math.max(from, to);
        double[] at = cuts[edge];
        for (int i = 0; i <= at.length; i++) {
            if ((i == 0 || at[i - 1] < hi) && (i == at.length || at[i] > lo)) {
                out.accept(root(first[edge] + i));
            }
        }
    }
}

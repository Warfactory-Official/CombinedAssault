package com.wf.combinedassault.rail.net;

import java.util.Arrays;

/** Stretches of track held by owner id; stretches touching in one point do not overlap. */
public final class Occupancy {

    private static final class Stretches {
        int[] owners = new int[2];
        double[] froms = new double[2];
        double[] tos = new double[2];
        int size;
    }

    private Stretches[] byEdge = new Stretches[0];
    private int[][] edgesOf = new int[0][];
    private int[] edgeCounts = new int[0];

    /** {@code owner} is a small non-negative id. */
    public void occupy(int owner, int edge, double from, double to) {
        requireSpan(edge, from, to);
        if (!(from < to)) {
            throw new IllegalArgumentException("span [" + from + ", " + to + "]");
        }
        if (edge >= byEdge.length) {
            byEdge = Arrays.copyOf(byEdge, Math.max(edge + 1, byEdge.length * 2));
        }
        if (owner >= edgesOf.length) {
            int capacity = Math.max(owner + 1, edgesOf.length * 2);
            edgesOf = Arrays.copyOf(edgesOf, capacity);
            edgeCounts = Arrays.copyOf(edgeCounts, capacity);
        }
        Stretches s = byEdge[edge];
        if (s == null) {
            s = byEdge[edge] = new Stretches();
        }
        if (s.size == s.owners.length) {
            s.owners = Arrays.copyOf(s.owners, s.size * 2);
            s.froms = Arrays.copyOf(s.froms, s.size * 2);
            s.tos = Arrays.copyOf(s.tos, s.size * 2);
        }
        s.owners[s.size] = owner;
        s.froms[s.size] = from;
        s.tos[s.size++] = to;
        int[] held = edgesOf[owner];
        int n = edgeCounts[owner];
        if (held == null || n == held.length) {
            held = edgesOf[owner] = held == null ? new int[4] : Arrays.copyOf(held, n * 2);
        }
        held[n] = edge;
        edgeCounts[owner] = n + 1;
    }

    public void clear(int owner) {
        if (owner >= edgesOf.length) {
            return;
        }
        for (int i = 0; i < edgeCounts[owner]; i++) {
            Stretches s = byEdge[edgesOf[owner][i]];
            int kept = 0;
            for (int j = 0; j < s.size; j++) {
                if (s.owners[j] != owner) {
                    s.owners[kept] = s.owners[j];
                    s.froms[kept] = s.froms[j];
                    s.tos[kept++] = s.tos[j];
                }
            }
            s.size = kept;
        }
        edgeCounts[owner] = 0;
    }

    /** Some owner other than {@code ignoreOwner} holding part of the stretch, or -1. */
    public int occupant(int edge, double from, double to, int ignoreOwner) {
        requireSpan(edge, from, to);
        Stretches s = edge < byEdge.length ? byEdge[edge] : null;
        if (s != null) {
            for (int i = 0; i < s.size; i++) {
                if (s.owners[i] != ignoreOwner && s.froms[i] < to && from < s.tos[i]) {
                    return s.owners[i];
                }
            }
        }
        return -1;
    }

    private static void requireSpan(int edge, double from, double to) {
        if (edge < 0) {
            throw new IllegalArgumentException("edge: " + edge);
        }
        if (!(from >= 0.0 && from <= to && to < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("span [" + from + ", " + to + "]");
        }
    }
}

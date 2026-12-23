package com.wf.combinedassault.rail.geom;

/** Clothoid plan segment: curvature varies linearly from {@code from} to {@code to} over horizontal length. */
public record Easement(double length, double from, double to) implements PlanElement {

    public Easement {
        if (!Double.isFinite(length) || length <= 0) {
            throw new IllegalArgumentException("length must be finite and > 0: " + length);
        }
        if (!Double.isFinite(from)) {
            throw new IllegalArgumentException("from must be finite: " + from);
        }
        if (!Double.isFinite(to)) {
            throw new IllegalArgumentException("to must be finite: " + to);
        }
        if (from == to) {
            throw new IllegalArgumentException("from and to must differ: " + from);
        }
    }
}

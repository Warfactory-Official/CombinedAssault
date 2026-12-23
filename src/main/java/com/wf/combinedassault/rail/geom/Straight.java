package com.wf.combinedassault.rail.geom;

/** Straight plan segment. */
public record Straight(double length) implements PlanElement {

    public Straight {
        if (!Double.isFinite(length) || length <= 0) {
            throw new IllegalArgumentException("length must be finite and > 0: " + length);
        }
    }
}
